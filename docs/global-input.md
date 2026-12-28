# TouchCat 跨应用跟手可行性评估

2026 年 12 月 27 日核对 Android 公开文档、AOSP 14 至 17 的首个发布标签和 Shizuku 官方资料。以下判断来自文档与源码，尚未在真机验证。后文的性能、退出时限和测试次数均为建议验收标准。

**0.4.0 的实现范围**　[跟随方式](../README.md#跟随方式)中，全屏逗猫使用应用自己的触摸坐标。桌面动态壁纸使用[桌面转发的触摸或翻页偏移](https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine)。跨应用模式默认根据[控件边界](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo#getBoundsInScreen(android.graphics.Rect))追向控件中心，使用 [TYPE_VIEW_SCROLLED](https://developer.android.com/reference/android/view/accessibility/AccessibilityEvent#TYPE_VIEW_SCROLLED) 的增量和列表索引跟随滚动。手指抬起后的惯性滚动也可能让猫继续跑。应用需要主动上报进度条事件才能触发对应动画。

**0.4.1 更新**　因首次落点不可靠且可能影响原应用操作，已移除[触摸探索控制器](https://developer.android.com/reference/android/accessibilityservice/TouchInteractionController)及相应能力声明。外部应用按所选包名接收无障碍事件，后台查询控件边界。TouchCat 内可在本页直接坐标和无障碍事件测试间切换。测试打开时，空白处点击不能作为有效控件事件。

**0.5.0 更新**　收到 [TYPE_VIEW_TEXT_SELECTION_CHANGED](https://developer.android.com/reference/android/view/accessibility/AccessibilityEvent#TYPE_VIEW_TEXT_SELECTION_CHANGED) 后只响应非空选区。优先查询变化端点处[单个字符的位置](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo#EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY)，不提取字符内容。缺少位置时按控件范围和选区索引估算，控件过大或不可用时在原处响应。长按和选区拖动共用一只毛线球。系统未上报选区时无法确定选择是否发生。密码和系统标记敏感的事件不处理。

切换应用时，悬浮服务保持「联动应用」的订阅名单，收到事件后再判断 TouchCat 是否在前台，避免新打开的阅读器错过首次点击。停止悬浮后取消事件订阅。拖选时，猫和球会追向变化的端点附近，给系统的选区手柄留出空间。约 1.15 秒没有收到新位置时会放开毛球。

滚动使用增量、绝对偏移或可见行号。Android 的[滚动增量初始值](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-15.0.0_r1/core/java/android/view/accessibility/AccessibilityRecord.java)为未定义值 `-1`，两个轴均未定义时不能当作实际方向。仅有内容变化通知的可滚动控件会限频抽样最多四个直接子项，至少两个位置变化一致时才按位移响应。所有位置仅供当前会话计算动画使用。

点击标签后，部分应用还会上报由程序产生的横向翻页。以 [Android 15 系统时钟的事件记录](https://github.com/W-Boat/TouchCat/actions/runs/52168678039/job/161318376678)为例，点击和选中事件同一时刻到达，196 毫秒后 `android.view.ViewGroup` 报告横移 1080 像素，最大滚动距离字段却为 0。另一次翻页分两次报告了 2085 和 75 像素的位移。

TouchCat 先计算列表的位移，再根据窗口、选中事件、方向和时间判断是否为自动翻页。连续横移中相邻两次通知间隔不超过 360 毫秒时，猫可保留点击目标，通常到点击后 950 毫秒为止。0.6.0 还处理只报选中的标签。只有选中后接近整屏的横向移动或恰好补齐整页的尾帧才可延长至 1.25 秒。纵向滚动仍然生效。紧接着点标签又主动横滑时，猫也可能暂时留在标签上。

下文讨论的是其他应用继续正常操作时，猫能否精确追踪指尖。[Android 对 onMotionEvent 的说明](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#onMotionEvent(android.view.MotionEvent))指出，服务订阅的输入来源会停止向系统其余部分传递。因此本版未订阅触屏原始事件。更完整的同步跟手仍需要受系统支持的输入接口。

0.2.0 已接入可选的 [Root 与 Shizuku 权限管理](../README.md#权限管理)。它们能验证执行身份并为 TouchCat 单独申请悬浮窗和通知。应用只在用户选中操作后调用，未接入跨应用输入读取。下文比较的是被动跟手能力。

## 光标和系统触点

0.7.1 将跨应用跟随标为 **Beta**。应用可以上报按钮和选区的位置，也可能在窗口切换时漏报或延迟上报。TouchCat 会丢弃过期的事件，无法保证每次点按和长按都能跟上。想让猫紧跟每一段拖动，可用应用内的预览或全屏逗猫。

Android 自带录屏可以把指尖画得很准。[AOSP 录屏服务](https://android.googlesource.com/platform/frameworks/base/+/1a5a6aeeeb001ca0b4f1cd79dfd07d742506fb31/packages/SystemUI/src/com/android/systemui/screenrecord/RecordingService.java)记录并切换 `SHOW_TOUCHES`，录制结束后还原。触点由系统输入组件绘制，可参看[输入系统的触点测试](https://android.googlesource.com/platform/frameworks/native.git/+/4c977a4ccaad3203929fb59815bebc4fe1cbfb5f/services/inputflinger/tests/PointerChoreographer_test.cpp)。设置项只控制圆点是否可见，应用无法从这个开关取回坐标。

在 TouchCat 打开「显示光标」后，点「系统显示点按位置」可以前往开发者选项，手动开启或关闭系统白点。各厂商的名称和位置可能不同。白点对其他应用也生效，退出 TouchCat 后仍会保留。TouchCat 不修改这项设置，不截屏查找圆点，也不通过 Root 或 Shizuku 监听输入。

| 箭头 | 位置从哪里来 |
| --- | --- |
| 黑色 | 猫所在的预览、场景或窗口直接收到的触摸事件，也包括桌面转发给壁纸的触摸。壁纸仅收到翻页偏移时没有指针 |
| 白色 | 其他应用上报的目标控件中心或选区字符中心。猫和玩具避让选区时，箭头仍落在文字上 |
| 黄色 | 根据滑块范围与当前进度、列表位移或缺少字符边界的选区推算。滑块的内边距、方向和自定义形状可能带来偏差 |

滚动时会在后台查询可见区域，按窗口、控件类型和滚动间隔更新，在已获得的边界内移动。并排同类型列表快速切换、惯性滚动、控件不提供位置等情况依然可能偏离手指。没有定位信息的空白处拍爪不会编造坐标。光标和猫共用绘制表面，松手或停止更新约 1.15 秒后隐藏，独立于调试窗口和猫咪不透明度。

## 0.6.0 的事件判断与调试

| 依据 | 实现和边界 |
| --- | --- |
| [TalkBack 的滚动解释器](https://github.com/google/talkback/blob/229212fdf5842191d0a93fc95d9ca1423b346866/utils/src/main/java/com/google/android/accessibility/utils/input/ScrollEventInterpreter.java#L207-L259) 和 [WebView 可滚动性判断](https://github.com/google/talkback/blob/229212fdf5842191d0a93fc95d9ca1423b346866/utils/src/main/java/com/google/android/accessibility/utils/AccessibilityNodeInfoUtils.java#L1855-L1871) | 优先使用滚动增量。只报告子树变化时核对滚动能力，比较绝对位置、有效可见区间和行边界。单纯重绘和最后一行变化不触发滚动。缺少方向的首帧最多等 140 毫秒。 |
| [Compose 的勾选通知](https://github.com/androidx/androidx/blob/81a15b38f0c76e5c8f3c242ba72e4bcda1daaa32/compose/ui/ui/src/androidMain/kotlin/androidx/compose/ui/platform/AndroidComposeViewAccessibilityDelegateCompat.android.kt#L2913-L2927) 和 [Chromium 的虚拟节点](https://github.com/chromium/chromium/blob/2491f919e93b1e82e267cd84d94f78a81f88ae8e/content/public/android/java/src/org/chromium/content/browser/accessibility/WebContentsAccessibilityImpl.java#L2612-L2667) | 处理独立的勾选、选中与状态变化，合并同一控件连续发出的焦点和点击事件。缺少选区索引时读取选区偏移，过滤空选区及插入光标。 |
| [GKD 的事件生命周期](https://github.com/gkd-kit/gkd/blob/301e7e0a2aeb6ede954dcb93dbf53e56ae45a57d/gkd-app/src/androidMain/kotlin/li/gkd/app/matching/input/A11yEvent.kt#L29-L75) | 使用短时事件副本，点击和选区查询与列表抽样分开。缺少源节点时延迟 32 毫秒重试一次。超过 850 毫秒的旧事件及已失效的结果丢弃。 |
| [HomeBar](https://github.com/h28716331-netizen/HomeBar) 和 [Android 15 InputDispatcher](https://android.googlesource.com/platform/frameworks/native/+/android-15.0.0_r1/services/inputflinger/dispatcher/InputDispatcher.cpp) | 只在开启「空白处拍爪」时为穿透猫窗加 `FLAG_WATCH_OUTSIDE_TOUCH`，只判断 `ACTION_OUTSIDE`。跨 UID 的坐标无效。等待 310 毫秒给控件事件优先权。核对前台窗口、锁屏、名单与输入焦点，系统键盘可见或目标不明确时丢弃。按下与之后的长按不能完全区分。 |

调试窗口与猫窗都使用 `FLAG_NOT_TOUCHABLE` 和 `FLAG_NOT_FOCUSABLE`。在 Android 12 及以上按[多窗口合成不透明度](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_NOT_TOUCHABLE)分配额度。出帧率统计每秒交给悬浮猫视图的完整帧，不代表屏幕刷新率或其他应用的帧率。调试标记只反映已派发给猫的操作，不改变系统无障碍焦点，也不请求 TalkBack。屏幕上显示的控件中心、字符边界与估算点都可能偏离实际指尖。

## 什么才算被动跟手

例如，用户从阅读器正文开始滑动，列表正常滚动，猫在抬手前就向指尖移动。即使手指经过猫，原应用也应照常收到点击、长按、连续滑动、多指缩放和取消事件。猫的动画可以有追赶惯性，原应用的操作不能等动画响应。交互式猫窗会占用从自身开始的手势，因此两种模式应互斥。

**“任意应用”无法无条件保证。** 触摸是否能被观察、系统是否允许显示猫、目标应用是否接受被遮挡的触摸，是三个独立条件。登录、支付、锁屏等敏感界面还应主动排除。若产品要求这些界面也跟手，三条路线均不建议发布。

## 三条路线

| 路线 | 能否保留原应用的手势 | 设备、重启和交付条件 | 维护决策 |
| --- | --- | --- | --- |
| Shizuku 以 ADB 身份运行 | 只能使用设备授予 Shell 的能力。未发现稳定、面向第三方的只读跟手接口。连接成功不足以证明能被动跟手 | 依赖单独授权、服务存活和厂商策略。重启后服务可能不可用，版本变化见下文 | 当前用于可选授权。若厂商有明确支持的只读接口，可对指定构建重新评估 |
| Root，包括以 Root 身份运行的 Shizuku | 在授权的定制设备上理论上可能获得独立观察能力。能看到触点也无法证明不会干扰原应用，或能及时排除敏感界面 | 取决于设备安全策略、Root 方案、授权状态和系统更新。服务重启与权限保留各有差异 | 只考虑自有隔离测试设备上的可行性研究。权限范围远超桌宠需求，不作为消费版前置条件 |
| 系统或 ROM 集成 | 系统输入框架具有向特权组件提供事件副本的能力。由系统决定允许显示的区域并在本地驱动动画，最有机会同时满足实时和不干扰 | 需要平台维护者参与授权、隐私评审、真机回归和系统升级维护。由系统版本交付或提供受支持的配套接口 | 有合作方时优先。按验证过的机型与系统构建明确支持范围，系统重启后保持跟手会话关闭 |

### Shizuku 的权限边界

[Shizuku 官方说明](https://shizuku.rikka.app/zh-hans/introduction/)明确区分 Shell 和 Root 两种运行身份。服务可用、用户给 TouchCat 授权、平台允许具体操作，三项需要分别判断。

逐版对照了 AOSP 的平台权限声明和 Shell 的权限请求。下表只说明发布源码中的声明，设备实际授权仍取决于系统构建与服务端检查。

| AOSP 发布标签 | 平台输入监视权限 `MONITOR_INPUT` | 无障碍动作观察权限 `ACCESSIBILITY_MOTION_EVENT_OBSERVING` | 依据 |
| --- | --- | --- | --- |
| Android 14 r1 | `signature\|recents`，Shell 未请求 | 未见该声明 | [平台](https://android.googlesource.com/platform/frameworks/base/+/android-14.0.0_r1/core/res/AndroidManifest.xml) · [Shell](https://android.googlesource.com/platform/frameworks/base/+/android-14.0.0_r1/packages/Shell/AndroidManifest.xml) |
| Android 15 r1 | 同上 | `signature`，Shell 有请求 | [平台](https://android.googlesource.com/platform/frameworks/base/+/android-15.0.0_r1/core/res/AndroidManifest.xml) · [Shell](https://android.googlesource.com/platform/frameworks/base/+/android-15.0.0_r1/packages/Shell/AndroidManifest.xml) |
| Android 16 r1 | 同上 | `signature`，Shell 有请求 | [平台](https://android.googlesource.com/platform/frameworks/base/+/android-16.0.0_r1/core/res/AndroidManifest.xml) · [Shell](https://android.googlesource.com/platform/frameworks/base/+/android-16.0.0_r1/packages/Shell/AndroidManifest.xml) |
| Android 17 r1 | 同上 | `signature`，Shell 有请求 | [平台](https://android.googlesource.com/platform/frameworks/base/+/android-17.0.0_r1/core/res/AndroidManifest.xml#9217) · [观察权限](https://android.googlesource.com/platform/frameworks/base/+/android-17.0.0_r1/core/res/AndroidManifest.xml#6250) · [Shell](https://android.googlesource.com/platform/frameworks/base/+/android-17.0.0_r1/packages/Shell/AndroidManifest.xml#975) |

Android 15 至 17 r1 的无障碍观察接口均标为隐藏的测试 API，未列入对应公开 SDK。Android 17 的[接口声明](https://android.googlesource.com/platform/frameworks/base/+/android-17.0.0_r1/core/java/android/accessibilityservice/AccessibilityServiceInfo.java#1132)与[服务端权限检查](https://android.googlesource.com/platform/frameworks/base/+/android-17.0.0_r1/services/accessibility/java/com/android/server/accessibility/AbstractAccessibilityServiceConnection.java#529)说明，Shell 的权限声明不能证明 TouchCat 自己的无障碍服务获准观察。即使个别设备曾经可用，[非 SDK 接口](https://developer.android.com/guide/app-compatibility/restrictions-non-sdk-interfaces)也没有跨版本稳定性保证。

[官方手册](https://shizuku.rikka.app/zh-hans/guide/setup/)介绍了 Android 11 起的无线调试支持、传统非 Root 启动方式重启后需重新启动服务，以及 MIUI 等系统的权限和后台差异。[Shizuku v13.6.0 发布说明](https://github.com/RikkaApps/Shizuku/releases/tag/v13.6.0)补充了 Android 16 QPR1 支持，以及 Android 13 及以上连接受信任 Wi-Fi 时的非 Root 自动启动能力。该条件不能推及所有网络、HyperOS 或 Android 17 构建。服务恢复后仍需用户主动重开跟手。

### Root 和系统集成的差别

[Android SELinux](https://source.android.com/docs/security/features/selinux?hl=zh-cn)对 Root 进程同样实施强制访问控制。某台开发机上的结果不能直接推广至量产机。Root 与运行中的叠加层也可能影响其他应用对[设备完整性和应用访问风险](https://developer.android.com/google/play/integrity/verdicts)的判断，具体处理由对方决定。

[Android 17 输入框架](https://android.googlesource.com/platform/frameworks/base/+/android-17.0.0_r1/core/java/android/view/InputMonitor.java#27)确认特权组件可接收副本，该处接口已隐藏且弃用，只能用来说明系统具备此能力。普通 APK 预装到设备上也不能据此获得权限。Android 15 起，量产系统对平台签名的非系统应用还执行[签名权限许可名单](https://source.android.com/docs/core/permissions/signature-permission-allowlist?hl=zh-cn)。合作方应在目标量产版本确认权限和支持期限，不能只验可调试版本。

## 普通权限能做什么

- **悬浮猫**　触摸从猫的小窗开始时可互动，这次手势由小窗处理。窗口外的 [ACTION_OUTSIDE](https://developer.android.com/reference/android/view/MotionEvent#ACTION_OUTSIDE) 不提供完整手势，跨进程也不能依赖首次触点坐标。[不可触摸窗口](https://developer.android.com/reference/android/view/WindowManager.LayoutParams#FLAG_NOT_TOUCHABLE)自身收不到手势。Android 12 起，系统还会按遮挡情况拦截部分穿透触摸，其他应用可[隐藏悬浮窗或拒绝被遮挡的触摸](https://developer.android.com/privacy-and-security/risks/tapjacking)。
- **动态壁纸**　[壁纸引擎](https://developer.android.com/reference/android/service/wallpaper/WallpaperService.Engine#onTouchEvent(android.view.MotionEvent))只能响应正在显示该壁纸的窗口交互。桌面繁忙时移动事件可能减少，需分别验证系统桌面、第三方桌面和翻页动画。
- **公开无障碍 API**　Android 13 的[触摸交互控制器](https://developer.android.com/reference/android/accessibilityservice/TouchInteractionController)进入委托状态后停止接收本次手势。Android 14 的 [onMotionEvent](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#onMotionEvent(android.view.MotionEvent)) 文档明确指出通过公开接口订阅的输入源不再分发给系统其余部分。两者均不满足全程被动跟手。TouchCat 只在用户选择跨应用跟随时引导开启无障碍服务。

## 隐私、停止和分发

即使不读文本，连续坐标与时间也可能暴露软键盘输入、解锁图案和交易操作。[Android 17 兼容性定义第 9.8.6 节](https://source.android.com/docs/compatibility/17/android-17-cdd#986_os-level_and_ambient_data)将手势等输入事件列为敏感数据，对缺乏明确独立用户意图或可见隐私指示的系统级处理规定了受保护执行环境要求。该规范约束设备实现。TouchCat 建议采用以下发布条件。

1. **限定范围。** 默认关闭。每次由用户明确开启，说明作用范围，在系统允许且用户选定的场景工作。锁屏、输入法、认证、付款、工作资料、用户切换、禁止叠加的窗口及无法确认安全状态的场景一律停用。要求合作方在系统端排除这些场景，单靠应用包名无法识别同一应用内的支付页。
2. **减少数据。** 优先在受信任的系统组件内驱动显示，普通应用只管理猫的外观和开关。原始输入不交给普通应用，不读取屏幕、文字或按键，不缓存轨迹，不将触摸数据写到日志、崩溃报告、备份或网络。连贯的动画目标也可能泄露位置，应按同等标准处理。
3. **可见且可停。** 设置页和持续可见的系统入口都能立即停止。若没有可靠的可见指示与停止入口，禁用被动模式。撤权、服务断连、应用崩溃、系统停止应用、卸载或重启都应终止会话，释放临时状态并移除悬浮窗。Android 13 起通过[任务管理器停止应用](https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping)不会收到清理回调，外部组件必须在客户端消失时自行停止。重新连接后须由用户再次开启跟手。
4. **分别评估分发。** GitHub 下载安装仍受系统限制。[Android 17 手持设备受限设置](https://source.android.com/docs/compatibility/17/android-17-cdd#restricted-settings)将适用的下载或本地安装应用的悬浮窗和无障碍权限纳入额外确认。用户拒绝后保留应用内预览。面向 Android 15 以上的应用依靠悬浮窗权限获得[后台启动前台服务例外](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start)时还需已存在可见悬浮窗，建议从可见页面主动开启。Google Play 分发需独立核对[前台服务声明](https://support.google.com/googleplay/android-developer/answer/13392821)、[敏感权限](https://support.google.com/googleplay/android-developer/answer/16558241)和[设备与网络滥用政策](https://support.google.com/googleplay/android-developer/answer/16559646)。桌宠不应自称无障碍工具。这里未作商店审批结论。

## 真机验收与决策

先确认目标平台有正式授权、敏感场景隔离和异常退出保障。缺任何一项就停止该路线的验证。通过后，用自有测试应用和虚构内容对照开关两种状态，覆盖目标 HyperOS 量产机及原生 Android 参考机。记录系统版本、季度更新、安全补丁、显示刷新率、安装来源和服务版本，只留汇总结果。一次通过只适用于该组合。

| 项目 | 建议通过条件 |
| --- | --- |
| 原应用手势 | 点击、长按、快速滚动、拖过猫、双指缩放、边缘返回各测 50 次。与关闭时相比，新增误触、取消、丢失操作、焦点变化均为 0。动画卡顿时原应用仍可正常操作 |
| 实时性 | 在非敏感测试页测至少 100 次方向改变。从手指变向到玩具目标首次可见响应，95% 不超过 50 毫秒。原应用触摸响应的第 95 百分位增量不超过一个显示刷新周期。单独记录猫的追赶动画，避免将设计惯性计入输入延迟 |
| 隐私和显示 | 用模拟登录、付款、禁止叠加页面及分屏、旋转、切换用户场景验证。进入排除场景前停止跟随，相关数据输出为 0。无法判断目标窗口或显示屏时停止，禁止跨屏串动 |
| 异常退出 | 分别测试关闭、撤权、断连、崩溃、系统停止、卸载、重启及网络切换。会话失效即停止处理，1 秒内无残留动画或窗口，恢复连接后不自行重开。拒绝授权仍可进入预览 |

任一隐私、退出或触摸干扰用例失败，禁止对该构建启用被动模式。响应延迟不达标时保留普通互动，待复测后再决定。系统升级后重新验证。若没有系统合作方，建议将资源投入普通悬浮猫与主屏壁纸，明确展示每种模式的手势起点。
