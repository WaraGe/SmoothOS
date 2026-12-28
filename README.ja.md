# SmoothOS

[한국어](README.md) | [English](README.en.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | **日本語** | [ไทย](README.th.md)

<img src="docs/icon.png" width="160" alt="SmoothOS アイコン">

**SmoothOS** は Android 画面のフレーム間へ新しいフレームを挿入するアプリです。オープンソースの [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25（エンジン 2）** をベースに、OPPO Pad Mini **OPD2515（ColorOS 17.0.1.201 CN01）** 向けに修正しました。ColorOS 17 の **TouchIdle (OTI)** ポリシーが最後のタッチから 2.5〜3.5 秒後にパネルは 120Hz のまま描画 (SW) だけ 60Hz へ落とす問題を、**非 root（純正）と一時 root（su）の 2 モード**でできる限り抑えます。

- アプリ: **SmoothOS** · パッケージ: **`dev.warage.smoothos`** · リポジトリ: [WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS)
- 現在のバージョン **0.1.9**（versionCode 19）、エンジン **2** 同梱。
- [**ダウンロード**](https://github.com/WaraGe/SmoothOS/releases/latest)（`SmoothOS-0.1.9.apk` + `.sha256`） · [変更履歴](CHANGELOG.md) · [ColorOS 17 技術メモ](docs/COLOROS.md)

> [!IMPORTANT]
> **実機では未検証です。** OPD2515 の純正・一時 root のどちらも実機確認はなく、コードと JVM 単体テストのみ通過しています。TouchIdle 解除、120Hz 投票、リフレッシュレート設定、自動再投票、ゲームアシスタント回避はすべて端末で確認してください。アプリ内にも同じ制限を表示します。

---

## デュアルモード: 非 root（純正）+ 一時 root（su）

| | 非 root（純正）— 基本補間 + リフレッシュレート防御 | 一時 root（su）— TouchIdle を完全解除 |
|---|---|---|
| 補間（元 v0.25、エンジン 2） | ✅ | ✅ |
| 120Hz 投票（`service call oplusscreenmode 4 i32 1 i32 3`） | ✅ 補間ヘルパー（adb シェル権限）経由 | ✅ |
| アプリ別リフレッシュレート（`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`、非 root） | ✅ ヘルパー経由で実行、再起動で初期化 | ✅ |
| 実際の有効モード検証（`cmd display get-active-mode 0`） | ✅ | ✅ |
| 補間中に 60Hz へ落ちたら自動再投票 | ✅（クールダウン、電池 15%、10 分 8 回） | ✅ |
| `force_pad_floor_fps`・`peak_refresh_rate`・`min_refresh_rate`・`user_refresh_rate`・`oplus_customize_screen_refresh_rate` の読取/適用/復元 | ✅ | ✅ |
| ゲームアシスタントのホワイトリスト案内とショートカット | ✅（未検証のコミュニティ報告） | ✅ |
| TouchIdle（`oplus_vrr_config.json`）を切る | ❌ 読み取り専用パーティション、起動時に一度だけ読む | ✅ コピーを bind-mount + ソフトリブート |
| ワンタップ復元 | — | ✅ `umount` + ソフトリブート |

### 1. 一時 root（su）— TouchIdle 解除

1. `/my_product/etc/oplus_vrr_config.json` の**元ファイルは上書きしません**。
2. 先に元 JSON を検査し、**`touch_idle`・`hw_enable`・`sw_enable`・`touch_frame_change`** がすべて存在して true/false かを確認します。1 つでも欠ける、または型が違えば**何も変更せず安全に中止**し、欠けたキーを表示します（ハードコードの仮定なし）。
3. コピーでその 4 つをすべて `false` にします（他のバイトはそのまま）。
4. `nsenter -t 1 -m mount --bind` で PID 1 のマウント名前空間へ接続します。元コピーは `/data/local/tmp/smoothos/oplus_vrr_config.original.json` に保存します。
5. 読み戻して 4 キーがすべて `false` か確認し、`setprop ctl.restart zygote`（ソフトリブート）を送ります。
6. **ワンタップ復元**は `nsenter -t 1 -m umount` 後にソフトリブートします。**完全再起動**でマウントは自動的に外れ純正に戻ります。

前提: Shark-en などによる一時 root と KernelSU で SmoothOS を許可。root が無い場合はボタンが無効になり、「非 root（純正）— 基本補間 + リフレッシュレート防御」モードで動作します。

### 2. 非 root（純正）— 基本補間 + リフレッシュレート防御

- **正直な制限:** `oplus_vrr_config.json` は読み取り専用パーティションにあり `system_server` が起動時に一度だけ読むため、root なしでは変更もマウントもできません。完全には切れず、下の機能でできる限り維持します。
- **120Hz 投票:** `service call oplusscreenmode 4 i32 1 i32 3`（解除: `i32 0 i32 3`）。補間ヘルパー（adb シェル uid 2000）が接続されていれば root なしで実行します。
- **アプリ別リフレッシュレート（非 root、v0.0.2）:** `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`（rateId `1`=90Hz、`2`=60Hz、`3`=120Hz、`4`=144Hz、`7`=165Hz、`0`=解除）。120Hz ページの **アプリ別リフレッシュレート（非 root）** を開き、補間対象アプリ（選んだゲーム）または直接入力したパッケージ名に適用・一括解除します。パッケージ名は厳格な allowlist（`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`、最大 128 文字）で検査し、`ProcessBuilder` の argv 配列で実行します。システムのメモリ状態なので再起動で初期化されます。
- **実際の有効モード検証（v0.0.2）:** `cmd display get-active-mode 0` を解析して `120.00 Hz (Mode ID 1)` のように表示します。120Hz 投票・アプリ別指定・設定適用の直後に自動で読み直し、投票結果と実際の有効レートを分けて表示します（`120Hz 投票を送信 ≠ 実際に 120Hz`）。`service call` の戻り値（1/0）でシステムが要求を受け付けたかも示します。
- **クイック設定タイル（v0.0.3）:** アプリの `SmoothOsTileService` をクイック設定に追加すると、通知シェードから 1 タップで 120Hz 投票をオン/オフできます。ラベルは `SmoothOS 120Hz 投票済み` / `SmoothOS 既定` / `SmoothOS ヘルパーが必要`、補助文は `投票 ≠ 実際の 120Hz 固定` です。補間ヘルパーも一時 root も無いときはクラッシュせずアプリを開いて案内します。
- **対応リフレッシュレート自動検出（v0.0.3）:** `Display.getSupportedModes()`（例 `60 / 90 / 120 Hz`）を読み、120Hz ページとアプリ別チップに反映します。OPD2515（最大 120Hz）では `120Hz / 90Hz / 既定` だけが有効で、`165Hz / 144Hz（非対応の可能性）` チップは灰色で無効表示です。
- **`dumpsys display` 診断（v0.0.3）:** `mActiveModeId` と `PRIORITY_*` 投票行を安全に解析して診断要約に追加します。全体 120Hz 投票がオンのときは、アプリ別指定が上書きされ得るという警告（Hz120Switch 実測）も表示します。
- **アプリ別リフレッシュレートのプリセット保存・ワンタップ再適用（v0.0.4）：** アプリ別レート（`pkg -> rateId`）はローカル設定とバックアップ JSON に保存されます。ColorOS はアプリ別指定をメモリにだけ持ち再起動で消えるため、120Hz ページ上部の **`保存したアプリプリセットを再適用（N 件）`** ボタンでまとめて再送します。結果はアプリごとの `Parcel` 戻り値を正直に集計し（成功・拒否・確認不可・失敗）、全体 120Hz 投票がオンなら先に確認し結果にも警告（投票がアプリ別指定を上書きし得る）を付けます。拒否された再適用で保存済みプリセットは消えません。
- **表示レートの確認と診断（v0.0.4）：** 診断要約に `dumpsys SurfaceFlinger --timestats -dump -clear` の `displayRefreshRate`（実際の表示 fps）を追加し、コマンド 3 タブに `dumpsys display` の投票確認と SurfaceFlinger timestats コマンドを追加しました。更新確認は 5 秒応答がなければもう一度試し、失敗理由を診断に残します（上流 v0.25 の方式）。
- **実際の表示 FPS 測定 UI（v0.0.5）：** 120Hz ページの **実際の表示 FPS 測定（SurfaceFlinger timestats）** 折りたたみで **`[測定開始]`**（`--timestats -enable`）→ **`[測定結果を見る]`**（`-dump -clear` 解析、カウンター初期化）→ **`[測定オフ]`**（`-disable`）をワンタップで行います。**投票状態 · 有効モード（get-active-mode） · 実際の表示 FPS（timestats）** を並べて表示し、表示 fps を有効モードと比べて `一致 / 有効モードより低い（TouchIdle の SW 引き下げや静止画面の可能性）/ 異なる / 最大に近い / 最大より低い / 判定不可` と正直に判定します。ヘルパー・su が無い、または timestats がオフならクラッシュせず理由を表示します。
- **ホーム画面のショートカット + 再起動後のプリセット案内（v0.0.5）：** アプリアイコンを長押しして **`120Hz ページを開く`**、保存プリセットがあれば **`アプリプリセット再適用（N 件）`**、**`診断要約をコピー`**（動的、6 言語）。`RECEIVE_BOOT_COMPLETED` 権限は追加せず、既定オフの設定をオンにしたときだけ、アプリを開いたときにカーネル `boot_id`（代替: 起動時刻の比較）で再起動を検知し、120Hz ページ上部に **「端末が再起動しました。保存したアプリプリセット N 件を再適用しますか？」** バナー（[再適用]/[閉じる]）を出します。
- **v0.0.5 セキュリティ・パーサー・リソース監査:** `ColorOs.exec` の出力をスレッド安全・上限 512KB のシンクにし、タイムアウト/割り込み時は `destroyForcibly` で子を確実に終了。`Broker.shell` は stderr を stdout に統合して詰まりを防ぎ、上限付きシンクと失敗時の強制終了、`Broker.ask` は出力 256KB 上限・ストリーム close、`revoke`/起動 appops の無制限 `waitFor` を除去。すべての ColorOS 操作のビジー フラグを `AtomicBoolean` にして競合を防ぎ、一括 `appRates` はロックを 1 回だけ取得。さらに `Vrr.parseTimestats` 6 桁小数の境界（`120.1234567` の誤読防止）、JSON パッチ/検査 1MB 上限、`force_pad_floor_fps` のエクスポート正規化（0/60。端末値 30 などでバックアップが自身のパーサーに拒否されていた欠陥）、`Update.follow` 例外時の切断、JSON `null` の `"null"` 文字列化、`readDisplay` の NaN 防止、拒否された投票を再投票枠に数えない修正。
- **120Hz Doctor 状態チェックカード（v0.0.6）：** 120Hz ページ最上部に 7 項目の信号式チェックカードを追加しました — ① 補間ヘルパー／一時 root (su) の接続 ② 実際の `TouchIdleBean.mEnable`（`dumpsys oplus_vrr_service`）③ `oplus_vrr_config.json` の 4 キーと `mount --bind` ④ 実際の有効ディスプレイモード（`cmd display get-active-mode 0`）⑤ システム設定（`force_pad_floor_fps`／`peak_refresh_rate`／`min_refresh_rate`）⑥ 全体投票（`voteOn`）とアプリ別プリセットの競合 ⑦ 実際の表示 FPS（`SurfaceFlinger --timestats`、測定済みのとき）。各行は実際に読めた根拠だけで`確認済み`／`注意・要対処`／`未確認`に分類し、部分読み取り（`TouchIdleBean` に `mEnable` が無い等）・`?`・権限なしは決して`確認済み`にしません。最上部に **`まずやること`** の一行ガイド、**`[すべて / 要対処]`** フィルター、**`[点検結果をコピー]`**（`Vrr.mask` 適用）があり、`adfr: true` のときはハードウェア 1Hz 低下の可能性も表示します。
- **アプリ別プリセット一覧の検索・全消去（v0.0.6）：** アプリ別リフレッシュレートの一覧はホームで選んだゲームと保存済みプリセットのパッケージを併せて表示し、**検索欄**でパッケージ名・アプリ名をすばやく絞り込めます（Unicode／全角スペースを畳み、大文字小文字を無視、0 件なら **`[検索をクリア]`**）。**`保存済みプリセットをすべて消去（N 件）`** は不透明な確認ダイアログに件数を示し、アプリ別プリセット（`appRate.*`）だけを消して、全体 120Hz 投票・自動再投票・リフレッシュレート設定・テーマはそのまま残します。
- **v0.0.6 セキュリティ・パーサー・UI/UX 監査:** 時計が戻った後（NTP・手動変更）に `Vrr.shouldRevote` が再投票を永久に止める問題、`Vrr.exportBackup` が無効・128 件超のプリセットを書き出して自身の `parseBackup` に拒否される往復の欠陥、`Vrr.clip` が絵文字のサロゲートペアを途中で切って孤立サロゲートを作る問題を修正（`Vrr.clipCodePoints` を追加、ショートカットの短ラベルは 10 コードポイント上限・失敗時は 1 分後に再試行）。マスクはハイフン区切り MAC・18〜20 桁の ICCID 風数字・`SERIAL_NUMBER`／`ICCID` キーを追加。`ColorOs.diagnose` はビジールック内で実行し root が無くなったら古いマウント／キーのキャッシュを消去、`applySettings` は読み取り失敗の `"?"` を元の値として保存せず、`applyPeakOne` は復元成功時だけスイッチを消す。`readActiveMode`／`readDisplay` は部分読み取りで別経路を再試行し古い対応レートを消去。`Broker` は `set(null)`・null `chosen`・mode allowlist・途中のエンジンバッファ残留・`engine.cer` 項目なし・`revoke` のメインスレッド停止（別スレッド化）・`moved()` の子プロセス漏れを修正。`Update.install` は保存済みバージョンと URL を再検証し、`SmoothOsTileService` は初回タップ時にバックグラウンドで su を確認してから投票、ショートカット再適用の確認文を修正。
- **やさしい用語説明と専用 ADB スクリプト（v0.0.7）：** 120Hz ページと Doctor の `TouchIdle`・`ADFR`・`oplusscreenmode`・`force_pad_floor_fps`・`PRIORITY_MEMC`・`mount --bind`・`timestats`・ソフトリブートの横にコンパクトな `?` ボタン（48dp）を置き、折りたたみ式の**やさしい用語説明**カードと合わせて純 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` で 6 言語の**一行の要点 + 一行の注意**を表示します。CMD / PowerShell / Shell の 3 タブには**`[現在の状態確認 4 行をコピー]`**と**`[Doctor の要対処項目だけコピー]`**を追加 — **コピー専用（自動実行なし）**で、**非 root（純正）**と**一時 root (su)**を明確に区切った節に分け、パッケージ名・rateId・設定値は allowlist 検証します（注入文字を含む項目は丸ごと除外）。
- **独自発掘（v0.0.7）：** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0 と [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) の優先度表から、`PRIORITY_MEMC`(70) が発熱(80)・切替アニメーション(90)・AOD(121)・指紋(130)に譲ること、海外アプリの 140 レベル強制ロック（`enterPSModeOnRateWithToken`）は発熱・AOD 保護を無視し「ロック成功表示でも実際は 60Hz」の例があることを確認し、投票案内・用語説明・文書に反映しました（SmoothOS は 140 レベルを使わず実際の有効モードで確認）。原理のみ参考、コードは未コピーです。
- **v0.0.7 セキュリティ・パーサー・UI/UX 監査：** Doctor 設定行の `force_pad_floor_fps` 範囲（0〜120）と `peak=min=1` 分岐の pad 検査漏れを修正、マスクに URL 認証情報・AWS キー ID・PGP 秘密鍵ブロック・`pass=` を追加、`exportBackup(null)` 防御、`ColorOs` の `vote`/`softReboot`/`timestatsToggle`/`applySettings`/`restoreSettings`/`applyPeakOne`/`importConfig` に共有ビジールック追加・`readSetting` 未知キー拒否・`refreshDoctor` スナップショット、`Broker` の zip ディレクトリ項目スキップ・`revoke`/`moved()` プロセス整理・`curHz`/`maxHz` 汚染防止・`hud()` 短い行と `session` null 防御、`Update` の `why` 残留・非 443 ポート拒否・`install` busy 固着防止・`installed()` 例外除去・メモ切り詰め、`Shortcuts` バックオフ・タイルの投票失敗でアプリを開く、`MainActivity` 回転/幅変更での再構築と null パッケージ防御。
- **バックアップ復元プレビュー・前回点検時刻・What's New（v0.0.8）：** JSON バックアップを復元する前に `Vrr.diffBackup(current, incoming)` で**追加・変更・削除されるアプリプリセットの件数と名前、変わる設定項目の変更前 → 変更後（`force_pad_floor_fps` など）**を計算し、純 `#FFFFFF`/`#000000` 不透明 `Ui.dialog` に表示して、確認してから適用します。変更がなければ「変更される項目はありません」と正直に伝えます。**120Hz Doctor** カードは診断が最後に完了した時刻を保存して表示し、未点検・時計の巻き戻り・24 時間経過時は「再確認を推奨」を付けます。更新後初回起動に閉じられる**1 回限りの What's New バッジ**（6 言語、TalkBack の閉じるボタンのフォーカス安全、純色）を表示します。
- **独自発掘（v0.0.8、`web_search` 1 回 — 原理のみ参考、コード未コピー）：** [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) は、最高未満（例: 90Hz）は `peak_refresh_rate`/`min_refresh_rate` 設定キーだけでは固定しにくく（メーカーの二次ページが上書き）、`oplusscreenmode` 12 でアプリ別に指定する必要があると記録しています。`Vrr.belowTopSetting()` がパネル最大（120Hz）未満の peak/min を検出すると、リフレッシュレート設定の折りたたみに 6 言語で「設定キーだけでは維持できない場合があります — アプリ別リフレッシュレートを使ってください」と表示します。[tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) 1.1.1 のロック画面・標準設定の観察と 165Hz アイドル 33Hz の観察も文書の根拠として記録しました。
- **v0.0.8 セキュリティ・パーサー・UI/UX 監査：** バックアップ JSON の上限を文書どおり 1MiB にし、任意 `versionCode`（1〜1000000）の検証と異常な `appRates` 値型の拒否、`Vrr.clip` のサロゲート境界ガード、`Vrr.rebooted` のオーバーフロー安全比較、`force_pad_floor_fps` 保存値の先頭 0 拒否、マスク強化（IPv6・携帯番号・Slack `xoxc`/`xoxd`・npm・Google OAuth）、`Broker` の自動再投票が実際の画面状態（`screenAwake`）に従う修正・異常な電池容量の無視・`unpack` の `..`/範囲外パス拒否・`ask` ウォッチドッグの早期終了、`Update.VERSION_CODE` の連携。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **自動再投票のバックオフ（v0.1.0）：** 自動再投票が **30 秒以内に 2 回**重なると、次の自動再投票を **1 分 → 2 分 → 4 分 → 8 分**（最大 8 分）遅らせる `RevoteBackoff` を追加しました。**120Hz が 60 秒以上安定**（パネル最大の 75% 以上）するか **[120Hz 投票]/[再投票バックオフをリセット]** を押すと段階が解除されます。NTP・手動の時計変更で巻き戻っても永久に止まらず、**120Hz ページ・状態行・診断**に正直な段階と次の再試行可能時刻を 6 言語で表示します。10 分に 8 回・クールダウン・バッテリー 15% の制限はそのままです。
- **ワンタップ 120Hz 状態レポート（v0.1.0）：** Doctor 7 行・**前回点検時刻**・**最近の状態変化（最大 5 件）**・**投票/有効モード/timestats FPS/再投票バックオフ**・**端末環境（機密識別子なし）**を 1 つのプレーンテキストにまとめてワンタップでコピーします（`Vrr.stateReport`、`Vrr.mask` 必須）。診断には自動再投票直後のレートも記録します。
- **独自発掘（v0.1.0、`web_search` 1 回 — 原理のみ参考、コード未コピー）＋ v0.1.0 監査：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 0.23.5・0.24 の「戻した回数とその直後のレートを診断に残す」を反映し、`Broker` が自動再投票の次のティックのレート（`lastRevoteHz`）を記録して状態行・レポート・診断に `直後 N Hz` と表示します（0.24 で ColorOS 120Hz 要求の実験機能は削除、0.25 が 2026-12-27 時点の最新）。監査では引用符付き JSON キー（`"password": ...`）・IPv6 zone ID・Amex カード・ハイフンなし固定電話・Stripe webhook/PyPI/DigitalOcean トークン・URL クエリトークンのマスクを追加し、テストの偽トークンリテラルを実行時結合にしました。
- **120Hz Doctor 行ごとのワンタップ詳細・対処ダイアログ（v0.1.1）：** Doctor 7 行のそれぞれをタップすると純 `#FFFFFF`/`#000000` の不透明な `Ui.dialog` が開き、① 現在の判定（`確認済み`/`注意・要対処`/`未確認`）② 実際に読んだ根拠 ③ 用語説明（Glossary）と連携したやさしい説明・注意点 ④ その行のコピー専用コマンド（非 root と一時 root (su) の区分を分離、allowlist 検証）を表示し、**[このコマンドをコピー]** ボタンでコピーできます。対処不要な行は読み取り専用の確認コマンドを表示します。各行はリップル・フォーカス表示のあるタップ可能な行で、360dp・タブレット横向きで折り返します。用語説明に **補間ヘルパー/一時 root (su)** と **有効ディスプレイモード** を追加し、7 行すべてに用語が付きました。
- **統合 120Hz 状態レポートの共有（v0.1.1）：** [120Hz 状態レポートをコピー] の隣に **[レポートを共有]** ボタンを追加しました。同じレポートを常に `Vrr.mask` でマスクしてから `Intent.ACTION_SEND`（`text/plain`）で Android の共有シートに渡し、**新しい権限・provider は不要**です。共有先が無いときはクリップボードにコピーします。`Ui.actions` でタブレット横向きでは並べて、360dp のスマホでは上下に置きます。
- **独自発掘（v0.1.1、`web_search` 1 回 — 原理のみ参考、コード未コピー）＋ v0.1.1 監査：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) の CHANGELOG 0.23.3 は、YouTube のように最前面のアプリが自分でリフレッシュレートを要求すると、画面を 120Hz に合わせていても Android がその要求に従って 60Hz や 30Hz に下げると記録しています（0.25 が最新）。反映：有効モードが最大より低いとき、Doctor 4 行目とレポートに「最前面の動画アプリが自分で低いリフレッシュレート（30fps 動画の 60Hz など）を要求している可能性があります — そのアプリを閉じるかアプリ別リフレッシュレートに指定して再確認してください」という注意を 6 言語で表示します。監査では `RevoteBackoff` が異常な時計（`Long.MAX_VALUE`）でオーバーフローして負の待ち時間になる問題、`Vrr.docDetailText` の範囲外の行が FPS の文を返す問題、`docKeysSummary(null)`・`exportBackup` の null フィールド NPE、`diffBackup` の制御文字、`stateReport` の null バージョンを修正し、マスクに Discord webhook URL・韓国の事業者登録番号・長い URL userinfo（1,024 字）を追加しました。**権限 9 個のまま、`.github/workflows` 追加なし。**
- **アプリ別プリセットのフィルターチップ・未インストール表示（v0.1.2）：** 検索欄の下にコンパクトなフィルターチップ **`すべて N` / `指定済み N` / `未指定 N`** を追加し、保存済みプリセットだけを集めて確認・修正・解除できます。保存済みプリセットのパッケージがこの端末に無い場合は **`（未インストール）`** と表示し、自動削除しません。0 件のときは理由と **[フィルター・検索をリセット]** ボタンを表示します。
- **120Hz Doctor 要約バッジ（v0.1.2）：** カード上部に **`確認済み N` / `注意 N` / `未確認 N`** バッジを表示し、**[すべて N / 要対処 N]** フィルターチップと連動します。注意バッジをタップすると要対処だけ、確認済み・未確認バッジをタップすると全体を表示します。
- **独自発掘（v0.1.2、`web_search` 1 回 — 原理のみ参考、コード未コピー）＋ v0.1.2 監査：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) の CHANGELOG 0.24（2026-12-26）は端末が熱くシステムが 60Hz に固定しても 120Hz に押し戻すと、0.22.2 は発熱で下がったときはシステムに従うと記録しています（最新 0.25）。反映：バッテリーが 40°C 以上のとき Doctor 4 行目に発熱保護でレートが下がった可能性の注意点（`s_doc_r4_heat_hint`、6 言語；`ACTION_BATTERY_CHANGED` スティッキー読み取り、新権限なし）を表示します。監査では初回ビルドの Doctor フィルタークラッシュ、`shouldRevote` の NaN、履歴公開の競合、60Hz パネルの最大値誤認、更新チェックサム省略、単調時計の再試行、マスク（Notion/OAuth リフレッシュ/点区切り電話番号/`::` IPv6）を修正しました。**権限 9 個のまま、`.github/workflows` 追加なし。**
- **未インストールのアプリのプリセットだけを一括整理（v0.1.3）：** `appRate.*` プリセットのうち `NameNotFoundException` で未インストールと確認できたアプリが 1 件以上あるときだけ、アプリ別リフレッシュレートの折りたたみに **`[未インストールのプリセットを整理（N 件）]`** ボタンを表示します。押すと純 `#FFFFFF`/`#000000` の不透明 `Ui.dialog` に消すパッケージ一覧（最大 20 件、残りは「ほか N 件」）を表示し、確認するとその `appRate.*` だけを削除します（インストール済みアプリのプリセット・全体 120Hz 投票・設定・テーマは維持）。未インストールは `NameNotFoundException` のみで判定し、制限や読み取り不能はインストール済みとして保守的に扱います。
- **バッテリー温度の 1 行表示（v0.1.3）：** 120Hz ページの状態要約・診断要約・統合状態レポートに **`バッテリー XX.X°C`** の 1 行を表示します（権限不要の `ACTION_BATTERY_CHANGED` スティッキー読み取り、20 秒キャッシュ、読めないときは `未確認`）。40°C 以上ではシステムが画面を 60Hz に制限することがあるという発熱保護の注意文を添え、熱い間は自動再投票をしばらくオフにするよう案内します。
- **独自発掘（v0.1.3、`web_search` 1 回 — 原理のみ参考、コード未コピー）＋ v0.1.3 監査：** qoqoqi/android-frame-interpolation v0.25 README のトラブル表にある「端末が熱すぎる → ホームの 120Hz 維持をオフにするとシステムが 60Hz に下がるのに任せ、その間 60fps ゲームの補間は休む」を発熱保護の注意文に反映しました。監査修正: 有効な絵文字（サロゲートペア）が検索・整形で消えていた問題（`clean`/`foldSpaces`）、トークンマスクの漏れ（xAI・Groq・Perplexity・Linear・Replicate・Neon・Supabase・Vercel・Docker・DigitalOcean OAuth・Mailgun・Twilio SID・ドット区切り MAC・+82 携帯番号）、タイルの連打競合（`AtomicBoolean`）、`setDynamicShortcuts` の戻り値未確認、`ColorOs.readDisplay` の部分更新、`restoreSettings(null)` の NPE、`importConfig` の値の正規化漏れ、`Update` ワーカーの `Error` 時に `busy` が固まる問題、`Broker` 状態フィールドの可視性（`volatile`）と引数ガード。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **発熱時に自動再投票を一時停止するトグル（v0.1.4、既定オフ）：** 120Hz ページの自動再投票の折りたたみに **`[発熱時に自動再投票を一時停止]`** トグルを追加しました（新しい権限なし）。オンにするとバッテリーが **40.0°C 以上**のとき**自動再投票だけ**を一時停止し、**38.0°C 以下**で自動再開します（ヒステリシス）。**手動投票・アプリ別指定・クイック設定タイルはいつでも可能**で、温度を読めないとき（NaN・範囲外）は停止しません。Broker が sysfs のバッテリー温度を 20 秒キャッシュで読み、実際に自動再投票を止めて `STATUS` に `thermalPaused` を返します。
- **一貫した表示・バックアップ（v0.1.4）：** トグルの状態・現在一時停止しているか・バッテリー温度が同じ 1 文（オフ / 監視中 / 作動中 / 未確認、6 言語）で **120Hz ページの状態行**・**120Hz Doctor 4 行目の根拠**・**診断要約**・**統合レポート**に表示されます。40°C の発熱注意文も [発熱時に自動再投票を一時停止] をオンにするよう案内します。バックアップ/復元 JSON と復元 Diff プレビューには任意フィールド `thermalPause` が入り（古いバックアップはオフで復元）、`ColorOs.export`/`importConfig` にも反映されます。
- **独自発掘（v0.1.4、`web_search` 1 回 — 原理のみ参考、コード未コピー）＋ v0.1.4 監査：** dsk66625 文書の「投票はシステムが受け取ったリクエストにすぎず、アイドル・発熱・アプリ方針が実際のモードを下げうる」という説明と **発熱保護（80）> `PRIORITY_MEMC`（70）** の優先度表、snoozeGG/LSFG4-Android（2026-12-24 プレリリース）の既定オフ `Keep 120 Hz (test)` の案内をトグルの説明に反映しました。監査修正: `Broker.tell()` スレッド起動失敗の固定と `appops` 出力ストリーム漏れ、`MainActivity` `act`/`reread`/`applyBackup` の `Error`・例外時固定、`Vrr.mask` 漏れ（Slack 受信ウェブフック・GitLab ランナートークン・X API Bearer）、JSON 数値の先頭 0（`01`）エラー。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **Broker のバッテリー温度フォールバック (`dumpsys battery`) と読み取り元 (v0.1.5):** `Broker` が sysfs `/sys/class/power_supply/battery/temp` を読めないとき（SELinux 制限など）は、`dumpsys battery` 出力の **`temperature: NNN`**（0.1°C 単位）行を `Vrr.parseDumpsysBatteryTemp` で厳格に解析してフォールバック読み取りします（新しい権限なし。asks スレッドで一度に 1 件、20 秒キャッシュ）。どちらも失敗または -40..100°C の外なら `NaN`/未確認のまま発熱一時停止はかけません。120Hz ページのバッテリー行・診断要約・統合レポートには読み取り元（`sysfs`/`dumpsys`/`broadcast`）が短く付き、`Broker` STATUS に `batteryTempSource` を入れます。ヘルパーが接続して値を読めているときは、アプリもその値と読み取り元を表示します。
- **ColorOS リフレッシュレート優先度の参考表 (v0.1.5、用語説明・Doctor 4 行目、6 言語):** 折りたたみの**やさしい用語説明**カードと 120Hz Doctor 4 行目の詳細ダイアログに **指紋 130 > AOD 121 > 低リフレッシュ表示 110 > 切替アニメーション 90 > 発熱保護 80 > 投票 (`PRIORITY_MEMC`) 70 > 通常のウィンドウ要求 0** を一目で示します。数字は `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot` の公開分析表の値で OPD2515 では未検証であることも併記します。
- **独自発掘 (v0.1.5、`web_search` 1 回 — 原理のみ参考、コード未コピー) ＋ v0.1.5 監査:** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README の **OTA 注意**（ColorOS 更新で `oplusscreenmode` の権限チェックが厳しくなり投票が拒否されうる）を投票の折りたたみの注意文（`s_vote_ota_note`）に反映しました。監査では `Vrr.parseActiveMode` のフォールバックキーが `valid=9` のような語中の `id=` を誤読する問題（`(?<![A-Za-z0-9_])` の語境界）と、`Vrr.mask` の漏れ（Google OAuth クライアントシークレット `GOCSPX-`、Shopify `shpat_`/`shpss_`、Figma `figd_`、Postman `PMAK-`、HashiCorp Vault `hvs.`、age `AGE-SECRET-KEY-1`）を修正しました。また、手作り `Config` の null・範囲外の値を正規化して `exportBackup` が常に往復できるようにし、`ColorOs.exec` の reader スレッド起動失敗ガード、`MainActivity.applyBackup` のスレッド起動失敗トーストを追加しました。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **最近の状態遷移イベントのタイムライン（v0.1.6、ローカルメモリ最大 12 件、新しい権限なし）：** 投票・自動再投票の実行、発熱一時停止への移行（40.0°C 以上）と自動再開（38.0°C 以下）、有効モードの変化、再起動を時刻と短い要約でこの端末にのみ最大 12 件保存します（同じ状態が続くときは重複行を作らず時刻だけ更新）。120Hz ページの折りたたみ **診断・ログ** カード、診断要約のコピー、**統合状態レポート**に新しい順で表示し、コピー前は常に `Vrr.mask` で伏せます。
- **アプリ別プリセットの並び替えチップ（v0.1.6）：** アプリ別リフレッシュレートの折りたたみに **名前順 / レート順 / 未インストール下へ** の並び替えチップを追加しました（`Vrr.sortApps`）。既存のすべて/指定済み/未指定フィルター・検索語・`(未インストール)` 表示・`[未インストールのプリセットを整理]` と併用でき、レート順は保存プリセットの Hz 降順のあとに未指定、未インストール下へはインストール済みアプリを名前順に先に置きます。
- **独自発掘 (v0.1.6、`web_search` 1 回 — 原理のみ参考、コード未コピー) ＋ v0.1.6 監査:** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) の起動スクリプトが起動初期に binder サービスが未登録のため `service call` を成功するまで再試行する点を、再起動バナーの案内 (`s_reboot_wait_note`) に反映しました。監査: `Vrr.mask` の各ルールに原文の必要条件ガードを置き、敵対入力の最大を約 310ms から数十 ms に短縮（4,146 入力で出力一致、ReDoS 全体 7.6 秒 → 1.3 秒）、`exportBackup` のテーマ・言語の許可リスト検証、`parseHistory`/`parseEvents` の別スキーマ文書からの救済拒否、Broker の非同期バッテリーフォールバックの世代競合を修正しました。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **イベントを空にするボタン（v0.1.7）：** 120Hz ページの折りたたみ **診断・ログ** カードで、最近の状態遷移イベントが 1 件以上あるときだけ **`[イベントを空にする（N 件）]`** ボタンを表示します。押すと純 `#FFFFFF`/`#000000` の不透明な確認ダイアログが実際に消す件数を示し、確認すると `ColorOs.clearEvents()` が **`eventTimeline` だけ** を削除します（点検履歴・アプリプリセット・設定・120Hz 投票・登録はそのまま）。
- **`News.read` 線形パース最適化（v0.1.7）：** リストパーサーが行ごとに正規表現をコンパイルしていた経路をなくし、文字チェックだけで同じ文法（`app`/`engine` 行、バージョンと 1〜6 桁の数字、`final|trial`、`|` の分割、Java 正規表現の行終端規則まで）を処理します。2 万行の敵対入力の最大時間が約 80ms から数 ms に短縮され、旧実装との 35,438 件の比較で出力差は 0 です。
- **独自発掘（v0.1.7、`web_search` 1 回 — 原理のみ参考、コード未コピー）＋ v0.1.7 監査：** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README の「PC に複数端末を接続しているときは `-Serial` で対象を指定する」注意を、**確認・復元コマンド** の折りたたみ（`s_cmd_multi_note`、6 言語）に `-s <シリアル>` の案内として反映しました。監査では `Vrr.mask` の漏れパターン（Square `sq0atp-`/`sq0csp-`、Sentry `sntrys_`/`sntryu_`、GitLab デプロイトークン `gldt-`、Airtable PAT、Microsoft Teams Webhook URL）を追加し、`Vrr.clipCodePoints` が切り詰め端に孤立ハイサロゲートを残す問題、イベントタイムラインの基準読み書き競合（`observeEvents`/`noteActiveEvent` を一つの `EV_LOCK` に）、`MainActivity` のバックグラウンドスレッド起動失敗（更新・接続・エンジン・解除・意見・診断コピー・初期診断）でボタンや状態が固まる問題を直しました。厳格 JSON パーサーの異常リテラル後続・エスケープ重複キーの回帰テストも追加しています。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **デバイスシリアル (-s) 任意入力欄（v0.1.8）：** 120Hz ページの折りたたみ **確認・復元コマンド（CMD / PowerShell / Shell）** に任意の **デバイスシリアル (-s)** 入力欄を追加しました。空欄なら従来の `adb ...`、入力すると厳格な allowlist（`^[A-Za-z0-9._:-]{1,64}$` — 空白・引用符・`;`・`&`・`|`・`$`・バッククォート・改行などは拒否）で検証し、3 つのコマンドタブ・状態確認 4 行・Doctor 要対処コマンド・Doctor 行別コマンドのすべての `adb` の後に `-s <シリアル>` を自動で付けます（`Vrr.cleanSerial`/`Vrr.withAdbSerial`）。不正な値は誤ったコマンドを作らず、明確なエラーだけを示して適用しません。有効なシリアルは端末のローカル設定にのみ保存し、書き出すバックアップ JSON には入れません。
- **`Vrr.mask` 事業者登録番号の線形スキャン（v0.1.8）：** `123-45-67890` ルールを正規表現から線形の文字スキャン（`Vrr.maskBizNumbers`）に変え、必要条件ガード（文字存在表・数字/16 進の最長連続長・電話の形・MAC のハイフン形）を加えました。v0.1.7 で最悪だった敵対入力 `mask biz number long` が約 55ms から約 6~15ms に減り、旧実装との 41,771 件比較で出力差 0 です。6 言語のシリアル入力欄・エラー・説明（`s_cmd_serial_*`）を追加し、複数端末の注意（`s_cmd_multi_note`）がシリアル欄を指すようにしました。
- **独自発掘（v0.1.8、`web_search` 1 回 — 原理のみ参考、コード未コピー）＋ v0.1.8 監査：** dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot README の ColorOS 17 分析（`overridePeakRefreshRateIfNeed` — 全体投票中は ColorOS が `peak_refresh_rate` を投票したレートへ自動で上げることがあり、`min_refresh_rate` を手で固定する必要はない）を **リフレッシュレート防御** の折りたたみの投票案内（`s_vote_peak_note`、6 言語）に反映しました。監査では `Vrr.looksLikeInjection` が改行 2 つ以上の値を通していた不具合、`Vrr.clip`/`clipCodePoints` が切り詰め端に孤立ローサロゲートを残す問題、`Broker` のスレッド起動失敗ガード（`ask` 監視・リーダー・クローズ・`revoke`・`shell`）、`ColorOs.clearPresets` の null ガード、`Vrr.mask` の漏れパターン（GitLab パイプライントリガー `glptt-`・OAuth `glsoat-`、PlanetScale、Brevo `xkeysib-`）を直しました。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **シリアル `[クリア]` コンパクトボタン (v0.1.9):** 120Hz ページの折りたたみ **確認・復元コマンド** で、デバイスシリアル (-s) 欄の横に **`[クリア]`** ボタンを追加しました。欄に値があるか有効なシリアル (`adbSerial`) が保存されているときだけ表示し (`Vrr.hasSerialToClear`)、押すと入力欄・保存値・エラー文をすべて消して、コマンド 3 タブ・状態確認 4 行・Doctor 要対処/行別コマンドを基本の `adb ...` 形式へすぐ戻します。欄が行の残り幅を使うため 360dp でもボタンは切れません。
- **`Vrr.sortApps` キーの事前計算 (v0.1.9):** 比較器が毎回行っていたラベル取得・空白畳み込み・小文字化・レート/インストール確認を、パッケージごとに一度だけ計算する Schwartzian transform にしました。旧実装との 40,000 件（無作為 10,000 セット × 4 並び順）比較で 0 差、PC JVM の敵対入力 `sortApps huge` は約 20ms→約 3ms（各 7 回の最小値）、VrrTest の ReDoS 120 種の最大は `mask keyword colon long` 約 40ms になりました。
- **独自発掘 (v0.1.9、`web_search` 1 回 — 原理のみ参考、コード未コピー) ＋ v0.1.9 監査:** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) の 0.25 リリース (2026-12-27) は 2026-12-28 に、アプリのバージョンと名前はそのままで配布ファイルだけをエンジン 3 に差し替えました。SmoothOS 0.1.9 はエンジン 2 を含む 0.25 スナップショットを基にし上流ファイルを自動では取得しないため、出典・ライセンスにエンジン番号を別に確認するよう追記しました (`s_upstream_engine_note`、6 言語)。監査では Android 12/12L (minSdk 31) で API 33 メソッド (`ByteArrayOutputStream.toString(Charset)`・`InputStream.transferTo/readAllBytes`・`Files.readString`) により落ちうる問題、`Broker.ask` の子プロセス漏れ、`Vrr.mask` の漏れパターン (New Relic・Grafana・SonarQube・RubyGems・Pinecone・Netlify、Azure AccountKey/Subscription-Key) を修正しました。**権限は 9 個のまま、`.github/workflows` 追加なし。**
- **状態変化の検出・最近の点検変化履歴（v0.0.9）：** `120Hz Doctor`・診断が終わるたびに主なスナップショット（`boot_id`/起動時刻、`TouchIdle mEnable`、`mount --bind`、`force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、実際の有効モード）をこの端末に **最大 16 件**（`SharedPreferences`、権限追加なし）保存します。前回の記録と比べて緩み・変化（`mEnable false → true`、mount 解除、`floor 60 → 0`、`peak 120 → 60`、有効レートの低下、再起動の検出）があれば **120Hz ページの最上部に変化の警告バッジ** を表示し、折りたたみ **最近の点検変化履歴** カードで新しい順に記録と **`[履歴を空にする (N 件)]`**（不透明 `Ui.dialog` が消す件数を表示）を提供します。同じ状態の繰り返しは行を増やさず時刻だけ更新し、壊れた JSON・異常なフィールド・8KB 境界の切れ目は完全な項目だけを救って安全に復旧します（失敗してもアプリは止まりません）。
- **非 root（純正）実践チェック 3 つ（v0.0.9）：** Doctor カードの下の折りたたみに ① システム表示設定（画面リフレッシュレート「高」/「自動」—「標準/60Hz」では投票も無視）② ゲームアシスタントへのゲーム登録 ③ 全体 120Hz 投票とアプリ別指定の排他性（Doctor 6 行目の競合）を 6 言語で整理。海外端末・アプリの報告に基づき、OPD2515 ですべて確認したわけではないとアプリに明記します。
- **独自発掘（v0.0.9、`web_search` 1 回 — 原理のみ参考、コード未コピー）：** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) の CHANGELOG 0.23.5・0.24 によると、OPD2515（Android 17）は低いリフレッシュレート要求を防ぐ設定を入れると 120Hz に戻り、30 秒に 6 回落ちたら 1・2・4・8 分休むのは「頻繁な上がり下がりは 60Hz に留まるより見苦しい」という観察からでした。反映：自動再投票の折りたたみに 6 言語の注意文（`s_autorevote_caution`：頻繁な戻しは上がり下がりが目立つことがあり 10 分 8 回・クールダウンで制限、下がり続けるならクールダウンを長く）を追加しました。出典は `docs/COLOROS.md`・`THIRD_PARTY.md`・リリースノートに記録しました。
- **v0.0.9 セキュリティ・パーサー・UI/UX 監査：** JSON パーサーをより厳格に（生の制御文字、`1e999` などの非有限数、後続のゴミ、重複キー、孤立サロゲート、全角数字を含む `\uXXXX` を拒否、絵文字・ハングルのサロゲートペアは正しく解釈、重複キーのエラー文は短縮）し、更新確認の JSON も `org.json` ではなくこのパーサーで読みます。`Vrr.clip` は孤立した上位サロゲートも残さず、`Vrr.mask` に Slack `xapp`/`xoxe`、Discord・Telegram ボットトークン、SendGrid、Hugging Face、Twilio、bcrypt ハッシュ、韓国の住民登録番号・固定電話・ハイフンなし携帯・区切ったカード番号を追加。`ColorOs.time` の `Instant` 範囲超過クラッシュ防止、`intOr` の `NaN`→0 誤読修正、`refreshDoctor` の root 状態スナップショット、点検履歴はロック内で読み取り専用リストとして公開、`Broker.set` のゲーム一覧をパッケージ allowlist（≤256）に整理、`Update.check` 例外時の `checking` 固定防止・sha256 16 進を `Locale.ROOT` に固定、`Pack` ハッシュも `Locale.ROOT`、`MainActivity` の言語変更時のコマンド再生成・空の結果文の整理・`Starter.LAST` 不在時のインデックス安全処理。**権限は 9 個のまま（追加なし）、`.github/workflows` 追加なし。**
- **最高レート特殊値 1 戦略（v0.0.2、既定オフ）:** `peak_refresh_rate=1`、`min_refresh_rate=1` を一部の ColorOS 16/17 機種の最高レート特殊値として使うオプション（Kangmori/Hz120Switch）。オンにする前に元の値を保存し、オンにした後に実際の有効モードを読み、オフにするとこの 2 値だけ元に戻します。ColorOS 17 の `SettingsObserver` が `120.00001`/`0` に戻すことがある旨をアプリに明記しています。
- **自動再投票:** 画面が点灯し補間中、現在のレートがパネル最大値の 75% を下回るとクールダウン後に再投票します。クールダウン 10/20/60/120 秒、電池 15% 未満（充電中を除く）、10 分に 8 回を超えると停止。検出と投票は `Broker`（adb シェル権限）内で動き、アプリが背面でも有効です。
- **リフレッシュレート設定:**
  - `force_pad_floor_fps`（global）: `0` = ColorOS 既定（アイドル 50Hz）、`60` = アイドル下限 60Hz。**このキーでアイドルレートは最大 60Hz までしか上がらず、120Hz 維持には使えません。**
  - `peak_refresh_rate`・`min_refresh_rate`・`user_refresh_rate`（system）: 0〜165（0 = 解除）。海外報告によると ColorOS 17 は `peak_refresh_rate` を 120.00001 に、`min_refresh_rate` が 60 を超えると 0 に戻すことがあります。アプリはこの制限を表示します。
  - `oplus_customize_screen_refresh_rate`（secure）: 0 自動 · 1 90 · 2 60 · 3 120（最大 7）。
  - 最初の適用時に元の値を保存し、**元の値に戻す**で書き戻します。
- **ゲームアシスタントのホワイトリスト:** ColorOS ゲームアシスタント（`com.oplus.games`）へゲームを追加し、ゲームごとのリフレッシュレート／性能モードを最大にすると役立つという**コミュニティ報告**です。公式文書や OPD2515 実機では未検証です。アプリからゲームアシスタントを直接開けます。

---

## 機能一覧

- **6 言語:** 한국어、English、简体中文、繁體中文、日本語、ไทย（SmoothOS/ColorOS の追加 UI はすべて 6 言語、設定で言語を選択可能。元の画面は韓国語/英語）。
- **純白/黒単色テーマ:** ライト `#FFFFFF`、ダーク `#000000`、システム追従。グラデーションや装飾オーブなし。
- **折りたたみ設定:** ホーム / 120Hz / 画質 / 実験 / 接続 / 情報 の長いまとまりを開閉。
- **アプリ内更新:** `WaraGe/SmoothOS` GitHub Releases API を確認、ダウンロード進捗、最大 3 回再試行、旧 APK を保持（`.prev`）、`.sha256` 検証、起動時ポップアップ ON/OFF。
- **診断要約・ログコピー:** モード（非 root/root）、`dumpsys oplus_vrr_service` の要点（TouchIdle switch、mEnable、mTimeOut、mLowestRate、ConfigSource）、`oplus_vrr_config.json` のキーと値、マウント状態、5 つのリフレッシュレート設定値、自動再投票の統計、バージョン・端末情報。シリアル、MAC、IP、Wi-Fi 名、メール、トークン、長い 16 進数、IMEI 風の数字は自動で伏せます。
- **設定バックアップ/復元 JSON:** テーマ、言語、更新ポップアップ、自動再投票、クールダウン、リフレッシュレート設定値。スキーマ、アプリ/パッケージ、項目ごとの型・範囲、制御文字、不明な項目、重複キー、長さ（64KB）を厳格に検証し、1 つでも誤れば全体を拒否します。
- **v0.0.2 セキュリティ・パーサー・UX 監査修正:** 診断マスクに PEM 秘密鍵、lowerCamelCase/`snake_case` の秘密キー、Bearer/Basic、Cookie/Set-Cookie、引用符付きの秘密値を追加。バックアップ JSON は負数・オーバーフロー・C0/C1 制御文字・サロゲートを拒否しエクスポート時にエスケープ。更新タグは `v`・`vv`・非文字列・`1e999`・桁過多を拒否し、バージョン比較はオーバーフローせず、GitHub の https URL だけを取得。360dp の狭い画面ではボタンを縦に並べて途切れないようにしました。
- **v0.0.3 セキュリティ・パーサー・UX 監査:** システム文字サイズの上限（本文/ダイアログ 1.25×、ボタン/チップ/入力 1.2×）、すべてのダイアログを純 `#FFFFFF`/`#000000` 不透明背景・高さ上限・スクロール本文・下部ボタン固定にしました。マスク拡大（`X-API-Key`、`MY_SECRET_KEY`、`Authorization` ヘッダー、JWT、`github_pat_` など）、dumpsys パーサーの Unicode 空白・部分一致・サロゲート対策、`parseActiveMode`/`serviceResult`/`parseDisplayDumpsys`/`News` の境界値修正、バックアップ JSON の U+2028/U+2029 エスケープ。
- **v0.0.4 セキュリティ・パーサー・UI/UX 監査:** **ReDoS 全数点検** — 42 種の 100〜200KB 敵対入力で `Vrr.mask`・`parseDumpsys`・`parseDisplayDumpsys`・`parseActiveMode`・`serviceResult`・`patch`/`parseBackup`・`News`・`Lang` がすべて線形時間（各 2 秒未満、合計 10 秒未満）であることを回帰テストで固定しました。監査で **実際の不具合 2 件** を発見・修正: ① 閉じていない `password="...` で `Vrr.mask` の引用符正規表現がスタックオーバーフロー → 占有量詞・非バックトラック方式に線形化、② `Vrr.serviceResult` が `Result: Parcel(` 接頭辞の多い入力で二次時間 → `indexOf` ベースの線形解析に置換。**更新の安全性:** HttpURLConnection の自動リダイレクトを無効にし全リダイレクトを GitHub ホスト allowlist（`downloadUrl`、最大 4 回）で検査、`.part`/`.dl`/旧版 `.prev`・`.apk` の残骸を整理、レシーバーの設定・`EXTRA_INTENT` を null 安全化。**UI:** 無効ボタンラベルと `Ui.Frames` に残っていた青緑グレーを純白/黒パレットに整理し、押下リップルをテーマ別（#FFFFFF 上では黒）に、`Ui.dialog`/`Ui.fold`/`SmoothOsTileService`/`attachBaseContext` の 1.25×/1.2× 上限とボタン折返しを再確認しました。
- **バックアップ JSON v0.0.4:** 任意フィールド `appRates`（パッケージ allowlist、rateId 1/2/3/4/7 のみ、解除 0 禁止、最大 128 件、重複キー拒否、ソート済みの決定的出力）を追加。このフィールドの無い旧バックアップも空リストで復元できます。
- **3 種のコマンド欄:** Windows CMD（`findstr`、引用符安全）、PowerShell、Shell — ワンタップコピー。
- **出典・ライセンス:** アプリ内で GPL-3.0、出典表示例外、同梱ソフトウェアの全文を表示。
- **アイコン:** 純黒背景 + 3 層フレーム補間モーション記号（adaptive `#000000` + foreground + legacy/round mipmap）。

