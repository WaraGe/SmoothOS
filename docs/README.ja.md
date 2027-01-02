<div align="center">

# SmoothOS

[한국어](../README.md) | [English](README.en.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | **日本語** | [ไทย](README.th.md)

<img src="icon.png" width="160" alt="SmoothOS icon">

**Android 画面のフレーム間に新しいフレームを挿し込み、動きを滑らかにするフレーム補間アプリ**

オープンソースの [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（エンジン 3）をベースに、OPPO Pad Mini **OPD2515（ColorOS 17）** で最後のタッチ後に描画が 60Hz に落ちる **TouchIdle（OTI）** 問題を、**非 root（純正）**と**一時 root（su）**の 2 モードで解決します。

[**⬇ 最新版をダウンロード（SmoothOS-1.0.1.apk）**](https://github.com/WaraGe/SmoothOS/releases/latest) · [変更履歴（Releases）](https://github.com/WaraGe/SmoothOS/releases)

現在のバージョン **1.0.1**（versionCode 68） · パッケージ `dev.warage.smoothos` · 内蔵エンジン **SmoothEngine 3**

</div>

---

## 主な機能

- **フレーム補間** — **SmoothEngine 3**（上流 2026-12-28 エンジン 3 ソース）が画面のフレーム間に新しいフレームを挿し、ゲームや動画を滑らかにします。
- **120Hz 防衛** — 120Hz 投票（`service call oplusscreenmode`）、アプリ別リフレッシュレート指定とプリセット保存・ワンタップ再適用、60Hz に落ちたときの自動再投票。
- **TouchIdle 解除（一時 root）** — 元の `oplus_vrr_config.json` は書き換えず、コピーを `mount --bind` してからソフト再起動。ワンタップ復元、完全再起動で自動的に純正へ戻ります。
- **120Hz Doctor** — 接続・TouchIdle・マウント・実際の有効モード・設定値・投票の競合・実際の表示 FPS の 7 項目を信号機式に点検し、対処コマンドをコピーできます。
- **リフレッシュレートツール** — クイック設定タイルで 120Hz 投票をワンタップ、実際の表示 FPS 測定（SurfaceFlinger timestats）、リフレッシュレート設定値の読み取り/適用/復元、過熱時（40°C 以上）の自動再投票一時停止、設定バックアップ/復元 JSON、診断レポートのコピー・共有。
- **アプリ内更新** — GitHub Releases で新バージョンを確認 → SHA-256 検証 → インストール。6 言語（한국어·English·简体中文·繁體中文·日本語·ไทย）と純白/純黒テーマ。

## 対応環境

| 項目 | 内容 |
|---|---|
| 端末 | OPPO Pad Mini **OPD2515**（ColorOS 17.0.1.201 CN01） |
| Android | Android 12 以上（minSdk 31）· arm64 |
| 補間の接続 | アプリの**接続**ページでこの端末を登録（Wi‑Fi + ワイヤレスデバッグ）するか、同じ端末の adb を使用 · **別途 Shizuku アプリは不要** |
| 一時 root | **任意** — 非 root だけでも補間とリフレッシュレート防衛は使用可能。TouchIdle 解除には su が必要 |
| 権限 | 9 個（下の折りたたみを参照） |

## インストールと使い方

1. [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) から `SmoothOS-1.0.1.apk` をダウンロードしてインストールします。`.sha256` で整合性を確認でき、元のアプリとはパッケージ名が違うため並んでインストールできます。
2. **接続**ページでこの端末を登録（Wi‑Fi + ワイヤレスデバッグ）するか、adb で接続します。一時 root（su）があれば su で実行します。
3. **120Hz** ページで状態バッジ（一時 root/非 root）と TouchIdle・マウント・現在のリフレッシュレートを確認し、
   - 一時 root なら **TouchIdle 解除 — 一時 root（su）** の折りたたみで適用/復元を押します（先にキー検査結果が表示されます）。
   - 非 root なら **リフレッシュレート防衛** の折りたたみで 120Hz 投票・自動再投票・設定値を使い、**アプリ別リフレッシュレート指定（非 root）** の折りたたみでアプリごとに指定します。
4. 再起動後は **保存したアプリプリセットを再適用（N 件）** ボタンで、保存したアプリ別リフレッシュレートをまとめて送り直します。

<details>
<summary><b>一時 root（su）— TouchIdle 解除の仕組み</b></summary>

1. `/my_product/etc/oplus_vrr_config.json` の元ファイルは決して上書きしません。
2. 元ファイルに `touch_idle`・`hw_enable`・`sw_enable`・`touch_frame_change` の 4 キーがすべて存在し true/false かを先に検査し、1 つでも欠けるか型が違えば何も変えずに中止します。
3. 通過したらコピーで 4 つの値をすべて `false` にし、`nsenter -t 1 -m mount --bind` で PID 1 のマウント名前空間に接続します。元ファイルのコピーは `/data/local/tmp/smoothos/oplus_vrr_config.original.json` に保管します。
4. 読み戻して 4 キーがすべて `false` であるのを確認してから `setprop ctl.restart zygote`（ソフト再起動）を送ります。
5. **ワンタップ復元**は `nsenter -t 1 -m umount` の後にソフト再起動します。**完全再起動**でマウントが外れ純正に戻ります。

前提：Shark-en などの一時 root と KernelSU で SmoothOS を許可。root がなければボタンは無効になり、非 root モードで動作します。

</details>

<details>
<summary><b>非 root モードで使うコマンドと動作</b></summary>

- 120Hz 投票：`service call oplusscreenmode 4 i32 1 i32 3`（解除 `i32 0 i32 3`）。補間ヘルパー（adb シェル uid 2000）が接続されていれば root なしで実行します。
- アプリ別リフレッシュレート：`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`（rateId `1`=90Hz、`2`=60Hz、`3`=120Hz、`4`=144Hz、`7`=165Hz、`0`=解除）。システムのメモリ状態なので再起動で初期化され、保存したプリセットを再適用します。
- 実際の有効モード確認：`cmd display get-active-mode 0`（例：`120.00 Hz (Mode ID 1)`）。投票結果と実際の適用を分けて表示します。
- 5 種類のリフレッシュレート設定値（`force_pad_floor_fps`、`peak_refresh_rate`、`min_refresh_rate`、`user_refresh_rate`、`oplus_customize_screen_refresh_rate`）の読み取り/適用/復元、適用履歴とワンタップ取り消し。
- 自動再投票：補間中に 60Hz へ落ちると再び 120Hz を投票（クールダウン、バッテリー 15% 下限、10 分に 8 回まで、30 秒以内に 2 回で 1→2→4→8 分のバックオフ）。過熱時の一時停止トグル（既定 OFF、40°C 以上で停止・38°C 以下で再開）と省電力中の停止があります。
- 対応リフレッシュレートの自動検出（`Display.getSupportedModes`）、SurfaceFlinger timestats による実際の表示 FPS 測定、アプリプリセットの検索・フィルター・並び替え・未インストール整理、設定バックアップ/復元 JSON。
- クイック設定タイル `SmoothOS 120Hz 投票`、ホーム画面のアプリショートカット（120Hz ページ · アプリプリセット再適用 · 診断サマリーをコピー）、再起動後のプリセット再適用バナー。

</details>

<details>
<summary><b>権限と注意事項</b></summary>

- 権限は 9 個：`INTERNET`・`ACCESS_NETWORK_STATE`（更新確認）、`RECEIVE_BOOT_COMPLETED`（起動後のプリセット再適用案内）、`POST_NOTIFICATIONS`・`FOREGROUND_SERVICE`（PC なし登録時のペアリングコード通知）、`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`（バッテリー最適化の除外画面を開く）、`REQUEST_INSTALL_PACKAGES`（更新インストール画面）、`SYSTEM_ALERT_WINDOW`（リフレッシュレートウィンドウのタッチ領域）、`WRITE_SECURE_SETTINGS`（登録時にアプリが adb 経由で付与され、ワイヤレスデバッグを一時的にオンにするために使用）。
- **実機検証前です。** コードと JVM 単体テストのみ確認しており、OPD2515 で TouchIdle 解除・120Hz 投票・リフレッシュレート設定・自動再投票・ゲームアシスタント回避は確認していません。アプリ内にも同じ限界を表示します。
- 非 root では TouchIdle JSON をオフにできません（読み取り専用パーティション、起動時に一度だけ読み込み）。`force_pad_floor_fps` はアイドル下限を最大 60Hz までしか引き上げず、ColorOS 17 は `peak_refresh_rate`/`min_refresh_rate` を上書きすることがあります。
- 一時 root：完全再起動で bind-mount が外れ純正に戻り、ソフト再起動中は画面が 10〜20 秒消えることがあります。必要なキーが 1 つでも欠けると適用を拒否します。
- **グローバル ROM（OPD2516 など）：** ColorOS リフレッシュサービス（`oplus_vrr_service`）がない ROM では 120Hz 投票・アプリ別リフレッシュレート・TouchIdle 解除は動作せず、アプリが診断で案内します。
- 更新は GitHub API を認証なしで呼ぶため、リクエストが多いと一時的に 403 になることがあります（再試行を案内）。
- 診断レポートと共有内容はシリアル・MAC・IP・Wi‑Fi 名・メール・トークンなどを自動で伏せます。

</details>

<details>
<summary><b>ユーザー確認端末</b></summary>

<!-- 사용자 확인 시작: tools/feedback/devices.py -->
| 端末 | チップ | Android | 確認したバージョン | 報告 |
|---|---|---|---|---|
<!-- 사용자 확인 끝 -->

まだ OPD2515 実機確認前のため空です。元のフィードバックツール（`tools/feedback/devices.py`）がこの表を読み書きします。

</details>

<details>
<summary><b>自分でビルドする</b></summary>

必要なもの：JDK 17、Android SDK（`platforms/android-35`、`build-tools/35.0.0`）、Android NDK `r27c`、glslang `16.7`、Python 3（`numpy`、`Pillow`）、C++ コンパイラ。

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <key.jks> <password.txt>
bash tools/test.sh
```

署名キーはリポジトリの外に置いてください。仕組みは [HOW_IT_WORKS.md](HOW_IT_WORKS.md) · [BUILD.md](BUILD.md) · [COLOROS.md](COLOROS.md) にあります。

</details>

## 変更履歴

変更履歴の全文は **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)** にあります。

## ライセンス

**GPL-3.0-or-later**（[LICENSE](../LICENSE)） + **出典表示の例外**（[LICENSE-EXCEPTION.md](../LICENSE-EXCEPTION.md)） · 同梱ソフトウェア [THIRD_PARTY.md](../THIRD_PARTY.md) · ベース [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（engine-3）。保証はありません。

Android、OPPO、OPPO Pad Mini、ColorOS は各所有者の商標であり、本プロジェクトはそれらと関係ありません。
