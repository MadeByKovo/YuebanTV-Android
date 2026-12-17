package local.yueban.independent;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.LinkedHashSet;
import java.util.Set;
import rikka.shizuku.Shizuku;

/** Remembers user intent separately from the live daemon state. Never requests consent at boot. */
final class EdgeProtectionKeeper {
 interface Observer {void changed(boolean enabled,boolean busy,String state);}
 private static EdgeProtectionKeeper instance;
 static synchronized EdgeProtectionKeeper get(Context c){if(instance==null)instance=new EdgeProtectionKeeper(c.getApplicationContext());return instance;}
 private final SharedPreferences prefs;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final Set<Observer> observers=new LinkedHashSet<>();
 private final EdgeProtectionClient client;
 private boolean busy;private String state="waiting";private boolean restorePending;
 private final Runnable poll=new Runnable(){public void run(){if(!busy&&(enabled()||!observers.isEmpty()))client.refresh();main.postDelayed(this,15000);}};
 private EdgeProtectionKeeper(Context context){
  prefs=context.getSharedPreferences("airmouse_edge",0);
  client=new EdgeProtectionClient(context,new EdgeProtectionClient.Listener(){
   public void onState(String value){state=value;notifyObservers();if(restorePending){restorePending=false;if(enabled())client.enable(false);}}
   public void onError(String message){state="error:"+message;notifyObservers();}
   public void onBusy(boolean value){busy=value;notifyObservers();}
   public void onPermissionWait(){state="waiting:请确认 Shizuku 授权弹窗；副屏看不到时请展开手机";notifyObservers();}
  });
  Shizuku.addBinderReceivedListenerSticky(()->main.post(this::restore),main);
  Shizuku.addBinderDeadListener(()->main.post(()->{state="waiting:Shizuku 已断开，恢复运行后将重新连接";notifyObservers();}),main);
  main.postDelayed(poll,15000);
 }
 boolean enabled(){return prefs.getBoolean("enabled",false);}
 void observe(Observer o){observers.add(o);o.changed(enabled(),busy,state);}
 void remove(Observer o){observers.remove(o);}
 void refresh(){if(!busy)client.refresh();}
 void restore(){restorePending=enabled();if(!busy)client.refresh();}
 void setEnabled(boolean value){
  if(busy)return;
  if(!prefs.edit().putBoolean("enabled",value).commit()){state="error:无法保存开关，请重试";notifyObservers();return;}
  restorePending=false;
  if(value)client.enable(true);else client.disable();
  notifyObservers();
 }
 private void notifyObservers(){for(Observer o:new LinkedHashSet<>(observers))o.changed(enabled(),busy,state);}
 static String describe(String state){
  if("active".equals(state))return "保护正在运行";
  if("off".equals(state))return "保护已停止";
  if("waiting".equals(state))return "等待兼容飞鼠和 HDMI 连接";
  if(state.startsWith("error:"))return "尚未生效："+state.substring(6);
  if(state.startsWith("waiting:"))return state.substring(8);
  return state;
 }
}
