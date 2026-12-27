# TouchCat 验证记录

## 0.2.0 · Root 与 Shizuku 权限管理

[提交 4e051b9](https://github.com/W-Boat/TouchCat/commit/4e051b9309cdb4ba5259d5188b99ce6d0c0d7a40) 的 [Actions 运行](https://github.com/W-Boat/TouchCat/actions/runs/52130313251) 六个任务全部通过。包括 C++ 动画回归、9 项 JVM 单测、Android Lint、安装包及 16 KB 对齐检查。Lint 未发现问题。设备测试在 [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52130313251/job/161195989575)、[Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52130313251/job/161195989701) 和 [Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52130313251/job/161195989571) 上分别通过 6、7、6 项，共 19 次。Android 17 的两组执行身份检查单独计，不计入上述 19 次。

[0.2.0 调试包](https://github.com/W-Boat/TouchCat/actions/runs/52130313251/artifacts/17983349630)解压后为 13,295,157 字节，包名 `io.github.wboat.touchcat`，版本号 2。已核对 APK v2 签名、两种 ABI、四份许可和 SHA-256。安装包增加了 Shizuku API 的权限声明，没有申请网络或无障碍权限。

```text
90c083556e088ae8b05500df7e4d13aae71181248b9ba60cdcb760a33954f0d9  TouchCat-debug.apk
```

### 两条授权路径的验证范围

| 场景 | 操作与结果 |
| --- | --- |
| 无管理器 | 从权限页主动发起「仅验证授权」。无法执行 `su` 或身份不符时显示失败，未开启悬浮窗和悬浮服务。未连接 Shizuku 时显示启动提示 |
| Android 15，Shizuku ADB | 在一次性 AOSP 模拟器安装并校验[官方 13.6.0](https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0)，通过[官方启动入口](https://github.com/RikkaApps/Shizuku/blob/v13.6.0/manager/src/main/java/moe/shizuku/manager/starter/Starter.kt)连接。第一次在管理器拒绝，悬浮权限保持关闭。再次申请并允许后，悬浮权限生效，通知保持关闭。单独授予通知后两项均生效，悬浮服务未启动。撤销悬浮窗并重建页面后只有通知仍开启 |
| Android 17，Root 命令 | 在 AOSP `userdebug` 模拟器使用与应用相同的身份检查和命令。普通 Shell 身份 UID 2000 的三项操作均返回 77。测试进程切换到 UID 0 后，身份验证、悬浮窗和通知三项均返回 0。恢复普通调试身份后用 Android 再次确认悬浮窗和通知均已允许 |

Root 测试覆盖 `su -c` 获准后运行的命令，未覆盖手机 Root 管理器的真实授权弹窗。应用进程仍是普通 UID。Shizuku 测试覆盖官方管理器弹窗、实际 ADB 身份和两次临时服务调用。Shizuku 的 Root 模式、厂商 ROM、实体手机多用户和后台限制仍需真机验证。

权限页实测截图来自 [Android 15 的中文测试](https://github.com/W-Boat/TouchCat/actions/runs/52128748949/job/161191037605)，包括 [Root 操作选择框](images/root-options.png)和 [Shizuku 授权结果](images/shizuku-allowed.png)。该轮 [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52128748949/job/161191037589) 的自动化脚本误将页面与弹窗同名的摘要当作弹窗出现的证据。复测改为等待弹窗中的「关闭」按钮，确认关闭后再检查权限页与系统状态。

## 0.1.0 · 2026 年 12 月 27 日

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
| `Android-reports` | 手势、授权命令范围、身份和超时单测及 Lint 报告 |
| `Device-API-` 加版本号 | 系统指纹、分辨率、密度、测试结果、截图、绘制耗时、应用进程内存及模拟器日志 |
| `Device-tests` | 供同次运行的模拟器安装的测试包，日常使用只需要主 APK |

构建使用编译 SDK 37.2、目标 API 37、NDK r28c、CMake 3.22.1 和 JDK 17。CI 分别检查签名、APK 内原生库的 ZIP 对齐，以及各 ELF 文件所有可加载段的最小对齐值。通过 16 KB 静态检查后，仍需在相应页大小的设备上确认安装、启动和动画表现。

## 物理设备验证

本轮没有可连接的 HyperOS 或其他 Android 真机。下面是实机验收步骤，未计入模拟器通过项。使用同一份 Actions APK，记录机型、系统完整版本、补丁、刷新率、屏幕密度、安装来源以及默认后台策略。先保持系统默认限制，遇到异常时记录权限页面和复现步骤。

| 环节 | 操作和观察点 |
| --- | --- |
| 授权 | 首次打开直接滑动预览。进入悬浮窗授权页后先取消，确认开关关闭且预览正常。再授权并返回应用。Android 13 及以上分别测试拒绝与允许通知，两种情况都应能从设置停止 |
| Root 管理器 | 在已有 Root 的专用测试设备上，从「权限管理 → Root」先拒绝，再单独允许一次身份验证。两项 Android 权限应保持不变。逐项授权并查系统设置，确认只影响当前用户的 TouchCat。撤销管理器授权，再次验证时应重新提示或返回失败 |
| Shizuku | 先检查未连接状态，启动服务后返回。分别记录 ADB 与 Root 身份，核对拒绝和允许结果。验证期间断开服务，确认没有转用 su。撤销 Shizuku 授权后，单独复核之前授予的 Android 权限。若厂商限制 ADB，记录失败项目，保留系统设置入口 |
| 窗口边界 | 从猫身上拖动到屏幕四角，检查追逐、松手、长按推球、取消和双指切换。换到普通列表，从猫窗外起手连续滑过猫窗，确认列表滚动正常，猫不追随。检查返回手势、打字和横竖屏切换 |
| 生命周期 | 进出设置、分屏、熄屏后解锁。确认同一时刻最多出现一只猫。切换应用时如系统主动隐藏悬浮窗，记录具体场景。撤销悬浮权限后确认窗口和通知消失，重新授权后仍需主动开启 |
| 持久化 | 连续切换花色、大小、玩具与三个功能开关。停止服务并强制停止应用，再打开后仅保留偏好。重启手机后不能自行拉起服务 |
| 后台策略 | 在系统默认省电策略下分别观察 5 分钟、30 分钟的悬浮状态，重复开关 10 次。记录服务退出、残影和无法再次启动等现象。仅在系统提供的应用设置中做单变量对照 |
| 资源与电量 | 固定亮度、刷新率和温度，不接充电器。在同一桌面依次测关闭悬浮、普通模式和省电模式，三组保持等长的亮屏静置、互动和熄屏时段。重复测量并记录起止电量、系统分应用耗电、内存与掉帧表现。短时电量百分比的微小变化不足以判定优劣 |

经授权连接测试机后，可在同一应用状态用 `adb shell dumpsys meminfo io.github.wboat.touchcat` 记录 PSS，用 `adb shell dumpsys gfxinfo io.github.wboat.touchcat framestats` 记录窗口帧信息，用 `adb shell getconf PAGE_SIZE` 确认页大小。收集记录前避开个人信息、密码和支付页面。
