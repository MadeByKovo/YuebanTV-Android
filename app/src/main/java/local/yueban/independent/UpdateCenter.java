package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import java.io.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** App-scoped state survives activity recreation. Automatic checks never download or install. */
final class UpdateCenter {
    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    static volatile String status = "可检查悦伴的新版本";
    static volatile CnbRelease offer;
    static volatile boolean busy, ready;
    static volatile int progress = -1;
    private static boolean checkedThisSession;
    private static long shownThisSession;
    private static final long DAY = 24L * 60 * 60 * 1000;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("standard_cnb_update", 0); }
    static String repo(Context c) { return BuildConfig.CNB_UPDATE_REPO; }
    static File directory(Context c) { return new File(c.getCacheDir(), "standard-updates"); }
    static File verified(Context c, CnbRelease release) { return new File(directory(c), release.hash + ".apk"); }

    static void automatic(Activity a) {
        if (!prefs(a).getBoolean("auto", true) || repo(a).isEmpty() || busy) return;
        if (showOffer(a)) return;
        long now = System.currentTimeMillis(), last = prefs(a).getLong("last", 0);
        long interval = prefs(a).getBoolean("retry", false) ? 15L * 60 * 1000 : DAY;
        if (checkedThisSession && now >= last && now - last < interval) return;
        check(a, () -> showOffer(a));
    }

    private static boolean showOffer(Activity a) {
        CnbRelease found = offer;
        if (found == null || ready || a.isFinishing() || a.isDestroyed() || !a.hasWindowFocus() ||
                (a instanceof HomeActivity && !((HomeActivity)a).canPromptForUpdate()) ||
                !prefs(a).getBoolean("auto", true) || shownThisSession == found.code ||
                prefs(a).getLong("notified", 0) == found.code) return false;
        shownThisSession = found.code;
        AlertDialog dialog = SettingsUi.dialog(a).setTitle("悦伴 " + found.name + "（" + found.code + "）可更新")
                .setMessage(found.notes).setNegativeButton("跳过此版本",
                        (d, which) -> prefs(a).edit().putLong("notified", found.code).apply())
                .setPositiveButton("查看更新", (d, which) -> a.startActivity(AmbientControlGlass.child(a,new Intent(a, UpdateActivity.class))))
                .create();
        UpdateActivity.showReleaseNotes(dialog);
        return true;
    }

    static void check(Context context, Runnable done) {
        if (busy) return;
        Context c = context.getApplicationContext();
        String repository = repo(c);
        if (repository.isEmpty()) { status = "请先设置 CNB 更新源"; return; }
        checkedThisSession = true;
        busy = true; ready = false; offer = null; progress = -1; status = "正在检查更新…";
        prefs(c).edit().putLong("last", System.currentTimeMillis()).apply();
        WORK.execute(() -> {
            try {
                CnbRelease r = CnbRelease.check(c, repository);
                PackageInfo installed = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
                long current = CnbRelease.code(installed);
                prefs(c).edit().putBoolean("retry", false).apply();
                if (r.code > current) {
                    offer = r;
                    status = "发现新版本 " + r.name;
                } else if (r.code < current) {
                    status = "更新源版本较低，保留当前版本";
                } else {
                    status = r.name.equals(installed.versionName) ? "已是最新版本" : "版本码相同，更新源版本名称与本机不同";
                }
            } catch (Exception e) { prefs(c).edit().putBoolean("retry", true).apply(); status = failure(e); }
            finally { MAIN.post(() -> { busy = false; if (done != null) done.run(); }); }
        });
    }

    static void download(Context context, CnbRelease r) {
        if (busy || r == null || r != offer) return;
        Context c = context.getApplicationContext();
        String repository = repo(c);
        busy = true; ready = false; progress = 0; status = "正在下载";
        WORK.execute(() -> {
            File part = null;
            try {
                File dir = directory(c);
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("更新缓存不可用");
                File dest = verified(c, r);
                File[] old = dir.listFiles();
                if (old != null) for (File file : old) if (!file.equals(dest)) file.delete();
                if (!dest.isFile()) {
                    part = File.createTempFile("update-", ".part", dir);
                    try (OutputStream output = new FileOutputStream(part)) {
                        CnbRelease.fetch(r.assetUrl(repository), r.size, output,
                                count -> progress = (int)(count * 100 / r.size));
                    }
                    status = "正在验证安装包";
                    r.verify(c, part);
                    if (!part.renameTo(dest)) throw new IOException("无法保存已校验的安装包");
                } else {
                    try { r.verify(c, dest); }
                    catch (Exception e) { dest.delete(); throw e; }
                }
                ready = true; status = "校验通过，可交由系统安装";
            } catch (Exception e) { status = failure(e); }
            finally {
                if (part != null) part.delete();
                progress = -1; MAIN.post(() -> busy = false);
            }
        });
    }

    static String failure(Exception e) {
        if (e instanceof javax.net.ssl.SSLException) return "更新失败：HTTPS 证书或连接校验失败";
        if (e instanceof java.net.SocketException || e instanceof java.net.UnknownHostException ||
                e instanceof java.net.SocketTimeoutException) return "更新失败：网络不可用或连接已中断，可稍后重试";
        // Never expose redirects, credentials, raw response bodies or server-provided URLs in the UI.
        String msg = e.getMessage();
        return msg != null && msg.matches("[一-鿿A-Za-z0-9，、：； 。/…-]{1,100}") ?
                "更新失败：" + msg : "更新失败，请核对网络和更新源后重试";
    }

    static Intent install(Activity a) throws Exception {
        CnbRelease r = offer;
        if (busy || !ready || r == null || !verified(a,r).isFile()) throw new IOException("请先下载并校验更新");
        if (r.code <= CnbRelease.code(a.getPackageManager().getPackageInfo(a.getPackageName(),0)))
            throw new IOException("当前版本已经更新");
        Uri uri = new Uri.Builder().scheme("content").authority(a.getPackageName() + ".advanced.apk")
                .appendPath("update").appendPath(r.hash + ".apk").build();
        Intent intent = new Intent(Intent.ACTION_INSTALL_PACKAGE).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).putExtra(Intent.EXTRA_RETURN_RESULT,true);
        intent.setClipData(ClipData.newRawUri("悦伴更新", uri));
        PackageManager pm = a.getPackageManager();
        intent.setComponent(AdvancedComponentInstaller.chooseSystemInstaller(pm.queryIntentActivities(intent,PackageManager.MATCH_DEFAULT_ONLY),
                pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)));
        return intent;
    }
}
