package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Narrow settings commands for an authenticated, temporary phone setup session. */
final class PhoneSetupConfig {
    static class InputError extends Exception {
        InputError(String message) { super(message); }
    }

    static void requireUnlocked(Context app) throws InputError {
        android.app.KeyguardManager lock=app.getSystemService(android.app.KeyguardManager.class);
        if(lock==null || lock.isDeviceLocked())throw new InputError("请先解锁主机");
    }

    // Phone polling must not occupy the wizard's status/authorization worker.
    private static final class WizardMonitor {
        static final BoundedCall INSTANCE = new BoundedCall(Runnable::run, 2500);
    }
    private final Context context;
    private final HomeStore home;
    private final NavigationPreferences navigation;
    private final SharedPreferences info;
    private final WebDavStore dav;
    private final WebDavStore.DirectoryLister directory;
    private PhoneDavDraft draft;
    private JSONObject davResult;
    private boolean draftSessionClosed;


    PhoneSetupConfig(Context context) {
        this(context, new WebDavStore(context), WebDavStore::list);
    }

    PhoneSetupConfig(Context context, WebDavStore store, WebDavStore.DirectoryLister directory) {
        this.context = context.getApplicationContext();
        home = new HomeStore(this.context);
        navigation = new NavigationPreferences(this.context);
        info = this.context.getSharedPreferences("overview_info", Context.MODE_PRIVATE);
        dav = store;
        this.directory = directory;
    }

    JSONObject handle(String action, JSONObject data) throws Exception {
        switch (action) {
            case "state": return state();
            case "progress": return withDraftStatus(new JSONObject().put("message", progress()));
            case "home": saveHome(data); break;
            case "apps": saveApps(data); break;
            case "appIcons": return new PhoneAppOrder(context,home).icons(data);
            case "cities": return cities(data);
            case "weather": saveWeather(data); break;
            case "dav":
                if (!PosterMediaSection.ENABLED) throw new InputError("此版本暂未开放该配置");
                return new JSONObject().put("ok", true).put("pending", true).put("id", proposeDav(data));
            default: throw new InputError("未知的配置项目");
        }
        return new JSONObject().put("ok", true);
    }

    JSONObject remoteState() throws Exception {
        JSONArray pages = new JSONArray();
        NavigationPreferences visible = AppleTvStyle.classic(context) ? NavigationPreferences.material(context) : navigation;
        for (String id : visible.options())
            pages.put(new JSONObject().put("id", id).put("name", visible.displayName(id)));
        return new PhoneAppOrder(context,home).snapshot().put("pageOptions",pages)
            .put("pages",new JSONArray(visible.pages())).put("startup",visible.startup())
            .put("reduceMotion",home.reduceMotion())
            .put("city", info.getString("city", ""));
    }

    private JSONObject state() throws Exception {
        if (!PosterMediaSection.ENABLED) return remoteState().put("sources", new JSONArray()).put("sourcesError", "");
        JSONArray sources = new JSONArray();
        String sourcesError = "";
        try {
            JSONArray stored = dav.sources();
            for (int i = 0; i < stored.length(); i++) {
                JSONObject source = stored.getJSONObject(i);
                sources.put(new JSONObject().put("id", source.getString("id"))
                    .put("name", source.optString("name")).put("url", source.getString("url")));
            }
        } catch (Exception unreadable) {
            sources = new JSONArray();
            sourcesError = "影音来源暂不可读，原有配置已保留。";
        }
        return withDraftStatus(remoteState().put("mediaEnabled", true).put("sources", sources).put("sourcesError", sourcesError));
    }

    private String progress() throws Exception {
        try {
            OfflineComponents.Entry missing = OfflineComponents.next(context);
            if (missing != null && OfflineComponents.userManages(missing.release)) return OfflineComponents.MANAGER_GUIDANCE;
            if (missing != null) return "等待在盒子上安装或更新：" + missing.label;
        } catch (Exception incompatible) {
            return "配套组件尚未通过检查，请在盒子上打开首次设置。";
        }
        CountDownLatch ready = new CountDownLatch(1);
        String[] result = {"正在检查盒子的运行状态，请稍后刷新。"};
        WizardMonitor.INSTANCE.submit(() -> RuntimeStatusClient.readSnapshot(context), (snapshot, error) -> {
            if (snapshot != null) {
                if (!snapshot.reachable) result[0] = "组件已安装，等待本机无线连接。";
                else if (!snapshot.known) result[0] = "组件已安装，正在检查控制授权。";
                else if (!snapshot.authorized) result[0] = "请在盒子上完成控制授权。";
                else if (snapshot.failed) result[0] = "运行环境需要检查，请在盒子上打开首次设置。";
                else if (snapshot.ready && snapshot.automatic && snapshot.bound == SetupWizardActivity.SERVICES.length
                        && snapshot.configured == SetupWizardActivity.SERVICES.length)
                    result[0] = "准备完成，返回、分屏、遥控和开机恢复已就绪。";
                else result[0] = "控制已授权，已配置 " + snapshot.configured + " / 5 项，已连接 "
                        + snapshot.bound + " / 5 项。" + (snapshot.automatic ? "" : "等待开启自动恢复。");
            }
            if (error instanceof SecurityException) result[0] = "控制状态读取受限，请在盒子上检查组件和授权。";
            ready.countDown();
        });
        return ready.await(3, TimeUnit.SECONDS) ? result[0] : "运行状态尚未返回，请稍后刷新。";
    }

