package local.yueban.independent;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONObject;

/** Loopback identity proof, not a claim about successful playback or upstream login. */
final class LocalMediaService {
 static final class Offline extends IOException {}
 static boolean available(){
  HttpURLConnection c=null;
  try{c=(HttpURLConnection)new URL(QuarkDav.ORIGIN+"/").openConnection();c.setConnectTimeout(700);c.setReadTimeout(700);c.setInstanceFollowRedirects(false);return c.getResponseCode()==200;}
  catch(IOException e){return false;}finally{if(c!=null)c.disconnect();}
 }

 enum State {
  UNCONFIGURED, STOPPED, IDENTITY_MISMATCH, UNSUPPORTED, LOGIN_REQUIRED,
  ACCOUNT_PRESENT, MOUNT_REJECTED, DIRECTORY_UNREADABLE, UPSTREAM_ERROR,
  NETWORK_ERROR, TIMEOUT, MALFORMED_DATA, PLAYBACK_FAILED, CANCELLED
 }
 static final class Failure extends IOException {
  final State state;
  Failure(State state){super(message(state));this.state=state;}
 }
 static String message(State s){switch(s){
  case UNCONFIGURED:return "尚未配置自己的媒体源，请先完成影音配置。";
  case STOPPED:return "影音服务未启动。可确认后打开 Termux，手动运行已验证的启动脚本。";
  case IDENTITY_MISMATCH:return "端口响应与预期服务身份不符，或挂载密钥不匹配；请核对部署和自己的挂载配置。";
  case UNSUPPORTED:return "服务身份未验证：可能是旧版服务或其他服务，请核对部署版本。";
  case LOGIN_REQUIRED:return "媒体服务存在，但账号未登录或已失效；请在本机服务控制台重新登录。";
  case ACCOUNT_PRESENT:return "服务身份已验证，存在账号配置；登录有效性、目录与播放仍需实际请求验证。";
  case MOUNT_REJECTED:return "挂载授权被拒绝，请核对自己的挂载配置；不会重启服务。";
  case DIRECTORY_UNREADABLE:return "媒体目录不存在或不可读取，请重新选择自己的目录。";
  case UPSTREAM_ERROR:return "网盘上游服务异常，登录有效性未确认；请稍后重试。";
  case NETWORK_ERROR:return "网络请求中断，已有媒体库、配置和观看进度已保留。";
  case TIMEOUT:return "服务响应超时，尚不能确定是否停止；不会自动重复启动。";
  case MALFORMED_DATA:return "媒体目录或响应格式异常，已有资料已保留。";
  case PLAYBACK_FAILED:return "目录可读取，但文件解析或播放失败；请重试或使用官方播放。";
  default:return "操作已取消。";
 }}
 static String describe(Exception e){return e instanceof Failure?e.getMessage():"媒体请求未完成，已有资料已保留。";}
 static String key(String mount){return mount!=null&&mount.matches("/dav/[A-Za-z0-9_-]+/?")?mount.replaceAll("/$","").substring(5):"";}
 static State probe(String mount){return probe(QuarkDav.ORIGIN,mount);}
 // Package-private origin is only injectable by isolated host tests.
 static State probe(String origin,String mount){
  String secret=key(mount);if(secret.isEmpty())return State.UNCONFIGURED;
  if(Thread.currentThread().isInterrupted())return State.CANCELLED;
  HttpURLConnection c=null;long deadline=System.nanoTime()+3_000_000_000L;
  try{
   byte[] random=new byte[24];new SecureRandom().nextBytes(random);String nonce=hex(random);
   c=(HttpURLConnection)new URL(origin+"/.well-known/yueban-media?challenge="+nonce).openConnection();
   c.setConnectTimeout(1000);c.setReadTimeout(1500);c.setInstanceFollowRedirects(false);
   int code=c.getResponseCode();if(code==404||code==405)return State.UNSUPPORTED;
   if(code!=200||c.getContentType()==null||!c.getContentType().toLowerCase(java.util.Locale.ROOT).startsWith("application/json"))return State.IDENTITY_MISMATCH;
   JSONObject j=new JSONObject(read(c.getInputStream(),8192,deadline));String state=j.getString("state");
   if(j.getInt("protocol")!=1||!"quarkdav-yueban".equals(j.getString("service"))||!nonce.equals(j.getString("challenge")))return State.IDENTITY_MISMATCH;
   if(!state.equals("UNCONFIGURED")&&!state.equals("LOGIN_REQUIRED")&&!state.equals("ACCOUNT_PRESENT"))return State.IDENTITY_MISMATCH;
   Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
   String expected=hex(mac.doFinal(("yueban-media-v1\n"+nonce+"\n"+state).getBytes(StandardCharsets.UTF_8)));
   if(!MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),j.getString("proof").getBytes(StandardCharsets.US_ASCII)))return State.IDENTITY_MISMATCH;
   return State.valueOf(state);
  }catch(ConnectException e){return State.STOPPED;}
  catch(SocketTimeoutException e){return State.TIMEOUT;}
  catch(Failure e){return e.state;}
  catch(IOException e){return Thread.currentThread().isInterrupted()?State.CANCELLED:State.NETWORK_ERROR;}
  catch(Exception e){return State.IDENTITY_MISMATCH;}
  finally{if(c!=null)c.disconnect();}
 }
 static String read(InputStream stream,int limit)throws IOException{return read(stream,limit,System.nanoTime()+20_000_000_000L);}
 static String read(InputStream stream,int limit,long deadline)throws IOException{
  try(InputStream in=stream;ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(System.nanoTime()>deadline)throw new SocketTimeoutException();if(Thread.currentThread().isInterrupted())throw new Failure(State.CANCELLED);if(out.size()+n>limit)throw new Failure(State.MALFORMED_DATA);out.write(b,0,n);}return out.toString("UTF-8");
  }
 }
 static Failure response(int code,String status){
  // Only consume this header after the challenge proof has succeeded.
  if("LOGIN_REQUIRED".equals(status))return new Failure(State.LOGIN_REQUIRED);
  if(code==401)return new Failure(State.MOUNT_REJECTED);
  if(code==403||code==404)return new Failure(State.DIRECTORY_UNREADABLE);
  if(code>=500)return new Failure(State.UPSTREAM_ERROR);
  return new Failure(State.MALFORMED_DATA);
 }
 private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();}
}
