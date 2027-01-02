package local.yueban.independent;

import android.graphics.Insets;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

/** Size the original minimal components in the unobstructed part of the local cover.
 * No saved changes to density, grid preferences, wallpaper, pins or navigation. */
final class MinimalCover extends LinearLayout {
    static boolean active(HomeActivity a){
        if(Build.VERSION.SDK_INT<30 || a.getClass()!=HomeActivity.class || !AppleTvStyle.television(a) || a.projected!=null
                || a.isInMultiWindowMode() || CoverExtension.locked(a)
                || CoverSession.mirroring() || CoverExtension.wired(a))return false;
        return CoverExtension.localPanel(a)!=null;
    }

    private final Rect safe=new Rect();
    private final int physicalHeight, cameraBottom;
    private int backLeft,backRight;
    private boolean insetCutout;
    private TextView greeting,details;
    private LinearLayout clocks,panel,moveBar;
    private EditText search;
    private final boolean showLabels, largeLabels;
    private boolean hasClock;
    private final boolean square;

    MinimalCover(HomeActivity a){
        super(a);
        Display display=ScreenRoute.display(a);
        android.util.DisplayMetrics screen=new android.util.DisplayMetrics();
        if(display!=null)display.getRealMetrics(screen);
        physicalHeight=screen.heightPixels;
        DisplayCutout cutout=display==null?null:display.getCutout();
        // Fallback only when Android supplies neither window nor panel cutout data.
        // Intersect with the current window so an already-trimmed band is not charged twice.
        cameraBottom=cutout==null?Math.round(Math.min(screen.widthPixels,physicalHeight)
                *(Flip5Cards.large(Build.MODEL)?.28f:.123f)):cutout.getSafeInsetBottom();
        square=new TvDesktop(a).shape()!=0;
        android.content.SharedPreferences prefs=a.getSharedPreferences("minimal_cover",0);
        showLabels=prefs.getBoolean("labels",true);
        largeLabels=prefs.getBoolean("large_labels",false);
    }

