package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

/** Physical cover controls share the same safe frame as the card desktop. */
final class CoverPanelLayout {
    private CoverPanelLayout(){}
    static Activity owner(Context c){
        while(c instanceof ContextWrapper && !(c instanceof Activity)){
            Context next=((ContextWrapper)c).getBaseContext();
            if(c==next)return null;
            c=next;
        }
        if(c instanceof HomeActivity)return Flip5Cards.active((HomeActivity)c)?(Activity)c:null;
        if((c instanceof PhonePairActivity || c instanceof SupportActivity || c instanceof UpdateActivity
                || c instanceof RemoteLearningActivity || c instanceof WallpaperUploadActivity)
                && Flip5Cards.localCards((Activity)c))return (Activity)c;
        return null;
    }
    static int px(Activity a,int n){return Flip5Cards.screenPx(a,n);}
    static int font(Activity a,int n){
        return Math.round(px(a,n)*Math.max(1f,a.getResources().getConfiguration().fontScale));
    }
    static void type(Activity a,TextView v,int n){
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX,font(a,n));
        v.setIncludeFontPadding(false);
    }
    static void action(Activity a,TextView v,int n){
        type(a,v,n);
        v.setMinWidth(px(a,100));
        v.setMinimumHeight(px(a,100));
        v.setMinHeight(px(a,100));
        v.setPadding(px(a,14),px(a,9),px(a,14),px(a,9));
        if(!(v instanceof EditText)){
            v.setSingleLine(false);
            v.setHorizontallyScrolling(false);
            v.setMaxLines(Integer.MAX_VALUE);
            v.setEllipsize(null);
        }
    }
    static Rect insets(Activity a,WindowInsets in,int w,int h){
        Rect safe=new Rect();
        boolean cutout=false;
        if(in!=null){
            Insets occ=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()
                |WindowInsets.Type.mandatorySystemGestures());
            safe.set(occ.left,occ.top,occ.right,Math.max(occ.bottom,in.getInsets(WindowInsets.Type.systemGestures()).bottom));
            cutout=!in.getInsets(WindowInsets.Type.displayCutout()).equals(Insets.NONE);
        }
        if(!cutout){
            int full=Math.max(h,a.getWindowManager().getCurrentWindowMetrics().getBounds().height());
            safe.bottom=Math.max(safe.bottom,Flip5Cards.cameraReserve(Flip5Cards.large(Build.MODEL),w,h,full));
        }
        return safe;
    }
    static Rect bounds(Activity a){
        Rect screen=a.getWindowManager().getCurrentWindowMetrics().getBounds();
        View host=a.getWindow().getDecorView();
        int w=screen.width(),h=screen.height();
        Rect safe=insets(a,host.getRootWindowInsets(),w,h);
        Rect frame=new Rect(safe.left,safe.top,w-safe.right,h-safe.bottom);
        if(a instanceof HomeActivity){
            // The activity content may already have consumed display insets.
            // Use its measured frame once available instead of deducting twice.
            View surface=host.findViewWithTag("material:container");
            if(surface==null)surface=host.findViewWithTag("cover:detail");
            if(surface!=null && surface.getWidth()>0 && surface.getHeight()>0){
                int[] loc=new int[2];surface.getLocationInWindow(loc);
                int x=loc[0],y=loc[1];
                int right=x+surface.getWidth(),bottom=y+surface.getHeight();
                if(surface instanceof MaterialHome){
                    x+=surface.getPaddingLeft();y+=surface.getPaddingTop();
                    right-=surface.getPaddingRight();bottom-=surface.getPaddingBottom();
                }
                if(x>=0 && y>=0 && right>x && bottom>y && right<=w && bottom<=h)
                    frame.set(x,y,right,bottom);
            }
        }
        return frame;
    }
    static void fit(Activity a,Window window,boolean fullHeight){
        Rect frame=bounds(a);
        View decor=window.getDecorView();
        WindowInsets current=decor.getRootWindowInsets();
        if(current!=null && current.isVisible(WindowInsets.Type.ime())){
            int bottom=a.getWindowManager().getCurrentWindowMetrics().getBounds().height()
                    -current.getInsets(WindowInsets.Type.ime()).bottom;
            if(bottom>frame.top)frame.bottom=Math.min(frame.bottom,bottom);
        }
        int edge=px(a,10);
        frame.inset(edge,edge);
        int w=Math.max(1,frame.width()),max=Math.max(1,frame.height());
        int h=max;
        if(!fullHeight){
            View content=decor.findViewById(android.R.id.content);
            if(content!=null){
                content.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(max,View.MeasureSpec.AT_MOST));
                if(content.getMeasuredHeight()>0)h=Math.min(max,content.getMeasuredHeight());
            }
        }
        WindowManager.LayoutParams p=window.getAttributes();
        int gravity=Gravity.LEFT|Gravity.TOP;
        int y=frame.top+(max-h)/2;
        if(p.gravity!=gravity || p.width!=w || p.height!=h || p.x!=frame.left || p.y!=y
                || p.getFitInsetsTypes()!=0 || p.layoutInDisplayCutoutMode!=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS){
            p.gravity=gravity;p.width=w;p.height=h;p.x=frame.left;p.y=y;
            p.setFitInsetsTypes(0);
            p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
            window.setAttributes(p);
        }
    }
    static void bind(Activity a,Window w,boolean fullHeight){
        View decor=w.getDecorView(),host=a.getWindow().getDecorView();
        decor.setSystemUiVisibility(host.getSystemUiVisibility());
        w.setWindowAnimations(0);
        w.setDecorFitsSystemWindows(false);
        decor.setPadding(0,0,0,0);
        class Reflow implements View.OnAttachStateChangeListener,ViewTreeObserver.OnGlobalLayoutListener{
            Rect last;
            int ime=-1;
            @Override public void onGlobalLayout(){
                Rect now=bounds(a);
                WindowInsets in=decor.getRootWindowInsets();
                int keyboard=in==null?0:in.getInsets(WindowInsets.Type.ime()).bottom;
                if(now.equals(last) && ime==keyboard)return;
                last=now;ime=keyboard;
                fit(a,w,fullHeight);
            }
            @Override public void onViewAttachedToWindow(View v){
                host.getViewTreeObserver().addOnGlobalLayoutListener(this);
                if(v!=host)v.getViewTreeObserver().addOnGlobalLayoutListener(this);
                onGlobalLayout();
            }
            @Override public void onViewDetachedFromWindow(View v){
                if(host.getViewTreeObserver().isAlive())host.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                if(v!=host && v.getViewTreeObserver().isAlive())v.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                last=null;
            }
        }
        Reflow listener=new Reflow();
        decor.addOnAttachStateChangeListener(listener);
        if(decor.isAttachedToWindow())listener.onViewAttachedToWindow(decor);
        else fit(a,w,fullHeight);
    }
}
