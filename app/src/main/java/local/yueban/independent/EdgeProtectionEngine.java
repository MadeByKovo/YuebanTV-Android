package local.yueban.independent;

import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;
import java.io.File;
import java.io.FileDescriptor;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

/** Shell-process owner of one exact mouse node. No settings writes or keyboard interception. */
final class EdgeProtectionEngine {
 static final String MOUSE_NAME="XING WEI 2.4G USB USB Composite Device Mouse";
 private static final String TAG="EdgeProtection";
 interface Backend { Session discover()throws Exception; }
 interface Session {
  void start(BooleanSupplier allowed)throws Exception;
  void pump()throws Exception;
  // Must be local and nonblocking: never use binder while releasing the kernel grab.
  void releaseGrab();
  void close()throws Exception;
 }
 interface Clock {long now();}
 static final class Unavailable extends Exception {Unavailable(String reason){super(reason);}}
 private final Backend backend;private final Clock clock;private final Runnable terminate;
 private final long watchdogMs,retryMs;
 private volatile boolean desired,closed,operating;
 private volatile long heartbeat;
 private volatile Session session;
 private volatile String state="off";
 private volatile int generation;
 private Thread worker,watchdog;
 private int failures;
 EdgeProtectionEngine(){this(new NativeBackend(),SystemClock::elapsedRealtime,
   ()->android.os.Process.killProcess(android.os.Process.myPid()),4000,1000);}
 EdgeProtectionEngine(Backend backend,Clock clock,Runnable terminate,long watchdogMs,long retryMs){
  this.backend=backend;this.clock=clock;this.terminate=terminate;this.watchdogMs=watchdogMs;this.retryMs=retryMs;
 }
 synchronized String enable(){
  if(closed)return "error:控制服务已关闭";
  if(!desired){desired=true;failures=0;generation++;state="waiting:等待飞鼠和HDMI显示器";}
  if(worker==null){worker=new Thread(this::loop,"edge-protection");worker.setDaemon(true);worker.start();
   watchdog=new Thread(this::watch,"edge-watchdog");watchdog.setDaemon(true);watchdog.start();}
  notifyAll();return state;
 }
 String status(){return state;}
 String disable(){
  synchronized(this){desired=false;generation++;state="off";notifyAll();}
  Session current=session;if(current!=null)current.releaseGrab();return "off";
 }
 void shutdown(){disable();closed=true;synchronized(this){notifyAll();}}
 private boolean allowed(int attempt){return !closed&&desired&&generation==attempt;}
 private void progress(){heartbeat=clock.now();}
 private void loop(){
  while(!closed){
   if(!desired){pause(250);continue;}
   final int attempt=generation;
   try{
    progress();operating=true;
    Session next=backend.discover();
    if(!allowed(attempt)){operating=false;continue;}
    if(next==null){synchronized(this){if(allowed(attempt))state="waiting:等待飞鼠和HDMI显示器";}operating=false;pause(1000);continue;}
    session=next;next.start(()->allowed(attempt));
    if(!allowed(attempt))continue;
    synchronized(this){if(!allowed(attempt))continue;state="active";}progress();long activeSince=clock.now();
    while(allowed(attempt)){next.pump();progress();if(clock.now()-activeSince>=10000)failures=0;}
   }catch(Unavailable unavailable){
    synchronized(this){if(allowed(attempt)){state="waiting:"+unavailable.getMessage();failures=0;}}
   }catch(Exception error){
    Log.w(TAG,"mouse stream stopped",error);
    synchronized(this){if(allowed(attempt)){
     failures++;state="error:底边保护已退出，请检查连接";
     if(failures>=3){desired=false;state="error:连续失败，已释放飞鼠；请重新开启";}
    }}
   }finally{
    Session old=session;
    if(old!=null){old.releaseGrab();progress();
     try{old.close();}catch(Exception error){Log.w(TAG,"virtual mouse cleanup failed",error);terminate.run();}
     session=null;
    }
    operating=false;
   }
   if(desired)pause(retryMs*Math.min(4,Math.max(1,failures)));
  }
 }
 private void pause(long ms){synchronized(this){if(closed)return;try{wait(ms);}catch(InterruptedException ignored){}}}
 private void watch(){
  while(!closed){
   if(operating&&clock.now()-heartbeat>watchdogMs){
    Session old=session;if(old!=null)old.releaseGrab();
    desired=false;state="error:输入服务超时，已释放飞鼠";closed=true;
    terminate.run();return;
   }
   try{Thread.sleep(Math.min(250,Math.max(5,watchdogMs/4)));}catch(InterruptedException ignored){}
  }
 }
 static boolean matches(String name,String vendor,String product){
  return MOUSE_NAME.equals(name)&&"1915".equalsIgnoreCase(vendor)&&"1025".equalsIgnoreCase(product);
 }
 static float limitDown(float dy,float cursorY,int height){
  if(!Float.isFinite(dy)||!Float.isFinite(cursorY)||height<=32)throw new IllegalArgumentException("Invalid geometry");
  return dy>0?Math.min(dy,Math.max(0,(height-32-cursorY)/16f)):dy;
 }

