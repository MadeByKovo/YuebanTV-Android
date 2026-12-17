package local.yueban.independent;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import java.util.concurrent.ConcurrentHashMap;

/** Process-local lifecycle evidence, never a persisted health flag or window-data API. */
public class AccessibilityStatusProvider extends ContentProvider {
 static final ConcurrentHashMap<String,String> states=new ConcurrentHashMap<>();
 static void connected(Class<?> service){states.put(service.getName(),"bound");}
 static void disconnected(Class<?> service){states.put(service.getName(),"unbound");}
 String service(){return "local.yueban.independent.SplitControlService";}
 public boolean onCreate(){return true;}
 @Override public Bundle call(String method,String name,Bundle extras){
  BindingStatusAccess.authorize(getContext());
  if(!"status".equals(method)||!service().equals(name)||(extras!=null&&!extras.isEmpty()))throw new IllegalArgumentException("Unknown status request");
  Bundle result=new Bundle();result.putInt("protocol",1);result.putString("service",name);
  String binding=states.get(name);result.putString("binding",binding==null?"unknown":binding);
  result.putLong("sampleElapsed",SystemClock.elapsedRealtime());return result;
 }
 public Cursor query(Uri u,String[] p,String s,String[] a,String o){BindingStatusAccess.authorize(getContext());throw new UnsupportedOperationException("Status calls only");}
 public String getType(Uri u){BindingStatusAccess.authorize(getContext());return null;}
 public Uri insert(Uri u,ContentValues v){BindingStatusAccess.authorize(getContext());throw new UnsupportedOperationException("Read only");}
 public int update(Uri u,ContentValues v,String s,String[] a){BindingStatusAccess.authorize(getContext());throw new UnsupportedOperationException("Read only");}
 public int delete(Uri u,String s,String[] a){BindingStatusAccess.authorize(getContext());throw new UnsupportedOperationException("Read only");}
}
