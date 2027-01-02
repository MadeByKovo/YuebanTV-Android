package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.view.Gravity;
import android.view.Window;
import android.media.MediaRoute2Info;
import android.media.MediaRouter2;
import android.media.RouteDiscoveryPreference;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Collections;
import java.util.List;

@androidx.annotation.RequiresApi(30)
final class PhoneAudioPicker {
    private final Activity activity;
    private final MediaRouter2 router;
    private final Button[] options = new Button[3];
    private TextView status;
    private MediaRoute2Info pending;
    private final Runnable timeout = () -> {
        pending = null;
        refresh();
        status.setText("切换未获系统确认，请检查连接后重试");
    };

    PhoneAudioPicker(Activity activity) {
        this.activity = activity;
        router = MediaRouter2.getInstance(activity);
    }

    private final MediaRouter2.RouteCallback routes = new MediaRouter2.RouteCallback() {
        @Override public void onRoutesAdded(List<MediaRoute2Info> list) { refresh(); }
        @Override public void onRoutesChanged(List<MediaRoute2Info> list) { refresh(); }
        @Override public void onRoutesRemoved(List<MediaRoute2Info> list) { refresh(); }
        @Override public void onRoutesUpdated(List<MediaRoute2Info> list) { refresh(); }
    };
    private final MediaRouter2.ControllerCallback controller = new MediaRouter2.ControllerCallback() {
        @Override public void onControllerUpdated(MediaRouter2.RoutingController updated) { refresh(); }
    };
    private final MediaRouter2.TransferCallback transfers = new MediaRouter2.TransferCallback() {
        @Override public void onTransfer(MediaRouter2.RoutingController old, MediaRouter2.RoutingController next) { refresh(); }
        @Override public void onTransferFailure(MediaRoute2Info route) {
            if (pending != null && pending.getId().equals(route.getId())) {
                status.removeCallbacks(timeout);
                timeout.run();
            }
        }
    };

    void show() {
        AmbientControlGlass.Skin skin = AmbientControlGlass.from(activity);
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle("声音输出");
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int padding = SettingsUi.dp(activity, 12);
        box.setPadding(padding, padding, padding, padding);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(activity);
        title.setText("声音输出");
        title.setTextColor(skin == null ? SettingsUi.TEXT : skin.ink);
        title.setTextSize(18);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button close = new Button(activity);
        close.setText("关闭");
        styleButton(close, skin);
        close.setGravity(Gravity.CENTER);
        close.setOnClickListener(v -> dialog.dismiss());
        header.addView(close);
        box.addView(header);
        for (int i = 0; i < options.length; i++) {
            Button option = new Button(activity);
            final int mode = i + 1;
            styleButton(option, skin);
            option.setOnClickListener(v -> choose(mode));
            options[i] = option;
            LinearLayout.LayoutParams row = new LinearLayout.LayoutParams(-1, -2);
            row.topMargin = SettingsUi.dp(activity, 4);
            box.addView(option, row);
        }
        status = new TextView(activity);
        status.setTextSize(13);
        status.setTextColor(skin == null ? SettingsUi.MUTED : skin.muted);
        status.setPadding(0, SettingsUi.dp(activity, 6), 0, 0);
        box.addView(status);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(box);
        if (skin == null) scroll.setBackground(SettingsUi.surface(activity, SettingsUi.BACKGROUND, 0xFF354154));
        dialog.setContentView(scroll);
        Window window = dialog.getWindow();
        boolean wide=TvSettingsPopup.enabled(activity);
        if(activity instanceof HomeActivity && ((HomeActivity)activity).minimalPanelsActive()){
            wide=false;
            MinimalPanels ui=new MinimalPanels((HomeActivity)activity);
            box.removeView(header);
            box.setPadding(0,0,0,ui.px(6));
            new MinimalSheet(ui,dialog,"声音输出",null).custom(scroll);
        }else if(wide){
            RemoteInput.install(window);
            new TvSettingsPopup(activity,window).routes(scroll,box,title,status,close,options);
        }
        else GlassMenu.centerPicker(activity, window);
        MaterialStyle material=MaterialPopups.current(activity);
        if(material!=null){
            scroll.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            MaterialPopups.window(window,material);
            MaterialPopups.content(scroll,material);
            status.setTextColor(material.secondary);
            if(CoverPanelLayout.owner(activity)!=null){
                new CoverAlert(activity,material).styleBody(scroll);
                CoverPanelLayout.type(activity,title,32);
                CoverPanelLayout.fit(activity,window,false);
            }
        }
        dialog.setOnDismissListener(d -> {
            status.removeCallbacks(timeout);
            router.unregisterRouteCallback(routes);
            router.unregisterControllerCallback(controller);
            router.unregisterTransferCallback(transfers);
        });
        if(wide){
            refresh();
            Button first=close;
            for(Button option:options)if(option.isEnabled()){first=option;break;}
            first.setFocusableInTouchMode(true);
            first.setFocusedByDefault(true);first.requestFocus();
        }
        dialog.show();
        router.registerRouteCallback(activity.getMainExecutor(), routes, new RouteDiscoveryPreference.Builder(
                Collections.singletonList(MediaRoute2Info.FEATURE_LIVE_AUDIO), false).build());
        router.registerControllerCallback(activity.getMainExecutor(), controller);
        router.registerTransferCallback(activity.getMainExecutor(), transfers);
        refresh();
    }

    private void styleButton(Button button, AmbientControlGlass.Skin skin) {
        SettingsUi.button(button);
        if (skin != null) skin.control(button, AmbientControlGlass.buttonRadius(activity));
        int pad = SettingsUi.dp(activity, 10);
        button.setPadding(pad, SettingsUi.dp(activity, 4), pad, SettingsUi.dp(activity, 4));
        button.setTextSize(15);
        int min = SettingsUi.dp(activity, MonitorLayout.enabled(activity) ? 40 : 48);
        button.setMinimumHeight(min);
        button.setMinHeight(min);
    }

    private MediaRoute2Info match(List<MediaRoute2Info> routes, int mode) {
        for (MediaRoute2Info route : routes) {
            if (route.isSystemRoute() && DefaultAudioPolicy.matches(mode, route.getType())) return route;
        }
        return null;
    }

    private void choose(int mode) {
        MediaRoute2Info target = match(router.getSystemController().getTransferableRoutes(), mode);
        if (target == null || pending != null) { refresh(); return; }
        pending = target;
        refresh();
        status.postDelayed(timeout, 7000);
        try { router.transferTo(target); }
        catch (SecurityException | IllegalArgumentException failure) {
            status.removeCallbacks(timeout);
            timeout.run();
        }
    }

    private void refresh() {
        MediaRouter2.RoutingController system = router.getSystemController();
        List<MediaRoute2Info> selected = system.getSelectedRoutes();
        List<MediaRoute2Info> available = system.getTransferableRoutes();
        for (MediaRoute2Info route : selected) {
            if (pending != null && route.getId().equals(pending.getId())) {
                pending = null;
                status.removeCallbacks(timeout);
            }
        }
        for (int i = 0; i < options.length; i++) {
            int mode = i + 1;
            boolean current = match(selected, mode) != null;
            boolean canSwitch = match(available, mode) != null;
            options[i].setText(DefaultAudioPolicy.LABELS[mode] + (current ? "　使用中" : canSwitch ? "" : "　不可用"));
            options[i].setEnabled(!current && canSwitch && pending == null);
        }
        status.setText(pending != null ? "正在切换到 " + pending.getName() :
                selected.isEmpty() ? "等待系统报告当前输出" : "当前输出：" + selected.get(0).getName());
    }
}
