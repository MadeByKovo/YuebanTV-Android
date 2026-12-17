package local.yueban.independent;

import android.content.Context;
import android.net.Uri;
import android.provider.DocumentsContract;
import java.util.*;

/** Only records user-selected trees; collecting locations never grants access or scans files. */
final class GameLocations {
 static Uri tree(String value){
  try{Uri u=Uri.parse(value);if(!"content".equals(u.getScheme())||!DocumentsContract.isTreeUri(u))return null;
   return DocumentsContract.buildTreeDocumentUri(u.getAuthority(),DocumentsContract.getTreeDocumentId(u));
  }catch(Exception e){return null;}
 }
 static List<Uri> all(Context c,GameLibrary library){
  Set<String> values=new TreeSet<>();
  Set<String> stored=c.getSharedPreferences("game_locations",0).getStringSet("trees",Collections.emptySet());
  for(String s:stored)add(values,s);
  if(NavigationPreferences.CLASSIC_GAMES_ENABLED) for(String s:ClassicUserCatalog.trees(c))add(values,s);
  add(values,library.directory());
  for(GameLibrary.Game g:library.savedGames())add(values,library.uri(g));
  values.removeAll(ignored(c));
  List<Uri> result=new ArrayList<>();for(String s:values)result.add(Uri.parse(s));
  result.sort(Comparator.comparing(GameLocations::label));return result;
 }
 private static void add(Set<String> values,String s){Uri u=tree(s);if(u!=null)values.add(u.toString());}
 static void remember(Context c,Uri uri){
  Set<String> values=new HashSet<>(c.getSharedPreferences("game_locations",0).getStringSet("trees",Collections.emptySet()));
  add(values,uri.toString());
  Set<String> hidden=new HashSet<>(ignored(c));hidden.remove(uri.toString());
  prefs(c).edit().putStringSet("trees",values).putStringSet("ignoredClassic",hidden).apply();
 }
 private static android.content.SharedPreferences prefs(Context c){
  return c.getSharedPreferences("game_locations",0);
 }
 private static Set<String> ignored(Context c){
  return prefs(c).getStringSet("ignoredClassic",Collections.emptySet());
 }
 static boolean ignored(Context c, Uri tree){
  return tree==null || ignored(c).contains(tree.toString());
 }
 // Only a read grant first acquired here can be released here. Never claim an old grant.
 static void acquire(Context c,Uri tree){
  boolean held=LocalMediaStore.hasGrant(c,tree);
  c.getContentResolver().takePersistableUriPermission(tree,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
  if(!LocalMediaStore.hasGrant(c,tree))throw new SecurityException();
  if(!held)track(c,tree,true);
 }
 private static void track(Context c,Uri tree,boolean own){
  Set<String> grants=new HashSet<>(prefs(c).getStringSet("ownedReads",Collections.emptySet()));
  if(own)grants.add(tree.toString());else grants.remove(tree.toString());
  prefs(c).edit().putStringSet("ownedReads",grants).apply();
 }
 static void releaseUnused(Context c,Uri tree,boolean ownedArtwork){
  if(!ownedArtwork&&!prefs(c).getStringSet("ownedReads",Collections.emptySet()).contains(tree.toString()))return;
  try{
   // A game tree and the cover folder may be the same SAF grant. Transfer responsibility.
   if(tree.equals(RetroArtwork.stored(c)) || all(c,new GameLibrary(c)).contains(tree)){
    track(c,tree,true);return;
   }
   track(c,tree,false);
   if(ClassicUserCatalog.trees(c).contains(tree.toString()))return;
   org.json.JSONArray roots=new LocalMediaStore(c).roots();
   for(int i=0;i<roots.length();i++)if(tree.equals(tree(roots.getJSONObject(i).getString("uri"))))return;
   for(android.content.UriPermission grant:c.getContentResolver().getPersistedUriPermissions())
    if(tree.equals(grant.getUri())&&grant.isWritePermission())return;
   if(LocalMediaStore.hasGrant(c,tree))
    c.getContentResolver().releasePersistableUriPermission(tree,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
  }catch(Exception unknown){ /* Keep the grant when ownership or other consumers cannot be verified. */ }
 }
 static void forget(Context c,GameLibrary library,Uri tree){
  Set<String> values=new HashSet<>(prefs(c).getStringSet("trees",Collections.emptySet()));
  values.remove(tree.toString());
  Set<String> hidden=new HashSet<>(ignored(c));
  if(ClassicUserCatalog.trees(c).contains(tree.toString()))hidden.add(tree.toString());
  prefs(c).edit().putStringSet("trees",values).putStringSet("ignoredClassic",hidden).apply();
  library.forgetTree(tree);
  releaseUnused(c,tree,false);
 }
 static String label(Uri uri){
  String id=DocumentsContract.getTreeDocumentId(uri);int split=id.indexOf(':');
  String volume=split<0?id:id.substring(0,split),path=split<0?"":id.substring(split+1);
  String prefix="com.android.externalstorage.documents".equals(uri.getAuthority())?("primary".equals(volume)?"手机":"外接硬盘（"+volume+"）"):uri.getAuthority();
  return prefix+" → "+(path.isEmpty()?"根目录":path);
 }
 static android.content.Intent picker(Uri initial){
  android.content.Intent i=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
  if(initial!=null)i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUriUsingTree(initial,DocumentsContract.getTreeDocumentId(initial)));
  return i;
 }
}
