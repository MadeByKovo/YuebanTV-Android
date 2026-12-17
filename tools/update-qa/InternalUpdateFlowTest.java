package local.yueban.independent;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.*;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w540dp-h960dp-port-mdpi", shadows={
        SettingsPanelTest.WindowFocusShadow.class, InternalUpdateFlowTest.ArchiveManager.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class InternalUpdateFlowTest {
    static final String REPO = BuildConfig.CNB_UPDATE_REPO;
    private static File dir() { return new File(System.getenv("YUEBAN_UPDATE_QA_DIR")); }
    private static String read(String name) throws IOException {
        return new String(Files.readAllBytes(new File(dir(), name).toPath()), java.nio.charset.StandardCharsets.UTF_8);
    }
    // The host verifies both actual APKs with SDK apksigner and aapt first. Robolectric
    // does not inspect v2 signatures like a device, so feed this metadata into the PM.
    @Implements(className="android.app.ApplicationPackageManager")
    public static class ArchiveManager extends ShadowApplicationPackageManager {
        @Implementation @Override protected PackageInfo getPackageArchiveInfo(String path, int flags) {
            if (!path.contains("/standard-updates/")) return super.getPackageArchiveInfo(path,flags);
            try {
                return metadata("target");
            } catch (Exception e) { throw new AssertionError(e); }
        }
    }
    static PackageInfo metadata(String name) throws Exception {
        JSONObject json = new JSONObject(read(name+".json"));
        PackageInfo p = new PackageInfo();
        p.packageName=json.getString("package");p.versionName=json.getString("name");p.setLongVersionCode(json.getLong("code"));
        p.signingInfo=new SigningInfo();
        byte[] der=Files.readAllBytes(new File(dir(),name+".der").toPath());
        Shadows.shadowOf(p.signingInfo).setSignatures(new android.content.pm.Signature[]{new android.content.pm.Signature(der)});
        return p;
    }
    private static void installTestTransport() throws Exception {
        int port=Integer.parseInt(read("port").trim());
        URL feed=new URL("https://localhost:"+port+"/update.json"), apk=new URL("https://localhost:"+port+"/after.apk");
        KeyStore ks=KeyStore.getInstance(KeyStore.getDefaultType());ks.load(null,null);
        try(InputStream in=new FileInputStream(new File(dir(),"server.crt"))){
            ks.setCertificateEntry("local-test",CertificateFactory.getInstance("X.509").generateCertificate(in));
        }
        TrustManagerFactory tm=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());tm.init(ks);
        SSLContext tls=SSLContext.getInstance("TLS");tls.init(null,tm.getTrustManagers(),null);
        // Isolated JVM: restrict this fixture to two synthetic requests and use the platform's
        // genuine HTTPS connection and hostname verification for the loopback endpoint.
        URL.setURLStreamHandlerFactory(protocol -> !"https".equals(protocol)?null:new URLStreamHandler(){
            @Override protected URLConnection openConnection(URL uri) throws IOException {
                String base=BuildConfig.UPDATE_ORIGIN+REPO+"/-/releases/download/qa/";
                URL endpoint;
                if (uri.toString().equals(CnbRelease.manifestUrl(REPO))) endpoint=feed;
                else if (uri.toString().equals(base+"after.apk")) endpoint=apk;
                else throw new IOException("unrouted fixture request");
                HttpsURLConnection conn=(HttpsURLConnection)endpoint.openConnection();
                conn.setSSLSocketFactory(tls.getSocketFactory());return conn;
            }
        });
    }
    static void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    static void waitForWorker() throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        while(UpdateCenter.busy && System.nanoTime()<end){idle();Thread.sleep(20);}
        idle();assertFalse(UpdateCenter.status,UpdateCenter.busy);
    }
    static void counts(String phase, int manifests, int apks) throws Exception {
        String calls=read("requests");
        assertEquals(phase+" manifest",manifests,calls.lines().filter("/update.json"::equals).count());
        assertEquals(phase+" apk",apks,calls.lines().filter("/after.apk"::equals).count());
        System.out.println(phase+" | update.json="+manifests+" | apk="+apks);
    }
    static View findText(View v,String text){
        if(v instanceof TextView && ((TextView)v).getText().toString().equals(text))return v;
        if(v instanceof ViewGroup) for(int i=0;i<((ViewGroup)v).getChildCount();i++){View child=findText(((ViewGroup)v).getChildAt(i),text);if(child!=null)return child;}
        return null;
    }
    static void press(View button){
        assertNotNull("visible action missing",button);assertEquals(View.VISIBLE,button.getVisibility());
        assertTrue(button.requestFocusFromTouch());
        assertTrue(button.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_CENTER)));
        assertTrue(button.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_CENTER)));
        idle();
    }
    static void scrollNotes(AlertDialog dialog) {
        View notes=dialog.findViewById(android.R.id.message);
        ViewGroup scroll=(ViewGroup)notes.getParent();
        while(!(scroll instanceof ScrollView))scroll=(ViewGroup)scroll.getParent();
        View decor=dialog.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(660,1073741824),View.MeasureSpec.makeMeasureSpec(620,1073741824));decor.layout(0,0,660,620);
        assertTrue("long release notes should overflow",scroll.canScrollVertically(1));
        int before=scroll.getScrollY();
        assertTrue(dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)));
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_DOWN));
        assertTrue("D-pad should move release notes",scroll.getScrollY()>before);
    }
    @Test public void consentAndSystemHandoffOnSignedLocalFeed() throws Exception {
        installTestTransport();
        Context app=RuntimeEnvironment.getApplication();
        PackageInfo current=metadata("current"),target=metadata("target");
        assertTrue(target.getLongVersionCode()>current.getLongVersionCode());
        ShadowPackageManager pm=Shadows.shadowOf(app.getPackageManager());
        PackageInfo installed=pm.getInternalMutablePackageInfo(app.getPackageName());
        installed.versionName=current.versionName;installed.setLongVersionCode(current.getLongVersionCode());installed.signingInfo=current.signingInfo;
        // The baseline was already onboarded. Supply only new, synthetic preferences.
        app.getSharedPreferences("welcome",0).edit().putBoolean("pending",false).commit();
        UpdateCenter.prefs(app).edit().putString("repo","ignored/legacy").commit();
        HomeActivity home=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true).get();
        idle();UpdateCenter.automatic(home);waitForWorker();UpdateCenter.automatic(home);idle();
        AlertDialog first=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(UpdateCenter.status,first);
        assertTrue(first.isShowing());scrollNotes(first);counts("startup + reading",1,0);
        press(first.getButton(AlertDialog.BUTTON_NEGATIVE));
        assertEquals(target.getLongVersionCode(),UpdateCenter.prefs(app).getLong("notified",0));
        UpdateCenter.automatic(home);idle();assertFalse(first.isShowing());counts("skipped",1,0);
        View root=home.getWindow().getDecorView();
        assertTrue(root.findViewWithTag("nav:settings").performClick());idle();
        View entry=root.findViewWithTag("setting:phone-version");assertNotNull("phone version entry",entry);assertTrue(entry.performClick());idle();
        AlertDialog version=ShadowAlertDialog.getLatestAlertDialog();press(version.getButton(AlertDialog.BUTTON_POSITIVE));
        Intent manual=Shadows.shadowOf(home).getNextStartedActivity();assertNotNull(manual);
        assertEquals(UpdateActivity.class.getName(),manual.getComponent().getClassName());assertTrue(manual.getBooleanExtra("check_now",false));
        UpdateActivity page=Robolectric.buildActivity(UpdateActivity.class,manual).setup().visible().windowFocusChanged(true).get();waitForWorker();
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);
        View pageRoot=page.getWindow().getDecorView();View download=findText(pageRoot,"下载更新");press(download);
        AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();scrollNotes(confirm);
        counts("manual check + release notes",2,0);
        press(confirm.getButton(AlertDialog.BUTTON_NEGATIVE));counts("cancelled download",2,0);
        press(download);confirm=ShadowAlertDialog.getLatestAlertDialog();press(confirm.getButton(AlertDialog.BUTTON_POSITIVE));
        waitForWorker();assertTrue(UpdateCenter.status,UpdateCenter.ready);counts("confirmed and verified",2,1);
        File cached=UpdateCenter.verified(app,UpdateCenter.offer);
        assertEquals(new JSONObject(read("target.json")).getString("sha256"),AdvancedComponentInstaller.sha256(cached));
        Uri uri=new Uri.Builder().scheme("content").authority(app.getPackageName()+".advanced.apk").appendPath("update").appendPath(UpdateCenter.offer.hash+".apk").build();
        Intent match=new Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(uri,"application/vnd.android.package-archive");
        ResolveInfo resolver=new ResolveInfo();resolver.activityInfo=new ActivityInfo();
        resolver.activityInfo.name="TestSystemInstaller";resolver.activityInfo.packageName="system.fixture.installer";resolver.activityInfo.enabled=true;resolver.activityInfo.exported=true;
        resolver.activityInfo.applicationInfo=new ApplicationInfo();resolver.activityInfo.applicationInfo.packageName=resolver.activityInfo.packageName;resolver.activityInfo.applicationInfo.enabled=true;resolver.activityInfo.applicationInfo.flags=ApplicationInfo.FLAG_SYSTEM;
        pm.addResolveInfoForIntent(match,resolver);pm.setCanRequestPackageInstalls(true);
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(300,TimeUnit.MILLISECONDS);
        press(findText(pageRoot,"系统确认安装"));
        Intent handoff=Shadows.shadowOf(page).getNextStartedActivity();assertNotNull(UpdateCenter.status,handoff);
        assertEquals(Intent.ACTION_INSTALL_PACKAGE,handoff.getAction());assertEquals(uri,handoff.getData());assertEquals("system.fixture.installer",handoff.getComponent().getPackageName());
        assertTrue((handoff.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)!=0);
        assertEquals(uri,handoff.getClipData().getItemAt(0).getUri());counts("system install intent",2,1);

        // No update has been published. A missing manifest should leave the home usable;
        // a manual retry should report the HTTP response, with no additional APK requests.
        home.onBackPressed();
        idle();
        assertTrue("Home should be eligible to show a startup offer", home.canPromptForUpdate());
        assertTrue(new File(dir(), "feed").delete());
        UpdateCenter.offer = null; UpdateCenter.ready = false;
        UpdateCenter.prefs(app).edit().remove("last").remove("notified").commit();
        UpdateCenter.automatic(home);
        waitForWorker();
        assertFalse(UpdateCenter.ready);
        assertNull(UpdateCenter.offer);
        assertTrue(UpdateCenter.status, UpdateCenter.status.contains("404"));
        assertFalse(ShadowAlertDialog.getLatestAlertDialog().isShowing());
        counts("unpublished feed at startup", 3, 1);
        press(findText(pageRoot, "检查更新"));
        waitForWorker();
        assertFalse(UpdateCenter.ready);
        assertNull(UpdateCenter.offer);
        assertTrue(UpdateCenter.status, UpdateCenter.status.contains("404"));
        counts("unpublished feed manual check", 4, 1);
    }
}
