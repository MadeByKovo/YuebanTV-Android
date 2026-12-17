package local.yueban.independent;
import android.content.Context;
import android.content.SharedPreferences;
final class PetSettingsRepository {
 final SharedPreferences prefs;
 PetSettingsRepository(Context c){prefs=c.getSharedPreferences("flippet",0);}
 boolean enabled(){try{return prefs.getBoolean("enabled",true);}catch(ClassCastException e){return false;}}
 boolean sound(){try{return prefs.getBoolean("sound",false);}catch(ClassCastException e){return false;}}
 int frequency(){try{return Math.max(0,Math.min(2,prefs.getInt("frequency",1)));}catch(ClassCastException e){return 1;}}
 int position(){try{return Math.max(0,Math.min(2,prefs.getInt("position",0)));}catch(ClassCastException e){return 0;}}
 void enabled(boolean v){prefs.edit().putBoolean("enabled",v).apply();}
 void sound(boolean v){prefs.edit().putBoolean("sound",v).apply();}
 void frequency(int v){prefs.edit().putInt("frequency",v).apply();}
 void position(int v){prefs.edit().putInt("position",v).apply();}
}
