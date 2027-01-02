# 悦伴

[English](README.md) · [GitHub 发行页](https://github.com/MadeByKovo/YuebanTV-Android/releases/tag/v1.0.5-cover.145) · [CNB 正式发行页](https://cnb.cool/madebykovo/yueban-anzhuo/-/releases/tag/v1.0.5-cover.145)

悦伴是开放式家庭娱乐管理平台。你可以在电视界面管理自己的媒体、游戏和运行环境，也可以在信任的家庭局域网内配对手机遥控。第三方应用及运行资源由用户自行选择、合法取得并安装。

**[下载悦伴 1.0.5-cover.145（315）](https://github.com/MadeByKovo/YuebanTV-Android/releases/download/v1.0.5-cover.145/Yueban-315.apk)**

## 从 GitHub 286 升级到 315

- 部分 Galaxy Z Flip5 展开连接电视时，副屏留下的隐藏任务曾导致画面上下出现黑边。315 修复了这个问题，保留后台任务。其他应用正在副屏显示、请求显示或状态不明时，悦伴会跳过这次自动调整。
- 红果横屏选集可用方向键移动焦点，按确认才切集。抖音推荐视频支持上下切换、确认播放或暂停、向右查看评论。需开启「悦伴 · 手机遥控」无障碍服务。
- 镜像画面仍有黑边时，可在「快捷控制 → 镜像画面」选择「自动匹配显示器」。连接或合盖后，画面可能需要几秒钟稳定。

## 手机和系统要求

- Android 8.0 及以上可安装。只使用悦伴桌面，无需开启无线调试。
- 有线连接电视需要手机支持 USB-C 视频输出，并配合兼容的 HDMI 转接器和线缆。仅有 USB-C 接口无法保证视频输出。
- 无线调试配对及依赖配对的显示增强需要 Android 11 及以上，系统须开放无线调试。电视能同步显示手机画面，也可能无法单独运行第三方应用。
- 跨应用遥控需要开启无障碍服务「悦伴 · 手机遥控」。向其他应用输入文字需要 Android 13 及以上。自动切换音频输出需要 Android 14 及以上，并受系统授权和设备支持限制。
- 合盖副屏控制重点适配三星 Galaxy Z Flip5，需另装并启用副屏扩展。SM-F731B 和 SM-F731N 已验证本次展开接线和合盖镜像。其他机型的独立双屏、自动铺满和拔线恢复需实机确认。

## 升级方式

使用官方更新源的旧版悦伴普通版开启自动检查后，可按提示下载并确认安装，也可在「版本与更新」中手动检查。直接覆盖升级即可，无需卸载。已安装同一份 315 的用户无需重复安装。

## 使用提示

红果优先使用播放器自带的「全屏观看」。普通打开或按遥控全屏键不会调整手机整体比例。缺少全屏入口时，可在悦伴长按红果图标，选择「红果全屏适配」。手动适配可能重开红果并短暂调整手机画面，启动后会尝试恢复原比例，无需等到选剧。

开启「全局上下栏自动隐藏」后，所有应用的状态栏和导航栏都会尝试自动收起，从屏幕顶部或底部向内滑可临时显示。支持无线调试的 Android 11 及以上手机可用悦伴已有的本机配对，无需另装 Shizuku。实际效果取决于手机系统和应用。

退出悦伴或拔掉 HDMI 后，全局设置仍会保留。卸载悦伴、清除数据或撤销授权前，请先回到同一入口，选择「恢复开启前设置」。

[获取同版源码和校验文件](https://github.com/MadeByKovo/YuebanTV-Android/releases/tag/v1.0.5-cover.145) · [查看升级说明](docs/安装与兼容性.md)

- [首次安装、第三方环境与设备兼容性](docs/安装与兼容性.md)
- [隐私政策与安全使用](docs/隐私与安全.md)
- [更新日志](CHANGELOG.md)
- [源码构建与本地输入](BUILDING.md) · [第三方组件及版权声明](third_party/README.md) · [重链接及重新组合](third_party/RELINK.md)
- [电脑串流源码与许可](third_party/moonlight/README.md) · [项目许可证](LICENSE) · [发行声明](NOTICE.txt)

项目自有及获准按该许可分发的代码使用 Apache License 2.0。各第三方组件、产品标识、赞赏码、游戏数据及游戏美术按各自权利范围使用。

本版 APK 的 SHA-256 为 `3581d4751e3aea4e6a8558a979a0938596c45d5a1da2bc79d44b269e97506f8a`。

应用内更新继续使用 CNB。GitHub 与 CNB 的同版 APK、源码附件和校验文件完全相同。

网页遥控使用 HTTP，请仅在可信家庭网络启用。建议在主机上直接输入无线调试配对码。

[兼容性](docs/compatibility.zh-CN.md) · [发行说明](docs/release.zh-CN.md)。

## 游戏名称与版权

悦伴在本机使用 [TitleDB](https://github.com/blawar/titledb) 的游戏编号、名称、别名和类型，识别你自行导入的游戏。索引不含游戏本体、密钥、图片、简介或下载链接。

TitleDB © 2019 Blake Warner，采用 [MIT 许可](third_party/asset-attributions/game-title-index-LICENSE.txt)。游戏名称和商标归各自权利人所有，仅用于识别，不表示官方合作或背书。再分发第三方游戏内容或美术素材前，请另行核实授权。[查看数据来源、处理方式和校验值](third_party/asset-attributions/game-title-index.md)

包含 Moonlight 的组合版本按 [GPLv3](stream/LICENSE.txt) 分发，悦伴自有代码仍可单独按 Apache 2.0 使用。[串流组件与构建方法](third_party/moonlight/README.md)
