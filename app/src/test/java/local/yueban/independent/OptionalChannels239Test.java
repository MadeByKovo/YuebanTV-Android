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
public class OptionalChannels239Test {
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

 private String texts(View v){
  StringBuilder result=new StringBuilder();
  if(v instanceof TextView)result.append(((TextView)v).getText()).append('\n');
  if(v instanceof ViewGroup){
   ViewGroup g=(ViewGroup)v;
   for(int i=0;i<g.getChildCount();i++)result.append(texts(g.getChildAt(i)));
  }
  return result.toString();
 }
 private void prompt(String label){
  String visible=texts(root);
  assertTrue(visible,visible.contains("请按一下「"+label+"」键（可选）"));
  assertFalse(visible,visible.contains("电源"));
 }
 private void skip(){assertTrue(tag("skip").performClick());layout();}
 private static final int MENU=KeyEvent.KEYCODE_MENU, MUTE=KeyEvent.KEYCODE_VOLUME_MUTE;
 private void untilMute(){six();key(keys,MENU);prompt("静音");}
 private void muted(){untilMute();key(consumer,MUTE);prompt("鼠标");}
 @Test public void receiverMenuThenSecondaryMute()throws Exception{
  muted();assertTrue(texts(root).contains("静音：已学习"));
  key(keys,OK);assertTrue(tag("save").isFocused());assertTrue(profiles.saved().isEmpty());
  assertTrue(texts(root).contains("菜单、静音"));assertTrue(texts(root).contains("同一只遥控器"));
  android.graphics.Bitmap b=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(b,"review239");}finally{b.recycle();}
  key(keys,OK);
  RemoteProfiles read=new RemoteProfiles(a);
  assertEquals(Collections.singletonList(first),read.visible());
  assertEquals(new HashSet<>(Arrays.asList(first,second)),read.channels(first));
  assertEquals(Integer.valueOf(MENU),read.read(first).get("82:182"));
  assertEquals(Integer.valueOf(MUTE),read.binding(second,"164:264",MUTE,264,false,112));
  assertEquals(Integer.valueOf(BACK),read.read(second).get("4:158"));
  assertFalse(read.global(second));assertEquals(8,read.read(first).size());
 }
 @Test public void everyOptionalTargetAcceptsReturnChannel(){
  six();
  for(int i=6;i<RemoteProfiles.TARGETS.length;i++){
   int target=RemoteProfiles.TARGETS[i];if(target==KeyEvent.KEYCODE_POWER || target==KeyEvent.KEYCODE_HOME)continue;
   prompt(RemoteProfiles.LABELS[i]);key(consumer,target);
  }
  assertTrue(tag("save").isFocused());key(keys,OK);
  Map<String,Integer> saved=profiles.read(second);assertEquals(13,saved.size());
  for(int k:RemoteProfiles.TARGETS)if(k!=KeyEvent.KEYCODE_POWER && k!=KeyEvent.KEYCODE_HOME)
   assertEquals(Integer.valueOf(k),saved.get(k+":"+(k==BACK?158:100+k)));
 }
 @Test public void skipMenuAndUseNonStandardMuteThenPrimaryAgain(){
  six();skip();prompt("静音");key(consumer,KeyEvent.KEYCODE_F1);prompt("鼠标");
  key(keys,KeyEvent.KEYCODE_F2);prompt("设置");key(keys,OK);key(keys,OK);
  assertEquals(Integer.valueOf(MUTE),profiles.read(second).get("131:231"));
  assertEquals(Integer.valueOf(KeyEvent.KEYCODE_BUTTON_MODE),profiles.read(first).get("132:232"));
  assertFalse(profiles.read(first).containsValue(MENU));
 }
 @Test public void noThirdChannelNoPowerNoSecondaryConfirmation(){
  untilMute();key(device(39,0x697d,true),MUTE);key(consumer,KeyEvent.KEYCODE_POWER);
  key(consumer,OK);key(consumer,MENU);prompt("静音");assertNull(tag("save"));
  key(consumer,MUTE);prompt("鼠标");key(consumer,MUTE);prompt("鼠标");
  key(keys,OK);key(consumer,OK);assertTrue(profiles.saved().isEmpty());assertTrue(tag("save").isFocused());
  key(consumer,BACK);assertTrue(profiles.saved().isEmpty());assertNotNull(tag("bluetooth"));
 }
 @Test public void noOrphanOrSplitPress(){
  untilMute();long t=SystemClock.uptimeMillis();
  dispatch(consumer,MUTE,1,t,0);
  dispatch(consumer,MUTE,0,t,0);dispatch(keys,MUTE,1,t,0);prompt("静音");
  dispatch(consumer,MUTE,1,t,KeyEvent.FLAG_CANCELED);prompt("静音");
  dispatch(consumer,MUTE,0,t,0);dispatch(consumer,MUTE,1,t+1,0);prompt("静音");
  key(consumer,MUTE);prompt("鼠标");
 }
 @Test public void changedOwnerCannotBeOverwrittenByOptionalKeys(){
  untilMute();
  Map<String,Integer> old=new LinkedHashMap<>();
  for(int i=0;i<6;i++)old.put((50+i)+":"+(150+i),RemoteProfiles.TARGETS[i]);
  profiles.save(second,"其他设备",old);Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  key(consumer,MUTE);prompt("鼠标");key(keys,OK);key(keys,OK);
  assertEquals(before,profiles.prefs.getAll());assertNotNull(tag("cancel"));
 }
 @Test public void pauseClearsSecondaryPermission(){
  muted();c.pause().resume().windowFocusChanged(true);layout();assertTrue(extendedLearning());layout();
  five();key(keys,BACK);key(consumer,MENU);prompt("菜单");assertTrue(profiles.saved().isEmpty());
 }
 @Test public void sameModelAloneCannotSupplyOptionalKeys(){
  five();key(keys,BACK);key(keys,MENU);key(consumer,MUTE);prompt("静音");
  key(keys,MUTE);prompt("鼠标");key(keys,OK);key(keys,OK);assertEquals(Collections.singletonList(first),profiles.saved());
 }
 @Test public void unlearnedInterfaceDoesNotGainAccessFromEarlierRound(){
  six();key(keys,OK);key(keys,OK);assertTrue(extendedLearning());layout();
  five();key(keys,BACK);key(consumer,MENU);prompt("菜单");key(keys,BACK);assertNotNull(tag("bluetooth"));
  assertEquals(6,profiles.read(first).size());
 }
}
