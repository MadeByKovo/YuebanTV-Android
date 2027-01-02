package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewParent;
import android.widget.*;

public final class UpdateActivity extends PosterSettingsActivity {
    private boolean fullOutput;
    private void fitOutput() {
        boolean external = skin != null && skin.desktop==null && MonitorLayout.enabled(this);
        if (external != fullOutput) fullOutput = MonitorLayout.fitWindow(this);
    }
    private final DisplayManager.DisplayListener outputListener = new DisplayManager.DisplayListener() {
        @Override public void onDisplayAdded(int id) { fitOutput(); }
        @Override public void onDisplayRemoved(int id) { fitOutput(); }
        @Override public void onDisplayChanged(int id) { fitOutput(); }
    };
    @Override protected void onStart() {
        super.onStart();
        if (skin != null && skin.desktop==null) {
            getSystemService(DisplayManager.class).registerDisplayListener(outputListener, main);
            fitOutput();
        }
    }
    @Override protected void onStop() {
        if (skin != null && skin.desktop==null) getSystemService(DisplayManager.class).unregisterDisplayListener(outputListener);
        super.onStop();
    }
    static final int POPUP_INSTALL=17431;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Content content;
    static final class Content {
        private Switch auto;
        private TextView status, description;
        private Button check, download, install, cover;
        private long coverChecked=-1;
        private ProgressBar progress;

