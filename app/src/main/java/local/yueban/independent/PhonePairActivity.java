package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import android.graphics.Bitmap;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** The QR is only an invitation. Closing this screen leaves the paired remote online. */
public final class PhonePairActivity extends PosterSettingsActivity implements DisplayManager.DisplayListener {
    static final String GUIDE_PAIR="ordinary.setup.qr";
    static final String FROM_SETTINGS="from_home_settings";
    static final String MIRRORED="mirrored_pair_overlay";
    OrdinarySetup setup;
    String acceptedSetupRequest;
    long acceptedSetupReturn;
    private final HomeRotation rotation=new HomeRotation(this,false);
    private Runnable fitPair;
    private boolean mirrored(){
        return getIntent().getBooleanExtra(MIRRORED,false) && MonitorLayout.enabled(this);
    }
    private void syncOutput(){
        if(mirrored()){
            MonitorLayout.fitWindow(this);
            Display source=ScreenRoute.display(this);
            if(source.getDisplayId()==Display.DEFAULT_DISPLAY && WiredHomeRotation.landscapeSelected(this)
                    && (!(getApplication() instanceof RemoteInput) || !((RemoteInput)getApplication()).holdsWiredRotation(source))){
                rotation.acceptMapping(source);
            }
        }else rotation.release();
        main.removeCallbacks(fitPair);
        main.post(fitPair);
    }
    private final Handler main = new Handler(Looper.getMainLooper());
    private PhoneRemoteHost host;
    private ImageView code;
    private Button forget, wifi, toggle, close;
    private boolean tvPair;
    private TextView message;
    private String displayed;
    private long generation;

    @Override protected void onCreate(Bundle state) {
        boolean guided=getIntent().getBooleanExtra("welcome",false) || getIntent().hasExtra(OrdinarySetup.MODE);
        setTheme(guided?R.style.AppTheme:R.style.PhonePairPopupTheme);
        super.onCreate(state);
        if(guided){
            if(state!=null)pendingReport=state.getString("coverReport");
            RemoteSetup.restore(this,state);
            setup=new OrdinarySetup(this,SetupReturn.restore(this,state));
            fitPair=setup::fit;
            return;
        }
        host = PhoneRemoteHost.get(this);
        generation = state == null ? host.pairGeneration() : state.getLong("generation", host.pairGeneration());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(getIntent().getBooleanExtra(FROM_SETTINGS,false) || mirrored()){
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            MonitorLayout.fitWindow(this);
        }
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        renderPair();
        getWindow().setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
    }

