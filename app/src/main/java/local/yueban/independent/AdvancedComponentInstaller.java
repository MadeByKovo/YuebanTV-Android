package local.yueban.independent;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.List;
import java.util.ArrayList;
import java.util.Comparator;
import javax.net.ssl.HttpsURLConnection;

/** Explicit user-requested foreground operation only. No service, retry, silent install, or downgrade. */
final class AdvancedComponentInstaller {
 private AdvancedComponentInstaller(){}
 static File download(Context context,AdvancedComponentCatalog.Release release)throws IOException {
  authorizeRelease(context,release);checkInstalled(context,release);
  if(!AdvancedComponentCatalog.https(release.url))throw new SecurityException("仅允许已审核的 HTTPS 下载地址");
  File dir=directory(context);File pending=File.createTempFile("download-",".part",dir);
  HttpsURLConnection connection=null;boolean retained=false;
  try{
   connection=(HttpsURLConnection)new URL(release.url).openConnection();
   connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(10000);connection.setReadTimeout(10000);connection.setRequestProperty("Accept-Encoding","identity");
   int code=connection.getResponseCode();if(code!=200)throw new IOException("下载未完成（HTTP "+code+"），原有功能不受影响");
   long length=connection.getContentLengthLong();if(length>release.maxBytes)throw new IOException("安装包超过清单大小限制");
   long deadline=android.os.SystemClock.elapsedRealtime()+60000,total=0;
   try(InputStream in=connection.getInputStream();FileOutputStream out=new FileOutputStream(pending)){
    byte[] bytes=new byte[32768];int n;
    while((n=in.read(bytes))!=-1){
     if(Thread.currentThread().isInterrupted()||android.os.SystemClock.elapsedRealtime()>deadline)throw new IOException("下载已取消或超时");
     total+=n;if(total>release.maxBytes)throw new IOException("安装包超过清单大小限制");out.write(bytes,0,n);
    }out.getFD().sync();
   }
   verify(context,release,pending);checkInstalled(context,release);
   File target=new File(dir,release.sha256+".apk");
   if(target.exists()) {verify(context,release,target);return target;}
   if(!pending.renameTo(target))throw new IOException("安装包保存失败");
   target.setReadOnly();retained=true;return target;
  }finally{if(connection!=null)connection.disconnect();if(!retained)pending.delete();}
 }
 static void authorizeRelease(Context context,AdvancedComponentCatalog.Release requested)throws IOException{
  if(OfflineComponents.userManages(requested))throw new SecurityException(OfflineComponents.MANAGER_GUIDANCE);
  if(OfflineComponents.trusted(requested)!=null)return;
  AdvancedComponentCatalog trusted=AdvancedComponentCatalog.load(context);
  for(AdvancedComponentCatalog.Release r:trusted.releases)if(r.packageName.equals(requested.packageName)&&r.signerSha256.equals(requested.signerSha256)&&r.version==requested.version&&r.url.equals(requested.url)&&r.sha256.equals(requested.sha256)&&r.maxBytes==requested.maxBytes&&r.fromVersions.equals(requested.fromVersions))return;
  throw new SecurityException("安装包不在内置可信组件清单中");
 }
 static void checkInstalled(Context context,AdvancedComponentCatalog.Release release)throws IOException{
  if(Build.VERSION.SDK_INT<28)throw new IOException("此系统无法完成所需签名校验");
  try{
   PackageInfo installed=context.getPackageManager().getPackageInfo(release.packageName,PackageManager.GET_SIGNING_CERTIFICATES);
   validateIdentity(release.packageName,release.signerSha256,installed);
   if(installed.getLongVersionCode()<=0||!release.allowedFrom(installed.getLongVersionCode()))throw new SecurityException("未验证此版本更新关系；保留当前组件");
  }catch(PackageManager.NameNotFoundException absent){if(!release.allowedFrom(0))throw new SecurityException("此安装包未获准用于新安装");}
 }
 static void verify(Context context,AdvancedComponentCatalog.Release release,File file)throws IOException {
  if(Build.VERSION.SDK_INT<28)throw new IOException("此系统无法完成所需签名校验");
  if(file.length()<=0||file.length()>release.maxBytes)throw new SecurityException("安装包大小不符合清单");
  if(!release.sha256.equals(sha256(file)))throw new SecurityException("安装包 SHA-256 不匹配");
  PackageInfo archive=context.getPackageManager().getPackageArchiveInfo(file.getAbsolutePath(),PackageManager.GET_SIGNING_CERTIFICATES);
  validateIdentity(release.packageName,release.signerSha256,archive);
  if(archive.getLongVersionCode()!=release.version)throw new SecurityException("安装包版本与清单不符");
 }
 static void validateIdentity(String pkg,String signer,PackageInfo info){
  if(Build.VERSION.SDK_INT<28)throw new SecurityException("此系统无法完成所需签名校验");
  if(info==null||!pkg.equals(info.packageName)||info.signingInfo==null||info.signingInfo.hasMultipleSigners())throw new SecurityException("组件包名或签名无效");
  Signature[] signatures=info.signingInfo.getApkContentsSigners();
  if(signatures==null||signatures.length!=1||!signer.equals(BindingStatusAccess.digest(signatures[0].toByteArray())))throw new SecurityException("组件签名不匹配");
 }
 static boolean declaredInstallPermission(Context context){try{PackageInfo info=context.getPackageManager().getPackageInfo(context.getPackageName(),PackageManager.GET_PERMISSIONS);if(info.requestedPermissions!=null)for(String p:info.requestedPermissions)if("android.permission.REQUEST_INSTALL_PACKAGES".equals(p))return true;}catch(PackageManager.NameNotFoundException ignored){}return false;}
 static boolean canRequestInstall(Context context){return Build.VERSION.SDK_INT>=26&&declaredInstallPermission(context)&&context.getPackageManager().canRequestPackageInstalls();}
 static Intent installationPermissionIntent(Context context){
  if(!declaredInstallPermission(context))throw new SecurityException("此版本未声明系统安装权限");
  return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+context.getPackageName()));
 }
 static Intent installIntent(Context context,AdvancedComponentCatalog.Release release,File file)throws IOException {
  authorizeRelease(context,release);checkInstalled(context,release);verify(context,release,file);
  if(!canRequestInstall(context))throw new SecurityException("需由用户在系统中允许安装未知应用");
  File expected=new File(directory(context),release.sha256+".apk");
  if(!file.getCanonicalFile().equals(expected.getCanonicalFile()))throw new SecurityException("安装包不在已校验目录");
  Uri uri=new Uri.Builder().scheme("content").authority(context.getPackageName()+".advanced.apk").appendPath("verified").appendPath(release.sha256+".apk").build();
  Intent intent=new Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(uri,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
  intent.setClipData(ClipData.newRawUri("已校验组件",uri));intent.putExtra(Intent.EXTRA_RETURN_RESULT,true);
  PackageManager pm=context.getPackageManager();
  intent.setComponent(chooseSystemInstaller(pm.queryIntentActivities(intent,PackageManager.MATCH_DEFAULT_ONLY),pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)));
  return intent;
 }
 static ComponentName chooseSystemInstaller(List<ResolveInfo> matches,ResolveInfo preferred){
  List<ComponentName> system=new ArrayList<>();
  if(matches!=null)for(ResolveInfo match:matches)if(trustedSystemInstaller(match))system.add(new ComponentName(match.activityInfo.packageName,match.activityInfo.name));
  if(system.isEmpty())throw new SecurityException("未找到可验证的 Android 系统安装确认界面");
  if(trustedSystemInstaller(preferred)){
   ComponentName selected=new ComponentName(preferred.activityInfo.packageName,preferred.activityInfo.name);
   if(system.contains(selected))return selected;
  }
  system.sort(Comparator.comparing(ComponentName::flattenToString));return system.get(0);
 }
 static boolean trustedSystemInstaller(ResolveInfo match){
  if(match==null||match.activityInfo==null)return false;
  ActivityInfo a=match.activityInfo;ApplicationInfo app=a.applicationInfo;
  return a.packageName!=null&&!a.packageName.isEmpty()&&a.name!=null&&!a.name.isEmpty()&&a.enabled&&a.exported&&app!=null&&app.enabled&&a.packageName.equals(app.packageName)&&(app.flags&(ApplicationInfo.FLAG_SYSTEM|ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0;
 }
 static File directory(Context context)throws IOException {File dir=new File(context.getFilesDir(),"advanced-components");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("组件存储不可用");return dir;}
 static String sha256(File file)throws IOException{try{MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(file)){byte[] bytes=new byte[32768];int n;while((n=in.read(bytes))!=-1)d.update(bytes,0,n);}StringBuilder out=new StringBuilder();for(byte b:d.digest())out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}catch(java.security.NoSuchAlgorithmException e){throw new IOException(e);}}
}
