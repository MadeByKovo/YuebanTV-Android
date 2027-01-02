package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

final class GlassMenu {
    static final int FOCUS = 0xDA45566C;
    static final int OUTLINE = 0xE6DBE7F7;

    static final int PANEL_TOP = 0xEC233651;
    static final int PANEL_BOTTOM = 0xF1101725;
    static final int PANEL_EDGE = 0x28BDD4F0;
    static final int PANEL_RADIUS = 24;

    private GlassMenu() {}

    static void styleWindow(Context a, Window window, boolean outlined) {
        styleWindow(a, window, outlined, false);
    }

    static void styleWindow(Context a, Window window, boolean outlined, boolean controlPanel) {
        boolean blur=android.os.Build.VERSION.SDK_INT>=31 && a.getSystemService(WindowManager.class).isCrossWindowBlurEnabled();
        GradientDrawable glass=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            controlPanel ? new int[]{PANEL_TOP, PANEL_BOTTOM}
                    : blur ? new int[]{0x9C202A3A,0xA8151B29} : new int[]{0xC0212A39,0xD0141B27});
        glass.setCornerRadius(dp(a, PANEL_RADIUS));
        if (outlined) glass.setStroke(dp(a, 1), PANEL_EDGE);
        window.setBackgroundDrawable(glass);
        window.setDimAmount(0.20f);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        if (blur) {
            window.getDecorView();
            window.setBackgroundBlurRadius(dp(a, 20));
        }
    }

    static void styleControlWindow(Context context, Window window, AmbientControlGlass.Skin skin) {
        if(skin.desktop!=null){MaterialPopups.window(window,skin.desktop);return;}
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            window.setBackgroundBlurRadius(0);
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.setBlurBehindRadius(0);
            window.setAttributes(attributes);
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        }
        window.setBackgroundDrawable(skin.panel(AmbientControlGlass.dialogRadius(context),
                AmbientControlGlass.Layer.CONTROL));
        window.setDimAmount(0.20f);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
    }

    static void centerPicker(Activity activity, Window window) {
        RemoteInput.install(window);
        AmbientControlGlass.Skin skin = AmbientControlGlass.from(activity);
        if (skin == null) styleWindow(activity, window, true);
        else styleControlWindow(activity, window, skin);
        window.setGravity(android.view.Gravity.CENTER);
        fitDialog(activity, window, true);
    }

    static void fitDialog(Activity activity, Window window, boolean compact) {
        if(CoverPanelLayout.owner(activity)!=null){
            CoverPanelLayout.bind(activity,window,false);
            return;
        }
        android.view.View host = activity.getWindow().getDecorView();
        android.view.View decor = window.getDecorView();
        int systemUi = host.getSystemUiVisibility();
        if ((activity.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_FULLSCREEN) != 0)
            systemUi |= android.view.View.SYSTEM_UI_FLAG_FULLSCREEN;
        decor.setSystemUiVisibility(systemUi);
        class Fit implements android.view.View.OnAttachStateChangeListener,
                android.view.ViewTreeObserver.OnGlobalLayoutListener {
            int lastWidth, lastHeight;
            @Override public void onGlobalLayout() {
                ResponsiveLayout layout = ResponsiveLayout.from(activity);
                int available = Math.max(1, layout.availableWidthPx - dp(activity, 24));
                int height = Math.max(1, layout.availableHeightPx - dp(activity, 16));
                if (lastWidth == available && lastHeight == height) return;
                lastWidth = available;
                lastHeight = height;
                int preferred = dp(activity, compact ? 330 : 460);
                int width = Math.min(available, Math.round(preferred * Math.max(1,layout.fontScale)));
                sizeDialog(window,width,height);
            }
            @Override public void onViewAttachedToWindow(android.view.View v) {
                host.getViewTreeObserver().addOnGlobalLayoutListener(this);
                onGlobalLayout();
            }
            @Override public void onViewDetachedFromWindow(android.view.View v) {
                if (host.getViewTreeObserver().isAlive()) host.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                v.removeOnAttachStateChangeListener(this);
            }
        }
        Fit fit = new Fit();
        decor.addOnAttachStateChangeListener(fit);
        if (decor.isAttachedToWindow()) fit.onViewAttachedToWindow(decor);
        else fit.onGlobalLayout();
    }

    // An update result can change the content height without resizing the host.
    static void refitDialogHeight(Activity activity, Window window) {
        if(CoverPanelLayout.owner(activity)!=null){
            CoverPanelLayout.fit(activity,window,false);
            return;
        }
        int width=window.getAttributes().width;
        if(width<=0)return;
        int limit=Math.max(1,ResponsiveLayout.from(activity).availableHeightPx-dp(activity,16));
        sizeDialog(window,width,limit);
    }

    private static void sizeDialog(Window window,int width,int limit) {
        android.view.View decor=window.getDecorView();
        decor.measure(android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(limit + 1, android.view.View.MeasureSpec.AT_MOST));
        int height=decor.getMeasuredHeight()>limit?limit:WindowManager.LayoutParams.WRAP_CONTENT;
        if(window.getAttributes().width!=width || window.getAttributes().height!=height)
            window.setLayout(width,height);
    }

    static void styleItem(TextView row) {
        styleItem(row, 0x00000000, FOCUS);
    }

    static void styleItem(TextView row, int restingColor, int focusedColor) {
        row.setDefaultFocusHighlightEnabled(false);
        StateListDrawable states=new StateListDrawable();
        for(int state:new int[]{android.R.attr.state_pressed,android.R.attr.state_focused,0}){
            GradientDrawable fill=new GradientDrawable();
            fill.setCornerRadius(dp(row.getContext(), 12));
            fill.setColor(state==0 ? restingColor : state==android.R.attr.state_pressed ? 0xDC53647B : focusedColor);
            if(state!=0)fill.setStroke(dp(row.getContext(), 1),OUTLINE);
            states.addState(state==0?new int[0]:new int[]{state},fill);
        }
        row.setBackground(states);
        row.setTextColor(new android.content.res.ColorStateList(
            new int[][]{{android.R.attr.state_pressed},{android.R.attr.state_focused},{}},
            new int[]{0xFFFFFFFF,0xFFFFFFFF,0xFFDFE5EF}));
    }

    private static int dp(Context context, int value) {
        return Math.round(context.getResources().getDisplayMetrics().density * value);
    }
}
