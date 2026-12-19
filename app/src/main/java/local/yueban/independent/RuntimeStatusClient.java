package local.yueban.independent;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import java.security.MessageDigest;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** One process-wide worker. A blocked Binder keeps its slot; no replacement threads. */
final class RuntimeStatusClient {
 static final String AUTHORITY="local.coverpanel.runtime.status",PERMISSION="local.coverpanel.permission.READ_DIAGNOSTICS";
 static final String PIN=BindingStatusAccess.COVER_SHA256;
 static final Handler MAIN=new Handler(Looper.getMainLooper());
 static final ExecutorService WORKER=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"yueban-runtime-status");t.setDaemon(true);return t;});
 static final AtomicBoolean BUSY=new AtomicBoolean();
 interface Reply { void complete(RuntimeSnapshot snapshot,String unavailable); }
 static void request(Context context,Reply reply){
  if(!BUSY.compareAndSet(false,true)){reply.complete(null,"上一次状态检查仍未返回，可以直接打开恢复控制");return;}
  Context app=context.getApplicationContext();AtomicBoolean answered=new AtomicBoolean();
  Runnable timeout=()->{if(answered.compareAndSet(false,true))reply.complete(null,"控制状态响应超时");};MAIN.postDelayed(timeout,2500);
  Runnable readStatus = () -> {
   RuntimeSnapshot snapshot=null;String error="";
   try{snapshot=readSnapshot(app);}
   catch(SecurityException denied){error="控制状态身份或访问权限未通过验证";}
   catch(IllegalArgumentException incompatible){error="控制状态接口缺失、版本不兼容或快照无效";}
   catch(RuntimeException unavailable){error="控制状态暂不可用";}
   finally{BUSY.set(false);}
   final RuntimeSnapshot result=snapshot;final String message=error;
   MAIN.post(()->{if(answered.compareAndSet(false,true)){MAIN.removeCallbacks(timeout);reply.complete(result,message);}});
  };
  WORKER.execute(readStatus);
 }
 static RuntimeSnapshot readSnapshot(Context context){
  verify(context);
  Bundle b=context.getContentResolver().call(Uri.parse("content://"+AUTHORITY),"snapshot",null,null);
  return RuntimeSnapshot.parse(b,SystemClock.elapsedRealtime());
 }
 interface RecoveryReply {void complete(android.app.PendingIntent bootstrap,String error);}
 static void recover(Context context,RecoveryReply reply){
  if(!BUSY.compareAndSet(false,true)){reply.complete(null,"状态检查尚未结束，请稍后再试");return;}
  Context app=context.getApplicationContext();AtomicBoolean answered=new AtomicBoolean();
  long deadline=SystemClock.elapsedRealtime()+2500;
  Runnable timeout=()->{if(answered.compareAndSet(false,true))reply.complete(null,"恢复请求响应超时，请先检查连接状态");};MAIN.postDelayed(timeout,2500);
  Runnable requestRecovery = () -> {
   android.app.PendingIntent bootstrap=null;String error="";
   try{verify(app);Bundle args=new Bundle();args.putLong("deadline",deadline);
    Bundle result=app.getContentResolver().call(Uri.parse("content://"+AUTHORITY),"recover",null,args);
    if(result==null||!result.getBoolean("accepted"))throw new IllegalArgumentException();
    bootstrap=result.getParcelable("bootstrap");
    if(bootstrap!=null&&!"local.coverpanel".equals(bootstrap.getCreatorPackage()))throw new SecurityException();
   }catch(SecurityException denied){error="恢复入口身份校验失败";}
   catch(RuntimeException unavailable){error="恢复请求未完成，请打开高级控制检查";}
   finally{BUSY.set(false);}
   final android.app.PendingIntent result=bootstrap;final String message=error;
   MAIN.post(()->{if(answered.compareAndSet(false,true)){MAIN.removeCallbacks(timeout);reply.complete(result,message);}});
  };
  WORKER.execute(requestRecovery);
 }
 static void verify(Context c){
  if(Build.VERSION.SDK_INT<28)throw new IllegalArgumentException("Runtime status requires signing identity API");
  PackageManager pm=c.getPackageManager();ProviderInfo provider=pm.resolveContentProvider(AUTHORITY,0);
  if(provider==null)throw new IllegalArgumentException("Missing diagnostic provider");
  if(!"local.coverpanel".equals(provider.packageName)||!"local.coverpanel.RuntimeStatusProvider".equals(provider.name)||!provider.enabled||!provider.exported||provider.grantUriPermissions||provider.applicationInfo==null||!provider.applicationInfo.enabled)throw new SecurityException("Unexpected provider");
  try{
   PackageInfo info=pm.getPackageInfo("local.coverpanel",PackageManager.GET_SIGNING_CERTIFICATES);
   if(info.applicationInfo==null||info.applicationInfo.uid!=provider.applicationInfo.uid||!info.applicationInfo.enabled||info.signingInfo==null||info.signingInfo.hasMultipleSigners())throw new SecurityException("Unexpected identity");
   String[] packages=pm.getPackagesForUid(info.applicationInfo.uid);if(packages==null||packages.length!=1||!"local.coverpanel".equals(packages[0]))throw new SecurityException("Shared provider UID");
   Signature[] signatures=info.signingInfo.getApkContentsSigners();if(signatures==null||signatures.length!=1||!PIN.equals(digest(signatures[0].toByteArray())))throw new SecurityException("Unexpected signer");

  }catch(PackageManager.NameNotFoundException absent){throw new SecurityException("Provider package absent");}
 }
 static String digest(byte[] value){try{StringBuilder out=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(value))out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();}catch(Exception e){throw new SecurityException("Signer unavailable");}}
}
