package local.yueban.independent;

import android.content.*;
import android.hardware.input.InputManager;
import android.hardware.display.DisplayManager;
import android.hardware.usb.*;
import android.os.*;
import android.view.*;
import java.util.*;
/** Main-thread, lifecycle-owned observations; never resets USB or steals a window. */
final class InputTopology implements InputManager.InputDeviceListener, DisplayManager.DisplayListener {
 final Context context; final Runnable reset; final Handler handler=new Handler(Looper.getMainLooper());
 final Map<Integer,String> devices=new HashMap<>(); final Set<Integer> remotes=new HashSet<>();
 boolean started; final String owner;
 InputTopology(Context c,String name,Runnable changed){context=c;owner=name;reset=changed;}
 static boolean remote(InputDevice d){return d!=null&&((d.getVendorId()==0x2717&&d.getProductId()==0x32b8)||(d.getVendorId()==0x0627&&d.getProductId()==0x697d));}
 static String describe(InputDevice d){return d==null?"missing":"id="+d.getId()+" vendor="+d.getVendorId()+" product="+d.getProductId()+" descriptor="+d.getDescriptor()+" sources="+d.getSources()+" name="+d.getName();}
 void log(String text){if (BuildConfig.DEBUG) android.util.Log.i("YuebanInput", "t="+SystemClock.elapsedRealtime()+" owner="+owner+" "+text);}
 final Runnable refresh=()->snapshot("settled");
 final BroadcastReceiver usb=new BroadcastReceiver(){public void onReceive(Context c,Intent i){
  UsbDevice d=i.getParcelableExtra(UsbManager.EXTRA_DEVICE);
  log("usb="+i.getAction()+" "+(d==null?"missing":"id="+d.getDeviceId()+" vendor="+d.getVendorId()+" product="+d.getProductId()+" path="+d.getDeviceName()));
  rescan("usb");
 }};
 void start(){if(started){rescan("reconnect");return;}started=true;
  context.getSystemService(InputManager.class).registerInputDeviceListener(this,handler);
  context.getSystemService(DisplayManager.class).registerDisplayListener(this,handler);
  IntentFilter f=new IntentFilter(UsbManager.ACTION_USB_DEVICE_ATTACHED);f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
  if(Build.VERSION.SDK_INT>=33)context.registerReceiver(usb,f,Context.RECEIVER_NOT_EXPORTED);else context.registerReceiver(usb,f);
  rescan("start");
 }
 void close(){if(!started)return;started=false;handler.removeCallbacksAndMessages(null);
  context.getSystemService(InputManager.class).unregisterInputDeviceListener(this);
  context.getSystemService(DisplayManager.class).unregisterDisplayListener(this);context.unregisterReceiver(usb);
  devices.clear();remotes.clear();log("stop");
 }
 void rescan(String reason){if(!started)return;snapshot(reason);handler.removeCallbacks(refresh);handler.postDelayed(refresh,1200);}
 void snapshot(String reason){if(!started)return;
  Set<Integer> live=new HashSet<>();boolean lost=false;
  for(int id:InputDevice.getDeviceIds()){InputDevice d=InputDevice.getDevice(id);if(d==null)continue;live.add(id);
   String description=describe(d),old=devices.put(id,description);
   if(!description.equals(old)){log(reason+" input "+description);if(old!=null&&remotes.contains(id))lost=true;}
   if(remote(d))remotes.add(id);else remotes.remove(id);
  }
  for(int id:new HashSet<>(devices.keySet()))if(!live.contains(id)){log(reason+" removed "+devices.remove(id));lost|=remotes.remove(id);}
  if(lost)reset.run();
  for(Display d:context.getSystemService(DisplayManager.class).getDisplays())log(reason+" display="+d.getDisplayId()+" state="+d.getState()+" valid="+d.isValid());
 }
 public void onInputDeviceAdded(int id){log("added id="+id);rescan("added");}
 public void onInputDeviceRemoved(int id){log("removed id="+id+" previous="+devices.remove(id));if(remotes.remove(id))reset.run();rescan("removed");}
 public void onInputDeviceChanged(int id){log("changed id="+id);if(remotes.contains(id))reset.run();rescan("changed");}
 public void onDisplayAdded(int id){log("display-added="+id);rescan("display-added");}
 public void onDisplayRemoved(int id){log("display-removed="+id);reset.run();rescan("display-removed");}
 public void onDisplayChanged(int id){rescan("display-changed");}
 void key(KeyEvent e){int k=e.getKeyCode();
  // Navigation only: never record typed text or printable keys from other keyboards.
  if(remote(e.getDevice())&&(k==4||k>=19&&k<=23||k==66||k==68||k==82||k==85||k==122))
   log("key id="+e.getDeviceId()+" code="+k+" action="+e.getAction()+" repeat="+e.getRepeatCount()+" age="+(SystemClock.uptimeMillis()-e.getEventTime()));
 }
}
