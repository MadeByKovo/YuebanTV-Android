# 从源码构建悦伴

217 号构建参数为 `-PordinaryVersionCode=217 -PordinaryVersionName=1.0.5-cover.47`。源码使用可公开的替代图像，不含正式签名材料、赞赏码、本地索引和预编译显示组件。

## 公开源码准备

两项数据暂由持有获准本地测试副本的接收者提供。分别为 `game-title-index.json` 和 `classic-initials.txt`，可来自本地目录，或含这两个原始条目的 217 号 APK。确切摘要见 [素材配置](distribution/profiles.json)。请仅使用有权使用的数据。

在 macOS 或 Linux 安装 Git、Python 3、JDK 17，设置 `JAVA_HOME`、`ANDROID_HOME` 和 PATH。悦伴使用 Gradle 8.12、AGP 8.7.3、Android Platform 35、Build Tools 35.0.0、NDK 27.0.12077973、CMake 3.22.1 及 Ninja。scrcpy 单独使用上游 Gradle 9.3.1、AGP 9.1.0 和 Platform 36；工具可共存于同一 SDK，也可用 `SCRCPY_ANDROID_HOME` 指向独立 SDK。首次构建所需依赖来自工程声明的 Google Maven、Maven Central 及 Gradle 仓库。历史构建记录使用了本地依赖缓存。

在本目录执行以下命令。将 YUEBAN_APK 设为已按 SHA256SUMS 核验的 217 号 APK 绝对路径。可把同一路径用作 YUEBAN_DATA。217 号沿用这两个数据文件和串流原生库，准备工具会核对摘要。串流依赖从 Maven Central 下载并逐项核验，也可用 --jars 指向离线目录。要从源代码编译串流原生库，可将 prepare_stream.py 这一步替换成[原生构建步骤](third_party/moonlight/README.md)，在项目根目录执行。将 `YUEBAN_BUILD` 设为仓外新的工作目录，将 `YUEBAN_DATA` 设为获准使用的本地输入路径。
 
```sh
set -eu
mkdir -p "${YUEBAN_BUILD:?}"
git clone https://github.com/Genymobile/scrcpy.git "$YUEBAN_BUILD/scrcpy"
git -C "$YUEBAN_BUILD/scrcpy" checkout --detach dc8a55a24c27ae78ae202b5a3288da681d0f141a
python3 tools/build_display.py "$YUEBAN_BUILD/scrcpy" "$YUEBAN_BUILD/helpers"
python3 tools/prepare_local.py "$YUEBAN_BUILD/self" --helpers "$YUEBAN_BUILD/helpers" --data "${YUEBAN_DATA:?}"
cd "$YUEBAN_BUILD/self"
python3 tools/prepare_stream.py --apk "${YUEBAN_APK:?}"
./gradlew -PrebuildSpake2=true -PlocalReceiverQa=true -PordinaryVersionCode=217 -PordinaryVersionName=1.0.5-cover.47 :app:assemblePublicCandidateDebug
```

APK 位于 `build/publicCandidate/app/outputs/apk/publicCandidate/debug/`。此配置只启用 Debug 变体，并检查输入摘要、排除的组件、第三方应用获取入口和最终 APK 条目。公开发行准入按独立清单执行。

- **自建赞赏码**　在执行 `prepare_local.py` 时追加 `--wechat 自有收款码.png` 并安装 Pillow。准备工具会验证 PNG、按原字节复制并设置原配置字段。默认的自建包没有配置收款码。
- **官方内测**　在另一新目录执行同一命令，并追加 `--official-source 私有官方素材根目录`。脚本逐件核对已登记的官方素材和两个已获悦伴准用的项目画面。2026-12-15 项目方确认 153 号原始微信赞赏码有权用于悦伴公开分发，沿用原收款目标。官方构建按原图摘要和配置核验。自建码不适用这项确认。该确认不代表应用获准发布。私有素材目录及其批准文件由权利人保存。
- **重制图像**　生成 APK 可直接使用随源码提供的实际图，不要求安装字体。可编辑制作源、绘图环境和字体声明见 [素材说明](third_party/artwork/procedural-art.md)。应用运行时的路径、图槽及尺寸均保留。


正式版的 APK 证书与更新清单公钥见 distribution/stable-update.json。自签测试包无法覆盖正式版。本说明生成接收者本地测试包。
