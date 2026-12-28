package local.yueban.independent;

import android.os.Bundle;
import static java.lang.Boolean.TRUE;
import static local.yueban.independent.TvDiagnostics.*;
import static local.yueban.independent.TvDiagnostics.Id.*;
import static local.yueban.independent.TvDiagnostics.Tone.*;

/** One visit. Reading status never accepts a permission, selects an app or advances setup. */
final class OrdinarySetupFlow {
    enum Screen { WELCOME, STEP, RESULTS, CHECKS, CONFIRM }
    Screen screen;
    Id current;
    final TvDiagnostics report=new TvDiagnostics();
    OrdinaryChecks state;
    boolean targeted,fromResults,direction;
    // Only ACCESS -> PHONE and PANEL -> PAIR have prerequisites. PAIR may
    // additionally open re-pairing instructions. Nothing opens on a state read.
    private Id parent;
    private boolean repairing;
    Boolean cross;
    int focus;
    OrdinarySetupFlow(boolean diagnose){
        screen=diagnose?Screen.CHECKS:Screen.WELCOME;
        targeted=diagnose;
    }

    void save(Bundle out){
        out.putString("guide.screen",screen.name());
        if(current!=null)out.putString("guide.item",current.name());
        if(report.selected!=null)out.putString("guide.row",report.selected.name());
        out.putBoolean("guide.single",targeted);
        out.putBoolean("guide.results",fromResults);
        out.putInt("guide.focus",focus);
        if(parent!=null)out.putString("guide.parent",parent.name());
        out.putBoolean("guide.repair",repairing);
        if(targeted && screen!=Screen.CONFIRM && report.before!=null && report.origin==report.selected){
            // Keep the user-facing comparison, never a permission/connection result.
            out.putString("guide.before",report.before.value);
            out.putString("guide.tone",report.before.tone.name());
            out.putBoolean("guide.review",report.reviewed);
        }
        // Never restore evidence about the previous connection or an unfinished launch.
    }
    void restore(Bundle in){
        if(in==null||!in.containsKey("guide.screen"))return;
        screen=Screen.valueOf(in.getString("guide.screen"));
        if(screen==Screen.CONFIRM)screen=Screen.STEP;
        if(in.containsKey("guide.item"))current=Id.valueOf(in.getString("guide.item"));
        if(in.containsKey("guide.row"))report.selected=Id.valueOf(in.getString("guide.row"));
        targeted=in.getBoolean("guide.single");
        fromResults=in.getBoolean("guide.results");
        focus=in.getInt("guide.focus");
        if(in.containsKey("guide.parent"))parent=Id.valueOf(in.getString("guide.parent"));
        repairing=in.getBoolean("guide.repair");
        if(targeted && report.selected!=null && in.containsKey("guide.before")){
            report.origin=report.selected;
            report.before=new Item(report.origin,in.getString("guide.before"),Tone.valueOf(in.getString("guide.tone")),
                    "","","",Action.RESCAN,null);
            report.reviewed=in.getBoolean("guide.review");
        }
    }
    void update(OrdinaryChecks next){
        if(!next.sameRemote(state))direction=false;
        if(!direction || !TRUE.equals(next.bound) || next.separateScreen)cross=null;
        state=next;
        report.update(next,direction,cross);
        if(screen==Screen.CONFIRM && (!direction||!TRUE.equals(next.bound)||next.separateScreen))screen=Screen.STEP;
        if(report.origin!=report.selected)report.reviewed=false;
        if(screen==Screen.STEP && report.find(current)==null){
            parent=null;repairing=false;focus=0;
            screen=targeted?Screen.CHECKS:Screen.RESULTS;
        }
    }
    boolean receiveDirection(boolean phoneKey){
        if(!phoneKey || screen!=Screen.STEP || current!=PHONE || !state.canTestPhone())return false;
        direction=true;
        report.update(state,true,cross);
        if(targeted && parent==null)review();
        focus=0;
        return true;
    }
    void inspect(int index){
        if(screen!=Screen.CHECKS || index<0 || index>=report.items.size())return;
        current=report.items.get(index).id;
        report.begin(current);
        screen=Screen.STEP;targeted=true;focus=0;
    }
    void review(){
        screen=Screen.CHECKS;
        report.reviewed=report.before!=null && report.origin==report.selected;
        focus=0;
    }
    void afterAction(Action action){
        focus=0;
        if(action==Action.CROSS && direction && TRUE.equals(state.bound) && !state.separateScreen)screen=Screen.CONFIRM;
        else if(targeted)report.reviewed=report.before!=null && report.origin==report.selected;
    }
    void answer(boolean worked){
        if(screen!=Screen.CONFIRM)return;
        cross=worked;
        report.update(state,direction,cross);
        if(targeted)review();else screen=Screen.STEP;
        focus=0;
    }
    private boolean inTour(Id id){
        return id!=COVER && id!=LAN && report.find(id)!=null;
    }
    void advance(){
        focus=0;
        if(leaveChild())return;
        if(targeted){review();return;}
        int start=screen==Screen.WELCOME?0:current.ordinal()+1;
        for(Id next:Id.values())if(next.ordinal()>=start && inTour(next)){
            screen=Screen.STEP;current=next;return;
        }
        screen=Screen.RESULTS;
    }
    void checks(){
        fromResults=screen==Screen.RESULTS;
        targeted=true;screen=Screen.CHECKS;focus=0;
        report.reviewed=false;report.before=null;report.origin=null;report.selected=null;
        report.update(state,direction,cross);
    }
    boolean back(){
        focus=0;
        if(screen==Screen.CONFIRM){screen=Screen.STEP;return true;}
        if(screen==Screen.CHECKS){
            if(!fromResults)return false;
            targeted=fromResults=false;screen=Screen.RESULTS;return true;
        }
        if(screen==Screen.WELCOME)return false;
        if(leaveChild())return true;
        if(targeted){screen=Screen.CHECKS;return true;}
        int index=screen==Screen.RESULTS?Id.values().length:current.ordinal();
        while(--index>=0)if(inTour(Id.values()[index])){
            screen=Screen.STEP;current=Id.values()[index];return true;
        }
        screen=Screen.WELCOME;current=null;return true;
    }
    private int done(){
        int flags=direction?1:0;
        if(TRUE.equals(state.home))flags|=2;
        if(TRUE.equals(state.wired))flags|=4;
        return flags;
    }
    private boolean forwardFirst(){
        return !repairing && (!targeted || parent!=null) && report.find(current).tone==OK;
    }

