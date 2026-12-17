package local.yueban.independent;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Bounded companion to an explicit authorization-page launch. Never grants consent. */
final class PermissionPromptMonitor implements AutoCloseable {
 interface Result { void finished(String message); }
 private final Context context;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"PermissionPromptWatch");t.setDaemon(true);return t;});
 private final AtomicBoolean started=new AtomicBoolean();
 private WirelessDiscovery discovery;
 private WirelessAdbClient client;
 private boolean closed;
 PermissionPromptMonitor(Context context){this.context=context.getApplicationContext();}
 void start(int displayId,Result callback){
  if(displayId!=1)return;android.util.Log.i("YuebanPermission","watch-start");
  main.postDelayed(()->finish(callback,"未能把授权提示移到副屏。请确认无线调试仍已开启，再点击授权重试。"),20000);
  try{discovery=new WirelessDiscovery(context);discovery.start(false,port->{
   synchronized(this){if(closed||!started.compareAndSet(false,true))return;}android.util.Log.i("YuebanPermission","local-endpoint-found");
   try{worker.execute(()->{
    String message="";
    try{
     WirelessAdbClient active=new WirelessAdbClient(context);
     synchronized(this){if(closed){active.close();return;}client=active;}
     WirelessAdbClient.PermissionMoveResult result=active.movePermissionPrompt(port,displayId);
     android.util.Log.i("YuebanPermission","move-result="+result);
     if(result!=WirelessAdbClient.PermissionMoveResult.MOVED)message="尚未找到授权提示。请再次打开授权页并点击申请按钮。";
    }catch(Exception e){android.util.Log.w("YuebanPermission","move-failed="+e.getClass().getSimpleName());message="未能把授权提示移到副屏。请确认无线调试仍已开启，再点击授权重试。";}
    final String value=message;main.post(()->finish(callback,value));
   });}catch(RejectedExecutionException ignored){}
  });}catch(RuntimeException e){finish(callback,"暂时无法连接本机，请检查无线调试后重新授权。");}
 }
 private void finish(Result callback,String message){synchronized(this){if(closed)return;}android.util.Log.i("YuebanPermission",message.isEmpty()?"watch-success":"watch-incomplete");close();callback.finished(message);}
 @Override public synchronized void close(){if(closed)return;closed=true;android.util.Log.i("YuebanPermission","watch-closed");main.removeCallbacksAndMessages(null);if(discovery!=null)discovery.close();worker.shutdownNow();if(client!=null){WirelessAdbClient active=client;Thread closer=new Thread(active::close,"PermissionPromptClose");closer.setDaemon(true);closer.start();}}
}
