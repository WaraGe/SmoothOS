<div align="center">

# SmoothOS

[한국어](../README.md) | **English** | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="icon.png" width="140" alt="SmoothOS icon">

**A frame-interpolation app that inserts new frames between the frames on an Android screen to make motion smoother**

Built on the open-source [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 (engine 6), it tackles ColorOS 17's **TouchIdle (OTI)** problem on the OPPO Pad Mini **OPD2515** — drawing dropping to 60 Hz after the last touch — in **both no-root (stock)** and **temporary-root (su)** modes.

[![Latest release](https://img.shields.io/github/v/release/WaraGe/SmoothOS?label=release&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases/latest) [![Downloads](https://img.shields.io/github/downloads/WaraGe/SmoothOS/total?label=downloads&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases) [![Stars](https://img.shields.io/github/stars/WaraGe/SmoothOS?label=stars&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/stargazers) [![Issues](https://img.shields.io/github/issues/WaraGe/SmoothOS?label=issues&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/issues)<br>
[![Android SDK](https://img.shields.io/badge/Android%20SDK-31%2B%20%28minSdk%29%20%C2%B7%2034%20%28target%29-3DDC84)](../app/AndroidManifest.xml) [![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](../LICENSE) [![Device](https://img.shields.io/badge/OPPO%20Pad%20Mini-OPD2515-1F6F5C)](COLOROS.md) ![Languages](https://img.shields.io/badge/languages-6-555)

[**⬇ Download the latest release (SmoothOS-1.1.0.apk)**](https://github.com/WaraGe/SmoothOS/releases/latest) · [Changelog (Releases)](https://github.com/WaraGe/SmoothOS/releases) · [In-app manual (HTML)](../app/guide/사용설명서.html)

Current version **1.1.0** (versionCode 70) · package `dev.warage.smoothos` · built-in engine **SmoothEngine 8**

</div>

---

<div align="center">

### Screens from the in-app manual

Real guide images bundled in the app's manual (`app/guide/사용설명서.html`).

<table>
  <tr>
    <td align="center"><img src="../app/guide/app.png" width="420" alt="Home screen"><br><sub><b>Home</b> — when to turn on (Off / Selected games only / Always on), choose games, in-game frame counter</sub></td>
    <td align="center"><img src="../app/guide/advanced.png" width="420" alt="Picture and latency"><br><sub><b>Picture &amp; latency</b> — what to prioritise (Auto / Low-latency / Stability first), even spacing, render at reduced resolution</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/lab.png" width="420" alt="Lab"><br><sub><b>Lab</b> — 30 fps games at 120 fps, get test engines, allow custom engines (DLL)</sub></td>
    <td align="center"><img src="../app/guide/settings.png" width="420" alt="Connection"><br><sub><b>Connection</b> — register on this device, USB debugging · Wi-Fi · notification status, registration lifetime</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/pair.png" width="420" alt="Register on this device"><br><sub><b>Register on this device</b> — check four items (developer options, USB debugging, Wi-Fi, notifications) and enter the code in Settings</sub></td>
    <td align="center"><img src="../app/guide/engine.png" width="420" alt="Test engine"><br><sub><b>Test engine · Engine DLL</b> — get a new engine early, drop in a self-built engine as a DLL</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/about.png" width="420" alt="App info"><br><sub><b>App info</b> — check for updates, send feedback (without login · GitHub issue)</sub></td>
    <td align="center"><img src="../app/guide/tool.png" width="420" alt="Frame interpolation setup tool"><br><sub><b>PC setup tool</b> — connect over USB · install · register on this device (recommended) · use on the device</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/notice.png" width="420" alt="Pairing code notification"><br><sub><b>Pairing code notification</b> — enter the pairing code (6-digit code)</sub></td>
    <td align="center"><img src="../app/guide/fps.png" width="140" alt="Frame counter"><br><sub><b>Frame counter</b> — shows the interpolated frame rate in-game (e.g. 119 fps · source 118)</sub></td>
  </tr>
</table>

</div>

---

## Features

| Feature | What it does |
|---|---|
| **Frame interpolation** | **SmoothEngine 8** (upstream engine 6, 7 and 8 source; Lab engine selector 6·7·8) inserts new frames between screen frames for smoother games and video. |
| **120 Hz defence** | 120 Hz vote (`service call oplusscreenmode`), per-app refresh rate with saved presets and one-tap re-apply, automatic re-vote when the rate drops to 60 Hz. |
| **TouchIdle unlock (temporary root)** | The original `oplus_vrr_config.json` is never overwritten; a patched copy is `mount --bind`-ed, then a soft reboot. One-tap restore; a full reboot returns to stock. |
| **120Hz Doctor** | Traffic-light check of 7 items (connection, TouchIdle, mount, active mode, settings values, vote conflict, real displayed FPS) with copyable fix commands. |
| **Refresh-rate tools** | Quick Settings tile for a one-tap 120 Hz vote, real displayed-FPS measurement (SurfaceFlinger timestats), read/apply/restore of refresh-rate settings, thermal auto-pause (40 °C or higher), settings backup/restore JSON, copy/share diagnostics. |
| **In-app updates** | Check GitHub Releases → verify SHA-256 → install. Six languages (한국어·English·简体中文·繁體中文·日本語·ไทย) and a pure white/black theme. |

### No-root (stock) vs temporary root (su)

| Capability | No root (stock) | Temporary root (su) |
|---|:---:|:---:|
| Frame interpolation (SmoothEngine 8) | ✅ | ✅ |
| 120 Hz vote · per-app refresh rate | ✅ runs via the interpolation helper | ✅ |
| Active mode check · automatic re-vote | ✅ | ✅ |
| Read / apply / restore refresh-rate settings | ✅ | ✅ |
| Turn off TouchIdle (`oplus_vrr_config.json`) | ❌ read-only partition | ✅ copy bind-mount + soft reboot |
| One-tap restore | — | ✅ `umount` + soft reboot |

> **Not yet verified on a real device.** Only code and JVM unit tests pass; TouchIdle unlock, the 120 Hz vote, refresh-rate settings, automatic re-vote and the Game Assistant workaround have not been checked on an OPD2515. The app states the same limits.

## Requirements

| Item | Details |
|---|---|
| Device | OPPO Pad Mini **OPD2515** (ColorOS 17.0.1.201 CN01) |
| Android | Android 12 or later (minSdk 31) · arm64 |
| Interpolation link | Register this device on the app's **Connect** page (Wi‑Fi + wireless debugging) or use adb on the same device · **no separate Shizuku app needed** |
| Temporary root | **Optional** — interpolation and the 120 Hz defence work without root; TouchIdle unlock needs su |
| Permissions | 9 (see the fold below) |

## Install and use

1. Download `SmoothOS-1.1.0.apk` from [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) and install it. Check integrity with `.sha256`; the package name differs from the original, so both can be installed side by side.
2. On the **Connect** page, register this device (Wi‑Fi + wireless debugging) or connect over adb. With temporary root (su) it runs through su.
3. On the **120Hz** page check the status badge (temporary root / no root) and TouchIdle, mount and current refresh rate, then:
   - with temporary root, open **TouchIdle unlock — temporary root (su)** and press apply or restore (the key check result is shown first);
   - without root, use the 120 Hz vote, automatic re-vote and settings values in **Refresh-rate defence**, and set per-app rates in **Per-app refresh rate (no root)**.
4. After a reboot, press **Re-apply saved app presets (N)** to send all saved per-app rates again at once.

> **Global ROM (OPD2516 etc.):** on a ROM without the ColorOS refresh service (`oplus_vrr_service`), the 120 Hz vote, per-app rates and TouchIdle unlock do not work; the app explains this in diagnostics.

<details>
<summary><b>Before you start — connecting and wireless debugging</b></summary>

1. Tap **Settings → About tablet → Build number** 7 times to enable developer options, then turn on **USB (or wireless) debugging**.
2. Open **Register on this device** on the app's **Connection** page; it shows whether developer options, USB debugging, Wi-Fi and notifications are on.
3. Allow notifications and Settings shows a 6-digit **pairing code**; enter it in the app to finish registering. Once registered, the app reconnects by itself over Wi-Fi when the link drops.
4. If you have a PC, the bundled **frame interpolation setup tool** (`app/guide/tool.png`) walks through USB connection → install → register on this device (recommended). A PC is not required.

</details>

<details>
<summary><b>Temporary root (su) — how the TouchIdle unlock works</b></summary>

1. `/my_product/etc/oplus_vrr_config.json` is never overwritten.
2. The original is first checked for the four keys `touch_idle`, `hw_enable`, `sw_enable`, `touch_frame_change` (all present and true/false). If any is missing or of a different type, nothing is changed and the app stops.
3. If it passes, the copy sets all four values to `false` and is attached to the PID 1 mount namespace with `nsenter -t 1 -m mount --bind`. A copy of the original is kept at `/data/local/tmp/smoothos/oplus_vrr_config.original.json`.
4. The app reads back the four keys to confirm they are all `false`, then sends `setprop ctl.restart zygote` (soft reboot).
5. **One-tap restore** runs `nsenter -t 1 -m umount` and a soft reboot. A **full reboot** releases the mount and returns to stock.

Requires temporary root (Shark-en etc.) and allowing SmoothOS in KernelSU. Without root the buttons are disabled and the app works in no-root mode.

</details>

<details>
<summary><b>Commands and behaviour in no-root mode</b></summary>

- 120 Hz vote: `service call oplusscreenmode 4 i32 1 i32 3` (off: `i32 0 i32 3`). Runs without root while the interpolation helper (adb shell uid 2000) is connected.
- Per-app refresh rate: `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>` (rateId `1`=90 Hz, `2`=60 Hz, `3`=120 Hz, `4`=144 Hz, `7`=165 Hz, `0`=off). It is system memory state, so it resets on reboot — re-apply the saved presets.
- Active mode check: `cmd display get-active-mode 0` (e.g. `120.00 Hz (Mode ID 1)`). The vote result and the actual rate are shown separately.
- Five refresh-rate settings (`force_pad_floor_fps`, `peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate`, `oplus_customize_screen_refresh_rate`): read, apply, restore; apply history with one-tap undo.
- Automatic re-vote: if the rate drops to 60 Hz while interpolating, it votes 120 Hz again (cooldown, 15% battery floor, 8 votes per 10 minutes, back-off 1→2→4→8 min when two happen within 30 s). There is a thermal pause toggle (default OFF; pauses at 40 °C or higher, resumes at 38 °C or lower) and a pause while battery saver is on.
- Auto-detected supported rates (`Display.getSupportedModes`), real displayed-FPS measurement from SurfaceFlinger timestats, per-app preset search/filter/sort/uninstalled cleanup, settings backup/restore JSON.
- Quick Settings tile `SmoothOS 120 Hz vote`, launcher shortcuts (120 Hz page · re-apply app presets · copy diagnostics), post-reboot re-apply banner.

</details>

<details>
<summary><b>Permissions and cautions</b></summary>

- Nine permissions: `INTERNET`·`ACCESS_NETWORK_STATE` (update check), `RECEIVE_BOOT_COMPLETED` (post-boot re-apply prompt), `POST_NOTIFICATIONS`·`FOREGROUND_SERVICE` (pairing-code notification when registering without a PC), `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (open the battery-optimisation exclusion screen), `REQUEST_INSTALL_PACKAGES` (update install screen), `SYSTEM_ALERT_WINDOW` (touch area of the rate window), `WRITE_SECURE_SETTINGS` (granted by the app over adb when registered, used to turn wireless debugging on for a moment).
- **Not yet verified on a real device.** Only code and JVM unit tests pass; TouchIdle unlock, the 120 Hz vote, refresh-rate settings, automatic re-vote and the Game Assistant workaround have not been checked on an OPD2515. The app states the same limits.
- Without root the TouchIdle JSON cannot be turned off (read-only partition, read once at boot). `force_pad_floor_fps` only raises the idle floor up to 60 Hz, and ColorOS 17 may override `peak_refresh_rate`/`min_refresh_rate`.
- Temporary root: a full reboot releases the bind-mount and returns to stock; the screen may go dark for 10–20 s during a soft reboot. If any required key is missing, apply is refused.
- **Global ROM (OPD2516 etc.):** on a ROM without the ColorOS refresh service (`oplus_vrr_service`), the 120 Hz vote, per-app rates and TouchIdle unlock do not work; the app explains this in diagnostics.
- Updates call the GitHub API without authentication, so heavy use can temporarily return 403 (a retry prompt is shown).
- Diagnostics and shared reports mask serial numbers, MAC/IP addresses, Wi‑Fi names, e-mail addresses, tokens and more automatically.

</details>

<details>
<summary><b>FAQ</b></summary>

- **Can I turn TouchIdle off completely without root?** No. The TouchIdle setting sits on a read-only partition read once at boot, so it cannot be changed without root. Instead the 120 Hz vote, per-app refresh rates and automatic re-vote hold off the drop to 60 Hz.
- **Which device does it support?** OPPO Pad Mini **OPD2515** (ColorOS 17.0.1.201 CN01). On a global ROM without `oplus_vrr_service` (OPD2516 etc.) the 120 Hz features do not work and diagnostics tell you so.
- **What happens on a soft reboot?** The screen may go dark for 10–20 s; apps and settings stay intact. A full power-off releases the mount and returns to stock; press **Re-apply saved app presets (N)** to resend all presets at once.
- **Per-app rates disappeared after a reboot.** They are system memory state and reset on reboot. Press **Re-apply saved app presets (N)** on the 120Hz page to resend the saved values.
- **What if the battery gets hot?** Turn on the thermal pause toggle (default OFF): above 40 °C only automatic re-votes pause and they resume at 38 °C or lower. Manual votes, per-app rates and the Quick Settings tile always work.
- **The update check fails with 403.** The app calls the GitHub API without authentication; try again shortly.
- **Can it be installed next to the original app?** Yes — the package is `dev.warage.smoothos`, so both install side by side.
- **Is it safe to share a diagnostics report?** Diagnostics and shared reports mask serial numbers, MAC/IP addresses, Wi‑Fi names, e-mail addresses, tokens and more automatically.

</details>

<details>
<summary><b>User-confirmed devices</b></summary>

<!-- 사용자 확인 시작: tools/feedback/devices.py -->
| Device | Chip | Android | Verified version | Reports |
|---|---|---|---|---|
<!-- 사용자 확인 끝 -->

Empty so far — not yet verified on an OPD2515. The original feedback tool (`tools/feedback/devices.py`) reads and writes this table.

</details>

<details>
<summary><b>Build from source</b></summary>

Needs JDK 17, Android SDK (`platforms/android-35`, `build-tools/35.0.0`), Android NDK `r27c`, glslang `16.7`, Python 3 (`numpy`, `Pillow`) and a C++ compiler.

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <key.jks> <password.txt>
bash tools/test.sh
```

Keep the signing key outside the repository. See [HOW_IT_WORKS.md](HOW_IT_WORKS.md) · [BUILD.md](BUILD.md) · [COLOROS.md](COLOROS.md) for how it works.

</details>

## Changelog

The full changelog is on **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)**; per-version notes are also in `docs/releases/`.

## License

**GPL-3.0-or-later** ([LICENSE](../LICENSE)) + **attribution exception** ([LICENSE-EXCEPTION.md](../LICENSE-EXCEPTION.md)) · third-party software [THIRD_PARTY.md](../THIRD_PARTY.md) · based on [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 (engine-3). No warranty.

Android, OPPO, OPPO Pad Mini and ColorOS are trademarks of their respective owners; this project is not affiliated with them.

---

<div align="center">

## Reviews · ⭐ Star · Real-device reports

<a href="https://github.com/WaraGe/SmoothOS/stargazers"><img src="https://img.shields.io/github/stars/WaraGe/SmoothOS?style=for-the-badge&label=%E2%AD%90%20Star&color=1F6F5C" alt="Star SmoothOS on GitHub" width="170"></a>

**If SmoothOS worked on your device, please tap ⭐ Star.**<br>
Stars and reports are what help other OPPO Pad Mini owners find and download the app.

</div>

| What you leave | Where |
|---|---|
| 🐞 **Bug report** — the app closes, a screen looks wrong, or a feature does not work | [Bug report](https://github.com/WaraGe/SmoothOS/issues/new?template=bug_report.yml) |
| 📱 **Device report** — which features worked and what felt missing | [Device report](https://github.com/WaraGe/SmoothOS/issues/new?template=device_report.yml) |
| 💡 **Feature request** — something you would like to see | [Feature request](https://github.com/WaraGe/SmoothOS/issues/new?template=feature_request.yml) |
| ⭐ **Review** — how it felt in your games | [Open an issue](https://github.com/WaraGe/SmoothOS/issues/new) or the feedback link on the app info screen |

The issue template asks for these in order.

- **Device model** — OPD2515 (ColorOS 17 · CN) / OPD2516 (global ROM) / another device
- **ColorOS · Android version**, **SmoothOS version** (versionCode)
- **Engine** — Lab → engine selector (SmoothEngine 6 · 7 · 8)
- **Connection mode** — no-root (stock) / temporary root (su)
- **Diagnostic report** — Diagnostics page → **Copy/Share report** (serial, MAC, IP, Wi-Fi name, e-mail and tokens are masked automatically)

Devices you confirm are added to the **User-confirmed devices** table above. Telling us whether the same problem continues after updating to the newest version helps a lot, too.
