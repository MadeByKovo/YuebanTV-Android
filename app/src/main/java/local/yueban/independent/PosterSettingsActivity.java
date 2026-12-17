package local.yueban.independent;

import android.app.Activity;
import android.os.Bundle;
import android.hardware.display.DisplayManager;

/** Routes opened by a desktop keep its palette, including after activity recreation. */
abstract class PosterSettingsActivity extends Activity {
    private AmbientControlGlass.Wallpaper wallpaper;
    protected AmbientControlGlass.Skin skin;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        MaterialStyle material=MaterialStyle.inherited(this);
        if(material!=null){
            skin=new AmbientControlGlass.Skin(material);
            syncMaterialOutput();
            return;
        }
        if (!AmbientControlGlass.enabled(getIntent())) return;
        wallpaper = AmbientControlGlass.wallpaper(getIntent());
        int selection = AmbientStyle.selection(this);
        skin = new AmbientControlGlass.Skin(this, selection == 0 ? null
                : AmbientTokens.Palette.values()[selection - 1], wallpaper);
    }

    private boolean wired;
    private DisplayManager watchedDisplays;
    private final DisplayManager.DisplayListener outputs=new DisplayManager.DisplayListener(){
        @Override public void onDisplayAdded(int id){syncMaterialOutput();}
        @Override public void onDisplayChanged(int id){syncMaterialOutput();}
        @Override public void onDisplayRemoved(int id){syncMaterialOutput();}
    };
    private void syncMaterialOutput(){
        if(skin==null || skin.desktop==null || isFinishing() || isDestroyed())return;
        boolean now=MonitorLayout.materialHdmi(this);
        if(wired==now)return;
        wired=now;
        MonitorLayout.fitWindow(this);
        android.view.View decor=getWindow().getDecorView();
        decor.requestApplyInsets();
        decor.requestLayout();
    }
    @Override protected void onStart(){
        super.onStart();
        if(skin==null || skin.desktop==null)return;
        watchedDisplays=getApplicationContext().getSystemService(DisplayManager.class);
        if(watchedDisplays!=null)watchedDisplays.registerDisplayListener(outputs,null);
        syncMaterialOutput();
    }
    @Override protected void onStop(){
        if(watchedDisplays!=null)watchedDisplays.unregisterDisplayListener(outputs);
        watchedDisplays=null;
        super.onStop();
    }
    @Override public void onMultiWindowModeChanged(boolean multi,android.content.res.Configuration config){
        super.onMultiWindowModeChanged(multi,config);
        syncMaterialOutput();
    }

    final AmbientControlGlass.Skin controlGlass() { return skin; }

    final AmbientControlGlass.Wallpaper controlWallpaper() { return wallpaper; }
}
