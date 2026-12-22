package local.yueban.independent;

import android.content.Context;
import android.os.SystemClock;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** One authenticated loopback connection, independent command streams.
 * Only a caller with real work may discover a port or open a socket. */
final class ControlConnection {
    private ControlConnection() {}
    static final long RELEASE_MS=30_000L;
    interface Action { void run(WirelessAdbClient client,int port) throws Exception; }

    // All lifetime transitions are under LOCK. No discovery, socket I/O, joins,
    // display commands or save checks run with that lock held.
    static final class Lifetime {
        boolean hdmi,game;
        int users;
        long expires,ticket;
        void retain(){ expires=0; ticket++; }
        boolean held(){ return hdmi || game || users!=0; }
        boolean expired(long now){ return !held() && expires!=0 && now>=expires; }
        long arm(long now){
            retain();
            if(!held())expires=now+RELEASE_MS;
            return ticket;
        }
        boolean canClose(long generation){ return ticket==generation && !held() && expires!=0; }
    }

    private static final class Session {
        final CompletableFuture<String> ready=new CompletableFuture<>();
        final Lifetime life=new Lifetime();
        WirelessAdbClient client;
    }
    private static final Object LOCK=new Object();
    private static boolean wired,playing;
    private static Session current;

    static void hdmi(boolean active){hold(true,active);}
    static void game(boolean active){hold(false,active);}
    private static void hold(boolean display,boolean active){
        WirelessAdbClient stale=null;
        synchronized(LOCK){
            if((display?wired:playing)==active)return;
            if(display)wired=active; else playing=active;
            Session s=current;
            if(s!=null && s.life.expired(SystemClock.elapsedRealtime())){
                stale=s.client;
                current=null;
            }else if(s!=null){
                s.life.hdmi=wired;
                s.life.game=playing;
                schedule(s);
            }
        }
        if(stale!=null)new Thread(stale::close,"ControlExpiry").start();
    }

    private static void schedule(Session s){
        long ticket=s.life.arm(SystemClock.elapsedRealtime());
        if(s.life.held())return;
        try{
            s.client.expireControlConnection(()->{
                synchronized(LOCK){
                    if(current!=s || !s.life.canClose(ticket))return;
                    current=null;
                }
                s.client.close();
            },RELEASE_MS);
        }catch(java.util.concurrent.RejectedExecutionException closed){
            current=null; // Client deadline already shut down its worker.
        }
    }

    // A settings observer can run on the UI thread. Detached operations drain
    // independently and can never publish their old connection again.
    static void disconnect(){
        WirelessAdbClient idle=detach();
        if(idle!=null)new Thread(idle::close,"ControlDisconnect").start();
    }
    private static WirelessAdbClient detach(){
        synchronized(LOCK){
            Session s=current;
            current=null;
            return s!=null && s.life.users==0 ? s.client : null;
        }
    }
    private static boolean valid(Session s){
        synchronized(LOCK){return current==s;}
    }
    private static String open(Context app,Session s,int seconds,BooleanSupplier live) throws Exception {
        try(WirelessDiscovery discovery=new WirelessDiscovery(app)){
            ArrayBlockingQueue<Integer> ports=new ArrayBlockingQueue<>(1);
            discovery.start(false,ports::offer);
            Integer port=ports.poll(seconds,TimeUnit.SECONDS);
            if(port==null)return "no-local-port";
            boolean requested=live.getAsBoolean();
            synchronized(LOCK){
                if(current!=s || (!requested && s.life.users==1))return "cancelled";
            }
            if(!SharedHdmiPairing.wirelessEnabled(app))return "no-local-port";
            s.client=WirelessAdbClient.forControl(app,port);
            if(!valid(s))return "cancelled";
            s.client.connectControl();
            return null;
        }
    }

    static String use(Context context,int discoverySeconds,BooleanSupplier live,Action action) throws Exception {
        Context app=context.getApplicationContext();
        if(!live.getAsBoolean())return "cancelled";
        boolean paired=WirelessAdbClient.hasSavedIdentity(app);
        if(!paired || !SharedHdmiPairing.wirelessEnabled(app)){
            WirelessAdbClient idle=detach();
            if(idle!=null)idle.close();
            return paired?"no-local-port":"no-pairing";
        }
        Session s;
        boolean owner;
        WirelessAdbClient old=null;
        synchronized(LOCK){
            if(current!=null && current.life.users==0 &&
                    (current.life.expired(SystemClock.elapsedRealtime()) || !current.client.connectedForControl())){
                old=current.client;
                current=null;
            }
            owner=current==null;
            if(owner)current=new Session();
            s=current;
            s.life.hdmi=wired;
            s.life.game=playing;
            s.life.users++;
            s.life.retain();
        }
        boolean success=false;
        try{
            if(owner){
                try{
                    if(old!=null)old.close();
                    s.ready.complete(open(app,s,discoverySeconds,live));
                }catch(Exception | Error failure){
                    s.ready.completeExceptionally(failure);
                    throw failure;
                }
            }
            String error;
            try{error=s.ready.get();}
            catch(ExecutionException e){
                if(e.getCause() instanceof Exception)throw (Exception)e.getCause();
                throw e;
            }
            if(error!=null)return error;
            if(!valid(s) || !live.getAsBoolean()){
                success=true;
                return "cancelled";
            }
            if(!SharedHdmiPairing.wirelessEnabled(app))return "no-local-port";
            action.run(s.client,s.client.controlPort());
            success=true;
            return null;
        }finally{
            // A failed command is never replayed. The last borrower disposes
            // of a retired socket even if a newer session has already started.
            WirelessAdbClient close=null;
            synchronized(LOCK){
                s.life.users--;
                if(current==s && (!success || !s.client.connectedForControl()))current=null;
                if(s.life.users==0){
                    if(current==s)schedule(s);
                    else close=s.client;
                }
            }
            if(close!=null)close.close();
        }
    }
}
