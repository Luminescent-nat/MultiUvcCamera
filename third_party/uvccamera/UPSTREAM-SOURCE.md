# 上游来源与本地修改

## 固定来源

- 项目：`saki4510t/UVCCamera`
- URL：`https://github.com/saki4510t/UVCCamera`
- 固定提交：`c9399e63dfab4b6d260d8cbef92182abc6de0ee0`
- 内置源码归档：`.bootstrap/downloads/uvccamera-c9399e63/source.zip`
- SHA256：`3BB8D7B95D6E555235152B0DF558C90B57A7BC934101CF02838C5DDABCE88EBA`
- 2026-11-17 已对上述本地归档执行 SHA256 核对，结果一致。

库内还保留该提交内置的 libusb、libuvc 和 libjpeg-turbo 1.5.0 源码。各组件版权和许可证以源码头及以下文件为准：

- `src/main/jni/libusb/COPYING`
- `src/main/jni/libjpeg-turbo-1.5.0/LICENSE.md`
- libuvc 各源文件头中的 BSD 许可证
- UVCCamera 各源文件头中的 Apache License 2.0 声明

当前库根目录没有根 `LICENSE` 文件；本次修改没有声称或记录复制过不存在的根许可证。

## 修改摘要

1. 构建迁移到 AGP 8.6.1、compileSdk 35、minSdk 29、Java 8 和 NDK r27d（27.3.13750724），只构建 armeabi-v7a、arm64-v8a，使用 ndk-build 与 `c++_static`。
2. 删除示例 Activity/Fragment/Service、CameraDialog、旧 Size、逐视频帧 Java IFrameCallback 及其 UI 资源；USBMonitor 改用 Android 自带 HandlerThread 和 Build.VERSION。
3. 新增 UvcCameraEngine、UvcMode、UvcTopology、UvcStats、UvcException；以真实 formatIndex、frameIndex 和 100ns interval 枚举并精确协商 MJPEG/YUY2。
4. 预览只输出 native Surface；预览队列容量为 1，新帧替换旧帧，四个帧槽在启动前固定分配，池耗尽时丢帧而不临时分配。
5. 在 MJPEG 解码前累计 `uvc_frame_t.actual_bytes`，同时报告接收、渲染、丢弃、错误和字节测量有效性。
6. Android fd 路径优先复用 libusb 初始化扫描设备，保留 sysfs 父链，并用 `libusb_get_port_numbers` 读取拓扑；无法读取时返回 UNSTABLE，不使用 deviceName 回退。
7. libuvc 帧转换保留已有富余容量，避免固定池槽因输出尺寸小于槽容量而被反复缩容或重新分配。
