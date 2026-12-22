package local.yueban.independent;

import android.app.Activity;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.ArrayList;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@LooperMode(LooperMode.Mode.PAUSED)
public class GameLaunchButtonTest {
    Activity host;
    GameSection games;
    GameLibrary.Game file=new GameLibrary.Game("one","游戏","","Switch","",false);
    GameLaunchButton button;
    TextView play,hint;
    EdenExit.Visit visit;

    @Before public void setup()throws Exception{
        host=Robolectric.buildActivity(Activity.class).setup().visible().windowFocusChanged(true).get();
        games=new GameSection(host,new ArrayList<>(),(v,t)->v.setTag(t),()->{},()->{});
        LinearLayout body=new LinearLayout(host);
        play=games.button("▶ 开始游戏","game:play",()->games.launch(file));
        hint=new TextView(host);
        hint.setText("导航");
        body.addView(play);
        body.addView(hint);
        host.setContentView(body);
        play.setFocusableInTouchMode(true);
        assertTrue(play.requestFocus());
        button=new GameLaunchButton(file.id,play,hint,new AmbientStyle(host,1920,1080,false));
        games.bindLaunchButton(button);
        visit=new EdenExit.Visit(host,1,2,System.currentTimeMillis());
        Field field=EdenExit.class.getDeclaredField("visit");
        field.setAccessible(true);
        field.set(null,visit);
    }
    @After public void finish(){EdenExit.cancel(host);games.close();}
    void spinning(String label){
        Spanned s=(Spanned)play.getText();
        assertTrue(s.toString(),s.toString().contains(label));
        assertEquals(1,s.getSpans(0,s.length(),ReplacementSpan.class).length);
        assertTrue(play.hasFocus());
    }
    void idle(){
        assertEquals("▶ 开始游戏",play.getText().toString());
        assertEquals("导航",hint.getText().toString());
    }
    @Test public void repeatedConfirmationKeepsOneRequest(){
        play.performClick();
        Object first=visit.next;
        assertNotNull(first);
        games.launchFrom(play,file);
        assertSame(first,visit.next);
        spinning("正在检查上一局");
    }
    @Test public void unsavedExitRequiresFreshCheck(){
        play.performClick();
        visit.complete("no-normal-exit");
        assertTrue(hint.getText().toString().contains("保存"));
        assertEquals("↻ 重新检查",play.getText().toString());
        assertTrue(play.hasFocus());
        play.performClick();
        assertNotNull(visit.next);
        spinning("正在检查上一局");
    }
    @Test public void unavailableExplainsConnection(){
        play.performClick();
        visit.complete("unavailable");
        assertTrue(hint.getText().toString().contains("无线调试已开启并配对"));
        assertFalse(hint.getText().toString().contains("Shizuku"));
        assertNull(Shadows.shadowOf(host).getNextStartedActivity());
    }
    @Test public void changedSaveNeverStarts(){
        play.performClick();
        visit.complete("save-changed");
        assertTrue(hint.getText().toString().contains("已保留游戏"));
        assertNull(Shadows.shadowOf(host).getNextStartedActivity());
    }
    @Test public void leavingPageDiscardsCallback(){
        play.performClick();
        games.detachViews();
        visit.complete("released");
        idle();
        assertNull(Shadows.shadowOf(host).getNextStartedActivity());
    }
    @Test public void changingTitleResetsAction(){
        play.performClick();
        games.bindLaunchButton(null);
        play.setText("打开模拟器");
        visit.complete("busy");
        assertEquals("打开模拟器",play.getText().toString());
        assertEquals("导航",hint.getText().toString());
    }
    @Test public void pausedCheckDoesNotStick(){
        play.performClick();
        EdenExit.leaving(host);
        games.cancelLaunchCheck();
        idle();
    }
    @Test public void startAndResetRestoreTheme(){
        int color=play.getCurrentTextColor();
        button.loading(false);
        spinning("正在启动");
        games.cancelLaunchCheck();
        idle();
        assertEquals(color,play.getCurrentTextColor());
    }
    @Test public void unreadableFileAfterClearStopsAnimation(){
        games.library.bind(file,android.net.Uri.parse("content://missing.provider/document/game.nsp"));
        play.performClick();
        visit.complete("already-gone");
        idle();
        assertNull(Shadows.shadowOf(host).getNextStartedActivity());
    }
}
