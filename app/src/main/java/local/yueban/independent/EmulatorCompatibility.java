package local.yueban.independent;

import android.app.Activity;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Local rules describe capability. Only the compiled contracts can receive user files. */
final class EmulatorCompatibility {
    static final String EDEN = "dev.eden.eden_emulator";
    static final String COMPANION = "local.flipbox.lemuroidcn";
    private static final Set<String> CLASSIC = set("FC", "SFC", "MD");
    private static final String[] LAUNCHER_CATEGORIES = {
            Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER
    };
    private static final String RULES = "emulator-compatibility.json";
    private static final int MAX_RULE_BYTES = 32 * 1024;
    private static final Pattern VERSION = Pattern.compile("^(\\d{1,5})\\.(\\d{1,5})(?:\\.(\\d{1,5}))?(?:$|[ .+_-])");

    enum Result { FILE, LIBRARY, UNAVAILABLE }

    static final class Rule {
        final String packageName, name, launch, directFrom;
        final Set<String> platforms;
        final long minVersionCode, maxVersionCode;
        Rule(JSONObject entry, Set<String> known, boolean bundled) throws JSONException {
            Set<String> fields = bundled ? set("package", "name", "platforms", "launch", "directFrom",
                    "minVersionCode", "maxVersionCode") :
                    set("package", "name", "platforms", "minVersionCode", "maxVersionCode");
            requireFields(entry, fields);
            packageName = entry.getString("package");
            name = entry.getString("name").trim();
            if (!packageName.matches("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*){1,8}")
                    || packageName.length() > 140 || name.isEmpty() || name.length() > 60
                    || name.matches("(?s).*\\p{C}.*")) throw new JSONException("Invalid app identity");
            platforms = strings(entry.getJSONArray("platforms"), known);
            launch = bundled ? entry.getString("launch") : "library";
            if (!set("eden", "ppsspp", "library", "companion").contains(launch))
                throw new JSONException("Invalid launch capability");
            directFrom = entry.optString("directFrom", "");
            minVersionCode = versionCode(entry, "minVersionCode", 0);
            maxVersionCode = versionCode(entry, "maxVersionCode", Long.MAX_VALUE);
            if (minVersionCode > maxVersionCode || !directFrom.isEmpty() && version(directFrom) == null)
                throw new JSONException("Invalid version bounds");
        }
    }

    static final class Installed {
        final Rule rule;
        final String version;
        final long versionCode;
        final Intent library;
        Installed(Rule rule, PackageInfo info, Intent library) {
            this.rule = rule;
            this.version = info.versionName == null ? "" : info.versionName;
            this.versionCode = android.os.Build.VERSION.SDK_INT >= 28
                    ? info.getLongVersionCode() : info.versionCode;
            this.library = library;
        }
        boolean supportsVersion() {
            return versionCode >= rule.minVersionCode && versionCode <= rule.maxVersionCode;
        }
        boolean directVersion() {
            if (rule.directFrom.isEmpty()) return true;
            int[] installed = version(version);
            return installed != null && atLeast(installed, version(rule.directFrom));
        }
    }

    private final Context context;
    private final Map<String, Set<String>> formats = new LinkedHashMap<>();
    private final List<Rule> rules = new ArrayList<>();
    private final Set<String> bundledPackages = new LinkedHashSet<>();

    EmulatorCompatibility(Context context) {
        this.context = context;
        try (InputStream source = context.getAssets().open(RULES)) {
            JSONObject data = json(read(source));
            JSONObject platforms = data.getJSONObject("platforms");
            for (java.util.Iterator<String> keys = platforms.keys(); keys.hasNext();) {
                String platform = keys.next();
                formats.put(platform, strings(platforms.getJSONArray(platform), null));
            }
            rules.addAll(parse(data.getJSONArray("emulators"), true));
            for (Rule rule : rules) bundledPackages.add(rule.packageName);
            String extra = context.getSharedPreferences("emulator_rules", 0).getString("extra", "");
            if (!extra.isEmpty()) rules.addAll(extraRules(extra));
        } catch (IOException | JSONException ignored) {
            // Invalid optional data cannot activate a launch contract.
        }
        rules.sort((left, right) -> Boolean.compare(left.launch.equals("library"), right.launch.equals("library")));
    }

