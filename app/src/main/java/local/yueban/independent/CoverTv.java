package local.yueban.independent;

import android.app.Presentation;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Point;
import android.view.*;
import android.widget.FrameLayout;

/** An external public display can accept presentation windows but disallow tasks.
 * Use a real HomeActivity view hierarchy there, keeping the cover as the only task.
 * No virtual display, screenshot, shell session or system display override is used. */
final class CoverTv extends Presentation {
    final HomeActivity home;
    final int id;
    private final FrameLayout stage;
    private final Point size=new Point();
    private int rotation;
    Resources resources;
    CoverTv(HomeActivity a,Display display){
        super(a,display,android.R.style.Theme_Material_NoActionBar);
        home=a;
        id=display.getDisplayId();
        getWindow().setTitle("Yueban HDMI");
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON|WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().setDecorFitsSystemWindows(false);
        stage=new FrameLayout(getContext());
        stage.setBackgroundColor(0xff000000);
        setContentView(stage);
        configure(0);
    }
    void configure(int direction){
        rotation=direction;
        getDisplay().getRealSize(size);
        int width=direction==0?size.x:size.y,height=direction==0?size.y:size.x;
        int dpi=ScreenPreferences.mirrorDensity(Math.max(width,height));
        Configuration config=ScreenPreferences.forWindow(getContext().getResources().getConfiguration(),
                width,height,dpi,ScreenPreferences.scale(home));
        config.orientation=width>height?Configuration.ORIENTATION_LANDSCAPE:Configuration.ORIENTATION_PORTRAIT;
        resources=getContext().createConfigurationContext(config).getResources();
    }
    ResponsiveLayout layout(){
        return new ResponsiveLayout(rotation==0?size.x:size.y,rotation==0?size.y:size.x,
                ScreenPreferences.safeArea(home),resources.getDisplayMetrics().density,
                resources.getConfiguration().fontScale,false);
    }
    // Touching the controller can put the entire display group into touch
    // mode. Preserve the same TV focus even between successive touches.
    static void keepFocus(View item){
        if(item!=null && item.isFocusable() && !item.isFocusableInTouchMode())
            item.setFocusableInTouchMode(true);
    }
    void replace(View root){
        stage.removeAllViews();
        root.setRotation(rotation==1?-90:rotation==3?90:0);
        stage.addView(root,new FrameLayout.LayoutParams(rotation==0?size.x:size.y,
                rotation==0?size.y:size.x,Gravity.CENTER));
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        return home.projected==this && home.dispatchKeyEvent(event);
    }
}
