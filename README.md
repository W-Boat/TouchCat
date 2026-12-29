<p align="center">
  <img src="docs/images/touchcat-cover.jpg" width="100%" alt="BoatyLab 的 TouchCat · 在 Android 桌面养一只猫。月夜池畔，三花打盹，烟灰猫抬爪，熊喵喵看着光标，橘猫拨弄毛线球。">
</p>
<p align="center">
  <a href="https://github.com/W-Boat/TouchCat/releases/latest"><img src="https://img.shields.io/github/v/release/W-Boat/TouchCat?label=APK&amp;color=B96932&amp;style=flat" alt="最新公开版"></a>
  <a href="#安装与试玩"><img src="https://img.shields.io/badge/Android-8.0%2B-398766?style=flat&amp;logo=android&amp;logoColor=white" alt="支持 Android 8.0 及以上"></a>
  <a href="https://github.com/W-Boat/TouchCat/actions/workflows/android.yml"><img src="https://github.com/W-Boat/TouchCat/actions/workflows/android.yml/badge.svg?branch=main" alt="主分支构建状态"></a>
</p>
<p align="center">
  <strong><a href="https://github.com/W-Boat/TouchCat/releases/latest/download/TouchCat.apk">下载 APK</a></strong> · <a href="#跟随方式">四种玩法</a> · <a href="#光标与跨应用跟随">光标精度</a> · <a href="docs/validation.md">验证记录</a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/idle-actions-dark.gif">
    <img src="docs/images/idle-actions.gif" width="720" alt="原生动画演示，三花踩奶，烟灰猫仰头扑虫，金渐层打哈欠">
  </picture>
</p>

## 安装与试玩

<img align="right" src="docs/images/touchcat.svg" width="76" height="76" alt="TouchCat 蜷睡三花图标">

