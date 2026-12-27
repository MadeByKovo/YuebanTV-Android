package local.yueban.independent;

import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class FamilyMode262Test {
    private final Context context=RuntimeEnvironment.getApplication();
    private final FamilyMode mode=new FamilyMode(context);
    private final AppCatalog.Entry first=entry("fixture.one"),second=entry("fixture.two");
    private final List<AppCatalog.Entry> apps=Arrays.asList(first,second);
    private AppCatalog.Entry entry(String pkg){
        return new AppCatalog.Entry(new ComponentName(pkg,pkg+".Main"),"同名应用",null,null);
    }
    private Set<String> ids(String... values){return new LinkedHashSet<>(Arrays.asList(values));}
    private SharedPreferences prefs(String name){return context.getSharedPreferences(name,0);}

    @Test public void defaultOffAndNoEmptyActivation(){
        assertFalse(mode.enabled());
        assertTrue(mode.selected(apps).isEmpty());
        assertFalse(mode.activate(apps,ids("missing/.Launcher"),true));
        assertFalse(mode.larger());
        assertTrue(prefs("tv_family_mode").getAll().isEmpty());
    }

    @Test public void preservesSelectionOrderAndSizeAcrossExitWithoutWritingNormalProfile(){
        Map<String,Map<String,?>> snapshots=new HashMap<>();
        for(String name:new String[]{"home","home_navigation","poster_tv_desktop","home_appearance","screen_adaptation"}){
            prefs(name).edit().putString("identity",name).apply();
        }
        new TvDesktop(context).lock(Arrays.asList(first.id(),second.id()));
        new HomeStore(context).recordLaunch(first.id());
        prefs("screen_adaptation").edit().putInt("ui_scale",115).apply();
        prefs("home_navigation").edit().putString("startup","games").apply();
        for(String name:new String[]{"home","home_navigation","poster_tv_desktop","home_appearance","screen_adaptation"})
            snapshots.put(name,prefs(name).getAll());
        assertTrue(mode.activate(apps,ids(second.id(),first.id(),second.id()),true));
        FamilyMode reopened=new FamilyMode(context);
        assertTrue(reopened.enabled());
        assertTrue(reopened.larger());
        assertEquals(Arrays.asList(second,first),reopened.selected(apps));
        reopened.exit();
        assertFalse(mode.enabled());
        assertEquals(Arrays.asList(second,first),mode.selected(apps));
        assertTrue(mode.larger());
        for(String name:snapshots.keySet())assertEquals(name,snapshots.get(name),prefs(name).getAll());
    }

    @Test public void hiddenMissingAndSelfCannotBeLaunchedFromSavedIds(){
        AppCatalog.Entry self=entry(context.getPackageName());
        assertTrue(mode.activate(Arrays.asList(self,first,second),ids(self.id(),first.id(),second.id()),false));
        assertEquals(apps,mode.selected(Arrays.asList(self,first,second)));
        new TvDesktop(context).hide(first.id(),true);
        assertEquals(Collections.singletonList(second),mode.selected(apps));
        assertTrue(mode.selected(Collections.singletonList(first)).isEmpty());
        assertFalse(mode.activate(apps,ids(first.id()),true));
        assertFalse(mode.larger());
        assertEquals(Collections.singletonList(second),mode.selected(apps));
        new TvDesktop(context).hide(first.id(),false);
        assertEquals(apps,mode.selected(apps));
    }

    @Test public void damagedSettingsDoNotChooseAnUnrequestedApp(){
        SharedPreferences profile=prefs("tv_family_mode");
        profile.edit().putString("enabled","true").putString("apps","[").putInt("larger",1).apply();
        assertFalse(mode.enabled());
        assertFalse(mode.larger());
        assertTrue(mode.selected(apps).isEmpty());
        profile.edit().putString("apps","[null,42,\"x\"]").apply();
        assertTrue(mode.selected(apps).isEmpty());
    }
}
