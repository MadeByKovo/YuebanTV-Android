package local.yueban.independent;

import android.view.View;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;

@RunWith(org.robolectric.RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="w960dp-h540dp-land-mdpi",shadows=VisiblePosterDesktop.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class HomeNavigationTest {
 public static class TestHomeActivity extends HomeActivity { @Override public android.view.Display getDisplay(){return ((android.hardware.display.DisplayManager)getSystemService(android.content.Context.DISPLAY_SERVICE)).getDisplay(0);} }
 @org.junit.Before public void selectPoster(){AppleTvStyle.select(RuntimeEnvironment.getApplication(),true);}
 private String page(HomeActivity a)throws Exception{java.lang.reflect.Field f=HomeActivity.class.getDeclaredField("page");f.setAccessible(true);return (String)f.get(a);}
 private View nav(HomeActivity a,String id){return a.getWindow().getDecorView().findViewWithTag("nav:"+id);}
 @Test public void freshLaunchAndBackStayOnHome()throws Exception{
  ActivityController<? extends HomeActivity> c=Robolectric.buildActivity(TestHomeActivity.class).create().start().visible();
  HomeActivity a=c.get();
  try{
   assertEquals("home",page(a));
   assertNull(nav(a,"classic"));
   for(String enabled:java.util.Arrays.asList("home","games","library"))assertNotNull(nav(a,enabled));
   for(String retired:new String[]{"media","catalog","hongguo_history"})assertNull(nav(a,retired));
   openSettings(a);
   a.onBackPressed();
   assertEquals("home",page(a));
  }finally{c.stop().destroy();}
 }
 @Test public void configuredOrderStartupAndReturnAreApplied()throws Exception{
  NavigationPreferences p=new NavigationPreferences(RuntimeEnvironment.getApplication());
  p.replace(java.util.Arrays.asList("home","library","games"),"home");
  ActivityController<? extends HomeActivity> c=Robolectric.buildActivity(TestHomeActivity.class).create().start().visible();HomeActivity a=c.get();
  try{assertEquals("home",page(a));assertTrue(nav(a,"home").isSelected());android.view.ViewGroup tabs=(android.view.ViewGroup)nav(a,"home").getParent();assertEquals("nav:home",tabs.getChildAt(0).getTag());assertEquals("nav:library",tabs.getChildAt(1).getTag());nav(a,"library").performClick();assertEquals("library",page(a));a.onBackPressed();assertEquals("home",page(a));}finally{c.stop().destroy();}
 }
 @Test public void oldSavedPageFocusAndBackStackCannotRestoreRetiredSections()throws Exception{
  NavigationPreferences prefs=new NavigationPreferences(RuntimeEnvironment.getApplication());
  prefs.replace(java.util.Arrays.asList("library","home"),"library");
  android.os.Bundle saved=new android.os.Bundle();
  saved.putString("page","catalog");
  saved.putString("focus","nav:media");
  saved.putStringArrayList("history",new java.util.ArrayList<>(java.util.Arrays.asList("media","settings","hongguo_history","catalog")));
  saved.putBundle("mediaState",new android.os.Bundle());
  saved.putBundle("catalogState",new android.os.Bundle());
  ActivityController<TestHomeActivity> c=Robolectric.buildActivity(TestHomeActivity.class).create(saved).start().visible();
  try{
   HomeActivity a=c.get();
   assertEquals("library",page(a));
   assertTrue(nav(a,"library").isSelected());
   a.onBackPressed();
   assertEquals("settings",page(a));
   a.onBackPressed();
   assertEquals("library",page(a));
   android.os.Bundle roundTrip=new android.os.Bundle();
   c.saveInstanceState(roundTrip);
   assertFalse(roundTrip.containsKey("mediaState"));
   assertFalse(roundTrip.containsKey("catalogState"));
   assertFalse("nav:media".equals(roundTrip.getString("focus")));
   for(String entry:roundTrip.getStringArrayList("history"))assertFalse(NavigationPreferences.isRetiredPage(entry));
  }finally{c.stop().destroy();}
 }
 @Config(shadows=TvNavigationRecoveryTest.WindowFocusShadow.class)
 @Test public void retiredWatchFocusReturnsToAvailableControlInBothStyles()throws Exception{
  for(boolean apple:new boolean[]{false,true}){
   AppleTvStyle.select(RuntimeEnvironment.getApplication(),apple);
   android.os.Bundle saved=new android.os.Bundle();
   saved.putString("page","home");
   saved.putString("focus","home:watch");
   ActivityController<TestHomeActivity> c=Robolectric.buildActivity(TestHomeActivity.class).create(saved).start().visible().windowFocusChanged(true);
   try{
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    HomeActivity a=c.get();
    assertEquals("home",page(a));
    assertNotNull(a.getCurrentFocus());
    assertEquals(apple?"nav:home":"material:nav-home",a.getCurrentFocus().getTag());
    assertNull(a.getWindow().getDecorView().findViewWithTag("home:watch"));
   }finally{c.stop().destroy();}
  }
 }
 @Config(shadows=TvNavigationRecoveryTest.WindowFocusShadow.class)
 @Test public void repeatedConfirmKeepsGamesUntilDirectionChanges() throws Exception {
  NavigationPreferences prefs = new NavigationPreferences(RuntimeEnvironment.getApplication());
  prefs.replace(java.util.Arrays.asList("games","home","library"),"games");
  ActivityController<TestHomeActivity> controller = Robolectric.buildActivity(TestHomeActivity.class).create().start().visible();
  HomeActivity activity = controller.get();
  try {
   nav(activity,"games").performClick();
   assertTrue(nav(activity,"games").isFocused());
   nav(activity,"home").requestFocusFromTouch();
   for (int i=0;i<6;i++) {
    press(activity, android.view.KeyEvent.KEYCODE_ENTER);
    org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    assertEquals("games",page(activity));
    assertTrue(nav(activity,"games").isFocused());
   }
   press(activity, android.view.KeyEvent.KEYCODE_DPAD_RIGHT);
   assertEquals("nav:home",String.valueOf(activity.getCurrentFocus().getTag()));
   press(activity, android.view.KeyEvent.KEYCODE_DPAD_CENTER);
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   assertEquals("home",page(activity));
  } finally { controller.stop().destroy(); }
 }
 private void openSettings(HomeActivity activity)throws Exception{
  nav(activity,"settings").performClick();
  if(!"settings".equals(page(activity))){
   android.app.Dialog panel=org.robolectric.shadows.ShadowDialog.getLatestDialog();
   assertNotNull(panel);
   java.util.ArrayList<View> matches=new java.util.ArrayList<>();
   panel.getWindow().getDecorView().findViewsWithText(matches,"悦伴设置",View.FIND_VIEWS_WITH_TEXT);
   assertEquals(1,matches.size());
   matches.get(0).performClick();
  }
  assertEquals("settings",page(activity));
 }
 private void press(HomeActivity activity,int key) {
  activity.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN,key));
  activity.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP,key));
 }
 private android.app.AlertDialog shownDialog(){android.app.AlertDialog d=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertNotNull(d);assertTrue(d.isShowing());return d;}
 private void clickItem(String label){
  android.app.AlertDialog d=shownDialog();android.widget.ListView list=d.getListView();assertNotNull(list);
  for(int i=0;i<list.getAdapter().getCount();i++)if(label.equals(String.valueOf(list.getAdapter().getItem(i)))){list.performItemClick(null,i,i);return;}
  fail("Dialog item missing: "+label);
 }
 @Test public void settingsDialogsAddReorderChooseStartupRemoveAndResetWithoutChangingLibraries()throws Exception{
  new NavigationPreferences(RuntimeEnvironment.getApplication()).replace(java.util.Arrays.asList("library","home"),"library");
  ActivityController<? extends HomeActivity> c=Robolectric.buildActivity(TestHomeActivity.class).create().start().visible();HomeActivity a=c.get();
  android.content.SharedPreferences media=a.getSharedPreferences("media_sources",0),games=a.getSharedPreferences("game_library",0),progress=a.getSharedPreferences("quark_playback",0);
  media.edit().putBoolean("legacy_seed",true).putString("test_source","content://test/tree/films").commit();
  games.edit().putString("uri:test-game","content://test/tree/games/document/game.nsp").putLong("played:test-game",1234L).commit();
  progress.edit().putLong("test-film:position",4567L).commit();
  java.util.Map<String,?> beforeMedia=new java.util.HashMap<>(media.getAll()),beforeGames=new java.util.HashMap<>(games.getAll()),beforeProgress=new java.util.HashMap<>(progress.getAll());
  NavigationPreferences p=new NavigationPreferences(a);
  try{
   openSettings(a);
   View decor=a.getWindow().getDecorView();
   org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   decor.findViewWithTag("settings:category:0").performClick();
   decor.findViewWithTag("setting:navigation").performClick();
   clickItem("＋ 添加页面");clickItem("游戏");assertEquals(java.util.Arrays.asList("library","home","games"),p.pages());
   clickItem("3. 游戏");clickItem("设为启动页");assertEquals("games",p.startup());
   clickItem("3. 游戏 · 启动页");clickItem("向前移动");assertEquals(java.util.Arrays.asList("library","games","home"),p.pages());
   clickItem("2. 游戏 · 启动页");clickItem("从导航移除");assertEquals(java.util.Arrays.asList("library","home"),p.pages());assertEquals("home",p.startup());
   clickItem("＋ 添加页面");assertEquals(2,shownDialog().getListView().getCount());clickItem("串流");
   assertEquals(java.util.Arrays.asList("library","home","pcstream"),p.pages());
   clickItem("3. 串流");clickItem("从导航移除");assertEquals(java.util.Arrays.asList("library","home"),p.pages());
   clickItem("＋ 添加页面");assertEquals(2,shownDialog().getListView().getCount());clickItem("游戏");
   clickItem("3. 游戏");clickItem("设为启动页");
   clickItem("恢复为仅应用首页");shownDialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(java.util.Arrays.asList("library","home","games"),p.pages());assertEquals("games",p.startup());
   clickItem("恢复为仅应用首页");shownDialog().getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals(java.util.Arrays.asList("library"),p.pages());assertEquals("library",p.startup());
   shownDialog().getButton(android.app.AlertDialog.BUTTON_NEGATIVE).performClick();org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
   for(int i=0;i<4&&!"library".equals(page(a));i++)a.onBackPressed();assertEquals("library",page(a));assertNotNull(nav(a,"library"));assertNull(nav(a,"games"));assertNull(nav(a,"media"));
   assertEquals(beforeMedia,media.getAll());assertEquals(beforeGames,games.getAll());assertEquals(beforeProgress,progress.getAll());
  }finally{android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();if(dialog!=null)dialog.dismiss();c.stop().destroy();}
 }

}
