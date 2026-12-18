package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.hardware.HardwareBuffer;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;

/** One direct launch, one display, one verified game window. Never fall back to display capture. */
final class GameCoverCapture {
    static final String EDEN_ACTIVITY="org.yuzu.yuzu_emu.activities.EmulationActivity";
    private static final Handler MAIN=new Handler(Looper.getMainLooper());
    private static final ExecutorService IO=Executors.newSingleThreadExecutor();
    private static volatile GameCoverCapture current;
    private static final long MAX_AGE=12*60*60*1000L;
    private final PhoneRemoteAccessibility service;
    private final GameLibrary library;
    private final GameLibrary.Game game;
    private final String pkg, activity, uri;
    private final int display;
    private final long start;
    private volatile int window=-1;
    private volatile int generation;
    private final String token=java.util.UUID.randomUUID().toString();
    private final boolean retro;
    private Auto auto;

    // Main-thread state. Keep only the published key and rank between captures.
    static final class Auto {
        static final long INTERVAL=5000, LIMIT=60000;
        final long opened;
        final int target;
        int score=-1;
        String key;

        Auto(long opened,boolean retro){
            this.opened=opened;
            target=retro?550:750;
        }
        long nextAt(long now){
            long elapsed=now-opened;
            if(score>=target || elapsed<0 || elapsed>=LIMIT)return -1;
            // Anchor to the window, skipping missed ticks instead of queuing a burst.
            return opened+(elapsed/INTERVAL+1)*INTERVAL;
        }
        boolean improves(int candidate){
            return candidate>score && (score<0 || candidate>score+60 || candidate>=target);
        }
        void published(String key,int score){
            this.key=key;
            this.score=score;
        }
    }
    private boolean manualBusy;

    private GameCoverCapture(PhoneRemoteAccessibility s,GameLibrary.Game g,int screen,boolean retro,String file,long started){
        start=started;
        service=s;
        game=g;
        display=screen;
        uri=file;
        library=new GameLibrary(s.getApplicationContext());
        pkg=retro?RetroGames.PACKAGE:EmulatorCompatibility.EDEN;
        activity=retro?RetroGames.ACTIVITY:EDEN_ACTIVITY;
        this.retro=retro;
    }

    static void begin(GameLibrary.Game game,int display,String file,long started){
        stop();
        PhoneRemoteAccessibility s=PhoneRemoteAccessibility.connected;
        boolean retro=RetroGames.owned(game.id);
        if(Build.VERSION.SDK_INT<34 || s==null || file.isEmpty() ||
                !(retro || "Switch".equals(game.platform)))return;
        GameCoverCapture session=new GameCoverCapture(s,game,display,retro,file,started);
        current=session;
        session.schedule(()->{
            if(current==session && session.window<0)stop();
        },15000);
    }

