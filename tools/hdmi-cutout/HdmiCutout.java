import java.io.*;
import java.nio.file.*;
import java.util.regex.*;

/** A shell-side monitor for Samsung's temporary whole-display cutout override. */
public final class HdmiCutout {
    private static final Path active = Paths.get("/data/local/tmp/yueban-mirror-cutout-active");
    private static String run(String... command) throws Exception {
        Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
        StringBuilder text = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            // Window and layer dumps include every application. Retain only display metadata.
            boolean windows = "dumpsys".equals(command[0]) && "window".equals(command[1]);
            boolean layers = "dumpsys".equals(command[0]) && "SurfaceFlinger".equals(command[1]);
            while ((line = r.readLine()) != null) {
                if (windows && !line.startsWith("  Display: mDisplayId=") && !line.contains("mDisplayCutout=") && !line.contains("type=navigationBars ")) continue;
                if (layers && !line.startsWith("RequestedLayerState{Display ")) continue;
                text.append(line).append('\n');
            }
        }
        if (process.waitFor() != 0) throw new IOException(command[0] + " failed");
        return text.toString();
    }
    private static String displayBlock(String windows, String id) {
        for (String block : windows.split("(?m)^  Display: mDisplayId="))
            if (block.startsWith(id + " ")) return block;
        return "";
    }

    // Only the physical Samsung mirror of display 0 shares the phone camera inset.
    // A full-window activity can consume that inset without being letterboxed.
    static String wiredDisplay(String displays) {
        if (!Pattern.compile("(?m)^Display id 0: [^\\n]*rotation [13], state ON,[^\\n]*type INTERNAL,").matcher(displays).find()) return null;
        // Samsung can expose a wired monitor without EDID. Verify its local
        // identifier against the physical port record before checking MirrorRoot.
        Matcher external = Pattern.compile("(?m)^Display id (\\d+): [^\\n]*state ON,[^\\n]*type EXTERNAL, uniqueId \"local:(\\d+)\"[^\\n]*"
                + "(?:connectionToSinkType=[12]\\b|address StablePhysical\\{id=\\2, port=\\d+\\}, deviceProductInfo null,)").matcher(displays);
        if (!external.find()) return null;
        String id = external.group(1);
        return external.find() ? null : id;
    }

    static boolean mirrorsMain(String id, String layers, String windows) {
        Matcher target = Pattern.compile("(?m)^RequestedLayerState\\{Display "+id+" name=\"[^\"]*\"#(\\d+) layerStack="+id+"\\}").matcher(layers);
        if (!target.find() || !Pattern.compile("(?m)^RequestedLayerState\\{Display 0 name=\"[^\"]*\"#\\d+\\(MirrorRoot\\)#\\d+ parentId="+target.group(1)+"\\}").matcher(layers).find()) return false;
        return displayBlock(windows,id).contains("mDisplayCutout=DisplayCutout{insets=Rect(0, 0 - 0, 0)");
    }

    // +1 acquire, -1 release our override, 0 leave the display untouched.
    static int decision(boolean owned, String displays, String layers, String windows) {
        String id = wiredDisplay(displays);
        if (id != null && mirrorsMain(id,layers,windows)) {
            String main = displayBlock(windows,"0");
            Matcher edge = Pattern.compile("mDisplayCutout=DisplayCutout\\{insets=Rect\\((\\d+), 0 - (\\d+), 0\\)").matcher(main);
            if (edge.find()) {
                boolean left = !"0".equals(edge.group(1)), right = !"0".equals(edge.group(2));
                if (left != right) {
                    // A hidden navigation source still has a frame and a side.
                    // Wait for immersive mode before acquiring. Once the inset is
                    // gone, transient bars must not reconfigure the whole display.
                    for (String line : main.split("\n")) {
                        if (line.contains("type=navigationBars ")
                                && (line.contains("sideHint=LEFT") || line.contains("sideHint=RIGHT"))
                                && !line.contains(" visible=false ")) return owned ? -1 : 0;
                    }
                    return 1;
                }
                if (!left) return 0;
            }
        }
        return owned ? -1 : 0;
    }

    private static String value(String reply, String name, String format) throws IOException {
        Matcher m = Pattern.compile("(?m)^(?:Physical|Override) "+name+": ("+format+")$").matcher(reply);
        String result = null;
        while (m.find()) result = m.group(1);
        if (result == null) throw new IOException("Unknown "+name);
        return result;
    }

    private static void applyMode(int mode) throws Exception {
        String[] size = value(run("wm","size"), "size", "[0-9]+x[0-9]+").split("x");
        int density = Integer.parseInt(value(run("wm","density"), "density", "[0-9]+"));
        if (density <= 0 || Integer.parseInt(size[0]) <= 0 || Integer.parseInt(size[1]) <= 0)
            throw new IOException("Invalid display metrics");
        Class<?> request = Class.forName("com.samsung.android.view.MultiResolutionChangeRequestInfo");
        Class<?> builder = Class.forName(request.getName() + "$Builder");
        Object settings = builder.getConstructor(int.class).newInstance(0);
        builder.getMethod("setWidth",int.class).invoke(settings,Integer.parseInt(size[0]));
        builder.getMethod("setHeight",int.class).invoke(settings,Integer.parseInt(size[1]));
        builder.getMethod("setDensity",int.class).invoke(settings,density);
        builder.getMethod("setForcedHideCutout",int.class).invoke(settings,mode);
        builder.getMethod("setSaveToSettings",boolean.class).invoke(settings,false);
        Object binder = Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"window");
        Object wm = Class.forName("android.view.IWindowManager$Stub").getMethod("asInterface",Class.forName("android.os.IBinder")).invoke(null,binder);
        java.lang.reflect.Method change = Class.forName("android.view.IWindowManager").getMethod("setForcedDisplaySizeDensityWithInfo",request);
        Object info = builder.getMethod("build").invoke(settings);
        // Do not replay an old HDMI canvas over a concurrent size/DPI restoration.
        if (!value(run("wm","size"), "size", "[0-9]+x[0-9]+").equals(size[0]+"x"+size[1])
                || !value(run("wm","density"), "density", "[0-9]+").equals(String.valueOf(density)))
            throw new IOException("Display metrics changed");
        if (mode == 1 && !Files.exists(active)) Files.createFile(active);
        change.invoke(wm,info);
    }
    private static void release() throws Exception {
        if (!Files.exists(active)) return;
        applyMode(0);
        Files.delete(active);
    }

    public static void main(String[] args) throws Exception {
        if (!"samsung".equalsIgnoreCase(run("getprop","ro.product.manufacturer").trim())) return;
        Path owner = Paths.get(args[0]);
        Path parent = Paths.get("/proc",args[1]);
        try {
            while (Files.exists(owner) && Files.isDirectory(parent)) {
                String displays = run("cmd","display","get-displays");
                if (wiredDisplay(displays) == null) break;
                int action = decision(Files.exists(active), displays,
                        run("dumpsys","SurfaceFlinger","--list"), run("dumpsys","window","displays"));
                if (action < 0) release();
                if (action > 0 && Files.exists(owner) && Files.isDirectory(parent)
                        && wiredDisplay(displays).equals(wiredDisplay(run("cmd","display","get-displays")))) {
                    applyMode(1);
                }
                Thread.sleep(2000);
            }
        } finally {
            // On failure keep the marker. The panel monitor retries even when unplugged.
            release();
        }
    }
}
