package local.yueban.independent;

import android.app.Activity;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Window;
import java.util.ArrayList;
import java.util.List;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;

/** Branded support page. All destinations and original payment images come from the support assets. */
public class SupportActivity extends PosterSettingsActivity {
    public static final class Quick extends SupportActivity {}
    private static final String DIRECTORY = "support/";
    private static final int SAVE_CODE = 71, MATCH = -1, WRAP = -2;
    private static final int TEXT = 0xffebf2f9, MUTED = 0xffb0c1d0, FAINT = 0xff9baebe;
    private static final int ICON = 0xffafcadd, GOLD = 0xffcfb489;
    private enum Entry {
        PROJECT("project","项目主页","了解悦伴，查看项目动态。",Arrow.PROJECT),
        SHARE("share","分享软件","把悦伴分享给更多朋友。",Arrow.SHARE),
        FEEDBACK("feedback","反馈建议","一起让悦伴变得更好。",Arrow.FEEDBACK),
        WECHAT("wechat","微信赞赏","请我喝杯咖啡",Arrow.COFFEE),
        SPONSOR("sponsor","其他赞助方式","感谢你的支持。",Arrow.COFFEE),
        ALIPAY("alipay","支付宝赞赏","感谢你的支持。",Arrow.COFFEE);
        final String key, title, detail;
        final Arrow icon;
        Entry(String key, String title, String detail, Arrow icon) {
            this.key = key; this.title = title; this.detail = detail; this.icon = icon;
        }
    }
    private final LinkedHashMap<String,String> codes = new LinkedHashMap<>();
    private final LinkedHashMap<String,View> rows = new LinkedHashMap<>();
    private JSONObject config;
    private ResponsiveLayout layout;
    private LinearLayout page;
    private CoverChildPanel cover;
    private String selected, pendingSave;
    private Entry showing;
    private Dialog activeDialog;
    private boolean television, landscape, compact, allowSave, motion, resumed;
    private ObjectAnimator breathing;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        config = readConfig();
        registerCode("wechat", "微信");
        registerCode("alipay", "支付宝");
        Configuration device = getResources().getConfiguration();
        television = hasHdmiOutput() || (device.uiMode & Configuration.UI_MODE_TYPE_MASK)
                == Configuration.UI_MODE_TYPE_TELEVISION;
        allowSave = !television && device.touchscreen != Configuration.TOUCHSCREEN_NOTOUCH;
        if (television) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if (television && AppleTvStyle.enabled(this) && MonitorLayout.enabled(this)) MonitorLayout.fitWindow(this);
        layout = ResponsiveLayout.from(this);
        if(!television && CoverChildPanel.eligible(this))cover=new CoverChildPanel(this,false);
        landscape = cover==null && layout.width > layout.height;
        compact = cover!=null || layout.height < 420 || layout.width < 355;
        motion = !new HomeStore(this).reduceMotion() && ValueAnimator.areAnimatorsEnabled();
        renderPage();
        String focus = state == null ? null : state.getString("focus");
        View first = rows.get(focus);
        if (first == null && !rows.isEmpty()) first = rows.values().iterator().next();
        if (first != null) first.requestFocusFromTouch();
        if (state != null) {
            pendingSave = state.getString("saving");
            String key = state.getString("dialog");
            for (Entry entry : Entry.values()) {
                if (entry.key.equals(key) && rows.containsKey(key)) showDialog(entry);
            }
        }
    }

    private void renderPage() {
        page = cover==null?stack():cover;
        if (skin == null) page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff21364a, 0xff152436, 0xff0e1927}));
        else SettingsUi.background(page, 0, AmbientControlGlass.Layer.SETTINGS);
        int inset = landscape ? Math.max(layout.horizontalInset, Math.min(76,layout.width/16)) : 20;
        page.setPadding(dp(inset),dp(Math.max(8,layout.verticalInset)),dp(inset),dp(Math.max(8,layout.verticalInset)));
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = control("‹", "返回", this::finish);
        TextView heading = label("支持悦伴",compact ? 16 : 19,TEXT,true);
        if(cover==null){
            back.setTextSize(24);
            header.addView(back, new LinearLayout.LayoutParams(dp(44),dp(40)));
            heading.setPadding(dp(12),0,0,0);
            header.addView(heading);
            page.addView(header);
        }else{
            page.setTag("cover:support");
            back.setText("返回");
            back.setTag("cover:support-back");
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(5),dp(compact ? 3 : 10),dp(5),dp(compact ? 3 : 10));
        content.setClipToPadding(false);
        content.setClipChildren(false);
        scroll.addView(content);
        if(cover==null)page.addView(scroll,new LinearLayout.LayoutParams(MATCH,0,1));
        else {
            content.setPadding(0,0,0,0);
            cover.mount(heading,back,scroll);
        }
        LinearLayout brand = stack();
        brand.setGravity(Gravity.CENTER);
        content.addView(brand,landscape ? new LinearLayout.LayoutParams(0,WRAP,45)
                : new LinearLayout.LayoutParams(MATCH,WRAP));
        brand.setPadding(0,dp(landscape ? 0 : 10),dp(landscape ? 14 : 0),dp(landscape ? 0 : 16));
        TextView mark = label("悦伴",compact ? 34 : landscape ? 48 : 42,TEXT,true);
        brand.addView(mark,new LinearLayout.LayoutParams(WRAP,WRAP));
        brand.addView(label("因热爱而生。", compact ? 17 : 21,0xffd4e1ec,false),spaced(WRAP,WRAP,4));
        brand.addView(label("让闲置手机，拥有更多可能。",compact ? 13 : 16,MUTED,false),spaced(WRAP,WRAP,compact ? 10 : 17));
        brand.addView(label("独立开发 · 持续探索。",compact ? 11 : 13,FAINT,false),spaced(WRAP,WRAP,5));
        try {
            String version=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
            if (version != null) brand.addView(label("版本 " + version,12,FAINT,false),spaced(WRAP,WRAP,compact ? 12 : 24));
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) { }

        LinearLayout list = stack();
        list.setClipChildren(false); list.setClipToPadding(false);
        list.setPadding(dp(4),dp(4),dp(4),dp(4));
        if(cover==null)content.addView(list,landscape ? new LinearLayout.LayoutParams(0,WRAP,55)
                : new LinearLayout.LayoutParams(MATCH,WRAP));
        else{
            // Actions first. Brand and version remain readable below the list.
            content.addView(list,0,new LinearLayout.LayoutParams(MATCH,WRAP));
            list.setPadding(0,0,0,0);
        }
        for (Entry entry : Entry.values()) {
            boolean ordinaryChannel = BuildConfig.USER_MANAGED_THIRD_PARTY_APPS
                    && (entry == Entry.PROJECT || entry == Entry.SHARE || entry == Entry.FEEDBACK);
            if (ordinaryChannel || codes.containsKey(entry.key) || address(entry) != null) addEntry(list,entry);
        }
        List<View> items = new ArrayList<>(rows.values());
        for (int i=0;i<items.size();i++) {
            View item=items.get(i);
            item.setNextFocusUpId(items.get(Math.max(0,i-1)).getId());
            item.setNextFocusDownId(items.get(Math.min(items.size()-1,i+1)).getId());
        }
        TextView thanks=label("悦伴因热爱而生，感谢有你。",12,FAINT,false);
        thanks.setGravity(Gravity.CENTER);
        (cover==null?page:content).addView(thanks,spaced(MATCH,WRAP,3));
        setContentView(page);
    }

    private Uri address(Entry entry) {
        if (entry==Entry.PROJECT && url("github")!=null) return url("github");
        return scanUrl(entry.key);
    }

    private void addEntry(LinearLayout list, Entry entry) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusableInTouchMode(true);
        row.setOnTouchListener((v,event) -> {
            if (event.getActionMasked()==android.view.MotionEvent.ACTION_DOWN) v.requestFocus();
            return false;
        });
        row.setDefaultFocusHighlightEnabled(false);
        row.setId(View.generateViewId());
        row.setContentDescription(entry.title);
        row.setBackground(states());
        int pad = compact ? 8 : 13;
        row.setPadding(dp(pad),dp(compact ? 5 : 9),dp(pad),dp(compact ? 5 : 9));
        row.setMinimumHeight(cover==null?dp(compact ? 49 : landscape ? 72 : 64):cover.px(Flip5Cards.TOUCH));
        row.setOnClickListener(v -> showDialog(entry));
        if(cover!=null)row.setTag("cover:support-"+entry.key);
        else row.setOnFocusChangeListener((v,focused) -> {
            float scale = focused ? 1.014f : 1f;
            v.animate().scaleX(scale).scaleY(scale).setDuration(motion ? 120 : 0).start();
        });
        row.addView(icon(entry.icon,compact ? 30 : 41));
        LinearLayout copy=stack();
        copy.setPadding(dp(compact ? 9 : 14),0,dp(3),0);
        row.addView(copy,new LinearLayout.LayoutParams(0,WRAP,1));
        copy.addView(label(entry.title,compact ? 15 : 18,TEXT,true));
        copy.addView(label(entry.detail,compact ? 11 : 13,MUTED,false),spaced(MATCH,WRAP,2));
        row.addView(icon(Arrow.NEXT,18));
        list.addView(row,spaced(MATCH,WRAP,rows.isEmpty() ? 0 : compact ? 5 : 9));
        rows.put(entry.key,row);
    }

    private ImageView icon(Arrow symbol,int size) {
        ImageView image = new ImageView(this);
        image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));
        boolean well = symbol!=Arrow.NEXT;
        if (well) {
            boolean warm = symbol==Arrow.COFFEE;
            int radius = Math.max(7,size/3);
            image.setBackground(skin == null ? shape(warm ? 0xff3d3833 : 0xff30465a,
                    warm ? 0xff554a3c : 0xff3e566a,radius) : skin.inset(dp(radius)));
            int pad=dp(size/4);
            image.setPadding(pad,pad,pad,pad);
        }
        image.setScaleType(ImageView.ScaleType.FIT_XY);
        image.setImageDrawable(new Glyph(symbol, skin == null ? symbol == Arrow.COFFEE ? GOLD : ICON : skin.muted));
        return image;
    }

    private StateListDrawable states() {
        if (skin != null) return skin.states(dp(13));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},shape(0xff354d62,0xffd1e2ee,13));
        states.addState(new int[]{android.R.attr.state_pressed},shape(0xff304558,0xffa9c2d7,13));
        states.addState(new int[]{},shape(0xff213244,0xff324557,13));
        return states;
    }

    private TextView label(String value,int size,int color,boolean bold) {
        TextView text=new TextView(this);
        text.setText(value); text.setTextSize(size); text.setTextColor(skin == null ? color : color == TEXT ? skin.ink : skin.muted);
        if(cover!=null)cover.type(text,Math.max(26,size*2));
        if (bold) text.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return text;
    }

    private TextView control(String value,String description,Runnable click) {
        TextView button=label(value,14,TEXT,false);
        button.setContentDescription(description);
        button.setGravity(Gravity.CENTER); button.setBackground(states());
        button.setFocusable(true); button.setDefaultFocusHighlightEnabled(false);
        button.setPadding(dp(10),dp(4),dp(10),dp(4));
        if(cover!=null)cover.action(button);
        button.setOnClickListener(v -> click.run());
        return button;
    }

    private void showDialog(Entry entry) {
        if (activeDialog!=null) return;
        boolean payment=codes.containsKey(entry.key);
        Uri destination = address(entry);
        Bitmap bitmap = null;
        try {
            if (payment) {
                try (InputStream in=getAssets().open(DIRECTORY+config.optString(entry.key))) {
                    bitmap=BitmapFactory.decodeStream(in);
                    if (bitmap==null) throw new IOException();
                }
            } else if (destination != null) bitmap=PhoneSetupActivity.qr(destination.toString());
        } catch (Exception e) { toast(payment ? "无法读取赞赏码" : "无法生成二维码"); return; }
        showing=entry;
        selected=entry.key;
        Dialog dialog=new Dialog(this);
        activeDialog=dialog;
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setTitle(entry.title);
        int width=Math.round(layout.width*(landscape ? .70f : .91f));
        int limit=layout.height-(compact ? 12 : 30);
        boolean split=landscape && television;
        int pad=compact ? 12 : 22;
        int usable=width-2*pad;
        int side=split ? Math.min(Math.round(usable*.45f),Math.round(layout.height*.43f))
                : Math.min(usable,Math.min(216,Math.max(144,limit-295)));
        ScrollView viewport=new ScrollView(this);
        viewport.setFillViewport(true); viewport.setFocusable(false);
        viewport.setVerticalScrollBarEnabled(false);
        LinearLayout sheet=stack();
        sheet.setGravity(Gravity.CENTER);
        sheet.setPadding(dp(pad),dp(compact ? 7 : 12),dp(pad),dp(pad));
        CoverChildPanel detail=cover==null?null:new CoverChildPanel(this,true);
        if(detail==null)viewport.addView(sheet);
        TextView close=control("×","关闭弹窗",dialog::dismiss);
        if(detail==null)close.setTextSize(20);
        else {
            close.setText("关闭");
            close.setTag("cover:support-close");
            detail.setTag("cover:support-dialog");
        }
        boolean tv=detail==null && TvSettingsPopup.enabled(this);
        if(tv){
            close.setIncludeFontPadding(false);
            close.setPadding(0,0,0,0);
            close.setSingleLine();
            close.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,Math.min(close.getTextSize(),dp(26)));
        }
        LinearLayout.LayoutParams closeParams=tv?new LinearLayout.LayoutParams(dp(48),dp(48)):
                new LinearLayout.LayoutParams(dp(40),dp(36));
        closeParams.gravity=Gravity.END;
        if(detail==null)sheet.addView(close,closeParams);
        LinearLayout columns=new LinearLayout(this);
        columns.setOrientation(split ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        columns.setGravity(Gravity.CENTER);
        sheet.addView(columns,new LinearLayout.LayoutParams(MATCH,WRAP));
        LinearLayout copy=stack(), scan=stack();
        copy.setGravity(split ? Gravity.START|Gravity.CENTER_VERTICAL : Gravity.CENTER);
        scan.setGravity(Gravity.CENTER);
        if (split) copy.setPadding(dp(4),0,dp(14),0);
        if(detail==null){
            columns.addView(copy, split ? new LinearLayout.LayoutParams(0,WRAP,51) : new LinearLayout.LayoutParams(MATCH,WRAP));
            columns.addView(scan, split ? new LinearLayout.LayoutParams(0,WRAP,49) : new LinearLayout.LayoutParams(MATCH,WRAP));
        }
        ImageView mark=icon(entry.icon,compact ? 32 : 46);
        if(tv)mark.setColorFilter(TvSettingsScene.WHITE);
        copy.addView(mark);
        TextView title=label(entry.title,compact ? 20 : 26,TEXT,true);
        if(detail==null)copy.addView(title,spaced(WRAP,WRAP,compact ? 4 : 10));
        copy.addView(label(entry.detail,compact ? 13 : 16,entry==Entry.WECHAT ? GOLD : MUTED,false),spaced(WRAP,WRAP,4));
        if (entry==Entry.WECHAT) {
            copy.addView(label("每一份心意，都是继续开发的动力。",compact ? 12 : 14,MUTED,false),spaced(WRAP,WRAP,6));
            copy.addView(label("开源共享 · 自愿赞赏",12,FAINT,false),spaced(WRAP,WRAP,4));
        }
        if (destination != null && (entry==Entry.PROJECT || entry==Entry.SPONSOR)) {
            String name=entry==Entry.PROJECT ? "打开项目主页" : "打开赞助页面";
            copy.addView(control(name,name,() -> open(new Intent(Intent.ACTION_VIEW,destination))),
                    spaced(WRAP,detail==null?dp(38):WRAP,compact ? 5 : 12));
        }

        ImageView code=new ImageView(this);
        code.setBackground(shape(0xffffffff,0xffffffff,12));
        code.setScaleType(ImageView.ScaleType.FIT_CENTER);
        code.setContentDescription(entry.title + (payment ? "码" : "二维码"));
        int quiet=dp(8);
        code.setPadding(quiet,quiet,quiet,quiet);
        code.setImageBitmap(bitmap);
        if (code.getDrawable() instanceof android.graphics.drawable.BitmapDrawable)
            ((android.graphics.drawable.BitmapDrawable)code.getDrawable()).setFilterBitmap(false);
        if(detail!=null)scan.addView(code,new LinearLayout.LayoutParams(WRAP,WRAP));
        else if(bitmap!=null)scan.addView(code,spaced(dp(side),dp(side),split ? 3 : 8));
        String prompt=entry==Entry.SHARE ? "扫码获取悦伴安装包" : entry==Entry.FEEDBACK ? "扫码提交反馈建议"
                : entry==Entry.PROJECT ? "扫码查看项目主页" : entry==Entry.WECHAT ? "微信扫一扫" : "请扫码";
        if (bitmap == null) prompt = "悦伴渠道地址待确认";
        TextView hint=label(prompt,compact ? 14 : 16,TEXT,true);
        scan.addView(hint,spaced(WRAP,WRAP,6));
        if (entry==Entry.WECHAT) {
            scan.addView(label("赞赏金额在微信内选择",12,MUTED,false),spaced(WRAP,WRAP,3));
            scan.addView(label("心意随你，感谢有你。",12,FAINT,false),spaced(WRAP,WRAP,2));
            if (motion) {
                breathing=ObjectAnimator.ofFloat(hint,View.ALPHA,1f,.74f,1f);
                breathing.setDuration(2600); breathing.setRepeatCount(ValueAnimator.INFINITE);
            }
        }
        if (payment && allowSave) scan.addView(control("保存赞赏码","保存赞赏码",this::chooseDestination),spaced(WRAP,detail==null?dp(38):WRAP,6));

        if(detail==null)dialog.setContentView(viewport);
        else{
            viewport.addView(detail.scanBody(code,scan,copy));
            detail.mount(title,close,viewport);
            dialog.setContentView(detail);
        }
        Window window=dialog.getWindow();
        if (skin == null) {
            GlassMenu.styleWindow(this,window,true);
            GradientDrawable glass=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xe930465b,0xf0203043});
            glass.setCornerRadius(dp(22));
            glass.setStroke(dp(1),0x78afc6da);
            window.setBackgroundDrawable(glass);
        } else GlassMenu.styleControlWindow(this,window,skin);
        window.setDimAmount(.42f);
        if(tv){
            TvSettingsPopup.floating(this,window,viewport);
            TvSettingsPopup.initial(dialog,close);
        }
        else window.setWindowAnimations(motion ? R.style.SupportDialogAnimation : 0);
        window.getDecorView().setSystemUiVisibility(getWindow().getDecorView().getSystemUiVisibility());
        RemoteInput.install(window);
        dialog.setOnDismissListener(ignored -> {
            if (breathing!=null) { breathing.cancel(); breathing=null; }
            code.setImageDrawable(null);
            activeDialog=null; showing=null;
            if (Build.VERSION.SDK_INT>=31) page.setRenderEffect(null);
            if (!isFinishing() && !isDestroyed()) rows.get(entry.key).requestFocusFromTouch();
        });
        if(detail!=null)CoverPanelLayout.bind(this,window,true);
        dialog.show();
        if (!tv && skin == null && Build.VERSION.SDK_INT>=31)
            page.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(dp(8),dp(8),android.graphics.Shader.TileMode.CLAMP));
        if(detail==null){
            sheet.measure(View.MeasureSpec.makeMeasureSpec(dp(width),View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            window.setLayout(dp(width),Math.min(dp(limit),sheet.getMeasuredHeight()));
        }
        close.requestFocusFromTouch();
        if (breathing!=null && resumed) breathing.start();
    }

    @Override public void onBackPressed() {
        if (activeDialog!=null) activeDialog.dismiss();
        else super.onBackPressed();
    }
    @Override protected void onResume() {
        super.onResume(); resumed=true;
        if (breathing!=null) breathing.start();
    }
    @Override protected void onPause() {
        resumed=false;
        if (breathing!=null) breathing.cancel();
        super.onPause();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        for (String key : rows.keySet()) if (rows.get(key).isFocused()) state.putString("focus",key);
        if (showing!=null) { state.putString("focus",showing.key); state.putString("dialog",showing.key); }
        state.putString("saving",pendingSave);
    }
    @Override protected void onDestroy() {
        if (activeDialog!=null) activeDialog.dismiss();
        super.onDestroy();
    }
    private boolean hasHdmiOutput() {
        Display current = getWindowManager().getDefaultDisplay();
        if (current.getDisplayId() != Display.DEFAULT_DISPLAY) return DeviceCapabilities.isHdmi(current);
        if (isInMultiWindowMode()) return false;
        DisplayManager manager = getSystemService(DisplayManager.class);
        if (manager == null) return false;
        // A closed Flip5 also marks its integrated touch cover as a presentation display.
        for (Display display : manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)) {
            if (DeviceCapabilities.isHdmi(display)) return true;
        }
        return false;
    }

    private JSONObject readConfig() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                getAssets().open(DIRECTORY + "config.json"), StandardCharsets.UTF_8))) {
            StringBuilder json = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) json.append(line);
            return new JSONObject(json.toString());
        } catch (IOException | JSONException ignored) {
            return new JSONObject();
        }
    }

    private void registerCode(String key, String name) {
        String file = config.optString(key);
        if (!file.matches("[a-zA-Z0-9_-]+\\.(png|jpg|jpeg|webp)")) return;
        try (InputStream in = getAssets().open(DIRECTORY + file)) {
            if (in.read() != -1) codes.put(key, name);
        } catch (IOException ignored) { /* Omit unconfigured or missing channels. */ }
    }

    private Uri scanUrl(String key) {
        Uri address = url(key);
        if (!BuildConfig.USER_MANAGED_THIRD_PARTY_APPS && address == null && "share".equals(key)) {
            address = url("github");
            if (address == null) address = url("project");
        }
        return address;
    }

    private void chooseDestination() {
        String file = config.optString(selected);
        String extension = file.substring(file.lastIndexOf('.') + 1);
        String mime = "image/" + ("jpg".equals(extension) ? "jpeg" : extension);
        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, "悦伴-" + codes.get(selected) + "赞赏码." + extension);
        pendingSave = selected;
        try {
            startActivityForResult(picker, SAVE_CODE);
        } catch (ActivityNotFoundException e) {
            pendingSave = null;
            toast("设备上没有可用的文件保存器");
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != SAVE_CODE) return;
        String key = pendingSave;
        pendingSave = null;
        if (result != RESULT_OK || data == null || data.getData() == null || !codes.containsKey(key)) return;
        try (InputStream in = getAssets().open(DIRECTORY + config.optString(key));
             OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
            if (out == null) throw new IOException();
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        } catch (IOException | SecurityException e) {
            toast("保存失败，请重新选择位置");
            return;
        }
        toast("二维码已保存");
    }

    private Uri url(String key) {
        Uri uri = Uri.parse(config.optString(key).trim());
        if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null) return uri;
        if ("feedback".equals(key) && "mailto".equalsIgnoreCase(uri.getScheme())
                && !uri.getSchemeSpecificPart().isEmpty()) return uri;
        return null;
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            toast("设备上没有可用的应用");
        }
    }

    private LinearLayout stack() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout.LayoutParams spaced(int width, int height, int top) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.topMargin = dp(top);
        return params;
    }

    private android.graphics.drawable.GradientDrawable shape(int fill, int border, int radius) {
        android.graphics.drawable.GradientDrawable surface = new android.graphics.drawable.GradientDrawable();
        surface.setColor(fill);
        surface.setCornerRadius(dp(radius));
        surface.setStroke(dp(1), border);
        return surface;
    }

    private enum Arrow { BACK, SAVE, PROJECT, SHARE, FEEDBACK, COFFEE, NEXT }

    /** Small line icons in a common 24-unit coordinate space. */
    private static final class Glyph extends android.graphics.drawable.Drawable {
        final Arrow symbol;
        final android.graphics.Paint pen = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        Glyph(Arrow symbol, int color) {
            this.symbol = symbol;
            pen.setStyle(android.graphics.Paint.Style.STROKE);
            pen.setStrokeWidth(1.8f);
            pen.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            pen.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            pen.setColor(color);
        }
        private void line(android.graphics.Canvas c, float... pts) {
            android.graphics.Path p = new android.graphics.Path();
            p.moveTo(pts[0], pts[1]);
            for (int i = 2; i < pts.length; i += 2) p.lineTo(pts[i], pts[i+1]);
            c.drawPath(p, pen);
        }
        @Override public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            c.save();
            c.translate(b.left, b.top);
            c.scale(b.width()/24f, b.height()/24f);
            switch(symbol) {
                case NEXT: line(c,9,5,16,12,9,19); break;
                case BACK: line(c,13,5,6,12,13,19); line(c,6,12,21,12); break;
                case SAVE: line(c,12,3,12,15); line(c,7,10,12,15,17,10);
                    line(c,4,15,4,20,20,20,20,15); break;
                case PROJECT: line(c,3,10,12,3,21,10); line(c,6,9,6,20,18,20,18,9); break;
                case COFFEE:
                    c.drawRoundRect(3,8,16,18,3,3,pen);
                    c.drawArc(13,8,21,14,-90,180,false,pen);
                    line(c,3,21,18,21); line(c,7,5,6.5f,3); line(c,12,5,11.5f,2); break;
                case SHARE: c.drawCircle(5,12,2.5f,pen); c.drawCircle(18,5,2.5f,pen);
                    c.drawCircle(18,19,2.5f,pen); line(c,7,11,15.5f,6); line(c,7,13,15.5f,18); break;
                case FEEDBACK: line(c,4,4,20,4,20,16,10,16,5,20,5,16,4,16,4,4);
                    line(c,8,8,16,8); line(c,8,12,13,12); break;
            }
            c.restore();
        }
        @Override public void setAlpha(int alpha) { pen.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { pen.setColorFilter(filter); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    private void toast(String text) { Toast.makeText(this, text, Toast.LENGTH_SHORT).show(); }
    private int dp(int value) { return cover==null?SettingsUi.dp(this,value):cover.px(value*2); }

}
