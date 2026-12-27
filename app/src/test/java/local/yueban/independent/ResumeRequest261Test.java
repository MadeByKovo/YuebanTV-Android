package local.yueban.independent;

import com.limelight.binding.crypto.AndroidCryptoProvider;
import com.limelight.nvstream.ConnectionContext;
import com.limelight.nvstream.NvConnection;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.HostHttpResponseException;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class ResumeRequest261Test {
    private static final ComputerDetails.AddressTuple ADDRESS=new ComputerDetails.AddressTuple("192.0.2.8",47989);
    private static class FakeServer extends NvHTTP {
        final List<String> commands=new ArrayList<>();
        int refusal;
        FakeServer(AndroidCryptoProvider crypto)throws IOException{
            super(ADDRESS,47984,"test-client",crypto.getClientCertificate(),crypto);
        }
        @Override public boolean launchApp(ConnectionContext context,String verb,int id,boolean hdr)throws IOException{
            commands.add(verb+" "+id);
            if(refusal>0)throw new HostHttpResponseException(refusal,"declined");
            return refusal==0;
        }
        @Override public boolean quitApp(){throw new AssertionError("Resume must not quit a running app");}
    }
    private FakeServer server;
    private NvConnection connection;
    private Method resume;
    @Before public void setUp()throws Exception{
        AndroidCryptoProvider crypto=new AndroidCryptoProvider(RuntimeEnvironment.getApplication());
        server=new FakeServer(crypto);
        connection=new NvConnection(RuntimeEnvironment.getApplication(),ADDRESS,47984,"test-client",
                null,crypto,crypto.getClientCertificate(),"pc-a");
        resume=NvConnection.class.getDeclaredMethod("resumeSession",NvHTTP.class,ComputerDetails.class,NvApp.class);
        resume.setAccessible(true);
    }
    private ComputerDetails read(String host,int paired,int id,String state)throws Exception{
        return server.getComputerDetails("<root status_code=\"200\"><uniqueid>"+host+"</uniqueid>"+
                "<PairStatus>"+paired+"</PairStatus><currentgame>"+id+"</currentgame>"+
                "<state>SUNSHINE_SERVER_"+state+"</state><HttpsPort>47984</HttpsPort></root>");
    }
    private boolean tryResume(ComputerDetails live)throws Exception{
        return (Boolean)resume.invoke(connection,server,live,new NvApp("串流",7,false));
    }
    @Test public void sameComputerAndApplicationOnlyResume()throws Exception{
        assertTrue(tryResume(read("pc-a",1,7,"BUSY")));
        assertEquals(Collections.singletonList("resume 7"),server.commands);
        assertNull(connection.getResumeFailure());
    }
    @Test public void idleHostWithLastGameStillSetDoesNotLaunch()throws Exception{
        ComputerDetails live=read("pc-a",1,7,"FREE");
        assertEquals(0,live.runningGameId);
        assertFalse(tryResume(live));
        assertNotNull(connection.getResumeFailure());
        assertTrue(server.commands.isEmpty());
    }
    @Test public void differentComputerOrSessionOrPairingSendsNothing()throws Exception{
        assertFalse(tryResume(read("pc-b",1,7,"BUSY")));
        assertFalse(tryResume(read("pc-a",0,7,"BUSY")));
        assertFalse(tryResume(read("pc-a",1,0,"BUSY")));
        assertFalse(tryResume(read("pc-a",1,8,"BUSY")));
        ComputerDetails offline=read("pc-a",1,7,"BUSY");
        offline.state=ComputerDetails.State.OFFLINE;
        assertFalse(tryResume(offline));
        assertTrue(server.commands.isEmpty());
    }
    private void refusal(int code,String message)throws Exception{
        server.refusal=code;
        assertFalse(tryResume(read("pc-a",1,7,"BUSY")));
        assertTrue(connection.getResumeFailure().contains(message));
        assertEquals(Collections.singletonList("resume 7"),server.commands);
    }
    @Test public void otherClientSessionIsNotTakenOver()throws Exception{refusal(470,"其他设备");}
    @Test public void minimizedGameIsNotRestarted()throws Exception{refusal(525,"最小化");}
    @Test public void failedRequestDoesNotFallBackToLaunch()throws Exception{refusal(-1,"未能恢复");}
}
