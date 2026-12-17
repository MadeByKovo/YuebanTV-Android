package local.yueban.independent;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.os.Looper;
import java.io.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import static org.junit.Assert.*;

/** The classic game section shares the catalog, never the poster shell or theme. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w960dp-h540dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AmbientIsolationTest {
    @Test public void classicGamePageStillUsesReleaseHost() throws Exception {
        AppleTvStyle.select(RuntimeEnvironment.getApplication(),false);
        ActivityController<HomeActivity> ctl=Robolectric.buildActivity(HomeActivity.class).create().start().visible();
        try {
            HomeActivity a=ctl.get();
            View root=a.findViewById(android.R.id.content);
            assertTrue(root.findViewWithTag("material:nav-games").performClick());
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(root.findViewWithTag("game:play"));
            assertNotNull(root.findViewWithTag("game:toolbar"));
            assertNotNull(root.findViewWithTag("material:page-games"));
            assertNull(a.posterStyle());
            assertNull(root.findViewWithTag("nav:games"));
            assertFalse(AppleTvStyle.enabled(a));
            String dir=System.getenv("YUEBAN_C1_CAPTURES");
            if(dir!=null){
                int w=1920,h=1080;
                root.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
                root.layout(0,0,w,h);
                Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);root.draw(new Canvas(b));
                try(OutputStream out=new FileOutputStream(new File(dir,"classic.png"))){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}
            }
        } finally {ctl.stop().destroy();}
    }
}
