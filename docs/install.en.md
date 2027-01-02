# Install and configure Yueban

1. Download `Yueban-315.apk` and `SHA256SUMS` from the [same release](https://github.com/MadeByKovo/YuebanTV-Android/releases/tag/v1.0.5-cover.145). On macOS run `shasum -a 256 Yueban-315.apk` and compare the full digest with the APK entry.
2. Back up important saves. Install over an older official build with the same package and certificate. If installation fails, keep the app and its data. A separate phone or legacy cover-screen edition uses a different package and does not migrate automatically.
3. Allow installation from your chosen browser or file manager if prompted. After confirming installation, revoke that permission. Select “先用悦伴” to start. You can set up the default launcher, phone remote and game runtimes later.

## After updating

Select 设置向导 in Yueban settings. You can skip any step. A paired phone can open the setup wizard (设置向导) or system checks (系统检测) from 配置中心. On the cover screen, open 更多 for the wizard or troubleshooting (故障排查). During playback, tap 恢复双屏 to check which app the remote controls.

### Desktop and favorites

Choose 卡片桌面 under 界面风格 if you prefer the previous Classic sidebar. On the Minimal desktop, hold OK in Quick Controls and select 添加入口 to add shortcuts without resetting the panel.

Open 悦伴设置 → 首页与应用 → 图标与位置 to pin icons, turn on folders or transfer a layout (桌面迁移). Review the import preview before confirming. Layout files contain app information and icons. Back up game saves separately.

To sort favorites from a paired phone, open 主机设置 → 常用应用. On Minimal, tap an icon to rename the app or choose an image. You can keep locked home positions when saving a new favorites order.

## Optional setup

For the remote, connect both devices to a trusted LAN and scan the QR code under “手机遥控”. Obtain a compatible game runtime separately. Test your own games and saves there before granting access to the game folder in Android.

For the Galaxy Z Flip5 cover remote, enter extension code `731001`, review the component and install it. Enable it under “版本与更新 → 副屏扩展”. With HDMI connected, close the phone and unlock the cover screen within 45 seconds.

If HDMI drops, keep the phone folded, reconnect the same display and unlock the cover screen within two minutes of the first disconnect. Repeated disconnects do not extend that time. For automatic recovery, Yueban needs the display helper or authorized wireless debugging to identify the original display and task.

The cover remote now has a full-screen button (全屏) in place of Play/Pause. Enable the app remote accessibility service and show the player controls before tapping it. See [device compatibility](compatibility.en.md).

For system bars, find 全局上下栏自动隐藏 in settings. On Android 11+ with wireless debugging, connect to trusted Wi-Fi and enter the current pairing port and pairing code in Yueban. Restore your previous setting in Yueban before removing access.
