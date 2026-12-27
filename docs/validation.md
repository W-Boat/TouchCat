# TouchCat 验证记录

## 2026 年 12 月 27 日

[提交 5d9ccff](https://github.com/W-Boat/TouchCat/commit/5d9ccff387d5c7f5b542b3ec1d00fc082f057cb5) 的 [GitHub Actions 运行](https://github.com/W-Boat/TouchCat/actions/runs/52123699877) 六个任务全部通过。包括 C++ 原生测试、5 项 JVM 手势测试与 Android Lint、调试包构建及三组设备测试。每组均通过 5 项设备测试，合计 15 次。

- [Android 9，API 28](https://github.com/W-Boat/TouchCat/actions/runs/52123699877/job/161174648447) 使用 Google APIs x86_64 映像。
- [Android 15，API 35](https://github.com/W-Boat/TouchCat/actions/runs/52123699877/job/161174648365) 使用 AOSP x86_64 映像，1080 × 2280、440 dpi，TouchCat 语言为简体中文。
- [Android 17，API 37.0](https://github.com/W-Boat/TouchCat/actions/runs/52123699877/job/161174648343) 使用 AOSP x86_64 映像，1080 × 2400、420 dpi。[此前一次](https://github.com/W-Boat/TouchCat/actions/runs/52121875489/job/161169061604)系统显示进程因 `hasReadColorBufferDma` 断言终止。针对[模拟器兼容问题](https://github.com/ReactiveCircus/android-emulator-runner/issues/482)，改用命令行工具 24.0 创建虚拟设备，确认 `target=android-37.0` 后通过同一套测试。

[0.1.0 调试包](https://github.com/W-Boat/TouchCat/actions/runs/52123699877/artifacts/17981233283)解压后为 13,231,354 字节。已复核 APK v2 签名、ARM64 和 x86_64 原生库、许可文件及 SHA-256。校验值适用于这次下载的 APK，重新构建的签名与校验值可能变化。

```text
5ec2018f0c432ea1c20cf0dfcf2365aa53939bb9d880aae38953b89b25b7d035  TouchCat-debug.apk
```

| 自动化范围 | 覆盖内容 |
| --- | --- |
| 原生 | 21 个片段的姿态值、抬爪、三连点、追逐、逗猫棒形变、红点、毛线球松手惯性及碰撞、预乘 RGBA 与触摸包围盒 |
| 无悬浮权限 | 应用启动、悬浮服务默认关闭、横屏布局。Android 15 和 17 另测深色模式，Android 15 覆盖中文资源 |
| 进程重启 | 更改花色、大小、玩具、长按推球、趣味动作与省电模式，强制停止后重启，检查六项偏好与服务关闭状态 |
| 应用内 | 实际 JNI 帧、预览滑动、应用设置、活动重建和许可页返回 |
| 桌面悬浮 | 从猫窗起手拖出原窗口、熄屏后渲染线程退出、唤醒解锁后恢复、调用通知的停止操作并确认悬浮窗消失 |

### 性能采样

[Android 15 运行样本](https://github.com/W-Boat/TouchCat/actions/runs/52120288882/job/161164365270)来自 x86_64 模拟器，1080 × 2280、440 dpi、4 KB 内存页。104 次 360 × 360 位图 JNI 绘制的中位耗时为 1.71 ms，P95 为 2.87 ms。桌面悬浮时含测试框架的进程 PSS 单次读数约 119.8 MiB。

| 预览拖动 | 窗口帧样本数 | 中位耗时 | P95 |
| --- | ---: | ---: | ---: |
| 普通 | 282 | 67.89 ms | 101.28 ms |
| 省电 | 181 | 37.81 ms | 66.84 ms |

窗口数据来自 Android `FrameMetrics.TOTAL_DURATION`，包含系统绘制与调度开销。两组滑动注入用时不同，云端图形负载波动大，部分帧超过了 60 或 30 帧目标的时间预算。两个数字是调度上限。以上数据不能证明手机持续帧率或省电幅度。

## 怎样复核

从 [Android 工作流](https://github.com/W-Boat/TouchCat/actions/workflows/android.yml) 选择同一次运行的产物。安装包的包名为 `io.github.wboat.touchcat`。Android 8.0 是安装下限，兼容范围仍取决于 ABI、系统授权和厂商对后台进程的管理。

| 产物 | 核对内容 |
| --- | --- |
| `TouchCat-` 加完整提交号 | 解压后对 APK 运行 `sha256sum TouchCat-debug.apk` 或 `Get-FileHash .\TouchCat-debug.apk`，与同目录校验值比较 |
| `Native-samples` | `LastTest.log` 和 8 张透明背景样图。采用[上游采样参数](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/main.cpp#L2123-L2179)核对毛色、朝向、轮廓、气泡和毛线球，未对 Windows 程序截图作逐像素比较 |
| `Android-reports` | 手势单测和 Lint 报告 |
| `Device-API-` 加版本号 | 系统指纹、分辨率、密度、测试结果、截图、绘制耗时、应用进程内存及模拟器日志 |
| `Device-tests` | 供同次运行的模拟器安装的测试包，日常使用只需要主 APK |

构建使用编译 SDK 37.2、目标 API 37、NDK r28c、CMake 3.22.1 和 JDK 17。CI 分别检查签名、APK 内原生库的 ZIP 对齐，以及各 ELF 文件所有可加载段的最小对齐值。通过 16 KB 静态检查后，仍需在相应页大小的设备上确认安装、启动和动画表现。

## 物理设备验证

本轮没有可连接的 HyperOS 或其他 Android 真机。下面是实机验收步骤，未计入模拟器通过项。使用同一份 Actions APK，记录机型、系统完整版本、补丁、刷新率、屏幕密度、安装来源以及默认后台策略。先保持系统默认限制，遇到异常时记录权限页面和复现步骤。

| 环节 | 操作和观察点 |
| --- | --- |
| 授权 | 首次打开直接滑动预览。进入悬浮窗授权页后先取消，确认开关关闭且预览正常。再授权并返回应用。Android 13 及以上分别测试拒绝与允许通知，两种情况都应能从设置停止 |
| 窗口边界 | 从猫身上拖动到屏幕四角，检查追逐、松手、长按推球、取消和双指切换。换到普通列表，从猫窗外起手连续滑过猫窗，确认列表滚动正常，猫不追随。检查返回手势、打字和横竖屏切换 |
| 生命周期 | 进出设置、分屏、熄屏后解锁。确认同一时刻最多出现一只猫。切换应用时如系统主动隐藏悬浮窗，记录具体场景。撤销悬浮权限后确认窗口和通知消失，重新授权后仍需主动开启 |
| 持久化 | 连续切换花色、大小、玩具与三个功能开关。停止服务并强制停止应用，再打开后仅保留偏好。重启手机后不能自行拉起服务 |
| 后台策略 | 在系统默认省电策略下分别观察 5 分钟、30 分钟的悬浮状态，重复开关 10 次。记录服务退出、残影和无法再次启动等现象。仅在系统提供的应用设置中做单变量对照 |
| 资源与电量 | 固定亮度、刷新率和温度，不接充电器。在同一桌面依次测关闭悬浮、普通模式和省电模式，三组保持等长的亮屏静置、互动和熄屏时段。重复测量并记录起止电量、系统分应用耗电、内存与掉帧表现。短时电量百分比的微小变化不足以判定优劣 |

经授权连接测试机后，可在同一应用状态用 `adb shell dumpsys meminfo io.github.wboat.touchcat` 记录 PSS，用 `adb shell dumpsys gfxinfo io.github.wboat.touchcat framestats` 记录窗口帧信息，用 `adb shell getconf PAGE_SIZE` 确认页大小。收集记录前避开个人信息、密码和支付页面。
