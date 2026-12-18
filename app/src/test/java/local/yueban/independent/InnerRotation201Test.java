package local.yueban.independent;

import org.junit.Test;
import static org.junit.Assert.*;

public class InnerRotation201Test {
    @Test public void coverViewportCannotMakeUpsideDownPortraitLandscape(){
        // Reproduce the 731N command sequence: 1 -> 0 -> 2 on a portrait panel.
        assertEquals(1,HomeRotation.innerLandscapeLock(1080,2640,"lock 0",2));
        assertEquals(1,HomeRotation.innerLandscapeLock(1080,2640,"lock 2",2));
    }
    @Test public void keepVerifiedLandscapeDirection(){
        assertEquals(1,HomeRotation.innerLandscapeLock(1080,2640,"lock 1",2));
        assertEquals(3,HomeRotation.innerLandscapeLock(1080,2640,"lock 3",0));
    }
    @Test public void freePortraitPanelChoosesQuarterTurn(){
        assertEquals(1,HomeRotation.innerLandscapeLock(1080,1920,"free",0));
    }
    @Test public void otherPanelShapesKeepPreviousPolicy(){
        assertEquals(0,HomeRotation.innerLandscapeLock(1920,1080,"lock 1",0));
        assertEquals(2,HomeRotation.innerLandscapeLock(720,720,"free",2));
        assertEquals(3,HomeRotation.innerLandscapeLock(0,2640,"lock 0",3));
    }
}
