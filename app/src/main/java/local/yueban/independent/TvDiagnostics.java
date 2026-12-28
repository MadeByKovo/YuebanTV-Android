package local.yueban.independent;

import java.util.ArrayList;
import java.util.List;
import static java.lang.Boolean.*;
import static local.yueban.independent.TvDiagnostics.Action.*;
import static local.yueban.independent.TvDiagnostics.Tone.*;

/** Both surfaces use the same snapshot, labels, actions and severity. */
final class TvDiagnostics {
    enum Tone { OK, WAIT, ISSUE }
    enum Action {
        WIFI("连接 Wi-Fi"), QR("扫码配对"), MANAGE("管理遥控"), PERMISSION("辅助功能"),
        DETAILS("应用信息"), CROSS("测试返回键"), HOME_SETTINGS("选择桌面"),
        DEVELOPER("开发者选项"), ABOUT("关于手机"), DEBUG("无线调试设置"), CODE("本机输入"),
        PROBE("验证连接"), START("启动监听"), DISPLAY("外接屏幕"), UPDATE("版本与更新"),
        TEST_PHONE("测试手机遥控"), PAIRING("共用配对"), REPAIR("重新配对"),
        MANAGE_COVER("管理副屏"), SYSTEM_DISPLAY("显示设置"),
        RESCAN("重新检测");
        final String label;
        Action(String label){this.label=label;}
    }
    enum Id {
        LAN("局域网","Wifi",0,"phone"), PHONE("手机遥控","Smartphone",0,"phone"),
        ACCESS("跨应用遥控","ShieldCheck",0,"guard"), HOME("默认桌面","House",1,"remote"),
        WIRELESS("无线调试","Settings2",2,"phone"), PAIR("共用配对","ScanLine",2,"phone"),
        PANEL("HDMI 监听","Power",2,"guard"), HDMI("外接显示","Monitor",2,"play"),
        COVER("副屏扩展","Package",2,"apps");
        final String title,icon,art;
        final int step;
        Id(String title,String icon,int step,String art){this.title=title;this.icon=icon;this.step=step;this.art=art;}
    }
    static final class Item {
        final Id id;
        final String icon,title,value,headline,body,action,note;
        final Tone tone;
        final Action primary,extra;
        Item(Id id,String value,Tone tone,String headline,String body,String note,Action primary,Action extra){
            this.id=id; icon=id.icon; title=id.title;
            this.value=value;this.tone=tone;this.headline=headline;this.body=body;this.note=note;
            this.primary=primary;this.extra=extra;
            action="查看"+title+"与操作建议";
        }
    }
    final List<Item> items=new ArrayList<>();
    int issues;
    Id selected,origin;
    Item before;
    boolean reviewed;
    String model;
    boolean online;