    void insets(WindowInsets insets){
        Insets hard=insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()
                | WindowInsets.Type.mandatorySystemGestures());
        Insets gesture=insets.getInsets(WindowInsets.Type.systemGestures());
        backLeft=gesture.left;
        backRight=gesture.right;
        int bottom=Math.max(hard.bottom,gesture.bottom);
        boolean camera=!Insets.NONE.equals(insets.getInsets(WindowInsets.Type.displayCutout()));
        if(camera==insetCutout && safe.left==hard.left && safe.top==hard.top && safe.right==hard.right && safe.bottom==bottom)return;
        insetCutout=camera;
        safe.set(hard.left,hard.top,hard.right,bottom);
        requestLayout();
    }
    boolean swipeArea(float x,float y){
        return x>backLeft && x<getWidth()-backRight && y>safe.top && y<getHeight()-safe.bottom;
    }

    void info(TextView label,LinearLayout line,TextView status,boolean time){
        greeting=label; clocks=line; details=status; hasClock=time;
        line.setGravity(Gravity.BOTTOM);
    }
    void copyInsets(MinimalCover source){
        safe.set(source.safe);
        insetCutout=source.insetCutout;
    }

    static android.graphics.drawable.GradientDrawable surface(int fill,float radius,int edge){
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(fill);bg.setCornerRadius(radius);
        if(edge!=0)bg.setStroke(Math.max(1,Math.round(radius*.0625f)),edge);
        return bg;
    }
    static android.graphics.drawable.Drawable tabSkin(HomeActivity a){
        float dp=a.getResources().getDisplayMetrics().density;
        android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_pressed},surface(0x48FFFFFF,14*dp,0));
        bg.addState(new int[]{android.R.attr.state_window_focused,android.R.attr.state_focused},
                surface(0x28FFFFFF,14*dp,0xD9FFFFFF));
        bg.addState(new int[]{android.R.attr.state_selected},surface(0x1FFFFFFF,14*dp,0));
        bg.addState(new int[]{},surface(0,14*dp,0));
        int gap=px(2*dp);
        return new android.graphics.drawable.InsetDrawable(bg,gap/2,gap,gap/2,gap);
    }

    void moveControls(TextView hint,TvDockMove move,java.util.function.Consumer<Boolean> done){
        int index=indexOfChild(hint);
        removeView(hint);
        hint.setVisibility(GONE);
        addView(hint,index);
        moveBar=new LinearLayout(getContext());
        moveBar.setGravity(Gravity.CENTER);
        moveBar.setTag("minimal:move");
        moveBar.setBackground(surface(0xda142337,36,0x40FFFFFF));
        String[] titles={"取消","‹","›",move.locked?"保存":"确定并锁定"};
        String[] tags={"cancel","left","right","save"};
        for(int i=0;i<titles.length;i++){
            int action=i;
            TextView key=new TextView(getContext());
            key.setTag("minimal:move:"+tags[i]);
            key.setText(titles[i]);
            key.setTextColor(0xffffffff);
            key.setGravity(Gravity.CENTER);
            key.setMaxLines(1);
            key.setBackground(tabSkin((HomeActivity)getContext()));
            key.setContentDescription(i==1?"向左移动":i==2?"向右移动":titles[i]);
            key.setOnClickListener(v->{
                if(action==1 || action==2)move.move(action==1?-1:1);
                else done.accept(action==3);
            });
            moveBar.addView(key,new LayoutParams(0,-1,i==3?1.7f:1));
        }
        addView(moveBar,index,new LayoutParams(-1,-2));
        ViewGroup nav=findViewWithTag("topNavigationBar");
        nav.setAlpha(.55f);
        nav.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        disableActions(nav);
    }
    private static void disableActions(View view){
        view.setEnabled(false);
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)disableActions(group.getChildAt(i));
        }
    }

    void drawer(ScrollView old,MinimalGrid grid,java.util.List<java.util.List<View>> rows){
        panel=(LinearLayout)old.getParent();
        panel.removeView(old);
        panel.setClickable(true);
        panel.setBackground(surface(0xfe0b1b30,38,0x54ffffff));
        LinearLayout head=(LinearLayout)panel.getChildAt(0);
        for(int i=1;i<head.getChildCount();i++)head.getChildAt(i).setBackground(tabSkin((HomeActivity)getContext()));
        search=grid.search(rows);
        panel.addView(search,new LayoutParams(-1,-2));
        panel.addView(grid,new LayoutParams(-1,0,1));
        requestLayout();
    }
    private static int px(float value){return Math.max(1,Math.round(value));}
    private static void font(TextView t,float size){
        t.setIncludeFontPadding(false);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(size));
    }
    private static void size(View child,int width,int height){
        ViewGroup.LayoutParams lp=child.getLayoutParams();
        if(lp.width==width && lp.height==height)return;
        lp.width=width; lp.height=height;
        for(View v=child; v!=null && !(v instanceof MinimalCover); v=v.getParent() instanceof View?(View)v.getParent():null)
            v.forceLayout();
    }
    private static int heightOf(View v,int width){
        if(v==null || v.getVisibility()==GONE)return 0;
        v.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
        return v.getMeasuredHeight();
    }

    @Override protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);
        int bottom=insetCutout?safe.bottom:Math.max(safe.bottom,cameraBottom-Math.max(0,physicalHeight-h));
        int freeW=w-safe.left-safe.right,freeH=h-safe.top-bottom;
        if(freeW<1 || freeH<1){super.onMeasure(ws,hs);return;}
        int side=px(freeW*.04f),top=px(freeH*.021f),foot=px(freeH*.02f);
        setPadding(safe.left+side,safe.top+top,safe.right+side,bottom+foot);
        int width=freeW-2*side,height=freeH-top-foot;
        float unit=Math.min(freeW,freeH*1.44f);
        float scale=Math.max(.94f, Math.min(1.18f,getResources().getConfiguration().fontScale));
        int nav=px(Math.min(height*.176f,unit*.122f));
        navigation(width,nav,unit,scale);
        if(panel!=null){
            int margin=px(unit*.022f),pad=px(unit*.035f);
            FrameLayout.LayoutParams box=(FrameLayout.LayoutParams)panel.getLayoutParams();
            box.setMargins(safe.left+margin,safe.top+margin,safe.right+margin,bottom+margin);
            panel.setPadding(pad,0,pad,pad/2);
            actions((LinearLayout)panel.getChildAt(0),unit,nav);
            size(search,-1,px(Math.min(unit*.115f,height*.16f)));
            search.setPadding(pad,0,pad,0);
            font(search,unit*.04f);
            ((LayoutParams)search.getLayoutParams()).bottomMargin=pad/2;
        }
        LinearLayout dock=findViewWithTag("home:shortcuts");
        if(greeting!=null && dock!=null){
            int room=height-nav;
            if(moveBar!=null){
                int controls=px(Math.min(height*.19f,unit*.124f)),gap=px(unit*.024f);
                size(moveBar,-1,controls);
                ((LayoutParams)moveBar.getLayoutParams()).bottomMargin=gap;
                for(int i=0;i<moveBar.getChildCount();i++)
                    font((TextView)moveBar.getChildAt(i),unit*(i==1 || i==2?.067f:.037f));
                room-=controls+gap;
            }
            fitOverview(width,room,unit,scale,dock);
        }
        super.onMeasure(ws,hs);
    }

    private void actions(LinearLayout row,float u,int height){
        row.setPadding(0,0,0,0);
        size(row,-1,height);
        for(int i=0;i<row.getChildCount();i++){
            TextView label=(TextView)row.getChildAt(i);
            font(label,u*(i==0?.045f:.038f));
            label.setMinHeight(0); label.setMinimumHeight(0);
            label.setMinWidth(0); label.setMinimumWidth(0);
            int gap=i==0?0:px(u*.036f);
            label.setPadding(gap,0,gap,0);
            label.setGravity(i==0?Gravity.CENTER_VERTICAL:Gravity.CENTER);
            size(label,i==0?0:-2,-1);
        }
    }
    private void navigation(int width,int height,float u,float scale){
        LinearLayout bar=findViewWithTag("topNavigationBar");
        if(bar==null)return;
        size(bar,-1,height);
        ((LayoutParams)bar.getLayoutParams()).bottomMargin=0;
        bar.setPadding(0,0,0,0);
        HorizontalScrollView scroll=null;
        int remaining=width;
        for(int i=0;i<bar.getChildCount();i++){
            View v=bar.getChildAt(i);
            if(v instanceof HorizontalScrollView){scroll=(HorizontalScrollView)v;size(v,0,height);continue;}
            if(v instanceof TextView){
                boolean time=v instanceof TextClock;
                font((TextView)v,u*(time?.041f:.054f));
                int inset=px(u*.013f);
                v.setPadding(inset,time?inset/3:0,inset,time?inset/3:0);
                size(v,px(u*.153f),-2);
            }else if("nav:settings".equals(v.getTag())){
                size(v,px(u*.135f),height);
                size(((ViewGroup)v).getChildAt(0),px(u*.063f),px(u*.058f));
            }
            int wanted=v.getLayoutParams().width;
            if(wanted<0){
                v.measure(MeasureSpec.makeMeasureSpec(width,MeasureSpec.AT_MOST),MeasureSpec.makeMeasureSpec(height,MeasureSpec.AT_MOST));
                wanted=v.getMeasuredWidth();
            }
            remaining-=wanted;
        }
        if(scroll==null)return;
        LinearLayout tabs=(LinearLayout)scroll.getChildAt(0);
        int n=tabs.getChildCount();
        int cell=Math.max(px(u*.145f),remaining/Math.max(1,n));
        for(int i=0;i<n;i++){
            LinearLayout item=(LinearLayout)tabs.getChildAt(i);
            TextView label=(TextView)item.getChildAt(0);
            font(label,Math.min(u*.039f*scale,height*.42f));
            int wanted=px(label.getPaint().measureText(label.getText().toString())+u*.039f);
            int span=Math.max(cell,wanted);
            if(wanted>cell && wanted<cell*1.18f){
                font(label,label.getTextSize()*cell/wanted);
                span=cell;
            }
            size(item,span,height);
            size(label,-1,px(height*.54f));
            if(item.getChildCount()>1)size(item.getChildAt(1),px(u*.034f),px(u*.006f));
        }
    }

    private void fitOverview(int w,int room,float u,float scale,LinearLayout dock){
        int target=px(u*.138f);
        // Measure the live strings, including optional weather, storage and lunar rows.
        // Reclaim whitespace first. Only remove captions when the smallest readable row won't fit.
        int used=0;
        for(int pass=0;pass<4;pass++){
            float shrink=pass==0?1f:pass==1?.91f:.83f;
            int info=fitInfo(w,u,scale,shrink);
            int dockHeight=fitDock(dock,w,u,scale,target,pass,room-info);
            used=info+dockHeight;
            if(used<=room)break;
        }
        if(used>room)used=fitInfo(w,u,scale,Math.max(.5f,.81f*room/used))+heightOf(dock,w);
        int leading=Math.max(0,Math.min(room-used,px(u*.029f)));
        View first=greeting.getVisibility()==VISIBLE?greeting:clocks;
        ((LayoutParams)first.getLayoutParams()).topMargin=leading;
    }
    private int fitInfo(int w,float u,float scale,float factor){
        w-=px(u*.013f);
        float s=u*factor;
        font(greeting,s*.0415f*scale);
        int gap=px(s*.026f);
        int remaining=w;
        for(int i=clocks.getChildCount()-1;i>=0;i--){
            TextClock label=(TextClock)clocks.getChildAt(i);
            boolean time=i==0 && hasClock;
            font(label,time?s*.122f:s*.038f*scale);
            if(time)label.setLetterSpacing(-.035f);
            label.setPadding(i>0?gap:0,0,0,0);
            String sample=time?"00:00":"12月30日 星期三";
            float need=Math.max(label.getPaint().measureText(sample),label.getPaint().measureText(label.getText().toString()));
            if(time && need>remaining)font(label,label.getTextSize()*remaining/need);
            remaining-=Math.ceil(need)+gap;
        }
        font(details,s*.034f*scale);
        float longest=0;
        for(String line:details.getText().toString().split("\n"))
            longest=Math.max(longest,details.getPaint().measureText(line));
        if(longest>w)font(details,Math.max(s*.031f, (w-2)*details.getTextSize()/longest-.5f));
        int inset=px(u*.013f);
        for(View v:new View[]{greeting,clocks,details}){
            LayoutParams lp=(LayoutParams)v.getLayoutParams();
            lp.leftMargin=inset;
            lp.width=w;
        }
        return heightOf(greeting,w)+heightOf(clocks,w)+heightOf(details,w);
    }
    private int fitDock(LinearLayout dock,int w,float u,float scale,int target,int pass,int room){
        int pad=px(u*(pass==0?.016f:.009f)),gap=px(u*.006f);
        dock.setPadding(pad,pad,pad,pad);
        LinearLayout tray=(LinearLayout)dock.getChildAt(0);
        if(tray==null)return 0;
        int count=Math.max(1,Math.round(tray.getWeightSum()));
        int cell=(w-2*pad)/count;
        int lower=px(u*.029f);
        int label=px(u*(largeLabels?.039f:.0315f)*scale);
        int available=cell-2*gap;
        // Use one uniform caption size. Ignore pathological names when computing it.
        boolean any=false;
        for(int i=0;i<tray.getChildCount();i++){
            View tile=tray.getChildAt(i);
            if(!(tile instanceof HomeDockTile))continue;
            TextView name=(TextView)((HomeDockTile)tile).getChildAt(1);
            float width=name.getPaint().measureText(name.getText().toString());
            int fit=(int)(name.getTextSize()*(available-2)/Math.max(width,1f));
            if(fit>=lower){label=Math.min(label,fit);any=true;}
        }
        if(pass>=2)label=lower;
        boolean names=showLabels && any && pass<3;
        int maxFace=Math.max(1,room-2*pad-(names?Math.round(1.35f*label)+gap:0));
        int face=Math.min(available,px(u*(square?.111f:.15f)));
        if(pass>0)face=Math.min(face,Math.max(px(u*.082f),square?maxFace:maxFace*16/9));
        int touch=Math.max(Math.min(target,room-2*pad),1);
        for(int i=0;i<tray.getChildCount();i++){
            View raw=tray.getChildAt(i);
            ((LayoutParams)raw.getLayoutParams()).setMargins(0,0,0,0);
            if(!(raw instanceof HomeDockTile))continue;
            HomeDockTile tile=(HomeDockTile)raw;
            tile.setPadding(0,0,0,0);
            tile.setMinimumHeight(touch);
            FrameLayout icon=(FrameLayout)tile.getChildAt(0);
            size(icon,face,-2);
            if(icon instanceof HomeDockTile.Face)((HomeDockTile.Face)icon).minimalCorners();
            if(icon.getChildCount()>0 && icon.getChildAt(0).getLayoutParams().width>0){
                int art=px(square?face*.85f:face*.47f);
                size(icon.getChildAt(0),art,art);
            }
            TextView name=(TextView)tile.getChildAt(1);
            font(name,label);name.setPadding(gap,2*gap,gap,0);
            boolean fits=name.getPaint().measureText(name.getText().toString())<=available;
            name.setVisibility(!names?GONE:fits?VISIBLE:INVISIBLE);
            // The parent keeps the accessible application name and the whole cell is clickable.
            tile.forceLayout();
        }
        tray.forceLayout();dock.forceLayout();
        return heightOf(dock,w);
    }
}
