package local.yueban.independent;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.TextView;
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
public class RemoteDetect243Test {
 private ActivityController<RemoteLearningActivity> controller;
 private RemoteLearningActivity a;
 private View root;
 private RemoteProfiles profiles;
 private InputDevice arrows,media;
 private InputDevice input(int device,int product,String desc){
  return InputDeviceBuilder.newBuilder().setId(device).setExternal(true).setDescriptor(desc)
     .setName("2.4G Composite Devic").setVendorId(0x0627).setProductId(product)
     .setSources(InputDevice.SOURCE_KEYBOARD).build();
 }
 @Before public void open(){
  arrows=input(68,0x697d,"navigation");media=input(70,0x697d,"consumer");
  Context ctx=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
  controller=Robolectric.buildActivity(RemoteLearningActivity.class,new Intent(ctx,RemoteLearningActivity.class)
    .putExtra("poster-control-glass",true)).setup().visible().windowFocusChanged(true);
  a=controller.get();root=a.getWindow().getDecorView();profiles=new RemoteProfiles(a);idle();
 }
 @After public void close(){controller.close();}
 private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
 private View tag(String t){return root.findViewWithTag(t);}
 private String text(String tag){return ((TextView)tag(tag)).getText().toString();}
 private void send(InputDevice d,int code,int scan,int act,long down,int duration,int flags,int repeat){
  KeyEvent e=new KeyEvent(down,down+duration,act,code,repeat,0,d.getId(),scan,flags,InputDevice.SOURCE_KEYBOARD);
  Shadows.shadowOf(e).setDevice(d);assertTrue(a.dispatchKeyEvent(e));idle();
 }
 private void press(InputDevice d,int code,int scan,int duration){
  long t=SystemClock.uptimeMillis();
  send(d,code,scan,0,t,0,0,0);send(d,code,scan,1,t,duration,0,0);
 }
 private void key(InputDevice d,int k){press(d,k,k+100,60);}
 private void picture(String name)throws Exception{
  ViewGroup content=a.findViewById(android.R.id.content);
  android.graphics.Bitmap b=AmbientFoundationTest.draw(content.getChildAt(0),1920,1080);
  try{AmbientFoundationTest.capture(b,name);}finally{b.recycle();}
 }
 private void clean(){
  assertTrue(profiles.saved().isEmpty());
  assertTrue(a.getSharedPreferences("remote_editor_draft",0).getAll().isEmpty());
 }
 @Test public void detectImmediatelyWithoutSavingOrRunningActions()throws Exception{
  picture("detect243");
  assertTrue(tag("map-edit").isFocused());assertNull(tag("map-save"));
  for(int i=0;i<15;i++){
   TextView row=(TextView)tag("map-row:"+i);
   assertEquals(2,row.getLineCount());assertTrue(row.getLayout().getHeight()<=row.getHeight());
   assertFalse(row.getText().toString().contains("已收到"));
  }
  for(int i=0;i<5;i++){
   key(arrows,19+i);assertTrue(tag("map-key:"+i).isActivated());
   assertTrue(tag("map-edit").isFocused());assertNull(tag("map-cancel-key"));
  }
  assertNull(Shadows.shadowOf(a).getNextStartedActivity());
  clean();key(media,4);assertTrue(a.isFinishing());clean();
 }
 @Test public void compositeMediaKeepsEarlierMarksAndCountsEachOnce()throws Exception{
  key(arrows,19);key(arrows,19);key(media,24);key(media,25);press(media,164,113,40);
  assertTrue(text("map-count").contains(" 4 "));
  for(int i:new int[]{0,8,13,14})assertTrue(text("map-row:"+i).contains("已收到"));
  assertFalse(tag("map-key:0").isActivated());assertTrue(tag("map-key:8").isActivated());
  assertTrue(text("map-signal").contains("静音"));assertTrue(text("map-signal").contains("默认"));
  picture("mute243");clean();
 }
 @Test public void holdOkSwitchesOnceOnReleaseWithoutStartingABinding(){
  send(arrows,23,123,0,10,0,0,0);send(arrows,23,123,0,10,700,0,4);
  assertNotNull(tag("map-edit"));send(arrows,23,123,1,10,800,0,0);
  assertNull(tag("map-edit"));assertTrue(tag("map-key:4").isFocused());
  assertNull(tag("map-cancel-key"));assertNotNull(tag("map-save"));clean();
 }
 @Test public void canceledOrMismatchedLongPressNeverEdits(){
  send(arrows,23,123,0,10,0,0,0);send(media,23,123,1,10,900,0,0);
  send(arrows,23,123,1,11,900,0,0);send(arrows,23,123,1,10,900,KeyEvent.FLAG_CANCELED,0);
  assertNotNull(tag("map-edit"));clean();
  press(arrows,66,28,700);assertNotNull(tag("map-save"));clean();
 }
 @Test public void savedMappingAndDisabledMappingHaveDifferentFeedback(){
  String id=RemoteProfiles.identity(arrows);
  profiles.saveEditor(id,"Test",Collections.singletonMap("67:14",176),Collections.singleton(id));
  Map<String,?> before=profiles.prefs.getAll();press(arrows,67,14,60);
  assertTrue(text("map-signal").contains("设置"));assertTrue(text("map-signal").contains("已自定义"));
  assertTrue(tag("map-key:10").isActivated());assertEquals(before,profiles.prefs.getAll());
  profiles.enable(id,false);press(arrows,67,14,60);
  assertFalse(tag("map-key:10").isActivated());assertFalse(text("map-signal").contains("已自定义"));
  assertFalse(profiles.enabled(id));assertEquals(1,profiles.read(id).size());
 }
 @Test public void unknownAndVirtualDoNotClaimAnyDiagramKey(){
  press(arrows,0,222,40);assertTrue(text("map-signal").contains("222"));
  assertTrue(text("map-count").contains(" 0 "));
  a.dispatchKeyEvent(new KeyEvent(0,19));idle();
  for(int i=0;i<15;i++)assertFalse(text("map-row:"+i).contains("已收到"));
  assertTrue(text("map-row:7").contains("系统"));assertTrue(text("map-row:9").contains("可能"));clean();
 }
 @Test public void shortcutNeedsReceiverScanAndCodeAndCannotOverwriteIt(){
  InputDevice source=input(68,0x697d,"29fe7920a5ae28870588a7fadafab46966d632a3");
  press(arrows,112,111,60);assertFalse(text("map-signal").contains("红果"));
  press(source,112,110,60);assertFalse(text("map-signal").contains("红果"));
  press(source,112,111,60);assertTrue(text("map-signal").contains("红果全屏"));
  assertTrue(tag("map-key:11").isActivated());
  tag("map-edit").performClick();tag("map-row:10").performClick();press(source,112,111,60);
  assertNotNull(tag("map-cancel-key"));clean();
 }
 @Test public void otherModelDoesNotInheritMarks(){
  key(arrows,19);key(input(72,1,"different"),20);
  assertTrue(text("map-count").contains(" 1 "));
  assertFalse(text("map-row:0").contains("已收到"));assertTrue(text("map-row:1").contains("已收到"));clean();
 }
 @Test public void managementRetainsBluetoothAndNoBatchEntry(){
  tag("map-edit").performClick();tag("map-tools").performClick();idle();
  assertNull(tag("learn"));assertNull(tag("include-extra"));assertNotNull(tag("bluetooth"));
  key(arrows,4);assertTrue(tag("map-tools").isFocused());clean();
 }
 @Test public void detectionNeverAppliesOrDropsPreviousDraft(){
  tag("map-edit").performClick();tag("map-row:10").performClick();press(arrows,67,14,60);
  SharedPreferences draft=a.getSharedPreferences("remote_editor_draft",0);
  String old=draft.getString("draft",null);assertNotNull(old);
  controller.pause().resume().windowFocusChanged(true);idle();
  press(arrows,67,14,60);assertFalse(tag("map-key:10").isActivated());
  key(media,4);assertTrue(a.isFinishing());assertEquals(old,draft.getString("draft",null));
  assertTrue(profiles.saved().isEmpty());
 }
}