    void begin(Id key){
        selected=origin=key;
        before=find(key);
        reviewed=false;
    }
    int index(){
        for(int i=0;i<items.size();i++)if(items.get(i).id==selected)return i;
        return 0;
    }
    Item find(Id id){
        for(Item item:items)if(item.id==id)return item;
        return null;
    }
    Item related(Id id){
        switch(id){
            case LAN:case ACCESS:return find(Id.PHONE);
            case PANEL:return find(Id.PAIR);
            case PAIR:return find(Id.WIRELESS);
            case HDMI:case COVER:return find(Id.PANEL)!=null?find(Id.PANEL):find(Id.HOME);
            case HOME:return find(Id.ACCESS);
            default:return find(Id.LAN);
        }
    }
    private void add(Id id,String value,Tone tone,String headline,String body,String note,Action primary,Action extra){
        items.add(new Item(id,value,tone,headline,body,note,primary,extra));
        if(tone==ISSUE)issues++;
    }
    void update(OrdinaryChecks s,boolean direction,Boolean cross){
        items.clear();issues=0;
        online=TRUE.equals(s.lan);
        model=s.model.isEmpty()?"悦伴主机":s.model;
        boolean paired=TRUE.equals(s.paired), enabled=TRUE.equals(s.remoteEnabled);
        boolean offline=FALSE.equals(s.lan);
        add(Id.LAN,online?"已连接":offline?"未连接":"待确认",online?OK:offline&&paired&&enabled?ISSUE:WAIT,
                online?"已取得局域网地址":offline?"尚未连接局域网":"网络状态待确认",
                online?"让遥控手机和主机连入同一家庭网络。\n若无法扫码，请检查访客网络隔离。":
                        "在主机上连接 Wi-Fi 或有线网络。\n仅使用本机桌面时可以跳过。",
                "本项检查主机地址，遥控手机能否访问需扫码验证。",WIFI,RESCAN);
        if(!paired){
            add(Id.PHONE,s.paired==null?"待确认":"未配对",WAIT,offline?"先连接家庭网络":"用另一台手机遥控",
                    offline?"主机和遥控手机连接同一家庭网络。\n返回本页，再选择「扫码配对」。":
                            "两台手机连接同一家庭网络。\n用另一台手机的相机扫描主机二维码。",
                    "仅在可信网络使用，勿分享二维码。只有一台手机可以跳过。",offline?WIFI:QR,offline?RESCAN:null);
        }else if(FALSE.equals(s.remoteEnabled)){
            add(Id.PHONE,"已暂停",WAIT,"配对仍然保留","在「管理遥控」中选择「开启遥控」。\n也可以保留暂停状态，继续使用桌面。",
                    "重新扫码会将遥控权限移交给新手机。",MANAGE,null);
        }else if(!s.canTestPhone()){
            boolean missing=online&&enabled&&FALSE.equals(s.listening);
            add(Id.PHONE,offline?"网络未连接":missing?"服务未就绪":"待确认",missing?ISSUE:WAIT,
                    offline?"先连接家庭网络":"已保存配对，等待连接",
                    offline?"主机断网时无法接收手机按键。\n恢复连接后，重新打开手机遥控网页。":
                            "等待几秒，再检查主机遥控服务。\n仍未就绪时，打开管理遥控查看连接。",
                    "配对记录不能证明手机当前在线。",offline?WIFI:MANAGE,RESCAN);
        }else{
            add(Id.PHONE,direction?"已收到按键":"待试按",direction?OK:WAIT,
                    direction?"已收到手机方向键":"试试手机方向键",
                    direction?"本次已收到遥控网页发来的方向键。\n在其他应用中遥控还需辅助功能。":
                            "请在已配对的手机网页上按一次方向键。\n实体遥控器和主机上的触摸不会计入。",
                    "换手机或切换网络后，请重新试按。",MANAGE,null);
        }
        boolean bound=TRUE.equals(s.bound), detached=FALSE.equals(s.bound)&&TRUE.equals(s.accessEnabled);
        boolean canTestReturn=bound && direction && !s.separateScreen;
        boolean failed=canTestReturn&&FALSE.equals(cross);
        boolean tested=canTestReturn&&TRUE.equals(cross);
        add(Id.ACCESS,failed?"返回无效":tested?"已确认返回":bound?"服务已连接":detached?"开启未连接":
                        FALSE.equals(s.accessEnabled)?"未开启":"待确认",
                failed||detached?ISSUE:bound?OK:WAIT,
                failed?"检查辅助功能连接":tested?"已确认跨应用返回":bound?"遥控服务已连接":detached?"已开启，服务未连接":"首次授权请在主机上操作",
                failed||detached?"检查「悦伴 · 手机遥控」是否已开启。\n等待几秒仍未连接时，可关闭再开启。":
                        bound&&s.separateScreen?"独立外接屏不支持系统返回键。\n请回主机屏幕测试，或在外屏用触控区。":
                        bound&&!direction?"选择「测试手机遥控」，在手机上按方向键。\n收到按键后，返回此项测试返回键。":
                        bound?"要验证跨应用遥控，打开系统设置后，\n在遥控手机上按一次返回键。":
                                "授权前手机只能遥控悦伴。请在主机的\n辅助功能中开启「悦伴 · 手机遥控」。",
                bound?"仅服务连接可自动检查，实际返回效果由你确认。":
                        "开启后按返回键复查。若开关受限，请查看「应用信息」右上角菜单。",
                canTestReturn&&!failed?CROSS:PERMISSION,!bound?DETAILS:!canTestReturn?RESCAN:failed?CROSS:PERMISSION);
        add(Id.HOME,TRUE.equals(s.home)?"悦伴":s.homeChooser?"未选择":FALSE.equals(s.home)?"其他桌面":"待确认",
                TRUE.equals(s.home)?OK:WAIT,TRUE.equals(s.home)?"悦伴是默认桌面":"按主页键回到哪里？",
                TRUE.equals(s.home)?"按主机的主页键可试用默认桌面。\n想恢复原桌面，重新选择主屏幕应用。":
                        "想按主页键回到悦伴，请在系统的\n主屏幕应用列表中选择「悦伴」。",
                "此处检查系统默认桌面。可保留原桌面，随时从图标打开悦伴。",HOME_SETTINGS,RESCAN);
        if(s.wirelessSupported)wireless(s);
        boolean wired=TRUE.equals(s.wired);
        add(Id.HDMI,wired?s.resolution.isEmpty()?"检测到有线屏":s.resolution:TRUE.equals(s.external)?"其他外接屏":
                        FALSE.equals(s.external)?"未连接":"待确认",wired?OK:WAIT,
                wired?"检测到有线显示器":TRUE.equals(s.external)?"尚未识别有线连接":"连接电视或显示器",
                wired?"打开「外接屏幕」查看输出诊断。\n在电视上确认信号源、画面大小和方向。":
                        TRUE.equals(s.external)?"当前检测到其他外接屏，可检查显示设置。\n使用 HDMI 时请接好转接器，再重新检测。":
                        "主机需支持 USB-C 视频输出。\n接好转接器和 HDMI，电视选对应输入。",
                "系统识别到显示器，不代表电视已有画面。未接线可以跳过。",
                TRUE.equals(s.external)?DISPLAY:RESCAN,TRUE.equals(s.external)?RESCAN:SYSTEM_DISPLAY);
        if(s.coverSupported){
            boolean installed=TRUE.equals(s.coverInstalled), active=installed&&TRUE.equals(s.coverEnabled);
            boolean invalid=FALSE.equals(s.coverInstalled)&&TRUE.equals(s.coverEnabled);
            add(Id.COVER,active?"已启用":installed&&FALSE.equals(s.coverEnabled)?"已安装未启用":
                            installed?"已安装":"未确认可用",invalid?ISSUE:active?OK:WAIT,
                    active?"副屏扩展已启用":installed?"管理副屏扩展":"检查副屏扩展",
                    installed?"点「管理副屏」检查启用开关。\n打开副屏后，折叠主机检查显示和触控。":
                            "在「版本与更新」点「输入安装码」。\n安装副屏扩展后回到本页，检查启用开关。",
                    "副屏扩展为可选功能，不影响普通桌面。",UPDATE,RESCAN);
        }
        if(find(selected)==null){
            selected=items.get(0).id;
            for(Item item:items)if(item.tone==ISSUE){selected=item.id;break;}
        }
    }
    static String entryHint(OrdinaryChecks s){
        return TRUE.equals(s.bound)&&!s.separateScreen?"单机操作先点「本机输入」，再打开配对码，点「悦伴输入」。":
                "单机可分屏输入。开启「悦伴 · 手机遥控」后可在主屏同屏输入。";
    }
    private void wireless(OrdinaryChecks s){
        boolean off=FALSE.equals(s.wirelessOn), on=TRUE.equals(s.wirelessOn);
        boolean devOff=FALSE.equals(s.developer)&&!on;
        boolean saved=!FALSE.equals(s.wirelessPaired) && ("paired".equals(s.wireless)||"disconnected".equals(s.wireless));
        boolean connected=!off&&"connected".equals(s.wireless);
        boolean ready=!off&&"ready".equals(s.panel);
        add(Id.WIRELESS,on?"已开启":devOff?"开发者选项未开":off?"未开启":"待确认",
                on?OK:WAIT,devOff?"先打开开发者选项":on?"无线调试已开启":"打开无线调试",
                devOff?"在「关于手机」中找到版本号或编译编号，\n连续点七次，按系统提示确认。":
                        on?"如需查看配对码，打开「无线调试设置」。\n选择「使用配对码配对设备」。":
                        "主机连接可信 Wi-Fi，在开发者选项中\n打开无线调试，核对并确认网络提示。",
                "如只用桌面或扫码遥控，可以跳过无线调试。",devOff?ABOUT:DEBUG,devOff?RESCAN:DEVELOPER);
        boolean disconnected=!off&&"disconnected".equals(s.wireless);
        String pairValue=off?"调试未开启":connected?"本次验证成功":disconnected?"本次未连通":
                saved?"已保存配对":"unpaired".equals(s.wireless)?"未配对":"待确认";
        boolean probe=TRUE.equals(s.identity)&&!off&&!devOff;
        add(Id.PAIR,pairValue,connected?OK:disconnected?ISSUE:WAIT,
                off?"先开启无线调试":connected?"本次连接验证成功":disconnected?"检查无线调试连接":saved?"验证已有配对":"悦伴和 HDMI 共用配对",
                off||devOff?find(Id.WIRELESS).body:
                        connected?"本次已用现有配对连通主机。\n请另外查看 HDMI 监听状态。":
                        probe?"保持无线调试开启，点击「验证连接」。\n若连接失败，点「重新配对」获取新配对码。":
                        "主机选「使用配对码配对设备」并保持显示。\n在遥控手机点「填写配对码」，输入端口和六位码。",
                off||devOff?"完成后返回此页重新检测。":probe?"仅需检查现有连接时，无需重新配对。":entryHint(s),
                probe?PROBE:devOff?ABOUT:DEBUG,off||devOff?RESCAN:probe?REPAIR:CODE);
        boolean busy=!off&&"busy".equals(s.panel), starting=!off&&"starting".equals(s.panel);
        boolean previousReady="previous-ready".equals(s.panel), previousBusy="previous-busy".equals(s.panel);
        boolean canStart=probe&&!FALSE.equals(s.wirelessPaired)&&(saved||connected)&&!ready&&!starting&&!busy;
        boolean noPort=!off&&"no-port".equals(s.panel), failed=!off&&"failed".equals(s.panel);
        boolean unconfirmed=!off&&"unconfirmed".equals(s.panel);
        add(Id.PANEL,off?"调试未开启":ready?"监听已就绪":busy?"监听被占用":starting?"正在启动":
                        noPort?"未找到连接端口":failed?"连接失败":unconfirmed?"未收到监听回执":
                        previousReady?"上次已就绪":previousBusy?"上次被占用":"disabled".equals(s.panel)?"未启用":"待确认",
                ready?OK:busy||noPort||failed||unconfirmed?ISSUE:WAIT,ready?"HDMI 监听已就绪":busy?"监听暂时被占用":"检查内屏自动控制",
                off||devOff?find(Id.WIRELESS).body:
                        noPort?"未发现本机无线调试端口。\n点「共用配对」检查连接，返回后重试。":
                        failed?"监听未能连通主机。点「共用配对」\n验证连接，若配对失效请重新配对。":
                        unconfirmed?"已连通主机，但未确认监听启动。\n请稍后重试，仍无响应时检查共用配对。":
                        canStart&&(previousReady||previousBusy)?"上次监听结果已过期。点击「启动监听」\n用现有配对重新确认，或暂时跳过。":
                        busy?"检查其他内屏控制服务是否正在运行。\n处理冲突后，稍等 15 秒再重新检测。":
                        ready?"接线后检查电视画面和主机内屏。\n拔线后请确认内屏能重新亮起。":
                        canStart?"使用现有配对启动主机内屏监听。\n无法启动时，先验证共用配对。":
                        starting?"正在启动监听，请稍后重新检测。\n此时无需再次配对。":
                        "点「共用配对」，验证连接或完成配对。\n返回此项后再点「启动监听」。",
                "监听状态和电视画面分开检查。",canStart?START:ready||starting||busy?RESCAN:
                        devOff?ABOUT:off?DEBUG:PAIRING,
                canStart?PAIRING:off||devOff?RESCAN:!ready&&!starting&&!busy?DEBUG:null);
    }
}