        private final Runnable refresh = new Runnable() {
            public void run() { render(); main.postDelayed(this, 250); }
        };
        private int dp(int v) { return Math.round(v * owner.getResources().getDisplayMetrics().density); }
        private TextView label(LinearLayout box, String text, int size) {
            TextView v = new TextView(owner);
            v.setTextSize(size); v.setTextColor(SettingsUi.ink(owner));
            int inset=!inline && MaterialPopups.current(owner)!=null?Math.min(dp(4),MaterialPopups.size(owner,3,4)):dp(6);
            v.setPadding(0,inset,0,inset);
            v.setText(text); box.addView(v); return v;
        }
        private void addControl(LinearLayout box, View control) {
            if(!inline && MaterialPopups.current(owner)!=null)MaterialPopups.addControl(box,control);
            else if (inline) SettingsUi.addDialogRow(box,control);
            else box.addView(control);
        }
        private Button button(LinearLayout box, String text, Runnable action) {
            Button b = new Button(owner); b.setText(text); SettingsUi.button(b); addControl(box,b);
            b.setOnClickListener(v -> action.run()); return b;
        }
        final Activity owner;
        final Handler main;
        final boolean inline;
        Content(Activity owner, Handler handler, LinearLayout body, boolean inline) {
            this.owner=owner;
            this.main=handler;
            this.inline=inline;
            AmbientControlGlass.Skin skin=AmbientControlGlass.from(owner);
            boolean material=skin!=null && skin.desktop!=null;
            if(!inline && material){
                Button back=new Button(owner);back.setText("‹ 返回");SettingsUi.button(back);
                back.setOnClickListener(v->owner.finish());
                TextView title=new TextView(owner);title.setText("版本与更新");
                MaterialPopups.detailHeader(body,back,title);
            }else if(!inline)button(body,"‹ 返回",owner::finish);
            if (inline) SettingsUi.padDialogBody(body);
            label(body,installedVersionLabel(),inline || material?17:23);
            status = label(body,"",16); description = label(body,"",15);
            progress = new ProgressBar(owner,null,android.R.attr.progressBarStyleHorizontal); body.addView(progress);
            check = button(body,"检查更新",() -> UpdateCenter.check(owner,null));
            if(!BuildConfig.COEXIST_TEST && !BuildConfig.CNB_UPDATE_REPO.isEmpty()){
                Button entry=button(body,"输入安装码",()->{});
                entry.setTag("update:install-code");
                entry.setOnClickListener(v->new InstallCodeDialog(owner,entry).show());
                cover=button(body,"副屏扩展",()->CoverExtension.manage(owner,cover));
                cover.setTag("update:cover");
                cover.setVisibility(View.GONE);
                refreshCover();
            }
            download = button(body,"下载更新",this::confirmDownload);
            install = button(body,"系统确认安装",this::install);
            auto = new Switch(owner);
            if(inline || material) {
                auto.setMinHeight(dp(46));
                auto.setPadding(dp(12),dp(5),dp(12),dp(5));
                auto.setSwitchPadding(dp(12));
            }
            auto.setText("使用悦伴时自动检查"); auto.setTextColor(SettingsUi.ink(owner));
            auto.setChecked(UpdateCenter.prefs(owner).getBoolean("auto",true)); addControl(body,auto);
            if (skin != null) {
                skin.control(auto, AmbientControlGlass.buttonRadius(owner));
                progress.setProgressTintList(android.content.res.ColorStateList.valueOf(skin.ring));
            }
            auto.setOnCheckedChangeListener((b,on) -> UpdateCenter.prefs(owner).edit().putBoolean("auto",on).apply());
            // Populate before first layout so absent notes and progress reserve no space.
            if(!inline && material)render();
        }
        private android.view.Window sheetWindow;
        void focusOnOpen(AlertDialog sheet) {
            sheetWindow=sheet.getWindow();
            if (status.isFocusable() && status.requestFocusFromTouch()) return;
            SettingsUi.focusContent(sheet,true);
        }
        void start() { stop();coverChecked=-1; refresh.run(); }
        private void refreshCover(){
            long now=android.os.SystemClock.elapsedRealtime();
            if(cover==null||(coverChecked>=0&&now-coverChecked<2000))return;
            coverChecked=now;
            PackageInfo p=CoverExtension.installed(owner);
            int visibility=p==null?View.GONE:View.VISIBLE;
            if(p!=null){
                String title="副屏扩展 · "+p.versionName+(CoverExtension.enabled(owner)?" · 已启用":" · 设置");
                if(!title.contentEquals(cover.getText()))cover.setText(title);
                android.content.SharedPreferences prefs=CoverExtension.prefs(owner);
                long pending=prefs.getLong("pending",0);
                if(pending>0&&CnbRelease.code(p)>=pending){
                    prefs.edit().putString("code",prefs.getString("pendingCode","")).remove("pendingCode").remove("pending").apply();
                    cover.post(()->{if(cover.isShown())cover.requestFocusFromTouch();});
                }
            }
            if(cover.getVisibility()!=visibility){
                if(cover.hasFocus())check.requestFocusFromTouch();
                cover.setVisibility(visibility);
                if(sheetWindow!=null)GlassMenu.refitDialogHeight(owner,sheetWindow);
            }
        }
        void stop() { main.removeCallbacks(refresh); }
        private String installedVersionLabel() {
            try {
                PackageInfo app = owner.getPackageManager().getPackageInfo(owner.getPackageName(),0);
                return "悦伴 " + app.versionName + "（" + CnbRelease.code(app) + "）";
            } catch (PackageManager.NameNotFoundException e) {
                return "悦伴 · 无法读取本机版本";
            }
        }
        private void render() {
            refreshCover();
            int value = UpdateCenter.progress;
            String message = UpdateCenter.status + (value >= 0 ? " · " + value + "%" : "");
            boolean changed=!TextUtils.equals(status.getText(),message);
            if(changed) status.setText(message);
            CnbRelease release = UpdateCenter.offer;
            changed |= (description.getVisibility()==View.VISIBLE)!=(release!=null)
                    || (progress.getVisibility()==View.VISIBLE)!=(value>=0)
                    || (download.getVisibility()==View.VISIBLE)!=(release!=null && !UpdateCenter.ready)
                    || (install.getVisibility()==View.VISIBLE)!=UpdateCenter.ready;
            description.setVisibility(release == null ? View.GONE : View.VISIBLE);
            if (release != null) {
                String notes = "目标版本 " + release.name + "（" + release.code + "）\n" + release.notes;
                if (!TextUtils.equals(description.getText(), notes)) {
                    description.setText(notes);
                    changed=true;
                }
            }
            boolean lostCheck=check.hasFocus() && UpdateCenter.busy;
            if (inline && UpdateCenter.busy) {
                status.setFocusable(true);
                if (lostCheck) status.requestFocus();
            }
            check.setEnabled(!UpdateCenter.busy);
            if (inline && !UpdateCenter.busy && status.isFocusable()) {
                if (status.hasFocus()) check.requestFocusFromTouch();
                status.setFocusable(false);
            }
            progress.setVisibility(value < 0 ? View.GONE : View.VISIBLE); progress.setProgress(Math.max(0,value));
            download.setVisibility(release != null && !UpdateCenter.ready ? View.VISIBLE : View.GONE);
            download.setEnabled(!UpdateCenter.busy);
            install.setVisibility(UpdateCenter.ready ? View.VISIBLE : View.GONE);
            if(changed && sheetWindow!=null) GlassMenu.refitDialogHeight(owner,sheetWindow);
        }
        private void confirmDownload() {
            CnbRelease release = UpdateCenter.offer;
            if (release == null || UpdateCenter.busy) return;
            AlertDialog dialog = SettingsUi.dialog(owner)
                    .setTitle("悦伴 " + release.name + "（" + release.code + "）更新说明")
                    .setMessage(release.notes)
                    .setNegativeButton("取消", null)
                    .setPositiveButton("确认下载", (d, which) -> UpdateCenter.download(owner, release))
                    .create();
            showReleaseNotes(dialog);
        }

