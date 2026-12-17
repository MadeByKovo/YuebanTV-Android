package local.yueban.independent;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.util.Log;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Pinned controller may reuse saved local identity; no pairing, UI or boot trigger. */
public class WirelessRecoveryProvider extends ContentProvider {
 static final String TAG="YuebanWirelessRecovery";
 public boolean onCreate(){return true;}
 private void authorize(){if(Binder.getCallingUid()==android.os.Process.myUid())throw new SecurityException("Controller only");BindingStatusAccess.authorize(getContext());}
 static long validate(String method,String arg,Bundle extras,long now){
  if(!"connect".equals(method)||arg!=null||extras==null||extras.size()!=1||!(extras.get("deadline") instanceof Long))throw new IllegalArgumentException("Connect deadline only");
  long due=extras.getLong("deadline");if(due<=now||due-now>5000)throw new IllegalArgumentException("Expired request");return due;
 }
 @Override public Bundle call(String method,String arg,Bundle extras){
  authorize();validate(method,arg,extras,SystemClock.elapsedRealtime());
  Bundle result=new Bundle();result.putInt("protocol",1);
  if(!WirelessAdbClient.hasSavedIdentity(getContext())){result.putBoolean("accepted",false);result.putString("reason","identity_missing");return result;}
  if(!WirelessConnectActivity.WORKING.compareAndSet(false,true)){result.putBoolean("accepted",true);result.putString("reason","busy");return result;}
  try{dispatch(getContext().getApplicationContext());result.putBoolean("accepted",true);result.putString("reason","started");}
  catch(RuntimeException failure){WirelessConnectActivity.WORKING.set(false);result.putBoolean("accepted",false);result.putString("reason","unavailable");}
  return result;
 }
 void dispatch(Context context){Thread worker=new Thread(new Operation(context),"WirelessBootRecovery");worker.setDaemon(true);worker.start();}
 static final class Operation implements Runnable {
  final Context context;final long due=SystemClock.elapsedRealtime()+25000;
  volatile WirelessAdbClient client;volatile WirelessDiscovery discovery;volatile boolean expired;
  Operation(Context context){this.context=context;}
  public void run(){ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor();CountDownLatch found=new CountDownLatch(1);AtomicInteger port=new AtomicInteger();
   try{
    timer.schedule(()->{expired=true;WirelessDiscovery d=discovery;if(d!=null)d.close();WirelessAdbClient c=client;if(c!=null)c.close();found.countDown();},Math.max(1,due-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);
    Log.i(TAG,"accepted; discovering local connection");discovery=new WirelessDiscovery(context);
    discovery.start(false,p->{if(!expired&&port.compareAndSet(0,p))found.countDown();});
    if(!found.await(Math.max(1,due-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS)||expired||port.get()==0)throw new TimeoutException();
    discovery.close();client=new WirelessAdbClient(context,true);
    if(expired||SystemClock.elapsedRealtime()>=due)throw new TimeoutException();
    client.connectAndStart(port.get());
    if(expired||SystemClock.elapsedRealtime()>=due)throw new TimeoutException();
    Log.i(TAG,"startup command completed");
   }catch(Exception failure){Log.w(TAG,"recovery failed: "+failure.getClass().getSimpleName());}
   finally{expired=true;if(discovery!=null)discovery.close();if(client!=null)client.close();timer.shutdownNow();WirelessConnectActivity.WORKING.set(false);}
  }
 }
 public Cursor query(Uri u,String[] p,String s,String[] a,String o){authorize();throw new UnsupportedOperationException("Connect calls only");}
 public String getType(Uri u){authorize();return null;}
 public Uri insert(Uri u,ContentValues v){authorize();throw new UnsupportedOperationException("Connect calls only");}
 public int update(Uri u,ContentValues v,String s,String[] a){authorize();throw new UnsupportedOperationException("Connect calls only");}
 public int delete(Uri u,String s,String[] a){authorize();throw new UnsupportedOperationException("Connect calls only");}
}
