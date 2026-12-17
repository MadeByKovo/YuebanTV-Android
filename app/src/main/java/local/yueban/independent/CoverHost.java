package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.*;

/**
 * One UI can accept a display-1 start and then defer the foreign task to display 0.
 * Keep the window in the already allowed task. Only the signed peer supplies the
 * RemoteViews layout. No peer classes or pending intents are loaded here.
 */
final class CoverHost implements DisplayManager.DisplayListener {
    static final String LAYOUT="local.yueban.cover.LAYOUT";
    private static WeakReference<CoverHost> current=new WeakReference<>(null);
    private static WeakReference<Activity> closed=new WeakReference<>(null);
    private static int closedOutput=Display.INVALID_DISPLAY;
    private final Activity owner;
    private final Dialog window;
    private final View root;
    private final DisplayManager displays;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final long installedAt;
    private CoverV2 ui;
    private CoverTv projection;
    private boolean first=true,attempted=false;
    private int output=Display.INVALID_DISPLAY;
    private static CoverTv presentation(int id){
        CoverHost host=current.get();
        if(host==null||host.stopped||host.output!=id)return null;
        CoverTv p=host.projection;
        return p!=null && p.id==id && p.isShowing() && p.home.projected==p?p:null;
    }
    static HomeActivity tvHome(int id){
        CoverTv tv=presentation(id);
        return tv==null?null:tv.home;
    }
    static View tvRoot(int id){
        CoverTv tv=presentation(id);
        return tv==null?null:tv.getWindow().peekDecorView();
    }
    static boolean homeKey(int id){
        HomeActivity h=tvHome(id);
        if(h==null)return false;
        h.coverHome();
        return true;
    }
    private boolean userClosed;
    private boolean stopped;
    private final Runnable poll=this::refresh;
    private final Runnable verify=this::verifyTv;

    static boolean hasLayout(PackageInfo peer){
        return peer!=null && CnbRelease.code(peer)>=2 && peer.applicationInfo!=null
                && peer.applicationInfo.metaData!=null && peer.applicationInfo.metaData.getInt(LAYOUT)!=0;
    }
    static Display television(Context context){
        Display d=DeviceCapabilities.mirrorDisplay(context);
        return d!=null && d.getDisplayId()!=CoverExtension.COVER && DeviceCapabilities.wiredMirror(d)?d:null;
    }
    static int outputId(Context context){
        Display d=television(context);
        return d==null?Display.INVALID_DISPLAY:d.getDisplayId();
    }
    static boolean showing(){
        CoverHost h=current.get();
        return h!=null&&!h.stopped&&h.window.isShowing();
    }
    static boolean suppressed(Activity owner){
        if(closed.get()!=owner)return false;
        if(outputId(owner)==closedOutput)return true;
        closed.clear();
        return false;
    }
    static void reset(){
        closed.clear();
        CoverHost h=current.get();
        if(h!=null)h.stop();
    }
    static void leaving(Activity a){
        CoverHost h=current.get();
        if(h!=null && h.owner==a)h.stop();
        if(closed.get()==a)closed.clear();
    }
    static String show(Activity a,Display panel,PackageInfo peer){
        if(showing())return null;
        CoverHost h=null;
        try{
            h=new CoverHost(a,panel,peer);
            h.window.show();
            closed.clear();
            current=new WeakReference<>(h);
            // On a physical device the decor can be unattached until the first
            // traversal. Validate its actual display only once the view is attached.
            h.window.getWindow().getDecorView().post(h::attached);
            return null;
        }catch(RuntimeException e){
            if(h!=null)h.stop();
            android.util.Log.w("YuebanCover","Cannot attach cover window",e);
            return "未能显示扩展，请在小副屏打开悦伴并检查组件更新";
        }
    }

