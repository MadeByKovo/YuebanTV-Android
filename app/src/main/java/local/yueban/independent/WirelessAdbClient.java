package local.yueban.independent;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import io.github.muntashirakon.adb.AdbConnection;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.PairingConnectionCtx;
import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Date;
import java.util.concurrent.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.security.auth.x500.X500Principal;
import org.bouncycastle.x509.X509V3CertificateGenerator;

/** Fixed local operations only. Never accepts a host or arbitrary shell command. */
final class WirelessAdbClient implements AutoCloseable {
    private static final String DEVICE_NAME = BuildConfig.COEXIST_TEST ? "Yueban RC1 Test" : "Yueban Launcher";
    private static final String KEY_ALIAS="yueban.wireless.adb.identity.v1";
    private static final Object KEY_LOCK=new Object();
    private final Context context;
    private final PrivateKey privateKey;
    private final Certificate certificate;
    private volatile PairingConnectionCtx pairing;
    private volatile AdbConnection connection;
    private volatile boolean closed;
    private final ScheduledExecutorService watchdog=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"WirelessAdbDeadline");t.setDaemon(true);return t;});

    static boolean hasSavedIdentity(Context context) { return new File(context.getNoBackupFilesDir(),"wireless-control/identity-v1.enc").isFile(); }
    WirelessAdbClient(Context context) throws Exception { this(context,false); }
    WirelessAdbClient(Context context,boolean existingOnly) throws Exception {
        this.context=context.getApplicationContext();
        synchronized(KEY_LOCK) {
            if(existingOnly&&!hasSavedIdentity(this.context))throw new IOException("Saved identity required");
            File dir=new File(this.context.getNoBackupFilesDir(),"wireless-control");
            if(!dir.isDirectory()&&!dir.mkdirs()) throw new IOException("无法保存本机配对身份");
            AtomicFile identity=new AtomicFile(new File(dir,"identity-v1.enc"));
            KeyStore store=KeyStore.getInstance("AndroidKeyStore"); store.load(null);
            if(!store.containsAlias(KEY_ALIAS)) {
                if(existingOnly)throw new IOException("Saved identity unavailable");
                if(identity.getBaseFile().exists()) throw new IOException("配对密钥不可用，需要重新设置");
                KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
                generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
                generator.generateKey();
            }
            SecretKey wrappingKey=(SecretKey)store.getKey(KEY_ALIAS,null);
            if(identity.getBaseFile().exists()) {
                byte[] encoded=identity.readFully();
                if(encoded.length<29||encoded.length>16384) throw new IOException("配对身份文件无效");
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,wrappingKey,new GCMParameterSpec(128,Arrays.copyOfRange(encoded,0,12)));
                byte[] plain=cipher.doFinal(encoded,12,encoded.length-12);
                try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(plain))) {
                    int length=in.readInt(); if(length<1||length>8192||length>in.available()) throw new IOException("配对身份无效");
                    byte[] keyBytes=new byte[length];in.readFully(keyBytes);
                    try {privateKey=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(keyBytes));} finally {Arrays.fill(keyBytes,(byte)0);}
                    certificate=CertificateFactory.getInstance("X.509").generateCertificate(in);
                } finally {Arrays.fill(plain,(byte)0);}
            } else {
                if(existingOnly)throw new IOException("Saved identity disappeared");
                KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);
                java.security.KeyPair pair=generator.generateKeyPair();privateKey=pair.getPrivate();
                X509V3CertificateGenerator cert=new X509V3CertificateGenerator();
                X500Principal name=new X500Principal("CN=Yueban Local Control");
                cert.setSerialNumber(new BigInteger(128,new SecureRandom()).add(BigInteger.ONE));
                cert.setIssuerDN(name);cert.setSubjectDN(name);cert.setPublicKey(pair.getPublic());
                cert.setNotBefore(new Date(System.currentTimeMillis()-86400000L));
                cert.setNotAfter(new Date(System.currentTimeMillis()+10L*365*86400000L));
                cert.setSignatureAlgorithm("SHA256WithRSAEncryption");
                certificate=cert.generate(privateKey);
                byte[] keyBytes=privateKey.getEncoded();
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();DataOutputStream out=new DataOutputStream(bytes);
                out.writeInt(keyBytes.length);out.write(keyBytes);out.write(certificate.getEncoded());out.close();
                byte[] plain=bytes.toByteArray(); Arrays.fill(keyBytes,(byte)0);
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,wrappingKey);
                byte[] encrypted;
                try {encrypted=cipher.doFinal(plain);} finally {Arrays.fill(plain,(byte)0);}
                FileOutputStream target=null;
                try {target=identity.startWrite();target.write(cipher.getIV());target.write(encrypted);identity.finishWrite(target);}
                catch(Exception e){identity.failWrite(target);throw e;}
            }
        }
    }

    static void validatePort(int port) {
        if(port<1||port>65535) throw new IllegalArgumentException("端口无效");
    }
    static void validateCode(String code) {
        if(code==null||!code.matches("[0-9]{6}")) throw new IllegalArgumentException("请输入6位配对码");
    }
    private void checkOpen() throws IOException {
        if(closed||Thread.currentThread().isInterrupted()) throw new IOException("连接已取消或超时");
    }
    boolean pair(int port,String code) throws Exception {
        validatePort(port);validateCode(code);checkOpen();
        ScheduledFuture<?> deadline=watchdog.schedule(this::close,25,TimeUnit.SECONDS);
        byte[] password=code.getBytes(StandardCharsets.US_ASCII);
        PairingConnectionCtx operation=null;
        try {
            operation=new PairingConnectionCtx("127.0.0.1",port,password,privateKey,certificate,DEVICE_NAME);
            pairing=operation;checkOpen();operation.start();checkOpen();
            context.getSharedPreferences("wireless_status",0).edit().putBoolean("paired",true).remove("verified").apply();
            return true;
        } finally {
            deadline.cancel(false);pairing=null;
            if(operation!=null)operation.destroyAfterUse();Arrays.fill(password,(byte)0);
        }
    }
    String connectAndStart(int port) throws Exception {
        return connectLocal(port, true, false, false);
    }
    void verifyLocalPairing(int port) throws Exception {
        connectLocal(port, false, false, false);
    }
    void adaptHongguo(int port) throws Exception {
        validatePort(port);
        checkOpen();
        ScheduledFuture<?> deadline = watchdog.schedule(this::close, 150, TimeUnit.SECONDS);
        try (InputStream asset = context.getAssets().open("hongguo_display.sh");
             BufferedReader reader = new BufferedReader(new InputStreamReader(asset, StandardCharsets.UTF_8))) {
            StringBuilder script = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) script.append(line).append('\n');
            connection = new AdbConnection.Builder("127.0.0.1", port).setApi(Build.VERSION.SDK_INT)
                .setPrivateKey(privateKey).setCertificate(certificate).setDeviceName(DEVICE_NAME).build();
            if (!connection.connect(8, TimeUnit.SECONDS, true)) throw new IOException("无线调试连接失败");
            permissionShell(connection, script.toString().trim());
        } finally {
            deadline.cancel(false);
        }
    }
    String startSharedHdmiPanel(int port) throws Exception {
        String[] readiness = new String[1];
        runDisplayOperation(port, shell -> {
            String result = shell.run("apk=$(pm path " + BuildConfig.APPLICATION_ID + " | head -n 1); "
                    + "watch=$(unzip -p \"${apk#package:}\" assets/hdmi_panel.sh) && test -n \"$watch\" "
                    + "&& sh -c \"$watch\" hdmi-panel shared");
            readiness[0] = SharedHdmiPairing.parseReadiness(result);
        });
        return readiness[0];
    }

    interface DisplayOperation { void run(DisplayCommand shell) throws Exception; }

    // Only the saved loopback identity can open a shared control link.
    private int controlPort;
    private ScheduledFuture<?> idleExpiry;

    static WirelessAdbClient forControl(Context app,int port) throws Exception {
        validatePort(port);
        WirelessAdbClient client=new WirelessAdbClient(app,true);
        client.controlPort=port;
        return client;
    }
    int controlPort(){return controlPort;}

    private void connectDisplay(int port) throws Exception {
        checkOpen();
        connection = new AdbConnection.Builder("127.0.0.1", port).setApi(Build.VERSION.SDK_INT)
                .setPrivateKey(privateKey).setCertificate(certificate).setDeviceName(DEVICE_NAME).build();
        if(controlPort!=0)connection.setReadTimeout(0);
        if(!connection.connect(8,TimeUnit.SECONDS,true))throw new IOException("无线调试连接失败");
        checkOpen();
    }

    // Called once by the owner, before other users can open a stream.
    void connectControl() throws Exception {
        validatePort(controlPort);
        ScheduledFuture<?> deadline=watchdog.schedule(this::close,25,TimeUnit.SECONDS);
        try {
            connectDisplay(controlPort);
            android.util.Log.i("YuebanControl","wireless connection opened");
        } finally { deadline.cancel(false); }
    }

    void runDisplayOperation(int port, DisplayOperation operation) throws Exception {
        validatePort(port);
        checkOpen();
        ScheduledFuture<?> deadline = watchdog.schedule(this::close, 25, TimeUnit.SECONDS);
        try {
            if(controlPort==0)connectDisplay(port);
            else if(port!=controlPort || !connectedForControl())throw new IOException("无线调试连接已断开");
            operation.run(command -> permissionShell(connection, command));
        } finally {
            deadline.cancel(false);
        }
    }

    boolean connectedForControl() {
        AdbConnection active=connection;
        return controlPort!=0 && !closed && active!=null && active.isConnected() && active.isConnectionEstablished();
    }

    void expireControlConnection(Runnable expire,long millis) {
        if(idleExpiry!=null)idleExpiry.cancel(false);
        idleExpiry=watchdog.schedule(expire,millis,TimeUnit.MILLISECONDS);
    }

    interface DisplayCommand { String run(String command) throws Exception; }
    static void rotateHdmi(android.view.Display display, int rotation, DisplayCommand shell) throws Exception {
        if (!DeviceCapabilities.wiredMirror(display)) throw new IOException("HDMI 已断开");
        if (rotation != 0 && rotation != 1 && rotation != 3) throw new IOException("无效方向");
        String command = "wm user-rotation -d " + display.getDisplayId();
        shell.run(command + " lock " + rotation);
        for (int i=0;i<24 && display.isValid() && display.getRotation()!=rotation;i++) Thread.sleep(100);
        if (!display.isValid() || display.getRotation()!=rotation || !("lock " + rotation).equals(shell.run(command).trim()))
            throw new IOException("系统未确认外接屏方向");
    }

    static int mirrorDpi(android.view.Display.Mode mode){
        return Math.max(72,Math.round(Math.max(mode.getPhysicalWidth(),mode.getPhysicalHeight())*160f/960f));
    }
    static String portraitCanvas(android.view.Display.Mode mode){
        int w=mode.getPhysicalWidth(),h=mode.getPhysicalHeight();
        return Math.min(w,h)+"x"+Math.max(w,h);
    }

    // A size alone is not evidence that Yueban owns the override. Require the
    // same density lease, physical panel and current HDMI geometry as well.
    static String innerTarget(String size,String density,String lease,String origin,
                              android.view.Display.Mode mode,android.view.Display.Mode[] supported){
        String[] fields=origin.split(":",-1);
        if(fields.length!=4 || !fields[0].matches("[1-9][0-9]{1,3}")
                || !fields[1].matches("reset|[1-9][0-9]{1,3}")
                || !fields[2].matches("[1-9][0-9]{2,4}x[1-9][0-9]{2,4}")
                || !fields[3].matches("reset|[1-9][0-9]{2,4}x[1-9][0-9]{2,4}"))return null;
        int dpi=mirrorDpi(mode);
        if(!lease.equals(fields[1]+":"+dpi)
                || !density.equals("Physical density: "+fields[0]+"\nOverride density: "+dpi))return null;
        String physical="Physical size: "+fields[2];
        if(size.equals(physical))return ""; // density watcher only
        if(!size.equals(physical+"\nOverride size: "+portraitCanvas(mode)))return null;
        // A previous HDMI resolution can already be present at first capture.
        // Preserve any saved size not attributable to this sink.
        for(android.view.Display.Mode other:supported)
            if(fields[3].equals(portraitCanvas(other)) && !fields[3].equals(portraitCanvas(mode)))return "reset";
        return fields[3];
    }
    static void releaseInner(android.view.Display sink, DisplayCommand shell) throws Exception {
        if(!DeviceCapabilities.wiredMirror(sink))return;
        android.view.Display.Mode mode=sink.getMode();
        String get="settings --user current get secure yueban_density_";
        String lease=shell.run(get+"lease_v2").trim();
        if(!lease.endsWith(":"+mirrorDpi(mode)))return;
        String origin=shell.run(get+"origin_v2").trim();
        String size=shell.run("wm size").trim().replace("\r\n","\n");
        String density=shell.run("wm density").trim().replace("\r\n","\n");
        String target=innerTarget(size,density,lease,origin,mode,sink.getSupportedModes());
        if(target==null || !lease.equals(shell.run(get+"lease_v2").trim())
                || !origin.equals(shell.run(get+"origin_v2").trim())
                || !density.equals(shell.run("wm density").trim().replace("\r\n","\n"))
                || !size.equals(shell.run("wm size").trim().replace("\r\n","\n"))
                || !DeviceCapabilities.wiredMirror(sink) || sink.getMode().getModeId()!=mode.getModeId())return;
        if(!target.isEmpty()){
            shell.run("wm size "+target);
            String expected=size.split("\n")[0]+("reset".equals(target)?"":"\nOverride size: "+target);
            if(!expected.equals(shell.run("wm size").trim().replace("\r\n","\n")))
                throw new IOException("内屏尺寸未恢复");
        }
        // The shared density transaction rechecks ownership and suppresses
        // the existing detached watcher until this HDMI is unplugged.
        changeDensity(shell,"release");
        String old=origin.split(":")[1];
        String expected=density.split("\n")[0]+("reset".equals(old)?"":"\nOverride density: "+old);
        if(!expected.equals(shell.run("wm density").trim().replace("\r\n","\n")))
            throw new IOException("内屏密度未恢复");
        android.util.Log.i("YuebanCover","Restored inner display, HDMI="+sink.getDisplayId());
    }

    // Keep the canvas receipt separate from the density lease, which the
    // existing HDMI watcher may have already released when removal arrives.
    private static final String SIZE_KEY="secure yueban_cover_canvas_v1";
    private static final String GET_SIZE="settings --user current get "+SIZE_KEY;
    private static final String PIXELS="[1-9][0-9]{2,4}x[1-9][0-9]{2,4}";
    static String canvasRecord(String previous,String nativeSize,String before,String canvas){
        if(!nativeSize.matches(PIXELS) || !before.matches("reset|"+PIXELS) || !canvas.matches(PIXELS))
            throw new IllegalArgumentException("无效画布");
        String[] old=previous.split(":",-1);
        if(old.length==3 && nativeSize.equals(old[0]) && old[1].matches("reset|"+PIXELS)
                && before.equals(old[2]))before=old[1];
        return nativeSize+":"+before+":"+canvas;
    }
    static String unplugTarget(String receipt,String size){
        String[] fields=receipt.split(":",-1);
        if(fields.length!=3 || !fields[0].matches(PIXELS) || !fields[1].matches("reset|"+PIXELS)
                || !fields[2].matches(PIXELS) || !size.equals("Physical size: "+fields[0]+"\nOverride size: "+fields[2]))return null;
        return fields[1];
    }
    private static boolean detached(DisplayCommand shell)throws Exception{
        String inventory=shell.run("cmd display get-displays");
        return inventory.contains("Display id 0:") && inventory.contains("type INTERNAL")
                && !inventory.contains("type EXTERNAL");
    }
    static void unplugCanvas(DisplayCommand shell)throws Exception{
        String receipt=shell.run(GET_SIZE).trim();
        if("null".equals(receipt))return;
        String size=shell.run("wm size").trim().replace("\r\n","\n");
        String target=unplugTarget(receipt,size);
        if(!detached(shell) || !receipt.equals(shell.run(GET_SIZE).trim())
                || !size.equals(shell.run("wm size").trim().replace("\r\n","\n")) || !detached(shell))
            throw new IOException("外接屏或画布已变化");
        if(target!=null){
            shell.run("wm size "+target);
            String expected=size.split("\n")[0]+("reset".equals(target)?"":"\nOverride size: "+target);
            if(!expected.equals(shell.run("wm size").trim().replace("\r\n","\n")))
                throw new IOException("拔线尺寸恢复未获确认");
            android.util.Log.i("YuebanCover","Restored owned canvas on HDMI disconnect");
        }
        if(receipt.equals(shell.run(GET_SIZE).trim()))shell.run("settings --user current delete "+SIZE_KEY);
    }
    static void applyMirror(android.view.Display display, android.view.Display.Mode mode, DisplayCommand shell) throws Exception {
        applyMirror(display,mode,shell,false);
    }
    static void applyMirror(android.view.Display display, android.view.Display.Mode mode, DisplayCommand shell,boolean track) throws Exception {
        if (!DeviceCapabilities.isPresentation(display) && !DeviceCapabilities.wiredMirror(display))
            throw new IOException("外接屏已断开");
        new MirrorChange(display, mode, shell).apply(track && mode!=null && DeviceCapabilities.wiredMirror(display),false);
    }
    static void resumeCanvas(android.view.Display display,android.view.Display.Mode mode,DisplayCommand shell)throws Exception{
        if(mode==null || !MirrorSettings.trackCanvas(android.os.Build.MODEL,DeviceCapabilities.wiredMirror(display)))
            throw new IOException("无法确认重连显示器");
        new MirrorChange(display,mode,shell).apply(true,true);
    }
    static boolean ownsDensity(String lease,String current){
        if(lease==null || current==null || !lease.matches("(reset|[1-9][0-9]*):(reset|[1-9][0-9]*)"))return false;
        String owned=lease.substring(lease.indexOf(':')+1);
        return current.matches("Physical density: [1-9][0-9]*"+("reset".equals(owned)?"":"\nOverride density: "+owned));
    }

    // The remote, local picker and display helper share this one recovery path.
    // Keep the actual user preference (including "null"), not the negotiated mode.
    private static final class MirrorChange {
        final android.view.Display display;
        final android.view.Display.Mode mode;
        final DisplayCommand shell;
        final int id, originalMode;
        final String previous, requested, originalSize, originalDensity, nativeSize, oldOverride, canvas;
        final int dpi;
        boolean wroteSize;

        MirrorChange(android.view.Display display, android.view.Display.Mode mode, DisplayCommand shell) throws Exception {
            this.display=display;
            this.mode=mode;
            this.shell=shell;
            id=display.getDisplayId();
            originalMode=display.getMode().getModeId();
            previous=preference();
            originalSize=read("wm size");
            java.util.regex.Matcher size=java.util.regex.Pattern.compile(
                    "Physical size: ([1-9][0-9]{0,5})x([1-9][0-9]{0,5})(?:\nOverride size: ([1-9][0-9]{0,5}x[1-9][0-9]{0,5}))?").matcher(originalSize);
            if (!size.matches()) throw new IOException("无法确认原画布尺寸");
            nativeSize=size.group(1)+"x"+size.group(2);
            oldOverride=size.group(3)==null ? "reset" : size.group(3);
            originalDensity=read("wm density");
            if (!originalDensity.matches("Physical density: [1-9][0-9]*(?:\nOverride density: [1-9][0-9]*)?"))
                throw new IOException("无法确认原屏幕密度");
            if (mode==null) {
                requested="null";
                canvas="reset";
                dpi=0;
            } else {
                int w=mode.getPhysicalWidth(), h=mode.getPhysicalHeight();
                int lo=Math.min(w,h), hi=Math.max(w,h);
                boolean portrait=Integer.parseInt(size.group(1))<=Integer.parseInt(size.group(2));
                canvas=portrait ? lo+"x"+hi : hi+"x"+lo;
                dpi=mirrorDpi(mode);
                requested=w+" "+h+" "+mode.getRefreshRate();
            }
        }

        String read(String command) throws Exception {
            return shell.run(command).trim().replace("\r\n","\n");
        }

        String preference() throws Exception {
            String result=read("cmd display get-user-preferred-display-mode "+id);
            String prefix="User preferred display mode: ";
            if (!result.startsWith(prefix)) throw new IOException("无法读取输出模式");
            String value=result.substring(prefix.length());
            if (!value.matches("null|[1-9][0-9]{0,5} [1-9][0-9]{0,5} [0-9]{1,4}(?:\\.[0-9]+)?"))
                throw new IOException("无法核实原输出模式");
            return value;
        }

        void writeMode(String value) throws Exception {
            shell.run("null".equals(value) ? "cmd display clear-user-preferred-display-mode "+id
                    : "cmd display set-user-preferred-display-mode "+value+" "+id);
        }

        void checkDisplay() throws IOException {
            if (!DeviceCapabilities.isPresentation(display) && !DeviceCapabilities.wiredMirror(display))
                throw new IOException("外接屏已断开");
        }

        void checkTarget() throws Exception {
            checkDisplay();
            if (!requested.equals(preference()) || (mode!=null && display.getMode().getModeId()!=mode.getModeId()))
                throw new IOException("外接屏模式已变化");
            checkDisplay();
        }

        String expectedSize() {
            return "Physical size: "+nativeSize+("reset".equals(canvas) || nativeSize.equals(canvas)
                    ? "" : "\nOverride size: "+canvas);
        }

        void checkPanel(String size, boolean applying) throws Exception {
            if (!size.equals(read("wm size"))) throw new IOException("画布已变化，请刷新");
            String live=read("wm density");
            if (!originalDensity.equals(live)) {
                // The existing HDMI watcher may finish 1080p's lease before the picker.
                // A coincidental user value alone never grants permission to keep writing.
                if (!applying || dpi!=320 || !live.equals(originalDensity.split("\n")[0]+"\nOverride density: 320")
                        || !read("settings --user current get secure yueban_density_lease_v2").matches("(?:reset|[0-9]+):320")
                        || !live.equals(read("wm density")) || !size.equals(read("wm size")))
                    throw new IOException("密度已变化，请刷新");
            }
            checkDisplay();
        }

        void apply(boolean track,boolean reconnect) throws Exception {
            if(reconnect){
                // Automatic resume must not reacquire a user-released or conflicting lease.
                changeDensity(shell,"capture");
                if(!ownsDensity(read("settings --user current get secure yueban_density_lease_v2"),read("wm density")))
                    throw new IOException("保留外部密度设置");
            }else changeDensity(shell, mode==null ? "observe" : "manual-capture");
            if (mode!=null && !BuildConfig.COEXIST_TEST) {
                shell.run("apk=$(pm path " + BuildConfig.APPLICATION_ID + " | head -n 1); "
                        + "watch=$(unzip -p \"${apk#package:}\" assets/hdmi_density_watch.sh) && test -n \"$watch\" && sh -c \"$watch\"");
            }
            checkPanel(originalSize,true);
            if (!previous.equals(preference()) || display.getMode().getModeId()!=originalMode)
                throw new IOException("输出模式已变化，请刷新");
            checkDisplay();
            try {
                String receipt=null;
                writeMode(requested);
                if (mode!=null) {
                    for (int i=0;i<20 && display.isValid() && display.getMode().getModeId()!=mode.getModeId();i++)
                        Thread.sleep(150);
                }
                checkTarget();
                checkPanel(originalSize,true);
                if(track){
                    receipt=canvasRecord(read(GET_SIZE),nativeSize,oldOverride,canvas);
                    shell.run("settings --user current put "+SIZE_KEY+" "+receipt);
                    if(!receipt.equals(read(GET_SIZE)))throw new IOException("无法记录镜像画布");
                    checkTarget();
                    checkPanel(originalSize,true);
                }
                wroteSize=true;
                shell.run("wm size "+canvas);
                checkTarget();
                checkPanel(expectedSize(),true);
                changeDensity(shell, mode==null ? "release" : "manual-apply "+dpi);
                checkTarget();
                if (!expectedSize().equals(read("wm size"))) throw new IOException("系统未确认镜像画布尺寸");
                if (mode!=null && !read("wm density").matches("Physical density: [0-9]+\nOverride density: "+dpi))
                    throw new IOException("系统未确认镜像密度");
                if(reconnect && (receipt==null || !receipt.equals(read(GET_SIZE))
                        || !ownsDensity(read("settings --user current get secure yueban_density_lease_v2"),read("wm density"))))
                    throw new IOException("重连后的镜像记录已变化");
                checkDisplay();
            } catch (Exception failure) {
                try {
                    recover();
                } catch (Exception recovery) {
                    if (failure!=recovery) failure.addSuppressed(recovery);
                    throw new IOException("镜像切换中断，恢复未获确认，请检查外接屏",failure);
                }
                throw failure;
            }
        }

        // If the density changed, a completed write may merely have lost its reply.
        // Never split that pair or compensate for a different writer's change.
        void recover() throws Exception {
            checkDisplay();
            String current=preference();
            int active=display.getMode().getModeId();
            if (!requested.equals(current) || (mode!=null && active!=originalMode && active!=mode.getModeId()))
                throw new IOException("输出模式归属不明");
            String now=read("wm size");
            if (!originalSize.equals(now)) {
                if (!wroteSize || !expectedSize().equals(now)) throw new IOException("画布已变化");
                checkTarget();
                checkPanel(now,false);
                shell.run("wm size "+oldOverride);
            }
            checkPanel(originalSize,false);
            if (!previous.equals(requested)) {
                if (!requested.equals(preference()) || display.getMode().getModeId()!=active)
                    throw new IOException("输出模式已变化");
                checkDisplay();
                writeMode(previous);
                if (!previous.equals(preference())) throw new IOException("未恢复原输出偏好");
                checkPanel(originalSize,false);
            }
        }
    }

    private static void changeDensity(DisplayCommand shell, String operation) throws Exception {
        String command = "apk=$(pm path " + BuildConfig.APPLICATION_ID + " | head -n 1); "
                + "tool=$(unzip -p \"${apk#package:}\" assets/hdmi_density.sh) && test -n \"$tool\" "
                + "&& sh -c \"$tool\" density " + operation;
        String result = shell.run(command + " && echo YUEBAN_MIRROR_DENSITY_OK");
        if (!java.util.Arrays.asList(result.trim().split("\\r?\\n")).contains("YUEBAN_MIRROR_DENSITY_OK"))
            throw new IOException("系统未确认镜像密度操作");
    }

    void enablePhoneRemote(int port) throws Exception {
        validatePort(port); checkOpen();
        ScheduledFuture<?> deadline = watchdog.schedule(this::close, 20, TimeUnit.SECONDS);
        AdbConnection active = null;
        try {
            active = new AdbConnection.Builder("127.0.0.1", port).setApi(Build.VERSION.SDK_INT)
                .setPrivateKey(privateKey).setCertificate(certificate).setDeviceName(DEVICE_NAME).build();
            connection = active;
            if (!active.connect(8, TimeUnit.SECONDS, true)) throw new IOException("本机连接未完成");
            String component = new android.content.ComponentName(context, PhoneRemoteAccessibility.class).flattenToString();
            if (!component.matches("[A-Za-z0-9_./]+")) throw new IOException("辅助服务名称无效");
            // Preserve every other enabled service; only add our own component for the foreground user.
            String output = permissionShell(active,
                "u=$(am get-current-user); case $u in ''|*[!0-9]*) exit 1;; esac; "
                + "s=$(settings --user $u get secure enabled_accessibility_services); "
                + "[ \"$s\" = null ] && s=; case :$s: in *:" + component + ":*) ;; "
                + "*) s=${s:+$s:}" + component + ";; esac; "
                + "settings --user $u put secure enabled_accessibility_services \"$s\" && "
                + "settings --user $u put secure accessibility_enabled 1 && echo YUEBAN_ACCESSIBILITY_OK");
            if (!output.contains("YUEBAN_ACCESSIBILITY_OK")) throw new IOException("系统未允许开启辅助服务");
            long until = android.os.SystemClock.elapsedRealtime() + 6000;
            while (PhoneRemoteAccessibility.connected == null && android.os.SystemClock.elapsedRealtime() < until) {
                checkOpen(); Thread.sleep(150);
            }
            if (PhoneRemoteAccessibility.connected == null) throw new IOException("辅助服务尚未连接，请在三星辅助功能中确认开启");
        } finally {
            deadline.cancel(false); connection = null;
            if (active != null) try { active.close(); } catch (IOException ignored) { }
        }
    }

    void restorePhoneHelpers(int port, boolean otherHelpers) throws Exception {
        if (BuildConfig.COEXIST_TEST) throw new IOException("共存测试包不接管系统 HDMI 助手");
        connectLocal(port, false, true, otherHelpers);
    }
    private String connectLocal(int port, boolean startService, boolean restorePhone, boolean otherHelpers) throws Exception {
        validatePort(port);checkOpen();
        ScheduledFuture<?> deadline=watchdog.schedule(this::close,25,TimeUnit.SECONDS);
        AdbConnection active=null;
        try {
            active=new AdbConnection.Builder("127.0.0.1",port).setApi(Build.VERSION.SDK_INT)
                .setPrivateKey(privateKey).setCertificate(certificate).setDeviceName(DEVICE_NAME).build();
            connection=active;checkOpen();
            if(!active.connect(8,TimeUnit.SECONDS,true))throw new IOException("本机连接未完成，请确认无线调试已开启");
            checkOpen();
            String command;
            if (restorePhone) {
                String apk = context.getApplicationInfo().sourceDir;
                if (!apk.matches("/data/app/[A-Za-z0-9_./~+=-]+")) throw new IOException("无法确认悦伴安装路径");
                command = "shell:umask 077; mkdir -p /data/local/tmp/local.yueban.android && cd /data/local/tmp/local.yueban.android || exit 1; "
                    + "umask 077; unzip -p '" + apk + "' assets/phone-hdmi-mirror.sh >mirror-$$.tmp && test -s mirror-$$.tmp || exit 1; "
                    + "if ! cmp -s mirror-$$.tmp yueban-phone-mirror.sh; then "
                    + "pid=$(pgrep -o -f '^sh /data/local/tmp/local.yueban.android/yueban-phone-mirror.sh$'); "
                    + "if [ -n \"$pid\" ]; then kill -TERM $pid || exit 1; "
                    + "for n in 1 2 3 4 5 6; do kill -0 $pid 2>/dev/null || break; sleep 1; done; kill -0 $pid 2>/dev/null && exit 1; fi; "
                    + "mv mirror-$$.tmp yueban-phone-mirror.sh || exit 1; else rm -f mirror-$$.tmp; fi; "
                    + "if ! pgrep -f '^sh /data/local/tmp/local.yueban.android/yueban-phone-mirror.sh$' >/dev/null; then "
                    + "nohup sh /data/local/tmp/local.yueban.android/yueban-phone-mirror.sh </dev/null >/data/local/tmp/local.yueban.android/yueban-phone-mirror.log 2>&1 & fi; ";
                if (otherHelpers) {
                command += "test -r yb-panel.jar && test -r yb-scrcpy.jar || exit 1; "
                    + "for helper in yueban-hdmi-panel yueban-phone-hongguo; do "
                    + "script=/data/local/tmp/local.yueban.android/$helper.sh; test -r $script || exit 1; "
                    + "if ! pgrep -f \"^sh $script$\" >/dev/null; then nohup sh $script </dev/null >>/data/local/tmp/local.yueban.android/$helper.log 2>&1 & fi; done; "
                    + "sleep 1; pgrep -f '^sh /data/local/tmp/local.yueban.android/yueban-hdmi-panel.sh$' >/dev/null && "
                    + "pgrep -f '^sh /data/local/tmp/local.yueban.android/yueban-phone-hongguo.sh$' >/dev/null || exit 1; ";
                }
                command += "sleep 1; pgrep -f '^sh /data/local/tmp/local.yueban.android/yueban-phone-mirror.sh$' >/dev/null && echo YUEBAN_START_EXIT:0";
            } else {
                if (!startService) return "";
        ApplicationInfo info=context.getPackageManager().getApplicationInfo("moe.shizuku.privileged.api",0);
        String path=info.nativeLibraryDir+"/libshizuku.so";
        if(!path.startsWith("/data/app/")||!path.matches("[A-Za-z0-9_./~+=-]+")) throw new IOException("Shizuku 安装路径无法确认");
                command="shell:'"+path+"'; echo YUEBAN_START_EXIT:$?";
            }
            try(AdbStream stream=active.open(command);InputStream input=stream.openInputStream()) {
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[2048];int n;
                while((n=input.read(buffer))!=-1) {checkOpen();if(bytes.size()+n>32768)throw new IOException("启动结果过长");bytes.write(buffer,0,n);if(bytes.toString("UTF-8").contains("YUEBAN_START_EXIT:0\n")||bytes.toString("UTF-8").contains("YUEBAN_START_EXIT:0\r\n"))break;}
                checkOpen();
                if(!bytes.toString("UTF-8").contains("YUEBAN_START_EXIT:0"))throw new IOException("Shizuku 未能启动，请打开它检查状态");
            }
            return "启动指令已完成；正在检查控制连接，首次使用仍需确认系统授权。";
        } finally {deadline.cancel(false);connection=null;if(active!=null)try{active.close();}catch(IOException ignored){}}
    }
    enum PermissionMoveResult { MOVED, NO_WINDOW }
    /** Moves only the official, solitary Shizuku consent task; never grants permission. */
    PermissionMoveResult movePermissionPrompt(int port,int displayId) throws Exception {
        validatePort(port);validatePermissionDisplay(displayId);checkOpen();
        long until=android.os.SystemClock.elapsedRealtime()+14000;
        ScheduledFuture<?> deadline=watchdog.schedule(this::close,15,TimeUnit.SECONDS);
        AdbConnection active=null;
        try {
            active=new AdbConnection.Builder("127.0.0.1",port).setApi(Build.VERSION.SDK_INT)
                .setPrivateKey(privateKey).setCertificate(certificate).setDeviceName(DEVICE_NAME).build();
            connection=active;checkOpen();
            if(!active.connect(5,TimeUnit.SECONDS,true))throw new IOException("本机连接未完成");
            android.util.Log.i("YuebanPermission","local-connected");
            boolean requesterSeen=false;
            while(android.os.SystemClock.elapsedRealtime()<until) {
                checkOpen();validatePermissionDisplay(displayId);
                String initial=permissionShell(active,"am stack list");
                if(PermissionTaskParser.findRoot(initial,displayId)>=0)return PermissionMoveResult.MOVED;
                if(!PermissionTaskParser.requesterVisible(initial,displayId)){if(requesterSeen)return PermissionMoveResult.NO_WINDOW;Thread.sleep(350);continue;}
                if(!requesterSeen)android.util.Log.i("YuebanPermission","requester-visible");requesterSeen=true;
                int root=PermissionTaskParser.findRoot(initial,0);
                if(root>=0) {android.util.Log.i("YuebanPermission","official-prompt-found");
                    // Recheck immediately before the sole mutation; task ids are never accepted from callers.
                    String beforeMove=permissionShell(active,"am stack list");
                    android.util.Log.i("YuebanPermission","pre-move-read");
                    if(!PermissionTaskParser.requesterVisible(beforeMove,displayId))return PermissionMoveResult.NO_WINDOW;
                    if(PermissionTaskParser.findRoot(beforeMove,0)!=root)continue;
                    checkOpen();validatePermissionDisplay(displayId);
                    if(android.os.SystemClock.elapsedRealtime()>=until)return PermissionMoveResult.NO_WINDOW;
                    permissionShell(active,"am display move-stack "+root+" "+displayId);
                    int after=PermissionTaskParser.findRoot(permissionShell(active,"am stack list"),displayId);
                    if(after!=root)throw new IOException("无法确认授权窗口位于副屏");
                    // Samsung can leave the recreated dialog on an invisible animation
                    // surface after transfer from its sleeping main display. Cycle only
                    // the two verified consent tasks, once, without input or power events.
                    Thread.sleep(700);
                    checkOpen();validatePermissionDisplay(displayId);
                    String settled=permissionShell(active,"am stack list");
                    int requester=PermissionTaskParser.requesterRoot(settled,displayId);
                    if(PermissionTaskParser.findRoot(settled,displayId)!=root||requester<0)
                        return PermissionMoveResult.NO_WINDOW;
                    if(until-android.os.SystemClock.elapsedRealtime()<2500)return PermissionMoveResult.NO_WINDOW;
                    // Submit the pair together, with no interruptible wait between them.
                    // Both ids were parsed from exact single-task consent identities above.
                    permissionShell(active,"am task focus "+requester+" && am task focus "+root);
                    String refreshed=permissionShell(active,"am stack list");
                    if(PermissionTaskParser.findRoot(refreshed,displayId)!=root)
                        return PermissionMoveResult.NO_WINDOW;
                    android.util.Log.i("YuebanPermission","prompt-foreground-refreshed");
                    return PermissionMoveResult.MOVED;
                }
                Thread.sleep(350);
            }
            return PermissionMoveResult.NO_WINDOW;
        } finally {deadline.cancel(false);connection=null;if(active!=null)try{active.close();}catch(IOException ignored){}}
    }
    private void validatePermissionDisplay(int displayId) throws IOException {
        if(displayId!=1)throw new IllegalArgumentException("仅支持副屏授权窗口");
        android.hardware.display.DisplayManager manager=context.getSystemService(android.hardware.display.DisplayManager.class);
        android.view.Display display=manager==null?null:manager.getDisplay(displayId);
        if(display==null||!display.isValid()||display.getState()!=android.view.Display.STATE_ON)throw new IOException("副屏未亮起");
    }
    private String permissionShell(AdbConnection active,String command) throws Exception {
        checkOpen();
        try(AdbStream stream=active.open("shell:"+PermissionShellOutput.command(command));InputStream input=stream.openInputStream()) {
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buffer=new byte[2048];int n;
            while((n=input.read(buffer))!=-1){checkOpen();if(bytes.size()+n>65536)throw new IOException("授权窗口检查结果过长");bytes.write(buffer,0,n);String result=PermissionShellOutput.completed(bytes.toString("UTF-8"));if(result!=null){checkOpen();return result;}}
            throw new IOException("授权窗口指令缺少完成确认");
        }
    }
    @Override public void close() {
        synchronized(this){
            if(closed)return;
            closed=true;
        }
        if(controlPort!=0)android.util.Log.i("YuebanControl","wireless connection closed");
        PairingConnectionCtx p=pairing;if(p!=null)p.close();
        AdbConnection c=connection;if(c!=null)try{c.close();}catch(IOException ignored){}
        watchdog.shutdownNow();
    }
}
