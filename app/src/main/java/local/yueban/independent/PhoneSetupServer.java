package local.yueban.independent;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.util.Base64;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/** Serves only the phone setup page and its authenticated JSON API on one LAN address. */
final class PhoneSetupServer implements Closeable {
    private static final long LIFETIME = TimeUnit.MINUTES.toMillis(15);
    private static final int MAX_HEADERS = 12 * 1024;
    private static final int MAX_BODY = 48 * 1024;
    private final ServerSocket listener;
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(0, 4, 30, TimeUnit.SECONDS,
            new SynchronousQueue<>());
    private final Set<Socket> clients = ConcurrentHashMap.newKeySet();
    final PhoneSetupConfig config;
    final PhoneWizardBridge wizard;
    private final byte[] page;
    private final String scriptSources;
    private final String webBuild;
    private final byte[] credential;
    final String origin, link;
    final long deadline;
    private volatile boolean closed;

    static Inet4Address lan(Context context) {
        ConnectivityManager manager = context.getSystemService(ConnectivityManager.class);
        List<Network> networks = new ArrayList<>(Arrays.asList(manager.getAllNetworks()));
        Network active = manager.getActiveNetwork();
        if (active != null && networks.remove(active)) networks.add(0, active);
        for (Network network : networks) {
            NetworkCapabilities caps = manager.getNetworkCapabilities(network);
            if (caps == null || (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                    && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                    || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue;
            LinkProperties properties = manager.getLinkProperties(network);
            if (properties == null) continue;
            for (LinkAddress link : properties.getLinkAddresses()) {
                InetAddress address = link.getAddress();
                if (address instanceof Inet4Address && !address.isLoopbackAddress())
                    return (Inet4Address) address;
            }
        }
        return null;
    }

    static String visibleGuide(String source) throws org.json.JSONException {
        if (PosterMediaSection.ENABLED && NavigationPreferences.CLASSIC_GAMES_ENABLED) return source;
        org.json.JSONArray topics = new org.json.JSONArray(source);
        for (int i = topics.length() - 1; i >= 0; i--) {
            org.json.JSONObject topic=topics.getJSONObject(i);
            String id=topic.optString("id");
            if ((!PosterMediaSection.ENABLED && "media".equals(id)) ||
                    (!NavigationPreferences.CLASSIC_GAMES_ENABLED && "classic".equals(id))) topics.remove(i);
            else if(!NavigationPreferences.CLASSIC_GAMES_ENABLED && "games".equals(id)){
                String updated=topic.toString().replace("游戏或经典游戏","游戏");
                topics.put(i,new org.json.JSONObject(updated));
            }
        }
        return topics.toString();
    }

    static String orderPage(Context context, String name) throws IOException {
        return new String(readAsset(context,name),StandardCharsets.UTF_8).replace("<!--PHONE_ORDER-->",
                new String(readAsset(context,"phone-order.html"),StandardCharsets.UTF_8));
    }

    private static byte[] readAsset(Context context, String name) throws java.io.IOException {
        try (InputStream in = context.getAssets().open(name);
             ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) data.write(buffer, 0, read);
            return data.toByteArray();
        }
    }

    PhoneSetupServer(Context context, Inet4Address address) throws Exception {
        this(context, address, false);
    }

    private final Context app;
    private final boolean wallpaper;
    private final PhoneRemoteHost remote;
    PhoneSetupServer(Context context, Inet4Address address, boolean wallpaper) throws Exception {
        this(context, address, wallpaper, null);
    }

    PhoneSetupServer(Context context, Inet4Address address, boolean wallpaper, PhoneRemoteHost remote) throws Exception {
        this.app = context.getApplicationContext();
        this.remote = remote;
        this.wallpaper = wallpaper;
        if (wallpaper) config = null;
        else if (remote != null) config = new PhoneSetupConfig(app, null, null);
        else config = new PhoneSetupConfig(app);
        if (remote != null) {
            String html = orderPage(context,"phone-remote.html");
            html = html.replace("<!--CLASSIC_DOWNLOAD-->", BuildConfig.CLASSIC_COMPANION_DOWNLOAD_URL.isEmpty() ? "closed" : "open");
            String guide = visibleGuide(new String(readAsset(context, "remote-guide.json"), StandardCharsets.UTF_8));
            String images = new String(readAsset(context, "remote-guide-images.json"), StandardCharsets.UTF_8);
            String bundle = html.replace("<!--GUIDE_IMAGES-->", images).replace("<!--LOCAL_GUIDE-->", guide.replace("<", "\\u003c"));
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bundle.getBytes(StandardCharsets.UTF_8));
            webBuild = "V1.2-" + Base64.encodeToString(Arrays.copyOf(digest, 12), Base64.NO_WRAP | Base64.URL_SAFE);
            page = bundle.replace("<!--WEB_BUILD-->", webBuild).getBytes(StandardCharsets.UTF_8);
        } else {
            webBuild = null;
            page = wallpaper ? readAsset(context,"wallpaper-upload.html") : orderPage(context,"phone-setup.html").getBytes(StandardCharsets.UTF_8);
        }
        scriptSources = scriptPolicy(page);
        SecureRandom random = new SecureRandom();
        byte[] secret = new byte[24];
        random.nextBytes(secret);
        String token = Base64.encodeToString(secret, Base64.NO_WRAP | Base64.NO_PADDING | Base64.URL_SAFE);
        credential = ("Bearer " + token).getBytes(StandardCharsets.US_ASCII);
        listener = new ServerSocket();
        try {
            listener.setReuseAddress(true);
            listener.bind(new InetSocketAddress(address, remote == null ? 0 : PhoneRemoteHost.PORT), 8);
            listener.setSoTimeout(1000);
        } catch (Exception e) {
            listener.close();
            throw e;
        }
        origin = "http://" + address.getHostAddress() + ":" + listener.getLocalPort();
        link = origin + "/#" + token;
        deadline = SystemClock.elapsedRealtime() + LIFETIME;
        wizard = !wallpaper && remote == null ? new PhoneWizardBridge(this::active) : null;
    }

