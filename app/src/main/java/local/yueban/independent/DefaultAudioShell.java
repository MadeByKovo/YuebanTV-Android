package local.yueban.independent;

import android.content.Context;
import android.os.Binder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;

/** Dedicated Shizuku daemon. Public Binder operations never execute caller-supplied commands. */
public final class DefaultAudioShell extends Binder {
 static final String DESCRIPTOR="local.yueban.independent.DefaultAudioShell.v1";
 static final int STATUS=1;
 private final Context context;
 private final DefaultAudioEngine engine;
 public DefaultAudioShell(){context=null;engine=new DefaultAudioEngine(null);}
 public DefaultAudioShell(Context context){this.context=context;engine=new DefaultAudioEngine(context);}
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
 static void checkDeadline(long due,long now){if(due<=now||due-now>7000)throw new IllegalStateException("操作已超时，请重试");}
 @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
  if(code==16777115){
   if(Binder.getCallingUid()!=2000&&Binder.getCallingUid()!=0)throw new SecurityException("Shell teardown only");
   engine.close();System.exit(0);return true;
  }
  if(code<STATUS||code>5)return super.onTransact(code,data,reply,flags);
  try{
   authorize();data.enforceInterface(DESCRIPTOR);
   if(data.dataAvail()!=8)throw new SecurityException("Unexpected parameters");
   checkDeadline(data.readLong(),SystemClock.elapsedRealtime());
   long identity=Binder.clearCallingIdentity();
   String result;try{result=code==STATUS?engine.status():engine.setMode(code-2);}finally{Binder.restoreCallingIdentity(identity);}
   reply.writeNoException();reply.writeString(result);
  }catch(Exception error){reply.writeException(new IllegalStateException(error.getMessage()==null?"默认声音输出操作失败":error.getMessage()));}
  return true;
 }
}
