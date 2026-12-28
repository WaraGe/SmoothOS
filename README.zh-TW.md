# SmoothOS

[한국어](README.md) | [English](README.en.md) | [简体中文](README.zh-CN.md) | **繁體中文** | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="docs/icon.png" width="160" alt="SmoothOS 圖示">

**SmoothOS** 是在 Android 螢幕兩張畫面之間插入新畫面的應用程式。它以開源專案 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25（引擎 3，SmoothEngine 3）** 為基礎修改，針對 OPPO Pad Mini **OPD2515（ColorOS 17.0.1.201 CN01）**：ColorOS 17 的 **TouchIdle (OTI)** 政策會在最後一次觸控 2.5~3.5 秒後讓面板維持 120Hz、但繪製 (SW) 掉到 60Hz；SmoothOS 以**免 root（原廠）與臨時 root（su）兩種模式**盡量解決。

- 應用程式：**SmoothOS** · 套件：**`dev.warage.smoothos`** · 儲存庫：[WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS)
- 目前版本 **0.2.7**（versionCode 27），內建 **SmoothEngine 3**（上游 2026-12-28 引擎 3 原始碼）。
- [**下載**](https://github.com/WaraGe/SmoothOS/releases/latest)（`SmoothOS-0.2.7.apk` + `.sha256`） · [更新紀錄](CHANGELOG.md) · [ColorOS 17 技術說明](docs/COLOROS.md)

> [!IMPORTANT]
> **尚未在實機驗證。** OPD2515 原廠與臨時 root 都還沒有實機測試，只通過程式碼與 JVM 單元測試。TouchIdle 解鎖、120Hz 投票、刷新率設定、自動重投與遊戲助手繞道都必須在裝置上確認。應用程式內也會顯示同樣的限制。

---

## 雙模式：免 root（原廠）+ 臨時 root（su）

| | 免 root（原廠）— 基本補幀 + 刷新率防護 | 臨時 root（su）— 完全關閉 TouchIdle |
|---|---|---|
| 補幀（SmoothEngine 3，源自原版 v0.25 引擎 3） | ✅ | ✅ |
| 120Hz 投票（`service call oplusscreenmode 4 i32 1 i32 3`） | ✅ 透過補幀助手（adb shell 權限） | ✅ |
| 依應用程式指定刷新率（`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`，免 root） | ✅ 透過補幀助手執行，重開機後清除 | ✅ |
| 實際啟用模式驗證（`cmd display get-active-mode 0`） | ✅ | ✅ |
| 補幀中掉到 60Hz 時自動重投 | ✅（冷卻、電量 15%、10 分鐘 8 次） | ✅ |
| 讀取/套用/還原 `force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、`user_refresh_rate`、`oplus_customize_screen_refresh_rate` | ✅ | ✅ |
| 遊戲助手白名單說明與捷徑 | ✅（未經證實的社群回報） | ✅ |
| 關閉 TouchIdle（`oplus_vrr_config.json`） | ❌ 唯讀分割區，開機只讀一次 | ✅ 副本 bind-mount + 軟重啟 |
| 一鍵還原 | — | ✅ `umount` + 軟重啟 |

### 1. 臨時 root（su）— 關閉 TouchIdle

1. **絕不覆寫**原始檔 `/my_product/etc/oplus_vrr_config.json`。
2. 先檢查原 JSON：**`touch_idle`、`hw_enable`、`sw_enable`、`touch_frame_change`** 必須全部存在且為 true/false。缺少任一鍵或型別不同時**不做任何修改並安全中止**，列出缺少的鍵（不硬編碼假設）。
3. 在副本中把四個值都改為 `false`（其餘位元組原樣保留）。
4. 用 `nsenter -t 1 -m mount --bind` 掛載到 PID 1 掛載命名空間；原始副本保存在 `/data/local/tmp/smoothos/oplus_vrr_config.original.json`。
5. 回讀確認四個鍵皆為 `false`，再送出 `setprop ctl.restart zygote`（軟重啟）。
6. **一鍵還原**以 `nsenter -t 1 -m umount` 後軟重啟。**完整重開機**會自動解除掛載並回到原廠。

需要臨時 root（如 Shark-en）並在 KernelSU 中允許 SmoothOS。沒有 root 時按鈕會停用，應用程式以「免 root（原廠）— 基本補幀 + 刷新率防護」模式運作。

### 2. 免 root（原廠）— 基本補幀 + 刷新率防護

- **誠實的限制：** `oplus_vrr_config.json` 位於唯讀分割區，`system_server` 只在開機讀一次，免 root 無法修改或掛載，因此不能完全關閉 TouchIdle；以下功能盡量維持。
- **120Hz 投票：** `service call oplusscreenmode 4 i32 1 i32 3`（解除：`i32 0 i32 3`），補幀助手（adb shell，uid 2000）連線時免 root 即可執行。
- **依應用程式指定刷新率（免 root，v0.0.2）：** `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`（rateId `1`=90Hz、`2`=60Hz、`3`=120Hz、`4`=144Hz、`7`=165Hz，`0`=解除）。在 120Hz 頁的「依應用程式指定刷新率（免 root）」摺疊中，對補幀目標應用程式（已選遊戲）或手動輸入的套件名稱套用或批次解除。套件名稱以嚴格 allowlist（`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`，最多 128 字元）檢查，並以 `ProcessBuilder` argv 陣列執行。此狀態存於系統記憶體，重開機後清除。
- **實際啟用模式驗證（v0.0.2）：** 解析 `cmd display get-active-mode 0` 並顯示 `120.00 Hz (Mode ID 1)`。在 120Hz 投票、依應用程式指定、設定套用後會自動重新讀取，把投票結果與實際刷新率分開顯示（`已傳送 120Hz 投票 ≠ 實際 120Hz`）。`service call` 回傳的布林值（1/0）表示系統是否接受請求。
- **快捷設定磁貼（v0.0.3）：** 將應用程式的 `SmoothOsTileService` 加入快捷設定後，可在通知欄一鍵開啟/關閉 120Hz 投票。標籤誠實顯示 `SmoothOS 已投 120Hz` / `SmoothOS 預設` / `SmoothOS 需要輔助程式`，副標題為 `投票 ≠ 實際鎖定 120Hz`。沒有補幀助手或臨時 root 時不會當機，而是開啟應用程式引導連線。
- **自動偵測支援刷新率（v0.0.3）：** 讀取 `Display.getSupportedModes()`（如 `60 / 90 / 120 Hz`）並反映到 120Hz 頁面與依應用程式晶片。OPD2515（最高 120Hz）上只有 `120Hz / 90Hz / 預設` 可用，`165Hz / 144Hz（可能不支援）` 晶片會灰顯停用。
- **`dumpsys display` 診斷（v0.0.3）：** 安全解析 `mActiveModeId` 與 `PRIORITY_*` 投票行並加入診斷摘要。全域 120Hz 投票開啟時會提示依應用程式設定可能被覆蓋（Hz120Switch 實測）。
- **依應用程式刷新率預設儲存與一鍵重新套用（v0.0.4）：** 依應用程式刷新率（`pkg -> rateId`）會儲存在本機設定與備份 JSON。ColorOS 只把依應用程式請求放在記憶體中，重開機後清除，因此 120Hz 頁頂端的 **`重新套用已儲存的應用預設（N 個）`** 按鈕可一鍵全部重送。結果會依每個應用程式的 `Parcel` 回傳值誠實統計（成功 · 拒絕 · 無法確認 · 失敗）；全域 120Hz 投票開啟時會先確認並在結果中重複警告（可能覆蓋依應用程式設定）。被拒絕的重新套用不會刪除已儲存預設。
- **實際顯示刷新率驗證與診斷（v0.0.4）：** 診斷摘要新增 `dumpsys SurfaceFlinger --timestats -dump -clear` 的 `displayRefreshRate`（實際顯示 fps），三個命令頁新增 `dumpsys display` 投票查詢與 SurfaceFlinger timestats 命令。更新檢查在 5 秒無回應時再試一次，並把失敗原因記入診斷（與上游 v0.25 相同）。
- **實際顯示 FPS 測量介面（v0.0.5）：** 120Hz 頁的 **實際顯示 FPS 測量（SurfaceFlinger timestats）** 摺疊中可一鍵 **`[開始測量]`**（`--timestats -enable`）→ **`[查看結果]`**（`-dump -clear` 解析並清空計數器）→ **`[停止測量]`**（`-disable`）。並排顯示 **投票狀態 · 啟用模式（get-active-mode） · 實際顯示 FPS（timestats）**，並將顯示 fps 與啟用模式比較，誠實判定 `一致 / 低於啟用模式（可能是 TouchIdle SW 降頻或靜止畫面）/ 不同 / 接近最高刷新率 / 低於最高刷新率 / 無法判定`。沒有助手/su 或 timestats 關閉時不會崩潰，直接顯示原因。
- **更多參考（v0.0.6）：** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) 的 ADFR 3.0 硬體 1Hz 降頻說明與「以真實物理 `Display.Mode` 驗證」原則、[Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的 `oplus_vrr_config.json` 鍵清單（含 `adfr_enable`）、韓國 OPPO Find N6 貼文（[meeco.kr/mini/42550604](https://meeco.kr/mini/42550604)：觸控閒置 2.5 秒後非白名單應用程式鎖定 60Hz，加入遊戲助手的應用程式在白名單內）。僅參考原理，未複製程式碼。
- **更多參考（v0.0.7）：** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0（70 級與 140 級強鎖、發熱/AOD 覆蓋警告、物理 Display.Mode 驗證）、[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)（PRIORITY_MEMC 70·發熱 80·動畫 90·AOD 121·指紋 130·RATING_TEST 140）、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)（50Hz 下限）。僅參考原理，未複製程式碼。
- **桌面捷徑 + 重開機後預設橫幅（v0.0.5）：** 長按應用程式圖示可使用 **`開啟 120Hz 頁面`**、有預設時的 **`重新套用應用預設（N 個）`**、**`複製診斷摘要`**（動態，六種語言）。不新增 `RECEIVE_BOOT_COMPLETED` 權限：僅在開啟預設關閉的設定後，開啟應用程式時比較核心 `boot_id`（後備：開機時間），在 120Hz 頁頂端顯示 **「裝置已重新啟動。要重新套用已儲存的 N 個應用預設嗎？」** 橫幅（[重新套用]/[關閉]）。
- **v0.0.5 安全·解析·資源深入稽核：** `ColorOs.exec` 改為執行緒安全、上限 512KB 的輸出槽，逾時/中斷時用 `destroyForcibly` 確保結束子程序；`Broker.shell` 將 stderr 併入 stdout 防止管道死結、使用有上限輸出槽並在失敗時強制結束；`Broker.ask` 輸出上限 256KB 並關閉流；移除 `revoke`/啟動 appops 的無界 `waitFor`。所有 ColorOS 操作的忙碌鎖改為 `AtomicBoolean`（消除檢查-設定競態），批次 `appRates` 只持鎖一次。另修復：`Vrr.parseTimestats` 6 位小數邊界（不再誤讀 `120.1234567`）、JSON 修補/檢查 1MB 上限、`force_pad_floor_fps` 匯出正規化為 0/60（裝置值 30 等曾使匯出的備份被自身解析拒絕）、`Update.follow` 例外時斷開連線、JSON `null` 不再變成文字 `"null"`、`readDisplay` 忽略 NaN 刷新率、被拒絕的投票不再計入重投額度。
- **120Hz Doctor 狀態檢查卡（v0.0.6）：** 在 120Hz 頁頂端新增七項號誌燈檢查卡 — ① 補幀助手/臨時 root (su) 連接 ② 真實的 `TouchIdleBean.mEnable`（`dumpsys oplus_vrr_service`）③ `oplus_vrr_config.json` 四個鍵與 `mount --bind` ④ 實際啟用顯示模式（`cmd display get-active-mode 0`）⑤ 系統設定（`force_pad_floor_fps`/`peak_refresh_rate`/`min_refresh_rate`）⑥ 全域投票（`voteOn`）與依應用程式預設衝突 ⑦ 實際顯示 FPS（`SurfaceFlinger --timestats`，已測量時）。每一項只依實際讀到的證據分為`已確認`/`注意·需要處理`/`未確認`；部分讀取（如 `TouchIdleBean` 缺 `mEnable`）、`?`、無權限絕不當作已確認。頂部有單行**`先做的事`**指南、**`[全部 / 需處理]`**篩選和**`[複製檢查結果]`**（套用 `Vrr.mask`），並在 `adfr: true` 時提示可能出現硬體 1Hz ADFR 降頻。
- **應用預設清單搜尋與全部清除（v0.0.6）：** 依應用程式刷新率清單同時顯示首頁選擇的遊戲與已儲存預設的套件名稱，新增**搜尋框**依套件名稱或應用程式名篩選（摺疊 Unicode/全形空格、忽略大小寫，0 結果時出現**`[清除搜尋]`**）。**`清除全部已儲存預設（N 個）`** 會在不透明確認框中顯示數量，只刪除依應用程式預設（`appRate.*`），保留全域 120Hz 投票、自動重投、刷新率設定與主題。
- **v0.0.6 安全·解析·UI/UX 深入稽核：** 修正 `Vrr.shouldRevote` 在裝置時鐘回退（NTP/手動）後會永久阻止重投的問題、`Vrr.exportBackup` 寫入無效或超過 128 個預設導致自身 `parseBackup` 拒絕的往返缺陷、`Vrr.clip` 把 emoji 代理對切成孤立代理項的問題（新增 `Vrr.clipCodePoints`，捷徑短標籤上限 10 碼點並失敗後 1 分鐘重試）。遮蓋新增連字號 MAC、18~20 位 ICCID 類數字及 `SERIAL_NUMBER`/`ICCID` 鍵。`ColorOs.diagnose` 在忙碌鎖內執行並在 root 消失後清空舊的掛載/鍵快取；`applySettings` 不再把讀取失敗的 `"?"` 存為原值，`applyPeakOne` 僅在還原成功時關閉開關；`readActiveMode`/`readDisplay` 在部分讀取時重試其他路徑並清除過期的支援刷新率。`Broker` 修正 `set(null)`、null `chosen`、mode allowlist、殘留半包引擎緩衝、缺少 `engine.cer` 項目、`revoke` 在主執行緒阻塞（改獨立執行緒）、`moved()` 行程洩漏。`Update.install` 重新驗證儲存的版本與 URL，`SmoothOsTileService` 首次點擊時背景確認 su 後再投票，修正應用程式捷徑重新套用的確認文案。
- **易懂術語說明與自訂 ADB 腳本（v0.0.7）：** 120Hz 頁與 Doctor 中，`TouchIdle`、`ADFR`、`oplusscreenmode`、`force_pad_floor_fps`、`PRIORITY_MEMC`、`mount --bind`、`timestats`、軟重啟旁的緊湊 `?` 按鈕（48dp）和可摺疊的**易懂術語說明**卡片，用純 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` 以 6 種語言顯示**一行重點 + 一行注意**。CMD / PowerShell / Shell 三個分頁新增**`[複製目前狀態檢查 4 行]`**和**`[僅複製需處理的 Doctor 命令]`**——**僅供複製（絕不自動執行）**，將**免 root（原廠）**與**臨時 root (su)**明確分區，套件名稱、rateId、設定值均經 allowlist 驗證（含注入字元的項目整條剔除）。
- **自主發現（v0.0.7）：** 從 [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0 與 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) 的優先順序表確認：`PRIORITY_MEMC`(70) 會讓位給發熱(80)、切換動畫(90)、AOD(121)、指紋(130)，而海外應用程式的 140 級強鎖（`enterPSModeOnRateWithToken`）無視發熱/AOD 保護，且存在「顯示鎖定成功但實際仍是 60Hz」的案例，已反映到投票說明、術語說明與文件（SmoothOS 不用 140 級，並核對實際啟用模式）。僅參考原理，未複製程式碼。
- **v0.0.7 安全·解析·UI/UX 深入稽核：** Doctor 設定列檢查 `force_pad_floor_fps` 允許範圍（0~120）且 `peak=min=1` 特殊分支不再跳過 pad 檢查，遮蓋新增 URL 憑證、AWS 金鑰 ID、PGP 私鑰區塊與 `pass=`，`exportBackup(null)` 防禦，`ColorOs` 為 `vote`/`softReboot`/`timestatsToggle`/`applySettings`/`restoreSettings`/`applyPeakOne`/`importConfig` 加共享忙碌鎖、`readSetting` 拒絕未知鍵、`refreshDoctor` 快照，`Broker` 跳過 zip 目錄項目、清理 `revoke`/`moved()` 行程、`curHz`/`maxHz` 防污染、`hud()` 短列與 `session` 空指標防禦，`Update` 清除殘留 `why`、拒絕非 443 連接埠、防止 `install` busy 卡死、`installed()` 不拋例外與安全截斷說明，`Shortcuts` 退避、磁貼在 su 下投票失敗時開啟應用程式，`MainActivity` 旋轉/寬度變化重排、null 套件名稱防禦。
- **還原備份預覽 · 上次檢查時間 · What's New（v0.0.8）：** 還原 JSON 備份前，先用 `Vrr.diffBackup(current, incoming)` 計算**新增·變更·刪除的應用預設數量與名稱、每項設定的前 → 後值（`force_pad_floor_fps` 等）**，在純 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` 中顯示，確認後才套用；沒有變化時如實提示「沒有將變更的項目」。**120Hz Doctor** 卡片會儲存並顯示上次診斷完成時間，未檢查、時鐘倒退或超過 24 小時時附加「建議重新檢查」。更新後首次啟動顯示可關閉的**一次性 What's New 徽章**（6 種語言，TalkBack 關閉按鈕焦點安全，純色）。
- **自主發現（v0.0.8，`web_search` 1 次——僅參考原理，未複製程式碼）：** [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) 記錄：低於最高檔（如 90Hz）僅靠 `peak_refresh_rate`/`min_refresh_rate` 設定鍵難以固定（廠商二級頁面會覆蓋），需要用 `oplusscreenmode` 12 逐應用程式下發。`Vrr.belowTopSetting()` 偵測到低於面板最高（120Hz）的 peak/min 時，在刷新率設定摺疊中顯示 6 種語言提示「僅設定鍵可能無法維持——請使用依應用程式指定刷新率」。文件也記錄了 [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) 1.1.1 的鎖定畫面·標準設定觀察與 165Hz 閒置 33Hz 觀察作為依據。
- **v0.0.8 安全·解析·UI/UX 深入稽核：** 備份 JSON 上限依文件改為 1MiB，驗證可選 `versionCode`（1~1000000）並拒絕異常 `appRates` 值類型，`Vrr.clip` 代理對邊界防護，`Vrr.rebooted` 防溢位比較，拒絕 `force_pad_floor_fps` 儲存值前導 0，遮蓋增強（IPv6·手機號碼·Slack `xoxc`/`xoxd`·npm·Google OAuth），`Broker` 自動重投反映真實螢幕狀態（`screenAwake`）、忽略異常電池容量、`unpack` 拒絕 `..`/越界路徑、`ask` 看門狗提前結束，`Update.VERSION_CODE` 關聯。**權限仍為 9 個，未新增 `.github/workflows`。**
- **自動重投退避（v0.1.0）：** 當自動重投在 **30 秒內達到 2 次**時，`RevoteBackoff` 會把下次自動重投延後 **1 → 2 → 4 → 8 分鐘**（最多 8 分鐘）。**120Hz 連續穩定 60 秒**（≥ 面板最大的 75%）或按 **[120Hz 投票]/[重設重投退避]** 可清除階段。即使 NTP/手動改時導致時鐘回撥也不會永久阻塞；**120Hz 頁面、狀態列與診斷**以 6 種語言顯示如實的階段和下次重試時間。每 10 分鐘 8 次、冷卻與電量 15% 限制不變。
- **一鍵複製 120Hz 狀態報告（v0.1.0）：** 將 Doctor 7 列、**上次檢查時間**、**最近狀態變化（最多 5 筆）**、**投票/啟用模式/timestats FPS/重投退避狀態**以及**裝置環境（不含敏感識別）**合併為一份純文字報告並一鍵複製（`Vrr.stateReport`，必須經過 `Vrr.mask`）。診斷也會記錄每次自動重投後的更新率。
- **自主發現（v0.1.0，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.0 稽核：** 依據 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 0.23.5·0.24 所述「記錄重投次數及緊接其後的更新率」，`Broker` 現在記錄自動重投下一拍的更新率（`lastRevoteHz`），並在狀態列、報告與診斷中顯示 `隨後 N Hz`（0.24 移除了 ColorOS 120Hz 請求實驗功能；0.25 為 2026-12-27 最新）。稽核新增對帶引號 JSON 鍵（`"password": ...`）、IPv6 zone ID、Amex 卡、無連字號市話、Stripe webhook/PyPI/DigitalOcean 權杖及 URL 查詢權杖的遮蓋，並把測試中的假權杖字面量改為執行時組合。
- **120Hz Doctor 逐列一鍵詳情/處理對話方塊（v0.1.1）：** 點按 Doctor 7 列中的任一項目會開啟純 `#FFFFFF`/`#000000` 不透明 `Ui.dialog`，顯示 ① 目前判定（`已確認`/`注意·需要處理`/`未確認`）② 實際讀取的依據 ③ 連結術語說明（Glossary）的易懂說明與注意點 ④ 該項目專屬的僅複製命令（免 root 與臨時 root (su) 分區、allowlist 驗證），並有 **[複製此命令]** 按鈕。無需處理的項目顯示唯讀檢查命令。每列可點按（有漣漪與焦點框），在 360dp/平板橫向自動換行。術語說明新增 **補幀助手/臨時 root (su)** 與 **啟用顯示模式** 兩個詞條，讓 7 列都有連結術語。
- **分享統一 120Hz 狀態報告（v0.1.1）：** 在 [複製 120Hz 狀態報告] 旁新增 **[分享報告]** 按鈕。一律經 `Vrr.mask` 遮蓋後以 `Intent.ACTION_SEND`（`text/plain`）交給 Android 分享面板，**不新增權限或 provider**；沒有可分享的應用程式時複製到剪貼簿。`Ui.actions` 讓兩個按鈕在平板橫向並排、在 360dp 手機上下排列。
- **自主發現（v0.1.1，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.1 稽核：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.23.3 記錄：像 YouTube 這樣最前面的應用程式自行要求更新率時，即使把螢幕設為 120Hz，Android 也會跟隨要求降到 60Hz 或 30Hz（0.25 為最新）。反映：啟用模式低於面板最高時，Doctor 第 4 列與報告用 6 種語言提示「最前面的影片應用程式可能自行要求較低更新率（如 30fps 影片的 60Hz）— 請關閉該應用程式或用依應用程式更新率指定後再確認」。稽核修正 `RevoteBackoff` 在異常時鐘（`Long.MAX_VALUE`）下溢位產生負等待、`Vrr.docDetailText` 越界列誤讀 FPS 文字、`docKeysSummary(null)` 與 `exportBackup` 空欄位 NPE、`diffBackup` 控制字元、`stateReport` 空版本；遮蓋新增 Discord webhook URL、韓國營業執照號與長 URL userinfo（1,024 字）。**權限維持 9 個，未新增 `.github/workflows`。**
- **依應用程式預設篩選晶片 · 未安裝標記（v0.1.2）：** 搜尋框下方新增精簡篩選晶片 **`全部 N` / `已指定 N` / `未指定 N`**，可快速查看、修改或解除已儲存預設。已儲存預設但本機未安裝的套件顯示 **`（未安裝）`**，不會自動刪除。結果為 0 時顯示原因說明與 **[重設篩選與搜尋]** 按鈕。
- **120Hz Doctor 摘要徽章（v0.1.2）：** 卡片頂部顯示 **`已確認 N` / `注意 N` / `未確認 N`** 徽章並與 **[全部 N / 需處理 N]** 篩選晶片連動。點按注意徽章只看需處理項目，點按已確認或未確認徽章看全部。
- **自主發掘（v0.1.2，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.2 稽核：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.24（2026-12-26）記錄即使裝置發熱被系統鎖到 60Hz 也會推回 120Hz，0.22.2 則記錄發熱降頻時跟隨系統（最新 0.25）。反映為電池達 40°C 以上時 Doctor 第 4 列的發熱保護注意點（`s_doc_r4_heat_hint`，6 種語言；讀取 `ACTION_BATTERY_CHANGED` 黏性廣播，不新增權限）。稽核修正了首次建置 Doctor 篩選崩潰、`shouldRevote` NaN、歷史發布競態、60Hz 面板最大值、更新校驗碼跳過、單調時鐘重試、遮蓋（Notion/OAuth 刷新權杖/點分電話/`::` IPv6）。**權限維持 9 個，未新增 `.github/workflows`。**
- **僅批次清理未安裝應用程式的預設（v0.1.3）：** 只有當至少一個 `appRate.*` 預設經 `NameNotFoundException` 確認未安裝時，依應用程式更新率摺疊區才顯示 **`[清理未安裝預設（N 個）]`** 按鈕。點按後在純 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` 中列出要刪除的套件名稱（最多 20 個，其餘顯示「另有 N 個」），確認後只刪除對應的 `appRate.*`（已安裝應用程式的預設、全域 120Hz 投票、設定與主題保持不變）。僅 `NameNotFoundException` 視為未安裝，受限或無法讀取的套件保守視為已安裝。
- **電池溫度一行顯示（v0.1.3）：** 120Hz 頁面狀態摘要、診斷摘要和統一狀態報告顯示 **`電池 XX.X°C`** 一行（免權限讀取 `ACTION_BATTERY_CHANGED` 黏性廣播，快取 20 秒，讀取失敗顯示 `未確認`）。達 40°C 以上時附帶發熱保護注意，說明系統可能將螢幕限制在 60Hz，並建議發熱期間暫時關閉自動重投。
- **自主發掘（v0.1.3，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.3 稽核：** 將 qoqoqi/android-frame-interpolation v0.25 README 排障表中的「裝置過熱 → 在主頁關閉 120Hz 保持，讓系統降至 60Hz，此時不補幀 60fps 遊戲」反映到發熱注意文。稽核修正：有效 emoji（代理對）在搜尋/清理中消失（`clean`/`foldSpaces`）、權杖遮蓋遺漏（xAI、Groq、Perplexity、Linear、Replicate、Neon、Supabase、Vercel、Docker、DigitalOcean OAuth、Mailgun、Twilio SID、點分 MAC、+82 手機號）、磁貼連點競爭（`AtomicBoolean`）、未檢查 `setDynamicShortcuts` 回傳值、`ColorOs.readDisplay` 部分更新、`restoreSettings(null)` NPE、`importConfig` 未淨化、`Update` 工作執行緒遇 `Error` 時 `busy` 卡住、`Broker` 狀態欄位可見性（`volatile`）與參數防護。**權限仍為 9 個，未新增 `.github/workflows`。**
- **過熱時暫停自動重投開關（v0.1.4，預設關閉）：** 120Hz 頁面的自動重投摺疊區新增 **`[過熱時暫停自動重投]`** 開關（不新增權限）。開啟後，電池達 **40.0°C 以上**時只暫停**自動重投**，降到 **38.0°C 以下**自動恢復（遲滯）。**手動投票、依應用程式指定與快速設定磁貼始終可用**，讀不到溫度（NaN 或越界）時不會暫停。Broker 以 20 秒快取讀取 sysfs 電池溫度，實際暫停自動重投並在 `STATUS` 回傳 `thermalPaused`。
- **一致的顯示與備份（v0.1.4）：** 開關狀態、目前是否暫停和電池溫度以同一句（關閉 / 監視中 / 生效中 / 未確認，6 種語言）顯示在 **120Hz 頁面狀態列**、**120Hz Doctor 第 4 列依據**、**診斷摘要**和**統一狀態報告**中。40°C 發熱注意文也會提示開啟[過熱時暫停自動重投]。備份/還原 JSON 與還原 Diff 預覽包含可選欄位 `thermalPause`（舊備份還原為關閉），`ColorOs.export`/`importConfig` 也會處理。
- **自主發掘（v0.1.4，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.4 稽核：** 將 dsk66625 文件中「投票只是系統接受的請求，閒置、發熱或應用程式策略仍會降低實際模式」的說明、**發熱保護（80）> `PRIORITY_MEMC`（70）**優先順序表，以及 snoozeGG/LSFG4-Android（2026-12-24 預發布版）預設關閉的 `Keep 120 Hz (test)` 說明反映到開關描述中。稽核修正：`Broker.tell()` 執行緒啟動失敗卡住與 `appops` 輸出串流洩漏，`MainActivity` `act`/`reread`/`applyBackup` 遇 `Error`/例外時卡住，`Vrr.mask` 遺漏（Slack 傳入 Webhook、GitLab Runner 權杖、X API Bearer），JSON 數字前導 0（`01`）錯誤。**權限仍為 9 個，未新增 `.github/workflows`。**
- **Broker 電池溫度備援（`dumpsys battery`）與讀取來源（v0.1.5）：** 當 `Broker` 讀不到 sysfs `/sys/class/power_supply/battery/temp`（例如受 SELinux 限制）時，會以 `Vrr.parseDumpsysBatteryTemp` 嚴格解析 `dumpsys battery` 輸出中的 **`temperature: NNN`**（0.1°C 單位）列作為備援（不新增權限；asks 執行緒一次一個，快取 20 秒）。兩者都失敗或超出 -40..100°C 時維持 `NaN`/未確認，不會觸發發熱暫停。120Hz 頁面電池列、診斷摘要、統一狀態報告會簡短顯示讀取來源（`sysfs`/`dumpsys`/`broadcast`），`Broker` STATUS 攜帶 `batteryTempSource`。助手已連線並有讀數時，應用也顯示該值與來源。
- **ColorOS 刷新率優先順序參考表（v0.1.5，術語說明·Doctor 第 4 列，六種語言）：** 摺疊的**易懂術語說明**卡片和 120Hz Doctor 第 4 列詳情對話方塊一眼顯示 **指紋 130 > AOD 121 > 低刷新率顯示 110 > 切換動畫 90 > 發熱保護 80 > 投票（`PRIORITY_MEMC`）70 > 一般視窗請求 0**。並註明數字來自 `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot` 公開分析表，未在 OPD2515 上驗證。
- **自主發掘（v0.1.5，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.5 稽核：** 將 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README 的 **OTA 注意**（ColorOS 更新可能收緊 `oplusscreenmode` 權限檢查，導致投票被拒絕）反映到投票摺疊區提示（`s_vote_ota_note`）。稽核修正：`Vrr.parseActiveMode` 備援鍵會誤讀 `valid=9` 等詞中的 `id=`（加入 `(?<![A-Za-z0-9_])` 詞邊界）；`Vrr.mask` 遺漏的 Google OAuth 用戶端密鑰 `GOCSPX-`、Shopify `shpat_`/`shpss_`、Figma `figd_`、Postman `PMAK-`、HashiCorp Vault `hvs.`、age `AGE-SECRET-KEY-1`。另外，`exportBackup` 現在會將手寫 `Config` 的 null/越界欄位正規化，使匯出總能讀回；`ColorOs.exec` 的 reader 執行緒啟動失敗有保護，`MainActivity.applyBackup` 執行緒啟動失敗會提示。**權限仍為 9 個，未新增 `.github/workflows`。**
- **最近狀態轉換事件時間軸（v0.1.6，本機記憶體最多 12 筆，不新增權限）：** 投票·自動重投·進入發熱暫停（40.0°C 以上）·自動恢復（38.0°C 以下）·啟用模式變化·重新啟動會附時間與簡短摘要，只保存在本機（最多 12 筆；相同狀態連續出現時只更新時間，不新增重複列）。顯示在 120Hz 頁面摺疊的**診斷與日誌**卡片、診斷摘要副本和**統一狀態報告**中（最新在前），複製前始終以 `Vrr.mask` 遮蓋。
- **依應用程式預設排序晶片（v0.1.6）：** 在依應用程式刷新率摺疊中新增**名稱 / 刷新率 / 未安裝置底**排序晶片（`Vrr.sortApps`）。與現有全部/已指定/未指定篩選、搜尋字詞、`（未安裝）`標記和`[清理未安裝預設]`搭配使用；刷新率依儲存預設的 Hz 由高到低排序（未指定在後），未安裝置底把已安裝應用程式依名稱排在前面。
- **自主發掘（v0.1.6，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.6 稽核：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的開機指令碼會因開機初期 binder 服務尚未註冊而重複 `service call` 直到成功，已反映到重新啟動橫幅說明（`s_reboot_wait_note`）。稽核：為 `Vrr.mask` 每條規則加原文必要條件守衛，最壞惡意輸入從約 310ms 降到數十 ms（4,146 個輸入輸出一致，ReDoS 總計 7.6 秒 → 1.3 秒），`exportBackup` 驗證主題·語言允許清單，`parseHistory`/`parseEvents` 不再從其他 schema 的完整文件搶救條目，Broker 非同步電池備援增加世代防舊值覆蓋。**權限維持 9 個，不新增 `.github/workflows`。**
- **清空事件按鈕（v0.1.7）：** 120Hz 頁面摺疊的**診斷與日誌**卡片中，只有存在 1 筆以上最近狀態轉換事件時才顯示 **`[清空事件（N 筆）]`** 按鈕。點按後開啟純 `#FFFFFF`/`#000000` 不透明確認方塊並顯示實際要刪除的數量；確認後呼叫 `ColorOs.clearEvents()`，**僅刪除 `eventTimeline`**（檢查紀錄、應用預設、設定、120Hz 投票與註冊保持不變）。
- **`News.read` 線性解析最佳化（v0.1.7）：** 清單解析器不再逐行編譯正規表示式，改用純字元檢查同一語法（`app`/`engine` 行、版本與 1-6 位數字、`final|trial`、`|` 分隔，連 Java 正規表示式對行尾文字的終止符規則也保持一致）。2 萬行惡意輸入的最壞時間從約 80ms 降到數 ms，與舊實作比較 35,438 個案例輸出差異為 0。
- **自主發掘（v0.1.7，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.7 稽核：** 將 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README 中「PC 連接多台裝置時應用 `-Serial` 指定目標」的提醒，以 `-s <序號>` 加入**檢查與還原命令**摺疊區（`s_cmd_multi_note`，六種語言）。稽核：`Vrr.mask` 新增 Square `sq0atp-`/`sq0csp-`、Sentry `sntrys_`/`sntryu_`、GitLab 部署權杖 `gldt-`、Airtable PAT、Microsoft Teams Webhook URL；修正 `Vrr.clipCodePoints` 在截斷處留下孤立高代理項的問題；事件時間軸基準讀寫統一在同一 `EV_LOCK` 下（`observeEvents`/`noteActiveEvent`）；`MainActivity` 背景執行緒啟動失敗時（更新、連線、引擎、解除、回報、診斷複製、啟動診斷）不再當機或讓按鈕／狀態卡住。嚴格 JSON 解析器新增異常常值後綴與轉義重複鍵的回歸測試。**權限保持 9 個，不新增 `.github/workflows`。**
- **可選裝置序號 (-s) 輸入框（v0.1.8）：** 在 120Hz 頁面摺疊的**檢查與還原命令（CMD / PowerShell / Shell）**區域新增可選**裝置序號 (-s)** 輸入框。留空時與以前一樣使用 `adb ...`；填寫後依嚴格 allowlist（`^[A-Za-z0-9._:-]{1,64}$` — 拒絕空白、引號、`;`、`&`、`|`、`$`、反引號與換行等）驗證，並在三個命令分頁、4 行狀態檢查、Doctor 需處理命令與逐列 Doctor 命令的每個 `adb` 後自動加上 `-s <序號>`（`Vrr.cleanSerial`/`Vrr.withAdbSerial`）。無效值不會產生錯誤命令，只顯示明確錯誤且不套用。有效序號只儲存在本機設定，不寫入匯出的備份 JSON。
- **`Vrr.mask` 商業登記號線性掃描（v0.1.8）：** `123-45-67890` 規則由正規表示式改為線性字元掃描（`Vrr.maskBizNumbers`），並加入必要條件守衛（字元存在表、最長數字／十六進位連續長度、電話形狀、MAC 連字號形狀）。v0.1.7 最慢的惡意輸入 `mask biz number long` 從約 55ms 降到約 6~15ms，與舊實作比較 41,771 例輸出差異 0。新增六種語言的序號輸入／錯誤／說明（`s_cmd_serial_*`），多裝置提示（`s_cmd_multi_note`）改為指向序號輸入框。
- **自主發掘（v0.1.8，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.8 稽核：** 將 dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot README 的 ColorOS 17 分析（`overridePeakRefreshRateIfNeed` — 全域投票期間 ColorOS 可能自動把 `peak_refresh_rate` 提高到投票的刷新率，且無需手動固定 `min_refresh_rate`）加入**刷新率防護**摺疊區的投票提示（`s_vote_peak_note`，六種語言）。稽核修正：`Vrr.looksLikeInjection` 會放過含兩個以上換行的值、`Vrr.clip`/`clipCodePoints` 在截斷處可能留下孤立低代理項、Broker 執行緒啟動失敗防護（`ask` 看門狗、讀取、關閉、`revoke`、`shell`）、`ColorOs.clearPresets` 空值防護，並補上 `Vrr.mask` 遺漏模式（GitLab 管線觸發 `glptt-`/OAuth `glsoat-`、PlanetScale、Brevo `xkeysib-`）。**權限保持 9 個，不新增 `.github/workflows`。**
- **裝置序號 `[清除]` 精簡按鈕（v0.1.9）：** 在 120Hz 頁面摺疊的**檢查與還原命令**區域，裝置序號 (-s) 輸入框旁新增 **`[清除]`** 按鈕。僅當輸入框有值或已儲存有效序號（`adbSerial`）時顯示（`Vrr.hasSerialToClear`）；點擊後清空輸入框、儲存值與錯誤提示，並立即把三個命令分頁、4 行狀態檢查與 Doctor 需處理/逐列命令恢復為預設 `adb ...` 格式。輸入框佔行內剩餘寬度，360dp 下按鈕不會被裁切。
- **`Vrr.sortApps` 排序鍵預先計算（v0.1.9）：** 把比較器中重複的標籤查詢、空白摺疊、小寫轉換與刷新率/安裝檢查改為每個套件只計算一次（Schwartzian transform）。與舊實作比較 40,000 例（10,000 個隨機集合 × 4 種排序）0 差異；PC JVM 上惡意輸入 `sortApps huge` 約 20ms→約 3ms（各 7 次最小值），VrrTest 120 種 ReDoS 輸入的最大值現在是 `mask keyword colon long` 約 40ms。
- **自主發掘（v0.1.9，`web_search` 1 次——僅參考原理，未複製程式碼）＋ v0.1.9 稽核：** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) 的 0.25 發佈（2026-12-27）於 2026-12-28 在應用程式版本與名稱不變的情況下，僅將發佈檔案替換為引擎 3。SmoothOS 0.1.9 基於含引擎 2 的 0.25 快照且不會自動取得上游檔案，因此在出處與授權加入提示（`s_upstream_engine_note`，6 種語言）：請單獨確認引擎編號。稽核修正了 Android 12/12L（minSdk 31）上會因 API 33 方法（`ByteArrayOutputStream.toString(Charset)`、`InputStream.transferTo/readAllBytes`、`Files.readString`）而當機的問題、`Broker.ask` 子程序洩漏，並補上 `Vrr.mask` 遺漏模式（New Relic、Grafana、SonarQube、RubyGems、Pinecone、Netlify、Azure AccountKey/Subscription-Key）。**權限仍為 9 個，未新增 `.github/workflows`。**
- **內建引擎升級到上游引擎 3 原始碼 — SmoothEngine 3（v0.2.0）：** 直接採用上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) `engine-3` 分支（2026-12-28，同樣的 GPL-3.0-or-later + `LICENSE-EXCEPTION.md`）的補幀原始碼（`motion/mplan.py`、`motion/shaders/{mid,mix,near,pick,range}.comp`、`live/java/Plan.java`、`live/engine.txt` number 3），並把引擎顯示名稱整理為 **SmoothEngine 3**。移動物體周圍的碎片和細線減少，不同運動的邊界分開混合，快速轉動時明亮的細線更不容易被抹掉（上游 PC 遊戲影片 244 對比較：假輪廓相對 0.23 減少 176 對、增加 0 對，引擎 2 為 144/26；代價：爆炸場景重疊變糊、快速火花更模糊、GPU 每幀 +0.3~0.5ms（Retroid Pocket Duo 1080p））。沒有新開關，始終生效。上游作者與授權聲明（`THIRD_PARTY.md`、`assets/legal/`、應用程式內出處與授權）原樣保留。
- **API 31 靜態檢查 · `Vrr.mask` 關鍵詞:值守衛（v0.2.0）：** 在 `tools/test.sh` 加入 `tools/api_check.py`，掃描原始碼禁用模式，並把編譯後的 `app`、`live` 類別的全部方法、欄位、類別參照與 Android `api-versions.xml` 對照（超過 API 31 或 Android 表中不存在的參照 0 個）。據此把 `live/Live.java` 中直接呼叫的 API 33 `SurfaceControl.Transaction.setPosition(SurfaceControl, float, float)` 像其他隱藏 API 一樣改為反射。`Vrr.mask` 的關鍵詞:值規則加入線性必要條件守衛（從每個 `:`/`=` 向前跳過空白與可選引號並檢查關鍵詞結尾），惡意輸入 `mask keyword colon long` 從約 31ms 降到約 2.5ms（與舊實作 27,310 例 0 差異）。
- **SmoothEngine 顯示 · 稽核修正（v0.2.0）：** 出處與授權、診斷摘要、統一狀態報告如實顯示內建引擎（SmoothEngine N，內建編號）和正在使用的引擎（`Packs.builtinNumber`、`s_credit_engine`、`s_report_engine`、診斷 `- SmoothEngine:` 行）。稽核補上 `Vrr.mask` 遺漏模式（Supabase secret key `sb_secret_`、Neon `napi_`、Databricks PAT `dapi`+32 hex、Hugging Face org `api_org_`、Grafana 舊式 `eyJrIjoi`），並修正 `ColorOs.exec` 逾時清理時遺失中斷旗標的問題。**權限維持 9 個，不加入 `.github/workflows`。**
- **SmoothEngine 3 說明（Glossary · 出處與授權，六種語言）（v0.2.1）：** 在 Glossary 新增 `smoothengine` 條目：內建引擎 3、新增的 `range.comp` 著色器、上游 PC 測量參考 GPU 每幀 +0.3~0.5ms（Retroid Pocket Duo 1080p）、爆炸場景重疊變糊/快速火花更模糊的誠實限制、OPD2515 未驗證，以及 GPL-3.0-or-later + `LICENSE-EXCEPTION.md`（署名例外）維持，寫成一行重點與一行注意。出處與授權（兩處）的引擎說明旁有 `?` 按鈕可直接開啟。`s_credit_text` 與 `s_upstream_engine_note` 也依 v0.2.1 更新。
- **安全·解析·UI/UX 稽核修正（v0.2.1）：** `Packs`/`Pack` 嚴格解析 `engine.txt`：必須恰有一行 `number N`（1~999999，拒絕符號、多餘空格、重複與非法值），啟動時不會因 NumberFormatException 當機。`live/Live.java` 把 HUD 位置與大小限制在螢幕及 1024×512 以內，只接受有限數值（`finite`/`clampInt`），並為 `FG_GUARD` 環境值加保護。`Feedback.address` 安全處理越界的日誌位置與 null（新增測試），`Vrr.mask` 新增 Grafana Cloud `glc_` 權杖模式（執行時組合測試，ReDoS 惡意輸入 129 種），修正 `Update.news()` 中過時的“engine 2”註解。**權限維持 9 個，不加入 `.github/workflows`。**
- **自主發掘（v0.2.1，`web_search` 1 次 — 僅參考原理，未複製程式碼）+ 回饋工具回歸測試：** 上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.25**（2026-12-27）記錄：由於引擎與應用程式分開更新，回饋的裝置欄改為同時填入應用程式版本與引擎編號。SmoothOS 的裝置欄早已寫入 `SmoothEngine N`；本次還在 GitHub issue 標題顯示引擎（`SmoothOS 0.2.1 (SmoothEngine 3) · 裝置`），並為 `tools/feedback/devices.py` 讀取新標記（`SmoothEngine 번호:`、`SmoothEngine N`）加入回歸測試。同一次搜尋中 engine-3 發佈說明一般版引擎 3 只經過 PC 測試，也已如實寫入說明與文件。來源：`docs/COLOROS.md`、`THIRD_PARTY.md`、發佈說明。
- **點選 GPU 一列 → SmoothEngine 3 說明 · 自主發掘 · 深度稽核（v0.2.7）：** 點選「畫質與延遲」卡片頂端的 GPU 狀態一列，會直接開啟現有 Glossary 的 SmoothEngine 3 詳情對話方塊（無障礙 `contentDescription` 隨狀態文字每秒更新、48dp 觸控區域、主題漣漪與焦點環；不新增權限，仍只讀快取）。自主發掘（`web_search` 一次，僅參考原理、未複製程式碼）：上游 CHANGELOG 0.24·PR #49 指出鐵絲網、磁磚等密集重複紋理在新的補幀方式下可能略差於以往，極小而快速的物體仍可能破碎——已加入 Glossary SmoothEngine 3 注意（`g_smoothengine_caveat`，六種語言；OPD2515 未測量）。深度稽核：① 開啟最高更新率特殊值 1 策略（peak=min=1）時 `Vrr.belowTopSetting` 誤報低於最高更新率設定；② 零下電池溫度事件的詳情被 `Vrr.eventDetail` 丟棄；③ `Live.java` watch 串流中僅含空白的行導致 HUD 執行緒結束；④ `Broker` 電池備援失敗把上一次正常溫度覆蓋為未確認（NaN）。`VrrTest` `v027()` 新增 62 項回歸（共 16,323 項）。權限維持 9 個。
- **畫質卡片 GPU 一列 · 自主發掘 · 深度稽核（v0.2.6）：** 在「畫質與延遲」卡片頂端新增**一列 GPU 狀態**——只讀 `ColorOs.gpuSnapshot()` 快取（不新增權限，主執行緒不做 EGL 呼叫），用六種語言（`s_gpu_line_in`·`s_gpu_line_out`·`s_gpu_line_unknown`）顯示裝置與上游驗證範圍（四款 Snapdragon/Adreno 裝置）是否同一廠商系列、未驗證 GPU 或未確認，並銜接「GPU 負載接近 90% 時開啟降低解析度（Reduced size）或降低遊戲畫質設定」的提示（複製報告前即可一眼看到；資料來自診斷工作執行緒填好的快取、引擎的 Vulkan GPU 行與 `Build.SOC_*`）。自主發掘（`web_search` 1 次，僅參考原理、未複製程式碼）：海外 [一加15T 165Hz 文章](https://post.smzdm.com/p/ak8orrwr/)（2026-12-20，ColorOS 17）稱用全域投票持續維持最高更新率時，亮螢幕耗電可能增加約 5~10%（且鬆手約 2.5 秒後降到 60Hz）——已把耗電注意以六種語言加入 120Hz 投票說明（`s_vote_note`）（未在 OPD2515 上實測）。深度稽核：① 修正 `Vrr.gpuScope` 把 SoC 廠商顯示為 `QTI`/`qcom` 的 Snapdragon（Adreno）裝置誤標為「範圍外」的問題（現識別為同一系列，`SM8650`/`SDM845`/`MSM8998`/`APQ`/`QCS` 型號也識別為 Qualcomm）；② `Unknown` 廠商/型號片段分別剔除（不再顯示「SoC Unknown SM8750」）；③ 只剩無法識別的型號時回答「未確認」(-1) 而非「範圍外」；④ 報告 GPU 列把 SoC 部分截掉的 96 字限制改為 112 字（`VrrTest` `v026()` 新增 163 條檢查）。權限仍為 9 個。
- **GPU 資訊一列 · 自主發掘 · 深度稽核（v0.2.5）：** 診斷摘要與統一 120Hz 報告新增 GPU/渲染器一列——優先重用引擎已傳送的 Vulkan GPU 行（`Broker.gpu`，不新增權限），沒有時做輕量 EGL `GL_RENDERER` 查詢（失敗則安靜留空），SoC 讀自 `Build.SOC_MANUFACTURER`/`SOC_MODEL`（API 31），顯示為 `Adreno (TM) 830 · SoC Qualcomm SM8750`，並與上游驗證範圍（四款 Snapdragon/Adreno 裝置：Retroid Pocket Nova、Duo、AYN Odin3、Lenovo TB324ZC）比較，用六種語言（`s_report_gpu_in`·`s_report_gpu_out`·`s_report_gpu_unknown`）說明同一廠商系列/範圍之外/未確認（並註明上游 0.25 記錄 Adreno 512·Mi Pad 4 無法使用）。自主發掘（`web_search` 1 次，只參考原理、未複製程式碼）：上游 v0.25 README 'Good to know' 提醒遊戲幾乎用滿 GPU（約 90% 且影格率不穩）時結果可能比原畫面更慢，請開啟降低解析度或降低遊戲畫質——已以六種語言加入 Glossary `smoothengine`。深度稽核：修復 `Feedback.address` 在尾部為一條無換行長列時超過 7,500 字上限的問題（按字元裁剪，`FeedbackTest` 回歸），並堵住 `Lang.told(null)` 可能崩潰的路徑（`VrrTest` 回歸）。權限維持 9 個，不新增權限。
- **在診斷與報告中顯示受保護視窗限制 · v0.2.4 稽核（v0.2.4）：** Android 12/13（API 31~33）系統不會告知禁止截圖的視窗（瀏覽器無痕模式、銀行應用），`Live.guard` 無法偵測。沿用 v0.2.3 畫質與延遲中 `s_guard_note` 的原理，**診斷摘要（一行韓文）**、**統一 120Hz 狀態報告（`StatusIn.sdk`，六種語言 `s_guard_limit`·`s_guard_support`）** 與 **120Hz Doctor 卡片**在 Android 12/13 顯示「不支援」提示，在 Android 14 以上顯示「受保護視窗來到前景時補幀會暫停並顯示原畫面」。自主發掘：上游 v0.25 README 的裝置驗證表只有四款 Snapdragon（Adreno），其他 GPU 廠商未驗證——已將此注意加入 SmoothEngine 3 術語說明（最新 issue #68 是暫不預設採用的 NPU 復原·超解析度研究）。深度稽核：修復了歷史/事件匯出時間戳超過解析上限時重新讀取會被悄悄丟棄的邊界缺陷（匯出時正規化到上限內，`VrrTest` 回歸）；重新檢查了 `Vrr`、`ColorOs`、`Broker`、`Update`、`Pack`、`Packs`、`Feedback`、`MainActivity`、`Live`、`Glossary`、`Shortcuts`、`SmoothOsTileService`。同時修正了 `CHANGELOG.md` 中 v0.2.3 的 API 參照數筆誤（10,148→10,149）。
- **遮蓋冪等性 · 工具稽核（v0.2.3）：** 對 `Vrr.mask` 的結果再次遮蓋，結果完全相同——修正了對 `{"api_key": [masked], "secret": ...}` 再次遮蓋時逗號消失的非冪等缺陷。已遮蓋的值（`[masked]`、`[token]`、`[email]` 等）以完整值識別，規則重複執行至不動點，以涵蓋因遮蓋相鄰內容而新出現的邊界（`x@y.com123-45-67890`、`aa:bb:cc:dd:ee:ff123-45-67890`），保持線性效能（`VrrTest` 隨機與邊界模糊測試 9,000 例、開發中 38 萬例 0 差異）。`tools/feedback/devices.py` 現在能無例外處理 5,000 位數字（避免 `ValueError`）、超過 128 KiB 的 CSV 欄位、損壞的編碼、NUL 位元組和缺少標記的 README；`tools/api_check.py` 安全處理平台排序（`android-9` 與 `android-35`）、非數字的 API `since` 和損壞的 `api-versions.xml`，並新增 `tools/api_check_test.py` 邊界測試。
- **其他稽核修正·自主發掘（v0.2.3）：** `MainActivity` 修正了引擎傳來的 null 文字（`notes`）造成應用程式當機的路徑；上游 Engine 2 說明 Android 12/13 無法偵測禁止截圖的視窗，現以六種語言注意文（`s_guard_note`）加入畫質與延遲設定（`web_search` 1 次，僅參考原理，未複製程式碼）。再次全量檢查了 `Vrr`、`ColorOs`、`Broker`、`Update`、`Pack`、`Packs`、`Feedback`、`MainActivity`、`Live`；**權限維持 9 個，不加入 `.github/workflows`**，維持純 `#FFFFFF`/`#000000` 背景、摺疊設定與字級上限。
- **回饋·引擎套件安全稽核（v0.2.2）：** `Vrr.mask` 現在涵蓋整條回饋路徑：問卷位址的裝置欄（`entry.484374718`）與 GitHub issue 標題先前未遮蓋，已在 `Feedback.address` 與 issue 連結中遮蓋（報告正文在源頭遮蓋一次，不再重複遮蓋），引擎更換被拒或失敗的原因也寫入診斷摘要。引擎套件新增 **ZIP 項目數上限（64）**（壓縮炸彈），簽章前讀取的 `maker.txt` 掃描也在同一上限停止，已儲存的引擎檔案只依上限讀取（`Pack.read(File, max)`）。引擎更換失敗時立即刪除暫存檔（`engine-new.dll`），下次啟動也清理殘留。並修正了**引擎下載的重新導向缺陷**：`Packs.fetch` 使用不跟隨重新導向的 `Update.open`，GitHub 發佈資源的 302 回應總是失敗，現改用 `Update.follow`（僅允許的主機）；發佈頁列出 `.sha256` 資產但位址無法讀取時不再靜默跳過校驗和，失敗或中止的下載會清理 `.part`/`.dl` 暫存檔。`FeedbackTest`、`PackTest` 新增回歸測試。
- **其他稽核修正·自主發掘（v0.2.2）：** `live/Live.java` 把監視列的速率文字（`rateIn`/`rateOut`）截為 12 個字元（`clipWatch`）。診斷摘要新增引擎問題原因（`Packs.problem`）——參考上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.25** 把更新失敗原因留在畫面與診斷紀錄的做法（`web_search` 1 次，含 2026-12-28 engine-3 Pre-release `6f69420`；僅參考原理，未複製程式碼）。再次全量檢查了 `Vrr`、`ColorOs`、`Broker`、`MainActivity`、`Glossary`、`Shortcuts`、`SmoothOsTileService`、`Live`；**權限維持 9 個，不加入 `.github/workflows`**，維持純 `#FFFFFF`/`#000000` 背景、摺疊設定與字級上限。
- **狀態變化偵測 · 最近檢查變化紀錄（v0.0.9）：** 每次 `120Hz Doctor`·診斷完成後，在本機儲存主要快照（`boot_id`/開機時間、`TouchIdle mEnable`、`mount --bind`、`force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、實際啟用模式），**最多 16 筆**（`SharedPreferences`，不新增權限）。與上一筆紀錄相比出現鬆動或變更（`mEnable false → true`、mount 解除、`floor 60 → 0`、`peak 120 → 60`、啟用模式下降、偵測到重新開機）時，在 **120Hz 頁面最上方顯示如實的變更警告徽章**；可摺疊的 **最近檢查變化紀錄** 卡片依最新順序列出紀錄，並提供 **`[清空紀錄 (N 筆)]`**（不透明 `Ui.dialog` 顯示將刪除的數量）。相同狀態重複出現時只更新時間而不新增列；損壞的 JSON、異常欄位與 8KB 邊界截斷只保留完整項目安全復原（不會造成應用程式崩潰）。
- **免 root（原廠）實戰檢查 3 項（v0.0.9）：** Doctor 卡片下方的摺疊說明用 6 種語言列出 ① 系統顯示設定（螢幕更新率「高」/「自動」——「標準/60Hz」下投票也不生效）② 在遊戲助手中登錄遊戲 ③ 全域 120Hz 投票與依應用程式指定的互斥（Doctor 第 6 列衝突提示）。依海外裝置與應用程式報告整理，應用如實說明未在 OPD2515 上全部確認。
- **自主發現（v0.0.9，`web_search` 1 次——僅參考原理，未複製程式碼）：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 的 CHANGELOG 0.23.5·0.24 記錄：OPD2515（Android 17）加入阻止低更新率請求的設定後回到 120Hz；30 秒內下降 6 次就退避 1~8 分鐘，因為「頻繁上下波動比停在 60Hz 更難看」。已反映：在自動重投摺疊中加入 6 種語言注意（`s_autorevote_caution`：頻繁切回可能比停在 60Hz 更顯抖動，限制每 10 分鐘 8 次並設冷卻——仍持續下降請加長冷卻）。來源記錄在 `docs/COLOROS.md`、`THIRD_PARTY.md` 與發行說明。
- **v0.0.9 安全·解析·UI/UX 深入稽核：** JSON 解析器更嚴格（拒絕原始控制字元、`1e999` 等非有限數、尾隨垃圾、重複鍵、孤立代理對、含全形數字的 `\uXXXX`；正確解析 emoji·韓文代理對；重複鍵錯誤訊息限長），更新檢查也改用此解析器而非 `org.json`。`Vrr.clip` 不再留下孤立高代理半字；`Vrr.mask` 新增 Slack `xapp`/`xoxe`、Discord·Telegram 機器人權杖、SendGrid、Hugging Face、Twilio、bcrypt 雜湊、韓國住民登錄號、市話、無連字號手機號碼與分組卡號。修正 `ColorOs.time` 超出 `Instant` 範圍的崩潰、`intOr` 把 `NaN` 讀成 0、`refreshDoctor` 根狀態快照、檢查歷史以鎖定下的唯讀清單發布、`Broker.set` 遊戲清單僅保留合法套件名（≤256）、`Update.check` 例外時 `checking` 不再卡死、sha256/`Pack` 十六進位用 `Locale.ROOT`、`MainActivity` 切換語言時重建命令文字·清空過期結果·`Starter.LAST` 缺失時索引安全。**權限仍為 9 個（未新增），未新增 `.github/workflows`。**
- **最高刷新率特殊值 1 策略（v0.0.2，預設關閉）：** 使用 `peak_refresh_rate=1`、`min_refresh_rate=1`（部分 ColorOS 16/17 機型視其為最高刷新率特殊值，Kangmori/Hz120Switch）。開啟前備份原值，開啟後讀取實際啟用模式，關閉時只還原這兩個原值。應用程式會註明 ColorOS 17 的 `SettingsObserver` 可能將其改回 `120.00001`/`0`。
- **自動重投：** 螢幕開啟且正在補幀時，目前刷新率低於面板最大值 75% 會在冷卻後重投。冷卻 10/20/60/120 秒；電量低於 15%（充電除外）或 10 分鐘內超過 8 次即停止。偵測與投票在 `Broker`（adb shell 權限）中執行，應用程式在背景也有效。
- **刷新率設定：**
  - `force_pad_floor_fps`（global）：`0` = ColorOS 預設（閒置 50Hz），`60` = 閒置下限 60Hz。**此鍵最多只能把閒置刷新率提高到 60Hz，不能用來維持 120Hz。**
  - `peak_refresh_rate`、`min_refresh_rate`、`user_refresh_rate`（system）：0~165（0 = 解除）。據海外回報，ColorOS 17 可能把 `peak_refresh_rate` 改回 120.00001，並在 `min_refresh_rate` 超過 60 時重設為 0；應用程式會提示此限制。
  - `oplus_customize_screen_refresh_rate`（secure）：0 自動 · 1 90 · 2 60 · 3 120（最高 7）。
  - 第一次套用會保存原廠值，可用**還原原值**寫回。
- **遊戲助手白名單：** 社群回報把遊戲加入 ColorOS 遊戲助手（`com.oplus.games`）並把遊戲專屬刷新率/效能模式調到最高有幫助；未經官方文件或 OPD2515 實機驗證。應用程式可直接開啟遊戲助手。

---

## 功能一覽

- **六種語言：** 한국어、English、简体中文、繁體中文、日本語、ไทย（SmoothOS/ColorOS 新增介面全部六語，可在設定中選擇；原版介面為韓語/英語）。
- **純單色黑/白主題：** 淺色 `#FFFFFF`、深色 `#000000`、跟隨系統；無漸層、無裝飾球。
- **摺疊式設定：** 首頁 / 120Hz / 畫質 / 實驗 / 連接 / 關於 的長分組可摺疊。
- **應用程式內更新：** 查詢 `WaraGe/SmoothOS` GitHub Releases API、下載進度、最多 3 次重試、保留舊 APK（`.prev`）、驗證 `.sha256`、啟動彈窗開/關。
- **診斷摘要與日誌複製：** 模式（免 root/root）、`dumpsys oplus_vrr_service` 關鍵行（TouchIdle switch、mEnable、mTimeOut、mLowestRate、ConfigSource）、`oplus_vrr_config.json` 鍵與值、掛載狀態、五項刷新率設定、自動重投統計、版本與裝置資訊。序號、MAC、IP、Wi-Fi 名稱、電子郵件、權杖、長十六進位與 IMEI 類數字會自動遮蓋。
- **設定備份/還原 JSON：** 主題、語言、更新彈窗、自動重投、冷卻、刷新率設定值。嚴格驗證 schema、應用程式/套件、欄位型別與範圍、控制字元、未知欄位、重複鍵與長度（64KB），任何錯誤整份拒絕。
- **v0.0.2 安全、解析與 UX 稽核修正：** 診斷遮蓋新增 PEM 私鑰、lowerCamelCase/`snake_case` 金鑰、Bearer/Basic、Cookie/Set-Cookie、引號內的秘密值；備份 JSON 拒絕負數、溢位、C0/C1 控制字元與代理字元並在匯出時轉義；更新標籤拒絕 `v`、`vv`、非字串、`1e999` 與超長數字，版本比較不會溢位，只允許 GitHub https 位址；360dp 窄螢幕按鈕改為縱向排列以免被截斷。
- **v0.0.3 安全、解析與 UX 稽核：** 系統字型縮放上限（正文/對話方塊 1.25×，按鈕/晶片/輸入 1.2×），所有對話方塊改為純 `#FFFFFF`/`#000000` 不透明背景、限高、可捲動正文、底部按鈕固定。遮蓋範圍擴大（`X-API-Key`、`MY_SECRET_KEY`、`Authorization` 標頭、JWT、`github_pat_` 等），dumpsys 解析器加強 Unicode 空白/部分比對/代理字元處理，修正 `parseActiveMode`/`serviceResult`/`parseDisplayDumpsys`/`News` 邊界值，備份 JSON 轉義 U+2028/U+2029。
- **v0.0.4 安全、解析與 UI/UX 稽核：** **ReDoS 全面檢查** — 以 42 種 100~200KB 敵意輸入固定回歸測試，確認 `Vrr.mask`、`parseDumpsys`、`parseDisplayDumpsys`、`parseActiveMode`、`serviceResult`、`patch`/`parseBackup`、`News`、`Lang` 皆為線性時間（各 2 秒內、總計 10 秒內）。稽核中發現並修正 **2 個真實缺陷**：① `Vrr.mask` 的引號秘密值正則在未閉合的 `password="...` 上堆疊溢位 → 改為佔有式/非回溯寫法；② `Vrr.serviceResult` 在大量 `Result: Parcel(` 前綴時呈二次時間 → 改為 `indexOf` 線性解析。**更新安全：** 關閉 HttpURLConnection 自動重新導向，所有重新導向皆依 GitHub 主機 allowlist（`downloadUrl`，最多 4 跳）檢查；清理 `.part`/`.dl`/舊版本 `.prev`/`.apk` 殘留；接收器對偏好設定與 `EXTRA_INTENT` 做空值防護。**UI：** 清理停用按鈕標籤與 `Ui.Frames` 中殘留的青灰，按壓漣漪跟隨主題（#FFFFFF 上為黑色），並複查 `Ui.dialog`/`Ui.fold`/`SmoothOsTileService`/`attachBaseContext` 的 1.25×/1.2× 上限與按鈕換行。
- **備份 JSON v0.0.4：** 新增可選欄位 `appRates`（套件 allowlist、僅 rateId 1/2/3/4/7、禁止解除 0、最多 128 個、拒絕重複鍵、排序後的決定性輸出）。沒有此欄位的舊備份仍以空清單正常還原。
- **三種命令頁：** Windows CMD（`findstr`，引號安全）、PowerShell、Shell，一鍵複製。
- **出處與授權：** 應用程式內可讀 GPL-3.0、署名例外與第三方軟體全文。
- **圖示：** 純黑底 + 三層補幀動態符號（adaptive `#000000` + foreground + legacy/round mipmap）。

---

## 安裝與使用

1. 從 [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) 下載 `SmoothOS-0.2.7.apk` 安裝（Android 12+，arm64）。套件名稱與原版不同，可並存安裝。
2. 要使用補幀，在應用程式的**連接**頁面於本機註冊（Wi-Fi + 無線偵錯）或用同一裝置的 adb 連線，方式同原版 v0.25。
3. 在 **120Hz** 頁面：
   - 查看模式徽章（臨時 root / 免 root）、TouchIdle、掛載狀態與目前刷新率。
   - 臨時 root 時開啟 **關閉 TouchIdle — 臨時 root(su)**，先看鍵檢查，再按套用/還原。
   - 免 root 時在**刷新率防護**中使用 120Hz 投票、自動重投與設定值。
   - 免 root 時，在「依應用程式指定刷新率（免 root）」摺疊中為已選遊戲或輸入的套件名稱指定 120Hz/144Hz/90Hz/預設（解除），並在上方「實際啟用模式」確認實際效果。
   - 按 120Hz 頁最上方的 **重新套用已儲存的應用預設（N 個）** 按鈕，可在重開機後一鍵重送所有已儲存的依應用程式刷新率。
   - 下方摺疊包含遊戲助手說明、診斷、三種命令、備份/還原、主題/語言/更新、出處。

---

## 從原始碼建置

需要：JDK 17、Android SDK（`platforms/android-35`、`build-tools/35.0.0`）、Android NDK `r27c`、glslang `16.7`、Python 3（`numpy`、`Pillow`）、C++ 編譯器。

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <keystore.jks> <password.txt>
bash tools/test.sh
```

- 簽署金鑰與密碼請放在儲存庫外；本儲存庫不含金鑰。
- `app/build.py` 以 `aapt2 link --java gen` 產生 `R.java`（圖示資源），執行應用程式測試（`NewsTest`、`VrrTest` 等）並產生 `out/app/fgcontrol.apk`。
- 測試：原版 `tools/test.sh` + 新增 `app/test/VrrTest.java`（JSON 修補、鍵檢查、dumpsys 解析、設定值驗證、命令注入防禦、備份 schema、自動重投規則、遮蓋、六語）。

---

## 誠實的限制

- **尚未實機驗證：** TouchIdle 解鎖、軟重啟後保持、`service call oplusscreenmode` 的 shell 權限、`settings put` 生效、自動重投效果、遊戲助手繞道均未在 OPD2515 實測。
- **v0.0.2 未驗證：** 依應用程式刷新率（交易 12）的 shell 權限與實際效果、`cmd display get-active-mode 0` 的 shell 輸出、`peak/min_refresh_rate=1` 策略的效果、`service call` 回傳值的解讀均未在 OPD2515 上確認。
- **v0.0.3 未驗證：** 快捷設定磁貼行為與標籤、支援刷新率偵測、`dumpsys display` 過濾輸出、全域投票與依應用程式設定的互斥、字型縮放上限與新對話方塊渲染均未在 OPD2515 上確認。磁貼只記住本應用程式上次傳送的投票（自動重投與重開機後狀態不顯示）。
- **v0.0.4 未驗證：** 預設一鍵重新套用與逐應用程式成功/拒絕摘要、`dumpsys SurfaceFlinger --timestats` 的 `displayRefreshRate` 輸出格式、更新重新導向 allowlist、42 項 ReDoS 回歸測試均未在 OPD2515 實機確認。
- **v0.0.5 未驗證：** 實際顯示 FPS 測量介面（[開始測量]→[查看結果]→[停止測量]）與 timestats `-enable`/`-disable` 輸出、桌面捷徑、重開機後橫幅（`boot_id` 比較）以及新的 `fpsVerdict` 判定均未在 OPD2515 實機確認。
- **v0.0.6 未驗證：** 120Hz Doctor 卡的七項分類、`先做的事`指南、篩選與遮蓋複製，清單搜尋與全部清除預設，ADFR（`adfr`）提示均未在 OPD2515 實機確認。
- **v0.0.7 未驗證：** `?` 術語按鈕與可摺疊術語卡在 360dp/平板橫向的版面，`[複製目前狀態檢查 4 行]`·`[僅複製需處理的 Doctor 命令]`的剪貼簿內容與 PowerShell/CMD 實際執行，`PRIORITY_MEMC` 讓位與 140 級強鎖提示均未在 OPD2515/PC 上確認。優先順序表與「鎖定成功仍為 60Hz」是海外報告。
- **v0.0.8 未驗證：** 備份還原 Diff 預覽對話框在 360dp/平板橫向的換行、上次檢查時間顯示與 24 小時判斷、What's New 徽章版面與 TalkBack 關閉後焦點轉移、低於最高值的 peak/min 提示均未在 OPD2515 上確認。低於最高檔固定的限制與 165Hz 閒置 33Hz 為海外裝置/應用程式報告。
- **v0.1.0 未驗證：** 自動重投退避（1→2→4→8 分鐘·穩定 60 秒清除·時鐘回撥處理）的真機效果、一鍵 120Hz 狀態報告、退避狀態列與重設按鈕在 360dp/平板橫向的換行與 TalkBack、`lastRevoteHz` 顯示均未在 OPD2515 真機上確認。退避只在補幀輔助程式（Broker）執行期間生效；重新開啟應用程式或停止補幀會重設狀態。
- **v0.1.1 未驗證：** Doctor 列點按對話方塊（判定·依據·術語·複製命令）在 360dp/平板橫向的版面與 TalkBack、[分享報告] 的 Android 分享面板行為與目標應用程式、啟用模式注意點顯示、新增兩個術語均未在 OPD2515 實機確認。
- **v0.1.2 未驗證：** 應用程式篩選晶片 3 個（全部/已指定/未指定·數量）、`（未安裝）` 標記、0 筆時的說明與重設按鈕、Doctor 摘要徽章與點按切換篩選在 360dp/平板橫向的版面與 TalkBack、電池溫度（`ACTION_BATTERY_CHANGED` 黏性廣播）讀取與 40°C 發熱保護注意顯示均未在 OPD2515 實機確認。讀不到溫度時不顯示發熱注意；該注意只看電池溫度（不使用熱策略 API，不新增權限）。`（未安裝）` 僅在找不到名稱時顯示，預設不會自動刪除。
- **v0.1.3 未驗證：** [清理未安裝預設（N 個）] 按鈕與確認對話方塊（最多 20 個 + 另有 N 個）及刪除操作、120Hz 頁面狀態摘要的 `電池 XX.X°C` 行與 40°C 發熱注意文、診斷摘要與統一報告中的電池行尚未在 OPD2515 實機驗證。讀取失敗顯示 `未確認`，40°C 閾值為保守提示。未安裝僅按 NameNotFoundException 判斷，不會更動已安裝應用程式的預設、全域投票和設定。
- **v0.1.4 未驗證：** [過熱時暫停自動重投] 開關、120Hz 頁面狀態列、Doctor 第 4 列文字、診斷摘要、統一報告與還原 Diff 在 360dp / 平板橫向下的換行與 TalkBack，以及 sysfs `/sys/class/power_supply/battery/temp` 的 adb shell 讀取權限和 40°C 以上實際暫停、38°C 以下恢復行為尚未在 OPD2515 實機驗證。40.0/38.0°C 為保守提示，讀不到溫度時不會暫停。應用顯示 Broker `STATUS.thermalPaused`（未連線時按應用電池讀取計算）。 v0.1.5：`dumpsys battery` 備援輸出格式（`temperature: NNN`）與 asks 執行緒非同步讀取、電池列·診斷摘要·統一報告·Doctor 第 4 列的讀取來源顯示和 360dp·平板橫向換行與 TalkBack、術語說明中的優先順序參考表對話方塊高度與換行未在 OPD2515 實機驗證。sysfs 與 dumpsys 都失敗時電池溫度維持未確認，不觸發發熱暫停。
- **v0.1.6 未驗證：** 事件時間軸（最多 12 筆·相同狀態不重複）、三個排序晶片、重新啟動橫幅說明在 360dp / 平板橫向的版面與 TalkBack，以及真機上是否正確記錄投票·自動重投·發熱暫停進入/恢復·啟用模式變化，仍需 OPD2515 實機確認。時間軸只記錄應用程式開啟或診斷執行時觀察到的轉換；相同狀態連續出現時只更新時間，超過 12 筆會丟棄最舊的。開機後重試提示來自海外 ColorOS 17 移植的觀察。
- **v0.1.7 未驗證：** [清空事件（N 筆）] 按鈕與確認方塊在 360dp / 平板橫向的版面與 TalkBack，以及真機上實際清空（保留檢查紀錄、預設與設定）仍需 OPD2515 實機確認。`News.read` 最佳化僅以 35,438 個案例輸出等價比較與 JVM 計時為依據；新遮蓋規則（Teams Webhook、Square、Sentry、GitLab 部署權杖、Airtable PAT）尚未在真實裝置診斷文字上確認誤報或漏報。多裝置 `-s <序號>` 提示來自文件觀察。
- **v0.1.8 未驗證：** 序號輸入框、錯誤提示與帶 `-s` 的命令在 360dp / 平板橫向的版面與 TalkBack，以及在 PC 上從多台裝置選擇目標並執行複製的命令仍需 OPD2515 / PC 確認。序號 allowlist、`withAdbSerial`、41,771 例 `maskBizNumbers` 等價比較與 6ms 計時皆為 PC JVM 結果，裝置 ART 效能未單獨測量。新遮蓋規則與 `overridePeakRefreshRateIfNeed` 提示基於合成輸入與文件觀察。
- **v0.2.0 未驗證：** SmoothEngine 3（上游引擎 3 著色器與計畫）的實際畫質與 GPU 時間（上游 PC 測量每幀 +0.3~0.5ms）未在 OPD2515 上測量。`Vrr.mask` 守衛 27,310 例同等情况與約 31ms→約 2.5ms 是 PC JVM 結果，裝置 ART 速度未單獨測量。API 31 靜態檢查基於 android-35 `api-versions.xml` 對照編譯類別參照，未在 Android 12/12L 實機或模擬器執行。新遮蓋模式與 SmoothEngine 顯示基於合成輸入與 JVM 檢查。
- **v0.2.7 未驗證：** GPU 一列點擊 → SmoothEngine 3 說明對話方塊的實際顯示、48dp 觸控區域、漣漪/焦點環、TalkBack（`contentDescription`）及六種語言文案，基於 PC JVM 測試、編譯與 API 31 靜態檢查，未在 OPD2515 實機確認。鐵絲網/磁磚重複紋理注意來自上游 CHANGELOG 0.24·PR #49（Retroid Pocket Duo，160px 重複紋理試驗），四項深度稽核修正（`Vrr.belowTopSetting`、`Vrr.eventDetail`、`Live` watch 空行、`Broker` 電池備援）也僅基於 JVM 測試與程式碼檢查。
- **v0.2.6 未驗證：** 「畫質與延遲」卡片 GPU 一列的實際顯示（啟動時只有 SoC，隨後由診斷執行緒的 EGL 查詢和引擎 Vulkan 行更新）、360dp/平板橫向換行與 TalkBack、六種語言文案，以及 `s_vote_note` 耗電注意文案均基於 PC JVM 測試、編譯與 API 31 靜態檢查，未在 OPD2515 實機確認。`QTI`/`qcom`/Unknown SoC 判定修正與報告 112 字限制同為 JVM 測試結果。
- **v0.2.5 未驗證：** 新 GPU 一列背後的實際 Vulkan 引擎行、EGL `GL_RENDERER` 查詢與 `Build.SOC_*` 值，以及 360dp/平板橫向換行、TalkBack 與六種語言顯示，均基於 PC JVM 測試、編譯與 API 31 靜態檢查，尚未在 OPD2515 實機確認。`Feedback.address` 按字元裁剪與 `Lang.told(null)` 防護也僅經 JVM 測試。
- **v0.2.4 未驗證：** 新的一行受保護視窗提示（診斷摘要、統一報告、120Hz Doctor 卡片）在 360dp/平板橫向的換行與 TalkBack、在 Android 12/13 與 14+ 上的實際顯示、以及歷史/事件時間戳邊界正規化，基於 PC JVM 測試、編譯與 API 31 靜態檢查，尚未在 OPD2515 實機確認。
- **v0.2.3 未驗證：** 不動點遮蓋的實際診斷輸出、新 `s_guard_note` 注意文在畫質與延遲設定中的 360dp/平板橫向版面與 TalkBack、引擎 null 文字防護均基於 JVM 測試與編譯；未在 OPD2515 實機確認。一般版 SmoothEngine 3 與 OPD2515 實機驗證仍未完成。
- **v0.2.2 未驗證：** 裝置欄與 issue 標題遮蓋及 `Feedback.address`/`form` 改動、引擎套件項目上限（64）、`Pack.read(File)`、`engine-new.dll` 清理、引擎下載重新導向與校驗和路徑、診斷中的引擎問題列均基於 JVM 測試與編譯；未在 OPD2515 實機確認實際下載與顯示。一般版 SmoothEngine 3 與 OPD2515 實機驗證仍未完成。
- **v0.2.1 未驗證：** 新增 Glossary `smoothengine` 條目與出處 `?` 按鈕版面（360dp/平板橫向換行、TalkBack）、HUD 尺寸限制與 `FG_GUARD` 保護在實際補幀疊加層中的表現、engine.txt 嚴格解析錯誤路徑未在 OPD2515 實機確認。稽核修正基於 JVM 測試與編譯；一般版引擎 3 的畫質與 GPU 時間（每幀 +0.3~0.5ms 為上游 PC 測量）仍未在 OPD2515 測量。
- **v0.1.9 未驗證：** 序號 `[清除]` 按鈕與單行版面在 360dp / 平板橫向的換行與 TalkBack，以及實際點擊行為尚未在 OPD2515 真機確認。`sortApps` 40,000 例等價性與約 20ms→約 3ms 是 PC JVM 結果，未單獨測量裝置 ART 速度。API 33 相容性修正依據程式碼、編譯與類別方法參照檢查，未在 Android 12/12L 真機或模擬器上執行。新遮罩模式與上游引擎 3 提示依據合成輸入與 Releases 頁面觀察。
- **v0.0.9 未驗證：** 變更警告徽章、最近檢查變化紀錄卡片、清空紀錄確認框在 360dp/平板橫向的換行與 TalkBack，免 root 檢查 3 項與自動重投注意顯示，以及 8KB 邊界復原均未在 OPD2515 實機上確認。快照僅在應用完成診斷時記錄，免 root 或 dumpsys 失敗時 `mount`/`TouchIdle` 為未知並跳過比較。
- **免 root：** 無法關閉 TouchIdle JSON 本身；`force_pad_floor_fps` 最多把閒置下限提到 60Hz；ColorOS 17 可能覆寫 `peak_refresh_rate` / `min_refresh_rate`。
- **臨時 root：** 完整重開機會解除 bind-mount 回到原廠；軟重啟期間螢幕可能黑 10~20 秒；缺少任一鍵會拒絕套用。
- **更新：** 未認證呼叫 GitHub API 在限流時可能回傳 403（應用程式會說明並重試）。
- **PC 安裝器：** 本版本僅提供 APK，不含原版的 Windows 安裝工具。

---

## 出處與授權

- **原版：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25**（2026-12-28 引擎 3，`engine-3` 分支）及原始碼。
- **授權：** **GPL-3.0-or-later**（[LICENSE](LICENSE)）+ **署名例外**（[LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)）；第三方軟體見 [THIRD_PARTY.md](THIRD_PARTY.md)。無任何擔保。
- **SmoothOS 修改：** 套件名稱 `local.fg.control` → `dev.warage.smoothos`；應用程式名 SmoothOS；0.1.4（versionCode 14）；新啟動圖示；ColorOS 17 TouchIdle 解鎖（鍵檢查、非破壞副本修補、`nsenter -t 1 -m mount --bind`、軟重啟、一鍵 `umount` 還原、診斷）；免 root 刷新率防護（120Hz 投票、帶冷卻/電量/次數的自動重投、五項設定讀寫還原、遊戲助手說明）；六語介面；純黑白主題；摺疊設定；WaraGe/SmoothOS 自動更新；診斷遮蓋；設定備份/還原 JSON；CMD/PowerShell/Shell 命令助手。
  - v0.0.2：免 root 依應用程式刷新率（`oplusscreenmode` 12）、實際啟用模式驗證（`cmd display get-active-mode 0`）、`service call` 回傳值解讀、最高刷新率特殊值 1 策略、360dp 按鈕縱向排列、遮蓋/備份 JSON/更新標籤稽核修正。
  - v0.0.3：快捷設定 120Hz 投票磁貼（`SmoothOsTileService`）、自動偵測支援刷新率並停用不支援的晶片、`dumpsys display` 診斷、字型縮放上限與純色對話方塊稽核、遮蓋與解析強化。
  - v0.0.4：依應用程式刷新率預設持久儲存與 120Hz 頁頂端一鍵重新套用（逐應用程式成功/拒絕摘要、全域投票警告），備份 JSON 新增可選 `appRates` 欄位（最多 128 個驗證），SurfaceFlinger timestats 實際顯示刷新率診斷與三個命令頁補強，更新檢查 5 秒重試·失敗原因診斷·重新導向 allowlist·暫存檔清理，ReDoS 線性化（引號秘密值正則、serviceResult）與回歸測試，純黑白調色盤整理。
  - v0.0.5：120Hz 頁實際顯示 FPS 測量介面（timestats 開始·查看結果·停止，投票·啟用模式·實際顯示 FPS 三方對照與判定）、三個桌面捷徑、不新增權限而以 `boot_id` 比較顯示的重開機後預設橫幅（預設關閉），`exec`/`Broker.shell`/`ask` 流·逾時·stderr·忙碌鎖稽核修正，timestats 小數邊界、JSON 1MB 上限、`force_pad_floor_fps` 匯出正規化、`Update.follow` 斷線洩漏修正。
  - v0.0.6：120Hz Doctor 一鍵狀態檢查卡（7 項號誌燈·先做的一行·全部/需處理篩選·遮蓋複製）、應用預設清單搜尋與全部清除、ADFR 顯示，以及時鐘回退·代理項·遮蓋遺漏·診斷鎖·broker 洩漏等稽核修正。
  - v0.0.7：易懂術語說明（? 按鈕·6 種語言·一行重點+注意）、Doctor 需處理項與 4 行狀態檢查的自訂 ADB 腳本（僅複製·免 root/su 分區·allowlist 驗證）、PRIORITY_MEMC 優先順序提示，以及遮蓋·鎖·UI 稽核修正。
  - v0.0.8：備份還原 Diff 預覽·上次檢查時間·24 小時建議重新檢查·一次性 What's New 徽章、低於最高檔設定鍵提示，以及 1MiB·versionCode 驗證與遮蓋·broker·時間戳稽核修正。
  - v0.1.0: 自動重投指數退避（1→2→4→8 分鐘·穩定 60 秒/手動投票/重設時清除·時鐘回撥安全）、一鍵 120Hz 狀態報告、重投後更新率診斷記錄（自主發現）、遮蓋·測試權杖·UI 稽核修正。
  - v0.1.1：Doctor 逐列一鍵詳情/處理對話方塊（判定·依據·術語·僅複製命令）、分享報告（ACTION_SEND·遮蓋·不新增權限）、新增兩個術語（補幀助手/臨時 root·啟用模式）、啟用模式注意點（自主發現）、稽核修正。
  - v0.1.2：依應用程式預設篩選晶片（全部/已指定/未指定·數量·未安裝標記）、0 筆原因說明與重設、Doctor 摘要徽章與篩選數量連動、電池 40°C 發熱保護注意（自主發掘）、稽核修正（首次建置 Doctor 篩選崩潰·NaN·歷史競態·60Hz 最大值·校驗碼·單調時鐘·遮蓋）。
  - v0.1.3：僅批次清理未安裝應用程式預設（確認清單、最多 20 個 + 另有 N 個，保留已安裝預設、全域投票和設定）、120Hz 頁面/診斷/統一報告的電池 XX.X°C 一行與 40°C 發熱保護注意（自主發掘）、稽核修正（保留 emoji 代理對、擴大遮蓋、磁貼競爭、捷徑回傳值、顯示狀態部分更新、匯入淨化、Error 時 busy 卡住、Broker 可見性）。
  - v0.1.4：過熱時自動重投暫停開關（預設關閉、40.0/38.0°C 遲滯、手動投票始終可用、溫度未確認時不暫停）、Broker 讀取 sysfs 電池溫度並在 STATUS 回傳 thermalPaused、120Hz 頁面/Doctor 第 4 列/診斷/統一報告/備份 JSON·Diff 反映、稽核修正（Broker tell 卡住·appops 洩漏、act/reread/applyBackup 卡住、Slack Webhook·GitLab Runner 權杖·X Bearer 遮蓋、JSON 前導 0）。
  - v0.1.5：Broker 的 dumpsys battery 電池溫度備援（Vrr.parseDumpsysBatteryTemp）與讀取來源（sysfs/dumpsys/broadcast）顯示、ColorOS 刷新率優先順序參考表（術語說明·Doctor 第 4 列，六種語言）、OTA 注意（自主發掘）、稽核修正（parseActiveMode 備援鍵詞邊界，遮蓋遺漏 GOCSPX-·Shopify·Figma·Postman·Vault hvs.·age 金鑰）。
  - v0.1.6：最近狀態轉換事件時間軸（本機最多 12 筆·相同狀態不重複·診斷卡片/報告/診斷摘要·Vrr.mask）、依應用程式預設排序晶片（名稱/刷新率/未安裝置底，Vrr.sortApps）、開機後重試提示（自主發掘）、Vrr.mask 必要條件守衛最佳化（最壞惡意輸入約 310ms→數十 ms，ReDoS 7.6s→1.3s）、稽核修正（exportBackup 主題·語言驗證，parseHistory/parseEvents schema 拒絕，Broker 電池備援世代競態）。
  - v0.1.7：最近狀態轉換事件 [清空事件（N 筆）]（顯示數量的不透明確認方塊，僅刪除 eventTimeline）、無正規表示式的線性 `News.read` 解析（2 萬行惡意輸入約 80ms→數 ms，35,438 個案例 0 差異）、Vrr.mask 新增（Square/Sentry/GitLab 部署權杖/Airtable PAT/Teams Webhook）、稽核修正（clipCodePoints 孤立代理項、事件基準 EV_LOCK、MainActivity 執行緒啟動防護）、多裝置 adb `-s <序號>` 提示（自主發掘）。
  - v0.1.8：檢查與還原命令摺疊區可選裝置序號 (-s) 輸入框（嚴格 allowlist，自動套用於三個分頁、狀態檢查、Doctor 需處理命令與逐列命令；無效值只顯示錯誤；Vrr.cleanSerial/withAdbSerial）、Vrr.mask 商業登記號線性掃描與字元存在/連續長度/電話形狀守衛（惡意輸入約 55ms→約 6~15ms，與舊實作 41,771 例 0 差異）、自主發掘（dsk66625 overridePeakRefreshRateIfNeed 提示）、稽核修正（looksLikeInjection 多換行、clip/clipCodePoints 孤立低代理項、Broker 執行緒啟動防護、ColorOs.clearPresets 空值防護、Vrr.mask glptt-/glsoat-·PlanetScale·Brevo xkeysib-）。
  - v0.2.7：點選畫質與延遲卡片 GPU 一列 → SmoothEngine 3 說明（Glossary `smoothengine`，48dp 觸控、漣漪、焦點環、`contentDescription` 更新），自主發掘（上游 CHANGELOG 0.24·PR #49：鐵絲網/磁磚密集重複紋理與極小而快速物體注意加入 `g_smoothengine_caveat` 六種語言），深度稽核（`Vrr.belowTopSetting` peak=min=1 誤報、`Vrr.eventDetail` 零下溫度、`Live` watch 空行 AIOOBE、`Broker` 電池備援 NaN 覆蓋），`VrrTest` v027 回歸，16,323 項檢查。
  - v0.2.6：「畫質與延遲」卡片 GPU 狀態一列（只讀快取、主執行緒無 EGL；上游驗證範圍同一系列/未驗證/未確認 + GPU 90% 負載時 Reduced size 提示，六種語言 s_gpu_line_in·s_gpu_line_out·s_gpu_line_unknown），自主發掘（海外 ColorOS 17 報導：維持最高更新率多耗電約 5~10% 已加入 s_vote_note 六種語言），深度稽核（QTI/qcom·SM/SDM/MSM 型號與 Unknown SoC 的 GPU 範圍判定修正，報告 GPU 列 96→112 字），VrrTest 16,261 項檢查。
  - v0.2.5：診斷摘要與統一報告新增 GPU/渲染器一列（引擎 Vulkan GPU、EGL 備援、SoC，與上游四款 Snapdragon/Adreno 驗證範圍比較，讀取失敗顯示未確認，不新增權限、權限維持 9 個），自主發掘（將 v0.25 README 的 GPU 90% 注意以六種語言加入 Glossary smoothengine），深度稽核（修復 Feedback.address 單列長尾超過 7,500 字上限、Lang.told null 防護），VrrTest 16,098 項檢查。
  - v0.2.4：在診斷摘要、統一報告與 120Hz Doctor 卡片中一行顯示受保護視窗（無痕模式、銀行應用）限制（Android 12~13 不支援、14 以上支援，六種語言 s_guard_limit·s_guard_support），修正 CHANGELOG v0.2.3 的 API 參照數（10,148→10,149），自主發掘（上游 0.25 驗證裝置僅四款 Snapdragon/Adreno——Glossary smoothengine 六種語言），深度稽核（歷史/事件匯出時間戳邊界往返缺陷修復，VrrTest 15,947 項檢查）。
  - v0.2.3：Vrr.mask 冪等性（識別已遮蓋的值、規則重複至不動點，VrrTest 回歸與 9,000 例模糊測試）、tools/feedback/devices.py 與 tools/api_check.py 邊界輸入處理及 api_check_test.py、MainActivity null 文字防護、受保護視窗注意文 s_guard_note（自主發掘：上游 Engine 2 說明）、VrrTest 15,254 項檢查。
  - v0.2.2：回饋裝置欄·issue 標題統一使用 Vrr.mask（Feedback.address/form）、引擎套件 ZIP 項目上限（64）、Pack.read(File,max)、engine-new.dll 清理與 maker.txt 掃描上限、Packs.fetch 經 Update.follow 跟隨重新導向、堵住靜默跳過校驗和路徑並清理 .part/.dl、Live.clipWatch 速率文字 12 字元、診斷加入 Packs.problem（自主發掘：上游 0.25 失敗原因記錄原則）、FeedbackTest/PackTest 回歸測試、VrrTest 15,167 項檢查。
  - v0.2.1：Glossary 與出處·授權加入 SmoothEngine 3 說明（六種語言：range.comp、上游 PC +0.3~0.5ms/幀、爆炸/快速火花限制、GPL-3.0-or-later + 署名例外），稽核修正（engine.txt number 嚴格解析、HUD 尺寸限制、FG_GUARD 保護、Feedback.address 位置安全、Vrr.mask Grafana Cloud glc_ 模式），devices.py SmoothEngine 標記回歸測試，採用上游 0.25 回饋記錄引擎編號做法。
  - v0.2.0：內建引擎升級到上游 2026-12-28 引擎 3 原始碼（SmoothEngine 3，保留 GPL-3.0-or-later + 署名例外），新增 API 31 靜態檢查（tools/api_check.py）並把 live 的 API 33 呼叫改為反射，Vrr.mask 關鍵詞:值線性守衛（惡意輸入約 31ms→約 2.5ms，27,310 例 0 差異），出處與授權/診斷/狀態報告顯示 SmoothEngine，稽核修正（Supabase secret key·Neon·Databricks PAT·Hugging Face org·Grafana eyJrIjoi 模式，ColorOs.exec 中斷旗標）。
  - v0.1.9：複製命令裝置序號 [清除] 精簡按鈕（Vrr.hasSerialToClear）、Vrr.sortApps 排序鍵預先計算（Schwartzian transform，與舊實作 40,000 例 0 差異，PC JVM 惡意輸入約 20ms→約 3ms）、自主發掘（qoqoqi 0.25 發佈檔案僅換為引擎 3）、稽核修正（Android 12/12L API 33 方法相容、Broker.ask 子程序洩漏、Vrr.mask New Relic·Grafana·SonarQube·RubyGems·Pinecone·Netlify·Azure AccountKey/Subscription-Key）。
  - v0.0.9: Doctor 狀態變化偵測·最近檢查變化紀錄（最多 16 筆·8KB 安全復原·清空紀錄）、免 root 實戰檢查 3 項、自動重投注意（自主發現），以及 JSON 解析·遮蓋·更新·broker 稽核修正。
- **外部參考：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)、[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)。其程式碼未進入著色器或引擎。
- **更多參考（v0.0.2）：** [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot)（各版本 `IOplusScreenMode` 交易表、`requestRefreshRateWithToken`、`setAppOverrideRefreshRate` 權限）、[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)（`peak_refresh_rate`/`min_refresh_rate=1` 最高刷新率特殊值與依應用程式指定）。其中沒有它們的程式碼。 · [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)
- **更多參考（v0.0.4）：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的 `dumpsys SurfaceFlinger --timestats` 驗證步驟（`displayRefreshRate`）、[TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) 的 SurfaceFlinger 刷新率監測、[FloppyPuff/Framely](https://github.com/FloppyPuff/Framely) 關於 ColorOS 17 `oplusscreenmode` 無權杖投票與依應用程式設定的說明、上游 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（更新檢查 5 秒重試與失敗原因記錄）。僅參考原理，未複製程式碼。
- **更多參考（v0.0.5）：** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 的 timestats 實測（觸控中 120 fps → 鬆手 15 秒後 60 fps，此時傳送投票仍為 60）、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) 的 `force_pad_floor_fps` 開關語意（0=50Hz，所有非 0 值=60Hz）與維持限制、[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) 不提供 60Hz 檔位的原因。僅參考原理，未複製程式碼。
- **更多參考（v0.1.9）：** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) v0.25（2026-12-27 發佈，2026-12-28 僅將發佈檔案換為引擎 3，應用程式版本與名稱不變）。
- **更多參考（v0.2.0）：** [qoqoqi/android-frame-interpolation engine-3](https://github.com/qoqoqi/android-frame-interpolation/releases/tag/engine-3) 與 [`engine-3` 原始碼分支](https://github.com/qoqoqi/android-frame-interpolation/tree/engine-3) — 依 GPL-3.0-or-later + `LICENSE-EXCEPTION.md` 反映 2026-12-28 引擎 3 原始碼（著色器與計畫）並顯示為 SmoothEngine 3。
- **原始碼：** [github.com/WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS) · 原版 [github.com/qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)

Android、OPPO、OPPO Pad Mini、ColorOS 等名稱是各自所有者的商標，本專案與其無關。
