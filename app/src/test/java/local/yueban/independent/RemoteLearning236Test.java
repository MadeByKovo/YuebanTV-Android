package local.yueban.independent;

import android.content.*;
import android.os.*;
import android.view.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.InputDeviceBuilder;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=35,qualifiers="zh-rCN-w640dp-h360dp-land-xxhdpi-notouch-dpad")
@LooperMode(LooperMode.Mode.PAUSED)
public class RemoteLearning236Test {
 // The guided sequence excludes Power and Home. The editor still has all 15 actions.
 private static final int[] LEARNING_TARGETS={19,20,21,22,23,4,82,164,110,176,178,25,24};
 private InputDevice one,two;
 private InputDevice remote(int id){
  return InputDeviceBuilder.newBuilder().setId(id).setExternal(true).setDescriptor("remote-"+id)
   .setName("遥控器 "+id).setVendorId(4).setProductId(7).setSources(InputDevice.SOURCE_DPAD).build();
 }
 private RemoteLearningActivity a;
 private ActivityController<RemoteLearningActivity> c;
 private RemoteProfiles profiles;
 private String id;
 private View root;
 private View tag(String name){return root.findViewWithTag(name);}
 private void layout(){
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));
  root.layout(0,0,1920,1080);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 @Before public void start(){
  one=remote(51);two=remote(52);
  Context ctx=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
  Intent intent=new Intent(ctx,RemoteLearningActivity.class).putExtra("poster-control-glass",true);
  c=Robolectric.buildActivity(RemoteLearningActivity.class,intent).setup().visible().windowFocusChanged(true);
  a=c.get();root=a.getWindow().getDecorView();profiles=new RemoteProfiles(a);
  id=RemoteProfiles.identity(one);assertNotNull(id);
  assertTrue(tag("map-edit").performClick());layout();
  assertTrue(tag("map-tools").performClick());layout();
  assertTrue(extendedLearning());layout();
 }
 private boolean extendedLearning(){
  return LegacyLearningFixture.start(a,true);
 }
 @After public void close(){if(c!=null)c.close();}
 // Deliberately use nonstandard raw codes and different scan codes.
 private KeyEvent event(int device,int slot,int action,int repeat,int flags,long time){
  KeyEvent event=new KeyEvent(time,time+20,action,KeyEvent.KEYCODE_A+slot,repeat,0,device,140+slot,flags,InputDevice.SOURCE_DPAD);
  Shadows.shadowOf(event).setDevice(device==51?one:two);
  assertEquals(device,event.getDevice().getId());
  return event;
 }
 private void key(int device,int slot){
  long t=SystemClock.uptimeMillis();
  a.dispatchKeyEvent(event(device,slot,0,0,0,t));
  a.dispatchKeyEvent(event(device,slot,1,0,0,t));layout();
 }
 private void capture(int count){
  for(int i=0;i<count;i++){
   key(51,i);
   if(i==5)assertNotNull("six keys received",tag("skip"));
  }
  if(count==LEARNING_TARGETS.length)assertNull("all keys received",tag("skip"));
 }
 private Map<String,Integer> expected(int count){
  Map<String,Integer> m=new LinkedHashMap<>();
  for(int i=0;i<count;i++)m.put(RemoteProfiles.source(event(51,i,0,0,0,1)),LEARNING_TARGETS[i]);
  return m;
 }
 private void focus(String name){assertNotNull(name,tag(name));assertTrue(name,tag(name).isFocused());}
 private Map<String,?> old(){
  Map<String,Integer> previous=expected(6);
  previous.replaceAll((k,v)->v==19?20:v==20?19:v);
  profiles.save(id,"旧配置",previous);profiles.enable(id,false);
  return new HashMap<>(profiles.prefs.getAll());
 }
 @Test public void fullCaptureMovesAndSavesOnlyOnSecondPress(){
  int n=LEARNING_TARGETS.length;
  capture(n);assertTrue(profiles.saved().isEmpty());assertNotNull(tag("save"));
  key(51,1);focus("cancel");key(51,0);focus("save");
  key(51,3);focus("cancel");key(51,2);focus("save");key(51,4);
  assertEquals(expected(n),profiles.read(id));assertTrue(profiles.enabled(id));assertFalse(profiles.global(id));
  assertNotNull(tag("bluetooth"));
 }
 @Test public void sixKeysCanFinishWithoutPhoneAndOverrideOldBinding(){
  old();profiles.enable(id,true);
  Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  capture(6);key(51,4);focus("save");assertEquals(before,profiles.prefs.getAll());
  key(51,1);focus("cancel");key(51,0);focus("save");key(51,4);
  assertEquals(expected(6),profiles.read(id));assertTrue(profiles.enabled(id));assertFalse(profiles.global(id));
 }
 @Test public void cancellationKeepsDisabledProfile(){
  Map<String,?> before=old();capture(7);key(51,4);key(51,1);focus("cancel");key(51,4);
  assertNotNull(tag("bluetooth"));assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void learnedBackCancelsWithoutSaving(){
  Map<String,?> before=old();capture(6);key(51,4);key(51,5);
  assertNotNull(tag("bluetooth"));assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void noOtherDeviceUnmatchedReleaseRepeatOrCanceledSave(){
  capture(6);key(51,4);focus("save");key(52,4);
  long t=SystemClock.uptimeMillis();
  a.dispatchKeyEvent(event(51,4,1,0,0,t));
  a.dispatchKeyEvent(event(51,4,0,1,0,t));a.dispatchKeyEvent(event(51,4,1,0,0,t));
  a.dispatchKeyEvent(event(51,4,0,0,0,t));a.dispatchKeyEvent(event(51,4,1,0,KeyEvent.FLAG_CANCELED,t));
  a.dispatchKeyEvent(event(51,4,0,0,0,t));a.dispatchKeyEvent(event(51,4,1,0,0,t+1));
  assertTrue(profiles.saved().isEmpty());focus("save");
  key(51,4);assertEquals(expected(6),profiles.read(id));
 }
 @Test public void skipToReviewTouchSave(){
  capture(6);for(int i=6;i<LEARNING_TARGETS.length;i++){assertTrue(tag("skip").performClick());layout();}
  assertNull(tag("skip"));focus("save");assertTrue(profiles.saved().isEmpty());
  assertTrue(tag("save").performClick());assertEquals(expected(6),profiles.read(id));
 }
 @Test public void phoneStillWorksAndSystemBackDiscards(){
  Map<String,?> before=old();capture(6);
  assertNotNull(tag("review"));assertTrue(tag("review").performClick());layout();focus("save");
  PhoneRemoteInput.press(root,20);layout();focus("cancel");
  PhoneRemoteInput.press(root,23);layout();assertNotNull(tag("bluetooth"));assertEquals(before,profiles.prefs.getAll());
  extendedLearning();capture(6);key(51,4);a.onBackPressed();layout();
  assertNotNull(tag("bluetooth"));assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void pauseDiscardsAndNoEarlySave(){
  Map<String,?> before=old();capture(5);assertNull(tag("save"));assertNull(tag("review"));
  key(51,5);key(51,4);focus("save");c.pause().resume().windowFocusChanged(true);layout();
  assertNotNull(tag("bluetooth"));assertNull(tag("save"));assertEquals(before,profiles.prefs.getAll());
 }
 private void standardKey(int key){
  long t=SystemClock.uptimeMillis();
  for(int action:new int[]{KeyEvent.ACTION_DOWN,KeyEvent.ACTION_UP}){
   KeyEvent e=new KeyEvent(t,t+20,action,key,0,0,51,key+100,0,InputDevice.SOURCE_DPAD);
   Shadows.shadowOf(e).setDevice(one);
   a.dispatchKeyEvent(e);
  }
  layout();
 }
 @Test public void standardRemoteBackIsCapturedThenCancels()throws Exception{
  Map<String,?> before=old();
  for(int i=0;i<6;i++)standardKey(LEARNING_TARGETS[i]);
  assertNotNull(tag("review"));assertNull(tag("save"));
  standardKey(KeyEvent.KEYCODE_DPAD_CENTER);focus("save");
  for(String name:new String[]{"save","cancel"}){
   View v=tag(name);android.graphics.Rect r=new android.graphics.Rect();
   assertTrue(v.getGlobalVisibleRect(r));assertEquals(v.getHeight(),r.height());
  }
  android.graphics.Bitmap shot=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(shot,"review236");}finally{shot.recycle();}
  standardKey(KeyEvent.KEYCODE_DPAD_DOWN);focus("cancel");
  standardKey(KeyEvent.KEYCODE_BACK);
  assertNotNull(tag("bluetooth"));assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void fullStorageNeverReplacesOtherDevices(){
  for(int i=0;i<16;i++)profiles.save("fixture"+i,"已有配置",expected(6));
  Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  capture(6);key(51,4);key(51,4);focus("save");
  assertEquals(before,profiles.prefs.getAll());
  key(51,5);assertNotNull(tag("bluetooth"));assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void disconnectedReleaseCannotSave()throws Exception{
  capture(6);key(51,4);focus("save");long t=SystemClock.uptimeMillis();
  a.dispatchKeyEvent(event(51,4,0,0,0,t));
  java.lang.reflect.Method m=RemoteLearningActivity.class.getDeclaredMethod("disconnected",int.class);
  m.setAccessible(true);m.invoke(a,51);
  a.dispatchKeyEvent(event(51,4,1,0,0,t));layout();
  assertTrue(profiles.saved().isEmpty());focus("save");
  key(51,4);assertEquals(expected(6),profiles.read(id));
 }
}
