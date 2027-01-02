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
    private final Flip5Cards cover;
    private final AmbientStyle poster;
    private final BiConsumer<View,String> focus;
    private final LinearLayout shelf, actions, hero, tools;
    private final TextView computerLabel,toolLabel;
    private final HorizontalScrollView hostRail;
    private final TextView title,state;
    private final int ink,muted,gap;
    private final boolean portrait, minimalCover, preview;
    private final int coverTouch;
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
        this(activity,home,focus,previous,false);
    }

    // Construct the same empty discovery pane for a swipe, without starting the service.
    static View preview(HomeActivity activity){
        return new StreamPane(activity,null,(view,tag)->{},null,true);
    }

    private StreamPane(HomeActivity activity,MaterialHome home,BiConsumer<View,String> focus,String previous,boolean preview){
        super(activity);
        this.activity=activity;
        this.preview=preview;
        this.home=home;
        cover=home==null?null:home.cover;
        // HomeActivity has already gated the local, folded, unplugged minimal desktop.
        // A presentation can have the same dimensions and must keep its normal layout.
        minimalCover=home==null && activity.localMinimalShown();
        boolean compact=cover!=null || minimalCover;
        coverTouch=minimalCover?MinimalGames.target(activity):0;
        this.focus=focus;
        poster=home==null?activity.posterStyle():null;
        portrait=ResponsiveLayout.from(activity).height>ResponsiveLayout.from(activity).width;
        ink=home!=null?home.style.text:poster!=null?poster.palette.textPrimary:SettingsUi.TEXT;
        muted=home!=null?home.style.secondary:poster!=null?poster.palette.textSecondary:SettingsUi.MUTED;
        gap=cover!=null?cover.px(10):minimalCover?coverTouch/10:size(MaterialStyle.GAP,GAP);
        setTag(home==null?"pcstream:page":"material:page-pcstream");
        if(previous!=null && previous.startsWith(tag("stream-pc-")))restoreTag=previous;

        ScrollView scroll=compact?new CoverStreamScroll():new ScrollView(activity);
        if(!preview && home==null && activity.tvFocusColumn())scroll.setTag("browse:viewport");
        scroll.setVerticalScrollBarEnabled(cover!=null);
        if(cover!=null)scroll.setScrollbarFadingEnabled(false);
        scroll.setFillViewport(true);
        addView(scroll,new LayoutParams(-1,-1));
        LinearLayout body=column();
        body.setGravity(compact?Gravity.TOP:Gravity.CENTER_VERTICAL);
        int edge=compact?0:gap;
        body.setPadding(edge,0,edge,edge);
        scroll.addView(body);
        hero=new LinearLayout(activity);
        hero.setGravity(Gravity.CENTER_VERTICAL);
        int pad=compact?gap:size(MaterialStyle.PAD,GAME_GUTTER);
        hero.setPadding(pad,pad,pad,pad);
        if(cover!=null)hero.setBackground(cover.surface(home.style.card,false));
        else if(home!=null)hero.setBackground(home.surface(home.style.tile(0),false));
        else if(poster!=null)hero.setBackground(poster.surface(poster.palette.surface,0));
        else hero.setBackground(SettingsUi.surface(activity,SettingsUi.BACKGROUND,0));
        body.addView(hero,new LayoutParams(-1,-2));
        LinearLayout info=column();
        hero.addView(info,new LayoutParams(0,-2,1));
        if(cover==null)info.addView(label(home!=null?"当前电脑":"电脑串流",MaterialStyle.BODY,LABEL,muted));
        title=label("",MaterialStyle.TITLE,LIST_TITLE,ink);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        info.addView(title);
        state=label("",MaterialStyle.BODY,GAME_TOOL_LABEL,muted);
        state.setSingleLine(false);
        if(cover!=null){
            title.setPadding(gap/2,0,gap/2,0);
            state.setPadding(gap/2,0,gap/2,0);
        }
        info.addView(state);
        actions=new LinearLayout(activity);
        actions.setPadding(0,gap/2,0,0);
        info.addView(actions);
        if((!portrait || minimalCover) && cover==null){
            ImageView display=new ImageView(activity);
            display.setImageDrawable(new MaterialSymbol("pcstream",home!=null?home.style.ink(0):muted,
                    home!=null?home.style.tile(0):poster!=null?poster.palette.surface:SettingsUi.BACKGROUND,ink,true));
            // Leave room for three actions, including a late resume action, even
            // when a desktop-sized illustration would consume most of the row.
            if(minimalCover && !preview){
                display.setContentDescription("更多串流操作");
                display.setOnClickListener(v->streamOptions());
                display.setFocusable(false);
            }
            hero.addView(display,minimalCover?new LayoutParams(0,coverTouch,.235f)
                    :new LayoutParams(size(265,GALLERY_CARD_WIDTH),size(152,SHELF_CARD_WIDTH)));
        }
        computerLabel=heading(body,"我的电脑");
        hostRail=compact?new CoverHostRail():new HorizontalScrollView(activity);
        hostRail.setHorizontalScrollBarEnabled(cover!=null);
        if(compact)hostRail.setFocusable(false);
        shelf=new LinearLayout(activity);
        shelf.setBaselineAligned(false);
        hostRail.addView(shelf);
        body.addView(hostRail);
        toolLabel=heading(body,"串流工具");
        tools=new LinearLayout(activity);
        body.addView(tools);
        button(tools,2,"stream-settings","串流设置",()->launch(new Intent(activity,StreamSettings.class)));
        button(tools,2,"stream-controller","连接手柄",()->launch(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)));
        button(tools,2,"stream-help","使用帮助",()->SettingsUi.dialog(activity).setTitle("电脑串流")
                .setMessage("让电脑和悦伴连接同一局域网，在电脑上启动 Sunshine。选择电脑，在 Sunshine 中输入悦伴显示的 PIN。配对后即可打开桌面或游戏。")
                .setPositiveButton("知道了",null).show());
        reset();
        if(preview){
            setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        }
    }

    private void streamOptions(){
        GameCenterUi ui=new GameCenterUi(activity);
        GameCenterUi.Panel panel=ui.new Panel("电脑串流",false);
        LinearLayout list=panel.scrollBody();
        for(List<View> row:rows)for(View action:row){
            if(!action.isEnabled() || row==rows.get(1) && !tag("stream-add").equals(action.getTag()))continue;
            TextView option=ui.action(((TextView)action).getText().toString(),()->{
                panel.dismiss();
                if(action.isAttachedToWindow() && action.isEnabled())action.performClick();
            });
            ui.addRow(list,option);
        }
        panel.open(list.getChildAt(0));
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
        if(cover!=null){
            int size=classic==MaterialStyle.TITLE?36:classic==MaterialStyle.SECTION?29:26;
            TextView v=home.label(value,classic,color);
            v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    cover.px(size)*Math.max(1f,getResources().getConfiguration().fontScale));
            v.setIncludeFontPadding(false);
            if(classic==MaterialStyle.SECTION)v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            return v;
        }
        if(home!=null)return home.label(value,portrait?classic:home.tv.dim(classic,classic+3),color);
        TextView v=new TextView(activity);
        v.setText(value);v.setTextColor(color);
        if(minimalCover){
            float ratio=classic==MaterialStyle.TITLE?.36f:classic==MaterialStyle.SECTION?.29f:.26f;
            v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    coverTouch*ratio*Math.max(1f,getResources().getConfiguration().fontScale));
            v.setIncludeFontPadding(false);
        }else if(poster!=null)v.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,poster.tokens.font(ambient));
        else v.setTextSize(classic);
        v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return v;
    }
    private TextView heading(LinearLayout body,String value){
        TextView v=label(value,MaterialStyle.SECTION,SECTION,ink);
        boolean compact=cover!=null || minimalCover;
        v.setPadding(gap/2,compact?gap/2:gap,0,compact?0:gap/3);
        body.addView(v);
        return v;
    }

    // A scrollable strip still needs to show the first PC and its add action
    // together when the system narrows the usable cover window.
    private final class CoverHostRail extends HorizontalScrollView {
        CoverHostRail(){super(activity);}
        @Override protected void onMeasure(int width,int height){
            int available=MeasureSpec.getSize(width);
            if(available>0){
                int cell=minimalCover?Math.max(coverTouch,available/2-2*(gap/2))
                        :Math.max(cover.px(100),Math.min(cover.px(280),available/2-2*(gap/2)));
                for(int i=0;i<shelf.getChildCount();i++){
                    View v=shelf.getChildAt(i);
                    if(v.getLayoutParams().width!=cell){
                        v.getLayoutParams().width=cell;
                        shelf.forceLayout();
                    }
                }
            }
            super.onMeasure(width,height);
        }
    }

    // Re-evaluate on viewport, discovery and text changes. Never shrink actions
    // to make room for section labels. A short viewport scrolls to a whole row.
    private final class CoverStreamScroll extends ScrollView {
        CoverStreamScroll(){super(activity);}
        @Override protected void onMeasure(int width,int height){
            if(minimalCover){
                // The cover scrolls the entire pane. Keep both section titles visible.
                LinearLayout info=(LinearLayout)hero.getChildAt(0);
                info.getChildAt(0).setVisibility(MeasureSpec.getSize(height)<4*coverTouch?GONE:VISIBLE);
                super.onMeasure(width,height);
                return;
            }
            super.onMeasure(width,height);
            if(getChildCount()==0 || MeasureSpec.getMode(height)==MeasureSpec.UNSPECIFIED)return;
            LinearLayout body=(LinearLayout)getChildAt(0);
            int w=MeasureSpec.makeMeasureSpec(getMeasuredWidth(),MeasureSpec.EXACTLY);
            int h=MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED);
            computerLabel.measure(w,h);toolLabel.measure(w,h);
            boolean hasHosts=hostRail.getVisibility()==VISIBLE;
            int used=hero.getMeasuredHeight()+(hasHosts?hostRail.getMeasuredHeight():0);
            int spare=getMeasuredHeight()-used;
            // The last button's bottom margin may sit below the viewport.
            int room=spare-tools.getMeasuredHeight()+gap/2;
            boolean showPC=hasHosts && room>=computerLabel.getMeasuredHeight();
            if(showPC)room-=computerLabel.getMeasuredHeight();
            boolean showTools=room>=toolLabel.getMeasuredHeight();
            // With enlarged fonts the tools may need scrolling. Keep the next
            // row just below the fold rather than exposing a cut-off label.
            int margin=room<0?Math.max(0,spare):0;
            LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)tools.getLayoutParams();
            if((computerLabel.getVisibility()==VISIBLE)!=showPC ||
                    (toolLabel.getVisibility()==VISIBLE)!=showTools || lp.topMargin!=margin){
                computerLabel.setVisibility(showPC?VISIBLE:GONE);
                toolLabel.setVisibility(showTools?VISIBLE:GONE);
                lp.topMargin=margin;
                body.forceLayout();
                super.onMeasure(width,height);
            }
        }
    }
    private String tag(String id){return (home==null?"pcstream:":"material:")+id;}
    private TextView button(LinearLayout parent,int band,String id,String value,Runnable action){
        TextView v=label(value,MaterialStyle.BODY,GAME_TOOL_LABEL,ink);
        v.setGravity(Gravity.CENTER);
        v.setPadding(gap/2,gap/2,gap/2,gap/2);
        LayoutParams lp;
        if(cover!=null || minimalCover){
            // Controls fill the row. Only the host list scrolls sideways, so a new
            // discovery or the resume action can never push a command off-screen.
            v.setMinHeight(minimalCover?Math.max(88,Math.round(coverTouch*.92f)):cover.px(100));
            v.setSingleLine(false);
            if(!minimalCover || band!=1)v.setEllipsize(null);
            lp=band==1?new LayoutParams(minimalCover?coverTouch:cover.px(280),-2):new LayoutParams(0,-2,1);
            if(minimalCover && id.equals("stream-retry")){
                v.setPadding(2*gap,0,2*gap,0);
                lp=new LayoutParams(-2,-2);
            }
        }else{
            v.setMinHeight(size(MaterialStyle.CONTROL_HEIGHT,ROW));
            boolean expand=band==2 || portrait && band==0;
            lp=new LayoutParams(expand?0:band==1?size(246,GALLERY_CARD_WIDTH+MIN_CELL):-2,-2,expand?1:0);
            if(band==1)lp.height=size(86,ROW+GAME_TOOL_HEIGHT);
            else if(!expand)v.setMinWidth(size(140,SHELF_CARD_WIDTH));
        }
        lp.setMargins(gap/2,gap/2,gap/2,gap/2);
        if(minimalCover)lp.topMargin=lp.bottomMargin=gap/4;
        // Insert computers before the permanent add action, in the same order as the focus row.
        parent.addView(v,band==1 && parent.getChildCount()>0?parent.getChildCount()-1:-1,lp);
        if(cover!=null){
            boolean main=id.equals("stream-open") || id.equals("stream-retry");
            if(main){
                v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                v.setTextColor(home.style.page);
            }
            int color=main?home.style.stroke:band==1?home.style.card:band==0?home.style.page:home.style.nav;
            home.bind(v,id,action,color);
            // Preserve the keyboard indicator on the filled primary action too.
            OnFocusChangeListener bound=v.getOnFocusChangeListener();
            v.setOnFocusChangeListener((view,on)->{
                bound.onFocusChange(view,on);
                view.setBackground(cover.surface(main && on?home.style.focus:color,on));
                if(main)v.setTextColor(on?home.style.text:home.style.page);
            });
            v.setBackground(cover.surface(color,false));
        }else if(home!=null)home.bind(v,id,action,band==1?home.style.card:home.style.nav);
        else{
            focus.accept(v,tag(id));
            if(poster!=null && (band==0 || minimalCover))
                v.setBackground(poster.states(band==0?poster.palette.surfaceRaised:poster.palette.surface));
            v.setFocusableInTouchMode(!minimalCover);
            if(!preview)v.setOnClickListener(view->action.run());
        }
        rows.get(band).add(parent.indexOfChild(v),v);
        return v;
    }
    private void reset(){
        hosts.clear();runningApps.clear();selected=null;primary=null;resume=null;resumeHost=null;resumeApp=0;
        shelf.removeAllViews();rows.get(1).clear();
        if(cover==null)button(shelf,1,"stream-add","＋ 添加电脑",this::addComputer);
        else hostRail.setVisibility(GONE);
        actions.removeAllViews();rows.get(0).clear();
        button(actions,0,"stream-retry",discoveryOff()?"打开功能管理":"重新搜索",()->{
            if(discoveryOff()){showDisabledHint();return;}
            disconnect();connect();
        });
        if(cover!=null)button(actions,0,"stream-add","＋ 添加电脑",this::addComputer);
        describe();
    }
    private void addComputer(){
        if(discoveryOff()){showDisabledHint();return;}
        launch(new Intent(activity,AddComputerManually.class));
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
        if(!portrait || home==null || cover!=null)return;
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
            View addAction=cover!=null?actions.findViewWithTag(tag("stream-add")):null;
            boolean adding=addAction!=null && addAction.hasFocus();
            actions.removeAllViews();rows.get(0).clear();
            if(cover!=null){
                hostRail.setVisibility(VISIBLE);
                TextView add=button(shelf,1,"stream-add","＋ 添加电脑",this::addComputer);
                if(adding)add.requestFocusFromTouch();
            }
            primary=button(actions,0,"stream-open","进入电脑",this::activate);
            button(actions,0,"stream-manage","电脑管理",()->open(true));
            if(retryFocused && !adding)primary.requestFocusFromTouch();
        }
        hosts.put(pc.uuid,pc);
        if(resumable(pc))runningApps.put(pc.uuid,pc.runningGameId);
        else runningApps.remove(pc.uuid);
        TextView card=shelf.findViewWithTag(tag(id));
        if(card==null){
            String uuid=pc.uuid;
            card=button(shelf,1,id,"",()->{selected=uuid;describe();activate();});
            if(minimalCover)card.setOnLongClickListener(v->{selected=uuid;describe();open(true);return true;});
            card.setSingleLine(false);
            if(minimalCover)card.setMaxLines(2);
            else if(cover==null)card.setLines(2); // setMinLines would replace the physical touch minimum.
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
        if(minimalCover)for(View item:rows.get(1))item.setSelected(pc!=null && tag("stream-pc-"+selected).equals(item.getTag()));
        updateResume(pc);
        title.setText(pc==null?"寻找局域网电脑":pc.name);
        String hint=minimalCover?"在同一网络启动 Sunshine，或手动添加。":"请在同一网络的电脑上启动 Sunshine，或手动添加电脑。";
        state.setText(pc==null?hint:status(pc));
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
        if(activity==null || preview || visible==showing)return;
        visible=showing;
        if(showing){reset();connect();}else disconnect();
    }
    @Override protected void onDetachedFromWindow(){
        visible=false;disconnect();super.onDetachedFromWindow();
    }
}
