# 从源码构建悦伴

315 号构建参数为 `-PordinaryVersionCode=315 -PordinaryVersionName=1.0.5-cover.145`。源码使用可公开的替代图像，不含正式签名材料、赞赏码、本地索引和预编译显示组件。

## 公开源码准备

先从同一发行页获取 `Yueban-315.apk`、`Yueban-315-source.zip` 和 `SHA256SUMS`，核对两个文件的 SHA-256。将公开源码解压到新的目录。下面的步骤使用 JDK 17 和 Android SDK 构建本地调试包。调试包使用自己的签名，请在独立测试设备上安装，保留日常使用的正式版和数据。

两个本地输入 `game-title-index.json` 和 `classic-initials.txt` 可从经过核验的 315 号 APK 读取，也可使用含有这两个文件的本地目录。[素材配置](distribution/profiles.json)列出对应的摘要。请仅使用有权使用的数据。

在 macOS 或 Linux 安装 Git、Python 3、JDK 17，设置 `JAVA_HOME`、`ANDROID_HOME` 和 PATH。悦伴使用 Gradle 8.12、AGP 8.7.3、Android Platform 35、Build Tools 35.0.0、NDK 27.0.12077973、CMake 3.22.1 及 Ninja。scrcpy 单独使用上游 Gradle 9.3.1、AGP 9.1.0 和 Platform 36。工具可共存于同一 SDK，也可用 `SCRCPY_ANDROID_HOME` 指向独立 SDK。首次构建所需依赖来自工程声明的 Google Maven、Maven Central 及 Gradle 仓库。历史构建记录使用了本地依赖缓存。

在终端将 `YUEBAN_APK` 设为已核验的 315 号 APK 的绝对路径，将 `YUEBAN_BUILD` 设为源码目录外一个全新的、路径不含空格的工作目录。以下命令在解压后的项目根目录执行。默认从该 APK 读取本地数据和串流原生库。如需另选数据目录，请预先设置 `YUEBAN_DATA`。准备工具会逐项核对摘要。

```sh
set -eu
YUEBAN_DATA="${YUEBAN_DATA:-${YUEBAN_APK:?}}"
mkdir -p "${YUEBAN_BUILD:?}"
git clone https://github.com/Genymobile/scrcpy.git "$YUEBAN_BUILD/scrcpy"
git -C "$YUEBAN_BUILD/scrcpy" checkout --detach dc8a55a24c27ae78ae202b5a3288da681d0f141a
python3 tools/build_display.py "$YUEBAN_BUILD/scrcpy" "$YUEBAN_BUILD/helpers"
python3 tools/prepare_local.py "$YUEBAN_BUILD/self" --helpers "$YUEBAN_BUILD/helpers" --data "${YUEBAN_DATA:?}"
cd "$YUEBAN_BUILD/self"
python3 tools/prepare_stream.py --apk "${YUEBAN_APK:?}"
sh ./gradlew -PrebuildSpake2=true -PlocalReceiverQa=true -PordinaryVersionCode=315 -PordinaryVersionName=1.0.5-cover.145 :app:assemblePublicCandidateDebug
```

调试 APK 位于 `$YUEBAN_BUILD/self/build/publicCandidate/app/outputs/apk/publicCandidate/debug/`。构建过程检查输入摘要、第三方应用获取入口和最终 APK 条目。

## 可选构建方式

- 默认从 Maven Central 下载串流依赖。已有本地依赖时，在 `prepare_stream.py` 命令末尾追加 `--jars` 和 JAR 目录的绝对路径。要自行构建原生库，请在 `$YUEBAN_BUILD/self` 目录按[串流原生构建步骤](third_party/moonlight/README.md)执行，替换上面读取 APK 的 `prepare_stream.py` 步骤。
- 自建包默认不含收款码。需要使用自己的赞赏码时，安装 Pillow，在 `prepare_local.py` 命令末尾追加 `--wechat` 和自有 PNG 的绝对路径。准备工具会验证 PNG 并复制原图。
- 生成 APK 可使用随源码提供的图像，不要求安装字体。绘图环境、制作源和字体声明见[素材说明](third_party/artwork/procedural-art.md)。

正式 APK 的签名证书指纹和更新清单公钥见 [stable-update.json](distribution/stable-update.json)。签名私钥不随源码提供。
