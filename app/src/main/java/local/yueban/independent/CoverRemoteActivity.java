package local.yueban.independent;

import android.app.Activity;
import android.os.Bundle;
import android.view.KeyEvent;

/** A cover-only controller. Never move this task onto the mirrored inner panel. */
public final class CoverRemoteActivity extends Activity {
    // Focus can pass briefly to the host window during a task transition.
    // Use the panel's same press tracking and never finish the task for Back.
    CoverV2.Back back;
    CoverV2 panel;
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(CoverV2.Back.matches(event.getKeyCode())){
            if(back!=null)back.key(event);
            return true;
        }
        if(panel!=null && panel.padKey(event))return true;
        return super.dispatchKeyEvent(event);
    }
    @Override public void onBackPressed(){if(back!=null)back.invoke();}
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
