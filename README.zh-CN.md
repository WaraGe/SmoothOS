# SmoothOS

[한국어](README.md) | [English](README.en.md) | **简体中文** | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="docs/icon.png" width="160" alt="SmoothOS 图标">

**SmoothOS** 是在 Android 屏幕的两帧之间插入新帧的应用。它基于开源项目 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25（引擎 3，SmoothEngine 3）** 修改，面向 OPPO Pad Mini **OPD2515（ColorOS 17.0.1.201 CN01）**：针对 ColorOS 17 的 **TouchIdle (OTI)** 策略在最后一次触摸 2.5~3.5 秒后让面板保持 120Hz 但绘制 (SW) 掉到 60Hz 的问题，在**免 root（官方）与临时 root（su）两种模式**下尽量解决。

- 应用：**SmoothOS** · 包名：**`dev.warage.smoothos`** · 仓库：[WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS)
- 当前版本 **0.2.8**（versionCode 28），内置 **SmoothEngine 3**（上游 2026-12-28 引擎 3 源码）。
- [**下载**](https://github.com/WaraGe/SmoothOS/releases/latest)（`SmoothOS-0.2.8.apk` + `.sha256`） · [更新日志](CHANGELOG.md) · [ColorOS 17 技术说明](docs/COLOROS.md)

> [!IMPORTANT]
> **尚未在真机验证。** OPD2515 官方与临时 root 均未实机测试，仅通过代码与 JVM 单元测试。TouchIdle 解锁、120Hz 投票、刷新率设置、自动重投与游戏助手绕过都必须在设备上确认。应用内也会显示同样的限制。

---

## 双模式：免 root（官方）+ 临时 root（su）

| | 免 root（官方）— 基础插帧 + 刷新率防护 | 临时 root（su）— 完全关闭 TouchIdle |
|---|---|---|
| 插帧（SmoothEngine 3，源自原版 v0.25 引擎 3） | ✅ | ✅ |
| 120Hz 投票（`service call oplusscreenmode 4 i32 1 i32 3`） | ✅ 通过插帧助手（adb shell 权限） | ✅ |
| 按应用指定刷新率（`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`，免 root） | ✅ 通过插帧助手执行，重启后清除 | ✅ |
| 实际活动模式验证（`cmd display get-active-mode 0`） | ✅ | ✅ |
| 插帧中掉到 60Hz 时自动重投 | ✅（冷却、电量 15%、10 分钟 8 次） | ✅ |
| 读取/应用/恢复 `force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、`user_refresh_rate`、`oplus_customize_screen_refresh_rate` | ✅ | ✅ |
| 游戏助手白名单说明与快捷打开 | ✅（未经证实的社区反馈） | ✅ |
| 关闭 TouchIdle（`oplus_vrr_config.json`） | ❌ 只读分区，开机只读一次 | ✅ 副本 bind-mount + 软重启 |
| 一键恢复 | — | ✅ `umount` + 软重启 |

### 1. 临时 root（su）— 关闭 TouchIdle

1. **绝不覆盖**原文件 `/my_product/etc/oplus_vrr_config.json`。
2. 先检查原 JSON：**`touch_idle`、`hw_enable`、`sw_enable`、`touch_frame_change`** 必须全部存在且为 true/false。缺少任一键或类型不符时**不做任何修改并安全中止**，列出缺少的键（不硬编码假设）。
3. 在副本中把四个值都改为 `false`（其余字节原样保留）。
4. 用 `nsenter -t 1 -m mount --bind` 挂载到 PID 1 的挂载命名空间；原始副本保存在 `/data/local/tmp/smoothos/oplus_vrr_config.original.json`。
5. 回读确认四个键均为 `false`，然后发送 `setprop ctl.restart zygote`（软重启）。
6. **一键恢复**用 `nsenter -t 1 -m umount` 后软重启。**完整重启**会自动解除挂载并回到原厂。

需要临时 root（如 Shark-en）并在 KernelSU 中允许 SmoothOS。没有 root 时按钮会禁用，应用以“免 root（官方）— 基础插帧 + 刷新率防护”模式运行。

### 2. 免 root（官方）— 基础插帧 + 刷新率防护

- **诚实的限制：** `oplus_vrr_config.json` 位于只读分区，`system_server` 只在开机时读取一次，免 root 无法修改或挂载，因此不能彻底关闭 TouchIdle；以下功能尽量维持。
- **120Hz 投票：** `service call oplusscreenmode 4 i32 1 i32 3`（释放：`i32 0 i32 3`），连接插帧助手（adb shell，uid 2000）时免 root 即可执行。
- **按应用指定刷新率（免 root，v0.0.2）：** `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`（rateId `1`=90Hz、`2`=60Hz、`3`=120Hz、`4`=144Hz、`7`=165Hz，`0`=解除）。在 120Hz 页的“按应用指定刷新率（免 root）”折叠中，对插帧目标应用（已选游戏）或手动输入的包名应用或批量解除。包名通过严格 allowlist（`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`，最多 128 字符）检查，并用 `ProcessBuilder` argv 数组执行。该状态保存在系统内存中，重启后清除。
- **实际活动模式验证（v0.0.2）：** 解析 `cmd display get-active-mode 0` 并显示 `120.00 Hz (Mode ID 1)`。在 120Hz 投票、按应用指定、设置应用后会自动重新读取，把投票结果与实际刷新率分开显示（`已发送 120Hz 投票 ≠ 实际 120Hz`）。`service call` 返回的布尔值（1/0）表示系统是否接受请求。
- **快捷设置磁贴（v0.0.3）：** 将应用的 `SmoothOsTileService` 添加到快捷设置后，可在通知栏一键开启/关闭 120Hz 投票。标签诚实显示 `SmoothOS 120Hz 투표됨`→`SmoothOS 已投 120Hz` / `SmoothOS 默认` / `SmoothOS 需要助手`，副标题为 `投票 ≠ 实际锁定 120Hz`。没有插帧助手或临时 root 时不会崩溃，而是打开应用引导连接。
- **自动检测支持的刷新率（v0.0.3）：** 读取 `Display.getSupportedModes()`（如 `60 / 90 / 120 Hz`）并反映到 120Hz 页面和按应用芯片。OPD2515（最高 120Hz）上只有 `120Hz / 90Hz / 默认` 可用，`165Hz / 144Hz（可能不支持）` 芯片会灰显禁用。
- **`dumpsys display` 诊断（v0.0.3）：** 安全解析 `mActiveModeId` 与 `PRIORITY_*` 投票行并加入诊断摘要。全局 120Hz 投票开启时会提示按应用设置可能被覆盖（Hz120Switch 实测）。
- **按应用刷新率预设保存与一键重新应用（v0.0.4）：** 按应用刷新率（`pkg -> rateId`）保存在本地设置和备份 JSON 中。ColorOS 只在内存中保留按应用请求，重启后会清除，因此 120Hz 页顶部的 **`重新应用已保存的应用预设（N 个）`** 按钮可一键全部重发。结果按每个应用的 `Parcel` 返回值如实统计（成功 · 拒绝 · 无法确认 · 失败）；全局 120Hz 投票开启时会先确认并在结果中重复警告（可能覆盖按应用设置）。被拒绝的重新应用不会删除已保存预设。
- **实际显示刷新率验证与诊断（v0.0.4）：** 诊断摘要新增 `dumpsys SurfaceFlinger --timestats -dump -clear` 的 `displayRefreshRate`（实际显示 fps），三个命令页新增 `dumpsys display` 投票查询和 SurfaceFlinger timestats 命令。更新检查在 5 秒无响应时再试一次，并把失败原因记入诊断（与上游 v0.25 相同）。
- **实际显示 FPS 测量界面（v0.0.5）：** 120Hz 页的 **实际显示 FPS 测量（SurfaceFlinger timestats）** 折叠中可一键 **`[开始测量]`**（`--timestats -enable`）→ **`[查看结果]`**（`-dump -clear` 解析并清空计数器）→ **`[停止测量]`**（`-disable`）。并排显示 **投票状态 · 活动模式（get-active-mode） · 实际显示 FPS（timestats）**，并将显示 fps 与活动模式对比，如实判定 `一致 / 低于活动模式（可能是 TouchIdle SW 降频或静止画面）/ 不同 / 接近最高刷新率 / 低于最高刷新率 / 无法判定`。没有助手/su 或 timestats 关闭时不会崩溃，直接显示原因。
- **更多参考（v0.0.6）：** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) 的 ADFR 3.0 硬件 1Hz 降频说明与“以真实物理 `Display.Mode` 验证”原则、[Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的 `oplus_vrr_config.json` 键列表（含 `adfr_enable`）、韩国 OPPO Find N6 帖子（[meeco.kr/mini/42550604](https://meeco.kr/mini/42550604)：触摸空闲 2.5 秒后非白名单应用锁定 60Hz，加入游戏助手的应用在白名单内）。仅参考原理，未复制代码。
- **更多参考（v0.0.7）：** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0（70 级与 140 级强锁、发热/AOD 覆盖警告、物理 Display.Mode 验证）、[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)（PRIORITY_MEMC 70·发热 80·动画 90·AOD 121·指纹 130·RATING_TEST 140）、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)（50Hz 下限）。仅参考原理，未复制代码。
- **桌面快捷方式 + 重启后预设横幅（v0.0.5）：** 长按应用图标可使用 **`打开 120Hz 页面`**、存在预设时的 **`重新应用应用预设（N 个）`**、**`复制诊断摘要`**（动态，六种语言）。不新增 `RECEIVE_BOOT_COMPLETED` 权限：仅在打开默认关闭的设置后，打开应用时比较内核 `boot_id`（后备：开机时间），在 120Hz 页顶部显示 **“设备已重新启动。要重新应用已保存的 N 个应用预设吗？”** 横幅（[重新应用]/[关闭]）。
- **v0.0.5 安全·解析·资源深入审计：** `ColorOs.exec` 改为线程安全、上限 512KB 的输出槽，超时/中断时用 `destroyForcibly` 确保结束子进程；`Broker.shell` 将 stderr 并入 stdout 防止管道死锁、使用有上限输出槽并在失败时强制结束；`Broker.ask` 输出上限 256KB 并关闭流；去掉 `revoke`/启动 appops 的无界 `waitFor`。所有 ColorOS 操作的忙碌锁改为 `AtomicBoolean`（消除检查-设置竞态），批量 `appRates` 只持锁一次。另修复：`Vrr.parseTimestats` 6 位小数边界（不再误读 `120.1234567`）、JSON 补丁/检查 1MB 上限、`force_pad_floor_fps` 导出归一化为 0/60（设备值 30 等曾导致导出的备份被自身解析拒绝）、`Update.follow` 异常时断开连接、JSON `null` 不再变成文本 `"null"`、`readDisplay` 忽略 NaN 刷新率、被拒绝的投票不再计入重投额度。
- **120Hz Doctor 状态检查卡（v0.0.6）：** 在 120Hz 页顶部新增七项信号灯检查卡 — ① 插帧助手/临时 root (su) 连接 ② 真实的 `TouchIdleBean.mEnable`（`dumpsys oplus_vrr_service`）③ `oplus_vrr_config.json` 四个键与 `mount --bind` ④ 实际活动显示模式（`cmd display get-active-mode 0`）⑤ 系统设置（`force_pad_floor_fps`/`peak_refresh_rate`/`min_refresh_rate`）⑥ 全局投票（`voteOn`）与按应用预设冲突 ⑦ 实际显示 FPS（`SurfaceFlinger --timestats`，已测量时）。每一项只按实际读取到的证据分为`已确认`/`注意·需要处理`/`未确认`；部分读取（如 `TouchIdleBean` 缺 `mEnable`）、`?`、无权限绝不当作已确认。顶部有一行**`先做的事`**指南、**`[全部 / 需处理]`**筛选和**`[复制检查结果]`**（应用 `Vrr.mask`），并在 `adfr: true` 时提示可能出现硬件 1Hz ADFR 降频。
- **应用预设列表搜索与全部清除（v0.0.6）：** 按应用刷新率列表同时显示主页选择的游戏与已保存预设的包名，新增**搜索框**按包名或应用名过滤（折叠 Unicode/全角空格、忽略大小写，0 结果时出现**`[清除搜索]`**）。**`清除全部已保存预设（N 个）`** 会在不透明确认框中显示数量，只删除按应用预设（`appRate.*`），保留全局 120Hz 投票、自动重投、刷新率设置与主题。
- **v0.0.6 安全·解析·UI/UX 深入审计：** 修正 `Vrr.shouldRevote` 在设备时钟回退（NTP/手动）后会永久阻止重投的问题、`Vrr.exportBackup` 写入无效或超过 128 个预设导致自身 `parseBackup` 拒绝的往返缺陷、`Vrr.clip` 把 emoji 代理对切成孤立代理项的问题（新增 `Vrr.clipCodePoints`，快捷方式短标签上限 10 代码点并失败后 1 分钟重试）。遮盖新增连字符 MAC、18~20 位 ICCID 类数字及 `SERIAL_NUMBER`/`ICCID` 键。`ColorOs.diagnose` 在忙碌锁内运行并在 root 消失后清空旧的挂载/键缓存；`applySettings` 不再把读取失败的 `"?"` 存为原值，`applyPeakOne` 仅在恢复成功时关闭开关；`readActiveMode`/`readDisplay` 在部分读取时重试其他路径并清除过期的支持刷新率。`Broker` 修正 `set(null)`、null `chosen`、mode allowlist、残留半包引擎缓冲、缺少 `engine.cer` 项、`revoke` 在主线程阻塞（改独立线程）、`moved()` 进程泄漏。`Update.install` 重新校验保存的版本与 URL，`SmoothOsTileService` 首次点击时后台确认 su 后再投票，修正应用快捷方式重新应用的确认文案。
- **易懂术语说明与定制 ADB 脚本（v0.0.7）：** 120Hz 页与 Doctor 中，`TouchIdle`、`ADFR`、`oplusscreenmode`、`force_pad_floor_fps`、`PRIORITY_MEMC`、`mount --bind`、`timestats`、软重启旁的紧凑 `?` 按钮（48dp）和可折叠的**易懂术语说明**卡片，用纯 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` 以 6 种语言显示**一行要点 + 一行注意**。CMD / PowerShell / Shell 三个标签页新增**`[复制当前状态检查 4 行]`**和**`[仅复制需处理的 Doctor 命令]`**——**仅供复制（绝不自动执行）**，将**免 root（原厂）**与**临时 root (su)**明确分区，包名、rateId、设置值均经 allowlist 校验（含注入字符的条目整条剔除）。
- **自主发现（v0.0.7）：** 从 [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0 与 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) 的优先级表确认：`PRIORITY_MEMC`(70) 会让位于发热(80)、切换动画(90)、AOD(121)、指纹(130)，而海外应用的 140 级强锁（`enterPSModeOnRateWithToken`）无视发热/AOD 保护，且存在“显示锁定成功但实际仍是 60Hz”的案例，已反映到投票说明、术语说明与文档（SmoothOS 不用 140 级，并核对实际活动模式）。仅参考原理，未复制代码。
- **v0.0.7 安全·解析·UI/UX 深入审计：** Doctor 设置行检查 `force_pad_floor_fps` 允许范围（0~120）且 `peak=min=1` 特殊分支不再跳过 pad 检查，遮盖新增 URL 凭据、AWS 密钥 ID、PGP 私钥块与 `pass=`，`exportBackup(null)` 防御，`ColorOs` 为 `vote`/`softReboot`/`timestatsToggle`/`applySettings`/`restoreSettings`/`applyPeakOne`/`importConfig` 加共享忙碌锁、`readSetting` 拒绝未知键、`refreshDoctor` 快照，`Broker` 跳过 zip 目录项、清理 `revoke`/`moved()` 进程、`curHz`/`maxHz` 防污染、`hud()` 短行与 `session` 空指针防御，`Update` 清除残留 `why`、拒绝非 443 端口、防止 `install` busy 卡死、`installed()` 不抛异常与安全截断说明，`Shortcuts` 退避、磁贴在 su 下投票失败时打开应用，`MainActivity` 旋转/宽度变化重排、null 包名防御。
- **恢复备份预览 · 上次检查时间 · What's New（v0.0.8）：** 恢复 JSON 备份前，先用 `Vrr.diffBackup(current, incoming)` 计算**新增·更改·删除的应用预设数量与名称、每项设置的前 → 后值（`force_pad_floor_fps` 等）**，在纯 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` 中显示，确认后才应用；没有变化时如实提示“没有将更改的项目”。**120Hz Doctor** 卡片会保存并显示上次诊断完成时间，未检查、时钟倒退或超过 24 小时时附加“建议重新检查”。更新后首次启动显示可关闭的**一次性 What's New 徽标**（6 种语言，TalkBack 关闭按钮焦点安全，纯色）。
- **自主发现（v0.0.8，`web_search` 1 次——仅参考原理，未复制代码）：** [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) 记录：低于最高档（如 90Hz）仅靠 `peak_refresh_rate`/`min_refresh_rate` 设置键难以固定（厂商二级页面会覆盖），需要用 `oplusscreenmode` 12 逐应用下发。`Vrr.belowTopSetting()` 检测到低于面板最高（120Hz）的 peak/min 时，在刷新率设置折叠中显示 6 种语言提示“仅设置键可能无法维持——请使用按应用指定刷新率”。文档也记录了 [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) 1.1.1 的锁屏·标准设置观察和 165Hz 空闲 33Hz 观察作为依据。
- **v0.0.8 安全·解析·UI/UX 深入审计：** 备份 JSON 上限按文档改为 1MiB，验证可选 `versionCode`（1~1000000）并拒绝异常 `appRates` 值类型，`Vrr.clip` 代理对边界防护，`Vrr.rebooted` 防溢出比较，拒绝 `force_pad_floor_fps` 存储值前导 0，遮盖增强（IPv6·手机号·Slack `xoxc`/`xoxd`·npm·Google OAuth），`Broker` 自动重投反映真实屏幕状态（`screenAwake`）、忽略异常电池容量、`unpack` 拒绝 `..`/越界路径、`ask` 看门狗提前结束，`Update.VERSION_CODE` 关联。**权限仍为 9 个，未新增 `.github/workflows`。**
- **自动重投退避（v0.1.0）：** 当自动重投在 **30 秒内达到 2 次**时，`RevoteBackoff` 会把下次自动重投推迟 **1 → 2 → 4 → 8 分钟**（最多 8 分钟）。**120Hz 连续稳定 60 秒**（≥ 面板最大的 75%）或按 **[120Hz 投票]/[重置重投退避]** 可清除阶段。即使 NTP/手动改时导致时钟回拨也不会永久阻塞；**120Hz 页面、状态行与诊断**以 6 种语言显示如实的阶段和下次重试时间。每 10 分钟 8 次、冷却和电量 15% 限制不变。
- **一键复制 120Hz 状态报告（v0.1.0）：** 将 Doctor 7 行、**上次检查时间**、**最近状态变化（最多 5 条）**、**投票/活动模式/timestats FPS/重投退避状态**以及**设备环境（不含敏感标识）**合并为一份纯文本报告并一键复制（`Vrr.stateReport`，必须经过 `Vrr.mask`）。诊断也会记录每次自动重投后的刷新率。
- **自主发现（v0.1.0，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.0 审计：** 依据 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 0.23.5·0.24 所说“记录重投次数及紧随其后的刷新率”，`Broker` 现在记录自动重投下一拍的刷新率（`lastRevoteHz`），并在状态行、报告和诊断中显示 `随后 N Hz`（0.24 移除了 ColorOS 120Hz 请求实验功能；0.25 为 2026-12-27 最新）。审计新增对带引号 JSON 键（`"password": ...`）、IPv6 zone ID、Amex 卡、无连字符座机、Stripe webhook/PyPI/DigitalOcean 令牌及 URL 查询令牌的遮盖，并把测试中的假令牌字面量改为运行时组合。
- **120Hz Doctor 逐行一键详情/处理对话框（v0.1.1）：** 点按 Doctor 7 行中的任一项目会打开纯 `#FFFFFF`/`#000000` 不透明 `Ui.dialog`，显示 ① 当前判定（`已确认`/`注意·需要处理`/`未确认`）② 实际读取的依据 ③ 关联术语说明（Glossary）的易懂说明与注意点 ④ 该项目专属的仅复制命令（免 root 与临时 root (su) 分区、allowlist 校验），并有 **[复制此命令]** 按钮。无需处理的项显示只读检查命令。每行可点按（有涟漪与焦点框），在 360dp/平板横屏自动换行。术语说明新增 **插帧助手/临时 root (su)** 与 **活动显示模式** 两个词条，使 7 行都有关联术语。
- **分享统一 120Hz 状态报告（v0.1.1）：** 在 [复制 120Hz 状态报告] 旁新增 **[分享报告]** 按钮。始终经 `Vrr.mask` 遮盖后以 `Intent.ACTION_SEND`（`text/plain`）交给 Android 分享面板，**不新增权限或 provider**；没有可分享的应用时复制到剪贴板。`Ui.actions` 让两个按钮在平板横屏并排、在 360dp 手机上下排列。
- **自主发现（v0.1.1，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.1 审计：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.23.3 记录：像 YouTube 这样最前面的应用自行请求刷新率时，即使把屏幕设为 120Hz，Android 也会跟随请求降到 60Hz 或 30Hz（0.25 为最新）。反映：活动模式低于面板最高时，Doctor 第 4 行与报告用 6 种语言提示“最前面的视频应用可能自行请求较低刷新率（如 30fps 视频的 60Hz）— 请关闭该应用或用按应用刷新率指定后再确认”。审计修复 `RevoteBackoff` 在异常时钟（`Long.MAX_VALUE`）下溢出产生负等待、`Vrr.docDetailText` 越界行误读 FPS 文本、`docKeysSummary(null)` 与 `exportBackup` 空字段 NPE、`diffBackup` 控制字符、`stateReport` 空版本；遮盖新增 Discord webhook URL、韩国营业执照号与长 URL userinfo（1,024 字）。**权限保持 9 个，未新增 `.github/workflows`。**
- **按应用预设筛选芯片 · 未安装标记（v0.1.2）：** 搜索框下方新增紧凑筛选芯片 **`全部 N` / `已指定 N` / `未指定 N`**，可快速查看、修改或解除已保存预设。已保存预设但本机未安装的包显示 **`（未安装）`**，不会自动删除。结果为 0 时显示原因说明和 **[重置筛选与搜索]** 按钮。
- **120Hz Doctor 摘要徽标（v0.1.2）：** 卡片顶部显示 **`已确认 N` / `注意 N` / `未确认 N`** 徽标并与 **[全部 N / 需处理 N]** 筛选芯片联动。点按注意徽标只看需处理项，点按已确认或未确认徽标看全部。
- **自主发掘（v0.1.2，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.2 审计：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.24（2026-12-26）记录即使设备发热被系统锁到 60Hz 也会推回 120Hz，0.22.2 则记录发热降频时跟随系统（最新 0.25）。反映为电池达到 40°C 以上时 Doctor 第 4 行的发热保护注意点（`s_doc_r4_heat_hint`，6 种语言；读取 `ACTION_BATTERY_CHANGED` 粘性广播，不新增权限）。审计修正了首次构建 Doctor 筛选崩溃、`shouldRevote` NaN、历史发布竞态、60Hz 面板最大值、更新校验和跳过、单调时钟重试、遮盖（Notion/OAuth 刷新令牌/点分电话/`::` IPv6）。**权限保持 9 个，未新增 `.github/workflows`。**
- **仅批量清理未安装应用的预设（v0.1.3）：** 只有当至少一个 `appRate.*` 预设经 `NameNotFoundException` 确认未安装时，按应用刷新率折叠区才显示 **`[清理未安装预设（N 个）]`** 按钮。点按后在纯 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` 中列出要删除的包名（最多 20 个，其余显示“另有 N 个”），确认后只删除对应的 `appRate.*`（已安装应用的预设、全局 120Hz 投票、设置和主题保持不变）。仅 `NameNotFoundException` 视为未安装，受限或无法读取的包保守视为已安装。
- **电池温度一行显示（v0.1.3）：** 120Hz 页面状态摘要、诊断摘要和统一状态报告显示 **`电池 XX.X°C`** 一行（无权限读取 `ACTION_BATTERY_CHANGED` 粘性广播，缓存 20 秒，读取失败显示 `未确认`）。达到 40°C 以上时附带发热保护注意，说明系统可能将屏幕限制在 60Hz，并建议发热期间暂时关闭自动重投。
- **自主发掘（v0.1.3，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.3 审计：** 将 qoqoqi/android-frame-interpolation v0.25 README 排障表中的“设备过热 → 在主页关闭 120Hz 保持，让系统降至 60Hz，此时不插帧 60fps 游戏”反映到发热注意文。审计修复：有效 emoji（代理对）在搜索/清理中消失（`clean`/`foldSpaces`）、令牌遮盖遗漏（xAI、Groq、Perplexity、Linear、Replicate、Neon、Supabase、Vercel、Docker、DigitalOcean OAuth、Mailgun、Twilio SID、点分 MAC、+82 手机号）、磁贴连点竞争（`AtomicBoolean`）、未检查 `setDynamicShortcuts` 返回值、`ColorOs.readDisplay` 部分更新、`restoreSettings(null)` NPE、`importConfig` 未净化、`Update` 工作线程遇 `Error` 时 `busy` 卡死、`Broker` 状态字段可见性（`volatile`）与参数防护。**权限仍为 9 个，未添加 `.github/workflows`。**
- **过热时暂停自动重投开关（v0.1.4，默认关闭）：** 120Hz 页面的自动重投折叠区新增 **`[过热时暂停自动重投]`** 开关（不新增权限）。开启后，电池达到 **40.0°C 以上**时只暂停**自动重投**，降到 **38.0°C 以下**自动恢复（迟滞）。**手动投票、按应用指定和快捷设置磁贴始终可用**，读不到温度（NaN 或越界）时不会暂停。Broker 以 20 秒缓存读取 sysfs 电池温度，实际暂停自动重投并在 `STATUS` 中返回 `thermalPaused`。
- **一致的显示与备份（v0.1.4）：** 开关状态、当前是否暂停和电池温度以同一句（关闭 / 监视中 / 生效中 / 未确认，6 种语言）显示在 **120Hz 页面状态行**、**120Hz Doctor 第 4 行依据**、**诊断摘要**和**统一状态报告**中。40°C 发热注意文也会提示开启[过热时暂停自动重投]。备份/恢复 JSON 与恢复 Diff 预览包含可选字段 `thermalPause`（旧备份恢复为关闭），`ColorOs.export`/`importConfig` 也会处理。
- **自主发掘（v0.1.4，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.4 审计：** 将 dsk66625 文档中“投票只是系统接受的请求，空闲、发热或应用策略仍会降低实际模式”的说明、**发热保护（80）> `PRIORITY_MEMC`（70）**优先顺序表，以及 snoozeGG/LSFG4-Android（2026-12-24 预发布版）默认关闭的 `Keep 120 Hz (test)` 说明反映到开关描述中。审计修复：`Broker.tell()` 线程启动失败卡死与 `appops` 输出流泄漏，`MainActivity` `act`/`reread`/`applyBackup` 遇 `Error`/异常时卡死，`Vrr.mask` 遗漏（Slack 传入 Webhook、GitLab Runner 令牌、X API Bearer），JSON 数字前导 0（`01`）错误。**权限仍为 9 个，未添加 `.github/workflows`。**
- **Broker 电池温度回退（`dumpsys battery`）与读取来源（v0.1.5）：** 当 `Broker` 读不到 sysfs `/sys/class/power_supply/battery/temp`（例如受 SELinux 限制）时，会用 `Vrr.parseDumpsysBatteryTemp` 严格解析 `dumpsys battery` 输出中的 **`temperature: NNN`**（0.1°C 单位）行作为回退（不新增权限；asks 线程一次一个，缓存 20 秒）。两者都失败或超出 -40..100°C 时保持 `NaN`/未确认，不会触发发热暂停。120Hz 页面电池行、诊断摘要、统一状态报告会简短显示读取来源（`sysfs`/`dumpsys`/`broadcast`），`Broker` STATUS 携带 `batteryTempSource`。助手已连接并有读数时，应用也显示该值及其来源。
- **ColorOS 刷新率优先级参考表（v0.1.5，术语说明·Doctor 第 4 行，六种语言）：** 折叠的**易懂术语说明**卡片和 120Hz Doctor 第 4 行详情对话框一目了然地显示 **指纹 130 > AOD 121 > 低刷新率显示 110 > 切换动画 90 > 发热保护 80 > 投票（`PRIORITY_MEMC`）70 > 普通窗口请求 0**。并注明数字来自 `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot` 公开分析表，未在 OPD2515 上验证。
- **自主发掘（v0.1.5，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.5 审计：** 将 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README 的 **OTA 注意**（ColorOS 更新可能收紧 `oplusscreenmode` 权限检查，导致投票被拒绝）反映到投票折叠区提示（`s_vote_ota_note`）。审计修复：`Vrr.parseActiveMode` 回退键会误读 `valid=9` 等词中的 `id=`（加入 `(?<![A-Za-z0-9_])` 词边界）；`Vrr.mask` 遗漏的 Google OAuth 客户端密钥 `GOCSPX-`、Shopify `shpat_`/`shpss_`、Figma `figd_`、Postman `PMAK-`、HashiCorp Vault `hvs.`、age `AGE-SECRET-KEY-1`。另外，`exportBackup` 现在会将手写 `Config` 的 null/越界字段归一化，使导出总能回读；`ColorOs.exec` 的 reader 线程启动失败有保护，`MainActivity.applyBackup` 线程启动失败会提示。**权限仍为 9 个，未新增 `.github/workflows`。**
- **最近状态转换事件时间线（v0.1.6，本地内存最多 12 条，不新增权限）：** 投票·自动重投·进入发热暂停（40.0°C 以上）·自动恢复（38.0°C 以下）·活动模式变化·重启会带时间和简短摘要仅保存在本机（最多 12 条；相同状态连续出现时只刷新时间，不新增重复行）。显示在 120Hz 页折叠的**诊断与日志**卡片、诊断摘要副本和**统一状态报告**中（最新在前），复制前始终用 `Vrr.mask` 遮盖。
- **按应用预设排序芯片（v0.1.6）：** 在按应用刷新率折叠中新增**名称 / 刷新率 / 未安装置底**排序芯片（`Vrr.sortApps`）。与现有全部/已指定/未指定筛选、搜索词、`（未安装）`标记和`[清理未安装预设]`配合使用；刷新率按保存预设的 Hz 从高到低排序（未指定在后），未安装置底把已安装应用按名称排在前面。
- **自主发掘（v0.1.6，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.6 审计：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的启动脚本会因开机初期 binder 服务尚未注册而重复 `service call` 直到成功，已反映到重启横幅说明（`s_reboot_wait_note`）。审计：为 `Vrr.mask` 每条规则加原文必要条件守卫，最坏恶意输入从约 310ms 降到数十 ms（4,146 个输入输出完全一致，ReDoS 总计 7.6 秒 → 1.3 秒），`exportBackup` 校验主题·语言允许列表，`parseHistory`/`parseEvents` 不再从其他 schema 的完整文档中抢救条目，Broker 异步电池回退增加代际防旧值覆盖。**权限保持 9 个，不新增 `.github/workflows`。**
- **清空事件按钮（v0.1.7）：** 120Hz 页折叠的**诊断与日志**卡片中，只有存在 1 条以上最近状态转换事件时才显示 **`[清空事件（N 条）]`** 按钮。点按后弹出纯 `#FFFFFF`/`#000000` 不透明确认框并显示实际要删除的数量；确认后调用 `ColorOs.clearEvents()`，**仅删除 `eventTimeline`**（检查记录、应用预设、设置、120Hz 投票和注册保持不变）。
- **`News.read` 线性解析优化（v0.1.7）：** 列表解析器不再逐行编译正则，改用纯字符检查同一语法（`app`/`engine` 行、版本与 1-6 位数字、`final|trial`、`|` 分隔，连 Java 正则对行尾文本的行终止符规则也保持一致）。2 万行恶意输入的最坏时间从约 80ms 降到数 ms，与旧实现比较 35,438 个用例输出差异为 0。
- **自主发掘（v0.1.7，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.7 审计：** 将 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README 中“PC 连接多台设备时应用 `-Serial` 指定目标”的提醒，以 `-s <序列号>` 加入**检查与恢复命令**折叠区（`s_cmd_multi_note`，六种语言）。审计：`Vrr.mask` 新增 Square `sq0atp-`/`sq0csp-`、Sentry `sntrys_`/`sntryu_`、GitLab 部署令牌 `gldt-`、Airtable PAT、Microsoft Teams Webhook URL；修正 `Vrr.clipCodePoints` 在截断处留下孤立高代理项的问题；事件时间线基线读写统一在同一 `EV_LOCK` 下（`observeEvents`/`noteActiveEvent`）；`MainActivity` 后台线程启动失败时（更新、连接、引擎、注销、反馈、诊断复制、启动诊断）不再崩溃或让按钮/状态卡住。严格 JSON 解析器新增异常字面量后缀与转义重复键的回归测试。**权限保持 9 个，不新增 `.github/workflows`。**
- **可选设备序列号 (-s) 输入框（v0.1.8）：** 在 120Hz 页折叠的**检查与恢复命令（CMD / PowerShell / Shell）**区域新增可选**设备序列号 (-s)** 输入框。留空时与以前一样使用 `adb ...`；填写后按严格 allowlist（`^[A-Za-z0-9._:-]{1,64}$` — 拒绝空格、引号、`;`、`&`、`|`、`$`、反引号和换行等）校验，并在三个命令标签页、4 行状态检查、Doctor 需处理命令和逐行 Doctor 命令的每个 `adb` 后自动加上 `-s <序列号>`（`Vrr.cleanSerial`/`Vrr.withAdbSerial`）。无效值不会生成错误命令，只显示明确错误且不应用。有效序列号只保存在本机设置中，不写入导出的备份 JSON。
- **`Vrr.mask` 企业登记号线性扫描（v0.1.8）：** `123-45-67890` 规则由正则改为线性字符扫描（`Vrr.maskBizNumbers`），并加入必要条件守卫（字符存在表、最长数字/十六进制连续长度、电话形状、MAC 连字符形状）。v0.1.7 最慢的恶意输入 `mask biz number long` 从约 55ms 降到约 6~15ms，与旧实现比较 41,771 例输出差异 0。新增六种语言的序列号输入/错误/说明（`s_cmd_serial_*`），多设备提示（`s_cmd_multi_note`）改为指向序列号输入框。
- **自主发掘（v0.1.8，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.8 审计：** 将 dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot README 的 ColorOS 17 分析（`overridePeakRefreshRateIfNeed` — 全局投票期间 ColorOS 可能自动把 `peak_refresh_rate` 提高到投票的刷新率，且无需手动固定 `min_refresh_rate`）加入**刷新率防护**折叠区的投票提示（`s_vote_peak_note`，六种语言）。审计修复：`Vrr.looksLikeInjection` 会放过含两个以上换行的值、`Vrr.clip`/`clipCodePoints` 在截断处可能留下孤立低代理项、Broker 线程启动失败守卫（`ask` 看门狗、读取、关闭、`revoke`、`shell`）、`ColorOs.clearPresets` 空值守卫，并补上 `Vrr.mask` 遗漏模式（GitLab 流水线触发器 `glptt-`/OAuth `glsoat-`、PlanetScale、Brevo `xkeysib-`）。**权限保持 9 个，不新增 `.github/workflows`。**
- **设备序列号 `[清除]` 紧凑按钮（v0.1.9）：** 在 120Hz 页折叠的**检查与恢复命令**区域，设备序列号 (-s) 输入框旁新增 **`[清除]`** 按钮。仅当输入框有值或已保存有效序列号（`adbSerial`）时显示（`Vrr.hasSerialToClear`）；点击后清空输入框、保存值和错误提示，并立即把三个命令标签页、4 行状态检查与 Doctor 需处理/逐行命令恢复为默认 `adb ...` 形式。输入框占行内剩余宽度，360dp 下按钮不会裁切。
- **`Vrr.sortApps` 排序键预计算（v0.1.9）：** 把比较器中重复的标签查询、空格折叠、小写转换与刷新率/安装检查改为每个包只计算一次（Schwartzian transform）。与旧实现比较 40,000 例（10,000 个随机集合 × 4 种排序）0 差异；PC JVM 上恶意输入 `sortApps huge` 约 20ms→约 3ms（各 7 次最小值），VrrTest 120 种 ReDoS 输入的最大值现在是 `mask keyword colon long` 约 40ms。
- **自主发掘（v0.1.9，`web_search` 1 次——仅参考原理，未复制代码）＋ v0.1.9 审计：** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) 的 0.25 发布（2026-12-27）于 2026-12-28 在应用版本和名称不变的情况下，仅将发布文件替换为引擎 3。SmoothOS 0.1.9 基于含引擎 2 的 0.25 快照且不会自动获取上游文件，因此在出处与许可证中加入提示（`s_upstream_engine_note`，6 种语言）：请单独确认引擎编号。审计修复了 Android 12/12L（minSdk 31）上会因 API 33 方法（`ByteArrayOutputStream.toString(Charset)`、`InputStream.transferTo/readAllBytes`、`Files.readString`）而崩溃的问题、`Broker.ask` 子进程泄漏，并补充 `Vrr.mask` 遗漏模式（New Relic、Grafana、SonarQube、RubyGems、Pinecone、Netlify、Azure AccountKey/Subscription-Key）。**权限仍为 9 个，未添加 `.github/workflows`。**
- **内置引擎升级到上游引擎 3 源码 — SmoothEngine 3（v0.2.0）：** 直接采用上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) `engine-3` 分支（2026-12-28，同样的 GPL-3.0-or-later + `LICENSE-EXCEPTION.md`）的插帧源码（`motion/mplan.py`、`motion/shaders/{mid,mix,near,pick,range}.comp`、`live/java/Plan.java`、`live/engine.txt` number 3），并把引擎显示名整理为 **SmoothEngine 3**。移动物体周围的碎片和细线减少，不同运动的边界单独混合，快速转动时明亮的细线更不容易被抹掉（上游 PC 游戏视频 244 对比较：假轮廓相对 0.23 减少 176 对、增加 0 对，引擎 2 为 144/26；代价：爆炸场景重叠发虚、快速火花更模糊、GPU 每帧 +0.3~0.5ms（Retroid Pocket Duo 1080p））。没有新开关，始终生效。上游作者与许可证声明（`THIRD_PARTY.md`、`assets/legal/`、应用内出处与许可证）原样保留。
- **API 31 静态检查 · `Vrr.mask` 关键词:值守卫（v0.2.0）：** 在 `tools/test.sh` 加入 `tools/api_check.py`，扫描源码禁用模式，并把编译后的 `app`、`live` 类的全部方法、字段、类引用与 Android `api-versions.xml` 对照（超过 API 31 或 Android 表中不存在的引用 0 个）。据此把 `live/Live.java` 中直接调用的 API 33 `SurfaceControl.Transaction.setPosition(SurfaceControl, float, float)` 像其他隐藏 API 一样改为反射。`Vrr.mask` 的关键词:值规则加入线性必要条件守卫（从每个 `:`/`=` 向前跳过空白与可选引号并检查关键词结尾），恶意输入 `mask keyword colon long` 从约 31ms 降到约 2.5ms（与旧实现 27,310 例 0 差异）。
- **SmoothEngine 显示 · 审计修正（v0.2.0）：** 出处与许可证、诊断摘要、统一状态报告如实显示内置引擎（SmoothEngine N，内置编号）和正在使用的引擎（`Packs.builtinNumber`、`s_credit_engine`、`s_report_engine`、诊断 `- SmoothEngine:` 行）。审计补充 `Vrr.mask` 遗漏模式（Supabase secret key `sb_secret_`、Neon `napi_`、Databricks PAT `dapi`+32 hex、Hugging Face org `api_org_`、Grafana 旧式 `eyJrIjoi`），并修复 `ColorOs.exec` 超时清理时丢失中断标志的问题。**权限保持 9 个，不添加 `.github/workflows`。**
- **SmoothEngine 3 说明（Glossary · 出处与许可证，六种语言）（v0.2.1）：** 在 Glossary 新增 `smoothengine` 条目：内置引擎 3、新增的 `range.comp` 着色器、上游 PC 测量参考 GPU 每帧 +0.3~0.5ms（Retroid Pocket Duo 1080p）、爆炸场景重叠发虚/快速火花更模糊的诚实限制、OPD2515 未验证，以及 GPL-3.0-or-later + `LICENSE-EXCEPTION.md`（署名例外）保持，写成一行要点与一行注意。出处与许可证（两处）的引擎说明旁有 `?` 按钮可直接打开。`s_credit_text` 与 `s_upstream_engine_note` 也按 v0.2.1 更新。
- **安全·解析·UI/UX 审计修正（v0.2.1）：** `Packs`/`Pack` 严格解析 `engine.txt`：必须恰有一行 `number N`（1~999999，拒绝符号、多余空格、重复和非法值），启动时不会因 NumberFormatException 崩溃。`live/Live.java` 把 HUD 位置与大小限制在屏幕及 1024×512 以内，只接受有限数值（`finite`/`clampInt`），并为 `FG_GUARD` 环境值加保护。`Feedback.address` 安全处理越界的日志位置与 null（增加测试），`Vrr.mask` 新增 Grafana Cloud `glc_` 令牌模式（运行时组合测试，ReDoS 恶意输入 129 种），修正 `Update.news()` 中过时的“engine 2”注释。**权限保持 9 个，不添加 `.github/workflows`。**
- **自主发掘（v0.2.1，`web_search` 1 次 — 仅参考原理，未复制代码）+ 反馈工具回归测试：** 上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.25**（2026-12-27）记录：由于引擎与应用分开更新，反馈的设备栏改为同时填入应用版本与引擎编号。SmoothOS 的设备栏早已写入 `SmoothEngine N`；本次还在 GitHub issue 标题显示引擎（`SmoothOS 0.2.1 (SmoothEngine 3) · 设备`），并为 `tools/feedback/devices.py` 读取新标记（`SmoothEngine 번호:`、`SmoothEngine N`）加入回归测试。同一次搜索中 engine-3 发布说明一般版引擎 3 只经过了 PC 测试，也已如实写入说明和文档。来源：`docs/COLOROS.md`、`THIRD_PARTY.md`、发布说明。
- **电池温度缓存 5 分钟过期保护 · 自主发掘 · 深度审计（v0.2.8）：** `Broker.readBatteryTempC` 记录最后一次成功读取时间（`batteryGoodAt`），由 `Vrr.BATTERY_STALE_MS`（5 分钟）、`Vrr.batteryStale`、`Vrr.freshBatteryTemp` 在超过 5 分钟没有成功读取时将保留温度如实过期为未确认（NaN）（保留 20 秒缓存与异步 dumpsys 回退，STATUS 也报告过期且不会报告暂停）。自主发掘（1 次 `web_search`，仅参考原理、未复制代码）：上游 engine-3 发布（2026-12-28，提交 `6f69420`）称运动物体周围的碎片和细线比 0.24 更少（运动分界的边缘单独绘制并混合），快速转动画面时栏杆般明亮细长之物被抹掉的情况减少——已加入 SmoothEngine 3 说明核心（`g_smoothengine_core`，六种语言；OPD2515 未测量）。深度审计：① 修复切换主题或系统浅色/深色时窗口背景和系统栏图标未更新的 `MainActivity`（`applyWindowTheme`、`onConfigurationChanged`）；② 修复 `ColorOs.thermalPausedNow` 在插帧助手断开后仍相信缓存 `thermalPaused` 的问题，现在只在 `Link.alive()` 时采用。新增 `VrrTest` `v028()` 回归，权限仍为 9 个。
- **点击 GPU 一行 → SmoothEngine 3 帮助 · 自主发掘 · 深度审计（v0.2.7）：** 点击“画质与延迟”卡片顶端的 GPU 状态一行，会直接打开现有 Glossary 的 SmoothEngine 3 详情对话框（无障碍 `contentDescription` 随状态文字每秒更新、48dp 触摸区域、主题水波纹与焦点环；不新增权限，仍只读缓存）。自主发掘（`web_search` 一次，仅参考原理、未复制代码）：上游 CHANGELOG 0.24·PR #49 指出铁丝网、瓷砖等密集重复纹理在新的插帧方式下可能略差于以前，极小而快速的物体仍可能破碎——已加入 Glossary SmoothEngine 3 注意（`g_smoothengine_caveat`，六种语言；OPD2515 未测量）。深度审计：① 开启最高刷新率特殊值 1 策略（peak=min=1）时 `Vrr.belowTopSetting` 误报低于最高刷新率设置；② 零下电池温度事件的详情被 `Vrr.eventDetail` 丢弃；③ `Live.java` watch 流中仅含空白的行导致 HUD 线程退出；④ `Broker` 电池回退失败把上一次正常温度覆盖为未确认（NaN）。`VrrTest` `v027()` 新增 62 项回归（共 16,323 项）。权限仍为 9 个。
- **画质卡片 GPU 一行 · 自主发掘 · 深度审计（v0.2.6）：** 在“画质与延迟”卡片顶部新增**一行 GPU 状态**——只读 `ColorOs.gpuSnapshot()` 缓存（不新增权限，主线程不做 EGL 调用），用六种语言（`s_gpu_line_in`·`s_gpu_line_out`·`s_gpu_line_unknown`）显示设备与上游验证范围（四款 Snapdragon/Adreno 设备）是否同一厂商系列、未验证 GPU 或未确认，并衔接“GPU 负载接近 90% 时开启降低分辨率（Reduced size）或降低游戏画质设置”的提示（复制报告前即可一眼看到；数据来自诊断工作线程填好的缓存、引擎的 Vulkan GPU 行与 `Build.SOC_*`）。自主发掘（`web_search` 1 次，仅参考原理、未复制代码）：海外 [一加15T 165Hz 文章](https://post.smzdm.com/p/ak8orrwr/)（2026-12-20，ColorOS 17）称用全局投票持续保持最高刷新率时，亮屏耗电可能增加约 5~10%（且松手约 2.5 秒后降到 60Hz）——已把耗电注意以六种语言加入 120Hz 投票说明（`s_vote_note`）（未在 OPD2515 上实测）。深度审计：① 修复 `Vrr.gpuScope` 把 SoC 厂商显示为 `QTI`/`qcom` 的 Snapdragon（Adreno）设备误标为“范围外”的问题（现识别为同一系列，`SM8650`/`SDM845`/`MSM8998`/`APQ`/`QCS` 型号也识别为 Qualcomm）；② `Unknown` 厂商/型号片段分别剔除（不再显示“SoC Unknown SM8750”）；③ 只剩无法识别的型号时回答“未确认”(-1) 而非“范围外”；④ 报告 GPU 行把 SoC 部分截掉的 96 字限制改为 112 字（`VrrTest` `v026()` 新增 163 条检查）。权限仍为 9 个。
- **GPU 信息一行 · 自主发掘 · 深度审计（v0.2.5）：** 诊断摘要与统一 120Hz 报告新增 GPU/渲染器一行——优先复用引擎已发送的 Vulkan GPU 行（`Broker.gpu`，不新增权限），没有时做轻量 EGL `GL_RENDERER` 查询（失败则安静留空），SoC 读自 `Build.SOC_MANUFACTURER`/`SOC_MODEL`（API 31），显示为 `Adreno (TM) 830 · SoC Qualcomm SM8750`，并与上游验证范围（四款 Snapdragon/Adreno 设备：Retroid Pocket Nova、Duo、AYN Odin3、Lenovo TB324ZC）比较，用六种语言（`s_report_gpu_in`·`s_report_gpu_out`·`s_report_gpu_unknown`）说明同一厂商系列/范围之外/未确认（并注明上游 0.25 记录 Adreno 512·Mi Pad 4 无法使用）。自主发掘（`web_search` 1 次，只参考原理、未复制代码）：上游 v0.25 README 'Good to know' 提醒游戏几乎用满 GPU（约 90% 且帧率不稳）时结果可能比原画面更慢，请开启降低分辨率或降低游戏画质——已以六种语言加入 Glossary `smoothengine`。深度审计：修复 `Feedback.address` 在尾部为一条无换行长行时超过 7,500 字上限的问题（按字符裁剪，`FeedbackTest` 回归），并堵住 `Lang.told(null)` 可能崩溃的路径（`VrrTest` 回归）。权限保持 9 个，不新增权限。
- **在诊断与报告中显示受保护窗口限制 · v0.2.4 审计（v0.2.4）：** Android 12/13（API 31~33）系统不会告知禁止截屏的窗口（浏览器无痕模式、银行应用），`Live.guard` 无法检测。沿用 v0.2.3 画质与延迟中 `s_guard_note` 的原理，**诊断摘要（一行韩文）**、**统一 120Hz 状态报告（`StatusIn.sdk`，六种语言 `s_guard_limit`·`s_guard_support`）** 与 **120Hz Doctor 卡片**在 Android 12/13 显示“不支持”提示，在 Android 14 及以上显示“受保护窗口来到前台时插帧会暂停并显示原画面”。自主发掘：上游 v0.25 README 的设备验证表只有四款 Snapdragon（Adreno），其他 GPU 厂商未验证——此注意已加入 SmoothEngine 3 术语说明（最新 issue #68 是暂不默认采用的 NPU 复原·超分辨率研究）。深度审计：修复了历史/事件导出时间戳超过解析上限时重新读取会被悄悄丢弃的边界缺陷（导出时归一化到上限内，`VrrTest` 回归）；重新检查了 `Vrr`、`ColorOs`、`Broker`、`Update`、`Pack`、`Packs`、`Feedback`、`MainActivity`、`Live`、`Glossary`、`Shortcuts`、`SmoothOsTileService`。同时修正了 `CHANGELOG.md` 中 v0.2.3 的 API 引用数笔误（10,148→10,149）。
- **遮盖幂等性 · 工具审计（v0.2.3）：** 对 `Vrr.mask` 的结果再次遮盖，结果完全相同——修复了对 `{"api_key": [masked], "secret": ...}` 再次遮盖时逗号消失的非幂等缺陷。已遮盖的值（`[masked]`、`[token]`、`[email]` 等）按完整值识别，规则重复运行到不动点，以覆盖因遮盖相邻内容而新出现的边界（`x@y.com123-45-67890`、`aa:bb:cc:dd:ee:ff123-45-67890`），保持线性性能（`VrrTest` 随机与边界模糊测试 9,000 例、开发中 38 万例 0 差异）。`tools/feedback/devices.py` 现在能无异常处理 5,000 位数字（避免 `ValueError`）、超过 128 KiB 的 CSV 字段、损坏的编码、NUL 字节和缺少标记的 README；`tools/api_check.py` 安全处理平台排序（`android-9` 与 `android-35`）、非数字的 API `since` 和损坏的 `api-versions.xml`，并新增 `tools/api_check_test.py` 边界测试。
- **其他审计修正·自主发掘（v0.2.3）：** `MainActivity` 修复了引擎传来的 null 文字（`notes`）导致应用崩溃的路径；上游 Engine 2 说明 Android 12/13 无法检测禁止截屏的窗口，现以六种语言注意文（`s_guard_note`）加入画质与延迟设置（`web_search` 1 次，仅参考原理，未复制代码）。再次全量检查了 `Vrr`、`ColorOs`、`Broker`、`Update`、`Pack`、`Packs`、`Feedback`、`MainActivity`、`Live`；**权限保持 9 个，不添加 `.github/workflows`**，维持纯 `#FFFFFF`/`#000000` 背景、折叠设置与字号上限。
- **反馈·引擎包安全审计（v0.2.2）：** `Vrr.mask` 现在覆盖整条反馈路径：问卷地址的设备栏（`entry.484374718`）和 GitHub issue 标题此前未遮盖，已在 `Feedback.address` 与 issue 链接中遮盖（报告正文在源头遮盖一次，不再重复遮盖），引擎更换被拒或失败的原因也写入诊断摘要。引擎包新增 **ZIP 条目数上限（64）**（压缩炸弹），签名前读取的 `maker.txt` 扫描也在同一上限停止，已保存的引擎文件只按上限读取（`Pack.read(File, max)`）。引擎更换失败时立即删除临时文件（`engine-new.dll`），下次启动也清理残留。并修复了**引擎下载的重定向缺陷**：`Packs.fetch` 使用不跟随重定向的 `Update.open`，GitHub 发布资源的 302 响应总是失败，现改用 `Update.follow`（仅允许的主机）；发布页列出 `.sha256` 资产但地址无法读取时不再静默跳过校验和，失败或中止的下载会清理 `.part`/`.dl` 临时文件。`FeedbackTest`、`PackTest` 增加了回归测试。
- **其他审计修正·自主发掘（v0.2.2）：** `live/Live.java` 把监视行的速率文字（`rateIn`/`rateOut`）截为 12 个字符（`clipWatch`）。诊断摘要新增引擎问题原因（`Packs.problem`）——参考上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.25** 把更新失败原因留在画面与诊断记录的做法（`web_search` 1 次，含 2026-12-28 engine-3 Pre-release `6f69420`；仅参考原理，未复制代码）。再次全量检查了 `Vrr`、`ColorOs`、`Broker`、`MainActivity`、`Glossary`、`Shortcuts`、`SmoothOsTileService`、`Live`；**权限保持 9 个，不添加 `.github/workflows`**，维持纯 `#FFFFFF`/`#000000` 背景、折叠设置与字号上限。
- **状态变化检测 · 最近检查变化记录（v0.0.9）：** 每次 `120Hz Doctor`·诊断完成后，在本机保存主要快照（`boot_id`/启动时间、`TouchIdle mEnable`、`mount --bind`、`force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、实际活动模式），**最多 16 条**（`SharedPreferences`，不新增权限）。与上一条记录相比出现松动或变化（`mEnable false → true`、mount 解除、`floor 60 → 0`、`peak 120 → 60`、活动模式下降、检测到重启）时，在 **120Hz 页面最上方显示如实的变更警告徽标**；可折叠的 **最近检查变化记录** 卡片按最新顺序列出记录，并提供 **`[清空记录 (N 条)]`**（不透明 `Ui.dialog` 显示将删除的数量）。相同状态重复出现时只刷新时间而不新增行；损坏的 JSON、异常字段与 8KB 边界截断会只保留完整条目安全恢复（不会导致应用崩溃）。
- **免 root（原厂）实战检查 3 项（v0.0.9）：** Doctor 卡片下方的折叠说明用 6 种语言列出 ① 系统显示设置（屏幕刷新率“高”/“自动”——“标准/60Hz”下投票也不生效）② 在游戏助手中登记游戏 ③ 全局 120Hz 投票与按应用指定的互斥（Doctor 第 6 行冲突提示）。基于海外设备与应用报告，应用如实说明未在 OPD2515 上全部确认。
- **自主发现（v0.0.9，`web_search` 1 次——仅参考原理，未复制代码）：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 的 CHANGELOG 0.23.5·0.24 记录：OPD2515（Android 17）在加入阻止低刷新率请求的设置后回到 120Hz；30 秒内下降 6 次就退避 1~8 分钟，因为“频繁上下波动比停在 60Hz 更难看”。已反映：在自动重投折叠中加入 6 种语言注意（`s_autorevote_caution`：频繁切回可能比停在 60Hz 更显抖动，限制每 10 分钟 8 次并设冷却——仍持续下降请加长冷却）。来源记录在 `docs/COLOROS.md`、`THIRD_PARTY.md` 与发行说明。
- **v0.0.9 安全·解析·UI/UX 深入审计：** JSON 解析器更严格（拒绝原始控制字符、`1e999` 等非有限数、尾随垃圾、重复键、孤立代理对、含全角数字的 `\uXXXX`；正确解析 emoji·韩文代理对；重复键错误信息限长），更新检查也改用此解析器而非 `org.json`。`Vrr.clip` 不再留下孤立高代理半字；`Vrr.mask` 新增 Slack `xapp`/`xoxe`、Discord·Telegram 机器人令牌、SendGrid、Hugging Face、Twilio、bcrypt 哈希、韩国居民登录号、座机号、无连字符手机号与分组卡号。修复 `ColorOs.time` 超出 `Instant` 范围的崩溃、`intOr` 把 `NaN` 读成 0、`refreshDoctor` 根状态快照、检查历史以锁定下的只读列表发布、`Broker.set` 游戏列表仅保留合法包名（≤256）、`Update.check` 异常时 `checking` 不再卡死、sha256/`Pack` 十六进制用 `Locale.ROOT`、`MainActivity` 切换语言时重建命令文本·清空过期结果·`Starter.LAST` 缺失时索引安全。**权限仍为 9 个（未新增），未新增 `.github/workflows`。**
- **最高刷新率特殊值 1 策略（v0.0.2，默认关闭）：** 使用 `peak_refresh_rate=1`、`min_refresh_rate=1`（部分 ColorOS 16/17 机型视其为最高刷新率特殊值，Kangmori/Hz120Switch）。开启前备份原值，开启后读取实际活动模式，关闭时只恢复这两个原值。应用会注明 ColorOS 17 的 `SettingsObserver` 可能将其改回 `120.00001`/`0`。
- **自动重投：** 屏幕亮且正在插帧时，当前刷新率低于面板最大值 75% 会在冷却后重投。冷却 10/20/60/120 秒；电量低于 15%（充电除外）或 10 分钟内超过 8 次则停止。检测与投票在 `Broker`（adb shell 权限）中运行，应用在后台也有效。
- **刷新率设置：**
  - `force_pad_floor_fps`（global）：`0` = ColorOS 默认（空闲 50Hz），`60` = 空闲下限 60Hz。**此键最多只能把空闲刷新率提高到 60Hz，不能维持 120Hz。**
  - `peak_refresh_rate`、`min_refresh_rate`、`user_refresh_rate`（system）：0~165（0 = 解除）。据海外反馈，ColorOS 17 可能把 `peak_refresh_rate` 改回 120.00001，并在 `min_refresh_rate` 超过 60 时重置为 0；应用会提示此限制。
  - `oplus_customize_screen_refresh_rate`（secure）：0 自动 · 1 90 · 2 60 · 3 120（最高 7）。
  - 首次应用会保存设备原值，可用**恢复原值**写回。
- **游戏助手白名单：** 社区反馈称把游戏加入 ColorOS 游戏助手（`com.oplus.games`）并把游戏专属刷新率/性能模式调到最高有帮助；未经官方文档或 OPD2515 实测验证。应用可直接打开游戏助手。

---

## 功能一览

- **六种语言：** 한국어、English、简体中文、繁體中文、日本語、ไทย（SmoothOS/ColorOS 新增界面全部六语，可在设置中选择；原版界面为韩语/英语）。
- **纯单色黑/白主题：** 浅色 `#FFFFFF`、深色 `#000000`、跟随系统；无渐变、无装饰球。
- **折叠式设置：** 主页 / 120Hz / 画质 / 实验 / 连接 / 关于 的长分组均可折叠。
- **应用内更新：** 查询 `WaraGe/SmoothOS` GitHub Releases API、下载进度、最多 3 次重试、保留旧 APK（`.prev`）、校验 `.sha256`、启动弹窗开/关。
- **诊断摘要与日志复制：** 模式（免 root/root）、`dumpsys oplus_vrr_service` 关键行（TouchIdle switch、mEnable、mTimeOut、mLowestRate、ConfigSource）、`oplus_vrr_config.json` 键与值、挂载状态、五项刷新率设置、自动重投统计、版本与设备信息。序列号、MAC、IP、Wi-Fi 名、邮箱、令牌、长十六进制与 IMEI 类数字自动遮盖。
- **设置备份/恢复 JSON：** 主题、语言、更新弹窗、自动重投、冷却、刷新率设置值。严格校验 schema、应用/包名、字段类型与范围、控制字符、未知字段、重复键与长度（64KB），任何错误整份拒绝。
- **v0.0.2 安全、解析与 UX 审计修复：** 诊断遮盖新增 PEM 私钥、lowerCamelCase/`snake_case` 密钥、Bearer/Basic、Cookie/Set-Cookie、带引号的秘密值；备份 JSON 拒绝负数、溢出、C0/C1 控制字符和代理项并在导出时转义；更新标签拒绝 `v`、`vv`、非字符串、`1e999` 和超长数字，版本比较不会溢出，只允许 GitHub https 地址；360dp 窄屏按钮改为纵向排列以免被截断。
- **v0.0.3 安全、解析与 UX 审计：** 系统字体缩放上限（正文/弹窗 1.25×，按钮/芯片/输入 1.2×），所有弹窗改为纯 `#FFFFFF`/`#000000` 不透明背景、限高、可滚动正文、底部按钮固定。遮盖范围扩大（`X-API-Key`、`MY_SECRET_KEY`、`Authorization` 头、JWT、`github_pat_` 等），dumpsys 解析器加强 Unicode 空白/部分匹配/代理项处理，修正 `parseActiveMode`/`serviceResult`/`parseDisplayDumpsys`/`News` 边界值，备份 JSON 转义 U+2028/U+2029。
- **v0.0.4 安全、解析与 UI/UX 审计：** **ReDoS 全量检查** — 用 42 种 100~200KB 敌意输入固定回归测试，确认 `Vrr.mask`、`parseDumpsys`、`parseDisplayDumpsys`、`parseActiveMode`、`serviceResult`、`patch`/`parseBackup`、`News`、`Lang` 均为线性时间（各 2 秒内、总计 10 秒内）。审计中发现并修复 **2 个真实缺陷**：① `Vrr.mask` 的引号秘密值正则在未闭合的 `password="...` 上栈溢出 → 改为占有式/非回溯写法；② `Vrr.serviceResult` 在大量 `Result: Parcel(` 前缀时呈二次时间 → 改为 `indexOf` 线性解析。**更新安全：** 关闭 HttpURLConnection 自动重定向，所有重定向均按 GitHub 主机 allowlist（`downloadUrl`，最多 4 跳）检查；清理 `.part`/`.dl`/旧版本 `.prev`/`.apk` 残留；接收器对预存偏好与 `EXTRA_INTENT` 做空值防护。**UI：** 清理禁用按钮标签与 `Ui.Frames` 中残留的青灰，按压波纹跟随主题（#FFFFFF 上为黑色），并复查 `Ui.dialog`/`Ui.fold`/`SmoothOsTileService`/`attachBaseContext` 的 1.25×/1.2× 上限与按钮换行。
- **备份 JSON v0.0.4：** 新增可选字段 `appRates`（包名 allowlist、仅 rateId 1/2/3/4/7、禁止解除 0、最多 128 个、拒绝重复键、排序后的确定性输出）。没有该字段的旧备份仍以空列表正常恢复。
- **三种命令页：** Windows CMD（`findstr`，引号安全）、PowerShell、Shell，一键复制。
- **出处与许可：** 应用内可读 GPL-3.0、署名例外与第三方软件全文。
- **图标：** 纯黑底 + 三层帧插值动效符号（adaptive `#000000` + foreground + legacy/round mipmap）。

---

## 安装与使用

1. 从 [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) 下载 `SmoothOS-0.2.8.apk` 安装（Android 12+，arm64）。包名与原版不同，可并存安装。
2. 要使用插帧，在应用的**连接**页面在本机注册（Wi-Fi + 无线调试）或用同一设备的 adb 连接，方式同原版 v0.25。
3. 在 **120Hz** 页面：
   - 查看模式徽章（临时 root / 免 root）、TouchIdle、挂载状态与当前刷新率。
   - 临时 root 时打开 **关闭 TouchIdle — 临时 root(su)**，先看键检查，再按应用/恢复。
   - 免 root 时在**刷新率防护**中使用 120Hz 投票、自动重投与设置值。
   - 免 root 时，在“按应用指定刷新率（免 root）”折叠中为已选游戏或输入的包名指定 120Hz/144Hz/90Hz/默认（解除），并在顶部“实际活动模式”确认实际效果。
   - 按 120Hz 页最上方的 **重新应用已保存的应用预设（N 个）** 按钮，可在重启后一键重发所有已保存的按应用刷新率。
   - 下方折叠包含游戏助手说明、诊断、三种命令、备份/恢复、主题/语言/更新、出处。

---

## 从源码构建

需要：JDK 17、Android SDK（`platforms/android-35`、`build-tools/35.0.0`）、Android NDK `r27c`、glslang `16.7`、Python 3（`numpy`、`Pillow`）、C++ 编译器。

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <keystore.jks> <password.txt>
bash tools/test.sh
```

- 签名密钥与密码请放在仓库外；本仓库不含密钥。
- `app/build.py` 用 `aapt2 link --java gen` 生成 `R.java`（图标资源），运行应用测试（`NewsTest`、`VrrTest` 等）并生成 `out/app/fgcontrol.apk`。
- 测试：原版 `tools/test.sh` + 新增 `app/test/VrrTest.java`（JSON 补丁、键检查、dumpsys 解析、设置值校验、命令注入防御、备份 schema、自动重投规则、遮盖、六语）。

---

## 诚实的限制

- **尚未真机验证：** TouchIdle 解锁、软重启后保持、`service call oplusscreenmode` 的 shell 权限、`settings put` 生效、自动重投效果、游戏助手绕过均未在 OPD2515 实测。
- **v0.0.2 未验证：** 按应用刷新率（事务 12）的 shell 权限与实际效果、`cmd display get-active-mode 0` 的 shell 输出、`peak/min_refresh_rate=1` 策略的效果、`service call` 返回值的解读均未在 OPD2515 上确认。
- **v0.0.3 未验证：** 快捷设置磁贴行为与标签、支持刷新率检测、`dumpsys display` 过滤输出、全局投票与按应用设置的互斥、字体缩放上限与新对话框渲染均未在 OPD2515 上确认。磁贴只记住本应用上次发送的投票（自动重投与重启后的状态不显示）。
- **v0.0.4 未验证：** 预设一键重新应用与逐应用成功/拒绝摘要、`dumpsys SurfaceFlinger --timestats` 的 `displayRefreshRate` 输出格式、更新重定向 allowlist、42 项 ReDoS 回归测试均未在 OPD2515 真机确认。
- **v0.0.5 未验证：** 实际显示 FPS 测量界面（[开始测量]→[查看结果]→[停止测量]）与 timestats `-enable`/`-disable` 输出、桌面快捷方式、重启后横幅（`boot_id` 比较）以及新的 `fpsVerdict` 判定均未在 OPD2515 真机确认。
- **v0.0.6 未验证：** 120Hz Doctor 卡的七项分类、`先做的事`指南、筛选与遮盖复制，列表搜索与全部清除预设，ADFR（`adfr`）提示均未在 OPD2515 真机上确认。
- **v0.0.7 未验证：** `?` 术语按钮与可折叠术语卡在 360dp/平板横屏的布局，`[复制当前状态检查 4 行]`·`[仅复制需处理的 Doctor 命令]`的剪贴板内容与 PowerShell/CMD 实际执行，`PRIORITY_MEMC` 让位与 140 级强锁提示均未在 OPD2515/PC 上确认。优先级表与“锁定成功仍为 60Hz”是海外报告。
- **v0.0.8 未验证：** 备份恢复 Diff 预览对话框在 360dp/平板横屏的换行、上次检查时间显示与 24 小时判断、What's New 徽标布局与 TalkBack 关闭后焦点转移、低于最高值的 peak/min 提示均未在 OPD2515 上确认。低于最高档固定的局限与 165Hz 空闲 33Hz 为海外设备/应用报告。
- **v0.1.0 未验证：** 自动重投退避（1→2→4→8 分钟·稳定 60 秒清除·时钟回拨处理）的真机效果、一键 120Hz 状态报告、退避状态行与重置按钮在 360dp/平板横屏的换行与 TalkBack、`lastRevoteHz` 显示均未在 OPD2515 真机上确认。退避只在插帧助手（Broker）运行期间生效；重新打开应用或停止插帧会重置状态。
- **v0.1.1 未验证：** Doctor 行点按对话框（判定·依据·术语·复制命令）在 360dp/平板横屏的布局与 TalkBack、[分享报告] 的 Android 分享面板行为与目标应用、活动模式注意点显示、新增两个术语均未在 OPD2515 真机确认。
- **v0.1.2 未验证：** 应用筛选芯片 3 个（全部/已指定/未指定·数量）、`（未安装）` 标记、0 条时的原因说明与重置按钮、Doctor 摘要徽标与点按切换筛选在 360dp/平板横屏的布局与 TalkBack、电池温度（`ACTION_BATTERY_CHANGED` 粘性广播）读取与 40°C 发热保护注意显示均未在 OPD2515 真机确认。读不到温度时不显示发热注意；该注意只看电池温度（不使用热策略 API，不新增权限）。`（未安装）` 仅在名称未找到时显示，预设不会自动删除。
- **v0.1.3 未验证：** [清理未安装预设（N 个）] 按钮与确认对话框（最多 20 个 + 另有 N 个）及删除操作、120Hz 页面状态摘要的 `电池 XX.X°C` 行与 40°C 发热注意文、诊断摘要与统一报告中的电池行尚未在 OPD2515 实机验证。读取失败显示 `未确认`，40°C 阈值为保守提示。未安装仅按 NameNotFoundException 判断，不会改动已安装应用的预设、全局投票和设置。
- **v0.1.4 未验证：** [过热时暂停自动重投] 开关、120Hz 页面状态行、Doctor 第 4 行文字、诊断摘要、统一报告与恢复 Diff 在 360dp / 平板横屏下的换行与 TalkBack，以及 sysfs `/sys/class/power_supply/battery/temp` 的 adb shell 读取权限和 40°C 以上实际暂停、38°C 以下恢复行为尚未在 OPD2515 实机验证。40.0/38.0°C 为保守提示，读不到温度时不会暂停。应用显示 Broker `STATUS.thermalPaused`（未连接时按应用电池读取计算）。 v0.1.5：`dumpsys battery` 回退输出格式（`temperature: NNN`）与 asks 线程异步读取、电池行·诊断摘要·统一报告·Doctor 第 4 行的读取来源显示和 360dp·平板横屏换行与 TalkBack、术语说明中的优先级参考表对话框高度与换行未在 OPD2515 真机验证。sysfs 与 dumpsys 都失败时电池温度保持未确认，不触发发热暂停。
- **v0.1.6 未验证：** 事件时间线（最多 12 条·相同状态不重复）、三个排序芯片、重启横幅说明在 360dp / 平板横屏的布局与 TalkBack，以及真机上是否正确记录投票·自动重投·发热暂停进入/恢复·活动模式变化，仍需 OPD2515 实机确认。时间线只记录应用打开或诊断运行时观察到的转换；相同状态连续出现时只更新时间，超过 12 条会丢弃最旧的。开机后重试提示来自海外 ColorOS 17 移植的观察。
- **v0.1.7 未验证：** [清空事件（N 条）] 按钮与确认框在 360dp / 平板横屏的布局和 TalkBack，以及真机上实际清空（保留检查记录、预设和设置）仍需 OPD2515 实机确认。`News.read` 优化仅以 35,438 个用例输出等价比较与 JVM 计时为依据；新遮盖规则（Teams Webhook、Square、Sentry、GitLab 部署令牌、Airtable PAT）尚未在真实设备诊断文本上确认误报或漏报。多设备 `-s <序列号>` 提示来自文档观察。
- **v0.1.8 未验证：** 序列号输入框、错误提示和带 `-s` 的命令在 360dp / 平板横屏的布局与 TalkBack，以及在 PC 上从多台设备中选择目标并执行复制的命令仍需 OPD2515 / PC 确认。序列号 allowlist、`withAdbSerial`、41,771 例 `maskBizNumbers` 等价比较和 6ms 计时均为 PC JVM 结果，设备 ART 性能未单独测量。新遮盖规则和 `overridePeakRefreshRateIfNeed` 提示基于合成输入与文档观察。
- **v0.2.0 未验证：** SmoothEngine 3（上游引擎 3 着色器与计划）的实际画质与 GPU 时间（上游 PC 测量每帧 +0.3~0.5ms）未在 OPD2515 上测量。`Vrr.mask` 守卫 27,310 例同等情况与约 31ms→约 2.5ms 是 PC JVM 结果，设备 ART 速度未单独测量。API 31 静态检查基于 android-35 `api-versions.xml` 对照编译类引用，未在 Android 12/12L 实机或模拟器运行。新遮盖模式与 SmoothEngine 显示基于合成输入与 JVM 检查。
- **v0.2.8 未验证：** 电池温度 5 分钟过期保护（`Broker.batteryGoodAt`、`Vrr.batteryStale`、`Vrr.freshBatteryTemp`）与 `ColorOs.thermalPausedNow` 的 `Link.alive()` 检查基于 JVM 测试与代码检查；切换主题或系统浅色/深色时更新窗口背景与系统栏（`MainActivity.applyWindowTheme`、`onConfigurationChanged`）基于 PC 编译与 API 31 静态检查，未在 OPD2515 上确认。engine-3 发布的碎片·栏杆改善以及快速火花比 0.23 更模糊的限制来自上游记录，未在 OPD2515 上测量画质。
- **v0.2.7 未验证：** GPU 一行点击 → SmoothEngine 3 帮助对话框的实际显示、48dp 触摸区域、水波纹/焦点环、TalkBack（`contentDescription`）及六种语言文案，基于 PC JVM 测试、编译与 API 31 静态检查，未在 OPD2515 实机上确认。铁丝网/瓷砖重复纹理注意来自上游 CHANGELOG 0.24·PR #49（Retroid Pocket Duo，160px 重复纹理试验），四项深度审计修复（`Vrr.belowTopSetting`、`Vrr.eventDetail`、`Live` watch 空行、`Broker` 电池回退）也仅基于 JVM 测试与代码检查。
- **v0.2.6 未验证：** “画质与延迟”卡片 GPU 一行的实际显示（启动时只有 SoC，随后由诊断线程的 EGL 查询和引擎 Vulkan 行刷新）、360dp/平板横屏换行与 TalkBack、六种语言文案，以及 `s_vote_note` 耗电注意文案均基于 PC JVM 测试、编译与 API 31 静态检查，未在 OPD2515 实机确认。`QTI`/`qcom`/Unknown SoC 判定修正与报告 112 字限制同样是 JVM 测试结果。
- **v0.2.5 未验证：** 新 GPU 一行背后的真实 Vulkan 引擎行、EGL `GL_RENDERER` 查询和 `Build.SOC_*` 值，以及 360dp/平板横屏换行、TalkBack 与六种语言显示，均基于 PC JVM 测试、编译与 API 31 静态检查，尚未在 OPD2515 实机确认。`Feedback.address` 按字符裁剪与 `Lang.told(null)` 防护也仅经 JVM 测试。
- **v0.2.4 未验证：** 新的一行受保护窗口提示（诊断摘要、统一报告、120Hz Doctor 卡片）在 360dp/平板横屏的换行与 TalkBack、在 Android 12/13 与 14+ 上的实际显示、以及历史/事件时间戳边界归一化，基于 PC JVM 测试、编译与 API 31 静态检查，尚未在 OPD2515 实机确认。
- **v0.2.3 未验证：** 不动点遮盖的实际诊断输出、新 `s_guard_note` 注意文在画质与延迟设置中的 360dp/平板横屏布局与 TalkBack、引擎 null 文字防护均基于 JVM 测试与编译；未在 OPD2515 实机确认。一般版 SmoothEngine 3 与 OPD2515 实机验证仍未完成。
- **v0.2.2 未验证：** 设备栏与 issue 标题遮盖及 `Feedback.address`/`form` 改动、引擎包条目上限（64）、`Pack.read(File)`、`engine-new.dll` 清理、引擎下载重定向与校验和路径、诊断中的引擎问题行均基于 JVM 测试与编译；未在 OPD2515 实机确认实际下载与显示。一般版 SmoothEngine 3 与 OPD2515 实机验证仍未完成。
- **v0.2.1 未验证：** 新增 Glossary `smoothengine` 条目与出处 `?` 按钮布局（360dp/平板横屏换行、TalkBack）、HUD 尺寸限制与 `FG_GUARD` 保护在实际插帧叠加层中的表现、engine.txt 严格解析错误路径未在 OPD2515 实机确认。审计修正基于 JVM 测试与编译；一般版引擎 3 的画质与 GPU 时间（每帧 +0.3~0.5ms 为上游 PC 测量）仍未在 OPD2515 测量。
- **v0.1.9 未验证：** 序列号 `[清除]` 按钮与单行布局在 360dp / 平板横屏的换行和 TalkBack，以及实际点击行为尚未在 OPD2515 真机确认。`sortApps` 40,000 例等价性与约 20ms→约 3ms 是 PC JVM 结果，未单独测量设备 ART 速度。API 33 兼容性修复依据代码、编译与类方法引用检查，未在 Android 12/12L 真机或模拟器上运行。新遮盖模式与上游引擎 3 提示依据合成输入与 Releases 页面观察。
- **v0.0.9 未验证：** 变更警告徽标、最近检查变化记录卡片、清空记录确认框在 360dp/平板横屏的换行与 TalkBack，免 root 检查 3 项与自动重投注意显示，以及 8KB 边界恢复均未在 OPD2515 真机上确认。快照仅在应用完成诊断时记录，免 root 或 dumpsys 失败时 `mount`/`TouchIdle` 为未知并跳过比较。
- **免 root：** 无法关闭 TouchIdle JSON 本身；`force_pad_floor_fps` 最多把空闲下限提到 60Hz；ColorOS 17 可能覆盖 `peak_refresh_rate` / `min_refresh_rate`。
- **临时 root：** 完整重启会解除 bind-mount 回到原厂；软重启期间屏幕可能黑 10~20 秒；缺少任一键会拒绝应用。
- **更新：** 未认证调用 GitHub API 在限流时可能返回 403（应用会说明并重试）。
- **PC 安装器：** 本版本仅提供 APK，不含原版的 Windows 安装工具。

---

## 出处与许可

- **原版：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25**（2026-12-28 引擎 3，`engine-3` 分支）及源码。
- **许可：** **GPL-3.0-or-later**（[LICENSE](LICENSE)）+ **署名例外**（[LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)）；第三方软件见 [THIRD_PARTY.md](THIRD_PARTY.md)。无任何担保。
- **SmoothOS 修改：** 包名 `local.fg.control` → `dev.warage.smoothos`；应用名 SmoothOS；0.1.4（versionCode 14）；新启动图标；ColorOS 17 TouchIdle 解锁（键检查、非破坏副本补丁、`nsenter -t 1 -m mount --bind`、软重启、一键 `umount` 恢复、诊断）；免 root 刷新率防护（120Hz 投票、带冷却/电量/次数的自动重投、五项设置读写还原、游戏助手说明）；六语界面；纯黑白主题；折叠设置；WaraGe/SmoothOS 自动更新；诊断遮盖；设置备份/恢复 JSON；CMD/PowerShell/Shell 命令助手。
  - v0.0.2：免 root 按应用刷新率（`oplusscreenmode` 12）、实际活动模式验证（`cmd display get-active-mode 0`）、`service call` 返回值解读、最高刷新率特殊值 1 策略、360dp 按钮纵向排列、遮盖/备份 JSON/更新标签审计修复。
  - v0.0.3：快捷设置 120Hz 投票磁贴（`SmoothOsTileService`）、自动检测支持刷新率并禁用不支持的芯片、`dumpsys display` 诊断、字体缩放上限与纯色对话框审计、遮盖与解析强化。
  - v0.0.4：按应用刷新率预设持久保存与 120Hz 页顶部一键重新应用（逐应用成功/拒绝摘要、全局投票警告），备份 JSON 新增可选 `appRates` 字段（最多 128 个校验），SurfaceFlinger timestats 实际显示刷新率诊断与三个命令页补强，更新检查 5 秒重试·失败原因诊断·重定向 allowlist·临时文件清理，ReDoS 线性化（引号秘密值正则、serviceResult）与回归测试，纯黑白调色板整理。
  - v0.0.5：120Hz 页实际显示 FPS 测量界面（timestats 开始·查看结果·停止，投票·活动模式·实际显示 FPS 三方对照与判定）、三个桌面快捷方式、不新增权限而用 `boot_id` 比较显示的重启后预设横幅（默认关闭），`exec`/`Broker.shell`/`ask` 流·超时·stderr·忙碌锁审计修复，timestats 小数边界、JSON 1MB 上限、`force_pad_floor_fps` 导出归一化、`Update.follow` 断开连接泄漏修复。
  - v0.0.6：120Hz Doctor 一键状态检查卡（7 项信号灯·先做的一行·全部/需处理筛选·遮盖复制）、应用预设列表搜索与全部清除、ADFR 显示，以及时钟回退·代理项·遮盖遗漏·诊断锁·broker 泄漏等审计修正。
  - v0.0.7：易懂术语说明（? 按钮·6 种语言·一行要点+注意）、Doctor 需处理项与 4 行状态检查的定制 ADB 脚本（仅复制·免 root/su 分区·allowlist 校验）、PRIORITY_MEMC 优先级提示，以及遮盖·锁·UI 审计修正。
  - v0.0.8：备份恢复 Diff 预览·上次检查时间·24 小时建议重新检查·一次性 What's New 徽标、低于最高档设置键提示，以及 1MiB·versionCode 验证和遮盖·broker·时间戳审计修正。
  - v0.1.0: 自动重投指数退避（1→2→4→8 分钟·稳定 60 秒/手动投票/重置时清除·时钟回拨安全）、一键 120Hz 状态报告、重投后刷新率诊断记录（自主发现）、遮盖·测试令牌·UI 审计修正。
  - v0.1.1：Doctor 逐行一键详情/处理对话框（判定·依据·术语·仅复制命令）、分享报告（ACTION_SEND·遮盖·不新增权限）、新增两个术语（插帧助手/临时 root·活动模式）、活动模式注意点（自主发现）、审计修正。
  - v0.1.2：按应用预设筛选芯片（全部/已指定/未指定·数量·未安装标记）、0 条原因说明与重置、Doctor 摘要徽标与筛选数量联动、电池 40°C 发热保护注意（自主发掘）、审计修正（首次构建 Doctor 筛选崩溃·NaN·历史竞态·60Hz 最大值·校验和·单调时钟·遮盖）。
  - v0.1.3：仅批量清理未安装应用预设（确认列表、最多 20 个 + 另有 N 个，保留已安装预设、全局投票和设置）、120Hz 页面/诊断/统一报告的电池 XX.X°C 一行与 40°C 发热保护注意（自主发掘）、审计修复（保留 emoji 代理对、扩大遮盖、磁贴竞争、快捷方式返回值、显示状态部分更新、导入净化、Error 时 busy 卡死、Broker 可见性）。
  - v0.1.4：过热时自动重投暂停开关（默认关闭、40.0/38.0°C 迟滞、手动投票始终可用、温度未确认时不暂停）、Broker 读取 sysfs 电池温度并在 STATUS 返回 thermalPaused、120Hz 页面/Doctor 第 4 行/诊断/统一报告/备份 JSON·Diff 反映、审计修复（Broker tell 卡死·appops 泄漏、act/reread/applyBackup 卡死、Slack Webhook·GitLab Runner 令牌·X Bearer 遮盖、JSON 前导 0）。
  - v0.1.5：Broker 的 dumpsys battery 电池温度回退（Vrr.parseDumpsysBatteryTemp）与读取来源（sysfs/dumpsys/broadcast）显示、ColorOS 刷新率优先级参考表（术语说明·Doctor 第 4 行，六种语言）、OTA 注意（自主发掘）、审计修复（parseActiveMode 回退键词边界，遮盖遗漏 GOCSPX-·Shopify·Figma·Postman·Vault hvs.·age 密钥）。
  - v0.1.6：最近状态转换事件时间线（本机最多 12 条·相同状态不重复·诊断卡片/报告/诊断摘要·Vrr.mask）、按应用预设排序芯片（名称/刷新率/未安装置底，Vrr.sortApps）、开机后重试提示（自主发掘）、Vrr.mask 必要条件守卫优化（最坏恶意输入约 310ms→数十 ms，ReDoS 7.6s→1.3s）、审计修复（exportBackup 主题·语言校验，parseHistory/parseEvents schema 拒绝，Broker 电池回退代际竞态）。
  - v0.1.7：最近状态转换事件 [清空事件（N 条）]（显示数量的不透明确认框，仅删除 eventTimeline）、无正则的线性 `News.read` 解析（2 万行恶意输入约 80ms→数 ms，35,438 个用例 0 差异）、Vrr.mask 新增（Square/Sentry/GitLab 部署令牌/Airtable PAT/Teams Webhook）、审计修复（clipCodePoints 孤立代理项、事件基线 EV_LOCK、MainActivity 线程启动保护）、多设备 adb `-s <序列号>` 提示（自主发掘）。
  - v0.1.8：检查与恢复命令折叠区可选设备序列号 (-s) 输入框（严格 allowlist，自动应用于三个标签页、状态检查、Doctor 需处理命令和逐行命令；无效值只显示错误；Vrr.cleanSerial/withAdbSerial）、Vrr.mask 企业登记号线性扫描与字符存在/连续长度/电话形状守卫（恶意输入约 55ms→约 6~15ms，与旧实现 41,771 例 0 差异）、自主发掘（dsk66625 overridePeakRefreshRateIfNeed 提示）、审计修复（looksLikeInjection 多换行、clip/clipCodePoints 孤立低代理项、Broker 线程启动守卫、ColorOs.clearPresets 空值守卫、Vrr.mask glptt-/glsoat-·PlanetScale·Brevo xkeysib-）。
  - v0.2.8: 电池温度缓存 5 分钟过期保护(Broker.batteryGoodAt、Vrr.batteryStale、Vrr.freshBatteryTemp，保留 20 秒缓存与异步回退、STATUS 如实报告)，自主发掘(engine-3 发布 6f69420：碎片·细线减少、快速转动时保留栏杆 → g_smoothengine_core 六种语言)，深度审计(MainActivity.applyWindowTheme·onConfigurationChanged、ColorOs.thermalPausedNow Link.alive())，VrrTest v028 回归。
  - v0.2.7：点击画质与延迟卡片 GPU 一行 → SmoothEngine 3 帮助（Glossary `smoothengine`，48dp 触摸、水波纹、焦点环、`contentDescription` 刷新），自主发掘（上游 CHANGELOG 0.24·PR #49：铁丝网/瓷砖密集重复纹理与极小而快速物体注意加入 `g_smoothengine_caveat` 六种语言），深度审计（`Vrr.belowTopSetting` peak=min=1 误报、`Vrr.eventDetail` 零下温度、`Live` watch 空行 AIOOBE、`Broker` 电池回退 NaN 覆盖），`VrrTest` v027 回归，16,323 项检查。
  - v0.2.6：“画质与延迟”卡片 GPU 状态一行（只读缓存、主线程无 EGL；上游验证范围同一系列/未验证/未确认 + GPU 90% 负载时 Reduced size 提示，六种语言 s_gpu_line_in·s_gpu_line_out·s_gpu_line_unknown），自主发掘（海外 ColorOS 17 报道：保持最高刷新率多耗电约 5~10% 已加入 s_vote_note 六种语言），深度审计（QTI/qcom·SM/SDM/MSM 型号与 Unknown SoC 的 GPU 范围判定修正，报告 GPU 行 96→112 字），VrrTest 16,261 项检查。
  - v0.2.5：诊断摘要与统一报告新增 GPU/渲染器一行（引擎 Vulkan GPU、EGL 回退、SoC，与上游四款 Snapdragon/Adreno 验证范围比较，读取失败显示未确认，不新增权限、权限保持 9 个），自主发掘（将 v0.25 README 的 GPU 90% 注意以六种语言加入 Glossary smoothengine），深度审计（修复 Feedback.address 单行长尾超过 7,500 字上限、Lang.told null 防护），VrrTest 16,098 项检查。
  - v0.2.4：在诊断摘要、统一报告与 120Hz Doctor 卡片中一行显示受保护窗口（无痕模式、银行应用）限制（Android 12~13 不支持、14 以上支持，六种语言 s_guard_limit·s_guard_support），修正 CHANGELOG v0.2.3 的 API 引用数（10,148→10,149），自主发掘（上游 0.25 验证设备仅四款 Snapdragon/Adreno——Glossary smoothengine 六种语言），深度审计（历史/事件导出时间戳边界往返缺陷修复，VrrTest 15,947 项检查）。
  - v0.2.3：Vrr.mask 幂等性（识别已遮盖的值、规则重复至不动点，VrrTest 回归与 9,000 例模糊测试）、tools/feedback/devices.py 与 tools/api_check.py 边界输入处理及 api_check_test.py、MainActivity null 文字防护、受保护窗口注意文 s_guard_note（自主发掘：上游 Engine 2 说明）、VrrTest 15,254 项检查。
  - v0.2.2：反馈设备栏·issue 标题统一应用 Vrr.mask（Feedback.address/form）、引擎包 ZIP 条目上限（64）、Pack.read(File,max)、engine-new.dll 清理与 maker.txt 扫描上限、Packs.fetch 经 Update.follow 跟随重定向、堵住静默跳过校验和路径并清理 .part/.dl、Live.clipWatch 速率文字 12 字符、诊断加入 Packs.problem（自主发掘：上游 0.25 失败原因记录原则）、FeedbackTest/PackTest 回归测试、VrrTest 15,167 项检查。
  - v0.2.1：Glossary 与出处·许可证加入 SmoothEngine 3 说明（六种语言：range.comp、上游 PC +0.3~0.5ms/帧、爆炸/快速火花限制、GPL-3.0-or-later + 署名例外），审计修正（engine.txt number 严格解析、HUD 尺寸限制、FG_GUARD 保护、Feedback.address 位置安全、Vrr.mask Grafana Cloud glc_ 模式），devices.py SmoothEngine 标记回归测试，采用上游 0.25 反馈记录引擎编号做法。
  - v0.2.0：内置引擎升级到上游 2026-12-28 引擎 3 源码（SmoothEngine 3，保留 GPL-3.0-or-later + 署名例外），新增 API 31 静态检查（tools/api_check.py）并把 live 的 API 33 调用改为反射，Vrr.mask 关键词:值线性守卫（恶意输入约 31ms→约 2.5ms，27,310 例 0 差异），出处与许可证/诊断/状态报告显示 SmoothEngine，审计修正（Supabase secret key·Neon·Databricks PAT·Hugging Face org·Grafana eyJrIjoi 模式，ColorOs.exec 中断标志）。
  - v0.1.9：复制命令设备序列号 [清除] 紧凑按钮（Vrr.hasSerialToClear）、Vrr.sortApps 排序键预计算（Schwartzian transform，与旧实现 40,000 例 0 差异，PC JVM 恶意输入约 20ms→约 3ms）、自主发掘（qoqoqi 0.25 发布文件仅换为引擎 3）、审计修复（Android 12/12L API 33 方法兼容、Broker.ask 子进程泄漏、Vrr.mask New Relic·Grafana·SonarQube·RubyGems·Pinecone·Netlify·Azure AccountKey/Subscription-Key）。
  - v0.0.9: Doctor 状态变化检测·最近检查变化记录（最多 16 条·8KB 安全恢复·清空记录）、免 root 实战检查 3 项、自动重投注意（自主发现），以及 JSON 解析·遮盖·更新·broker 审计修正。
- **外部参考：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)、[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)。其代码未进入着色器或引擎。
- **更多参考（v0.0.2）：** [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot)（各版本 `IOplusScreenMode` 事务表、`requestRefreshRateWithToken`、`setAppOverrideRefreshRate` 权限）、[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)（`peak_refresh_rate`/`min_refresh_rate=1` 最高刷新率特殊值与按应用指定）。其中没有它们的代码。 · [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)
- **更多参考（v0.0.4）：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的 `dumpsys SurfaceFlinger --timestats` 验证步骤（`displayRefreshRate`）、[TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) 的基于 SurfaceFlinger 的刷新率监测、[FloppyPuff/Framely](https://github.com/FloppyPuff/Framely) 关于 ColorOS 17 `oplusscreenmode` 无令牌投票与按应用设置的说明、上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（更新检查 5 秒重试与失败原因记录）。仅参考原理，未复制代码。
- **更多参考（v0.0.5）：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的 timestats 实测（触摸中 120 fps → 松手 15 秒后 60 fps，此时发送投票仍为 60）、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) 的 `force_pad_floor_fps` 开关语义（0=50Hz，所有非 0 值=60Hz）与保持限制、[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) 不提供 60Hz 档位的原因。仅参考原理，未复制代码。
- **更多参考（v0.1.9）：** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) v0.25（2026-12-27 发布，2026-12-28 仅将发布文件换为引擎 3，应用版本和名称不变）。
- **更多参考（v0.2.0）：** [qoqoqi/android-frame-interpolation engine-3](https://github.com/qoqoqi/android-frame-interpolation/releases/tag/engine-3) 与 [`engine-3` 源码分支](https://github.com/qoqoqi/android-frame-interpolation/tree/engine-3) — 按 GPL-3.0-or-later + `LICENSE-EXCEPTION.md` 反映 2026-12-28 引擎 3 源码（着色器与计划）并显示为 SmoothEngine 3。
- **源码：** [github.com/WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS) · 原版 [github.com/qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)

Android、OPPO、OPPO Pad Mini、ColorOS 等名称是各自所有者的商标，本项目与其无关。
