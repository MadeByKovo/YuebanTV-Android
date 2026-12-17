package local.yueban.independent;
import android.view.KeyEvent;
final class RemoteKeys {
    static int normalize(int key,boolean editing) {
        if(editing)return key;
        switch(key) {
            case KeyEvent.KEYCODE_ENTER:case KeyEvent.KEYCODE_NUMPAD_ENTER:case KeyEvent.KEYCODE_BUTTON_A:return KeyEvent.KEYCODE_DPAD_CENTER;
            case KeyEvent.KEYCODE_BUTTON_START:return KeyEvent.KEYCODE_MENU;
            case KeyEvent.KEYCODE_ESCAPE:case KeyEvent.KEYCODE_BUTTON_B:return KeyEvent.KEYCODE_BACK;
            default:return key;
        }
    }
}
