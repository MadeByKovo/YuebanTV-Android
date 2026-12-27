package local.yueban.independent;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;

/** Wide TV settings. The preview never participates in directional navigation. */
final class TvSettingsScene {
    static final int WHITE=0xfffafbfe, SECONDARY=0xffd3d9e3, DARK=0xff141922;
    static final String[] ICON={"home","wallpaper","remote","quick","network","display","info"};
    static final int[] COLOR={0xffe89133,0xff427ae5,0xff737987,0xff349d83,0xff3586ee,0xff8164db,0xff748292};
    final Activity host;
    final float unit;
    final LinearLayout menu;
    final TextView crumb,caption,description;
    final FrameLayout stage;
    final ImageView art,symbol;
    final TextClock clock;
    final LinearLayout dock;

    TvSettingsScene(Activity a, LinearLayout root, String back, Runnable leave) {
        host=a;
        ResponsiveLayout size=ResponsiveLayout.from(a);
        unit=Math.min(size.availableWidthPx/1920f,size.availableHeightPx/1080f);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(0,0,0,0);
        root.setBackground(backdrop(a));
        FrameLayout preview=new FrameLayout(a);
        preview.setTag("tv:preview");
        root.addView(preview,new LinearLayout.LayoutParams(px(850),px(1080)));
        crumb=label("",33,false);
        crumb.setOnClickListener(v->leave.run());crumb.setFocusable(false);
        preview.addView(crumb,at(55,53,750,96));
        breadcrumb(back);
        stage=new FrameLayout(a){
            private final Path clip=new Path();
            @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
                super.onSizeChanged(w,h,oldW,oldH);
                clip.reset();clip.addRoundRect(0,0,w,h,px(26),px(26),Path.Direction.CW);
            }
            @Override protected void dispatchDraw(Canvas c){
                if(c.isHardwareAccelerated()){super.dispatchDraw(c);return;}
                int n=c.save();c.clipPath(clip);super.dispatchDraw(c);c.restoreToCount(n);
            }
        };
        stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        stage.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        stage.setBackground(round(0xff152032,px(26)));
        stage.setClipToOutline(true);
        stage.setElevation(px(14));
        preview.addView(stage,at(60,253,720,405));
        art=new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        stage.addView(art,-1,-1);
        AmbientControlGlass.Wallpaper paper=wallpaper(a);
        if(paper!=null && paper.preview()!=null)art.setImageBitmap(paper.preview());
        else art.setImageResource(R.drawable.coast_dawn);
        clock=new TextClock(a);
        clock.setFormat12Hour("HH:mm");clock.setFormat24Hour("HH:mm");
        clock.setTextColor(WHITE);clock.setIncludeFontPadding(false);
        clock.setShadowLayer(px(12),0,px(3),0x99000000);
        stage.addView(clock,-1,-1);
        dock=new LinearLayout(a);dock.setGravity(Gravity.CENTER);
        stage.addView(dock,at(20,289,680,96));
        symbol=new ImageView(a);symbol.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        preview.addView(symbol,at(296,332,248,248));
        caption=label("",43,true);caption.setGravity(Gravity.CENTER);
        preview.addView(caption,at(0,695,840,83));
        description=label("",30,false);description.setGravity(Gravity.CENTER_HORIZONTAL|Gravity.TOP);
        description.setSingleLine(false);description.setMaxLines(3);description.setTextColor(SECONDARY);
        description.setLineSpacing(px(7),1);
        preview.addView(description,at(30,787,780,165));
        // Keep the same title and first-row baseline when a category has fewer items.
        menu=column();menu.setGravity(Gravity.TOP);menu.setPadding(0,px(48),0,0);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(px(844),px(972));
        lp.leftMargin=px(34);
        root.addView(menu,lp);
    }
    int px(int v){return Math.max(1,Math.round(unit*v));}
    FrameLayout.LayoutParams at(int x,int y,int w,int h){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(px(w),px(h));
        p.leftMargin=Math.round(x*unit);p.topMargin=Math.round(y*unit);return p;
    }
    static AmbientControlGlass.Wallpaper wallpaper(Activity a){
        return a instanceof HomeActivity?((HomeActivity)a).controlWallpaper():
                a instanceof PosterSettingsActivity?((PosterSettingsActivity)a).controlWallpaper():null;
    }
    void updateWallpaper(View parent){
        AmbientControlGlass.Wallpaper current=wallpaper(host);
        parent.setBackground(backdrop(host));
        if(current!=null && current.preview()!=null)art.setImageBitmap(current.preview());
    }
    static Drawable backdrop(Activity a){
        AmbientControlGlass.Wallpaper sample=wallpaper(a);
        Drawable base;
        if(sample!=null){
            BitmapDrawable image=new BitmapDrawable(a.getResources(),sample.image);
            image.setFilterBitmap(true);image.setGravity(Gravity.FILL);base=image;
        }else base=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff526778,0xffa98270,0xff364960,0xff112238});
        return new LayerDrawable(new Drawable[]{base,
                new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0x700c1321,0xd3090e1b}),
                new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0x55081222,0x160a1020,0x9b070b15})});
    }
    static GradientDrawable round(int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;
    }
    static MaterialSymbol glyph(String id,int color){return new MaterialSymbol(id,color,0,0,false);}
    LinearLayout column(){
        LinearLayout v=new LinearLayout(host);v.setOrientation(LinearLayout.VERTICAL);v.setClipChildren(false);return v;
    }
    TextView label(String s,int size,boolean bold){
        TextView t=new TextView(host);t.setText(s);t.setTextColor(WHITE);t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create("sans-serif-medium",bold?Typeface.BOLD:Typeface.NORMAL));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));t.setGravity(Gravity.CENTER_VERTICAL);
        t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);return t;
    }
    TextView heading(String name){
        TextView title=label(name,54,true);title.setTag("tv:heading");
        title.setPadding(px(40),0,0,px(36));menu.addView(title,-1,px(136));return title;
    }
    LinearLayout scroll(){return scroll(null);}
    LinearLayout scroll(FrameLayout stack){
        ScrollView sc=new ScrollView(host);
        sc.setFocusable(false);sc.setVerticalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        LinearLayout list=column();list.setPadding(px(26),px(14),px(26),px(14));list.setClipToPadding(false);
        sc.addView(list);
        if(stack==null){
            // The menu owns this viewport. Scrolled rows must not paint over the heading.
            menu.setClipChildren(true);
            menu.addView(sc,-1,-2);
        }else{
            sc.setSmoothScrollingEnabled(false);
            stack.addView(sc,-1,-1);
        }
        return list;
    }
    void breadcrumb(String name){crumb.setText(name.isEmpty()?"悦伴 · 极简桌面":"‹  "+name);}
    void show(int group,String id,String name,String hint){
        caption.setText(name);description.setText(hint);
        boolean photo=group==0||group==1;
        stage.setVisibility(photo?View.VISIBLE:View.INVISIBLE);
        symbol.setVisibility(photo?View.INVISIBLE:View.VISIBLE);
        if(!photo){
            String key=ICON[group];
            if(id.equals("bluetooth"))key="bluetooth";
            if(id.equals("volume")||id.equals("mute")||id.equals("audio-output"))key="audio";
            if(id.equals("storage"))key="storage";
            if(id.equals("phone-remote"))key="qr";
            symbol.setImageDrawable(glyph(key,WHITE));return;
        }
        boolean saver=id.equals("screensaver")||id.equals("tv-rest");
        boolean home=group==0;
        clock.setVisibility(saver||home?View.VISIBLE:View.GONE);
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(saver?106:42));
        clock.setGravity(saver?Gravity.CENTER:Gravity.TOP|Gravity.LEFT);
        clock.setPadding(saver?0:px(40),saver?0:px(36),0,0);
        dock.setVisibility(home?View.VISIBLE:View.GONE);
        art.setColorFilter(home||saver?0x35051120:Color.TRANSPARENT,PorterDuff.Mode.SRC_ATOP);
        if(!home || dock.getChildCount()>0)return;
        for(int j=0;j<6;j++){
            ImageView b=new ImageView(host);b.setImageDrawable(glyph(ICON[j],WHITE));
            b.setBackground(round(0x60ffffff,px(14)));
            b.setPadding(px(12),px(12),px(12),px(12));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(px(100),px(68));
            lp.leftMargin=lp.rightMargin=px(5);dock.addView(b,lp);
        }
    }
    LinearLayout row(String name,String value,int icon,boolean arrow){
        LinearLayout row=new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);row.setFocusable(true);
        row.setDefaultFocusHighlightEnabled(false);
        row.setPadding(px(35),0,px(34),0);
        if(icon>=0){
            ImageView iv=new ImageView(host);iv.setImageDrawable(glyph(ICON[icon],WHITE));
            iv.setBackground(round(COLOR[icon],px(14)));int k=px(8);iv.setPadding(k,k,k,k);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(px(56),px(56));lp.rightMargin=px(23);row.addView(iv,lp);
        }
        row.addView(label(name,36,false),new LinearLayout.LayoutParams(0,-1,1));
        TextView status=label(value,31,false);status.setMaxWidth(px(340));
        row.addView(status);
        if(arrow){TextView arrowView=label("›",45,true);arrowView.setPadding(px(23),0,0,0);row.addView(arrowView);}
        return row;
    }
    void append(LinearLayout list,View row,boolean gap){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,px(103));
        lp.topMargin=gap?px(31):list.getChildCount()==0?0:px(2);list.addView(row,lp);
        paint(row,false);
    }
    void paint(View row,boolean on){
        LinearLayout parent=(LinearLayout)row.getParent();if(parent==null)return;
        int i=parent.indexOfChild(row);
        boolean top=i==0||((LinearLayout.LayoutParams)row.getLayoutParams()).topMargin>px(2);
        boolean end=i==parent.getChildCount()-1||((LinearLayout.LayoutParams)parent.getChildAt(i+1).getLayoutParams()).topMargin>px(2);
        float a=on||top?px(25):0,b=on||end?px(25):0;
        GradientDrawable bg=round(on?WHITE:0x1fffffff,0);
        bg.setCornerRadii(new float[]{a,a,a,a,b,b,b,b});
        row.setBackground(bg);row.setElevation(on?px(12):0);
        // Keep row bounds fixed while focus is transferred between pages.
        if(row instanceof TextView){((TextView)row).setTextColor(on?DARK:WHITE);return;}
        LinearLayout line=(LinearLayout)row;boolean first=true;
        for(int k=0;k<line.getChildCount();k++)if(line.getChildAt(k) instanceof TextView){
            TextView v=(TextView)line.getChildAt(k);
            v.setTextColor(on?(first?DARK:0xff424c5a):(first?WHITE:SECONDARY));
            first=false;
        }
    }
    void finish(LinearLayout list){
        for(int i=0;i<list.getChildCount();i++)paint(list.getChildAt(i),list.getChildAt(i).isFocused());
    }
    boolean breakBefore(String id){
        switch(id){
            case "pet-enable":case "navigation":case "physical-remote":
            case "audio-output":case "launcher":case "reset-screen":case "system":return true;
            default:return false;
        }
    }
}
