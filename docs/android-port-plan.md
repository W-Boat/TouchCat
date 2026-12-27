# TouchCat · Android 移植方案

目标仓库为 [W-Boat/TouchCat](https://github.com/W-Boat/TouchCat)。本次调研以 [CatCursor-Native 的 faf46fd](https://github.com/Nemo-TuTu/CatCursor-Native/tree/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af) 为基线。本文保留移植前的方案和验收标准。当前实现见[使用说明](../README.md)，自动化结果和实机验证范围见[验证记录](validation.md)，增强方案见[跨应用跟手评估](global-input.md)。

## 先验证小猫怎么追手指

建议首版面向普通未 Root 的手机。打开 TouchCat 就能在设置页上方逗猫。用户主动开启悬浮猫后，猫会留在其他应用上方。手指从猫身上滑出去，指尖前方出现逗猫棒，小猫追过去。松手后玩具消失，小猫停下、坐下、打盹。用户滑动下方应用里的列表时，小猫继续休息。

| 使用场景 | 能获得的输入 | 建议 |
| --- | --- | --- |
| 应用内预览 | 预览区域内的完整手势，无须特殊权限 | 第一版就能试用全部核心动作 |
| 跨应用悬浮猫 | 从猫所在小窗开始的手势，拖出窗口后继续处理同一次手势 | 首版主功能。拖动期间由 TouchCat 处理这根手指的操作 |
| 主屏动态壁纸 | 显示该壁纸的桌面传来的触摸事件，猫位于图标后方 | 如果重点是桌面任意位置跟手，优先验证此方案。用户需切换壁纸，效果取决于启动器 |
| 在任意应用中边滑动边跟手 | 普通应用缺少可靠的公开接口，同时取得完整触摸轨迹并让原应用正常接收 | 不列入首版承诺。若这是硬性目标，先单独评估目标系统能否提供受支持的输入接口 |

**限制来自 Android 输入分发。** [窗口外触摸通知](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_WATCH_OUTSIDE_TOUCH)最多只发一次 `ACTION_OUTSIDE`。`FLAG_NOT_TOUCHABLE` 窗口本身收不到触摸。[无障碍服务的 onMotionEvent](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#onMotionEvent(android.view.MotionEvent)) 订阅的输入源不会继续分发给系统其他部分。[触摸探索控制器](https://developer.android.com/reference/android/accessibilityservice/TouchInteractionController)将手势交还系统后也会停止接收本次手势。首版不申请无障碍权限，不读取其他应用内容或剪贴板，不保存触摸轨迹。

## 怎样保留原版动作

上游用 C++ 实时计算姿态并绘制猫，包含 [4 种花色](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/cat_rig.h#L13-L54)和 [21 个动作片段](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/cat_clips.h#L11-L34)。建议保留原版的动作控制和软件绘制，使用 Kotlin 处理 Android 触摸、窗口、生命周期和偏好设置。

| 上游部分 | Android 处理方式 |
| --- | --- |
| [动作控制](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/cat_controller.h#L147-L177)、[姿态](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/cat_pose.h)、动作片段、猫体绘制、[毛线球](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/yarn.h#L82-L162)、[矢量画布](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/canvas2d.h#L70-L154) | 这六部分未见直接 Win32 依赖。用 NDK、CMake 和 C++20 编译，先验证 Clang 兼容性 |
| [逗猫棒和红点绘制](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/laser.h#L63-L308)、[弹性回摆](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/main.cpp#L955-L1005)、[握球与释放](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/main.cpp#L1741-L1791) | 提取绘制、弹簧和物理逻辑。玩具随触点绘在屏幕上，避开指腹遮挡 |
| Windows 托盘、鼠标钩子、分层窗口、配置文件 | 分别由 Miuix 设置页、触摸事件、Android 窗口、Preferences DataStore 接管 |
| 系统指针替换、窗口缩放、拖文件识别、复制粘贴联动、开机守护 | 首版排除。全屏游戏自动静默先用通知里的停止操作替代 |

### 手势约定

| 手势 | 行为 |
| --- | --- |
| 轻点 | 抬手确认轻点后拍爪，避免刚开始拖动时误触。沿用原版三连点触发 `MEOW!` 气泡 |
| 按下后直接移动 | 超过系统滑动阈值后追逐逗猫棒，快速折返或画圈沿用原版转晕判定 |
| 原地长按再拖 | 进入推毛线球动作，松手后按释放速度滚动、碰边反弹并淡出 |
| 抬手、系统取消、旋转或锁屏 | 正常抬手才给球惯性。取消时清掉抓取状态和临时玩具，避免卡在伸爪姿势 |

跟踪第一根手指的 `pointerId`，忽略额外手指，主指抬起就结束。预览采用区域内坐标，悬浮模式采用相对屏幕可用区域的坐标，统一换算成 dp。悬浮窗自己移动时，追逐目标不能跟着偏移。拖动时先试用指尖上方约 32 dp 的目标点，靠边时限制在可见区域。通过真机试用调整偏移和追逐距离。

## Miuix 设置页

单页使用 [Miuix 0.9.4 的现有组件](https://github.com/compose-miuix-ui/miuix/blob/v0.9.4/docs/zh_CN/components/index.md)，`MiuixTheme` 跟随系统明暗，`Scaffold` 承载顶部标题和菜单。预览区通过 `AndroidView` 展示同一套 C++ 绘制结果。只有预览区接收逗猫手势，下方列表正常滚动。

| 页面顺序 | 内容与默认值 | 组件 |
| --- | --- | --- |
| TouchCat | 一块可直接互动的预览，首次启动显示三花猫 | `TopAppBar`、`AndroidView` |
| 悬浮猫 | 默认关闭，开启成功后才显示为开 | `SwitchPreference` |
| 外观 | 花色选黑猫、橘猫、三花、简州。大小选小、中、大，默认中 | `OverlayDropdownPreference` |
| 互动 | 玩具选弹性棒、静态棒、小红点，默认弹性棒。长按推球与趣味动作默认开启 | `OverlayDropdownPreference`、`SwitchPreference` |
| 性能 | 省电模式默认关闭，开启后运动帧率也限制在 30 帧 | `SwitchPreference` |
| 关于 | 开源许可 | `ArrowPreference` |

外观和动作改动实时生效，重启后保留。进入设置页时暂时收起已开启的悬浮猫，离开时按最新配置恢复，避免两只猫同时出现。悬浮开关反映实际授权与服务状态。首次使用无需授权，用户开启悬浮猫时才跳转系统授权页，拒绝后仍能玩预览。

## 渲染和后台运行

1. **绘制**　Kotlin 将输入与配置传给 JNI。每个显示区域独立持有动画状态，按 `CatController.update`、`CatRig.draw` 的顺序生成局部位图。预览与悬浮窗共用实现，互不改变对方的姿态。
2. **像素**　[上游画布](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/canvas2d.h#L533-L576)按紧密排列的预乘 BGRA 输出。首版保留内部缓冲区，锁定可复用的 [Android 位图](https://developer.android.com/ndk/reference/group/bitmap)，按实际行跨度写入 RGBA，保留预乘透明度。用橘猫检查红蓝通道是否颠倒，用深浅两种背景检查白边和半透明阴影。
3. **调度**　用 `Choreographer` 驱动，结合[原版运动分级](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/cat_controller.h#L368-L395)先以运动 60 帧、休息 30 帧为目标。息屏、锁屏和预览不可见时停掉对应绘制，恢复时重置帧时钟。控制器单步最多接收 50 毫秒，后续继续降帧时需拆分时间步长。
4. **悬浮窗**　经 `SYSTEM_ALERT_WINDOW` 授权后使用 `TYPE_APPLICATION_OVERLAY`。常态只有贴合猫身的小窗可触摸，设置 `FLAG_NOT_FOCUSABLE`。拖动时保留接收按下事件的窗口，远处的玩具按需绘制在临时不可触摸小窗。验证 [Android 12 起的遮挡限制](https://developer.android.com/about/versions/12/behavior-changes-all#untrusted-touch-events)，按系统阈值限制穿透窗口的合成不透明度。尊重[主动隐藏悬浮窗的页面](https://developer.android.com/reference/android/view/Window#setHideOverlayWindows(boolean))。
5. **服务**　用户在前台明确开启后启动前台服务，通知与设置页均能停止，停止即移除窗口、释放引擎。Android 13 起单独处理[通知权限](https://developer.android.com/develop/ui/views/notifications/notification-permission)。面向 Android 14 及以上评估 [specialUse 的用途声明与审核要求](https://developer.android.com/develop/background-work/services/fgs/service-types#special-use)。不做后台自动拉起。

## 开发与验收顺序

只通过 [TouchCat 的 GitHub Actions](https://github.com/W-Boat/TouchCat/actions) 构建 APK。仓库调研时为空，Actions 已启用。建议从首个代码提交开始并行运行 C++ 回归测试、Android 单测与 Lint、Debug APK 构建，上传测试报告和带提交号的安装包。真机验证使用同一份 Actions 产物。

| 阶段 | 工作 | 通过标准 |
| --- | --- | --- |
| 1 · 并行验证 | 一路跑通三花猫预览和追逐，另一路用最小悬浮窗验证手势 | 真机从猫身上拖到屏幕另一侧仍能追踪，抬手能结束。从猫外开始的列表滑动、点击、返回手势正常。若跨窗拖动不稳定，优先验证[动态壁纸](https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine) |
| 2 · 完成互动 | 四种花色、玩具、拍爪、毛线球、睡醒与趣味动作，接入 Miuix 设置 | 用[上游固定姿态样例](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/main.cpp#L2123-L2179)比对颜色与轮廓。快速切换、旋转、取消、重启后无残影或状态错乱 |
| 3 · 完成悬浮版 | 接通授权、服务、停止操作和节电策略 | 至少覆盖一台 HyperOS 真机和原生 Android 环境。拒绝或撤销授权能恢复预览，连续启停无残留窗口，锁屏后无持续绘制 |
| 4 · 评估发布 | 测 30/60 帧、不同密度和安全区域、连续运行耗电、原生库兼容性 | 记录测试机型、帧耗时分布、内存和耗电。确认 [16 KB 页面兼容](https://developer.android.com/guide/practices/page-sizes)及许可声明后再评估发布 |

### 构建基线与许可

- 建议 `minSdk 26`，统一使用 Android 8 起的应用悬浮窗类型。已核对 Maven Central 的 [miuix-ui-android](https://repo.maven.apache.org/maven2/top/yukonga/miuix/kmp/miuix-ui-android/0.9.4/) 和 [miuix-preference-android](https://repo.maven.apache.org/maven2/top/yukonga/miuix/kmp/miuix-preference-android/0.9.4/) 0.9.4 发布包，两者均声明最低运行 API 24、最低编译 API 37。CI 初选 `compileSdk 37`、[AGP 9.4、Gradle 9.6、JDK 17、NDK r28c](https://developer.android.com/build/releases/agp-9-4-0-release-notes)，先覆盖 `arm64-v8a` 真机和 `x86_64` 模拟器。
- 移植时将上游版本和改动记录随源码保留，随应用分发 [Nemo 的 MIT 声明](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/LICENSE)、[原 CatCursor 的 MIT 声明](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/LICENSE-upstream.txt)及 [Miuix 的 Apache 2.0 许可](https://github.com/compose-miuix-ui/miuix/blob/v0.9.4/LICENSE)。
