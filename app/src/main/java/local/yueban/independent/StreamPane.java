package local.yueban.independent;

import android.content.*;
import android.os.IBinder;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.limelight.PcView;
import com.limelight.Game;
import com.limelight.nvstream.http.NvApp;
import com.limelight.utils.ServerHelper;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;
import com.limelight.preferences.AddComputerManually;
import com.limelight.preferences.StreamSettings;
import java.util.*;
import java.util.function.BiConsumer;
import static local.yueban.independent.AmbientTokens.*;

/** Shared host state and launch contract from Material V2. Only visible panes own discovery. */
final class StreamPane extends LinearLayout {
    private final HomeActivity activity;
    private final MaterialHome home;
    private final AmbientStyle poster;
    private final BiConsumer<View,String> focus;
    private final LinearLayout shelf, actions;
    private final TextView title,state;
    private final int ink,muted,gap;
    private final boolean portrait;
    final List<List<View>> rows=Arrays.asList(new ArrayList<>(),new ArrayList<>(),new ArrayList<>());
    private final Map<String,ComputerDetails> hosts=new LinkedHashMap<>();
    private final Map<String,Integer> runningApps=new HashMap<>();
    private String selected,restoreTag;
    private TextView primary,resume;
    private String resumeHost;
    private int resumeApp;
    private ServiceConnection connection;
    private ComputerManagerService.ComputerManagerBinder manager;
    private Thread waiting;
    private boolean visible;
    private FeatureRuntime.Use discovery;

