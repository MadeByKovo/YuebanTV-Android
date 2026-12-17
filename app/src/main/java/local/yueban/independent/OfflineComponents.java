package local.yueban.independent;

import android.content.Context;
import android.content.pm.*;
import java.io.*;
import java.util.*;

/** Immutable local trust list. No URL, remote metadata, preferences or external storage. */
final class OfflineComponents {
 static final String MANAGER_PACKAGE="moe.shizuku.privileged.api";
 static final String MANAGER_GUIDANCE="请自行获取并安装兼容的 Shizuku 管理器，返回配置中心重新检测。使用 HDMI 内屏控制前，请启动 Shizuku 服务并授权悦伴。";
 static boolean userManages(AdvancedComponentCatalog.Release release){
  return BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && MANAGER_PACKAGE.equals(release.packageName);
 }
 static boolean withheldManagerFile(String name){
  return BuildConfig.USER_MANAGED_THIRD_PARTY_APPS &&
          (name.equals(SHIZUKU_STANDARD.release.sha256+".apk") || name.equals(SHIZUKU_731B.release.sha256+".apk"));
 }
 static final class Entry {
  final String label,asset;
  final AdvancedComponentCatalog.Release release;
  Entry(String label,String asset,String pkg,String signer,long version,String sha,long bytes,Long... from){
   this.label=label;this.asset="offline-components/"+asset;
   release=new AdvancedComponentCatalog.Release(pkg,signer,version,"asset:///"+this.asset,sha,bytes,new HashSet<>(Arrays.asList(from)));
  }
 }
 static final Entry SHIZUKU_731B=new Entry("Shizuku（731B 兼容版）","shizuku-731b.apk",MANAGER_PACKAGE,"7adccd7944cb9a67f5ec4455df805eabf3fddd56167c5e54c2718f3a8735a747",1086,"59235a9f179b78c5ebf5d2a2e676f849c75bfa2f19a60beeec7fb153cf0a02ee",2728120,0L);
 static final Entry SHIZUKU_STANDARD=new Entry("Shizuku","shizuku.apk",MANAGER_PACKAGE,"268b5590e868fb08bae7e0ac413564cd1ff88f5ccff74af9dbd0dc918e30db30",1086,"6e273ab0e991c4e79bc8b1bbb9b9dd739ccac1a8712a541a214078886b7b790f",2571773,0L);
 static Entry shizuku(){
  if(android.os.Build.VERSION.SDK_INT==37 && "SM-F731B".equals(android.os.Build.MODEL))return SHIZUKU_731B;
  return SHIZUKU_STANDARD;
 }
 static boolean hasShizuku(Context app){
  try{app.getPackageManager().getApplicationInfo(MANAGER_PACKAGE,0);return true;}
  catch(PackageManager.NameNotFoundException absent){return false;}
 }
 static final List<Entry> ALL=Collections.unmodifiableList(Arrays.asList(
  new Entry("副屏控制","control.apk","local.coverpanel","c3e0250afa06fc86cc6781777e4a9072fc2d6880b3120ea67ce3ebbc24d71cb1",255,"45d1b1d5ad7ef5b4e2250cb85e55a7c40452a857cca384b39629e9482173c160",873842,0L,237L,238L,239L,240L,241L,242L,253L,254L),
  SHIZUKU_STANDARD
 ));
 static boolean same(AdvancedComponentCatalog.Release a,AdvancedComponentCatalog.Release b){return a.packageName.equals(b.packageName)&&a.signerSha256.equals(b.signerSha256)&&a.version==b.version&&a.url.equals(b.url)&&a.sha256.equals(b.sha256)&&a.maxBytes==b.maxBytes&&a.fromVersions.equals(b.fromVersions);}
 static Entry trusted(AdvancedComponentCatalog.Release release){if(same(SHIZUKU_731B.release,release))return SHIZUKU_731B;for(Entry e:ALL)if(same(e.release,release))return e;return null;}
 static Entry next(Context context)throws IOException {
  for(Entry e:ALL){
   if(userManages(e.release)){
    if(hasShizuku(context))continue;
    return e;
   }
   try{
    PackageInfo p=context.getPackageManager().getPackageInfo(e.release.packageName,PackageManager.GET_SIGNING_CERTIFICATES);
    AdvancedComponentInstaller.validateIdentity(e.release.packageName,e.release.signerSha256,p);
    if((android.os.Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode)>=e.release.version)continue;
   }catch(PackageManager.NameNotFoundException absent){}
   AdvancedComponentInstaller.checkInstalled(context,e.release);return e;
  }return null;
 }
 static File prepare(Context context,Entry entry)throws IOException {
  if(userManages(entry.release))throw new SecurityException(MANAGER_GUIDANCE);
  if(!ALL.contains(entry) && entry!=SHIZUKU_731B)throw new SecurityException("组件不在内置清单中");
  AdvancedComponentInstaller.checkInstalled(context,entry.release);
  File dir=AdvancedComponentInstaller.directory(context),target=new File(dir,entry.release.sha256+".apk");
  if(target.isFile()){
   try{AdvancedComponentInstaller.verify(context,entry.release,target);return target;}
   catch(IOException|SecurityException invalid){if(!target.delete())throw new IOException("无法重新准备组件",invalid);}
  }
  File pending=File.createTempFile("offline-",".part",dir);
  try{
   try(InputStream in=context.getAssets().open(entry.asset);FileOutputStream out=new FileOutputStream(pending)){
    byte[] buffer=new byte[32768];long total=0;int n;
    while((n=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new IOException("已取消准备");total+=n;if(total>entry.release.maxBytes)throw new SecurityException("内置组件大小不符");out.write(buffer,0,n);}out.getFD().sync();
   }
   AdvancedComponentInstaller.verify(context,entry.release,pending);
   AdvancedComponentInstaller.checkInstalled(context,entry.release);
   if(!pending.renameTo(target))throw new IOException("无法保存组件");target.setReadOnly();return target;
  }finally{pending.delete();}
 }
 private OfflineComponents(){}
}
