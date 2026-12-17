package local.yueban.independent;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import org.json.JSONObject;
import java.io.*;
import java.util.Locale;

/** A public lookup key, not a credential. The signed record binds the code to one release. */
final class InstallCode {
    final String code, title, pkg, name, notes, asset, tag, hash, cert;
    final long version, size;

    static String url(String code) {
        if(!code.matches("[0-9]{6}") || BuildConfig.CNB_UPDATE_REPO.isEmpty())
            throw new IllegalArgumentException("请输入六位数字");
        return BuildConfig.UPDATE_ORIGIN+BuildConfig.CNB_UPDATE_REPO+
                "/-/git/raw/yueban-install/install/"+code+".json";
    }

    static InstallCode lookup(String code) throws Exception {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        CnbRelease.fetch(url(code),65536,out,null);
        return new InstallCode(code,CnbRelease.signedPayload(out.toByteArray(),BuildConfig.UPDATE_KEY));
    }

    InstallCode(String code,JSONObject record) throws Exception {
        url(code);
        this.code=code;
        if(record.getInt("schema")!=1 || !"install".equals(record.getString("channel")) ||
                !BuildConfig.CNB_UPDATE_REPO.equals(record.getString("repository")) ||
                !code.equals(record.get("code"))) throw new SecurityException("安装码与清单不匹配");
        title=record.getString("title");
        pkg=record.getString("packageName");
        name=record.getString("versionName");
        version=record.getLong("versionCode");
        notes=record.getString("releaseNotes");
        cert=record.getString("apkCertificate");
        tag=record.getString("tag");
        asset=record.getString("apk");
        size=record.getLong("size");
        hash=record.getString("sha256");
        if(!validText(title,48) || !validText(name,64) || !validText(notes,500) ||
                !pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+") || pkg.length()>255 ||
                !tag.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}") ||
                !asset.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,119}\\.apk") ||
                !cert.matches("[0-9a-f]{64}") || !hash.matches("[0-9a-f]{64}") ||
                version<1 || size<1 || size>CnbRelease.MAX_APK ||
                ((pkg.equals("local.yueban.android") || pkg.equals(CoverExtension.PKG)) && !cert.equals(BuildConfig.UPDATE_CERT)))
            throw new SecurityException("安装清单无效");
    }
    private static boolean validText(String s,int length){
        return !s.trim().isEmpty() && s.length()<=length && !s.matches("(?s).*[\\p{Cc}\\p{Cf}].*");
    }
    String details(){
        return title+"  ·  "+name+"（"+version+"）\n"+pkg+"  ·  "+
                String.format(Locale.ROOT,"%.1f MB",size/1048576.0)+"\n"+notes;
    }
    String assetUrl(){
        return BuildConfig.UPDATE_ORIGIN+BuildConfig.CNB_UPDATE_REPO+"/-/releases/download/"+tag+"/"+asset;
    }
    static File directory(Context context){return new File(context.getCacheDir(),"install-codes");}
    File file(Context c){return new File(directory(c),hash+".apk");}
    private void identity(PackageInfo info) throws Exception {
        if(info==null || !pkg.equals(info.packageName))throw new SecurityException("包名不符");
        Signature[] signatures=CnbRelease.signers(info);
        if(signatures==null || signatures.length!=1 || !cert.equals(CnbRelease.certificateDigest(signatures[0])))
            throw new SecurityException("应用签名不符");
    }
    private static int flags(){
        return Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
    }
    void checkInstalled(Context c) throws Exception {
        try{
            PackageInfo installed=c.getPackageManager().getPackageInfo(pkg,flags());
            identity(installed);
            if(CnbRelease.code(installed)>=version)throw new AlreadyInstalled();
        }catch(PackageManager.NameNotFoundException absent){
            if(pkg.equals(c.getPackageName()))throw absent;
            // Android may hide a package. The system installer still enforces its signing lineage.
        }
    }
    static final class AlreadyInstalled extends IOException {}
    void verify(Context c,File apk) throws Exception {
        if(!apk.isFile() || apk.length()!=size || !hash.equals(AdvancedComponentInstaller.sha256(apk)))
            throw new SecurityException("安装包完整性校验失败");
        PackageInfo info=c.getPackageManager().getPackageArchiveInfo(apk.getAbsolutePath(),flags()|PackageManager.GET_ACTIVITIES|PackageManager.GET_META_DATA);
        if(CoverExtension.PKG.equals(pkg)&&!CoverExtension.valid(info))throw new SecurityException("副屏组件接口不兼容");
        identity(info);
        if(CnbRelease.code(info)!=version || !name.equals(info.versionName) || info.applicationInfo==null ||
            (info.applicationInfo.flags&(ApplicationInfo.FLAG_DEBUGGABLE|ApplicationInfo.FLAG_TEST_ONLY))!=0)
            throw new SecurityException("安装包版本或类型不符");
        checkInstalled(c);
    }

    void prepare(Context c,CnbRelease.Progress progress) throws Exception {
        checkInstalled(c);
        File dir=directory(c),ready=file(c);
        if(!dir.isDirectory() && !dir.mkdirs())throw new IOException("缓存目录不可用");
        // Keep recent grants usable while the system installer is reading them.
        File[] files=dir.listFiles();
        if(files!=null)for(File old:files)
            if(old.lastModified()<System.currentTimeMillis()-86400000L)old.delete();
        if(ready.exists()){
            try{verify(c,ready);return;}
            catch(SecurityException invalid){if(!ready.delete())throw invalid;}
        }
        File part=File.createTempFile("pending-",".apk",dir);
        try {
            try(FileOutputStream out=new FileOutputStream(part)){
                CnbRelease.fetch(assetUrl(),size,out,progress);
                out.getFD().sync();
            }
            verify(c,part);
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            if(!part.setReadOnly() || !part.renameTo(ready))throw new IOException("保存安装包失败");
        }finally{part.delete();}
    }
    Intent installer(Context c) throws Exception {
        if(!file(c).isFile())throw new FileNotFoundException();
        Uri uri=new Uri.Builder().scheme("content").authority(c.getPackageName()+".advanced.apk")
                .appendPath("install-code").appendPath(hash+".apk").build();
        Intent intent=new Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.setClipData(ClipData.newRawUri(title,uri));
        PackageManager pm=c.getPackageManager();
        intent.setComponent(AdvancedComponentInstaller.chooseSystemInstaller(
                pm.queryIntentActivities(intent,PackageManager.MATCH_DEFAULT_ONLY),
                pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)));
        return intent;
    }
}
