package local.yueban.independent;
import android.content.*;
import android.os.*;
import android.widget.Toast;
/** Ordinary app task, separate from HOME, so the system can place it in split screen. */
public final class SplitHomeActivity extends HomeActivity {
 static SplitHomeActivity current;
 private static final String START_SPLIT="start_split";
 static Intent splitIntent(Context context){return new Intent(context,SplitHomeActivity.class).putExtra(START_SPLIT,true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);}
 private boolean launcherEntry(Intent intent){return intent!=null&&intent.hasCategory(Intent.CATEGORY_LAUNCHER);}
 private boolean splitRequested(Intent intent){return intent!=null&&!launcherEntry(intent)&&intent.getBooleanExtra(START_SPLIT,false)&&!"split_controls".equals(intent.getStringExtra("remote_action"));}
 private void normalizeEntry(Intent intent){if(intent!=null&&"split_controls".equals(intent.getStringExtra("remote_action")))intent.removeExtra(START_SPLIT);}
 private void returnHome(){launched=true;splitHandler.removeCallbacks(launchPartner);startActivity(new Intent(this,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));finish();}
 private boolean launched;
 private final Handler splitHandler=new Handler(Looper.getMainLooper());
 private final Runnable launchPartner=this::openPartner;
 @Override public void onCreate(Bundle state){normalizeEntry(getIntent());super.onCreate(state);current=this;launched=state!=null&&state.getBoolean("splitLaunched");if(launcherEntry(getIntent()))returnHome();}
 @Override public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(focused&&!launched&&splitRequested(getIntent())){launched=true;queuePartner();}}
 private void queuePartner(){splitHandler.removeCallbacks(launchPartner);splitHandler.postDelayed(launchPartner,600);}
 @Override protected void onSaveInstanceState(Bundle b){super.onSaveInstanceState(b);b.putBoolean("splitLaunched",launched);}
 @Override protected void onNewIntent(Intent intent){splitHandler.removeCallbacks(launchPartner);normalizeEntry(intent);super.onNewIntent(intent);launched=true;if(launcherEntry(intent))returnHome();else if(splitRequested(intent))queuePartner();}
 @Override protected void onDestroy(){if(current==this)current=null;splitHandler.removeCallbacksAndMessages(null);super.onDestroy();}
 private void openPartner(){
  if(isFinishing()||isDestroyed()||!splitRequested(getIntent()))return;
  // A delayed launch must not bring another app forward after the user leaves.
  if(!hasWindowFocus()){launched=false;return;}
  Intent i=getPackageManager().getLaunchIntentForPackage(SplitPartner.packageName(this));
  if(i==null){Toast.makeText(this,"无法打开"+SplitPartner.label(this)+"，请在左右分屏设置中重新选择应用",Toast.LENGTH_LONG).show();return;}
  i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
  try{startActivity(i);}catch(Exception e){Toast.makeText(this,"系统未能打开分屏，请从最近任务选择分屏",Toast.LENGTH_LONG).show();}
 }
}