    void start() { new Thread(this::accept, "yueban-phone-listener").start(); }

    boolean active() { return !closed && (remote != null || SystemClock.elapsedRealtime() < deadline); }

    private void accept() {
        try {
            while (active()) {
                Socket client;
                try { client = listener.accept(); } catch (SocketTimeoutException timeout) { continue; }
                clients.add(client);
                try {
                    workers.execute(() -> {
                        try (Socket socket = client) {
                            if (!active()) return;
                            socket.setSoTimeout(5500);
                            handle(socket);
                        } catch (Exception disconnected) {
                            // The browser may cancel a request when its page closes.
                        } finally { clients.remove(client); }
                    });
                } catch (RejectedExecutionException busy) {
                    clients.remove(client);
                    client.close();
                }
            }
        } catch (IOException stopped) { /* Listening ended. */ }
        finally {
            close();
            // Notify outside close()'s lock. The host can also close us on a LAN change.
            if (remote != null) remote.listenerStopped(this);
        }
    }

    private static String line(InputStream in, int[] budget) throws IOException {
        StringBuilder result = new StringBuilder();
        while (--budget[0] >= 0) {
            int value = in.read();
            if (value == -1) throw new EOFException();
            if (value == '\r' && --budget[0] >= 0 && in.read() == '\n') return result.toString();
            if (value < 32 || value > 126) throw new IOException();
            result.append((char)value);
        }
        throw new IOException();
    }