---

## インストールと使い方

1. [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) から `SmoothOS-0.1.9.apk` を取得してインストール（Android 12 以上、arm64）。パッケージ名が元版と違うため並んでインストールできます。
2. 補間を使うには、アプリの**接続**ページでこの端末に登録（Wi-Fi + ワイヤレスデバッグ）するか、同じ端末の adb で接続します（元 v0.25 と同じ）。
3. **120Hz** ページで:
   - モードバッジ（一時 root/非 root）、TouchIdle、マウント状態、現在のレートを確認。
   - 一時 root なら **TouchIdle 解除 — 一時 root(su)** を開き、キー確認のあと適用/復元を押します。
   - 非 root なら **リフレッシュレート防御** で 120Hz 投票・自動再投票・設定値を使用。
   - 非 root では **アプリ別リフレッシュレート（非 root）** で選んだゲームや入力したパッケージに 120Hz/144Hz/90Hz/既定（解除）を指定し、画面上部の **実際の有効モード** で実際の結果を確認します。
   - 120Hz ページ最上部の **保存したアプリプリセットを再適用（N 件）** ボタンで、保存済みアプリ別レートを再起動後にまとめて再送できます。
   - 下の折りたたみにゲームアシスタント案内、診断、3 種コマンド、バックアップ/復元、テーマ・言語・更新、出典があります。

