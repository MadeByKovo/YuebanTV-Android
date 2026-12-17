package local.yueban.independent;
import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.Drawable;
import java.text.Collator;
import java.util.*;
final class AppCatalog  {
    static final class Entry  {
        final ComponentName component;
        final String title;
        final Drawable icon;
        final Drawable banner;
        final Drawable cardIcon;
        final int category;
        private final String artworkKey;
        Entry(ComponentName c,String t,Drawable d,Drawable b) {
            this(c,t,d,b,d);
        }
        Entry(ComponentName c,String t,Drawable d,Drawable b,Drawable cardIcon) {
            this(c,t,d,b,cardIcon,ApplicationInfo.CATEGORY_UNDEFINED);
        }
        Entry(ComponentName c,String t,Drawable d,Drawable b,Drawable cardIcon,int category) {
            this(c,t,d,b,cardIcon,category,null);
        }
        private Entry(ComponentName c,String t,Drawable d,Drawable b,Drawable cardIcon,int category,String artworkKey) {
            this.artworkKey=artworkKey;
            this.cardIcon=cardIcon;
            this.category=category;
            component=c;
            title=t;
            icon=d;banner=b;
        }
        String id() {
            return component.flattenToString();
        }
    }
    static boolean protectedBaseline(CharSequence packageName) {
        return NavigationPreferences.hiddenCompanion(packageName) || BuildConfig.COEXIST_TEST && "local.yueban.phone".contentEquals(
                packageName == null ? "" : packageName);
    }

    static List<Entry> read(Context c) {
        return scan(c, true, Collections.emptyList());
    }

    // Remote settings use only the same sorted IDs and labels, never any artwork.
    static List<Entry> labels(Context c) {
        return scan(c, false, Collections.emptyList());
    }

    static List<Entry> scan(Context c, boolean artwork, List<Entry> previous) {
        PackageManager pm=c.getPackageManager();
        Map<ComponentName,Entry> reusable=new HashMap<>();
        if (artwork) for (Entry entry:previous) reusable.put(entry.component,entry);
        Map<String,Entry> found=new LinkedHashMap<>();
        for(String category:new String[] {
            Intent.CATEGORY_LAUNCHER,Intent.CATEGORY_LEANBACK_LAUNCHER
        }
        ) {
            for(ResolveInfo r:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0)) {
                ActivityInfo a=r.activityInfo;
                if (!a.exported || a.packageName.equals(c.getPackageName())
                        || protectedBaseline(a.packageName)) continue;
                ComponentName name=new ComponentName(a.packageName,a.name);
                Entry existing = found.get(a.packageName);
                if (!artwork) {
                    if (existing == null) found.put(a.packageName, new Entry(name,
                            r.loadLabel(pm).toString(), null, null, null, a.applicationInfo.category));
                    continue;
                }
                if (existing == null) {
                    String label = r.loadLabel(pm).toString();
                    String key = a.applicationInfo.sourceDir + "|" + a.getIconResource() + "|" + r.icon
                            + "|" + r.resolvePackageName + "|" + a.banner + "|" + a.applicationInfo.banner;
                    Entry cached = reusable.get(name);
                    if (cached != null && key.equals(cached.artworkKey) && cached.title.equals(label)
                            && cached.category == a.applicationInfo.category) {
                        found.put(a.packageName, cached);
                        continue;
                    }
                    Drawable banner = a.loadBanner(pm);
                    Drawable icon;
                    int resource = a.getIconResource();
                    Drawable original = null;
                    if (resource != 0) {
                        try {
                            original = pm.getResourcesForApplication(a.applicationInfo)
                                    .getDrawableForDensity(resource, android.util.DisplayMetrics.DENSITY_XXXHIGH, null);
                        } catch (PackageManager.NameNotFoundException | android.content.res.Resources.NotFoundException ignored) {
                            // The package may have changed since the activity query.
                        }
                    }
                    icon = original != null && r.resolvePackageName == null && r.icon == 0
                            ? original : r.loadIcon(pm);
                    found.put(a.packageName,new Entry(name,label,icon,banner,
                            original != null ? original : icon,a.applicationInfo.category,key));
                } else if (existing.banner == null ||
                        (Intent.CATEGORY_LEANBACK_LAUNCHER.equals(category) && a.banner != 0)) {
                    // Do not cache a merged banner as the primary activity's own artwork.
                    Drawable banner = a.loadBanner(pm);
                    if (banner != null) found.put(a.packageName,new Entry(existing.component,existing.title,
                            existing.icon,banner,existing.cardIcon,existing.category));
                }
            }
        }
        List<Entry> list=new ArrayList<>(found.values());
        Collator collator=Collator.getInstance(Locale.CHINA);
        list.sort((a,b)->collator.compare(a.title,b.title));
        return list;
    }
}
