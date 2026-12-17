package local.yueban.independent;
import android.content.res.Configuration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class ScreenWindowConfigurationTest {
 @Test public void repeatedResizeDoesNotCompoundDensity(){
  Configuration c=new Configuration();c.densityDpi=320;c.fontScale=1.2f;
  for(int i=0;i<20;i++)c=ScreenPreferences.forWindow(c,1920,1080,320,130);
  assertEquals(416,c.densityDpi);assertEquals(738,c.screenWidthDp);assertEquals(415,c.screenHeightDp);assertEquals(1.2f,c.fontScale,0.001f);
 }
 @Test public void splitBoundsReplaceFullScreenDimensions(){Configuration c=new Configuration();c.screenWidthDp=960;c.screenHeightDp=540;Configuration split=ScreenPreferences.forWindow(c,640,1080,320,100);assertEquals(320,split.screenWidthDp);assertEquals(540,split.screenHeightDp);}
 @Test public void rotationAndRestoringScaleUsePhysicalWindow(){Configuration c=new Configuration();c=ScreenPreferences.forWindow(c,1920,1080,320,130);c=ScreenPreferences.forWindow(c,1080,1920,320,100);assertEquals(320,c.densityDpi);assertEquals(540,c.screenWidthDp);assertEquals(960,c.screenHeightDp);}
 @Test public void explicitLegacyMarginIsRetainedUntilUserChoosesNewOne(){
  android.content.Context context=org.robolectric.RuntimeEnvironment.getApplication();
  android.content.SharedPreferences legacy=context.getSharedPreferences("home",0),current=ScreenPreferences.prefs(context);
  legacy.edit().clear().commit();current.edit().clear().commit();assertEquals(3,ScreenPreferences.safeArea(context));
  legacy.edit().putInt("safe_area",5).commit();assertEquals(5,ScreenPreferences.safeArea(context));
  current.edit().putInt("safe_area",3).commit();assertEquals(3,ScreenPreferences.safeArea(context));
  legacy.edit().clear().commit();current.edit().clear().commit();
 }

 @Test public void mirroredResolutionRoundTripUsesOneScale(){
  Configuration c=new Configuration();c.fontScale=1.15f;
  for(int width:new int[]{1920,1280,1920,3840,1280,1920}){
   int height=width*9/16;
   c=ScreenPreferences.forWindow(c,width,height,ScreenPreferences.mirrorDensity(width),100);
   // Android uses integer DPI. At 720p, 213 dpi gives 962 x 541 dp.
   assertEquals(width==1280?213:width==1920?320:640,c.densityDpi);
   assertEquals(width==1280?962:960,c.screenWidthDp);
   assertEquals(width==1280?541:540,c.screenHeightDp);
   assertEquals(1.15f,c.fontScale,0.001f);
  }
  assertEquals(320,c.densityDpi);
 }
 @Test public void mirroredScaleDoesNotAccumulateOnReturn(){
  Configuration c=new Configuration();
  for(int dpi:new int[]{480,320,213,142,320}){
   c.densityDpi=dpi;
   c=ScreenPreferences.forWindow(c,1280,720,ScreenPreferences.mirrorDensity(1280),115);
   assertEquals(245,c.densityDpi);
  }
 }
}
