# USB 多路相机测试工具（MultiUvcCamera）

一款独立、原生的 Android USB UVC 多路相机预览与 HUB 稳定性测试工具，适用于嵌入式开发板（RK3288、A133P、RK3566/RK3568 等）连接多路 USB 摄像头或 USB HUB 时的链路验证、带宽压测与故障定位。

支持 **1–6 路**并发预览，每路独立选择摄像头真实声明的 **MJPEG / YUY2** 格式、分辨率（最高 3840×2160）和精确帧率；画面等比补边（不裁剪、不拉伸），并提供理论/实测带宽、收帧/渲染/丢帧统计、内存采样、事件日志与 SAF ZIP 一键导出。

## 下载与安装

当前版本 **1.1.0**（versionCode 2，minSdk 21 / targetSdk 29，v1+v2+v3 签名）。

- 推荐从 [GitHub Releases](../../releases) 下载最新 APK；仓库 `release/` 目录也保留了同名安装包。
- 按设备 ABI 选装（可通过 `adb shell getprop ro.product.cpu.abilist` 查看）：含 `arm64-v8a` 选 arm64 包；仅 `armeabi-v7a` 选 v7a 包；不确定时直接安装 universal 包。最低系统要求 Android 5.0（API 21）。

| APK | ABI | 适用设备 | SHA-256 |
| --- | --- | --- | --- |
| `release/multicam-1.1.0-armeabi-v7a.apk` | armeabi-v7a | RK3288、A133P 等 32 位 ARM | `CD6F898CEAA2F6B6F9CFAF1C681C5B997A405CBB429958A81A5DB69CD1AC9720` |
| `release/multicam-1.1.0-arm64-v8a.apk` | arm64-v8a | RK3566、RK3568 等 64 位 ARM | `60B4046A31CA5BDEDC557FF9854F361FB3637035F3972C7CE40B3534635FA740` |
| `release/multicam-1.1.0-universal.apk` | 双 ABI | 不确定 ABI 时通用 | `5D992DD45AF068EAB8E08172E4C21F295E3FC2AEA0DB9AD85E7D15AC1145B85C` |

历史基线 1.0.0（minSdk 29、仅 v3 签名，不适用 API<28）：`release/multicam-1.0.0-release.apk`，SHA-256 `6DE7102B88D275A6FC935555C736D5B8D629276E797B4803DB4F5346B20952B2`。

## 核心功能

- **多路独立采集**：1–6 路 USB UVC 摄像头并发预览，单路最高支持 3840×2160；每路独立选择格式、分辨率和帧率。
- **精确模式协商**：直接遍历 UVC 描述符的 `formatIndex` / `frameIndex` / 100 ns frame interval（支持如 29.97 fps），拒绝静默降级或格式替换。
- **无序列号设备区分**：优先使用设备序列号绑定；同型号、同 VID/PID 且无序列号的摄像头自动按 libusb 物理拓扑端口（如 `1-1.4`、`1-1.6`）持久绑定，热插拔不串路。
- **流畅背压与低内存渲染**：native 层直接输出到 Android `Surface`（不经过逐帧 Java `ByteBuffer`/Bitmap），预览队列只保留最新 1 帧，固定帧槽池复用；打开前按全局内存预算校验，超预算明确拒绝。
- **带宽与帧统计**：5 秒滑动窗口统计每路及合计理论/实测码率（native 收帧点累计原始 `actual_bytes`），区分收帧、渲染、丢帧、错误及字节测量有效性；支持 USB 参考速率提示。
- **热插拔与故障隔离**：单路断开、协商失败或超时仅影响本路并提供诊断与重试入口，其余通道持续运行；HUB 重置后可自动重枚举恢复。
- **日志与导出**：本地有界轮转日志（事件、统计、内存、诊断），通过 SAF 导出 ZIP（含 `manifest.json` 及 SHA-256 校验）；无网络请求、无后端依赖。

## 使用方法

1. 安装 APK，将 USB UVC 摄像头接入独立供电的 USB HUB，再连接开发板 USB Host 口。
2. 启动应用并授予 USB 设备权限；默认自动打开“已配置且可用”的通道。
3. 顶部可切换路数（1–6），使用“扫描 / 启动全部 / 停止全部”控制预览。
4. 每路“设置”中选择摄像头和格式/分辨率/帧率；选择后立即按新参数重新打开并核对实际协商结果。
5. “链路”可设置 USB 参考速率（仅用于负载风险提示，不据此武断判定硬件故障）。
6. “导出日志”通过系统文件选择器保存 ZIP，包含 manifest、events、stats、memory、diagnostic。

