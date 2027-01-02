package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** Some mirrored displays ignore Activity orientation. Temporarily borrow their user rotation lock and restore the previous value. */
final class HomeRotation {
    private static final ExecutorService queue = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Context home;
    private final boolean holdLandscape;
    private volatile int generation;
    // A preference is written before the command. Only a confirmed response
    // can carry the lock across a posture change without a fresh request.
    private volatile int verifiedMirror=-1;
    private int requested = -1;
    private Display target;
    private int pending=-1;
    private boolean corrected;
    private boolean deferred;

    // The wired lock belongs to the session. A portrait-only app may override
    // it temporarily. Invalidate even a running size check, without releasing
    // the lock or losing the original setting needed at disconnect.
    void deferInner(boolean away) {
        if (!holdLandscape || deferred==away) return;
        deferred=away;
        if (away) {
            ++generation;
            pending=-1;
            corrected=false;
        }
    }

    static boolean checkInner(int requested,int mode,int id,int state,boolean matched,boolean pending,boolean corrected) {
        return (mode==1 || mode==2) && mode==requested && id==Display.DEFAULT_DISPLAY
                && state==Display.STATE_ON && !matched && !pending && !corrected;
    }

    // A matching request is not proof that the physical display is still rotated.
    // Reuse the foreground lease. Release on pause invalidates queued work.
    void recheckInner(Display inner,int mode) {
        recheckInner(inner,mode,null);
    }

    void recheckInner(Display inner,int mode,BooleanSupplier mirror) {
        if(mirror!=null && verifiedMirror!=generation)return;
        if(deferred || inner==null || !inner.isValid() || target==null || target.getDisplayId()!=Display.DEFAULT_DISPLAY
                || requested!=mode || mode==0 || inner.getState()!=Display.STATE_ON)return;
        boolean matched=matches(inner,mode);
        if(matched)corrected=false;
        if(checkInner(requested,mode,inner.getDisplayId(),inner.getState(),matched,pending==generation,corrected)){
            corrected=true;
            schedule(inner,mode,250,true,mirror);
        }
    }

    HomeRotation(HomeActivity home) { this(home, false); }

    HomeRotation(Context home, boolean holdLandscape) {
        this.home=home;
        this.holdLandscape=holdLandscape;
    }

    static boolean matches(Display display, int mode) {
        Point size=new Point();
        display.getRealSize(size);
        return display.isValid() && size.x>0 && size.y>0 && (mode==1 ? size.x>size.y : size.y>size.x);
    }

    void update(Display display, int mode) {
        update(display,mode,null);
    }

    void updateMirror(Display display,boolean transfer,BooleanSupplier live) {
        // Same cable, different posture. Keep an already borrowed lock, but
        // replace an unfinished operation that still checks the previous owner.
        if(transfer && target!=null && verifiedMirror!=generation) {
            ++generation;
            target=null;
            requested=-1;
        }
        update(display,1,live);
    }

    private void update(Display display,int mode,BooleanSupplier mirror) {
        if(deferred)return;
        if (target!=null && target.getDisplayId()==display.getDisplayId() && requested==mode) return;
        release();
        target=display;
        requested=mode;
        if (mode==0) {
            queue.execute(()->restoreQuietly(display));
            return;
        }
        // Give the Activity request time to rotate natively before using the paired display controller.
        schedule(display,mode,650,false,mirror);
    }

    private void schedule(Display display,int mode,int delay,boolean correction,BooleanSupplier mirror) {
        int ticket=generation;
        pending=ticket;
        main.postDelayed(()->{
            if(ticket!=generation)return;
            queue.execute(()->{
                try {
                    if(ticket!=generation)return;
                    if(correction){
                        if(!display.isValid() || display.getState()!=Display.STATE_ON || matches(display,mode)
                                || (CoverExtension.panel(home)!=null && !(holdLandscape && CoverSession.active()))
                                || CoverExtension.locked(home))return;
                        android.util.Log.i("YuebanCover","Rechecking inner rotation after display change");
                    }
                    apply(display,mode,ticket,mirror,correction);
                } finally {
                    main.post(()->{
                        if(pending!=ticket)return;
                        pending=-1;
                        // A display event during the initial command was skipped
                        // by recheckInner. Sample once after it settles, never loop.
                        if(mirror==null && holdLandscape && !correction && mode==1 && ticket==generation
                                && CoverSession.active() && display.getDisplayId()==Display.DEFAULT_DISPLAY)
                            main.postDelayed(()->{
                                if(ticket==generation && CoverSession.active()
                                        && WiredHomeRotation.landscapeSelected(home) && !CoverExtension.locked(home))
                                    recheckInner(display,mode);
                            },600);
                    });
                }
            });
        },delay);
    }

