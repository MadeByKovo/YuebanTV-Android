package local.yueban.independent;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

/** Visual treatment for dialogs launched inside the Material desktop. */
final class MaterialPopups {
    private MaterialPopups() {}
    static MaterialStyle current(Context context){
        while(context instanceof android.content.ContextWrapper){
            if(context instanceof HomeActivity)return ((HomeActivity)context).activeMaterialPalette();
            if(context instanceof PosterSettingsActivity){
                AmbientControlGlass.Skin controls=((PosterSettingsActivity)context).controlGlass();
                return controls==null?null:controls.desktop;
            }
            Context base=((android.content.ContextWrapper)context).getBaseContext();
            if(base==context)break;
            context=base;
        }
        return null;
    }

    static int size(Context context,int compact,int large){
        android.app.Activity cover=CoverPanelLayout.owner(context);
        if(cover!=null)return CoverPanelLayout.px(cover,Math.max(1,Math.round(compact*1.65f)));
        MaterialTv tv=MaterialTv.read(context);
        android.util.DisplayMetrics metrics=context.getResources().getDisplayMetrics();
        float unit=Math.min(metrics.widthPixels/1280f,metrics.heightPixels/720f);
        if(metrics.heightPixels>metrics.widthPixels)return SettingsUi.dp(context,compact);
        return Math.max(1,Math.round(tv.dim(compact,large)*unit));
    }

