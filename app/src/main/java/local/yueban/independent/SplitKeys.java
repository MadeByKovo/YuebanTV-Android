package local.yueban.independent;
import android.view.KeyEvent;
final class SplitKeys {
 static boolean allowed(int k){return k==KeyEvent.KEYCODE_FORWARD_DEL||k>=KeyEvent.KEYCODE_F1&&k<=KeyEvent.KEYCODE_F12||k==KeyEvent.KEYCODE_PROG_RED||k==KeyEvent.KEYCODE_PROG_GREEN||k==KeyEvent.KEYCODE_PROG_YELLOW||k==KeyEvent.KEYCODE_PROG_BLUE||k==KeyEvent.KEYCODE_MEDIA_RECORD;}
}
