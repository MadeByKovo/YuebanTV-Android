package local.yueban.independent;

import android.content.Context;
import android.content.pm.PackageInfo;
import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Trust root is a reviewed, APK-embedded list. Never loads remote manifests or mutable preferences. */
final class AdvancedComponentCatalog {
 static final String PACKAGE="local.coverpanel";
 final String packageName, signerSha256;
 final long knownVersion;
 final List<Release> releases;
 static final class Release {
  final String packageName, signerSha256, url, sha256;
  final long version, maxBytes;
  final Set<Long> fromVersions;
  Release(String pkg,String signer,long version,String url,String sha,long max,Set<Long> from){
   this.packageName=pkg;this.signerSha256=signer;this.version=version;this.url=url;this.sha256=sha;this.maxBytes=max;this.fromVersions=Collections.unmodifiableSet(from);
  }
  boolean allowedFrom(long current){return current<version&&fromVersions.contains(current);}
 }
 private AdvancedComponentCatalog(String pkg,String signer,long version,List<Release> releases){packageName=pkg;signerSha256=signer;knownVersion=version;this.releases=Collections.unmodifiableList(releases);}
 static AdvancedComponentCatalog load(Context context)throws IOException {
  try(InputStream in=context.getAssets().open("advanced-components.json")){
   ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[2048];int n;
   while((n=in.read(buf))!=-1){if(out.size()+n>32768)throw new IOException("组件清单过大");out.write(buf,0,n);}
   return parse(new String(out.toByteArray(),StandardCharsets.UTF_8));
  }
 }
 static AdvancedComponentCatalog parse(String json)throws IOException {
  try{
   JSONObject root=new JSONObject(json);
   if(root.getInt("schema")!=1)throw new IOException("不支持的组件清单");
   String pkg=root.getString("packageName"),signer=root.getString("signerSha256");long known=root.getLong("knownVersion");
   if((!PACKAGE.equals(pkg)&&!"local.flipbox.componentfixture".equals(pkg))||!digest(signer)||known<=0)throw new IOException("组件清单身份无效");
   JSONArray entries=root.getJSONArray("releases");if(entries.length()>16)throw new IOException("组件清单条目过多");
   List<Release> releases=new ArrayList<>();Set<Long> versions=new HashSet<>();
   for(int i=0;i<entries.length();i++){
    JSONObject item=entries.getJSONObject(i);long version=item.getLong("version"),max=item.getLong("maxBytes");String url=item.getString("url"),sha=item.getString("sha256");
    if(version<=0||!versions.add(version)||max<=0||max>128L*1024*1024||!digest(sha)||!https(url))throw new IOException("组件安装包条目无效");
    Set<Long> from=new HashSet<>();JSONArray allowed=item.getJSONArray("allowedFrom");
    if(allowed.length()==0||allowed.length()>16)throw new IOException("缺少已验证版本关系");
    for(int j=0;j<allowed.length();j++){long v=allowed.getLong(j);if(v<0||v>=version||!from.add(v))throw new IOException("无效版本关系");}
    releases.add(new Release(pkg,signer,version,url,sha,max,from));
   }
   return new AdvancedComponentCatalog(pkg,signer,known,releases);
  }catch(JSONException|IllegalArgumentException e){throw new IOException("组件清单格式无效",e);}
 }
 Release availableFor(PackageInfo installed){long current=installed==null?0:(android.os.Build.VERSION.SDK_INT>=28?installed.getLongVersionCode():installed.versionCode);Release result=null;
  for(Release r:releases)if(r.allowedFrom(current)&&(result==null||r.version>result.version))result=r;return result;
 }
 static boolean digest(String s){return s!=null&&s.matches("[0-9a-f]{64}");}
 static boolean https(String raw){try{URI u=new URI(raw);return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null&&u.getFragment()==null;}catch(Exception e){return false;}}
}
