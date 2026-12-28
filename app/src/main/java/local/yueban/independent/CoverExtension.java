package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Optional, independently replaceable companion. No code is loaded from the peer. */
final class CoverExtension {
    static final String PKG="local.yueban.coverextension";
    static final String PANEL=PKG+".PanelActivity";
    static final String PERMISSION="local.yueban.android.permission.COVER";
    static final String PROTOCOL="local.yueban.cover.API";
    static final String STORE="cover_extension_v1";
    static final int API=1;
    static final int COVER=1;
    static final ComponentName TARGET=new ComponentName(PKG,PANEL);
    static SharedPreferences prefs(Context c){return c.getSharedPreferences(STORE,0);}
    static boolean enabled(Context c){return prefs(c).getBoolean("enabled",false);}
    static boolean supportedDevice(String model){return model!=null && model.startsWith("SM-F731");}
    static boolean valid(PackageInfo p) {
        if(p==null||!PKG.equals(p.packageName)||CnbRelease.code(p)<1||p.applicationInfo==null
                ||!p.applicationInfo.enabled||p.applicationInfo.metaData==null
                ||p.applicationInfo.metaData.getInt(PROTOCOL)!=API||p.activities==null
                ||(p.applicationInfo.flags&(ApplicationInfo.FLAG_DEBUGGABLE|ApplicationInfo.FLAG_TEST_ONLY))!=0)return false;
        for(ActivityInfo a:p.activities) if(PANEL.equals(a.name)&&a.exported&&a.enabled
                &&PERMISSION.equals(a.permission))return true;
        return false;
    }
    static PackageInfo installed(Context c){
        if(BuildConfig.COEXIST_TEST||Build.VERSION.SDK_INT<30)return null;
        try{
            PackageManager pm=c.getPackageManager();
            PackageInfo p=pm.getPackageInfo(PKG,PackageManager.GET_ACTIVITIES|PackageManager.GET_META_DATA
                    |PackageManager.GET_SIGNING_CERTIFICATES);
            android.content.pm.Signature[] s=CnbRelease.signers(p);
            if(!valid(p)||s==null||s.length!=1||!BuildConfig.UPDATE_CERT.equals(CnbRelease.certificateDigest(s[0]))
                    ||pm.checkSignatures(c.getPackageName(),PKG)!=PackageManager.SIGNATURE_MATCH)return null;
            return p;
        }catch(Exception ignored){return null;}
    }
    static boolean independentOutput(Context c,Display sink){
        return supportedDevice(Build.MODEL) && enabled(c) && DeviceCapabilities.wiredMirror(sink)
                && CoverHost.hasLayout(installed(c));
    }
    static boolean wired(Context c){
        Display d=DeviceCapabilities.mirrorDisplay(c);
        return d!=null&&d.getDisplayId()!=COVER&&DeviceCapabilities.wiredMirror(d);
    }
    static Display panel(Context c){
        if(!supportedDevice(Build.MODEL)||Build.VERSION.SDK_INT<30)return null;
        Display d=c.getSystemService(DisplayManager.class).getDisplay(COVER);
        if(d==null||!d.isValid()||d.getState()!=Display.STATE_ON||DeviceCapabilities.wiredMirror(d))return null;
        String info=d.toString();
        if(info.contains("type VIRTUAL")||info.contains("type WIFI")||info.contains("type OVERLAY"))return null;
        return d;
    }
    static boolean locked(Context c){
        KeyguardManager k=c.getSystemService(KeyguardManager.class);
        return k==null||k.isKeyguardLocked()||k.isDeviceLocked();
    }
    static void toast(Context c,String s){Toast.makeText(c,s,Toast.LENGTH_LONG).show();}
    static String launch(Activity a){
        PackageInfo peer=installed(a);
        if(peer==null||!enabled(a))return "请先安装并启用悦伴副屏扩展";
        if(!supportedDevice(Build.MODEL))return "此版本支持 Galaxy Z Flip5";
        if(locked(a))return "请先解锁手机";
        Display cover=panel(a);
        if(cover==null)return "请先点亮折叠副屏，再打开扩展";
        if(CoverHost.hasLayout(peer))return CoverHost.show(a,cover,peer);
        if(ScreenRoute.target(a)==COVER)return "请在副屏扩展中检查组件更新，安装 1.1 或更高版本";
        // Manual compatibility for the original, activity-only extension.
        Intent i=new Intent().setComponent(TARGET).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try{
            if(!a.getSystemService(ActivityManager.class).isActivityStartAllowedOnDisplay(a,COVER,i))
                return "系统未允许在副屏打开扩展，请检查副屏应用权限";
            a.startActivity(i,ActivityOptions.makeBasic().setLaunchDisplayId(COVER).toBundle());
            return null;
        }catch(RuntimeException denied){return "系统未能打开副屏，请确认副屏已亮起并允许应用运行";}
    }
    // One handoff per foreground inner-screen session. On One UI the inner
    // task briefly resumes at unlock, then sleeps behind the system cover home.
    static boolean defaultHome(Context c){
        Intent home=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        return WiredHomeRotation.ownsDefaultHome(c,c.getPackageManager().resolveActivity(home,PackageManager.MATCH_DEFAULT_ONLY));
    }
    static final class Handoff {
        private boolean foreground;
        private int output=Display.INVALID_DISPLAY;
        private int claimed=Display.INVALID_DISPLAY;
        private boolean recorded,requiresDefault;
        private long until;
        void focused(int display){
            cancel();
            foreground=display==Display.DEFAULT_DISPLAY;
        }
        void cancel(){foreground=recorded=requiresDefault=false;claimed=output=Display.INVALID_DISPLAY;}
        void rememberOrigin(HomeActivity a){
            if(recorded)return;
            recorded=true;
            requiresDefault=defaultHome(a);
        }
        boolean owns(int id){return id>1 && (id==output || id==claimed);}
        boolean valid(HomeActivity a,long now){
            int id=output>1?output:claimed;
            if(id>1 && requiresDefault && !defaultHome(a)){
                CoverSession.lostDefault(a,id);
                return false;
            }
            return id>1 && now<=until && !a.isFinishing() && !a.isDestroyed() && enabled(a)
                    && ScreenRoute.target(a)==Display.DEFAULT_DISPLAY && !CoverHost.showing()
                    && !CoverSession.blocksHome(id);
        }
        void leavingInner(long now,int wired){
            if(!foreground)return;
            foreground=false;
            output=wired;
            until=now+45000;
        }
        boolean pending(long now){return output!=Display.INVALID_DISPLAY && now<=until;}
        boolean take(long now,int wired,boolean innerOff,boolean ready){
            if(!pending(now) || wired!=output){cancel();return false;}
            if(!innerOff || !ready)return false;
            claimed=output;
            output=Display.INVALID_DISPLAY;
            return true;
        }
    }
    private static boolean handoffReady(HomeActivity a){
        PowerManager power=a.getSystemService(PowerManager.class);
        Display inner=a.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        return power!=null && power.isInteractive() && inner!=null && inner.getState()==Display.STATE_OFF
                && panel(a)!=null && !locked(a);
    }
    static void handoff(HomeActivity a){
        Handoff h=a.coverHandoff;
        long now=SystemClock.elapsedRealtime();
        if(!h.pending(now))return;
        h.rememberOrigin(a);
        if(!h.valid(a,now)){h.cancel();return;}
        if(CoverSession.observing(h.output))return;
        if(!h.take(now,CoverHost.outputId(a),true,handoffReady(a)))return;
        if(!CoverHost.hasLayout(installed(a)))return;
        if(CoverSession.deferHome(a))return;
        openCoverHome(a,0);
    }
    static void openCoverHome(HomeActivity a,long failedTicket){
        Handoff h=a.coverHandoff;
        long now=SystemClock.elapsedRealtime();
        if(!h.valid(a,now) || !handoffReady(a) || !CoverHost.hasLayout(installed(a)))return;
        int id=CoverHost.outputId(a);
        // A fast failure can arrive before the first 180 ms Home callback.
        if(failedTicket>0 && h.pending(now) && !h.take(now,id,true,true))return;
        if(id<=1 || h.claimed!=id)return;
        h.cancel();
        try{
            Intent i=Intent.makeMainActivity(new ComponentName(a,HomeActivity.class));
            if(failedTicket>0)CoverSession.markFallback(i,failedTicket,h.until);
            new DisplayRouter(a).launchPublic(i,COVER);
            android.util.Log.i("YuebanCover","Requested cover home after fold");
        }catch(RuntimeException denied){
            android.util.Log.w("YuebanCover","Cover handoff not permitted",denied);
        }
    }
    // A migrated Samsung task may retain the inner screen's window context.
    // Recreate only the foreground home, at most once until a successful attach.
    static final class Startup {
        private static final String KEY="coverWindowRebound";
        static final String ORIGIN="local.yueban.android.coverFallback";
        String fallback;
        private int origin;
        private boolean rebound,recreating;
        private int failures;
        void created(int display,Bundle state){
            origin=display;
            rebound=state!=null && state.getBoolean(KEY);
        }
        void source(Intent intent,Bundle state){
            fallback=state!=null && state.containsKey(ORIGIN)?state.getString(ORIGIN)
                    :intent==null?null:intent.getStringExtra(ORIGIN);
        }
        void save(Bundle state){state.putBoolean(KEY,rebound);state.putString(ORIGIN,fallback);}
        boolean rebind(int target){
            if(target!=COVER || rebound || recreating || (origin!=Display.DEFAULT_DISPLAY && failures==0))return false;
            rebound=recreating=true;
            return true;
        }
        boolean fromCover(){return origin==COVER && !recreating;}
        boolean rebindInner(int target, boolean innerOn, boolean coverOff){
            if(!fromCover() || target!=Display.DEFAULT_DISPLAY || !innerOn || !coverOff)return false;
            rebound=false;
            recreating=true;
            return true;
        }
        boolean allowed(){return !recreating && failures<2;}
        void failed(){failures++;}
        void retry(){failures=0;}
        void attached(){origin=COVER;rebound=false;retry();}
    }
    static boolean route(HomeActivity a){
        if(!enabled(a)||a.isFinishing()||a.isDestroyed()||!a.hasWindowFocus())return false;
        int target=ScreenRoute.target(a);
        // Samsung can move the task but leave new Dialog roots attached to the
        // sleeping cover. Recreate once on the active inner display, before menus.
        if(a.coverStartup.fromCover() && (target==Display.DEFAULT_DISPLAY || target==COVER)
                && supportedDevice(Build.MODEL) && !locked(a)){
            DisplayManager dm=a.getSystemService(DisplayManager.class);
            Display inner=dm.getDisplay(Display.DEFAULT_DISPLAY), cover=dm.getDisplay(COVER);
            Display decor=a.getWindow().getDecorView().getDisplay();
            int actual=decor!=null ? decor.getDisplayId() : target;
            if(CoverHost.hasLayout(installed(a)) && a.coverStartup.rebindInner(
                    target==Display.DEFAULT_DISPLAY ? target : actual,
                    inner!=null && inner.getState()==Display.STATE_ON,
                    cover==null || cover.getState()==Display.STATE_OFF)){
                CoverHost.leaving(a);
                android.util.Log.i("YuebanCover","Rebinding home on inner after display transition");
                a.recreate();
                return true;
            }
        }
        if(panel(a)==null || locked(a) || CoverHost.showing() || CoverHost.suppressed(a))return false;
        if(target!=COVER || !a.coverStartup.allowed())return false;
        PackageInfo peer=installed(a);
        if(peer==null)return false;
        if(CoverHost.hasLayout(peer) && a.coverStartup.rebind(target)){
            android.util.Log.i("YuebanCover","Rebinding home on cover after display transition");
            a.recreate();
            return true;
        }
        CoverSession.Route route=CoverSession.route(a);
        if(route==CoverSession.Route.STOP)return false;
        if(route==CoverSession.Route.COMPATIBILITY)android.util.Log.i("YuebanCover","One compatibility retry from cover root");
        if(route!=CoverSession.Route.PRESENT && CoverSession.manual(a))return true;
        String error=launch(a);
        if(error!=null){a.coverStartup.failed();toast(a,error);}
        return false;
    }
    static void manage(Activity a,View anchor){
        PackageInfo p=installed(a);
        if(p==null){toast(a,"组件不可用，请重新查询安装码");return;}
        LinearLayout content=new LinearLayout(a);content.setOrientation(LinearLayout.VERTICAL);
        SettingsUi.padDialogBody(content);
        TextView note=new TextView(a);note.setTextColor(SettingsUi.ink(a));note.setTextSize(15);
        note.setText("Galaxy Z Flip5 · "+p.versionName+"（"+CnbRelease.code(p)+"）\n接入 HDMI 时显示遥控器，断开后显示常用应用。关闭扩展不会删除数据。");
        SettingsUi.addDialogRow(content,note);
        Switch toggle=new Switch(a);toggle.setText("启用副屏扩展");toggle.setTextColor(SettingsUi.ink(a));
        toggle.setChecked(enabled(a));SettingsUi.addDialogRow(content,toggle);
        Button open=new Button(a);open.setText("打开副屏");SettingsUi.button(open);open.setEnabled(toggle.isChecked());
        SettingsUi.addDialogRow(content,open);
        Button update=new Button(a);update.setText("检查组件更新");SettingsUi.button(update);
        SettingsUi.addDialogRow(content,update);
        AlertDialog sheet=SettingsUi.dialog(a,true).setTitle("悦伴副屏扩展").setView(content).setNegativeButton("关闭",null).create();
        toggle.setOnCheckedChangeListener((button,on)->{
            prefs(a).edit().putBoolean("enabled",on).apply();open.setEnabled(on);CoverHost.reset();
            MirrorSettings.connected(a);
            if(on&&panel(a)!=null)open.performClick();
        });
        open.setOnClickListener(v->{
            if(a instanceof HomeActivity)((HomeActivity)a).coverStartup.retry();
            String error=launch(a);
            if(error==null)sheet.dismiss();
            else toast(a,error);
        });
        update.setOnClickListener(v->{sheet.dismiss();new InstallCodeDialog(a,anchor,true).show();});
        sheet.setOnDismissListener(d->{if(anchor.isShown())anchor.requestFocusFromTouch();});
        sheet.setOnShowListener(d->toggle.requestFocusFromTouch());sheet.show();
    }
    static boolean legacy(String pkg){
        return "local.yueban.independent".equals(pkg)||"local.coverpanel".equals(pkg);
    }
    static void offer(InstallCode code,boolean onlyCover){
        if(onlyCover&&!PKG.equals(code.pkg))throw new SecurityException("安装码不属于副屏扩展");
        if(PKG.equals(code.pkg)&&(!BuildConfig.UPDATE_CERT.equals(code.cert)||Build.VERSION.SDK_INT<30))
            throw new SecurityException("组件证书或系统不兼容");
    }
    static void remember(Context c,InstallCode code){
        if(PKG.equals(code.pkg))prefs(c).edit().putString("pendingCode",code.code).putLong("pending",code.version).apply();
    }
}
