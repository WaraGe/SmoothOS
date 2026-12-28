# SmoothOS

[한국어](README.md) | [English](README.en.md) | **简体中文** | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="docs/icon.png" width="160" alt="SmoothOS 图标">

**SmoothOS** 是在 Android 屏幕的两帧之间插入新帧的应用。它基于开源项目 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25（引擎 2）** 修改，面向 OPPO Pad Mini **OPD2515（ColorOS 17.0.1.201 CN01）**：针对 ColorOS 17 的 **TouchIdle (OTI)** 策略在最后一次触摸 2.5~3.5 秒后让面板保持 120Hz 但绘制 (SW) 掉到 60Hz 的问题，在**免 root（官方）与临时 root（su）两种模式**下尽量解决。

- 应用：**SmoothOS** · 包名：**`dev.warage.smoothos`** · 仓库：[WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS)
- 当前版本 **0.0.3**（versionCode 3），内置引擎 **2**。
- [**下载**](https://github.com/WaraGe/SmoothOS/releases/latest)（`SmoothOS-0.0.3.apk` + `.sha256`） · [更新日志](CHANGELOG.md) · [ColorOS 17 技术说明](docs/COLOROS.md)

> [!IMPORTANT]
> **尚未在真机验证。** OPD2515 官方与临时 root 均未实机测试，仅通过代码与 JVM 单元测试。TouchIdle 解锁、120Hz 投票、刷新率设置、自动重投与游戏助手绕过都必须在设备上确认。应用内也会显示同样的限制。

---

## 双模式：免 root（官方）+ 临时 root（su）

| | 免 root（官方）— 基础插帧 + 刷新率防护 | 临时 root（su）— 完全关闭 TouchIdle |
|---|---|---|
| 插帧（原版 v0.25，引擎 2） | ✅ | ✅ |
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
- **三种命令页：** Windows CMD（`findstr`，引号安全）、PowerShell、Shell，一键复制。
- **出处与许可：** 应用内可读 GPL-3.0、署名例外与第三方软件全文。
- **图标：** 纯黑底 + 三层帧插值动效符号（adaptive `#000000` + foreground + legacy/round mipmap）。

---

## 安装与使用

1. 从 [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) 下载 `SmoothOS-0.0.3.apk` 安装（Android 12+，arm64）。包名与原版不同，可并存安装。
2. 要使用插帧，在应用的**连接**页面在本机注册（Wi-Fi + 无线调试）或用同一设备的 adb 连接，方式同原版 v0.25。
3. 在 **120Hz** 页面：
   - 查看模式徽章（临时 root / 免 root）、TouchIdle、挂载状态与当前刷新率。
   - 临时 root 时打开 **关闭 TouchIdle — 临时 root(su)**，先看键检查，再按应用/恢复。
   - 免 root 时在**刷新率防护**中使用 120Hz 投票、自动重投与设置值。
   - 免 root 时，在“按应用指定刷新率（免 root）”折叠中为已选游戏或输入的包名指定 120Hz/144Hz/90Hz/默认（解除），并在顶部“实际活动模式”确认实际效果。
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
- **免 root：** 无法关闭 TouchIdle JSON 本身；`force_pad_floor_fps` 最多把空闲下限提到 60Hz；ColorOS 17 可能覆盖 `peak_refresh_rate` / `min_refresh_rate`。
- **临时 root：** 完整重启会解除 bind-mount 回到原厂；软重启期间屏幕可能黑 10~20 秒；缺少任一键会拒绝应用。
- **更新：** 未认证调用 GitHub API 在限流时可能返回 403（应用会说明并重试）。
- **PC 安装器：** 本版本仅提供 APK，不含原版的 Windows 安装工具。

---

## 出处与许可

- **原版：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25**（引擎 2）。
- **许可：** **GPL-3.0-or-later**（[LICENSE](LICENSE)）+ **署名例外**（[LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)）；第三方软件见 [THIRD_PARTY.md](THIRD_PARTY.md)。无任何担保。
- **SmoothOS 修改：** 包名 `local.fg.control` → `dev.warage.smoothos`；应用名 SmoothOS；0.0.3（versionCode 3）；新启动图标；ColorOS 17 TouchIdle 解锁（键检查、非破坏副本补丁、`nsenter -t 1 -m mount --bind`、软重启、一键 `umount` 恢复、诊断）；免 root 刷新率防护（120Hz 投票、带冷却/电量/次数的自动重投、五项设置读写还原、游戏助手说明）；六语界面；纯黑白主题；折叠设置；WaraGe/SmoothOS 自动更新；诊断遮盖；设置备份/恢复 JSON；CMD/PowerShell/Shell 命令助手。
  - v0.0.2：免 root 按应用刷新率（`oplusscreenmode` 12）、实际活动模式验证（`cmd display get-active-mode 0`）、`service call` 返回值解读、最高刷新率特殊值 1 策略、360dp 按钮纵向排列、遮盖/备份 JSON/更新标签审计修复。
  - v0.0.3：快捷设置 120Hz 投票磁贴（`SmoothOsTileService`）、自动检测支持刷新率并禁用不支持的芯片、`dumpsys display` 诊断、字体缩放上限与纯色对话框审计、遮盖与解析强化。
- **外部参考：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)、[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)。其代码未进入着色器或引擎。
- **更多参考（v0.0.2）：** [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot)（各版本 `IOplusScreenMode` 事务表、`requestRefreshRateWithToken`、`setAppOverrideRefreshRate` 权限）、[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)（`peak_refresh_rate`/`min_refresh_rate=1` 最高刷新率特殊值与按应用指定）。其中没有它们的代码。 · [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)
- **源码：** [github.com/WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS) · 原版 [github.com/qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)

Android、OPPO、OPPO Pad Mini、ColorOS 等名称是各自所有者的商标，本项目与其无关。