        private void install() {
            try {
                if (!AdvancedComponentInstaller.canRequestInstall(owner)) {
                    UpdateCenter.status = "请在系统允许此来源，返回后再次选择安装";
                    owner.startActivity(AdvancedComponentInstaller.installationPermissionIntent(owner)); return;
                }
                owner.startActivityForResult(UpdateCenter.install(owner),inline?POPUP_INSTALL:17);
            } catch (Exception e) { UpdateCenter.status = "无法打开系统安装器，请核对安装权限后重试"; }
        }
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        fitOutput();
        ScrollView scroll = new ScrollView(this); SettingsUi.background(scroll,0,AmbientControlGlass.Layer.SETTINGS);
        LinearLayout body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL);
        int side=skin!=null && skin.desktop!=null?Math.max(SettingsUi.dp(this,18),MaterialPopups.size(this,36,40)):SettingsUi.dp(this,18);
        body.setPadding(side,SettingsUi.dp(this,12),side,SettingsUi.dp(this,18)); scroll.addView(body); setContentView(scroll);
        content=new Content(this,main,body,false);
        if(skin!=null && skin.desktop!=null && Flip5Cards.localCards(this)){
            int edge=Flip5Cards.screenPx(this,16);
            body.setPadding(edge,edge,edge,edge);
            new CoverAlert(this,skin.desktop).styleBody(body);
            scroll.setOnApplyWindowInsetsListener((v,in)->{
                android.graphics.Rect frame=getWindowManager().getCurrentWindowMetrics().getBounds();
                android.graphics.Rect safe=CoverPanelLayout.insets(this,in,frame.width(),frame.height());
                v.setPadding(safe.left,safe.top,safe.right,safe.bottom);return in;
            });
            scroll.requestApplyInsets();
        }
        if (state == null && !UpdateCenter.ready &&
                (getIntent().getBooleanExtra("check_now", false) || UpdateCenter.offer == null))
            UpdateCenter.check(this,null);
    }
    static void showReleaseNotes(AlertDialog dialog) {
        dialog.show();
        View message = dialog.findViewById(android.R.id.message);
        if (message == null) return;
        ViewParent parent = message.getParent();
        while (parent != null && !(parent instanceof ScrollView)) parent = parent.getParent();
        if (!(parent instanceof ScrollView)) return;
        ScrollView notes = (ScrollView) parent;
        // Keep left/right and OK on the action buttons while up/down can read long release notes.
        dialog.setOnKeyListener((d, key, event) -> {
            if (key != KeyEvent.KEYCODE_DPAD_UP && key != KeyEvent.KEYCODE_DPAD_DOWN) return false;
            int direction = key == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1;
            if (!notes.canScrollVertically(direction)) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN) notes.scrollBy(0, direction * Math.max(1, notes.getHeight() / 2));
            return true;
        });
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request,result,data);
        if (request == 17) UpdateCenter.status = result == RESULT_OK ? "安装已完成" : "安装已取消或未完成，当前版本可继续使用";
    }
    @Override protected void onResume() { super.onResume(); content.start(); }
    @Override protected void onPause() { content.stop(); super.onPause(); }
}
