# SmoothOS

[한국어](README.md) | **English** | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="docs/icon.png" width="160" alt="SmoothOS icon">

**SmoothOS** adds frames between the frames on an Android screen. It is a modified edition of the open-source [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25 (engine 2)**, made for the OPPO Pad Mini **OPD2515 (ColorOS 17.0.1.201 CN01)**: when ColorOS 17's **TouchIdle (OTI)** policy drops drawing (SW) to 60 Hz 2.5–3.5 s after the last touch while the panel stays at 120 Hz, SmoothOS fights it in **both modes — no root (stock) and temporary root (su)**.

- App: **SmoothOS** · package: **`dev.warage.smoothos`** · repository: [WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS)
- Installed version **0.0.7** (versionCode 7), with engine **2**.
- [**Download**](https://github.com/WaraGe/SmoothOS/releases/latest) (`SmoothOS-0.0.7.apk` + `.sha256`) · [Changelog](CHANGELOG.md) · [ColorOS 17 technical notes](docs/COLOROS.md)

> [!IMPORTANT]
> **Not yet verified on a real device.** Neither stock nor temporary-root behaviour has been tested on an OPD2515; only code and JVM unit tests pass. TouchIdle unlock, the 120 Hz vote, refresh-rate settings, automatic re-vote and the Game Assistant workaround must all be checked on the device. The app states the same limits.

---

## Two modes: no root (stock) + temporary root (su)

| | No root (stock) — interpolation + refresh-rate defence | Temporary root (su) — full TouchIdle unlock |
|---|---|---|
| Interpolation (upstream v0.25, engine 2) | ✅ | ✅ |
| 120 Hz vote (`service call oplusscreenmode 4 i32 1 i32 3`) | ✅ via the helper (adb shell rights) | ✅ |
| Per-app refresh rate (`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`, no root) | ✅ via the helper, cleared on reboot | ✅ |
| Actual active mode check (`cmd display get-active-mode 0`) | ✅ | ✅ |
| Auto re-vote when 60 Hz drops during interpolation | ✅ (cooldown, 15% battery floor, 8 votes / 10 min) | ✅ |
| `force_pad_floor_fps`, `peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate`, `oplus_customize_screen_refresh_rate` read / apply / restore | ✅ | ✅ |
| Game Assistant whitelist guide & shortcut | ✅ (unverified community report) | ✅ |
| Disable TouchIdle (`oplus_vrr_config.json`) | ❌ read-only partition, read once at boot | ✅ bind-mounted copy + soft reboot |
| One-tap restore | — | ✅ `umount` + soft reboot |

### 1. Temporary root (su) — TouchIdle unlock

1. The original `/my_product/etc/oplus_vrr_config.json` is **never overwritten**.
2. The stock JSON is inspected first: **`touch_idle`, `hw_enable`, `sw_enable`, `touch_frame_change`** must all exist and be `true`/`false`. If any key is missing or has another type, the patch **stops safely without changing anything** and lists the missing keys (no hard-coded assumptions).
3. A copy is made with those four values set to `false` (every other byte stays as it was).
4. `nsenter -t 1 -m mount --bind` mounts the copy into PID 1's mount namespace. The untouched original copy is kept at `/data/local/tmp/smoothos/oplus_vrr_config.original.json`.
5. The file is read back to confirm all four keys are `false`, then `setprop ctl.restart zygote` (soft reboot) is sent.
6. **One-tap restore** unmounts with `nsenter -t 1 -m umount` and soft reboots. A **cold reboot** drops the bind-mount and returns to stock automatically.

Requires temporary root (e.g. Shark-en) and allowing SmoothOS in KernelSU. Without root the buttons are disabled and the app runs in “No root (stock) — interpolation + refresh-rate defence” mode.

### 2. No root (stock) — interpolation + refresh-rate defence

- **Honest limit:** `oplus_vrr_config.json` lives on a read-only partition and `system_server` reads it once at boot, so it cannot be changed or mounted without root. No-root mode cannot turn TouchIdle off; it holds on with the features below.
- **120 Hz vote:** `service call oplusscreenmode 4 i32 1 i32 3` (release: `i32 0 i32 3`), run through the interpolation helper (adb shell, uid 2000) when connected — no root needed.
- **Per-app refresh rate (no root, v0.0.2):** `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>` (rateId `1`=90 Hz, `2`=60 Hz, `3`=120 Hz, `4`=144 Hz, `7`=165 Hz, `0`=release). Under **Per-app refresh rate (no root)** on the 120Hz page, apply to the interpolation target apps (chosen games) or a typed package name, or release them all. Package names pass a strict allowlist (`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`, max 128 chars) and run through a `ProcessBuilder` argv array. It is system memory state and is cleared by a reboot.
- **Actual active mode check (v0.0.2):** parses `cmd display get-active-mode 0` and shows `120.00 Hz (Mode ID 1)`. It is read again automatically right after a 120 Hz vote, a per-app request or a settings apply, so the vote and the rate the panel really uses stay separate (`120 Hz vote sent ≠ really at 120 Hz`). The boolean `service call` returns (1/0) says whether the system accepted the request.
- **Quick Settings tile (v0.0.3):** add the app's `SmoothOsTileService` to Quick Settings to turn the 120 Hz vote on/off in one tap. The label says honestly `SmoothOS 120Hz voted` / `SmoothOS default` / `SmoothOS helper needed`, with `Vote ≠ locked 120Hz` as the subtitle. Without the helper or temporary root it never crashes and opens the app instead.
- **Auto-detected supported refresh rates (v0.0.3):** reads `Display.getSupportedModes()` (e.g. `60 / 90 / 120 Hz`) and adapts the 120Hz page and per-app rate chips. On OPD2515 (120 Hz max) only `120Hz / 90Hz / Default` are enabled; `165Hz / 144Hz (may be unsupported)` chips are disabled (greyed).
- **`dumpsys display` diagnostics (v0.0.3):** safely parses `mActiveModeId` and `PRIORITY_*` vote lines into the diagnostics summary. When the global 120 Hz vote is on, it warns that per-app rates can be overridden (reported by Hz120Switch).
- **Saved per-app rate presets & one-tap re-apply (v0.0.4):** per-app rates (`pkg -> rateId`) are kept in local settings and the backup JSON. ColorOS holds per-app requests only in memory and clears them on reboot, so the **`Reapply saved app presets (N)`** button at the top of the 120Hz page sends them all again in one tap. The result counts each app's `Parcel` return value honestly (accepted · refused · unreadable · failed), asks first when the global 120 Hz vote is on (it can override per-app rates) and repeats the warning in the result. A refused re-apply never deletes a saved preset.
- **Displayed-rate check & diagnostics (v0.0.4):** the diagnostics summary adds `displayRefreshRate` (real displayed fps) from `dumpsys SurfaceFlinger --timestats -dump -clear`, and the three command tabs add the `dumpsys display` vote query and SurfaceFlinger timestats commands. Update check retries once after a 5 s timeout and keeps the failure reason in diagnostics (as upstream v0.25 does).
- **Displayed-FPS measurement UI (v0.0.5):** the **Displayed FPS measurement (SurfaceFlinger timestats)** fold on the 120Hz page gives one-tap **`[Start measurement]`** (`--timestats -enable`) → **`[Read result]`** (`-dump -clear`, resets counters) → **`[Stop measurement]`** (`-disable`). It shows **vote state · active mode (get-active-mode) · displayed FPS (timestats)** side by side and judges the displayed fps against the active mode honestly (`matches / lower than the active mode — may be TouchIdle SW lowering or a still screen / differs / close to the panel maximum / below the panel maximum / cannot tell`). Missing helper/su or timestats off shows the reason without crashing.
- **More references (v0.0.6):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) (ADFR 3.0 hardware 1 Hz drop notes and "verify with the real physical `Display.Mode`"), [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) (`oplus_vrr_config.json` key list with `adfr_enable`), and a Korean OPPO Find N6 post ([meeco.kr/mini/42550604](https://meeco.kr/mini/42550604)) reporting that TouchIdle locks non-whitelisted apps to 60 Hz after 2.5 s and that Game Assistant apps are whitelisted. Only the principles were used; no code was copied.
- **More references (v0.0.7):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0 (70-level vs 140-level strong lock, heat/AOD override warning, physical Display.Mode verification), [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) (PRIORITY_MEMC 70, heat 80, animation 90, AOD 121, fingerprint 130, RATING_TEST 140), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) (50 Hz floor). Principles only; no code was copied.
- **Launcher app shortcuts + post-reboot preset banner (v0.0.5):** long-pressing the app icon offers **`Open the 120Hz page`**, **`Re-apply app presets (N)`** while presets exist, and **`Copy diagnostics summary`** (dynamic, six languages). No `RECEIVE_BOOT_COMPLETED` permission is added: only when the default-OFF setting is enabled, opening the app compares the kernel `boot_id` (fallback: boot time) and shows a **"The device started again. Re-apply the N saved app presets?"** banner ([Re-apply]/[Close]) at the top of the 120Hz page.
- **v0.0.5 security, parser and resource audit:** `ColorOs.exec` now uses a thread-safe 512 KB sink and ends a hung child with `destroyForcibly` on timeout/interrupt; `Broker.shell` merges stderr into stdout (no pipe deadlock), uses a bounded sink and force-ends on failure; `Broker.ask` caps output at 256 KB and closes its stream; unbounded `waitFor` calls in `revoke`/startup appops are gone. Every ColorOS action's busy flag is an `AtomicBoolean` (no check-then-set race) and bulk `appRates` holds the lock once. Also: `Vrr.parseTimestats` 6-decimal boundary (no misreading `120.1234567`), 1 MB JSON patch/inspect limit, `force_pad_floor_fps` export normalisation to 0/60 (a device value like 30 used to export a backup its own parser refused), `Update.follow` disconnects on exceptions, JSON `null` no longer becomes the text `"null"`, `readDisplay` ignores NaN rates, and refused votes no longer count against the re-vote budget.
- **120Hz Doctor checklist card (v0.0.6):** the top of the 120Hz page now has a seven-row traffic-light check card — ① interpolation helper / temporary root (su) link ② the real `TouchIdleBean.mEnable` (`dumpsys oplus_vrr_service`) ③ the four `oplus_vrr_config.json` keys and the `mount --bind` ④ the actual active display mode (`cmd display get-active-mode 0`) ⑤ system settings (`force_pad_floor_fps` / `peak_refresh_rate` / `min_refresh_rate`) ⑥ global vote (`voteOn`) vs per-app preset conflict ⑦ displayed FPS (`SurfaceFlinger --timestats`, when measured). Every row is classified as `Confirmed` / `Caution · needs action` / `Unconfirmed` only from what was really read; a partial read (e.g. a `TouchIdleBean` without `mEnable`), `?` or a missing permission is never treated as confirmed. It has a one-line **`Do this first`** guide, an **`[All / Needs action]`** filter and **`[Copy check result]`** (`Vrr.mask` applied), and notes the possible hardware 1 Hz ADFR drop when `adfr: true`.
- **App preset list search & clear-all (v0.0.6):** the per-app list shows the games chosen on Home together with packages that have a saved preset, and a **search box** filters by package or app name (Unicode/full-width spaces folded, case-insensitive; **`[Clear search]`** appears on zero hits). **`Clear all saved presets (N)`** asks first in an opaque dialog with the count and removes only the per-app presets (`appRate.*`), leaving the global 120 Hz vote, automatic re-vote, refresh-rate settings and theme as they are.
- **v0.0.6 security, parser and UI/UX audit:** fixed `Vrr.shouldRevote` blocking re-voting for good after a clock rollback (NTP/manual), `Vrr.exportBackup` writing invalid or over-cap presets that its own `parseBackup` then refused, and `Vrr.clip` cutting an emoji surrogate pair into a lone surrogate (added `Vrr.clipCodePoints`, shortcut short labels capped at 10 code points with a one-minute retry). Masking now covers dash MACs, 18–20 digit ICCID-like numbers and `SERIAL_NUMBER`/`ICCID` keys. `ColorOs.diagnose` runs under the busy lock and clears stale mount/key caches once root is gone; `applySettings` no longer saves a failed `"?"` read as the original value and `applyPeakOne` clears its switch only when restore succeeded; `readActiveMode`/`readDisplay` retry other paths and forget stale supported rates. `Broker` fixes: `set(null)`, null `chosen`, mode allowlist, stale half engine buffer, missing `engine.cer` entry, `revoke` off the main thread, `moved()` child leak. `Update.install` re-validates the stored version and URLs, `SmoothOsTileService` checks su in the background on first tap, and the shortcut re-apply dialog wording is fixed.
- **Plain-language glossary & tailored ADB scripts (v0.0.7):** on the 120Hz page and the Doctor, compact `?` buttons (48 dp) beside `TouchIdle`, `ADFR`, `oplusscreenmode`, `force_pad_floor_fps`, `PRIORITY_MEMC`, `mount --bind`, `timestats` and soft reboot, plus a collapsible **Glossary** card, show a **one-line core + one-line caveat** in six languages in a pure `#FFFFFF`/`#000000` opaque `Ui.dialog`. The CMD / PowerShell / Shell tabs add **`[Copy 4-line status check]`** and **`[Copy needs-action commands only]`** — **copy only (nothing runs automatically)**, with **no-root (stock)** and **temporary root (su)** in clearly separated sections and every package name, rate id and value allowlist-checked (entries with shell metacharacters are dropped whole).
- **Self discovery (v0.0.7):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0 and [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) show that `PRIORITY_MEMC` (70) yields to heat (80), switch animation (90), AOD (121) and fingerprint (130), and that the 140-level strong lock (`enterPSModeOnRateWithToken`) used by some overseas apps overrides heat/AOD protection while a reported lock can still leave the panel at 60 Hz. This is reflected in the vote note, glossary and docs (SmoothOS does not use the 140-level lock and reads the actual active mode). Principles only; no code was copied.
- **v0.0.7 security, parser and UI/UX audit:** Doctor settings row now checks the `force_pad_floor_fps` range (0–120) and the `peak=min=1` special branch no longer skips the pad check; masking adds URL credentials, AWS key ids, PGP private key blocks and `pass=`; `exportBackup(null)` guarded; `ColorOs` adds the shared busy lock to `vote`/`softReboot`/`timestatsToggle`/`applySettings`/`restoreSettings`/`applyPeakOne`/`importConfig`, `readSetting` rejects unknown keys and `refreshDoctor` snapshots volatile state; `Broker` skips directory zip entries, cleans up `revoke`/`moved()` processes, guards `curHz`/`maxHz` against NaN/absurd values, `hud()` against short `FPS` lines and null `session`; `Update` clears a stale `why`, rejects non-443 ports, keeps `install` from leaving busy set, makes `installed()` exception-free and clips notes safely; `Shortcuts` backs off; the tile opens the app when a vote after su fails; `MainActivity` rebuilds on rotation/width change and guards null packages.
- **Top-rate special value 1 (v0.0.2, off by default):** uses `peak_refresh_rate=1`, `min_refresh_rate=1`, which some ColorOS 16/17 models take as the top refresh rate (Kangmori/Hz120Switch). The original values are saved first, the actual active mode is read after turning it on, and turning it off restores only those originals. The app notes that ColorOS 17's `SettingsObserver` may reset them to `120.00001`/`0`.
- **Automatic re-vote:** while the screen is on and interpolating, a current rate below 75% of the panel maximum triggers the vote again after a cooldown. Cooldown 10/20/60/120 s; stops below 15% battery (unless charging) and after 8 votes in 10 minutes. Detection and voting live in `Broker` (adb shell rights), so they run while the app is in the background.
- **Refresh-rate settings:**
  - `force_pad_floor_fps` (global): `0` = ColorOS default (50 Hz idle), `60` = 60 Hz idle floor. **ColorOS lifts idle refresh only up to 60 Hz with this key; it cannot hold 120 Hz.**
  - `peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate` (system): 0–165 (0 = unset). Community reports say ColorOS 17 resets `peak_refresh_rate` to 120.00001 and `min_refresh_rate` above 60 to 0; the app shows this limit.
  - `oplus_customize_screen_refresh_rate` (secure): 0 auto · 1 90 · 2 60 · 3 120 (up to 7).
  - The device's original values are saved on the first apply and written back by **Restore original values**.
- **Game Assistant whitelist guide:** community reports say adding the game to ColorOS Game Assistant (`com.oplus.games`) and setting per-game refresh rate / performance mode to the highest helps. It is not verified by official docs or on a real OPD2515. The app can open Game Assistant directly.

---

## Features

- **Six languages:** 한국어, English, 简体中文, 繁體中文, 日本語, ไทย (all SmoothOS/ColorOS UI strings; selectable in settings; upstream screens remain Korean/English).
- **Pure monochrome theme:** light `#FFFFFF`, dark `#000000`, follow system. No gradients or decorative orbs.
- **Accordion settings:** long groups on Home / 120 Hz / Picture / Lab / Connection / Info fold and unfold.
- **In-app updates:** checks `WaraGe/SmoothOS` GitHub Releases API, download progress, up to 3 retries, keeps the previous APK (`.prev`), verifies `.sha256`, launch popup on/off.
- **Diagnostics summary & log copy:** mode (no root/root), key lines of `dumpsys oplus_vrr_service` (TouchIdle switch, mEnable, mTimeOut, mLowestRate, ConfigSource), `oplus_vrr_config.json` key presence/values, mount state, five refresh-rate settings, re-vote stats, version/device info. Serials, MACs, IPs, Wi-Fi names, e-mails, tokens, long hex and IMEI-like numbers are masked automatically.
- **Settings backup / restore JSON:** theme, language, update popup, auto re-vote, cooldown, refresh-rate settings. Schema, app/package, per-field type/range, control characters, unknown fields, duplicate keys and length (64 KB) are strictly validated; anything wrong rejects the whole file.
- **v0.0.2 security, parser and UX audit fixes:** diagnostics masking now covers PEM private keys, lowerCamelCase/`snake_case` secret keys, Bearer/Basic, Cookie/Set-Cookie and quoted secret values; backup JSON refuses negatives, overflow, C0/C1 controls and surrogates and escapes them on export; update tags refuse `v`, `vv`, non-strings, `1e999` and overlong numbers, version comparison cannot overflow, and only GitHub https URLs are fetched; buttons stack vertically on a 360 dp screen instead of being cut off.
- **v0.0.3 security, parser and UX audit:** system font scale capped (body/popups 1.25×, buttons/chips/inputs 1.2×), and every popup is a pure `#FFFFFF`/`#000000` opaque dialog with a height cap, scrolling body and fixed bottom buttons. Wider masking (`X-API-Key`, `MY_SECRET_KEY`, `Authorization` header, JWT, `github_pat_`, …), Unicode-whitespace/partial-match/surrogate hardening in the dumpsys parsers, boundary fixes for `parseActiveMode`/`serviceResult`/`parseDisplayDumpsys`/`News`, and U+2028/U+2029 escaping in backup JSON.
- **v0.0.4 security, parser and UI/UX audit:** **ReDoS sweep** — 42 hostile 100–200 KB inputs prove in regression tests that `Vrr.mask`, `parseDumpsys`, `parseDisplayDumpsys`, `parseActiveMode`, `serviceResult`, `patch`/`parseBackup`, `News` and `Lang` all stay linear (each under 2 s, total under 10 s). The audit found and fixed **two real bugs**: (1) `Vrr.mask`'s quoted-secret regex StackOverflowed on an unclosed `password="...` → rewritten possessive/non-backtracking; (2) `Vrr.serviceResult` was quadratic on many `Result: Parcel(` prefixes → linear `indexOf` parsing. **Update safety:** HttpURLConnection auto-redirects are off and every redirect hop is checked against GitHub's host allowlist (`downloadUrl`, max 4 hops); stale `.part`/`.dl`/other-version `.prev`/`.apk` files are cleaned; the receiver is null-safe for prefs and `EXTRA_INTENT`. **UI:** leftover teal-greys on disabled labels and `Ui.Frames` removed, press ripple now matches the theme (black on #FFFFFF), and `Ui.dialog`/`Ui.fold`/`SmoothOsTileService`/`attachBaseContext` 1.25×/1.2× caps and button wrapping were re-checked.
- **Backup JSON v0.0.4:** optional `appRates` field (package allowlist, only rate ids 1/2/3/4/7, no release 0, at most 128 entries, duplicate keys refused, deterministic sorted export). Older backups without the field still restore with an empty list.
- **Three command tabs:** Windows CMD (`findstr`, quote-safe), PowerShell, Shell — one-tap copy.
- **Credits & license:** GPL-3.0, attribution exception and third-party notices readable inside the app.
- **Icon:** pure black background with a three-layer frame-interpolation motion symbol (adaptive icon `#000000` + foreground + legacy/round mipmaps).

---

## Install and use

1. Download `SmoothOS-0.0.7.apk` from [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) and install it (Android 12+, arm64). Its package differs from upstream, so both can be installed side by side.
2. To interpolate, register on this device from the **Connection** page (Wi-Fi + wireless debugging) or connect with adb on the same device, as in upstream v0.25. No separate Shizuku app is needed: the app's own adb-shell helper plays that role.
3. On the **120Hz** page:
   - Check the mode badge (temporary root / no root), TouchIdle, mount state and current rate.
   - With temporary root, open **Disable TouchIdle** and press Apply or Restore; the key check is shown first.
   - Without root, use **Refresh-rate defence** for the 120 Hz vote, auto re-vote and settings.
   - Without root, open **Per-app refresh rate (no root)** to set 120/144/90 Hz or Default (release) for chosen games or a typed package, and check **Actual active mode** at the top for the real result.
   - Press **Reapply saved app presets (N)** at the very top of the 120Hz page to re-send all saved per-app rates after a reboot.
   - Lower folds hold the Game Assistant guide, diagnostics, commands, backup/restore, theme/language/update and credits.

---

## Build from source

Tools: JDK 17, Android SDK (`platforms/android-35`, `build-tools/35.0.0`), Android NDK `r27c`, glslang `16.7`, Python 3 (`numpy`, `Pillow`), a C++ compiler (g++ or compatible).

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <keystore.jks> <password.txt>
bash tools/test.sh
```

- Keep the signing key and password outside the repository; none is included here.
- `app/build.py` runs `aapt2 link --java gen` for `R.java` (icon resources), runs the app tests (`NewsTest`, `VrrTest`, …) and writes `out/app/fgcontrol.apk`.
- Tests: upstream `tools/test.sh` plus the new `app/test/VrrTest.java` (JSON patch, key checks, dumpsys parser, setting validation, command injection defence, backup schema, auto re-vote rule, masking, six languages).

---

## Honest limitations

- **No real-device verification yet:** TouchIdle unlock, persistence after soft reboot, shell permission for `service call oplusscreenmode`, `settings put`, auto re-vote and Game Assistant workaround are all untested on an OPD2515.
- **v0.0.2 not yet verified:** shell rights and real effect of per-app refresh rate (transaction 12), the shell output of `cmd display get-active-mode 0`, the effect of the `peak/min_refresh_rate=1` strategy and the reading of the `service call` return value are untested on an OPD2515.
- **v0.0.3 not yet verified:** Quick Settings tile behaviour and labels, supported-rate detection, `dumpsys display` filter output, global-vote vs per-app exclusivity, font-scale caps and the new dialog rendering are untested on an OPD2515. The tile remembers only the last vote this app sent (auto re-vote and post-reboot state are not shown there).
- **v0.0.4 not yet verified:** one-tap preset re-apply and its per-app accepted/refused summary, the `displayRefreshRate` format of `dumpsys SurfaceFlinger --timestats`, the update redirect allowlist, and the 42-input ReDoS tests are untested on a real OPD2515.
- **v0.0.5 not yet verified:** the displayed-FPS measurement UI ([Start]→[Read]→[Stop]) and timestats `-enable`/`-disable` output, launcher shortcuts, the post-reboot banner (`boot_id` comparison) and the new `fpsVerdict` judgement are untested on a real OPD2515.
- **v0.0.6 not yet verified:** the Doctor card's seven-row classification, `Do this first` guide, filter and masked copy, the list search and clear-all presets, and the ADFR (`adfr`) note are untested on an OPD2515.
- **v0.0.7 not yet verified:** the placement of the `?` glossary buttons and glossary card (360 dp / tablet landscape), the clipboard text and real PowerShell/CMD execution of `[Copy 4-line status check]` / `[Copy needs-action commands only]`, and the `PRIORITY_MEMC` yield / 140-level warning display are untested on an OPD2515/PC. The priority table and the “locked but still 60 Hz” report are overseas reports.
- **No root:** TouchIdle JSON itself cannot be disabled. `force_pad_floor_fps` lifts the idle floor only to 60 Hz. ColorOS 17 may overwrite `peak_refresh_rate` / `min_refresh_rate`.
- **Temporary root:** a full reboot drops the bind-mount and returns to stock; the screen may go dark for 10–20 s during a soft reboot; a missing key refuses the patch.
- **Updates:** unauthenticated GitHub API calls may return 403 when rate-limited (the app explains and retries).
- **PC installer:** this release ships the APK only; upstream's Windows installer is not included.

---

## Credits and license

- **Upstream:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25** (engine 2).
- **License:** **GPL-3.0-or-later** ([LICENSE](LICENSE)) with the **attribution exception** ([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)). Third-party software: [THIRD_PARTY.md](THIRD_PARTY.md). No warranty.
- **SmoothOS changes:** package `local.fg.control` → `dev.warage.smoothos`; app name SmoothOS; 0.0.7 (versionCode 7); new launcher icon; ColorOS 17 TouchIdle unlock (key check, non-destructive copy patch, `nsenter -t 1 -m mount --bind`, soft reboot, one-tap `umount` restore, diagnostics); no-root refresh-rate defence (120 Hz vote, auto re-vote with cooldown/battery/count guards, five settings read/apply/restore, Game Assistant guide); six-language UI; pure white/black theme; accordion settings; WaraGe/SmoothOS auto-update; masked diagnostics; settings backup/restore JSON; CMD/PowerShell/Shell command helper.
  - v0.0.2: no-root per-app refresh rate (`oplusscreenmode` 12), actual active mode check (`cmd display get-active-mode 0`), `service call` return reading, top-rate special value 1 strategy, stacked buttons at 360 dp, masking/backup JSON/update tag audit fixes.
  - v0.0.3: Quick Settings 120 Hz vote tile (`SmoothOsTileService`), auto-detected supported refresh rates with unsupported chips disabled, `dumpsys display` diagnostics, font-scale caps and solid-colour dialog audit, stricter masking and parsers.
  - v0.0.4: persistent per-app refresh-rate presets with one-tap re-apply at the top of the 120Hz page (per-app accepted/refused summary, global vote warning), optional `appRates` backup field (max 128 validated), SurfaceFlinger timestats displayed rate in diagnostics and all three command tabs, update check 5 s retry and failure reason in diagnostics, redirect allowlist and stale file cleanup, linear-time ReDoS fixes (quoted-secret regex, serviceResult) with regression tests, monochrome palette cleanup.
  - v0.0.5: displayed-FPS measurement UI on the 120Hz page (timestats start/read/stop, vote vs active mode vs displayed fps verdict), three launcher shortcuts, an in-app post-reboot preset banner gated on `boot_id` with no new permission (default OFF), audit fixes for `exec`/`Broker.shell`/`ask` streams, timeouts, stderr and busy locks, timestats decimal boundary, 1 MB JSON limit, `force_pad_floor_fps` export normalisation and the `Update.follow` disconnect leak.
  - v0.0.6: one-tap 120Hz Doctor status card (7 traffic-light rows, first action, All / Needs action filter, masked copy), app preset list search and clear-all, ADFR display, audit fixes for clock rollback, surrogates, missed masking, diagnose locking and broker leaks.
  - v0.0.7: plain-language glossary (? buttons, six languages, one-line core + caveat), copy-only Doctor needs-action and 4-line status ADB scripts (no-root/su separated, allowlist-validated), PRIORITY_MEMC priority note, masking/locking/UI audit fixes.
- **External references:** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch), [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot). None of their code is in the shaders or engine.
- **More references (v0.0.2):** [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) (per-build `IOplusScreenMode` transaction tables, `requestRefreshRateWithToken`, `setAppOverrideRefreshRate` permission), [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) (`peak_refresh_rate`/`min_refresh_rate=1` top-rate special value and per-app rates). None of their code is included · [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya).
- **More references (v0.0.4):** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) (`dumpsys SurfaceFlinger --timestats` verification steps and `displayRefreshRate`), [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) (SurfaceFlinger-based rate monitoring), [FloppyPuff/Framely](https://github.com/FloppyPuff/Framely) (ColorOS 17 `oplusscreenmode` tokenless vote and per-app behaviour), upstream [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 (update check 5 s retry and failure reason). Principles only; no code copied.
- **More references (v0.0.5):** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) measurements (120 fps while touching → 60 fps 15 s after lifting; a vote did not bring it back), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) (`force_pad_floor_fps` is a switch: 0 = 50 Hz, any non-zero = 60 Hz, and it is not permanent), [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) (why 60 Hz is not offered as a settings step). Principles only; no code copied.
- **Source:** [github.com/WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS) · upstream [github.com/qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)

Android, OPPO, OPPO Pad Mini, ColorOS and other names are trademarks of their respective owners; this project is not affiliated with them.
