package local.yueban.independent;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;

/** The public hinge sensor is optional. Without it, only window size determines layout. */
final class FoldPosture implements SensorEventListener {
 private final SensorManager manager;
 private final Runnable changed;
 private boolean listening, halfFolded;
 FoldPosture(Context context,Runnable changed){
  manager=context.getSystemService(SensorManager.class);
  this.changed=changed;
 }
 boolean halfFolded(){return halfFolded;}
 void start(){
  if(listening || Build.VERSION.SDK_INT<30 || manager==null)return;
  try {
   Sensor hinge=manager.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE);
   if(hinge!=null) listening=manager.registerListener(this,hinge,SensorManager.SENSOR_DELAY_NORMAL);
  } catch(SecurityException unavailable){listening=false;}
 }
 void stop(){if(listening){manager.unregisterListener(this);listening=false;}}
 @Override public void onAccuracyChanged(Sensor sensor,int accuracy){}
 @Override public void onSensorChanged(SensorEvent event){
  if(!listening || event.values.length==0)return;
  float degrees=event.values[0];
  if(!Float.isFinite(degrees) || degrees<0 || degrees>180)return;
  // Hysteresis prevents repeated relayout when a hinge rests near a threshold.
  boolean next=halfFolded?degrees>12 && degrees<168:degrees>20 && degrees<160;
  if(next!=halfFolded){halfFolded=next;changed.run();}
 }
}
