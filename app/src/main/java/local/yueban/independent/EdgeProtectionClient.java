package local.yueban.independent;

import android.content.Context;
import android.content.ComponentName;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import rikka.shizuku.Shizuku;

/** User-initiated, fixed-setting channel, independent of system-bar settings and backups. */
final class EdgeProtectionClient implements AutoCloseable {
 interface Listener {void onState(String state);void onError(String message);void onBusy(boolean busy);default void onPermissionWait(){} }
 static final int PERMISSION_REQUEST=7319;
 private static final class ShizukuGateway implements SystemBarsClient.Gateway {
  public boolean alive(){return Shizuku.pingBinder();}public int uid(){return Shizuku.getUid();}public int permission(){return Shizuku.checkSelfPermission();}
  public void request(int request){Shizuku.requestPermission(request);}
  public void bind(Shizuku.UserServiceArgs args,ServiceConnection connection){Shizuku.bindUserService(args,connection);}
  public void unbind(Shizuku.UserServiceArgs args,ServiceConnection connection){Shizuku.unbindUserService(args,connection,false);}
  public void listen(Shizuku.OnRequestPermissionResultListener permission,Shizuku.OnBinderDeadListener dead,Handler handler){Shizuku.addRequestPermissionResultListener(permission,handler);Shizuku.addBinderDeadListener(dead,handler);}
  public void stopListening(Shizuku.OnRequestPermissionResultListener permission,Shizuku.OnBinderDeadListener dead){Shizuku.removeRequestPermissionResultListener(permission);Shizuku.removeBinderDeadListener(dead);}
 }
 private final SystemBarsClient.Gateway gateway;
 private final Listener listener;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final BoundedCall calls=new BoundedCall(main::post,8000);
 private final Shizuku.UserServiceArgs args;
 private IBinder bridge;private ServiceConnection connection;
 private boolean bound,busy,waitingPermission;private volatile boolean closed;private volatile int generation;
 private int pending;
 private final Runnable permissionTimeout=()->fail("尚未收到授权确认。请展开手机确认 Shizuku 弹窗，再重试调节。");
 private final Runnable bindTimeout=()->{detach();fail("Shizuku 连接超时，请确认已启动并授权悦伴后重试");};
 private final Shizuku.OnRequestPermissionResultListener permissionListener=(request,result)->{
  if(request!=PERMISSION_REQUEST||closed||!waitingPermission)return;
  waitingPermission=false;main.removeCallbacks(permissionTimeout);
  if(result!=PackageManager.PERMISSION_GRANTED){fail("未获得 Shizuku 授权，未修改底边保护");return;}
  connect();
 };
 private final Shizuku.OnBinderDeadListener deadListener=()->{
  detach();if(!closed&&busy)fail("Shizuku 已断开，请重新启动后刷新底边保护");
 };
 EdgeProtectionClient(Context activity,Listener listener){this(activity,listener,new ShizukuGateway());}
 EdgeProtectionClient(Context activity,Listener listener,SystemBarsClient.Gateway gateway){
  this.listener=listener;this.gateway=gateway;
  args=new Shizuku.UserServiceArgs(new ComponentName(activity,EdgeProtectionShell.class)).daemon(true).processNameSuffix("edge_protection_shell").version(2);
  gateway.listen(permissionListener,deadListener,main);
 }
 void refresh(){begin(EdgeProtectionShell.STATUS,false);}
 void enable(boolean mayRequest){begin(EdgeProtectionShell.ENABLE,mayRequest);}
 void disable(){begin(EdgeProtectionShell.DISABLE,true);}
 private void begin(int operation,boolean mayRequest){
  if(closed||busy)return;busy=true;pending=operation;generation++;listener.onBusy(true);
  try{
   if(!gateway.alive()){fail("请先启动 Shizuku，再返回此页开启底边保护；无需连接电脑");return;}
   if(gateway.uid()!=2000&&gateway.uid()!=0){fail("Shizuku 服务身份不可用，请重新启动");return;}
   if(gateway.permission()!=PackageManager.PERMISSION_GRANTED){
    if(!mayRequest){fail("尚未授权悦伴；点击开启后，可在 Shizuku 弹窗中授权");return;}
    waitingPermission=true;listener.onPermissionWait();main.postDelayed(permissionTimeout,60000);gateway.request(PERMISSION_REQUEST);return;
   }
   connect();
  }catch(RuntimeException error){fail("无法连接 Shizuku，请启动并授权悦伴后重试");}
 }
 private void connect(){
  if(closed||!busy||pending==0)return;
  try{
   if(!gateway.alive()||gateway.permission()!=PackageManager.PERMISSION_GRANTED){fail("Shizuku 授权不可用，请重新启动并授权悦伴");return;}
   if(bridge!=null&&bridge.isBinderAlive()){runPending();return;}
   detach();final int attempt=generation;
   connection=new ServiceConnection(){
    public void onServiceConnected(ComponentName name,IBinder service){main.post(()->{
     if(closed||generation!=attempt||connection!=this||!busy||pending==0)return;
     main.removeCallbacks(bindTimeout);bridge=service;runPending();
    });}
    public void onServiceDisconnected(ComponentName name){main.post(()->{
     if(connection!=this)return;bridge=null;if(!closed&&busy)fail("底边保护控制连接已断开，请刷新状态");
    });}
   };
   main.removeCallbacks(bindTimeout);main.postDelayed(bindTimeout,8000);bound=true;gateway.bind(args,connection);
  }catch(RuntimeException error){detach();fail("无法连接 Shizuku 控制服务，请重试");}
 }
 private void runPending(){
  if(closed||pending==0)return;
  final int operation=pending,attempt=generation;pending=0;
  final IBinder service=bridge;final long due=SystemClock.elapsedRealtime()+7000;
  calls.submit(()->{
   ensureCurrent(attempt);return call(service,operation,due,attempt);
  },(value,error)->{
   if(closed||generation!=attempt)return;
   busy=false;listener.onBusy(false);
   if(error!=null){generation++;listener.onError(error.getMessage()==null?"底边保护操作未完成，请刷新状态":error.getMessage());}
   else listener.onState(value);
  });
 }
 private void ensureCurrent(int attempt)throws InterruptedException{
  if(closed||generation!=attempt||Thread.currentThread().isInterrupted())throw new InterruptedException("页面或操作已关闭，取消调节");
 }
 private String call(IBinder service,int operation,long due,int attempt)throws Exception{
  ensureCurrent(attempt);if(SystemClock.elapsedRealtime()>=due)throw new IllegalStateException("操作已超时，请刷新状态");
  if(service==null||!service.isBinderAlive())throw new IllegalStateException("Shizuku 连接已断开");
  Parcel data=Parcel.obtain(),reply=Parcel.obtain();try{
   data.writeInterfaceToken(EdgeProtectionShell.DESCRIPTOR);data.writeLong(due);
   ensureCurrent(attempt);
   if(!service.transact(operation,data,reply,0))throw new IllegalStateException("底边保护控制服务版本不匹配");
   reply.readException();String result=reply.readString();if(result==null||result.length()>512||reply.dataAvail()!=0)throw new IllegalStateException("底边保护响应格式异常");return result;
  }finally{data.recycle();reply.recycle();}
 }
 private void fail(String message){
  generation++;main.removeCallbacks(bindTimeout);main.removeCallbacks(permissionTimeout);
  pending=0;waitingPermission=false;busy=false;
  if(!closed){listener.onBusy(false);listener.onError(message);}
 }
 private void detach(){
  ServiceConnection old=connection;connection=null;
  if(bound){bound=false;try{gateway.unbind(args,old);}catch(RuntimeException ignored){}}
  bridge=null;
 }
 @Override public void close(){
  if(closed)return;closed=true;generation++;pending=0;waitingPermission=false;
  main.removeCallbacksAndMessages(null);calls.close();gateway.stopListening(permissionListener,deadListener);detach();
 }
}