TouchCat 支持 **Android 8.0 及以上**的 64 位 ARM 手机和 x86_64 模拟器。打开应用就能在顶部预览区和宠物玩，不需要先授予悬浮窗或无障碍权限。[公开版下载](https://github.com/W-Boat/TouchCat/releases/latest)以 Releases 标注的版本为准。下文介绍 1.0.0 的功能，[验收记录](docs/1.0.0-checklist.md)列出验证范围。

手机底部有四个入口。点右边的栏目，新页从右侧滑入，往回切时方向相反。横屏或宽屏时，导航可移到左侧，页面随之上下切换。宽度达到 660 dp 后，预览和选项可以并排显示。各栏分别记住列表位置。按返回键先退出子页，再从当前栏目回到首页。

| 入口 | 常用操作 |
| --- | --- |
| 首页 | 切换跟随方式，开关悬浮宠物，设刷新率或省电。预览左下角选宠，右下角调大小和不透明度，加号邀请伙伴 |
| 外观 | 选物种、编辑穿戴和照片、预览动作。大小可调到 50%～180%，四种模式各自记住 10%～100% 的不透明度 |
| 互动 | 选玩具，调触摸与动作，安排小伙伴和宠物音效 |
| 设置 | 管理权限、后台运行、最近任务、光标和跟随调试，查看关于和开源许可 |

在预览里轻点拍爪，三连点叫一声。用弹性逗猫棒、直杆逗猫棒或小红点时，按住宠物身体拖动，抓住的位置会跟着手指，松开后在落点放下。划过空地可以引导它追逐。快速绕圈能让猫晕头转向，长按拿起毛线球后甩手松开，让球滚出去。

<details>
<summary>升级旧版与恢复默认大小</summary>

从 0.4.0 起，主分支的发布包使用同一张签名证书。安装较新版本可保留已有设置。旧调试版使用另一张证书，首次迁移需要先卸载，原设置和授权会清空。旧版三档大小会按原比例换算，点「外观」中大小旁的回转图标可恢复到 100%。

正式版及校验文件在 [Releases](https://github.com/W-Boat/TouchCat/releases)。想提前体验开发版，可登录 GitHub，打开[主分支构建记录](https://github.com/W-Boat/TouchCat/actions/workflows/android.yml)，在最新一次成功构建的 Artifacts 中选择以 `TouchCat-` 开头的压缩包。

</details>

<p align="center">
  <a href="docs/images/preview.jpg"><img src="docs/images/preview.jpg" width="31%" alt="预览区展开不透明度滑杆"></a>
  <a href="docs/images/garden.jpg"><img src="docs/images/garden.jpg" width="31%" alt="花园草坪中的光标和逗猫棒"></a>
  <a href="docs/images/pond.jpg"><img src="docs/images/pond.jpg" width="31%" alt="月夜锦鲤池中的猫咪与动作菜单"></a>
</p>

## 小伙伴、穿搭和角色库

「小伙伴」里可以关闭召唤、只保留手动召唤，或让宠物在叫唤和空闲时主动邀请。最多可同时来 4 位伙伴，默认 2 位。每位来宾只接力一次。满员时再次手动召唤，已有伙伴会回应。通常最后一位伙伴获邀约 32 秒后一起离开，打开「让伙伴一直留下」可以延长停留，也可以随时送它们回家。各个画面独立管理来宾，退出后不保存到角色库。

在「互动 → 小伙伴」里指定第一位伙伴，或允许伙伴接着召唤。比如把主宠换成赤狐、第一位伙伴设为灰兔，再点预览下的加号。灰兔跑到身边后，会叫来下一位朋友。预览和全屏里有伙伴时，加号旁会出现减号，点一次送走最后加入的一位。送走后伙伴不会马上接力补位。要一次送走全部伙伴，请在「互动 → 小伙伴」中操作。

点预览区的换装图标可以看图选宠。按物种切换会保留穿戴。「预设角色」默认显示「无预设」和六位新英雄，点「展开自绘预设」可查看原来的 18 套搭配。收起列表会保留当前穿搭。选「无预设」可卸下服饰和英雄效果，整套预设会还原为当前物种的基础外观，自定义角色会保留照片、身形与毛色。

在「外观 → 外观编辑器 → 服饰」选部位，横向滑动查看当前宠物的试穿图，点「不佩戴」只卸下这个部位。8 个部位共有 53 件配饰和衣装。六件战衣可以和特效分开选。特效页保留原六种效果，另有连锁闪电、焰浪、冰晶、地震、暗影迷雾和流星雨。快速移动会留下轨迹，挥爪等动作能触发爆发。可调颜色、强度、轨迹、冷却和减闪。

角色库提供 [24 套预设](packs/TouchCat-Pets.json)。用加号另存当前外观，点对勾应用已存角色，点星形收藏。更多菜单可以改名、更新和删除。最多保存 32 个角色，重复导入会新增副本。普通角色包用 JSON，清单上限 256 KiB。

### 用自己的猫

1. 在预览区打开选宠，进入「照片贴图工坊」。点右上方相册图标选择照片，也可以用内置的三张[公开样例](https://github.com/Solstica/CatCursorNew/tree/6b128be449723220a96ed974f61ab233466b6254/examples)。在「选区」用笔刷添加、减去或定位五官，在「调色」调整明暗层次，最后在「预览」里调左右眼色、转身和试动作。点对勾应用，关闭则保留原来的外观。照片处理在手机上离线完成。
2. 在 TouchCat 预览区打开选宠，选「导入照片猫贴图 (.cattex)」。支持 CATUV101 的六区贴图和左右独立眼色。选内置物种即可恢复普通毛色。换肤前可先在角色库用加号保存照片猫。
3. 含照片猫的角色库会导出 ZIP，内含角色清单和去重后的贴图，换手机后可直接导入。分享前请确认愿意公开贴图中的猫咪花纹。导出的角色包不含原始照片。

## 跟随方式

| 模式 | 猫会做什么 | 如何开启 |
| --- | --- | --- |
| 拖动悬浮宠物 | 从宠物身上拖动，手指离开小窗后仍可继续互动 | 开启「悬浮宠物」，允许在其他应用上层显示 |
| 跨应用跟随（Beta） | 追向按钮，跟着列表翻滚，拖选文字时推球 | Android 9 起，在系统无障碍设置中启用「TouchCat 跨应用跟随（Beta）」，返回开启「悬浮宠物」 |
| 桌面动态壁纸 | 在桌面追着触点跑。部分桌面只转发翻页动作 | 点「设置动态壁纸」，在系统预览里确认应用 |
| 全屏逗猫 | 在花园草坪、月夜锦鲤池或日光猫屋追逐玩具 | 选择「全屏逗猫」，触摸场地或按左上角播放键 |

### 桌面壁纸会一直保留吗？

切换到全屏或壁纸模式会结束原来的悬浮会话。已设好的桌面壁纸仍由 Android 管理，可以和悬浮宠物一起使用。想停用壁纸时，在系统设置中换一张即可。

在「桌面动态壁纸」里可以直接选日光猫屋、花园草坪或月夜锦鲤池，也可以选图片或视频。选完先进入模式和裁剪页，选择固定或随桌面滚动，双指缩放、拖动取景，点对勾保存。返回会放弃草稿。滚动依赖桌面的翻页回调，图片没有横向余量时可以先放大。视频用静帧预览，在桌面静音循环播放。移动或删除原文件后可能需要重新选择。

> 「遮挡时持续绘制」默认关闭。开启后，即使其他应用盖住桌面，猫和视频背景也会继续动，**会增加耗电量**。此时壁纸静音，不响应触摸。熄屏或系统收回绘图表面时暂停。

### 全屏左下角的两根棒有什么区别？

**弹力棒**会随拖动弯曲，松开后回弹。**直杆棒**始终笔直，指到哪里就跟到哪里。旁边还有激光点和毛线球，长按玩具图标可查看用法。选中毛线球后按下就能推。

左上角可以自动逗宠物、切换场景、开关音效或召唤伙伴。右下角的菜单能切换物种和玩具、调大小、点播或轮播动作。轻触场地即可接手，点右上角关闭键退出。

「互动 → 玩具」还有发条鼠、羽毛、毛绒鱼、弹球、蝴蝶、泡泡、飞盘和纸箱。向下甩出弹球，横向扔飞盘，或者从高处放开羽毛。支持调整玩具活跃度和空闲追逐。长按推球开启时，长按会优先拿起毛线球。「互动 → 触摸与动作」可以分别调整触摸灵敏度、动作幅度、动作速度、抛球力度、跟随速度和阻尼。

<details>
<summary>24 段动作、闲时互动和 23 条音效</summary>

「动作预览」可以暂停、拖进度条，每次旋转 45 度。开启「趣味动作」中的「闲时自己玩」后，猫在远离边缘的地方坐定，会轮流踩奶、仰头扑虫、舔爪、追尾巴和打哈欠。每次休息选一段，随时可以用手指打断。滚动翻身、三连点叫声和摇晃反应也能单独关闭。

「宠物音效」默认关闭。叫声与动作音量可分开调节。8 种新动物各有叫声和触地声，伙伴回应时声音会轻一些。打开音效、松开总音量滑杆或点扬声器，可以试听当前宠物的叫声。系统静音、振动、勿扰、通话或媒体音量为零时，主动试听会提示原因。

在应用前台自由互动时，按音量键也能触发猫叫动作。系统照常调节音量，动作预览不会被打断。

</details>

## 光标与跨应用跟随

打开「设置 → 显示光标」后，箭头会在停止操作约 1.15 秒后消失。颜色表示位置的来源。

| 箭头 | 位置依据 |
| --- | --- |
| <img src="docs/images/cursor-touch.png" width="16" alt="黑箭头"> 触点 | 预览、全屏或窗口直接收到的触点，也包括桌面转发的触摸 |
| <img src="docs/images/cursor-control.png" width="16" alt="白箭头"> 控件 | 联动应用上报的控件中心，或选区移动端的字符中心 |
| <img src="docs/images/cursor-estimate.png" width="16" alt="黄箭头"> 估算 | 根据滑块进度、列表位移或选区范围估算的位置 |

跨应用跟随仍处于 **Beta**。手指点在按钮边缘，猫可能跑向按钮中心。列表松手后还有惯性，猫也可能继续跑。部分应用不提供控件位置。切换应用后第一次点按钮、切换时钟标签或拖选文字时，仍可能出现[漏跟](docs/validation.md#跨应用专项复测)。桌面上直接拖动宠物无需开启无障碍服务。

想对照真实触点，可从「系统显示点按位置」进入开发者选项，手动打开「显示点按操作」。这个系统开关在退出 TouchCat 后仍会生效。[为什么录屏里的白点更准](docs/global-input.md#光标和系统触点)

<details>
<summary>选择联动应用、测试跟随和查看调试标记</summary>

- 在首页选中「跨应用跟随（Beta）」后，「联动应用」支持按名称或包名搜索。全不选会停止订阅外部应用，仍可在本页测试。「空白处拍爪」和「跟随调试悬浮窗」在设置页。
- 在 TouchCat 内，悬浮宠物默认跟随手指。开启「在本页测试跨应用跟随」后，改为只响应无障碍事件。
- 「空白处拍爪」默认关闭。系统只发来窗口外按下通知时，猫可以原地拍爪。通知里没有手指位置。
- 「跟随调试悬浮窗」显示实际帧率、动作、位置和滚动位移。绿框标出控件或字符边界，绿圈标出目标，黄色虚线圈表示估算。操作标记约 2.3 秒后消失。Android 12 起限制穿透窗口的叠加不透明度，开启调试时猫会变淡。

</details>

## 后台运行

悬浮宠物运行时可从通知暂停、继续、召唤或停止。「设置 → 后台运行」显示本次运行时长、恢复次数和悬浮画面的帧率。跨应用无障碍服务短暂断开时先隐藏宠物，15 秒内重连可恢复，达到时限后停止。再次使用需手动启动。

在「首页 → 跟随方式」选好模式后，下方可以调帧率。打开「强制跟随屏幕刷新率」后，宠物在待机时也会按屏幕刷新节奏绘制。关闭后可用自动调节，或在「当前模式帧率上限」选每秒 30、45、60、90、120、144 或 165 帧。拖动悬浮宠物、跨应用跟随、动态壁纸、全屏互动各自记住选择。全屏互动可先退出场景再设置。

开机恢复默认关闭。开启后，宠物须在系统正常关机时仍在运行，且下次开机时仍有悬浮窗权限并获系统许可。暂停、主动停止、在系统任务管理器结束应用，或突然断电导致没有关机记录时，需要手动启动。熄屏后暂停绘制，电量低、开启节电或设备发热时会降低帧率。不同厂商的后台限制可能影响实际运行时长，见[真机长测方法](tools/soak/README.md)。

## 权限管理

应用不申请网络权限。只有跨应用跟随需要无障碍服务。它使用控件边界和状态，按需核对前台窗口与焦点，不提取文字，不接管或重放手势，不保存或上传交互事件。壁纸通过系统文件选择器读取选中的文件。

<details>
<summary>悬浮窗、通知、最近任务与省电</summary>

在「设置 → 权限管理 → 系统设置」中分别开启或撤销权限。Android 13 及以上拒绝通知后，通知栏可能看不到暂停、继续、召唤和停止按钮，仍能从首页关闭悬浮宠物。撤销悬浮窗权限会停止悬浮宠物。暂停时会收起宠物与调试窗，并取消跨应用事件订阅。

「从最近任务中隐藏 TouchCat」只隐藏设置页，仍可从桌面图标或运行通知返回。部分系统页面禁止悬浮。若系统限制了后台启动，需回到设置页手动开启悬浮宠物。

「省电模式」暂时将各模式的动画限制在每秒 30 帧以内。再次打开「强制跟随屏幕刷新率」会退出应用省电模式。实际帧率受屏幕刷新率、系统节电策略、温度和设备负载影响。

</details>

<details>
<summary>可选的 Root 和 Shizuku 快捷授权</summary>

| 入口 | 使用条件 | 操作范围 |
| --- | --- | --- |
| Root | 已有可用的 `su` 和授权管理器 | 验证 UID 0，或单独申请悬浮窗、通知权限，每次操作后退出 |
| Shizuku | 已启动 [Shizuku 13 或更高版本](https://shizuku.rikka.app/zh-hans/guide/setup/) | 识别 ADB 或 Root 身份，在 Shizuku 中确认单项操作 |

两种方式只为当前用户的 TouchCat 执行选中的操作。仅验证身份不会修改权限。应用不会自动切换授权方式，也不会借此开启无障碍服务或读取全局触点。Android 12 及以下通过系统页面管理通知。

管理器可能记住授权。撤销 Root 或 Shizuku 访问后，已经生效的 Android 权限仍需在系统设置里单独关闭。

<p align="center">
  <img src="docs/images/root-options.png" width="38%" alt="Root 操作选择框">
  <img src="docs/images/shizuku-allowed.png" width="38%" alt="Shizuku 授权后实际权限状态">
</p>

</details>

## 工程与开源声明

TouchCat 是独立的 Android 移植项目。[C++ 引擎](app/src/main/cpp/catcursor)负责骨骼动画、毛线球和光栅化，Kotlin 负责触摸、渲染调度和系统服务，设置界面使用 [Miuix](https://github.com/compose-miuix-ui/miuix/tree/v0.9.4)。[移植方案](docs/android-port-plan.md) · [构建工作流](.github/workflows/android.yml) · [测试与签名记录](docs/validation.md)

<details>
<summary>构建与证书校验</summary>

APK 仅由 GitHub Actions 构建。主分支在 `touchcat-distribution` 环境签名，发布前核对证书。常规构建包含原生测试、单元测试、Lint 和设备测试。标记为 `[apk only]` 的推送仅打包并核对签名。

下载[最新版校验文件](https://github.com/W-Boat/TouchCat/releases/latest/download/TouchCat.apk.sha256)，与 APK 放在同一目录，运行 `sha256sum -c TouchCat.apk.sha256`。Windows 可运行 `Get-FileHash .\TouchCat.apk` 对照文件中的摘要。

固定签名证书的 SHA-256 为 `db5bc5a154c6cdc26cc9b522798015ce30654f1f000e41980b43150b37ca34fa`。

0.7.1 的[签名日志](https://github.com/W-Boat/TouchCat/actions/runs/52244283602/job/161561862827)、[三系统设备测试](https://github.com/W-Boat/TouchCat/actions/runs/52244283602)和[签名版操作录屏](https://github.com/W-Boat/TouchCat/actions/runs/52245882101/artifacts/18030651665)均可在 GitHub Actions 查看。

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
