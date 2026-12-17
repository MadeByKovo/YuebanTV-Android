package local.yueban.independent;
import android.content.*;
/** Reconnects only with an existing grant; never launches a permission prompt at boot. */
public final class EdgeProtectionRestoreReceiver extends BroadcastReceiver {
 @Override public void onReceive(Context context,Intent intent){EdgeProtectionKeeper.get(context).restore();}
}
