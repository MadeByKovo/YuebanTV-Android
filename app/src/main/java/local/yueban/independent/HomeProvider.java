package local.yueban.independent;
import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.Binder;
/** Private read-only store for desktop entries. */
public final class HomeProvider extends ContentProvider {
 public static final Uri ROOT=Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".home");
 public boolean onCreate(){return true;}
 private void authorize(){
  int uid=Binder.getCallingUid();if(uid==android.os.Process.myUid())return;
  throw new SecurityException("Private desktop data");
 }
 public Cursor query(Uri uri,String[] projection,String selection,String[] args,String sort){
  authorize();HomeStore store=new HomeStore(getContext());
  MatrixCursor rows;
  if("/apps".equals(uri.getPath())){
   rows=new MatrixCursor(new String[]{"slot","package","name","component"});int slot=0;
   for(String id:store.pins()){
    ComponentName c=ComponentName.unflattenFromString(id);if(c==null)continue;
    try{android.content.pm.ActivityInfo info=getContext().getPackageManager().getActivityInfo(c,0);
     rows.addRow(new Object[]{slot++,c.getPackageName(),info.loadLabel(getContext().getPackageManager()).toString(),c.flattenToString()});
    }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
   }
  }else if("/shortcuts".equals(uri.getPath())){
   rows=new MatrixCursor(new String[]{"slot","component"});
  }else throw new IllegalArgumentException("Unknown path");
  rows.setNotificationUri(getContext().getContentResolver(),ROOT);return rows;
 }
 public String getType(Uri uri){authorize();return "vnd.android.cursor.dir/vnd.yueban.home";}
 public Uri insert(Uri u,ContentValues v){throw new UnsupportedOperationException("Read only");}
 public int update(Uri u,ContentValues v,String s,String[] a){throw new UnsupportedOperationException("Read only");}
 public int delete(Uri u,String s,String[] a){throw new UnsupportedOperationException("Read only");}
}
