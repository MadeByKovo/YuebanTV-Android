package local.yueban.independent;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.view.Display;

final class DisplayRouter {
    private final Activity activity;
    DisplayRouter(Activity activity) { this.activity=activity; }
    int current() { return activity.getWindowManager().getDefaultDisplay().getDisplayId(); }
    Display[] screens() { return ((DisplayManager)activity.getSystemService(Activity.DISPLAY_SERVICE)).getDisplays(); }
    boolean launchApp(ComponentName component,int display) {
        // Only a separate external output may differ from the desktop's own display.
        if(display<=CoverExtension.COVER && display!=ScreenRoute.target(activity))return false;
        return UnifiedAppLaunch.submit(activity,component,display);
    }
    void launch(Intent intent,int display) {
        if(Intent.ACTION_MAIN.equals(intent.getAction())&&intent.getComponent()!=null&&!activity.getPackageName().equals(intent.getComponent().getPackageName())&&intent.getData()==null&&intent.getExtras()==null){
            UnifiedAppLaunch.open(activity,intent.getComponent(),null);return;
        }
        launchPublic(intent, display);
    }
    void launchPublic(Intent intent,int display) {
        Display target=((DisplayManager)activity.getSystemService(Activity.DISPLAY_SERVICE)).getDisplay(display);
        if(target==null)throw new IllegalStateException("该屏幕已断开");
        if(Build.VERSION.SDK_INT>=29 && !((ActivityManager)activity.getSystemService(Activity.ACTIVITY_SERVICE)).isActivityStartAllowedOnDisplay(activity,display,intent))
            throw new IllegalStateException("系统暂不允许此应用在该屏幕打开");
        ActivityOptions options=ActivityOptions.makeBasic();options.setLaunchDisplayId(display);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        activity.startActivity(intent,options.toBundle());
    }
    void openHome(int display) {
        Intent intent=new Intent(activity,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        launch(intent,display);
    }
}
