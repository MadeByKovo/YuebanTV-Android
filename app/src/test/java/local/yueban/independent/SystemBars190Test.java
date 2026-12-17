package local.yueban.independent;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import static org.junit.Assert.*;
import static local.yueban.independent.SystemBarsShell.*;
import static local.yueban.independent.SystemBarsPolicy.HIDDEN;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w960dp-h540dp-land-mdpi")
public class SystemBars190Test {
 private static final String KEY="policy_control",GET="settings get global "+KEY,
   PUT="settings put global "+KEY+" '",DELETE="settings delete global "+KEY;
 private static final String CUSTOM="immersive.navigation=apps,-local.example:immersive.status=com.demo";
 SharedPreferences prefs;
 List<String> writes=new ArrayList<>();
 String system;
 boolean ignore;
 SystemBarsPolicy.Store store;
 @Before public void setup(){
  prefs=RuntimeEnvironment.getApplication().getSharedPreferences("global_system_bars",0);
  assertTrue(prefs.edit().clear().commit());
  store=SystemBarsPolicy.wireless(command->{
   if(command.equals(GET))return PermissionShellOutput.completed(String.valueOf(system)+"\r\nYUEBAN_PERMISSION_EXIT:0\r\n");
   assertTrue(prefs.getBoolean("saved",false));
   writes.add(command);
   if(ignore)return "";
   if(command.equals(DELETE))system=null;
   else {
    assertTrue(command.startsWith(PUT)&&command.endsWith("'"));
    system=command.substring(PUT.length(),command.length()-1);
   }
   return "";
  });
 }
 String act(int op,String inspected)throws Exception{
  return SystemBarsClient.apply(prefs,op,inspected,(code,expected,desired)->
    code==STATUS?store.read():SystemBarsPolicy.change(store,expected,desired));
 }
 void refuses(int op,String inspected)throws Exception{
  try{act(op,inspected);fail("Expected operation to be rejected");}
  catch(IllegalArgumentException|IllegalStateException ok){}
 }
 @Test public void inspectDoesNotWrite()throws Exception{
  assertNull(act(STATUS,null));assertTrue(writes.isEmpty());assertTrue(prefs.getAll().isEmpty());
 }
 @Test public void absentEnableRestoreReenable()throws Exception{
  assertEquals(HIDDEN,act(ENABLE,null));assertEquals(PUT+HIDDEN+"'",writes.get(0));
  assertNull(act(RESTORE,HIDDEN));assertEquals(DELETE,writes.get(1));assertTrue(prefs.getAll().isEmpty());
  assertEquals(HIDDEN,act(ENABLE,null));assertEquals(3,writes.size());assertTrue(prefs.getBoolean("saved",false));
 }
 @Test public void customRestoresExactly()throws Exception{
  system=CUSTOM;act(ENABLE,CUSTOM);assertEquals(CUSTOM,prefs.getString("original",null));
  act(ENABLE,HIDDEN);assertEquals(1,writes.size());
  assertEquals(CUSTOM,act(RESTORE,HIDDEN));assertEquals(PUT+CUSTOM+"'",writes.get(1));
 }
 @Test public void emptyIsDifferentFromAbsent()throws Exception{
  system="";act(ENABLE,"");assertEquals("",act(RESTORE,HIDDEN));assertEquals(PUT+"'",writes.get(1));
 }
 @Test public void preexistingGlobalHiddenNotOwned()throws Exception{
  system=HIDDEN;act(ENABLE,HIDDEN);refuses(RESTORE,HIDDEN);assertTrue(prefs.getAll().isEmpty());assertTrue(writes.isEmpty());
 }
 @Test public void externalChangeBeforeConfirm()throws Exception{
  system=CUSTOM;refuses(ENABLE,null);assertTrue(prefs.getAll().isEmpty());assertTrue(writes.isEmpty());
 }
 @Test public void externalChangeBeforeWrite()throws Exception{
  system=CUSTOM;
  try{SystemBarsPolicy.change(store,null,HIDDEN);fail();}catch(IllegalStateException expected){}
  assertTrue(writes.isEmpty());
 }
 @Test public void externalChangeAfterEnable()throws Exception{
  act(ENABLE,null);system=CUSTOM;refuses(RESTORE,CUSTOM);assertEquals(1,writes.size());
  assertEquals(CUSTOM,system);act(ENABLE,CUSTOM);assertEquals(CUSTOM,act(RESTORE,HIDDEN));
 }
 @Test public void failedReadbackKeepsOriginal()throws Exception{
  system=CUSTOM;act(ENABLE,CUSTOM);ignore=true;refuses(RESTORE,HIDDEN);
  assertEquals(CUSTOM,prefs.getString("original",null));ignore=false;assertEquals(CUSTOM,act(RESTORE,HIDDEN));
 }
 @Test public void unconfirmedEnableDoesNotReportSuccess()throws Exception{
  ignore=true;refuses(ENABLE,null);assertTrue(prefs.getBoolean("saved",false));assertNull(system);
 }
 @Test public void rejectsUnrecognizedPolicy()throws Exception{
  for(String s:new String[]{"a\nb","error: invalid","x'","x;","a\rb"}){
   system=s;refuses(ENABLE,s);
   try{store.write(s);fail();}catch(IllegalArgumentException|IllegalStateException ok){}
  }
  assertTrue(writes.isEmpty());assertTrue(prefs.getAll().isEmpty());
 }
 @Test public void noPairShowsManualPairingWithoutMutation(){
  try(var c=Robolectric.buildActivity(ScreenSettingsActivity.class).setup()){
   View row=c.get().getWindow().getDecorView().findViewWithTag("全局上下栏自动隐藏");
   assertTrue(row.isFocusable()&&row.isClickable()&&row.performClick());
   AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
   assertTrue(dialog.isShowing());assertEquals("无线调试配对",dialog.getButton(-3).getText().toString());
   dialog.dismiss();assertTrue(prefs.getAll().isEmpty());
  }
 }
 @Test public void promptsFollowOwnership()throws Exception{
  try(var c=Robolectric.buildActivity(ScreenSettingsActivity.class).setup()){
   var controls=new SystemBarsSettings(c.get(),()->true,v->{});
   var method=SystemBarsSettings.class.getDeclaredMethod("showBarsDialog",boolean.class,boolean.class,boolean.class);
   method.setAccessible(true);
   for(int i=0;i<3;i++){
    method.invoke(controls,i!=0,i==1,false);
    AlertDialog dialog=(AlertDialog)ShadowDialog.getLatestDialog();
    if(i==2)assertFalse(dialog.getButton(-1).isShown());
    else assertEquals(i==0?"开启自动隐藏":"恢复开启前设置",dialog.getButton(-1).getText().toString());
    dialog.dismiss();
   }
   assertTrue(prefs.getAll().isEmpty());
  }
 }
}
