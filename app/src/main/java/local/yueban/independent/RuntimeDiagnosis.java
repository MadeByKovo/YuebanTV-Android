package local.yueban.independent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Presentation-only interpretation of existing observations. No I/O, repair, cached health or protocol changes. */
final class RuntimeDiagnosis {
 enum State {
  NORMAL("正常"),ERROR("异常"),AUTH_REQUIRED("待授权"),DISABLED("未启用"),UNKNOWN("未确认"),CHECKING("检测中");
  final String label;State(String label){this.label=label;}
 }
 static final class Item {
  final String id,group,title,summary,source,passed,remaining,impact,action;
  final State state;final boolean required;final long sampled;
  Item(String id,String group,String title,State state,String summary,String source,String passed,String remaining,String impact,String action,boolean required,long sampled){
   this.id=id;this.group=group;this.title=title;this.state=state;this.summary=summary;this.source=source;this.passed=passed;this.remaining=remaining;this.impact=impact;this.action=action;this.required=required;this.sampled=sampled;
  }
 }
 static final class Result {
  final List<Item> items;final int normalCount,errorCount,pendingCount,disabledCount;final String overall;
  Result(List<Item> values){
   items=Collections.unmodifiableList(new ArrayList<>(values));int normal=0,error=0,pending=0,disabled=0;boolean requiredError=false,requiredPending=false;
   for(Item i:items){
    switch(i.state){case NORMAL:normal++;break;case ERROR:error++;break;case DISABLED:disabled++;break;default:pending++;}
    if(i.required){requiredError|=i.state==State.ERROR||i.state==State.AUTH_REQUIRED;requiredPending|=i.state==State.UNKNOWN||i.state==State.CHECKING;}
   }
   normalCount=normal;errorCount=error;pendingCount=pending;disabledCount=disabled;
   overall=requiredError?"必要检查有异常或待授权":requiredPending?"必要检查尚未确认":"已确认的必要检查正常";
  }
  Item getItem(String id){for(Item item:items)if(item.id.equals(id))return item;throw new IllegalArgumentException("Unknown diagnosis item: "+id);}
 }
 private static final String CORE="核心运行",REMOTE="遥控与输入",DISPLAY="显示与副屏",PRIVILEGE="Shizuku与特权能力",RECOVERY="自动恢复";
 private static Item item(String id,String group,String title,State state,String summary,String source,String passed,String remaining,String impact,String action,boolean required,long sampled){return new Item(id,group,title,state,summary,source,passed,remaining,impact,action,required,sampled);}
 static Result build(RuntimeSnapshot snapshot,long now,boolean checking,boolean coreObserved,boolean controlSelected,boolean installed212,String error){
  List<Item> list=new ArrayList<>();
  list.add(item("core",CORE,"悦伴页面响应",coreObserved?State.NORMAL:State.ERROR,coreObserved?"当前页面已响应；不代表影片播放已验证":"当前页面响应检查未通过","本页面当前响应检查",coreObserved?"已进入并更新状态页面":"无","影片读取、解码与播放尚未在本页测试","仅此页面的响应；不判断影片或游戏内容","refresh",true,now));
  boolean fresh=snapshot!=null&&snapshot.sampled>=0&&snapshot.sampled<=now&&now-snapshot.sampled<=5000;
  if(checking||!fresh){
   State state=checking?State.CHECKING:State.UNKNOWN;
   String reason=checking?"正在读取新的状态；不沿用旧正常结果":snapshot!=null?"上一次状态已过期或时间无效，请重新检测":installed212?"当前控制版本无法检测：控制212未提供悦伴可读的完整运行状态":error==null||error.isEmpty()?"未取得可核实的控制状态":error;
   String source=checking?"现有状态接口 · 请求中":snapshot!=null?"现有状态接口 · 旧快照不可作为当前证据":installed212?"已安装控制212；运行状态接口不可用":"现有状态接口 · 无有效快照";
   long at=snapshot==null?-1:snapshot.sampled;
   // Selection requests verification only; it never proves configuration or failure.
   boolean needsControlCheck=controlSelected||(snapshot!=null&&snapshot.configured>0);
   boolean needsRemoteCheck=snapshot!=null&&snapshot.capabilities.known&&snapshot.capabilities.configuredKnown&&snapshot.capabilities.configured;
   String remain=reason+"。未将缺失字段解释为正常或未启用。";
   list.add(item("remote_permission",REMOTE,"应用遥控授权",state,reason,source,"无新鲜授权证据",remain,"推荐流翻条及全局遥控","accessibility",needsRemoteCheck,at));
   list.add(item("remote_binding",REMOTE,"应用遥控连接",state,reason,source,"无新鲜绑定证据",remain,"推荐流翻条及全局遥控","refresh",needsRemoteCheck,at));
   list.add(item("remote_event",REMOTE,"遥控实际响应",state,"方向键、确认与翻条的实际事件尚未验证",source,"无实际事件结果",remain,"已适配应用中的实际遥控响应","advanced",false,at));
   list.add(item("bridge",DISPLAY,"高级控制桥连接",state,reason,source,"无新鲜握手证据",remain,"高级显示控制；不代表本地播放失效","recovery",needsControlCheck,at));
   list.add(item("display",DISPLAY,"内容显示器观察",state,reason,source,"无新鲜显示器证据",remain,"目标屏识别与点亮状态","refresh",false,at));
   list.add(item("display_event",DISPLAY,"副屏与HDMI实际响应",state,"画面输出与显示操作尚未实际验证",source,"无显示操作结果",remain,"副屏和HDMI真实画面、旋转及切换","advanced",false,at));
   list.add(item("shizuku",PRIVILEGE,"Shizuku通信与授权",state,reason,source,"无新鲜可达或授权证据",remain,"需要特权的控制操作","control",needsControlCheck,at));
   list.add(item("automatic",RECOVERY,"无线自动恢复",state,reason,source,"无新鲜配置与触发证据",remain,"中断后自动重连；手动入口保留","control",false,at));
   return new Result(list);
  }
  RuntimeSnapshot s=snapshot;RuntimeCapabilities cap=s.capabilities;long at=s.sampled;boolean requiredControl=s.configured>0;
  String source="现有控制状态接口 protocol 1 · 新鲜快照";
  String capSource=cap.known?"现有 capabilityProtocol 1 · 新鲜快照":"现有接口未提供完整能力字段";
  boolean remoteConfigured=cap.known&&cap.configuredKnown&&cap.configured;
  State permission=!cap.known||!cap.configuredKnown?State.UNKNOWN:!cap.configured?State.DISABLED:!cap.globalKnown?State.UNKNOWN:!cap.globalEnabled?State.AUTH_REQUIRED:State.NORMAL;
  String permissionText=permission==State.DISABLED?"应用遥控未启用；保留当前选择":permission==State.NORMAL?"已授权；授权不等于服务绑定或事件成功":permission==State.AUTH_REQUIRED?"应用遥控已配置，但系统辅助功能总开关未开启":"授权字段不足，无法确认";
  list.add(item("remote_permission",REMOTE,"应用遥控授权",permission,permissionText,capSource,permission==State.NORMAL?"已观察到应用遥控配置和系统辅助功能授权":"仅使用可读配置字段",permission==State.NORMAL?"实际绑定与遥控事件另行检查":permissionText,"应用遥控和推荐流翻条","accessibility",remoteConfigured,at));
  State binding=!remoteConfigured?permission==State.DISABLED?State.DISABLED:State.UNKNOWN:"UNBOUND".equals(cap.binding)?State.ERROR:"BOUND".equals(cap.binding)?State.NORMAL:State.UNKNOWN;
  if(remoteConfigured&&("MISSING".equals(cap.presence)||"DISABLED".equals(cap.presence)))binding=State.ERROR;
  list.add(item("remote_binding",REMOTE,"应用遥控连接",binding,binding==State.NORMAL?"已连接；仅绑定证据，实际事件未验证":binding==State.ERROR?"已配置的遥控服务未连接或组件不可用":binding==State.DISABLED?"未启用应用遥控，不计为异常":"服务绑定尚未确认",capSource,binding==State.NORMAL?"服务报告已绑定":"没有已连接证据","未注入或观察实际遥控事件","全局遥控或推荐流翻条","accessibility",remoteConfigured,at));
  list.add(item("remote_event",REMOTE,"遥控实际响应",permission==State.DISABLED?State.DISABLED:State.UNKNOWN,permission==State.DISABLED?"此可选能力未启用":"已授权或已连接都不代表实际按键成功",capSource,"未进行按键注入","方向键、确认、返回及翻条需在对应界面实际验证","真实输入响应；不判定现有页面按键失效","advanced",false,at));
  State bridge=s.failed?State.ERROR:s.ready&&s.alive?State.NORMAL:requiredControl?State.ERROR:State.UNKNOWN;
  list.add(item("bridge",DISPLAY,"高级控制桥连接",bridge,bridge==State.NORMAL?"已连接；当前握手有效，显示操作尚未验证":s.failed?"控制报告运行文件检查失败":requiredControl?"已启用控制服务，但桥连接未就绪":"桥尚未就绪，未观察到已启用的控制服务",source,s.ready&&s.alive?"桥存活且握手就绪":"未通过桥连接检查",s.failed?s.failure:"副屏和HDMI实际操作仍需验证","高级显示和特权控制；本地影音不依赖此桥","recovery",requiredControl,at));
  State display=!cap.known||cap.display<0?State.UNKNOWN:cap.displayOn?State.NORMAL:State.UNKNOWN;
  list.add(item("display",DISPLAY,"内容显示器观察",display,!cap.known?"当前接口未提供显示器字段":cap.display<0?"未确认目标显示器":cap.displayOn?"已识别点亮的内容屏；不证明画面输出正常":"内容屏未点亮；息屏不直接判为故障",capSource,cap.known&&cap.display>=0?"目标displayId="+cap.display:"无目标显示器证据","真实画面、HDMI及副屏操作未验证","显示目标识别与点亮状态","refresh",false,at));
  list.add(item("display_event",DISPLAY,"副屏与HDMI实际响应",State.UNKNOWN,"控制连接不等于实际画面或显示操作成功",source,"未执行显示操作或切屏","真实画面、旋转、外屏切换均需设备验收","副屏和HDMI实际使用","advanced",false,at));
  State privilege=!s.reachable?requiredControl?State.ERROR:State.UNKNOWN:!s.known?State.UNKNOWN:!s.authorized?State.AUTH_REQUIRED:State.NORMAL;
  list.add(item("shizuku",PRIVILEGE,"Shizuku通信与授权",privilege,!s.reachable?"状态接口报告Shizuku不可达，不能据此判断原因":!s.known?"Shizuku可达；授权尚未确认":!s.authorized?"Shizuku可达；控制授权未授予":"已连接、已授权；实际特权操作未验证",source,s.reachable?"状态接口报告Shizuku可达":"未取得可达证据",s.known&&s.authorized?"实际特权操作仍需验证":"请在Shizuku与控制配置中检查，悦伴不自动授权","需要Shizuku的高级控制操作","control",requiredControl,at));
  State auto=!s.wirelessKnown?State.UNKNOWN:!s.wireless||!s.automatic?State.DISABLED:State.UNKNOWN;
  list.add(item("automatic",RECOVERY,"无线自动恢复",auto,!s.wirelessKnown?"当前接口无法确认自动恢复配置":!s.wireless?"自动恢复监听未启用；不计为异常":!s.automatic?"自动恢复已暂停；保留当前选择":"自动恢复已开启；触发后的恢复效果未验证",source,s.wirelessKnown?"已读取自动恢复配置":"无配置证据","本页未触发故障，也未验证自动重连事件","控制中断后的自动恢复，不影响手动恢复入口","control",false,at));
  return new Result(list);
 }
}
