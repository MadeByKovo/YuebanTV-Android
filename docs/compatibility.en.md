# Device compatibility

## Build 203

PC streaming requires ARM64. The streaming library uses 4 KiB ELF alignment and may fail to load on devices that require 16 KiB alignment. After an in-place update from 202 to 203 on a Galaxy Z Flip5 SM-F731N, all three streaming menus filled a 1920 × 1080 HDMI display in both templates. This layout check did not test playback or physical controllers.

## Build 190

Android 8.0 (API 26) or later is required. On a Galaxy Z Flip5 SM-F731B, build 190 installed over 189 with data retained. We used local wireless debugging to turn auto-hide on, restore the previous setting and enable it again. We did not test Shizuku or a direct online upgrade from build 12 in that session. System bars and HDMI behavior vary by device.
