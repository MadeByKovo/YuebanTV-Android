package local.yueban.independent;

import android.content.Context;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;

/** All writes go through the paired controller's validated, deadline-bound queue. */
final class DisplayControl {
 static final String[] MODES={"auto","16:9","16:10","3:2","4:3","21:9"};
 static boolean validToken(String token){return token!=null&&token.matches("[a-f0-9]{32}");}
 static String payload(String result,String token){
  if(!validToken(token)||result==null||!result.startsWith(token+" OK "))return null;
  return result.substring(token.length()+4).trim();
 }
 static String run(Context context,String method,String arg)throws Exception{
  Uri uri=Uri.parse("content://local.coverpanel.audio");long start=SystemClock.elapsedRealtime();
  Bundle extras=new Bundle();extras.putLong("submitDeadline",start+1800);extras.putLong("actionDeadline",start+7500);
  Bundle reply=context.getContentResolver().call(uri,"display."+method,arg,extras);
  if(reply==null)throw new IllegalStateException("请先更新配套的副屏控制");
  if(reply.getBoolean("busy"))throw new IllegalStateException("正在执行其他操作，请稍候重试");
  if(reply.containsKey("error"))throw new IllegalStateException(reply.getString("error"));
  String token=reply.getString("token","");if(!validToken(token))throw new IllegalStateException("请先更新配套的副屏控制");
  Bundle read=new Bundle();read.putString("token",token);
  while(SystemClock.elapsedRealtime()<start+8500){
   Thread.sleep(160);reply=context.getContentResolver().call(uri,"display.read",null,read);
   String result=reply==null?"":reply.getString("result","");String payload=payload(result,token);
   if(payload!=null)return payload;
   if(result.startsWith(token+" "))throw new IllegalStateException("切换未完成：请检查外接屏连接及控制服务。未确认的试用会自动恢复。");
  }
  throw new IllegalStateException("未收到控制服务确认。若已出现试用画面，请等待自动恢复后重试。");
 }
}