    private void handle(Socket socket) throws Exception {
        InputStream in = new BufferedInputStream(socket.getInputStream());
        OutputStream out = socket.getOutputStream();
        int[] budget = {MAX_HEADERS};
        String[] request = line(in, budget).split(" ", -1);
        if (request.length != 3 || !"HTTP/1.1".equals(request[2])) return;
        Map<String, String> headers = new HashMap<>();
        for (;;) {
            String header = line(in, budget);
            if (header.isEmpty()) break;
            int colon = header.indexOf(':');
            if (colon <= 0) return;
            String name = header.substring(0, colon).toLowerCase(Locale.US);
            if (!name.matches("[a-z0-9!#$%&'*+.^`_|~-]+")) return;
            if (headers.put(name, header.substring(colon + 1).trim()) != null) return;
        }
        if (!origin.equals("http://" + headers.get("host")) || headers.containsKey("transfer-encoding")) {
            error(out, "400 Bad Request", "请求地址无效"); return;
        }
        if (webBuild != null && "GET".equals(request[0]) && "/remote-build".equals(request[1])) {
            reply(out, "200 OK", "text/plain; charset=utf-8", webBuild.getBytes(StandardCharsets.US_ASCII));
            return;
        }
        if ("GET".equals(request[0]) && "/".equals(request[1])) {
            reply(out, "200 OK", "text/html; charset=utf-8", page, remote != null, scriptSources); return;
        }
        if (!"POST".equals(request[0]) || !request[1].matches("/api/[A-Za-z0-9_-]{1,40}")) {
            error(out, "404 Not Found", "没有这个操作"); return;
        }
        String auth = headers.get("authorization");
        if (!active() || auth == null
                || (remote == null && !MessageDigest.isEqual(credential, auth.getBytes(StandardCharsets.US_ASCII)))
                || (remote != null && !remote.authorized(this, request[1], auth))
                || !sameOrigin(origin, headers)) {
            error(out, "403 Forbidden", "请重新扫描盒子上的二维码"); return;
        }
        if (!headers.getOrDefault("content-length", "").matches("[0-9]{1,10}")) {
            error(out, "400 Bad Request", "请求长度无效"); return;
        }
        if(remote!=null && "/api/wallpaperUpload".equals(request[1])){
            try{
                int length=Integer.parseInt(headers.getOrDefault("content-length","0"));
                json(out,"200 OK",RemoteWallpapers.upload(app,remote,this,auth,in,length,headers));
            }catch(SecurityException stale){
                error(out,"403 Forbidden","配对已失效，请重新扫码");
            }catch(PhoneSetupConfig.InputError invalid){
                error(out,"400 Bad Request",invalid.getMessage());
            }catch(IllegalArgumentException invalid){
                error(out,"400 Bad Request","图片或上传参数无效，请重新选择");
            }catch(IOException failure){
                error(out,"400 Bad Request","上传中断或主机无法保存，请重试");
            }
            return;
        }
        if (remote != null && "/api/wallpaper-video".equals(request[1])) {
            try {
                RemoteWallpapers.unlocked(app);
                RemoteWallpapers.uploadId(headers);
                RemoteWallpapers.applyAfterUpload(headers);
                upload(in,out,headers,true);
            } catch (PhoneSetupConfig.InputError invalid) {
                error(out,"400 Bad Request",invalid.getMessage());
            } catch (SecurityException stale) {
                error(out,"403 Forbidden","配对已失效，请重新扫码");
            }
            return;
        }
        if (wallpaper) {
            boolean video = "/api/wallpaper-video".equals(request[1]);
            if (!video && !"/api/wallpaper".equals(request[1])) { error(out,"404 Not Found","没有这个操作"); return; }
            try {
                PhoneSetupConfig.requireUnlocked(app);
                synchronized (credential) { upload(in, out, headers, video); }
            } catch (PhoneSetupConfig.InputError locked) {
                error(out,"400 Bad Request",locked.getMessage());
            }
            return;
        }
        String type = headers.get("content-type");
        if (type == null || !"application/json".equalsIgnoreCase(type.split(";", 2)[0].trim())) {
            error(out, "415 Unsupported Media Type", "需要 JSON 请求"); return;
        }
        int length;
        try { length = Integer.parseInt(headers.get("content-length")); }
        catch (NumberFormatException e) { length = -1; }
        if (length < 0 || length > MAX_BODY) {
            error(out, "400 Bad Request", "请求大小无效"); return;
        }
        byte[] body = new byte[length];
        new DataInputStream(in).readFully(body);
        JSONObject input;
        try { input = new JSONObject(new String(body, StandardCharsets.UTF_8)); }
        catch (org.json.JSONException invalid) { error(out, "400 Bad Request", "配置格式无效"); return; }
        if (!active()) return;
        try {
            String operation = request[1].substring(5);
            if (remote != null) {
                JSONObject result = remote.handle(this, operation, auth, input);
                json(out, "200 OK", result);
                return;
            }
            PhoneSetupConfig.requireUnlocked(app);
            JSONObject result = "setup".equals(operation) ? wizard.request(input) : config.handle(operation, input);
            if ("progress".equals(operation)) result.put("setup", wizard.state());
            json(out, "200 OK", result);
        } catch (SecurityException stale) {
            error(out, "403 Forbidden", "配对已失效，请重新扫描电视上的二维码");
        } catch (PhoneRemoteInput.AccessibilityRequired required) {
            json(out, "400 Bad Request", new JSONObject().put("code", "accessibilityRequired").put("error", required.getMessage()));
        } catch (PhoneSetupConfig.InputError invalid) {
            error(out, "400 Bad Request", invalid.getMessage());
        } catch (Exception failure) {
            error(out, "500 Internal Server Error", "盒子未能完成操作，请重试");
        }
    }

    static boolean validWallpaperSize(int length, boolean video) {
        return length > 0 && length <= (video ? VideoWallpapers.MAX_BYTES : RemoteWallpapers.MAX_BYTES);
    }

