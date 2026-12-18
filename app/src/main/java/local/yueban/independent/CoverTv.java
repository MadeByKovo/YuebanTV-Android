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
    private Presentation quick;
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
        stage=new FrameLayout(getContext()){
            // The cover controller can keep system input focus throughout startup.
            // Wait until the new TV hierarchy is laid out, without polling or
            // replacing an existing selection during ordinary focus transfers.
            @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
                super.onLayout(changed,l,t,r,b);
                if(!hasFocus())scheduleRecovery();
            }
            @Override public void clearChildFocus(View child){
                super.clearChildFocus(child);
                scheduleRecovery();
            }
            @Override public void onWindowFocusChanged(boolean focused){
                super.onWindowFocusChanged(focused);
                if(focused && !hasFocus())scheduleRecovery();
            }
            @Override protected void onWindowVisibilityChanged(int visibility){
                super.onWindowVisibilityChanged(visibility);
                if(visibility==VISIBLE && !hasFocus())scheduleRecovery();
            }
        };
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
    private void scheduleRecovery(){
        if(home.projected==this && stage.isAttachedToWindow() && quick==null)
            home.recoverInputFocus();
    }
    Presentation createQuick(){
        quick=new Presentation(home,getDisplay(),android.R.style.Theme_Material_Dialog);
        return quick;
    }
    View quickRoot(){
        return quick!=null && quick.isShowing()?quick.getWindow().peekDecorView():null;
    }
    boolean ownsQuick(android.app.Dialog dialog){
        return quick==dialog && home.projected==this && isShowing() && getDisplay().isValid();
    }
    void dismissQuick(){
        Presentation old=quick;
        quick=null;
        if(old!=null)old.dismiss();
    }
    void quickClosed(android.app.Dialog dialog){
        if(quick!=dialog)return;
        quick=null;
        scheduleRecovery();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(home.projected!=this)return false;
        if(quickRoot()!=null)return quick.dispatchKeyEvent(event);
        return home.dispatchKeyEvent(event);
    }
}
