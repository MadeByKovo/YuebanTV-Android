package local.yueban.independent;

import android.accessibilityservice.AccessibilityService;
import android.app.ActivityOptions;
import android.content.*;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** User-enabled input pad only: never inspects another application's UI or performs gestures. */
public final class WirelessPairingService extends AccessibilityService {
 public static final String START="local.yueban.independent.wireless.PAIR_START";
 public static final String ACTION_CANCEL="local.yueban.independent.wireless.PAIR_CANCEL";
 public static final String ACTION_PAIR_RESULT="local.yueban.independent.wireless.PAIR_RESULT";
 private static volatile WirelessPairingService connectedService;
 public static boolean isConnected(){return connectedService!=null;}
 public static void cancelActive(){WirelessPairingService service=connectedService;if(service==null)return;if(Looper.myLooper()==Looper.getMainLooper())service.cancelSession();else service.main.post(service::cancelSession);}
 private final Handler main=new Handler(Looper.getMainLooper());
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private volatile WirelessAdbClient client;
 private volatile int generation;
 private boolean active,busy,expanded,destroyed;
 private int displayId,port;
 private long deadline;
 private String digits="";
 private String hint="先在系统中打开配对码，再点这里输入。";
 private Context windowContext;
 private WindowManager windows;
 private LinearLayout panel;
 private TextView hintView,codeView;
 private WirelessDiscovery discovery;
 private DisplayManager displays;
 private final DisplayManager.DisplayListener displayListener=new DisplayManager.DisplayListener(){
  public void onDisplayAdded(int id){}
  public void onDisplayChanged(int id){if(active&&id==displayId){Display d=displays==null?null:displays.getDisplay(id);if(d==null||d.getState()==Display.STATE_OFF)cancelSession();}}
  public void onDisplayRemoved(int id){if(active&&id==displayId)cancelSession();}
 };
 @Override protected void onServiceConnected(){super.onServiceConnected();connectedService=this;}
 @Override public void onAccessibilityEvent(AccessibilityEvent event){}
 @Override public void onInterrupt(){cancelSession();}
 @Override public int onStartCommand(Intent intent,int flags,int startId){
  if(intent==null)return START_NOT_STICKY;
  if(ACTION_CANCEL.equals(intent.getAction()))cancelSession();
  else if(START.equals(intent.getAction()))startSession(intent.getIntExtra("display_id",-1));
  return START_NOT_STICKY;
 }
 private void startSession(int id){
  if(destroyed||connectedService!=this)return;
  // A cancelled socket operation must finish before another pairing session is started.
  if(busy||WirelessConnectActivity.WORKING.get())return;
  cancelSession();
  if(id!=0&&id!=1)return;
  displays=getSystemService(DisplayManager.class);
  Display display=displays.getDisplay(id);
  if(display==null)return;
  displayId=id;active=true;expanded=false;digits="";port=0;hint="打开系统配对码后，点这里输入。";
  deadline=SystemClock.elapsedRealtime()+180000;
  int ticket=++generation;
  try{
   if(android.os.Build.VERSION.SDK_INT>=31)windowContext=createWindowContext(display,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,null);
   else if(android.os.Build.VERSION.SDK_INT>=30)windowContext=createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,null);
   else {cancelSession();return;}
   windows=windowContext.getSystemService(WindowManager.class);
   displays.registerDisplayListener(displayListener,main);
   render();if(!active)return;startDiscovery(ticket);
   main.postDelayed(()->{if(active&&ticket==generation)cancelSession();},180000);
  }catch(RuntimeException e){cancelSession();}
 }
 private int dp(int v){return Math.round(v*windowContext.getResources().getDisplayMetrics().density);}
 private TextView text(String value,int size){TextView t=new TextView(windowContext);t.setText(value);t.setTextSize(size);t.setTextColor(0xffedf4ff);t.setPadding(dp(4),dp(2),dp(4),dp(2));return t;}
 private Button button(String label,Runnable action){Button b=new Button(windowContext);b.setText(label);b.setTextSize(14);b.setAllCaps(false);b.setMinimumWidth(0);b.setMinWidth(0);b.setMinimumHeight(0);b.setMinHeight(0);b.setPadding(0,0,0,0);b.setOnClickListener(v->action.run());return b;}
 private void addRow(LinearLayout row,Button b){row.addView(b,new LinearLayout.LayoutParams(0,dp(37),1));}
 private void render(){
  if(!active||windowContext==null)return;
  removePanel();
  panel=new LinearLayout(windowContext);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(dp(5),dp(4),dp(5),dp(4));panel.setBackgroundColor(0xff17283c);
  if(!expanded){
   panel.addView(button(busy?"正在配对…":"输入配对码",()->{expanded=true;render();}),new LinearLayout.LayoutParams(-1,dp(40)));
  }else{
   LinearLayout title=new LinearLayout(windowContext);
   addRow(title,button("收起",()->{expanded=false;render();}));addRow(title,button("关闭",this::cancelSession));panel.addView(title);
   hintView=text(hint,11);hintView.setMaxLines(2);panel.addView(hintView);
   codeView=text(digits.isEmpty()?"输入六位码":digits,21);codeView.setGravity(Gravity.CENTER);panel.addView(codeView);
   for(int row=0;row<3;row++){LinearLayout line=new LinearLayout(windowContext);for(int col=0;col<3;col++){String d=String.valueOf(row*3+col+1);addRow(line,button(d,()->append(d)));}panel.addView(line);}
   LinearLayout bottom=new LinearLayout(windowContext);addRow(bottom,button("清空",()->{if(!busy){digits="";refresh();}}));addRow(bottom,button("0",()->append("0")));addRow(bottom,button("删除",()->{if(!busy&&!digits.isEmpty()){digits=digits.substring(0,digits.length()-1);refresh();}}));panel.addView(bottom);
   panel.addView(button(busy?"正在配对…":"配对并连接",this::pair),new LinearLayout.LayoutParams(-1,dp(39)));
  }
  int width=Math.min(windowContext.getResources().getDisplayMetrics().widthPixels-dp(12),dp(expanded?185:125));
  WindowManager.LayoutParams lp=new WindowManager.LayoutParams(width,-2,WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_SECURE,PixelFormat.TRANSLUCENT);
  lp.gravity=Gravity.BOTTOM|Gravity.RIGHT;lp.x=dp(5);lp.y=dp(8);
  lp.setTitle("悦伴配对输入");
  try{windows.addView(panel,lp);}catch(RuntimeException e){cancelSession();}
 }
 private void append(String digit){if(active&&!busy&&digits.length()<6){digits+=digit;refresh();}}
 private void refresh(){if(codeView!=null)codeView.setText(digits.isEmpty()?"输入六位码":digits);if(hintView!=null)hintView.setText(hint);}
 private void startDiscovery(int ticket){
  stopDiscovery();port=0;
  try{discovery=new WirelessDiscovery(this);discovery.start(true,p->main.post(()->{
   if(active&&!busy&&ticket==generation){port=p;hint="已找到本机配对窗口，请输入六位码。";refresh();}
  }));}catch(RuntimeException e){hint="无法查找端口，请关闭后重新开始。";refresh();}
 }
 private void pair(){
  if(!active||busy)return;
  if(SystemClock.elapsedRealtime()>=deadline){cancelSession();return;}
  if(!digits.matches("[0-9]{6}")){hint="请输入六位配对码。";refresh();return;}
  if(port==0){hint="尚未找到端口，请保持系统配对码窗口打开。";refresh();return;}
  if(!WirelessConnectActivity.WORKING.compareAndSet(false,true)){hint="上一项连接正在结束，请稍后重试。";refresh();return;}
  final int ticket=generation,p=port;final String secret=digits;digits="";busy=true;hint="正在配对，请保持系统窗口打开。";stopDiscovery();render();
  worker.execute(()->{
   boolean success=false;
   try(WirelessAdbClient c=new WirelessAdbClient(getApplicationContext())){
    client=c;if(destroyed||ticket!=generation)throw new InterruptedException();success=c.pair(p,secret);
   }catch(Exception|LinkageError ignored){}
   finally{client=null;WirelessConnectActivity.WORKING.set(false);}
   final boolean paired=success;
   main.post(()->{
    if(destroyed||ticket!=generation||!active)return;busy=false;
    if(paired){
     int resultDisplay=displayId;
     cancelSession();
     // User initiated this flow; return to the same display before starting control services.
     try {
      if(displays!=null&&displays.getDisplay(resultDisplay)!=null){
       Intent result=new Intent(this,WirelessConnectActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_REORDER_TO_FRONT).putExtra("pair_success",true);
       ActivityOptions options=ActivityOptions.makeBasic().setLaunchDisplayId(resultDisplay);
       startActivity(result,options.toBundle());
      }
     }catch(RuntimeException unavailable){android.widget.Toast.makeText(this,"配对已保存。请返回悦伴，点击一键连接。",android.widget.Toast.LENGTH_LONG).show();}finally{disableSelf();}
    }else{
     digits="";hint="配对未完成，请重新打开系统配对码后再输入。";refresh();startDiscovery(ticket);
    }
   });
  });
 }
 private void stopDiscovery(){if(discovery!=null){discovery.close();discovery=null;}}
 private void removePanel(){hintView=null;codeView=null;if(panel!=null&&windows!=null)try{windows.removeViewImmediate(panel);}catch(RuntimeException ignored){}panel=null;}
 private void cancelSession(){
  generation++;active=false;busy=false;digits="";port=0;stopDiscovery();removePanel();main.removeCallbacksAndMessages(null);
  if(displays!=null)try{displays.unregisterDisplayListener(displayListener);}catch(RuntimeException ignored){}
  windowContext=null;windows=null;
  WirelessAdbClient c=client;if(c!=null)new Thread(c::close,"wireless-pair-cancel").start();
  // Do not release global WORKING here: the worker releases it only after the socket has closed.
 }
 @Override public boolean onUnbind(Intent intent){if(connectedService==this)connectedService=null;cancelSession();return super.onUnbind(intent);}
 @Override public void onDestroy(){destroyed=true;if(connectedService==this)connectedService=null;cancelSession();worker.shutdown();super.onDestroy();}
}
