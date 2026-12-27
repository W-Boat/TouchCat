# TouchCat

在 Android 上逗一只会追着手指跑的猫。TouchCat 移植了 [CatCursor Native](https://github.com/Nemo-TuTu/CatCursor-Native/tree/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af) 的 C++ 动画与绘制引擎，设置界面使用 [Miuix](https://github.com/compose-miuix-ui/miuix/tree/v0.9.4)。

## 试用

**[下载 0.4.1 固定签名版](https://github.com/W-Boat/TouchCat/actions/runs/52155199595/artifacts/17994780441)** · [构建和签名记录](https://github.com/W-Boat/TouchCat/actions/runs/52155199595) · [Android 15 跟随截图](https://github.com/W-Boat/TouchCat/actions/runs/52155417549) · [旧版验证记录](docs/validation.md)

支持 Android 8.0 及以上的 64 位 ARM 手机和 x86_64 模拟器。登录 GitHub，在[主分支构建记录](https://github.com/W-Boat/TouchCat/actions/workflows/android.yml)下载名称以 `TouchCat-` 开头的成品包。解压后安装 `TouchCat.apk`。从 0.4.0 起主分支发布包使用固定签名。旧调试版与发布版签名不同，首次迁移需卸载旧版，设置和授权将清空。此后可使用同签名的更高版本覆盖安装。

打开应用即可在预览区试玩，无需特殊权限。切换黑猫、橘猫、三花、简州和三档大小，选择弹性逗猫棒、静态逗猫棒或小红点。

| 手势 | 动作 |
| --- | --- |
| 轻点或快速三连点 | 拍爪，开启趣味动作后可触发喵叫气泡 |
| 滑动 | 追着玩具跑，快速转圈或折返会晕头转向 |
| 长按后拖动 | 推毛线球，松手后球会继续滚动 |
| 停下来 | 坐好、舔爪、打盹 |

## 跟随方式

在设置页选择「跟随方式」。切换模式会停止上一个悬浮会话。普通模式跟随系统显示节奏，仅省电模式保留每秒 30 帧的上限。实际刷新率由设备、系统策略和渲染负载决定。拖动悬浮猫和跨应用跟随分别保存「猫咪不透明度」，范围为 10% 到 100%。触摸穿透时系统仍会限制整个窗口的最高不透明度。

| 模式 | 如何使用 |
| --- | --- |
| 跨应用跟随 | Android 9 及以上。打开系统无障碍服务「TouchCat 跨应用跟随」，返回后开启「悬浮猫」。默认追向可用的控件中心，长按可触发毛线球。趣味动作开启时，应用上报进度条事件可触发等待动画 |
| 桌面动态壁纸 | 选择图片或视频后点「裁切壁纸」，双指缩放、拖动取景，点「应用」保存。视频以静帧预览、静音循环播放。首次使用还需点「设置动态壁纸」并在系统预览中确认。部分桌面只转发翻页偏移 |
| 全屏逗猫 | 在日光房中按下或拖动。可切换玩具，使用关闭键或系统返回键退出 |
| 拖动悬浮猫 | 开启悬浮后从猫身上拖动，窗口外的操作交给下层应用 |

跨应用悬浮猫在 TouchCat 内默认跟随真实触点。打开「在本页测试跨应用跟随」后，直接坐标输入会关闭。此时可点击开关或滚动，观察其他应用也能提供的事件如何驱动猫。外部应用只提供可访问的控件位置，空白处、自绘游戏或未上报事件的界面可能无响应。0.4.1 已移除会影响手势的触摸探索模式。

在「联动应用」中按名称或包名搜索，可多选、全选或全不选。全不选会停止订阅外部应用，仍可在 TouchCat 内测试。关于页提供当前版本、项目主页和开源许可。

无障碍服务会请求访问窗口和控件信息，用于识别前台窗口、控件边界及状态。应用不读取文本、注入手势、保存或上传交互事件。停止悬浮后取消订阅。系统文件选择器只授予所选壁纸的读取权限，文件被移动、删除或权限失效时请重新选择。Root 和 Shizuku 不会开启无障碍服务。

## 在其他应用上方玩

打开「悬浮猫」，在系统设置里找到 TouchCat 并允许在其他应用上层显示，返回 TouchCat 后再回到桌面。拖动模式下，手指移出猫窗后仍可继续逗猫，返回设置会暂时收起悬浮猫，离开时恢复。可在通知中停止，或回到设置关闭开关。

- Android 13 及以上若拒绝通知权限，通知栏里可能看不到停止按钮，仍可从设置关闭。
- 系统和部分应用可能禁止悬浮显示。厂商后台限制也可能停止服务，重新打开应用后可手动开启。进程被终止或手机重启后不会自动启动。
- 应用不申请网络权限。只有跨应用跟随需要用户启用无障碍服务。关于精确指尖跟踪的限制见[跨应用跟手评估](docs/global-input.md)。

## 权限管理

从「悬浮猫」下方打开「权限管理」。如果只想显示猫，直接在「系统设置」中打开悬浮窗即可。Android 13 及以上如需从通知栏停止，再开启通知。授权本身不会启动悬浮猫。

| 入口 | 适用条件 | 操作 |
| --- | --- | --- |
| Root | 设备已有可供应用调用的 `su` 和授权管理器 | 选择「仅验证授权」检查 UID 0，或选择一项权限并确认。每次操作单独调用，执行后退出 |
| Shizuku | 已启动 [Shizuku 13 或更高版本](https://shizuku.rikka.app/zh-hans/guide/setup/) | 选择一项操作，在 Shizuku 中确认 TouchCat 的请求。支持识别 ADB 和 Root 两种服务身份 |
| 系统设置 | 不要求 Root 或 Shizuku | 分别检查、开启或撤销悬浮窗与通知权限。Android 12 及以下通过系统页管理通知 |

两种快捷方式都会申请高权限，管理器可能记住选择。TouchCat 只对当前用户下的自身应用执行所选操作，并通过系统重新检查是否生效。身份验证不会修改悬浮窗或通知设置。拒绝、超时或服务离线时仍可以使用系统设置，应用不会自行切换到另一种提权方式。

如需停止授权，请在 Root 管理器或 Shizuku 里撤销 TouchCat 的访问。**撤销快捷授权不会自动撤销之前已生效的 Android 权限**，可在「权限管理 → 系统设置」分别关闭。撤销悬浮窗会停止悬浮猫。

<img src="docs/images/root-options.png" width="260" alt="TouchCat 的 Root 操作选择框"> <img src="docs/images/shizuku-allowed.png" width="260" alt="使用 Shizuku 后，系统确认悬浮窗和通知均已允许">

## 工程与验证

APK 只由 [GitHub Actions](.github/workflows/android.yml) 构建。主分支单独在 `touchcat-distribution` 环境签名，发布前比对证书 SHA-256。证书指纹为 `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa`。带 `[apk only]` 的推送只打包和核对签名。常规构建另含测试和 Lint，调试测试包无法覆盖安装到发布版。历史数据见[验证记录](docs/validation.md)。

原版的姿态、动作、骨骼、毛线球和光栅化代码保留在 [catcursor](app/src/main/cpp/catcursor)。移植改动包括 Clang 兼容性、透明像素转换、移动端边界与玩具交互。Kotlin 负责触摸、渲染调度、前台服务和设置。详见[初始移植方案](docs/android-port-plan.md)。

## 开源声明

应用内「开源许可」包含 [CatCursor Native](app/src/main/assets/licenses/CatCursor-Native.txt)、[CatCursor](app/src/main/assets/licenses/CatCursor.txt)、[Shizuku API](app/src/main/assets/licenses/Shizuku-API.txt) 的 MIT 许可和 [Miuix](app/src/main/assets/licenses/Miuix.txt) 的 Apache 2.0 许可。
