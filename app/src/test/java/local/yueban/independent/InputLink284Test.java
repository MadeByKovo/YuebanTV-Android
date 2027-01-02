package local.yueban.independent;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Offline tests of the actual cover controller. No shell, no adb or device access. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={33,35})
@LooperMode(LooperMode.Mode.PAUSED)
public class InputLink284Test {
    static final int[] SINKS={2,12,112,138};
    static final int[] WAITS={0,119,120,249,250,1750,4550,4799};
    static final String A="com.phoenix.read", B="org.example.video";
    static void advance(long ms){shadowOf(Looper.getMainLooper()).idleFor(ms,TimeUnit.MILLISECONDS);}

    enum Event { ACCEPT, UNPLUG, REPLACE, LOCKED, LEAVE, STALL, RETRY, SWITCH_MODE }
    static final class Cycle {
        final CoverLaunch gate=new CoverLaunch(new Handler(Looper.getMainLooper()));
        final List<Consumer<Boolean>> replies=new ArrayList<>();
        final List<String> launches=new ArrayList<>(),returns=new ArrayList<>();
        int attached,submitted,failed;
        CoverLaunch.Source mode;
        int display(int id){return CoverLaunch.target(1, id,attached,mode,mode==CoverLaunch.Source.HOME);}
        void start(String pkg){
            int id=attached, display=display(id);
            assertTrue(display==0 || display==id);
            gate.start(display,false,pkg,()->id==attached && display(id)==display,()->{submitted++; return true;},
                (target,client,reply)->{
                    assertEquals(display,target);
                    assertEquals(pkg,client);
                    replies.add(reply);
                },()->launches.add(pkg),()->failed++,()->fail("rejected"));
        }
        void run(int sink,boolean mirror,int delay,Event event) {
            attached=sink;
            mode=mirror?CoverLaunch.Source.MIRROR:CoverLaunch.Source.HOME;
            start(A);
            Object token=gate.pendingLaunch();
            assertNotNull(token);
            start(B); // tap a second app before the first submission resolves
            assertSame(token,gate.pendingLaunch());
            assertEquals(1,submitted);
            assertTrue(gate.queueBack(()->returns.add(A)));
            assertTrue(gate.queueBack(()->fail("second Back must not run")));
            advance(delay);
            assertEquals(1,replies.size());
            Consumer<Boolean> delayed=replies.get(0);
            boolean completed=event==Event.ACCEPT;
            switch(event){
                case ACCEPT: break;
                case UNPLUG: attached=-1; break;
                case REPLACE: attached=sink+10;break;
                case LOCKED: mode=CoverLaunch.Source.UNAVAILABLE;break;
                case LEAVE: gate.cancel();break;
                case STALL: advance(4800-delay);break;
                case SWITCH_MODE: mode=mirror?CoverLaunch.Source.HOME:CoverLaunch.Source.MIRROR;break;
                case RETRY:
                    delayed.accept(false);
                    advance(250);
                    delayed.accept(true);
                    assertTrue(launches.isEmpty());
                    completed=delay+250<4800;
                    if(completed)replies.get(1).accept(true);
                    break;
            }
            delayed.accept(true);
            delayed.accept(true);
            assertFalse(gate.busy());
            assertNull(gate.pendingLaunch());
            assertNull(gate.confirmedLaunch());
            assertEquals(completed?List.of(A):List.of(),launches);
            assertEquals(launches,returns);
            assertEquals(!completed && event!=Event.LEAVE?1:0,failed);
            // Restore the route and verify a delayed A receipt cannot validate B.
            advance(350);
            attached=event==Event.REPLACE?sink+10:sink;
            mode=mirror?CoverLaunch.Source.MIRROR:CoverLaunch.Source.HOME;
            start(B);
            assertEquals(2,submitted);
            Object second=gate.pendingLaunch();
            assertNotNull(second);
            assertNotSame(token,second);
            advance(0);
            for(int i=0;i+1<replies.size();i++)replies.get(i).accept(true);
            assertSame(second,gate.pendingLaunch());
            Consumer<Boolean> last=replies.get(replies.size()-1);
            last.accept(true);
            last.accept(true);
            assertSame(second,gate.confirmedLaunch());
            assertFalse(gate.busy());
            assertEquals(completed?List.of(A,B):List.of(B),launches);
            assertEquals(completed?List.of(A):List.of(),returns);
        }
    }

