package local.yueban.independent;

import android.app.Activity;
import android.view.View;
import android.widget.*;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28)
public class TvHomeStyleTest {
 @Test public void phoneCoverPortraitAndMultiWindowKeepExistingPresentation(){
  assertFalse(TvHomeStyle.eligible(false,false,false,960,540));
  assertFalse(TvHomeStyle.eligible(true,true,false,960,540));
  assertFalse(TvHomeStyle.eligible(true,false,true,960,540));
  assertFalse(TvHomeStyle.eligible(true,false,false,540,960));
  assertTrue(TvHomeStyle.eligible(true,false,false,960,540));
  assertTrue(TvHomeStyle.eligible(true,false,false,960,640));
 }
 @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void television169KeepsAllDestinationsAndFits(){ClassicDesktopLayoutTest.checkLayout(864,486);}
 @Test @Config(qualifiers="w960dp-h640dp-land-mdpi") public void television32KeepsAllDestinationsAndFits(){ClassicDesktopLayoutTest.checkLayout(864,576);}
 @Test @Config(qualifiers="w960dp-h540dp-land-mdpi") public void phoneLandscapeDoesNotAcquireDock(){assertFalse(TvHomeStyle.eligible(false,false,false,864,486));ClassicDesktopLayoutTest.checkLayout(864,486);}
}
