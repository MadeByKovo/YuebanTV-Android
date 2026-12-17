package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.*;
import java.util.*;

/** CoverPanel V2, matched to the 265 control page. The signed companion supplies
 * the view hierarchy and selectors. All callbacks run in the allowed cover task. */
final class CoverV2 {
    static final String UI="local.yueban.cover.UI";
    private final CoverHost host;
    private final Activity owner;
    final View root;
    private final CoverPages pages;
    private final LocalReturn localReturn;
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
    CoverV2(CoverHost host,Activity owner,Dialog window,View root){
        this.host=host;this.owner=owner;this.root=root;
        prefs=CoverExtension.prefs(owner);
        audio=owner.getSystemService(AudioManager.class);
        pages=new CoverPages(owner,(FrameLayout)view("apps"),(FrameLayout)view("more"),()->select(0),
                this::flip,host::close,host::restore,this::media,this::feedback,host::orient);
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
        click("play",()->media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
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
        window.setOnKeyListener((d,key,e)->{
            if(key!=KeyEvent.KEYCODE_BACK && remoteVisible() && !PhoneRemoteInput.dispatchingKey()){
                // The cover dialog can own hardware focus even when HDMI shows the TV home.
                InputDevice device=e.getDevice();
                if(device!=null && !device.isVirtual() && host.valid()){
                    int id=CoverHost.outputId(owner);
                    boolean ready=id>1 && (owner instanceof CoverRemoteActivity
                            ? CoverSession.controls(owner,id) : PhoneRemoteInput.coverReady(id));
                    if(forwardPad(e,ready,host::send))return true;
                }
            }
            if(key!=KeyEvent.KEYCODE_BACK || tab==0)return false;
            if(e.getAction()==KeyEvent.ACTION_UP && !e.isCanceled() && !pages.back())select(0);
            return true;
        });
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        mode();volume();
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
        if(activePad!=null)activePad.cancel();
        tab=index;
        String[] tags={"remote","apps","more"};
        for(int i=0;i<3;i++){
            view(tags[i]).setVisibility(index==i?View.VISIBLE:View.GONE);
            view("tab"+i).setSelected(index==i);
        }
        if(index!=0)pages.show(index);
    }
    private void mode(){
        if(activePad!=null)activePad.cancel();
        text("mode").setText(arrows?"切换滑动":"切换方向键");
        view("dpad").setVisibility(arrows?View.VISIBLE:View.GONE);
        view("pad").setVisibility(arrows?View.GONE:View.VISIBLE);
    }
    boolean remoteVisible(){return !released && tab==0 && root.isShown();}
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
    private void media(int key){
        if(released || !host.valid() || audio==null)return;
        if(key!=KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && key!=KeyEvent.KEYCODE_MEDIA_NEXT && key!=KeyEvent.KEYCODE_MEDIA_PREVIOUS)return;
        try{
            if(key==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && owner instanceof CoverRemoteActivity){
                int output=CoverHost.outputId(owner);
                if(!CoverSession.controls(owner,output))return;
                if(playerToggle(output,-1,0))return;
            }
            KeyEvent down=new KeyEvent(KeyEvent.ACTION_DOWN,key);
            audio.dispatchMediaKeyEvent(down);
            audio.dispatchMediaKeyEvent(KeyEvent.changeAction(down,KeyEvent.ACTION_UP));
            feedback("已发送媒体按键");
        }catch(RuntimeException unavailable){feedback("无法控制当前媒体");}
    }
    // Hongguo 7.4.3 has a separate full-screen player. Its Audio session
    // accepts media keys without pausing. Only this cover action uses the UI.
    private long toggleUntil;
    static boolean samePlayer(int expected,int window,int display,String pkg,Rect bounds,boolean video){
        return window>=0 && (expected<0 || expected==window) && display==Display.DEFAULT_DISPLAY
                && HongguoPhoneFocus.PACKAGE.equals(pkg) && video && !bounds.isEmpty()
                && bounds.left==0 && bounds.top==0 && bounds.width()>bounds.height();
    }
    static boolean centerPlayButton(Rect screen,Rect button,boolean clickable){
        return clickable && screen.contains(button) && !button.isEmpty()
                && button.contains(screen.centerX(),screen.centerY())
                && button.width()<=screen.height()/4 && button.height()<=screen.height()/4;
    }
    private static boolean playerSurface(AccessibilityNodeInfo root,Rect screen){
        List<AccessibilityNodeInfo> nodes=root.findAccessibilityNodeInfosByViewId(HongguoPhoneFocus.PACKAGE+":id/i3q");
        try{
            for(AccessibilityNodeInfo n:nodes){
                Rect r=new Rect();n.getBoundsInScreen(r);
                if(n.isVisibleToUser() && r.contains(screen.centerX(),screen.centerY()))return true;
            }
            return false;
        }finally{for(AccessibilityNodeInfo n:nodes)n.recycle();}
    }
    private static AccessibilityNodeInfo innerPlayer(PhoneRemoteAccessibility service){
        android.util.SparseArray<List<AccessibilityWindowInfo>> all=service.getWindowsOnAllDisplays();
        try{
            List<AccessibilityWindowInfo> inner=all.get(Display.DEFAULT_DISPLAY);
            if(inner!=null)for(AccessibilityWindowInfo w:inner){
                if(w.getDisplayId()!=Display.DEFAULT_DISPLAY)return null;
                if(w.getType()==AccessibilityWindowInfo.TYPE_APPLICATION)return w.getRoot();
                if(w.isFocused() || w.isActive())return null;
            }
            return null;
        }finally{
            for(int i=0;i<all.size();i++)for(AccessibilityWindowInfo w:all.valueAt(i))w.recycle();
        }
    }
    private boolean playerToggle(int output,int expected,int attempt){
        PhoneRemoteAccessibility service=PhoneRemoteAccessibility.connected;
        if(service==null || Build.VERSION.SDK_INT<30)return false;
        if(attempt==0 && SystemClock.uptimeMillis()<toggleUntil)return true;
        AccessibilityNodeInfo video=null;
        try{
            video=innerPlayer(service);
            if(video==null || !HongguoPhoneFocus.PACKAGE.contentEquals(String.valueOf(video.getPackageName())))return false;
            int window=video.getWindowId();
            Rect screen=new Rect();video.getBoundsInScreen(screen);
            if(!samePlayer(expected,window,Display.DEFAULT_DISPLAY,String.valueOf(video.getPackageName()),
                    screen,playerSurface(video,screen)))return false;
            if(PhoneRemoteAccessibility.episodeGridVisible(video)){feedback("请先收起选集");return true;}
            List<AccessibilityNodeInfo> buttons=video.findAccessibilityNodeInfosByViewId(HongguoPhoneFocus.PACKAGE+":id/dd");
            try{
                for(AccessibilityNodeInfo button:buttons){
                    Rect r=new Rect();button.getBoundsInScreen(r);
                    if(!centerPlayButton(screen,r,button.isClickable()) || !HongguoPhoneFocus.reachable(button,screen)
                            || !"android.widget.ImageView".contentEquals(String.valueOf(button.getClassName())))continue;
                    boolean clicked=button.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                    toggleUntil=SystemClock.uptimeMillis()+200;
                    feedback(clicked?"已点击播放 / 暂停":"播放器未响应");
                    android.util.Log.i("YuebanCover","Player control activated="+clicked);
                    return true;
                }
            }finally{for(AccessibilityNodeInfo b:buttons)b.recycle();}
            // Reveal once away from the toggle. Never send a blind second tap.
            if(attempt==0){
                if(!service.gesture(Display.DEFAULT_DISPLAY,false,screen.width()*.40f,screen.exactCenterY(),0,0)){
                    feedback("请先显示播放控件");return true;
                }
                toggleUntil=SystemClock.uptimeMillis()+1200;
            }
            if(attempt<5){
                root.postDelayed(()->{
                    if(!released && host.valid() && service==PhoneRemoteAccessibility.connected
                            && SystemClock.uptimeMillis()<toggleUntil && CoverSession.controls(owner,output))
                        playerToggle(output,window,attempt+1);
                },attempt==0?240:140);
            }else feedback("未找到红果播放控件");
            return true;
        }catch(RuntimeException changed){
            feedback("播放窗口已变化，请重试");return true;
        }finally{if(video!=null)video.recycle();}
    }
    void release(){
        released=true;
        if(localReturn!=null)localReturn.release();
        if(activePad!=null)activePad.cancel();
        pages.release();
    }
}