## 从源码构建

### 环境要求

- **JDK 17**（不要使用 JDK 25 运行 Gradle 8.7 构建脚本，会出现类文件版本或 lint 工具兼容问题）
- **Gradle 8.7**（可使用仓库自带 `gradlew`）
- **Android SDK**：compileSdk 35，build-tools 35.0.0
- **Android NDK r27d**：版本 `27.3.13750724`（通过 ndk-build 构建 `armeabi-v7a` / `arm64-v8a`）

在根目录创建 `local.properties`（该文件不会提交到 Git）：

```properties
sdk.dir=C\:\\path\\to\\android-sdk
ndk.dir=C\:\\path\\to\\android-ndk-r27d
```

或设置环境变量 `ANDROID_HOME` 与 `ANDROID_NDK_HOME`。

### 编译命令

Windows PowerShell：

```powershell
$env:JAVA_HOME = "C:\path\to\jdk-17"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease
```

Linux / macOS / Git Bash：

```bash
export JAVA_HOME=/path/to/jdk-17
./gradlew :app:assembleDebug :app:assembleRelease
```

首次构建需联网下载 Gradle 依赖及 `desugar_jdk_libs:2.0.4`；之后可使用 `--offline`。`assembleRelease` 会按 ABI 拆分生成 `app-armeabi-v7a-release-unsigned.apk`、`app-arm64-v8a-release-unsigned.apk` 和 `app-universal-release-unsigned.apk`（位于 `app/build/outputs/apk/release/`）。

### Release 签名说明

仓库出于安全考虑不提交 `.keystore` 签名私钥。`release/` 中的交付 APK 使用本地测试密钥（alias `multicam`）完成 zipalign 及 v1+v2+v3 签名。自行分发时请使用自己的密钥签名：

```powershell
$bt = "<sdk>\build-tools\35.0.0"
& "$bt\zipalign.exe" -f 4 "$out\app-universal-release-unsigned.apk" "release\aligned-universal.apk"
& "$bt\apksigner.bat" sign --ks "<your-release.keystore>" `
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true `
  --out "release\multicam-universal.apk" "release\aligned-universal.apk"
```

若沿用原交付目录中的测试密钥（`multicam-release.keystore`），1.0.0 与 1.1.0 同钥，可覆盖升级。

## 项目结构与技术栈

- 原生 Java（UI 与业务）+ C/C++（libusb / libuvc / libjpeg-turbo，JNI 直出 Surface）；无 DI 框架、无数据库（配置存于私有 `SharedPreferences`）。
- `minSdk 21` / `targetSdk 29` / `compileSdk 35`，AGP 8.6.1，开启 core library desugaring，仅请求 USB Host 能力，不依赖 CAMERA 权限。

```text
├── app/                    # Android 应用：MainActivity、通道控制、设备枚举/绑定、预览网格、日志导出
├── core/                   # 纯 Java 领域模块：配置校验、带宽计算、内存预算、网格计算、日志轮转策略
├── third_party/uvccamera/  # 固定提交 saki4510t/UVCCamera 核心源码及多路/精确协商/原生统计适配
└── release/                # 已签名交付 APK
```

## 已知限制

- 当前 A133P + UGREEN Camera 4K 组合下，YUY2 描述符存在但 probe 返回 MJPEG formatIndex，应用拒绝静默替换，YUY2 实际预览待支持设备补验。
- 6 路同时 4K 不保证；内存预算会明确拒绝超预算模式。
- MJPEG 高分辨率高帧率收帧正常时，渲染帧率仍受设备软件解码吞吐限制。
- RK3288 / Android 7.1.2 / API 25 已验证安装与多路真实预览（1.1.0 armeabi-v7a）；该 ROM 缺 memtrack，meminfo PSS 为 0，内存观察改用 Native Heap Alloc。
- RK3566/RK3568（装 arm64 包）与 6 路实机验收待硬件；A133P 对 1.1.0 覆盖升级待设备连接。

## 第三方开源许可

`third_party/uvccamera` 基于 [saki4510t/UVCCamera](https://github.com/saki4510t/UVCCamera) 固定提交 `c9399e63dfab4b6d260d8cbef92182abc6de0ee0` 修改，并内置 libusb、libuvc 和 libjpeg-turbo 1.5.0。各组件版权归原项目所有，许可证详见源码头及 `third_party/uvccamera/UPSTREAM-SOURCE.md`。
