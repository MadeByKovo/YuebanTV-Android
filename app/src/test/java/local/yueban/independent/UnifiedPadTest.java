package local.yueban.independent;

import android.widget.TextView;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class UnifiedPadTest {
    UnifiedPad pad=new UnifiedPad(13623,4110,1,"GameSir-Nova 2 Lite",UnifiedPad.POSITION,
            new HashSet<>(Arrays.asList(0,1,11,14,15,16,17,18)));
    @Test public void novaGuidAndLayout(){
        assertTrue(pad.device.contains("guid:000000000000100e0000000000003537,port:1,"));
        assertTrue(pad.eden.get("player_0_button_a").contains("button:97"));
        assertEquals("\"96\"",pad.retro.get("input_player1_b_btn"));
        assertEquals("\"100\"",pad.retro.get("input_player1_x_btn"));
        assertEquals("false",pad.eden.get("player_0_button_y\\default"));
        assertTrue(pad.eden.keySet().stream().allMatch(k->k.startsWith("player_0_")));
        assertTrue(pad.retro.keySet().stream().allMatch(k->k.startsWith("input_player1_")));
    }
    @Test public void axesAndHat(){
        assertTrue(pad.eden.get("player_0_button_dup").contains("axis:16,direction:-"));
        assertTrue(pad.eden.get("player_0_rstick").contains("axis_x:11,axis_y:14"));
        assertEquals("\"h0right\"",pad.retro.get("input_player1_right_btn"));
        assertEquals("\"-3\"",pad.retro.get("input_player1_r_y_minus_axis"));
        assertEquals("\"+6\"",pad.retro.get("input_player1_l2_axis"));
        assertEquals("\"+7\"",pad.retro.get("input_player1_r2_axis"));
    }
    @Test public void swapAndRejectNonGameKeys(){
        int[] k=UnifiedPad.NORMAL.clone();
        assertFalse(UnifiedPad.assign(k,1,4));
        assertTrue(UnifiedPad.assign(k,1,102));
        UnifiedPad p=new UnifiedPad(1,2,1,"Test,'$|",k,Collections.emptySet());
        assertFalse(p.device.contains("$"));
        assertEquals("\"102\"",p.retro.get("input_player1_b_btn"));
        assertTrue(p.eden.get("player_0_button_l").contains("button:97"));
        assertFalse(p.eden.containsKey("player_0_lstick"));
        assertEquals("\"19\"",p.retro.get("input_player1_up_btn"));
    }
    @Test public void refuseMissingOrAmbiguousBindings()throws Exception{
        for(String config:new String[]{"[Controls]\n","[Other]\na=x\n","[Controls]\na=x\na=x\n"}){
            try{new PadFiles.Patch(config,Collections.singletonMap("a","b"),true);fail();}
            catch(PadFiles.Problem expected){}
        }
    }
    @Test public void oneButtonAndUnrelatedValues()throws Exception{
        String text="[Controls]\r\nplayer_0_button_a=[empty]\r\n[Renderer]\r\nx=1\r\n";
        PadFiles.Patch p=new PadFiles.Patch(text,Collections.singletonMap("player_0_button_a","new"),true);
        assertEquals("[empty]",p.old.get("player_0_button_a"));
        assertEquals(1,p.edits.size());
        assertTrue(p.edits.get(0).startsWith("s|^player_0_button_a="));
        assertEquals(p.after,new PadFiles.Patch(text.replace("[empty]","new"),p.old,true).before);
    }
    @Test public void runningEmulatorBlocksBeforeReading()throws Exception{
        List<String> commands=new ArrayList<>();
        try{PadFiles.sync(c->{commands.add(c);return "Eden";},null,pad,false);fail();}
        catch(PadFiles.Problem expected){assertTrue(expected.getMessage().contains("存档"));}
        assertEquals(1,commands.size());
        assertFalse(commands.get(0).contains("kill"));
    }
    @Test public void activityWithoutPadDoesNotSync(){
        try(org.robolectric.android.controller.ActivityController<UnifiedPadActivity> c=Robolectric.buildActivity(UnifiedPadActivity.class).setup()){
            UnifiedPadActivity a=c.get();
            TextView t=org.robolectric.util.ReflectionHelpers.getField(a,"apply");
            assertFalse(t.isEnabled());
            assertTrue(a.getSharedPreferences("unified_pad_original",0).getAll().isEmpty());
        }
    }
}
