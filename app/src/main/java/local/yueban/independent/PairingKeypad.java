package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Local to the wide TV pairing form. A floating IME can cover the entire dialog. */
final class PairingKeypad {
    private final Activity host;
    private final AlertDialog form;
    private final EditText code;
    private AlertDialog pad;
    private boolean systemRequested;

    static void bind(Activity host, AlertDialog form, EditText port, EditText code) {
        PairingKeypad keys = new PairingKeypad(host, form, code);
        keys.prepare(port, 5);
        keys.prepare(code, 6);
        form.setOnDismissListener(d -> {
            if (keys.pad != null) keys.pad.dismiss();
        });
    }

    private PairingKeypad(Activity host, AlertDialog form, EditText code) {
        this.host = host;
        this.form = form;
        this.code = code;
    }

    private void prepare(EditText field, int limit) {
        field.setShowSoftInputOnFocus(false);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        field.setOnClickListener(v -> open(field));
        field.setOnKeyListener((v, key, event) -> {
            if (hardware(field, null, key, event)) return true;
            if (key != KeyEvent.KEYCODE_DPAD_CENTER && key != KeyEvent.KEYCODE_ENTER
                    && key != KeyEvent.KEYCODE_NUMPAD_ENTER && key != KeyEvent.KEYCODE_BUTTON_A) return false;
            if (event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled()) open(field);
            return true;
        });
    }

    private void open(EditText field) {
        if (pad != null || !form.isShowing() || host.isFinishing() || host.isDestroyed()) return;
        ResponsiveLayout layout = ResponsiveLayout.from(host);
        float unit = Math.min(layout.availableWidthPx / 1920f, layout.availableHeightPx / 1080f);
        int gap = Math.max(1, Math.round(16 * unit));
        LinearLayout body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        LinearLayout header = new LinearLayout(host);
        body.addView(header, -1, Math.round(104 * unit));
        TextView title = new TextView(host);
        title.setText(field.getHint());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, 38 * unit);
        title.setGravity(Gravity.CENTER);
        header.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        TextView value = new TextView(host);
        value.setTag("pairing:value");
        value.setSingleLine(true);
        value.setSaveEnabled(false);
        value.setGravity(Gravity.CENTER);
        value.setTextSize(TypedValue.COMPLEX_UNIT_PX, 48 * unit);
        value.setBackground(TvSettingsScene.round(0x20ffffff, Math.round(20 * unit)));
        header.addView(value, new LinearLayout.LayoutParams(0, -1, 2));
        showValue(field, value);

        String[][] rows = {{"1","2","3"}, {"4","5","6"}, {"7","8","9"}, {"删除","0","完成"}, {"系统键盘"}};
        for (String[] labels : rows) {
            LinearLayout row = new LinearLayout(host);
            LinearLayout.LayoutParams line = new LinearLayout.LayoutParams(-1, Math.round(96 * unit));
            line.topMargin = gap;
            body.addView(row, line);
            for (String label : labels) {
                Button key = new Button(host);
                key.setTag("pairing:" + label);
                key.setText(label);
                key.setOnClickListener(v -> edit(field, value, label));
                LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, -1, 1);
                if (row.getChildCount() > 0) slot.setMarginStart(gap);
                row.addView(key, slot);
            }
        }
        // The child owns Back, including gesture Back. Never submit from the keypad.
        systemRequested = false;
        pad = SettingsUi.dialog(host).setView(body).create();
        pad.getWindow().setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        pad.getWindow().setDimAmount(.88f);
        pad.setOnKeyListener((dialog, key, event) -> hardware(field, value, key, event));
        pad.setOnDismissListener(d -> {
            pad = null;
            if (form.isShowing() && field.isAttachedToWindow()) {
                field.requestFocusFromTouch();
                field.setSelection(field.length());
                if (systemRequested) field.post(() -> {
                    if (!form.isShowing() || !field.isFocused() || pad != null) return;
                    if (android.os.Build.VERSION.SDK_INT >= 30 && field.getWindowInsetsController() != null) {
                        field.getWindowInsetsController().show(WindowInsets.Type.ime());
                    } else {
                        InputMethodManager ime = host.getSystemService(InputMethodManager.class);
                        if (ime != null) ime.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
                    }
                });
            }
        });
        pad.show();
    }

    // Some remotes supply a digit key code without a printable character.
    private boolean hardware(EditText field, TextView value, int key, KeyEvent event) {
        if (!event.hasNoModifiers()) return false;
        String input;
        if (key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9)
            input = String.valueOf(key - KeyEvent.KEYCODE_0);
        else if (key >= KeyEvent.KEYCODE_NUMPAD_0 && key <= KeyEvent.KEYCODE_NUMPAD_9)
            input = String.valueOf(key - KeyEvent.KEYCODE_NUMPAD_0);
        else if (key == KeyEvent.KEYCODE_DEL) input = "删除";
        else return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0)
            edit(field, value, input);
        return true;
    }

    private void edit(EditText field, TextView value, String key) {
        if (value != null && (pad == null || !pad.isShowing())) return;
        if ("完成".equals(key) || "系统键盘".equals(key)) {
            systemRequested = "系统键盘".equals(key);
            pad.dismiss();
            return;
        }
        int start = Math.min(field.getSelectionStart(), field.getSelectionEnd());
        int end = Math.max(field.getSelectionStart(), field.getSelectionEnd());
        if (start < 0 || value != null) start = end = field.length();
        if ("删除".equals(key)) {
            if (start == end && start > 0) start--;
            field.getText().delete(start, end);
        } else {
            field.getText().replace(start, end, key);
        }
        if (value != null) showValue(field, value);
    }

    private void showValue(EditText field, TextView value) {
        if (field.length() == 0) value.setText(field == code ? "请输入六位数字" : "请输入端口号");
        else if (field == code) {
            StringBuilder mask = new StringBuilder();
            for (int i = 0; i < field.length(); i++) mask.append("● ");
            value.setText(mask.toString().trim());
        }
        else value.setText(field.getText().toString());
    }
}
