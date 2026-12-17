package local.yueban.independent;

import android.app.Activity;
import android.os.Bundle;

/** A cover-only controller. Never move this task onto the mirrored inner panel. */
public final class CoverRemoteActivity extends Activity {
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        if(!CoverSession.attach(this) || CoverExtension.launch(this)!=null)finishAndRemoveTask();
    }
    @Override protected void onStop(){
        CoverHost.leaving(this);
        CoverSession.closed(this);
        if(!isFinishing())finishAndRemoveTask();
        super.onStop();
    }
    @Override protected void onDestroy(){
        CoverSession.closed(this);
        super.onDestroy();
    }
}
