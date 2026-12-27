package local.yueban.independent;

import android.widget.LinearLayout;

/** All home settings hosts retain the same lifecycle and key routing. */
abstract class DesktopSettings {
    abstract void build(LinearLayout root);
    abstract boolean refreshValues();
    abstract void saveOffset();
    abstract boolean key(int key);
    abstract boolean back();
    abstract void restore();
}
