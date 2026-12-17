package local.yueban.independent;
import android.os.Bundle;
/** Optional additive observations: no binding observation is a successful gesture. */
final class RuntimeCapabilities {
 final boolean known,configuredKnown,configured,globalKnown,globalEnabled,displayOn;
 final String binding,presence;final int display;
 private RuntimeCapabilities(){known=false;configuredKnown=configured=globalKnown=globalEnabled=displayOn=false;binding=presence="UNKNOWN";display=-1;}
 private RuntimeCapabilities(Bundle b){known=true;configuredKnown=b.getBoolean("remoteConfiguredKnown");configured=b.getBoolean("remoteConfigured");globalKnown=b.getBoolean("accessibilityGlobalKnown");globalEnabled=b.getBoolean("accessibilityGlobalEnabled");displayOn=b.getBoolean("contentDisplayOn");display=b.getInt("contentDisplay");binding=b.getString("remoteBinding");presence=b.getString("remotePresence");}
 static RuntimeCapabilities parse(Bundle b){
  // Old peers remain usable; incomplete new observations become unknown, never healthy.
  if(!(b.get("capabilityProtocol") instanceof Integer)||b.getInt("capabilityProtocol")!=1)return new RuntimeCapabilities();
  for(String k:new String[]{"nativeAudioAvailable","remoteConfiguredKnown","remoteConfigured","accessibilityGlobalKnown","accessibilityGlobalEnabled","contentDisplayOn","nativeSwipeSupportedDisplay"})if(!(b.get(k) instanceof Boolean))return new RuntimeCapabilities();
  if(!(b.get("contentDisplay") instanceof Integer)||b.getInt("contentDisplay") < -1)return new RuntimeCapabilities();
  if(!java.util.Arrays.asList("BOUND","UNBOUND","UNKNOWN").contains(b.get("remoteBinding"))||!java.util.Arrays.asList("PRESENT","DISABLED","MISSING","UNKNOWN").contains(b.get("remotePresence")))return new RuntimeCapabilities();
  if(b.getBoolean("nativeSwipeSupportedDisplay")!=(b.getInt("contentDisplay")==0)||b.getInt("contentDisplay")==-1&&b.getBoolean("contentDisplayOn")||!b.getBoolean("remoteConfiguredKnown")&&b.getBoolean("remoteConfigured")||!b.getBoolean("accessibilityGlobalKnown")&&b.getBoolean("accessibilityGlobalEnabled"))return new RuntimeCapabilities();
  return new RuntimeCapabilities(b);
 }
 boolean needsPermission(){return known&&((configuredKnown&&!configured)||(globalKnown&&!globalEnabled));}
 String swipeText(){
  if(!known)return "原生翻条状态尚未确认；不据此判断功能失效。";
  if("MISSING".equals(presence)||"DISABLED".equals(presence))return "应用遥控组件缺失或停用，请检查副屏控制应用信息。";
  if(needsPermission())return "应用遥控辅助功能未开启；如需翻条，可打开下方系统设置。不会自动修改你的选择。";
  if(!configuredKnown||!globalKnown||!"PRESENT".equals(presence)||!"BOUND".equals(binding))return "应用遥控连接尚未确认；请先重新检查，持续未连接时再检查辅助功能设置。";
  if(display<0)return "应用遥控已连接；尚未确认内容屏幕。";
  if(display!=0)return "此内容屏暂不支持原生翻条；显示设置仍需原有控制连接。";
  if(!displayOn)return "内容屏幕未亮起；亮屏并打开已适配的推荐流后再试。";
  return "应用遥控已连接；主屏已适配的推荐流可尝试原生翻条，不依赖 Shizuku。具体页面、弹窗和实际响应仍需核对。";
 }
}
