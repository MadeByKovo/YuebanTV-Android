# YuebanTV · 悦伴

[简体中文](README.zh-CN.md) · [GitHub release](https://github.com/MadeByKovo/YuebanTV-Android/releases/tag/v1.0.5-cover.145) · [CNB download](https://cnb.cool/madebykovo/yueban-anzhuo/-/releases/download/v1.0.5-cover.145/Yueban-315.apk)

Use an Android phone as a living-room launcher. Open apps on a connected TV, organize your own media and games, or pair a second phone as a remote on your home network.

**Android 8.0+ · 1.0.5-cover.145 · build 315 · `local.yueban.android`**

Install [Yueban-315.apk](https://github.com/MadeByKovo/YuebanTV-Android/releases/download/v1.0.5-cover.145/Yueban-315.apk). The [CNB release](https://cnb.cool/madebykovo/yueban-anzhuo/-/releases/tag/v1.0.5-cover.145) carries the same files and is the sole source for in-app updates.

APK SHA-256 `3581d4751e3aea4e6a8558a979a0938596c45d5a1da2bc79d44b269e97506f8a`

## Changes since GitHub build 286

- On some Galaxy Z Flip5 phones, a hidden task on the cover screen could leave black bars above and below the TV picture when the phone was open. Build 315 keeps those tasks intact. It skips automatic resizing if another app is visible on the cover screen, requests visibility or has an unknown display state.
- In Hongguo’s landscape episode list, move the focus with the arrow keys and press OK to switch episodes. In Douyin’s recommended feed, press Up or Down to change videos, OK to play or pause, and Right to open comments. Enable the 悦伴 · 手机遥控 accessibility service for these controls.
- If the picture still has black bars, try 快捷控制 → 镜像画面 → 自动匹配显示器. The picture may take a few seconds to settle after you connect HDMI or fold the phone.

## Phone and display requirements

- The launcher runs on Android 8.0 or later. A wired TV connection requires USB-C video output on the phone, a compatible HDMI adapter and a cable.
- Wireless debugging and display features that rely on pairing require Android 11 or later and a device that allows wireless debugging. Some phones can only mirror the screen.
- Typing into another app requires Android 13 or later. Automatic audio output switching requires Android 14 or later, system permission and device support.
- To control playback while folded, install and enable the optional cover extension on a supported Galaxy Z Flip5. HDMI with the phone open and mirroring while folded were checked on SM-F731B and SM-F731N. Display behavior on other models may vary.

## Upgrade

Install Yueban-315.apk over your current official installation to keep your data. If you already installed build 315 from CNB, you can skip this download. In-app updates continue to use CNB.

## Other features

- Return to the Cards desktop from a portrait app without rotating the phone to fix the layout.
- Use Hongguo’s native full-screen player and optionally hide the status and navigation bars across apps.
- On a supported Galaxy Z Flip5, install the optional extension to use the cover screen as a remote during HDMI playback.

[Installation and configuration](docs/install.en.md) · [Compatibility](docs/compatibility.en.md) · [Privacy](docs/security.en.md) · [Release notes](docs/release.en.md) · [Build instructions](BUILDING.md)

The interface is in Chinese. Use the HTTP remote on a trusted home network only. Enter wireless debugging codes directly on the host phone.

For feedback, include your device, Android version, build number and steps to reproduce. Keep pairing codes and personal logs private.

Project-owned and authorized code uses [Apache License 2.0](LICENSE). See [NOTICE](NOTICE.txt), [third-party notices](third_party/README.md) and [relinking materials](third_party/RELINK.md).

The combined distribution with Moonlight is available under [GPLv3](stream/LICENSE.txt). See [streaming sources and build instructions](third_party/moonlight/README.md).

## Game titles and attribution

Yueban uses IDs, titles, aliases and genres from [TitleDB](https://github.com/blawar/titledb) to identify games you import on your device. The index contains no games, keys, artwork, descriptions or download links.

TitleDB © 2019 Blake Warner, licensed under the [MIT License](third_party/asset-attributions/game-title-index-LICENSE.txt). Game names and trademarks belong to their respective owners. They identify games and do not imply affiliation or endorsement. Check permissions separately before redistributing third-party game content or artwork. [Data sources, processing and checksums](third_party/asset-attributions/game-title-index.md#english)
