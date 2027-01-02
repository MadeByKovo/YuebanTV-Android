package local.yueban.independent;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * One instance belongs to one live, local MinimalCover. Navigation and the wallpaper
 * stay still. Only the current content and a read-only adjacent View tree move.
 * The activity keeps normal dispatch until the horizontal gesture has won.
 */
final class MinimalCoverPager implements View.OnAttachStateChangeListener,
        ViewTreeObserver.OnWindowFocusChangeListener {
    private final FrameLayout root;
    private final MinimalCover cover;
    private final Function<String,MinimalCover> build;
    private final Consumer<MotionEvent> cancelChild;
    private final Consumer<String> select;
    private final Runnable release;
    private final int slop;
    private final List<View> moving = new ArrayList<>();
    private float[] origins;
    private MinimalCover preview;
    private String current, previous, next, adjacent;
    private ViewGroup strip;
    private View selectedLine, slidingLine;
    private float lineTravel;
    private float x, y, shift;
    private boolean tracking, dragging, consumed, interrupted;
    private long duration;
    private int width;
    private ValueAnimator animator;
    private View pressed;
    private android.graphics.drawable.Drawable highlight;
    private float scaleX,scaleY;
    private static final float EDGE_RESISTANCE=.13f;

    MinimalCoverPager(FrameLayout root, MinimalCover cover, Function<String,MinimalCover> build,
                      Consumer<MotionEvent> cancelChild, Consumer<String> select, Runnable release) {
        this.root=root;
        this.cover=cover;
        this.build=build;
        this.cancelChild=cancelChild;
        this.select=select;
        this.release=release;
        slop=ViewConfiguration.get(cover.getContext()).getScaledTouchSlop();
        cover.addOnAttachStateChangeListener(this);
        cover.getViewTreeObserver().addOnWindowFocusChangeListener(this);
        cover.addOnLayoutChangeListener((v,l,t,r,b,oldL,oldT,oldR,oldB)->{
            if(r-l!=oldR-oldL || b-t!=oldB-oldT) abort();
        });
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) {
        abort();
        cover.removeOnAttachStateChangeListener(this);
        ViewTreeObserver observer=cover.getViewTreeObserver();
        if(observer.isAlive())observer.removeOnWindowFocusChangeListener(this);
        release.run();
    }
    @Override public void onWindowFocusChanged(boolean focused) {
        if(!focused)abort();
    }

    // Do not install listeners on tiles. Their launch, long-press and focus handlers
    // stay in charge. Scroll containers can delay Android's pressed state, so show
    // feedback on the actual touch target on DOWN, including in an app grid.
    private static View hit(View view, int x, int y, Rect bounds) {
        if(!view.isEnabled() || view.getVisibility()!=View.VISIBLE || view.getAlpha()==0
                || !view.getGlobalVisibleRect(bounds) || !bounds.contains(x,y))return null;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=group.getChildCount()-1;i>=0;i--){
                View found=hit(group.getChildAt(i),x,y,bounds);
                if(found!=null)return found;
            }
        }
        return view.isClickable() || view.isLongClickable() ? view : null;
    }

    private void press() {
        pressed=hit(cover,(int)x,(int)y,new Rect());
        if(pressed==null)return;
        scaleX=pressed.getScaleX();
        scaleY=pressed.getScaleY();
        int w=pressed.getWidth(), h=pressed.getHeight();
        highlight=MinimalCover.surface(0x2cffffff,Math.min(w,h)*.16f,0);
        highlight.setBounds(0,0,w,h);
        pressed.getOverlay().add(highlight);
        if(duration>0){
            pressed.setScaleX(scaleX*.96f);
            pressed.setScaleY(scaleY*.96f);
        }
    }
    private void unpress() {
        if(pressed==null)return;
        // A focus animator may have already taken ownership.
        pressed.getOverlay().remove(highlight);
        highlight=null;
        if(duration>0){
            if(pressed.getScaleX()==scaleX*.96f)pressed.setScaleX(scaleX);
            if(pressed.getScaleY()==scaleY*.96f)pressed.setScaleY(scaleY);
        }
        pressed=null;
    }

    boolean down(MotionEvent event, List<String> pages, String page, long motionTime) {
        unpress();
        current=page;
        int index=pages.indexOf(page);
        previous=index>0?pages.get(index-1):null;
        next=index>=0 && index+1<pages.size()?pages.get(index+1):null;
        width=cover.getWidth();
        duration=motionTime;
        x=event.getRawX();
        y=event.getRawY();
        tracking=previous!=null || next!=null;
        // A new touch can catch an in-flight page. Never fire the old end callback.
        interrupted=animator!=null;
        if(interrupted){
            stopAnimation();
            x-=adjacent==null?shift/EDGE_RESISTANCE:shift;
            dragging=consumed=true;
        }else{
            dragging=consumed=false;
            press();
        }
        return consumed;
    }

    boolean event(MotionEvent event) {
        if(!tracking){
            if(pressed!=null && (event.getActionMasked()!=MotionEvent.ACTION_MOVE
                    || Math.hypot(event.getRawX()-x,event.getRawY()-y)>slop))unpress();
            return consumed;
        }
        int action=event.getActionMasked();
        float dx=event.getRawX()-x, dy=Math.abs(event.getRawY()-y);
        boolean held=event.getEventTime()-event.getDownTime()>=ViewConfiguration.getLongPressTimeout();
        if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_POINTER_DOWN){
            unpress();
            if(action==MotionEvent.ACTION_POINTER_DOWN && !consumed)takeOver(event);
            tracking=false;
            if(dragging)settle(null);
            return consumed;
        }
        if(action==MotionEvent.ACTION_MOVE){
            if(!dragging) {
                if(held || (dy>slop && dy>Math.abs(dx))){
                    tracking=false;
                    unpress();
                    return false;
                }
                if(Math.abs(dx)<=slop || Math.abs(dx)<=dy*1.5f)return false;
                takeOver(event);
                dragging=true;
            }
            place(dx);
        }else if(action==MotionEvent.ACTION_UP){
            // A very fast flick may deliver only DOWN and UP.
            if(!dragging && !held && Math.abs(dx)>slop && Math.abs(dx)>dy*1.5f){
                takeOver(event);
                dragging=true;
            }
            unpress();
            tracking=false;
            if(dragging){
                place(dx);
                boolean accept=adjacent!=null && !held && Math.abs(shift)>=Math.max(slop,width*.13f)
                        && (interrupted || Math.abs(dx)>dy*1.5f);
                settle(accept?adjacent:null);
                return true; // An immediate commit can already have detached this instance.
            }
        }
        return consumed;
    }

    private void takeOver(MotionEvent event){
        consumed=true;
        unpress();
        MotionEvent cancel=MotionEvent.obtain(event);
        try{
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            cancelChild.accept(cancel);
        }finally{cancel.recycle();}
    }

    private void captureContent(){
        for(int i=0;i<cover.getChildCount();i++){
            View child=cover.getChildAt(i);
            if(!"topNavigationBar".equals(child.getTag()))moving.add(child);
        }
        for(int i=0;i<root.getChildCount();i++){
            View child=root.getChildAt(i);
            if(child instanceof PetRenderer)moving.add(child);
        }
        origins=new float[moving.size()];
        for(int i=0;i<origins.length;i++)origins[i]=moving.get(i).getTranslationX();
    }

    // Use the common tab strip as the overlay host. Each tab clips its own
    // children, while the strip spans both labels and stays inside the scroller.
    private void startLine(String destination) {
        ViewGroup from=cover.findViewWithTag("nav:"+current);
        ViewGroup to=cover.findViewWithTag("nav:"+destination);
        if(from==null || to==null || from.getParent()!=to.getParent())return;
        View marker=from.getChildAt(1), target=to.getChildAt(1);
        if(marker==null || target==null || marker.getVisibility()!=View.VISIBLE
                || marker.getWidth()==0 || marker.getBackground()==null
                || marker.getBackground().getConstantState()==null)return;
        strip=(ViewGroup)from.getParent();
        Rect start=new Rect(), end=new Rect();
        marker.getDrawingRect(start);
        target.getDrawingRect(end);
        strip.offsetDescendantRectToMyCoords(marker,start);
        strip.offsetDescendantRectToMyCoords(target,end);
        lineTravel=end.exactCenterX()-start.exactCenterX();
        selectedLine=marker;
        slidingLine=new View(cover.getContext());
        slidingLine.setBackground(marker.getBackground().getConstantState()
                .newDrawable(cover.getResources()).mutate());
        strip.getOverlay().add(slidingLine);
        slidingLine.layout(start.left,start.top,start.right,start.bottom);
        selectedLine.setVisibility(View.INVISIBLE);
    }

    private void place(float offset) {
        String id=offset<0?next:offset>0?previous:null;
        if(id==null && adjacent!=null && offset!=0)clearPreview();
        if(id!=null && !id.equals(adjacent)){
            clearPreview();
            preview=build.apply(id);
            if(preview!=null){
                adjacent=id;
                preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                preview.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                preview.setFocusable(false);
                // An overlay cannot receive touches, participate in focus navigation,
                // or interfere with the host's lookup of the live page's tags.
                root.getOverlay().add(preview);
                preview.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(cover.getHeight(),View.MeasureSpec.EXACTLY));
                preview.layout(cover.getLeft(),cover.getTop(),cover.getRight(),cover.getBottom());
                startLine(id);
            }
        }
        if(origins==null)captureContent();
        shift=Math.max(-width,Math.min(width,offset));
        if(id==null && dragging)shift*=EDGE_RESISTANCE;
        if(id!=null && preview==null)shift=0;
        for(int i=0;i<moving.size();i++)moving.get(i).setTranslationX(origins[i]+shift);
        if(preview!=null)preview.setTranslationX(shift+(adjacent.equals(next)?width:-width));
        if(slidingLine!=null && width>0)slidingLine.setTranslationX(lineTravel*Math.abs(shift)/width);
    }

    private void settle(String destination){
        dragging=false;
        float target=destination==null?0:destination.equals(next)?-width:width;
        if(duration==0 || target==shift){
            finish(destination);
            return;
        }
        animator=ValueAnimator.ofFloat(shift,target);
        animator.setDuration(duration);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(frame->place((Float)frame.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator ended){
                if(ended!=animator)return;
                animator=null;
                finish(destination);
            }
        });
        animator.start();
    }
    private void stopAnimation(){
        ValueAnimator old=animator;
        animator=null;
        if(old!=null)old.cancel();
    }
    private void clearPreview(){
        if(slidingLine!=null){
            strip.getOverlay().remove(slidingLine);
            selectedLine.setVisibility(View.VISIBLE);
            slidingLine=selectedLine=null;
            strip=null;
        }
        if(preview!=null)root.getOverlay().remove(preview);
        preview=null;
        adjacent=null;
    }
    private void finish(String destination){
        clearPreview();
        for(int i=0;i<moving.size();i++)moving.get(i).setTranslationX(origins[i]);
        moving.clear();
        origins=null;
        shift=0;
        if(destination!=null)select.accept(destination);
    }
    void abort(){
        tracking=dragging=consumed=false;
        stopAnimation();
        unpress();
        finish(null);
    }
}
