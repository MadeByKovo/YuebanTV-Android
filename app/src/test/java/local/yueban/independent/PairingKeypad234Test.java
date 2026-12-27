package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Looper;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.util.ArrayList;
import java.util.List;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="zh-rCN-w960dp-h540dp-land-xhdpi-notouch-dpad")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class PairingKeypad234Test {
    Activity host;
    AlertDialog form;
    EditText port,code;
    void idle(){ Shadows.shadowOf(Looper.getMainLooper()).idle(); }
    void collect(View view,List<EditText> fields){
        if(view instanceof EditText)fields.add((EditText)view);
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),fields);
        }
    }
    void open(int style){
        host=Robolectric.buildActivity(Activity.class).setup().visible().get();
        AppleTvStyle.choose(host,style);
        HongguoDisplay.showWirelessPairing(host);
        idle();
        form=ShadowAlertDialog.getLatestAlertDialog();
        List<EditText> fields=new ArrayList<>();
        collect(form.getWindow().getDecorView(),fields);
        assertEquals(2,fields.size());
        port=fields.get(0);code=fields.get(1);
    }
    void key(AlertDialog dialog,int k){
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,k));
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,k));
        idle();
    }
    AlertDialog pad(EditText field){
        field.requestFocusFromTouch();
        key(form,KeyEvent.KEYCODE_DPAD_CENTER);
        AlertDialog pad=ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(form,pad);
        assertTrue(pad.isShowing());
        return pad;
    }
    TextView item(AlertDialog d,String id){
        TextView v=d.getWindow().getDecorView().findViewWithTag("pairing:"+id);
        assertNotNull(id,v);
        return v;
    }
    @Test public void onlyTvPairingSuppressesFloatingIme(){
        open(AppleTvStyle.TELEVISION);
        assertTrue(TvSettingsPopup.enabled(host));
        assertSame(form,ShadowAlertDialog.getLatestAlertDialog());
        assertFalse(port.getShowSoftInputOnFocus());
        assertFalse(code.getShowSoftInputOnFocus());
        assertFalse(code.isSaveEnabled());
        assertEquals(InputType.TYPE_NUMBER_VARIATION_PASSWORD,code.getInputType() & InputType.TYPE_MASK_VARIATION);
    }
    @Test public void backClosesPadThenFormAndKeepsInput(){
        open(AppleTvStyle.TELEVISION);
        AlertDialog p=pad(port);
        for(int i=0;i<5;i++)key(p,KeyEvent.KEYCODE_1+i);
        assertEquals("12345",port.getText().toString());
        assertTrue(item(p,"value").getText().toString().contains("12345"));
        key(p,KeyEvent.KEYCODE_DEL);
        assertEquals("1234",port.getText().toString());
        key(p,KeyEvent.KEYCODE_BACK);
        assertFalse(p.isShowing());
        assertTrue(form.isShowing());assertTrue(port.isFocused());
        assertEquals("1234",port.getText().toString());
        key(form,KeyEvent.KEYCODE_BACK);
        assertFalse(form.isShowing());
    }
    @Test public void touchPadMasksCodeLimitsDigitsAndDoesNotSubmit(){
        open(AppleTvStyle.TELEVISION);
        port.setText("12345");
        code.performClick();idle();
        AlertDialog p=ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(form,p);
        for(char c:"0023457".toCharArray())item(p,String.valueOf(c)).performClick();
        assertEquals("002345",code.getText().toString());
        assertFalse(item(p,"value").getText().toString().contains("002345"));
        assertFalse(item(p,"value").isSaveEnabled());
        item(p,"删除").performClick();item(p,"8").performClick();
        item(p,"完成").performClick();idle();
        assertEquals("002348",code.getText().toString());
        assertEquals("12345",port.getText().toString());
        assertFalse(p.isShowing());assertTrue(form.isShowing());assertTrue(code.isFocused());
        assertEquals("配对",form.getButton(-1).getText().toString());
    }
    @Test public void switchToSystemRetainsInputAndAllowsReturningToPad(){
        open(AppleTvStyle.TELEVISION);
        AlertDialog p=pad(port);
        key(p,KeyEvent.KEYCODE_NUMPAD_3);
        item(p,"系统键盘").performClick();idle();
        assertFalse(p.isShowing());assertTrue(form.isShowing());assertTrue(port.isFocused());
        assertEquals("3",port.getText().toString());
        p=pad(port);
        assertEquals("3",item(p,"value").getText().toString());
        form.dismiss();idle();assertFalse(p.isShowing());
    }
    @Test public void hardwareDigitsWithoutOpeningPad(){
        open(AppleTvStyle.TELEVISION);
        port.requestFocusFromTouch();
        key(form,KeyEvent.KEYCODE_4);
        assertSame(form,ShadowAlertDialog.getLatestAlertDialog());
        assertEquals("4",port.getText().toString());
    }
    @Test public void classicKeepsStandardKeyboard(){
        open(AppleTvStyle.CLASSIC);
        assertTrue(port.getShowSoftInputOnFocus());assertTrue(code.getShowSoftInputOnFocus());
        code.performClick();idle();assertSame(form,ShadowAlertDialog.getLatestAlertDialog());
    }
    @Test public void gridAndReadoutFitTogether() throws Exception {
        open(AppleTvStyle.TELEVISION);
        AlertDialog p=pad(port);
        View panel=p.getWindow().getDecorView();
        assertEquals(Gravity.BOTTOM,p.getWindow().getAttributes().gravity & Gravity.VERTICAL_GRAVITY_MASK);
        int width=p.getWindow().getAttributes().width;
        panel.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.AT_MOST));
        panel.layout(0,0,width,panel.getMeasuredHeight());
        assertTrue(item(p,"1").isFocused());
        String dest=System.getenv("PAIRING_PREVIEW");
        if(dest!=null){
            android.graphics.Bitmap b=android.graphics.Bitmap.createBitmap(panel.getWidth(),panel.getHeight(),android.graphics.Bitmap.Config.ARGB_8888);
            panel.draw(new android.graphics.Canvas(b));
            try(java.io.FileOutputStream f=new java.io.FileOutputStream(dest)){
                assertTrue(b.compress(android.graphics.Bitmap.CompressFormat.PNG,100,f));
            }
        }
        android.graphics.Rect value=new android.graphics.Rect();
        assertTrue(item(p,"value").getGlobalVisibleRect(value));
        for(String name:"1 2 3 4 5 6 7 8 9 删除 0 完成 系统键盘".split(" ")){
            TextView button=item(p,name);
            android.graphics.Rect box=new android.graphics.Rect();
            assertTrue(name,button.getGlobalVisibleRect(box));
            assertEquals(button.getHeight(),box.height());
            assertTrue(box.top>=value.bottom);
        }
        assertTrue(item(p,"1").requestFocusFromTouch());
        assertSame(item(p,"2"),item(p,"1").focusSearch(View.FOCUS_RIGHT));
        assertSame(item(p,"4"),item(p,"1").focusSearch(View.FOCUS_DOWN));
        key(p,KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("1",port.getText().toString());

    }
}
