package local.yueban.independent;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import android.content.*;
import org.json.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class SetupContinuityTest {
 @Test public void privateSetupRoutes() throws Exception {
  Context app=RuntimeEnvironment.getApplication();
  for(String name:new String[]{"GameComponentDownloadActivity","GameInstallPanel","EdenConfiguration","EdenSetupActivity","EdenSetupPanel","EdenSetupImport","EdenDriverPackage"})
   assertThrows(ClassNotFoundException.class,()->Class.forName("local.yueban.independent."+name));
  assertThrows(java.io.FileNotFoundException.class,()->app.getAssets().open("eden-731b-driver.sh"));
  assertTrue(BuildConfig.USER_MANAGED_THIRD_PARTY_APPS);
  assertEquals("",BuildConfig.CLASSIC_COMPANION_DOWNLOAD_URL);
 }
 @Test public void combinedGuide() throws Exception {
  Context app=RuntimeEnvironment.getApplication();
  JSONArray topics=new JSONArray(okio.Okio.buffer(okio.Okio.source(app.getAssets().open("remote-guide.json"))).readUtf8());
  JSONObject byId=new JSONObject();
  for(int i=0;i<topics.length();i++){JSONObject t=topics.getJSONObject(i);byId.put(t.getString("id"),t);}
  assertEquals(11,topics.length());assertEquals(11,byId.length());
  assertFalse(byId.has("classic"));
  for(String id:new String[]{"start","access","launcher","wireless","pair","hdmi","games","media","bluetooth","personal"})
   assertTrue(id,byId.has(id));
  assertFalse(byId.has("activate"));
  JSONObject manager=byId.getJSONObject("shizuku");
  assertTrue(manager.getBoolean("selfInstall"));
  assertTrue(manager.getString("title").contains("可选"));
  JSONArray steps=manager.getJSONArray("pages");
  assertEquals(1,steps.length());
  assertTrue(steps.getJSONObject(0).getString("action").isEmpty());
  assertTrue(steps.getJSONObject(0).getString("text").contains("自行安装"));
  assertTrue(byId.has("wireless"));
  String page=okio.Okio.buffer(okio.Okio.source(app.getAssets().open("phone-remote.html"))).readUtf8();
  assertTrue(page.contains("request('shizukuState')"));
  for(String denied:new String[]{"installShizuku","activateDisplayHelper"}){
   assertFalse(page.contains(denied));assertFalse(topics.toString().contains(denied));
  }
  assertTrue(page.contains("sharedHdmiState") && page.contains("sharedHdmiEnable"));
  for(String id:new String[]{"edenInstall","eden","verifyEden"}){
   assertFalse(byId.has(id));
   assertFalse(page.contains(id));
  }
  assertTrue(byId.getJSONObject("media").getJSONArray("pages").length()>=2);
  assertTrue(byId.getJSONObject("games").getJSONArray("pages").length()>=2);
  assertTrue(byId.has("hdmi") && byId.has("pair"));
 }
 @Test @Config(shadows=PublicClassicCompanionTest.SocketlessServer.class)
 public void oldControllerCannotReopenSetupOrReadConfiguration() throws Exception {
  android.app.Application app=RuntimeEnvironment.getApplication();
  PhoneRemoteHost host=new PhoneRemoteHost(app);
  PhoneSetupServer server=new PhoneSetupServer(app,null,false,host);
  org.robolectric.util.ReflectionHelpers.setField(host,"server",server);
  org.robolectric.util.ReflectionHelpers.setField(host,"visiblePairingScreens",1);
  String invite=android.net.Uri.parse(host.invitation()).getFragment();
  String auth="Bearer "+host.handle(server,"pair","Bearer "+invite,new JSONObject()).getString("token");
  for(String id:new String[]{"edenInstall","eden","classic","verifyEden"}){
   assertThrows(PhoneSetupConfig.InputError.class,()->host.handle(server,"guideOpen",auth,new JSONObject().put("target",id)));
   assertNull(org.robolectric.Shadows.shadowOf(app).getNextStartedActivity());
  }
  assertThrows(PhoneSetupConfig.InputError.class,()->host.handle(server,"verifyEden",auth,new JSONObject()));
  assertNull(org.robolectric.Shadows.shadowOf(app).getNextStartedActivity());
  JSONObject state=host.handle(server,"guideState",auth,new JSONObject());
  assertFalse(state.has("eden"));
  JSONObject tasks=state.getJSONObject("tasks");
  assertFalse(tasks.has("edenInstall")||tasks.has("eden"));
  assertTrue(tasks.has("games"));
  host.handle(server,"guideOpen",auth,new JSONObject().put("target","bluetooth"));
  assertEquals(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS,org.robolectric.Shadows.shadowOf(app).getNextStartedActivity().getAction());
 }
}
