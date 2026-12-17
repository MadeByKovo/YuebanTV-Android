package local.yueban.independent;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Optional read-only DAV sources, separate from the existing Quark service. */
final class WebDavStore {
 private static final Object LOCK=new Object();
 interface DirectoryLister {List<QuarkDav.Entry> list(JSONObject config,String path)throws Exception;}
 interface CredentialCodec {JSONObject seal(JSONObject config)throws Exception;JSONObject open(JSONObject config)throws Exception;}
 private final Context context;private final DirectoryLister lister;private final CredentialCodec credentials;
 WebDavStore(Context c){this(c,WebDavStore::list,new CredentialCodec(){public JSONObject seal(JSONObject value)throws Exception{return SourceSecrets.seal(value);}public JSONObject open(JSONObject value)throws Exception{return SourceSecrets.open(value);}});}
 WebDavStore(Context c,DirectoryLister lister,CredentialCodec credentials){context=c.getApplicationContext();this.lister=lister;this.credentials=credentials;}
 private AtomicFile disk(){return new AtomicFile(new File(context.getFilesDir(),"webdav-media-v1.json"));}
 private JSONObject read()throws Exception{try{return new JSONObject(new String(disk().readFully(),StandardCharsets.UTF_8));}catch(FileNotFoundException e){return new JSONObject();}}
 JSONArray sources()throws Exception{synchronized(LOCK){JSONArray a=read().optJSONArray("sources");if(a==null)return new JSONArray();JSONArray metadata=new JSONArray();for(int i=0;i<a.length();i++){JSONObject source=new JSONObject(a.getJSONObject(i).toString());source.remove("credential");source.remove("user");source.remove("password");metadata.put(source);}return metadata;}}
 JSONArray catalog()throws Exception{synchronized(LOCK){JSONArray a=read().optJSONArray("catalog");return a==null?new JSONArray():a;}}
 JSONArray visibleCatalog()throws Exception{
  synchronized(LOCK){
   JSONObject data=read();
   JSONArray sources=data.optJSONArray("sources"), all=data.optJSONArray("catalog"), result=new JSONArray();
   JSONObject refs=data.optJSONObject("refs");
   if(sources==null||all==null||refs==null)return result;
   Set<String> enabled=new HashSet<>();
   for(int i=0;i<sources.length();i++){
    JSONObject source=sources.getJSONObject(i);
    if(source.optBoolean("enabled",true))enabled.add(source.getString("id"));
   }
   for(int i=0;i<all.length();i++){
    JSONObject item=all.getJSONObject(i);
    JSONArray episodes=item.optJSONArray("episodes");
    String id=episodes!=null&&episodes.length()>0?episodes.getJSONObject(0).getString("id"):item.getString("id");
    JSONObject ref=refs.optJSONObject(id);
    if(ref!=null&&enabled.contains(ref.getString("sourceId")))result.put(item);
   }
   return result;
  }
 }
 void setEnabled(String id,boolean enabled)throws Exception{synchronized(LOCK){JSONObject data=read();JSONArray sources=data.optJSONArray("sources");if(sources==null)return;for(int i=0;i<sources.length();i++)if(sources.getJSONObject(i).getString("id").equals(id))sources.getJSONObject(i).put("enabled",enabled);write(data);}}
 private void write(JSONObject data)throws Exception{AtomicFile file=disk();FileOutputStream stream=null;try{stream=file.startWrite();stream.write(data.toString().getBytes(StandardCharsets.UTF_8));LocalMediaStore.checkCancelled();file.finishWrite(stream);LocalVideoLibrary.invalidateSeries();}catch(Exception e){if(stream!=null)file.failWrite(stream);throw e;}}
 JSONObject config(String id)throws Exception{synchronized(LOCK){JSONArray sources=read().optJSONArray("sources");if(sources!=null)for(int i=0;i<sources.length();i++){JSONObject source=sources.getJSONObject(i);if(id.equals(source.getString("id")))try{return credentials.open(source);}catch(Exception e){throw new IOException("来源凭据不可用，请重新输入此来源的账号密码",e);}}throw new IOException("影片来源已移除");}}
 JSONObject reference(String id)throws Exception{synchronized(LOCK){JSONObject refs=read().optJSONObject("refs");JSONObject ref=refs==null?null:refs.optJSONObject(id);if(ref==null)throw new IOException("影片来源不存在，请重新扫描来源");JSONObject source=config(ref.getString("sourceId"));if(!source.optBoolean("enabled",true))throw new IOException("影片来源已停用");return new JSONObject(ref.toString()).put("config",source);}}
 void remember(JSONObject config,QuarkDav.Entry entry)throws Exception{
  synchronized(LOCK){JSONObject data=read();JSONArray all=data.optJSONArray("sources");if(all==null)all=new JSONArray();boolean exists=false;for(int i=0;i<all.length();i++)if(all.getJSONObject(i).getString("id").equals(config.getString("id"))){if(!root(all.getJSONObject(i).getString("url")).equals(root(config.getString("url"))))throw new IOException("来源地址不能更改");all.put(i,credentials.seal(config));exists=true;}if(!exists)all.put(credentials.seal(config));data.put("sources",all);
   if(entry!=null){URI uri=checked(root(config.getString("url")),entry.path);String id=identity(config.getString("id"),uri.getRawPath());JSONObject refs=data.optJSONObject("refs");if(refs==null)refs=new JSONObject();refs.put(id,new JSONObject().put("uri",uri.toASCIIString()).put("sourceId",config.getString("id")));data.put("refs",refs);JSONArray old=data.optJSONArray("catalog");data.put("catalog",MediaLibrary.merge(old==null?new JSONArray():old,new JSONArray().put(new JSONObject().put("kind","movie").put("id",id).put("title",entry.name).put("source","webdav"))));}write(data);
  }
 }
 static URI root(String input)throws Exception{URI u=new URI(input.trim()).normalize();if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null)throw new IOException("请输入完整 HTTPS 文件夹地址，账号密码请填写在单独输入框");String scheme=u.getScheme().toLowerCase(Locale.ROOT);int port=u.getPort();if((scheme.equals("https")&&port==443)||(scheme.equals("http")&&port==80))port=-1;u=new URI(scheme,null,u.getHost().toLowerCase(Locale.ROOT),port,u.getPath(),null,null);String value=u.toASCIIString();return new URI(value.endsWith("/")?value:value+"/");}
 private static int effectivePort(URI uri){return uri.getPort()!=-1?uri.getPort():"https".equalsIgnoreCase(uri.getScheme())?443:80;}
 static URI checked(URI root,String href)throws Exception{URI u=root.resolve(href).normalize();if(u.getScheme()==null||u.getHost()==null||!root.getScheme().equalsIgnoreCase(u.getScheme())||!root.getHost().equalsIgnoreCase(u.getHost())||effectivePort(root)!=effectivePort(u)||u.getUserInfo()!=null||u.getFragment()!=null||u.getQuery()!=null||!u.getPath().startsWith(root.getPath())||u.getRawPath().matches("(?i).*(%2f|%5c|%2e).*"))throw new IOException("服务器返回了来源文件夹之外的地址");return new URI(root.getScheme()+"://"+root.getRawAuthority()+u.getRawPath());}
 static String identity(String sourceId,String path)throws Exception{byte[] bytes=MessageDigest.getInstance("SHA-256").digest((sourceId+":"+path).getBytes(StandardCharsets.UTF_8));StringBuilder out=new StringBuilder("webdav:");for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
 static String authorization(JSONObject config){String user=config.optString("user"),pass=config.optString("password");return user.isEmpty()&&pass.isEmpty()?"":"Basic "+Base64.encodeToString((user+":"+pass).getBytes(StandardCharsets.UTF_8),Base64.NO_WRAP);}
 static final class ResponseFailure extends IOException {final int status;ResponseFailure(int status){super("WebDAV HTTP "+status);this.status=status;}}
 static String failure(Exception e){for(Throwable cause=e;cause!=null;cause=cause.getCause())if(cause instanceof javax.net.ssl.SSLException||cause instanceof java.security.cert.CertificateException)return "HTTPS 证书验证失败，请检查服务器证书、地址和有效期；原片单保留。";if(e instanceof ResponseFailure){int code=((ResponseFailure)e).status;return code==401||code==403?"登录或目录授权失败，请检查账号、应用密码和访问权限；原片单保留。":code==404?"目录不存在，请检查 WebDAV 文件夹地址；原片单保留。":code>=300&&code<400?"目录地址发生跳转，请填写最终 WebDAV 地址后重试；原片单保留。":"服务器响应异常（HTTP "+code+"），原片单保留。";}if(e instanceof InterruptedIOException)return "扫描已取消或连接超时，原片单保留。";return "WebDAV 连接失败，请检查地址、账号密码和网络；原片单保留。";}
 static List<QuarkDav.Entry> parse(JSONObject config,URI folder,byte[] xml)throws Exception{
  for(byte value:xml)if(value==0)throw new IOException("目录 XML 必须使用 UTF-8");String text=new String(xml,StandardCharsets.UTF_8);if(text.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")||text.toUpperCase(Locale.ROOT).contains("<!ENTITY"))throw new IOException("不支持的目录响应");
  DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);factory.setExpandEntityReferences(false);
  javax.xml.parsers.DocumentBuilder builder=factory.newDocumentBuilder();builder.setEntityResolver((publicId,systemId)->{throw new org.xml.sax.SAXException("External entities disabled");});
  Document doc=builder.parse(new ByteArrayInputStream(xml));if(!"multistatus".equals(doc.getDocumentElement().getLocalName())||!"DAV:".equals(doc.getDocumentElement().getNamespaceURI()))throw new IOException("不是 WebDAV 目录响应");
  NodeList responses=doc.getElementsByTagNameNS("DAV:","response");if(responses.getLength()>LibrarySync.MAX_FILES)throw new IOException("目录过大");List<QuarkDav.Entry> out=new ArrayList<>();URI base=root(config.getString("url"));Set<String> seen=new HashSet<>();
  for(int i=0;i<responses.getLength();i++){LocalMediaStore.checkCancelled();Element response=(Element)responses.item(i);NodeList hrefs=response.getElementsByTagNameNS("DAV:","href");if(hrefs.getLength()==0)continue;URI resolved=folder.resolve(hrefs.item(0).getTextContent().trim()).normalize();if(resolved.toASCIIString().replaceAll("/$","").equals(folder.toASCIIString().replaceAll("/$","")))continue;URI uri=checked(base,resolved.toASCIIString());String path=uri.getPath();if(path.replaceAll("/$","").equals(folder.getPath().replaceAll("/$","")))continue;
   if(!path.startsWith(folder.getPath())||path.substring(folder.getPath().length()).replaceAll("/$","").contains("/"))throw new IOException("目录响应层级不正确");
   NodeList props=response.getElementsByTagNameNS("DAV:","propstat");Element valid=null;
   for(int j=0;j<props.getLength();j++){Element prop=(Element)props.item(j);NodeList status=prop.getElementsByTagNameNS("DAV:","status");if(status.getLength()>0&&status.item(0).getTextContent().matches(".* 200(?: .*)?")){valid=prop;break;}}
   if(valid==null)throw new IOException("部分目录读取失败");boolean directory=valid.getElementsByTagNameNS("DAV:","collection").getLength()>0;if(directory&&!uri.toASCIIString().endsWith("/"))uri=new URI(uri.toASCIIString()+"/");String trimmed=path.replaceAll("/$","");String name=trimmed.substring(trimmed.lastIndexOf('/')+1);if(!directory&&!QuarkDav.video(name))continue;if(!seen.add(uri.toASCIIString()))continue;
   out.add(new QuarkDav.Entry(new JSONObject().put("id",identity(config.getString("id"),uri.getRawPath())).put("name",name).put("href",uri.toASCIIString()).put("directory",directory)));
  }return out;
 }
 static List<QuarkDav.Entry> list(JSONObject config,String path)throws Exception{
  URI uri=checked(root(config.getString("url")),path);
  okhttp3.OkHttpClient client=new okhttp3.OkHttpClient.Builder()
    .connectTimeout(8,java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(15,java.util.concurrent.TimeUnit.SECONDS)
    .callTimeout(30,java.util.concurrent.TimeUnit.SECONDS)
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
    .connectionPool(new okhttp3.ConnectionPool(0,1,java.util.concurrent.TimeUnit.SECONDS)).build();
  okhttp3.Request.Builder request=new okhttp3.Request.Builder().url(uri.toASCIIString()).method("PROPFIND",null).header("Depth","1");
  String auth=authorization(config);if(!auth.isEmpty())request.header("Authorization",auth);
  try{LocalMediaStore.checkCancelled();try(okhttp3.Response response=client.newCall(request.build()).execute()){
   if(response.code()!=207)throw new ResponseFailure(response.code());
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=response.body().byteStream()){
    byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){LocalMediaStore.checkCancelled();if(bytes.size()+n>8*1024*1024)throw new IOException("目录响应过大");bytes.write(buffer,0,n);}
   }return parse(config,uri,bytes.toByteArray());
  }}finally{client.connectionPool().evictAll();client.dispatcher().executorService().shutdown();}

 }
 int scan(JSONObject config)throws Exception{
  URI root=root(config.getString("url"));JSONArray existing=sources();for(int i=0;i<existing.length();i++){JSONObject source=existing.getJSONObject(i);if(source.getString("id").equals(config.getString("id"))&&!root(source.getString("url")).equals(root))throw new IOException("更换地址请添加新来源，避免混用观看记录");}config.put("url",root.toASCIIString());config.put("enabled",config.optBoolean("enabled",true));config.put("lastScan",System.currentTimeMillis());JSONObject refs=new JSONObject();
  LibrarySync scanner=new LibrarySync(path->{List<QuarkDav.Entry> entries=lister.list(config,path);for(QuarkDav.Entry e:entries)if(!e.directory)refs.put(e.id,new JSONObject().put("uri",e.path).put("sourceId",config.getString("id")));return entries;},catalog(),()->Thread.currentThread().isInterrupted(),s->{});
  JSONArray found=scanner.scan(root.toASCIIString(),identity(config.getString("id"),root.getRawPath()),config.getString("name"));
  for(int i=0;i<found.length();i++){JSONObject item=found.getJSONObject(i);item.put("source","webdav");JSONArray eps=item.optJSONArray("episodes");if(eps!=null)for(int j=0;j<eps.length();j++)eps.getJSONObject(j).put("source","webdav");}
  synchronized(LOCK){LocalMediaStore.checkCancelled();JSONObject data=read();JSONArray sources=data.optJSONArray("sources");if(sources==null)sources=new JSONArray();boolean exists=false;for(int i=0;i<sources.length();i++)if(sources.getJSONObject(i).getString("id").equals(config.getString("id"))){sources.put(i,credentials.seal(config));exists=true;}if(!exists)sources.put(credentials.seal(config));data.put("sources",sources);JSONArray old=data.optJSONArray("catalog");data.put("catalog",MediaLibrary.merge(old==null?new JSONArray():old,found));JSONObject all=data.optJSONObject("refs");if(all==null)all=new JSONObject();for(Iterator<String> it=refs.keys();it.hasNext();){String id=it.next();all.put(id,refs.get(id));}data.put("refs",all);write(data);}
  return refs.length();
 }
}
