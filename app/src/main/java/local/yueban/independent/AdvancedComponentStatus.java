package local.yueban.independent;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.Signature;
import android.os.Build;
import android.view.accessibility.AccessibilityManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Read-only inventory: no provider calls, launches, shell, permission changes or persisted health. */
final class AdvancedComponentStatus {
 static final String CONTROL="local.coverpanel", SHIZUKU="moe.shizuku.privileged.api";
 // Explicit archived 212 identities: production stability and isolated USB stability.
 // This new inventory policy does not change the existing control/provider call policies.
 static final String PRODUCTION_CONTROL_SHA256="1043a29d04c47fe8efe5ec8ed0075352b73702fb714f65edaea25321975fd754";
 static final String USB_CONTROL_SHA256="c3e0250afa06fc86cc6781777e4a9072fc2d6880b3120ea67ce3ebbc24d71cb1";
 static final String TERMUX="com.termux", QUARK="com.quark.yun.tv";
 static final String[] EMULATORS={"dev.eden.eden_emulator","org.ppsspp.ppsspp","com.github.stenzek.duckstation","com.retroarch.aarch64"};
 static final String[] EMULATOR_NAMES={"Eden · Switch","PPSSPP · PSP","DuckStation · PS1","RetroArch · 复古游戏"};
 static final String[] CONTROL_SERVICES={"local.coverpanel.CoverAccessibility","local.coverpanel.RecoveryAccessibility","local.coverpanel.WirelessRecoveryAccessibility"};
 enum State {
  MISSING("未安装"),CONFIGURE("已安装待配置"),AUTHORIZATION("需要授权"),READY("已就绪"),INCOMPATIBLE("版本不兼容"),UNKNOWN("状态未知");
  final String label; State(String label){this.label=label;}
 }
 static final class Item {
  final State state;
  final String label,detail,packageName,signer;
  final long version;
  final boolean installed,trusted,canOpen;
  Item(State state,String label,String detail,String packageName,long version,String signer,boolean installed,boolean trusted,boolean canOpen){this.state=state;this.label=label;this.detail=detail;this.packageName=packageName;this.version=version;this.signer=signer;this.installed=installed;this.trusted=trusted;this.canOpen=canOpen;}
 }
 static final class Snapshot {
  final Item control,shizuku,quark,emulators;
  final List<Item> emulatorDetails;
  Snapshot(Item control,Item shizuku,Item quark,List<Item> details){
   this.control=control;this.shizuku=shizuku;this.quark=quark;
   emulatorDetails=Collections.unmodifiableList(new ArrayList<>(details));
   int installed=0;for(Item item:details)if(item.installed)installed++;
   emulators=new Item(installed==0?State.MISSING:State.CONFIGURE,"游戏模拟器","已检测到 "+installed+" / "+details.size()+" 个候选。文件授权和实际运行状态请在游戏中心查看。","",0,"",installed>0,false,false);
  }
 }
 static final class ObservedPackage {
  final String name; final boolean installed,enabled,known;final long version;final String signer;
  ObservedPackage(String name,boolean installed,boolean enabled,boolean known,long version,String signer){this.name=name;this.installed=installed;this.enabled=enabled;this.known=known;this.version=version;this.signer=signer;}
 }
 static Snapshot inspect(Context context){
  Context c=context.getApplicationContext();
  ObservedPackage control=observe(c,CONTROL);
  Item controlItem=control(c,control);
  ObservedPackage shizuku=observe(c,SHIZUKU);
  Item shizukuItem=ordinary(shizuku,"Shizuku特权能力","仅确认管理器安装；不能据此确认 Shizuku 服务运行或控制授权。请进入初次设置检查；首次输入配对码后可在悦伴中连接。系统授权仍由你确认。");
  ObservedPackage quark=observe(c,QUARK),termux=observe(c,TERMUX);
  Item quarkItem=ordinary(quark,"夸克网盘","官方夸克 TV："+presence(quark)+"；旧后端 Termux："+presence(termux)+"。账号、Node/18080 后端和实际播放未检查；官方播放与原后端是不同路径。本中心不替换原后端。");
  if(!quark.installed&&termux.installed)quarkItem=new Item(State.UNKNOWN,quarkItem.label,quarkItem.detail,quarkItem.packageName,quarkItem.version,quarkItem.signer,false,false,false);
  List<Item> details=new ArrayList<>();
  for(int i=0;i<EMULATORS.length;i++)details.add(ordinary(observe(c,EMULATORS[i]),EMULATOR_NAMES[i],"仅检测安装；对应游戏文件、SAF 授权、关联与实际运行仍需配置和验证。"));
  return new Snapshot(controlItem,shizukuItem,quarkItem,details);
 }
 static String presence(ObservedPackage p){return !p.known?"未知":!p.installed?"未安装":!p.enabled?"已安装但停用":"已安装（版本 "+p.version+"）";}
 static Item ordinary(ObservedPackage p,String label,String detail){
  State state=!p.known?State.UNKNOWN:!p.installed?State.MISSING:State.CONFIGURE;
  return new Item(state,label,detail+(!p.enabled&&p.installed?" 此应用已停用，请在系统应用设置中确认。":""),p.name,p.version,p.signer,p.installed,false,p.installed&&p.enabled&&p.known);
 }
 static Item control(Context c,ObservedPackage p){
  String label="高级设备控制";
  if(!p.known)return item(p,State.UNKNOWN,label,"无法读取控制组件身份，未执行配置或安装。",false);
  if(!p.installed)return item(p,State.MISSING,label,"未检测到控制 App。仅可使用可信清单中已验证的兼容安装包。",false);
  if(p.signer.isEmpty())return item(p,State.UNKNOWN,label,"已安装，但无法确认当前签名；拒绝打开组件或提供更新。",false);
  if(!approvedControlSigner(p.signer))return item(p,State.INCOMPATIBLE,label,"控制签名不匹配；拒绝更新或打开此组件，不卸载、不清理数据。",false);
  if(p.version!=212){
   try{RuntimeStatusClient.verify(c);}
   catch(RuntimeException incompatible){return item(p,State.INCOMPATIBLE,label,"当前组件的身份或实时状态接口未通过验证，请检查安装来源。",false);}
   return item(p,State.CONFIGURE,label,"控制组件 "+p.version+" 身份和状态接口匹配。请进入初次设置自动检查连接、授权与服务绑定。",true);
  }
  if(!p.enabled)return item(p,State.CONFIGURE,label,"控制 212 已安装且签名匹配，但已停用。请在系统应用设置确认；无需重复安装。",true);
  boolean compatible=interfaceCompatible(c);
  if(!compatible)return item(p,State.INCOMPATIBLE,label,"控制 212 身份匹配，但现有音频/应用入口接口未通过结构检查；不执行更新。",false);
  Set<String> enabled=enabledControlServices(c);
  if(enabled==null)return item(p,State.UNKNOWN,label,"控制 212 已安装且接口结构匹配；系统授权列表无法读取。实际服务绑定与 Shizuku 可用性未知。",true);
  List<String> missing=new ArrayList<>();for(int i=0;i<2;i++){String name=CONTROL_SERVICES[i];if(!enabled.contains(name))missing.add(serviceLabel(name));}
  if(!missing.isEmpty())return item(p,State.AUTHORIZATION,label,"控制 212 已安装，无需重复安装。需要在 Android 辅助功能中检查："+join(missing)+"。授权必须由你确认；已启用也不等于服务已绑定。",true);
  return item(p,State.UNKNOWN,label,"控制 212 已安装、签名和接口结构匹配，基础控制与遥控辅助功能已列为启用。无线自动恢复："+(enabled.contains(CONTROL_SERVICES[2])?"已启用":"未启用（可选）")+"。实际绑定、Shizuku 服务与授权仍未知：212 的诊断接口仅向设备管家开放，悦伴不会绕过访问限制。请打开控制配置核验，不显示配置成功。",true);
 }
 static String serviceLabel(String name){if(name.endsWith("WirelessRecoveryAccessibility"))return "Shizuku 开机恢复（选择自动恢复时）";if(name.endsWith("RecoveryAccessibility"))return "悦伴应用遥控";return "副屏控制";}
 static String join(List<String> values){StringBuilder b=new StringBuilder();for(String value:values){if(b.length()>0)b.append("、");b.append(value);}return b.toString();}
 static boolean approvedControlSigner(String signer){return PRODUCTION_CONTROL_SHA256.equals(signer)||USB_CONTROL_SHA256.equals(signer);}
 static String identityLabel(String signer){return PRODUCTION_CONTROL_SHA256.equals(signer)?"已归档生产 212 身份":USB_CONTROL_SHA256.equals(signer)?"已归档 USB 212 身份":"未批准身份";}
 static Item item(ObservedPackage p,State state,String label,String detail,boolean trusted){return new Item(state,label,(trusted?identityLabel(p.signer)+"。":"")+detail,p.name,p.version,p.signer,p.installed,trusted,trusted&&p.enabled);}
 static ObservedPackage observe(Context c,String name){
  try{
   PackageManager pm=c.getPackageManager();PackageInfo p=pm.getPackageInfo(name,Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
   ApplicationInfo a=p.applicationInfo;
   String signer="";
   if(Build.VERSION.SDK_INT>=28&&p.signingInfo!=null&&!p.signingInfo.hasMultipleSigners()){
    Signature[] signatures=p.signingInfo.getApkContentsSigners();if(signatures!=null&&signatures.length==1)signer=BindingStatusAccess.digest(signatures[0].toByteArray());
   }
   int setting=pm.getApplicationEnabledSetting(name);
   boolean enabled=a!=null&&a.enabled&&setting!=PackageManager.COMPONENT_ENABLED_STATE_DISABLED&&setting!=PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER&&setting!=PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED;
   return new ObservedPackage(name,true,enabled,true,Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode,signer);
  }catch(PackageManager.NameNotFoundException absent){return new ObservedPackage(name,false,false,true,0,"");}
  catch(RuntimeException denied){return new ObservedPackage(name,false,false,false,0,"");}
 }
 static boolean interfaceCompatible(Context c){
  try{
   ProviderInfo p=c.getPackageManager().resolveContentProvider("local.coverpanel.audio",0);
   return p!=null&&CONTROL.equals(p.packageName)&&"local.coverpanel.AudioOutputProvider".equals(p.name)&&p.exported&&p.enabled&&!p.grantUriPermissions&&p.applicationInfo!=null&&p.applicationInfo.enabled;
  }catch(RuntimeException unavailable){return false;}
 }
 /** Android exposes enabled services here, not trusted cross-app onServiceConnected evidence. */
 static Set<String> enabledControlServices(Context c){
  try{
   AccessibilityManager manager=(AccessibilityManager)c.getSystemService(Context.ACCESSIBILITY_SERVICE);if(manager==null)return null;
   List<AccessibilityServiceInfo> infos=manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);if(infos==null)return null;
   Set<String> names=new HashSet<>();for(AccessibilityServiceInfo info:infos){ComponentName id=ComponentName.unflattenFromString(info.getId());if(id!=null&&CONTROL.equals(id.getPackageName()))names.add(id.getClassName());}
   return names;
  }catch(RuntimeException unavailable){return null;}
 }
}
