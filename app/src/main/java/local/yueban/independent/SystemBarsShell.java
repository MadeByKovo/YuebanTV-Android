package local.yueban.independent;

import android.content.Context;
import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** Shizuku shell UserService: only policy_control, never an arbitrary command endpoint. */
public final class SystemBarsShell extends Binder {
 static final String DESCRIPTOR="local.yueban.independent.SystemBarsShell.v1";
 static final int STATUS=1,ENABLE=2,RESTORE=3;
 private final Context context;
 public SystemBarsShell(){context=null;}
 public SystemBarsShell(Context context){this.context=context;}
 private void authorize(){
  if(context==null||(android.os.Process.myUid()!=2000&&android.os.Process.myUid()!=0))throw new SecurityException("需要 Shizuku 授权服务");
  int uid=Binder.getCallingUid();long token=Binder.clearCallingIdentity();
  try{
   String[] packages=context.getPackageManager().getPackagesForUid(uid);
   if(packages==null||packages.length!=1||!BuildConfig.APPLICATION_ID.equals(packages[0])||context.getPackageManager().getApplicationInfo(packages[0],0).uid!=uid)
    throw new SecurityException("拒绝非悦伴调用");
  }catch(android.content.pm.PackageManager.NameNotFoundException e){throw new SecurityException("悦伴身份不可用",e);}
  finally{Binder.restoreCallingIdentity(token);}
 }
 @Override protected synchronized boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
  if(code==16777115){if(Binder.getCallingUid()!=2000&&Binder.getCallingUid()!=0)throw new SecurityException("Shell teardown only");System.exit(0);return true;}
  if(code!=STATUS&&code!=ENABLE&&code!=RESTORE)return super.onTransact(code,data,reply,flags);
  try{
   authorize();data.enforceInterface(DESCRIPTOR);long due=data.readLong(),now=SystemClock.elapsedRealtime();
   if(due<=now||due-now>7000)throw new IllegalStateException("操作已超时，请重试");
   String expected=code==STATUS?null:data.readString(),desired=code==RESTORE?data.readString():SystemBarsPolicy.HIDDEN;
   if(data.dataAvail()!=0)throw new SecurityException("Unexpected parameters");
   SystemBarsPolicy.Store store=new SystemBarsPolicy.Store(){
    public String read()throws Exception{String result=exec(due,"get","global","policy_control");if(result.endsWith("\n"))result=result.substring(0,result.length()-1);return "null".equals(result)?null:result;}
    public void write(String value)throws Exception{if(value==null)exec(due,"delete","global","policy_control");else exec(due,"put","global","policy_control",value);}
   };
   String value=code==STATUS?store.read():SystemBarsPolicy.change(store,expected,desired);
   reply.writeNoException();reply.writeString(value);
  }catch(Exception e){reply.writeException(new IllegalStateException(e.getMessage()==null?"系统栏操作失败":e.getMessage()));}
  return true;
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
