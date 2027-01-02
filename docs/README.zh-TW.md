<div align="center">

# SmoothOS

[한국어](../README.md) | [English](README.en.md) | [简体中文](README.zh-CN.md) | **繁體中文** | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="icon.png" width="160" alt="SmoothOS icon">

**在 Android 螢幕相鄰影格之間插入新影格、讓畫面更流暢的補幀應用程式**

基於開源專案 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（引擎 3），在 OPPO Pad Mini **OPD2515（ColorOS 17）** 上，以**免 root（原廠）**與**暫時 root（su）**兩種模式解決最後觸控後繪製掉到 60Hz 的 **TouchIdle（OTI）** 問題。

[**⬇ 下載最新版本（SmoothOS-1.0.0.apk）**](https://github.com/WaraGe/SmoothOS/releases/latest) · [更新紀錄（Releases）](https://github.com/WaraGe/SmoothOS/releases)

目前版本 **1.0.0**（versionCode 67） · 套件名稱 `dev.warage.smoothos` · 內建引擎 **SmoothEngine 3**

</div>

---

## 主要功能

- **補幀** — **SmoothEngine 3**（上游 2026-12-28 引擎 3 原始碼）在螢幕影格之間插入新影格，讓遊戲與影片更流暢。
- **120Hz 防護** — 120Hz 投票（`service call oplusscreenmode`）、依應用程式指定更新率並儲存預設與一鍵重新套用、掉到 60Hz 時自動重新投票。
- **解除 TouchIdle（暫時 root）** — 絕不覆寫原 `oplus_vrr_config.json`，而是把副本 `mount --bind` 後軟重開機。一鍵還原；完整重開機自動回到原廠。
- **120Hz Doctor** — 以號誌燈方式檢查 7 項（連線、TouchIdle、掛載、實際啟用模式、設定值、投票衝突、實際顯示 FPS），並提供可複製的修正指令。
- **更新率工具** — 快速設定圖磚一鍵 120Hz 投票、實際顯示 FPS 測量（SurfaceFlinger timestats）、更新率設定值讀取/套用/還原、過熱（40°C 以上）時暫停自動重新投票、設定備份/還原 JSON、診斷報告複製·分享。
- **應用程式內更新** — 從 GitHub Releases 檢查新版本 → 驗證 SHA-256 → 安裝。支援六種語言（한국어·English·简体中文·繁體中文·日本語·ไทย）與純白/純黑主題。

## 支援環境

| 項目 | 內容 |
|---|---|
| 裝置 | OPPO Pad Mini **OPD2515**（ColorOS 17.0.1.201 CN01） |
| Android | Android 12 以上（minSdk 31）· arm64 |
| 補幀連線 | 在應用程式**連線**頁面註冊本機（Wi‑Fi + 無線偵錯），或使用同一裝置的 adb · **不需要另外安裝 Shizuku** |
| 暫時 root | **選用** — 僅免 root 即可使用補幀與更新率防護；解除 TouchIdle 需要 su |
| 權限 | 9 個（見下方摺疊） |

## 安裝與使用

1. 從 [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) 下載 `SmoothOS-1.0.0.apk` 並安裝。可用 `.sha256` 驗證完整性；套件名稱與原版不同，可並存安裝。
2. 在**連線**頁面註冊本機（Wi‑Fi + 無線偵錯）或用 adb 連線。有暫時 root（su）時透過 su 執行。
3. 在 **120Hz** 頁面查看狀態徽章（暫時 root/免 root）與 TouchIdle、掛載、目前更新率，然後：
   - 暫時 root 時，在 **解除 TouchIdle — 暫時 root（su）** 摺疊中按下套用或還原（先顯示金鑰檢查結果）；
   - 免 root 時，在 **更新率防護** 摺疊中使用 120Hz 投票、自動重新投票與設定值，在 **依應用程式指定更新率（免 root）** 摺疊中為各應用程式指定更新率。
4. 重開機後按 **重新套用已儲存的應用程式預設（N 個）** 按鈕，一次重新送出所有已儲存的依應用程式更新率。

<details>
<summary><b>暫時 root（su）— 解除 TouchIdle 的運作方式</b></summary>

1. 絕不覆寫 `/my_product/etc/oplus_vrr_config.json` 原檔。
2. 先檢查原檔中 `touch_idle`、`hw_enable`、`sw_enable`、`touch_frame_change` 四個鍵是否都存在且為 true/false；任一缺失或型別不同就完全不改並中止。
3. 通過後，把副本中的四個值都改成 `false`，用 `nsenter -t 1 -m mount --bind` 掛到 PID 1 的掛載命名空間。原檔副本保存在 `/data/local/tmp/smoothos/oplus_vrr_config.original.json`。
4. 回讀確認四個鍵都為 `false` 後，送出 `setprop ctl.restart zygote`（軟重開機）。
5. **一鍵還原**執行 `nsenter -t 1 -m umount` 後軟重開機。**完整重開機**會解除掛載並回到原廠。

前提：Shark-en 等暫時 root 並在 KernelSU 中允許 SmoothOS。沒有 root 時按鈕不可用，應用程式以免 root 模式運作。

</details>

<details>
<summary><b>免 root 模式使用的指令與行為</b></summary>

- 120Hz 投票：`service call oplusscreenmode 4 i32 1 i32 3`（取消 `i32 0 i32 3`）。只要補幀助手（adb shell uid 2000）已連線，免 root 也能執行。
- 依應用程式更新率：`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`（rateId `1`=90Hz、`2`=60Hz、`3`=120Hz、`4`=144Hz、`7`=165Hz、`0`=取消）。屬系統記憶體狀態，重開機會重置，因此需重新套用已儲存的預設。
- 查看實際啟用模式：`cmd display get-active-mode 0`（例如 `120.00 Hz (Mode ID 1)`）。投票結果與實際生效分開顯示。
- 5 種更新率設定值（`force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、`user_refresh_rate`、`oplus_customize_screen_refresh_rate`）讀取/套用/還原，套用紀錄與一鍵復原。
- 自動重新投票：補幀中掉到 60Hz 時再次投 120Hz（冷卻、電量 15% 下限、10 分鐘最多 8 次；30 秒內兩次則 1→2→4→8 分鐘退避）。有過熱暫停開關（預設關，40°C 以上暫停、38°C 以下恢復）與省電時暫停。
- 自動偵測支援的更新率（`Display.getSupportedModes`）、基於 SurfaceFlinger timestats 的實際顯示 FPS 測量、應用程式預設的搜尋/篩選/排序/未安裝清理、設定備份/還原 JSON。
- 快速設定圖磚 `SmoothOS 120Hz 投票`、主畫面應用程式捷徑（120Hz 頁面 · 重新套用應用程式預設 · 複製診斷摘要）、重開機後重新套用預設的橫幅提示。

</details>

<details>
<summary><b>權限與注意事項</b></summary>

- 共 9 個權限：`INTERNET`·`ACCESS_NETWORK_STATE`（檢查更新）、`RECEIVE_BOOT_COMPLETED`（開機後提示重新套用預設）、`POST_NOTIFICATIONS`·`FOREGROUND_SERVICE`（不用 PC 註冊時的配對碼通知）、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（開啟電池最佳化排除頁面）、`REQUEST_INSTALL_PACKAGES`（更新安裝頁面）、`SYSTEM_ALERT_WINDOW`（更新率視窗的觸控區域）、`WRITE_SECURE_SETTINGS`（註冊時由應用程式經 adb 直接授予，用於短暫開啟無線偵錯）。
- **尚未在實機驗證。** 只通過程式碼與 JVM 單元測試；TouchIdle 解除、120Hz 投票、更新率設定、自動重新投票、遊戲助手繞過都未在 OPD2515 上實測。應用程式內也顯示同樣的限制。
- 免 root 無法關閉 TouchIdle JSON（唯讀分割區，開機只讀一次）。`force_pad_floor_fps` 最多把閒置下限提到 60Hz，ColorOS 17 可能覆寫 `peak_refresh_rate`/`min_refresh_rate`。
- 暫時 root：完整重開機會解除 bind-mount 回到原廠；軟重開機時螢幕可能熄滅 10~20 秒。只要有一個必要鍵缺失就拒絕套用。
- **國際版 ROM（OPD2516 等）：** 沒有 ColorOS 更新率服務（`oplus_vrr_service`）的 ROM 上，120Hz 投票、依應用程式更新率、TouchIdle 解除無法使用，應用程式會在診斷中提示。
- 更新以未驗證方式呼叫 GitHub API，請求過多時可能暫時回傳 403（會提示重試）。
- 診斷與分享內容會自動遮蔽序號、MAC、IP、Wi‑Fi 名稱、電子郵件、權杖等。

</details>

<details>
<summary><b>使用者確認裝置</b></summary>

<!-- 사용자 확인 시작: tools/feedback/devices.py -->
| 裝置 | 晶片 | Android | 已驗證版本 | 回報 |
|---|---|---|---|---|
<!-- 사용자 확인 끝 -->

目前為空——尚未在 OPD2515 實機上驗證。原回饋工具（`tools/feedback/devices.py`）讀寫此表。

</details>

<details>
<summary><b>自行編譯</b></summary>

需要 JDK 17、Android SDK（`platforms/android-35`、`build-tools/35.0.0`）、Android NDK `r27c`、glslang `16.7`、Python 3（`numpy`、`Pillow`）與 C++ 編譯器。

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <key.jks> <password.txt>
bash tools/test.sh
```

簽章金鑰請放在儲存庫之外。原理與結構見 [HOW_IT_WORKS.md](HOW_IT_WORKS.md) · [BUILD.md](BUILD.md) · [COLOROS.md](COLOROS.md)。

</details>

## 更新紀錄

完整更新紀錄見 **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)**。

## 授權

**GPL-3.0-or-later**（[LICENSE](../LICENSE)） + **署名例外**（[LICENSE-EXCEPTION.md](../LICENSE-EXCEPTION.md)） · 第三方軟體 [THIRD_PARTY.md](../THIRD_PARTY.md) · 基於 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（engine-3）。不提供任何擔保。

Android、OPPO、OPPO Pad Mini、ColorOS 為各自所有者的商標，本專案與這些公司無關。