    @Test public void launchInterruptionGrid(){
        int count=0;
        for(boolean mirror:new boolean[]{true,false})for(int sink:SINKS)
            for(int delay:WAITS)for(Event event:Event.values()){
                try { new Cycle().run(sink,mirror,delay,event); }
                catch(Throwable e){throw new AssertionError("mirror="+mirror+" sink="+sink+" ms="+delay+" "+event,e);}
                count++;
            }
        assertEquals(512,count);
        System.out.println("METRIC launchSequences="+count+" submissions="+(2*count)+" eventPaths=8");
    }

    @Test public void heldBackAcrossOutputChanges(){
        int count=0,actions=0;
        for(int from:SINKS)for(int to:new int[]{-1,0,1,2,12,112,138})
            for(int code:new int[]{KeyEvent.KEYCODE_BACK,KeyEvent.KEYCODE_ESCAPE,KeyEvent.KEYCODE_BUTTON_B})
            for(int scenario=0;scenario<4;scenario++){
                int[] target={from};
                List<Integer> sent=new ArrayList<>();
                CoverV2.Back back=new CoverV2.Back(()->target[0],()->null,sent::add);
                long now=SystemClock.uptimeMillis();
                KeyEvent d=new KeyEvent(now,now,KeyEvent.ACTION_DOWN,code,0,0,8,1,0,InputDevice.SOURCE_DPAD);
                assertTrue(back.key(d));
                assertTrue(back.key(KeyEvent.changeTimeRepeat(d,now+10,1)));
                target[0]=to;
                KeyEvent up=KeyEvent.changeAction(d,KeyEvent.ACTION_UP);
                if(scenario==1)back.cancel();
                if(scenario==2)back.pageChanged(null);
                if(scenario==3)assertTrue(back.key(KeyEvent.changeFlags(up,KeyEvent.FLAG_CANCELED)));
                assertTrue(back.key(up));
                assertTrue(back.key(up));
                assertEquals(scenario==0 && from==to?List.of(from):List.of(),sent);
                count++;
                actions+=sent.size();
            }
        assertEquals(336,count);
        assertEquals(12,actions);
        System.out.println("METRIC heldReturns="+count+" accepted="+actions);
    }

    @Test public void appCommandOnlyTargetsCurrentContentDisplay() throws Exception {
        int count=0,allowed=0;
        for(int sink:new int[]{-1,0,1,2,12,112,138})for(int display:new int[]{-1,0,1,2,12,112,138})
            for(int action=0;action<=6;action++){
                count++;
                if(sink<=1 || (display!=0 && display!=sink)){
                    final int n=action;
                    assertThrows(IOException.class,()->SamsungCoverInput.command(sink,display,A,n));
                    continue;
                }
                String script=SamsungCoverInput.command(sink,display,A,action);
                assertTrue(script.contains("-v target="+display+" -v expected="+A+" "));
                int key=action==6?4:18+action;
                if(action==0)assertFalse(script.contains("input -d "));
                else {
                    assertTrue(script.contains("input -d "+display+" keyevent "+key+" &&"));
                    assertEquals(script.indexOf("input -d "),script.lastIndexOf("input -d "));
                }
                allowed++;
            }
        assertEquals(343,count);
        assertEquals(56,allowed);
        System.out.println("METRIC commandConstructionOnly="+count+" allowed="+allowed+" probes=8 keys=48");
    }

    // Characterization only. This isolates the launch coordinator from the
    // display listener. A real removal may cause the host to cancel earlier.
    @Test public void sameIdInterruptionObservation(){
        int cancelled=0,observed=0,missed=0;
        for(int sink:SINKS)for(int gap:new int[]{1,119,120,121,249,250,251,4800})
            for(boolean notify:new boolean[]{false,true}){
                Cycle c=new Cycle();
                c.mode=CoverLaunch.Source.HOME;
                c.attached=sink;
                c.start(A);
                advance(0);
                assertTrue(c.gate.queueBack(()->c.returns.add(A)));
                Consumer<Boolean> old=c.replies.get(0);
                c.attached=-1;
                if(notify)c.gate.cancel();
                advance(gap);
                c.attached=sink;
                old.accept(true);
                old.accept(true);
                assertFalse(c.gate.busy());
                assertEquals(c.launches,c.returns);
                if(notify){
                    assertTrue(c.launches.isEmpty());
                    cancelled++;
                }else if(gap>=250){
                    assertTrue(c.launches.isEmpty());
                    observed++;
                }else if(!c.launches.isEmpty()){
                    // Record a possible stale receipt, not a device-level failure.
                    missed++;
                }
            }
        assertEquals(32,cancelled);
        assertEquals(12,observed);
        System.out.println("METRIC sameIdCharacterization=64 explicitCancels="+cancelled
                +" observedByPoll="+observed+" acceptedOldReplyWhenNoCancelBeforeFirstPoll="+missed);
    }
}
