package local.yueban.independent;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Short settings share a focus scope. Only the current row and its preview change. */
final class TvSettingsSheet extends Dialog {
    private final LinearLayout body;
    private final TvSettingsScene scene;
    private static boolean wide(Activity host){
        return host instanceof HomeActivity && ((HomeActivity)host).wideSettings();
    }
    private final ArrayList<Runnable> observers=new ArrayList<>();
    private final float unit;
    private final int width,height;
    private boolean changed;
    private final LinearLayout frame;
    private final TextView footer;
    private Runnable after;
    private final int ink=0xfff6faff, muted=0xffbbd0e3, dark=0xff102337;
    TvSettingsSheet(Activity host,String title){
        super(host,wide(host)?android.R.style.Theme_Material_NoActionBar_Fullscreen:android.R.style.Theme_Material_Dialog_NoActionBar);
        Window w=getWindow();
        RemoteInput.install(w);
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setDimAmount(.56f);
        View decor=host.getWindow().getDecorView();
        android.util.DisplayMetrics dm=host.getResources().getDisplayMetrics();
        width=decor.getWidth()>0?decor.getWidth():dm.widthPixels;
        height=decor.getHeight()>0?decor.getHeight():dm.heightPixels;
        unit=Math.min(width/1040f,height/650f);
        frame=column();
        if(wide(host)){
            TvSettingsPopup.fullscreen(host,w);
            boolean appearance=title.equals("磨砂与动效")||title.equals("桌面宠物");
            scene=new TvSettingsScene(host,frame,appearance?"壁纸与外观":"首页与应用",this::dismiss);
            scene.heading(title);
            body=scene.scroll();footer=scene.description;
            scene.show(appearance?1:0,"",title,"左右调整，按确定切换，返回完成。");
            setContentView(frame);
            return;
        }
        scene=null;
        frame.setPadding(px(26),px(22),px(26),px(18));
        frame.setBackground(round(0xff16293c,28));
        frame.addView(label(title,29,ink),-1,px(52));
        ScrollView scroller=new ScrollView(host);
        scroller.setVerticalScrollBarEnabled(true);
        body=column();scroller.addView(body);
        frame.addView(scroller,new LinearLayout.LayoutParams(-1,-2,1));
        footer=label("上下选择　左右调整　确定切换　返回完成",17,muted);
        frame.addView(footer,-1,px(44));
        setContentView(frame);
        setCanceledOnTouchOutside(true);
    }
    private LinearLayout column(){
        LinearLayout box=new LinearLayout(getContext());box.setOrientation(LinearLayout.VERTICAL);return box;
    }
    private int px(int n){return Math.max(1,Math.round(n*unit));}
    private GradientDrawable round(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(px(radius));return d;
    }
    private TextView label(String text,int size,int color){
        TextView t=new TextView(getContext());t.setText(text);t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    void preview(TvDesktop prefs){
        LinearLayout strip;
        if(scene!=null){
            strip=scene.dock;
        }else{strip=new LinearLayout(getContext());strip.setGravity(Gravity.CENTER);body.addView(strip,-1,px(90));}
        int[] colors={0xff3479bc,0xffae623a,0xff148176,0xff7851b8,0xff267790,0xffae4d78,0xff45814c,0xff596c83};
        observers.add(()->{
            strip.removeAllViews();
            int n=prefs.count(),s=prefs.shape(),size=scene==null?Math.min(76,490/n):Math.min(50,303/n);
            for(int i=0;i<n;i++){
                TextView tile=label(scene==null?""+(i+1):"",20,ink);tile.setGravity(Gravity.CENTER);
                tile.setBackground(round(scene!=null && s==0?0x6effffff:colors[i],s==2?50:10));

                int h=s==0?size*2/3:size;
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(px(size),px(h));
                lp.setMargins(px(4),0,px(4),0);strip.addView(tile,lp);
            }
        });
    }
    void order(java.util.List<String> titles,int from,int step,IntConsumer save){
        int[] at={Math.max(0,Math.min(titles.size()-1,from+step))};
        footer.setText("左右预览　确定保存　返回取消");
        adjust("目标位置",()->"第 "+(at[0]+1)+" 位",delta->{
            if(delta==0){
                int distance=at[0]-from;
                if(distance!=0)after=()->save.accept(distance);
                dismiss();
            }else at[0]=Math.max(0,Math.min(titles.size()-1,at[0]+delta));
        },()->true);
        hint(()->{
            ArrayList<String> copy=new ArrayList<>(titles);
            copy.add(at[0],"【"+copy.remove(from)+"】");
            int start=Math.max(0,at[0]-2),end=Math.min(copy.size(),at[0]+3);
            return (start>0?"…  ":"")+android.text.TextUtils.join("   ›   ",copy.subList(start,end))+(end<copy.size()?"  …":"");
        });
    }
    void choice(String text,String[] values,IntSupplier read,IntConsumer write){
        adjust(text,()->values[read.getAsInt()],delta->write.accept(Math.floorMod(read.getAsInt()+(delta==0?1:delta),values.length)),()->true);
    }
    void adjust(String text,Supplier<String> read,IntConsumer change,BooleanSupplier enabled){
        row(text,()->enabled.getAsBoolean()?"‹   "+read.get()+"   ›":read.get(),change,enabled);
    }
    void toggle(String text,BooleanSupplier read,Consumer<Boolean> write){
        row(text,()->read.getAsBoolean()?"●  开启":"○  关闭",delta->write.accept(delta==0?!read.getAsBoolean():delta>0),()->true);
    }
    void nestedPopup(String text,Runnable open){
        if(scene==null){action(text,open);return;}
        row(text,()->"›",delta->{if(delta==0)open.run();},()->true);
    }
    void action(String text,Runnable action){
        row(text,()->"›",delta->{if(delta==0){after=action;dismiss();}},()->true);
    }
    void hint(Supplier<String> read){
        if(scene!=null){observers.add(()->footer.setText(read.get()));return;}
        TextView t=label("",18,muted);t.setPadding(px(6),px(8),0,px(8));
        body.addView(t);observers.add(()->t.setText(read.get()));
    }
    void visibleWhen(BooleanSupplier visible){
        View v=body.getChildAt(body.getChildCount()-1);
        observers.add(()->v.setVisibility(visible.getAsBoolean()?View.VISIBLE:View.GONE));
    }
    private void row(String name,Supplier<String> read,IntConsumer change,BooleanSupplier enabled){
        LinearLayout row=scene==null?new LinearLayout(getContext()):scene.row(name,"",-1,false);
        row.setTag("sheet:"+name);row.setFocusable(true);
        TextView title,value;
        if(scene!=null){
            title=(TextView)row.getChildAt(0);value=(TextView)row.getChildAt(1);
            scene.append(body,row,false);
        }else{
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(px(19),px(10),px(19),px(10));row.setMinimumHeight(px(66));
            title=label(name,23,ink);value=label("",22,muted);
            value.setMaxWidth(px(275));row.addView(title,new LinearLayout.LayoutParams(0,-2,1));row.addView(value);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
            lp.setMargins(0,px(4),0,px(4));body.addView(row,lp);
        }
        Runnable style=()->{
            boolean on=row.isFocused();
            if(scene!=null){
                scene.paint(row,on);
                if(on)scene.caption.setText(name);
                return;
            }
            row.setBackground(round(on?0xffe6f2ff:0xff22394f,15));
            title.setTextColor(on?dark:ink);value.setTextColor(on?dark:muted);
        };
        row.setOnFocusChangeListener((v,on)->style.run());
        observers.add(()->{
            boolean active=enabled.getAsBoolean();
            row.setEnabled(active);row.setFocusable(active);row.setAlpha(active?1:.58f);
            value.setText(read.get());style.run();
        });
        IntConsumer apply=delta->{
            if(!enabled.getAsBoolean())return;
            change.accept(delta);
            if(isShowing()){changed=true;refresh();resize();}
        };
        row.setOnClickListener(v->{
            if(scene!=null && !v.hasFocus())v.requestFocusFromTouch();
            apply.accept(0);
        });
        row.setOnKeyListener((v,k,e)->{
            int code=RemoteKeys.normalize(k,false);
            if(code!=KeyEvent.KEYCODE_DPAD_LEFT && code!=KeyEvent.KEYCODE_DPAD_RIGHT)return false;
            if(e.getAction()==KeyEvent.ACTION_DOWN && e.getRepeatCount()==0)apply.accept(code==KeyEvent.KEYCODE_DPAD_LEFT?-1:1);
            return true;
        });
    }
    private void refresh(){for(Runnable observer:observers)observer.run();}
    void open(Consumer<Boolean> close){
        refresh();
        setOnDismissListener(d->{close.accept(changed);if(after!=null)after.run();});
        Window w=getWindow();
        if(scene==null){
        w.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        WindowManager.LayoutParams params=w.getAttributes();params.x=Math.round(width*.045f);w.setAttributes(params);
        resize();
        }else{
            scene.finish(body);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,WindowManager.LayoutParams.MATCH_PARENT);
        }
        View initial=null;
        for(int i=0;i<body.getChildCount();i++){
            View v=body.getChildAt(i);
            if(v.isFocusable() && v.isEnabled() && v.getVisibility()==View.VISIBLE){initial=v;break;}
        }
        if(scene!=null && initial!=null){
            initial.setFocusableInTouchMode(true);
            initial.setFocusedByDefault(true);
            initial.requestFocus();
        }
        show();
        if(initial!=null && !initial.hasFocus())initial.requestFocusFromTouch();
    }
    private void resize(){
        if(scene!=null)return;
        int wide=px(620);
        frame.measure(View.MeasureSpec.makeMeasureSpec(wide,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(Math.round(height*.9f),View.MeasureSpec.AT_MOST));
        getWindow().setLayout(wide,frame.getMeasuredHeight());
    }
}
