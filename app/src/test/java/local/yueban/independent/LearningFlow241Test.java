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
public class LearningFlow241Test {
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
  assertTrue(LegacyLearningFixture.start(a,false));layout();
 }
 private boolean extendedLearning(){
  return LegacyLearningFixture.start(a,true);
 }
 @After public void close(){if(c!=null)c.close();}
 private void dispatch(InputDevice device,int key,int action,long down,int flags){
  KeyEvent e=new KeyEvent(down,down+10,action,key,0,0,device.getId(),scan(key),flags,InputDevice.SOURCE_KEYBOARD);
  Shadows.shadowOf(e).setDevice(device);a.dispatchKeyEvent(e);
 }
 private void key(InputDevice d,int code){
  long t=SystemClock.uptimeMillis();
  dispatch(d,code,0,t,0);dispatch(d,code,1,t,0);layout();
 }
 private void five(){for(int i=0;i<5;i++)key(keys,RemoteProfiles.TARGETS[i]);assertNotNull(tag("skip"));}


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
 private static final int UP=19,DOWN=20,LEFT=21,RIGHT=22;
 private void focus(String name){
  assertNotNull(name,tag(name));assertTrue(name+" not focused: "+root.findFocus(),tag(name).isFocused());
  assertFalse(texts(root).contains("这个键已用于其他操作"));
 }
 private void select(int dir){key(keys,dir);focus("skip");}

 private int scan(int key){
  switch(key){
   case BACK:return 158;case MUTE:return 113;case 24:return 115;case 25:return 114;
   case 112:return 111;case 67:return 14;case 3:return 172;
   case UP:return 103;case DOWN:return 108;case LEFT:return 105;case RIGHT:return 106;
   case KeyEvent.KEYCODE_ENTER:return 28;default:return 100+key;
  }
 }
 private void required(){for(int k:new int[]{UP,DOWN,LEFT,RIGHT,OK})key(keys,k);}
 private void ready(){required();prompt("菜单");}
 private void verifyDefault(RemoteProfiles reader,InputDevice d,int code){
  assertNull(reader.binding(RemoteProfiles.identity(d),code+":"+scan(code),code,scan(code),false,112));
  RemoteInput.Dispatch dispatcher=new RemoteInput.Dispatch(a.getWindow(),a);
  for(int action:new int[]{0,1}){
   KeyEvent e=new KeyEvent(1,2,action,code,0,0,d.getId(),scan(code),0,InputDevice.SOURCE_KEYBOARD);
   Shadows.shadowOf(e).setDevice(d);assertSame(e,dispatcher.map(e));assertFalse(dispatcher.mapped);
  }
 }
 @Test public void completeReceiverFlow(){
  for(int k:new int[]{UP,DOWN,LEFT,RIGHT,KeyEvent.KEYCODE_ENTER})key(keys,k);
  prompt("菜单");key(keys,MENU);prompt("设置");key(keys,KeyEvent.KEYCODE_DEL);focus("save");
  assertTrue(profiles.saved().isEmpty());key(keys,KeyEvent.KEYCODE_ENTER);
  RemoteProfiles read=new RemoteProfiles(a);assertEquals(Collections.singletonList(first),read.saved());
  Map<String,Integer> stored=read.read(first);assertEquals(7,stored.size());
  assertEquals(Integer.valueOf(OK),stored.get("66:28"));assertEquals(Integer.valueOf(176),stored.get("67:14"));
  assertEquals(Integer.valueOf(MENU),stored.get("82:182"));
  for(int code:new int[]{BACK,26,3,MUTE,110,24,25,112,178}){
   verifyDefault(read,keys,code);verifyDefault(read,consumer,code);
  }
 }
 @Test public void fiveOnlySaveAndReopenEditor(){
  ready();key(keys,OK);focus("save");assertTrue(profiles.saved().isEmpty());key(keys,OK);
  assertEquals(5,profiles.read(first).size());assertFalse(profiles.global(first));
  c.pause().resume().windowFocusChanged(true);layout();
  RemoteMappingEditor editor=new RemoteMappingEditor(a,new RemoteProfiles(a),()->{});
  editor.choose(first);editor.bind(first,keys.getName(),"67:14",176);editor.save();
  assertFalse(editor.dirty);assertEquals(6,profiles.read(first).size());assertFalse(profiles.read(first).containsValue(BACK));editor.dispose();
 }
 @Test public void systemKeysNeverBecomeDirections(){
  for(int k:new int[]{26,3,164,91,110,24,25,112,178})key(keys,k);
  assertTrue(texts(root).contains("请按一下「上」键"));
  ready();key(keys,OK);key(keys,OK);assertEquals(5,profiles.read(first).size());
 }
 @Test public void muteFromEitherInterfaceDoesNotStealMenu(){
  ready();key(consumer,MUTE);key(keys,MUTE);prompt("菜单");
  assertFalse(texts(root).contains("同一只遥控器"));key(keys,MENU);prompt("设置");
  key(keys,112);key(consumer,24);key(keys,25);prompt("设置");key(keys,OK);key(keys,OK);
  assertEquals(6,profiles.read(first).size());assertFalse(profiles.read(first).containsValue(MUTE));
 }
 @Test public void skipEachOptionalWithoutTouch()throws Exception{
  ready();select(DOWN);key(keys,OK);prompt("设置");select(UP);
  android.graphics.Bitmap b=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(b,"skip241");}finally{b.recycle();}
  key(keys,OK);focus("save");assertTrue(profiles.saved().isEmpty());
  key(keys,DOWN);focus("cancel");key(keys,UP);focus("save");key(keys,OK);
  assertEquals(5,profiles.read(first).size());
 }
 @Test public void canceledOrUnmatchedPrimaryCannotLearn(){
  long t=SystemClock.uptimeMillis();
  dispatch(keys,UP,0,t,0);dispatch(keys,UP,1,t+4,0);
  assertTrue(texts(root).contains("请按一下「上」键"));
  dispatch(keys,UP,0,t,0);dispatch(keys,UP,1,t,KeyEvent.FLAG_CANCELED);
  ready();
 }
 @Test public void backCancelsAfterFiveInsteadOfBecomingMandatory(){
  required();key(consumer,BACK);assertNotNull(tag("bluetooth"));assertTrue(profiles.saved().isEmpty());
 }
 @Test public void pauseAndCancelKeepOldMappings(){
  Map<String,Integer> old=new LinkedHashMap<>();
  for(int i=0;i<6;i++)old.put((50+i)+":"+(150+i),RemoteProfiles.TARGETS[i]);
  old.put("164:113",MUTE);profiles.save(first,"之前",old);
  Map<String,?> before=new HashMap<>(profiles.prefs.getAll());
  required();c.pause().resume().windowFocusChanged(true);layout();assertNotNull(tag("bluetooth"));
  assertEquals(before,profiles.prefs.getAll());LegacyLearningFixture.start(a,false);layout();required();
  tag("cancel").performClick();layout();assertEquals(before,profiles.prefs.getAll());
 }
 @Test public void customReceiverStillWorksWithoutHomePrompt(){
  tag("cancel").performClick();layout();assertTrue(extendedLearning());layout();
  required();key(consumer,BACK);
  for(int code:new int[]{82,164,110,176,178,25,24})key(code==82?keys:consumer,code);
  focus("save");key(keys,OK);assertEquals(13,profiles.read(second).size());
  assertEquals(profiles.read(first),profiles.read(second));assertFalse(profiles.read(first).containsValue(3));
  assertEquals(KeyEvent.KEYCODE_HOME,RemoteProfiles.TARGETS[12]);assertEquals(KeyEvent.KEYCODE_POWER,RemoteProfiles.TARGETS[7]);
 }
 @Test public void fourCannotSaveAndOtherRemoteCannotAdvance(){
  for(int k:new int[]{UP,DOWN,LEFT,RIGHT})key(keys,k);
  key(consumer,OK);assertNull(tag("review"));assertTrue(profiles.saved().isEmpty());
  Map<String,Integer> incomplete=new LinkedHashMap<>();
  for(int i=0;i<4;i++)incomplete.put("key"+i,19+i);
  incomplete.put("other",82);
  try{profiles.saveLocal(first,"bad",incomplete,Collections.emptySet());fail();}catch(IllegalArgumentException expected){}
  assertTrue(profiles.saved().isEmpty());
 }
 @Test public void heldOkAndForeignConfirmCannotSave(){
  ready();select(LEFT);key(consumer,OK);prompt("菜单");long t=SystemClock.uptimeMillis();
  dispatch(keys,OK,0,t,0);dispatch(keys,OK,1,t,KeyEvent.FLAG_CANCELED);prompt("菜单");
  key(keys,OK);prompt("设置");key(keys,OK);focus("save");
  key(consumer,OK);assertTrue(profiles.saved().isEmpty());key(consumer,BACK);assertNotNull(tag("bluetooth"));
 }
 @Test public void relearnReplacesDuplicateMappingsOnlyAfterConfirmation(){
  Map<String,Integer> old=new LinkedHashMap<>();
  for(int i=0;i<6;i++)old.put((50+i)+":"+(150+i),RemoteProfiles.TARGETS[i]);
  old.put("164:113",MUTE);profiles.saveLocal(first,"旧",old,Collections.singleton(second));
  ready();key(keys,OK);assertEquals(old,profiles.read(first));key(keys,OK);
  assertEquals(5,profiles.read(first).size());assertEquals(profiles.read(first),profiles.read(second));
  verifyDefault(profiles,consumer,MUTE);verifyDefault(profiles,consumer,BACK);
  a.onBackPressed();layout();assertNotNull(tag("map-test"));tag("map-test").performClick();layout();key(consumer,MUTE);assertTrue(texts(root).contains("使用默认按键"));
  key(keys,OK);assertTrue(texts(root).contains("已自定义"));
 }

 private void board(){
  c.close();
  Context ctx=RuntimeEnvironment.getApplication();
  c=Robolectric.buildActivity(RemoteLearningActivity.class,new Intent(ctx,RemoteLearningActivity.class)
   .putExtra("poster-control-glass",true)).setup().visible().windowFocusChanged(true);
  a=c.get();root=a.getWindow().getDecorView();layout();
  tag("map-edit").performClick();layout();
 }
 private void card(int index,InputDevice device,int physical){
  assertTrue(tag("map-row:"+index).performClick());layout();key(device,physical);
 }
 @Test public void diagramCanSaveOneKeyAndLeaveAllOthersAlone(){
  board();card(10,keys,67);assertTrue(profiles.saved().isEmpty());
  tag("map-save").performClick();layout();
  assertEquals(Collections.singletonMap("67:14",176),profiles.read(first));assertFalse(profiles.global(first));
  for(int key:new int[]{UP,DOWN,LEFT,RIGHT,OK,3,4,26,24,25,110,164,112})verifyDefault(profiles,keys,key);
  assertTrue(tag("map-device:"+first).performClick());layout();card(6,keys,131);
  tag("map-save").performClick();layout();
  assertEquals(2,new RemoteProfiles(a).read(first).size());assertEquals(Integer.valueOf(176),profiles.read(first).get("67:14"));
 }
 @Test public void firstPressOnKnownChannelDoesNotEraseOtherButtons(){
  Map<String,Integer> old=new LinkedHashMap<>();
  for(int i=0;i<6;i++)old.put((50+i)+":"+(150+i),RemoteProfiles.TARGETS[i]);
  profiles.saveLocal(first,"我的遥控器",old,Collections.singleton(second));
  board();card(10,consumer,67);assertEquals(old,profiles.read(first));tag("map-save").performClick();layout();
  old.put("67:14",176);assertEquals(old,profiles.read(first));assertEquals(old,profiles.read(second));
  assertEquals("我的遥控器",profiles.name(first));assertEquals(Collections.singletonList(first),profiles.visible());
 }
 @Test public void boardReservedAndStalePressCannotBeSaved(){
  board();card(10,keys,112);assertNotNull(tag("map-cancel-key"));
  long t=SystemClock.uptimeMillis();dispatch(keys,67,0,t,0);dispatch(keys,67,1,t+1,0);layout();
  assertNotNull(tag("map-cancel-key"));tag("map-save").performClick();assertTrue(profiles.saved().isEmpty());
 }
 @Test public void diagramSideCardSupportsOneOptionalKey(){
  board();
  card(6,keys,131);tag("map-save").performClick();layout();
  assertEquals(Collections.singletonMap("131:231",82),new RemoteProfiles(a).read(first));
  profiles.enable(first,false);verifyDefault(profiles,keys,131);profiles.remove(first);assertTrue(profiles.saved().isEmpty());
 }

 @Test public void advancedHasNoBatchAndReturnsToDiagram()throws Exception{
  board();assertEquals("高级设置",((TextView)tag("map-tools")).getText().toString());
  assertNotNull(tag("map-test"));assertNull(tag("learn"));
  tag("map-tools").performClick();layout();
  assertNull(tag("learn"));assertNull(tag("include-extra"));
  assertNotNull(tag("bluetooth"));assertFalse(texts(root).contains("批量学习"));
  for(String obsolete:new String[]{"test","map-test","key-list","visual-map","learn-custom"})assertNull(tag(obsolete));
  android.graphics.Bitmap b=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(b,"advanced241");}finally{b.recycle();}
  tag("back").performClick();layout();focus("map-tools");
  assertNotNull(tag("map-key:10"));assertNull(tag("learn"));assertFalse(a.isFinishing());
 }
 @Test public void testPreviewsSingleDraftAndBackOnlyEndsTest(){
  board();tag("map-key:10").performClick();layout();key(keys,67);
  tag("map-test").performClick();layout();key(keys,67);
  assertTrue(texts(root),texts(root).contains("当前草稿"));assertTrue(texts(root).contains("识别：设置"));
  assertEquals(1f,tag("map-key:10").getAlpha(),.01f);assertTrue(profiles.saved().isEmpty());
  key(consumer,BACK);assertFalse(a.isFinishing());assertNotNull(tag("map-save"));
  assertEquals("测试按键",((TextView)tag("map-test")).getText().toString());
  tag("map-save").performClick();layout();assertEquals(Collections.singletonMap("67:14",176),profiles.read(first));
 }
 @Test public void advancedNeverSilentlyLosesUnsavedChange(){
  board();card(10,keys,67);tag("map-tools").performClick();layout();
  android.app.Dialog d=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  assertNotNull(d);assertTrue(d.isShowing());d.cancel();layout();assertNotNull(tag("map-save"));
  assertTrue(profiles.saved().isEmpty());tag("map-save").performClick();layout();assertEquals(1,profiles.read(first).size());
 }
 @Test public void unboundDefaultShowsOnDiagramAndNoActionRuns()throws Exception{
  board();tag("map-test").performClick();layout();key(consumer,MUTE);
  assertTrue(texts(root).contains("使用默认按键"));assertTrue(texts(root).contains("识别：静音"));
  assertEquals(1f,tag("map-key:8").getAlpha(),0.01f);assertEquals(.55f,tag("map-key:4").getAlpha(),.01f);
  android.graphics.Bitmap b=AmbientFoundationTest.draw(root,1920,1080);
  try{AmbientFoundationTest.capture(b,"board241");}finally{b.recycle();}
  key(keys,KeyEvent.KEYCODE_ENTER);assertTrue(texts(root).contains("识别：确定"));
  assertTrue(profiles.saved().isEmpty());
 }
}
