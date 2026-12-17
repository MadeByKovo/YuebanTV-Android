package local.yueban.independent;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.*;
import java.io.*;
import java.net.*;
import java.util.*;
import org.json.JSONObject;

/** Range playback; credentials and requests stay inside the configured HTTPS folder. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class WebDavDataSource extends BaseDataSource {
 static final class RangeUnsupported extends IOException {RangeUnsupported(){super("服务器不支持视频分段读取，无法快进或续播；可尝试从头播放");}}
 interface Connections {HttpURLConnection open(URI uri)throws IOException;}
 private final Connections connections;private final JSONObject config;private HttpURLConnection connection;private InputStream input;private long remaining;private boolean opened;
 WebDavDataSource(JSONObject config){this(config,uri->(HttpURLConnection)uri.toURL().openConnection());}
 WebDavDataSource(JSONObject config,Connections connections){super(true);this.config=config;this.connections=connections;}
 @Override public long open(DataSpec spec)throws IOException{
  transferInitializing(spec);
  try{
   URI root=WebDavStore.root(config.getString("url"));URI target=WebDavStore.checked(root,spec.uri.toString());
   for(int redirects=0;;redirects++){
    LocalMediaStore.checkCancelled();connection=connections.open(target);connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(12000);connection.setReadTimeout(18000);connection.setRequestProperty("Accept-Encoding","identity");
    if(root.getScheme().equals(target.getScheme())&&root.getHost().equals(target.getHost())&&root.getPort()==target.getPort()){String auth=WebDavStore.authorization(config);if(!auth.isEmpty())connection.setRequestProperty("Authorization",auth);}
    if(spec.position>0||spec.length!=C.LENGTH_UNSET)connection.setRequestProperty("Range","bytes="+spec.position+"-"+(spec.length==C.LENGTH_UNSET?"":Long.toString(spec.position+spec.length-1)));
    int code=connection.getResponseCode();
    if(code==301||code==302||code==303||code==307||code==308){String location=connection.getHeaderField("Location");if(redirects>=5||location==null)throw new IOException("播放地址重定向失败");URI next=target.resolve(location);next=WebDavStore.checked(root,next.toASCIIString());connection.disconnect();connection=null;target=next;continue;}
    if(code!=200&&code!=206)throw new WebDavStore.ResponseFailure(code);
    long length=connection.getContentLengthLong();
    if(code==206){String range=connection.getHeaderField("Content-Range");if(range==null||!range.startsWith("bytes "+spec.position+"-"))throw new IOException("服务器返回了错误的视频分段");}
    if(code==200&&spec.position>0)throw new RangeUnsupported();
    input=connection.getInputStream();
    remaining=spec.length!=C.LENGTH_UNSET?spec.length:length<0?C.LENGTH_UNSET:length;opened=true;transferStarted(spec);return remaining;
   }
  }catch(Exception e){close();if(e instanceof IOException)throw (IOException)e;throw new IOException("无法打开 WebDAV 影片",e);}
 }
 @Override public int read(byte[] buffer,int offset,int length)throws IOException{LocalMediaStore.checkCancelled();if(length==0)return 0;if(remaining==0)return C.RESULT_END_OF_INPUT;int n=input.read(buffer,offset,remaining==C.LENGTH_UNSET?length:(int)Math.min(length,remaining));if(n<0){if(remaining>0)throw new EOFException();return C.RESULT_END_OF_INPUT;}if(remaining!=C.LENGTH_UNSET)remaining-=n;bytesTransferred(n);return n;}
 @Override public Uri getUri(){return connection==null?null:Uri.parse(connection.getURL().toString());}
 @Override public Map<String,List<String>> getResponseHeaders(){return connection==null?Collections.emptyMap():connection.getHeaderFields();}
 @Override public void close(){try{if(input!=null)input.close();}catch(IOException ignored){}finally{input=null;if(connection!=null)connection.disconnect();connection=null;if(opened){opened=false;transferEnded();}}}
}