    // Main-thread handoff only between Home and its mirrored mapping editor.
    // Keep the original restore record while the next window takes ownership.
    private static HomeRotation pendingMapping;
    private final Runnable expireMapping = this::release;

    void passToMapping() {
        if (target == null || requested != 1 || target.getDisplayId() != Display.DEFAULT_DISPLAY) {
            release();
            return;
        }
        if (pendingMapping != null && pendingMapping != this) pendingMapping.release();
        pendingMapping = this;
        main.removeCallbacks(expireMapping);
        main.postDelayed(expireMapping, 2000);
    }

    void acceptMapping(Display display) {
        HomeRotation old = pendingMapping;
        if (old != null && display.getDisplayId() == Display.DEFAULT_DISPLAY) {
            old.main.removeCallbacks(old.expireMapping);
            pendingMapping = null;
            if (old != this) {
                old.generation++;
                old.target = null;
                old.requested = -1;
            }
        }
        update(display, 1);
    }

    void release() {
        if (pendingMapping == this) {
            main.removeCallbacks(expireMapping);
            pendingMapping = null;
        }
        ++generation;
        corrected=false;
        Display previous=target;
        target=null;
        requested=-1;
        if(previous!=null)queue.execute(()->restoreQuietly(previous));
    }

    private String key(Display d){return d.getDisplayId()+":"+d.getName();}
    private SharedPreferences records(){return home.getSharedPreferences(holdLandscape?"home_wired_rotation":"home_display_rotation",0);}

    private String lock(Display display, int action) throws Exception {
        Context app=home.getApplicationContext();
        return MirrorSettings.execute(app,(context,client,port)->{
            String[] answer=new String[1];
            if(port==null){
                DisplayHelper.call(context,helper->{
                    answer[0]=helper.userRotation(display.getDisplayId(),action);
                    return valid(answer[0]) ? "" : "系统未确认旋转状态";
                });
            }else client.runDisplayOperation(port,shell->answer[0]=command(display,action,shell));
            return answer[0];
        });
    }

    private static boolean valid(String result){return result!=null && result.matches("free|lock [0-3]");}

    static String command(Display display, int action, WirelessAdbClient.DisplayCommand shell) throws Exception {
        if(display==null || !display.isValid() || (display.getDisplayId()!=0 && !DeviceCapabilities.isPresentation(display) && !DeviceCapabilities.wiredMirror(display)))
            throw new IOException("屏幕已断开");
        String base="wm user-rotation -d "+display.getDisplayId();
        if(action < -2 || action > 3)throw new IOException("无效旋转值");
        String expected=action==-1?"free":"lock "+action;
        if(action!=-2)shell.run(base+" "+expected);
        String actual=shell.run(base).trim();
        if(!valid(actual) || (action!=-2 && !expected.equals(actual)))throw new IOException("系统未确认旋转锁");
        return actual;
    }

    // On a cold launch from the cover the process can report its wide, rotated
    // 180-degree viewport even for display zero. The panel's hardware mode and
    // the verified user lock are independent of that window configuration.
    static int innerLandscapeLock(int width,int height,String before,int fallback) {
        if(width<=0 || height<=width)return fallback;
        return "lock 3".equals(before) ? 3 : 1;
    }

