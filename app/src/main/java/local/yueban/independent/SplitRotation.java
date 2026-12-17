package local.yueban.independent;
import android.content.*;
import android.provider.Settings;
/** Temporary global rotation only while both split windows are present. */
final class SplitRotation {
 static boolean enter(Context c){
  if(c.getSharedPreferences("manual_rotation",0).getBoolean("enabled",false)||!Settings.System.canWrite(c))return false;
  android.content.SharedPreferences p=c.getSharedPreferences("split_rotation",0);
  if(!p.getBoolean("owned",false))p.edit().putInt("auto",Settings.System.getInt(c.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,0)).putInt("rotation",Settings.System.getInt(c.getContentResolver(),Settings.System.USER_ROTATION,0)).putBoolean("owned",true).commit();
  if(Settings.System.getInt(c.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,0)!=0)Settings.System.putInt(c.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,0);
  if(Settings.System.getInt(c.getContentResolver(),Settings.System.USER_ROTATION,0)!=1)Settings.System.putInt(c.getContentResolver(),Settings.System.USER_ROTATION,1);
  return true;
 }
 static void exit(Context c){
  android.content.SharedPreferences p=c.getSharedPreferences("split_rotation",0);
  if(!p.getBoolean("owned",false)||!Settings.System.canWrite(c))return;
  // A manual change made during the session takes precedence over restoration.
  if(!c.getSharedPreferences("manual_rotation",0).getBoolean("enabled",false)&&Settings.System.getInt(c.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,0)==0&&Settings.System.getInt(c.getContentResolver(),Settings.System.USER_ROTATION,0)==1){
   Settings.System.putInt(c.getContentResolver(),Settings.System.USER_ROTATION,p.getInt("rotation",0));
   Settings.System.putInt(c.getContentResolver(),Settings.System.ACCELEROMETER_ROTATION,p.getInt("auto",0));
  }
  p.edit().clear().commit();
 }
}
