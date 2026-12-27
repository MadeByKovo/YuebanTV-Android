package local.yueban.independent;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Map;

/** Only an explicit choice for this game counts. A paired device or emulator is not evidence. */
final class GameControls {
    static final String PAD="gamepad", REMOTE="remote", UNKNOWN="unconfirmed";
    // Filter only. Stored marks keep the original 1/2 flags, with no entry for unknown.
    static final int UNMARKED=4;
    static final String[] LABELS={"未确认","仅手柄","仅遥控器","手柄和遥控器"};
    private final SharedPreferences prefs;
    GameControls(Context context){
        prefs=context.getSharedPreferences("game_controls_v1",Context.MODE_PRIVATE);
    }
    static String key(GameLibrary.Game file,AppCatalog.Entry app){
        return file!=null?"file:"+file.id:"app:"+app.id();
    }
    static int mode(String filter){
        return PAD.equals(filter)?1:REMOTE.equals(filter)?2:UNKNOWN.equals(filter)?UNMARKED:0;
    }
    static boolean matches(int mode,int value){
        return mode==UNMARKED?value==0:(value & mode)!=0;
    }
    static int value(Map<String,?> saved,String key){
        Object raw=saved.get(key);
        return raw instanceof Integer && (int)raw>0 && (int)raw<LABELS.length?(int)raw:0;
    }
    Map<String,?> snapshot(){return prefs.getAll();}
    void mark(String key,int choice){
        if(choice<0 || choice>=LABELS.length)throw new IllegalArgumentException();
        if(choice==0)prefs.edit().remove(key).apply();
        else prefs.edit().putInt(key,choice).apply();
    }
}