    private List<Rule> parse(JSONArray entries, boolean bundled) throws JSONException {
        if (entries.length() > 32) throw new JSONException("Too many emulator rules");
        List<Rule> result = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        used.addAll(bundledPackages);
        for (int index = 0; index < entries.length(); index++) {
            Rule rule = new Rule(entries.getJSONObject(index), formats.keySet(), bundled);
            if (!used.add(rule.packageName)) throw new JSONException("Duplicate or built-in package");
            result.add(rule);
        }
        return result;
    }

    private List<Rule> extraRules(String data) throws JSONException {
        JSONObject root = json(data);
        requireFields(root, set("schema", "emulators"));
        return parse(root.getJSONArray("emulators"), false);
    }

    void importRules(InputStream source) throws IOException, JSONException {
        String data = read(source);
        extraRules(data);
        if (!context.getSharedPreferences("emulator_rules", 0).edit().putString("extra", data).commit())
            throw new IOException("Unable to store rules");
    }

    private static Set<String> set(String... values) {
        return new LinkedHashSet<>(Arrays.asList(values));
    }

    private static boolean atLeast(int[] installed, int[] minimum) {
        for (int index = 0; index < installed.length; index++) {
            if (installed[index] != minimum[index]) return installed[index] > minimum[index];
        }
        return true;
    }