    private synchronized void saveHome(JSONObject data) throws Exception {
        Set<String> acceptedPages = new HashSet<>(NavigationPreferences.PAGE_IDS);
        acceptedPages.add(NavigationPreferences.RETIRED_STREAMING);
        List<String> pages = choices(data, "pages", acceptedPages);
        String startup = text(data, "startup", 30);
        String style = text(data, "style", 20);
        if (pages.isEmpty() || !pages.contains(startup)) throw new InputError("请选择至少一个页面，并从中选择启动页");
        int template = AppleTvStyle.parse(style);
        if (template < 0) throw new InputError("请选择有效的首页风格");
        if (!(data.opt("reduceMotion") instanceof Boolean)) throw new InputError("动态效果设置无效");
        if (pages.remove(NavigationPreferences.RETIRED_STREAMING)) {
            if (pages.isEmpty()) pages.add("home");
            startup = NavigationPreferences.resolveStartup(pages, startup);
        }
        // The submitted form may have been opened before the template changed.
        if (!NavigationPreferences.CLASSIC_GAMES_ENABLED ||
                (!NavigationPreferences.MATERIAL_CLASSICS_ENABLED && (AppleTvStyle.classic(context) || template == AppleTvStyle.CLASSIC))) {
            pages.remove("classic");
            if (!pages.isEmpty()) NavigationPreferences.material(context).replace(pages, NavigationPreferences.resolveStartup(pages, startup));
        } else navigation.replace(pages, startup);
        // Saving pages alone must not replace a temporarily hidden desktop preference.
        if(template!=AppleTvStyle.selected(context))AppleTvStyle.choose(context,template);
        home.reduceMotion(data.getBoolean("reduceMotion"));
    }

    JSONObject appStyle(JSONObject input) throws Exception {
        PhoneAppOrder edit=new PhoneAppOrder(context,home);
        JSONObject result;
        synchronized(HomeStore.PIN_LOCK){
            edit.check(input);
            edit.appearance(input);
            result=edit.saved();
        }
        home.changed();
        return result;
    }

    private void saveApps(JSONObject data) throws Exception {
        saveApps(data,false);
    }

    JSONObject saveApps(JSONObject data,boolean paired) throws Exception {
        PhoneAppOrder edit=new PhoneAppOrder(context,home);
        JSONObject result;
        synchronized(HomeStore.PIN_LOCK){
            JSONObject order=edit.check(data);
            Set<String> existing=edit.installed();
            existing.addAll(home.pins());
            List<String> pins=choices(data,"pins",existing);
            List<String> slots=edit.positions(data,order);
            if(data.has("appearance")){
                if(!paired || data.optJSONObject("appearance")==null)throw new InputError("请使用已配对的手机设置外观");
                edit.appearance(data.getJSONObject("appearance"));
            }
            if(!home.writePinsLocked(pins))throw new InputError("常用应用保存失败，请检查主机存储空间并刷新");
            if(slots!=null)new TvDesktop(context).reorder(slots);
            result=edit.saved();
        }
        home.changed();
        return result;
    }

