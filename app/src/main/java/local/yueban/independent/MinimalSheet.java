package local.yueban.independent;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import static android.widget.LinearLayout.LayoutParams;
import static local.yueban.independent.MinimalPanels.*;

/** Only the header owns the drag. The native list, IME, sliders and buttons keep their gestures. */
final class MinimalSheet {
    final MinimalPanels ui;
    final Dialog dialog;
    private final LinearLayout card;
    private final FrameLayout veil;
    private boolean closing;
    private int pointer=-1;
    private float downX,downY;
    private boolean dragging;
    private final int slop;

    MinimalSheet(MinimalPanels ui,Dialog dialog,CharSequence title,Runnable edit){
        this.ui=ui;this.dialog=dialog;
        HomeActivity a=ui.host;
        slop=ViewConfiguration.get(a).getScaledTouchSlop();
        veil=new FrameLayout(a);
        veil.setBackgroundColor(0x62010611);
        veil.setOnClickListener(v->release(true));
        card=ui.column();
        card.setTag("minimal:sheet");
        card.setClickable(true);
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xfc323c4b,0xff1c2230});
        surface.setCornerRadius(ui.px(19));surface.setStroke(ui.px(.6f),0x24ffffff);
        card.setBackground(surface);card.setClipToOutline(true);
        card.setPadding(ui.px(10),0,ui.px(10),ui.px(6));
        FrameLayout bar=new FrameLayout(a);
        bar.setTag("minimal:handle");
        bar.setOnTouchListener(this::drag);
        View grip=new View(a);grip.setBackground(ui.round(0x66f2f7ff,5));
        FrameLayout.LayoutParams line=new FrameLayout.LayoutParams(ui.px(32),ui.px(3),Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        line.topMargin=ui.px(4);bar.addView(grip,line);
        LinearLayout row=new LinearLayout(a);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView name=ui.label(title,17,WHITE);name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setPadding(ui.px(5),0,ui.px(4),0);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(name,new LayoutParams(0,-2,1));
        if(edit!=null)row.addView(ui.link("编辑",edit),-2,-1);
        TextView close=ui.link("×",()->release(true));
        ui.type(close,24,WHITE);close.setContentDescription("关闭");
        close.setTag("minimal:close");row.addView(close,ui.px(44),-1);
        FrameLayout.LayoutParams rp=new FrameLayout.LayoutParams(-1,-1);
        rp.topMargin=ui.px(5);bar.addView(row,rp);
        card.addView(bar,-1,ui.px(51));
    }
    private boolean drag(View v,MotionEvent e){
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                if(closing)return true;
                pointer=e.getPointerId(0);dragging=false;
                card.animate().cancel();card.setTranslationY(0);card.setAlpha(1);
                downX=e.getRawX();downY=e.getRawY();return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                pointer=-1;release(false);return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if(pointer<0 || pointer!=e.getPointerId(0))return true;
                float dy=e.getRawY()-downY,dx=Math.abs(e.getRawX()-downX);
                if(!dragging&&dy>slop && dy>dx)dragging=true;
                if(dragging)card.setTranslationY(Math.max(0,dy));
                if(e.getActionMasked()==MotionEvent.ACTION_UP){
                    pointer=-1;release(dragging && dy>Math.max(ui.px(38),card.getHeight()*.25f));
                }
                return true;
            default:return true;
        }
    }
    private void release(boolean close){
        if(closing)return;
        closing=close;
        Runnable finish=()->{
            if(close&&dialog.isShowing())dialog.onBackPressed();
            // A non-cancellable dialog must remain reachable.
            if(dialog.isShowing()){card.setTranslationY(0);closing=false;}
        };
        card.animate().cancel();
        if(!ui.motion){finish.run();return;}
        card.animate().translationY(close?card.getHeight()+ui.px(12):0)
                .setDuration(close?158:193).setInterpolator(new DecelerateInterpolator(1.65f))
                .withEndAction(finish).start();
    }
    void install(View content,View buttons){
        HomeActivity a=ui.host;
        Window w=dialog.getWindow();
        RemoteInput.install(w);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setWindowAnimations(0);w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDecorFitsSystemWindows(false);
        w.getDecorView().setPadding(0,0,0,0);
        w.getDecorView().setSystemUiVisibility(a.getWindow().getDecorView().getSystemUiVisibility());
        WindowManager.LayoutParams p=w.getAttributes();
        p.width=-1;p.height=-1;p.gravity=Gravity.TOP|Gravity.START;p.x=p.y=0;
        p.setFitInsetsTypes(0);p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        w.setAttributes(p);
        card.addView(content,new LayoutParams(-1,-2,1));
        if(buttons!=null)card.addView(buttons,-1,-2);
        veil.addView(card,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));
        veil.setOnApplyWindowInsetsListener((v,in)->{
            if(a.isFinishing()||a.isDestroyed())return in;
            Rect screen=a.getWindowManager().getCurrentWindowMetrics().getBounds();
            Rect safe=CoverPanelLayout.insets(a,in,screen.width(),screen.height());
            int bottom=Math.max(safe.bottom,in.getInsets(WindowInsets.Type.ime()).bottom);
            v.setPadding(safe.left+ui.px(8),safe.top+ui.px(5),safe.right+ui.px(8),bottom+ui.px(4));
            return in;
        });
        ViewGroup root=w.findViewById(android.R.id.content);
        if(root==null){dialog.setContentView(veil);}
        else{root.removeAllViews();root.addView(veil,-1,-1);}
        if(ui.motion){
            card.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
                @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){
                    if(b<=t)return;
                    v.removeOnLayoutChangeListener(this);v.setTranslationY((b-t)*.62f);v.setAlpha(.45f);
                    v.animate().translationY(0).alpha(1).setDuration(205).setInterpolator(new DecelerateInterpolator(1.7f)).start();
                }
            });
        }
    }
    private static void detach(View v){
        if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);
    }
    private void style(View v){
        if(v instanceof TextView){
            TextView t=(TextView)v;
            boolean action=t.isClickable()||t instanceof Button;
            ui.type(t,action||t instanceof EditText?15:14,WHITE);
            if(t instanceof EditText){
                t.setHintTextColor(MUTED);t.setMinHeight(ui.px(44));
                t.setBackgroundTintList(ColorStateList.valueOf(BLUE));
            }else if(action){
                t.setMinHeight(ui.px(44));t.setMinWidth(0);
                t.setMinimumWidth(0);t.setMinimumHeight(ui.px(44));
                t.setBackgroundTintList(null);t.setStateListAnimator(null);
                t.setGravity(Gravity.CENTER);t.setBackground(ui.states(0x20eaf0ff,11));
                t.setPadding(ui.px(5),ui.px(6),ui.px(5),ui.px(6));
            }
        }else if(v instanceof SeekBar){
            SeekBar seek=(SeekBar)v;
            seek.setMinimumHeight(ui.px(48));
            seek.setProgressTintList(ColorStateList.valueOf(BLUE));seek.setThumbTintList(ColorStateList.valueOf(WHITE));
        }else if(v instanceof ViewGroup && !(v instanceof AdapterView)){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)style(group.getChildAt(i));
        }
    }
    void custom(View body){
        detach(body);style(body);
        if(body instanceof ScrollView)body.setBackground(null);
        install(body instanceof ScrollView?body:ui.scroller(body),null);
    }
    void alert(AlertDialog d,View custom){
        ListView list=d.getListView();
        TextView msg=d.findViewById(android.R.id.message);
        View content;
        if(list!=null && list.getAdapter()!=null && list.getCount()>0){
            detach(list);list.setBackground(ui.round(0x12ffffff,12));list.setClipToOutline(true);
            list.setSelector(ui.states(0,10));list.setPadding(0,0,0,0);
            list.setDivider(new ColorDrawable(0x18ffffff));list.setDividerHeight(ui.px(.55f));
            // Style platform rows as they are attached. Never replace the adapter or its checked state.
            list.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener(){
                public void onChildViewAdded(View p,View v){styleChoice(v);}
                public void onChildViewRemoved(View p,View v){}
            });
            list.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                for(int i=0;i<list.getChildCount();i++)styleChoice(list.getChildAt(i));
            });
            content=list;
        }else{
            LinearLayout rows=ui.column();
            if(msg!=null&&msg.getVisibility()==View.VISIBLE&&!TextUtils.isEmpty(msg.getText())){
                detach(msg);ui.type(msg,15,WHITE);
                msg.setPadding(ui.px(8),ui.px(5),ui.px(8),ui.px(14));rows.addView(msg,-1,-2);
            }
            if(custom!=null){detach(custom);style(custom);}
            if(custom instanceof ScrollView&&rows.getChildCount()==0)content=custom;
            else{
                if(custom!=null)rows.addView(custom,-1,-2);
                if(list!=null&&rows.getChildCount()==0)rows.addView(ui.label("暂无可选项目",15,MUTED));
                content=ui.scroller(rows);
            }
        }
        LinearLayout footer=new LinearLayout(ui.host);
        for(int which:new int[]{AlertDialog.BUTTON_NEGATIVE,AlertDialog.BUTTON_NEUTRAL,AlertDialog.BUTTON_POSITIVE}){
            Button b=d.getButton(which);
            if(b==null||b.getVisibility()!=View.VISIBLE)continue;
            detach(b);style(b);b.setAllCaps(false);b.setSingleLine(false);b.setMaxLines(2);
            if(which==AlertDialog.BUTTON_POSITIVE)b.setBackground(ui.states(0xff2366ca,11));
            LayoutParams lp=new LayoutParams(0,-2,1);lp.topMargin=ui.px(6);
            if(footer.getChildCount()>0)lp.leftMargin=ui.px(6);
            footer.addView(b,lp);
        }
        install(content,footer.getChildCount()==0?null:footer);
        d.setOnShowListener(ignore->{
            if(list!=null&&list.getCount()>0)SettingsUi.focusContent(d,true);
            else if(custom instanceof EditText)custom.requestFocus();
            else SettingsUi.focusContent(d,false);
        });
    }
    private void styleChoice(View v){
        if(!(v instanceof TextView)||v.getMinimumHeight()==ui.px(46))return;
        TextView t=(TextView)v;
        t.setSingleLine(false);t.setEllipsize(null);t.setMaxLines(Integer.MAX_VALUE);
        t.setMinHeight(ui.px(46));t.setMinimumHeight(ui.px(46));ui.type(t,15,WHITE);
        t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        t.setPadding(ui.px(12),ui.px(7),ui.px(12),ui.px(7));
        if(t instanceof CheckedTextView)((CheckedTextView)t).setCheckMarkTintList(ColorStateList.valueOf(BLUE));
    }
}
