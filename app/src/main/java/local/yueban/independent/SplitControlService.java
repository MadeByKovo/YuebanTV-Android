package local.yueban.independent;
import android.accessibilityservice.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.view.accessibility.*;
import android.widget.Toast;
import java.util.*;
/** Explicit controls for the two visible split tasks. */
public final class SplitControlService extends AccessibilityService {
 static SplitControlService current;
 private final Handler handler=new Handler(Looper.getMainLooper());
 private boolean switching;
 private SplitFocusOverlay focusOverlay;
 private final Runnable refreshOutline=()->{AccessibilityWindowInfo[] p=pair();if(p==null){if(focusOverlay!=null)focusOverlay.hide();return;}int selected=p[0].isFocused()?0:p[1].isFocused()?1:-1;if(selected<0){if(focusOverlay!=null)focusOverlay.hide();return;}Rect b=new Rect();p[selected].getBoundsInScreen(b);if(focusOverlay==null)focusOverlay=new SplitFocusOverlay(this);focusOverlay.show(b,"正在操作："+(selected==0?"悦伴":SplitPartner.label(this)));};
 private long missingSince;
 private boolean layoutReady,adjustingRatio;
 private int restoreAttempts;
 private final Runnable checkRotation=new Runnable(){public void run(){if(rawPair()!=null){missingSince=0;SplitRotation.enter(SplitControlService.this);syncLayout();}else{long now=android.os.SystemClock.uptimeMillis();if(missingSince==0)missingSince=now;if(now-missingSince>=1500){SplitRotation.exit(SplitControlService.this);layoutReady=false;restoreAttempts=0;}else handler.postDelayed(this,500);}}};
 @Override protected void onServiceConnected(){AccessibilityStatusProvider.connected(SplitControlService.class);current=this;handler.postDelayed(checkRotation,600);handler.removeCallbacks(refreshOutline);handler.postDelayed(refreshOutline,150);}
 @Override public boolean onUnbind(android.content.Intent intent){AccessibilityStatusProvider.disconnected(SplitControlService.class);return super.onUnbind(intent);}
 @Override public void onDestroy(){AccessibilityStatusProvider.disconnected(SplitControlService.class);if(focusOverlay!=null)focusOverlay.hide();SplitRotation.exit(this);if(current==this)current=null;handler.removeCallbacksAndMessages(null);super.onDestroy();}
 @Override public void onInterrupt(){}
 @Override public void onAccessibilityEvent(AccessibilityEvent e){handler.removeCallbacks(checkRotation);handler.postDelayed(checkRotation,600);handler.removeCallbacks(refreshOutline);handler.postDelayed(refreshOutline,150);}
 private Runnable careNavigation;

