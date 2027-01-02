package local.yueban.independent;

import android.app.*;
import android.os.Bundle;
import android.view.*;
import android.widget.EditText;
import java.lang.reflect.*;
import java.util.*;

/** Wraps app windows only; no global key injection or changes to control components. */
public final class RemoteInput extends Application implements com.limelight.utils.BrowserDialogStyle {
 private FeatureRuntime features;
 FeatureRuntime features(){
  if(features==null)features=new FeatureRuntime(this);
  return features;
 }
 @Override public void styleBrowserDialog(Activity owner,AlertDialog dialog){
  StreamWindow.dialog(owner,dialog);
  install(dialog.getWindow());
 }
 // The shared game artwork cache can outlive the activity that created it.
 @Override public void onTrimMemory(int level) {
  super.onTrimMemory(level);
  GameImageLoader.trimMemory(level);
 }
 @Override public void onLowMemory() {
  super.onLowMemory();
  GameImageLoader.trimMemory(TRIM_MEMORY_COMPLETE);
 }
 private WiredHomeRotation wiredRotation;
 void refreshWired(){if(wiredRotation!=null)wiredRotation.schedule();}
 void homeWindowChanged(){if(wiredRotation!=null)wiredRotation.windowChanged();}
 boolean holdsWiredRotation(Display source){return wiredRotation!=null&&wiredRotation.holds(source);}
 private static final Set<Window> raw=Collections.newSetFromMap(new WeakHashMap<Window,Boolean>());
 // The same transformed event may be forwarded from a player into its dialog.
 private static final ThreadLocal<KeyEvent> transformed=new ThreadLocal<>();
 static boolean favoriteKey(KeyEvent event){
  return event.getKeyCode()==KeyEvent.KEYCODE_TV_INPUT ||
    (event.getKeyCode()==KeyEvent.KEYCODE_FORWARD_DEL && event.getScanCode()==111 &&
     event.getDevice()!=null && "29fe7920a5ae28870588a7fadafab46966d632a3".equals(event.getDevice().getDescriptor()));
 }
 static void raw(Window w){raw.add(w);}
 static AlertDialog.Builder dialog(android.content.Context c){return dialog(c,0);}
 static AlertDialog.Builder dialog(android.content.Context c,int theme){return new AlertDialog.Builder(c,theme){@Override public AlertDialog create(){AlertDialog d=super.create();install(d.getWindow());return d;}};}
 @Override public void onCreate(){super.onCreate();if(android.os.Build.VERSION.SDK_INT<28||getPackageName().equals(Application.getProcessName())){PhoneRemoteInput.install(this);DisplaySession.install(this);wiredRotation=WiredHomeRotation.install(this);CoverSession.install(this);SharedHdmiRecovery.observe(this);}registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks(){
  public void onActivityPreCreated(Activity a,Bundle b){StreamWindow.theme(a);}
  public void onActivityPostCreated(Activity a,Bundle b){StreamWindow.attach(a);}
  public void onActivityCreated(Activity a,Bundle b){
   if(android.os.Build.VERSION.SDK_INT<29)StreamWindow.theme(a);
   if(a instanceof com.limelight.Game){raw(a.getWindow());return;}
   if(!(a instanceof RemoteLearningActivity))install(a.getWindow());}
  public void onActivityResumed(Activity a){PhoneRemoteService.resumePairedSession(a);if(wiredRotation!=null)wiredRotation.schedule();if(a instanceof HomeActivity)SharedHdmiPairing.homeVisible(a);if(!(a instanceof RemoteLearningActivity)){install(a.getWindow());}}
  public void onActivityStarted(Activity a){if(android.os.Build.VERSION.SDK_INT<29)StreamWindow.attachLegacy(a);}
  public void onActivityPaused(Activity a){if(a instanceof HomeActivity)homeWindowChanged();}
  public void onActivityStopped(Activity a){} public void onActivitySaveInstanceState(Activity a,Bundle b){} public void onActivityDestroyed(Activity a){}
 });}
 static void install(Window w){if(w!=null)PhoneRemoteInput.trackWindow(w);if(w==null||raw.contains(w))return;Window.Callback original=w.getCallback();if(original==null||(Proxy.isProxyClass(original.getClass())&&Proxy.getInvocationHandler(original) instanceof Dispatch))return;
  w.setCallback((Window.Callback)Proxy.newProxyInstance(Window.Callback.class.getClassLoader(),new Class<?>[]{Window.Callback.class},new Dispatch(w,original)));
 }
 static final class Dispatch implements InvocationHandler {
  final Window window;final Window.Callback original;final RemoteProfiles profiles;
  private static final class Press {
   final long downTime;
   final int target;
   Press(long downTime, int target) { this.downTime = downTime; this.target = target; }
  }
  private final Map<String,Press> held = new HashMap<>();
  Dispatch(Window w,Window.Callback c){window=w;original=c;profiles=new RemoteProfiles(w.getContext());}
  boolean pointerMode, mapped;
  int cursorX,cursorY;
  boolean remoteAction(KeyEvent e){
   int code=e.getKeyCode();View root=window.getDecorView();android.content.Context context=root.getContext();
   boolean first=e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0;
   if(pointerMode&&(code>=19&&code<=23)){
    if(e.getAction()==KeyEvent.ACTION_DOWN){
     int step=SettingsUi.dp(context,14);
     cursorX=Math.max(0,Math.min(root.getWidth()-1,cursorX+(code==22?step:code==21?-step:0)));
     cursorY=Math.max(0,Math.min(root.getHeight()-1,cursorY+(code==20?step:code==19?-step:0)));
     if(code==23&&first)PhoneRemoteInput.touch(root,false,cursorX,cursorY,cursorX,cursorY);
     int[] offset=new int[2];root.getLocationOnScreen(offset);PhoneRemoteInput.showPointer(root,cursorX+offset[0],cursorY+offset[1]);
    }
    return true;
   }
   if(!mapped)return false;
   switch(code){
    case KeyEvent.KEYCODE_BUTTON_MODE:
     if(first){pointerMode=!pointerMode;cursorX=root.getWidth()/2;cursorY=root.getHeight()/2;
      if(pointerMode){int[] offset=new int[2];root.getLocationOnScreen(offset);PhoneRemoteInput.showPointer(root,cursorX+offset[0],cursorY+offset[1]);}
      android.widget.Toast.makeText(context,pointerMode?"鼠标已开启":"鼠标已关闭",0).show();}
     return true;
    case KeyEvent.KEYCODE_VOLUME_UP:case KeyEvent.KEYCODE_VOLUME_DOWN:case KeyEvent.KEYCODE_VOLUME_MUTE:
     if(e.getAction()==KeyEvent.ACTION_DOWN&&(code!=KeyEvent.KEYCODE_VOLUME_MUTE||first))context.getSystemService(android.media.AudioManager.class).adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,code==KeyEvent.KEYCODE_VOLUME_UP?1:code==KeyEvent.KEYCODE_VOLUME_DOWN?-1:android.media.AudioManager.ADJUST_TOGGLE_MUTE,android.media.AudioManager.FLAG_SHOW_UI);
     return true;
    case KeyEvent.KEYCODE_SETTINGS:case KeyEvent.KEYCODE_HOME:case KeyEvent.KEYCODE_TV_INPUT:
     if(first){
      if(code==KeyEvent.KEYCODE_TV_INPUT && original instanceof HomeActivity){
       ScreenSettingsActivity.open((HomeActivity)original);
       return true;
      }
      if(code==KeyEvent.KEYCODE_TV_INPUT && original instanceof ScreenSettingsActivity)return true;
      android.content.Intent launch=new android.content.Intent(context,code==KeyEvent.KEYCODE_TV_INPUT?ScreenSettingsActivity.class:HomeActivity.class);
      if(code==KeyEvent.KEYCODE_SETTINGS)launch.putExtra("remote_action","settings");
      context.startActivity(launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK|android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP));}
     return true;
    case KeyEvent.KEYCODE_POWER:
     if(first&&(PhoneRemoteAccessibility.connected==null||!PhoneRemoteAccessibility.connected.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)))android.widget.Toast.makeText(context,"打开电源菜单需要启用悦伴手机遥控辅助功能",0).show();
     return true;
    default:return false;
   }
  }
  void reset() {
   held.clear();
   mapped = false;
   pointerMode = false;
  }
  KeyEvent map(KeyEvent e) {
   mapped = false;
   if (raw.contains(window) || transformed.get() == e) return e;
   int action = e.getAction();
   if (action != KeyEvent.ACTION_DOWN && action != KeyEvent.ACTION_UP) return e;
   String id = RemoteProfiles.identity(e.getDevice());
   if (id == null) return e;
   String source = RemoteProfiles.source(e);
   // A saved profile can be shared. The actual press belongs to one live input device.
   String key = id + "/" + e.getDeviceId() + "/" + source;
   Press press;
   if (action == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
    // A missing UP must not leak a mapping into the next key or a text field.
    held.remove(key);
    boolean editing = window.getDecorView().findFocus() instanceof EditText;
    int switchKey = window.getContext().getSharedPreferences("split", 0)
        .getInt("switch_key", KeyEvent.KEYCODE_FORWARD_DEL);
    Integer target = profiles.binding(id, source, e.getKeyCode(), e.getScanCode(), editing, switchKey);
    if (target == null) return e;
    press = new Press(e.getDownTime(), target);
    held.put(key, press);
   } else {
    press = held.get(key);
    if (press == null || press.downTime != e.getDownTime()) return e;
    if (action == KeyEvent.ACTION_UP) held.remove(key);
   }
   mapped = true;
   return RemoteProfiles.withCode(e, press.target);
  }
  public Object invoke(Object proxy,Method method,Object[] args)throws Throwable{
   KeyEvent previous=transformed.get();boolean key=method.getName().equals("dispatchKeyEvent")&&args!=null&&args.length==1;
   if(key){KeyEvent physical=(KeyEvent)args[0];KeyEvent translated=map(physical);if(previous!=physical && favoriteKey(translated)){
     ClassicDeck deck=window.getDecorView().findViewWithTag("classic:deck");
     if(deck!=null && deck.favoriteShortcut(window.getDecorView().findFocus(),translated))return true;
     if(original instanceof ClassicSearch && ((ClassicSearch)original).favoriteShortcut(translated))return true;
    }
    if (previous != physical && (mapped || (pointerMode && RemoteProfiles.identity(physical.getDevice()) != null))
        && remoteAction(translated)) return true;
    args=new Object[]{translated};transformed.set(translated);}
   if(method.getName().equals("onWindowFocusChanged")&&Boolean.FALSE.equals(args[0])) reset();
   try{return method.invoke(original,args);}catch(InvocationTargetException e){throw e.getCause();}finally{if(key){if(previous==null)transformed.remove();else transformed.set(previous);}}
  }
 }
}
