package local.yueban.independent;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.content.ComponentName;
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
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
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
    private final AppLaunchGate gate = new AppLaunchGate();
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
               Runnable flip, Runnable close, Runnable restore, IntConsumer media,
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
        LinearLayout display = row(content);
        button(display, "恢复双屏", restore);
        button(display, "翻转副屏", flip);
        group(content, "媒体控制");
        LinearLayout controls = row(content);
        button(controls, "上一条", () -> media.accept(KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        button(controls, "下一条", () -> media.accept(KeyEvent.KEYCODE_MEDIA_NEXT));
        button(controls, "声音输出", () -> {
            if (owner instanceof HomeActivity) ((HomeActivity)owner).coverAudioOutput();
            else status.accept("请在悦伴首页打开声音输出");
        });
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
        if (popup != null) popup.dismiss();
        loader.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    private String connection() {
        Display tv = CoverHost.television(owner);
        if (tv == null) return "未连接显示器";
        if(CoverSession.controls(owner,tv.getDisplayId()))return "正在控制：电视当前应用";
        return PhoneRemoteInput.coverReady(tv.getDisplayId()) ? "正在控制：悦伴首页" : "控制目标尚未确认";
    }

    private void diagnose() {
        String service = PhoneRemoteAccessibility.connected == null ? "未连接" : "已连接";
        String message = connection() + " · 手机遥控辅助服务" + service;
        target.setText(message);
        status.accept(message);
    }

    private void select(int index) {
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

    boolean back() {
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

    private void launch(AppCatalog.Entry entry) {
        if (!active(apps) || !gate.enter(false, SystemClock.elapsedRealtime())) return;
        boolean submitted = false;
        try {
            Display tv = CoverHost.television(owner);
            if(tv==null && owner instanceof CoverRemoteActivity){
                status.accept("电视连接已断开");
                return;
            }
            if (tv == null && CoverExtension.panel(owner)!=null) {
                Intent local=Intent.makeMainActivity(entry.component);
                ActivityManager am=owner.getSystemService(ActivityManager.class);
                if(am==null || !am.isActivityStartAllowedOnDisplay(owner,CoverExtension.COVER,local))
                    throw new SecurityException();
                if(CoverHost.television(owner)!=null)return;
                owner.startActivity(local,ActivityOptions.makeBasic().setLaunchDisplayId(CoverExtension.COVER).toBundle());
                submitted=true;
                store.recordLaunch(entry,catalog.values());
                return;
            }
            if (tv == null || !tv.isValid() || !DeviceCapabilities.wiredMirror(tv) || tv.getDisplayId() <= 1) {
                status.accept("请先连接 HDMI 电视");
                return;
            }
            int id = tv.getDisplayId();
            PackageManager pm = owner.getPackageManager();
            ActivityInfo info = pm.getActivityInfo(entry.component, 0);
            if (!info.enabled || !info.exported || !info.applicationInfo.enabled
                    || (info.applicationInfo.flags & ApplicationInfo.FLAG_SUSPENDED) != 0)
                throw new SecurityException();
            Intent intent = Intent.makeMainActivity(entry.component).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            ActivityManager manager = owner.getSystemService(ActivityManager.class);
            boolean mirror=CoverSession.controls(owner,id);
            int target=mirror?Display.DEFAULT_DISPLAY:id;
            if ((owner instanceof CoverRemoteActivity && !mirror) || CoverHost.tvHome(id) != null || !DeviceCapabilities.isPresentation(tv)
                    || !pm.hasSystemFeature(PackageManager.FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)
                    || manager == null || !manager.isActivityStartAllowedOnDisplay(owner, target, intent)) {
                status.accept("当前 HDMI 只支持显示悦伴，系统不允许在电视上打开其他应用");
                return;
            }
            if (CoverHost.outputId(owner) != id) {
                status.accept("电视连接已变化，请重试");
                return;
            }
            // A generic app launch would target the cover activity's display.
            owner.startActivity(intent, ActivityOptions.makeBasic().setLaunchDisplayId(target).toBundle());
            submitted = true;
            store.recordLaunch(entry,catalog.values());
            toRemote.run();
            status.accept("已请求在电视打开" + entry.title);
        } catch (PackageManager.NameNotFoundException | RuntimeException denied) {
            status.accept("无法在电视上打开该应用，请检查安装状态和显示权限");
        } finally {
            gate.finish(submitted, SystemClock.elapsedRealtime());
        }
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

    private void button(LinearLayout parent, String title, Runnable callback) {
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
        t.setOnClickListener(v -> {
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
