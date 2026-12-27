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
public class SkipFocus240Test {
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
 private static final int UP=19,DOWN=20,LEFT=21,RIGHT=22;
 private void focus(String name){
  assertNotNull(name,tag(name));assertTrue(name+" not focused: "+root.findFocus(),tag(name).isFocused());
  assertFalse(texts(root).contains("这个键已用于其他操作"));
 }
 private void select(int dir){key(keys,dir);focus("skip");}
 @Test public void skipMouseWithLearnedDirection()throws Exception{
  muted();key(keys,UP);key(keys,DOWN);key(keys,DOWN);key(keys,UP);
  prompt("鼠标");focus("skip");
  android.graphics.Rect visible=new android.graphics.Rect();
  assertTrue(tag("skip").getGlobalVisibleRect(visible));assertEquals(tag("skip").getHeight(),visible.height());
  android.graphics.Bitmap b=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(b,"skip240");}finally{b.recycle();}
  key(keys,OK);prompt("设置");assertTrue(texts(root).contains("鼠标：沿用默认"));
  key(keys,KeyEvent.KEYCODE_DEL);prompt("输入源");
  key(keys,KeyEvent.KEYCODE_FORWARD_DEL);prompt("输入源");assertTrue(texts(root).contains("保留原用途"));
  select(UP);key(keys,OK);prompt("音量−");
  key(consumer,25);prompt("音量+");key(consumer,24);focus("save");
  assertTrue(profiles.saved().isEmpty());key(keys,OK);
  Map<String,Integer> m=profiles.read(first);
  assertEquals(11,m.size());assertFalse(m.containsValue(KeyEvent.KEYCODE_TV_INPUT));
  assertFalse(m.containsValue(KeyEvent.KEYCODE_BUTTON_MODE));assertTrue(m.containsValue(MUTE));
  assertEquals(Integer.valueOf(25),m.get("25:125"));assertEquals(Integer.valueOf(24),m.get("24:124"));
 }
 @Test public void allDirectionsCanSkipExactlyOne(){
  six();int i=0;
  for(String label:new String[]{"菜单","静音","鼠标","设置","输入源","音量−","音量+"}){
   prompt(label);select(UP+i++%4);prompt(label);key(keys,OK);
  }
  focus("save");assertTrue(profiles.saved().isEmpty());key(keys,OK);assertEquals(6,profiles.read(first).size());
 }
 @Test public void directConfirmAfterSkipStillReviews(){
  six();select(DOWN);key(keys,OK);prompt("静音");key(keys,OK);focus("save");
  assertTrue(profiles.saved().isEmpty());key(keys,BACK);assertNotNull(tag("bluetooth"));
 }
 @Test public void directionsCanMoveBackToReview(){
  muted();select(RIGHT);key(keys,DOWN);focus("review");key(keys,LEFT);focus("skip");
  key(keys,RIGHT);focus("review");key(keys,OK);focus("save");assertTrue(profiles.saved().isEmpty());
 }
 @Test public void customLearnedDirectionsAndConfirm(){
  for(int i=0;i<6;i++)key(keys,KeyEvent.KEYCODE_F1+i);
  prompt("菜单");select(KeyEvent.KEYCODE_F2);key(keys,KeyEvent.KEYCODE_F5);prompt("静音");
  key(keys,KeyEvent.KEYCODE_F1);key(keys,KeyEvent.KEYCODE_F6);assertNotNull(tag("bluetooth"));
  assertTrue(profiles.saved().isEmpty());
 }
 @Test public void noOtherDeviceCanSkipOrConfirm(){
  muted();select(LEFT);
  key(consumer,OK);key(device(41,0x697d,true),OK);prompt("鼠标");
  key(keys,OK);prompt("设置");assertTrue(profiles.saved().isEmpty());
 }
 @Test public void canceledAndStaleReleasesCannotSkip(){
  six();select(UP);long t=SystemClock.uptimeMillis();
  dispatch(keys,OK,1,t,0);dispatch(keys,OK,0,t,0);dispatch(keys,OK,1,t,KeyEvent.FLAG_CANCELED);
  dispatch(keys,OK,0,t,0);dispatch(keys,OK,1,t+1,0);prompt("菜单");
  dispatch(keys,OK,0,t,0);dispatch(consumer,OK,1,t,0);prompt("菜单");
  dispatch(keys,OK,1,t,0);dispatch(keys,OK,1,t,0);layout();prompt("静音");
  assertTrue(profiles.saved().isEmpty());
 }
 @Test @Config(qualifiers="zh-rCN-w360dp-h640dp-port-finger-nokeys")
 public void optionalStillRecordedWhileSkipFocused(){
  untilMute();select(DOWN);key(consumer,MUTE);prompt("鼠标");assertTrue(texts(root).contains("静音：已学习"));
  key(keys,OK);focus("save");assertTrue(profiles.saved().isEmpty());
 }
 @Test public void directReviewTouchAndBackUnchanged(){
  six();skip();prompt("静音");key(keys,OK);assertTrue(tag("save").isFocused());key(consumer,BACK);
  assertNotNull(tag("bluetooth"));assertTrue(profiles.saved().isEmpty());
 }
 @Test public void requiredAndDuplicateOptionalAreStillBlocked(){
  key(keys,UP);key(keys,UP);assertNull(tag("skip"));assertTrue(texts(root).contains("已用于其他操作"));
  for(int i=1;i<5;i++)key(keys,RemoteProfiles.TARGETS[i]);
  key(consumer,BACK);key(keys,MENU);key(keys,MENU);prompt("静音");
  assertTrue(texts(root).contains("已用于其他操作"));key(keys,OK);assertTrue(tag("save").isFocused());
 }
}
