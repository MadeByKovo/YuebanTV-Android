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
public class SkipPower238Test {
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
 @Test public void menuGoesToMute()throws Exception{
  six();prompt("菜单");key(keys,KeyEvent.KEYCODE_MENU);prompt("静音");
  assertTrue(texts(root).contains("菜单：已学习"));
  android.graphics.Bitmap b=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(b,"mute238");}finally{b.recycle();}
 }
 @Test public void skipMenuGoesToMute(){
  six();skip();prompt("静音");assertTrue(texts(root).contains("菜单：沿用默认"));
 }
 @Test public void allOptionalKeysInOrder(){
  six();
  for(String label:new String[]{"菜单","静音","鼠标","设置","输入源","音量−","音量+"}){
   prompt(label);skip();
  }
  assertTrue(tag("save").isFocused());assertFalse(texts(root).contains("电源"));
  key(consumer,BACK);assertTrue(profiles.saved().isEmpty());
 }
 @Test public void physicalPowerCannotBecomeMenu(){
  six();key(keys,KeyEvent.KEYCODE_POWER);prompt("菜单");
  key(keys,OK);key(keys,OK);assertEquals(6,profiles.read(first).size());
 }
 @Test public void savedMuteAndMenuHaveCorrectTargets(){
  six();key(keys,82);key(keys,164);key(keys,OK);
  assertFalse(texts(root).contains("电源"));assertTrue(texts(root).contains("菜单、静音"));
  key(keys,OK);
  Map<String,Integer> map=profiles.read(first);
  assertEquals(Integer.valueOf(82),map.get("82:182"));assertEquals(Integer.valueOf(164),map.get("164:264"));
  assertEquals(8,map.size());assertEquals(map,profiles.read(second));assertFalse(map.containsValue(KeyEvent.KEYCODE_POWER));
 }
 @Test public void legacyPowerSurvivesCancel(){
  Map<String,Integer> old=new LinkedHashMap<>();
  for(int i=0;i<6;i++)old.put((50+i)+":"+(150+i),RemoteProfiles.TARGETS[i]);
  old.put("200:300",KeyEvent.KEYCODE_POWER);profiles.save(first,"旧遥控器",old);
  Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  six();key(keys,OK);key(consumer,BACK);
  assertEquals(before,profiles.prefs.getAll());assertEquals(old,profiles.read(first));
  assertEquals("电源",RemoteProfiles.LABELS[7]);assertEquals(KeyEvent.KEYCODE_POWER,RemoteProfiles.TARGETS[7]);
 }
}