 void enterCarePage(int displayId, String[] labels) {
  if (careNavigation != null) handler.removeCallbacks(careNavigation);
  careNavigation = new Runnable() {
   int attempts;
   public void run() {
    List<AccessibilityWindowInfo> windows = Build.VERSION.SDK_INT >= 30
        ? getWindowsOnAllDisplays().get(displayId) : getWindows();
    if (windows != null) for (AccessibilityWindowInfo window : windows) {
     if (!window.isActive()) continue;
     AccessibilityNodeInfo root = window.getRoot();
     if (root == null || !"com.samsung.android.lool".contentEquals(String.valueOf(root.getPackageName()))) continue;
     for (String label : labels) {
      for (AccessibilityNodeInfo node : root.findAccessibilityNodeInfosByText(label)) {
       if (!label.contentEquals(String.valueOf(node.getText()))) continue;
       while (node != null && !node.isClickable()) node = node.getParent();
       if (node != null && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
      }
     }
    }
    if (++attempts < 20) handler.postDelayed(this, 200);
    else message("请在设备维护中选择「" + labels[0] + "」");
   }
  };
  handler.postDelayed(careNavigation, 150);
 }
 private AccessibilityWindowInfo[] rawPair(){AccessibilityWindowInfo left=null,right=null;
  for(AccessibilityWindowInfo w:getWindows()){if(w.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION)continue;AccessibilityNodeInfo root=w.getRoot();if(root==null)continue;String pkg=String.valueOf(root.getPackageName());root.recycle();if(pkg.equals(getPackageName()))left=w;else if(pkg.equals(SplitPartner.packageName(this)))right=w;}
  if(left==null||right==null){android.util.Log.i("YuebanSplit","pair missing own="+(left!=null)+" partner="+(right!=null));return null;}Rect l=new Rect(),r=new Rect();left.getBoundsInScreen(l);right.getBoundsInScreen(r);
  if(l.isEmpty()||r.isEmpty()||Rect.intersects(l,r))return null;
  return new AccessibilityWindowInfo[]{left,right};
 }
 private AccessibilityWindowInfo[] pair(){AccessibilityWindowInfo[] p=rawPair();if(p==null)return null;Rect a=new Rect(),b=new Rect();p[0].getBoundsInScreen(a);p[1].getBoundsInScreen(b);return Math.abs(a.centerY()-b.centerY())<=Math.min(a.height(),b.height())/3?p:null;}
 private final GamepadMapping gamepadMapping=new GamepadMapping();
 @Override protected boolean onKeyEvent(KeyEvent e){
  if(gamepadMapping.handle(this,e))return true;
  int key=getSharedPreferences("split",0).getInt("switch_key",KeyEvent.KEYCODE_FORWARD_DEL);
  if(e.getKeyCode()!=key)return false;
  if(e.getAction()==KeyEvent.ACTION_UP){if(switching){switching=false;return true;}return false;}
  if(e.getRepeatCount()>0)return switching;
  if(pair()==null)return false;switching=true;switchWindow();return true;
 }
 void switchWindow(){
  AccessibilityWindowInfo[] p=pair();if(p==null){message("请先进入悦伴和所选应用的左右分屏");return;}
  boolean toPartner=p[0].isFocused();
  try{
   if(toPartner){android.content.Intent i=getPackageManager().getLaunchIntentForPackage(SplitPartner.packageName(this));if(i==null){message("所选应用无法打开");return;}i.setFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(i);}
   else{SplitHomeActivity activity=SplitHomeActivity.current;if(activity==null||activity.isDestroyed()||!activity.isInMultiWindowMode()){message("未找到悦伴分屏窗口，请重新打开分屏");return;}((android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE)).moveTaskToFront(activity.getTaskId(),0);}

  }catch(RuntimeException e){message("系统未允许切换窗口");return;}
  handler.postDelayed(()->{AccessibilityWindowInfo[] now=pair();if(now==null){message("系统已离开左右分屏，请重新打开");return;}boolean ok=toPartner?now[1].isFocused():now[0].isFocused();message(ok?"正在操作"+(toPartner?SplitPartner.label(this):"悦伴"):"窗口切换未生效");},350);
 }
 void ratio(float leftFraction){layoutReady=true;adjustRatio(leftFraction);}
 private void adjustRatio(float leftFraction){AccessibilityWindowInfo[] p=pair();if(p==null){message("请先进入左右分屏");return;}Rect a=new Rect(),b=new Rect();p[0].getBoundsInScreen(a);p[1].getBoundsInScreen(b);if(a.left>b.left){message("请先用系统分屏菜单交换位置，让悦伴位于左侧");return;}
  AccessibilityWindowInfo divider=null;for(AccessibilityWindowInfo w:getWindows())if(w.getType()==AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER){divider=w;break;}
  if(divider==null){message("未找到系统分隔条，请拖动两窗之间的分隔条");return;}
  Rect d=new Rect();divider.getBoundsInScreen(d);if(d.width()>d.height()){message("当前不是左右分屏");return;}
  float x=a.left+(b.right-a.left)*Math.max(.33f,Math.min(.67f,leftFraction));Path path=new Path();path.moveTo(d.centerX(),d.centerY());path.lineTo(x,d.centerY());
  GestureDescription.Builder builder=new GestureDescription.Builder();if(Build.VERSION.SDK_INT>=30)builder.setDisplayId(divider.getDisplayId());builder.addStroke(new GestureDescription.StrokeDescription(path,0,400));
  adjustingRatio=true;
  if(!dispatchGesture(builder.build(),new GestureResultCallback(){
   @Override public void onCompleted(GestureDescription g){handler.postDelayed(()->{adjustingRatio=false;layoutReady=true;rememberLayout();},800);}
   @Override public void onCancelled(GestureDescription g){adjustingRatio=false;message("系统取消了比例调整，请手动拖动分隔条");}
  },null)){adjustingRatio=false;message("系统未接受比例调整");}

 }
 private float visibleFraction(){AccessibilityWindowInfo[] p=pair();if(p==null)return -1;Rect a=new Rect(),b=new Rect();p[0].getBoundsInScreen(a);p[1].getBoundsInScreen(b);if(a.left>=b.left)return -1;return ((a.right+b.left)/2f-a.left)/(b.right-a.left);}
 private void rememberLayout(){float value=visibleFraction();if(value>0)SplitLayout.save(this,value);}
 private void syncLayout(){
  if(adjustingRatio)return;float actual=visibleFraction();if(actual<0)return;
  if(!layoutReady){float saved=SplitLayout.read(this);if(Math.abs(actual-saved)>.015f&&restoreAttempts<2){restoreAttempts++;adjustRatio(saved);return;}layoutReady=true;}
  rememberLayout();
 }
 private void message(String s){handler.removeCallbacks(refreshOutline);handler.postDelayed(refreshOutline,100);android.util.Log.i("YuebanSplit",s);Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
}