    boolean openChild(Action action){
        if(screen!=Screen.STEP || repairing)return false;
        if(action==Action.REPAIR && current==PAIR){
            repairing=true;
        }else if(parent==null && action==Action.TEST_PHONE && current==ACCESS){
            parent=current;current=PHONE;
        }else if(parent==null && action==Action.PAIRING && current==PANEL && report.find(PAIR)!=null){
            parent=current;current=PAIR;
        }else return false;
        focus=0;
        return true;
    }
    private boolean leaveChild(){
        if(repairing){repairing=false;return true;}
        if(parent==null)return false;
        current=parent;parent=null;
        // On the tour, Continue can be the first button before the actual
        // cross-app test has been performed. Offer that test on return.
        if(current==ACCESS && forwardFirst() && report.find(ACCESS).primary==Action.CROSS)focus=1;
        return true;
    }
    private Action primary(){
        if(repairing)return report.find(WIRELESS).primary;
        if(current==ACCESS && TRUE.equals(state.bound) && !direction && !state.separateScreen)return Action.TEST_PHONE;
        if(current==ACCESS && TRUE.equals(state.bound) && state.separateScreen)return Action.RESCAN;
        if(current==COVER && TRUE.equals(state.coverInstalled))return Action.MANAGE_COVER;
        if(current==HDMI && TRUE.equals(state.external) && !TRUE.equals(state.wired))return Action.SYSTEM_DISPLAY;
        return report.find(current).primary;
    }
    private Action extra(){
        if(repairing)return Boolean.FALSE.equals(state.wirelessOn) || primary()==Action.ABOUT?Action.RESCAN:Action.CODE;
        if(current==ACCESS && TRUE.equals(state.bound) && state.separateScreen)return Action.PERMISSION;
        Item item=report.find(current);
        if(item.extra==null && targeted && primary()!=Action.RESCAN)return Action.RESCAN;
        return item.extra;
    }
    Action action(int index){
        if(index==2)return extra();
        return (index==0)==forwardFirst()?null:primary();
    }
    static TvWizardPage waiting(boolean probe){
        return new TvWizardPage(0,0,false,"hero","Monitor",probe?"正在验证已有配对":"读取本机状态",
                probe?"正在验证连接":"正在检测本机",probe?"请保持无线调试开启，可按返回键取消。":"正在检查手机遥控、桌面和外接显示。",
                "","","","","",null);
    }
    TvWizardPage page(){
        if(screen==Screen.WELCOME)return new TvWizardPage(0,done(),report.online,"hero","Monitor",
                report.model+" · 本机检测完成","欢迎使用悦伴","按本机情况分步设置，每一步都可以跳过。",
                "","开始设置","ArrowRight","先用悦伴","",null);
        if(screen==Screen.RESULTS){
            java.util.ArrayList<String[]> rows=new java.util.ArrayList<>();
            for(Item item:report.items)if(inTour(item.id))
                rows.add(new String[]{item.icon,item.title,item.value,item.tone==OK?"yes":item.tone==ISSUE?"pending":""});
            return new TvWizardPage(2,done(),report.online,"summary","Info","设置结果","当前设置","",
                    "未设置的功能可稍后再开。进入故障排查，可单独复查每一项。",
                    "进入悦伴","ArrowRight","故障排查","Settings2",rows.toArray(new String[0][]));
        }
        if(screen==Screen.CONFIRM)return new TvWizardPage(0,done(),report.online,"phone","CircleHelp",
                "跨应用遥控 · 请确认","手机返回键有效吗？","如果在遥控网页按返回键后回到悦伴，\n请选择「已返回」。其他操作不计入。",
                "未试过可按返回键，保留原来的检测结果。","没有响应","","已返回","Check",null);
        Item item=report.find(current);
        boolean first=forwardFirst();
        Action main=primary(),shortcut=extra();
        if(repairing){
            boolean canEnter=shortcut==Action.CODE;
            return new TvWizardPage(current.step,done(),report.online,"phone","ScanLine",
                    "共用配对 · 重新配对",canEnter?"使用新的配对码":"先开启无线调试",
                    canEnter?"打开无线调试，选择「使用配对码配对设备」。\n在遥控手机点「填写配对码」，输入端口和六位码。":
                            report.find(WIRELESS).body,
                    canEnter?TvDiagnostics.entryHint(state):"完成后返回此页重新检测。",
                    main.label,"","返回配对","",null,shortcut.label);
        }
        String next=parent==ACCESS?"返回跨应用":parent==PANEL?"返回监听":
                targeted?"返回检测":current==HDMI?"查看结果":first?"继续":"暂时跳过";
        String icon=item.tone==OK?"CircleCheck":item.tone==ISSUE?"CircleAlert":item.icon;
        String art=current==PHONE && direction?"phoneOK":current.art;
        String status=(targeted && report.reviewed && current==report.origin?"复查 · ":"")+item.title+" · "+item.value;
        return new TvWizardPage(current.step,done(),report.online,art,icon,status,
                item.headline,item.body,item.note,first?next:main.label,first?"ArrowRight":"",
                first?main.label:next,"",null,shortcut==null?"":shortcut.label);
    }
}
