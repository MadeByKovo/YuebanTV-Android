package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.app.Presentation;
import android.view.*;
import android.widget.*;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import local.yueban.independent.TvDesktop.Action;

/** One instance per opening. The host owns navigation and the current home view. */
final class HomeQuickPanel {
    interface Host {
        FrameLayout currentRoot();
        TextView label(String value,int size);
        TextView backButton(Runnable close);
        void bindEditor(View tile);
        void activate(Action item);
        void shown();
        void release();
        void restore(FrameLayout home,View windowHost);
    }

    private final Activity activity;
    private final Host callbacks;
    private final AmbientStyle posterStyle;
    private final AmbientControlGlass.Skin skin;

    HomeQuickPanel(Activity activity,Host callbacks,AmbientStyle posterStyle,
                   AmbientControlGlass.Skin skin){
        this.activity=activity;
        this.callbacks=callbacks;
        this.posterStyle=posterStyle;
        this.skin=skin;
    }

    private int dp(int value){
        return Math.round(value*activity.getResources().getDisplayMetrics().density);
    }

    static int wideColumns(int count){
        return count>8?5:Math.min(4,count);
    }

    void show(Dialog dialog,CoverTv tv,TvDesktop desktopPrefs,AmbientMotion posterMotion,
              long motionTime,String target){
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        ScrollView panel = new ScrollView(activity);
        panel.setFocusable(false);
        panel.setDefaultFocusHighlightEnabled(false);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = posterStyle == null ? dp(6) : posterStyle.tokens.px(AmbientTokens.QUICK_PADDING);
        content.setPadding(padding, posterStyle == null ? dp(4) : padding, padding, posterStyle == null ? dp(5) : padding);
        panel.addView(content);
        TvSettingsPopup quick=TvSettingsPopup.enabled(activity)?new TvSettingsPopup(activity,dialog.getWindow()):null;
        if(quick!=null)quick.quickPanel(panel,content);
        else if (posterStyle == null) quickHeading(content, "快捷控制");
        else {
            LinearLayout heading = new LinearLayout(activity);
            heading.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = posterStyle.components.text("快捷控制",AmbientTokens.QUICK_TITLE,AmbientTokens.TITLE_WEIGHT,skin.ink);
            heading.addView(label,new LinearLayout.LayoutParams(0,-2,1));
            TextView back = callbacks.backButton(dialog::onBackPressed);
            skin.control(back, posterStyle.tokens.px(AmbientTokens.CARD_RADIUS));
            back.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,posterStyle.tokens.font(AmbientTokens.QUICK_ACTION));
            heading.addView(back);
            content.addView(heading);
        }
        List<Action> actions=desktopPrefs.controls();
        int columns=quick==null?2:wideColumns(actions.size());
        Map<Action,View> buttons=new EnumMap<>(Action.class);
        LinearLayout row=null;
        for(int i=0;i<actions.size();i++){
            Action item=actions.get(i);
            if(i%columns==0)row=quickRow(content);
            View button=quickTile(row,item.label,i%columns==0 && i==actions.size()-1,
                    iconFor(item),dialog,()->callbacks.activate(item),quick,controlSymbol(item));
            callbacks.bindEditor(button);
            buttons.put(item,button);
        }
        if(quick!=null && actions.size()%columns!=0){
            for(int i=actions.size()%columns;i<columns;i++)row.addView(new Space(activity),quick.quickSize());
        }
        View first=buttons.get(actions.get(0));
        View settingsTile=buttons.get(Action.SETTINGS);
        View pairTile=buttons.getOrDefault(Action.PAIR,settingsTile);
        dialog.setContentView(panel);
        android.view.Window window = dialog.getWindow();
        RemoteInput.install(window);
        if(quick==null){
            if (skin == null) GlassMenu.styleWindow(activity, window, true, true);
            else GlassMenu.styleControlWindow(activity, window, skin);
        }
        View host=(tv==null?activity.getWindow():tv.getWindow()).getDecorView();
        window.getDecorView().setSystemUiVisibility(host.getSystemUiVisibility());
        window.setWindowAnimations(motionTime == 0 || posterStyle != null ? 0 : R.style.QuickPanelMotion);
        window.setGravity(quick==null?Gravity.RIGHT | Gravity.TOP:Gravity.CENTER);
        Runnable fit = () -> fitWindow(window,content,quick,columns);
        View.OnLayoutChangeListener resize = (v,l,t,r,b,ol,ot,or,ob) -> {
            if(r>l && b>t && dialog.isShowing()) {
                fit.run();
                v.removeCallbacks(fit);
                v.postOnAnimation(fit);
            }
        };
        host.addOnLayoutChangeListener(resize);
        fit.run();
        dialog.setCanceledOnTouchOutside(true);
        AmbientMotion quickMotion = quick==null?posterMotion:null;
        if (quickMotion != null && !quickMotion.instant()) {
            int shift = posterStyle.tokens.px(AmbientTokens.SIDE_SHIFT);
            dialog.setOnKeyListener((d,key,event) -> {
                if (key != KeyEvent.KEYCODE_BACK) return false;
                if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) {
                    quickMotion.shift(content,true,content.getTranslationX(),shift,AmbientTokens.Motion.LAYER_OUT.ms,dialog::dismiss);
                }
                return true;
            });
        }
        // Direct phone keys bypass Android's normal exit from touch mode.
        // Keep tap/long-press handling on the original tiles.
        if(quick!=null && tv==null)dialog.setOnKeyListener((d,key,event)->{
            if(event.getAction()==KeyEvent.ACTION_DOWN && key>=KeyEvent.KEYCODE_DPAD_UP
                    && key<=KeyEvent.KEYCODE_DPAD_RIGHT && panel.isInTouchMode()){
                View current=panel.findFocus();
                if(current!=null)current.requestFocusFromTouch();
            }
            return false;
        });
        FrameLayout quickHome=callbacks.currentRoot();
        dialog.setOnDismissListener(d -> {
            callbacks.release();
            host.removeOnLayoutChangeListener(resize);
            host.removeCallbacks(fit);
            callbacks.restore(quickHome,host);
        });
        if(target==null){
            first.setFocusedByDefault(true);
            first.setFocusableInTouchMode(true);
            first.requestFocus();
        }
        try{dialog.show();}
        catch(WindowManager.InvalidDisplayException | WindowManager.BadTokenException unavailable){
            if(tv==null)throw unavailable;
            host.removeOnLayoutChangeListener(resize);
            host.removeCallbacks(fit);
            tv.dismissQuick();
            return;
        }
        callbacks.shown();
        if (quickMotion != null) quickMotion.shift(content,true,posterStyle.tokens.px(AmbientTokens.SIDE_SHIFT),0,
                AmbientTokens.Motion.LAYER_IN.ms,null);
        if (target!=null){
            View restore="pair".equals(target)?pairTile:settingsTile;
            restore.setFocusableInTouchMode(true);
            restore.requestFocus();
            panel.post(()->{
                if (dialog.isShowing() && panel.findFocus()==null)restore.requestFocus();
                if(dialog.isShowing() && restore.hasFocus())
                    restore.requestRectangleOnScreen(new android.graphics.Rect(0,0,restore.getWidth(),restore.getHeight()),true);
            });
        } else if (!panel.isInTouchMode()) first.requestFocus();

    }

    private void fitWindow(Window window,LinearLayout content,TvSettingsPopup quick,int columns){
        if(quick!=null){quick.fitQuick(window,columns);return;}
        ResponsiveLayout layout = ResponsiveLayout.from(activity);
        int desiredWidth = posterStyle == null ? dp(300) : Math.max(dp(300), posterStyle.tokens.px(AmbientTokens.QUICK_WIDTH));
        int width = Math.max(1, Math.min(layout.availableWidthPx - dp(16), desiredWidth));
        int height = Math.max(1, layout.availableHeightPx - dp(16));
        int top = Math.max(dp(8), Math.min(window.getAttributes().y, height - dp(144)));
        View anchor = callbacks.currentRoot().findViewWithTag("nav:settings");
        if (anchor != null && anchor.isShown() && anchor.getHeight() > 0) {
            int[] position = new int[2];
            anchor.getLocationInWindow(position);
            int below = position[1] + anchor.getHeight() + dp(4);
            top = height - below >= dp(144) ? below : dp(8);
        }
        content.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        android.view.WindowManager.LayoutParams params = window.getAttributes();
        params.width = width;
        params.height = Math.max(1, Math.min(height - top, content.getMeasuredHeight()));
        params.x = dp(8);
        params.y = top;
        window.setAttributes(params);
    }

    private static int iconFor(Action item){
        switch(item){
            case WIFI: return android.R.drawable.ic_menu_share;
            case BT: return android.R.drawable.stat_sys_data_bluetooth;
            case SOUND: return android.R.drawable.ic_lock_silent_mode_off;
            case WALL: return android.R.drawable.ic_menu_gallery;
            case PAIR: return android.R.drawable.ic_menu_camera;
            case HOME: case SYSTEM: return android.R.drawable.ic_menu_preferences;
            case ORGANIZE: return android.R.drawable.ic_menu_edit;
            case VOLUME: return android.R.drawable.ic_lock_silent_mode_off;
            case DIRECTION: return android.R.drawable.ic_menu_always_landscape_portrait;
            case MIRROR: return android.R.drawable.ic_menu_slideshow;
            case SUPPORT: return android.R.drawable.btn_star_big_off;
            case ABOUT: return android.R.drawable.ic_menu_info_details;
            case APPEARANCE: case STORAGE: case CONNECTIONS: case SETTINGS: return android.R.drawable.ic_menu_manage;
            default: throw new AssertionError(item);
        }
    }

    private void quickHeading(LinearLayout content, String label) {
        TextView heading=callbacks.label(label,14);
        if (posterStyle != null) heading.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,posterStyle.tokens.font(AmbientTokens.CAPTION));
        heading.setTextColor(skin==null?0xFFBACADC:skin.muted);
        heading.setPadding(dp(6),dp(4),0,dp(4));
        content.addView(heading);
    }

    private LinearLayout quickRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(activity);
        parent.addView(row);
        return row;
    }

    private android.graphics.drawable.Drawable quickIcon(int iconId,TextView tile){
            android.graphics.drawable.Drawable icon=activity.getDrawable(iconId).mutate();
            icon.setTintList(tile.getTextColors());
            return icon;
    }

    static String controlSymbol(Action action){
        switch(action){
            case WIFI:return "network";
            case BT:return "bluetooth";
            case SOUND:return "audio";
            case WALL:return "wallpaper";
            case PAIR:return "qr";
            case HOME:return "home";
            case SETTINGS:return "settings";
            case SYSTEM:return "system";
            case ORGANIZE:return "quick";
            case CONNECTIONS:return "remote";
            case VOLUME:return "audio";
            case APPEARANCE:return "wallpaper";
            case MIRROR: case DIRECTION:return "display";
            case STORAGE:return "system";
            case ABOUT: case SUPPORT:return "info";
            default:throw new AssertionError(action);
        }
    }
    private TextView quickTile(LinearLayout parent, String label, boolean wide, int iconId,
                           android.app.Dialog dialog, Runnable action,TvSettingsPopup quick,String symbol) {
        TextView tile = callbacks.label(label, wide ? 14 : 13);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setPadding(dp(6), dp(3), dp(6), dp(3));
        tile.setFocusable(true);
        // The cover touch pad can leave the TV in touch mode between keys.
        if(dialog instanceof Presentation)CoverTv.keepFocus(tile);
        if(quick!=null){
            quick.quickTile(tile,symbol,dialog instanceof Presentation);
            tile.setOnClickListener(v->{
                dialog.dismiss();
                action.run();
            });
            parent.addView(tile,quick.quickSize());
            return tile;
        }
        if (posterStyle != null) {
            skin.control(tile, posterStyle.tokens.px(AmbientTokens.CARD_RADIUS));
            tile.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,posterStyle.tokens.font(AmbientTokens.QUICK_ACTION));
        } else GlassMenu.styleItem(tile, wide ? 0x553E5065 : 0x124A5668, GlassMenu.FOCUS);
        if (iconId != 0) {
            android.graphics.drawable.Drawable icon=quickIcon(iconId,tile);
            int size=dp(15);
            icon.setBounds(0,0,size,size);
            tile.setCompoundDrawablesRelative(icon, null, null, null);
            tile.setCompoundDrawablePadding(dp(5));
        }
        tile.setOnClickListener(v -> { dialog.dismiss(); action.run(); });
        tile.setMinHeight(posterStyle==null?dp(MonitorLayout.enabled(activity) ? 36 : 48):posterStyle.tokens.px(AmbientTokens.QUICK_ROW));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(wide ? -1 : 0, -2, wide ? 0 : 1);
        lp.setMargins(dp(2), dp(1), dp(2), dp(1));
        parent.addView(tile, lp);
        return tile;
    }
}
