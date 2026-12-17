package local.yueban.independent;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.LinkedHashSet;
import java.util.Set;
import org.json.JSONObject;
import rikka.shizuku.Shizuku;

/** Saved intention is independent of the last observed system output. */
final class DefaultAudioKeeper {
 interface Observer {void changed();}
 private static DefaultAudioKeeper instance;
 static synchronized DefaultAudioKeeper get(Context c){if(instance==null)instance=new DefaultAudioKeeper(c.getApplicationContext());return instance;}
 private final SharedPreferences prefs;private final Handler main=new Handler(Looper.getMainLooper());
 private final Set<Observer> observers=new LinkedHashSet<>();private final DefaultAudioClient client;
 private boolean busy;private String state="尚未读取",current="尚未确认";
 private final Runnable poll=new Runnable(){public void run(){if(!busy&&(prefs.contains("mode")||!observers.isEmpty()))client.refresh();main.postDelayed(this,observers.isEmpty()?15000:3000);}};
 private DefaultAudioKeeper(Context context){
  prefs=context.getSharedPreferences("default_audio",0);
  if(!prefs.contains("priorityRouting"))prefs.edit().putInt("mode",0).putBoolean("priorityRouting",true).apply();
  client=new DefaultAudioClient(context,new DefaultAudioClient.Listener(){
   public void onState(String value){try{JSONObject result=new JSONObject(value);state=result.getString("state");current=result.getString("current");if(result.getInt("mode")!=mode()){client.setMode(mode(),false);}}catch(Exception e){state="响应异常，请刷新";current="尚未确认";}notifyObservers();}
   public void onError(String value){state=value;current="尚未确认";notifyObservers();}
   public void onBusy(boolean value){busy=value;notifyObservers();}
   public void onPermissionWait(){state="请确认 Shizuku 授权；副屏看不到弹窗时请展开手机";notifyObservers();}
  });
  Shizuku.addBinderReceivedListenerSticky(()->main.post(()->{if(!busy&&prefs.contains("mode"))client.setMode(mode(),false);}),main);
  Shizuku.addBinderDeadListener(()->main.post(()->{current="尚未确认";state="Shizuku 已断开；恢复后重新应用已保存的默认设备";notifyObservers();}),main);
  main.postDelayed(poll,3000);
 }
 int mode(){int value=prefs.getInt("mode",0);return value>=0&&value<=3?value:0;}
 boolean busy(){return busy;}
 String description(){return "已保存默认："+DefaultAudioPolicy.LABELS[mode()]+"\n当前输出："+current+"\n"+(busy?"正在连接 / 应用…":state);}
 void observe(Observer o){observers.add(o);o.changed();}
 void remove(Observer o){observers.remove(o);}
 void refresh(){if(!busy)client.refresh();}
 void setMode(int value){
  if(busy)return;DefaultAudioPolicy.validate(value);
  if(!prefs.edit().putInt("mode",value).commit()){state="无法保存，请重试";notifyObservers();return;}
  client.setMode(value,true);notifyObservers();
 }
 private void notifyObservers(){for(Observer o:new LinkedHashSet<>(observers))o.changed();}
}
