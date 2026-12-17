package local.yueban.independent;

import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.ArrayDeque;

/** Per-scene navigation state; keys come from the release host. Bundle is transient Activity state. */
final class AmbientNavigation implements AutoCloseable {
    enum Layer { DRAWER, QUICK, SIDE }
    private static final class Scope {
        final String key;final View view;final Layer layer;
        Scope(String key,View view,Layer layer){this.key=key;this.view=view;this.layer=layer;}
    }
    final AmbientScene scene;final AmbientMotion motion;
    final Bundle state;
    private Scope page;
    private final ArrayDeque<Scope> stack=new ArrayDeque<>();
    private boolean closing;
    private long revision;
    AmbientNavigation(AmbientScene scene,AmbientMotion motion,Bundle saved){
        this.scene=scene;this.motion=motion;state=saved==null?new Bundle():saved.deepCopy();
    }
    private Scope active(){return stack.isEmpty()?page:stack.peek();}
    private Bundle record(String key){
        Bundle b=state.getBundle("scope/"+key);
        if(b==null){b=new Bundle();state.putBundle("scope/"+key,b);}return b;
    }
    interface Factory {
        View make(String key,Layer layer,Bundle restoredContext);
        String first(String key);
    }
    /** Recreate from save() with current data. Removed routes/layers are omitted by the factory. */
    boolean resume(Factory factory){
        String key=pageId();if(key==null || page!=null)return false;
        View root=factory.make(key,null,context(key));if(root==null)return false;
        revision++;page=new Scope(key,root,null);scene.content.addView(root,-1,-1);scene.overview("home".equals(key));
        java.util.ArrayList<String> ids=state.getStringArrayList("layers");
        if(ids!=null)for(String id:ids){
            String type=record(id).getString("type");if(type==null)break;
            Layer layer=Layer.valueOf(type);View panel=factory.make(id,layer,context(id));
            if(panel==null)break;
            stack.push(new Scope(id,panel,layer));
        }
        syncLayers();mountLayer(stack.peek());ready(active(),factory.first(active().key));return true;
    }
    void context(String section,String filter,String search){
        Bundle b=record(page.key);b.putString("section",section);b.putString("filter",filter);b.putString("search",search);
    }
    Bundle context(String key){return new Bundle(record(key));}
    String pageId(){return state.getString("page");}
    private static View port(View v,View boundary){
        for(View at=v;at!=null;at=at.getParent() instanceof View?(View)at.getParent():null){
            if(at instanceof ScrollView || at instanceof HorizontalScrollView)return at;
            if(at==boundary)break;
        }return null;
    }
    private static int coordinate(View v,View port,boolean horizontal){
        int pos=0;
        while(v!=port){pos+=horizontal?v.getLeft():v.getTop();v=(View)v.getParent();}
        return pos;
    }
    private void remember(Scope s){
        if(s==null)return;
        View v=s.view.findFocus();
        if(v==null || !(v.getTag() instanceof String))return;
        Bundle b=record(s.key);b.putString("item",(String)v.getTag());
        View p=port(v,s.view);
        if(p!=null){b.putInt("x",p.getScrollX());b.putInt("y",p.getScrollY());
            b.putInt("anchorX",coordinate(v,p,true)-p.getScrollX());
            b.putInt("anchorY",coordinate(v,p,false)-p.getScrollY());}
        if(v.getParent() instanceof ViewGroup){
            ViewGroup row=(ViewGroup)v.getParent();int pos=row.indexOfChild(v);
            b.remove("near");
            for(int step:new int[]{1,-1}){
                int i=pos+step;
                if(i>=0 && i<row.getChildCount() && row.getChildAt(i).getTag() instanceof String){
                    b.putString("near",(String)row.getChildAt(i).getTag());break;}
            }
        }
    }
    Bundle save(){remember(active());return state.deepCopy();}
    private boolean byId(View root,String id){
        if(id==null)return false;
        if(root instanceof AmbientWindowGrid && ((AmbientWindowGrid)root).focusId(id))return true;
        View v=root.findViewWithTag(id);
        if(v!=null && v.isShown() && v.isEnabled() && v.isFocusable() && v.requestFocus())return true;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                View child=group.getChildAt(i);
                if(child instanceof ViewGroup && !(child instanceof AmbientComponents.Item) && byGrid(child,id))return true;
            }
        }return false;
    }
    private boolean byGrid(View v,String id){
        if(v instanceof AmbientWindowGrid)return ((AmbientWindowGrid)v).focusId(id);
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)if(!(g.getChildAt(i) instanceof AmbientComponents.Item) && byGrid(g.getChildAt(i),id))return true;}
        return false;
    }
    private void restore(Scope s,String fallback){
        if(active()!=s)return;
        Bundle b=record(s.key);String id=b.getString("item");
        boolean same=byId(s.view,id);
        if(!same && !byId(s.view,b.getString("near")) && !byId(s.view,fallback)){
            for(View v:s.view.getFocusables(View.FOCUS_FORWARD))
                if(v.getTag() instanceof String && v.isEnabled() && v.requestFocus())break;
        }
        View v=s.view.findFocus();
        if(v!=null){
            View p=port(v,s.view);
            if(same && p!=null && b.containsKey("x")){motion.cancel(p);p.scrollTo(p instanceof HorizontalScrollView ? coordinate(v,p,true)-b.getInt("anchorX"):0,
                    p instanceof ScrollView ? coordinate(v,p,false)-b.getInt("anchorY"):0);}
            motion.reveal(v);
        }
    }
    private void ready(Scope s,String fallback){
        // Restore synchronously if geometry exists, otherwise on the first layout only.
        if(s.view.isLaidOut() && !s.view.isLayoutRequested()){restore(s,fallback);return;}
        long token=revision;
        restore(s,fallback);
        View initial=s.view.findFocus();
        s.view.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
            public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){
                v.removeOnLayoutChangeListener(this);if(revision==token && (v.findFocus()==initial || v.findFocus()==null))restore(s,fallback);
            }});
    }
    void page(String key,View view,String first){
        remember(active());revision++;
        for(Scope s:stack)motion.leave(s.view);
        stack.clear();closing=false;state.remove("layers");scene.operation(null);
        if(page!=null)motion.leave(page.view);
        scene.content.removeAllViews();scene.content.addView(view,-1,-1);
        scene.overview("home".equals(key));page=new Scope(key,view,null);state.putString("page",key);
        motion.shift(view,false,motion.t.px(AmbientTokens.PAGE_SHIFT),0,AmbientTokens.Motion.PAGE.ms,null);
        ready(page,first);
    }
    private void mountLayer(Scope scope){
        scene.operation(scope==null?null:scope.view);
        if(scope==null || scope.layer==Layer.DRAWER)return;
        boolean quick=scope.layer==Layer.QUICK;
        int safeWidth=motion.t.width-scene.operations.getPaddingLeft()-scene.operations.getPaddingRight();
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(safeWidth,motion.t.px(quick?AmbientTokens.QUICK_WIDTH:AmbientTokens.SIDE_WIDTH)),
            quick?-2:-1,Gravity.TOP|Gravity.END);
        lp.topMargin=Math.max(0,motion.t.px(quick?AmbientTokens.QUICK_TOP:AmbientTokens.SIDE_TOP)-scene.operations.getPaddingTop());
        scope.view.setLayoutParams(lp);
    }
    void open(String key,Layer type,View panel,String first){
        Scope old=active();boolean reverse=!stack.isEmpty() && old.view==panel;
        if(!reverse){remember(old);if(old!=null)motion.leave(old.view);}
        revision++;closing=false;
        if(!reverse){stack.push(new Scope(key,panel,type));record(key).putString("type",type.name());mountLayer(stack.peek());}
        syncLayers();
        boolean side=type!=Layer.DRAWER;
        float from=reverse ? (side?panel.getTranslationX():panel.getTranslationY()) : motion.t.px(side?AmbientTokens.SIDE_SHIFT:AmbientTokens.DRAWER_SHIFT);
        motion.shift(panel,side,from,0,(type==Layer.DRAWER?AmbientTokens.Motion.DRAWER:AmbientTokens.Motion.LAYER_IN).ms,null);
        ready(active(),first);
    }
    private void syncLayers(){
        java.util.ArrayList<String> ids=new java.util.ArrayList<>();
        java.util.Iterator<Scope> it=stack.descendingIterator();while(it.hasNext())ids.add(it.next().key);
        state.putStringArrayList("layers",ids);
    }
    boolean back(String fallback){
        if(stack.isEmpty())return false;
        if(closing)return true;
        closing=true;long ticket=++revision;Scope out=stack.peek();remember(out);
        boolean side=out.layer!=Layer.DRAWER;
        motion.shift(out.view,side,side?out.view.getTranslationX():out.view.getTranslationY(),motion.t.px(side?AmbientTokens.SIDE_SHIFT:AmbientTokens.DRAWER_SHIFT),
            (out.layer==Layer.DRAWER?AmbientTokens.Motion.DRAWER:AmbientTokens.Motion.LAYER_OUT).ms,()->{
                if(ticket!=revision)return;
                stack.pop();closing=false;syncLayers();
                Scope next=active();mountLayer(stack.isEmpty()?null:next);ready(next,fallback);
            });return true;
    }
    @Override public void close(){revision++;stack.clear();page=null;motion.close();}
}
