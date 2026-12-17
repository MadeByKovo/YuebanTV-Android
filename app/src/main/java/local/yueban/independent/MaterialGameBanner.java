package local.yueban.independent;

import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Some games declare the engine splash as their TV banner. Promote only identifiable artwork. */
final class MaterialGameBanner {
    private MaterialGameBanner(){}

    static Drawable from(Context context, AppCatalog.Entry app){
        String packageName=app.component.getPackageName();
        if(app.banner==null || reviewedDigest(packageName)==null)return null;
        PackageManager pm=context.getPackageManager();
        try{
            ActivityInfo activity=pm.getActivityInfo(app.component,0);
            int id=activity.banner!=0?activity.banner:activity.applicationInfo.banner;
            if(id==0)return null;
            Resources res=pm.getResourcesForApplication(activity.applicationInfo);
            // Check the same declared resource that we display, including its current density variant.
            try(InputStream bytes=res.openRawResource(id)){
                if(!reviewed(packageName,bytes))return null;
            }
            return res.getDrawable(id,null);
        }catch(PackageManager.NameNotFoundException|Resources.NotFoundException|IOException|SecurityException unavailable){
            return null;
        }
    }

    static boolean reviewed(String packageName,InputStream bytes) throws IOException{
        if(reviewedDigest(packageName)==null)return false;
        try{
            MessageDigest sha=MessageDigest.getInstance("SHA-256");
            byte[] buffer=new byte[8192];
            int read;
            while((read=bytes.read(buffer))!=-1)sha.update(buffer,0,read);
            return matches(packageName,sha.digest());
        }catch(NoSuchAlgorithmException unavailable){
            throw new IllegalStateException(unavailable);
        }
    }

    static boolean matches(String packageName,byte[] digest){
        String expected=reviewedDigest(packageName);
        return expected!=null && expected.equals(Base64.encodeToString(digest,Base64.NO_WRAP));
    }

    // Fingerprints of the installed apps' own title banners visually reviewed on SM-F731N.
    // Banners and icons are loaded from installed resources and are never copied into the APK.
    private static String reviewedDigest(String pkg){
        switch(pkg){
            case "com.swordfish.lemuroid":return "K+ivZoVaaNzLeLRtCjaQ4wC7ad97PaePiqkgM1XGVtI=";
            case "dev.eden.eden_emulator":return "If2gCOFt0itfXtAymY+CvFOtfv/v3brkKk4CTb8ux4c=";
            default:return null;
        }
    }
}
