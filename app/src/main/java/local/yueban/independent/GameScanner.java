package local.yueban.independent;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.io.*;
import java.util.*;

/** Completes traversal before publishing. Failure never removes or partly rebinds games. */
final class GameScanner {
 static final class Entry {
  final String id, name, path;
  final boolean folder;
  final long size,modified;
  Entry(String id, String name, boolean folder) { this(id, name, folder, id); }
  Entry(String id, String name, boolean folder, String path) {
   this(id,name,folder,path,-1,-1);
  }
  Entry(String id,String name,boolean folder,String path,long size,long modified) {
   this.size=size;this.modified=modified;
   this.id=id;this.name=name;this.folder=folder;this.path=path;
  }
 }
 interface Source {List<Entry> list(String id)throws Exception;}
 interface Visitor {void file(Entry entry)throws Exception;}
 static void scan(Source source,String root,Visitor visitor)throws Exception{walk(source,root,visitor,new HashSet<>(),new int[]{0},0,root);}
 static void scan(Context context, Uri tree, Visitor visitor) throws Exception {
  String root = DocumentsContract.getTreeDocumentId(tree);
  String path = root;
  Uri document = DocumentsContract.buildDocumentUriUsingTree(tree, root);
  try (Cursor cursor = context.getContentResolver().query(document,
          new String[]{DocumentsContract.Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
   if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) path = root + "/" + cursor.getString(0);
  } catch (RuntimeException ignored) {
   // Some providers only expose the children query for a granted tree.
  }
  walk(id -> list(context, tree, id), root, visitor, new HashSet<>(), new int[]{0}, 0, path);
 }
 private static void walk(Source s,String id,Visitor visitor,Set<String> seen,int[] files,int depth,String path)throws Exception{
  if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(!seen.add(id))return;
  if(seen.size()>600||depth>16)throw new IOException("目录太多，请选择较小的游戏目录");
  for(Entry e:s.list(id)){if(e.folder)walk(s,e.id,visitor,seen,files,depth+1,path+"/"+e.name);else{if(++files[0]>20000)throw new IOException("文件太多");visitor.file(new Entry(e.id,e.name,false,path,e.size,e.modified));}}
 }
 static List<Entry> list(Context c,Uri tree,String id)throws Exception{
  Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,id);List<Entry> result=new ArrayList<>();
  String[] columns={DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,
          DocumentsContract.Document.COLUMN_MIME_TYPE,DocumentsContract.Document.COLUMN_SIZE,DocumentsContract.Document.COLUMN_LAST_MODIFIED};
  if(!"com.android.externalstorage.documents".equals(tree.getAuthority())||!id.startsWith("primary:"))
   columns=Arrays.copyOf(columns,3);
  Cursor rows;
  try {rows=c.getContentResolver().query(children,columns,null,null,null);}
  catch(IllegalArgumentException unsupported){
   if(columns.length==3)throw unsupported;
   rows=c.getContentResolver().query(children,Arrays.copyOf(columns,3),null,null,null);
  }
  try(Cursor cursor=rows){
   if(cursor==null || cursor.getExtras().getBoolean(DocumentsContract.EXTRA_LOADING)
           || cursor.getExtras().containsKey(DocumentsContract.EXTRA_ERROR))throw new IOException("目录未完整读取");
   int size=cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
   int modified=cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED);
   while(cursor.moveToNext())result.add(new Entry(cursor.getString(0),cursor.getString(1),
           DocumentsContract.Document.MIME_TYPE_DIR.equals(cursor.getString(2)),cursor.getString(0),
           size<0||cursor.isNull(size)?-1:cursor.getLong(size),modified<0||cursor.isNull(modified)?-1:cursor.getLong(modified)));
  }return result;
 }
}
