package local.yueban.independent;

// Adapted from CoverPanel 265 CoverPadTouch at 1d0959d. Commands run synchronously.

import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** One gesture owns one pointer. Holding an arrow repeats only after the listener accepts the previous key. */
final class CoverPadTouch implements View.OnTouchListener, View.OnAttachStateChangeListener {
    private final CoverV2 activity;
    private final String arrow;
    private final int slop;
    private float originX, originY;
    private boolean active, moved, held;
    private View owner;

    CoverPadTouch(CoverV2 activity) { this(activity, null); }
    CoverPadTouch(CoverV2 activity, String arrow) {
        this.activity = activity;
        this.arrow = arrow;
        slop = ViewConfiguration.get(activity.root.getContext()).getScaledTouchSlop();
    }

    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            if (!active || !owner.isAttachedToWindow() || !owner.isShown() || !activity.remoteVisible()) {
                cancel();
                return;
            }
            held = true;
            if (activity.remoteVisible()) {
                owner.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                activity.control(arrow);
            }
            owner.postDelayed(this, ViewConfiguration.getKeyRepeatDelay());
        }
    };

    void cancel() {
        if (activity.activePad == this) activity.activePad = null;
        active = false;
        if (owner != null) {
            owner.removeOnAttachStateChangeListener(this);
            owner.removeCallbacks(repeat);
            owner.setPressed(false);
        }
    }

    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void onViewDetachedFromWindow(View view) { cancel(); }

    @Override public boolean onTouch(View view, MotionEvent event) {
        float x = event.getX(), y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (activity.activePad != null) activity.activePad.cancel();
                activity.activePad = this;
                owner = view;
                owner.addOnAttachStateChangeListener(this);
                active = true;
                moved = held = false;
                originX = x;
                originY = y;
                view.drawableHotspotChanged(x, y);
                view.setPressed(true);
                if (arrow != null) view.postDelayed(repeat, ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                cancel();
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (!active) break;
                float dx = x - originX, dy = y - originY;
                moved |= Math.max(Math.abs(dx), Math.abs(dy)) > slop;
                // A swipe belongs to the pad where it started, even if it ends beyond its short edge.
                if (arrow != null && (x < -slop || y < -slop
                        || x >= view.getWidth() + slop || y >= view.getHeight() + slop)) {
                    cancel();
                    break;
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    cancel();
                    if (held) break;
                    if (arrow != null || !moved) {
                        view.performClick();
                    } else if (Math.max(Math.abs(dx), Math.abs(dy)) > slop && Math.abs(dx) != Math.abs(dy)) {
                        String command = Math.abs(dx) > Math.abs(dy)
                                ? (dx > 0 ? "RIGHT" : "LEFT") : (dy > 0 ? "DOWN" : "UP");
                        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        activity.control(command);
                    }
                }
                break;
            default:
                break;
        }
        return true;
    }
}
