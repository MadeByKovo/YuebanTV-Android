package local.yueban.independent;

import android.graphics.Rect;
import android.view.KeyEvent;
import android.view.View;
import java.util.List;

/** Moves between visual rows without restoring unrelated historical selections. */
final class FocusNavigation {
 static boolean move(List<List<View>> rows, View current, int key) {
  boolean vertical=key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN;
  if(!vertical&&key!=KeyEvent.KEYCODE_DPAD_LEFT&&key!=KeyEvent.KEYCODE_DPAD_RIGHT)return false;
  int row=-1,col=-1;
  for(int i=0;i<rows.size();i++){int index=rows.get(i).indexOf(current);if(index>=0){row=i;col=index;break;}}
  if(row<0)return false;
  int step=(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_LEFT)?-1:1;
  if(!vertical){
   for(int i=col+step;i>=0&&i<rows.get(row).size();i+=step){View v=rows.get(row).get(i);if(eligible(v)){v.requestFocus();break;}}
   return true;
  }
  Rect source=new Rect();current.getGlobalVisibleRect(source);
  int[] location=new int[2];current.getLocationOnScreen(location);
  int x=source.isEmpty()?location[0]+current.getWidth()/2:source.centerX();
  for(int r=row+step;r>=0&&r<rows.size();r+=step){
   View best=null;int distance=Integer.MAX_VALUE;
   for(View v:rows.get(r)){
    Rect bounds=new Rect();if(!eligible(v)||!v.getGlobalVisibleRect(bounds)||bounds.isEmpty())continue;
    int delta=Math.abs(bounds.centerX()-x);
    if(delta<distance){distance=delta;best=v;}
   }
   if(best!=null){best.requestFocus();return true;}
  }
  return true;
 }
 private static boolean eligible(View v){return v.isShown()&&v.isEnabled()&&v.isFocusable();}
}
