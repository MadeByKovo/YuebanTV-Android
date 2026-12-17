package local.yueban.independent;

import android.content.Context;
import android.content.pm.*;
import android.os.*;
import java.security.MessageDigest;

/** Narrow caller check for read-only lifecycle evidence. No shell/system exemption. */
final class BindingStatusAccess {
 static final String COVER="local.coverpanel";
 static final String COVER_SHA256="c3e0250afa06fc86cc6781777e4a9072fc2d6880b3120ea67ce3ebbc24d71cb1";
 static void authorize(Context context){
  int uid=Binder.getCallingUid();
  if(uid==android.os.Process.myUid())return;
  if(context==null||uid<10000||Build.VERSION.SDK_INT<28)throw new SecurityException("Untrusted status caller");
  long token=Binder.clearCallingIdentity();
  try{
   PackageManager pm=context.getPackageManager();String[] names=pm.getPackagesForUid(uid);
   if(names==null||names.length!=1||!COVER.equals(names[0]))throw new SecurityException("Ambiguous status caller");
   PackageInfo info=pm.getPackageInfo(COVER,PackageManager.GET_SIGNING_CERTIFICATES);
   if(info.applicationInfo==null||info.applicationInfo.uid!=uid||!info.applicationInfo.enabled||info.signingInfo==null||info.signingInfo.hasMultipleSigners())throw new SecurityException("Status caller unavailable");
   Signature[] signers=info.signingInfo.getApkContentsSigners();
   if(signers==null||signers.length!=1||!COVER_SHA256.equals(digest(signers[0].toByteArray())))throw new SecurityException("Unapproved current signer");
  }catch(PackageManager.NameNotFoundException absent){throw new SecurityException("Status caller absent");}
  finally{Binder.restoreCallingIdentity(token);}
 }
 static String digest(byte[] bytes){
  try{StringBuilder result=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(bytes))result.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return result.toString();}
  catch(Exception unavailable){throw new SecurityException("Signer unavailable");}
 }
}
