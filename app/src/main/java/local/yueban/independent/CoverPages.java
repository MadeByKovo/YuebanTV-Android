package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** The V2 launcher and settings pages share the host's header and bottom tabs. */
final class CoverPages {
    private static final int COMMON = 0, RECENT = 1, ALL = 2;
    private static final int INK = 0xffecf3ff, MUTED = 0xffafc0d5, PANEL = 0xff24354b;
    private final Activity owner;
    private final FrameLayout apps, more;
    private final Runnable toRemote;
    private final Consumer<String> status;
    private final HomeStore store;
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CoverLaunch launches = new CoverLaunch(main);
    private final TextView[] tabs = new TextView[3];
    private final List<AppCatalog.Entry> visible = new ArrayList<>();
    private final Map<String,AppCatalog.Entry> catalog = new LinkedHashMap<>();
    private final Rows rows = new Rows();
    private final ListView list;
    private final TextView empty, target;
    private PopupMenu popup;
    private int section;
    private boolean loaded, loading, released;

    CoverPages(Activity owner, FrameLayout apps, FrameLayout more, Runnable toRemote,
               Runnable flip, Runnable close, Runnable restore, Consumer<String> setup,
               Consumer<String> status, IntConsumer orientation) {
        this.owner = owner;
        this.apps = apps;
        this.more = more;
        this.toRemote = toRemote;
        this.status = status;
        store = new HomeStore(owner);
        Context c = apps.getContext();
        LinearLayout page = column(c);
        apps.addView(page);
        LinearLayout bar = new LinearLayout(c);
        page.addView(bar, -1, -2);
        String[] names = {"常用", "最近使用", "全部应用"};
        for (int i = 0; i < tabs.length; i++) {
            int index = i;
            TextView tab = label(c, names[i], 14);
            tab.setMinHeight(dp(c, 48));
            tab.setFocusable(true);
            tab.setOnClickListener(v -> select(index));
            bar.addView(tab, new LinearLayout.LayoutParams(0, -2, 1));
            tabs[i] = tab;
        }
        FrameLayout body = new FrameLayout(c);
        page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        list = new ListView(c);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        list.setAdapter(rows);
        body.addView(list);
        empty = label(c, "正在读取应用…", 14);
        empty.setTextColor(MUTED);
        empty.setPadding(dp(c, 12), 0, dp(c, 12), 0);
        body.addView(empty);
        list.setEmptyView(empty);
        select(COMMON);

        Context settings = more.getContext();
        ScrollView scroll = new ScrollView(settings);
        scroll.setFillViewport(true);
        more.addView(scroll);
        LinearLayout content = column(settings);
        scroll.addView(content);
        group(content, "显示控制");
        LinearLayout rotation = row(content);
        button(rotation, "横屏", () -> orientation.accept(0));
        button(rotation, "竖屏向左", () -> orientation.accept(1));
        button(rotation, "竖屏向右", () -> orientation.accept(3));
        LinearLayout controls = column(settings);
        content.addView(controls, -1, -2);
        LinearLayout display = row(controls);
        button(display, "恢复双屏", restore);
        button(display, "翻转副屏", flip);
        TextView steps = label(settings, MirrorHelp.STEPS, 14);
        steps.setVisibility(View.GONE);
        // Text only. Do not go through the device-action guard (lock/extension reads).
        buttonView(row(controls), MirrorHelp.TITLE).setOnClickListener(v -> {
            if (!released && more.isShown()) MirrorHelp.toggle(steps);
        });
        controls.addView(steps, -1, -2);
        group(content, "悦伴设置");
        LinearLayout settingsRow = row(content);
        button(settingsRow, "设置向导", () -> setup.accept("setup-wizard"));
        button(settingsRow, "故障排查", () -> setup.accept("system-check"));
        group(content, "运行管理");
        button(row(content), "后台运行与恢复", () ->
                status.accept("副屏随悦伴运行。电视断开时，请接好 HDMI 后点「恢复双屏」"));
        group(content, "高级诊断");
        target = label(settings, "", 13);
        content.addView(target, -1, -2);
        button(row(content), "检查权限与控制服务", this::diagnose);
        button(row(content), "退出控制", close);
    }

    void show(int tab) {
        if (released) return;
        if (tab != 0 || launches.busy()) launches.cancel();
        if (popup != null) popup.dismiss();
        if (tab == 1) {
            refresh();
            if (loading) return;
            loading = true;
            Context context = owner.getApplicationContext();
            loader.execute(() -> {
                try {
                    List<AppCatalog.Entry> entries = AppCatalog.labels(context);
                    main.post(() -> {
                        if (released) return;
                        catalog.clear();
                        for (AppCatalog.Entry entry : entries) {
                            if (!CoverExtension.PKG.equals(entry.component.getPackageName()))
                                catalog.put(entry.id(), entry);
                        }
                        loading = false;
                        loaded = true;
                        refresh();
                    });
                } catch (RuntimeException error) {
                    main.post(() -> {
                        if (released) return;
                        loading = false;
                        if (!loaded) empty.setText("暂时无法读取应用，请稍后重试");
                    });
                }
            });
        } else if (tab == 2) target.setText(connection());
    }