 // A connected HDMI can have logical state OFF while Samsung mirrors display 0 onto it.
 // Presence in getDisplayIds plus non-null EXTERNAL info is the connection signal.
 static boolean connectedHdmi(int id,Object displayInfo)throws ReflectiveOperationException{
  return id>1&&displayInfo!=null&&displayInfo.getClass().getField("type").getInt(displayInfo)==2;
 }

 private static final class NativeBackend implements Backend {
  Object displays;Method info;
  private void init()throws Exception{
   if(displays!=null)return;
   Class<?> type=Class.forName("android.hardware.display.DisplayManagerGlobal");
   displays=type.getMethod("getInstance").invoke(null);info=type.getMethod("getDisplayInfo",int.class);
  }
  Object geometry()throws Exception{
   init();boolean hdmi=false;
   int[] ids=(int[])displays.getClass().getMethod("getDisplayIds").invoke(displays);
   for(int id:ids)if(id>1){Object d=info.invoke(displays,id);
    if(connectedHdmi(id,d)){hdmi=true;break;}}
   if(!hdmi)throw new Unavailable("等待HDMI显示器");
   Object d=info.invoke(displays,0);if(d==null)throw new Unavailable("主屏幕暂不可用");return d;
  }
  public Session discover()throws Exception{
   geometry();File[] nodes=new File("/sys/class/input").listFiles();if(nodes==null)return null;
   Arrays.sort(nodes,(a,b)->a.getName().compareTo(b.getName()));
   for(File node:nodes)if(node.getName().matches("event[0-9]{1,3}")){
    if(identity(node))return new NativeSession(this,node);
   }
   return null;
  }
  static boolean identity(File node){try{return matches(read(node,"name"),read(node,"id/vendor"),read(node,"id/product"));}catch(Exception ignored){return false;}}
  static String read(File node,String suffix)throws Exception{return new String(Files.readAllBytes(new File(node,"device/"+suffix).toPath()),StandardCharsets.UTF_8).trim();}
 }
 private static final class NativeSession implements Session {
  final NativeBackend backend;final File node;final Object fdLock=new Object();
  FileDescriptor fd;volatile boolean stopped;
  Object mouse;Method cursor,relativeSend,buttonSend,scrollSend,rx,ry,ba,bc,sx,sy,rb,bb,sb;
  Class<?> relativeBuilder,buttonBuilder,scrollBuilder;
  int width,height,rotation,held,transitions;
  final int[] codes=new int[64],values=new int[64];
  float x,y,wheelX,wheelY,pendingX,pendingY;
  long lastFlush,lastGeometry;
  final byte[] bytes=new byte[24*64];
  final ByteBuffer input=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
  int carry;
  NativeSession(NativeBackend backend,File node){this.backend=backend;this.node=node;}
  public void start(BooleanSupplier allowed)throws Exception{
   setGeometry(backend.geometry());createMouse();
   synchronized(fdLock){
    if(stopped||!allowed.getAsBoolean())throw new Unavailable("已关闭保护");
    if(!NativeBackend.identity(node))throw new Unavailable("飞鼠已断开");
    fd=Os.open("/dev/input/"+node.getName(),OsConstants.O_RDONLY|OsConstants.O_NONBLOCK,0);
    Os.class.getMethod("ioctlInt",FileDescriptor.class,int.class).invoke(null,fd,0x40044590);
   }
   lastGeometry=SystemClock.elapsedRealtime();
  }
  void setGeometry(Object d)throws Exception{
   width=d.getClass().getField("logicalWidth").getInt(d);height=d.getClass().getField("logicalHeight").getInt(d);
   rotation=d.getClass().getField("rotation").getInt(d);
   if(width<64||height<64)throw new Unavailable("屏幕尺寸暂不可用");
  }
  void checkGeometry()throws Exception{
   long now=SystemClock.elapsedRealtime();if(now-lastGeometry<250)return;
   Object d=backend.geometry();lastGeometry=now;
   if(d.getClass().getField("logicalWidth").getInt(d)!=width||d.getClass().getField("logicalHeight").getInt(d)!=height||d.getClass().getField("rotation").getInt(d)!=rotation)
    throw new Unavailable("屏幕方向已变化，正在重新连接");
  }
  public void pump()throws Exception{
   if(stopped)throw new Unavailable("已释放飞鼠");
   checkGeometry();flush(false);
   int count;FileDescriptor current; synchronized(fdLock){current=fd;}
   if(current==null)throw new Unavailable("已释放飞鼠");
   try{count=Os.read(current,bytes,carry,bytes.length-carry);}
   catch(ErrnoException error){
    if(error.errno==OsConstants.EAGAIN){SystemClock.sleep(2);return;}
    if(error.errno==OsConstants.EINTR)return;
    if(error.errno==OsConstants.ENODEV||stopped)throw new Unavailable("飞鼠已断开");
    throw error;
   }
   if(count<=0)throw new Unavailable("飞鼠已断开");
   int total=carry+count,offset=0;
   while(offset+24<=total){record(offset);offset+=24;}
   carry=total-offset;if(carry>0)System.arraycopy(bytes,offset,bytes,0,carry);
  }
  void record(int offset)throws Exception{
   if(stopped)throw new Unavailable("已释放飞鼠");
   int type=input.getShort(offset+16)&65535,code=input.getShort(offset+18)&65535,value=input.getInt(offset+20);
   if(type==0&&code==3)throw new IllegalStateException("SYN_DROPPED");
   if(type==2){if(code==0)x+=value;else if(code==1)y+=value;else if(code==6)wheelX+=value;else if(code==8)wheelY+=value;}
   else if(type==1&&code>=272&&code<=276&&(value==0||value==1)){
    if(transitions==codes.length)throw new IllegalStateException("Unbounded button frame");
    codes[transitions]=1<<(code-272);values[transitions++]=value;
   }else if(type==0&&code==0){
    if(Math.abs(x)>2048||Math.abs(y)>2048||Math.abs(wheelX)>20||Math.abs(wheelY)>20)throw new IllegalStateException("Mouse frame outside bounds");
    pendingX+=x;pendingY+=y;
    if(Math.abs(pendingX)>8192||Math.abs(pendingY)>8192)throw new IllegalStateException("Mouse backlog outside bounds");
    if(transitions>0||wheelX!=0||wheelY!=0)flush(true);else flush(false);
    for(int i=0;i<transitions;i++){
     int bit=codes[i];boolean down=values[i]==1;if(((held&bit)!=0)==down)continue;
     if(stopped)throw new Unavailable("已释放飞鼠");
     if(down)held|=bit;button(bit,down);if(!down)held&=~bit;
    }
    scroll(wheelX,wheelY);x=y=wheelX=wheelY=0;transitions=0;
   }
  }
  void flush(boolean force)throws Exception{
   if(stopped)throw new Unavailable("已释放飞鼠");
   long now=SystemClock.elapsedRealtime();if(!force&&now-lastFlush<8)return;
   if(pendingX==0&&pendingY==0)return;
   Object p=cursor.invoke(mouse);if(p==null)throw new IllegalStateException("Cursor unavailable");
   if(stopped)throw new Unavailable("已释放飞鼠");
   float cy=p.getClass().getField("y").getFloat(p);
   float outY=limitDown(pendingY,cy,height),outX=pendingX;pendingX=pendingY=0;
   if(outX!=0||outY!=0){Object b=relativeBuilder.getConstructor().newInstance();rx.invoke(b,outX);ry.invoke(b,outY);relativeSend.invoke(mouse,rb.invoke(b));}
   lastFlush=now;
  }
  void createMouse()throws Exception{
   Class<?> config=Class.forName("android.hardware.input.VirtualMouseConfig"),builder=Class.forName("android.hardware.input.VirtualMouseConfig$Builder"),global=Class.forName("android.hardware.input.InputManagerGlobal");
   Object b=builder.getConstructor().newInstance();builder.getMethod("setInputDeviceName",String.class).invoke(b,"Yueban AirMouse Edge Protection");builder.getMethod("setAssociatedDisplayId",int.class).invoke(b,0);
   mouse=global.getMethod("createVirtualMouse",config).invoke(global.getMethod("getInstance").invoke(null),builder.getMethod("build").invoke(b));
   cursor=mouse.getClass().getMethod("getCursorPosition");
   relativeBuilder=Class.forName("android.hardware.input.VirtualMouseRelativeEvent$Builder");buttonBuilder=Class.forName("android.hardware.input.VirtualMouseButtonEvent$Builder");scrollBuilder=Class.forName("android.hardware.input.VirtualMouseScrollEvent$Builder");
   relativeSend=mouse.getClass().getMethod("sendRelativeEvent",Class.forName("android.hardware.input.VirtualMouseRelativeEvent"));buttonSend=mouse.getClass().getMethod("sendButtonEvent",Class.forName("android.hardware.input.VirtualMouseButtonEvent"));scrollSend=mouse.getClass().getMethod("sendScrollEvent",Class.forName("android.hardware.input.VirtualMouseScrollEvent"));
   rx=relativeBuilder.getMethod("setRelativeX",float.class);ry=relativeBuilder.getMethod("setRelativeY",float.class);rb=relativeBuilder.getMethod("build");
   ba=buttonBuilder.getMethod("setAction",int.class);bc=buttonBuilder.getMethod("setButtonCode",int.class);bb=buttonBuilder.getMethod("build");
   sx=scrollBuilder.getMethod("setXAxisMovement",float.class);sy=scrollBuilder.getMethod("setYAxisMovement",float.class);sb=scrollBuilder.getMethod("build");
  }
  void button(int bit,boolean down)throws Exception{
   Object b=buttonBuilder.getConstructor().newInstance();ba.invoke(b,down?11:12);bc.invoke(b,bit);buttonSend.invoke(mouse,bb.invoke(b));
  }
  void scroll(float x,float y)throws Exception{
   while(x!=0||y!=0){if(stopped)throw new Unavailable("已释放飞鼠");float dx=Math.max(-1,Math.min(1,x)),dy=Math.max(-1,Math.min(1,y));Object b=scrollBuilder.getConstructor().newInstance();sx.invoke(b,dx);sy.invoke(b,dy);scrollSend.invoke(mouse,sb.invoke(b));x-=dx;y-=dy;}
  }
  public void releaseGrab(){synchronized(fdLock){stopped=true;FileDescriptor old=fd;fd=null;if(old!=null)try{Os.close(old);}catch(Exception error){Log.w(TAG,"release fd failed",error);}}}
  public void close()throws Exception{
   releaseGrab();Object old=mouse;if(old==null)return;
   try{for(int bit=1;bit<=16;bit<<=1)if((held&bit)!=0)try{button(bit,false);}catch(Exception error){Log.w(TAG,"button release failed",error);}}
   finally{held=0;old.getClass().getMethod("close").invoke(old);mouse=null;}
  }
 }
}
