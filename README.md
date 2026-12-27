# TouchCat

在 Android 上逗一只会追着手指跑的猫。TouchCat 移植了 [CatCursor Native](https://github.com/Nemo-TuTu/CatCursor-Native/tree/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af) 的 C++ 动画与绘制引擎，设置界面使用 [Miuix](https://github.com/compose-miuix-ui/miuix/tree/v0.9.4)。

## 试用

**[下载 0.1.0 调试版](https://github.com/W-Boat/TouchCat/actions/runs/52123699877/artifacts/17981233283)** · [构建和测试结果](https://github.com/W-Boat/TouchCat/actions/runs/52123699877) · [校验值与真机待测项](docs/validation.md)

支持 Android 8.0 及以上的 64 位 ARM 手机和 x86_64 模拟器。登录 GitHub，打开 [Android 构建记录](https://github.com/W-Boat/TouchCat/actions/workflows/android.yml)，选择通过的运行，从 Artifacts 下载名称以 `TouchCat-` 开头的压缩包。解压后安装其中的调试版 APK。不同运行的调试签名可能不同，遇到签名冲突需先卸载旧测试版，卸载会清空设置。

打开应用即可在预览区试玩，无需特殊权限。切换黑猫、橘猫、三花、简州和三档大小，选择弹性逗猫棒、静态逗猫棒或小红点。

| 手势 | 动作 |
| --- | --- |
| 轻点或快速三连点 | 拍爪，开启趣味动作后可触发喵叫气泡 |
| 滑动 | 追着玩具跑，快速转圈或折返会晕头转向 |
| 长按后拖动 | 推毛线球，松手后球会继续滚动 |
| 停下来 | 坐好、舔爪、打盹 |

## 在其他应用上方玩

打开「悬浮猫」，在系统设置里找到 TouchCat 并允许在其他应用上层显示，返回 TouchCat 后再回到桌面。**从猫身上开始拖动**，手指移出猫窗后仍可继续逗猫。小窗外起手的滑动由下方应用处理。小窗会贴合猫的轮廓调整大小，四角留有少量透明触摸区。返回设置会暂时收起悬浮猫，离开时恢复。可在通知中停止，或回到设置关闭开关。

- Android 13 及以上若拒绝通知权限，通知栏里可能看不到停止按钮，仍可从设置关闭。
- 系统和部分应用可能禁止悬浮显示。厂商后台限制也可能停止服务，重新打开应用后可手动开启。进程被终止或手机重启后不会自动启动。
- 普通版不申请网络、无障碍、Root 或 Shizuku 权限。只处理预览和猫窗收到的手势，触摸轨迹不落盘。三种增强路线的边界见[跨应用跟手评估](docs/global-input.md)。

## 工程与验证

APK 只由 [GitHub Actions](.github/workflows/android.yml) 构建。推送主分支的代码或手动运行 Android 工作流，分别执行桌面 C++ 测试、Android 单测与 Lint、APK 构建及原生库 16 KB 对齐检查。设备测试安装同一次构建的应用与测试包，报告和截图随运行上传。已测机型、性能记录及 HyperOS 待测项见[验证记录](docs/validation.md)。

原版的姿态、动作、骨骼、毛线球和光栅化代码保留在 [catcursor](app/src/main/cpp/catcursor)。移植改动包括 Clang 兼容性、透明像素转换、移动端边界与玩具交互。Kotlin 负责触摸、渲染调度、前台服务和设置。详见[初始移植方案](docs/android-port-plan.md)。

## 开源声明

应用内「开源许可」包含 [CatCursor Native](app/src/main/assets/licenses/CatCursor-Native.txt)、[CatCursor](app/src/main/assets/licenses/CatCursor.txt) 的 MIT 许可和 [Miuix](app/src/main/assets/licenses/Miuix.txt) 的 Apache 2.0 许可。