    void release() {
        released = true;
        launches.cancel();
        if (popup != null) popup.dismiss();
        loader.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    private String connection() {
        Display tv = CoverHost.television(owner);
        if (tv == null) return "未连接显示器";
        if (!CoverHost.ready(owner, tv.getDisplayId())) return "控制目标尚未确认";
        return PhoneRemoteInput.coverReady(tv.getDisplayId()) ? "正在控制：悦伴首页" : "正在控制：电视当前应用";
    }

    private void diagnose() {
        String service = PhoneRemoteAccessibility.connected == null ? "未连接" : "已连接";
        String message = connection() + " · 手机遥控辅助服务" + service;
        target.setText(message);
        status.accept(message);
    }

    private void select(int index) {
        if (section != index) {
            launches.cancel();
            CoverHost.discardSelection(owner);
        }
        section = index;
        for (int i = 0; i < tabs.length; i++) {
            boolean active = i == index;
            tabs[i].setSelected(active);
            tabs[i].setTextColor(active ? INK : MUTED);
            tabs[i].setBackground(background(tabs[i].getContext(), active ? PANEL : 0));
        }
        refresh();
        list.setSelection(0);
    }

    void disconnected() { launches.cancel(); }
    Object pendingLaunch() { return launches.pendingLaunch(); }
    Object confirmedLaunch() { return launches.confirmedLaunch(); }

    boolean back(Runnable pendingReturn) {
        if (active(apps) && launches.queueBack(pendingReturn)) return true;
        if (section == COMMON || !apps.isShown()) return false;
        select(COMMON);
        return true;
    }

    private void refresh() {
        if (!loaded) return;
        visible.clear();
        if (section == ALL) visible.addAll(catalog.values());
        else {
            for (String id : section == COMMON ? store.pins() : store.recent()) {
                AppCatalog.Entry entry = catalog.get(id);
                if (entry != null) visible.add(entry);
            }
        }
        empty.setText(section == COMMON ? "到「全部应用」点应用旁的 ⋯，即可固定常用应用"
                : section == RECENT ? "在悦伴上使用的应用会出现在这里" : "暂无可启动的应用");
        rows.notifyDataSetChanged();
    }

    private boolean active(View page) {
        return !released && page.isShown() && !owner.isFinishing() && !owner.isDestroyed()
                && CoverExtension.enabled(owner) && !CoverExtension.locked(owner);
    }

    private void options(View anchor, AppCatalog.Entry entry) {
        if (!active(apps)) return;
        launches.cancel();
        CoverHost.discardSelection(owner);
        String id = entry.id();
        boolean pinned = store.pins().contains(id);
        int index = visible.indexOf(entry);
        PopupMenu menu = new PopupMenu(anchor.getContext(), anchor);
        popup = menu;
        menu.getMenu().add(0, 1, 0, pinned ? "取消固定" : "固定到常用");
        if (section == COMMON && index >= 0) {
            if (index > 0) menu.getMenu().add(0, 2, 1, "向前移");
            if (index + 1 < visible.size()) menu.getMenu().add(0, 3, 2, "向后移");
        }
        menu.setOnDismissListener(m -> { if (popup == m) popup = null; });
        menu.setOnMenuItemClickListener(item -> {
            if (!active(apps)) return false;
            List<String> pins = store.pins();
            if (pins.contains(id) != pinned) {
                status.accept("常用应用已更改，请重新选择");
            } else if (item.getItemId() == 1) {
                store.toggle(id);
                status.accept(pinned ? "已取消固定" : "已固定到常用");
            } else {
                int step = item.getItemId() == 2 ? -1 : 1;
                int from = pins.indexOf(id), to = from + step;
                // Skip unavailable entries without removing them from the saved order.
                while (to >= 0 && to < pins.size() && !catalog.containsKey(pins.get(to))) to += step;
                if (from < 0 || !store.move(id, to - from)) status.accept("无法调整位置，请重新选择");
            }
            refresh();
            return true;
        });
        try { menu.show(); }
        catch (RuntimeException unavailable) { popup=null;status.accept("请重新打开应用列表"); }
    }

    private int launchDisplay(int attached) {
        DisplayManager manager = owner.getSystemService(DisplayManager.class);
        if (manager == null) return Display.INVALID_DISPLAY;
        DisplayRoute route=DisplayRoute.read(owner);
        Display tv=route.mirror();
        int panel=CoverHost.attachedPanel(owner);
        if(panel<0 || !route.local(panel) || route.ambiguous()
                || (tv==null && !route.noOtherOutput(panel)))return Display.INVALID_DISPLAY;
        int connected=tv==null ? Display.INVALID_DISPLAY : tv.getDisplayId();
        if (tv != null && CoverHost.tvHome(connected) != null) return Display.INVALID_DISPLAY;
        CoverLaunch.Source source;
        if (SamsungCoverInput.controller(owner)) {
            source = SamsungCoverInput.controls(owner, connected)
                    ? CoverLaunch.Source.MIRROR : CoverLaunch.Source.UNAVAILABLE;
        } else {
            source = !(owner instanceof HomeActivity) || CoverSession.mirroring()
                    ? CoverLaunch.Source.UNAVAILABLE : CoverLaunch.Source.HOME;
        }
        boolean independent = source == CoverLaunch.Source.HOME && tv != null
                && ScreenRoute.target(owner) == panel && route.confirmed() && route.television() != null
                && DeviceCapabilities.isPresentation(tv) && owner.getPackageManager()
                .hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS);
        return CoverLaunch.target(panel, attached, connected, source, independent);
    }

