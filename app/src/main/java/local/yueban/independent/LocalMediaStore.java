package local.yueban.independent;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Only scans user-granted trees. Atomic, add-only snapshots preserve unplugged media and progress. */
final class LocalMediaStore {
 private static final Object LOCK=new Object();
 private final Context context;
 LocalMediaStore(Context c){context=c.getApplicationContext();}
 private AtomicFile disk(){return new AtomicFile(new File(context.getFilesDir(),"local-media-v1.json"));}
 private JSONObject read(){try{return new JSONObject(new String(disk().readFully(),StandardCharsets.UTF_8));}catch(FileNotFoundException e){return new JSONObject();}catch(Exception e){throw new IllegalStateException("本地片单读取失败，原文件已保留",e);}}
 JSONArray catalog(){synchronized(LOCK){JSONArray a=read().optJSONArray("catalog");return a==null?new JSONArray():a;}}
 JSONArray roots(){synchronized(LOCK){JSONArray a=read().optJSONArray("roots");return a==null?new JSONArray():a;}}
 JSONObject reference(String id){synchronized(LOCK){JSONObject refs=read().optJSONObject("refs");return refs==null?null:refs.optJSONObject(id);}}
 static Intent picker(){return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);}
 static Intent videoPicker(){return new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*").putExtra(Intent.EXTRA_LOCAL_ONLY,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);}
 /** Uses the same document ID and playback keys as folder scanning; never replaces a series. */
 JSONObject addVideo(Intent result)throws Exception{
  Uri doc=result.getData();
  if(doc==null||!"content".equals(doc.getScheme())||!DocumentsContract.isDocumentUri(context,doc))throw new IllegalArgumentException("请选择本机或 U 盘中的视频文件");
  if((result.getFlags()&Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)==0)throw new SecurityException("视频不支持持久授权，请改用影片文件夹");
  context.getContentResolver().takePersistableUriPermission(doc,Intent.FLAG_GRANT_READ_URI_PERMISSION);
  if(!hasGrant(context,doc))throw new SecurityException("视频读取授权未保存，请重新选择");
  String name,mime;
  try(Cursor c=context.getContentResolver().query(doc,new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE},null,null,null)){
   if(c==null||!c.moveToFirst())throw new FileNotFoundException("视频暂不可用");name=c.getString(0);mime=c.getString(1);
  }
  if(name==null||mime==null||!mime.startsWith("video/"))throw new IOException("请选择视频文件");
  try(android.os.ParcelFileDescriptor fd=context.getContentResolver().openFileDescriptor(doc,"r")){if(fd==null)throw new FileNotFoundException("视频暂不可读");}
  String id=identity(doc);JSONObject ref=new JSONObject().put("uri",doc.toString()).put("tree",doc.toString()).put("name",name);
  synchronized(LOCK){
   JSONArray old=catalog();boolean known=false;
   for(int i=0;i<old.length();i++){JSONObject item=old.getJSONObject(i);if(id.equals(item.optString("id")))known=true;JSONArray eps=item.optJSONArray("episodes");if(eps!=null)for(int j=0;j<eps.length();j++)if(id.equals(eps.getJSONObject(j).optString("id")))known=true;}
   JSONArray found=new JSONArray();if(!known)found.put(new JSONObject().put("kind","movie").put("id",id).put("title",LibrarySync.cleanTitle(name)).put("source","local"));
   commit(null,null,found,new JSONObject().put(id,ref));
  }
  return new JSONObject().put("id",id).put("name",name).put("uri",doc.toString());
 }
 static boolean validTree(Uri tree){return tree!=null&&"content".equals(tree.getScheme())&&DocumentsContract.isTreeUri(tree);}
 static String identity(Uri doc){try{String key=doc.getAuthority()+":"+DocumentsContract.getDocumentId(doc);byte[] hash=MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder("local:");for(byte b:hash)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}catch(Exception e){throw new IllegalArgumentException("无效的本地影片地址",e);}}
 static boolean hasGrant(Context c,Uri tree){for(UriPermission grant:c.getContentResolver().getPersistedUriPermissions())if(grant.isReadPermission()&&grant.getUri().equals(tree))return true;return false;}
 static void remember(Context c,Intent result){Uri tree=result.getData();if(!validTree(tree))throw new IllegalArgumentException("请选择本机或 U 盘中的影片文件夹");if((result.getFlags()&Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)==0)throw new SecurityException("此文件夹不支持持久授权，请选择本机或 U 盘目录");c.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);if(!hasGrant(c,tree))throw new SecurityException("文件夹读取授权未保存，请重新选择");}
 static void checkCancelled()throws InterruptedIOException{if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("扫描已取消，原片单已保留");}
 private static void verifyListing(Cursor cursor)throws IOException{
  android.os.Bundle status=cursor.getExtras();
  if(status.getBoolean(DocumentsContract.EXTRA_LOADING,false) || status.containsKey(DocumentsContract.EXTRA_ERROR))
   throw new IOException("目录尚未完整读取，原片单已保留");
 }
 int scan(Uri tree)throws Exception{
  if(!validTree(tree))throw new IOException("请选择影片文件夹");
  if(!hasGrant(context,tree))throw new SecurityException("文件夹读取权限已失效，请重新授权文件夹");
  Uri rootDoc=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
  String title;
  try(Cursor c=context.getContentResolver().query(rootDoc,new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME},null,null,null)){if(c==null||!c.moveToFirst())throw new FileNotFoundException("文件夹不可用，请连接原 U 盘后重试");title=c.getString(0);}
  JSONObject refs=new JSONObject();JSONArray old=catalog();
  LibrarySync scanner=new LibrarySync(path->{checkCancelled();Uri folder=Uri.parse(path);Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getDocumentId(folder));List<QuarkDav.Entry> entries=new ArrayList<>();
   String[] cols={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE};
   try(Cursor c=context.getContentResolver().query(children,cols,null,null,null)){
    if(c==null)throw new IOException("目录暂时不可读，请检查 U 盘连接");
    verifyListing(c);
    while(c.moveToNext()){checkCancelled();if(entries.size()>=LibrarySync.MAX_FILES)throw new IOException("目录过大，请选择较小的影片文件夹");Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,c.getString(0));String id=identity(doc),name=c.getString(1);boolean dir=DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2));if(name==null)name="未命名";
     if(!dir&&!QuarkDav.video(name))continue;
     entries.add(new QuarkDav.Entry(new JSONObject().put("id",id).put("name",name).put("href",doc.toString()).put("directory",dir).put("size",c.isNull(3)?0:c.getLong(3))));
     if(!dir)refs.put(id,new JSONObject().put("uri",doc.toString()).put("tree",tree.toString()).put("name",name));
    }
    verifyListing(c);
   }return entries;
  },old,()->Thread.currentThread().isInterrupted(),s->{});
  JSONArray found=scanner.scan(rootDoc.toString(),identity(rootDoc),title);
  for(int i=0;i<found.length();i++){JSONObject item=found.getJSONObject(i);item.put("source","local");JSONArray eps=item.optJSONArray("episodes");if(eps!=null)for(int j=0;j<eps.length();j++)eps.getJSONObject(j).put("source","local");}
  commit(tree,title,found,refs);return refs.length();
 }
 void commit(Uri tree,String title,JSONArray found,JSONObject refs)throws Exception{synchronized(LOCK){checkCancelled();JSONObject data=read();JSONArray previous=data.optJSONArray("catalog");data.put("catalog",MediaLibrary.merge(previous==null?new JSONArray():previous,found));JSONObject all=data.optJSONObject("refs");if(all==null)all=new JSONObject();for(Iterator<String> i=refs.keys();i.hasNext();){String id=i.next();all.put(id,refs.get(id));}data.put("refs",all);JSONArray roots=data.optJSONArray("roots");if(roots==null)roots=new JSONArray();boolean exists=false;for(int i=0;i<roots.length();i++)if(tree!=null&&tree.toString().equals(roots.getJSONObject(i).optString("uri")))exists=true;if(tree!=null&&!exists)roots.put(new JSONObject().put("uri",tree.toString()).put("name",title));data.put("roots",roots);AtomicFile file=disk();FileOutputStream out=null;try{out=file.startWrite();out.write(data.toString().getBytes(StandardCharsets.UTF_8));checkCancelled();file.finishWrite(out);LocalVideoLibrary.invalidateSeries();}catch(Exception e){if(out!=null)file.failWrite(out);throw e;}}}
}
