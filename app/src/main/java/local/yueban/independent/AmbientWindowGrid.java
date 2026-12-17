package local.yueban.independent;

import android.graphics.Rect;
import android.view.*;
import android.widget.*;
import java.util.*;

/** One viewport plus overscan; distant selection mounts one target, never all preceding rows. */
final class AmbientWindowGrid extends ScrollView {
    interface Items {
        int count();
        int indexOf(String id);
        AmbientComponents.Item create(int index);
    }
    final AmbientMotion motion;
    private final Items data;
    private final FrameLayout canvas;
    private final Map<Integer,AmbientComponents.Item> live=new HashMap<>();
    private int columns,cell,height,gap,pad,stride,total;
    AmbientWindowGrid(AmbientComponents components,AmbientMotion motion,Items data){
        super(components.context);this.motion=motion;this.data=data;
        canvas=new FrameLayout(getContext());canvas.setClipChildren(false);
        addView(canvas);setVerticalScrollBarEnabled(false);setSmoothScrollingEnabled(false);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
    }
    @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect r){return 0;}
    @Override protected void onMeasure(int w,int h){
        int width=MeasureSpec.getSize(w);
        gap=motion.t.px(AmbientTokens.GAP);pad=motion.t.px(AmbientTokens.GAP);
        columns=Math.max(1,Math.min(AmbientTokens.COLUMNS,(width-2*pad+gap)/(motion.t.px(AmbientTokens.MIN_CELL)+gap)));
        cell=Math.max(1,(width-2*pad-(columns-1)*gap)/columns);height=Math.max(1,cell*9/16);stride=height+gap;
        total=2*pad+Math.max(0,(data.count()+columns-1)/columns*stride-gap);
        canvas.setMinimumHeight(total);
        window(getScrollY(),MeasureSpec.getSize(h));super.onMeasure(w,h);
    }
    private void place(int i,View v){
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)v.getLayoutParams();
        int x=pad+(i%columns)*(cell+gap), y=pad+(i/columns)*stride;
        if(lp==null || lp.width!=cell || lp.height!=height || lp.leftMargin!=x || lp.topMargin!=y){
            lp=new FrameLayout.LayoutParams(cell,height);lp.leftMargin=x;lp.topMargin=y;
            if(v.getParent()==null)canvas.addView(v,lp);else v.setLayoutParams(lp);
        }
    }
    private AmbientComponents.Item mount(int i){
        AmbientComponents.Item v=live.get(i);
        if(v==null){
            v=data.create(i);live.put(i,v);
            v.setOnKeyListener((view,k,event)->{
                if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
                int at=data.indexOf((String)view.getTag()),next=at;
                if(at<0)return false;
                switch(k){
                    case KeyEvent.KEYCODE_DPAD_LEFT: if(at%columns!=0)next--;break;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: if(at%columns!=columns-1)next++;break;
                    case KeyEvent.KEYCODE_DPAD_UP: if(at<columns)return false;next-=columns;break;
                    case KeyEvent.KEYCODE_DPAD_DOWN:
                        if((at/columns+1)*columns>=data.count())return false;
                        next=Math.min(at+columns,data.count()-1);break;
                    default:return false;
                }
                if(next!=at && next>=0 && next<data.count())focusIndex(next);
                return true;
            });
        }
        place(i,v);return v;
    }
    private void window(int scroll,int extent){
        if(stride<=0)return;
        int first=Math.max(0,(scroll-pad)/stride-1)*columns;
        int last=Math.min(data.count(),(Math.max(0,scroll+extent-pad)/stride+2)*columns);
        Iterator<Map.Entry<Integer,AmbientComponents.Item>> it=live.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<Integer,AmbientComponents.Item> e=it.next();
            if((e.getKey()<first || e.getKey()>=last) && !e.getValue().hasFocus()){
                motion.cancel(e.getValue());canvas.removeView(e.getValue());it.remove();
            }
        }
        for(int i=first;i<last;i++)mount(i);
    }
    @Override protected void onScrollChanged(int x,int y,int ox,int oy){super.onScrollChanged(x,y,ox,oy);window(y,getHeight());}
    boolean focusId(String id){int i=id==null?-1:data.indexOf(id);return i>=0 && i<data.count() && focusIndex(i);}
    private boolean focusIndex(int i){
        if(columns==0)return false;
        AmbientComponents.Item v=mount(i);
        // The target can be outside the previously attached window.
        int x=pad+i%columns*(cell+gap),y=pad+i/columns*stride;
        v.measure(MeasureSpec.makeMeasureSpec(cell,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(height,MeasureSpec.EXACTLY));
        v.layout(x,y,x+cell,y+height);
        if(!v.isEnabled() || !v.requestFocus())return false;
        motion.reveal(v);return true;
    }
    void refresh(String preferred,String neighbour){
        motion.cancel(this);for(View v:live.values())motion.cancel(v);
        canvas.removeAllViews();live.clear();
        if(columns>0){window(getScrollY(),getHeight());
            if(!focusId(preferred) && !focusId(neighbour) && data.count()>0)focusIndex(0);}
        requestLayout();
    }
    int attachedCells(){return live.size();}
}
