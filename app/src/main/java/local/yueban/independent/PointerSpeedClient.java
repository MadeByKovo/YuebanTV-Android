package local.yueban.independent;

import android.app.Activity;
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
final class PointerSpeedClient implements AutoCloseable {
 interface Listener {void onState(int speed);void onError(String message);void onBusy(boolean busy);default void onPermissionWait(){} }
 static final int PERMISSION_REQUEST=7318;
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
 private int pending,desiredSpeed;
 private final Runnable permissionTimeout=()->fail("尚未收到授权确认。请展开手机确认 Shizuku 弹窗，再重试调节。");
 private final Runnable bindTimeout=()->{detach();fail("Shizuku 连接超时，请确认已启动并授权悦伴后重试");};
 private final Shizuku.OnRequestPermissionResultListener permissionListener=(request,result)->{
  if(request!=PERMISSION_REQUEST||closed||!waitingPermission)return;
  waitingPermission=false;main.removeCallbacks(permissionTimeout);
  if(result!=PackageManager.PERMISSION_GRANTED){fail("未获得 Shizuku 授权，未修改系统设置");return;}
  connect();
 };
 private final Shizuku.OnBinderDeadListener deadListener=()->{
  detach();if(!closed&&busy)fail("Shizuku 已断开，请重新启动后刷新系统设置");
 };
 PointerSpeedClient(Activity activity,Listener listener){this(activity,listener,new ShizukuGateway());}
 PointerSpeedClient(Activity activity,Listener listener,SystemBarsClient.Gateway gateway){
  this.listener=listener;this.gateway=gateway;
  args=new Shizuku.UserServiceArgs(new ComponentName(activity,PointerSpeedShell.class)).daemon(false).processNameSuffix("pointer_speed_shell").version(2);
  gateway.listen(permissionListener,deadListener,main);
 }
 void refresh(){begin(PointerSpeedShell.STATUS,0,false);}
 void refreshProfile(){begin(PointerSpeedShell.PROFILE_STATUS,0,false);}
 void setProfile(int mode){
  if(mode==0||mode==1)begin(PointerSpeedShell.PROFILE_SET,mode,true);
 }
 void setSpeed(int speed){
  if(closed||busy)return;
  try{PointerSpeedShell.validate(speed);}catch(IllegalArgumentException error){listener.onError(error.getMessage());return;}
  begin(PointerSpeedShell.SET,speed,true);
 }
 private void begin(int operation,int speed,boolean mayRequest){
  if(closed||busy)return;busy=true;pending=operation;desiredSpeed=speed;generation++;listener.onBusy(true);
  try{
   if(!gateway.alive()){fail("请先启动 Shizuku，再返回此页调整系统设置；无需连接电脑");return;}
   if(gateway.uid()!=2000&&gateway.uid()!=0){fail("Shizuku 服务身份不可用，请重新启动");return;}
   if(gateway.permission()!=PackageManager.PERMISSION_GRANTED){
    if(!mayRequest){fail("尚未授权悦伴；选择档位后，可在 Shizuku 弹窗中授权");return;}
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
     if(connection!=this)return;bridge=null;if(!closed&&busy)fail("系统设置控制连接已断开，请刷新状态");
    });}
   };
   main.removeCallbacks(bindTimeout);main.postDelayed(bindTimeout,8000);bound=true;gateway.bind(args,connection);
  }catch(RuntimeException error){detach();fail("无法连接 Shizuku 控制服务，请重试");}
 }
 private void runPending(){
  if(closed||pending==0)return;
  final int operation=pending,speed=desiredSpeed,attempt=generation;pending=0;
  final IBinder service=bridge;final long due=SystemClock.elapsedRealtime()+7000;
  calls.submit(()->{
   ensureCurrent(attempt);boolean profile=operation==PointerSpeedShell.PROFILE_SET||operation==PointerSpeedShell.PROFILE_STATUS;
   int current=call(service,profile?PointerSpeedShell.PROFILE_STATUS:PointerSpeedShell.STATUS,0,0,due,attempt);
   if(operation==PointerSpeedShell.SET||operation==PointerSpeedShell.PROFILE_SET){ensureCurrent(attempt);current=call(service,operation,current,speed,due,attempt);}
   return current;
  },(value,error)->{
   if(closed||generation!=attempt)return;
   busy=false;listener.onBusy(false);
   if(error!=null){generation++;listener.onError(error.getMessage()==null?"系统设置操作未完成，请刷新状态":error.getMessage());}
   else listener.onState(value);
  });
 }
 private void ensureCurrent(int attempt)throws InterruptedException{
  if(closed||generation!=attempt||Thread.currentThread().isInterrupted())throw new InterruptedException("页面或操作已关闭，取消调节");
 }
 private int call(IBinder service,int operation,int expected,int desired,long due,int attempt)throws Exception{
  ensureCurrent(attempt);if(SystemClock.elapsedRealtime()>=due)throw new IllegalStateException("操作已超时，请刷新速度");
  if(service==null||!service.isBinderAlive())throw new IllegalStateException("Shizuku 连接已断开");
  Parcel data=Parcel.obtain(),reply=Parcel.obtain();try{
   data.writeInterfaceToken(PointerSpeedShell.DESCRIPTOR);data.writeLong(due);
   if(operation==PointerSpeedShell.SET||operation==PointerSpeedShell.PROFILE_SET){data.writeInt(expected);data.writeInt(desired);}
   ensureCurrent(attempt);
   if(!service.transact(operation,data,reply,0))throw new IllegalStateException("系统设置控制服务版本不匹配");
   reply.readException();if(reply.dataAvail()!=4)throw new IllegalStateException("系统设置响应格式异常");
   int result=reply.readInt();PointerSpeedShell.validate(result);return result;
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
