package local.yueban.independent;

import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.List;
import java.util.function.Consumer;
import local.yueban.independent.TvDesktop.Action;
import static android.widget.LinearLayout.LayoutParams;

/** Physical-cover units, independent of the user's display zoom and of the TV layout. */
final class MinimalPanels {
    static final int WHITE=0xfff7faff, MUTED=0xffbccbdf, BLUE=0xffb6daff, INK=0xff152337;
    final HomeActivity host;
    final float unit,fontScale;
    final boolean motion;
    MinimalPanels(HomeActivity a) {
        host=a;
        Rect safe=CoverPanelLayout.bounds(a);
        unit=Math.max(1,Math.min(safe.width()/374f,safe.height()/236f));
        fontScale=Math.max(.94f,Math.min(1.18f,a.getResources().getConfiguration().fontScale));
        motion=!new HomeStore(a).reduceMotion() && android.animation.ValueAnimator.areAnimatorsEnabled();
    }
    int px(float n){return Math.max(1,Math.round(n*unit));}
    GradientDrawable round(int color,int radius){return TvSettingsScene.round(color,px(radius));}
    StateListDrawable states(int base,int radius){
        StateListDrawable bg=new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},round(0x50e7f1ff,radius));
        bg.addState(new int[]{android.R.attr.state_selected},round(0xff3164a8,radius));
        GradientDrawable focus=round(0xff305279,radius);
        focus.setStroke(px(1.5f),WHITE);
        bg.addState(new int[]{android.R.attr.state_focused},focus);
        bg.addState(new int[0],round(base,radius));
        return bg;
    }
    void type(TextView t,float size,int ink){
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size*fontScale));
        t.setIncludeFontPadding(false);
        t.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{0x89bac7d9,ink}));
    }
    TextView label(CharSequence name,float size,int ink){
        TextView t=new TextView(host);t.setText(name);type(t,size,ink);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    LinearLayout column(){
        LinearLayout l=new LinearLayout(host);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    TextView link(String title,Runnable onTap){
        TextView t=label(title,15,BLUE);t.setGravity(Gravity.CENTER);
        t.setMinWidth(px(44));t.setMinHeight(px(44));t.setSingleLine();
        t.setFocusable(true);t.setDefaultFocusHighlightEnabled(false);
        t.setBackground(states(0,10));t.setOnClickListener(v->onTap.run());
        return t;
    }
    void detailHeader(LinearLayout parent,String title,Runnable back,Runnable wizard){
        FrameLayout bar=new FrameLayout(host);
        TextView prev=link("‹  返回",back);
        prev.setTag("button:‹ 返回");prev.setContentDescription("返回");prev.setGravity(Gravity.CENTER_VERTICAL);
        prev.setPadding(px(3),0,px(8),0);
        bar.addView(prev,new FrameLayout.LayoutParams(-2,-1,Gravity.START));
        int reserve=px(wizard==null?66:80);
        TextView name=label(title,17,WHITE);name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setSingleLine();name.setEllipsize(TextUtils.TruncateAt.END);name.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams titleBox=new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER);
        titleBox.setMargins(reserve,0,reserve,0);bar.addView(name,titleBox);
        if(wizard!=null){
            TextView start=link("设置向导",wizard);type(start,14,BLUE);
            start.setTag("setting:setup-wizard");
            bar.addView(start,new FrameLayout.LayoutParams(-2,-1,Gravity.END));
        }
        parent.addView(bar,-1,px(48));
    }
    void detailPage(LinearLayout page){
        page.setTag("minimal:detail");
        page.setPadding(px(12),0,px(12),px(5));
        page.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff102038,0xff17273c,0xff0b1221}));
    }
    void detailRows(LinearLayout rows){
        rows.setPadding(0,px(2),0,px(8));
        for(int i=0;i<rows.getChildCount();i++){
            View item=rows.getChildAt(i);
            if(!(item instanceof TextView)||item instanceof EditText)continue;
            TextView t=(TextView)item;
            boolean active=t.isClickable()||t.isFocusable();
            type(t,active?15:13,active?WHITE:MUTED);
            t.setPadding(px(12),px(8),px(12),px(8));
            if(active){
                t.setBackground(states(0x18d5e7ff,12));t.setLineSpacing(px(2),1);
                t.setMinimumHeight(px(46));t.setMinHeight(px(46));
                t.setGravity(Gravity.CENTER_VERTICAL);
            }
            ((LayoutParams)t.getLayoutParams()).bottomMargin=px(4);
        }
    }
    ScrollView scroller(View content){
        ScrollView scroll=new ScrollView(host);scroll.setFocusable(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.setVerticalScrollBarEnabled(false);scroll.addView(content,-1,-2);
        return scroll;
    }
    /** Shared 5-column grid for quick actions and the reorder page. */
    void grid(LinearLayout parent,List<Action> items,Consumer<Action> action,Consumer<Action> hold){
        LinearLayout row=null;
        int cols=HomeQuickPanel.wideColumns(items.size());
        for(int i=0;i<items.size();i++){
            if(i%cols==0){
                row=new LinearLayout(host);row.setBaselineAligned(false);
                parent.addView(row,-1,-2);
            }
            Action item=items.get(i);
            LinearLayout tile=column();tile.setGravity(Gravity.CENTER);
            tile.setFocusable(true);tile.setDefaultFocusHighlightEnabled(false);
            tile.setBackground(states(0x26edf4ff,11));tile.setContentDescription(item.label);
            tile.setTag("row:"+item.label);tile.setMinimumHeight(px(70));
            tile.setPadding(0,px(5),0,px(5));
            ImageView icon=new ImageView(host);
            icon.setImageDrawable(TvSettingsScene.glyph(HomeQuickPanel.controlSymbol(item),WHITE));
            tile.addView(icon,px(22),px(22));
            TextView name=label(item==Action.PAIR?"手机扫码\n遥控":item.label,11.6f,WHITE);
            name.setGravity(Gravity.CENTER);name.setMinLines(2);name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LayoutParams text=new LayoutParams(-1,-2);text.topMargin=px(5);tile.addView(name,text);
            tile.setOnClickListener(v->action.accept(item));
            tile.setOnLongClickListener(v->{hold.accept(item);return true;});
            tile.setOnKeyListener((v,key,event)->{
                if(event.getAction()!=KeyEvent.ACTION_DOWN||!event.isLongPress()
                        ||(key!=KeyEvent.KEYCODE_DPAD_CENTER && key!=KeyEvent.KEYCODE_ENTER
                        && key!=KeyEvent.KEYCODE_NUMPAD_ENTER))return false;
                v.cancelLongPress();v.setPressed(false);return v.performLongClick();
            });
            LayoutParams lp=new LayoutParams(0,-2,1);
            lp.setMargins(i%cols==0?0:px(6),0,0,px(6));row.addView(tile,lp);
        }
        for(int j=items.size()%cols;j>0 && j<cols;j++){
            LayoutParams lp=new LayoutParams(0,0,1);lp.leftMargin=px(6);row.addView(new Space(host),lp);
        }
    }
    void quick(Dialog dialog,List<Action> items,String target,Consumer<Action> action,Runnable edit){
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        RemoteInput.install(dialog.getWindow());
        LinearLayout content=column();content.setTag("minimal:quick");
        Runnable editor=()->{dialog.dismiss();edit.run();};
        grid(content,items,item->{
            // Keep the originating controls for transient system audio changes.
            if(item!=Action.VOLUME && item!=Action.SOUND)dialog.dismiss();
            action.accept(item);
        },item->editor.run());
        new MinimalSheet(this,dialog,"快捷控制",editor).install(scroller(content),null);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();
        Action focus="pair".equals(target)?Action.PAIR:"settings".equals(target)?Action.SETTINGS:items.get(0);
        View first=content.findViewWithTag("row:"+focus.label);
        if(first==null)first=content.findViewWithTag("row:"+Action.SETTINGS.label);
        if(first!=null && !content.isInTouchMode())first.requestFocus();
    }
}
