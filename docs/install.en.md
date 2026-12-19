# Install and configure Yueban

1. Download `Yueban-217.apk` and `SHA256SUMS` from the [same release](https://github.com/MadeByKovo/YuebanTV-Android/releases/tag/v1.0.5-cover.47). On macOS run `shasum -a 256 Yueban-217.apk` and compare the full digest with the APK entry.
2. Back up important saves. Install over an older official build with the same package and certificate. If installation fails, keep the app and its data. A separate phone or legacy cover-screen edition uses a different package and does not migrate automatically.
3. Allow installation from your chosen browser or file manager if prompted. After confirming installation, revoke that permission. Select “直接进入悦伴” to start. You can set up the default launcher, phone remote and game runtimes later.

## Optional setup

For the remote, connect both devices to a trusted LAN and scan the QR code under “手机遥控”. Obtain a compatible game runtime separately. Test your own games and saves there before granting access to the game folder in Android.

For the Galaxy Z Flip5 cover remote, enter extension code `731001`, review the component and install it. Enable it under “版本与更新 → 副屏扩展”. With HDMI connected, close the phone and unlock the cover screen within 45 seconds. See [device compatibility](compatibility.en.md).

For system bars, follow the [display instructions](release.en.md). On Android 11+ with wireless debugging, connect to trusted Wi-Fi and enter the current pairing port and pairing code in Yueban. You can also use an authorized Shizuku service. Restore your previous setting in Yueban before removing access.
