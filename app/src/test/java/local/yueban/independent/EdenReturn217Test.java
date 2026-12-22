package local.yueban.independent;
import android.app.Activity;
import android.provider.Settings;
import java.io.File;
import java.lang.reflect.Field;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@LooperMode(LooperMode.Mode.PAUSED)
public class EdenReturn217Test{
 Activity a;
 Field field(String name)throws Exception{Field f=EdenExit.class.getDeclaredField(name);f.setAccessible(true);return f;}
 EdenExit.Visit current()throws Exception{return (EdenExit.Visit)field("visit").get(null);}
 void forget()throws Exception{
  EdenExit.leaving(a);
  field("launch").setLong(null,0);field("firstReturn").setLong(null,0);
 }
 @Before public void setup()throws Exception{
  a=Robolectric.buildActivity(Activity.class).setup().get();
  EdenExit.cancel(a);
  Settings.Global.putInt(a.getContentResolver(),Settings.Global.BOOT_COUNT,6);
  File dir=new File(a.getNoBackupFilesDir(),"wireless-control");dir.mkdirs();
  new File(dir,"identity-v1.enc").createNewFile();
  EdenExit.launched(a,System.currentTimeMillis()-90000);
  EdenExit.returned(a);
  assertNotNull(current());
 }
 @After public void clear(){EdenExit.cancel(a);}
 @Test public void leavesWhilePendingAndChangesEmulator()throws Exception{
  EdenExit.Visit first=current();
  assertTrue(EdenExit.beforeNext(a,result->fail("must not launch stale request")));
  EdenExit.leaving(a);
  assertNull(current());
  assertFalse(EdenExit.beforeNext(a,result->fail()));
  Thread.sleep(20);
  EdenExit.returned(a);
  assertNotSame(first,current());assertEquals(first.back,current().back);
  assertNull(current().next);assertFalse(current().running);assertFalse(current().scheduled);
 }
 @Test public void restoresOnlyTimesAfterStaticStateLoss()throws Exception{
  EdenExit.Visit first=current();
  assertTrue(EdenExit.beforeNext(a,result->fail()));
  forget();
  EdenExit.returned(a);
  assertNotSame(first,current());assertEquals(first.start,current().start);assertEquals(first.back,current().back);
  assertNull(current().next);
 }
 @Test public void differentBootDiscardsTimes()throws Exception{
  forget();Settings.Global.putInt(a.getContentResolver(),Settings.Global.BOOT_COUNT,7);
  EdenExit.returned(a);assertNull(current());
 }
 @Test public void cancelClearsPersistedSession()throws Exception{
  EdenExit.cancel(a);forget();EdenExit.returned(a);assertNull(current());
 }
 @Test public void anotherLaunchStartsItsOwnSession()throws Exception{
  EdenExit.Visit first=current();
  EdenExit.cancel(a);EdenExit.launched(a,System.currentTimeMillis()-2000);EdenExit.returned(a);
  assertTrue(first.start<current().start);
  assertEquals(current().back,current().resumed);
  assertNull(current().next);
 }
}
