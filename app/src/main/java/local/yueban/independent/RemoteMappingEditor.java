package local.yueban.independent;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.view.*;
import android.widget.*;
import java.util.*;

/** Live detection is read-only. Only explicit edits may change a draft. */
final class RemoteMappingEditor {
 Context ui;
 final Activity activity; final RemoteProfiles profiles; final Runnable done;
 final AmbientControlGlass.Skin skin;
 private final RemoteLearningActivity cover;
 final Set<String> channels=new LinkedHashSet<>(); final android.os.Handler timer=new android.os.Handler(android.os.Looper.getMainLooper()); int captureEpoch; boolean disposed;
 final Map<String,Integer> draft=new LinkedHashMap<>();
 private long pendingDown;
 String id,name,pending; int selected=-1,pendingDevice=-1; boolean dirty,testing;
 LinearLayout root; TextView status; final Map<Integer,Button> keys=new HashMap<>();
 RemoteMappingEditor(Activity a,RemoteProfiles p,Runnable d){
  activity=a;ui=a;profiles=p;done=d;skin=AmbientControlGlass.from(a);
  cover=a instanceof RemoteLearningActivity && CoverChildPanel.eligible((RemoteLearningActivity)a)?(RemoteLearningActivity)a:null;
  restoreDraft();
 }
 private int px(int n){return Flip5Cards.screenPx(cover,n);}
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
 void dispose(){if(!detecting)persistDraft();disposed=true;captureEpoch++;timer.removeCallbacksAndMessages(null);}
 int dp(int n){return SettingsUi.dp(ui,n);}
 TextView text(String value,int size){
  TextView v=new TextView(ui);v.setText(value);v.setTextColor(SettingsUi.ink(activity));
  if(cover!=null)CoverPanelLayout.type(cover,v,size>=21?34:size>=16?29:26);else v.setTextSize(size);
  int pad=cover!=null?px(8):dp(8);
  v.setPadding(pad,pad,pad,pad);return v;
 }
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
   if(cover!=null){
    CoverPanelLayout.action(cover,b,27);
    b.setGravity(Gravity.CENTER);
   }
   b.setSelected(primary);
   return b;
  }
  android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();bg.addState(new int[]{android.R.attr.state_focused},shape(0xff386b91,12));bg.addState(new int[]{android.R.attr.state_pressed},shape(0xff386b91,12));bg.addState(new int[]{},shape(primary?0xffcfdfed:0xff202b38,12));b.setBackground(bg);b.setTextColor(primary?0xff172432:0xffe0e7f0);return b;}
 void gap(LinearLayout p,int size){p.addView(new View(activity),new LinearLayout.LayoutParams(1,dp(size)));}
 // Scale the board and its touch targets together. Keep titles, actions
 // and the TV layout in their existing coordinate systems.
 private RemoteMappingBoard fitBoard(boolean wide){
  if(wide)return buildBoard(true);
  if(cover!=null){
   // Keep the handset geometry, callouts and hit rectangles in one coordinate
   // system. A physical key spans 48 units in RemoteHandset.
   Configuration local=new Configuration();
   local.densityDpi=(px(Flip5Cards.TOUCH)*160+47)/48;
   ContextThemeWrapper context=new ContextThemeWrapper(activity,0);
   context.applyOverrideConfiguration(local);
   ui=context;
   try{return buildBoard(false);}finally{ui=activity;}
  }
  int width=activity.getResources().getConfiguration().screenWidthDp;
  int available=width-(detecting?20:40);
  if(width<=0 || available>=428)return buildBoard(false);
  Configuration local=new Configuration();
  float scale=activity.getResources().getDisplayMetrics().density;
  local.densityDpi=Math.max(1,(int)(160f*scale*Math.max(300,available)/400f));
  ContextThemeWrapper context=new ContextThemeWrapper(activity,0);
  context.applyOverrideConfiguration(local);
  ui=context;
  try{return buildBoard(false);}finally{ui=activity;}
 }
 private RemoteMappingBoard buildBoard(boolean wide) {
   boolean narrow=!wide && ui!=activity && cover==null;
   RemoteMappingBoard board=new RemoteMappingBoard(ui,selected,wide);
   board.setGravity(Gravity.CENTER);
   LinearLayout left=new LinearLayout(ui),right=new LinearLayout(ui);
   left.setOrientation(LinearLayout.VERTICAL);right.setOrientation(LinearLayout.VERTICAL);
   int columnWidth=dp(wide ? 124 : narrow ? 96 : 104);
   if(cover!=null){
    int usable=CoverPanelLayout.bounds(cover).width()-2*px(Flip5Cards.EDGE);
    columnWidth=Math.max(CoverPanelLayout.font(cover,145),(usable-dp(RemoteHandset.WIDTH)-2*px(10))/2);
   }
   board.addView(left,new LinearLayout.LayoutParams(columnWidth,-2));
   RemoteHandset handset=new RemoteHandset(this);
   if (wide) {
    android.graphics.drawable.GradientDrawable shell=shape(AmbientTokens.translucent(skin.ink,26),26);
    shell.setStroke(dp(1),AmbientTokens.translucent(skin.ink,54));
    handset.setBackground(shell);
   }
   LinearLayout.LayoutParams handsetSize=new LinearLayout.LayoutParams(dp(RemoteHandset.WIDTH),dp(RemoteHandset.HEIGHT));
   int rail=wide ? 32 : narrow ? 8 : (activity.getResources().getConfiguration().screenWidthDp>=540?36:14);
   int gutter=cover==null?dp(rail):px(10);
   handsetSize.setMargins(gutter,0,gutter,0);board.addView(handset,handsetSize);
   board.addView(right,new LinearLayout.LayoutParams(columnWidth,-2));

   int[] order={7,10,9,0,2,5,12,13,8,11,4,3,1,6,14};
   for(int j=0;j<order.length;j++){
    int index=order[j];String binding=source(RemoteProfiles.TARGETS[index]);
    Button card=compact(RemoteProfiles.LABELS[index]+"\n"+(detecting?detectionLabel(index):binding==null?"沿用默认":display(binding)),"map-row:"+index,()->capture(index),selected==index);
    if(narrow){card.setTextSize(14);card.setPadding(dp(2),0,dp(2),0);}
    if(cover!=null){
     CoverPanelLayout.type(cover,card,25);
     card.setPadding(px(3),0,px(3),0);
    }
    styleCard(card,wide);
    card.setGravity(Gravity.CENTER);card.setMaxLines(2);card.setEllipsize(android.text.TextUtils.TruncateAt.END);
    LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(-1,cover==null?dp(48):-2);size.setMargins(dp(3),dp(2),dp(3),dp(2));
    (j<8?left:right).addView(card,size);board.link(index,card,keys.get(index));
   }
   return board;
 }

 // The mirrored phone can report a 360 dp high screen even on a 1080p TV.
 // Give the diagram and its labels one local coordinate system, including hit targets.
 private boolean prepareWideLayout() {
  ui=activity;
  if (skin==null || cover!=null) return false;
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
  if(testing)return "等待按键 · 按返回结束测试";
  if(selected>=0)return "按一下你想用来执行「"+RemoteProfiles.LABELS[selected]+"」的实体键";
  if(dirty)return "有未应用的草稿，选择「保存并应用」后生效。";
  return "选要改的功能，按一下实体键，再选「保存并应用」。";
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
  header.addView(text("自定义按键",21),new LinearLayout.LayoutParams(0,-2,1));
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
  actions.addView(compact("高级设置","map-tools",()->((RemoteLearningActivity)activity).showMappingTools(),false),new LinearLayout.LayoutParams(0,dp(36),1));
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

 boolean detecting;
 private final Set<Integer> seen=new HashSet<>();
 private String receiver;
 private TextView detectedCount;
 private RemoteMappingBoard detectionBoard;
 private KeyEvent heldOk;
 private static final long HOLD_MS=600;

 String detectionLabel(int index){
  if(seen.contains(index))return "✓ 已收到";
  switch(RemoteProfiles.TARGETS[index]){
   case KeyEvent.KEYCODE_BACK:return "返回退出";
   case KeyEvent.KEYCODE_HOME:case KeyEvent.KEYCODE_POWER:return "系统按键";
   case KeyEvent.KEYCODE_BUTTON_MODE:return "设备可能接管";
   default:return "待检测";
  }
 }
 private void customize(){
  detecting=false;heldOk=null;detectionBoard=null;show();
  keys.get(4).requestFocusFromTouch();
 }
 private LinearLayout coverScroll(){
  ScrollView scroll=new ScrollView(activity);
  scroll.setTag("cover:map-scroll");
  scroll.setFocusable(false);
  scroll.setScrollbarFadingEnabled(false);
  LinearLayout body=new LinearLayout(activity);
  body.setOrientation(LinearLayout.VERTICAL);
  scroll.addView(body);
  root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  return body;
 }
 private void showDetection(boolean wide){
  root=cover==null?new LinearLayout(ui):new CoverChildPanel(cover,false);
  root.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
  root.setGravity(Gravity.CENTER);
  if(skin==null)root.setBackgroundColor(0xff101720);
  else SettingsUi.background(root,0,AmbientControlGlass.Layer.SETTINGS);
  root.setPadding(dp(wide?20:10),dp(14),dp(wide?20:10),dp(14));
  LinearLayout panel=new LinearLayout(ui);
  panel.setOrientation(LinearLayout.VERTICAL);
  if(wide){
   panel.setPadding(dp(14),dp(12),dp(14),dp(14));
   panel.setBackground(skin.inset(dp(18)));
  }
  if(cover==null)root.addView(panel,new LinearLayout.LayoutParams(wide?dp(268):-1,wide?-1:-2));
  LinearLayout header=new LinearLayout(ui);
  header.setGravity(Gravity.CENTER_VERTICAL);
  int back=cover==null?dp(36):-2;
  header.addView(compact(cover==null?"‹":"返回","map-close",this::close,false),new LinearLayout.LayoutParams(back,back));
  header.addView(text("按键检测",21),new LinearLayout.LayoutParams(0,-2,1));
  if(cover==null)add(panel,header);
  else{
   add(root,header);
   panel=coverScroll();
  }
  detectedCount=text("按一下遥控器上的键",16);
  detectedCount.setTag("map-count");
  add(panel,detectedCount);
  status=text("收到后，图上对应的按键会亮起。",15);
  status.setTag("map-signal");
  status.setMinLines(2);status.setMaxLines(3);
  status.setEllipsize(android.text.TextUtils.TruncateAt.END);
  status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
  add(panel,status);
  if(wide)panel.addView(new View(ui),new LinearLayout.LayoutParams(-1,0,1));
  TextView hint=text("返回退出 · 检测不会改键。系统或遥控器处理的按键可能没有反馈。",13);
  hint.setTextColor(skin==null?0xffa9cbe0:skin.muted);
  if(cover==null)add(panel,hint);
  if(dirty)add(panel,text("有未应用的草稿，进入自定义继续。",13));
  keys.clear();
  detectionBoard=fitBoard(wide);
  if(wide)root.addView(detectionBoard,new LinearLayout.LayoutParams(0,-1,1));
  else{
   HorizontalScrollView viewport=new HorizontalScrollView(ui);
   viewport.setFillViewport(true);viewport.addView(detectionBoard);
   if(cover!=null){add(panel,viewport);add(panel,hint);}
   else{
    ScrollView scroll=new ScrollView(ui);
    scroll.addView(viewport);
    root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
   }
  }
  Button edit=compact("长按确定 · 自定义按键","map-edit",this::customize,true);
  if(cover==null)edit.setTextSize(15);
  edit.setGravity(Gravity.CENTER);
  edit.setFocusedByDefault(true);
  (wide?panel:root).addView(edit,new LinearLayout.LayoutParams(-1,cover==null?dp(46):-2));
  activity.setContentView(root);
  edit.requestFocusFromTouch();
  // A first launch may enter touch mode while the window is attaching.
  edit.post(()->{
   if(!disposed && detecting && root.findFocus()!=edit)edit.requestFocusFromTouch();
  });
 }
 private void markDetected(boolean wide,int index){
  Button card=root.findViewWithTag("map-row:"+index);
  String label=RemoteProfiles.LABELS[index]+"\n"+detectionLabel(index);
  card.setText(label);
  styleCard(card,wide);
  keys.get(index).setContentDescription(label);
 }
 private void styleCard(Button card,boolean wide){
  if(!wide)return;
  card.setTextSize(14);
  card.setIncludeFontPadding(false);
  android.text.SpannableString lines=new android.text.SpannableString(card.getText());
  int detail=lines.toString().indexOf('\n')+1;
  lines.setSpan(new android.text.style.RelativeSizeSpan(.82f),detail,lines.length(),0);
  lines.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),0,detail-1,0);
  card.setText(lines);
 }
 // This receiver sends Forward Delete for its input-source button. Check
 // the same descriptor and scan as the fullscreen shortcut, never just 112.
 private boolean fullscreen(KeyEvent event){
  return event.getKeyCode()==KeyEvent.KEYCODE_FORWARD_DEL && RemoteInput.favoriteKey(event);
 }
 private void detect(KeyEvent event,String device,String source){
  if(device==null){
   heldOk=null;
   if(event.getAction()==KeyEvent.ACTION_DOWN)status.setText("请使用实体遥控器检测。");
   return;
  }
  if(event.getAction()==KeyEvent.ACTION_UP){
   if(heldOk!=null && heldOk.getDeviceId()==event.getDeviceId()
       && heldOk.getKeyCode()==event.getKeyCode() && heldOk.getScanCode()==event.getScanCode()
       && heldOk.getDownTime()==event.getDownTime()){
    heldOk=null;
    if(!event.isCanceled() && event.getEventTime()-event.getDownTime()>=HOLD_MS)customize();
   }
   return;
  }
  if(event.getAction()!=KeyEvent.ACTION_DOWN || event.getRepeatCount()!=0 || event.isCanceled())return;
  int raw=event.getKeyCode(),scan=event.getScanCode();
  int split=activity.getSharedPreferences("split",0).getInt("switch_key",KeyEvent.KEYCODE_FORWARD_DEL);
  boolean shortcut=fullscreen(event);
  Integer target=profiles.binding(device,source,raw,scan,false,split);
  int actual=shortcut?KeyEvent.KEYCODE_TV_INPUT:RemoteKeys.normalize(target==null?raw:target,false);
  boolean ok=actual==KeyEvent.KEYCODE_DPAD_CENTER || RemoteKeys.normalize(raw,false)==KeyEvent.KEYCODE_DPAD_CENTER;
  heldOk=ok?new KeyEvent(event):null;
  boolean wide=root.getOrientation()==LinearLayout.HORIZONTAL;
  // Composite USB receivers report navigation and media on separate channels.
  String model=event.getDevice().getVendorId()>0 && event.getDevice().getProductId()>0
      ?device.substring(0,device.lastIndexOf(':')):device;
  if(!model.equals(receiver)){
   receiver=model;seen.clear();
   for(int i:keys.keySet())markDetected(wide,i);
  }
  int hit=-1;
  for(Map.Entry<Integer,Button> e:keys.entrySet()){
   boolean match=RemoteProfiles.TARGETS[e.getKey()]==actual;
   if(match)hit=e.getKey();
   e.getValue().setActivated(match);
   e.getValue().setAlpha(match || seen.contains(e.getKey())?1f:.6f);
  }
  if(hit>=0 && seen.add(hit))markDetected(wide,hit);
  detectionBoard.invalidate();
  detectedCount.setText("图上已识别 "+seen.size()+" 个按键");
  String reason=shortcut?"红果全屏快捷键":raw==split?"分屏切换快捷键":
    !RemoteProfiles.allowed(raw,scan,split)?"系统保留":target!=null?"已自定义":hit>=0?"使用默认按键":"图上没有对应键";
  String label=hit>=0?RemoteProfiles.LABELS[hit]:"收到按键 "+raw+" / "+scan;
  status.setText(label+" · "+reason+"\n"+event.getDevice().getName());
 }
 void show(){
  if(detecting){showDetection(prepareWideLayout());return;}
  if(prepareWideLayout()){showWide();return;}
  root=cover==null?new LinearLayout(activity):new CoverChildPanel(cover,false);root.setOrientation(LinearLayout.VERTICAL);if(skin==null)root.setBackgroundColor(0xff101720);else SettingsUi.background(root,0,AmbientControlGlass.Layer.SETTINGS);root.setPadding(dp(20),dp(18),dp(20),dp(14));activity.setContentView(root);
  LinearLayout heading=new LinearLayout(activity);heading.setGravity(Gravity.CENTER_VERTICAL);add(root,heading);
  int back=cover==null?dp(38):-2;
  heading.addView(compact(cover==null?"‹":"返回","map-close",this::close,false),new LinearLayout.LayoutParams(back,back));
  TextView title=text("自定义按键",24);heading.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  heading.addView(compact("高级设置","map-tools",()->((RemoteLearningActivity)activity).showMappingTools(),false));
  LinearLayout details=cover==null?root:coverScroll();
  LinearLayout devicebar=new LinearLayout(activity);devicebar.setGravity(Gravity.CENTER_VERTICAL);devicebar.setPadding(dp(10),dp(8),dp(10),dp(8));devicebar.setBackground(skin==null?shape(0xff19232e,14):skin.inset(dp(14)));add(details,devicebar);
  TextView device=text(name==null?"遥控器  ·  等待按键识别":name,13);device.setMaxLines(2);devicebar.addView(device,new LinearLayout.LayoutParams(0,-2,1));devicebar.addView(compact("＋ 新设备","map-new",()->discardThen(()->choose(null)),false),new LinearLayout.LayoutParams(cover==null?dp(88):-2,cover==null?dp(36):-2));
  if(!profiles.visible().isEmpty()){HorizontalScrollView deviceScroll=new HorizontalScrollView(activity);LinearLayout list=new LinearLayout(activity);deviceScroll.addView(list);add(details,deviceScroll);for(String saved:profiles.visible()){Button b=compact(profiles.name(saved),"map-device:"+saved,()->discardThen(()->choose(saved)),false);list.addView(b,new LinearLayout.LayoutParams(cover==null?dp(170):px(310),cover==null?dp(36):-2));}}
  LinearLayout content=details;
  if(cover==null){
   ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(true);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));content=new LinearLayout(activity);content.setOrientation(LinearLayout.VERTICAL);scroll.addView(content);gap(content,18);
  }
  LinearLayout caption=new LinearLayout(activity);TextView section=text("选择按键",15);caption.addView(section,new LinearLayout.LayoutParams(0,-2,1));TextView progress=text(draft.size()+" / "+RemoteProfiles.TARGETS.length+" 已设置",12);progress.setTextColor(skin==null?0xff8eabc0:skin.muted);caption.addView(progress);add(content,caption);gap(content,8);
  keys.clear();
   RemoteMappingBoard board=fitBoard(false);
   HorizontalScrollView viewport=new HorizontalScrollView(activity);viewport.setFillViewport(true);
   viewport.addView(board);add(content,viewport);
  status=text(prompt(),13);status.setTextColor(skin==null?0xffa9cbe0:skin.muted);status.setGravity(Gravity.CENTER);add(root,status);
  if(selected>=0)add(root,compact("取消本次绑定","map-cancel-key",()->{selected=-1;pending=null;show();},false));
  int actionHeight=cover==null?dp(46):-2;
  LinearLayout footer=new LinearLayout(activity);footer.setGravity(Gravity.CENTER_VERTICAL);if(cover==null)gap(root,10);add(root,footer);footer.addView(compact(testing?"结束测试":"测试按键","map-test",()->{testing=!testing;selected=-1;pending=null;show();},false),new LinearLayout.LayoutParams(0,actionHeight,1));LinearLayout.LayoutParams savep=new LinearLayout.LayoutParams(0,actionHeight,1.6f);savep.leftMargin=dp(10);footer.addView(compact("保存并应用","map-save",this::save,true),savep);
 }
 String source(int target){for(Map.Entry<String,Integer> e:draft.entrySet())if(e.getValue()==target)return e.getKey();return null;}
 String display(String source){try{return KeyEvent.keyCodeToString(Integer.parseInt(source.split(":")[0])).replace("KEYCODE_","");}catch(RuntimeException e){return source;}}
 void disconnected(int device){if(heldOk!=null&&heldOk.getDeviceId()==device)heldOk=null;if(pendingDevice==device){pending=null;pendingDevice=-1;if(status!=null)status.setText("设备连接已变化，请重新按键。");}}
 void capture(int index){detecting=false;heldOk=null;detectionBoard=null;selected=index;testing=false;pending=null;show();final int ticket=++captureEpoch;timer.postDelayed(()->{if(!disposed&&ticket==captureEpoch&&selected>=0){selected=-1;pending=null;show();status.setText("未收到按键。系统或遥控器可能已处理它，可改用其他实体键绑定。");}},12000);}
 void bind(String device,String deviceName,String source,int target){if(id==null){id=device;name=deviceName;}if(channels.add(device))owners.putAll(profiles.ownersOf(Collections.singleton(device)));
  draft.values().removeIf(value->value==target);draft.put(source,target);dirty=true;persistDraft();selected=-1;pending=null;captureEpoch++;show();status.setText("已记录 · 请选择下一个按键，或保存并应用。");}
 boolean sameVendor(String a,String b){return a!=null&&b!=null&&a.substring(0,a.lastIndexOf(':')).equals(b.substring(0,b.lastIndexOf(':')));}

 void discardThen(Runnable next){if(!dirty){next.run();return;}SettingsUi.dialog(activity).setTitle("放弃未保存的映射？").setNegativeButton("继续编辑",null).setPositiveButton("放弃",(d,w)->next.run()).show();}
 private void exitEditor(boolean discard){
  if(disposed)return;
  if(discard){clearDraft();dirty=false;}
  dispose(); // Persist any pending edit without applying it to the active profile.
  done.run();
 }
 void close(){
  if(detecting){exitEditor(false);return;}
  if(!dirty){exitEditor(true);return;}
  android.app.AlertDialog dialog=SettingsUi.dialog(activity)
    .setTitle("按键映射尚未保存")
    .setMessage("再按返回可保留草稿并退出。改动尚未应用。")
    .setNegativeButton("继续编辑",null)
    .setPositiveButton("放弃改动",(d,w)->exitEditor(true))
    .setOnCancelListener(d->exitEditor(false))
    .create();
  dialog.setCanceledOnTouchOutside(false);
  dialog.show();
 }
 void save(){
  if(id==null){status.setText("请先选择一个功能并按下实体遥控器按键。");return;}
  if(draft.isEmpty()){status.setText("请先设置一个按键。");return;}
  if(needsReview || !channels.contains(id) || !owners.equals(profiles.ownersOf(owners.keySet()))){
   status.setText("输入通道已变更，草稿已保留。请重新选择遥控器后核对。");
   return;
  }
  try{
   id=profiles.saveEditor(id,name,draft,channels);
   channels.clear();
   channels.addAll(profiles.channels(id));
   rememberOwners();
  }catch(IllegalArgumentException e){status.setText("无法保存，请检查配置数量和按键。");return;}
  dirty=false;clearDraft();selected=-1;pending=null;testing=false;show();status.setText("按键映射已保存，可在悦伴中使用。");
 }
 private String actionLabel(int code){
  for(int i=0;i<RemoteProfiles.TARGETS.length;i++)
   if(code==RemoteProfiles.TARGETS[i])return RemoteProfiles.LABELS[i];
  return display(code+":0");
 }
 boolean key(KeyEvent event){
  if(detecting){
   detect(event,RemoteProfiles.identity(event.getDevice()),RemoteProfiles.source(event));
   return true;
  }
  if(selected<0&&!testing)return false;
  String device=RemoteProfiles.identity(event.getDevice()),source=RemoteProfiles.source(event);
  if(testing){
   if(event.getAction()!=KeyEvent.ACTION_DOWN || event.getRepeatCount()!=0)return true;
   int split=activity.getSharedPreferences("split",0).getInt("switch_key",112);
   int raw=event.getKeyCode(), scan=event.getScanCode();
   boolean preview=dirty && channels.contains(device);
   Integer target=preview
       ? (RemoteProfiles.allowed(raw,scan,split)?draft.get(source):null)
       : profiles.binding(device,source,raw,scan,false,split);
   int actual=RemoteKeys.normalize(target==null?raw:target,false);
   String origin=target==null?"使用默认按键":preview?"当前草稿":"已自定义";
   String name=event.getDevice()==null?"未知设备":event.getDevice().getName();
   status.setText("识别："+actionLabel(actual)+" · "+origin+"\n收到："+display(source)+"\n"+name);
   for(Map.Entry<Integer,Button> e:keys.entrySet())
    e.getValue().setAlpha(RemoteProfiles.TARGETS[e.getKey()]==actual?1f:0.55f);
   return true;
  }
  if(device==null){status.setText("请使用实体遥控器。");return true;}
  if(id!=null&&!channels.contains(device)&&!sameVendor(id,device)){status.setText("这是不同型号的设备，请添加另一只遥控器。");return true;}
  int split=activity.getSharedPreferences("split",0).getInt("switch_key",112);
  if(fullscreen(event)){status.setText("这是红果全屏快捷键，请换一个键。");return true;}
  if(!RemoteProfiles.allowed(event.getKeyCode(),event.getScanCode(),split)){status.setText("这个系统键保留原用途，请换一个键。");return true;}
  if(event.getAction()==0){if(event.getRepeatCount()!=0||pending!=null)return true;pending=source;pendingDevice=event.getDeviceId();pendingDown=event.getDownTime();status.setText("已收到，请松开按键…");return true;}
  if(event.getAction()==1&&source.equals(pending)&&pendingDevice==event.getDeviceId()){pending=null;if(event.isCanceled() || pendingDown!=event.getDownTime()){status.setText("按键已取消，请重试。");return true;}
   // Starting from the diagram without first selecting a saved device must
   // not replace all its previous bindings with the first edited button.
   if(id==null){
    String owner=profiles.ownersOf(Collections.singleton(device)).get(device);
    if(!owner.isEmpty()){
     id=owner;name=profiles.name(owner);draft.putAll(profiles.read(owner));
     channels.addAll(profiles.channels(owner));rememberOwners();
    }
   }
   final int target=RemoteProfiles.TARGETS[selected];final String deviceName=event.getDevice().getName();boolean extra=id!=null&&!channels.contains(device);Integer old=draft.get(source);boolean conflict=old!=null&&old!=target;
   if(extra||conflict){selected=-1;captureEpoch++;show();String message=extra?"这个键来自同一型号的另一个输入通道。确认它属于你正在使用的这只遥控器后，加入当前配置。":"这个键已经用于其他功能。移到当前功能后，原功能需要重新绑定。";SettingsUi.dialog(activity).setTitle(extra?"加入遥控器输入通道？":"调整按键绑定？").setMessage(message).setNegativeButton("取消",null).setPositiveButton("确认",(d,w)->bind(device,deviceName,source,target)).show();}
   else bind(device,deviceName,source,target);
  }
  return true;
 }
}
