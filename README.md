<p align="center">
  <img src="docs/images/touchcat-cover.jpg" width="100%" alt="BoatyLab 的 TouchCat · 在 Android 桌面养一只猫。月夜池畔，三花打盹，烟灰猫抬爪，熊喵喵看着光标，橘猫拨弄毛线球。">
</p>
<p align="center">
  <strong><a href="https://github.com/W-Boat/TouchCat/releases/latest/download/TouchCat.apk">下载 Android 安装包</a></strong> · <a href="https://github.com/W-Boat/TouchCat/releases/tag/v1.0.0">1.0.0 更新说明</a> · <a href="https://github.com/W-Boat/TouchCat/releases/latest/download/TouchCat.apk.sha256">SHA-256 校验</a> · <a href="docs/guide.md">使用指南</a>
</p>

## 安装与试玩

TouchCat 是一款离线 Android 桌面宠物应用。你可以让三花住在月夜的锦鲤池边，把它拖到闹钟旁，或带它去花园追毛线球。

支持 **Android 8.0 及以上**的 64 位 ARM 手机和 x86_64 模拟器。已安装正式版 0.7.1 的用户可以[直接覆盖升级](docs/validation.md#覆盖升级与角色包)，保留原来的宠物和设置。

打开首页，在预览里轻点一下，猫会抬爪。划过空地，它会追着手指跑。长按拿起毛线球，甩手松开，看看它能追多远。**预览和全屏逗猫都不需要特殊权限。**

## 跟随方式

在「首页 → 跟随方式」切换。下图依次是 Android 15 模拟器上的动态壁纸、手动拖动悬浮宠物和全屏逗猫。

<p align="center">
  <a href="docs/images/v1-wallpaper.jpg"><img src="docs/images/v1-wallpaper.jpg" width="31%" alt="桌面动态壁纸，三花和金毛在月夜锦鲤池的木栈道上"></a>
  <a href="docs/images/v1-drag.jpg"><img src="docs/images/v1-drag.jpg" width="31%" alt="手动拖动悬浮宠物，三花和伙伴停在系统时钟上方"></a>
  <a href="docs/images/v1-play.jpg"><img src="docs/images/v1-play.jpg" width="31%" alt="全屏逗猫，三花和两位伙伴在花园草坪追逐光标"></a>
</p>

| 模式 | 玩法与开启方式 |
| --- | --- |
| **桌面动态壁纸** | 选日光猫屋、花园草坪、月夜锦鲤池，或自己的照片和视频。点「设置动态壁纸」并在系统中确认。部分桌面只转发翻页动作。 |
| **拖动悬浮宠物** | 允许悬浮窗，打开「悬浮宠物」。用逗猫棒或小红点时，按住猫的身体拖动，松手就把它放在落点。 |
| **全屏逗猫** | 点「进入全屏逗猫」，拖动弹性逗猫棒，或点左上角播放键让猫自己追。随时轻触场地就能接手。 |
| **跨应用跟随（Beta）** | 让猫响应所选应用的按钮、滚动和文字选区。需要 Android 9 及以上、悬浮窗和无障碍服务。切换应用后可能[漏跟](docs/validation.md#跨应用专项复测)。 |

## 把自己的宠物带上桌面

点预览左下角的画笔，挑一只喜欢的宠物。[照片贴图工坊](docs/guide.md#用宠物照片制作贴图)支持全部 18 款外观。选好物种，就能用自家宠物的照片制作花纹、调整左右眼色。照片只在本机处理。把搭配存进[角色库](docs/guide.md#换装与保存角色)，换手机时就能连同贴图一起带走。

在「互动 → 小伙伴」里，可以给最多 4 位伙伴分别选物种、换装或制作照片贴图。点预览下方的加号邀请它们来玩。试试让赤狐叫来灰兔，再让灰兔叫下一位朋友。

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/idle-actions-dark.gif">
    <img src="docs/images/idle-actions.gif" width="720" alt="原生动画演示，三花踩奶，烟灰猫仰头扑虫，金渐层打哈欠">
  </picture>
</p>

## 权限管理

TouchCat 不申请网络权限。手动拖动悬浮宠物只需悬浮窗权限。仅跨应用跟随使用无障碍服务，根据控件位置和系统事件判断目标，不提取文字内容，不记录或上传交互事件。

首次开启「悬浮宠物」时，按「悬浮与后台设置」中的提示授权，返回后点「开启悬浮宠物」。通知、取消电池优化和锁定后台都可跳过。锁屏时宠物会隐藏，解锁后恢复运行中的宠物。若系统经常清理后台，可从首页重新打开引导，查看[电池设置和 OPPO 后台锁定步骤](docs/guide.md#后台运行)。

[光标颜色和定位精度](docs/guide.md#光标与跨应用跟随) · [后台运行与省电](docs/guide.md#后台运行) · [授权与撤销](docs/guide.md#权限管理)

## 工程与开源声明

TouchCat 是 [CatCursor Native](https://github.com/Nemo-TuTu/CatCursor-Native) 的独立 Android 移植项目。[C++ 引擎](app/src/main/cpp/catcursor)负责骨骼动画、玩具和绘制，Kotlin 负责触摸、渲染调度和系统服务，界面使用 [Miuix 0.9.4](https://github.com/compose-miuix-ui/miuix/tree/v0.9.4)。

[移植方案](docs/android-port-plan.md) · [构建工作流](.github/workflows/android.yml) · [验证记录](docs/validation.md) · [1.0.0 验收清单](docs/1.0.0-checklist.md)

<details>
<summary>构建与证书校验</summary>

APK 仅由 GitHub Actions 构建。主分支在 `touchcat-distribution` 环境签名，发布前核对证书。常规构建包含原生测试、单元测试、Lint 和设备测试。标记为 `[apk only]` 的推送仅打包并核对签名。

下载[最新版校验文件](https://github.com/W-Boat/TouchCat/releases/latest/download/TouchCat.apk.sha256)，与 APK 放在同一目录，运行 `sha256sum -c TouchCat.apk.sha256`。Windows 可运行 `Get-FileHash .\TouchCat.apk` 对照文件中的摘要。

固定签名证书的 SHA-256 为 `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa`。

1.0.0 使用 [GitHub Actions 主构建](https://github.com/W-Boat/TouchCat/actions/runs/52447213067)签名的 APK。包体和证书的摘要见[校验记录](docs/validation.md)。

</details>

<details>
<summary>动作来源、参考项目与许可</summary>

[CatCursor Native 动作表](https://github.com/Nemo-TuTu/CatCursor-Native/blob/faf46fd4c7b3c43f50aeacb0a844e5ffaa9a92af/src/cat_clips.h)包含 21 段独立动作，哈欠在伸懒腰中出现。[cat-cursor-win](https://github.com/zmf678/cat-cursor-win/blob/528457ba4320c003514db91b69f29705c68cfbe7/README.md#L105-L107) 还列出了踩奶、扑蝶等玩法。TouchCat 保留原动作编号，在现有骨架上独立实现了踩奶、仰头扑虫和打哈欠。

[PetCursor](https://github.com/DivXPro/PetCursor/tree/main) 和 [Bitan 的 Cat Cursor 2.0](https://www.catcursor.space/) 提供了宠物选择、动作预览、声音和暂停等功能参考。Cat Cursor 官网标明作者为 [@bitan_builds](https://x.com/bitan_builds)，列出的平台为 Windows、macOS 和 Linux。官网的 16 指可选动物数，未公布完整的动作总数。

耄耋参考真实橘猫，熊喵喵采用原创的瓜帽黑白猫造型。花园与池塘为原创场景。海报和动作演示采用[舟汐体 Boaty Tide](https://github.com/W-Boat/BoatyTideFont)。新增动物在现有骨架上绘制。[服饰和特效](app/src/main/cpp/catcursor/dress.h)与[玩具](app/src/main/cpp/catcursor/play/play.cpp)均由程序绘制。应用未引入 PetCursor 或 Cat Cursor 2.0 的美术文件、动画文件或录音。23 条拟音可用 `python tools/cat_sounds.py --check` 逐字节复验。

感谢 [Solstica/CatCursorNew](https://github.com/Solstica/CatCursorNew/tree/6b128be449723220a96ed974f61ab233466b6254) 的照片猫格式、体表贴图采样、异瞳和耳尾衔接实现。TouchCat 将贴图拆分为每个绘制实例独立持有，保留访客自己的外观。详见[原项目及上游 MIT 许可](app/src/main/assets/licenses/CatCursorNew.txt)。

感谢 [KuroCat 贡献者](https://github.com/qianyiai/KuroCat/blob/f4612ebe9b24cb2c695b54764b9dc677cc4577c7/src/wardrobeAccessories.ts)提供的穿戴实现。TouchCat 移植了八款头饰、三款面饰和丝绒领结，并适配头部俯仰、耳位和身体遮挡。[MIT 许可](app/src/main/assets/licenses/KuroCat.txt)

新增六种能力的运动、轨迹采样和爆发逻辑移植自 [Urbo Saha 的 Windows 版本](https://github.com/URBO-SAHA/cat-cursor-windows/blob/1d70abe29040fa999f9dfc1a9355c2ca77f93f73/windows/Powers.cs)。[MIT 许可及原项目声明](app/src/main/assets/licenses/CatCursor-Windows.txt)仅涵盖该作者的贡献。新角色使用 TouchCat 的动物和新绘战衣，未采用 brocketdesign 的角色、画稿或声音。

应用内「设置 → 关于 TouchCat → 开源致谢」提供各项目链接。「开源许可」同时收录 [CatCursor Native](app/src/main/assets/licenses/CatCursor-Native.txt)、[CatCursor](app/src/main/assets/licenses/CatCursor.txt)、[Shizuku API](app/src/main/assets/licenses/Shizuku-API.txt) 的 MIT 许可，以及 [Miuix 0.9.4](app/src/main/assets/licenses/Miuix.txt) 和 [kotlinx.serialization 1.9.0](app/src/main/assets/licenses/Kotlinx-Serialization.txt) 的 Apache 2.0 许可。后者附带[上游署名](https://github.com/Kotlin/kotlinx.serialization/blob/v1.9.0/license/NOTICE.txt)。

</details>
