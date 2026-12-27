package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import java.util.ArrayList;
import java.util.Collections;
import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import org.robolectric.shadows.ShadowAlertDialog;
import android.content.pm.ActivityInfo;
import android.os.Looper;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.View;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/** Real Activity/view navigation under simulated configuration and lifecycle events. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi",shadows={TvNavigationRecoveryTest.WindowFocusShadow.class,VisiblePosterDesktop.class})
@LooperMode(LooperMode.Mode.PAUSED)
public class TvNavigationRecoveryTest {
 @Implements(Activity.class)
 public static class WindowFocusShadow extends org.robolectric.shadows.ShadowActivity {
  @RealObject private Activity activity;
  @Implementation protected View getCurrentFocus(){return activity.getWindow().getDecorView().findFocus();}
 }
 private ActivityController<? extends HomeActivity> controller;
 private HomeActivity activity;
 private Object field(String name)throws Exception{Field f=HomeActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
 private void call(String name,Class<?>[] types,Object...args)throws Exception{Method m=HomeActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(activity,args);}
 private void settle()throws Exception{
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  ((ExecutorService)field("worker")).submit(()->{}).get(5,TimeUnit.SECONDS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  View decor=activity.getWindow().getDecorView();int w=activity.getResources().getConfiguration().screenWidthDp,h=activity.getResources().getConfiguration().screenHeightDp;
  // Android View.measure takes pixels, including on high-density phone displays.
  float density=activity.getResources().getDisplayMetrics().density;
  w=Math.round(w*density);h=Math.round(h*density);
  decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));decor.layout(0,0,w,h);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 private View tag(String tag){return activity.getWindow().getDecorView().findViewWithTag(tag);}
 private void focus(String tag){assertNotNull(tag(tag));assertTrue(tag(tag).requestFocusFromTouch());assertEquals(tag,activity.getCurrentFocus().getTag());}
 private String focused(){assertNotNull(activity.getCurrentFocus());return String.valueOf(activity.getCurrentFocus().getTag());}
 public static class CompactHome extends HomeActivity {
  @Override public boolean isInMultiWindowMode(){return true;}
 }
 private void compactDock()throws Exception{
  controller.pause().stop().destroy();
  AppleTvStyle.select(RuntimeEnvironment.getApplication(),false);
  controller=Robolectric.buildActivity(CompactHome.class).setup().visible().windowFocusChanged(true);
  activity=controller.get();settle();call("topPage",new Class[]{String.class},"library");settle();
 }
 @Before public void start()throws Exception{
  AppleTvStyle.select(RuntimeEnvironment.getApplication(),true);
  controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);activity=controller.get();settle();
  call("topPage",new Class[]{String.class},"library");settle();
 }
 @After public void close(){if(controller!=null)controller.pause().stop().destroy();Shadows.shadowOf(Looper.getMainLooper()).idle();}
 private void seedSavedVideo() throws Exception {
  org.json.JSONObject movie = new org.json.JSONObject().put("kind", "movie")
    .put("id", "local:fixture").put("title", "本地视频");
  new LocalMediaStore(activity).commit(null, null, new org.json.JSONArray().put(movie), new org.json.JSONObject());
  PosterMediaSection media = (PosterMediaSection) org.robolectric.util.ReflectionHelpers.callInstanceMethod(activity, "posterMedia");
  ExecutorService catalog = org.robolectric.util.ReflectionHelpers.getField(media, "catalogWorker");
  catalog.submit(() -> {}).get(5, TimeUnit.SECONDS);
  settle();
 }
 // The expected channels come from the build switches, independently of router decisions.
 private boolean hiddenByBuild(String id) {
  return ("classic".equals(id) && !NavigationPreferences.CLASSIC_GAMES_ENABLED)
    || ("poster_media".equals(id) && !PosterMediaSection.ENABLED);
 }
 private void assertHiddenChannel(String id) throws Exception {
  String origin=(String)field("page");
  assertFalse(origin.equals(id));
  focus("nav:"+origin);
  assertNull(tag("nav:"+id));
  assertTrue(NavigationPreferences.isRetiredPage(id));
  assertTrue(NavigationPreferences.isRetiredFocus("nav:"+id));
  route(id);
  assertEquals(origin,field("page"));
  assertEquals("nav:"+origin,focused());
  assertNull(tag("nav:"+id));
 }

 @Test public void mediaNavigationIsPosterOnlyAndBackRestoresItsSource()throws Exception{
  seedSavedVideo();
  AppleTvStyle.select(activity,true);
  call("render",new Class[]{});settle();
  if (PosterMediaSection.ENABLED) {
   View tab=tag("nav:poster_media");assertNotNull(tab);
   assertEquals("影音",tab.getContentDescription());

   android.view.ViewGroup bar=(android.view.ViewGroup)tab.getParent();
   int index=bar.indexOfChild(tab);
   assertEquals(NavigationPreferences.CLASSIC_GAMES_ENABLED?"nav:classic":"nav:games",bar.getChildAt(index-1).getTag());
   assertEquals("nav:library",bar.getChildAt(index+1).getTag());
   tab.performClick();settle();
   assertNull(tag("media:link:continue"));
   focus("media:link:recent");tag("media:link:recent").performClick();settle();
   assertEquals("poster_media:recent",field("page"));
   activity.onBackPressed();settle();assertEquals("media:link:recent",focused());
  } else {
   assertHiddenChannel("poster_media");
   assertHiddenChannel("poster_media:recent");
   assertNull(tag("media:link:recent"));
  }
  AppleTvStyle.select(activity,false);
  call("render",new Class[]{});settle();assertNull(tag("nav:poster_media"));
 }
 @Test @Config(sdk=33)
 public void posterMediaTopBarMatchesBrowseTabsOnHdmi() throws Exception {
  seedSavedVideo();
  AppleTvStyle.select(activity, true);
  int output = org.robolectric.shadows.ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi", 2);
  Display display = activity.getSystemService(DisplayManager.class).getDisplay(output);
  Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
  Shadows.shadowOf(display).setName("HDMI");
  Shadows.shadowOf(display).setState(Display.STATE_ON);
  try {
   route("games");
   assertEquals(Boolean.TRUE, field("renderedMonitor"));
   int expectedPadding = tag("topNavigationBar").getPaddingLeft();
   assertTrue(expectedPadding > 0);
   int[] expectedLocation = new int[2];
   tag("nav:games").getLocationInWindow(expectedLocation);

   for (String destination : new String[]{"classic", "library", "poster_media"}) {
    if (hiddenByBuild(destination)) {
     assertHiddenChannel(destination);
     assertHdmiTopBarPosition((String)field("page"), expectedPadding, expectedLocation);
     continue;
    }
    route(destination);
    assertHdmiTopBarPosition(destination, expectedPadding, expectedLocation);
   }
  if (PosterMediaSection.ENABLED) {
    assertTrue(tag("media:link:recent").performClick());
    settle();
    assertEquals("poster_media:recent", field("page"));
    assertHdmiTopBarPosition("poster_media:recent", expectedPadding, expectedLocation);
  } else {
   assertNull(tag("media:link:recent"));
   assertEquals("library",field("page"));
  }
  } finally {
   org.robolectric.shadows.ShadowDisplayManager.removeDisplay(output);
  }
 }

 @Test @Config(sdk=33,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void gameAndClassicConfigurationCanBeOpenedFromTheirHomePages() throws Exception {
  AppleTvStyle.select(activity, true);
  int output = org.robolectric.shadows.ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi", 2);
  Display display = activity.getSystemService(DisplayManager.class).getDisplay(output);
  Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
  Shadows.shadowOf(display).setName("HDMI");
  Shadows.shadowOf(display).setState(Display.STATE_ON);
  try {
   route("games");
   assertEquals(Boolean.TRUE, field("renderedMonitor"));
   assertEquals("添加配置", ((android.widget.TextView) tag("game:options")).getText().toString());
   activity.getSharedPreferences("game_library", 0).edit()
      .putString("uri:odyssey", "content://test.files/tree/games/document/games%2FOdyssey.xci").commit();
   if (NavigationPreferences.CLASSIC_GAMES_ENABLED) {
    route("classic");
    assertTrue(tag("classic:add-configuration").performClick());
    assertSharedGamePanel();
   } else {
    assertHiddenChannel("classic");
    route("home");
   }
   route("games");
   assertTrue(tag("game:configuration").getGlobalVisibleRect(new android.graphics.Rect()));
   focus("game:card:odyssey");
   dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_RIGHT);
   assertEquals("game:options",focused());
   dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_RIGHT);
   assertEquals("game:configuration",focused());
   dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_CENTER);
   settle();
   android.app.Dialog panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
   assertNotNull(panel);
   assertTrue(panel.isShowing());
   for(String label:Arrays.asList("游戏管理","管理 Eden · Switch","管理 RetroArch · FC / SFC / MD")){
    ArrayList<View> matches=new ArrayList<>();
    panel.getWindow().getDecorView().findViewsWithText(matches,label,View.FIND_VIEWS_WITH_TEXT);
    assertEquals(label,1,matches.size());
   }
   panel.dismiss();settle();
   assertEquals("game:configuration",focused());
  } finally {
   org.robolectric.shadows.ShadowDisplayManager.removeDisplay(output);
  }
 }

 @Test @Config(sdk=33)
 public void immersiveEmptyLibrariesUseOneConfigurationActionAndReleaseTheBackdrop() throws Exception {
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(true);
  for (String[] page : new String[][]{{"games", "game:options"}, {"classic", "classic:add-configuration"}}) {
   if (hiddenByBuild(page[0])) {
    assertHiddenChannel(page[0]);
    assertNull(tag(page[1]));
    continue;
   }
   route(page[0]);
   android.widget.FrameLayout slot = activity.immersiveBackdrop();
   assertNotNull(slot);
   boolean list="games".equals(page[0]);
   assertEquals(list?0:1, slot.getChildCount());
   List<List<View>> rows = org.robolectric.util.ReflectionHelpers.getField(activity, "focusRows");
   List<View> contentActions = new ArrayList<>();
   for (List<View> row : rows.subList(1, rows.size())) {
    for (View control : row) if (control.isShown() && control.isFocusable()) contentActions.add(control);
   }
   if (list) {
    assertEquals(Arrays.asList(tag("game:category:all"),tag("game:category:recent"),
        tag("game:category:favorites"),tag("game:category:source"),
        tag("game:options"),tag("game:view")),contentActions);
    assertNull(tag("game:search"));
    assertNull(tag("game:configuration"));
    assertFalse(tag("game:play").isShown());
   } else {
    assertEquals(Collections.singletonList(tag(page[1])), contentActions);
   }
   assertEquals("添加配置", ((android.widget.TextView) tag(page[1])).getText().toString());
   route("home");
   assertNull(activity.immersiveBackdrop());
   assertEquals(0, slot.getChildCount());
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void immersiveStageTracksClassicSelectionAndDetachesForCollections() throws Exception {
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(true);
  String firstId = "local:cover-a", secondId = "local:missing-b", tallerId = "local:full-frame-e";
  org.json.JSONArray catalog = new org.json.JSONArray()
    .put(new org.json.JSONObject().put("platform","FC").put("title","A").put("image",firstId))
    .put(new org.json.JSONObject().put("platform","FC").put("title","B").put("image",secondId));
  for (String name : Arrays.asList("C", "D", "E")) {
   String id = name.equals("E") ? tallerId : "local:spacer-" + name;
   catalog.put(new org.json.JSONObject().put("platform","FC").put("title",name).put("image",id));
  }
  ClassicGamesSection classic = new ClassicGamesSection(activity);
  classic.loadCatalog(activity.getAssets(), catalog);
  // Use the production cache delivery path with a known native-pixel fixture.
  android.graphics.Bitmap art = android.graphics.Bitmap.createBitmap(64, 32, android.graphics.Bitmap.Config.ARGB_8888);
  art.eraseColor(android.graphics.Color.RED);
  for (int y = 0; y < art.getHeight(); y++) art.setPixel(31, y, Color.GREEN);
  android.util.LruCache<String,android.graphics.Bitmap> cache = org.robolectric.util.ReflectionHelpers.getField(classic, "art");
  cache.put(firstId, art);
  Bitmap taller = Bitmap.createBitmap(320, 224, Bitmap.Config.ARGB_8888);
  taller.eraseColor(Color.GREEN);
  taller.setPixel(0, 0, Color.RED);
  taller.setPixel(319, 223, Color.BLUE);
  cache.put(tallerId, taller);
  org.robolectric.util.ReflectionHelpers.setField(activity, "classicGames", classic);
  android.widget.FrameLayout slot;
  if (NavigationPreferences.CLASSIC_GAMES_ENABLED) {
   route("classic");
   slot = activity.immersiveBackdrop();
   assertEquals(1, slot.getChildCount());
   AmbientImmersive stage = immersiveAncestor(tag("classic:poster:play"));
   focus("classic:poster:card:" + firstId);
   assertEquals(firstId, stage.artwork.getTag());
   assertClassicIntegerScale(stage.artwork, art.getWidth(), art.getHeight());
   focus("classic:poster:card:" + secondId);
   assertEquals(secondId, stage.artwork.getTag());
   assertEquals(0, coloredArtworkPixels(stage.artwork));
   assertEquals("Missing classic artwork must expose the underlying wallpaper", 0, coloredArtworkPixels(slot));
   assertEquals(1, slot.getChildCount());
   for (String opener : Arrays.asList("classic:poster:all", "classic:poster:favorites", "classic:poster:recent")) {
    focus(opener);
    assertTrue(tag(opener).performClick());
    settle();
    assertNotNull(tag("classic:poster:results"));
    assertEquals(0, slot.getChildCount());
    activity.onBackPressed();
    settle();
    assertEquals(opener, focused());
    assertEquals(1, slot.getChildCount());
   }
  } else {
   route("games");
   assertHiddenChannel("classic");
   assertNull(tag("classic:poster:play"));
   slot=activity.immersiveBackdrop();
   route("home");
  }

  activity.getSharedPreferences("game_library", 0).edit()
    .putString("discovered", "[{\"id\":\"local-demo\",\"title\":\"A\",\"platform\":\"PSP\"}]")
    .putString("uri:local-demo", "content://test.files/A.iso").commit();
  route("games");
  assertEquals(0, slot.getChildCount());
  android.widget.FrameLayout gamesSlot = activity.immersiveBackdrop();
  assertEquals(0,gamesSlot.getChildCount());
  assertNotNull(tag("game:hero"));
  focus("game:card:local-demo");
  assertNotNull(tag("game:configuration"));
  assertBlankPreview(immersiveAncestor(tag("game:play")).artwork);
  assertEquals(0,coloredArtworkPixels(gamesSlot));
  route("home");
  assertEquals(0, gamesSlot.getChildCount());
  assertNull(activity.immersiveBackdrop());

  if (NavigationPreferences.CLASSIC_GAMES_ENABLED) {
   new HomeStore(activity).reduceMotion(false);
   route("classic");
   String cardTag = "classic:poster:card:" + tallerId;
   focus(cardTag);
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS);
   assertClassicHeroClearsControlsAndFocusedShelf(immersiveAncestor(tag("classic:poster:play")).artwork, tag(cardTag));
  } else {
   assertHiddenChannel("classic");
  }
 }

 private void assertClassicHeroClearsControlsAndFocusedShelf(View artwork, View card) {
  Bitmap frame = drawOver(artwork, Color.TRANSPARENT);
  Rect bounds = new Rect();
  try {
   int[] line = new int[frame.getWidth()];
   for (int y = 0; y < frame.getHeight(); y++) {
    frame.getPixels(line, 0, line.length, 0, y, line.length, 1);
    for (int x = 0; x < line.length; x++) {
     if (Color.alpha(line[x]) != 0) bounds.union(x, y, x + 1, y + 1);
    }
   }
   assertTrue("Measure the enlarged 320x224 source", bounds.width() > 320 && bounds.height() > 224);
   assertEquals(320d / 224, bounds.width() / (double) bounds.height(), .007);
   assertEquals("Top-left source corner must survive", Color.RED, frame.getPixel(bounds.left, bounds.top));
   assertEquals("Bottom-right source corner must survive", Color.BLUE, frame.getPixel(bounds.right - 1, bounds.bottom - 1));
  } finally {
   frame.recycle();
  }
  int[] origin = new int[2];
  artwork.getLocationInWindow(origin);
  bounds.offset(origin[0], origin[1]);
  Rect control = new Rect();
  for (String id : Arrays.asList("platform:FC", "platform:SFC", "platform:MD", "search", "add-configuration")) {
   assertTrue(tag("classic:poster:" + id).getGlobalVisibleRect(control));
   assertTrue("Hero " + bounds + " overlaps toolbar " + id + " " + control, bounds.top >= control.bottom);
  }
  Rect focusedCard = new Rect();
  assertTrue(card.getGlobalVisibleRect(focusedCard));
  assertTrue("Measure the actual enlarged card", card.getScaleY() > 1);
  assertTrue("Fixture must place the selected card beneath the hero", bounds.left < focusedCard.right && focusedCard.left < bounds.right);
  assertTrue("Hero " + bounds + " overlaps focused card " + focusedCard, bounds.bottom <= focusedCard.top);
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void wideGameArtKeepsItsColorAndRejectsLateImagesWhenFocusChanges() throws Exception {
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(false);
  String slow = "local-old", current = "local-current", missing = "local-missing";
  org.json.JSONArray catalog = new org.json.JSONArray();
  SharedPreferences.Editor records = activity.getSharedPreferences("game_library", 0).edit();
  for (String id : Arrays.asList(slow, current, missing)) {
   catalog.put(new org.json.JSONObject().put("id", id).put("title", id).put("platform", "PSP"));
   records.putString("uri:" + id, "content://test.files/" + id + ".iso");
  }
  String slowArt = "local-" + "a".repeat(64), currentArt = "local-" + "b".repeat(64);
  records.putString("metadata:" + slow, new org.json.JSONObject().put("localArt", slowArt).toString());
  records.putString("metadata:" + current, new org.json.JSONObject().put("localArt", currentArt).toString());
  records.putString("discovered", catalog.toString()).putString("selected", missing).commit();

  int sourceColor = 0xffe56d32;
  byte[] oldPoster = widePoster(Color.BLUE), newPoster = widePoster(sourceColor);
  CountDownLatch decodingOld = new CountDownLatch(1), releaseOld = new CountDownLatch(1);
  GameImageLoader loader = new GameImageLoader("immersive-select-" + java.util.UUID.randomUUID(), key -> {
   if (key.equals(slowArt + "-hero")) {
    decodingOld.countDown();
    if (!releaseOld.await(15, TimeUnit.SECONDS)) throw new java.io.IOException("Timed out reading old test image");
   }
   return new java.io.ByteArrayInputStream(key.startsWith(slowArt) ? oldPoster : newPoster);
  });
  GameSection section = activity.gameSection();
  GameImageLoader original = org.robolectric.util.ReflectionHelpers.getField(section, "imageLoader");
  original.close();
  org.robolectric.util.ReflectionHelpers.setField(section, "imageLoader", loader);
  try {
   route("games");
   AmbientImmersive stage = immersiveAncestor(tag("game:play"));
   View slot = activity.immersiveBackdrop();
   focus("game:card:" + current);
   Future<?> firstImage = org.robolectric.util.ReflectionHelpers.getField(loader, "heroTask");
   firstImage.get(5, TimeUnit.SECONDS);
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS);
   settle();
   assertPreview(stage.artwork,sourceColor);
   assertEquals(0,coloredArtworkPixels(slot));
   focus("game:card:" + slow);
   assertTrue(decodingOld.await(5, TimeUnit.SECONDS));
   assertBlankPreview(stage.artwork);
   assertEquals("Loading must leave the wallpaper clear",0,coloredArtworkPixels(slot));
   focus("game:card:" + current);
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS);
   settle();
   assertPreview(stage.artwork,sourceColor);
   assertEquals(0,coloredArtworkPixels(slot));
   // Drain both decode threads so the delayed selection's callback has reached the UI queue.
   releaseOld.countDown();
   ExecutorService decodes = org.robolectric.util.ReflectionHelpers.getField(loader, "local");
   decodes.shutdown();
   assertTrue(decodes.awaitTermination(5, TimeUnit.SECONDS));
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS);
   assertEquals("game:card:" + current, focused());
   assertEquals(currentArt, stage.artwork.getTag());
   assertPreview(stage.artwork,sourceColor);
   assertEquals(0,coloredArtworkPixels(slot));
   focus("game:card:" + missing);
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(700, TimeUnit.MILLISECONDS);
   assertBlankPreview(stage.artwork);
   assertEquals("Clearing art must restore the wallpaper across the entire backdrop", 0, coloredArtworkPixels(slot));
  } finally {
   releaseOld.countDown();
   loader.close();
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void galleryColorsFollowTheActualSurfaceAndReleaseOnClassicBack() throws Exception {
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(true);
  String id = "local:gallery-fixture";
  ClassicGamesSection classic = new ClassicGamesSection(activity);
  classic.loadCatalog(activity.getAssets(), new org.json.JSONArray().put(
          new org.json.JSONObject().put("platform","FC").put("title","云海拾光").put("image",id)));
  org.robolectric.util.ReflectionHelpers.setField(activity,"classicGames",classic);
  activity.getSharedPreferences("game_library",0).edit()
          .putString("uri:odyssey","content://fixture/game").commit();
  for (int index = 0; index <= AmbientTokens.Palette.values().length; index++) {
   AmbientStyle.select(activity, index);

   route("home");
   for (boolean retro : NavigationPreferences.CLASSIC_GAMES_ENABLED ? new boolean[]{false,true} : new boolean[]{false}) {
    route(retro ? "classic" : "games");
    AmbientStyle style = activity.posterStyle();
    AmbientTokens.Palette p = style.palette;
    if(index==0) assertEquals(AmbientControlGlass.Adaptive.forWallpaper(activity.controlWallpaper()).ink,p.textPrimary);
    else assertSame(AmbientTokens.Palette.values()[index-1],p);
    assertTrue(style.galleryVisible());
    assertEquals(index, AmbientStyle.selection(activity));
    String play = retro ? "classic:poster:play" : "game:play";
    String card = retro ? "classic:poster:card:" + id : "game:card:odyssey";
    assertNotNull(card+" theme "+index,tag(card));
    focus(card);
    android.widget.TextView button = (android.widget.TextView) tag(play);
    assertEquals(p.textPrimary, button.getCurrentTextColor());
    if(retro) {
     assertEquals(p.textPrimary, ((android.widget.TextView) immersiveAncestor(button).content.getChildAt(1)).getCurrentTextColor());
    } else {
     android.widget.TextView name=tag(card).findViewWithTag("game:name");
     assertTrue(name.isShown());
     assertEquals(p.textPrimary,name.getCurrentTextColor());
     assertEquals(p.textPrimary,((android.widget.TextView)tag("game:platform-label")).getCurrentTextColor());
    }
    android.view.ViewGroup other = (android.view.ViewGroup) tag("nav:home");
    android.widget.TextView nav = (android.widget.TextView) other.getChildAt(0);
    assertEquals(style.headerInk(), nav.getCurrentTextColor());
    if(retro) assertEquals(AmbientTokens.galleryCard(p,true),
      ((android.graphics.drawable.GradientDrawable) tag(card).getBackground()).getColor().getDefaultColor());
    if (retro) assertEquals(p.textPrimary, ((AmbientComponents.Item) tag(card)).label.getCurrentTextColor());
    focus(play);
    for (boolean pressed : new boolean[]{false,true}) {
     button.setPressed(pressed);
     int color = ((android.graphics.drawable.GradientDrawable) button.getBackground().getCurrent()).getColor().getDefaultColor();
     assertTrue(p + " button contrast", AmbientFoundationTest.contrast(button.getCurrentTextColor(), color) >= 4.5);
    }
    button.setPressed(false);
    if (retro) {
     focus("classic:poster:all");
     assertTrue(tag("classic:poster:all").performClick());
     settle();
     assertFalse(style.galleryVisible());
     assertEquals(style.browseMuted(), nav.getCurrentTextColor());
     assertFalse(activity.posterStyle().galleryVisible());
     assertNotNull(tag("classic:poster:results"));
     activity.onBackPressed();
     settle();
     // A pending catalog refresh may have rebuilt the bar. Check the displayed instance.
     AmbientStyle shown = activity.posterStyle();
     assertTrue("Visible classic shelf after Back for " + p, shown.galleryVisible());
     assertEquals(p.canvas, shown.palette.canvas);
     android.view.ViewGroup currentNav = (android.view.ViewGroup) tag("nav:home");
     assertEquals(shown.headerInk(), ((android.widget.TextView) currentNav.getChildAt(0)).getCurrentTextColor());
     assertEquals("classic:poster:all",focused());
    }
   }
  }
  for (String key : Arrays.asList("home","library","poster_media")) {
   if(hiddenByBuild(key)){assertHiddenChannel(key);continue;}
   route(key);
   assertFalse(activity.posterStyle().galleryVisible());
   assertNull(activity.immersiveBackdrop());
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void posterChannelHeadingsAndUnfocusedTabsStayAlignedAcrossThemes() throws Exception {
  AppleTvStyle.select(activity,true);
  new HomeStore(activity).reduceMotion(true);
  seedSavedVideo();
  activity.getSharedPreferences("game_library",0).edit().putString("uri:odyssey","content://fixture/game").commit();
  ClassicGamesSection classic = new ClassicGamesSection(activity);
  classic.loadCatalog(activity.getAssets(), new org.json.JSONArray().put(
      new org.json.JSONObject().put("platform","FC").put("title","云海拾光").put("image","local:channel-test")));
  org.robolectric.util.ReflectionHelpers.setField(activity,"classicGames",classic);
  String[] pages={"games","classic","poster_media","library"};
  String[] labels={"游戏","经典游戏","影音","应用"};
  int[] first=null;
  for (int appearance=0;appearance<AmbientStyle.names().length;appearance++) {
   AmbientStyle.select(activity,appearance);
   route("home");
   assertFalse(activity.posterStyle().channelVisible());
   assertNull(tag("poster:channel-title"));
   for (int i=0;i<pages.length;i++) {
    if(hiddenByBuild(pages[i])){assertHiddenChannel(pages[i]);continue;}
    String tab="nav:"+pages[i];
    assertTrue(tag(tab).performClick());
    settle();
    AmbientStyle style=activity.posterStyle();
    String context=AmbientStyle.names()[appearance]+" / "+labels[i];
    assertTrue(context,style.channelVisible());
    assertEquals(context,i<2,style.galleryVisible());
    android.widget.TextView title=(android.widget.TextView)tag("poster:channel-title");
    assertNotNull(context,title);
    assertEquals(labels[i],title.getText().toString());
    assertEquals(style.palette.textPrimary,title.getCurrentTextColor());
    int[] xy=new int[2];
    title.getLocationInWindow(xy);
    int[] geometry={xy[0],xy[1],title.getHeight(),Math.round(title.getTextSize())};
    if ("games".equals(pages[i])) {
     assertEquals(context,View.GONE,title.getVisibility());
     assertEquals(context,0,title.getHeight());
     assertTrue(tag("game:toolbar").isShown());
     assertTrue(tag("game:category:all").isShown());
    } else {
     assertTrue(context,title.isShown());
     assertTrue(context,title.getHeight()>0);
     if(first==null)first=geometry;
     assertArrayEquals(context,first,geometry);
    }
    android.view.ViewGroup other=(android.view.ViewGroup)tag("nav:home");
    android.widget.TextView text=(android.widget.TextView)other.getChildAt(0);
    focus("nav:home");
    assertEquals(context,style.palette.textPrimary,text.getCurrentTextColor());
    focus(tab);
    assertEquals(context,style.headerInk(),text.getCurrentTextColor());
    assertEquals(pages[i],field("page"));
   }
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void channelColorsFollowLateSampleWithoutLeakingAcrossSources() throws Exception {
  AppleTvStyle.select(activity,true);
  AmbientStyle.select(activity,0);
  new HomeStore(activity).reduceMotion(true);
  android.content.SharedPreferences prefs=activity.getSharedPreferences("home_scenes",0);
  Bitmap sample=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
  String previous="video:stale:0";
  for(int color:new int[]{0xffc5f4bb,0xff201130,0xfff6cc9e}){
   route("home");
   prefs.edit().putBoolean("aerial",true).putInt("video_scene",color).commit();
   route("games");
   String key=(String)field("controlWallpaperKey");
   sample.eraseColor(color);
   AmbientStyle before=activity.posterStyle();
   call("cacheControlWallpaper",new Class[]{String.class,Bitmap.class},previous,sample);
   settle();
   assertSame(before,activity.posterStyle());
   call("cacheControlWallpaper",new Class[]{String.class,Bitmap.class},key,sample);
   settle();
   AmbientControlGlass.Adaptive a=AmbientControlGlass.Adaptive.forWallpaper(activity.controlWallpaper());
   assertEquals(a.canvas,activity.posterStyle().palette.canvas);
   assertEquals(!a.light,activity.posterStyle().palette.dark);
   for(String page:new String[]{"classic","poster_media","library","games"}){
    if(hiddenByBuild(page)){assertHiddenChannel(page);continue;}
    route(page);
    AmbientStyle style=activity.posterStyle();
    assertTrue(page,style.channelVisible());
    assertEquals(a.canvas,style.palette.canvas);
    assertEquals(a.ink,style.palette.textPrimary);
    assertEquals(a.active,style.palette.focusRing);
    assertEquals(a.ink,((android.widget.TextView)tag("poster:channel-title")).getCurrentTextColor());
    posterFrame(page+"-"+Integer.toHexString(color));
   }
   sample.eraseColor(Color.RED);
   call("cacheControlWallpaper",new Class[]{String.class,Bitmap.class},key,sample);
   settle();
   assertEquals(a.canvas,activity.posterStyle().palette.canvas);
   previous=key;
  }
  sample.recycle();
  route("home");assertSame(AmbientTokens.Palette.MIDNIGHT,activity.posterStyle().palette);
  AmbientStyle.select(activity,3);route("library");
  assertSame(AmbientTokens.Palette.PORCELAIN,activity.posterStyle().palette);
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void channelSurfaceReturnsAfterMediaAndDrawerAndProtectsRightmostAppLabels() throws Exception {
  AppleTvStyle.select(activity,true);
  new HomeStore(activity).reduceMotion(true);
  seedSavedVideo();
  String[] packages=new String[12];
  for(int i=0;i<packages.length;i++)packages[i]=String.format(java.util.Locale.ROOT,"sample.channel.p%02d",i);
  changeLauncherPackage(packages[0],true,packages);
  for(AmbientTokens.Palette p:AmbientTokens.Palette.values()) {
   AmbientStyle.select(activity,p.ordinal()+1);
  if (PosterMediaSection.ENABLED) {
    route("poster_media");
    assertTrue(activity.posterStyle().channelVisible());
    focus("media:link:recent");
    assertTrue(tag("media:link:recent").performClick());
    settle();
    assertEquals("poster_media:recent",field("page"));
    assertFalse(activity.posterStyle().channelVisible());
    activity.onBackPressed();
    settle();
    assertTrue(activity.posterStyle().channelVisible());
    assertEquals("media:link:recent",focused());
  } else {
   assertHiddenChannel("poster_media");
   assertNull(tag("media:link:recent"));
  }
   route("library");
   focus("apps:open");
   assertTrue(tag("apps:open").performClick());
   settle();
   assertNotNull(tag("drawer:sheet"));
   assertTrue(activity.posterStyle().channelVisible());
   assertTrue(tag("apps:open").isShown());
   assertFalse(tag("apps:open").requestFocusFromTouch());
   assertTrue(focused().startsWith("apps:all:"));
   activity.onBackPressed();
   settle();
   assertEquals("apps:open",focused());
   assertTrue(activity.posterStyle().channelVisible());
   assertEquals(p,activity.posterStyle().palette);
   View root=(View)field("root");
   android.widget.ImageView wallpaper=(android.widget.ImageView)field("wallpaper");
   String name=packages[5];
   String id=new ComponentName(name,name+".Main").flattenToString();
   android.view.ViewGroup tile=(android.view.ViewGroup)tag("library:all:"+id);
   assertNotNull(tile);
   android.widget.TextView caption=(android.widget.TextView)tile.getChildAt(tile.getChildCount()-1);
   int color=caption.getCurrentTextColor();
   int[] xy=new int[2],origin=new int[2];
   caption.getLocationInWindow(xy);
   root.getLocationInWindow(origin);
   int x=xy[0]-origin[0]+caption.getWidth()/2,y=xy[1]-origin[1]+caption.getHeight()/2;
   assertTrue("Rightmost app label",x>root.getWidth()*3/4 && x<root.getWidth() && y>0 && y<root.getHeight());
   // Keep the label's backing material in place while sampling behind the glyphs.
   caption.setTextColor(Color.TRANSPARENT);
   for(int backdrop:new int[]{Color.BLACK,Color.WHITE}) {
    wallpaper.setImageDrawable(new android.graphics.drawable.ColorDrawable(backdrop));
    Bitmap frame=drawOver(root,backdrop);
    try {
     double ratio=AmbientFoundationTest.contrast(color,frame.getPixel(x,y));
     assertTrue(p+" right app label contrast "+ratio,ratio>=4.5);
    } finally {frame.recycle();}
   }
   caption.setTextColor(color);
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35)
 public void galleryReadingZonesPreserveWallpaperAndContrastOnBothExtremes() throws Exception {
  ArrayList<AmbientTokens.Palette> variants=new ArrayList<>(Arrays.asList(AmbientTokens.Palette.values()));
  Bitmap sample=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
  for(int color:new int[]{0xffc5f4bb,0xff201130,0xfff6cc9e,Color.WHITE,Color.BLACK}){
   sample.eraseColor(color);
   variants.add(new AmbientControlGlass.Wallpaper(sample).channelPalette);
  }
  sample.recycle();
  for (AmbientTokens.Palette p : variants) {
   AmbientStyle.select(activity,p.ordinal()+1);
   AmbientStyle s = new AmbientStyle(activity,960,540,true,p);
   View layer = new View(activity);
   layer.setBackground(s.environment());
   layer.layout(0,0,960,540);
   s.bindGallerySurface(layer);
   s.showGallery(true);
   Bitmap dark = drawOver(layer,Color.BLACK), light = drawOver(layer,Color.WHITE);
   try {
    assertNotEquals("Wallpaper is visible even without art",dark.getPixel(790,250),light.getPixel(790,250));
    for (Bitmap frame : Arrays.asList(dark,light)) {
     for (int[] point : new int[][]{{30,42},{470,43},{800,48},{900,98},{520,211},{45,270},{515,302},{918,500}}) {
      int bg=frame.getPixel(point[0],point[1]);
      int fg=point[0]==900 ? p.textPrimary : s.galleryMuted();
      double ratio=AmbientFoundationTest.contrast(fg,bg);
      assertTrue(p+" "+Integer.toHexString(p.canvas)+" at "+Arrays.toString(point)+" text "+ratio,ratio>=4.5);
      assertTrue(p+" "+Integer.toHexString(p.canvas)+" at "+Arrays.toString(point)+" focus",AmbientFoundationTest.contrast(p.focusRing,bg)>=3);
     }
    }
   } finally {
    dark.recycle();light.recycle();
   }
   s.showGallery(false);
   assertNull(layer.getForeground());
   assertEquals(255,layer.getBackground().getAlpha());
  }
 }

 private byte[] widePoster(int sourceColor) {
  Bitmap poster = Bitmap.createBitmap(960, 480, Bitmap.Config.ARGB_8888);
  try {
   poster.eraseColor(0xff17362b);
   Paint fill = new Paint();
   fill.setColor(sourceColor);
   new Canvas(poster).drawRect(48, 24, 912, 456, fill);
   java.io.ByteArrayOutputStream encoded = new java.io.ByteArrayOutputStream();
   assertTrue(poster.compress(Bitmap.CompressFormat.PNG, 100, encoded));
   return encoded.toByteArray();
  } finally {
   poster.recycle();
  }
 }

 private void assertBlankPreview(android.widget.ImageView preview){
  assertEquals(View.GONE,preview.getVisibility());
  assertTrue(preview.getDrawable() instanceof android.graphics.drawable.ColorDrawable);
  assertEquals(Color.TRANSPARENT,((android.graphics.drawable.ColorDrawable)preview.getDrawable()).getColor());
 }
 private void assertPreview(android.widget.ImageView preview,int sourceColor) {
  assertTrue(preview.isShown());
  assertSame(tag("game:hero"),preview.getParent());
  assertEquals(android.widget.ImageView.ScaleType.FIT_START,preview.getScaleType());
  int width=Math.min(preview.getWidth(),preview.getHeight()*2);
  int height=width/2;
  assertTrue(width>32 && height>16);
  for(int background:new int[]{Color.BLACK, Color.WHITE}){
   Bitmap frame=drawOver(preview,background);
   try {
    for(int y=0;y<frame.getHeight();y+=4){
     for(int x=0;x<frame.getWidth();x+=4){
      if(x>=width+2 || y>=height+2)
       assertEquals("Outside cover",background,frame.getPixel(x,y));
      else if(x>=width/5 && x<=width*4/5 && y>=height/5 && y<=height*4/5)
       assertEquals("Preview color at "+x+","+y,sourceColor,frame.getPixel(x,y));
     }
    }
   }finally{frame.recycle();}
  }
 }

 private void assertClassicIntegerScale(View artwork, int sourceWidth, int sourceHeight) {
  Bitmap frame = drawOver(artwork, Color.TRANSPARENT);
  try {
   Rect extent = new Rect();
   int stripe = 0, visible = 0;
   int[] row = new int[frame.getWidth()];
   for (int y = 0; y < frame.getHeight(); y++) {
    frame.getPixels(row, 0, row.length, 0, y, row.length, 1);
    for (int x = 0; x < row.length; x++) {
     int pixel = row[x];
     if (pixel == Color.GREEN) stripe++;
     if (pixel == Color.GREEN || pixel == Color.RED) {
      extent.union(x, y, x + 1, y + 1);
      visible++;
     }
    }
   }
   int scale = extent.width() / sourceWidth;
   int target = (int) (frame.getWidth() * .35f / sourceWidth);
   assertTrue("Classic art should approach the target width in whole pixels", scale >= target && scale <= target + 1 && scale > 1);
   assertEquals(sourceWidth * scale, extent.width());
   assertEquals(sourceHeight * scale, extent.height());
   assertEquals("Every source pixel must remain solid, without filtering or crop", extent.width() * extent.height(), visible);
   assertEquals("A one-pixel source stripe must occupy exactly one scaled column", scale * extent.height(), stripe);
  } finally {
   frame.recycle();
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void immersiveRecentGameUsesTransparentRestingSurfaceAndLegibleFocusedTitle() throws Exception {
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(true);
  String identifier = "local-recent-test", name = "本地历史游戏";
  long playedAt = 123456789L;
  String discovered = new org.json.JSONArray().put(new org.json.JSONObject()
    .put("id", identifier).put("title", name).put("platform", "PSP")).toString();
  activity.getSharedPreferences("game_library", 0).edit()
    .putString("discovered", discovered)
    .putString("uri:" + identifier, "content://test.files/tree/games/document/recent.iso")
    .putLong("played:" + identifier, playedAt).commit();
  route("games");
  focus("game:category:recent");
  dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_CENTER);settle();
  assertTrue(tag("game:category:recent").isSelected());
  assertEquals("game:category:recent",focused());
  View row=tag("game:card:"+identifier);
  assertNotNull(row);
  android.widget.TextView title=row.findViewWithTag("game:name");
  assertEquals(name,title.getText().toString());
  String stamp=new java.text.SimpleDateFormat("yyyy年M月d日  HH:mm",java.util.Locale.CHINA).format(new java.util.Date(playedAt));
  assertEquals("上次游玩   "+stamp,((android.widget.TextView)tag("game:detail")).getText().toString());
  assertFalse(row.findViewWithTag("game:cursor").isShown());
  int resting=Color.alpha(rowFill(row));
  assertTrue(resting>0 && resting<255);
  pressDown();settle();
  assertSame(row,activity.getCurrentFocus());
  assertTrue(row.findViewWithTag("game:cursor").isShown());
  int fill=rowFill(row);
  assertTrue(Color.alpha(fill)>resting);
  for(int underlay:new int[]{Color.BLACK,Color.WHITE}){
   int composite=androidx.core.graphics.ColorUtils.compositeColors(fill,underlay);
   assertTrue("Focused title must be legible",AmbientFoundationTest.contrast(title.getCurrentTextColor(),composite)>=4.5);
  }
 }
 private int rowFill(View row){
  Bitmap frame=Bitmap.createBitmap(row.getWidth(),row.getHeight(),Bitmap.Config.ARGB_8888);
  try{
   row.getBackground().setBounds(0,0,row.getWidth(),row.getHeight());
   row.getBackground().draw(new Canvas(frame));
   return frame.getPixel(row.getWidth()/2,row.getHeight()/2);
  }finally{frame.recycle();}
 }

 private AmbientImmersive immersiveAncestor(View content) {
  assertNotNull(content);
  android.view.ViewParent parent = content.getParent();
  while (parent != null && !(parent instanceof AmbientImmersive)) parent = parent.getParent();
  assertNotNull("Content must be hosted in the immersive stage", parent);
  return (AmbientImmersive) parent;
 }

 private Bitmap drawOver(View view, int underlay) {
  int width = view.getWidth(), height = view.getHeight();
  assertTrue(width > 0 && height > 0);
  Bitmap frame = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
  frame.eraseColor(underlay);
  view.draw(new Canvas(frame));
  return frame;
 }

 private int coloredArtworkPixels(View artwork) {
  Bitmap frame = drawOver(artwork, Color.TRANSPARENT);
  int width = frame.getWidth(), height = frame.getHeight();
  int[] pixels = new int[width * height];
  frame.getPixels(pixels, 0, width, 0, 0, width, height);
  frame.recycle();
  int visible = 0;
  for (int pixel : pixels) if (android.graphics.Color.alpha(pixel) > 0) visible++;
  return visible;
 }

 private void assertSharedGamePanel() {
  android.app.Dialog panel = org.robolectric.shadows.ShadowDialog.getLatestDialog();
  assertNotNull(panel);
  assertTrue(panel.isShowing());
  ArrayList<View> labels = new ArrayList<>();
  panel.getWindow().getDecorView().findViewsWithText(labels, "游戏与经典游戏配置", View.FIND_VIEWS_WITH_TEXT);
  assertEquals(1, labels.size());
  panel.dismiss();
 }

 private void assertHdmiTopBarPosition(String destination, int expectedPadding, int[] expectedLocation) {
  assertEquals(destination + " uses the HDMI top bar", expectedPadding, tag("topNavigationBar").getPaddingLeft());
  int[] location = new int[2];
  tag("nav:games").getLocationInWindow(location);
  assertArrayEquals(destination + " keeps the navigation anchor", expectedLocation, location);
 }

 private AerialWallpaper wallpaper208() throws Exception {
  AppleTvStyle.select(activity,true);
  new HomeStore(activity).reduceMotion(false);
  activity.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",true).commit();
  call("render",new Class[]{}); settle();
  assertTrue(tag("nav:home").performClick()); settle();
  AerialWallpaper original=(AerialWallpaper)field("aerial"); assertNotNull(original);
  assertTrue(tag("nav:games").performClick()); settle();
  assertSame(original,field("aerial"));
  return original;
 }
 @Test public void wallpaper208LongStayReleasesAndResumes() throws Exception {
  AerialWallpaper original=wallpaper208();
  Object gameRoot=field("root");
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(HomeActivity.GAME_WALLPAPER_GRACE_MS+50,TimeUnit.MILLISECONDS);
  assertNull(field("aerial")); assertNull(original.getParent()); assertNull(field("pendingWallpaperRelease"));
  assertSame(gameRoot,field("root")); assertEquals("games",field("page"));
  assertTrue(tag("nav:home").performClick()); settle();
  assertNotNull(field("aerial")); assertNotSame(original,field("aerial"));
 }
 @Test public void wallpaper208QuickReturnCancelsPendingRelease() throws Exception {
  AerialWallpaper original=wallpaper208();
  Runnable old=(Runnable)field("pendingWallpaperRelease"); assertNotNull(old);
  assertTrue(tag("nav:home").performClick()); settle();
  assertNull(field("pendingWallpaperRelease")); old.run();
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(1600,TimeUnit.MILLISECONDS);
  assertSame(original,field("aerial")); assertSame(field("root"),original.getParent());
 }
 @Test public void wallpaper208RedrawKeepsDeadlineAndOldTimerCannotStopReplacement() throws Exception {
  AerialWallpaper original=wallpaper208();
  Runnable old=(Runnable)field("pendingWallpaperRelease"); assertNotNull(old);
  call("render",new Class[]{}); settle();
  assertSame(old,field("pendingWallpaperRelease"));
  assertTrue(tag("nav:library").performClick()); settle();
  assertNull(field("pendingWallpaperRelease")); assertNull(field("aerial"));
  assertTrue(tag("nav:home").performClick()); settle();
  Object replacement=field("aerial"); assertNotNull(replacement); assertNotSame(original,replacement);
  old.run(); assertSame(replacement,field("aerial"));
 }
 @Test public void wallpaper208StopCancelsDeadlineAndLoadControlIsLocal() throws Exception {
  wallpaper208(); call("stopAerial",new Class[]{});
  assertNull(field("pendingWallpaperRelease")); assertNull(field("aerial"));
  assertEquals(16*1024*1024,AerialWallpaper.READ_AHEAD_BYTES);
  assertNotSame(AerialWallpaper.wallpaperLoadControl(),AerialWallpaper.wallpaperLoadControl());
 }

 @Test public void posterGameTabPausesAndRetainsTheOverviewVideoSurface() throws Exception {
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(false);
  activity.getSharedPreferences("home_scenes", 0).edit().putBoolean("aerial", true).commit();
  call("render", new Class[]{});
  settle();
  assertTrue(tag("nav:home").performClick());
  settle();
  Object overviewRoot = field("root");
  AerialWallpaper video = (AerialWallpaper) field("aerial");
  assertNotNull(video);
  assertSame(overviewRoot, video.getParent());
  Field playback = AerialWallpaper.class.getDeclaredField("playbackActive");
  Field visible = AerialWallpaper.class.getDeclaredField("frameVisible");
  playback.setAccessible(true);
  visible.setAccessible(true);
  assertTrue(playback.getBoolean(video));
  assertTrue(visible.getBoolean(video));

  assertTrue(tag("nav:games").performClick());
  settle();
  assertEquals("games", field("page"));
  assertSame(video, field("aerial"));
  assertSame(overviewRoot, video.getParent());
  assertFalse(playback.getBoolean(video));
  assertFalse(visible.getBoolean(video));

  assertTrue(tag("nav:home").performClick());
  settle();
  assertEquals("home", field("page"));
  assertSame(video, field("aerial"));
  assertSame(overviewRoot, video.getParent());
  assertTrue(playback.getBoolean(video));
  assertTrue(visible.getBoolean(video));

  assertTrue(tag("nav:library").performClick());
  settle();
  assertNull(field("aerial"));
 }

 @Test public void posterTopTabsKeepThePageStillButContentLinksStillAnimate() throws Exception {
  seedSavedVideo();
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(false);
  android.provider.Settings.Global.putFloat(activity.getContentResolver(),
    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
  call("render", new Class[]{});
  settle();
  assertFalse(activity.posterMotion().instant());
  for (String destination : new String[]{"home", "games", "classic", "poster_media", "library", "poster_media"}) {
   if(hiddenByBuild(destination)){assertHiddenChannel(destination);continue;}
   assertTrue(tag("nav:" + destination).performClick());
   assertEquals(destination, field("page"));
   assertEquals(destination, field("renderedPosterPage"));
   View body = (View) field("body");
   assertEquals(destination + " starts at its final position", 0f, body.getTranslationY(), 0f);
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(240, TimeUnit.MILLISECONDS);
   assertEquals(destination + " stays at its final position", 0f, body.getTranslationY(), 0f);
   settle();
   assertEquals("nav:" + destination, focused());
  }

  if (PosterMediaSection.ENABLED) {
   assertTrue(tag("media:link:recent").performClick());
   assertEquals("poster_media:recent", field("page"));
   View body = (View) field("body");
   assertEquals(activity.posterStyle().tokens.px(AmbientTokens.PAGE_SHIFT), body.getTranslationY(), 0f);
  } else {
   assertNull(tag("media:link:recent"));
   assertEquals("library",field("page"));
  }
 }
 @Test public void portraitAndLandscapeKeepAppsPageAndSelectedAction()throws Exception{
  focus("apps:open");
  for(String qualifier:new String[]{"w540dp-h960dp-port-mdpi","w960dp-h540dp-land-mdpi"}){
   RuntimeEnvironment.setQualifiers(qualifier);activity.onConfigurationChanged(activity.getResources().getConfiguration());settle();
   assertEquals("library",field("page"));assertEquals("apps:open",focused());
  }
 }
 @Test public void backFromDrawerReturnsToItsOpener()throws Exception{
  focus("apps:open");assertTrue(tag("apps:open").performClick());settle();
  assertEquals(Boolean.TRUE,field("appsExpanded"));assertNotNull(tag("apps:close"));
  activity.onBackPressed();settle();
  assertEquals(Boolean.FALSE,field("appsExpanded"));assertEquals("library",field("page"));assertEquals("apps:open",focused());
 }
 @Test public void drawerAndCloseFocusSurviveBackgroundForeground()throws Exception{
  focus("apps:open");tag("apps:open").performClick();settle();focus("apps:close");
  controller.pause().stop();controller.restart().start().resume();settle();
  assertEquals("library",field("page"));assertEquals(Boolean.TRUE,field("appsExpanded"));assertEquals("apps:close",focused());
  activity.onBackPressed();settle();assertEquals("apps:open",focused());
 }
 private AlertDialog drawerEditor() throws Exception {
  assertTrue(tag("apps:customize").performClick());settle();
  AlertDialog editor=ShadowAlertDialog.getLatestAlertDialog();
  assertTrue(editor.isShowing());
  return editor;
 }
 private void verifyDrawerEdit(boolean apple) throws Exception {
  AppleTvStyle.select(activity,apple);
  android.graphics.drawable.Drawable icon=activity.getDrawable(android.R.drawable.sym_def_app_icon);
  AppCatalog.Entry first=new AppCatalog.Entry(new ComponentName("test.first","Main"),"Alpha",icon,null);
  AppCatalog.Entry second=new AppCatalog.Entry(new ComponentName("test.second","Main"),"Beta",icon,null);
  org.robolectric.util.ReflectionHelpers.setField(field("catalog"),"apps",Arrays.asList(first,second));
  SharedPreferences drawer=activity.getSharedPreferences("cover_drawer",0);
  drawer.edit().putStringSet("packages",new HashSet<>(Arrays.asList("test.first","test.offline"))).commit();
  HomeStore store=new HomeStore(activity);
  List<String> pins=Arrays.asList(second.id(),first.id());
  store.pins(pins);
  call("render",new Class[]{});settle();
  tag("apps:open").performClick();settle();
  assertNotNull(tag("apps:all:"+first.id()));assertNull(tag("apps:all:"+second.id()));
  AlertDialog editor=drawerEditor();
  editor.getListView().performItemClick(null,0,0);
  editor.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();settle();
  assertNotNull(tag("apps:all:"+first.id()));assertEquals("apps:customize",focused());
  editor=drawerEditor();
  editor.getListView().performItemClick(null,0,0);
  editor.getListView().performItemClick(null,1,1);
  editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick();settle();
  assertNull(tag("apps:all:"+first.id()));assertNotNull(tag("apps:all:"+second.id()));
  assertTrue(drawer.getStringSet("packages",null).contains("test.offline"));
  assertEquals("apps:customize",focused());
  editor=drawerEditor();
  editor.getListView().performItemClick(null,1,1);
  editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick();settle();
  assertNull(tag("apps:all:"+first.id()));assertNull(tag("apps:all:"+second.id()));
  assertEquals("apps:customize",focused());
  editor=drawerEditor();editor.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();settle();
  assertFalse(drawer.contains("packages"));assertNotNull(tag("apps:all:"+first.id()));
  assertNotNull(tag("apps:all:"+second.id()));assertEquals(pins,store.pins());
  assertEquals("apps:customize",focused());
  activity.onBackPressed();settle();assertEquals("apps:open",focused());
 }
 @Test public void classicDrawerPreservesExistingSelectionAndPins() throws Exception { compactDock();verifyDrawerEdit(false); }
 @Test @Config(qualifiers="w350dp-h336dp-land-mdpi")
 public void smallAppleLibraryDrawerPreservesSelectionAndOpener() throws Exception { verifyDrawerEdit(true); }
 private void changeLauncherPackage(String changed, boolean added, String... packages) throws Exception {
  List<ResolveInfo> launchers = new ArrayList<>();
  for (String name : packages) {
   ResolveInfo launcher = new ResolveInfo();
   launcher.activityInfo = new ActivityInfo();
   launcher.activityInfo.applicationInfo = new ApplicationInfo();
   launcher.activityInfo.applicationInfo.packageName = name;
   launcher.activityInfo.packageName = name;
   launcher.activityInfo.name = name + ".Main";
   launcher.activityInfo.exported = true;
   launcher.activityInfo.enabled = true;
   launcher.nonLocalizedLabel = name;
   launchers.add(launcher);
  }
  Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
  Shadows.shadowOf(activity.getPackageManager()).setResolveInfosForIntent(query, launchers);
  org.robolectric.shadows.ShadowLauncherApps launcherApps = Shadows.shadowOf(activity.getSystemService(android.content.pm.LauncherApps.class));
  if (added) launcherApps.notifyPackageAdded(changed);
  else launcherApps.notifyPackageRemoved(changed);
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(301, TimeUnit.MILLISECONDS);
  settle();
 }
 @Test @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void channelDownUsesContentAndRestoresSelectionWithoutLaunching() throws Exception {
  AppleTvStyle.select(activity,true);
  new HomeStore(activity).reduceMotion(true);
  ClassicGamesSection classic=new ClassicGamesSection(activity);
  org.json.JSONArray entries=new org.json.JSONArray();
  for(String id:new String[]{"first","second"}) entries.put(new org.json.JSONObject()
          .put("platform","FC").put("title",id).put("image","local:"+id));
  classic.loadCatalog(activity.getAssets(),entries);
  org.robolectric.util.ReflectionHelpers.setField(activity,"classicGames",classic);
  if (NavigationPreferences.CLASSIC_GAMES_ENABLED) {
   route("classic");focus("nav:classic");pressDown();
   assertEquals("classic:poster:card:local:first",focused());
   dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_RIGHT);
   assertEquals("classic:poster:card:local:second",focused());
   for(int i=0;i<3;i++)dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_UP);
   assertEquals("nav:classic",focused());pressDown();
   assertEquals("classic:poster:card:local:second",focused());
  } else {
   assertHiddenChannel("classic");
   assertNull(tag("classic:poster:card:local:first"));
  }
  if (PosterMediaSection.ENABLED) {
   seedSavedVideo();route("poster_media");focus("nav:poster_media");pressDown();
   assertTrue(focused(),focused().startsWith("media:card:"));
   assertEquals("poster_media",field("page"));
  } else {
   assertHiddenChannel("poster_media");
   assertNull(tag("media:link:recent"));
  }
  changeLauncherPackage("demo.b",true,"demo.a","demo.b");
  route("library");focus("nav:library");pressDown();
  assertTrue(focused(),focused().startsWith("apps:pin:"));
  dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_RIGHT);
  String last=focused();
  dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_UP);
  assertEquals("nav:library",focused());pressDown();assertEquals(last,focused());
 }
 private void pressDown() {
  dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_DOWN);
 }
 private void dispatchDpad(int key) {
  long when = android.os.SystemClock.uptimeMillis();
  activity.dispatchKeyEvent(new android.view.KeyEvent(when, when, android.view.KeyEvent.ACTION_DOWN, key, 0));
  activity.dispatchKeyEvent(new android.view.KeyEvent(when, when, android.view.KeyEvent.ACTION_UP, key, 0));
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS);
 }
 private void checkOverviewShortcuts(boolean poster, int columns) throws Exception {
  AppleTvStyle.select(activity, poster);
  String[] packages = {"demo.a","demo.b","demo.c","demo.d","demo.e","demo.f","demo.g","demo.h"};
  changeLauncherPackage("demo.h", true, packages);
  List<String> ids = new ArrayList<>();
  for (String name : packages) ids.add(new ComponentName(name, name + ".Main").flattenToString());
  HomeStore store = new HomeStore(activity);
  List<String> pins = Arrays.asList(ids.get(7), "offline/.Main", ids.get(5));
  store.pins(pins);
  store.recordLaunch(ids.get(2));
  store.recordLaunch(ids.get(7));
  call("topPage", new Class[]{String.class}, "home");
  settle();
  android.view.ViewGroup dock = (android.view.ViewGroup) tag("home:shortcuts");
  assertNotNull(dock);
  assertNull(tag("apps:open"));
  assertEquals(6 / columns, dock.getChildCount());
  List<String> order = Arrays.asList(ids.get(7), ids.get(5), ids.get(2), ids.get(0), ids.get(1), ids.get(3));
  for (int i = 0; i < order.size(); i++) {
   android.view.ViewGroup row = (android.view.ViewGroup) dock.getChildAt(i / columns);
   assertEquals(columns, row.getChildCount());
   View tile = row.getChildAt(i % columns);
   assertEquals("apps:pin:" + order.get(i), tile.getTag());
   android.graphics.Rect bounds = new android.graphics.Rect();
   assertTrue(tile.getGlobalVisibleRect(bounds));
   // The focused tile scales up when its outline is shown.
   assertTrue(bounds.height() >= tile.getHeight());
  }
  assertEquals(pins, store.pins());
  String opener = "apps:pin:" + order.get(5);
  if (columns == 3) {
   focus("apps:pin:" + order.get(2));
   pressDown();
   assertEquals(opener, focused());
   assertEquals(View.INVISIBLE, ((View)field("appsHint")).getVisibility());
  } else focus(opener);
  pressDown();
  assertEquals(opener, focused());
  assertEquals(View.VISIBLE, ((View)field("appsHint")).getVisibility());
  assertNull(tag("drawer:sheet"));
  Shadows.shadowOf(Looper.getMainLooper()).idleFor(3600, TimeUnit.MILLISECONDS);
  assertEquals(View.INVISIBLE, ((View)field("appsHint")).getVisibility());
  pressDown();
  assertNull(tag("drawer:sheet"));
  pressDown();
  settle();
  assertNotNull(tag("drawer:sheet"));
  assertTrue(focused().startsWith("apps:all:"));
  assertEquals("home", field("page"));
  activity.onBackPressed();
  settle();
  assertNull(tag("drawer:sheet"));
  assertEquals(opener, focused());
  assertTrue(tag("apps:pin:" + ids.get(5)).performLongClick());
  assertEquals("edit:" + ids.get(5), field("page"));
  activity.onBackPressed();
  settle();
  changeLauncherPackage("demo.f", false, "demo.a", "demo.b");
  assertNull(tag("apps:pin:" + ids.get(5)));
  assertNotNull(tag("apps:pin:" + ids.get(0)));
  assertNotNull(tag("apps:pin:" + ids.get(1)));
  assertEquals(pins, store.pins());
 }
 @Test public void classicOverviewBottomUsesSixCommonApps() throws Exception {
  compactDock();checkOverviewShortcuts(false, 6);
 }
 @Test public void posterOverviewBottomUsesSixCommonApps() throws Exception {
  checkOverviewShortcuts(true, 6);
 }
 @Test @Config(qualifiers="w390dp-h800dp-port-mdpi")
 public void portraitOverviewKeepsSixAppsVisibleInTwoRows() throws Exception {
  checkOverviewShortcuts(true, 3);
 }
 private void posterFrame(String name)throws Exception{
  String out=System.getenv("YUEBAN_C4_CAPTURES");if(out==null)return;
  android.graphics.Bitmap bitmap=AmbientFoundationTest.draw((View)field("root"),1920,1080);
  try(java.io.FileOutputStream f=new java.io.FileOutputStream(new java.io.File(out,name+".png"))){
   assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f));
  }
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void posterRealActivityDockDrawerLaunchAndReturn()throws Exception{
  AppleTvStyle.select(activity,true);AmbientStyle.select(activity,1);HomeStore store=new HomeStore(activity);store.reduceMotion(true);
  String[] packages=new String[60];for(int i=0;i<packages.length;i++)packages[i]=String.format(java.util.Locale.ROOT,"tv.sample.p%02d",i);
  changeLauncherPackage(packages[0],true,packages);call("topPage",new Class[]{String.class},"home");settle();
  posterFrame("01-首页");String source="apps:pin:"+new ComponentName(packages[3],packages[3]+".Main").flattenToString();
  focus(source);
  android.widget.LinearLayout dockCard=(android.widget.LinearLayout)tag(source);
  View artwork=dockCard.getChildAt(0);
  assertEquals(Math.round(artwork.getWidth()*9f/16f),artwork.getHeight());
  android.widget.TextView caption=(android.widget.TextView)dockCard.getChildAt(1);
  assertEquals(1,caption.getMaxLines());
  assertEquals(android.text.TextUtils.TruncateAt.END,caption.getEllipsize());
  View original=tag(source);int width=original.getWidth(),left=original.getLeft();
  for(int key:new int[]{android.view.KeyEvent.KEYCODE_DPAD_RIGHT,android.view.KeyEvent.KEYCODE_DPAD_RIGHT,
         android.view.KeyEvent.KEYCODE_DPAD_LEFT,android.view.KeyEvent.KEYCODE_DPAD_LEFT}){
   long when=android.os.SystemClock.uptimeMillis();
   activity.dispatchKeyEvent(new android.view.KeyEvent(when,when,android.view.KeyEvent.ACTION_DOWN,key,0));
   activity.dispatchKeyEvent(new android.view.KeyEvent(when,when,android.view.KeyEvent.ACTION_UP,key,0));
  }
  assertEquals(source,focused());assertEquals(width,original.getWidth());assertEquals(left,original.getLeft());posterFrame("02-Dock焦点");
  pressDown();assertEquals(View.VISIBLE,((View)field("appsHint")).getVisibility());posterFrame("03-下键提示");
  pressDown();settle();assertEquals(View.VISIBLE,((View)field("body")).getVisibility());posterFrame("04-全部应用");
  android.widget.ScrollView grid=(android.widget.ScrollView)field("drawerScroll");String id=new ComponentName(packages[59],packages[59]+".Main").flattenToString();
  android.widget.LinearLayout mature=(android.widget.LinearLayout)grid.getChildAt(0);
  int matureCells=0;
  for(int row=0;row<mature.getChildCount();row++)matureCells+=((android.view.ViewGroup)mature.getChildAt(row)).getChildCount();
  assertTrue(matureCells>=packages.length);
  AmbientStyle theme=(AmbientStyle)field("posterStyle");
  AmbientWindowGrid previous=new AmbientWindowGrid(theme.components,theme.motion,new AmbientWindowGrid.Items(){
   public int count(){return packages.length;}
   public int indexOf(String key){return Arrays.asList(packages).indexOf(key);}
   public AmbientComponents.Item create(int position){
    return theme.components.item(AmbientComponents.Kind.APP,packages[position],packages[position],
       activity.getDrawable(android.R.drawable.sym_def_app_icon),null,v->{});
   }
  });
  android.widget.FrameLayout comparisonHost=(android.widget.FrameLayout)field("root");
  int widthPx=grid.getWidth(), heightPx=grid.getHeight();
  comparisonHost.addView(previous,new android.widget.FrameLayout.LayoutParams(widthPx,heightPx));
  AmbientFoundationTest.draw(previous,widthPx,heightPx).recycle();
  assertTrue(previous.attachedCells()<matureCells);
  assertTrue(previous.focusId(packages[0]));
  assertTrue(previous.focusId(packages[59]));
  assertTrue(previous.getScrollY()>0);
  theme.motion.cancel(previous);
  comparisonHost.removeView(previous);
  focus("apps:all:"+id);assertTrue(grid.getScrollY()>0);
  android.graphics.Rect end=new android.graphics.Rect(0,0,tag(focused()).getWidth(),tag(focused()).getHeight());
  assertTrue(tag(focused()).getLocalVisibleRect(end));assertEquals(tag(focused()).getHeight(),end.height());
  posterFrame("05-抽屉末端");assertTrue(tag("apps:all:"+id).performClick());
  assertEquals(id,store.recent().get(0));controller.pause().resume();settle();
  assertEquals("apps:all:"+id,focused());assertTrue(tag(focused()).performLongClick());settle();assertEquals("edit:"+id,field("page"));
  posterFrame("06-整理应用");activity.onBackPressed();settle();assertEquals("apps:all:"+id,focused());
  changeLauncherPackage(packages[59],false,Arrays.copyOf(packages,59));
  assertNull(tag("apps:all:"+id));assertTrue(focused().startsWith("apps:all:"));assertNotNull(tag(focused()));
  activity.onBackPressed();settle();assertEquals(source,focused());
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void posterBusinessRoutesShareThemesAndRestoreClassicCollection()throws Exception{
  AppleTvStyle.select(activity,true);
  HomeStore store=new HomeStore(activity);
  store.reduceMotion(true);
  AmbientStyle.select(activity,1);
  activity.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",false).commit();
  changeLauncherPackage("sample.notes",true,"sample.notes","sample.camera","sample.clock","sample.photos","sample.calendar","sample.maps","sample.mail","sample.files");
  route("library");focus("apps:open");pressDown();
  assertTrue(focused().startsWith("library:all:"));
  posterFrame("08-应用");
  activity.getSharedPreferences("game_library",0).edit().putString("directory","content://fixture/catalog").commit();
  route("games");assertNotNull(tag("game:options"));assertNull(tag("game:card:odyssey"));posterFrame("09-游戏空库");
  GameLibrary library=new GameLibrary(activity);
  activity.getSharedPreferences("game_library",0).edit().putString("uri:odyssey","content://fixture/game")
   .putString("uri:stardew","content://fixture/game2").putLong("played:stardew",222)
   .putBoolean("favorite:odyssey",true).commit();
  call("render",new Class[]{});settle();assertNotNull(tag("game:card:odyssey"));posterFrame("10-游戏");
  focus("game:card:stardew");assertEquals("stardew",library.selected().id);posterFrame("11-游戏焦点");
  focus("game:category:favorites");
  dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_CENTER);settle();
  assertTrue(tag("game:category:favorites").isSelected());
  assertEquals("game:category:favorites",focused());
  assertNull(tag("game:card:stardew"));
  assertNotNull(tag("game:card:odyssey"));
  assertEquals("1 / 1",((android.widget.TextView)tag("game:position")).getText().toString());
  pressDown();settle();assertEquals("game:card:odyssey",focused());
  posterFrame("11a-游戏收藏");
  dispatchDpad(android.view.KeyEvent.KEYCODE_BACK);settle();
  assertEquals("game:category:favorites",focused());
  if (NavigationPreferences.CLASSIC_GAMES_ENABLED) {
   route("classic");posterFrame("12-缺少经典游戏伴侣");
   ClassicGamesSection classic=new ClassicGamesSection(activity);
   org.json.JSONArray catalog=new org.json.JSONArray();
   for(int i=0;i<38;i++)catalog.put(new org.json.JSONObject().put("platform","FC").put("title","FC 样例 "+i).put("image","fc-fixture-"+i));
   classic.loadCatalog(activity.getAssets(),catalog);
   activity.getSharedPreferences("classic_games",0).edit().putBoolean("fav:fc-fixture-3",true).putLong("played:fc-fixture-4",55).commit();
   Field section=HomeActivity.class.getDeclaredField("classicGames");
   section.setAccessible(true);
   section.set(activity,classic);
   call("render",new Class[]{});settle();assertNotNull(tag("classic:poster:card:fc-fixture-0"));
   String firstFavorite="fav:fc-fixture-0";
   assertTrue(tag("classic:poster:favorite").performClick());
   assertTrue(activity.getSharedPreferences("classic_games",0).getBoolean(firstFavorite,false));
   assertTrue(tag("classic:poster:card:fc-fixture-0").performLongClick());
   assertFalse(activity.getSharedPreferences("classic_games",0).getBoolean(firstFavorite,false));
   posterFrame("13-经典游戏");
   for(String[] check:new String[][] {
     {"recent","14-经典最近","1"},{"favorites","15-经典收藏","1"},{"all","16-经典全部","38"}
   }){
    String opener="classic:poster:"+check[0];
    focus(opener);tag(opener).performClick();settle();
    android.widget.GridView collection=(android.widget.GridView)tag("classic:poster:results");
    assertEquals(Integer.parseInt(check[2]),collection.getCount());
    if (check[0].equals("all")) {
     collection.setSelection(37);settle();
     assertTrue(collection.getLastVisiblePosition()>=37);
     route("library");route("classic");
     assertEquals(38,((android.widget.GridView)tag("classic:poster:results")).getCount());
    }
    posterFrame(check[1]);activity.onBackPressed();settle();assertEquals(opener,focused());
   }
   focus("classic:poster:search");
   assertTrue(tag("classic:poster:search").performClick());
   android.app.Dialog search = org.robolectric.shadows.ShadowDialog.getLatestDialog();
   View searchRoot = search.getWindow().getDecorView();
   android.widget.EditText term = searchRoot.findViewWithTag("game:collection:query");
   android.widget.GridView hits = searchRoot.findViewWithTag("game:collection:grid");
   assertEquals(0, hits.getCount());
   term.setText("不存在的游戏");
   assertEquals(0, hits.getCount());
   term.setText("样例 37");
   assertEquals(1, hits.getCount());
   posterDialogFrame(search, "17-经典搜索");
   search.dismiss();
   settle();
   assertEquals("classic:poster:search", focused());
  } else {
   assertHiddenChannel("classic");
   assertNull(tag("classic:poster:results"));
  }
  route("home");
  call("showQuickPanel",new Class[]{});settle();
  android.app.Dialog quick=org.robolectric.shadows.ShadowDialog.getLatestDialog();
  assertTrue(quick.isShowing());
  posterDialogFrame(quick,"18-快捷控制");
  quick.dismiss();
  call("go",new Class[]{String.class},"settings");settle();
  for(int i=1;i<=4;i++){
   AmbientStyle.select(activity,i);
   call("render",new Class[]{});settle();
   assertEquals(AmbientTokens.Palette.values()[i-1],((AmbientStyle)field("posterStyle")).palette);
   if(activity.phoneSettingsMode()){
    ((android.widget.LinearLayout)field("body")).removeAllViews();
    ((List<?>)field("focusRows")).clear();
    call("renderSettingsOverview",new Class[]{});
    settle();
   }
   assertNotNull(tag("settings:quick:wifi"));
   posterFrame("19-设置-"+AmbientTokens.Palette.values()[i-1].name());
  }
  call("go",new Class[]{String.class},"settings_all");settle();
  posterFrame("20-设置全部功能");
 }
 private void route(String name)throws Exception{call("topPage",new Class[]{String.class},name);settle();}
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
 @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void posterContentUsesTheFourSavedThemeBackgrounds() throws Exception {
  AppleTvStyle.select(activity, true);
  new HomeStore(activity).reduceMotion(true);
  for (AmbientTokens.Palette theme : AmbientTokens.Palette.values()) {
   AmbientStyle.select(activity, theme.ordinal() + 1);
   int[] expected = {
     AmbientTokens.translucent(theme.scene, AmbientTokens.CONTENT_TOP),
     AmbientTokens.translucent(theme.scene, AmbientTokens.CONTENT_BOTTOM),
     theme.scene
   };
   for (String page : new String[]{"games", "classic", "poster_media", "library"}) {
    route(page);
    assertEquals(theme, activity.posterStyle().palette);
    android.view.ViewGroup poster = (android.view.ViewGroup) field("root");
    boolean matched = false;
    for (int index = 0; index < poster.getChildCount(); index++) {
     if (poster.getChildAt(index).getBackground() instanceof android.graphics.drawable.GradientDrawable) {
      android.graphics.drawable.GradientDrawable backdrop =
        (android.graphics.drawable.GradientDrawable) poster.getChildAt(index).getBackground();
      if (Arrays.equals(expected, backdrop.getColors())) matched = true;
     }
    }
    assertTrue(theme + " / " + page + " uses the saved theme's original scene", matched);
    if (page.equals("classic")) posterFrame("主题-" + AmbientStyle.names()[theme.ordinal() + 1]);
   }
  }
 }
 private void posterDialogFrame(android.app.Dialog dialog,String name)throws Exception{
  String out=System.getenv("YUEBAN_C4_CAPTURES");if(out==null)return;
  android.view.WindowManager.LayoutParams size=dialog.getWindow().getAttributes();
  android.graphics.Bitmap sheet=AmbientFoundationTest.draw(dialog.getWindow().getDecorView(),size.width,size.height);
  android.graphics.Bitmap bitmap=AmbientFoundationTest.draw((View)field("root"),1920,1080);
  android.graphics.Canvas canvas=new android.graphics.Canvas(bitmap);
  canvas.drawColor(0x55000000);
  canvas.drawBitmap(sheet,bitmap.getWidth()-size.width-size.x,size.y,null);
  sheet.recycle();
  try(java.io.FileOutputStream f=new java.io.FileOutputStream(new java.io.File(out,name+".png"))){
   assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f));
  }
 }
 @Test public void posterWallpaperReadsExistingSettingsAndOtherTemplatesKeepOriginalCards()throws Exception{
  AppleTvStyle.select(activity,true);HomeStore store=new HomeStore(activity);
  activity.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",false).commit();
  activity.getSharedPreferences("home",0).edit().putInt("theme",2).commit();
  call("topPage",new Class[]{String.class},"home");
  for(String fit:new String[]{"contain","cover"}){
   store.usePicture("",fit);call("render",new Class[]{});settle();
   assertEquals(fit,store.pictureFit(""));assertEquals(2,store.theme());
   assertEquals(fit.equals("contain")?android.widget.ImageView.ScaleType.FIT_CENTER:android.widget.ImageView.ScaleType.CENTER_CROP,((android.widget.ImageView)field("wallpaper")).getScaleType());
   assertEquals(AmbientTokens.Palette.MIDNIGHT,((AmbientStyle)field("posterStyle")).palette);
  }
  activity.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",true).commit();call("render",new Class[]{});settle();assertNotNull(field("aerial"));
  AppleTvStyle.select(activity,false);call("render",new Class[]{});settle();assertNull(field("posterStyle"));assertEquals(2,store.theme());
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void posterDrawerDimsVisibleDesktopUntilLastExitFrame()throws Exception{
  AppleTvStyle.select(activity,true);HomeStore store=new HomeStore(activity);store.reduceMotion(false);
  String component=new ComponentName("video.demo","video.demo.Main").flattenToString();
  store.pins(Collections.singletonList(component));
  changeLauncherPackage("video.demo",true,"video.demo","music.demo","books.demo");
  ((HomeCatalogController)field("catalog")).loadApps(true);settle();
  call("topPage",new Class[]{String.class},"home");settle();
  String id="apps:pin:"+component;focus(id);
  org.robolectric.shadows.ShadowChoreographer.setPaused(true);
  org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
  org.robolectric.util.ReflectionHelpers.callStaticMethod(android.animation.ValueAnimator.class,"setDurationScale",
    org.robolectric.util.ReflectionHelpers.ClassParameter.from(float.class,1f));
  posterFrame("motion-00");
  pressDown();posterFrame("motion-01");pressDown();settle();
  View panel=tag("drawer:sheet");assertNotNull(panel);
  motionFrames(2,5);
  assertTrue(panel.getTranslationY()>0);assertEquals(View.VISIBLE,((View)field("body")).getVisibility());
  View mask=(View)panel.getParent();
  android.graphics.drawable.Drawable backdrop=mask.getBackground();
  android.graphics.Rect oldBounds=backdrop.copyBounds();
  android.graphics.Bitmap maskPixels=android.graphics.Bitmap.createBitmap(60,60,android.graphics.Bitmap.Config.ARGB_8888);
  backdrop.setBounds(0,0,60,60);
  backdrop.draw(new android.graphics.Canvas(maskPixels));
  backdrop.setBounds(oldBounds);
  assertEquals(android.graphics.Color.alpha(AmbientTokens.drawerDim(activity.posterStyle().palette)),
      android.graphics.Color.alpha(maskPixels.getPixel(30,30)));
  maskPixels.recycle();
  motionFrames(7,12);
  activity.onBackPressed();
  motionFrames(19,6);
  assertEquals(View.VISIBLE,((View)field("body")).getVisibility());assertNotNull(tag("drawer:sheet"));
  motionFrames(25,24);
  settle();assertNull(tag("drawer:sheet"));assertEquals(id,focused());
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void drawerPreservesDesktopAcrossPalettes() throws Exception {
  AppleTvStyle.select(activity,true);
  HomeStore store=new HomeStore(activity);store.reduceMotion(true);
  String component=new ComponentName("video.demo","video.demo.Main").flattenToString();
  store.pins(Collections.singletonList(component));
  changeLauncherPackage("video.demo",true,"video.demo","music.demo","books.demo");
  ((HomeCatalogController)field("catalog")).loadApps(true);settle();
  String opener="apps:pin:"+component;
  for(int i=0;i<AmbientStyle.names().length;i++){
   AmbientStyle.select(activity,i);
   call("topPage",new Class[]{String.class},"home");settle();
   focus(opener);pressDown();pressDown();settle();
   View sheet=tag("drawer:sheet");assertNotNull(sheet);
   android.view.ViewGroup body=(android.view.ViewGroup)field("body");
   assertTrue(body.isShown());
   assertEquals(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS,body.getDescendantFocusability());
   assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS,body.getImportantForAccessibility());
   assertTrue(focused().startsWith("apps:all:"));
   View mask=(View)sheet.getParent();
   int dim=((android.graphics.drawable.ColorDrawable)mask.getBackground()).getColor();
   AmbientTokens.Palette theme=i==0?AmbientTokens.Palette.MIDNIGHT:AmbientTokens.Palette.values()[i-1];
   assertEquals(theme,activity.posterStyle().palette);
   assertEquals(AmbientTokens.drawerDim(theme),dim);
   assertTrue(android.graphics.Color.alpha(dim)>0 && android.graphics.Color.alpha(dim)<90);
   assertEquals(mask.getHeight(),sheet.getHeight());
   android.graphics.Bitmap sample=android.graphics.Bitmap.createBitmap(80,45,android.graphics.Bitmap.Config.ARGB_8888);
   android.graphics.Canvas preview=new android.graphics.Canvas(sample);
   android.graphics.Rect previous=sheet.getBackground().copyBounds();
   sheet.getBackground().setBounds(0,0,80,45);
   sheet.getBackground().draw(preview);
   sheet.getBackground().setBounds(previous);
   assertEquals(255,android.graphics.Color.alpha(sample.getPixel(40,3)));
   assertNotEquals(sample.getPixel(40,3),sample.getPixel(40,22));
   sample.recycle();
   assertEquals(6,((android.view.ViewGroup)tag(focused()).getParent()).getChildCount());
   for(String button:new String[]{"apps:close","apps:customize"})
    assertEquals(activity.controlGlass().ink,((android.widget.TextView)tag(button)).getCurrentTextColor());
   posterFrame("Drawer-"+i);
   activity.onBackPressed();settle();assertNull(tag("drawer:sheet"));assertEquals(opener,focused());
  }
 }
 private void motionFrames(int start,int count)throws Exception{
  for(int i=0;i<count;i++){
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(16,TimeUnit.MILLISECONDS);
   if(i%2==0)posterFrame(String.format(java.util.Locale.ROOT,"motion-%02d",start+i));
  }
 }
 private View drawerApp(String name) {
  return tag("apps:all:" + new ComponentName(name, name + ".Main").flattenToString());
 }
 @Test public void drawerDefaultExplicitAllEmptyAndOfflineFollowPackageChanges() throws Exception {
  String alpha = "sample.alpha", beta = "sample.beta", gamma = "sample.gamma";
  SharedPreferences preferences = activity.getSharedPreferences("cover_drawer", 0);
  assertFalse(preferences.contains("packages"));
  List<String> pins = Arrays.asList("sample.beta/.Main", "sample.alpha/.Main");
  HomeStore store = new HomeStore(activity);
  store.pins(pins);
  changeLauncherPackage(alpha, true, alpha);
  assertTrue(tag("apps:open").performClick());
  settle();
  assertNotNull(drawerApp(alpha));
  changeLauncherPackage(beta, true, alpha, beta);
  assertNotNull(drawerApp(beta));
  assertFalse(preferences.contains("packages"));

  drawerEditor().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
  settle();
  assertEquals(new HashSet<>(Arrays.asList(alpha, beta)), preferences.getStringSet("packages", null));
  changeLauncherPackage(gamma, true, alpha, beta, gamma);
  assertNotNull(drawerApp(alpha));
  assertNotNull(drawerApp(beta));
  assertNull(drawerApp(gamma));

  changeLauncherPackage(alpha, false, beta, gamma);
  AlertDialog editor = drawerEditor();
  editor.getListView().performItemClick(null, 0, 0);
  editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
  settle();
  assertEquals(Collections.singleton(alpha), preferences.getStringSet("packages", null));
  assertNull(drawerApp(beta));
  changeLauncherPackage(alpha, true, alpha, beta, gamma);
  assertNotNull(drawerApp(alpha));
  editor = drawerEditor();
  editor.getListView().performItemClick(null, 0, 0);
  editor.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
  settle();
  assertTrue(preferences.contains("packages"));
  assertEquals(Collections.emptySet(), preferences.getStringSet("packages", null));
  assertNull(drawerApp(alpha));
  assertNull(drawerApp(beta));
  assertNull(drawerApp(gamma));

  drawerEditor().getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
  settle();
  assertFalse(preferences.contains("packages"));
  assertNotNull(drawerApp(alpha));
  assertNotNull(drawerApp(beta));
  assertNotNull(drawerApp(gamma));
  changeLauncherPackage("sample.delta", true, alpha, beta, gamma, "sample.delta");
  assertNotNull(drawerApp("sample.delta"));
  assertEquals(pins, store.pins());
 }
 @Test public void manualRotationStillWinsAfterConfigurationAndResume()throws Exception{
  HomeStore store=new HomeStore(activity);store.homeOrientation(1);
  activity.getSharedPreferences("manual_rotation",0).edit().putBoolean("enabled",true).commit();
  RuntimeEnvironment.setQualifiers("w540dp-h960dp-port-mdpi");activity.onConfigurationChanged(activity.getResources().getConfiguration());settle();
  assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER,activity.getRequestedOrientation());
  controller.pause().stop();controller.restart().start().resume();settle();
  assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER,activity.getRequestedOrientation());assertEquals(1,new HomeStore(activity).homeOrientation());
  activity.getSharedPreferences("manual_rotation",0).edit().putBoolean("enabled",false).commit();call("applyHomeOrientation",new Class[]{});
  assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,activity.getRequestedOrientation());
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w640dp-h360dp-land-xxhdpi")
 public void landscapePhoneKeepsPosterGameList() throws Exception {
  AppleTvStyle.choose(activity,1);
  new HomeStore(activity).reduceMotion(true);
  activity.getSharedPreferences("game_library",0).edit()
      .putString("discovered","[{\"id\":\"local-row\",\"title\":\"横屏测试\",\"platform\":\"Switch\"}]")
      .putString("uri:local-row","content://fixture/switch").commit();
  route("games");
  ResponsiveLayout w=ResponsiveLayout.from(activity);
  assertTrue(w.tiny());
  assertNotNull(tag("game:toolbar"));
  assertNull(tag("game:viewport"));
  assertNull(tag("game:category:local"));
  assertTrue(tag("game:shelf") instanceof PosterGameList.Port);
  assertTrue(tag("game:shelf").getHeight()>0);
  focus("game:card:local-row");dispatchDpad(21);settle();
  assertEquals("game:play",focused());
  dispatchDpad(20);settle();assertEquals("game:card:local-row",focused());
 }
 private int attachSettingsMonitor() throws Exception {
  int id=org.robolectric.shadows.ShadowDisplayManager.addDisplay("w1920dp-h1080dp-land-mdpi",2);
  // Robolectric keeps separate Display shadows for Activity and Application.
  for(android.content.Context context:new android.content.Context[]{activity,activity.getApplicationContext()}){
   Display display=context.getSystemService(DisplayManager.class).getDisplay(id);
   Shadows.shadowOf(display).setFlags(Display.FLAG_PRESENTATION);
   Shadows.shadowOf(display).setName("HDMI");
   Shadows.shadowOf(display).setState(Display.STATE_ON);
  }
  assertTrue(MonitorLayout.wiredOutput(activity));
  assertTrue(MonitorLayout.enabled(activity));
  route("settings");
  assertTrue(activity.settingsSurface());
  return id;
 }
 private android.view.WindowInsets sideInsets(int leftCamera,int rightCamera,int leftBar,int rightBar,boolean reverse){
  return new android.view.WindowInsets.Builder()
    .setInsets(android.view.WindowInsets.Type.displayCutout(),android.graphics.Insets.of(leftCamera,0,rightCamera,0))
    .setInsets(android.view.WindowInsets.Type.navigationBars(),android.graphics.Insets.of(leftBar,0,rightBar,0))
    .setInsets(android.view.WindowInsets.Type.systemGestures(),android.graphics.Insets.of(reverse?96:0,60,reverse?0:96,0))
    .build();
 }
 @Test @Config(sdk=35)
 public void hdmiSettingsIgnoreOnlyHiddenSideGestures() throws Exception {
  int id=attachSettingsMonitor();
  try {
   for(boolean reverse:new boolean[]{false,true}){
    android.view.WindowInsets hidden=sideInsets(0,0,0,0,reverse);
    assertEquals(new Rect(0,60,0,0),ResponsiveLayout.obscuredEdges(activity,hidden));
    ((View)field("root")).dispatchApplyWindowInsets(hidden);
    android.view.ViewGroup.MarginLayoutParams lp=(android.view.ViewGroup.MarginLayoutParams)((View)field("body")).getLayoutParams();
    assertEquals(lp.leftMargin,lp.rightMargin);
   }
  } finally {org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);}
  assertEquals(new Rect(0,60,96,0),ResponsiveLayout.obscuredEdges(activity,sideInsets(0,0,0,0,false)));
 }
 @Test @Config(sdk=35)
 public void hdmiSettingsFollowWindowDisplayWhenApplicationDiffers() throws Exception {
  int id=attachSettingsMonitor();
  try {
   Display app=activity.getApplicationContext().getSystemService(DisplayManager.class).getDisplay(id);
   Shadows.shadowOf(app).setFlags(0);
   assertFalse(MonitorLayout.wiredOutput(activity));
   Display window=activity.getSystemService(DisplayManager.class).getDisplay(id);
   assertTrue(DeviceCapabilities.wiredMirror(DeviceCapabilities.settingsMirror(activity)));
   android.view.WindowInsets hidden=sideInsets(0,0,0,0,false);
   assertEquals(new Rect(0,60,0,0),ResponsiveLayout.obscuredEdges(activity,hidden));
   ((View)field("root")).dispatchApplyWindowInsets(hidden);
   android.view.ViewGroup.MarginLayoutParams lp=(android.view.ViewGroup.MarginLayoutParams)((View)field("body")).getLayoutParams();
   assertEquals(0,lp.leftMargin);
   assertEquals(0,lp.rightMargin);
   Shadows.shadowOf(window).setState(Display.STATE_OFF);
   assertEquals(new Rect(0,60,0,0),ResponsiveLayout.obscuredEdges(activity,hidden));
   Shadows.shadowOf(window).setFlags(0);
   assertEquals(new Rect(0,60,96,0),ResponsiveLayout.obscuredEdges(activity,hidden));
  } finally {org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);}
 }
 @Test @Config(sdk=35)
 public void hdmiSettingsKeepRealBarsAndPhoneFallback() throws Exception {
  int id=attachSettingsMonitor();
  try {
   assertEquals(new Rect(0,60,80,0),ResponsiveLayout.obscuredEdges(activity,sideInsets(0,0,0,80,false)));
   assertEquals(new Rect(80,60,0,0),ResponsiveLayout.obscuredEdges(activity,sideInsets(0,0,80,0,true)));
   assertEquals(new Rect(94,60,96,0),ResponsiveLayout.obscuredEdges(activity,sideInsets(94,0,0,0,false)));
   assertEquals(new Rect(96,60,94,0),ResponsiveLayout.obscuredEdges(activity,sideInsets(0,94,0,0,true)));
  } finally {org.robolectric.shadows.ShadowDisplayManager.removeDisplay(id);}
 }
 @Test @Config(sdk=35)
 public void posterGameRoutingUsesSafeLandscapeBounds() {
  android.view.WindowInsets insets=new android.view.WindowInsets.Builder()
    .setInsets(android.view.WindowInsets.Type.displayCutout(),android.graphics.Insets.of(90,0,0,0))
    .setInsets(android.view.WindowInsets.Type.systemGestures(),android.graphics.Insets.of(20,0,20,48)).build();
  Rect safe=ResponsiveLayout.obscuredEdges(insets);
  assertEquals(new Rect(90,0,20,48),safe);
  for(float scale:new float[]{1f,1.3f,1.8f}){
   ResponsiveLayout phone=new ResponsiveLayout(1920-safe.left-safe.right,1080-safe.bottom,3,3f,scale,false);
   assertTrue(phone.narrow());assertTrue(phone.tiny());assertFalse(AmbientTokens.stackedGame(phone.availableWidthPx,phone.availableHeightPx));
   assertTrue(AmbientTokens.stackedGame(phone.availableHeightPx,phone.availableWidthPx));
  }
  assertFalse(AmbientTokens.stackedGame(1920,1080));assertTrue(AmbientTokens.stackedGame(1080,1080));
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35)
 public void automaticPosterKeepsTonalWallpaperAcrossAppsAndGames() throws Exception {
  AmbientStyle.select(activity,0);
  for(int rgb : new int[]{0xff98bcdf,0xff5885aa,0xff284f69,0xff8fbf9c,0xffe7bb90,Color.WHITE,Color.BLACK}){
   Bitmap image=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
   image.eraseColor(rgb);
   AmbientControlGlass.Wallpaper sample=new AmbientControlGlass.Wallpaper(image);
   AmbientTokens.Palette p=sample.channelPalette;
   int[] result=new int[2];
   for(int page=0;page<2;page++){
    AmbientStyle style=new AmbientStyle(activity,960,540,true,p);
    try{
     style.channelSample(sample,page==0);
     View layer=new View(activity);
     layer.layout(0,0,320,180);
     layer.setBackground(style.environment());
     if(page==0){style.bindGallerySurface(layer);style.showGallery(true);}
     else style.bindChannelSurface(layer,true,true);
     for(int backing:new int[]{rgb,Color.WHITE,Color.BLACK}){
      Bitmap frame=drawOver(layer,backing);
      int bg=frame.getPixel(135,85);
      frame.recycle();
      assertTrue(AmbientFoundationTest.contrast(p.textPrimary,bg)>=4.5);
      assertTrue(AmbientFoundationTest.contrast(style.galleryMuted(),bg)>=4.5);
      assertTrue(AmbientFoundationTest.contrast(p.focusRing,bg)>=3);
      if(backing==rgb)result[page]=bg;
     }
    }finally{style.motion.close();}
   }
   assertEquals("Shared sampled background",result[0],result[1]);
   if(rgb==0xff98bcdf){
    assertTrue("Keep mist blue",Color.blue(result[1])-Color.red(result[1])>52);
    assertTrue("No white wash",Color.red(result[1])<176);
    assertTrue("Focus plate must inherit blue",Color.blue(p.surfaceRaised)-Color.red(p.surfaceRaised)>28);
   }
   if(rgb==0xff8fbf9c)assertTrue(Color.green(result[1])-Color.red(result[1])>26);
   if(rgb==0xffe7bb90)assertTrue(Color.red(result[1])-Color.blue(result[1])>50);
   image.recycle();
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35)
 public void mistBlueKeepsDepthOnAutomaticChannels() {
  Bitmap seed=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
  for(int y=0;y<9;y++)for(int x=0;x<16;x++)
   seed.setPixel(x,y,x<8 ? 0xff3c6389 : 0xff78a8cf);
  AmbientControlGlass.Wallpaper sample=new AmbientControlGlass.Wallpaper(seed);
  assertTrue(sample.brightness>=.23f && sample.brightness<.34f);
  assertTrue(sample.channelPalette.dark);
  assertFalse(sample.adaptive.light);
  assertSame(sample.adaptive,AmbientControlGlass.Adaptive.forWallpaper(sample));
  assertFalse(new AmbientControlGlass.Skin(null,sample).light);
  assertEquals(sample.adaptive.active,sample.channelPalette.focusRing);
  AmbientControlGlass.Wallpaper bundled=AmbientControlGlass.Wallpaper.coast(seed);
  assertTrue(bundled.adaptive.light);assertFalse(bundled.channelPalette.dark);
  assertTrue(new AmbientControlGlass.Skin(null,bundled).light);
  Bitmap glass=sample.channelGlass();
  int shadow=androidx.core.graphics.ColorUtils.compositeColors(glass.getPixel(0,4),seed.getPixel(0,4));
  int highlight=androidx.core.graphics.ColorUtils.compositeColors(glass.getPixel(15,4),seed.getPixel(15,4));
  assertTrue(Color.blue(shadow)-Color.red(shadow)>50);
  assertTrue("Keep distinct blue tones",Color.green(highlight)-Color.green(shadow)>15);
  for(int backing:new int[]{Color.WHITE,Color.BLACK}){
   int bg=androidx.core.graphics.ColorUtils.compositeColors(glass.getPixel(15,4),backing);
   assertTrue(AmbientFoundationTest.contrast(AmbientTokens.gallerySecondary(sample.channelPalette),bg)>=4.5);
   assertTrue(AmbientFoundationTest.contrast(sample.channelPalette.focusRing,bg)>=3);
  }
  assertTrue(Color.red(highlight)<100);
  seed.eraseColor(0xff9bc1e1);
  AmbientControlGlass.Wallpaper light=new AmbientControlGlass.Wallpaper(seed);
  assertFalse(light.channelPalette.dark);
  assertTrue(light.adaptive.light);
  assertEquals(light.channelPalette.textPrimary,new AmbientControlGlass.Skin(null,light).ink);
  seed.recycle();
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35)
 public void adaptiveNeutralStepsKeepReadingAndFocusColors() {
  Bitmap seed=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
  AmbientTokens.Palette last=null;
  for(int color:new int[]{0xff797070,0xff7a7070,0xff838383,0xff848484,0xff9d9d9d,0xff9e9e9e}){
   seed.eraseColor(color);
   AmbientControlGlass.Wallpaper w=new AmbientControlGlass.Wallpaper(seed);
   AmbientTokens.Palette p=w.channelPalette;
   assertTrue(p.dark);
   assertFalse(w.adaptive.light);
   assertEquals(p.textPrimary,AmbientControlGlass.Adaptive.forWallpaper(null).ink);
   assertEquals(p.focusRing,new AmbientControlGlass.Skin(null,w).ring);
   if(last!=null){
    assertEquals(last.textPrimary,p.textPrimary);assertEquals(last.textSecondary,p.textSecondary);
    assertEquals(last.focusRing,p.focusRing);assertEquals(last.selectedIndicator,p.selectedIndicator);
    for(int shift:new int[]{0,8,16})assertTrue(Math.abs(((last.canvas>>shift)&255)-((p.canvas>>shift)&255))<=1);
   }
   last=p;
  }
  seed.recycle();
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35)
 public void adaptiveVideoHoldsPolarityAcrossSmallChangesAndChildSettings() {
  Bitmap seed=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
  AmbientControlGlass.Wallpaper w=null;
  int[] levels={140,169,170,175,180,170,169,165,160};
  for(int i=0;i<levels.length;i++){
   int c=levels[i];seed.eraseColor(Color.rgb(c,c,c));
   w=AmbientControlGlass.Wallpaper.videoFrame(seed,w);
   assertEquals("frame "+c,i>=4&&i<8,w.adaptive.light);
   assertEquals(!w.adaptive.light,w.channelPalette.dark);
   Intent page=new Intent().putExtra("poster-wallpaper-sample",w.image)
           .putExtra("poster-wallpaper-light",w.adaptive.light);
   AmbientControlGlass.Wallpaper child=AmbientControlGlass.wallpaper(page);
   assertEquals(w.channelPalette.textPrimary,child.channelPalette.textPrimary);
   assertEquals(w.adaptive.light,child.adaptive.light);
  }
  seed.eraseColor(0xffaaaaaa);
  assertTrue(AmbientControlGlass.Wallpaper.videoFrame(seed,null).adaptive.light);
  seed.recycle();
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void automaticPosterSharesPausedStillWithControlsAndSettings() throws Exception {
  AppleTvStyle.select(activity,true);
  AmbientStyle.select(activity,0);
  HomeStore store=new HomeStore(activity);store.reduceMotion(true);
  activity.getSharedPreferences("home_scenes",0).edit().putBoolean("aerial",true).commit();
  Bitmap seed=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);
  seed.eraseColor(0xff6289ab);
  String path=new java.io.File(activity.getFilesDir(),"paused164.png").getPath();
  try(java.io.FileOutputStream out=new java.io.FileOutputStream(path)){
   assertTrue(seed.compress(Bitmap.CompressFormat.PNG,100,out));
  }
  store.pictures(Collections.singletonList(path));store.background(path);
  Bitmap stale=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);stale.eraseColor(Color.WHITE);
  org.robolectric.util.ReflectionHelpers.setField(activity,"aerialPreview",stale);
  route("games");settle();settle();
  AmbientControlGlass.Wallpaper w=activity.controlWallpaper();
  assertNotNull(w); assertEquals("image:"+path,field("controlWallpaperKey"));
  assertSame(w.channelPalette,activity.posterStyle().palette);assertTrue(w.channelPalette.dark);
  for(String page:new String[]{"library","settings","games"}){
   route(page);settle();
   assertSame(w,activity.controlWallpaper());assertFalse(activity.controlGlass().light);
   android.widget.ImageView shown=(android.widget.ImageView)field("wallpaper");
   assertTrue(shown.getDrawable() instanceof android.graphics.drawable.BitmapDrawable);
   Bitmap visible=((android.graphics.drawable.BitmapDrawable)shown.getDrawable()).getBitmap();
   assertNotSame(stale,visible);assertEquals(0xff6289ab,visible.getPixel(0,0));
   assertEquals(w.channelPalette.focusRing,activity.controlGlass().ring);
   if(page.equals("settings")){
    PosterSettingsHub hub=(PosterSettingsHub)field("settingsHub");assertNotNull(hub);
    assertEquals(w.channelPalette.textPrimary,hub.INK);assertEquals(w.channelPalette.focusRing,hub.ACTIVE);
    assertEquals(w.channelPalette.canvas,hub.PAPER);
   }else assertSame(w.channelPalette,activity.posterStyle().palette);
  }
  org.robolectric.util.ReflectionHelpers.setField(activity,"aerialPreview",null);
  stale.recycle();seed.recycle();
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void automaticCloudSeaPreservesDarkSheetsAcrossSettingsRoutes() throws Exception {
  AppleTvStyle.select(activity,true);AmbientStyle.select(activity,0);
  HomeStore store=new HomeStore(activity);store.reduceMotion(true);store.background("");
  route("games");settle();
  AmbientControlGlass.Wallpaper coast=activity.controlWallpaper();
  assertEquals("coast",field("controlWallpaperKey"));assertNotNull(coast);
  assertTrue(coast.brightness<AmbientTokens.AUTO_COAST_LIGHT);
  assertFalse(coast.adaptive.light);assertTrue(coast.channelPalette.dark);
  assertSame(coast.channelPalette,activity.posterStyle().palette);
  assertFalse(activity.controlGlass().light);
  route("settings");settle();
  PosterSettingsHub hub=(PosterSettingsHub)field("settingsHub");
  assertSame(coast,activity.controlWallpaper());assertEquals(coast.adaptive.canvas,hub.PAPER);
  Intent child=AmbientControlGlass.child(activity,new Intent());
  assertTrue(AmbientControlGlass.enabled(child));
  AmbientControlGlass.Wallpaper copy=AmbientControlGlass.wallpaper(child);
  assertFalse(copy.adaptive.light);assertEquals(coast.adaptive.canvas,copy.adaptive.canvas);
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35)
 public void autoPosterChecksInterpolatedContrastAndRestoresTheOriginalLayer() throws Exception {
  AmbientStyle.select(activity,0);
  for(int fill:new int[]{0xff173959,0xffaed4e8}){
   Bitmap seed=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
   seed.eraseColor(fill);
   for(int y=0;y<9;y++){
    seed.setPixel(0,y,Color.WHITE);seed.setPixel(15,y,Color.BLACK);
    seed.setPixel(5,y,Color.BLUE);seed.setPixel(6,y,Color.YELLOW);
   }
   AmbientControlGlass.Wallpaper sample=new AmbientControlGlass.Wallpaper(seed);
   AmbientStyle s=new AmbientStyle(activity,960,540,true,sample.channelPalette);
   try{
    s.channelSample(sample,true);
    View layer=new View(activity);layer.layout(0,0,320,180);
    layer.setBackground(s.environment());s.bindGallerySurface(layer);s.showGallery(true);
    for(int backing:new int[]{Color.WHITE,Color.BLACK}){
     Bitmap frame=drawOver(layer,backing);
     for(int x=0;x<320;x++){
      int bg=frame.getPixel(x,96);
      assertTrue("text at "+x,AmbientFoundationTest.contrast(s.galleryMuted(),bg)>=4.5);
      assertTrue("ring at "+x,AmbientFoundationTest.contrast(s.palette.focusRing,bg)>=3);
     }
     frame.recycle();
    }
    s.showGallery(false);assertNull(layer.getForeground());assertEquals(255,layer.getBackground().getAlpha());
    assertSame(sample.channelGlass(),sample.channelGlass());
   }finally{s.motion.close();seed.recycle();}
  }
 }

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35)
 public void fixedMistSharesActualComposedBackgroundAndRestoresItsLayer() {
  AmbientStyle.select(activity,2);
  AmbientTokens.Palette mist=AmbientTokens.Palette.MIST;
  Bitmap seed=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
  try {
   for(int rgb : new int[]{0xff5d89b1,0xff98bcdf,Color.WHITE,Color.BLACK,0xff315677,Color.TRANSPARENT}){
    seed.eraseColor(rgb);
    for(int row=0;row<9;row++){
     seed.setPixel(0,row,Color.BLACK);
     seed.setPixel(1,row,Color.WHITE);
     seed.setPixel(2,row,Color.BLUE);
     seed.setPixel(3,row,Color.YELLOW);
    }
    AmbientControlGlass.Wallpaper sample=rgb==Color.TRANSPARENT ? null : new AmbientControlGlass.Wallpaper(seed);
    AmbientStyle game=new AmbientStyle(activity,1920,1080,true);
    AmbientStyle apps=new AmbientStyle(activity,1920,1080,true);
    try {
     game.channelSample(sample,true);
     apps.channelSample(sample,false);
     assertSame(mist,game.palette);
     assertSame(mist,apps.palette);
     assertFalse(game.sampledChannel());
     assertFalse(apps.sampledChannel());
     assertEquals(mist.textPrimary,game.headerInk());
     assertEquals(mist.textPrimary,game.footerInk());
     if(sample!=null){
      assertSame(sample.mistGlass(),sample.mistGlass());
      assertNotSame(sample.channelGlass(),sample.mistGlass());
     }
     View g=new View(activity),a=new View(activity);
     g.layout(0,0,320,180);a.layout(0,0,320,180);
     g.setBackground(game.environment());
     a.setBackground(apps.environment());
     game.bindGallerySurface(g);game.showGallery(true);
     apps.bindChannelSurface(a,true,true);
     for(int rgb2:new int[]{Color.BLACK,Color.WHITE}){
      Bitmap gameFrame=drawOver(g,rgb2),appsFrame=drawOver(a,rgb2);
      try {
       assertTrue("mist final background mismatch "+Integer.toHexString(rgb),gameFrame.sameAs(appsFrame));
       assertEquals(apps.headerInk(),game.headerInk());
       assertEquals(apps.footerInk(),game.footerInk());
       for(int y=0;y<180;y+=3)for(int x=0;x<320;x+=3){
        int color=appsFrame.getPixel(x,y);
        assertTrue(AmbientFoundationTest.contrast(mist.textPrimary,color)>=4.5);
        double contrast=AmbientFoundationTest.contrast(game.galleryMuted(),color);
        if(contrast<4.5) fail("muted "+contrast+" sample "+Integer.toHexString(rgb)+" pixel "+Integer.toHexString(color));
        assertTrue(AmbientFoundationTest.contrast(mist.focusRing,color)>=3);
       }
      }finally{gameFrame.recycle();appsFrame.recycle();}
     }
     game.showGallery(false);
     assertNull(g.getForeground());
     assertEquals(255,g.getBackground().getAlpha());
    }finally{game.motion.close();apps.motion.close();}
   }
  }finally{seed.recycle();}
 }

 // Run inside TvNavigationRecoveryTest. Inspect the layer that HomeActivity actually
 // installed. No manual calls to showGallery() or bindChannelSurface().
 private View installedChannelTint() throws Exception {
  android.view.ViewGroup root=(android.view.ViewGroup)field("root");
  int index=root.indexOfChild((View)field("wallpaper"));
  assertTrue(index>=0);
  View layer=root.getChildAt(index+1);
  assertEquals(root.getWidth(),layer.getWidth());assertEquals(root.getHeight(),layer.getHeight());
  assertTrue(layer.isAttachedToWindow());assertTrue(layer.isShown());
  return layer;
 }
 private void switchGameShelf() throws Exception {
  focus("game:view");assertTrue(tag("game:view").performClick());settle();
  assertEquals("game:view",focused());
 }
 private void prepareShelfScene(int theme,Integer color,boolean missing) throws Exception {
  AppleTvStyle.choose(activity,1);
  AmbientStyle.select(activity,theme);
  HomeStore store=new HomeStore(activity);store.reduceMotion(true);
  activity.getSharedPreferences("game_library",0).edit()
    .putString("discovered","[{\"id\":\"local-grid\",\"title\":\"横屏测试\",\"platform\":\"Switch\"}]")
    .putString("uri:local-grid","content://fixture/grid").putString("selected","local-grid").commit();
  route("home");
  if(color!=null || missing){
   java.io.File file=new java.io.File(activity.getFilesDir(),"grid-"+theme+"-"+color+".png");
   String path=file.getAbsolutePath();
   if(missing)assertFalse(file.exists());
   else{
    Bitmap sample=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
    try(java.io.FileOutputStream stream=new java.io.FileOutputStream(file)){
     sample.eraseColor(color);
     assertTrue(sample.compress(Bitmap.CompressFormat.PNG,100,stream));
     call("cacheControlWallpaper",new Class[]{String.class,Bitmap.class},"image:"+path,sample);
    }finally{sample.recycle();}
   }
   store.pictures(Collections.singletonList(path));store.background(path);
  }else store.background("");
  route("games");settle();
  assertEquals(missing,activity.controlWallpaper()==null);
  assertEquals(theme,AmbientStyle.selection(activity));
  assertTrue(tag("game:shelf") instanceof PosterGameList.Port);
  focus("game:card:local-grid");settle();
 }
 private void compareShelfScene(int theme,Integer color,boolean missing,boolean empty) throws Exception {
  prepareShelfScene(theme,color,missing);
  boolean shared=theme==0||theme==2;
  AmbientControlGlass.Wallpaper sample=activity.controlWallpaper();
  View list=installedChannelTint();
  AmbientStyle style=AmbientStyle.from(activity);
  assertTrue(style.channelVisible());assertNotNull(list.getForeground());
  Bitmap black=drawOver(list,Color.BLACK),white=drawOver(list,Color.WHITE);
  List<String> issues=new ArrayList<>();
  try{
   switchGameShelf();
   assertFalse(list.isAttachedToWindow());assertFalse(style.galleryVisible());
   assertNull(list.getForeground());assertEquals(255,list.getBackground().getAlpha());
   for(String phase:new String[]{"grid","apps","grid-return","list-return"}){
    if(phase.equals("grid-return"))route("games");
    if(empty && phase.equals("grid")){
     focus("game:category:favorites");assertTrue(tag(focused()).performClick());settle();
     assertEquals("0 / 0",((android.widget.TextView)tag("game:position")).getText().toString());
     assertNull(tag("game:card:local-grid"));
    }
    settle();
    boolean grid=phase.startsWith("grid"),apps=phase.equals("apps");
    assertEquals(apps?"library":"games",field("page"));
    if(!apps)assertEquals(phase,grid,tag("game:shelf") instanceof PosterGameGrid);
    assertSame(sample,activity.controlWallpaper());
    AmbientStyle active=AmbientStyle.from(activity);
    View tint=installedChannelTint();
    Bitmap b=drawOver(tint,Color.BLACK),w=drawOver(tint,Color.WHITE);
    try{
     boolean sameBlack=b.sameAs(black),sameWhite=w.sameAs(white);
     boolean visible=active.channelVisible() && tint.getForeground()!=null;
     System.out.println("SHELF phase="+phase+" theme="+theme+" color="+color+" missing="+missing+" empty="+empty+
        " visible="+visible+" black="+sameBlack+" white="+sameWhite+" alpha="+tint.getBackground().getAlpha());
     if(!visible)issues.add(phase+" inactive");
     if((shared||!apps)&&(!sameBlack||!sameWhite))issues.add(phase+" background mismatch");
     if(shared||!apps){
      assertEquals(style.palette.textPrimary,active.palette.textPrimary);
      assertEquals(style.palette.focusRing,active.palette.focusRing);
     }
     if(shared)for(Bitmap frame:new Bitmap[]{b,w})for(int y:new int[]{24,frame.getHeight()/2,frame.getHeight()-25}){
      int pixel=frame.getPixel(24,y);
      if(AmbientFoundationTest.contrast(active.palette.textPrimary,pixel)<4.5 ||
         AmbientFoundationTest.contrast(active.galleryMuted(),pixel)<4.5 ||
         AmbientFoundationTest.contrast(active.palette.focusRing,pixel)<3)issues.add(phase+" contrast at "+y);
     }
    }finally{b.recycle();w.recycle();}
    if(grid){
     if(phase.equals("grid"))route("library");
     else switchGameShelf();
     assertFalse(tint.isAttachedToWindow());assertFalse(active.galleryVisible());
     assertNull(tint.getForeground());assertEquals(255,tint.getBackground().getAlpha());
    }
   }
   route("home");assertFalse(AmbientStyle.from(activity).channelVisible());
  }finally{black.recycle();white.recycle();}
  assertTrue(issues.toString(),issues.isEmpty());
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void automaticGridSharesCoastWithListAndApps() throws Exception {compareShelfScene(0,null,false,false);}
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void automaticGridSharesBothWallpaperExtremes() throws Exception {
  for(int fill:new int[]{Color.BLACK,Color.WHITE})compareShelfScene(0,fill,false,false);
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void automaticGridSharesFallbackBeforeSampleArrives() throws Exception {compareShelfScene(0,null,true,false);}
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void automaticEmptyGridRetainsChannelSurface() throws Exception {compareShelfScene(0,null,false,true);}
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void mistGridSharesListAndAppsWithOrWithoutSample() throws Exception {
  compareShelfScene(2,null,false,false);compareShelfScene(2,null,true,false);
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void fixedGridKeepsEachListBackground() throws Exception {
  for(int theme:new int[]{1,3,4})compareShelfScene(theme,null,false,false);
 }

 private void supplyShelfSample(String key, int color) throws Exception {
  Bitmap incoming=Bitmap.createBitmap(16,9,Bitmap.Config.ARGB_8888);
  try{
   incoming.eraseColor(color);
   call("cacheControlWallpaper",new Class[]{String.class,Bitmap.class},key,incoming);
  }finally{incoming.recycle();}
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void automaticGridUsesLatestWallpaperAfterDelayedSamples() throws Exception {
  prepareShelfScene(0,null,true);
  switchGameShelf();
  String stale=(String)field("controlWallpaperKey");
  HomeStore store=new HomeStore(activity);
  String next=new java.io.File(activity.getFilesDir(),"pending-latest.png").getAbsolutePath();
  store.pictures(Collections.singletonList(next));store.background(next);
  route("library");route("games");
  String latest=(String)field("controlWallpaperKey");
  assertNotEquals(stale,latest);assertEquals("image:"+next,latest);
  assertNull(activity.controlWallpaper());assertTrue(tag("game:shelf") instanceof PosterGameGrid);
  AmbientStyle pending=AmbientStyle.from(activity);
  Bitmap before=drawOver(installedChannelTint(),Color.BLACK);
  try{
   supplyShelfSample(latest,Color.rgb(210,230,250));
   settle();settle();
   assertEquals("games",field("page"));assertTrue(tag("game:shelf") instanceof PosterGameGrid);
   AmbientStyle resolved=AmbientStyle.from(activity);
   AmbientControlGlass.Wallpaper chosen=activity.controlWallpaper();
   assertNotSame(pending,resolved);assertNotNull(chosen);
   assertTrue(resolved.sampledChannel());assertFalse(resolved.palette.dark);
   Bitmap shown=drawOver(installedChannelTint(),Color.BLACK);
   try{
    supplyShelfSample(stale,Color.BLACK);settle();settle();
    assertSame(chosen,activity.controlWallpaper());assertSame(resolved,AmbientStyle.from(activity));
    List<String> issues=new ArrayList<>();
    if(before.sameAs(shown))issues.add("no update");
    if(!resolved.channelVisible())issues.add("grid inactive");
    for(String state:new String[]{"stale","list","apps","return"}){
     if(state.equals("list"))switchGameShelf();
     if(state.equals("apps"))route("library");
     if(state.equals("return")){route("games");switchGameShelf();}
     assertEquals(state.equals("apps")?"library":"games",field("page"));
     if(!state.equals("apps"))assertEquals(!state.equals("list"),tag("game:shelf") instanceof PosterGameGrid);
     assertSame(chosen,activity.controlWallpaper());assertEquals(latest,field("controlWallpaperKey"));
     Bitmap observed=drawOver(installedChannelTint(),Color.BLACK);
     boolean same=observed.sameAs(shown);observed.recycle();
     if(!same)issues.add(state+" mismatch");
     System.out.println("DELAY phase="+state+" channel="+AmbientStyle.from(activity).channelVisible()+" same="+same);
    }
    assertTrue(issues.toString(),issues.isEmpty());
   }finally{shown.recycle();}
  }finally{before.recycle();}
 }

 private String addExitHintGame(int count) throws Exception {
  ApplicationInfo info=new ApplicationInfo();
  info.packageName=RetroGames.PACKAGE;info.enabled=true;info.dataDir="/data/user/0/"+info.packageName;
  ActivityInfo target=new ActivityInfo();target.applicationInfo=info;target.packageName=info.packageName;
  target.name=RetroGames.ACTIVITY;target.enabled=true;target.exported=true;
  android.content.pm.PackageInfo player=new android.content.pm.PackageInfo();
  player.applicationInfo=info;player.packageName=info.packageName;player.versionName="1.22.2";
  player.activities=new ActivityInfo[]{target};Shadows.shadowOf(activity.getPackageManager()).installPackage(player);
  android.net.Uri tree=android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:Games");
  activity.getContentResolver().takePersistableUriPermission(tree,Intent.FLAG_GRANT_READ_URI_PERMISSION);
  GameLocations.remember(activity,tree);
  RetroGames.Scan scan=new RetroGames.Scan(tree);
  EmulatorCompatibility rules=new EmulatorCompatibility(activity);
  for(int i=0;i<count;i++)scan.add(rules,"FC",
      android.provider.DocumentsContract.buildDocumentUriUsingTree(tree,"primary:Games/FC/星际旅行"+(count==1?"":i)+".nes"));
  RetroGames retro=activity.gameSection().library.retro;
  retro.publish(scan);
  return "game:card:"+retro.index().keySet().iterator().next();
 }
 private void checkGameFooter(String name,String expected,List<String> issues) throws Exception {
  settle();
  ArrayList<View> found=new ArrayList<>();
  activity.getWindow().getDecorView().findViewsWithText(found,"长按确",View.FIND_VIEWS_WITH_TEXT);
  assertEquals(name,1,found.size());
  android.widget.TextView note=(android.widget.TextView)found.get(0);
  String actual=note.getText().toString();
  if(!expected.equals(actual))issues.add(name+" "+actual);
  Rect rect=new Rect();
  assertTrue(name,note.getGlobalVisibleRect(rect));
  assertEquals(name,note.getHeight(),rect.height());
  assertEquals(name,note.getWidth(),rect.width());
  assertEquals(name,1,note.getLineCount());
  assertEquals(name,0,note.getLayout().getEllipsisCount(0));
  assertTrue(name,note.getLayout().getHeight()<=note.getHeight());
 }
 private void exerciseExitHint(boolean connected,float scale) throws Exception {
  PhoneRemoteAccessibility saved=PhoneRemoteAccessibility.connected;
  android.content.res.Resources res=activity.getResources();
  android.content.res.Configuration original=new android.content.res.Configuration(res.getConfiguration());
  try{
   android.content.res.Configuration cfg=new android.content.res.Configuration(original);
   cfg.fontScale=scale;res.updateConfiguration(cfg,res.getDisplayMetrics());
   PhoneRemoteAccessibility.connected=connected?Robolectric.buildService(PhoneRemoteAccessibility.class).get():null;
   String game=addExitHintGame(1),other="game:card:local-grid";
   prepareShelfScene(0,null,false);
   assertEquals(scale,AmbientStyle.from(activity).tokens.gamePanel().fontScale,.01f);
   String hint="      游戏中连按两次返回键退出";
   String list="↑ ↓  选择      ←  操作      →  搜索      确认  打开      长按确认  选项";
   String grid="第 1 / 1 页      方向键  选择      确定  打开      长按确定  选项      返回  栏目";
   List<String> issues=new ArrayList<>();
   checkGameFooter("list-switch",list,issues);
   focus(game);checkGameFooter("list-retro",list+hint,issues);
   switchGameShelf();assertTrue(tag("game:shelf") instanceof PosterGameGrid);
   checkGameFooter("grid-init",grid+hint,issues);
   focus(other);checkGameFooter("grid-switch",grid,issues);
   focus(game);checkGameFooter("grid-retro",grid+hint,issues);
   switchGameShelf();focus(other);checkGameFooter("list-return",list,issues);
   switchGameShelf();focus("game:category:favorites");assertTrue(tag(focused()).performClick());settle();
   ArrayList<View> empty=new ArrayList<>();
   activity.getWindow().getDecorView().findViewsWithText(empty,"长按确定可将游戏加入收藏",View.FIND_VIEWS_WITH_TEXT);
   assertEquals(1,empty.size());
   assertEquals("长按确定可将游戏加入收藏",((android.widget.TextView)empty.get(0)).getText().toString());
   assertTrue(issues.toString(),issues.isEmpty());
  }finally{
   PhoneRemoteAccessibility.connected=saved;
   res.updateConfiguration(original,res.getDisplayMetrics());
  }
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void gameExitHintFollowsListAndGridSelection() throws Exception {exerciseExitHint(true,1f);}
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-mdpi")
 public void gameExitHintStaysBriefWithoutRemote() throws Exception {exerciseExitHint(false,1f);}
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w560dp-h320dp-land-xxhdpi")
 public void gameExitHintFitsLargePhoneText() throws Exception {exerciseExitHint(false,1.5f);}

 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w560dp-h320dp-land-xxhdpi")
 public void gameExitHintKeepsThreeDigitPagesReadable() throws Exception {
  android.content.res.Resources res=activity.getResources();
  android.content.res.Configuration original=new android.content.res.Configuration(res.getConfiguration());
  try{
   android.content.res.Configuration cfg=new android.content.res.Configuration(original);
   cfg.fontScale=1.5f;res.updateConfiguration(cfg,res.getDisplayMetrics());
   assertNull(PhoneRemoteAccessibility.connected);
   addExitHintGame(1200);
   prepareShelfScene(0,null,false);
   GameSection owner=activity.gameSection();
   List<GameLibrary.Game> games=owner.posterRetro();
   assertEquals(1200,games.size());
   String last="game:card:"+games.get(games.size()-1).id;
   owner.posterState.anchors.put("all",last);
   switchGameShelf();focus(last);
   String afterPage=" / 101 页      方向键  选择      确定  打开      长按确定  选项      返回  栏目      游戏中连按两次返回键退出";
   List<String> issues=new ArrayList<>();
   checkGameFooter("grid-last","第 101"+afterPage,issues);
   dispatchDpad(android.view.KeyEvent.KEYCODE_DPAD_LEFT);
   checkGameFooter("grid-previous","第 100"+afterPage,issues);
   assertTrue(issues.toString(),issues.isEmpty());
  }finally{res.updateConfiguration(original,res.getDisplayMetrics());}
 }

 private void openUnifiedGames()throws Exception{
  AppleTvStyle.choose(activity,1);
  new HomeStore(activity).reduceMotion(true);
  activity.getSharedPreferences("game_library",0).edit()
      .putString("discovered","[{\"id\":\"local-a\",\"title\":\"A\",\"platform\":\"Switch\"},{\"id\":\"local-b\",\"title\":\"B\",\"platform\":\"Switch\"}]")
      .putString("uri:local-a","content://fixture/a").putString("uri:local-b","content://fixture/b").commit();
  route("games");
  focus("game:card:local-b");settle();
 }
 private void checkUnifiedGames(boolean grid,boolean stacked)throws Exception{
  assertNull(tag("game:viewport"));assertNull(tag("game:category:local"));
  assertNotNull(tag("game:category:source"));assertNotNull(tag("game:options"));
  assertTrue(grid?tag("game:shelf") instanceof PosterGameGrid:tag("game:shelf") instanceof PosterGameList.Port);
  assertEquals("game:card:local-b",activity.gameSection().posterState.card);
  if("game:view".equals(focused())){dispatchDpad(20);settle();}
  assertEquals("game:card:local-b",focused());
  for(String id:new String[]{"game:toolbar","game:view","game:card:local-b",grid?"game:position":"game:play"}){
   // Robolectric's outer ViewRoot retains the previous screen's crop after setQualifiers.
   // Check every measured ancestor through the newly sized decor, including the scroll offset.
   View item=tag(id);assertNotNull(id,item);assertTrue(id,item.isShown());
   Rect bounds=new Rect(0,0,item.getWidth(),item.getHeight());assertFalse(id,bounds.isEmpty());
   while(item.getParent() instanceof View){
    View parent=(View)item.getParent();
    // Classic's collapsed rail uses a negative end margin and translates the content.
    if("material:content".equals(item.getTag())){
     android.graphics.RectF screen=new android.graphics.RectF(bounds);
     item.getMatrix().mapRect(screen);screen.roundOut(bounds);
    }
    bounds.offset(item.getLeft()-parent.getScrollX(),item.getTop()-parent.getScrollY());
    assertTrue(id+" "+bounds,new Rect(0,0,parent.getWidth(),parent.getHeight()).contains(bounds));
    item=parent;
   }
  }
  if(!grid){
   View hero=(View)tag("game:hero").getParent(), panel=tag("game:glass");
   assertTrue(stacked?hero.getBottom()<=panel.getTop():hero.getRight()<=panel.getLeft());
  }
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w360dp-h640dp-port-xxhdpi")
 public void portraitUsesUnifiedPosterListAndGrid()throws Exception{
  openUnifiedGames();checkUnifiedGames(false,true);
  tag("game:view").performClick();settle();checkUnifiedGames(true,true);
  tag("game:view").performClick();settle();checkUnifiedGames(false,true);
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w640dp-h360dp-land-xxhdpi")
 public void posterRotationKeepsModernSelection()throws Exception{
  openUnifiedGames();checkUnifiedGames(false,false);
  RuntimeEnvironment.setQualifiers("w360dp-h640dp-port-xxhdpi");
  activity.onConfigurationChanged(activity.getResources().getConfiguration());settle();checkUnifiedGames(false,true);
  tag("game:view").performClick();settle();checkUnifiedGames(true,true);
  RuntimeEnvironment.setQualifiers("w640dp-h360dp-land-xxhdpi");
  activity.onConfigurationChanged(activity.getResources().getConfiguration());settle();checkUnifiedGames(true,false);
 }

 private void classicCatalog169(boolean portrait)throws Exception{
  new HomeStore(activity).reduceMotion(true);
  activity.getSharedPreferences("game_library",0).edit()
      .putString("discovered","[{\"id\":\"local-a\",\"title\":\"A\",\"platform\":\"Switch\"},{\"id\":\"local-b\",\"title\":\"B\",\"platform\":\"Switch\"}]")
      .putString("uri:local-a","content://fixture/a").putString("uri:local-b","content://fixture/b").commit();
  AmbientStyle.select(activity,4);
  activity.getSharedPreferences("material_home",0).edit().putInt("theme",2).apply();
  AppleTvStyle.choose(activity,AppleTvStyle.CLASSIC);
  call("render",new Class[]{});settle();
  assertTrue(tag("material:games").performClick());settle();
  assertEquals("game:category:all",focused());
  MaterialHome desktop=(MaterialHome)tag("material:container");
  assertEquals(desktop.style.text,((android.widget.TextView)tag("game:detail")).getCurrentTextColor());
  assertNull(activity.posterStyle());assertEquals(4,AmbientStyle.selection(activity));
  dispatchDpad(20);settle();dispatchDpad(20);settle();
  checkUnifiedGames(false,portrait);
  activity.onBackPressed();settle();assertEquals("game:category:all",focused());
  assertTrue(tag("game:view").performClick());settle();checkUnifiedGames(true,portrait);
  assertTrue(tag("game:category:favorites").performClick());settle();
  assertEquals("game:category:favorites",focused());assertNull(tag("game:card:local-b"));
  assertTrue(tag("game:category:all").performClick());settle();
  dispatchDpad(20);settle();checkUnifiedGames(true,portrait);
  assertNull(tag("material:nav-classic"));assertEquals("home",field("page"));
  activity.gameSection().library.markReturn(System.currentTimeMillis());
  activity.onNewIntent(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME));settle();settle();
  assertEquals("games",((MaterialHome)tag("material:container")).position.section);
  checkUnifiedGames(true,portrait);
  activity.onBackPressed();settle();assertEquals("game:category:all",focused());
 }
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w1920dp-h1080dp-land-mdpi")
 public void classicWideCatalog()throws Exception{classicCatalog169(false);}
 @Test @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=35,qualifiers="w360dp-h640dp-port-xxhdpi")
 public void classicPortraitCatalog()throws Exception{classicCatalog169(true);}
}