    private void apply(Display d,int mode,int ticket,BooleanSupplier mirror,boolean correction) {
        boolean keepLock=false;
        try {
            if(ticket!=generation || !d.isValid() || (mirror!=null && !mirror.getAsBoolean()))return;
            if(!holdLandscape && matches(d,mode))return;
            if(!DisplayHelper.ready() && !WirelessAdbClient.hasSavedIdentity(home))
                throw new IOException("系统未采用界面方向，请先连接无线调试或显示助手");
            String before=lock(d,-2);
            if(ticket!=generation || (!holdLandscape && matches(d,mode)))return;
            int rotation=d.getRotation();
            Point size=new Point();d.getRealSize(size);
            boolean naturalLandscape=((rotation&1)==0)==(size.x>size.y);
            int desired=holdLandscape && matches(d,mode) ? rotation : (mode==1)==naturalLandscape ? 0 : 1;
            if(holdLandscape && mode==1 && d.getDisplayId()==Display.DEFAULT_DISPLAY
                    && CoverSession.active()){
                Display.Mode panel=d.getMode();
                // Some displays report a landscape mode for the already
                // rotated viewport. Keep a reverse lock on a portrait source.
                if(mirror!=null && !naturalLandscape && "lock 3".equals(before))desired=3;
                int selected=innerLandscapeLock(panel.getPhysicalWidth(),panel.getPhysicalHeight(),before,desired);
                android.util.Log.i("YuebanCover","Mirrored inner "+panel.getPhysicalWidth()+"x"
                        +panel.getPhysicalHeight()+" viewport="+size.x+"x"+size.y+" rotation="+rotation
                        +" before="+before+" selected="+selected);
                desired=selected;
            }
            String key=key(d), old=records().getString(key,null);
            if(correction && mirror!=null && (old==null || !old.endsWith("|"+before)))return;
            String original=old!=null && old.endsWith("|"+before) ? old.split("[|]")[0] : before;
            // A viewport timeout with an unchanged, verified landscape lock
            // must not restore the pre-HDMI portrait lock under the next app.
            keepLock=holdLandscape && mode==1 && d.getDisplayId()==Display.DEFAULT_DISPLAY
                    && CoverSession.active() && before.equals("lock "+desired);
            if(ticket!=generation)return;
            if(mirror!=null){
                // Only the paired transport can verify a live mirror. Re-read
                // the lock after discovery before recording or changing it.
                int value=desired;
                MirrorSettings.execute(home,(context,client,port)->{
                    if(port!=null)client.runDisplayOperation(port,shell->{
                        if(ticket!=generation || !before.equals(command(d,-2,shell))
                                || !mirror.getAsBoolean() || ticket!=generation)return;
                        if(!records().edit().putString(key,original+"|lock "+value).commit())
                            throw new IOException("无法保存原旋转状态");
                        if(ticket!=generation || !mirror.getAsBoolean()){
                            records().edit().putString(key,old).commit();
                            return;
                        }
                        // Verify the user lock, not the viewport: portrait-only
                        // activities may legitimately override it.
                        command(d,value,shell);
                        verifiedMirror=ticket;
                    });
                    return "";
                });
                return;
            }
            if(!records().edit().putString(key,original+"|lock "+desired).commit())throw new IOException("无法保存原旋转状态");
            if(ticket!=generation)return;
            lock(d,desired);
            for(int retry=0;retry<24 && ticket==generation && d.isValid() && !matches(d,mode);retry++) Thread.sleep(100);
            if(ticket==generation && !matches(d,mode))throw new IOException("主机实际画面未转动，请检查显示模式");
        }catch(Exception | LinkageError failure){
            if(ticket!=generation)return;
            if(!keepLock)restoreQuietly(d,ticket);
            main.post(()->{
                if(ticket==generation && d.isValid())
                    MirrorSettings.reportFailure(home,"屏幕方向调整未完成",failure,true);
            });
        }
    }

    void restoreAfterRestart(Display display) {
        if (target == null && records().contains(key(display))) {
            queue.execute(() -> restoreQuietly(display));
        }
    }

    private void restoreQuietly(Display display) {
        restoreQuietly(display,null);
    }

    private void restoreQuietly(Display display,Integer ticket) {
        String key=key(display), record=records().getString(key,null);
        if(record==null)return;
        if(!display.isValid()){records().edit().remove(key).apply();return;}
        try {
            String[] states=record.split("[|]");
            boolean owned=states.length==2 && valid(states[0]) && states[1].equals(lock(display,-2));
            if(ticket!=null && ticket!=generation)return;
            if(owned)lock(display,states[0].equals("free")?-1:states[0].charAt(5)-'0');
            records().edit().remove(key).commit();
        }catch(Exception | LinkageError unavailable){android.util.Log.w("YuebanRotation","原旋转状态待连接后恢复");}
    }
}
