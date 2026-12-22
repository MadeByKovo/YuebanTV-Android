package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;

public class ControlConnectionTest {
    final ControlConnection.Lifetime link=new ControlConnection.Lifetime();

    @Test public void wiredSessionIncludesLongSilentGaps(){
        link.hdmi=true;
        long initial=link.arm(0);
        for(long time:new long[]{50703,93611,305000,86400000})
            assertFalse(link.expired(time));
        assertFalse(link.canClose(initial));
    }

    @Test public void unplugDuringGameDoesNotExpire(){
        link.hdmi=link.game=true;
        link.hdmi=false;
        assertFalse(link.canClose(link.arm(0)));
        link.game=false;
        long last=link.arm(90000);
        assertTrue(link.canClose(last));
        assertTrue(link.expired(120000));
    }

    @Test public void returnWhileWiredRemainsConnected(){
        link.game=link.hdmi=true;
        link.game=false;
        assertFalse(link.canClose(link.arm(0)));
        assertFalse(link.expired(Long.MAX_VALUE));
    }

    @Test public void overlappingCommandsHoldUntilLastRelease(){
        link.users=2;
        assertFalse(link.canClose(link.arm(1)));
        link.users--;
        assertFalse(link.canClose(link.arm(2)));
        link.users--;
        assertTrue(link.canClose(link.arm(3)));
    }

    @Test public void repeatedReuseRetiresAllOldTimers(){
        long[] timers=new long[100];
        for(int i=0;i<timers.length;i++)timers[i]=link.arm(100L*i);
        for(int i=98;i>=0;i--)assertFalse(link.canClose(timers[i]));
        assertTrue(link.canClose(timers[99]));
    }

    @Test public void pluggingBackInCancelsPendingRelease(){
        long old=link.arm(10);
        link.hdmi=true;
        link.arm(20000);
        link.hdmi=false;
        long latest=link.arm(30000);
        assertFalse(link.canClose(old));
        assertTrue(link.canClose(latest));
        assertFalse(link.expired(30010));
    }
}
