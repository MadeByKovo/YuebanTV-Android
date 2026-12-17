package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.Files;
import java.security.KeyPairGenerator;
import java.security.KeyPair;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class InstallCodeTest {
    private static final String CODE="006731",PKG="local.yueban.independent";
    private static final String CERT="1".repeat(64);
    private static JSONObject record() throws Exception {
        return new JSONObject().put("code",CODE).put("schema",1).put("channel","install")
            .put("repository",BuildConfig.CNB_UPDATE_REPO).put("packageName",PKG)
            .put("title","示例应用").put("versionName","A").put("versionCode",237)
            .put("tag","cover-237").put("apk","cover.apk").put("size",4)
            .put("apkCertificate",CERT).put("releaseNotes","测试说明").put("sha256","0".repeat(64));
    }
    @Test public void exactCodeAndBranch()throws Exception{
        assertEquals("https://cnb.cool/"+BuildConfig.CNB_UPDATE_REPO+"/-/git/raw/yueban-install/install/006731.json",InstallCode.url(CODE));
        assertTrue(new InstallCode(CODE,record()).assetUrl().endsWith("/-/releases/download/cover-237/cover.apk"));
        for(String bad:new String[]{"12345","1234567","１２３４５６"," 12345","../123","123/45","123456\n"})
            assertThrows(IllegalArgumentException.class,()->InstallCode.url(bad));
    }
    @Test public void noSubstitution()throws Exception{
        for(String[] kv:new String[][]{{"code","006732"},{"channel","stable"},{"repository","other/repo"},{"apk","../file.apk"},
            {"tag","../test"},{"tag","https://example.com"},{"apkCertificate","bad"},{"sha256","ffff"},
            {"size","167772161"},{"size","0"},{"packageName","local.yueban.android"},{"title","bad\nvalue"}}){
            assertThrows(SecurityException.class,()->new InstallCode(CODE,record().put(kv[0],kv[1])));
        }
    }
    @Test public void signedBytesRequired()throws Exception{
        KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");gen.initialize(256);
        KeyPair pair=gen.generateKeyPair();Base64.Encoder enc=Base64.getEncoder();
        String key=enc.encodeToString(pair.getPublic().getEncoded());
        java.security.Signature s=java.security.Signature.getInstance("SHA256withECDSA");
        byte[] bytes=record().toString().getBytes("UTF-8");
        s.initSign(pair.getPrivate());s.update(bytes);
        JSONObject env=new JSONObject().put("payload",enc.encodeToString(bytes)).put("signature",enc.encodeToString(s.sign()));
        assertEquals(CODE,new InstallCode(CODE,CnbRelease.signedPayload(env.toString().getBytes("UTF-8"),key)).code);
        bytes[2]^=1;env.put("payload",enc.encodeToString(bytes));
        assertThrows(IOException.class,()->CnbRelease.signedPayload(env.toString().getBytes("UTF-8"),key));
    }
    @Test public void archiveIdentityAndProvider()throws Exception{
        Context c=RuntimeEnvironment.getApplication();
        File dir=InstallCode.directory(c);
        assertNotEquals(UpdateCenter.directory(c),dir);dir.mkdirs();
        File tmp=File.createTempFile("abc",".apk",dir);
        Files.write(tmp.toPath(),new byte[]{1,2,3,4});
        Signature sig=new Signature(new byte[]{5});
        JSONObject base=record().put("sha256",AdvancedComponentInstaller.sha256(tmp)).put("apkCertificate",CnbRelease.certificateDigest(sig));
        InstallCode r=new InstallCode(CODE,base);
        File file=r.file(c);assertTrue(tmp.renameTo(file));
        PackageInfo a=new PackageInfo();a.packageName=PKG;a.versionName="A";a.setLongVersionCode(237);
        a.applicationInfo=new ApplicationInfo();a.signingInfo=new SigningInfo();
        Shadows.shadowOf(a.signingInfo).setSignatures(new Signature[]{sig});
        Shadows.shadowOf(c.getPackageManager()).setPackageArchiveInfo(file.getAbsolutePath(),a);
        r.verify(c,file);
        for(String[] kv:new String[][]{{"packageName","wrong.test"},{"versionName","B"},{"versionCode","238"},{"apkCertificate",CERT},{"sha256","2".repeat(64)}}){
            InstallCode bad=new InstallCode(CODE,new JSONObject(base.toString()).put(kv[0],kv[1]));
            assertThrows(SecurityException.class,()->bad.verify(c,file));
        }
        Uri uri=Uri.parse("content://"+c.getPackageName()+".advanced.apk/install-code/"+file.getName());
        try(InputStream in=c.getContentResolver().openInputStream(uri)){assertEquals(1,in.read());}
        assertThrows(FileNotFoundException.class,()->c.getContentResolver().openFileDescriptor(uri,"w"));
        assertThrows(FileNotFoundException.class,()->c.getContentResolver().openFileDescriptor(Uri.withAppendedPath(uri,"more"),"r"));
        Files.write(file.toPath(),new byte[]{4,3,2,1});
        assertThrows(SecurityException.class,()->r.verify(c,file));
    }
    @Implements(value=InstallCode.class,isInAndroidSdk=false)
    public static class Lookup {
        @Implementation protected static InstallCode lookup(String code)throws Exception {
            return new InstallCode(code,record());
        }
    }
    @Test @Config(shadows=Lookup.class)
    public void numericPadAndPreview()throws Exception{
        try(org.robolectric.android.controller.ActivityController<Activity> ctl=Robolectric.buildActivity(Activity.class).setup()){
            Activity a=ctl.get();
            LinearLayout body=new LinearLayout(a);body.setOrientation(LinearLayout.VERTICAL);a.setContentView(body);
            new UpdateActivity.Content(a,new android.os.Handler(Looper.getMainLooper()),body,true);
            View entry=body.findViewWithTag("update:install-code");
            assertEquals("检查更新",((TextView)body.getChildAt(body.indexOfChild(entry)-1)).getText().toString());
            CnbRelease original=UpdateCenter.offer;
            assertTrue(entry.performClick());Shadows.shadowOf(Looper.getMainLooper()).idle();
            AlertDialog sheet=ShadowAlertDialog.getLatestAlertDialog();View root=sheet.getWindow().getDecorView();
            root.findViewWithTag("code:0").performClick();root.findViewWithTag("code:erase").performClick();
            root.findViewWithTag("code:confirm").performClick();
            TextView status=root.findViewWithTag("code:status");
            assertTrue(status.getText().toString().contains("六位"));
            for(char digit:CODE.toCharArray())sheet.dispatchKeyEvent(new KeyEvent(0,KeyEvent.KEYCODE_0+digit-'0'));
            assertEquals(CODE,((TextView)root.findViewWithTag("code:value")).getText().toString());
            View confirm=root.findViewWithTag("code:confirm");assertTrue(confirm.hasFocus());
            confirm.performClick();
            ExecutorService io=ReflectionHelpers.getStaticField(InstallCodeDialog.class,"IO");
            io.submit(()->{}).get(5,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(status.getText().toString(),status.getText().toString().contains(PKG));
            assertEquals("下载安装",((TextView)confirm).getText().toString());
            assertNull(Shadows.shadowOf(a).getNextStartedActivity());assertSame(original,UpdateCenter.offer);
            root.findViewWithTag("code:reset").performClick();assertEquals("查询",((TextView)confirm).getText().toString());
            sheet.dismiss();Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue(entry.hasFocus());
        }
    }
}
