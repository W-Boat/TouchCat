# TouchCat 只读真机长测采集

使用 Python 3 标准库和 ADB 在前台采样。先连接测试设备，手动启动 TouchCat 并选择要测试的模式。采集器不会改变设备状态或自动重启应用。

## 接口与只读边界

```python
from pathlib import Path
from tools.soak import AdbReadOnly, collect, summarize

# collect 会按所选时长等待并返回。
records = collect(
    AdbReadOnly(adb="adb", serial="设备序列号", sample_timeout=15),
    hours=8,                  # 8 / 24 / 72 或任何有限正小时数
    interval_s=1800,          # 每 30 分钟采样
    out=Path("soak-run-001"), # 必须是不存在的输出目录
    sample_timeout=30,        # 每次探测的累计上限（秒），默认 30
)
# 返回 summary.json 同一字典；离线重新统计：
again = summarize(Path("soak-run-001"))
```

等价 CLI（前台执行，不会自行启动长测）：

```powershell
python -B -m tools.soak.soak run --preset 8 --interval 1800 --serial DEVICE --out runs/soak-8h
python -B -m tools.soak.soak run --preset 24 --interval 1800 --serial DEVICE --out runs/soak-24h
python -B -m tools.soak.soak run --preset 72 --interval 1800 --serial DEVICE --out runs/soak-72h
python -B -m tools.soak.soak run --hours 1.5 --interval 300 --serial DEVICE --out runs/soak-custom
python -B -m tools.soak.soak summarize --out runs/soak-24h
```

`--hours` 支持正小数小时与 `ms:<毫秒>`（只用于短测试）；`--preset` 只能是 8、24、72。`--interval` 单位为秒，必须为正。`--sample-timeout` 是每次探测的总时限，应用在每次调用参数的超时上限内；`--max-samples` 可显式设置有限采样次数（到达时状态为 `sample-limit`，不是长测完成）。输出目录已有记录或清单时拒绝覆盖。

**只允许的 adb 调用**：`devices`、`shell pidof io.github.wboat.touchcat`、`shell dumpsys meminfo io.github.wboat.touchcat`、`shell dumpsys thermalservice`、`shell dumpsys battery`、`shell dumpsys activity services io.github.wboat.touchcat -a`、`shell dumpsys window windows`。不读文件、截屏、日志、应用内容/数据库；不向设备写入、不安装、不启动或停止应用、不发广播/输入、不修改设置、不执行任何设备改动，不重启或自动启动应用。`AdbReadOnly` 只对上述固定形状进行子进程调用。

## 观测口径

- **时间**：只用于本次运行的 `time.monotonic()` 计划时钟决定时长、采样节拍和名义覆盖；每行另有 UTC 墙钟时间与单调时钟，墙钟校时不参与时长判断。`elapsed_s` 是主机本次运行已过时间（截到请求秒数）。`duration_state: nominal` 只代表观测跨度达到请求窗口，不代表无间隙、无重启或通过压力验收。
- **PSS**：仅识别 `meminfo` 中指定 PID 的 App Summary / 早期 table 分项。按 KiB→MiB 原值记录 `pss_rows`（`label,kib,mib`）；`pss_mib` 为分项合计，明细和合计不一致则报错且不当有效总量。不会汇总系统中的其他进程。旧式快照的固定列仅用于兼容表，真实设备上不同厂商布局先要验证。
- **温度**：保存 raw 数值、sensor 名（以及 AOSP `mType`），`unit: reported-raw`，不把数值硬转为 °C；AOSP 上 CPU 与 BATTERY 可能采用不同量纲。`HAL Ready: false` 保存为没有温度项，不能当成 0 或正常温度。没有温度读数是缺失，不是健康。
- **电量**：`battery_level_pct` 由 `dumpsys battery` 的 `level/scale` 四舍五入换算为 0–100，`battery_raw` 保留整数原始字段（如电压、十分之一°C 温度、current/charge_counter；不把这里的温度混入 ThermalService 温度）。无字段/非法范围视为解析失败。
- **进程/服务/窗口**：`pidof`、`services` 按进程名与精确服务类筛选 `CatService` 和 `ScrollFollowService`；`windows` 查看 `window windows` 中 `package=io.github.wboat.touchcat` 的窗口，提取标题（例如 `TouchCat`、`TouchCat toy`、`TouchCat diagnostics`，按实际 WMS 输出）。不保留其他包的窗口、通知/Intent 或其他应用内容。
- **存在与状态含义**：`alive` 要求 PID、PSS、电量、温度查询、服务、窗口均成功解析；`absent` 只适用于格式有效的进程、服务与窗口输出共同显示没有对应项的情况。`partial`/`unobserved` 表示观测不足或失败，绝不推断应用停止/崩溃。服务或窗口消失也可能只是锁屏、切到全屏/壁纸模式、系统隐藏覆盖层或系统回收界面；Android 13+ 任务从最近任务移除不等于主动停止；**没有主动停止、未冻结、FGS 合规或系统深度休眠下保活的结论**。
- **断连/无设备/超时**：一次读失败只影响当次探测，不伪造 0 或停止；传输断开后取消本次剩余查询，下个计划节拍继续检查设备。`adb devices` 有未授权设备/多台设备且无 `--serial` 时拒绝选择，返回可解释错误。adb 不存在/拒绝启动视为 unobserved。
- **进程变化**：相邻样本的 PID 不同记 `process_change: replaced`、`pid_changes` 累计增加；PID 相同仅记 `reused`，不能证明中间未重建（PID 可复用/重启）。进程变化不等价于用户主动停止。