    private static String read(InputStream source) throws IOException {
        if (source == null) throw new IOException("Missing rules");
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] bytes = new byte[4096];
        for (int count; (count = source.read(bytes)) != -1; ) {
            if (result.size() + count > MAX_RULE_BYTES) throw new IOException("Rules exceed 32 KiB");
            result.write(bytes, 0, count);
        }
        return result.toString(StandardCharsets.UTF_8.name());
    }

    private static JSONObject json(String data) throws JSONException {
        org.json.JSONTokener parser = new org.json.JSONTokener(data);
        Object value = parser.nextValue();
        if (!(value instanceof JSONObject) || parser.nextClean() != 0)
            throw new JSONException("Invalid rule document");
        JSONObject root = (JSONObject) value;
        if (!(root.opt("schema") instanceof Integer) || root.getInt("schema") != 1)
            throw new JSONException("Unsupported schema");
        return root;
    }

    private static long versionCode(JSONObject entry, String key, long fallback) throws JSONException {
        if (!entry.has(key)) return fallback;
        Object value = entry.get(key);
        if (!(value instanceof Integer || value instanceof Long) || ((Number)value).longValue() < 0)
            throw new JSONException("Invalid version code");
        return ((Number)value).longValue();
    }

    private static Set<String> strings(JSONArray entries, Set<String> known) throws JSONException {
        if (entries.length() == 0 || entries.length() > 20) throw new JSONException("Invalid list size");
        Set<String> values = new LinkedHashSet<>();
        for (int index = 0; index < entries.length(); index++) {
            Object value = entries.get(index);
            if (!(value instanceof String) || (known == null ? !((String)value).matches("[a-z0-9]{1,8}")
                    : !known.contains(value)) || !values.add((String)value))
                throw new JSONException("Invalid list value");
        }
        return Collections.unmodifiableSet(values);
    }

    private static void requireFields(JSONObject object, Set<String> fields) throws JSONException {
        for (java.util.Iterator<String> keys = object.keys(); keys.hasNext();)
            if (!fields.contains(keys.next())) throw new JSONException("Unrecognized field");
    }

    private static int[] version(String name) {
        Matcher match = VERSION.matcher(name);
        if (!match.find()) return null;
        return new int[]{Integer.parseInt(match.group(1)), Integer.parseInt(match.group(2)),
                match.group(3) == null ? 0 : Integer.parseInt(match.group(3))};
    }

    List<String> platforms() {
        List<String> result = new ArrayList<>();
        for (String platform : formats.keySet()) if (!CLASSIC.contains(platform)) result.add(platform);
        return result;
    }

    static boolean classic(String platform) { return CLASSIC.contains(platform); }

    String platform(String name, String location) {
        String ext = extension(name);
        List<String> matches = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : formats.entrySet())
            if (entry.getValue().contains(ext)) matches.add(entry.getKey());
        if (matches.size() == 1) {
            if (!"bin".equals(ext) || matches.get(0).equals(hint(location))) return matches.get(0);
        }
        String hint = hint(location);
        if (matches.contains(hint)) return hint;
        return "";
    }

    private static String hint(String path) {
        for (String part : path.toLowerCase(java.util.Locale.ROOT).split("[/:]")) {
            switch (part.trim()) {
                case "psp": case "playstation portable": return "PSP";
                case "ps1": case "psx": case "playstation": return "PS1";
                case "md": case "megadrive": case "mega drive": case "genesis": return "MD";
                default: break;
            }
        }
        return "";
    }

    static String extension(String name) {
        if (name == null || name.startsWith("._")) return "";
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
    }

    boolean accepts(String platform, String name) {
        return formats.getOrDefault(platform, Collections.emptySet()).contains(extension(name));
    }

    List<Installed> installed(String platform) {
        PackageManager pm = context.getPackageManager();
        List<Installed> result = new ArrayList<>();
        for (Rule rule : rules) {
            if (NavigationPreferences.hiddenCompanion(rule.packageName)) continue;
            if (platform != null && !rule.platforms.contains(platform)) continue;
            try {
                PackageInfo info = pm.getPackageInfo(rule.packageName, 0);
                if (info.applicationInfo == null || !info.applicationInfo.enabled) continue;
                result.add(new Installed(rule, info, launcher(pm, rule.packageName)));
            } catch (PackageManager.NameNotFoundException | SecurityException ignored) { }
        }
        return result;
    }

    // Based on the ordinary edition's earlier ExternalEmulatorLauncher.
    static Intent launcher(PackageManager pm, String packageName) {
        for (String category : LAUNCHER_CATEGORIES) {
            Intent main = new Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(packageName);
            for (ResolveInfo resolved : pm.queryIntentActivities(main, 0)) {
                ActivityInfo entry = resolved.activityInfo;
                if (publicEntry(entry, packageName)) {
                    return main.setComponent(new ComponentName(packageName, entry.name))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                }
            }
        }
        return null;
    }

    private static boolean publicEntry(ActivityInfo entry, String packageName) {
        return entry != null && entry.exported && entry.enabled && packageName.equals(entry.packageName)
                && (entry.permission == null || entry.permission.isEmpty());
    }

    static Intent direct(PackageManager pm, Installed emulator, Uri file, String legacyGame) {
        if (!emulator.supportsVersion() || !emulator.directVersion()) return null;
        String pkg = emulator.rule.packageName;
        if (COMPANION.equals(pkg) && "companion".equals(emulator.rule.launch)
                && legacyGame != null && legacyGame.length() <= 400 && !legacyGame.isEmpty()) {
            return publicComponent(pm, new Intent("local.flipbox.PLAY_CLASSIC").putExtra("game", legacyGame),
                    pkg, "local.flipbox.chinesegames.Library");
        }
        if (file == null || !"content".equals(file.getScheme()) || file.getAuthority() == null) return null;
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(file, "application/octet-stream")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        view.setClipData(ClipData.newRawUri("game", file));
        switch (emulator.rule.launch) {
            case "ppsspp":
                if ("org.ppsspp.ppsspp".equals(pkg) || "org.ppsspp.ppssppgold".equals(pkg))
                    return publicComponent(pm, view.addCategory(Intent.CATEGORY_DEFAULT)
                            .putExtra("org.ppsspp.ppsspp.Args", "--pause-menu-exit"),
                            pkg, "org.ppsspp.ppsspp.PpssppActivity");
                break;
            case "eden":
                if (!EDEN.equals(pkg)) break;
                view.setPackage(pkg);
                for (ResolveInfo resolved : pm.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY)) {
                    if (publicEntry(resolved.activityInfo, pkg))
                        return view.setComponent(new ComponentName(pkg, resolved.activityInfo.name));
                }
                view.setAction("android.nfc.action.TECH_DISCOVERED").setData(file);
                for (String entry : new String[]{"org.yuzu.yuzu_emu.activities.EmulationActivity",
                        "io.github.zortos293.lichii.activities.EmulationActivity"}) {
                    Intent intent = publicComponent(pm, view, pkg, entry);
                    if (intent != null) return intent;
                }
                break;
            default: break;
        }
        return null;
    }

    private static Intent publicComponent(PackageManager pm, Intent intent, String pkg, String name) {
        ComponentName component = new ComponentName(pkg, name);
        try {
            return publicEntry(pm.getActivityInfo(component, 0), pkg) ? intent.setComponent(component) : null;
        } catch (PackageManager.NameNotFoundException absent) {
            return null;
        }
    }

    Result launch(Activity host, String platform, Uri file, String legacyGame, Runnable beforeFile,
                  Runnable titleSubmitted) {
        return launch(host,platform,file,legacyGame,beforeFile,titleSubmitted,(state,detail)->{
            if(state==Result.LIBRARY)ToastMessages.show(host,"已打开 " + detail + " 的游戏库，请在模拟器中选择此游戏。");
            if(state==Result.UNAVAILABLE)ToastMessages.show(host,"当前没有可打开此平台的兼容模拟器。");
        });
    }

    Result launch(Activity host,String platform,Uri file,String legacyGame,Runnable beforeFile,
                  Runnable titleSubmitted,java.util.function.BiConsumer<Result,String> feedback){
        List<Installed> candidates=installed(platform);
        DisplayRouter display=new DisplayRouter(host);
        String failure=candidates.isEmpty()?"未找到可用的 "+platform+" 模拟器，请安装或启用后重试"
                :"没有兼容的启动入口，请检查模拟器版本后重试";
        for(Installed emulator:candidates){
            Intent intent=direct(host.getPackageManager(),emulator,file,legacyGame);
            if(intent==null)continue;
            beforeFile.run();
            boolean eden=EDEN.equals(emulator.rule.packageName);
            long request=System.currentTimeMillis();
            if(eden)EdenExit.cancel(host);
            try{
                display.launchPublic(intent,display.current());
            }catch(android.content.ActivityNotFoundException|SecurityException|IllegalStateException|IllegalArgumentException unavailable){
                failure=launchFailure(unavailable);continue;
            }
            if(eden)EdenExit.launched(host,request);
            titleSubmitted.run();
            feedback.accept(Result.FILE,emulator.rule.name);
            return Result.FILE;
        }
        for(Installed emulator:candidates){
            if(!emulator.supportsVersion() || emulator.library==null)continue;
            try{
                display.launchPublic(emulator.library,display.current());
            }catch(android.content.ActivityNotFoundException|SecurityException|IllegalStateException|IllegalArgumentException unavailable){
                failure=launchFailure(unavailable);continue;
            }
            feedback.accept(Result.LIBRARY,emulator.rule.name);
            return Result.LIBRARY;
        }
        feedback.accept(Result.UNAVAILABLE,failure);
        return Result.UNAVAILABLE;
    }
    private static String launchFailure(RuntimeException error){
        if(error instanceof SecurityException)return "启动被系统拒绝，请检查模拟器权限后重试";
        if(error instanceof android.content.ActivityNotFoundException)return "找不到启动入口，请检查模拟器安装后重试";
        return "当前屏幕无法启动模拟器，请检查显示连接后重试";
    }

    private static final class ToastMessages {
        static void show(Activity host, String message) {
            android.widget.Toast.makeText(host, message, android.widget.Toast.LENGTH_LONG).show();
        }
    }
}
