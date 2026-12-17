package local.yueban.independent;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Looper;
import android.widget.ImageView;
import java.io.*;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28)
public class GameReleaseArtTest {
 @Test public void legacyNameIndexKeepsAliasesWithoutExposingSourceMaterial() throws Exception {
  String id = "01007EF00011E000";
  JSONObject previous = new JSONObject().put(id, new JSONObject()
      .put("title", "First")
      .put("aliases", new org.json.JSONArray().put("Alternate"))
      .put("cover", "old")
      .put("hero", "legacy")
      .put("overview", "promotion"));
  JSONObject offline = new JSONObject();
  GameMetadata.mergeSavedNames(offline, previous);
  GameMetadata index = new GameMetadata(offline);
  assertEquals(id, index.match("Alternate"));
  assertEquals("First", index.record(id).getString("title"));
  assertFalse(index.record(id).has("cover"));
  assertFalse(index.record(id).has("hero"));
  assertFalse(index.record(id).has("overview"));
  assertEquals("promotion", previous.getJSONObject(id).getString("overview"));
 }
 @Test public void automaticCacheIsReadableAndImportedArtSurvivesMatching() throws Exception {
  Context context=RuntimeEnvironment.getApplication();
  String key="auto-01007EF00011E000-cover";
  File dir=new File(context.getFilesDir(),"game-metadata-v1");dir.mkdirs();
  try(FileOutputStream out=new FileOutputStream(new File(dir,key+".jpg"))){out.write(7);}
  try(InputStream cached=GameImageLoader.openLocal(context,key)){assertEquals(7,cached.read());}
  GameLibrary library=new GameLibrary(context);GameLibrary.Game game=GameLibrary.GAMES.get(0);
  String local="local-"+new String(new char[64]).replace('\0','a');
  library.localArt(game,local);library.metadata(game,"01007EF00011E000",new JSONObject().put("title","Test"),true);
  assertEquals(local,library.lookup(game.id).artKey);
 }

 @Test @Config(sdk=35) @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
 public void refocusingReusesTheCoverButPicksUpNewlyAvailableWideArt() throws Exception {
  ImageView target = new ImageView(RuntimeEnvironment.getApplication());
  GameLibrary.Game game = new GameLibrary.Game("local-cache-test", "Test", "", "PSP", "", true);
  byte[] cover = png(32, 64, Color.RED), hero = png(96, 48, Color.GREEN);
  AtomicInteger coverReads = new AtomicInteger();
  AtomicBoolean hasHero = new AtomicBoolean();
  try (GameImageLoader loader = new GameImageLoader("cover-cache-" + java.util.UUID.randomUUID(), key -> {
   if (key.equals(game.artKey + "-hero")) {
    if (!hasHero.get()) throw new FileNotFoundException(key);
    return new ByteArrayInputStream(hero);
   }
   if (!key.equals(game.artKey + "-cover")) throw new FileNotFoundException(key);
   coverReads.incrementAndGet();
   return new ByteArrayInputStream(cover);
  })) {
   Bitmap first = loadHero(loader, target, game);
   assertEquals(Color.RED, first.getPixel(0, 0));
   int initialReads = coverReads.get();
   assertTrue(initialReads > 0);
   assertSame(first, loadHero(loader, target, game));
   assertEquals("Refocusing a cover-only game must reuse decoded pixels", initialReads, coverReads.get());
   hasHero.set(true);
   Bitmap replacement = loadHero(loader, target, game);
   assertEquals(96, replacement.getWidth());
   assertEquals(48, replacement.getHeight());
   assertEquals(Color.GREEN, replacement.getPixel(0, 0));
   assertEquals(initialReads, coverReads.get());
  }
 }

 private Bitmap loadHero(GameImageLoader loader, ImageView target, GameLibrary.Game game) throws Exception {
  loader.hero(target, game, 0, null);
  Future<?> task = ReflectionHelpers.getField(loader, "heroTask");
  task.get(5, TimeUnit.SECONDS);
  Shadows.shadowOf(Looper.getMainLooper()).idle();
  return ((BitmapDrawable) target.getDrawable()).getBitmap();
 }

 private byte[] png(int width, int height, int color) {
  Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
  try {
   bitmap.eraseColor(color);
   ByteArrayOutputStream out = new ByteArrayOutputStream();
   assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
   return out.toByteArray();
  } finally {
   bitmap.recycle();
  }
 }
}