    private int attachChecks;
    private void attached(){
        if(stopped||current.get()!=this||!window.isShowing())return;
        if(!onPanel()){
            // Attachment can span multiple traversals during a fold. A timeout is
            // not a user dismissal and must never populate closed/closedOutput.
            if(!userClosed && ++attachChecks<4 && CoverExtension.panel(owner)!=null
                    && !CoverExtension.locked(owner)){
                main.postDelayed(this::attached,100);
                return;
            }
            if(!userClosed && owner instanceof HomeActivity){
                HomeActivity home=(HomeActivity)owner;
                home.coverStartup.failed();
                Display actual=window.getWindow().getDecorView().getDisplay();
                android.util.Log.w("YuebanCover","Attach failed, owner="+ScreenRoute.target(owner)
                        +" decor="+(actual==null?-1:actual.getDisplayId()));
                if(!home.coverStartup.allowed())CoverExtension.toast(owner,"副屏窗口未就绪，请重新打开悦伴");
            }else if(!userClosed)CoverExtension.toast(owner,"副屏窗口未就绪，请从小副屏打开悦伴");
            stop();
            return;
        }
        if(owner instanceof HomeActivity)((HomeActivity)owner).coverStartup.attached();
        android.util.Log.i("YuebanCover","Attached on cover, output="+outputId(owner));
        displays.registerDisplayListener(this,main);
        refresh();
    }
    private CoverHost(Activity a, Display panel,PackageInfo peer){
        owner=a;
        installedAt=peer.lastUpdateTime;
        displays=a.getSystemService(DisplayManager.class);
        int theme=android.R.style.Theme_Material_NoActionBar;
        window=ScreenRoute.target(a)==CoverExtension.COVER
                ?new Dialog(a,theme):new Presentation(a,panel,theme);
        Window w=window.getWindow();
        w.setTitle("YuebanCover");
        w.setStatusBarColor(0xff101a27);
        w.setNavigationBarColor(0xff101a27);
        w.setDecorFitsSystemWindows(false);
        boolean v2=peer.applicationInfo.metaData.getInt(CoverV2.UI)==2;
        Context layout=v2?CoverV2.layoutContext(window.getContext(),panel):window.getContext();
        FrameLayout frame=new FrameLayout(layout);
        if(v2){
            WindowManager.LayoutParams params=w.getAttributes();
            params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            params.setFitInsetsTypes(0);
            w.setAttributes(params);
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_FULLSCREEN);
            w.getDecorView().setSystemUiVisibility(5894);
            w.setStatusBarColor(0xff101c2b);
            w.setNavigationBarColor(0xff101c2b);
        }
        frame.setBackgroundColor(0xff101a27);
        if(!v2)frame.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);
            return insets;
        });
        RemoteViews template=new RemoteViews(CoverExtension.PKG,peer.applicationInfo.metaData.getInt(LAYOUT));
        root=template.apply(layout,frame);
        frame.addView(root,new FrameLayout.LayoutParams(-1,-1));
        window.setContentView(frame);
        w.setLayout(-1,-1);
        window.setOnCancelListener(d->userClosed=true);
        window.setOnDismissListener(d->stop());
        if(v2){ui=new CoverV2(this,a,window,root);return;}
        view("close").setOnClickListener(v->close());
        for(int i=1;i<=7;i++){
            int key=i;
            view("key"+i).setOnClickListener(v->send(key));
        }
        view("minus").setOnClickListener(v->volume(-1));
        view("plus").setOnClickListener(v->volume(1));
        View pad=view("pad");
        pad.setOnClickListener(v->send(5));
        pad.setOnTouchListener(new View.OnTouchListener(){
            float x,y;
            public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:x=e.getX();y=e.getY();v.setPressed(true);break;
                    case MotionEvent.ACTION_CANCEL:v.setPressed(false);break;
                    case MotionEvent.ACTION_UP:
                        v.setPressed(false);
                        int key=gesture(e.getX()-x,e.getY()-y,12*v.getResources().getDisplayMetrics().density);
                        if(key==5)v.performClick();else send(key);
                }
                return true;
            }
        });
    }
    static int gesture(float dx,float dy,float threshold){
        if(Math.max(Math.abs(dx),Math.abs(dy))<threshold)return 5;
        return Math.abs(dx)>Math.abs(dy)?(dx>0?4:3):(dy>0?2:1);
    }
    private View view(String tag){return Objects.requireNonNull(root.findViewWithTag(tag),tag);}
    private TextView label(String tag){return (TextView)view(tag);}
    private boolean onPanel(){
        Display d=window.getWindow().getDecorView().getDisplay();
        return d!=null && d.getDisplayId()==CoverExtension.COVER && d.isValid();
    }
    boolean valid(){
        if(stopped||owner.isFinishing()||owner.isDestroyed()||!onPanel()||!CoverExtension.enabled(owner)
                ||CoverExtension.locked(owner)||CoverExtension.panel(owner)==null)return false;
        PackageInfo peer=CoverExtension.installed(owner);
        return hasLayout(peer)&&peer.lastUpdateTime==installedAt;
    }
    private void stop(){
        if(stopped)return;
        stopped=true;
        main.removeCallbacksAndMessages(null);
        displays.unregisterDisplayListener(this);
        if(ui!=null)ui.release();
        detachTv();
        if(current.get()==this){
            current.clear();
            if(userClosed){
                closed=new WeakReference<>(owner);
                closedOutput=output;
            }
        }
        if(window.isShowing())window.dismiss();
        if(owner instanceof CoverRemoteActivity)CoverSession.closed((CoverRemoteActivity)owner,userClosed);
    }
    void close(){userClosed=true;stop();}
    private void detachTv(){
        CoverTv previous=projection;
        projection=null;
        if(previous!=null){
            previous.setOnDismissListener(null);
            if(previous.home.projected==previous)previous.home.project(null);
            if(previous.isShowing())previous.dismiss();
        }
    }
    void orient(int direction){
        if(!controlsAvailable() || projection==null){
            if(ui!=null)ui.feedback("当前电视窗口不支持旋转");
            return;
        }
        if(direction!=0&&direction!=1&&direction!=3)return;
        projection.configure(direction);
        projection.home.project(projection);
    }
    void restore(){
        if(!valid()){stop();return;}
        detachTv();
        first=true;
        refresh();
    }
    private void present(Display tv){
        if(!(owner instanceof HomeActivity) || projection!=null || !DeviceCapabilities.isPresentation(tv)
                || ScreenRoute.target(owner)!=CoverExtension.COVER || !DeviceCapabilities.wiredMirror(tv))return;
        try{
            HomeActivity home=(HomeActivity)owner;
            CoverTv p=new CoverTv(home,tv);
            projection=p;
            p.setOnDismissListener(d->{
                if(projection==p){detachTv();if(!stopped)state("电视未就绪");}
            });
            p.show();
            home.project(p);
            p.getWindow().getDecorView().post(()->{
                if(!stopped && p==projection && PhoneRemoteInput.coverReady(output))state("已连接");
            });
        }catch(RuntimeException unavailable){
            android.util.Log.w("YuebanCover","HDMI presentation unavailable",unavailable);
            detachTv();
        }
    }
    private void state(String message){
        if(ui!=null)ui.update(message);
        else label("title").setText("已连接".equals(message)?"电视遥控":message);
    }
    private void refresh(){
        main.removeCallbacks(poll);
        if(!valid()){stop();return;}
        Display tv=television(owner);
        int next=tv==null?Display.INVALID_DISPLAY:tv.getDisplayId();
        if(first || next!=output){
            first=false;attempted=false;
            main.removeCallbacks(verify);
            detachTv();
            output=next;
            boolean wired=tv!=null;
            if(ui!=null)ui.select(wired?0:1);
            else{
                view("remote").setVisibility(wired?View.VISIBLE:View.GONE);
                view("apps").setVisibility(wired?View.GONE:View.VISIBLE);
                if(!wired)shortcuts();
            }
            state(wired?"正在连接电视…":ui!=null?"未连接 HDMI":"常用应用");
        }
        if(owner instanceof CoverRemoteActivity){
            if(!CoverSession.controls(owner,output)){stop();return;}
            state("已连接");
            main.postDelayed(poll,2000);
            return;
        }
        if(tv!=null){
            if(!attempted && DeviceCapabilities.isPresentation(tv)){
                attempted=true;
                if(ScreenRoute.target(owner)==CoverExtension.COVER && !PhoneRemoteInput.coverReady(output)
                        && !ScreenRoute.openTelevisionHome(owner,tv))present(tv);
                main.postDelayed(verify,1800);
            }
            if(PhoneRemoteInput.coverReady(output))state("已连接");
            else if(!main.hasCallbacks(verify))state("电视未就绪");
        }else if(ui!=null)ui.update("未连接 HDMI");
        main.postDelayed(poll,2000);
    }
    private void verifyTv(){
        if(owner instanceof CoverRemoteActivity)return;
        if(!valid()){stop();return;}
        Display tv=television(owner);
        if(tv==null || output!=tv.getDisplayId())return;
        if(projection==null && !PhoneRemoteInput.coverReady(output))present(tv);
        state(PhoneRemoteInput.coverReady(output)?"已连接":"电视未就绪");
    }
    private boolean controlsAvailable(){
        if(!valid()){stop();return false;}
        return output!=Display.INVALID_DISPLAY && output==outputId(owner);
    }
    void send(int action){
        if(!controlsAvailable())return;
        if(owner instanceof CoverRemoteActivity){CoverSession.key(owner,output,action);return;}
        try{PhoneRemoteInput.coverKey(owner,output,action);}
        catch(PhoneSetupConfig.InputError e){CoverExtension.toast(owner,e.getMessage());}
        catch(RuntimeException e){CoverExtension.toast(owner,"请确认电视已连接并重新打开悦伴");}
    }
    void volume(int step){
        if(!controlsAvailable())return;
        try{owner.getSystemService(AudioManager.class).adjustStreamVolume(AudioManager.STREAM_MUSIC,step,0);}
        catch(RuntimeException e){CoverExtension.toast(owner,"当前无法调整音量");}
    }
    private void shortcuts(){
        int count=0;
        Set<ComponentName> seen=new HashSet<>();
        PackageManager pm=owner.getPackageManager();
        for(String pin:new HomeStore(owner).pins()){
            ComponentName n=ComponentName.unflattenFromString(pin);
            if(n==null||CoverExtension.PKG.equals(n.getPackageName())||owner.getPackageName().equals(n.getPackageName())||!seen.add(n))continue;
            try{
                ActivityInfo info=pm.getActivityInfo(n,0);
                if(!info.exported||!info.enabled)continue;
                TextView item=label("app"+count);
                item.setText(info.loadLabel(pm));
                item.setOnClickListener(v->{
                    if(!valid() || television(owner)!=null || !new HomeStore(owner).pins().contains(pin))return;
                    try{
                        Intent i=Intent.makeMainActivity(n);
                        if(!owner.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(owner,CoverExtension.COVER,i))
                            throw new SecurityException();
                        owner.startActivity(i,ActivityOptions.makeBasic().setLaunchDisplayId(CoverExtension.COVER).toBundle());
                    }catch(RuntimeException denied){CoverExtension.toast(owner,"该应用无法在副屏打开");}
                });
                item.setVisibility(View.VISIBLE);
                if(++count==6)break;
            }catch(PackageManager.NameNotFoundException|SecurityException ignored){}
        }
        view("empty").setVisibility(count==0?View.VISIBLE:View.GONE);
        for(int i=count;i<6;i++)view("app"+i).setVisibility(View.GONE);
    }
    private void changed(){main.removeCallbacks(poll);main.postDelayed(poll,120);}
    public void onDisplayChanged(int id){changed();}
    public void onDisplayAdded(int id){changed();}
    public void onDisplayRemoved(int id){if(id==CoverExtension.COVER)stop();else changed();}
}