## 输出和统计

- `samples.jsonl`：每次计划采样立刻 flush 一行 JSON。包括时间、PID、`pss_mib/pss_rows`、温度原始项、`battery_level_pct/battery_raw`、服务详情及 app 是否挂接、窗口标题、`health`、`query_errors`。中断会保留已写样本；正在执行且尚未返回的探测无法落盘。
- `run.json`：在每次计划阶段更新；`complete` 表示计划循环到达窗口末尾，`sample-limit` 表示显式有限采样上限，`interrupted` 表示收到异常或进程退出时未正常收尾。
- `summary.json`：`python -B -m tools.soak.soak summarize --out <目录>` 可离线重算。记录样本数、名义窗口/覆盖、health 分布、各项查询失败次数、PSS 分项和合计的 n/mean/min/max/median（MiB）、各温度 sensor 原始读数统计、电量百分位、进程/服务/窗口存活观测数、PID 变化数、caveats。缺失观测统计 `n=0, mean/min/max/median=null`，不会按 0 参与均值。

`summary` 仅用于离线描述；不改动 `samples.jsonl`，不把断连/无设备样本补成正常或异常内存值。`duration_state` 只对照 `run.json` 的 `requested_hours` 或 `--hours`；没有记录的孤儿目录也能统计但不声称测得长稳。样本中 `host_monotonic_s` 用于诊断，不是跨进程可复现的时间轴。

## 验证与未验

测试使用手写假输出，不连接设备，命令：

```powershell
python -B -m unittest discover -s tools/soak -p 'test_*.py' -v
```

覆盖：固定只读命令序列/超时、杀进程/设备授权/无设备/多设备/断连、不等待重试、8/24/72 小时名义窗口（模拟时钟，非真实等待）、72h 每小时间隔采样共 73 条、慢探测和显式采样上限、PSS 分项和系统值隔离、电量 tenths/ECE 字段、ThermalService 原始结构、服务与窗口归属、PID 变化与同 PID 不可证明、异常中保留 records 与离线统计。

限制：只对照 AOSP 15 文本源码和自建最小夹具验证解析。**未连接真机，未验证厂商 ROM 的 `dumpsys` 格式差异、真实 SELinux 权限、真实断连/重启恢复、真实 8/24/72 小时稳定性、热节流、休眠功耗或生产长测通过**。不同 Android/OEM 版本如果格式不能解析会显式产生 `query_errors`，不得当作阴性结果。首次真机使用应先人工审阅一条 `samples.jsonl` 确认字段与单位。

参考只读依据：AOSP 15 `ActivityManagerService.dumpApplicationMemoryUsage` / `ActivityThread.dumpMemInfoTable`（App Summary 与 Pss 表）、`ActiveServices.ServiceDumper`/`ServiceRecord.dump`（服务与 isForeground）、`ThermalManagerService.dumpInternal` 与 `Temperature.toString`（ThermalService 原始 HAL 温度）及 `BatteryService.dumpInternal`（电量和十分之一°C 电池温度）。运行时并不依赖这些源码。
