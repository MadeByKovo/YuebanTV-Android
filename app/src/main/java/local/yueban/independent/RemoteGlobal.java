package local.yueban.independent;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;

/** Sends only selected input mappings to the pinned control component. No shell capability enters Yueban. */
final class RemoteGlobal {
 static final String AUTHORITY="local.coverpanel.remote.mapping";
 static final Handler MAIN=new Handler(Looper.getMainLooper());
 static final ExecutorService WORKER=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"remote-profile-sync");t.setDaemon(true);return t;});
 static final AtomicBoolean BUSY=new AtomicBoolean();
 private static volatile boolean dirty;
 interface Reply {void done(String message,boolean ready);}
 static String payload(Context c){
  try{RemoteProfiles p=new RemoteProfiles(c);JSONObject out=new JSONObject().put("protocol",1);int switchKey=c.getSharedPreferences("split",0).getInt("switch_key",112);out.put("switchKey",switchKey);JSONArray profiles=new JSONArray();
   for(String id:p.saved())if(p.enabled(id)&&p.global(id)){
    JSONObject map=new JSONObject();for(java.util.Map.Entry<String,Integer> e:p.read(id).entrySet()){
     String[] parts=e.getKey().split(":",-1);if(parts.length!=2)continue;int key,scan;try{key=Integer.parseInt(parts[0]);scan=Integer.parseInt(parts[1]);}catch(NumberFormatException bad){continue;}
     if(key<0||key>KeyBounds.MAX_KEY||scan<0||scan>65535||!RemoteProfiles.allowed(key,scan,switchKey))continue;
     if(!java.util.Arrays.asList(19,20,21,22,23,4,82).contains(e.getValue()))continue;
     map.put(e.getKey(),e.getValue());
    }
    if(map.length()>0)profiles.put(new JSONObject().put("id",id).put("map",map));
   }out.put("profiles",profiles);return out.toString();
  }catch(JSONException impossible){throw new IllegalStateException(impossible);}
 }
 private static final class KeyBounds {static final int MAX_KEY=android.view.KeyEvent.getMaxKeyCode();}
 static void sync(Context context,Reply reply){
  Context app=context.getApplicationContext();if(!BUSY.compareAndSet(false,true)){dirty=true;if(reply!=null)reply.done("全局配置正在同步，请稍后重新检查",false);return;}
  dirty=false;String json=payload(app);AtomicBoolean answered=new AtomicBoolean();
  Runnable timeout=()->{if(answered.compareAndSet(false,true)&&reply!=null)reply.done("全局配置尚未确认；其他应用可能仍用上次配置",false);};MAIN.postDelayed(timeout,3000);
  WORKER.execute(()->{String message;boolean ready=false;
   try{verify(app);Bundle args=new Bundle();args.putString("json",json);args.putLong("deadline",SystemClock.elapsedRealtime()+2500);
    Bundle result=app.getContentResolver().call(Uri.parse("content://"+AUTHORITY),"set",null,args);
    if(result==null||result.getInt("protocol")!=1||!result.getBoolean("accepted"))throw new IllegalArgumentException("Profile not accepted");
    ready=result.getBoolean("ready");boolean empty=new JSONObject(json).getJSONArray("profiles").length()==0;
    message=empty?"没有启用全局配置，其他应用沿用默认按键":ready?"全局配置已同步 · 控制已连接":"配置已同步，需在开始设置中恢复遥控连接";
   }catch(SecurityException denied){message="控制组件身份未通过验证；其他应用可能仍用上次配置";}
   catch(Exception unavailable){message="全局配置未同步，其他应用可能仍用上次配置；请更新组件并完成开始设置";}
   finally{BUSY.set(false);}
   final String text=message;final boolean ok=ready;MAIN.post(()->{if(answered.compareAndSet(false,true)){MAIN.removeCallbacks(timeout);if(reply!=null)reply.done(text,ok);}if(dirty)sync(app,null);});
  });
 }
 static void verify(Context c){
  // Reuse the existing signer/UID check for the same package before inspecting the new endpoint.
  RuntimeStatusClient.verify(c);ProviderInfo p=c.getPackageManager().resolveContentProvider(AUTHORITY,0);
  if(p==null)throw new IllegalArgumentException("Update control component");
  if(!"local.coverpanel".equals(p.packageName)||!"local.coverpanel.RemoteMappingProvider".equals(p.name)||!p.enabled||!p.exported||p.grantUriPermissions||p.applicationInfo==null||!p.applicationInfo.enabled)throw new SecurityException("Unexpected remote endpoint");
  ProviderInfo trusted=c.getPackageManager().resolveContentProvider(RuntimeStatusClient.AUTHORITY,0);if(trusted==null||p.applicationInfo.uid!=trusted.applicationInfo.uid)throw new SecurityException("Unexpected remote UID");
 }
}
