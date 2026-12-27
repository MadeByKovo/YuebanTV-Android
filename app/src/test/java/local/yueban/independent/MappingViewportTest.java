package local.yueban.independent;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,qualifiers="w640dp-h360dp-land-xxhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
public class MappingViewportTest {
 private ActivityController<RemoteLearningActivity> launch(){
  Intent intent=new Intent(RuntimeEnvironment.getApplication(),RemoteLearningActivity.class)
       .putExtra("poster-control-glass",true);
  ActivityController<RemoteLearningActivity> c=Robolectric.buildActivity(RemoteLearningActivity.class,intent).setup().visible().windowFocusChanged(true);
  c.get().getWindow().getDecorView().findViewWithTag("map-edit").performClick();
  return c;
 }
 private ViewGroup draw(RemoteLearningActivity activity,int w,int h,String name)throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  ViewGroup root=(ViewGroup)((ViewGroup)activity.findViewById(android.R.id.content)).getChildAt(0);
  Bitmap bitmap=AmbientFoundationTest.draw(root,w,h);
  if(name!=null)AmbientFoundationTest.capture(bitmap,name);
  bitmap.recycle();
  return root;
 }
 private void visible(ViewGroup root,String tag){
  View v=root.findViewWithTag(tag);
  assertNotNull(tag,v);
  assertTrue(tag,v.getWidth()>0&&v.getHeight()>0);
  Rect bounds=new Rect();
  v.getDrawingRect(bounds);root.offsetDescendantRectToMyCoords(v,bounds);
  assertTrue(tag+":"+bounds,new Rect(0,0,root.getWidth(),root.getHeight()).contains(bounds));
  for(ViewGroup parent=(ViewGroup)v.getParent();parent!=root;parent=(ViewGroup)parent.getParent()){
   Rect r=new Rect();parent.getDrawingRect(r);root.offsetDescendantRectToMyCoords(parent,r);
   assertTrue(tag+" clipped "+bounds+" by "+r,r.contains(bounds));
  }
 }
 private void check(ViewGroup root){
  for(int i=0;i<15;i++){
   visible(root,"map-key:"+i);visible(root,"map-row:"+i);
   TextView card=root.findViewWithTag("map-row:"+i);
   assertTrue("card "+i,card.getLineCount()==2 && card.getLayout().getHeight()<=card.getHeight());
  }
  for(String tag:new String[]{"map-close","map-test","map-save","map-tools","map-new"})visible(root,tag);
 }
 @Test @Config(qualifiers="w360dp-h640dp-port-xxhdpi")
 public void mirroredChildStartingInPortraitRequestsLandscape(){
  int display=PhoneBasicSettingsTest.addPresentation(2);
  android.view.Display d=RuntimeEnvironment.getApplication().getSystemService(android.hardware.display.DisplayManager.class).getDisplay(display);
  Shadows.shadowOf(d).setFlags(android.view.Display.FLAG_PRESENTATION);
  Shadows.shadowOf(d).setState(android.view.Display.STATE_ON);
  Intent intent=new Intent(RuntimeEnvironment.getApplication(),RemoteLearningActivity.class)
    .putExtra("poster-control-glass",true).putExtra(RemoteLearningActivity.MIRRORED_LANDSCAPE,true);
  try(ActivityController<RemoteLearningActivity> c=Robolectric.buildActivity(RemoteLearningActivity.class,intent).setup()){
   assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,c.get().getRequestedOrientation());
  }finally{org.robolectric.shadows.ShadowDisplayManager.removeDisplay(display);}
  try(ActivityController<RemoteLearningActivity> c=Robolectric.buildActivity(RemoteLearningActivity.class,intent).setup()){
   assertNotEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,c.get().getRequestedOrientation());
  }
 }
 @Test public void mappingTakesOverOnlyTheActiveLandscapeLease()throws Exception{
  android.app.Application app=RuntimeEnvironment.getApplication();
  android.view.Display display=app.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(0);
  HomeRotation home=new HomeRotation(app,false), mapping=new HomeRotation(app,false);
  java.lang.reflect.Field owner=HomeRotation.class.getDeclaredField("target");owner.setAccessible(true);
  home.update(display,1);home.passToMapping();mapping.acceptMapping(display);
  assertNull(owner.get(home));assertSame(display,owner.get(mapping));
  mapping.passToMapping();home.acceptMapping(display);
  assertNull(owner.get(mapping));assertSame(display,owner.get(home));home.release();
  home.update(display,2);home.passToMapping();assertNull(owner.get(home));
 }
 @Test public void mirroredPhone()throws Exception{
  int display=PhoneBasicSettingsTest.addPresentation(2);
  android.view.Display d=RuntimeEnvironment.getApplication().getSystemService(android.hardware.display.DisplayManager.class).getDisplay(display);
  Shadows.shadowOf(d).setFlags(android.view.Display.FLAG_PRESENTATION);Shadows.shadowOf(d).setState(android.view.Display.STATE_ON);
  try(ActivityController<RemoteLearningActivity> c=launch()){
   RemoteLearningActivity a=c.get();
   assertTrue(MonitorLayout.enabled(a));
   assertEquals(3,a.getWindow().getAttributes().layoutInDisplayCutoutMode);
   ViewGroup root=draw(a,1920,1080,"Mapping58");
   check(root);
   root.findViewWithTag("map-row:14").performClick();
   root=draw(a,1920,1080,"Capture58");check(root);visible(root,"map-cancel-key");
   root.findViewWithTag("map-cancel-key").performClick();
   root=draw(a,1920,1080,null);
   root.findViewWithTag("map-test").performClick();check(draw(a,1920,1080,null));
  }finally{org.robolectric.shadows.ShadowDisplayManager.removeDisplay(display);}
 }
 @Test @Config(qualifiers="w1280dp-h720dp-land-mdpi") public void smallTv()throws Exception{
  try(ActivityController<RemoteLearningActivity> c=launch()){check(draw(c.get(),1280,720,"Mapping720"));}
 }
 @Test @Config(qualifiers="w960dp-h540dp-land-xhdpi") public void savedDeviceKeepsBoardVisible()throws Exception{
  android.app.Application app=RuntimeEnvironment.getApplication();
  RemoteProfiles profiles=new RemoteProfiles(app);
  java.util.Map<String,Integer> map=new java.util.HashMap<>();
  for(int i=0;i<6;i++)map.put(RemoteProfiles.TARGETS[i]+":1",RemoteProfiles.TARGETS[i]);
  profiles.save("demo","电视遥控器",map);
  AmbientStyle.select(app,4);
  try(ActivityController<RemoteLearningActivity> c=launch()){
   ViewGroup root=draw(c.get(),1920,1080,null);
   root.findViewWithTag("map-device:demo").performClick();
   root=draw(c.get(),1920,1080,"Saved58");
   check(root);assertTrue(((TextView)root.findViewWithTag("map-row:0")).getText().toString().contains("UP")
         || ((TextView)root.findViewWithTag("map-row:0")).getText().toString().endsWith("19"));
   assertEquals(6,profiles.read("demo").size());
  }finally{profiles.remove("demo");AmbientStyle.select(app,0);}
 }
 @Test @Config(qualifiers="w360dp-h800dp-port-xxhdpi") public void portraitKeepsScroll()throws Exception{
  try(ActivityController<RemoteLearningActivity> c=launch()){
   ViewGroup root=draw(c.get(),1080,2400,null);
   assertEquals(android.widget.LinearLayout.VERTICAL,((android.widget.LinearLayout)root).getOrientation());
   for(int i=0;i<15;i++){
    visible(root,"map-key:"+i);visible(root,"map-row:"+i);
   }
  }
 }
}
