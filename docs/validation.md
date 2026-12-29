# TouchCat 验证记录

## 1.0.0 · 抓取、折返和四栏导航

[TouchCat 1.0.0 正式版](https://github.com/W-Boat/TouchCat/releases/tag/v1.0.0)使用 [GitHub Actions 主构建 `55732e3`](https://github.com/W-Boat/TouchCat/actions/runs/52447213067) 的[签名任务](https://github.com/W-Boat/TouchCat/actions/runs/52447213067/job/162245543068)生成的 [APK 和校验文件](https://github.com/W-Boat/TouchCat/actions/runs/52447213067/artifacts/18114256830)。7 个主构建任务均通过，签名版专项另计。

| 核验项 | 结果 |
| --- | --- |
| 应用 | `io.github.wboat.touchcat` · 1.0.0（10） · 15,148,752 字节。清单未申请网络权限 |
| APK SHA-256 | `37cf973edbe6546f517b92c7f3aba19565b3ec717519c59b06e448a696f444bb`，与随包校验文件一致 |
| 证书 SHA-256 | `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa`，与 0.7.1 一致 |
| 内容 | ZIP 完整。arm64-v8a 和 x86_64 各 3 个原生库，ZIP 偏移和 ELF 段对齐均满足 16 KB 要求。已核对 23 条拟音、8 份许可、离线工坊页面和脚本 |
| [原生回归](https://github.com/W-Boat/TouchCat/actions/runs/52447213067/job/162244276465) | 3 组 CTest 通过。另有 19 项长测工具模拟用例通过，与实际持续运行时长分开统计 |
| [单元测试和 Lint](https://github.com/W-Boat/TouchCat/actions/runs/52447213067/artifacts/18113712797) | 114 项单元测试全部通过，0 跳过。Lint 有 20 条警告、1 条提示，0 错误 |

### 覆盖升级与角色包

在 Android 15 模拟器上安装公开版 0.7.1，选橘猫、桌面动态壁纸和小红点，授予悬浮窗与通知权限。用 `55732e3` 的签名包[覆盖安装](https://github.com/W-Boat/TouchCat/actions/runs/52498202750/job/162413100118)后，三项选择仍在，两项权限均保留。脚本未向新版本补授权限。

[角色库测试](../ci/follow.py#L435-L497)保存、重命名并更新角色。取消系统文件选择后原角色仍在。随后导入 [24 套预设](../packs/TouchCat-Pets.json)，应用并收藏第一套，再通过系统文件选择器导出。导出的 24 个角色与原包逐字段一致，收藏仅包含所选角色，重启应用后仍显示已收藏。[权限记录、界面和导出结果](https://github.com/W-Boat/TouchCat/actions/runs/52498202750/artifacts/18135966032)

### 折返要等几步

旧版把持续拖动交给追逐动作。猫快碰到目标时会留出伸爪距离，反向短划要越过这段距离，身体才会转向。后台还在画下一帧时，屏幕上的猫也要等它画完。

新版在[按下时](../app/src/main/java/io/github/wboat/touchcat/engine/Animation.kt)记录手指与宠物的相对位置。按住身体拖动时保留偏移，松手后以落点为准。划过空地时，[控制器](../app/src/main/cpp/catcursor/cat_controller.h)分别计算身体位移和转身，毛线球与其他物理玩具仍按各自的规则运动。屏幕刷新时可用[最新触点](../app/src/main/java/io/github/wboat/touchcat/engine/LiveDrag.kt)移动已有画面和触摸区域，不重复播放声音或把移动算成新的绘制帧。只有速度和方向连续稳定的近期触点会外推，最多 5 毫秒且不超过 6 dp。折返、抬手和无障碍估算不外推。

在 600 × 900 dp 的场地上，目标从 (300, 482) 沿单轴以 600 dp/s 移动 120 dp 后原路返回。下表从目标折返算起，记录脚底锚点首次反向超过 2 dp 的更新步数。直接移动和注入位置后同时滚动得到相同结果。旧版为 `4ab7c51`，新版为 `55732e3`。

| 引擎更新频率 | 横向，旧 → 新 | 纵向，旧 → 新 |
| --- | ---: | ---: |
| 60 Hz | 6 → 1 | 4 → 1 |
| 120 Hz | 15 → 1 | 7 → 1 |
| 165 Hz | 21 → 1 | 10 → 1 |

120 Hz 下按绝对误差从小到大排序，48 个样本中的第 25 个，横向从 36.60 降到 0.71 dp，纵向从 18.19 降到 0.71 dp。[引擎回归](../native-tests/tests.cpp)覆盖 30、60、120、165 Hz 及偏心抓取、落点和取消。[显示侧回归](../app/src/test/java/io/github/wboat/touchcat/engine/LiveDragTest.kt)单独检查触点更新。回放不含系统事件传递、无障碍查询和屏幕合成，不能换算成真机触控延迟。

### 导航与设备验收

[四栏导航](../app/src/main/java/io/github/wboat/touchcat/ui/SettingsScreen.kt)使用 Miuix 0.9.4。竖屏按栏目方向左右切换，侧栏模式改为上下切换。导航本身固定，标题淡换。列表位置分别保存，回到上层时恢复原栏目。常规设备测试关闭系统动画，另在 Android 15 的签名包上开启动画，分别按正常时长和四倍时长录制[首页、外观、互动、设置、返回首页](https://github.com/W-Boat/TouchCat/actions/runs/52447702174/artifacts/18114421195)。

[签名版连点与横屏实录](https://github.com/W-Boat/TouchCat/actions/runs/52449370017/artifacts/18114687433)使用 `c934e94` 的[验收脚本](../ci/follow.py#L1199-L1239)安装 `55732e3` 的包。系统动画时长调到四倍后，连续点击「外观 → 互动 → 设置 → 互动 → 外观 → 设置」，中途不等待动画结束。最后一屏能看到「权限管理」，按系统返回键后重新看到首页的「跟随方式」。旋转到 1280 × 640 后，四个导航项位于左侧同一列。逐段回看录像，前三次切换时新页从下方滑入，从设置回首页时从上方滑入。

调试包三种系统共通过 49 次设备用例。每种系统均验证[连续切换六次、返回首页、重建活动和进入子页后返回](../app/src/androidTest/java/io/github/wboat/touchcat/TouchCatTest.kt)，也检查了预览、声音、权限、悬浮窗、伙伴和壁纸。Android 15 另有一项 Shizuku 验收。

| 系统与实拍 | 通过次数 | 原生混合动作，中位 / P95 毫秒 | 预览拖动窗口，中位 / P95 毫秒 |
| --- | ---: | ---: | ---: |
| [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52447213067/artifacts/18113259042) | 16 | 2.414 / 3.630 | 127.218 / 163.766 |
| [Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52447213067/artifacts/18113967978) | 17 | 1.782 / 2.120 | 121.908 / 150.182 |
| [Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52447213067/artifacts/18114092798) | 16 | 2.003 / 2.317 | 136.033 / 166.832 |

每组原生混合动作采样 149 帧。窗口使用关闭省电模式时的 `FrameMetrics.TOTAL_DURATION`。共享模拟器采用软件图形后端，有明显慢帧。两列计时覆盖范围不同，均不能代表手机的持续帧率。

### 签名版全屏与桌面

Android 15 的[全屏与壁纸专项](https://github.com/W-Boat/TouchCat/actions/runs/52449051467/artifacts/18115091894)使用 `55732e3`，通过。全屏点击 (412, 720) 后，指针区域内有 913 个深色像素和 501 个白色像素，超过 260 和 70 的判定门槛。截图可见三花和两位伙伴。随后切换毛线球与羽毛，启动并中断自动逗猫，换宠物、播放动作、暂停并旋转 45 度。

脚本把全屏花园截图作为自选图片，裁剪后通过 Android 壁纸选择器设到主屏幕。首次回桌面和切回「拖动悬浮宠物」后，取样区分别有 528,280 和 550,370 个像素符合草地颜色，均超过 120,000。两次都核实了系统当前壁纸组件。图中的全屏按钮来自选用的截图。

另有 `314cb0d` 的[桌面壁纸、手拖悬浮和全屏录屏](https://github.com/W-Boat/TouchCat/actions/runs/52445055261)、[悬浮触点特写](https://github.com/W-Boat/TouchCat/actions/runs/52446168408)和[逗猫棒与甩球特写](https://github.com/W-Boat/TouchCat/actions/runs/52446179587)。这些镜头用于演示玩法。时钟画面录的是手动拖动悬浮宠物，跨应用自动跟随另行测试。从该版到 `55732e3`，应用目录内的变更限于四栏切换、导航测试和跨应用无障碍服务。

### 跨应用专项复测

无障碍查询允许两个操作并行，给最新点击或拖选预留机会。返回后仍校验窗口、应用、敏感字段和 850 毫秒时效。专项沿用[原有位置和像素判据](../ci/follow-fixture/CheckMotion.java)，未放宽容差。

| Android 15 签名版 `55732e3` | 结果 |
| --- | --- |
| [多宠阅读器](https://github.com/W-Boat/TouchCat/actions/runs/52447722208/artifacts/18113597810) | 通过。选区右缘从 390 移到 851 像素，球心从 382 移到 857 像素。释放后匹配像素 168，低于上限 400 |
| [单宠首次](https://github.com/W-Boat/TouchCat/actions/runs/52447708495/artifacts/18114111748) | 未通过。球心从 383 移到 857 像素，释放后匹配数为零。点击阅读器上方 (820, 250) 后猫仍在 (829, 764)，下方按钮能跟随。重启并开启诊断后，三次均未捕获上方按钮的绿色标记 |
| [单宠复测](https://github.com/W-Boat/TouchCat/actions/runs/52448649428/artifacts/18114871585) | 未通过。阅读器两个按钮、拖选、释放和双向滚动均符合位置要求。球心从 382 移到 611 像素。系统时钟标签已选中，猫仍在 (336, 1595)。秒表、启动键、切回阅读器、勾选和虚拟列表坐标符合要求，诊断标记仍未捕获 |

两轮云端脚本都在诊断标记处中断。下载截图后，另用原 Java 检查器复核，首个失败点分别为阅读器上方按钮和系统时钟标签。仅凭截图不能确定事件是否已送达服务。跨应用跟随仍标为 Beta。悬浮宠物的手动拖动、全屏互动和桌面转发的壁纸触点走独立输入路径。

同一专项在 `314cb0d` 上也有波动。单宠[首次通过](https://github.com/W-Boat/TouchCat/actions/runs/52445059797)，[复测](https://github.com/W-Boat/TouchCat/actions/runs/52445895208)漏跟上方按钮。多宠[首次](https://github.com/W-Boat/TouchCat/actions/runs/52445900877)和[复测](https://github.com/W-Boat/TouchCat/actions/runs/52446672053)均在系统选区扩大后未捕获毛线球。新版多宠结果仅代表本次通过。

实体机高刷新率、厂商后台限制和 8、24、72 小时运行尚未实测。照片工坊上轮 Chelsea 样例的侧脸有轻微横向拉伸，本轮没有重新验证该项。

## 1.0.0 · 早期四种模式跟随、照片工坊和穿戴

[构建 `9c90fbc`](https://github.com/W-Boat/TouchCat/actions/runs/52358074563)由 GitHub Actions 打包和签名。以下数据取自[签名日志](https://github.com/W-Boat/TouchCat/actions/runs/52358074563/job/161943655232)和[下载的安装包](https://github.com/W-Boat/TouchCat/actions/runs/52358074563/artifacts/18075093566)。

| 核验项 | 结果 |
| --- | --- |
| 应用 | `io.github.wboat.touchcat` · 1.0.0（10） · 15,111,888 字节。清单未申请网络权限 |
| APK SHA-256 | `91e7c7ef766091d14fd4b321df59dc8eba8a27d1890bd510d866d97b42133462`，与随包校验文件一致 |
| 证书 SHA-256 | `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa`，与 0.7.1 一致 |
| 资源 | ZIP 校验通过。arm64-v8a 和 x86_64 的 6 个原生库均满足 ZIP 和 ELF 的 16 KB 对齐。23 条 WAV 与仓库内容一致。离线工坊的 HTML、画布脚本及 8 份许可在统一换行符后与源码一致。 |
| 自动化 | [3 组原生测试和 19 项长测工具模拟用例](https://github.com/W-Boat/TouchCat/actions/runs/52358074563/job/161942619919)通过。[单测报告](https://github.com/W-Boat/TouchCat/actions/runs/52358074563/artifacts/18077101051)记录 110 项通过、0 失败、0 跳过。Lint 有 20 条警告、1 条提示，无错误。 |

### 四种模式的拖动与绘制

`28f0df3` 调整了连续拖动、触点投递、壁纸合成和玩具绘制。`9c90fbc` 进一步修正了高采样率下的绕圈识别。固定 64 个触点在 165 Hz 下无法完整保留每秒四圈所需的 1.55 圈。现按时间保留轨迹，只有绕圈判断限制采样间隔，移动与折返仍使用原始触点。半径 43 dp、每秒四圈的[回放](../native-tests/tests.cpp)在 30、45、60、90、120、144、165、240、360、480 Hz 均触发动作，手指移出后下一帧继续跟随。后三档用 120 Hz 显示节奏批量处理触点。

下表为同一台宿主机交替运行 `f629a84` 和 `9c90fbc` 五轮的结果。每轮每项 240 帧，取五轮各分位数的中位数。场地为 400 × 800 dp，按 3 倍像素密度配置，主宠和玩具的位图边长从 810 / 810 调至 720 / 360 像素。测量包括输入、原生动画和绘制，未计入 Android 系统派发和屏幕合成。距离指触点到宠物脚底锚点的距离，包含爪子与玩具间的预留空间。

| 场景 | 每帧中位耗时，毫秒 | P95 耗时，毫秒 | 距离中位数，dp | 距离超过 70 dp 且位置不变的帧数 |
| --- | ---: | ---: | ---: | ---: |
| 单宠拖动 · 120 Hz | 3.349 → 2.238 | 4.069 → 2.761 | 145.4 → 26.3 | 114 → 0 |
| 静置后拖动 · 60 Hz | 3.369 → 2.298 | 4.011 → 2.802 | 123.5 → 26.2 | 29 → 0 |
| 模拟跨应用定位和滚动 · 120 Hz | 2.553 → 1.895 | 3.161 → 2.330 | 114.6 → 26.3 | 0 → 0 |
| 主宠和两位伙伴 · 120 Hz | 6.921 → 5.730 | 7.830 → 6.844 | 145.4 → 26.3 | 114 → 0 |

五轮中有两轮多宠的 P95 超过 8.33 毫秒。真机持续高刷表现仍需测量。另以相同的 384 像素边长比较优化前后 18 种造型各 24 个动作，432 帧主宠像素和原 15 项帧数据一致。12 件玩具在 50%、100%、180% 三档缩放下共 1,467 个可见帧，四边均无不透明像素。

### Android 模拟器实测

`9c90fbc` 在三台模拟器上共执行 43 次设备用例，全部通过。每台覆盖预览、冷启动、基础权限各 1 项，声音 3 项、交互 5 项、壁纸 3 项。Android 15 另测 Shizuku 单项授权。

下表来自调试包的[设备测试](../app/src/androidTest/java/io/github/wboat/touchcat/TouchCatTest.kt)。每台机器测量 149 帧原生混合动作，主宠和玩具位图边长为 360 和 180 像素。窗口列记录在设置页拖动预览时的 `FrameMetrics.TOTAL_DURATION`。共享模拟器使用软件图形后端，窗口仍有慢帧。两种计时均不能代替真机触控延迟或持续帧率。PSS 是悬浮窗拖动后的一次进程内存快照。

| 系统与原始报告 | 通过次数 | 原生中位数 / P95（毫秒） | 普通窗口中位数 / P95（毫秒） | 省电窗口中位数 / P95（毫秒） | PSS（KiB） |
| --- | ---: | ---: | ---: | ---: | ---: |
| [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52358074563/artifacts/18078305310) | 14 | 1.540 / 1.819 | 82.302 / 102.832 | 87.905 / 111.121 | 137,336 |
| [Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52358074563/artifacts/18076282181) | 15 | 1.265 / 2.106 | 84.793 / 102.811 | 34.318 / 53.012 | 155,002 |
| [Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52358074563/artifacts/18075494040) | 14 | 1.571 / 2.352 | 103.491 / 134.131 | 85.304 / 119.612 | 139,256 |

实测包括启动和停止悬浮宠物、拖出原窗口、熄屏停止绘制、亮屏恢复、通知操作、伙伴接力以及壁纸尺寸与可见性变化。已复核 Android 9 通知召唤、Android 15 拖动前后和 Android 17 伙伴接力的截图。

`28f0df3` 的[三种系统测试](https://github.com/W-Boat/TouchCat/actions/runs/52355914877)也通过了 43 次设备用例。[签名包全屏和壁纸演练](https://github.com/W-Boat/TouchCat/actions/runs/52356573758/artifacts/18074559934)检查了触点、召唤、切换玩具、播放和旋转动作，随后裁剪花园图片并通过系统选择器应用壁纸。切回拖动悬浮模式后，桌面仍显示该壁纸。

### 跨应用跟随

`9c90fbc` 的[多宠演练](https://github.com/W-Boat/TouchCat/actions/runs/52358856830/artifacts/18078000325)通过。静止长按后，系统选区右缘从 390 移到 851 像素，毛线球中心从 393 移到 858 像素，释放后匹配像素归零。[单宠演练](https://github.com/W-Boat/TouchCat/actions/runs/52358847794/job/161945262501)也捕捉到首词处的毛线球，但一次连续滑动将选区扩到 851 像素后，四张截图均未出现毛线球，未通过。该次检查在滚动测试前终止。

使用同一签名包，[分步拖选脚本](../ci/follow.py)将系统选区手柄分五步向右拖动，抬手前开始采样。仅在系统选区未扩大时重试。判定仍要求选区右缘右移超过 150 像素，拖动前后均有超过 600 个像素匹配球色，球心右移超过 130 像素，释放后匹配数低于 400。

- [多宠分步拖选](https://github.com/W-Boat/TouchCat/actions/runs/52360181881/artifacts/18077252311)通过。选区右缘从 390 移到 851 像素，抬手前球心从 382 移到 611 像素。释放后匹配数为 194。该项验证移动方向和释放，没有验证球心与手柄重合。
- [单宠分步拖选首轮](https://github.com/W-Boat/TouchCat/actions/runs/52360175727/job/161949816752)的球心从 365 移到 856 像素，释放后匹配数为零。上滑和下滑结束时，宠物纵坐标分别为 279 和 1552 像素。完整流程未通过。点击上下按钮后，宠物分别停在 (830, 715) 和 (830, 716)。重启并开启诊断后，按钮有响应，三张截图均未出现上方目标标记。下载截图后用[原始坐标检查](../ci/follow-fixture/CheckMotion.java)复核，首次失败为上方按钮漏跟。时钟切换后 1.5 秒的截图仍在过渡，虚拟列表反向滚动也未到位。
- [单宠分步拖选复测](https://github.com/W-Boat/TouchCat/actions/runs/52360175727/job/161953958319)沿用原包和原判定。阅读器上下按钮、选区和双向滚动均通过。球心从 382 移到 612 像素，释放后匹配数为零。上滑与下滑结束时宠物纵坐标分别为 327 和 1608 像素。诊断窗口也标出了上方按钮中心 (820, 250)。

复测的完整流程仍未通过。云端与本地对[同一批截图](https://github.com/W-Boat/TouchCat/actions/runs/52360175727/artifacts/18078826161)执行原坐标检查，都在系统时钟标签处失败。逐项复核其余截图，时钟和秒表标签已选中，宠物仍在屏幕下方的 (318, 1684) 和 (153, 1652)。返回阅读器后点击下方按钮，宠物在 (601, 1429)，横向偏差超过容差。秒表启动键、勾选控件和虚拟列表双向滚动的坐标符合要求。两轮均保留为失败，跨应用跟随仍需在真机复核。这组签名包专项单独统计，不计入上方的 43 次调试包用例。

### 照片工坊和外观

`bef884f` 的[签名版演练](https://github.com/W-Boat/TouchCat/actions/runs/52345049538)重现了照片空白。七次截图的预览区灰度标准差均为零。`f629a84` 改为在原生图片上显示选区、调色结果和展开图，离线脚本负责处理照片。笔刷和双指操作按实际画面位置映射到照片坐标。

[修复后首次演练](https://github.com/W-Boat/TouchCat/actions/runs/52346447237/job/161902681983)、[四模式优化后复测](https://github.com/W-Boat/TouchCat/actions/runs/52356598206/job/161937570510)和[签名包 `9c90fbc` 复测](https://github.com/W-Boat/TouchCat/actions/runs/52360189046/job/161949865723)均通过。Android 15 模拟器通过系统文件选择器导入 Chelsea，选区、三档色阶和展开图的灰度标准差分别为 25.95、37.17、17.72。

对照[最终包截图](https://github.com/W-Boat/TouchCat/actions/runs/52360189046/artifacts/18077801513)和[像素断言](../ci/follow.py)，减选笔刷改变了可见蒙版，撤销并切回选区后，检查区域与导入时的平均灰度差为 0。调至三档色阶后，与调色前的平均灰度差为 5.31。旋转预览后应用贴图，选择「无预设」并重启应用，外观编辑器仍显示照片猫。侧脸可见轻微横向拉伸。

[穿戴与伙伴演练](https://github.com/W-Boat/TouchCat/actions/runs/52345049538/job/161897898594)验证了自绘预设的展开与收起、英雄穿搭、逐只送别伙伴和刷新率选项。宿主检查覆盖 8 个部位共 53 件穿戴和 12 种英雄能力。原有 18 套角色逐字段比对一致，新增 6 套使用独立战衣和能力编号。21 项来访测试涵盖逐只送别与自动邀请冷却。中英文分别通过 11 项角色与贴图测试，包括选择「无预设」后保留自定义照片、同一贴图去重、ZIP 跨目录导入和拒绝错误数据。宿主 C++ 测试另核对了贴图颜色、访客与第二引擎隔离、损坏回退和恢复内置毛色。

离线工坊的 HTML 内嵌三张[公开样例照片](https://github.com/Solstica/CatCursorNew/blob/6b128be449723220a96ed974f61ab233466b6254/examples/README.txt)，分别为 Karatas 的异瞳白猫（公有领域）、Stefan van der Walt 的 Chelsea（CC0）和 Dcoetzee 的虎斑幼猫（公有领域）。安装包未附上游预制的 `.cattex`。未连接实体设备，触屏手感、声音听感、厂商开机限制和 8、24、72 小时运行结果仍待验证。

### 较早版本

早期版本 `d577824` 的 [Android 七项任务](https://github.com/W-Boat/TouchCat/actions/runs/52312330220)通过。[签名包八项演练](https://github.com/W-Boat/TouchCat/actions/runs/52313858131)有六项通过，包括[从 0.7.1 升级和导入角色包](https://github.com/W-Boat/TouchCat/actions/runs/52313858131/artifacts/18057762448)。单宠和多宠两项在选词时未捕捉到毛线球。后续脚本增加了设置写入、阅读器焦点和页面显示的等待，连续采集七帧。最新复测见[跨应用跟随](#跨应用跟随)。

[前一轮七任务](https://github.com/W-Boat/TouchCat/actions/runs/52308728976)和[签名版图鉴](https://github.com/W-Boat/TouchCat/actions/runs/52309438380)通过。[壁纸演练](https://github.com/W-Boat/TouchCat/actions/runs/52309427277)在点应用后立即强停，未找到已保存场景。[升级演练](https://github.com/W-Boat/TouchCat/actions/runs/52309450809)在取消导入时仍停留在系统选择器。脚本改为先确认界面已切换，再强停或返回，保留原断言。早期通过记录按提交分别列出。

## 1.0.0 · 动物接力、角色库和互动玩具

[集成构建](https://github.com/W-Boat/TouchCat/actions/runs/52291345000)对应提交 `56b912c`。GitHub Actions 已通过 Clang 原生回归、88 项 JVM 测试、Lint 及调试包构建。三种系统合计 40 次设备用例执行通过，分别为 Android 9 的 13 项、Android 15 的 14 项、Android 17 的 13 项。三张接力截图都能看到赤狐与灰兔，第二位伙伴分别是金丝熊、小熊、金毛。调试包供测试使用，正式签名验收单列。

### 签名包校验

| 核验项 | 结果 |
| --- | --- |
| 构建来源 | [主线 `32115e1`](https://github.com/W-Boat/TouchCat/actions/runs/52294246978) · [Actions 签名产物](https://github.com/W-Boat/TouchCat/actions/runs/52294246978/artifacts/18049622192) |
| 应用标识 | `io.github.wboat.touchcat` · 1.0.0（10） · 14,079,267 字节 |
| 安装包 SHA-256 | `e5af02ae6c80bf7a51be0003aff2c72faaddb16a0ab5f54cb2cd2c8d6e99631a` |
| 证书 SHA-256 | `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa`，与 0.7.1 一致 |
| 原生库与资源 | arm64-v8a、x86_64 共 6 个原生库，均满足 16 KB ZIP 和 ELF 对齐。23 条 WAV 和 5 份许可逐一对照仓库内容通过。 |

### 主线回归

主线共 7 个任务通过。首次获取依赖时 Maven Central 返回 HTTP 429，[单元测试和 Lint 重跑](https://github.com/W-Boat/TouchCat/actions/runs/52294246978/job/161732338009)通过。[报告](https://github.com/W-Boat/TouchCat/actions/runs/52294246978/artifacts/18051051822)记录 88 项单元测试、0 失败、0 跳过，Lint 0 错误、16 条警告。

主线 `32115e1` 的模拟器也完成 40 次设备用例，新增通知召唤检查。下表为每台机器的一次短测，原生帧与 Android 窗口统计口径不同。共享云端模拟器使用软件绘制，窗口耗时不可换算成实机触控延迟。PSS 为运行中单次进程内存快照，无法判断长期趋势。

| 系统 | 设备用例 | 原生帧中位数 / P95（毫秒） | 非节电窗口帧中位数 / P95（毫秒） | 悬浮测试 PSS（KiB） |
| --- | ---: | ---: | ---: | ---: |
| [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52294246978/artifacts/18050327807) | 13 | 2.18 / 2.99 | 116.06 / 155.10 | 148,112 |
| [Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52294246978/artifacts/18048858663) | 14 | 1.74 / 2.68 | 107.21 / 133.74 | 157,923 |
| [Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52294246978/artifacts/18050365993) | 13 | 2.00 / 7.86 | 123.62 / 151.86 | 144,832 |

原生检查包括 18 种造型、24 个动作和 8 个方向各抽取一帧，逐件穿戴 29 件配饰，比较 6 种特效和减闪输出。玩具在 30、60、120 Hz 回放，修复泡泡消失早于扑抓的问题。声音脚本逐字节核对 23 条 WAV。上述检查不评价听感或实体设备的触控延迟。

### Android 15 签名包操作记录

旧偏好测试按 0.7.1 的存储键名构造样本，经 AndroidX Preferences 读写。[签名包覆盖安装](https://github.com/W-Boat/TouchCat/actions/runs/52294859545/job/161727096617)从已发布的 0.7.1 选择橘猫，再安装 1.0.0，保留橘猫设置和悬浮窗授权。

[系统文件选择器实测](https://github.com/W-Boat/TouchCat/actions/runs/52296212750/artifacts/18049208992)先取消导入，确认原角色仍可管理。随后导入 12 套预设，应用并收藏「夜航」，重新导出。比较格式标识、角色数组全部字段及收藏列表，均符合预期。重新打开编辑器时模拟器断线，本轮未验证重启后收藏。

[跨应用实测](https://github.com/W-Boat/TouchCat/actions/runs/52296212750/artifacts/18048974675)设为手动召唤，避免其他动物影响三花猫的橙色像素定位。原生选区右缘由 x=390 移到 611，毛线球中心由 x=431 移到 613，释放后金色像素由 4,151 降至 0。上下滚动结束时三花猫中心分别为 y=202 和 1,685。预览大小从 100% 调至 142%，透明度从 100% 调至 66%。返回关联应用列表后，跟随方式一行被顶栏遮住，流程在进入全屏前中断。下载原始截图后单独运行 [CheckMotion](../ci/follow-fixture/CheckMotion.java)，全部位置断言通过。自动来访开启时首次采样未捕捉到毛线球，仍需单独确认。

### 验证边界

[长测采集器](../tools/soak/README.md)通过 18 项离线测试。当前未连接实体设备，未取得 8、24、72 小时观测记录，无法据此判断厂商后台保活、发热、耗电或实际续航。

## 0.7.1 · 壁纸保留、遮挡绘制和跨应用跟随 Beta

[源码 e493c6d](https://github.com/W-Boat/TouchCat/commit/e493c6dc09d38a2ba64dbaef0a3403fc219cff0b) 由 [GitHub Actions](https://github.com/W-Boat/TouchCat/actions/runs/52244283602) 构建。[正式版 APK](https://github.com/W-Boat/TouchCat/releases/download/v0.7.1/TouchCat.apk) 与[签名构建产物](https://github.com/W-Boat/TouchCat/actions/runs/52244283602/artifacts/18029372674)中的 APK 均为 13,533,516 字节。包名 `io.github.wboat.touchcat`，版本号 9，最低 API 26，目标 API 37，支持 `arm64-v8a` 和 `x86_64`。

| 校验项 | SHA-256 |
| --- | --- |
| APK | `382b57d89565e59cf08aa104b1a5e00b66d9c10da0e890b838c32e324e48f6ff` |
| 签名证书 | `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa` |

已复核 v2 和 v3 签名、两个架构的六个原生库、ZIP 和 ELF 的 16 KB 对齐，以及四份许可。七段 WAV 和两张场景 WebP 的内容摘要与源文件一致，清单未申请网络权限。

### 自动检查

[47 项 JVM 测试](https://github.com/W-Boat/TouchCat/actions/runs/52244283602/job/161560620223)全部通过，0 项跳过。覆盖四种模式下的壁纸设置、遮挡、预览、熄屏和无有效画面尺寸的情况。Lint 有 0 个错误和 13 条警告。[原生动画测试](https://github.com/W-Boat/TouchCat/actions/runs/52244283602/job/161560619822)通过。

| 模拟器 | 设备测试通过次数 | 截图核对 |
| --- | ---: | --- |
| [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52244283602/job/161561862734) | 11 | 圆形启动图标、10 种猫、3 个新动作、3 张壁纸帧 |
| [Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52244283602/job/161561862733) | 12 | 方圆形启动图标、10 种猫、3 个新动作、3 张壁纸帧 |
| [Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52244283602/job/161561862789) | 11 | 方圆形启动图标、10 种猫、3 个新动作、3 张壁纸帧 |

设备测试使用调试包。每套系统都通过 [PixelCopy 实测](../app/src/androidTest/java/io/github/wboat/touchcat/WallpaperRenderTest.kt)，用不透明视图挡住 480 × 720 的绘图表面，开启持续绘制后连续读到两张不同的猫咪画面。模拟熄屏后再恢复，跟随模式从全屏改为跨应用，壁纸仍按自身 100% 不透明度绘制。另测了强制停止后持久化的开关。这些检查不测量真机功耗，也不能保证厂商回收壁纸表面后还能继续绘制。

三套系统的[音效测试](../app/src/androidTest/java/io/github/wboat/touchcat/sound/CatSoundsTest.kt)以 45% 增益启动七种声音，并以 62% 增益试听三种猫叫和即时重播。检查了 SoundPool 返回的播放流及回调，未采集扬声器或蓝牙输出。

### 签名包实测

[首次操作](https://github.com/W-Boat/TouchCat/actions/runs/52244757586/job/161562159996)中，上下两个按钮都能跟随。长按首词后，系统选区右边缘已到横坐标 390，连续四张截图都没有出现毛线球，猫仍停在前一个按钮附近。跨应用跟随保留 Beta 标注。

同一签名包在另一台 Android 15 模拟器上[完成全部交互检查](https://github.com/W-Boat/TouchCat/actions/runs/52245882101/job/161565725389)。两次使用相同的[测试脚本](https://github.com/W-Boat/TouchCat/blob/9f442e9375974ee4aa11217622bd798e2c8d8102/ci/follow.py)，分辨率均为 1080 × 2160、360 dpi。[截图和录屏归档](https://github.com/W-Boat/TouchCat/actions/runs/52245882101/artifacts/18030651665)需要登录 GitHub 下载。

| 操作 | 观察结果 |
| --- | --- |
| 系统壁纸 | 通过系统文件选择器导入花园截图，裁切后点「设置动态壁纸」，在系统选择器中选「主屏幕」。切换到「拖动悬浮猫」再返回桌面，系统仍报告 TouchCat 壁纸组件，两次截图的相同区域分别有 518,122 和 518,473 个符合草坪颜色的像素 |
| 遮挡设置 | 开启「遮挡时持续绘制」并截图，随后再次操作关闭。遮挡期间的帧变化由上面的设备测试单独验证 |
| 预览及光标 | 猫咪大小从 100% 调至 142%，不透明度从 100% 调至 64%，切换到耄耋。全屏点击 (412, 720)，箭头深色区域的左上角为 (413, 722)，外圈为白色描边 |
| 阅读器选区 | 选区右边缘横坐标从 390 移到 611，毛线球金色区域中心从 385 移到 613，释放后球消失 |
| 控件与滚动 | 时钟、秒表和启动键跟随通过。右侧虚拟列表向上、向下滚动后，猫身橙色区域的中心分别位于 (830, 818) 和 (839, 1496) |

位置统计只用于确认这一组控件的响应方向。选区末端和毛线球相隔几个像素，不能据此推断全局触点误差。

三段录屏共 652 帧，已逐帧解码核对。跨应用跟随 213 帧，全屏逗猫 281 帧，调试标记 158 帧。模拟器使用英文界面，[0.7.1 首页](https://github.com/W-Boat/TouchCat/blob/v0.7.1/README.md#安装与试玩)的三张截图均来自这次签名包复测。

## 0.7.0 · 操作光标、预览调节、音效与闲时动作

[源码 b7fb59d](https://github.com/W-Boat/TouchCat/commit/b7fb59d6f849eb58d374e9c4f0c03f7b314554e3) 在 [GitHub Actions](https://github.com/W-Boat/TouchCat/actions/runs/52236348618) 构建。[固定签名包](https://github.com/W-Boat/TouchCat/actions/runs/52236348618/artifacts/18025133788)内的 APK 为 13,528,916 字节，包名 `io.github.wboat.touchcat`，版本号 8，最低 API 26，目标 API 37。已核对 v2 与 v3 签名、两个架构的六个原生库的 ZIP 与 ELF 16 KB 对齐、四份许可、两张 WebP 和七段 WAV。清单未申请网络权限。

| 校验项 | SHA-256 |
| --- | --- |
| 安装包 | `f04182140560f62edb2bf1c273edd9d9aa74d4ee416bae69609fe205362db9fe` |
| 签名证书 | `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa` |

### 自动检查

- [45 项 JVM 测试](https://github.com/W-Boat/TouchCat/actions/runs/52236348618/job/161535427087)全部通过，0 项跳过。Lint 有 0 个错误、13 条警告，涉及平台属性、资源访问、视图构造、点击无障碍、KTX 建议与共享声音对象的静态引用。声音对象只保存应用上下文，最后一个使用者关闭时会清空引用并释放音频池。
- [原生引擎测试](https://github.com/W-Boat/TouchCat/actions/runs/52236348618/job/161535427110)覆盖 24 段姿态、连续五个休息周期、休息结束后入睡、点击中断、关闭闲时玩耍、弹力棒形变和直杆棒保持笔直。独立桌面测试另按 10 种花色、24 个动作、4 个角度渲染 960 帧，在 43% 进度检查动作编号、非空边界、预乘透明度和暂停定位时无声。
- 调试包在 [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52236348618/job/161536418918)、[Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52236348618/job/161536418870)、[Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52236348618/job/161536418937) 模拟器上分别通过 9、10、9 项，共 28 次。每种系统都导出了 10 种不同造型和 3 个不同的新动作姿态。强制停止后重新启动，核对光标开关、四种模式各自的不透明度及既有选项。Root 和 Shizuku 用例只检查已有的权限操作，没有验证跨应用原始输入读取。
- 音效测试使用 45% 增益解码并启动七种声音，要求每段都获得有效的 SoundPool 流编号。再通过 `CatSounds.preview()` 以 62% 增益试听普通猫、耄耋和熊喵喵，立即重复一次熊喵喵，逐次检查播放成功回调。另测异步加载期间切换静音、解码失败重试、主动试听优先级及超时。未采集真机扬声器或蓝牙输出。

### 固定签名包的实测

在 Android 15 模拟器上安装上面的签名 APK，以 1080 × 2160、360 dpi 运行。无障碍跟随期间仅用系统输入、截图和录屏，不调用会中断服务的控件树检查。下表中的猫位置取自三花身上的橙色像素，用来判断追逐方向。光标尖端和猫的身体不重合。

[首轮完整交互](https://github.com/W-Boat/TouchCat/actions/runs/52237576802/job/161539353661)完成了场景操作和录屏，事后图像检查发现一处漏跟。点击系统时钟页签 1.5 秒后猫还留在 (320, 1623)，后续秒表和启动按钮正常。首轮的预览和全屏操作可查阅[原始截图与录屏](https://github.com/W-Boat/TouchCat/actions/runs/52237576802/artifacts/18027471244)。

| 操作 | 观察结果 |
| --- | --- |
| 顶部预览 | 拖动大小滑杆，读数从 100% 变为 134%。切到不透明度，拖动后从 100% 变为 65%。收起后用左下角菜单选择耄耋 |
| 全屏点按 | 扬声器在「开启」与「静音」间切换。点按 (412, 720)，在落点附近检出 913 个深色像素和 494 个白色像素 |
| 选字与拖动 | 选区右端从横坐标 390 移到 851，毛球的横坐标从 385 移到 864，释放后不再显示 |
| 列表滑动 | 猫的纵坐标依次为 1519、921、112、966、1539。上下两次滑动都在抬手前看到移动 |

系统白点、控件中心与推算点的区别见[跨应用跟手评估](global-input.md#光标和系统触点)。模拟器仅覆盖所测应用与设备配置。真实手机的桌面转发、厂商省电机制、触点延迟和扬声器响度仍需实机验证。

## 0.6.0 · 造型、动作、场景和跨应用调试

[源码 8f4d564](https://github.com/W-Boat/TouchCat/commit/8f4d56469c413a4868f59eb19164f1a7aa8b76f4) 由 [GitHub Actions](https://github.com/W-Boat/TouchCat/actions/runs/52211119833) 构建。[固定签名包](https://github.com/W-Boat/TouchCat/actions/runs/52211119833/artifacts/18016985842)解压后为 13,496,148 字节，包名 `io.github.wboat.touchcat`，版本号 7，支持 `arm64-v8a` 和 `x86_64`。已验证 APK v2 和 v3 签名、原生库 16 KB 对齐、四份许可和无网络权限。两张新增 WebP 与七段 WAV 的内容摘要均与源码相同。

| 校验项 | SHA-256 |
| --- | --- |
| 安装包 | `88c69c61ac2d257c00619c5caebc6a46b49e8bccee6c8bd921ad59564c636b16` |
| 签名证书 | `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa` |

### 验证范围

[39 项 JVM 测试](https://github.com/W-Boat/TouchCat/actions/runs/52211119833/job/161455041091)全部通过，无跳过项。Android Lint 为 0 个错误、11 条警告，涉及平台属性兼容性、图片接口、资源读取、自定义视图构造和全屏场地的无障碍点击入口等。调试包在 [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52211119833/job/161455943532)、[Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52211119833/job/161455943423)、[Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52211119833/job/161455943425) 模拟器上分别通过 7、8、7 项，共 22 次。Android 17 另测执行身份，普通 shell 的三项操作均被拒绝，uid 0 均成功。

- 原生绘制按 10 只猫、21 个动作和 4 个方向抽样 840 帧，检查非空像素和预乘透明度。原有四种花色与基线逐组比对。耄耋与熊喵喵的动作播放器另测 8 个方向、暂停定位、缩放与声音触发。日常动作的开关与手动预览分开测试。
- 三种系统均导出 10 张内容不同、背景透明的猫图。动作预览分别设置为 146.5% 和 132.25%，检查暂停、旋转、恢复 100% 与重启后的设置。悬浮服务另测熄屏停绘以及从通知暂停、继续和停止。
- 七段合成拟音按单声道 24 kHz、16 位 PCM 输出。测试在每个模拟器上等待 Android SoundPool 解码，逐段以零增益启动播放并检查流编号。该检查不评价扬声器听感。音频可用 `python tools/cat_sounds.py --check` 逐字节复核。
- 签名版通过独立阅读器验证外部点击、真实选区拖动、滚动与应用切换。两个附加控件分别只发勾选变化、只发可见索引变化。测试同时检查独立调试窗、控件位置的绿色像素和系统触摸探索开关。测试应用的截图和录屏由模拟器外的脚本采集，正式应用未加入测试接口或事件日志。

### 签名包实测

[完整交互测试](https://github.com/W-Boat/TouchCat/actions/runs/52211641267/job/161456724755)在 Android 15 模拟器上通过。下载的是上面的同一份签名包。以下坐标来自 1080 × 2160 截图，猫和毛球的位置根据颜色区域估算。调试窗报告的目标位置与运动中猫的位置可能不同。

| 操作 | 观察结果 |
| --- | --- |
| 阅读器上下按钮 | 原按钮响应，猫从 (878, 190) 移到 (296, 1521) |
| 拖动原生选区 | 高亮右端从 390 移至 611，毛球横坐标从 384 移至 614，随后消失 |
| 先上滑再下滑 | 猫的纵坐标依次为 1521 → 835 → 101 → 1058 → 1720。两次滑动结束前都检测到了移动 |
| 系统时钟 | 时钟、秒表、启动键的猫位置分别为 (355, 149)、(810, 157)、(564, 1842) |
| 仅报勾选和可见行号 | 勾选后猫移至 (794, 942)。可见行从 3 至 8 变为 7 至 12 再还原，猫的纵坐标先到 373 再回到 1023 |
| 独立调试窗 | 点击框标出控件中心 (820, 250)，选字标出字符 (382, 576)，滚动显示纵向位移 456 和黄色估算点 (382, 160)。这三张截图的猫咪帧率分别为 11、14、6 FPS |
| 全屏互动 | 在锦鲤池切换耄耋和熊喵喵，轮播、暂停、旋转 45 度，切换日光猫屋与花园，再触碰场地接手。实测图可见耄耋露齿和熊喵喵吐舌 |

[截图和录屏](https://github.com/W-Boat/TouchCat/actions/runs/52211641267/artifacts/18017435930)包含 720 × 1440 的全屏动作、调试、跨应用跟随三段录像，分别逐帧解码 185、87、123 帧。录屏有额外负载，帧率较低。黄色滚动标记请看 `debug-scroll.png` 静帧。

### 修复过程和适用边界

[首轮全屏测试](https://github.com/W-Boat/TouchCat/actions/runs/52202960086)中，点击花色后选项没有展开，原因是全屏页缺少 Miuix 的弹出层容器。[补上容器后的录屏](https://github.com/W-Boat/TouchCat/actions/runs/52206864263/artifacts/18014214678)已覆盖两只新猫、轮播、暂停、转向、三张场景与手动接管。该轮有一次选区采样未见毛球，首张截图的传输和处理用时 1.53 秒。另一次点击系统时钟的第一个目标时，猫偏到了相邻标签。后续保留原位置和像素要求，在设备端为同一次选字连续采样四帧，先取原始帧再传输，并收紧已选标签的延迟整页位移判断。

未在实体手机上测量帧率、延迟或耗电。系统限制悬浮窗、应用不报告控件或选区、通知乱序或延迟过长时，仍可能没有响应或偏离目标。调试标记能帮助区分控件位置、估算位置和没有坐标的反馈。开启调试会分配两扇穿透窗的不透明度，在浅色背景上猫会变淡。

## 0.5.0 · 选区、翻滚和最近任务

[提交 57e8d82](https://github.com/W-Boat/TouchCat/commit/57e8d827d7238e402c808946695b5ef1050d4220) 的[安装包](https://github.com/W-Boat/TouchCat/actions/runs/52172574152/artifacts/18001506558)为 11,595,040 字节，版本号 6。已核对固定签名、两种 CPU 架构和四份许可。APK 的 SHA-256 如下。

```text
e97c91682fe76fa23daff9a076fd826ed5273f7e034529ac414d0ce4f3092894  TouchCat.apk
```

[原生动画回归](https://github.com/W-Boat/TouchCat/actions/runs/52174838998/job/161338264404)覆盖休眠后的远距离点击、双向翻滚、点击后接滚动和静止放球。[13 项 JVM 单测](https://github.com/W-Boat/TouchCat/actions/runs/52174838998/job/161338264661)全部通过，包括标签翻页的最后一帧和点击后立即纵向滚动。Lint 报告 0 个错误和 13 条警告，包括资源配置变更、旧系统属性和自定义视图的无障碍提示。

调试包在 [Android 9](https://github.com/W-Boat/TouchCat/actions/runs/52174838998/job/161339022032)、[Android 15](https://github.com/W-Boat/TouchCat/actions/runs/52174838998/job/161339022024) 和 [Android 17](https://github.com/W-Boat/TouchCat/actions/runs/52174838998/job/161339022022) 模拟器上分别通过 6、7、6 项设备测试。此前 Android 17 两次未找到「开源许可」。测试改为先确认「关于 TouchCat」一行已停稳且在导航栏上方，再点击并保存跳转前后的截图。

从签名版到[完整测试通过的提交](https://github.com/W-Boat/TouchCat/compare/57e8d82...44f30f7)只修改了测试。逐项比较两份 APK 的 145 个文件，只有版本控制记录和三份签名相关文件不同。应用代码、资源、清单和两种架构的原生库逐字节相同。上方下载链接对应下方跟随实测所用的原包。

[签名版交互实测](https://github.com/W-Boat/TouchCat/actions/runs/52173949026/job/161335369448)运行在 Android 15 的 1080 × 2160 模拟器上。独立阅读器使用系统按钮、可选中文字和滚动列表，屏蔽文本控件的长按通知，以便单独验证选区事件。跨应用测试期间关闭触摸探索，不使用会临时暂停无障碍服务的界面树转储。下表按截图中三花斑块和毛球的颜色估计位置，单位为像素。坐标只用于比较动画位移，不能当作指尖坐标。

| 操作 | 实测结果 |
| --- | --- |
| 点击阅读器上方和下方的按钮 | 猫从 (890, 182) 移到 (288, 1514) |
| 从 Winter 拖选到 Winter morning | 高亮右端从 390 移到 611，毛球横坐标从 385 移到 613，停下后毛球消失 |
| 向上滑，再向下滑 | 猫的纵坐标依次为 1514 → 858 → 101 → 1089 → 1741。两次中途截图均在手势结束前完成 |
| 点击系统时钟、秒表和启动键 | 猫依次移到 (354, 140)、(789, 148) 和 (562, 1841) |
| 进入系统设置，再切回阅读器 | 系统设置列表没有显示悬浮猫。切回阅读器后首次点击下方按钮，猫移到 (299, 1522) |

同一签名包在[较早一轮测试](https://github.com/W-Boat/TouchCat/actions/runs/52172889132)中出现过首次选字截图未见毛球、系统时钟第一个标签落点偏左的情况。复测在一次选字操作后短时间连续采样，保留原来的位置和像素数量要求。最后一轮全部通过，其他设备的事件时序仍可能影响结果。

设置页的隐藏开关使任务标志从 `0x10000000` 变为 `0x10800000`，重新打开并关闭开关后恢复。全屏页已操作选球、拖动、自动逗猫、触摸接手与退出。裁切页使用模拟器内的测试图片，验证了重置、应用和返回，未替换系统壁纸。真机厂商的最近任务界面、后台限制和不公开控件信息的应用需要另行验证。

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
