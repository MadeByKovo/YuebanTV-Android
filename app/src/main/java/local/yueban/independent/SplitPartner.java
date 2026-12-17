package local.yueban.independent;
import android.content.*;
final class SplitPartner {
 static final String DEFAULT_PACKAGE="com.phoenix.read";
 static String packageName(Context c){String p=c.getSharedPreferences("split",0).getString("partner_package",DEFAULT_PACKAGE);return p==null||p.isEmpty()||p.equals(c.getPackageName())?DEFAULT_PACKAGE:p;}
 static String label(Context c){try{return c.getPackageManager().getApplicationLabel(c.getPackageManager().getApplicationInfo(packageName(c),0)).toString();}catch(Exception e){return packageName(c).equals(DEFAULT_PACKAGE)?"红果短剧":"所选应用（未安装）";}}
 static void select(Context c,String pkg){if(pkg==null||pkg.isEmpty()||pkg.equals(c.getPackageName()))throw new IllegalArgumentException("Invalid partner");c.getSharedPreferences("split",0).edit().putString("partner_package",pkg).apply();}
}
