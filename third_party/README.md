# 悦伴普通版的第三方源码与声明

这些材料对应悦伴普通版 1.0.4（5）的无线配对、网络通信、媒体播放及显示功能。项目方对有权授权的第一方代码采用 Apache-2.0。各第三方作者保留原有权利。随附的声明、准确版本和上游摘要可按组件查询。[版权声明](notices/NOTICE.txt) · [制品坐标](upstream-artifacts.tsv)

| 组件 | 交付材料与用途 |
|---|---|
| 电脑串流 | [Moonlight、ShieldControllerExtensions、音视频及网络依赖](moonlight/README.md) |
| libadb-android 3.1.1 | 冻结项目采用上游的 Apache-2.0 许可选项，保留 BSD-3-Clause、MIT 等原始来源段落。逐件清单登记 19 个上游文件，16 个保持原样，3 个在源文件首行声明本地修改。改动涉及 AdbConnection、PairingConnectionCtx 和 SslUtils。[本地修改与摘要](libadb-provenance.tsv) · [工程源文件](../app/libs/libadb-src) · [上游提交](https://github.com/MuntashirAkon/libadb-android/tree/c849886ebc6d48e7b46d967e78a6bb65c90c3b74) |
| SPAKE2 Android 2.2.1 | 交付无线配对的 Java 绑定、JNI、C 实现、头文件、配置和库级构建说明。LGPLv3、GPLv3 及 C 部分的 LGPL-2.1-or-later、ISC、MIT、Apache-2.0 和公有领域来源声明随附。[源码](spake2) · [重链接及交付范围](RELINK.md) · [许可](notices/licenses) |
| Conscrypt Android 2.5.3 | Android AAR 含 BoringSSL 与 NDK C++ 运行库等。提供 Apache 许可、上游 NOTICE 和十份原生及衍生代码声明。[原始声明](notices/licenses/conscrypt) · [上游版本](https://github.com/google/conscrypt/tree/2.5.3) |
| Shizuku 客户端 13.1.5 | API、AIDL、shared、provider 的坐标均列入制品表，保留上游 MIT 许可。用户自备的 Shizuku 管理器及服务属于独立应用。[上游许可](notices/licenses/Shizuku-API-MIT.txt) |
| OkHttp 4.12.0、Okio 3.6.0 | 组件采用 Apache-2.0。OkHttp 内的公共后缀列表另用 MPL-2.0，提供可编辑源、生成代码、原始版权与来源。[数据及生成程序](publicsuffix) · [MPL 条文](notices/licenses/MPL-2.0.txt) |
| AndroidX、Media3、Guava、ZXing、Kotlin、JetBrains、Bouncy Castle | 按清单中的版本保留适用的 Apache-2.0 或 Bouncy Castle 许可。[Apache-2.0](notices/licenses/Apache-2.0.txt) · [Bouncy Castle](notices/licenses/BouncyCastle.html) |
| HDMI 显示附件 | 冻结包显示封装器与 scrcpy-server 5.0.1 相同。提供其 Apache-2.0 和 AOSP 接口声明，以及与物理面板助手对应、已获授权的 PhonePanel.java。cutout 助手及其余两件均已从源码按冻结摘要复建。三件源码入口与编译参数见 [组件重建工具](../tools/build_display.py)。[面板助手源文件](display_helpers/PhonePanel.java) · [显示相关声明](notices/licenses/display-helpers) · [scrcpy 5.0.1 上游](https://github.com/Genymobile/scrcpy/tree/v5.0.1) |
| 字体与字标 | 收录 Noto Sans SC 的 OFL 和悦伴字标所用 Source Han Sans 字体子集声明。[素材署名](asset-attributions) |
| 190 号游戏名称索引 | TitleDB © 2019 Blake Warner，采用 [MIT 许可](asset-attributions/game-title-index-LICENSE.txt)。编号、名称、别名和类型用于本地识别。该许可不授予第三方游戏封面的再分发权。[数据来源、版权与校验值](asset-attributions/game-title-index.md) |

这份目录准备了已核对的组件材料。完整应用的接收者重组和最终发行制品的对应关系，须在最终资源与制品确定后验证。


## 普通版内部整改构建

- 运行依赖索引补录 Media3 UI 1.8.0，见 distribution/runtime-artifacts.tsv。清单中的 Okio 通用坐标和 SPAKE2 AAR 是历史解析信息，不代表当前构建另打包了一份对应二进制。Android 使用的 Okio JVM 3.6.0 已核对，SPAKE2 通过随附源码重建。正式发行须重新导出对应变体的完整依赖图并与成品核对。
- [Open-Meteo](https://open-meteo.com/) 提供天气和地理编码服务。天气数据按 [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) 使用，界面将天气代码转换为文字并整理温度显示。API 服务与数据许可分别核查。商业用途或增加访问量前请核对[服务条款](https://open-meteo.com/en/terms)与适用方案。
- 局域网遥控、隐私说明和设备授权参见 [隐私与安全](../docs/隐私与安全.md)。公开发行应随包附齐对应源材料、许可和重链接步骤，完成隔离环境安装验证。
