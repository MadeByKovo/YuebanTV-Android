package local.yueban.independent;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Looper;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, shadows = UpdateFailureTest.ManifestTransport.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class UpdateFailureTest {
    @Implements(value = CnbRelease.class, isInAndroidSdk = false)
    public static class ManifestTransport {
        static String json;
        @Implementation
        protected static CnbRelease check(Context context, String repo) throws Exception {
            assertEquals(BuildConfig.CNB_UPDATE_REPO, repo);
            return new CnbRelease(context, new JSONObject(json));
        }
    }

    private Context app;
    private ShadowPackageManager packages;
    private PackageInfo installed;
    private static final byte[] BYTES = {1, 2, 3, 4};

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        packages = Shadows.shadowOf(app.getPackageManager());
        installed = packages.getInternalMutablePackageInfo(app.getPackageName());
        installed.setLongVersionCode(100);
        installed.versionName = "local";
        installed.signingInfo = signingInfo((byte) 1);
        UpdateCenter.prefs(app).edit().putString("repo", "unauthorized/legacy").commit();
        assertEquals(BuildConfig.CNB_UPDATE_REPO, UpdateCenter.repo(app));
    }

    private SigningInfo signingInfo(byte id) {
        SigningInfo info = new SigningInfo();
        Shadows.shadowOf(info).setSignatures(new Signature[]{new Signature(new byte[]{id})});
        return info;
    }

    private JSONObject manifest(long code, String name, String hash) throws Exception {
        return new JSONObject().put("schema", 2).put("channel", "stable").put("repository", BuildConfig.CNB_UPDATE_REPO)
                .put("apkCertificate", BuildConfig.UPDATE_CERT).put("tag", "qa").put("packageName", app.getPackageName())
                .put("versionCode", code).put("versionName", name).put("releaseNotes", "内部验证")
                .put("apk", "fixture.apk").put("sha256", hash).put("size", BYTES.length);
    }

    private void finishWork() throws Exception {
        ExecutorService executor = ReflectionHelpers.getStaticField(UpdateCenter.class, "WORK");
        executor.submit(() -> {}).get(5, TimeUnit.SECONDS);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertFalse(UpdateCenter.busy);
        assertFalse(UpdateCenter.ready);
    }

    private void checkSource(long code, String name, String expectedStatus) throws Exception {
        ManifestTransport.json = manifest(code, name, "0".repeat(64)).toString();
        UpdateCenter.ready = true;
        UpdateCenter.check(app, null);
        finishWork();
        assertEquals(expectedStatus, UpdateCenter.status);
        assertNull(UpdateCenter.offer);
    }

    @Test public void olderSourceCannotOfferADowngrade() throws Exception {
        checkSource(99, "older", "更新源版本较低，保留当前版本");
    }

    @Test public void sameCodeWithDifferentNameIsReportedAsMismatch() throws Exception {
        checkSource(100, "other", "版本码相同，更新源版本名称与本机不同");
    }

    private void rejectCachedApk(boolean badHash, long archiveCode, byte signer, String reason) throws Exception {
        File directory = UpdateCenter.directory(app);
        Files.createDirectories(directory.toPath());
        File content = File.createTempFile("fixture-", ".tmp", directory);
        Files.write(content.toPath(), BYTES);
        String hash = badHash ? "0".repeat(64) : AdvancedComponentInstaller.sha256(content);
        CnbRelease release = new CnbRelease(app, manifest(101, "next", hash));
        File cached = UpdateCenter.verified(app, release);
        Files.move(content.toPath(), cached.toPath());
        PackageInfo archive = new PackageInfo();
        archive.packageName = app.getPackageName();
        archive.setLongVersionCode(archiveCode);
        archive.versionName = "next";
        archive.signingInfo = signingInfo(signer);
        packages.setPackageArchiveInfo(cached.getAbsolutePath(), archive);
        UpdateCenter.offer = release;
        UpdateCenter.ready = true;
        UpdateCenter.download(app, release);
        finishWork();
        assertEquals("更新失败：" + reason, UpdateCenter.status);
        assertFalse(cached.exists());
    }

    @Test public void hashMismatchClearsInstallReadiness() throws Exception {
        rejectCachedApk(true, 101, (byte) 1, "文件大小或 SHA-256 校验失败");
    }

    @Test public void manifestAndArchiveVersionMismatchClearsInstallReadiness() throws Exception {
        rejectCachedApk(false, 102, (byte) 1, "APK 版本不匹配或未高于已安装版本");
    }

    @Test public void differentCertificateClearsInstallReadiness() throws Exception {
        rejectCachedApk(false, 101, (byte) 2, "APK 签名与当前悦伴不匹配");
    }
}
