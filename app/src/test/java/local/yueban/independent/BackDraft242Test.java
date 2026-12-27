package local.yueban.independent;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import java.util.Collections;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.InputDeviceBuilder;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w640dp-h360dp-land-xxhdpi-notouch-dpad")
@LooperMode(LooperMode.Mode.PAUSED)
public class BackDraft242Test {
 private ActivityController<RemoteLearningActivity> c;
 private RemoteLearningActivity a;
 private InputDevice remote;
 private String id;
 private void idle(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
 private View tag(String t){return a.getWindow().getDecorView().findViewWithTag(t);}
 private void click(String t){assertTrue(tag(t).performClick());idle();}
 @Before public void open(){
  remote=InputDeviceBuilder.newBuilder().setId(37).setExternal(true).setDescriptor("input-37")
   .setName("2.4G Composite Devic").setVendorId(0x0627).setProductId(0x697d)
   .setSources(InputDevice.SOURCE_KEYBOARD).build();
  id=RemoteProfiles.identity(remote);
  Context ctx=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
  c=Robolectric.buildActivity(RemoteLearningActivity.class,new Intent(ctx,RemoteLearningActivity.class)
   .putExtra("poster-control-glass",true)).setup().visible().windowFocusChanged(true);
  a=c.get();idle();
 }
 @After public void finish(){if(c!=null)c.close();}
 private void key(int code){
  for(int action:new int[]{0,1}){
   KeyEvent e=new KeyEvent(12,13+action,action,code,0,0,37,code==67?14:158,0,InputDevice.SOURCE_KEYBOARD);
   Shadows.shadowOf(e).setDevice(remote);a.dispatchKeyEvent(e);
  }
  idle();
 }
 private void edit(){click("map-row:10");key(67);assertTrue(hasDraft());}
 private boolean hasDraft(){return a.getSharedPreferences("remote_editor_draft",0).contains("draft");}
 private AlertDialog dialog(){
  AlertDialog d=(AlertDialog)ShadowDialog.getLatestDialog();
  assertNotNull(d);assertTrue(d.isShowing());return d;
 }
 private AlertDialog ask(){key(KeyEvent.KEYCODE_BACK);assertFalse(a.isFinishing());return dialog();}
 private void save(){
  click("map-save");
  assertEquals(Collections.singletonMap("67:14",176),new RemoteProfiles(a).read(id));
  assertFalse(hasDraft());
 }
 @Test public void remoteBackInPromptExitsAndRestoresUnappliedEdit(){
  edit();AlertDialog d=ask();
  d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));
  d.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK));idle();
  assertFalse(d.isShowing());assertTrue(a.isFinishing());assertTrue(hasDraft());
  assertTrue(new RemoteProfiles(a).saved().isEmpty());
  c.close();open();assertTrue(hasDraft());click("map-edit");save();
 }
 @Test public void systemBackKeepsOldMappingActive(){
  edit();save();click("map-row:6");key(131);
  ask().onBackPressed();idle();
  assertTrue(a.isFinishing());assertTrue(hasDraft());
  assertEquals(Collections.singletonMap("67:14",176),new RemoteProfiles(a).read(id));
 }
 @Test public void promptExplainsSecondBack(){
  edit();AlertDialog d=ask();
  TextView message=d.findViewById(android.R.id.message);
  assertNotNull(message);assertTrue(message.getText().toString().contains("再按返回"));
 }
 @Test public void continueStillAllowsSave(){
  edit();ask().getButton(AlertDialog.BUTTON_NEGATIVE).performClick();idle();
  assertFalse(a.isFinishing());assertTrue(hasDraft());save();
 }
 @Test public void explicitDiscardClearsOnlyDraft(){
  edit();save();click("map-row:6");key(131);
  ask().getButton(AlertDialog.BUTTON_POSITIVE).performClick();idle();
  assertTrue(a.isFinishing());assertFalse(hasDraft());
  assertEquals(Collections.singletonMap("67:14",176),new RemoteProfiles(a).read(id));
 }
 @Test public void testBackOnlyEndsPreview(){
  edit();click("map-test");key(KeyEvent.KEYCODE_BACK);
  assertFalse(a.isFinishing());assertEquals("测试按键",((TextView)tag("map-test")).getText().toString());
  assertTrue(hasDraft());save();
 }
 @Test public void newDeviceAndAdvancedCancelStayInEditor(){
  edit();
  for(String t:new String[]{"map-new","map-tools"}){
   click(t);dialog().cancel();idle();
   assertFalse(a.isFinishing());assertTrue(hasDraft());assertNotNull(tag("map-save"));
  }
  save();
 }
 @Test public void cleanBackNeedsNoConfirmation(){
  edit();save();key(KeyEvent.KEYCODE_BACK);assertTrue(a.isFinishing());assertFalse(hasDraft());
 }
}
