package local.yueban.independent;
/** Covers worker completion AND its queued main-thread reply. */
final class AppLaunchGate {
 private boolean inFlight;private long nextLaunch;
 synchronized boolean enter(boolean workerBusy,long now){if(inFlight||workerBusy||now<nextLaunch)return false;inFlight=true;return true;}
 synchronized void finish(boolean submittedOrUnknown,long now){if(submittedOrUnknown)nextLaunch=now+350;inFlight=false;}
}
