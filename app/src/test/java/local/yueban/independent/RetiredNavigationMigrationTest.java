package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class RetiredNavigationMigrationTest {
    private Context context;
    private SharedPreferences preferences;

    @Before public void setUp() {
        context = RuntimeEnvironment.getApplication();
        preferences = context.getSharedPreferences(NavigationPreferences.STORE, Context.MODE_PRIVATE);
    }

    private void seedNavigation(String pages, String startup) {
        preferences.edit().putString("pages", pages).putString("startup", startup).commit();
    }

    @Test public void upgradeDropsOnlyRetiredPageAndKeepsExplicitOrder() {
        seedNavigation("classic,streaming,home,library", "library");
        preferences.edit().putString("unrelated", "preserve").commit();
        NavigationPreferences nav = new NavigationPreferences(context);
        assertEquals(Arrays.asList("home", "library"), nav.pages());
        assertFalse(nav.options().contains("classic"));
        assertEquals("library", nav.startup());
        assertEquals("classic,home,library", preferences.getString("pages", null));
        assertEquals("preserve", preferences.getString("unrelated", null));
        assertEquals(nav.pages(), new NavigationPreferences(context).pages());
        assertTrue(NavigationPreferences.isRetiredPage("streaming"));
        assertFalse(NavigationPreferences.PAGE_IDS.contains("streaming"));
    }

    @Test public void invalidStartupUsesHomeThenFirstRemainingThenEmptyHome() {
        seedNavigation("classic,streaming,home", "streaming");
        assertEquals("home", new NavigationPreferences(context).startup());
        seedNavigation("library,streaming,games", "streaming");
        assertEquals("library", new NavigationPreferences(context).startup());
        seedNavigation("streaming", "streaming");
        NavigationPreferences nav = new NavigationPreferences(context);
        assertEquals(Arrays.asList("home"), nav.pages());
        assertEquals("home", nav.startup());
        assertEquals("home", preferences.getString("startup", null));
    }

    private JSONObject save(PhoneSetupConfig config, String startup, String... items) throws Exception {
        JSONObject value = new JSONObject().put("pages", new JSONArray(Arrays.asList(items)))
                .put("startup", startup).put("style", "apple").put("reduceMotion", true);
        config.handle("home", value);
        return config.handle("state", new JSONObject());
    }

    @Config(shadows=VisiblePosterDesktop.class)
    @Test public void remoteMigratesOldPageChoicesAndRejectsUnrelatedInvalidUpdates() throws Exception {
        PhoneSetupConfig config = new PhoneSetupConfig(context);
        JSONObject state = save(config, "streaming", "games", "streaming", "library");
        assertEquals("games", state.getString("startup"));
        assertEquals("[\"games\",\"library\"]", state.getJSONArray("pages").toString());
        JSONArray options = state.getJSONArray("pageOptions");
        for (int i = 0; i < options.length(); i++) {
            assertNotEquals("streaming", options.getJSONObject(i).getString("id"));
        }
        JSONObject hidden = save(config, "classic", "streaming", "classic");
        assertEquals("games", hidden.getString("startup"));
        assertEquals(state.getJSONArray("pages").toString(), hidden.getJSONArray("pages").toString());
        assertFalse(hidden.getJSONArray("pageOptions").toString().contains("classic"));
        assertEquals("home", save(config, "streaming", "streaming").getString("startup"));
        assertThrows(PhoneSetupConfig.InputError.class, () -> save(config, "unknown", "home", "unknown"));
        assertThrows(PhoneSetupConfig.InputError.class, () -> save(config, "games", "games", "games"));
        assertEquals("home", new NavigationPreferences(context).startup());
    }

    @Config(shadows=VisiblePosterDesktop.class)
    @Test public void bothDesktopStylesDiscardRetiredFocusOnAnOtherwiseValidPage() {
        for (boolean apple : new boolean[]{false, true}) {
            AppleTvStyle.select(context, apple);
            Bundle old = new Bundle();
            old.putString("page", "home");
            old.putString("focus", "nav:streaming");
            old.putBoolean("drawerOpen", true);
            old.putBoolean("drawerFromOverview", true);
            ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class);
            try {
                controller.create(old);
                Bundle current = new Bundle();
                controller.get().onSaveInstanceState(current);
                assertEquals("home", current.getString("page"));
                assertNotEquals("nav:streaming", current.getString("focus"));
                assertNull(controller.get().getWindow().getDecorView().findViewWithTag("nav:streaming"));
                assertEquals(apple,current.getBoolean("drawerOpen"));
                assertEquals(apple,controller.get().getWindow().getDecorView().findViewWithTag("drawer:sheet")!=null);
                assertNull(controller.get().getWindow().getDecorView().findViewWithTag("apps:open"));
                assertNotNull(controller.get().getWindow().getDecorView().findViewWithTag(apple?"nav:home":"material:nav-home"));
            } finally {
                controller.destroy();
            }
        }
    }

    @Test public void restoredActivityAndRemoteIntentCannotReopenRetiredPage() {
        AppleTvStyle.choose(context,AppleTvStyle.CLASSIC);
        seedNavigation("streaming,library", "streaming");
        Bundle old = new Bundle();
        old.putString("page", "streaming");
        old.putString("focus", "stream:start");
        old.putStringArrayList("history", new ArrayList<>(Arrays.asList("streaming", "home")));
        Intent intent = new Intent(context, HomeActivity.class).putExtra("remote_action", "streaming");
        ActivityController<HomeActivity> controller = Robolectric.buildActivity(HomeActivity.class, intent);
        try {
            controller.create(old);
            Bundle now = new Bundle();
            controller.get().onSaveInstanceState(now);
            assertEquals("home", now.getString("page"));
            MaterialHome desktop=controller.get().getWindow().getDecorView().findViewWithTag("material:container");
            assertEquals("library",desktop.position.section);
            // The rail already lives on home. A second home entry would add a phantom Back step.
            assertEquals(java.util.Collections.emptyList(), now.getStringArrayList("history"));
            assertNull(controller.get().getWindow().getDecorView().findViewWithTag("material:nav-streaming"));
            assertNotEquals("stream:start", now.getString("focus"));
            assertNull(controller.get().getWindow().getDecorView().findViewWithTag("nav:streaming"));
        } finally {
            controller.destroy();
        }
    }
}
