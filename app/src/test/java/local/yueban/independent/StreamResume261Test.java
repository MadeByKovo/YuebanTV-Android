package local.yueban.independent;

import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.TextView;
import com.limelight.PcView;
import com.limelight.Game;
import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.PairingManager.PairState;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowBuild;
import org.robolectric.util.ReflectionHelpers;

import static local.yueban.independent.FeatureRuntime.Feature.STREAM_DISCOVERY;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, application=RemoteInput.class, qualifiers="w1280dp-h720dp-land-mdpi",
        shadows={Stream196Test.Arm.class,TvNavigationRecoveryTest.WindowFocusShadow.class})
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class StreamResume261Test {
    private final Context app=RuntimeEnvironment.getApplication();
    private ActivityController<HomeActivity> controller;
    private HomeActivity home;
    private View decor;
    private StreamPane pane;
    private String prefix;

    private void layout(){
        shadowOf(Looper.getMainLooper()).idle();
        int w=home.getResources().getDisplayMetrics().widthPixels;
        int h=home.getResources().getDisplayMetrics().heightPixels;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        decor.layout(0,0,w,h);
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void start(int style)throws Exception{
        ShadowBuild.setSupportedAbis(new String[]{"arm64-v8a"});
        AppleTvStyle.choose(app,style);
        new HomeStore(app).reduceMotion(true);
        if(style==AppleTvStyle.POSTER)AmbientStyle.select(app,2);
        new NavigationPreferences(app).startup("pcstream");
        controller=Robolectric.buildActivity(HomeActivity.class).setup().visible().windowFocusChanged(true);
        home=controller.get();
        decor=home.getWindow().getDecorView();
        shadowOf(Looper.getMainLooper()).idle();
        ExecutorService worker=ReflectionHelpers.getField(home,"worker");
        worker.submit(()->{}).get(5,TimeUnit.SECONDS);
        layout();
        boolean classic=style==AppleTvStyle.CLASSIC;
        prefix=classic?"material:stream-":"pcstream:stream-";
        pane=decor.findViewWithTag(classic?"material:page-pcstream":"pcstream:page");
        assertNotNull(pane);
        assertTrue(pane.isShown());
        // A fresh install can launch the existing welcome flow before any computer update.
        Intent welcome=shadowOf(home).getNextStartedActivity();
        if(welcome!=null){
            assertEquals(PhonePairActivity.class.getName(),welcome.getComponent().getClassName());
            assertTrue(welcome.getBooleanExtra("welcome",false));
        }
        assertNull(shadowOf(home).getNextStartedActivity());
        assertNull(find("resume"));
    }

    @After public void close(){
        if(controller!=null)controller.pause().stop().destroy();
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static ComputerDetails host(String id,int game){
        ComputerDetails pc=new ComputerDetails();
        pc.uuid=id;
        pc.name="客厅电脑";
        pc.state=ComputerDetails.State.ONLINE;
        pc.pairState=PairState.PAIRED;
        pc.activeAddress=new ComputerDetails.AddressTuple("192.0.2.8",47989);
        pc.serverCert=new AndroidCryptoProvider(RuntimeEnvironment.getApplication()).getClientCertificate();
        pc.runningGameId=game;
        return pc;
    }
    private TextView find(String id){return pane.findViewWithTag(prefix+id);}
    private TextView shown(String id){
        TextView v=find(id);
        assertNotNull(id,v);
        assertTrue(id,v.isShown());
        assertTrue(id,v.isEnabled());
        return v;
    }
    private void noResume(){
        assertNull(find("resume"));
        assertEquals(Arrays.asList(shown("open"),shown("manage")),pane.rows.get(0));
    }
    private void checkRow(int style,boolean manage)throws Exception{
        start(style);
        pane.update(host("pc1",0));
        int side=shown("open").getPaddingLeft();
        pane.update(host("pc1",7));
        pane.update(host("pc1",0));
        noResume();
        assertEquals(side,shown("open").getPaddingLeft());
        assertEquals(side,shown("manage").getPaddingRight());
        pane.update(host("pc1",7));
        pane.update(host("pc1",7));
        layout();
        TextView open=shown("open"),settings=shown("manage"),resume=shown("resume");
        assertEquals("进入电脑",open.getText().toString());
        assertEquals("电脑管理",settings.getText().toString());
        assertEquals("继续串流",resume.getText().toString());
        assertEquals(Arrays.asList(open,settings,resume),pane.rows.get(0));
        assertEquals(Arrays.asList(shown("pc-pc1"),shown("add")),pane.rows.get(1));
        for(TextView v:new TextView[]{open,settings,resume}){
            assertTrue(v.isFocusable());
            assertTrue(v.getWidth()>0 && v.getRight()<=((View)v.getParent()).getWidth());
            assertNotNull(v.getLayout());
            assertEquals(v.getText().toString(),0,v.getLayout().getEllipsisCount(0));
        }
        assertTrue((manage?settings:open).performClick());
        Intent intent=shadowOf(home).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(PcView.class.getName(),intent.getComponent().getClassName());
        assertEquals("pc1",intent.getStringExtra("material_host"));
        assertEquals(manage,intent.getBooleanExtra("material_manage",!manage));
        assertEquals(!manage,intent.getBooleanExtra("material_direct_open",manage));
        assertNull(ReflectionHelpers.getField(pane,"connection"));
    }

    @Test public void classicKeepsOpen()throws Exception{checkRow(AppleTvStyle.CLASSIC,false);}
    @Test @Config(shadows=VisiblePosterDesktop.class) public void posterKeepsManage()throws Exception{checkRow(AppleTvStyle.POSTER,true);}
    @Test public void tvPosterKeepsOpen()throws Exception{checkRow(AppleTvStyle.TELEVISION,false);}
    @Test @Config(qualifiers="w400dp-h840dp-port-xhdpi")
    public void portraitClassic()throws Exception{checkRow(AppleTvStyle.CLASSIC,true);}
    @Test @Config(qualifiers="w400dp-h840dp-port-xhdpi",shadows=VisiblePosterDesktop.class)
    public void portraitPoster()throws Exception{checkRow(AppleTvStyle.POSTER,false);}

    @Test @Config(shadows=VisiblePosterDesktop.class) public void staleHostFieldsNeverSuffice()throws Exception{
        start(AppleTvStyle.POSTER);
        ComputerDetails pc=host("pc1",0);
        pane.update(pc);noResume();
        pc.runningGameId=-1;pane.update(pc);noResume();
        pc.runningGameId=9;
        pc.state=ComputerDetails.State.OFFLINE;pane.update(pc);noResume();
        pc.state=ComputerDetails.State.UNKNOWN;pane.update(pc);noResume();
        pc.state=ComputerDetails.State.ONLINE;
        pc.pairState=PairState.NOT_PAIRED;pane.update(pc);noResume();
        assertEquals("开始配对",shown("open").getText().toString());
        pc.pairState=null;pane.update(pc);noResume();
        pc.pairState=PairState.PAIRED;
        pc.serverCert=null;pane.update(pc);noResume();
        pc=host("pc1",9);pc.activeAddress=null;pane.update(pc);noResume();
        pane.update(host("pc1",9));
        shown("resume");
        assertNull(shadowOf(home).getNextStartedActivity());
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void sameNameHostsFollowSelectionNotLastPoll()throws Exception{
        start(AppleTvStyle.POSTER);
        pane.update(host("a",3));
        pane.update(host("b",0));
        layout();
        assertTrue(shown("pc-a").requestFocusFromTouch());
        shown("resume");
        assertTrue(shown("pc-b").requestFocusFromTouch());
        noResume();
        pane.update(host("a",11));
        noResume();
        pane.update(host("b",8));
        shown("resume");
        assertSame(shown("pc-b"),decor.findFocus());
        pane.update(host("a",0));
        shown("resume");
        assertTrue(shown("pc-a").requestFocusFromTouch());
        noResume();
        assertSame(shown("pc-a"),decor.findFocus());
    }

    @Test public void dpadCanReachResumeAndLossOfSessionRestoresFocus()throws Exception{
        start(AppleTvStyle.CLASSIC);
        pane.update(host("pc1",7));
        layout();
        assertTrue(shown("manage").requestFocusFromTouch());
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
        home.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_RIGHT));
        assertSame(shown("resume"),decor.findFocus());
        pane.update(host("pc1",7));
        assertSame(shown("resume"),decor.findFocus());
        pane.update(host("pc1",0));
        noResume();
        assertSame(shown("open"),decor.findFocus());
        assertNull(shadowOf(home).getNextStartedActivity());
    }

    @Test public void disabledDiscoveryDoesNotOfferCachedSession()throws Exception{
        FeatureRuntime.get(app).setMode(STREAM_DISCOVERY,FeatureRuntime.Mode.OFF);
        start(AppleTvStyle.CLASSIC);
        assertNull(ReflectionHelpers.getField(pane,"connection"));
        assertEquals("打开功能管理",shown("retry").getText().toString());
        pane.update(host("pc1",7));
        assertNull(find("resume"));
        assertNull(ReflectionHelpers.getField(pane,"connection"));
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void revisitingRequiresFreshHostState()throws Exception{
        start(AppleTvStyle.POSTER);
        pane.update(host("pc1",7));
        shown("resume");
        pane.setVisibility(View.GONE);
        assertNull(ReflectionHelpers.getField(pane,"connection"));
        pane.setVisibility(View.VISIBLE);
        assertNotNull(ReflectionHelpers.getField(pane,"connection"));
        assertNull(find("resume"));
        shown("retry");
        pane.update(host("pc1",0));
        noResume();
        pane.update(host("pc1",7));
        shown("resume");
        assertNull(shadowOf(home).getNextStartedActivity());
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void serviceDropInvalidatesEverySessionUntilItIsPolledAgain()throws Exception{
        start(AppleTvStyle.POSTER);
        ComputerDetails first=host("a",7),second=host("b",8);
        pane.update(first);pane.update(second);layout();
        shown("resume");
        android.content.ServiceConnection link=ReflectionHelpers.getField(pane,"connection");
        link.onServiceDisconnected(null);
        noResume();
        assertTrue(shown("pc-b").requestFocusFromTouch());
        noResume();
        assertEquals(8,second.runningGameId);
        pane.update(second);
        shown("resume");
        assertTrue(shown("pc-a").requestFocusFromTouch());
        noResume();
    }

    private void attachManager(ComputerDetails pc){
        ComputerManagerService service=new ComputerManagerService();
        ReflectionHelpers.setField(pane,"manager",service.new ComputerManagerBinder(){
            @Override public ComputerDetails getComputer(String uuid){return pc;}
            @Override public String getUniqueId(){return "test-client";}
            @Override public void stopPolling(){}
        });
    }

    @Test public void continueOpensOnlySelectedSessionAndStopsPolling()throws Exception{
        start(AppleTvStyle.TELEVISION);
        ComputerDetails pc=host("second",41);
        pane.update(host("first",8));pane.update(pc);
        layout();
        assertTrue(shown("pc-second").requestFocusFromTouch());
        attachManager(pc);
        TextView resume=shown("resume");
        assertTrue(resume.performClick());
        Intent i=shadowOf(home).getNextStartedActivity();
        assertEquals(Game.class.getName(),i.getComponent().getClassName());
        assertTrue(i.getBooleanExtra(Game.EXTRA_RESUME_ONLY,false));
        assertEquals("second",i.getStringExtra(Game.EXTRA_PC_UUID));
        assertEquals(41,i.getIntExtra(Game.EXTRA_APP_ID,0));
        assertNull(i.getStringExtra(Game.EXTRA_APP_NAME));
        assertArrayEquals(pc.serverCert.getEncoded(),i.getByteArrayExtra(Game.EXTRA_SERVER_CERT));
        assertEquals("test-client",i.getStringExtra(Game.EXTRA_UNIQUEID));
        assertEquals(prefix+"pc-second",ReflectionHelpers.getField(pane,"restoreTag"));
        assertNull(ReflectionHelpers.getField(pane,"connection"));
        resume.performClick();
        assertNull(shadowOf(home).getNextStartedActivity());
    }

    @Test @Config(shadows=VisiblePosterDesktop.class) public void changedOrMissingSessionAtClickDoesNotStartAnything()throws Exception{
        start(AppleTvStyle.POSTER);
        ComputerDetails cached=host("a",7);
        for(ComputerDetails live:new ComputerDetails[]{null,host("a",8),host("b",7),host("a",0)}){
            pane.update(cached);
            attachManager(live);
            shown("resume").performClick();
            noResume();
            assertNotNull(ReflectionHelpers.getField(pane,"connection"));
            assertNull(shadowOf(home).getNextStartedActivity());
        }
        pane.update(cached);
        attachManager(cached);
        cached.runningGameId=9;
        shown("resume").performClick();
        noResume();
        assertNull(shadowOf(home).getNextStartedActivity());
    }
}
