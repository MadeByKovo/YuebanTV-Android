package local.yueban.independent;
import android.content.Context;
import android.content.res.Configuration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@org.robolectric.annotation.Config(sdk=35)
public class ScreenPreferencesTest {
 @Test public void densityUsesActualAvailableWindowAndPreservesFontScale(){Configuration c=new Configuration();c.densityDpi=320;c.screenWidthDp=960;c.screenHeightDp=640;c.smallestScreenWidthDp=640;c.fontScale=1.2f;Configuration adjusted=ScreenPreferences.adjusted(c,130);assertEquals(416,adjusted.densityDpi);assertEquals(738,adjusted.screenWidthDp);assertEquals(492,adjusted.screenHeightDp);assertEquals(1.2f,adjusted.fontScale,0.001);assertEquals(320,c.densityDpi);}
 @Test public void badScaleDoesNotCreateUnusableWindow(){assertEquals(100,ScreenPreferences.validScale(0));assertEquals(100,ScreenPreferences.validScale(Integer.MAX_VALUE));assertEquals(85,ScreenPreferences.validScale(85));}
 @Test public void storedMarginIsBounded(){Context c=RuntimeEnvironment.getApplication();ScreenPreferences.prefs(c).edit().putInt("safe_area",300).commit();assertEquals(8,ScreenPreferences.safeArea(c));ScreenPreferences.prefs(c).edit().putInt("safe_area",-10).commit();assertEquals(0,ScreenPreferences.safeArea(c));ScreenPreferences.prefs(c).edit().clear().commit();}
 @Test public void commandResultCannotConfirmAnotherRequest(){String token="0123456789abcdef0123456789abcdef";assertEquals("CONFIRMED auto",DisplayControl.payload(token+" OK CONFIRMED auto",token));assertNull(DisplayControl.payload("fedcba9876543210fedcba9876543210 OK CONFIRMED auto",token));assertNull(DisplayControl.payload(token+" ERROR late",token));assertNull(DisplayControl.payload(" OK CONFIRMED auto",""));}
 @Test public void coverCanvasIsStableAcrossSamsungCompatibilityWindows(){
  Configuration c=new Configuration();c.fontScale=1.15f;c.densityDpi=320;
  Configuration nativeWindow=ScreenPreferences.forDisplayWindow(c,748,720,320,100,true);
  Configuration compatibility=ScreenPreferences.forDisplayWindow(c,1282,1234,320,100,true);
  assertEquals(400,nativeWindow.screenWidthDp);assertEquals(400,compatibility.screenWidthDp);
  assertEquals(nativeWindow.screenHeightDp,compatibility.screenHeightDp);
  assertEquals(1.15f,compatibility.fontScale,0.001f);
 }
 @Test public void coverScaleHonorsPreferenceAndDoesNotAccumulate(){
  Configuration c=new Configuration();c.fontScale=1f;
  Configuration first=ScreenPreferences.forDisplayWindow(c,1282,1234,320,115,true);
  Configuration repeated=ScreenPreferences.forDisplayWindow(first,1282,1234,first.densityDpi,115,true);
  assertEquals(348,first.screenWidthDp);assertEquals(first.densityDpi,repeated.densityDpi);
  assertEquals(first.screenWidthDp,repeated.screenWidthDp);
  assertEquals(400,ScreenPreferences.forDisplayWindow(repeated,1282,1234,320,100,true).screenWidthDp);
 }
 @Test public void innerAndExternalWindowsKeepNativeDensity(){
  Configuration c=new Configuration();c.fontScale=1f;
  Configuration actual=ScreenPreferences.forDisplayWindow(c,1920,1080,240,100,false);
  assertEquals(240,actual.densityDpi);assertEquals(1280,actual.screenWidthDp);assertEquals(720,actual.screenHeightDp);
 }
}
