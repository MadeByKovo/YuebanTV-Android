package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Visual editor shares the same persisted profiles as guided learning. */
final class RemoteMappingEditor {
 Context ui;
 final Activity activity; final RemoteProfiles profiles; final Runnable done;
 final AmbientControlGlass.Skin skin;
 final Set<String> channels=new LinkedHashSet<>(); final android.os.Handler timer=new android.os.Handler(android.os.Looper.getMainLooper()); int captureEpoch; boolean disposed;
 final Map<String,Integer> draft=new LinkedHashMap<>();
 String id,name,pending; int selected=-1,pendingDevice=-1; boolean dirty,testing;
 LinearLayout root; TextView status; final Map<Integer,Button> keys=new HashMap<>();
 RemoteMappingEditor(Activity a,RemoteProfiles p,Runnable d){activity=a;ui=a;profiles=p;done=d;skin=AmbientControlGlass.from(a);restoreDraft();}
 // Record ownership when a channel is selected or explicitly joined. Restoring
 // a draft must not turn an old selection into a fresh transfer request.
 private final Map<String,String> owners=new LinkedHashMap<>();
 private boolean needsReview;
 private void rememberOwners(){
  needsReview=false;
  owners.clear();
  owners.putAll(profiles.ownersOf(channels));
 }
 void persistDraft(){
  if(!dirty)return;
  try{
   org.json.JSONObject state=new org.json.JSONObject().put("id",id).put("name",name)
     .put("map",new org.json.JSONObject(draft)).put("channels",new org.json.JSONArray(channels))
     .put("owners",needsReview ? null : new org.json.JSONObject(owners));
   activity.getSharedPreferences("remote_editor_draft",0).edit().putString("draft",state.toString()).apply();
  }catch(org.json.JSONException ignored){}
 }
 void restoreDraft(){
  try{
   String raw=activity.getSharedPreferences("remote_editor_draft",0).getString("draft",null);
   if(raw==null)return;
   org.json.JSONObject state=new org.json.JSONObject(raw);
   id=state.getString("id");name=state.getString("name");
   org.json.JSONObject map=state.getJSONObject("map");
   Iterator<String> it=map.keys();
   while(it.hasNext()){String k=it.next();draft.put(k,map.getInt(k));}
   org.json.JSONArray list=state.getJSONArray("channels");
   for(int i=0;i<list.length();i++)channels.add(list.getString(i));
   org.json.JSONObject saved=state.optJSONObject("owners");
   rememberOwners();
   for(String member:channels){
    if(saved!=null && saved.has(member)){
     owners.put(member,saved.getString(member));
    }else{
     // Pre-G14 drafts did not record a transfer. Do not take a channel
     // from an unrelated saved remote without a fresh confirmation.
     String current=owners.get(member);
     if(!current.isEmpty() && !current.equals(id))needsReview=true;
    }
   }
   dirty=true;
  }catch(Exception invalid){
   owners.clear();draft.clear();channels.clear();id=null;name=null;
  }
 }
 void clearDraft(){activity.getSharedPreferences("remote_editor_draft",0).edit().remove("draft").apply();}
 void dispose(){persistDraft();disposed=true;captureEpoch++;timer.removeCallbacksAndMessages(null);}
 int dp(int n){return SettingsUi.dp(ui,n);}
 TextView text(String value,int size){TextView v=new TextView(ui);v.setText(value);v.setTextSize(size);v.setTextColor(SettingsUi.ink(activity));v.setPadding(dp(8),dp(8),dp(8),dp(8));return v;}
 Button button(String value,String tag,Runnable action){Button b=new Button(ui);b.setText(value);b.setTag(tag);SettingsUi.button(b);b.setOnClickListener(v->action.run());return b;}
 void add(LinearLayout parent,View child){parent.addView(child,new LinearLayout.LayoutParams(-1,-2));}
 void choose(String device){
  clearDraft();id=device;name=device==null?null:profiles.name(device);
  draft.clear();channels.clear();
  if(device!=null){draft.putAll(profiles.read(device));channels.addAll(profiles.channels(device));}
  rememberOwners();
  dirty=false;selected=-1;pending=null;testing=false;show();
 }
 android.graphics.drawable.GradientDrawable shape(int color,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 Button compact(String title,String tag,Runnable action,boolean primary){Button b=button(title,tag,action);b.setTextSize(13);b.setAllCaps(false);b.setMinHeight(0);b.setMinimumHeight(0);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(8),0,dp(8),0);
  if(skin!=null){
   skin.control(b,dp(12));
   b.setSelected(primary);
   return b;
  }
  android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();bg.addState(new int[]{android.R.attr.state_focused},shape(0xff386b91,12));bg.addState(new int[]{android.R.attr.state_pressed},shape(0xff386b91,12));bg.addState(new int[]{},shape(primary?0xffcfdfed:0xff202b38,12));b.setBackground(bg);b.setTextColor(primary?0xff172432:0xffe0e7f0);return b;}
 void gap(LinearLayout p,int size){p.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(size)));}
 boolean diagram;
 private RemoteMappingBoard buildBoard(boolean wide) {
   RemoteMappingBoard board=new RemoteMappingBoard(ui,selected,wide);
   board.setGravity(Gravity.CENTER);
   LinearLayout left=new LinearLayout(ui),right=new LinearLayout(ui);
   left.setOrientation(LinearLayout.VERTICAL);right.setOrientation(LinearLayout.VERTICAL);
   int columnWidth=dp(wide ? 124 : 104);
   board.addView(left,new LinearLayout.LayoutParams(columnWidth,-2));
   RemoteHandset handset=new RemoteHandset(this);
   if (wide) {
    android.graphics.drawable.GradientDrawable shell=shape(AmbientTokens.translucent(skin.ink,26),26);
    shell.setStroke(dp(1),AmbientTokens.translucent(skin.ink,54));
    handset.setBackground(shell);
   }
   LinearLayout.LayoutParams handsetSize=new LinearLayout.LayoutParams(dp(RemoteHandset.WIDTH),dp(RemoteHandset.HEIGHT));
   int rail=wide ? 32 : (activity.getResources().getConfiguration().screenWidthDp>=540?36:14);
   handsetSize.setMargins(dp(rail),0,dp(rail),0);board.addView(handset,handsetSize);
   board.addView(right,new LinearLayout.LayoutParams(columnWidth,-2));

   int[] order={7,10,9,0,2,5,12,13,8,11,4,3,1,6,14};
   for(int j=0;j<order.length;j++){
    int index=order[j];String binding=source(RemoteProfiles.TARGETS[index]);
    Button card=compact(RemoteProfiles.LABELS[index]+"\n"+(binding==null?"点击绑定":display(binding)),"map-row:"+index,()->capture(index),selected==index);
    if (wide) {
     card.setTextSize(14);
     card.setIncludeFontPadding(false);
     android.text.SpannableString lines=new android.text.SpannableString(card.getText());
     int detail=lines.toString().indexOf('\n')+1;
     lines.setSpan(new android.text.style.RelativeSizeSpan(.82f),detail,lines.length(),0);
     lines.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,detail-1,0);
     card.setText(lines);
    }
    card.setGravity(Gravity.CENTER);card.setMaxLines(2);card.setEllipsize(android.text.TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,dp(48));size.setMargins(dp(3),dp(2),dp(3),dp(2));
    (j<8?left:right).addView(card,size);board.link(index,card,keys.get(index));
   }
   return board;
 }

 // The mirrored phone can report a 360 dp high screen even on a 1080p TV.
 // Give the diagram and its labels one local coordinate system, including hit targets.
 private boolean prepareWideLayout() {
  ui=activity;
  if (!diagram || skin==null) return false;
  Configuration config=activity.getResources().getConfiguration();
  float density=activity.getResources().getDisplayMetrics().density;
  int w=Math.round(config.screenWidthDp*density), h=Math.round(config.screenHeightDp*density);
  if (android.os.Build.VERSION.SDK_INT>=30 && MonitorLayout.enabled(activity)) {
   android.graphics.Rect bounds=activity.getWindowManager().getCurrentWindowMetrics().getBounds();
   w=bounds.width(); h=bounds.height();
  }
  if (w<=0 || h<=0 || w<1.35f*h) return false;
  Configuration local=new Configuration();
  local.densityDpi=Math.max(1,(int)(160f*Math.min(w/828f,h/468f)));
  ContextThemeWrapper context=new ContextThemeWrapper(activity,0);
  context.applyOverrideConfiguration(local);
  ui=context;
  return true;
 }

 private String prompt() {
  if(testing)return "按键测试中 · 只显示结果，不执行操作";
  if(selected>=0)return "请按下并松开遥控器的「"+RemoteProfiles.LABELS[selected]+"」键";
  return diagram?"点选按键卡片或图上的键，再按一下实体键":"选择要设置的操作，再按一下实体键";
 }

 private void wideAction(LinearLayout parent,String label,String tag,Runnable action,boolean primary) {
  Button control=compact(label,tag,action,primary);
  control.setGravity(Gravity.CENTER);
  control.setTextSize(15);
  control.setSingleLine();
  control.setEllipsize(android.text.TextUtils.TruncateAt.END);
  LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,dp(40));
  size.topMargin=dp(7);
  parent.addView(control,size);
 }

 private void showWide() {
  root=new LinearLayout(ui);
  root.setGravity(Gravity.CENTER);
  SettingsUi.background(root,0,AmbientControlGlass.Layer.SETTINGS);
  root.setPadding(dp(20),dp(14),dp(20),dp(14));
  LinearLayout panel=new LinearLayout(ui);
  panel.setOrientation(LinearLayout.VERTICAL);
  panel.setPadding(dp(14),dp(12),dp(14),dp(14));
  panel.setBackground(skin.inset(dp(18)));
  root.addView(panel,new LinearLayout.LayoutParams(dp(268),-1));
  LinearLayout header=new LinearLayout(ui);
  header.setGravity(Gravity.CENTER_VERTICAL);
  header.addView(compact("‹","map-close",this::close,false),new LinearLayout.LayoutParams(dp(36),dp(36)));
  header.addView(text("按键映射",21),new LinearLayout.LayoutParams(0,-2,1));
  add(panel,header);

  ScrollView scroll=new ScrollView(ui);
  scroll.setFocusable(false);
  LinearLayout devices=new LinearLayout(ui);
  devices.setOrientation(LinearLayout.VERTICAL);
  scroll.addView(devices);
  panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  TextView device=text(name==null?"等待遥控器识别":name,15);
  device.setMaxLines(2);
  device.setEllipsize(android.text.TextUtils.TruncateAt.END);
  add(devices,device);
  TextView progress=text("已设置  "+draft.size()+" / "+RemoteProfiles.TARGETS.length,14);
  progress.setTextColor(skin.muted);
  add(devices,progress);
  LinearLayout actions=new LinearLayout(ui);
  actions.addView(compact("＋ 新设备","map-new",()->discardThen(()->choose(null)),false),new LinearLayout.LayoutParams(0,dp(36),1));
  actions.addView(new View(ui),new LinearLayout.LayoutParams(dp(6),1));
  actions.addView(compact("按键工具","map-tools",()->((RemoteLearningActivity)activity).showMappingTools(),false),new LinearLayout.LayoutParams(0,dp(36),1));
  add(devices,actions);
  for(String saved:profiles.visible()){
   wideAction(devices,profiles.name(saved),"map-device:"+saved,()->discardThen(()->choose(saved)),saved.equals(id));
  }
  status=text(prompt(),14);
  status.setMinLines(2);
  status.setMaxLines(4);
  status.setEllipsize(android.text.TextUtils.TruncateAt.END);
  add(panel,status);
  if(selected>=0)wideAction(panel,"取消本次绑定","map-cancel-key",()->{selected=-1;pending=null;show();},false);
  wideAction(panel,testing?"结束测试":"测试按键","map-test",()->{testing=!testing;selected=-1;pending=null;show();},false);
  wideAction(panel,"保存并应用","map-save",this::save,true);
  keys.clear();
  root.addView(buildBoard(true),new LinearLayout.LayoutParams(0,-1,1));
  activity.setContentView(root);
 }

 void show(){
  if(prepareWideLayout()){showWide();return;}
  root=new LinearLayout(activity);root.setOrientation(LinearLayout.VERTICAL);if(skin==null)root.setBackgroundColor(0xff101720);else SettingsUi.background(root,0,AmbientControlGlass.Layer.SETTINGS);root.setPadding(dp(20),dp(18),dp(20),dp(14));activity.setContentView(root);
  LinearLayout heading=new LinearLayout(activity);heading.setGravity(Gravity.CENTER_VERTICAL);add(root,heading);
  heading.addView(compact("‹","map-close",this::close,false),new LinearLayout.LayoutParams(dp(38),dp(38)));
  TextView title=text("按键映射",24);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  if(diagram)heading.addView(compact("按键工具","map-tools",()->((RemoteLearningActivity)activity).showMappingTools(),false));
  LinearLayout devicebar=new LinearLayout(activity);devicebar.setGravity(Gravity.CENTER_VERTICAL);devicebar.setPadding(dp(10),dp(8),dp(10),dp(8));devicebar.setBackground(skin==null?shape(0xff19232e,14):skin.inset(dp(14)));add(root,devicebar);
  TextView device=text(name==null?"遥控器  ·  等待按键识别":name,13);device.setMaxLines(2);devicebar.addView(device,new LinearLayout.LayoutParams(0,-2,1));devicebar.addView(compact("＋ 新设备","map-new",()->discardThen(()->choose(null)),false),new LinearLayout.LayoutParams(dp(88),dp(36)));
  if(!profiles.visible().isEmpty()){HorizontalScrollView deviceScroll=new HorizontalScrollView(activity);LinearLayout list=new LinearLayout(activity);deviceScroll.addView(list);add(root,deviceScroll);for(String saved:profiles.visible()){Button b=compact(profiles.name(saved),"map-device:"+saved,()->discardThen(()->choose(saved)),false);list.addView(b,new LinearLayout.LayoutParams(dp(170),dp(36)));}}
  ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));LinearLayout content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);scroll.addView(content);gap(content,18);
  LinearLayout caption=new LinearLayout(activity);TextView section=text("选择按键",15);caption.addView(section,new LinearLayout.LayoutParams(0,-2,1));TextView progress=text(draft.size()+" / "+RemoteProfiles.TARGETS.length+" 已设置",12);progress.setTextColor(skin==null?0xff8eabc0:skin.muted);caption.addView(progress);add(content,caption);gap(content,8);
  keys.clear();
  if(diagram){
   RemoteMappingBoard board=buildBoard(false);
   HorizontalScrollView viewport=new HorizontalScrollView(activity);viewport.setFillViewport(true);
   board.setMinimumWidth(dp(420));viewport.addView(board);add(content,viewport);
  }else{
   for(int i=0;i<RemoteProfiles.TARGETS.length;i++){
    final int index=i;
    String binding=source(RemoteProfiles.TARGETS[i]);
    Button row=compact(RemoteProfiles.LABELS[i]+"     "+(binding==null?"未绑定":display(binding)),"map-row:"+i,()->capture(index),selected==i);
    row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setTextSize(16);
    content.addView(row,new LinearLayout.LayoutParams(-1,dp(48)));gap(content,4);keys.put(i,row);
   }
  }
  status=text(prompt(),13);status.setTextColor(skin==null?0xffa9cbe0:skin.muted);status.setGravity(Gravity.CENTER);add(root,status);
  if(selected>=0)add(root,compact("取消本次绑定","map-cancel-key",()->{selected=-1;pending=null;show();},false));
  LinearLayout footer=new LinearLayout(activity);footer.setGravity(Gravity.CENTER_VERTICAL);gap(root,10);add(root,footer);footer.addView(compact(testing?"结束测试":"测试按键","map-test",()->{testing=!testing;selected=-1;pending=null;show();},false),new LinearLayout.LayoutParams(0,dp(46),1));LinearLayout.LayoutParams savep=new LinearLayout.LayoutParams(0,dp(46),1.6f);savep.leftMargin=dp(10);footer.addView(compact("保存并应用","map-save",this::save,true),savep);
 }
 String source(int target){for(Map.Entry<String,Integer> e:draft.entrySet())if(e.getValue()==target)return e.getKey();return null;}
 String display(String source){try{return KeyEvent.keyCodeToString(Integer.parseInt(source.split(":")[0])).replace("KEYCODE_","");}catch(RuntimeException e){return source;}}
 void disconnected(int device){if(pendingDevice==device){pending=null;pendingDevice=-1;if(status!=null)status.setText("设备连接已变化，请重新按键。");}}
 void capture(int index){selected=index;testing=false;pending=null;show();final int ticket=++captureEpoch;timer.postDelayed(()->{if(!disposed&&ticket==captureEpoch&&selected>=0){selected=-1;pending=null;show();status.setText("未收到按键。系统或遥控器可能已处理它，可改用其他实体键绑定。");}},12000);}
 void bind(String device,String deviceName,String source,int target){if(id==null){id=device;name=deviceName;}if(channels.add(device))owners.putAll(profiles.ownersOf(Collections.singleton(device)));
  draft.values().removeIf(value->value==target);draft.put(source,target);dirty=true;persistDraft();selected=-1;pending=null;captureEpoch++;show();status.setText("已记录 · 请选择下一个按键，或保存并应用。");}
 boolean sameVendor(String a,String b){return a!=null&&b!=null&&a.substring(0,a.lastIndexOf(':')).equals(b.substring(0,b.lastIndexOf(':')));}

 void discardThen(Runnable next){if(!dirty){next.run();return;}SettingsUi.dialog(activity).setTitle("放弃未保存的映射？").setNegativeButton("继续编辑",null).setPositiveButton("放弃",(d,w)->next.run()).show();}
 void close(){discardThen(()->{clearDraft();dirty=false;dispose();done.run();});}
 void save(){
  if(id==null){status.setText("请先选择一个功能并按下实体遥控器按键。");return;}
  for(int i=0;i<6;i++)if(!draft.containsValue(RemoteProfiles.TARGETS[i])){status.setText("还没有设置「"+RemoteProfiles.LABELS[i]+"」，请先完成六个基本按键。");return;}
  if(needsReview || !channels.contains(id) || !owners.equals(profiles.ownersOf(owners.keySet()))){
   status.setText("输入通道已变更，草稿已保留。请重新选择遥控器后核对。");
   return;
  }
  try{
   id=profiles.saveLocal(id,name,draft,channels);
   channels.clear();
   channels.addAll(profiles.channels(id));
   rememberOwners();
  }catch(IllegalArgumentException e){status.setText("无法保存，请检查配置数量和基本按键。");return;}
  dirty=false;clearDraft();selected=-1;pending=null;testing=false;show();status.setText("按键映射已保存，可在悦伴中使用。");
 }
 boolean key(KeyEvent event){
  if(selected<0&&!testing)return false;
  String device=RemoteProfiles.identity(event.getDevice()),source=RemoteProfiles.source(event);
  if(testing){if(event.getAction()==0){Integer target=id!=null&&channels.contains(device)?draft.get(source):null;status.setText((event.getDevice()==null?"未知设备":event.getDevice().getName())+"\n收到："+display(source)+"\n映射："+(target==null?"未设置":KeyEvent.keyCodeToString(target).replace("KEYCODE_","")));for(Map.Entry<Integer,Button> e:keys.entrySet())e.getValue().setAlpha(target!=null&&RemoteProfiles.TARGETS[e.getKey()]==target?1f:0.55f);}return true;}
  if(device==null){status.setText("请使用实体遥控器。");return true;}
  if(id!=null&&!channels.contains(device)&&!sameVendor(id,device)){status.setText("这是不同型号的设备，请添加另一只遥控器。");return true;}
  int split=activity.getSharedPreferences("split",0).getInt("switch_key",112);
  if(!RemoteProfiles.allowed(event.getKeyCode(),event.getScanCode(),split)){status.setText("这个系统键保留原用途，请换一个键。");return true;}
  if(event.getAction()==0){if(event.getRepeatCount()!=0||pending!=null)return true;pending=source;pendingDevice=event.getDeviceId();status.setText("已收到，请松开按键…");return true;}
  if(event.getAction()==1&&source.equals(pending)&&pendingDevice==event.getDeviceId()){pending=null;if(event.isCanceled()){status.setText("按键已取消，请重试。");return true;}final int target=RemoteProfiles.TARGETS[selected];final String deviceName=event.getDevice().getName();boolean extra=id!=null&&!channels.contains(device);Integer old=draft.get(source);boolean conflict=old!=null&&old!=target;
   if(extra||conflict){selected=-1;captureEpoch++;show();String message=extra?"这个键来自同一型号的另一个输入通道。确认它属于你正在使用的这只遥控器后，加入当前配置。":"这个键已经用于其他功能。移到当前功能后，原功能需要重新绑定。";SettingsUi.dialog(activity).setTitle(extra?"加入遥控器输入通道？":"调整按键绑定？").setMessage(message).setNegativeButton("取消",null).setPositiveButton("确认",(d,w)->bind(device,deviceName,source,target)).show();}
   else bind(device,deviceName,source,target);
  }
  return true;
 }
}
