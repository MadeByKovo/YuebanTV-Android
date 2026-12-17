package local.yueban.independent;
import android.os.Bundle;
/** A fresh observation, never a persisted health verdict. */
final class RuntimeSnapshot {
 final RuntimeCapabilities capabilities;
 final boolean reachable,known,authorized,ready,alive,automatic,failed,wireless,wirelessKnown; final int configured,bound; final long sampled; final String failure;
 private RuntimeSnapshot(Bundle b){capabilities=RuntimeCapabilities.parse(b);reachable=b.getBoolean("shizukuReachable");known=b.getBoolean("shizukuAuthorizationKnown");authorized=b.getBoolean("shizukuAuthorized");ready=b.getBoolean("controlReady");alive=b.getBoolean("bridgeAlive");automatic=b.getBoolean("automaticWireless");failed=b.getBoolean("runtimeFailure");wireless=b.getBoolean("wirelessConfigured");wirelessKnown=b.getBoolean("wirelessConfigurationKnown");configured=b.getInt("configuredCount");bound=b.getInt("boundCount");sampled=b.getLong("sampleElapsed");failure=b.getString("runtimeFailureMessage");}
 static RuntimeSnapshot parse(Bundle b,long now){
  if(b==null||!(b.get("protocol") instanceof Integer)||b.getInt("protocol")!=1||!(b.get("sampleElapsed") instanceof Long))throw new IllegalArgumentException("Unsupported status");
  long at=b.getLong("sampleElapsed");if(at<0||at>now||now-at>5000)throw new IllegalArgumentException("Stale status");
  for(String key:new String[]{"shizukuReachable","shizukuAuthorizationKnown","shizukuAuthorized","controlReady","bridgeAlive","automaticWireless","runtimeFailure","wirelessConfigured","wirelessConfigurationKnown"})if(!(b.get(key) instanceof Boolean))throw new IllegalArgumentException("Missing status");
  for(String key:new String[]{"configuredCount","boundCount"})if(!(b.get(key) instanceof Integer)||b.getInt(key)<0||b.getInt(key)>5)throw new IllegalArgumentException("Invalid service count");
  if(!(b.get("runtimeFailureMessage") instanceof String)||b.getString("runtimeFailureMessage").length()>512)throw new IllegalArgumentException("Invalid message");
  RuntimeSnapshot s=new RuntimeSnapshot(b);if(s.authorized&&(!s.known||!s.reachable)||s.ready&&(!s.alive||!s.reachable||!s.known||!s.authorized||s.failed))throw new IllegalArgumentException("Inconsistent status");return s;
 }
 String controlText(){if(failed)return "后台文件需要检查\n"+failure;if(!reachable)return "显示控制连接已断开\n本地播放、音量和播放按键不受影响。可点“恢复控制”；Shizuku 未运行时需先启动。";if(!known)return "正在确认控制授权\n尚未取得最新授权状态。";if(!authorized)return "控制授权未开启\n请在恢复页面完成 Shizuku 授权。";if(!ready||!alive)return "控制正在连接\n可以等待自动重连，或打开恢复控制。";return "显示控制已连接\n已启用 "+configured+" 项服务，观察到 "+bound+" 项绑定；具体操作仍需实际验证。";}
 String wirelessText(){return !wirelessKnown?"自动恢复监听状态尚未确认。":!wireless?"自动恢复监听未启用；保留当前选择。需要时可在恢复页面设置。":automatic?"自动恢复已开启；系统限制或授权失效仍可能需要手动处理。":"自动恢复已暂停；保留当前选择。";}
}