    private boolean wirelessControl() {
        return SharedHdmiPairing.wirelessEnabled(owner) && WirelessAdbClient.hasSavedIdentity(owner);
    }

    private boolean currentDisplay(int output, int display, long connection, long lease) {
        try {
            return active(apps) && CoverHost.attachedOutput(owner) == output
                    && launchDisplay(output) == display
                    && (output < 0 || DisplaySession.connection(owner) == connection)
                    && (SamsungCoverInput.controller(owner) ? lease >= 0 && lease == SamsungCoverInput.lease(owner, output)
                    : output < 0 || wirelessControl());
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private void launch(AppCatalog.Entry entry) {
        if (!active(apps) || launches.busy() || popup != null) return;
        CoverHost.discardSelection(owner);
        try {
            int output = CoverHost.attachedOutput(owner);
            int display = launchDisplay(output);
            if (display == Display.INVALID_DISPLAY) {
                launches.blocked(CoverLaunch.Blocked.TARGET);
                status.accept("当前无法在目标屏幕打开应用，请检查连接或恢复双屏");
                return;
            }
            boolean local = output == Display.INVALID_DISPLAY;
            if (!local && !SamsungCoverInput.controller(owner) && !wirelessControl()) {
                launches.blocked(CoverLaunch.Blocked.CONTROL);
                status.accept("请先完成配对并开启无线调试，以便遥控电视应用");
                return;
            }
            PackageManager pm = owner.getPackageManager();
            ActivityInfo info = pm.getActivityInfo(entry.component, 0);
            if (!info.enabled || !info.exported || !info.applicationInfo.enabled
                    || (info.applicationInfo.flags & ApplicationInfo.FLAG_SUSPENDED) != 0)
                throw new SecurityException();
            long connection = local ? -1 : DisplaySession.connection(owner);
            long lease = SamsungCoverInput.lease(owner, output);
            String pkg = entry.component.getPackageName();
            if (!local && !CoverTarget.application(pkg)) {
                launches.blocked(CoverLaunch.Blocked.UNSUPPORTED);
                status.accept("当前应用不支持电视遥控，请在手机上打开");
                return;
            }
            launches.start(display, local, pkg,
                    () -> currentDisplay(output, display, connection, lease),
                    () -> local ? launchLocal(entry, display) : CoverHost.launchOnTv(owner, display, entry),
                    (id, name, result) -> CoverHost.foreground(owner, id, name, result),
                    () -> {
                        if (!local) {
                            CoverHost.launched(owner, display, pkg);
                            toRemote.run();
                            status.accept("电视已打开" + entry.title);
                        }
                        try { store.recordLaunch(entry, catalog.values()); }
                        catch (RuntimeException unavailable) {
                            android.util.Log.w("YuebanCover", "Cannot update launch history", unavailable);
                        }
                    },
                    () -> {
                        if (!local && !currentDisplay(output, display, connection, lease))
                            CoverHost.discardSelection(owner);
                        if (active(apps)) status.accept(local ? "副屏连接已变化，请重新选择"
                                : "未能确认应用已在电视打开，请检查电视画面");
                    },
                    () -> {
                        if (active(apps)) status.accept("未能启动，请稍后重试或先回到悦伴桌面");
                    });
        } catch (PackageManager.NameNotFoundException | RuntimeException denied) {
            launches.blocked(CoverLaunch.Blocked.DENIED);
            status.accept("无法打开该应用，请检查安装状态和显示权限");
        }
    }

    // Without HDMI the app must stay in the cover task, not create a TV task.
    private boolean launchLocal(AppCatalog.Entry entry, int display) {
        Intent intent = Intent.makeMainActivity(entry.component);
        ActivityManager manager = owner.getSystemService(ActivityManager.class);
        if (manager == null || !manager.isActivityStartAllowedOnDisplay(owner, display, intent))
            throw new SecurityException();
        owner.startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(display).toBundle());
        return true;
    }

    private static int dp(Context c, int n) {
        return Math.round(n * c.getResources().getDisplayMetrics().density);
    }

    private static TextView label(Context c, String text, int size) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(size);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(INK);
        return t;
    }

