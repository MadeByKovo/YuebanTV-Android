package local.yueban.independent;

import android.content.*;
import android.os.*;
import android.view.*;
import android.widget.Button;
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
public class RemoteChannels237Test {
 private ActivityController<RemoteLearningActivity> c;
 private RemoteLearningActivity a;
 private RemoteProfiles profiles;
 private View root;
 private InputDevice keys,consumer;
 private String first,second;
 private static final int BACK=KeyEvent.KEYCODE_BACK, OK=KeyEvent.KEYCODE_DPAD_CENTER;
 private InputDevice device(int id,int product,boolean external){
  return InputDeviceBuilder.newBuilder().setId(id).setExternal(external).setDescriptor("input-"+id)
   .setName(id==37?"2.4G Composite Devic":"2.4G Composite Devic Mouse")
   .setVendorId(0x0627).setProductId(product)
   .setSources(id==37?InputDevice.SOURCE_KEYBOARD:InputDevice.SOURCE_KEYBOARD|InputDevice.SOURCE_DPAD|InputDevice.SOURCE_MOUSE).build();
 }
 private View tag(String name){return root.findViewWithTag(name);}
 private void layout(){
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  root.measure(View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY));
  root.layout(0,0,1920,1080);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 @Before public void start(){
  keys=device(37,0x697d,true);consumer=device(38,0x697d,true);
  first=RemoteProfiles.identity(keys);second=RemoteProfiles.identity(consumer);
  assertNotEquals(first,second);
  Context ctx=RuntimeEnvironment.getApplication();
  AppleTvStyle.choose(ctx,AppleTvStyle.TELEVISION);
  c=Robolectric.buildActivity(RemoteLearningActivity.class,new Intent(ctx,RemoteLearningActivity.class)
   .putExtra("poster-control-glass",true)).setup().visible().windowFocusChanged(true);
  a=c.get();root=a.getWindow().getDecorView();profiles=new RemoteProfiles(a);
  assertTrue(tag("map-edit").performClick());layout();
  assertTrue(tag("map-tools").performClick());layout();
  assertTrue(extendedLearning());layout();
 }
 private boolean extendedLearning(){
  return LegacyLearningFixture.start(a,true);
 }
 @After public void close(){if(c!=null)c.close();}
 private void dispatch(InputDevice device,int key,int action,long down,int flags){
  KeyEvent e=new KeyEvent(down,down+10,action,key,0,0,device.getId(),key==BACK?158:100+key,flags,InputDevice.SOURCE_KEYBOARD);
  Shadows.shadowOf(e).setDevice(device);a.dispatchKeyEvent(e);
 }
 private void key(InputDevice d,int code){
  long t=SystemClock.uptimeMillis();
  dispatch(d,code,0,t,0);dispatch(d,code,1,t,0);layout();
 }
 private void five(){for(int i=0;i<5;i++)key(keys,RemoteProfiles.TARGETS[i]);assertNull(tag("skip"));}
 private void six(){five();key(consumer,BACK);assertNotNull("accepted return channel",tag("skip"));}
 private void review(){six();key(keys,OK);assertTrue(tag("save").isFocused());}
 private Map<String,Integer> old(){
  Map<String,Integer> map=new LinkedHashMap<>();
  for(int i=0;i<6;i++)map.put((50+i)+":"+(150+i),RemoteProfiles.TARGETS[i]);
  return map;
 }
 @Test public void learnsAndSavesOneRemoteWithTwoInterfaces()throws Exception{
  review();assertTrue(profiles.saved().isEmpty());
  assertTrue(((Button)tag("save")).getText().toString().contains("同一"));
  for(String name:new String[]{"save","cancel"}){
   View v=tag(name);android.graphics.Rect r=new android.graphics.Rect();
   assertTrue(v.getGlobalVisibleRect(r));assertEquals(v.getHeight(),r.height());
  }
  android.graphics.Bitmap b=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(b,"channels237");}finally{b.recycle();}
  key(keys,20);assertTrue(tag("cancel").isFocused());key(keys,19);key(keys,OK);
  RemoteProfiles read=new RemoteProfiles(a);
  assertEquals(Collections.singletonList(first),read.visible());
  assertEquals(new HashSet<>(Arrays.asList(first,second)),read.channels(first));
  assertEquals(Integer.valueOf(BACK),read.binding(second,"4:158",BACK,158,false,112));
  assertEquals(Integer.valueOf(OK),read.binding(first,"23:123",OK,123,false,112));
  assertEquals(6,read.read(first).size());assertFalse(read.global(second));
  read.enable(first,false);assertFalse(read.enabled(second));read.remove(first);assertTrue(read.saved().isEmpty());
 }
 @Test public void cancelPreservesDisabledProfile(){
  profiles.save(first,"原遥控器",old());profiles.enable(first,false);
  Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  review();key(keys,20);key(keys,OK);assertNotNull(tag("bluetooth"));assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void backFromSecondInterfaceDiscards(){
  review();key(consumer,BACK);assertNotNull(tag("bluetooth"));assertTrue(profiles.saved().isEmpty());
 }
 @Test public void wrongProductInternalAndNonBackIgnored(){
  five();key(device(39,9,true),BACK);key(device(40,0x697d,false),BACK);key(consumer,19);
  assertNull(tag("skip"));key(keys,BACK);assertNotNull(tag("skip"));key(keys,OK);key(keys,OK);
  assertEquals(Collections.singletonList(first),profiles.saved());
 }
 @Test public void establishedRemoteCannotBeTaken(){
  profiles.save(second,"另一只",old());Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  five();key(consumer,BACK);assertNull(tag("skip"));assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void reusesLinkedSecondaryWithoutDuplicate(){
  profiles.saveLocal(second,"原遥控器",old(),Collections.singleton(first));
  review();key(keys,OK);assertEquals(Collections.singletonList(second),profiles.visible());
  assertEquals(Integer.valueOf(BACK),profiles.read(second).get("4:158"));
 }
 @Test public void lateOwnerChangePreventsSave(){
  review();profiles.save(second,"另一只",old());Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  key(keys,OK);assertEquals(before,profiles.prefs.getAll());assertNotNull(tag("cancel"));
 }
 @Test public void noCrossChannelReleaseCanceledPressOrRepeat(){
  five();long t=SystemClock.uptimeMillis();
  dispatch(consumer,BACK,1,t,0);
  dispatch(consumer,BACK,0,t,0);dispatch(keys,BACK,1,t,0);dispatch(consumer,BACK,1,t,KeyEvent.FLAG_CANCELED);
  dispatch(consumer,BACK,0,t,0);dispatch(consumer,BACK,1,t+1,0);
  assertNull(tag("skip"));key(consumer,BACK);assertNotNull(tag("skip"));
  key(consumer,OK);assertNull(tag("save"));key(keys,OK);key(consumer,OK);
  assertTrue(profiles.saved().isEmpty());assertTrue(tag("save").isFocused());
 }
 @Test public void optionalAndPauseLeaveNoChannelDraft(){
  six();key(keys,82);key(keys,OK);assertNotNull(tag("save"));
  c.pause().resume().windowFocusChanged(true);layout();assertTrue(profiles.saved().isEmpty());
  extendedLearning();five();key(keys,BACK);key(keys,OK);key(keys,OK);
  assertEquals(Collections.singletonList(first),profiles.saved());
 }
 @Test public void differentChannelCannotSupplyDirectionsOrOk(){
  key(consumer,19);
  for(int i=1;i<5;i++)key(keys,RemoteProfiles.TARGETS[i]);
  key(keys,BACK);assertNull(tag("skip"));assertTrue(profiles.saved().isEmpty());
 }
}
