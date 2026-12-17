package local.yueban.independent;
import android.app.*;import android.os.Bundle;import java.lang.ref.WeakReference;
/** A delayed permission to launch must not survive leaving its originating activity. */
final class AppLaunchOwner implements Application.ActivityLifecycleCallbacks {
 final WeakReference<Activity> reference;final Application application;boolean valid=true,closed;
 AppLaunchOwner(Activity activity){reference=new WeakReference<>(activity);application=activity==null?null:activity.getApplication();if(application!=null)application.registerActivityLifecycleCallbacks(this);}
 Activity foreground(){Activity a=reference.get();return valid&&a!=null&&!a.isFinishing()&&!a.isDestroyed()&&a.hasWindowFocus()?a:null;}
 void close(){if(!closed&&application!=null)application.unregisterActivityLifecycleCallbacks(this);closed=true;}
 void invalidate(Activity activity){if(reference.get()==activity)valid=false;}
 public void onActivityPaused(Activity a){invalidate(a);}public void onActivityStopped(Activity a){invalidate(a);}public void onActivityDestroyed(Activity a){invalidate(a);}
 public void onActivityCreated(Activity a,Bundle b){}public void onActivityStarted(Activity a){}public void onActivityResumed(Activity a){}public void onActivitySaveInstanceState(Activity a,Bundle b){}
}
