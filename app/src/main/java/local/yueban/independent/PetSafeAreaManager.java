package local.yueban.independent;
import android.graphics.Rect;
import android.view.*;
import android.widget.TextView;
import java.util.*;
/** Uses actual laid-out clock whitespace; never changes the dashboard geometry. */
final class PetSafeAreaManager {
 static Rect find(View root,View area,int preference){
  Rect bounds=new Rect();if(area==null||!area.getLocalVisibleRect(bounds))return new Rect();
  ((ViewGroup)root).offsetDescendantRectToMyCoords(area,bounds);
  int margin=Math.round(10*root.getResources().getDisplayMetrics().density);bounds.inset(margin,margin);
  List<Rect> obstacles=new ArrayList<>();collect(root,area,obstacles,margin);
  int ideal=Math.round(124*root.getResources().getDisplayMetrics().density);
  for(int size=ideal;size>=Math.round(64*root.getResources().getDisplayMetrics().density);size-=Math.max(1,margin)){
   int h=Math.round(size*.9f);if(h>bounds.height())continue;
   for(int n=0;n<=bounds.width()-size;n+=Math.max(1,margin)){
    int x=preference==1?bounds.left+n:bounds.right-size-n;
    Rect candidate=new Rect(x,bounds.bottom-h,x+size,bounds.bottom);
    if(clear(candidate,obstacles)){
     Rect lane=new Rect(candidate);for(int d=margin;d<=size/2;d+=margin){Rect expanded=new Rect(Math.max(bounds.left,candidate.left-d),candidate.top,Math.min(bounds.right,candidate.right+d),candidate.bottom);if(!clear(expanded,obstacles))break;lane=expanded;}return lane;
    }
   }
  }return new Rect();
 }
 static boolean clear(Rect r,List<Rect> obstacles){for(Rect o:obstacles)if(Rect.intersects(r,o))return false;return true;}
 static Rect textBounds(TextView text,View root){
  Rect visible=new Rect();if(!text.getLocalVisibleRect(visible))return visible;
  android.text.Layout layout=text.getLayout();
  if(layout!=null){float left=Float.MAX_VALUE,right=0;for(int i=0;i<layout.getLineCount();i++){left=Math.min(left,layout.getLineLeft(i));right=Math.max(right,layout.getLineRight(i));}
   int x=text.getCompoundPaddingLeft()-text.getScrollX();visible.left=Math.max(visible.left,x+(int)Math.floor(left));visible.right=Math.min(visible.right,x+(int)Math.ceil(right));}
  ((ViewGroup)root).offsetDescendantRectToMyCoords(text,visible);return visible;
 }
 private static void collect(View root,View v,List<Rect> out,int margin){
  if(v.getVisibility()!=View.VISIBLE)return;
  if(v instanceof TextView||v.isFocusable()){Rect r=new Rect();if(v.getLocalVisibleRect(r)){if(v instanceof TextView&&!v.isFocusable())r=textBounds((TextView)v,root);else ((ViewGroup)root).offsetDescendantRectToMyCoords(v,r);r.inset(-margin,-margin);out.add(r);}return;}
  if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)collect(root,g.getChildAt(i),out,margin);}
 }
}
