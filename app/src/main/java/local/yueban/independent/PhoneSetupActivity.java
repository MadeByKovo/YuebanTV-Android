package local.yueban.independent;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.*;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.net.Inet4Address;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PhoneSetupActivity extends PosterSettingsActivity {
    private static PhoneSetupServer current;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private LinearLayout body;
    private Button confirmDav;
    private CoverChildPanel coverUpload;
    private ImageView coverCode;
    private Bitmap wallpaperQr;
    private String wallpaperError;
    private boolean visible;
    private final Runnable refreshDraft = new Runnable() {
        @Override public void run() {
            if (!visible || confirmDav == null || server == null || !server.active()) return;
            PhoneDavDraft draft = server.config.pendingDraft();
            confirmDav.setVisibility(draft == null ? android.view.View.GONE : android.view.View.VISIBLE);
            if (draft != null) confirmDav.setText("确认 WebDAV · " + draft.name);
            main.postDelayed(this, 750);
        }
    };
    private PhoneSetupServer server;
    private int generation;
    private boolean destroyed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        renderLayout();
        open();
    }

    private void renderLayout() {
        ScrollView scroll = new ScrollView(this);
        if (wallpaper()) {
            android.view.Window window = getWindow();
            WindowManager.LayoutParams params = window.getAttributes();
            if (android.os.Build.VERSION.SDK_INT >= 30)
                params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            window.setAttributes(params);
            window.getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            scroll.setDefaultFocusHighlightEnabled(false);
            scroll.setForeground(null);
            scroll.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
            window.setBackgroundDrawable(skin == null
                    ? new android.graphics.drawable.ColorDrawable(SettingsUi.BACKGROUND)
                    : skin.panel(0, AmbientControlGlass.Layer.BACKDROP));
        }
        SettingsUi.background(scroll,0,AmbientControlGlass.Layer.SETTINGS);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        coverUpload = null;
        coverCode = null;
        if (wallpaper() && CoverChildPanel.eligible(this)) {
            coverUpload = new CoverChildPanel(this, false);
            coverUpload.setTag("cover:wallpaper-upload");
            TextView title = new TextView(this);
            title.setText("扫码上传壁纸");
            Button back = new Button(this);
            back.setText("返回");
            back.setTag("cover:wallpaper-back");
            back.setOnClickListener(v -> finish());
            LinearLayout scan = new LinearLayout(this);
            scan.setOrientation(LinearLayout.VERTICAL);
            scan.setGravity(Gravity.CENTER);
            coverCode = new ImageView(this);
            coverCode.setContentDescription("壁纸上传二维码");
            scan.addView(coverCode, new LinearLayout.LayoutParams(-2, -2));
            int gap = coverUpload.px(Flip5Cards.GAP);
            body.setPadding(gap, gap, gap, gap);
            scroll.setBackgroundColor(skin.desktop.page);
            scroll.addView(coverUpload.scanBody(coverCode, scan, body));
            coverUpload.mount(title, back, scroll);
            setContentView(coverUpload);
            return;
        }
        int pad = SettingsUi.dp(this, 12);
        body.setPadding(pad, pad, pad, pad);
        if (wallpaper()) scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Rect safe = ResponsiveLayout.obscuredEdges(this,insets);
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        scroll.addView(body);
        setContentView(scroll);
    }

    // The upload activity handles configuration changes itself. Preserve the live session.
    private void syncUploadLayout() {
        if (!wallpaper() || (coverUpload != null) == CoverChildPanel.eligible(this)) return;
        renderLayout();
        if (wallpaperQr != null) showWallpaperCode(wallpaperQr);
        else if (wallpaperError != null) failed(generation, wallpaperError);
        else label("正在准备手机扫码配置…", 18);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config) {
        super.onConfigurationChanged(config);
        syncUploadLayout();
    }

    private void open() {
        int attempt = ++generation;
        wallpaperQr = null;
        wallpaperError = null;
        if (coverCode != null) coverCode.setImageDrawable(null);
        body.removeAllViews();
        label("正在准备手机扫码配置…", 18);
        worker.execute(() -> {
            PhoneSetupServer pending = null;
            try {
                Inet4Address address = PhoneSetupServer.lan(this);
                if (address == null) {
                    main.post(() -> failed(attempt, "请先让盒子连上 Wi-Fi 或有线网络，再打开扫码配置。"));
                    return;
                }
                pending = new PhoneSetupServer(this, address, wallpaper());
                PhoneSetupServer ready = pending;
                Bitmap qr = qr(ready.link);
                main.post(() -> {
                    if (destroyed || attempt != generation) { ready.close(); return; }
                    if (current != null) current.close();
                    current = ready;
                    server = ready;
                    if (!wallpaper()) ready.wizard.activate();
                    ready.start();
                    showCode(qr);
                    main.postDelayed(this::checkSession, Math.max(1, ready.deadline - SystemClock.elapsedRealtime()));
                });
            } catch (Exception unavailable) {
                if (pending != null) pending.close();
                main.post(() -> failed(attempt, "扫码配置暂时无法启动，请检查网络后重试。"));
            }
        });
    }

    static Bitmap qr(String url) throws Exception {
        int size = 444;
        BitMatrix matrix = new QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size,
                Collections.singletonMap(EncodeHintType.MARGIN, 4));
        int[] pixels = new int[size * size];
        for (int y = 0; y < size; y++) for (int x = 0; x < size; x++)
            pixels[y * size + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888);
    }

    private void label(String value, int size) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextColor(SettingsUi.ink(this));
        text.setGravity(Gravity.CENTER);
        text.setTextSize(size);
        text.setPadding(0, SettingsUi.dp(this, 3), 0, SettingsUi.dp(this, 5));
        if (coverUpload != null) {
            coverUpload.type(text, 28);
            text.setTextColor(skin.desktop.text);
            text.setPadding(0, 0, 0, coverUpload.px(Flip5Cards.GAP));
        }
        body.addView(text);
    }

    private Button button(String title, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        SettingsUi.button(button);
        button.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams layout = new LinearLayout.LayoutParams(-1, -2);
        layout.topMargin = SettingsUi.dp(this, 5);
        if (coverUpload != null) {
            coverUpload.action(button);
            layout.topMargin = coverUpload.px(Flip5Cards.GAP);
        }
        body.addView(button, layout);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    protected boolean wallpaper() { return false; }

    private void showCode(Bitmap qr) {
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        body.removeAllViews();
        if (wallpaper()) {
            showWallpaperCode(qr);
            return;
        }
        label("手机扫码配置", 22);
        if (PosterMediaSection.ENABLED) {
        confirmDav = button("确认 WebDAV", () -> {
            if (server != null && server.active()) PhoneDavConfirm.show(this, server.config);
        });
        confirmDav.setVisibility(android.view.View.GONE);
        main.removeCallbacks(refreshDraft);
        refreshDraft.run();
        }
        ImageView image = new ImageView(this);
        image.setImageBitmap(qr);
        image.setContentDescription("手机配置二维码");
        int available = getResources().getDisplayMetrics().widthPixels - SettingsUi.dp(this, 24);
        int side = Math.min(available, SettingsUi.dp(this, ScreenRoute.cover(this) ? 170 : 235));
        body.addView(image, side, side);
        label("手机连接同一局域网，用系统浏览器打开。二维码 15 分钟内有效。", 15);
        label(server.origin, 15);
        if (!wallpaper()) button("在盒子上继续首次设置", this::openWizard);
        if (visible && !wallpaper()) server.wizard.scanner(this, this::openWizard);
        button(wallpaper() ? "完成并返回" : "结束扫码配置", this::finish);
    }

    private void showWallpaperCode(Bitmap qr) {
        wallpaperQr = qr;
        wallpaperError = null;
        String instructions = "手机连接同一 Wi-Fi 后扫码上传图片或 4K 视频\n二维码 15 分钟内有效";
        if (coverUpload != null) {
            coverCode.setImageBitmap(qr);
            label(instructions, 14);
            button("完成并返回", this::finish);
            return;
        }
        ScrollView scroll = (ScrollView) body.getParent();
        scroll.setFillViewport(true);
        body.setGravity(Gravity.CENTER);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        int pad = SettingsUi.dp(this, 18);
        card.setPadding(pad, pad, pad, pad);
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(0xFF213246);
        surface.setCornerRadius(pad);
        card.setBackground(skin == null ? surface : skin.panel(pad, AmbientControlGlass.Layer.CONTROL));
        body.addView(card, -2, -2);

        ImageView image = new ImageView(this);
        image.setImageBitmap(qr);
        image.setContentDescription("壁纸上传二维码");
        int side = SettingsUi.dp(this, 150);
        card.addView(image, side, side);

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);

        card.addView(info, -2, -2);
        TextView title = new TextView(this);
        title.setText("扫码上传壁纸");
        title.setTextSize(18);
        title.setTextColor(SettingsUi.ink(this));
        info.addView(title);
        TextView hint = new TextView(this);
        hint.setText(instructions);
        hint.setTextSize(14);
        hint.setTextColor(skin == null ? 0xFFCAD6E4 : skin.muted);
        hint.setPadding(0, SettingsUi.dp(this, 6), 0, SettingsUi.dp(this, 8));
        info.addView(hint);
        Button done = new Button(this);
        done.setText("完成并返回");
        SettingsUi.button(done);
        info.addView(done, -2, -2);
        done.setOnClickListener(v -> finish());
        focusWallpaperAction(done);
        Runnable fit = () -> {
            int available = body.getWidth() - body.getPaddingLeft() - body.getPaddingRight();
            if (available <= 0) return;
            boolean wide = available >= SettingsUi.dp(this, 460) * Math.max(1f, getResources().getConfiguration().fontScale);
            card.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            info.setGravity(wide ? Gravity.START : Gravity.CENTER);
            info.setPadding(wide ? pad : 0, wide ? 0 : pad, 0, 0);
            int size = Math.max(1, Math.min(side, available - 2 * pad));
            android.view.ViewGroup.LayoutParams params = image.getLayoutParams();
            if (params.width != size) {
                params.width = params.height = size;
                image.setLayoutParams(params);
            }
        };
        body.addOnLayoutChangeListener(new android.view.View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(android.view.View v, int l, int t, int r, int b,
                    int oldL, int oldT, int oldR, int oldB) {
                if (card.getParent() == null) body.removeOnLayoutChangeListener(this);
                else if (r - l != oldR - oldL) fit.run();
            }
        });
        fit.run();
    }

    private void openWizard() {
        if (server == null || !server.active()) return;
        Intent intent = new Intent(this, SetupWizardActivity.class).putExtra("start_setup", true);
        startActivity(server.wizard.mark(intent));
    }

    // Both results replace a non-interactive loading label after the first layout.
    private void focusWallpaperAction(Button action) {
        if (!wallpaper() || !TvSettingsPopup.enabled(this)) return;
        ((ScrollView)body.getParent()).setFocusable(false);
        action.setFocusedByDefault(true);
        action.requestFocusFromTouch();
    }

    private void failed(int attempt, String message) {
        if (destroyed || generation != attempt) return;
        if (wallpaper()) {
            wallpaperQr = null;
            wallpaperError = message;
            if (coverCode != null) coverCode.setImageDrawable(null);
        }
        body.removeAllViews();
        label(message, 17);
        Button retry = button("重新生成二维码", this::open);
        if (coverUpload != null) return;
        button("返回", this::finish);
        focusWallpaperAction(retry);
    }

    private void checkSession() {
        if (server != null && !server.active()) {
            release();
            failed(generation, "本次扫码配置已结束。");
        }
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        checkSession();
        syncUploadLayout();
        if (!wallpaper() && server != null && server.active()) server.wizard.scanner(this, this::openWizard);
        main.removeCallbacks(refreshDraft);
        refreshDraft.run();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        PhoneWizardBridge.focus(this, focused);
    }

    @Override protected void onPause() {
        visible = false;
        PhoneWizardBridge.detach(this);
        main.removeCallbacks(refreshDraft);
        super.onPause();
    }

    private void release() {
        main.removeCallbacks(refreshDraft);
        confirmDav = null;
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (server == null) return;
        if (current == server) current = null;
        server.close();
        server = null;
    }

    @Override protected void onDestroy() {
        destroyed = true;
        main.removeCallbacksAndMessages(null);
        release();
        worker.shutdownNow();
        super.onDestroy();
    }
}
