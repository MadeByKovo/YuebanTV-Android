package local.yueban.independent;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.SystemClock;
import java.util.Objects;
import rikka.shizuku.Shizuku;

/** Independent of CoverPanel. Authorization is requested only after a user action. */
final class SystemBarsClient implements AutoCloseable {
 interface Listener {void onState(String policy,boolean hasBackup);void onError(String message);void onBusy(boolean busy);default void onPermissionWait(){} }
 static final int PERMISSION_REQUEST=7317;
 interface Gateway {
  boolean alive();int uid();int permission();void request(int request);
  void bind(Shizuku.UserServiceArgs args,ServiceConnection connection);void unbind(Shizuku.UserServiceArgs args,ServiceConnection connection);
  void listen(Shizuku.OnRequestPermissionResultListener permission,Shizuku.OnBinderDeadListener dead,Handler handler);
  void stopListening(Shizuku.OnRequestPermissionResultListener permission,Shizuku.OnBinderDeadListener dead);
 }
 private static final class ShizukuGateway implements Gateway {
  public boolean alive(){return Shizuku.pingBinder();}public int uid(){return Shizuku.getUid();}public int permission(){return Shizuku.checkSelfPermission();}
  public void request(int request){Shizuku.requestPermission(request);}
  public void bind(Shizuku.UserServiceArgs args,ServiceConnection connection){Shizuku.bindUserService(args,connection);}
  public void unbind(Shizuku.UserServiceArgs args,ServiceConnection connection){Shizuku.unbindUserService(args,connection,false);}
  public void listen(Shizuku.OnRequestPermissionResultListener permission,Shizuku.OnBinderDeadListener dead,Handler handler){Shizuku.addRequestPermissionResultListener(permission,handler);Shizuku.addBinderDeadListener(dead,handler);}
  public void stopListening(Shizuku.OnRequestPermissionResultListener permission,Shizuku.OnBinderDeadListener dead){Shizuku.removeRequestPermissionResultListener(permission);Shizuku.removeBinderDeadListener(dead);}
 }
 private final Gateway gateway;
 private final Activity activity;private final Listener listener;private final SharedPreferences preferences;
 private final Handler main=new Handler(Looper.getMainLooper());private final BoundedCall calls=new BoundedCall(main::post,8000);
 private final Shizuku.UserServiceArgs args;
 private final BoundedCall localCalls=new BoundedCall(main::post,36000);
 private boolean usingLocal;
 private String inspected;
 private boolean inspectedOnce;
 private IBinder bridge;private boolean bound,busy,waitingPermission;private volatile boolean closed;private int pending;
 private final Runnable permissionTimeout=()->fail("尚未收到授权确认，请在手机上确认后重新检查。");
 private final Runnable bindTimeout=()->{detach();fail("Shizuku 连接超时，请确认已启动并授权悦伴后重试");};
 private final Shizuku.OnRequestPermissionResultListener permissionListener=(request,result)->{
  if(request!=PERMISSION_REQUEST||closed||!waitingPermission)return;waitingPermission=false;main.removeCallbacks(permissionTimeout);
  if(result!=PackageManager.PERMISSION_GRANTED){fail("未获得 Shizuku 授权，未修改系统栏设置。请重新检查并授权。");return;}
  connect();
 };
 private final Shizuku.OnBinderDeadListener deadListener=()->{bridge=null;if(!closed&&busy&&!usingLocal)fail("Shizuku 已断开，请重新启动后刷新状态；原设置备份已保留");};
 private final ServiceConnection connection=new ServiceConnection(){
  public void onServiceConnected(ComponentName name,IBinder service){
   main.post(()->{if(closed||!busy||usingLocal||pending==0){detach();return;}main.removeCallbacks(bindTimeout);bridge=service;runPending();});
  }
  public void onServiceDisconnected(ComponentName name){main.post(()->{bridge=null;if(!closed&&busy&&!usingLocal)fail("Shizuku 控制连接已断开，请刷新状态");});}
 };
 SystemBarsClient(Activity activity,Listener listener){this(activity,listener,new ShizukuGateway());}
 SystemBarsClient(Activity activity,Listener listener,Gateway gateway){
  this.gateway=gateway;this.activity=activity;this.listener=listener;preferences=activity.getSharedPreferences("global_system_bars",Context.MODE_PRIVATE);
  args=new Shizuku.UserServiceArgs(new ComponentName(activity,SystemBarsShell.class)).daemon(false).processNameSuffix("system_bars_shell").version(1);
  gateway.listen(permissionListener,deadListener,main);
 }
 static boolean isEnabled(String policy){return SystemBarsPolicy.enabled(policy);}
 boolean originalWasHidden(){return preferences.getBoolean("saved",false)&&SystemBarsPolicy.enabled(preferences.getString("original",null));}
 void refresh(){begin(SystemBarsShell.STATUS,false);}
 void inspect(){begin(SystemBarsShell.STATUS,true);}
 void enable(){begin(SystemBarsShell.ENABLE,true);}
 void restore(){begin(SystemBarsShell.RESTORE,true);}
 private void begin(int operation,boolean mayRequest){
  if(closed||busy)return;busy=true;usingLocal=false;pending=operation;listener.onBusy(true);
  try{
   boolean alive=gateway.alive();
   if((!alive||gateway.permission()!=PackageManager.PERMISSION_GRANTED)
       &&android.os.Build.VERSION.SDK_INT>=30 && WirelessAdbClient.hasSavedIdentity(activity)){
    usingLocal=true;
    pending=0;
    Context app=activity.getApplicationContext();
    localCalls.submit(()->wireless(app,operation),this::complete);
    return;
   }
   if(!alive){fail(android.os.Build.VERSION.SDK_INT>=30
       ?"请先完成悦伴无线调试配对，或启动并授权 Shizuku。"
       :"当前系统需要先启动并授权 Shizuku。");return;}
   if(gateway.uid()!=2000&&gateway.uid()!=0){fail("Shizuku 服务身份不可用，请重新启动");return;}
   if(gateway.permission()!=PackageManager.PERMISSION_GRANTED){
    if(!mayRequest){fail("尚未授权悦伴；点击开启后，在 Shizuku 弹窗中允许");return;}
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
   main.removeCallbacks(bindTimeout);main.postDelayed(bindTimeout,8000);bound=true;gateway.bind(args,connection);
  }catch(RuntimeException error){fail("无法连接 Shizuku 控制服务，请重试");}
 }
 private void runPending(){
  if(closed||pending==0)return;final int operation=pending;pending=0;final IBinder service=bridge;final long due=SystemClock.elapsedRealtime()+7000;
  calls.submit(()->perform(operation,(op,expected,desired)->call(service,op,expected,desired,due)),this::complete);
 }

 private String wireless(Context app,int operation)throws Exception{
  ensureOpen();
  String[] result=new String[1];
  MirrorSettings.execute(app,(ctx,client,port)->{
   if(port==null)throw new IllegalStateException("显示助手状态已改变，请重新检查");
   ensureOpen();
   client.runDisplayOperation(port,shell->{
    SystemBarsPolicy.Store store=SystemBarsPolicy.wireless(command->{ensureOpen();return shell.run(command);});
    result[0]=perform(operation,(op,expected,desired)->op==SystemBarsShell.STATUS
       ?store.read():SystemBarsPolicy.change(store,expected,desired));
   });
   return "";
  });
  return result[0];
 }

 interface Transport {String call(int operation,String expected,String desired)throws Exception;}
 private String perform(int operation,Transport transport)throws Exception{
  ensureOpen();
  if(operation!=SystemBarsShell.STATUS&&!inspectedOnce)throw new IllegalStateException("请先检查当前系统栏状态");
  return apply(preferences,operation,inspected,(op,expected,desired)->{
   ensureOpen();
   return transport.call(op,expected,desired);
  });
 }

 // Only a freshly inspected value may be changed. Persist the exact original before
 // writing, so an interrupted confirmation can be recovered after an app restart.
 static synchronized String apply(SharedPreferences prefs,int operation,String inspected,Transport transport)throws Exception{
  String current=transport.call(SystemBarsShell.STATUS,null,null);
  SystemBarsPolicy.validate(current);
  if(operation==SystemBarsShell.STATUS)return current;
  if(!Objects.equals(current,inspected))throw new IllegalStateException("系统栏设置已改变，请重新检查");
  boolean saved=prefs.getBoolean("saved",false);
  String original=prefs.getString("original",null);
  if(operation==SystemBarsShell.ENABLE){
   if(isEnabled(current))return current;
   if(SystemBarsPolicy.needsBackup(saved,current)||!Objects.equals(original,current)){
    if(!prefs.edit().putBoolean("saved",true).putString("original",current).commit())
     throw new IllegalStateException("无法保存原设置，未修改系统栏");
   }
   String actual=transport.call(operation,current,SystemBarsPolicy.HIDDEN);
   if(!isEnabled(actual))throw new IllegalStateException("系统未启用自动隐藏，请重新检查");
   return actual;
  }
  if(operation!=SystemBarsShell.RESTORE||!saved)throw new IllegalStateException("悦伴没有保存开启前的设置");
  if(!SystemBarsPolicy.canRestore(current,original))
   throw new IllegalStateException("系统栏设置已在其他地方更改，未执行恢复");
  if(!Objects.equals(current,original))current=transport.call(operation,current,original);
  if(!Objects.equals(current,original))throw new IllegalStateException("系统未恢复原设置，备份已保留");
  if(!prefs.edit().remove("saved").remove("original").commit())
   throw new IllegalStateException("原设置已恢复，备份标记未清除，请重新检查");
  return current;
 }
 private void complete(String policy,Throwable error){
  if(closed)return;
  busy=false;
  inspectedOnce=error==null;
  inspected=policy;
  listener.onBusy(false);
  if(error!=null){
   if(usingLocal && !(error instanceof IllegalStateException))
    listener.onError("未能核对系统栏设置，请检查无线调试和悦伴配对，再重试。");
   else listener.onError(error.getMessage()==null?"系统栏操作未完成，请重新检查":error.getMessage());
  }else listener.onState(policy,preferences.getBoolean("saved",false));
 }
 private void ensureOpen()throws InterruptedException{if(closed||Thread.currentThread().isInterrupted())throw new InterruptedException("页面已关闭，操作取消");}
 private String call(IBinder service,int operation,String expected,String desired,long due)throws Exception{
  ensureOpen();if(SystemClock.elapsedRealtime()>=due)throw new IllegalStateException("操作已超时，请刷新状态");if(service==null||!service.isBinderAlive())throw new IllegalStateException("Shizuku 连接已断开");
  Parcel data=Parcel.obtain(),reply=Parcel.obtain();try{
   data.writeInterfaceToken(SystemBarsShell.DESCRIPTOR);data.writeLong(due);
   if(operation!=SystemBarsShell.STATUS)data.writeString(expected);if(operation==SystemBarsShell.RESTORE)data.writeString(desired);
   ensureOpen();if(!service.transact(operation,data,reply,0))throw new IllegalStateException("Shizuku 控制服务版本不匹配");reply.readException();return reply.readString();
  }finally{data.recycle();reply.recycle();}
 }
 private void fail(String message){
  main.removeCallbacks(bindTimeout);main.removeCallbacks(permissionTimeout);pending=0;waitingPermission=false;busy=false;inspectedOnce=false;
  if(!closed){listener.onBusy(false);listener.onError(message);}
 }
 private void detach(){if(bound){bound=false;try{gateway.unbind(args,connection);}catch(RuntimeException ignored){}}bridge=null;}
 @Override public void close(){
  if(closed)return;
  closed=true;pending=0;waitingPermission=false;main.removeCallbacksAndMessages(null);calls.close();localCalls.close();
  gateway.stopListening(permissionListener,deadListener);
  // Do not kill a transaction already in progress: it must finish readback. No queued mutation can start after close.
  detach();
 }
}
