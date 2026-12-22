package local.yueban.independent;
import local.yueban.independent.IEdenVisit;
interface IDisplayHelper {
    String prepareEdenVisit(long launched,long returned,long resumed,IEdenVisit visit) = 12;
    String finishIdleEden(long launched, long returned) = 10;
    String prepareEdenSwitch(long launched, long returned) = 11;
    void destroy() = 16777114;
    String hongguo() = 1;
    String watchPanel() = 3;
    String rotateHdmi(int displayId, int rotation) = 4;
    String userRotation(int displayId, int action) = 5;
    String mirror(int displayId, int modeId) = 2;
    String coverSession(int id, int action) = 6;
    String openCoverMirror(int id, boolean manual, String resumeToken) = 7;
    boolean checkCoverMirror(int id, String resumeToken) = 8;
    boolean prepareCoverCanvas(int id, int modeId) = 9;
}
