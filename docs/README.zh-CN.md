<div align="center">

# SmoothOS

[한국어](../README.md) | [English](README.en.md) | **简体中文** | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="icon.png" width="160" alt="SmoothOS icon">

**在 Android 屏幕相邻帧之间插入新帧、让画面更流畅的补帧应用**

基于开源项目 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（引擎 3），在 OPPO Pad Mini **OPD2515（ColorOS 17）** 上，以**免 root（原厂）**和**临时 root（su）**两种模式解决最后触控后绘制掉到 60Hz 的 **TouchIdle（OTI）** 问题。

[**⬇ 下载最新版本（SmoothOS-1.0.0.apk）**](https://github.com/WaraGe/SmoothOS/releases/latest) · [更新记录（Releases）](https://github.com/WaraGe/SmoothOS/releases)

当前版本 **1.0.0**（versionCode 67） · 包名 `dev.warage.smoothos` · 内置引擎 **SmoothEngine 3**

</div>

---

## 主要功能

- **补帧** — **SmoothEngine 3**（上游 2026-12-28 引擎 3 源码）在屏幕帧之间插入新帧，让游戏和视频更流畅。
- **120Hz 防护** — 120Hz 投票（`service call oplusscreenmode`）、按应用设置刷新率并保存预设与一键重新应用、掉到 60Hz 时自动重新投票。
- **解除 TouchIdle（临时 root）** — 绝不覆盖原 `oplus_vrr_config.json`，而是把副本 `mount --bind` 后软重启。一键恢复；完全重启自动回到原厂。
- **120Hz Doctor** — 以红绿灯方式检查 7 项（连接、TouchIdle、挂载、实际激活模式、设置值、投票冲突、实际显示 FPS），并给出可复制的修复命令。
- **刷新率工具** — 快捷设置磁贴一键 120Hz 投票、实际显示 FPS 测量（SurfaceFlinger timestats）、刷新率设置值读取/应用/恢复、过热（40°C 以上）时暂停自动重新投票、设置备份/恢复 JSON、诊断报告复制·分享。
- **应用内更新** — 从 GitHub Releases 检查新版本 → 校验 SHA-256 → 安装。支持六种语言（한국어·English·简体中文·繁體中文·日本語·ไทย）与纯白/纯黑主题。

## 支持环境

| 项目 | 内容 |
|---|---|
| 设备 | OPPO Pad Mini **OPD2515**（ColorOS 17.0.1.201 CN01） |
| Android | Android 12 以上（minSdk 31）· arm64 |
| 补帧连接 | 在应用**连接**页面注册本机（Wi‑Fi + 无线调试），或使用同一设备的 adb · **不需要单独的 Shizuku 应用** |
| 临时 root | **可选** — 仅免 root 即可使用补帧和刷新率防护；解除 TouchIdle 需要 su |
| 权限 | 9 个（见下方折叠） |

## 安装与使用

1. 从 [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) 下载 `SmoothOS-1.0.0.apk` 并安装。可用 `.sha256` 校验完整性；包名与原版不同，可并存安装。
2. 在**连接**页面注册本机（Wi‑Fi + 无线调试）或用 adb 连接。有临时 root（su）时通过 su 运行。
3. 在 **120Hz** 页面查看状态徽章（临时 root/免 root）与 TouchIdle、挂载、当前刷新率，然后：
   - 临时 root 时，在 **解除 TouchIdle — 临时 root（su）** 折叠中点击应用或恢复（先显示密钥检查结果）；
   - 免 root 时，在 **刷新率防护** 折叠中使用 120Hz 投票、自动重新投票与设置值，在 **按应用指定刷新率（免 root）** 折叠中为各应用指定刷新率。
4. 重启后按 **重新应用已保存的应用预设（N 个）** 按钮，一次重新发送所有保存的按应用刷新率。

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

完整更新记录见 **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)**。

## 许可证

**GPL-3.0-or-later**（[LICENSE](../LICENSE)） + **署名例外**（[LICENSE-EXCEPTION.md](../LICENSE-EXCEPTION.md)） · 第三方软件 [THIRD_PARTY.md](../THIRD_PARTY.md) · 基于 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（engine-3）。不提供任何担保。

Android、OPPO、OPPO Pad Mini、ColorOS 为各自所有者的商标，本项目与这些公司无关。
