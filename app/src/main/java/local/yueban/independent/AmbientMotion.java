package local.yueban.independent;

import android.animation.*;
import java.util.HashSet;
import android.graphics.drawable.Drawable;
import android.os.Looper;
import android.view.*;
import android.view.animation.PathInterpolator;
import android.widget.*;
import java.util.IdentityHashMap;

/** UI-thread, per poster host. Each owner has at most one finite animation. */
final class AmbientMotion implements AmbientComponents.Feedback, AutoCloseable {
    interface Frame {void at(float position);}
    final AmbientTokens t;
    final boolean reduced;
    private final IdentityHashMap<Object,ValueAnimator> tracks=new IdentityHashMap<>();
    private final PathInterpolator ease=new PathInterpolator(AmbientTokens.EASE_X1,AmbientTokens.EASE_Y1,AmbientTokens.EASE_X2,AmbientTokens.EASE_Y2);
    private boolean closed;
    private final HashSet<Hero> heroes=new HashSet<>();
    AmbientMotion(AmbientTokens t,boolean reduced){this.t=t;this.reduced=reduced;}
    boolean instant(){return reduced || !ValueAnimator.areAnimatorsEnabled();}
    void cancel(Object owner){
        ValueAnimator old=tracks.remove(owner);
        if(old!=null){old.removeAllListeners();old.removeAllUpdateListeners();old.cancel();}
    }
    void run(Object owner,int ms,Frame frame,Runnable end){
        cancel(owner);if(closed)return;
        if(ms==0 || instant()){frame.at(1);if(end!=null)end.run();return;}
        ValueAnimator a=ValueAnimator.ofFloat(0,1);
        tracks.put(owner,a);a.setDuration(ms);a.setInterpolator(ease);
        a.addUpdateListener(v->frame.at((float)v.getAnimatedValue()));
        a.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator ignored){
                if(tracks.get(owner)==a){tracks.remove(owner);if(end!=null)end.run();}
            }
        });a.start();
    }
    static float mix(float a,float b,float f){return a+(b-a)*f;}
    @Override public void target(AmbientComponents.Item v,float scale,float dy,int ms){
        boolean focus=v.isFocused() && v.isEnabled(), press=v.isPressed() && focus;
        float s=v.getScaleX(),y=v.getTranslationY(),z=v.getTranslationZ();
        boolean still=instant() || ms==0;
        float next=still ? 1 : press && v.card ? 1+(AmbientTokens.SCALE-1)*AmbientTokens.PRESSED_GAIN : scale;
        float lift=still ? 0 : press && v.card ? dy*AmbientTokens.PRESSED_LIFT : dy;
        float shadow=focus && !still ? t.px(AmbientTokens.SHADOW) : 0;
        if(!v.card && !v.isPressed() && v.kind==AmbientComponents.Kind.NAV && !still){
            ms=AmbientTokens.Motion.NAV.ms;
            lift=focus ? -t.px(AmbientTokens.HERO_INFO_SHIFT) : 0;
        }
        final float targetY=lift;
        run(v,ms,f->{v.setScaleX(mix(s,next,f));v.setScaleY(v.getScaleX());
            v.setTranslationY(mix(y,targetY,f));v.setTranslationZ(mix(z,shadow,f));},null);
        if(focus)reveal(v);
    }
    void reveal(View item){
        for(ViewParent p=item.getParent();p instanceof ViewGroup;p=p.getParent()){
            if(p instanceof HorizontalScrollView || p instanceof ScrollView){
                ViewGroup port=(ViewGroup)p;
                if(item.getWidth()==0 || port.getWidth()==0){
                    item.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
                        public void onLayoutChange(View v,int l,int top,int r,int b,int ol,int ot,int or,int ob){
                            v.removeOnLayoutChangeListener(this);if(v.isFocused() && !closed)reveal(v);
                        }
                    });return;
                }
                // Layout coordinates, independent of current animation transforms.
                int left=0,top=0;
                for(View v=item;v!=port;v=(View)v.getParent()){left+=v.getLeft();top+=v.getTop();}
                boolean horizontal=p instanceof HorizontalScrollView;
                int start=horizontal ? left : top, size=horizontal ? item.getWidth() : item.getHeight();
                int extent=horizontal ? port.getWidth() : port.getHeight();
                int offset=horizontal ? port.getScrollX() : port.getScrollY();
                int margin=(int)Math.ceil(size*(AmbientTokens.SCALE-1)/2)+(horizontal ? 0 : t.px(AmbientTokens.LIFT));
                int target=Math.max(start+size+margin-extent,Math.min(offset,start-margin));
                scroll(port,horizontal,target);return;
            }
        }
    }
    void scroll(ViewGroup port,boolean horizontal,int dest){
        if(port.getChildCount()==0)return;
        View child=port.getChildAt(0);
        int max=horizontal ? child.getWidth()-port.getWidth() : child.getHeight()-port.getHeight();
        int end=Math.max(0,Math.min(dest,max)),current=horizontal ? port.getScrollX() : port.getScrollY();
        int extent=horizontal?port.getWidth():port.getHeight();
        int start=Math.abs(end-current)>2*extent ? end-Integer.signum(end-current)*extent : current;
        cancel(port);if(end==start)return;
        run(port,AmbientTokens.Motion.SHELF.ms,f->{int value=Math.round(mix(start,end,f));
            port.scrollTo(horizontal?value:port.getScrollX(),horizontal?port.getScrollY():value);},null);
    }
    void shift(View v,boolean side,float from,float to,int ms,Runnable end){
        Frame frame=f->{float n=mix(from,to,f);if(side)v.setTranslationX(n);else v.setTranslationY(n);};
        frame.at(0);run(v,ms,frame,end);
    }
    void updateHeroText(TextView... fields) {
        if (instant()) return;
        for (TextView field : fields) {
            float start = Math.min(field.getAlpha(), AmbientTokens.HERO_ALPHA);
            float offset = field.getTranslationY() == 0 ? t.px(AmbientTokens.HERO_INFO_SHIFT) : field.getTranslationY();
            run(field, AmbientTokens.Motion.HERO.ms, fraction -> {
                field.setAlpha(mix(start, 1, fraction));
                field.setTranslationY(mix(offset, 0, fraction));
            }, null);
        }
    }
    void leave(View root){
        for(Hero hero:heroes.toArray(new Hero[0])){
            for(ViewParent node=hero.art.getParent();node instanceof View;node=node.getParent())
                if(node==root){hero.close();break;}
        }
        cancel(root);
        root.setTranslationX(0);root.setTranslationY(0);
    }
    @Override public void close(){closed=true;for(Hero hero:heroes.toArray(new Hero[0]))hero.close();for(Object key:tracks.keySet().toArray())cancel(key);}

    interface Request {void cancel();}
    interface Result {void accept(Drawable image);}
    interface Loader {Request load(String stableId,Result result);}
    /** Bind on focus. Loader uses the host's local cached art; background completions are marshalled to UI. */
    final class Hero implements AutoCloseable,View.OnAttachStateChangeListener {
        final TextView title,info;final ImageView art;
        private Request pending;
        private long generation;
        Hero(TextView title,TextView info,ImageView art){this.title=title;this.info=info;this.art=art;}
        void bind(String id,String name,String details,Drawable fallback,Loader loader){
            if(closed)return;
            if(pending!=null){generation++;pending.cancel();pending=null;}
            generation++;if(heroes.add(this))art.addOnAttachStateChangeListener(this);
            long ticket=generation;
            title.setText(name);info.setText(details);art.setImageDrawable(fallback);cancel(art);art.setAlpha(1f);art.setTranslationY(0);
            if(fallback!=null)enter(art,AmbientTokens.HERO_ART_SHIFT);
            enter(title,AmbientTokens.HERO_INFO_SHIFT);enter(info,AmbientTokens.HERO_INFO_SHIFT);
            if(loader!=null)pending=loader.load(id,image->{
                Runnable apply=()->{if(!closed && generation==ticket && image!=null){art.setImageDrawable(image);enter(art,AmbientTokens.HERO_ART_SHIFT);}};
                if(Looper.myLooper()==Looper.getMainLooper())apply.run();else art.post(apply);
            });
        }
        private void enter(View v,int shift){
            float start=Math.min(v.getAlpha(),AmbientTokens.HERO_ALPHA);
            float dy=v.getTranslationY()==0?t.px(shift):v.getTranslationY();
            run(v,AmbientTokens.Motion.HERO.ms,f->{v.setAlpha(mix(start,1,f));v.setTranslationY(mix(dy,0,f));},null);
        }
        @Override public void onViewAttachedToWindow(View v){}
        @Override public void onViewDetachedFromWindow(View v){close();}
        @Override public void close(){
            heroes.remove(this);art.removeOnAttachStateChangeListener(this);
            generation++;if(pending!=null){pending.cancel();pending=null;}
            for(View v:new View[]{title,info,art}){cancel(v);v.setAlpha(1);v.setTranslationY(0);}
        }
    }
}
