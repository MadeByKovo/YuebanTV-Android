package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Toast;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Both display settings routes share the same confirmation and recovery flow. */
final class SystemBarsSettings implements AutoCloseable {
 static final String BARS="全局上下栏自动隐藏";
 private final Activity host;
 private final BooleanSupplier active;
 private final Consumer<String> changed;
 private SystemBarsClient bars;
 private boolean checkingBars,barsBusy;
 SystemBarsSettings(Activity host,BooleanSupplier active,Consumer<String> changed){
  this.host=host;
  this.active=active;
  this.changed=changed;
 }
 void inspect(){
  if(barsBusy)return;
  if(bars==null)bars=new SystemBarsClient(host,new SystemBarsClient.Listener(){
   public void onBusy(boolean busy){
    barsBusy=busy;
    if(busy)changed.accept(checkingBars?"检查中…":"设置中…");
   }
   public void onPermissionWait(){changed.accept("等待授权");}
   public void onError(String message){
    changed.accept("重新检查");
    if(!canShowBars())return;
    AlertDialog.Builder dialog=SettingsUi.quickDialog(host,true)
      .setTitle(BARS).setMessage(message).setNegativeButton("返回",null)
      .setPositiveButton("重新检查",(d,w)->inspect());
    if(android.os.Build.VERSION.SDK_INT>=30&&!DisplayHelper.ready())
     dialog.setNeutralButton("无线调试配对",(d,w)->HongguoDisplay.showWirelessPairing(host));
    dialog.show();
   }
   public void onState(String policy,boolean saved){
    boolean hidden=SystemBarsClient.isEnabled(policy);
    changed.accept(hidden?"已开启":"未开启");
    if(!canShowBars())return;
    if(!checkingBars){
     Toast.makeText(host,hidden?"已开启全局上下栏自动隐藏":"已恢复开启前设置",Toast.LENGTH_SHORT).show();
     return;
    }
    showBarsDialog(hidden,saved,policy!=null&&!policy.isEmpty());
   }
  });
  checkingBars=true;
  bars.inspect();
 }
 private boolean canShowBars(){
  return !host.isFinishing()&&!host.isDestroyed()&&active.getAsBoolean();
 }
 private void showBarsDialog(boolean hidden,boolean saved,boolean custom){
  AlertDialog.Builder dialog=SettingsUi.quickDialog(host,true).setTitle(BARS).setNegativeButton("取消",null);
  if(hidden){
   if(saved)dialog.setMessage("已开启。所有应用的状态栏和导航栏会自动隐藏。从顶部或底部向内滑动可临时呼出。")
     .setPositiveButton("恢复开启前设置",(d,w)->{checkingBars=false;bars.restore();});
   else dialog.setMessage("系统已开启全局自动隐藏。悦伴没有开启前的备份，请通过原设置方式关闭。")
     .setNegativeButton("知道了",null);
  }else{
   dialog.setMessage("在所有应用中自动隐藏顶部状态栏和底部导航栏。从屏幕边缘向内滑动可临时呼出。"
     +"\n\n"+(custom?"现有自定义设置将由悦伴备份并替换。":"悦伴会保存当前设置。")
     +"断开外接屏或退出悦伴后仍生效，卸载前请回到这里恢复。部分设备可能不支持。")
     .setPositiveButton("开启自动隐藏",(d,w)->{checkingBars=false;bars.enable();});
  }
  dialog.show();
 }
 @Override public void close(){
  if(bars!=null)bars.close();
 }
}
