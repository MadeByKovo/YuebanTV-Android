package local.yueban.independent;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.List;

/** Non-exported; only the system installer receives a narrow read URI grant after verification. */
public final class AdvancedApkProvider extends ContentProvider {
 public boolean onCreate(){return true;}
 private File file(Uri uri)throws FileNotFoundException {
  List<String> parts=uri.getPathSegments();
  if(getContext()==null||!(getContext().getPackageName()+".advanced.apk").equals(uri.getAuthority())||parts.size()!=2||!parts.get(1).matches("[0-9a-f]{64}\\.apk"))throw new FileNotFoundException("Invalid component URI");
  File directory;
  if ("verified".equals(parts.get(0))) {
   if(OfflineComponents.withheldManagerFile(parts.get(1)))throw new FileNotFoundException("Component unavailable");
   directory = new File(getContext().getFilesDir(),"advanced-components");
  }
  else if ("update".equals(parts.get(0))) directory = UpdateCenter.directory(getContext());
  else if ("install-code".equals(parts.get(0))) directory = InstallCode.directory(getContext());
  else throw new FileNotFoundException("Unknown APK");
  File file=new File(directory,parts.get(1));
  if(!file.isFile())throw new FileNotFoundException("Component absent");return file;
 }
 public ParcelFileDescriptor openFile(Uri uri,String mode)throws FileNotFoundException {if(!"r".equals(mode))throw new FileNotFoundException("Read only");return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY);}
 public String getType(Uri uri){try{file(uri);return "application/vnd.android.package-archive";}catch(FileNotFoundException e){throw new IllegalArgumentException("Invalid component URI");}}
 public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){try{File f=file(uri);String[] cols=projection==null?new String[]{OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE}:projection;MatrixCursor c=new MatrixCursor(cols);Object[] row=new Object[cols.length];for(int i=0;i<cols.length;i++)row[i]=OpenableColumns.DISPLAY_NAME.equals(cols[i])?("update".equals(uri.getPathSegments().get(0))?"Yueban-update.apk":"install-code".equals(uri.getPathSegments().get(0))?"Yueban-install.apk":"FlipBox-control-verified.apk"):OpenableColumns.SIZE.equals(cols[i])?f.length():null;c.addRow(row);return c;}catch(FileNotFoundException e){throw new IllegalArgumentException("Invalid component URI");}}
 public Uri insert(Uri uri,ContentValues values){throw new UnsupportedOperationException();}
 public int delete(Uri uri,String s,String[] a){throw new UnsupportedOperationException();}
 public int update(Uri uri,ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
}
