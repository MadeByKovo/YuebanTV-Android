package local.yueban.independent;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.SystemClock;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.net.ssl.HttpsURLConnection;

/** One release channel per CNB repository. Only an asset name can come from the manifest. */
final class CnbRelease {
    static final long MAX_APK = 160L * 1024 * 1024;
    final long code, size;
    final String name, notes, asset, hash, tag;

    CnbRelease(Context c, JSONObject json) throws Exception {
        if (json.getInt("schema") != 2 || !"stable".equals(json.getString("channel"))
                || !BuildConfig.CNB_UPDATE_REPO.equals(json.getString("repository"))
                || !BuildConfig.UPDATE_CERT.equals(json.getString("apkCertificate"))
                || !"local.yueban.android".equals(c.getPackageName()) || !c.getPackageName().equals(json.getString("packageName")))
            throw new IOException("清单包名或格式不符");
        code = json.getLong("versionCode");
        name = json.getString("versionName");
        notes = json.getString("releaseNotes");
        asset = json.getString("apk");
        hash = json.getString("sha256");
        size = json.getLong("size");
        tag = json.getString("tag");
        if (!tag.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,79}"))
            throw new IOException("发行标签无效");
        if (code < 1 || name.trim().isEmpty() || name.length() > 64 || notes.trim().isEmpty() || notes.length() > 4000 ||
                !asset.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,119}\\.apk") ||
                !hash.matches("[0-9a-f]{64}") || size < 1 || size > MAX_APK)
            throw new IOException("更新清单字段无效");
    }

    static String manifestUrl(String repo) {
        return BuildConfig.UPDATE_ORIGIN + repo + "/-/git/raw/yueban-stable/update.json";
    }

    String assetUrl(String repo) {
        return BuildConfig.UPDATE_ORIGIN + repo + "/-/releases/download/" + tag + "/" + asset;
    }

    interface Progress { void bytes(long count); }
    static void fetch(String address, long limit, OutputStream out, Progress progress) throws Exception {
        URL next = new URL(address);
        long start = SystemClock.elapsedRealtime();
        for (int hop = 0; hop <= 5; hop++) {
            if (!"https".equals(next.getProtocol()) || next.getUserInfo() != null || next.getRef() != null ||
                    next.getHost().isEmpty() || (next.getPort() != -1 && next.getPort() != 443 && !next.toString().startsWith(BuildConfig.UPDATE_ORIGIN)))
                throw new IOException("下载链接必须使用 HTTPS");
            HttpsURLConnection conn = (HttpsURLConnection) next.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept-Encoding", "identity");
            try {
                int status = conn.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = conn.getHeaderField("Location");
                    if (location == null) throw new IOException("下载重定向缺少地址");
                    next = new URL(next, location);
                    continue;
                }
                if (status == 404) throw new FileNotFoundException("CNB 返回 404，请核对网络、仓库权限和附件");
                if (status != 200) throw new IOException("CNB 返回 " + status + "，请核对网络、仓库权限和附件");
                String contentType = conn.getContentType();
                if (contentType != null && contentType.toLowerCase(java.util.Locale.ROOT).startsWith("text/html"))
                    throw new IOException("更新入口未返回发布文件");
                long declared = conn.getContentLengthLong();
                if (declared > limit) throw new IOException("响应超过允许大小");
                long total = 0;
                try (InputStream input = conn.getInputStream()) {
                    byte[] buffer = new byte[65536];
                    for (int n; (n = input.read(buffer)) != -1;) {
                        total += n;
                        if (total > limit || SystemClock.elapsedRealtime() - start > 300000)
                            throw new IOException("下载超时或文件过大");
                        out.write(buffer, 0, n);
                        if (progress != null) progress.bytes(total);
                    }
                }
                if (declared >= 0 && total != declared) throw new IOException("下载不完整");
                return;
            } finally { conn.disconnect(); }
        }
        throw new IOException("下载重定向次数过多");
    }

    static CnbRelease check(Context c, String repo) throws Exception {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        fetch(manifestUrl(repo), 65536, data, null);
        return new CnbRelease(c, signedPayload(data.toByteArray(), BuildConfig.UPDATE_KEY));
    }

    static JSONObject signedPayload(byte[] raw, String publicKey) throws Exception {
        JSONObject envelope = new JSONObject(new String(raw,StandardCharsets.UTF_8));
        byte[] payload = android.util.Base64.decode(envelope.getString("payload"), android.util.Base64.DEFAULT);
        byte[] signature = android.util.Base64.decode(envelope.getString("signature"), android.util.Base64.DEFAULT);
        byte[] key = android.util.Base64.decode(publicKey, android.util.Base64.DEFAULT);
        java.security.Signature verifier = java.security.Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(java.security.KeyFactory.getInstance("EC").generatePublic(
                new java.security.spec.X509EncodedKeySpec(key)));
        verifier.update(payload);
        if (!verifier.verify(signature)) throw new IOException("更新清单签名不符");
        return new JSONObject(new String(payload, StandardCharsets.UTF_8));
    }

    static long code(PackageInfo info) {
        return Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }

    static Signature[] signers(PackageInfo info) {
        if (Build.VERSION.SDK_INT < 28) return info.signatures;
        return info.signingInfo == null ? null : info.signingInfo.getApkContentsSigners();
    }

    static String certificateDigest(Signature signer) throws Exception {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(signer.toByteArray());
        StringBuilder hex = new StringBuilder(64);
        for (byte b : digest) hex.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return hex.toString();
    }

    void verify(Context c, File apk) throws Exception {
        if (apk.length() != size || !hash.equals(AdvancedComponentInstaller.sha256(apk)))
            throw new IOException("文件大小或 SHA-256 校验失败");
        PackageManager pm = c.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = pm.getPackageInfo(c.getPackageName(), flags);
        PackageInfo archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (archive == null || !installed.packageName.equals(archive.packageName))
            throw new IOException("APK 包名不匹配");
        if (code <= code(installed) || code != code(archive) || !name.equals(archive.versionName))
            throw new IOException("APK 版本不匹配或未高于已安装版本");
        Signature[] expected = signers(installed), actual = signers(archive);
        if (expected == null || expected.length != 1 || !Arrays.equals(expected, actual) ||
                !BuildConfig.UPDATE_CERT.equals(certificateDigest(expected[0])))
            throw new IOException("APK 签名与当前悦伴不匹配");
    }
}
