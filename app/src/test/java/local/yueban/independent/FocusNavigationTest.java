package local.yueban.independent;
import android.app.Activity;
import android.view.*;
import android.widget.FrameLayout;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=28, qualifiers="w600dp-h800dp-mdpi")
public class FocusNavigationTest {
 ActivityController<Activity> controller;Activity activity;FrameLayout root;
 @Before public void setup(){controller=Robolectric.buildActivity(Activity.class).setup().visible();activity=controller.get();root=new FrameLayout(activity);activity.setContentView(root);}
 @After public void close(){controller.pause().stop().destroy();}
 View box(int x,int y,int width){View v=new View(activity);v.setFocusableInTouchMode(true);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(width,60);lp.leftMargin=x;lp.topMargin=y;root.addView(v,lp);return v;}
 void layout(){root.measure(View.MeasureSpec.makeMeasureSpec(600,1073741824),View.MeasureSpec.makeMeasureSpec(600,1073741824));root.layout(0,0,600,600);}
 @Test public void verticalUsesScreenPositionRatherThanColumnNumber(){View a=box(0,0,300),b=box(300,0,300),c=box(0,100,100),d=box(100,100,100),e=box(200,100,100),f=box(400,100,100);layout();List<List<View>> rows=Arrays.asList(Arrays.asList(a,b),Arrays.asList(c,d,e,f));b.requestFocusFromTouch();assertTrue(FocusNavigation.move(rows,b,KeyEvent.KEYCODE_DPAD_DOWN));assertTrue(f.hasFocus());FocusNavigation.move(rows,f,KeyEvent.KEYCODE_DPAD_UP);assertTrue(b.hasFocus());}
 @Test public void ignoresOffscreenAndDisabledTargets(){View source=box(0,0,100),hidden=box(-200,100,100),disabled=box(0,100,100),visible=box(120,100,100);disabled.setEnabled(false);layout();List<List<View>> rows=Arrays.asList(Arrays.asList(source),Arrays.asList(hidden,disabled,visible));source.requestFocusFromTouch();FocusNavigation.move(rows,source,KeyEvent.KEYCODE_DPAD_DOWN);assertTrue(visible.hasFocus());}
 @Test public void horizontalMovesOneCardAndStopsAtBoundary(){View a=box(0,0,100),b=box(120,0,100);layout();List<List<View>> rows=Arrays.asList(Arrays.asList(a,b));a.requestFocusFromTouch();FocusNavigation.move(rows,a,KeyEvent.KEYCODE_DPAD_RIGHT);assertTrue(b.hasFocus());FocusNavigation.move(rows,b,KeyEvent.KEYCODE_DPAD_DOWN);assertTrue(b.hasFocus());FocusNavigation.move(rows,b,KeyEvent.KEYCODE_DPAD_RIGHT);assertTrue(b.hasFocus());}
 @Test public void retiredWatchTagsDoNotOverrideNearestTarget(){View watch=box(0,0,320),media=box(0,100,100),games=box(110,100,100);watch.setTag("home:watch");media.setTag("home:media");games.setTag("home:games");layout();List<List<View>> rows=Arrays.asList(Arrays.asList(watch),Arrays.asList(media,games));watch.requestFocusFromTouch();FocusNavigation.move(rows,watch,KeyEvent.KEYCODE_DPAD_DOWN);assertTrue(games.hasFocus());FocusNavigation.move(rows,games,KeyEvent.KEYCODE_DPAD_LEFT);assertTrue(media.hasFocus());}
}
