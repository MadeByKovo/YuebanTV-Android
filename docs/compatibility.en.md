# Device compatibility

## Build 315

- The launcher runs on Android 8.0 or later. A wired TV connection requires USB-C video output on the phone, a compatible HDMI adapter and a cable.
- Wireless debugging and display features that rely on pairing require Android 11 or later and a device that allows wireless debugging. Some phones can only mirror the screen.
- Typing into another app requires Android 13 or later. Automatic audio output switching requires Android 14 or later, system permission and device support.
- To control playback while folded, install and enable the optional cover extension on a supported Galaxy Z Flip5. HDMI with the phone open and mirroring while folded were checked on SM-F731B and SM-F731N. Display behavior on other models may vary.

## Build 286

Android 8.0 (API 26) or later is required. To use the Galaxy Z Flip5 cover remote, install and enable cover extension 1.1. Connect HDMI before folding the phone and unlocking the cover screen. After a brief disconnect, Yueban needs to recognize the original display and task to resume automatically. If you unplug and reconnect several times, the phone's aspect ratio and text size may take a few seconds to settle. Some apps lock the screen to portrait.

The cover remote’s full-screen button (全屏) requires the app remote accessibility service. Show the player controls first. If Yueban cannot identify a single full-screen button, select it in the player.

## Build 267

Android 8.0 (API 26) or later is required. On a Galaxy Z Flip5 SM-F731N, build 267 installed over 266. The installed APK matched the signed release file. The data directory, default launcher and cover extension version stayed the same. The update checks in build 226 accepted the signed APK in an offline test. A direct over-the-air update from 226 on a phone was not part of that test.

## Build 203

PC streaming requires ARM64. The streaming library uses 4 KiB ELF alignment and may fail to load on devices that require 16 KiB alignment. After an in-place update from 202 to 203 on a Galaxy Z Flip5 SM-F731N, all three streaming menus filled a 1920 × 1080 HDMI display in both templates. This layout check did not test playback or physical controllers.

## Build 190

Android 8.0 (API 26) or later is required. On a Galaxy Z Flip5 SM-F731B, build 190 installed over 189 with data retained. We used local wireless debugging to turn auto-hide on, restore the previous setting and enable it again. We did not test Shizuku or a direct online upgrade from build 12 in that session. System bars and HDMI behavior vary by device.
