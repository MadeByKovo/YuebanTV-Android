package local.yueban.independent;
import android.content.Context;import android.media.AudioManager;import android.view.KeyEvent;import org.junit.Test;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class LocalMediaButtonsTest {
 @Test public void volumeChangesWithoutControllerProvider(){AudioManager a=(AudioManager)RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE);a.setStreamVolume(AudioManager.STREAM_MUSIC,5,0);LocalMediaButtons.execute(a,"UP");assertEquals(6,a.getStreamVolume(AudioManager.STREAM_MUSIC));LocalMediaButtons.execute(a,"DOWN");assertEquals(5,a.getStreamVolume(AudioManager.STREAM_MUSIC));}
 @Test public void noServiceAndInvalidActionAreExplicit(){assertTrue(LocalMediaButtons.execute(null,"PLAY").contains("暂不可用"));assertThrows(IllegalArgumentException.class,()->LocalMediaButtons.execute(null,"SWIPE"));}
 @Test public void playbackAcknowledgementNeverClaimsSuccess(){AudioManager a=(AudioManager)RuntimeEnvironment.getApplication().getSystemService(Context.AUDIO_SERVICE);String s=LocalMediaButtons.execute(a,"PLAY");assertTrue(s.contains("已发送"));assertTrue(s.contains("可能无响应"));}
}
