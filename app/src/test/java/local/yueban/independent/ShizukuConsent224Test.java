package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAlertDialog;
import rikka.shizuku.Shizuku;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,shadows=ShizukuConsent224Test.Service.class)
public class ShizukuConsent224Test {
    @Implements(value=Shizuku.class,isInAndroidSdk=false)
    public static class Service {
        static boolean online,granted,broken;
        static int requests;
        @Implementation public static boolean pingBinder(){return online;}
        @Implementation public static int checkSelfPermission(){
            return granted?PackageManager.PERMISSION_GRANTED:PackageManager.PERMISSION_DENIED;
        }
        @Implementation public static void requestPermission(int code){
            assertEquals(731,code);
            requests++;
            if(broken)throw new IllegalStateException();
        }
    }

    AlertDialog dialog;
    Button consent;
    List<EditText> fields=new ArrayList<>();
    void find(View v){
        if(v instanceof EditText)fields.add((EditText)v);
        if(v instanceof Button && ((Button)v).getText().toString().contains("Shizuku"))consent=(Button)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)find(group.getChildAt(i));
        }
    }
    void open(boolean online,boolean granted){
        Activity host=Robolectric.buildActivity(Activity.class).setup().get();
        Service.online=online; Service.granted=granted; Service.requests=0; Service.broken=false;
        HongguoDisplay.showWirelessPairing(host);
        dialog=ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(dialog.isShowing());
        find(dialog.getWindow().getDecorView());
        assertEquals(2,fields.size());
        assertEquals("配对端口",fields.get(0).getHint());
        assertEquals("六位配对码",fields.get(1).getHint());
        assertFalse(fields.get(1).isSaveEnabled());
        assertEquals("配对",dialog.getButton(-1).getText().toString());
        assertEquals("打开设置",dialog.getButton(-3).getText().toString());
        assertEquals(0,Service.requests);
    }
    @Test public void offlineOriginalForm(){open(false,false);assertNull(consent);}
    @Test public void grantedOriginalForm(){open(true,true);assertNull(consent);}
    @Test public void runningWithoutGrantDoesNotOfferAuthorization(){
        open(true,false);
        assertNull(consent);
        assertFalse(DisplayHelper.ready());
    }
    @Test public void existingGrantDoesNotSelectHelper(){
        open(true,true);
        assertFalse(DisplayHelper.ready());
        assertEquals(0,Service.requests);
    }
    @Test public void openingPairingKeepsManualEntry(){
        open(true,false);
        fields.get(0).setText("46512");
        assertEquals("46512",fields.get(0).getText().toString());
        assertTrue(dialog.isShowing());
        assertEquals(0,Service.requests);
    }
}
