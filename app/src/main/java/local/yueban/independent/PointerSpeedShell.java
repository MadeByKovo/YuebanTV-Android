package local.yueban.independent;

import android.content.Context;
import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** Shizuku shell UserService: only system pointer_speed, never an arbitrary command endpoint. */
public final class PointerSpeedShell extends Binder {
 static final String DESCRIPTOR="local.yueban.independent.PointerSpeedShell.v1";
 static final int STATUS=1,SET=2,PROFILE_STATUS=3,PROFILE_SET=4;
 private final Context context;
 public PointerSpeedShell(){context=null;}
 public PointerSpeedShell(Context context){this.context=context;}
 private void authorize(){
  if(context==null||(android.os.Process.myUid()!=2000&&android.os.Process.myUid()!=0))throw new SecurityException("需要 Shizuku 授权服务");
  int uid=Binder.getCallingUid();long token=Binder.clearCallingIdentity();
  try{
   String[] packages=context.getPackageManager().getPackagesForUid(uid);
   if(packages==null||packages.length!=1||!"local.yueban.independent".equals(packages[0])||context.getPackageManager().getApplicationInfo(packages[0],0).uid!=uid)
    throw new SecurityException("拒绝非悦伴调用");
  }catch(android.content.pm.PackageManager.NameNotFoundException e){throw new SecurityException("悦伴身份不可用",e);}
  finally{Binder.restoreCallingIdentity(token);}
 }
 @Override protected synchronized boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
  if(code==16777115){if(Binder.getCallingUid()!=2000&&Binder.getCallingUid()!=0)throw new SecurityException("Shell teardown only");System.exit(0);return true;}
  boolean profile=code==PROFILE_STATUS||code==PROFILE_SET;
  boolean writing=code==SET||code==PROFILE_SET;
  if(!profile&&code!=STATUS&&code!=SET)return super.onTransact(code,data,reply,flags);
  try{
   authorize();data.enforceInterface(DESCRIPTOR);long due=data.readLong(),now=SystemClock.elapsedRealtime();
   if(due<=now||due-now>7000)throw new IllegalStateException("操作已超时，请重试");
   if(data.dataAvail()!=(writing?8:0))throw new SecurityException("Unexpected parameters");
   int expected=writing?data.readInt():0, desired=writing?data.readInt():0;
   if(data.dataAvail()!=0)throw new SecurityException("Unexpected parameters");
   if(profile){
    int actual=readProfile(due);
    if(writing){
     if(expected!=actual || (desired!=0 && desired!=1))throw new IllegalStateException("性能配置已变化，请重试");
     if(actual!=desired)exec(due,"put","global","sem_low_heat_mode",Integer.toString(desired));
     actual=readProfile(due);
     if(actual!=desired)throw new IllegalStateException("三星系统未应用此档位");
    }
    reply.writeNoException();reply.writeInt(actual);return true;
   }
   Store store=new Store(){
    public int read()throws Exception{return parse(exec(due,"--user","current","get","system","pointer_speed"));}
    public void write(int value)throws Exception{exec(due,"--user","current","put","system","pointer_speed",Integer.toString(value));}
   };
   int value=code==STATUS?store.read():change(store,expected,desired);
   reply.writeNoException();reply.writeInt(value);
  }catch(Exception e){reply.writeException(new IllegalStateException(e.getMessage()==null?"飞鼠速度操作失败":e.getMessage()));}
  return true;
 }
 private static int readProfile(long due)throws Exception{
  String raw=exec(due,"get","global","sem_low_heat_mode").trim();
  if(!"0".equals(raw)&&!"1".equals(raw))throw new IllegalStateException("当前设备未提供标准 / 轻度性能配置");
  return Integer.parseInt(raw);
 }
 interface Store {int read()throws Exception;void write(int value)throws Exception;}
 static void validate(int value){if(value < -7 || value > 7)throw new IllegalArgumentException("飞鼠速度须在 -7 到 7 之间");}
 static int parse(String raw){
  if(raw==null)throw new IllegalStateException("未读取到飞鼠速度");
  String value=raw.trim();if("null".equals(value))return 0;
  if(!value.matches("-?[0-7]"))throw new IllegalStateException("系统飞鼠速度格式异常");
  int result=Integer.parseInt(value);validate(result);return result;
 }
 static int change(Store store,int expected,int desired)throws Exception{
  validate(expected);validate(desired);
  if(store.read()!=expected)throw new IllegalStateException("速度已在其他地方更改，请刷新后重试");
  if(expected!=desired)store.write(desired);
  int actual=store.read();validate(actual);
  if(actual!=desired)throw new IllegalStateException("系统未保留此次速度，请刷新状态后重试");
  return actual;
 }
 private static String exec(long due,String... args)throws Exception{
  long remaining=due-SystemClock.elapsedRealtime();if(remaining<=0)throw new IllegalStateException("操作已超时，请刷新状态");
  String[] command=new String[args.length+1];command[0]="/system/bin/settings";System.arraycopy(args,0,command,1,args.length);
  Process process=new ProcessBuilder(command).redirectErrorStream(true).start();
  try{
   if(!process.waitFor(Math.min(remaining,1800),TimeUnit.MILLISECONDS))throw new IllegalStateException("系统设置响应超时，请刷新状态");
   ByteArrayOutputStream output=new ByteArrayOutputStream();try(InputStream in=process.getInputStream()){
    byte[] bytes=new byte[1024];int count;while((count=in.read(bytes))!=-1){if(output.size()+count>8192)throw new IllegalStateException("系统设置响应异常");output.write(bytes,0,count);}
   }
   if(process.exitValue()!=0)throw new IllegalStateException("系统拒绝修改，请检查 Shizuku 授权");
   return output.toString("UTF-8");
  }finally{process.destroyForcibly();}
 }
}