    private static GradientDrawable shape(Context c, int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(c, 12));
        return bg;
    }

    private static RippleDrawable background(Context c, int color) {
        return new RippleDrawable(ColorStateList.valueOf(0x557da8db), shape(c, color), null);
    }

    private static LinearLayout column(Context c) {
        LinearLayout layout = new LinearLayout(c);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private static LinearLayout row(LinearLayout parent) {
        LinearLayout line = new LinearLayout(parent.getContext());
        parent.addView(line, -1, dp(parent.getContext(), 48));
        return line;
    }

    private static void group(LinearLayout parent, String title) {
        Context c = parent.getContext();
        TextView t = label(c, title, 13);
        t.setTextColor(0xffadc0d4);
        t.setGravity(Gravity.START);
        t.setPadding(dp(c, 6), dp(c, 10), 0, dp(c, 2));
        parent.addView(t);
    }

    private TextView buttonView(LinearLayout parent, String title) {
        Context c = parent.getContext();
        TextView t = label(c, title, 14);
        t.setTextColor(0xffe9f1fa);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.setMargins(dp(c, 2), 0, dp(c, 2), 0);
        parent.addView(t, params);
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, shape(c, 0xff2e465e));
        states.addState(new int[]{}, shape(c, 0xff203248));
        RippleDrawable ripple = new RippleDrawable(ColorStateList.valueOf(0x66d6efff), states, shape(c, 0xffffffff));
        t.setDefaultFocusHighlightEnabled(false);
        t.setBackground(new InsetDrawable(ripple, 0, dp(c, 1), 0, dp(c, 1)));
        t.setFocusable(true);
        return t;
    }

    private void button(LinearLayout parent, String title, Runnable callback) {
        buttonView(parent, title).setOnClickListener(v -> {
            if (!active(more)) return;
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            callback.run();
        });
    }

    private final class Rows extends BaseAdapter {
        public int getCount() { return visible.size(); }
        public AppCatalog.Entry getItem(int i) { return visible.get(i); }
        public long getItemId(int i) { return i; }
        public View getView(int i, View recycled, ViewGroup parent) {
            AppRow row = recycled instanceof AppRow ? (AppRow)recycled : new AppRow();
            row.bind(getItem(i));
            return row;
        }
    }

    private final class AppRow extends LinearLayout {
        private final ImageView icon;
        private final TextView title, menu;
        private AppCatalog.Entry entry;

        AppRow() {
            super(apps.getContext());
            Context c = getContext();
            setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout open = new LinearLayout(c);
            open.setGravity(Gravity.CENTER_VERTICAL);
            open.setFocusable(true);
            open.setBackground(background(c, 0));
            open.setMinimumHeight(dp(c, 56));
            open.setPadding(dp(c, 8), 0, dp(c, 4), 0);
            addView(open, new LayoutParams(0, -2, 1));
            icon = new ImageView(c);
            open.addView(icon, new LayoutParams(dp(c, 34), dp(c, 34)));
            title = label(c, "", 15);
            title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            title.setPadding(dp(c, 10), 0, 0, 0);
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            open.addView(title, new LayoutParams(0, -2, 1));
            open.setOnClickListener(v -> launch(entry));
            menu = label(c, "⋯", 22);
            menu.setFocusable(true);
            menu.setBackground(background(c, 0));
            addView(menu, new LayoutParams(dp(c, 48), dp(c, 48)));
            menu.setOnClickListener(v -> options(v, entry));
        }

        void bind(AppCatalog.Entry value) {
            entry = value;
            PackageManager pm = owner.getPackageManager();
            try { icon.setImageDrawable(pm.getActivityIcon(value.component)); }
            catch (PackageManager.NameNotFoundException | RuntimeException removed) {
                icon.setImageDrawable(pm.getDefaultActivityIcon());
            }
            title.setText(value.title);
            menu.setContentDescription("管理" + value.title);
        }
    }
}
