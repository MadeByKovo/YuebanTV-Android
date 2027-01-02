package local.yueban.independent;

import android.app.*;
import local.yueban.independent.TvDesktop.Action;
import local.yueban.independent.FeatureRuntime.Feature;
import local.yueban.independent.FeatureRuntime.Mode;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public class HomeActivity extends Activity implements DisplayManager.DisplayListener {
    private HomeStore store;
    CoverTv projected;
    // Bind only the TV hierarchy to its display resources. The remote has its own
    // cover context. Never change the application or system density.
    @Override public android.content.res.Resources getResources(){
        return projected==null?super.getResources():projected.resources;
    }
    @Override public View getCurrentFocus(){
        return projected==null?super.getCurrentFocus():projected.getWindow().getCurrentFocus();
    }
    void project(CoverTv next){
        if(projected!=null)projected.dismissQuick();
        stopAerial();
        if(next!=null && projected==null)setContentView(new FrameLayout(this));
        projected=next;
        if(resumed && !isFinishing() && !isDestroyed())render();
    }
    void prepareTvInput(View decor){
        if(projected==null || root==null || root.getRootView()!=decor)return;
        for(java.util.List<View> row:focusRows)for(View v:row)CoverTv.keepFocus(v);
        if(root.findFocus()!=null)return;
        if(familyDesktop!=null){familyDesktop.restore(focus.get("family"));return;}
        MaterialHome desktop=materialDesktop();
        String tag=desktop!=null?materialPosition.tag:focus.get(page);
        View chosen=tag==null?null:root.findViewWithTag(tag);
        if(chosen==null || !chosen.isShown() || !chosen.isFocusable() || !chosen.isEnabled()){
            chosen=root.findViewWithTag(desktop!=null?"material:nav-"+materialPosition.section:"nav:"+navigationSelection());
        }
        if(chosen!=null && chosen.isShown()){
            CoverTv.keepFocus(chosen);
            chosen.requestFocus();
        }
    }
    void coverHome(){
        if(projected!=null)projected.dismissQuick();
        // Save before selecting the startup page. The outgoing desktop can
        // still have the quick button focused until the next layout.
        saveMaterial();
        history.clear();appsExpanded=false;expanded=false;page=navigationPreferences().startup();
        if(materialSelected())startMaterial();
        else focus.remove(page);
        renderContent(false);
    }

    private HomeWeatherController weather;
    private HomeOverview homeOverview;
    private boolean startupRoutingComplete;
    private View settingsBehindChild;
    private String settingsChildSummary;

    private String visibleConnectionSummary(){
        if(settingsHub!=null && root.findViewWithTag("setting:phone-remote")!=null)
            return hubValue("phone-remote")+" / "+remoteAccessibilityStatus();
        if(root.findViewWithTag("settings:quick:wifi")!=null)return networkSummary();
        if(root.findViewWithTag("setting:remote-permission")!=null)return remoteAccessibilityStatus();
        return "";
    }

    private boolean rememberSettingsBehindChild(){
        if(!page.equals("settings") && !page.equals("settings_all"))return false;
        settingsBehindChild=root;
        settingsChildSummary=visibleConnectionSummary();
        return true;
    }

    private void openSetup(boolean checks) {
        openSetup(new Intent(this,PhonePairActivity.class)
                .putExtra(OrdinarySetup.MODE,checks?"system-check":"setup-wizard"),null);
    }

    void openSetup(Intent intent,Bundle options) {
        rememberSettingsBehindChild();
        boolean mirror=(posterStyle!=null || materialPalette!=null) && MonitorLayout.enabled(this) && layout().width>layout().height;
        if(mirror)intent.putExtra(PhonePairActivity.MIRRORED,true);
        startActivity(AmbientControlGlass.child(this,intent),options);
        openingMirroredChild=mirror;
    }

    private void openPhonePairing() { openPhonePairing(false); }
    private void openPhonePairing(boolean fromQuick) {
        Intent intent=AmbientControlGlass.child(this,new Intent(this,PhonePairActivity.class));
        if(rememberSettingsBehindChild() || materialSettingsOpen())intent.putExtra(PhonePairActivity.FROM_SETTINGS,true);
        boolean mirror=(posterStyle!=null || materialPalette!=null) && MonitorLayout.enabled(this) && layout().width>layout().height;
        if(mirror)intent.putExtra(PhonePairActivity.MIRRORED,true);
        if(fromQuick)startActivityForResult(intent,QUICK_PAIR);
        else startActivity(intent);
        openingMirroredChild=mirror;
    }

    private boolean setupHomeRequest;
    private void preparePhoneEdition() {
        if (!resumed || isFinishing()) return;
        startupRoutingComplete = false;
        if (setupHomeRequest) {
            setupHomeRequest = false;
            if (SetupReturn.resumeHome(this)) return;
        }
        observeOutput();
        if (getSharedPreferences("welcome", MODE_PRIVATE).getBoolean("pending", false)) {
            getSharedPreferences("welcome", MODE_PRIVATE).edit().putBoolean("pending", false).apply();
            startActivity(new Intent(this, PhonePairActivity.class).putExtra("welcome", true));
        } else {
            startupRoutingComplete = true;
            checkStartupUpdate();
        }
    }
    private void observeOutput() {
        if (resumed && !isFinishing() && !isDestroyed()) DisplaySession.observe(this);
    }

    boolean canPromptForUpdate() {
        return !BuildConfig.COEXIST_TEST && startupRoutingComplete && resumed && !isFinishing()
                && hasWindowFocus() && !appsExpanded && !materialSettingsOpen() && NavigationPreferences.PAGE_IDS.contains(page);
    }

    private void checkStartupUpdate() {
        if (canPromptForUpdate()) UpdateCenter.automatic(this);
    }

    private Bundle settingsState=new Bundle();
    private Bundle pageOffsets=new Bundle();
    private ScrollView trackedViewport;
    private String trackedPage;
    private boolean restoringSettingsFocus;
    private void rememberViewport(){
        if(trackedViewport instanceof SettingsPanel.PanelScrollView)
            pageOffsets.putInt(trackedPage,((SettingsPanel.PanelScrollView)trackedViewport).position());
        else if(trackedViewport!=null && trackedViewport.isLaidOut())pageOffsets.putInt(trackedPage,trackedViewport.getScrollY());
    }
    private void trackSettingsViewport(String tag){
        SettingsPanel.PanelScrollView scroll=root.findViewWithTag(tag);
        trackedViewport=scroll;
        trackedPage=tag;
        if(pageOffsets.containsKey(tag))scroll.restorePosition(pageOffsets.getInt(tag));
    }
    private void restoreViewport(){
        for(String tag:new String[]{"browse:viewport","game:viewport","game:cover-grid","picker:viewport"}){
            ScrollView target=root.findViewWithTag(tag);
            if(target==null)continue;
            trackedViewport=target;
            trackedPage=basePage().equals("choose")?"choose":page;
            int offset=pageOffsets.getInt(trackedPage);
            if(offset>0)target.post(()->{if(trackedViewport==target)target.scrollTo(0,offset);});
            return;
        }
    }
    private DesktopSettings settingsHub;
    private MinimalPanels minimalDetail;
    private boolean minimalDetailActive(){
        return settingsSurface() && (familyMode==null||!familyMode.enabled()) && MinimalCover.active(this);
    }
    boolean minimalPanelsActive(){
        return localMinimalShown() || (minimalDetail!=null && minimalDetailActive());
    }
    private TvDesktop desktopPrefs;
    private FamilyMode familyMode;
    private FamilyDesktop familyDesktop;

    private void editFamilyMode(){
        if(!catalog.loaded()){
            catalog.retryIfFailed();
            toast("正在读取应用，请稍后再试");
            return;
        }
        FamilyDesktop.configure(this,familyMode,()->desktopPrefs.decorate(this,catalog.entries()),this::switchFamilyMode);
    }
    private void switchFamilyMode(){
        history.clear();
        settingsState.remove("quick.depth");
        settingsState.remove("quick.origin");
        appsExpanded=false;
        expanded=false;
        confirmedTab=null;
        focus.remove("family");
        page=familyMode.enabled()?"home":navigationPreferences().startup();
        render();
    }
    private DrawerFolders folders;
    private TvDockMove dockMove;
    private List<AppCatalog.Entry> desktopApps=Collections.emptyList();
    private boolean tvPoster(){return renderedStyle==AppleTvStyle.TELEVISION && !ScreenRoute.cover(this);}
    boolean wideSettings(){return tvPoster() && layout().twoPane();}
    private boolean hiddenOnDesktop(String id){return desktopPrefs.hidden(id);}
    private SystemBarsSettings systemBars;
    private String barsSummary="管理";
    private boolean barsRowVisible(){
        View row=root.findViewWithTag("setting:system-bars");
        return row!=null && row.isShown();
    }
    private void inspectSystemBars(){
        if(systemBars==null)systemBars=new SystemBarsSettings(this,this::barsRowVisible,value->{
            barsSummary=value;
            if(barsRowVisible())refreshSettingsValues();
        });
        systemBars.inspect();
    }
    private static final int QUICK_PAIR=7314;
    private boolean returnToQuickPair;
    private final Runnable updateHubValues=new Runnable(){
        @Override public void run(){
            if(!resumed || isFinishing() || isDestroyed())return;
            if(settingsHub==null){
                if(materialDesktop()==null || !"settings".equals(materialPosition.section))return;
                if(hasWindowFocus() && !rebuilding && !materialDesktop().refreshSettings()){render();return;}
                handler.postDelayed(this,2000);
                return;
            }
            if(hasWindowFocus() && !rebuilding && !settingsHub.refreshValues()){
                render();
                return;
            }
            handler.postDelayed(this,2000);
        }
    };
    private void scheduleHubValues(){
        handler.removeCallbacks(updateHubValues);
        if(resumed && (settingsHub!=null || (materialHome() && "settings".equals(materialPosition.section))))handler.postDelayed(updateHubValues,2000);
    }

    private boolean hubRoute(){
        return posterStyle!=null && ("settings".equals(page)||"settings_all".equals(page));
    }
    // Use only when the current settings layout and appearance stay the same.
    private void refreshSettingsValues() {
        if(materialDesktop()!=null && materialDesktop().refreshSettings())return;
        if (settingsHub == null || !hubRoute() || !settingsHub.refreshValues()) render();
    }

    private void buildHub(){
        renderedPhoneSettings=phoneSettingsMode();
        DesktopSettings hub=minimalDetail!=null
                ?new MinimalSettings(minimalDetail,settingsState,this::minimalValue,this::minimalAction)
                :tvPoster()
                ?new TvPosterSettings(this,settingsState,this::hubValue,this::hubAction)
                :new PosterSettingsHub(this,settingsState,this::hubValue,this::hubAction);
        settingsHub=hub;
        hub.build(body);
        scheduleHubValues();
        // A withdrawn row needs the attached window to restore D-pad focus from touch mode.
        if(hub instanceof TvPosterSettings && ((TvPosterSettings)hub).wide
                && !((TvPosterSettings)hub).restoringHiddenFamily()){hub.restore();rebuilding=false;return;}
        root.post(()->{if(settingsHub==hub){hub.restore();rebuilding=false;}});
    }
    private String minimalValue(String id){
        if(id.startsWith("info:"))return enabledInfo(id.substring(5))?"开启":"关闭";
        switch(id){
            case "family":if(!FamilyMode.visible())return null;break;
            case "count":return desktopPrefs.count()+" 个";
            case "shape":return TvDesktop.SHAPES[desktopPrefs.shape()];
            case "lock":return desktopPrefs.locked()?"开启":"关闭";
            case "folders":return folders.enabled()?"开启":"关闭";
            case "labels":case "large_labels":
                return getSharedPreferences("minimal_cover",0).getBoolean(id,id.equals("labels"))?"开启":"关闭";
            case "about":return BuildConfig.VERSION_CODE+" 号";
        }
        return hubValue(id);
    }
    private void minimalAction(String id){
        if(minimalDetail==null||!minimalDetailActive())return;
        if(id.startsWith("info:")){
            String key=id.substring(5);boolean on=!enabledInfo(key);
            if(key.equals("weather")){
                FeatureRuntime.get(this).setMode(Feature.WEATHER,on?Mode.ON_DEMAND:Mode.OFF);
                if(on&&info().getString("coords","").isEmpty())chooseWeatherCity();
            }else info().edit().putBoolean(key,on).apply();
        }else switch(id){
            case "count":
                if(desktopPrefs.locked()){toast("请先关闭位置锁定");return;}
                dialog().setTitle("图标数量").setSingleChoiceItems(new String[]{"4 个","5 个","6 个","7 个","8 个"},
                        desktopPrefs.count()-4,(d,i)->{desktopPrefs.count(i+4);d.dismiss();refreshSettingsValues();}).show();
                return;
            case "shape":
                dialog().setTitle("图标样式").setSingleChoiceItems(TvDesktop.SHAPES,desktopPrefs.shape(),
                        (d,i)->{desktopPrefs.shape(i);d.dismiss();refreshSettingsValues();}).show();
                return;
            case "labels":case "large_labels":
                getSharedPreferences("minimal_cover",0).edit().putBoolean(id,!"开启".equals(minimalValue(id))).apply();break;
            case "lock":
                if(desktopPrefs.locked())desktopPrefs.unlock();
                else{
                    List<String> order=dockOrder(true);
                    if(order.isEmpty()){toast("请先显示至少一个应用");return;}
                    desktopPrefs.lock(order);
                }
                break;
            case "folders":folders.enable(!folders.enabled());break;
            case "transfer":desktopTransfer().open();return;
            case "glass":DrawerGlass.settings(this);return;
            case "city":chooseWeatherCity();return;
            case "about":go("about");return;
            case "mirror-picture":openMirrorPicture();return;
            case "pet-enable":go("flippet");return;
            default:hubAction(id);return;
        }
        refreshSettingsValues();
    }
    private String hubValue(String id){
        if(tvPoster())switch(id){
            case "dock":return desktopPrefs.count()+" 个  ·  "+TvDesktop.SHAPES[desktopPrefs.shape()];
            case "family":return familyMode==null?null:familyMode.enabled()?"已开启":"未开启";
            case "visibility":return "隐藏 "+desktopPrefs.hidden().size()+" 个";
            case "controls":return desktopPrefs.controls().size()+" 项";
            case "effects":return hubValue("frost-strength");
        }
        AudioManager audio=getSystemService(AudioManager.class);
        switch(id){
            case "display-info":
            case "mirror":{
                Display d=DeviceCapabilities.settingsMirror(this);
                if(d==null)return id.equals("mirror")?null:"未连接外接屏";
                Display.Mode mode=d.getMode();
                return (DeviceCapabilities.wiredMirror(d)?"HDMI  ·  ":"")+mode.getPhysicalWidth()+" × "+mode.getPhysicalHeight();
            }
            case "about-info":return "悦伴  "+BuildConfig.VERSION_NAME+"（"+BuildConfig.VERSION_CODE+"）";
            case "interface-style":return AppleTvStyle.label(this);
            case "navigation":return navigationPreferences().pages().size()+" 个栏目";
            case "overview-info":return enabledInfo("weather") ? "天气已开" : "天气已关";
            case "launcher": {
                android.content.pm.ResolveInfo home = getPackageManager().resolveActivity(
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
                if (home == null || home.activityInfo == null || "android".equals(home.activityInfo.packageName)) return "";
                return getPackageName().equals(home.activityInfo.packageName) ? "悦伴" : "其他桌面";
            }
            case "feature-management":return (Feature.values().length
                    +FeatureRuntime.get(this).extensions().definitions().size())+" 项";
            case "storage": {
                long available = getFilesDir().getUsableSpace();
                return available > 0 ? "剩余 " + android.text.format.Formatter.formatShortFileSize(this, available) : "";
            }
            case "wifi":return networkSummary();
            case "phone-remote":
                if (!getSharedPreferences("phone_remote_pairing", MODE_PRIVATE).contains("controller")) return "未配对";
                return PhoneRemoteHost.pairedSessionEnabled(this) ? "已配对" : "已暂停";
            case "physical-remote":return new RemoteProfiles(this).visible().size() + " 份配置";
            case "apps":return store.pins().size()+" 个应用";
            case "poster-palette":return AmbientStyle.names()[AmbientStyle.selection(this)];
            case "frost-strength":return AmbientControlGlass.strength(this)+"%";
            case "wallpaper":return wallpapers.summary(aerialWallpaperAllowed());
            case "motion":return store.reduceMotion()?"开启":"关闭";
            case "system-bars":return barsSummary;
            case "scale":return ScreenPreferences.scale(this)+"%";
            case "margin":return ScreenPreferences.safeArea(this)+"%";
            case "direction":return orientationLabel();
            case "volume":return audio.getStreamVolume(AudioManager.STREAM_MUSIC)+" / "+audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            case "mute":return audio.isStreamMute(AudioManager.STREAM_MUSIC)?"开启":"关闭";
            case "remote-permission":return remoteAccessibilityStatus();
            case "wireless-pairing":
                if (Build.VERSION.SDK_INT < 30) return null;
                return WirelessAdbClient.hasSavedIdentity(this) ? "已保存配对" : "未保存配对";
            case "check-update":return BuildConfig.COEXIST_TEST?null:BuildConfig.VERSION_CODE+" 号";
            case "pet-enable":case "pet-interact":case "pet-frequency":case "pet-position":case "pet-sound":
                if(flipPet==null)return null;
                PetSettingsRepository pet=flipPet.settings;
                if(id.equals("pet-enable"))return pet.enabled()?"开启":"关闭";
                if(id.equals("pet-sound"))return pet.sound()?"开启":"关闭";
                if(id.equals("pet-frequency"))return new String[]{"安静","自然","活泼"}[pet.frequency()];
                if(id.equals("pet-position"))return new String[]{"智能避让","优先左侧","优先右侧"}[pet.position()];
                return "";
            default:return "";
        }
    }
    private void hubAction(String id){
        if(tvPoster())switch(id){
            case "display-connection":go("display");return;
            case "dock":case "effects":case "overview-info":case "pet-enable":openShortSettings(id);return;
            case "family":if(familyMode!=null)editFamilyMode();return;
            case "visibility":editDrawerApps();return;
            case "apps":go("manage:pins");return;
            case "controls":go("controls");return;
            case "navigation":go("columns");return;
        }
        switch(id){
            case "interface-style":chooseStyle();break;
            case "navigation":chooseNavigation();break;
            case "overview-info":chooseOverviewInfo();break;
            case "apps":go("manage");break;
            case "launcher":chooseDefaultHome();break;
            case "poster-palette":choosePosterPalette();break;
            case "frost-strength":chooseFrostStrength();break;
            case "wallpaper":go("background:hub");break;
            case "screensaver":system(Settings.ACTION_DREAM_SETTINGS);break;
            case "motion":store.reduceMotion(!store.reduceMotion());break;
            case "scale":screenChoice(true);break;
            case "margin":screenChoice(false);break;
            case "direction":chooseHomeOrientation();break;
            case "mirror":openMirrorPicture();break;
            case "system-bars":inspectSystemBars();break;
            case "calibration":startActivity(AmbientControlGlass.child(this,new Intent(this,ScreenCalibrationActivity.class)));break;
            case "reset-screen":confirmScreenReset();break;
            case "audio-output":showAudioPicker();break;
            case "volume":chooseVolume(getSystemService(AudioManager.class));break;
            case "mute":toggleMediaMute(getSystemService(AudioManager.class));break;
            case "wifi":system(Settings.ACTION_WIFI_SETTINGS);break;
            case "bluetooth":system(Settings.ACTION_BLUETOOTH_SETTINGS);break;
            case "setup-wizard":openSetup(false);break;
            case "system-check":openSetup(true);break;
            case "phone-remote":openPhonePairing();break;
            case "remote-permission":openRemoteAccessibility();break;
            case "wireless-pairing":HongguoDisplay.showWirelessPairing(this);break;
            case "physical-remote":openRemoteMapping();break;
            case "remote-test":showKeyCheck();break;
            case "feature-management":showFeatures();break;
            case "storage":system(Settings.ACTION_INTERNAL_STORAGE_SETTINGS);break;
            case "system":system(Settings.ACTION_SETTINGS);break;
            case "check-update":openUpdates();break;
            case "support":openSupport();break;
            default:if(id.startsWith("pet-")&&flipPet!=null)petAction(id);
        }
    }

    private SettingsPanel settingsPanel;
    private InputTopology topology;
    private boolean renderedTvStyle,renderedMonitor,displayDetailsDirty;
    private boolean renderedPhoneSettings;
    private int renderedDisplayId;
    private record DisplayChoice(long connection,int id,String title,String status,boolean available) {}
    private DisplayChoice renderedDisplayRows;
    private long submittedDisplayConnection=-1;
    private Runnable displayReminder;
    final CoverExtension.Handoff coverHandoff=new CoverExtension.Handoff();
    private final Runnable handoffCheck=()->CoverExtension.handoff(this);
    private void scheduleHandoff(){
        if(!coverHandoff.pending(SystemClock.elapsedRealtime()))return;
        CoverSession.rememberHandoff(this);
        handler.removeCallbacks(handoffCheck);
        handler.postDelayed(handoffCheck,180);
        handler.postDelayed(handoffCheck,850);
        handler.postDelayed(handoffCheck,2200);
    }
    @Override protected void onUserLeaveHint(){
        coverHandoff.cancel();
        super.onUserLeaveHint();
    }
    final CoverExtension.Startup coverStartup=new CoverExtension.Startup();
    // Captured on the UI thread. Workers only read the generation, never the window.
    private volatile int mirrorWindow;
    int mirrorWindow(){return mirrorWindow;}
    private final Runnable innerCheck=()->{
        if(this.resumed && hasWindowFocus() && !isFinishing() && !isDestroyed()
                && ScreenRoute.target(this)==Display.DEFAULT_DISPLAY
                && (CoverExtension.enabled(this) || SharedHdmiPairing.canRecover(this)))
            MirrorSettings.connected(this,"桌面复查");
        else CoverDiagnostics.mirror("桌面复查","未进入","主屏桌面未在前台或未开启自动恢复");
    };
    private void recheckMirror(){
        handler.removeCallbacks(innerCheck);
        handler.postDelayed(innerCheck,1700);
    }
    void recheckUnfolded(long connection,int id,int window){
        if(!resumed || window!=mirrorWindow || handler.hasCallbacks(innerCheck)
                || !DisplaySession.sameConnection(connection) || DisplaySession.connection(this)!=connection
                || SamsungCoverHardware.applied(id,connection))return;
        DisplayRoute route=DisplayRoute.read(this);
        if(route.television()!=null && SamsungMirrorFit.select(this,route,id)==SamsungMirrorFit.UNFOLDED)
            innerCheck.run();
    }
    private final Runnable coverCheck=()->{
        if(this.resumed && !isFinishing() && !isDestroyed())CoverExtension.route(this);
    };
    // Independent of output debouncing: the HDMI connection can predate the fold.
    private void checkCoverAfterTransition(){
        if(!CoverExtension.enabled(this)){
            if(SamsungMirrorFit.flip5() || SharedHdmiPairing.canRecover(this))recheckMirror();
            return;
        }
        handler.removeCallbacks(coverCheck);
        recheckMirror();
        handler.postDelayed(coverCheck,350);
        handler.postDelayed(coverCheck,1400);
        handler.postDelayed(coverCheck,3200);
    }
    private final Runnable ordinaryRefresh=this::refreshOutputNow;
    private Runnable refreshOutput=ordinaryRefresh;
    private DisplaySession.Reopen launchPass;
    private void launchSource(Intent intent,Bundle state){
        discardLaunch();
        coverStartup.source(intent,state);
        if(coverStartup.freshIcon(this,intent))launchPass=CoverSession.icon(this);
    }
    private void discardLaunch(){
        if(launchPass!=null)launchPass.reject();
        launchPass=null;
    }
    // Bind only a fresh launch to its first foreground refresh. The shared
    // display listener and delayed cover checks cannot claim this capability.
    private void scheduleLaunchRefresh(){
        DisplaySession.Reopen pass=launchPass;
        if(pass!=null && resumed && hasWindowFocus()){
            handler.removeCallbacks(refreshOutput);
            refreshOutput=new Runnable(){
                public void run(){
                    if(refreshOutput!=this)return;
                    refreshOutput=ordinaryRefresh;
                    if(launchPass!=pass){refreshOutputNow();return;}
                    launchPass=null;
                    refreshOutputNow(pass);
                }
            };
            handler.postDelayed(refreshOutput,120);
        }else scheduleOutputRefresh();
    }
    private boolean foldBar,oldContrast;
    private int oldNavColor;
    private void foldBackdrop(boolean active){
        if(active==foldBar || android.os.Build.VERSION.SDK_INT<30)return;
        android.view.Window w=getWindow();
        if(active){
            oldNavColor=w.getNavigationBarColor();
            oldContrast=w.isNavigationBarContrastEnforced();
            w.setNavigationBarContrastEnforced(false);
            w.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
        }else{
            w.setNavigationBarColor(oldNavColor);
            w.setNavigationBarContrastEnforced(oldContrast);
        }
        foldBar=active;
    }
    private boolean minimalSurface(){
        return ("home".equals(page)||"library".equals(page)||"pcstream".equals(page)||"games".equals(page))
                && !(familyMode!=null && familyMode.enabled()) && MinimalCover.active(this);
    }
    boolean localMinimalShown(){return body instanceof MinimalCover && minimalSurface();}
    private void refreshOutputNow(){refreshOutputNow(null);}
    private void refreshOutputNow(DisplaySession.Reopen pass){
        if(root==null||!resumed||!hasWindowFocus()||isFinishing()){
            if(pass!=null)pass.reject();
            return;
        }
        observeOutput();
        if(CoverExtension.route(this,pass))return;
        applyHomeOrientation();
        ResponsiveLayout currentLayout=ResponsiveLayout.from(this);
        MaterialHome desktop=renderedClassicGames?materialDesktop():null;
        boolean changed=((body instanceof MinimalCover)!=minimalSurface()) || ((minimalDetail!=null)!=minimalDetailActive())
                || (desktop!=null && desktop.needsWindowUpdate(this))
                || (desktop==null && "home".equals(page) && Flip5Cards.active(this))
                || windowLayout==null || currentLayout.width!=windowLayout.width
                || currentLayout.height!=windowLayout.height || currentLayout.mode!=windowLayout.mode
                || currentLayout.halfFolded!=windowLayout.halfFolded || currentLayout.fontScale!=windowLayout.fontScale
                || renderedTvStyle!=TvHomeStyle.enabled(this) || renderedMonitor!=MonitorLayout.windowOutput(this)
                || renderedDisplayId!=displays.current();
        // A dialog can generate display notifications even when the underlying page hasn't changed.
        boolean details=displayDetailsDirty && (page.equals("settings") && renderedPhoneSettings!=phoneSettingsMode()
                || page.equals("display") && !Objects.equals(renderedDisplayRows,displayRows()));
        displayDetailsDirty=false;
        if(!changed&&!details && (settingsHub==null || settingsHub.refreshValues())){
            recoverInputFocus();return;
        }
        View current=getCurrentFocus();
        if(familyDesktop==null && current!=null&&current.getTag()!=null)focus.put(page,String.valueOf(current.getTag()));
        if(page.equals("games")&&gameSection!=null)gameSection.savePosition();
        render();
    }
    void scheduleOutputRefresh(){
        // A pending icon refresh already observes the output. Display callbacks
        // may not postpone it or enqueue its credential themselves.
        if(refreshOutput!=ordinaryRefresh && launchPass!=null)return;
        handler.removeCallbacks(refreshOutput);
        refreshOutput=ordinaryRefresh;
        handler.postDelayed(refreshOutput,120);
    }

    void recoverInputFocus(){
        if(root==null)return;final FrameLayout frame=root;
        frame.post(()->{if(root!=frame||!resumed||isFinishing()||isDestroyed())return;
            if(mirroredDesktop()){
                recoverMirrorFocus();
                return;
            }
            if(getCurrentFocus()!=null)return;
            if(projected!=null){
                if(!"home".equals(page) || appsExpanded || (materialHome() && !"home".equals(materialPosition.section))
                        || !frame.isLaidOut() || !frame.isShown()
                        || frame.getWindowVisibility()!=View.VISIBLE || !projected.isShowing()
                        || projected.quickRoot()!=null)return;
                View decor=projected.getWindow().peekDecorView();
                if(decor!=null && PhoneRemoteInput.televisionWindow(decor,projected.id,true)==decor)
                    prepareTvInput(decor);
                return;
            }
            if(!hasWindowFocus())return;
            if(familyDesktop!=null){familyDesktop.restore(focus.get("family"));return;}
            ArrayList<View> items=frame.getFocusables(View.FOCUS_FORWARD);
            View chosen=frame.findViewWithTag(materialDesktop()!=null ? materialPosition.tag : focus.getOrDefault(page,""));
            if(chosen==null||!chosen.isShown()||!chosen.isFocusable())chosen=items.isEmpty()?null:items.get(0);
            if(chosen!=null)chosen.requestFocus();
        });
    }
    private boolean mirroredDesktop(){
        return projected==null && CoverSession.active() && getClass()==HomeActivity.class
                && ScreenRoute.target(this)==Display.DEFAULT_DISPLAY && !appsExpanded
                && familyDesktop==null && navigationPreferences().pages().contains(page);
    }
    private static boolean usableItem(View item){
        return item!=null && item.isEnabled() && item.isFocusable() && item.isShown()
                && item.getGlobalVisibleRect(new android.graphics.Rect());
    }
    private boolean focusMirrorItem(View item){
        if(!usableItem(item) || item instanceof EditText)return false;
        if(!item.isInTouchMode() || item.isFocusableInTouchMode())return item.requestFocus();
        mirrorTouchChanged(false);
        CoverTv.keepFocus(item);
        mirrorTouchItem=item;
        if(item.requestFocus())return true;
        mirrorTouchChanged(false);
        return false;
    }
    // A cover touch can have left the entire display group in touch mode
    // before the resumed Home registered its touch mode listener.
    private void recoverMirrorFocus(){
        if(!hasWindowFocus() || !root.isLaidOut() || !root.isShown()
                || root.getWindowVisibility()!=View.VISIBLE || rebuilding)return;
        View active=getCurrentFocus();
        if(active instanceof EditText || usableItem(active))return;
        boolean material=materialDesktop()!=null;
        String tag=material?materialPosition.tag:focus.get(page);
        View saved=tag==null?null:root.findViewWithTag(tag);
        if(focusMirrorItem(saved))return;
        View tab=material?root.findViewWithTag("material:nav-"+materialPosition.section):currentTopTab();
        if(focusMirrorItem(tab))return;
        for(View item:root.getFocusables(View.FOCUS_FORWARD)){
            if(focusMirrorItem(item))return;
        }
    }
    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(!focused){mirrorWindow++;discardLaunch();}
        CoverDiagnostics.focus(this,focused);
        if(topology!=null)topology.log("window-focus="+focused);
        if(getApplication() instanceof RemoteInput)((RemoteInput)getApplication()).homeWindowChanged();
        if(focused && CoverSession.active()){
            CoverHost.confirmReturn();
            CoverSession.homeFocused(this);
        }
        if(focused){observeOutput();coverHandoff.focused(ScreenRoute.target(this));recoverInputFocus();scheduleLaunchRefresh();checkCoverAfterTransition();checkStartupUpdate();}
    }

    private final java.util.List<java.util.List<View>> focusRows=new ArrayList<>();
    private ScrollView browseScroll;
    private GameSection gameSection;
    private boolean renderedClassicGames;
    private String searchQuery="";
    private ClassicGamesSection classicGames;
    private boolean browsePage(){return mediaPage() || page.equals("pcstream") || page.equals("classic")|| page.equals("home")||page.equals("games")||page.equals("library")||page.equals("search");}
    private FoldPosture foldPosture;
    private ResponsiveLayout windowLayout;
    private int drawerScrollY, drawerAnchorOffset, drawerRestoredY;
    private String drawerAnchor;
    private boolean drawerPositionReady;
    private void rememberDrawerPosition(){
        if(!drawerPositionReady || drawerScroll==null || !drawerScroll.isLaidOut())return;
        int y=drawerScroll.getScrollY();
        if(y==drawerRestoredY && drawerAnchor!=null)return;
        LinearLayout grid=(LinearLayout)drawerScroll.getChildAt(0);
        for(int i=0;i<grid.getChildCount();i++){
            View child=grid.getChildAt(i);
            if(!(child instanceof LinearLayout) || child.getBottom()<=y)continue;
            LinearLayout row=(LinearLayout)child;
            if(row.getChildCount()==0 || !(row.getChildAt(0).getTag() instanceof String))continue;
            drawerAnchor=(String)row.getChildAt(0).getTag();
            drawerAnchorOffset=y-row.getTop();
            drawerRestoredY=y;
            drawerScrollY=y;
            break;
        }
    }
    private ScrollView drawerScroll;
    boolean isHalfFolded(){return foldPosture!=null && foldPosture.halfFolded();}
    private ResponsiveLayout layout(){return windowLayout==null?ResponsiveLayout.from(this):windowLayout;}
    @Override protected void onStart(){super.onStart();if(foldPosture==null)foldPosture=new FoldPosture(this,this::scheduleOutputRefresh);if(displays!=null && displays.current()==Display.DEFAULT_DISPLAY)foldPosture.start();}
    @Override protected void onStop(){coverStartup.retry();CoverHost.leaving(this);if(foldPosture!=null)foldPosture.stop();super.onStop();}
    private boolean narrow(){return layout().narrow();}
    private long motionTime(){return store.reduceMotion()||!android.animation.ValueAnimator.areAnimatorsEnabled()?0:160;}

    private HomeWallpaperController wallpapers;
    private DisplayRouter displays;
    private HomeCatalogController catalog;
    private FrameLayout root;
    private TextView appsHint;
    private long dockPressTime = -1;
    private final Runnable hideAppsHint = () -> {
        if (appsHint != null) {
            appsHint.clearAnimation();
            appsHint.setVisibility(View.INVISIBLE);
        }
    };

    private FlipPetController flipPet;
    private LinearLayout body;
    private ImageView wallpaper;
    private final Deque<String> history=new ArrayDeque<>();
    private final Map<String,String> focus=new HashMap<>();
    private String pickerQuery="";
    private int pickerPage=0;
    private PosterMediaSection posterMedia;
    // The focused action and the title it acts on have different lifetimes.
    private Bundle mediaSelection = new Bundle();
    private String page="library", remoteStatus="等待按键";
    private boolean expanded, resumed, rebuilding;
    private final MaterialHome.Position materialPosition=new MaterialHome.Position();
    private MaterialStyle materialPalette;
    private boolean coverDetail;
    private int cp(int n){return Flip5Cards.screenPx(this,n);}
    private int renderedStyle=-1;
    private MaterialHome materialDesktop(){return root==null?null:root.findViewWithTag("material:container");}
    private void saveMaterial(){
        MaterialHome desktop=materialDesktop();
        if(desktop!=null)desktop.savePresentation();
    }
    private void startMaterial(){
        // The Activity hosts the rail on home, including when home itself is hidden.
        String start=navigationPreferences().startup();
        materialPosition.section=start;
        materialPosition.tag="material:nav-"+start;
        page="home";
    }
    void openMaterialDeck(String platform,String destination){
        if(!navigationPreferences().pages().contains("classic"))return;
        classicGames=new ClassicGamesSection(this);
        classicGames.fromMaterial(platform,destination);
        go("classic");
    }
    private boolean materialAvailable(){
        if (isInMultiWindowMode() || ScreenRoute.cover(this)) return false;
        Display display=getWindowManager().getDefaultDisplay();
        return display.getDisplayId()==Display.DEFAULT_DISPLAY || MonitorLayout.publicOutput(display) || Flip5Cards.active(this);
    }
    private boolean materialSelected(){
        return materialAvailable() && AppleTvStyle.classic(this);
    }
    private boolean materialHome(){return page.equals("home") && materialSelected();}
    private MaterialWallpaper.Colors materialColors;
    private MaterialWallpaper materialBackdrop;
    private void chooseMaterialBackground(){
        android.content.SharedPreferences prefs=getSharedPreferences("material_home",0);
        dialog().setTitle("背景显示模式").setSingleChoiceItems(MaterialWallpaper.MODES,MaterialWallpaper.mode(this),(window,index)->{
            MaterialHome desktop=root.findViewWithTag("material:container");
            if(desktop!=null)desktop.savePresentation();
            prefs.edit().putInt("background_mode",index).apply();
            window.dismiss();render();
        }).setNegativeButton("返回",null).show();
    }
    String materialOverviewSummary(){
        java.util.List<String> details=new ArrayList<>();
        if(enabledInfo("date")){
            java.text.SimpleDateFormat date=new java.text.SimpleDateFormat("M月d日 EEEE",java.util.Locale.CHINA);
            details.add(date.format(new java.util.Date()));
        }
        if(enabledInfo("weather"))details.add(overviewWeather());
        return android.text.TextUtils.join("　·　",details);
    }

    void loadMaterialArtwork(Runnable work){worker.execute(work);}
    private int materialThemeIndex(){
        // The unset cover theme defaults to warm sand. Never write a global theme on folding.
        int saved=getSharedPreferences("material_home",0).getInt("theme",Flip5Cards.active(this)?2:0);
        return saved<0 || saved>=MaterialStyle.NAMES.length?1:saved;
    }
    private void materialTheme(){
        android.content.SharedPreferences prefs=getSharedPreferences("material_home",0);
        dialog().setTitle("桌面主题").setSingleChoiceItems(MaterialStyle.NAMES,materialThemeIndex(),(d,i)->{
            MaterialHome desktop=root.findViewWithTag("material:container");
            if(desktop!=null)desktop.savePresentation();
            prefs.edit().putInt("theme",i).apply();d.dismiss();render();
        }).setNegativeButton("返回",null).show();
    }
    private static final String[] MATERIAL_SIZES={"紧凑","标准","大屏","超大"};
    private static final String[] MATERIAL_EFFECTS={"减少","标准","增强"};
    private static final String[] MATERIAL_RAIL={"固定侧栏","动态侧栏"};
    private static final String[] MATERIAL_NAV={"确认切栏","焦点预览"};
    private static final String[] MATERIAL_KEYS={"rail_mode","nav_preview","tv_size","tv_effect"};
    private static final String[][] MATERIAL_CHOICES={MATERIAL_RAIL,MATERIAL_NAV,MATERIAL_SIZES,MATERIAL_EFFECTS};
    private static final String[] MATERIAL_LABELS={"侧栏显示","栏目导航","桌面布局密度","动效等级"};
    private int materialOption(int slot){
        SharedPreferences prefs=getSharedPreferences("material_home",0);
        switch(slot){
            case 0:return prefs.getInt("rail_mode",1)==1?1:0;
            case 1:return prefs.getInt("nav_preview",0)==1?1:0;
            case 2:return MaterialTv.read(this).size;
            default:return MaterialTv.read(this).effect;
        }
    }
    private String materialValue(String id){
        if(id.equals("material-theme"))return MaterialStyle.NAMES[materialThemeIndex()];
        if(id.equals("background-mode"))return MaterialWallpaper.MODES[MaterialWallpaper.mode(this)];
        for(int i=0;i<MATERIAL_KEYS.length;i++)
            if(id.equals("material-"+MATERIAL_KEYS[i]))return MATERIAL_CHOICES[i][materialOption(i)];
        return hubValue(id);
    }
    private void materialAction(String id){
        if(id.equals("material-theme")){materialTheme();return;}
        if(id.equals("background-mode")){chooseMaterialBackground();return;}
        if(id.equals("welcome-guide")){openSetup(false);return;}
        if(id.equals("motion")){store.reduceMotion(!store.reduceMotion());render();return;}
        for(int i=0;i<MATERIAL_KEYS.length;i++){
            if(!id.equals("material-"+MATERIAL_KEYS[i]))continue;
            final int slot=i;
            dialog().setTitle(MATERIAL_LABELS[i]).setSingleChoiceItems(MATERIAL_CHOICES[i],materialOption(i),(window,index)->{
                window.dismiss();
                SharedPreferences prefs=getSharedPreferences("material_home",0);
                prefs.edit().putInt(MATERIAL_KEYS[slot],index).apply();
                render();
            }).setNegativeButton("返回",null).show();
            return;
        }
        hubAction(id);
    }
    MaterialStyle activeMaterialPalette(){return materialPalette;}
    private AmbientControlGlass.Skin materialControls;
    AmbientControlGlass.Skin settingsControls(){
        return materialControls!=null?materialControls:controlGlass();
    }
    private boolean materialSettingsOpen(){
        return materialHome() && "settings".equals(materialPosition.section);
    }
    private MaterialStyle resolveMaterial(int theme,int mode,MaterialWallpaper.Source source){
        Integer primary=null;
        if(theme==3 || mode==MaterialWallpaper.ADAPTIVE){
            if(materialColors==null)materialColors=new MaterialWallpaper.Colors(this,worker);
            primary=materialColors.read(source,()->{
                if(!isDestroyed() && !isFinishing() && resumed && materialSelected()
                        && (materialHome() || settingsSurface()))render();
            });
        }
        materialPalette=new MaterialStyle(this,theme,primary,mode==MaterialWallpaper.ADAPTIVE);
        materialControls=new AmbientControlGlass.Skin(materialPalette);
        return materialPalette;
    }
    void onMaterialSection(String section){
        if(!"home".equals(section))weather.stopForecast();
        if(flipPet!=null){
            if("home".equals(section))flipPet.attach(root,resumed);
            else flipPet.detach();
        }
        scheduleHubValues();
        if(!rebuilding && !"settings".equals(section) && startupRoutingComplete && UpdateCenter.offer!=null)
            root.post(this::checkStartupUpdate);
    }
    private final Bundle materialSettingsState=new Bundle();
    private PosterSettingsHub materialSettings(LinearLayout parent,MaterialStyle palette){
        PosterSettingsHub hub=new PosterSettingsHub(this,materialSettingsState,this::materialValue,this::materialAction,palette);
        hub.build(parent);
        return hub;
    }
    private String materialStatus(){return (DeviceCapabilities.wiredMirror(DeviceCapabilities.mirrorDisplay(this))?"HDMI 已连接":"未检测到 HDMI")+"　·　"+networkSummary();}
    private void renderMaterial(){
        java.util.List<AppCatalog.Entry> pins=new ArrayList<>(), games=new ArrayList<>();
        for(String id:available(store.pins()))pins.add(find(id));
        for(String id:available(store.recent()))games.add(find(id));
        java.util.List<AppCatalog.Entry> shown=new ArrayList<>();
        for(String id:drawerIds())shown.add(find(id));
        int theme=materialThemeIndex();
        int backgroundMode=MaterialWallpaper.mode(this);
        MaterialWallpaper.Source source=backgroundMode!=MaterialWallpaper.SOLID||theme==3?new MaterialWallpaper.Source(this,store):null;
        MaterialStyle palette=resolveMaterial(theme,backgroundMode,source);
        body.setBackgroundColor(palette.page);
        body.setPadding(0,0,0,0);
        root.setBackgroundColor(palette.page);
        String restoreTag=materialPosition.tag;
        MaterialHome desktop=new MaterialHome(this,palette,materialPosition,!store.reduceMotion(),materialStatus(),pins,games,shown,
                id->{
                    if("customize".equals(id))editDrawerApps();
                    else {
                        go(id);
                    }
                },this::launch,this::showQuickPanel,parent->materialSettings(parent,palette));
        // A replacement root has no previous bounds, so also check its first layout.
        desktop.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->{
            if(r>l && b>t && desktop.needsWindowUpdate(this))scheduleOutputRefresh();
        });
        desktop.prepareRestore(restoreTag);
        desktop.post(()->{
            if(desktop!=materialDesktop())return;
            desktop.restorePresentation();
            onMaterialSection(materialPosition.section);
            rebuilding=false;
        });
        desktop.setTag("material:container");
        materialBackdrop=null;
        if(backgroundMode==MaterialWallpaper.WALLPAPER){
            FrameLayout layers=new FrameLayout(this);
            materialBackdrop=new MaterialWallpaper(this,source,worker,!store.reduceMotion(),resumed);
            layers.addView(materialBackdrop,new FrameLayout.LayoutParams(-1,-1));
            desktop.attachBackdrop(materialBackdrop);
            layers.addView(desktop,new FrameLayout.LayoutParams(-1,-1));
            body.addView(layers,new LinearLayout.LayoutParams(-1,-1));
        }else body.addView(desktop,new LinearLayout.LayoutParams(-1,-1));
    }
    private boolean videoHome() {
        if(materialHome())return false;
        return page.equals("home") && aerialWallpaperAllowed();
    }
    private boolean aerialWallpaperAllowed() {
        return !ScreenRoute.cover(this) && (!store.reduceMotion() || WallpaperMode.current(this)==WallpaperMode.STILL)
                && layout().width>layout().height
                && aerialSelected();
    }
    private boolean aerialSelected() {
        return VideoWallpapers.dynamic(this);
    }
    private volatile int imageGeneration;
    private long mouseBackTime;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final HomeImageLoader images=new HomeImageLoader(this,worker,()->imageGeneration,()->resumed);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final android.database.ContentObserver settingsObserver=new android.database.ContentObserver(handler){
        @Override public void onChange(boolean selfChange){settingsBehindChild=null;if(resumed&&!isFinishing()){applyHomeOrientation();render();}}
    };
    private TextView inputStatus;
    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            if (homeOverview != null) homeOverview.refreshIfAttached();
            MaterialHome desktop=materialDesktop();
            if(desktop!=null){desktop.updateStatus(materialStatus());desktop.refreshOverview();}
            catalog.retryIfFailed();
            handler.postDelayed(this, 60000);
        }
    };
    private int appliedUiScale,appliedSafeArea;
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(ScreenPreferences.wrap(base));}
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setupHomeRequest=state==null && SetupReturn.homeIntent(getIntent());
        coverStartup.created(ScreenRoute.target(this),state);
        launchSource(getIntent(),state);
        DisplayHelper.registerPanel(this);
        try{flipPet=new FlipPetController(this);}catch(RuntimeException e){android.util.Log.e("FlipPet","Initialization failed",e);}
        ScreenPreferences.apply(this,getResources().getConfiguration());
        appliedUiScale=getSharedPreferences("screen_adaptation",0).getInt("ui_scale",100);appliedSafeArea=ScreenPreferences.safeArea(this);
        getContentResolver().registerContentObserver(HomeProvider.ROOT,true,settingsObserver);
        getContentResolver().registerContentObserver(Settings.System.getUriFor(Settings.System.USER_ROTATION),false,settingsObserver);
        store=new HomeStore(this);
        desktopPrefs=new TvDesktop(this);
        if(FamilyMode.visible())familyMode=new FamilyMode(this);
        folders=new DrawerFolders(this);
        weather = new HomeWeatherController(FeatureRuntime.get(this), info(), handler, () -> {
            if (resumed && !isFinishing() && homeOverview != null) homeOverview.refreshIfAttached();
            if(resumed && materialDesktop()!=null)materialDesktop().refreshOverview();
        });
        android.content.SharedPreferences welcome = getSharedPreferences("welcome", MODE_PRIVATE);
        if (!welcome.contains("pending")) welcome.edit().putBoolean("pending", !store.initialized()).apply();
        wallpapers = new HomeWallpaperController(this, store, this::toast, this::onVideoWallpaperChanged);
        store.migrate();applyHomeOrientation();displays=new DisplayRouter(this);
        page=navigationPreferences().startup();
        if(materialSelected())startMaterial();
        if(setupHomeRequest && getClass()==HomeActivity.class && CoverSession.active())
            restoreCoverTab(CoverHost.replacementOrigin(this));
        if(state!=null){
            if(familyMode!=null && state.containsKey("familyFocus"))focus.put("family",state.getString("familyFocus"));
            materialPosition.restore(state.getBundle("materialPosition"));
            Bundle saved=state.getBundle("materialSettingsState");
            if(saved!=null)materialSettingsState.putAll(saved);
            appsExpanded=state.getBoolean("drawerOpen");
            drawerPage=state.getBoolean("drawerFromOverview") ? "home" : "library";
            appsReturn=state.getString("drawerReturn","apps:open");
            if ("home".equals(drawerPage)) appsReturn=state.getString("drawerOverviewReturn",appsReturn);
            drawerScrollY=state.getInt("drawerScroll");drawerAnchor=state.getString("drawerAnchor");drawerAnchorOffset=state.getInt("drawerAnchorOffset");
            appsDockScroll=state.getInt("dockScroll");
            pickerQuery=state.getString("pickerQuery","");pickerPage=state.getInt("pickerPage",0);}
        if(state!=null && state.getBundle("pageOffsets")!=null)pageOffsets=state.getBundle("pageOffsets");
        if(state!=null&&state.getBundle("settingsState")!=null)settingsState=state.getBundle("settingsState");
        if (state != null) {
            Bundle selected = state.getBundle("mediaSelection");
            if (selected != null) mediaSelection = selected;
            searchQuery = state.getString("searchQuery", "");
            String savedPage = state.getString("page", page);
            // A suspended family desktop used "home" even for a different regular startup page.
            if(familyMode==null && state.containsKey("familyFocus") && "home".equals(savedPage))savedPage=null;
            if (savedPage != null && pageAllowed(savedPage)) {
                page = savedPage;
                expanded = state.getBoolean("expanded");
                String savedFocus = state.getString("focus", "");
                if (savedFocus != null && !NavigationPreferences.isRetiredFocus(savedFocus)) focus.put(page, savedFocus);
            }
            List<String> saved = state.getStringArrayList("history");
            if (saved != null) {
                for (String entry : saved) {
                    if (entry != null && pageAllowed(entry)) history.addLast(entry);
                }
                while (page.equals(history.peek())) history.pop();
            }
        }
        // A restored top-level tab or drawer from the old dashboard has no
        // corresponding overlay on the classic rail. Keep the selected section.
        if (state!=null && materialSelected() && NavigationPreferences.PAGE_IDS.contains(page)) {
            if(!"home".equals(page) && navigationPreferences().pages().contains(page)){
                materialPosition.section=page;
                materialPosition.tag="material:nav-"+page;
            }
            page="home";
            appsExpanded=false;
        }
        ((DisplayManager)getSystemService(DISPLAY_SERVICE)).registerDisplayListener(this,handler);
        catalog = new HomeCatalogController(this, store, handler, worker, () -> resumed, this::render);
        catalog.start();
        topology=new InputTopology(this,"home",this::recoverInputFocus);topology.start();render();handleAction(getIntent());
    }
    private boolean openingMirroredChild;
    private final HomeRotation homeRotation = new HomeRotation(this);
    // Queue the old per-window restore before the wired owner samples the lock.
    void releaseForWiredRotation(){homeRotation.release();}
    void refreshHdmiDirection(){applyHomeOrientation();render();}
    private void applyHomeOrientation(){
        int id=ScreenRoute.target(this);
        boolean companion=getClass()==HomeActivity.class && SamsungCoverCapabilities.protocol(this)
                && CoverExtension.enabled(this) && CoverHost.hasLayout(CoverExtension.installed(this));
        boolean phone=companion && id==Display.DEFAULT_DISPLAY && CoverExtension.wired(this);
        int mode=homeMode(store.homeOrientation(),this instanceof SplitHomeActivity,
                ScreenRoute.cover(this) || (companion && id==CoverExtension.COVER) || Flip5Cards.active(this),
                getSharedPreferences("manual_rotation",0).getBoolean("enabled",false));
        // One UI letterboxes fixed-orientation windows on the inner display with HDMI.
        // Let the foreground rotation controller rotate the full canvas instead.
        int orientation=phone?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER:
            mode==1?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE:mode==2?android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER;

        if(getRequestedOrientation()!=orientation)setRequestedOrientation(orientation);
        if(resumed){
            Display source=ScreenRoute.display(this);
            if(getClass()==HomeActivity.class && getApplication() instanceof RemoteInput
                    && ((RemoteInput)getApplication()).holdsWiredRotation(source))homeRotation.release();
            else if (mode==1 && MonitorLayout.enabled(this)
                    && orientation==android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
                homeRotation.acceptMapping(source);
            else homeRotation.update(source,mode);
            // One UI can reset the physical rotation after returning the original canvas.
            // The Activity configuration still says landscape inside the small letterbox.
            if(getClass()==HomeActivity.class && SamsungCoverHardware.canRecheck(this) && id==Display.DEFAULT_DISPLAY && resumed && !isInMultiWindowMode()
                    && !CoverExtension.locked(this) && CoverExtension.panel(this)==null){
                Display inner=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
                homeRotation.recheckInner(inner,mode);
            }
        }
    }
    static int homeMode(int preference,boolean split,boolean panel,boolean manual){
        return manual || panel ? 0 : split ? 1 : preference;
    }
    private String orientationLabel(){return new String[]{"跟随系统","横屏","竖屏"}[store.homeOrientation()];}
    void chooseHomeOrientation() {
        dialog().setTitle("悦伴界面方向").setSingleChoiceItems(
                new String[]{"跟随系统","横屏","竖屏"}, store.homeOrientation(), (dialog, which) -> {
                    dialog.dismiss();
                    if (which == store.homeOrientation() && !getSharedPreferences("manual_rotation", 0).getBoolean("enabled", false)) return;
                    store.homeOrientation(which);
                    applyHomeOrientation();
                    render();
                }).setNegativeButton("取消",null).show();
    }
    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        checkCoverAfterTransition();
        if(projected==null)ScreenPreferences.apply(this,config);
        applyHomeOrientation();
        View current=getCurrentFocus();if(familyDesktop==null && current!=null&&current.getTag()!=null)focus.put(page,String.valueOf(current.getTag()));
        render();
    }
    // Only attached extension pages participate. No list is created on a normal home.
    private ArrayList<ExtensionPage<?>> extensionPages;
    private boolean extensionResumed;
    boolean extensionForeground(){return extensionResumed;}
    void trackExtensionPage(ExtensionPage<?> page,boolean attach){
        if(attach){
            if(extensionPages==null)extensionPages=new ArrayList<>();
            extensionPages.add(page);
        }else if(extensionPages!=null){
            extensionPages.remove(page);
            if(extensionPages.isEmpty())extensionPages=null;
        }
    }
    private void foregroundExtensions(boolean active){
        extensionResumed=active;
        if(extensionPages!=null)
            for(ExtensionPage<?> child:new ArrayList<>(extensionPages))child.update();
    }
    // A cover touch can switch the mirrored window to touch mode before its
    // DPAD command arrives. Keep just the current item through that switch,
    // so leaving touch mode doesn't spend the first key on default focus.
    private View mirrorTouchItem;
    private final ViewTreeObserver.OnTouchModeChangeListener mirrorTouch = this::mirrorTouchChanged;
    private void mirrorTouchChanged(boolean entering){
        if(mirrorTouchItem!=null){
            mirrorTouchItem.setFocusableInTouchMode(false);
            mirrorTouchItem=null;
        }
        // The wide settings menu also receives system DPAD keys. Otherwise
        // each cover tap clears its row and the next key refocuses the wizard.
        if(!entering || !CoverSession.active() || projected!=null
                || !(browsePage() || (settingsHub instanceof TvPosterSettings hub && hub.wide))
                || ScreenRoute.target(this)!=Display.DEFAULT_DISPLAY || !hasWindowFocus())return;
        View item=getWindow().getDecorView().findFocus();
        if(item==null || !item.isFocusable() || item.isFocusableInTouchMode() || item instanceof EditText)return;
        CoverTv.keepFocus(item);
        mirrorTouchItem=item;
    }
    // Samsung can create a fresh HOME task on the first return. Only carry
    // a still-enabled desktop tab and its item, never dialogs or child tasks.
    void restoreCoverTab(HomeActivity previous){
        if(previous==null || previous==this || previous.isDestroyed() || previous.isFinishing()
                || previous.renderedStyle!=AppleTvStyle.selected(this) || previous.familyDesktop!=null
                || previous.getClass()!=HomeActivity.class || previous.projected!=null
                || ScreenRoute.target(previous)!=Display.DEFAULT_DISPLAY)return;
        boolean material=materialSelected();
        if(material && !"home".equals(previous.page))return;
        String tab=material?previous.materialPosition.section:previous.page;
        if(!navigationPreferences().pages().contains(tab) || !pageAllowed(tab))return;
        if(material){
            materialPosition.section=tab;
            materialPosition.tag=previous.materialPosition.tag;
        }else{
            if(!tab.equals(page))history.push(page);
            page=tab;
            String tag=previous.focus.get(tab);
            if(tag!=null && !previous.appsExpanded)focus.put(tab,tag);
        }
    }
    @Override protected void onResume(){
        super.onResume();
        CoverSession.homeResumed(this);
        CoverHost.returning(this);
        EdenExit.returned(this);
        CoverExtension.handoff(this);
        scheduleHandoff();
        if(updateSheet!=null)updateSheet.start();
        startupRoutingComplete=false;
        if(appliedUiScale!=getSharedPreferences("screen_adaptation",0).getInt("ui_scale",100)||appliedSafeArea!=ScreenPreferences.safeArea(this)){recreate();return;}
        if(gameSection!=null)gameSection.refreshOnNextVisit();
        restoreGameReturn(null);
        if (mediaPage() && posterMedia != null) posterMedia.refresh();
        resumed=true;
        getWindow().getDecorView().getViewTreeObserver().addOnTouchModeChangeListener(mirrorTouch);
        if(tvPoster())updateTraffic();
        checkCoverAfterTransition();
        if(CoverExtension.enabled(this))scheduleLaunchRefresh();
        MirrorSettings.connected(this);
        applyHomeOrientation();
        if(topology!=null)topology.rescan("resume");
        boolean keptSettings=settingsBehindChild!=null && settingsBehindChild==root
                && (page.equals("settings") || page.equals("settings_all"))
                && settingsChildSummary.equals(visibleConnectionSummary());
        settingsBehindChild=null;
        if(keptSettings && renderedStyle==AppleTvStyle.selected(this) && (settingsHub==null || settingsHub.refreshValues())){
            images.resumeRetained();
            scheduleHubValues();
            displayDetailsDirty=true;
            scheduleOutputRefresh();
        }else render();
        foregroundExtensions(true);
        catalog.loadApps(false);
        handler.post(refresh);
        handler.post(this::preparePhoneEdition);
        if(returnToQuickPair){
            returnToQuickPair=false;
            reopenQuick("pair");
        }
    }
    @Override protected void onPause(){
        mirrorWindow++;
        cancelDisplayReminder();
        discardLaunch();
        CoverSession.homePaused(this);
        getWindow().getDecorView().getViewTreeObserver().removeOnTouchModeChangeListener(mirrorTouch);
        mirrorTouchChanged(false);
        dockMove=null;
        foregroundExtensions(false);
        EdenExit.leaving(this);
        handler.removeCallbacks(coverCheck);
        handler.removeCallbacks(innerCheck);
        if(SamsungCoverCapabilities.protocol(this) && CoverExtension.enabled(this)
                && ScreenRoute.target(this)==Display.DEFAULT_DISPLAY && !isFinishing()){
            coverHandoff.leavingInner(SystemClock.elapsedRealtime(),CoverSession.handoffOutput(this));
            scheduleHandoff();
        }else coverHandoff.cancel();
        gameHomeUntil=0;
        if(gameSection!=null)gameSection.cancelLaunchCheck();
        saveMaterial();
        if(materialBackdrop!=null)materialBackdrop.foreground(false);
        if(updateSheet!=null)updateSheet.stop();
        if (openingMirroredChild) homeRotation.passToMapping();
        else homeRotation.release();
        openingMirroredChild=false;
        handler.removeCallbacks(updateHubValues);
        stopAerial();
        weather.stopForecast();
        weather.cancelSearch();
        images.pause();
        handler.removeCallbacks(hideAppsHint);
        hideAppsHint.run();
        if (flipPet != null) flipPet.detach();
        if (page.equals("games") && gameSection != null) gameSection.savePosition();
        resumed = false;
        if(tvPoster())updateTraffic();
        if (topology != null) topology.log("pause");
        handler.removeCallbacks(refresh);
        catalog.pause();
        super.onPause();
    }
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (classicGames != null) classicGames.trimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) trimInactiveWallpapers();
    }
    @Override public void onLowMemory() {
        super.onLowMemory();
        if (classicGames != null) classicGames.trimMemory(TRIM_MEMORY_COMPLETE);
        trimInactiveWallpapers();
    }
    private void trimInactiveWallpapers(){
        images.forgetStill();
        // Keep the current palette for dialogs and adaptive video hysteresis.
        for(String key:controlWallpapers.snapshot().keySet()){
            if(!key.equals(controlWallpaperKey))controlWallpapers.remove(key);
        }
    }
    @Override protected void onDestroy() {
        DisplaySession.finished(this);
        if(shortPanel!=null){shortPanel.setOnDismissListener(null);shortPanel.dismiss();shortPanel=null;}
        if(trafficQuick!=null){trafficQuick.dismiss();trafficQuick=null;}
        foregroundExtensions(false);
        extensionPages=null;
        if(systemBars!=null)systemBars.close();
        if(projected!=null)projected.dismissQuick();
        if(materialQuick!=null)materialQuick.dismiss();
        if (functionSheet != null) functionSheet.dismiss();
        if (updateSheet != null) updateSheet.stop();
        if (posterMedia != null) posterMedia.close();
        if (posterMotion != null) posterMotion.close();
        if (flipPet != null) flipPet.detach();
        if (gameSection != null) gameSection.close();
        if (classicGames != null) classicGames.detachPosterViews();
        if (topology != null) topology.close();
        catalog.close();
        homeOverview = null;
        weather.close();
        wallpapers.close();
        imageGeneration++;
        images.retireExcept(null);
        getContentResolver().unregisterContentObserver(settingsObserver);
        handler.removeCallbacksAndMessages(null);
        ((DisplayManager) getSystemService(DISPLAY_SERVICE)).unregisterDisplayListener(this);
        worker.shutdownNow();
        // A detached activity can outlive its window. Drop the obsolete home tree and
        // its artwork without recycling bitmaps shared with a replacement window.
        overviewRows=null;
        focusRows.clear();
        controlWallpapers.evictAll();
        aerialPreview = null;
        if (wallpaper != null) wallpaper.setImageDrawable(null);
        if (body != null) body.removeAllViews();
        if (root != null) root.removeAllViews();
        super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        if(familyDesktop!=null && focus.containsKey("family"))state.putString("familyFocus",focus.get("family"));
        saveMaterial();
        coverStartup.save(state);
        state.putBundle("materialPosition",materialPosition.save());
        state.putBundle("materialSettingsState",new Bundle(materialSettingsState));
        state.putBundle("mediaSelection", new Bundle(mediaSelection));if(settingsHub!=null)settingsHub.saveOffset();rememberViewport();state.putBundle("pageOffsets",pageOffsets);if(settingsPanel!=null)settingsPanel.saveScroll();state.putBundle("settingsState",settingsState);super.onSaveInstanceState(state);state.putString("page",page);state.putString("pickerQuery",pickerQuery);state.putInt("pickerPage",pickerPage);state.putBoolean("expanded",expanded);state.putBoolean("drawerOpen",appsExpanded);state.putBoolean("drawerFromOverview","home".equals(drawerPage));state.putString("drawerReturn",appsReturn);rememberDrawerPosition();state.putInt("drawerScroll",drawerScrollY);state.putString("drawerAnchor",drawerAnchor);state.putInt("drawerAnchorOffset",drawerAnchorOffset);state.putInt("dockScroll",appsDockScroll);state.putStringArrayList("history",new ArrayList<>(history));state.putString("focus",focus.getOrDefault(page,""));state.putString("searchQuery",searchQuery);}
    private long gameHomeUntil;
    private boolean repeatedGameHome(Intent intent){
        return gameHomeUntil>android.os.SystemClock.elapsedRealtime() && ("games".equals(page) || (materialHome() && "games".equals(materialPosition.section)))
                && Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(Intent.CATEGORY_HOME)
                && intent.getData()==null && !intent.hasExtra("remote_action");
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        launchSource(intent,null);
        setupHomeRequest=SetupReturn.homeIntent(intent);
        if(resumed && setupHomeRequest)handler.post(this::preparePhoneEdition);
        coverStartup.retry();
        checkCoverAfterTransition();
        if(CoverExtension.enabled(this))scheduleLaunchRefresh();
        if(setupHomeRequest && CoverHost.returning(this))return;
        if(repeatedGameHome(intent)){gameHomeUntil=0;return;}
        gameHomeUntil=0;
        setIntent(intent);history.clear();page=navigationPreferences().startup();if(materialSelected())startMaterial();expanded=false;restoreGameReturn(intent);render();handleAction(intent);}
    private void restoreGameReturn(Intent intent){
        GameLibrary games=new GameLibrary(this);boolean returning=games.consumeReturn(System.currentTimeMillis());String action=intent==null?null:intent.getStringExtra("remote_action");
        boolean toGames=action==null||action.equals("home");
        boolean home="home".equals(action) || (intent!=null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME));
        boolean submitted=gameSection!=null && gameSection.returnedFromGame(toGames,home);
        if((returning||submitted)&&toGames){
            String card="game:card:"+games.selected().id;
            if(materialSelected()){
                if(!navigationPreferences().pages().contains("games"))return;
                page="home";
                materialPosition.section="games";
                materialPosition.tag=card;
                materialPosition.gameState.anchors.putIfAbsent(
                        materialPosition.gameState.filter==null?"all":materialPosition.gameState.filter,card);
            }else{
                page="games";focus.put(page,card);
            }
            if(submitted)gameHomeUntil=android.os.SystemClock.elapsedRealtime()+1000;
        }
    }
    private void handleAction(Intent intent){
        HongguoWatch.offer(this,intent);
        String action=intent.getStringExtra("remote_action");intent.removeExtra("remote_action");
        if("games".equals(action) && materialDesktop()!=null)materialDesktop().switchTo("games");
        else if("games".equals(action))topPage("games");
        else if("settings".equals(action))go("settings");
        else if("audio_output".equals(action))go("audio_output");
        else if (action != null) openDesktopSetting(action);
    }
    // HDMI may arrive OFF and turn ON after the ordinary attach recheck.
    // Consume just that transition, never react to our own mode changes.
    private int waitingMirror=Display.INVALID_DISPLAY;
    private boolean mirrorOn(int id){
        try{
            Display d=getSystemService(DisplayManager.class).getDisplay(id);
            return d!=null && d.isValid() && d.getState()==Display.STATE_ON;
        }catch(RuntimeException unavailable){return false;}
    }
    @Override public void onDisplayAdded(int id){
        handler.post(()->MirrorSettings.connected(this,"接入外屏"));
        // The first display callback may precede the mirror window and policy
        // records. Coalesce one follow-up with the existing posture check.
        boolean flip5=SamsungMirrorFit.flip5();
        if(flip5 && id>CoverExtension.COVER)waitingMirror=mirrorOn(id)?Display.INVALID_DISPLAY:id;
        if(id>0 && resumed && (flip5 || SharedHdmiPairing.canRecover(this)))recheckMirror();
        displayDetailsDirty=true;scheduleOutputRefresh();handler.post(this::preparePhoneEdition);
    }
    @Override public void onDisplayChanged(int id){
        if(id==waitingMirror && id>CoverExtension.COVER && mirrorOn(id)){
            waitingMirror=Display.INVALID_DISPLAY;
            if(resumed)recheckMirror();
        }
        if(id==CoverExtension.COVER||id==Display.DEFAULT_DISPLAY){
            scheduleHandoff();
            if(resumed && (CoverExtension.enabled(this) || SamsungMirrorFit.flip5()))recheckMirror();
        }
        displayDetailsDirty=true;scheduleOutputRefresh();}
    @Override public void onDisplayRemoved(int id){
        if(id==waitingMirror)waitingMirror=Display.INVALID_DISPLAY;
        coverHandoff.cancel();MirrorSettings.removed(id);displayDetailsDirty=true;scheduleOutputRefresh();
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private boolean compact(){return layout().height<420;}
    private GradientDrawable shape(int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(18));return d;}
    private AmbientStyle posterStyle;
    private AmbientMotion posterMotion;
    private String renderedPosterPage;

    private FrameLayout immersiveBackdrop;
    FrameLayout immersiveBackdrop() { return immersiveBackdrop; }
    AmbientStyle posterStyle() { return posterStyle; }
    AmbientMotion posterMotion() { return posterMotion; }

    private boolean posterTemplate() {
        return AppleTvStyle.enabled(this) && !ScreenRoute.cover(this);
    }

    private boolean mediaPage() {
        return PosterMediaSection.ENABLED && posterTemplate() && PosterMediaSection.owns(page);
    }

    private boolean pageAllowed(String destination) {
        return !NavigationPreferences.isRetiredPage(destination)
                && (!"pcstream".equals(destination) || navigationPreferences().pages().contains(destination))
                && !("classic".equals(destination) && !NavigationPreferences.MATERIAL_CLASSICS_ENABLED && materialSelected())
                && (!PosterMediaSection.owns(destination) || navigationPreferences().pages().contains(PosterMediaSection.PAGE));
    }

    private PosterMediaSection posterMedia() {
        if (posterMedia == null) {
            posterMedia = new PosterMediaSection(this, mediaSelection, () -> {
                // Keep the cached catalog while paused. onResume renders the current page.
                if (resumed && !isFinishing() && !isDestroyed() && mediaPage()) render();
            }, this::go,
                    this::launchMediaApp, video -> {
                        try {
                            android.app.ActivityOptions options = android.app.ActivityOptions.makeBasic()
                                    .setLaunchDisplayId(displays.current());
                            startActivity(LocalVideoActivity.intent(this, video.id, video.title), options.toBundle());
                        } catch (RuntimeException e) { toast("当前屏幕无法打开播放器"); }
                    }, tag -> { if (!rebuilding && mediaPage()) focus.put(page, tag); }, this::focusStyle);
        }
        return posterMedia;
    }

    private NavigationPreferences navigationPreferences() {
        return materialSelected() ? NavigationPreferences.material(this) : new NavigationPreferences(this, posterTemplate());
    }

    private boolean buildingDrawer;
    private boolean styledPosterPage() {
        return posterStyle != null && (!page.equals("home") || buildingDrawer);
    }

    private static final String CONTROL_DEFAULT_WALLPAPER = "coast";
    private final android.util.LruCache<String, AmbientControlGlass.Wallpaper> controlWallpapers =
            new android.util.LruCache<>(4);
    private AmbientControlGlass.Skin controlGlass;
    private AmbientControlGlass.Bindings controlBindings;
    private AmbientControlGlass.Bindings drawerBindings;
    private String controlWallpaperKey;

    private String controlVideoKey() {
        android.content.SharedPreferences scenes = getSharedPreferences("home_scenes",0);
        return "video:" + scenes.getString("uploaded_video","") + ":" + scenes.getInt("video_scene",-1);
    }

    private String controlImageKey(String path) { return "image:" + path; }

    private boolean posterChannel() {
        return "pcstream".equals(page) || "games".equals(page) || "classic".equals(page)
                || PosterMediaSection.PAGE.equals(page) || "library".equals(page);
    }

    private boolean currentAerialPreview() {
        return aerialWallpaperAllowed() && aerialPreview != null
                && controlVideoKey().equals("video:" + aerialSource);
    }

    // Use one decision for both the actual backdrop and the palette. A stale
    // preview may still exist after disabling motion or changing video sources.
    private boolean posterPreviewVisible() {
        return posterChannel() || AmbientStyle.selection(this)==0 ? currentAerialPreview()
                : aerialSelected() && aerialPreview != null;
    }

    private void prepareWallpaperSample() {
        String path = store.background();
        boolean followPreview = posterChannel() || (AmbientStyle.selection(this)==0 && !videoHome());
        boolean sampleVideo = followPreview ? posterPreviewVisible() : aerialSelected();
        // A selected video may be paused, unavailable or still loading. Use the
        // actual still underneath the drawer until a frame is available.
        if (appsExpanded && sampleVideo && !posterChannel()) {
            String videoKey = controlVideoKey();
            boolean sameSource = videoKey.equals("video:" + aerialSource);
            boolean live = sameSource && aerial != null && aerial.isAvailable() && aerial.getAlpha() > 0f;
            sampleVideo = live || (sameSource && aerialPreview != null);
            if (live) {
                AmbientControlGlass.Wallpaper cached = controlWallpapers.get(videoKey);
                if (cached == null || !cached.hasDetail() || refreshGlass) {
                    Bitmap frame = null;
                    try {
                        frame = aerial.getBitmap(640, 360);
                        if (frame != null) {
                            controlWallpapers.put(videoKey, AmbientControlGlass.Wallpaper.videoFrame(frame, cached));
                        }
                    } catch (IllegalStateException | OutOfMemoryError unavailable) {
                        // Keep the existing sample if the surface was just detached.
                    } finally {
                        if (frame != null) frame.recycle();
                    }
                    sampleVideo = controlWallpapers.get(videoKey) != null || aerialPreview != null;
                }
            }
        }
        refreshGlass=false;
        controlWallpaperKey = sampleVideo ? controlVideoKey()
                : path.isEmpty() ? CONTROL_DEFAULT_WALLPAPER : controlImageKey(path);
        if (CONTROL_DEFAULT_WALLPAPER.equals(controlWallpaperKey)
                && controlWallpapers.get(CONTROL_DEFAULT_WALLPAPER) == null) {
            android.graphics.drawable.Drawable resource = getDrawable(R.drawable.coast_dawn);
            if (resource instanceof android.graphics.drawable.BitmapDrawable) {
                cacheControlWallpaper(CONTROL_DEFAULT_WALLPAPER,
                        ((android.graphics.drawable.BitmapDrawable) resource).getBitmap());
            }
        }
        if (aerialSelected() && controlWallpaperKey.equals("video:" + aerialSource)
                && aerialPreview != null && controlWallpapers.get(controlWallpaperKey) == null) {
            cacheControlWallpaper(controlWallpaperKey, aerialPreview);
        }
    }

    private void prepareControlGlass() {
        if (posterStyle == null) return;
        controlGlass = newControlGlass();
        controlBindings = new AmbientControlGlass.Bindings(controlGlass);
    }

    private void cacheControlWallpaper(String key, Bitmap image) {
        if (controlWallpapers.get(key) != null || image == null || image.isRecycled()
                || image.getConfig() == Bitmap.Config.HARDWARE) return;
        controlWallpapers.put(key, CONTROL_DEFAULT_WALLPAPER.equals(key)
                ? AmbientControlGlass.Wallpaper.coast(image)
                : new AmbientControlGlass.Wallpaper(image, true));
        if (controlBindings != null && key.equals(controlWallpaperKey)) {
            controlGlass = newControlGlass();
            controlBindings.update(controlGlass);
            if (drawerBindings != null) drawerBindings.update(drawerGlass());
            // A late image may only refresh the channel that requested it.
            AmbientStyle owner=posterStyle;
            if(posterChannel()) handler.post(()->{
                if(owner==posterStyle && posterChannel() && key.equals(controlWallpaperKey)
                        && !isDestroyed() && !isFinishing()) render();
            });
            // A custom still/GIF may arrive after the first settings layout.
            DesktopSettings current=settingsHub;
            if(current!=null && hubRoute() && !posterStyle.customized)handler.post(()->{
                if(current==settingsHub && hubRoute() && !posterStyle.customized
                    && key.equals(controlWallpaperKey) && !isDestroyed() && !isFinishing())render();
            });
        }
    }

    private AmbientControlGlass.Skin newControlGlass() {
        return new AmbientControlGlass.Skin(this,
                posterStyle.customized ? posterStyle.palette : null, controlWallpaper());
    }

    AmbientControlGlass.Wallpaper controlWallpaper() {
        return controlWallpaperKey == null ? null : controlWallpapers.get(controlWallpaperKey);
    }

    AmbientControlGlass.Skin controlGlass() {
        if (controlGlass != null && aerial != null && aerialSelected()
                && controlWallpaperKey.equals(controlVideoKey())
                && controlWallpapers.get(controlWallpaperKey) == null) {
            Bitmap frame = aerial.controlFrame();
            if (frame != null) {
                cacheControlWallpaper(controlWallpaperKey, frame);
                frame.recycle();
            }
        }
        return controlGlass;
    }

    void bindControl(View view, AmbientControlGlass.Binding binding) {
        if (buildingDrawer && drawerBindings != null) drawerBindings.bind(view, binding);
        else if (controlBindings != null) controlBindings.bind(view, binding);
    }

    private void controlLabel(TextView text, boolean muted) {
        bindControl(text, (view, skin) -> ((TextView) view).setTextColor(muted ? skin.muted : skin.ink));
    }

    private void preparePosterStyle() {
        if (posterMotion != null) posterMotion.close();
        posterStyle = null;
        posterMotion = null;
        controlGlass=null;controlBindings=null;drawerBindings=null;
        if (!posterTemplate()) return;
        boolean reduced = motionTime() == 0;
        prepareWallpaperSample();
        AmbientTokens.Palette fallback=AmbientTokens.Palette.MIDNIGHT;
        boolean gameChannel = "games".equals(page);
        if (posterChannel() && AmbientStyle.selection(this)==0) {
            AmbientControlGlass.Wallpaper sample=controlWallpaper();
            fallback=sample==null ? AmbientTokens.Palette.adaptive(AmbientControlGlass.Adaptive.forWallpaper(null))
                    : sample.channelPalette;
        }
        posterStyle = new AmbientStyle(this, layout().availableWidthPx, layout().availableHeightPx, reduced, fallback);
        if (posterChannel()) posterStyle.channelSample(controlWallpaper(), gameChannel);
        posterMotion = posterStyle.motion;
    }

    private void animatePosterPage(boolean fromTopNavigation) {
        String previous = renderedPosterPage;
        renderedPosterPage = posterStyle == null ? null : page;
        if (!fromTopNavigation && previous != null && !previous.equals(page) && styledPosterPage() && !appsExpanded) {
            posterMotion.shift(body, false, posterStyle.tokens.px(AmbientTokens.PAGE_SHIFT), 0,
                    AmbientTokens.Motion.PAGE.ms, null);
        }
    }

    private void paletteSetting(LinearLayout rows) {
        if (!posterTemplate()) return;
        String[] names = AmbientStyle.names();
        int selected = AmbientStyle.selection(this);
        setting(rows, "poster-palette", "海报配色", names[selected], this::choosePosterPalette);
        setting(rows, "frost-strength", "磨砂强度", "调节壁纸纹理的可见程度", this::chooseFrostStrength);
    }

    private void choosePosterPalette(){
        String[] names=AmbientStyle.names();
        int selected=AmbientStyle.selection(this);
        dialog().setTitle(tvPoster()?"主题配色":"海报配色")
                .setSingleChoiceItems(names, selected, (dialog, index) -> {
                    AmbientStyle.select(this, index);
                    // A deliberate palette choice resumes theme-following in the drawer.
                    AmbientStyle.appearancePreferences(this).edit().remove(DrawerGlass.CUSTOM).apply();
                    dialog.dismiss();
                    render();
                }).setNegativeButton("取消", null).show();
    }
    private void chooseFrostStrength() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), 0, dp(20), 0);
        int saved = AmbientControlGlass.strength(this);
        TextView value = text(String.valueOf(saved), 16);
        value.setGravity(Gravity.CENTER);
        content.addView(value);
        SeekBar slider = new SeekBar(this);
        slider.setContentDescription("磨砂强度");
        slider.setMax(AmbientControlGlass.MAX_STRENGTH);
        slider.setKeyProgressIncrement(5);
        slider.setProgress(saved);
        bindControl(slider, (view, skin) -> {
            android.content.res.ColorStateList tint = android.content.res.ColorStateList.valueOf(skin.ring);
            SeekBar control = (SeekBar) view;
            control.setThumbTintList(tint);
            control.setProgressTintList(tint);
        });
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                value.setText(String.valueOf(progress));
                if (fromUser) AmbientControlGlass.setStrength(HomeActivity.this, progress);
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        content.addView(slider, new LinearLayout.LayoutParams(-1, dp(48)));
        AlertDialog popup = dialog().setTitle("磨砂强度")
                .setMessage("数值越低越通透。玻璃设置可调整全部应用的色调和边界。")
                .setNegativeButton("玻璃设置",(dialog,which)->DrawerGlass.settings(this))
                .setView(content)
                .setNeutralButton("恢复默认", (dialog, which) ->
                        AmbientControlGlass.setStrength(this, AmbientControlGlass.DEFAULT_STRENGTH))
                .setPositiveButton("完成", null)
                .create();
        if(settingsHub!=null)popup.setOnDismissListener(d->{if(settingsHub!=null)render();});
        popup.setOnShowListener(dialog -> slider.requestFocus());
        popup.show();
    }

    boolean settingsSurface(){return !browsePage();}
    private void focusStyle(View view,String tag){
        view.setId(View.generateViewId());view.setTag(tag);view.setFocusable(true);view.setDefaultFocusHighlightEnabled(false);
        if(projected!=null)CoverTv.keepFocus(view);
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        GradientDrawable normal=shape(0xB31C222C);
        normal.setStroke(dp(1),0x1FFFFFFF);
        GradientDrawable focused=shape(0xFF39414F);focused.setStroke(dp(2),0xFFF4F6FA);
        GradientDrawable selected=shape(0x533E4A5D);
        if (applePage()) {
            normal = AppleTvStyle.glass(this);
            focused = shape(0xFF655F80);
            focused.setStroke(dp(2), Color.WHITE);
            selected = shape(0xB4595878);
        }
        boolean materialRow=materialPalette!=null && (tag.startsWith("settings:category:")||tag.startsWith("row:"));
        if(materialRow){
            normal=shape(materialPalette.card);
            focused=shape(materialPalette.focus);
            focused.setStroke(dp(2),materialPalette.stroke);
            selected=shape(materialPalette.nav);
            if(view instanceof TextView)((TextView)view).setTextColor(materialPalette.text);
        }
        states.addState(new int[]{-android.R.attr.state_enabled},shape(0x55202630));
        states.addState(new int[]{android.R.attr.state_focused},focused);
        states.addState(new int[]{android.R.attr.state_pressed},focused);
        states.addState(new int[]{android.R.attr.state_selected},selected);
        states.addState(new int[]{},normal);view.setBackground(settingsSurface()?SettingsUi.states(this):states);
        boolean usePoster = styledPosterPage();
        AmbientStyle style = usePoster ? posterStyle : null;
        if(materialPalette!=null && materialHome() && tag.startsWith("game:")){
            // The embedded list and grid supply their own focus drawables and motion.
            view.setStateListAnimator(null);
            return;
        }
        if(materialControls!=null && settingsSurface()){
            materialControls.control(view,MaterialPopups.size(this,MaterialStyle.RADIUS,MaterialStyle.RADIUS));
            view.setStateListAnimator(null);
            view.setElevation(0);
        }else if (style != null) {
            if (settingsSurface()) {
                int radius = style.tokens.px(AmbientTokens.CARD_RADIUS);
                bindControl(view, (control, skin) -> skin.control(control, radius));
            } else if (view instanceof TextView) style.control((TextView) view);
            else view.setBackground(style.states(style.palette.surface));
        }
        view.setOnFocusChangeListener((v,has)->{
            if (style != null) style.focus(v, has, browsePage() && !(v instanceof PosterGameList.Line) && (tag.startsWith("game:card:") || (tag.startsWith("apps:") || tag.startsWith("library:all:"))));
            else if(materialControls!=null && settingsSurface()){v.animate().cancel();v.setTranslationZ(0);}
            else { v.animate().cancel();v.animate().scaleX(has&&!settingsSurface()&&!ScreenRoute.cover(this)&&!tag.startsWith("settings:quick:")?1.035f:1f).scaleY(has&&!settingsSurface()&&!ScreenRoute.cover(this)&&!tag.startsWith("settings:quick:")?1.035f:1f).translationZ(has?dp(6):0).setDuration(motionTime()).start(); }
            if(has){if(!rebuilding&&!String.valueOf(v.getTag()).startsWith("dialog:"))focus.put(page,String.valueOf(v.getTag()));
                if(!rebuilding && tvFocusColumn() && contentItem(v))
                    lastChannelItem.put(page,String.valueOf(v.getTag()));
                if(restoringSettingsFocus || rebuilding && page.equals("settings"))return;
                v.post(() -> {
                    if (!v.isAttachedToWindow()) return;
                    if (v instanceof PosterGameList.Line) return;
                    int margin = dp(8), top = margin;
                    if (style != null && !style.motion.instant() && page.equals("library")
                            && (tag.startsWith("apps:pin:") || tag.startsWith("library:all:"))) {
                        // Scroll far enough for the raised edge, not just the unscaled bounds.
                        top += style.tokens.px(AmbientTokens.LIFT)
                                + Math.round(v.getHeight() * (AmbientTokens.SCALE - 1f) / 2f);
                    }
                    v.requestRectangleOnScreen(new Rect(-margin, -top, v.getWidth()+margin, v.getHeight()+margin), true);
                });
            }
        });
    }
    private boolean moveFocus(int key){
        if(familyDesktop!=null)return familyDesktop.move(getCurrentFocus(),key);
        if(page.equals("library") || (appsExpanded && page.equals(drawerPage))){
            View v=getCurrentFocus();String tag=v==null?"":String.valueOf(v.getTag());
            if(key==KeyEvent.KEYCODE_DPAD_DOWN&&!appsExpanded&&posterStyle==null&&(tag.startsWith("apps:pin:")||tag.equals("apps:open"))){expandApps(tag);return true;}
            if(key==KeyEvent.KEYCODE_DPAD_UP&&appsExpanded){
                if(focusRows.size()>1 && focusRows.get(1).contains(v)){
                    View edit=root.findViewWithTag("apps:customize");
                    if(edit!=null)return edit.requestFocus();
                }
                if(tag.equals("apps:close")||tag.equals("apps:customize")){collapseApps();return true;}
            }
        }

        if((posterStyle!=null && getCurrentFocus() instanceof GridView) || page.equals("classic")&&(getCurrentFocus() instanceof GridView || "classic:picks".equals(getCurrentFocus()==null?null:getCurrentFocus().getTag())))return false;
        if(posterStyle!=null && page.equals("games") && gameSection!=null
                && gameSection.posterMove(getCurrentFocus(),key))return true;
        if(page.equals("games")&&!applePage()&&ScreenRoute.cover(this)&&gameSection!=null)return gameSection.moveCoverFocus(getCurrentFocus(),key);
        if(posterStyle==null && page.equals("games") && key==KeyEvent.KEYCODE_DPAD_DOWN && ConsoleGameCenter.landscape(this)){
            View current=getCurrentFocus();
            String tag=current==null?"":String.valueOf(current.getTag());
            View target=null;
            if(tag.startsWith("game:card:"))target=root.findViewWithTag("game:play");
            if(tag.equals("game:play"))target=root.findViewWithTag("game:recent");
            if(target!=null && target.isShown() && target.requestFocus())return true;
        }
        if(posterStyle==null && page.equals("games") && key==KeyEvent.KEYCODE_DPAD_UP && gameSection!=null && ConsoleGameCenter.landscape(this)){
            View current=getCurrentFocus();
            if(current!=null && java.util.Arrays.asList("game:play","game:favorite","game:options").contains(current.getTag()) && gameSection.focusSelectedCard())return true;
        }
        if(page.equals("games")||(page.equals("home")&&!appsExpanded)||basePage().equals("choose"))return FocusNavigation.move(focusRows,getCurrentFocus(),key);
        int r=-1,c=-1;View current=getCurrentFocus();
        for(int i=0;i<focusRows.size();i++){int j=focusRows.get(i).indexOf(current);if(j>=0){r=i;c=j;break;}}
        if(r<0)return false;
        int nr=r,nc=c;
        if(key==KeyEvent.KEYCODE_DPAD_LEFT)nc=Math.max(0,c-1);
        else if(key==KeyEvent.KEYCODE_DPAD_RIGHT)nc=Math.min(focusRows.get(r).size()-1,c+1);
        else if(key==KeyEvent.KEYCODE_DPAD_UP)nr=Math.max(0,r-1);
        else if(key==KeyEvent.KEYCODE_DPAD_DOWN)nr=Math.min(focusRows.size()-1,r+1);
        else return false;
        if(page.equals("games")&&gameSection!=null&&nr!=r&&!focusRows.get(nr).isEmpty()&&String.valueOf(focusRows.get(nr).get(0).getTag()).startsWith("game:card:")&&gameSection.focusSelectedCard())return true;
        nc=Math.min(nc,focusRows.get(nr).size()-1);if(nc>=0)focusRows.get(nr).get(nc).requestFocus();return true;
    }
    private TextView text(String value,int size){TextView t=new TextView(this);t.setText(value);t.setTextSize(size);t.setTextColor(styledPosterPage()?browsePage()&&!buildingDrawer?posterStyle.browseInk():posterStyle.palette.textPrimary:0xFFF2F7FB);if(settingsSurface())controlLabel(t,false);t.setGravity(Gravity.CENTER_VERTICAL);return t;}
    private TextView button(String value,Runnable action){TextView b=text(value,compact()?15:17);b.setPadding(dp(14),dp(10),dp(14),dp(10));b.setMinHeight(dp(48));focusStyle(b,"button:"+value);b.setOnClickListener(v->action.run());return b;}
    private TextView note(LinearLayout rows,String value){TextView t=text(value,compact()?14:16);if(settingsSurface())t.setTextColor(styledPosterPage()?posterStyle.palette.textSecondary:SettingsUi.MUTED);if(settingsSurface())controlLabel(t,true);t.setPadding(dp(4),dp(8),dp(4),dp(16));rows.addView(t);return t;}
    private void section(LinearLayout rows,String label){if(editorScene!=null)return;TextView heading=text(label,compact()?13:15);heading.setTextColor(styledPosterPage()?browsePage()&&!buildingDrawer?posterStyle.browseMuted():posterStyle.palette.textSecondary:0xFF9EB3CE);if(settingsSurface())controlLabel(heading,true);heading.setPadding(dp(6),dp(compact()?10:24),0,dp(12));rows.addView(heading);}
    private void setRowSubtitle(TextView row, String title, String subtitle) {
        String value = title + "\n" + subtitle;
        if (android.text.TextUtils.equals(row.getText(), value)) return;
        android.text.SpannableString styled = new android.text.SpannableString(value);
        if(minimalDetail!=null){
            styled.setSpan(new android.text.style.RelativeSizeSpan(.87f),title.length()+1,value.length(),0);
            styled.setSpan(new android.text.style.ForegroundColorSpan(MinimalPanels.MUTED),title.length()+1,value.length(),0);
            row.setText(styled);
            return;
        }
        styled.setSpan(coverDetail?new android.text.style.AbsoluteSizeSpan(CoverPanelLayout.font(this,25)):new android.text.style.AbsoluteSizeSpan(compact()?13:15,true), title.length()+1, value.length(), 0);
        styled.setSpan(controlGlass != null && settingsSurface() ? new AmbientControlGlass.Subtitle(controlGlass.muted)
                : new android.text.style.ForegroundColorSpan(styledPosterPage() ? posterStyle.palette.textSecondary
                        : materialPalette!=null ? materialPalette.secondary : settingsSurface() ? SettingsUi.MUTED : 0xFFB2C2D6), title.length()+1, value.length(), 0);
        row.setText(styled);
    }
    private void row(LinearLayout rows,String title,String subtitle,Runnable action){
        if(editorScene!=null){editorRow(rows,title,subtitle,action);return;}
        TextView v=button(title,action);v.setTextSize(compact()?17:20);focusStyle(v,"row:"+title);
        boolean compactEdit=minimalDetail!=null && "edit".equals(basePage());
        if(compactEdit){
            v.setContentDescription(subtitle.isEmpty()?title:title+"，"+subtitle);
            v.setMaxLines(1);
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        }else if(!subtitle.isEmpty()){
            setRowSubtitle(v,title,subtitle);v.setLineSpacing(dp(6),1);
        }
        v.setPadding(dp(20),dp(compact()?12:20),dp(20),dp(compact()?12:20));v.setMinHeight(dp(compact()?64:88));
        if(materialPalette!=null||page.equals("settings_all")){v.setTextSize(17);v.setPadding(dp(14),dp(8),dp(14),dp(8));v.setMinHeight(dp(52));v.setLineSpacing(dp(2),1);}
        if(settingsSurface()){v.setTextSize(17);v.setPadding(dp(16),dp(13),dp(16),dp(13));v.setMinHeight(dp(54));v.setLineSpacing(dp(4),1);}
        if(materialControls!=null && settingsSurface()){
            MaterialPopups.type(v,17,20);
            v.setMinHeight(MaterialPopups.size(this,58,70));
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=dp(settingsSurface()?8:12);rows.addView(v,lp);
    }
    void openClassicGames(){go("classic");}
    void browseGamePlatform(ClassicGamesSection section,String platform){
        if(!NavigationPreferences.CLASSIC_GAMES_ENABLED)return;
        classicGames=section;
        classicGames.choosePlatform(platform);
        go("classic");
    }
    private void go(String next){
        if(!pageAllowed(next))return;
        if("settings".equals(next) && materialDesktop()!=null){
            materialDesktop().switchTo("settings");
            return;
        }
        if(posterTemplate()&&next.equals("settings_all"))next="settings";
        if(next.equals(page))return;
        if("settings".equals(next) && tvPoster() && ("home".equals(page) || quickPanelHome())){
            TvPosterSettings.beginFromHome(settingsState);
        }
        if("settings".equals(next) && localMinimalShown())MinimalSettings.start(settingsState);
        if(mediaPage())confirmedTab=null;if(next.startsWith("choose:")){pickerQuery="";pickerPage=0;focus.remove(next);}history.push(page);page=next;render();}
    private void topPage(String next) {
        topPage(next, false);
    }

    private void topPage(String next, boolean fromTopNavigation) {
        if ("settings".equals(next)) {
            confirmedTab = null;
            focus.put(page, "nav:settings");
            go(next);
            return;
        }
        if (!pageAllowed(next) || next.equals(page)) return;
        if (next.equals("library")) {
            appsExpanded = false;
            if (focus.getOrDefault("library", "").startsWith("apps:all:")) focus.remove("library");
        }
        history.clear();
        String start = navigationPreferences().startup();
        if (!next.equals(start)) history.push(start);
        page = next;
        render(fromTopNavigation);
    }
    @Override public void onBackPressed(){
        if(mirroredDesktop()){
            recoverInputFocus();
            if(getApplication() instanceof RemoteInput)((RemoteInput)getApplication()).refreshWired();
        }
        if(familyDesktop!=null){familyDesktop.focusExit();return;}
        if(dockMove!=null){finishDockMove(false);return;}
        if(materialDesktop()!=null){materialDesktop().back();return;}
        if(posterStyle!=null && page.equals("games") && gameSection!=null && getCurrentFocus() instanceof PosterGameList.Line){
            String filter=gameSection.posterState.filter;
            View tab=root.findViewWithTag("game:category:"+(filter==null?gameSection.library.filter():filter));
            if(tab!=null&&tab.requestFocusFromTouch())return;
        }
        if(posterStyle!=null && page.equals("classic") && classicGames!=null && classicGames.backToCategory(getCurrentFocus()))return;if(page.equals("classic") && history.isEmpty()){topPage("home");return;}if(settingsHub!=null&&settingsHub.back())return;if(page.equals("settings_all")&&settingsPanel!=null&&settingsPanel.back())return;if(appsExpanded&&page.equals(drawerPage)){collapseApps();return;}if(!history.isEmpty()){
        boolean editedQuick=minimalDetail!=null && page.equals("controls")
                && history.size()==settingsState.getInt("minimal.quick.depth",-1)
                && history.peek().equals(settingsState.getString("minimal.quick.origin"));
        if(page.equals("controls")){settingsState.remove("minimal.quick.depth");settingsState.remove("minimal.quick.origin");}
        boolean quick=settingsHub!=null && history.size()==settingsState.getInt("quick.depth",-1)
                && history.peek().equals(settingsState.getString("quick.origin"));
        if(settingsHub!=null){settingsState.remove("quick.depth");settingsState.remove("quick.origin");}
        page=history.pop();render();
        if(quick)reopenQuick("settings");
        else if(editedQuick && localMinimalShown())reopenQuick(null);
    }else if(expanded){expanded=false;render();}else if(!page.equals(navigationPreferences().startup())){page=navigationPreferences().startup();render();}}
    private String confirmedTab;
    private float swipeStartX, swipeStartY;
    private boolean swipeTabs;
    private MinimalCoverPager minimalPager;
    private MinimalCover adjacentCover(String id){
        if(posterStyle==null || !localMinimalShown())return null;
        MinimalCover preview=minimalPreview(id);
        if(preview==null)return null;
        View content="games".equals(id)?MinimalGames.preview(this):
                "pcstream".equals(id)?StreamPane.preview(this):null;
        if(content!=null)preview.addView(content,new LinearLayout.LayoutParams(-1,0,1));
        return preview;
    }
    private boolean startCoverTouch(MotionEvent event){
        if(minimalPager==null){
            MinimalCover source=(MinimalCover)body;
            String origin=page;
            minimalPager=new MinimalCoverPager(root,source,this::adjacentCover,
                    cancel->super.dispatchTouchEvent(cancel),next->{
                // A refresh, input handover or opened drawer can invalidate a pending settle.
                if(body==source && page.equals(origin) && resumed && !isFinishing() && !isDestroyed()
                        && !appsExpanded && dockMove==null && localMinimalShown()
                        && navigationPreferences().pages().contains(next))topPage(next,true);
            },()->minimalPager=null);
        }
        return minimalPager.down(event,navigationPreferences().pages(),page,motionTime());
    }
    private boolean ownsHorizontalSwipe(View view,int x,int y){
        android.graphics.Rect bounds=new android.graphics.Rect();
        if(!view.getGlobalVisibleRect(bounds)||!bounds.contains(x,y))return false;
        if((view instanceof HorizontalScrollView && !(body instanceof MinimalCover)) || view instanceof android.widget.SeekBar ||
                view instanceof android.widget.EditText || view.canScrollHorizontally(1)||view.canScrollHorizontally(-1))return true;
        if(view instanceof android.view.ViewGroup){
            android.view.ViewGroup group=(android.view.ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)if(ownsHorizontalSwipe(group.getChildAt(i),x,y))return true;
        }
        return false;
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        DisplaySession.touch(this,event);
        if(page.equals("classic") && classicGames!=null && event.getActionMasked()==MotionEvent.ACTION_DOWN)classicGames.onTouchInput();
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            confirmedTab=null;
            swipeStartX=event.getRawX();swipeStartY=event.getRawY();
            View bar=root==null?null:root.findViewWithTag("topNavigationBar");
            android.graphics.Rect bounds=new android.graphics.Rect();
            if(localMinimalShown() && !appsExpanded && dockMove==null
                    && ((MinimalCover)body).swipeArea(swipeStartX,swipeStartY)
                    && !ownsHorizontalSwipe(root,(int)swipeStartX,(int)swipeStartY)){
                swipeTabs=false;
                if(startCoverTouch(event))return true;
            }else{
                if(minimalPager!=null)minimalPager.abort();
                swipeTabs=bar!=null && ScreenRoute.cover(this) && bar.getGlobalVisibleRect(bounds)
                        && (bounds.contains((int)swipeStartX,(int)swipeStartY)
                            || !ownsHorizontalSwipe(root,(int)swipeStartX,(int)swipeStartY));
            }
        }else if(minimalPager!=null){
            if(appsExpanded || dockMove!=null || !resumed)minimalPager.abort();
            else if(minimalPager.event(event))return true;
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_CANCEL)swipeTabs=false;
        if(action==MotionEvent.ACTION_UP && swipeTabs){
            swipeTabs=false;
            float dx=event.getRawX()-swipeStartX,dy=event.getRawY()-swipeStartY;
            if(Math.abs(dx)>=dp(46)&&Math.abs(dx)>Math.abs(dy)*1.5f){
                java.util.List<String> pages=navigationPreferences().pages();
                int index=pages.indexOf(navigationSelection())+(dx<0?1:-1);
                View tab=index>=0&&index<pages.size()?root.findViewWithTag("nav:"+pages.get(index)):null;
                if(tab!=null){
                    MotionEvent cancel=MotionEvent.obtain(event);cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.dispatchTouchEvent(cancel);cancel.recycle();tab.performClick();return true;
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }
    private String checkedKeyName(int code) {
        if (functionSheet!=null || page.equals("remote:hub")) {
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_UP: return "上 (DPAD_UP)";
                case KeyEvent.KEYCODE_DPAD_DOWN: return "下 (DPAD_DOWN)";
                case KeyEvent.KEYCODE_DPAD_LEFT: return "左 (DPAD_LEFT)";
                case KeyEvent.KEYCODE_DPAD_RIGHT: return "右 (DPAD_RIGHT)";
                case KeyEvent.KEYCODE_DPAD_CENTER: return "确定 (DPAD_CENTER)";
            }
        }
        return KeyEvent.keyCodeToString(code);
    }

    private void reportRemoteKey(KeyEvent event, int normalized) {
        String input = checkedKeyName(event.getKeyCode());
        String mapped = page.equals("remote:hub") && normalized == event.getKeyCode()
                ? "" : " → " + checkedKeyName(normalized);
        remoteStatus = "收到 " + input + mapped + "\n重复次数 " + event.getRepeatCount();
        if (inputStatus != null) inputStatus.setText(remoteStatus);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(event.getAction()==KeyEvent.ACTION_DOWN)gameHomeUntil=0;
        if(flipPet!=null&&event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0)flipPet.input();
        if(topology!=null)topology.key(event);
        if(dockMove!=null && handleDockMove(event))return true;
        if(settingsHub!=null&&event.getAction()==KeyEvent.ACTION_DOWN&&settingsHub.key(RemoteKeys.normalize(event.getKeyCode(),false)))return true;
        if(page.equals("settings_all")&&settingsPanel!=null&&event.getAction()==KeyEvent.ACTION_DOWN&&settingsPanel.key(RemoteKeys.normalize(event.getKeyCode(),false)))return true;
        boolean editing=getCurrentFocus() instanceof EditText;
        int normalized=RemoteKeys.normalize(event.getKeyCode(),editing);
        if (page.equals("remote:hub") && normalized != KeyEvent.KEYCODE_BACK) {
            if (normalized == KeyEvent.KEYCODE_MENU) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) openPhonePairing();
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_DOWN) reportRemoteKey(event, normalized);
            if (normalized == KeyEvent.KEYCODE_DPAD_CENTER
                    || (normalized >= KeyEvent.KEYCODE_DPAD_UP && normalized <= KeyEvent.KEYCODE_DPAD_RIGHT)) return true;
        }
        if(!editing && page.equals("classic") && normalized==KeyEvent.KEYCODE_DEL)normalized=KeyEvent.KEYCODE_BACK;
        if (confirmedTab != null && confirmedTab.equals(page) && !editing
                && normalized == KeyEvent.KEYCODE_DPAD_CENTER) {
            View tab = root.findViewWithTag("nav:" + confirmedTab);
            if (tab != null) {
                if (!tab.isFocused()) tab.requestFocusFromTouch();
                return true;
            }
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN && normalized != KeyEvent.KEYCODE_DPAD_CENTER)
            confirmedTab = null;
        if (normalized == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (event.getDownTime() == dockPressTime) return true;
            View current = getCurrentFocus();
            String tag = current == null ? "" : String.valueOf(current.getTag());
            if ((tvPoster() ? !editing : appsHint != null) && !appsExpanded && event.getAction() == KeyEvent.ACTION_DOWN
                    && (tag.startsWith("apps:pin:") || tag.equals("apps:open"))
                    && !focusRows.isEmpty() && focusRows.get(focusRows.size()-1).contains(current)) {
                if (event.getRepeatCount() != 0) return true;
                dockPressTime = event.getDownTime();
                if(tvPoster()){expandApps(tag);return true;}
                handler.removeCallbacks(hideAppsHint);
                if (appsHint.getVisibility() == View.VISIBLE) {
                    expandApps(tag);
                } else {
                    appsHint.setVisibility(View.VISIBLE);
                    if (!store.reduceMotion()) {
                        android.view.animation.TranslateAnimation pulse =
                                new android.view.animation.TranslateAnimation(0,0,-dp(2),dp(2));
                        pulse.setDuration(500);
                        pulse.setRepeatMode(android.view.animation.Animation.REVERSE);
                        pulse.setRepeatCount(3);
                        appsHint.startAnimation(pulse);
                    }
                    handler.postDelayed(hideAppsHint, 3500);
                }
                return true;
            }
        }
        if(page.equals("remote")) reportRemoteKey(event, normalized);
        boolean searchVertical=editing&&page.equals("search")&&(normalized==KeyEvent.KEYCODE_DPAD_UP||normalized==KeyEvent.KEYCODE_DPAD_DOWN);
        if(!editing && page.equals("classic") && classicGames!=null && event.getAction()==KeyEvent.ACTION_DOWN &&
                ((normalized>=KeyEvent.KEYCODE_DPAD_UP && normalized<=KeyEvent.KEYCODE_DPAD_CENTER) || normalized==KeyEvent.KEYCODE_ENTER))
            classicGames.onNavigationInput();
        if(!editing && page.equals("classic") && classicGames!=null && event.getAction()==KeyEvent.ACTION_DOWN && classicGames.enterFromTab(getCurrentFocus(),normalized))return true;
        if(!materialHome()&&!editing&&browsePage()&&event.getAction()==KeyEvent.ACTION_DOWN&&navigateBar(normalized))return true;
        if(!materialHome()&&(!editing||searchVertical)&&(browsePage()||page.equals("settings")||page.equals("gallery")||(wideEditor && page.equals("controls"))||basePage().equals("choose"))&&event.getAction()==KeyEvent.ACTION_DOWN&&moveFocus(normalized))return true;
        if(!editing&&(normalized==KeyEvent.KEYCODE_MENU||normalized==KeyEvent.KEYCODE_BACK)){
            if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled()){
                if(normalized==KeyEvent.KEYCODE_BACK){if(page.equals("classic") && classicGames!=null && classicGames.backToCategory(getCurrentFocus()))return true;if((tvPoster() && mouseBackTime==0) || SystemClock.uptimeMillis()-mouseBackTime>250)onBackPressed();}
                else if(quickMenuAvailable())showQuickPanel();else if(!page.equals("settings"))go("settings");
            }
            return true;
        }
        if(normalized!=event.getKeyCode())event=new KeyEvent(event.getDownTime(),event.getEventTime(),event.getAction(),normalized,event.getRepeatCount(),event.getMetaState(),event.getDeviceId(),event.getScanCode(),event.getFlags(),event.getSource());
        return projected==null?super.dispatchKeyEvent(event):projected.getWindow().superDispatchKeyEvent(event);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e){
        if((e.getActionButton()&MotionEvent.BUTTON_SECONDARY)!=0){if(e.getActionMasked()==MotionEvent.ACTION_BUTTON_RELEASE){mouseBackTime=SystemClock.uptimeMillis();onBackPressed();}return true;}
        return super.dispatchGenericMotionEvent(e);
    }
    private AerialWallpaper aerial;
    private long aerialPosition;
    private String aerialSource;
    private android.graphics.Bitmap aerialPreview;

    private void captureAerialPreview() {
        android.graphics.Bitmap frame = aerial.preview();
        if (frame != null) aerialPreview = frame;
    }

    static final long GAME_WALLPAPER_GRACE_MS = 1200;
    private Runnable pendingWallpaperRelease;

    private void cancelWallpaperRelease() {
        if (pendingWallpaperRelease == null) return;
        handler.removeCallbacks(pendingWallpaperRelease);
        pendingWallpaperRelease = null;
    }

    // The game page already owns a still preview. A redraw must not extend the grace period.
    private void deferWallpaperRelease() {
        if (pendingWallpaperRelease != null || aerial == null) return;
        final AerialWallpaper hidden = aerial;
        pendingWallpaperRelease = new Runnable() {
            @Override public void run() {
                if (pendingWallpaperRelease != this) return;
                pendingWallpaperRelease = null;
                if (aerial != hidden || !"games".equals(page) || !resumed
                        || hidden.getParent() != root) return;
                stopAerial();
                root.removeView(hidden);
            }
        };
        handler.postDelayed(pendingWallpaperRelease, GAME_WALLPAPER_GRACE_MS);
    }

    private void stopAerial() {
        cancelWallpaperRelease();
        if (aerial != null) {
            captureAerialPreview();
            aerialPosition = aerial.stop();
            aerial = null;
        }
    }

    private void render() {
        render(false);
    }

    private void render(boolean fromTopNavigation) {
        saveMaterial();
        renderContent(fromTopNavigation);
    }
    private void renderContent(boolean fromTopNavigation) {
        if(!"display".equals(page))cancelDisplayReminder();
        // A real render (catalog, editor, display or style change) supersedes the overlay.
        overviewRows=null;
        materialPalette=null;coverDetail=false;
        materialControls=null;
        materialBackdrop=null;
        int nextStyle=AppleTvStyle.selected(this);
        if(materialQuick!=null && nextStyle!=AppleTvStyle.CLASSIC)materialQuick.dismiss();
        if(projected!=null && renderedStyle!=nextStyle)projected.dismissQuick();
        if(renderedStyle>=0 && renderedStyle!=nextStyle){
            history.clear();
            appsExpanded=false;
            expanded=false;
            confirmedTab=null;
            page=navigationPreferences().startup();
            if(materialSelected())startMaterial();
        }
        if(renderedStyle>=0 && renderedStyle!=nextStyle &&
                (renderedStyle==AppleTvStyle.TELEVISION || nextStyle==AppleTvStyle.TELEVISION)){
            if(trafficQuick!=null)trafficQuick.dismiss();
            if(shortPanel!=null)shortPanel.dismiss();
            focus.clear();
            navigationReturn.clear();
            lastChannelItem.clear();
        }
        renderedStyle=nextStyle;
        familyDesktop=null;
        boolean showFamily=familyMode!=null && tvPoster() && browsePage() && familyMode.enabled()
                && (page.equals("home") || (history.isEmpty() && page.equals(navigationPreferences().startup())));
        if(showFamily){
            page="home";
            expanded=false;
            appsExpanded=false;
            dockMove=null;
            confirmedTab=null;
        }
        desktopApps=tvPoster()?desktopPrefs.decorate(this,catalog.entries()):Collections.emptyList();
        if(!tvPoster() || !page.equals("home") || appsExpanded)dockMove=null;
        if ((page.equals("home") || page.equals("library")) && !page.equals(drawerPage)) {
            appsExpanded = false;
        }
        rememberViewport();trackedViewport=null;
        if(appsExpanded)rememberDrawerPosition();
        drawerPositionReady=false;
        drawerScroll=null;
        windowLayout=ResponsiveLayout.from(this);
        boolean video = videoHome();
        if (video) {
            android.content.SharedPreferences scenes=getSharedPreferences("home_scenes",0);
            String source=scenes.getString("uploaded_video","")+":"+scenes.getInt("video_scene",-1);
            if(!source.equals(aerialSource)){
                stopAerial();
                aerialPreview=null;
                aerialPosition=0;
                aerialSource=source;
            }
        }
        boolean retainBehindClassic = page.equals("classic") && resumed && aerial != null
                && !"games".equals(renderedPosterPage) && layout().width>layout().height;
        boolean retainBehindGames = page.equals("games") && posterTemplate() && aerialWallpaperAllowed()
                && ("home".equals(renderedPosterPage) || "games".equals(renderedPosterPage));
        boolean keepPlayer = (video || retainBehindClassic || retainBehindGames)
                && resumed && aerial != null && aerial.getParent() == root;
        if (keepPlayer) {
            if (retainBehindGames) {
                captureAerialPreview();
                if (aerialPreview != null) {
                    wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    wallpaper.clearColorFilter();
                    wallpaper.setImageBitmap(aerialPreview);
                }
            }
            aerial.setFrameVisible(!retainBehindGames);
            if (retainBehindGames) deferWallpaperRelease();
            else cancelWallpaperRelease();
        } else {
            stopAerial();
        }
        preparePosterStyle();
        // Evaluate the current layout, including restores and refreshes under an open drawer.
        if (keepPlayer) aerial.setPlaybackActive(video && !wallpaperCoveredByDrawer());
        if(settingsHub!=null)settingsHub.saveOffset();
        handler.removeCallbacks(updateHubValues);
        homeOverview = null;
        settingsHub=null;
        if(settingsPanel!=null){settingsPanel.saveScroll();settingsPanel=null;}if(flipPet!=null)flipPet.beforeRender(page.equals("home"));
        if(isFinishing())return;
        renderedTvStyle=TvHomeStyle.enabled(this);getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        boolean useMinimal=!showFamily && minimalSurface();
        minimalDetail=minimalDetailActive()?new MinimalPanels(this):null;
        foldBackdrop(useMinimal);
        renderedMonitor=MonitorLayout.fitWindow(this,useMinimal||shortInnerOverview());
        renderedDisplayId=displays.current();
        if (!pageAllowed(page)) page = navigationPreferences().startup();
        if (gameSection!=null && (!page.equals("games") || renderedClassicGames))gameSection.detachViews();
        renderedClassicGames=materialHome();
        if (!page.equals("classic") && classicGames != null) {
            classicGames.detachPosterViews();
            if (posterStyle == null) classicGames = null;
        }
        if (!page.equals("home") || (materialHome() && !"home".equals(materialPosition.section))) weather.stopForecast();
        if (!page.startsWith("settings") && !materialSettingsOpen()) weather.cancelSearch();
        gameToolbarReturn=null;
        rebuilding=true;focusRows.clear();browseScroll=null;inputStatus=null;imageGeneration++;
        images.retireExcept(keepPlayer ? wallpaper : null);
        handler.removeCallbacks(hideAppsHint);
        appsHint=null;
        if (keepPlayer) {
            int overlays = root.indexOfChild(aerial)+1;
            root.removeViews(overlays,root.getChildCount()-overlays);
        } else root=new FrameLayout(this);
        int[][] colors={{0xFF27495A,0xFF101E30,0xFF0B1525},{0xFF315B52,0xFF142E30,0xFF0B1B24},{0xFF6A4E48,0xFF302B3F,0xFF161B2B}};
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,page.equals("home")?colors[Math.floorMod(store.theme(),colors.length)]:new int[]{0xFF161C27,0xFF0A0D14,0xFF090C12}));
        if(settingsSurface() && materialSelected()){
            int theme=materialThemeIndex(), mode=MaterialWallpaper.mode(this);
            MaterialWallpaper.Source sample=theme==3 || mode==MaterialWallpaper.ADAPTIVE
                    ?new MaterialWallpaper.Source(this,store):null;
            MaterialStyle palette=resolveMaterial(theme,mode,sample);
            controlBindings=new AmbientControlGlass.Bindings(materialControls);
            root.setBackgroundColor(palette.page);
        }else if(settingsSurface())root.setBackgroundColor(SettingsUi.BACKGROUND);
        if (!keepPlayer) {
        if(projected==null)setContentView(root);else projected.replace(root);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(or>ol && ob>ot && (r-l!=or-ol || b-t!=ob-ot))scheduleOutputRefresh();});
        wallpaper=new ImageView(this);wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);root.addView(wallpaper,new FrameLayout.LayoutParams(-1,-1));
        if (video) {
            if (aerialPreview != null) wallpaper.setImageBitmap(aerialPreview);
            else paintBackground(store.background());
            if (resumed) {
                aerial = new AerialWallpaper(this,aerialPosition,wallpaper);
                if (wallpaperCoveredByDrawer()) aerial.setPlaybackActive(false);
                root.addView(aerial,new FrameLayout.LayoutParams(-1,-1));
            }
        } else if(!materialHome() && (nativeDock() || page.equals("home") || styledPosterPage())){
            if (styledPosterPage() && posterPreviewVisible()) wallpaper.setImageBitmap(aerialPreview);
            else paintBackground(store.background());
        }
        }
        prepareControlGlass();
        View tint=new View(this);tint.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,page.equals("home")?new int[]{0x38080D18,0x32080D18,0xD9080D18}:page.equals("games")?new int[]{0xA5080E18,0x9C080E18,0xF5080E18}:new int[]{0x00000000,0x00000000}));root.addView(tint,new FrameLayout.LayoutParams(-1,-1));
        if (retainBehindClassic) tint.setBackground(root.getBackground().getConstantState().newDrawable());
        if (applePage()) tint.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xD5101118, 0xDF101018, 0xFA09090C}));
        if(nativeDock() || (applePage() && page.equals("games"))) tint.setBackground(new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x75020810,0x10020810,0x16020810,0xA9020810}));
        if(page.equals("games") && ConsoleGameCenter.landscape(this))
            tint.setBackground(ConsoleGameCenter.sceneShade());
        if (styledPosterPage() && !page.equals("home") && !settingsSurface()) {
            tint.setBackground(posterStyle.environment());
        }
        immersiveBackdrop = null;
        if (posterStyle != null && (page.equals("pcstream") || page.equals("library") || PosterMediaSection.PAGE.equals(page))) {
            posterStyle.bindChannelSurface(tint, true, page.equals("library") || page.equals("pcstream"));
        }
        if (posterStyle != null && (page.equals("games") || page.equals("classic"))) {
            posterStyle.bindGallerySurface(tint);
            immersiveBackdrop = new FrameLayout(this);
            immersiveBackdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            root.addView(immersiveBackdrop, new FrameLayout.LayoutParams(-1, -1));
        }
        if(useMinimal)wallpaper.setScaleType(ImageView.ScaleType.CENTER_CROP);
        body=useMinimal?new MinimalCover(this):new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);int pad=dp(layout().horizontalInset);int verticalPad=dp(layout().verticalInset);body.setPadding(pad,verticalPad,pad,verticalPad);root.addView(body,new FrameLayout.LayoutParams(-1,-1));
        editorScene=null;
        if(minimalDetail!=null)minimalDetail.detailPage(body);
        wideEditor=minimalDetail==null && wideSettings() && Arrays.asList("columns","controls","manage","edit","background","picture","gallery","choose").contains(basePage());
        if(wideEditor)buildWideEditor();
        if (minimalDetail==null && !wideEditor && posterStyle != null && settingsSurface() && !hubRoute()) {
            AmbientControlGlass.Layer layer = "edit".equals(basePage()) || "manage".equals(basePage())
                    || "choose".equals(basePage()) ? AmbientControlGlass.Layer.CONTROL : AmbientControlGlass.Layer.SETTINGS;
            int radius = posterStyle.tokens.px(AmbientTokens.CARD_RADIUS);
            bindControl(tint, (view, skin) -> view.setBackground(skin.panel(0, AmbientControlGlass.Layer.BACKDROP)));
            bindControl(body, (view, skin) -> view.setBackground(skin.panel(radius, layer)));
            int sheetInset = posterStyle.tokens.px(AmbientTokens.SHEET_MARGIN);
            int inner = posterStyle.tokens.px(AmbientTokens.PAD);
            body.setPadding(inner * 2,inner,inner * 2,inner);
            FrameLayout.LayoutParams sheet = (FrameLayout.LayoutParams) body.getLayoutParams();
            sheet.setMargins(sheetInset,sheetInset,sheetInset,sheetInset);
        }
        if(materialControls!=null && settingsSurface()){
            coverDetail=Flip5Cards.active(this);
            if(coverDetail){
                body.setTag("cover:detail");
                body.setPadding(cp(14),cp(6),cp(14),cp(6));
            }
            tint.setBackgroundColor(materialPalette.page);
            body.setBackgroundColor(materialPalette.page);
        }
        root.setOnApplyWindowInsetsListener((v,insets)->{
            // Insets dispatched to this content view exclude the portions already handled by decor.
            android.graphics.Rect safe=ResponsiveLayout.obscuredEdges(this,insets);
            // On HDMI the visible system bars and the configured TV safe area protect the
            // overview. Handset gesture and camera margins do not occupy the monitor.
            if(body instanceof MinimalCover){
                ((MinimalCover)body).insets(insets);
                safe.setEmpty();
            }else if(minimalDetail!=null){
                Rect frame=getWindowManager().getCurrentWindowMetrics().getBounds();
                safe=CoverPanelLayout.insets(this,insets,v.getWidth()>0?v.getWidth():frame.width(),
                        v.getHeight()>0?v.getHeight():frame.height());
            }else if (Flip5Cards.active(this)) {
                MaterialHome desktop=body.findViewWithTag("material:container");
                if(desktop!=null && desktop.cover!=null){
                    // Keep wallpaper and page full bleed. Only the card layout consumes
                    // the physical insets, never a second set of margins on the body.
                    desktop.cover.updateInsets(insets);
                    safe.setEmpty();
                }else if(coverDetail){
                    android.graphics.Rect frame=getWindowManager().getCurrentWindowMetrics().getBounds();
                    safe=CoverPanelLayout.insets(this,insets,v.getWidth()>0?v.getWidth():frame.width(),
                            v.getHeight()>0?v.getHeight():frame.height());
                }else safe=ResponsiveLayout.obscuredEdges(insets);
            } else if (hdmiBrowseLayout()) {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars());
                    safe.set(bars.left, bars.top, bars.right, bars.bottom);
                }
            }
            if (minimalDetail==null && !wideEditor && posterStyle != null && settingsSurface() && !hubRoute()) {
                int margin = posterStyle.tokens.px(AmbientTokens.SHEET_MARGIN);
                safe.left += margin; safe.top += margin; safe.right += margin; safe.bottom += margin;
            }
            FrameLayout.LayoutParams content=(FrameLayout.LayoutParams)body.getLayoutParams();
            if(content.leftMargin!=safe.left || content.topMargin!=safe.top || content.rightMargin!=safe.right || content.bottomMargin!=safe.bottom){
                content.setMargins(safe.left,safe.top,safe.right,safe.bottom);
                body.setLayoutParams(content);
                scheduleOutputRefresh();
            }
            return insets;
        });
        root.requestApplyInsets();
        if(materialHome()){
            renderMaterial();
            if(startupRoutingComplete)root.post(this::checkStartupUpdate);
            return;
        }
        if(showFamily){
            FamilyDesktop view=new FamilyDesktop(this,posterStyle,familyMode,desktopApps,catalog.loaded(),catalog.error(),
                    focusRows,tag->focus.put("family",tag),this::editFamilyMode,()->{
                        familyMode.exit();
                        switchFamilyMode();
                    });
            familyDesktop=view;
            body.addView(view,new LinearLayout.LayoutParams(-1,-1));
            rebuilding=false;
            view.post(()->{if(familyDesktop==view)view.restore(focus.get("family"));});
            if(startupRoutingComplete)root.post(this::checkStartupUpdate);
            return;
        }
        animatePosterPage(fromTopNavigation);
        if (browsePage()) {
            browse();
            if (appsExpanded && page.equals(drawerPage)) {
                buildingDrawer = true;
                try { appsDrawer(); } finally { buildingDrawer = false; }
            }
            restoreFocus();
            if (page.equals("home") && !appsExpanded && flipPet!=null) flipPet.attach(root,resumed);
            if (startupRoutingComplete) root.post(this::checkStartupUpdate);
            return;
        }
        if(hubRoute()){
            if(page.equals("settings_all")){
                page="settings";
                while("settings".equals(history.peek())||"settings_all".equals(history.peek()))history.pop();
            }
            buildHub();
            return;
        }
        if(page.equals("settings")){
            renderedPhoneSettings=phoneSettingsMode();
            if(renderedPhoneSettings)renderPhoneSettings();else renderSettingsOverview();
            trackSettingsViewport(renderedPhoneSettings?"settings:phone-scroll":"settings:overview-scroll");
            return;
        }
        if(page.equals("settings_all")){renderSettings();return;}
        if(editorScene!=null){buildWideRows();return;}
        if(basePage().equals("choose")){renderAppPicker(argument());restoreFocus();return;}
        if(wideEditor){
            TextView back=button("‹  "+(page.equals("gallery")?"首页壁纸":"首页与应用"),this::onBackPressed);
            back.setTag("button:‹ 返回");back.setFocusable(false);back.setBackground(null);
            back.setTextColor(TvSettingsScene.WHITE);back.setPadding(0,0,0,0);
            body.addView(back,-2,-2);
            TextView heading=text(title(),26);heading.setTextColor(TvSettingsScene.WHITE);
            heading.setTypeface(null,android.graphics.Typeface.BOLD);
            body.addView(heading);
        }else if(minimalDetail!=null){
            minimalDetail.detailHeader(body,"edit".equals(basePage())?label(argument()):title(),this::onBackPressed,null);
        }else if(materialControls!=null){
            MaterialPopups.detailHeader(body,button("‹ 返回",this::onBackPressed),text(title(),24));
        }else{
            LinearLayout header=new LinearLayout(this);header.addView(button("‹ 返回",this::onBackPressed));TextView title=text(title(),compact()?20:24);title.setPadding(dp(12),0,0,0);header.addView(title,new LinearLayout.LayoutParams(0,-1,1));body.addView(header);
        }
        if(minimalDetail==null && !wideEditor && materialControls==null && !page.equals("settings")){TextView trail=text("设置 / "+title(),12);trail.setTextColor(styledPosterPage()?posterStyle.palette.textSecondary:0xFF9EB3CE);controlLabel(trail,true);trail.setPadding(dp(4),dp(8),0,0);body.addView(trail);}
        ScrollView scroller=new ScrollView(this);LinearLayout rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);rows.setPadding(0,dp(14),0,dp(12));scroller.addView(rows);body.addView(scroller,new LinearLayout.LayoutParams(-1,0,1));
        if(coverDetail){
            scroller.setTag("cover:detail-scroll");
            rows.setPadding(0,cp(4),0,cp(8));
        }
        if(wideEditor)scroller.setVerticalScrollBarEnabled(false);
        String scrollKey = "detailScroll:" + page;
        int savedPosition = settingsState.getInt(scrollKey, 0);
        scroller.setOnScrollChangeListener((v, x, y, oldX, oldY) -> settingsState.putInt(scrollKey, y));
        switch(basePage()){
            case "columns":columnEditor(rows);break;
            case "controls":controlEditor(rows);break;
            case "flippet":petSettings(rows);break;
            case "connections":row(rows,"无线网络","连接与管理 Wi-Fi",()->system(Settings.ACTION_WIFI_SETTINGS));row(rows,"蓝牙与手柄","配对遥控器、手柄和音箱",()->system(Settings.ACTION_BLUETOOTH_SETTINGS));row(rows,"存储空间","查看剩余容量与外接存储",()->system(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));break;
            case "appearance":
                interfaceStyleSetting(rows);
                paletteSetting(rows);
                row(rows,"屏幕安全边距",ScreenPreferences.safeArea(this)+"% · 避免电视裁切边缘",()->ScreenSettingsActivity.open(this));row(rows,"减少动态效果",store.reduceMotion()?"已开启":"已关闭",()->store.reduceMotion(!store.reduceMotion()));row(rows,"首页背景","添加图片、固定显示",()->go("background"));row(rows,"常用应用","添加、排序、更换与移除",()->go("manage"));break;
            case "background":backgroundSettings(rows);break;
            case "gallery":gallery(rows);break;
            case "picture":preview(rows,argument());break;
            case "manage":manage(rows);break;
            case "edit":edit(rows,argument());break;
    
            case "device":row(rows,"播放声音输出","手机 · 电视 · 蓝牙",()->go("audio_output"));row(rows,"声音与快捷控制","音量、静音、无线网络",()->go("quick"));row(rows,"显示与连接","画面、亮度与外接屏",()->go("display"));row(rows,"遥控器检查","查看按键与操作说明",()->go("remote"));break;
            case "quick":quick(rows);break;
            case "audio_output":audioOutput(rows);break;
            case "display":displaySettings(rows);break;
            case "remote":
                if (page.equals("remote:hub")) {
                    note(rows,"按方向键或确定键查看识别结果，按返回键退出检查。");
                } else {
                    row(rows,"扫码连接手机","方向键、触控板与设置",this::openPhonePairing);
                }
                inputStatus=text(remoteStatus,17);
                rows.addView(inputStatus);
                if (page.equals("remote:hub")) {
                    TextView pair = note(rows,"菜单键或点此扫码连接手机");
                    pair.setOnClickListener(v -> openPhonePairing());
                    pair.setFocusable(false);
                } else {
                    note(rows,"方向键移动，确认打开。菜单进入设置，返回逐级退出。\n长按应用图标可整理。鼠标右键返回上一页。\n首页键由安卓系统交给当前默认桌面。");
                }
                for (int id : InputDevice.getDeviceIds()) {
                    InputDevice device=InputDevice.getDevice(id);
                    if (device!=null && !device.isVirtual() && (device.getSources()
                            & (InputDevice.SOURCE_DPAD|InputDevice.SOURCE_KEYBOARD|InputDevice.SOURCE_MOUSE))!=0)
                        note(rows,device.getName());
                }
                break;
            case "more":row(rows,"默认桌面","查看或更改默认桌面",this::chooseDefaultHome);row(rows,"关于悦伴",versionLabel(),()->go("about"));break;
            case "about":note(rows,aboutText(versionLabel(), ""));updateSetting(rows);supportSetting(rows);break;
        }
        if(wideEditor)for(int i=0;i<rows.getChildCount();i++){
            View v=rows.getChildAt(i);
            if(v instanceof TextView && v.isFocusable()){
                TextView t=(TextView)v;
                t.setText(t.getText().toString().split("\n")[0]);gridButton(t);
                if(page.equals("controls"))focusRows.add(Collections.singletonList(v));
            }
        }
        if(coverDetail)new CoverAlert(this,materialPalette).styleBody(rows);
        if(minimalDetail!=null){scroller.setVerticalScrollBarEnabled(false);minimalDetail.detailRows(rows);}
        restoreFocus();
        if (savedPosition > 0) scroller.post(() -> scroller.scrollTo(0, savedPosition));
    }
    private String networkSummary(){
        try{android.net.ConnectivityManager manager=getSystemService(android.net.ConnectivityManager.class);android.net.NetworkCapabilities caps=manager.getNetworkCapabilities(manager.getActiveNetwork());
            if(caps!=null&&caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI))return "正在使用 Wi-Fi";
            if(caps!=null)return "连接或更换 Wi-Fi";
            return "未连接网络";
        }catch(RuntimeException e){return "连接或更换 Wi-Fi";}
    }
    private void openRemoteMapping(){
        Intent intent=AmbientControlGlass.child(this,new Intent(this,RemoteLearningActivity.class));
        // The phone may rotate back to portrait as soon as Home loses the foreground.
        if ((posterStyle!=null || materialPalette!=null) && MonitorLayout.enabled(this) && layout().width > layout().height) {
            intent.putExtra(RemoteLearningActivity.MIRRORED_LANDSCAPE,true);
        }
        startActivity(intent);
        openingMirroredChild=intent.getBooleanExtra(RemoteLearningActivity.MIRRORED_LANDSCAPE,false);
    }
    boolean phoneSettingsMode() {
        return !DeviceCapabilities.hasPhysicalPresentation(this);
    }

    private void renderPhoneSettings() {
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = button("‹ 返回", this::onBackPressed);
        header.addView(back);
        TextView heading = text("悦伴设置", 20);
        heading.setPadding(dp(12), 0, dp(8), 0);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        TextView all = button("全部设置", () -> go("settings_all"));
        header.addView(all);
        focusRows.add(Arrays.asList(back, all));
        body.addView(header);
        ScrollView scroll = new SettingsPanel.PanelScrollView(this);
        scroll.setTag("settings:phone-scroll");
        LinearLayout rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        AudioManager audio = getSystemService(AudioManager.class);
        new SettingsOverview(this, focusRows, this::focusStyle).desktopSettings(rows, id -> {
            focus.put("settings", "settings:quick:" + id);
            openDesktopSetting(id);
        });
        phoneSetting(rows, "phone-volume", "媒体音量", "音量、静音与播放／暂停", () -> chooseVolume(audio));
        phoneSetting(rows, "phone-apps", "应用管理", "添加、排序或移除常用应用", () -> go("manage"));
        phoneSetting(rows, "phone-wallpaper", "壁纸", "固定图片与动态视频", () -> go("background"));
        phoneSetting(rows, "phone-overview", "总览信息", "时间、天气与设备信息", this::chooseOverviewInfo);
        phoneSetting(rows, "phone-features", "功能管理", "按需运行、后台遥控与图片缓存", this::showFeatures);
        phoneSetting(rows, "phone-version", "版本与更新", versionLabel(), this::showPhoneVersion);
        phoneSetting(rows, "support", "支持悦伴", "项目主页、软件分享、反馈与赞赏", this::openSupport);
        restoreFocus();
    }

    private void phoneSetting(LinearLayout rows, String id, String title, String hint, Runnable action) {
        setting(rows, id, title, hint, () -> {
            focus.put("settings", "setting:" + id);
            action.run();
        });
        focusRows.add(Collections.singletonList(rows.getChildAt(rows.getChildCount() - 1)));
    }

    private Runnable restoreSupportPanel;
    private static final int QUICK_SUPPORT = 7313;

    private void openSupport() {
        // Keep the optional activity out of the launcher's DEX type references.
        rememberSettingsBehindChild();
        startActivity(AmbientControlGlass.child(this,new Intent().setClassName(this, "local.yueban.independent.SupportActivity")));
    }

    private void supportSetting(LinearLayout rows) {
        setting(rows, "support", "支持悦伴", "项目主页、软件分享、反馈与赞赏", this::openSupport);
    }

    private AlertDialog functionSheet;
    private UpdateActivity.Content updateSheet;
    private LinearLayout sheetBody(){
        LinearLayout body=new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20),dp(6),dp(20),dp(4));
        return body;
    }
    private AlertDialog functionDialog(String title,LinearLayout body){
        ScrollView scroll=new ScrollView(this);
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        AlertDialog sheet=SettingsUi.dialog(this).setTitle(title).setView(scroll)
            .setNegativeButton("关闭",null).create();
        View origin=getCurrentFocus();
        sheet.setOnDismissListener(d->{
            if(functionSheet!=sheet)return;
            if(updateSheet!=null)updateSheet.stop();
            updateSheet=null;
            functionSheet=null;
            if(origin!=null && origin.isAttachedToWindow() && origin.isShown() && !isFinishing())
                origin.requestFocus();
        });
        functionSheet=sheet;
        return sheet;
    }
    private void showFeatures(){
        showFeatures(null);
    }
    void showFeatures(Runnable onDiscoveryEnabled){
        if(functionSheet!=null)return;
        LinearLayout body=sheetBody();
        SettingsUi.padDialogBody(body);
        AlertDialog sheet=functionDialog("功能管理",body);
        FeatureRuntime runtime=FeatureRuntime.get(this);
        for(Feature f:Feature.values()){
            TextView row=featureRow(f.key);
            updateFeatureRow(row,f,runtime.mode(f));
            row.setOnClickListener(v->{
                Mode old=runtime.mode(f);
                if(f==Feature.PHONE_REMOTE && old==Mode.ON_DEMAND){
                    sheet.dismiss();
                    openPhonePairing();
                    return;
                }
                if(f==Feature.WEATHER && old==Mode.OFF && info().getString("coords","").isEmpty()){
                    sheet.dismiss();
                    chooseWeatherCity(true);
                    return;
                }
                if(f==Feature.PHONE_REMOTE && old==Mode.BACKGROUND){
                    dialog().setTitle("暂停手机遥控？")
                            .setMessage("当前手机将断开连接。保留配对，可用触屏或实体遥控器重新开启。")
                            .setNegativeButton("取消",null)
                            .setPositiveButton("暂停",(d,i)->{
                                if(sheet.isShowing() && runtime.mode(f)==Mode.BACKGROUND)
                                    runtime.setMode(f,Mode.OFF);
                                updateFeatureRow(row,f,runtime.mode(f));
                            }).show();
                    return;
                }
                Mode next=old!=Mode.OFF?Mode.OFF:f==Feature.PHONE_REMOTE?Mode.BACKGROUND:Mode.ON_DEMAND;
                runtime.setMode(f,next);
                if(f==Feature.WEATHER && next==Mode.OFF)weather.cancelSearch();
                updateFeatureRow(row,f,runtime.mode(f));
                if(onDiscoveryEnabled!=null && f==Feature.STREAM_DISCOVERY && next==Mode.ON_DEMAND){
                    sheet.dismiss();
                    onDiscoveryEnabled.run();
                }
            });
            SettingsUi.addDialogRow(body,row);
        }
        PageExtensions extensions=runtime.extensions();
        for(PageExtensions.Definition<?> item:extensions.definitions()){
            TextView row=featureRow(item.key());
            updateExtensionRow(row,item,extensions.mode(item));
            row.setOnClickListener(v->{
                Mode next=extensions.mode(item)==Mode.OFF?Mode.ON_DEMAND:Mode.OFF;
                extensions.setMode(item,next);
                updateExtensionRow(row,item,extensions.mode(item));
            });
            SettingsUi.addDialogRow(body,row);
        }
        TvSettingsPopup.fitRows(this,body);
        sheet.setOnShowListener(d->{
            View first=onDiscoveryEnabled==null?body.getChildAt(0)
                    :body.findViewWithTag("feature:"+Feature.STREAM_DISCOVERY.key);
            first.requestFocusFromTouch();
        });
        sheet.show();
    }

    private TextView featureRow(String key){
        TextView row=new TextView(this);
        row.setTag("feature:"+key);
        row.setFocusable(true);
        if(TvSettingsPopup.enabled(this))TvSettingsPopup.feature(this,row);
        else SettingsUi.button(row);
        if(materialPalette!=null)MaterialPopups.item(row,materialPalette);
        return row;
    }
    private void updateExtensionRow(TextView row,PageExtensions.Definition<?> item,Mode mode){
        featureText(row,item.title,mode==Mode.OFF?"已关闭":"按需开启",item.hint);
    }
    private void updateFeatureRow(TextView row,Feature f,Mode mode){
        String title,hint;
        String status=mode==Mode.OFF?"已关闭":"按需开启";
        switch(f){
            case STREAM_DISCOVERY:
                title="电脑发现";hint="进入串流页时搜索，离开后停止";break;
            case PHONE_REMOTE:
                title="手机遥控";
                if(mode==Mode.ON_DEMAND){status="未配对";hint="打开配对页，扫码连接手机";}
                else {status=mode==Mode.OFF?"已暂停":"允许后台运行";hint="暂停后断开连接，保留配对记录";}
                break;
            case WEATHER:
                title="总览天气";hint="仅在总览更新，关闭后保留城市";break;
            case PET:
                title="桌面宠物";hint="只在总览显示，离开后停止";break;
            case GAME_ART_CACHE:
                title="游戏图片缓存";hint="关闭后释放缓存，保留本地图片";break;
            default:throw new AssertionError(f);
        }
        featureText(row,title,status,hint);
    }
    private void featureText(TextView row,String title,String status,String hint){
        String label=title+"　·　"+status;
        android.text.SpannableString lines=new android.text.SpannableString(label+"\n"+hint);
        lines.setSpan(new android.text.style.RelativeSizeSpan(0.84f),label.length()+1,lines.length(),0);
        row.setText(lines);
    }

    private void showKeyCheck(){
        if(functionSheet!=null)return;
        LinearLayout body=sheetBody();
        TextView status=text("等待按键",20);
        status.setPadding(dp(12),dp(12),dp(12),dp(12));
        status.setMinLines(2);
        status.setGravity(Gravity.CENTER);
        if(materialPalette!=null)status.setBackground(MaterialPopups.states(this,materialPalette,materialPalette.card));
        else status.setBackground(AmbientControlGlass.from(this).inset(dp(12)));
        body.addView(status);
        TextView help=text("按方向键或确定键查看识别结果，按返回键退出。",15);
        help.setPadding(0,dp(12),0,dp(8));body.addView(help);
        LinearLayout devices=sheetBody();
        devices.setVisibility(View.GONE);
        for(int id:InputDevice.getDeviceIds()){
            InputDevice device=InputDevice.getDevice(id);
            if(device!=null && !device.isVirtual() && (device.getSources()
                    & (InputDevice.SOURCE_DPAD|InputDevice.SOURCE_KEYBOARD|InputDevice.SOURCE_MOUSE))!=0)
                devices.addView(text(device.getName(),14));
        }
        TextView toggle=text("长按确定或点此查看输入设备",15);
        toggle.setPadding(0,dp(6),0,dp(6));
        toggle.setOnClickListener(v->{
            boolean expand=devices.getVisibility()!=View.VISIBLE;
            devices.setVisibility(expand?View.VISIBLE:View.GONE);
            toggle.setText(expand?"长按确定或点此收起输入设备":"长按确定或点此查看输入设备");
        });
        if(devices.getChildCount()>0){body.addView(toggle);body.addView(devices);}
        TextView pair=text("菜单键或点此扫码连接手机",15);
        pair.setPadding(0,dp(10),0,dp(6));body.addView(pair);
        AlertDialog sheet=functionDialog("遥控按键检查",body);
        pair.setOnClickListener(v->openPhonePairing());
        status.setFocusable(true);
        if(TvSettingsPopup.enabled(this)){
            status.setFocusableInTouchMode(true);
            status.setFocusedByDefault(true);
            sheet.setOnShowListener(d->status.requestFocusFromTouch());
        }else sheet.setOnShowListener(d->status.requestFocus());
        sheet.setOnKeyListener((d,code,event)->{
            if(RemoteKeys.normalize(code,false)==KeyEvent.KEYCODE_DPAD_CENTER &&
                    event.getAction()==KeyEvent.ACTION_DOWN && event.isLongPress() && devices.getChildCount()>0)
                toggle.performClick();
            int key=RemoteKeys.normalize(code,false);
            if(key==KeyEvent.KEYCODE_BACK){
                if(event.getAction()==KeyEvent.ACTION_UP)sheet.dismiss();
                return true;
            }
            if(key==KeyEvent.KEYCODE_MENU){
                if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0)openPhonePairing();
                return true;
            }
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                if(topology!=null)topology.key(event);
                String mapped=key==code?"":" → "+checkedKeyName(key);
                status.setText("收到 "+checkedKeyName(code)+mapped+"\n重复次数 "+event.getRepeatCount());
            }
            return key==KeyEvent.KEYCODE_DPAD_CENTER ||
                (key>=KeyEvent.KEYCODE_DPAD_UP && key<=KeyEvent.KEYCODE_DPAD_RIGHT);
        });
        sheet.show();
    }
    private void openUpdates() {
        openUpdates(false);
    }

    private void openUpdates(boolean fromQuickAbout) {
        if(posterStyle!=null && (fromQuickAbout||"settings".equals(page)||"settings_all".equals(page))){
            if(functionSheet!=null)return;
            LinearLayout body=sheetBody();
            UpdateActivity.Content content=new UpdateActivity.Content(this,handler,body,true);
            if(!UpdateCenter.ready)UpdateCenter.check(this,null);
            // Hide inactive controls before the dialog measures its initial height.
            content.start();
            TvSettingsPopup.fitRows(this,body);
            AlertDialog sheet=functionDialog("版本与更新",body);
            updateSheet=content;
            sheet.setOnShowListener(ignored -> content.focusOnOpen(sheet));
            sheet.show();
            return;
        }

        rememberSettingsBehindChild();
        startActivity(AmbientControlGlass.child(this,new Intent(this, UpdateActivity.class).putExtra("check_now", true)));
    }

    private void updateSetting(LinearLayout rows) {
        if (!BuildConfig.COEXIST_TEST)
            setting(rows, "check-update", "版本与更新", "检查新版本，查看更新说明", this::openUpdates);
    }

    private void showPhoneVersion() {
        String version = versionLabel();
        try {
            android.content.pm.PackageInfo installed = getPackageManager().getPackageInfo(getPackageName(), 0);
            version = installed.versionName + "（" + installed.versionCode + "）";
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        String info = aboutText(version, "悦伴独立手机版 ");
        if (BuildConfig.COEXIST_TEST) info += "\n当前未配置手机版更新源。";
        AlertDialog.Builder builder = dialog().setTitle("版本与更新").setMessage(info)
                .setNegativeButton("支持悦伴", (d,w) -> openSupport())
                .setNeutralButton("项目主页", null);
        if (BuildConfig.COEXIST_TEST) builder.setPositiveButton("关闭", null);
        else builder.setPositiveButton("检查更新", (d,w) -> openUpdates());
        AlertDialog details = builder.show();
        android.widget.Button homepage = details.getButton(AlertDialog.BUTTON_NEUTRAL);
        homepage.setContentDescription("项目主页，在系统浏览器中打开");
        homepage.setOnClickListener(v -> openProjectHomepage());
    }

    private void renderSettingsOverview(){
        new SettingsOverview(this,focusRows,this::focusStyle).render(body,networkSummary(),ScreenPreferences.scale(this)+"% · 调整大小",id->{
            focus.put("settings","settings:quick:"+id);
            switch(id){
            case "back":onBackPressed();break;
            case "support":openSupport();break;
            case "update":openUpdates();break;
            case "all":settingsState.putBoolean("coverContent",false);settingsState.putBoolean("content",false);go("settings_all");break;
            case "wifi":system(Settings.ACTION_WIFI_SETTINGS);break;
            case "bluetooth":system(Settings.ACTION_BLUETOOTH_SETTINGS);break;
            case "volume":chooseVolume((AudioManager)getSystemService(AUDIO_SERVICE));break;
            case "audio":showAudioPicker();break;
            case "screen":ScreenSettingsActivity.open(this);break;
            case "pet":go("flippet");break;
            case "navigation":chooseNavigation();break;
            case "overview-info":chooseOverviewInfo();break;
            case "physical-remote":openRemoteMapping();break;
            case "launcher":case "interface-style":openDesktopSetting(id);break;
            case "background":go("background");break;
            case "pair":openPhonePairing();break;
            }
        });restoreFocus();
    }

    private String remoteAccessibilityStatus() {
        return PhoneRemoteAccessibility.status(this).label();
    }

    private void openMirrorPicture() {
        openMirrorPicture(false);
    }

    private void openMirrorPicture(boolean fromDisplaySettings) {
        DisplayRoute route = DisplayRoute.read(this);
        Display display = route.settings();
        if (display == null) {
            if (!fromDisplaySettings && route.onlyLocalVisible()) toast("请先连接外接显示器");
            else MirrorHelp.hint(this, MirrorHelp.NO_TARGET);
            return;
        }
        MirrorSettings.choose(this, display);
    }

    private void openRemoteAccessibility() {
        PhoneRemoteAccessibility.Status status = PhoneRemoteAccessibility.status(this);
        if (!status.bound && Boolean.FALSE.equals(status.enabled)) toast("在无障碍设置中选择「" + getString(R.string.remote_service_name) + "」并开启");
        system(Settings.ACTION_ACCESSIBILITY_SETTINGS);
    }

    private void remoteAccessibilitySetting(LinearLayout rows) {
        setting(rows, "remote-permission", "控制其他应用", remoteAccessibilityStatus(), this::openRemoteAccessibility);
    }
    private boolean audioPage(){return page.equals("audio_output");}
    private void renderSettings(){
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);TextView back=button("‹ 返回",this::onBackPressed);back.setTag("settings:host-back");header.addView(back);
        TextView heading=text("全部设置",ScreenRoute.cover(this)?20:26);heading.setPadding(dp(12),0,0,0);header.addView(heading);body.addView(header);
        settingsPanel=new SettingsPanel(this,settingsState,this::settingsContent,this::focusStyle);settingsPanel.build(body);
        final SettingsPanel panel=settingsPanel;root.post(()->{if(panel!=settingsPanel)return;panel.restore();rebuilding=false;});
    }
    private void setting(LinearLayout rows,String id,String title,String value,Runnable action){row(rows,title,value,action);rows.getChildAt(rows.getChildCount()-1).setTag("setting:"+id);}
    private void settingsContent(int category,LinearLayout rows){
        switch(category){
        case 0:
            setting(rows,"wifi","Wi-Fi 网络",networkSummary(),()->system(Settings.ACTION_WIFI_SETTINGS));
            setting(rows,"gamepad","统一手柄","Eden 与 RetroArch 的玩家 1",()->startActivity(new Intent(this,UnifiedPadActivity.class)));
            setting(rows,"bluetooth","连接手柄 / 音箱","蓝牙配对与管理",()->system(Settings.ACTION_BLUETOOTH_SETTINGS));
            android.os.StatFs disk=new android.os.StatFs(getFilesDir().getAbsolutePath());
            setting(rows,"feature-management","功能管理","按需运行、后台遥控与图片缓存",this::showFeatures);
            setting(rows,"storage","手机存储",android.text.format.Formatter.formatFileSize(this,disk.getAvailableBytes())+" 可用 · 查看容量",()->system(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
            break;
        case 1:
            section(rows,"声音");setting(rows,"audio-output","声音输出","管理播放设备与音量",()->go("audio_output"));
            AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
            setting(rows,"volume","媒体音量",audio.getStreamVolume(AudioManager.STREAM_MUSIC)+" / "+audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),()->chooseVolume(audio));
            setting(rows,"mute","静音",audio.isStreamMute(AudioManager.STREAM_MUSIC)?"已开启":"已关闭",()->toggleMediaMute(audio));
            section(rows,"画面");
            setting(rows,"screen","画面大小","界面大小、画面边距与校准",()->{
                rememberSettingsBehindChild();
                ScreenSettingsActivity.open(this);
            });
            setting(rows,"scale","界面大小",ScreenPreferences.scale(this)+"%",()->screenChoice(true));
            setting(rows,"margin","画面边缘留白",ScreenPreferences.safeArea(this)+"%",()->screenChoice(false));
            setting(rows,"direction","悦伴界面方向",orientationLabel(),this::chooseHomeOrientation);
            setting(rows,"calibration","检查画面边缘与比例","显示校准画面",()->startActivity(AmbientControlGlass.child(this,new Intent(this,ScreenCalibrationActivity.class))));
            break;
        case 2:
            interfaceStyleSetting(rows);
            setting(rows,"navigation","首页与导航","添加页面、调整顺序、选择启动页",this::chooseNavigation);
            setting(rows,"overview-info","总览信息","选择显示项目与天气城市",this::chooseOverviewInfo);
            backgroundSettings(rows);
            setting(rows,"apps","常用应用","添加、排序、更换与移除",()->go("manage"));
            paletteSetting(rows);
            setting(rows,"motion","减少动态效果",store.reduceMotion()?"已开启":"已关闭",()->store.reduceMotion(!store.reduceMotion()));
            setting(rows,"launcher","默认桌面","查看或更改默认桌面",this::chooseDefaultHome);break;
        case 3:
            setting(rows,"welcome-guide","首次使用指南","手机扫码、跨应用遥控与无线调试",()->openSetup(false));
            setting(rows,"phone-remote","手机遥控","扫码配对、重新连接和解除配对。",this::openPhonePairing);
            remoteAccessibilitySetting(rows);
            if (Build.VERSION.SDK_INT >= 30)
                setting(rows,"wireless-pairing","无线调试配对","在遥控手机输入主机配对码，悦伴和 HDMI 共用配对",()->HongguoDisplay.showWirelessPairing(this));
            setting(rows,"physical-remote","实体遥控器","检测按键，按需自定义",this::openRemoteMapping);
            setting(rows,"remote-test","遥控按键检查","查看收到的按键与操作说明",()->go("remote"));
            break;
        case 4:petSettings(rows);break;
        case 5:
            setting(rows,"system","系统设置","打开 Android 设置",()->system(Settings.ACTION_SETTINGS));
            setting(rows,"setup-wizard","设置向导","分步设置手机遥控、默认桌面和外接显示",()->openSetup(false));
            setting(rows,"system-check","系统检测与故障排查","检查本机状态，按问题单独处理",()->openSetup(true));
            break;
        case 6:
            TextView version = note(rows,aboutText(versionLabel(), "悦伴普通手机版 · "));
            version.setTag("setting:version-info");
            version.setFocusable(true);
            updateSetting(rows);
            supportSetting(rows);
            break;
        }
    }
    private void confirmScreenReset() {
        dialog().setTitle("恢复大小与边距？")
                .setMessage("界面大小从 " + ScreenPreferences.scale(this) + "% 恢复到 100%，画面安全边距从 "
                        + ScreenPreferences.safeArea(this) + "% 恢复到 3%。界面方向和外接屏幕设置保持不变。")
                .setNegativeButton("取消", null)
                .setPositiveButton("恢复", (d, which) -> {
                    if (ScreenPreferences.scale(this) == 100 && ScreenPreferences.safeArea(this) == 3) return;
                    ScreenPreferences.prefs(this).edit().putInt("ui_scale", 100).putInt("safe_area", 3).apply();
                    recreate();
                }).show();
    }

    private void screenChoice(boolean scale){String[] labels=scale?new String[]{"85% · 显示更多","100% · 标准","115% · 较大","130% · 大字"}:new String[]{"0%","2%","3% · 标准","5%","8%"};int[] values=scale?new int[]{85,100,115,130}:new int[]{0,2,3,5,8};int current=scale?ScreenPreferences.scale(this):ScreenPreferences.safeArea(this),selected=-1;for(int i=0;i<values.length;i++)if(values[i]==current)selected=i;
        dialog().setTitle(scale?"界面大小":"安全边距").setSingleChoiceItems(labels,selected,(d,w)->{
            d.dismiss();
            int active = scale ? ScreenPreferences.scale(this) : ScreenPreferences.safeArea(this);
            if (values[w] == active) return;
            ScreenPreferences.prefs(this).edit().putInt(scale?"ui_scale":"safe_area",values[w]).commit();
            recreate();
        }).setNegativeButton("取消",null).show();
    }
    private void chooseVolume(AudioManager audio) {
        chooseVolume(audio, () -> refreshVolumeRows(audio));
    }

    private void toggleMediaMute(AudioManager audio) {
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, 0);
        refreshVolumeRows(audio);
    }

    private void refreshVolumeRows(AudioManager audio) {
        if(settingsHub!=null || materialDesktop()!=null){refreshSettingsValues();return;}
        boolean allSettings = page.equals("settings_all");
        if (!allSettings && !page.equals("audio_output")) return;
        TextView volume = root.findViewWithTag(allSettings ? "setting:volume" : "row:媒体音量");
        TextView mute = root.findViewWithTag(allSettings ? "setting:mute" : "row:静音");
        if (volume == null || mute == null) return;
        int stream = AudioManager.STREAM_MUSIC;
        setRowSubtitle(volume, "媒体音量", audio.getStreamVolume(stream) + " / " + audio.getStreamMaxVolume(stream));
        String muted = allSettings ? "已开启" : "已开启 · 点击恢复声音";
        setRowSubtitle(mute, "静音", audio.isStreamMute(stream) ? muted : "已关闭");
    }

    private void chooseVolume(AudioManager audio, Runnable onDismiss) {
        android.app.Dialog dialog = new android.app.Dialog(this);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(14), dp(20), dp(12));
        LinearLayout header = new LinearLayout(this);
        TextView value = text("", 18);
        TextView caption = text("媒体音量", 16);
        header.addView(caption, new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(value);
        box.addView(header);
        SeekBar slider = new SeekBar(this);
        slider.setContentDescription("媒体音量");
        int stream = AudioManager.STREAM_MUSIC;
        slider.setMax(audio.getStreamMaxVolume(stream));
        slider.setKeyProgressIncrement(1);
        slider.setProgress(audio.getStreamVolume(stream));
        value.setText(String.valueOf(slider.getProgress()));
        Button mute = new Button(this);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                if (user) audio.setStreamVolume(stream, progress, 0);
                mute.setText(audio.isStreamMute(stream) ? "恢复声音" : "静音");
                value.setText(String.valueOf(audio.getStreamVolume(stream)));
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        box.addView(slider, new LinearLayout.LayoutParams(-1, dp(48)));
        LinearLayout controls = new LinearLayout(this);
        Button play = new Button(this);
        mute.setText(audio.isStreamMute(stream) ? "恢复声音" : "静音");
        mute.setEnabled(!audio.isVolumeFixed());
        slider.setEnabled(!audio.isVolumeFixed());
        mute.setOnClickListener(v -> {
            audio.adjustStreamVolume(stream, AudioManager.ADJUST_TOGGLE_MUTE, 0);
            mute.setText(audio.isStreamMute(stream) ? "恢复声音" : "静音");
            slider.setProgress(audio.getStreamVolume(stream));
            value.setText(String.valueOf(audio.getStreamVolume(stream)));
        });
        play.setText("播放／暂停");
        play.setOnClickListener(v -> toast(LocalMediaButtons.execute(audio, "PLAY")));
        controls.addView(mute, new LinearLayout.LayoutParams(0, -2, 1));
        controls.addView(play, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(controls);
        ScrollView volumeScroll = new ScrollView(this);
        volumeScroll.addView(box);
        dialog.setContentView(volumeScroll);
        android.view.Window window = dialog.getWindow();
        AmbientControlGlass.Skin skin = controlGlass();
        if (skin != null) {
            caption.setTextColor(skin.ink);
            value.setTextColor(skin.ink);
            int radius = posterStyle.tokens.px(AmbientTokens.CARD_RADIUS);
            skin.control(mute, radius);
            skin.control(play, radius);
            android.content.res.ColorStateList tint = android.content.res.ColorStateList.valueOf(skin.ink);
            slider.setProgressTintList(tint);
            slider.setThumbTintList(tint);
        }
        if(materialPalette!=null && Flip5Cards.active(this)){
            box.setPadding(cp(18),cp(12),cp(18),cp(14));
            Button close=new Button(this);close.setText("关闭");close.setOnClickListener(v->dialog.dismiss());
            close.setTag("cover:volume-close");
            LinearLayout.LayoutParams end=new LinearLayout.LayoutParams(-2,-2);end.leftMargin=cp(20);
            header.addView(close,end);
            slider.setTag("cover:volume");
            slider.getLayoutParams().height=cp(106);
        }
        if(minimalPanelsActive()){
            MinimalPanels ui=new MinimalPanels(this);
            box.setPadding(ui.px(6),0,ui.px(6),ui.px(6));
            header.removeView(caption);
            value.setGravity(Gravity.CENTER);value.setMinWidth(ui.px(42));
            header.setGravity(Gravity.CENTER);
            slider.getLayoutParams().height=ui.px(48);
            ((LinearLayout.LayoutParams)play.getLayoutParams()).leftMargin=ui.px(6);
            new MinimalSheet(ui,dialog,"媒体音量",null).custom(volumeScroll);
        }else if(TvSettingsPopup.enabled(this)){
            TvSettingsPopup.volume(this,window,box,caption,value,mute,play,slider);
            TvSettingsPopup.initial(dialog,slider.isEnabled()?slider:play);
            RemoteInput.install(window);
        }else GlassMenu.centerPicker(this, window);
        if(materialPalette!=null){
            MaterialPopups.window(window,materialPalette);
            MaterialPopups.content(volumeScroll,materialPalette);
            ((LinearLayout.LayoutParams)play.getLayoutParams()).leftMargin=MaterialPopups.size(this,8,10);
            if(Flip5Cards.active(this)){
                new CoverAlert(this,materialPalette).styleBody(volumeScroll);
                CoverPanelLayout.type(this,caption,32);
                CoverPanelLayout.fit(this,window,false);
            }
        }
        dialog.setOnDismissListener(ignored -> onDismiss.run());
        dialog.show();
        if (slider.isEnabled()) slider.requestFocus(); else play.requestFocus();
    }
    private void petSettings(LinearLayout rows){
        if(flipPet==null){note(rows,"宠物暂不可用，其他功能可正常使用");return;}
        PetSettingsRepository p=flipPet.settings;
        row(rows,"开启 FlipPet："+(p.enabled()?"开":"关"),"仅首页显示 · 法斗角色与互动",()->petAction("pet-enable"));
        row(rows,"与宠物互动","返回首页 · 抚摸 / 投喂 / 玩耍",()->petAction("pet-interact"));
        String[] frequencies={"安静","自然","活泼"},positions={"智能避让","优先左侧","优先右侧"};
        row(rows,"活动频率："+frequencies[p.frequency()],"",()->petAction("pet-frequency"));
        row(rows,"宠物位置："+positions[p.position()],"空间不足时自动避让或隐藏",()->petAction("pet-position"));
        row(rows,"互动音效："+(p.sound()?"开":"关"),"轻提示音 · 跟随系统音效设置",()->petAction("pet-sound"));
    }
    private void petAction(String id){
        if(flipPet==null)return;
        PetSettingsRepository p=flipPet.settings;
        String[] frequencies={"安静","自然","活泼"},positions={"智能避让","优先左侧","优先右侧"};
        switch(id){
            case "pet-enable": {FeatureRuntime.get(this).setMode(FeatureRuntime.Feature.PET,
                    p.enabled()?FeatureRuntime.Mode.OFF:FeatureRuntime.Mode.ON_DEMAND);refreshSettingsValues();} break;
            case "pet-interact": {
                if(materialDesktop()!=null){
                    if(!navigationPreferences().pages().contains("home")){toast("请先在首页栏目添加总览");return;}
                    materialDesktop().switchTo("home");
                    root.post(()->{if(resumed && materialDesktop()!=null && "home".equals(materialPosition.section))flipPet.interact();});
                    return;
                }
                page="home";history.clear();render();root.post(()->{if(resumed&&page.equals("home"))flipPet.interact();});} break;
            case "pet-frequency": dialog().setTitle("活动频率").setSingleChoiceItems(frequencies,p.frequency(),(d,w)->{d.dismiss();if(w!=p.frequency()){p.frequency(w);refreshSettingsValues();}}).show(); break;
            case "pet-position": dialog().setTitle("宠物位置").setSingleChoiceItems(positions,p.position(),(d,w)->{d.dismiss();if(w!=p.position()){p.position(w);refreshSettingsValues();}}).show(); break;
            case "pet-sound": {p.sound(!p.sound());refreshSettingsValues();} break;
        }
    }
    private String aboutText(String version, String legacyPrefix) {
        if (BuildConfig.COEXIST_TEST) return legacyPrefix + version;
        return getString(R.string.about_product, getString(R.string.launcher_name), version);
    }

    private String versionLabel(){
        try {
            String version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
            if(version!=null&&!version.trim().isEmpty())return version.split("-",2)[0];
        } catch(android.content.pm.PackageManager.NameNotFoundException ignored) {}
        return "版本未知";
    }
    private String basePage(){int i=page.indexOf(':');return i<0?page:page.substring(0,i);}
    private String argument(){int i=page.indexOf(':');return i<0?"":page.substring(i+1);}
    private String title(){switch(basePage()){case "columns":return "首页栏目";case "controls":return "编辑快捷控制";case "flippet":return "桌面宠物";case "connections":return "网络、蓝牙与存储";case "settings":return "设置";case "appearance":return "外观与首页";case "background":return page.equals("background:hub")?"首页壁纸":"首页背景";case "gallery":return "我的背景图片";case "picture":return "背景预览";case "manage":return "常用应用";case "edit":return "整理应用";case "choose":return "选择应用";case "device":return "设备与声音";case "split":return "左右分屏";case "audio_output":return "播放声音输出";case "quick":return "声音与快捷控制";case "display":return "显示与连接";case "remote":return "遥控器检查";case "more":return "更多设置";default:return "关于悦伴";}}
    private void restoreFocus(){final FrameLayout frame=root;root.post(()->{
        if(root!=frame)return;
        if(posterStyle==null && appsExpanded && drawerScroll!=null && drawerAnchor!=null && frame.isInTouchMode()){
            rebuilding=false;return;
        }
        if(page.equals("classic") && classicGames!=null && classicGames.restoreLaunchFocus()){rebuilding=false;return;}
        if(page.equals("games") && gameSection!=null && gameSection.restoreLaunchFocus(frame)){rebuilding=false;return;}
        String previousTag=page.equals(confirmedTab) ? "nav:" + page : focus.getOrDefault(page,"");View chosen=root.findViewWithTag(previousTag);
        View sheet = frame.findViewWithTag("drawer:sheet");
        if (sheet != null) {
            chosen = sheet.findViewWithTag(previousTag);
            if (chosen == null && posterStyle != null && previousTag.startsWith("apps:all:")) {
                if (drawerAnchor != null) chosen = sheet.findViewWithTag(drawerAnchor);
                List<String> visible = drawerCards();
                if (chosen == null && !visible.isEmpty()) chosen = sheet.findViewWithTag("apps:all:" + visible.get(0));
            }
            if (chosen == null) chosen = sheet.findViewWithTag("apps:customize");
        }
        if(posterStyle!=null && page.equals("games") && chosen!=null && (!chosen.isShown()||!chosen.isFocusable()))chosen=null;
        if(chosen==null&&page.equals("games")&&gameSection!=null) {
            if(posterStyle!=null)chosen=gameSection.posterAnchor(root);
            if(chosen==null)chosen=root.findViewWithTag("game:card:"+gameSection.library.selected().id);
        }
        if(chosen==null && page.equals("controls") && !desktopPrefs.controls().isEmpty())chosen=root.findViewWithTag("row:"+desktopPrefs.controls().get(0).label);
        if(chosen==null && page.equals("columns") && !navigationPreferences().pages().isEmpty())chosen=root.findViewWithTag("column:"+navigationPreferences().pages().get(0));
        if(chosen==null && wideEditor && page.equals("gallery"))chosen=root.findViewWithTag("row:使用内置背景");
        if(chosen==null && page.equals("manage:pins"))chosen=root.findViewWithTag("row:添加应用");
        if (chosen == null && page.equals("background:hub")) chosen = root.findViewWithTag("row:固定图片");
        if(chosen==null&&page.equals("settings"))chosen=root.findViewWithTag("settings:quick:interface-style");
        if (chosen == null && page.equals("home")) {
            if (nativeDock()) {
                LinearLayout shortcuts = root.findViewWithTag("home:shortcuts");
                if (shortcuts != null && shortcuts.getChildCount() > 0) {
                    LinearLayout firstRow = (LinearLayout) shortcuts.getChildAt(0);
                    if(tvPoster()){
                        for(int i=0;i<firstRow.getChildCount();i++){
                            View tile=firstRow.getChildAt(i);
                            if(tile.isFocusable()){chosen=tile;break;}
                        }
                    }else chosen = firstRow.getChildAt(0);
                }
            }
        }
        if(chosen==null&&page.equals("library")){java.util.List<String> pinned=available(store.pins());if(!pinned.isEmpty())chosen=root.findViewWithTag("apps:pin:"+pinned.get(0));}
        if(chosen==null)chosen=currentTopTab();
        if(chosen==null){ArrayList<View> items=root.getFocusables(View.FOCUS_FORWARD);if(!items.isEmpty())chosen=items.get(0);}
        rebuilding=false;
        if(chosen!=null){
            restoringSettingsFocus=trackedViewport instanceof SettingsPanel.PanelScrollView
                    && pageOffsets.containsKey(trackedPage);
            try{
                if(projected!=null){
                    CoverTv.keepFocus(chosen);
                    chosen.requestFocus();
                }else chosen.requestFocusFromTouch();
            }finally{
                restoringSettingsFocus=false;
            }
        }
        restoreViewport();
        if(resumed && mirroredDesktop())recoverInputFocus();
    });}
    private final java.util.Map<String,String> navigationReturn=new java.util.HashMap<>();
    // A tab can be highlighted without activating it. Resolve the current page's
    // live content every time, since a catalog refresh can invalidate old views.
    private final java.util.Map<String,String> lastChannelItem = new java.util.HashMap<>();
    private boolean contentItem(View view) {
        String tag=String.valueOf(view.getTag());
        if(tvFocusColumn() && (tag.equals("apps:open") || tag.startsWith("pcstream:stream-")))return true;
        return tag.startsWith("game:card:") || tag.startsWith("classic:poster:card:")
                || tag.startsWith("media:card:") || tag.startsWith("apps:pin:")
                || tag.startsWith("library:all:");
    }
    private boolean enterChannel() {
        if (page.equals("games") && gameSection!=null && gameSection.focusSelectedCard()) return true;
        String last=lastChannelItem.get(page);
        View first=null;
        for (int i=1; i<focusRows.size(); i++) {
            for (View item : focusRows.get(i)) {
                if (!contentItem(item) || !item.isShown() || !item.isEnabled() || !item.isFocusable()) continue;
                if (first==null) first=item;
                // A platform change can select a new classic game without focusing its card.
                if (("classic".equals(page) ? item.isSelected() : item.getTag().equals(last))
                        && item.requestFocusFromTouch()) return true;
            }
        }
        // Empty libraries retain their original configuration action.
        return first!=null && first.requestFocusFromTouch();
    }
    // Only a direct trip from the game toolbar to the selected channel and back
    // should override normal channel entry (which restores the last game).
    private String gameToolbarReturn;
    private boolean navigateBar(int key){
        if(focusRows.size()<2||focusRows.get(0).isEmpty()||!String.valueOf(focusRows.get(0).get(0).getTag()).startsWith("nav:"))return false;
        View current=getCurrentFocus();
        java.util.List<View> tabs = focusRows.get(0);
        int index = tabs.indexOf(current);
        if(tvFocusColumn() && "pcstream".equals(page) && key==KeyEvent.KEYCODE_DPAD_UP && index<0){
            // A device without working discovery can have entire disabled rows.
            for(int row=1;row<focusRows.size();row++){
                for(View item:focusRows.get(row)){
                    if(!item.isShown() || !item.isEnabled() || !item.isFocusable())continue;
                    if(focusRows.get(row).contains(current)){
                        View top=currentTopTab();
                        return top!=null && top.requestFocusFromTouch();
                    }
                    return false;
                }
            }
        }
        if (posterStyle!=null && page.equals("games") && !appsExpanded && current!=null) {
            boolean gameTab=index>=0 && "nav:games".equals(current.getTag());
            String previous=gameToolbarReturn;
            if (!gameTab || key!=KeyEvent.KEYCODE_DPAD_UP) gameToolbarReturn=null;
            if (key==KeyEvent.KEYCODE_DPAD_UP && focusRows.get(1).contains(current)
                    && current.getParent() instanceof View && "game:toolbar".equals(((View)current.getParent()).getTag())) {
                gameToolbarReturn=String.valueOf(current.getTag());
            } else if (gameTab && key==KeyEvent.KEYCODE_DPAD_DOWN && previous!=null) {
                View target=root.findViewWithTag(previous);
                if (target!=null && focusRows.get(1).contains(target) && target.isShown()
                        && target.isEnabled() && target.requestFocus()) return true;
            }
        }
        if (posterStyle!=null && (posterStyle.channelVisible() || tvFocusColumn()) && !appsExpanded) {
            if (current!=null && contentItem(current))
                lastChannelItem.put(page,String.valueOf(current.getTag()));
            if (index>=0 && key==KeyEvent.KEYCODE_DPAD_DOWN && enterChannel()) return true;
        }
        if (index >= 0 && (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            int next = index + (key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1);
            if (next >= 0 && next < tabs.size()) tabs.get(next).requestFocusFromTouch();
            return true;
        }
        if(key==KeyEvent.KEYCODE_DPAD_UP&&focusRows.get(1).contains(current)){navigationReturn.put(page,String.valueOf(current.getTag()));View selected=currentTopTab();if(selected!=null){selected.requestFocus();return true;}}
        if(key==KeyEvent.KEYCODE_DPAD_DOWN&&focusRows.get(0).contains(current)){if(page.equals("games") && ConsoleGameCenter.landscape(this) && gameSection!=null && gameSection.focusSelectedCard())return true;View target=root.findViewWithTag(navigationReturn.getOrDefault(page,""));if(target==null||!target.isShown()||!target.isFocusable())target=focusRows.get(1).isEmpty()?null:focusRows.get(1).get(0);if(target!=null){target.requestFocus();return true;}}
        return false;
    }
    private String navigationSelection(){
        if (mediaPage()) return PosterMediaSection.PAGE;
        java.util.List<String> pages=navigationPreferences().pages();
        if(pages.contains(page))return page;
        return pages.get(0);
    }
    private boolean applePage() {
        return AppleTvStyle.enabled(this) && (page.equals("home") || page.equals("games"));
    }

    private void interfaceStyleSetting(LinearLayout rows) {
        setting(rows,"interface-style","界面风格",AppleTvStyle.label(this),this::chooseStyle);
    }

    private void openDesktopSetting(String id) {
        switch (id) {
            case "launcher": chooseDefaultHome(); break;
            case "interface-style": chooseStyle(); break;
            case "home-orientation": chooseHomeOrientation(); break;
            case "mirror-picture": openMirrorPicture(); break;
            case "wallpaper-panel": showWallpaperPanel(); break;
            case "audio-picker": showAudioPicker(); break;
            case "media-volume": chooseVolume(getSystemService(AudioManager.class)); break;
        }
    }

    private void chooseDefaultHome() {
        android.content.pm.ResolveInfo home = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
        boolean known = home != null && home.activityInfo != null && !"android".equals(home.activityInfo.packageName);
        AlertDialog.Builder popup = dialog().setTitle("默认桌面")
                .setMessage(known ? "当前默认桌面：" + home.loadLabel(getPackageManager()) : "请选择按首页键时打开的桌面。")
                .setNegativeButton("关闭", null);
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.app.role.RoleManager roles = getSystemService(android.app.role.RoleManager.class);
            if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)
                    && !roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                popup.setPositiveButton("设为悦伴", (d, w) -> {
                    try { startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), 0); }
                    catch (android.content.ActivityNotFoundException unavailable) { system(Settings.ACTION_HOME_SETTINGS); }
                });
            }
        }
        popup.setNeutralButton("选择其他桌面", (d, w) -> system(Settings.ACTION_HOME_SETTINGS)).show();
    }

    private void chooseStyle() {
        dialog().setTitle("界面风格").setSingleChoiceItems(AppleTvStyle.names(),
                AppleTvStyle.position(AppleTvStyle.selected(this)), (dialog,row)->{
                    dialog.dismiss();
                    int style=AppleTvStyle.styleAt(row);
                    if(AppleTvStyle.selected(this)==style)return;
                    AppleTvStyle.choose(this,style);
                    render();
                }).setNegativeButton("取消", null).show();
    }

    private boolean hdmiBrowseLayout() {
        return renderedMonitor && layout().width > layout().height
                && (page.equals("home") || page.equals("games") || page.equals("classic")
                        || page.equals("pcstream") || page.equals("library") || mediaPage());
    }

    private boolean cartridgeNavigation(){
        return page.equals("classic") && layout().width>layout().height && layout().mode!=ResponsiveLayout.Mode.COMPACT;
    }

    private boolean hasChannelBar() {
        return posterStyle != null && (immersiveBackdrop != null || posterStyle.channelVisible());
    }

    private void topNavigation(){
        boolean cartridge=cartridgeNavigation() && posterStyle==null;
        boolean portrait = !(body instanceof MinimalCover) && AppleTvStyle.portrait(this);
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setTag("topNavigationBar");
        if (hdmiBrowseLayout() || applePage() || nativeDock()) bar.setPadding(dp(4),0,dp(4),0);
        LinearLayout header=body;
        if(cartridge){
            header=new LinearLayout(this);
            header.setOrientation(LinearLayout.VERTICAL);
            header.setPadding(0,0,0,0);
            header.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xffe1ceb5,0xfff0e2d1,0xffe7d7c4}));
            body.setPadding(0,0,0,0);
            body.addView(header,new LinearLayout.LayoutParams(-1,-2));
        }
        java.util.List<View> nav=new ArrayList<>();
        if (!portrait && (page.equals("home") || (!(body instanceof MinimalCover) && layout().contentWidth >= 500))) {
            TextView brand = text("悦伴", 22);
            brand.setTypeface(getResources().getFont(R.font.yueban_wordmark));
            brand.setTextColor(styledPosterPage()?posterStyle.browseInk():cartridge?0xff71303a:0xFFF2F5FA);
            brand.setLetterSpacing(-0.025f);
            brand.setSingleLine(true);
            brand.setIncludeFontPadding(false);
            // Anchor the wordmark to the body inset regardless of the page's bar padding.
            int brandLeft = hdmiBrowseLayout() && !tvPoster() ? 0 : dp(12) - bar.getPaddingLeft();
            brand.setPadding(brandLeft, 0, dp(16) - brandLeft, 0);
            if (hasChannelBar()) {
                AmbientStyle style = posterStyle;
                style.bindChannel(active -> brand.setTextColor(active ? style.headerInk() : style.browseInk()));
            }
            bar.addView(brand);
        }
        NavigationPreferences prefs=navigationPreferences();
        List<String> pages=prefs.pages();
        if(tvPoster() && pages.size()==1 && "home".equals(pages.get(0))){
            bar.addView(new Space(this),new LinearLayout.LayoutParams(0,0,1));
        }else{
            HorizontalScrollView scroll=new HorizontalScrollView(this);
            scroll.setHorizontalScrollBarEnabled(false);
            LinearLayout tabs=new LinearLayout(this);tabs.setGravity(Gravity.CENTER_VERTICAL);
            for(String id:pages){
                View tab=navigationItem(id,prefs.displayName(id),false);
                tabs.addView(tab,new LinearLayout.LayoutParams(dp((id.equals("catalog")||id.equals("classic"))?(portrait?96:120):(portrait?56:72)),dp(48)));nav.add(tab);
            }
            scroll.addView(tabs,new FrameLayout.LayoutParams(-2,-1));
            bar.addView(scroll,new LinearLayout.LayoutParams(0,dp(54),1));
        }
        if(tvPoster() && enabledInfo(TrafficIndicator.KEY)){
            int color=cartridge?0xff514137:styledPosterPage()?posterStyle.browseInk():0xFFF2F5FA;
            TrafficIndicator indicator=trafficIndicator(color);
            if(hasChannelBar()){
                AmbientStyle style=posterStyle;
                style.bindChannel(active->indicator.tint(active?style.headerInk():color));
            }
            bar.addView(indicator,new LinearLayout.LayoutParams(dp(portrait || layout().contentWidth<560?TrafficIndicator.COMPACT_WIDTH:TrafficIndicator.WIDTH),dp(44)));
        }

        if (!portrait && !page.equals("home")) {
            TextClock clock=dockClock();
            if (hasChannelBar()) {
                AmbientStyle style = posterStyle;
                int previous = clock.getCurrentTextColor();
                android.graphics.drawable.Drawable original = clock.getBackground();
                GradientDrawable surface = shape(AmbientTokens.translucent(style.palette.surface, AmbientTokens.GALLERY_CLOCK));
                style.bindChannel(active -> {
                    clock.setTextColor(active ? style.palette.textPrimary : previous);
                    clock.setBackground(active ? surface : original);
                });
            }
            if(cartridge){clock.setTextColor(0xff514137);clock.setBackgroundColor(Color.TRANSPARENT);}
            if(body instanceof MinimalCover){
                clock.setFormat12Hour("HH:mm");clock.setBackground(null);clock.setTextColor(Color.WHITE);
                bar.addView(clock,0);
            }else bar.addView(clock);
        }
        View settings=navigationItem("settings","设置",true);bar.addView(settings,new LinearLayout.LayoutParams(dp(52),dp(48)));nav.add(settings);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(60));lp.bottomMargin=dp(6);if(cartridge){
            FrameLayout viewport=new FrameLayout(this){
                @Override protected void onMeasure(int ws,int hs){
                    int w=MeasureSpec.getSize(ws);
                    float scale=w/(960f*getResources().getDisplayMetrics().density);
                    int top=Math.round(w*0.017f), side=Math.round(w*.022f);
                    bar.setPivotX(0);bar.setPivotY(0);bar.setScaleX(scale);bar.setScaleY(scale);
                    bar.measure(MeasureSpec.makeMeasureSpec(Math.round((w-2*side)/scale),MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(dp(60),MeasureSpec.EXACTLY));
                    setMeasuredDimension(w,Math.round(w*0.084375f));
                    bar.setTranslationX(side);bar.setTranslationY(top);
                }
            };
            viewport.addView(bar);header.addView(viewport,new LinearLayout.LayoutParams(-1,-2));
        }else header.addView(bar,lp);
        focusRows.add(nav);
    }
    private void chooseNavigation(){
        if(tvPoster() && page.equals("columns"))return;
        NavigationPreferences prefs=navigationPreferences();
        java.util.List<String> ids=prefs.pages();java.util.List<String> labels=new ArrayList<>();
        for(int i=0;i<ids.size();i++)labels.add((i+1)+". "+prefs.displayName(ids.get(i))+(ids.get(i).equals(prefs.startup())?" · 启动页":""));
        labels.add("＋ 添加页面");labels.add("恢复为仅应用首页");
        dialog().setTitle("首页与导航 · 按顺序显示").setItems(labels.toArray(new String[0]),(d,index)->{
            if(index<ids.size())editNavigation(ids.get(index));
            else if(index==ids.size())addNavigation();
            else dialog().setTitle("恢复为仅应用首页？").setMessage(PosterMediaSection.ENABLED ? "只调整导航，保留影视源、游戏和观看记录。" : "只调整导航，保留游戏和应用数据。").setPositiveButton("恢复",(v,n)->{prefs.reset();history.clear();reopenNavigationAfterEdit();}).setNegativeButton("取消",(v,n)->chooseNavigation()).show();
        }).setNegativeButton("完成",null).show();
    }
    private void addNavigation(){
        NavigationPreferences prefs=navigationPreferences();java.util.List<String> available=new ArrayList<>();
        for(String id:prefs.options())if(!prefs.pages().contains(id))available.add(id);
        if(available.isEmpty()){toast("所有页面均已添加");chooseNavigation();return;}
        String[] labels=new String[available.size()];for(int i=0;i<labels.length;i++)labels[i]=prefs.displayName(available.get(i));
        dialog().setTitle(materialPalette!=null?"添加到栏目导航":"添加到顶部导航").setItems(labels,(d,i)->{prefs.add(available.get(i));reopenNavigationAfterEdit();}).setNegativeButton("返回",(d,i)->chooseNavigation()).show();
    }
    private void editNavigation(String id){
        NavigationPreferences prefs=navigationPreferences();java.util.List<String> actions=new ArrayList<>();
        if(!id.equals(prefs.startup()))actions.add("设为启动页");int index=prefs.pages().indexOf(id);
        if(index>0)actions.add("向前移动");if(index<prefs.pages().size()-1)actions.add("向后移动");if(prefs.pages().size()>1)actions.add("从导航移除");
        actions.add("修改名称");
        dialog().setTitle(prefs.displayName(id)).setItems(actions.toArray(new String[0]),(d,i)->{
            String action=actions.get(i);
            if(action.equals("修改名称")){renameNavigation(id,prefs);return;}
            if(action.equals("设为启动页"))prefs.startup(id);else if(action.equals("向前移动"))prefs.move(id,-1);else if(action.equals("向后移动"))prefs.move(id,1);else prefs.remove(id);
            if(!page.equals("columns"))history.clear();reopenNavigationAfterEdit();
        }).setNegativeButton("返回",(d,i)->chooseNavigation()).show();
    }
    private void renameNavigation(String id, NavigationPreferences prefs) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(prefs.displayName(id));
        input.setSelectAllOnFocus(true);
        dialog().setTitle("修改名称").setMessage("留空可恢复默认名称「"+NavigationPreferences.label(id)+"」")
                .setView(input).setPositiveButton("保存", (d, i) -> {
                    prefs.rename(id, input.getText().toString());
                    reopenNavigationAfterEdit();
                }).setNegativeButton("取消", (d, i) -> editNavigation(id)).show();
    }

    private void reopenNavigationAfterEdit() {
        if(tvPoster() && page.equals("columns")){render();return;}
        // The poster hub displays the live page count even while the list is open.
        if (settingsHub != null || (!page.equals("settings") && !page.equals("settings_all"))) refreshSettingsValues();
        chooseNavigation();
    }
    private boolean quickPanelHome() {
        return (page.equals("home") || (page.equals("library") && page.equals(navigationPreferences().startup())))
                && (body instanceof MinimalCover || root.getWidth() > root.getHeight() || DeviceCapabilities.settingsMirror(this) != null);
    }

    // The menu key opens the overlay without replacing the active column.
    // Keep the top-right settings button and the drawer on their existing routes.
    boolean tvFocusColumn(){
        return tvPoster() && !appsExpanded
                && ("games".equals(page) || "library".equals(page) || "pcstream".equals(page));
    }
    private boolean quickMenuAvailable(){
        return quickPanelHome() || (tvFocusColumn() && layout().width>layout().height);
    }
    private void reopenQuick(String target){
        String origin=page;
        root.post(()->{
            if(resumed && !isFinishing() && !isDestroyed() && page.equals(origin)
                    && (posterStyle!=null || materialDesktop()!=null) && quickMenuAvailable())showQuickPanel(target);
        });
    }
    private void showQuickAbout() {
        SettingsUi.quickDialog(this,false,posterStyle)
                .setTitle("关于悦伴").setMessage(aboutText(versionLabel(), "悦伴手机版 · "))
                .setNeutralButton("支持悦伴", (d,w) -> openSupport())
                .setNegativeButton("检查更新", (d,w) -> openUpdates(true))
                .setPositiveButton("关闭",null).show();
    }

    private void showQuickPanel() { showQuickPanel(null); }
    private Dialog materialQuick;
    private void showQuickPanel(String target) {
        if(localMinimalShown()){
            if(trafficQuick!=null && trafficQuick.isShowing())return;
            View origin=getCurrentFocus();
            Dialog dialog=new Dialog(this);
            trafficQuick=dialog;
            dialog.setOnDismissListener(d->{
                if(trafficQuick==dialog){trafficQuick=null;updateTraffic();}
                if(origin!=null&&origin.isAttachedToWindow()&&origin.isShown()&&!origin.isInTouchMode())origin.requestFocus();
            });
            new MinimalPanels(this).quick(dialog,desktopPrefs.controls(),target,this::openQuickAction,()->{
                settingsState.putInt("minimal.quick.depth",history.size()+1);
                settingsState.putString("minimal.quick.origin",page);
                go("controls");
            });
            updateTraffic();
            return;
        }
        if(tvPoster()){showTvQuickPanel(target);return;}

        CoverTv tv=projected;
        if(tv!=null && (!tv.isShowing() || !tv.getDisplay().isValid() || tv.quickRoot()!=null))return;
        MaterialStyle material=materialPalette;
        if(material!=null && materialQuick!=null)return;
        View origin=material!=null || tv!=null?getCurrentFocus():null;
        String section=material==null?null:materialPosition.section;
        MaterialHome owner=materialDesktop();
        AmbientControlGlass.Skin skin = controlGlass();
        Dialog dialog=tv==null?new Dialog(this):tv.createQuick();
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        CoverQuickPanel folded=tv==null && material!=null && owner!=null && owner.cover!=null && Flip5Cards.active(this)
                ?new CoverQuickPanel(this,owner.cover,material,dialog):null;
        ScrollView panel = folded==null?new ScrollView(this):folded.viewport;
        panel.setFocusable(false);
        panel.setDefaultFocusHighlightEnabled(false);
        LinearLayout content = folded==null?new LinearLayout(this):folded;
        content.setOrientation(LinearLayout.VERTICAL);
        if(material!=null)materialQuick=dialog;
        if(folded!=null){
            content.setTag("material:quick-panel");
        }else if(material!=null){
            int inset=MaterialPopups.size(this,16,20);
            int vertical=MaterialPopups.size(this,16,14);
            content.setPadding(inset,vertical,inset,vertical);
            content.setTag("material:quick-panel");
            content.setBackgroundColor(material.panel);
        }else{
            int padding = posterStyle == null ? dp(6) : posterStyle.tokens.px(AmbientTokens.QUICK_PADDING);
            content.setPadding(padding, posterStyle == null ? dp(4) : padding, padding, posterStyle == null ? dp(5) : padding);
        }
        panel.addView(content);
        if (posterStyle == null) quickHeading(content, "快捷控制");
        else {
            LinearLayout heading = new LinearLayout(this);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = posterStyle.components.text("快捷控制",AmbientTokens.QUICK_TITLE,AmbientTokens.TITLE_WEIGHT,skin.ink);
            heading.addView(label,new LinearLayout.LayoutParams(0,-2,1));
            TextView back = button("‹ 返回", () -> dialog.onBackPressed());
            skin.control(back, posterStyle.tokens.px(AmbientTokens.CARD_RADIUS));
            back.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,posterStyle.tokens.font(AmbientTokens.QUICK_ACTION));
            heading.addView(back);
            content.addView(heading);
            quickHeading(content, "外观与设备");
        }
        AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        LinearLayout row = quickRow(content);
        View first = quickTile(row, "首页外观", false, android.R.drawable.ic_menu_edit, dialog, () -> {
            if(materialDesktop()!=null)materialDesktop().openSettings(1);else go("appearance");
        });
        View pairTile=quickTile(row, "手机扫码遥控", false, android.R.drawable.ic_menu_share, dialog,
                ()->openPhonePairing(posterStyle!=null || material!=null));
        row = quickRow(content);
        quickTile(row, "悦伴界面方向", false, android.R.drawable.ic_menu_always_landscape_portrait, dialog, this::chooseHomeOrientation);
        quickTile(row, "镜像画面", false, android.R.drawable.ic_menu_slideshow, dialog, this::openMirrorPicture);
        row = quickRow(content);
        quickTile(row, "声音输出", false, android.R.drawable.ic_lock_silent_mode_off, dialog, this::showAudioPicker);
        TextView volumeTile = quickTile(row, "媒体音量   " + audio.getStreamVolume(AudioManager.STREAM_MUSIC), false,
                android.R.drawable.ic_lock_silent_mode_off, dialog, () -> chooseVolume(audio));
        volumeTile.setOnClickListener(v -> chooseVolume(audio, () -> {
            volumeTile.setText("媒体音量   " + audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            if (!volumeTile.isInTouchMode()) volumeTile.requestFocus();
        }));
        if (posterStyle != null || material!=null) quickHeading(content, "连接与壁纸");
        row = quickRow(content);
        quickShortcut(row, "网络", android.R.drawable.ic_menu_share, dialog, () -> system(Settings.ACTION_WIFI_SETTINGS));
        quickShortcut(row, "蓝牙", android.R.drawable.stat_sys_data_bluetooth, dialog, () -> system(Settings.ACTION_BLUETOOTH_SETTINGS));
        if (DeviceCapabilities.hasStorageSettings(this)) {
            quickShortcut(row, "存储设置", android.R.drawable.ic_menu_manage, dialog,
                    () -> system(Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
        }
        quickShortcut(row, "壁纸与屏保", android.R.drawable.ic_menu_gallery, dialog, this::showWallpaperPanel);
        if(folded==null){
            View divider = new View(this);
            divider.setBackgroundColor(material!=null?material.divider:skin == null ? 0x28FFFFFF : skin.edge);
            LinearLayout.LayoutParams rule = new LinearLayout.LayoutParams(-1, dp(1));
            rule.setMargins(dp(4), dp(3), dp(4), dp(3));
            content.addView(divider, rule);
        }
        if (posterStyle != null || material!=null) quickHeading(content, "设置与支持");
        row = quickRow(content);
        View settingsTile=quickTile(row, "悦伴设置", false, android.R.drawable.ic_menu_preferences, dialog, () -> {
            if(materialDesktop()!=null){materialDesktop().openSettings(0);return;}
            if(posterStyle!=null){
                settingsState.putString("quick.origin",page);
                settingsState.putInt("quick.depth",history.size()+1);
                settingsState.putBoolean("hub.content",false);
            }
            go("settings");
        });
        quickTile(row, "系统设置", false, android.R.drawable.ic_menu_preferences, dialog, () -> system(Settings.ACTION_SETTINGS));
        row = quickRow(content);
        TextView support = quickTile(row, "支持悦伴", false, android.R.drawable.btn_star_big_off, dialog, this::openSupport);
        support.setOnClickListener(v -> {
            support.setFocusableInTouchMode(true);
            support.requestFocus();
            dialog.hide();
            restoreSupportPanel = () -> {
                if(tv!=null && !tv.ownsQuick(dialog))return;
                dialog.show();
                support.requestFocusFromTouch();
            };
            startActivityForResult(AmbientControlGlass.child(this,new Intent().setClassName(this, "local.yueban.independent.SupportActivity")), QUICK_SUPPORT);
        });
        quickTile(row, "关于悦伴", false, android.R.drawable.ic_menu_info_details, dialog, this::showQuickAbout);
        dialog.setContentView(folded==null?panel:folded.sheet);
        android.view.Window window = dialog.getWindow();
        RemoteInput.install(window);
        if(material!=null){
            MaterialPopups.window(window,material);
        }else if (skin == null) GlassMenu.styleWindow(this, window, true, true);
        else GlassMenu.styleControlWindow(this, window, skin);
        View host=(tv==null?getWindow():tv.getWindow()).getDecorView();
        window.getDecorView().setSystemUiVisibility(host.getSystemUiVisibility());
        window.setWindowAnimations(motionTime() == 0 || posterStyle != null || (material!=null && MaterialTv.read(this).effect==0) ? 0 : R.style.QuickPanelMotion);
        window.setGravity(Gravity.RIGHT | Gravity.TOP);
        if(folded!=null)CoverPanelLayout.bind(this,window,true);
        Runnable fit = () -> {
            if(folded!=null){
                CoverPanelLayout.fit(this,window,true);
                return;
            }
            ResponsiveLayout layout = ResponsiveLayout.from(this);
            int desiredWidth = material!=null ? MaterialPopups.size(this,408,516) : posterStyle == null ? dp(300) : Math.max(dp(300), posterStyle.tokens.px(AmbientTokens.QUICK_WIDTH));
            int width = Math.max(1, Math.min(layout.availableWidthPx - dp(16), desiredWidth));
            int height = Math.max(1, layout.availableHeightPx - dp(16));
            int top = Math.max(dp(8), Math.min(window.getAttributes().y, height - dp(144)));
            View anchor = root.findViewWithTag("nav:settings");
            if (anchor != null && anchor.isShown() && anchor.getHeight() > 0) {
                int[] position = new int[2];
                anchor.getLocationInWindow(position);
                int below = position[1] + anchor.getHeight() + dp(4);
                top = height - below >= dp(144) ? below : dp(8);
            }
            content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            android.view.WindowManager.LayoutParams params = window.getAttributes();
            params.width = width;
            params.height = Math.max(1, Math.min(height - top, content.getMeasuredHeight()));
            params.x = dp(8);
            params.y = top;
            window.setAttributes(params);
        };
        View.OnLayoutChangeListener resize = (v,l,t,r,b,ol,ot,or,ob) -> {
            if(r>l && b>t && dialog.isShowing()) {
                fit.run();
                v.removeCallbacks(fit);
                v.postOnAnimation(fit);
            }
        };
        host.addOnLayoutChangeListener(resize);
        fit.run();
        dialog.setCanceledOnTouchOutside(true);
        AmbientMotion quickMotion = posterMotion;
        if (quickMotion != null && !quickMotion.instant()) {
            int shift = posterStyle.tokens.px(AmbientTokens.SIDE_SHIFT);
            dialog.setOnKeyListener((d,key,event) -> {
                if (key != KeyEvent.KEYCODE_BACK) return false;
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                    quickMotion.shift(content,true,content.getTranslationX(),shift,AmbientTokens.Motion.LAYER_OUT.ms,dialog::dismiss);
                }
                return true;
            });
        }
        FrameLayout quickHome=root;
        dialog.setOnDismissListener(d -> {
            host.removeOnLayoutChangeListener(resize);
            host.removeCallbacks(fit);
            if(materialQuick==dialog)materialQuick=null;
            if(tv!=null){
                tv.quickClosed(dialog);
                if(projected!=tv || !resumed || tv.quickRoot()!=null)return;
                if(material==null){
                    if(origin!=null && origin.isShown() && origin.getRootView()==host
                            && getCurrentFocus()==null)origin.requestFocus();
                    return;
                }
            }
            if(material!=null){
                if(owner!=null && owner==materialDesktop() && section.equals(materialPosition.section)
                        && (owner.findFocus()==null || owner.findFocus()==origin)
                        && origin!=null && origin.isShown() && origin.isAttachedToWindow())origin.requestFocus();
                return;
            }
            View anchor = root.findViewWithTag("nav:settings");
            if(anchor==null || !anchor.isAttachedToWindow())return;
            if(!anchor.isInTouchMode())anchor.requestFocus();
            // A cover tap puts the mirrored poster in touch mode even though
            // the TV received Back. Restore the same anchor as a physical key.
            else if(posterStyle!=null && CoverSession.active() && root==quickHome
                    && resumed && !isFinishing() && !isDestroyed() && projected==null
                    && ScreenRoute.target(this)==Display.DEFAULT_DISPLAY
                    && "home".equals(page) && !appsExpanded && anchor.isShown())
                anchor.requestFocusFromTouch();
        });
        if(target==null && (folded==null || !host.isInTouchMode())){
            first.setFocusedByDefault(true);
            first.setFocusableInTouchMode(true);
            first.requestFocus();
        }
        try{dialog.show();}
        catch(WindowManager.InvalidDisplayException | WindowManager.BadTokenException unavailable){
            if(tv==null)throw unavailable;
            host.removeOnLayoutChangeListener(resize);
            host.removeCallbacks(fit);
            if(materialQuick==dialog)materialQuick=null;
            tv.dismissQuick();
            return;
        }
        if (posterMotion != null) posterMotion.shift(content,true,posterStyle.tokens.px(AmbientTokens.SIDE_SHIFT),0,
                AmbientTokens.Motion.LAYER_IN.ms,null);
        if (target!=null){
            View restore="pair".equals(target)?pairTile:settingsTile;
            restore.setFocusableInTouchMode(true);
            restore.requestFocus();
            panel.post(()->{
                if (dialog.isShowing() && panel.findFocus()==null)restore.requestFocus();
                if(dialog.isShowing() && restore.hasFocus())
                    restore.requestRectangleOnScreen(new android.graphics.Rect(0,0,restore.getWidth(),restore.getHeight()),true);
            });
        } else if (!panel.isInTouchMode()) first.requestFocus();

    }

    private void quickHeading(LinearLayout content, String label) {
        if(content instanceof CoverQuickPanel)return;
        TextView heading=text(label,14);
        if (posterStyle != null) heading.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,posterStyle.tokens.font(AmbientTokens.CAPTION));
        heading.setTextColor(controlGlass==null?0xFFBACADC:controlGlass.muted);
        heading.setPadding(dp(6),dp(4),0,dp(4));
        if(materialPalette!=null){
            boolean title="快捷控制".equals(label);
            heading.setTextColor(title?materialPalette.text:materialPalette.secondary);
            MaterialPopups.type(heading,title?23:15,title?30:19);
            if(title)heading.setTypeface(Typeface.DEFAULT_BOLD);
            int gap=MaterialPopups.size(this,8,10);
            int vertical=MaterialPopups.size(this,8,5);
            heading.setPadding(gap,title?0:vertical,0,vertical);
        }
        content.addView(heading);
    }

    String projectHomepageUrl() { return getString(R.string.project_homepage_url); }

    private void openProjectHomepage() {
        Uri address = Uri.parse(projectHomepageUrl());
        if (!"https".equals(address.getScheme()) || android.text.TextUtils.isEmpty(address.getHost()) || address.getUserInfo() != null) {
            toast("项目主页地址待确认");
            return;
        }
        Intent link = new Intent(Intent.ACTION_VIEW, address).addCategory(Intent.CATEGORY_BROWSABLE);
        Intent browser = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER);
        android.content.ComponentName preferred = browser.resolveActivity(getPackageManager());
        if (preferred != null && !"android".equals(preferred.getPackageName())) link.setPackage(preferred.getPackageName());
        try { startActivity(link); }
        catch (android.content.ActivityNotFoundException unavailable) { toast("未找到系统浏览器"); }
        catch (SecurityException denied) { toast("系统未允许打开浏览器"); }
    }

    private LinearLayout quickRow(LinearLayout parent) {
        if(parent instanceof CoverQuickPanel)return parent;
        LinearLayout row = new LinearLayout(this);
        parent.addView(row);
        return row;
    }

    private android.graphics.drawable.Drawable quickIcon(int iconId,TextView tile){
        MaterialStyle palette=activeMaterialPalette();
        if(palette==null){
            android.graphics.drawable.Drawable icon=getDrawable(iconId).mutate();
            icon.setTintList(tile.getTextColors());
            return icon;
        }
        String symbol;
        switch(iconId){
            case android.R.drawable.ic_menu_edit:symbol="appearance";break;
            case android.R.drawable.ic_menu_share:symbol="network";break;
            case android.R.drawable.ic_menu_camera:symbol="qr";break;
            case android.R.drawable.ic_menu_always_landscape_portrait:symbol="orientation";break;
            case android.R.drawable.ic_menu_slideshow:symbol="display";break;
            case android.R.drawable.ic_lock_silent_mode_off:symbol="audio";break;
            case android.R.drawable.stat_sys_data_bluetooth:symbol="bluetooth";break;
            case android.R.drawable.ic_menu_manage:symbol="storage";break;
            case android.R.drawable.ic_menu_gallery:symbol="wallpaper";break;
            case android.R.drawable.btn_star_big_off:symbol="support";break;
            case android.R.drawable.ic_menu_info_details:symbol="info";break;
            default:symbol="system";
        }
        return new MaterialSymbol(symbol,palette.icon,palette.card,palette.panel,false);
    }

    private void quickShortcut(LinearLayout parent, String label, int iconId,
                               android.app.Dialog dialog, Runnable action) {
        if(parent instanceof CoverQuickPanel){
            quickTile(parent,label,false,iconId,dialog,action);
            return;
        }
        TextView tile = quickTile(parent, label, false, 0, dialog, action);
        tile.setGravity(Gravity.CENTER);
        if(materialPalette!=null)MaterialPopups.type(tile,14,17);
        else if (posterStyle == null) tile.setTextSize(12);
        tile.setPadding(0, dp(2), 0, dp(2));
        tile.setIncludeFontPadding(true);
        android.graphics.drawable.Drawable icon=quickIcon(iconId,tile);
        int size=materialPalette==null?dp(16):MaterialPopups.size(this,21,26);
        icon.setBounds(0,0,size,size);
        tile.setCompoundDrawables(null, icon, null, null);
        tile.setCompoundDrawablePadding(dp(2));
    }

    private TextView quickTile(LinearLayout parent, String label, boolean wide, int iconId,
                           android.app.Dialog dialog, Runnable action) {
        if(parent instanceof CoverQuickPanel){
            TextView tile=((CoverQuickPanel)parent).addTile(label);
            int glyph="手机扫码遥控".equals(label)?android.R.drawable.ic_menu_camera:iconId;
            android.graphics.drawable.Drawable icon="悦伴设置".equals(label)
                    ?new MaterialSymbol("settings",materialPalette.icon,materialPalette.card,materialPalette.panel,false)
                    :quickIcon(glyph,tile);
            int size=((CoverQuickPanel)parent).iconSide;
            icon.setBounds(0,0,size,size);
            tile.setCompoundDrawablesRelative(icon,null,null,null);
            tile.setOnClickListener(v->{dialog.dismiss();action.run();});
            return tile;
        }
        TextView tile = text(label, wide ? 14 : 13);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(6), dp(3), dp(6), dp(3));
        tile.setFocusable(true);
        // The cover touch pad can leave the TV in touch mode between keys.
        if(dialog instanceof Presentation)CoverTv.keepFocus(tile);
        if(materialPalette!=null){
            MaterialPopups.item(tile,materialPalette);
            MaterialPopups.type(tile,16,20);
            int inset=MaterialPopups.size(this,10,12);
            tile.setPadding(inset,inset/2,inset,inset/2);
            tile.setTag("material:quick:"+label.split("   ")[0]);
        }else if (posterStyle != null) {
            controlGlass.control(tile, posterStyle.tokens.px(AmbientTokens.CARD_RADIUS));
            tile.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,posterStyle.tokens.font(AmbientTokens.QUICK_ACTION));
        } else GlassMenu.styleItem(tile, wide ? 0x553E5065 : 0x124A5668, GlassMenu.FOCUS);
        if (iconId != 0) {
            android.graphics.drawable.Drawable icon=quickIcon(materialPalette!=null && "手机扫码遥控".equals(label)?android.R.drawable.ic_menu_camera:iconId,tile);
            int size=materialPalette==null?dp(15):MaterialPopups.size(this,20,25);
            icon.setBounds(0,0,size,size);
            tile.setCompoundDrawablesRelative(icon, null, null, null);
            tile.setCompoundDrawablePadding(dp(5));
        }
        tile.setOnClickListener(v -> { dialog.dismiss(); action.run(); });
        tile.setMinHeight(posterStyle==null?dp(MonitorLayout.enabled(this) ? 36 : 48):posterStyle.tokens.px(AmbientTokens.QUICK_ROW));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(wide ? -1 : 0, -2, wide ? 0 : 1);
        if(materialPalette!=null){
            int gap=MaterialPopups.size(this,4,5);
            int vertical=MaterialPopups.size(this,4,3);
            lp.setMargins(gap,vertical,gap,vertical);
            tile.setMinHeight(MaterialPopups.size(this,50,62));
        }else lp.setMargins(dp(2), dp(1), dp(2), dp(1));
        parent.addView(tile, lp);
        return tile;
    }

    private View navigationItem(String dest,String label,boolean icon){
        boolean cartridge=cartridgeNavigation() && posterStyle==null;
        AmbientStyle style=posterStyle;
        boolean colored=style!=null && !page.equals("home");
        int accent=colored?style.browseInk():cartridge?0xff862f3d:Color.WHITE;
        int idle=colored?style.browseMuted():cartridge?0xff514137:0xffB8C3D5;
        LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);item.setGravity(Gravity.CENTER);focusStyle(item,"nav:"+dest);boolean selected=dest.equals(navigationSelection());item.setSelected(selected);
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        GradientDrawable highlight = shape(colored?style.palette.surfaceRaised:cartridge?0x16862f3d:0x30344152);
        highlight.setStroke(dp(2), colored?style.palette.focusRing:cartridge?0xff984858:GlassMenu.OUTLINE);
        GradientDrawable pressed = shape(cartridge?0x33862f3d:0xDC53647B);
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{android.R.attr.state_window_focused, android.R.attr.state_focused}, highlight);
        states.addState(new int[]{android.R.attr.state_selected}, shape(colored?style.palette.surfaceRaised:cartridge?Color.TRANSPARENT:0x44344152));
        states.addState(new int[]{}, shape(Color.TRANSPARENT));
        if(cartridge){
            int side=dp(icon?2:dest.equals("classic")?17:8);
            item.setBackground(new android.graphics.drawable.InsetDrawable(states,side,dp(4),side,dp(4)));
        }else if(body instanceof MinimalCover){
            item.setBackground(MinimalCover.tabSkin(this));
        }else item.setBackground(states);
        final TextView textLabel;final ImageView symbol;
        if(tvPoster() && icon){
            textLabel=null;
            symbol=new ImageView(this);
            PosterTvSymbol glyph=new PosterTvSymbol(dest.equals("home"));
            symbol.setImageDrawable(glyph);
            symbol.setColorFilter(colored||cartridge?idle:0xFFCBD5E5);
            item.addView(symbol,new LinearLayout.LayoutParams(dp(26),dp(24)));
            // The root may still be unmeasured while the first navigation row is built.
            if("settings".equals(dest))item.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                boolean quick=quickPanelHome();
                glyph.setQuick(quick);
                v.setContentDescription(quick?"快捷控制":label+(selected?"，当前栏目":""));
            });
        }else if(icon){textLabel=null;symbol=new ImageView(this);symbol.setImageDrawable(new NavigationSymbol(dest.equals("home")));symbol.setColorFilter(colored?idle:cartridge?idle:0xFFCBD5E5);item.addView(symbol,new LinearLayout.LayoutParams(dp(23),dp(27)));}else{symbol=null;textLabel=text(label,16);textLabel.setSingleLine(true);textLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);textLabel.setGravity(Gravity.CENTER);textLabel.setTextColor(colored&&selected?style.palette.textPrimary:selected?accent:idle);textLabel.setTypeface(Typeface.DEFAULT,selected?Typeface.BOLD:Typeface.NORMAL);item.addView(textLabel,new LinearLayout.LayoutParams(-1,dp(31)));}
        View marker=new View(this);marker.setBackground(shape(colored?style.palette.selectedIndicator:cartridge?accent:0xFFE4EDFF));marker.setVisibility(selected?View.VISIBLE:View.INVISIBLE);LinearLayout.LayoutParams ml=new LinearLayout.LayoutParams(dp(16),dp(2));ml.topMargin=dp(3);if(!tvPoster() || !icon || selected)item.addView(marker,ml);
        if (hasChannelBar()) {
            style.bindChannel(active -> {
                int color = selected || item.hasFocus() ? style.palette.textPrimary : active ? style.headerInk() : idle;
                if (textLabel != null) textLabel.setTextColor(color);
                if (symbol != null) symbol.setColorFilter(color);
                pressed.setColor(active ? style.palette.surface : 0xDC53647B);
            });
        }
        View.OnFocusChangeListener original=item.getOnFocusChangeListener();item.setOnFocusChangeListener((v,has)->{original.onFocusChange(v,has);int color=colored&&(has||selected)?style.palette.textPrimary:has||selected?accent:colored&&style.channelVisible()?style.headerInk():idle;if(textLabel!=null)textLabel.setTextColor(color);if(symbol!=null)symbol.setColorFilter(color);marker.setBackground(shape(colored?style.palette.selectedIndicator:cartridge?accent:0xFFCCD7E8));});item.setContentDescription(label+(selected?"，当前栏目":""));item.setOnClickListener(v -> {
            confirmedTab = dest.equals("settings") ? null : dest;
            if (confirmedTab != null) {
                focus.put(dest, "nav:" + dest);
            }
            if (dest.equals("settings")) {
                focus.put(page, "nav:settings");
                if ((tvPoster() || !phoneSettingsMode()) && (quickPanelHome() || ScreenRoute.cover(this))) showQuickPanel();
                else go("settings");
                return;
            }
            topPage(dest, true);
            if (confirmedTab != null) {
                View tab = root.findViewWithTag("nav:" + dest);
                if (tab != null) tab.requestFocusFromTouch();
            }
        });
        return item;
    }
    private java.util.List<String> available(java.util.List<String> source){java.util.List<String> out=new ArrayList<>();for(String id:source)if(find(id)!=null&&!out.contains(id))out.add(id);return out;}
    private java.util.List<String> mediaIds(){return available(store.media());}
    private java.util.List<String> coverMediaIds(){return mediaIds();}

    private java.util.List<String> gameAppIds(){
        java.util.List<String> ids=available(store.games());
        for(AppCatalog.Entry entry:catalog.entries()){
            if(SectionApps.matchesGame(entry) && !ids.contains(entry.id()))ids.add(entry.id());
        }
        return ids;
    }

    PosterGameCatalog posterGames(GameLibrary library,PosterGameCatalog.State state) {
        List<AppCatalog.Entry> shown=new ArrayList<>();
        java.util.Set<String> ids=new java.util.HashSet<>(drawerIds());
        for(AppCatalog.Entry entry:catalog.entries())if(ids.contains(entry.id()))shown.add(entry);
        List<GameLibrary.Game> retro=gameSection!=null
                ?gameSection.posterRetro():java.util.Collections.emptyList();
        return new PosterGameCatalog(library,state,shown,store,getSharedPreferences("material_game_favorites",0),retro,
                gameSection);
    }
    void openPosterGame(AppCatalog.Entry entry){ launch(entry.id()); }
    GameSection gameSection() {
        if (gameSection == null) gameSection = new GameSection(this, focusRows, this::focusStyle,
                this::render, this::showGameApps);
        return gameSection;
    }

    void showGameApps() {
        List<EmulatorCompatibility.Installed> detected = new EmulatorCompatibility(this).installed(null);
        GameCenterUi ui = new GameCenterUi(this);
        GameCenterUi.Panel panel = ui.new Panel("已识别模拟器", false);
        LinearLayout list = panel.scrollBody();
        View first = null;
        for (EmulatorCompatibility.Installed app : detected) {
            java.util.List<String> platforms=new java.util.ArrayList<>(app.rule.platforms);
            boolean directRetro=RetroGames.PACKAGE.equals(app.rule.packageName) && (posterTemplate() || (materialHome() && "games".equals(materialPosition.section)))
                    && RetroGames.player(this)!=null;
            if(!NavigationPreferences.CLASSIC_GAMES_ENABLED && !directRetro)platforms.removeIf(EmulatorCompatibility::classic);
            if(platforms.isEmpty())continue;
            String capability = directRetro ? "FC、SFC、MD 支持内置存储直启，请先在 RetroArch 安装 FCEUmm、Snes9x、Genesis Plus GX 核心。PS1 仅打开游戏库。"
                    : !app.supportsVersion() ? "版本不匹配"
                    : app.directVersion() && !"library".equals(app.rule.launch) ? "支持直接启动指定游戏"
                    : app.library == null ? "游戏库无法打开" : "仅打开模拟器游戏库";
            LinearLayout row = ui.column();
            row.addView(ui.heading(app.rule.name, 16));
            row.addView(ui.label(GameCenterUi.facts(String.join(" / ", platforms), app.version), 13, true));
            Intent launcher = EmulatorCompatibility.launcher(getPackageManager(), app.rule.packageName);
            row.addView(ui.label(capability, 14, false));
            if (launcher != null) {
                View launch = ui.action("打开 " + app.rule.name, () -> {
                    panel.dismiss();
                    try { displays.launchPublic(launcher, displays.current()); }
                    catch (RuntimeException unavailable) { ui.notice("暂时无法打开这个模拟器"); }
                });
                ui.addRow(row, launch);
                if (first == null) first = launch;
            }
            ui.addRow(list, row);
        }
        if (detected.isEmpty()) {
            TextView empty = ui.empty("暂未检测到已安装的兼容模拟器");
            empty.setTag("game:emulators:empty");
            list.addView(empty);
        }
        panel.open(first == null ? panel.back : first);
    }

    private void launchMediaApp(String id) {
        AppCatalog.Entry entry = find(id);
        if (entry == null) { toast("影音应用当前不可用"); return; }
        Intent intent = new Intent(Intent.ACTION_MAIN).setComponent(entry.component);
        try { displays.launchPublic(intent, displays.current()); }
        catch (RuntimeException unavailable) { toast("当前屏幕无法打开这个影音应用"); }
    }

    void configureMediaApps() {
        if (!PosterMediaSection.ENABLED) return;
        java.util.Set<String> mediaPackages = new java.util.HashSet<>();
        for (android.content.pm.ResolveInfo target : getPackageManager().queryIntentActivities(
                new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://local.yueban.android/video"), "video/*"), 0)) {
            if (target.activityInfo != null && target.activityInfo.exported)
                mediaPackages.add(target.activityInfo.packageName);
        }
        List<AppCatalog.Entry> candidates = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        for (AppCatalog.Entry entry : catalog.entries()) {
            if (!SectionApps.matchesMedia(entry) && !mediaPackages.contains(entry.component.getPackageName())) continue;
            candidates.add(entry);
            labels.add(entry.title + (store.media().contains(entry.id()) ? " · 已添加" : ""));
        }
        android.app.AlertDialog.Builder picker = dialog().setTitle("已识别影音应用")
                .setNeutralButton("从全部应用选择", (dialog, button) -> go("choose:media"))
                .setNegativeButton("关闭", null);
        if (labels.isEmpty()) picker.setMessage("暂未检测到兼容的影音应用。");
        else picker.setItems(labels.toArray(new String[0]), (dialog, position) -> {
            AppCatalog.Entry app = candidates.get(position);
            if (!store.media().contains(app.id())) store.media(app.id());
            if (!PosterMediaSection.owns(page)) toast("已添加 " + app.title);
            render();
        });
        picker.show();
    }
    private boolean nativeDock() {
        // A cover or constrained window uses the shared compact dock, never the retired dashboard.
        return (page.equals("home") || page.equals("library")) && !materialHome();
    }

    private TextClock dockClock() {
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(0xFFD8E2EF);
        clock.setTextSize(15);
        clock.setGravity(Gravity.CENTER);
        clock.setPadding(dp(12),dp(4),dp(12),dp(4));
        clock.setBackground(shape(0x660D1420));
        return clock;
    }

    private static final String[] INFO_KEYS = {"greeting","time","date","lunar","weather","memory","storage"};
    private static final String[] INFO_LABELS = {"分时问候","时间","日期和星期","农历","天气","剩余运存","剩余存储"};
    private android.content.SharedPreferences info() { return getSharedPreferences("overview_info", MODE_PRIVATE); }
    boolean enabledInfo(String key) {
        if(tvPoster())return HomeOverview.tvEnabled(info(),key);
        return HomeOverview.enabled(info(), key);
    }

    private void chooseOverviewInfo() {
        weather.cancelSearch();
        boolean[] checked = new boolean[INFO_KEYS.length];
        for (int i=0;i<checked.length;i++) checked[i]=enabledInfo(INFO_KEYS[i]);
        AlertDialog overview = dialog().setTitle("总览信息").setMultiChoiceItems(INFO_LABELS,checked,(d,i,on)->{
            if ("weather".equals(INFO_KEYS[i])) FeatureRuntime.get(this).setMode(FeatureRuntime.Feature.WEATHER,
                    on ? FeatureRuntime.Mode.ON_DEMAND : FeatureRuntime.Mode.OFF);
            else info().edit().putBoolean(INFO_KEYS[i],on).apply();
        }).setPositiveButton("完成",(d,i)->{
            if (enabledInfo("weather") && info().getString("coords","").isEmpty()) chooseWeatherCity();
        }).setNeutralButton("天气城市",(d,i)->chooseWeatherCity()).show();
        if (settingsHub != null) overview.setOnDismissListener(d -> {
            if (settingsHub != null && !isFinishing() && !isDestroyed()) refreshSettingsValues();
        });
    }

    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] grants) {
        super.onRequestPermissionsResult(request,permissions,grants);
        if (request == 7240) {
            if (hasAudioRoutePermission()) openAudioRoutes();
            else toast("需要允许“附近的设备”才能在悦伴中选择声音输出");
            return;
        }
    }

    private void chooseWeatherCity() { chooseWeatherCity(false); }
    private void chooseWeatherCity(boolean fromFeatures) {
        weather.cancelSearch();
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("输入城市名或拼音");
        input.setText(info().getString("city",""));
        input.setSelectAllOnFocus(true);
        dialog().setTitle("天气城市").setMessage("天气数据来自 Open-Meteo").setView(input)
            .setNegativeButton("取消",null).setPositiveButton("搜索",(d,i)->{
                String query=input.getText().toString().trim();
                if(query.isEmpty()){toast("请输入城市");return;}
                toast("正在搜索城市");
                weather.search(query, results -> {
                    if (!weatherDialogActive()) return;
                    if (results.labels.length == 0) {
                        toast("没有找到城市，可试试拼音");
                        chooseWeatherCity(fromFeatures);
                        return;
                    }
                    dialog().setTitle("选择天气城市").setItems(results.labels, (v, n) -> {
                        weather.choose(results, n);
                        if(fromFeatures){
                            FeatureRuntime.get(this).setMode(Feature.WEATHER,Mode.ON_DEMAND);
                            showFeatures();
                        }else chooseOverviewInfo();
                    }).setNegativeButton("取消", null).show();
                }, () -> {
                    if (weatherDialogActive()) toast("城市搜索失败，请检查网络后重试");
                });
            }).show();
    }

    private boolean weatherDialogActive() {
        return resumed && !isFinishing() && !isDestroyed() && (page.startsWith("settings") || materialSettingsOpen());
    }

    private String overviewWeather() {
        return weather.text(resumed);
    }

    // After unplugging, a wide phone can have less vertical room than a TV.
    // Keep the dock and navigation intact and use the existing compact clock.
    boolean shortInnerOverview() {
        return getClass()==HomeActivity.class && projected==null && "home".equals(page)
                && android.os.Build.VERSION.SDK_INT>=30 && posterTemplate() && !isInMultiWindowMode()
                && ScreenRoute.target(this)==Display.DEFAULT_DISPLAY && !layout().halfFolded
                && layout().width>layout().height && layout().tiny()
                && !MonitorLayout.wiredOutput(this) && !MonitorLayout.windowOutput(this);
    }

    private void nativeAppHome() {
        topNavigation();
        if (page.equals("home") || navigationSelection().equals("home")) {
            homeOverview = new HomeOverview(body, narrow() || ScreenRoute.cover(this) || shortInnerOverview(), info(),
                    size -> text("", size), this::overviewWeather);
        } else {
        TextView title = text(page.equals("home")?"悦伴":"应用", narrow()?32:44);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setMaxLines(2);
        title.setShadowLayer(dp(5),0,dp(1),0xCC000000);
        if (AppleTvStyle.portrait(this)) {
            LinearLayout heading = new LinearLayout(this);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            title.setTextSize(28);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
            heading.addView(dockClock());
            body.addView(heading);
        } else body.addView(title,new LinearLayout.LayoutParams(-1,-2));
        }
        View space = new View(this);
        space.setTag("flippet:safe-area");
        body.addView(space,new LinearLayout.LayoutParams(-1,0,1));

        addAppDock();
    }

    private void posterApplications() {
        if(tvPoster()){tvPosterApplications();return;}

        topNavigation();
        TextView heading = posterStyle.channelVisible() ? posterStyle.components.channelTitle("应用")
                : posterStyle.components.text("应用", AmbientTokens.SECTION, AmbientTokens.TITLE_WEIGHT, posterStyle.browseInk());
        body.addView(heading);
        ScrollView viewport = new ScrollView(this);
        viewport.setTag("browse:viewport");
        // Keep the original grid width, but let the first and last focus rings use
        // the existing horizontal inset. The viewport still clips vertical scrolling.
        int side = body.getPaddingLeft();
        body.setClipToPadding(false);
        viewport.setClipToPadding(false);
        viewport.setVerticalScrollBarEnabled(false);
        browseScroll = viewport;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setPadding(side, 0, side, 0);
        content.setClipToPadding(false);
        viewport.addView(content, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-1, 0, 1);
        bounds.setMargins(-side, 0, -side, 0);
        body.addView(viewport, bounds);
        section(content, "常用应用");
        LinkedHashSet<String> common = new LinkedHashSet<>(available(store.pins()));
        common.addAll(coverMediaIds());
        for (AppCatalog.Entry app : catalog.entries()) common.add(app.id());
        int columns = Math.min(AmbientTokens.COLUMNS,layout().appColumns());
        List<View> row = new ArrayList<>();
        LinearLayout tray = new LinearLayout(this);
        tray.setClipChildren(false);
        for (String id : common) {
            if (row.size() >= Math.max(0, columns - 1)) break;
            AppCatalog.Entry app = find(id);
            LinearLayout tile = dockIcon(app.title, app.icon, coverBanner(app), "apps:pin:" + id);
            tile.setOnClickListener(v -> launch(id));
            tile.setOnLongClickListener(v -> { go("edit:" + id); return true; });
            dockEntry(tray, row, tile);
        }
        TextView all = button("▦  全部应用 ›", () -> expandApps("apps:open"));
        focusStyle(all,"apps:open");
        if (posterStyle.channelVisible()) AmbientImmersive.action(posterStyle, all, true);
        LinearLayout.LayoutParams more = new LinearLayout.LayoutParams(0,-2,1);
        more.gravity = Gravity.CENTER_VERTICAL;
        tray.addView(all,more);
        row.add(all);
        tray.setWeightSum(columns);
        content.addView(tray);
        focusRows.add(row);
        section(content, "全部应用");
        List<String> ids = drawerIds();
        if (ids.isEmpty()) note(content, catalog.loading() ? "正在加载应用…" : "暂无可显示的应用");
        appleGrid(content, ids, "library:all:", columns);
    }

    private static final int OVERVIEW_SHORTCUT_COUNT = 6;

    private void addAppDock() {
        if(tvPoster()){addTvAppDock();return;}

        boolean overview = page.equals("home");
        java.util.LinkedHashSet<String> ids = new java.util.LinkedHashSet<>(available(store.pins()));
        if (overview) ids.addAll(available(store.recent()));
        ids.addAll(coverMediaIds());
        for (AppCatalog.Entry app : catalog.entries()) ids.add(app.id());

        int columns = overview ? OVERVIEW_SHORTCUT_COUNT : Math.max(1, layout().columns(86,6)-1) + 1;
        if (overview && layout().width < layout().height && layout().columns(86,6) < OVERVIEW_SHORTCUT_COUNT) {
            columns = OVERVIEW_SHORTCUT_COUNT / 2;
        }
        int appLimit = overview ? OVERVIEW_SHORTCUT_COUNT : columns - 1;
        LinearLayout dock = new LinearLayout(this);
        dock.setOrientation(LinearLayout.VERTICAL);
        if (overview) dock.setTag("home:shortcuts");
        boolean compactDock = !ScreenRoute.cover(this) && !AppleTvStyle.portrait(this);
        int verticalPadding = dp(compactDock ? 3 : 6);
        dock.setPadding(dp(6),verticalPadding,dp(6),verticalPadding);
        GradientDrawable glass = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x66394450, 0x99212934});
        glass.setCornerRadius(dp(17));
        glass.setStroke(dp(1),0x26FFFFFF);
        if (posterStyle != null && (styledPosterPage() || posterStyle.customized)) {
            glass = posterStyle.surface(AmbientTokens.translucent(posterStyle.palette.glass,
                    posterStyle.palette.opacity), Color.TRANSPARENT);
        }
        dock.setBackground(glass);
        dock.setClipChildren(false);
        // Let the scaled focus outline use the existing padding without moving the tiles.
        if (overview && midnightHomeDock()) dock.setClipToPadding(false);

        List<View> tiles = new ArrayList<>();
        for (String id : ids) {
            if (tiles.size() == appLimit) break;
            AppCatalog.Entry app = find(id);
            LinearLayout tile = dockIcon(app.title,app.icon != null ? app.icon : app.banner,
                    coverBanner(app),"apps:pin:" + id);
            tile.setOnClickListener(v -> launch(id));
            tile.setOnLongClickListener(v -> { go("edit:" + id); return true; });
            tiles.add(tile);
        }
        if (!overview) {
            LinearLayout all = dockIcon(ScreenRoute.cover(this) ? "我的应用" : "全部应用",
                    getDrawable(android.R.drawable.ic_dialog_dialer),null,"apps:open");
            all.setOnClickListener(v -> expandApps("apps:open"));
            tiles.add(all);
        }
        if (tiles.isEmpty()) return;
        appsHint = text("↓  再按一次，查看全部应用", 13);
        appsHint.setGravity(Gravity.CENTER);
        appsHint.setShadowLayer(dp(3),0,dp(1),Color.BLACK);
        appsHint.setVisibility(View.INVISIBLE);
        if(homeOverview==null || narrow() || !shortInnerOverview()
                || !homeOverview.shareDetailsRow(body,appsHint,dp(26))){
            body.addView(appsHint,new LinearLayout.LayoutParams(-1,dp(26)));
        }
        for (int start = 0; start < tiles.size(); start += columns) {
            LinearLayout tray = new LinearLayout(this);
            tray.setGravity(Gravity.CENTER_VERTICAL);
            tray.setClipChildren(false);
            if (overview) tray.setWeightSum(columns);
            List<View> row = new ArrayList<>();
            for (int i = start; i < Math.min(start + columns,tiles.size()); i++) {
                dockEntry(tray,row,tiles.get(i));
            }
            dock.addView(tray,new LinearLayout.LayoutParams(-1,-2));
            focusRows.add(row);
        }
        body.addView(dock,new LinearLayout.LayoutParams(-1,-2));
    }

    private android.graphics.drawable.Drawable dockArtwork(android.graphics.drawable.Drawable artwork){
        if (!(artwork instanceof android.graphics.drawable.AdaptiveIconDrawable)) return artwork;
        android.graphics.drawable.Drawable layer =
            ((android.graphics.drawable.AdaptiveIconDrawable) artwork).getForeground();
        if (layer == null || layer.getConstantState() == null) return artwork;
        layer = layer.getConstantState().newDrawable(getResources()).mutate();
        int side = 96;
        Bitmap bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Bitmap mark = null;
        try {
        layer.setBounds(0, 0, side, side);
        layer.draw(new Canvas(bitmap));
        Rect bounds = new Rect(side, side, 0, 0);
        int visible = 0, legible = 0;
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                int pixel = bitmap.getPixel(x, y);
                if (Color.alpha(pixel) < 64) continue;
                bounds.left = Math.min(bounds.left, x);
                bounds.top = Math.min(bounds.top, y);
                bounds.right = Math.max(bounds.right, x + 1);
                bounds.bottom = Math.max(bounds.bottom, y + 1);
                visible++;
                if (Color.luminance(pixel) > 0.13f) legible++;
            }
        }
        // Keep the original artwork for empty, dark or solid rectangular foregrounds.
        if (visible < 48 || legible < visible / 3 || visible > side * side * 0.88f)
            return artwork;
        mark = Bitmap.createBitmap(bitmap, bounds.left, bounds.top, bounds.width(), bounds.height());
        return new android.graphics.drawable.BitmapDrawable(getResources(), mark);
        } finally {
            if (bitmap != mark) bitmap.recycle();
        }
    }

    private int cardBackgroundColor(android.graphics.drawable.Drawable art) {
        final int side = 32;
        Bitmap sample = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Rect old = new Rect(art.getBounds());
        try {
            art.setBounds(0, 0, side, side);
            art.draw(new Canvas(sample));
            int white = 0;
            int count = 0;
            for (int pos = 6; pos < side - 6; pos++) {
                for (int edge = 0; edge < 4; edge++) {
                    for (int depth = 0; depth < side / 3; depth++) {
                        int offset = edge % 2 == 0 ? depth : side - 1 - depth;
                        int color = edge < 2 ? sample.getPixel(offset, pos) : sample.getPixel(pos, offset);
                        if (Color.alpha(color) < 245) continue;
                        count++;
                        if (Color.red(color) >= 245 && Color.green(color) >= 245 && Color.blue(color) >= 245) white++;
                        break;
                    }
                }
            }
            return count >= 60 && white >= count * 0.85f ? Color.WHITE : 0xFF292D36;
        } finally {
            art.setBounds(old);
            sample.recycle();
        }
    }

    // Draw the original artwork at the card size, stretching only the two edge bands.
    private android.graphics.drawable.Drawable coverBanner(AppCatalog.Entry app) {
        if(tvPoster())return tvCoverBanner(app);

        android.graphics.drawable.Drawable art = app.banner != null ? app.banner : app.cardIcon;
        if (art == null || art.getIntrinsicWidth() > art.getIntrinsicHeight() * 1.25f) return art;
        return new android.graphics.drawable.Drawable() {
            @Override public int getIntrinsicWidth() { return 192; }
            @Override public int getIntrinsicHeight() { return 108; }
            @Override public void draw(Canvas canvas) {
                Rect box = getBounds();
                int side = box.height();
                if (side <= 0 || box.width() < side) return;
                int edge = Math.max(1, Math.round(side * 8f / 108));
                int inset = (box.width() - side) / 2 + edge;
                Rect old = new Rect(art.getBounds());
                int save = canvas.save();
                try {
                    canvas.translate(box.left, box.top);
                    prepareBackground();
                    canvas.drawRect(0, 0, box.width(), side, background);
                    art.setBounds(0, 0, side, side);
                    band(canvas, 0, edge, 0, inset);
                    band(canvas, edge, side-edge, inset, box.width()-inset);
                    band(canvas, side-edge, side, box.width()-inset, box.width());
                } finally {
                    art.setBounds(old);
                    canvas.restoreToCount(save);
                }
            }
            final Paint background = new Paint();
            private boolean sampled;
            private void prepareBackground(){
                if(!sampled){
                    background.setColor(cardBackgroundColor(art));
                    sampled=true;
                }
            }
            private void band(Canvas canvas, int start, int end, int left, int right) {
                if (end <= start) return;
                int save = canvas.save();
                canvas.clipRect(left, 0, right, art.getBounds().height());
                canvas.translate(left, 0);
                canvas.scale((right-left)/(float)(end-start), 1);
                canvas.translate(-start, 0);
                if (art instanceof android.graphics.drawable.AdaptiveIconDrawable) {
                    android.graphics.drawable.AdaptiveIconDrawable icon =
                            (android.graphics.drawable.AdaptiveIconDrawable) art;
                    if (icon.getBackground() != null) icon.getBackground().draw(canvas);
                    if (icon.getForeground() != null) icon.getForeground().draw(canvas);
                } else art.draw(canvas);
                canvas.restoreToCount(save);
            }
            @Override public void setAlpha(int alpha) {}
            @Override public void setColorFilter(android.graphics.ColorFilter filter) {}
            @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
        };
    }

    private boolean midnightHomeDock() {
        // Auto also uses MIDNIGHT as a fallback. Keep its existing outline.
        return page.equals("home") && posterStyle != null && posterStyle.customized
                && posterStyle.palette == AmbientTokens.Palette.MIDNIGHT;
    }

    private LinearLayout dockIcon(String label,android.graphics.drawable.Drawable artwork,android.graphics.drawable.Drawable banner,String tag){
        if(tvPoster())return tvDockIcon(label,artwork,banner,tag);

        boolean channelTile = posterStyle != null && posterStyle.channelVisible() && page.equals("library")
                && (tag.startsWith("apps:pin:") || tag.startsWith("library:all:"));
        boolean midnightShortcut = tag.startsWith("apps:pin:") && midnightHomeDock();
        final boolean glassFace=tag.startsWith("apps:all:") && immersiveApps();
        LinearLayout tile = new LinearLayout(this) {
            final Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
            {
                outline.setColor((channelTile || midnightShortcut) ? posterStyle.palette.focusRing
                        : posterStyle != null && (styledPosterPage() || posterStyle.customized)
                        ? posterStyle.palette.focusEdge : GlassMenu.OUTLINE);
                if (tag.startsWith("apps:all:")) {
                    Paint border = outline;
                    bindControl(this, (view, skin) -> {
                        border.setColor(skin.ring);
                        if(glassFace && Build.VERSION.SDK_INT>=28)border.setShadowLayer(
                                appPx(AmbientTokens.SHADOW),0,appPx(AmbientTokens.LIFT),0x63253648);
                        view.invalidate();
                    });
                }
                outline.setStyle(Paint.Style.STROKE);
                outline.setStrokeWidth(dp(2));
            }

            @Override public void onWindowFocusChanged(boolean focused) {
                super.onWindowFocusChanged(focused);
                invalidate();
            }

            @Override protected void dispatchDraw(Canvas canvas) {
                super.dispatchDraw(canvas);
                if (!isFocused() || !hasWindowFocus() || (appsExpanded && !tag.startsWith("apps:all:"))) return;
                View face = getChildAt(0);
                float offset = dp(1) + outline.getStrokeWidth() / 2f;
                float radius = dp(14) + offset;
                canvas.drawRoundRect(face.getLeft() - offset, face.getTop() - offset,
                        face.getRight() + offset, face.getBottom() + offset,
                        radius, radius, outline);
            }
        };
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        focusStyle(tile,tag);
        tile.setBackground(shape(0xEC242830));
        tile.setContentDescription(label);
        ImageView icon=new ImageView(this);
        icon.setImageDrawable(banner!=null?banner:dockArtwork(artwork));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable mask=shape(Color.TRANSPARENT);
        mask.setColor(Color.TRANSPARENT);
        mask.setCornerRadius(dp(9));
        icon.setBackground(mask);
        icon.setClipToOutline(true);
        icon.setScaleX(1.15f);
        icon.setScaleY(1.15f);
        boolean cover = ScreenRoute.cover(this);
        int size=dp(cover?38:layout().contentWidth<430?32:40);
        {
            tile.setBackgroundColor(Color.TRANSPARENT);
            boolean gridArtwork = !cover || tag.startsWith("apps:all:");
            FrameLayout face = gridArtwork ? new FrameLayout(this) {
                @Override protected void onMeasure(int widthSpec, int heightSpec) {
                    int width = MeasureSpec.getSize(widthSpec);
                    int height = Math.round(width * 9f / 16f);
                    super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
                }
            } : new FrameLayout(this);
            GradientDrawable dark = shape(styledPosterPage()?posterStyle.palette.surface:0xF0242830);
            dark.setCornerRadius(dp(14));
            face.setBackground(dark);
            if (tag.startsWith("apps:all:"))
                bindControl(face, (view, skin) -> view.setBackground(skin.inset(dp(14))));
            face.setClipToOutline(true);
            if (banner != null) {
                icon.setBackground(null);
                icon.setClipToOutline(false);
                icon.setScaleX(1f);
                icon.setScaleY(1f);
                icon.setScaleType(gridArtwork ? ImageView.ScaleType.FIT_CENTER : ImageView.ScaleType.CENTER_CROP);
                face.addView(icon,new FrameLayout.LayoutParams(-1,-1));
            } else face.addView(icon,new FrameLayout.LayoutParams(size,size,Gravity.CENTER));
            tile.addView(face,new LinearLayout.LayoutParams(-1,gridArtwork ? -2 : dp(48)));
        }
        TextView name=text(label,12);
        if (tag.startsWith("apps:all:")) controlLabel(name, false);
        if (cover) name.setIncludeFontPadding(false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setPadding(dp(cover?2:4),dp(cover?6:3),dp(cover?2:4),0);
        if(tag.startsWith("apps:all:") && immersiveApps()){
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,appPx(AmbientTokens.APP_LABEL));
            name.setPadding(0,appPx(AmbientTokens.APP_CAPTION),0,0);
            name.setIncludeFontPadding(false);
        }
        tile.addView(name,new LinearLayout.LayoutParams(-1,-2));
        return tile;
    }

    private void dockEntry(LinearLayout tray,java.util.List<View> row,View tile){
        View.OnFocusChangeListener original=tile.getOnFocusChangeListener();
        tile.setOnFocusChangeListener((v,on)->{
            if(original!=null)original.onFocusChange(v,on);
            if (!on) hideAppsHint.run();
            v.invalidate();

        });
        if (!ScreenRoute.cover(this) && !AppleTvStyle.portrait(this)) {
            tile.setPadding(dp(4), 0, dp(4), 0);
            tile.setMinimumHeight(dp(48));
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,ScreenRoute.cover(this)?dp(76):-2,1);
        lp.setMargins(dp(4),dp(4),dp(4),dp(4));
        tray.addView(tile,lp);row.add(tile);
    }

    private void browse(){
        if (mediaPage()) {
            topNavigation();
            java.util.List<AppCatalog.Entry> mediaApps = new ArrayList<>();
            for (String id : mediaIds()) mediaApps.add(find(id));
            posterMedia().render(body, focusRows, page, focus.getOrDefault(page, ""), mediaApps);
            return;
        }
        if(page.equals("pcstream")){
            topNavigation();
            StreamPane pane=new StreamPane(this,null,this::focusStyle,focus.get(page));
            body.addView(pane,new LinearLayout.LayoutParams(-1,0,1));
            focusRows.addAll(pane.rows);
            return;
        }
        if (posterStyle != null && page.equals("library")) { posterApplications(); return; }
        if(nativeDock()){nativeAppHome();return;}
        if(page.equals("classic")){
            topNavigation();
            if(classicGames==null)classicGames=new ClassicGamesSection(this);
            classicGames.render(body,focusRows,this::focusStyle,()->{
                confirmedTab=null;
                focus.put("classic","classic:grid");
            });
            return;
        }
        if(page.equals("games")){topNavigation();gameSection().render(body,wallpaper);return;}
        topNavigation();ScrollView scroll=new ScrollView(this);browseScroll=scroll;scroll.setTag("browse:viewport");scroll.setFillViewport(true);scroll.setClipToPadding(true);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);content.setPadding(dp(9),dp(10),dp(9),dp(20));scroll.addView(content);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        if(!catalog.loaded()&&catalog.loading()){note(content,"正在加载应用…");return;}
        if(!catalog.error().isEmpty()){
            note(content,catalog.error()+(catalog.loaded()?"，暂时保留上次列表。":"，请重试。"));
            TextView retry=button("重新加载应用",()->{if(catalog.retryIfFailed())render();});content.addView(retry);focusRows.add(Arrays.asList(retry));
            if(!catalog.loaded())return;
        }
        if(page.equals("search")){
            TextView heading=text(page.equals("search")?"找到你的应用":"全部应用",narrow()?28:36);content.addView(heading);
            if(page.equals("search")){
                EditText input=new EditText(this);input.setSingleLine(true);input.setTextColor(Color.WHITE);input.setHintTextColor(0xFF9AA5B7);if (styledPosterPage()) { posterStyle.control(input); input.setHintTextColor(posterStyle.palette.textSecondary); }input.setHint("输入已安装应用名称");input.setText(searchQuery);input.setTextSize(22);input.setTag("search:input");
                input.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){searchQuery=s.toString();}public void afterTextChanged(android.text.Editable e){}});content.addView(input,new LinearLayout.LayoutParams(-1,dp(64)));
                TextView submit=button("搜索应用",()->{searchQuery=input.getText().toString().trim();focus.put("search","button:搜索应用");render();});content.addView(submit);focusRows.add(Arrays.asList(input));focusRows.add(Arrays.asList(submit));
            }else note(content,catalog.entries().size()+" 个应用 · 长按可收藏或分类");
            java.util.List<String> ids=new ArrayList<>();for(AppCatalog.Entry app:catalog.entries())if(!page.equals("search")||app.title.toLowerCase(Locale.ROOT).contains(searchQuery.toLowerCase(Locale.ROOT)))ids.add(app.id());
            if(ids.isEmpty())note(content,page.equals("search")?"没有找到匹配的应用":"暂无可打开的应用");grid(content,ids);return;
        }
    }
    private boolean appsExpanded=false;
    private boolean refreshGlass;
    private String drawerPage="library";
    private String appsReturn="apps:open";
    private List<List<View>> overviewRows;
    private int overviewFocusability, overviewAccessibility;

    private boolean wallpaperCoveredByDrawer() {
        return appsExpanded && "home".equals(page) && page.equals(drawerPage) && immersiveApps();
    }

    private void expandApps(String sourceTag){
        boolean overlay = !appsExpanded && !rebuilding && dockMove==null
                && "home".equals(page) && "home".equals(renderedPosterPage) && tvPoster()
                && immersiveApps() && homeOverview!=null && body.getParent()==root
                && renderedStyle==AppleTvStyle.selected(this);
        drawerPage=page;
        appsReturn=sourceTag;
        confirmedTab=null;
        appsExpanded=true;
        refreshGlass=immersiveApps();
        java.util.List<String> ids=drawerCards();
        focus.put(drawerPage,ids.isEmpty()?"apps:customize":"apps:all:"+ids.get(0));
        if (!overlay) { render(); return; }

        // Retain only this attached overview. Always build a fresh sheet and wallpaper sample.
        rebuilding=true;
        overviewRows=new ArrayList<>(focusRows);
        overviewFocusability=body.getDescendantFocusability();
        overviewAccessibility=body.getImportantForAccessibility();
        if (flipPet!=null) flipPet.beforeRender(true);
        // Keep the last frame on the attached texture, including during the closing animation.
        if (aerial!=null) aerial.setPlaybackActive(false);
        prepareWallpaperSample();
        buildingDrawer=true;
        try { appsDrawer(); } finally { buildingDrawer=false; }
        restoreFocus();
    }
    private void collapseApps(){
        View sheet=root.findViewWithTag("drawer:sheet");
        if (sheet != null && posterMotion != null) {
            if (!sheet.isEnabled()) return;
            sheet.setEnabled(false);
            posterMotion.shift(sheet, false, sheet.getTranslationY(),
                    posterStyle.tokens.px(AmbientTokens.DRAWER_SHIFT), AmbientTokens.Motion.DRAWER.ms,
                    this::finishCollapseApps);
            return;
        }
        if(sheet!=null && motionTime()>0){
            if(!sheet.isEnabled())return;
            sheet.setEnabled(false);
            sheet.animate().cancel();
            sheet.animate().translationY(dp(48)).alpha(0f).setDuration(motionTime())
                    .withEndAction(()->{if(sheet.isAttachedToWindow())finishCollapseApps();}).start();
            return;
        }
        finishCollapseApps();
    }
    private void finishCollapseApps(){
        drawerScroll=null;drawerScrollY=0;drawerAnchor=null;drawerPositionReady=false;appsExpanded=false;
        focus.put(drawerPage,appsReturn);
        View sheet=overviewRows==null ? null : root.findViewWithTag("drawer:sheet");
        View layer=sheet!=null && sheet.getParent() instanceof View ? (View)sheet.getParent() : null;
        if (layer==null || layer.getParent()!=root || !"home".equals(page)
                || renderedStyle!=AppleTvStyle.selected(this)) {
            render();
            return;
        }
        rebuilding=true;
        drawerBindings=null;
        focusRows.clear();
        focusRows.addAll(overviewRows);
        overviewRows=null;
        root.removeView(layer);
        if (resumed && aerial!=null && aerial.getParent()==root && videoHome())
            aerial.setPlaybackActive(true);
        body.setDescendantFocusability(overviewFocusability);
        body.setImportantForAccessibility(overviewAccessibility);
        restoreFocus();
        if (flipPet!=null) flipPet.attach(root,resumed);
    }
    private TextView appsSpotlight;
    private String appsSpotlightName="选择你的应用";
    private int appsDockScroll;
    private java.util.List<String> drawerIds() {
        if(tvPoster())return tvDrawerIds();

        java.util.Set<String> selected = getSharedPreferences("cover_drawer", MODE_PRIVATE).getStringSet("packages", null);
        java.util.List<String> ids = new ArrayList<>();
        for (AppCatalog.Entry app : catalog.entries()) {
            if (selected == null || selected.contains(app.component.getPackageName())) ids.add(app.id());
        }
        return ids;
    }

    private void editDrawerApps() {
        if(tvPoster()){editTvDrawerApps();return;}

        java.util.List<AppCatalog.Entry> entries = new ArrayList<>(catalog.entries());
        android.content.SharedPreferences prefs = getSharedPreferences("cover_drawer", MODE_PRIVATE);
        java.util.Set<String> saved = prefs.getStringSet("packages", null);
        java.util.Set<String> selected = new java.util.HashSet<>();
        if (saved == null) {
            for (AppCatalog.Entry app : entries) selected.add(app.component.getPackageName());
        } else selected.addAll(saved);
        String[] names = new String[entries.size()];
        boolean[] checked = new boolean[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            AppCatalog.Entry app = entries.get(i);
            names[i] = app.title;
            checked[i] = selected.contains(app.component.getPackageName());
        }
        SettingsUi.posterDialog(this, true, posterStyle).setTitle("选择显示的应用")
                .setMultiChoiceItems(names, checked, (d, index, on) -> {
                    String pkg = entries.get(index).component.getPackageName();
                    if (on) selected.add(pkg); else selected.remove(pkg);
                })
                .setNegativeButton("取消", null)
                .setNeutralButton("恢复默认", (d, which) -> prefs.edit().remove("packages").apply())
                .setPositiveButton("保存", (d, which) -> prefs.edit().putStringSet("packages", selected).apply())
                .setOnDismissListener(d -> {
                    if (isFinishing() || isDestroyed() || !appsExpanded) return;
                    confirmedTab=null;
                    focus.put(page, "apps:customize");
                    render();
                }).show();
    }

    private AmbientControlGlass.Skin drawerGlass() {
        AmbientControlGlass.Wallpaper sample=controlWallpaper();
        if(sample==null && immersiveApps() && CONTROL_DEFAULT_WALLPAPER.equals(controlWallpaperKey)){
            android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();
            options.inSampleSize=4;
            options.inScaled=false;
            Bitmap coast=android.graphics.BitmapFactory.decodeResource(getResources(),R.drawable.coast_dawn,options);
            if(coast!=null){
                sample=AmbientControlGlass.Wallpaper.coast(coast);
                controlWallpapers.put(CONTROL_DEFAULT_WALLPAPER,sample);
                coast.recycle();
            }
        }
        return AmbientControlGlass.Skin.drawer(this, posterStyle.customized ? posterStyle.palette : null, sample);
    }

    boolean immersiveApps(){
        return posterStyle!=null && layout().mode!=ResponsiveLayout.Mode.COMPACT && !AppleTvStyle.portrait(this) && !ScreenRoute.cover(this);
    }
    private int appPx(int value){
        ResponsiveLayout r=layout();
        return Math.max(1,Math.round(value*Math.min(r.availableWidthPx/1920f,r.availableHeightPx/1080f)));
    }
    private void appsDrawer(){
        if(tvPoster()){tvAppsDrawer();return;}

        final boolean full=immersiveApps();
        body.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);body.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);focusRows.clear();
        FrameLayout layer = root;
        if (posterStyle != null) {
            drawerBindings = new AmbientControlGlass.Bindings(drawerGlass());
            // Keep the page visible but inert. Only the sheet samples the wallpaper.
            layer = new FrameLayout(this);
            layer.setBackgroundColor(AmbientTokens.drawerDim(posterStyle.palette));
            layer.setOnClickListener(v -> collapseApps());
            root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        } else {
            View dim=new View(this);dim.setBackgroundColor(0x52070D14);dim.setOnClickListener(v->collapseApps());root.addView(dim,new FrameLayout.LayoutParams(-1,-1));
        }
        boolean coverDrawer=layout().mode==ResponsiveLayout.Mode.COMPACT;
        LinearLayout panel = new LinearLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                if (!full && !coverDrawer && MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED) {
                    int height = Math.round(MeasureSpec.getSize(heightSpec) * .78f);
                    heightSpec = MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(coverDrawer||AppleTvStyle.portrait(this)?12:narrow()?22:42),dp(12),dp(coverDrawer||AppleTvStyle.portrait(this)?12:narrow()?22:42),dp(12));GradientDrawable surface = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{GlassMenu.PANEL_TOP, GlassMenu.PANEL_BOTTOM});
        int radius = dp(GlassMenu.PANEL_RADIUS);
        surface.setCornerRadii(new float[]{radius,radius,radius,radius,0,0,0,0});
        surface.setStroke(dp(1), GlassMenu.PANEL_EDGE);
        if (posterStyle == null) panel.setBackground(surface);
        else bindControl(panel, (view, skin) -> view.setBackground(skin.drawerPanel(full?0:radius,full)));
        panel.setElevation(full?0:dp(posterStyle == null ? 4 : AmbientTokens.DRAWER_ELEVATION));
        FrameLayout.LayoutParams pl = new FrameLayout.LayoutParams(-1, -1, Gravity.BOTTOM);
        if (coverDrawer) pl.topMargin = dp(8);
        panel.setTag("drawer:sheet");
        layer.addView(panel, pl);
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);TextView title=text(coverDrawer?"我的应用":"全部应用",coverDrawer?20:21);title.setTypeface(Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));header.addView(title,new LinearLayout.LayoutParams(0,dp(52),1));TextView close=button("收起 ⌄",this::collapseApps);close.setTextSize(14);
        if (posterStyle == null) GlassMenu.styleItem(close);
        else {
            controlLabel(title, false);
            int buttonRadius = AmbientControlGlass.buttonRadius(this);
            bindControl(close, (view, skin) -> skin.control(view, buttonRadius));
        }
        close.setTag("apps:close");
        TextView edit = button("编辑", this::editDrawerApps);
        edit.setTag("apps:customize");
        if (posterStyle != null) {
            int buttonRadius = AmbientControlGlass.buttonRadius(this);
            bindControl(edit, (view, skin) -> skin.control(view, buttonRadius));
        }
        header.addView(edit);
        focusRows.add(Arrays.asList(edit, close));
        header.addView(close);panel.addView(header);
        ScrollView scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);LinearLayout grid=new LinearLayout(this);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(0,dp(10),0,dp(24));scroll.addView(grid);panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        java.util.List<String> ids = drawerIds();
        if (ids.isEmpty()) {
            TextView empty = text("点「编辑」选择要显示的应用", 15);
            controlLabel(empty, true);
            grid.addView(empty);
        }
        if(full){
            int side=appPx(DrawerGlass.SIDE), gap=appPx(AmbientTokens.APP_X);
            panel.setPadding(side,appPx(DrawerGlass.TOP),side,appPx(DrawerGlass.TOP));
            header.setPadding(gap,0,gap,0);
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,appPx(AmbientTokens.APP_TITLE));
            title.getLayoutParams().height=appPx(DrawerGlass.HEADER);
            for(TextView action:new TextView[]{edit,close}){
                action.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,appPx(AmbientTokens.APP_ACTION));
                action.setPadding(gap,0,gap,0);
                action.setMinHeight(0);
                bindControl(action,(view,skin)->skin.control(view,appPx(DrawerGlass.HEADER)/2));
                LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-2,appPx(DrawerGlass.HEADER));
                params.leftMargin=gap;
                action.setLayoutParams(params);
            }
            grid.setPadding(0,appPx(DrawerGlass.GRID_TOP),0,appPx(DrawerGlass.GRID_TOP));
        }
        appleGrid(grid,ids,"apps:all:",full?AmbientTokens.APP_COLS:layout().appColumns());
        drawerScroll=scroll;
        scroll.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                if(drawerScroll!=scroll || ids.isEmpty())return true;
                View anchor=drawerAnchor==null?null:grid.findViewWithTag(drawerAnchor);
                int y=anchor==null?drawerScrollY:((View)anchor.getParent()).getTop()+drawerAnchorOffset;
                scroll.scrollTo(0,y);
                drawerRestoredY=scroll.getScrollY();
                drawerPositionReady=true;
                return true;
            }
        });
        if (posterMotion != null) {
            posterMotion.shift(panel, false, posterStyle.tokens.px(AmbientTokens.DRAWER_SHIFT), 0,
                    AmbientTokens.Motion.DRAWER.ms, null);
        } else if(motionTime()>0){panel.setTranslationY(dp(48));panel.setAlpha(0f);panel.animate().translationY(0).alpha(1).setDuration(motionTime()).start();}
    }

    private void appSectionTitle(LinearLayout content,String value){TextView t=text(value,17);t.setTypeface(Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));t.setPadding(dp(5),dp(12),0,dp(5));content.addView(t);}
    private void appleGrid(LinearLayout content,java.util.List<String> ids,String prefix){
        appleGrid(content, ids, prefix, 0);
    }
    private void appleGrid(LinearLayout content,java.util.List<String> ids,String prefix,int drawerColumns){
        boolean cover=ScreenRoute.cover(this),tv=!cover&&prefix.startsWith("apps:all:")&&TvHomeStyle.enabled(this);
        boolean full=drawerColumns>0 && prefix.equals("apps:all:") && immersiveApps();
        int mx=full?appPx(AmbientTokens.APP_X):dp(cover?4:8), my=full?appPx(AmbientTokens.APP_Y):dp(cover?6:9);
        int cols=drawerColumns>0?drawerColumns:layout().appColumns();
        for(int start=0;start<ids.size();start+=cols){LinearLayout line=new LinearLayout(this);line.setClipChildren(false);java.util.List<View> row=new ArrayList<>();
            for(int col=0;col<cols;col++){int index=start+col;View tile=index<ids.size()?appleTile(ids.get(index),prefix+ids.get(index)):new View(this);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,AppleTvStyle.enabled(this) && (prefix.equals("apps:all:") || prefix.equals("library:all:")) ? -2 : dp(cover?(AppleTvStyle.enabled(this)?86:112):tv?146:narrow()?118:126),1);lp.setMargins(mx,my,mx,my);line.addView(tile,lp);if(index<ids.size())row.add(tile);}content.addView(line);focusRows.add(row);
        }
    }
    // Only project folders at the two presentation boundaries. Games, visibility
    // filters, pins and the six overview slots must keep real component IDs.
    private List<String> drawerCards(){
        List<String> ids=drawerIds();
        return tvPoster()?folders.cards(ids):ids;
    }
    private DrawerTools drawerTools(){
        return new DrawerTools(this,posterStyle,folders,this::tvDrawerIds,this::find,this::launch,
                id->go("edit:"+id),this::refreshDrawerCards);
    }
    private void refreshDrawerCards(String anchor){
        if(!anchor.isEmpty()){
            String card=folders.card(anchor);
            if(appsExpanded)focus.put(drawerPage,"apps:all:"+card);
            else if("library".equals(page) || "library".equals(history.peek()))
                focus.put("library","library:all:"+card);
        }
        render();
    }
    private View folderCard(String name,String tag){
        List<String> ids=folders.members(name,tvDrawerIds());
        List<AppCatalog.Entry> members=new ArrayList<>();
        for(String id:ids){
            AppCatalog.Entry app=find(id);
            if(app!=null)members.add(app);
            if(members.size()==3)break;
        }
        DrawerArtwork art=new DrawerArtwork(posterStyle.palette,members);
        LinearLayout card=dockIcon(name+" · "+ids.size(),art,art,tag);
        card.setContentDescription("文件夹 "+name+"，"+ids.size()+" 个应用");
        card.setOnClickListener(v->drawerTools().open(name));
        bindTvEditor(card,v->{drawerTools().manage(name);return true;});
        return card;
    }
    private View appleTile(String id,String tag){
        boolean organized=tvPoster() && (tag.startsWith("apps:all:") || tag.startsWith("library:all:")) && folders.enabled();
        if(organized && id.startsWith(DrawerFolders.PREFIX))
            return folderCard(id.substring(DrawerFolders.PREFIX.length()),tag);
        boolean cover=ScreenRoute.cover(this),tv=!cover&&tag.startsWith("apps:all:")&&TvHomeStyle.enabled(this);AppCatalog.Entry app=find(id);if (AppleTvStyle.enabled(this) && (cover || tag.startsWith("apps:all:") || tag.startsWith("library:all:"))) {
            android.graphics.drawable.Drawable banner=coverBanner(app);
            LinearLayout card = dockIcon(app.title,app.icon,banner,tag);
            card.setOnClickListener(v->launch(id));
            if(tvPoster())bindTvEditor(card,v->{go("edit:"+id);return true;});
            else card.setOnLongClickListener(v->{go("edit:"+id);return true;});
            View.OnFocusChangeListener previous = card.getOnFocusChangeListener();
            card.setOnFocusChangeListener((v,on)->{
                if (previous != null) previous.onFocusChange(v,on);

                v.invalidate();
            });
            return card;
        }
        LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(Gravity.CENTER);tile.setPadding(dp(cover?6:9),dp(10),dp(cover?6:9),dp(8));focusStyle(tile,tag);
        boolean themedPicker = (posterStyle!=null || materialControls!=null) && tag.startsWith("picker:app:");
        if (!themedPicker) {
            android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();GradientDrawable active=shape(0xFFF1F4FA);active.setCornerRadius(dp(22));active.setStroke(dp(2),Color.WHITE);GradientDrawable idle=shape(0xCC334055);idle.setCornerRadius(dp(22));idle.setStroke(dp(1),0x33FFFFFF);states.addState(new int[]{android.R.attr.state_focused},active);states.addState(new int[]{android.R.attr.state_pressed},active);states.addState(new int[]{},idle);tile.setBackground(states);
        }
        ImageView icon=new ImageView(this);icon.setImageDrawable(cover?dockArtwork(app.icon):tv?new TvAppIcon(app.icon):app.icon);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);tile.addView(icon,new LinearLayout.LayoutParams(dp(cover?46:tv?70:58),dp(cover?46:tv?70:58)));
        TextView label=text(app.title,tv?16:14);label.setGravity(Gravity.CENTER);label.setSingleLine(!cover);label.setMaxLines(cover?2:1);label.setEllipsize(android.text.TextUtils.TruncateAt.END);label.setPadding(0,dp(8),0,0);tile.addView(label,new LinearLayout.LayoutParams(-1,-2));
        if (!themedPicker) {
            View.OnFocusChangeListener original=tile.getOnFocusChangeListener();
            tile.setOnFocusChangeListener((v,has)->{original.onFocusChange(v,has);label.setTextColor(has?0xFF172235:0xFFF2F7FB);});
        }
        tile.setContentDescription(app.title+(store.pins().contains(id)?"，常用应用":""));tile.setOnClickListener(v->launch(id));tile.setOnLongClickListener(v->{go("edit:"+id);return true;});return tile;
    }
    private void grid(LinearLayout content,java.util.List<String> ids){
        int cols=layout().columns(180,7);
        for(int start=0;start<ids.size();start+=cols){LinearLayout line=new LinearLayout(this);line.setClipChildren(false);java.util.List<View> row=new ArrayList<>();
            for(int i=0;i<cols;i++){int idx=start+i;View tile=idx<ids.size()?appTile(ids.get(idx),ids.get(idx)):new View(this);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(narrow()?130:154),1);lp.setMargins(dp(8),dp(10),dp(8),dp(10));line.addView(tile,lp);if(idx<ids.size())row.add(tile);}content.addView(line);focusRows.add(row);
        }
    }
    private View appTile(String id,String tag){
        AppCatalog.Entry app=find(id);
        LinearLayout tile=new LinearLayout(this);tile.setOrientation(LinearLayout.VERTICAL);tile.setGravity(Gravity.CENTER);tile.setPadding(dp(16),dp(12),dp(16),dp(12));focusStyle(tile,tag);
        ImageView icon=new ImageView(this);icon.setImageDrawable(app==null?getDrawable(android.R.drawable.ic_menu_help):app.icon);tile.addView(icon,new LinearLayout.LayoutParams(dp(64),dp(64)));
        TextView label=text(app==null?"应用已卸载":app.title,18);label.setGravity(Gravity.CENTER);label.setMaxLines(2);label.setEllipsize(android.text.TextUtils.TruncateAt.END);label.setPadding(0,dp(10),0,0);tile.addView(label,new LinearLayout.LayoutParams(-1,-2));
        tile.setContentDescription(app==null?"应用已卸载":app.title);tile.setOnClickListener(v->launch(id));tile.setOnLongClickListener(v->{go("edit:"+id);return true;});return tile;
    }
    private AppCatalog.Entry find(String id){for(AppCatalog.Entry app:tvPoster()?desktopApps:catalog.entries())if(app.id().equals(id))return app;return null;}
    private String label(String id){if(id.isEmpty())return "未设置";AppCatalog.Entry app=find(id);return app==null?"应用已卸载":app.title;}
    private void manage(LinearLayout rows){
        if(tvPoster()){tvManage(rows);return;}
        note(rows,"应用页长按图标也可整理。移除常用入口不会卸载应用。");row(rows,"添加应用","从已安装应用中选择",()->go("choose:add"));for(String id:store.pins())row(rows,label(id),"调整位置、更换或移除",()->go("edit:"+id));}
    private void edit(LinearLayout rows,String id){
        if (posterStyle == null) note(rows,label(id));
        else if(editorScene==null && minimalDetail==null){
            TextView appLabel=posterStyle.components.text(label(id),AmbientTokens.LABEL,AmbientTokens.TITLE_WEIGHT,posterStyle.palette.textPrimary);
            AppCatalog.Entry application=find(id);
            if (application!=null && application.icon!=null && application.icon.getConstantState()!=null) {
                android.graphics.drawable.Drawable artwork=application.icon.getConstantState().newDrawable().mutate();
                int iconSize=posterStyle.tokens.px(AmbientTokens.QUICK_ROW);
                artwork.setBounds(0,0,iconSize,iconSize);
                appLabel.setCompoundDrawablesRelative(artwork,null,null,null);
                appLabel.setCompoundDrawablePadding(posterStyle.tokens.px(AmbientTokens.PAD));
            }
            controlLabel(appLabel,false);
            rows.addView(appLabel);
            section(rows,"分类");
        }
        if(tvPoster() && find(id)!=null){
            if("home".equals(history.peek()) && !appsExpanded
                    && (MinimalCover.active(this) || !ScreenRoute.cover(this) && layout().width>=layout().height)){
                List<String> visible=movableApps(visibleDock());
                if(visible.size()>1 && visible.contains(id))
                    row(rows,"调整首页位置",desktopPrefs.locked()?"左右移动，确定后保存":"左右移动，确定后锁定首页顺序",()->beginDockMove(id));
                if(desktopPrefs.locked()){
                    row(rows,"解除首页锁定","恢复常用和最近使用顺序",()->dialog().setTitle("恢复自动排序？")
                            .setNegativeButton("取消",null).setPositiveButton("解锁",(d,i)->{
                                desktopPrefs.unlock();
                                onBackPressed();
                            }).show());
                }
            }
            if(folders.enabled() && tvDrawerIds().contains(id)){
                String group=folders.group(id);
                row(rows,group.isEmpty()?"加入文件夹":"移到其他文件夹","仅整理全部应用，首页位置不变",()->drawerTools().group(id));
                if(!group.isEmpty())row(rows,"移出文件夹",group,()->{
                    folders.assign(group,Collections.singletonList(id),new boolean[]{false});
                    refreshDrawerCards(id);
                });
            }
            row(rows,"修改显示名称","只改变悦伴内的名称",()->renameApp(id));
            row(rows,"自选图标","手机扫码后进入常用应用，选择图片",()->openPhonePairing());
            if(desktopPrefs.customIcon(id)||!desktopPrefs.alias(id).isEmpty())
                row(rows,"恢复名称和图标","使用应用原有的名称和图标",()->{desktopPrefs.reset(id);render();});
            row(rows,desktopPrefs.hidden(id)?"恢复显示":"从桌面隐藏","可在常用应用中恢复",()->toggleHidden(id));
        }
        if (id.startsWith("com.phoenix.read/")) {
            row(rows,"红果全屏适配","优先使用「全屏观看」。缺少入口时重开红果，启动后恢复比例",()->HongguoDisplay.start(this));
            boolean skip=HongguoAdSkip.enabled(this);
            row(rows,"红果广告自动跳过",skip?(PhoneRemoteAccessibility.connected!=null?"已开启":"已开启 · 等待遥控辅助服务连接"):"已关闭",()->{
                if(HongguoAdSkip.enabled(this)){
                    HongguoAdSkip.enable(this,false);
                    toast("已关闭红果广告自动跳过");
                    render();
                    return;
                }
                dialog().setTitle("开启红果广告自动跳过？")
                        .setMessage("悦伴遥控辅助服务会在本机识别红果广告，点击可用的跳过或关闭按钮，上滑切过明确的推荐流广告。解锁广告会等到完成提示。可随时在这里关闭。")
                        .setNegativeButton("取消",null)
                        .setPositiveButton("开启",(d,w)->{
                            HongguoAdSkip.enable(this,true);
                            toast(PhoneRemoteAccessibility.connected!=null?"已开启红果广告自动跳过":"请在无障碍设置中开启悦伴遥控辅助服务");
                            render();
                        }).show();
            });
        }
        if (PosterMediaSection.ENABLED) row(rows,store.media().contains(id)?"移出影音收藏":"加入影音收藏","影音应用由你选择",()->{store.media(id);render();});
        row(rows,store.games().contains(id)?"移出游戏库":"加入游戏库","游戏和模拟器由你选择",()->{store.game(id);render();});
        if (posterStyle != null) section(rows,"常用应用");
        if(!store.pins().contains(id)){
            row(rows,"加入常用应用","显示在应用页顶部",()->{store.toggle(id);render();});
            return;
        }
        row(rows,"向前移动","",()->{toast(store.move(id,-1) ? "已调整位置" : "已在第一位");});
        row(rows,"向后移动","",()->{toast(store.move(id,1) ? "已调整位置" : "已在最后一位");});
        row(rows,"移到第一位","",()->{toast(store.first(id) ? "已移到第一位" : "已在第一位");});
        row(rows,"更换应用","保留入口位置",()->go("choose:replace."+id));
        row(rows,"移出常用应用","仅移除入口",()->dialog().setTitle("移除这个常用入口？").setNegativeButton("取消",null).setPositiveButton("移除",(d,w)->{if(store.pins().contains(id))store.toggle(id);onBackPressed();}).show());
    }
    private void minimalPicker(String operation){
        MinimalPanels ui=minimalDetail;
        ui.detailHeader(body,"add".equals(operation)?"添加常用应用":"选择应用",this::onBackPressed,null);
        View back=body.findViewWithTag("button:‹ 返回");
        back.setTag("picker:back");
        focusRows.add(Collections.singletonList(back));
        List<String> matches=new ArrayList<>();
        List<String> pins=store.pins();
        for(AppCatalog.Entry app:catalog.entries()){
            if(!"add".equals(operation) || !pins.contains(app.id()))matches.add(app.id());
        }
        List<String> selected="game".equals(operation)?store.games():"media".equals(operation)?store.media():Collections.emptyList();
        MinimalGrid grid=new MinimalGrid(this,matches,id->{
            AppCatalog.Entry app=find(id);
            LinearLayout tile=dockIcon(app.title,app.icon,coverBanner(app),"picker:app:"+id);
            tile.setOnClickListener(v->selectPickerApp(operation,id));
            if(selected.contains(id)){
                ((TextView)tile.getChildAt(1)).setText("✓ "+app.title);
                tile.setContentDescription(app.title+"，已加入");
                tile.setSelected(true);
            }
            return tile;
        },focusRows);
        grid.setTag("picker:viewport");
        EditText search=grid.search(focusRows);
        search.setTag("picker:search");
        ui.type(search,15,MinimalPanels.WHITE);
        search.setPadding(ui.px(12),0,ui.px(12),0);
        body.addView(search,-1,ui.px(44));
        body.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
        if(matches.isEmpty())note(grid.grid,catalog.loading()?"正在加载应用…":"没有可选的应用");
    }
    private void renderAppPicker(String operation){
        if(minimalDetail!=null){minimalPicker(operation);return;}
        if(wideEditor){renderTvAppPicker(operation);return;}
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=button("‹ 返回",this::onBackPressed);back.setTag("picker:back");
        TextView title=text(operation.equals("add")?"添加常用应用":"选择应用",22);
        if(materialControls!=null)MaterialPopups.detailHeader(body,back,title);
        else {heading.addView(back);title.setPadding(dp(12),0,0,0);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));body.addView(heading);}
        focusRows.add(Arrays.asList(back));
        LinearLayout tools=new LinearLayout(this);tools.setPadding(0,dp(8),0,dp(8));java.util.List<View> toolFocus=new ArrayList<>();
        TextView search=button(pickerQuery.isEmpty()?"搜索应用":"搜索："+pickerQuery,this::searchPicker);search.setSingleLine(true);search.setEllipsize(android.text.TextUtils.TruncateAt.END);search.setTag("picker:search");tools.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));toolFocus.add(search);
        if(!pickerQuery.isEmpty()){TextView clear=button("清除",()->{pickerQuery="";pickerPage=0;focus.put(page,"picker:search");render();});clear.setTag("picker:clear");tools.addView(clear);toolFocus.add(clear);}
        body.addView(tools);focusRows.add(toolFocus);
        java.util.List<AppCatalog.Entry> matches=new ArrayList<>();String query=pickerQuery.trim().toLowerCase(Locale.ROOT);
        for(AppCatalog.Entry app:catalog.entries()){if(operation.equals("add")&&store.pins().contains(app.id()))continue;if(!query.isEmpty()&&!app.title.toLowerCase(Locale.ROOT).contains(query)&&!app.component.getPackageName().toLowerCase(Locale.ROOT).contains(query))continue;matches.add(app);}
        int columns=layout().columns(125,6);int rowCount=Math.max(1,Math.min(3,(layout().contentHeight-150)/130));
        if(coverDetail){
            tools.setPadding(0,0,0,cp(8));
            for(int i=0;i<tools.getChildCount();i++){
                TextView button=(TextView)tools.getChildAt(i);
                CoverPanelLayout.action(this,button,28);button.setSingleLine();button.setEllipsize(android.text.TextUtils.TruncateAt.END);
                button.getLayoutParams().height=cp(100);
                if(i>0)((LinearLayout.LayoutParams)button.getLayoutParams()).leftMargin=cp(8);
            }
            android.graphics.Rect safe=CoverPanelLayout.bounds(this);
            columns=Math.max(1,Math.min(4,(safe.width()-cp(36))/CoverPanelLayout.font(this,155)));
            rowCount=Math.max(1,Math.min(3,(safe.height()-cp(330))/cp(170)));
        }
        int size=columns*rowCount;
        int pages=Math.max(1,(matches.size()+size-1)/size);pickerPage=Math.max(0,Math.min(pickerPage,pages-1));
        ScrollView viewport=new ScrollView(this);viewport.setTag("picker:viewport");viewport.setFillViewport(true);LinearLayout grid=new LinearLayout(this);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(dp(3),dp(6),dp(3),dp(6));viewport.addView(grid);body.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
        if(coverDetail){
            grid.setGravity(Gravity.CENTER_VERTICAL);
            grid.setPadding(cp(2),cp(3),cp(2),cp(3));
        }
        if(matches.isEmpty())note(grid,catalog.loading()&&!catalog.loaded()?"正在读取应用…":!catalog.error().isEmpty()?catalog.error():query.isEmpty()?"没有可添加的应用":"没有找到应用，试试更短的名称");
        for(int start=pickerPage*size;start<Math.min(matches.size(),(pickerPage+1)*size);start+=columns){
            LinearLayout line=new LinearLayout(this);line.setClipChildren(false);java.util.List<View> row=new ArrayList<>();
            for(int col=0;col<columns;col++){
                int index=start+col;View tile;
                if(index<Math.min(matches.size(),(pickerPage+1)*size)){
                    AppCatalog.Entry app=matches.get(index);tile=appleTile(app.id(),"picker:app:"+app.id());tile.setOnClickListener(v->selectPickerApp(operation,app.id()));tile.setOnLongClickListener(null);tile.setLongClickable(false);
                    boolean selected=operation.equals("media")?store.media().contains(app.id()):operation.equals("game")&&store.games().contains(app.id());
                    tile.setSelected(selected);TextView label=(TextView)((LinearLayout)tile).getChildAt(1);label.setText((selected?"✓ ":"")+app.title);label.setSingleLine(false);label.setMaxLines(2);tile.setContentDescription(app.title+(selected?"，已加入":""));row.add(tile);
                }else tile=new View(this);
                if(coverDetail && tile instanceof LinearLayout){
                    LinearLayout cell=(LinearLayout)tile;
                    cell.setPadding(cp(4),cp(8),cp(4),cp(6));
                    View icon=cell.getChildAt(0);
                    icon.getLayoutParams().width=icon.getLayoutParams().height=cp(rowCount==1?100:84);
                    TextView caption=(TextView)cell.getChildAt(1);
                    CoverPanelLayout.type(this,caption,26);
                    caption.setPadding(0,cp(4),0,0);
                }
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,coverDetail?cp(rowCount==1?138:112)+CoverPanelLayout.font(this,68):dp(124),1);
                int gx=coverDetail?cp(4):dp(4),gy=coverDetail?cp(3):dp(3);
                lp.setMargins(gx,gy,gx,gy);line.addView(tile,lp);
            }grid.addView(line);focusRows.add(row);
        }
        LinearLayout footer=new LinearLayout(this);footer.setGravity(Gravity.CENTER_VERTICAL);footer.setPadding(0,dp(6),0,0);java.util.List<View> footerFocus=new ArrayList<>();
        TextView previous=button("上一页",()->{pickerPage--;focus.put(page,"picker:previous");render();});previous.setTag("picker:previous");previous.setEnabled(pickerPage>0);previous.setAlpha(pickerPage>0?1f:.35f);footer.addView(previous);if(previous.isEnabled())footerFocus.add(previous);
        TextView count=text((pickerPage+1)+" / "+pages+" 页 · "+matches.size()+" 个",13);count.setGravity(Gravity.CENTER);footer.addView(count,new LinearLayout.LayoutParams(0,-2,1));
        TextView next=button("下一页",()->{pickerPage++;focus.put(page,"picker:next");render();});next.setTag("picker:next");next.setEnabled(pickerPage+1<pages);next.setAlpha(next.isEnabled()?1f:.35f);footer.addView(next);if(next.isEnabled())footerFocus.add(next);body.addView(footer);if(!footerFocus.isEmpty())focusRows.add(footerFocus);
        if(coverDetail){
            footer.setPadding(0,cp(6),0,0);
            CoverPanelLayout.type(this,count,25);
            CoverPanelLayout.action(this,previous,27);CoverPanelLayout.action(this,next,27);
            previous.setGravity(Gravity.CENTER);next.setGravity(Gravity.CENTER);
        }
        String saved=focus.getOrDefault(page,"");View target=root.findViewWithTag(saved);if(target==null||!target.isEnabled()){String first=matches.isEmpty()?"picker:search":"picker:app:"+matches.get(pickerPage*size).id();focus.put(page,first);}
    }
    private void searchPicker(){
        EditText input=new EditText(this);input.setSingleLine(true);input.setText(pickerQuery);input.setSelectAllOnFocus(true);input.setHint("输入应用名称");
        AlertDialog search=dialog().setTitle("搜索应用").setView(input).setPositiveButton("搜索",(d,n)->{pickerQuery=input.getText().toString().trim();pickerPage=0;focus.remove(page);render();}).setNegativeButton("取消",null).create();
        input.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);input.setOnEditorActionListener((v,action,event)->{if(action==android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH){search.getButton(AlertDialog.BUTTON_POSITIVE).performClick();return true;}return false;});
        if(!TvSettingsPopup.enabled(this)){
            search.setOnShowListener(d->{
                SettingsUi.decorate(search);input.requestFocus();
                search.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            });
        }
        search.show();
    }
    private void selectPickerApp(String operation,String id){
        if(operation.equals("media")){
            if (!PosterMediaSection.ENABLED) return;
            if (!history.isEmpty() && PosterMediaSection.owns(history.peek())) {
                if (!store.media().contains(id)) store.media(id);
                onBackPressed();
            } else { store.media(id); render(); }
            return;
        }if(operation.equals("game")){store.game(id);render();return;}
        if(operation.startsWith("replace.")){store.replace(operation.substring(8),id);if(!history.isEmpty())history.pop();page="edit:"+id;render();return;}
        else if(!store.pins().contains(id))store.toggle(id);onBackPressed();
    }

    private void showWallpaperPanel() {
        SettingsUi.quickDialog(this,true).setTitle("壁纸与屏保")
                .setItems(new String[]{"壁纸", "固定图片壁纸", "系统屏保"}, (menu, index) -> {
                    switch (index) {
                        case 0: chooseVideoWallpaper(); break;
                        case 1: go("background"); break;
                        case 2: system(Settings.ACTION_DREAM_SETTINGS); break;
                    }
                })
                .setNegativeButton("返回", null).show();
    }

    private void chooseVideoWallpaper() {
        wallpapers.chooseVideo(page.equals("background:hub"));
    }

    private void onVideoWallpaperChanged(boolean resetPlayback) {
        if (resetPlayback) {
            stopAerial();
            aerialPreview = null;
            aerialPosition = 0;
        }
        render();
    }

    private void backgroundSettings(LinearLayout rows) {
        boolean hub = page.equals("background:hub");
        String count = store.pictures().size() + (hub ? " 张图片 · 选择、导入或删除" : " 张图片 · 选择或添加");
        row(rows, "固定图片", count, () -> go("gallery"));
        WallpaperMode quality = WallpaperMode.current(this);
        String description = hub
                ? (wallpapers.videoSelected() && store.reduceMotion() && quality!=WallpaperMode.STILL
                    ? "关闭「减少动态效果」后可播放视频" : "选择、本地导入或删除视频")
                : wallpapers.videoLabel();
        row(rows, "动态视频", description, this::chooseVideoWallpaper);
        row(rows, "动态壁纸模式", quality.label + " · " + quality.detail, wallpapers::chooseMode);
        row(rows, "扫码上传壁纸", "同一 Wi-Fi 上传图片、GIF 或视频", wallpapers::openUpload);
        if (!hub) row(rows, "系统屏保", "打开系统屏保设置", () -> system(Settings.ACTION_DREAM_SETTINGS));
    }

    private void gallery(LinearLayout rows) {
        if(wideEditor){tvGallery(rows);return;}
        row(rows, "使用内置背景", "云海初晴", () -> wallpapers.usePicture(""));
        View back=root.findViewWithTag("button:‹ 返回");
        if(back!=null)focusRows.add(java.util.Collections.singletonList(back));
        focusRows.add(java.util.Collections.singletonList(rows.getChildAt(rows.getChildCount()-1)));
        List<String> files = store.pictures();
        if (files.isEmpty()) note(rows, "还没有背景图片。");
        int columns=layout().width>layout().height && layout().width>=640?4:layout().width>=480?3:layout().width>=300?2:1;
        int gap=dp(8);
        for(int start=0;start<files.size();start+=columns){
            LinearLayout band=new LinearLayout(this);
            LinearLayout.LayoutParams bandSize=new LinearLayout.LayoutParams(-1,-2);
            bandSize.bottomMargin=gap;
            rows.addView(band,bandSize);
            List<View> choices=new java.util.ArrayList<>();
            focusRows.add(choices);
            for(int column=0;column<columns;column++){
                int i=start+column;
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,-2,1);
                if(column>0)size.setMarginStart(gap);
                if(i>=files.size()){band.addView(new Space(this),size);continue;}
                String path=files.get(i);
                boolean current=path.equals(store.background())&&!wallpapers.videoSelected();
                String label="图片 "+(i+1)+(current?" · 当前使用":"");
                LinearLayout tile=new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                focusStyle(tile,"wallpaper:picture:"+path);
                tile.setContentDescription(label+"，预览、使用与删除");
                tile.setOnClickListener(v->go("picture:"+path));
                tile.setPadding(gap,gap,gap,gap);
                ImageView photo=new ImageView(this){
                    @Override protected void onMeasure(int w,int h){
                        super.onMeasure(w,MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w)*9/16,MeasureSpec.EXACTLY));
                    }
                };
                photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
                photo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                photo.setBackground(shape(android.graphics.Color.TRANSPARENT));
                photo.setClipToOutline(true);
                tile.addView(photo,new LinearLayout.LayoutParams(-1,-2));
                TextView title=text(label,compact()?13:16);
                if(materialPalette!=null)title.setTextColor(materialPalette.text);
                title.setGravity(Gravity.CENTER);
                title.setPadding(0,gap,0,0);
                if(current)title.setTypeface(null,android.graphics.Typeface.BOLD);
                tile.addView(title,new LinearLayout.LayoutParams(-1,-2));
                band.addView(tile,size);
                choices.add(tile);
                images.thumbnail(path,photo,()->title.setText(label+" · 无法预览"));
            }
        }
        row(rows, "添加图片", "最多 8 张", wallpapers::pickPictures);
        focusRows.add(java.util.Collections.singletonList(rows.getChildAt(rows.getChildCount()-1)));
    }

    private void preview(LinearLayout rows, String path) {
        ImageView image = new ImageView(this);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("背景图片预览");
        int height = Math.max(dp(80), Math.min(layout().availableWidthPx * 9 / 16, layout().availableHeightPx / 2));
        rows.addView(image, new LinearLayout.LayoutParams(-1, height));
        loadImage(path, image);
        row(rows, "使用这张图片", "", () -> wallpapers.usePicture(path));
        row(rows, "删除图片", "仅删除悦伴内的副本", () -> wallpapers.confirmPictureRemoval(path, dialog()));
    }

    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);
        if(request==DesktopTransfer.EXPORT || request==DesktopTransfer.IMPORT){
            if(result==RESULT_OK)desktopTransfer().result(request,data==null?null:data.getData());
            return;
        }
        if(request==UpdateActivity.POPUP_INSTALL){
            UpdateCenter.status=result==RESULT_OK?"安装已完成":"安装已取消或未完成，当前版本可继续使用";
            return;
        }
        if (request == QUICK_PAIR) {
            returnToQuickPair=true;
            return;
        }
        if (request == QUICK_SUPPORT) {
            if (restoreSupportPanel != null) restoreSupportPanel.run();
            restoreSupportPanel = null;
            return;
        }
        if (request == PosterMediaSection.PICK_VIDEO || request == PosterMediaSection.PICK_FOLDER) {
            if (PosterMediaSection.ENABLED && result == RESULT_OK && data != null && data.getData() != null && posterTemplate()) {
                posterMedia().importResult(request, data);
            }
            return;
        }
        if (request == GameSection.PICK_ARTWORK) { gameSection().artworkResult(result,data); return; }
        if (request == GameSection.PICK_DIRECTORY) { gameSection().directoryResult(result, data); return; }
        if (request == GameSection.PICK_RULES) { gameSection().rulesResult(result, data); return; }
        if (request == GameSection.PICK_FILE) { gameSection().result(result, data); return; }
        wallpapers.handleResult(request, result, data);
    }
    private void paintBackground(String path){wallpaper.setScaleType("contain".equals(store.pictureFit(path))?ImageView.ScaleType.FIT_CENTER:ImageView.ScaleType.CENTER_CROP);if(path.isEmpty()){wallpaper.setImageResource(R.drawable.coast_dawn);if(store.theme()>0)wallpaper.setColorFilter(store.theme()==1?0x254A8470:0x30684B80,PorterDuff.Mode.SRC_ATOP);return;}wallpaper.clearColorFilter();loadImage(path,wallpaper);}
    private void loadImage(String path, ImageView view) {
        String key = controlImageKey(path);
        boolean sample = view == wallpaper && posterStyle != null && key.equals(controlWallpaperKey)
                && controlWallpapers.get(key) == null;
        images.load(path, view, sample ? bitmap -> {
            if (view == wallpaper && posterStyle != null && key.equals(controlWallpaperKey)) {
                cacheControlWallpaper(key, bitmap);
            }
        } : null);
    }

    private void showAudioPicker() {
        if (Build.VERSION.SDK_INT >= 35 && !hasAudioRoutePermission()) {
            requestPermissions(new String[]{android.Manifest.permission.BLUETOOTH_CONNECT,
                    android.Manifest.permission.BLUETOOTH_SCAN}, 7240);
            return;
        }
        openAudioRoutes();
    }

    private boolean hasAudioRoutePermission() {
        return checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(android.Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
    }

    private void openAudioRoutes() {
        // RoutingController.getTransferableRoutes is public from API 35.
        if (Build.VERSION.SDK_INT >= 30 && Build.VERSION.SDK_INT < 35) {
            system(Settings.ACTION_SOUND_SETTINGS);
            return;
        }
        if (Build.VERSION.SDK_INT >= 35) {
            if (settingsHub == null && materialPalette==null) {
                new PhoneAudioPicker(this).show();
                return;
            }
            PhoneAudioPicker picker;
            try {
                picker = new PhoneAudioPicker(this);
            } catch (RuntimeException unavailable) {
                // Some Android hosts expose no system routes during initialization.
                dialog().setTitle("声音输出").setMessage("暂时无法获取声音设备，请稍后重试或打开系统声音设置。")
                        .setPositiveButton("系统声音设置", (d, which) -> system(Settings.ACTION_SOUND_SETTINGS))
                        .setNegativeButton("取消", null).show();
                return;
            }
            picker.show();
        } else {
            new android.app.MediaRouteActionProvider(this).onPerformDefaultAction();
        }
    }
    private void audioOutput(LinearLayout rows){
        AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        row(rows,"媒体音量",audio.getStreamVolume(AudioManager.STREAM_MUSIC)+" / "+audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),()->chooseVolume(audio));
        row(rows,"静音",audio.isStreamMute(AudioManager.STREAM_MUSIC)?"已开启 · 点击恢复声音":"已关闭",()->toggleMediaMute(audio));
        row(rows,"声音输出","手机扬声器 · HDMI · 蓝牙",this::showAudioPicker);
    }

    private void quick(LinearLayout rows){row(rows,"连接手机遥控","在电视上显示二维码",this::openPhonePairing);row(rows,"播放声音输出","手机 · 电视 · 蓝牙",()->go("audio_output"));AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);TextView volume=text("媒体音量："+audio.getStreamVolume(AudioManager.STREAM_MUSIC),18);rows.addView(volume);SeekBar slider=new SeekBar(this);slider.setContentDescription("媒体音量");slider.setMax(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));slider.setProgress(audio.getStreamVolume(AudioManager.STREAM_MUSIC));slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar v,int value,boolean user){if(user)audio.setStreamVolume(AudioManager.STREAM_MUSIC,value,0);volume.setText("媒体音量："+value);}public void onStartTrackingTouch(SeekBar v){}public void onStopTrackingTouch(SeekBar v){}});bindControl(slider,(view,skin)->{
        SeekBar control=(SeekBar)view;
        android.content.res.ColorStateList tint=android.content.res.ColorStateList.valueOf(skin.ring);
        control.setProgressTintList(tint);control.setThumbTintList(tint);
    });rows.addView(slider,new LinearLayout.LayoutParams(-1,dp(48)));row(rows,"静音 / 恢复声音","",()->{audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,AudioManager.ADJUST_TOGGLE_MUTE,0);slider.setProgress(audio.getStreamVolume(AudioManager.STREAM_MUSIC));});row(rows,"无线网络","连接与管理 Wi-Fi",()->system(Settings.ACTION_WIFI_SETTINGS));row(rows,"蓝牙与遥控器","打开系统蓝牙设置",()->system(Settings.ACTION_BLUETOOTH_SETTINGS));}
    private DisplayChoice displayRows(){
        long connection=DisplaySession.connection(this);
        DisplayRoute route=DisplayRoute.read(this);
        Display display=route.details();
        boolean busy=CoverSession.mirroring();
        String unavailable=busy?"副屏遥控正在启动或使用中":"暂无可用独立输出";
        if(display!=null && display.getDisplayId()!=ScreenRoute.target(this)
                && DeviceCapabilities.canOpenHome(this,display)){
            android.util.DisplayMetrics size=new android.util.DisplayMetrics();
            display.getRealMetrics(size);
            int id=display.getDisplayId();
            String name="屏幕 "+id+" · "+size.widthPixels+" × "+size.heightPixels;
            boolean eligible=!busy && projected==null && route.confirmed() && route.id()==id
                    && route.television()!=null && route.local(ScreenRoute.target(this));
            String status=(display.getState()==Display.STATE_ON?"已点亮":"未点亮")
                    +" · "+(eligible?"打开独立悦伴":unavailable);
            return new DisplayChoice(connection,id,name,status,eligible);
        }
        return new DisplayChoice(connection,Display.INVALID_DISPLAY,null,
                busy?unavailable:"当前没有可用的独立输出目标",false);
    }
    private static final String CHECK_TV="请在电视上确认独立桌面";
    private static final String UNCONFIRMED="暂时无法确认独立输出";
    private boolean displayPageActive(){
        return "display".equals(page) && resumed && !isFinishing() && !isDestroyed()
                && projected==null && root!=null && root.isAttachedToWindow() && root.isShown()
                && root.getWindowVisibility()==View.VISIBLE && root.hasWindowFocus();
    }
    private void cancelDisplayReminder(){
        if(displayReminder!=null)handler.removeCallbacks(displayReminder);
        displayReminder=null;
    }
    // Visible content is only a hint for the user, never a session receipt.
    private boolean visibleTelevisionHome(int id){
        Activity owner=PhoneRemoteInput.televisionActivity(id,false);
        if(!(owner instanceof HomeActivity home) || home.projected!=null)return false;
        View decor=owner.getWindow().peekDecorView();
        return decor!=null && decor.isAttachedToWindow() && decor.isLaidOut() && decor.isShown()
                && decor.getWindowVisibility()==View.VISIBLE && decor.getDisplay()!=null
                && decor.getDisplay().isValid() && decor.getDisplay().getDisplayId()==id;
    }
    private void remindDisplay(DisplayChoice choice){
        // Do not call connection(), blocked() or request() here. They refresh the session.
        if(!displayPageActive() || !DisplaySession.sameConnection(choice.connection())
                || CoverSession.mirroring())return;
        DisplayRoute route=DisplayRoute.read(this);
        if(!route.confirmed() || route.id()!=choice.id())return;
        if(!visibleTelevisionHome(choice.id()))toast(UNCONFIRMED);
    }
    private void openIndependentHome(DisplayChoice choice){
        if(!displayPageActive() || choice!=renderedDisplayRows)return;
        if(!choice.available()){toast(choice.status());return;}
        if(!choice.equals(displayRows())){
            toast(CoverSession.mirroring()?"副屏遥控正在启动或使用中":UNCONFIRMED);
            return;
        }
        int id=choice.id();
        if(submittedDisplayConnection==choice.connection()){
            toast("请求已提交，请等待");
            return;
        }
        // The explicit request clears the exit stamp before the launch policy runs.
        // Reject stale/unsafe actions here, including playback and a covered local window.
        PowerManager power=getSystemService(PowerManager.class);
        AudioManager audio=getSystemService(AudioManager.class);
        Display target=getSystemService(DisplayManager.class).getDisplay(id);
        if(isInMultiWindowMode() || CoverExtension.locked(this) || power==null || !power.isInteractive()
                || audio==null || audio.isMusicActive() || target==null || !target.isValid()
                || target.getState()!=Display.STATE_ON || !DeviceCapabilities.canOpenHome(this,target)){
            toast(UNCONFIRMED);
            return;
        }
        if(visibleTelevisionHome(id)){toast(CHECK_TV);return;}
        if(PhoneRemoteInput.televisionActivity(id,true)!=null || PhoneRemoteInput.televisionActivity(id,false)!=null
                || (DisplaySession.blocked(this,id) && !DisplaySession.explicitExit(id))
                || !DisplaySession.sameConnection(choice.connection())){
            toast(UNCONFIRMED);
            return;
        }
        if(!ScreenRoute.openTelevisionHome(this,target)){toast(UNCONFIRMED);return;}
        submittedDisplayConnection=choice.connection();
        toast(CHECK_TV);
        cancelDisplayReminder();
        displayReminder=()->remindDisplay(choice);
        handler.postDelayed(displayReminder,1800);
    }
    private void displaySettings(LinearLayout rows){
        row(rows,"屏幕适配","界面大小与边缘留白",()->ScreenSettingsActivity.open(this));
        row(rows,"悦伴界面方向",orientationLabel()+" · 调整悦伴首页显示方向",this::chooseHomeOrientation);
        row(rows,"镜像画面","调整外接屏幕的镜像比例",()->openMirrorPicture(true));
        note(rows,"当前页面位于屏幕 "+displays.current()+"。镜像画面由系统输出。");
        DisplayChoice choice=renderedDisplayRows=displayRows();
        if(choice.title()==null)note(rows,choice.status());
        else row(rows,choice.title(),choice.status(),()->openIndependentHome(choice));
        row(rows,"无线网络","连接与管理 Wi-Fi",()->system(Settings.ACTION_WIFI_SETTINGS));
        row(rows,"系统设置","更多设备选项",()->system(Settings.ACTION_SETTINGS));
    }
    private void launch(String id){
        if(projected!=null){toast("当前 HDMI 仅支持显示悦伴，系统不允许在电视上打开其他应用");return;}
        AppCatalog.Entry app=find(id);
        if(app==null){toast("应用已卸载，可更换或移除入口");go("edit:"+id);return;}
        try{
            if(!launchApplication(app,ScreenRoute.target(this)))return;
        }catch(Exception e){
            dialog().setTitle("当前屏幕无法打开此应用").setMessage("可以尝试让系统选择可用屏幕。")
                    .setNegativeButton("取消",null).setPositiveButton("尝试打开",(d,w)->{
                        try{startActivity(UnifiedAppLaunch.intent(app.component));store.recordLaunch(app,catalog.entries());}
                        catch(Exception ignored){toast("无法打开，请重新选择应用");}
                    }).show();
            return;
        }
        CoverHost.desktopSubmitted(this);
        try{store.recordLaunch(app,catalog.entries());}
        catch(RuntimeException unavailable){android.util.Log.w("YuebanHome","Cannot update launch history",unavailable);}
    }
    // The cover has its own catalog and records history only after the foreground check.
    boolean launchApplication(AppCatalog.Entry app,int display){
        if(projected!=null || isFinishing() || isDestroyed() || display<0)return false;
        boolean submitted=displays.launchApp(app.component,display);
        if(submitted && display==Display.DEFAULT_DISPLAY)CoverSession.leavingHome(this);
        return submitted;
    }
    private void system(String action){if(page.startsWith("settings")){try{startActivity(new Intent(action));}catch(Exception e){toast("此设备暂不支持该入口");}return;}try{displays.launch(new Intent(action),displays.current());}catch(Exception e){try{startActivity(new Intent(action));toast("系统设置可能显示在主屏");}catch(Exception ignored){toast("此设备暂不支持该入口");}}}
    private AlertDialog.Builder dialog(){return SettingsUi.posterDialog(this, false, posterStyle);}
    private void toast(String message){Toast.makeText(this,message,Toast.LENGTH_SHORT).show();}


    // 电视海报 · R9
    private TvSettingsScene editorScene;
    private boolean wideEditor;
    private boolean gridEditor(){
        return basePage().equals("gallery") || basePage().equals("choose") || page.equals("controls");
    }
    private void buildWideEditor(){
        body.setTag("tv:editor:"+basePage());
        if(Build.VERSION.SDK_INT>=28)body.setAccessibilityPaneTitle(title());
        if(gridEditor()){
            body.setBackground(TvSettingsScene.backdrop(this));
            float u=Math.min(layout().availableWidthPx/1920f,layout().availableHeightPx/1080f);
            int edge=Math.round(120*u);
            body.setPadding(edge,Math.round(68*u),edge,Math.round(56*u));
            return;
        }
        String parent=page.startsWith("edit:")?"常用应用":basePage().equals("picture")?"我的背景图片":
                basePage().equals("background")?"壁纸与外观":"首页与应用";
        editorScene=new TvSettingsScene(this,body,parent,this::onBackPressed);
        editorScene.heading(basePage().equals("edit")?label(argument()):title());
    }
    private void buildWideRows(){
        TvSettingsScene scene=editorScene;
        LinearLayout rows=scene.scroll();
        switch(basePage()){
            case "columns":columnEditor(rows);break;
            case "manage":manage(rows);break;
            case "edit":edit(rows,argument());break;
            case "background":backgroundSettings(rows);break;
            case "picture":
                scene.art.setScaleType(ImageView.ScaleType.FIT_CENTER);
                scene.art.setImageDrawable(null);loadImage(argument(),scene.art);
                row(rows,"使用这张图片","设为首页壁纸",()->wallpapers.usePicture(argument()));
                row(rows,"删除图片","仅删除悦伴内的副本",()->wallpapers.confirmPictureRemoval(argument(),dialog()));
                break;
            default:throw new IllegalStateException(page);
        }
        scene.finish(rows);restoreFocus();
    }
    private void editorRow(LinearLayout rows,String name,String subtitle,Runnable action){
        TvSettingsScene scene=editorScene;
        String[] parts=subtitle.split(" *· *",2);
        String state=parts.length==2 && parts[0].length()<13?parts[0]:"";
        String hint=state.isEmpty()?subtitle:parts[1];
        String id=basePage();
        LinearLayout line=scene.row(name,state,-1,true);
        line.setTag("row:"+name);
        line.setOnClickListener(v->{focus.put(page,String.valueOf(v.getTag()));action.run();});
        line.setOnFocusChangeListener((v,on)->{
            scene.paint(v,on);
            if(on){
                focus.put(page,String.valueOf(v.getTag()));
                scene.show(id.equals("background")||id.equals("picture")?1:0,id,name,hint);
            }
        });
        scene.append(rows,line,name.equals("扫码上传壁纸")||name.startsWith("恢复为")||
                (name.equals("添加栏目")&&rows.getChildCount()>0));
        if(rows.getChildCount()==1)scene.show(id.equals("background")||id.equals("picture")?1:0,id,name,hint);
    }
    // Our own Quick Controls dialog takes focus while the desktop stays visible.
    private Dialog trafficQuick;
    boolean canSampleTraffic(View meter){
        return resumed && (meter.hasWindowFocus() || (trafficQuick!=null && trafficQuick.isShowing()));
    }
    private void updateTraffic(){
        if(root==null)return;
        TrafficIndicator meter=root.findViewWithTag("top:traffic");
        if(meter!=null)meter.update();
    }
    TrafficIndicator trafficIndicator(int color){
        return new TrafficIndicator(this,worker,color);
    }

    private View currentTopTab(){
        View selected=root.findViewWithTag("nav:"+navigationSelection());
        return selected!=null || !tvPoster()?selected:root.findViewWithTag("nav:settings");
    }

    private void columnEditor(LinearLayout rows){
        NavigationPreferences prefs=navigationPreferences();
        List<String> ids=prefs.pages();
        List<String> titles=new ArrayList<>();
        for(String id:ids)titles.add(prefs.displayName(id));
        if(editorScene==null)note(rows,android.text.TextUtils.join("   ›   ",titles));
        for(String id:ids){
            row(rows,prefs.displayName(id),(id.equals(prefs.startup())?"启动页  ·  ":"")+"确定编辑，左右移动栏目",()->editNavigation(id));
            View v=rows.getChildAt(rows.getChildCount()-1);
            v.setTag("column:"+id);
            horizontalMove(v,titles,ids.indexOf(id),delta->{
                if(!prefs.pages().equals(ids)){toast("栏目已变化，请重新调整");render();return;}
                int to=ids.indexOf(id)+delta;
                if(to<0||to>=ids.size())return;
                prefs.move(id,delta);focus.put(page,"column:"+id);render();
            });
        }
        row(rows,"添加栏目","选择要在首页显示的内容",this::addNavigation);
        row(rows,"恢复为仅应用首页","保留应用与内容数据",()->dialog().setTitle("恢复为仅应用首页？")
            .setPositiveButton("恢复",(d,i)->{prefs.reset();render();}).setNegativeButton("取消",null).show());
    }
    private void horizontalMove(View row,List<String> titles,int index,java.util.function.IntConsumer change){
        if(titles.size()<2)return;
        row.setOnKeyListener((v,key,e)->{
            if(key!=KeyEvent.KEYCODE_DPAD_LEFT&&key!=KeyEvent.KEYCODE_DPAD_RIGHT)return false;
            if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0&&shortPanel==null){
                TvSettingsSheet panel=new TvSettingsSheet(this,"移动 "+titles.get(index));
                panel.order(titles,index,key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1,change);
                shortPanel=panel;
                panel.open(changed->shortPanel=null);
            }
            return true;
        });
    }
    private void showTvQuickPanel(String target) {
        CoverTv tv=projected;
        if(tv!=null && (!tv.isShowing() || !tv.getDisplay().isValid() || tv.quickRoot()!=null))return;
        View origin=getCurrentFocus();
        String column=tvFocusColumn()?page:null;
        String originTag=column!=null && origin!=null && origin.getTag() instanceof String
                ? (String)origin.getTag() : null;
        if(originTag!=null)focus.put(column,originTag);
        AmbientControlGlass.Skin skin = controlGlass();
        Dialog dialog=tv==null?new Dialog(this):tv.createQuick();
        HomeQuickPanel.Host callbacks=new HomeQuickPanel.Host(){
            @Override public FrameLayout currentRoot(){ return root; }
            @Override public TextView label(String value,int size){ return text(value,size); }
            @Override public TextView backButton(Runnable close){ return button("‹ 返回",close); }
            @Override public void bindEditor(View tile){
                bindTvEditor(tile,v->{dialog.dismiss();go("controls");return true;});
            }
            @Override public void activate(Action item){
                openQuickAction(item);
            }
            @Override public void shown(){
                trafficQuick=dialog;
                updateTraffic();
            }
            @Override public void release(){
                if(trafficQuick==dialog){trafficQuick=null;updateTraffic();}
            }
            @Override public void restore(FrameLayout quickHome,View host){
                if(tv!=null){
                    tv.quickClosed(dialog);
                    if(projected!=tv || !resumed || tv.quickRoot()!=null)return;
                    if(column!=null){
                        restoreColumnOrigin(column,originTag);
                        return;
                    }
                    if(origin!=null && origin.isShown() && origin.getRootView()==host
                            && getCurrentFocus()==null)origin.requestFocus();
                    return;
                }
                if(column!=null){
                    if(projected==null && trafficQuick==null)restoreColumnOrigin(column,originTag);
                    return;
                }
                if(root!=quickHome)return;
                // Menu can be opened from any app card, not only the settings button.
                View anchor = origin!=null && origin.isAttachedToWindow() && origin.isShown()
                        ? origin : root.findViewWithTag("nav:settings");
                if(anchor==null || !anchor.isAttachedToWindow())return;
                if(!anchor.isInTouchMode())anchor.requestFocus();
            }
        };
        new HomeQuickPanel(this,callbacks,posterStyle,skin)
                .show(dialog,tv,desktopPrefs,posterMotion,motionTime(),target);
    }

    private void restoreColumnOrigin(String column,String tag){
        if(!resumed || root==null || !column.equals(page) || !tvFocusColumn() || tag==null)return;
        // The catalog or host list can be rebuilt while the panel is open.
        View item=root.findViewWithTag(tag);
        if(item==getCurrentFocus() && item!=null)return;
        if(item==null || !item.isShown() || !item.isEnabled() || !item.isFocusable()){
            if(getCurrentFocus()!=null)return;
            item=currentTopTab();
        }
        if(item==null)return;
        if(projected!=null){CoverTv.keepFocus(item);item.requestFocus();}
        else item.requestFocusFromTouch();
    }

    private void openQuickAction(Action item){
        switch(item){
            case WIFI: system(Settings.ACTION_WIFI_SETTINGS); break;
            case BT: system(Settings.ACTION_BLUETOOTH_SETTINGS); break;
            case SOUND: showAudioPicker(); break;
            case WALL: showWallpaperPanel(); break;
            case PAIR: openPhonePairing(posterStyle!=null); break;
            case HOME: chooseDefaultHome(); break;
            case SYSTEM: system(Settings.ACTION_SETTINGS); break;
            case APPEARANCE: go("appearance"); break;
            case DIRECTION: chooseHomeOrientation(); break;
            case MIRROR: openMirrorPicture(); break;
            case VOLUME: chooseVolume(getSystemService(AudioManager.class)); break;
            case STORAGE: system(Settings.ACTION_INTERNAL_STORAGE_SETTINGS); break;
            case SUPPORT: openSupport(); break;
            case ABOUT:
                // A Presentation owns the TV hierarchy while activity dialogs stay on the cover.
                if(projected!=null)go("about");else showQuickAbout();
                break;
            case ORGANIZE: go("manage"); break;
            case CONNECTIONS: go("connections"); break;
            case SETTINGS:
                if(tvFocusColumn())TvPosterSettings.beginFromHome(settingsState);
                if(posterStyle!=null){
                    settingsState.putString("quick.origin",page);
                    settingsState.putInt("quick.depth",history.size()+1);
                    settingsState.putBoolean("hub.content",false);
                }
                go("settings");
                break;
            default: throw new AssertionError(item);
        }
    }

    private static final String[] TV_INFO_KEYS = {"greeting","time","date","lunar","weather","memory","storage",TrafficIndicator.KEY};
    private static final String[] TV_INFO_LABELS = {"分时问候","时间","日期和星期","农历","天气","剩余运存","剩余存储","顶部实时网速（上传和下载）"};
    // A drag must not swap page/history, request weather or start network discovery.
    // Build a second, non-interactive set of native views from the displayed data.
    private MinimalCover minimalPreview(String id){
        MinimalCover preview=new MinimalCover(this);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.copyInsets((MinimalCover)body);
        preview.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        LinearLayout bar=new LinearLayout(this);
        bar.setTag("topNavigationBar");
        preview.addView(bar);
        if("library".equals(id))minimalLibrary(preview,true);
        if("home".equals(id)){
            new HomeOverview(preview,true,info(),size->text("",size),()->info().getString("forecast",""));
            preview.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
            int count=desktopPrefs.count();
            HomeAppDock dock=new HomeAppDock(this,true,count,false,true,null);
            dock.fill(visibleDock(),count,desktopPrefs.locked(),key->{
                AppCatalog.Entry entry=find(key);
                return entry==null || hiddenOnDesktop(key)?null:previewTile(entry,true);
            },()->dockIcon("全部应用",getDrawable(android.R.drawable.ic_dialog_dialer),null,"apps:open"));
            dock.appendTo(preview,new ArrayList<>(),false,null,null,null);
        }
        return preview;
    }

    List<AppCatalog.Entry> minimalGameApps(){
        List<AppCatalog.Entry> shown=new ArrayList<>();
        java.util.Set<String> ids=new java.util.HashSet<>(drawerIds());
        for(AppCatalog.Entry entry:catalog.entries())if(ids.contains(entry.id()))shown.add(entry);
        return shown;
    }

    private View previewTile(AppCatalog.Entry entry,boolean home){
        int shape=home?desktopPrefs.shape():0;
        HomeDockTile tile=new HomeDockTile(this,dp(shape==2?512:14),home,Color.WHITE,()->true);
        tile.setFocusable(true); // lets HomeAppDock retain occupied slots
        android.graphics.drawable.Drawable art=entry.icon!=null?entry.icon:entry.banner;
        if(art!=null && art.getConstantState()!=null)art=art.getConstantState().newDrawable(getResources());
        tile.addFace(art,coverBanner(entry),shape,true,dp(32),0xF0242830);
        tile.addCaption(text(entry.title,12),false,0,0);
        return tile;
    }

    private void minimalLibrary(MinimalCover host,boolean preview){
        List<List<View>> rows=preview?new ArrayList<>():focusRows;
        List<View> pins=new ArrayList<>();
        for(String id:dockOrder(false)){
            if(pins.size()==3)break;
            AppCatalog.Entry app=find(id);
            if(app==null)continue;
            if(preview){pins.add(previewTile(app,false));continue;}
            LinearLayout tile=dockIcon(app.title,app.icon,coverBanner(app),"apps:pin:"+id);
            tile.setOnClickListener(v->launch(id));
            bindTvEditor(tile,v->{go("edit:"+id);return true;});
            pins.add(tile);
        }
        TextView all=button("全部应用 ›",()->expandApps("apps:open"));
        focusStyle(all,"apps:open");
        pins.add(all);
        rows.add(pins);
        List<String> ids=drawerCards();
        // Only the visible part of a neighbouring page is needed during a drag.
        if(preview)ids=ids.subList(0,Math.min(ids.size(),16));
        MinimalGrid grid=new MinimalGrid(this,ids,id->{
            if(preview && find(id)!=null)return previewTile(find(id),false);
            return appleTile(id,"library:all:"+id);
        },rows);
        grid.shelf(pins);
        grid.setTag("browse:viewport");
        if(!preview)browseScroll=grid;
        if(ids.isEmpty())note(grid.grid,catalog.loading()?"正在加载应用…":"暂无可显示的应用");
        host.addView(grid,new LinearLayout.LayoutParams(-1,0,1));
    }

    private void tvPosterApplications() {
        topNavigation();
        TextView heading = posterStyle.channelVisible() ? posterStyle.components.channelTitle("应用")
                : posterStyle.components.text("应用", AmbientTokens.SECTION, AmbientTokens.TITLE_WEIGHT, posterStyle.browseInk());
        if(body instanceof MinimalCover){
            minimalLibrary((MinimalCover)body,false);
            return;
        }
        body.addView(heading);
        ScrollView viewport = new ScrollView(this);
        viewport.setTag("browse:viewport");
        // Keep the original grid width, but let the first and last focus rings use
        // the existing horizontal inset. The viewport still clips vertical scrolling.
        int side = body.getPaddingLeft();
        body.setClipToPadding(false);
        viewport.setClipToPadding(false);
        viewport.setVerticalScrollBarEnabled(false);
        browseScroll = viewport;
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setClipChildren(false);
        content.setPadding(side, 0, side, 0);
        content.setClipToPadding(false);
        viewport.addView(content, new ScrollView.LayoutParams(-1, -2));
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(-1, 0, 1);
        bounds.setMargins(-side, 0, -side, 0);
        body.addView(viewport, bounds);
        section(content, "常用应用");
        LinkedHashSet<String> common = new LinkedHashSet<>(available(store.pins()));
        common.addAll(coverMediaIds());
        for (AppCatalog.Entry app : desktopApps) common.add(app.id());
        common.removeAll(desktopPrefs.hidden());
        int columns = Math.min(AmbientTokens.COLUMNS,layout().appColumns());
        List<View> row = new ArrayList<>();
        LinearLayout tray = new LinearLayout(this);
        tray.setClipChildren(false);
        for (String id : common) {
            if (row.size() >= Math.max(0, columns - 1)) break;
            AppCatalog.Entry app = find(id);
            LinearLayout tile = dockIcon(app.title, app.icon, coverBanner(app), "apps:pin:" + id);
            tile.setOnClickListener(v -> launch(id));
            bindTvEditor(tile,v -> { go("edit:" + id); return true; });
            boolean cover = ScreenRoute.cover(this);
            HomeAppDock.addEntry(tray, row, tile, cover, !cover && !AppleTvStyle.portrait(this));
        }
        TextView all = button("▦  全部应用 ›", () -> expandApps("apps:open"));
        focusStyle(all,"apps:open");
        if (posterStyle.channelVisible()) AmbientImmersive.action(posterStyle, all, true);
        LinearLayout.LayoutParams more = new LinearLayout.LayoutParams(0,-2,1);
        more.gravity = Gravity.CENTER_VERTICAL;
        tray.addView(all,more);
        row.add(all);
        tray.setWeightSum(columns);
        content.addView(tray);
        focusRows.add(row);
        section(content, "全部应用");
        List<String> ids = drawerCards();
        if (ids.isEmpty()) note(content, catalog.loading() ? "正在加载应用…" : "暂无可显示的应用");
        appleGrid(content, ids, "library:all:", columns);
    }

    private List<String> dockOrder(boolean overview) {
        LinkedHashSet<String> ids=new LinkedHashSet<>(available(store.pins()));
        if(overview)ids.addAll(available(store.recent()));
        ids.addAll(coverMediaIds());
        for(AppCatalog.Entry app:desktopApps)ids.add(app.id());
        ids.removeAll(desktopPrefs.hidden());
        return new ArrayList<>(ids);
    }

    private List<String> visibleDock(){
        List<String> order=desktopPrefs.locked()?desktopPrefs.slots():dockOrder(true);
        return new ArrayList<>(order.subList(0,Math.min(desktopPrefs.count(),order.size())));
    }

    private List<String> movableApps(List<String> slots){
        List<String> visible=new ArrayList<>(slots);
        visible.removeIf(key->hiddenOnDesktop(key) || find(key)==null);
        return visible;
    }

    private void beginDockMove(String id){
        List<String> slots=visibleDock(),visible=movableApps(slots);
        if(!"home".equals(history.peek()) || !visible.contains(id) || visible.size()<2)return;
        dockMove=new TvDockMove(id,slots,visible,desktopPrefs.locked());
        focus.put("home","apps:pin:"+id);
        confirmedTab=null;
        page=history.pop();
        render();
    }

    private void finishDockMove(boolean confirm){
        TvDockMove draft=dockMove;
        dockMove=null;
        if(confirm && !draft.order.equals(draft.original)){
            List<String> slots=visibleDock();
            if(!draft.valid(slots,movableApps(slots),desktopPrefs.locked())){
                toast("应用列表已变化，请重新调整");
            }else if(draft.locked){
                desktopPrefs.reorder(draft.order);
                toast("已保存首页位置");
            }else{
                desktopPrefs.lock(draft.order);
                toast("已锁定首页位置，长按图标可解锁");
            }
        }
        focus.put("home","apps:pin:"+draft.id);
        render();
    }

    private boolean handleDockMove(KeyEvent event){
        int key=RemoteKeys.normalize(event.getKeyCode(),false);
        boolean down=event.getAction()==KeyEvent.ACTION_DOWN;
        switch(key){
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if(down)dockMove.move(key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_BACK:
                if(event.getAction()==KeyEvent.ACTION_UP && !event.isCanceled())
                    finishDockMove(key==KeyEvent.KEYCODE_DPAD_CENTER);
                return true;
            case KeyEvent.KEYCODE_MENU:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:return true;
            default:return false;
        }
    }

    private void addTvAppDock() {
        boolean overview=page.equals("home");
        boolean landscape=overview && (body instanceof MinimalCover || layout().width>=layout().height && !ScreenRoute.cover(this));
        boolean locked=landscape && desktopPrefs.locked();
        List<String> ids=locked ? desktopPrefs.slots() : dockOrder(overview);
        int count=landscape ? desktopPrefs.count() : 6;
        if(dockMove!=null){
            List<String> slots=ids.subList(0,Math.min(count,ids.size()));
            if(!landscape || !dockMove.valid(slots,movableApps(slots),locked)){
                dockMove=null;
            }else ids=dockMove.order;
        }
        int columns=overview ? count : Math.max(1,layout().columns(86,6)-1)+1;
        if(overview && !(body instanceof MinimalCover) && layout().width<layout().height && layout().columns(86,6)<count)columns=count/2;
        int appLimit=overview ? count : columns-1;
        boolean cover = ScreenRoute.cover(this);
        AmbientStyle style = styledPosterPage() || (posterStyle != null && posterStyle.customized)
                ? posterStyle : null;
        HomeAppDock dock = new HomeAppDock(this, overview, columns, cover, !cover && !AppleTvStyle.portrait(this), style);
        dock.fill(ids, appLimit, locked, id -> {
            AppCatalog.Entry app = find(id);
            if (app == null || hiddenOnDesktop(id)) return null;
            LinearLayout tile = dockIcon(app.title, app.icon != null ? app.icon : app.banner,
                    coverBanner(app), "apps:pin:" + id);
            tile.setOnClickListener(v -> launch(id));
            bindTvEditor(tile, v -> { go("edit:" + id); return true; });
            return tile;
        }, () -> {
            LinearLayout all = dockIcon(cover ? "我的应用" : "全部应用",
                    getDrawable(android.R.drawable.ic_dialog_dialer), null, "apps:open");
            all.setOnClickListener(v -> expandApps("apps:open"));
            return all;
        });
        boolean spacer = !(body instanceof MinimalCover) && dockMove == null && (homeOverview == null || narrow()
                || !shortInnerOverview() || !homeOverview.detailsVisible());
        TextView hint = null;
        if (dockMove != null) {
            hint = text("", 15);
            hint.setBackground(shape(0xe31a2536));
        }
        dock.appendTo(body, focusRows, spacer, dockMove, hint, v -> {
            if (dockMove != null && v.isFocusable()) finishDockMove(true);
        });
        if(dockMove!=null && body instanceof MinimalCover){
            ((MinimalCover)body).moveControls(hint, dockMove, this::finishDockMove);
        }
    }

    private android.graphics.drawable.Drawable tvCoverBanner(AppCatalog.Entry app) {
        android.graphics.drawable.Drawable art = app.banner != null ? app.banner : app.cardIcon;
        return art == null ? null : PosterTvIcon.banner(art);
    }

    private LinearLayout tvDockIcon(String label,android.graphics.drawable.Drawable artwork,android.graphics.drawable.Drawable banner,String tag){
        boolean channelTile = posterStyle != null && posterStyle.channelVisible() && page.equals("library")
                && (tag.startsWith("apps:pin:") || tag.startsWith("library:all:"));
        boolean midnightShortcut = tag.startsWith("apps:pin:") && midnightHomeDock();
        final boolean homeCard=page.equals("home") && tag.startsWith("apps:pin:") && !ScreenRoute.cover(this)
                && (body instanceof MinimalCover || layout().width>=layout().height);
        final int faceShape=homeCard ? desktopPrefs.shape() : 0;
        final int corner=faceShape==2 ? dp(512) : dp(faceShape==1?18:14);
        final boolean glassFace=tag.startsWith("apps:all:") && immersiveApps();
        int ring = (channelTile || midnightShortcut) ? posterStyle.palette.focusRing
                : posterStyle != null && (styledPosterPage() || posterStyle.customized)
                ? posterStyle.palette.focusEdge : GlassMenu.OUTLINE;
        boolean drawerCard = tag.startsWith("apps:all:");
        HomeDockTile tile = new HomeDockTile(this, corner, homeCard, ring,
                () -> appsExpanded && !drawerCard);
        if (drawerCard) {
            bindControl(tile, (view, skin) -> {
                tile.ring(skin.ring);
                if (glassFace && Build.VERSION.SDK_INT >= 28)
                    tile.shadow(appPx(AmbientTokens.SHADOW), appPx(AmbientTokens.LIFT));
            });
        }
        focusStyle(tile,tag);
        if(!(body instanceof MinimalCover))tile.setBackground(shape(0xEC242830));
        tile.setContentDescription(label);
        boolean cover = ScreenRoute.cover(this);
        int size = dp(cover ? 38 : layout().contentWidth < 430 ? 32 : 40);
        int surface = styledPosterPage() ? posterStyle.palette.surface : 0xF0242830;
        FrameLayout face = tile.addFace(artwork, banner, faceShape, !cover || drawerCard, size, surface);
        if (drawerCard) bindControl(face, (view, skin) -> view.setBackground(skin.inset(dp(14))));
        TextView name = text(label, homeCard ? 13 : 12);
        if (drawerCard) controlLabel(name, false);
        tile.addCaption(name, cover, glassFace ? appPx(AmbientTokens.APP_LABEL) : 0,
                glassFace ? appPx(AmbientTokens.APP_CAPTION) : 0);
        return tile;
    }

    private java.util.List<String> tvDrawerIds() {
        java.util.Set<String> selected = getSharedPreferences("poster_tv_drawer", MODE_PRIVATE).getStringSet("packages", null);
        java.util.List<String> ids = new ArrayList<>();
        for (AppCatalog.Entry app : catalog.entries()) {
            if (!hiddenOnDesktop(app.id()) && (selected == null || selected.contains(app.component.getPackageName()))) ids.add(app.id());
        }
        return ids;
    }

    private void saveDrawerSelection(List<AppCatalog.Entry> entries, Set<String> selected) {
        // Keep legacy selection until an explicit save. Future installs are visible by default.
        Set<String> hidden=desktopPrefs.hidden();
        for(AppCatalog.Entry app:entries){
            if(selected.contains(app.component.getPackageName()))hidden.remove(app.id());
            else hidden.add(app.id());
        }
        desktopPrefs.hidden(hidden);
        getSharedPreferences("poster_tv_drawer",MODE_PRIVATE).edit().remove("packages").apply();
    }

    private void editTvDrawerApps() {
        java.util.List<AppCatalog.Entry> entries = new ArrayList<>(desktopApps);
        android.content.SharedPreferences prefs = getSharedPreferences("poster_tv_drawer", MODE_PRIVATE);
        java.util.Set<String> saved = prefs.getStringSet("packages", null);
        java.util.Set<String> selected = new java.util.HashSet<>();
        if (saved == null) {
            for (AppCatalog.Entry app : entries) selected.add(app.component.getPackageName());
        } else selected.addAll(saved);
        String[] names = new String[entries.size()];
        boolean[] checked = new boolean[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            AppCatalog.Entry app = entries.get(i);
            names[i] = app.title;
            if(desktopPrefs.hidden(app.id()))selected.remove(app.component.getPackageName());
            checked[i] = selected.contains(app.component.getPackageName());
        }
        SettingsUi.posterDialog(this, true, posterStyle).setTitle("选择显示的应用")
                .setMultiChoiceItems(names, checked, (d, index, on) -> {
                    String pkg = entries.get(index).component.getPackageName();
                    if (on) selected.add(pkg); else selected.remove(pkg);
                })
                .setNegativeButton("取消", null)
                .setNeutralButton("恢复默认", (d, which) -> {
                    prefs.edit().remove("packages").apply();
                    desktopPrefs.hidden(Collections.emptySet());
                })
                .setPositiveButton("保存",(d,which)->saveDrawerSelection(entries,selected))
                .setOnDismissListener(d -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (!appsExpanded) { render(); return; }
                    confirmedTab=null;
                    focus.put(page, "apps:customize");
                    render();
                }).show();
    }

    private void tvAppsDrawer(){
        final boolean full=immersiveApps();
        body.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);body.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);focusRows.clear();
        if (posterStyle != null) drawerBindings = new AmbientControlGlass.Bindings(drawerGlass());
        ResponsiveLayout window = layout();
        boolean compactDrawer = window.mode == ResponsiveLayout.Mode.COMPACT;
        HomeAppsDrawer drawer = new HomeAppsDrawer(root, window, AppleTvStyle.portrait(this), full, posterStyle,
                this::collapseApps, this::bindControl);
        focusRows.add(drawer.header(
                text(compactDrawer && !(body instanceof MinimalCover) ? "我的应用" : "全部应用", compactDrawer ? 20 : 21),
                button("收起 ⌄", this::collapseApps), button("编辑", this::editDrawerApps)));
        java.util.List<String> ids = drawerCards();
        MinimalGrid adaptive=body instanceof MinimalCover
                ?new MinimalGrid(this,ids,id->appleTile(id,"apps:all:"+id),focusRows):null;
        if(adaptive!=null)((MinimalCover)body).drawer(drawer.scroll,adaptive,focusRows);
        ScrollView scroll = adaptive!=null?adaptive:drawer.scroll;
        LinearLayout grid = adaptive!=null?adaptive.grid:drawer.grid;
        if (ids.isEmpty()) {
            TextView empty = text("点「编辑」选择要显示的应用", 15);
            controlLabel(empty, true);
            grid.addView(empty);
        }
        if(adaptive==null)appleGrid(grid,ids,"apps:all:",full?AmbientTokens.APP_COLS:layout().appColumns());
        drawerScroll = scroll;
        scroll.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener(){
            @Override public boolean onPreDraw(){
                scroll.getViewTreeObserver().removeOnPreDrawListener(this);
                if(drawerScroll!=scroll || ids.isEmpty())return true;
                View anchor=drawerAnchor==null?null:grid.findViewWithTag(drawerAnchor);
                int y=anchor==null?drawerScrollY:((View)anchor.getParent()).getTop()+drawerAnchorOffset;
                scroll.scrollTo(0,adaptive!=null?adaptive.aligned(y):y);
                drawerRestoredY=scroll.getScrollY();
                drawerPositionReady=true;
                return true;
            }
        });
        drawer.reveal(posterMotion, posterMotion == null ? motionTime() : 0);
    }

    private static void bindTvEditor(View tile,View.OnLongClickListener editor){
        tile.setOnLongClickListener(editor);
        // Some Android 10 remotes deliver FLAG_LONG_PRESS and key-up together,
        // before the view's delayed long-click callback has had a chance to run.
        tile.setOnKeyListener((v,key,event)->{
            if(event.getAction()!=KeyEvent.ACTION_DOWN || !event.isLongPress()
                    || (key!=KeyEvent.KEYCODE_DPAD_CENTER && key!=KeyEvent.KEYCODE_ENTER
                    && key!=KeyEvent.KEYCODE_NUMPAD_ENTER))return false;
            v.cancelLongPress();
            v.setPressed(false);
            return v.performLongClick();
        });
    }
    private void gridButton(TextView v){
        v.setDefaultFocusHighlightEnabled(false);v.setMinHeight(dp(42));v.setMinWidth(0);
        v.setPadding(dp(16),dp(7),dp(16),dp(7));v.setTextSize(16);v.setGravity(Gravity.CENTER);
        v.setBackground(TvSettingsScene.round(0x20ffffff,dp(12)));v.setTextColor(TvSettingsScene.WHITE);
        v.setOnFocusChangeListener((b,on)->{
            v.setBackground(TvSettingsScene.round(on?TvSettingsScene.WHITE:0x20ffffff,dp(12)));
            v.setTextColor(on?TvSettingsScene.DARK:TvSettingsScene.WHITE);
            if(on)focus.put(page,String.valueOf(b.getTag()));
        });
    }
    private void gridFocus(View tile,View target){
        tile.setBackground(null);tile.setDefaultFocusHighlightEnabled(false);
        GradientDrawable ring=TvSettingsScene.round(0x00000000,dp(11));
        ring.setStroke(dp(4),TvSettingsScene.WHITE);
        // The first focus can arrive before measurement. ViewOverlay works on API 21.
        target.addOnLayoutChangeListener((view,l,t,r,b,ol,ot,or,ob)->ring.setBounds(0,0,r-l,b-t));
        tile.setOnFocusChangeListener((v,on)->{
            if(on){
                ring.setBounds(0,0,target.getWidth(),target.getHeight());
                target.getOverlay().add(ring);
            }else target.getOverlay().remove(ring);
            target.setScaleX(on?1.035f:1f);target.setScaleY(on?1.035f:1f);
            if(on)focus.put(page,String.valueOf(v.getTag()));
        });
    }
    private void controlEditor(LinearLayout rows){
        List<Action> items=desktopPrefs.controls();
        List<String> order=new ArrayList<>();
        for(Action item:items)order.add(item.label);
        if(!wideEditor && minimalDetail==null)note(rows,android.text.TextUtils.join("  ·  ",order)+"\n左右移动入口，确定替换或隐藏。默认桌面和悦伴设置始终保留。");
        Map<Action,Runnable> options=new EnumMap<>(Action.class);
        for(Action item:items){
            int index=items.indexOf(item);
            Runnable editItem=()->{
                List<String> choices=new ArrayList<>();
                if(index>0)choices.add("向前移动");
                if(index+1<items.size())choices.add("向后移动");
                if(!item.required()){
                    choices.add("隐藏");
                    for(Action other:Action.values())if(!items.contains(other))choices.add("换成"+other.label);
                }
                dialog().setTitle(item.label).setItems(choices.toArray(new String[0]),(d,i)->{
                    String choice=choices.get(i);
                    if(minimalDetail!=null&&!desktopPrefs.controls().equals(items)){toast("快捷控制已变化，请重新调整");render();return;}
                    if(choice.equals("向前移动"))Collections.swap(items,index,index-1);
                    else if(choice.equals("向后移动"))Collections.swap(items,index,index+1);
                    else if(choice.equals("隐藏"))items.remove(item);
                    else for(Action other:Action.values())if(choice.equals("换成"+other.label))items.set(index,other);
                    desktopPrefs.controls(items);
                    focus.put(page,"row:"+items.get(Math.min(index,items.size()-1)).label);
                    if(items.contains(item))focus.put(page,"row:"+item.label);
                    render();
                }).show();
            };
            if(minimalDetail!=null){options.put(item,editItem);continue;}
            row(rows,item.label,"第 "+(index+1)+" 位"+(item.required()?"  ·  保留入口":""),editItem);
            if(wideEditor)continue;
            horizontalMove(rows.getChildAt(rows.getChildCount()-1),order,index,delta->{
                if(!desktopPrefs.controls().equals(items)){toast("快捷控制已变化，请重新调整");render();return;}
                int to=index+delta;
                if(to<0||to>=items.size())return;
                items.add(to,items.remove(index));desktopPrefs.controls(items);
                focus.put(page,"row:"+item.label);render();
            });
        }
        if(minimalDetail!=null){
            TextView help=minimalDetail.label("点按两项交换位置，长按可替换或隐藏。",13,MinimalPanels.MUTED);
            help.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            Action[] picked={null};
            minimalDetail.grid(rows,items,item->{
                if(!desktopPrefs.controls().equals(items)){toast("快捷控制已变化，请重新调整");render();return;}
                View tile=rows.findViewWithTag("row:"+item.label);
                if(picked[0]==null){
                    picked[0]=item;tile.setSelected(true);
                    help.setText("已选中“"+item.label+"”，请点按另一项交换位置。");return;
                }
                if(picked[0]==item){
                    picked[0]=null;tile.setSelected(false);help.setText("点按两项交换位置，长按可替换或隐藏。");return;
                }
                Collections.swap(items,items.indexOf(item),items.indexOf(picked[0]));
                desktopPrefs.controls(items);focus.put(page,"row:"+picked[0].label);render();
            },item->options.get(item).run());
            rows.addView(help,-1,-2);
        }else if(wideEditor){
            ArrayList<TextView> cards=new ArrayList<>();
            for(int i=0;i<items.size();i++)cards.add((TextView)rows.getChildAt(i));
            rows.removeAllViews();
            int columns=HomeQuickPanel.wideColumns(cards.size());
            for(int start=0;start<cards.size();start+=columns){
                focusRows.add(new ArrayList<View>(cards.subList(start,Math.min(start+columns,cards.size()))));
                LinearLayout line=new LinearLayout(this);
                rows.addView(line,-1,-2);
                for(int i=start;i<start+columns;i++){
                    LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,dp(99),1);
                    size.setMargins(dp(6),dp(6),dp(6),dp(6));
                    if(i>=cards.size()){line.addView(new Space(this),size);continue;}
                    TextView tile=cards.get(i);Action item=items.get(i);
                    tile.setText(item.label);tile.setSingleLine();tile.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    gridButton(tile);tile.setCompoundDrawablePadding(dp(6));tile.setPadding(0,dp(16),0,dp(14));
                    View.OnFocusChangeListener previous=tile.getOnFocusChangeListener();
                    tile.setOnFocusChangeListener((v,on)->{
                        previous.onFocusChange(v,on);
                        MaterialSymbol glyph=TvSettingsScene.glyph(HomeQuickPanel.controlSymbol(item),tile.getCurrentTextColor());
                        glyph.setBounds(0,0,dp(34),dp(34));tile.setCompoundDrawables(null,glyph,null,null);
                    });
                    tile.getOnFocusChangeListener().onFocusChange(tile,false);
                    line.addView(tile,size);
                }
            }
            note(rows,"按确定调整顺序、替换或隐藏入口。默认桌面和悦伴设置始终保留。").setTextColor(TvSettingsScene.SECONDARY);
        }
        List<Action> unused=new ArrayList<>(Arrays.asList(Action.values()));
        unused.removeAll(items);
        if(!unused.isEmpty()){
            String[] labels=new String[unused.size()];
            for(int i=0;i<labels.length;i++)labels[i]=unused.get(i).label;
            row(rows,"添加入口","选择未显示的快捷功能",()->dialog().setTitle("添加入口").setItems(labels,(d,i)->{
                items.add(unused.get(i));
                desktopPrefs.controls(items);
                focus.put(page,"row:"+labels[i]);
                render();
            }).show());
        }
        row(rows,"恢复默认顺序","恢复默认快捷入口及排列顺序",()->dialog().setTitle("恢复默认快捷控制？")
                .setNegativeButton("取消",null).setPositiveButton("恢复",(d,i)->{desktopPrefs.resetControls();render();}).show());
    }

    private DesktopTransfer desktopTransfer(){
        return new DesktopTransfer(this, navigationPreferences(), worker, this::dialog, this::render);
    }
    private TvSettingsSheet shortPanel;
    private void openShortSettings(String id){
        if(shortPanel!=null&&shortPanel.isShowing())return;
        TvSettingsSheet panel;
        switch(id){
            case "dock":
                panel=new TvSettingsSheet(this,"图标与位置");
                panel.preview(desktopPrefs);
                panel.adjust("首页图标数量",()->desktopPrefs.count()+" 个",step->{
                    int n=desktopPrefs.count();
                    desktopPrefs.count(step==0?(n==8?4:n+1):Math.max(4,Math.min(8,n+step)));
                },()->!desktopPrefs.locked());
                panel.choice("图标样式",TvDesktop.SHAPES,desktopPrefs::shape,desktopPrefs::shape);
                panel.toggle("锁定首页位置",desktopPrefs::locked,on->{
                    if(!on)desktopPrefs.unlock();
                    else if(!desktopPrefs.locked()){
                        List<String> order=dockOrder(true);
                        if(order.isEmpty())toast("请先显示至少一个应用");
                        else desktopPrefs.lock(order);
                    }
                });
                panel.toggle("应用文件夹",folders::enabled,folders::enable);
                panel.action("桌面迁移",()->desktopTransfer().open());
                panel.hint(()->folders.enabled()?"在全部应用长按图标归组，长按文件夹整理。":desktopPrefs.locked()?"解锁后可调整数量，并同步常用顺序":"锁定后，图标顺序不会随最近使用变化");
                break;
            case "effects":
                panel=new TvSettingsSheet(this,"磨砂与动效");
                    panel.adjust("磨砂强度",()->hubValue("frost-strength"),delta->{
                        int level=AmbientControlGlass.strength(this);
                        AmbientControlGlass.setStrength(this,delta==0?AmbientControlGlass.DEFAULT_STRENGTH:Math.max(0,Math.min(100,level+delta*5)));
                    },()->true);
                    panel.hint(()->"数值越低越通透，按确定恢复默认强度");
                    panel.nestedPopup("玻璃设置",()->DrawerGlass.settings(this));
                panel.toggle("减少动态效果",store::reduceMotion,store::reduceMotion);
                break;
            case "overview-info":
                weather.cancelSearch();
                panel=new TvSettingsSheet(this,"时钟与总览信息");
                for(int i=0;i<TV_INFO_KEYS.length;i++){
                    String key=TV_INFO_KEYS[i];
                    panel.toggle(TV_INFO_LABELS[i],()->enabledInfo(key),on->{
                        if("weather".equals(key))FeatureRuntime.get(this).setMode(Feature.WEATHER,on?Mode.ON_DEMAND:Mode.OFF);
                        else info().edit().putBoolean(key,on).apply();
                    });
                }
                panel.nestedPopup("天气城市",this::chooseWeatherCity);
                break;
            case "pet-enable":
                if(flipPet==null)return;
                PetSettingsRepository pet=flipPet.settings;
                panel=new TvSettingsSheet(this,"桌面宠物");
                panel.toggle("显示桌面宠物",pet::enabled,on->{
                    if(on!=pet.enabled())FeatureRuntime.get(this).setMode(Feature.PET,on?Mode.ON_DEMAND:Mode.OFF);
                });
                panel.choice("活动频率",new String[]{"安静","自然","活泼"},pet::frequency,pet::frequency);
                panel.visibleWhen(pet::enabled);
                panel.choice("宠物位置",new String[]{"智能避让","优先左侧","优先右侧"},pet::position,pet::position);
                panel.visibleWhen(pet::enabled);
                panel.toggle("互动音效",pet::sound,pet::sound);panel.visibleWhen(pet::enabled);
                panel.action("与宠物互动",()->petAction("pet-interact"));panel.visibleWhen(pet::enabled);
                break;
            default:return;
        }
        shortPanel=panel;
        panel.open(changed->{
            shortPanel=null;
            if(isDestroyed()||isFinishing())return;
            refreshSettingsValues();
        });
    }
    private void dockSettings(LinearLayout rows){
            row(rows,"首页图标数量",desktopPrefs.count()+" 个  ·  横屏总览",()->{
                if(desktopPrefs.locked()){toast("请先关闭位置锁定");return;}
                dialog().setTitle("首页图标数量").setSingleChoiceItems(new String[]{"4 个","5 个","6 个","7 个","8 个"},
                        desktopPrefs.count()-4,(d,i)->{desktopPrefs.count(i+4);d.dismiss();render();}).show();
            });
            row(rows,"首页图标形状",TvDesktop.SHAPES[desktopPrefs.shape()],()->dialog().setTitle("首页图标形状")
                    .setSingleChoiceItems(TvDesktop.SHAPES,desktopPrefs.shape(),(d,i)->{
                        desktopPrefs.shape(i);d.dismiss();render();
                    }).show());
            row(rows,"锁定首页位置",desktopPrefs.locked()?"已锁定  ·  解锁后同步最新常用顺序":"保持当前图标顺序，不随最近使用变化",()->{
                if(desktopPrefs.locked())desktopPrefs.unlock();
                else{
                    List<String> order=desktopPrefs.locked()?desktopPrefs.slots():dockOrder(true);
                    if(order.isEmpty()){toast("请先显示至少一个应用");return;}
                    desktopPrefs.lock(order);
                }
                render();
            });
    }

    private void tvManage(LinearLayout rows){
        if(!page.equals("manage:pins")){
            dockSettings(rows);
            row(rows,"编辑快捷控制","也可在快捷面板长按确定键",()->go("controls"));
            row(rows,"显示与隐藏应用","勾选要显示的应用，不会卸载软件",this::editDrawerApps);
        }
        row(rows,"添加应用","从已安装应用中选择",()->go("choose:add"));
        List<String> pins=store.pins(),titles=new ArrayList<>();
        for(String id:pins)titles.add(label(id));
        for(String id:pins){
            row(rows,label(id),desktopPrefs.hidden(id)?"已隐藏  ·  选择后可恢复":(pins.size()>1?"左右移动，":"")+"确定编辑",()->go("edit:"+id));
            View v=rows.getChildAt(rows.getChildCount()-1);
            v.setTag("manage:pin:"+id);
            horizontalMove(v,titles,pins.indexOf(id),delta->{
                if(!store.movePinIfUnchanged(pins,id,delta))toast("常用应用已变化，请重新调整");
                focus.put(page,"manage:pin:"+id);render();
            });
        }
    }

    private void renameApp(String id){
        EditText name=new EditText(this);
        name.setSingleLine(true);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(24)});
        name.setText(desktopPrefs.alias(id));
        name.setHint("留空恢复原名");
        name.setSelectAllOnFocus(true);
        dialog().setTitle("修改显示名称").setView(name).setNegativeButton("取消",null)
                .setPositiveButton("保存",(d,i)->{desktopPrefs.rename(id,name.getText().toString());render();}).show();
    }

    private void toggleHidden(String id){
        boolean hide=!desktopPrefs.hidden(id);
        if(hide && "home".equals(history.peek()) && !appsExpanded){
            List<String> before=movableApps(visibleDock());
            int index=before.indexOf(id);
            if(index>=0){
                // Prefer the next visible neighbour, then the previous one.
                before.remove(id);
                if(!before.isEmpty())focus.put("home","apps:pin:"+before.get(Math.min(index,before.size()-1)));
            }
        }
        desktopPrefs.hide(id,hide);
        AppCatalog.Entry app=find(id);
        SharedPreferences drawer=getSharedPreferences("poster_tv_drawer",MODE_PRIVATE);
        Set<String> selected=drawer.getStringSet("packages",null);
        if(!hide && app!=null && selected!=null){
            Set<String> next=new HashSet<>(selected);
            next.add(app.component.getPackageName());
            drawer.edit().putStringSet("packages",next).apply();
        }
        if(hide){toast("已隐藏，可在常用应用中恢复");onBackPressed();}
        else render();
    }
    private void renderTvAppPicker(String operation){
        LinearLayout heading=new LinearLayout(this);heading.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=button("‹ 返回",this::onBackPressed);back.setTag("picker:back");
        TextView title=text(operation.equals("add")?"添加常用应用":"选择应用",22);
        if(wideEditor){
            back.setText("‹  常用应用");back.setTextColor(TvSettingsScene.WHITE);
            back.setBackground(null);back.setPadding(0,0,0,0);
            title.setTextColor(TvSettingsScene.WHITE);title.setTypeface(null,android.graphics.Typeface.BOLD);
            title.setTextSize(26);body.addView(back,-2,-2);body.addView(title);
            back.setFocusable(false);
        }
        else {heading.addView(back);title.setPadding(dp(12),0,0,0);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));body.addView(heading);}
        if(back.isFocusable())focusRows.add(Arrays.asList(back));
        LinearLayout tools=new LinearLayout(this);tools.setPadding(0,dp(8),0,dp(8));java.util.List<View> toolFocus=new ArrayList<>();
        TextView search=button(pickerQuery.isEmpty()?"搜索应用":"搜索："+pickerQuery,this::searchPicker);search.setSingleLine(true);search.setEllipsize(android.text.TextUtils.TruncateAt.END);search.setTag("picker:search");tools.addView(search,new LinearLayout.LayoutParams(0,dp(48),1));toolFocus.add(search);
        if(!pickerQuery.isEmpty()){TextView clear=button("清除",()->{pickerQuery="";pickerPage=0;focus.put(page,"picker:search");render();});clear.setTag("picker:clear");tools.addView(clear);toolFocus.add(clear);}
        body.addView(tools);focusRows.add(toolFocus);
        if(wideEditor)for(View v:toolFocus)gridButton((TextView)v);
        java.util.List<AppCatalog.Entry> matches=new ArrayList<>();String query=pickerQuery.trim().toLowerCase(Locale.ROOT);
        for(AppCatalog.Entry app:desktopApps){if(desktopPrefs.hidden(app.id()))continue;if(operation.equals("add")&&store.pins().contains(app.id()))continue;if(!query.isEmpty()&&!app.title.toLowerCase(Locale.ROOT).contains(query)&&!app.component.getPackageName().toLowerCase(Locale.ROOT).contains(query))continue;matches.add(app);}
        int columns=4;int rowCount=Math.max(1,Math.min(3,(layout().contentHeight-150)/130));int size=columns*rowCount;
        int pages=Math.max(1,(matches.size()+size-1)/size);pickerPage=Math.max(0,Math.min(pickerPage,pages-1));
        ScrollView viewport=new ScrollView(this);viewport.setTag("picker:viewport");viewport.setFillViewport(true);LinearLayout grid=new LinearLayout(this);grid.setOrientation(LinearLayout.VERTICAL);grid.setPadding(dp(3),dp(6),dp(3),dp(6));viewport.addView(grid);body.addView(viewport,new LinearLayout.LayoutParams(-1,0,1));
        if(wideEditor){grid.setGravity(Gravity.CENTER_VERTICAL);grid.setClipChildren(false);}
        if(matches.isEmpty())note(grid,catalog.loading()&&!catalog.loaded()?"正在读取应用…":!catalog.error().isEmpty()?catalog.error():query.isEmpty()?"没有可添加的应用":"没有找到应用，试试更短的名称");
        for(int start=pickerPage*size;start<Math.min(matches.size(),(pickerPage+1)*size);start+=columns){
            LinearLayout line=new LinearLayout(this);line.setClipChildren(false);java.util.List<View> row=new ArrayList<>();
            for(int col=0;col<columns;col++){
                int index=start+col;View tile;
                if(index<Math.min(matches.size(),(pickerPage+1)*size)){
                    AppCatalog.Entry app=matches.get(index);tile=appleTile(app.id(),"picker:app:"+app.id());tile.setOnClickListener(v->selectPickerApp(operation,app.id()));tile.setOnLongClickListener(null);tile.setLongClickable(false);
                    boolean selected=operation.equals("media")?store.media().contains(app.id()):operation.equals("game")&&store.games().contains(app.id());
                    tile.setSelected(selected);TextView label=(TextView)((LinearLayout)tile).getChildAt(1);label.setText((selected?"✓ ":"")+app.title);label.setSingleLine(false);label.setMaxLines(2);tile.setContentDescription(app.title+(selected?"，已加入":""));
                    if(wideEditor){
                        label.setTextColor(TvSettingsScene.WHITE);
                        label.setTextSize(16);label.setMaxLines(1);
                        View icon=((LinearLayout)tile).getChildAt(0);
                        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(78),dp(78)));
                        tile.setPadding(dp(6),dp(5),dp(6),dp(6));
                        gridFocus(tile,icon);
                    }
                    row.add(tile);
                }else tile=new View(this);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(124),1);lp.setMargins(dp(4),dp(3),dp(4),dp(3));line.addView(tile,lp);
            }grid.addView(line);focusRows.add(row);
        }
        LinearLayout footer=new LinearLayout(this);footer.setGravity(Gravity.CENTER_VERTICAL);footer.setPadding(0,dp(6),0,0);java.util.List<View> footerFocus=new ArrayList<>();
        TextView previous=button("上一页",()->{pickerPage--;focus.put(page,"picker:previous");render();});previous.setTag("picker:previous");previous.setEnabled(pickerPage>0);previous.setAlpha(pickerPage>0?1f:.35f);footer.addView(previous);if(previous.isEnabled())footerFocus.add(previous);
        TextView count=text((pickerPage+1)+" / "+pages+" 页 · "+matches.size()+" 个",13);count.setGravity(Gravity.CENTER);footer.addView(count,new LinearLayout.LayoutParams(0,-2,1));
        TextView next=button("下一页",()->{pickerPage++;focus.put(page,"picker:next");render();});next.setTag("picker:next");next.setEnabled(pickerPage+1<pages);next.setAlpha(next.isEnabled()?1f:.35f);footer.addView(next);if(next.isEnabled())footerFocus.add(next);body.addView(footer);if(!footerFocus.isEmpty())focusRows.add(footerFocus);
        if(wideEditor){
            if(pages==1)footer.setVisibility(View.GONE);
            else {gridButton(previous);gridButton(next);count.setTextColor(TvSettingsScene.WHITE);}
        }
        String saved=focus.getOrDefault(page,"");View target=root.findViewWithTag(saved);if(target==null||!target.isEnabled()){String first=matches.isEmpty()?"picker:search":"picker:app:"+matches.get(pickerPage*size).id();focus.put(page,first);}
    }
    private void tvGallery(LinearLayout rows) {
        if(wideEditor){
            LinearLayout toolbar=new LinearLayout(this);
            TextView reset=button("使用内置背景",()->wallpapers.usePicture(""));
            TextView add=button("添加图片",wallpapers::pickPictures);
            reset.setTag("row:使用内置背景");add.setTag("row:添加图片");
            gridButton(reset);gridButton(add);
            toolbar.addView(reset,new LinearLayout.LayoutParams(0,dp(42),1));
            LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,dp(42),1);
            right.leftMargin=dp(12);toolbar.addView(add,right);
            rows.addView(toolbar);toolbar.setPadding(dp(4),0,dp(4),dp(10));
            focusRows.add(Arrays.asList(reset,add));
        }else{
        row(rows, "使用内置背景", "云海初晴", () -> wallpapers.usePicture(""));
        View back=root.findViewWithTag("button:‹ 返回");
        if(back!=null && back.isFocusable())focusRows.add(java.util.Collections.singletonList(back));
        focusRows.add(java.util.Collections.singletonList(rows.getChildAt(rows.getChildCount()-1)));
        }
        List<String> files = store.pictures();
        if (files.isEmpty()) note(rows, "还没有背景图片。");
        int columns=wideEditor?4:layout().width>layout().height && layout().width>=640?3:layout().width>=480?3:layout().width>=300?2:1;
        int gap=dp(8);
        for(int start=0;start<files.size();start+=columns){
            LinearLayout band=new LinearLayout(this);
            LinearLayout.LayoutParams bandSize=new LinearLayout.LayoutParams(-1,-2);
            bandSize.bottomMargin=gap;
            rows.addView(band,bandSize);
            List<View> choices=new java.util.ArrayList<>();
            focusRows.add(choices);
            for(int column=0;column<columns;column++){
                int i=start+column;
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,-2,1);
                if(column>0)size.setMarginStart(gap);
                if(i>=files.size()){band.addView(new Space(this),size);continue;}
                String path=files.get(i);
                boolean current=path.equals(store.background())&&!wallpapers.videoSelected();
                String label="图片 "+(i+1)+(current?" · 当前使用":"");
                LinearLayout tile=new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                focusStyle(tile,"wallpaper:picture:"+path);
                tile.setContentDescription(label+"，预览、使用与删除");
                tile.setOnClickListener(v->go("picture:"+path));
                tile.setPadding(gap,gap,gap,gap);
                ImageView photo=new ImageView(this){
                    @Override protected void onDraw(android.graphics.Canvas c){
                        if(!wideEditor||c.isHardwareAccelerated()){super.onDraw(c);return;}
                        android.graphics.Path path=new android.graphics.Path();
                        path.addRoundRect(0,0,getWidth(),getHeight(),dp(11),dp(11),android.graphics.Path.Direction.CW);
                        int save=c.save();c.clipPath(path);super.onDraw(c);c.restoreToCount(save);
                    }
                    @Override protected void onMeasure(int w,int h){
                        super.onMeasure(w,MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(w)*9/16,MeasureSpec.EXACTLY));
                    }
                };
                photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
                photo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                photo.setBackground(shape(android.graphics.Color.TRANSPARENT));
                photo.setClipToOutline(true);
                tile.addView(photo,new LinearLayout.LayoutParams(-1,-2));
                TextView title=text(label,compact()?13:16);
                title.setGravity(Gravity.CENTER);
                title.setPadding(0,gap,0,0);
                if(current)title.setTypeface(null,android.graphics.Typeface.BOLD);
                tile.addView(title,new LinearLayout.LayoutParams(-1,-2));
                band.addView(tile,size);
                choices.add(tile);
                if(wideEditor){
                    tile.setPadding(dp(4),dp(4),dp(4),dp(4));
                    photo.setBackground(TvSettingsScene.round(0x14000000,dp(11)));
                    title.setTextColor(TvSettingsScene.WHITE);
                    gridFocus(tile,photo);
                }
                images.thumbnail(path,photo,()->title.setText(label+" · 无法预览"));
            }
        }
        if(wideEditor)return;
        row(rows, "添加图片", "最多 8 张", wallpapers::pickPictures);
        focusRows.add(java.util.Collections.singletonList(rows.getChildAt(rows.getChildCount()-1)));
    }
}
