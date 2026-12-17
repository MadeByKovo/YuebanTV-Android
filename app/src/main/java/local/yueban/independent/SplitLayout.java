package local.yueban.independent;
import android.content.Context;
/** Divider position as a screen fraction, independent of display resolution. */
final class SplitLayout {
 static final float INITIAL=1208f/1920f;
 static float read(Context c){float v=c.getSharedPreferences("split",0).getFloat("left_fraction",INITIAL);return Float.isNaN(v)||Float.isInfinite(v)||v<.2f||v>.8f?INITIAL:v;}
 static void save(Context c,float v){if(!Float.isNaN(v)&&!Float.isInfinite(v)&&v>=.2f&&v<=.8f)c.getSharedPreferences("split",0).edit().putFloat("left_fraction",v).apply();}
}