    private List<String> choices(JSONObject data, String key, Set<String> allowed) throws Exception {
        JSONArray values = data.optJSONArray(key);
        if (values == null || values.length() > allowed.size()) throw new InputError("选项已变化，请刷新页面");
        List<String> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < values.length(); i++) {
            Object item = values.opt(i);
            if (!(item instanceof String) || !allowed.contains(item) || !seen.add((String)item))
                throw new InputError("包含重复或不可用的选项，请刷新页面");
            result.add((String)item);
        }
        return result;
    }

    private JSONObject cities(JSONObject data) throws Exception {
        String query = text(data, "query", 120).trim();
        if (query.isEmpty()) throw new InputError("请输入城市名称");
        try {
            JSONArray hits = OverviewWeather.cities(query);
            return new JSONObject().put("cities", hits == null ? new JSONArray() : hits);
        } catch (Exception offline) {
            throw new InputError("盒子搜索城市失败，请检查网络后重试");
        }
    }

    private void saveWeather(JSONObject data) throws Exception {
        String name = text(data, "name", 150).trim();
        double lat = data.optDouble("latitude"), lon = data.optDouble("longitude");
        if (name.isEmpty() || !Double.isFinite(lat) || !Double.isFinite(lon)
                || Math.abs(lat) > 90 || Math.abs(lon) > 180) throw new InputError("请选择有效的天气城市");
        HomeWeatherController.saveCity(info, name, lat, lon, true);
        context.getContentResolver().notifyChange(HomeProvider.ROOT, null);
    }

    private synchronized String proposeDav(JSONObject data) throws Exception {
        if (draftSessionClosed) throw new InputError("扫码会话已结束");
        Set<String> allowed = new HashSet<>(Arrays.asList("id", "createId", "name", "url"));
        for (java.util.Iterator<String> keys = data.keys(); keys.hasNext();)
            if (!allowed.contains(keys.next())) throw new InputError("手机只可提交来源名称和 HTTPS 地址，账号密码请在盒子填写");
        String name = text(data, "name", 200).trim();
        String url = text(data, "url", 2048).trim();
        if (name.isEmpty() || name.matches("(?s).*[\\p{Cc}\\p{Cf}].*"))
            throw new InputError("请输入单行来源名称");
        try { url = WebDavStore.root(url).toASCIIString(); }
        catch (Exception invalid) { throw new InputError("请输入 HTTPS 文件夹地址，账号密码请单独填写"); }

        String id = data.optString("id", "");
        JSONObject config = null;
        boolean editing = !id.isEmpty();
        if (!editing) {
            // A retry of the same new-source form reuses its UUID after a lost HTTP reply.
            id = data.optString("createId", UUID.randomUUID().toString());
            try {
                if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException();
            } catch (IllegalArgumentException invalid) {
                throw new InputError("新增来源标识无效，请刷新页面");
            }
        }
        JSONArray sources = dav.sources();
        for (int i = 0; i < sources.length(); i++) {
            JSONObject source = sources.getJSONObject(i);
            if (id.equals(source.getString("id"))) config = source;
        }
        if (config == null && editing) throw new InputError("该来源已移除，请刷新页面");
        if (config != null && !WebDavStore.root(config.getString("url")).toASCIIString().equals(url))
            throw new InputError("更换服务器地址请添加新来源");
        if (draft != null && draft.id.equals(id) && draft.name.equals(name) && draft.url.equals(url))
            return id;
        davResult = null;
        draft = new PhoneDavDraft(id, name, url);
        return id;
    }

    synchronized PhoneDavDraft pendingDraft() { return draft; }

    private synchronized JSONObject withDraftStatus(JSONObject result) throws Exception {
        return result.put("pendingDav", draft == null ? JSONObject.NULL : draft.metadata())
            .put("davResult", davResult == null ? JSONObject.NULL : davResult);
    }

    synchronized void closeDraft() {
        draftSessionClosed = true;
        draft = null;
        davResult = null;
    }

    private synchronized void verifyDraft(PhoneDavDraft selected) throws InputError {
        if (draftSessionClosed || selected == null || draft != selected)
            throw new InputError("草稿已更换或扫码会话已结束，请重新打开确认页面");
    }

    // Only the native dialog calls this. The phone request handler has no credential command.
    void confirmDav(PhoneDavDraft selected, String user, String password) throws Exception {
        verifyDraft(selected);
        JSONObject config = new JSONObject().put("id", selected.id).put("name", selected.name)
            .put("url", selected.url).put("user", user).put("password", password);
        try { directory.list(config, selected.url); }
        catch (Exception failure) {
            String message = WebDavStore.failure(failure);
            synchronized (this) {
                if (draft == selected) davResult = confirmationResult(selected, "failed", message);
            }
            throw new InputError(message);
        }
        synchronized (this) {
            verifyDraft(selected);
            JSONArray existing = dav.sources();
            for (int i = 0; i < existing.length(); i++) {
                JSONObject source = existing.getJSONObject(i);
                if (selected.id.equals(source.getString("id"))) {
                    if (!selected.url.equals(WebDavStore.root(source.getString("url")).toASCIIString()))
                        throw new InputError("来源地址已变更，请重新选择");
                    if (source.has("enabled")) config.put("enabled", source.getBoolean("enabled"));
                    if (source.has("lastScan")) config.put("lastScan", source.getLong("lastScan"));
                    break;
                }
            }
            try { dav.remember(config, null); }
            catch (Exception failedSave) {
                davResult = confirmationResult(selected, "failed", "盒子未能保存此来源，请在盒子上重试。");
                throw failedSave;
            }
            draft = null;
            davResult = confirmationResult(selected, "saved", "盒子已验证并保存 WebDAV 来源。");
        }
    }

    private static JSONObject confirmationResult(PhoneDavDraft selected, String status, String message) throws Exception {
        return new JSONObject().put("id", selected.id).put("name", selected.name)
            .put("status", status).put("message", message);
    }

    private static String text(JSONObject data, String key, int max) throws InputError {
        Object value = data.opt(key);
        if (!(value instanceof String) || ((String)value).length() > max)
            throw new InputError("填写内容无效或过长，请检查后重试");
        return (String)value;
    }
}