    static void stop(){
        GameCoverCapture previous=current;
        current=null;
        if(previous!=null){
            previous.generation++;
            MAIN.removeCallbacksAndMessages(previous);
        }
    }
    static String remoteToken(){
        GameCoverCapture c=current;
        return c!=null && c.window>=0 && SystemClock.uptimeMillis()-c.start<MAX_AGE?c.token:"";
    }
    static void event(AccessibilityEvent e){
        GameCoverCapture c=current;
        if(c==null || e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
                e.getDisplayId()!=c.display || e.getEventTime()<c.start)return;
        boolean expected=c.pkg.contentEquals(String.valueOf(e.getPackageName())) &&
                c.activity.contentEquals(String.valueOf(e.getClassName())) && e.getWindowId()>=0;
        if(c.window>=0){
            if(c.window!=e.getWindowId() || !c.pkg.contentEquals(String.valueOf(e.getPackageName()))
                    || (!expected && String.valueOf(e.getClassName()).endsWith("Activity")))stop();
            return;
        }
        if(!expected){
            if(String.valueOf(e.getClassName()).endsWith("Activity") &&
                    !c.pkg.equals(String.valueOf(e.getPackageName())))stop();
            return;
        }
        if(SystemClock.uptimeMillis()-c.start>15000)return;
        c.window=e.getWindowId();
        c.schedule(()->{if(current==c)stop();},MAX_AGE);
        if(!enabled(c.service))return;
        c.auto=new Auto(SystemClock.uptimeMillis(),c.retro);
        int ticket=c.generation;
        IO.execute(()->{
            if(!c.live(ticket) || !c.eligible(null))return;
            MAIN.post(()->{
                if(c.live(ticket))c.sample(ticket);
            });
        });
    }
    static boolean enabled(Context context){
        return context.getSharedPreferences("game_cover_capture",0).getBoolean("auto",true);
    }
    static void enabled(Context context,boolean on){
        context.getSharedPreferences("game_cover_capture",0).edit().putBoolean("auto",on).apply();
    }
    private void schedule(Runnable r,long delay){
        MAIN.postAtTime(r,this,SystemClock.uptimeMillis()+delay);
    }
    private boolean live(int ticket){
        return current==this && ticket==generation && service==PhoneRemoteAccessibility.connected
                && SystemClock.uptimeMillis()-start<MAX_AGE;
    }
    // The selected library entry can have an ID but no locally cached image.
    private boolean eligible(String expected){
        try{
            if(!enabled(service) || !uri.equals(library.uri(game)))return false;
            GameLibrary.Game entry=library.lookup(game.id);
            if(entry==null)return false;
            if(expected!=null)return expected.equals(entry.artKey);
            if(entry.artKey.startsWith("local-"))return false;
            if(entry.artKey.startsWith("auto-")){
                File dir=new File(service.getFilesDir(),"game-metadata-v1");
                for(String suffix:new String[]{"-cover.jpg","-hero.jpg"})
                    if(new File(dir,entry.artKey+suffix).isFile())return false;
            }
            if(RetroGames.owned(game.id)){
                Uri folder=RetroArtwork.stored(service);
                if(folder!=null && (!RetroArtwork.granted(service,folder) ||
                        new RetroArtwork(service,folder).thumbnail(game.platform,Uri.parse(uri),game.title)!=null))
                    return false;
            }
            return true;
        }catch(Exception | OutOfMemoryError unreadable){return false;}
    }
    private boolean ownsWindow(){
        if(Build.VERSION.SDK_INT<34 || current!=this || window<0)return false;
        try{
            if(service.getSystemService(KeyguardManager.class).isKeyguardLocked() ||
                    !service.getSystemService(PowerManager.class).isInteractive())return false;
            java.util.List<AccessibilityWindowInfo> windows=service.getWindowsOnAllDisplays().get(display);
            if(windows==null)return false;
            for(AccessibilityWindowInfo w:windows){
                if(w.getId()!=window || w.getDisplayId()!=display || !w.isActive() ||
                        w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)continue;
                AccessibilityNodeInfo root=w.getRoot();
                // A native surface may expose no nodes. Its activity event and window ID must still match.
                return root==null || (root.getWindowId()==window && pkg.contentEquals(String.valueOf(root.getPackageName())));
            }
        }catch(RuntimeException lost){return false;}
        return false;
    }
    static void manual(String token,int display,BooleanSupplier authorized) throws PhoneSetupConfig.InputError{
        GameCoverCapture c=current;
        if(c==null || !c.token.equals(token) || c.display!=display || !c.ownsWindow())
            throw new PhoneSetupConfig.InputError("请从悦伴启动游戏，等画面出现后再试");
        if(c.manualBusy)throw new PhoneSetupConfig.InputError("正在保存封面，请稍候");
        c.generation++;
        c.manualBusy=true;
        c.capture(c.generation,authorized);
    }

