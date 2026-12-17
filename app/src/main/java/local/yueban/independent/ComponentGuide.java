package local.yueban.independent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Plain-language, read-only presentation of existing installation and runtime evidence. */
final class ComponentGuide {
 enum Tone { NEUTRAL, GOOD, ATTENTION, UNKNOWN }
 static final class Card {
  final String id,title,purpose,status,description,actionLabel;
  final Tone tone;
  final boolean actionAvailable;
  Card(String id,String title,String purpose,String status,String description,String actionLabel,Tone tone,boolean actionAvailable){
   this.id=id;this.title=title;this.purpose=purpose;this.status=status;this.description=description;this.actionLabel=actionLabel;this.tone=tone;this.actionAvailable=actionAvailable;
  }
 }
 static final class Result {
  final String headline,description;
  final List<Card> cards;
  Result(String headline,String description,List<Card> cards){this.headline=headline;this.description=description;this.cards=Collections.unmodifiableList(new ArrayList<>(cards));}
  Card getCard(String id){for(Card card:cards)if(card.id.equals(id))return card;throw new IllegalArgumentException("Unknown component: "+id);}
 }
 static Result build(AdvancedComponentStatus.Snapshot inventory,RuntimeDiagnosis.Result runtime,boolean checking){
  List<Card> cards=new ArrayList<>();
  if(inventory==null){
   for(String id:new String[]{"control","shizuku","quark","games"})cards.add(card(id,"正在查看","稍等片刻，正在查看是否已安装。","请稍候",Tone.UNKNOWN,false));
   return new Result("正在查看你的组件","正在检查本机已安装的组件。",cards);
  }
  RuntimeDiagnosis.Result observations=checking?null:runtime;
  cards.add(control(inventory.control,observations));
  cards.add(shizuku(inventory.shizuku,observations));
  cards.add(ordinary("quark",inventory.quark));
  boolean gameUnknown=false;
  if(!inventory.emulators.installed)for(AdvancedComponentStatus.Item emulator:inventory.emulatorDetails)gameUnknown|=emulator.state==AdvancedComponentStatus.State.UNKNOWN;
  cards.add(gameUnknown?card("games","暂时无法确认","暂时无法确认游戏模拟器是否已安装。","查看游戏设置",Tone.UNKNOWN,true):ordinary("games",inventory.emulators));
  boolean requiredProblem=false;
  if(!checking&&runtime!=null)for(RuntimeDiagnosis.Item item:runtime.items)if(item.required&&(item.state==RuntimeDiagnosis.State.ERROR||item.state==RuntimeDiagnosis.State.AUTH_REQUIRED))requiredProblem=true;
  for(Card c:cards)requiredProblem|=c.tone==Tone.ATTENTION;
  if(requiredProblem)return new Result("有功能需要你处理","按下方提示处理对应功能，不必重新安装悦伴。",cards);
  boolean installed=inventory.control.installed||inventory.shizuku.installed||inventory.quark.installed||inventory.emulators.installed;
  boolean uncertain=inventory.control.state==AdvancedComponentStatus.State.UNKNOWN||inventory.shizuku.state==AdvancedComponentStatus.State.UNKNOWN||inventory.quark.state==AdvancedComponentStatus.State.UNKNOWN||gameUnknown;
  if(installed)return new Result("组件已安装，部分功能还需确认","先看每项提示；不使用的功能不用配置。",cards);
  if(uncertain)return new Result("部分组件还需要确认","暂时无法确定安装或运行情况，不代表已经故障。",cards);
  return new Result("按需添加组件","只装你需要的组件，不必把下面全部装齐。",cards);
 }
 private static Card control(AdvancedComponentStatus.Item item,RuntimeDiagnosis.Result runtime){
  Card blocked=precondition("control",item);if(blocked!=null)return blocked;
  if(item.state==AdvancedComponentStatus.State.AUTHORIZATION||state(runtime,"remote_permission")==RuntimeDiagnosis.State.AUTH_REQUIRED)
   return card("control","还差授权","使用副屏和遥控前，需要你允许相关权限。","去设置",Tone.ATTENTION,true);
  if(state(runtime,"bridge")==RuntimeDiagnosis.State.ERROR||state(runtime,"remote_binding")==RuntimeDiagnosis.State.ERROR)
   return card("control","连接需要处理","副屏或遥控连接没有准备好。","查看连接问题",Tone.ATTENTION,true);
  if(item.state==AdvancedComponentStatus.State.CONFIGURE)
   return card("control","已安装 · 待检查","进入初次设置，自动检查连接与授权。","去设置",Tone.NEUTRAL,true);
  if(state(runtime,"bridge")==RuntimeDiagnosis.State.NORMAL)
   return card("control","已连接","请确认副屏画面和遥控操作是否正常。","查看使用说明",Tone.UNKNOWN,true);
  return card("control","已安装","运行情况暂时无法自动检查，无需重复安装。","查看下一步",Tone.UNKNOWN,true);
 }
 private static Card shizuku(AdvancedComponentStatus.Item item,RuntimeDiagnosis.Result runtime){
  Card blocked=precondition("shizuku",item);if(blocked!=null)return blocked;
  RuntimeDiagnosis.State state=state(runtime,"shizuku");
  if(state==RuntimeDiagnosis.State.ERROR)return card("shizuku","暂未连接","设备连接助手暂未连接，请打开它查看。","去检查连接",Tone.ATTENTION,true);
  if(state==RuntimeDiagnosis.State.AUTH_REQUIRED)return card("shizuku","还差授权","连接助手已经启动，还需要你允许相关权限。","去授权",Tone.ATTENTION,true);
  if(state==RuntimeDiagnosis.State.NORMAL)return card("shizuku","已连接 · 已授权","连接和授权已确认，请在使用时确认副屏效果。","查看使用说明",Tone.GOOD,true);
  return card("shizuku","已安装","打开连接助手，确认是否已经启动。","查看启动步骤",Tone.UNKNOWN,true);
 }
 private static Card ordinary(String id,AdvancedComponentStatus.Item item){
  Card blocked=precondition(id,item);if(blocked!=null)return blocked;
  if(id.equals("quark"))return card(id,"已安装","打开夸克，检查账号状态。","查看夸克",Tone.UNKNOWN,true);
  return card(id,"已安装","选择游戏，再使用对应的模拟器打开。","查看游戏设置",Tone.NEUTRAL,true);
 }
 private static Card precondition(String id,AdvancedComponentStatus.Item item){
  if(item==null)return card(id,"暂时无法确认","还没有读到组件状态，请稍后重新查看。","重新查看",Tone.UNKNOWN,true);
  if(item.state==AdvancedComponentStatus.State.MISSING){
   String explanation=id.equals("control")?"需要副屏和遥控时再添加。":id.equals("shizuku")?"需要副屏控制时再添加。":id.equals("quark")?"只在你需要使用夸克网盘时安装。":"需要玩游戏时，再添加对应模拟器。";
   return card(id,"未安装 · 可选",explanation,id.equals("control")?"查看安装说明":"查看官方安装",Tone.NEUTRAL,true);
  }
  if(item.state==AdvancedComponentStatus.State.INCOMPATIBLE)return card(id,"暂不能使用","这个组件暂不支持使用，先查看处理说明。","检查组件",Tone.ATTENTION,true);
  if(!item.installed)return card(id,"需要检查",id.equals("quark")?"可能在使用已有网盘配置。可在系统应用设置中检查夸克。":"暂时无法确认组件是否已安装。","查看现有配置",Tone.UNKNOWN,true);
  // A missing signature or unreadable identity is not sufficient evidence for an installed component to be usable.
  if(id.equals("control")&&!item.trusted)return card(id,"需要检查","已找到组件，暂时无法确认是否可用。","检查组件",Tone.UNKNOWN,true);
  return null;
 }
 private static RuntimeDiagnosis.State state(RuntimeDiagnosis.Result runtime,String id){
  if(runtime!=null)for(RuntimeDiagnosis.Item item:runtime.items)if(item.id.equals(id))return item.state;
  return RuntimeDiagnosis.State.UNKNOWN;
 }
 private static Card card(String id,String status,String description,String action,Tone tone,boolean enabled){
  String title,purpose;
  switch(id){
   case "control":title="副屏与遥控";purpose="连接副屏，使用遥控器";break;
   case "shizuku":title="设备连接助手";purpose="支持副屏控制";break;
   case "quark":title="夸克网盘";purpose="访问你网盘里的影视资源";break;
   default:title="玩游戏";purpose="添加你需要的游戏模拟器";break;
  }
  return new Card(id,title,purpose,status,description,action,tone,enabled);
 }
}
