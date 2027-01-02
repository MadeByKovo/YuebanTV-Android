package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** CoverPanel V2, matched to the 265 control page. The signed companion supplies
 * the view hierarchy and selectors. All callbacks run in the allowed cover task. */
final class CoverV2 {
    static final String UI="local.yueban.cover.UI";
    private final CoverHost host;
    private final Activity owner;
    final View root;
    private final CoverPages pages;
    private final LocalReturn localReturn;
    private final Back back;
    private final android.util.LongSparseArray<Long> heldPad=new android.util.LongSparseArray<>();
    private final AudioManager audio;
    private final SharedPreferences prefs;
    private boolean arrows;
    private boolean released;
    private int tab=-1;
    private long feedbackUntil;
    CoverPadTouch activePad;

    static Context layoutContext(Context context, Display panel){
        try{
            Context peer=context.createPackageContext(CoverExtension.PKG,Context.CONTEXT_RESTRICTED);
            android.graphics.Rect bounds=context.getSystemService(WindowManager.class).getCurrentWindowMetrics().getBounds();
            int width=bounds.width(),height=bounds.height();
            if(width<=0 || height<=0){
                Point size=new Point();panel.getRealSize(size);width=size.x;height=size.y;
            }
            // Match the original 374dp cover width even under Samsung compatibility scaling.
            Configuration config=ScreenPreferences.forWindow(peer.getResources().getConfiguration(),
                    width,height,Math.round(width*160f/374f),100);
            return new ContextThemeWrapper(peer.createConfigurationContext(config),android.R.style.Theme_Material_NoActionBar);
        }catch(android.content.pm.PackageManager.NameNotFoundException unavailable){
            throw new IllegalStateException(unavailable);
        }
    }
    static Insets panelInsets(Insets safe,boolean flip){
        return flip ? Insets.of(safe.right,safe.bottom,safe.left,safe.top) : safe;
    }
    // The platform may invoke Dialog.onBackPressed directly, without sending
    // a KeyEvent. Its default implementation would cancel the entire session.
    private static final class PanelDialog extends Dialog {
        Back back;
        PanelDialog(Activity owner,int theme){super(owner,theme);}
        @Override public void onBackPressed(){if(back!=null)back.invoke();}
    }
    private static final class PanelPresentation extends Presentation {
        Back back;
        PanelPresentation(Activity owner,Display panel,int theme){super(owner,panel,theme);}
        @Override public void onBackPressed(){if(back!=null)back.invoke();}
    }
    static Dialog window(Activity owner,Display panel,int theme){
        return ScreenRoute.target(owner)==panel.getDisplayId()
                ? new PanelDialog(owner,theme) : new PanelPresentation(owner,panel,theme);
    }
    CoverV2(CoverHost host,Activity owner,Dialog window,View root){
        this.host=host;this.owner=owner;this.root=root;
        prefs=CoverExtension.prefs(owner);
        audio=owner.getSystemService(AudioManager.class);
        pages=new CoverPages(owner,(FrameLayout)view("apps"),(FrameLayout)view("more"),()->select(0),
                this::flip,host::exitControl,host::restore,this::openSetup,this::feedback,host::orient);
        back=new Back(this::backTarget,pages::pendingLaunch,this::performBack);
        root.setRotation(prefs.getBoolean("restoredFlip",false)?180:0);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            Insets safe=Insets.max(insets.getInsetsIgnoringVisibility(WindowInsets.Type.displayCutout()),
                    insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.mandatorySystemGestures()));
            // Apply the physical camera/gesture edge once, exactly as CoverPanel V2.
            Insets pad=panelInsets(safe,v.getRotation()==180);
            v.setPadding(dp(8)+pad.left,dp(2)+pad.top,dp(8)+pad.right,dp(2)+pad.bottom);
            return insets;
        });
        click("settings",()->select(2));
        click("status",()->select(2));
        // Keep the signed companion's slot and styling, overriding its legacy label.
        TextView fullscreenButton=text("play");
        fullscreenButton.setText("全屏");
        fullscreenButton.setContentDescription(fullscreenButton.getText());
        click("play",this::fullscreen);
        for(int i=0;i<3;i++){int n=i;click("tab"+i,()->select(n));}
        localReturn=owner instanceof CoverRemoteActivity ? new LocalReturn(root,()->{
            if(!released && host.valid()){
                android.util.Log.i("YuebanCover","Local return on cover");
                host.close();
            }
        }) : null;
        for(int i=1;i<=7;i++){int n=i;click("key"+i,()->host.send(n));}
        String[] keys={"UP","DOWN","LEFT","RIGHT"};
        for(int i=0;i<keys.length;i++)view("key"+(i+1)).setOnTouchListener(new CoverPadTouch(this,keys[i]));
        click("pad",()->host.send(5));
        view("pad").setOnTouchListener(new CoverPadTouch(this));
        click("minus",()->{host.volume(-1);volume();});
        click("plus",()->{host.volume(1);volume();});
        arrows=prefs.getBoolean("selection",true);
        click("mode",()->{arrows=!arrows;prefs.edit().putBoolean("selection",arrows).apply();mode();});
        if(window instanceof PanelDialog)((PanelDialog)window).back=back;
        if(window instanceof PanelPresentation)((PanelPresentation)window).back=back;
        if(owner instanceof CoverRemoteActivity){
            CoverRemoteActivity activity=(CoverRemoteActivity)owner;
            activity.back=back;
            activity.panel=this;
        }
        window.setOnKeyListener((d,key,e)->back.key(e) || padKey(e));
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        mode();volume();
    }
    private int backTarget(){
        if(released || tab<0 || !root.isShown())return Back.NONE;
        return tab==0 ? remoteTarget() : Back.PAGE;
    }
    private int remoteTarget(){
        int id=host.output();
        if(id!=CoverHost.outputId(owner) || !host.valid())return Back.NONE;
        if(id==Display.INVALID_DISPLAY && !(owner instanceof CoverRemoteActivity))return Back.LOCAL;
        if(id<0)return Back.NONE;
        return (owner instanceof CoverRemoteActivity ? SamsungCoverInput.controls(owner,id) : host.remoteReady(id))
                ? id : Back.NONE;
    }
    private void performBack(int target){
        if(released)return;
        if(target==Back.PAGE){
            if(!pages.back(host::pendingBack))select(0);
        }else if(target==Back.LOCAL)host.close();
        else if(target==Back.CONFIRMED)host.pendingBack();
        else if(target>=0)host.send(6);
        else if(remoteVisible())feedback("电视暂时无法响应返回，请检查连接");
    }
    // Match a complete physical press in the same tab and on the same output.
    // Always consume the return family here, even if the target has disappeared.
    static final class Back {
        static final int CONFIRMED=-4,NONE=-3,PAGE=-2,LOCAL=-1;
        private final IntSupplier target;
        private final Supplier<Object> pending;
        private final IntConsumer perform;
        private final android.util.LongSparseArray<Press> held=new android.util.LongSparseArray<>();
        private static final class Press {
            final long down;
            final int destination;
            final Object launch;
            boolean confirmed;
            Press(long down,int destination,Object launch){
                this.down=down;this.destination=destination;this.launch=launch;
            }
        }
        Back(IntSupplier target,Supplier<Object> pending,IntConsumer perform){
            this.target=target;this.pending=pending;this.perform=perform;
        }
        static boolean matches(int code){return RemoteKeys.normalize(code,false)==KeyEvent.KEYCODE_BACK;}
        void cancel(){held.clear();}
        // A launch may become visible between DOWN and UP. Keep only the
        // matching launch's press when its confirmation opens the remote.
        void pageChanged(Object confirmed){
            for(int i=held.size()-1;i>=0;i--){
                Press p=held.valueAt(i);
                if(confirmed!=null && p.launch==confirmed)p.confirmed=true;
                else held.removeAt(i);
            }
        }
        void invoke(){
            cancel();
            if(!PhoneRemoteInput.dispatchingKey())perform.accept(target.getAsInt());
        }
        boolean key(KeyEvent event){
            if(!matches(event.getKeyCode()))return false;
            long id=((long)event.getDeviceId()<<32)|(event.getKeyCode()&0xffffffffL);
            int action=event.getAction();
            if(event.isCanceled() || !event.hasNoModifiers() || PhoneRemoteInput.dispatchingKey()){
                held.remove(id);
                return true;
            }
            if(action==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0){
                held.remove(id);
                int destination=target.getAsInt();
                Object launch=destination==PAGE ? pending.get() : null;
                // A synthesized TV key must never be sent around a second time.
                if(destination>=0 || launch!=null){
                    InputDevice device=event.getDevice();
                    if(event.getDeviceId()<=0 || (device!=null && device.isVirtual()))return true;
                }
                held.put(id,new Press(event.getDownTime(),destination,launch));
            }else if(action==KeyEvent.ACTION_UP){
                Press press=held.get(id);
                if(press==null || press.down!=event.getDownTime())return true;
                held.remove(id);
                int now=target.getAsInt();
                if(press.confirmed){
                    cancel();
                    if(now>=0)perform.accept(CONFIRMED);
                }else if(press.destination==now && (now!=PAGE || press.launch==pending.get())){
                    perform.accept(now);
                }
            }
            return true;
        }
    }
    // In concurrent mode One UI can supply no navigation bar on display 1.
    // Bind only the tab strip and its bottom inset. Coordinates here have
    // already been transformed by the optional 180 degree root rotation.
    static final class LocalReturn implements View.OnTouchListener {
        private final View root;
        private final View[] tabs=new View[3];
        private final TextView back;
        private final float slop,rise;
        private final Runnable hide=this::restore;
        private View origin;
        private float x,y;
        private boolean moved,released;

        LocalReturn(View root,Runnable exit){
            this.root=root;
            Context context=root.getContext();
            slop=ViewConfiguration.get(context).getScaledTouchSlop();
            rise=Math.max(slop,14*root.getResources().getDisplayMetrics().density);
            for(int i=0;i<tabs.length;i++)tabs[i]=root.findViewWithTag("tab"+i);
            LinearLayout row=(LinearLayout)tabs[0].getParent();
            back=new TextView(context);
            back.setTag("localBack");
            back.setText("返回小屏桌面");
            back.setGravity(Gravity.CENTER);
            back.setTextSize(16);
            back.setTextColor(0xfff1f5fa);
            back.setBackgroundColor(0xff314e64);
            back.setVisibility(View.GONE);
            back.setOnClickListener(v->{
                if(released || back.getVisibility()!=View.VISIBLE)return;
                restore();
                exit.run();
            });
            row.addView(back,new LinearLayout.LayoutParams(0,-1,1));
            for(View tab:tabs)tab.setOnTouchListener(this);
            root.setOnTouchListener(this);
        }
        private void restore(){
            back.removeCallbacks(hide);
            back.setVisibility(View.GONE);
            for(View tab:tabs)tab.setVisibility(View.VISIBLE);
        }
        private void cancel(){
            if(origin!=null)origin.setPressed(false);
            origin=null;
        }
        @Override public boolean onTouch(View v,MotionEvent e){
            if(released)return false;
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_CANCEL || e.getPointerCount()!=1){
                cancel();
                return true;
            }
            if(action==MotionEvent.ACTION_DOWN){
                if(origin!=null){cancel();return true;}
                if(v==root && e.getY()<root.getHeight()-root.getPaddingBottom())return false;
                origin=v;x=e.getX();y=e.getY();moved=false;
                if(v!=root)v.setPressed(true);
                return true;
            }
            if(origin!=v)return true;
            float dx=Math.abs(e.getX()-x),up=y-e.getY();
            if(dx>slop || Math.abs(up)>slop){moved=true;v.setPressed(false);}
            if(action==MotionEvent.ACTION_UP){
                cancel();
                if(up>=rise && up>dx){
                    for(View tab:tabs)tab.setVisibility(View.GONE);
                    back.setVisibility(View.VISIBLE);
                    back.removeCallbacks(hide);
                    back.postDelayed(hide,4000);
                    back.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                }else if(!moved && v!=root)v.performClick();
            }
            return true;
        }
        void release(){
            released=true;
            cancel();
            restore();
            root.setOnTouchListener(null);
            for(View tab:tabs)tab.setOnTouchListener(null);
            back.setOnClickListener(null);
        }
    }
    private int dp(int n){return Math.round(n*root.getResources().getDisplayMetrics().density);}
    private View view(String tag){return Objects.requireNonNull(root.findViewWithTag(tag),tag);}
    private TextView text(String tag){return (TextView)view(tag);}
    private void click(String tag,Runnable action){
        view(tag).setOnClickListener(v->{
            if(released||!host.valid())return;
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            action.run();
        });
    }
    private void flip(){
        boolean f=root.getRotation()!=180;
        prefs.edit().putBoolean("restoredFlip",f).apply();
        root.setRotation(f?180:0);root.requestApplyInsets();
    }
    void select(int index){
        if(released || index==tab)return;
        if(tab==0)host.cancelHongguo();
        fullscreenRequest=null;
        cancelSetup();
        back.pageChanged(index==0 ? pages.confirmedLaunch() : null);
        heldPad.clear();
        if(activePad!=null)activePad.cancel();
        tab=index;
        String[] tags={"remote","apps","more"};
        for(int i=0;i<3;i++){
            view(tags[i]).setVisibility(index==i?View.VISIBLE:View.GONE);
            view("tab"+i).setSelected(index==i);
        }
        pages.show(index);
        host.pageChanged(index);
    }
    private void mode(){
        if(activePad!=null)activePad.cancel();
        text("mode").setText(arrows?"切换滑动":"切换方向键");
        view("dpad").setVisibility(arrows?View.VISIBLE:View.GONE);
        view("pad").setVisibility(arrows?View.GONE:View.VISIBLE);
    }
    boolean launchPending(){return pages.pendingLaunch()!=null;}
    void disconnected(){
        cancelInput();
        pages.disconnected();
        clearFeedback();
    }
    void clearFeedback(){feedbackUntil=0;}
    void cancelInput(){
        fullscreenRequest=null;
        cancelSetup();
        back.cancel();
        heldPad.clear();
        if(activePad!=null)activePad.cancel();
    }
    boolean remoteVisible(){return !released && tab==0 && root.isShown();}
    // The Activity and dialog can trade focus during one physical press.
    // Share its identity across both windows, but leave local page navigation alone.
    boolean padKey(KeyEvent event){
        if(!remoteVisible() || PhoneRemoteInput.dispatchingKey() || event.getDeviceId()<=0)return false;
        InputDevice device=event.getDevice();
        if(device==null || device.isVirtual())return false;
        long key=((long)event.getDeviceId()<<32)|(event.getKeyCode()&0xffffffffL);
        Long down=heldPad.get(key);
        boolean same=down!=null && down==event.getDownTime();
        if(same && (event.getAction()==KeyEvent.ACTION_UP || event.isCanceled()))heldPad.remove(key);
        return forwardPad(event,remoteTarget()>=0,button->{
            if(same)return;
            heldPad.put(key,event.getDownTime());
            host.send(button);
        });
    }
    static boolean forwardPad(KeyEvent event,boolean ready,java.util.function.IntConsumer send){
        // host.send synthesizes a complete down/up pair. Never relay its virtual keys.
        if(!ready || event.getDeviceId()<=0 || !event.hasNoModifiers())return false;
        int button;
        switch(event.getKeyCode()){
            case KeyEvent.KEYCODE_DPAD_UP:button=1;break;
            case KeyEvent.KEYCODE_DPAD_DOWN:button=2;break;
            case KeyEvent.KEYCODE_DPAD_LEFT:button=3;break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:button=4;break;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:button=5;break;
            default:return false;
        }
        if(event.getAction()==KeyEvent.ACTION_UP)return true;
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        if(!event.isCanceled() && event.getRepeatCount()==0)send.accept(button);
        return true;
    }
    void control(String command){
        int index=Arrays.asList("UP","DOWN","LEFT","RIGHT").indexOf(command);
        if(remoteVisible() && index>=0)host.send(index+1);
    }
    void feedback(String message){
        if(released)return;
        feedbackUntil=SystemClock.elapsedRealtime()+3500;
        text("status").setText(message);
        if(tab!=0)CoverExtension.toast(owner,message);
    }
    void update(String state){
        if("控制异常".equals(state) || "未连接 HDMI".equals(state))feedbackUntil=0;
        if(!released && SystemClock.elapsedRealtime()>=feedbackUntil)text("status").setText(state);
        volume();
    }
    private void volume(){
        if(audio==null){text("volume").setText("媒体音量不可用");return;}
        int level=audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        int percent=Math.round(level*100f/Math.max(1,audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)));
        text("volume").setText("媒体音量 "+percent+"%");
        ((ProgressBar)view("bar")).setProgress(percent,true);
    }
    private Runnable cancelOpening;
    private void cancelSetup(){
        Runnable cancel=cancelOpening;
        cancelOpening=null;
        if(cancel!=null)cancel.run();
    }
    private void openSetup(String mode){
        if(released || tab!=2 || cancelOpening!=null)return;
        int display=host.playerDisplay(), sink=host.output();
        if(display==Display.INVALID_DISPLAY){
            feedback("请接好 HDMI 并恢复双屏后再试");
            return;
        }
        long serial=SamsungCoverInput.lease(owner,sink);
        long connection=DisplaySession.connection(owner);
        host.prepareSetup();
        feedback("正在打开"+("setup-wizard".equals(mode)?"设置向导":"故障排查")+"…");
        cancelOpening=RemoteSetup.openCover(owner.getApplicationContext(),mode,sink,display,
                ()->!released && tab==2 && host.output()==sink && host.playerDisplay()==display
                        && connection==DisplaySession.connection(owner)
                        && (!SamsungCoverInput.controller(owner) || serial>=0 && serial==SamsungCoverInput.lease(owner,sink)),
                error->{
                    cancelOpening=null;
                    if(released || tab!=2)return;
                    if(error!=null){feedback(error);return;}
                    feedback("已连接");
                    select(0);
                });
    }
    // The worker checks this token again immediately before clicking the player.
    private volatile Object fullscreenRequest;
    private long fullscreenUntil;
    private void fullscreen(){
        if(!remoteVisible() || fullscreenRequest!=null || SystemClock.uptimeMillis()<fullscreenUntil)return;
        int display=host.playerDisplay(), sink=host.output();
        if(display==Display.INVALID_DISPLAY){feedback("请连接 HDMI 并在电视上打开视频");return;}
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(service==null){feedback("请先开启悦伴的应用遥控无障碍服务");return;}
        Object request=new Object();
        fullscreenRequest=request;
        service.watch.manual();
        CoverFullscreen.request(owner,service,display,sink,()->fullscreenRequest==request,message->{
            if(fullscreenRequest!=request)return;
            fullscreenRequest=null;
            if(!remoteVisible() || host.output()!=sink || host.playerDisplay()!=display)return;
            if(CoverFullscreen.CLICKED.equals(message))fullscreenUntil=SystemClock.uptimeMillis()+650;
            feedback(message);
        });
    }
    void release(){
        released=true;
        cancelInput();
        if(owner instanceof CoverRemoteActivity){
            CoverRemoteActivity activity=(CoverRemoteActivity)owner;
            if(activity.back==back)activity.back=null;
            if(activity.panel==this)activity.panel=null;
        }
        if(localReturn!=null)localReturn.release();
        pages.release();
    }
}
