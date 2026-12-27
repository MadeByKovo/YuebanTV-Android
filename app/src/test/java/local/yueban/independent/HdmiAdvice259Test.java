package local.yueban.independent;

import android.hardware.display.DisplayManager;
import android.view.Display;
import java.lang.reflect.Method;
import java.util.Collections;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDisplayManager;
import static org.junit.Assert.*;

/** Timing advice only. These fixtures do not verify panel geometry, hotplug or physical output. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class HdmiAdvice259Test {
    private static final double WIDE = 16.0 / 9;

    private Display.Mode mode(int id, int w, int h, float rate) throws Exception {
        return Display.Mode.class.getConstructor(int.class,int.class,int.class,float.class)
                .newInstance(id,w,h,rate);
    }

    private Display.Mode request(Display.Mode current, double ratio, Display.Mode... candidates) {
        return HdmiAdvice.recommend(current,candidates,ratio,true,Collections.emptySet());
    }

    @Test public void stableUhdDoesNotFollowLegacyLargestPixelChoice() throws Exception {
        int id = ShadowDisplayManager.addDisplay("w3840dp-h2160dp-land-mdpi",2);
        try {
            Display.Mode uhd = mode(0,3840,2160,60);
            Display.Mode cinema = mode(1,4096,2160,60);
            ShadowDisplayManager.setSupportedModes(id,uhd,cinema);
            Display sink = RuntimeEnvironment.getApplication().getSystemService(DisplayManager.class).getDisplay(id);
            Method automatic = MirrorSettings.class.getDeclaredMethod("automatic",Display.class);
            automatic.setAccessible(true);
            assertEquals(4096,((Display.Mode)automatic.invoke(null,sink)).getPhysicalWidth());
            assertNull(HdmiAdvice.recommend(uhd,sink.getSupportedModes(),WIDE,false,Collections.emptySet()));
            assertNull(request(uhd,WIDE,sink.getSupportedModes()));
        } finally {
            ShadowDisplayManager.removeDisplay(id);
        }
    }

    @Test public void onlyRequestedWideCorrectionPrefersUhdThenFullHd() throws Exception {
        Display.Mode cinema = mode(1,4096,2160,60);
        Display.Mode hd = mode(2,1920,1080,60);
        Display.Mode uhd = mode(3,3840,2160,30);
        Display.Mode[] list = {hd,cinema,uhd};
        assertNull(HdmiAdvice.recommend(cinema,list,WIDE,false,Collections.emptySet()));
        assertSame(uhd,request(cinema,WIDE,list));
        assertSame(hd,request(cinema,WIDE,hd,cinema));
        assertNull(request(cinema,WIDE,cinema));
        assertArrayEquals(new Display.Mode[]{hd,cinema,uhd},list);
    }

    @Test public void recentFailuresAndUnavailableTimingsAreNeverReintroduced() throws Exception {
        Display.Mode cinema = mode(1,4096,2160,60);
        Display.Mode hd = mode(2,1920,1080,60);
        Display.Mode uhd = mode(3,3840,2160,60);
        String failed = MirrorSettings.signature(uhd);
        assertSame(hd,HdmiAdvice.recommend(cinema,new Display.Mode[]{uhd,hd},WIDE,true,Collections.singleton(failed)));
        assertNull(HdmiAdvice.recommend(cinema,new Display.Mode[]{uhd},WIDE,true,Collections.singleton(failed)));
    }

    @Test public void cinemaAndUnknownPanelsKeepNegotiatedSignal() throws Exception {
        Display.Mode cinema = mode(1,4096,2160,24);
        Display.Mode uhd = mode(2,3840,2160,60);
        assertNull(request(cinema,256.0/135,uhd,mode(3,4096,2160,60)));
        for (double ratio : new double[]{0,-1,Double.NaN,Double.POSITIVE_INFINITY})
            assertNull(request(cinema,ratio,cinema,uhd));
    }

    @Test public void standardAndNearWideTimingsArePreserved() throws Exception {
        for (int[] size : new int[][]{{1280,720},{1360,768},{1366,768},{1920,1080},{2560,1440},{3840,2160}}) {
            Display.Mode m = mode(1,size[0],size[1],60);
            assertNull(request(m,WIDE,m,mode(2,3840,2160,60)));
            assertSame(m,request(mode(3,1280,960,60),WIDE,m));
        }
    }

    @Test public void relativeToleranceRejectsJustOutsideCandidate() throws Exception {
        Display.Mode current = mode(1,1280,960,60);
        Display.Mode inside = mode(2,1608,1000,60);
        assertSame(inside,request(current,1.6,inside));
        assertNull(request(current,1.6,mode(3,1609,1000,60)));
    }

    @Test public void fourThreeFiveFourAndSixteenTenStayDistinct() throws Exception {
        Display.Mode current = mode(1,1920,1080,60);
        Display.Mode[] modes = {mode(2,1280,960,60),mode(3,1280,1024,60),mode(4,1280,800,60)};
        assertSame(modes[0],request(current,4.0/3,modes));
        assertSame(modes[1],request(current,5.0/4,modes));
        assertSame(modes[2],request(current,16.0/10,modes));
    }

    @Test public void ambiguousPixelShapesNeedCalibration() throws Exception {
        for (int[] size : new int[][]{{720,480},{720,576},{1024,768}}) {
            Display.Mode m = mode(1,size[0],size[1],60);
            Display.Mode standard = mode(2,1920,1080,60);
            assertNull(request(m,WIDE,standard));
            assertNull(request(m,4.0/3,mode(3,1280,960,60)));
            assertNull(request(standard,(double)size[0]/size[1],m));
        }
    }

    @Test public void customAndPortraitTimingsUseActualDimensionsOnly() throws Exception {
        Display.Mode current = mode(1,1920,1080,60);
        for (int[] size : new int[][]{{2560,1080},{3440,1440},{5120,1440},{1440,960},{960,960},{1280,1440},{1080,1920}}) {
            Display.Mode m = mode(2,size[0],size[1],60);
            assertSame(m,request(current,(double)size[0]/size[1],current,m));
        }
    }

    @Test public void sameSizeRatesKeepTheirIdentityAndCurrentCadence() throws Exception {
        for (float rate : new float[]{23.976f,24,25,29.97f,30,50,59.94f,60,75,100,120,144}) {
            Display.Mode original = mode(1,4096,2160,rate);
            Display.Mode same = mode(2,3840,2160,rate);
            Display.Mode other = mode(3,3840,2160,rate < 50 ? (rate == 30 ? 29.97f : 30) : (rate == 60 ? 59.94f : 60));
            assertNotEquals(MirrorSettings.signature(same),MirrorSettings.signature(other));
            assertSame(same,request(original,WIDE,same,other));
            assertSame(same,request(original,WIDE,other,same));
            assertSame(other,HdmiAdvice.recommend(original,new Display.Mode[]{same,other},WIDE,true,
                    Collections.singleton(MirrorSettings.signature(same))));
        }
    }

    @Test public void ambiguousModeIdentityStopsAdviceAndNewIdsAreReadFresh() throws Exception {
        Display.Mode current = mode(1,4096,2160,60);
        Display.Mode a = mode(2,3840,2160,60), b = mode(9,3840,2160,60);
        assertNull(request(current,WIDE,a,b,mode(4,1920,1080,60)));
        assertSame(a,request(current,WIDE,a));
        assertSame(b,request(current,WIDE,b));
    }

    @Test public void stableHighRefreshIsNotDowngraded() throws Exception {
        Display.Mode current = mode(1,1920,1080,144);
        assertNull(request(current,WIDE,mode(2,3840,2160,60),mode(3,1920,1080,60)));
    }

    @Test public void smootherFullHdIsOnlyOfferedOnExplicitRequest() throws Exception {
        Display.Mode slow = mode(1,3840,2160,30);
        Display.Mode smooth = mode(2,1920,1080,60);
        Display.Mode[] list = {slow,smooth,mode(3,1280,720,120),mode(4,1920,1080,50)};
        assertNull(HdmiAdvice.recommend(slow,list,WIDE,false,Collections.emptySet()));
        assertSame(smooth,request(slow,WIDE,list));
        assertNull(request(slow,WIDE,slow));
    }

    @Test public void missingEvidenceNeverInventsACandidate() throws Exception {
        Display.Mode current = mode(1,1280,960,60), hd = mode(2,1920,1080,60);
        assertNull(request(null,WIDE,hd));
        assertNull(request(current,WIDE));
        assertNull(request(current,WIDE,(Display.Mode[])null));
        assertNull(request(current,WIDE,null,mode(3,7680,4320,60)));
        assertNull(request(mode(4,1280,960,0),WIDE,hd));
        assertNull(request(current,WIDE,mode(5,1920,1080,Float.NaN)));
    }
}