    static void type(TextView text,int compact,int large){

        android.app.Activity cover=CoverPanelLayout.owner(text.getContext());
        if(cover!=null){
            CoverPanelLayout.type(cover,text,Math.max(26,Math.min(34,Math.round(compact*1.65f))));
            return;
        }
        text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,size(text.getContext(),compact,large));
    }

    private static GradientDrawable surface(Context context,int color,int outline){
        return surface(color,outline,size(context,MaterialStyle.RADIUS,MaterialStyle.RADIUS),size(context,2,3));
    }
    private static GradientDrawable surface(int color,int outline,int radius,int width){
        GradientDrawable result=new GradientDrawable();
        result.setCornerRadius(radius);
        result.setColor(color);
        if(outline!=0)result.setStroke(width,outline);
        return result;
    }

    static void window(Window window,MaterialStyle palette){
        if(android.os.Build.VERSION.SDK_INT>=30){
            Context owner=window.getContext();
            while(owner instanceof android.content.ContextWrapper && !(owner instanceof android.app.Activity)){
                Context next=((android.content.ContextWrapper)owner).getBaseContext();
                if(next==owner)break;
                owner=next;
            }
            if(owner instanceof android.app.Activity && MonitorLayout.materialHdmi((android.app.Activity)owner)){
                WindowManager.LayoutParams params=window.getAttributes();
                params.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                window.setAttributes(params);
            }
        }
        if(android.os.Build.VERSION.SDK_INT>=31){
            window.setBackgroundBlurRadius(0);
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
        }
        window.setBackgroundDrawable(surface(window.getContext(),palette.panel,palette.divider));
        window.setDimAmount(.24f);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setElevation(0f);
        window.getDecorView().setClipToOutline(true);
    }

    static StateListDrawable states(Context context,MaterialStyle palette,int normal){
        return states(palette,normal,size(context,MaterialStyle.RADIUS,MaterialStyle.RADIUS),size(context,2,3));
    }
    static StateListDrawable states(MaterialStyle palette,int normal,int radius,int width){
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},surface(normal,0,radius,width));
        for(int state:new int[]{android.R.attr.state_pressed,android.R.attr.state_focused,android.R.attr.state_selected}){
            states.addState(new int[]{state},surface(palette.focus,palette.stroke,radius,width));
        }
        states.addState(new int[]{},surface(normal,0,radius,width));
        return states;
    }

    static void item(TextView item,MaterialStyle palette){
        item.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},
                new int[]{palette.secondary,palette.text}));
        item.setBackgroundTintList(null);
        item.setBackground(states(item.getContext(),palette,palette.card));
        item.setStateListAnimator(null);
        item.setDefaultFocusHighlightEnabled(false);
        item.setElevation(0);
    }

    static void detailHeader(android.widget.LinearLayout host, TextView back, TextView title){
        Context c=host.getContext();
        android.widget.LinearLayout row=new android.widget.LinearLayout(c);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(0,0,0,size(c,12,16));
        back.setGravity(android.view.Gravity.CENTER);
        back.setPadding(size(c,14,18),0,size(c,14,18),0);
        back.setMinHeight(size(c,44,52));
        type(back,16,18);
        android.app.Activity cover=CoverPanelLayout.owner(c);
        if(cover!=null){
            CoverPanelLayout.action(cover,back,28);
            row.setPadding(0,0,0,CoverPanelLayout.px(cover,8));
        }
        row.addView(back,new android.widget.LinearLayout.LayoutParams(-2,-2));
        title.setTextColor(current(c).text);
        type(title,24,28);
        title.setPadding(size(c,16,20),0,0,0);
        row.addView(title,new android.widget.LinearLayout.LayoutParams(0,-2,1));
        host.addView(row,new android.widget.LinearLayout.LayoutParams(-1,-2));
    }

    static void addControl(android.widget.LinearLayout host,View row){
        android.widget.LinearLayout.LayoutParams lp=new android.widget.LinearLayout.LayoutParams(-1,-2);
        if(host.getChildCount()>0)lp.topMargin=size(host.getContext(),8,10);
        host.addView(row,lp);
    }

    static void content(View view,MaterialStyle palette){
        if(view instanceof Button){
            Button button=(Button)view;
            item(button,palette);
            if(button instanceof android.widget.CompoundButton){
                android.widget.CompoundButton check=(android.widget.CompoundButton)button;
                ColorStateList accent=ColorStateList.valueOf(palette.stroke);
                if(check instanceof android.widget.Switch){
                    android.widget.Switch toggle=(android.widget.Switch)check;
                    toggle.setThumbTintList(accent);
                    toggle.setTrackTintList(ColorStateList.valueOf(palette.divider));
                }else check.setButtonTintList(accent);
            }
            button.setAllCaps(false);
            type(button,16,21);
            button.setMinHeight(size(button.getContext(),48,56));
        }else if(view instanceof TextView){
            TextView text=(TextView)view;
            text.setTextColor(palette.text);
            if(!(text instanceof EditText)){
                boolean title=text.getId()==text.getResources().getIdentifier("alertTitle","id","android");
                type(text,title?20:16,title?27:21);
            }
            if(text instanceof EditText){
                text.setHintTextColor(palette.secondary);
                text.setBackgroundTintList(ColorStateList.valueOf(palette.stroke));
            }
            if(text instanceof CheckedTextView)((CheckedTextView)text).setCheckMarkTintList(ColorStateList.valueOf(palette.stroke));
        }else if(view instanceof android.widget.ProgressBar && !(view instanceof SeekBar)){
            android.widget.ProgressBar bar=(android.widget.ProgressBar)view;
            bar.setProgressTintList(ColorStateList.valueOf(palette.stroke));
            bar.setIndeterminateTintList(ColorStateList.valueOf(palette.stroke));
        }else if(view instanceof SeekBar){
            SeekBar seek=(SeekBar)view;
            ColorStateList accent=ColorStateList.valueOf(palette.stroke);
            seek.setThumbTintList(accent);
            seek.setProgressTintList(accent);
        }
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)content(group.getChildAt(i),palette);
        }
    }

    static void alert(AlertDialog dialog,MaterialStyle palette){
        window(dialog.getWindow(),palette);
        content(dialog.getWindow().getDecorView(),palette);
        ListView list=dialog.getListView();
        if(list==null)return;
        list.setSelector(states(list.getContext(),palette,android.graphics.Color.TRANSPARENT));
        list.setDivider(new android.graphics.drawable.ColorDrawable(palette.divider));
        list.setDividerHeight(SettingsUi.dp(list.getContext(),1));
        // ListView recycles and attaches choice rows after the dialog is inflated.
        list.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener(){
            @Override public void onChildViewAdded(View parent,View child){content(child,palette);}
            @Override public void onChildViewRemoved(View parent,View child){}
        });
    }
}
