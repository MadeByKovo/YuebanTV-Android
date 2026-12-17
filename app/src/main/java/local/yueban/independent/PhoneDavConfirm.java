package local.yueban.independent;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

final class PhoneDavConfirm {
    static void show(Activity activity, PhoneSetupConfig config) {
        PhoneDavDraft selected = config.pendingDraft();
        if (selected == null) {
            Toast.makeText(activity, "请先用手机提交 WebDAV 名称和地址", Toast.LENGTH_SHORT).show();
            return;
        }
        ScrollView scroll = new ScrollView(activity);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = SettingsUi.dp(activity, 14);
        body.setPadding(pad, 0, pad, 0);
        scroll.addView(body);

        TextView source = new TextView(activity);
        source.setText("来源：" + selected.name + "\n请核对接收账号密码的 HTTPS 地址");
        source.setTextSize(16);
        body.addView(source);
        TextView endpoint = new TextView(activity);
        endpoint.setText(selected.url);
        endpoint.setTextSize(17);
        endpoint.setTextDirection(View.TEXT_DIRECTION_LTR);
        endpoint.setTextColor(android.graphics.Color.WHITE);
        endpoint.setPadding(0, pad / 2, 0, pad);
        body.addView(endpoint);
        EditText user = input(activity, body, "用户名（匿名可留空）", InputType.TYPE_TEXT_VARIATION_NORMAL);
        EditText password = input(activity, body, "密码（匿名可留空）", InputType.TYPE_TEXT_VARIATION_PASSWORD);
        TextView status = new TextView(activity);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status);

        AlertDialog dialog = SettingsUi.dialog(activity).setTitle("在盒子上确认 WebDAV")
            .setView(scroll).setPositiveButton("测试并保存", null).setNegativeButton("返回", null).create();
        dialog.setOnDismissListener(d -> {
            user.getText().clear();
            password.getText().clear();
        });
        dialog.setOnShowListener(d -> {
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setOnClickListener(v -> {
                String username = user.getText().toString();
                String secret = password.getText().toString();
                status.setText("盒子正在连接此地址…");
                save.setEnabled(false);
                user.setEnabled(false);
                password.setEnabled(false);
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
                dialog.setCancelable(false);
                new Thread(() -> {
                    String failure = null;
                    try { config.confirmDav(selected, username, secret); }
                    catch (PhoneSetupConfig.InputError e) { failure = e.getMessage(); }
                    catch (Exception e) { failure = "盒子未能保存来源，请重试。"; }
                    String result = failure;
                    activity.runOnUiThread(() -> {
                        if (activity.isFinishing() || activity.isDestroyed() || !dialog.isShowing()) return;
                        if (result == null) {
                            dialog.dismiss();
                            Toast.makeText(activity, "WebDAV 来源已保存", Toast.LENGTH_LONG).show();
                        } else {
                            status.setText(result);
                            dialog.setCancelable(true);
                            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(true);
                            save.setEnabled(true);
                            user.setEnabled(true);
                            password.setEnabled(true);
                        }
                    });
                }, "yueban-confirm-webdav").start();
            });
        });
        dialog.show();
    }

    private static EditText input(Activity activity, LinearLayout body, String hint, int variation) {
        EditText field = new EditText(activity);
        field.setSingleLine();
        field.setHint(hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | variation);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        body.addView(field);
        return field;
    }
}
