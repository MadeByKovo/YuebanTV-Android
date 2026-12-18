# 悦伴

[English](README.md) · [GitHub 发行页](https://github.com/MadeByKovo/YuebanTV-Android/releases/tag/v1.0.5-cover.33) · [CNB 正式发行页](https://cnb.cool/madebykovo/yueban-anzhuo/-/releases/tag/v1.0.5-cover.33)

悦伴是开放式家庭娱乐管理平台。你可以在电视界面管理自己的媒体、游戏和运行环境，也可以在信任的家庭局域网内配对手机遥控。第三方应用及运行资源由用户自行选择、合法取得并安装。

**[下载悦伴 1.0.5-cover.33（203）](https://github.com/MadeByKovo/YuebanTV-Android/releases/download/v1.0.5-cover.33/Yueban-203.apk)**

悦伴 203 新增电脑串流。电脑运行 Sunshine，手机和电脑连到同一局域网，在经典桌面选「电脑串流」，或在海报桌面选「串流」。找不到电脑时可以手动添加。配对时，在电脑端输入悦伴显示的 PIN。

修复连接 HDMI 后串流设置、选择电脑和应用列表的画面偏移。优化 Galaxy Z Flip5 合盖时的横屏方向、首页焦点和副屏按键反馈。

视频壁纸支持 MOV 和 MP4，单个文件最大 1 GiB，需要手机支持对应编码。游戏内存档完成并正常退出后，可以直接选择下一款游戏，悦伴会先检查上一次退出状态。

电脑串流需要 64 位 ARM 环境。建议升级前备份重要存档，已安装副屏扩展 1.1 的用户只需更新主应用。

红果优先使用播放器自带的「全屏观看」。普通打开或按遥控全屏键不会调整手机整体比例。缺少全屏入口时，可在悦伴长按红果图标，选择「红果全屏适配」。手动适配可能重开红果并短暂调整手机画面，启动后会尝试恢复原比例，无需等到选剧。

在「悦伴设置 → 画面与显示 → 全局上下栏自动隐藏」中开启后，所有应用的状态栏和导航栏都会尝试自动收起，从屏幕顶部或底部向内滑可临时显示。支持无线调试的 Android 11 及以上手机可用悦伴已有的本机配对，无需另装 Shizuku。也可使用已授权的 Shizuku。实际效果取决于手机系统和应用。

退出悦伴或拔掉 HDMI 后，全局设置仍会保留。卸载悦伴、清除数据或撤销授权前，请先回到同一入口，选择「恢复开启前设置」。如果确认后回到「桌面与导航」，重新选择「画面与显示」即可查看状态。

同包名、同签名的旧版可保留数据覆盖升级。

- [首次安装、第三方环境与设备兼容性](docs/安装与兼容性.md)
- [隐私政策与安全使用](docs/隐私与安全.md)
- [更新日志](CHANGELOG.md)
- [源码构建与本地输入](BUILDING.md) · [第三方组件及版权声明](third_party/README.md) · [重链接及重新组合](third_party/RELINK.md)
- [电脑串流源码与许可](third_party/moonlight/README.md) · [项目许可证](LICENSE) · [发行声明](NOTICE.txt)

项目自有及获准按该许可分发的代码使用 Apache License 2.0。各第三方组件、产品标识、赞赏码、游戏数据及游戏美术按各自权利范围使用。

本版 APK 的 SHA-256 为 `9b5c07dbafd84e153e69ab2af005a9ee970f35b5cdff30cd3517f96ec8249c00`。

应用内更新继续使用 CNB。GitHub 与 CNB 的同版 APK、源码附件和校验文件完全相同。

网页遥控使用 HTTP，请仅在可信家庭网络启用。建议在主机上直接输入无线调试配对码。

[兼容性](docs/compatibility.zh-CN.md) · [发行说明](docs/release.zh-CN.md)。

## 游戏名称与版权

悦伴在本机使用 [TitleDB](https://github.com/blawar/titledb) 的游戏编号、名称、别名和类型，识别你自行导入的游戏。索引不含游戏本体、密钥、图片、简介或下载链接。

TitleDB © 2019 Blake Warner，采用 [MIT 许可](third_party/asset-attributions/game-title-index-LICENSE.txt)。游戏名称和商标归各自权利人所有，仅用于识别，不表示官方合作或背书。再分发第三方游戏内容或美术素材前，请另行核实授权。[查看数据来源、处理方式和校验值](third_party/asset-attributions/game-title-index.md)


包含 Moonlight 的组合版本按 [GPLv3](stream/LICENSE.txt) 分发，悦伴自有代码仍可单独按 Apache 2.0 使用。[串流组件与构建方法](third_party/moonlight/README.md)
