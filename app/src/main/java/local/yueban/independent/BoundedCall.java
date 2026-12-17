package local.yueban.independent;
import java.util.concurrent.*;import java.util.concurrent.atomic.*;
final class BoundedCall implements AutoCloseable {
 interface Reply<T>{void done(T value,Throwable error);}
 final Executor callback;final long timeoutMs;final AtomicBoolean busy=new AtomicBoolean();volatile boolean closed;
 final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"optional-control");t.setDaemon(true);return t;});
 final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"control-deadline");t.setDaemon(true);return t;});
 BoundedCall(Executor callback,long ms){this.callback=callback;timeoutMs=ms;}
 <T> void submit(Callable<T> task,Reply<T> reply){
  if(closed)return;if(!busy.compareAndSet(false,true)){callback.execute(()->{if(!closed)reply.done(null,new IllegalStateException("控制通道忙或未响应"));});return;}
  AtomicBoolean answered=new AtomicBoolean();
  ScheduledFuture<?> deadline=timer.schedule(()->{if(answered.compareAndSet(false,true))callback.execute(()->{if(!closed)reply.done(null,new TimeoutException("控制通道响应超时"));});},timeoutMs,TimeUnit.MILLISECONDS);
  worker.execute(()->{T value=null;Throwable error=null;try{value=task.call();}catch(Exception e){error=e;}finally{busy.set(false);}final T v=value;final Throwable e=error;if(answered.compareAndSet(false,true)){deadline.cancel(false);callback.execute(()->{if(!closed)reply.done(v,e);});}});
 }
 public void close(){closed=true;timer.shutdownNow();worker.shutdownNow();}
}
