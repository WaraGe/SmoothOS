<div align="center">

# SmoothOS

[한국어](../README.md) | [English](README.en.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | **日本語** | [ไทย](README.th.md)

<img src="icon.png" width="140" alt="SmoothOS icon">

**Android 画面のフレーム間に新しいフレームを挿し込み、動きを滑らかにするフレーム補間アプリ**

オープンソースの [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（エンジン 6）をベースに、OPPO Pad Mini **OPD2515（ColorOS 17）** で最後のタッチ後に描画が 60Hz に落ちる **TouchIdle（OTI）** 問題を、**非 root（純正）**と**一時 root（su）**の 2 モードで解決します。

[![Latest release](https://img.shields.io/github/v/release/WaraGe/SmoothOS?label=release&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases/latest) [![Downloads](https://img.shields.io/github/downloads/WaraGe/SmoothOS/total?label=downloads&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases) [![Stars](https://img.shields.io/github/stars/WaraGe/SmoothOS?label=stars&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/stargazers) [![Issues](https://img.shields.io/github/issues/WaraGe/SmoothOS?label=issues&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/issues)<br>
[![Android SDK](https://img.shields.io/badge/Android%20SDK-31%2B%20%28minSdk%29%20%C2%B7%2034%20%28target%29-3DDC84)](../app/AndroidManifest.xml) [![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](../LICENSE) [![Device](https://img.shields.io/badge/OPPO%20Pad%20Mini-OPD2515-1F6F5C)](COLOROS.md) ![Languages](https://img.shields.io/badge/languages-6-555)

[**⬇ 最新版をダウンロード（SmoothOS-1.1.0.apk）**](https://github.com/WaraGe/SmoothOS/releases/latest) · [変更履歴（Releases）](https://github.com/WaraGe/SmoothOS/releases) · [アプリ内説明書（HTML）](../app/guide/사용설명서.html)

現在のバージョン **1.1.0**（versionCode 70） · パッケージ `dev.warage.smoothos` · 内蔵エンジン **SmoothEngine 8**

</div>

---

<div align="center">

### アプリ内説明書の画面プレビュー

アプリに同梱されている説明書（`app/guide/사용설명서.html`）の実際の画面ガイド画像です。

<table>
  <tr>
    <td align="center"><img src="../app/guide/app.png" width="420" alt="ホーム画面"><br><sub><b>ホーム</b> — いつオンにするか（オフ / 選んだゲームのみ / 常にオン）、ゲーム選択、ゲーム中のフレーム表示</sub></td>
    <td align="center"><img src="../app/guide/advanced.png" width="420" alt="画質と遅延"><br><sub><b>画質と遅延</b> — 優先する項目（自動 / 低遅延モード / 安定優先）、間隔を均等に、解像度を下げて処理</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/lab.png" width="420" alt="ラボ"><br><sub><b>ラボ</b> — 30fps のゲームを 120fps に、テストエンジンを先取り取得、自作エンジン（DLL）を許可</sub></td>
    <td align="center"><img src="../app/guide/settings.png" width="420" alt="接続"><br><sub><b>接続</b> — この端末に登録、USB デバッグ・Wi‑Fi・通知の状態、登録の有効期限</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/pair.png" width="420" alt="この端末で登録"><br><sub><b>この端末で登録</b> — 開発者オプション・USB デバッグ・Wi‑Fi・通知の 4 項目を確認し、設定でコードを入力</sub></td>
    <td align="center"><img src="../app/guide/engine.png" width="420" alt="テストエンジン"><br><sub><b>テストエンジン · エンジン DLL</b> — 新エンジンを先取り取得、自作エンジンを DLL ファイルで追加</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/about.png" width="420" alt="アプリ情報"><br><sub><b>アプリ情報</b> — 更新確認、意見送信（ログイン不要 · GitHub Issue）</sub></td>
    <td align="center"><img src="../app/guide/tool.png" width="420" alt="フレーム補間セットアップツール"><br><sub><b>PC セットアップツール</b> — USB 接続 · インストール · この端末に登録（推奨） · 端末で使用</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="../app/guide/notice.png" width="420" alt="ペアリングコード通知"><br><sub><b>ペアリングコード通知</b> — ペアリングコードを入力（6 桁のコード）</sub></td>
    <td align="center"><img src="../app/guide/fps.png" width="140" alt="フレーム表示"><br><sub><b>フレーム表示</b> — ゲーム中の実際の補間フレーム数を表示（例：119 fps · 元 118）</sub></td>
  </tr>
</table>

</div>

---

## 主な機能

| 機能 | 説明 |
|---|---|
| **フレーム補間** | **SmoothEngine 8**（上流 engine 6・7・8 ソース、実験室のエンジン選択 6・7・8）が画面のフレーム間に新しいフレームを挿し、ゲームや動画を滑らかにします。 |
| **120Hz 防衛** | 120Hz 投票（`service call oplusscreenmode`）、アプリ別リフレッシュレート指定とプリセット保存・ワンタップ再適用、60Hz に落ちたときの自動再投票。 |
| **TouchIdle 解除（一時 root）** | 元の `oplus_vrr_config.json` は書き換えず、コピーを `mount --bind` してからソフト再起動。ワンタップ復元、完全再起動で自動的に純正へ戻ります。 |
| **120Hz Doctor** | 接続・TouchIdle・マウント・実際の有効モード・設定値・投票の競合・実際の表示 FPS の 7 項目を信号機式に点検し、対処コマンドをコピーできます。 |
| **リフレッシュレートツール** | クイック設定タイルで 120Hz 投票をワンタップ、実際の表示 FPS 測定（SurfaceFlinger timestats）、リフレッシュレート設定値の読み取り/適用/復元、過熱時（40°C 以上）の自動再投票一時停止、設定バックアップ/復元 JSON、診断レポートのコピー・共有。 |
| **アプリ内更新** | GitHub Releases で新バージョンを確認 → SHA-256 検証 → インストール。6 言語（한국어·English·简体中文·繁體中文·日本語·ไทย）と純白/純黒テーマ。 |

### 非 root（純正）と一時 root（su）の比較

| できること | 非 root（純正） | 一時 root（su） |
|---|:---:|:---:|
| フレーム補間（SmoothEngine 8） | ✅ | ✅ |
| 120Hz 投票 · アプリ別リフレッシュレート | ✅ 補間ヘルパー経由で実行 | ✅ |
| 実際の有効モード確認 · 自動再投票 | ✅ | ✅ |
| リフレッシュレート設定値の読み取り/適用/復元 | ✅ | ✅ |
| TouchIdle（`oplus_vrr_config.json`）をオフにする | ❌ 読み取り専用パーティション | ✅ コピーを bind-mount + ソフト再起動 |
| ワンタップ復元 | — | ✅ `umount` + ソフト再起動 |

> **実機検証前です。** コードと JVM 単体テストのみ確認しており、OPD2515 で TouchIdle 解除・120Hz 投票・リフレッシュレート設定・自動再投票・ゲームアシスタント回避は確認していません。アプリ内にも同じ限界を表示します。

## 対応環境

| 項目 | 内容 |
|---|---|
| 端末 | OPPO Pad Mini **OPD2515**（ColorOS 17.0.1.201 CN01） |
| Android | Android 12 以上（minSdk 31）· arm64 |
| 補間の接続 | アプリの**接続**ページでこの端末を登録（Wi‑Fi + ワイヤレスデバッグ）するか、同じ端末の adb を使用 · **別途 Shizuku アプリは不要** |
| 一時 root | **任意** — 非 root だけでも補間とリフレッシュレート防衛は使用可能。TouchIdle 解除には su が必要 |
| 権限 | 9 個（下の折りたたみを参照） |

## インストールと使い方

1. [Releases](https://github.com/WaraGe/SmoothOS/releases/latest) から `SmoothOS-1.1.0.apk` をダウンロードしてインストールします。`.sha256` で整合性を確認でき、元のアプリとはパッケージ名が違うため並んでインストールできます。
2. **接続**ページでこの端末を登録（Wi‑Fi + ワイヤレスデバッグ）するか、adb で接続します。一時 root（su）があれば su で実行します。
3. **120Hz** ページで状態バッジ（一時 root/非 root）と TouchIdle・マウント・現在のリフレッシュレートを確認し、
   - 一時 root なら **TouchIdle 解除 — 一時 root（su）** の折りたたみで適用/復元を押します（先にキー検査結果が表示されます）。
   - 非 root なら **リフレッシュレート防衛** の折りたたみで 120Hz 投票・自動再投票・設定値を使い、**アプリ別リフレッシュレート指定（非 root）** の折りたたみでアプリごとに指定します。
4. 再起動後は **保存したアプリプリセットを再適用（N 件）** ボタンで、保存したアプリ別リフレッシュレートをまとめて送り直します。

> **グローバル ROM（OPD2516 など）：** ColorOS リフレッシュサービス（`oplus_vrr_service`）がない ROM では 120Hz 投票・アプリ別リフレッシュレート・TouchIdle 解除は動作せず、アプリが診断で案内します。

<details>
<summary><b>インストール前の準備 — 接続とワイヤレスデバッグ</b></summary>

1. タブレットの **設定 → タブレット情報 → ビルド番号** を 7 回押して開発者オプションを有効にし、**USB（またはワイヤレス）デバッグ** をオンにします。
2. アプリの **接続** ページで **この端末で登録** を開くと、開発者オプション・USB デバッグ・Wi‑Fi・通知の 4 項目がオンかどうかを表示します。
3. 通知を許可すると、設定画面に 6 桁の **ペアリングコード** が通知で表示され、そのコードをアプリに入力すると登録が完了します。登録後は接続が切れてもアプリが Wi‑Fi 上で自動的に再接続します。
4. PC がある場合は、同梱の **フレーム補間セットアップツール**（`app/guide/tool.png`）で USB 接続 → インストール → この端末に登録（推奨）の順に進められます。PC は必須ではありません。

</details>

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
<summary><b>よくある質問</b></summary>

- **root なしで TouchIdle を完全にオフにできますか？** いいえ。TouchIdle の設定は読み取り専用パーティションにあり起動時に一度だけ読まれるため、非 root では変更できません。代わりに 120Hz 投票・アプリ別リフレッシュレート・自動再投票で 60Hz への低下を防ぎます。
- **どの端末で動きますか？** OPPO Pad Mini **OPD2515**（ColorOS 17.0.1.201 CN01）基準です。`oplus_vrr_service` がないグローバル ROM（OPD2516 など）では 120Hz 関連機能が動作せず、診断がその旨を伝えます。
- **ソフト再起動するとどうなりますか？** 画面が 10〜20 秒消えることがありますが、アプリと設定はそのまま残ります。完全に電源を切るとマウントが外れて純正に戻り、**保存したアプリプリセットを再適用（N 件）** ボタンでプリセットをまとめて送り直します。
- **再起動後にアプリ別リフレッシュレートが消えました。** システムのメモリ状態なので再起動で初期化されます。120Hz ページの **保存したアプリプリセットを再適用（N 件）** を押すと保存値をまとめて再送します。
- **バッテリーが熱くなるとどうなりますか？** 過熱時の自動再投票一時停止トグル（既定 OFF）をオンにすると、40°C 以上では自動再投票だけが止まり、38°C 以下で自動再開します。手動投票・アプリ別指定・クイック設定タイルはいつでも使えます。
- **更新確認が 403 で失敗します。** GitHub API を認証なしで呼んでいるためです。しばらくして再試行してください。
- **元のアプリと一緒にインストールできますか？** パッケージ名が `dev.warage.smoothos` と違うため並んでインストールできます。
- **診断レポートを共有しても個人情報は安全ですか？** 診断・共有レポートはシリアル・MAC/IP・Wi‑Fi 名・メール・トークンなどを自動で伏せます。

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

変更履歴の全文は **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)** にあります。バージョン別の詳細は `docs/releases/` にもあります。

## ライセンス

**GPL-3.0-or-later**（[LICENSE](../LICENSE)） + **出典表示の例外**（[LICENSE-EXCEPTION.md](../LICENSE-EXCEPTION.md)） · 同梱ソフトウェア [THIRD_PARTY.md](../THIRD_PARTY.md) · ベース [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25（engine-3）。保証はありません。

Android、OPPO、OPPO Pad Mini、ColorOS は各所有者の商標であり、本プロジェクトはそれらと関係ありません。

---

<div align="center">

## 使用レビュー · ⭐ Star · 実機報告

<a href="https://github.com/WaraGe/SmoothOS/stargazers"><img src="https://img.shields.io/github/stars/WaraGe/SmoothOS?style=for-the-badge&label=%E2%AD%90%20Star&color=1F6F5C" alt="Star SmoothOS on GitHub" width="170"></a>

**端末で快適に動いたなら、⭐ Star をひと押しお願いします。**<br>
Star とレビューが、他の OPPO Pad Mini ユーザーがこのアプリを見つけてダウンロードする一番の助けになります。

</div>

| 残したいこと | 行き先 |
|---|---|
| 🐞 **バグ報告** — 落ちる・画面がおかしい・機能が動かない | [バグ報告](https://github.com/WaraGe/SmoothOS/issues/new?template=bug_report.yml) |
| 📱 **実機報告** — 動いた機能と惜しかった点 | [実機報告](https://github.com/WaraGe/SmoothOS/issues/new?template=device_report.yml) |
| 💡 **機能提案** — あったらいい機能 | [機能提案](https://github.com/WaraGe/SmoothOS/issues/new?template=feature_request.yml) |
| ⭐ **使用レビュー** — どのゲームで良かったか | [Issue を立てる](https://github.com/WaraGe/SmoothOS/issues/new) またはアプリ情報のフィードバック入口 |

Issue テンプレートが次の項目を順に尋ねます。

- **端末モデル** — OPD2515（ColorOS 17 · CN）/ OPD2516（グローバル ROM）/ その他
- **ColorOS · Android バージョン**、**SmoothOS バージョン**（versionCode）
- **エンジン** — ラボ → エンジン選択（SmoothEngine 6 · 7 · 8）
- **接続モード** — 非 root（純正）/ 一時 root（su）
- **診断レポート** — 診断ページ → **レポートをコピー・共有**（シリアル・MAC・IP・Wi‑Fi 名・メール・トークンは自動で伏せ字）

確認できた端末は上の **ユーザー確認端末** の表に追加されます。新しいバージョンに上げても同じ問題が続くかも教えていただけると助かります。