    private void upload(InputStream in, OutputStream out, Map<String,String> headers, boolean video) throws Exception {
        int length;
        try { length = Integer.parseInt(headers.get("content-length")); }
        catch (NumberFormatException invalid) { length = 0; }
        if (!validWallpaperSize(length, video)) {
            error(out, "413 Payload Too Large", video ? "请选择 1 GB 以内的视频" : "请选择 20 MB 以内的图片"); return;
        }
        File directory = video ? VideoWallpapers.directory(app) : app.getCacheDir();
        if (directory.getUsableSpace() < length + 32L*1024*1024) {
            error(out,"507 Insufficient Storage","手机存储空间不足"); return;
        }
        File file = File.createTempFile("wallpaper-", ".tmp", directory);
        try {
            try (OutputStream dest = new FileOutputStream(file)) {
                byte[] buffer = new byte[32768];
                while (length > 0 && active()) {
                    int count = in.read(buffer, 0, Math.min(buffer.length,length));
                    if (count < 0) throw new EOFException();
                    dest.write(buffer, 0, count);
                    length -= count;
                }
            }
            if (!active() || length != 0) return;
            if(remote==null)PhoneSetupConfig.requireUnlocked(app);
            if (video) {
                try {
                    String name = java.net.URLDecoder.decode(headers.getOrDefault("x-wallpaper-name","动态壁纸"),"UTF-8");
                    if (remote == null) {
                        VideoWallpapers.publish(app,file,name);
                    } else {
                        VideoWallpapers.validateUploadedVideo(file);
                        synchronized(remote) {
                            if (!active() || !remote.authorized(this,"/api/wallpaper-video",headers.get("authorization")))
                                throw new SecurityException();
                            RemoteWallpapers.unlocked(app);
                            boolean apply=RemoteWallpapers.applyAfterUpload(headers);
                            VideoWallpapers.save(app,file,name,RemoteWallpapers.uploadId(headers),apply);
                            if(apply) app.getContentResolver().notifyChange(HomeProvider.ROOT,null);
                        }
                    }
                } catch (IOException | IllegalArgumentException invalid) {
                    error(out,"400 Bad Request","无法保存视频，请检查编码、分辨率及剩余空间"); return;
                }
                json(out,"200 OK",new JSONObject().put("ok",true)); return;
            }
            HomeStore store = new HomeStore(app);
            if (store.pictures().size() >= BackgroundLibrary.LIMIT) {
                error(out,"409 Conflict","壁纸已满，请先在盒子上删除一张"); return;
            }
            BackgroundLibrary library = new BackgroundLibrary(app, store);
            if (!library.importAndSelect(android.net.Uri.fromFile(file))) {
                error(out,"400 Bad Request","无法读取图片，请尝试 JPG 或 PNG"); return;
            }
            json(out,"200 OK",new JSONObject().put("ok",true));
        } finally { file.delete(); }
    }

    private static void error(OutputStream out, String status, String message) throws Exception {
        json(out, status, new JSONObject().put("error", message));
    }

    private static void json(OutputStream out, String status, JSONObject value) throws IOException {
        reply(out, status, "application/json; charset=utf-8", value.toString().getBytes(StandardCharsets.UTF_8));
    }

    // Older LAN browsers may omit both hints. Host and bearer checks are always mandatory.
    static boolean sameOrigin(String origin, Map<String,String> headers) {
        return origin.equals(headers.getOrDefault("origin", origin))
                && "same-origin".equals(headers.getOrDefault("sec-fetch-site", "same-origin"));
    }

    // Only plain executable script blocks from the bundled, rendered UTF-8 page.
    // JSON data blocks are inert. HTML parsing normalizes line breaks before CSP hashing.
    static String scriptPolicy(byte[] page) throws IOException {
        String html = new String(page, StandardCharsets.UTF_8).replace("\r\n", "\n").replace('\r','\n');
        StringJoiner allowed = new StringJoiner(" ").setEmptyValue("'none'");
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            int cursor = 0;
            while ((cursor = html.indexOf("<script>", cursor)) >= 0) {
                cursor += 8;
                int end = html.indexOf("</script>", cursor);
                if (end < 0) throw new IOException("Incomplete bundled script");
                byte[] script = html.substring(cursor, end).getBytes(StandardCharsets.UTF_8);
                allowed.add("'sha256-" + Base64.encodeToString(sha.digest(script), Base64.NO_WRAP) + "'");
                cursor = end + 9;
            }
            return allowed.toString();
        } catch (java.security.NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    private static void reply(OutputStream out, String status, String type, byte[] value) throws IOException {
        reply(out,status,type,value,false,"'none'");
    }

    private static void reply(OutputStream out,String status,String type,byte[] value,boolean remotePage,String scripts) throws IOException {
        String headers = "HTTP/1.1 " + status + "\r\nContent-Type: " + type
                + "\r\nContent-Length: " + value.length + "\r\nConnection: close\r\nCache-Control: no-store"
                + "\r\nReferrer-Policy: no-referrer\r\nX-Content-Type-Options: nosniff"
                + "\r\nX-Frame-Options: DENY\r\nCross-Origin-Resource-Policy: same-origin"
                + "\r\nContent-Security-Policy: default-src 'none'; script-src " + scripts + "; style-src 'unsafe-inline'; connect-src 'self'; img-src data:" + (remotePage ? " blob:; media-src blob:" : "") + "; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.US_ASCII));
        out.write(value);
        out.flush();
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        if (wizard != null) wizard.close();
        if (config != null) config.closeDraft();
        try { listener.close(); } catch (IOException ignored) { }
        for (Socket client : clients) try { client.close(); } catch (IOException ignored) { }
        workers.shutdownNow();
    }
}
