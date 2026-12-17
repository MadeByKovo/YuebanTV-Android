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
            while ((line = r.readLine()) != null) text.append(line).append('\n');
        }
        if (process.waitFor() != 0) throw new IOException(command[0] + " failed");
        return text.toString();
    }
    private static String displayBlock(String windows, String id) {
        for (String block : windows.split("(?m)^  Display: mDisplayId="))
            if (block.startsWith(id + " ")) return block;
        return "";
    }

    private static String mirroredOutput(String displays) throws Exception {
        Matcher external = Pattern.compile("(?m)^Display id (\\d+): [^\\n]*state ON,[^\\n]*type EXTERNAL, uniqueId \"local:\\d+\"[^\\n]*connectionToSinkType=[12]\\b").matcher(displays);
        if (!external.find()) return null;
        String id = external.group(1);
        String layers = run("dumpsys","SurfaceFlinger","--list");
        Matcher target = Pattern.compile("(?m)^RequestedLayerState\\{Display "+id+" name=\"[^\"]*\"#(\\d+) layerStack="+id+"\\}").matcher(layers);
        if (!target.find() || !Pattern.compile("(?m)^RequestedLayerState\\{Display 0 name=\"[^\"]*\"#\\d+\\(MirrorRoot\\)#\\d+ parentId="+target.group(1)+"\\}").matcher(layers).find()) return null;
        String windows = run("dumpsys","window","displays");
        if (!displayBlock(windows,id).contains("mDisplayCutout=DisplayCutout{insets=Rect(0, 0 - 0, 0)")) return null;
        return id;
    }
    private static boolean visibleCameraMargin() throws Exception {
        String main = displayBlock(run("dumpsys","window","displays"),"0");
        Matcher edge = Pattern.compile("mDisplayCutout=DisplayCutout\\{insets=Rect\\((\\d+), 0 - (\\d+), 0\\)").matcher(main);
        if (!edge.find() || ("0".equals(edge.group(1)) && "0".equals(edge.group(2)))) return false;
        String activities = run("dumpsys","activity","activities");
        Matcher section = Pattern.compile("(?ms)^Display #0 \\(activities from top to bottom\\):(.*?)(?=^Display #|^  ResumedActivity:|\\z)").matcher(activities);
        if (!section.find()) return false;
        String display = section.group(1);
        Matcher resumed = Pattern.compile("topResumedActivity=(ActivityRecord\\{[^}]+\\})").matcher(display);
        if (!resumed.find()) return false;
        String record = resumed.group(1);
        Matcher history = Pattern.compile("(?ms)^([ ]*)\\* Hist +#\\d+: "+Pattern.quote(record)+"\\s*$(.*?)(?=^\\1\\S|^ *\\* Hist |\\z)").matcher(display);
        return history.find() && Pattern.compile("(?m)^ *letterboxReason=DISPLAY_CUTOUT\\s*$").matcher(history.group(2)).find();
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
        if (mode == 1 && !Files.exists(active)) Files.createFile(active);
        change.invoke(wm,info);
    }
    public static void main(String[] args) throws Exception {
        if (!"samsung".equalsIgnoreCase(run("getprop","ro.product.manufacturer").trim())) return;
        for (;;) {
            try {
                String mirror = mirroredOutput(run("cmd","display","get-displays"));
                if (mirror == null && Files.exists(active)) {
                    applyMode(0);
                    Files.delete(active);
                } else if (mirror != null && visibleCameraMargin()) {
                    applyMode(1);
                }
            } catch (Exception e) { System.err.println(e); }
            Thread.sleep(2000);
        }
    }
}