    StreamPane(HomeActivity activity,MaterialHome home,BiConsumer<View,String> focus,String previous){
        super(activity);
        this.activity=activity;
        this.home=home;
        this.focus=focus;
        poster=home==null?activity.posterStyle():null;
        portrait=ResponsiveLayout.from(activity).height>ResponsiveLayout.from(activity).width;
        ink=home!=null?home.style.text:poster!=null?poster.palette.textPrimary:SettingsUi.TEXT;
        muted=home!=null?home.style.secondary:poster!=null?poster.palette.textSecondary:SettingsUi.MUTED;
        gap=size(MaterialStyle.GAP,GAP);
        setTag(home==null?"pcstream:page":"material:page-pcstream");
        if(previous!=null && previous.startsWith(tag("stream-pc-")))restoreTag=previous;

        ScrollView scroll=new ScrollView(activity);
        if(home==null && activity.tvFocusColumn())scroll.setTag("browse:viewport");
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        addView(scroll,new LayoutParams(-1,-1));
        LinearLayout body=column();
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setPadding(gap,0,gap,gap);
        scroll.addView(body);
        LinearLayout hero=new LinearLayout(activity);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        int pad=size(MaterialStyle.PAD,GAME_GUTTER);
        hero.setPadding(pad,pad,pad,pad);
        if(home!=null)hero.setBackground(home.surface(home.style.tile(0),false));
        else if(poster!=null)hero.setBackground(poster.surface(poster.palette.surface,0));
        else hero.setBackground(SettingsUi.surface(activity,SettingsUi.BACKGROUND,0));
        body.addView(hero,new LayoutParams(-1,-2));
        LinearLayout info=column();
        hero.addView(info,new LayoutParams(0,-2,1));
        info.addView(label(home!=null?"当前电脑":"电脑串流",MaterialStyle.BODY,LABEL,muted));
        title=label("",MaterialStyle.TITLE,LIST_TITLE,ink);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        info.addView(title);
        state=label("",MaterialStyle.BODY,GAME_TOOL_LABEL,muted);
        state.setSingleLine(false);
        info.addView(state);
        actions=new LinearLayout(activity);
        actions.setPadding(0,gap/2,0,0);
        info.addView(actions);
        if(!portrait){
            ImageView display=new ImageView(activity);
            display.setImageDrawable(new MaterialSymbol("pcstream",home!=null?home.style.ink(0):muted,
                    home!=null?home.style.tile(0):poster!=null?poster.palette.surface:SettingsUi.BACKGROUND,ink,true));
            hero.addView(display,new LayoutParams(size(265,GALLERY_CARD_WIDTH),size(152,SHELF_CARD_WIDTH)));
        }
        heading(body,"我的电脑");
        HorizontalScrollView rail=new HorizontalScrollView(activity);
        rail.setHorizontalScrollBarEnabled(false);
        shelf=new LinearLayout(activity);
        shelf.setBaselineAligned(false);
        rail.addView(shelf);
        body.addView(rail);
        heading(body,"串流工具");
        LinearLayout tools=new LinearLayout(activity);
        body.addView(tools);
        button(tools,2,"stream-settings","串流设置",()->launch(new Intent(activity,StreamSettings.class)));
        button(tools,2,"stream-controller","连接手柄",()->launch(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)));
        button(tools,2,"stream-help","使用帮助",()->SettingsUi.dialog(activity).setTitle("电脑串流")
                .setMessage("让电脑和悦伴连接同一局域网，在电脑上启动 Sunshine。选择电脑，在 Sunshine 中输入悦伴显示的 PIN。配对后即可打开桌面或游戏。")
                .setPositiveButton("知道了",null).show());
        reset();
    }

    private LinearLayout column(){
        LinearLayout layout=new LinearLayout(activity);
        layout.setOrientation(VERTICAL);
        return layout;
    }
    private int size(int classic,int ambient){
        return home!=null?home.px(classic):poster!=null?poster.tokens.px(ambient):SettingsUi.dp(activity,classic);
    }
    private TextView label(String value,int classic,int ambient,int color){
        if(home!=null)return home.label(value,portrait?classic:home.tv.dim(classic,classic+3),color);
        TextView v=new TextView(activity);
        v.setText(value);v.setTextColor(color);
        if(poster!=null)v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,poster.tokens.font(ambient));
        else v.setTextSize(classic);
        v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return v;
    }
    private void heading(LinearLayout body,String value){
        TextView v=label(value,MaterialStyle.SECTION,SECTION,ink);
        v.setPadding(gap/2,gap,0,gap/3);
        body.addView(v);
    }
    private String tag(String id){return (home==null?"pcstream:":"material:")+id;}
    private TextView button(LinearLayout parent,int band,String id,String value,Runnable action){
        TextView v=label(value,MaterialStyle.BODY,GAME_TOOL_LABEL,ink);
        v.setGravity(Gravity.CENTER);
        v.setPadding(gap/2,gap/2,gap/2,gap/2);
        v.setMinHeight(size(MaterialStyle.CONTROL_HEIGHT,ROW));
        boolean expand=band==2 || portrait && band==0;
        LayoutParams lp=new LayoutParams(expand?0:band==1?size(246,GALLERY_CARD_WIDTH+MIN_CELL):-2,-2,expand?1:0);
        lp.setMargins(gap/2,gap/2,gap/2,gap/2);
        if(band==1)lp.height=size(86,ROW+GAME_TOOL_HEIGHT);
        else if(!expand)v.setMinWidth(size(140,SHELF_CARD_WIDTH));
        // Insert computers before the permanent add action, in the same order as the focus row.
        parent.addView(v,band==1 && parent.getChildCount()>0?parent.getChildCount()-1:-1,lp);
        if(home!=null)home.bind(v,id,action,band==1?home.style.card:home.style.nav);
        else{
            focus.accept(v,tag(id));
            if(poster!=null && band==0)v.setBackground(poster.states(poster.palette.surfaceRaised));
            v.setFocusableInTouchMode(true);
            v.setOnClickListener(view->action.run());
        }
        rows.get(band).add(parent.indexOfChild(v),v);
        return v;
    }
    private void reset(){
        hosts.clear();runningApps.clear();selected=null;primary=null;resume=null;resumeHost=null;resumeApp=0;
        shelf.removeAllViews();rows.get(1).clear();
        button(shelf,1,"stream-add","＋ 添加电脑",()->{
            if(discoveryOff()){showDisabledHint();return;}
            launch(new Intent(activity,AddComputerManually.class));
        });
        actions.removeAllViews();rows.get(0).clear();
        button(actions,0,"stream-retry",discoveryOff()?"打开功能管理":"重新搜索",()->{
            if(discoveryOff()){showDisabledHint();return;}
            disconnect();connect();
        });
        describe();
    }
    private void launch(Intent intent){
        if(intent.getComponent()!=null){
            intent.putExtra("material_stream",true);
            if(home!=null)home.style.attach(intent);
            else if(poster!=null)AmbientControlGlass.attachWallpaper(intent,activity.controlWallpaper());
        }
        disconnect();
        try{activity.startActivity(intent);}
        catch(ActivityNotFoundException|SecurityException e){
            Toast.makeText(activity,"当前设备无法打开此功能",Toast.LENGTH_SHORT).show();
            if(visible)connect();
        }
    }
    private void rememberComputer(){
        restoreTag=tag("stream-pc-"+selected);
        View target=shelf.findViewWithTag(restoreTag);
        if(target!=null)target.requestFocusFromTouch();
    }
    private void open(boolean manage){
        if(!hosts.containsKey(selected))return;
        rememberComputer();
        launch(new Intent(activity,PcView.class).putExtra("material_host",selected)
                .putExtra("material_manage",manage).putExtra("material_direct_open",!manage));
    }
    private static boolean resumable(ComputerDetails pc){
        return pc!=null && pc.state==ComputerDetails.State.ONLINE && pc.pairState==PairState.PAIRED
                && pc.activeAddress!=null && pc.serverCert!=null && pc.runningGameId>0;
    }
    private void fitPortraitActions(){
        if(!portrait || home==null)return;
        int side=resume==null?gap/2:gap/4;
        for(View v:rows.get(0))v.setPadding(side,v.getPaddingTop(),side,v.getPaddingBottom());
    }
    private void updateResume(ComputerDetails pc){
        if(!resumable(pc) || !Integer.valueOf(pc.runningGameId).equals(runningApps.get(pc.uuid))){
            if(resume!=null){
                if(resume.hasFocus())primary.requestFocusFromTouch();
                rows.get(0).remove(resume);
                actions.removeView(resume);
                resume=null;resumeHost=null;resumeApp=0;
                fitPortraitActions();
            }
            return;
        }
        // Bind the action to what this pane displayed, not to a mutable polling record.
        resumeHost=pc.uuid;
        resumeApp=pc.runningGameId;
        if(resume==null){
            resume=button(actions,0,"stream-resume","继续串流",this::resumeSession);
            fitPortraitActions();
        }
    }
    private void resumeSession(){
        if(!visible || manager==null || discoveryOff() || resumeHost==null || !resumeHost.equals(selected))return;
        ComputerDetails current=manager.getComputer(resumeHost);
        ComputerDetails pc=current==null?null:new ComputerDetails(current);
        if(!resumable(pc) || !resumeHost.equals(pc.uuid) || resumeApp!=pc.runningGameId){
            runningApps.remove(resumeHost);
            updateResume(null);
            Toast.makeText(activity,"串流状态已变化，请重新选择电脑",Toast.LENGTH_SHORT).show();
            return;
        }
        // createStartIntent needs the live discovery binder. launch() releases it.
        // Discovery only knows the app ID. A placeholder name would overwrite the TV channel title.
        Intent intent=ServerHelper.createStartIntent(activity,new NvApp(null,resumeApp,false),pc,manager)
                .putExtra(Game.EXTRA_RESUME_ONLY,true);
        rememberComputer();
        launch(intent);
    }
    private void activate(){
        ComputerDetails pc=hosts.get(selected);
        if(pc==null)return;
        if(pc.state==ComputerDetails.State.ONLINE && (pc.pairState==PairState.PAIRED || pc.pairState==PairState.NOT_PAIRED))open(false);
        else if(manager!=null)manager.invalidateStateForComputer(pc.uuid);
    }
    private static String status(ComputerDetails pc){
        if(pc.state!=ComputerDetails.State.ONLINE)return pc.state==ComputerDetails.State.OFFLINE?"电脑离线":"状态待确认";
        return "在线 · "+(pc.pairState==PairState.PAIRED?"已配对":pc.pairState==PairState.NOT_PAIRED?"未配对":"配对状态待确认");
    }
    void update(ComputerDetails pc){
        if(pc.uuid==null || pc.uuid.isEmpty())return;
        String id="stream-pc-"+pc.uuid;
        if(hosts.isEmpty()){
            selected=pc.uuid;
            boolean retryFocused=actions.hasFocus();
            actions.removeAllViews();rows.get(0).clear();
            primary=button(actions,0,"stream-open","进入电脑",this::activate);
            button(actions,0,"stream-manage","电脑管理",()->open(true));
            if(retryFocused)primary.requestFocusFromTouch();
        }
        hosts.put(pc.uuid,pc);
        if(resumable(pc))runningApps.put(pc.uuid,pc.runningGameId);
        else runningApps.remove(pc.uuid);
        TextView card=shelf.findViewWithTag(tag(id));
        if(card==null){
            String uuid=pc.uuid;
            card=button(shelf,1,id,"",()->{selected=uuid;describe();activate();});
            card.setSingleLine(false);card.setLines(2);
            OnFocusChangeListener prior=card.getOnFocusChangeListener();
            card.setOnFocusChangeListener((v,on)->{prior.onFocusChange(v,on);if(on){selected=uuid;describe();}});
        }
        String name=pc.name==null?"我的电脑":pc.name;
        card.setText(name+"\n"+status(pc));
        card.setContentDescription(name+"，"+status(pc));
        if(tag(id).equals(restoreTag)){
            restoreTag=null;
            // A late discovery must respect navigation that happened since this pane was built.
            View current=activity.getCurrentFocus();
            if(home==null && activity.tvFocusColumn()){
                if(current==null || "nav:pcstream".equals(current.getTag()))card.requestFocusFromTouch();
            }else if(!hasFocus() || actions.hasFocus())card.requestFocusFromTouch();
        }
        describe();
    }
    private void showDisabledHint(){
        describe();
        activity.showFeatures(()->{
            if(!visible || discoveryOff())return;
            // Keep the original views so closing the sheet restores the invoking button.
            TextView retry=actions.findViewWithTag(tag("stream-retry"));
            if(retry!=null)retry.setText("重新搜索");
            connect();
        });
    }
    private boolean discoveryOff(){
        return FeatureRuntime.get(activity).mode(FeatureRuntime.Feature.STREAM_DISCOVERY)==FeatureRuntime.Mode.OFF;
    }
    private void describe(){
        if(discoveryOff()){
            updateResume(null);
            title.setText("电脑发现已关闭");
            state.setText(AppleTvStyle.television(activity) && !ScreenRoute.cover(activity)
                    ?"设置 → 系统与关于 → 功能管理 → 电脑发现"
                    :"在「功能管理」中开启「电脑发现」即可搜索电脑。");
            return;
        }
        ComputerDetails pc=hosts.get(selected);
        updateResume(pc);
        title.setText(pc==null?"寻找局域网电脑":pc.name);
        state.setText(pc==null?"请在同一网络的电脑上启动 Sunshine，或手动添加电脑。":status(pc));
        if(pc!=null)primary.setText(pc.state!=ComputerDetails.State.ONLINE?"重新连接":
                pc.pairState==PairState.PAIRED?"进入电脑":pc.pairState==PairState.NOT_PAIRED?"开始配对":"重新检测");
    }
    private void connect(){
        if(connection!=null || !visible)return;
        if(!Arrays.asList(android.os.Build.SUPPORTED_ABIS).contains("arm64-v8a") || !android.os.Process.is64Bit()){
            title.setText("此设备暂不支持串流");
            state.setText("当前串流组件需要 64 位 ARM 设备。");
            for(List<View> row:rows)for(View v:row)if(!rows.get(2).contains(v)||v==rows.get(2).get(0))v.setEnabled(false);
            return;
        }
        FeatureRuntime.Use use=FeatureRuntime.get(activity).acquire(
                FeatureRuntime.Feature.STREAM_DISCOVERY,this::releaseDiscovery);
        if(use==null){describe();return;}
        discovery=use;
        describe();
        connection=new ServiceConnection(){
            public void onServiceConnected(ComponentName n,IBinder b){
                if(!use.active() || connection!=this || b==null || waiting!=null || manager!=null)return;
                ComputerManagerService.ComputerManagerBinder local=(ComputerManagerService.ComputerManagerBinder)b;
                waiting=new Thread(()->{
                    Thread worker=Thread.currentThread();
                    local.waitForReady();
                    if(!use.active() || Thread.currentThread().isInterrupted())return;
                    activity.runOnUiThread(()->{
                        if(!use.active() || connection!=this || waiting!=worker || !visible)return;
                        manager=local;waiting=null;
                        local.startPolling(pc->activity.runOnUiThread(()->{if(use.active() && connection==this && manager==local)update(pc);}));
                    });
                },"stream-view-ready");
                waiting.start();
            }
            public void onServiceDisconnected(ComponentName n){
                if(connection!=this)return;
                if(waiting!=null){waiting.interrupt();waiting=null;}
                manager=null;
                runningApps.clear();
                updateResume(null);
                state.setText("发现服务已断开，请重新搜索");
            }
            @Override public void onBindingDied(ComponentName name){
                if(connection!=this)return;
                use.close();
                state.setText("发现服务已断开，请重新搜索");
            }
            @Override public void onNullBinding(ComponentName name){
                onBindingDied(name);
            }
        };
        try{
            if(activity.bindService(new Intent(activity,ComputerManagerService.class),connection,Context.BIND_AUTO_CREATE))return;
        }catch(SecurityException ignored){
        }catch(RuntimeException error){
            connection=null;
            use.close();
            throw error;
        }
        connection=null;
        use.close();
        state.setText("发现服务未连接，请重新搜索");
    }
    private void disconnect(){
        if(discovery!=null)discovery.close();
    }
    private void releaseDiscovery(){
        runningApps.clear();
        updateResume(null);
        discovery=null;
        ServiceConnection previous=connection;
        connection=null;
        ComputerManagerService.ComputerManagerBinder polling=manager;
        manager=null;
        if(waiting!=null){waiting.interrupt();waiting=null;}
        try{
            if(polling!=null)polling.stopPolling();
        }finally{
            if(previous!=null)activity.unbindService(previous);
        }
    }
    @Override public void onVisibilityAggregated(boolean showing){
        super.onVisibilityAggregated(showing);
        if(activity==null || visible==showing)return;
        visible=showing;
        if(showing){reset();connect();}else disconnect();
    }
    @Override protected void onDetachedFromWindow(){
        visible=false;disconnect();super.onDetachedFromWindow();
    }
}
