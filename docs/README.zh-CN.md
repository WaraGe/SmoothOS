<div align="center">

# SmoothOS

[한국어](../README.md) | [English](README.en.md) | **简体中文** | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="icon.png" width="140" alt="SmoothOS icon">

**在 Android 屏幕相邻帧之间插入新帧、让画面更流畅的补帧应用**

基于开源项目 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（引擎 6），在 OPPO Pad Mini **OPD2515（ColorOS 17）** 上，以**免 root（原厂）**和**临时 root（su）**两种模式解决最后触控后绘制掉到 60Hz 的 **TouchIdle（OTI）** 问题。

[![Latest release](https://img.shields.io/github/v/release/WaraGe/SmoothOS?label=release&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases/latest) [![Downloads](https://img.shields.io/github/downloads/WaraGe/SmoothOS/total?label=downloads&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases) [![Stars](https://img.shields.io/github/stars/WaraGe/SmoothOS?label=stars&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/stargazers) [![Issues](https://img.shields.io/github/issues/WaraGe/SmoothOS?label=issues&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/issues)<br>
[![Android SDK](https://img.shields.io/badge/Android%20SDK-31%2B%20%28minSdk%29%20%C2%B7%2034%20%28target%29-3DDC84)](../app/AndroidManifest.xml) [![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](../LICENSE) [![Device](https://img.shields.io/badge/OPPO%20Pad%20Mini-OPD2515-1F6F5C)](COLOROS.md) ![Languages](https://img.shields.io/badge/languages-6-555)

[**⬇ 下载最新版本（SmoothOS-1.1.0.apk）**](https://github.com/WaraGe/SmoothOS/releases/latest) · [更新记录（Releases）](https://github.com/WaraGe/SmoothOS/releases) · [应用内使用说明（HTML）](../app/guide/사용설명서.html)

当前版本 **1.1.0**（versionCode 70） · 包名 `dev.warage.smoothos` · 内置引擎 **SmoothEngine 8**

</div>

---

<div align="center">

### 应用内使用说明画面预览

应用自带使用说明（`app/guide/사용설명서.html`）中的真实画面说明图片。

<table>
  <tr>
    <td align="center"><img src="../app/guide/app.png" width="420" alt="首页"><br><sub><b>首页</b> — 何时开启（关闭 / 仅所选游戏 / 始终开启）、选择游戏、游戏内帧率显示窗</sub></td>
    <td align="center"><img src="../app/guide/advanced.png" width="420" alt="画质与延迟"><br><sub><b>画质与延迟</b> — 优先项（自动 / 低延迟模式 / 稳定优先）、均匀间隔、降低分辨率处理</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/lab.png" width="420" alt="实验室"><br><sub><b>实验室</b> — 把 30fps 游戏补到 120fps、提前获取测试引擎、允许自制引擎（DLL）</sub></td>
    <td align="center"><img src="../app/guide/settings.png" width="420" alt="连接"><br><sub><b>连接</b> — 在本机注册、USB 调试·Wi‑Fi·通知状态、注册有效期</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/pair.png" width="420" alt="在本机注册"><br><sub><b>在本机注册</b> — 检查开发者选项·USB 调试·Wi‑Fi·通知四项，并在设置中输入代码</sub></td>
    <td align="center"><img src="../app/guide/engine.png" width="420" alt="测试引擎"><br><sub><b>测试引擎 · 引擎 DLL</b> — 提前获取新引擎、以 DLL 文件放入自制引擎</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/about.png" width="420" alt="应用信息"><br><sub><b>应用信息</b> — 检查更新、发送意见（免登录 · GitHub Issue）</sub></td>
    <td align="center"><img src="../app/guide/tool.png" width="420" alt="补帧安装工具"><br><sub><b>PC 安装工具</b> — USB 连接 · 安装 · 在本机注册（推荐） · 在设备上使用</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/notice.png" width="420" alt="配对码通知"><br><sub><b>配对码通知</b> — 请输入配对码（6 位代码）</sub></td>
    <td align="center"><img src="../app/guide/fps.png" width="140" alt="帧率显示窗"><br><sub><b>帧率显示窗</b> — 游戏内显示实际补帧帧率（例：119 fps · 原始 118）</sub></td>
  </tr>
</table>

</div>

---

## 主要功能

| 功能 | 说明 |
|---|---|
| **补帧** | **SmoothEngine 8**（上游 engine 6·7·8 源码；实验引擎选择器 6·7·8）在屏幕帧之间插入新帧，让游戏和视频更流畅。 |
| **120Hz 防护** | 120Hz 投票（`service call oplusscreenmode`）、按应用设置刷新率并保存预设与一键重新应用、掉到 60Hz 时自动重新投票。 |
| **解除 TouchIdle（临时 root）** | 绝不覆盖原 `oplus_vrr_config.json`，而是把副本 `mount --bind` 后软重启。一键恢复；完全重启自动回到原厂。 |
| **120Hz Doctor** | 以红绿灯方式检查 7 项（连接、TouchIdle、挂载、实际激活模式、设置值、投票冲突、实际显示 FPS），并给出可复制的修复命令。 |
| **刷新率工具** | 快捷设置磁贴一键 120Hz 投票、实际显示 FPS 测量（SurfaceFlinger timestats）、刷新率设置值读取/应用/恢复、过热（40°C 以上）时暂停自动重新投票、设置备份/恢复 JSON、诊断报告复制·分享。 |
| **应用内更新** | 从 GitHub Releases 检查新版本 → 校验 SHA-256 → 安装。支持六种语言（한국어·English·简体中文·繁體中文·日本語·ไทย）与纯白/纯黑主题。 |

### 免 root（原厂）与临时 root（su）对比

| 可以做的事 | 免 root（原厂） | 临时 root（su） |
|---|:---:|:---:|
| 补帧（SmoothEngine 8） | ✅ | ✅ |
| 120Hz 投票 · 按应用刷新率 | ✅ 通过补帧助手执行 | ✅ |
| 查看实际激活模式 · 自动重新投票 | ✅ | ✅ |
| 读取/应用/恢复刷新率设置值 | ✅ | ✅ |
| 关闭 TouchIdle（`oplus_vrr_config.json`） | ❌ 只读分区 | ✅ 副本 bind-mount + 软重启 |
| 一键恢复 | — | ✅ `umount` + 软重启 |

> **尚未在真机验证。** 只通过了代码与 JVM 单元测试；TouchIdle 解除、120Hz 投票、刷新率设置、自动重新投票、游戏助手绕过都未在 OPD2515 上实测。应用内也显示同样的限制。

## 支持环境

| 项目 | 内容 |
|---|---|
| 设备 | OPPO Pad Mini **OPD2515**（ColorOS 17.0.1.201 CN01） |
| Android | Android 12 以上（minSdk 31）· arm64 |
| 补帧连接 | 在应用**连接**页面注册本机（Wi‑Fi + 无线调试），或使用同一设备的 adb · **不需要单独的 Shizuku 应用** |
| 临时 root | **可选** — 仅免 root 即可使用补帧和刷新率防护；解除 TouchIdle 需要 su |
| 权限 | 9 个（见下方折叠） |

## 安装与使用

1. 从 [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) 下载 `SmoothOS-1.1.0.apk` 并安装。可用 `.sha256` 校验完整性；包名与原版不同，可并存安装。
2. 在**连接**页面注册本机（Wi‑Fi + 无线调试）或用 adb 连接。有临时 root（su）时通过 su 运行。
3. 在 **120Hz** 页面查看状态徽章（临时 root/免 root）与 TouchIdle、挂载、当前刷新率，然后：
   - 临时 root 时，在 **解除 TouchIdle — 临时 root（su）** 折叠中点击应用或恢复（先显示密钥检查结果）；
   - 免 root 时，在 **刷新率防护** 折叠中使用 120Hz 投票、自动重新投票与设置值，在 **按应用指定刷新率（免 root）** 折叠中为各应用指定刷新率。
4. 重启后按 **重新应用已保存的应用预设（N 个）** 按钮，一次重新发送所有保存的按应用刷新率。

> **国际版 ROM（OPD2516 等）：** 没有 ColorOS 刷新率服务（`oplus_vrr_service`）的 ROM 上，120Hz 投票、按应用刷新率、TouchIdle 解除无法使用，应用会在诊断中提示。

<details>
<summary><b>安装前准备 — 连接与无线调试</b></summary>

1. 在平板 **设置 → 关于平板 → 版本号** 连按 7 次开启开发者选项，并打开 **USB（或无线）调试**。
2. 在应用 **连接** 页面打开 **在本机注册**，会显示开发者选项、USB 调试、Wi‑Fi、通知四项是否已开启。
3. 允许通知后，设置界面会以通知显示 6 位 **配对码**，把代码输入应用即完成注册。注册后即使连接中断，应用也会在 Wi‑Fi 下自动重连。
4. 有 PC 时可以用随附的 **补帧安装工具**（`app/guide/tool.png`）按 USB 连接 → 安装 → 在本机注册（推荐）的顺序操作。没有 PC 也可以使用。

</details>

<details>
<summary><b>临时 root（su）— 解除 TouchIdle 的工作原理</b></summary>

1. 绝不覆盖 `/my_product/etc/oplus_vrr_config.json` 原文件。
2. 先检查原文件中 `touch_idle`、`hw_enable`、`sw_enable`、`touch_frame_change` 四个键是否都存在且为 true/false；任何一个缺失或类型不同就什么都不改并中止。
3. 通过后，把副本中的四个值都改为 `false`，用 `nsenter -t 1 -m mount --bind` 挂到 PID 1 的挂载命名空间。原文件副本保存在 `/data/local/tmp/smoothos/oplus_vrr_config.original.json`。
4. 回读确认四个键都为 `false` 后，发送 `setprop ctl.restart zygote`（软重启）。
5. **一键恢复**执行 `nsenter -t 1 -m umount` 后软重启。**完全重启**会解除挂载并回到原厂。

前提：Shark-en 等临时 root 并在 KernelSU 中允许 SmoothOS。没有 root 时按钮不可用，应用以免 root 模式运行。

</details>

<details>
<summary><b>免 root 模式使用的命令与行为</b></summary>

- 120Hz 投票：`service call oplusscreenmode 4 i32 1 i32 3`（取消 `i32 0 i32 3`）。只要补帧助手（adb shell uid 2000）已连接，免 root 也能执行。
- 按应用刷新率：`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`（rateId `1`=90Hz、`2`=60Hz、`3`=120Hz、`4`=144Hz、`7`=165Hz、`0`=取消）。属系统内存状态，重启会重置，因此需重新应用已保存的预设。
- 查看实际激活模式：`cmd display get-active-mode 0`（例如 `120.00 Hz (Mode ID 1)`）。投票结果与实际生效分开显示。
- 5 种刷新率设置值（`force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、`user_refresh_rate`、`oplus_customize_screen_refresh_rate`）读取/应用/恢复，应用历史与一键撤销。
- 自动重新投票：补帧中掉到 60Hz 时再次投 120Hz（冷却、电量 15% 下限、10 分钟最多 8 次；30 秒内两次则 1→2→4→8 分钟退避）。有过热暂停开关（默认关，40°C 以上暂停、38°C 以下恢复）与省电时暂停。
- 自动检测支持的刷新率（`Display.getSupportedModes`）、基于 SurfaceFlinger timestats 的实际显示 FPS 测量、应用预设的搜索/筛选/排序/未安装清理、设置备份/恢复 JSON。
- 快捷设置磁贴 `SmoothOS 120Hz 投票`、桌面应用快捷方式（120Hz 页面 · 重新应用应用预设 · 复制诊断摘要）、重启后重新应用预设的横幅提示。

</details>

<details>
<summary><b>权限与注意事项</b></summary>

- 共 9 个权限：`INTERNET`·`ACCESS_NETWORK_STATE`（检查更新）、`RECEIVE_BOOT_COMPLETED`（开机后提示重新应用预设）、`POST_NOTIFICATIONS`·`FOREGROUND_SERVICE`（不用 PC 注册时的配对码通知）、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（打开电池优化排除页面）、`REQUEST_INSTALL_PACKAGES`（更新安装页面）、`SYSTEM_ALERT_WINDOW`（刷新率窗口的触控区域）、`WRITE_SECURE_SETTINGS`（注册时由应用经 adb 直接授予，用于短暂开启无线调试）。
- **尚未在真机验证。** 只通过了代码与 JVM 单元测试；TouchIdle 解除、120Hz 投票、刷新率设置、自动重新投票、游戏助手绕过都未在 OPD2515 上实测。应用内也显示同样的限制。
- 免 root 无法关闭 TouchIdle JSON（只读分区，开机只读一次）。`force_pad_floor_fps` 最多把空闲下限提到 60Hz，ColorOS 17 可能覆盖 `peak_refresh_rate`/`min_refresh_rate`。
- 临时 root：完全重启会解除 bind-mount 回到原厂；软重启时屏幕可能熄灭 10~20 秒。只要有一个必需键缺失就拒绝应用。
- **国际版 ROM（OPD2516 等）：** 没有 ColorOS 刷新率服务（`oplus_vrr_service`）的 ROM 上，120Hz 投票、按应用刷新率、TouchIdle 解除无法使用，应用会在诊断中提示。
- 更新以未认证方式调用 GitHub API，请求过多时可能暂时返回 403（会提示重试）。
- 诊断与分享内容会自动遮蔽序列号、MAC、IP、Wi‑Fi 名称、邮箱、令牌等。

</details>

<details>
<summary><b>常见问题</b></summary>

- **不 root 能完全关闭 TouchIdle 吗？** 不能。TouchIdle 设置位于只读分区、开机只读一次，免 root 无法更改。应用改用 120Hz 投票、按应用刷新率和自动重新投票来阻止掉到 60Hz。
- **支持哪些设备？** 以 OPPO Pad Mini **OPD2515**（ColorOS 17.0.1.201 CN01）为准。没有 `oplus_vrr_service` 的国际版 ROM（OPD2516 等）上 120Hz 相关功能无法使用，诊断会告知。
- **软重启后会怎样？** 屏幕可能熄灭 10~20 秒，应用与设置仍保留。完全关机再开会解除挂载回到原厂，此时按 **重新应用已保存的应用预设（N 个）** 一次重新发送预设。
- **重启后按应用刷新率消失了。** 它属于系统内存状态，重启会重置。在 120Hz 页面按 **重新应用已保存的应用预设（N 个）** 即可一次重新发送保存的值。
- **电池变热时会怎样？** 打开过热时暂停自动重新投票开关（默认关）后，40°C 以上只暂停自动重新投票，38°C 以下自动恢复。手动投票、按应用指定、快捷设置磁贴随时可用。
- **更新检查返回 403。** 应用以未认证方式调用 GitHub API，请稍后再试。
- **能和原版应用一起安装吗？** 包名为 `dev.warage.smoothos`，可以并存安装。
- **分享诊断报告安全吗？** 诊断与分享报告会自动遮蔽序列号、MAC/IP、Wi‑Fi 名称、邮箱、令牌等。

</details>

<details>
<summary><b>用户确认设备</b></summary>

<!-- 사용자 확인 시작: tools/feedback/devices.py -->
| 设备 | 芯片 | Android | 已验证版本 | 报告 |
|---|---|---|---|---|
<!-- 사용자 확인 끝 -->

目前为空——尚未在 OPD2515 真机上验证。原反馈工具（`tools/feedback/devices.py`）读写此表。

</details>

<details>
<summary><b>自行编译</b></summary>

需要 JDK 17、Android SDK（`platforms/android-35`、`build-tools/35.0.0`）、Android NDK `r27c`、glslang `16.7`、Python 3（`numpy`、`Pillow`）与 C++ 编译器。

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <key.jks> <password.txt>
bash tools/test.sh
```

签名密钥请放在仓库之外。原理与结构见 [HOW_IT_WORKS.md](HOW_IT_WORKS.md) · [BUILD.md](BUILD.md) · [COLOROS.md](COLOROS.md)。

</details>

## 更新记录

完整更新记录见 **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)**；各版本详细说明也在 `docs/releases/` 中。

## 许可证

**GPL-3.0-or-later**（[LICENSE](../LICENSE)） + **署名例外**（[LICENSE-EXCEPTION.md](../LICENSE-EXCEPTION.md)） · 第三方软件 [THIRD_PARTY.md](../THIRD_PARTY.md) · 基于 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（engine-3）。不提供任何担保。

Android、OPPO、OPPO Pad Mini、ColorOS 为各自所有者的商标，本项目与这些公司无关。

---

<div align="center">

## 使用反馈 · ⭐ Star · 真机报告

<a href="https://github.com/WaraGe/SmoothOS/stargazers"><img src="https://img.shields.io/github/stars/WaraGe/SmoothOS?style=for-the-badge&label=%E2%AD%90%20Star&color=1F6F5C" alt="Star SmoothOS on GitHub" width="170"></a>

**如果 SmoothOS 在你的设备上运行良好，请点一下 ⭐ Star。**<br>
Star 和反馈能帮助更多 OPPO Pad Mini 用户找到并下载这个应用。

</div>

| 你想留下什么 | 去哪里 |
|---|---|
| 🐞 **Bug 反馈** — 闪退、画面异常或功能不工作时 | [提交 Bug](https://github.com/WaraGe/SmoothOS/issues/new?template=bug_report.yml) |
| 📱 **真机报告** — 哪些功能能用、哪里不方便 | [真机报告](https://github.com/WaraGe/SmoothOS/issues/new?template=device_report.yml) |
| 💡 **功能建议** — 希望增加的功能 | [功能建议](https://github.com/WaraGe/SmoothOS/issues/new?template=feature_request.yml) |
| ⭐ **使用体验** — 在哪些游戏里效果更好 | [新建 Issue](https://github.com/WaraGe/SmoothOS/issues/new) 或应用信息页面的反馈入口 |

Issue 模板会依次询问以下内容。

- **设备型号** — OPD2515（ColorOS 17 · CN）/ OPD2516（国际版 ROM）/ 其他设备
- **ColorOS · Android 版本**、**SmoothOS 版本**（versionCode）
- **引擎** — 实验室 → 引擎选择器（SmoothEngine 6 · 7 · 8）
- **连接模式** — 免 root（原厂）/ 临时 root（su）
- **诊断报告** — 诊断页面 → **复制/分享报告**（序列号、MAC、IP、Wi‑Fi 名称、邮箱、令牌会自动遮蔽）

确认可用的设备会记录在上方的 **用户确认设备** 表中。升级到新版本后问题是否依旧，也请一并告知。
