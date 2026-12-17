# 重建无线配对库

本目录含 Android 绑定及其原生子模块的源文件。绑定版本为 2.2.1，提交为 `7615ddd680b990e14513ebb66eac4cb0dbf82464`，C 子模块提交为 `0d15933e5ba3e662cb01245a7ac0dc9fca3eac31`。使用者可修改库、重新链接，并为调试这些修改而逆向分析组合程序。保留原始许可、版权及接口。[Java 绑定](spake2/android/src/main/java) · [JNI 和 C 源码](spake2/android/src/main/cpp) · [LGPLv3](notices/licenses/LGPL-3.0.txt) · [GPLv3](notices/licenses/GPL-3.0.txt)

## 库级重建

以下命令已使用 SDK CMake 3.22.1、Ninja、Android NDK 27.0.12077973 在 macOS 上验证。将 `ANDROID_SDK_ROOT` 指向接收者自己的 SDK；在工程根目录用 shell 运行。输出保存在新建的临时目录，目标为四个共享库。修改库时，在自己可写的源码副本中编辑 JNI 或 C 文件后重复运行。

```sh
set -eu
sdk="${ANDROID_SDK_ROOT:?Set ANDROID_SDK_ROOT to your Android SDK}"
cmake="$sdk/cmake/3.22.1/bin/cmake"
ninja="$sdk/cmake/3.22.1/bin/ninja"
ndk="$sdk/ndk/27.0.12077973"
out="$(mktemp -d)"
for abi in arm64-v8a armeabi-v7a x86 x86_64; do
  "$cmake" -S third_party/spake2/android/src/main/cpp -B "$out/$abi" \
    -G Ninja "-DCMAKE_MAKE_PROGRAM=$ninja" \
    "-DCMAKE_TOOLCHAIN_FILE=$ndk/build/cmake/android.toolchain.cmake" \
    "-DANDROID_ABI=$abi" -DANDROID_PLATFORM=android-26 -DCMAKE_BUILD_TYPE=Debug \
    -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON \
    "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384"
  "$cmake" --build "$out/$abi" --target spake2
done
printf 'Libraries are under %s\n' "$out"
```

四个 ABI 上，公开候选中的原样源码和加入一个验证导出符号的源码都能生成库并保留冻结包的全部 28 个原有导出。此流程生成调试库，不保证 ELF 与某次内部构建逐字节相同。

## 整个应用的重组

冻结工程通过 `-PrebuildSpake2=true` 从上述目录取得 Java 和 CMake 输入。完整应用交付还需匹配最终制品的应用源码或可重组目标码、必要数据、构建脚本与工具说明，并提供适用的安装信息。依法分发的材料应允许接收者用自己的测试签名在独立环境运行修改后的组合程序。[LGPLv3 第 4 条](https://www.gnu.org/licenses/lgpl-3.0.en.html#section4)

本轮已经在官方素材内测 APK 上替换四库、按 16 KiB 对齐，并使用独立接收者调试密钥验证 APK 签名。实际部署与运行仍待隔离 Android 环境验收。取得组合 APK 后，接收者可在本地完成重组，官方原始美术工程文件无需作为这条路径的输入。

在上面的 CMake 命令生成四份共享库后，将 `YUEBAN_LIBS` 指向包含四个 ABI 目录的输出，`YUEBAN_RECEIVER_KEYSTORE` 指向接收者自行管理的测试密钥库。输出目录应为空。签名命令会询问密钥库口令。

```sh
bt="$ANDROID_SDK_ROOT/build-tools/35.0.0"
python3 tools/recombine.py "$YUEBAN_INPUT_APK" "$YUEBAN_LIBS" unsigned.apk
"$bt/zipalign" -P 16 -f 4 unsigned.apk aligned.apk
"$bt/apksigner" sign --ks "$YUEBAN_RECEIVER_KEYSTORE" --out receiver.apk aligned.apk
"$bt/apksigner" verify --verbose --print-certs receiver.apk
"$bt/zipalign" -c -P 16 4 receiver.apk
```


## 156 号构建记录

本版使用仓内 Java 绑定和 CMake 编译的四种 ABI。上游历史表里的 spake2-android AAR 不参与装包。按 BUILDING.md 的内部验收步骤在工作副本重建后，从 app 构建目录的 intermediates/stripped_native_libs/publicCandidateRelease 下取出包含各 ABI 的 out/lib 目录。使用 tools/recombine.py 将库放入待验证副本，另存输出并执行 zipalign -P 16 -f 4 对齐。原始签名不会保留，测试者需自行签名并使用独立测试设备。
