# 电脑串流 · PC streaming

悦伴 203（2026-12-18）将 Moonlight Android 客户端集成为 `:stream`，适配了主机列表、设置、模板配色和外接显示。应用代码在 [stream](../../stream)，[文件对照](adaptations.txt) 列出相对上游新增或修改的文件。原生代码和构建脚本在 [jni](jni)。悦伴与上游项目独立维护。

The distribution combining Yueban with Moonlight is provided under [GNU GPL version 3](../../stream/LICENSE.txt), without warranty. First-party files remain separately available under [Apache 2.0](../../LICENSE). Third-party works retain their own notices. The release includes source and build scripts. You may modify, rebuild and install a locally signed copy. Keep backups and use a separate test device because different signing keys cannot update an existing installation.

217 号沿用 203 号的原生库。随附的 OpenSSL bio.h 将 BIO_meth_set_gets 的回调形参改名为 read_line，函数签名不变。

## Sources and notices

- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android/tree/1b1b100e63e8ffcf1496e324ff7b57ee9f2db2a9), [moonlight-common-c](https://github.com/moonlight-stream/moonlight-common-c/tree/8af4562af672dd6b9ed28553ead172984fd9a683) and [ENet](https://github.com/cgutman/enet/tree/d3a323fc8b9559786ee059205db74e8027c756f7) · [GPLv3](jni/moonlight-core/moonlight-common-c/LICENSE.txt) · [ENet license](jni/moonlight-core/moonlight-common-c/enet/LICENSE).
- [ShieldControllerExtensions](https://github.com/cgutman/ShieldControllerExtensions/tree/48356a2263839949fdfdf0795b3d8cc38edeef9b) · [MIT](../../stream/SHIELD-LICENSE).
- [Opus 1.3](https://github.com/xiph/opus/tree/v1.3) · [license](licenses/opus.txt). [OpenSSL 1.1.1q](https://github.com/openssl/openssl/tree/OpenSSL_1_1_1q) · [license](licenses/openssl.txt). The NDK makefiles link the upstream ARM64 archives pinned in [archives.sha256](archives.sha256). The upstream build scripts for Opus and OpenSSL are included under jni/moonlight-core. The Android NDK supplies cpufeatures.
- [JCodec 0.2.3](https://github.com/jcodec/jcodec/tree/v0.2.3) · [BSD](licenses/jcodec.txt). [SLF4J API 1.7.36](https://github.com/qos-ch/slf4j/tree/v_1.7.36) · [MIT](licenses/slf4j.txt). [JmDNS 3.5.7](https://github.com/jmdns/jmdns) · [Apache 2.0](../../LICENSE). [Bouncy Castle](https://www.bouncycastle.org/) PKIX and Util 1.87 · [license](../notices/licenses/BouncyCastle.html). See [dependency hashes](../../distribution/stream-binaries.json).

## Build the ARM64 library

Start in the project root with absolute paths for ANDROID_HOME and YUEBAN_BUILD. Use a new working directory without spaces. Only the three verified static archives come from the checkout. The native sources come from this distribution.

```sh
set -eu
root="$PWD"
work="$YUEBAN_BUILD/moonlight"
git clone https://github.com/moonlight-stream/moonlight-android.git "$work"
git -C "$work" checkout --detach 1b1b100e63e8ffcf1496e324ff7b57ee9f2db2a9
(cd "$work" && shasum -a 256 -c "$root/third_party/moonlight/archives.sha256")
mkdir "$YUEBAN_BUILD/core"
cp -R third_party/moonlight/jni "$YUEBAN_BUILD/core/"
for lib in libopus openssl; do
    cp -R "$work/app/src/main/jni/moonlight-core/$lib/arm64-v8a" "$YUEBAN_BUILD/core/jni/moonlight-core/$lib/"
done
(cd "$YUEBAN_BUILD/core" && "$ANDROID_HOME/ndk/27.0.12077973/ndk-build" APP_ABI=arm64-v8a APP_PLATFORM=android-26 APP_MODULES=moonlight-core)
python3 "$YUEBAN_BUILD/self/tools/prepare_stream.py" --native "$YUEBAN_BUILD/core/libs/arm64-v8a/libmoonlight-core.so"
```

Run this after prepare_local.py in [BUILDING.md](../../BUILDING.md), in place of the APK extraction step. Debug verification of a local rebuild permits only the 20-byte GNU build ID to differ. The original APK path checks the entire binary. For your own modified build, update the local verification digests to match your reviewed inputs. The bundled stream library uses 4 KiB ELF alignment. Devices requiring 16 KiB alignment may have trouble loading this library.