    // The pairing host and invitation do not change when the screen moves between displays.
    private boolean localPanel(){
        return !mirrored() && CoverChildPanel.eligible(this);
    }
    private void renderPair(){
        boolean cover=localPanel();
        class PairViewport extends FrameLayout {
            java.util.function.BiConsumer<Integer,Integer> sizePanel;
            PairViewport(){super(PhonePairActivity.this);}
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);
                if(w>0 && h>0 && sizePanel!=null)sizePanel.accept(w,h);
                super.onMeasure(widthSpec,heightSpec);
            }
        }
        PairViewport viewport = new PairViewport();
        setFinishOnTouchOutside(false);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setId(R.id.pair_scroll);
        scroll.setBackground(skin == null ? SettingsUi.surface(this, SettingsUi.BACKGROUND, 0xff334459)
                : skin.panel(SettingsUi.dp(this,14), AmbientControlGlass.Layer.CONTROL));
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER);
        layout.setClickable(true);
        if(!cover){
            scroll.addView(layout);
            viewport.addView(scroll, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        }
        code = new ImageView(this);
        code.setContentDescription("手机遥控配对二维码");
        code.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if(!cover)layout.addView(code);

        LinearLayout controls = new LinearLayout(this);
        controls.setPadding(dp(12), dp(10), dp(12), dp(10));
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        if(!cover)layout.addView(controls);
        TextView title=label(controls, "扫码连接手机", 21);
        message = label(controls, "", 17);
        TextView privacy=label(controls, "遥控使用明文 HTTP，仅限可信家庭网络。请勿分享二维码。", 14);
        wifi = button(controls, "连接 Wi-Fi", () -> {
            try { startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); }
            catch (RuntimeException unavailable) { message.setText("请在主机的系统设置中连接网络。"); }
        });
        close = button(controls, getIntent().getBooleanExtra("welcome", false) ? "直接进入悦伴" : "关闭", this::finish);
        close.setId(R.id.pair_close);
        toggle = button(controls, "关闭遥控", () -> {
            boolean enable = !PhoneRemoteHost.pairedSessionEnabled(this);
            if (!host.paired()) { refresh(); return; }
            FeatureRuntime.get(this).setMode(FeatureRuntime.Feature.PHONE_REMOTE,
                    enable ? FeatureRuntime.Mode.BACKGROUND : FeatureRuntime.Mode.OFF);
            refresh();
        });
        forget = button(controls, "解除已有配对", () -> SettingsUi.quickDialog(this,false).setTitle("解除手机配对？")
                .setMessage("解除后，原来的手机需要重新扫码才能继续操作。")
                .setPositiveButton("解除配对", (dialog, which) -> {
                    host.revoke();
                    finish();
                }).setNegativeButton("取消", null).show());
        wifi.setId(R.id.pair_wifi);
        toggle.setId(R.id.pair_toggle);
        forget.setId(R.id.pair_forget);
        tvPair=!cover && TvSettingsPopup.enabled(this);
        fitPair=()->{
            if(cover==localPanel()){viewport.requestLayout();return;}
            // Only this Activity handles display configuration changes in place.
            // Recreate views, preserving the current status and the current QR drawable.
            ImageView oldCode=code;
            TextView oldMessage=message;
            Button oldWifi=wifi,oldToggle=toggle,oldForget=forget;
            renderPair();
            code.setImageDrawable(oldCode.getDrawable());
            message.setText(oldMessage.getText());
            wifi.setVisibility(oldWifi.getVisibility());
            toggle.setVisibility(oldToggle.getVisibility());
            toggle.setText(oldToggle.getText());
            forget.setVisibility(oldForget.getVisibility());
        };
        if(cover){
            CoverChildPanel panel=new CoverChildPanel(this,false);
            panel.setTag("cover:pair");
            controls.removeView(title);
            controls.removeView(close);
            int gap=panel.px(Flip5Cards.GAP);
            controls.setPadding(gap,gap,gap,gap);
            panel.type(message,28);
            panel.type(privacy,26);
            message.setPadding(0,0,0,gap);
            privacy.setPadding(0,0,0,0);
            privacy.setTextColor(skin.desktop.secondary);
            for(Button action:new Button[]{wifi,toggle,forget}){
                panel.action(action);
                ((LinearLayout.LayoutParams)action.getLayoutParams()).topMargin=gap;
            }
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.addView(code,new LinearLayout.LayoutParams(-2,-2));
            scroll.setBackgroundColor(skin.desktop.page);
            scroll.addView(panel.scanBody(code,layout,controls));
            panel.mount(title,close,scroll);
            viewport.addView(panel,new FrameLayout.LayoutParams(-1,-1));
            setContentView(viewport);
            return;
        }
        viewport.sizePanel=(w,h)->{
            ResponsiveLayout window = ResponsiveLayout.from(this);
            // During rotation, never combine the old portrait bounds and new landscape metrics.
            int width=w, height=h;
            if((width>height)==(window.availableWidthPx>window.availableHeightPx)){
                width=Math.min(width,window.availableWidthPx);
                height=Math.min(height,window.availableHeightPx);
            }
            boolean sideBySide = width > height && width >= dp(Math.round(430 * Math.max(1,window.fontScale)));
            int gap = dp(12);
            int panelWidth = Math.max(1, Math.min(width - 2*gap, dp(sideBySide ? 550 : 370)));
            int panelHeight = Math.max(1, Math.min(height - 2*gap, dp(sideBySide ? 330 : 510)));
            int qr = Math.max(1, Math.min(panelWidth-2*gap,
                    Math.min(dp(sideBySide ? 200 : 180), sideBySide ? panelWidth*2/5 : panelHeight/2)));
            // Measure after the current status, visible actions and TV margins are applied.
            // A fixed 330dp viewport cuts off the paired device's last action.
            if(tvPair || (skin!=null && skin.desktop!=null)){
                int controlsWidth=Math.max(1,panelWidth-2*gap-(sideBySide?qr:0));
                controls.measure(android.view.View.MeasureSpec.makeMeasureSpec(controlsWidth,android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(0,android.view.View.MeasureSpec.UNSPECIFIED));
                int content=sideBySide?Math.max(qr,controls.getMeasuredHeight()):qr+controls.getMeasuredHeight();
                panelHeight=Math.max(1,Math.min(height-2*gap,content+2*gap));
            }
            if(scroll.getLayoutParams().width==panelWidth && scroll.getLayoutParams().height==panelHeight
                    && layout.getOrientation()==(sideBySide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL)
                    && layout.getPaddingLeft()==gap && code.getLayoutParams().width==qr)return;
            layout.setOrientation(sideBySide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            layout.setPadding(gap,gap,gap,gap);
            code.setLayoutParams(new LinearLayout.LayoutParams(qr, qr));
            controls.setLayoutParams(new LinearLayout.LayoutParams(sideBySide ? 0 : -1, -2, sideBySide ? 1 : 0));
            scroll.setLayoutParams(new FrameLayout.LayoutParams(panelWidth, panelHeight, Gravity.CENTER));
        };
        if(tvPair){
            // The backdrop and the ScrollView are not actions.
            layout.setFocusable(false);
            scroll.setFocusable(false);
            scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            scroll.setClipToOutline(true);
            for(Button action:new Button[]{wifi,close,toggle,forget})action.setFocusable(true);
            close.setFocusedByDefault(true);
            TvSettingsPopup.panel(this,getWindow(),scroll);
            for(int i=1;i<controls.getChildCount();i++){
                View child=controls.getChildAt(i);
                if(child instanceof Button && child.getLayoutParams() instanceof LinearLayout.LayoutParams)
                    ((LinearLayout.LayoutParams)child.getLayoutParams()).topMargin=dp(6);
            }
        }
        setContentView(viewport);
    }

    private void ensurePairFocus(){
        if(!tvPair || isFinishing())return;
        View current=getCurrentFocus();
        if(current instanceof Button && current.isShown() && current.isEnabled())return;
        close.requestFocusFromTouch();
    }

    @Override public void onWindowFocusChanged(boolean focused){
        super.onWindowFocusChanged(focused);
        if(setup!=null){
            if(focused && (!SetupReturn.valid(this) || !RemoteSetup.accept(this,true))){finish();return;}
            if(focused)SetupReturn.focused(this);
            setup.windowFocus(focused);
            return;
        }
        if(focused)ensurePairFocus();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(setup!=null && setup.key(event))return true;
        int key=event.getKeyCode();
        if(tvPair && (key==KeyEvent.KEYCODE_DPAD_UP || key==KeyEvent.KEYCODE_DPAD_DOWN)){
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                View current=getCurrentFocus();
                if(!(current instanceof Button)){
                    ensurePairFocus();
                    return true;
                }
                ViewGroup actions=(ViewGroup)close.getParent();
                int step=key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1;
                for(int i=actions.indexOfChild(current)+step;i>=0 && i<actions.getChildCount();i+=step){
                    View next=actions.getChildAt(i);
                    if(next instanceof Button && next.isShown() && next.isEnabled() && next.requestFocusFromTouch())break;
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private int dp(int value) { return SettingsUi.dp(this, value); }

    private TextView label(LinearLayout parent, String text, int sp) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextColor(SettingsUi.ink(this));
        label.setTextSize(sp);
        label.setPadding(0, 0, 0, dp(10));
        parent.addView(label);
        return label;
    }

    private Button button(LinearLayout parent, String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        SettingsUi.button(button);
        button.setOnClickListener(view -> action.run());
        if(skin!=null && skin.desktop!=null)MaterialPopups.addControl(parent,button);
        else parent.addView(button, new LinearLayout.LayoutParams(-1, -2));
        return button;
    }

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            refresh();
            // A connectivity change can remove the focused button. Keep a valid choice on each poll.
            if(hasWindowFocus())ensurePairFocus();
            if (!isFinishing()) main.postDelayed(this, 700);
        }
    };

    private void refresh() {
        if (host.paired() && host.pairGeneration() != generation) {
            finish();
            return;
        }
        boolean paired = host.paired();
        boolean paused = paired && !PhoneRemoteHost.pairedSessionEnabled(this);
        toggle.setVisibility(paired ? View.VISIBLE : View.GONE);
        toggle.setText(paused ? "开启遥控" : "关闭遥控");
        String invitation = host.invitation();
        forget.setVisibility(host.paired() ? View.VISIBLE : View.GONE);
        wifi.setVisibility(invitation == null && !paused ? View.VISIBLE : View.GONE);
        if (invitation == null) {
            displayed = null;
            code.setImageDrawable(null);
            message.setText(paused ? "遥控已关闭，已有配对已保留。" : "请让主机连上 Wi-Fi 或有线网络。二维码会在连接就绪后出现。");
            return;
        }
        if (!invitation.equals(displayed)) {
            try {
                Bitmap bitmap = PhoneSetupActivity.qr(invitation);
                code.setImageBitmap(bitmap);
                displayed = invitation;
            } catch (Exception unavailable) {
                code.setImageDrawable(null);
                message.setText("二维码生成失败，正在重试。");
                return;
            }
        }
        message.setText(host.paired()
                ? "已有手机配对。用新手机扫码后，原手机的遥控权限将移交给新手机。"
                : "让另一台手机连接同一局域网，用相机扫码，即可遥控悦伴和修改设置。");
    }

    @Override protected void onResume() {
        super.onResume();
        if(setup!=null && (!SetupReturn.valid(this) || !RemoteSetup.accept(this,false))){finish();return;}
        syncOutput();
        getSystemService(DisplayManager.class).registerDisplayListener(this, main);
        if(setup!=null){SetupReturn.resumed(this);setup.resume();return;}
        host.openPairingScreen();
        poll.run();
    }

    @Override protected void onPause() {
        main.removeCallbacks(fitPair);
        if(isFinishing() && mirrored())rotation.passToMapping();
        else rotation.release();
        main.removeCallbacks(poll);
        getSystemService(DisplayManager.class).unregisterDisplayListener(this);
        if(setup!=null){setup.pause();super.onPause();return;}
        PhoneRemoteService.resumePairedSession(this);
        host.closePairingScreen();
        super.onPause();
    }

    private static final int SAVE_REPORT=5295;
    private String pendingReport;

    void saveCoverReport(String text){
        if(pendingReport!=null)return;
        pendingReport=text;
        try{
            startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                    .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                    .putExtra(Intent.EXTRA_TITLE,"悦伴副屏诊断-"+BuildConfig.VERSION_CODE+".txt"),SAVE_REPORT);
        }catch(RuntimeException unavailable){
            pendingReport=null;
            Toast.makeText(this,"无法打开文件选择器，请使用复制文本",Toast.LENGTH_LONG).show();
        }
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=SAVE_REPORT)return;
        String text=pendingReport;
        pendingReport=null;
        if(text==null || result!=RESULT_OK)return;
        Uri uri=data==null?null:data.getData();
        if(uri==null || !"content".equals(uri.getScheme())){
            Toast.makeText(this,"未取得保存位置",Toast.LENGTH_SHORT).show();
            return;
        }
        Context app=getApplicationContext();
        new Thread(()->{
            try(OutputStream out=app.getContentResolver().openOutputStream(uri,"w")){
                if(out==null)throw new java.io.IOException();
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }catch(Exception failed){
                main.post(()->Toast.makeText(app,"保存失败，请使用复制文本",Toast.LENGTH_LONG).show());
                return;
            }
            main.post(()->Toast.makeText(app,"已保存副屏诊断",Toast.LENGTH_SHORT).show());
        },"cover-export").start();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if(setup!=null){
            if(pendingReport!=null)state.putString("coverReport",pendingReport);
            setup.save(state);
            SetupReturn.saveAcceptance(this,state);
            RemoteSetup.save(this,state);
        }
        else state.putLong("generation", generation);
    }

    @Override public void onBackPressed(){
        if(setup!=null)setup.back();
        else super.onBackPressed();
    }

    @Override protected void onDestroy(){
        if(setup!=null){setup.close();SetupReturn.destroyed(this);}
        super.onDestroy();
    }
    @Override public void onDisplayAdded(int id) {
        if(setup!=null){updateSetupOutput();return;}
        // The invitation belongs to this live page. Preserve it on cable changes.
        DisplaySession.observe(this);
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration config){
        super.onConfigurationChanged(config);
        if(fitPair!=null && hasWindowFocus())syncOutput();
    }
    @Override public void onDisplayChanged(int id) {
        if(setup!=null && !updateSetupOutput())return;
        if(id==ScreenRoute.target(this) && hasWindowFocus()){
            main.removeCallbacks(fitPair);
            main.postDelayed(fitPair,120);
        }
    }
    @Override public void onDisplayRemoved(int id) {
        if(setup!=null && !updateSetupOutput())return;
        if(!isFinishing() && getIntent().getBooleanExtra(MIRRORED,false)) {
            MonitorLayout.fitWindow(this);
            syncOutput();
        }
    }
    private boolean updateSetupOutput(){
        if(!RemoteSetup.accept(this,false)){finish();return false;}
        setup.displayChanged();
        return true;
    }
}
