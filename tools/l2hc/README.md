# L2HC 2.0 正式版构建

正式 APK 从以下固定版本构建，CMake 核对归档与 HVS 源文件的 SHA-256。无需华为预编译编码库。

- [CodecInjectorL2HC 557078f](https://codeload.github.com/LostMyMind/CodecInjectorL2HC/zip/557078fcd2d12ded751b5ed7c1a02b52a785fb00)：蓝牙核心和 L2HC 集成，wxxsfxyzm、LostMyMind，GPL-3.0。
- [l2hc-android-cleanroom 0f79e6a](https://codeload.github.com/LostMyMind/l2hc-android-cleanroom/zip/0f79e6a105c1018a8b03587c85ab3a97442ef2f9)：L2HC 编码器，LostMyMind、darakcheeff，MIT。
- [CodecInjectorL2HC 85f5187](https://github.com/LostMyMind/CodecInjectorL2HC/tree/85f51876dabaf6180df101c38462825b4f1d32f6/codec-l2hc/src/main/cpp)：极昼D 的 HVS 1.5 封装，GPL-3.0。首次配置由 CMake 获取 `hvs_stage.cpp`、`hvs_stage.h`。华为 HVS 库与声场数据不随包分发。

从项目根目录运行。示例使用 PowerShell、CMake 3.24+、Ninja、Git 和 NDK 27。构建目录放在项目外。

```powershell
$work = "C:/tmp/hp-l2hc-build"
cmake -G Ninja -S "tools/l2hc" -B "$work" `
  "-DCMAKE_TOOLCHAIN_FILE=$env:ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" `
  "-DCMAKE_BUILD_TYPE=Release" "-DANDROID_ABI=arm64-v8a" "-DANDROID_PLATFORM=android-34" "-DANDROID_STL=c++_static" `
  "-DL2HC_ARCHIVE=C:/tmp/upstream.zip" "-DL2HC_CLEANROOM=C:/tmp/cleanroom-0f79e6a.zip"
cmake --build "$work" -j 2
./gradlew.bat -I "tools/l2hc/pilot.gradle" "-Pl2hcBuild=$work" :app:assembleRelease
```

未签名 APK 位于 `$work/out/app/outputs/apk/release`。仅在小米 HyperOS 4、Android 17、arm64、4 KB 页支持 L2HC。先停用其他 CodecInjector 模块，在 HuaweiPods 设置中手动开启 L2HC 并重启手机。已装载 L2HC 的进程会拒绝热重载。可选 HVS 固定声场依赖[指定版本的资源](../../docs/guide/getting-started.md#高清空间音频-实验性)。

仅协商 96 kHz、24 位双声道。自动和手动模式均取耳机声明与 320、640、960 kbps 的交集。没有共同档位时拒绝 L2HC，由系统选择其他编码。首次真机验证时请先摘下耳机，把媒体音量调至最低，出现异常立即暂停。

耳机详情的「蓝牙音频编码」仅在当前输出设备有其他可用编码时显示，可请求 AAC 或 L2HC。启用 L2HC 后，「L2HC 码率」列出自适应和可用固定档。FreeBuds 6i 的「音质优先」是耳机侧偏好，与手机编码选择分开。
