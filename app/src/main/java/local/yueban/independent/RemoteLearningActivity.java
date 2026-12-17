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
 private void disconnected(int id){if(editor!=null)editor.disconnected(id);if(learning&&pendingDevice==id){pending=null;pendingDevice=-1;if(status!=null)status.setText("连接已变化，请重新按当前按键。已学习的按键保留。");}}
 private boolean management;
 private RemoteMappingEditor editor;
 private RemoteProfiles profiles;private LinearLayout body;private TextView status;
 private boolean learning,testing;private String deviceId,deviceName,pending;private int index;
 private final Map<String,Integer> draft=new LinkedHashMap<>();
 @Override public void onCreate(Bundle state){super.onCreate(state);
  if (skin != null && MonitorLayout.enabled(this)) {
   if (getIntent().getBooleanExtra(MIRRORED_LANDSCAPE,false)) {
    setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
   }
   MonitorLayout.fitWindow(this);
  }
  profiles=new RemoteProfiles(this);normalInput=new RemoteInput.Dispatch(getWindow(),this);inputs=getSystemService(android.hardware.input.InputManager.class);render();}
 @Override protected void onPause(){
  if(isFinishing() || isChangingConfigurations()) mappingRotation.passToMapping();
  else mappingRotation.release();
  super.onPause();if(editor!=null)editor.dispose();editor=null;if(inputs!=null)inputs.unregisterInputDeviceListener(listener);normalInput.reset();learning=false;testing=false;pending=null;draft.clear();}
 @Override protected void onResume(){super.onResume();
  if(useMirroredRotation()) mappingRotation.acceptMapping(ScreenRoute.display(this));
  if(inputs!=null)inputs.registerInputDeviceListener(listener,new android.os.Handler(getMainLooper()));if(management)render();else openEditor(true);}
 private void label(String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(SettingsUi.ink(this));t.setPadding(0,8,0,12);body.addView(t);}
 private void button(String text,String tag,Runnable action){Button b=new Button(this);b.setText(text);b.setTag(tag);SettingsUi.button(b);b.setOnClickListener(v->action.run());LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=SettingsUi.dp(this,8);body.addView(b,lp);}
 private void render(){ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);SettingsUi.background(scroll,0,AmbientControlGlass.Layer.SETTINGS);body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);int pad=SettingsUi.dp(this,16);int side=skin!=null && skin.desktop!=null?Math.max(pad,MaterialPopups.size(this,36,40)):pad;body.setPadding(side,pad,side,pad);scroll.addView(body);setContentView(scroll);
  boolean material=skin!=null && skin.desktop!=null;
  if(material && !learning && !testing){
   Button back=new Button(this);back.setText("‹ 返回");back.setTag("back");SettingsUi.button(back);
   back.setOnClickListener(v->finish());
   TextView title=new TextView(this);title.setText("遥控器按键设置");
   MaterialPopups.detailHeader(body,back,title);
  }else label("遥控器按键设置",22);
  if(learning){label(index<6?"请按一下「"+RemoteProfiles.LABELS[index]+"」键":index<RemoteProfiles.TARGETS.length?"请按「"+RemoteProfiles.LABELS[index]+"」键，或点跳过":"按键已收集，请检查后保存",18);label(deviceName==null?"按第一个键后锁定这只遥控器。":"正在设置："+deviceName,14);
   for(int i=0;i<index;i++)label(RemoteProfiles.LABELS[i]+(draft.containsValue(RemoteProfiles.TARGETS[i])?"：已学习":"：沿用默认"),14);
   status=new TextView(this);status.setTextColor(skin==null?SettingsUi.ACCENT:skin.ink);body.addView(status);
   if(index>=6&&index<RemoteProfiles.TARGETS.length)button("跳过此键","skip",()->{index++;render();});
   if(index>=6)button("保存并启用","save",()->{try{profiles.saveLocal(deviceId,deviceName,draft,Collections.emptySet());}catch(IllegalArgumentException e){Toast.makeText(this,"最多保存16只遥控器，请先删除不用的配置",Toast.LENGTH_LONG).show();return;}learning=false;draft.clear();render();Toast.makeText(this,"已保存，可以测试按键",Toast.LENGTH_SHORT).show();});
   button("取消，不保存","cancel",()->{learning=false;draft.clear();pending=null;render();});label("学习时请用手机遥控或触屏选择取消和保存。",14);return;
  }
  if(testing){label("请按遥控器按键，查看识别结果",18);status=new TextView(this);status.setTextColor(skin==null?SettingsUi.ACCENT:skin.ink);status.setText("等待按键…");body.addView(status);button("结束测试","end-test",()->{testing=false;render();});label("用手机遥控或触屏选择「结束测试」退出。",14);return;}
  if(!material)button("‹ 返回","back",this::finish);
  label("先连接实体遥控器，再学习方向、确定和返回等按键。配置保存在这台手机上，用于操作悦伴；启用「悦伴手机遥控」辅助功能后也可操作红果。",15);
  button("连接蓝牙遥控器","bluetooth",()->{try{startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}catch(RuntimeException e){Toast.makeText(this,"无法打开蓝牙设置",Toast.LENGTH_SHORT).show();}});
  button("按键列表 · 查看和修改映射","key-list",()->openEditor(false));
  button("学习新遥控器 / 重新学习","learn",()->{learning=true;testing=false;index=0;deviceId=null;deviceName=null;pending=null;draft.clear();render();});
  button("测试按键","test",()->{testing=true;render();});
  for(String id:profiles.visible()){
   label(profiles.name(id)+(profiles.enabled(id)?" · 已启用":" · 已停用"),18);
   button(profiles.enabled(id)?"停用这只遥控器的配置":"启用这只遥控器的配置","toggle:"+id,()->{profiles.enable(id,!profiles.enabled(id));render();});
   button("删除配置，恢复默认","reset:"+id,()->SettingsUi.dialog(this).setTitle("恢复默认按键？").setMessage("仅删除「"+profiles.name(id)+"」的学习配置，其他遥控器不变。").setNegativeButton("取消",null).setPositiveButton("恢复默认",(d,w)->{profiles.remove(id);render();}).show());
  }
  button("遥控器示意图","visual-map",()->openEditor(true));
  label("需要调整游戏内的手柄按键时，请在模拟器中设置。",14);
 }
 void showMappingTools(){management=true;editor.persistDraft();editor.dispose();editor=null;render();}
 private void openEditor(boolean diagram){editor=new RemoteMappingEditor(this,profiles,()->{editor=null;if(management)render();else finish();});editor.diagram=diagram;editor.show();}
 @Override public boolean dispatchKeyEvent(KeyEvent e){
  boolean bindBack=((editor!=null && editor.selected==5)||(learning && index==5)) && RemoteProfiles.identity(e.getDevice())!=null;
  if(e.getKeyCode()==KeyEvent.KEYCODE_BACK && !bindBack){
   if(e.getAction()==KeyEvent.ACTION_UP && !e.isCanceled())onBackPressed();
   return true;
  }
  if(PhoneRemoteInput.dispatchingKey())return super.dispatchKeyEvent(e);
  if(editor!=null)return editor.key(e)||super.dispatchKeyEvent(normalInput.map(e));
  if(!learning&&!testing){return super.dispatchKeyEvent(normalInput.map(e));}
  if(testing){if(e.getAction()==KeyEvent.ACTION_DOWN){String id=RemoteProfiles.identity(e.getDevice());int key=profiles.target(id,RemoteProfiles.source(e),e.getKeyCode(),false,switchKey());int normalized=RemoteKeys.normalize(key,false);status.setText((e.getDevice()==null?"未知设备":e.getDevice().getName())+"\n收到："+KeyEvent.keyCodeToString(e.getKeyCode())+"\n识别："+KeyEvent.keyCodeToString(normalized)+(id!=null&&profiles.enabled(id)?"\n已使用学习配置":"\n使用默认按键"));}return true;}
  if(index>=RemoteProfiles.TARGETS.length)return true;
  String id=RemoteProfiles.identity(e.getDevice()),source=RemoteProfiles.source(e);
  if(id==null){status.setText("请使用已连接的实体遥控器。");return true;}
  if(deviceId!=null&&!deviceId.equals(id)){status.setText("请继续使用同一只遥控器；换设备请取消后重来。");return true;}
  if(!RemoteProfiles.allowed(e.getKeyCode(),e.getScanCode(),switchKey())){status.setText("这个键保留原用途，请换一个键。");return true;}
  if(e.getAction()==KeyEvent.ACTION_DOWN){if(e.getRepeatCount()!=0||pending!=null)return true;if(draft.containsKey(source)){status.setText("这个键已用于其他操作，请换一个键。");return true;}deviceId=id;deviceName=e.getDevice().getName();pending=source;pendingDevice=e.getDeviceId();status.setText("已收到，请松开按键…");return true;}
  if(e.getAction()==KeyEvent.ACTION_UP&&source.equals(pending)){pending=null;if(e.isCanceled()){status.setText("按键已取消，请重试。");return true;}draft.put(source,RemoteProfiles.TARGETS[index]);index++;render();}return true;
 }
 private int switchKey(){return getSharedPreferences("split",0).getInt("switch_key",KeyEvent.KEYCODE_FORWARD_DEL);}
 @Override public void onBackPressed(){if(editor!=null){editor.close();return;}if(learning||testing){learning=false;testing=false;draft.clear();pending=null;render();}else super.onBackPressed();}
}
