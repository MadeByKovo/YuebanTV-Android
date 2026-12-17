package local.yueban.independent;
/** Lives alongside HomeRescueService in :rescue; cannot report main-process bindings. */
public final class RescueStatusProvider extends AccessibilityStatusProvider {
 @Override String service(){return "local.yueban.independent.HomeRescueService";}
}
