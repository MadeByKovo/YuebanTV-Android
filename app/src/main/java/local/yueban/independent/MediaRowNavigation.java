package local.yueban.independent;
import android.view.KeyEvent;
import android.view.View;
import java.util.*;

/** Media-only row navigation: offscreen vertical rows remain reachable in a ScrollView. */
final class MediaRowNavigation {
 static boolean move(List<List<View>> rows,View current,int key,Map<String,String> memory,String scope){
  boolean vertical=key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN;
  if(!vertical&&key!=KeyEvent.KEYCODE_DPAD_LEFT&&key!=KeyEvent.KEYCODE_DPAD_RIGHT)return false;
  int r=-1,c=-1;for(int i=0;i<rows.size();i++){int found=rows.get(i).indexOf(current);if(found>=0){r=i;c=found;break;}}if(r<0)return false;
  memory.put(rowKey(rows.get(r),scope),String.valueOf(current.getTag()));int step=key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1;
  if(!vertical){for(int i=c+step;i>=0&&i<rows.get(r).size();i+=step){View v=rows.get(r).get(i);if(eligible(v)){v.requestFocus();memory.put(rowKey(rows.get(r),scope),String.valueOf(v.getTag()));break;}}return true;}
  int[] location=new int[2];current.getLocationOnScreen(location);int center=location[0]+current.getWidth()/2;
  for(int row=r+step;row>=0&&row<rows.size();row+=step){List<View> targets=rows.get(row);String remembered=memory.get(rowKey(targets,scope));View best=null;int distance=Integer.MAX_VALUE;
   for(View target:targets){if(!eligible(target))continue;if(String.valueOf(target.getTag()).equals(remembered)){best=target;break;}target.getLocationOnScreen(location);int delta=Math.abs(location[0]+target.getWidth()/2-center);if(delta<distance){distance=delta;best=target;}}
   if(best!=null){best.requestFocus();best.requestRectangleOnScreen(new android.graphics.Rect(0,0,best.getWidth(),best.getHeight()),true);memory.put(rowKey(targets,scope),String.valueOf(best.getTag()));return true;}
  }return true;
 }
 private static boolean eligible(View v){return v.isShown()&&v.isEnabled()&&v.isFocusable();}
 private static String rowKey(List<View> row,String scope){if(row.isEmpty())return scope+":empty";String tag=String.valueOf(row.get(0).getTag());return scope+":"+(tag.startsWith("media:collection:")?"cards":tag);}
}