---

## ソースからビルド

必要なもの: JDK 17、Android SDK（`platforms/android-35`、`build-tools/35.0.0`）、Android NDK `r27c`、glslang `16.7`、Python 3（`numpy`、`Pillow`）、C++ コンパイラ。

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <keystore.jks> <password.txt>
bash tools/test.sh
```

- 署名鍵とパスワードはリポジトリ外に置いてください。本リポジトリに鍵は入っていません。
- `app/build.py` は `aapt2 link --java gen` で `R.java`（アイコン資源）を生成し、アプリのテスト（`NewsTest`、`VrrTest` など）を実行して `out/app/fgcontrol.apk` を作ります。
- テスト: 元の `tools/test.sh` + 新規 `app/test/VrrTest.java`（JSON パッチ、キー確認、dumpsys パーサ、設定値検証、コマンドインジェクション防御、バックアップスキーマ、自動再投票ルール、マスク、6 言語）。

---

## 正直な制限

- **実機未検証:** TouchIdle 解除、ソフトリブート後の保持、`service call oplusscreenmode` の shell 権限、`settings put` の反映、自動再投票の効果、ゲームアシスタント回避はすべて OPD2515 で未確認。
- **v0.0.2 未検証:** アプリ別リフレッシュレート（トランザクション 12）の shell 権限と実際の反映、`cmd display get-active-mode 0` のシェル出力、`peak/min_refresh_rate=1` 戦略の効果、`service call` の戻り値の解釈は OPD2515 で未確認です。
- **v0.0.3 未検証:** クイック設定タイルの動作・ラベル表示、対応リフレッシュレート検出、`dumpsys display` フィルター出力、全体投票とアプリ別指定の排他性、文字サイズ上限と新しいダイアログ表示は OPD2515 で未確認です。タイルはアプリが最後に送った投票だけを記憶します（自動再投票・再起動後の状態は別です）。
- **v0.0.4 未検証:** プリセットのワンタップ再適用とアプリ別の成功/拒否要約、`dumpsys SurfaceFlinger --timestats` の `displayRefreshRate` 出力形式、更新リダイレクト allowlist、42 種の ReDoS 回帰テストは OPD2515 実機で未確認です。
- **v0.0.5 未検証:** 実際の表示 FPS 測定 UI（[測定開始]→[結果を見る]→[測定オフ]）と timestats `-enable`/`-disable` の出力、ホーム画面ショートカット、再起動後バナー（`boot_id` 比較）、新しい `fpsVerdict` 判定は OPD2515 実機で未確認です。
- **v0.0.6 未検証:** 120Hz Doctor の 7 項目分類・`まずやること` ガイド・フィルター・マスク付きコピー、一覧検索とプリセット全消去、ADFR（`adfr`）表示は OPD2515 実機で未確認です。
- **v0.0.7 未検証:** `?` 用語ボタン・折りたたみ用語カードの配置（360dp・タブレット横向き）、`[現在の状態確認 4 行をコピー]`・`[Doctor の要対処項目だけコピー]`のクリップボード内容と PowerShell/CMD での実行、`PRIORITY_MEMC` の譲り合い・140 レベル強制ロック注意表示は OPD2515/PC で未確認です。優先度表と「ロック成功でも 60Hz」は海外報告です。
- **v0.0.8 未検証:** バックアップ復元 Diff プレビュー画面の 360dp・タブレット横向きの折り返し、前回点検時刻の表示と 24 時間判定、What's New バッジの配置と TalkBack で閉じた後のフォーカス移動、最高未満の peak/min 注意表示は OPD2515 で未確認です。最高未満固定の限界と 165Hz アイドル 33Hz は海外端末・アプリの報告です。
- **v0.1.0 未検証:** 自動再投票バックオフ（1→2→4→8 分・安定 60 秒で解除・時計巻き戻り処理）の実機効果、ワンタップ 120Hz 状態レポート、バックオフ状態行とリセットボタンの 360dp・タブレット横向きの折り返しと TalkBack、`lastRevoteHz` 表示は OPD2515 実機で未確認です。バックオフは補間ヘルパー（Broker）が動いている間だけ適用され、アプリを開き直すか補間を止めると状態は初期化されます。
- **v0.1.1 未検証:** Doctor 行タップのダイアログ（判定・根拠・用語・コピーコマンド）の 360dp・タブレット横向きのレイアウトと TalkBack、[レポートを共有] の Android 共有シートの動作・共有先アプリ、有効モードの注意表示、追加した用語 2 件は OPD2515 実機では未確認です。
- **v0.1.2 未検証:** アプリ一覧のフィルターチップ 3 つ（すべて/指定済み/未指定・件数）、`（未インストール）` 表示、0 件時の理由とリセットボタン、Doctor 要約バッジとタップでのフィルター切替の 360dp・タブレット横向きレイアウトと TalkBack、バッテリー温度（`ACTION_BATTERY_CHANGED` スティッキー放送）の読み取りと 40°C 発熱保護の注意表示は OPD2515 実機では未確認です。温度を読めないときは注意を表示せず、発熱の注意はバッテリー温度だけを見る保守的な案内です（熱ポリシー API 不使用・新権限なし）。`（未インストール）` は名前が見つからない場合のみで、プリセットは自動削除しません。
- **v0.1.3 未検証:** [未インストールのプリセットを整理（N 件）] ボタンと確認ダイアログ（最大 20 件＋ほか N 件）および削除動作、120Hz ページ状態要約の `バッテリー XX.X°C` 行と 40°C 発熱注意文、診断要約・統合レポートのバッテリー行は OPD2515 実機で確認前です。読めないときは `未確認` と表示し、40°C の基準は保守的な案内です。未インストールは名前が見つからない場合のみとし、インストール済みプリセット・全体投票・設定には触れません。
- **v0.1.4 未検証:** [発熱時に自動再投票を一時停止] トグル・120Hz ページ状態行・Doctor 4 行目の文・診断要約・統合レポート・復元 Diff の 360dp・タブレット横向きでの折り返しと TalkBack、sysfs `/sys/class/power_supply/battery/temp` の adb shell 読み取り権限と 40°C 以上での実際の一時停止・38°C 以下での再開は OPD2515 実機で確認前です。40.0/38.0°C は保守的な目安で、温度を読めないときは停止しません。アプリの表示は Broker `STATUS.thermalPaused`（未接続時はアプリのバッテリー読み取り基準）です。 v0.1.5: `dumpsys battery` フォールバックの出力形式（`temperature: NNN`）と asks スレッドの非同期読み取り、バッテリー行・診断要約・統合レポート・Doctor 4 行目の読み取り元表示と 360dp・タブレット横向きでの折り返しと TalkBack、用語説明の優先度参考表ダイアログの高さ・折り返しは OPD2515 の実機では未確認です。sysfs と dumpsys が両方失敗した場合、バッテリー温度は未確認のままで発熱一時停止はかかりません。
- **v0.1.6 未検証:** イベントタイムライン（最大 12 件・同じ状態は重複させない）・並び替えチップ 3 つ・再起動バナーの案内の 360dp / タブレット横向きレイアウトと TalkBack、実機で投票・自動再投票・発熱一時停止の移行/再開・有効モードの変化が正しく記録されるかは OPD2515 実機での確認前です。タイムラインはアプリを開いている間または診断実行中に観察した遷移だけを記録し、同じ状態が続くときは時刻だけ更新、12 件を超えると古いものから消します。起動直後の再試行の注意は海外 ColorOS 17 移植の観察を写したものです。
- **v0.1.7 未検証:** `[イベントを空にする（N 件）]` ボタンと確認ダイアログの 360dp / タブレット横向きレイアウトと TalkBack、実機での削除動作（点検履歴・プリセット・設定が保たれること）は OPD2515 実機での確認前です。`News.read` 最適化は 35,438 件の出力同値比較と JVM 計測によるもので、新しいマスク規則（Teams Webhook・Square・Sentry・GitLab デプロイトークン・Airtable PAT）は実機の診断文字列での誤検出・取りこぼしを確認していません。複数端末の `-s <シリアル>` 案内も文書観察を写したものです。
- **v0.1.8 未検証:** シリアル入力欄・エラー案内・`-s` 付きコマンドの 360dp / タブレット横向きレイアウトと TalkBack、PC で複数端末から対象を選びコピーしたコマンドを実行することは OPD2515 / PC での確認前です。シリアル allowlist・`withAdbSerial`・`maskBizNumbers` の 41,771 件同値比較と 6ms 計測は PC JVM の結果で、端末 ART の速度は別途測っていません。新しいマスク規則と `overridePeakRefreshRateIfNeed` の案内は合成入力・文書観察に基づきます。
- **v0.1.9 未検証:** シリアル `[クリア]` ボタン・1 行レイアウトの 360dp / タブレット横向きの折り返しと TalkBack、実際のタップ動作は OPD2515 実機で未確認です。`sortApps` の 40,000 件同等性と約 20ms→約 3ms は PC JVM の結果で、端末 ART の速度は別途測っていません。API 33 互換修正はコード・コンパイル・クラスのメソッド参照照合に基づくもので、Android 12/12L 実機・エミュレーターでは実行していません。新しいマスクパターンと上流エンジン 3 の案内は合成入力・Releases ページの観察に基づきます。
- **v0.0.9 未検証:** 変化の警告バッジ・最近の点検変化履歴カード・履歴クリア確認画面の 360dp・タブレット横向きの折り返しと TalkBack、非 root チェック 3 つ・自動再投票の注意表示、8KB 境界の復旧は OPD2515 実機で未確認です。スナップショットはアプリが診断を完了したときだけ記録され、非 root や dumpsys 失敗時は `mount`・`TouchIdle` が不明のまま比較から外れます。
- **非 root:** TouchIdle JSON 自体は切れません。`force_pad_floor_fps` はアイドル下限を最大 60Hz までしか上げられません。ColorOS 17 は `peak_refresh_rate` / `min_refresh_rate` を上書きする場合があります。
- **一時 root:** 完全再起動で bind-mount が外れ純正に戻ります。ソフトリブート中は画面が 10〜20 秒消えることがあります。キーが 1 つでも欠ければ適用を拒否します。
- **更新:** 認証なしの GitHub API 呼び出しは回数制限で 403 になる場合があります（アプリが理由を表示して再試行）。
- **PC インストーラー:** このリリースには APK のみで、元版の Windows インストーラーは含みません。

---

## 出典とライセンス

- **元版:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25**（エンジン 2）。
- **ライセンス:** **GPL-3.0-or-later**（[LICENSE](LICENSE)）+ **出典表示例外**（[LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)）。同梱ソフトウェアは [THIRD_PARTY.md](THIRD_PARTY.md)。保証はありません。
- **SmoothOS の改変:** パッケージ名 `local.fg.control` → `dev.warage.smoothos`、アプリ名 SmoothOS、0.1.4（versionCode 14）、新アイコン、ColorOS 17 TouchIdle 解除（キー確認・非破壊コピーパッチ・`nsenter -t 1 -m mount --bind`・ソフトリブート・ワンタップ `umount` 復元・診断）、非 root リフレッシュレート防御（120Hz 投票・クールダウン/電池/回数付き自動再投票・5 設定の読取/適用/復元・ゲームアシスタント案内）、6 言語 UI、純白/黒テーマ、折りたたみ設定、WaraGe/SmoothOS 自動更新、診断マスク、設定バックアップ/復元 JSON、CMD/PowerShell/Shell コマンドヘルパー。
  - v0.0.2: 非 root アプリ別リフレッシュレート（`oplusscreenmode` 12）、実際の有効モード検証（`cmd display get-active-mode 0`）、`service call` 戻り値の解釈、最高レート特殊値 1 戦略、360dp のボタン縦並び、マスク/バックアップ JSON/更新タグ監査修正。
  - v0.0.3: クイック設定 120Hz 投票タイル（`SmoothOsTileService`）、対応リフレッシュレート自動検出と非対応チップの無効表示、`dumpsys display` 診断、文字サイズ上限・純色ダイアログ監査、マスク／パーサー強化。
  - v0.0.4: アプリ別リフレッシュレートのプリセット永続保存と 120Hz ページ上部のワンタップ再適用（アプリ別成功/拒否要約、全体投票警告）、バックアップ JSON の任意 `appRates` フィールド（最大 128 件検証）、SurfaceFlinger timestats 表示レート診断とコマンド 3 タブ補強、更新確認 5 秒再試行・失敗理由診断・リダイレクト allowlist・一時ファイル整理、ReDoS 線形化（引用符付き秘密値の正規表現・serviceResult）と回帰テスト、純白/黒パレット整理。
  - v0.0.5: 120Hz ページの実際の表示 FPS 測定 UI（timestats 開始・結果表示・オフ、投票・有効モード・実際の表示 FPS の三者対照・判定）、ホーム画面ショートカット 3 種、新しい権限なしで `boot_id` を比べる再起動後プリセット再適用バナー（既定オフ）、`exec`/`Broker.shell`/`ask` のストリーム・タイムアウト・stderr・ビジーロック監査修正、timestats 小数境界・JSON 1MB 上限・`force_pad_floor_fps` エクスポート正規化・`Update.follow` 切断リーク修正。
  - v0.0.6: 120Hz Doctor のワンタップ状態チェックカード（7 項目の信号・まずやること・すべて/要対処フィルター・マスク付きコピー）、アプリ別プリセット一覧の検索・全消去、ADFR 表示、時計の巻き戻り・サロゲート・マスク漏れ・診断ロック・broker 漏れの監査修正。
  - v0.0.7: やさしい用語説明（? ボタン・6 言語・一行要点+注意）、Doctor 要対処項目と状態確認 4 行の専用 ADB スクリプト（コピー専用・非 root/su 分離・allowlist 検証）、PRIORITY_MEMC 優先度注意、マスク/ロック/UI 監査修正。
  - v0.0.8: バックアップ復元 Diff プレビュー・前回点検時刻・24 時間の再確認推奨・1 回限りの What's New バッジ、最高未満の設定キー注意、1MiB・versionCode 検証とマスク・broker・記録の監査修正。
  - v0.1.0: 自動再投票の指数バックオフ（1→2→4→8 分・安定 60 秒/手動投票/リセットで解除・時計巻き戻り安全）、ワンタップ 120Hz 状態レポート、再投票直後のレートを診断に記録（独自発掘）、マスク・テストトークン・UI 監査修正。
  - v0.1.1: Doctor 行ごとのワンタップ詳細・対処ダイアログ（判定・根拠・用語・コピー専用コマンド）、レポート共有（ACTION_SEND・マスク維持・新権限なし）、用語 2 件追加（補間ヘルパー/一時 root・有効モード）、有効モードの注意点（自主発掘）、監査修正。
  - v0.1.2: アプリ別プリセットのフィルターチップ（すべて/指定済み/未指定・件数・未インストール表示）、0 件時の理由とリセット、Doctor 要約バッジとフィルター件数の連動、バッテリー 40°C 発熱保護の注意（自主発掘）、監査修正（初回ビルドの Doctor フィルタークラッシュ・NaN・履歴競合・60Hz 最大値・チェックサム・単調時計・マスク）。
  - v0.1.3: 未インストールのアプリのプリセットだけを一括整理（確認一覧・最大 20 件＋ほか N 件、インストール済みプリセット・全体投票・設定は維持）、120Hz ページ・診断・統合レポートのバッテリー XX.X°C 1 行と 40°C 発熱保護の注意文（独自発掘）、監査修正（絵文字サロゲートペア保持・マスク拡大・タイル競合・ショートカット戻り値・表示状態の部分更新・インポート正規化・Error 時の busy 固定・Broker 可視性）。
  - v0.1.4: 発熱時に自動再投票を一時停止するトグル（既定オフ・40.0/38.0°C ヒステリシス・手動投票は常に可・温度未確認時は停止しない）、Broker の sysfs バッテリー温度読み取りと STATUS thermalPaused、120Hz ページ・Doctor 4 行目・診断・統合レポート・バックアップ JSON/Diff に反映、監査修正（Broker tell 固定・appops 漏れ、act/reread/applyBackup 固定、Slack ウェブフック・GitLab ランナートークン・X Bearer マスク、JSON 先頭 0）。
  - v0.1.5: Broker の dumpsys battery バッテリー温度フォールバック（Vrr.parseDumpsysBatteryTemp）と読み取り元（sysfs/dumpsys/broadcast）表示、ColorOS リフレッシュレート優先度参考表（用語説明・Doctor 4 行目、6 言語）、OTA 注意文（独自発掘）、監査修正（parseActiveMode フォールバックキーの語境界、マスク漏れ GOCSPX-・Shopify・Figma・Postman・Vault hvs.・age キー）。
  - v0.1.6: 最近の状態遷移イベントのタイムライン（ローカル最大 12 件・重複防止・診断カード/レポート/診断要約・Vrr.mask）、アプリ別プリセットの並び替えチップ（名前順/レート順/未インストール下へ、Vrr.sortApps）、起動直後の再試行の注意（独自発掘）、Vrr.mask の必要条件ガード最適化（敵対入力最大 ~310ms→数十 ms、ReDoS 7.6s→1.3s）、監査修正（exportBackup テーマ・言語検証、parseHistory/parseEvents スキーマ拒否、Broker バッテリーフォールバック世代競合）。
  - v0.1.7: 最近の状態遷移イベントの [イベントを空にする（N 件）]（件数表示の不透明確認ダイアログ、eventTimeline のみ削除）、正規表現を使わない線形 `News.read` パース（2 万行の敵対入力 約 80ms→数 ms、35,438 件で差 0）、Vrr.mask 追加（Square/Sentry/GitLab デプロイトークン/Airtable PAT/Teams Webhook）、監査修正（clipCodePoints 孤立サロゲート・イベント基準 EV_LOCK・MainActivity スレッド起動ガード）、複数端末 adb `-s <シリアル>` 案内（独自発掘）。
  - v0.1.8: 確認・復元コマンドの折りたたみに任意のデバイスシリアル (-s) 入力欄（厳格な allowlist、3 タブ・状態確認・Doctor 要対処・行別コマンドへ自動適用、不正値はエラーのみ表示、Vrr.cleanSerial/withAdbSerial）、Vrr.mask の事業者登録番号の線形スキャンと文字存在/連続長/電話形状ガード（敵対入力 約 55ms→約 6~15ms、旧実装との 41,771 件で 0 差）、独自発掘（dsk66625 overridePeakRefreshRateIfNeed の注意）、監査修正（looksLikeInjection の複数改行、clip/clipCodePoints の孤立ローサロゲート、Broker スレッド起動ガード、ColorOs.clearPresets null ガード、Vrr.mask glptt-/glsoat-・PlanetScale・Brevo xkeysib-）。
  - v0.1.9: コピー用コマンドのシリアル [クリア] コンパクトボタン (Vrr.hasSerialToClear)、Vrr.sortApps のキー事前計算 (Schwartzian transform、旧実装との 40,000 件 0 差、PC JVM 敵対入力 約 20ms→約 3ms)、独自発掘 (qoqoqi 0.25 配布ファイルだけエンジン 3 へ差し替え)、監査修正 (Android 12/12L の API 33 メソッド互換、Broker.ask 子プロセス漏れ、Vrr.mask New Relic・Grafana・SonarQube・RubyGems・Pinecone・Netlify・Azure AccountKey/Subscription-Key)。
  - v0.0.9: Doctor の状態変化検出・最近の点検変化履歴（最大 16 件・8KB 安全復旧・履歴クリア）、非 root 実践チェック 3 つ、自動再投票の注意（独自発掘）、JSON パーサー・マスク・更新・broker 監査修正。
- **外部の参考:** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)、[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)。これらのコードはシェーダーやエンジンに含まれていません。
- **追加の参考資料 (v0.0.2):** [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot)（ビルド別 `IOplusScreenMode` トランザクション表・`requestRefreshRateWithToken`・`setAppOverrideRefreshRate` 権限）、[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)（`peak_refresh_rate`/`min_refresh_rate=1` 最高レート特殊値とアプリ別指定）。いずれのコードも含まれていません。 · [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)
- **追加の参考資料 (v0.0.4):** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) の `dumpsys SurfaceFlinger --timestats` 検証手順（`displayRefreshRate`）、[TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) の SurfaceFlinger ベースのレート監視、[FloppyPuff/Framely](https://github.com/FloppyPuff/Framely) の ColorOS 17 `oplusscreenmode` 無トークン投票・アプリ別指定の説明、上流 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（更新確認 5 秒再試行と失敗理由記録）。原理のみ参考でコードは複製していません。
- **追加の参考資料 (v0.0.5):** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) の timestats 実測（タッチ中 120 fps → 離して 15 秒後 60 fps、このとき投票を送っても 60 のまま）、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) の `force_pad_floor_fps` スイッチ意味（0=50Hz、0 以外すべて=60Hz）と維持の限界、[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) が 60Hz を提供しない理由。原理のみ参考でコードは複製していません。
- **追加の参考資料 (v0.0.6):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) の ADFR 3.0 ハードウェア 1Hz 低下の記述と「実際の物理 `Display.Mode` で検証する」原則、[Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) の `oplus_vrr_config.json` キー一覧（`adfr_enable` を含む）、韓国の OPPO Find N6 投稿（[meeco.kr/mini/42550604](https://meeco.kr/mini/42550604)：タッチアイドル 2.5 秒後に非ホワイトリストアプリを 60Hz 固定、ゲームアシスタント登録アプリはホワイトリスト内）。原理のみ参考にし、コードはコピーしていません。
- **追加の参考資料 (v0.0.7):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0（70 レベルと 140 レベル強制ロック・発熱/AOD 無視の警告・物理 Display.Mode 検証）、[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)（PRIORITY_MEMC 70・発熱 80・アニメーション 90・AOD 121・指紋 130・RATING_TEST 140）、[Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)（50Hz 下限）。原理のみ参考、コードは未コピーです。
- **追加の参考資料 (v0.1.9):** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) v0.25（2026-12-27 公開、2026-12-28 に配布ファイルだけエンジン 3 へ差し替え — アプリのバージョンと名前は同じ）。
- **ソース:** [github.com/WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS) · 元版 [github.com/qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)

Android、OPPO、OPPO Pad Mini、ColorOS などの名称は各所有者の商標であり、本プロジェクトは各社と関係ありません。
