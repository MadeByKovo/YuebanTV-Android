package local.yueban.independent;

import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class CoverCold297Test {
    private final ArrayList<String> reasons=new ArrayList<>();
    private final ArrayList<Integer> waits=new ArrayList<>();
    private int reads,releases;
    private String run(boolean live,String... rows)throws Exception{
        return SamsungDisplayProtocol.prepareStable(54,command->rows[reads++],()->{releases++;return true;},
                reasons::add,delay->{waits.add(delay);return live;});
    }
    @Test public void sourceThenFocusCanSettleBeforeSingleHandoff()throws Exception{
        assertEquals("samsung 921",run(true,"unavailable-49","unavailable-56","samsung 921","samsung 921"));
        assertEquals(List.of(140,300),waits);
        assertEquals(1,releases);
        assertEquals(SamsungEntryDiagnostics.reason("unavailable-49"),reasons.get(0));
    }
    @Test public void missingLogicalSourceCannotCauseAnOpenOrIndefinitePolling()throws Exception{
        assertEquals("",run(true,"unavailable-49","unavailable-49","unavailable-49"));
        assertEquals(3,reads);
        assertEquals(0,releases);
    }
    @Test public void cancelWhileWaitingForWindowDoesNotReadAgain()throws Exception{
        assertEquals("",run(false,"unavailable-57"));
        assertEquals(1,reads);
        assertEquals(0,releases);
    }
    @Test public void changedSamsungTaskNeverGetsAnotherTry()throws Exception{
        assertEquals("",run(true,"samsung 912","samsung 913"));
        assertTrue(waits.isEmpty());
        assertEquals(0,releases);
    }
    @Test public void noRetryOnOtherRefusalsOrMalformedReply()throws Exception{
        for(String response:List.of("unavailable-50","unavailable-59","unavailable","", "home 0")){
            assertEquals("",SamsungDisplayProtocol.prepareStable(54,s->response,()->{fail();return true;},
                    reasons::add,delay->{fail();return true;}));
        }
    }
}