    private void sample(int ticket){
        if(!live(ticket))return;
        long next=auto.nextAt(SystemClock.uptimeMillis());
        if(next<0)return;
        MAIN.postAtTime(()->{
            if(!live(ticket) || !enabled(service) || SystemClock.uptimeMillis()-auto.opened>Auto.LIMIT)return;
            if(!ownsWindow()){stop();return;}
            capture(ticket,null);
        },this,next);
    }
    private void capture(int ticket,BooleanSupplier authorized){
        if(Build.VERSION.SDK_INT<34)return;
        boolean manual=authorized!=null;
        // Do not time out a frame already being processed and queue more buffers behind it.
        final class Shot implements AccessibilityService.TakeScreenshotCallback {
            boolean done;
            final Runnable timeout=()->finish(null);
            void finish(Score frame){
                if(done || !live(ticket))return;
                done=true;
                MAIN.removeCallbacks(timeout);
                if(!ownsWindow()){stop();return;}
                if(manual){
                    if(frame==null || !authorized.getAsBoolean())report(false);
                    else save(ticket,frame,authorized);
                }else if(frame==null)sample(ticket);
                else save(ticket,frame,null);
            }
            @Override public void onFailure(int code){finish(null);}
            @Override public void onSuccess(AccessibilityService.ScreenshotResult result){
                try(HardwareBuffer buffer=result.getHardwareBuffer()){
                    if(done || !live(ticket) || !ownsWindow()) {finish(null);return;}
                    MAIN.removeCallbacks(timeout);
                    Bitmap frame=Bitmap.wrapHardwareBuffer(buffer,result.getColorSpace());
                    if(frame==null){finish(null);return;}
                    if((long)frame.getWidth()*frame.getHeight()>10000000L){
                        frame.recycle();finish(null);return;
                    }
                    IO.execute(()->{
                        try{
                            if(!live(ticket))return;
                            Bitmap cpu=frame.copy(Bitmap.Config.ARGB_8888,false);
                            if(cpu==null)throw new IllegalStateException();
                            Score score;
                            try{score=encode(cpu,manual,retro,manual?null:auto);}finally{cpu.recycle();}
                            MAIN.post(()->finish(score));
                        }catch(RuntimeException | OutOfMemoryError invalid){
                            MAIN.post(()->finish(null));
                        }finally{frame.recycle();}
                    });
                }catch(RuntimeException | OutOfMemoryError invalid){finish(null);}
            }
        }
        Shot shot=new Shot();
        schedule(shot.timeout,3500);
        try{service.takeScreenshotOfWindow(window,service.getMainExecutor(),shot);}
        catch(RuntimeException denied){shot.finish(null);}
    }
    static final class Score {
        final byte[] jpeg;
        final int value;
        Score(byte[] jpeg,int value){this.jpeg=jpeg;this.value=value;}
    }
    static Score encode(Bitmap frame,boolean manual){
        return encode(frame,manual,false,null);
    }
    static Score encode(Bitmap frame,boolean manual,boolean retro,Auto plan){
        int width=frame.getWidth(),height=frame.getHeight();
        if(width<320 || height<180 || height>width || (long)width*height>10000000L)return null;
        Bitmap sample=Bitmap.createScaledBitmap(frame,GameFrameScore.WIDTH,GameFrameScore.HEIGHT,true);
        int[] pixels=new int[GameFrameScore.WIDTH*GameFrameScore.HEIGHT];
        sample.getPixels(pixels,0,GameFrameScore.WIDTH,0,0,GameFrameScore.WIDTH,GameFrameScore.HEIGHT);
        sample.recycle();
        int score=GameFrameScore.rank(pixels,manual,retro);
        if(score<0 || (plan!=null && !plan.improves(score)))return null;
        Bitmap image=width<=1280?frame:Bitmap.createScaledBitmap(frame,1280,Math.max(1,1280*height/width),true);
        try{
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(!image.compress(Bitmap.CompressFormat.JPEG,88,out))return null;
            return new Score(out.toByteArray(),score);
        }finally{if(image!=frame)image.recycle();}
    }
    private void save(int ticket,Score frame,BooleanSupplier authorized){
        boolean manual=authorized!=null;
        String expected=manual?null:auto.key;
        IO.execute(()->{
            String published=null;
            try{
                if(!live(ticket))return;
                if(!manual && !eligible(expected))return;
                if(uri.equals(library.uri(game)) && (!manual || authorized.getAsBoolean())){
                    String key=GameMetadata.importBytes(service,frame.jpeg);
                    if(library.capturedArt(game,key,manual,expected,()->live(ticket) &&
                            uri.equals(library.uri(game)) && (manual?authorized.getAsBoolean():enabled(service))))
                        published=key;
                }
            }catch(Exception | OutOfMemoryError ignored){/* Keep the previous artwork. */}
            String result=published;
            MAIN.post(()->{
                if(!live(ticket))return;
                if(manual){report(result!=null);return;}
                if(result!=null)auto.published(result,frame.value);
                sample(ticket);
            });
        });
    }
    private void report(boolean saved){
        manualBusy=false;
        Toast.makeText(service,saved?"已设为《"+game.title+"》的封面":"未保存封面，请换个画面再试",Toast.LENGTH_SHORT).show();
    }
}
