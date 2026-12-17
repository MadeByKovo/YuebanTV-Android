package local.yueban.independent;

import android.content.Context;
import android.net.nsd.*;
import java.net.*;
import java.util.*;

/** Discover ports, never use an advertised remote address as an ADB target. */
final class WirelessDiscovery implements AutoCloseable {
 interface Result { void found(int port); }
 private final NsdManager manager;
 private NsdManager.DiscoveryListener listener;
 private volatile boolean closed;
 private final java.util.ArrayDeque<NsdServiceInfo> pending=new java.util.ArrayDeque<>();
 private boolean resolving;
 private Result result;
 WirelessDiscovery(Context c){manager=c.getSystemService(NsdManager.class);}
 static boolean local(InetAddress host){
  if(host==null)return false;
  if(host.isLoopbackAddress())return true;
  try{for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))
   for(InetAddress a:Collections.list(n.getInetAddresses()))if(a.equals(host))return true;
  }catch(Exception ignored){}
  return false;
 }
 void start(boolean pairing,Result result){
  this.result=result;
  listener=new NsdManager.DiscoveryListener(){
   public void onDiscoveryStarted(String t){}
   public void onServiceFound(NsdServiceInfo info){if(closed)return;synchronized(pending){if(pending.size()<16)pending.add(info);}resolveNext();}
   public void onServiceLost(NsdServiceInfo i){}
   public void onDiscoveryStopped(String t){}
   public void onStartDiscoveryFailed(String t,int e){}
   public void onStopDiscoveryFailed(String t,int e){}
  };
  manager.discoverServices(pairing?"_adb-tls-pairing._tcp.":"_adb-tls-connect._tcp.",NsdManager.PROTOCOL_DNS_SD,listener);
 }
 private void resolveNext(){
  NsdServiceInfo next;synchronized(pending){if(closed||resolving||pending.isEmpty())return;resolving=true;next=pending.remove();}
  try{manager.resolveService(next,new NsdManager.ResolveListener(){
   private void done(){synchronized(pending){resolving=false;}resolveNext();}
   public void onResolveFailed(NsdServiceInfo i,int error){done();}
   public void onServiceResolved(NsdServiceInfo i){if(!closed&&local(i.getHost())&&i.getPort()>0&&i.getPort()<=65535)result.found(i.getPort());done();}
  });}catch(RuntimeException e){synchronized(pending){resolving=false;}resolveNext();}
 }
 public void close(){closed=true;if(listener!=null){try{manager.stopServiceDiscovery(listener);}catch(RuntimeException ignored){}listener=null;}}
}
