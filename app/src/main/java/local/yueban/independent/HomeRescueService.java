package local.yueban.independent;
import android.accessibilityservice.*;import android.content.*;import android.os.*;import android.view.*;import android.view.accessibility.*;
/** Independent of application adapters, Shizuku and all remote content trees. */
public final class HomeRescueService extends AccessibilityService {
 InputTopology topology; boolean registered;
 void resetInput(){held=false;rescued=false;handler.removeCallbacks(rescue);}
 final Handler handler=new Handler();boolean held,rescued;int display=0;
 final Runnable rescue=()->{if(held){rescued=true;open(true);}};
 final BroadcastReceiver diagnostics=new BroadcastReceiver(){public void onReceive(Context c,Intent i){int key=i.getIntExtra("key",0),action=i.getIntExtra("action",0);if((key==122||key==68||key==4)&&(action==0||action==1))route(new KeyEvent(action,key));}};
 protected void onServiceConnected(){AccessibilityStatusProvider.connected(HomeRescueService.class);resetInput();if(topology==null)topology=new InputTopology(this,"rescue",this::resetInput);topology.start();if(registered)return;registerReceiver(diagnostics,
     new IntentFilter("local.yueban.independent.RESCUE_TEST"), "android.permission.DUMP", null,
     Build.VERSION.SDK_INT >= 33 ? Context.RECEIVER_EXPORTED : 0);
  registered=true;}

 boolean remote(KeyEvent e){InputDevice d=e.getDevice();return d!=null&&((d.getVendorId()==0x2717&&d.getProductId()==0x32b8)||(d.getVendorId()==0x0627&&d.getProductId()==0x697d));}
 protected boolean onKeyEvent(KeyEvent e){if(topology!=null)topology.key(e);if(!remote(e))return false;return route(e);}
 boolean route(KeyEvent e){int k=e.getKeyCode();
  if(k==122||k==68){if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){if(k==68){Intent i=new Intent(this,HomeActivity.class).putExtra("remote_action","tv").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);try{android.app.ActivityOptions o=android.app.ActivityOptions.makeBasic();o.setLaunchDisplayId(targetDisplay());startActivity(i,o.toBundle());}catch(Exception ignored){open(false);}}else open(false);}return true;}
  if(k!=KeyEvent.KEYCODE_BACK)return false;
  if(e.getAction()==KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0){handler.removeCallbacks(rescue);held=true;rescued=false;handler.postDelayed(rescue,1400);}
  if(e.getAction()==KeyEvent.ACTION_UP){held=false;handler.removeCallbacks(rescue);boolean result=rescued;rescued=false;return result;}
  return rescued;
 }
 int targetDisplay(){return ScreenRoute.target(this);}

 void open(boolean rescuePage){RescueActivity.launch(this,targetDisplay(),rescuePage);}
 public void onAccessibilityEvent(AccessibilityEvent e){if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)return;String p=String.valueOf(e.getPackageName());if(p.equals("local.coverpanel")||p.equals("com.android.systemui")||p.contains("inputmethod"))return;if(Build.VERSION.SDK_INT>=33&&e.getDisplayId()>=0)display=e.getDisplayId();}
 public void onInterrupt(){resetInput();if(topology!=null)topology.log("interrupt");}
 public boolean onUnbind(Intent intent){AccessibilityStatusProvider.disconnected(HomeRescueService.class);return super.onUnbind(intent);}
 public void onDestroy(){AccessibilityStatusProvider.disconnected(HomeRescueService.class);resetInput();if(topology!=null)topology.close();try{if(registered)unregisterReceiver(diagnostics);}catch(Exception ignored){}handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
