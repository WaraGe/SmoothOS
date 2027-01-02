<div align="center">

# SmoothOS

[한국어](../README.md) | **English** | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="icon.png" width="160" alt="SmoothOS icon">

**A frame-interpolation app that inserts new frames between the frames on an Android screen to make motion smoother**

Built on the open-source [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 (engine 3), it tackles ColorOS 17's **TouchIdle (OTI)** problem on the OPPO Pad Mini **OPD2515** — drawing dropping to 60 Hz after the last touch — in **both no-root (stock)** and **temporary-root (su)** modes.

[**⬇ Download the latest release (SmoothOS-1.0.1.apk)**](https://github.com/WaraGe/SmoothOS/releases/latest) · [Changelog (Releases)](https://github.com/WaraGe/SmoothOS/releases)

Current version **1.0.1** (versionCode 68) · package `dev.warage.smoothos` · built-in engine **SmoothEngine 3**

</div>

---

## Features

- **Frame interpolation** — **SmoothEngine 3** (upstream 2026-12-28 engine 3 source) inserts new frames between screen frames for smoother games and video.
- **120 Hz defence** — 120 Hz vote (`service call oplusscreenmode`), per-app refresh rate with saved presets and one-tap re-apply, automatic re-vote when the rate drops to 60 Hz.
- **TouchIdle unlock (temporary root)** — the original `oplus_vrr_config.json` is never overwritten; a patched copy is `mount --bind`-ed, then a soft reboot. One-tap restore; a full reboot returns to stock.
- **120Hz Doctor** — a traffic-light check of 7 items (connection, TouchIdle, mount, active mode, settings values, vote conflict, real displayed FPS) with copyable fix commands.
- **Refresh-rate tools** — Quick Settings tile for a one-tap 120 Hz vote, real displayed-FPS measurement (SurfaceFlinger timestats), read/apply/restore of refresh-rate settings, thermal auto-pause (40 °C or higher), settings backup/restore JSON, copy/share diagnostics.
- **In-app updates** — check GitHub Releases → verify SHA-256 → install. Six languages (한국어·English·简体中文·繁體中文·日本語·ไทย) and a pure white/black theme.

## Requirements

| Item | Details |
|---|---|
| Device | OPPO Pad Mini **OPD2515** (ColorOS 17.0.1.201 CN01) |
| Android | Android 12 or later (minSdk 31) · arm64 |
| Interpolation link | Register this device on the app's **Connect** page (Wi‑Fi + wireless debugging) or use adb on the same device · **no separate Shizuku app needed** |
| Temporary root | **Optional** — interpolation and the 120 Hz defence work without root; TouchIdle unlock needs su |
| Permissions | 9 (see the fold below) |

## Install and use

1. Download `SmoothOS-1.0.1.apk` from [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) and install it. Check integrity with `.sha256`; the package name differs from the original, so both can be installed side by side.
2. On the **Connect** page, register this device (Wi‑Fi + wireless debugging) or connect over adb. With temporary root (su) it runs through su.
3. On the **120Hz** page check the status badge (temporary root / no root) and TouchIdle, mount and current refresh rate, then:
   - with temporary root, open **TouchIdle unlock — temporary root (su)** and press apply or restore (the key check result is shown first);
   - without root, use the 120 Hz vote, automatic re-vote and settings values in **Refresh-rate defence**, and set per-app rates in **Per-app refresh rate (no root)**.
4. After a reboot, press **Re-apply saved app presets (N)** to send all saved per-app rates again at once.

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

The full changelog is on **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)**.

## License

**GPL-3.0-or-later** ([LICENSE](../LICENSE)) + **attribution exception** ([LICENSE-EXCEPTION.md](../LICENSE-EXCEPTION.md)) · third-party software [THIRD_PARTY.md](../THIRD_PARTY.md) · based on [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 (engine-3). No warranty.

Android, OPPO, OPPO Pad Mini and ColorOS are trademarks of their respective owners; this project is not affiliated with them.
