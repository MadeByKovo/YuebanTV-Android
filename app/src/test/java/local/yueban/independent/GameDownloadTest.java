package local.yueban.independent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.json.JSONObject;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class GameDownloadTest {
 @Test public void legacyCacheDoesNotRemoveDownloadLinks() throws Exception {
  String id="01007EF00011E000";
  JSONObject r=GameMetadata.get(RuntimeEnvironment.getApplication()).record(id);
  assertEquals(3,r.length());
  assertTrue(r.getString("title").contains("曠野之息"));
  assertTrue(r.getJSONArray("aliases").length()>0);
  assertTrue(r.has("genre"));
  JSONObject current=new JSONObject().put(id,r);
  String before=current.toString();
  // Synthetic legacy record used by the parser test only. No network access.
  r=new JSONObject().put("title","legacy")
       .put("cover","https://img-eshop.cdn.nintendo.net/fixture-cover")
       .put("hero","https://img-eshop.cdn.nintendo.net/fixture-hero")
       .put("descriptionRange",new org.json.JSONArray().put(1).put(2).put(3));
  String other="01000000000000FF";
  GameMetadata.mergeSavedNames(current,new JSONObject().put(id,r));
  assertEquals(before,current.toString());
  GameMetadata.mergeSavedNames(current,new JSONObject().put(other,r));
  assertEquals("legacy",current.getJSONObject(other).getString("title"));
  for(String key:new String[]{id,other})for(String field:new String[]{"cover","hero","descriptionRange"})
   assertFalse(field,current.getJSONObject(key).has(field));
  JSONObject data=new JSONObject().put(id,r);
  String legacyBefore=data.toString();
  GameMetadata.mergeSavedNames(data,new JSONObject().put(id,new JSONObject().put("title","old")));
  assertEquals(legacyBefore,data.toString());
  for(String kind:new String[]{"cover","hero"})assertTrue(GameMetadata.allowed(new java.net.URL(data.getJSONObject(id).getString(kind))));
  assertEquals(3,r.getJSONArray("descriptionRange").length());
  assertFalse(GameMetadata.allowed(new java.net.URL("https://nintendo.net.example.org/a")));
 }
 @Test public void lateDownloadsCannotReplaceManualChanges() throws Exception {
  GameLibrary lib=new GameLibrary(RuntimeEnvironment.getApplication());
  GameLibrary.Game g=GameLibrary.GAMES.get(0);
  String id="01007EF00011E000";
  lib.metadata(g,id,new JSONObject().put("title","sample"),false);
  assertFalse(lib.saveDownloadedOverview(g,"01007EF00011F000","other"));
  assertTrue(lib.saveDownloadedOverview(g,id,"first"));
  assertFalse(lib.saveDownloadedOverview(g,id,"second"));
  lib.editText(g,"handwritten","");
  assertFalse(lib.saveDownloadedOverview(g,id,"late"));
  assertEquals("",lib.overview(g));
 }
}
