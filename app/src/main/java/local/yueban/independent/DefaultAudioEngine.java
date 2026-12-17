package local.yueban.independent;
import android.content.Context;
import android.content.ContextWrapper;
import android.media.MediaRoute2Info;
import android.media.RoutingSessionInfo;
import android.os.Build;
import android.os.UserHandle;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Shell daemon: applies on choice/topology changes, never fights a manual output change. */
final class DefaultAudioEngine implements AutoCloseable {
 interface Driver {
  List<MediaRoute2Info> routes()throws Exception;
  RoutingSessionInfo session()throws Exception;
  void transfer(RoutingSessionInfo session,MediaRoute2Info target)throws Exception;
 }
 private final Driver driver;private final boolean automatic;
 private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
 private int mode=0,revision=0;
 private String state="正在读取实际输出",current="尚未确认",topology="";
 private int appliedRevision=-1,failures;
 DefaultAudioEngine(Context context){this(Build.VERSION.SDK_INT >= 34 ? new AndroidDriver(context) : null,true);}
 DefaultAudioEngine(Driver driver,boolean start){this.driver=driver;this.automatic=start;if(start)worker.scheduleWithFixedDelay(this::tick,0,2,TimeUnit.SECONDS);}
 synchronized String setMode(int value){DefaultAudioPolicy.validate(value);mode=value;revision++;failures=0;state="正在应用";if(automatic)worker.execute(this::tick);return status();}
 synchronized String status(){try{return new JSONObject().put("mode",mode).put("current",current).put("state",state).toString();}catch(JSONException e){throw new IllegalStateException(e);}}
 void tick(){
  if(Build.VERSION.SDK_INT < 34){
   synchronized(this){
    current="尚未确认";
    state=mode==0 ? "跟随系统，不自动切换" : "自动切换输出需要 Android 14 或更新系统";
   }
   return;
  }
  try{
   List<MediaRoute2Info> routes=driver.routes();
   RoutingSessionInfo session=driver.session();
   List<String> ids=new ArrayList<>();for(MediaRoute2Info route:routes)if(route.isSystemRoute())ids.add(route.getId()+":"+route.getType());ids.addAll(session.getTransferableRoutes());Collections.sort(ids);
   String signature=ids.toString();
   synchronized(this){
    current="尚未确认";for(MediaRoute2Info route:routes)if(session.getSelectedRoutes().contains(route.getId()))current=route.getName().toString();
    if(!signature.equals(topology)){topology=signature;appliedRevision=-1;failures=0;}
    MediaRoute2Info target=null;
    int best=0;
    for(MediaRoute2Info route:routes){
     if(!route.isSystemRoute())continue;
     boolean selected=session.getSelectedRoutes().contains(route.getId());
     if(mode==0&&!selected&&!session.getTransferableRoutes().contains(route.getId()))continue;
     int rank=mode==0?DefaultAudioPolicy.priority(route.getType()):(DefaultAudioPolicy.matches(mode,route.getType())?1:0);
     if(rank>0&&(rank>best||(rank==best&&selected))){best=rank;target=route;}
    }
    if(target==null){state="默认设备未连接，暂时跟随系统；连接后自动应用";return;}
    if(session.getSelectedRoutes().contains(target.getId())){state="默认设备已生效";appliedRevision=revision;failures=0;return;}
    if(mode!=0&&appliedRevision==revision){state="当前输出已由系统或其他操作更改；重新选择可立即应用";return;}
    if(failures>=3){state="切换未获系统确认，请重新选择或检查连接";return;}
    // Lock covers submission so a newer preference cannot be overtaken by an older transfer.
    driver.transfer(session,target);
    failures++;state="正在切换，等待系统确认";
   }
  }catch(Exception error){synchronized(this){state="声音控制暂不可用，请检查 Shizuku 并重新选择";current="尚未确认";if(failures++<3)android.util.Log.w("DefaultAudio","Routing unavailable",error);}}
 }
 @androidx.annotation.RequiresApi(34)
 private static final class AndroidDriver implements Driver {
  private final Context context;private Object manager;private Class<?> managerClass;private Context shell;
  AndroidDriver(Context context){this.context=context;}
  private void initialize()throws Exception{
   if(manager!=null)return;
   if(Build.VERSION.SDK_INT<34)throw new IllegalStateException("需要 Android 14 或更新系统");
   if(context==null)throw new IllegalStateException("Shizuku 服务上下文不可用");
   Class<?> initializer=Class.forName("android.media.MediaFrameworkPlatformInitializer");
   if(initializer.getMethod("getMediaServiceManager").invoke(null)==null){
    Class<?> serviceManager=Class.forName("android.media.MediaServiceManager");
    initializer.getMethod("setMediaServiceManager",serviceManager).invoke(null,serviceManager.getConstructor().newInstance());
   }
   shell=new ContextWrapper(context.createPackageContext("com.android.shell",0)){@Override public Context getApplicationContext(){return this;}};
   managerClass=Class.forName("android.media.MediaRouter2Manager");
   manager=managerClass.getMethod("getInstance",Context.class).invoke(null,shell);
  }
  @SuppressWarnings("unchecked") public List<MediaRoute2Info> routes()throws Exception{initialize();return (List<MediaRoute2Info>)managerClass.getMethod("getAllRoutes").invoke(manager);}
  public RoutingSessionInfo session()throws Exception{return (RoutingSessionInfo)managerClass.getMethod("getSystemRoutingSession",String.class).invoke(manager,shell.getPackageName());}
  public void transfer(RoutingSessionInfo session,MediaRoute2Info target)throws Exception{
   managerClass.getMethod("transfer",RoutingSessionInfo.class,MediaRoute2Info.class,UserHandle.class,String.class)
    .invoke(manager,session,target,android.os.Process.myUserHandle(),shell.getPackageName());
  }
 }
 @Override public void close(){worker.shutdownNow();}
}
