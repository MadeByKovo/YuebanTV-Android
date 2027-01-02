package local.yueban.independent;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Captures raw events; draft is never persisted until explicit Save. */
public final class RemoteLearningActivity extends PosterSettingsActivity {
 static final String MIRRORED_LANDSCAPE="remote_mapping_mirrored_landscape";
 private final HomeRotation mappingRotation=new HomeRotation(this,false);
 private boolean useMirroredRotation(){
  if (skin==null || !getIntent().getBooleanExtra(MIRRORED_LANDSCAPE,false)
      || !MonitorLayout.enabled(this) || !WiredHomeRotation.landscapeSelected(this)) return false;
  Display display=ScreenRoute.display(this);
  return display.getDisplayId()==Display.DEFAULT_DISPLAY
      && (!(getApplication() instanceof RemoteInput) || !((RemoteInput)getApplication()).holdsWiredRotation(display));
 }
 private RemoteInput.Dispatch normalInput;private android.hardware.input.InputManager inputs;private int pendingDevice=-1;
 private final android.hardware.input.InputManager.InputDeviceListener listener=new android.hardware.input.InputManager.InputDeviceListener(){public void onInputDeviceAdded(int id){} public void onInputDeviceChanged(int id){disconnected(id);}public void onInputDeviceRemoved(int id){disconnected(id);}};
 private void disconnected(int id){if(editor!=null)editor.disconnected(id);if(learning&&pendingDevice==id){clearPress();if(status!=null)status.setText("连接已变化，请重新按当前按键。已学习的按键保留。");}}
 private boolean management;
 private RemoteMappingEditor editor;
 private RemoteProfiles profiles;private LinearLayout body;private TextView status;
 private boolean learning;private String deviceId,deviceName,pending;private int index;
 private final Map<String,Integer> draft=new LinkedHashMap<>();
 // A USB receiver can expose Back on its consumer-control interface.
 // Only a completed Back press can stage a second interface for this draft.
 private String receiverModel;
 private Map<String,String> backOwners=Collections.emptyMap();
 private static String modelOf(InputDevice d){
  if(d==null || d.getVendorId()<=0 || d.getProductId()<=0)return null;
  if(android.os.Build.VERSION.SDK_INT>=29 && !d.isExternal())return null;
  return d.getVendorId()+":"+d.getProductId();
 }
 private void clearDraft(){
  draft.clear();
  backOwners=Collections.emptyMap();
  receiverModel=null;
  clearPress();
 }
 private boolean stageBack(String id){
  Set<String> pair=new LinkedHashSet<>(Arrays.asList(deviceId,id));
  Map<String,String> owners=profiles.ownersOf(pair);
  String other=owners.get(id);
  if(!other.isEmpty() && !other.equals(owners.get(deviceId))){
   status.setText("返回键已关联其他遥控器，请换一个按键。");
   return false;
  }
  backOwners=owners;
  return true;
 }
 @Override public void onCreate(Bundle state){super.onCreate(state);
  if (skin != null && MonitorLayout.enabled(this)) {
   if (getIntent().getBooleanExtra(MIRRORED_LANDSCAPE,false)) {
    setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
   }
   MonitorLayout.fitWindow(this);
  }
  profiles=new RemoteProfiles(this);normalInput=new RemoteInput.Dispatch(getWindow(),this);inputs=getSystemService(android.hardware.input.InputManager.class);}
 @Override protected void onPause(){
  if(isFinishing() || isChangingConfigurations()) mappingRotation.passToMapping();
  else mappingRotation.release();
  super.onPause();if(editor!=null)editor.dispose();editor=null;if(inputs!=null)inputs.unregisterInputDeviceListener(listener);normalInput.reset();learning=false;clearDraft();}
 @Override protected void onResume(){super.onResume();
  if(useMirroredRotation()) mappingRotation.acceptMapping(ScreenRoute.display(this));
  if(inputs!=null)inputs.registerInputDeviceListener(listener,new android.os.Handler(getMainLooper()));if(management)render();else openEditor(false);}
 private CoverChildPanel coverTools;
 private void label(String text,int size){TextView t=new TextView(this);t.setText(text);if(coverTools!=null)coverTools.type(t,size>=20?34:27);else t.setTextSize(size);t.setTextColor(SettingsUi.ink(this));t.setPadding(0,8,0,12);body.addView(t);}
 private void button(String text,String tag,Runnable action){Button b=new Button(this);b.setText(text);b.setTag(tag);SettingsUi.button(b);if(coverTools!=null)CoverPanelLayout.action(this,b,28);b.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=SettingsUi.dp(this,8);body.addView(b,lp);}
 // Most remotes already handle system actions. Keep their raw keys out of
 // quick learning too, so a misplaced press cannot become a different action.
 private boolean custom;
 private boolean optional(){return index >= (custom ? 6 : RemoteProfiles.BASIC_KEYS);}
 private boolean guided(int key){
  if(key==KeyEvent.KEYCODE_POWER || key==KeyEvent.KEYCODE_HOME)return false;
  return custom || direction(key) || key==KeyEvent.KEYCODE_DPAD_CENTER
      || key==KeyEvent.KEYCODE_MENU || key==KeyEvent.KEYCODE_SETTINGS;
 }
 private boolean reserved(int key){
  if(key==KeyEvent.KEYCODE_POWER || key==KeyEvent.KEYCODE_HOME)return true;
  if(custom)return false;
  switch(key){
   case KeyEvent.KEYCODE_MUTE:case KeyEvent.KEYCODE_VOLUME_MUTE:
   case KeyEvent.KEYCODE_VOLUME_UP:case KeyEvent.KEYCODE_VOLUME_DOWN:
   case KeyEvent.KEYCODE_BUTTON_MODE:case KeyEvent.KEYCODE_TV_INPUT:return true;
   default:return false;
  }
 }
 private void startLearning(boolean extended){
  custom=extended;learning=true;index=0;deviceId=null;deviceName=null;clearDraft();render();
 }
 private void advanceLearning(){
  index++;
  while(index<RemoteProfiles.TARGETS.length && !guided(RemoteProfiles.TARGETS[index]))index++;
  render();
 }
 private boolean reviewing(){return learning && index==RemoteProfiles.TARGETS.length;}
 private void review(){
  if(!learning || !optional() || reviewing())return;
  index=RemoteProfiles.TARGETS.length;
  clearPress();
  render();
 }
 private void showReview(){
  label("确认按键设置",22);
  label(deviceName+" · 已学习 "+draft.size()+" 个按键",16);
  List<String> keys=new ArrayList<>();
  for(int i=0;i<RemoteProfiles.TARGETS.length;i++)
   if(draft.containsValue(RemoteProfiles.TARGETS[i]))keys.add(RemoteProfiles.LABELS[i]);
  label(android.text.TextUtils.join("、",keys),14);
  label("用刚学的方向键选择，按确定执行，按返回取消。",14);
  if(!custom)label("返回、静音、鼠标和音量等沿用默认。保存将替换这只遥控器的旧映射。",14);
  if(!backOwners.isEmpty())label("返回键来自另一输入通道。请确认它和方向键来自同一只遥控器。",14);
  button(backOwners.isEmpty()?"保存并启用":"确认是同一只遥控器，保存并启用","save",this::saveLearning);
  button("取消，不保存","cancel",this::finishLearning);
  View save=body.findViewWithTag("save");
  save.setFocusedByDefault(true);
  save.requestFocusFromTouch();
 }
 private void saveLearning(){
  if(!reviewing())return;
  if(!backOwners.isEmpty() && !backOwners.equals(profiles.ownersOf(backOwners.keySet()))){
   Toast.makeText(this,"输入通道已变更，请取消后重新学习。",Toast.LENGTH_LONG).show();
   return;
  }
  try{profiles.saveLocal(deviceId,deviceName,draft,backOwners.keySet());}
  catch(IllegalArgumentException e){
   Toast.makeText(this,"最多保存16只遥控器，请先删除不用的配置",Toast.LENGTH_LONG).show();
   return;
  }
  finishLearning();
  Toast.makeText(this,"已保存，可以测试按键",Toast.LENGTH_SHORT).show();
 }
 private void finishLearning(){
  learning=false;clearDraft();render();
 }
 private long pendingDown;
 private View pendingChoice;
 private View optionalChoice;
 private static boolean direction(int target){
  return target==KeyEvent.KEYCODE_DPAD_UP || target==KeyEvent.KEYCODE_DPAD_DOWN
      || target==KeyEvent.KEYCODE_DPAD_LEFT || target==KeyEvent.KEYCODE_DPAD_RIGHT;
 }
 private void clearPress(){
  pending=null;pendingDevice=-1;pendingChoice=null;
 }
 // Use this device's draft before the previously saved profile. Act only on a complete press.
 private void draftKey(KeyEvent event,String source,int target){
  if(event.getAction()==KeyEvent.ACTION_DOWN){
   if(event.getRepeatCount()!=0)return;
   pending=source;
   pendingDevice=event.getDeviceId();
   pendingDown=event.getDownTime();
   pendingChoice=reviewing()?body.findFocus():optionalChoice;
   return;
  }
  if(event.getAction()!=KeyEvent.ACTION_UP || !source.equals(pending)
      || pendingDevice!=event.getDeviceId())return;
  View choice=pendingChoice;
  clearPress();
  if(event.isCanceled() || event.getDownTime()!=pendingDown)return;
  if(target==KeyEvent.KEYCODE_BACK){finishLearning();return;}
  if(!reviewing()){
   if(direction(target)){
    // The first direction selects Skip. Only an explicit choice changes what OK does.
    boolean next=target==KeyEvent.KEYCODE_DPAD_DOWN || target==KeyEvent.KEYCODE_DPAD_RIGHT;
    View item=body.findViewWithTag(choice!=null && next?"review":"skip");
    if(item.requestFocusFromTouch()){
     optionalChoice=item;
     status.setText("");
    }
   }else if(target==KeyEvent.KEYCODE_DPAD_CENTER){
    if(choice==null)review();
    else if(choice==body.findFocus())choice.performClick();
   }
   return;
  }
  switch(target){
   case KeyEvent.KEYCODE_DPAD_UP:
   case KeyEvent.KEYCODE_DPAD_LEFT:body.findViewWithTag("save").requestFocusFromTouch();break;
   case KeyEvent.KEYCODE_DPAD_DOWN:
   case KeyEvent.KEYCODE_DPAD_RIGHT:body.findViewWithTag("cancel").requestFocusFromTouch();break;
   case KeyEvent.KEYCODE_DPAD_CENTER:
    if(choice!=null && choice==body.findFocus())choice.performClick();
    break;
  }
 }
 private void render(){
  optionalChoice=null;
  coverTools=CoverChildPanel.eligible(this)?new CoverChildPanel(this,false):null;
  boolean tvTools=coverTools==null && management && !learning && TvSettingsPopup.enabled(this);
  View previous=tvTools?getCurrentFocus():null;
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);SettingsUi.background(scroll,0,AmbientControlGlass.Layer.SETTINGS);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);scroll.addView(body);
  if(coverTools!=null){
   if(learning)coverTools.addView(scroll,new LinearLayout.LayoutParams(-1,-1));
   setContentView(coverTools);
  }else{
   int pad=SettingsUi.dp(this,16);int side=skin!=null && skin.desktop!=null?Math.max(pad,MaterialPopups.size(this,36,40)):pad;body.setPadding(side,pad,side,pad);setContentView(scroll);
  }
  if(reviewing()){showReview();return;}
  boolean material=skin!=null && skin.desktop!=null;
  if(material && !learning){
   Button back=new Button(this);back.setText("‹ 返回");back.setTag("back");SettingsUi.button(back);
   back.setOnClickListener(v->openEditor(true));
   TextView title=new TextView(this);title.setText("高级设置");
   if(coverTools!=null)coverTools.mount(title,back,scroll);
   else MaterialPopups.detailHeader(body,back,title);
  }else label(learning?"批量学习":"高级设置",22);
  if(learning){
   boolean optional=optional();
   label("请按一下「"+RemoteProfiles.LABELS[index]+"」键"+(optional?"（可选）":""),18);
   label(deviceName==null?"按第一个键后锁定这只遥控器。":"正在设置："+deviceName,14);
   if(optional)label("按方向键选中跳过，再按确定。直接按确定结束学习，按返回取消。",14);
   status=new TextView(this);status.setTextColor(skin==null?SettingsUi.ACCENT:skin.ink);body.addView(status);
   if(coverTools!=null)coverTools.type(status,26);
   if(optional){
    button("跳过此键","skip",()->{clearPress();advanceLearning();});
    button("结束学习，检查按键","review",this::review);
    body.findViewWithTag("review").setFocusedByDefault(true);
   }
   button("取消，不保存","cancel",this::finishLearning);
   for(int i=0;i<index;i++){
    if(!guided(RemoteProfiles.TARGETS[i]))continue;
    label(RemoteProfiles.LABELS[i]+(draft.containsValue(RemoteProfiles.TARGETS[i])?"：已学习":"：沿用默认"),14);
   }
   return;
  }
  if(!material)button("‹ 返回自定义按键","back",()->openEditor(true));
  button("连接蓝牙遥控器","bluetooth",()->{try{startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}catch(RuntimeException e){Toast.makeText(this,"无法打开蓝牙设置",Toast.LENGTH_SHORT).show();}});
  for(String id:profiles.visible()){
   label(profiles.name(id)+(profiles.enabled(id)?" · 已启用":" · 已停用"),18);
   button(profiles.enabled(id)?"停用这只遥控器的配置":"启用这只遥控器的配置","toggle:"+id,()->{profiles.enable(id,!profiles.enabled(id));render();});
   button("删除配置，恢复默认","reset:"+id,()->SettingsUi.dialog(this).setTitle("恢复默认按键？").setMessage("仅删除「"+profiles.name(id)+"」的按键配置，其他遥控器不变。").setNegativeButton("取消",null).setPositiveButton("恢复默认",(d,w)->{profiles.remove(id);render();}).show());
  }
  label("需要调整游戏内的手柄按键时，请在模拟器中设置。",14);
  if(tvTools){
   scroll.setFocusable(false);
   View target=previous==null || previous.getTag()==null?null:body.findViewWithTag(previous.getTag());
   if(target==null || !target.isFocusable())target=body.findViewWithTag("back");
   target.setFocusedByDefault(true);
   target.requestFocusFromTouch();
  }
 }
 void showMappingTools(){
  if(editor==null)return;
  editor.discardThen(()->{
   editor.clearDraft();editor.dirty=false;editor.dispose();editor=null;
   management=true;render();
  });
 }
 private void openEditor(boolean fromTools){
  management=false;
  coverTools=null;
  editor=new RemoteMappingEditor(this,profiles,()->{editor=null;finish();});
  editor.detecting=!fromTools;
  editor.show();
  if(fromTools){
   View tools=getWindow().getDecorView().findViewWithTag("map-tools");
   if(tools!=null)tools.requestFocusFromTouch();
  }
 }
 @Override public boolean dispatchKeyEvent(KeyEvent e){
  boolean bindBack=((editor!=null && editor.selected==5)||(learning && custom && index==5)) && RemoteProfiles.identity(e.getDevice())!=null;
  if(e.getKeyCode()==KeyEvent.KEYCODE_BACK && !bindBack){
   if(e.getAction()==KeyEvent.ACTION_UP && !e.isCanceled())onBackPressed();
   return true;
  }
  if(PhoneRemoteInput.dispatchingKey())return super.dispatchKeyEvent(e);
  if(editor!=null)return editor.key(e)||super.dispatchKeyEvent(normalInput.map(e));
  if(!learning)return super.dispatchKeyEvent(normalInput.map(e));
  if(reserved(e.getKeyCode())){
   if(!reviewing() && e.getAction()==KeyEvent.ACTION_DOWN)status.setText("这个键沿用系统默认，无需学习。");
   return true;
  }
  String id=RemoteProfiles.identity(e.getDevice()),source=RemoteProfiles.source(e);
  if(reviewing()){
   if(deviceId.equals(id)){
    Integer target=draft.get(source);
    if(target!=null)draftKey(e,source,target);
   }
   return true;
  }
  if(id==null){status.setText("请使用已连接的实体遥控器。");return true;}
  boolean separate=deviceId!=null && !deviceId.equals(id);
  if(separate){
   boolean learningBack=custom && index==5 && e.getKeyCode()==KeyEvent.KEYCODE_BACK
       && receiverModel!=null && receiverModel.equals(modelOf(e.getDevice()));
   boolean optionalFromBack=optional() && backOwners.containsKey(id);
   if(!learningBack && !optionalFromBack){
    status.setText("请继续使用同一只遥控器；换设备请取消后重来。");return true;
   }
  }
  if(!RemoteProfiles.allowed(e.getKeyCode(),e.getScanCode(),switchKey())){status.setText("这个键保留原用途，请换一个键。");return true;}
  Integer learned=draft.get(source);
  if(!separate && optional() && learned!=null && (direction(learned) || learned==KeyEvent.KEYCODE_DPAD_CENTER || learned==KeyEvent.KEYCODE_BACK)){
   draftKey(e,source,learned);
   return true;
  }
  if(e.getAction()==KeyEvent.ACTION_DOWN){
   if(e.getRepeatCount()!=0 || pending!=null)return true;
   if(learned!=null){status.setText("这个键已用于其他操作，请换一个键。");return true;}
   if(deviceId==null){
    deviceId=id;deviceName=e.getDevice().getName();receiverModel=modelOf(e.getDevice());
   }
   pending=source;pendingDevice=e.getDeviceId();pendingDown=e.getDownTime();
   status.setText("已收到，请松开按键…");return true;
  }
  if(e.getAction()==KeyEvent.ACTION_UP && source.equals(pending) && pendingDevice==e.getDeviceId()){
   clearPress();
   if(e.isCanceled() || e.getDownTime()!=pendingDown){status.setText("按键已取消，请重试。");return true;}
   if(separate){
    // Keep the original ownership snapshot for the final save check.
    if(index==5 && !stageBack(id))return true;
   }
   draft.put(source,RemoteProfiles.TARGETS[index]);advanceLearning();
  }
  return true;
 }
 private int switchKey(){return getSharedPreferences("split",0).getInt("switch_key",KeyEvent.KEYCODE_FORWARD_DEL);}
 @Override public void onBackPressed(){
  if(editor!=null){
   if(editor.testing){editor.testing=false;editor.show();}
   else editor.close();
  }else if(learning)finishLearning();
  else if(management)openEditor(true);
  else super.onBackPressed();
 }
}
