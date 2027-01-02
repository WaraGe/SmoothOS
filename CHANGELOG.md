# 변경 내역

## 1.1.0 (2027-01-03)

`v1.0.2` 위에 업데이트할 수 있는 마이너 업데이트입니다(versionCode 70). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 실험실 엔진 선택기 — 상류 시험 엔진 7(목표 프레임)·8(NPU 보간) 이식
- **엔진 선택기**: 실험실의 `엔진` 항목에서 **6 · 안정(기본, 1.0.2와 동일)** / **7 · 시험(목표 프레임)** / **8 · 시험(NPU 보간)** 을 고릅니다. 기본값은 6 · 안정이며, 6에서는 목표 프레임과 NPU가 `mutes`로 꺼집니다.
- **engine 7**(상류 `engine-7`, 커밋 `e73cf9f`, 2026-12-31): 목표 프레임(`more`: 두 배로·60fps·120fps로 채우기, `sixty.hpp`·`FG_GOAL`) — 30~60fps 게임을 60/120fps 격자에 맞춰 채웁니다.
- **engine 8**(상류 `engine-8`, 커밋 `8ed2947`, 2027-01-02): NPU 보간(`npu/`, `libfgnpu.so`·`libfgnpu_skel.so`, `Npu.java`, `Overlay`) — 스냅드래곤 8 Gen 2 이상(Hexagon V73+)·Android 13 이상에서 GPU 대신 NPU로 보간하고, 없거나 실패하면 이유를 보여 주고 GPU로 이어서 보간합니다. DSP 프로그램은 zig 0.15.2로 빌드하며 Qualcomm SDK는 쓰지 않습니다.
- **실기기 호환성 판정**: OPD2515/OPD2516은 스냅드래곤 8 Gen 5(SM8845)·Adreno 829·Android 16으로 엔진 8의 NPU 요건(8 Gen 2 이상·Android 13 이상)을 이론상 충족합니다(실기기 미검증, 런타임에 NPU 세대를 묻고 실패 시 GPU 폴백).
- **이전 사용자 이전**: 1.0.2에서 ‘30fps 게임을 120fps로’를 켜 둔 사용자는 `Choices.migrateEngine`으로 자동으로 7 · 시험(‘120fps로 채우기’)으로 옮겨집니다.
- 상류 시험판 경고 문구를 선택기 옵션 설명에 넣고, 이상 시 6 · 안정 또는 [실험 기능 모두 끄기]로 되돌릴 수 있습니다.

### ② 프리셋 · 호환성 자가 진단
- **빠른 프리셋 원탭**: 안정 기본·고선명(sharp+dense)·저지연(lead=low)·절전(small+안정 우선)·목표 120fps(시험 엔진 7).
- **게임별 프리셋**: 고른 게임마다 프리셋을 지정하면, 그 게임이 앞에 있을 때만 엔진이 `FG_CHOSEN`에 덧씌워 보간합니다(`Presets.java`·`Overlay.java`·`Features.java`, Broker가 `Presets.sanitize`로 검증).
- **호환성 자가 진단 · 요약 복사**(120Hz Doctor): 기기 모델·Android/oplusrom, SoC/GPU, Vulkan, 최대/지원/활성 주사율·표시 FPS, VRR 서비스, 임시 루팅/ADB 도우미(Shizuku 미사용), 보호 창, TouchIdle, 엔진 선택·목표 프레임·NPU 스위치, NPU 요건 판정을 한 번에 진단해 `Vrr.mask`로 마스킹한 요약을 복사합니다(`Vrr.CompatIn`·`compatSummary`·`npuRequirement`).

### ③ 보안 · 안정성 보강
- `dataExtractionRules`(`app/res/xml/data_extraction_rules.xml`): Android 12+ 클라우드 백업·기기 간(D2D) 전송에서 5개 도메인 전체 제외. `usesCleartextTraffic="false"` 명시, `allowBackup="false"` 유지.
- 업데이트·엔진 다운로드 URL 규칙의 루프백 HTTP 거부 회귀 검사, `pm grant/revoke`·`appops set --user 0` 회귀 검사.
- 글로벌롬 `Disable system optimization` 스위치를 켜 둔 동안의 권한 검사 완화(`persist.sys.permission.enable=false`) 보안 주의를 등록 안내(Starter·PC Setup.cs)에 추가.
- **GuardWire v0.0.2 크래시 예방**: `Ui.window`의 시스템 바 모양 호출을 DecorView 우선 + null/예외 가드로 안전화하고, `MainActivity`·`PairActivity`·`GamesActivity`의 `Ui.window`/`applyWindowTheme` 호출을 모두 `setContentView()` 이후로 옮겼습니다.

### ④ 버전 · 테스트
- `versionName 1.1.0` · `versionCode 70` · `Update.VERSION = "1.1.0"` · `Vrr.VERSION_CODE = 70` · `engine.txt` number 8.
- 새 테스트: `sixty_test`·`intake_test`·`beat_test`(C++), `NpuTest`, `OptionsTest` 1,728조합(엔진 6·7·8), `VrrTest` v070.
- 6개 언어 `s_presets_*`·`s_game_presets_*`·`s_compat_*` 15개 키 추가, `g_smoothengine_name`(SmoothEngine 8)·`core`·`caveat`·`s_credit_engine`·`s_upstream_engine_note`·`s_whats_new_*`·`s_credit_text` 갱신.

### 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **30,606검사**(v1.0.2 30,334 → +272), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `OptionsTest` 1,728조합, `NpuTest` ok, C++ 테스트 + asan/ubsan, `api_check` ok(minSdk 31 · 15,992참조 · 182클래스), 6개 언어 448문장 · `88 plans equal`.
- 서명: 기존 키 v3-only(인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`), `zipalign -c 4` OK, `aapt2 dump badging`: versionCode `70` · versionName `1.1.0` · minSdk 31 · targetSdk 34, 권한 9개 유지.
- 실서명 APK: **1,606,186바이트 (1,606.19 KB · 1.61 MB)**, SHA-256 `ac7c00d5ea5368225abb8e689c9726316b1f2f757c689cd3f70a1060eab5ea78`.
- 실기기(OPD2515/OPD2516) 미검증: 기기 없이 코드·JVM·호스트 테스트만 확인했습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `1.1.0` · versionCode `70` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-1.1.0.apk` + `SmoothOS-1.1.0.apk.sha256`

## 1.0.2 (2027-01-03)

`v1.0.1` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 69). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로. 상류 엔진 최신 동향을 확인해 내장 엔진을 **SmoothEngine 6**(상류 `qoqoqi/android-frame-interpolation` engine 5·6, 2026-12-31)으로 올렸습니다.

### 바뀐 점

### ① 내장 엔진 SmoothEngine 3 → 6 (engine 5·6)
- **engine 5**: 날갯짓처럼 모양이 바뀌며 움직이는 물체가 통째로 사라지던 것을 줄였습니다. 마지막 탐색(`search4o`)과 `pick`의 `OVER`가 피사체를 지나 배경과 배경을 잇는 긴 벡터를 한 번 더 심사합니다(상류 PC 시험 장면 36번 중 8번 → 3번). `motion/shaders/search.comp`·`pick.comp`·`motion/mplan.py`·`live/java/Plan.java`에 반영.
- **engine 6**: 여러 움직임 정제 단계에서 같은 가림 비용이 중복 누적되어 정상 움직임이 정지로 뒤집히던 오류를 고쳤습니다(상류 #77, `pick.comp`). 상류도 일반판 실기·실제 게임·전력은 확인하지 못했습니다.
- **실험실 화질 스위치 두 개 추가**(처음엔 꺼짐, `live/engine.txt`·`Options.java`·`engine.hpp`·`motion/build_shaders.py`): **또렷하게 그리기**(`sharp`, `FG_SHARP`, `mid_sharp_frag`, Odin3 1080p 한 장에 약 0.9ms 더, 가장자리 가는 테두리가 보이면 끄기)와 **작은 화면 촘촘히 찾기**(`dense`, 720p 이하에서 분석 단계 한 단계 추가, 720p에서 약 0.9ms 더, 장면에 따라 나빠질 수 있음, 720p보다 큰 화면은 변화 없음).
- **상류 시험 엔진 제외**: 시험 엔진 7(목표 프레임: 두 배로·60fps·120fps로 채우기, 2027-01-01)과 시험 엔진 8(NPU로 보간: 스냅드래곤 8 Gen 2 이후·안드로이드 13 이상, 2027-01-02)은 아직 시험판이고 실제 게임에서 충분히 확인되지 않아 넣지 않았습니다. Glossary `smoothengine` 주의문·출처·라이선스(`s_credit_engine`, `s_upstream_engine_note`) 6개 언어에 적었습니다.
- `live/engine.txt`의 `number`를 6으로 올려 앱 안 표시가 **SmoothEngine 6**이 됩니다. `app/plans.py`·`PlanTest`·`OptionsTest`가 dense 계획까지 `motion/mplan.py`와 바이트 대조합니다(`88 plans equal`).

### ② 버전·테스트
- `versionName 1.0.2` · `versionCode 69` · `Update.VERSION = "1.0.2"` · `Vrr.VERSION_CODE = 69`
- 6개 언어 `g_smoothengine_name`·`g_smoothengine_core`·`g_smoothengine_caveat`·`s_credit_engine`·`s_upstream_engine_note`·`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text`를 갱신.
- `VrrTest` v069: `live/engine.txt`의 `number 6`·`sharp`/`dense`, `Options`의 `FG_SHARP`·dense 계획, `Plan`의 `search4o`/`range`/`dense`, `mid.comp`의 `SHARP`·`mid_sharp_frag`, `engine.hpp`의 `FG_SHARP`, 6개 언어 Glossary(`SmoothEngine 6`·engine 5/6 서술·시험 엔진 7/8 제외 안내)와 credit을 단언합니다.

### 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **30,214검사**(v1.0.1 30,095 → +119, 신규 `v069` 블록), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31 · 15,480참조 · 178클래스), 6개 언어 448문장 · `88 plans equal`(dense 포함) · 옵션 192조합.
- 서명: 기존 키 v3-only(인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`), `zipalign -c 4` OK, `aapt2 dump badging`: versionCode `69` · versionName `1.0.2`, 권한 9개 유지.
- 실서명 APK: **1,159,210바이트 (1,159.21 KB · 1.16 MB)**, SHA-256 `cc416fa55bd23a4bd694e21434cc0a280fe5332fb663ef2fd2726655c50fb7d7`.
- 라이브 확인(2027-01-03 00:35 KST): 공개 `releases/latest` = `v1.0.2` Latest(release id `507768348`, draft false·prerelease false, 자산 `SmoothOS-1.0.2.apk` 자산 id `990434808`·1,159,210바이트·API digest `sha256:cc416fa55bd23a4bd694e21434cc0a280fe5332fb663ef2fd2726655c50fb7d7`, `SmoothOS-1.0.2.apk.sha256` 자산 id `990434811`·84바이트). 실제 `https://github.com/WaraGe/SmoothOS/releases/download/v1.0.2/SmoothOS-1.0.2.apk` → 302, `Location` 947자(`?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) → 내려받은 파일 1,159,210바이트·SHA-256 `cc416fa5…fb7d7` = `.sha256` 자산 내용 = API digest.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `1.0.2` · versionCode `69` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-1.0.2.apk` (1,159,210바이트 · 1,159.21 KB · 1.16 MB) + `SmoothOS-1.0.2.apk.sha256`
- SHA-256: `cc416fa55bd23a4bd694e21434cc0a280fe5332fb663ef2fd2726655c50fb7d7`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)
- 이전 버전: `v1.0.1` (versionCode 68) → `v1.0.2` (versionCode 69) 업데이트 가능

## 1.0.1 (2027-01-02)

`v1.0.0` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 68). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 권한 명령에 `--user 0` 명시 (`Adb`, `Broker`)
- `Adb.Cmd.GRANT_SETTINGS`: `pm grant --user 0 <pkg> android.permission.WRITE_SECURE_SETTINGS 2>&1`로 현재 사용자(0)를 명시합니다.
- `Broker` 시작 시 `appops set --user 0 <pkg> SYSTEM_ALERT_WINDOW allow`, 등록 해제 시 `pm revoke --user 0 <pkg> android.permission.WRITE_SECURE_SETTINGS`와 `appops set --user 0 <pkg> SYSTEM_ALERT_WINDOW default`로 세 명령 모두 `--user 0`을 붙입니다.

### ② ColorOS 내수롬·글로벌롬 권한 안내 (`Starter`, PC `Setup.cs`, 한국어·영어)
- 권한 거부 안내를 "개발자 옵션에서 'USB 디버깅(보안 설정)'과 '권한 모니터링 사용 안 함'을 켜고 다시 등록"으로 정리하고, ColorOS 16 이상(글로벌롬)은 이 스위치가 'Disable system optimization'(시스템 최적화 사용 안 함)으로 이름이 바뀌어 숨겨져 있을 수 있다는 안내를 추가했습니다.
- 해결 순서: 시스템 언어를 English로 바꾼 뒤 설정 검색에서 'Disable system optimization'을 찾아 켜고(확인 창에서 'Turn on anyway'), 언어를 되돌립니다.
- PC 설치 도구(`app/pc/Setup.cs`)에도 같은 한국어·영어 안내를 넣고, 기존의 '등록하지 않아도 지금 USB로 연결' 안내는 유지했습니다.

### ③ 버전·테스트
- `versionName 1.0.1` · `versionCode 68` · `Update.VERSION = "1.0.1"` · `Vrr.VERSION_CODE = 68`
- 6개 언어 `s_whats_new_title`·`s_whats_new_1`·`s_credit_text`를 v1.0.1로 갱신.
- `VrrTest` v068: `Adb`의 `pm grant --user 0`, `Broker`의 `pm revoke --user 0`·`appops set --user 0` 2곳(총 3곳)과 이전 무사용자 명령이 사라졌는지, `Starter`·`Setup.cs`의 ColorOS 내수롬·글로벌롬 문구(한국어·영어)와 이전 문구 제거를 단언합니다. 기존 검사 전체 통과.

### 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **30,095검사**(v1.0.0 30,014 → +81, 신규 `v068` 블록), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31 · 15,477참조 · 178클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`), `zipalign -c 4` OK, `aapt2 dump badging`: versionCode `68` · versionName `1.0.1`, 권한 9개 유지.
- 실서명 APK: **1,138,584바이트 (1,138.58 KB · 1.14 MB)**, SHA-256 `fe512431b295198b9caf28bd8566d8968dc788e1ceadf492bc3fcd35705e3e07`.
- 라이브 확인(2027-01-02 22:27 KST): 공개 `releases/latest` = `v1.0.1` Latest(release id `507646426`, draft false·prerelease false, 자산 `SmoothOS-1.0.1.apk` 자산 id `989826128`·1,138,584바이트·API digest `sha256:fe512431b295198b9caf28bd8566d8968dc788e1ceadf492bc3fcd35705e3e07`, `SmoothOS-1.0.1.apk.sha256` 자산 id `989826126`·85바이트). 실제 `https://github.com/WaraGe/SmoothOS/releases/download/v1.0.1/SmoothOS-1.0.1.apk` → 302, `Location` 953자(`?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) → 내려받은 파일 1,138,584바이트·SHA-256 `fe512431…e3e07` = `.sha256` 자산 내용 = API digest.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `1.0.1` · versionCode `68` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-1.0.1.apk` (1,138,584바이트 · 1,138.58 KB · 1.14 MB) + `SmoothOS-1.0.1.apk.sha256` (85바이트)
- SHA-256: `fe512431b295198b9caf28bd8566d8968dc788e1ceadf492bc3fcd35705e3e07`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)
- 이전 버전: `v1.0.0` (versionCode 67) → `v1.0.1` (versionCode 68) 업데이트 가능

## 1.0.0 (2026-12-31)

`v0.6.6` 위에 업데이트할 수 있는 **최종 정식 메이저 릴리스**입니다(versionCode 67). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로. 새 기능 나열보다 전체 코드·UI·로직의 마지막 전수 감사와 마감 다듬기에 집중했고, v0.6.7 후보 3건을 모두 담았습니다.

### 바뀐 점

### ① 차단된 대기 파일 삭제 뒤 [업데이트 확인] 재확인 제안 (`UpdateHistory`, `MainActivity`) — v0.6.7 후보 1
- `UpdateHistory.afterDeleteRecheck(wasBlocked, deleted)` — 차단된(InstallCheck 서명·다운그레이드·패키지, minSdk가 기기 API보다 높음, 설치본과 같은 versionCode) 대기 APK를 `[파일 지우기]`로 **실제로 지웠을 때만** true. 좋은 파일을 지웠거나 삭제가 실패하면 아무것도 묻지 않습니다.
- `UpdateHistory.afterDeleteRecheckBody(wasBlocked, deleted)` — 6개 언어 `s_after_delete_recheck_body`(제안 창 본문, `[업데이트 확인]`을 이름으로 부름), 제안이 없으면 빈 값.
- `MainActivity.deletePendingApkNow` — 삭제 전에 `Update.pendingApkVersion`·`pendingApkMeta`·`installBlockedReason`·`installedVersionCode`로 차단 여부를 기억하고, 삭제·토스트·`refresh()` 뒤 `Ui.dialog`로 `[업데이트 확인]` · `[닫기]` 제안 창을 띄웁니다. `[업데이트 확인]`은 카드 버튼과 같은 빠른 연타 가드를 거쳐 `Update.check(this, onActivity(MainActivity::refresh))`를 실행(`runUpdateCheckAgain`). 업데이트 팝업의 차단 상태 `[파일 지우기]` 바로가기에서도 같은 흐름으로 이어집니다.

### ② 진단 보고서에 대기 APK 설치 차단 사유 줄 (`UpdateHistory`, `MainActivity`, `Vrr`) — v0.6.7 후보 2
- `UpdateHistory.pendingBlockReportLine(blockReason)` — `설치 차단: 이 파일은 설치할 수 없어요 · 서명 불일치 — [파일 지우기]로 지우고 공식 릴리스를 다시 확인해 주세요.`(6개 언어 `s_report_pending_block`, `InstallCheck.shortKey`의 짧은 사유). `OK`·빈 값·`minsdk`·`same`은 빈 값 — minSdk 초과·같은 versionCode는 기존 설치 전 안내 줄(`pendingCompatNotice`)이 담당해 한 원인을 두 번 적지 않습니다. 새 키를 늘리지 않고 기존 `s_pending_delete_hint` 문구 흐름을 그대로 씁니다.
- `Vrr.StatusIn.pendingBlock` + `Vrr.stateReport` 한 줄 추가(`clip(clean(...), 200)` — 줄바꿈 주입은 한 줄로 접힘). `MainActivity.reportInputs`가 대기 APK가 있을 때 `Update.installBlockedReason`으로 채웁니다.

### ③ 저장 공간 스캔 상한 정직 표시·오래된 것 우선 정리 (`UpdateStorage`, `MainActivity`) — v0.6.7 후보 3
- `UpdateStorage.ScanResult`(목록 + `truncated`) · `scanResult(File, String, long)` — 이제 후보(`SmoothOS-*.apk.idsig`/`.apk.part`)를 이름만으로 먼저 모은 뒤, 512건을 넘으면 `entryMtimeNoFollow`(NOFOLLOW mtime, 읽지 못하면 `Long.MAX_VALUE`로 맨 뒤)와 이름 순으로 **오래된 것 512건만** 검사합니다. 이름 필터 선행·후보만 계수(v0.6.6)와 `if (++seen > MAX_SCAN_FILES) break;` 구조는 그대로.
- `scan(...)`·`ScanCache.scan(...)`는 종전 시그니처와 반환(목록 동일 인스턴스)을 유지하고, `ScanCache.scanResult(...)`·`ScanCache.lastTruncated()`가 상한 도달을 알립니다(`invalidate()`가 초기화).
- `truncatedNote()` = `512건까지만 검사(오래된 것 우선)`(6개 언어 `s_update_storage_truncated` · `%1$d = MAX_SCAN_FILES`) · `withTruncatedNote(line)` · 5인자 `spaceLine(..., truncated)` · 3인자 `cleanButtonA11y(..., truncated)` — 카드 캡션·TalkBack·진단 보고서 저장 공간 줄이 상한에 걸린 512를 전체로 착각하게 두지 않습니다. 4인자/2인자 옛 시그니처는 그대로 동작합니다.

### ④ 글로벌롬(OPD2516) 안전 확인·6개 언어 실패 문구 (`Vrr`, `ColorOs`, `MainActivity`)
- `Vrr.serviceNotFound(String)` — `dumpsys` 응답이 `Can't find service` · `Cannot find service` · `service not found` · `oplus_vrr_service … not found`일 때만 참. 빈 응답·권한 거부는 서비스 없음의 증거로 보지 않습니다.
- `ColorOs.serviceMissing` / `vrrServiceMissing()` — `dumpsysVrr()`가 broker·su·직접 실행 각 경로에서 위 신호를 실제로 받았을 때만 세우고, 진단 요약에 `이 ROM에는 ColorOS 주사율 서비스(oplus_vrr_service)가 없습니다 — 120Hz 투표·앱별 주사율·TouchIdle 해제는 동작하지 않고, 보간과 읽기 전용 진단만 안전하게 동작합니다.` 한 줄을 더합니다.
- `Vrr.StatusIn.romUnsupported` + `s_report_rom_unsupported`(6개 언어) — 통합 상태 보고서에도 같은 안내. 서비스가 응답하는 기기(OPD2515·OPD2516 모두)에서는 나오지 않습니다.
- TouchIdle 적용·복원 실패 문구를 한국어 전용(`Lang.ko`)에서 6개 언어로 옮겼습니다: `s_apply_no_config` · `s_apply_bad_patch` · `s_apply_mount_failed` · `s_apply_readback_failed` · `s_apply_not_applied`, 소프트 리부팅 실패는 기존 `s_reboot_bad` 재사용. 글로벌롬 영어 사용자에게 한국어 오류가 뜨던 문제를 없앴습니다.

### ⑤ 심층 감사
- **ColorOs `dumpsysVrr` 빈 응답 오탐 방지:** 처음 구현은 빈 응답이면 바로 서비스 없음으로 봤는데, helper 미연결·비루팅에서 권한 거부만 나도 글로벌롬으로 오안내하게 되어 시스템이 명시적으로 서비스 없음을 말한 경우로만 한정했습니다(v1.0.0 테스트가 빈 값·권한 거부·정상 dumpsys를 모두 거짓으로 고정).
- **`entryMtimeNoFollow` 정렬 안전성:** 읽을 수 없는 항목은 `Long.MAX_VALUE`로 정렬 뒤로 밀어, 상한에 걸릴 때 읽지 못한 파일이 "가장 오래된 것"으로 선택되는 일을 막았습니다. 링크도 NOFOLLOW로 링크 자신의 mtime을 읽습니다.
- **스캔 캐시 플래그 수명:** `ScanCache.invalidate()`가 `lastTruncated`를 함께 지우고, 캐시 적중 시에도 `cached.truncated`를 다시 반영해, 정리 직후 옛 상한 안내가 한 프레임 남지 않습니다.
- **기존 v0.4.8 빠른 연타 가드 계약 유지:** `runUpdateCheckAgain`의 가드는 `Update.busy || Update.checking` 순서로 써서 `MainActivity`의 `if (Update.checking || Update.busy) return;` 개수(2)를 바꾸지 않았습니다.
- **십진 단위·UI 규칙 유지:** `KB`/`MB`/`GB`/`TB` 십진 표기만 사용, 순수 화이트/블랙 단색 배경, 선명한 반투명 크리스탈 유리 탭바, `@leem0gi` 여백(8·16·24 dp)·48 dp 터치·8 dp 간격, 원형 `ⓘ`/`×` + 아코디언 헤더 전체 탭, 날짜·시간·숫자 직접 편집·범위 밖 차단, 6개 언어·README 전환 링크 그대로 확인했습니다.

### ⑥ v1.0.0 최종 정리
- 버전: `versionName 1.0.0` · `versionCode 67` · annotated tag `v1.0.0`, 제목 `새 소식 · v1.0.0`, credit 마지막 줄에 v1.0.0 요약 추가(6개 언어, 태국어 `join2` 분할 유지).
- README 6개 언어(한국어·English·简体中文·繁體中文·日本語·ไทย): 현재 버전 1.0.0·versionCode 67·`SmoothOS-1.0.0.apk`, v1.0.0 기능 불릿·미검증 불릿·변경 내역 불릿 추가, 6개 언어 전환 링크 유지. `docs/releases/v1.0.0.md` 신규, `docs/COLOROS.md` v1.0.0 섹션.
- `CHANGELOG.md` 1.0.0 섹션을 추가하고, 이전 버전들의 십진 `KB`/`MB` 표기와 6개 언어 README 전환 링크를 다시 확인했습니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **30,014검사**(v0.6.6 29,689 → +325, 신규 `v067`·새 Lang 키 10개 포함), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31, 15,477참조 · 178클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging`: `dev.warage.smoothos` versionCode `67` · versionName `1.0.0`, 권한 9개 유지.
- 실서명 APK: **1,138,584바이트 (1,138.58 KB · 1.14 MB)**, SHA-256 `64dd773fdb8e7acda5b23d9606a86ad9b746b534a29f2e89e85fbba8f1db511c`.
- `/workspace/downloads/SmoothOS-1.0.0.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-1.0.0.apk: OK`.
- 라이브 프로브(2026-12-31 11:58 KST): 공개 `releases/latest`: `v1.0.0` Latest(release id `504834065`, draft false·prerelease false, 자산 `SmoothOS-1.0.0.apk` 1,138,584바이트(1,138.58 KB · 1.14 MB), 자산 id `975569062`, API `digest` `sha256:64dd773fdb8e7acda5b23d9606a86ad9b746b534a29f2e89e85fbba8f1db511c` · `SmoothOS-1.0.0.apk.sha256` 85바이트, 자산 id `975569118`, asset digest `sha256:9c298b3f56ad1e4d7097750c72a6842a553d70957b9583264664bafdf8c5fc41`). **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v1.0.0/SmoothOS-1.0.0.apk` → 302, `Location` **945자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadUrl`/`Vrr.downloadRedirect` 통과(max 2048). `.sha256` 자산 값 = API digest = 내려받은 파일 SHA-256 = `64dd773f…db511c`. 실제 `UpdateFeed.downloadWithRetries` 다운로드 200·1,138,584바이트·시도 1회·`atBytes` 70조각·진행 이벤트 59개·`atBucket` 11회·`isIntactApk` true·`newer(1.0.0, 0.6.6)` true.
- **라이브 프로브의 v1.0.0 기능 확인(같은 실행, 빌드 산출물 `out/v100/classes` 기준):** `afterDeleteRecheck` true·true → true, true·false / false·true → false, 본문에 `[업데이트 확인]` 포함·안내 없을 때 빈 값; `pendingBlockReportLine` 서명 불일치 → `설치 차단: 서명 불일치 — [파일 지우기]로 지우고 공식 릴리스를 다시 확인해 주세요.`, OK·same → 빈 값, `stateReport` 포함·기본 입력은 생략; `serviceNotFound` `Can't find service`·`service not found`·`oplus_vrr_service: not found` true, 권한 거부·빈 값·정상 dumpsys false, `romUnsupported` 보고서 줄 포함·기본 생략; `scanResult` 513건 → truncated true·512건(가장 오래된 `9.000` 포함·최신 `9.512` 제외), `ScanCache.lastTruncated` true → `invalidate()` 뒤 false, `clean` 512건 삭제·최신 1건 생존, `entryMtimeNoFollow` 최신 mtime 1512000·없는 경로 `Long.MAX_VALUE`; `spaceLine` 캡 노트 `512건까지만 검사(오래된 것 우선)` 부착·`cleanButtonA11y` 동일, 2인자/3인자 일치; 6개 언어 title `1.0.0`·what's new 폭(최대 2615≤2624 dp)·새 키 10개·credit `v1.0.0`/`VrrTest v067`/새 심볼 모두 true; `Vrr.VERSION_CODE` 67.
- **실기기 미검증:** 위 변경은 JVM 검사·소스 계약·컴파일·서명·라이브 프로브 기준이며 OPD2515/OPD2516(ColorOS 17) 실기기에서 직접 확인하지 않았습니다. 차단 파일을 지운 뒤 [업데이트 확인] 제안 창의 실제 흐름과 줄바꿈, 진단 보고서 설치 차단 사유 줄, 512건 초과 시 오래된 것 우선 정리·안내 문구, OPD2516 글로벌롬에서 `oplus_vrr_service` 응답 유무와 6개 언어 TouchIdle 실패 문구, 0.6.6 → 1.0.0 실기기 업데이트 마이그레이션은 미검증입니다.

## 0.6.6 (2026-12-30)

`v0.6.5` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 66). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① [파일 지우기]와 동반 `.idsig` 정리 통합 (`Update`, `UpdateStorage`) — v0.6.5 후보
- `[파일 지우기]`가 대기 APK를 지우면 그 파일 자신의 동반 `<대기>.apk.idsig`도 함께 지웁니다(`UpdateStorage.deletePendingIdsig`: `safePendingName` 통과 + 부모 디렉터리 필요, NOFOLLOW — 링크는 링크만 지우고 대상 보존, 디렉터리·특수 파일은 그대로, 없는 `.idsig`는 삭제 성공으로 침). 다른 버전의 `.idsig`는 건드리지 않고 `[오래된 파일 정리]` 몫으로 남깁니다(대기 파일 own-only). APK 자체가 아직 남아 있으면 동반 파일도 남깁니다(`Update.deletePendingApk`).
- `MainActivity.deletePendingApkNow`가 삭제 뒤 `storageScanCache.invalidate()`로 1초 캐시를 비워 다음 갱신에 바로 반영합니다.

### ② 저장 공간 스캔 비용 절감·진단 노출 (`UpdateStorage`, `MainActivity`, `Vrr`) — v0.6.5 후보
- **`UpdateStorage.ScanCache`:** 카드의 초당 갱신이 매번 `listFiles`하던 `UpdateStorage.scan`을 디렉터리 자신의 mtime(`dirMtimeNoFollow`, NOFOLLOW · 디렉터리 아님 · 링크 → -1)과 1초 스로틀(`SCAN_THROTTLE_MS = 1000`) 캐시로 감쌉니다. 같은 디렉터리 · 같은 대기 파일 이름 · 같은 mtime이고 마지막 스캔에서 1초가 지나지 않았을 때만 캐시를 돌려주고, 이름 · mtime 변경, 시각 역행, `invalidate()`, 1초 경과에는 다시 스캔합니다. `cleanStaleUpdateFiles` · `deletePendingApkNow`가 정리 뒤 캐시를 무효화합니다.
- **진단 보고서 한 줄(잔존 건수·십진 크기):** 통합 진단 보고서(`Vrr.stateReport` — [진단 복사]/[진단 공유], 120Hz 상태 보고서)에 `저장 공간 정리 · 받아 둔 업데이트 파일 … · 오래된 .idsig/.part N건 …`(`UpdateStorage.spaceLine`)이 대기 파일 또는 잔존이 있을 때만 한 줄 붙습니다(`StatusIn.updateStorage`, 같은 `ScanCache`로 스캔).

### ③ 진단 보고서 대기 APK 정보·호환성 안내 (`UpdateHistory`, `MainActivity`, `Vrr`) — NextStop v0.1.43 패리티
- `UpdateHistory.pendingMetaInfoLine(versionCode, minSdk)` — `대기 APK 정보 · versionCode 66 · minSdk 31`(6개 언어 `s_pending_meta_info`), 모르는 값(0)은 생략하고 둘 다 모르면 빈 값.
- `MainActivity.reportInputs`가 대기 APK가 있으면 `StatusIn.pendingApkInfo`와 `StatusIn.pendingCompat`(`UpdateHistory.pendingCompatNotice` — minSdk가 기기 API보다 높거나 versionCode가 설치본과 같을 때의 설치 전 안내)를 채우고, `Vrr.stateReport`가 `pendingApkInfo`(이미 지역화된 한 줄)와 `설치 전 안내: …`(`s_report_pending_notice`)를 출력합니다. 비어 있으면 줄 자체를 넣지 않습니다.

### ④ [기록 요약] 건수 줄 압축 (`UpdateHistory`) — PadGuard v0.3.16·PadRemote v0.1.43 패리티
- `summaryCountsLine(records)` → `성공 3 · 실패 2`(최근 10건 창), `downloadSummaryCountsLine(records)` → `성공 1 · 취소 1 · 실패 2` — 사유별 나열(`사유별 … ×1`)을 뺀 압축 줄.
- `summaryDialogBody`의 확인 기록 첫 줄이 `확인 기록 · 성공 1 · 실패 2`로 압축되고, 다운로드 쪽에 `건수 · 성공 · 취소 · 실패`(`s_upd_summary_counts`) 줄이 더해집니다. 카드 · [진단 공유] 머리말 · 진단 보고서의 상세(`summaryLine` · `downloadCountsLine`)는 사유별 나열을 그대로 유지합니다(정보 손실 없음).

### ⑤ 심층 감사
- **스캔 순서·상한 (`UpdateStorage.scan`):** 이름 필터보다 먼저 모든 항목에 NOFOLLOW stat(`isSymlink` · `isRegularNoFollow`)을 하고 후보가 아닌 항목까지 `MAX_SCAN_FILES=512` 상한에 세던 것을, 이름 필터(`SmoothOS-` + `.apk.idsig`/`.apk.part`)를 먼저 보고 후보만 상한에 세도록 고쳤습니다 — 파일이 많은 `cache/updates`에서 잔존을 놓치거나 매 초 불필요한 stat가 쏠리던 문제. 회귀: 후보 513개 → 정확히 512개, 비후보 520개 + 후보 1개 → 후보를 항상 찾음.
- **초당 갱신의 PackageManager 호출 (`Update.installed`):** v0.6.5는 초당 카드 갱신이 PackageManager를 부르지 않는다고 했지만 `newest()`→`installed()`가 매번 `getPackageInfo`로 versionName을 읽어 한 번의 갱신에 여러 번 호출됐습니다 → `installedNameCache`로 한 번 읽고 설치 상태 스탬프가 바뀔 때(`noteInstalledState`) 비웁니다.
- **해외 동향(2026-12-30 19:2x KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29 15:37 UTC)·열린 PR 3개(#68·#66·#55)·릴리스 `engine-ayn-5`/`engine-3` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. 새 OPD2515 전용 변동 없음.
- **UI 규칙 유지:** 원형 `ⓘ`/`×` 아이콘, 아코디언 헤더 전체 48 dp 터치, 순수 화이트/블랙 단색(그라데이션 0%), 날짜·시간·숫자 직접 편집·범위 밖 차단, 십진 `KB`/`MB` 표기 그대로입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **29,689검사**(v0.6.5 29,447 → +242, 신규 `v066`·새 Lang 키 포함), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31, 15,411참조 · 176클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging`: `dev.warage.smoothos` versionCode `66` · versionName `0.6.6`, 권한 9개 유지(INTERNET·ACCESS_NETWORK_STATE·RECEIVE_BOOT_COMPLETED·POST_NOTIFICATIONS·FOREGROUND_SERVICE·REQUEST_IGNORE_BATTERY_OPTIMIZATIONS·REQUEST_INSTALL_PACKAGES·SYSTEM_ALERT_WINDOW·WRITE_SECURE_SETTINGS).
- 실서명 APK: **1,130,392바이트 (1,130.39 KB · 1.13 MB)**, SHA-256 `e6225af1d55c745d79de8b3bb730897ce48fa2b0503d28a76a5c841fc94bef77`.
- `/workspace/downloads/SmoothOS-0.6.6.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.6.6.apk: OK`.
- 라이브 프로브(19:32 KST 무렵, 공개 `releases/latest`): v0.6.6 Latest(release id `503766080`, draft false·prerelease false, 자산 `SmoothOS-0.6.6.apk` 1,130,392바이트(1,130.39 KB · 1.13 MB), 자산 id `971000558`, API `digest` `sha256:e6225af1d55c745d79de8b3bb730897ce48fa2b0503d28a76a5c841fc94bef77`·`SmoothOS-0.6.6.apk.sha256` 85바이트, 자산 id `971000640`, asset digest `sha256:337999cff2afb0bad48a6dd3e0efd5163ec86df333828b73039d82924b97019f`·notes 5,271자). **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.6.6/SmoothOS-0.6.6.apk` → 302, `Location` **945자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). `.sha256` 자산 값 = API digest = 내려받은 파일 SHA-256 = `e6225af1…c94bef77`(`shaMatches` true·`apiDigestEquals` true). 실제 다운로드 200·1,130,392바이트·시도 1회·`atBytes` 69조각·진행 이벤트 58개·`atBucket` 11회·`isIntactApk` true·`newer(0.6.6,0.6.5)` true.
- **라이브 프로브의 v0.6.6 기능 확인(같은 실행, 빌드 산출물 `out/v066/classes` 기준):** `UpdateStorage.deletePendingIdsig` ownRes·ownGone true·다른 버전 `.idsig` 생존·링크는 링크만(대상 9B 생존)·다른 앱 이름 거부·없는 `.idsig` true; `ScanCache` 1초 안 동일 인스턴스(hitSame true)·디렉터리 mtime 변경 즉시 재스캔(2건)·파일이 커져도 1초 안 캐시 크기 100B·1초 경과 뒤 500B·대기 이름 변경 재스캔(1건)·시각 역행 재스캔·`invalidate()` 재스캔·`SCAN_THROTTLE_MS=1000`·없는 디렉터리 mtime -1; `scan` 비후보 520개+후보 1개 → 후보 1건 발견·후보 513개 → 512개 상한; `pendingMetaInfoLine` `대기 APK 정보 · versionCode 66 · minSdk 31`·`pendingCompatNotice` API 초과/같은 versionCode 문장·`stateReport` 대기 APK 정보·`설치 전 안내:`·저장 공간 정리 3줄 포함·기본 입력은 3줄 모두 생략; `summaryCountsLine` `성공 1 · 실패 2`·`downloadSummaryCountsLine` `성공 1 · 취소 1 · 실패 1`·[기록 요약] 첫 줄 `확인 기록 · 성공 1 · 실패 2`·`건수 · 성공 1 · 취소 1 · 실패 1` 포함·사유별 없음·상세(`summaryLine`·`downloadCountsLine`) 유지; 6개 언어 w1(idsig·ScanCache)·w2(summaryCounts)·w3(VrrTest v066)·title 0.6.6·키(pendingMetaInfoLine 행·s_report_pending_notice·s_upd_summary_counts)·credit(v0.6.6·VrrTest v066·deletePendingIdsig·ScanCache·summaryCountsLine·pendingMetaInfoLine·installedNameCache)·what's new 폭(최대 2615≤2624 dp) 모두 true; `Vrr.VERSION_CODE` 66·`새 소식 · v0.6.6`.
- **실기기 미검증:** 위 변경은 JVM 검사·소스 계약·컴파일·서명·라이브 프로브 기준이며 OPD2515(ColorOS 17) 실기기에서 직접 확인하지 않았습니다. `[파일 지우기]` 뒤 동반 `.idsig` 자동 삭제, 1초 스로틀 캐시의 체감 지연과 실제 디렉터리 mtime 갱신, 진단 보고서의 대기 APK 정보·설치 전 안내·저장 공간 정리 줄의 줄바꿈, [기록 요약] 압축 건수 줄의 실제 다이얼로그 높이와 한국어·태국어 줄바꿈은 실기기에서 확인하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.6.6` · versionCode `66` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.6.6.apk` (1,130,392바이트 · 1,130.39 KB · 1.13 MB) + `SmoothOS-0.6.6.apk.sha256` (85바이트)
- SHA-256: `e6225af1d55c745d79de8b3bb730897ce48fa2b0503d28a76a5c841fc94bef77`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.6.5 (2026-12-30)

`v0.6.4` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 65). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 차단된 대기 APK 업데이트 팝업 `[파일 지우기]` 바로가기 (`MainActivity`)
- 업데이트 팝업에서 대기 APK가 설치 차단(서명 불일치·다운그레이드·패키지 불일치·minSdk 초과·같은 versionCode)이면 지금까지는 안내 문구만 있고 지우기는 카드에서 해야 했는데, 이제 팝업 안에 **`[파일 지우기]` 버튼**이 함께 나옵니다. 누르면 팝업을 닫고 카드와 같은 확인 창(`confirmDeletePendingApk` → `UpdateHistory.deleteConfirmBody`: 파일명·십진 크기·SHA-256 앞 12자)을 띄운 뒤 `Update.deletePendingApk`로 지웁니다. 버튼 이름·접근성 문구는 기존 `s_dl_delete_btn`·`s_dl_delete_a11y`를 그대로 씁니다.
- **감사:** 팝업의 대기 파일 서명·SHA-256·메타 줄·호환 안내가 최신 태그 `v`가 아니라 대기 파일 자신(`pendingVersion`)을 읽도록 통일했습니다 — 태그와 다른 waiting 파일이 남아 있을 때 엉뚱한 값이 보이던 문제.

### ② 저장 공간 정리 안내 (`UpdateStorage`) — NextStop v0.1.42·PadFont v1.3.23·PadGuard v0.3.15 패리티
- 새 순수 Java `UpdateStorage`: `cache/updates`의 오래된 `SmoothOS-*.apk.idsig`·`SmoothOS-*.apk.part` 잔존을 찾아(`scan`, 최대 512개) 십진 `KB`/`MB`로 보고, **`[오래된 파일 정리]`** 원탭 정리(`clean`)를 제공합니다.
- 규칙: 대기 APK의 동반 파일(`<pending>.idsig`·`.part`)과 6시간 미만 `.part`는 건드리지 않음, 심볼릭 링크는 따라가지 않음(NOFOLLOW — 링크 자체는 0바이트로 세고 링크만 삭제), 실제 디렉터리·특수 파일은 세지도 지우지도 않음, 디렉터리 자체가 링크면 아무것도 하지 않음, 안전한 대기 파일명(`safePendingName`)만 동반 파일을 보호합니다.
- 업데이트 카드에 `저장 공간 정리 · 받아 둔 업데이트 파일 692.00 KB · 오래된 .idsig/.part 3건 1.50 KB` 한 줄(`spaceLine`)과, 잔존이 있을 때만 **`[오래된 파일 정리]`** 버튼(확인·다운로드 중 비활성, TalkBack `cleanButtonA11y`), 결과 토스트(`cleanToast` — 0건·전부 정리·일부 실패·정리 건수와 확보 크기). 새 문자열 10개 6개 언어(`s_update_storage_*`).

### ③ [기록 요약] 0건 분류 숨김 (`UpdateHistory`) — PadGuard v0.3.15·NextStop v0.1.42·PadFont v1.3.23 패리티
- `checkSummaryCategoryLine`·`downloadSummaryCategoryLine`: [기록 요약]의 실패 분류 줄이 실제로 기록이 있는 분류만 칩 순서로 보여 줍니다(예: `HTTP 403 1 · HTTP 5xx 1 · TLS 1`). 실패가 없으면 다운로드 분류 줄 자체를 넣지 않습니다.
- 0건을 나열하던 `checkCategoryCountsLine`·`downloadCategoryCountsLine`은 [진단 공유] 머리말과 실패 상세를 위해 그대로 둡니다.
- 바로가기 배분(`summaryFilterShortcuts`: 한 칸이면 더 최근 실패 쪽, 두 칸 이상이면 확인→받기 교대)은 v0.6.3 그대로이며 v065 테스트로 고정했습니다.

### ④ 설치 상태 캐시 수명주기 (`lastUpdateTime` 기반 무효화) (`Update`, `InstallCheck`)
- 프로세스 안에만 쌓이던 설치 앱 서명·서명 지문·versionCode·대기 APK 서명/메타/호환성 캐시를 패키지의 `lastUpdateTime`·versionCode 스탬프(`InstallCheck.installedStamp` = `versionCode|lastUpdateTime`)로 관리합니다. `MainActivity.onResume`과 설치 결과 수신 때 `Update.refreshInstalledState`가 한 번 읽어, 스탬프가 바뀌었으면(`installedStateStale`) 모든 설치 상태 캐시를 비웁니다.
- 첫 읽기(스탬프 없음)나 읽기 실패(빈 스탬프)는 아무것도 버리지 않습니다. 초당 카드 갱신은 여전히 PackageManager를 부르지 않습니다.

### ⑤ [되돌리기] 스태시 홀더 (`UndoStash`) · 회귀 테스트
- v0.6.1의 일회용 되돌리기 스태시(확인/다운로드 기록 지우기 직후의 raw JSON·건수·레거시 결과 필드)를 순수 Java `UndoStash` 홀더로 옮겼습니다 — `stashCheck`/`undoableCheckCount`/`takeCheck`, `stashDownload`/`undoableDownloadCount`/`takeDownload`. `Update.undoableCheckHistoryCount`/`undoableDownloadHistoryCount`·`undoClear*History`·`cleared*HistoryCount`가 이 홀더를 씁니다(기존 잠금·1회 소비 그대로).
- VrrTest v065: 스태시 단위 테스트(기록이 새로 저장되면 막힘·손상 값·빈 스태시·1회 소비·레거시 다운로드 필드), `pblockMeta` 팝업 회귀 테스트(최신 태그 메타로는 통과처럼 보이지만 대기 APK 자신의 minSdk·versionCode는 차단), 업데이트 팝업 `[파일 지우기]` 바로가기·확인 창 연결 소스 계약.

### ⑥ 심층 감사
- **팝업 대기 파일 값 불일치 (`MainActivity.showUpdateDialog`):** 대기 파일의 서명·SHA-256·메타 줄·호환 안내가 latest 태그 `v`를 기준으로 읽히던 것을 대기 파일 자신(`pendingVersion`)으로 통일했습니다.
- **저장 공간 스캔 경계 (`UpdateStorage`):** 안전하지 않은 대기 파일명(`../`·경로 문자·다른 앱 이름)은 동반 파일 보호에 쓰지 않고, 링크 디렉터리·일반 파일 경로·없는 디렉터리는 스캔/정리하지 않습니다. 링크는 링크만 지워 대상 파일이 남는 것을 테스트로 고정했습니다.
- **요약 분류 0건 숨김 정합 (`UpdateHistory`):** 확인·다운로드 모두 실패가 없으면 분류 줄을 넣지 않고(이전엔 다운로드만 `실패 없음` 줄), [진단 공유]의 0건 포함 줄은 그대로 유지합니다.
- **해외 동향(2026-12-30 17:5x KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29 15:37 UTC, README 문서만)·열린 PR 3개(#68·#66·#55)·릴리스 `v0.25`/`engine-3`/`engine-ayn-5` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70` 모두 그대로(12-30 16:56 확인과 동일). 새 OPD2515 전용 변동 없음.
- **UI 규칙 유지:** 원형 `ⓘ`/`×` 아이콘, 아코디언 헤더 전체 48 dp 터치, 순수 화이트/블랙 단색(그라데이션 0%), 날짜·시간·숫자 직접 편집·범위 밖 차단, 십진 `KB`/`MB` 표기 그대로입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **29,447검사**(v0.6.4 29,049 → +398, 신규 `v065`·새 Lang 키 포함), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31, 15,339참조 · 175클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging`: `dev.warage.smoothos` versionCode `65` · versionName `0.6.5`, 권한 9개 유지(INTERNET·ACCESS_NETWORK_STATE·RECEIVE_BOOT_COMPLETED·POST_NOTIFICATIONS·FOREGROUND_SERVICE·REQUEST_IGNORE_BATTERY_OPTIMIZATIONS·REQUEST_INSTALL_PACKAGES·SYSTEM_ALERT_WINDOW·WRITE_SECURE_SETTINGS).
- 실서명 APK: **1,130,392바이트 (1,130.39 KB · 1.13 MB)**, SHA-256 `bad02a9000ea36f55c717f64b0838f01b89d70e43a34feebb48c694683a728d3`.
- `/workspace/downloads/SmoothOS-0.6.5.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.6.5.apk: OK`.
- 라이브 프로브(18:10 KST 무렵, 공개 `releases/latest`): v0.6.5 Latest(release id `503674607`, draft false·prerelease false, 자산 `SmoothOS-0.6.5.apk` 1,130,392바이트(1,130.39 KB · 1.13 MB), 자산 id `970611361`, API `digest` `sha256:bad02a9000ea36f55c717f64b0838f01b89d70e43a34feebb48c694683a728d3`·`SmoothOS-0.6.5.apk.sha256` 85바이트, 자산 id `970611584`, asset digest `sha256:a408e57cd9ad726727da34b8ecaa7e38d9060b432958dda8657e9ac452cc9b86`·notes 5,694자). **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.6.5/SmoothOS-0.6.5.apk` → 302, `Location` **945자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). `.sha256` 자산 값 = API digest = 내려받은 파일 SHA-256 = `bad02a90…83a728d3`(`shaMatches` true·`apiDigestEquals` true·`bytesEqAsset` true). 실제 다운로드 200·1,130,392바이트·시도 1회·`atBytes` 81조각·진행 이벤트 60개·`atBucket` 11회·`isIntactApk` true·`newer(0.6.5,0.6.4)` true.
- **라이브 프로브의 v0.6.5 기능 확인(같은 실행, 빌드 산출물 `out/v065/classes` 기준):** `checkSummaryCategoryLine` `HTTP 403 1 · HTTP 5xx 1 · TLS 1`·`downloadSummaryCategoryLine` `HTTP 403 1 · HTTP 5xx 1 · TLS 1`·0건 포함 `checkCategoryCountsLine` 유지(`시간 초과 0`)·모두 성공이면 분류 줄 없음 true·[기록 요약] 본문 압축 분류 true·0건 분류 미포함 true; `summaryFilterShortcuts` 최신 실패 쪽 한 칸 `dl:TLS`/`chk:403`·두 칸 교대 `chk:8,dl:11`; `UpdateStorage` `spaceLine` `저장 공간 정리 · 받아 둔 업데이트 파일 692.00 KB · 오래된 .idsig/.part 3건 1.50 KB`·`cleanButtonA11y` `오래된 .idsig·.part 파일 3건 (1.50 KB) 정리`·`cleanToast` `오래된 파일 2건 · 1.50 KB를 정리했습니다`/`정리할 오래된 파일이 없어요.`/`오래된 파일 1건 정리 · 1건은 지우지 못했습니다`; 임시 디렉터리 `scan` `SmoothOS-0.2.0.apk.idsig(link,0) SmoothOS-0.6.4.apk.idsig(100) SmoothOS-0.6.4.apk.part(200)` total 300·`clean` removed 3·freed 300·failed 0·링크 대상 파일 생존·대기 동반 `.idsig` 생존; `InstallCheck.installedStamp` `65|1798650000000`·`installedStateStale` cold false·same false·`lastUpdateTime` 변경 true·`versionCode` 변경 true·빈 스탬프 false; `UndoStash` checkUndoable 3·새 기록 blockedByNew 0·take 후 0·taken true; download legacyUndoable 2·dlTaken true·secondTake false; `pendingInstallBlock` 태그 메타 통과 true·대기 메타 `minsdk`/`same` 차단 true·block notice `이 파일은 설치할 수 없어요 · 서명 불일치.`; 6개 언어 storage·w1(UpdateStorage·pblockMeta)·w2(installedStamp·lastUpdateTime·UndoStash)·w3(VrrTest v065)·title 0.6.5·credit(v0.6.5·VrrTest v065·UpdateStorage·UndoStash)·버튼 문자열 모두 true; `Vrr.VERSION_CODE` 65·`새 소식 · v0.6.5`.
- **실기기 미검증:** 위 변경은 JVM 검사·소스 계약·컴파일·서명·라이브 프로브 기준이며 OPD2515(ColorOS 17) 실기기에서 직접 확인하지 않았습니다. 업데이트 팝업 `[파일 지우기]` 버튼과 확인 창 전환, 카드의 저장 공간 정리 한 줄·`[오래된 파일 정리]` 버튼의 줄바꿈·TalkBack·토스트, 실제 `.idsig/.part` 잔존 정리, `[기록 요약]` 0건 숨김 줄바꿈, `onResume` 설치 상태 캐시 무효화 타이밍은 실기기에서 확인하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.6.5` · versionCode `65` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.6.5.apk` (1,130,392바이트 · 1,130.39 KB · 1.13 MB) + `SmoothOS-0.6.5.apk.sha256` (85바이트)
- SHA-256: `bad02a9000ea36f55c717f64b0838f01b89d70e43a34feebb48c694683a728d3`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.6.4 (2026-12-30)

`v0.6.3` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 64). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 설치 흐름 연계 강화 — 대기 APK 사전 안내·차단 사유 (`UpdateHistory`, `MainActivity`, `Ui`)
- **한 결정 `pendingInstallBlock(blockReason, minSdk, archiveVersionCode, deviceSdk, installedVersionCode)`:** 대기 APK를 설치할 수 없는 이유를 설치 창 전에 하나로 판정합니다 — `InstallCheck` 차단 사유(`signer_mismatch`·`downgrade`·`package_mismatch`)는 그대로, `minSdk`가 기기 API보다 높으면 `"minsdk"`, `versionCode`가 설치본과 같으면 `"same"`, 아니면 `""`. 모르는 값(0)은 거짓 차단을 내지 않고 minSdk를 같은 versionCode보다 먼저 봅니다.
- **카드 대기 줄 (`refreshSmooth`):** `UpdateHistory.pendingInstallBlockNotice(blockReason)`(`s_pending_warn_block` — "이 파일은 설치할 수 없어요 · 서명 불일치." 등 6개 언어, `InstallCheck.shortKey` 라벨)로 차단 사유를 이름 붙이고, 차단(`installBlock` 비어 있지 않음 — InstallCheck 사유·minSdk 초과·같은 versionCode)이면 `UpdateHistory.pendingDeleteHint()`(`s_pending_delete_hint` — "[파일 지우기]로 지우고 공식 릴리스를 다시 확인해 주세요.")를 안내합니다. v0.6.3 `pendingCompatNotice` 줄은 그대로 둡니다.
- **업데이트 팝업 `[받아서 설치]` 상태 (`showUpdateDialog`):** 같은 결정을 써서 차단 사유 안내와 `[파일 지우기]` 안내를 본문에 붙이고, 차단이면 `Ui.dialogViewPrimaryDisabled(...)`로 기본 버튼을 `s_update_blocked_btn`("설치할 수 없어요", 6개 언어) 라벨의 비활성 버튼(흐림 `.45f`·클릭 리스너 없음)으로 바꿉니다. 설치가 가능하면 예전 `[받아서 설치]`/`[나중에]` 그대로입니다.
- **`Ui`:** `dialogViewPrimaryDisabled`(primary 비활성), `showButtons`의 primary 비활성 경로, `dialogButtons(..., String[] descriptions)` 오버로드(버튼별 TalkBack 문구).
- **감사:** 팝업 차단 판정의 `minSdk`·`versionCode`를 최신 태그 `v`가 아니라 대기 APK 자신(`pendingVersion`)의 메타(`pblockMeta`)에서 읽도록 고쳤습니다.

### ② TLS 전용 분류 칩·건수 분리 (`UpdateHistory`) — PayCal v0.6.9 패리티
- `FILTER_TLS = 11`(저장 `"11"`, 칩 라벨 `"TLS"`). `CHECK_CATEGORY_FILTERS` 6개(`403·5xx·timeout·offline·TLS·OTHER`), `DOWNLOAD_CATEGORY_FILTERS` 8개(`403·5xx·timeout·checksum·sha_asset·space·TLS·OTHER`) — 모든 실패가 여섯/여덟 클래스에 1:1로 들어가고 TLS가 `그 밖의 실패`에서 빠집니다. `checkFailureClass`/`downloadFailureClass`의 `REASON_TLS` → `FILTER_TLS`, `filterFromStored`/`downloadFilterFromStored`가 `"11"`을 받고 `isValidCheckFilter`/`isValidDownloadFilter`·마이그레이션·`MAX_FILTER_CHARS`(16)가 그대로 유효합니다.
- 칩 라벨·건수 줄·[기록 요약]·[진단 공유] 건수 줄·필터 바로가기(`확인 · TLS 1` / `받기 · TLS 1`)·`visibleFilters`/`visibleCheckFilters`·`effectiveFilter`/`downloadEffectiveFilter`가 TLS를 별도 클래스로 셉니다.

### ③ [되돌리기] 확인 창 재생성 유지 (`MainActivity`, `Update`, `UpdateHistory`) — PayCal v0.6.9·PadCTS v1.3.24 패리티
- **`undoDialogKind` + `dialogDismissHook`:** `showClearUndoDialog`가 다이얼로그를 띄우기 전에 `dialogDismissHook = () -> undoDialogKind = ""`를 걸고 띄운 뒤 `undoDialogKind = downloads ? "download" : "check"`를 기록합니다. 다이얼로그의 `OnDismissListener`가 훅을 읽고 비운 뒤 실행합니다(닫힘 시 해제).
- **저장·복원:** `onSaveInstanceState`가 `undoDialog`로 종류를 저장하고, `onCreate`가 `"check"`/`"download"`만 받아 `build(); wake(getIntent());` 뒤 `restoreUndoDialogAfterRecreate()`로 같은 확인 창을 다시 띄웁니다. `Update.undoableCheckHistoryCount`/`undoableDownloadHistoryCount`가 각 기록 잠금(`CHECK_HISTORY_LOCK`/`DOWNLOAD_HISTORY_LOCK`) 안에서 `UpdateHistory.canUndo`/`canUndoDownload`로 스태시·건수·중간에 새로 저장된 기록 유무를 확인합니다.
- **`canUndo(stashRaw, count, storedRaw)`·`canUndoDownload(stashRaw, legacy, count, storedRaw)`:** 스태시 존재(다운로드는 레거시 단일 결과 포함)·건수 > 0·저장된 기록이 없거나 유효 레코드가 없을 때(빈 값·`"[]"`·손상 값) true.
- **감사:** `Update.undoClearCheckHistory`/`undoClearDownloadHistory`가 저장 값이 비어 있지 않기만 하면 막던 것을 `canUndo`/`canUndoDownload` 기준으로 맞춰, 유효 레코드가 없는 `"[]"`·손상 값이 복원을 막지 않게 고쳤습니다.

### ④ 바로가기·칩 포커스·접근성 후속 (`MainActivity`, `Ui`, `Lang`)
- **칩 줄 포커스·스크롤:** `applyDownloadFilterShortcut`/`applyCheckFilterShortcut`가 필터를 켜고 카드를 다시 그린 뒤 `focusCategoryChip(...)`으로 해당 분류 칩에 포커스하고 그 칩이 보이도록 페이지를 스크롤합니다(`post` 뒤 `requestFocus` · `requestRectangleOnScreen`). 분류 칩을 다시 눌러 선택을 풀면 `focusBasicChip(...)`으로 기본 줄의 `전체` 칩으로 포커스가 돌아갑니다(TalkBack). 분류 칩을 고르면 그 칩에 포커스합니다.
- **[기록 요약] 바로가기 접근성 문구:** `showUpdateSummaryDialog`가 버튼별 `descs` 배열을 만들어 바로가기 버튼에 `Lang.f("s_filter_shortcut_a11y", label)`("필터 적용: 받기 · HTTP 5xx 1" — 이름 + 건수 배지, 6개 언어)을 `contentDescription`으로 넘깁니다(`Ui.dialogButtons` 설명 오버로드).

### ⑤ 심층 감사
- **`join2` 문자열 분할 (`Lang`):** v0.6.4 credit 문구가 늘어 태국어 `s_credit_text` 리터럴이 클래스 파일 상수 풀 한도(65,535바이트)를 넘어 컴파일이 실패하던 문제를 두 리터럴을 런타임에 잇는 `join2`로 분할해 해결했습니다(값 동일).
- **업데이트 팝업 차단 메타 (`MainActivity.showUpdateDialog`):** 차단 판정의 `minSdk`·`versionCode`를 최신 태그 `v`의 메타(`pmeta`)가 아니라 대기 APK `pendingVersion`의 메타(`pblockMeta`)에서 읽게 수정했습니다.
- **`undoClear*History` 복원 조건 (`Update`):** 위 ③ 감사 항목 — 저장 값 `"[]"`·손상 값이 복원을 막지 않게 `canUndo`/`canUndoDownload`에 맞췄습니다.
- **해외 동향(2026-12-30 16:5x KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29 15:37 UTC, README 문서만)·열린 PR 3개(#68·#66·#55)·릴리스 `v0.25`/`engine-3`/`engine-ayn-5` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, tryptz `999feda` v1.1.6, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, OneOS `9c8fb94` v0.5.79, SmoothNya `a6c1b30` v2.1.0, Framely `8c216c0` v1.0.12, LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. 새 OPD2515 전용 변동 없음.
- **UI 규칙 유지:** 원형 `ⓘ`/`×` 아이콘, 아코디언 헤더 전체 48 dp 터치, 순수 화이트/블랙 단색(그라데이션 0%), 날짜·시간·숫자 직접 편집·범위 밖 차단, 십진 `KB`/`MB` 표기 그대로입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **29,049검사**(v0.6.3 28,730 → +319, 신규 `v064`·새 Lang 키 포함), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31, 15,185참조 · 168클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging`: `dev.warage.smoothos` versionCode `64` · versionName `0.6.4`, 권한 9개 유지(INTERNET·ACCESS_NETWORK_STATE·RECEIVE_BOOT_COMPLETED·POST_NOTIFICATIONS·FOREGROUND_SERVICE·REQUEST_IGNORE_BATTERY_OPTIMIZATIONS·REQUEST_INSTALL_PACKAGES·SYSTEM_ALERT_WINDOW·WRITE_SECURE_SETTINGS).
- 실서명 APK: **1,122,200바이트 (1,122.20 KB · 1.12 MB)**, SHA-256 `2f03c67b99219f1fa02042f740849e3a27af560e393c52234ebc38371349b2e5`.
- `/workspace/downloads/SmoothOS-0.6.4.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.6.4.apk: OK`.
- 라이브 프로브(17:01 KST 무렵, 공개 `releases/latest`): `v0.6.4` Latest(release id `503603553`, draft false·prerelease false, 자산 `SmoothOS-0.6.4.apk` 1,122,200바이트(1,122.20 KB · 1.12 MB), 자산 id `970293329`, API `digest` `sha256:2f03c67b99219f1fa02042f740849e3a27af560e393c52234ebc38371349b2e5`·`SmoothOS-0.6.4.apk.sha256` 85바이트, 자산 id `970293333`, asset digest `sha256:7c9509fb0c57a1424b0220dad2f8e7b7582da982f09f6ca45596aebfad3bc54a`·notes 4,001자(접힘 3,697자)). **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.6.4/SmoothOS-0.6.4.apk` → 302, `Location` **947자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). `.sha256` 자산 값 = API digest = 내려받은 파일 SHA-256 = `2f03c67b…1349b2e5`(`shaAssetMatchesDigest` true·`equalsDigest` true·`bytesEqAsset` true). 실제 다운로드 200·1,122,200바이트·시도 1회·`atBytes` 102조각·진행 이벤트 22개·`isIntactApk` true·`newer(0.6.4,0.6.3)` true.
- **라이브 프로브의 v0.6.4 기능 확인(같은 실행, 빌드 산출물 `out/v064/classes` 기준):** `FILTER_TLS`=11·확인 클래스 6개·받기 클래스 8개·저장 `11`/`11`·`fromStored(11)` 11/11·TLS 확인·받기 실패 class 11(그 밖의 실패 9 유지)·칩 라벨 `TLS`/`TLS 1`; 건수 줄 `HTTP 403 0 · HTTP 5xx 1 · 시간 초과 0 · 오프라인 0 · TLS 1 · 그 밖의 실패 1`(받기 `… 저장 공간 부족 0 · TLS 1 · 그 밖의 실패 1`)·확인 공유 줄 동일; `visibleCheckFilters`/`visibleFilters` `[0, 1, 2, 8, 11, 9]`·`effectiveFilter` TLS 11(사라지면 0)·`summaryFilterShortcuts` `chk:11,dl:11`·바로가기 `확인 · TLS 1`/`받기 · TLS 1`·`isValidCheckFilter/DownFilter(11)` true·`migrate(" 11 ")` 11/11; `pendingInstallBlock` signer/downgrade/pkg 그대로·minSdk `minsdk`(같은 versionCode보다 먼저)·같은 코드 `same`·가능 `[]`·미지 `[]`; `pendingInstallBlockNotice` `이 파일은 설치할 수 없어요 · 서명 불일치.`/`… 버전 낮음.`·OK `[]`; `pendingDeleteHint` `[파일 지우기]로 지우고 공식 릴리스를 다시 확인해 주세요.`; `canUndo` 빈 저장·`[]` true·스태시 없음·0·새 기록 false, `canUndoDownload` 스태시·레거시 true·스태시 없음·0·새 기록 false; 6개 언어 모두 TLS 칩 `TLS 1`·차단 문구(`This file can't be installed · Signer mismatch.`·`此文件无法安装 · 签名不一致。`·`此檔案無法安裝 · 簽章不符。`·`このファイルはインストールできません · 署名不一致.`·`ไฟล์นี้ติดตั้งไม่ได้ · ลายเซ็นไม่ตรง`)·`[파일 지우기]` 안내·비활성 버튼(`설치할 수 없어요`/`Can't install`/`无法安装`/`無法安裝`/`インストールできません`/`ติดตั้งไม่ได้`)·접근성 문구(`필터 적용: 확인 · TLS 1` 등)·credit(v0.6.4·VrrTest v064·FILTER_TLS·pendingInstallBlock·pendingDeleteHint·undoDialogKind·canUndo·canUndoDownload·undoableCheckHistoryCount·undoableDownloadHistoryCount·dialogViewPrimaryDisabled·s_filter_shortcut_a11y·s_pending_warn_block·s_update_blocked_btn) true·`새 소식 · v0.6.4`; versionCode 64.
- **실기기 미검증:** 위 변경은 JVM 검사·소스 계약·컴파일·서명·라이브 프로브 기준이며 OPD2515(ColorOS 17) 실기기에서 직접 확인하지 않았습니다. 카드 대기 줄·업데이트 팝업의 차단 사유·`[파일 지우기]` 안내 줄바꿈과 비활성 `[설치할 수 없어요]` 버튼 모양·클릭 무시, `[되돌리기]` 확인 창의 화면 회전·테마 전환·프로세스 재생성 뒤 재표시와 닫힘 시 해제, 바로가기·칩 토글 뒤 실제 TalkBack 포커스·스크롤 이동과 선택 해제 시 `전체` 복귀, 바로가기 버튼 접근성 문구 낭독, TLS 칩 배치·줄바꿈은 실기기에서 확인하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.6.4` · versionCode `64` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.6.4.apk` (1,122,200바이트 · 1,122.20 KB · 1.12 MB) + `SmoothOS-0.6.4.apk.sha256` (85바이트)
- SHA-256: `2f03c67b99219f1fa02042f740849e3a27af560e393c52234ebc38371349b2e5`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.6.3 (2026-12-30)

`v0.6.2` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 63). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① [기록 요약] 받기 실패 분류 바로가기 · 분류 칩 선택 해제 (`UpdateHistory`, `MainActivity`)
- **받기 바로가기:** `downloadFilterShortcutLabel(filter, downloads)` → `받기 · HTTP 5xx 1`(새 키 `s_dl_filter_shortcut`, 6개 언어, 받기 칩과 같은 분류 이름·건수 배지). `[기록 요약]` 다이얼로그가 남는 버튼 예산(`maxShortcuts = min(2, max(0, 6 - (기본 버튼 수 + 3)))` — 전체 6개 이하: 복사·닫기·공유 포함) 안에서 확인·받기 실패 분류를 함께 제안합니다.
- **예산 배분 `summaryFilterShortcuts`:** 기록이 있는 분류만(칩 순서, `effectiveFilter`·`downloadEffectiveFilter` 기준이라 사라진 분류는 제외) 후보로 삼습니다. 한 칸이면 더 최근 실패가 있는 쪽(동시각이면 확인), 두 칸 이상이면 확인 → 받기 → 확인 … 순으로 번갈아 배치합니다. 결과는 `SummaryShortcut(downloads, filter)` 목록.
- **바로가기 동작 `applyDownloadFilterShortcut`:** 받기 분류 필터를 켜고 저장(`Update.saveDownloadFilter`), 기본 필터 줄 체크를 풀고 기록 영역을 펼친(`updateRecordsOpen`) 뒤 카드를 다시 그립니다.
- **선택 해제 단순화:** `renderDlCategoryChips`·`renderUpdCategoryChips`의 분류 칩을 `RadioGroup` 체크 변경 리스너 대신 칩별 클릭 리스너로 바꿔, 이미 선택된 분류 칩을 다시 누르면 선택이 풀리고 `전체`로 돌아갑니다(`applyDownloadFilterToggle`·`applyCheckFilterToggle` — 기본 필터 줄 체크도 함께 맞춤).

### ② 400자 상세 기준 분류 · TLS 통일 (`UpdateHistory`)
- **`classifyText`·`classifySource`:** 분류가 120자 카드 문구(`sanitizeError`)가 아니라 저장된 400자 상세(`classifySource` — 다운로드는 `detail`이 있으면 `detail`, 없으면 `error`; 확인은 `error`)를 먼저 봅니다(`MAX_CLASSIFY_CHARS = MAX_DETAIL_CHARS`). `httpCode`·`reasonKind`·`reasonText`·`reasonLabel`·`installBlockReason`·`downloadNextAction`·`downloadRetryable`·`downloadProblem`과 이를 쓰는 모든 곳(다운로드 분류 칩·`downloadFailureClass`·상세 제목·상세 메시지·다음 행동·재시도·요약 줄·건수 줄·최신 실패 라벨·한도 추이·행 TalkBack)이 같은 기준을 씁니다.
- **레코드 기준 분류:** `downloadFailureClass`·`checkFailureClass`·`summaryLine`·`nextActionLine`·`downloadCanceled`·`downloadRecordText`·`downloadHistoryBlock`·`downloadRowText`·`downloadRowA11y`·`downloadDetailTitle`·`downloadDetailMessage`·`newestCheckFailureLabel`·`newestDownloadFailureLabel`·`downloadCountsLine`·`rateLimitTrend`가 레코드의 `classifySource`를 사용합니다. `downloadNextAction(DownloadRecord)`·`downloadRetryable(DownloadRecord)` 오버로드를 더하고 `MainActivity.showDownloadDetail`이 레코드로 판단합니다.
- **TLS 통일:** `reasonLabel`의 `REASON_TLS`가 새 키 `s_upd_short_tls` — `보안 연결 실패`(6개 언어)를 돌려주고, 다운로드 상세 제목은 `받기 실패 상세 · 보안 연결 실패`, 다음 행동은 기존 `s_dl_next_tls`를 그대로 씁니다.

### ③ 확인·다운로드 필터 pref 시작 시 정리·이전 (`UpdateHistory`, `MainActivity`)
- **검증기:** `isValidCheckFilter`(`1`·`2`·`3`·`4`·`8`·`9`·`10`만), `isValidDownloadFilter`(`1`..`9`만, 확인 전용 `10`은 제외) — 빈 문자열·`0`·16자 초과(`MAX_FILTER_CHARS = 16`)·비숫자 거부. `sanitizeStoredCheckFilter`/`sanitizeStoredDownloadFilter`(자르지 않음), `migrateStoredCheckFilter`/`migrateStoredDownloadFilter`(정확한 유효값 유지, 앞뒤 공백이 있는 `" 8 "`류는 한 번만 다듬어 이전, 그 밖은 `""`).
- **`cleanUpdateFilterPrefs`:** `MainActivity.onCreate`에서 `Update.historyFilter()`/`downloadFilter()` 복원 전에 한 번 실행 — `Link.prefs.getAll()` 스냅샷을 보고 잘못된 값은 지우고(`remove`), 다듬을 값은 다시 씁니다(`putString`), 한 편집기로 `apply()`.

### ④ 대기 APK 메타 활용 확대 (`UpdateHistory`, `MainActivity`)
- **사전 안내 `pendingCompatNotice(minSdk, versionCode, deviceSdk, installedVersionCode)`:** `minSdk`가 기기 SDK보다 높으면 `s_pending_warn_minsdk`("이 APK는 Android API 34 이상이 필요해 이 기기(API 33)에는 설치할 수 없어요."), `versionCode`가 설치본과 같으면 `s_pending_warn_same`("이미 설치된 버전과 versionCode가 같아요(62). 설치해도 버전이 바뀌지 않아요.") — 둘 다이면 minSdk 안내를 먼저, 모르는 값(0)은 거짓 경고를 내지 않습니다.
- **표시 위치:** 카드 대기 줄(`refreshSmooth`)이 `pendingMetaLine` 아래 새 줄로 안내를 붙이고, 업데이트 팝업(`showUpdateDialog`)이 `받은 APK 정보: versionCode 63 · minSdk 31`(`s_update_apk_meta`)과 안내를 붙입니다.
- **성공 기록 상세·팝업 메타:** `downloadSuccessDetailMessage` 7인자 오버로드(마지막 `pendingMeta` — `cleanMeta`로 정제·토큰 마스킹·80자 제한)가 서명 줄 아래 `대기 APK 정보 · versionCode 63 · minSdk 31`(`s_dl_meta_line`)을 붙입니다. 4·6인자 오버로드와 빈 메타는 예전 본문 그대로. `MainActivity.pendingMetaLineNow()`가 `renderDownloadRows` 성공 행과 `showDownloadDetail` 성공 상세에 넘깁니다.

### ⑤ 심층 감사
- **[진단 복사] 보고서 필터 줄 고아 필터 (`MainActivity.reportInputs`):** `reportBlock(checkHistory, updFilterSel)`에 저장 필터를 그대로 넘겨 사라진 분류면 카드(`effectiveFilter`)와 보고서가 달라지던 것을 `effectiveFilter(repChecks, updFilterSel)`로 맞췄습니다.
- **`downloadProblem` 120자 분류 (`UpdateHistory.downloadProblem`):** 카드 문구(`clean`)를 `reasonText`에 넘겨 400자 상세 뒤쪽의 사유를 놓치던 것을 원문 `rawWhy`로 분류하게 고쳤습니다.
- **최신 실패 비교의 체크섬 누락 (`UpdateHistory.isNewestDownloadFailure`):** `atMs`·`error`·`detail` 등은 같고 `shaExpected`/`shaActual`만 다른 두 기록을 같은 기록으로 보던 것을 다이제스트 비교까지 넣어 고쳤습니다.
- **서명 캐시 적중 시 메타 캐시 방치 (`Update.pendingApkSignerInfo`):** 서명 캐시만 남고 `pendingMetaCache`·`pendingInstallCache`가 따로 비워진 경우(없는 경로로 `pendingApkMeta` 호출) 캐시 적중으로 바로 돌아가 메타가 영영 비어 보이던 문제를 한 번 다시 읽어 채우게 했습니다.
- **설치 버전 코드 매초 조회 (`Update.installedVersionCode`):** 카드 갱신 때마다 `PackageManager.getPackageInfo`를 부르던 것을 `installedVersionCodeCache`로 한 번 읽어 기억하게 했습니다(읽기 실패 0은 다음 호출에 재시도).
- **해외 동향(2026-12-30 16:15 KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29 15:37 UTC, README 문서만)·열린 PR 3개(#68·#66·#55)·릴리스 `v0.25`/`engine-3`/`engine-ayn-5` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, tryptz `999feda` v1.1.6, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, OneOS `9c8fb94` v0.5.79, SmoothNya `a6c1b30` v2.1.0, Framely `8c216c0` v1.0.12, LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. 새 OPD2515 전용 변동 없음.
- **UI 규칙 유지:** 원형 `ⓘ`/`×` 아이콘, 아코디언 헤더 전체 48 dp 터치, 순수 화이트/블랙 단색(그라데이션 0%), 날짜·시간·숫자 직접 편집·범위 밖 차단, 십진 `KB`/`MB` 표기 그대로입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **28,730검사**(v0.6.2 28,334 → +396, 신규 `v063`·새 Lang 키 포함), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31, 15,106참조 · 168클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging`: `dev.warage.smoothos` versionCode `63` · versionName `0.6.3`, 권한 9개 유지(INTERNET·ACCESS_NETWORK_STATE·RECEIVE_BOOT_COMPLETED·POST_NOTIFICATIONS·FOREGROUND_SERVICE·REQUEST_IGNORE_BATTERY_OPTIMIZATIONS·REQUEST_INSTALL_PACKAGES·SYSTEM_ALERT_WINDOW·WRITE_SECURE_SETTINGS).
- 실서명 APK: **1,109,912바이트 (1,109.91 KB · 1.11 MB)**, SHA-256 `b3d1a1555dfa851a87ea489979ef7a5ab2fd889679e3da91f9c616091653501b`.
- `/workspace/downloads/SmoothOS-0.6.3.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.6.3.apk: OK`.
- 라이브 프로브(2026-12-30 16:21 KST 무렵, 공개 `releases/latest`): tag `v0.6.3`·draft false·prerelease false(Latest, release id `503565781`), 자산 `SmoothOS-0.6.3.apk` 1,109,912바이트(1,109.91 KB · 1.11 MB)·`SmoothOS-0.6.3.apk.sha256` 85바이트(asset digest `sha256:fcc2c65c5d4eda7d544511d49aedb3edf86ca031146fc3ae390dd6074438ef7e`)·API `digest` `sha256:b3d1a1555dfa851a87ea489979ef7a5ab2fd889679e3da91f9c616091653501b`·notes 4,001자(접힘 3,676자).
- **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.6.3/SmoothOS-0.6.3.apk` → 302, `Location` **947자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). `.sha256` 자산 값 = API digest = 내려받은 파일 SHA-256 = `b3d1a155…653501b`(`shaAssetMatchesDigest` true·`equalsDigest` true·`bytesEqAsset` true). 실제 다운로드 200·1,109,912바이트·시도 1회·`atBytes` 101조각·진행 이벤트 22개·`isIntactApk` true.
- **라이브 프로브의 v0.6.3 기능 확인(같은 실행, 빌드 산출물 `out/v063/classes` 기준):** `downloadFilterShortcutLabel` 5xx=`받기 · HTTP 5xx 1`·403=`받기 · HTTP 403 1`·timeout0=`받기 · 시간 초과 0`·all=`받기 · 전체 1`; `summaryFilterShortcuts` `max2=[chk:3,dl:3]`(확인 403 → 받기 403)·`max1=[chk:3]`(동시각→확인)·`max1DlNewer=[dl:8]`(받기 최신→받기); 400자 상세 `clsLen=146`·`cardLen=120`·HTTP 503 분류·`HTTP 503 (HTTP 5xx)` 라벨·`받기 실패 상세 · HTTP 5xx`·`next5xx=true`·`retry=true`·class 8(HTTP 5xx)·최신 실패 라벨; TLS `보안 연결 실패`·`받기 실패 상세 · 보안 연결 실패`·`nextTls=true`·`retry=false`·class 9(기타)·상세 `다음 행동`에 TLS 문장; 상세 우선(카드 HTTP 503·상세 HTTP 404 → class 9 기타)·digest 제목 `API 다이제스트 불일치`·asset 제목 `체크섬 파일 손상`·blocked 제목 `서명 불일치`·`downloadProblem` 서버 문장 true; 마이그레이션 `" 8 "`→`8`·`" 10 "`→`10`·`"99"`/정수/17자→제거·다운로드 `" 5 "`→`5`·`"10"`→제거·`"7"`→`7`·확인 `10` 유효·다운로드 `10` 무효; `pendingCompatNotice` minSdk 안내(34/33)·같은 versionCode 안내(62)·정상 `[]`·미지 `[]`; 성공 상세 메타 줄 `versionCode 63 · minSdk 31`·팝업 키 `받은 APK 정보: versionCode 63 · minSdk 31`·빈 메타 6인자 본문; `isNewestDownloadFailure` 다이제스트가 다른 기록 false·실제 최신 true; 6개 언어 모두 다운로드 바로가기·TLS 라벨·minSdk 안내·credit(v0.6.3·VrrTest v063·classifyText·classifySource·migrateStoredCheckFilter·migrateStoredDownloadFilter·summaryFilterShortcuts·pendingCompatNotice) true·`새 소식 · v0.6.3`; versionCode 63.
- **실기기 미검증:** 위 변경은 JVM 검사·소스 계약·컴파일·서명·라이브 프로브 기준이며 OPD2515(ColorOS 17) 실기기에서 직접 확인하지 않았습니다. [기록 요약] 받기 분류 바로가기 버튼(6버튼 세로 열)의 실제 높이·탭과 한 칸 배분, 분류 칩 재탭 선택 해제의 터치·TalkBack, 400자 상세 기록의 칩·제목·다음 행동 표시, `보안 연결 실패` 제목 줄바꿈, 기기 설정 파일의 필터 pref 마이그레이션, 카드·팝업 사전 안내 줄바꿈, 성공 상세·팝업 메타 줄은 실기기에서 확인하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.6.3` · versionCode `63` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.6.3.apk` (1,109,912바이트 · 1,109.91 KB · 1.11 MB) + `SmoothOS-0.6.3.apk.sha256` (85바이트)
- SHA-256: `b3d1a1555dfa851a87ea489979ef7a5ab2fd889679e3da91f9c616091653501b`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.6.2 (2026-12-30)

`v0.6.1` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 62). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 긴 기록 접기/펼치기 (`UpdateHistory`, `MainActivity`)
- **기본 5건 접힘:** `COLLAPSED_VISIBLE_RECORDS = 5`·`MIN_COLLAPSE_RECORDS = 6`, `checkListCollapsible`·`downloadListCollapsible`·`visibleCheckRecords`·`visibleDownloadRecords`. 확인·다운로드 기록이 6건 이상이면(필터 적용 후 기준) 기본으로 최신 5건만 보여 주고 `[자세히 보기]`/`[접기]` 버튼으로 펼칩니다. 5건 이하는 그대로.
- **접힌 상태에서도 요약 유지:** `block(records, filter, expanded)`·`historyCard(records, filter, expanded)` 3인자 오버로드(2인자 오버로드는 펼친 상태 그대로) — 제목의 건수는 필터에 맞는 전체 건수(`확인 기록 (최근 10건)`), 접힌 상태에서도 요약 줄·다음 행동 안내·받기 통계/건수 줄은 그대로 남습니다.
- **버튼·접근성:** `listToggleLabel`("자세히 보기"/"접기", 6개 언어, 기존 `s_update_notes_more`/`less` 재사용)·`checkListToggleA11y`/`downloadListToggleA11y`(새 키 `s_upd_list_toggle_a11y`·`s_dl_list_toggle_a11y`). 펼침 상태는 설정 `updateCheckListOpen`·`updateDownloadListOpen`에 기억하고, 기록이 5건 이하가 되면(지우기 등) 키를 지웁니다.
- **받기 행:** `MainActivity.renderDownloadRows`가 `visibleDownloadRecords(shown, dlListExpandedNow)`만 그리고 `dlRowsKey` 서명에 펼침 상태(`x|`/`f|`)를 넣어 토글 때만 다시 그립니다.

### ② [기록 요약] 확인 실패 분류 바로가기 · 사유 라벨 분류 병기 (`UpdateHistory`, `MainActivity`)
- **바로가기 버튼:** `checkFilterShortcutLabel(filter, records)` → `확인 · HTTP 5xx 1`(새 키 `s_upd_filter_shortcut`, 6개 언어, 카드 칩과 같은 분류 이름·건수 배지). `[기록 요약]` 다이얼로그에 기록이 있는 확인 실패 분류(칩 순서)마다 최대 2개(`SUMMARY_MAX_FILTER_SHORTCUTS = 2`, 전체 버튼 6개 이하: `maxShortcuts = min(2, max(0, 6 - (기본 버튼 수)))`)를 붙이고, 누르면 `applyCheckFilterShortcut`이 그 분류 칩을 켜고 기록 영역을 펼쳐 다시 그립니다.
- **분류 병기:** `reasonLabel`의 `REASON_SERVER`가 `HTTP 503 (HTTP 5xx)`처럼 코드와 분류를 함께 표시합니다(요약 줄·건수 줄·최신 실패 라벨·상세 제목 공통). 전체 문장 `reasonText`("GitHub 서버 오류 (HTTP 503)")는 그대로.

### ③ 대기 APK 캐시 공유 · 설치 전 호환성 검사 (`Update`, `InstallCheck`, `UpdateHistory`)
- **한 번의 아카이브 읽기:** `Update.readPendingArchive`가 `getPackageArchiveInfo(..., GET_SIGNING_CERTIFICATES)`를 한 번만 불러 서명·`PendingMeta`(minSdk·versionCode·versionName·byte 크기)·`InstallArchive`(패키지명·정규화 서명 이력·versionCode)를 함께 만들고, `PendingMetaCache`·`InstallArchiveCache`(path·NOFOLLOW 크기·mtime 키, 심볼릭 링크/0바이트/상한 초과 거부)가 기존 서명 캐시와 함께 이를 공유합니다. `pendingApkMeta`·`pendingApkInstallArchive`·`pendingMetaLine`("versionCode 62 · minSdk 31")로 대기 APK 요약 줄에 메타데이터를 붙입니다. `deletePendingApk`에서 세 캐시를 모두 비웁니다.
- **설치 전 호환성 검사:** 새 순수 Java 클래스 `InstallCheck`(OK·PACKAGE_MISMATCH·SIGNER_MISMATCH·DOWNGRADE, `normalizeFingerprints`·`sameSigners`·`signersCoverInstalled`(회전 서명 이력 허용)·`isDowngrade`·`check`·`messageKey`·`shortKey`). `Update.install` 작업 스레드가 설치 세션을 열기 전에 `installBlockedReason(app, v)`로 패키지명·서명·versionCode를 확인하고, 막히면 `install-blocked:<사유>`를 기록해 카드·기록·상세에 `s_install_block_*` 설명(6개 언어)과 `s_install_short_*` 라벨로 알립니다. 알 수 없는 아카이브 값은 막지 않습니다(시스템 설치 관리자가 최종 판단).
- **새 사유:** `UpdateHistory.REASON_INSTALL_BLOCKED = 25`, `installBlockReason`, `reasonKind`/`reasonText`/`reasonLabel`/`downloadDetailMessage` 분기, 재시도 불가(`downloadRetryable` 거짓).

### ④ 다이얼로그 높이 예산 `DialogFit` (`Ui.showButtons`, `DialogFit`)
- **85% 예산·최소 스크롤·상단 버튼 보호:** 새 순수 Java 클래스 `DialogFit` — `BUDGET_FRACTION = 0.85f`·`MIN_SCROLL_DP = 72`, `budgetPx`·`chromeHeightPx`·`scrollMaxHeightPx`·`boxCapPx = min(INT_MAX, max(budget, chrome + scrollMax))`. `Ui.showButtons`가 실제로 잰 제목·버튼 열 높이(고정 부분)로 계산해, 버튼 5~6개가 세로로 쌓여 고정 부분이 85% 예산을 넘어도 상자 높이를 고정 부분 + 최소 스크롤까지 늘려 하단 버튼이 잘리지 않게 합니다(v0.6.0의 추정 `buttonReserve` 공식 대체).

### ⑤ 심층 감사
- **[진단 공유] 머리말의 고아 분류 필터 (`MainActivity.shareUpdateDiagnostics`):** 저장된 필터를 그대로 넘겨, 기록이 회전해 사라진 분류 필터면 카드에는 `전체`로 보이는데 공유 머리말에는 `HTTP 5xx`로 남던 문제를 `effectiveFilter`·`downloadEffectiveFilter` 적용으로 고쳤습니다.
- **막힌 설치 상세에 내부 토큰 노출 (`UpdateHistory.downloadDetailMessage`):** `install-blocked:signer_mismatch` 같은 내부 토큰을 사유 줄에 그대로 보여 주던 것을 `reasonText`의 설명 문장으로 바꿨습니다.
- **세로 버튼 5~6개 다이얼로그 잘림 (`Ui.showButtons`):** v0.6.0의 `buttonReserve` 추정치는 큰 글꼴·작은 화면에서 실제 버튼 높이를 못 따라가 하단 버튼이 잘릴 수 있어, 실제 높이 측정 + `DialogFit.boxCapPx`로 대체했습니다.
- **같은 아카이브를 세 번 읽던 문제 (`Update`):** 카드 갱신·업데이트 팝업·설치 직전이 각각 `getPackageArchiveInfo`를 호출하던 것을 `readPendingArchive` 한 번으로 모으고(서명·메타·호환성 캐시), 설치 직전 검사는 카드가 채운 `InstallArchiveCache`를 재사용합니다.
- **해외 동향(2026-12-30 15:1x KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29 15:37 UTC, README 문서만)·열린 PR 3개(#68·#66·#55)·릴리스 `v0.25`/`engine-3`/`engine-ayn-5` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, tryptz `999feda` v1.1.6, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, snoozeGG/LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로.
- **UI 규칙 유지:** 원형 `ⓘ`/`×` 아이콘, 아코디언 헤더 전체 48 dp 터치, 순수 화이트/블랙 단색(그라데이션 0%), 날짜·시간·숫자 직접 편집·범위 밖 차단, 십진 `KB`/`MB` 표기 그대로입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **28,334검사**(v0.6.1 27,878 → +456, 신규 `v062`·새 Lang 키 포함), `UpdateFeedTest` 658, `RedirectTest` 52, `InstallSessionTest` 115, `PacksFsTest` 204, `api_check` ok(minSdk 31, 14,998참조 · 167클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging`: `dev.warage.smoothos` versionCode `62` versionName `0.6.2`, 권한 9개 유지.
- 실서명 APK: **1,105,816바이트 (1,105.82 KB · 1.11 MB)**, SHA-256 `7255aca576098b0fcff2bfc234d52f9f18885886507735074844750221d4f61c`.
- `/workspace/downloads/SmoothOS-0.6.2.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.6.2.apk: OK`.
- 라이브 프로브(2026-12-30 15:17 KST 무렵, 공개 `releases/latest`): tag `v0.6.2`·draft false·prerelease false(Latest, release id `503509279`), 자산 `SmoothOS-0.6.2.apk` 1,105,816바이트(1,105.82 KB · 1.11 MB)·`SmoothOS-0.6.2.apk.sha256` 85바이트(asset digest `sha256:98da1b8f9f3b0dde918b4dbcce736108b39f8da724148dba1f938d3951dcc36f`), API `digest`=`sha256:7255aca576098b0fcff2bfc234d52f9f18885886507735074844750221d4f61c` == APK SHA-256 == `.sha256` 파싱값 == 302 `Location`으로 받은 파일 SHA-256. `UpdateFeed.parse` ok·`r.tag=0.6.2`·`apkSize=1105816`·`shaListed=true`·`News.newer(0.6.2, 0.6.1)=true`·`News.newer(0.6.2, 0.6.2)=false`·`News.newer(0.6.1, 0.6.2)=false`·노트 4,001자(collapsible, full 3,712자)·`Vrr.downloadUrl` 허용·`Vrr.isAllowedReleasePageUrl` 허용·`UpdateFeed.isIntactApk(downloaded)=true`.
- **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.6.2/SmoothOS-0.6.2.apk` → 302, `Location` **947자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). 같은 리다이렉트 루프(`UpdateFeed.downloadWithRetries`·`Redirects.follow`)로 실제 APK를 받아 200·1,105,816바이트·SHA-256 == digest·`isIntactApk=true`, `atBytes` 102조각, 진행 이벤트 22개(첫 `bytes=1378/1105816@1#0`, 마지막 `bucket=10:99@1`). `.apk.sha256` 자산은 `fetchShaOrNull`로 302를 따라 200·85바이트·digest 일치.
- **라이브 프로브의 v0.6.2 기능 확인(같은 실행, 빌드 산출물 `out/v062/classes` 기준):** `checkFilterShortcutLabel` 5xx=`확인 · HTTP 5xx 1`·403=`확인 · HTTP 403 1`·timeout=`확인 · 시간 초과 1`·offline=`확인 · 오프라인 1`·other=`확인 · 그 밖의 실패 0`·all=`확인 · 전체 5`; `visibleCheckFilters=[0, 1, 2, 3, 8, 4, 10]`; 접기 `checkListCollapsible` 5=false·6=true·10=true·`downloadListCollapsible` 6=true, `visibleCheckRecords` 접힘 5·펼침 10·`visibleDownloadRecords` 접힘 5·첫/끝 `atMs` 1798620000000/1798619996000; `listToggleLabel` `자세히 보기`/`접기`·`checkListToggleA11y` `확인 기록 10건 자세히 보기`/`…접기`·`downloadListToggleA11y` `다운로드 기록 10건 자세히 보기`; `block(…, false)` 제목 `확인 기록 (최근 10건)`·6줄, `historyCard(…, false)` 7줄·요약 줄 유지, 펼침 11줄; `reasonLabel` 503=`HTTP 503 (HTTP 5xx)`·`HTTP 500 / timed out`=`HTTP 500 (HTTP 5xx)`·404=`HTTP 404`·429=`HTTP 429`; `summaryLine` `성공 1 · 실패 4 · 사유별 HTTP 503 (HTTP 5xx) ×1 · HTTP 403 ×1 · 시간 초과 ×1 · 오프라인 ×1`; `newestCheckFailureLabel`=`HTTP 503 (HTTP 5xx)`·`newestDownloadFailureLabel`=`HTTP 503 (HTTP 5xx)`·`downloadCountsLine` `… HTTP 503 (HTTP 5xx) ×1`·`downloadDetailTitle` `받기 실패 상세 · HTTP 5xx`; `summaryDialogBody` 확인 분류 줄 `확인 실패 분류 · HTTP 403 1 · HTTP 5xx 1 · 시간 초과 1 · 오프라인 1 · 그 밖의 실패 0`; `InstallCheck.check` ok/rotation(ok)/pkg=`package_mismatch`/signer=`signer_mismatch`/downgrade=`downgrade`/unknown=`ok`·`messageKey`=`s_install_block_signer`·`shortKey`=`s_install_short_downgrade`·`normalizeFingerprints` 소문자·정렬·중복 제거; `install-blocked:signer_mismatch` `reasonKind=25`·`reasonText`(downgrade) 문장·`reasonLabel`(package)=`패키지 불일치`·`downloadRetryable=false`·`downloadNextAction`=""·`downloadDetailTitle`=`받기 실패 상세 · 서명 불일치`·`downloadDetailMessage` 설명 포함·실패 분류=9(그 밖의 실패); `DialogFit` budget640=544·budget800=680·chrome 252·scrollRoom 324·scrollFloor 72·scrollOver 72·capNormal 544·cap6 628·capShort 100; `pendingMetaLine` `versionCode 62 · minSdk 31`/`minSdk 31`/""; 6개 언어 `credit=true`(v0.6.2·VrrTest v062·PendingMetaCache·InstallArchiveCache·InstallCheck·DialogFit·boxCapPx·checkListCollapsible·checkFilterShortcutLabel)·단축 라벨·토글 라벨·`s_install_block_signer` 길이 ko 67·en 125·zh-CN 52·zh-TW 54·ja 66·th 111; `versionCode=62`·`CANCEL_POLL_MS=250`·`DOWNLOAD_TOTAL_MS=180000`·`whatsNew.title=새 소식 · v0.6.2`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 기록 6건 이상 접기/펼치기 버튼의 터치·TalkBack 낭독과 저장 상태 복원, [기록 요약] 확인 실패 분류 바로가기 버튼(최대 2개·6버튼 세로 열)의 실제 높이·탭 동작, `HTTP 503 (HTTP 5xx)` 라벨 줄바꿈, 대기 APK 메타데이터(versionCode·minSdk) 줄과 `PendingMetaCache`·`InstallArchiveCache`의 실제 아카이브 1회 읽기, 설치 전 호환성 검사(`InstallCheck`)가 실제로 막는 경우의 카드·기록·상세 문구, `DialogFit` 높이 예산의 실기기 배치(특히 작은 화면·큰 글꼴)는 직접 확인하지 않았습니다(JVM 검사·소스 계약·컴파일·서명·리소스 덤프 기준). 실제 다운로드·설치·TalkBack 낭독은 실행하지 않았습니다.

## 0.6.1 (2026-12-30)

`v0.6.0` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 61). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① HTTP 5xx · 오프라인/TLS 전용 다음 행동 · 5xx [다시 받기] (`UpdateHistory`)

- **HTTP 5xx 다음 행동:** `downloadNextAction`이 HTTP 500~599(`REASON_SERVER`)에 `s_dl_next_5xx`("서버가 잠시 응답하지 않았어요(HTTP 5xx). 잠시 뒤 [다시 받기]를 눌러 주세요.", 6개 언어)를 돌려주고, `nextActionLine`(확인 기록)에는 `s_upd_next_5xx`("[업데이트 확인]을 다시 눌러 주세요.")를 붙입니다.
- **5xx 재시도 허용:** `downloadRetryable`이 `REASON_SERVER`를 허용해 최신 5xx 실패 상세에 `[다시 받기]`가 붙습니다(`HTTP 503 / connect timed out`처럼 HTTP 코드가 먼저인 사유도 5xx).
- **5xx 상세 제목:** `downloadDetailTitle`이 5xx를 코드 하나 대신 클래스 이름 `받기 실패 상세 · HTTP 5xx`로 정리합니다(다른 분류는 그대로).
- **오프라인/TLS 문구 보강:** 받기 실패의 오프라인 안내가 받기 전용 `s_dl_next_offline`("…확인한 뒤 [다시 받기]를 눌러 주세요.")로, TLS는 `s_dl_next_tls`·`s_upd_next_tls`("보안 연결(TLS)을 확인하지 못했어요. Wi‑Fi나 모바일 네트워크를 바꿔 다시 시도해 주세요.")로 나뉩니다.

### ② 최근 4초 구간 평균 남은 시간 `EtaWindow` (`UpdateFeed`, `Update`, `MainActivity`)

- **`UpdateFeed.EtaWindow`:** `ETA_WINDOW_MS = 4_000L`·`ETA_WINDOW_MAX_SAMPLES = 32`, `reset`·`add(done, elapsedMs)`·`size`·`etaSeconds(total[, nowElapsedMs])`·`etaText(total[, nowElapsedMs])`. 최근 4초 표본의 받은 양 변화로 속도를 내고 구간은 최소 `ETA_MIN_ELAPSED_MS`(1초)를 보장합니다. `nowElapsedMs`(시도 현재 경과 시간)를 넣으면 새 표본 없이 흐른 멈춤 시간이 속도를 떨어뜨려 추정이 얼지 않고 늘어나며, 표본이 창 밖으로 밀리면 생략(-1)합니다. 1시간 초과·완료·0바이트·전체 크기 모름은 생략, 음수·비단조·중복 표본은 무시합니다.
- **배선:** `Update.etaWindow`에 `atBytes`마다 표본을 넣고, 새 받기 시작과 `Retrying.retrying`(재시도)에서 `etaWindow.reset()` + `tryStartedNanos` 재설정으로 창과 시계를 함께 비웁니다. `Update.etaText(total)`이 `tryElapsedMs()`를 넘겨 문장을 만들고, `MainActivity.progressText`는 `snap.percent < 100`일 때 이 문장을 진행 줄에 붙입니다(재시도 제한 제거 — 그 시도의 창이 1초를 넘기면 표시).

### ③ 확인 기록 실패 분류 필터 · 건수 요약 · `effectiveFilter` 패리티 (`UpdateHistory`, `Update`, `MainActivity`)

- **새 분류:** `FILTER_OFFLINE = 10`, `CHECK_CATEGORY_FILTERS`(HTTP 403 → HTTP 5xx → 시간 초과 → 오프라인 → 그 밖의 실패), `checkFailureClass`(성공·취소 없음, 모든 확인 실패가 정확히 한 분류). 저장값은 `"3"`·`"8"`·`"4"`·`"10"`·`"9"`이고 기존 `"1"`/`"2"`는 그대로 읽습니다.
- **칩·요약:** `checkFilterLabel`(건수 배지, 10 상한)·`visibleCheckFilters`(기록 있는 분류 + 선택 분류 유지, 빈 기록은 기본 3칩만)·`checkCategoryCountsLine`("HTTP 403 1 · HTTP 5xx 1 · 시간 초과 1 · 오프라인 1 · 그 밖의 실패 1", 실패 없음 → `실패 없음`)·`checkShareClassLine`("확인 실패 분류: …"). `filtered`·`filterEmpty`·`filterStateLine`이 분류 필터를 지원합니다.
- **`effectiveFilter` 패리티 (PayCal v0.6.6):** 전체·성공·실패 기본 칩은 0건이어도 유지, 빈 기록은 복원한 필터 유지, 사라진 실패 분류만 `전체`로(저장값도 정리). `MainActivity.refreshSmooth`의 빈 기록 전체 초기화를 제거하고, 카드 아래 3칩 밑에 분류 칩(두 칩씩 한 줄, `UPD_CAT = 460`, 48dp)을 그립니다(`renderUpdCategoryChips`).
- **[기록 요약]·[진단 공유] 확장:** `summaryDialogBody` 확인 쪽에 `확인 실패 분류 · …` 줄(실패가 있을 때만), `diagShareBody` 머리말 마지막 줄에 `확인 실패 분류: …`를 더합니다.

### ④ `[진단 복사]` 보고서 본문 동기화 (`UpdateHistory.reportBlock`, `downloadHistoryReportBlock`)

- **확인 기록 보고서:** `reportBlock`(두 오버로드)에 확인 성공률 추세(`checkTrendLine`)와 실패가 있을 때 `확인 실패 분류 · …`(`s_upd_check_cat_counts`) 줄을 붙입니다.
- **받기 기록 보고서:** `downloadHistoryReportBlock`에 받기 성공률 추세(`downloadTrendLine`)와 실패가 있을 때 `실패 분류 · …`(`s_dl_cat_counts`) 줄을 붙입니다.
- 두 블록 모두 200자 줄 상한(`clipLine`)을 그대로 통과하고, `[진단 복사]`·`[진단 공유]`가 같은 통합 보고서를 씁니다.

### ⑤ 지운 기록 1회 되돌리기 (`Update`, `MainActivity`, `UpdateHistory`)

- **한 번만 보관:** `clearCheckHistory`·`clearDownloadHistory`가 지우기 전 원문(다운로드는 v0.4.9/v0.5.0 단일 결과 키까지)과 건수를 같은 잠금(`CHECK_HISTORY_LOCK`·`DOWNLOAD_HISTORY_LOCK`) 안에서 메모리에 보관합니다. `undoClearCheckHistory`·`undoClearDownloadHistory`는 보관분을 한 번 쓰고 비우며, 그사이 새 기록이 있으면 덮어쓰지 않고 `false`를 돌려줍니다. `clearedCheckHistoryCount`·`clearedDownloadHistoryCount`.
- **확인 창:** 지운 직후 `clearUndoTitle`·`clearUndoBody`("확인 기록 3건을 지웠어요. 지금 [되돌리기]를 누르면 그대로 돌아옵니다(한 번만 되돌릴 수 있어요).")로 `[되돌리기]`·`[닫기]` 확인 창을 띄우고, 되돌리면 `undoDoneToast`를 보여 줍니다(없으면 `되돌릴 … 기록이 없습니다`).

### ⑥ 심층 감사

- **회전·테마 재구성 뒤 받기 행과 분류 칩이 사라지던 문제 (`MainActivity.build`):** `renderDownloadRows`·`renderDlCategoryChips`·`renderUpdCategoryChips`는 서명 문자열(`dlRowsKey`·`dlCatChipKey`·`updCatChipKey`)이 같으면 다시 그리지 않는데, `build()`가 화면을 새로 만들 때(회전·가로 폭 변경·시스템 라이트/다크 전환) 이 캐시들을 비우지 않아 새 빈 컨테이너에 이전 서명이 그대로 남았습니다 — 받기 행과 받기/확인 분류 칩(새 `updCatChipKey` 포함)이 기록·필터·언어가 바뀔 때까지 빈 채로 남던 버그입니다. `build()` 시작에서 `dlRowsKey`·`dlCatChipKey`·`updCatChipKey`를 비우고 `recordsCompressedNow = false`로 되돌립니다. 회귀: `VrrTest v061` 소스 계약.
- **확인 분류 칩 View ID 충돌 (`MainActivity`):** 처음 잡은 `UPD_CAT = 430`이 받기 분류 칩(`DL_CAT = 420` + 행×10 → 420~451)과 겹쳐 같은 화면에 중복 View ID가 생길 수 있었습니다 → `UPD_CAT = 460`으로 옮겼습니다. 회귀: `VrrTest v061` 소스 계약.
- **재시도 중 남은 시간이 영영 숨던 문제 (`MainActivity.progressText`):** v0.5.8은 `snap.attempt <= 1`일 때만 남은 시간을 보여 재시도 중엔 표시하지 않았는데, `EtaWindow`는 재시도 시작 때 창과 시계를 함께 비우므로 재시도 시도에서도 1초가 지나면 표시하도록 제한을 없앴습니다. 회귀: `VrrTest v061` 소스 계약·`UpdateFeedTest`.
- **확인 필터 파싱 호환 (`UpdateHistory.filterFromStored`):** 확인 기록 필터에 분류 값이 생기면서 `"3"`을 예전처럼 `전체`로 버리지 않고 HTTP 403으로 읽으며, 알 수 없는 값(`"99"` 등)만 `전체`로 떨어집니다. 회귀: `VrrTest v061` 왕복 검사.
- **해외 동향(2026-12-30 14:0x KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29 15:37 UTC, README 문서만)·열린 PR 3개(#68·#66·#55)·릴리스 `v0.25`/`engine-3`/`engine-ayn-5` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, tryptz `999feda` v1.1.6, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, OneOS `9c8fb94` v0.5.79, SmoothNya `a6c1b30` v2.1.0, Framely `8c216c0` v1.0.12, LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. 새 OPD2515 주변 저장소(`Frederic711/SmartPalm` 12-29 손바닥 필터 C++, macOS·iPadOS·Linux 포팅 다수)는 프레임 보간·LTPO 앱이 아닙니다.
- **UI 규칙 유지:** 원형 `ⓘ`/`×` 아이콘, 아코디언 헤더 전체 48 dp 터치, 순수 화이트/블랙 단색(그라데이션 0%), 날짜·시간·숫자 직접 편집·범위 밖 차단, 십진 `KB`/`MB` 표기 그대로입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **27,878검사**(v0.6.0 27,356 → +522, 신규 `v061`·새 Lang 키 포함), `UpdateFeedTest` 658검사(v0.6.0 634 → +24, `EtaWindow`), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 14,757참조 · 160클래스), 6개 언어 448문장, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 61 / versionName 0.6.1, 권한 9개 그대로(새 권한 0). APK `classes.dex`에 새 심볼(`EtaWindow`·`etaWindow`·`undoClearCheckHistory`·`undoClearDownloadHistory`·`clearUndoBody`·`undoDoneToast`·`checkFailureClass`·`visibleCheckFilters`·`checkCategoryCountsLine`·`checkShareClassLine`·`FILTER_OFFLINE`·`CHECK_CATEGORY_FILTERS`·`s_dl_next_5xx`·`s_upd_check_cat_counts`·`renderUpdCategoryChips`·`SmoothOS/0.6.1`·`VrrTest v061`) 확인.
- 실서명 APK: **1,097,624바이트 (1,097.62 KB · 1.10 MB)**, SHA-256 `713fd0ba3c47bbf1024bb0812960b5d91a788ef13e541c8740174c3a7897b20b`.
- `/workspace/downloads/SmoothOS-0.6.1.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.6.1.apk: OK`.
- 라이브 프로브(2026-12-30 14:0x KST 무렵, 공개 `releases/latest`): tag `v0.6.1`·draft false·prerelease false(Latest, release id `503448453`), 자산 `SmoothOS-0.6.1.apk` 1,097,624바이트(1,097.62 KB · 1.10 MB)·`SmoothOS-0.6.1.apk.sha256` 85바이트(asset digest `sha256:322d77b425a570e544f7d6ab20dbb2dd5b361086d926a80a47d68f6e83e4c87e`), API `digest`=`sha256:713fd0ba3c47bbf1024bb0812960b5d91a788ef13e541c8740174c3a7897b20b` == APK SHA-256 == `.sha256` 파싱값 == 302 `Location`으로 받은 파일 SHA-256. `UpdateFeed.parse` ok·`r.tag=0.6.1`·`apkSize=1097624`·`shaListed=true`·`News.newer(0.6.1, 0.6.0)=true`·`News.newer(0.6.1, 0.6.1)=false`·`News.newer(0.6.0, 0.6.1)=false`·노트 4,001자(collapsible, full 3,668자)·`Vrr.downloadUrl` 허용·`Vrr.isAllowedReleasePageUrl` 허용·`UpdateFeed.isIntactApk(downloaded)=true`.
- **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.6.1/SmoothOS-0.6.1.apk` → 302, `Location` **949자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). 같은 리다이렉트 루프(`UpdateFeed.downloadWithRetries`·`Redirects.follow`)로 실제 APK를 받아 200·1,097,624바이트·SHA-256 == digest·`isIntactApk=true`, `atBytes` 69조각, 진행 이벤트 22개(첫 `bytes=16384/1097624@1#0`, 마지막 `bucket=10:99@1`). `.apk.sha256` 자산은 `fetchShaOrNull`로 302를 따라 200·85바이트·digest 일치.
- **라이브 프로브의 v0.6.1 기능 확인(같은 실행, 빌드 산출물 `out/v061/classes` 기준):** `checkFailureClass` ok=0·403=3·500=8·`HTTP 503 / connect timed out`=8·timeout=4·offline=10·404/TLS/unknown=9; `CHECK_CATEGORY_FILTERS=[3, 8, 4, 10, 9]`·`FILTER_OFFLINE=10`; 저장값 왕복 3·8·4·10·9, 99→0; 확인 분류 합계 5 = `checkFailureCount` 5; 칩 `HTTP 5xx 1`·`오프라인 1`·`그 밖의 실패 1`·`전체 1`·건수 10 상한 `HTTP 5xx 10`; `visibleCheckFilters(all)=[0,1,2,3,8,4,10,9]`·선택 0건 5xx `[0,1,2,3,8]`·빈 기록 `[0,1,2]`·null `[0,1,2]`; `effectiveFilter` okZero=1·빈 기록 ok=1·빈 기록 5xx=8·5xx=8·offline=10·사라진 timeout=0·미지 99=0; 빈 상태 `HTTP 5xx 기록이 없습니다.`·`필터 선택: HTTP 5xx 1`; 확인 분류 줄 `HTTP 403 1 · HTTP 5xx 1 · 시간 초과 1 · 오프라인 1 · 그 밖의 실패 1`·성공만=`실패 없음`·공유 줄 `확인 실패 분류: …`; `nextActionLine` 5xx=`…[업데이트 확인]을 다시 눌러 주세요.`·TLS=`…다시 확인해 주세요.`; `downloadNextAction` 500/`503 / connect timed out`=`…잠시 뒤 [다시 받기]를 눌러 주세요.`·TLS=`…다시 시도해 주세요.`·offline=`…[다시 받기]를 눌러 주세요.`·404=""; `downloadRetryable` 500/503/599/timeout=true·403/404/429=false; `downloadDetailTitle` 503=`받기 실패 상세 · HTTP 5xx`·상세 다음 행동 true·행 TalkBack next true; 되돌리기 제목·본문(`확인 기록 3건을 지웠어요. … 한 번만 되돌릴 수 있어요).`)·토스트(`확인 기록 3건을 되돌렸습니다.`·`되돌릴 다운로드 기록이 없습니다.`·`다운로드 기록 2건을 되돌렸습니다.`); `reportBlock` 8줄(끝 2줄 `확인 성공률 추세 · 이전 2건 50% → 최신 1건 100% (상승)`·`확인 실패 분류 · … 5xx 1 …`), `downloadHistoryReportBlock` 7줄(끝 2줄 `성공률 추세 …`·`실패 분류 · … 5xx 1 …`); `summaryDialogBody` 확인 분류 줄 포함 9줄; `diagShareBody` 머리말 4줄(마지막 `확인 실패 분류: HTTP 403 0 · HTTP 5xx 1 · …`); `EtaWindow` 4,000 ms·최대 32표본·3표본 `남은 시간 약 7초`·2초 멈춤 14초·긴 멈춤 -1·reset 뒤 size 0·-1; 6개 언어 신규 문구·분류 줄 길이 ko 65·en 89·zh-CN 55·zh-TW 55·ja 64·th 95(≤200)·credit(v0.6.1·VrrTest v061·EtaWindow·checkCategoryCountsLine·undoClearCheckHistory·clearUndoBody·s_dl_next_5xx) 모두 true; `versionCode=61`·`VERSION=0.6.1`·`CANCEL_POLL_MS=250`·`DOWNLOAD_TOTAL_MS=180000`·`whatsNew.title=새 소식 · v0.6.1`; 실서버 다운로드 SHA == digest.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 HTTP 5xx 상세 제목·[다시 받기]·안내 문구, 최근 4초 남은 시간(`EtaWindow`)의 실제 줄바꿈과 멈춤 반영, 확인 기록 실패 분류 칩(두 칩씩·최대 3줄)과 필터 복원, [진단 복사] 보고서의 추세·분류 줄, 지운 직후 [되돌리기] 확인 창과 복원 동작은 직접 확인하지 않았습니다(JVM 검사·소스 계약·컴파일·서명·리소스 덤프 기준). 실제 다운로드·설치·TalkBack 낭독은 실행하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.6.1` · versionCode `61` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.6.1.apk` (1,097,624바이트 · 1,097.62 KB · 1.10 MB) + `SmoothOS-0.6.1.apk.sha256` (85바이트)
- SHA-256: `713fd0ba3c47bbf1024bb0812960b5d91a788ef13e541c8740174c3a7897b20b`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.6.0 (2026-12-30)

`v0.5.9` 위에 업데이트할 수 있는 마이너 도약 버전입니다(versionCode 60). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① [기록 요약] 확장 · 기록 지우기 바로가기 (`UpdateHistory`, `MainActivity`, `Lang`)

- **성공률 추세 줄:** `UpdateHistory.downloadTrendLine`이 최신 1건의 성공 여부와 그 이전 기록들의 성공률을 비교해 `성공률 추세 · 이전 9건 44% → 최신 1건 100% (상승)`처럼 보여 줍니다(취소·실패는 비성공으로 셈, 2건 미만·null은 생략). `checkTrendLine`은 확인 기록용 `확인 성공률 추세 · 이전 3건 67% → 최신 1건 100% (상승)`을 만듭니다. 방향 단어는 `s_trend_up`·`s_trend_down`·`s_trend_same`(상승·하락·유지, 6개 언어)입니다.
- **실패 분류별 건수 줄:** `UpdateHistory.downloadCategoryCountsLine`이 칩과 같은 순서·이름으로 `HTTP 403 1 · HTTP 5xx 0 · 시간 초과 0 · 체크섬 0 · 체크섬 파일 손상 1 · 저장 공간 부족 0 · 그 밖의 실패 0`을 만듭니다(유효 기록 없음 → 빈 문자열, 실패 없음 → `실패 없음`). `summaryDialogBody`가 확인·다운로드 통계 줄 바로 아래에 추세 줄과 `실패 분류 · …`(`s_dl_cat_counts`) 줄을 차례로 넣습니다.
- **확인/다운로드 기록 지우기 바로가기:** `MainActivity.showUpdateSummaryDialog`가 `[기록 요약]` 다이얼로그에 기록이 있는 쪽만 `[확인 기록 지우기]`(`s_dl_summary_clear_checks`) · `[다운로드 기록 지우기]`(`s_dl_summary_clear_downloads`) 버튼을 더합니다. 누르면 바로 지우지 않고 기존 건수 확인 창(`confirmClearUpdateHistory`·`confirmClearDownloadHistory`)을 한 번 더 거칩니다. 버튼은 `[확인 기록 지우기] · [다운로드 기록 지우기] · [복사] · [닫기] · [공유]` 순 최대 5개이고 `Ui.dialogButtons`로 세로 한 열에 쌓이며 본문 선택(`setTextIsSelectable`)은 그대로입니다.

### ② 실패 분류 필터 확장(HTTP 5xx · 그 밖의 실패) · [진단 공유] 머리말 (`UpdateHistory`, `MainActivity`, `Lang`)

- **새 분류 상수:** `FILTER_HTTP_5XX = 8` · `FILTER_OTHER = 9`, `DOWNLOAD_CATEGORY_FILTERS` 7개 — HTTP 403 → HTTP 5xx → 시간 초과 → 체크섬 → 체크섬 파일 손상 → 저장 공간 부족 → 그 밖의 실패. 저장값은 `"8"`·`"9"`이고 기존 `"1"`~`"7"`은 그대로 읽습니다. 칩 라벨은 `HTTP 5xx 1` · `그 밖의 실패 1`(`s_dl_cat_other`: 그 밖의 실패·Other failure·其他失败·其他失敗·その他の失敗·ความล้มเหลวอื่นๆ).
- **모든 실패 1:1 분류 (`downloadFailureClass`):** HTTP 500~599(`REASON_SERVER`) → HTTP 5xx — HTTP 코드 분류가 타임아웃 단어보다 먼저라 `HTTP 503 / connect timed out`도 HTTP 5xx입니다. HTTP 404/429·오프라인·TLS·릴리스/주소·too large·empty·알 수 없는 실패·빈 사유 실패 → 그 밖의 실패. 성공과 사용자 취소(`interrupted`)만 분류가 없어 분류별 건수 합계 = 실패 수(취소 제외)가 됩니다.
- **[진단 공유] 머리말 한 줄:** `downloadShareDetailLine(dlFilter, downloads)` — `받기 이력 필터: HTTP 403 1 · 실패 분류: HTTP 403 1 · HTTP 5xx 0 · 시간 초과 0 · 체크섬 0 · 체크섬 파일 손상 0 · 저장 공간 부족 0 · 그 밖의 실패 0`(`s_dl_diag_filter_cats`, 6개 언어, 200자 `clipLine` 안). `diagShareBody` 6인자 오버로드(`version, report, filter, records, dlFilter, downloads`)가 기존 받기 요약 줄 아래에 이 줄을 붙이고 `MainActivity.shareUpdateDiagnostics`가 `dlFilterSel`을 넘깁니다. 5인자 오버로드는 전체 필터로 같은 줄을 씁니다.

### ③ 기록 한도 확대 · effectiveFilter 패리티 · 직렬화 잠금 (`UpdateHistory`, `Update`, `MainActivity`)

- **한도 10건:** `MAX_RECORDS` 5 → 10, `MAX_DOWNLOAD_RECORDS` 3 → 10, `MAX_RAW_CHARS`·`MAX_DOWNLOAD_RAW_CHARS` 16,384. 확인 10건 최악 ≈ 7.6 KB·다운로드 10건 최악 ≈ 11.5 KB가 상한 안에 들고, 이모지처럼 `Vrr.q`가 6자씩 이스케이프해 상한을 넘는 경우에는 `append`·`appendDownload`의 drop-oldest 가드가 오래된 기록부터 떨어뜨려 항상 다시 읽히는 JSON만 저장합니다. v0.5.x의 3건(다운로드)·5건(확인) 저장값은 그대로 읽히고 다음 기록에서 4·6건으로 이어집니다.
- **`downloadEffectiveFilter` 패리티 (PayCal v0.6.5 · PadCTS v1.3.20 · PadFont v1.3.17):** 전체·성공·실패 기본 칩은 사용자가 고른 대로 유지하고(성공 칩이 0건이어도 그대로) 기록이 0건이면 복원한 필터를 그대로 둡니다. 사라진 실패 분류만 전체로 되돌리고 저장값도 정리합니다. `MainActivity.refreshSmooth`에서 `dlRecords.isEmpty()`일 때 전체로 초기화하던 코드를 제거했습니다.
- **기록 직렬화 잠금:** `Update.CHECK_HISTORY_LOCK`·`DOWNLOAD_HISTORY_LOCK`을 두고 확인 기록의 `recordCheck`(실패·성공·예외 실패)·`clearCheckHistory`, 다운로드 기록의 `recordDownload`·`clearDownloadHistory`(읽기-수정-쓰기와 지우기)를 같은 잠금으로 감쌌습니다.

### ④ 심층 감사

- **빈 기록에서 복원된 분류 필터가 분류 칩 한 줄만 남기던 문제 (`UpdateHistory.visibleFilters`):** `downloadEffectiveFilter`가 빈 기록에서 분류 필터를 유지하게 되면서 `visibleFilters(empty, class)`가 `[전체, 성공, 실패, 분류]`를 돌려줘 기본 칩 3개는 숨겨진 채 분류 칩 한 줄만 화면에 남았습니다 → 유효 기록이 0건이면 기본 3칩만 돌려주도록 고쳤습니다. 회귀: `VrrTest v060`.
- **버튼이 2개를 넘어 세로로 쌓일 때 다이얼로그 본문 상한이 옛 220 dp 고정이던 문제 (`Ui.showButtons`):** `[기록 요약]`이 최대 5버튼 세로 열이 되면서 낮은 화면·큰 글꼴에서 본문 상한(`screenH - 220dp`)이 아래 버튼을 밀어낼 수 있었습니다 → 2버튼을 넘는 버튼마다 56 dp를 더 예약(`buttonReserve`)해 본문 상한을 줄입니다(5버튼·640 dp 화면: 352 dp → 252 dp). 회귀: `VrrTest v060`.
- **분류 밖 실패가 생기던 문제 (`UpdateHistory.downloadFailureClass`):** v0.5.9 분류는 HTTP 404/429·오프라인·TLS·too large·빈 사유 실패를 분류 없음으로 두어 실패 분류 합계가 실패 수와 달랐습니다 → HTTP 5xx·그 밖의 실패로 모든 실패가 정확히 한 칩에 들고 합계가 실패 수와 일치합니다. 회귀: `VrrTest v060` 1:1 합계 검사.
- **기록 10건의 이모지·따옴표 과다 JSON이 상한을 넘으면 통째로 거부되던 위험 (`UpdateHistory.append`·`appendDownload`):** `parse`가 상한 초과 값을 손상으로 거부하므로 저장 전 drop-oldest 가드를 두어 항상 다시 읽히는 JSON만 저장합니다(이모지 12자 이스케이프 12건 > 16,384 검사). 회귀: `VrrTest v060`.
- **해외 ColorOS 17 / LTPO / 프레임 보간 동향(2026-12-30 13:0x KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29, README 문서만)·열린 PR 3개(#68·#66·#55)·릴리스 `v0.25`/`engine-3`/`engine-ayn-5` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, tryptz `999feda` v1.1.6, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, OneOS `9c8fb94` v0.5.79, SmoothNya `a6c1b30` v2.1.0, Framely `8c216c0` v1.0.12, LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. 새 OPD2515 주변 저장소는 프레임 보간·LTPO 앱이 아닌 것들(12-29 `JngVedere/Spectrum` `cfe6482` 루팅·Xposed 향상 도구, macOS/iPadOS/Linux 포팅·필기 앱)이며 OPD2515 검색 상위는 WaraGe 앱들과 이들입니다.
- **UI 규칙 유지:** 원형 `ⓘ`/`×` 아이콘, 아코디언 헤더 전체 48 dp 터치, 순수 화이트/블랙 단색(그라데이션 0%), 날짜·시간·숫자 직접 편집·범위 밖 차단, 십진 `KB`/`MB` 표기 그대로입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **27,356검사**(v0.5.9 26,929 → +427, 신규 `v060`·새 Lang 키 포함), `UpdateFeedTest` 634검사, `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 14,560참조 · 159클래스), 6개 언어 448문장, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 60 / versionName 0.6.0, 권한 9개 그대로(새 권한 0).
- 라이브 프로브(2026-12-30 13:10 KST 무렵, 공개 `releases/latest`): tag `v0.6.0`·draft false·prerelease false(Latest, release id `503407706`), 자산 `SmoothOS-0.6.0.apk` 1,089,432바이트(1,089.43 KB · 1.09 MB)·`SmoothOS-0.6.0.apk.sha256` 85바이트(asset digest `sha256:5fa05a325c8b3ebb12832e32302dda2030cd4799528102f095dbfba2a4427377`), API `digest`=`sha256:b948fc00e866975ebd5c056fd1359198c6ed7a63a03b36dcf44cdc0b3b6e34be` == APK SHA-256 == `.sha256` 파싱값 == 302 `Location`으로 받은 파일 SHA-256. `UpdateFeed.parse` ok·`r.tag=0.6.0`·`apkSize=1089432`·`shaListed=true`·`News.newer(0.6.0, 0.5.9)=true`·`News.newer(0.6.0, 0.6.0)=false`·노트 4,001자(collapsible, full 3,755자)·`Vrr.downloadUrl` 허용·`Vrr.isAllowedReleasePageUrl` 허용·`UpdateFeed.isIntactApk(downloaded)=true`.
- **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.6.0/SmoothOS-0.6.0.apk` → 302, `Location` **945자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). 같은 리다이렉트 루프(`UpdateFeed.downloadWithRetries`·`Redirects.follow`)로 실제 APK를 받아 200·1,089,432바이트·SHA-256 == digest·`isIntactApk=true`, `atBytes` 100조각, 진행 이벤트 22개(첫 `bytes=1378/1089432@1#0`, 마지막 `bucket=10:99@1`). `.apk.sha256` 자산은 `fetchShaOrNull`로 302를 따라 200·85바이트·digest 일치.
- **라이브 프로브의 v0.6.0 기능 확인(같은 실행):** `MAX_RECORDS=10`·`MAX_RAW_CHARS=16384`·`MAX_DOWNLOAD_RECORDS=10`·`MAX_DOWNLOAD_RAW_CHARS=16384`; 12회 append → 확인·다운로드 모두 10건(가장 새 `at+11000`·가장 오래 `at+2000`, JSON 466자·654자); 이모지 drop-oldest 가드 `len=15505 ≤ 16384`·8건 유지·최신 유지; 기존 3건 다운로드 JSON 3건 → 4건; `downloadFailureClass` ok=0·cancel=0·403=3·500/503/599=8·`HTTP 503 / connect timed out`=8·timeout=4·404/offline/tls/unknown=9·checksum=5·asset=6·space=7; 분류 합계 8 = `downloadFailureCount` 8; 칩 `전체 3 · 성공 1 · 실패 2 · HTTP 403 1 · HTTP 5xx 1 · 시간 초과 1 · 체크섬 1 · 체크섬 파일 손상 1 · 저장 공간 부족 1 · 그 밖의 실패 1`; `visibleFilters(all)=[0, 1, 2, 3, 8, 4, 9]`·선택 0건 공간 `[0, 1, 2, 3, 8, 4, 7, 9]`·빈 기록+복원 공간 `[0, 1, 2]`·`visibleFilters(null, 5xx)=[0, 1, 2]`; `downloadEffectiveFilter` okZero=1·빈 기록 저장 ok=1·빈 기록 저장 공간=7·5xx=8·other=9·사라진 공간=0·미지 값=0; `downloadCategoryCountsLine` 7분류 `HTTP 403 1 … 그 밖의 실패 1`·성공+취소만=`실패 없음`; 추세 `성공률 추세 · 이전 2건 50% → 최신 1건 100% (상승)`/하락/유지·10건 `이전 9건 44% → 최신 1건 100% (상승)`·`확인 성공률 추세 · 이전 3건 67% → 최신 1건 100% (상승)`; `summaryDialogBody` 확인 요약→확인 추세→최신 확인 실패→빈 줄→다운로드 통계→성공률 추세→`실패 분류 · …`→최신 다운로드 실패; `downloadShareDetailLine(HTTP 403)`=`받기 이력 필터: HTTP 403 1 · 실패 분류: HTTP 403 1 · HTTP 5xx 1 · 시간 초과 0 · 체크섬 0 · 체크섬 파일 손상 0 · 저장 공간 부족 0 · 그 밖의 실패 0`·성공만=`… 실패 분류: 실패 없음`; `diagShareBody` 6인자 머리말 3줄(둘째 받기 요약·셋째 필터+분류)이고 5인자 == 6인자(전체); 6개 언어 추세·칩(`HTTP 5xx 1`/`그 밖의 실패 1`)·`확인 기록 지우기`/`다운로드 기록 지우기`·분류 줄 길이 ko 110·en 156·zh-CN 92·zh-TW 91·ja 116·th 167(≤200)·credit(v0.6.0·VrrTest v060·downloadTrendLine·checkTrendLine·downloadCategoryCountsLine·downloadShareDetailLine·CHECK_HISTORY_LOCK·DOWNLOAD_HISTORY_LOCK) true; `versionCode=60`·`VERSION=0.6.0`·`CANCEL_POLL_MS=250`·`DOWNLOAD_TOTAL_MS=180000`·`whatsNew.title=새 소식 · v0.6.0`; 실서버 다운로드 SHA == digest.
- `/workspace/downloads/SmoothOS-0.6.0.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.6.0.apk: OK`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 10건 기록 카드·압축 요약, [기록 요약]의 추세 줄·분류별 건수 줄·최대 5버튼 세로 열, [확인 기록 지우기]/[다운로드 기록 지우기] 확인 창 전환, HTTP 5xx·그 밖의 실패 칩 줄바꿈(7개 분류·두 자리 배지), [진단 공유] 머리말 셋째 줄, 빈 기록 복원 필터는 직접 확인하지 않았습니다(JVM 검사·소스 계약·컴파일·서명·리소스 덤프 기준). 실제 다운로드·설치·TalkBack 낭독은 실행하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.6.0` · versionCode `60` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.6.0.apk` (1,089,432바이트 · 1,089.43 KB · 1.09 MB) + `SmoothOS-0.6.0.apk.sha256` (85바이트)
- SHA-256: `b948fc00e866975ebd5c056fd1359198c6ed7a63a03b36dcf44cdc0b3b6e34be`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.5.9 (2026-12-30)

`v0.5.8` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 59). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 실패 상세 `[파일 지우기]` 4버튼 · 선택 복사 (`MainActivity`, `Ui`, `UpdateHistory`)

- **재시도 가능 실패 + 대기 파일 = 4버튼:** 가장 최근 실패가 재시도 가능(`downloadRetryable`)하고 검증된 대기 APK가 남아 있으면 실패 상세에 **[다시 받기] · [닫기] · [복사] · [파일 지우기]** 네 버튼을 세로 한 열로 쌓습니다(`Ui.dialogButtons`·`Ui.showButtons`, 4개 이상 버튼은 화면 폭과 관계없이 항상 세로). 이전에는 3버튼(`[다시 받기] · [닫기] · [복사]`)만 있어 대기 파일이 있어도 상세에서 지울 수 없었습니다.
- **대기 파일이 있는 그 밖의 실패:** 재시도 불가 실패에도 대기 파일이 있으면 **[복사] · [닫기] · [파일 지우기]** 3버튼을 제공합니다. 대기 파일이 없으면 기존처럼 [복사] · [닫기] 두 버튼입니다.
- **본문 선택 복사(`setTextIsSelectable`):** 실패·성공 상세와 `[기록 요약]` 다이얼로그 본문을 손으로 길게 눌러 선택해 복사할 수 있습니다(`Ui.dialogSelectable`·`Ui.dialogActionSelectable`·`Ui.dialogButtons` — 본문 TextView에 `setTextIsSelectable(true)`). 기존 `[복사]` 버튼은 그대로입니다.
- **성공 상세도 같은 선택 복사:** 성공 상세(`받기 성공 상세`)는 `[복사] · [닫기] · [파일 지우기]` 세 버튼과 선택 가능한 본문을 씁니다.
- **버튼 순서 일반화:** `Ui.showButtons(Activity, String, LinearLayout, String[], Runnable[], int, boolean)`이 라벨·동작 배열을 받아 순서대로 버튼을 만듭니다(원래 `dialogAction`의 `[보조] · [닫기] · [긍정]` 순서와 480 dp 미만 3버튼 세로 쌓기는 그대로).

### ② 다운로드 기록 실패 분류별 필터 · 건수 배지 (`UpdateHistory`, `Update`, `MainActivity`, `Lang`)

- **필터 상수·저장값:** `FILTER_HTTP_403 = 3` · `FILTER_TIMEOUT = 4` · `FILTER_CHECKSUM = 5` · `FILTER_SHA_ASSET = 6` · `FILTER_SPACE = 7` (`DOWNLOAD_CATEGORY_FILTERS`). 저장 문자열은 `"3"`~`"7"`이고 기존 `"1"`(성공)·`"2"`(실패)는 그대로 읽습니다(`downloadFilterFromStored`/`downloadFilterStored`). 확인 기록의 `filterFromStored`/`filterStored`는 0/1/2 그대로입니다.
- **분류(`downloadFailureClass`):** HTTP 403 → HTTP 403 / 시간 초과(`SocketTimeoutException`, `timed out` 등) → 시간 초과 / `checksum`·`sha256 mismatch`·`digest-disagree`·`integrity` → 체크섬 / `sha-asset:*` → 체크섬 파일 손상 / `space`·`space:*` → 저장 공간 부족. 성공·취소(`interrupted`)·분류되지 않은 실패(HTTP 404/500 등)는 분류가 없어 `전체`·`실패`에서만 보입니다.
- **칩·배지:** 전체/성공/실패 3칩 아래에 실패 분류 칩을 **두 칩씩 한 줄**로 그립니다(`renderDlCategoryChips`, `Ui.choice` 13sp, 48 dp 터치). 라벨은 `HTTP 403 1` · `시간 초과 1` · `체크섬 1` · `체크섬 파일 손상 1` · `저장 공간 부족 1`(6개 언어, `s_dl_chip_label`·`s_dl_cat_space`). TalkBack 설명에는 선택 상태가 들어갑니다.
- **`visibleFilters(records, selected)`:** `전체 · 성공 · 실패` 다음에 **기록이 있는 분류**만 보여 주고, 선택된 분류는 0건이 되어도 남겨 사용자가 다른 칩으로 옮길 수 있게 합니다. 기록이 없거나 기록 3건 압축 중이면 숨깁니다.
- **`downloadEffectiveFilter(records, filter)`:** 선택된 분류에 맞는 기록이 최근 3건에서 사라지면 `전체`로 되돌립니다. 화면이 되돌릴 때 저장된 필터도 함께 지우고(`Update.saveDownloadFilter`), 앱이 다시 시작돼 `Update.downloadFilter()`가 읽을 때도 기록이 있는데 맞는 기록이 없으면 저장값을 정리합니다(빈 렌더에서는 v0.5.3대로 저장 선택을 유지).
- **`[받기 이력 비우기]`:** 분류 필터가 남아 새 기록을 가리지 않도록 `dlFilterSel`을 `전체`로 되돌리고 저장값을 지웁니다.
- **필터별 표시:** 분류 필터를 고르면 제목(`받기 이력 N건`)·빈 상태 문구(`HTTP 403 기록이 없습니다.` 등, `s_dl_filter_none_cat`)·통계(`downloadStatsLine`)·건수 줄(`downloadCountsLine`)이 그 분류의 기록 기준으로 바뀝니다. 403/429 한도 추이(`rateLimitTrend`)는 전체 기록을 그대로 봅니다. 진단 보고서의 필터 한 줄(`downloadFilterStateLine`)도 분류 이름과 건수를 씁니다.
- **최근 실패만 `[다시 받기]`:** `newestDownloadFailure`/`isNewestDownloadFailure` — 실패 상세의 `[다시 받기]`는 **가장 최근 실패**(성공·취소 제외)이고 `downloadRetryable`이며 새 버전이 알려져 있을 때만 붙습니다. 지난 실패는 `[복사]` · `[닫기]`(대기 파일이 있으면 `[파일 지우기]`)만 제공합니다. 기록 비교는 저장된 필드(`atMs`·`ok`·`elapsedMs`·`attempts`·`error`·`detail`)로 합니다.

### ③ 대기 APK 서명 키 캐시 · 성공 상세 요약 (`Update`, `UpdateHistory`, `MainActivity`)

- **`Update.pendingApkSignerInfo(Context, version)`:** 대기 APK의 서명 지문(`Vrr.shortFingerprint` — `ecbb201c…0d9cd2`)과 설치된 앱 서명과의 비교 상태(`UpdateHistory.SIGNER_MATCH`·`SIGNER_DIFFER`·`SIGNER_UNKNOWN`·`SIGNER_NONE`)를 **경로 · 크기 · 수정 시각** 키로 캐시합니다(`pendingSignerKey`/`pendingSignerValue`). 수정 시각이 바뀌거나 파일이 바뀌면 그 자리에서 다시 읽고, 읽지 못한 아카이브도 같은 키로 기억해 초당 카드 갱신에서 PackageManager 아카이브 파싱을 반복하지 않습니다. 설치 앱 서명을 읽지 못한 경우(`SIGNER_UNKNOWN`)는 캐시하지 않고 다음 호출에서 다시 시도합니다. 심볼릭 링크·일반 파일이 아닌 항목은 읽지 않습니다.
- **`UpdateHistory.signerLine(fingerprint, state)`:** `대기 APK 서명 키 · ecbb201c…0d9cd2 · 서명 일치`(6개 언어, `s_dl_signer_line`·`s_dl_signer_match`·`s_dl_signer_differ`·`s_dl_signer_unknown`). 지문은 앞 8자리 + `…` + 뒤 6자리 15자 hex 모양만 받아들이고 그 밖은 빈 문자열입니다.
- **성공 상세 6인자 본문(`downloadSuccessDetailMessage(r, name, size, sha, fingerprint, signerState)`):** 대기 파일 요약 블록 아래에 서명 키 줄을 한 줄 붙입니다. 4인자 본문은 그대로라 지문이 없으면 이전과 같습니다. 카드의 성공 줄 길게 누르기 복사도 같은 6인자 본문을 씁니다.
- **`[파일 지우기]`·삭제 시 캐시 정리:** `Update.deletePendingApk`가 대기 파일 SHA-256 캐시(`pendingShaKey`/`pendingShaValue`)와 서명 캐시를 함께 비웁니다.

### ④ 심층 감사

- **분류 필터가 전체로 보이던 문제 (`UpdateHistory`):** `downloadHistoryBlock`·`downloadRowsTitle`·`downloadShown`·`downloadFiltered`·`downloadFilterStateLine`이 `OK`/`FAIL` 외의 값을 모두 `전체`로 정규화해, 분류 필터를 고르면 모든 기록이 보이거나 전체 건수가 찍혔습니다 → `normalizeDownloadFilter`로 분류를 그대로 유지하게 고쳤습니다. 회귀: `VrrTest v059`.
- **분류 필터 저장이 지워지던 문제 (`Update.saveDownloadFilter`):** `filterStored`(1/2만 인식)를 써서 분류 필터를 저장하면 키가 삭제(=전체)됐습니다 → `downloadFilterStored`로 저장합니다. 회귀: `v059` 왕복 검사·소스 계약.
- **기록이 밀려난 분류 필터가 남던 문제 (`Update.downloadFilter`, `MainActivity`):** 저장된 분류에 맞는 기록이 최근 3건에서 사라지면 필터를 풀 방법이 없었습니다 → `downloadEffectiveFilter`가 `전체`로 되돌리고 저장값도 정리합니다. 빈 렌더에서는 저장 선택을 유지합니다. 회귀: `v059`.
- **실패 줄 길게 누르기 복사가 대기 파일 블록을 빠뜨리던 문제 (`MainActivity.renderDownloadRows`):** 상세 다이얼로그의 `[복사]`는 대기 파일 요약을 포함하지만 실패 줄 길게 누르기는 1인자 본문을 복사했습니다 → 같은 대기 파일 인자를 넘기는 `fMsg`를 복사합니다. 회귀: `v059` 소스 계약.
- **대기 APK 서명 조회가 매번 아카이브를 파싱하던 비용 (`Update.pendingApkSigner`):** 카드 갱신·업데이트 창·성공 상세에서 호출될 때마다 PackageManager `getPackageArchiveInfo`를 불렀습니다 → 경로·크기·수정 시각 캐시(`pendingApkSignerInfo`)로 한 번만 읽습니다. 회귀: `v059` 소스 계약.
- **삭제 뒤 SHA/서명 캐시 잔존 (`Update.deletePendingApk`):** 삭제 시 `pendingShaKey`/`pendingSignerKey`를 비우지 않아 같은 경로에 같은 크기·수정 시각 파일이 놓이면 이전 검증값이 남을 수 있었습니다 → 삭제와 같은 잠금 안에서 두 캐시를 비웁니다. 회귀: `v059` 소스 계약.
- **받기 줄 갱신 서명에 SHA 앞부분 누락 (`MainActivity.dlRowsSignature`):** 실패 상세 본문에 들어가는 `shaExpected`/`shaActual`이 행 재빌드 키에 없어, 그 값만 바뀐 기록은 길게 누르기 복사가 이전 SHA를 복사할 수 있었습니다 → 서명에 두 값을 넣었습니다.
- **4버튼 다이얼로그 세로 배열 (`Ui.showButtons`):** 기존 3버튼은 480 dp 미만에서만 세로였는데 4버튼은 항상 세로 한 열로 쌓고 3버튼 이하의 기존 동작(좁은 화면 3버튼 세로·2버튼 가로)은 유지합니다. 회귀: `v059` 소스 계약.
- **해외 ColorOS 17 / LTPO / 프레임 보간 동향(2026-12-30 11:5x KST 확인 — 변동 없음):** 상류 qoqoqi `3899b31`(2026-12-29, README 문서만)·열린 PR 3개(#68·#66·#55)·릴리스 `v0.25`/`engine-3`/`engine-ayn-5` 그대로. `xizt159/LTPO-X-COS` `7b0a167` v1.0.5, tryptz `999feda` v1.1.6, suqi8/OShin `252c35a` v17.1.3955, salokrwhite/ColorX-120fps-165Hz `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, OneOS `9c8fb94` v0.5.79, SmoothNya `a6c1b30` v2.1.0, Framely `8c216c0` v1.0.12, LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. 새 루트리스 저장소 3개(`rohitsinghcoder/ltpo165` 12-29, `Aadit-A/HzFlow-ColorOS17` 12-26, `edisontumacder2011-ops/Adaptiveherts` 12-27)는 OPD2515 전용이 아니며 OPD2515 검색 상위는 WaraGe 앱 4종과 macOS 포팅(`GuangYiDing/OPPO-Pad-Mini-macOS-Release`)뿐입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **26,929검사**(v0.5.8 26,571 → +358, 신규 `v059`·새 Lang 키 포함), `UpdateFeedTest` 634검사, `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 14,464참조 · 159클래스), 6개 언어 448문장, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 59 / versionName 0.5.9, 권한 9개 그대로(새 권한 0).
- 라이브 프로브(2026-12-30 11:5x KST 무렵, 공개 `releases/latest`): tag `v0.5.9`·draft false·prerelease false(Latest, release id `503349149`), 자산 `SmoothOS-0.5.9.apk` 1,085,336바이트(1,085.34 KB · 1.09 MB)·`SmoothOS-0.5.9.apk.sha256` 85바이트, API `digest`=`sha256:343bad8f9e33e4c8376721ce7298b7035779304d0055e2482310fd41386f832f` == APK SHA-256 == `.sha256` 파싱값 == 302 `Location`으로 받은 파일 SHA-256. `UpdateFeed.parse` ok·`r.tag=0.5.9`·`apkSize=1085336`·`shaListed=true`·`News.newer(0.5.9, 0.5.8)=true`·`News.newer(0.5.9, 0.5.9)=false`·노트 4,001자(collapsible, full 3,666자)·`Vrr.downloadUrl` 허용·`Vrr.isAllowedReleasePageUrl` 허용·`UpdateFeed.isIntactApk(downloaded)=true`.
- **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.5.9/SmoothOS-0.5.9.apk` → 302, `Location` **949자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). 같은 리다이렉트 루프(`UpdateFeed.downloadWithRetries`·`Redirects.follow`)로 실제 APK를 받아 200·1,085,336바이트·SHA-256 == digest·`isIntactApk=true`, `atBytes` 68조각, 진행 이벤트 22개(첫 `bytes=16384/1085336@1#0`, 마지막 `bucket=10:99@1`). `.apk.sha256` 자산은 `fetchShaOrNull`로 302를 따라 200·85바이트·digest 일치.
- **라이브 프로브의 v0.5.9 기능 확인(같은 실행):** `downloadFailureClass` ok=0·HTTP 403=3·시간 초과=4·`checksum`/`sha256 mismatch`/`digest-disagree`/`integrity`=5·`sha-asset:len65`=6·`space:`=7·취소=0·HTTP 500=0; 칩 `전체 3 · 성공 1 · 실패 2 · HTTP 403 1 · 시간 초과 1 · 체크섬 1 · 체크섬 파일 손상 1 · 저장 공간 부족 1`; `visibleFilters(all)=[0, 1, 2, 3, 4]`·선택된 0건 저장 공간 `[0, 1, 2, 3, 4, 7]`; `downloadEffectiveFilter` 403→3·저장 공간(기록 없음)→0; `downloadFilterStateLine`=`받기 이력 필터: HTTP 403 1`; `downloadRowsTitle`=`받기 이력 1건`; `downloadHistoryBlock(403)`은 HTTP 403 기록만(추이·통계 포함); 저장 왕복 `3→3`·`7→7`·`1→1`·`9→0`; `newestDownloadFailure`=시간 초과 기록·`isNewestDownloadFailure(timeout)=true`·`checksum=false`·`ok=false`·취소 건너뜀; `signerLine`=`대기 APK 서명 키 · ecbb201c…0d9cd2 · 서명 일치`/`… 서명 불일치`/`… 설치 서명 확인 불가`·잘못된 지문 거부; 성공 상세 4인자 vs 6인자(4인자 + `\n` + 서명 줄, `pendingSummary`=`받아 둔 업데이트 파일 · SmoothOS-0.5.9.apk · 1.09 MB · SHA-256 343bad8f9e33…`); 6개 언어 서명 줄·칩·빈 문구·credit(v0.5.9·VrrTest v059·signerLine·downloadFailureClass·visibleFilters·downloadEffectiveFilter·isNewestDownloadFailure·pendingApkSignerInfo·setTextIsSelectable·dialogButtons) true; `versionCode=59`·`VERSION=0.5.9`·`shortFingerprintCert=ecbb201c…0d9cd2`·`CANCEL_POLL_MS=250`·`DOWNLOAD_TOTAL_MS=180000`; 실서버 다운로드 SHA == digest.
- `/workspace/downloads/SmoothOS-0.5.9.apk`와 `.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.5.9.apk: OK`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 분류 칩 줄바꿈·선택 강조, 최근 실패 전용 `[다시 받기]`, 4버튼 세로 배열·본문 선택(TalkBack 포함), 성공 상세 서명 키 줄, `pendingApkSignerInfo`의 PackageManager 아카이브 캐시 적중은 직접 확인하지 않았습니다(JVM 검사·소스 계약·컴파일·서명·리소스 덤프·실제 302 라이브 다운로드 기준). 실제 다운로드·설치·TalkBack 낭독은 실행하지 않았습니다.

## 0.5.8 (2026-12-30)

`v0.5.7` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 58). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 평균 속도 기반 남은 시간 (`UpdateFeed`, `Update`, `MainActivity`, `Lang`)

- **`UpdateFeed.etaSeconds(done, total, elapsedMs)` · `etaText`:** 지금까지의 평균 속도(`done / elapsedMs`)로 남은 바이트를 나눈 초를 올림으로 돌려줍니다. 전체 크기를 모르거나(chunked), 받은 양이 0, 이미 완료(`done >= total`), 경과 1초 미만(`ETA_MIN_ELAPSED_MS` 1,000 ms), 1시간 초과(`ETA_MAX_SECONDS` 3,600초)면 -1(생략)입니다. `double` 비율이라 큰 바이트 수에서도 넘치지 않고 NaN·무한대는 거부합니다.
- **`s_update_download_eta` (6개 언어):** `남은 시간 약 3초` / `about 3 s left` / `剩余约 3 秒` / `剩餘約 3 秒` / `残り約 3 秒` / `อีกประมาณ 3 วินาที`. 진행 줄은 `받는 중 45% · 621 KB / 1.1 MB · 남은 시간 약 3초`처럼 기존 크기 병기 문구 뒤에 ` · `로 붙습니다.
- **`Update.tryStartedNanos` · `tryElapsedMs()`:** 단조 시계(`System.nanoTime()`) 기준 현재 시도의 시작 시각을 `install()` 시작과 재시도 시작 때 다시 잡습니다. 진행 줄은 **첫 시도(`attempt <= 1`)·100% 미만**에서만 남은 시간을 붙여 재시도 대기 시간이 섞이지 않습니다. chunked·100%·재시도 문구는 그대로입니다.

### ② `[파일 지우기]` 확인 창 (`UpdateHistory`, `Update`, `MainActivity`, `Lang`)

- **`UpdateHistory.deleteConfirmBody(name, sizeBytes, sha256)`:** `받아 둔 업데이트 파일 · SmoothOS-0.5.8.apk · 1.08 MB · SHA-256 ecbb201c4fd3…` 요약(파일명·십진 크기·SHA-256 앞 12자)과 빈 줄, `지우면 [업데이트 설치]가 사라지고 다시 내려받아야 합니다.`(`s_dl_delete_warning`)를 돌려줍니다.
- **`MainActivity.confirmDeletePendingApk()`:** 카드와 성공 기록 상세의 `[파일 지우기]`가 바로 지우지 않고 `받아 둔 업데이트 파일을 지울까요?`(`s_dl_delete_title`) 확인 창을 먼저 띄우며, 한 번 더 `[파일 지우기]`를 눌러야 `deletePendingApkNow()`가 실행됩니다. 다운로드 중이면 창 전에 거부 토스트(`s_dl_delete_busy_toast`)를 띄웁니다.

### ③ 교차 패치 (`PadCTS v1.3.18` · `PayCal v0.6.3`): 기록 3건 이상 압축 · 결과별 건수 줄 · 통합 `[기록 요약]`

- **기록 압축(`UpdateHistory.recordsCompressible`·`recordsSummary`·`recordsToggleLabel`·`recordsToggleA11y`):** 확인 기록과 다운로드 기록이 **둘 다** `MIN_COMPRESS_RECORDS`(3)건 이상이면 두 기록 블록·필터 칩·비우기 버튼을 접고 `확인 5건(성공률 60%) · 다운로드 3건(성공률 33%)`(`s_records_summary`) 한 줄과 `[기록 펼치기]`/`[기록 접기]`(`s_records_more`/`s_records_less`) 토글만 둡니다. 펼침 상태는 settings prefs `updateRecordsOpen`에 기억하고, 한쪽이 3건 아래로 내려가면 키를 지웁니다. `[진단 복사]`/`[진단 공유]`는 압축 밖에 그대로 둡니다.
- **결과별 건수 줄(`UpdateHistory.downloadCountsLine`·`downloadCanceled`·`s_dl_counts`):** 받기 기록에 `성공 1 · 취소 1 · 실패 1 · 체크섬 파일 손상 ×1`처럼 성공·취소(`interrupted`)·실패 건수와 실패 사유별 횟수(첫 등장 순)를 한 줄로 더했고, 진단 보고서(`downloadHistoryReportBlock`)에도 `다운로드 건수:` 줄을 넣었습니다.
- **통합 `[기록 요약]` 다이얼로그(`UpdateHistory.summaryDialogBody`·`newestCheckFailureLabel`·`newestDownloadFailureLabel`):** `확인 기록 · 최근 성공률/사유 요약` / `최신 확인 실패 · 시간 초과` / 빈 줄 / `다운로드 기록 · 최근 받기 3건 중 성공 1건 (33%) · 평균 189 ms` / `최신 다운로드 실패 · 체크섬 파일 손상`을 한 창에 모아 `[복사]`·`[공유]`·`[닫기]`(`Ui.dialogAction`)를 제공합니다. 기록이 없는 쪽은 `없음`으로 표시합니다.

### ④ 심층 감사

- **빈 시각 받기 줄 TalkBack 문구 (`UpdateHistory.downloadRowA11y`):** 시각이 없거나 범위 밖인 실패 기록이 `". 탭하여 오류 사유를…"`처럼 구분자로 시작하던 문구를 힌트 문장만 읽도록 고쳤습니다(PadCTS v1.3.18 패리티).
- **설치 전달 심볼릭 링크 (`Update.hand()`):** 검증 뒤 캐시 자리의 APK가 심볼릭 링크로 바뀌어 있으면 `FileInputStream`이 대상을 따라 읽어 설치 세션에 넘길 수 있던 경로를 `isSymlinkNoFollow`·`isRegularNoFollow` 가드와 `LinkOption.NOFOLLOW_LINKS` 스트림으로 막았습니다. `Update.sha256(File)`·`UpdateFeed.sha256File`도 NOFOLLOW 스트림으로 열고 연 뒤 다시 확인합니다.
- **삭제 대상 일치 (`Update.deletePendingApk`):** 카드가 보여 주는 검증된 대기 버전(`pendingApkVersion`)과 삭제 대상이 항상 같도록 `latest()` 대신 `pendingApkVersion(c)`를 쓰게 했습니다.
- **해외 ColorOS 17 / LTPO / 프레임 보간 동향(2026-12-30 10:5x KST 확인):** 상류 qoqoqi `3899b31`(2026-12-29 15:37 UTC, README 문서만 변경 — 엔진·앱 변경 없음), 릴리스 `v0.25`/`engine-3`/`engine-ayn-5`·열린 PR 3개(#68·#66·#55) 그대로. `xizt159/LTPO-X-COS` `7b0a167`(v1.0.5), tryptz `999feda` v1.1.6, OShin `252c35a` v17.1.3955, ColorX `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, OneOS `9c8fb94` v0.5.79, SmoothNya `a6c1b30` v2.1.0, Framely `8c216c0` v1.0.12, LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. 새 루트리스 ColorOS 17 주사율 저장소 3개(`rohitsinghcoder/ltpo165` — OnePlus 15 루트리스 165/144Hz 동적 LTPO, 12-29 / `Aadit-A/HzFlow-ColorOS17` — 오프라인 루트리스 앱별 주사율, 12-26 / `edisontumacder2011-ops/Adaptiveherts` — 터치 120Hz·유휴 60Hz Magisk/KernelSU 모듈, 12-27)가 새로 보였으나 OPD2515 전용은 아니고 SmoothOS 코드에 바로 쓸 새 기법은 없었습니다. OPD2515 검색 상위는 여전히 iPadOS/macOS/Linux 포팅 저장소입니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **26,571검사**(v0.5.7 26,102 → +469, 신규 `v058`·새 Lang 키 포함), `UpdateFeedTest` **634검사**(606 → +28), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 14,314참조 · 158클래스), 6개 언어 448문장, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 58 / versionName 0.5.8, 권한 9개 그대로(새 권한 0).
- 라이브 프로브(2026-12-30 11:1x KST 무렵, 공개 `releases/latest` 기준): tag `v0.5.8`·draft false·prerelease false(Latest, release id `503309456`), 자산 `SmoothOS-0.5.8.apk` 1,081,240바이트(1,081.24 KB · 1.08 MB)·`SmoothOS-0.5.8.apk.sha256` 85바이트, API `digest`=`sha256:4b77ea952403baa8affa0b949ad6e0b4f1a336b02d5024691bb1136f3fb7e5d3` == APK SHA-256 == `.sha256` 파싱값 == 302 `Location`으로 받은 파일 SHA-256. `UpdateFeed.parse` ok·`r.tag=0.5.8`·`apkSize=1081240`·`shaListed=true`·`News.newer(0.5.8, 0.5.7)=true`·`News.newer(0.5.8, 0.5.8)=false`·노트 3,995자(collapsible, full 3,688자)·`Vrr.downloadUrl` 허용·`Vrr.isAllowedReleasePageUrl` 허용·`UpdateFeed.isIntactApk(downloaded)=true`.
- **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.5.8/SmoothOS-0.5.8.apk` → 302, `Location` **951자**(서명 쿼리 `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). 같은 리다이렉트 루프(`UpdateFeed.downloadWithRetries`·`Redirects.follow`)로 실제 APK를 받아 200·1,081,240바이트·SHA-256 == digest·`isIntactApk=true`, `atBytes` 67조각, 진행 이벤트 22개(첫 `bytes=16384/1081240@1#0`, 마지막 `bucket=10:99@1`). `.apk.sha256` 자산은 `fetchShaOrNull`로 302를 따라 200·85바이트·digest 일치.
- **라이브 프로브의 v0.5.8 기능 확인(같은 실행):** `etaSeconds` 1s 표본=1초·621 KB/1.1 MB 1.9초 표본=2초·999 ms=-1·0 B=-1·완료=-1·chunked=-1·1시간 초과=-1; `etaLine.ko`=`받는 중 45% · 621 KB / 1.1 MB · 남은 시간 약 2초`·최악 `받는 중 99% · 207.6 MB / 209.7 MB · 남은 시간 약 11초`·en `about 2 s left`; 삭제 확인 본문 `받아 둔 업데이트 파일 · SmoothOS-0.5.8.apk · 1.08 MB · SHA-256 4b77ea952403… | 지우면 [업데이트 설치]가 사라지고 다시 내려받아야 합니다.`(앞 12자·십진 MB·전체 해시 없음); `recordsCompressible`=true·2건이면 false·`recordsSummary`=`확인 5건(성공률 80%) · 다운로드 3건(성공률 33%)`·토글 `기록 펼치기`/`기록 접기`·TalkBack `기록 요약, 확인 5건 · 다운로드 3건, 기록 펼치기`/`… 기록 접기`; `downloadCountsLine`=`성공 1 · 취소 1 · 실패 1 · 체크섬 파일 손상 ×1`·진단 보고서(`downloadHistoryReportBlock`)에 `다운로드 건수:` 줄 포함; `summaryDialogBody`=`확인 기록 · 성공 4 · 실패 1 · 사유별 시간 초과 ×1 | 최신 확인 실패 · 시간 초과 | 다운로드 기록 · 최근 받기 3건 중 성공 1건 (33%) · 평균 209 ms | 최신 다운로드 실패 · 체크섬 파일 손상`; 취소 기록은 실패 라벨에서 제외; 빈 시각 TalkBack=`탭하여 오류 사유를 자세히 봅니다`(`. `로 시작하지 않음); 6개 언어 `남은 시간 약 3초`/`about 3 s left`/`剩余约 3 秒`/`剩餘約 3 秒`/`残り約 3 秒`/`อีกประมาณ 3 วินาที`, `받아 둔 업데이트 파일을 지울까요?`, `기록 펼치기`/`기록 접기`, `성공 1 · 취소 1 · 실패 1`, `확인 5건(성공률 60%) · 다운로드 3건(성공률 33%)`, `기록 요약`; credit(v0.5.8/VrrTest v058) true; `versionCode=58`·`shortFingerprint=ecbb201c…0d9cd2`·`CANCEL_POLL_MS=250`·`DOWNLOAD_TOTAL_MS=180000`·`ETA_MIN=1000`·`ETA_MAX=3600`; 실서버 다운로드 SHA == `pendingSummary`의 digest.
- `/workspace/downloads/SmoothOS-0.5.8.apk`(1,081,240바이트)와 `.sha256`(85바이트) 복사 후 `sha256sum -c` → `SmoothOS-0.5.8.apk: OK`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 남은 시간 진행 줄의 실제 줄바꿈·TalkBack 낭독, [파일 지우기] 확인 창, 기록 3건 압축·[기록 펼치기]/[기록 접기], 건수 줄, [기록 요약] 다이얼로그([복사]·[공유])는 직접 확인하지 않았습니다(JVM 검사·소스 계약·컴파일·서명·리소스 덤프·실제 302 라이브 다운로드 기준). 실제 다운로드·설치·TalkBack 낭독은 실행하지 않았습니다.

## 0.5.7 (2026-12-29)

`v0.5.6` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 57). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 크기를 아는 받기 진행에도 십진 수신/전체 크기 병기 (`Update`, `MainActivity`, `Lang`)

- **`s_update_downloading_sized` (6개 언어):** `Content-Length`를 아는 다운로드도 퍼센트와 함께 받은 크기/전체 크기를 십진 `KB`/`MB`/`GB`/`TB`로 보여 줍니다 — `받는 중 45% · 621 KB / 1.1 MB`(ko), `Receiving 45% · 621 KB / 1.1 MB`(en). 값은 v0.5.6의 `UpdateFeed.progressSize`를 그대로 써서 `MiB`/`KiB`가 나오지 않습니다.
- **`MainActivity.progressText`:** `snap.total > 0`이면 새 문구를, 크기를 모르면(chunked) 기존 `1.2 MB 받는 중 (시도 N)`(`s_update_downloading_bytes`)을, 100% 완료는 `받는 중 100%`를 씁니다. 업데이트 카드 진행 줄·확인 버튼 설명·홈 줄이 같은 헬퍼를 쓰고, TalkBack contentDescription도 같은 문구를 10% 버킷마다 읽습니다.
- **한 줄 예산 검증:** 6개 언어에 대해 최악 크기 `99% · 207.6 MB / 209.7 MB`가 360dp·1.15×에서 한 줄(≤328dp), 600dp·1.3×에서 한 줄(≤552dp) 안에 들어오도록 긴 언어(en `Receiving`, ja `受信中`, th `กำลังโหลด`)를 줄였습니다.

### ② `.sha256` 자산 자체 손상 세분화 (`UpdateFeed`, `UpdateHistory`, `Lang`)

- **`UpdateFeed.parseSha256Asset` + `ShaAsset`:** v0.4.9의 엄격 파서를 그대로 두고 실패 원인을 돌려줍니다 — `len65`(65자 이상 hex), `name`(파일명·다른 위치의 해시), `two`(서로 다른 해시 2개), `empty`(빈 파일), `format`(그 밖의 형식 오류). `parseSha256`은 이 결과의 digest만 돌려줍니다.
- **`sha-asset:<원인>` 토큰:** 200 응답이지만 체크섬 내용이 손상된 경우 `fetchShaResult.why`가 `sha-asset:len65` 등이 되고, `Update.install`이 그 토큰을 실패 사유로 기록합니다.
- **별도 라벨·원인 요약:** `UpdateHistory.reasonKind`의 새 종류 `REASON_SHA_ASSET = 24`, 짧은 라벨 `s_upd_short_sha_asset`(체크섬 파일 손상 — `체크섬 불일치`·`API 다이제스트 불일치`와 다름), 사유 문장 `s_dl_reason_sha_asset`, 상세 다이얼로그 원인 줄 `s_dl_detail_sha_asset`(`체크섬 파일 손상 · 원인: 65자 해시`, `shaAssetSummaryLine`·`shaAssetCause`), 다음 행동 `s_dl_next_sha_asset`, `[다시 받기]` 대상(`downloadRetryable`)입니다.

### ③ 교차 패치 (`PayCal v0.6.1` · `PadCTS v1.3.17`): 대기 APK `[파일 지우기]`

- **대기 APK 카드:** 업데이트 영역에 대기 파일 요약(`UpdateHistory.pendingSummary`: `받아 둔 업데이트 파일 · SmoothOS-0.5.7.apk · 1.07 MB · SHA-256 ecbb201c4fd3…`, 십진 크기·앞 12자)과 **[파일 지우기]** 버튼(`s_dl_delete_btn`·`s_dl_delete_a11y`)을 더했습니다. 새 버전이 설치된 뒤에는 숨겨집니다.
- **성공 기록 상세:** 대기 APK가 있는 동안 성공 기록 줄이 48dp 탭 행(`downloadDetailOpenable`·`downloadRowA11y(r, true)`)이 되고, 탭하면 `받기 성공 상세`(시각·소요·시도·성공·파일·안내·대기 요약)와 `[복사]` · `[닫기]` · `[파일 지우기]` 세로 3버튼(`Ui.dialogAction`)을 보여 줍니다. 길게 누르면 같은 본문을 복사합니다. 실패 상세에도 대기 파일이 있으면 같은 요약 블록이 붙습니다.
- **안전한 삭제(`Update.deletePendingApk`·`UpdateFeed.deletePendingFile`):** 다운로드 중이면 거부(토스트 `s_dl_delete_busy_toast`)하고, 심볼릭 링크는 링크만 지우며 대상은 따라가지 않고, 실제 디렉터리·특수 파일은 건드리지 않습니다. 삭제 뒤 pending 대화 상태(`updateNotesOpen`·`updateShaOpen`)를 지우고 오래된 `SmoothOS-*` APK·`.part`·`.dl`·`.prev`를 정리합니다(`UpdateFeed.cleanup`). 성공/실패 토스트 `s_dl_deleted_toast`·`s_dl_delete_failed_toast`.
- **아이콘·터치:** `ic_info_outline.xml` 원형 ⓘ/`ic_close.xml` ×, 아코디언 헤더 행 전체 48dp 터치 유지, 실제 GitHub 302 `Location`(서명 쿼리 ~951자) 통과 라이브 검증.

### ④ 심층 감사

- **심볼릭 링크 NOFOLLOW (`Update.pendingApkSha`·`apkSigner`·`UpdateFeed.sha256File`):** 대기 APK의 SHA-256·서명 확인과 체크섬용 파일 해시가 링크를 따라가 임의의 대상 파일을 읽거나 해시할 수 있던 경로를 막았습니다(`isSymlinkNoFollow`·`isRegularNoFollow` 검사).
- **1초마다 다시 해시하던 비용:** 대기 APK SHA-256을 경로·크기·수정 시각 키로 캐시(`pendingShaKey`/`pendingShaValue`)해, 매초 갱신되는 업데이트 카드에서 1MB APK를 초당 한 번씩 읽지 않게 했습니다.
- **삭제·설치 시작 경합:** `deletePendingApk`의 busy 확인과 파일 정리(`cleanup`)를 `Update.install`이 busy를 세우는 것과 같은 `synchronized (Update.class)` 안으로 묶어, 방금 시작한 다운로드의 `.part`를 정리가 지우는 경합을 막았습니다.

- **해외 ColorOS 17 / OPD2515 동향(2026-12-30 00:3x KST 재확인 — 변동 없음):** 상류 qoqoqi `2eb63c9`(2026-12-27)·열린 PR 3개(#68·#66·#55)·릴리스 `engine-ayn-5`/`engine-3`/`v0.25`. `xizt159/LTPO-X-COS` `7b0a167`·v1.0.5, tryptz `999feda` v1.1.6, OShin `252c35a` v17.1.3955, ColorX `35bc25f` v1.1, Macyear `162e84d`, dsk66625 `b76df70`, OneOS `9c8fb94` v0.5.79, SmoothNya `a6c1b30` v2.1.0, Framely `8c216c0` v1.0.12, LSFG4-Android `ac113a0` v0.1.6-dev15, Lkxuii `384270f` v2.5, Kangmori `7ba9b37` v1.3.2 모두 그대로. OPD2515 검색 상위는 iPadOS/macOS/Linux 포팅 저장소(GuangYiDing·Axiang-dev·JeremyGeeker 등, 12-29 갱신)뿐이고 ColorOS 주사율·OTI 관련 새 자료는 없었습니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **26,102검사**(v0.5.6 25,470 → +632, 신규 `v057`·새 Lang 키 포함), `UpdateFeedTest` **606검사**(577 → +29), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 14,149참조 · 158클래스), 6개 언어 448문장, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 57 / versionName 0.5.7, 권한 9개 그대로(새 권한 0).
- 라이브 프로브(2026-12-30 00:40 KST 무렵, 공개 `releases/latest`): tag `v0.5.7`·draft/prerelease false(Latest), 자산 `SmoothOS-0.5.7.apk` 1,077,144바이트(1,077.14 KB · 1.08 MB)·`.apk.sha256` 85바이트, API `digest` `sha256:e58255d5789dd7ee0080a8fc5a3497975bf094edfc595be36d0691fa454d1879` == APK SHA-256 == `.sha256` 파싱값 == 302 `Location`으로 받은 파일 SHA-256. `UpdateFeed.parse` ok·`r.tag=0.5.7`·`apkSize=1077144`·`shaListed=true`·`News.newer(0.5.7,0.5.6)=true`·노트 4,001자(collapsible)·`Vrr.downloadUrl`/`isAllowedReleasePageUrl` 허용·`isIntactApk=true`.
- 실제 GitHub 302 `Location` 통과: `Location` **949자**(서명 쿼리 `?sp=` 보존, `release-assets.githubusercontent.com`) `Vrr.downloadRedirect`/`downloadUrl` 허용. 같은 리다이렉트 루프(`downloadWithRetries`·`Redirects.follow`)로 실제 APK 200·1,077,144바이트·SHA 일치·`atBytes` 100조각·진행 이벤트 22개(첫 `bytes=1378/1077144@1#0`, 마지막 `bucket=10:99@1`), `.apk.sha256`은 `fetchShaOrNull`로 302 추적 200·85바이트·digest 일치.
- 라이브 기능 확인: `받는 중 45% · 621 KB / 1.1 MB`(ko)·`Receiving 45% · 621 KB / 1.1 MB`(en)·최악 `받는 중 99% · 207.6 MB / 209.7 MB`; `progressSize` 621,000→`621 KB`·1,077,144→`1.1 MB`·209,715,200→`209.7 MB`; `parseSha256Asset` 원인 `len65,name,two,empty,format`; `sha-asset:len65` → `REASON_SHA_ASSET=24`·`체크섬 파일 손상`(체크섬 불일치·API 다이제스트 불일치와 다름)·`받기 실패 상세 · 체크섬 파일 손상`·`체크섬 파일 손상 · 원인: 65자 해시`·retryable true; `pendingSummary`=`받아 둔 업데이트 파일 · SmoothOS-0.5.7.apk · 1.08 MB · SHA-256 e58255d5789d…`; `downloadDetailOpenable` true/false/true; 성공 줄 TalkBack·성공 상세·실패 상세 대기 블록·`[파일 지우기]` 토스트 문구; 6개 언어 credit(v0.5.7/VrrTest v057) true; `versionCode=57`·`shortFingerprint=ecbb201c…0d9cd2`·`CANCEL_POLL_MS=250`·`DOWNLOAD_TOTAL_MS=180000`.
- `/workspace/downloads/SmoothOS-0.5.7.apk`·`.sha256` 복사 후 `sha256sum -c` → `SmoothOS-0.5.7.apk: OK`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 크기 병기 진행 줄의 실제 줄바꿈·TalkBack 낭독, `.sha256` 자산 손상 라벨·원인 요약, 대기 APK 카드·성공 상세의 [파일 지우기] 동작(심볼릭 링크·디렉터리·토스트)은 직접 확인하지 않았습니다(JVM 검사·소스 계약·컴파일·서명·리소스 덤프·실제 302 라이브 다운로드 기준). 실제 다운로드·설치·TalkBack 낭독은 실행하지 않았습니다.

## 0.5.6 (2026-12-29)

`v0.5.5` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 56). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 크기 모름(chunked) 받기 진행 — 0% 대신 실제 받은 크기(십진 `1.2 MB 받는 중`) (`UpdateFeed`, `Update`, `MainActivity`, `Lang`)

- **`Progress.atBytes(done, total, attempt, bucket)`:** 64 KB 조각을 쓸 때마다 받은 바이트 수와 선언된 `Content-Length`(없으면 0 이하)를 넘기는 default no-op 메서드를 더했고, `downloadApk`가 매 조각마다 부릅니다. `at` / `atBucket`과 v0.5.5의 버킷 규칙은 그대로입니다.
- **`UpdateFeed.progressSize(bytes)`:** 십진 `KB`/`MB`/`GB`/`TB`만 쓰는 compact 표기 — `0 B`, `999 B`, `621 KB`, `999 KB`, `1.0 MB`(999,500 B 이상 승격), `1.2 MB`, `209.7 MB`, `1.0 GB`, `1.0 TB`. 음수는 `0 B`, `MiB`/`KiB` 없음.
- **`Update.Snapshot`의 `bytes`·`total`:** `setProgress(percent, attempt, bucket, bytes, total)`로 한 번에 쓰고, 재시도 시작 시 `0 / 0` 초기화, 유휴(-1)면 지웁니다. `shownPercent(done, total)`은 `Long.MAX_VALUE / 100` 가드로 넘침 없는 0..99%.
- **카드 문구(`MainActivity.progressText`):** 크기를 알면 `받는 중 N% (시도 M)`, 모르면 새 `s_update_downloading_bytes`(`%1$s 받는 중 (시도 %2$d)`)로 `1.2 MB 받는 중 (시도 1)`처럼 표시합니다. 100% 완료는 `받는 중 100%`. 업데이트 카드 진행 줄·확인 버튼 설명·홈 `freshBusy` 모두 같은 헬퍼.
- **TalkBack:** contentDescription은 v0.5.5대로 새 버킷(10% / 1 MB)에서만 바뀌며, chunked에서도 그 문구가 실제 받은 크기를 담습니다.

### ② `digest-disagree` vs `sha256 mismatch` 구분 라벨 (`UpdateHistory`, `Lang`)

- **`shaApiSummaryLine(apiDigest, checksumAsset)` + `s_dl_detail_sha_api`:** API digest와 `.sha256` 자산이 어긋난 `digest-disagree` 상세에 `API 다이제스트 01234567… · 체크섬 fedcba98…`(6개 언어)을 붙입니다. `sha256 mismatch`는 기존 `SHA 기대 … · 실제 …`(`s_dl_detail_sha`) 그대로입니다. 마스킹(표시 8자·저장 16자)과 한쪽이 없으면 줄을 넣지 않는 규칙은 같습니다.
- **`s_upd_short_digest`:** `reasonLabel("digest-disagree")`가 `API 다이제스트 불일치`를 돌려줘 상세 제목·요약이 `체크섬 불일치`와 구분됩니다. `reasonText`(카드 문장)는 그대로입니다.

### ③ 교차 패치 (`PadGuard v0.3.8` · `PadCTS v1.3.16`)

- **`UpdateHistory.wholeElapsed(String)`:** 저장된 경과 시간 `ms`는 숫자만의 JSON 정수 리터럴(`0`..`3600000`)만 인정합니다 — `1e3`·`1E3`·`1e300`·`1.9`·`+5`·문자열은 모두 `-1`. `parseDownloads`가 이 검사를 거치고 기록 자체는 유지합니다.
- **받기 통계 한 줄:** `최근 받기 3건 중 성공 1건 (33%) · 평균 189 ms`(6개 언어) 회귀 검사 추가.
- **아이콘·터치:** `ic_info_outline.xml` 원형 `ⓘ`/`ic_close.xml` `×`, 48 dp 아코디언 헤더 행 전체 탭·`ⓘ` 48 dp 버튼 유지(`v056` 소스 계약).
- **실제 GitHub 302 `Location` 통과 라이브 검증 유지** (아래 검증 참고).

### ④ 심층 감사

- **TalkBack 버킷이 실제 경로에서 버려지던 버그 수정 (`UpdateFeed.downloadWithRetries`):** v0.5.5 래퍼 `(percent, ignored) -> progress.at(percent, attempt)`가 `atBucket`·`atBytes`를 기본 메서드로 떨어뜨려 실제 경로(`Update.install → prepareApk → downloadWithRetries → downloadApk`)에서 `Update.Snapshot.bucket`이 `-1`에 머물던 문제를 `attemptProgress` 익명 클래스(at·atBucket·atBytes 모두 포워딩, 시도 번호 부착)로 수정했습니다. `UpdateFeedTest` 회귀: `downloadWithRetries`를 거친 chunked 1.5 MB에서 버킷 `[0, 1]`, 마지막 `done=1,500,000`, 시도 번호 1.
- **`announceBucket` 정수 넘침:** `d * 100L`이 `Long.MAX_VALUE` 근처에서 음수로 넘어가 음수 버킷이 되던 문제를 가드·double 비율·0..10 클램프로 수정(50% of 1e18 → 5).
- **해외 ColorOS 17 / OPD2515 동향(2026-12-29 23:xx KST):** 상류 qoqoqi `2eb63c9`(2026-12-27)·PR #68·#66·#55·릴리스 `engine-ayn-5`/`engine-3`/`v0.25` 변동 없음. `xizt159/LTPO-X-COS` `7b0a167`(PR #44, 22:41 KST)·v1.0.5는 v0.5.5 확인 이후 그대로이며 나머지 저장소(tryptz `999feda`·OShin `252c35a` v17.1.3955·ColorX `35bc25f` v1.1·Macyear `162e84d`·dsk66625 `b76df70`·OneOS `9c8fb94` v0.5.79·SmoothNya `a6c1b30` v2.1.0·Framely `8c216c0` v1.0.12·LSFG4-Android `ac113a0` v0.1.6-dev15·Lkxuii `384270f` v2.5·Kangmori `7ba9b37` v1.3.2)도 변동 없습니다. OPD2515 전용 새 자료는 없었습니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **25,470검사**(v0.5.5 25,202 → +268, 신규 `v056` 포함), `UpdateFeedTest` **577검사**(536 → +41), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 13,997참조 · 157클래스), 6개 언어 448문장, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 56 / versionName 0.5.6, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 23:55 KST 무렵, 공개 `releases/latest` 기준): tag `v0.5.6`·draft false·prerelease false(Latest), 자산 `SmoothOS-0.5.6.apk` 1,068,952바이트(1,068.95 KB · 1.07 MB)·`SmoothOS-0.5.6.apk.sha256` 85바이트, API `digest`=`sha256:64f7bcb72e9ffc79e296ea2a13c9fa6b39b4c5f63d47b750868a452863004717` == APK SHA-256 == `.sha256` 파싱값 == 302 `Location`으로 받은 파일 SHA-256. `UpdateFeed.parse` ok·`r.tag=0.5.6`·`apkSize=1068952`·`shaListed=true`·`News.newer(0.5.6, 0.5.5)=true`·노트 4,001자(collapsible, 140자 요약)·`Vrr.downloadUrl` 허용·`Vrr.isAllowedReleasePageUrl` 허용·`UpdateFeed.isIntactApk(downloaded)=true`.
- **실제 GitHub 302 `Location` 통과:** `https://github.com/WaraGe/SmoothOS/releases/download/v0.5.6/SmoothOS-0.5.6.apk` → 302, `Location` **951자**(서명 쿼리 포함, `?sp=` 보존·`https://release-assets.githubusercontent.com/` 호스트) `Vrr.downloadRedirect`/`Vrr.downloadUrl` 통과(`max=2048`). 같은 리다이렉트 루프(`UpdateFeed.downloadWithRetries`·`Redirects.follow`·`Vrr.downloadUrl`/`downloadRedirect`)로 실제 APK를 받아 200·1,068,952바이트·SHA-256 == digest·`isIntactApk=true`, 진행 이벤트 22개(첫 `atBytes=16,384/1,068,952@1#0`, 마지막 `atBucket=10:99@1`) — `downloadWithRetries`의 `atBytes`/`atBucket` 포워딩이 실서버 경로에서 동작함을 확인. `.apk.sha256` 자산은 `fetchShaOrNull`로 302를 따라 200·85바이트·digest 일치.
- **라이브 프로브의 v0.5.6 기능 확인(같은 실행):** `progressSize` 1,200,000→`1.2 MB`·999,500→`1.0 MB`·209,715,200→`209.7 MB`·999→`999 B`·1000→`1 KB`·-1→`0 B`; `announceBucket` 50% of 1e18→5·`Long.MAX_VALUE`→10·1.5 MB chunked→1·10%→1; `shaApiSummaryLine`=`API 다이제스트 01234567… · 체크섬 fedcba98…` vs `shaSummaryLine`=`SHA 기대 01234567… · 실제 fedcba98…`; `wholeElapsed` 1e3=-1·1.9=-1·950=950·3600000=3600000; 상세 제목 `받기 실패 상세 · API 다이제스트 불일치` vs `받기 실패 상세 · 체크섬 불일치`·`ddHasApi=true ddHasGeneric=false`; 6개 언어 `s_update_downloading_bytes`·`s_dl_detail_sha_api`·`s_upd_short_digest`·credit v0.5.6/VrrTest v056 true; 통계 줄 `최근 받기 3건 중 성공 1건 (33%) · 평균 189 ms`; `versionCode=56`·`shortFingerprint=ecbb201c…0d9cd2`·`CANCEL_POLL_MS=250`·`DOWNLOAD_TOTAL_MS=180000`·`ANNOUNCE_BYTE_STEP=1000000`·`ANNOUNCE_MAX_MB=209`.
- `/workspace/downloads/SmoothOS-0.5.6.apk`(1,068,952바이트)와 `.sha256`(85바이트) 복사 후 `sha256sum -c` → `SmoothOS-0.5.6.apk: OK`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 chunked 십진 수신 크기 표시·1 MB TalkBack 낭독·`digest-disagree` 별도 라벨·제목·`wholeElapsed` 거부·`downloadWithRetries` 버킷 전달은 직접 확인하지 않았습니다(JVM 검사·소스 계약·컴파일·서명·리소스 덤프·실제 302 라이브 다운로드 기준). 실제 TalkBack 낭독과 설치 창은 실행하지 않았습니다.


## 0.5.5 (2026-12-29)

`v0.5.4` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 55). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 실패 상세 기대/실제 SHA 앞부분 요약 (`UpdateFeed`, `UpdateHistory`, `Update`, `Lang`)

- **기대/실제 SHA 앞 8자 한 줄:** 체크섬 불일치(`sha256 mismatch`)와 API digest 불일치(`digest-disagree`) 실패의 상세 다이얼로그에 `SHA 기대 01234567… · 실제 fedcba98…`(`s_dl_detail_sha`, 6개 언어) 한 줄을 더했습니다(`UpdateHistory.shaSummaryLine`·`shaPrefix`·`cleanSha`). 오류 사유와 다음 행동 사이에 들어가며, 사유 토큰(`sha256 mismatch`)과 분류·[다시 받기]는 그대로입니다.
- **마스킹·길이 상한:** `cleanSha`는 16진 글자(a–f, 0–9)만 소문자로 남겨 최대 16자(`MAX_SHA_STORE_CHARS`)만 저장하고, 표시는 앞 8자 + `…`(`SHA_PREFIX_CHARS = 8`)로 제한합니다 — 전체 64자 해시나 다른 문자열은 상세 창·저장소·진단에 나오지 않습니다(테스트로 고정). 한쪽이라도 값이 없으면 줄 자체를 넣지 않습니다.
- **기록에 함께 저장:** `UpdateFeed.Download`·`Prep`이 `wantSha`/`gotSha`를 싣고(마지막 시도의 불일치만), `Update.recordDownload`가 기대·실제 SHA를 받아 `DownloadRecord.shaExpected`/`shaActual`로 저장합니다(JSON `shaWant`/`shaGot`, 있을 때만). v0.5.4 이전 기록은 두 키가 없어 이 줄 없이 그대로 읽힙니다.
- **회귀:** `VrrTest v055`(cleanSha·shaPrefix·shaSummaryLine·상세 줄 위치·전체 해시 미노출·왕복·손상 값 정리·최악 3건 상한), `UpdateFeedTest` 20절(불일치 `wantSha`/`gotSha`, 재시도 끝 불일치, `prepareApk` 전달, 상세 줄 연결).

### ② 진행률 TalkBack polite 라이브 리전 — 10% / 1 MB (`UpdateFeed`, `Update`, `MainActivity`)

- **`announceBucket(done, total)`:** 크기를 아는 다운로드는 10%마다(0..10, 100% = 10), 모르는(chunked) 다운로드는 10진 1 MB(1,000,000바이트)마다(0..209, 200 MiB APK 상한) 새 버킷이 시작됩니다(`ANNOUNCE_PERCENT_STEP = 10`·`ANNOUNCE_BYTE_STEP = 1_000_000L`·`ANNOUNCE_MAX_MB = 209`).
- **`Progress.atBucket`·`Update.Snapshot.bucket`:** `downloadApk`가 64 KB 청크마다 보이는 퍼센트는 그대로 갱신하되(`at`), 버킷이 바뀔 때만 `atBucket(percent, attempt, bucket)`을 부릅니다. `Update.Snapshot`에 `bucket`을 더해(불변 한 번의 쓰기) 작업·재시도 초기화(0, -1)·완료(100, 10)·유휴(-1)를 함께 게시합니다. `Progress`의 `atBucket`은 default 메서드라 기존 2인자 콜백은 그대로 동작합니다.
- **업데이트 카드·홈 진행 줄:** `smoothUpdProgress`(설정 업데이트 카드)와 `freshBusy`(홈)를 polite 라이브 리전(`ACCESSIBILITY_LIVE_REGION_POLITE`)으로 두고, `MainActivity.announceProgress`가 화면 글자는 매 퍼센트 갱신하되 `contentDescription`(TalkBack이 읽는 값)은 새 버킷·새 재시도/취소 안내일 때만 바꿉니다 — 다운로드 한 번에 약 11회 이하로 낭독됩니다. 화면 회전·언어/테마 재구성 시 버킷 상태를 초기화합니다.
- **회귀:** `UpdateFeedTest` 20절(알려진 1,048,576바이트 본문 → `atBucket` 0..10 오름차순 11회·마지막 99%·`at` 분리, chunked 1,500,000바이트 → 버킷 0·1 두 번만·퍼센트 이벤트 없음, default `atBucket` 위임, 버킷 경계 0/10%/99.9%/100%/1 MB/2.5 MB/상한 209/음수).

### ③ 600 dp 가로/태블릿 + 1.3× 예산 재검증 (`VrrTest v055`)

- **받기 이력(업데이트 카드, 600 dp 안쪽 552 dp·14 sp×1.3):** 실패 줄 글자 4종(HTTP 429·sha256 mismatch·integrity·timeout)이 각각 2줄 이내, 실패 줄 TalkBack 문구(`downloadRowA11y`)가 4줄 상한 안, 통계 줄·이력 제목 1줄 이내를 6개 언어로 고정했습니다.
- **상세 다이얼로그(600 dp 안쪽 484 dp):** 제목 18 sp×1.3 2줄 이내, SHA 요약 줄 1줄 이내(6개 언어, 최대 en 468 dp), 한 줄이 4줄을 넘지 않고 전체 본문 줄 수 14줄 이내(논리 줄 12줄 이내)를 고정했습니다.
- **아코디언 헤더(600 dp − 좌우 24 dp − 오른쪽 8 dp − 셰브런 32 dp − `ⓘ` 48 dp = 456 dp):** 모든 접이식 제목(6개 언어 15종)이 1.3×에서 2줄 이내, 360 dp·1.15×(240 dp)에서 4줄 이내임을 고정했습니다. 48 dp 헤더 행 전체 탭·`contentDescription`·셰브런 비클릭(`ic_chevron_right`), 48 dp `ⓘ` 버튼과 원형 `ic_info_outline.xml`(24 dp·1.6 dp 링·`A9,9` 원호)도 함께 확인합니다.

### ④ 교차 패치 (`PayCal v0.6.0` · `PadCTS v1.3.15`)

- **늦은 취소 시 중복 성공 기록 수정 (`Update.install`):** v0.5.4는 다운로드 검증 직후 성공 기록을 먼저 쓰고 `hand()`가 늦은 취소(`HAND_CANCELED`)로 세션을 버리면 오류 경로가 취소 기록을 또 써서 한 번의 시도가 성공+취소 두 건으로 남았습니다. 이제 성공 기록은 `hand()`가 늦은 취소를 배제한 뒤에만 쓰고, 경과 시간(`doneMs`)도 `hand()` 복사 전에 잡아 단일 `finishedAt` 시각으로 기록합니다.
- **결과 전달 직전 상태 보존 점검:** `Update.busy`·`cancelRequested`·`Snapshot`은 모두 static 한 곳에 있고, 늦게 도착한 진행률·재시도는 `cancelRequested` 확인으로 무시하며, 화면 재구성(테마·언어 전환 `build()`)은 static 상태를 다시 읽어 취소 중 문구·진행 버킷을 복원합니다.
- **아이콘·터치:** `ic_info_outline.xml` 원형 `ⓘ`(24 dp·1.6 dp 링)와 열림 시 `×`(`ic_close.xml`) 교체, 아코디언 헤더 전체 행 48 dp 이상 터치·`ⓘ` 48 dp 버튼 유지.
- **실제 GitHub 302 `Location` 통과 라이브 검증 유지** (아래 검증 참고).

### ⑤ 심층 감사

- **늦은 취소 중복 기록(위 ④) 외:** `digest-disagree`(API digest와 `.sha256` 자산 불일치)에도 어느 두 해시가 충돌했는지 앞 8자 줄이 뜨도록 `shaExpected`/`shaActual`을 그 경로에 채웠고, `sha256 mismatch` 재시도가 실패하면 마지막 시도의 `wantSha`/`gotSha`만 남깁니다(앞선 시도의 불일치 해시가 다른 실패 뒤에 남지 않음).
- **손상·적대 다운로드 기록:** `shaWant`/`shaGot`은 읽을 때도 `cleanSha`를 거쳐 제어문자·비16진 문자·과도한 길이를 잘라내며, 최악 3건(400자 상세 + 두 해시)도 `MAX_DOWNLOAD_RAW_CHARS`(16,384) 안에 듭니다.
- **해외 ColorOS 17 / OPD2515 동향(2026-12-29 23:xx KST 확인):** 상류 qoqoqi `2eb63c9`(2026-12-27)·열린 PR 3개(#68·#66·#55)·릴리스 `engine-ayn-5`/`engine-3`/`v0.25` 변동 없음. **xizt159/LTPO-X-COS** 새 커밋 `7b0a167`(PR #44 병합, 2026-12-29 22:41 KST — "optimize app, reduce background work, refactor UI and code": `AdaptivePolicy`·패널/접이식 헤딩 컴포넌트 UI 정리·백그라운드 작업 감소, 새 릴리스는 아직 v1.0.5). 나머지 저장소(tryptz `999feda`·OShin v17.1.3955·ColorX v1.1·Macyear `162e84d`·dsk66625 `b76df70`·OneOS v0.5.79·SmoothNya v2.1.0·Framely v1.0.12·LSFG4-Android v0.1.6-dev15·Lkxuii v2.5·Kangmori v1.3.2)는 변동 없습니다. ColorOS 17 포팅(Xiaomi Pad 6 `pipa-cos17-port` v13)의 OPPO donor가 OPD2515 `17.0.1.201(CN01)` 그대로임도 확인했습니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **25,202검사**(v0.5.4 24,792 → +410, 신규 `v055` 포함), `UpdateFeedTest` **536검사**(489 → +47), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 13,976참조 · 156클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 55 / versionName 0.5.5, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 23:26 KST): `releases/latest` tag `v0.5.5`(Latest, draft/prerelease false), `SmoothOS-0.5.5.apk` 1,064,856바이트(1,064.86 KB·1.06 MB)·`.apk.sha256` 85바이트, API digest == APK SHA-256 == `.sha256` == `85884e502f8b70f5b4e477bc5df787eef94778c0d617457c2e0546f03f22bbf5`, `UpdateFeed.parse` ok·`r.tag=0.5.5`·`News.newer(0.5.5, 0.5.4)=true`, 실제 GitHub 302 `Location` 945자 `Vrr.downloadRedirect`/`downloadUrl` 통과·그 주소로 받은 파일 SHA 일치·`isIntactApk=true`, 새 기능(`announceBucket` 10% / 1 MB·상세 SHA 줄·6개 언어 `s_dl_detail_sha`·전체 해시 숨김·기록 왕복) 출력 확인, `/workspace/downloads` 복사 `sha256sum -c` OK. 상세는 docs/releases/v0.5.5.md.

## 0.5.4 (2026-12-29)

`v0.5.3` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 54). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 느린 서버에서도 250 ms 안에 취소·3분 예산 중단 (`UpdateFeed`, `Redirects`, `Update`)

- **250 ms 대기 조각(`CANCEL_POLL_MS = 250` · `awaitOpen` · 64 KB 청크 큐):** 리다이렉트/응답 헤더 대기는 데몬 도우미(`smoothos-dl-open`)의 `FutureTask`를 `opening.get(CANCEL_POLL_MS, MILLISECONDS)`로, 본문 읽기는 64 KB 청크를 넘기는 도우미(`smoothos-dl-read`)의 `ArrayBlockingQueue`를 `chunks.poll(CANCEL_POLL_MS, MILLISECONDS)`로 **250 ms마다** 깨어나 기다립니다. 매 조각마다 `Thread.isInterrupted()`(「[다운로드 취소]」가 작업 스레드를 `interrupt()`)와 남은 3분 예산(`UpdateCheck.expired(deadlineNanos, clock.nanoTime())`)을 다시 계산해, 취소면 그 자리에서 `interrupted`, 예산이면 `timeout`으로 끝내고 도우미 연결을 정리합니다(`closeLater`·`disconnectQuiet`, JDK `disconnect()`가 읽기 중 다른 스레드에서 막히지 않도록 호출 스레드 밖에서).
- **소켓 `SO_TIMEOUT` 자체는 그대로 두는 이유:** 읽기 타임아웃은 그 스트림에 치명적입니다 — JDK는 `SocketTimeoutException` 뒤 같은 스트림의 다음 `read()`가 다시 타임아웃되고, Android의 OkHttp 기반 `HttpURLConnection`은 읽기 타임아웃에 소켓을 닫습니다. `SO_TIMEOUT`을 250 ms로 자르면 정상적으로 느린 서버(청크 사이 250 ms 이상 쉬는 서버)가 깨지므로, 대기만 250 ms 조각으로 나누고 느린 서버는 끊지 않습니다.
- **취소·예산이 먼저 보고됨:** 본문 읽기가 취소·예산으로 끝나면 `short n/declared`·`empty`·체크섬 불일치가 아니라 `interrupted`/`timeout`으로 기록합니다. 도우미가 던진 예외(`ReadFail`)는 작업 스레드에서 다시 던집니다.
- **UpdateFeedTest 회귀(로컬 가짜 서버):** 느린 본문(1,200 ms 쉼) 도중 취소 → 250 ms 조각 안에 `interrupted`(`cancelMs ≤ 700`), 같은 느린 본문을 취소 없이 받으면 700 ms 쉼이 있어도 성공(SO_TIMEOUT 미분할 확인), 예산 300 ms가 지난 뒤 막힌 읽기도 조각 안에 `timeout`, 응답 헤더를 1,200 ms 늦게 보내는 서버에서도 취소가 조각 안에 `interrupted`. (+15검사: 474 → 489)

### ② 받기 상세 `[다시 받기]` 바로가기 + 실패 줄 롱프레스 복사 (`UpdateHistory`, `MainActivity`, `Ui`, `Lang`)

- **`[다시 받기]`:** 체크섬(`checksum`·`sha256 mismatch`·`digest-disagree`)·무결성(`integrity`·`short n/declared`·`empty`)·시간 초과(`timeout`) 실패의 상세 다이얼로그에 **[다시 받기]**(`s_dl_retry_btn`, 6개 언어) 버튼을 더했습니다(`UpdateHistory.downloadRetryable`). 새 버전을 알고 있고(`Update.newest(this) != null`) 받기 중이 아닐 때만 나타나며, 누르면 창을 닫고 같은 릴리스를 바로 다시 받습니다(`Update.install`·`refresh`). 403/404/429/공간/취소/주소 거부/너무 큼은 바로 다시 받아도 나아지지 않아 버튼이 없습니다.
- **3버튼 다이얼로그(`Ui.dialogAction`):** `[다시 받기]`·`[복사]`·`[닫기]` 세 버튼은 480 dp 미만(360 dp 휴대폰)에서 세로로 쌓여 각각 전체 너비 48 dp 터치 영역이 되고, 480 dp 이상에서는 한 줄을 같은 폭으로 나눕니다. 기존 2버튼 다이얼로그는 그대로입니다.
- **실패 줄 롱프레스 복사:** `Ui.detailRow`에 선택적 롱프레스 동작을 더했고(`setOnLongClickListener`, TalkBack의 표준 길게 누르기 동작으로 노출·읽히는 문구는 그대로), 업데이트 카드의 실패한 받기 줄을 길게 누르면 상세 다이얼로그와 같은 마스킹된 본문(최대 400자)이 복사되고 「받기 실패 상세를 복사했습니다.」로 알립니다.

### ③ 교차 패치 (`PadCTS v1.3.14` · `PadFont v1.3.11`)

- **`Authorization: Bearer ghp_…` 이중 마스킹 정규화:** `Vrr.mask`의 인증 헤더 규칙이 이미 가려진 토큰 꼬리(`ghp_***`·`ghp_******`)와 `[masked]******` 잔여물을 **한 값으로 소비**해 `Authorization: [masked]`로 정리하고, 맨 `Bearer …` 규칙은 실제 토큰·`ghp_***`·`******`·`[token]`·`***`을 모두 **`Bearer ***`** 하나로 정규화합니다(멱등). 전에는 `Authorization: Bearer ghp_******`가 `[masked]******`로, 맨 `Bearer ******`·`Bearer ghp_***`는 그대로 남았습니다 (`UpdateHistory.maskTokens`도 같은 규칙).
- **진행 스냅샷 불변화 (`Update.Snapshot`·`Update.snapshot()`·`setProgress`):** 따로 읽던 `Update.progress`·`Update.attempt` 두 volatile 필드를 없애고, 작업 스레드가 `(percent, attempt)` 불변 객체를 한 번의 volatile 쓰기로 바꾸며 카드·홈은 `Update.snapshot()`을 한 번만 읽습니다. 「N% · 시도 M회」가 재시도 순간 두 시도의 값을 섞던(99% + 시도 2회 등) 경합을 없앴습니다. SmoothOS에는 가로 진행 막대 위젯이 없어(진행은 글자) 바(`barState`) 변경은 없습니다.
- **늦은 취소 시 설치 창 미오픈 (`HAND_CANCELED`·`HandCanceled`):** 다운로드가 끝난 직후나 `hand()`가 설치 세션을 커밋하기 직전에 「[다운로드 취소]」가 도착하면 세션을 조용히 `abandonSession`하고 설치 창을 열지 않은 채 중립 「다운로드를 취소했습니다.」로 끝냅니다(설치 실패로 기록하지 않음, 검증된 APK는 캐시에 남음). `hand()`는 `HAND_OPENED`/`HAND_FAILED`/`HAND_CANCELED`를 돌려줍니다.
- **실제 GitHub 302 `Location` 통과 라이브 검증 유지** (아래 검증 참고).

### ④ 심층 감사

- **오래된 워커의 `finally`가 새 다운로드의 취소를 지우던 경합 수정:** `hand()`가 설치 창을 열며 `busy=false`로 바꾸면 곧바로 새 다운로드가 시작될 수 있는데, 이전 워커의 `finally`가 `cancelRequested=false`를 무조건 써서 새 다운로드에 미리 눌린 취소를 지울 수 있었습니다. 이제 `downloadWorker == Thread.currentThread()`일 때만 `downloadWorker`·`cancelRequested`를 정리합니다.
- **`hand()` 실패 경로와 진행 스냅샷:** `hand()` 성공·실패·스레드 시작 실패·설치 방송 초기화의 모든 `progress = -1` 쓰기를 `setProgress(-1, snapshot().attempt)`로 통일해 `progress`·`attempt` 두 필드가 서로 어긋난 채 남지 않게 했습니다.
- 360 dp·1.15× / 600 dp·1.3× 예산: 새 라벨 `s_dl_retry_btn`(세로 스택 300 dp 이내·600 dp 3등분 행 124 dp×2줄 이내), 상세 제목 18sp·1.3× 2줄 이내, 아코디언 헤더 제목 1줄, 상세 본문 12줄, What's New 3줄×8줄 이내를 6개 언어로 고정했습니다.
- 해외 ColorOS 17 / OPD2515 동향 확인 결과는 docs/COLOROS.md에 기록했습니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **24,792검사**(v0.5.3 24,616 → +176, 신규 `v054` 포함), `UpdateFeedTest` **489검사**(474 → +15), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 13,917참조 · 155클래스), 6개 언어 448문장 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 54 / versionName 0.5.4, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 22:59 KST): `releases/latest` tag `v0.5.4`(Latest, draft/prerelease false), `SmoothOS-0.5.4.apk` 1,064,856바이트(1,064.86 KB·1.06 MB)·`.apk.sha256` 85바이트, API digest == APK SHA-256 == `.sha256` == `963265133ed192e42b85dcb0564f0b4c49e5dd3b552b7e27aab81a4f3ab38f25`, `UpdateFeed.parse` ok·`r.tag=0.5.4`·`News.newer(0.5.4, 0.5.3)=true`, 실제 GitHub 302 `Location` 949자 `Vrr.downloadRedirect`/`downloadUrl` 통과·그 주소로 받은 파일 SHA 일치·`isIntactApk=true`, 새 기능(`CANCEL_POLL_MS=250`, `downloadRetryable`, 6개 언어 `s_dl_retry_btn`, `Bearer ***` 마스킹 정규화·멱등) 출력 확인, `/workspace/downloads` 복사 `sha256sum -c` OK. 상세는 docs/releases/v0.5.4.md.

## 0.5.3 (2026-12-29)

`v0.5.2` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 53). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 받기 재시도 안내·[다운로드 취소] (`UpdateFeed`, `Update`, `MainActivity`, `Lang`)

- **다시 시도 1/2 안내:** 재시도 쉼 직전에 `UpdateFeed.Retry.retrying(retry, total, why, pauseMs)`가 호출되어(기본 구현은 기존 `waiting`으로 위임 — 이전 3인자 콜백 그대로 동작) 카드·홈이 `다시 시도 1/2 — 다시 내려받는 중…`(6개 언어 `s_dl_retry_notice`)을 보여 줍니다. 진행률은 다음 시도 0%로 초기화합니다.
- **[다운로드 취소]:** 다운로드(재시도 쉼 포함) 중에만 업데이트 카드와 홈에 `[다운로드 취소]`(`s_dl_cancel_btn`·취소 중 `s_dl_canceling`)가 나타나고, 누르면 `Update.cancelDownload()`가 작업 스레드를 `interrupt()`합니다. 재시도 쉼은 `Thread.sleep`(interruptible)으로 바꿔 즉시 깨어나고, `downloadWithRetries`·`downloadApk`·`Redirects.follow`가 시도 시작 전·응답 직후·본문 읽기 루프·홉 루프·쉼 뒤에서 `Thread.isInterrupted()`를 확인해 `interrupted`로 멈춥니다(인터럽트된 시도는 재시도하지 않음).
- **워커 위생:** 워커 시작 전에 누른 취소는 `Update.cancelRequested`로 기억해 워커가 첫 줄에서 자기 자신을 인터럽트하고, 워커 `finally`에서 `Thread.interrupted()`로 플래그를 지우고 `downloadWorker`·`cancelRequested`를 정리합니다. 취소 뒤 늦게 도착한 진행률·재시도 알림은 `cancelRequested`를 확인해 카드를 덮지 않습니다. 취소 결과는 오류가 아니라 중립 안내 `다운로드를 취소했습니다.`(`s_dl_canceled`, `interrupted` 분류가 이 문구를 씁니다)로만 보입니다.

### ② 받기 성공률·평균 경과 한 줄 + 실패 상세 다이얼로그 (`UpdateHistory`, `MainActivity`, `Ui`, `Update`, `Lang`)

- **성공률·평균 경과:** 최근 받기 이력 전체 기준 `최근 받기 3건 중 성공 1건 (33%) · 평균 1.2초`(`downloadStatsLine`, 6개 언어 `s_dl_success_rate`·`s_dl_avg_elapsed`) 한 줄을 업데이트 카드 행과 진단 보고서 받기 이력 블록에 더합니다(경과 시간이 기록된 항목만 평균에 사용).
- **실패 줄 탭 → 상세 다이얼로그:** 업데이트 카드의 받기 이력을 행(`renderDownloadRows`)으로 그리고, 실패한 줄은 48 dp 최소 터치 높이의 클릭·포커스 가능한 `Ui.detailRow`(단색 리플·장식 아이콘 없음·최대 4줄)로 만들어 누르면 상세 다이얼로그(`showDownloadDetail`)를 엽니다. 제목 `받기 실패 상세 · HTTP 429`(`downloadDetailTitle`), 본문은 `시각 · 12-29 21:20 · 950 ms · 시도 2회` / `결과 · 받지 못함` / `오류 사유` 아래 토큰 마스킹된 정제 사유 전문(최대 400자) / 다음 행동(`downloadNextAction`: 오프라인·403·시간 초과·저장 공간·체크섬/무결성/불완전·빈 파일)이며 `[복사]`·`[닫기]`를 둡니다. TalkBack은 줄 내용 뒤에 `탭하여 오류 사유를 자세히 봅니다`(다음 행동이 있으면 `…와 다음 행동을 자세히 봅니다`, `downloadRowA11y`)를 읽습니다.
- **사유 전문 저장:** `DownloadRecord.detail`·`MAX_DETAIL_CHARS = 400`·`sanitizeDetail`(같은 정제·`maskTokens` 경로를 `sanitizeBase`로 공용화)을 추가하고, 받기 이력 JSON에 `"detail"`을 카드 오류(120자)와 다를 때만 저장합니다. 예전 기록은 `error`로 대체하며 읽을 때 다시 정제·마스킹·400자 자르기를 거칩니다. `Update.recordDownload`는 원문 사유를 넘겨 두 길이를 한 곳에서 만듭니다.

### ③ APK 구조 검증 후 커밋 (`UpdateFeed`)

- **`isIntactApk`:** 완성된 `.part`가 정규 파일(NOFOLLOW)이고 22바이트 이상, `PK\3\4` 매직, 비어 있지 않은 `AndroidManifest.xml`과 `classes.dex` 항목을 모두 가질 때만 APK 슬롯으로 원자적 rename합니다. 아니면 `integrity` 사유로 거절하고 `.dl`/`.part`를 지웁니다(6개 언어 `s_dl_reason_integrity`·`s_upd_short_integrity`, 어떤 체크섬이 일치해도 통과하지 못함).
- **캐시 재사용 검사:** 체크섬이 없는(또는 게시되지 않은) 캐시 APK도 `isIntactApk`를 통과해야 재사용하고, 아니면 손상 캐시처럼 폐기 후 다시 내려받습니다.

### ④ 교차 패치 (`PadCTS v1.3.13` · `PadFont v1.3.10` · `PadGuard v0.3.5`)

- **짧은 헤더 값 마스킹:** `Vrr.mask`의 인증 헤더 규칙을 `AUTH_HEADER {1,}` 수준으로 넓혀 `Authorization`·`Proxy-Authorization`·`X-Api-Key`·`X-Auth-Token`의 `:`/`=` 값이 한 글자여도, `Bearer`/`token`/`Basic` 스킴 뒤 값이어도 가리며(`authorization=token xyz`가 토큰을 남기던 결함 수정), 이미 마스킹된 `[masked]`/`[token]`/`***`는 그대로 두어 멱등을 유지합니다.
- **빈 기록 렌더 시 필터 pref 보존:** 기록이 0건일 때 화면 칩만 `전체`로 되돌리고 저장된 필터 선택(`update_history_filter`·`download_history_filter`)을 `전체`로 덮어쓰지 않습니다(다음 기록과 함께 복원된 선택이 돌아옴).
- **실제 GitHub 302 `Location` 통과 라이브 검증 유지** (아래 검증 참고).

### ⑤ 심층 감사

- **취소된 시도의 횟수 과다 기록 수정:** 재시도 쉼 사이에 취소되거나 예산이 소진되면 `Update.attempt`가 다음 시도 번호로 올라가 있어 실제로 돌지 않은 시도까지 기록되던 문제 — 이제 `prepareApk`가 돌려준 실제 시도 수(`prep.attempts`)를 기록합니다.
- **인터럽트 플래그 누출:** 취소로 인터럽트된 워커가 플래그를 켠 채 끝나면 다음 다운로드가 첫 시도도 못 하던 문제 — 워커 `finally`에서 `Thread.interrupted()`로 정리(테스트에서도 같은 정리).
- **`MAX_DOWNLOAD_RAW_CHARS` 상향:** 400자 상세가 3건 쌓이면 기존 4,096자 상한을 넘어 이력 전체가 버려질 수 있어 16,384자로 올리고 왕복을 검사로 고정했습니다.
- 360dp·1.15× 예산: 새 상세 제목·본문(12줄 이내)·다음 행동·[다운로드 취소] 라벨·성공률 줄·TalkBack 문구·What's New 5줄을 고정했습니다.
- 해외 ColorOS 17 / OPD2515 동향 확인 결과는 docs/COLOROS.md에 기록했습니다.

### ⑥ 도움말 토글 아이콘 — 맨 글자 `?` → 원형 `ⓘ` (UI 지시)

- 아코디언/섹션 헤더 옆과 용어 버튼에 맨 글자 `?`로 떠 있던 도움말 표시를 순수 단색 선형(outlined) 원형 `ⓘ` 정보 아이콘 벡터(`app/res/drawable/ic_info_outline.xml`: 24 dp 뷰포트·1.6 dp 링·둥근 기둥·점, 투명 채우기)으로 교체했습니다. 그라데이션·그림자 없음.
- 아이콘은 런타임에 테마 보조 글자색(`Ui.DIM`, 라이트/다크)으로 틴트되고(`Ui.infoIcon(Context, boolean)`), 도움말 다이얼로그가 열려 있는 동안에는 `×` 닫기 아이콘(`ic_close.xml`)으로 바뀌고 선택 상태(주 글자색)로 강조됩니다(`styleHelpToggle`·`openTermHelp`, 다이얼로그 `OnDismissListener`에서 원복).
- 아이콘 전용 도움말 버튼은 48 dp 터치 영역을 유지하고, 용어 버튼(`addTerm`)은 `용어 이름 + ⓘ` 배치(8 dp 간격)로 바뀌었습니다. TalkBack `contentDescription`(`용어 이름 — 용어 설명 보기`)은 그대로입니다.

### ⑦ 아코디언 헤더 전체 탭 영역 (UI 버그 수정)

- **헤더 행 전체가 하나의 탭 대상:** `Ui.fold`의 접이식 헤더를 글자 버튼 하나에서 **전체 너비 `LinearLayout` 행**(`최소 높이 ≥ 48 dp`, `clickable`·`focusable`, 단색 리플·포커스 링, 위아래 8 dp 패딩 포함)으로 바꿔 제목·빈 공간·셰브런과 **셰브런 아래 끝단까지** 어디를 눌러도 섹션이 열리고 닫힙니다. MainActivity의 22개 접이식과 PairActivity의 1개가 모두 이 공용 헤더를 씁니다.
- **셰브런이 클릭을 가로채지 않음:** 셰브런 `ImageView`는 `clickable=false`·`focusable=false`·`importantForAccessibility=NO`이고 제목 `TextView`도 TalkBack에서 건너뛰어, 헤더 행의 `contentDescription`(제목)과 `stateDescription`(펼쳐짐/접힘)이 한 번만 읽힙니다. 별도 `ⓘ` 도움말 버튼만 자기 클릭으로 도움말을 엽니다.
- **셰브런 표시:** 맨 글자 `>` 대신 선형 셰브런 벡터(`ic_chevron_right.xml`, 1.8 dp 둥근 획·24 dp)를 두고, 닫힘 `>` → 열림 90° 회전(`▾`)과 선택 상태 색(주 글자색)으로 구분합니다.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **24,616검사**(v0.5.2 24,054 → +420, 신규 `v053` 포함), `UpdateFeedTest` **474검사**(433 → +41), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok, 6개 언어 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 53 / versionName 0.5.3, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 22:28 KST): `releases/latest` tag `v0.5.3`(Latest, draft/prerelease false), `SmoothOS-0.5.3.apk` 1,056,664바이트(1,056.66 KB·1.06 MB)·`.apk.sha256` 85바이트, API digest == APK SHA-256 == `.sha256` == `d7e11b30…5fe7e9b`, `UpdateFeed.parse` ok·`r.tag=0.5.3`·`News.newer(0.5.3, 0.5.2)=true`, 실제 GitHub 302 `Location` 945자 `Vrr.downloadRedirect`/`downloadUrl` 통과·그 주소로 받은 파일 SHA 일치·`isIntactApk=true`, 새 기능(성공률 줄·실패 줄 상세 다이얼로그·integrity/취소 문구·짧은 헤더 마스킹·재시도 1/2 안내) 출력 확인, `/workspace/downloads` 복사 `sha256sum -c` OK. 상세는 docs/releases/v0.5.3.md.

## 0.5.2 (2026-12-29)

`v0.5.1` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 52). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 받기 이력 필터·비우기 (`UpdateHistory`, `Update`, `MainActivity`, `Lang`)

- **전체/성공/실패 필터 칩:** 받기 이력 3건에도 확인 기록과 같은 필터 칩(`smoothDlFilter`·`DL_FILTER`)을 두고, 선택은 `download_history_filter`에 저장해 재시작 후에도 유지합니다(`UpdateHistory.KEY_DOWNLOAD_HISTORY_FILTER`, `downloadCounts`, `downloadFiltered`, `downloadEffectiveFilter`, `downloadHistoryBlock(records, filter)`, `Update.downloadFilter`·`saveDownloadFilter`). 기록이 0건이거나 비우면 `전체`로 돌아가고 저장된 선택도 지웁니다.
- **필터는 불릿만 거르고 추이 줄은 전체 기준:** 필터를 바꿔도 `한도 응답 추이` 줄은 전체 기록으로 계산합니다(확인 기록의 요약 줄과 같은 정책). 필터별 빈 상태 안내는 `성공한 받기 기록이 없습니다.` / `실패한 받기 기록이 없습니다.`(6개 언어 `s_dl_filter_none_ok`·`s_dl_filter_none_fail`).
- **[받기 이력 비우기] 확인 창:** 저장된 받기 이력(배열과 v0.4.9/v0.5.0 단일 결과 키)과 저장된 필터 선택을 건수 확인 창 뒤에 지웁니다(`Update.clearDownloadHistory`, `MainActivity.confirmClearDownloadHistory`, 6개 언어 `s_dl_hist_clear*`·`s_dl_hist_none`). 확인 기록의 `[기록 비우기]`는 이력 자체를 지우지 않는 진단 상태 유지 정책 그대로입니다.
- **TalkBack:** 받기 이력 칩 설명은 `받기 이력 필터`(6개 언어 `s_dl_filter_a11y`) + 라벨 + 선택 상태(`filterDescription`)로 읽힙니다.

### ② 공유 템플릿 정리 (`UpdateHistory`, `MainActivity`, `Lang`)

- **[진단 공유] 머리말에 받기 이력 요약 한 줄:** `diagShareBody(version, report, filter, records, downloads)`가 조회 기록 줄 아래에 `받기 이력: 최근 받기 완료 · 12-29 21:10:00 · 한도 응답 추이: 403 → 429 → 정상 · 해소`(한도 응답이 없으면 `한도 응답 없음`, 6개 언어 `s_upd_diag_dl_header`·`s_dl_rate_none`) 한 줄을 더합니다(`downloadShareLine`). 받기 이력이 없으면 예전 한 줄 머리말 그대로입니다.
- **120Hz 상태 보고서 공유 통일:** `shareReport()`도 진단 공유와 같은 정책으로 버전이 들어간 제목(`reportShareSubject` → `SmoothOS v0.5.2 120Hz 상태 보고서`, 6개 언어 `s_report_share_subject_v`)과 머리말 한 줄(`reportShareBody` → 같은 제목 + 빈 줄 + 마스킹된 보고서, `s_report_share_header_v`)을 붙이고, 공유 앱이 없으면 같은 `공유 앱이 없어 복사했습니다`(`s_share_none_copied`) 안내로 복사합니다. 보고서가 비면 공유 시트를 열지 않습니다.

### ③ 교차 패치 (`PadCTS v1.3.12` · `PadRemote v0.1.29` · `PadFont v1.3.9`)

- **다운로드 전체 3분 예산:** `UpdateFeed.DOWNLOAD_TOTAL_MS = 180_000`, `downloadDeadline(startNanos)`(덧셈 넘침 `Long.MAX_VALUE` 포화), `UpdateCheck.expired(deadlineNanos, nowNanos)` 나노초 정확 판정 + `remainingNanos` 뺄셈 넘침 가드. `downloadApk`/`downloadWithRetries`/`prepareApk`가 한 마감 시각을 넘겨받아 홉·읽기 제한 시간을 남은 예산으로 줄이고(`Redirects.hopTimeout`), 예산이 다하면 새 연결 없이 `timeout`, 재시도 쉼이 예산을 넘으면 다음 시도 없이 `timeout`입니다. 신뢰성: 이전 `remainingMs` 판정은 밀리초 절단 때문에 마감 1 ns 전에도 만료로 봤습니다.
- **심링크 안전 `.part`/`.dl` 정리:** `UpdateFeed.Fs.isSymlink`·`isRegularNoFollow` 기본 메서드, `deleteQuiet`·`deleteEntry`(일반 파일 또는 링크 자체만 삭제, 디렉터리·특수 파일 불간섭), `.dl`은 `CREATE_NEW` 배타 생성 후 링크/일반 파일 확인, `prepareApk`는 심링크된 캐시 디렉터리·`.part` 자리의 디렉터리를 `files`로 거부합니다. `cleanup`은 이 앱 이름(`SmoothOS-*`)만 지워 **무관한 `*.part`/`*.dl` 파일을 보존**하고 링크는 링크만 삭제합니다. `Update.install` 실패 정리도 `deleteQuiet`로 통일했습니다.
- **토큰 마스킹·(16초 예산) 라벨:** `UpdateHistory.maskTokens`(GitHub 토큰, Authorization/Bearer, URL user:pass, 비밀 쿼리 파라미터; `Vrr.mask` 고정점 규칙에 위임해 멱등)를 `sanitizeError`가 카드·불릿·보고서에 닿기 전에 적용합니다. 시간 초과 사유는 `시간 초과 (16초 예산)`(`timeoutBudgetLabel`, `UpdateCheck.TOTAL_MS / 1000`, 6개 언어 `s_upd_reason_timeout_budget`)으로 표시합니다.
- **실제 GitHub 302 `Location` 통과 라이브 검증 유지** (아래 검증 참고).

### ④ 심층 감사

- `recordDownload`(히스토리 배열 read-modify-write)와 `clearDownloadHistory`를 `Update.class` 동기화로 묶어 받기 완료와 [받기 이력 비우기]가 겹칠 때 지운 기록이 되살아나지 않게 했습니다(v0.5.1 확인 기록 경합 수정과 같은 규칙).
- 실패 사유가 필드 120자 클립 전에 마스킹되도록 `sanitizeError` 순서를 잡아, 경계에 걸린 토큰이 반쪽만 보이지 않게 했습니다.
- 360dp·1.15× 예산: 새 버튼·라벨 폭(6개 언어 `s_dl_hist_clear`·`s_dl_filter_a11y` ≤ 328dp), 공유 머리말 줄 200자 클립, 다운로드 필터 블록 줄 수(제목+불릿+추이)와 빈 상태 문구를 고정했습니다.
- 해외 ColorOS 17/OPD2515 동향은 v0.5.1 확인 이후 변동 없습니다(상류 qoqoqi `2eb63c9`·PR #68/#66/#55 열림, tryptz v1.1.6, LTPO-X-COS v1.0.5, OShin v17.1.3955, ColorX v1.1, OneOS v0.5.79, SmoothNya v2.1.0, Framely v1.0.12, LSFG4-Android v0.1.6-dev15, Lkxuii v2.5; OPD2515 중국 최신 `17.0.2.300(CN01)` 유지 권장).
- 참고 스킬 5종(ponytail·security-audit·impeccable·taste-skill·ECC): 공용 `UpdateFeed`·`UpdateHistory` 한 곳 수정, 라이프사이클·경합·심링크 경로 점검, 새 장식 없음, 값 옆에 상태·추이, 경계마다 회귀 검사 추가.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **24,054검사**(v0.5.1 23,671 → +383, 신규 `v052` 포함), `UpdateFeedTest` **433검사**(389 → +44), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok, 6개 언어 · `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 52 / versionName 0.5.2, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 21:39 KST, 공개 릴리스 기준): `releases/latest` → tag `v0.5.2`·draft false·prerelease false, 자산 `SmoothOS-0.5.2.apk` 1,048,244바이트(1,048.24 KB·1.05 MB)·`.apk.sha256` 85바이트, `UpdateFeed.parse` ok·`r.tag=0.5.2`·`News.newer(0.5.2, 0.5.1)=true`, API `digest`=`sha256:c2c20227…95299a6f` == APK SHA-256 `c2c20227faba6315ee6322a8c2fbca3cff21e93bf0fe45266556082395299a6f` == `.sha256` 자산(`parseSha256` 통과·`digestAgrees=true`), 실제 GitHub 302 `Location` **945자**(고유 서명 쿼리, `release-assets.githubusercontent.com`) → `Vrr.downloadRedirect`·`Vrr.downloadUrl` 통과 → 그 Location으로 내려받은 1,048,244바이트의 SHA-256 일치. `/workspace/downloads/SmoothOS-0.5.2.apk`·`.sha256` 복사 후 `sha256sum -c` OK. 프로브 출력 `/workspace/tmp/release052/probe_out.txt`.
- 라이브 프로브의 v0.5.2 기능 확인(같은 실행): 받기 이력 3건 필터 블록(`실패 3건` 불릿 3줄 + `한도 응답 추이: 429 → 429 → 403 · 악화`, `성공` 필터 빈 상태 `성공한 받기 기록이 없습니다.`), `[진단 공유]` 머리말 2째 줄 `받기 이력: 최근 받지 못함 · 12-29 21:23:20 · 한도 응답 추이: 429 → 429 → 403 · 악화`, 120Hz 보고서 공유 제목 `SmoothOS v0.5.2 120Hz 상태 보고서`와 머리말, `시간 초과 (16초 예산)`(en/ja/th 포함), 토큰 마스킹(`ghp_…`→`[token]`·`sig=SECRET123`→`sig=[masked]`, `sv=2022` 유지, 멱등), `DOWNLOAD_TOTAL_MS=180000`·`downloadDeadline` +180 s·`expired(1 ns 전)=false`·`expired(마감)=true`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 받기 이력 필터 칩·[받기 이력 비우기] 확인 창·선택 보존, `[진단 공유]` 받기 이력 요약 줄, 120Hz 보고서 공유 머리말, 3분 다운로드 예산·심링크 안전 정리·토큰 마스킹·(16초 예산) 라벨은 직접 확인하지 않았습니다. 실제 공유 시트·다운로드·설치는 실행하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.5.2` · versionCode `52` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.5.2.apk` + `SmoothOS-0.5.2.apk.sha256`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.5.1 (2026-12-29)

`v0.5.0` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 51). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 필터 선택 보존 + 진단의 필터 한 줄 (`UpdateHistory`, `Update`, `MainActivity`, `Vrr`, `Lang`)

- **필터 선택 보존:** 업데이트 카드의 `전체/성공/실패` 필터 선택을 `update_history_filter`에 저장해 `onPause`·재생성·프로세스 재시작 후에도 유지합니다(`UpdateHistory.filterFromStored`·`filterStored`·`effectiveFilter`, `Update.historyFilter`·`saveHistoryFilter`, `MainActivity.captureUpdateFilter`). 기록이 0건이거나 `[기록 비우기]` 뒤에는 `전체`로 돌아가고 저장된 선택도 지웁니다(`CLEARED_BY_HISTORY_RESET = {KEY_HISTORY, KEY_HISTORY_FILTER}`, `refreshSmooth`의 0건 초기화).
- **진단은 전체 기록 + 필터 상태:** `[진단 복사]`/`[진단 공유]`는 선택 필터와 무관하게 확인 기록 5건 전체를 그대로 담고, 제목 바로 아래에 `필터 선택: 성공 3` 한 줄을 더합니다(`reportBlock(records, filter)`·`filterStateLine`, 6개 언어 `s_upd_filter_state`).

### ② 받기 결과 이력 최근 3건 + 403/429 한도 추이 (`UpdateHistory`, `Update`, `MainActivity`, `Vrr`, `Lang`)

- **최근 3건 이력:** 받기 결과를 `download_history`에 최근 **3건**의 이력(경과 ms/초·시도 횟수·분류 사유)으로 남깁니다(`DownloadRecord`, `parseDownloads`, `appendDownload`, `downloadHistory`). v0.5.0의 단일 결과 키(`download_ok/at/msg/ms/try`)는 새 이력이 없을 때의 마이그레이션 폴백으로만 읽습니다. `[기록 비우기]`는 받기 이력을 지우지 않고(`KEPT_FOR_REPORT`), 새 받기 시도는 레거시 단일 키만 비웁니다.
- **카드·진단 표시:** 1건이면 기존 v0.5.0 단일 결과 줄 그대로, 2건 이상이면 `받기 이력 3건` 제목 + 최신순 불릿(경과·시도·분류 사유) + `한도 응답 추이: 정상 → 429 → 429 · 악화`(HTTP 403/429가 있을 때만) 줄을 카드와 통합 진단 보고서에 표시합니다(`downloadHistoryBlock`, `downloadHistoryReportBlock`, `rateLimitTrend`, 6개 언어 `s_dl_history_title`·`s_dl_rate_*`). 추이 판정: 최신이 한도 응답이고 2건 이상이면 `악화`, 최신 1건만이면 `최근 1건`, 최신은 아니면 `해소`.
- **이력 상한:** 3건 × 120자 이모지 사유가 JSON 이스케이프 6배가 되는 최악(약 2,400자)이 `MAX_DOWNLOAD_RAW_CHARS = 4096` 안에 들며, 테스트로 고정했습니다.

### ③ 공유 템플릿 정리 (`UpdateHistory`, `MainActivity`, `Lang`)

- `[진단 공유]`의 제목(`EXTRA_SUBJECT`)은 `SmoothOS v0.5.1 진단`(`diagShareSubject`, 6개 언어 `s_upd_diag_subject`)입니다. 본문 머리말로 `SmoothOS v0.5.1 통합 진단 · 필터 선택: 성공 3 · 성공 3 · 실패 2 · 사유별 …` 한 줄을 자동으로 붙인 뒤 빈 줄과 마스킹된 보고서를 보냅니다(`diagShareBody`, `s_upd_diag_header`). 보고서가 비면 지금처럼 공유 시트를 열지 않습니다.
- 공유 대상이 없을 때의 안내를 `공유 앱이 없어 복사했습니다`(6개 언어 `s_share_none_copied`)로 정확히 바꿨습니다.

### ④ 심층 감사

- `[기록 비우기]`(`clearCheckHistory`)와 확인 기록 저장(`recordCheck`)의 read-modify-write를 `Update.class` 동기화로 묶어 작업 스레드가 지운 기록을 되살리지 못하게 했고, `checkHistory()` 캐시는 파싱 결과를 먼저 게시한 뒤 raw 키를 써 새 키와 이전 목록이 한 틱 짝지어지던 경합을 없앴습니다.
- 360dp·1.15× 예산(받기 이력 불릿 4줄, 추이 2줄, 제목·필터 줄 1줄, 공유 앱 없음 안내 2줄, 6개 언어), 보고서 줄마다 200자 정제·클립, 다운로드 이력 시간·경과·시도 범위 밖 값 정규화, 공유 제목·머리말 버전 정제(`Vrr.clean`·`clip(24)`).
- 참고 스킬 5종(ponytail·security-audit·impeccable·taste-skill·ECC) 점검.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **23,671검사**(v0.5.0 23,308 → +363, 신규 `v051`), `UpdateFeedTest` 389검사, `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok — minSdk 31 초과 0개(13,420참조 · 151클래스), 6개 언어 448문장 OK, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 51 / versionName 0.5.1, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 21:23 KST, 공개 릴리스 기준): `releases/latest` → tag `v0.5.1`·draft false·prerelease false, 자산 `SmoothOS-0.5.1.apk` 1,040,052바이트(1.04 MB)·`.apk.sha256` 85바이트, `UpdateFeed.parse` ok·`r.tag=0.5.1`·`News.newer(0.5.1, 0.5.0)=true`, API `digest`=`sha256:cea02637…49a26959d` == APK SHA-256 == `.sha256` 자산(`parseSha256` 통과·`digestAgrees=true`), 실제 GitHub 302 `Location` **949자**(고유 서명 쿼리, `release-assets.githubusercontent.com`) → `Vrr.downloadRedirect`·`Vrr.downloadUrl` 통과 → 그 Location으로 내려받은 1,040,052바이트의 SHA-256 `cea02637149d99926e8d77924a2e86717c0a500c9d592c343a1bf9b49a26959d` 일치. `/workspace/downloads/SmoothOS-0.5.1.apk`·`.sha256` 복사 후 `sha256sum -c` OK. 프로브 출력 `/workspace/tmp/release051/probe_out.txt`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 필터 선택 보존(`onPause`·재시작), 0건/`[기록 비우기]` 시 전체 초기화, 받기 이력 3건 카드와 추이 줄, `[진단 공유]` 제목·본문 머리말, 공유 앱 없음 안내는 직접 확인하지 않았습니다. 실제 다운로드·설치 방송과 공유 시트는 실행하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.5.1` · versionCode `51` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.5.1.apk` + `SmoothOS-0.5.1.apk.sha256`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.5.0 (2026-12-29)

`v0.4.9` 위에 업데이트할 수 있는 마이너 도약 버전입니다(versionCode 50). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 확인 기록 5건 + 전체/성공/실패 필터 칩 (`UpdateHistory`, `MainActivity`, `Vrr`, `Lang`)

- **기록 상한 3건 → 5건:** `UpdateHistory.MAX_RECORDS = 5`. 최신 5건을 보관하고 오래된 것부터 버립니다. 5건 × 120자 이모지 사유의 최악 JSON(3,811자)이 기존 4096자 상한 안에 드는지 계산·테스트로 고정했습니다.
- **건수 배지 필터 칩:** 업데이트 카드에 `전체 N · 성공 N · 실패 N` 3개 칩(`Ui.choice`, 6개 언어 짧은 라벨, `s_upd_filter_*`). 선택 상태는 TalkBack 설명(`filterDescription`: "성공 3, 선택됨"/"실패 2, 선택 안 됨")으로도 읽힙니다. 칩 라벨은 360dp·1.15×에서 1줄 폭 예산 검증.
- **요약 줄은 항상 전체 기준:** `historyCard(records, filter)`는 불릿만 필터로 거르고 요약 줄(`성공 N · 실패 N · 사유별 …`)과 다음 행동 줄은 필터와 관계없이 전체 기록으로 계산합니다. 필터별 빈 상태 안내(`성공한 확인 기록이 없습니다.` / `실패한 확인 기록이 없습니다.`) 추가.

### ② 받기 경과 시간·시도 횟수 (`UpdateHistory`, `Update`, `UpdateFeed`)

- 받기 결과 줄에 경과 시간(`850 ms` / `1.2초`, `durationText`)과 시도 횟수(`시도 2회`, `attemptText`)를 추가했습니다. 느린 망·429/403 한도 악화를 한눈에 보기 위한 기록입니다.
- `UpdateFeed.Prep.attempts`가 실제 시도 횟수(캐시 재사용 0, 재시도 성공 2, 전부 실패 3)를 돌려주고, `Update.install`이 `System.nanoTime()`으로 경과 ms를 재어 `KEY_DOWNLOAD_MS`·`KEY_DOWNLOAD_TRY`에 보존합니다. 범위 밖 값은 추측하지 않고 생략합니다. 기존 3인자 줄 형식은 그대로입니다.

### ③ 업데이트 카드 [진단 복사]/[진단 공유] (`MainActivity`, `Vrr`, `UpdateHistory`)

- 업데이트 카드에 **[진단 복사]/[진단 공유]** 버튼을 추가했습니다. 확인 기록(최대 5건)·요약·다음 행동(`UpdateHistory.reportBlock` → `StatusIn.checkHistoryLine`)·받기 결과·설치 결과가 든 마스킹된 통합 진단 보고서(`Vrr.stateReport`)를 바로 복사하거나 `ACTION_SEND`로 공유합니다. 새 권한 0개.
- **빈 값 거짓 성공 금지:** `MainActivity.copy`와 새 공용 `shareText`가 null/공백 값을 거부하고 `복사할 내용이 없습니다.`(`s_copy_empty`)를 보여 줍니다. 보고서에 넣는 확인 기록 줄도 `Vrr.stateReport`에서 한 줄씩 정제·200자 클립합니다.

### ④ 심층 감사

- 필터를 바꿔도 요약·다음 행동이 전체 기준을 유지하는지, 필터별 빈 상태 카드 줄 수, 5건 이모지 사유 JSON 3,811자와 4096자 상한, 보고서 블록의 제어문자·200자 클립, 빈 값 복사/공유 안내, 360dp/600dp·1.15× 글꼴 예산을 `VrrTest v050`·`UpdateFeedTest`로 고정했습니다.
- 실제 GitHub 302 `Location` 통과 라이브 검증 유지, 권한 9개 그대로.

## 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **23,308검사**(v0.4.9 22,855 → +453), `UpdateFeedTest` **389검사**(379 → +10), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok — minSdk 31 초과 0개(13,234참조 · 150클래스), 6개 언어 448문장 OK, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 50 / versionName 0.5.0, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 20:36 KST, 공개 릴리스 기준): `releases/latest` → tag `v0.5.0`·draft false·prerelease false, 자산 `SmoothOS-0.5.0.apk` 1,035,956바이트(1.04 MB)·`.apk.sha256` 85바이트, `UpdateFeed.parse` ok·`r.tag=0.5.0`·`News.newer(0.5.0, 0.4.9)=true`, API `digest`=`sha256:adf3cab1…9f044f78` == APK SHA-256 == `.sha256` 자산(`parseSha256` 통과·`digestAgrees=true`), 실제 GitHub 302 `Location` **949자**(고유 서명 쿼리, `release-assets.githubusercontent.com`) → `Vrr.downloadRedirect`·`Vrr.downloadUrl` 통과 → 그 Location으로 내려받은 1,035,956바이트의 SHA-256 `adf3cab1…9f044f78` 일치. `/workspace/downloads/SmoothOS-0.5.0.apk`·`.sha256` 복사 후 `sha256sum -c` OK. 프로브 출력 `/workspace/tmp/release050/probe_out.txt`.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 새 필터 칩·TalkBack 선택 상태·빈 상태 안내, 경과 시간·시도 횟수가 붙은 받기 결과 줄, [진단 복사]/[진단 공유] 버튼과 공유 시트, 빈 값 안내는 직접 확인하지 않았습니다. 실제 다운로드·설치 방송과 공유 시트는 실행하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.5.0` · versionCode `50` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.5.0.apk` + `SmoothOS-0.5.0.apk.sha256`

## 0.4.9 (2026-12-29)

`v0.4.8` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 49). 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### 바뀐 점

### ① 받기 실패 사유 6개 언어 분류 + 받기 결과 보존 (`UpdateHistory`, `Update`, `Packs`, `Vrr`, `ColorOs`, `MainActivity`)

- **실제 버그 수정 — 다운로드 실패가 한국어·영어 원문 토큰으로만 보이던 문제:** `UpdateFeed`의 `downloadApk`·`downloadWithRetries`·`prepareApk`·`fetchEngine`·`fetchSha`가 돌려주는 실패 사유(`checksum`·`sha256 mismatch`·`too large`·`space`·`empty`·`short`·`files`·`cache`·`version`·`interrupted`·`HTTP 403/404`·오프라인·시간 초과)를 `UpdateHistory.reasonKind`·`reasonText`의 한 분류기로 6개 언어 문장으로 바꿔 `Update.problem`·카드·진단 보고서·통합 보고서에 같은 문장으로 보여 줍니다. 전에는 `Update.install`이 `(원문 토큰)`을 한국어/영어 문장에 붙여, 중국어·일본어·태국어에서도 영어 토큰이 그대로 보이고 `space`는 따로 하드코딩된 2개 언어 문장만 나왔습니다. 이제 `UpdateHistory.downloadProblem(why)` 한 곳이 `받지 못했습니다. <분류된 사유> · 기존 APK는 보존됩니다.` 문장을 만들고, `Update.install`의 준비 실패·예외·재시도 중 사유(`Retry` 콜백)·스레드 시작 실패가 모두 이 문장을 씁니다.
- **`fetchShaResult` — 체크섬 실패에도 사유를 붙임:** 전에는 `fetchSha`가 실패하면 빈 문자열만 돌려줘 HTTP 403(한도)·404·잘못된 체크섬 파일·오프라인을 구분할 수 없었습니다. 이제 `UpdateFeed.Sha`(`digest`, `why`)를 돌려주며 `no-sha-url`·`HTTP 403/404`·`checksum`(200이지만 유효한 다이제스트 없음)·`download-url`·예외 사유·`timeout`을 남깁니다. `Update.install`은 이 사유(`shaRes.why`)를 그대로 분류기에 넘기고, 체크섬과 API `digest`가 다르면 `digest-disagree`로 거부합니다.
- **엔진 내려받기도 같은 분류기:** `Packs.fetch`가 엔진 DLL 실패(`checksum`·`sha256 mismatch`·`too large`·`HTTP 403/404`·`space`·오프라인·시간 초과)를 `s_engine_dl_failed` 문장 안에 `UpdateHistory.reasonText`로 넣어 6개 언어로 보여 줍니다.
- **받기 결과 보존:** 설치 결과처럼 마지막 받기 결과(`download_ok`·`download_at`·`download_msg`)를 `UpdateHistory.KEY_DOWNLOAD_*`에 남기고 `KEPT_FOR_REPORT`에 넣어 `[기록 비우기]` 뒤에도 진단에 남습니다. `UpdateHistory.downloadResultBlock`이 `받기 결과 · 받기 완료/받지 못함 · 시각 — 사유` 한 줄을 만들고 업데이트 카드(120Hz 설정 상태 줄·앱 카드·홈 새 버전 카드)와 진단 요약(`- 받기 결과:`)·통합 보고서(`s_report_download_result`)가 같은 줄을 씁니다. 새 설치 시도는 이전 받기 결과를 지웁니다(`clearDownloadResult`).
- **6개 언어 문자열 42개 추가**(`s_update_summary*`, `s_upd_short_*` 14개, `s_upd_next_*` 3개, `s_dl_reason_*` 12개, `s_dl_failed*`, `s_download_*` 3개, `s_report_download_result`, `s_install_busy`, `s_apk_empty`, `s_installer_open_failed`, `s_install_failed_reason`, `s_engine_dl_failed`). `Update.hand`/`Result`의 한국어·영어 2개 언어 문구도 6개 언어 키로 바꿨습니다.

### ② 확인 기록 성공/실패·사유 빈도 요약 줄 + 다음 행동 안내 (`UpdateHistory`, `MainActivity`)

- **`UpdateHistory.summaryLine`** — 카드에 보이는 최근 3건 기준으로 `성공 N · 실패 N · 사유별 <라벨> ×빈도` 한 줄을 더합니다(6개 언어). 실패 사유는 `reasonKind`로 묶어 빈도가 많은 것부터(동률은 먼저 본 순서) 보여 주고, 모르는 사유 원문은 절대 요약에 쓰지 않고 `기타 ×N`으로 셉니다. 라벨은 `reasonLabel`이 `HTTP 403`, `HTTP 404`, `HTTP 429`, `HTTP 500` 같은 코드나 짧은 6개 언어 단어(`오프라인`·`시간 초과`·`체크섬`·`저장 공간` 등)로 돌려줍니다.
- **`UpdateHistory.nextActionLine`** — 가장 최근 실패가 오프라인·HTTP 403·시간 초과이면 다음에 할 일을 6개 언어 한 줄로 안내합니다(`인터넷 연결(Wi‑Fi·모바일 데이터)과 VPN·광고 차단을 확인한 뒤 다시 확인하세요.` / `GitHub가 잠시 요청을 거부했습니다. 몇 분 뒤 다시 확인하세요.` / `응답이 늦습니다. Wi‑Fi를 바꾸거나 잠시 뒤 다시 확인하세요.`). 그 밖의 실패에는 지어낸 조언을 붙이지 않습니다.
- **`UpdateHistory.historyCard`** — 제목 + 기존 불릿 줄(변경 없음, `block`) + 요약 줄 + 다음 행동 줄을 합친 카드 블록. 120Hz 설정 업데이트 상태 줄과 앱 카드가 `historyCard`를 쓰고, `[기록 비우기]` 개수는 그대로 보이는 기록 수 기준입니다.

### ③ 교차 패치 (`PadCTS v1.3.9` · `PadRemote v0.1.26` · `PadFont v1.3.7`)

- **엄격 `.sha256` 줄 파서 (`UpdateFeed.parseSha256`):** 예전에는 텍스트 어디에든 첫 64-hex 토큰을 가져왔습니다. 이제 각 줄이 64-hex로 시작해 끝·공백·탭·`*`만 뒤따르는 형식(`<hex>  SmoothOS-x.apk`·`<hex> *<파일>`)만 인정하고, BOM·CR/LF/U+2028/U+2029 줄바꿈을 처리합니다. 서로 다른 해시가 두 줄에 있거나, 해시가 줄 안 다른 곳·파일명(`SmoothOS-<hex>.apk`)에 박혀 있거나, 65-hex처럼 깨진 해시 줄이 하나라도 있으면 파일 전체를 거부합니다(`""`). `fetchSha`·`fetchShaResult`·엔진 체크섬이 모두 이 파서를 씁니다.
- **`httpStatus`/`httpCode` 단어 경계:** 이제 사유 안 `http <3자리>`를 단어 시작에서만 찾습니다 — `myhttp 500`(주소가 우연히 http로 끝남)과 `HTTPS 403`은 상태 코드로 읽지 않고, `IOException: HTTP 503`·`redirect HTTP 404`처럼 사유 뒤쪽의 코드는 찾습니다(100–599, 3자리, 뒤에 숫자가 없어야 함).
- **호스트-only 오프라인 오분류 수정 (`isHostOnlyOffline`):** 오류 문구가 GitHub 호스트 이름만으로 된 DNS 실패(`api.github.com` / `api.github.com / github.com`)는 오프라인으로 보고, 구분자(` / , `)·공백만 있는 문구는 오프라인으로 보지 않습니다(호스트가 실제로 하나 있어야 함).
- **저장 버전 `isValidVersion` 검증 (`News.isValidVersion`):** `Update.latest()`가 저장된 `latestVersion`을 그대로 보여 주고 `News.newer`·릴리스 페이지 URL에 쓰던 것을, 유효한 점 표기 버전(`0.4.9`, 최대 64자, 앞뒤 공백·`v` 접두사·접미사·보이지 않는 문자 금지)만 통과시키도록 고쳤습니다. `Update.installed`의 버전 이름도 같은 검증을 거칩니다.
- **실제 GitHub 302 `Location`(서명 쿼리 949자 (v0.4.9 실측)) 통과 라이브 검증 + 회귀 픽스처 고정:** v0.4.9 릴리스의 `/releases/latest` → 자산 URL → 실제 302 `Location`(release-assets.githubusercontent.com, 서명 쿼리 포함 949자) → `Vrr.downloadRedirect`·`Vrr.downloadUrl` 통과 → 내려받은 APK의 SHA-256 == `.sha256` 자산 == API `digest`를 라이브 프로브로 확인했습니다. 같은 모양의 947자 서명 `Location` 픽스처를 `VrrTest v049`에 고정해 `DOWNLOAD_URL_MAX`(2048)·`downloadUrl`·`downloadRedirect`가 줄지 않도록 했습니다.

### ④ 심층 감사 (`reference-skills/README.md` 5종 체크리스트)

- **재시도 중 사유가 원문 토큰이던 문제 (`Update.install`의 `Retry` 콜백):** `(a, why, pause) -> problem = why`가 `HTTP 500` 같은 원문 토큰을 카드에 그대로 넣었습니다. 이제 `UpdateHistory.reasonText(why)`로 6개 언어 사유를 보여 줍니다. **검증:** `VrrTest v049` 소스 계약.
- **한 번에 3번 읽던 받기 결과 줄 (`Update.downloadResultLine`):** 1초마다 도는 카드 갱신이 `downloadResultLine`을 3곳에서 부르고 `SafePrefs.getX`마다 설정 맵 전체(`getAll`)를 복사했습니다. 이제 `getAll()` 한 스냅샷을 `SafePrefs.longOf`·`boolOf`·`stringOf`로 읽어 한 번만 복사합니다.
- **`Update.install`의 공간 부족 조기 반환 제거:** `space`만 따로 처리하던 분기를 없애고 모든 받기 실패가 같은 예외 경로(분류 → `recordDownload` → `.part`/`.dl` 정리 → `busy=false`)를 지나게 했습니다. 공간 부족은 `UpdateFeed.downloadWithRetries`가 이미 첫 시도에서 멈추고(`isSpace`) 분류기가 `저장 공간이 부족합니다…`로 설명합니다.
- **보고서 줄 정제:** 받기 결과 줄도 통합 보고서·진단에서 `clip(clean(...), 200)`을 거치고, 모르는 원문 사유는 `sanitizeError`(ANSI·제어·FORMAT·외톨이 서로게이트 제거) 뒤에만 표시됩니다.
- **접근성(360dp/600dp·글꼴 1.15×):** 요약 줄·다음 행동 줄·받기 결과 줄(원인 7종)이 6개 언어 모두 360dp에서 3줄 이내, 요약 줄은 600dp에서 2줄 이내, 받기 실패 문장은 360dp에서 4줄 이내인지 `Vrr.estimatedTextDp`로 전수 계산해 고정했습니다.
- 참고 스킬 5종: ponytail(분류·요약·다음 행동·다운로드 결과를 `UpdateHistory`의 순수 함수 한 곳으로), security-audit(엄격 `.sha256` 줄 파서·`httpStatus` 단어 경계·호스트-only 오프라인·저장 버전 검증), impeccable(새 장식 없이 실패 문장 정리), taste-skill(실패 사유 옆에 카운트와 다음 행동), ECC(수정마다 회귀 검사 고정).

### 해외 ColorOS 17 동향 (2026-12-29 밤 재확인 — 변동 없음)

상류 qoqoqi `2eb63c9`(engine-3 `6f69420`, engine-ayn-5 `d31957e` 프리릴리스)·PR #68·#66·#55 열림 유지, tryptz `999feda`(GPL-3.0 추가, v1.1.6)·LTPO-X-COS `e4eaa58`·v1.0.5·OShin `252c35a`·v17.1.3955·ColorX `35bc25f`·v1.1·Macyear `162e84d`·dsk66625 `b76df70`·Kangmori v1.3.2·OneOS `9c8fb94`·v0.5.79·SmoothNya v2.1.0·Framely v1.0.12·LSFG4-Android v0.1.6-dev15·Lkxuii v2.5 — v0.4.8 확인 이후 새 커밋·릴리스 없음.

### 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **22,855검사**(v0.4.8 21,968 → +887), `UpdateFeedTest` **379검사**(348 → +31), `RedirectTest` 52검사, `InstallSessionTest` 115검사, `PacksFsTest` 204검사, `api_check` ok — minSdk 31 초과 0개(13,139참조 · 150클래스), 6개 언어 448문장 OK, `44 plans equal`.
- 서명: 기존 키 v3-only(`apksigner verify --verbose --print-certs`: v1 false · v2 false · v3 true, 인증서 SHA-256 `ecbb201c…0d9cd2`, DN `CN=SmoothOS, O=WaraGe, C=KR`), `zipalign -c 4` OK, `aapt2 dump badging` versionCode 49 / versionName 0.4.9, 권한 9개 그대로.
- 라이브 프로브(2026-12-29 20:16 KST, 공개 릴리스 기준): `releases/latest` → tag `v0.4.9`·draft false·prerelease false, 자산 `SmoothOS-0.4.9.apk` 1,031,860바이트(1.03 MB)·`.apk.sha256` 85바이트, `UpdateFeed.parse` ok·`r.tag=0.4.9`·`News.newer(0.4.9, 0.4.8)=true`, API `digest`=`sha256:db7823b9…f5ce4db7` == APK SHA-256 == `.sha256` 자산(`parseSha256` 통과·`digestAgrees=true`), 실제 GitHub 302 `Location` **949자**(고유 서명 쿼리, `release-assets.githubusercontent.com`) → `Vrr.downloadRedirect`·`Vrr.downloadUrl` 통과 → 그 Location으로 내려받은 1,031,860바이트의 SHA-256 `db7823b9…f5ce4db7` 일치. `/workspace/downloads/SmoothOS-0.4.9.apk`·`.sha256` 복사 후 `sha256sum -c` OK.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 직접 확인하지 않았습니다(분류된 받기 실패 문구·받기 결과 줄·요약 줄·다음 행동 줄의 실제 표시와 TalkBack, 재시도 중 사유 표시, `[기록 비우기]` 뒤 받기 결과 줄 유지, 실제 예외 메시지의 분류). 다운로드·설치 방송은 실행하지 않았습니다.

### 파일

- 패키지: `dev.warage.smoothos` · versionName `0.4.9` · versionCode `49` · minSdk 31 · targetSdk 34
- 자산: `SmoothOS-0.4.9.apk` + `SmoothOS-0.4.9.apk.sha256`
- 서명: `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2` (v3-only)

## 0.4.8 (2026-12-29)

`v0.4.7` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 48). **업데이트 확인 16초 총 예산 `UpdateCheck`·리다이렉트 홉별 제한 시간 축소·버튼 연타 방어·콜백 큐 상한, `INSTALL_FAILED_*` 설치 실패 사유 6개 언어 분류·보존 규칙 통합, `UpdateFeed.parse` digest 엄격 검증·정규 소문자 태그·JSON `MAX_DEPTH=64`·`MAX_AT_MS`, 심층 감사** — 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### ① 업데이트 확인 시간 예산·연타 방어·콜백 큐 상한 (`UpdateCheck`, `Redirects`, `UpdateFeed`, `Update`)

- **실제 버그 수정 — 한 번의 확인이 최악 약 151초까지 걸릴 수 있던 문제:** `Update.check`는 `fetch(5 s)` → 1초 대기 → `fetch(10 s)`를 불렀고 `wait`는 리다이렉트 5홉의 **홉 하나**에 대한 connect/read 제한 시간이었습니다(응답 없는 망에서 첫 시도 약 50초, 재시도까지 약 151초). 이제 순수 Java **`UpdateCheck`**가 한 예산(`TOTAL_MS = 5 s + 1 s pause + 10 s retry = 16 s`)을 정하고, **`Redirects.hopTimeout`**이 홉마다 `min(설정값, 남은 예산)`을 주며(예산 소진 시 연결 전 `IOException("timeout")`), **`UpdateFeed.fetchRelease`**의 본문 읽기(`read`)도 읽기 사이에 예산을 확인해 느린 drip 응답을 `timeout`으로 끊습니다.
- **실제 버그 수정 — 쌓이는 확인 콜백의 재귀 체인:** 확인 중 도착한 콜백은 `afterCheck = prev == null ? done : () -> { prev.run(); done.run(); }`로 무한정 이어 붙어 N단 재귀 호출이 되었습니다. 이제 **`UpdateCheck.enqueue`**가 최대 4개(`MAX_QUEUED_CALLBACKS`) 배열로 관리하고 가득 차면 가장 오래된 것을 버리며, **`UpdateCheck.runAll`**이 반복문으로 각각 try/catch 실행합니다.
- **버튼 연타 방어:** 120Hz 설정·앱 카드의 확인 버튼 클릭 핸들러에 `if (Update.checking || Update.busy) return;` 가드 추가.
- **검증:** `VrrTest v048`(상수·`deadline` clamp·`remainingMs`·`canRetry`·큐 6번→`[3,4,5,6]`·던지는 콜백 격리·가득 찬 큐 drop-oldest), `RedirectTest` 34→52검사(`hopTimeout` 경계, 지난 deadline은 요청 0건 `timeout`, 3초 예산에서 2홉만 요청 후 `timeout`, 5초 예산은 200).

### ② 설치 실패 사유 6개 언어 분류·보존 규칙 통합 (`UpdateHistory`, `Update`, `ColorOs`, `MainActivity`)

- **`INSTALL_FAILED_*` 9종 분류:** PackageInstaller `EXTRA_STATUS_MESSAGE`를 `UpdateHistory.installReasonKind`(저장 공간·서명 불일치·버전 낮춤·충돌·잘못된 APK·정책 차단·검증 실패·세션/내부 오류·중단)와 `installReasonText`(6개 언어)로 분류합니다. 모르는 메시지는 `sanitizeError` 원문, 빈 메시지는 사유 없음.
- **카드·problem 문구 정제:** `installResultBlock`이 분류 문장을 쓰고 `Update.Result.onReceive`의 `problem`도 `installReasonText(msg)`로 정제합니다(전에는 `EXTRA_STATUS_MESSAGE` 원문이 `( )` 안에 그대로 붙었습니다). `hand()` 실패 문구의 예외 메시지도 정제합니다.
- **보존 규칙 한 곳으로:** `UpdateHistory.KEY_*`·`CLEARED_BY_HISTORY_RESET = {check_history}`·`KEPT_FOR_REPORT = {last_check, last_ok, last_error, install_status, install_at, install_msg}`·`clearedByHistoryReset`/`keptForReport`. `[기록 비우기]`는 `check_history`만 지우고, 마지막 확인(`lastSummary`)과 마지막 설치 결과(`installResultBlock`)는 진단 요약(`- 설치 결과:` 줄)과 통합 보고서(`s_report_install_result` 줄)에 남습니다. 새 설치 시도는 이전 설치 결과만 지웁니다.
- 6개 언어 문자열 10개 추가(`s_report_install_result`, `s_install_reason_*` 9개).

### ③ 교차 패치 (`PadFont v1.3.6` · `PadGuard v0.3.1` · `PadCTS v1.3.8`)

- **`UpdateFeed.parseDigest`:** API 자산 `digest`는 `sha256:<64 hex>`(대소문자 무관, 앞뒤 공백 허용) 또는 맨 64-hex만 인정하고 `sha512:`·`md5:`·`sha1:`·길이 불일치·비문자열은 `""`로 거부합니다. 선택된 APK 자산의 digest만 `Release.digestSha256`에 담습니다.
- **digest 대조:** `Update.fetch`가 `latestApkDigest`로 저장, `Update.install`이 다시 `parseDigest`로 검증해 `.sha256` 자산과 둘 다 알면 일치해야 다운로드(다르면 거부), 자산이 없으면 digest를 기대 체크섬으로 씁니다.
- **정규 소문자 태그 규칙 (`News.releaseTag`):** 소문자 `v` + 정확한 버전만 허용. `UpdateFeed.parse`의 `tag_name`과 `Vrr.releaseDownloadPath`가 같은 함수를 씁니다(대문자 `V0.4.8`·맨 `0.4.8`·`vv0.4.8` 거부).
- **JSON 중첩 깊이 `Vrr.MAX_DEPTH = 64`:** 깊이 상한 40→64, 65단계 이상은 `Bad("depth@…")`으로 거부해 StackOverflowError를 막습니다.
- **`UpdateHistory.MAX_AT_MS`:** `Vrr.RevoteBackoff.MAX_TIME_MS`와 같은 이름 있는 상수로 `parse`·`append`·`lastSummary`·`installResultBlock`을 통일, `1e300`·`1e309`·거대 정수·`MAX_AT_MS+1` 거부.
- **실제 GitHub 302 `Location` 통과 라이브 검증 유지.**

### ④ 심층 감사

- **실제 버그 수정 — `EXTRA_STATUS_MESSAGE` 원문이 카드에 그대로 들어가던 문제 (`Update.Result.onReceive`):** 제어 문자·bidi·무한 길이 텍스트가 `problem`에 붙을 수 있었습니다. `installReasonText`(정제 + 6개 언어 분류)로 거치고 빈 메시지는 `s_install_failed`만 표시.
- **실제 버그 수정 — 체크섬과 API digest 불일치를 통과시키던 경로 (`Update.install`):** 두 출처를 대조하지 않았습니다. 이제 둘 다 알면 일치를 요구하고, 자산이 없으면 digest로 검증합니다.
- 360dp·1.15× 글꼴 예산(설치 실패 줄 6개 언어×9종 3줄 이내) 고정, 참고 스킬 5종 점검.
- **`VrrTest` 21,553 → 21,968검사(+415)**, **`UpdateFeedTest` 300 → 348검사(+48)**, **`RedirectTest` 34 → 52검사(+18)**, `InstallSessionTest` 115검사, `PacksFsTest` 204검사.
- `api_check` ok(minSdk 31, 12,948참조 · 149클래스), 6개 언어 463문장 OK, `44 plans equal`.

## 0.4.7 (2026-12-29)

`v0.4.6` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 47). **설치 세션 경계 순수 Java `InstallSession`(`plan`·`receive`·`usableApk`), Activity 약한 콜백 `Vrr.weakRunnable`, `SafePrefs` 타입 안전 pref 읽기, `UpdateHistory` 실패 사유 6개 언어 분류, 빈 200 응답·ENOSPC 공간 부족 감지·재시도 중단, `hand()` 실패 뒤 `.prev` 보존 정책** — 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### ① 설치 세션 경계 순수 Java화 (`InstallSession`, `Update.hand()`·`Update.Result`)

- `Update.hand()`와 `Update.Result`의 PackageInstaller 세션 규칙을 Android 코드에서 떼어내 순수 Java **`InstallSession`**으로 옮겼습니다: `plan(ourPkg, sessions, storedId, waiting)`(승인 창 안의 내 활성 세션만 `busy`, 나머지 활성·비활성 잔여 세션은 `abandon` 목록, 없어진 저장 ID는 `clearStored`), `receive(receivedId, storedId, status, hasNext, message)`(세션 ID가 저장값과 다르거나 0 미만이면 위조·지연 브로드캐스트로 무시, `PENDING_USER_ACTION`은 설치 창 인텐트가 있을 때만 저장 ID를 유지하고 없으면 실패 기록, 성공·취소·거부·실패·기타 코드별 기록과 problem 처리), `usableApk(bytes)`(비어 있거나 200 MiB 초과면 거절).
- **실제 버그 수정 — 만료된 활성 세션이 설치를 영구히 막던 문제:** 예전에는 우리 패키지의 `isActive()` 세션이 하나라도 있으면 승인 창(10분)이 지났거나 프로세스가 재시작돼도 계속 '설치하고 있습니다.'로 거절했습니다. 이제 승인 창 안의 내 저장 세션만 막고, 나머지는 하나씩 `abandonSession`합니다(각각 개별 try/catch — 하나가 실패해도 다음 세션 정리와 설치가 이어집니다). 빈 APK는 세션을 만들기 전에 거절합니다.
- **`InstallSessionTest` (신규, 115검사):** 가짜 설치기(`Fake`)로 `Update.hand`/`Result.onReceive`의 같은 단계를 실행해 세션 정리·세션 ID 불일치·위조 브로드캐스트 무시·`PENDING_USER_ACTION`(인텐트 있음/없음)·성공/취소/거부/실패/기타 상태 기록·승인 창 만료 뒤 재설치·`abandonSession` 예외·빈 APK 거절·`usableApk` 경계를 고정합니다.

### ② `Update.check` 수명주기 — Activity 약한 콜백 (`Vrr.weakRunnable`)

- `Update.check`의 `done`/`afterCheck` 콜백은 정적 큐와 워커 스레드에 남으므로, MainActivity가 `this::refresh`와 `this`를 캡처한 람다를 그대로 넘기면 회전·종료·테마 재생성 뒤에도 Activity를 붙들고 파괴된 화면을 건드릴 수 있었습니다. 순수 Java **`Vrr.weakRunnable(owner, alive, work)`**로 콜백을 `WeakReference`만 담도록 묶고, `alive`(`!isFinishing() && !isDestroyed()`)가 아니거나 객체가 사라졌으면 아무것도 하지 않습니다(HOME 새 버전 확인·앱 카드·120Hz 설정의 확인 버튼 3곳, 팝업 본문은 `afterLaunchUpdateCheck()`로 이동).
- **`hand()` 실패 뒤 `.prev` 정책 점검 (`UpdateFeed.dropUnusableApk`):** 실패해도 검증된 새 APK는 슬롯에 남겨 재시도 시 재다운로드 없이 재사용하고, `.prev`는 이전 버전 백업으로 그대로 둡니다(되돌려 덮지 않음). 비어 있거나 상한을 넘는 APK 슬롯만 지워 다음 설치가 다시 받게 합니다.

### ③ 교차 패치 (`PadCTS v1.3.7` · `PadGuard v0.3.0`)

- **타입 안전 pref 읽기 (`SafePrefs`):** `SharedPreferences` 래퍼 `SafePrefs`를 추가해 모든 읽기가 `getAll()` + `instanceof`로만 값을 꺼내 타입이 어긋난 값(백업·복원·손상 XML·이전 타입 키)에도 `ClassCastException`으로 죽지 않고 기본값을 돌려줍니다(`getInt`는 int 범위 `Long` 허용, `getLong`은 `Integer` 허용, `getBoolean`/`getString`은 해당 타입만, `getStringSet`은 모든 원소가 문자열인 집합만 사본으로, `getFloat`은 유한한 `Float`·작은 정수만). `Link.init`·`ColorOs.prefs`·`Update.prefs`/`popupOn`/`setPopup`·`PairActivity.prefs`·`Ui.applyTheme`의 7개 `getSharedPreferences` 호출을 전부 `SafePrefs.of(...)`로 감쌌고 `VrrTest v047`이 `app/src` 전체를 훑어 빠진 호출이 없음을 고정합니다.
- **`UpdateHistory` 실패 사유 분류 6개 언어:** `httpCode`·`reasonKind`·`reasonText`를 추가해 실패 사유를 HTTP 403(GitHub 거부·API 한도일 수 있음)·404·429·5xx·기타 HTTP·오프라인(`UnknownHostException`·`ConnectException`·`NoRouteToHostException`·호스트 해석 실패·네트워크 없음)·시간 초과(`SocketTimeoutException`·timed out)·TLS·릴리스 정보(`json`/`Bad`/`tag`/`no-apk-asset`)·주소 거부(`check-url`/`download-url`/`redirect`)로 나눠 6개 언어 문장으로 표시합니다. 모르는 사유는 `sanitizeError`를 거친 원문 그대로, 빈 사유는 대시 없이 표시합니다. 카드와 보고서의 오프라인 `Update.why`도 `UpdateHistory.reasonText`로 정제합니다. 6개 언어 문자열 10개(`s_upd_reason_*`) 추가.
- **실제 GitHub 302 `Location`(~947자) 통과 라이브 검증 유지:** `/releases/latest` → 자산 URL → 실제 302 `Location` → 체크섬 일치를 이번 릴리스 APK로 다시 확인했습니다.

### ④ 심층 감사

- **실제 버그 수정 — 빈 200 응답을 유효한 APK로 받아들이던 문제 (`UpdateFeed.downloadApk`):** 체크섬이 없는 릴리스에서 200 + 0바이트 응답이 `ok`로 통과해 0바이트 APK를 설치 단계로 넘기던 것을 `empty`로 거절합니다(체크섬이 기대될 때도 `empty`). 체크섬 없는 캐시의 빈 APK 파일도 완료된 다운로드로 재사용하지 않고 폐기합니다.
- **실제 버그 수정 — 저장 공간 부족(ENOSPC)을 3회 재시도하던 문제:** `UpdateFeed.Space` 경계(`DISK_SPACE` 장치 구현, 테스트는 가짜 값)로 선언된 `Content-Length`가 캐시 볼륨의 가용 공간보다 크면 읽기 전에 `space: 필요 > 가용`으로 거절하고, 쓰기 중 ENOSPC(`UpdateFeed.noSpace`)도 `space`로 분류합니다. `downloadWithRetries`는 `space`를 재시도하지 않고 첫 시도에서 멈추며, `Update.install`은 "저장 공간이 부족해 받지 못했습니다… 기존 APK는 보존됩니다."로 정직하게 안내합니다.
- **`UpdateFeedTest` 253 → 300검사(+47):** 빈 200 응답(`empty`)과 빈 캐시 폐기, `Space` 선언 크기 사전 거절·알 수 없음(-1) 허용·여유 통과, 공간 부족 시 재시도 1회·요청 1건·일시정지/재시도 콜백 없음·`.prev` 보존, `noSpace`·`isSpace`, `dropUnusableApk` 정책(정상 슬롯·`.prev` 유지 → 재시도 0요청 재사용, 빈 슬롯 정리, `.prev` 덮지 않음, 누락·null 인자)을 FakeFs + 로컬 가짜 서버로 고정했습니다.
- **`VrrTest` 21,123 → 21,553검사(+430):** SafePrefs 순수 규칙과 전수 래핑 소스 계약, `Vrr.weakRunnable`(WeakReference 캡처·`alive` 거짓/예외·콜백 예외·null 인자), `UpdateHistory` 분류·정제·카드/보고서 문장, 6개 언어 360dp/1.15× 사유 줄바꿈 예산(3줄 이내), v0.4.7 소스 계약.
- 참고 스킬 5종: ponytail(세션 결정·사유 분류를 한 곳의 순수 함수로, Android는 얇게), security-audit(세션 ID 위조·빈 파일·저장 공간 경계), impeccable(새 장식 UI 없이 기존 카드 문장 정리), taste-skill(오류를 결과 옆에 평문으로), ECC(수정마다 회귀 검사 고정).
- 해외 ColorOS 17 동향(2026-12-29 밤 재확인 — 변동 없음): 상류 qoqoqi `2eb63c9`(engine-3 `6f69420`, engine-ayn-5 `d31957e` 프리릴리스)·PR #68·#66·#55 열림 유지, tryptz v1.1.6+GPL-3.0(PR #53 병합)·LTPO-X-COS `e4eaa58`·v1.0.5·OShin v17.1.3955·ColorX v1.1·Macyear·dsk66625·Kangmori v1.3.2·OneOS `9c8fb94`·v0.5.79·SmoothNya v2.1.0·Lkxuii v2.5 변동 없음 → 코드·문구 변경 없이 문서에 재확인 결과만 기록.
- **실기기 미검증.** `api_check` ok(minSdk 31, 참조·클래스 수는 최종 로그), 6개 언어 문장 OK, `44 plans equal`, `RedirectTest` 34검사, `PacksFsTest` 204검사.

## 0.4.6 (2026-12-29)

`v0.4.5` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 46). **`Update.install` 준비 경로 순수 Java화(`UpdateFeed.prepareApk`·`cleanup`·`commitDownloaded`·`Fs`), 설치 결과 카드 표시, 확인 기록 `[기록 비우기]`·360dp/1.15× 예산, `api.github.com` 다운로드 `releases` 경로 제한·확인 중 중복 요청 콜백 큐잉** — 새 권한 없음(9개 유지), 기존 서명 키 v3-only 그대로.

### ① `Update.install` 준비 경로 순수 Java화 (`UpdateFeed.prepareApk`·`cleanup`·`commitDownloaded`·`Fs`)

- `UpdateFeed.Fs`(존재·길이·SHA-256·mkdirs·이동·삭제·목록·canonical)와 장치 구현 `DISK_FS`를 추가하고 `Update.install`의 캐시 재사용·손상 캐시 폐기·`.prev` 보존/복원·`cleanup`·재시도를 순수 Java로 옮겼습니다. `sha256File`은 스트리밍 SHA-256이고 파일 이름은 `News.tagVersion`으로 정규화한 `SmoothOS-<버전>.apk[.prev|.part]`입니다.
- **실제 버그 수정:** 체크섬이 맞지 않거나 읽을 수 없는 손상 캐시 APK가 `apk → .prev` 이동으로 정상 `.prev`를 덮어쓰던 문제 → 손상 캐시는 삭제(폐기) 후 새로 받고, 삭제조차 실패하면 `cache` 사유로 중단해 `.prev`를 보존합니다. 재사용 시 남아 있던 `.part`/`.dl` 잔여물도 지웁니다. 최종 이동 실패 시 `.prev`를 APK 자리로 되돌리고(복원 실패 시 `.prev` 유지) `.part`/`.dl`을 지웁니다.
- `cleanup(dir, Fs, keep…)`은 다른 버전의 APK·`.prev`·`.part`·`.dl`만 정리하고 정확한 유지 이름은 건드리지 않으며, 캐시 디렉터리 밖으로 향하는 심볼릭 링크는 따라가지 않습니다.
- **`UpdateFeedTest` 166 → 253검사(+87):** FakeFs(이동·삭제 실패 주입, 심볼릭 링크 탈출) + 로컬 가짜 서버로 신규 다운로드·체크섬 일치 재사용(요청 0건)·손상 캐시 폐기와 `.prev` 보존·삭제 실패 거부(`cache`)·재시도 800ms·최종 이동 실패 `.prev` 복원과 복원 실패·`cleanup`·인자 거부·실제 규칙 연결 전 거부를 고정했습니다.

### ② `Update.Result` 설치 결과 카드 표시 (`UpdateHistory.installResultBlock`)

- `Update.Result`의 최종 상태(성공·취소·기기 정책 거부·실패 사유)를 `install_status`·`install_at`·`install_msg`(정제·120자 절단)로 저장하고, 업데이트 카드(120Hz 설정 상태 줄·앱 카드·홈 새 버전 카드)에 `설치 결과 · 설치 완료/설치 취소됨/기기 정책으로 거부됨/설치 실패 · 시각 — 사유` 한 줄로 표시합니다. 설치 창을 못 연 경우도 실패로 기록, 새 설치 시작 시 이전 결과 삭제.
- 6개 언어 문자열 `s_install_result`·`s_install_ok`·`s_install_aborted`·`s_install_refused`·`s_install_failed` 추가.

### ③ 확인 기록 관리·접근성

- 업데이트 접이식에 `[기록 비우기 (N건)]` 버튼(개수 표시 확인 창, `check_history`만 삭제, 결과 토스트)을 추가했습니다(`Update.clearCheckHistory`). 6개 언어 `s_upd_hist_clear`·`s_upd_hist_clear_q`·`s_upd_hist_clear_msg`·`s_upd_hist_clear_ok`·`s_update_hist_none`.
- 360dp/1.15× 글꼴 예산: 14sp·328dp 본문에서 120자 사유 줄이 6개 언어 모두 9줄 이내, 제목·사유 없는 설치 결과 줄도 예산 안에 듦을 `VrrTest v046`이 고정했습니다.
- `updateNotesOpen`·`updateShaOpen`을 설치 시작(`Update.clearDialogToggles`)과 `popupSeen` 갱신 때도 정리합니다.

### ④ 심층 감사

- **`api.github.com` 다운로드 경로 제한(PadRemote v0.1.24 교차):** `Vrr.downloadUrl`이 `/repos/WaraGe/SmoothOS/releases`·`/releases/...`만 허용 — 저장소 루트·`issues`·`pulls`·`actions`·`contents` 거부. `VrrTest` 루트 허용 단언 갱신 + 경계 16종.
- **실제 버그 수정 — 확인 중 중복 요청 콜백 유실 (`Update.check`):** 확인이 진행 중일 때 들어온 호출의 `done` 콜백이 버려지던 경합 → `afterCheck` 큐로 현재 확인 종료 시 함께 실행, 동기 실패 경로도 콜백 실행.
- **`last_check`/`last_error` 노출:** 통합 상태 보고서(`s_report_update_check`·`s_report_update_none`)와 진단 요약에 저장된 마지막 확인 결과 한 줄(`UpdateHistory.lastSummary`).
- `VrrTest` **20,820 → 21,123검사(+303)**, `UpdateFeedTest` 253검사, `RedirectTest` 34검사, `PacksFsTest` 204검사, `api_check` ok(minSdk 31, 12,694참조 · 141클래스), 6개 언어 461문장 OK, `44 plans equal`. 해외 ColorOS 17 동향 2026-12-29 19시경 재확인 변동 없음. **실기기 미검증.**

## 0.4.5 (2026-12-29)

`v0.4.4` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 45). **`Vrr.downloadUrl` GitHub 릴리스 경로 자산 바인딩(`SmoothOS-<버전>.apk`/`.sha256`·`engine-N/frame-interpolation.dll`/`.sha256`), 엔진 chunked 스트림 `maxBytes` 경계, 업데이트 확인 기록 3줄(성공/실패·시각·사유, `UpdateHistory`)과 `updateNotesOpen`/`updateShaOpen` 초기화, APK 다운로드·재시도·`.dl`/`.part` 정리·체크섬의 순수 Java `UpdateFeed.downloadApk`/`downloadWithRetries` 통합, 재시도 성공 뒤 남던 `Update.problem` 정리·최종 이동 실패 시 직전 APK 복원·확인 런타임 예외 `last_ok=false` 기록** — 감사·회귀 테스트·빌드·서명·문서까지 마쳤습니다. 새 권한 없음(9개 유지), 기존 키 v3-only, `AIHub`·`AutoScreenTranslate`·`PadLink` 미접촉.

### ① `Vrr.downloadUrl` 릴리스 경로 자산 바인딩 (`releaseDownloadPath`·`engineReleaseTag`)

- github.com 릴리스 다운로드 경로가 접두(`/WaraGe/SmoothOS/releases/download/`)만 확인하던 것을 **정확한 `태그/자산` 두 칸**으로 좁혔습니다: `v<버전>/SmoothOS-<버전>.apk`, `.apk.sha256`, `.sha256`(버전 1~4 마디 × 1~4자리, 태그와 자산 버전 일치 필수) 또는 `engine-N/frame-interpolation.dll`·`.dll.sha256`(선택적 소문자 에디션 `engine-ayn-5`, 숫자 1~3자리)만 허용합니다. 다른 태그·다른 파일명·버전 불일치·추가 경로 칸·5마디 버전·대문자 `V`/`Engine`·점 세그먼트 탈출은 모두 거부합니다. `objects.githubusercontent.com`·`release-assets.githubusercontent.com` 리다이렉트 호스트는 정확 일치 + `hasSafePath` 규칙 그대로입니다.
- **경계 테스트:** `VrrTest v045`가 유효 자산 9종·거부 22종·상대 `Location`(`SmoothOS-0.4.5.apk.sha256` 통과, `SmoothOS-0.4.4.apk` 거부)·`engineReleaseTag` 직접 경계를 고정합니다. `UpdateFeedTest`는 선언 `Content-Length` 없는 **chunked 엔진 스트림**이 `maxBytes`(10바이트)를 1바이트라도 넘으면 `too large`로 거부하고 정확히 `maxBytes`면 통과하는 경계를 로컬 가짜 서버로 검사합니다.

### ② 업데이트 확인 기록 3줄·펼침 상태 초기화 (PayCal v0.4.9 교차 패치)

- 순수 Java **`UpdateHistory`**(`MAX_RECORDS = 3`, `MAX_ERROR_CHARS = 120`, `MAX_RAW_CHARS = 4096`): `Update.recordCheck`가 확인이 끝날 때마다 `last_check`·`last_ok`·`last_error`·`check_history`(JSON 3건, 최신 순)를 저장합니다. 성공/실패·시각(`Vrr.time`, `MM-dd HH:mm:ss`)·실패 사유(ANSI/제어/FORMAT 제거, 줄바꿈→공백, 120자 서로게이트 안전 절단)를 업데이트 카드(120Hz 설정의 업데이트 상태 줄 `smoothUpd`)와 앱 카드(`updNow`)에 3줄로 표시합니다. 손상·조작된 저장값(비배열·4KB 초과·형식 불일치)은 조용히 버리고, `Update.checkHistory()`는 저장 문자열이 바뀔 때만 파싱해 1초 갱신에서 JSON을 매번 읽지 않습니다.
- **펼침 상태 위생(`Vrr.resetUpdateToggles`):** `Update.fetch`가 릴리스 JSON을 저장할 때 새 버전이 없거나(같거나 더 낮음) 최신 태그가 이전과 달라지면 `updateNotesOpen`·`updateShaOpen`을 지웁니다. 같은 새 버전을 다시 확인할 때는 사용자가 펼쳐 둔 상태를 유지합니다.
- 6개 언어 문자열 `s_update_history_title`·`s_update_hist_ok`·`s_update_hist_fail` 추가.

### ③ 다운로드·재시도·`.part` 정리 감사 (`UpdateFeed.downloadApk`·`downloadWithRetries`, `Update.install`)

- `Update.download`(Android 의존)를 순수 Java **`UpdateFeed.downloadApk`**로 옮겼습니다: 공용 `Redirects.follow` 루프, 200만, 선언 `Content-Length`와 **chunked 본문 모두 `maxBytes` 상한**, 선언 길이와 실제 바이트 일치, 스트리밍 중 계산한 SHA-256을 공개 체크섬과 비교, 성공 시에만 `part + ".dl"` 임시 파일을 `part`로 이동하고 실패 시 `.dl`을 항상 삭제합니다. **`downloadWithRetries`**는 최대 3회·증가하는 대기(800ms→1,600ms)·실패 사유 콜백·최종 실패 시 `.part`/`.dl` 삭제를 담당하고 `Update.install`이 그대로 씁니다.
- **실제 버그 수정:** 성공한 재시도 뒤에도 첫 실패 문구가 `Update.problem`에 남아 성공한 다운로드·설치 직후에도 카드가 오류를 표시하던 문제 → 성공·`hand()`·설치 성공 시 `problem = ""`. 최종 `part → apk` 이동이 실패하면 `apk → prev`로 옮긴 직전 APK를 `apk` 자리로 되돌립니다. `UpdateFeedTest` 123→166검사(다운로드 성공·302·체크섬 불일치·404·선언/chunked 상한·짧은 본문·실제 규칙 연결 전 거부(요청 0)·2회 실패 뒤 3회째 성공(대기 800/1,600ms·`attempt` 전달)·전부 실패 시 `.part`/`.dl` 삭제·중단·인자 검증).

### ④ 심층 감사 — 런타임 예외 기록·서명 지문 캐시

- `Update.check`의 작업 스레드에서 예기치 않은 `Throwable`이 나면 이전 `checked` 상태(`newer` 등)가 그대로 남던 문제 → `checked = "offline"`, **`last_ok = false`**·실패 시각·사유를 prefs와 확인 기록 3줄에 남깁니다. 바깥 `RuntimeException | Error` 경로에도 기록을 추가했습니다.
- `Update.installedSigner`는 성공한 비어 있지 않은 짧은 지문만 프로세스 동안 캐시(`signerCache`, 실패·빈 값은 캐시하지 않음)함을 소스 계약으로 고정했습니다.
- `UpdateHistory` 회귀: 손상·초과·형식 경계 12종, 3건 상한·최신 순서, `0`/음수/초과 시각 거부, 따옴표·백슬래시 왕복, 사유 정제(ESC·양방향·제로폭·줄바꿈·연속 공백·120자·이모지 절단), 카드 줄·블록 3줄 상한.

### ⑤ 검증·문서

- `bash tools/test.sh` 전체 통과: `VrrTest` **20,820검사**(v0.4.4 20,616 → +204), `UpdateFeedTest` **166검사**(123 → +43), `RedirectTest` 34검사, `PacksFsTest` 204검사, `api_check` ok — minSdk 31 초과 0개, 6개 언어 461문장 OK, `44 plans equal`.
- 서명: 기존 키 v3-only(`ecbb201c…0d9cd2`), `zipalign -c 4` OK, 권한 9개 그대로.
- 해외 ColorOS 17 동향: 2026-12-29 재확인 결과 변동 없음.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 직접 확인하지 않았습니다(경로 바인딩·확인 기록 3줄·재시도/`.part` 정리·이전 APK 복원·예외 기록).

## 0.4.4 (2026-12-29)

`v0.4.3` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 44). **엔진 다운로드 `UpdateFeed` 통합·엔진 카드 크기/SHA-256/서명 요약**, **업데이트 창 `[릴리스 페이지 열기]`·`[주소 복사]`·`[공유]` 2줄 분리와 대기 APK `SHA-256` 접이식 토글**, **다운로드 호스트 정확 일치(`objects.githubusercontent.com`·`release-assets.githubusercontent.com`)와 자산 `size` 상한**, **초안 표시 TalkBack 라이브 리전**, **`Lang.f` 단일 패스·`Lang.row` 색인** — 감사·회귀 테스트·빌드·서명·문서까지 마쳤습니다. 새 권한 없음(9개 유지), 기존 키 v3-only, `AIHub`·`AutoScreenTranslate`·`PadLink` 미접촉.

### ① 엔진 다운로드 `UpdateFeed` 통합 + 엔진 카드 메타 (`UpdateFeed.fetchEngine`, `Update.fetchEngine`, `Packs.fetch`, `Packs.engineSha`/`engineSize`)

- **엔진 DLL도 공용 리다이렉트 루프·체크섬 경로로:** `Packs.fetch`가 `Update.follow`를 직접 부르던 경로를 순수 Java `UpdateFeed.fetchEngine`으로 옮겼습니다. APK 다운로드와 같은 `Redirects.follow`(첫 주소와 모든 홉을 `Vrr.downloadUrl`로 검증 — 302의 `release-assets.githubusercontent.com` 통과), `Pack.MAX`(16 MiB) 상한 읽기(선언된 Content-Length 초과도 연결 전 거부), 수신 바이트의 SHA-256(`UpdateFeed.sha256Hex`) 계산, 공개된 `frame-interpolation.dll.sha256` 비교(`fetchShaOrNull` — 404는 미게시로 통과, 다른 64-hex는 `sha256 mismatch`, 그 밖의 실패·미해시 응답은 `checksum`으로 거부)까지 한 곳에서 처리합니다.
- **엔진 카드 메타:** 엔진이 파일에서 동작 중일 때 `Packs.engineSize()`·`Packs.engineSha()`가 `Pack.dll`에서 한 번만 계산해(초당 갱신에서 16 MiB 해시 반복 없음) 십진 크기(`Vrr.formatBytes`)·SHA-256 앞 8…끝 6 hex(`Vrr.shortFingerprint`)·서명 요약(이 앱 서명 키 또는 직접 만든 엔진 서명 지문)을 카드에 표시합니다. 앱에 든 내장 엔진이면 표시하지 않습니다.
- **`UpdateFeedTest` 확대(72 → 123검사):** 로컬 가짜 서버로 ① 자산 `size`가 0·음수·`MAX_APK` 초과·long 오버플로면 0으로 거부되고 `MAX_APK` 이하는 유지 ② 엔진 DLL 302 왕복 + 체크섬 302 왕복(대문자→소문자) 통과·수신 바이트/크기/로컬 SHA-256 ③ 체크섬 404는 미게시로 통과(로컬 해시만 기록) ④ 다른 체크섬은 `sha256 mismatch`(바이트 미반환) ⑤ 200 무해시·500은 `checksum` 거부 ⑥ DLL 404·`too large: 20`(선언 길이 초과)·`url` ⑦ 실제 `downloadUrl` 규칙의 연결 전 거부(요청 0건)·리다이렉트 루프 ⑧ `fetchShaOrNull`(404만 null, 그 밖의 실패는 빈 문자열)·`sha256Hex`(알려진 `abc` 벡터).

### ② 업데이트 창 교차 패치 (PadCTS v1.3.4 · PayCal v0.4.8 · PadFont v1.3.2)

- **두 줄 버튼:** `[릴리스 페이지 열기]`를 위 전체 줄에, `[주소 복사]`·`[공유]`를 아래 반씩 두는 두 `Ui.actions` 줄로 나눴습니다(600 dp 태블릿에서 세 버튼을 한 줄에 두면 글자 폭이 약 130 dp로 줄어 긴 라벨이 잘리는 문제 방지; 360 dp 휴대폰에서는 세 버튼이 전체 폭으로 쌓임). 세 동작 모두 `Vrr.isAllowedReleasePageUrl`로 다시 확인하며, 브라우저·공유 대상이 없으면 주소를 클립보드에 복사하고 안내 토스트를 띄웁니다.
- **대기 APK SHA-256 접이식 토글:** 이미 받아 캐시에 남은 APK(`Update.downloadedApk`)의 SHA-256을 `Update.pendingApkSha`가 64-hex(`Vrr.isSha256Hex`)일 때만 돌려주고, 창에는 짧은 형태(`Vrr.shortSha`, 앞 12 hex + `…`)를 보여 주며 `[SHA-256 전문 보기]/[SHA-256 접기]`(`updateShaOpen` 보존)로 64-hex 전문을 펼칩니다.
- **다운로드 호스트 정확 일치:** `Vrr.downloadUrl`이 `*.githubusercontent.com` 와일드카드를 버리고 `objects.githubusercontent.com`·`release-assets.githubusercontent.com`만 정확히 일치시킵니다(서명 쿼리는 그대로 허용, 경로는 `hasSafePath`). `github.com`은 `/WaraGe/SmoothOS/releases/download/...`, `api.github.com`은 `/repos/WaraGe/SmoothOS/...`만 허용합니다. `Update.download`·`fetchSha`·`Packs.fetch`·`UpdateFeed.fetchRelease/fetchEngine` 모두 이 규칙을 쓰는 `DOWNLOAD_RULE`·`CHECK_RULE`을 통과합니다.
- **자산 `size` 상한·안전 표시:** GitHub JSON `size`가 0·음수·`Long` 오버플로·`MAX_APK_BYTES`(200 MiB) 초과면 `UpdateFeed.sizeOf`가 0으로 거부하고, 표시는 `Vrr.formatApkSize`(0·음수·상한 초과는 빈 문자열)로 걸러 이상한 크기 줄이 나오지 않습니다. `Update.MAX_APK`·`UpdateFeed.MAX_APK`는 `Vrr.MAX_APK_BYTES` 한 곳을 씁니다.

### ③ 초안 표시 접근성 + 360 dp·1.15× 예산 검사

- **`smoothAppDraftNote` 라이브 리전:** 안내 줄을 빈 문자열로 만들고 `ACCESSIBILITY_LIVE_REGION_POLITE`를 붙여, 활성/비활성에 따라 `updateAppDraftViews`가 글자를 넣고 비웁니다(처음부터 상수 글자가 들어 있어 `Ui.say`가 아무 일도 하지 않던 문제 수정 → TalkBack이 조건 변화를 실제로 읽음).
- **[초안 지우기] 상태 변화 안내:** 패키지명 칸 아래에 같은 문양의 polite 라이브 리전 줄(`smoothAppPkgNote`, `s_app_pkg_draft_note`)을 두어 버튼이 보이거나 사라질 때 읽히게 했고, 버튼 자체에도 라이브 리전을 붙였습니다.
- **예산 검사:** `Vrr.estimatedTextDp`(보수적 폭 추정 — 한글·CJK 1.0 em, 태국어 0.65/결합 0, 키릴 0.58, ASCII 0.55~0.75)로 360 dp 휴대폰의 `[초안 지우기]` 옆 120 dp 입력칸, 업데이트 창 버튼 3종의 360/480/600 dp 배치, 600 dp 한 줄 3버튼(영어·러시아어 잘림)과 두 줄 분리의 필요성을 `VrrTest v044`로 고정했습니다.

### ④ 심층 감사 수정 (참고 스킬 5종)

1. **`Lang.f` 연속 치환·`String.format` 이중 해석** — `%1$s` 등을 차례로 `replace`한 뒤 `String.format`을 다시 돌려 인자 안의 자리표시자·`%`가 다시 치환되거나(숫자 자리 `%2$s`가 인자 값으로 바뀜) `%` 포함 인자에서 `%d`가 포맷되지 않고 남던 경로 → 왼쪽에서 오른쪽으로 **한 번만** 훑는 치환(`%%`, `%N$s`, `%N$d`)으로 교체. `VrrTest v044`.
2. **`Lang.row` 선형 스캔** — 모든 문장 조회가 `SIX` 전체를 앞에서부터 비교하던 O(n) 경로 → 첫 조회 때 만든 `HashMap` 색인으로 O(1)(중복 키는 첫 행 우선, 기존 동작과 동일). `VrrTest v044`.
3. **릴리스 페이지 점 세그먼트** — `Vrr.releasePageUrl`이 `/WaraGe/SmoothOS/releases/` 접두만 확인해 `/releases/../../Other/Repo` 같은 경로가 통과하던 틈 → `Vrr.isAllowedReleasePageUrl`로 분리하고 `hasSafePath` 적용. `VrrTest v044`.
4. **클립보드 복사 크래시** — `MainActivity.copy`가 `ClipboardManager` null·`setPrimaryClip` RuntimeException(큰 텍스트의 바인더 한도 등)에서 클릭 핸들러 밖으로 예외를 던지던 경로 → `copyToClipboard`가 boolean으로 닫고 실패 토스트(`s_copy_failed`). `VrrTest v044` 소스 계약.
5. **와일드카드 다운로드 호스트** — `*.githubusercontent.com`이 raw·gist·user-images 호스트까지 허용하던 문제(②의 정확 일치 규칙). `VrrTest v044`.
6. **초안 안내 줄 무음** — 처음부터 같은 글자라 라이브 리전이 울리지 않던 문제(③). `VrrTest v044`.

### ⑤ 해외 ColorOS 17 동향 (2026-12-29 17시경 `gh api` 재확인 — 변동 없음)

상류 qoqoqi `2eb63c9`(engine-3 헤드 `6f69420`)·PR #68·PR #66 열림 유지, tryptz v1.1.6+GPL-3.0(PR #53)·LTPO-X-COS `e4eaa58`·v1.0.5·OShin v17.1.3955·ColorX v1.1·Macyear·dsk66625·Kangmori v1.3.2·OneOS `9c8fb94`·SmoothNya v2.1.0 변동 없음.

### ⑥ 검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **20,616검사**(v0.4.3 20,260 → +356), `UpdateFeedTest` **123검사**(72 → +51), `RedirectTest` 34검사, `PacksFsTest` **204검사**(193 → +11), `api_check` ok — minSdk 31 초과 0개(12,422참조 · 132클래스), 6개 언어 461문장 OK.
- 서명: 기존 키 v3-only(`ecbb201c…0d9cd2`), `zipalign -c 4` OK, 권한 9개 그대로.
- **실기기 미검증:** OPD2515 ColorOS 17 실기기에서 직접 확인하지 않았습니다(엔진 카드 메타 표시, 업데이트 창의 두 줄 버튼·SHA-256 토글, TalkBack 라이브 리전).

## 0.4.3 (2026-12-29)

`v0.4.2` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 43). **앱 검색 필터·정렬 칩 선택까지 초안 보존 + 초안 표시**, **`UpdateFeed` 순수 Java 분리(자산 선택·체크섬 파싱·노트 요약) + 로컬 가짜 API 서버 왕복 테스트 `UpdateFeedTest`**, **업데이트 창 릴리스 노트 접기/펼치기·십진 APK 크기·`shortFingerprint` 서명 지문**, **`LiquidGlassTabBar` `wasDragging`·경계 햅틱·NaN/무한대 방어** — 감사·회귀 테스트·빌드·서명·문서까지 마쳤습니다. 새 권한 없음(9개 유지), 기존 키 v3-only, `AIHub`·`AutoScreenTranslate`·`PadLink` 미접촉.

### ① 앱 검색 필터·정렬 초안 보존 + 초안 표시 (`textDrafts`의 `app_filter`·`app_sort`, `Vrr.draftChoice`)

- **필터(`appFilterSel`)·정렬(`appSortSel`) 칩 선택 보존:** v0.4.2는 검색어(`appQuery`)만 `textDrafts`(`app_query`)에 보존하고 `build()` 때 필터·정렬을 0으로 되돌려, 검색어가 복원돼도 칩이 '전체·이름순'으로 바뀌는 불일치가 있었습니다. 이제 필터(`app_filter`)·정렬(`app_sort`) 선택도 같은 `textDrafts`에 함께 저장해 테마·언어 전환(`build()`), `onPause`, `onSaveInstanceState`, 프로세스 재시작 뒤에도 검색 조건이 그대로 돌아옵니다. 읽을 때는 `Vrr.draftChoice(raw, 3)`가 한 자리 숫자 0..2만 인정하고 변조·손상 값은 0으로 안전하게 떨어뜨립니다. `[필터·검색 초기화]`를 누르면 검색어·필터·정렬 초안을 모두 지웁니다.
- **초안 시각 표시:** 검색어·필터·정렬 중 하나라도 기본값이 아니면 `s_app_draft_note` 안내 줄과 `[필터·검색 초기화]` 버튼을 항상 표시합니다(옛 버튼은 결과 0건일 때만 보였습니다). 패키지명 칸에는 입력 중인 초안이 있으면 옆의 `[초안 지우기]`(48 dp, 6개 언어) 버튼이 보이고 한 번에 지웁니다. 초안은 여전히 스스로 적용되지 않습니다.

### ② `UpdateFeed` 순수 Java 헬퍼 + 로컬 가짜 API 서버 테스트 (`UpdateFeed`, `UpdateFeedTest`, `Update`)

- **자산 선택·체크섬 파싱 분리:** `Update.fetch` 안에 있던 엄격 JSON 자산 선택(`SmoothOS-<tag>.apk`·`.apk.sha256`/`.sha256`, `browser_download_url`은 `Vrr.downloadUrl` 통과, `html_url`은 `Vrr.releasePageUrl`, 릴리스 노트는 `Vrr.sanitizeReleaseNotes`, 자산 `size`)과 `fetchSha`의 64-hex 해시 파싱을 Android 없는 순수 Java `UpdateFeed`로 옮겼습니다. `Update.fetch`/`fetchSha`는 prefs·연결 열기만 남기고 위임합니다. 해시 파싱은 정규식을 선형 스캔(`parseSha256`)으로 바꿔 같은 경계 규칙(정확히 64-hex, 앞뒤가 Java 단어 문자가 아님)을 지키고 ReDoS 여지를 없앴습니다.
- **`app/test/UpdateFeedTest.java`(신규 72검사):** 로컬 가짜 HTTP 서버로 ① 실제 `Vrr.isAllowedCheckUrl`/`downloadUrl` 규칙이 로컬 서버에 **연결 전 거부**(요청 0건) ② 302 리다이렉트 후 릴리스 JSON 왕복 — APK·체크섬 자산, `shaListed`(주소가 거부된 체크섬도 약속을 유지), `html_url` 허용/대체, 노트 정제, `size`(999,999 B) ③ 실패 사유(`HTTP 403 (GitHub API)`·`HTTP 404 (GitHub API)`·`HTTP 500`·`json`·`tag`·`no-apk-asset`·`Bad: …`·`redirect-loop`) ④ `fetchSha` 왕복(302·대문자→소문자·65-hex 거부·404·빈 URL) ⑤ `parseSha256` 경계 ⑥ `notesCollapsible`/`notesSummary`/`notesFull`/`cut`(마크다운 제거·표 행 `·` 접기·제어/FORMAT 제거·4,000자 상한·서로게이트 안전)을 고정했습니다.
- **업데이트 창 (`MainActivity.showUpdateDialog`):** 긴 릴리스 노트는 한 줄 요약(`UpdateFeed.notesSummary`, 140자)으로 접혀 있고 `[자세히 보기]/[접기]` 버튼으로 전체(`notesFull`, 최대 4,000자)를 펼칩니다(짧은 노트는 버튼 없음, 펼침 상태는 `updateNotesOpen`에 보존). 노트 아래에 APK 크기를 십진 `KB`/`MB`로(`Vrr.formatBytes` — 999,999 B → `1.00 MB`, 999,994 B → `999.99 KB`), 설치된 앱의 짧은 서명 지문(`Vrr.shortFingerprint` — SHA-256 앞 8…끝 6 hex, `ecbb201c…0d9cd2`)과 이미 받아 둔 APK가 있으면 그 지문을 함께 표시합니다. 설정의 업데이트 상태 줄에도 새 버전이 있을 때 `· 995.00 KB · ecbb201c…0d9cd2`처럼 붙습니다.

### ③ `LiquidGlassTabBar` 가드 · 십진 `formatBytes` 점검 (PadCTS v1.3.2 · PadRemote v0.1.21 · PadFont v1.3.1 교차 패치)

- **드래그 시작 이중 햅틱 방지(`wasDragging`):** `ACTION_DOWN`의 잡기 햅틱 한 번 위에, 드래그를 시작하는 첫 `MOVE`는 탭 경계 햅틱을 울리지 않습니다(`boolean wasDragging = dragging;` + `if (wasDragging)`). 이후 드래그 중 실제로 탭 경계를 넘을 때만 가벼운 `CLOCK_TICK`을 45 ms 간격(`Glass.BOUNDARY_HAPTIC_MIN_MS`·`Glass.boundaryHapticDue`)으로 울립니다. 같은 칸 안 이동(1.1→1.9)은 `Glass.crossedBoundary`가 -1이라 울리지 않습니다.
- **NaN/무한대 방어:** `ACTION_DOWN`·`MOVE`·드래그 계산에서 `Float.isFinite`로 비유한 좌표를 거부하고(잡기·드래그·햅틱 없음, 자식 클릭도 차단), `ACTION_UP`의 비유한 속도는 0으로, `Glass.tabPositionAt`·`tabPillLeft`·`tabNearest`·`tabSnap`·`springStep`·`springSettled`·`isTapWithin`·`snap8`·`clamp`는 NaN과 ±Infinity를 모두 안전하게 닫습니다.
- **`formatBytes` 점검:** SmoothOS에는 바이트 크기 표시가 없어 `Vrr.formatBytes`를 추가했습니다. 단위는 `B`·`KB`·`MB`·`GB`·`TB` 십진법만 쓰고 반올림이 1000.00에 닿으면 승격합니다(999,999 B → `1.00 MB`, 999,994 B → `999.99 KB`, 999,999,999 B → `1.00 GB`).

### ④ 감사 수정 (참고 스킬 5종)

1. **무한대 터치 x에서 알약이 마지막 탭으로 튀던 문제** — `Glass.tabPositionAt`/`tabPillLeft`/`tabNearest`/`tabSnap`이 NaN만 막고 ±Infinity는 `clamp`에서 상한(`count-1`)으로 잘려 마지막 탭으로 이동하던 결함 → `Float.isFinite` 검사로 0(첫 탭)에 고정, `VrrTest v043`.
2. **경계 햅틱 시계 역행 오버플로** — `Glass.boundaryHapticDue`가 `now - last >= 45`를 먼저 계산해 `now = Long.MIN_VALUE` 같은 극단 역행에서 오버플로로 "울릴 때"가 되던 경로 → `now < last`를 먼저 거부하도록 수정, `VrrTest v043`.
3. **릴리스 노트 제목 '#' 제거의 이차 시간** — `UpdateFeed.summarizeBody`가 `while (line.startsWith("#")) line = line.substring(1).trim()`으로 1 MiB '#' 줄에서 O(n²)이 되던 경로 → 인덱스 한 번 훑기로 선형화, `UpdateFeedTest`(200,000개 '#' 줄).
4. **매초 갱신에서 서명 지문 재조회** — 설정 상태 줄이 1초마다 `Update.installedSigner`를 불러 `PackageManager.getPackageInfo`를 매번 호출하던 문제 → 성공한 지문을 프로세스 수명 동안 캐시(실패·빈 값은 캐시하지 않음).
5. **검색 초기화 버튼이 결과 0건일 때만 보이던 문제** — 검색어·필터가 걸려 결과가 남아 있으면 `[필터·검색 초기화]`가 사라져 한 번에 되돌릴 수 없던 UI 공백 → 초안이 하나라도 활성이면 항상 표시.
6. **v0.4.2의 필터·정렬 초기화 불일치** — 위 ①(검색어만 복원되고 칩은 초기화).

### ⑤ 동향 (2026-12-29 17시경 `gh api` 재확인 — 변동 없음)

- 상류 qoqoqi `2eb63c9`(engine-3 헤드 `6f69420`)·PR #68(updated 2026-12-28 07:37:48Z·댓글 0)·PR #66 열림 유지, tryptz v1.1.6+GPL-3.0(PR #53)·LTPO-X-COS `e4eaa58`·v1.0.5·OShin v17.1.3955·ColorX v1.1·Macyear·dsk66625·Kangmori v1.3.2·OneOS `9c8fb94`·SmoothNya v2.1.0 모두 변동 없음 → 문서 동향 변경 없음.

### ⑥ 테스트·검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **20,260검사**(v0.4.2 20,005 → `v043()` 255검사 추가), **`UpdateFeedTest` 72검사**(신규), `RedirectTest` 34검사, `PacksFsTest` 193검사, `api_check` ok — minSdk 31 초과 0개(12,277참조 · 131클래스), 6개 언어 460문장 OK, frame probe OK.
- 서명: 기존 키 v3-only(`ecbb201c…0d9cd2`), 권한 9개 그대로, versionCode 43 / versionName 0.4.3.

## 0.4.2 (2026-12-29)

`v0.4.1` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 42). **패키지명·앱 검색 텍스트 초안 보존**, **설정 읽기 출처 진단 한 줄·최대 5키 일괄 읽기**, **다운로드 URL 경로 규칙(`hasSafePath`)·`downloadRedirect`·`Redirects.follow` 로컬 가짜 HTTP 서버 테스트** — 감사·회귀 테스트·빌드·서명·문서까지 마쳤습니다. 새 권한 없음(9개 유지), 기존 키 v3-only, `AIHub`·`AutoScreenTranslate`·`PadLink` 미접촉.

### ① 텍스트 입력 초안 보존 확장 — 패키지명·앱 검색 (`textDrafts`, `Vrr.encodeTextDrafts`/`decodeTextDrafts`)

- **패키지명 입력 칸(`smoothAppPkg`)·앱 검색 칸(`appQuery`):** 입력 중인 글자와 패키지명 인라인 오류를 `textDrafts` SharedPreferences(`app_pkg`·`app_query`)에 초안으로 보존합니다. `build()`(테마·언어 전환 등), `onPause`, `onSaveInstanceState`, `onCreate`(프로세스 재시작) 때 그대로 복원합니다.
- 값은 `Vrr.textDraftClean`으로 정리합니다: 제어 문자·FORMAT 문자(양방향 재정의·제로폭)·외톨이 서로게이트 제거, 앞뒤 공백 제거, `TEXT_DRAFT_MAX` 128 코드 포인트 상한(서로게이트 쌍 유지). `encodeTextDrafts`는 id `[a-z_]{1,16}`·최대 4건, `decodeTextDrafts`는 1 KiB 상한·중복 id는 먼저 값 유지·깨진 줄 무시(절대 던지지 않음).
- 패키지를 `[적용]`으로 정말 저장했을 때만(`usedTyped && got.ok`) 그 초안과 칸 글자를 지우고, 검색 초기화 버튼을 누르면 검색 초안을 지웁니다. 초안은 절대 스스로 적용되지 않습니다.

### ② 설정 읽기 출처 진단 한 줄 + 최대 5키 일괄 읽기 (`Vrr.ReadCounts`·`ColorOs.readSettings`·`OP_SETTINGS_GET_BATCH`)

- **읽기 출처 누적 카운터:** `ColorOs.readSetting`/`readSettings`가 앱 `ContentResolver`로 읽었는지(`READ_SRC_APP`), 메인 스레드·도우미 없음으로 시도하지 못했는지(`READ_SRC_SKIPPED`), off-main + 살아 있는 도우미에서 adb 셸 `settings get` 대체로 성공/실패했는지(`READ_SRC_SHELL_OK`/`SHELL_FAIL`)를 `Vrr.ReadCounts`에 셉니다.
- **진단 요약 한 줄:** `ColorOs.diagnoseLocked`의 "SmoothOS 진단 요약"에 `- 설정 읽기 출처(이번 실행 누적): 앱 ContentResolver N회 · adb 셸 settings get 대체 성공 N회 · 실패 N회 · 미확인(미시도) N회` 한 줄을 추가하고, 통합 보고서(`Vrr.stateReport`)에도 같은 줄(`s_report_setting_reads`, 6개 언어)을 싣습니다(`StatusIn.reads`).
- **일괄 읽기:** 적용·복원·되돌리기·Doctor·진단·백업 내보내기·설정 칸 갱신의 여러 키 읽기를 `ColorOs.readSettings(Context, String...)`로 묶었습니다. 앱이 모든 키를 읽으면 프로세스 없이 끝나고, 못 읽은 키(최대 5개)만 브로커의 새 연산 `OP_SETTINGS_GET_BATCH = 13`으로 **한 번의 호출**에 읽습니다.
- 브로커는 `Vrr.settingsGetBatchKeys`로 검증한 고정 키(중복·모르는 키·5개 초과·공백·셸 문장부호 거부)만 `/system/bin/settings get <ns> <key>` argv로 순서대로 실행해 `key=value`(각 출력은 한 줄·200자 상한으로 평탄화)로 돌려줍니다. 앱은 `Vrr.parseSettingBatch`로 읽고 `Vrr.resolveSettingRead`로 허용 값·`null`만 인정합니다. 메인 스레드에서는 시도하지 않으며, 새 권한은 없습니다(권한 9개 유지).

### ③ 다운로드 URL `hasSafePath`·`downloadRedirect`·`Redirects.follow` 로컬 서버 테스트 (`Vrr.downloadUrl`·`downloadRedirect`, `Redirects`, `RedirectTest`)

- **`Vrr.downloadUrl`:** 경로에도 `hasSafePath`를 적용합니다 — 점 세그먼트(`.`·`..`), `%2e%2e` 같은 퍼센트 인코딩, `[A-Za-z0-9-_.~/]` 밖 문자, 빈 경로를 거부합니다. GitHub 릴리스 리다이렉트(`release-assets.githubusercontent.com/...?sp=...`)의 서명 쿼리는 그대로 허용합니다. 길이 상한은 `DOWNLOAD_URL_MAX = 2048`로 늘렸습니다(아래 ⑥ 감사 수정 — 실제 서명 리다이렉트는 약 950자).
- **`Vrr.downloadRedirect`:** 리다이렉트 `Location`을 현재 URL 기준으로 해석한 뒤 `downloadUrl`로 다시 검증합니다(앞뒤 공백·다른 호스트·프로토콜 상대 탈출·경로 탈출 거부).
- **`Redirects.follow`:** 업데이트 리다이렉트 루프를 순수 Java로 분리했습니다(첫 주소 포함 전 홉 검증, `MAX_REDIRECT_HOPS=5`, 상대 `Location` 해석, 실패 시 연결 해제). `Update.follow`(업데이트 확인 API·APK 다운로드·`fetchSha`·`Packs.fetch`)가 같은 루프를 씁니다.
- **`app/test/RedirectTest.java`(34검사):** 로컬 가짜 HTTP 서버로 ① 실제 `Vrr.downloadUrl`·`isAllowedCheckUrl` 규칙이 로컬 서버에 **연결 전에** 거부(서버가 받은 요청 0건, 거부 문구 `download-url`/`check-url`), ② 상대·루트 상대·절대 `Location` 4회 리다이렉트 후 200, ③ 5회 요청 후 6번째 홉은 요청하지 않고 `redirect-loop`, ④ `Location` 없음·내부 공백 `Location` 거부, ⑤ 점 세그먼트 탈출·다른 호스트·프로토콜 상대 다른 호스트 거부(탈출 대상 미요청), ⑥ 최종 404 반환, ⑦ `maxHops 1` 동작을 고정했습니다.

### ④ 감사 수정 (참고 스킬 5종)

1. **프로세스 재시작 때 앱 검색 초안 유실** — `MainActivity.captureTextDrafts()`가 `onCreate → build()` 시점(검색 칸이 아직 없음)에 빈 `appQuery`로 `textDrafts`의 `app_query`를 덮어 지우던 버그 → 화면이 아직 만들어지지 않았으면(`smoothAppPkg == null && smoothAppSearch == null`) 초안을 건드리지 않도록 수정.
2. **초안 중복 id 덮어쓰기** — `Vrr.decodeTextDrafts`가 같은 id 줄을 뒤 값으로 덮어쓰던 문제 → 먼저 나온 값 유지(`parseSettingBatch`와 같은 규칙).
3. **API 31 호환** — `Vrr.textDraftClean`이 `StringBuilder.codePointBefore`/`substring`을 호출해 `api_check`에서 "Android API table에 없는 메서드" 2건이 검출됨 → `String`으로 바꾼 뒤 호출하도록 수정(`api_check ok`).
4. **앞쪽 비분리 공백(NBSP) 정리 누락** — `textDraftClean`의 앞쪽 공백 판정이 `isWhitespace`만 봐서 앞쪽 NBSP가 남던 문제 → `isSpaceChar` 포함으로 통일(뒤쪽 정리와 같은 규칙).
5. **`snapSetting` 중복 래퍼 정리** — `recordHistoryLocked`를 일괄 읽기로 바꾸며 쓰지 않게 된 `snapSetting` 제거(`삭제 > 추가`).
6. **실제 GitHub 릴리스 리다이렉트 URL이 500자 상한에 거부되던 버그** — v0.3.9부터 `Vrr.downloadUrl`이 URL 길이 500자를 넘으면 거부했는데, 실제 GitHub 릴리스 자산 302 `Location`(`release-assets.githubusercontent.com/...` 서명 쿼리 포함)은 **약 946자**입니다. 라이브 프로브에서 `downloadRedirect(apkUrl, 실제 Location)`이 `null`을 돌려주며 드러났습니다(v0.4.1까지 실제 기기에서 APK·엔진 다운로드 리다이렉트가 늘 `redirect`로 실패하던 경로). → `Vrr.DOWNLOAD_URL_MAX = 2048`로 늘리고 `downloadUrl`·`downloadRedirect`가 이를 쓰도록 수정, 실제 길이(약 950자) 서명 URL 통과와 2048자 초과 거부를 `VrrTest v042`로 고정했습니다.

### ⑤ 동향 (2026-12-29 16시경 재확인 — 변동 없음)

- 상류 qoqoqi `2eb63c9`·PR #68(updated 2026-12-28 07:37:48Z·댓글 0)·PR #66 열림 유지, tryptz v1.1.6+GPL-3.0·PR #53 유지, LTPO-X-COS v1.0.5·OShin v17.1.3955·ColorX v1.1·Macyear·dsk66625·Kangmori v1.3.2·OneOS `9c8fb94`·SmoothNya v2.1.0 변동 없음 → 문서 동향 변경 없음.

### ⑥ 테스트·검증

- `bash tools/test.sh` 전체 통과: `VrrTest` **20,005검사**(v0.4.1 19,779 → `v042()` 226검사 추가), **`RedirectTest` 34검사**(신규), `PacksFsTest` 193검사, `api_check` ok — minSdk 31 초과 0개(12,030참조 · 129클래스), 6개 언어 460문장 OK.
- 서명: 기존 키 v3-only(`ecbb201c…9cd2`), 권한 9개 그대로, versionCode 42 / versionName 0.4.2.

## 0.4.1 (2026-12-29)

`v0.4.0` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 41). **적용 이력 비우기·통합 보고서 최근 적용 5건**, **되돌리기 직전 값의 adb 셸 `settings get` 대체 읽기**, **텍스트 칸 공통 인라인 오류와 `PairActivity` 코드·포트 초안 보존**, **업데이트 확인 API 수동 5홉 리다이렉트·`isAllowedCheckUrl` 경로 검증**을 담았습니다. 새 권한 없음(9개 유지), 기존 서명키(v3-only) 그대로.

### ① 적용 이력 관리 — `[이력 비우기]` · 통합 보고서 요약 (`ColorOs.clearSettingLog`, `Vrr.REPORT_SETLOG_MAX`)

- **`[이력 비우기]` 버튼(설정 접이식, 6개 언어):** 최근 적용 이력 카드에 이력 개수를 표시하는 버튼(`2건 비우기`)을 추가했습니다. 누르면 개수를 밝히는 불투명 확인 창(`적용 이력을 비울까요?` — `N건의 적용 이력을 지웁니다. 저장된 원래값·적용한 설정값·앱 프리셋·120Hz 투표·점검 이력은 그대로 둡니다.`)을 거쳐 `settingLog`만 지웁니다(`ColorOs.clearSettingLog`). 이력이 없으면 버튼을 숨기고, 다른 작업 중에는 비활성화합니다.
- **통합 진단 보고서에 최근 적용 이력 5건:** `Vrr.stateReport`가 `최근 적용 이력 (최대 5건)` 제목 아래 최신 5건을 설정 접이식과 같은 `settingChangesText` 줄(시각·적용/복원/되돌리기·키·적용 값·직전 값·실패 이유)로 그대로 싣습니다. 이력이 없으면 `아직 적용 이력이 없습니다.`를 적습니다. `MainActivity.reportInputs`가 `ColorOs.settingLog`를 넘깁니다. 값·결과만 정직하게 적고 추측한 결과는 넣지 않습니다.
- **동시성:** 이력의 읽기-수정-쓰기(`noteSettingChange`)와 비우기(`clearSettingLog`)가 한 락(`SETLOG_LOCK`)을 쓰도록 했습니다.

### ② `readSetting` ↔ adb 셸 `settings get` 대체 읽기 (`Vrr.resolveSettingRead`, `ColorOs.readSetting`)

- 앱의 `ContentResolver` 읽기가 막히거나 실패해 `?`가 된 경우, **메인 스레드가 아니고 보간 도우미가 살아 있을 때** `Broker`의 `settings get <ns> <key>`(기존 `OP_SETTINGS_GET`, 허용 키·argv 검증 그대로)로 대신 읽습니다. 새 권한 없음(권한 9개 유지).
- `Vrr.resolveSettingRead(key, appRead, shellOut)`(순수 함수): 앱이 실제 값을 읽었으면(값 또는 `null`) 그 값을 절대 덮지 않고, `?`일 때만 셸 출력을 인정합니다 — 앞뒤 공백만 정리, 32자 초과·여러 값·오류 문구·그 키 허용 범위 밖 값은 `?`(모름)로 남김. `null`은 키가 허용된 경우에만 `null`(설정 없음)로 인정.
- 메인 스레드(`Looper.myLooper() == Looper.getMainLooper()`)나 브로커가 없으면 시도하지 않아 화면 구성(`build`)이 프로세스 실행을 기다리지 않습니다.

### ③ 텍스트 칸 공통 인라인 오류 · `PairActivity` 초안 보존 (`Ui.inlineError`, `Vrr.packageProblem`·`serialProblem`, `pairDrafts`)

- **공통 인라인 안내 줄(`Ui.inlineError`):** 숫자 칸의 오류 줄과 같은 모양(13sp bold, polite 라이브 리전, 메시지가 있을 때만 표시, 같은 글자는 다시 넣지 않음)을 텍스트 칸에도 씁니다.
  - **패키지명(`smoothAppPkg`):** 입력 중 바로 검증해 잘못된 패키지명은 `패키지명이 올바르지 않습니다 (예: com.example.game): <입력값(128자 클립)>`을 인라인으로 보여 주고 `[적용]`을 막습니다(`Vrr.packageProblem`, 빈 칸은 선택 항목이라 오류 없음).
  - **기기 시리얼(`smoothCmdSerial`):** 기존 오류 줄을 공통 줄로 옮기고 `Vrr.serialProblem`(빈 칸·공백만 있으면 오류 없음, `cleanSerial` 불가 값이면 `s_cmd_serial_bad`)으로 판단합니다. `MainActivity.blankSerial`을 `Vrr.blank`로 합쳤습니다.
  - **앱 검색(`smoothAppSearch`):** 결과 없음 안내를 검색 칸 바로 아래 공통 인라인 줄로 옮겼습니다(필터 칩·정렬 칩 위).
- **`PairActivity` 코드·포트 초안 보존:** 6자리 코드(`pair_code`)·포트(`pair_port`)의 미사용 입력 글자와 인라인 범위 오류를 `pairDrafts` SharedPreferences에 `NumberField.encodeDrafts`/`decodeDrafts`(같은 id 규칙 `[a-z_]{1,16}`·8건·512자 상한)로 보관해, `onPause`·`onSaveInstanceState`·화면 재생성·프로세스 종료 뒤에도 그대로 돌아옵니다(`Ui.NumberControl.restoreDraft`). 초안은 표시만 되고 스스로 등록되지 않습니다. `[등록]`을 누르면 사용한 코드 초안만 지우고, 등록이 끝나면 둘 다 지웁니다.

### ④ 교차 패치 점검 · 감사 수정

- **업데이트 확인 API 리다이렉트 강화 (`Vrr.isAllowedCheckUrl`·`hasSafePath`·`checkRedirect`·`MAX_REDIRECT_HOPS`, `Update.followCheck`) — PadFont v1.3.0·PadCTS v1.3.0 교차 패치:**
  - 옛 `Update.follow`는 첫 주소를 검사하지 않았고, 리다이렉트 대상을 다운로드 허용 호스트(`github.com`·`*.githubusercontent.com` 등)로만 확인했으며, 상대 `Location`은 해석하지 않고 거부했습니다. 이제 릴리스 API 확인(`fetch`)은 `followCheck`를 써서 **첫 주소와 모든 홉**을 `isAllowedCheckUrl`로 검증합니다: `https` + `api.github.com` + `/repos/WaraGe/SmoothOS/` 경로만, 점(`.`/`..`) 세그먼트·쿼리·프래그먼트·제어/형식 문자·비기본 포트·`user@host`·300자 초과 거부. `checkRedirect`는 현재 URL 기준으로 상대 `Location`을 해석한 뒤 같은 규칙으로 다시 검증합니다. 홉 상한은 `MAX_REDIRECT_HOPS = 5`(요청 5회)로 명시했고, 다운로드(`follow`)도 첫 주소를 검증하고 상대 `Location`을 해석한 뒤 `downloadUrl` 허용목록으로 확인합니다.
  - **`Glass.crossedBoundary` 같은 칸 안 드래그 45ms 햅틱 오작동 점검:** PadFont v1.3.0이 고친 "같은 탭 칸 안 이동(1.1→1.9)에서도 경계 햅틱이 울리던" 문제의 원인인 경계 통과 햅틱(`crossedBoundary` + 45ms 스로틀)은 SmoothOS `LiquidGlassTabBar`에 **없습니다** — 드래그 중 햅틱 호출 경로가 없고, 잡기(`grab(true)` 1회)와 선택이 실제로 바뀔 때(`select`, `changed`)만 울립니다. 해당 없음 확인, 코드 변경 없음.
- **수정한 버그:**
  1. **API 확인 리다이렉트 허용 범위 과다** (`Update.follow`/`fetch`): 위 ④. 테스트 `VrrTest v041`(`isAllowedCheckUrl` 30여 변형·`checkRedirect` 20여 변형·`hasSafePath`).
  2. **`settingLog` 읽기-수정-쓰기 경합** (`ColorOs.noteSettingChange` ↔ 새 `clearSettingLog`): 락이 없어 비우기와 기록이 겹치면 방금 남긴 항목이 사라질 수 있었음 → `SETLOG_LOCK` 하나로 묶음.
  3. **페어링 코드·포트 초안 유실** (`PairActivity`): 화면 재생성(회전·분할 화면·프로세스 종료) 때 입력 중인 코드·포트가 사라지던 문제 → `pairDrafts` 초안 보존.
  4. **`readSetting` 대체 읽기 부재** (v0.4.0 한계): ContentResolver가 막혀 `?`가 되면 되돌리기 직전 값이 "모름"으로 남던 경로 → adb 셸 `settings get` 폴백 + 허용 값만 인정(`Vrr.resolveSettingRead`).
  5. **시리얼 오류 줄 접근성·규칙 분리** (`MainActivity.applyCmdSerial`): 옛 오류 줄은 `Ui.note`여서 polite 라이브 리전이 없어 TalkBack이 새 오류를 읽지 않았고, 공백 판정(`blankSerial`)이 `Vrr`와 따로 있었음 → 공통 인라인 줄(`Ui.inlineError`, 라이브 리전)과 `Vrr.blank`·`Vrr.serialProblem` 한 곳으로 통일.
- **참고 스킬 5종(`reference-skills/README.md`) 점검:** ① ponytail — 읽기 폴백·체크 URL·텍스트 검증 규칙을 `Vrr`의 순수 함수 한 곳에 두고 `ColorOs`·`Update`·`MainActivity`는 얇게 호출, 중복 `blankSerial` 삭제. ② security-audit-skill — 자동 리다이렉트 지점(첫 주소·상대 Location·홉 수·호스트/경로/문자/포트/userinfo)을 독립 재검증하고 `VrrTest`로 고정. ③ impeccable — 단색 `#FFFFFF`/`#000000`·중첩 박스 없음 유지, 공통 인라인 줄 13sp bold·8dp 그리드. ④ taste-skill — 상태·메시지를 바꾸는 컨트롤 옆에(이력 줄 옆에 `[이력 비우기]`, 오류는 해당 입력 칸 바로 아래) 배치. ⑤ ECC — plan → test → implement → review → verify 순환, 수정마다 회귀 검사 추가.
- **해외 동향(공개 자료 관찰, 2026-12-29 16:0x KST 재확인):** 변동 없음 — 상류 qoqoqi `2eb63c9`(2026-12-27), PR #68(2026-12-28 갱신)·PR #66(2026-12-25) 열림·댓글 0, PR #54 병합 유지; tryptz/Force165hz-Oneplus-15-NoRoot v1.1.6 + GPL-3.0·PR #53(2026-12-29 04:25 UTC)은 v0.4.0에서 기록한 그대로; LTPO-X-COS v1.0.5(저장소 2026-12-28 13:30 UTC, #42·#43), OShin v17.1.3955, ColorX v1.1, Macyear, dsk66625, Kangmori v1.3.2, OneOS `9c8fb94`(2026-12-22), SmoothNya v2.1.0 모두 변동 없음. 문서 변경 없음(qoqoqi PR #68 updated_at 2026-12-28 07:37:48Z·댓글 0 그대로 재확인).

### ⑤ 버전·문서·테스트

- `Vrr.VERSION_CODE = 41`, `Update.VERSION = "0.4.1"`, `AndroidManifest.xml` versionCode 41 / versionName 0.4.1, `tools/test.sh` 기대값 41(오류 문구의 낡은 `expected 38`도 41로 정정).
- `bash tools/test.sh` 전체 통과: `VrrTest` **19,779검사**(v0.4.0 19,474 → `v041()`·6개 언어 새 행 포함 305검사 추가), `PacksFsTest` **193검사**, `api_check` minSdk 31 초과 0개, 6개 언어 460문장 OK.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.4.1 블록, 6개 언어 새 소식(`s_whats_new_*`)·출처 텍스트(`s_credit_text`) 갱신. 용량 표기는 `KB`/`MB`/`GB`/`TB`만. 권한 9개 그대로(새 권한 없음), 기존 서명키 v3-only.

## 0.4.0 (2026-12-29)

`v0.3.9` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 40). **주사율 설정 적용 이력·원탭 되돌리기(Undo)**, **절전 상태 `dumpsys power` 대체 읽기 폴백**, **패널 최대 감지(144/165Hz) 프리셋 칩**, **숫자 칸 입력 초안(`Draft`) 보존(PadCTS v1.3.0 교차 패치)** — 감사·테스트·서명·릴리스.

### ① `settings put` 적용 이력 · 원탭 되돌리기(Undo) (`Vrr.SettingChange`, `ColorOs.settingLog`·`undoLastSettings`)

- **이력:** 주사율 설정을 쓸 때마다(적용·원상복구·되돌리기) **적용한 값·직전 값(쓰기 직전 기기의 `readSetting` 값)·시각·결과(성공/실패 + 실패 이유)** 를 `Vrr.SettingChange`로 남깁니다. 한 번의 [설정 적용]/[원상복구]/[되돌리기] 누름은 같은 `at`(시각)을 공유하는 **한 묶음**이고, `settingLog` SharedPreferences에 JSON(`schema 1`, 최대 `SETTING_LOG_MAX=16`건, `SETTING_LOG_BYTES=8 KB`)으로 저장합니다. 직전 값이 `null`이면 "원래 설정이 없던 항목", 읽기 실패(`?`)면 `""`(모름 → 되돌릴 수 없음)입니다.
- **원탭 되돌리기:** `Vrr.undoIndices(log)`가 **마지막으로 성공한 묶음**(같은 `at`) 가운데 되돌릴 수 있는 항목(`ok && validStoredValue(previous)`)의 인덱스를 고릅니다. 실패한 쓰기는 아무것도 바꾸지 않았으니 건너뛰고, 되돌릴 항목이 없는 묶음은 통째로 건너뛰어 그 앞 묶음을 봅니다. `ColorOs.undoLastSettings(c)`가 각 항목의 직전 값을 `putSetting(restore=true)`로 씁니다 — 직전 값이 `null`이면 `settings delete`로 삭제(설정 해제), 아니면 값 복원. **되돌리기 자체도 `SET_OP_UNDO` 이력으로 남아 다시 되돌릴 수 있고**, 실패한 항목은 키와 이유를 결과 문구에 나열합니다(`s_setlog_undo_failed`). 새 권한 없음.
- **UI(설정 접이식, 6개 언어):** `최근 적용 이력 · 되돌리기` 제목 + 설명 + 이력 줄(최신순, 최대 16건: `12-29 16:02:11 · 적용 · peak_refresh_rate: 144 (이전 120)`, 실패는 `… · 실패 — 이유`) + `[최근 적용 되돌리기: peak_refresh_rate → 120 · …]` 버튼(되돌릴 것이 없으면 비활성, `Ui.say`로 접근성 이름 동기화). 1초 새로고침(`renderSetLog`)은 SharedPreferences만 읽습니다.
- **직접 정리한 규칙(`Vrr`):** `settingChange`(키·적용 값 allowlist 검증, 미상 직전 값 → `""`, 실패 이유 `clean`+`clip(120)`, 시각 `0..MAX_TIME_MS`), `appendSettingChange`(최대 16건, 오래된 것부터 버림), `exportSettingChanges`/`parseSettingChanges`(8 KB·16건 상한, 손상된 텍스트는 빈 목록, 알 수 없는 키·범위 밖 값·음수 시각·잘못된 타입의 항목은 버림, 음수/과대 시각 정규화, 내보내기 고정점), `undoTarget`·`undoIndices`·`undoSummary`, `settingOpText`·`settingChangeLine`·`settingChangesText`.

### ② 절전 상태 대체 읽기 폴백 (`Vrr.parseDumpsysPower`, `Broker.readPowerSave`)

- `Broker.readPowerSave()`가 `settings get global low_power`를 먼저 읽고, 그 출력이 **미상(`null`·빈 값·0/1 아님)일 때만** `dumpsys power`를 읽어 `PowerManagerService`의 `mLowPowerModeEnabled=true/false`(또는 `=1/=0`, `:` 구분자)를 `Vrr.parseDumpsysPower`로 해석합니다. 둘 다 미상이면 이전 상태 유지(절대 멈추지 않음). 처음 256 KiB만 검사하고, 줄 시작의 그 키만 인정하며, `true/false/1/0` 다음에 영숫자·밑줄이 붙으면(`truely`) 거부합니다.
- **작은 버그 수정:** `asks` 실행기가 예약을 거부하면 `powerPending`만 풀고 `powerSaveAt`이 20초 캐시로 남아 다음 재시도가 20초 뒤로 밀리던 경로 → `powerSaveAt = 0`으로 다음 틱에 바로 재시도합니다.

### ③ 패널 최대 감지(144/165Hz) 프리셋 칩 · `NumberField.Draft` 입력 초안 보존 (PadCTS v1.3.0 교차 패치)

- **프리셋 칩(`Vrr.ratePresets`·`ratePresetName`):** 주사율 설정 4칸의 프리셋 버튼이 `ColorOs.maxHz`(표시 장치가 보고한 최대 주사율)를 따릅니다 — 항상 `0`·`60`, 120 이상이면 `120`, 그리고 패널 최대값(`144`·`165`·`90`…). 120Hz 패널(OPD2515)은 `0·60·120`, 144Hz는 `0·60·120·144`, 165Hz는 `0·60·120·165`. 최대값 미상(0·NaN·음수·165 초과)은 기존 `0·60·120·165` 그대로. 엄격히 증가하고 2~4개, 0~165 안.
- **`NumberField.Draft`·`stateOf`:** 숫자 칸 입력이 아직 적용되지 않은 상태(빈 칸, 범위 밖, 또는 [설정 적용] 버튼으로만 쓰는 칸의 유효한 입력)를 `text`(숫자·`.`·`-`·공백만, 최대 12자) + `state`(EMPTY/VALID/INVALID/RANGE)로 표현. `draft`·`stateOf`로 분류하며 `Ui.NumberControl.validate`도 `stateOf` 한 곳을 씁니다. `encodeDrafts`/`decodeDrafts`는 `id + U+001F + text` 줄 형식(`[a-z_]{1,16}`, 최대 8건, 512자 상한, 잘못된 줄은 버림)으로 앱 SharedPreferences `numDrafts`에 저장합니다.
- **`Ui.NumberControl` 초안 가드:** 사용자가 글자를 입력하면 `pending` 초안을 잡고(값 변경 콜백이 있는 칸에서 유효한 값은 즉시 적용되므로 초안 아님), 스텝·프리셋으로 [설정 적용]식 칸을 바꾸면 그 값도 초안으로 남습니다. `restoreDraft(text)`는 **값 변경 콜백 없이** 글자와 (현재 언어로 다시 만든) 인라인 오류를 되살립니다. `setText`(기기에서 읽은 값)·`clearDraft`·`applyValue(…, false)`는 초안을 지웁니다.
- **`MainActivity`:** `captureNumDrafts()`가 각 칸의 초안을 `numDrafts`로 모아 저장하고(`build()` 시작, `onPause`, `onSaveInstanceState`), `onCreate`에서 `loadNumDrafts()` 후 `build()`가 새 칸에 `applyNumDraft`로 되돌려 놓습니다. [설정 적용]·[원상복구]·[되돌리기]·[값 읽기]·[고주사율 전략]이 **성공**하면(`act(work, onOk)`) 초안을 지웁니다. 테마·언어 전환, 회전(`onConfigurationChanged` → `build()`), 백그라운드 킬 뒤 재시작에도 입력 글자와 오류가 그대로 남습니다.
- **감사 수정:** ① `NumberField.stateWhole`/`parseDecimal`이 `-0`·`-0.0`을 유효로 통과시켜 `[설정 적용]`의 셸 allowlist(`Vrr.validSettingValue`, `-` 불허)와 어긋나던 문제 → `-0`을 INVALID로 분류(실제 음수는 RANGE 유지, `parseWhole("-0")`는 스텝용으로 0 유지). ② `Ui.NumberControl.applyValue`에 NaN이 들어오면 `Math.min/max`로 NaN이 그대로 남아 칸이 `0` 또는 빈 텍스트가 되던 경로 → NaN이면 최소값으로 대체. ③ `Ui.NumberControl`의 상태 분류 중복(validate·peekValid)을 `NumberField.stateOf` 한 곳으로 통합.

### ④ 해외 ColorOS 17 동향 · 참고 스킬 5종 감사

- **해외 동향(공개 자료 관찰 — 원리만 참고, 코드 미복사):**
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation): v0.3.9 이후 **새 커밋·릴리스·댓글 없음** — 최신 `2eb63c9`(2026-12-27), `engine-3`·`engine-ayn-5` 2026-12-28 07:21 UTC 유지, PR #68(2026-12-28 07:37 갱신, 댓글 0)·PR #66(댓글 0)·PR #54(닫힘, 댓글 0) 그대로.
  - [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot)('165 Armer'): **새 활동** — v1.1.6(2026-12-27 21:09 UTC): 프리셋(앱 그룹별 주사율 일괄 전환), **Hold 165 Hz**(정지 화면에서도 최고 주사율 유지, 배터리 더 사용), **165 Hz on motion**(움직일 때만 165 Hz, 실험적), Unarmed 필터·정렬, 새로 설치한 앱 즉시 표시(issues #36·#50). 2026-12-29 04:21 UTC GPL-3.0 라이선스 추가·PR #53 병합. 앱별 165 Hz 잠금 모드 선택은 **Usage access**, Hold는 **다른 앱 위에 표시** 권한이 필요 — 해외 165Hz 기기 보고로 OPD2515(120Hz 패널·비루팅)에 그대로 적용된다고 단정하지 않고 문서 근거로만 기록합니다.
  - [xizt159/LTPO-X-COS](https://github.com/xizt159/LTPO-X-COS)(저장소 2026-12-28 13:30 UTC)·[suqi8/OShin](https://github.com/suqi8/OShin)(v17.1.3955, 2026-12-27)·[salokrwhite/ColorX-120fps-165Hz](https://github.com/salokrwhite/ColorX-120fps-165Hz)·[Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)·[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)·[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)·[fahadalijaved/OneOS](https://github.com/fahadalijaved/OneOS)(`9c8fb94`, 2026-12-22) 변동 없음.
- **참고 스킬 5종(`reference-skills/README.md`) 점검:** ① ponytail — 초안·이력 규칙을 `NumberField`·`Vrr` 한 곳에 두고 `Ui.NumberControl`·`ColorOs`는 얇게, 상태 분류 중복을 `stateOf`로 통합. ② security-audit-skill — 이력 파싱을 셸 allowlist(`validStoredValue`)·키 allowlist(`knownKey`)와 같은 검증으로 강화, 초안 저장은 숫자·`.`·`-`·공백 12자·id `[a-z_]{1,16}`·8건으로 제한, `dumpsys power`는 읽기 전용. ③ impeccable — 기존 단색·아코디언·48dp 버튼(`Ui.button`)·8dp 간격 그대로, 새 중첩 박스 없음. ④ taste-skill — 상태·이력은 결과 옆에(`직전 값 · 결과 · 시각`), 되돌리기 버튼이 무엇을 되돌리는지 라벨에 함께 표시. ⑤ ECC — 실패한 경로(`-0`·NaN·executor 거부·깨진 이력)를 각각 회귀 검사로 고정.

### 버전·문서·테스트

- `Vrr.VERSION_CODE = 40`, `Update.VERSION = "0.4.0"`, `AndroidManifest.xml` versionCode 40 / versionName 0.4.0, `tools/test.sh` 기대값 40.
- `bash tools/test.sh` 전체 통과: `VrrTest` **19,474검사**(v0.3.9 19,038 → `v040()`·새 6개 언어 행 포함 436검사 추가), `PacksFsTest` **193검사**, `api_check` minSdk 31 초과 0개(11,609참조·122클래스), 6개 언어 460문장 OK.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.4.0 블록, 6개 언어 새 소식(`s_whats_new_*`)·출처 텍스트(`s_credit_text`) 갱신. 용량 표기는 `KB`/`MB`/`GB`/`TB`만. 권한 9개 그대로(새 권한 없음), 기존 서명키 v3-only.

### 정직한 한계

- **OPD2515 실기기 미검증:** 적용 이력·원탭 되돌리기(직전 값 복원·`null` 삭제·실패 이유 표시·되돌리기의 되돌리기), `dumpsys power`의 `mLowPowerModeEnabled` 줄 형식이 OPD2515에서 어떻게 나오는지(설정 읽기가 막힐 때 실제로 폴백이 쓰이는지), 패널 최대 감지 프리셋 칩, 숫자 초안 보존(onPause·재생성·언어 전환·프로세스 재시작·TalkBack)은 `VrrTest v040` JVM 검사·코드 점검·컴파일 기준입니다.
- 되돌리기는 직전 값을 `readSetting`(앱의 ContentResolver 읽기)으로 기기에 직접 읽어 기록하므로, 읽기가 막히는 기기에서는 해당 항목이 "모름"으로 이력에 남고 되돌릴 수 없습니다.
- `dumpsys power` 폴백도 OPD2515에서 실측하지 않았으며, 해외 모듈 관찰과 AOSP `PowerManagerService` 덤프 형식에 근거합니다.

### 다음 버전(v0.4.1) 후보

- ① 실기기 피드백 후속 + 이력 비우기 버튼·이력 내보내기(진단 보고서에 최근 적용 이력 요약 추가).
- ② `main` 스레드 밖 `readSetting` 일관성: `ColorOs.readSetting`이 앱 ContentResolver로 읽는 값과 adb 셸(`settings get`)이 다를 수 있는지 점검·대체 읽기.
- ③ 숫자 초안·텍스트 칸 검증 통일 확장: 앱 검색·패키지명·ADB 시리얼 등 텍스트 칸의 오류 안내 패턴 정리, PairActivity 초안 보존.

# 변경 내역

## 0.3.9 (2026-12-29)

`v0.3.8` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 39). **모든 숫자 입력 칸 통일(프리셋·[−]/[+] 1단위 스텝·숫자 탭 키패드 편집·범위 초과 인라인 오류)**, **안드로이드 절전 모드 중 자동 재투표 일시 중단·해제 시 자동 재개**, **교차 패치(업데이트 `html_url`·릴리스 노트 정제·탭 바 터치·확대 알약 클리핑·960dp 본문·`?` 도움말 라이브 리전)**를 담았습니다.

### ① 성욱님 지시 — 날짜·시간·숫자 입력 통일 + 범위 초과 명시 오류 (`NumberField`, `Ui.NumberControl`)

- **지시:** "paycal은 날짜랑 시간 눌릴때 선택 가능하서나 한칸씩 위아래로 선택 가능한 섹션 추가했지? 전부다 그 기능이 들어가야한다?", "눌려서 숫자편집도 가능하게해야해", "예를들면 13월이나 32일 이상눌리면 잘못됬다고 알려줘야하고."
- **전수 점검 결과 — SmoothOS의 숫자 입력 칸 전부:**
  - `peak_refresh_rate`(상한) · `min_refresh_rate`(하한) · `user_refresh_rate`(사용자 고정): 0~165 Hz, 소수 5자리까지(ColorOS가 쓰는 `120.00001` 포함), `−`/`+` 1 Hz 스텝, 프리셋 `0 · 60 · 120 · 165`.
  - `oplus_customize_screen_refresh_rate`: 0~7 정수, `−`/`+` 1 스텝, 프리셋 `0 · 1 · 2 · 3`(0 자동·1 90·2 60·3 120은 라벨에 6개 언어로 안내).
  - `재투표 쿨다운`(기존 선택 칩 10/20/60/120초 → 숫자 칸으로 전환): 5~600초, `−`/`+` 1초 스텝, 프리셋 `10 · 20 · 60 · 120`, 유효한 값이 되면 즉시 저장·브로커 전송(무효 텍스트는 저장하지 않음).
  - `페어링 6자리 코드`(PairActivity): 정확히 6자리(앞자리 0 유지, `000000~999999`), `−`/`+` 1 스텝, 키패드 직접 입력.
  - `페어링 포트`(PairActivity): 1~65535, `−`/`+` 1 스텝, 비우면 이 기기가 찾은 페어링 창 포트를 그대로 사용.
  - (숫자 입력 아님: 앱 검색·패키지명·ADB 시리얼·백업 폴더 텍스트 칸. 날짜/시간 입력 칸은 SmoothOS에 없음.)
- **`NumberField` (순수 Java, Android import 0, VrrTest 검사):** `stateWhole`/`stateDecimal`/`stateCode`가 빈 값(EMPTY)·잘못된 숫자(INVALID)·범위 밖(RANGE)·유효(VALID)를 분류합니다. `parseWhole`은 영숫자 외 문자·부호 없는 소수·7자리 이상·전각 숫자를 거부하고, `parseDecimal`은 지수 표기(`1e2`), 끝 점(`120.`), 소수 6자리 이상, 앞자리 0(`012`), 두 번째 점을 거부합니다. `stepFromText`/`stepDecimal`은 **상자 안의 숫자를 우선 기준으로** 삼아 범위 밖 숫자를 먼저 고칩니다(예: 166에서 `−` → 165). `formatDecimal`은 5자리에서 반올림해 꼬리 0을 지웁니다(`0.1+0.2` → `0.3`). `errorText`/`requiredText`가 6개 언어 문구 `"%1$s — 잘못된 값입니다 (허용 범위: %2$s~%3$s)"`·`"%1$s — 값을 입력하세요 (허용 범위: %2$s~%3$s)"`를 만듭니다.
- **`Ui.NumberControl`:** 라벨 + `[−]`(48dp) + 숫자 `EditText`(48dp, 가운데 정렬, 전체 선택, 숫자 키패드 — 포커스 차단 없음) + `[+]`(48dp) + 프리셋 버튼 줄(48dp, 8dp 간격) + 인라인 오류 줄(`ACCESSIBILITY_LIVE_REGION_POLITE`, 굵은 WARN 색). 입력이 바뀔 때마다 `validate`가 돌아 **범위 밖·빈 값·비숫자면 즉시 인라인 오류**를 띄우고, `[설정 적용]`·`[등록]`은 `checkForConfirm()`이 false면 토스트와 함께 **적용을 막습니다** — 조용히 클램프하지 않습니다. 1초 새로고침은 사용자가 편집 중인 칸(`hasFocus`)이나 오류가 보이는 칸을 덮어쓰지 않습니다.
- **`Vrr.validSettingValue`와의 일치:** 셸 인자 검증(`settings put` allowlist)과 `NumberField.validDecimal`/`validWhole`가 같은 경계(0~165·소수 5자리, 0~7)에서 일치함을 26종 × 4키 + oplus 10종 입력으로 대조 검사했습니다.

### ② 절전 중 자동 재투표 일시 중단·자동 재개 + 60Hz 상한 주의 노출 (`Vrr.shouldRevote` 14인자, `Vrr.parseLowPower`, `Broker.readPowerSave`, `Vrr.heroBadgeDescription`, Doctor 행 4)

- **정책:** 안드로이드 절전 모드(`PowerManager.isPowerSaveMode()`, 권한 없음)가 켜져 있으면 **자동 재투표만** 멈추고, 꺼지면 별도 재개 절차 없이 다음 유효 틱에서 스스로 다시 재투표합니다(결정이 상태가 없는 순수 함수라서). 수동 120Hz 투표는 언제든 그대로입니다.
- **브로커:** `Broker.readPowerSave()`가 `settings get global low_power`(PowerManager 뒤의 실제 설정, adb 셸로 읽기 가능)를 `asks` 스레드에서 20초 캐시로 읽습니다(한 번에 하나만, 실패·미상 출력은 마지막 상태 유지, 첫 실패는 꺼짐으로 간주 → 멈추지 않음). 앱도 `Link.send()`마다 `PowerManager.isPowerSaveMode()` 값을 `powerSaveHint`로 보냅니다. `Broker.maybeRevote()`가 `Vrr.shouldRevote(…, thermalPaused, saving)`에 넘기고, STATUS 번들에 `powerSave`를 싣습니다.
- **주의 노출(6개 언어):** 히어로 '절전 중' 배지의 접근성 설명(`Vrr.heroBadgeDescription`)에 "절전 중에는 시스템이 최고 주사율을 60Hz로 제한할 수 있고, 자동 재투표는 절전이 끝날 때까지 멈춥니다(수동 투표는 언제든 가능)."(`s_badge_powersave_caution`)를 덧붙이고, 120Hz Doctor 4번 행 세부 문장에 "절전 중 — 시스템 60Hz 상한 가능 · 자동 재투표 일시 중단"(`s_doc_r4_powersave`, `DoctorIn/Doctor.powerSave`, `ColorOs.refreshDoctor`)을 붙입니다(행 판정은 바꾸지 않음). `s_auto_revote_about`·`s_vote_note`에도 절전 중 중단 문장을 추가했습니다.

### ③ 교차 패치 (PadCTS v1.2.8·PadGuard v0.2.5·PadRemote v0.1.19·PayCal v0.4.4)

- **업데이트 `html_url` 검증 (`Vrr.releasePageUrl`):** `https://github.com/` + 이 저장소의 `/WaraGe/SmoothOS/releases/` 경로만 인정(대소문자 무시), 호스트가 정확히 `github.com`이고 포트·자격 증명·질의·프래그먼트·`@`·백슬래시·제어 문자가 없어야 합니다. `github.com.evil.test`·다른 저장소·`http` 등은 저장소 기본 릴리스 주소로 대체합니다.
- **다운로드 URL (`Vrr.downloadUrl`, Update가 위임):** 공백·제어 문자·백슬래시·끝점 호스트(`github.com.`)를 추가로 거부.
- **릴리스 노트 정제 (`Vrr.sanitizeReleaseNotes`):** ANSI/VT 이스케이프(CSI·OSC·2문자, 중첩도 고정점까지), C0/C1 제어 문자, 모든 Unicode FORMAT(양방향 제어·제로폭·BOM), 짝 없는 서로게이트를 제거하고 탭/유니코드 공백/CR을 공백으로 접어 공백·빈 줄을 정리, `max`에서 서로게이트 쌍을 자르지 않고 말줄임. 업데이트 대화상자에 들어가기 전에 저장 단계에서 정제합니다.
- **탭 바 터치 (`Glass.isTapWithin`, `LiquidGlassTabBar`):** 누른 뒤 바 밖에서 떼거나 터치 슬롭을 넘겨 움직였거나 다른 손가락이 먼저 떼면(`ACTION_POINTER_UP`) 탭이 아니므로 자식을 `CANCEL`시키고 탭을 선택하지 않습니다. NaN 좌표는 닫는 쪽으로 처리합니다. 드래그 중 `ACTION_POINTER_UP`은 드래그를 끝내고 현재 탭으로 정착합니다.
- **확대 알약 클리핑 (`Glass.scaleRectInside`, `LiquidGlassTabBar.dispatchDraw`):** 1.07× 확대를 캔버스 스케일 대신 알약 사각형을 중심 기준 확대 후 바 경계 `[0,0,w,h]` 안으로 자르는 방식으로 바꿔 첫/마지막 탭과 넓은 바에서도 알약이 바 밖으로 넘치지 않습니다. 반지름도 스케일에 맞춰 키웁니다.
- **`LiquidGlassDrawable.setAlpha()` 알파 배수 스케일:** SmoothOS에는 커스텀 `Drawable` 서브클래스가 없습니다(탭 바는 `FrameLayout` View를 직접 그리고, 뷰 알파는 프레임워크 레이어가 처리) → **해당 없음**.
- **가로모드 960dp 본문 정렬 (`Glass.readableWidthPx`):** 가로 태블릿(예: 1280dp)에서 레일 옆 본문을 960dp로 제한하고 가운데 정렬합니다(좁은 태블릿·폰은 그대로). 큰 글꼴은 기존처럼 1.25× 상한(`Ui.capped`)과 줄바꿈으로 잘림을 막습니다.
- **`?` 도움말 라이브 리전 (`Ui.dialogHelp`):** Glossary `?` 버튼이 여는 도움말 대화상자 본문을 `ACCESSIBILITY_LIVE_REGION_POLITE` + 포커스 가능하게 해 TalkBack이 열자마자 읽습니다.

### ④ 해외 ColorOS 17 동향 · 참고 스킬 5종 감사

- **해외 동향(공개 자료 관찰 — 원리만 참고, 코드 미복사):**
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation): v0.3.8 이후 **새 커밋·릴리스·댓글 없음** — 최신 `2eb63c9`(2026-12-27), `engine-3`·`engine-ayn-5` 2026-12-28 07:21 UTC 유지, PR #68(2026-12-28 07:37 갱신, 댓글 0)·PR #66(댓글 0).
  - [xizt159/LTPO-X-COS](https://github.com/xizt159/LTPO-X-COS)(저장소 2026-12-28 13:30 UTC, 변동 없음), [suqi8/OShin-Builds](https://github.com/suqi8/OShin-Builds)(2026-12-27 05:51 UTC, 변동 없음), [salokrwhite/ColorX-120fps-165Hz](https://github.com/salokrwhite/ColorX-120fps-165Hz)·[Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)·[dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)·[Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) 변동 없음. [fahadalijaved/OneOS](https://github.com/fahadalijaved/OneOS)는 저장소 메타데이터만 갱신, 새 커밋은 2026-12-22 `9c8fb94` 그대로이며 주사율 관련 새 변경 없음.
  - **반영:** 절전 중 자동 재투표 중단은 v0.3.8이 수집한 LTPO-X-COS v1.1.0 개발판 '절전 중 60Hz 상한'·OShin '省电高刷' 계열 관찰을 정책으로 옮긴 것입니다(OPD2515 미측정).
- **참고 스킬 5종(`reference-skills/README.md`) 점검:** ① ponytail — 숫자 규칙을 `NumberField` 한 곳, 스텝·검증 UI를 `Ui.NumberControl` 한 곳에 모으고 각 분기를 `VrrTest v039`로 고정. ② security-audit-skill — 원격 `html_url`·릴리스 노트·다운로드 URL 경계 강화, 절전 상태는 읽기만. ③ impeccable — 48dp 터치·8dp 간격·단색 팔레트·굵은 인라인 오류, 새 권한 0. ④ taste-skill — 프리셋·스텝·직접 입력을 한 컴포넌트로 통일, 중첩 상자 없음. ⑤ ECC — 경계 입력(음수·전각·지수·과다 소수·NaN·서로게이트) 표 중심 검사 추가.

### 버전·문서·테스트

- `Vrr.VERSION_CODE = 39`, `Update.VERSION = "0.3.9"`, `AndroidManifest.xml` versionCode 39 / versionName 0.3.9, `tools/test.sh` 기대값 39.
- `bash tools/test.sh` 전체 통과: `VrrTest` v0.3.9 추가 전 18,645 → **`v039()` 393검사 추가(총 19,038검사)**, `PacksFsTest` **193검사** 유지, `api_check` minSdk 31 초과 0개(11,350참조·120클래스), 6개 언어 검사 OK.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.3.9 블록, 6개 언어 새 소식·출처 텍스트 갱신. 용량 표기는 `KB`/`MB`/`GB`만. 권한 9개 그대로(새 권한 없음), 기존 서명키 v3-only, `.github/workflows` 추가 없음.

### 정직한 한계

- **OPD2515 실기기 미검증:** 숫자 입력 칸의 프리셋·스텝·키패드 편집·인라인 오류, 페어링 코드·포트 칸, 절전 중 자동 재투표 중단·재개(`settings get global low_power` 읽기가 OPD2515 adb 셸에서 허용되는지 포함), 배지 토크백 설명·Doctor 행 4, 교차 패치(탭 바 터치·알약 클리핑·960dp 본문·라이브 리전)는 `VrrTest v039` JVM 검사·코드 점검·컴파일 기준이며 실기기에서 직접 확인하지 않았습니다.
- 절전 중 60Hz 상한과 절전 중 자동 재투표 중단은 해외 모듈 관찰과 Android 표준 설정(`global low_power`)에 기반하며 OPD2515에서 실측하지 않았습니다.
- `LiquidGlassDrawable.setAlpha()` 알파 배수 스케일은 SmoothOS에 해당하는 Drawable 구현이 없어 적용 대상이 아닙니다.

### 다음 버전(v0.4.0) 후보

1. **실기기 피드백 후속(최우선):** OPD2515에서 v0.3.9 숫자 칸(프리셋·스텝·키보드/키패드 포커스·TalkBack·360dp/가로 배치)과 `settings get global low_power` 읽기 허용 여부, 절전 중/해제 시 재투표 동작, 120Hz Doctor 4번 행·히어로 배지 읽기를 직접 확인하고, 실패 시 대체 경로(`dumpsys power`의 `mLowPowerModeEnabled`)를 추가합니다.
2. **저장된 값 변경 알림·되돌리기:** 숫자 칸에서 적용한 `settings put` 값의 원래 값·적용 시각·결과를 이력에 남기고 [되돌리기] 한 번으로 직전 값(또는 `null`)으로 복원하는 흐름과, 실패한 `settings put`의 원인 표시.
3. **프리셋 확장·텍스트 입력 검증 통일:** 주사율 프리셋에 패널 지원 최대(예: 144/165Hz 감지 시) 자동 칩 추가와, ADB 시리얼·백업 폴더 같은 텍스트 칸에도 같은 인라인 오류 패턴 적용(현재 시리얼은 이미 인라인 오류, 폴더는 대화상자 확인).

## 0.3.8 (2026-12-29)

`v0.3.7` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 38). **재적용 필요 개수 계산 경량화(프리퍼런스 1회 순회·부팅 ID 캐시)**, **`Packs.Fs.delete` 결과 반환과 `engine.dll` 삭제 실패의 정직한 보고(`ENGINE_LEFTOVER`)**, **`custom(false)`·`take` 마무리의 id 지정 외부 엔진 제거**, **`Link.engine()` 업로드 실패 시 다음 연결 자동 재시도 안내(엔진 카드·진단)**, 해외 ColorOS 17 동향과 `reference-skills/README.md` 5종 심층 감사를 반영했습니다. 전체 반투명 크리스탈 유리 탭바(서리 블러 0% · 불투명 알약 0%)와 기존 기능은 그대로이며, **권한 9개 유지**·기존 서명키 v3-only·`.github/workflows` 추가 없음.

### ① 재적용 필요 개수 계산 경량화 + 부팅 ID 캐시 (`Vrr.presetsNeedReapply`, `ColorOs.bootId`)

- **1초 새로고침에서 `appRates` 맵을 새로 만들지 않음:** v0.3.7까지 `ColorOs.presetsNeedReapply`는 1초마다 `appRates(c)`로 정렬된 `TreeMap`을 새로 만들고 프리셋마다 `getString("appRateBoot." + pkg)`를 따로 읽었습니다. v0.3.8은 `Vrr.presetsNeedReapply(Map<String,?> all, String curBootKey)` 순수 함수가 `SharedPreferences.getAll()` 맵을 **한 번만** 순회해 `appRate.<pkg>`(정수 rateId, `validPreset`)와 `appRateBoot.<pkg>`(문자열)을 같은 맵에서 바로 찾습니다. 판정 규칙(`Vrr.presetReapplyNeeded`)은 v0.3.6과 같습니다 — 기록된 부팅 키가 없거나 문자열이 아니면 세지 않음.
- **부팅 ID 캐시:** `ColorOs.bootId()`가 `/proc/sys/kernel/random/boot_id`를 매초 읽던 것을, 유효한 값을 읽으면 프로세스가 사는 동안 캐시(`bootIdCache`)하도록 바꿨습니다(커널 부팅 ID는 프로세스 생존 중 바뀌지 않음). 읽기에 실패하면 캐시하지 않아 다음 호출에서 다시 시도합니다. `bootKeyNow`·`checkReboot`·`appRateResult`가 같은 캐시를 씁니다.

### ② `Packs.Fs.delete` 결과 반환 · `engine.dll` 삭제 실패의 정직한 보고 (`Packs`, `Vrr.ENGINE_LEFTOVER`, `Vrr.engineLeftover`)

- **실제 버그:** v0.3.7까지 `Fs.delete`는 결과가 없어 `Packs.drop`이 `engine.dll` 삭제 실패를 알 수 없었습니다. 삭제가 실패하면 깔끔하게 앱 내장 엔진으로 돌아간 것처럼 `clearState`로 상태를 비웠지만, 파일은 디스크에 남아 다음 `Packs.load`가 그 엔진을 다시 읽어 되살렸습니다.
- **`Fs.delete` → `boolean`:** 파일이 호출 뒤 실제로 없는지 돌려줍니다(`Disk`는 `File.delete() || !exists()`, `FakeFs`는 `failDeletes` 집합으로 특정 이름 삭제 실패 주입).
- **`ENGINE_LEFTOVER`(4):** `drop`이 `engine.dll`을 지우지 못했고 복원 이동도 파일을 대체하지 못했으면 새 상태 `ENGINE_LEFTOVER`와 `Packs.stateMessage`의 6개 언어 문구("engine.dll을 지우지 못해 … 다음 시작 때 다시 지웁니다")를 남깁니다. `Vrr.engineStateText`/`engineStateKo`와 새 키 `s_engine_state_leftover`(6개 언어)로 진단·보고서·엔진 카드에 표시됩니다.
- **다음 `load`의 삭제 재시도:** `Vrr.engineLeftover(kind, engineFile)`이 참이면(`ENGINE_LEFTOVER`, 또는 `ENGINE_ROLLBACK_FAILED`인데 `engine.dll`이 아직 있는 경우 = 삭제가 먼저 실패) `load`는 `engine.dll`을 **읽기 전에** 삭제를 다시 시도합니다. 실패하면 상태·문제를 유지하고 엔진 파일을 읽지 않고 돌아옵니다(떨어진 엔진이 되살아나지 않음). 성공하면 `ENGINE_LEFTOVER`는 비우고 내장 엔진으로, `ENGINE_ROLLBACK_FAILED`는 `engine-before.dll` 복구 경로로 이어집니다.
- **복원 실패 + 삭제 실패:** `drop`의 복원 이동도 실패하면 `ENGINE_ROLLBACK_FAILED` 상세에 "engine.dll을 지우지 못해 남아 있습니다"를 덧붙입니다. 복원 이동이 성공했다면(`REPLACE_EXISTING`) 삭제 실패와 무관하게 정상 상태입니다.
- **외부 엔진 제거를 id로 지정 (`Packs.dropForeign`):** v0.3.7의 `if (foreign()) drop(c, "")`는 검사와 삭제 사이에 새 공식 엔진이 설치되면 그 공식 엔진을 뺄 수 있었습니다. 이제 현재 외부 엔진의 `id`를 넘겨 `drop(c, expectedId, "")`로만 제거합니다(`customOff`와 `take` 마무리 공통).

### ③ `Link.engine()` 업로드 실패의 자동 재시도 상태 표시 (`Packs.noteUpload`·`uploadProblem`)

- `Link.engine()`이 `transact` 거부·`RemoteException`/런타임 오류·업로드 도중 보간 도우미 교체로 끝나면 `Packs.noteUpload(UPLOAD_REFUSED/UPLOAD_MOVED/UPLOAD_ERROR, 이유)`로 기록하고, 끝까지 올라가면 `UPLOAD_OK`로 지웁니다. 문구는 "… 다음 연결에서 자동으로 다시 시도합니다"(보간 도우미 교체는 "다음 연결에서 자동으로 다시 보냅니다")이며 사유는 160자로 정리합니다. 보간 도우미가 거부 사유를 보낸 경우는 기존대로 `Packs.problem`에 그대로 표시합니다.
- 표시 위치: 엔진 카드(`MainActivity.engine`), 진단 요약 `- 엔진 업로드:` 줄(`ColorOs.diagnoseLocked`), 통합 상태 보고서의 엔진 문제 줄(`MainActivity.reportInputs`), 피드백 보고서(`Starter.engineStateReport`).

### ④ 해외 ColorOS 17 동향 · `reference-skills/README.md` 5종 심층 감사

- **해외 동향(원리·관찰만 참고, 코드 미복사):**
  - [xizt159/LTPO-X-COS](https://github.com/xizt159/LTPO-X-COS) 개발판 `v1.1.0`(미출시) README(저장소 2026-12-28 갱신): **Battery Saver에서 선택적 60Hz 상한**, 프로필(Battery 90/90/120Hz·Balanced 120/120/165Hz·Performance 165Hz·Custom), 앱별 적응형 상한(시스템 유지/60/90/120/144/165Hz), 명시한 앱·표면 주사율은 기본 최대를 넘길 수 있으나 **열·생체·시스템 안전 제한은 그대로** 적용. 공개판은 아직 v1.0.5(12-23)이고 dev 1.1.0 베이스라인은 CPH2747(OxygenOS 16)·CPH2745(ColorOS 17)에서 시험했다고 기록합니다.
  - [suqi8/OShin](https://github.com/suqi8/OShin) `v17.1.3955`(2026-12-27, 빌드 목록 `OShin-Builds`도 같은 태그): ColorOS 17 적응·OriginOS 7 트랙에 더해 **'省电高刷'(절전 고주사율) 설정 통합**, 시스템 프레임워크의 '최고 주사율 잠금 해제·강제 덮어쓰기·전역 최대 고정'과 '오디오 재생 중 강제 하향 해제' 스위치.
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation): v0.3.7 이후 **새 커밋·릴리스·댓글 없음** — 최신 `2eb63c9`(2026-12-27), `engine-3`·`engine-ayn-5` 2026-12-28 07:21 UTC 유지, PR #68(2026-12-28 07:37 갱신, 경량 NPU 실험·기본 적용 보류)·PR #66 댓글 0개.
  - **반영:** 배터리 절약(절전) 중 시스템이 최고 주사율을 60Hz로 제한할 수 있다는 주의를 `s_vote_note` 6개 언어에 추가했습니다(LTPO-X-COS 개발판의 선택형 절전 60Hz 상한과 같은 계열, OPD2515 미측정). v0.3.6 히어로 '절전 중' 배지는 이미 실제 절전 상태만 표시합니다.
- **참고 스킬 5종 심층 감사(변경·저장소 전체):** ① `ponytail` — 재적용 개수 판정을 `Vrr.presetsNeedReapply` 순수 함수 한 곳에 두고, 삭제 결과는 `Fs` 경계 한 곳에서 돌려주며, 외부 엔진 제거는 `dropForeign` 한 곳으로 모음. 각 분기마다 `VrrTest`/`PacksFsTest` JVM 단언 추가. ② `security-audit-skill` — 엔진 파일 라이프사이클(삭제 실패→다음 load 재시도→복구/내장 전환, `custom(false)`·`take` 경합의 id 고정), 업로드 실패 사유 160자 정리·마스킹 경로 유지, 새 권한·전송 0. ③ `impeccable` — 새 UI 없음(기존 1dp 행·단색·48dp 터치·아코디언 유지, 그라데이션 0%). ④ `taste-skill` — 결과가 바뀌는 상태(삭제 실패·업로드 재시도)를 엔진 카드와 진단 첫 줄에 바로 표시. ⑤ `ECC` — plan → test → implement → verify: `VrrTest v038`·`PacksFsTest` 회귀 고정 후 릴리스.

### 버전·문서·테스트

- `Vrr.VERSION_CODE = 38`, `Update.VERSION = "0.3.8"`, `AndroidManifest.xml` versionCode 38 / versionName 0.3.8, `tools/test.sh` 기대값 38.
- `bash tools/test.sh` 전체 통과: `VrrTest` **18,597검사**(v0.3.7 18,519 → `v038()` 78검사 추가), `PacksFsTest` **193검사**(145 → 193), `api_check` minSdk 31 초과 0개, 6개 언어 검사 OK.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.3.8 블록, 6개 언어 새 소식·출처 텍스트 갱신. 용량 표기는 `KB`/`MB`/`GB`만. 권한 9개 그대로(새 권한 없음), 기존 서명키 v3-only, `.github/workflows` 추가 없음.

### 정직한 한계

- **OPD2515 실기기 미검증:** 재적용 개수 1회 순회·부팅 ID 캐시, `ENGINE_LEFTOVER` 삭제 재시도와 `dropForeign` id 지정 제거, `Link.engine()` 업로드 재시도 안내는 `VrrTest v038`·`PacksFsTest` JVM 검사·코드 점검·컴파일 기준이며 OPD2515에서 직접 확인하지 않았습니다. 실제 파일 삭제 실패는 정상 기기에서 드물어 `FakeFs.failDeletes`로만 재현했습니다.
- 절전 중 60Hz 상한 안내는 해외 모듈 관찰에 기반한 주의 문구이며 OPD2515에서 측정하지 않았습니다. 절전 중 자동 재투표 중지 자체는 이번 버전에서 구현하지 않았습니다(배터리 15% 미만·충전 중 판정은 기존 그대로).

### 다음 버전(v0.3.9) 개선 후보

1. **절전 중 자동 재투표 정책:** 앱이 읽는 `PowerManager.isPowerSaveMode()`(권한 없음, 20초 캐시)를 보간 도우미의 자동 재투표 게이트에 연결해 절전 중 자동 재투표를 쉬게 할지, 배터리 15% 미만 하한만 둘지 결정하고 `Vrr.shouldRevote` 14인자 순수 함수와 `Broker.maybeRevote` 재전송(앱이 꺼져 있을 때 절전 해제를 놓치지 않는지 포함)을 설계·테스트.
2. **실기기 피드백 후속:** OPD2515에서 v0.3.7~v0.3.8의 배지 원탭 재적용·아코디언 키 유지·전체 펼치기/접기, 엔진 카드의 업로드/남은 파일 안내, 360dp/태블릿·큰 글꼴·TalkBack 배치를 직접 확인하고 재적용 개수 계산을 프리퍼런스 변경 감지나 짧은 캐시로 더 줄일지 측정.
3. **`customOff` busy 대기 경로와 배터리 절약 상한 안내 UI:** `custom(false)`가 `take` 진행 중일 때 남은 정리를 `take` 마무리(`dropForeign`)에 맡기는 현재 구조를 문서화하고, 선택적으로 `customOff` 자체를 짧게 재시도하도록 정리. 절전 중 60Hz 상한 주의를 히어로 '절전 중' 배지의 접근성 설명이나 Doctor 행에 1줄로 노출할지 검토.

## 0.3.7 (2026-12-29)

`v0.3.6` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 37). 히어로의 **'재부팅 후 재적용 필요 N개' 배지 원탭 → 프리셋 다시 적용**, **아코디언 안정 키(화면+제목 해시+순번)와 페이지별 전체 펼치기/접기**, **`Packs.take`/`drop`까지 `FakeFs` JVM 회귀 테스트 확장(145검사)**, 해외 ColorOS 17 동향과 `reference-skills/README.md` 5종 심층 감사를 반영했습니다. 전체 반투명 크리스탈 유리 탭바(서리 블러 0% · 불투명 알약 0%)와 기존 기능은 그대로이며, **권한 9개 유지**·기존 서명키 v3-only·`.github/workflows` 추가 없음.

### ① '재부팅 후 재적용 필요 N개' 배지 원탭 → 프리셋 다시 적용 (`Ui.statusBadgeAction`, `MainActivity.reapplyFromBadge`)

- **48dp 터치 영역:** 재적용이 실제로 필요할 때(`ColorOs.presetsNeedReapply > 0`)만 상태 배지를 `clickable`·`focusable`로 바꾸고 최소 높이 48dp·리플·포커스 링을 입힙니다(`Ui.statusBadgeAction`, 태그로 마지막 상태를 기억해 1초 새로고침마다 리플을 다시 만들지 않음). 필요 없을 때는 다시 평범한 비클릭 필로 돌아갑니다.
- **정직한 확인·결과:** 전역 120Hz 투표가 켜져 있으면 먼저 확인 창(`s_preset_vote_q`·`s_app_vote_blocks`)을 띄우고, 시작 시트에 실제 대상 개수를 보여 주는 토스트(`s_badge_reapply_start`, 6개 언어), 끝나면 기존 결과 토스트(`s_preset_reapplied`: 성공·거부·확인 불가·실패)를 그대로 보여 줍니다. 저장 프리셋이 없거나 작업 중이면 각각 `s_preset_none`·`s_working`을 안내합니다.
- **접근성:** 재적용 가능할 때 `contentDescription`에 배지 문구와 동작 설명(`s_badge_reapply_action`: 두 번 탭하여 저장한 앱 프리셋을 다시 적용)을 함께 넣습니다. 다시 적용이 끝나 필요 개수가 0이 되면 배지가 사라집니다.

### ② 아코디언 안정 키 + 전체 펼치기/접기 (`Vrr.foldBase`/`foldKey`/`validFoldKey`, `Ui.fold`/`foldsBar`/`foldsAll`, `MainActivity`, `PairActivity`)

- **안정 키:** v0.3.6의 빌드 순번 키(`MainActivity:3`)를 **화면 + 안정 키 + 순번**으로 바꿨습니다. 26개 아코디언 모두 언어와 무관한 명시 키(`doc`·`details`·`backup`·`picture`·`trials`·`dll`·`checks`·`credits` 등)를 쓰고, 명시 키가 없으면 제목 FNV-1a 해시(`t` + 8 hex)를 씁니다. 같은 키가 두 번 나오면 순번(0, 1, …)으로 구분합니다. 항목을 추가하거나 숨겨도 다른 아코디언이 잘못 열리지 않습니다.
- **저장 형식:** `Ui.foldsRestore`는 새 형식(`Screen:base:0`, `Screen:t1a2b3c4d:12`)과 v0.3.6의 옛 형식(`Screen:3`)을 함께 검증합니다(옛 키는 일치하는 항목이 없어 안전하게 무시). 회전·다크모드/언어 전환·`onConfigurationChanged` 재구성·프로세스 재시작에서 펼침 상태가 유지됩니다.
- **전체 펼치기/전체 접기:** 각 페이지(홈·120Hz·화질·실험실·연결·앱 정보) 첫 아코디언 위에 48dp 높이의 '전체 펼치기'·'전체 접기' 반반 행(`Ui.foldsBar`)을 두었습니다. 누르면 그 페이지의 아코디언만 전부 열거나 닫습니다(`Ui.foldsAll` — 본문의 부모 체인으로 페이지를 판별). 새 문자열 `s_fold_all_open`·`s_fold_all_close` 6개 언어.

### ③ `Packs.take`/`drop`까지 `FakeFs` 회귀 테스트 확장 + 동시성 감사 (`Packs.java`, `PacksFsTest.java`)

- **실제 코드 경로 145검사:** 메모리 `FakeFs`에 특정 이동만 실패시키는 `failMoves`("from>to")를 추가하고, `Packs.take`·`drop`·`dropFailed`를 JVM에서 그대로 실행합니다.
  - `take`: 내장 엔진에서 공식 엔진 설치 → 더 새 엔진 설치 시 이전 엔진이 `engine-before.dll`로 이동, 고아 `engine-before.dll` 정리, 실패한 이동 뒤 되돌리기 복원 성공(이전 `engine.dll` 바이트 그대로), 이동·복원 모두 실패 시 `ENGINE_ROLLBACK_FAILED`·백업 보존·`engine-new.dll` 정리·브로커 재동기화, 번호 불일치·제공자 오류 시 `engine-new.dll` 잔존 정리, 새 서명의 직접 만든 엔진은 `Packs.asking`으로 먼저 묻고 `trust()`로 설치.
  - `drop`/`dropFailed`: 직전 엔진으로 복귀(남긴 엔진은 `engineLeft`, 멈춘 엔진은 `engineFailed`), 실패 사유 문구, 복원 실패 시 `ENGINE_ROLLBACK_FAILED`·`engine-before.dll` 보존 → 다음 `load`가 복구, 이전 엔진이 없을 때 고아 `engine-before.dll` 삭제, 다른 id의 늦은 보고 무시·일치하는 id만 제거, `busy` 중 `take`/`drop` 무시.
  - 테스트 전용 RSA 키·자체 서명 인증서만 사용(앱 서명 키와 무관).
- **심층 감사 수정(동시성):**
  - `Packs.load`가 `busy` 중에는 `engine-new.dll`을 지우지 않습니다. v0.3.6까지는 `Link.send()` 스레드의 `load()`가 진행 중인 `take()`의 임시 파일을 삭제해 이어지는 이동이 실패할 수 있었습니다.
  - `take`는 다운로드 중 직접 만든 엔진 허용이 꺼지면 설치 직전에 다시 확인하고(`custom()`), 남아 있던 외부 백업·사용 중인 외부 엔진을 `customOff` 규칙대로 정리합니다(`finally`에서 `busy=false` 뒤 확인).

### ④ 해외 ColorOS 17 동향 · `reference-skills/README.md` 5종 심층 감사

- **해외 동향(원리·관찰만 참고, 코드 미복사):**
  - [xizt159/LTPO-X-COS](https://github.com/xizt159/LTPO-X-COS)(ColorOS 16/17, OnePlus 15 검증): v1.0.5(2026-12-23) 이후 2026-12-28 커밋 #42·#43까지 "surface rate cap"·"unlock watchdog/boost" 수정. 설정의 '지원 앱'에서 앱별 적응형 상한(시스템/60/90/120/144/165Hz)·배터리 절약 시 60Hz 상한·기본 최대 60~165(지원 시 185)Hz를 다룹니다. 명시한 앱·표면 주사율은 기본 최대를 넘을 수 있고 **열·생체·시스템 안전 제한은 그대로**라는 설명이 우리의 `PRIORITY_MEMC`(70) 투표 < 고온(80)·AOD(121) 안내와 같은 원리입니다.
  - [salokrwhite/ColorX-120fps-165Hz](https://github.com/salokrwhite/ColorX-120fps-165Hz)(OnePlus 15 LSPosed, 2026-12-24): `OplusRefreshRatePolicyImpl#forceMaxRefreshRateSettings`·`adjustRefreshForDefaultMax`·`SettingsObserver#onRefreshRateSettingChange`·`OplusRefreshRateConfigs#getDefaultRateId`를 훅해 165Hz 선택을 전역에 적용합니다. ColorOS 17이 화이트리스트 밖 앱의 165Hz를 120Hz로 되돌리는 정책을 후킹으로 우회한다는 점이 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)의 `service call oplusscreenmode 4 i32 1 i32 7` 투표(우선순위 70, 고온 80·AOD 121 보존, 런타임 전용·재부팅 초기화, 배터리 5~10% 추가, 터치 후 약 2.5초에 60Hz로 내려감)와 같은 그림을 보여 줍니다.
  - [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) 세부(2026-12-24): OTI가 두 전략으로 동작한다는 설명 — **SW는 렌더 주사율만 낮추고(패널은 120Hz 유지), HW는 패널 모드를 60Hz로 바꿉니다.** 부팅 때 `touch_idle`·`touch_frame_change`를 둘 다 끄고(`post-fs-data` bind-mount), 떨어지기 전에 투표해도 이미 60Hz로 내려간 뒤에는 투표로 되돌릴 수 없다고 기록합니다. SmoothOS가 `touch_idle`·`hw_enable`·`sw_enable`·`touch_frame_change` 네 키를 모두 끄는 이유를 뒷받침합니다.
  - OShin v17.1.3955(2026-12-27 갱신): ColorOS 17 적응·OriginOS 7 트랙 추가. 시스템 프레임워크의 '최고 주사율 잠금 해제·고정'과 '오디오 재생 시 강제 하향 해제'를 제공합니다(v0.2.9에서 기록한 동영상 30/60Hz 잠금·고온 제한 안내와 같은 계열).
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation): v0.3.6 이후 새 커밋·릴리스·댓글 없음(최신 커밋 `2eb63c9` 2026-12-27, 엔진 3 `engine-3`·`engine-ayn-5` 2026-12-28 07:21 UTC 유지, PR #68·#66 댓글 0개).
- **참고 스킬 5종 심층 감사(변경·저장소 전체):** ① `ponytail` — 아코디언 키 계산을 `Vrr.foldBase`/`foldKey` 순수 함수 한 곳에 두고 Ui 26개 호출처가 공유, `Packs.load`의 busy 가드·`take` 재확인은 공유 경로에서 한 번만 수정, 각 분기마다 JVM 단언 추가. ② `security-audit-skill` — `Packs` 엔진 파일 라이프사이클(진행 중 take의 임시 파일·롤백・복구·`custom(false)` 경합)과 아코디언 저장 키 검증(문자·길이·형식 allowlist) 점검, 새 권한·전송 0. ③ `impeccable` — 전체 펼치기/접기 행은 상자 없이 48dp 평면 버튼 두 개, 상태 배지도 단색 반전 필 유지(그라데이션 0%, 중첩 박스 0). ④ `taste-skill` — 바꿀 수 있는 상태(재적용 필요)를 첫 화면에서 바로 누르게 하고, 버튼이 바꾸는 값(개수)을 토스트에 붙여 표시. ⑤ `ECC` — plan → test → implement → verify: `VrrTest v037`·`PacksFsTest` 회귀 고정 후 릴리스.

### 버전·문서·테스트

- `Vrr.VERSION_CODE = 37`, `Update.VERSION = "0.3.7"`, `AndroidManifest.xml` versionCode 37 / versionName 0.3.7, `tools/test.sh` 기대값 37.
- `bash tools/test.sh` 전체 통과: `VrrTest` **18,519검사**(v0.3.6 18,393 → `v037()` 126검사 추가), `PacksFsTest` **145검사**(62 → 145), `api_check` minSdk 31 초과 0개, 6개 언어 검사 OK.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.3.7 블록, 6개 언어 새 소식·출처 텍스트 갱신. 용량 표기는 `KB`/`MB`/`GB`만. 권한 9개 그대로(새 권한 없음), 기존 서명키 v3-only, `.github/workflows` 추가 없음.

### 정직한 한계

- **OPD2515 실기기 미검증:** 배지 원탭 재적용(48dp 터치·확인 창·시작/결과 토스트), 아코디언 안정 키와 페이지별 전체 펼치기/접기, `Packs.take`/`drop` FakeFs 확장·동시성 수정은 `VrrTest v037`·`PacksFsTest` JVM 검사·코드 점검·컴파일 기준이며 OPD2515에서 직접 확인하지 않았습니다. v0.3.6의 옛 순번 키로 저장된 펼침 상태는 새 키와 일치하지 않아 업데이트 후 한 번은 닫힌 상태로 시작합니다.
- 참고 스킬 5종은 외부 저장소 설치 없이 `reference-skills/README.md` 원칙만 적용했습니다.

### 다음 버전(v0.3.8) 개선 후보

1. **실기기 피드백 후속:** OPD2515에서 배지 원탭 재적용·전체 펼치기/접기·아코디언 키 유지와 360dp/태블릿·큰 글꼴·TalkBack 배치를 직접 확인하고, 재적용 필요 개수 계산이 1초마다 `appRates` 맵을 새로 만들지 않도록 프리퍼런스 1회 순회·부팅 ID 캐시로 다듬기.
2. **배터리·절전 상한과 LTPO-X-COS식 앱별 정책 참고:** 절전 중 자동 재투표를 멈추는 현재 동작에 더해, 절전 중 최고 주사율 상한을 안내할지 검토하고 `custom(false)` mid-take 경합의 남은 대기 경로(`customOff`가 busy일 때 재시도)를 정리.
3. **`Packs` 상태·업로드 마감:** `drop` 중 `engine.dll` 삭제 결과를 `Fs.delete`가 돌려주도록 해 실패를 정직하게 보고하고, `Link.engine()` 업로드 실패 시 다음 연결에서 자동 재시도 상태를 진단에 표시.

## 0.3.6 (2026-12-28)

`v0.3.5` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 36). 42sp 히어로 아래 **실제 상태만** 보여 주는 상태 배지(재부팅 후 재적용 필요 N개 · 발열 일시 중단 · 절전 중 · 배터리 15% 미만), **아코디언 펼침 상태 유지**(`Ui.foldsSave`/`foldsRestore`, `onSaveInstanceState`), **TalkBack·게임패드** 탭 선택 알림과 페이지 창 제목, **`Packs.Fs` 최소 파일 연산 인터페이스 + `FakeFs` JVM 승격 회귀 테스트(`PacksFsTest`)**, 해외 ColorOS 17 동향과 `reference-skills/README.md` 5종 심층 감사를 반영했습니다. 전체 반투명 크리스탈 유리 탭바(서리 블러 0% · 불투명 알약 0% · 1.5/1.25dp 스펙큘러 림 · 상단 렌즈 · 1.07× 확대 · 스프링 스냅 · 햅틱)와 기능 100% 보존, 권한 9개 그대로, `.github/workflows` 추가 없음.

### ① 히어로 상태 배지 — 지금 참인 상태만 (`Vrr.heroBadges`, `ColorOs.presetsNeedReapply` · `readBatteryInfo`, `MainActivity`, `Ui.statusBadge`)

- **배지 구성(가짜 초록불 금지):** 42sp 히어로와 1줄 요약 아래에 작은 반전 필 상태 배지(`Ui.statusBadge`, 굵은 13sp, 360dp에서 줄바꿈)를 추가하고, **실제로 지금 참인 상태만** ` · `로 이어 표시합니다. 참인 상태가 없으면 배지 자체를 숨깁니다(초록불·자리표시·추측 없음).
  - **재부팅 후 재적용 필요 N개:** ColorOS가 앱별 주사율 지정을 메모리에만 두어 재부팅 시 잃는 점을 이용해, 프리셋마다 마지막으로 적용한 부팅 키를 `appRateBoot.<pkg>`(SharedPreferences)에 기록합니다. `checkReboot`가 기록한 현재 `bootKey`와 **실제로 기록된 키가 다를 때만** 셉니다(`Vrr.presetReapplyNeeded`). 다시 적용(`reapplyPresets`, 요청이 받아들여졌거나 결과를 읽지 못한 패키지만) · 새 지정(`appRateResult`) · 끄기 · 전체/미설치 정리(`clearPresets`) · 백업 복원(`importConfig`) 때 키를 갱신하거나 지웁니다. 기록이 없는 옛 프리셋은 추측하지 않고 표시하지 않습니다.
  - **발열 일시 중단:** `과열 시 자동 재투표 일시 중단` 설정이 켜져 있고 실제로 일시 중단 상태일 때만(`ColorOs.thermalPausedNow` — 연결된 보간 도우미의 히스테리시스 상태, 미연결 시 40.0°C 기준).
  - **절전 중:** `PowerManager.isPowerSaveMode()`가 참일 때만(권한 없음).
  - **배터리 N% · 자동 재투표 중지:** 고정 배터리 브로드캐스트(`ACTION_BATTERY_CHANGED`, 권한 없음)로 읽은 잔량이 자동 재투표 하한 15% 미만이고 **충전 중이 아닐 때**만(`ColorOs.readBatteryInfo`, 20초 캐시, 읽기 실패는 -1로 두고 표시하지 않음).
- **6개 언어:** `s_badge_reapply`·`s_badge_thermal`·`s_badge_powersave`·`s_badge_low_battery` 추가, 새 소식(`s_whats_new_title`·`_1..3`)과 출처 텍스트 v0.3.6 이력 갱신.

### ② 아코디언 펼침 상태 유지 · TalkBack/게임패드 (`Ui.fold`, `MainActivity`, `LiquidGlassTabBar`, `PairActivity`)

- **펼침 상태 저장:** `Ui.fold`가 화면별 빌드 순서 키(`MainActivity:N` / `PairActivity:N`)로 펼침 상태를 기억하고, 화면 회전·다크모드/언어 전환·`onConfigurationChanged` 재구성·프로세스 재시작(`onSaveInstanceState` → `foldsSave`/`foldsRestore`, 키 형식 검증)에서도 펼쳐 둔 항목이 닫히지 않습니다. 접힌 항목의 본문은 `GONE`이라 포커스/톡백 순회에서 제외됩니다.
- **TalkBack·게임패드 보강:** 탭을 새로 선택하면 선택된 탭에 `TYPE_VIEW_SELECTED` 접근성 이벤트를 보내 "선택됨"을 알리고(`LiquidGlassTabBar.updateStates`), `go()`가 새 페이지의 접근성 창 제목(`setAccessibilityPaneTitle`)을 페이지 이름으로 바꿔 TalkBack이 어느 페이지로 왔는지 알려 줍니다. 히어로는 이미 접근성 제목(`setAccessibilityHeading`)이고, 아코디언 머리는 제목(`contentDescription`)과 펼침/접힘 상태 설명(`stateDescription`)을 유지합니다. 포커스 순서는 화면 순서(히어로 → 요약 → 배지 → 상태 → 핵심 CTA → 페이지 내용 → 탭)와 같습니다.

### ③ `Packs.Fs` 파일 연산 최소 인터페이스 + `FakeFs` 승격 테스트 (`Packs.java`, `PacksFsTest.java`, `tools/test.sh`)

- **최소 인터페이스:** `Packs.Fs`(`exists`·`read`·`write`·`delete`·`move`)를 추가하고, 실제 디스크 구현 `Packs.Disk`(기존 `Files.move(ATOMIC_MOVE)`·`Pack.read(f, MAX)` 그대로)를 기본으로 씁니다. `Packs.load`·`recover`·`customOff`(그리고 `official`·`take`·`drop`)의 모든 파일 연산이 이 인터페이스를 통하도록 바꿔, 테스트가 **실제 코드 경로**를 그대로 돌릴 수 있게 했습니다.
- **승격 회귀 테스트 (`app/test/stand-ins/PacksFsTest.java`):** 메모리 가짜 파일 시스템(`FakeFs`)과 최소 Android 스탠드인(`Context`·`SharedPreferences`·`AssetManager`·`Build`, `Link`·`Update` 대역)만으로 `Packs.load`/`recover`/`customOff`를 JVM에서 직접 실행합니다(테스트 전용 임시 RSA 키·자체 서명 인증서, 앱 키와 무관). 검증: ① 남은 공식 `engine-before.dll` 복구 성공(이동·상태·복구 안내 영속화·브로커 재동기화·다음 `load` 유지) ② 읽기 실패(일시적 유지·`ENGINE_ABSENT`·재시도로 복구) ③ 쓸 수 없는 백업 1회 삭제(`ENGINE_CORRUPT`·다음 `load`에서도 유지) ④ 이동 실패 유지(`ENGINE_ROLLBACK_FAILED`) ⑤ 정상 `engine.dll` 로드와 `engine-new.dll` 정리 ⑥ 실행 중 사라진 `engine.dll`(`ENGINE_CORRUPT`·안내 소거·브로커 재동기화) ⑦ 앱이 앞선 엔진 조용한 정리(`Pack.Overtaken`) ⑧ `customOff` 공식 백업 유지 ⑨ `customOff` 외부 백업 삭제와 `ENGINE_ABSENT` 정리 ⑩ `customOff` 사용 중인 외부 엔진 빼기(`drop` 경로) ⑪ 빈 디스크 = 내장 엔진 — **62검사**.
- `tools/test.sh`에 `== engine files on a fake disk` 단계 추가, 테스트 전용 `Packs.resetForTest()`(앱에서는 호출하지 않음)와 `customOff` 패키지 공개.

### ④ 해외 ColorOS 17 동향 · `reference-skills/README.md` 5종 심층 감사

- **해외 동향(원리·관찰만 참고, 코드 미복사):**
  - [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)(ColorOS 17을 올린 Xiaomi Pad 6 `pipa`용 모듈): OTI JSON은 `system_server`가 부팅 때 한 번만 읽으므로 `post-fs-data`에서 `mount --bind`를 걸고 `service call` 투표를 바인더 등록 전까지 재시도하며 `boot-completed`에서 한 번 더 보냅니다(우리의 bind-mount + 소프트 리부팅·바인더 재시도 안내와 같은 원리). 또 이 ROM에서 `system_server`가 실제로 읽는 키 목록을 로그로 확인했고 **`hw_lowest_rate` 키는 읽지 않음**을 밝혔습니다(커뮤니티 모듈 권장 키 무효).
  - [TechiBee Tweaks 2.0](https://techibee.in/coloros-17-tweaks-without-root-techibee-tweaks/)(2026-12-09, 무선 디버깅만으로 동작하는 ColorOS 17 트윅): "Always 120Hz — 앱이 90Hz에 묶거나 터치를 멈춰도 120Hz 유지, 배터리를 조금 더 씀". 우리의 전역 투표(`PRIORITY_MEMC`)·배터리 주의 안내와 맞는 해외 사례입니다.
  - [fahadalijaved/OneOS PR #456](https://github.com/fahadalijaved/OneOS/pull/456)(ColorOS 17, Exynos 이식): OTI를 켜면 다크 모드에서 `hw_nit_lower_limit*`이 60Hz 유휴를 막으므로 지웁니다. `debug.sf.show_refresh_rate_overlay_render_rate=1`로 개발자 옵션 오버레이가 실제 렌더 주사율을 보여 줍니다.
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation): v0.25 이후 새 커밋·릴리스 없음(최신 커밋 `2eb63c9` 2026-12-27, 엔진 3 `engine-3` 2026-12-28 유지, PR #68 2026-12-28 갱신·새 댓글 없음).
- **참고 스킬 5종 심층 감사(변경·저장소 전체):** ① `ponytail` — `Packs` 파일 연산을 한 인터페이스(`Packs.Fs`)로 모아 중복 제거, 새 추상화를 최소 5메서드로 제한, `PacksFsTest`로 실제 경로 단언. ② `security-audit-skill` — `appRateBoot.*` 라이프사이클(생성·갱신·삭제·백업 복원)과 `Packs.Fs` 경로(상대 이름만 사용, `File(dir, name)` 고정, `ATOMIC_MOVE` 유지), 테스트 전용 키 분리, 새 권한·전송 0 확인. ③ `impeccable` — 상태 배지도 단색 반전 필(그라데이션 0%), 중첩 박스 없음, 배지가 없으면 자리도 차지하지 않음. ④ `taste-skill` — 지금 바꿀 수 있는 상태(다시 적용 필요·발열·절전)를 첫 화면에, 배지는 결과 옆에. ⑤ `ECC` — plan → test(`PacksFsTest`·`VrrTest v036`) → implement → verify 순환. 용량 표기는 `KB`/`MB`/`GB`만 사용.

### 버전·문서·테스트

- `Vrr.VERSION_CODE = 36`, `Update.VERSION = "0.3.6"`, `AndroidManifest.xml` versionCode 36 / versionName 0.3.6, `tools/test.sh` 기대값 36.
- `bash tools/test.sh` 전체 통과: `VrrTest` `v036()` 추가(heroBadges 조합·presetReapplyNeeded 경계·새 배지 키 6개 언어·새 소식/출처), `PacksFsTest` **62검사**, `api_check` minSdk 31 초과 0개.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.3.6 블록. 권한 9개 그대로(새 권한 없음), 기존 서명키 v3-only, `.github/workflows` 추가 없음.

### 정직한 한계

- **OPD2515 실기기 미검증:** 히어로 상태 배지(재부팅 후 재적용 필요 판정·발열 일시 중단·절전/배터리)·아코디언 펼침 유지·TalkBack/게임패드 선택 이벤트·`Packs.Fs` 승격 테스트는 JVM 테스트(`VrrTest v036`·`PacksFsTest`)·코드 점검·컴파일 기준이며 OPD2515에서 직접 확인하지 않았습니다. 특히 `appRateBoot.<pkg>`는 `checkReboot`가 기록하는 `bootKey`(첫 실행 전에는 비어 있음)에 의존하므로 첫 부팅 직후 1초가량 배지가 늦게 나타날 수 있고, 기록 전 옛 프리셋은 의도적으로 표시하지 않습니다.
- 참고 스킬 5종은 외부 저장소 설치 없이 `reference-skills/README.md` 원칙만 적용했습니다.

### 다음 버전(v0.3.7) 개선 후보

1. **실기기 피드백 기반 배지·아코디언 마감:** OPD2515에서 배지 줄바꿈·발열/배터리 판정(40.0/38.0°C·15%·절전)과 아코디언 개별 키(`MainActivity:N`)가 새 아코디언 추가 후에도 어긋나지 않는지 확인하고, 키를 제목+순번으로 안정화.
2. **아코디언 일부만 펼침/모두 접기 · 상태 배지 탭 동작:** '다시 적용 필요' 배지를 탭하면 저장 프리셋 다시 적용으로 이어지는 원탭 동작과, 긴 페이지의 QA용 전체 접기/펼치기 버튼.
3. **`Packs.take`/`drop`도 `FakeFs`로 확장:** 실패한 이동의 되돌리기 복원·`engine-new.dll` 잔존·`engine-before.dll` 고아 정리까지 가짜 디스크에서 회귀 고정.

## 0.3.5 (2026-12-28)

`v0.3.4` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 35). 성욱님의 실기기 피드백을 최우선으로 **"전체 다 선명한 반투명 크리스탈 유리" 탭바(서리 블러 0% · 불투명 반전 알약 0%)** 와 **Nothing OS · 애플 설정 스타일 전면 리디자인(42sp 히어로 · 1줄 요약 · 원탭 CTA 1개 · 1dp 구분선 아코디언)**, `reference-skills/README.md` 5종 점검/적용과 v0.3.4 후보(복구 안내 영속화 · 가짜 FS 테스트)를 반영했습니다. 기능은 100% 보존(권한 9개 그대로, 새 의존성·`.github/workflows` 없음).

### ① 하단 플로팅 탭바 — 선명한 반투명 크리스탈 유리 (`LiquidGlassTabBar`)

- **서리 블러 0% + 불투명 흰/검 반전 알약 0%:** `RenderEffect`/배경 블러를 쓰지 않고(뒤 콘텐츠가 선명하게 비침), 선택 알약도 불투명 채움이 아닌 **반투명 유리**입니다. PayCal v0.4.2 · PadGuard v0.2.3과 같은 공식(`Glass.crystalCapsuleAlpha` · `Glass.crystalPillAlpha` · `crystalCapsuleColor` · `crystalPillColor`, 기준 `CRYSTAL_PERCENT = 50`):
  - 바깥 캡슐: 라이트 흰빛 **0.22~0.35**(56~89/255, 50%에서 0.29) / 다크 흰빛 **0.08~0.14**(20~36/255, 50%에서 0.11) + **1dp 헤어라인** + **1.5dp 스펙큘러 림**(위→아래 알파 그라데이션) + **상단 렌즈 하이라이트**(0.45 높이까지).
  - 선택 알약: 라이트 `rgba(0,0,0,0.09~0.14)`(23~36/255, 50%에서 0.12) / 다크 `rgba(255,255,255,0.18~0.26)`(46~66/255, 50%에서 0.22) 반투명 유리 + **1.25dp 스펙큘러 림** + 상단 렌즈 하이라이트. 알파 그라데이션은 이 바의 림/렌즈 페인트에만 한정(나머지 화면은 그라데이션 0%).
  - 선택 아이콘/글자: 라이트 **`#111111`** / 다크 **`#FFFFFF`**, 비선택은 같은 잉크의 **55% 알파**(141/255).
  - **1.07× 확대**(`Glass.GRAB_SCALE`, 1.06~1.08 창) + 감쇠 스프링 스냅 + **햅틱**(`HapticFeedbackConstants.CLOCK_TICK`, 탭 변경·잡기 순간, 새 권한 없음). 동심원 `28−4=24dp`·드래그 이동·게임패드 포커스 링·TalkBack 설명·태블릿 세로 메뉴 바 유지.

### ② 화면 구조 전면 리디자인 (Nothing OS · 애플 설정 스타일)

- **초대형 히어로:** 순수 `#FFFFFF`/`#000000` 위 40~44sp(기본 **42sp**) Bold `tabular-nums`(`tnum`, 자간 −0.02em)로 현재 주사율/상태(`120 Hz` · `60 Hz` · `연결 대기`)를 크게 보여 줍니다(`Ui.hero`). 바로 아래 **1줄 요약**(`배터리 34.0 °C · 활성 120 Hz · 순정|임시 루팅`)과 **핵심 원탭 CTA 1개**(연결 시 `120Hz 적용` → 120Hz 투표, 미연결 시 `지금 연결`)가 시원하게 놓입니다.
- **중첩 박스 제거 · 1dp 구분선 행 · 아코디언:** `Ui.panel`은 둥근 유리 박스·엘리베이션·안쪽 패딩을 버리고 1dp 헤어라인으로 구분되는 평면 섹션이 되었고, `Ui.fold`는 1dp 구분선 아래 48dp 행(제목 + `자세히 보기`)으로 바뀌어 펼치면 `접기`로 바뀝니다(6개 언어 키 `s_fold_more`·`s_fold_less`·`s_fold_open`·`s_fold_closed`·`s_details_fold`). 120Hz 페이지의 세부 상태(모드·su·TouchIdle·마운트·주사율·활성 모드·배터리·발열·백오프)는 `상태 세부 정보` 아코디언 안 1dp 행으로 정리했고, 120Hz Doctor · TouchIdle 해제 · 주사율 방어 · 앱별 프리셋 · FPS 측정 · 게임 어시스턴트 · 진단 · 명령 3탭 · 백업 · 테마/언어 · 출처·라이선스 · 확인 이력 · 용어 · 비루팅 체크리스트는 모두 `자세히 보기` 아코디언 / `?` 도움말로 수납했습니다. 홈의 버튼은 평면 보조 버튼으로 내려 채움 CTA는 히어로 1곳에 모았습니다.
- **여백 5대 공식 유지:** 8·16·24dp(`Glass.snap8`), 왼쪽 정렬선 하나(패널 패딩을 없애 페이지 좌우 여백에 정렬), 48×48dp 터치(`Glass.ROW_MIN_DP`), 인접 버튼 8dp 간격.

### ③ v0.3.4 후보 반영 · 참고 스킬 5종 점검

- **복구 안내 영속화:** `Packs.recovered`/`recoveredKo`를 SharedPreferences `engineRecovered`/`engineRecoveredKo`에 저장하는 `Packs.rememberRecovered`를 도입해, 자동 복구 안내가 재시작 뒤에도 엔진 카드·통합 보고서·진단에 남습니다. 순수 결정 `Vrr.recoveredRestored(fix)` — `ENGINE_FIX_READ`/`ENGINE_FIX_NONE`은 저장된 안내를 유지, `ENGINE_FIX_RECOVER`는 복구 결과가 새로 정하고, `ENGINE_FIX_VANISHED`·새 엔진 설치·되돌리기·롤백 실패·앱 업데이트로 엔진을 넘어선 경우에는 지웁니다.
- **가짜 FS JVM 회귀 테스트:** `VrrTest v035`의 `FakeFs`(메모리 파일 시스템)로 `Packs.load`의 engine-before.dll 복구 분기를 직접 돌려 — 복구 성공(engine.dll 생성·백업 이동), 읽기 실패(일시적 유지·`ENGINE_ABSENT`), 영구 불가 백업(한 번 삭제·`ENGINE_CORRUPT`), 이동 실패(백업 유지·`ENGINE_ROLLBACK_FAILED`), 정상 engine.dll(변경 없음), 빈 디스크(내장 엔진) — 와 `custom(false)`의 공식/직접 백업 유지·삭제(`Vrr.engineBackupKeep`)를 고정했습니다.
- **`reference-skills/README.md` 5종:** ① `ponytail` — 공유 헬퍼(`Ui.fold`/`Ui.panel`/`Ui.hero`) 한 곳 수정, 삭제 우선(중첩 박스 제거), 비자명한 압축 알파·색·모션 공식에 `VrrTest v035` 단언 추가. ② `security-audit-skill` — 변경 diff와 전체 저장소를 나눠 점검: 복구 안내 저장 라이프사이클(설정·유지·소거 경로 전수), 새 권한·외부 전송 0, `?`·다이얼로그·아코디언 진입점 확인. ③ `impeccable` — 무의미한 그라데이션(유리 림/렌즈 제외 0%), 카드 안 카드 제거, 장식 타일·빡빡한 패딩 정리. ④ `taste-skill` — 첫 화면에 핵심 숫자·상태와 제어 버튼을 한눈에, 장황한 설명문은 아코디언/`?`로 이동, 버튼이 바꾸는 값(요약 줄)을 버튼 옆에 배치. ⑤ `ECC` — plan → test → implement → verify 순환과 회귀 테스트 고정. 용량 표기는 **KB/MB/GB만** 사용(MB/GB 표기 제거).

### 버전·문서·테스트

- `Vrr.VERSION_CODE = 35`, `Update.VERSION = "0.3.5"`, `AndroidManifest.xml` versionCode 35 / versionName 0.3.5, `tools/test.sh` 기대값 35.
- `Lang.java` 6개 언어: `s_hero_wait`·`s_hero_connecting`·`s_hero_apply`·`s_hero_unknown`·`s_hero_summary`·`s_hero_battery`·`s_hero_active`·`s_hero_root`·`s_hero_stock`·`s_details_fold`·`s_fold_more`·`s_fold_less`·`s_fold_open`·`s_fold_closed`, `s_whats_new_title`·`s_whats_new_1..3`, `s_credit_text` v0.3.5 이력.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.3.5 블록. 권한 9개 그대로(새 권한 없음), `.github/workflows` 추가 없음.
- `bash tools/test.sh` 전체 통과: `VrrTest` **18,277 checks**(v0.3.4 17,442 → `v035()` **835검사 추가**).

### 정직한 한계

- **OPD2515 실기기 미검증:** 크리스탈 유리 탭바(스펙큘러 림·렌즈·1.07× 확대·햅틱·반투명 알약), 42sp 히어로·1dp 구분선 아코디언 리디자인, 복구 안내 영속화·가짜 FS 테스트는 JVM 테스트(`Glass`·`VrrTest v035`)·코드 점검·컴파일 기준이며 OPD2515에서 직접 확인하지 않았습니다.
- 참고 스킬 5종은 외부 저장소를 설치하지 않고 `reference-skills/README.md`의 체크리스트 원칙만 이번 릴리스에 적용했습니다.

### 다음 버전(v0.3.6) 개선 후보

1. **실기기 피드백 기반 유리·모션 튜닝:** OPD2515에서 크리스탈 유리 대비(라이트 흰빛 0.22~0.35/다크 0.08~0.14, 알약 0.09~0.14/0.18~0.26)와 1.07×·스프링(`SPRING_K/C`) 체감을 확인해 `CRYSTAL_PERCENT`·감쇠를 조정하고, 경계 고무줄 여유(overscroll give)·저사양 하드웨어 가속 폴백 단색 알약을 검토.
2. **히어로 상태 확장·접근성 마감:** 히어로 아래 요약 줄에 재부팅 재적용 필요·발열 일시 중단·절전 제한을 상태 배지로 통합하고, 아코디언 펼침 상태를 화면 회전·재진입에서도 유지(`onSaveInstanceState`)하며, TalkBack·게임패드 포커스 순서 체크리스트를 화면별로 정리.
3. **가짜 FS 테스트를 `Packs` 본체로 승격:** `Packs.load`/`recover`/`customOff`가 파일 연산 인터페이스를 통하도록 최소 추출해 실제 코드 경로를 `FakeFs`로 실행하고, `engineRecovered` 저장이 여러 번의 재시작·엔진 교체를 거쳐도 한 번만 표시되는지 회귀 고정.

## 0.3.4 (2026-12-28)

`v0.3.3` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 34). 성욱님이 최우선으로 지시한 **UI/UX 전면 개편**(순수 Android Java 리퀴드 글래스 플로팅 탭바 `LiquidGlassTabBar`, @leem0gi 4대 공식, 여백 5대 공식)과 **v0.3.3에서 확보한 3대 개선**(엔진 상태/사유 원자적 스냅샷 `Packs.stateSnapshot()`, 복구 불가 백업 1회 정리 `Vrr.engineBackupRetry`, `Packs.custom(false)` 백그라운드 파일 읽기/RSA 검증)을 반영하고, `Live.guard` 연속 실패 판단을 순수 함수 `Guard.failCount`/`givesUp`으로 뽑아 `VrrTest`로 검증했으며 **Kangmori/Hz120Switch 안내**(60Hz 숫자 지정 복귀·90Hz 등 비최고 주사율 한계·`oplusscreenmode` 12)를 6개 언어로 강화했습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 그라데이션 0%, 순수 `#FFFFFF`/`#000000` 배경.

### ① UI/UX 전면 개편 — 리퀴드 글래스 플로팅 탭바 + @leem0gi 공식 + 여백 5대 공식

- **`LiquidGlassTabBar` (새 파일, 순수 Android Java):** `Kashifstar151/rn-liquid-glass-bottom-tabs`(MIT)의 원리만 참고해 새로 작성(코드 미복사, 새 의존성·권한 없음). 하단 여백과 내비게이션 바 인셋 위에 뜨는 플로팅 캡슐 바(바깥 28dp − 패딩 4dp = 안쪽 선택 알약 24dp 동심원 공식), 드래그해서 탭 이동 + 잡는 순간 1.05배 확대(`Glass.GRAB_SCALE`) + 속도 기반 탄성 스냅(감속 스프링 `Glass.springStep`·`tabSnap`), 순수 `#FFFFFF`/`#000000` 위 낮은 알파 반투명(`Ui.GLASS_SURFACE`)+1dp 유리 헤어라인(`Ui.GLASS_LINE`), 그라데이션 0%, 스크롤 하단 패딩 확보(`Glass.scrollBottomSpace`). 각 탭은 포커스 가능한 실제 자식 뷰(TalkBack·게임패드 포커스 링)이고, 태블릿(폭 600dp 이상)에서는 왼쪽 레일의 세로 메뉴 바(`vertical=true`)로 같은 컴포넌트를 씁니다.
- **@leem0gi 릴스 4대 UI/UX 공식:** ① 동심원 모서리(안쪽 반지름 = 바깥 − 패딩): 바 28−4=24, 패널 32−16=16, 세그먼트 트랙 20−4=16. ② 그림자/엘리베이션 2단계 통일(패널 2dp, 플로팅 바 6dp, 나머지 0). ③ 강조색(단색 반전 채움)은 꼭 눌러야 하는 핵심 CTA 1곳만 — Home은 연결 전 ‘지금 연결’, 연결 후 ‘지금 업데이트’, 안쪽 접이식마다 1개(120Hz 페이지의 2차 적용/읽기는 평면 버튼으로 내림). ④ 아이콘 1세트: 24dp 그리드·4dp 키라인 패딩·1.5dp 선 굵기·둥근 캡 6종(홈·120Hz·화질·실험·연결·정보)을 탭 바에 통일 적용.
- **여백 5대 공식 (두 번째 @leem0gi 릴스 `Dg9pVx5TEpF`):** ① 여백은 `8·16·24dp`만 사용(캡슐/칩 내부 4dp 미세 패딩과 32dp 패널 반지름만 예외, `Glass.snap8`이 모든 gap/note 여백을 8의 배수·최소 8dp로 스냅). ② 같은 묶음 8dp, 다른 묶음/섹션 24dp(페이지 제목→설명 8dp, 섹션 선 위 24dp·제목→내용 8dp, 패널 위 24dp, 접이식 헤더 위 24dp, 라벨→입력칸 8dp, 버튼 줄 안 8dp). ③ 왼쪽 정렬선 하나(패널 안쪽 16dp 패딩·토글/행 들여쓰기 제거·레일 상태 문구 여분 패딩 제거로 카드 안팎 글자 시작선 통일). ④ 버튼 터치 영역 최소 48×48dp(버튼 48dp, 탭 슬롯 48dp, 앱 목록 체크박스 44→48dp, 입력칸 48dp). ⑤ 인접한 두 버튼 최소 8dp 간격(같은 묶음 버튼 8dp, `Ui.sep` 8dp 스냅). 중첩 박스 제거: 보조 버튼은 테두리 없는 평면 리플 알약, 패널은 저알파 유리+1dp 헤어라인 하나, 세그먼트/필터 칩은 같은 동심원 유리 트랙(20−4=16)으로 통일.

### ② 엔진 상태 원자적 스냅샷·복구 불가 백업 정리·메인 I/O 분리

- **`Packs.State` + `Packs.stateSnapshot()`:** `state`/`stateDetail`을 불변 레코드 `(kind, detail)` 하나와 단일 `volatile` 참조로 묶었습니다. `ColorOs.diagnoseLocked`·`Starter.report`(새 `engineStateReport`)·`MainActivity.reportInputs`·`MainActivity.engine()`·`Vrr.stateReport`가 한 번의 스냅샷을 읽어 새 상태에 옛 사유가 붙는 불일치를 차단합니다. 같은 (kind, detail)이면 SharedPreferences에 다시 쓰지 않습니다.
- **`Vrr.engineBackupRetry(failed, moveFailed, permanent)`:** `Packs.load`가 `engine-before.dll`을 되돌릴 때 읽기/이동 실패(일시적)만 다음 `load`에 재시도하고, 영구히 쓸 수 없는 백업(`Pack.Overtaken`·다른 판·`custom=false` 직접 만든 엔진·알 수 없는 서명·손상)은 한 번 삭제하고 `ENGINE_CORRUPT` 사유(‘복구할 수 없는 백업이라 정리했습니다’)로 정직하게 표시합니다. 전에는 이런 백업도 `send()`/`engine()`마다 최대 16MB를 다시 읽고 서명·ZIP을 재검증했습니다.
- **`Vrr.recoveredNotice(recoveredNow, customTakenOut, notice, prefix)`:** 복구 안내 표시 전이를 순수 함수로 뽑아 성공 시 유지·실패 시 지움·사라진 직접 만든 엔진이 공식 백업으로 돌아오면 ‘직접 만든 엔진을 뺐습니다.’ 접두를 붙이는 결정을 `VrrTest`로 고정했습니다.
- **`Packs.custom(false)` 백그라운드 분리:** 설정을 먼저 저장한 뒤 `fg-custom` 데몬 스레드에서 남은 백업의 16MB 읽기·RSA 검증(`Packs.official`)과 외부 엔진 빼기(`Packs.drop`)를 수행합니다. 메인 스레드 설정 화면이 멈추지 않습니다(스레드 시작 거부 시 정직한 문제 문구).

### ③ `Live.guard` 순수 함수 JVM 테스트 · Kangmori/Hz120Switch 안내 강화

- **`live/Guard.java` (새 파일, 순수 Java):** `Guard.failCount(fails, ok)`·`Guard.givesUp(fails)`(한도 5)로 `Live.guard`의 연속 실패 판단을 추출하고 `live/Live.java`가 이를 사용합니다. 빈 응답과 예외가 하나의 카운터를 공유하고, 성공 시 0으로 초기화하며, 음수/`Integer.MAX_VALUE`도 안전합니다. `live/build.py`가 `Guard.java`를 함께 컴파일·dex에 포함합니다.
- **Kangmori/Hz120Switch 안내 강화 (6개 언어 `s_subtop_note`):** 공개 README 관찰 기준으로 — 최고 주사율은 설정 키 특수값 `1`, `60Hz`는 숫자 60이 ColorOS에서 다시 올라가 설정 키 계단에 없음(앱별 지정만), `90Hz` 등 최고 미만은 제조사 2차 페이지가 덮어 `peak_refresh_rate`/`min_refresh_rate` 키만으로 유지되지 않아 `oplusscreenmode` 12로 앱별 지정, 전역 잠금/120Hz 투표와 앱별 지정은 서로 배타, 재부팅·ColorOS 업데이트 후 재적용, 일부 게임·시스템 앱은 전역 최고에서만 고프레임, 최고 고정은 발열·배터리 소모가 더 크고 게임 자체 렌더 fps를 올리지 않음. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·`s_whats_new_2`·`s_credit_text`·릴리스 노트에 기록했습니다.

### 버전·문서·테스트

- `Vrr.VERSION_CODE = 34`, `Update.VERSION = "0.3.4"`(`USER_AGENT = SmoothOS/0.3.4`), `AndroidManifest.xml` versionCode 34 / versionName 0.3.4, `tools/test.sh` 기대값 34.
- `Lang.java` 6개 언어: `s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` v0.3.4 이력·`s_subtop_note` 강화.
- README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md` v0.3.4 블록. 권한 9개 그대로(새 권한 없음), `.github/workflows` 추가 없음.
- `bash tools/test.sh` 전체 통과: `VrrTest` **17,442 checks**(v0.3.3 17,160 → v034 회귀 **282검사 추가**): `VERSION_CODE` 34·백업 versionCode 34, 6개 언어 What's New/credit/Hz120Switch 안내, `engineBackupRetry` 7조합, `recoveredNotice` 8조합, `Guard.failCount`·`givesUp` 전이, `Glass` 동심원·8/16/24 스냅·탭 슬롯/위치/근접/스냅·스프링 수렴/오버슈트/적대 입력·스크롤 하단 여백, `belowTopSetting` 유지.

### 정직한 한계

- **OPD2515 실기기 미검증:** 리퀴드 글래스 탭바의 실제 드래그·1.05배 확대·탄성 스냅·반투명/헤어라인·내비게이션 인셋·스크롤 하단 패딩, 여백/동심원/터치 영역 개편, `Packs.stateSnapshot()`·`Vrr.engineBackupRetry`·`Vrr.recoveredNotice`·`Packs.custom(false)` 백그라운드 정리·`Guard.failCount`는 JVM 기하·상태 테스트(`Glass`·`Guard`·`VrrTest v034`)·코드 점검·컴파일 기준이며 OPD2515에서 직접 확인하지 않았습니다.
- Hz120Switch 안내는 그 프로젝트의 README 관찰을 옮긴 것이고 OPD2515에서 측정하지 않았습니다.
- `Kashifstar151/rn-liquid-glass-bottom-tabs`는 iOS 26 전용 React Native 라이브러리이고 Android에서는 일반 JS 탭 줄만 제공하므로, 이번 구현은 그 파일·라이브러리를 쓰지 않고 원리만 참고한 독립 Android Java 구현입니다.

## 0.3.3 (2026-12-28)

`v0.3.2` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 33). 이번 버전은 **v0.3.2의 엔진 자동 복구(Packs.recover)·복구 표시(Packs.recovered)·Packs.official 서명 확인·브로커 재동기화(Link.engine)·Live.guard 5회 실패 카운트를 끝까지 감사해 실제 버그를 수정**하고(`Pack.officialDll`·`Vrr.engineBackupKeep`·`Vrr.ENGINE_CHUNK`·`engineChunks`·`engineChunkEnd`·`Vrr.stateReport`의 엔진 복구 줄), 자체 발굴로 **상류 PR #68(2026-12-27 열린 연구, 2026-12-28 갱신)의 저해상도 에뮬레이터 미러·NPU 업스케일 주의**를 Glossary SmoothEngine 3 주의문에 6개 언어로 반영했으며, `VrrTest` v033 회귀를 추가했습니다. 권한 9개 유지, `.github/workflows` 추가 없음.

### 엔진 복구·가드 심층 감사 — 버그 수정 6건 (v0.3.3)

- **① `Packs.official()`이 DLL을 풀지 않고 서명을 확인하던 버그:** `engine-before.dll`은 `MZ` 헤더와 그 안에 든 서명 엔진을 담은 **통째 DLL**인데 v0.3.2는 이를 `Pack.inside` 없이 `Pack.open`에 넘겨 항상 “엔진 파일이 아님”이 나왔고, 그래서 `Packs.custom(false)`(직접 만든 엔진 허용 끄기)가 **공식 백업까지 삭제**했습니다. 이제 `Pack.officialDll(byte[] dll, PublicKey key)`가 `Pack.inside`로 서명 엔진을 꺼내 확인하고(`PackTest`로 공식 DLL·다른 서명 DLL·손상 DLL·헤더 없는 엔진 파일·null·빈 배열 검사), `Packs.custom(false)`의 유지/삭제 결정은 순수 함수 `Vrr.engineBackupKeep(known, custom, exists, official)`로 빼 `VrrTest`로 고정했습니다. 공식 백업은 자동 복구가 쓰도록 남고, 직접 만든·읽을 수 없는 백업만 지우며 그때 `ENGINE_ABSENT` 상태를 정리합니다.
- **② `Link.engine()`이 업로드 조각마다 `broker`를 다시 읽던 경합:** 엔진을 200,000바이트씩 나눠 보내면서 조각마다 `final IBinder b = broker`를 새로 읽어, 업로드 도중 브로커가 바뀌면(죽고 새로 연결) 남은 조각(`from > 0`)이 새 브로커에 `order`로 거부되고 앱에는 엔진 문제 `"order"`가 표시됐습니다. 이제 업로드 전체를 **한 브로커에 고정**하고, 조각 경계는 `Vrr.ENGINE_CHUNK`(200,000)·`Vrr.engineChunks(total)`·`Vrr.engineChunkEnd(total, from)`(긴 정수로 오버플로 방지)로 계산하며, 브로커가 바뀌면 다음 연결(`connected()`의 `engine()`)이 처음부터 다시 보냅니다.
- **③ `Live.guard` 5회 실패 카운터가 두 개:** 빈 캡처(`fails`)와 예외(`errors`)가 서로 다른 카운터라 번갈아 생기면 “5회 연속 실패”에서 끝나지 않았습니다. 이제 하나의 `fails`가 두 경우를 모두 세고 검사가 온전히 성공했을 때만 0으로 초기화합니다. `Live.closeBuffer`·`hideBar` 스트림 정리는 그대로입니다.
- **④ `Packs.recovered` 표시·초기화 정리:** ㉠ 실행 중 `engine.dll`이 사라진 `ENGINE_FIX_VANISHED` 분기에서 이전 복구 안내를 지우지 않던 것 → 지움. ㉡ `ENGINE_FIX_RECOVER`에서 직접 만든 엔진이 사라져 공식 백업으로 복구된 경우 손상 경로처럼 “직접 만든 엔진을 뺐습니다.”를 앞에 붙임. ㉢ 백업 복구가 실패하면 이전 복구 안내를 지움. ㉣ `Packs.take`가 실패해 엔진이 그대로일 때(다운로드 실패·번호 불일치 등)도 복구 안내를 지우던 것을 성공·롤백 실패 때만 지우게 함.
- **⑤ 통합 120Hz 상태 보고서에 엔진 복구 줄 추가:** `Vrr.StatusIn.engineRecovered`·6개 언어 `s_report_engine_recovered`(“엔진 복구: %1$s”)를 추가해 `Vrr.stateReport`가 엔진·엔진 상태 줄 바로 뒤에 표시합니다(200자 절단·한 줄 정리). `MainActivity.reportInputs`가 `Packs.recovered`를 넘기고, `MainActivity.engine()` 카드는 `recovered`·`problem`·`state`를 한 번에 스냅샷해 문구와 경고색이 서로 다른 시점의 값이 되지 않게 했습니다.
- **⑥ `Packs.custom(false)` 백업 유지 결정의 순수 함수화:** `Vrr.engineBackupKeep`으로 결정을 뽑아 `VrrTest`에서 8조합(존재 여부·알려진 공식/직접 만든·알 수 없는 백업의 공식 검증 결과)을 검사합니다.

### 자체 발굴 (`web_search` 1회 + 공개 PR 확인 — 원리만 참고, 코드 미복사)

- **출처:** 상류 [qoqoqi/android-frame-interpolation PR #68](https://github.com/qoqoqi/android-frame-interpolation/pull/68) “[연구] 540p·720p 게임 영상 복원 비교와 Duo 저해상도 미러 입력 실측”(2026-12-27 열림, 2026-12-28 갱신, 열린 연구 제안, +11620 -0 in 82 files).
- **내용:** ① 에뮬레이터가 제출하는 원본 Surface 해상도가 낮으면(SKULL 3DS 1.0.170 426×240) 같은 해상도로 미러링할 때 원본 패턴이 살아남고, 앱이 내부에서 1080p로 먼저 확대해 제출하면(SKULL DS·melonDS 기본 1080p — 실행 전 논리 해상도를 낮추면 1280×720·960×540) 축소 미러만으로는 손실된 대비를 되찾지 못합니다. ② SKULL DS는 실행 중 화면 크기를 바꿨을 때 홈으로 돌아간 사례가 있고 Azahar는 두 타이틀에서 네이티브 오류로 종료됐습니다. ③ NPU를 쓰는 초해상도(SuperScale SPAN·RealPLKSR Small)·고스팅 보정 실험은 Duo에서 계산 비용이 크거나 누락·가짜 윤곽이 늘어 **현재 경로에서 실시간 적용을 권하지 않으며** 앱 동작은 바뀌지 않았습니다(어느 릴리스에도 없음, OPD2515 미확인).
- **반영:** 이 주의(낮은 해상도 Surface는 같은 해상도 미러가 원본 패턴을 살림·1080p 선확대는 축소 미러로 대비를 못 되찾음·SKULL DS 실행 중 해상도 변경 시 홈 귀환·NPU 업스케일 실시간 적용 미권장, PR #68은 열린 연구)를 Glossary SmoothEngine 3 주의문 `g_smoothengine_caveat`(6개 언어)에 추가했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·`s_whats_new_2`·`s_credit_text`·릴리스 노트에 기록했습니다. 상류 고지·라이선스(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`) 유지, 코드 복사 없음.

### 버전·문서

- `Vrr.VERSION_CODE = 33`, `Update.VERSION = "0.3.3"`(`USER_AGENT = SmoothOS/0.3.3`), `AndroidManifest.xml` versionCode 33 / versionName 0.3.3, `tools/test.sh` 기대값 33.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_caveat`·`s_report_engine_recovered`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.3.3 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` v033 회귀 추가, `api check ok (minSdk 31)`, `api_check_test.py`·`devices_test.py`·다국어 문장 쌍·`FeedbackTest`·frame probe·`PackTest` OK.

### 정직한 한계

- **OPD2515 실기기 미검증:** `Packs.official`·`Packs.custom(false)` 공식 백업 보존, `Link.engine()` 브로커 고정 업로드, `Live.guard` 연속 실패 카운터, `Packs.recovered` 정리, 통합 보고서 엔진 복구 줄은 JVM 테스트·코드 점검·컴파일 기준이며 OPD2515에서 직접 확인하지 않았습니다.
- 상류 PR #68은 아직 열린 연구 제안이고 어느 릴리스에도 들어 있지 않으며, 에뮬레이터 해상도 관찰은 Retroid Pocket Duo(Android 16) 기록이라 OPD2515에서 확인하지 않았습니다.

## 0.3.2 (2026-12-28)## 0.3.2 (2026-12-28)

`v0.3.1` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 32). 이번 버전은 **남아 있던 직전 엔진(engine-before.dll)을 engine.dll로 되돌리는 엔진 자동 복구**를 넣고(`Packs.recover`·`Vrr.engineFix`, 복구 사실을 엔진 카드·진단 요약·피드백 진단에 표시, 실패 시 백업을 남겨 다음 시작에 재시도), 자체 발굴로 **상류 PR #66(2026-12-25, 열린 제안)의 30fps 컷신 주의**를 Glossary SmoothEngine 3 주의문에 6개 언어로 반영했으며, v0.3.1 엔진 상태·복구 코드와 `Live.guard` 경계를 중심으로 심층 감사한 버전입니다.

### 엔진 자동 복구 (v0.3.2)

- **문제:** v0.3.1은 `engine.dll`이 없거나 손상된 상태를 정직하게 표시했지만, 남아 있는 `engine-before.dll`을 실제로 되돌리지 않았습니다. 중단·실패한 복원 뒤에는 유효한 직전 엔진 백업이 `engine-before.dll`에 그대로 남은 채 “앱에 든 엔진으로 동작 중”으로만 표시됐고, `Packs.drop`은 복원이 실패하면 그 백업마저 삭제했으며, 실행 중 `engine.dll`만 사라진 경우에는 없는 `engine-before.dll`이 남았다는 잘못된 문구를 냈습니다.
- **동작:** `Vrr.engineFix(inUse, engineFile, backup)`가 시작 시 할 일을 정합니다(`ENGINE_FIX_READ`·`RECOVER`·`VANISHED`·`NONE`). `engine.dll`이 없는데 `engine-before.dll`이 있거나(중단·실패한 복원), `engine.dll`이 손상되어 열리지 않으면 `Packs.recover`가 `engine-before.dll`을 다른 엔진과 같은 기준(서명·판·API·번호·직접 만든 엔진 허용)으로 다시 확인해 `engine.dll` 자리에 원자적으로 되돌립니다. 성공하면 “남아 있던 직전 엔진(engine-before.dll)을 engine.dll로 되돌려 복구했습니다: <이름>”을 앱 정보 엔진 카드·진단 요약(`- 엔진 복구:`)·피드백 진단에 표시하고 상태를 `ENGINE_OK`로 지웁니다. 백업을 쓸 수 없으면 `ENGINE_ABSENT`/`ENGINE_CORRUPT`에 사유를 붙여 남기고, 이동이 실패하면 `ENGINE_ROLLBACK_FAILED`로 남기며 **백업을 지우지 않고** 다음 시작에 다시 시도합니다. 복구·실패 어느 경우든 `Link.engine()`으로 브로커를 실제 엔진에 다시 동기화합니다. 새 권한은 없습니다.

### 자체 발굴 (`web_search` 1회 + 공개 PR 확인 — 원리만 참고, 코드 미복사)

- **출처:** 상류 [qoqoqi/android-frame-interpolation PR #66](https://github.com/qoqoqi/android-frame-interpolation/pull/66) “실험실: 30fps 장면 보간 멈춤, 게임 fps에 주사율 맞추기”(2026-12-25, 열린 제안, +315 -21 in 18 files).
- **내용:** 60fps 게임의 컷신처럼 30fps로 고정된 장면은 30fps 게임과 구분하지 못해 보간이 그대로 적용됩니다. 상류는 최근 30장 평균 34.5fps 이하이면 보간을 잠시 멈추고 8장 평균 40fps를 넘으면 재개하는 실험 스위치(기본 꺼짐, ‘30fps 게임을 120fps로’와 상호 배타, 컷신과 원래 30fps 게임을 구분하지 못함·큰 60fps UI가 위에 있으면 멈추지 않을 수 있음·멈추기까지 약 1초, 기기 미확인)를 제안 중이지만 어느 릴리스에도 들어 있지 않습니다. 같은 PR의 둘째 부분(게임 fps에 주사율 맞추기)은 성능 때문에 45fps로 떨어진 60fps 게임이 90Hz에서 수직동기에 묶여 45fps에 머물 수 있고 주사율을 바꿀 때 깜빡임·끊김이 있을 수 있다고 적습니다.
- **반영:** 이 중 SmoothEngine 3 사용자에게 바로 닿는 주의(30fps로 고정된 컷신도 보간 — 실험실의 ‘30fps 게임을 120fps로’ 포함 — 되고, 30fps 장면에서 보간을 잠시 멈추는 실험 스위치는 아직 열린 제안이며 SmoothEngine 3에는 없음)를 Glossary SmoothEngine 3 주의문 `g_smoothengine_caveat`(6개 언어)에 추가했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·`s_whats_new_2`·`s_credit_text`·릴리스 노트에 기록했습니다. 상류 고지·라이선스(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`)는 그대로입니다.

### 심층 감사 — 버그 수정 10건 + `VrrTest` v032 회귀

- **① `Packs.drop` 복원 실패 시 백업 삭제:** 복원 이동이 실패하면 `engine-before.dll`을 지워 자동 복구가 다시 시도할 수 없었습니다. 이제 백업을 남겨 다음 `load`의 자동 복구가 다시 시도하고, `to == null`일 때의 고아 백업만 정리합니다.
- **② 실행 중 `engine.dll` 소실에 잘못된 `engine-before.dll` 안내:** 백업 없이 `engine.dll`만 사라졌는데 v0.3.1은 `ENGINE_ABSENT`(engine-before.dll이 남았다는 문구)로 표시하고 브로커도 동기화하지 않았습니다. 이제 “실행 중 engine.dll이 사라졌습니다(복구할 백업 없음)”로 표시하고 `Link.engine()`으로 브로커를 동기화합니다. `Pack.Overtaken` 추월 정리와 복구 성공·실패에도 브로커를 재동기화합니다.
- **③ `Link.statusCached`의 TOCTOU 경합:** `Packs.pack`을 따로 읽어 id를 비교한 뒤 잠금 없이 `Packs.drop`을 불러, 그사이 새 엔진이 들어왔거나 `take()`가 진행 중이면 다른 엔진을 뺏을 수 있었습니다. `Packs.dropFailed(c, id, why)`가 `Packs.class` 잠금 안에서 `busy`와 id를 확인한 뒤에만 내립니다.
- **④ `Packs.custom(false)`의 공식 백업 삭제:** `before == null && engine-before.dll 존재` 분기가 공식 엔진이 든 백업까지 지웠습니다. `Packs.official()`로 서명을 확인해 공식 백업은 남겨 자동 복구가 쓰게 하고, 직접 만든·읽을 수 없는 백업만 지우며 그때 `ENGINE_ABSENT` 상태도 지웁니다.
- **⑤ `Packs.clearState`가 첫 `load()` 전에는 저장하지 않던 것:** `take()`가 먼저 성공하면 `stateLoaded`가 false라 상태를 쓰지 않았고, 뒤이은 첫 `load()`가 옛 손상·롤백 상태를 프리퍼런스에서 다시 읽을 수 있었습니다. 이제 `!stateLoaded`도 저장합니다. `Packs.load()`의 `pack != null && engine.dll 존재` 조기 반환도 `clearState()`를 부릅니다.
- **⑥ `Packs.take`의 고아 백업·빈 파일:** 내장 엔진에서 새 엔진으로 옮길 때 남아 있던 고아 `engine-before.dll`을 정리하고, `from.call()`이 null이면 NPE 문구 대신 “엔진 파일이 비어 있습니다.”를 냅니다.
- **⑦ `Starter.report`의 `Packs.pack` 이중 읽기:** 한 식에서 `Packs.pack`을 두 번 읽어 다른 스레드의 `drop`·롤백 실패와 겹치면 NPE가 날 수 있었습니다. `engineReport(Bundle)`로 한 번만 읽습니다.
- **⑧ `Live.guard` 일시 오류에 영구 종료:** 캡처 한 번의 예외로 가드 스레드가 끝나 보호 창 감지가 세션 내내 꺼졌습니다. 이제 실패마다 같은 간격으로 다시 시도하고 5회 연속 실패(빈 캡처 5회 포함)에서만 기존처럼 “protected windows are not noticed”를 남기고 끕니다. `HardwareBuffer` 닫기는 `Live.closeBuffer`로 감싸 닫기 예외가 읽기 오류를 가리거나 보호를 끝내지 않게 했고, 가드 스레드 시작 실패도 `run()`을 끝내지 않습니다.
- **⑨ `Live.hideBar` 자식 스트림 정리:** `settings` 자식의 stdout만 읽고 stdin·stderr 파이프를 남기던 것을 `finally`에서 모두 닫습니다.
- **⑩ `Vrr.engineFix` 순수 결정 함수:** 시작 시 엔진 파일 복구 결정을 순수 함수로 빼 `VrrTest`에서 8조합을 검사합니다.
- **전수 점검:** `Packs.java`·`Pack.java`·`Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`를 다시 점검했습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한(1.25×/1.2×) 유지.

### 버전·문서

- `Vrr.VERSION_CODE = 32`, `Update.VERSION = "0.3.2"`(`USER_AGENT = SmoothOS/0.3.2`), `AndroidManifest.xml` versionCode 32 / versionName 0.3.2, `tools/test.sh` 기대값 32.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_caveat`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.3.2 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,954 checks**(v0.3.2 회귀 77건 추가), `api check ok (minSdk 31)`, `api_check_test.py`·`devices_test.py`·다국어 문장 쌍·`FeedbackTest`·frame probe OK.

### 정직한 한계

- **OPD2515 실기기 미검증:** 엔진 자동 복구(`Packs.recover`·`Vrr.engineFix`)와 복구 표시, `Packs.dropFailed` 경합 수정, `Packs.custom(false)`·`clearState`·`take` 수정, `Starter.report` NPE 수정, `Live.guard` 재시도·버퍼 닫기·`hideBar` 스트림 정리는 JVM 테스트·코드 점검·컴파일 기준이며 OPD2515에서 직접 확인하지 않았습니다.
- 상류 PR #66은 아직 열린 제안이고 기기에서 확인되지 않았습니다. 실험 스위치는 어느 릴리스에도 없어 넣지 않았습니다.

## 0.3.1 (2026-12-28)

`v0.3.0` 위에 업데이트할 수 있는 패치 버전입니다(versionCode 31). 이번 버전은 **엔진 파일의 부재·손상·롤백(복원 실패) 상태를 앱 정보 엔진 카드·진단 요약·통합 보고서·피드백 진단에 정직하게 표시**하고(`Vrr.ENGINE_ABSENT`·`ENGINE_CORRUPT`·`ENGINE_ROLLBACK_FAILED`, `Vrr.engineStateText`·`engineStateKo`, `Packs`의 `engineState`·`engineDetail` 영속 저장, `StatusIn.engineState`·`engineDetail`·`engineProblem`), 자체 발굴로 **상류 AYN·레트로이드 전용판 0.3·0.4용 엔진 5(engine-ayn-5, 커밋 d31957e, 2026-12-28 Pre-release)는 전용판 앱 전용이라 다른 기기는 정식 앱(엔진 3)을 쓰라는 안내**를 Glossary SmoothEngine 3 주의문(`g_smoothengine_caveat`, 6개 언어)에 더했으며, 심층 감사로 **`Packs.take` 복원 성공 후 사라진 백업을 가리키던 `before`**, **복원 실패 시 `pack = was` 잔존**, **`Packs.load`의 조용한 손상 파일 삭제·`foreign` 플래그 잔존**, **`Packs.drop`의 조용한 복원 실패**, **`Packs.custom(false)`의 고아 백업·문제 메시지 삭제**, **`Live.guard`의 `HardwareBuffer` 누수**를 고쳤습니다. 새 권한은 없습니다(권한 9개 유지).

### 엔진 파일 정직 표시 (v0.3.1)

- **문제:** `engine.dll`이 없거나 손상되었거나 직전 엔진 복원에 실패한 상태가 조용히 "앱에 든 엔진" 성공처럼 보이거나, 재시작 후 그 이유가 사라졌습니다. `Packs.load`는 손상된 `engine.dll`을 이유 없이 지우고 `foreign` 플래그가 켜져 있을 때만 메시지를 남겼고, `Packs.drop`은 사용자가 "되돌리기"를 눌렀을 때 복원이 실패해도 백업을 지우고 조용히 내장 엔진으로 내려갔으며, `Packs.take`는 복원까지 실패하면 `engine.dll`이 없는데도 메모리의 `pack`이 옛 엔진을 계속 쓰는 것처럼 남았습니다. 통합 보고서(`Vrr.stateReport`)에는 엔진 문제 줄 자체가 없었습니다.
- **상태:** `Vrr.ENGINE_OK(0)`·`ENGINE_ABSENT(1)`·`ENGINE_CORRUPT(2)`·`ENGINE_ROLLBACK_FAILED(3)`을 추가하고 `Packs`가 상태와 짧은 이유(`engineState`·`engineDetail` SharedPreferences)를 기기에 저장합니다. `Vrr.engineStateText(kind, detail)`(6개 언어, 사유가 있으면 ` · 사유`로 붙임)와 `Vrr.engineStateKo(kind, detail)`(한국어 진단, 사유는 `(사유)`)를 추가했습니다. 6개 언어 문구 `s_engine_state_missing`·`s_engine_state_corrupt`·`s_engine_state_rollback`과 보고서 줄 `s_report_engine_state`·`s_report_engine_problem`을 추가했습니다.
- **표시 경로:** `ColorOs.diagnoseLocked`의 진단 요약(`- 엔진 상태:`), `Starter.report`의 피드백 진단(`엔진 상태:`), `Vrr.stateReport`의 통합 120Hz 상태 보고서(`StatusIn.engineState`·`engineDetail`·`engineProblem` → 엔진 줄 바로 아래), `MainActivity` 엔진 카드(경고색)에 반영됩니다. 새 엔진을 넣으면(`take` 성공) 상태가 지워집니다.
- **Packs 동작:** `load()`는 ① `engine.dll`이 없는데 `engine-before.dll`이 남아 있으면 `ENGINE_ABSENT`, ② `engine.dll`이 손상·서명 불일치·판 불일치 등으로 열리지 않으면 `ENGINE_CORRUPT`(기대된 앱 추월인 `Pack.Overtaken`만 조용히 처리, `foreign` 플래그를 정리), ③ 실행 중 `engine.dll`이 사라지면 `pack`을 비우고 `ENGINE_ABSENT`로 표시합니다. `take()`는 복원 실패 시 `pack=null`·`before=null`로 내리고 `ENGINE_ROLLBACK_FAILED`를 저장하며 브로커도 내장 엔진으로 다시 동기화합니다. `drop()`은 복원 실패를 `ENGINE_ROLLBACK_FAILED`와 정직한 메시지로 남깁니다. `custom(false)`는 `before`가 비어 있을 때 남아 있던 백업 파일을 지우고 방금 기록한 문제 메시지를 지우지 않습니다.

### 자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사)

- **출처:** 상류 [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases)의 **engine-ayn-5 Pre-release**(2026-12-28 07:21, 커밋 `d31957e`) “AYN·레트로이드 전용판 엔진 5 · 움직이는 물체 주변의 조각과 가는 선 줄임”.
- **내용:** 이 엔진은 **AYN·레트로이드 전용판 0.3과 0.4용** 업데이트이며 “다른 기기는 정식 앱을 쓰세요”라고 안내합니다. 정식 앱 0.24/0.25의 일반판은 engine 3(`6f69420`)으로 따로 배포되며, Retroid Pocket Duo(Android 16)에서 60→120·30→60 보간을 확인한 것은 같은 셰이더의 전용판 엔진 5이고 일반판 engine 3 파일은 PC 시험만 거쳤다고 기록합니다.
- **반영:** Glossary SmoothEngine 3 주의문 `g_smoothengine_caveat`(6개 언어)에 “상류의 AYN·레트로이드 전용판 0.3·0.4용 엔진 5(engine-ayn-5, 커밋 d31957e, 2026-12-28 Pre-release)는 전용판 앱 전용이라 다른 기기는 정식 앱(엔진 3)을 쓰라고 안내합니다”를 추가했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·`s_whats_new_2`·`s_credit_text`·릴리스 노트에 기록했습니다. 상류 고지·라이선스(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`)는 그대로입니다.

### 심층 감사 — 버그 수정 6건 + `VrrTest` v031 회귀

- **① `Packs.take` 복원 성공 후 사라진 백업을 가리키던 `before`:** 실패한 교체를 되돌릴 때 `move(old → file)`이 성공해도 `before = wasBefore`로 되돌려, 방금 `move(file → old)`가 덮어써서 사라진 이전 백업 파일을 계속 가리켰습니다. 다음 "되돌리기"가 존재하지 않는 파일을 옮기려다 조용히 내장 엔진으로 떨어지는 원인이었습니다. 이제 복원 성공 후 `before = null`로 실제 디스크 상태와 맞춥니다.
- **② `Packs.take` 복원까지 실패하면 `pack = was` 잔존:** v0.3.0은 복원 실패 시 `before = was`만 남겼는데, `engine.dll`은 없고 메모리의 `pack`은 옛 엔진을 사용 중이라고 말해 엔진 카드·진단·보고서가 거짓이 되고 재시작 후에는 `engine-before.dll`이 고아가 되었습니다. 이제 `pack = null`·`before = null`로 내리고 `ENGINE_ROLLBACK_FAILED` 상태를 저장하며, `Link.engine()`으로 브로커도 내장 엔진으로 맞춥니다.
- **③ `Packs.load`의 조용한 손상 파일 삭제와 `foreign` 플래그 잔존:** `engine.dll`이 손상·서명 불일치 등으로 열리지 않으면 이유를 남기지 않고 파일을 지우고 내장 엔진으로 돌아갔습니다(`foreign` 플래그가 켜져 있을 때만 메시지). 이제 기대된 앱 추월(`Pack.Overtaken`: 앱 내장 엔진이 더 새것이거나 예전 API용 엔진)만 조용히 처리하고, 그 밖에는 `ENGINE_CORRUPT`와 사유를 저장해 표시하며 `foreign` 플래그도 정리합니다. 용도가 끝난 `foreign` 플래그가 나중 공식 엔진의 손상 메시지에 "직접 만든 엔진을 뺐습니다"를 붙이던 문제도 고쳤습니다.
- **④ `Packs.drop`의 조용한 복원 실패:** 사용자가 "직전 엔진으로 되돌리기"를 눌렀거나 직접 만든 엔진을 끌 때 `engine-before.dll → engine.dll` 이동이 실패하면, 백업을 지우고 `problem = ""`인 채 조용히 내장 엔진으로 내려갔습니다. 이제 `ENGINE_ROLLBACK_FAILED`와 "직전 엔진을 되돌리지 못해 앱에 든 엔진으로 돌아왔습니다" 메시지를 남깁니다. 엔진이 계속 멈춰 되돌아갈 때(`why` 있음)도 복원 실패를 함께 말합니다.
- **⑤ `Packs.custom(false)`의 고아 백업·문제 메시지:** `before`가 비어 있는데 `engine-before.dll`이 남아 있으면 직접 만든 엔진을 꺼도 지워지지 않았고, `drop()`이 방금 기록한 롤백 실패 문제를 뒤따르는 `problem = ""`가 지웠습니다. 이제 고아 백업을 지우고 상태가 OK일 때만 문제 메시지를 비웁니다.
- **⑥ `Live.guard`의 `HardwareBuffer` 누수:** 보호 창 확인용 캡처 결과에서 `containsSecureLayers`가 예외를 던지면 `getHardwareBuffer`로 얻은 버퍼가 닫히지 않았습니다. 버퍼를 먼저 얻어 `finally`에서 닫도록 고쳤습니다.
- **전수 점검:** `Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`Pack.java`·`Packs.java`·`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`를 다시 점검하고 파서·보고서·이력/이벤트/마스킹 왕복 퍼징(20만+5만+3만 케이스)을 돌렸으며, 위 항목 외 새 결함은 발견되지 않았습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한(1.25×/1.2×) 유지.

### 버전·문서

- `Vrr.VERSION_CODE = 31`, `Update.VERSION = "0.3.1"`(`USER_AGENT = SmoothOS/0.3.1`), `AndroidManifest.xml` versionCode 31 / versionName 0.3.1, `tools/test.sh` 기대값 31.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_caveat`·`s_engine_state_*`·`s_report_engine_*`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.3.1 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,877 checks**(v0.3.1 회귀 205건 추가), `api check ok (minSdk 31)`, `api_check_test.py`·`devices_test.py`·다국어 문장 쌍·`FeedbackTest`·frame probe OK.

### 정직한 한계

- OPD2515 실기기에서는 여전히 검증하지 않았습니다. engine.dll 부재·손상·롤백 실패 상태 표시(`Vrr.ENGINE_*`·`engineStateText`·`engineStateKo`·`StatusIn.engineState`·`engineDetail`·`engineProblem`), `Packs` 상태 저장·복구 수정, `Live.guard` `HardwareBuffer` 누수 수정은 JVM 테스트·코드 점검·컴파일 기준입니다.
- 상류 engine-ayn-5(`d31957e`)는 AYN·레트로이드 전용판 0.3·0.4용 Pre-release 기록이며 OPD2515에서 확인하지 않았습니다.

## 0.3.0 (2026-12-28)

`v0.2.9` 위에 업데이트할 수 있는 마이너 버전입니다(versionCode 30). 이번 버전은 **120Hz Doctor의 발열·온도 판정 행(4번 행)과 행 상세 다이얼로그에 배터리 온도 만료 사유를 통합**해 만료된 온도를 단순 `미확인`이 아니라 **`갱신 오래됨(5분 초과 · 마지막 성공 N분 전)`** 또는 **`갱신 시각 역행으로 만료(기기 시계가 뒤로 감)`**으로 정직하게 구분해 보여 주고(`Vrr.Doctor`·`DoctorIn`의 `batteryStaleKind`·`batteryStaleAgeMs`, 5인자 `Vrr.thermalPauseLine`, `ColorOs.refreshDoctor`), 자체 발굴로 **상류 PR #54(2026-12-24)의 ‘30fps 게임을 120fps로’ 최근 24장 평균 판단·간격 고르게 연동**을 Glossary SmoothEngine 3 주의문(`g_smoothengine_caveat`, 6개 언어)에 더했으며, 심층 감사로 **`Vrr.batteryStaleKind`·`batteryStale`의 `now - goodAt` 오버플로**, **`Packs.take` 실패 시 직전 엔진 파일 유실**, **`Packs.custom(false)`의 대기 중 `asking` 잔존**을 고쳤습니다. 새 권한은 없습니다(권한 9개 유지).

### 120Hz Doctor 배터리 온도 만료 사유 통합 (v0.3.0)

- **문제:** `v0.2.9`는 배터리 온도가 5분 넘게 갱신되지 않아 만료됐을 때 진단 요약·통합 보고서·120Hz 페이지의 배터리 줄과 발열 일시 중단 줄에는 사유를 보여 줬지만, 화면 맨 위 **120Hz Doctor의 4번 행(실제 활성 디스플레이 모드)과 행 상세 다이얼로그**에는 발열 줄이 `발열 일시 중단: 꺼짐` 또는 `…배터리 온도를 읽지 못해 멈추지 않음`으로만 보여, 왜 온도를 확인할 수 없는지(한 번도 못 읽음 / 5분 넘게 갱신 실패 / 시계 역행)가 드러나지 않았습니다.
- **판정 전달:** `Vrr.DoctorIn`·`Vrr.Doctor`에 `batteryStaleKind`(0 신선·모름, 1 갱신 오래됨, 2 시계 역행)·`batteryStaleAgeMs`(마지막 성공 이후 ms, 기록 없으면 -1)를 추가했습니다. `Vrr.evaluateDoctor`는 신선한 온도면 사유를 OK/-1로 정규화해 남은 사유가 신선한 값에 붙지 않게 하고, `ColorOs.refreshDoctor`가 `readBatteryTempC`가 기억한 `batteryStaleKind`·`batteryStaleAgeMs`를 그대로 전달합니다.
- **문구:** 5인자 `Vrr.thermalPauseLine(enabled, paused, tempC, staleKind, staleAgeMs)`를 추가했습니다. 신선한 값이면 기존 3인자와 **바이트 그대로 같은 문장**(`발열 일시 중단: 꺼짐`, `켜짐 — 감시 중 (배터리 31.5°C, 40.0°C 이상에서 멈춤)`, `일시 중단 중 (배터리 40.2°C, 38.0°C 이하에서 재개)`)이고, 만료된 값(비정상·범위 밖·미확인)이면 기존 문장 끝에 ` · `와 기존 6개 언어 만료 사유 문구(`s_battery_stale_reason`·`s_battery_stale_clock`)를 붙입니다. 토글이 기본 OFF여도 만료 사유는 표시되며, 한 번도 못 읽은 값은 사유 없이 기존 문장 그대로입니다. 새 문자열 키는 추가하지 않았습니다.
- **표시 경로:** `Vrr.docDetailText`의 4번 행 근거가 5인자 `thermalPauseLine`을 쓰므로 Doctor 카드와 행 상세 다이얼로그(`Vrr.docRowDialogText`가 같은 `docDetailText`를 근거로 사용)에 자동 반영되고, `Vrr.stateReport`의 통합 보고서 발열 줄과 `MainActivity.refreshSmooth`의 120Hz 페이지 발열 줄도 같은 5인자 문장을 씁니다. 새 권한은 없습니다.

### 자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사)

- **출처:** 상류 [qoqoqi/android-frame-interpolation PR #54](https://github.com/qoqoqi/android-frame-interpolation/pull/54) “30fps 게임을 120fps로: 기준 근처에서 오가던 것과 간격 고르게를 끄면 안 되던 것 고침”(2026-12-24 병합, +72 -28 in 10 files).
- **내용:** 실험실의 **30fps 게임을 120fps로**는 120Hz에서 48fps 바로 아래나 26.6fps 근처처럼 기준 근처 fps에서 그림을 한 장 넣는 방식과 여러 장 넣는 방식을 1분에 수백 번 오가던 문제를 최근 24장의 평균 간격으로 판단하고 기준을 확실히 넘어야 방식을 바꾸도록 고쳤고, 이 옵션을 켜면 **간격 고르게(Even spacing)** 가 함께 켜지며 간격 고르게를 끄면 이 옵션도 꺼지도록 했습니다. 상류 PR의 Retroid Pocket Duo 시험 표에는 47.9fps가 0.22.1에서 약 114fps(간격 들쭉날쭉) → 이 PR에서 약 96fps(한 방식 유지), 26.6fps가 약 76fps → 약 119fps로 적혀 있고, 30/40/60fps는 약 118/120/118fps였습니다.
- **반영:** Glossary SmoothEngine 3 주의문 `g_smoothengine_caveat`(6개 언어)에 “120Hz에서 48fps 바로 아래·26.6fps 근처는 최근 24장 평균으로 판단하고, 켜면 ‘간격 고르게’가 함께 켜집니다(상류 PR #54, 2026-12-24, OPD2515 미측정)”를 추가했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·`s_whats_new_2`·`s_credit_text`·릴리스 노트에 기록했습니다. 코드는 복사하지 않았고 상류 고지·라이선스(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`)는 그대로입니다.

### 심층 감사 — 버그 수정 3건 + `VrrTest` v030 회귀

- **① 시계 역행 판정의 뺄셈 오버플로 (`Vrr.batteryStaleKind`·`Vrr.batteryStale`):** 두 함수가 `now - goodAt`을 먼저 계산한 뒤 음수인지 봤습니다. `now`가 `Long.MIN_VALUE`, `goodAt`이 양수처럼 극단적인 값이면 뺄셈이 큰 양수로 넘쳐 **시계 역행이 “갱신 오래됨(5분 초과)”로 잘못 분류**될 수 있었습니다. 이제 `now < goodAt`을 먼저 검사해 오버플로 없이 `BATTERY_AGE_CLOCK`/stale로 판정합니다(`batteryAgeMs`는 기존처럼 `now <= goodAt`이면 0). `VrrTest`에 `Long.MIN_VALUE`/`Long.MAX_VALUE` 경계 회귀를 추가했습니다.
- **② 새 엔진 이동 실패 시 직전 엔진 파일 유실 (`Packs.take`):** 기존 엔진을 `engine-before.dll`로 옮긴 뒤 새 엔진을 `engine.dll` 자리에 옮기다 `IOException`이 나면, 예외만 위로 던지고 **`engine.dll`은 사라진 채** 메모리의 `pack`은 옛 엔진을 가리키고 `before`도 `engine-before.dll`을 가리켜 다음 재시작 시 내장 엔진으로 폴백되고 복구 파일이 고아가 될 수 있었습니다. 이제 실패 시 `engine-before.dll`을 `engine.dll`로 되돌리고 `before`를 이전 값으로 복원합니다(복원까지 실패하면 `before`에 옛 엔진을 남겨 `drop()`이 되돌릴 수 있게 함).
- **③ 직접 만든 엔진을 끌 때 대기 중 신뢰 질문 잔존 (`Packs.custom(false)`):** 서명 확인 대화상자(`Packs.asking`)가 떠 있는 상태에서 사용자가 직접 만든 엔진 허용을 끄면 `asking`이 남아 다음 새로 고침에서 다시 “믿고 쓰기” 대화상자가 뜨고, 그 버튼을 눌러도 `custom()`이 꺼져 있어 `take()`가 거부하며 문제 메시지만 남겼습니다. 이제 `custom(c, false)`가 `asking = null`로 대기 질문을 함께 취소합니다.
- **전수 점검:** `Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`Pack.java`·`Packs.java`·`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`를 다시 점검했고 위 항목 외 새 결함은 발견되지 않았습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한(1.25×/1.2×) 유지.

### 버전·문서

- `Vrr.VERSION_CODE = 30`, `Update.VERSION = "0.3.0"`(`USER_AGENT = SmoothOS/0.3.0`), `AndroidManifest.xml` versionCode 30 / versionName 0.3.0, `tools/test.sh` 기대값 30.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_caveat`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.3.0 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,672 checks**(v0.3.0 회귀 116건 추가), `api check ok (minSdk 31)`(10,339개 참조/104클래스, API 31 초과 0), `api_check_test.py` 5 tests OK, `devices_test.py` 9 tests OK, 다국어 문장 쌍·`FeedbackTest`·frame probe OK.

### 정직한 한계

- OPD2515 실기기에서는 여전히 검증하지 않았습니다. Doctor 4번 행·상세 다이얼로그의 배터리 만료 사유 표시(`batteryStaleKind`·`batteryStaleAgeMs`·5인자 `thermalPauseLine`), `Packs.take` 복구, `Packs.custom(false)`의 `asking` 정리는 JVM 테스트·코드 점검·컴파일 기준입니다.
- 상류 PR #54의 48fps·26.6fps 기준 근처 동작과 47.9/26.6fps 표 수치는 상류 PR 기록(Retroid Pocket Duo 시험)이며 OPD2515에서 측정하지 않았습니다.

## 0.2.9 (2026-12-28)

`v0.2.8` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 29). 이번 버전은 배터리 온도가 5분 넘게 갱신되지 않아 만료됐을 때 단순 `미확인` 대신 **`갱신 오래됨(5분 초과 · 마지막 성공 N분 전)`**처럼 원인을 함께 보여 주도록 진단·통합 보고서·120Hz 페이지의 배터리 줄을 보강했고(`Broker.status`의 `batteryTempStaleKind`·`batteryTempAgeMs`, `Vrr.batteryStaleKind`·`batteryStaleText`·`batteryStaleKo`·`batteryLine`), 자체 발굴로 **해외 ColorOS 17 대응 모듈 OShin v17.1.3955**의 “동영상 재생 중 30/60Hz 잠금·고온 제한(高温限速), 최고 주사율을 잠글 때 최저 주사율도 함께 조정하면 자동 하락이 줄어듦”을 120Hz 투표 안내(`s_vote_note`, 6개 언어)에 더했으며, 심층 감사로 **비동기 dumpsys 폴백 예약이 거부될 때 5분이 안 지난 정상 온도까지 즉시 지우던 `Broker.readBatteryTempC`**와 **연결이 끊긴 브로커의 캐시된 마지막 상태 번들을 읽던 `MainActivity`(`refreshSmooth`·`reportInputs`·`refresh`)**를 고쳤습니다. 새 권한은 없습니다(권한 9개 유지).

### 배터리 온도 만료 사유 정직 표시 (v0.2.9)

- **문제:** `v0.2.8`은 배터리 온도가 5분 넘게 갱신되지 않으면 직전 온도를 `NaN`/`미확인`으로 만료시켰지만, 화면과 보고서에는 “미확인”만 보여 왜 확인할 수 없는지(센서를 아예 못 읽었는지, 읽었던 값이 오래돼 만료됐는지) 알 수 없었습니다.
- **만료 사유 판정:** `Vrr.BATTERY_AGE_OK(0)`·`BATTERY_AGE_OLD(1)`·`BATTERY_AGE_CLOCK(2)` 상수와 순수 헬퍼 `Vrr.batteryStaleKind(now, goodAt, maxAgeMs)`·`Vrr.batteryAgeMs(now, goodAt)`를 추가했습니다. 성공 기록이 없는(한 번도 못 읽은) 경우는 사유 없는 0, 마지막 성공이 5분 이상 전이면 1(`갱신 오래됨`), 단조 시계가 뒤로 가면 2(`갱신 시각 역행`)입니다.
- **문구:** 6개 언어 `s_battery_stale_reason`(“갱신 오래됨(5분 초과 · 마지막 성공 %1$d분 전)”)·`s_battery_stale_clock`(“갱신 시각 역행으로 만료(기기 시계가 뒤로 감)”)과 `Vrr.batteryStaleText(kind, ageMs)`(6개 언어)·`Vrr.batteryStaleKo(kind, ageMs)`(진단용 한국어 고정)를 추가했습니다. 분은 내림이고 최소 1분으로 표시합니다.
- **Broker:** `Broker.readBatteryTempC()`가 만료 시 `batteryGoodAt`(마지막 성공 시각)을 0으로 지우지 않고 남겨, `Broker.status()`가 `batteryTempStaleKind`·`batteryTempAgeMs`를 함께 보고합니다. 온도가 신선하면 기존과 같이 `batteryTempC`·`batteryTempSource`만 깔끔하게 보입니다.
- **표시:** `Vrr.batteryLine(tempC, source, staleKind, staleAgeMs)`는 **신선한 값이면 기존 `batteryLine(tempC, source)`과 완전히 같은 한 줄**(“배터리 31.5°C · 읽기 출처: sysfs”)을, 만료된 값이면 “배터리 미확인 · 갱신 오래됨(5분 초과 · 마지막 성공 7분 전)”을 돌려줍니다. `ColorOs.readBatteryTempC`가 브로커의 만료 사유를(자체 broadcast 읽기도 실패했을 때) `batteryStaleKind`/`batteryStaleAgeMs`에 기억하고, `ColorOs.diagnoseLocked`의 “- 배터리:”·“- 보간 프로그램 배터리 온도:”·발열 일시 중단 줄, `Vrr.stateReport`의 통합 보고서 배터리 줄, `MainActivity` 120Hz 페이지의 배터리 줄에 반영됩니다. `reportInputs()`가 `StatusIn.batteryStaleKind`/`batteryStaleAgeMs`를 채웁니다.

### 자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사)

- **출처:** [newreleases.io의 suqi8/OShin v17.1.3955(3955) 릴리스](https://newreleases.io/project/github/suqi8/OShin/release/v17.1.3955%283955%29) (2026-12-27) — “本版适配 ColorOS 17”. 변경 내역 중 ‘后台与刷新率’ 항목에 “锁定最高刷新率时同步调整最低帧率，减少自动降刷”(최고 주사율을 잠글 때 최저 프레임도 함께 조정해 자동 하락 감소), “支持最高刷新率和高温限速相关设置，165 Hz 仍需设备支持”, “可调整高温降亮度和视频播放时的 30/60 Hz 锁帧行为”(동영상 재생 중 30/60Hz 잠금·고온 제한).
- **반영:** 120Hz 투표 안내 `s_vote_note`(6개 언어)에 “ColorOS 17은 동영상 재생 중 30/60Hz 잠금과 고온 제한으로 주사율을 더 내릴 수 있고, 최고 주사율을 잠글 때는 최저 주사율도 함께 맞춰야 자동 하락이 줄어듭니다(해외 ColorOS 17 대응 모듈 OShin v17.1.3955 변경 내역, OPD2515 미측정)”를 추가했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README·`s_whats_new_2`·`s_credit_text`·릴리스 노트에 기록했습니다. 165Hz는 기기 지원이 필요하다는 점과 OPD2515 미측정도 정직하게 적었습니다.

### 심층 감사 — 버그 수정 2건 + `VrrTest` v029 회귀

- **① 폴백 예약 거부 시 직전 정상 온도 즉시 삭제 (`Broker.readBatteryTempC`):** 비동기 `dumpsys battery` 폴백 예약(`asks.execute`)이 거부(`RuntimeException`/`Error`)되면 `catch`가 `batteryTempC = NaN`·`batteryTempSource = ""`·`batteryGoodAt = 0`으로 덮어써, **몇 초 전에 성공한 정상 온도까지 즉시 미확인**이 되고 발열 자동 일시 중단이 조기에 풀릴 수 있었습니다(v0.2.7의 “폴백 실패는 직전 정상 온도 유지”와 모순). 이제 예약 거부 시 `batteryDumpPending`만 풀고 직전 정상 온도·출처·성공 시각을 그대로 두어, v0.2.8의 5분 만료 규칙을 정상적으로 따릅니다.
- **② 연결이 끊긴 브로커의 캐시된 마지막 STATUS 번들 읽기 (`MainActivity.refreshSmooth`·`reportInputs`·`refresh`):** `Link.statusCached()`는 브로커가 죽은 뒤에도 최대 700 ms(또는 다음 조회 전까지) 마지막 번들을 돌려줍니다. `MainActivity` 세 곳이 이를 연결 여부와 무관하게 읽어, **끊긴 직후 낡은 재투표 통계·백오프·엔진 안내·상태 전환 이벤트(`observeEvents`)·통합 보고서 백오프**가 보이거나 기록될 수 있었습니다(v0.2.8의 `ColorOs.thermalPausedNow` 수정과 같은 계열). 이제 `Link.alive()`일 때만 읽습니다.
- **③ 배터리 만료 사유 회귀:** `VrrTest` `v029()`에 `batteryStaleKind` 경계(성공 기록 없음·음수/Long.MIN_VALUE·299,999ms 신선·정확히 300,000ms 만료·300,001ms 만료·시계 역행·Long.MAX_VALUE 오버플로 없음·maxAge 0/1ms), `batteryAgeMs`(-1·0·음수 클램프·경계), `batteryStaleText`/`batteryStaleKo`(6개 언어 문구·분 내림·최소 1분·시계 역행 구분·영어 UI에서도 한국어 진단), `batteryLine` 4-인자(신선하면 기존 문구와 동일·만료·시계 역행·범위 밖·사유 없는 미확인), `stateReport`(StatusIn의 만료 사유 표시·신선한 값은 깔끔·사유 없는 미확인·시계 역행) 검사를 추가했습니다.
- **전수 점검:** `Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`Pack.java`·`Packs.java`·`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`를 다시 점검했고 위 항목 외 새 결함은 발견되지 않았습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한(1.25×/1.2×) 유지.

### 버전·문서

- `Vrr.VERSION_CODE = 29`, `Update.VERSION = "0.2.9"`(`USER_AGENT = SmoothOS/0.2.9`), `AndroidManifest.xml` versionCode 29 / versionName 0.2.9, `tools/test.sh` 기대값 29.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_vote_note`·`s_credit_text` 이력·`s_battery_stale_reason`·`s_battery_stale_clock`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.9 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,556 checks**(v0.2.9 회귀 146건 추가), `api check ok (minSdk 31)`(10,336개 참조/104클래스, API 31 초과 0), `api_check_test.py` 5 tests OK, `devices_test.py` 9 tests OK, 다국어 문장 쌍·`FeedbackTest`·frame probe OK.

### 정직한 한계

- OPD2515 실기기에서는 여전히 검증하지 않았습니다. 배터리 만료 사유 표시(`batteryTempStaleKind`·`batteryTempAgeMs`·`Vrr.batteryStaleKind`·`batteryStaleKo`), `Broker.readBatteryTempC` 폴백 예약 거부 수정, `MainActivity`의 `Link.alive()` 상태 번들 확인은 JVM 테스트·코드 점검 기준입니다.
- ColorOS 17의 동영상 재생 30/60Hz 잠금·고온 제한·최고/최저 주사율 동시 조정은 해외 OShin v17.1.3955 변경 내역의 기록이며 OPD2515에서 측정하지 않았습니다.

## 0.2.8 (2026-12-28)

`v0.2.7` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 28). 이번 버전은 **배터리 온도 캐시 수명(stale) 안전 가드와 정직 표시**를 넣었고(`Broker.batteryGoodAt`·`Vrr.BATTERY_STALE_MS`·`Vrr.batteryStale`·`Vrr.freshBatteryTemp`, 5분 넘게 갱신 실패 시 NaN/미확인으로 만료), 자체 발굴로 **상류 engine-3 릴리스(커밋 `6f69420`)의 움직이는 물체 주변 조각·가는 선 감소와 빠른 화면 회전 시 난간 같은 밝고 가는 것 유지**를 Glossary SmoothEngine 3 핵심(`g_smoothengine_core`, 6개 언어)에 더했으며, 심층 감사로 **테마 전환·시스템 라이트/다크 변경 시 창 배경·시스템 막대 아이콘 갱신 누락(`MainActivity.applyWindowTheme`·`onConfigurationChanged`)**과 **보간 프로그램 연결이 끊긴 뒤에도 캐시된 `thermalPaused`를 믿던 `ColorOs.thermalPausedNow`**를 고쳤습니다. 새 권한은 없습니다.

### 배터리 온도 캐시 수명(stale) 안전 가드 · 정직 표시 (v0.2.8)

- **문제:** `v0.2.7`에서 `dumpsys battery` 폴백 실패가 직전 유효 온도를 NaN으로 덮지 않고 유지하도록 고쳤지만, 읽기 실패가 오래(예: 5분 이상) 이어져도 그 값이 최신인 것처럼 남아 과열 일시 중단을 붙잡거나 반대로 낡은 온도를 최신으로 보여 줄 수 있었습니다.
- **마지막 성공 시각 기록:** `Broker.readBatteryTempC()`에 `batteryGoodAt`(마지막 정상 읽기의 `elapsedRealtime`)을 기록합니다. sysfs 성공·비동기 `dumpsys battery` 폴백 성공(-40~100°C) 모두 성공 시각을 갱신하고, 실행기 거부 경로는 0으로 되돌립니다.
- **5분 만료:** `Vrr.BATTERY_STALE_MS = 5 * 60 * 1000`(5분)과 순수 헬퍼 `Vrr.batteryStale(now, goodAt, maxAge)`·`Vrr.freshBatteryTemp(tempC, now, goodAt, maxAge)`를 추가했습니다. `goodAt <= 0`(성공 기록 없음)·`age >= 5분`·단조 시계가 뒤로 간 경우(`age < 0`)를 만료로 보고, `readBatteryTempC()`가 20초 캐시 확인보다 먼저 만료를 검사해 `batteryTempC = NaN`·출처 `""`·`batteryGoodAt = 0`으로 정직하게 만듭니다. `Vrr.thermalPaused`는 NaN 온도에서 일시 중단을 풀지(재개 조건) 않으므로, 만료된 온도는 과열 일시 중단을 영원히 붙잡지 않습니다.
- **STATUS 번들도 정직하게:** `Broker.status()`가 `freshBatteryTemp(...)`로 만료된 값을 `batteryTempC = NaN`·`batteryTempSource = ""`로 보고하고, 온도가 만료됐으면 `thermalPaused`를 `false`로 보고합니다(다음 tick을 기다리지 않고도 낡은 상태·거짓 일시 중단이 보이지 않음). 기존 20초 캐시·비동기 폴백은 그대로 유지합니다.
- **표시:** 발열 자동 일시 중단 안내·진단·통합 보고서·Doctor 4행은 기존 `Vrr.batteryTempText`/`Vrr.batteryLine`/`Vrr.thermalPauseLine` 경로로 NaN을 `미확인`으로 표시하며, `ColorOs.readBatteryTempC`는 브로커가 만료 NaN을 주면 기존처럼 sticky broadcast 폴백을 사용합니다.

### 자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사)

- **출처:** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases)의 **engine-3 Pre-release**(2026-12-28 07:21 UTC, 커밋 `6f69420`) 릴리스 노트: “0.24부터 움직이는 물체 주변에 조각과 가는 선이 더 보이던 장면을 틀린 움직임을 덜 뽑고, 움직임이 갈리는 테두리는 따로 그려 섞음”, “화면을 빠르게 돌릴 때 난간처럼 밝고 가는 것이 지워지던 것을 줄임”, “빠르게 튀는 불꽃은 0.23보다 흐림”(일반판 파일은 PC 시험만, Retroid Pocket Duo 전용 엔진 5는 60→120·30→60 확인).
- **반영:** Glossary SmoothEngine 3 핵심(`g_smoothengine_core`, 6개 언어)에 위 개선(engine-3, 0.24, 6f69420 표기)을 추가했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README·`s_whats_new_2`·`s_credit_text`에 기록했고, 상류 고지·라이선스(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`)는 그대로입니다. 같은 검색에서 상류 최신 공개판은 여전히 0.25(2026-12-27, `2eb63c9`)이고 engine-3는 Pre-release로 확인됐습니다. OPD2515에서 화질은 측정하지 않았습니다.

### 심층 감사 — 버그 수정 2건 + 필수 가드 + `VrrTest` v028 회귀

- **① 테마 전환·시스템 라이트/다크 변경 시 창 배경·시스템 막대 아이콘 갱신 누락 (`MainActivity`):** 테마 라디오를 바꾸거나 백업을 복원하면 `Ui.applyTheme(this)`만 불러 정적 view 색만 바뀌고 **창 decor 배경과 시스템 막대 아이콘 밝기(appearance)**는 이전 테마 그대로였습니다. 어두운 테마에서 밝은 테마로 바꾸면 새 검은 글씨가 이전 검은 배경 위에 그려져 읽기 어려울 수 있었고, `uiMode`가 `configChanges`에 있어 `onConfigurationChanged`로 들어오는 **시스템 라이트/다크 변경**은 아예 `applyTheme`을 부르지 않아 앱이 열려 있는 동안 테마를 따라가지 않았습니다. `MainActivity.applyWindowTheme()`을 추가해 `Ui.window(this)`(테마 적용·decor 배경·시스템 막대 아이콘 appearance) 뒤 onCreate와 같은 edge-to-edge 투명 막대(`setStatusBarColor(0)`·`setNavigationBarColor(0)`)를 유지하도록 하고, `onCreate`·테마 라디오 리스너·`applyBackup`·`onConfigurationChanged`에서 부르게 했습니다. `onConfigurationChanged`는 `Ui.light`가 바뀐 경우에도 `build()`·`refresh()`로 다시 그립니다.
- **② 연결이 끊긴 브로커의 캐시된 `thermalPaused`를 믿던 문제 (`ColorOs.thermalPausedNow`):** `thermalPausedNow`는 `Link.statusCached(null)`의 `lastStatus` 번들을 연결 여부와 상관없이 읽었습니다. 브로커가 죽은 직후(또는 다음 STATUS 조회가 끝나기 전)에는 마지막 번들이 남아 있어 화면·Doctor 4행에 낡은 “발열 일시 중단 중” 상태가 보일 수 있었습니다. 이제 `Link.alive()`일 때만 브로커 상태를 사용하고, 아니면 앱 자체 배터리 온도의 40°C 임계값(`Vrr.thermalPaused(true, false, batteryTempC)`)으로 판정합니다.
- **③ 배터리 stale 가드 회귀:** `VrrTest` `v028()`에 `Vrr.batteryStale`·`Vrr.freshBatteryTemp` 경계(성공 기록 없음·음수 goodAt·299,999ms 신선·정확히 300,000ms 만료·300,001ms 만료·단조 시계 역행·-40/100 경계·범위 밖·NaN·만료 시 NaN·`thermalPaused(true,true,NaN)`이 false로 풀림) 회귀를 추가했습니다.
- **전수 점검:** `Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`Pack.java`·`Packs.java`·`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`를 다시 점검했고 위 항목 외 새 결함은 발견되지 않았습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한(1.25×/1.2×) 유지.

### 버전·문서

- `Vrr.VERSION_CODE = 28`, `Update.VERSION = "0.2.8"`(`USER_AGENT = SmoothOS/0.2.8`), `AndroidManifest.xml` versionCode 28 / versionName 0.2.8, `tools/test.sh` 기대값 28.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_core`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.8 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,410 checks**(v0.2.8 회귀 87건 추가), `api check ok (minSdk 31)`(10,307개 참조/104클래스, API 31 초과 0), `api_check_test.py` 5 tests OK, `devices_test.py` 9 tests OK, 다국어 문장 쌍·`FeedbackTest`·frame probe OK.

### 정직한 한계

- OPD2515 실기기에서는 여전히 검증하지 않았습니다. 배터리 온도 5분 만료 가드와 `ColorOs.thermalPausedNow`의 `Link.alive()` 확인은 JVM 테스트·코드 점검 기준, 테마 전환·시스템 라이트/다크 변경 시 창 배경·시스템 막대 갱신(`MainActivity.applyWindowTheme`·`onConfigurationChanged`)은 PC 컴파일·정적 API 31 검사 기준입니다.
- engine-3 릴리스의 조각·난간 개선과 빠른 불꽃이 0.23보다 흐려지는 한계는 상류 릴리스 노트 기록이며 OPD2515에서 화질·GPU 시간을 측정하지 않았습니다.

## 0.2.7 (2026-12-28)

`v0.2.6` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 27). 이번 버전은 **화질과 지연 카드의 GPU 상태 1줄을 탭하면 SmoothEngine 3 도움말(Glossary `smoothengine`)이 바로 열리도록 연결**했고, 자체 발굴로 **철망·타일 같은 촘촘히 반복되는 무늬와 아주 작고 빠른 물체의 보간 한계**를 Glossary에 더했으며, 심층 감사로 **`Vrr.belowTopSetting` 특수값 1 오탐·`Vrr.eventDetail` 영하 온도·`Live` watch 빈 줄·`Broker` 배터리 폴백** 네 가지를 고쳤습니다. 새 권한은 없습니다(권한 9개 유지).

### GPU 1줄 탭 → SmoothEngine 3 도움말 (v0.2.7, 새 권한 없음)

- **어디에:** `MainActivity.picture()`의 화질과 지연 카드 맨 위 `gpuLine`(v0.2.6에서 추가한 GPU 상태 1줄)에 `OnClickListener`를 붙여, 탭하면 기존 Glossary의 `smoothengine` 상세 다이얼로그(`Glossary.name`·`Glossary.body` — 상류 Adreno 4종 검증 범위, GPU 90% 부하 시 Reduced size 권장, 폭발·빠른 불꽃 한계, 새 반복 무늬 주의, GPL-3.0-or-later + 출처 예외 고지)가 바로 열립니다.
- **터치·접근성·시각:** `TextView`를 클릭·포커스 가능하게 하고 `setMinHeight(48dp)`·`setMinimumHeight(48dp)`·상하 8dp 패딩으로 **48dp 터치 영역**을 확보했으며, `Ui.press(0, Ui.FIELD, 10)` 배경으로 **테마 리플과 포커스 링**(순수 흰/검 모노크롬)을 유지합니다. `setContentDescription`에 상태 문구 + `SmoothEngine 3` + `s_glossary_help`(“용어 설명 보기”, 6개 언어)를 넣고, `refreshSmooth()`가 매초 문구가 바뀔 때만 텍스트와 설명을 함께 갱신합니다(`gpuDesc(String)`).
- **데이터·권한:** 문구는 v0.2.6과 같이 `ColorOs.gpuSnapshot()` 캐시만 읽어(`Vrr.gpuLine`, 6개 언어 `s_gpu_line_in`·`s_gpu_line_out`·`s_gpu_line_unknown`) 메인 스레드에서 EGL을 호출하지 않습니다. 새 권한 없음(권한 9개 그대로). `Glossary.IDS`·`PAGE_TERMS`는 그대로입니다.

### 자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사)

- **출처:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.24**(2026-12-26) “보간 방식을 하나로… 철망이나 타일처럼 촘촘히 반복되는 무늬는 원래 방식이 더 나았습니다”와 PR [#49](https://github.com/qoqoqi/android-frame-interpolation/pull/49)(2026-12-24, “새 보간 방식은 160px 간격의 반복 무늬에서 전보다 조금 나빠진 경우가 있으며, 작고 아주 빠른 물체는 여전히 깨집니다”).
- **반영:** Glossary SmoothEngine 3 주의문(`g_smoothengine_caveat`, 6개 언어) 끝에 “철망·타일처럼 촘촘히 반복되는 무늬는 새 보간 방식에서 이전보다 조금 나빠질 수 있고, 아주 작고 빠른 물체는 여전히 깨질 수 있습니다(상류 CHANGELOG 0.24·PR #49).”를 추가했습니다. GPU 1줄 탭으로 바로 열리는 도움말에 이 주의가 함께 보입니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README·`s_whats_new_2`·`s_credit_text`에 기록했습니다.
- **같은 검색에서:** 상류 최신 공개판은 여전히 **0.25**(2026-12-27, `2eb63c9`, 0.25 배포 파일은 엔진 3)이고 그 뒤 새 커밋·이슈·릴리스는 확인되지 않았습니다. Adreno 512·Mi Pad 4 기능 부족, 업데이트 확인 5초 재시도 등은 이전 버전에서 이미 반영·기록했습니다. OPD2515에서 반복 무늬 화질은 측정하지 않았습니다.

### 심층 감사 — 버그 수정 4건 + `VrrTest` v027 회귀

- **① `Vrr.belowTopSetting` 특수값 1 오탐:** ColorOS의 최고 주사율 특수값 `peak_refresh_rate=min_refresh_rate=1` 전략이 켜져 있으면 `hzValue("1")=1`이 `maxHz*0.9`(120Hz 패널에서 108)보다 작아 **“최고 주사율 미만 설정” 주의(`smoothSubTopNote`)가 잘못 표시**됐습니다. `evaluateDoctor`의 `specialOne` 분기와 같이 `peak==1 && min==1`은 최고 주사율 요청으로 보고 `belowTopSetting`이 `false`를 답하게 고쳤습니다(`peak=1` 단독은 Doctor와 같이 계속 주의).
- **② `Vrr.eventDetail` 영하 배터리 온도 유실:** `Vrr.tempDetail(-5f)`는 `"-5.0"`을 만들지만 `eventDetail` 정규식이 선행 `-`를 거부해, 영하 배터리 온도의 발열 일시 중단/재개 이벤트가 상세를 잃고 `미확인`으로 표시(저장 시에도 상세 소실)되던 문제를 고쳤습니다. 첫 숫자에만 선택적 `-`를 허용합니다(`120.00>-5.0` 같은 두 번째 음수·`--5`는 계속 거부).
- **③ `Live.java` watch 빈 줄로 HUD 스레드 종료:** 표준 입력 watch 스트림에서 공백만 있는 줄은 `split(" ")` 결과가 길이 0 배열이라, `try`의 `s[0]` 접근 예외를 잡은 `catch` 안의 `s[0].equals("HZ")`가 다시 `ArrayIndexOutOfBoundsException`을 내 **watch 스레드가 죽었습니다**(HUD 갱신 중단, stdin EOF 시 `finish()` 미호출). 길이 0인 줄은 건너뛰게 고쳤습니다.
- **④ `Broker` 배터리 폴백 실패가 직전 정상 온도 덮어쓰기:** `dumpsys battery` 폴백이 실패(NaN)하거나 예외가 나면 `batteryTempC`를 `NaN`·출처 `""`로 덮어써, 20초 캐시가 “마지막 정상값 유지”를 약속한 것과 달리 **한 번의 실패로 정상 온도가 사라지고 발열 일시 중단이 조기 해제**될 수 있었습니다. 실패 시 직전 값·출처를 유지하고 성공한 유효값(-40~100°C)만 반영합니다(첫 실패는 NaN 그대로).
- **회귀 테스트:** `VrrTest` `v027()` — `Vrr.VERSION_CODE 27`·백업 export `versionCode 27`, 6개 언어 What's New/credit/`g_smoothengine_caveat`(PR #49·0.24·Adreno·90·GPL-3.0-or-later)·`Glossary.body("smoothengine")`, `belowTopSetting` 특수값 1 경계 5건, `eventDetail` 영하 왕복·음수 두 번째 거부·이벤트 export/parse 왕복, `smoothengine` 페이지 용어 확인. 이전 버전의 What's New 내용 검사는 현재 버전 문구 대신 `s_credit_text` 이력 검사로 옮겼습니다.
- **전수 점검:** `Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`Pack.java`·`Packs.java`·`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`를 다시 점검했고 위 4건 외 새 결함은 없었습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한(1.25×/1.2×) 유지.

### 버전·문서

- `Vrr.VERSION_CODE = 27`, `Update.VERSION = "0.2.7"`(`USER_AGENT = SmoothOS/0.2.7`), `AndroidManifest.xml` versionCode 27 / versionName 0.2.7, `tools/test.sh` 기대값 27.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_caveat`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.7 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,323 checks**(v0.2.7 회귀 62건 추가), `api check ok (minSdk 31)`(10,302개 참조/104클래스, API 31 초과 0), `api_check_test.py` 5 tests OK, `devices_test.py` 9 tests OK, 다국어 문장 쌍·`FeedbackTest`·frame probe OK.

### 정직한 한계

- OPD2515 실기기에서는 여전히 검증하지 않았습니다. GPU 1줄 탭 → SmoothEngine 3 도움말 다이얼로그의 실제 표시·48dp 터치 영역·리플/포커스 링·TalkBack(`contentDescription`)·6개 언어 문구는 PC JVM 테스트·컴파일·정적 API 31 검사 기준입니다.
- 철망·타일 반복 무늬 주의는 상류 CHANGELOG 0.24·PR #49(Retroid Pocket Duo, 160px 반복 무늬 시험)의 기록이며 OPD2515에서 측정하지 않았습니다. 심층 감사 4건도 JVM 테스트·코드 점검 기준입니다.

## 0.2.6 (2026-12-28)

`v0.2.5` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 26). 이번 버전은 **화질과 지연 카드에 GPU 상태 1줄을 캐시 전용으로 연결**해 보고서를 복사하기 전에도 기기가 상류 검증 범위(스냅드래곤/Adreno 4종) 계열인지·비검증 GPU인지·미확인인지 한눈에 보고 **GPU 90% 부하 시 Reduced size 권장 팁**으로 이어지게 했고(새 권한 없음, `ColorOs.gpuSnapshot()` 캐시만 읽기 — 메인 스레드 EGL 호출 없음, 6개 언어 `s_gpu_line_in`·`s_gpu_line_out`·`s_gpu_line_unknown`), **해외 ColorOS 17 실사용 보도에서 최고 주사율 유지 시 배터리 약 5~10% 추가 소모 주의를 자체 발굴로 반영**했으며, **GPU 범위 판정(QTI/qcom·Unknown SoC)과 보고서 GPU 줄 96→112자 제한을 고친 심층 감사**를 담았습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한 유지.

### 화질과 지연 카드 GPU 상태 1줄 (v0.2.6, 새 권한 없음·캐시 전용)

- **어디에:** `MainActivity.picture()`의 **화질과 지연 카드 맨 위**(접이식 설정 밖)에 `gpuLine` 표시를 추가했습니다. 앱을 열면 `refreshSmooth()`가 매초 `ColorOs.gpuSnapshot()`의 캐시만 읽어(`Vrr.gpuLine`, 6개 언어) 갱신합니다. **메인 스레드에서 EGL을 호출하지 않습니다** — EGL 조회는 이전과 같이 진단 워커(`ColorOs.gpuInfo`→`probeGpuRenderer`)에서만 프로세스당 한 번 실행됩니다.
- **문구(6개 언어):** `s_gpu_line_in`(상류 검증 범위와 같은 제조사 계열 — 같은 기기라는 뜻은 아님), `s_gpu_line_out`(범위 밖이라 미검증), `s_gpu_line_unknown`(계열인지 미확인)에 모두 **“GPU 부하가 90% 부근이면 해상도 줄여 처리(Reduced size)나 게임 그래픽 설정 낮추기를 권장”**(문자열은 `Lang.f` 형식용으로 `90%%`) 팁을 붙였습니다. 표시가 비면 `미확인`(`s_doc_state_unknown`)으로 채우고, 제어문자 정리·112자 축약 뒤 `Vrr.mask` 안전한 한 줄입니다.
- **데이터:** 앱 시작 직후에는 `Build.SOC_MANUFACTURER`/`SOC_MODEL`(API 31)만으로 SoC 계열을 판단하고, 진단 워커가 채운 EGL `GL_RENDERER` 캐시와 엔진 Vulkan GPU 줄(`Broker` STATUS `gpu`)이 있으면 GPU 이름까지 표시합니다. 보고서(`reportInputs`)와 같은 캐시입니다.

### 자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사)

- **출처:** 해외 실사용 기사 [一加15T的165Hz日常只跑120：一行ADB命令解锁，重启自动还原](https://post.smzdm.com/p/ak8orrwr/) (什么值得买, 2026-12-20, ColorOS 17.0.1.200 OnePlus 15T 실측) — `service call oplusscreenmode 4 i32 1 i32 7` 전역 165Hz 투표를 유지하면 **“亮屏续航通常多消耗约5%～10%”**(화면 켠 상태 배터리 소모 약 5~10% 증가), “手离开屏幕约2.5秒会降回60Hz省电，碰一下立刻回到165”, “切换App的过渡动画会短暂闪回120Hz”, “别用140级强锁指令(发热·烧屏 위험)”. 같은 검색에서 qoqoqi 최신 공개판은 여전히 0.25(0.19 릴리스 2026-12-22 포함, 0.25 이후 새 커밋·이슈는 확인되지 않음)임을 다시 확인했습니다.
- **반영:** 새 주의점은 배터리 소모입니다. 120Hz 투표 안내(`s_vote_note`, 6개 언어) 끝에 “최고 주사율을 계속 유지하면 화면 켠 상태 배터리가 약 5~10% 더 빨리 줄 수 있습니다(해외 OnePlus 15T·ColorOS 17 실측 보도, OPD2515 미측정).”를 추가했습니다. 나머지(TouchIdle ~2.5초 강하·전환 애니메이션 90 우선순위·140레벨 강제 잠금 경고)는 이미 `docs/COLOROS.md`·앱 안내에 있어 문서에 다시 기록만 했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README·릴리스 노트에 기록했습니다. 코드는 복사하지 않았고 상류 고지(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`)는 그대로입니다.

### 심층 감사 — GPU 범위 판정(QTI/qcom·Unknown SoC)·보고서 112자 (버그 수정)

- **`Vrr.gpuScope`가 QTI/qcom 스냅드래곤을 “범위 밖”으로 잘못 분류:** v0.2.5는 GPU를 못 읽었을 때 SoC 문자열에 `qualcomm`/`snapdragon`이 있어야만 같은 계열로 봤는데, Qualcomm 기기의 `ro.soc.manufacturer`는 `QTI`(또는 `qcom`)인 경우가 많아 스냅드래곤 기기가 **비검증 GPU로 표시**될 수 있었습니다(재현: `Vrr.gpuInfo(null,null,"QTI","SM8650")` → scope 0). 이제 `qti`/`qcom`과 Snapdragon 모델 번호(`SM8650`·`SDM845`·`MSM8998`·`APQ8084`·`QCS6490` 같은 `sm|sdm|msm|apq|qcs`+3~4자리)를 같은 계열(1)로 인식합니다.
- **`Unknown` 제조사·모델 조각 처리:** `Build.SOC_MANUFACTURER`/`SOC_MODEL`의 기본값 `Unknown`을 합친 문자열 전체에서만 걸러내서 `SoC Unknown SM8750`·`SoC Qualcomm Unknown`처럼 표시되고 판정이 흔들렸습니다. 이제 제조사·모델을 따로 정리해 `Unknown` 조각을 각각 버립니다.
- **알 수 없는 모델만 남으면 미확인(-1):** 모델 문자열이 `Mystery X1`처럼 어느 제조사인지 알 수 없을 때 v0.2.5는 “범위 밖(0)”이라고 단정했습니다. 이제 Qualcomm이 아님이 확인되는 제조사·모델(MediaTek/MTK/Dimensity/`mt`+숫자, Samsung/Exynos, Google/Tensor, Kirin/HiSilicon, Unisoc, Spreadtrum, Apple, Intel, NVIDIA, Rockchip, Amlogic, Broadcom)만 0으로, 나머지는 미확인(-1)으로 답합니다. GPU 이름이 문자 그대로 `unknown`인 경우도 읽지 못한 것으로 보고 EGL 폴백을 씁니다.
- **보고서 GPU 줄 96→112자:** `Vrr.stateReport`가 `GpuInfo.display`(최대 112자)를 96자에서 잘라 SoC 부분이 잘려 나가던 것을 112자로 맞췄습니다(`Vrr.gpuLine`·보고서 동일).
- **회귀 테스트:** `VrrTest` `v026()`(163검사 추가, 총 16,261검사) — QTI/qcom/SM/SDM/MSM/APQ QTI 판정, Unknown 조각 제거, 미확인(-1) 처리, `gpuLine` 6개 언어·`%` 포맷·112자 축약·줄바꿈 없음, 보고서 112자 유지.
- **전수 점검:** `Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`Pack.java`·`Packs.java`·`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`를 다시 점검했고 위 GPU 판정·보고서 절단 외 새 결함은 없었습니다. `Vrr.clip`/`clipCodePoints`/`clean` 외톨이 서로게이트 퍼징 300,000건 0실패, `Vrr.mask` 멱등성·ReDoS 133종 유지. **권한 9개 그대로.**

### 버전·문서

- `Vrr.VERSION_CODE = 26`, `Update.VERSION = "0.2.6"`(`USER_AGENT = SmoothOS/0.2.6`), `AndroidManifest.xml` versionCode 26 / versionName 0.2.6, `tools/test.sh` 기대값 26.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`s_vote_note`·`s_gpu_line_in`·`s_gpu_line_out`·`s_gpu_line_unknown`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.6 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,261 checks**(v0.2.6 회귀 163건 추가 포함), `api check ok (minSdk 31)`(API 31 초과 0), `api_check_test.py` 5 tests OK, `devices_test.py` 9 tests OK, 443+개 다국어 문장 쌍, `FeedbackTest` OK, frame probe OK.

### 정직한 한계

- OPD2515 실기기에서는 여전히 검증하지 않았습니다. 화질과 지연 카드 GPU 1줄의 실제 표시(앱 시작 시 SoC만 보이다가 진단 워커의 EGL 조회·엔진 Vulkan 줄로 갱신되는 흐름)와 360dp/태블릿 가로 줄바꿈·TalkBack·6개 언어 문구, `s_vote_note` 배터리 주의 문구는 PC JVM 테스트·컴파일·정적 API 31 검사 기준입니다.
- 최고 주사율 유지 시 배터리 +5~10%는 해외 기사(OnePlus 15T, ColorOS 17) 보도이며 OPD2515에서 측정하지 않았습니다. 일반판 SmoothEngine 3의 화질·GPU 시간(+0.3~0.5ms/프레임)은 상류 PC 측정치이고 상류 검증 기기는 스냅드래곤(Adreno) 4종뿐입니다.

## 0.2.5 (2026-12-28)

`v0.2.4` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 25). 이번 버전은 **진단 요약·통합 120Hz 상태 보고서에 GPU/렌더러 1줄을 추가**해 상류 검증 범위(스냅드래곤/Adreno 4종)와 비교하기 쉽게 했고(새 권한 없음, 실패 시 조용히 `미확인`), **상류 v0.25 README의 'GPU를 거의 다 쓸 때(약 90%)는 오히려 느려질 수 있음' 주의를 자체 발굴로 반영**했으며, **`Feedback.address` 한 줄 긴 꼬리 7,500자 초과와 `Lang.told(null)` 경로를 고친 심층 감사**를 담았습니다. 권한 9개 유지, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한 유지.

### GPU 정보 1줄 — 진단 요약·통합 상태 보고서 (v0.2.5, 새 권한 없음)

- **데이터 우선순위:** ① 엔진이 이미 보내는 Vulkan GPU 줄(`GPU: <deviceName>, Vulkan ..., driver ...`; `Broker.gpu`를 STATUS 번들에 `gpu` 키로 추가 — `Broker.java`), ② 없으면 가벼운 EGL/GLES `GL_RENDERER` 조회(`ColorOs.probeGpuRenderer`, 프로세스당 한 번·백그라운드 전용·`try/catch(Throwable)`·실패는 빈 문자열로 캐시), ③ SoC는 `Build.SOC_MANUFACTURER` / `Build.SOC_MODEL`(API 31, 항상 동기). 셋 다 없거나 `unknown`이면 표시는 `미확인`, 분류는 미확인.
- **표시(`Vrr.gpuInfo`·`Vrr.gpuScope`, 순수 Java):** `Adreno (TM) 830 · SoC Qualcomm SM8750`처럼 정리·축약(이름 64자·전체 112자, 제어문자 제거)하고, GPU 이름에 `adreno`가 있으면 **같은 제조사 계열(1)**, 다른 GPU면 **범위 밖(0)**, GPU를 못 읽으면 SoC로 판단(`qualcomm`/`snapdragon` → 1, 다른 SoC → 0), 둘 다 없으면 **미확인(-1)**.
- **통합 보고서(`Vrr.stateReport`, 6개 언어):** `Vrr.StatusIn`에 `gpu`·`gpuScope`를 추가하고 기기 환경 다음 줄에 `s_report_gpu_in`(같은 계열 — 같은 기기라는 뜻은 아니며 상류 0.25에서 Adreno 512·Mi Pad 4는 기능 부족으로 쓸 수 없다고 기록)·`s_report_gpu_out`(범위 밖이라 미검증)·`s_report_gpu_unknown`(상류 검증 범위는 스냅드래곤(Adreno) 4종: Retroid Pocket Nova·Duo, AYN Odin3, Lenovo TB324ZC뿐)을 한 줄로 표시합니다. `Vrr.mask`를 그대로 통과합니다.
- **진단 요약(`ColorOs.diagnoseLocked`, 한국어):** `- GPU: …` 한 줄을 기기 줄 다음에 추가합니다(`Lang.raw(key, 1)`의 한국어 열을 `String.format(Locale.ROOT, …)`로 채워 보고서와 같은 문구 사용).
- **앱 연결(`MainActivity.reportInputs`):** `ColorOs.gpuSnapshot()`(메인 스레드·캐시만, EGL 조회 없음)으로 `in.gpu`·`in.gpuScope`를 채웁니다. EGL 조회는 진단 워커(`ColorOs.gpuInfo`)에서만 실행됩니다.

### 자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사)

- **출처:** [qoqoqi/android-frame-interpolation README.en.md](https://github.com/qoqoqi/android-frame-interpolation/blob/main/README.en.md) v0.25 **Good to know** 절 — “It helps less when a game uses nearly all of the GPU. In a test with the GPU at 90 % and an uneven frame rate, the result was at times slower than the source. Turn on **Reduced size** or lower the graphics settings of the game.” 같은 절은 “It adds latency … about 30 to 40 ms”, “Better not use it in online games.”도 안내합니다.
- **반영:** Glossary `smoothengine` 주의문(`g_smoothengine_caveat`, 6개 언어) 끝에 “게임이 GPU를 거의 다 쓸 때(약 90%에 프레임이 고르지 않음)는 결과가 원본보다 느려질 수 있으니 해상도 줄이기나 게임 그래픽 설정을 낮추세요(상류 v0.25 README 'Good to know').”를 추가했습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·README·릴리스 노트에 기록했습니다. 코드는 복사하지 않았고 상류 고지(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`)는 그대로입니다.

### 심층 감사 — `Feedback.address` 한도 초과·`Lang.told(null)` (버그 수정)

- **`Feedback.address` 한 줄 긴 꼬리 버그:** 주소가 `LONGEST`(7,500자)를 넘을 때 oldest 줄부터 통째로 지워 왔는데, 꼬리가 **개행 없는 한 줄**이면 `line < 0`으로 즉시 반환해 그대로 7,500자를 넘겼습니다(재현: 한 줄 15,000자 꼬리 → 주소 13,835자). 이제 줄을 다 지운 뒤에도 길면 그 줄의 **앞쪽 문자부터 이분 탐색으로 잘라** 새 꼬리만 남기고 `CUT` 표시를 붙입니다(꼬리가 이미 빈 경우는 그대로 반환). `FeedbackTest`에 20,000자 난수 한 줄 꼬리 회귀(길이 ≤ 7,500, head·CUT 유지, 최신 접미사 보존)를 추가했습니다.
- **`Lang.told(null)` NPE 가드:** `MainActivity.told`는 v0.2.3에서 null을 빈 문구로 다뤘지만, 브로커 `message` 번역에 쓰는 `Lang.told(String)`는 `s.replace` 전에 null 검사가 없어 null이면 메인 스레드가 멈출 수 있었습니다. `if (s == null) return "";`를 추가하고 `VrrTest` `v025()`에 회귀를 넣었습니다.
- **전수 점검:** `Vrr.java`(JSON 파서·`patch`/`inspect`·`parseDumpsys`/`parseDisplayDumpsys`/`parseActiveMode`/`parseTimestats`/`serviceResult`·백업·이력·이벤트·`evaluateDoctor`/`docDetailText`/`doctorFixText`/`docRowDialogText`·`stateReport`·`mask`/`maskBizNumbers`·`withAdbSerial`·명령 빌더, 120,000건 임의 문자 퍼징과 `Vrr.mask` 멱등성 120,000건 0차이), `ColorOs.java`(잠금·`apply`/`restore`·투표·앱별·`observeEvents`·`importConfig`/`intOr`·새 GPU 조회), `Broker.java`(`shell`/`engine`/`ask`/`start`/`ended`/`kill`·STATUS `gpu`), `Update.java`, `Pack.java`, `Packs.java`, `Feedback.java`(주소 한도 외 결함 없음), `MainActivity.java`, `Live.java`, `Glossary.java`, `Shortcuts.java`, `SmoothOsTileService.java`를 점검했고 위 두 결함 외 새 결함은 없었습니다. **권한 9개 그대로.**

### 버전·문서

- `Vrr.VERSION_CODE = 25`, `Update.VERSION = "0.2.5"`(`USER_AGENT = SmoothOS/0.2.5`), `AndroidManifest.xml` versionCode 25 / versionName 0.2.5, `tools/test.sh` 기대값 25.
- README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_caveat`·`s_report_gpu_in`·`s_report_gpu_out`·`s_report_gpu_unknown`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.5 agrees in manifest, READMEs, CHANGELOG and Update.java`, `VrrTest` **16,098 checks**(v0.2.5 회귀 151건 추가 포함), `api check ok (minSdk 31)`(API 31 초과 0), `api_check_test.py` 5 tests OK, `devices_test.py` 9 tests OK, 443개 다국어 문장 쌍, `FeedbackTest`(한 줄 꼬리 회귀 포함) OK, frame probe OK.

### 정직한 한계

- OPD2515 실기기에서는 여전히 검증하지 않았습니다. 새 GPU 1줄의 실제 Vulkan 엔진 줄·EGL `GL_RENDERER` 조회·`Build.SOC_*` 값과 360dp/태블릿 가로 줄바꿈·TalkBack은 PC JVM 테스트·컴파일·정적 API 31 검사 기준입니다.
- 일반판 SmoothEngine 3의 화질·GPU 시간(+0.3~0.5ms/프레임)은 상류 PC 측정치이며, 상류 검증 기기는 스냅드래곤(Adreno) 4종뿐입니다.

## 0.2.4 (2026-12-28)

`v0.2.3` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 24). 이번 버전은 **Android 12·13(API 31~33) 보호 창 한계를 진단·통합 보고서·120Hz Doctor 카드에도 1줄로 정직하게 표시**하고, **상류 0.25 README의 기기 검증 한계(Snapdragon/Adreno 4종뿐)를 자체 발굴로 반영**했으며, **이력·이벤트 내보내기 시각 경계 왕복 버그를 수정**한 심층 감사를 담았습니다. `CHANGELOG.md`의 v0.2.3 API 참조 수 오기(`10,148` → `10,149`)도 정정했습니다. 앱·릴리스 노트의 한계 고지를 유지하며, **OPD2515 실기기에서는 여전히 미검증**입니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### Android 12·13 보호 창 한계를 진단·통합 보고서·Doctor 카드에 표시 (v0.2.4)

- **같은 원리를 세 곳으로 연결:** v0.2.3에서 화질과 지연 설정에 넣은 `s_guard_note`(Android 14 이상은 보호 창이 앞에 오면 보간을 잠시 멈추고 원래 화면을 보여 주지만, Android 12·13은 시스템이 알려 주지 않아 검게 보일 수 있음)를 진단 요약·통합 120Hz 상태 보고서·120Hz Doctor 카드에도 연결했습니다.
- **진단 요약(`ColorOs.diagnoseLocked`):** `Build.VERSION.SDK_INT < 34`이면 `- 보호 창(비밀 모드·은행 앱): 미지원 — Android 12·13은 화면 캡처를 막는 창을 시스템이 알려 주지 않아 감지하지 못합니다(검게 보이면 보간을 끄거나 일반 탭 사용; Android 14 이상에서 지원)` 한 줄, Android 14 이상이면 `지원 — …보간을 잠시 멈추고 원래 화면을 보여 줍니다` 한 줄을 남깁니다.
- **통합 보고서(`Vrr.stateReport`, 6개 언어):** `Vrr.StatusIn`에 `sdk`(기기의 `Build.VERSION.SDK_INT`, 0이면 생략)를 추가하고, 기기 환경 다음 줄에 `sdk < 34`이면 `s_guard_limit`, `sdk >= 34`이면 `s_guard_support`를 한 줄 표시합니다. 문장은 `Vrr.mask`를 그대로 통과합니다.
- **120Hz Doctor 카드(`MainActivity`):** Doctor 카드에 `smoothDocGuard` 1줄을 추가해 Android 12·13은 경고색으로 `s_guard_limit`, Android 14 이상은 `s_guard_support`를 표시합니다.
- **6개 언어:** `s_guard_limit`("보호 창(비밀 모드·은행 앱) 미지원: Android 12·13은 화면 캡처를 막는 창을 시스템이 알려 주지 않아 감지하지 못합니다 — 검게 보이면 보간을 끄거나 일반 탭을 쓰세요.")와 `s_guard_support`("보호 창(비밀 모드·은행 앱): Android 14 이상은 그런 창이 앞에 오면 보간을 잠시 멈추고 원래 화면을 보여 줍니다.")를 ko·en·zh-CN·zh-TW·ja·th로 추가했습니다.

### 자체 발굴 (`web_search` 1회 + 공개 GitHub 이슈 확인 — 원리만 참고, 코드 미복사)

- **출처:** [qoqoqi/android-frame-interpolation README.en.md](https://github.com/qoqoqi/android-frame-interpolation/blob/main/README.en.md)의 v0.25 **Devices tested** 표는 네 기기(Retroid Pocket Nova·Duo, AYN Odin3, Lenovo TB324ZC)가 모두 **Snapdragon(Adreno)** 이고 “GPUs of other makers have not been tested”라고 밝힙니다. 같은 저장소의 최신 이슈 [#68](https://github.com/qoqoqi/android-frame-interpolation/issues/68)(2026-12-28 갱신)은 NPU 고스팅·초해상도(SuperScale SPAN/RealPLKSR)·AHB 직접 출력 연구로 **모두 기본 적용 보류**이며, “고해상도로 제출 중일 때 축소 후 복원하면 정보가 손실”된다고 적습니다. 0.25 릴리스 노트도 “지원하지 않는 GPU의 안내 문구는 확인하지 못했습니다”라고 남깁니다.
- **반영:** SmoothEngine 3 용어 설명의 주의(`g_smoothengine_caveat`, 6개 언어)에 “상류 검증 기기는 스냅드래곤(Adreno) 4종뿐이라 다른 GPU 제조사는 미검증입니다.”를 추가해, 보간이 되지 않는 비-Adreno 기기에서 GPU 지원 여부를 의심할 근거를 앱 안에서 바로 보이게 했습니다. OPD2515의 GPU 제조사·지원 여부도 실기기에서 확인하지 않았습니다. 출처를 `docs/COLOROS.md`·`THIRD_PARTY.md`·릴리스 노트에 기록했습니다.

### 심층 감사 — 이력·이벤트 내보내기 시각 경계 왕복 버그 (버그 수정)

- **증상:** `Vrr.exportEvents`는 이벤트 `at`을 `Math.max(0, at)`만 해서 쓰는데, `Vrr.eventFrom`은 `at <= RevoteBackoff.MAX_TIME_MS(253,402,300,799,000)`만 받아들입니다. 따라서 `at`이 그 상한을 넘는 이벤트를 내보내 저장하면 다시 읽을 때 **그 항목이 조용히 사라졌습니다**. `Vrr.exportHistory`도 `at`·`stamp`를 `Long.MAX_VALUE - 1`까지만 받아들이는 `historyFrom`과 달리 `Long.MAX_VALUE`를 그대로 써서 같은 경계에서 스냅샷이 사라졌습니다. 개발 중 경계값 퍼징(무작위 극단 시각 3,000회)에서 왕복 실패가 다수 확인되었습니다.
- **수정:** `Event` 생성자와 `eventJson`이 `at`을 `[0, MAX_TIME_MS]`로, `historyEntryJson`이 `at`·`stamp`를 `[0, Long.MAX_VALUE - 1]`로 정규화합니다(음수 → 0은 기존 동작 유지). 이제 어떤 64비트 시각을 담아도 내보낸 JSON은 그대로 다시 읽혀 같은 항목 수가 돌아오고, 다시 내보내면 같은 JSON이 됩니다(고정점).
- **검증:** `VrrTest` `v024()`에 경계 목록(`Long.MAX_VALUE`·`MAX_TIME_MS+1`·`Long.MIN_VALUE`·`-1` 등)과 고정 시드 200회 왕복 회귀를 추가했습니다. 개발 중 고정 시드 3,000회 극단 시각 퍼징에서도 수정 후 왕복 실패 0건을 확인했습니다.

### 전수 재점검 (v0.2.4)

- **`Vrr.java`:** JSON 파서·`patch`/`inspect`·`parseDumpsys`/`parseDisplayDumpsys`/`parseActiveMode`/`parseTimestats`/`serviceResult`·백업 `parseBackup`/`exportBackup`/`diffBackup`·이력·이벤트·`evaluateDoctor`/`docDetailText`/`doctorFixText`/`docRowDialogText`·`stateReport`·`mask`/`maskBizNumbers`(200,000건 멱등 퍼징 0차이, 사업자번호 선형 스캔 정규식 동등성 200,000건 0차이)·`withAdbSerial`·명령 빌더를 임의 문자·극단 숫자·null 퍼징(파서 150,000건, 상태 보고서 30,000건, Doctor 50,000건)으로 재점검했습니다. 위 시각 경계 외 새 예외·불일치는 발견되지 않았습니다.
- **`ColorOs.java`·`Broker.java`:** 진단 줄 추가 외에 잠금·`exec` 타임아웃·`apply`/`restore`·투표·앱별 지정·`observeEvents`·`importConfig`/`intOr`, 브로커의 `shell`/`engine`/`ask`/`start`/`ended`/`kill`·배터리 폴백·리보트 백오프를 다시 확인했고 새 결함은 없었습니다.
- **`Update.java`·`Pack.java`·`Packs.java`:** 리다이렉트 allowlist·체크섬 필수 경로·ZIP 엔트리 상한(64)·엔진 서명·`engine.txt` 엄격 파싱·임시 파일 정리를 다시 확인했고 새 결함은 없었습니다.
- **`Feedback.java`·`MainActivity.java`·`Live.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`:** 마스킹 일관성·null 가드·HUD 경계·보호 창 감지(SDK 34 이상)·바로가기/타일 스레드 가드·Doctor 카드/배지/필터 갱신을 다시 확인했고, 새 보호 창 안내 줄의 null 가드(`smoothDocGuard`)를 포함해 새 결함은 없었습니다. **권한 9개 그대로, `.github/workflows` 추가 없음, 순수 `#FFFFFF`/`#000000` 배경·접이식 설정·글꼴 배율 상한(1.25×/1.2×) 유지, 테스트 코드에 가짜 토큰 리터럴 없음(런타임 조합).**

### 버전·문서

- `Vrr.VERSION_CODE = 24`, `Update.VERSION = "0.2.4"`(`USER_AGENT = SmoothOS/0.2.4`), `AndroidManifest.xml` versionCode 24 / versionName 0.2.4, `tools/test.sh` 기대값 24.
- README 6종(`README.md`·`README.en.md`·`README.zh-CN.md`·`README.zh-TW.md`·`README.ja.md`·`README.th.md`)의 버전·다운로드 파일명·변경 요약·미검증 항목·변경 이력, `CHANGELOG.md`, `docs/COLOROS.md`, `THIRD_PARTY.md`, `Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` 이력·`g_smoothengine_caveat`·`s_guard_limit`·`s_guard_support`)를 최신화했습니다.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.4 agrees in manifest, READMEs, CHANGELOG and Update.java`, `api check ok (minSdk 31)`(10,165개 참조/103클래스, API 31 초과 0), `api_check_test.py` 5 tests OK, 443개 다국어 문장 쌍, frame probe OK.
- `VrrTest` **15,947검사** 통과(기존 15,254 + 693) — 신규 `v024()`: 6개 언어 What's New/credit·`s_guard_limit`·`s_guard_support`·`g_smoothengine_caveat`(Adreno), `VERSION_CODE 24`·백업 export `versionCode 24`, 보고서 SDK 경계(31·33·34·35·0)와 한 줄·마스킹 유지, 이력·이벤트 극단 시각 왕복·고정점. ReDoS 적대 입력 **133종** 최대 약 50ms, 전체 약 1.1초.
- APK: `SmoothOS-0.2.4.apk`, **기존 키스토어** `/workspace/smoothos-keystore/smoothos-release.jks` 재사용, APK Signature Scheme v3 전용, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`. `assets/engine.txt`는 `number 3`, `assets/live/range.spv`·`assets/legal/{LICENSE,LICENSE-EXCEPTION.md,THIRD_PARTY.md}` 포함.

### 정직한 한계

- **OPD2515 실기기 미검증:** 새 보호 창 안내 1줄(진단 요약·통합 보고서·120Hz Doctor 카드)의 360dp/태블릿 가로 줄바꿈·TalkBack, Android 12·13과 Android 14 이상에서의 실제 표시, 이력·이벤트 시각 정규화는 PC JVM 테스트·컴파일·정적 API 31 검사 기준이며 OPD2515 실기기에서 확인하지 않았습니다.
- 보호 창 보호(`Live.guard`)는 Android 14(API 34) 이상에서만 동작하고 Android 12·13에서는 감지할 수 없습니다(진단·보고서에서 정직하게 안내). Android 14·15 기기에서의 실제 감지 동작도 OPD2515(Android 17)에서 확인하지 않았습니다. 일반판 SmoothEngine 3의 실제 화질·GPU 시간(상류 PC 측정 +0.3~0.5ms/프레임)과 폭발 장면 겹침·빠른 불꽃 제한은 OPD2515에서 측정하지 않았고, 상류 검증 기기는 Snapdragon(Adreno) 4종뿐입니다.
- ReDoS 133종 시간은 PC JVM 결과이고 기기 ART 속도는 별도 측정하지 않았습니다.

## 0.2.3 (2026-12-28)

`v0.2.2` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 23). 이번 버전은 **`Vrr.mask` 멱등성(idempotence) 수정**과 **`tools/` 보조 스크립트 경계값 감사**, **상류 0.25/Engine 2 고지 기반 자체 발굴 1건**, 그리고 `Vrr`·`ColorOs`·`Broker`·`Update`·`Pack`·`Packs`·`Feedback`·`MainActivity`·`Live`의 심층 감사를 담았습니다. 앱·릴리스 노트의 한계 고지를 유지하며, **OPD2515 실기기에서는 여전히 미검증**입니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### `Vrr.mask` 멱등성 수정 (v0.2.3)

- **재마스킹 시 쉼표가 사라지던 비멱등 버그 (버그 수정):** v0.2.2 퍼징에서 `{"api_key": [masked], "secret": ...}`를 다시 마스킹하면 `[masked],`가 값 하나(`NWS+`)로 먹혀 쉼표가 사라지던 문제가 확인되었습니다. 키워드:값 규칙(`token`·`secret`·`password`·`serial` 등)의 값 대안에 **이미 마스킹된 자리표시자(`[masked]`·`[token]`·`[email]`·`[phone]`·`[number]`·`[id]`·`[ip]`·`[mac]`·`[hex]`·`[hash]`·`[webhook]`·`[private-key]`)를 통째로 인식하는 대안을 맨 앞에 추가**해, 뒤따르는 쉼표·마침표·괄호·`&` 등이 보존됩니다.
- **경계가 드러나며 생기던 비멱등 (규칙을 고정점까지 반복):** 한 항목을 마스킹하면 그 옆 글자의 경계(`\b`, `(?<!\d)`, `(?![A-Z0-9])`)가 새로 드러나 이전 규칙이 뒤늦게 맞는 경우가 있었습니다 — `x@y.com123-45-67890`(번호가 이메일 끝을 가림), `aa:bb:cc:dd:ee:ff123-45-67890`(MAC 끝 `\b`가 없음), `123-45-67890https://u:p@h/...`(URL `\b`가 없음) 등입니다. `Vrr.mask`가 **자기 출력에 규칙을 다시 적용해 더 이상 바뀌지 않는 고정점까지** 반복하도록 바꿨습니다(최대 12회, 규칙이 텍스트를 자리표시자로만 바꾸므로 반드시 수렴; 바뀐 것이 없으면 추가 검사는 없음). 각 패스는 기존의 선형 가드를 그대로 쓰므로 **선형 시간**입니다.
- **검증:** 개발 중 구조·문자·유니코드 무작위/경계 퍼징 **380,000건에서 멱등 0차이**, 기존 토큰 마스킹 정확도(짧은 값 유지, 실제 토큰 마스킹) 유지. `VrrTest`에 `v023()` 회귀(신고 사례 `{"api_key": "[masked]", "secret": "..."}` → `{"api_key": [masked], "secret": [masked]}`와 재마스킹 동일, 경계 씨드 12종, 정확도 회귀, 고정 시드 구조·문자 퍼징 9,000건 멱등 0차이)를 추가했고, ReDoS 적대 입력 **4종**을 더했습니다(총 133종).

### `tools/` 보조 스크립트 경계값·예외 처리 감사 (v0.2.3)

- **`tools/feedback/devices.py`:** 설문 답은 낯선 사람이 보내는 CSV입니다. ① **5,000자리 숫자 → `ValueError`**(Python 3.11+ `int()` 4,300자리 제한)로 전체 실행이 중단되던 경로를 `version()`·보간 숫자 파싱 상한으로 막았습니다. ② Python 기본 128 KiB CSV 필드 제한을 넘는 긴 붙여넣기 진단이 `csv.Error`로 죽던 것을 **1 MB 상한**으로 올리고, 읽기 오류(파일 없음·UTF-8 아님·CSV 오류)는 **트레이스백 대신 한 줄 안내**로 끝냅니다. ③ `unpack(None)`·`plain(None)`(짧은 행·빈 칸) 가드, `add()`의 README 표시 누락 시 명확한 `SystemExit`.
- **`tools/api_check.py`:** ① `find_sdk()`가 플랫폼을 문자열로 정렬해 `android-9`가 `android-35`보다 뒤에 오던 문제를 **API 숫자 정렬**로 고쳤습니다. ② 미리보기 SDK의 비숫자 `since`(코드명)에서 `int()`가 죽던 `Api` 파싱을 `api_since()`로 안전하게 처리합니다(클래스/기본 수준으로 대체, 낮은 값으로 숨기지 않음). ③ 깨진 `api-versions.xml`·실행 오류는 트레이스백 대신 안내 후 소스 패턴 검사 결과를 보고합니다. ④ **`tools/api_check_test.py`** 경계 테스트 5건을 추가해 `tools/test.sh`에 넣었습니다.

### 심층 감사 · 자체 발굴 (v0.2.3)

- **`MainActivity` null 엔진 문구 (버그 수정):** 엔진이 보낸 `notes` 번들에 null 문자열이 들어 있으면 `s.startsWith("!")`에서 메인 스레드가 멈출 수 있어(null `Bundle.getString`), `notes()`·`told()`가 null을 빈 문구로 다루게 했습니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.25**(2026-12-27)와 Engine 2 고지는 **캡처가 금지된 창(브라우저 비밀 모드·은행 앱)이 앞에 오면 보간을 쉬고 원래 화면을 보여 주지만, Android 13에서는 이 기능이 동작하지 않는다**(시스템이 금지된 창이 있는지 알려 주지 않아 전처럼 검게 보일 수 있으니 일반 탭을 쓰거나 보간을 끄라고 안내)고 기록합니다. SmoothOS의 `Live.guard`(ScreenCapture `containsSecureLayers`)도 Android 14(API 34) 이상에서만 동작하므로, **화질과 지연 설정에 6개 언어 주의문(`s_guard_note`)** — Android 14 이상은 보호 창에서 보간을 잠시 멈추고 원래 화면을 보여 주지만 Android 12·13은 시스템이 알려 주지 않아 검게 보일 수 있으니 보간을 끄거나 일반 탭을 쓰라는 안내 — 을 넣었습니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·README 6종·릴리스 노트에 기록했습니다.
- **전수 재점검:** `Vrr.java`(마스크·파서·JSON·백업/이력/이벤트·Doctor·명령 빌더·시리얼), `ColorOs.java`(잠금·apply/restore/vote·앱별 주기·진단·이벤트 기준선·importConfig·intOr), `Broker.java`(shell/engine/ask/start/ended/kill·배터리 폴백), `Update.java`(follow/downloadUrl/fetch/install/hand·체크섬), `Pack.java`·`Packs.java`(ZIP 상한·리다이렉트·임시 파일), `Feedback.java`(기기 칸 마스크·주석의 멱등성 설명 갱신), `MainActivity.java`(notes/told/form/credits/picture), `Live.java`(hud·guard·main)를 다시 점검했습니다. 위 항목 외 새 결함은 발견되지 않았습니다. **권한 9개 그대로, `.github/workflows` 추가 없음**, 순수 `#FFFFFF`/`#000000` 배경, 접이식(아코디언) 설정, 글꼴 배율 상한(1.25×/1.2×), 6개 언어 UI 유지.
- **버전·문서:** `Vrr.VERSION_CODE = 23`, `Update.VERSION = 0.2.3`, `AndroidManifest.xml` versionCode 23 / versionName 0.2.3, `tools/test.sh` 기대값 23, README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` v0.2.3 이력·새 `s_guard_note`) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.3 agrees in manifest, READMEs, CHANGELOG and Update.java`, `api check ok (minSdk 31)`(10,149개 참조/103클래스), `api_check_test.py` 5 tests OK, 다국어 문장 쌍, frame probe 등.
- `VrrTest` **15,254검사** 통과(기존 15,167 + 87) — 신규 `v023()`: 6개 언어 What's New/credit v0.2.3 및 이력 유지, `s_guard_note` 6개 언어, `VERSION_CODE 23`·백업 export `versionCode 23`, 마스킹 멱등성(신고 사례·경계 씨드·정확도·퍼징 9,000건). ReDoS 적대 입력 **133종**: PC JVM 최대 약 51ms, 전체 약 1.09초.
- `devices_test.py` 9 tests OK(경계 테스트 1건 추가: 5,000자리 숫자·큰 CSV 필드·NUL/깨진 파일·채움점 없는 README).
- APK: `SmoothOS-0.2.3.apk`, **기존 키스토어 재사용**, APK Signature Scheme v3 전용, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`. APK 안 `assets/engine.txt`는 `number 3`, `assets/live/range.spv`·`assets/legal/{LICENSE,LICENSE-EXCEPTION.md,THIRD_PARTY.md}` 포함(v0.2.3), 권한 9개, versionCode 23 / versionName 0.2.3.

### 정직한 한계

- **OPD2515 실기기 미검증:** 마스킹 고정점 반복의 실제 진단 출력, 새 `s_guard_note` 주의문의 화질과 지연 설정 360dp/태블릿 가로 배치·TalkBack, 엔진 null 문구 가드는 PC JVM 테스트·컴파일·정적 API 31 검사 기준이며 OPD2515 실기기에서 확인하지 않았습니다.
- 보호 창 보호(`Live.guard`)는 Android 14 이상에서만 동작하며 Android 12·13에서는 감지할 수 없습니다(이번에 화면에 정직하게 안내). 일반판 **SmoothEngine 3**의 실제 화질·GPU 시간(상류 PC 측정 +0.3~0.5ms/프레임)과 폭발 장면 겹침·빠른 불꽃 흐림은 상류도 PC 시험만 거쳤고 OPD2515에서는 측정하지 않았습니다.
- ReDoS 133종 적대 입력 시간은 PC JVM 결과이고 기기 ART 속도는 별도 측정하지 않았습니다.

## 0.2.2 (2026-12-28)

`v0.2.1` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 22). 이번 버전은 **`Feedback`·`Pack`·`Packs`·`Update`의 보안·안정성 전수 감사**(마스킹 일관성, ZIP 폭탄 엔트리 상한, 내려받은 엔진의 리다이렉트·체크섬 누락 경로, 임시 파일 정리)와 **상류 동향 자체 발굴 1건**, 그리고 앱 전반의 심층 감사 수정을 담았습니다. 앱·릴리스 노트의 한계 고지를 유지하며, **OPD2515 실기기에서는 여전히 미검증**입니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### 보안 감사 — 피드백 경로 마스킹 일관 적용 (v0.2.2)

- **`Feedback.address`의 기기 칸 마스킹 누락 (버그 수정):** 의견 보내기 설문 주소의 기기 칸(`entry.484374718`)에는 `versions()`(제조사·모델·Android·앱 버전·SmoothEngine 표시)가 **마스킹 없이** 들어갔고, GitHub 이슈 링크의 제목(`Build.MODEL` 포함)과 본문 첫 줄(`versions()`)도 마스킹되지 않았습니다. 이제 `Feedback.address`가 `device`에 **`Vrr.mask`를 적용**(`Vrr.mask(device)`)하고, `MainActivity.form()`이 이슈 제목과 `versions()` 첫 줄을 같은 함수로 마스킹합니다. 보고서 본문(`Starter.report`)은 이미 생성 지점(`Starter.report`·`ColorOs.diagnoseLocked`)에서 한 번 마스킹되므로 다시 마스킹하지 않습니다 — `Vrr.mask`는 자기 출력에 대해 멱등이 아니어서(예: `x=[masked],`를 다시 마스킹하면 쉼표가 사라짐) 피드백 경로에서 보고서는 원천 1회만 마스킹합니다. `FeedbackTest`에 기기 칸 마스킹(이메일·사업자번호·`token=`)·일반 기기 줄 유지·보고서 미재마스킹 회귀 4건을 추가했습니다.
- **에러 메시지 일관성:** 진단 요약에 **엔진 문제 이유(`Packs.problem`)** 줄을 추가해, 엔진 변경이 거부·실패한 이유도 다른 실패 이유(`Update.why`, `Starter.problem`, 연결 로그)처럼 보고·피드백 경로에 남습니다(진단 전체가 아래에서 `Vrr.mask` 적용).

### 엔진 팩 보안·안정성 감사 — `Pack`·`Packs`·`Update` (v0.2.2)

- **ZIP 폭탄 엔트리 수 상한 (`Pack.MAX_ENTRIES = 64`):** 엔진 zip은 이름 정규식(`[a-z0-9_]{1,40}\.(spv|so|dex|txt)`)으로 경로 구분자·`..`를 막아 zip-slip은 이미 불가능했지만, 엔트리 개수 상한이 없어 작은 빈 엔트리 수백만 개로 TreeMap을 부풀릴 수 있었습니다. `Pack` 생성자가 **엔트리 64개를 넘으면 `bad("entries")`로 거부**하고, 서명 검증 전에 읽는 `maker()` 스캔도 같은 상한에서 멈춥니다. 해제 총량 상한(엔트리당 `MAX`=16MB, 합계 32MB)은 그대로입니다. `PackTest`에 64개 경계 통과·65개 거부·다른 제작자 엔진의 65+ 엔트리 거부 회귀를 추가했습니다.
- **저장된 엔진 파일 상한 읽기 (`Pack.read(File, max)`):** `Packs.load`가 `Files.readAllBytes`로 파일 전체(최대 수 GB일 수 있음)를 메모리에 올린 뒤에야 `Pack.open`의 크기 검사를 거치던 경로를 **크기 확인 후 `Pack.MAX`까지만 읽는 방식**으로 바꿨습니다(`engine.dll`·`engine-before.dll`). `PackTest`에 초과 파일 거부·경계 읽기 회귀를 추가했습니다.
- **엔진 변경 임시 파일 누수 (`Packs.take`·`Packs.load`):** `engine-new.dll`은 실패(번호 불일치·이동 실패·거부) 시 파일 디렉터리에 남았고, 프로세스가 쓰기와 이름 바꾸기 사이에 죽으면 영원히 남았습니다. 이제 `take`의 `finally`에서 남은 임시 파일을 지우고, `load` 시작 시에도 남은 `engine-new.dll`을 정리합니다.
- **내려받은 엔진 리다이렉트 버그 (`Packs.fetch` → `Update.follow`):** `Packs.fetch`는 리다이렉트를 따르지 않는 `Update.open`을 썼습니다. GitHub 릴리스 자산 URL(`github.com/.../releases/download/engine-N/frame-interpolation.dll`)은 302를 돌려주므로 **엔진 다운로드가 항상 "엔진을 받지 못했습니다. 응답 302"로 실패**하던 실제 버그입니다. `Update.follow`(허용 호스트만 리다이렉트 추적, 최대 4회)를 패키지 공개로 바꿔 `Packs.fetch`가 사용하게 고쳤습니다.
- **체크섬 검증 누락 경로 (`Update`):** 릴리스 JSON에 `.sha256` 자산이 있는데 그 주소가 허용 allowlist를 통과하지 못하면 `latestShaUrl`이 빈 값이 되어 설치가 체크섬을 **조용히 건너뛰**었습니다. 이제 `latestShaListed`를 함께 저장해, 릴리스가 체크섬을 제시했는데 주소를 읽지 못하거나 체크섬을 받지 못하면 설치를 거부합니다. 릴리스에 체크섬 자산 자체가 없을 때만(이전 릴리스 호환) 체크섬 없이 진행합니다. 다운로드 실패·중단 시 `.part`/`.dl` 임시 파일을 지우도록 했습니다.
- **`Update.follow` 코멘트·`VERSION`:** `VERSION`/`USER_AGENT`를 `0.2.2`로 올리고, `follow`의 공개 이유를 적었습니다.

### 심층 감사 · 자체 발굴 (v0.2.2)

- **`live/Live.java` 값 제한 (`clipWatch`):** 시청 줄의 속도 문자열(`s[6]`/`s[7]`)이 표시창 렌더링(`paint`)에서 글자 수 제한 없이 쓰였습니다. **12자로 제한**해 아주 긴 줄이 와도 표시창을 그리는 시간이 커지지 않게 했습니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.25**(2026-12-27)는 업데이트 확인이 실패하면 **그 이유를 화면과 진단 기록에 남기고**, 5초 안에 응답이 없으면 한 번 더 시도한다고 기록합니다. 같은 검색에서 [Releases engine-3 Pre-release](https://github.com/qoqoqi/android-frame-interpolation/releases/tag/engine-3)(2026-12-28 07:21 UTC, 커밋 `6f69420`)가 “앱 0.24와 0.25용 엔진 업데이트”, 일반판 파일은 PC 시험만 거침, AYN·레트로이드 전용판은 엔진 5임을 다시 확인했습니다. 반영: 엔진 변경이 거부·실패한 이유(`Packs.problem`)를 **진단 요약의 `- 엔진 문제:` 줄**에 남기고, 엔진 다운로드의 리다이렉트 누락을 고쳤습니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.
- **전수 재점검:** `Vrr.java`(JSON 파서·마스크·마스크 선형 스캔·백업/이력/이벤트·Doctor·명령 빌더·시리얼), `ColorOs.java`(잠금·exec/reader·apply/restore/vote·앱별 주기·진단·이벤트 기준선·importConfig), `Broker.java`(ask/shell/engine/start/ended/kill/moved·배터리 폴백 세대), `MainActivity.java`(feedback/form/act/reread/bg/applyCmdSerial/applyBackup/refresh), `Glossary.java`, `Shortcuts.java`, `SmoothOsTileService.java`, `Live.java`를 다시 점검했습니다. 위 항목 외 새 결함은 발견되지 않았습니다. **권한 9개 그대로, `.github/workflows` 추가 없음**, 순수 `#FFFFFF`/`#000000` 배경, 접이식(아코디언) 설정, 글꼴 배율 상한(1.25×/1.2×), 6개 언어 UI 유지.
- **버전·문서:** `Vrr.VERSION_CODE = 22`, `Update.VERSION = 0.2.2`, `AndroidManifest.xml` versionCode 22 / versionName 0.2.2, `tools/test.sh` 기대값 22, README 6종·`CHANGELOG.md`·`docs/COLOROS.md`·`THIRD_PARTY.md`·`Lang` 6개 언어(`s_whats_new_title`·`s_whats_new_1..3`·`s_credit_text` v0.2.2 이력) 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.2 agrees in manifest, READMEs, CHANGELOG and Update.java`, `api check ok (minSdk 31)`(10,146개 참조/103클래스), 다국어 443문장 쌍, frame probe 등.
- `VrrTest` **15,167검사** 통과(기존 15,125 + 42) — 신규 `v022()`: 6개 언어 What's New/credit v0.2.2 및 이력 유지, `VERSION_CODE 22`·백업 export `versionCode 22`, 기기 줄 마스킹(`Vrr.mask`) 회귀. ReDoS 적대 입력 **129종**: PC JVM 최대 약 35~39ms, 전체 약 0.91~0.93초.
- `FeedbackTest` 회귀 4건(기기 칸 마스킹·일반 기기 줄 유지·보고서 미재마스킹), `PackTest` 회귀(`MAX_ENTRIES` 64 경계·65 거부·maker 스캔 상한·`Pack.read(File,max)` 초과/경계).
- APK: `SmoothOS-0.2.2.apk` (880,308 bytes, 860 KiB), **기존 키스토어 재사용**, APK Signature Scheme v3 전용, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`. SHA-256 `947a9bdc734384c2d110d9055d3a5aefe712dfe9a92adad9fdcad09414ade487`. APK 안 `assets/engine.txt`는 `number 3`, `assets/live/range.spv`·`assets/legal/{LICENSE,LICENSE-EXCEPTION.md,THIRD_PARTY.md}` 포함(v0.2.2), 권한 9개, versionCode 22 / versionName 0.2.2.

### 정직한 한계

- **OPD2515 실기기 미검증:** 기기 칸·이슈 제목 마스킹과 `Feedback.address`/`form` 변경, 엔진 팩 엔트리 상한(64)·`Pack.read(File)`·`engine-new.dll` 정리, 엔진 다운로드 리다이렉트(`Update.follow`)·체크섬 경로·임시 파일 정리, 진단의 `- 엔진 문제:` 줄 표시는 PC JVM 테스트·컴파일·정적 API 31 검사 기준이며 OPD2515 실기기에서 실제 다운로드·표시를 확인하지 않았습니다.
- 일반판 **SmoothEngine 3**의 실제 화질·GPU 시간(상류 PC 측정 +0.3~0.5ms/프레임)과 폭발 장면 겹침·빠른 불꽃 흐림은 상류도 PC 시험만 거쳤고 OPD2515에서는 측정하지 않았습니다.
- ReDoS 129종 적대 입력 시간은 PC JVM 결과이고 기기 ART 속도는 별도 측정하지 않았습니다.

## 0.2.1 (2026-12-28)

`v0.2.0` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 21). **`SmoothEngine 3` 안내를 Glossary·출처·라이선스에 6개 언어로 추가**하고, **SmoothEngine 3 통합 영역(`Pack`/`Packs`/`live/Live.java`/`Feedback`/`tools/feedback/devices.py`)과 앱 전반의 보안·파서·UI/UX를 심층 감사**해 실제 결함을 고쳤습니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다. 일반판 엔진 3의 화질·GPU 시간은 상류도 PC 시험만 거쳤고 OPD2515 실기기에서는 여전히 미검증입니다.

### 새 기능

- **SmoothEngine 3 안내 — Glossary · 출처 · 라이선스 (v0.2.1, 6개 언어):**
  - Glossary에 **`smoothengine`** 항목(`g_smoothengine_name`·`g_smoothengine_core`·`g_smoothengine_caveat`, 한국어·English·简体中文·繁體中文·日本語·ไทย)을 추가했습니다. 한 줄 핵심: 내장 엔진 3, motion 셰이더에 새로 들어간 **`range.comp`**, 상류 PC 측정 참고 GPU 시간 **+0.3~0.5ms/프레임**(Retroid Pocket Duo 1080p), 새 스위치 없이 항상 적용. 한 줄 주의: **폭발처럼 앞뒤가 많이 다른 장면은 찢어지는 대신 겹쳐 흐려 보이고 빠른 불꽃은 흐려질 수 있음**, 상류도 일반판 엔진 3은 PC 시험만 했고 **OPD2515 실기기 미검증**, 출처는 **GPL-3.0-or-later + `LICENSE-EXCEPTION.md`(출처 표시 예외) 유지**.
  - **출처 · 라이선스** 접기(두 곳: SmoothOS 페이지·앱 정보)의 엔진 안내 옆에 **`?` 버튼**(`helpRow`)을 두어 이 항목을 바로 엽니다. `s_credit_text`는 `SmoothOS v0.2.1` 기준으로 머리말을 바꾸고 v0.2.1 변경 줄을 덧붙였으며(v0.2.0 이하 이력 유지), `s_upstream_engine_note`의 `SmoothOS 0.2.0은` 문구는 버전에 매이지 않게 다듬었습니다. `s_whats_new_title`·`s_whats_new_1..3`도 v0.2.1 내용으로 갱신했습니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) + 피드백 도구 회귀 테스트 (v0.2.1):**
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **CHANGELOG 0.25**(2026-12-27)는 엔진이 앱과 따로 업데이트되므로 **피드백의 기기 칸에 앱 버전과 엔진 번호를 함께 채우도록** 고쳤다고 기록합니다(“앱 버전만으로는 어느 엔진에서 생긴 문제인지 알 수 없었습니다”). SmoothOS는 이미 기기 칸(`versions()`)에 `SmoothEngine N`을 넣고 있었고, 이번에 **GitHub 이슈 제목에도 엔진을 표시**(`SmoothOS 0.2.1 (SmoothEngine 3) · 기기`)합니다.
  - `tools/feedback/devices.py`가 v0.2.0의 새 표기(`SmoothEngine 번호:`, 기기 칸 `SmoothEngine N`, `(시험판 …)` 포함)와 이전 표기(`엔진 번호:`, `엔진 N`)를 모두 읽는지 **회귀 테스트를 `devices_test.py`에 추가**했습니다. 같은 검색에서 엔진 3 릴리스가 “일반판의 이 파일은 PC 시험만 거쳤고 실제 게임과 다른 기기는 확인하지 못했습니다”라고 밝힌 점도 Glossary·출처 안내와 문서에 정직하게 적었습니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.

### 보안·파서·성능·UI/UX 심층 감사 (발견·수정)

- **`engine.txt` 파싱 엄격성 (`Pack.engineNumber`·`Packs.init`):** 이전에는 `Packs.init`이 `l.startsWith("number ")`인 줄을 찾아 `Integer.parseInt(l.substring(7).trim())`만 했습니다 — 잘못된 값(`number x`, `number 3 x`), 중복 `number` 줄, 탭 구분(`number	3` → 조용히 무시되어 0), 범위 밖 값이 앱 시작(`LinkProvider.onCreate` → `Link.init` → `Packs.init`)에서 처리되지 않은 `NumberFormatException`으로 앱을 죽일 수 있었습니다. 이제 **`Pack.engineNumber(String)`** 하나로 내장 asset과 넣은 엔진 모두를 검사합니다: 주석(`#`)과 모르는 줄은 무시하고, `number N` 줄은 **정확히 하나**, `N`은 `1..999999`의 부호 없는 정수(앞자리 0·탭·여분 공백·덧붙은 글자·중복 거부). `Pack` 생성자는 잘못된 줄을 `bad("number")`로 거부하고, `Packs.init`은 문제를 `IllegalStateException("engine.txt: …")`로 감쌉니다. `PackTest`에 정상·거부 13건 + 중복 `number` 줄 엔진 거부 회귀를 추가했습니다.
- **보간 표시창(HUD) 경계 (`live/Live.java`):** 앱이 보내는 watch 줄을 그대로 믿고 `w`·`h`·`x`·`y`를 계산해 `new int[w * h]` 비트맵을 만들던 경로를 제한했습니다. 숫자는 **유한값만**(`finite`, NaN/Infinity 거부), 표시창 크기는 `1..min(W,1024) × 1..min(H,512)`, 위치는 화면(`0..W-1`, `0..H-1`) 안으로 **clamp**(`clampInt`), dp도 `0..64`로 제한합니다. `FG_GUARD` 환경값 파싱은 예외를 삼키고 기본 400ms로 돌아가며 음수는 0으로 막습니다(이전에는 잘못된 값이면 `guard()`에서 `NumberFormatException`으로 프로세스가 끝났습니다). 잘못된 줄은 기존대로 호출부 `hudFails`가 세어 5회에 표시창을 끕니다.
- **피드백 주소 로그 위치 (`Feedback.address`):** `log`가 범위 밖(음수·본문 길이 초과)이거나 `report`/`device`가 null이면 `StringIndexOutOfBoundsException`/NPE가 났습니다. 범위로 clamp하고 null을 빈 문자열로 다뤄 **보고서를 통째로 담아** 보냅니다. `FeedbackTest`에 범위 초과·음수·null 회귀 3건을 추가했습니다.
- **`Vrr.mask` 누락 패턴:** Grafana Cloud API 키 `glc_`(+base64 JSON, 기존 `eyJrIjoi`와 같은 형태)를 추가했습니다. 원문 접두 문자열 가드가 있어 선형이며, `VrrTest`에 런타임 조합(`cat(...)`) 테스트와 짧은 값 유지 확인, ReDoS 적대 입력 `mask glc long`(129종)을 추가했습니다(가짜 토큰 리터럴 없음).
- **`Update.java` 정리:** `news()` 주석의 낡은 “bundles engine 2”를 내장 SmoothEngine 3으로 고치고 `VERSION`/`USER_AGENT`를 `0.2.1`로 올렸습니다.
- **SmoothEngine 3 통합 영역 전수 재점검:** `live/java/Plan.java`(커널 목록 15개·`range` 연산·이미지 인덱스 0..31·`v` 12..17 범위, `OP=44` 안에서 `i`/`f` 인덱스 확인), `motion/mplan.py`↔`Plan.java` 플랜 일치(44 plans equal), `Packs.java`(엔진 교체·실패 시 이전 엔진 복귀·`builtinNumber`), `Pack.java`(ZIP 이름 allowlist·서명·크기 상한), `Feedback.java`, `tools/feedback/devices.py`를 다시 점검했고 위 항목 외 새 결함은 없었습니다.
- **앱 전수 재점검 요약:** `Vrr.java`(JSON 파서 선행 0·비유한 숫자·단독 서로게이트·중복 키·깊이 40·뒤따르는 쓰레기, `clip`/`clipCodePoints`, `mask` 가드 `hasKeywordValueShape`·`MaskScan`, 백업/이력/이벤트 파싱, `sortApps`, `stateReport`), `ColorOs.java`(잠금 `AtomicBoolean`/`ROOT_LOCK`/`HIST_LOCK`/`EV_LOCK`, `exec` 리더 스레드·타임아웃 정리, `diagnoseLocked`의 `Packs.label()`/`builtinNumber` 표시), `Broker.java`(`ask` 감시·자식 정리, `kill` 닫기 스레드, `moved` 재시작, `ended` 크래시 창), `Update.java`(리다이렉트 allowlist·체크섬 실패 거부·세션 정리), `MainActivity.java`(스레드 시작 가드 `bg`/`act`/`reread`/`import`, 클립보드 덮어쓰기 방지, 신규 `helpRow` 배치), `Glossary.java`(IDS 12개·`PAGE_TERMS`·Doctor 행 용어), `Shortcuts.java`(백오프 `elapsedRealtime`, `setDynamicShortcuts` 반환값), `SmoothOsTileService.java`(연타 `AtomicBoolean`, 스레드 시작 실패 복구)에서 이번 버전에 새로 고칠 결함은 위 항목 외에 발견되지 않았습니다.
- **UI 원칙 유지:** 순수 `#FFFFFF`/`#000000` 단색 배경, 접이식(아코디언) 설정, 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×), **권한 9개 그대로(신규 없음)**, 6개 언어(`ko`, `en`, `zh-CN`, `zh-TW`, `ja`, `th`), `.github/workflows` 추가 없음. 새 `?` 버튼은 기존 `helpRow` 패턴을 그대로 써서 360dp에서 제목이 남는 너비를 차지하고 버튼은 48dp 터치 영역을 유지합니다.
- **버전:** `Vrr.VERSION_CODE = 21`, `Update.VERSION = 0.2.1`, `AndroidManifest.xml` versionCode 21 / versionName 0.2.1, `tools/test.sh` 기대값 21(오류 문구의 낡은 “expected 19”도 21로 수정), README 6종·CHANGELOG·docs·Lang 6개 언어 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.1 agrees in manifest, READMEs, CHANGELOG and Update.java`, `api check ok (minSdk 31)`(10,084개 참조/103클래스), 다국어 441문장 쌍, frame probe, PackTest `engineNumber` 회귀 등 모두 OK.
- `VrrTest` **15,125검사** 통과 — 신규 `v021()`: 6개 언어 `g_smoothengine_*`(이름·`range.comp`·0.3/0.5·GPL-3.0-or-later·LICENSE-EXCEPTION.md·한 줄), `s_whats_new_title` v0.2.1·`s_credit_text` v0.2.1·v0.2.0 이력·SmoothEngine 3·qoqoqi 유지, `s_upstream_engine_note` 출처 유지, `VERSION_CODE 21`·백업 export `versionCode 21`, 새 `glc_` 마스킹(런타임 조합)·짧은 값 유지·기존 `eyJrIjoi`/`sb_secret_` 유지. ReDoS 적대 입력 **129종**: 최대 약 36ms(`mask RRN long`), 전체 약 918ms.
- `FeedbackTest` 범위 밖·음수 로그 위치·null 보고서 회귀 3건, `devices_test.py` SmoothEngine 표기 회귀 6건, `PackTest` `engineNumber` 정상 2·거부 13·중복 줄 엔진 1건 추가.
- APK: `SmoothOS-0.2.1.apk` (880,308 bytes, 860 KiB), **기존 키스토어 재사용**, APK Signature Scheme v3 전용, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`. SHA-256 `b81fa6a81819d9f27efa3a6172ee89c7e9e25e91222eef771251830e818f26b8`. APK 안 `assets/engine.txt`는 `number 3`, `assets/live/range.spv` 포함, `assets/legal/{LICENSE,LICENSE-EXCEPTION.md,THIRD_PARTY.md}` 포함(v0.2.1), 권한 9개, versionCode 21 / versionName 0.2.1.

### 정직한 한계

- **OPD2515 실기기 미검증:** 새 Glossary `smoothengine` 항목과 출처의 `?` 버튼 배치(360dp/태블릿 가로 줄바꿈·TalkBack), HUD 크기 제한과 `FG_GUARD` 가드의 실제 보간 표시창 동작, `engine.txt` 엄격 파서 오류 경로는 OPD2515 실기기에서 확인하지 않았습니다.
- 일반판 **SmoothEngine 3**의 실제 화질·GPU 시간(상류 PC 측정 +0.3~0.5ms/프레임)과 폭발 장면 겹침·빠른 불꽃 흐림은 상류도 PC 시험만 거쳤고 OPD2515에서는 측정하지 않았습니다.
- 감사 수정은 PC JVM 테스트·컴파일·정적 API 31 검사 기준이며 Android 12/12L·OPD2515 실행은 하지 않았습니다. ReDoS 129종 적대 입력 시간은 PC JVM 결과이고 기기 ART 속도는 별도 측정하지 않았습니다.

## 0.2.0 (2026-12-28)

`v0.1.9` 바로 위에 업데이트할 수 있는 마이너 버전입니다(versionCode 20). **내장 엔진을 상류 2026-12-28 엔진 3 소스로 실제 업데이트해 SmoothEngine 3으로 표시**, **API 31(minSdk 31) 정적 검사(`tools/api_check.py`) 추가와 live 코드 API 33 호출 수정**, **`Vrr.mask` 키워드:값 선형 가드(적대 입력 약 31ms → 약 2.5ms, 27,310건 0차이)**, **출처·라이선스/진단/통합 상태 보고서의 정직한 SmoothEngine 표시**, **보안·파서·UI/UX 심층 감사 수정**을 담았습니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### 새 기능

- **내장 엔진 업데이트 — SmoothEngine 3 (v0.2.0):**
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)은 2026-12-28에 `v0.25` 릴리스 파일을 엔진 3으로 바꾸고 소스를 **`engine-3` 브랜치**로 공개했습니다. 라이선스는 같은 **GPL-3.0-or-later + `LICENSE-EXCEPTION.md` 출처 표시 예외**이며, 두 라이선스 파일이 원본과 바이트 단위로 같음을 확인했습니다. SmoothOS 0.2.0은 그 소스 중 보간에 해당하는 `motion/mplan.py`, `motion/shaders/{mid,mix,near,pick,range}.comp`, `live/java/Plan.java`(패키지명만 `dev.warage.smoothos` 유지), `live/engine.txt`(number 3)를 그대로 반영했고 `docs/QUALITY_SEARCH.md`의 2026-12-28 엔진 3 설명도 들여왔습니다.
  - 엔진 3 동작(상류 설명): 움직이는 물체를 지나쳐 배경끼리 잇는 틀린 긴 벡터를 덜 뽑고(`pick`), 앞뒤 그림의 주변에 없던 밝기를 만드는 벡터를 깎으며(`range.comp` 신규), 움직임이 갈리는 테두리에서만 벡터 넷의 그림을 섞고(`mix`·`mid`), 어두운 얼룩 방지 규칙을 둘레 16칸 중 절반 넘게 같이 움직이는 곳에서는 풀어(`near`) 빠르게 회전할 때 밝고 가는 것이 덜 지워집니다. 대가는 폭발처럼 앞뒤가 많이 다른 장면이 찢어지는 대신 겹쳐 흐려 보이고 빠른 불꽃이 흐리며, GPU 시간은 상류 측정 Retroid Pocket Duo 1080p에서 프레임당 +0.3~0.5ms입니다. 새 스위치는 없고 항상 적용됩니다. 상류 PC 게임 영상 244쌍 0.23 비교: 가짜 테두리 144/26(엔진 2) → 176/0(엔진 3), PSNR 198/12 → 205/4, 겹쳐 보임 96/25 → 45/58. AYN·레트로이드 전용판은 엔진 5(`engine-ayn-5`)로 따로 있습니다.
  - 앱 내 엔진 표시 이름을 **`SmoothEngine`**(실제 번호 `SmoothEngine 3`, 시험/직접 만든 엔진은 괄호 표시)으로 정비했습니다(`Feedback.engine`, 앱 정보·실험실 엔진 줄, 진단 `- SmoothEngine: SmoothEngine 3 · 내장 엔진: SmoothEngine 3`, 통합 상태 보고서 `SmoothEngine: SmoothEngine 3 (내장 엔진 3)`).
  - **상류 저작자·저장소·라이선스 고지는 삭제하거나 숨기지 않았습니다:** `THIRD_PARTY.md`, APK `assets/legal/{LICENSE,LICENSE-EXCEPTION.md,THIRD_PARTY.md}`, 앱의 **출처 · 라이선스**(SmoothOS 페이지 접기·앱 정보)에 qoqoqi/android-frame-interpolation v0.25(engine-3 소스) 기반·GPL-3.0-or-later·출처 표시 예외를 그대로 표시하고 `s_credit_text`·`s_credit_engine`·`s_upstream_engine_note`(6개 언어)로 안내합니다.
  - `Packs.builtinNumber()` 추가: 사용 중인 엔진과 별개로 앱에 든 내장 엔진 번호(`assets/engine.txt`의 `number`)를 읽어 표시합니다.
- **API 31(minSdk 31) 정적 검사 (v0.2.0):**
  - `tools/api_check.py`를 새로 만들어 `tools/test.sh`에서 실행합니다. ① 주석·문자열을 제거한 소스에서 API 33+ 금지 패턴(`transferTo`, `readAllBytes`, `writeBytes`, `toString(StandardCharsets...)`, `Files.readString/writeString`, `String.repeat/isBlank/strip*/lines/indent/translateEscapes`, `Stream.toList`, `HexFormat`)을 항상 검사합니다. ② Android SDK의 `platforms/android-35/data/api-versions.xml`과 `android.jar`를 찾으면 `app/src`와 `live/java`·`live/*.java`를 `--release 11`로 컴파일하고 `javap`의 모든 메서드·필드·클래스 참조를 `api-versions.xml`과 대조합니다(상속 체인·인터페이스 따라 `since` 해석, API 31 초과 또는 Android 표에 없는 java/android 멤버 검출, Android가 `@CovariantReturnType(presentAfter=28)`으로 제공하는 `java.nio.*Buffer`의 `clear/rewind/flip/mark/reset/position/limit`만 공변 반환으로 인정, 자체 패키지 제외).
  - 이 검사로 **실제 결함 1건 발견·수정:** `live/Live.java`의 `Transaction.setPosition(SurfaceControl, float, float)`은 public API가 **API 33**부터라(그 전에는 숨김 API) Android 12/12L에서 실행하면 `NoSuchMethodError`가 날 수 있었습니다. 파일의 다른 숨김 트랜잭션 메서드처럼 리플렉션 호출로 바꿨습니다. 앱·엔진 코드에서 API 31 초과 참조는 0개입니다(`javap` 참조 10,084개/103클래스 대조).
- **`Vrr.mask` 키워드:값 규칙 선형 가드 (v0.2.0):**
  - v0.1.9 최대 적대 입력 `mask keyword colon long`(약 31~45ms)의 원인인 일반 `keyword=value`/`keyword: value` 규칙에 **필요 조건 가드** `hasKeywordValueShape(low)`를 추가했습니다. 원문 소문자 문자열에서 모든 `:`/`=`를 거꾸로 훑어, 정규식과 같은 공백 집합(`isMaskWs`)과 선택적 따옴표를 건너뛴 끝 단어가 규칙 키워드(선택적 `[-_ ]` 구분을 모두 펼친 형태)로 끝나는지 마지막 글자별 표로 검사합니다. 공백 실행은 구분자마다 한 번만 지나므로 선형이며, 조건이 거짓이면 큰 정규식을 아예 건너뜁니다.
  - **성능(PC JVM, 각 10회 최솟값):** `mask keyword colon long` 이전 구현 약 31.0ms → 새 구현 약 2.5ms(약 12배). **출력 동등성:** 이전 구현과 27,310건(무작위 키워드·구분자·따옴표·공백 조합, JSON/Authorization/Cookie, 적대 입력, 무작위 ASCII) 비교 0건 차이. `VrrTest` ReDoS 적대 입력은 120→128종(새 패턴·콜론만·공백/반복 키워드 적대 입력 포함), 최대 약 37ms(첫 호출 JIT 포함)·전체 약 0.9초.
- **출처·라이선스/진단/보고서 표시 (v0.2.0):** SmoothOS 페이지 **출처 · 라이선스** 접기와 앱 정보에 `s_credit_engine` 안내(내장 SmoothEngine 번호·상류 출처·라이선스), `s_upstream_engine_note`를 엔진 3 내용으로 갱신, 진단 요약(`ColorOs.diagnoseLocked`)과 `Starter` 보고서(`SmoothEngine 번호: 3`), 통합 상태 보고서(`s_report_engine`, `StatusIn.engine/engineBuiltin`, `MainActivity.reportInputs`)에 표시합니다. 도구 파서 `tools/feedback/devices.py`도 `SmoothEngine 번호:`와 `SmoothEngine 3` 형식을 읽습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **`Vrr.mask` 누락 패턴:** Supabase 새 secret key `sb_secret_`, Neon `napi_`, Databricks PAT `dapi`+32 hex, Hugging Face org `api_org_`, Grafana 구형 서비스 토큰 `eyJrIjoi`…를 추가했습니다(원문 접두 문자열 가드, 런타임 조합 `cat(...)` 회귀 테스트, 짧은·다른 단어 유지 확인, 소스에 가짜 토큰 리터럴 없음).
- **`ColorOs.exec` 인터럽트 플래그:** 타임아웃 정리 중 `InterruptedException`을 삼킬 때 `Thread.currentThread().interrupt()`로 인터럽트 상태를 복원합니다.
- **전수 재점검 요약:** `Vrr.java`의 JSON 파서 엄격성(선행 0·비유한 숫자·단독 서로게이트·중복 키·뒤따르는 쓰레기·깊이 40·40자 초과 숫자 거부), `Vrr.clip`/`clipCodePoints` 서로게이트 경계, `Vrr.mask` 가드·백업/이력/이벤트 파싱, `ColorOs.java` 잠금(`AtomicBoolean`·`ROOT_LOCK`·`HIST_LOCK`·`EV_LOCK`)·NPE 가드, `Broker.java` 타임아웃·스레드 시작 가드, `Update.java` 리다이렉트 allowlist·버전, `MainActivity.java` 스레드/백업/복원, `Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java` 타일 연타 가드에서 이번 버전에 새로 고칠 결함은 위 항목 외에 발견되지 않았습니다.
- **UI 원칙 유지:** 순수 `#FFFFFF`/`#000000` 단색 배경, 접이식(아코디언) 설정, 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×), **권한 9개 그대로(신규 없음)**, 6개 언어(`ko`, `en`, `zh-CN`, `zh-TW`, `ja`, `th`), `.github/workflows` 추가 없음.
- **버전:** `Vrr.VERSION_CODE = 20`, `Update.VERSION = 0.2.0`, `AndroidManifest.xml` versionCode 20 / versionName 0.2.0, `tools/test.sh` 기대값 20, README 6종·CHANGELOG·docs·`s_whats_new_*`·`s_credit_text` 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.2.0 agrees in manifest, READMEs, CHANGELOG and Update.java`, `api check ok (minSdk 31)`(10,084개 참조/103클래스), 441개 다국어 문장 쌍, frame probe 등 모두 OK.
- `VrrTest` **15,006검사** 통과 — 신규 `v020()`: 6개 언어 `s_credit_engine`·`s_report_engine`·`s_upstream_engine_note`·`s_credit_text`(v0.2.0·SmoothEngine 3·qoqoqi 출처 유지), 통합 보고서의 SmoothEngine 줄(내장/시험 구분, 필드 없으면 기존 형식), 모든 키워드 형태·유니코드 공백·줄바꿈·따옴표 마스킹, 적대 입력 무변경, 새 마스킹 패턴 5종(런타임 조합)과 짧은/단어 내부 유지. ReDoS 적대 입력 **128종**.
- `Vrr.mask` 출력 동등성: 이전 구현과 **27,310건 비교 0건 차이**(임시 하네스 `/workspace/tmp/equiv`, 저장소 밖). 같은 입력에서 이전 구현 약 31.0ms → 새 구현 약 2.5ms(PC JVM, 각 10회 최솟값).
- 상류 엔진 3 소스는 `engine-3` 브랜치에서 원문 그대로 받아 적용했고 `motion/mplan.py`와 `live/java/Plan.java`의 플랜 일치 검사(`tools/test.sh`의 plans 단계)를 통과했습니다. 셰이더는 `motion/android/build.py`(glslang + spirv-val)로 빌드합니다.
- APK: `SmoothOS-0.2.0.apk` (876,212 bytes, 855 KiB), **기존 키스토어 재사용**, APK Signature Scheme v3 전용, 인증서 SHA-256 `ecbb201c4fd30a87c54d998ee562294cbbb0d8b759e8cc1c6e5b1f51180d9cd2`. SHA-256 `9121ff46b10ac51abebe9ad6386f8949015b31dc57baab2b26a5914b96335295`. APK 안 `assets/engine.txt`는 `number 3`, `assets/live/range.spv` 포함, `assets/legal/{LICENSE,LICENSE-EXCEPTION.md,THIRD_PARTY.md}` 포함(v0.2.0), 권한 9개, versionCode 20 / versionName 0.2.0.

### 정직한 한계

- **OPD2515 실기기 미검증:** SmoothEngine 3(상류 엔진 3 셰이더·플랜)의 실제 화질·GPU 시간(상류 PC 측정 +0.3~0.5ms/프레임)과 OPD2515에서의 보간 동작은 측정하지 않았습니다. 상류도 일반판 엔진 3 파일은 PC 시험만 했고 실제 게임·다른 기기 미확인이라고 밝힙니다.
- `Vrr.mask` 가드 동등성 27,310건과 약 31ms→약 2.5ms는 PC JVM 결과이며 기기 ART 속도는 별도 측정하지 않았습니다.
- API 31 정적 검사는 android-35 `api-versions.xml` 기준 컴파일 클래스 참조 대조이고 Android 12/12L 실기기·에뮬레이터에서 실행하지 않았습니다. 새 마스킹 패턴·SmoothEngine 표시(출처·라이선스 접기 추가 줄, 진단·보고서 줄)는 합성 입력·JVM 기준이며 360dp/태블릿 가로 배치와 TalkBack은 OPD2515에서 확인 전입니다.
- AYN·레트로이드 전용 엔진 5(`engine-ayn-5`)는 반영하지 않았습니다(별도 전용판).

## 0.1.9 (2026-12-28)

`v0.1.8` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 19). **확인 · 복구 명령의 기기 시리얼 `[지우기]` 컴팩트 버튼**, **`Vrr.sortApps` 정렬 키 사전 계산(Schwartzian transform, 적대 입력 `sortApps huge` 약 20ms → 약 3ms, 40,000건 비교 0차이)**, **자체 발굴 1건(qoqoqi 0.25 릴리스가 2026-12-28에 앱 버전은 그대로 두고 배포 파일만 엔진 3으로 교체)**, **Android 12/12L(minSdk 31)에서 API 33 메서드로 죽을 수 있던 호환성 버그와 보안·파서 심층 감사 수정**을 담았습니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### 새 기능

- **기기 시리얼 `[지우기]` 원탭 버튼 (v0.1.9):**
  - 120Hz 페이지의 접이식 **확인 · 복구 명령 (CMD / PowerShell / Shell)** 영역에서 **기기 시리얼 (-s)** 입력칸 옆에 컴팩트 **`[지우기]`** 버튼을 추가했습니다. 입력칸에 값이 있거나 저장된 유효 시리얼(`adbSerial`)이 있을 때만 보이고, 비어 있고 저장된 시리얼도 없으면 숨깁니다(`Vrr.hasSerialToClear`).
  - 누르면 입력칸·저장된 `adbSerial`·오류 문구를 모두 지우고 복사용 명령 3탭을 다시 만들어 **현재 상태 확인 4줄·Doctor 조치 필요 항목·Doctor 행별 명령이 모두 기본 `adb ...` 형식으로 즉시** 돌아갑니다. 이미 열려 있는 다이얼로그의 글자는 다시 열 때 반영됩니다.
  - 입력칸과 버튼은 한 줄(`Ui.line`)에서 입력칸이 남는 너비를 차지하도록 두어 360dp에서도 버튼 라벨이 잘리지 않고 다음 줄로 감쌀 수 있습니다. 6개 언어 키 `s_cmd_serial_clear`를 추가했습니다.
- **`Vrr.sortApps` 정렬 키 사전 계산 (v0.1.9):**
  - v0.1.8 측정에서 적대 입력 최대 시간은 `sortApps huge`(약 40~80ms)에 남아 있었습니다. 비교기 안에서 매번 하던 라벨 조회·공백 접기(`foldSpaces`)·소문자 변환·주사율/설치 여부 확인을 패키지마다 **한 번만** 계산하도록 바꿨습니다(Schwartzian transform). 비교기는 미리 만든 키(접힌 소문자 이름, Hz, 설치 플래그, 패키지명)만 비교하며, `이름 → 패키지명`의 전순서라 결과는 같습니다.
  - **출력 동등성:** 이전 구현과 **40,000건(무작위 10,000세트 × 4정렬) 비교에서 0건 차이**, `VrrTest`에도 무작위 400세트 × 4정렬(1,600비교)과 라벨 함수가 패키지당 1회만 호출(`labelCalls == 300`), 주사율순은 설치 확인을 아예 부르지 않음(`instCalls == 0`)을 검증하는 회귀 테스트를 추가했습니다.
  - **성능(PC JVM):** `sortApps huge`와 같은 2,000개 입력에서 이전 구현 약 20ms → 새 구현 약 3ms(각 7회 최솟값). `VrrTest` ReDoS 120종 최대는 이제 `sortApps huge`가 아니라 `mask keyword colon long` 약 40ms이고, 전체는 약 0.87초입니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — qoqoqi 0.25 릴리스의 엔진 3 교체 (v0.1.9):**
  - [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases)의 **0.25** 릴리스는 2026-12-27에 나왔지만, **2026-12-28에 앱 버전과 이름은 그대로 둔 채 배포 파일만 엔진 3이 든 것으로 바꿨습니다**(“이미 설치했다면 업데이트 확인으로 엔진만 받으면 됩니다”). 같은 버전 번호 `0.25`라도 파일에 든 엔진이 2 또는 3일 수 있습니다.
  - 반영: SmoothOS 0.1.9는 엔진 2가 든 `0.25` 스냅샷을 기반으로 하며 상류 파일을 자동으로 받지 않습니다. **출처 · 라이선스** 접기에 `s_upstream_engine_note`(6개 언어)를 추가해 “엔진 번호는 앱 버전과 따로 확인하라”는 주의와 출처를 표시합니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Android 12/12L(minSdk 31) API 33 메서드 호출 (버그):** 앱은 `minSdkVersion 31`을 선언하지만 Java 11 라이브러리인 `ByteArrayOutputStream.toString(Charset)`(ColorOs `Sink.text`, Broker `Out.text`), `InputStream.transferTo`(Broker `unpack`), `InputStream.readAllBytes`(MainActivity `legal`), `Files.readString`(Broker 배터리 온도·용량·충전 상태 읽기 3곳)은 **API 33** 메서드입니다. Android 12/12L에서 `ColorOs.exec` 결과를 읽을 때 `NoSuchMethodError`(Error)가 나 `exec`의 `IOException` 가드도 피해 스레드가 죽을 수 있었습니다. 각각 `new String(baos.toByteArray(), StandardCharsets.UTF_8)`(API 1), 버퍼 복사 루프, `Pack.read(in, 1<<20)`, `Files.readAllBytes(...)`(API 26)로 바꿨습니다. 컴파일된 클래스에서 android `api-versions.xml`과 대조해 API 31 초과 메서드 참조가 **0개**임을 확인했습니다.
- **`Broker.ask` 자식 프로세스 누수 (버그):** 출력이 EOF에 이르렀지만 자식이 1초 안에 끝나지 않으면 반환하면서 `finally`가 감시 스레드를 깨워 종료시켜, 자식을 아무도 끝내지 않던 경로를 `waitFor(1s)` 실패 시 `destroyForcibly()`로 고쳤습니다.
- **`Vrr.mask` 누락 패턴 보강:** New Relic 계정 API 키 `NRAK-`, Grafana 서비스 계정 토큰 `glsa_`, SonarQube 토큰 `squ_`, RubyGems API 키 `rubygems_`, Pinecone API 키 `pcsk_`, Netlify 토큰 `nfp_`를 추가했습니다. 일반 `key=value` 규칙에는 `account key`·`subscription key`를 추가해 Azure 연결 문자열 `AccountKey=...`와 `Ocp-Apim-Subscription-Key`도 가립니다. 모두 원문 접두 문자열 가드가 있어 선형이며, `VrrTest` 적대 입력 113→120종과 런타임 조합(`cat(...)`) 회귀 테스트를 추가했습니다(소스에 가짜 토큰 리터럴 없음).
- **전수 재점검 요약:** `Vrr.java`의 JSON 파서 엄격성(리터럴 뒤 쓰레기·쉼표 누락·유니코드 이스케이프 중복 키·비유한 숫자·단독 서로게이트 거부), `Vrr.clip`/`clipCodePoints`의 서로게이트 처리, `ColorOs.java`의 잠금(`AtomicBoolean`·`ROOT_LOCK`·`HIST_LOCK`·`EV_LOCK`)과 NPE 가드, `Update.java`의 리다이렉트 allowlist·체크섬·`busy` 복구, `MainActivity.java`의 스레드 시작 가드·백업/복원·Doctor/앱 목록 필터, `Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`의 타일 연타 `compareAndSet`·스레드 가드에서 이번 버전에 새로 고칠 결함은 위 항목 외에 발견되지 않았습니다. **UI 원칙 유지:** 순수 `#FFFFFF`/`#000000` 단색 배경, 접이식 설정, 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×), 권한 9개 그대로(신규 없음), 6개 언어, `.github/workflows` 추가 없음. 새 시리얼 줄·[지우기] 버튼·출처 안내는 기존 360dp·태블릿 가로 줄바꿈 패턴을 따릅니다.
- **버전:** `Vrr.VERSION_CODE = 19`, `Update.VERSION = 0.1.9`, `AndroidManifest.xml` versionCode 19 / versionName 0.1.9, `tools/test.sh` 기대값 19, README 6종·CHANGELOG·docs·`s_whats_new_*`·`s_credit_text` 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.1.9 agrees in manifest, READMEs, CHANGELOG and Update.java`, 442개 다국어 문장 쌍, frame probe 등 모두 OK.
- `VrrTest` **14,921검사** 통과 — 신규 `v019()`: 새 6개 언어 키(`s_cmd_serial_clear`, `s_upstream_engine_note`)·형식·출처, `hasSerialToClear` 경계(빈 칸·공백·잘못된 저장값·유효 저장값), `sortApps` 무작위 동등성 1,600비교·라벨/설치 함수 호출 횟수, 새 마스킹 패턴 6종+Azure 키 2종(런타임 조합)·일반 문자열 유지. ReDoS 적대 입력 **120종**: 최대 약 40ms(`mask keyword colon long`), 전체 약 0.87초(`sortApps huge`는 수 ms로 내려옴).
- `sortApps` 출력 동등성: 이전 구현과 **40,000건 비교 0건 차이**(임시 하네스, 저장소 밖 `/workspace/tmp/v019bench`). 같은 2,000개 입력에서 이전 구현 약 20ms → 새 구현 약 3ms(PC JVM, 각 7회 최솟값).
- API 수준 점검: 컴파일된 앱 클래스의 메서드 참조를 Android 35 `api-versions.xml`과 대조해 API 31 초과 참조 0개(수정 전 4종: `ByteArrayOutputStream.toString(Charset)`×2, `InputStream.transferTo`, `InputStream.readAllBytes`; `Files.readString` 3곳은 API 표에 없음).
- 새 테스트의 토큰은 모두 런타임 조합(`cat(...)`)이며 가짜 토큰 리터럴은 없습니다.

### 정직한 한계

- **OPD2515 실기기 미검증:** 시리얼 `[지우기]` 버튼의 360dp·태블릿 가로 배치, TalkBack, 실제 탭으로 3탭·상태 확인·Doctor 명령이 기본 `adb ...`로 바뀌는 동작은 기기 확인 전입니다.
- `sortApps` 40,000건 동등성과 약 20ms→약 3ms 계측은 PC JVM 결과이며, 기기 ART에서의 체감 속도는 별도로 측정하지 않았습니다.
- API 33 메서드 호환성 수정은 코드·JVM 컴파일·클래스 메서드 대조 기준이며, Android 12/12L 실기기나 에뮬레이터에서 직접 실행해 확인하지 않았습니다.
- 새 `Vrr.mask` 패턴(New Relic·Grafana·SonarQube·RubyGems·Pinecone·Netlify, Azure AccountKey/Subscription-Key)은 합성 입력 테스트만 했고 실제 기기 진단 문자열의 오탐·누락은 확인하지 않았습니다.
- 상류 0.25의 엔진 3 교체 안내는 qoqoqi Releases 페이지 관찰 기반이며, SmoothOS 0.1.9에 엔진 3을 넣거나 상류 파일을 받아오지는 않았습니다. `Broker.ask` 누수 수정도 실기기에서 재현하지 않았습니다.

## 0.1.8 (2026-12-28)

`v0.1.7` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 18). **`확인 · 복구 명령` 접이식의 선택형 기기 시리얼(-s) 입력칸(엄격 allowlist, 복사·맞춤 ADB 명령 자동 반영, 잘못된 값은 오류만 표시)**, **`Vrr.mask` 사업자등록번호 선형 스캔·필요 조건 가드 최적화(적대 입력 약 55ms → 약 6~15ms, 이전 구현과 41,771건 0차이)**, **자체 발굴 1건(dsk66625 README의 ColorOS 17 `overridePeakRefreshRateIfNeed` — 전역 투표 중 `peak_refresh_rate` 자동 상승 안내)**, **보안·파서·스레드·UI/UX 심층 감사 수정**을 담았습니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### 새 기능

- **기기 시리얼(-s) 선택 입력칸 (v0.1.8):**
  - 120Hz 페이지의 접이식 **확인 · 복구 명령 (CMD / PowerShell / Shell)** 영역 상단(다중 기기 안내 아래, 탭 위)에 선택형 **기기 시리얼 (-s)** 입력칸을 추가했습니다. 비워 두면 기존과 똑같이 `adb ...` 명령입니다.
  - 입력하면 엄격한 allowlist `^[A-Za-z0-9._:-]{1,64}$`로 검증하고(공백·따옴표·`;`·`&`·`|`·`$`·백틱·줄바꿈·슬래시·NUL 등 전부 거부), 통과한 경우에만 복사용 명령 3탭·**현재 상태 확인 4줄**·**Doctor 조치 필요 항목**·**Doctor 행별 명령/행 다이얼로그**의 모든 `adb` 뒤에 `-s <시리얼>`을 자동으로 붙입니다. 순수 함수는 `Vrr.validSerial` / `Vrr.cleanSerial`(주변 공백·줄바꿈만 정리, 내부 공백·기호 거부) / `Vrr.withAdbSerial`(줄 단위, 명령 줄의 `adb `만 바꾸고 주석·줄바꿈 형식은 그대로, 이미 `-s`가 있으면 멱등)이며, `adb`가 아닌 줄이나 주석(`=== ... adb shell only ...`)은 건드리지 않습니다.
  - 잘못된 값이 들어오면 거짓 명령을 만들지 않고 **명확한 오류 안내**를 보여 주며 시리얼을 적용하지 않습니다(명령은 시리얼 없는 기본형 유지, 마지막으로 저장된 유효 값도 덮어쓰지 않음). 유효한 시리얼은 기기 로컬 설정(`adbSerial`)에만 저장하고 **백업 JSON에는 넣지 않습니다**(기기 식별자 보호).
  - 6개 언어 키 4종(`s_cmd_serial_label`, `s_cmd_serial_hint`, `s_cmd_serial_about`, `s_cmd_serial_bad`)을 추가하고, 다중 기기 안내(`s_cmd_multi_note`)를 시리얼 칸을 가리키도록 다듬었습니다.
- **`Vrr.mask` 사업자등록번호(`biz number long`) 최적화 (v0.1.8):**
  - v0.1.7 측정에서 남은 최대 시간(약 52~56ms)은 `Vrr.mask`의 사업자등록번호 규칙 `(?<!\d)\d{3}-\d{2}-\d{5}(?!\d)`과 그 주변의 반복 스캔들이었습니다. 규칙을 정규식에서 **선형 문자 스캔** `Vrr.maskBizNumbers`로 바꾸고, 문자 존재 표(`MaskScan` — 128자 필요 조건만 검사해 좁은 알파벳의 적대 입력에서 리터럴 스캔을 건너뜀)와 필요 조건 가드(최대 숫자 연속 길이 4/5/6/15, 최대 16진수 연속 길이 12/24, 전화 4-4-4-4 모양, MAC 대시 5개 모양, `0` 존재)를 추가했습니다.
  - **출력 동등성:** 이전 구현(새 토큰 패턴만 반영)과 **41,771건(고정 패턴·무작위·유니코드·서로게이트·구조적 반복) 비교에서 0건 차이**, `maskBizNumbers`는 별도로 이전 정규식과 4,000건 무작위 비교 0차이입니다.
  - **성능(PC JVM):** 적대 입력 `mask biz number long`(180KB)이 **약 55ms → 약 6~15ms**(워밍 후)로 줄었고, ReDoS 113종 전체는 약 0.9~1.0초, 최대는 `sortApps huge` 약 40~80ms입니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 전역 투표와 `peak_refresh_rate` 자동 상승 (v0.1.8):**
  - [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README의 ColorOS 17 분석은 전역 투표(`requestRefreshRate`, `PRIORITY_MEMC` 70)가 켜져 있으면 `OplusRefreshRatePolicyImpl.overridePeakRefreshRateIfNeed()`가 시스템 `peak_refresh_rate`를 투표한 주사율로 자동으로 올릴 수 있고, `min_refresh_rate`는 손으로 고정할 필요가 없다고 설명합니다.
  - 반영: **주사율 방어** 접기의 투표 안내에 `s_vote_peak_note`(6개 언어)를 추가했습니다 — 설정값이 바뀌어 보여도 놀라지 말고 실제 활성 모드로 확인하라는 안내와 출처. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **`Vrr.looksLikeInjection` 다중 줄바꿈 우회 (버그):** 기존 정규식 `.*[;&|`$<>"'\\r\\n\\t\\x00].*`는 `.`이 줄 종결자를 넘지 못해 **줄바꿈이 2개 이상인 값**(`"a\\nb\\nc"`)을 주입 아님으로 통과시켰습니다. 문자열 전체를 문자 단위로 검사하는 선형 루프로 바꿔 줄바꿈이 몇 개든, 탭·NUL·`;`·`&`·`|`·백틱·`$`·`<`·`>`·따옴표·`$(`·`..`를 모두 잡습니다(200KB 입력에서도 선형). `VrrTest`에 다중 줄바꿈·CRLF·탭·NUL 회귀 테스트를 추가했습니다.
- **`Vrr.clip` / `Vrr.clipCodePoints` 외톨이 로우 서로게이트 (버그):** v0.1.7에서 하이 서로게이트를 고쳤지만, 잘림 위치가 짝 없는 **로우 서로게이트** 뒤에 떨어지면 결과 끝에 그 절반이 남았습니다. 두 함수 모두 끝의 서로게이트를 거슬러 올라가며 짝이 없는 반쪽은 버리고 온전한 쌍은 유지하도록 고쳤습니다(`clip("a\\uDC00b",2)`→`a…`, `clip("ab\\uDC00c",3)`→`ab…`, `clipCodePoints("a\\uDC00b",2)`→`a`; 정상 쌍·기존 테스트 유지). `VrrTest`에 회귀 테스트를 추가했습니다.
- **`Broker` 스레드 시작 실패 가드 (버그/안정성):** 메인 스레드·바인더 호출에서 스레드를 시작하다 거부되면(OOM 등) 프로세스/상태가 고착되던 경로를 막았습니다 — `ask()`의 10초 감시 스레드(실패 시 자식 강제 종료 후 `""` 반환, asks 단일 스레드가 영영 막히지 않게), `start()`의 리더 스레드(실패 시 슬롯 정리·자식 강제 종료·예외로 `update()`가 보고), `shell()`의 출력 리더(실패 시 자식 종료·`exit -3`/`err thread`), `kill()`의 close 스레드(실패해도 예약된 destroy가 실행), `REVOKE`의 정리 스레드(실패해도 바인더 호출이 깨지지 않음).
- **`ColorOs.clearPresets(Context)` null 가드 (NPE):** `clearPresets(null)`이 `prefs(c)`에서 NPE가 나던 것을 다른 함수(`clearPresets(c, packages)`·`clearEvents`·`clearHistory`)와 같은 null 가드로 고쳤습니다.
- **`Vrr.mask` 누락 패턴 보강:** GitLab 파이프라인 트리거/트리거 토큰 `glptt-`·OAuth 앱 시크릿 `glsoat-`(기존 GitLab 토큰 그룹에 추가), PlanetScale 토큰 `pscale_tkn_`/`pscale_oauth_`/`pscale_pw_`, Brevo(Sendinblue) API 키 `xkeysib-`를 추가했습니다. 모두 접두 문자열 가드가 있어 선형이며 `VrrTest` 적대 입력 109→113종·적대 토큰 회귀 테스트를 추가했습니다.
- **전수 재점검 요약:** `Vrr.java`(JSON 파서 엄격성: 리터럴 뒤 쓰레기·쉼표 누락·`\\uXXXX` 이스케이프 중복 키·비유한 숫자·단독 서로게이트 거부 회귀 유지), `ColorOs.java`(잠금·NPE·이벤트/이력 게시 순서), `Update.java`(리다이렉트 allowlist·sha256 실패 시 설치 거부·busy 고착 방지), `MainActivity.java`(스레드 시작 가드·설정 백업/복원·Doctor/앱 목록 필터), `Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`(타일 연타 compareAndSet·스레드 가드)에서 이번 버전에 새로 고칠 결함은 위 항목 외에 발견되지 않았습니다. **UI 원칙 유지:** 순수 `#FFFFFF`/`#000000` 단색 배경, 접이식 설정, 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×), 권한 9개 그대로(신규 없음), 6개 언어, `.github/workflows` 추가 없음. 새 시리얼 입력칸·오류 안내·투표 안내는 `Ui.editText`/`Ui.note`의 기존 360dp·태블릿 가로 줄바꿈 패턴을 따릅니다.
- **버전:** `Vrr.VERSION_CODE = 18`, `Update.VERSION = 0.1.8`, `AndroidManifest.xml` versionCode 18 / versionName 0.1.8, `tools/test.sh` 기대값 18, README 6종·CHANGELOG·docs·`s_whats_new_*`·`s_credit_text` 최신화.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.1.8 agrees in manifest, READMEs, CHANGELOG and Update.java`, 442개 다국어 문장 쌍, frame probe 등 모두 OK.
- `VrrTest` **13,248검사** 통과 — 신규 `v018()`: 새 6개 언어 키 5종·형식·출처, 시리얼 `cleanSerial`/`validSerial` 경계(공백 정리·64/65자·주입 문자 거부), `withAdbSerial`(CMD/PowerShell/Shell·상태 확인·Doctor 조치/행별, 주석·CRLF/LF 보존·멱등·비명령 줄 유지), `maskBizNumbers` 경계 13종+정규식 대비 무작위 4,000건, `Vrr.mask` 적대 사업자번호 입력 마스킹, 새 마스킹 패턴 6종(런타임 조합)·일반 문자열 유지, `looksLikeInjection` 다중 줄바꿈·탭·NUL, `clip`/`clipCodePoints` 외톨이 로우 서로게이트. ReDoS 적대 입력 **113종**: 최대 약 40~80ms(`sortApps huge`), 전체 약 0.9~1.0초, `mask biz number long` 워밍 약 6~15ms(첫 호출 제외).
- `Vrr.mask` 출력 동등성: 이전 구현과 **41,771건 비교 0건 차이**(임시 하네스, 저장소 밖 `/workspace/tmp/v018`).
- 새 테스트의 토큰은 모두 런타임 조합(`cat(...)`)이며 가짜 토큰 리터럴은 없습니다.

### 정직한 한계

- **OPD2515 실기기 미검증:** 시리얼 입력칸·오류 안내문·`-s <시리얼>`이 붙은 명령의 360dp·태블릿 가로 줄바꿈과 TalkBack, 실제 PC에서 여러 기기 중 대상 선택과 복사 실행은 기기/PC 확인 전입니다.
- 시리얼 allowlist·`withAdbSerial`·`maskBizNumbers` 동등성 41,771건과 약 6~15ms 계측은 PC JVM 결과이며, 기기 ART에서의 체감 속도는 별도로 측정하지 않았습니다.
- 새 `Vrr.mask` 패턴(`glptt-`/`glsoat-`, PlanetScale, Brevo `xkeysib-`)과 `overridePeakRefreshRateIfNeed` 안내는 합성 입력·해외 문서 관찰 기반이며 실제 기기 진단 문자열·OPD2515에서 확인하지 않았습니다.
- `Broker`·`ColorOs`의 null/스레드 시작 가드는 코드·JVM 컴파일 기준이며, 실기기에서 스레드 거부(OOM)를 강제로 재현하지는 않았습니다.

## 0.1.7 (2026-12-28)

`v0.1.6` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 17). **최근 상태 전환 이벤트 `[이벤트 비우기 (N건)]` 버튼·개수 표시 불투명 확인 창**, **`News.read` 정규식 없는 선형 파싱 최적화(2만 줄 적대 입력 약 80ms → 수 ms, 출력 동등 35,438건 0차이)**, **자체 발굴 1건(dsk66625 README의 다중 기기 연결 시 `adb -s <시리얼>` 주의)**, **`Vrr.mask` 누락 패턴·`clipCodePoints` 서로게이트·이벤트 기준선 잠금·`MainActivity` 스레드 시작 가드 감사 수정**을 담았습니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### 새 기능

- **이벤트 비우기 버튼 (v0.1.7 — `[이벤트 비우기 (N건)]`):**
  - 120Hz 페이지의 접이식 **진단 · 로그** 카드에서 `최근 상태 전환 이벤트` 구역 아래에 `[이벤트 비우기 (N건)]` 버튼을 추가했습니다. 이벤트가 **0건이면 숨기고**, 1건 이상일 때만 실제 개수를 라벨에 표시합니다.
  - 누르면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`가 **실제로 지울 개수**(`이 기기에 기록된 상태 전환 이벤트 N건을 지웁니다…`)를 보여 주고, 확인 시 `ColorOs.clearEvents()`가 **`eventTimeline`(SharedPreferences)만** 삭제합니다. 점검 이력(`doctorHistory`)·앱 프리셋(`appRate.*`)·설정·120Hz 투표·등록과 전환 기준선(`evSeen`/`evRevotes`/`evThermalPaused`/`evActive`)은 그대로 두어, 비운 뒤에도 같은 상태가 다시 기록되지 않습니다. 0건 상태에서 누르면 “기록된 이벤트가 없습니다.” 안내만 나옵니다.
  - 6개 언어 키 5종(`s_event_clear`, `s_event_clear_q`, `s_event_clear_msg`, `s_event_clear_btn`, `s_event_clear_ok`)을 추가했습니다.
- **`News.read` 선형 파싱 최적화 (v0.1.7):**
  - v0.1.6 `VrrTest` ReDoS에서 최대 시간이 `Vrr.mask`(~30ms)가 아니라 `News`(74~80ms, 2만 줄 목록)에 남아 있었습니다. 원인은 줄마다 `String.matches`로 정규식 2개를 **컴파일**하던 것과 200KB 한 줄에서 `[a-z]+`가 되짚던 것이었습니다(단독 계측: 2만 줄 목록 약 77~188ms, 긴 줄 약 10ms).
  - `News.read`에서 정규식을 완전히 제거하고 같은 문법을 문자 검사 한 번으로 처리합니다: `app [a-z]+ <버전>`(버전은 1~4자리 숫자 + `.` 1~4자리 1~3회), `engine [a-z]+ <1~6자리> <1~6자리> (final|trial) <나머지>`(구분 공백 필수, `|` 첫 위치 분리, Java `.*`의 줄 종결자 CR·NEL·LS·PS 거부 규칙까지 동일). `News.tagVersion`도 같은 `isVersion()`을 씁니다.
  - 검증: 이전 구현(`OldNews`)과 **35,438건(구조적·무작위·경계·헤더·`
`/` ` 포함) 비교에서 출력 차이 0건**, 기존 `NewsTest`·`VrrTest` 전체 통과. PC JVM 계측에서 2만 줄 적대 입력이 약 **2.4ms(engine)/0.5ms(app)** 로 줄었고, 200KB 한 줄 `app`/`engine`도 수 µs~수십 µs입니다. 저장소에는 이전 구현을 포함하지 않았습니다(비교 하네스는 `/workspace/tmp/v017`, 저장소 밖).
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 다중 기기 연결 시 `adb -s <시리얼>` 주의 (v0.1.7):**
  - [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README가 “多台设备同时在线时请用 `-Serial` 明确选择目标”(여러 기기가 동시에 연결돼 있으면 `-Serial`/대상 지정으로 기기를 명확히 고르라)고 안내합니다. SmoothOS의 확인·복구 명령은 PC의 `adb`로 실행하므로, 여러 기기가 연결된 PC에서는 대상 선택 없이 실패할 수 있습니다.
  - 반영: 접이식 **확인 · 복구 명령 (CMD / PowerShell / Shell)** 카드 상단에 `s_cmd_multi_note`(6개 언어)를 추가했습니다 — “명령의 `adb` 뒤에 `-s <시리얼>`을 붙이세요. 시리얼은 `adb devices`로 확인합니다.” 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **`Vrr.mask` 누락 패턴 보강:** Square 액세스 토큰(`sq0atp-`/`sq0csp-`), Sentry 토큰(`sntrys_`/`sntryu_`), GitLab 배포 토큰(`gldt-`), Airtable PAT(`pat` 14자 + `.` + 64자), Microsoft Teams 웹훅 URL(`*.webhook.office.com/webhookb2/…`, `outlook.office.com/webhook/…`)을 추가했습니다. 모두 원문에 접두 문자열이 있을 때만 도는 가드가 있어 적대 200KB 입력에서도 선형입니다(`VrrTest` 적대 입력 104→109종). 일반 문자열(`patient`, `pat abc.def`, `outlook.office.com no webhook`)은 바뀌지 않음을 테스트로 고정했습니다.
- **`Vrr.clipCodePoints` 외톨이 서로게이트 (버그):** 잘림 위치가 짝 없는 하이 서로게이트 바로 뒤에 떨어지면 결과 끝에 그 절반이 남던 문제를 수정했습니다(끝이 하이 서로게이트면 한 칸 물러서 자릅니다). `Vrr.clip`은 이미 안전했고, `VrrTest`에 `ab\uD800cd`→`ab`·`a\uD800b`→`a` 회귀 테스트를 추가했습니다.
- **이벤트 타임라인 기준선 경합 (스레드/잠금):** `refreshSmooth`의 메인 스레드 1초 관찰(`observeEvents`)과 진단 작업 스레드의 `noteActiveEvent`가 `evActive`/`evRevotes`/`evThermalPaused` 기준선을 잠금 밖에서 읽고 덮어쓸 수 있던 경합을 **`EV_LOCK` 하나 안에서 기준선 비교·갱신·타임라인 append·저장까지** 처리하도록 고쳤습니다. `clearEvents`/`eventEntries`/`clearHistory`/`historyEntries`에는 null Context 가드를 추가했습니다.
- **`MainActivity` 스레드 시작 실패 가드 (버그):** 백그라운드 스레드를 시작하다 런타임이 거부하면(예: OOM) 화면이 죽거나 버튼/상태가 고착되던 경로를 공용 `bg(name, work)` 헬퍼로 묶어 고쳤습니다 — 홈 **지금 업데이트**, `recover()` 연결, 엔진 파일 선택(`Packs.take`)·신뢰(`Packs.trust`), **등록 해제** 스레드, 의견/진단 복사(`feedback`/`tell`), `onResume`의 키 확인과 **초기 진단(`smoothos-init`, 실패 시 `smoothStarted` 되돌림)**. 실패하면 토스트로 알리거나 다음 주기에 다시 시도합니다.
- **JSON 파서 엄격성 회귀 확인:** `truex`/`nullx` 같은 리터럴 뒤 쓰레기, 객체·배열 쉼표 누락, **유니코드 이스케이프로 만든 중복 키**(`{"a":1,"\u0061":2}`)가 거부되고 서로 다른 이스케이프 키(`"\u0061b"`)는 정상 파싱됨을 `VrrTest`에 추가했습니다(파서 자체는 이미 엄격해 수정 없음).
- **`Vrr.VERSION_CODE = 17`**, `Update.VERSION = "0.1.7"`, `AndroidManifest.xml` versionCode 17 / versionName 0.1.7, `tools/test.sh` 기대값 17. **UI 원칙 유지:** 순수 `#FFFFFF`/`#000000` 단색 배경, 접이식 설정, 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×), 권한 9개 그대로(신규 없음), 6개 언어, `.github/workflows` 추가 없음. 새 버튼·안내는 `Ui.button`/`Ui.note`의 기존 360dp·태블릿 가로 줄바꿈 패턴을 따릅니다. `ColorOs.java`·`Broker.java`·`Update.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`의 나머지 영역(잠금·NPE·마스킹 누락·리다이렉트·타일 가드)은 추가 결함이 발견되지 않았습니다.
- **참고:** 저장소에는 별도의 “마크다운 정리” 루틴이 없습니다(릴리스 노트는 `Vrr.clip`으로 길이만 자르며 선형입니다). 이번 성능 최적화 대상은 `News`였습니다.

### 테스트

- `bash tools/test.sh` 전체 통과: `version 0.1.7 agrees in manifest, READMEs, CHANGELOG and Update.java`, 442개 다국어 문장 쌍, frame probe 등 모두 OK.
- `VrrTest` **8,851검사** 통과 — 신규 `v017()`: 새 6개 언어 키 6종·형식 인자·`-s` 안내, `s_whats_new_title` v0.1.7·`s_credit_text` v0.1.7/이력, 새 마스크 7종(런타임 조합)·일반 문자열 유지, `clipCodePoints` 외톨이 서로게이트, `News.read` 문법 경계(CRLF·CR 거부·LS/CR 나머지 거부·`final|trial` 공백·`|` 분리·null kind/edition), 빈 타임라인 export/parse, JSON 엄격성 회귀. ReDoS 적대 입력 **109종**: 최대 54ms(`mask biz number long`), 전체 약 1.22s — 이전 최대였던 `News many lines`(~77ms)는 수 ms로 줄었습니다.
- `News` 출력 동등성: 이전 구현과 **35,438건 비교 0건 차이**(임시 하네스, 저장소 밖 `/workspace/tmp/v017`).
- 새 테스트의 토큰은 모두 런타임 조합(`cat(...)`)이며 가짜 토큰 리터럴은 없습니다.

### 정직한 한계

- **OPD2515 실기기 미검증:** `[이벤트 비우기 (N건)]` 버튼·개수 표시 불투명 확인 창의 360dp·태블릿 가로 줄바꿈과 TalkBack, 실제 지우기 동작(점검 이력·프리셋·설정·전환 기준선 유지 포함)은 기기 확인 전입니다.
- `News.read` 최적화는 PC JVM에서의 출력 동등성 35,438건 비교와 계측 결과이며, 기기 ART에서의 체감 속도는 별도로 측정하지 않았습니다.
- 새 `Vrr.mask` 패턴(Teams 웹훅·Square·Sentry·GitLab 배포 토큰·Airtable PAT)은 실제 기기 진단 문자열에서의 오탐·누락을 기기에서 확인하지 않았고, 합성 입력 테스트로만 확인했습니다.
- 다중 기기 `-s <시리얼>` 안내는 dsk66625 README의 문서 관찰을 옮긴 것이며 OPD2515에서 여러 기기 연결을 직접 시험하지 않았습니다.
- 이벤트 기준선 잠금과 스레드 시작 가드는 코드·JVM 테스트 기준이며, 실기기에서 스레드 거부(OOM)를 강제로 재현하지는 않았습니다.

## 0.1.6 (2026-12-28)

`v0.1.5` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 16). **최근 상태 전환 이벤트 타임라인(로컬 메모리 최대 12건, 권한 추가 없음)**, **앱별 프리셋 정렬 칩(이름순 / 주사율순 / 미설치 아래로)**, **자체 발굴 1건(Macyear 부팅 직후 `service call` 재시도 주의)**, **`Vrr.mask` 프로파일링·필요 조건 가드 최적화(적대 입력 최대 약 310ms → 수십 ms)와 보안·파서·UI/UX 심층 감사**를 담았습니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### 새 기능

- **최근 상태 전환 이벤트 타임라인 (v0.1.6, 로컬 메모리 최대 12건 · 새 권한 없음):**
  - `Vrr.Event`·`Vrr.appendEvent`·`Vrr.exportEvents`·`Vrr.parseEvents`·`Vrr.eventsText`·`Vrr.eventDiff` 순수 함수와 `Vrr.EVENT_MAX=12`·`EVENT_BYTES=4 KiB` 상한을 추가했습니다. `SharedPreferences`(`settings` / `eventTimeline`)에만 저장하며 외부로 보내지 않습니다.
  - 기록하는 핵심 전환(7종): **120Hz 투표 보냄/해제**(수동 투표), **자동 재투표 실행**(Broker `STATUS.revotes` 증가), **발열 일시 중단 진입**(`thermalPaused` false→true, 배터리 온도 `40.2°C` 함께 기록), **발열 일시 중단 자동 재개**(true→false · 토글이 켜져 있고 38.0°C 이하이며 온도를 읽은 경우만), **활성 모드 변화**(`60.00>120.00`처럼 이전→이후 Hz), **재부팅 감지**(이전 부팅 기록이 있을 때만).
  - **동일 상태 중복 스팸 방지:** 마지막 이벤트와 종류·상세가 같으면 새 줄을 만들지 않고 시각만 갱신합니다(`appendEvent`). 12건을 넘으면 가장 오래된 것부터 지워지는 링 버퍼입니다.
  - 상세 값은 `40.2`·`120.00`·`60.00>120.00` 같은 숫자/점/`>`만 허용(`Vrr.eventDetail`)하므로 타임라인에 임의 텍스트·제어 문자·주입 문자열이 들어갈 수 없습니다.
  - 표시: 120Hz 페이지의 접이식 **진단 · 로그** 카드 아래 `최근 상태 전환 이벤트 (최대 12건)` 목록(항상 `Vrr.mask` 적용), **진단 요약 복사본**의 `- 최근 상태 전환 이벤트:` 줄, **통합 상태 보고서**(`Vrr.stateReport`)의 `최근 상태 전환 이벤트` 구역(복사·공유 전 `Vrr.mask` 적용). 최신순입니다.
  - 관찰은 앱이 열려 있는 동안 1초 갱신(`refreshSmooth`)에서 Broker `STATUS`와 활성 모드를 비교해 기록하고(`ColorOs.observeEvents`), 진단(`diagnoseLocked`)의 활성 모드 읽기(`ColorOs.noteActiveEvent`)와 수동 투표·재부팅 감지에서도 기록합니다. 첫 관찰은 기준값만 저장하고 이벤트를 만들지 않습니다.
- **앱별 프리셋 정렬 칩 (v0.1.6): 이름순 / 주사율순 / 미설치 아래로:**
  - 앱별 주사율 접기의 검색·`전체 / 지정됨 / 미지정` 필터 칩 아래에 컴팩트 정렬 칩 3개(`Ui.choice`, 12sp, 6개 언어)를 추가했습니다. 기존 필터·검색어와 **AND**로 함께 동작합니다.
  - 순서는 순수 함수 `Vrr.sortApps(pkgs, rates, label, installed, sort)`가 정합니다. `이름순`은 앱 이름(대소문자 무시·공백 접기, 이름이 비면 패키지명) 순, `주사율순`은 저장된 프리셋의 실제 Hz 내림차순(165→144→120→90→60) 뒤 미지정(0으로 처리)을 이름순으로, `미설치 아래로`는 설치된 앱을 이름순으로 먼저 두고 `(미설치)` 앱을 이름순으로 뒤에 둡니다. 중복·null 패키지는 한 번만 남기고, null 맵·라벨·predicate도 예외 없이 처리합니다.
  - 정렬은 체크박스 뷰를 다시 배열할 뿐 선택 상태를 잃지 않으며, 검색어·필터·`(미설치)` 라벨·`[미설치 프리셋 정리]` 버튼과 그대로 호환됩니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 부팅 직후 `service call` 재시도 주의 (v0.1.6):**
  - [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)은 ColorOS 17 부팅 스크립트에서 `service call oplusscreenmode 4 i32 1 i32 3`이 성공할 때까지 **반복 재시도**하고(`service.sh`), 시스템이 완전히 올라온 뒤(`boot-completed.sh`) 한 번 더 투표합니다 — “开机早期 binder 服务还没注册”(부팅 초기에는 바인더 서비스가 아직 등록되지 않음)이기 때문입니다. 같은 README는 ColorOS touch-idle의 SW(렌더만 60Hz)·HW(패널 자체 60Hz) 두 전략과 `mTimeOut=3500`도 다시 확인해 줍니다.
  - 반영: 재부팅 배너에 `s_reboot_wait_note`(6개 언어)를 추가했습니다 — “재부팅 직후에는 시스템 서비스가 아직 준비되지 않아 투표·프리셋 재적용이 실패할 수 있습니다. 실패하면 몇 초 뒤 다시 시도하세요.” 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **`Vrr.mask` 프로파일링·선형화 최적화 (ReDoS):**
  - 적대 입력 94종을 정규식별로 계측한 결과, 최대 시간(~310ms, `"aaa…": "aaa…"` 400KB)은 단일 정규식보다 **약 90회의 비앵커 스캔이 매번 20만 자를 훑는 누적 비용**과 `key=value` 정규식의 `[A-Za-z0-9_-]*` 백트래킹(74ms)이 주요 원인이었습니다.
  - 해결: 각 규칙 앞에 **원문에서 계산한 필요 조건 가드**를 두었습니다(예: MAC `:` 5개 이상, IPv6 `::` 또는 `:` 2개 이상, 전화번호는 숫자+구분자, URL 자격 증명은 `://`와 `@`, PEM은 `-----BEGIN `, 토큰은 해당 접두 문자열, `key=value`는 구분자와 키워드 존재). 가드는 **원문 기준 필요 조건**이라 정규식 의미를 바꾸지 않습니다.
  - 검증: 이전 구현(`OldVrr`)과 새 구현의 **출력 완전 일치 4,146건**(적대 입력 94종·토큰 60여 종·무작위 4,000건)을 확인했고, 기존 `VrrTest` 마스킹 검증 전체가 통과합니다. 적대 입력 최대 시간은 **약 310ms → 74ms**(그것도 마스킹이 아닌 `News` 입력), `mask` 최악 입력은 **~30ms**, 전체 ReDoS 시험은 **7.6초 → 1.3초**로 줄었습니다. `VrrTest` 전체 상한도 10초 → 5초로 조였습니다.
- **`Vrr.parseHistory`/`Vrr.parseEvents` 손상 복구 범위 축소(버그):** 정상 파싱되는 JSON이지만 `schema`가 다르거나 `entries` 모양이 다른 경우에도 `salvage*`가 항목을 꺼내 쓰던 문제를 수정 — 이제 **파싱이 실패한(잘린·손상된) 텍스트만** 완전한 `{...}` 항목을 구제하고, 다른 스키마의 완전한 문서는 통째로 거부합니다.
- **`Vrr.exportBackup` 테마·언어 검증 누락(버그):** 손으로 만든 `Config`의 `theme="neon"`, `language="fr"` 같은 허용 목록 밖 값이 그대로 내보내져 스스로 `parseBackup`에서 거부되던 문제를 `THEMES`/`LANGUAGES` 허용 목록 검증(밖이면 `"system"`)으로 수정해 왕복을 보장했습니다. U+2028 같은 문자도 정규화되어 원문 그대로 JSON에 들어가지 않습니다.
- **`Broker.readBatteryTempC` 비동기 폴백 경합(버그):** `dumpsys battery` 폴백이 늦게 끝났을 때 그 사이 성공한 최신 sysfs 읽기를 오래된 값으로 덮어쓸 수 있던 경합을 세대 카운터(`batteryGen`)로 막았습니다.
- **이벤트 타임라인 자체의 안전성:** JSON 4 KiB·12건 상한, 알 수 없는 종류·음수 시각·비문자 detail 거부, 잘린 텍스트 구제, `parseEvents(null/"")` 빈 목록, 숫자 상세만 허용 등 경계를 `VrrTest`로 고정했습니다.
- **`Vrr.java`·`ColorOs.java`·`Broker.java`·`Update.java`·`MainActivity.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java` 전수 재점검:** 나머지 영역(잠금 경합, NPE, 누락 마스킹, 360dp 줄바꿈·접기 접근성, 서명·권한, 업데이트 리다이렉트 allowlist, 타일 연타·스레드 시작 실패 가드, 바로가기 반환값)은 이번 버전에서 새로 고칠 결함이 발견되지 않았습니다. 새 UI(정렬 칩 3개는 기존 4칩 `Ui.choice`와 같은 12sp·줄바꿈 허용 방식, 진단 이벤트 목록은 `Ui.text` 줄바꿈, 재부팅 배너 안내는 `Ui.note`)도 기존 360dp·태블릿 가로 패턴을 그대로 따릅니다.
- **UI 원칙 유지:** 순수 `#FFFFFF`/`#000000` 단색 배경, 접이식 설정, 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×), 권한 9개 그대로(신규 없음), 6개 언어, `.github/workflows` 추가 없음. `Vrr.VERSION_CODE = 16`, `Update.VERSION = 0.1.6`, `AndroidManifest.xml` versionCode 16 / versionName 0.1.6.

### 테스트

- `bash tools/test.sh` 전체 통과(`version 0.1.6 agrees in manifest, READMEs, CHANGELOG and Update.java`, 6개 언어 문장 쌍 통과).
- `VrrTest` **8,696검사** 통과 — 신규 `v016()`: 새 6개 언어 키 15종·형식 인자, `sortApps` 3모드(이름·주사율·미설치 아래로, 대소문자·빈 라벨 폴백·중복/null·RATE_OFF/잘못된 id·필터·검색·미설치 정리 호환), `appendEvent` 중복 시각 갱신·12건 링·잘못된 종류 무시, `eventDetail`/`tempDetail`/`activeDetail` 검증, `eventText`/`eventLine`/`eventsText`(최신순·12건 상한), `exportEvents`/`parseEvents` 왕복·손상 구제·다른 스키마 거부, `eventDiff`(기준선·자동 재투표·발열 진입/재개·토글 끔/미확인/39°C 비재개·활성 모드 변화), `stateReport` 타임라인 구역, `exportBackup` 허용 목록 정규화, 마스크 가드 회귀, ReDoS 적대 입력 **104종**(최대 74ms, 전체 약 1.3초).
- 마스크 출력 동등성: 이전 구현과 4,146건 비교 0건 차이(임시 검증 하네스, 저장소 밖).

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 이벤트 타임라인이 실제 투표·자동 재투표·발열 일시 중단 진입/재개·활성 모드 변화를 기기에서 그대로 기록하는지, 120Hz 페이지 접이식 진단 카드의 12건 목록·정렬 칩 3개의 360dp/태블릿 가로 줄바꿈·TalkBack, 통합 보고서·진단 요약의 이벤트 구역은 기기 확인이 필요합니다.
- 이벤트 타임라인은 앱이 열려 있거나 진단이 실행되는 동안 관찰한 전환만 기록합니다(상시 감시가 아니라 새 권한을 쓰지 않기 위해서입니다). 같은 종류·상세가 이어지면 새 줄 대신 시각만 갱신되므로 “몇 번 반복했는지”가 아니라 “마지막으로 언제 있었는지”를 보여 줍니다. 12건을 넘으면 오래된 것부터 지워집니다.
- 부팅 직후 재시도 안내는 해외 ColorOS 17 포팅(파이파) 부팅 스크립트의 관찰(초기 바인더 서비스 미등록)을 옮긴 것이며, OPD2515에서 어느 시점까지 실패하는지는 확인하지 않았습니다.

## 0.1.5 (2026-12-28)

`v0.1.4` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 15). **Broker 배터리 온도 `dumpsys battery` 폴백·읽기 출처 표시**, **ColorOS 주사율 우선순위 참고표(Glossary·Doctor 4번 행, 6개 언어)**, **자체 발굴 1건(dsk66625 README OTA 주의 — `oplusscreenmode` 권한 검사가 조여질 수 있음)**, **보안·파서·UI/UX 심층 감사(parseActiveMode 폴백 키 단어 경계, 마스킹 누락 6종)**를 담았습니다. 새 권한은 없으며 권한 9개를 그대로 유지합니다.

### 새 기능

- **Broker 배터리 온도 읽기 폴백 (`dumpsys battery`, v0.1.5):**
  - `Broker.readBatteryTempC()`가 sysfs `/sys/class/power_supply/battery/temp`(`Vrr.parseBatteryTempTenths`, 0.1°C 단위)를 먼저 읽고, SELinux 등으로 읽지 못하거나 `NaN`이면 `dumpsys battery` 출력의 **`temperature: NNN`**(0.1°C 단위) 줄을 `Vrr.parseDumpsysBatteryTemp`로 엄격 파싱해 폴백으로 읽습니다. 폴백은 `asks` 스레드에서 **한 번에 하나씩 비동기**로 돌고(메인 루퍼를 막지 않음) 결과를 20초 캐시합니다. 둘 다 실패하거나 -40..100°C 밖이면 `NaN`/미확인으로 두고 **발열 일시 중단을 걸지 않습니다**(거짓 차단 방지). 새 권한은 없습니다.
  - `Vrr.parseDumpsysBatteryTemp(String)`: `temperature:` 뒤 순수 정수(선택적 앞쪽 공백/탭, CR/LF 허용)만 허용, -400..1000(0.1°C), 소수·`+`·뒤따르는 문자·5자리·빈 값·기준 밖·**두 개 이상의 temperature 줄(모호함)**·64 KiB 스캔 한도에서 잘린 줄은 모두 `NaN`으로 거부합니다.
  - **읽기 출처 표시:** `Broker`는 `batteryTempSource`(`sysfs`/`dumpsys`/`""`)를 `STATUS` 번들에 담고, 앱 `ColorOs.readBatteryTempC()`는 Helper가 연결돼 읽은 값이 있으면 그 값과 출처를, 아니면 권한 없는 스티키 배터리 브로드캐스트(`broadcast`)를 씁니다. `Vrr.batterySource()`는 이 세 토큰만 통과시키고 `Vrr.batteryLine(tempC, source)`(`s_status_battery_src`, 6개 언어)로 **120Hz 페이지 배터리 줄**·**통합 상태 보고서**에 `배터리 31.5°C · 읽기 출처: sysfs`처럼 짧게 붙습니다. 진단 요약의 `- 배터리:` 줄과 `- 보간 프로그램 배터리 온도:` 줄에도 출처를 적고, `DoctorIn/Doctor.batterySource`·`StatusIn.batterySource`로 전달합니다. 읽지 못한 값에는 출처를 붙이지 않습니다.
- **ColorOS 주사율 우선순위 참고표 (v0.1.5, `Glossary`·Doctor 4번 행, 6개 언어):**
  - `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot`에서 확인된 우선순위 원리를 **지문 130 > AOD 121 > 저주사율 표시 110 > 전환 애니메이션 90 > 발열 보호 80 > 투표(`PRIORITY_MEMC`) 70 > 일반 창 요청 0** 순서로 한눈에 보여 주는 용어 `priority_table`(`g_priority_table_name/_core/_caveat`, 6개 언어)을 추가했습니다. 숫자는 해외 공개 분석표 기준이며 **OPD2515에서 검증되지 않았고 빌드·기기마다 다를 수 있음**을 주의에 함께 적었습니다(단정하지 않음).
  - 접이식 **쉬운 용어 설명** 카드에 추가되고(`Glossary.IDS`), **120Hz Doctor 4번 행**의 `?` 버튼·행 상세 다이얼로그(`Glossary.termsForDocRow(DOC_ACTIVE)` = `active_mode`, `priority_table`)에서 자동으로 보입니다. 투표 접기에도 `priority_table` 버튼을 두었습니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — ColorOS OTA 후 권한 검사 주의 (v0.1.5):**
  - [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README의 **OTA 風險**(“ColorOS 후속 시스템 업데이트로 `oplusscreenmode` 인터페이스 권한 검사가 조여지면 이 방법이 실패할 수 있음”)과 “다른 적응형 서비스가 재부팅 후 다시 제출될 수 있음”을 확인했습니다. 같은 README의 165Hz 강제 되돌림(`forceMaxRefreshRateSettings`가 7을 3으로 되돌림, 화이트리스트 게임 예외)은 이미 `docs/COLOROS.md`에 기록된 내용과 일치합니다.
  - 반영: 120Hz 페이지 투표 접기에 `s_vote_ota_note`(6개 언어)를 추가해 “ColorOS 시스템 업데이트(OTA)가 `oplusscreenmode` 권한 검사를 조이면 투표·앱별 지정이 거부될 수 있으니 결과는 실제 활성 모드로 확인하라”고 안내합니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - **버그 수정 — `parseActiveMode` 폴백 키 단어 경계 누락:** `Mode{...}` 폴백 파서의 `id=`/`refreshRate=`/`width=`/`height=` 정규식에 단어 경계가 없어 `valid=9` → `id=9`, `minWidth=1080` → `width=1080`, `appRequestRefreshRate=120.0` → `refreshRate=120.0`처럼 다른 키 안의 조각을 읽을 수 있던 문제를 `(?<![A-Za-z0-9_])`로 수정했습니다. 이제 해당 가짜 키들만 있는 출력은 `parsed=false`로 정직하게 미확인 처리됩니다(정상 `Mode{id=1, ...}`와 `Mode ID: ... Refresh Rate: ... Hz`는 그대로).
  - **`Vrr.mask` 누락 패턴 추가:** Google OAuth 클라이언트 시크릿(`GOCSPX-`), Shopify 관리/개인 앱 토큰(`shpat_`/`shpss_`/`shpca_`/`shppa_`/`shpaf_`+32 hex), Figma PAT(`figd_`), Postman API 키(`PMAK-`), HashiCorp Vault 토큰(`hvs.`), age 시크릿 키(`AGE-SECRET-KEY-1` → `[private-key]`). 일반 문장의 `hvs. ok`, `valid=9`는 건드리지 않습니다.
  - **버그 수정 — `exportBackup` 왕복 보장:** 손으로 만든 `Config`의 null 테마/언어·범위 밖 쿨다운/floor/peak/min/user/oplus 값이 스스로 `parseBackup`에서 거부되는 백업을 내보내던 문제를 정규화(기본값·범위 제한·min>peak 보정)로 수정해 내보내기는 항상 복원 가능합니다.
  - 새 순수 함수 `parseDumpsysBatteryTemp`, `batterySource`, `batteryLine(float, String)`; `batteryTempSource`·`batterySource` 필드. `Vrr.VERSION_CODE = 15`.
  - `clip` 서로게이트 경계·JSON 파서 엄격성·`parseBackup`·`parseHistory`·ReDoS 선형성은 재점검 결과 이번 범위에서 추가 결함 없음(새 패턴 포함 적대 입력 94종 통과).
- **Broker.java**
  - `readBatteryTempC()`에 sysfs 실패 시 `dumpsys battery` 폴백(asks 스레드, `AtomicBoolean`으로 한 번에 하나만, 실행기 거부 `RuntimeException | Error` 시 pending 해제, 20초 캐시)을 추가했습니다. `STATUS`에 `batteryTempSource`를 추가했습니다.
- **ColorOs.java**
  - `exec()`의 출력 `reader()` 스레드가 시작되지 못하면(`RuntimeException | Error`) 호출자 밖으로 던져지던 문제를 막아, 종료 코드로 결과를 판정하도록 가드했습니다(join은 미시작 스레드에서 즉시 반환).
  - `readBatteryTempC()`가 Helper 연결 시 Broker의 배터리 읽기(값+출처)를 우선 사용하고 아니면 스티키 브로드캐스트(`broadcast`)를 쓰도록 정리했습니다. `batterySource` 공개, `refreshDoctor`의 `DoctorIn.batterySource`, `diagnoseLocked`의 `- 배터리:` 줄과 `- 보간 프로그램 배터리 온도:` 줄에 출처 표시.
- **MainActivity.java**
  - 120Hz 페이지 배터리 줄에 `Vrr.batteryLine(batteryC, ColorOs.batterySource)`, 통합 보고서 입력에 `in.batterySource`를 연결하고, 투표 접기에 `s_vote_ota_note`·`priority_table` 용어 버튼을 추가했습니다.
  - `applyBackup()`의 작업 스레드가 시작되지 못하면(`RuntimeException | Error`) 토스트로 알리도록 가드했습니다(조용한 실패 방지).
  - 스레드·잠금·`NullPointerException`·360dp/태블릿 가로모드 배치 재점검 결과 그 밖의 추가 결함은 없었습니다(새 요소는 모두 기존 `Ui.note`/`addTerm`/`helpRow`의 줄바꿈·접기 패턴을 그대로 씁니다).
- **Update.java · Glossary.java · Shortcuts.java · SmoothOsTileService.java** — 전수 재점검 결과 이번 버전에서 새로 고칠 결함 없음(기존 가드·`Exception|Error`·`AtomicBoolean`·반환값 확인 유지). `Update.VERSION = 0.1.5`, `USER_AGENT = SmoothOS/0.1.5`.
- **UI 원칙 유지:** 순수 `#FFFFFF`/`#000000` 단색 배경, 접이식 설정, 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×), 권한 9개 그대로(신규 없음), 6개 언어, `.github/workflows` 추가 없음.

### 테스트

- `bash tools/test.sh` 전체 통과(`version 0.1.5 agrees in manifest, READMEs, CHANGELOG and Update.java`).
- `VrrTest` **8,326검사** 통과 — 신규 `v015()`: 새 6개 언어 키 5종·형식 인자, 우선순위 표(130/80/70/`PRIORITY_MEMC`/출처/`OPD2515`), `batterySource` 화이트리스트, `batteryLine(temp, source)` 4경우, `parseDumpsysBatteryTemp` 경계(정상·CRLF·탭·음수·한계값·소수·`+`·뒤따르는 문자·5자리·빈 값·두 줄·64 KiB 절단·스캔 밖), Doctor·보고서의 출처 전달, `Glossary` `priority_table`·Doctor 4번 행 다이얼로그, `parseActiveMode` 단어 경계 회귀(가짜 `valid=`/`minWidth=`/`appRequestRefreshRate=`), 새 마스킹 6종(토큰은 런타임 조합으로 생성해 리터럴 없음), `exportBackup` 정규화 왕복(손으로 만든 null/범위 밖 `Config`), ReDoS 적대 입력 94종(최대 약 330ms).

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. `dumpsys battery` 폴백 출력 형식(`temperature: NNN`)과 adb shell의 sysfs 읽기 권한, asks 스레드 비동기 읽기, 배터리 줄·진단 요약·통합 보고서·Doctor 4번 행의 읽기 출처 표시와 360dp·태블릿 가로 줄바꿈·TalkBack, Glossary 우선순위 참고표 대화상자의 높이·줄바꿈은 기기 확인이 필요합니다.
- 우선순위 숫자(130/121/110/90/80/70/0)는 해외 OnePlus 15T/ColorOS 17 분석표의 값이며 OPD2515에서 검증되지 않았고 빌드·기기마다 다를 수 있습니다. sysfs와 `dumpsys battery`가 모두 실패하면 배터리 온도는 미확인으로 남고 발열 일시 중단은 걸리지 않습니다.
- OTA 주의는 해외 README의 일반적 경고이며 실제로 어느 ColorOS 업데이트부터 달라지는지는 확인하지 않았습니다.

## 0.1.4 (2026-12-28)

`v0.1.3` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 14). **과열 시 자동 재투표 일시 중단 안전 토글(기본 OFF·40.0/38.0°C 히스테리시스)**, **Broker 자동 재투표 루프·STATUS 연동(thermalPaused)**, **자체 발굴 1건(투표는 요청일 뿐 — 발열 보호 80 > PRIORITY_MEMC 70, dsk66625·snoozeGG/LSFG4-Android)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **권한 9개 그대로(새 권한 없음), `.github/workflows` 추가 없음, OPD2515 실기기 검증 전입니다.**

### 새 기능

- **과열 시 자동 재투표 일시 중단 토글 (기본 OFF, v0.1.4):**
  - 120Hz 페이지 자동 재투표 접기(`f2`)에 `smoothThermalPause` 토글(`s_thermal_pause`/`s_thermal_pause_about`, 6개 언어)을 추가했습니다. `Link.prefs`의 `thermalPause`(기본 `false`)에 저장하고 `Link.send()` → `Broker.set()`으로 전달합니다. 새 권한은 없습니다.
  - 켜 두면 배터리가 **40.0°C 이상**일 때 **자동 재투표만** 일시 중단하고 **38.0°C 이하**로 내려오면 자동 재개합니다(`Vrr.thermalPaused(enabled, wasPaused, tempC)` — 두 값 사이에서는 이전 상태 유지). **수동 120Hz 투표·앱별 지정·타일 투표는 이 경로를 거치지 않아 언제든 허용**됩니다.
  - 온도 읽기 실패·NaN·범위 밖(-40..100°C 밖)일 때는 **일시 중단하지 않음**(기존 동작 유지, 거짓 차단 방지). 토글을 끄면 즉시 해제됩니다.
- **Broker 판정 연동 (`thermalPause`·`readBatteryTempC`·`STATUS.thermalPaused`):**
  - `Broker`에 `volatile thermalPause`, `volatile thermalPaused`, `volatile batteryTempC`를 추가하고, 1초 `tick()`의 `maybeRevote()` 맨 앞에서 sysfs `/sys/class/power_supply/battery/temp`(0.1°C 단위)를 20초 캐시로 읽어(`Vrr.parseBatteryTempTenths`) 히스테리시스 상태를 갱신합니다 — 보간 중이 아니어도 갱신되어 `STATUS`가 실제 현재 상태를 답합니다.
  - `Vrr.shouldRevote(..., thermalPaused)` 13인자 오버로드(기존 12인자 오버로드는 `false`로 위임)로 일시 중단 중에는 자동 재투표를 보내지 않습니다. `STATUS` 번들에 `thermalPause`, `thermalPaused`, `batteryTempC`를 포함합니다.
- **일관된 표시 (`Vrr.thermalPauseLine` — 꺼짐 / 감시 중 / 작동 중 / 온도 미확인):**
  - **120Hz 페이지 상태 줄**(`smoothThermal`, 배터리 줄·발열 캡션 바로 아래), **120Hz Doctor 4번 행 근거**(`docDetailText(DOC_ACTIVE)`, 카드·행 다이얼로그·보고서 공통), **진단 요약**(`diagnoseLocked`의 `- 발열 시 자동 재투표 일시 중단:`), **통합 상태 보고서**(`Vrr.stateReport`, `StatusIn.thermalPause/thermalPaused`)에 같은 문장을 표시합니다. 앱 쪽 상태는 Broker STATUS의 `thermalPaused`(히스테리시스)를 쓰고, Broker 미연결 시에는 앱의 배터리 읽기로 40°C 기준을 계산합니다(`ColorOs.thermalPausedNow`).
  - 40°C 발열 보호 캡션(`s_battery_heat_caption`)도 “[과열 시 자동 재투표 일시 중단]을 켜 두세요”를 함께 안내하도록 6개 언어를 다듬었습니다.
  - **백업/복원**: `Vrr.Config.thermalPause`(기본 OFF)를 `exportBackup`에 쓰고 `parseBackup`에서 **선택 필드**로 받습니다(0.1.3 이하 백업은 꺼짐으로 복원, 숫자·문자열은 `field:thermalPause:not_boolean`으로 거부). `diffBackup` 미리보기와 `ColorOs.export`/`importConfig`에도 반영합니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 투표는 요청일 뿐, 발열 보호가 우선 (v0.1.4):**
  - [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)는 “投票只说明系统接收的刷新率请求。静止降频、温控或应用策略都可能让实时模式低于目标值”(투표는 시스템이 받아들인 요청일 뿐, 유휴·발열·앱 정책이 실제 모드를 낮출 수 있음)과 `OplusRefreshRateCore` 우선순위 표(**발열 80 > PRIORITY_MEMC 70**)를 적고 있습니다. [snoozeGG/LSFG4-Android](https://github.com/snoozeGG/LSFG4-Android) 2026-12-24 사전판은 기본 꺼짐 `Keep 120 Hz (test)`가 더 많은 배터리를 쓴다고 안내합니다. 상류 qoqoqi 0.25는 여전히 최신(2026-12-27)입니다.
  - 반영: 토글 설명(`s_thermal_pause_about`)에 “뜨거울 때 다시 투표해도 발열 보호(80)가 투표(70)보다 우선해 실제 모드는 60Hz에 머물 수 있다”는 주의와 출처를 넣고, 토글을 **기본 OFF**로 두어 배터리·발열 부담을 사용자가 선택하게 했습니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 문서·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - JSON 파서: 숫자 `0` 뒤에 바로 숫자가 오는 `01`류를 컨테이너의 “comma” 오류가 아니라 `number` 오류로 즉시 거부하도록 보강(이미 전체 거부되던 입력의 진단 정확도).
  - `Vrr.mask` 보강: Slack 인커밍 웹훅 URL(`hooks.slack.com/services/...`), GitLab 러너/에이전트 토큰(`glrt-`·`glcbt-`·`glimt-`·`gloas-`), X API Bearer 키(앞 22개 `A` + 긴 base64 꼬리 — Discord 웹훅 규칙 뒤에 배치해 기존 `[webhook]` 결과 유지).
  - 새 순수 함수 `thermalPaused`, `parseBatteryTempTenths`, `thermalPauseLine`, `shouldRevote(..., thermalPaused)`; `Config.thermalPause`, `DoctorIn/Doctor.thermalPause/thermalPaused`, `StatusIn.thermalPause/thermalPaused`. `Vrr.VERSION_CODE = 14`.
  - `clip` 서로게이트 경계·`parseBackup` 엄격성·`parseHistory` 복구·ReDoS 선형성은 재점검 결과 추가 결함 없음(새 마스킹 패턴 3종 포함 적대 입력 84종 통과).
- **Broker.java**
  - `tell()`이 `tellWriter = true`로 둔 뒤 `new Thread(...).start()`가 실패하면(HUD·제어 출력 채널) 영구 고착되던 문제를 `RuntimeException | Error` 잡아 플래그를 되돌리도록 수정.
  - `run()`의 `appops` 시작 프로세스가 stdout/stderr를 읽거나 닫지 않던 것을 `revoke` 경로처럼 `redirectErrorStream(true)` + `finally`에서 스트림 닫기로 정리(파이프·fd 누수 방지).
  - 새 `readBatteryTempC()`(sysfs, 20초 캐시, 실패 시 NaN), `STATUS`에 `thermalPause`/`thermalPaused`/`batteryTempC`, `set()`에서 토글 OFF 시 즉시 해제.
- **MainActivity.java**
  - `act()`가 `Exception`만 잡아 작업 중 `Error`가 나면 `acting`이 영구히 true로 남아 모든 ColorOS 버튼이 죽던 문제를 `Throwable`로 수정.
  - `reread()` 작업 스레드가 `ColorOs.diagnose()` 예외를 잡지 않아 `rereading`·`copyDiagAfterReread`가 고착되던 문제를 수정(실패 문구 표시 후 메인에서 플래그 해제).
  - `applyBackup()` 스레드의 예상 밖 `Throwable`을 잡아 토스트로 알리도록 보강(조용히 아무 일도 안 일어나는 클릭 방지).
  - 120Hz 페이지 상태 줄(`smoothThermal`), 토글(`smoothThermalPause`), `reportInputs()`의 thermal 입력 연결.
- **ColorOs.java**
  - `refreshDoctor`에 `thermalPause/thermalPaused` 입력, `thermalPausedNow` 도우미, `diagnoseLocked`에 발열 일시 중단 줄·발열 캡션 문구 갱신, `export`/`importConfig`에 `thermalPause` 반영.
- **Update.java · Glossary.java · Shortcuts.java · SmoothOsTileService.java** — 전수 재점검 결과 이번 버전에서 새로 고칠 결함 없음(기존 가드·`Exception|Error` 처리·`AtomicBoolean` 경합 수정 유지 확인).

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 토글 UI·120Hz 페이지 상태 줄·Doctor 4번 행 문장·진단 요약·통합 보고서·백업 Diff의 360dp/태블릿 가로 줄바꿈과 TalkBack, sysfs `/sys/class/power_supply/battery/temp`의 adb shell 읽기 권한과 실제 발열 시 일시 중단·38°C 이하 재개 동작은 기기 확인이 필요합니다.
- 40.0°C/38.0°C는 일반적 배터리 발열 보호 구간을 보수적으로 잡은 값이지 기기의 열 정책 API를 읽은 것이 아닙니다. 온도를 읽지 못하면(브로드캐스트·sysfs 모두) 일시 중단하지 않습니다.
- 앱 쪽 표시는 Broker STATUS의 `thermalPaused`를 쓰며, Broker 미연결 시에는 앱의 배터리 읽기로 40°C 기준을 계산합니다(히스테리시스는 Broker만 유지). 수동 투표는 이 토글과 무관하게 항상 동작합니다.

## 0.1.3 (2026-12-28)

`v0.1.2` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 13). **미설치 앱 프리셋만 일괄 정리(확인 창·최대 20개+외 N개)**, **120Hz 페이지·진단·통합 보고서의 배터리 온도 한 줄과 40°C 발열 캡션**, **자체 발굴 1건(qoqoqi v0.25 README — 뜨거울 때 120Hz 유지 끄기)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 이번에도 하지 않았습니다.**

### 새 기능

- **미설치 앱 프리셋만 일괄 정리 (`[미설치 프리셋 정리 (N개)]`, v0.1.3):**
  - `appRate.*` 프리셋 중 실제로 `PackageManager.NameNotFoundException`으로 확인된 미설치 앱이 1개 이상일 때만 앱별 주사율 접기에 버튼을 표시합니다(`Vrr.uninstalledPresets`, `MainActivity.pruneCandidates`). 설치 여부는 `NameNotFoundException`만 미설치로 보고 제한·오류(`RuntimeException`)는 설치됨으로 보수 처리하며, 화면을 다시 열 때 캐시를 비워 다시 확인합니다.
  - 탭하면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`에 지울 패키지 목록을 보여 줍니다. 최대 20개(`Vrr.PRUNE_LIST_MAX`)를 `• 패키지명`으로 나열하고 나머지는 `… 외 N개`(`s_preset_prune_more`, 6개 언어)로 표시합니다(`Vrr.pruneListText`). 패키지명은 control 문자를 제거하고 80자로 자릅니다.
  - 확인하면 `ColorOs.clearPresets(context, packages)`가 그 패키지들의 `appRate.*`만 삭제합니다. **설치된 앱 프리셋·전역 120Hz 투표·자동 재투표·주사율 설정·테마·언어는 그대로**이며, 기기의 시스템 메모리에 이미 보낸 지정은 기존과 같이 재부팅 전까지 남습니다. 결과는 `미설치 프리셋 N개를 정리했습니다.`로 알립니다.
- **배터리 온도 한 줄 표시 (v0.1.3, 발열 주의 연동·권한 추가 없음):**
  - 기존 `ColorOs.readBatteryTempC()`(권한 없는 `ACTION_BATTERY_CHANGED` 스티키 브로드캐스트, 20초 캐시) 값을 **120Hz 페이지 상태 요약**(`smoothBattery`)·**진단 요약**(`diagnoseLocked`, `- 배터리: XX.X°C`)·**통합 상태 보고서**(`Vrr.stateReport`, `StatusIn.batteryTempC`)에 `배터리 XX.X°C`로 간결하게 표시합니다(`Vrr.batteryLine`/`batteryTempText`). 읽기 실패·비정상 값은 `미확인`으로 표시합니다.
  - 40°C 이상(`Vrr.thermalCaution`)이면 **발열 보호 주의 캡션**(`s_battery_heat_caption`, 6개 언어)을 120Hz 페이지·통합 보고서·진단 요약에 붙여 “시스템이 화면을 60Hz로 제한할 수 있으니 뜨거운 동안은 자동 재투표를 잠시 끄세요”라고 안내합니다. 새 권한은 없습니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 뜨거울 때 120Hz 유지 끄기 (v0.1.3):**
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25** README 문제 해결 표는 “The device gets too hot → Home → **Keep 120 Hz** off — Lets the system go down to 60 Hz when hot. 60 fps games are not interpolated meanwhile.”라고 안내합니다(검색 시점 2026-12-28 최신은 여전히 **0.25**, 2026-12-27).
  - 반영: 위 발열 보호 캡션에 “뜨거운 동안은 자동 재투표를 잠시 끄세요”를 넣어, 발열 시에는 120Hz를 계속 되밀지 말고 시스템이 60Hz로 내려가도록 두는 편을 안내합니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·이 릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - `clean`/`foldSpaces`가 유효한 서로게이트 쌍(이모지)까지 서로게이트로 보고 지워 앱 이름 검색·정리에서 이모지가 사라지던 결함 수정 — 이제 유효한 쌍은 그대로 보존하고 외톨이 반쪽만 제거합니다.
  - `Vrr.mask` 보강: xAI(`xai-`), Groq(`gsk_`), Perplexity(`pplx-`), Linear(`lin_api_`), Replicate(`r8_`), Neon(`npg_`), Supabase(`sbp_`), Vercel(`vercel_`), Docker(`dckr_pat_`/`dckr_oat_`), DigitalOcean OAuth(`doo_v1_`), Mailgun(`key-`+32 hex), Twilio Account SID(`AC`+32 hex), 점으로 구분한 Cisco MAC(`aabb.ccdd.eeff`), 국제 형식 한국 휴대전화(`+82 10-1234-5678`).
  - 새 순수 함수 `uninstalledPresets`, `pruneListText`, `batteryTempText`, `batteryLine`, `batteryHeatCaption`; `StatusIn.batteryTempC`와 통합 보고서 배터리 줄. `Vrr.VERSION_CODE = 13`.
  - `Vrr.clip`의 서로게이트 경계·JSON 파서 엄격성(`depth`, 비유한 숫자, 중복 키, 외톨이 서로게이트, 뒤따르는 쓰레기)·`parseHistory` 8KB 복구·`evaluateDoctor`는 재점검 결과 위 결함 외 추가 문제 없음.
- **ColorOs.java**
  - `readDisplay`가 `hz`를 먼저 쓰고 `supportedHZ`/`maxHz`를 뒤에 쓰던 부분 갱신을 지역 변수 계산 후 한 번에 게시하도록 수정(예외 시 이전·새 값이 섞이지 않음).
  - `restoreSettingsLocked(c, (String[]) null)` NPE 가드, `importConfig`가 수작업 `Config`의 theme/language/cooldown/floor/peak/min/user/oplus/appRates를 정제·범위 제한·128개 상한으로 저장하도록 보강, `readBatteryTempC(null)` 가드, `getApplicationContext()`로 스티키 브로드캐스트 읽기.
  - `clearPresets(c, Collection<String>)` 추가(지정 패키지의 `appRate.*`만 삭제), `diagnoseLocked`에 배터리 줄·40°C 캡션 추가.
- **Broker.java**
  - `onTransact(STATUS)`가 바인더 스레드에서 읽는 `autoRevote`·`revoteCooldownSec`·`lastRevoteAt`·`revoteWindowStart`·`revotesInWindow`·`revotesTotal`·`curHz`·`maxHz`·`captureAfterRevote`를 `volatile`로 바꿔 안전하게 게시.
  - `run(a)`의 `a[0]` 인자 가드, `set(Bundle)`의 null 번들 가드.
- **Update.java**
  - 다운로드 작업 스레드가 `Exception`만 잡아 `Error`에서 `busy`가 영구히 true로 남던 문제를 `Exception | Error`로 수정. `cancelOld`의 null context/JobScheduler/NotificationManager 가드.
- **Shortcuts.java**
  - `ShortcutManager.setDynamicShortcuts(list)`가 `false`를 반환해도 성공으로 기록해 영구히 재시도하지 않던 문제 수정 — 실패 시 60초 뒤 재시도합니다.
- **SmoothOsTileService.java**
  - 타일 연타 시 `working` 검사·설정 경합으로 두 번 투표가 나갈 수 있던 문제를 `AtomicBoolean.compareAndSet`으로 수정. su 미확인 경로에서 앱 열기 전에 작업 플래그를 해제하고, 작업 스레드 시작 실패 시에도 플래그가 고착되지 않게 했습니다.
- **MainActivity.java**
  - 앱 필터 칩의 초기 `check()`가 목록·안내 뷰 생성 전에 리스너를 불러 이전 빌드의 뷰를 만지던 순서를 목록 생성 뒤로 이동.
  - 배터리 한 줄·발열 캡션·미설치 프리셋 정리 버튼/확인 창/후보 계산 연결, 통합 보고서 입력에 배터리 추가.
  - `act`/`reread` 작업 스레드 생성 실패 시 `acting`/`rereading` 플래그 고착 방지.
- **Glossary.java** — 재점검 결과 추가 결함 없음.

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. `[미설치 프리셋 정리 (N개)]` 버튼·확인 창(최대 20개+외 N개)과 삭제 동작, 120Hz 페이지 상태 요약의 `배터리 XX.X°C` 줄·40°C 발열 캡션, 진단 요약·통합 보고서의 배터리 줄의 360dp/태블릿 가로 레이아웃과 TalkBack은 기기 확인이 필요합니다.
- 배터리 온도를 못 읽으면 `미확인`으로 표시하며, 40°C 기준은 일반적 배터리 발열 보호 구간을 보수적으로 잡은 값이지 기기의 열 정책 API를 읽은 것이 아닙니다(새 권한 없음).
- 미설치 판정은 `NameNotFoundException`만 미설치로 보고 제한·오류는 설치됨으로 처리합니다. 정리는 사용자가 확인한 뒤에만 해당 `appRate.*`만 지우며, 설치된 앱 프리셋·전역 120Hz 투표·설정은 건드리지 않습니다.

## 0.1.2 (2026-12-28)

`v0.1.1` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 12). **앱별 프리셋 필터 칩(전체/지정됨/미지정·개수·미설치 표시)**, **120Hz Doctor 요약 배지와 필터 개수 연동**, **자체 발굴 1건(배터리 40°C 이상 발열 보호 주의 — qoqoqi 0.24)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 이번에도 하지 않았습니다.**

### 새 기능

- **앱별 프리셋 필터 칩 (`전체 / 지정됨 / 미지정`, 개수 표시) + 미설치 표시 (v0.1.2):**
  - 검색 칸 아래에 컴팩트 알약 필터 칩 3개(`전체 N` / `지정됨 N` / `미지정 N`)를 `Ui.choice`로 추가했습니다. 각 칩은 전체/저장 프리셋이 있는 앱/없는 앱의 현재 개수를 보여 주고, 검색어와 필터는 AND로 함께 거릅니다(`Vrr.appFilterMatch`). `지정됨` 필터로 저장 프리셋만 모아 빠르게 확인·수정·해제할 수 있습니다.
  - 저장된 프리셋 중 현재 기기에 설치되지 않은 패키지는 행 둘째 줄에 **`(미설치)`**(`s_app_uninstalled`, 6개 언어)를 붙여 정직하게 표시합니다. **자동 삭제는 하지 않으며**, 사용자가 직접 정리합니다. 설치 여부는 `PackageManager.getApplicationInfo`로 판정하되 이름 없음(`NameNotFoundException`)만 미설치로 보고 제한·오류는 보수적으로 설치됨 처리하며, 화면을 다시 열 때 한 번 다시 확인합니다.
  - 결과가 0건이면 원인별 안내(검색만 / 지정됨 없음 / 미지정 없음 / 검색+필터 동시)를 보여 주고 **`[필터·검색 초기화]`** 버튼 하나로 검색어와 필터를 함께 되돌립니다(`Vrr.appEmptyKey`).
- **120Hz Doctor 요약 배지 + 필터 개수 연동 (v0.1.2):**
  - Doctor 카드 맨 위에 순수 `#FFFFFF`/`#000000` 모노크롬 요약 배지 3개 **`확인 N` / `주의 N` / `미확인 N`**를 추가했습니다(`Ui.badge`, 48dp 터치 높이·리플·포커스 링, 360dp에서 줄바꿈). 주의가 1개 이상이면 주의 배지만 반전 채움 스타일로 강조합니다.
  - **`[전체 N / 조치 필요 N]`** 필터 칩 라벨에도 개수를 표시하고, 주의 배지를 탭하면 `조치 필요` 필터, 확인·미확인 배지를 탭하면 `전체` 필터로 전환됩니다. `먼저 할 일` 줄과 7행·개수는 같은 `Vrr.docCounts`에서 계산해 카드·필터·통합 보고서가 어긋나지 않습니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 발열 보호로 낮아진 주사율 주의 (v0.1.2):**
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.24**(2026-12-26)는 “화면을 120Hz로 맞추고, 기기가 뜨거워 시스템이 60Hz로 묶을 때도 풉니다”, **0.22.2**는 “발열 때문에 시스템이 주사율을 낮추면 그대로 따르고”라고 기록합니다(검색 시점 2026-12-28 기준 최신은 여전히 **0.25**, 2026-12-27). 강제·재투표가 발열 보호를 계속 되돌릴 수 있다는 뜻입니다.
  - 반영: `Vrr.thermalCaution(float)`(배터리 40°C 이상·100°C 이하)과 `ColorOs.readBatteryTempC`(권한 없이 `Intent.ACTION_BATTERY_CHANGED` 스티키 브로드캐스트의 `EXTRA_TEMPERATURE`를 읽어 20초 캐시)를 추가해, 활성 모드가 최대보다 낮은 Doctor 4번 행이 `주의`이고 배터리가 뜨거우면 **“배터리 N°C(발열 주의) — 기기가 뜨거워 시스템이 발열 보호로 주사율을 낮췄을 수 있습니다. 식은 뒤 다시 확인하고, 뜨거운 상태에서 투표를 반복하지 마세요.”**(`s_doc_r4_heat_hint`, 6개 언어)를 표시합니다. 카드·행 다이얼로그·통합 보고서에 자동으로 들어가며, **새 권한은 없습니다.** 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·릴리스 노트에 기록했습니다. 40°C는 일반적 배터리 발열 보호 구간을 보수적으로 잡은 값이며 기기의 열 정책 API를 읽은 것이 아닙니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **MainActivity.java**
  - **첫 화면 구축 중 Doctor 필터 `check()`가 행 생성 전에 리스너를 동기 호출해 `docRow[]`가 null인 상태로 `renderDoctor()`를 부르던 잠재 크래시(NullPointerException) 수정** — 필터 초기 선택을 7행·빈 안내 문구 생성 뒤로 옮기고 `renderDoctor()`에 빌드 완료 가드를 추가했습니다.
  - 앱 목록: `fillAppList(chosen)`의 null 집합 가드, 설치 여부 캐시(`appInstalled`), 앱 아이콘 조회의 `RuntimeException` 가드, 화면 재개 시 설치·라벨 캐시만 비워 다시 확인(체크 상태는 유지).
  - Doctor 요약 배지는 텍스트가 바뀔 때만 갱신(`Ui.say`), 필터 칩 개수·배지 스타일·내용 설명을 같은 카운트로 갱신.
- **Vrr.java**
  - `shouldRevote`가 `currentHz`/`maxHz`의 `NaN`을 모든 비교에서 false로 통과시켜 자동 재투표를 보내던 결함 수정(NaN은 투표하지 않음).
  - `evaluateDoctor`: `parsed=true`지만 `hz`가 `NaN`/0 이하/1000 초과인 활성 모드를 `주의`가 아닌 `미확인`으로 판정. 설정값 `pad/peak/min`은 `clip` 전에 `clean`해 다른 앱이 설정 키에 넣은 제어문자·줄바꿈이 Doctor 카드·행 다이얼로그·보고서 줄을 깨지 않게 했습니다.
  - `Vrr.mask` 보강: **Notion 통합 토큰 `ntn_…`·레거시 `secret_…`**, **Google OAuth 리프레시 토큰 `1//0…`**, **점 구분 전화번호(010.1234.5678 / 02.1234.5678)**, **`::`로 끝나는 IPv6(fe80::)**. 기존 시각·날짜·버전·비율·패키지명 보존 유지.
  - 새 순수 함수: `docCounts`, `docRowMatches`, `appFilterMatch`, `appEmptyKey`, `appRowAbout`, `thermalCaution`. `Vrr.VERSION_CODE = 12`.
- **ColorOs.java**
  - `loadHistoryLocked`의 이중 검사 잠금 순서 수정: `publishHistory()`보다 먼저 `histLoaded = true`를 쓰던 경쟁 때문에 다른 스레드가 직후 빈 목록을 읽을 수 있던 문제. `checkRoot`에 synchronized로 동시 `su` 방지.
  - `appRates(c, pkgs, id)`의 null 컬렉션 NPE, `applySettingsLocked`의 null 맵 NPE 가드. `readBatteryTempC` 추가(권한 없음, 20초 캐시).
- **Broker.java**
  - `update()`가 지원 모드 목록의 최고가 60Hz(또는 60Hz 패널)여도 `maxHz`를 120으로 덮어쓰던 결함 수정 — 실제로 읽은 모드가 있으면 그 최고값을 그대로 쓰고, 읽지 못했을 때만 이전 값/120으로 폴백합니다.
- **Update.java**
  - 릴리스에 `.sha256` 자산이 있는데 체크섬을 받지 못하면 검증을 건너뛰고 다운로드하던 문제 → 오류로 중단·재시도.
  - `check(c, null)`의 NPE 가드, 다운로드 스레드 생성 실패 시 `busy` 고착 방지, `installed()`가 `SecurityException` 등 `RuntimeException`도 설치 버전 표시로 폴백.
- **Shortcuts.java**
  - 재시도 간격을 벽시계(`currentTimeMillis`)에서 단조 시계(`elapsedRealtime`)로 바꿔 시계를 뒤로 돌려도 재시도가 영구히 막히지 않게 했습니다.
- **Glossary.java / SmoothOsTileService.java** — 재점검 결과 추가 결함 없음.
- **테스트:** `VrrTest.v012()` 추가 — 새 6개 언어 키 17개·형식 인자, Doctor 카운트·필터 규칙, 앱 필터·빈 원인·`(미설치)` 행 문구, 발열 주의(경계 39.9/40/45/100.1/NaN, Doctor 4행·보고서·행 다이얼로그), `shouldRevote` NaN, NaN 활성 모드·설정값 제어문자 정제, 마스킹 5종(토큰은 런타임 조합). ReDoS 적대 입력 75종(최대 약 190ms). **`VrrTest` 7,683검사.**

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 앱 필터 칩 3개와 `(미설치)` 표시, Doctor 요약 배지·탭 전환의 360dp/태블릿 가로 레이아웃과 TalkBack, 배터리 온도 읽기(`ACTION_BATTERY_CHANGED` 스티키 브로드캐스트의 온도 값·단위)와 40°C 기준 표시는 기기 확인이 필요합니다.
- 발열 보호 주의는 배터리 온도만 보는 보수적 안내이며, 기기의 실제 열 스로틀링·발열 정책을 읽는 API는 쓰지 않았습니다(새 권한 없음). 배터리 온도를 못 읽으면 표시하지 않습니다.
- `(미설치)` 판정은 `NameNotFoundException`만 미설치로 보고, 제한·오류는 설치됨으로 보수 처리합니다. 미설치 앱의 저장 프리셋은 자동 삭제하지 않습니다.

## 0.1.1 (2026-12-28)

`v0.1.0` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 11). **120Hz Doctor 행별 원탭 상세/조치 다이얼로그**, **통합 120Hz 상태 보고서 공유(`ACTION_SEND`)**, **자체 발굴 1건(맨 앞 앱이 스스로 요청하는 낮은 주사율 주의 — qoqoqi 0.23.3)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 이번에도 하지 않았습니다.**

### 새 기능

- **120Hz Doctor 행별 원탭 상세/조치 다이얼로그 (`Vrr.docRowDialogText` · `Vrr.doctorRowFixText`, v0.1.1):**
  - Doctor 카드의 **7행 각각을 탭**하면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`가 열립니다(행은 리플·포커스가 있는 탭 가능한 행, 안내 문구 `s_doc_tap_hint` 추가). 다이얼로그는 ① **현재 판정**(`확인됨`/`주의·조치 필요`/`미확인`) ② **실제로 읽은 근거**(카드와 같은 `Vrr.docDetailText`) ③ **쉬운 한 줄 설명·주의점**(Glossary 연동: 행에 매핑된 용어의 핵심·주의) ④ **그 행의 복사 전용 맞춤 명령**(비루팅/임시 루팅(su) 구역을 머리글로 분리, allowlist 검증)을 보여 주고, 하단 **`[이 명령 복사]`** 버튼이 화면에 보인 명령을 그대로 클립보드에 복사합니다.
  - 조치가 필요 없는 행(`확인됨`/`미확인`)은 **읽기 전용 확인 명령**을 보여 줍니다(예: 1행 `su -c id`, 2행 `dumpsys oplus_vrr_service`, 4행 `cmd display get-active-mode 0`, 5행 설정 읽기, 7행 timestats). 조치가 필요한 행은 기존 `doctorFixText`와 **같은 행별 명령 생성기(`addWarnRowCommands`)**를 공유해 문구가 어긋나지 않습니다. 앱은 어떤 명령도 자동 실행하지 않습니다.
  - **용어 설명 2개 추가:** `Glossary`에 **보간 도우미 / 임시 루팅(su)**(`helper`)와 **활성 디스플레이 모드**(`active_mode`)를 더해(총 10개, 6개 언어) 7행 모두에 최소 하나의 용어가 연결됩니다. 접이식 용어 설명 카드에도 함께 표시됩니다.
- **통합 120Hz 상태 보고서 공유 (`ACTION_SEND`, 권한 추가 없음, v0.1.1):**
  - Doctor 카드의 `[120Hz 상태 보고서 복사]` 옆에 **`[보고서 공유]`** 버튼을 추가했습니다. `Ui.actions`로 태블릿 가로에서는 나란히, 360dp 폰에서는 위아래로 놓이며 라벨은 줄바꿈됩니다.
  - 같은 보고서(`Vrr.stateReport`)를 **항상 `Vrr.mask`로 마스킹한 뒤** `Intent.ACTION_SEND`(`text/plain`, 제목 `SmoothOS 120Hz 상태 보고서`)로 Android 공유 시트에 넘깁니다. **새 권한·새 FileProvider 없음**(텍스트 공유만 사용), 공유할 앱이 없으면 클립보드에 복사하고 토스트로 알립니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 맨 앞 앱이 스스로 요청하는 낮은 주사율 주의 (v0.1.1):**
  - [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.23.3**은 “유튜브처럼 화면 맨 앞의 앱이 주사율을 직접 요청하면, 앱이 화면을 120Hz로 맞춰 두어도 Android가 그 요청을 따라 60Hz나 30Hz로 내렸다(24fps 영상처럼 자리가 남으면 그대로 둠)”고 기록합니다(0.25가 2026-12-27 최신).
  - 반영: 활성 모드가 패널 최대보다 낮아 Doctor 4번 행이 `주의`일 때, 근거 문장 뒤에 **“맨 앞의 영상 앱이 스스로 낮은 주사율(예: 30fps 영상의 60Hz)을 요청했을 수도 있습니다 — 그 앱을 닫거나 앱별 주사율로 지정한 뒤 다시 확인하세요.”**(`s_doc_r4_low_hint`, 6개 언어)를 붙여 TouchIdle과 다른 원인을 구분할 수 있게 했습니다. 이 문장은 카드·행 다이얼로그·상태 보고서에 모두 자동으로 들어갑니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - `RevoteBackoff`: **이상한 시계 오버플로 수정** — `now = Long.MAX_VALUE`에서 두 번째 `onRevote`가 `now + stepFor(stage)`를 넘겨 `until`이 **음수**가 되던 결함을 막았습니다. `onRevote`/`observe`/`noteBlocked` 모두 `sanitize` 뒤 `now <= 0 || now > MAX_TIME_MS`면 상태를 건드리지 않고 돌아가며, 그 뒤 정상 시계가 들어오면 백오프가 정상 동작합니다(회귀 테스트).
  - `docDetailText`: **범위 밖 행(음수·7 이상)이 FPS 문구를 돌려주던 결함**을 `""`로 수정. `docKeysSummary(null)` NPE 방지.
  - `q(String)`/`exportBackup`: 손으로 만든 `Config`의 null `theme`/`language`에서 NPE가 나던 문제를 빈 문자열로 내보내도록 수정. `diffBackup`의 앱 프리셋 미리보기 문구는 패키지명을 `clean()` 후 보여 제어문자가 미리보기를 깨지 않게 했습니다.
  - `stateReport`: null 버전이 `"null"`로 찍히던 문제를 `clean`·`clip`으로 수정. `docDetailText`의 4번 행 `주의` 근거에 자체 발굴 주의점을 추가.
  - `Vrr.mask` 보강: **Discord webhook URL**(`discord.com/api/webhooks/<id>/<token>`, ptb/canary 포함 → `[webhook]`), **한국 사업자등록번호**(`123-45-67890` → `[number]`), **긴 URL userinfo**(256자 제한 → 1,024자까지 마스킹)를 추가했습니다. 기존 시각·날짜·비율·패키지명·버전 보존 회귀 유지.
  - 새 순수 함수: `doctorRowFixText`, `docRowDialogText`, `addWarnRowCommands`, `addCheckRowCommands`. `Vrr.VERSION_CODE = 11`.
- **Update.java / AndroidManifest.xml / Lang.java / Glossary.java / MainActivity.java**
  - `Update.VERSION = "0.1.1"`, manifest `versionCode 11` / `versionName 0.1.1`, `tools/test.sh` 기대 versionCode 11.
  - `Lang`: v0.1.1 문구 16개 추가(6개 언어 — 행 탭 안내, 다이얼로그 4개 라벨·복사 버튼·복사 토스트, 4번 행 주의점, 보고서 공유 3개, 용어 2개×3문장), `s_whats_new_title/1/2/3`·`s_credit_text`를 v0.1.1로 갱신.
  - `MainActivity`: Doctor 행 클릭(`showDoctorRow`)·`shareReport()`(ACTION_SEND + `Vrr.mask`, 실패 시 클립보드), Doctor 복사/공유를 `Ui.actions` 행으로 정리, 탭 안내 줄 추가. 순수 `#FFFFFF`/`#000000` 배경, 글꼴 배율 상한(1.25×/1.2×) 유지.
  - `Glossary` 10개 용어(6개 언어)·`ColorOs`/`Broker`/`Shortcuts`/`SmoothOsTileService` 재점검에서 추가 결함 없음. **권한 9개 그대로(새 권한 없음), `.github/workflows` 추가 없음.**
- **테스트:** `VrrTest.v011()` 추가 — Glossary 10개·7행 전부 용어 연결, `docDetailText` 범위 밖 행, 4번 행 주의점, 행 다이얼로그 6개 언어·7행(판정·근거·용어·명령 포함), `doctorRowFixText` 3스타일·7행(CRLF/CR, 비루팅/su 구분, 확인 명령·조치 명령, hostile 프리셋 미유출, null/범위 밖 행), `RevoteBackoff` 이상 시계 오버플로·이후 정상 동작, `exportBackup` null 필드·`diffBackup` 제어문자·`stateReport` null 버전, 마스킹 3종. ReDoS 적대 입력 70종(최대 160ms, "mask json key long"). **`VrrTest` 7,345검사.**

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. Doctor 행 탭 다이얼로그의 360dp·태블릿 가로 레이아웃과 TalkBack, `[보고서 공유]`의 Android 공유 시트 동작·공유 대상 앱, 활성 모드 주의점 표시, 용어 2개 추가는 기기 확인이 필요합니다.
- 행 다이얼로그의 명령은 **복사 전용**이며 앱이 실행하지 않습니다. 확인 명령(비루팅/su)은 각 행의 실제 상태를 읽는 최소한의 명령만 보여 줍니다.
- 보고서 공유는 `text/plain` 텍스트만 보냅니다(파일 첨부·FileProvider 없음). 마스킹은 `Vrr.mask` 규칙을 따르며, 규칙에 없는 형식의 비밀값은 남을 수 있습니다.
- “맨 앞 앱이 스스로 낮은 주사율을 요청할 수 있다”는 점은 상류 qoqoqi CHANGELOG 0.23.3의 기록이며, OPD2515에서 유튜브 등으로 직접 재현하지 않았습니다.

## 0.1.0 (2026-12-28)

`v0.0.9` 바로 위에 업데이트할 수 있는 마이너 버전 도약입니다(versionCode 10). **자동 재투표 진동 방지 지수 백오프(`RevoteBackoff`)**, **원탭 `120Hz 상태 보고서 복사` 통합**, **자체 발굴 1건(되돌린 직후 주사율 진단 기록 — qoqoqi 0.23.5)**, **보안·파서·UI/UX 마이너 마감 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 이번에도 하지 않았습니다.**

### 새 기능

- **자동 재투표 진동 방지 백오프 (`RevoteBackoff`, v0.1.0):**
  - 기존 "10분에 8회" 한도·쿨다운·배터리 15% 하한 위에, **`Vrr.RevoteBackoff`**를 추가했습니다. **30초 안에 자동 재투표가 2번 몰리면** 다음 자동 재투표를 **1분 → 2분 → 4분 → 8분**(최대 8분, `STEP_MS`)으로 늦춥니다. 잦은 60↔120Hz 오르내림이 60Hz 고정보다 체감이 나쁘다는 원리(qoqoqi 0.23.5)를 반영했습니다.
  - **해제 조건:** 120Hz가 **60초 이상 안정 유지**되거나(패널 최대의 75% 이상, `STABLE_MS`), 사용자가 **[120Hz 투표]**를 성공적으로 보내거나 **[재투표 백오프 초기화]** 버튼을 누르면 단계·대기·군집 기록이 모두 0으로 돌아갑니다. 한 번의 딥(75% 미만)은 안정 타이머만 다시 시작합니다.
  - **재발(relapse) 단계 상승:** 백오프 대기 중 자동 재투표 기회가 막히면(`noteBlocked`) 다음 실제 재투표에서 단계가 1 오릅니다(최대 4단계=8분). 군집 없이 한 번 늦게 투표하면 단계는 유지되고, 다시 30초 안에 2번 몰리면 한 단계 오릅니다. 대기 중에는 `shouldRevote`가 참이어도 보내지 않습니다.
  - **시계 역행 안전:** NTP·수동 변경으로 시계가 **1분 넘게 뒤로** 가면 단계·대기·최근 기록을 지우고 새 타임라인으로 봅니다. 1분 이내 지터는 허용하되, `until`이 단계 최대 대기보다 더 앞서면 해제합니다. `now<=0`·범위 초과 시각도 예외 없이 0단계로 처리합니다. 남은 초는 단계 최대치로 잘라 표시합니다. `RevoteBackoff` 메서드는 `synchronized`라 브로커 메인 스레드와 `status()` 바인더 스레드가 안전하게 공유합니다.
  - **표시(6개 언어):** 120Hz 페이지 맨 위 **상태 줄(`재투표 백오프: …`)**, 주사율 방어 접기의 자동 재투표 아래 **설명·현재 상태 줄·`[재투표 백오프 초기화]` 버튼**, 그리고 **진단 요약**에 정직한 단계(예: `2단계 (2분)`)와 **다음 자동 재투표 가능 시각(남은 초)**을 표시합니다. 브로커가 연결되지 않았으면 `모름`/`확인 불가`로 정직하게 표시합니다.
  - **연결:** `Broker`가 `backoff`를 유지하고 `status` 번들에 `backoffStage`·`backoffUntil`·`backoffEscalations`·`lastRevoteHz`를 싣습니다. `Link.resetBackoff()`가 `backoffReset` 일회성 플래그를 실어 보내고, `ColorOs.vote(…, true)`가 성공하면 자동으로 초기화합니다.
- **원탭 `120Hz 상태 보고서 복사` 통합 (v0.1.0):**
  - Doctor 카드의 복사 버튼을 **`[120Hz 상태 보고서 복사 (민감정보 마스킹)]`**로 바꿨습니다. **`Vrr.stateReport(StatusIn)`**이 ① **120Hz Doctor 7행(확인/주의/미확인·먼저 할 일·행별 근거)** ② **마지막 점검 시각(24시간 경과·시계 역행 시 다시 확인 권장 포함)** ③ **최근 상태 변화(최대 5건, 최신순, `Vrr.recentChanges`)** ④ **투표 / 활성 모드 / timestats FPS / 재투표 백오프 상태** ⑤ **기기 환경(제조사·모델·Android·SDK·oplusrom·ota, 시리얼 등 민감정보 없음)**을 깔끔한 평문으로 합칩니다.
  - 복사는 항상 **`Vrr.mask(...)`를 거칩니다.** Doctor 문구·변화 문구·FPS 판정(`Vrr.verdictText`)·시각(`Vrr.time`)을 `Vrr`로 옮겨 카드·보고서·테스트가 같은 문구를 씁니다. `stateReport(null)`과 빈 입력도 예외 없이 모든 구역을 갖춘 보고서를 냅니다.
- **자체 발굴 (`web_search` 1회 — 원리만 참고, 코드 미복사) — 되돌린 직후 주사율을 진단 기록에 (v0.1.0):**
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.23.5·0.24**는 “**되돌린 횟수와 그 직후의 주사율을 진단 기록에 남깁니다**”라고 기록합니다. 0.24에서 실험 기능이던 ColorOS 120Hz 요청은 시험할 기기가 없어 제외됐고, **0.25(2026-12-27)**가 최신입니다.
  - 반영: `Broker.maybeRevote()`가 자동 재투표를 보낸 뒤 다음 틱에서 읽은 주사율을 **`lastRevoteHz`**로 기록하고(`captureAfterRevote`), 브로커 상태 번들·120Hz 페이지 재투표 통계 줄(`직후 N Hz`)·통합 보고서·진단 요약(`직후 주사율 X.X Hz`)에 표시합니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - `Vrr.mask` 누락 보강: **큰따옴표로 감싼 JSON 키**(`"password": "..."`, `'token': '...'`), **IPv6 zone ID**(`fe80::1%wlan0` — 주소와 함께 마스킹), **Amex 4-6-5 카드 번호**, **하이픈 없는 한국 유선전화**(`0212345678`), **Stripe webhook `whsec_`·PyPI `pypi-`·DigitalOcean `dop_v1_` 토큰**, **URL 쿼리 토큰**(`?access_token=…`·`&sig=…`)을 추가했습니다. 기존 시각·날짜·비율·패키지명·버전 보존 회귀 테스트를 유지합니다.
  - 새 공유 순수 함수: `RevoteBackoff`(1→2→4→8분·안정 60초·시계 역행·`stepFor`/`remainingSec`/`noteBlocked`/`observe`/`onRevote`/`reset`), `backoffText`, `recentChanges`, `changeText`, `docFirstText`/`docStateText`/`docDetailText`/`docKeysSummary`/`docUnset`, `time`, `verdictText`, `StatusIn`, `stateReport`. `VERSION_CODE=10`.
- **ColorOs.java / Broker.java / Link.java**
  - `ColorOs`: `romEnv`(기기 환경, 민감정보 없음) 캐시·`deviceEnv()`, 진단에 **자동 재투표 백오프 단계/다음 가능 시각**과 **직후 주사율** 줄 추가, 수동 120Hz 투표 성공 시 `Link.resetBackoff()`, `time()`/`verdictText()`를 `Vrr`로 위임.
  - `Broker`: `Vrr.RevoteBackoff backoff`(동기화), `status` 번들에 백오프·직후 주사율 필드 추가, `set(Bundle)`의 `backoffReset` 처리, `maybeRevote()`에서 `observe → shouldRevote → waiting/noteBlocked → onRevote` 순서, `update()`에서 재투표 다음 틱 주사율 캡처.
  - `Link`: `backoffReset` 원자적 일회성 플래그와 `resetBackoff()`.
- **Update.java / MainActivity.java / Glossary.java / Shortcuts.java / SmoothOsTileService.java**
  - `Update.VERSION = "0.1.0"`, `AndroidManifest.xml` versionCode **10** / versionName **0.1.0**, `tools/test.sh` 기대 versionCode 10.
  - `MainActivity`: 상태 줄 `smoothBackoffStatus`, 자동 재투표 접기의 설명·`smoothBackoffNote`·`smoothBackoffReset`(브로커 연결 시에만 활성), Doctor 복사 버튼 → 통합 보고서(`Vrr.mask`), Doctor 문구 헬퍼를 `Vrr` 위임, 변화 배지 문구를 `Vrr.changeText`로 통일, 재투표 통계에 `직후 N Hz` 표시. 모두 `Ui.text`/`Ui.note`/`Ui.button`/`Ui.actions`로 360dp·태블릿 가로 줄바꿈 구조이며 순수 `#FFFFFF`/`#000000`만 씁니다.
  - `Glossary`(용어 8개·Doctor 행 매핑)·`Shortcuts`(100자/10코드포인트 절단·60초 백오프)·`SmoothOsTileService`(초기화·작업 중 상태·API 34+ PendingIntent) 재점검에서 추가 결함 없음. **새 권한 없음(권한 9개 그대로), 글꼴 배율 상한(1.25×/1.2×) 유지, 접이식 설정 유지, `.github/workflows` 추가 없음.**
  - **테스트 코드 시크릿 스캐너 대응:** `VrrTest`의 가짜 토큰 리터럴(`ghp_…`, `github_pat_…`, `glpat-…`, `AIza…`, `xoxb/xoxc/xoxd/xoxe/xapp-…`, `npm_…`, `ya29.…`, `SG.…`, `hf_…`, `AKIA…/ASIA…`)을 전부 **런타임 조합(`cat(...)`)으로 바꿔** 저장소에 완전한 가짜 토큰 문자열이 남지 않게 했습니다.
- **테스트:** `VrrTest.v010()` 추가 — 백오프 기본 상승·1/2/4/8분 경계·8분 상한·30초 경계(30.000 vs 30.001초)·재발 없는 늦은 투표·안정 60초 경계(90Hz=75%)·화면 꺼짐/NaN/60Hz 패널·수동 리셋·시계 61초 역행/30초 NTP 지터/전진 점프/0·음수·Long.MAX_VALUE·6개 언어 문구·`recentChanges` 최신순/최대 5건/전체 6건·`changeText` 전 유형 6개 언어·Doctor 문구 6개 언어·`stateReport` 전 구역/마스킹/빈 입력/null/6개 언어·마스킹 신규 8종과 보존 문자열. ReDoS 적대 입력 65종(최대 165ms, "mask json key long"). **`VrrTest` 6,698검사.**

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 백오프 실제 효과(1→2→4→8분이 체감을 개선하는지), 120Hz 페이지 상태 줄·접기 안내·초기화 버튼·통합 보고서의 360dp·태블릿 가로 줄바꿈과 TalkBack, `lastRevoteHz` 표시는 기기 확인이 필요합니다.
- 백오프는 보간 프로그램(Broker)이 도는 동안에만 유지됩니다. 앱을 다시 열거나 보간을 끄면 상태가 초기화되고, 브로커가 연결되지 않았으면 진단·페이지에 `모름`/`확인 불가`로 표시됩니다.
- “되돌린 횟수와 직후 주사율을 진단에 남긴다”는 점과 0.24의 ColorOS 120Hz 요청 제외는 상류 qoqoqi의 기록이며, SmoothOS의 자동 재투표 자체 효과는 OPD2515에서 확인하지 않았습니다.
- 통합 보고서의 `직후 N Hz`는 재투표 **다음 틱(약 1초 뒤)**에 읽은 `Display.getRefreshRate()` 값이며, 그 사이 화면이 더 바뀌었을 수 있습니다.

## 0.0.9 (2026-12-28)

`v0.0.8` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 9). **상태 변화 감지·최근 점검 변화 이력(최대 16건·8KB 안전 복구)**, **비루팅(순정) 실전 체크 3가지**, **자체 발굴 1건(자동 재투표 오르내림 주의 — qoqoqi 0.23.5)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 이번에도 하지 않았습니다.**

### 새 기능

- **상태 변화 감지 & 최근 점검 변화 이력 (`DoctorHistory`, v0.0.9):**
  - `120Hz Doctor`·진단(`ColorOs.diagnoseLocked`)이 완료될 때마다 주요 스냅샷(**`boot_id`와 부팅 시각**, **`TouchIdle mEnable`**, **`mount --bind`** 상태, **`force_pad_floor_fps`**, **`peak_refresh_rate`**, **`min_refresh_rate`**, **실제 활성 모드 Hz**)을 `SharedPreferences`(`doctorHistory`)에 **최대 16건** 저장합니다(권한 추가 없음). 같은 상태가 반복되면 새 줄을 만들지 않고 마지막 기록의 시각만 갱신합니다.
  - **`Vrr.historyChanges(prev, cur)`**가 직전 기록과 비교해 **풀림/변경**을 판정합니다: `TouchIdle mEnable false → true`(풀림), `true → false`(개선), `mount on → off`(해제), `floor 60 → 0`(하한 하락), `peak 120 → 60`(상한 하락), `min` 상승, 실제 활성 모드 하락, **재부팅 감지**(`boot_id` 불일치 또는 부팅 시각 1분 이상 차이). 읽지 못한 값(`""`, 예: 비루팅의 mount·dumpsys 실패의 TouchIdle)은 변화로 세지 않습니다. `null`은 미설정(0)으로 비교합니다.
  - 변화가 있으면 **120Hz 페이지 맨 위에 순수 단색 `Ui.panel` 변화 경고 배지**(제목 `지난 점검과 달라졌습니다`, 항목별 `A → B` 줄, 마지막에 `[진단 새로 읽기]`로 재확인 안내)를 표시하고, Doctor 카드 아래 **접이식 `최근 점검 변화 이력` 카드**(최신순 최대 16건, `MM-dd HH:mm:ss · TouchIdle mEnable=… · mount=… · floor=… · peak=… · min=… · 활성=… Hz`)에 **`[이력 비우기 (N건)]`** 버튼을 둡니다. 버튼은 개수가 0건이면 숨기고, 누르면 **순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog` 확인 창에 지울 개수**를 표시한 뒤에만 지웁니다(주사율 설정·앱 프리셋·120Hz 투표·등록은 유지).
  - **손상·8KB 경계 안전 복구:** `Vrr.parseHistory`는 손상된 JSON·비정상 필드 타입·재정의/오염된 값(`NaN`, `1e999`, 음수/소수 시각, 오버플로, 잘못된 `touch`/`mount` 값)에도 예외를 던지지 않고, 완전한 항목만 골라 살립니다. 8KB(`HISTORY_BYTES`)를 넘으면 8KB에서 잘라 남은 완전한 항목을 복구(`salvageHistory`)하고, 값은 ASCII 허용 범위·길이(32자, `boot_id` 64자)로 정리해 기록합니다. `exportHistory`는 16건 상한과 8KB 상한을 지킵니다.
  - `ColorOs.historyEntries()`는 잠금 안에서 만든 **읽기 전용 목록**을 게시해 매초 UI 갱신과 기록 스레드가 경합하지 않습니다. `ColorOs.clearHistory()`는 이 목록만 지우고 삭제 개수를 돌려줍니다.
- **비루팅(순정) 실전 체크 3가지 (v0.0.9):**
  - 120Hz Doctor 카드 아래 접이식 **`비루팅(순정) 실전 체크 3가지`** 안내(6개 언어)에 비루팅 사용자가 자주 막히는 지점을 정리했습니다: ① **시스템 디스플레이 설정**이 화면 주사율 ‘높음’/‘자동’인지(‘표준/60Hz’면 120Hz 투표도 무시) ② **게임 어시스턴트**에 게임을 등록했는지 ③ **전역 120Hz 투표 ↔ 앱별 지정**의 배타성(Doctor 6번 행의 충돌 안내와 연결).
  - 도입 문구에 해외 기기·앱 보고를 바탕으로 한 정리이며 OPD2515 실기기에서 모두 확인하지는 못했다고 명시합니다.
- **자체 발굴 (`web_search` 1회, 원리만 참고, 코드 미복사) — 자동 재투표 오르내림 주의 (v0.0.9):**
  - [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.23.5·0.24**는 **OPPO OPD2515(Android 17)**에서 앱의 낮은 주사율 요청을 막는 설정을 새로 넣자 화면이 120Hz로 돌아왔다고 기록합니다. 또한 화면이 떨어질 때 바로 120Hz로 되돌리되 **30초 안에 6번 떨어지면 1·2·4·8분으로 쉬는(back-off)** 전략을 쓰는데, 이유는 **“자주 오르내리면 가만히 60Hz로 있는 것보다 보기 나쁘다”**는 관찰 때문입니다.
  - 반영: 주사율 방어 접기의 자동 재투표 스위치 아래에 6개 언어 주의문 `s_autorevote_caution`을 추가했습니다 — 잦은 되돌림은 오르내림이 더 눈에 띌 수 있고 SmoothOS는 10분에 최대 8회·쿨다운으로 제한하니, 계속 떨어지면 쿨다운을 늘리라는 안내와 출처(qoqoqi 0.23.5)입니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - JSON 파서 엄격화: `\uXXXX`를 정규식 없이 ASCII 16진 4자리로만 해석하고(전각 숫자·잘못된 16진 거부), **상위 서로게이트는 반드시 짝이 되는 `\uXXXX` 하위 서로게이트가 따라와야** 하며 외톨이 서로게이트(이스케이프·원문 모두)는 거부합니다. 이모지·한글 서로게이트 쌍은 정상 해석합니다. 중복 키 오류 문구는 키를 24자로 잘라 거대한 키가 오류/토스트를 부풀리지 않게 했습니다. 기존의 날것 제어문자·비유한 숫자(`1e999`)·뒤따르는 쓰레기·중복 키·깊이 40 제한은 회귀 테스트로 고정했습니다.
  - `Vrr.clip`: 잘림 위치 앞이 상위 서로게이트면 짝이 없어도 한 글자 물러나 외톨이 상위 서로게이트를 남기지 않습니다.
  - `Vrr.mask` 누락 패턴 보강: Slack `xapp-`·`xoxe-`, Discord 봇 토큰, Telegram 봇 토큰, SendGrid `SG.`, Hugging Face `hf_`, Twilio `SK`+32hex, bcrypt 해시, 한국 주민등록번호(`YYMMDD-NNNNNNN`), 유선 전화(`02`/`0xx`), 하이픈 없는 휴대전화, 띄어 쓴 16자리 카드 번호. 시각·날짜·비율·패키지명·버전 문자열은 보존합니다.
  - 새 순수 함수/상수: `Snapshot`, `History`, `Change`, `HISTORY_MAX(16)`, `HISTORY_BYTES(8192)`, `appendHistory`, `exportHistory`, `parseHistory`, `historyChanges`, `salvageHistory`, `VERSION_CODE=9`.
- **ColorOs.java**
  - `diagnoseLocked`가 진단 완료 시 `recordHistoryLocked`로 스냅샷을 남기고, `historyEntries`/`clearHistory`를 추가했습니다(잠금 + 읽기 전용 목록 게시).
  - `time(long)`이 `Instant.ofEpochMilli`의 범위 초과(연도 9999 이후·비정상 값)에서 크래시하지 않게 가드했습니다.
  - `export`의 `intOr`가 `"NaN"`을 0으로 반올림하던 문제를 수정했습니다(`Double.isNaN`/`isInfinite` 거부).
  - `refreshDoctor`가 루트 상태(`rootChecked`/`rootOk`)를 한 번만 읽어 일관된 판정을 내립니다.
- **Update.java / Pack.java**
  - 업데이트 확인 JSON을 `org.json`(관대한 파서) 대신 **`Vrr.parse` 엄격 파서**로 읽습니다. `tag_name`/`assets[].name`/`browser_download_url`/`body`/`html_url`은 타입이 맞을 때만 읽습니다.
  - `sha256`과 `Pack` 해시의 16진수를 `Locale.ROOT`로 고정해 로케일 숫자(아랍어 등)로 해시가 깨지지 않게 했습니다.
  - `Update.check`가 스레드/실행 예외에서 `checking`이 영구히 `true`로 남던 가능성을 막았습니다(실패 시에도 상태 해제·`done` 호출).
- **Broker.java**
  - `set(Bundle)`의 게임 목록을 `Vrr.validPackage` allowlist로 거르고 최대 256개로 제한합니다(널·조작된 문자열 차단).
- **MainActivity.java**
  - 변화 경고 배지·최근 점검 변화 이력 카드·`confirmClearHistory`(불투명 확인 창, 개수 표시)·비루팅 체크 3가지·자동 재투표 주의문 배치. 모두 `match_parent`/`Ui.fold`/`Ui.note`로 360dp·태블릿 가로에서 줄바꿈되며 순수 `#FFFFFF`/`#000000`만 씁니다.
  - 언어를 바꾸면 `smoothCmds`(CMD/PowerShell/Shell)를 `smooth()`에서 다시 만들어 이전 언어 문구가 남지 않게 했습니다.
  - `smoothMessage`가 비면 `smoothResult`의 오래된 결과 문구도 지웁니다. `Starter.LAST`가 없는 보고서에서 `indexOf + length`가 문자열 범위를 벗어날 수 있던 인덱스를 `afterLast()`로 안전하게 처리했습니다.
- **Lang.java / Manifest / tools/test.sh**
  - 신규 26개 UI 키를 `ko/en/zh-CN/zh-TW/ja/th` 6개 언어로 추가하고 What's New 4키와 `s_credit_text`를 v0.0.9로 갱신했습니다. `AndroidManifest.xml` versionCode 9 / versionName 0.0.9, `tools/test.sh` 기대 versionCode 9. **권한 9개 그대로(새 권한 없음), `.github/workflows` 추가 없음.**
- **테스트:** `VrrTest.v009()` 추가 — 엄격 JSON(이스케이프·서로게이트 쌍/외톨이·전각 숫자·`1e999`·뒤따르는 쓰레기·중복 키·깊이·거대 키 오류 길이), `clip` 외톨이 경계, 마스킹 신규 12종과 보존 문자열, `historyChanges` 모든 변화 유형(풀림/개선·미상 값 무시·`null`=0·재부팅 2경로·복합 순서), 16건 상한·동일 상태 시각 갱신, export→parse 왕복, 손상 JSON·8KB 경계 잘림·모든 절단 위치 무예외 복구, 6개 언어 신규 키/포맷. ReDoS 적대 입력 57종(최대 137ms). **`VrrTest` 6,036검사.**

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 변화 경고 배지·최근 점검 변화 이력 카드·이력 비우기 확인 창의 360dp·태블릿 가로 줄바꿈과 TalkBack, 비루팅 체크 3가지·자동 재투표 주의문 표시, 8KB 경계 복구 동작은 기기에서 확인이 필요합니다.
- 스냅샷은 앱이 진단을 실제로 완료했을 때만 기록됩니다. 비루팅이거나 dumpsys가 실패하면 `mount`·`TouchIdle`이 미상으로 남아 그 항목은 변화 비교에서 빠집니다.
- “OPD2515에서 낮은 주사율 요청을 막는 설정으로 120Hz가 회복됐다”와 “잦은 하락 시 1~8분 백오프”는 상류 qoqoqi의 해외 기기 보고이며, SmoothOS의 자동 재투표 한도(10분 8회·쿨다운)는 바꾸지 않았습니다.

## 0.0.8 (2026-12-28)

`v0.0.7` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 8). **백업 복원 변경 Diff 미리보기(불투명 확인 창)**, **마지막 점검 시각 기록 + 24시간 다시 확인 권장**, **업데이트 첫 실행 1회 What's New 배지**, **자체 발굴 1건(최고 주사율 미만 설정 키 한계)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 이번에도 하지 않았습니다.**

### 새 기능

- **백업 복원 변경 Diff 미리보기 (v0.0.8):**
  - JSON 백업의 `[붙여넣기]`를 누르고 검증을 통과하면 예전처럼 바로 덮어쓰지 않고, **`Vrr.diffBackup(current, incoming)`**으로 지금 설정과 들어온 설정을 비교해 **추가·변경·삭제되는 앱 프리셋 개수와 이름**(`+ pkg (120Hz)` · `~ pkg (90Hz → 120Hz)` · `- pkg (120Hz)`, 최대 20개 표시 후 “외 N개”)과 **바뀌는 설정 항목의 이전 → 이후 값**(`theme: dark → light`, `force_pad_floor_fps: 0 → 60`, `peakRefreshRate`, `minRefreshRate`, `userRefreshRate`, `oplusCustomizeScreenRefreshRate`, `revoteCooldownSec`, `updatePopup`, `autoRevote`, `peakOne`, `language`)을 계산해 **순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`** 확인 창에 보여 줍니다. 확인(`복원 적용`)을 누른 뒤에만 적용합니다.
  - 바뀔 항목이 없으면 **“변경될 항목이 없습니다. 지금 설정과 같은 백업입니다.”**라고 정직하게 안내하고 아무것도 쓰지 않습니다.
  - 대화상자 본문은 추가·변경·삭제 요약, 설정 항목별 이전 → 이후, 마지막 주의 문구 순이며 360dp에서도 줄바꿈되고 `Ui.dialog` 높이 상한·스크롤·하단 버튼 고정을 그대로 씁니다.
- **마지막 점검 시각 기록 + 24시간 다시 확인 권장 (v0.0.8):**
  - `ColorOs.diagnoseLocked`가 진단을 실제로 완료한 시각을 `lastCheckAt`으로 저장하고, **120Hz Doctor** 카드의 항목 수 아래에 `마지막 점검: MM-dd HH:mm:ss`를 표시합니다(기록이 없으면 “마지막 점검: 기록 없음”).
  - **`Vrr.checkStale(lastCheckAt, now)`**는 미점검(≤0), 24시간 이상 경과, 시계가 1분 넘게 뒤로 간 경우에 `다시 확인 권장`을 붙입니다(1분 이내 지터는 허용). `[점검 결과 복사]` 문구에도 같은 줄을 넣습니다.
  - 진단은 앱 첫 실행의 백그라운드 진단과 `[진단 새로 읽기]`, 앱 바로가기 `진단 요약 복사`의 재읽기에서 실제로 실행되며, 매초 UI 갱신(`refreshDoctor`)은 시각을 갱신하지 않습니다.
- **업데이트 직후 1회 What's New 배지 (v0.0.8):**
  - 앱 업데이트 후 첫 실행에서 `whatsNewSeen < Update.VERSION_CODE(8)`이면 홈 맨 위에 간단한 **새 소식 · v0.0.8** 패널(순수 `#FFFFFF`/`#000000`, `Ui.panel`)을 보여 줍니다. 6개 언어로 백업 Diff 미리보기·마지막 점검 시각·최고 미만 주사율 안내를 요약합니다.
  - `[닫기]`를 누르면 `whatsNewSeen = 8`을 저장해 다시 표시하지 않습니다. 닫기 버튼은 48dp 최소 높이에 `새 소식 닫기` `contentDescription`이 있고, 닫을 때 **접근성 포커스를 항상 보이는 상단 상태 줄(`state`)로 옮긴 뒤** 배지를 숨겨 TalkBack 포커스가 사라진 뷰에 남지 않게 합니다.
- **자체 발굴 (`web_search` 1회, 원리만 참고, 코드 미복사) — 최고 주사율 미만 고정은 설정 키만으로 안 됨 (v0.0.8):**
  - [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)는 “최고 주사율 아래(예: 90Hz)는 설정 키(`peak_refresh_rate`/`min_refresh_rate`)로 고정하기 어렵다(제조사가 제어하는 2차 페이지가 덮음). 최고 주사율은 설정 키 `1` 특수값을 쓰고, 그 아래檔는 `oplusscreenmode` 서비스로 모든 앱에 개별 지정해야 한다”고 기록합니다.
  - [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) 1.1.1은 잠금 화면이 120Hz에 머무는 동작과 시스템 화면 주사율 설정을 “표준”으로 두는 조건, ColorOS 17의 165Hz 유휴 33Hz(120Hz 대비) 관찰을 기록하며, 상류 `qoqoqi/android-frame-interpolation` 0.25 이후 새 커밋은 확인되지 않았습니다.
  - 반영: **`Vrr.belowTopSetting(peak, min, maxHz)`**와 `Vrr.hzValue()`를 추가해, 패널 최고(OPD2515 120Hz 기준 0.9배)보다 낮은 `peak_refresh_rate`/`min_refresh_rate`가 설정되면 주사율 설정 접기에 6개 언어 안내(`s_subtop_note`: “최고 주사율보다 낮은 값(예: 90Hz)은 설정 키만으로 유지되지 않을 수 있습니다 — 앱별 주사율 지정(oplusscreenmode 12)을 쓰세요.”)를 표시합니다. 최고 주사율·미설정·미지원 최대값은 표시하지 않습니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·릴리스 노트에 기록했습니다.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - 백업 JSON 상한을 문서대로 **1MB(`BACKUP_MAX = 1024*1024`)**로 맞췄습니다(이전 64KiB). 선택 필드 **`versionCode`**(1~1000000)를 검증하고 `exportBackup`이 8을 씁니다. 범위 밖·음수·소수·문자열·불리언·null은 `field:versionCode:*`로 거부하며, `versionCode`가 없는 이전 백업은 그대로 복원됩니다. 비정상 `appRates` 값(중첩 객체·배열·null·불리언·오버플로)도 거부합니다.
  - `Vrr.clip`은 잘라낼 위치가 0이거나 문자열 끝일 때의 서로게이트 검사를 추가해 어떤 경계에서도 외톨이 서로게이트를 만들지 않습니다(이모지 경계 회귀 테스트).
  - `Vrr.rebooted`의 `Math.abs(cur - prev)` 오버플로 가능성을 양방향 차이 비교로 바꿨습니다.
  - `Vrr.validStoredValue`의 `force_pad_floor_fps`가 `00`·`060` 같은 선행 0 문자열을 받던 문제를 고쳤습니다(0 또는 1~3자리, ≤120).
  - 마스킹 누락 보강: **IPv6**(전체·`::` 압축·`::1`), **한국 휴대전화 번호**, **Slack `xoxc-`/`xoxd-`**, **npm 토큰**, **Google OAuth `ya29.`**. 시각(`13:40:22`)·날짜·비율(`16:9`)은 그대로 둡니다.
  - 신규 순수 함수: `diffBackup`(+ `Diff`), `checkStale`, `hzValue`, `belowTopSetting`, `VERSION_CODE`, `BACKUP_MAX`, `CHECK_STALE_MS`.
- **ColorOs.java**
  - `diagnoseLocked` 끝에 `lastCheckAt`을 저장하고, `lastCheckAt(Context)`가 예외 없이 0 이상 값을 돌려줍니다.
- **Broker.java**
  - 자동 재투표(`maybeRevote`)가 `shouldRevote(..., screenOn=true, ...)`로 화면 상태를 무조건 켜짐으로 넘기던 문제 → `update()`가 읽은 실제 `screenAwake`를 쓰도록 수정했습니다.
  - 배터리 용량 파일이 0~100 밖의 이상값이면 미상(-1)으로 처리합니다.
  - `unpack()`이 zip 항목 이름 `..`·`.`이나 `DIR` 밖으로 해석되는 경로를 건너뜁니다.
  - `ask()`의 10초 워치독 스레드가 프로세스가 먼저 끝나도 10초를 그대로 잤던 문제 → `wait`/`notifyAll`로 즉시 종료하게 했습니다.
- **Update.java**
  - `VERSION = "0.0.8"`, `VERSION_CODE = Vrr.VERSION_CODE(8)`(What's New 배지 판정과 공유). User-Agent는 `SmoothOS/0.0.8`입니다.
- **MainActivity.java**
  - 백업 복원 `pasteBackup` → `Vrr.diffBackup` 미리보기 확인 창 → `applyBackup`(백그라운드 스레드, `main.post`에서 Activity 종료 확인·테마 적용·재구성).
  - Doctor 카드 마지막 점검 줄, 주사율 설정 접기 최고 미만 안내, 홈 What's New 배지와 `dismissWhatsNew`(접근성 포커스 이동).
- **Lang.java / Manifest / tools/test.sh**
  - 신규 18개 UI 키(+ 미사용 1개)를 `ko/en/zh-CN/zh-TW/ja/th` 6개 언어에 추가하고 `s_credit_text`를 v0.0.8로 갱신했습니다. `AndroidManifest.xml` versionCode 8 / versionName 0.0.8, `tools/test.sh` 기대 versionCode 8. **권한 9개 그대로(새 권한 없음), `.github/workflows` 추가 없음.**
- **테스트:** `VrrTest.v008()` 추가 — `diffBackup` 동일/추가·변경·삭제/이름·이전→이후/null/20개 상한/파싱 경로 왕복, `checkStale` 24시간 경계·미점검·시계 역행, `belowTopSetting`·`hzValue`, `clip` 이모지 경계, 마스킹 5종 추가와 시각·날짜·비율 보존, `force_pad_floor_fps` 선행 0, `rebooted` 오버플로, 1MB 경계·`versionCode` 범위·비정상 `appRates`, 6개 언어 신규 키와 포맷. ReDoS 적대 입력 53종. **`VrrTest` 5,077검사.**

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 백업 복원 Diff 미리보기 대화상자의 360dp·태블릿 가로 줄바꿈, 24시간 다시 확인 판정, What's New 배지 배치와 TalkBack 닫기 포커스 이동, 최고 미만 peak/min 안내 표시는 기기에서 확인이 필요합니다.
- “최고 주사율 미만은 설정 키만으로 유지되지 않는다”는 제한과 165Hz 유휴 33Hz 관찰은 해외 기기·앱 보고이며 OPD2515에서 같다고 단정하지 않습니다.
- `lastCheckAt`은 앱이 진단을 실제로 완료했을 때만 갱신됩니다. 앱을 열지 않으면 오래된 시각이 그대로 남고, 그 경우 카드가 “다시 확인 권장”을 표시합니다.

## 0.0.7 (2026-12-28)

`v0.0.6` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 7). **쉬운 용어 설명(`?` 버튼·6개 언어)**, **맞춤 ADB 확인·복구 스크립트(복사 전용)**, **우선순위 자체 발굴(PRIORITY_MEMC 주의 표시)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 이번에도 하지 않았습니다.**

### 새 기능

- **쉬운 용어 도움말 (`Glossary` `?` 버튼, 6개 언어):**
  - 120Hz 페이지와 `120Hz Doctor`에서 낯선 용어 옆에 컴팩트 `?` 버튼(48dp 터치 영역, 눌림·포커스 링)을 두고, 누르면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`가 **한 줄 핵심 + 한 줄 주의점**을 보여 줍니다.
  - 대상 8개 용어: `TouchIdle`, `ADFR`, `oplusscreenmode`, `force_pad_floor_fps`, `PRIORITY_MEMC`, `mount --bind`, `timestats`, `소프트 리부팅`. 120Hz 페이지에는 접이식 **쉬운 용어 설명** 카드(8개 용어 버튼)를 추가했고, 상태 줄(`TouchIdle 상태`·`TouchIdle 패치 마운트`)·Doctor 2/3/5/6/7번 행·`force_pad_floor_fps` 라벨·투표/앱별/FPS/소프트 리부팅 접기에 `?` 버튼을 배치했습니다.
  - `Glossary.java`(Android 없는 순수 Java)에 용어 ID·Doctor 행별 용어 매핑·본문 조립을 두고, 문구는 `Lang.java` `g_<id>_name/_core/_caveat` 24개 키로 6개 언어(`ko/en/zh-CN/zh-TW/ja/th`)에 추가했습니다. 핵심·주의점은 각각 개행 없는 한 줄입니다.
  - 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩 1.2×)과 360dp 줄바꿈(제목 옆 `?`가 남는 폭을 차지하고 제목은 줄바꿈)을 유지합니다.
- **맞춤 ADB 확인·복구 스크립트 (Doctor 연동, 복사 전용):**
  - 120Hz 페이지의 **확인 · 복구 명령 (CMD / PowerShell / Shell)** 접기에 선택한 탭 문법으로 만드는 원탭 복사 버튼 두 개를 추가했습니다: **`[현재 상태 확인 4줄 복사]`**(TouchIdle · 4키 · 실제 활성 모드 · 주사율 설정, 정확히 4줄)와 **`[Doctor 조치 필요 항목만 복사]`**(Doctor가 `주의·조치 필요`로 판정한 행만 명령으로 구성, 0건이면 “조치가 필요한 항목이 없습니다”).
  - **절대 자동 실행하지 않고 복사 전용**입니다(`Vrr.statusCheckText`, `Vrr.doctorFixText`). 앱·브로커·타일 어디에도 이 스크립트를 실행하는 경로가 없습니다.
  - **비루팅(순정)용**과 **임시 루팅(su)용**을 머리글(`NO ROOT / 비루팅(순정)용 (adb shell only, no su)` · `TEMP ROOT (su) / 임시 루팅(su) 전용 (only if su is granted)`)로 분리하고, `su -c` 명령은 su 구역에만 둡니다(테스트로 고정). 기존 명령 3종 참고 텍스트도 같은 머리글로 두 구역을 나누고 su 절을 끝으로 옮겼습니다.
  - 모든 패키지명·rateId·설정값은 기존 allowlist(`Vrr.validPreset`/`validPackage`/`validRateId`/`validSettingValue`)와 `looksLikeInjection`으로 검증합니다. Doctor의 설정값(`force_pad_floor_fps`/`peak`/`min`)은 명령에 직접 넣지 않고 검사 결과에 해당하는 고정 상수 명령만 냅니다(예: 허용 범위 밖 → `settings put global force_pad_floor_fps 0`, 잘못된 peak/min → `settings delete ...`, `peak_low` → 최대 주사율 90~165 정수만 `peak_refresh_rate <hz>`). 저장 프리셋은 정렬해 유효한 항목만 `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`로 넣고, `; | & \` $() \n " '` 같은 셸 주입 문자가 섞인 패키지·rateId는 통째로 건너뜁니다(유효 항목만 넣은 결과와 바이트 단위로 같음을 회귀 테스트로 고정).
- **자체 발굴 (`web_search` 1회, 원리만 참고, 코드 미복사) — `PRIORITY_MEMC` 우선순위와 140레벨 강제 잠금 주의점:**
  - [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0: “强锁 140 级 vs 温控友好 70 级(`PRIORITY_MEMC`)” 이중 전략과, 최상급 의존성에서 발열·AOD 보호를 무시하는 강제 잠금 위험, 그리고 Find X8 Ultra(ColorOS 16.1)에서 잠금 성공 표시와 달리 실제 화면이 60Hz에 머문 사례 → **실제 물리 `Display.Mode` 검증** 원칙.
  - [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot): `PRIORITY_MEMC`=70, 발열=80, 전환 애니메이션=90, AOD=121, 지문=130, `PRIORITY_RATING_TEST`=140(`enterPSModeOnRateWithToken`) 표.
  - [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch): TouchIdle로 50Hz까지 내려가면 120Hz의 정수배가 아니라 미세한 떨림이 생기며 `force_pad_floor_fps`로 60Hz 하한을 두는 이유.
  - 반영: `PRIORITY_MEMC`·`force_pad_floor_fps` 용어 설명(핵심/주의), 투표 안내 아래 새 문구(`s_vote_priority_note`: “투표는 70이라 발열·애니메이션·AOD·지문에 양보하고, 해외 앱의 140레벨 강제 잠금은 쓰지 않으며 잠금 성공 표시와 달리 실제 60Hz에 머문 사례가 있어 실제 활성 모드로 확인”)을 6개 언어로 추가. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·릴리스 노트에 기록.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - Doctor 5번 행(설정): `force_pad_floor_fps`를 1~3자리 숫자만 검사해 `999`처럼 허용 범위(0~120) 밖 값이 정상으로 통과하던 결함, 그리고 `peak=min=1` 특수값 분기가 pad 검사를 통째로 건너뛰어 `pad=abc`도 확인됨이 되던 결함 → 범위 검사 + 특수값 분기에서도 pad 검사(회귀 테스트).
  - 마스킹 누락 보강: **URL 자격 증명**(`https://user:pass@host` → `https://[masked]@host`, 이메일 규칙보다 먼저), **AWS 액세스 키 ID**(`AKIA/ASIA/...`+16자), **PGP 개인키 블록**(`BEGIN PGP PRIVATE KEY BLOCK`, 미종료 포함), `pass=`류 키. 200KB 적대 입력 3종을 ReDoS 목록에 추가(50종).
  - `exportBackup(null)` null 방어(기본 설정으로 왕복).
  - 신규 순수 함수: `statusCheckText`, `doctorFixText`(구역 분리·allowlist 검증·복사 전용), `SCRIPT_*` 상수.
- **ColorOs.java (스레드 안전성)**
  - 바쁨 잠금(`acquire`/`release`, `AtomicBoolean`)을 쓰지 않던 `vote`, `softReboot`, `timestatsToggle`, `applySettings`, `restoreSettings`, `applyPeakOne`, `importConfig`에 잠금 추가(내부 `applySettingsLocked`/`restoreSettingsLocked`로 중첩 방지, `importConfig` null 설정 거부). 타일·앱·진단이 같은 ColorOS 상태를 동시에 만지지 못하게 됨.
  - `readSetting`이 알 수 없는 키를 System 네임스페이스로 읽던 통로 차단(`?` 반환), `refreshDoctor`가 `activeMode` volatile을 한 번만 읽어 판정 일관성 확보.
- **Broker.java**
  - `unpack()`이 `assets/live/` 디렉터리 항목(빈 이름)을 만나면 `DIR` 자체를 열어 실패할 수 있던 문제 → 디렉터리/빈 이름 항목 건너뛰기.
  - `revoke`의 `pm`/`appops`와 `moved()` 재시작 `sh` 프로세스: stderr 합침·무한 `waitFor` 제거(10초 후 강제 종료)·스트림 정리.
  - `set()`의 null `touched` 방어, `update()`의 `curHz`/`maxHz` NaN·비정상 주사율(>1000) 오염 차단, `hud()`의 `rate.substring(4)`가 4자 미만 `FPS` 줄에서 예외를 내던 문제 수정, `window`/`STAT`/`FPS` 콜백의 `session` null 방어.
- **Update.java**
  - `fetch()`가 첫 시도 실패 이유(`why`)를 성공한 재시도 뒤에도 남기던 문제 → 시도 시작마다 초기화. `downloadUrl`이 https 기본 포트(443) 외 포트를 거부. `install()`의 디렉터리 준비·정리를 try 안으로 옮겨 예외 시 `busy` 고착 방지. `installed()`가 패키지 정보 조회 실패 시 예외 대신 `VERSION` 반환(매초 UI 갱신 크래시 방지). `latestNotes` 4000자 절단을 서로게이트 안전 `Vrr.clip`으로, `hand()`/수신기 메시지 null 안전.
- **Shortcuts.java / SmoothOsTileService.java**
  - 바로가기 서비스가 null이거나 최대 개수 0일 때 매초 재시도하던 것을 1분 백오프로.
  - 타일: `su` 확인 후 투표가 실패해도 앱을 열지 않던 문제(`finish(r, !can)` → `finish(r, r == null || !r.ok)`) 수정.
- **MainActivity.java**
  - `onConfigurationChanged`가 `wide` 변경만 볼 때 태블릿 회전·폭 변경으로 `roomy()`/`Ui.actions()` 배치가 그대로 남아 줄바꿈·잘림이 생길 수 있던 문제 → 방향·`screenWidthDp` 변경 시 재구성.
  - `appLabel()`이 `RuntimeException`(제한 패키지 등)에 죽지 않게, `fillAppList`가 null 패키지에 `TreeSet` NPE를 내지 않게, 업데이트 팝업 메모 절단을 서로게이트 안전 `Vrr.clip`으로, 백그라운드 결과의 `main.post`에서 Activity 종료 확인.
  - Doctor 각 행·상태 줄·용어 카드의 `?` 버튼은 `Ui.look`/`Ui.line`으로 테마 단색·48dp 터치 영역·접근성 설명(`용어 — 용어 설명 보기`)을 유지.
- **6개 언어:** 신규 32개 키(용어 24 + 용어 UI 4 + 명령 복사 3 + 우선순위 주의 1)를 `ko/en/zh-CN/zh-TW/ja/th`로 추가, `s_credit_text`(v0.0.7) 갱신. **권한 9개 그대로(추가 없음), `.github/workflows` 추가 없음.**
- **테스트:** `VrrTest.v007()` 추가 — 용어 8개·6개 언어 한 줄 핵심/주의·본문 2줄·Doctor 행 매핑/복사본·전수 커버리지, `statusCheckText` 4줄×3문법, `doctorFixText` all-OK/null/TOUCH+CONFIG 구역 분리/투표 충돌 프리셋 allowlist/설정 고정 명령/호스트 값 무시/FPS·HELPER 분기, 적대 패키지 11종·rateId·null 키 비교, Doctor pad 범위·특수값 감사, 마스킹 추가(URL·AWS·PGP·`pass=`), `exportBackup(null)`·참고 명령 3종 구역 머리글. **`VrrTest` 4,610검사**, ReDoS 50종. `tools/test.sh` versionCode 7.

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. `?` 용어 설명 버튼·접이식 용어 카드의 배치(360dp·태블릿 가로), `[현재 상태 확인 4줄 복사]`·`[Doctor 조치 필요 항목만 복사]` 클립보드 내용과 PowerShell/CMD 실제 실행, `PRIORITY_MEMC` 우선순위 양보 동작은 기기·PC에서 확인이 필요합니다.
- 우선순위 70/140 표, 140레벨 강제 잠금의 발열·AOD 무시, “잠금 성공 표시에도 실제 60Hz” 사례는 해외 기기·해외 앱 보고이며 OPD2515에서 같다고 단정하지 않습니다.
- Doctor 조치 스크립트는 복사 전용 참고 명령이며 앱이 실행하지 않습니다. 명령을 직접 실행하면 기기 설정이 바뀔 수 있으므로 각 줄의 주석을 확인한 뒤 쓰세요.

## 0.0.6 (2026-12-28)

`v0.0.5` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 6). **120Hz Doctor 원탭 상태 점검 카드**, **앱별 프리셋 목록 검색·전체 초기화**, **ADFR 상태 표시(자체 발굴)**, **보안·파서·UI/UX 심층 감사**를 담았습니다. **OPD2515 실기기 검증은 여전히 하지 않았습니다.**

### 새 기능

- **120Hz Doctor 상태 점검 카드 (v0.0.6):**
  - 120Hz 페이지 맨 위에 7항목 신호등식 점검 카드를 추가했습니다. 각 행은 **`확인됨` / `주의·조치 필요` / `미확인`**으로, 실제로 읽은 근거에 따라서만 분류합니다(`Vrr.evaluateDoctor`).
    1. 보간 도우미(Broker) / 임시 루팅(`su`) 연결
    2. `TouchIdleBean.mEnable` 실제 값(`dumpsys oplus_vrr_service`) — `TouchIdle switch: true`(능력 표시)가 아니라 `TouchIdleBean`의 `mEnable`이 읽혔을 때만 판정
    3. `oplus_vrr_config.json` 4키 존재 및 `mount --bind` 상태
    4. 실제 활성 디스플레이 모드(`cmd display get-active-mode 0`)
    5. 시스템 설정(`force_pad_floor_fps` / `peak_refresh_rate` / `min_refresh_rate`)
    6. 전역 투표(`voteOn`) vs 앱별 프리셋 충돌 여부
    7. `SurfaceFlinger --timestats` 실제 표시 FPS(활성 시, 아니면 `미확인`)
  - **가짜 초록불 금지:** 부분 읽기(예: `TouchIdleBean`에 `mEnable` 없음, `dumpsys` 빈 응답), 설정 읽기 실패 `?`, 비루팅/`su` 없음, 패널 최대 주사율 미상은 절대 `확인됨`이 아니라 `미확인`입니다. `peak=min=1` 특수값 전략은 확인됨으로 보되 “특수값 1 전략 사용 중”을 적습니다. 설정값은 24자로 잘라 표시합니다.
  - 카드 맨 위 **`먼저 할 일`** 한 줄 가이드(우선순위: 연결 → TouchIdle → 키/마운트 → 투표 충돌 → 설정 → 활성 모드 → FPS → 미확인/측정), **`[전체 / 조치 필요]`** 필터 칩, **`[점검 결과 복사]`**(`Vrr.mask` 적용) 버튼.
  - `ColorOs.refreshDoctor`가 캐시된 읽기와 로컬 설정만으로 판정을 다시 계산하고(프로세스 없음), `diagnose()` 끝에서도 갱신합니다. 진단 요약에 `adfr=/hw=/sw=`와 `120Hz Doctor: 주의 N · 미확인 N` 줄을 추가했습니다.
- **앱별 프리셋 목록 검색·관리 (v0.0.6):**
  - 앱별 주사율 접기의 목록이 홈에서 고른 게임 + 저장된 프리셋(`appRate.*`) 패키지의 합집합이 되어, 직접 입력해 저장한 프리셋도 목록에서 볼 수 있습니다.
  - **검색 칸**이 패키지명·앱 이름으로 거릅니다(유니코드/전각 공백 U+3000·NBSP 등을 ASCII 공백으로 접기, 대소문자 무시: `Vrr.foldSpaces`, `Vrr.appMatches`). 0건이면 “검색 결과가 없습니다”와 **`[검색 초기화]`** 버튼이 나타납니다.
  - **`저장된 프리셋 전체 초기화 (N개)`** 버튼: 불투명 확인 창(`Ui.dialog`)에 지울 개수를 보여 주고, `appRate.*`만 지웁니다(전역 120Hz 투표·자동 재투표·주사율 설정값·테마·언어 유지). 시스템 메모리에 이미 보낸 지정은 재부팅 전까지 남는다고 확인 창에 적었습니다(`ColorOs.clearPresets`).
- **자체 발굴 (`web_search` 1회, 원리만 참고, 코드 미복사) — ADFR 상태 표시:**
  - `TingYuNya/SmoothNya`: ColorOS 17 LTPO에서 **ADFR 3.0 하드웨어 1Hz 정적 강하**를 Shizuku/루트로 끄는 선택 기능과 “실제 물리 `Display.Mode`로 검증” 원칙.
  - `Macyear/oplus_vrr_120hz-lock`: system_server 로그의 `oplus_vrr_config.json` 키 목록에 `adfr_enable` 존재.
  - 미코 OPPO Find N6 글(2026-11): TouchIdle이 화이트리스트 앱 외에는 터치 2.5초 후 60Hz로 고정하며 게임 어시스턴트에 추가한 앱은 화이트리스트에 든다는 제보.
  - 반영: `adfr_enable`은 패치하지 않고(v0.0.4 결정 유지), `dumpsys oplus_vrr_service`의 `adfr` 값을 진단 요약과 Doctor 2번 행에 표시(`adfr: true`면 “하드웨어 1Hz 강하 가능·패치 대상 아님”). 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·README 6종·릴리스 노트에 기록.

### 보안·파서·UI/UX 심층 감사 (발견·수정)

- **Vrr.java**
  - **시계 역행 버그:** `shouldRevote`가 `nowMs - lastVoteAt < cooldown`만 보고, 기기 시계가 뒤로 간 뒤(NTP·수동 변경) `lastVoteAt`이 미래가 되면 재투표를 영구히 막던 결함 → `nowMs >= lastVoteAt`일 때만 쿨다운, 미래의 `windowStart`는 새 창으로 처리. 회귀 테스트 추가.
  - **백업 왕복 결함:** `exportBackup`이 `Config`에 든 잘못된 프리셋(패키지 형식·해제 rateId 0·허용 외 rateId)과 128개 초과를 그대로 써서 자체 `parseBackup`이 거부하던 문제 → `validPreset`·`APP_PRESET_MAX`로 걸러 항상 왕복되게 수정.
  - **서로게이트 절단:** `clip`이 이모지 등 서로게이트 쌍 중간에서 자를 때 외톨이 서로게이트를 남기던 문제 → 쌍 경계에서 한 글자 물러나게 수정하고, 코드포인트 기준 `clipCodePoints`를 추가(런처 바로가기 라벨 10/100 코드포인트).
  - **마스킹 누락:** 하이픈 MAC(`AA-BB-…`), 18~20자리 ICCID류 숫자(기존 15~17자리만), `SERIAL_NUMBER`·`SERIAL_NO`·`ICCID` 키를 보강. 21자리 이상은 경계로 보존.
  - **새 Doctor 기본값:** `Doctor.state`가 int 기본값 0(=DOC_OK)으로 남아 평가 전엔 전부 “확인됨”이던 문제 → 생성자에서 전부 `DOC_UNKNOWN`으로 초기화.
  - 신규 순수 함수: `evaluateDoctor`, `foldSpaces`, `appMatches`, `clipCodePoints`.
- **ColorOs.java**
  - `diagnose()`가 바쁨 잠금(`acquire`) 밖에서 돌아 apply/vote와 경합하던 문제 → 제한 대기 후 잠금 안에서 실행.
  - 루팅이 풀린 뒤에도 이전 root 세션의 `mounted`·`mountLine`·`keys`·`visibleJson`이 남아 “적용됨/키 false”로 보이던 스테일 캐시 → 비루팅/읽기 실패 시 초기화.
  - `applySettings`가 설정 읽기 실패 `"?"`를 원래값으로 저장해 이후 복원이 영구히 실패하던 문제 → `?`면 적용 거부. 복원 성공 시 `vrr_` 저장값 정리.
  - `applyPeakOne` 끄기: 복원/초기화가 실패해도 스위치(`peakOne`)만 꺼지던 문제 → 성공 시에만 해제.
  - `readActiveMode`: 도우미 응답이 왔지만 파싱 불가일 때 direct→su 폴백을 건너뛰던 문제 → 파싱 실패 시에도 다른 경로 재시도. `readDisplay`: display/modes null 시 오래된 지원 주사율·최대 주사율이 남던 문제 → 비움.
  - `readTimestats`의 오류 문구와 `act()`의 `vrrLastProblem`을 정리·클립(긴 오류가 UI/복사로 흘러가지 않게).
  - 신규: `refreshDoctor`, `clearPresets`, `doctor` 캐시.
- **Broker.java**
  - `SET` 번들 null·`chosen` null NPE 방어, `mode`를 OFF/ON/GAMES allowlist로 제한.
  - `engine()`: 순서 오류 시 반쪽 `incoming` 버퍼 잔존 제거, `assets/engine.cer` 항목 null 방어.
  - `revoke`가 메인 스레드에서 `pm`/`appops`를 최대 20초 기다리던 것을 전용 스레드로 분리.
  - `moved()` 재시도 루프가 `pm path` 프로세스 스트림을 닫지 않던 누수 수정.
- **Update.java**
  - `install()`이 저장된 버전(`latestVersion`)을 파일 이름에 쓰기 전에 `News.tagVersion`으로 재검증(경로 문자 차단), 저장된 APK/SHA URL을 `downloadUrl` allowlist로 재검증. `downloadUrl`이 userinfo가 있는 URL을 거부.
  - 예외 메시지 null 시 `String.valueOf(e)` 사용.
- **Shortcuts.java / SmoothOsTileService.java**
  - 바로가기 라벨을 코드포인트 기준 10/100으로 클립하고, 6개 언어 짧은 라벨을 10 코드포인트 이내로 정리(영어·태국어 라벨이 길어 런처에서 거부될 수 있던 문제). `setDynamicShortcuts` 실패 시 매초 재시도하던 것을 1분 간격으로.
  - 타일: 이 프로세스에서 `su`를 아직 확인하지 않았으면 “도우미 필요”로 보내던 것을 백그라운드 `checkRoot(true)` 후 투표하도록 수정.
- **MainActivity.java:** 앱 바로가기 “프리셋 재적용” 확인창이 재부팅 배너 문구(“기기가 다시 켜졌습니다…”)를 쓰던 것 → 전용 `s_sc_reapply_msg`로 수정. Doctor 카드·검색·전체 초기화 UI는 접이식·순수 `#FFFFFF`/`#000000`·1.25×/1.2× 글꼴 상한·`Ui.dialog` 불투명 확인 창을 그대로 유지합니다. **권한 9개 그대로(추가 없음), `.github/workflows/*.yml` 없음.**
- **6개 언어:** 신규 70개 키(Doctor 60, 검색·전체 초기화·바로가기 문구 10)를 `ko/en/zh-CN/zh-TW/ja/th`로 추가, `s_app_list`·`s_sc_reapply_short`·`s_sc_diag_short`·`s_credit_text`(v0.0.6) 갱신.
- **테스트:** `VrrTest.v006()` 추가 — Doctor 7행 전 상태·부분 읽기 미확인·우선순위(`FIRST_*`)·`adfr`·설정 주의·특수값 1·null 입력, `foldSpaces`/`appMatches`, 시계 역행, 내보내기 필터, 서로게이트 `clip`/`clipCodePoints`, 마스킹 추가, 6개 언어 Doctor·포맷·짧은 라벨 10 코드포인트 검증, ReDoS 목록 47종. **`VrrTest` 3,923검사**(기존 2,707 + 1,216). `tools/test.sh` versionCode 6.

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. Doctor 카드의 7항목 분류·`먼저 할 일` 가이드·필터·마스킹 복사, 목록 검색(유니코드 공백 접기), 프리셋 전체 초기화, ADFR(`adfr`) 표시는 기기에서 확인이 필요합니다.
- ADFR 3.0 하드웨어 1Hz 강하와 TouchIdle 화이트리스트는 해외 기기·커뮤니티 보고이며 OPD2515에서 같다고 단정하지 않습니다. `adfr_enable`은 패치하지 않습니다.
- 프리셋 전체 초기화는 기기의 로컬 저장 프리셋만 지웁니다. 시스템 메모리에 이미 보낸 앱별 지정은 재부팅 전까지 남습니다(확인 창에 명시).

## 0.0.5 (2026-12-28)

`v0.0.4` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 5). **실제 표시 FPS 측정 UI**, **홈 화면 앱 바로가기**, **새 권한 없이 앱 실행 시 재부팅 감지 → 프리셋 재적용 배너(기본 OFF)**, 해외 실측 반영과 **보안·파서·리소스 심층 감사**를 추가했습니다. **OPD2515 실기기 검증은 여전히 하지 않았습니다.**

### 새 기능

- **실제 표시 FPS 측정 UI (`SurfaceFlinger --timestats` 원탭 측정, v0.0.5):**
  - 120Hz 페이지에 **실제 표시 FPS 측정 (SurfaceFlinger timestats)** 접기를 추가했습니다. **`[측정 시작]`**(`dumpsys SurfaceFlinger --timestats -enable`, 고정 argv·셸 없음) → **`[측정 결과 보기]`**(`-dump -clear` 파싱, 카운터 초기화) → **`[측정 끄기]`**(`-disable`).
  - **투표 상태 · 활성 모드(get-active-mode) · 실제 표시 FPS(timestats)** 세 가지를 한눈에 나란히 보여 주고, 표시 fps를 활성 모드(±3 Hz)와 비교해 `일치 / 활성 모드보다 낮음(TouchIdle SW 강등·정지 화면 의심) / 다름 / 최대 주사율에 가까움 / 최대 주사율보다 낮음 / 판정 불가`로 판정합니다(`Vrr.fpsVerdict`).
  - 보간 도우미·su가 없거나 timestats가 꺼져 있거나 응답이 없으면 크래시 없이 그 이유(`s_fps_need`, `s_fps_off`, `s_fps_fail`)를 표시합니다. 브로커 op `OP_TIMESTATS_ENABLE(11)`·`OP_TIMESTATS_DISABLE(12)` 추가.
  - 해외 실측 안내: TouchIdle은 마지막 터치 2.5~3.5초 뒤 60Hz로 내리고, 그 뒤에는 투표를 보내도 60 fps로 남으며(`Macyear/oplus_vrr_120hz-lock`), 그 경계에서 터치 직후/4초 이상 후를 각각 측정해 비교하라고 화면에 적었습니다.
- **홈 화면 앱 바로가기 (동적, 6개 언어, v0.0.5):**
  - 앱 아이콘 길게 누르기: **`120Hz 페이지 열기`**, 저장된 프리셋이 있을 때만 **`앱 프리셋 재적용 (N개)`**, **`진단 요약 복사`**.
  - 매니페스트에 정적 shortcuts XML·권한을 추가하지 않았습니다. `ShortcutManager` 동적 바로가기로 만들고, 인텐트에 실리는 `shortcut` extra는 `Vrr.shortcutOf` allowlist로 검사합니다. 바로가기의 프리셋 재적용은 `MainActivity`가 exported이므로 항상 확인창을 먼저 띄웁니다. 진단 복사는 진단이 아직 없으면 새로 읽은 뒤 복사합니다.
- **재부팅 감지 → 앱 프리셋 재적용 배너 (선택, 기본 OFF, v0.0.5):**
  - **권한을 추가하지 않았습니다**(기존 매니페스트의 `RECEIVE_BOOT_COMPLETED`는 원본 보간 프로그램의 부팅 후 자동 연결용으로 그대로 두었고, 부팅 리시버·알림을 새로 쓰지 않습니다). 대신 **앱을 열 때** 커널 `boot_id`(`/proc/sys/kernel/random/boot_id`, 권한 없이 읽는 일반 proc 파일)를 이전 실행 값과 비교하고, 읽지 못하면 부팅 시각(`System.currentTimeMillis() - SystemClock.elapsedRealtime()`, 1분 지터 허용)으로 대체합니다(`Vrr.rebooted`).
  - 설정의 **`재부팅 후 앱 프리셋 재적용 안내 (기본 OFF)`**를 켠 경우에만, 재부팅 후 첫 실행 때 저장된 프리셋이 있으면 120Hz 페이지 위에 **"기기가 다시 켜졌습니다. 저장한 앱 프리셋(N개)을 다시 적용할까요?"** 배너([다시 적용] / [닫기])를 띄웁니다. 닫으면 다음 재부팅까지 다시 뜨지 않습니다.
- **자체 발굴 (`web_search` 1회, 원리만 참고):**
  - `Macyear/oplus_vrr_120hz-lock` timestats 실측(터치 중 120 fps → 손 뗀 뒤 15초 60 fps, 이때 투표를 보내도 60 유지)을 측정 UI 안내·판정·문서에 반영했습니다. `Lkxuii/refresh-rate-switch`의 `force_pad_floor_fps` 스위치 의미(0=50Hz, 0이 아닌 모든 값=60Hz, 설정값이 남아도 실제 유지가 풀릴 수 있음)와 `Kangmori/Hz120Switch`의 60Hz 미제공 이유(ColorOS가 값을 60으로 되돌림)를 `docs/COLOROS.md`·`THIRD_PARTY.md`에 기록했습니다. 코드는 복사하지 않았습니다.

### 보안·파서·리소스 심층 감사

- **ColorOs.exec / su 자원 정리:** 출력 싱크를 동기화된 512KB 상한(`Sink`)으로 바꿔 리더 스레드와 타임아웃 시 읽기가 경합하지 않게 했습니다. 타임아웃 시 `destroy` → 1초 대기 → `destroyForcibly`, 인터럽트 시에도 `destroyForcibly`로 자식을 확실히 끝내고 인터럽트 플래그를 복원합니다. `readDisplay`가 NaN/범위 밖 주사율로 `maxHz`를 오염시키지 않게 했습니다.
- **Broker.shell:** stderr를 stdout으로 합쳐(`redirectErrorStream`) 읽지 않은 stderr 파이프가 차서 12초 타임아웃까지 멈추는 교착을 막았고, 출력 싱크를 동기화·256KB 상한으로 바꿨습니다. 타임아웃/인터럽트 시 `destroyForcibly`로 자식을 끝냅니다. 새 timestats enable/disable op를 allowlist에 추가했습니다(고정 argv, 셸 없음).
- **Broker.ask / revoke:** `ask()` 출력을 256KB로 제한하고 스트림을 try-with-resources로 닫으며 타임아웃 시 `destroyForcibly`합니다. `revoke`와 시작 시 `appops` 호출의 무한 `waitFor()`를 10초 제한 + 강제 종료로 바꿨습니다. `SystemProperties.get("debug.fg.log")` null 방어.
- **바쁨 잠금 경합:** `ColorOs`의 `busy` check-then-set 경합을 `AtomicBoolean`(`acquire`/`release`)으로 닫았고, 일괄 `appRates`가 패키지마다 잠금을 잡았다 놓던 것을 한 번만 잡도록 바꿨습니다. `MainActivity`의 `act()`/`reread()`에도 메인 스레드 중복 실행 가드를 추가했습니다. 거부된 투표는 재투표 한도(`noteVote`)에 세지 않습니다.
- **파서·백업:** `Vrr.parseTimestats` 정규식에 6자리 소수와 `(?![0-9.])` 경계를 넣어 `120.1234567`을 `120.1234`로 부분 오독하지 않게 했습니다. `Vrr.patch`/`inspect` 입력을 1MB(`CONFIG_MAX`)로 제한합니다. **발견·수정:** `ColorOs.export`가 기기의 `force_pad_floor_fps` 값(예: 30)을 그대로 내보내 백업 JSON이 자체 `parseBackup`(0/60만 허용)에 거부되던 왕복 결함 → `Vrr.normalizeFloor`로 0/60 정규화.
- **Update.java:** `follow()`가 `getResponseCode()` 예외 시 연결을 닫지 않던 소켓 누수 수정, `org.json` `optString`이 JSON null을 `"null"` 문자열로 저장하던 문제(릴리스 노트·`html_url`) 정리, `Result.onReceive` null 방어.
- **UI·6개 언어:** 순수 `#FFFFFF`/`#000000` 배경, 접이식 설정, 1.25×/1.2× 글꼴 상한 유지. 새 문자열 35개(FPS 측정 24, 재부팅 배너·설정 4, 바로가기 7)를 6개 언어로 추가하고 `s_credit_text`를 v0.0.5로 갱신했습니다.
- **테스트:** `VrrTest.v005()` 추가 — timestats enable/disable argv·op 번호, 소수 경계, `fpsVerdict` 12경우, `rebooted`/`validBootId` 15경우, `shortcutOf`, `normalizeFloor`, 1MB 상한. 전체 **`VrrTest` 2,707검사**(기존 2,128 + 579). `tools/test.sh` versionCode 검사 5, `Lang` v0.0.5 문자열·포맷 검증 포함.

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. FPS 측정 UI의 `-enable`/`-dump -clear`/`-disable` 동작과 `displayRefreshRate` 출력 형식, 판정, 홈 화면 바로가기 표시, 재부팅 배너(`boot_id` 비교)는 기기에서 확인이 필요합니다.
- 재부팅 배너는 앱을 열 때만 동작합니다(부팅 직후 알림 없음 — 새 권한을 추가하지 않기 위한 선택). 기본 OFF입니다.
- `force_pad_floor_fps`의 유효 상태는 비디오 앱 종료·앱 전환·재부팅 후 설정값과 달리 실제로 풀릴 수 있습니다(Lkxuii 실측). 앱은 값을 쓰는 것까지만 합니다.
- 해외 실측은 OnePlus/OPPO·ColorOS 17 기기들이고 OPD2515에서 같다고 단정하지 않습니다.

## 0.0.4 (2026-12-28)

`v0.0.3` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 4). **앱별 주사율 프리셋 저장과 120Hz 페이지 상단 원탭 재적용**, SurfaceFlinger timestats 표시 주사율 진단, 해외 자료 반영, ReDoS 전수 점검·업데이트 안전성·UI 감사를 추가했습니다. **OPD2515 실기기 검증은 여전히 하지 않았습니다.**

### 새 기능

- **앱별 주사율 프리셋 영속 저장 & 원탭 재적용 (v0.0.4):**
  - ColorOS 17의 `oplusscreenmode` 앱별 지정(`pkg -> rateId`)은 메모리 상태라 재부팅 시 초기화됩니다. SmoothOS는 앱별 지정을 로컬 설정(`appRate.<pkg>`)과 백업 JSON에 저장해 두고, 120Hz 페이지 맨 위의 **`저장한 앱 프리셋 다시 적용 (N개)`** 버튼으로 한 번에 다시 보냅니다.
  - 재적용 결과는 각 앱의 `service call` 반환값(`Parcel`)을 세어 **성공 · 거부 · 확인 불가 · 실패**로 정직하게 요약하고, 거부·실패한 앱은 패키지명과 이유를 줄별로 보여 줍니다. 거부된 재적용은 저장된 프리셋을 지우지 않습니다. 마지막에는 `cmd display get-active-mode 0`의 실제 활성 모드를 붙입니다.
  - 전역 120Hz 투표(`voteOn`)가 켜져 있으면 **누르기 전에 확인창**을 띄우고(전역 투표가 앱별 지정을 덮을 수 있음, `Hz120Switch` 실측), 결과 요약에도 같은 경고(`s_app_vote_blocks`)를 붙입니다. 버튼 아래 안내 줄도 상태에 따라 `저장된 앱 프리셋 N개` / 전역 투표 경고 / 빈 상태를 보여 줍니다.
  - 앱 목록은 패키지명 순(TreeMap)으로 정렬해 결정적으로 보내고 표시합니다.
- **백업 JSON `appRates` — 하위 호환 선택 필드:** 패키지 allowlist(`Vrr.validPackage`), rateId allowlist(1=90 · 2=60 · 3=120 · 4=144 · 7=165만, 해제 0 금지), 최대 128개(`APP_PRESET_MAX`), 중복 패키지 키 거부, 정수·범위·제어문자 검사를 모두 통과해야 복원합니다. 이 필드가 없는 v0.0.3 이하 백업은 빈 목록으로 그대로 복원됩니다. 복원 시 `appRate.*` 프리셋을 교체 저장하고 "앱 프리셋 N개를 저장했습니다. 상단 버튼으로 다시 적용하세요"를 알립니다.
- **표시 주사율 검증·진단 (해외 자료 반영):**
  - `dumpsys SurfaceFlinger --timestats -dump -clear`의 `displayRefreshRate = 120 fps`(SurfaceFlinger가 실제로 표시한 주사율)를 `Vrr.parseTimestats()`로 파싱해 진단 요약에 추가했습니다(64KB 상한, 0~1000 fps만 허용, 앞의 불량 값은 건너뜀). 브로커 새 op `OP_TIMESTATS(10)`와 su 경로를 씁니다.
  - **명령 3탭 보강:** Windows CMD·PowerShell·Shell 모두에 ⑧ `dumpsys display`의 `mActiveModeId`/`mDefaultModeId`/`PRIORITY_*` 조회와 ⑨ SurfaceFlinger timestats 활성화·`displayRefreshRate` 조회를 추가했습니다(기존 ⑦ `cmd display get-active-mode 0` 유지).
  - 출처: `Macyear/oplus_vrr_120hz-lock`의 검증 절차(`dumpsys SurfaceFlinger --timestats -enable` → `-dump -clear` → `displayRefreshRate`), `TingYuNya/SmoothNya`의 SurfaceFlinger 기반 주사율 감시.
- **업데이트 확인 — 원본 v0.25 방식 반영:** 첫 응답 대기를 5초로 맞추고(응답이 없으면 1초 뒤 한 번 더), 실패 이유(`Update.why`)를 진단 요약에 남깁니다. `qoqoqi/android-frame-interpolation` v0.25의 "5초 안에 응답이 없으면 스스로 한 번 더 확인하고, 그래도 안 되면 이유를 화면과 진단 기록에 남깁니다"를 참고했습니다.

### 보안·파서·UI/UX 심층 감사

- **ReDoS 전수 점검:** `Vrr.mask`·`parseDumpsys`·`parseDisplayDumpsys`·`parseActiveMode`·`serviceResult`·`patch`/`parseBackup`·`validPackage`·`cmdSafe`·`looksLikeInjection`, `News.read`/`tagVersion`/`newer`, `Lang.s`/`f`/`t`에 100~200KB 적대 입력 42종을 넣어 `VrrTest.redos()` 회귀 테스트로 고정했습니다(각 2초 미만, 전체 10초 미만; 실측 최대 70ms). `Policy`·`Session` 정규식도 별도로 확인했습니다.
  - **발견·수정 ①:** `Vrr.mask`의 따옴표 비밀값 정규식 `"(?:[^"\\]|\\.)*"`이 닫히지 않은 `password="...`(200KB)에서 **StackOverflowError**(문자별 재귀 + 이차 백트래킹) → `"[^"\\]*+(?:\\.[^"\\]*+){0,64}"`(possessive·비롤백)로 선형화. 이스케이프된 따옴표(`password="abc\"def"`)도 계속 가립니다.
  - **발견·수정 ②:** `Vrr.serviceResult`가 `Result: Parcel(` 접두가 수만 번 반복되고 `)`가 없는 입력에서 `(.*?)` 지연 매칭으로 이차 시간 → `indexOf(')')` 기반 선형 파싱으로 교체하고 본문을 8KB로 제한합니다.
  - `parseActiveMode` 입력을 512KB로 제한하고, `News.read` 입력을 1MB로 제한합니다.
- **인앱 업데이트 안전성:**
  - `HttpURLConnection.setInstanceFollowRedirects(true)`가 GitHub 밖 https 호스트로 자동 리다이렉트할 수 있던 문제를 막아 **자동 리다이렉트를 끄고** `follow()`가 최대 4회까지 각 홉을 `downloadUrl()` allowlist(github.com / *.github.com / githubusercontent.com / *.githubusercontent.com, https)로 검사합니다. `fetch`·`fetchSha`·`download` 모두 이 경로를 씁니다.
  - 다운로드 시작 시 `cleanup()`이 같은 버전의 `.apk`·`.prev`·`.part`·`.part.dl`만 남기고 `.part`/`.dl` 임시 파일과 다른 버전의 `.prev`/`.apk`를 정리합니다(심볼릭 링크 탈출 방지).
  - `Update.Result` 수신기가 `Link.prefs`가 아닌 자체 `SharedPreferences`를 쓰고, `EXTRA_INTENT`/시작 예외를 null-safe로 처리합니다. 손상된 `EXTRA_INTENT`로 크래시하지 않습니다.
- **다이얼로그·라이트/다크·6개 언어 감사:**
  - 비활성 버튼 라벨에 남아 있던 청록 회색(`0xFF2A5F59`/`0xFF6C7D79`)을 단색 팔레트(라이트 `#9A9A9A` / 다크 `#666666`)로, `Ui.Frames`의 청록 회색을 단색 회색으로 정리했습니다.
  - 누름 리플이 고정 흰색이라 라이트 `#FFFFFF`에서 안 보이던 것을 테마별(라이트 검정 13% / 다크 흰색 20%)로 바꿨습니다.
  - `Ui.dialog`·`Ui.fold`·`SmoothOsTileService`·`attachBaseContext`(1.25× 상한, 본문/팝업 1.25×, 버튼/칩/입력 1.2×)와 버튼 줄바꿈을 다시 점검했습니다. 모든 배경은 순수 `#FFFFFF`/`#000000`을 유지합니다.
- **6개 언어·문서:** 새 문자열 7개(`s_preset_reapply`, `s_preset_empty`, `s_preset_saved`, `s_preset_vote_q`, `s_preset_none`, `s_preset_reapplied`, `s_preset_restored`)와 `s_app_assigned` 문구 변경, `s_credit_text` v0.0.4를 6개 언어로 반영했습니다. README 6종·`docs/COLOROS.md`·`THIRD_PARTY.md`·`CHANGELOG.md`를 갱신했습니다.
- **테스트:** `VrrTest` 2,128검사(기존 1,883 + 245), `tools/test.sh` versionCode 4 검사, `VrrTest` 컴파일에 `News.java` 추가. 전체 `bash tools/test.sh`와 `app/build.py` 통과.

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 프리셋 원탭 재적용과 앱별 성공/거부 요약, `dumpsys SurfaceFlinger --timestats`의 `displayRefreshRate` 출력 형식, 업데이트 리다이렉트 allowlist 동작, 42종 ReDoS 회귀 테스트는 기기에서 확인이 필요합니다.
- `SurfaceFlinger --timestats`는 timestats가 꺼져 있으면 값이 없을 수 있어 진단에 "확인 불가(timestats 꺼짐 또는 응답 없음)"으로 표시됩니다. 명령 3탭에는 활성화(`--timestats -enable`) 명령을 함께 넣었습니다.
- 해외 자료에서 `oplus_vrr_config.json`의 `adfr_enable` 키와 ColorOS 17 ADFR 3.0 하드웨어 1Hz 강하(`SmoothNya`)가 언급되지만, OPD2515는 실기기 미검증이고 ADFR 해제에는 Shizuku/루트가 필요해 이번 버전에서는 **문서로만 기록**하고 패치하지 않았습니다(기존 4키 패치는 `adfr_enable`을 건드리지 않음).

## 0.0.3 (2026-12-28)

`v0.0.2` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 3). 상단 **빠른 설정 타일**, 기기 **지원 주사율 자동 감지**, `dumpsys display` 진단, 글꼴 배율·대화상자·보안/파서 심층 감사를 추가했습니다. **OPD2515 실기기 검증은 여전히 하지 않았습니다.**

### 새 기능

- **빠른 설정 타일 (`SmoothOsTileService`) — v0.0.3:** 알림창을 내려 1탭으로 **120Hz 투표 켜기/끄기**. 상태 라벨은 정직합니다: `SmoothOS 120Hz 투표됨` / `SmoothOS 기본` / `SmoothOS 브로커 필요`, 보조 문구는 `투표 ≠ 실제 120Hz 고정`(TouchIdle·발열·AOD가 더 우선할 수 있음). 브로커 미연결·루트 없음·요청 실패 시 크래시 없이 앱을 열어 안내합니다. 앱의 120Hz 투표 버튼과 같은 `voteOn` 상태를 공유하고 `TileService.requestListeningState`로 즉시 갱신합니다. (benchmark: Kangmori/Hz120Switch·TingYuNya/SmoothNya)
- **지원 주사율 자동 감지 (`Display.getSupportedModes`) — v0.0.3:** 120Hz 페이지에 `지원 주사율: 60 / 90 / 120 Hz (최대 120 Hz)`를 표시합니다(6개 언어). 앱별 지정 칩은 기기 지원 목록에 맞춰 자동 구성되어, OPD2515(최대 120Hz)에서는 `120Hz / 90Hz / 기본(해제)`만 활성이고 `165Hz / 144Hz (미지원 가능)` 칩은 비활성(회색)으로 표시합니다. 기본 선택은 최고 지원 주사율이며 165Hz 칩도 추가했습니다. 지원 목록을 읽지 못한 경우에만 예전처럼 `120 / 144 / 90`을 표시합니다.
- **`dumpsys display` 간단 진단 — v0.0.3:** `mActiveModeId`/`mDefaultModeId`와 `PRIORITY_*` 투표 줄(`PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE -> BaseModeRefreshRateVote{ ... }` 등)을 안전하게 파싱해 진단 요약에 `dumpsys display: mActiveModeId=1 · PRIORITY_* N건: ...`으로 추가합니다. 제어문자·서로게이트 제거, 값당 120자·16개 제한, `Vrr.mask` 통과를 테스트했습니다. 고정 필터(`OP_DISPLAY_DUMP`, `dumpsys display | grep -E 'mActiveModeId|mDefaultModeId|PRIORITY_'`)로 작은 출력만 받습니다.
- **자체 발굴 (`web_search` 1회) — v0.0.3:**
  - `Kangmori/Hz120Switch` 실측: **전역 잠금과 앱별 고정은 상호 배타** — 전역 120Hz 투표가 켜져 있으면 앱별 지정이 덮일 수 있습니다. 이제 앱별 지정 접기에 경고를 표시하고 진단 요약에도 기록합니다.
  - `Macyear/oplus_vrr_120hz-lock`: `dumpsys display`의 `PRIORITY_*`·`mActiveModeId` 형식과 "`TouchIdle switch`는 기기 능력 표시이고 실제 스위치는 `TouchIdleBean.mEnable`" FAQ를 문서화하고 테스트로 고정했습니다. 지원 모드 칩 자동 구성도 Hz120Switch의 `Display.getSupportedModes()` 방식에서 착안했습니다.
  - `tryptz/Force165hz-Oneplus-15-NoRoot`: OnePlus 16(`refresh_rate_config.xml` v20260902)의 `rateId 8 = 185Hz`를 문서에 기록했습니다(OPD2515에는 해당 없음).

### 보안·파서·UI/UX 심층 감사

- **글꼴 배율·화면 크기 예산:** Activity `attachBaseContext`에서 시스템 글꼴 배율을 1.25×로 상한. 본문/팝업 1.25×, 버튼/칩/입력 1.2×를 `px`로 계산합니다. 세로 부모의 모든 버튼은 전체 폭 + 줄바꿈(최대 4줄), 접이식 헤더는 좌측 정렬 + 최대 5줄, 칩은 2줄, 라디오 목록은 3줄까지 줄바꿈합니다. 360dp 폰과 태블릿 가로모드에서 잘리지 않도록 여백을 점검했습니다.
- **대화상자 안전성:** 모든 `AlertDialog`를 순수 `#FFFFFF`/`#000000` 불투명 배경의 커스텀 `Dialog` 도우미(`Ui.dialog`/`dialogView`/`list`)로 교체했습니다. 제목은 고정, 본문은 한 번 측정해 화면 높이의 55% 이내(최소 96dp)로 상한, `ScrollView`로 스크롤, 하단 버튼 행은 `weight=0`으로 스크롤 밖에 고정합니다(재측정·`requestLayout` 반복 없음). 입력칸도 순수 색 배경으로 통일했고 등록 해제 대화상자의 기본 TextView 색이 테마와 어긋나던 문제를 고쳤습니다.
- **`Vrr.mask`:** `X-API-Key`, `MY_SECRET_KEY`, `SECRET`, `APIKEY`, `Client_Secret`, `PROXY-AUTHORIZATION`, `Password`(NBSP 구분) 같은 대문자·접두·하이픈 키와 `secretValue`/`tokenValue`까지 마스킹합니다. `github_pat_`, `glpat-`, `xox[baprs]-`, `AIza…`, `sk_`/`pk_`/`rk_`, JWT 토큰과 `Authorization`/`Cookie` 헤더 전체를 가립니다. 유니코드 공백·단독 서로게이트 입력에서도 예외 없이 가리며, 정상 진단 줄(`mActiveModeId`, `PRIORITY_*`, `mTimeOut`, `peak_refresh_rate`, `ConfigSource`, `SystemSource`)은 그대로 둡니다.
- **`Vrr.parseDumpsys`/`parseOplusVrrDumpsys`:** 유니코드 공백(NBSP·전각 공백) 허용, 제어문자 제거, `mTimeOut`/`mLowestRate` 자릿수 초과 시 부분 일치 금지, 512KB 상한. `TouchIdle switch`(능력)와 `TouchIdleBean.mEnable`(실제 스위치)를 구분하는 회귀 테스트를 추가했습니다.
- **`Vrr.parseActiveMode`:** 유니코드 공백 허용, `raw`의 제어문자 제거·200자 제한, `Mode ID`/해상도/fallback `refreshRate`의 자릿수 초과 부분 일치 금지, 소수 6자리까지, `Mode ID` 미확인 시 미파싱.
- **`Vrr.serviceResult`:** 따옴표 ASCII 페이로드 안의 가짜 `00000001`을 무시하고 그 앞 32비트 워드만 읽으며 유니코드 공백을 허용합니다.
- **백업 JSON:** `exportBackup`이 U+2028/U+2029도 `\uXXXX`로 이스케이프합니다. `parseBackup`의 JSON 바깥 유니코드 공백·서로게이트 필드명 거부 회귀 테스트를 추가했습니다.
- **`News.tagVersion`/`newer`:** 유니코드 공백·비ASCII 숫자·서로게이트·제어문자를 거부하고 임의 길이 숫자 비교를 테스트로 고정했습니다.
- **`Vrr.perAppArgv`/`validPackage`/`parseRateId`:** NBSP·전각 공백·서로게이트·전각 점을 거부하는 테스트를 추가했습니다.
- **6개 언어·문서:** 타일 상태 5종, 지원 주사율, 미지원 칩, 165Hz 칩, 전역 투표 경고 등 신규 문자열을 6개 언어로 추가하고 `s_credit_text`를 v0.0.3으로 갱신했습니다. README 6종·`THIRD_PARTY.md`·`docs/COLOROS.md`·`CHANGELOG.md`를 최신화했습니다. 순수 단색 배경·접이식 설정을 유지합니다.
- **테스트:** `VrrTest` 1,883검사(기존 1,588 + 295), `NewsTest` 확장, `tools/test.sh` versionCode 3 검사. 전체 `bash tools/test.sh`와 `app/build.py` 통과.

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 빠른 설정 타일 동작·타일 라벨 표시, 지원 주사율 감지, `dumpsys display` 필터 출력 형식, 전역 투표와 앱별 지정의 배타성, 글꼴 배율 상한과 새 대화상자 렌더링은 기기에서 확인이 필요합니다.
- 타일은 앱이 마지막으로 보낸 투표 상태만 기억합니다(시스템이 투표 자체를 조회할 공개 API가 없음). 재부팅 후에는 타일이 `SmoothOS 기본`으로 돌아가며 자동 재투표(Broker)가 보낸 투표도 타일에는 별도로 표시되지 않습니다.

## 0.0.2 (2026-12-28)

`v0.0.1` 바로 위에 업데이트할 수 있는 패치 버전입니다(versionCode 2). 해외 ColorOS 17 실측 자료에서 확인된 **비루팅 앱별 주사율 지정**과 **실제 활성 모드 검증**, **최고 주사율 특수값 1 전략**을 추가하고 앱 자체 감사에서 찾은 버그를 고쳤습니다. **OPD2515 실기기 검증은 여전히 하지 않았습니다.**

### 새 기능 (해외 ColorOS 17 검증 자료 반영)

- **비루팅 앱별 주사율 지정 — `oplusscreenmode` 트랜잭션 12 (requestGameRefreshRate):** `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`(해제 `i32 0`). `rateId`는 Hz 순서가 아니라 **1=90Hz, 2=60Hz, 3=120Hz, 4=144Hz, 7=165Hz**입니다(출처: `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot`).
  - 패키지명은 엄격한 allowlist(`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`, 최대 128자)로 검사해 셸/인젝션 문자를 완전히 막고 `ProcessBuilder` argv 배열로 실행합니다.
  - **120Hz 페이지 → 접이식 “앱별 주사율 지정 (비루팅)”** 섹션: 보간 대상 앱(홈에서 고른 게임) 체크박스 + 직접 패키지 입력 + `120Hz`/`144Hz`/`90Hz`/`기본(해제)` 칩 + 선택 앱 일괄 적용/해제.
  - ColorOS `oplusscreenmode`는 시스템 메모리 상태라 **재부팅하면 초기화**됨을 앱에 정직하게 안내하고, 마지막 요청을 “지정됨(재부팅 시 초기화)”로 표시합니다.
- **실제 활성 디스플레이 모드 검증 — `cmd display get-active-mode 0`:** 결과를 파싱해 **`120.00 Hz (Mode ID 1) 1680x2520`**처럼 표시합니다. 120Hz 투표·앱별 지정·설정 적용 직후 자동으로 다시 읽고, **투표 결과와 실제 활성 주사율을 분리**합니다(`120Hz 투표 보냄 ≠ 실제 120Hz 적용됨`). 진단 요약에도 포함됩니다.
- **최고 주사율 특수값(`1`) 전략 토글 (비루팅 선택 옵션, 기본 OFF):** `peak_refresh_rate=1`, `min_refresh_rate=1`(출처: `Kangmori/Hz120Switch`). ColorOS 17의 `SettingsObserver`가 `120.00001`/`0`으로 되돌릴 수 있음을 명시하고, 적용 전 원래값 백업 + 적용 후 `cmd display get-active-mode 0`로 실제 확인 + 끄면 원래값만 복원합니다.
- **자체 발굴 개선 (`web_search` 1회):** `service call` 반환값(`Result: Parcel( 00000000 00000001 ... )`)을 해석해 시스템이 요청을 받아들였는지(1)/거부했는지(0) 표시하고, `OplusRefreshRateCore` 우선순위(일반 창 0 < MEMC 투표 70 < 발열 80 < 전환 애니메이션 90 < AOD 121)·`overridePeakRefreshRateIfNeed`(투표 후 peak 자동 상향)·`setAppOverrideRefreshRate`(권한 필요)·`requestRefreshRateWithToken`(트랜잭션 13, 토큰이 호출자 종료에 묶임)을 조사해 `docs/COLOROS.md`·`THIRD_PARTY.md`·README에 기록했습니다.

### 보안·파서·UX 자체 감사 수정

- **진단 마스킹(`Vrr.mask`) 보강:** PEM 개인키 블록(미종결 포함), lowerCamelCase/`snake_case` 비밀키(`apiKey`, `accessToken`, `clientSecret`, `mToken` 등), `Bearer`/`Basic` 인증, `Cookie`/`Set-Cookie` 헤더, 따옴표로 감싼 공백 포함 비밀 값을 가립니다. 정상 진단 줄(`mTimeOut=3500`, `peak_refresh_rate: 120.00001`, `ConfigSource=...`)은 그대로 둡니다.
- **백업 JSON 검증 보강:** 음수(별도 `negative`), int/long 초과(`overflow`), 소수·지수(`not_integer`), C0/C1 제어문자, 서로게이트(단독·짝)를 거부하고, 내보내기의 문자열 이스케이프(`q`)도 제어문자·서로게이트를 `\uXXXX`로 안전하게 씁니다. 새 필드 `peakOne`은 **선택 항목**이라 v0.0.1 백업도 그대로 복원됩니다(없으면 false).
- **자동 업데이트(`Update`, `News`) 검증 보강:** 태그는 실제 문자열만 받고 `"v"`, `"vv"`, `""`, 비문자열 숫자(`1e999` 포함), 접미사·5자리 이상 숫자·64자 초과를 거부합니다. 버전 비교는 오버플로 없이 임의 길이 숫자를 비교하고 `null`/비숫자 구간을 안전하게 처리합니다. 에셋은 정확한 `SmoothOS-<tag>.apk`만 고르고, 다운로드 URL·리다이렉트는 GitHub의 https 호스트만 허용합니다. `User-Agent`는 `SmoothOS/0.0.2`이며 manifest·README·CHANGELOG와 일치합니다.
- **360dp/태블릿 가로모드 UX:** 버튼 줄을 `Ui.actions()`로 바꿔 480dp 미만에서는 세로로 쌓아 긴 라벨이 잘리지 않게 했고, 4개 칩(120Hz/144Hz/90Hz/기본)은 14sp로 줄였습니다. 설정값을 읽지 못했을 때(`?`) 입력칸이 `0`을 보여 주고, `vrrLastProblem`이 실제로 기록되도록 했습니다.
- **문서·테스트:** `docs/COLOROS.md`, `THIRD_PARTY.md`, README 6개 언어, 앱 내 출처 문구(`Lang.SIX`)를 v0.0.2로 갱신했습니다. `VrrTest`(1,588검사)·`NewsTest`에 회귀 테스트를 추가하고 `tools/test.sh` 버전 검사에 `Update.VERSION`·`README*.md`·`versionCode 2`를 넣었습니다.

### 정직한 한계

- OPD2515 순정/임시 루팅 실기기에서 여전히 검증하지 않았습니다. 앱별 주사율(트랜잭션 12)·`cmd display get-active-mode 0`·`peak/min=1` 전략·`service call` 반환값 해석은 해외 기기(OnePlus 15T 등) 실측 자료와 JVM 테스트만 근거로 합니다.
- 앱별 지정과 전역 투표는 메모리 상태라 재부팅 시 초기화되고, 발열·AOD·TouchIdle이 더 우선할 수 있습니다.

## 0.0.1 (2026-12-28)

**SmoothOS** 첫 정식 릴리스입니다. [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25(엔진 2)** 를 바탕으로 한 수정판(GPL-3.0-or-later + 출처 표시 예외)이고, 패키지명은 `dev.warage.smoothos`입니다. 아래 원본 변경 내역(0.25 이하)은 그대로 이어집니다.

### ColorOS 17 (OPD2515) 120Hz · TouchIdle

- **임시 루팅(su) — TouchIdle 해제:** `/my_product/etc/oplus_vrr_config.json` 원본을 덮어쓰지 않고 사본에서 `touch_idle`·`hw_enable`·`sw_enable`·`touch_frame_change`를 모두 `false`로 패치합니다. 네 키가 실제로 있고 true/false인지 먼저 검사하고, 없으면 안전하게 중단하며 없는 키를 알려 줍니다. `nsenter -t 1 -m mount --bind` 뒤 되읽기 검증 → `setprop ctl.restart zygote` 소프트 리부팅. **원탭 복원**(`umount` + 소프트 리부팅). 완전 재부팅 시 자동으로 순정 복귀.
- **비루팅(순정) — 기본 보간 + 주사율 방어:** TouchIdle JSON은 읽기 전용이라 끌 수 없음을 앱에 정직하게 표시. 대신 120Hz 투표(`service call oplusscreenmode 4 i32 1 i32 3`, 해제 `i32 0 i32 3`)를 보간 도우미(adb 셸)로 실행, **보간 중 60Hz 드롭 시 자동 재투표**(쿨다운 10/20/60/120초, 배터리 15% 미만·충전 중 제외, 10분 8회 제한, Broker에서 동작), `force_pad_floor_fps`(0/60, 최대 60Hz까지만 올라감을 명시)·`peak_refresh_rate`·`min_refresh_rate`·`user_refresh_rate`·`oplus_customize_screen_refresh_rate` 읽기/적용/원상복구.
- **게임 어시스턴트 화이트리스트 안내·바로가기**(미검증 커뮤니티 제보임을 명시).
- **모드 배지:** “임시 루팅(su) — TouchIdle 완전 해제 가능” vs “비루팅(순정) — 기본 보간 + 주사율 방어”.
- **실기기 검증 전:** 앱 안내·진단·README·릴리스 노트에 명시.

### 앱 기능

- **6개 언어:** 한국어 / English / 简体中文 / 繁體中文 / 日本語 / ไทย (SmoothOS 추가 UI 문자열 전체, 설정에서 언어 선택 가능; 원본 화면은 한국어/영어).
- **순수 단색 화이트/블랙 테마:** `#FFFFFF` / `#000000` / 시스템 자동. 그라데이션·장식 오브 없음.
- **접이식(아코디언) 설정:** 홈·120Hz·화질·실험·연결·정보의 긴 묶음을 접기/펼치기.
- **인앱 자동 업데이트:** `WaraGe/SmoothOS` GitHub Releases API 확인, 다운로드 진행률·최대 3회 재시도·기존 APK 보존(`.prev`)·`.sha256` 검증·실행 시 팝업 ON/OFF.
- **진단 요약·로그 복사:** 모드, `dumpsys oplus_vrr_service` 핵심, `oplus_vrr_config.json` 키·값, 마운트 상태, 5개 주사율 설정값, 자동 재투표 통계, 버전·기기 정보. 시리얼·MAC·IP·와이파이 이름·이메일·토큰·긴 16진수·IMEI류 자동 마스킹.
- **설정 백업/복원 JSON:** 스키마·앱/패키지·필드별 타입·범위·제어문자·알 수 없는 필드·중복 키·64KB 길이를 엄격 검증하고 하나라도 틀리면 통째로 거부.
- **확인·복구 명령 3종:** Windows CMD(`findstr`, 큰따옴표 안전) / PowerShell / Shell 원탭 복사.
- **출처·라이선스:** GPL-3.0-or-later + 출처 표시 예외 + 함께 쓰는 소프트웨어를 앱 안에서 표시하고, SmoothOS 수정 사실을 명시.
- **새 아이콘:** 순수 블랙 배경 + 3겹 화이트/실버/차콜 프레임 보간 모션 심볼(adaptive `#000000` + foreground + legacy/round mipmap).
- **패키지·버전:** `local.fg.control` → `dev.warage.smoothos`, 앱 이름 SmoothOS, 0.0.1 / versionCode 1.

### 테스트

- 기존 `tools/test.sh` 전체 통과 + 신규 `app/test/VrrTest.java` (JSON 패치·키 검사·dumpsys 파서·설정값 검증·명령 인젝션 방어·백업 스키마·자동 재투표 규칙·마스킹·6개 언어, 1,200개 이상 검사).

## 0.25 (2026-12-27)

앱을 고친 버전입니다. 보간은 엔진 2와 같습니다.

- **앱 정보**에 **출처와 라이선스**를 넣었습니다. 무엇을 참고했는지와 라이선스 전문을 인터넷 없이도 앱 안에서 볼 수 있습니다.
- **로그인 없이 보내기**와 **GitHub에 알리기**가 기기 칸에 **앱 버전과 엔진 번호**를 채웁니다. 엔진만 따로 업데이트할 수 있어서, 앱 버전만으로는 어느 엔진에서 생긴 문제인지 알 수 없었습니다. 진단 정보에는 전부터 들어 있었습니다.

### 피드백으로 고친 것

- **업데이트를 확인하지 못했을 때 이유를 보여 주고**, 진단 기록에도 넣습니다. 실패하면 한 번 더 시도합니다. 지금까지는 이유와 관계없이 "인터넷 연결을 확인하세요"라고만 나왔습니다. ("업데이트 불가", 갤럭시 탭, Android 17, 0.24. 다른 태블릿에서도 가끔 응답이 없어 10초 뒤 실패하는 것을 확인했습니다. 0.24에서는 다시 누르면 됩니다.)
- **GPU가 지원하지 않는 기기에서 그 이유를 알려 줍니다.** 지금까지는 "보간이 계속 멈춰 중단했습니다"라고만 나왔습니다. ("보간이 켜지지 않음", Mi Pad 4, Adreno 512. 이 기기에서는 0.25에서도 쓸 수 없습니다.)

### 그 밖에 고친 것

- 엔진을 업데이트한 뒤에도 **앱 정보**에 "새 버전이 있습니다"가 남던 것을 고쳤습니다.

## 엔진 2 (2026-12-27)

0.24에서 **업데이트 확인**을 누르면 앱을 다시 설치하지 않고 받을 수 있습니다. 앱 버전은 0.24 그대로이고, 설정과 등록도 남습니다. 마음에 들지 않으면 **앱 정보**에서 되돌릴 수 있습니다.

### 피드백으로 고친 것

- **"화면이 검은색으로 변하고 소리만 남"** (갤럭시 Z 폴드2, Android 13, 0.24, 삼성 브라우저): 브라우저의 **비밀 모드**처럼 캡처가 금지된 창은 안드로이드가 검은 그림으로 줍니다. 그 그림을 원래 화면 위에 덮어서 검게 보였습니다. 이제 그런 창이 있으면 보간을 쉬고 원래 화면을 보여 줍니다. 창이 사라지면 다시 보간합니다. 비밀 모드에서는 보간되지 않습니다.
  - Retroid Pocket Duo(Android 16)에서 캡처를 금지한 시험 창으로 같은 증상을 만들어 확인했습니다. 제보하신 분은 비밀 모드를 끄니 잘 된다고 알려 주셨습니다. **Android 13에서는 이 기능이 동작하지 않습니다.** 시스템이 금지된 창이 있는지 알려 주지 않아, 전처럼 검게 보일 수 있습니다. 그때는 일반 탭을 쓰거나 보간을 꺼 주세요. Android 14와 15에서는 확인하지 못했습니다.

### 달라진 것

- **만들어 낸 그림의 검은 얼룩을 줄였습니다.** 30fps 게임처럼 움직임이 클 때 연기나 불꽃 뒤로 검은 얼룩이 깜빡이던 문제입니다. 앞뒤 진짜 그림의 그 자리 주변에 없는 밝기가 나오면 두 그림을 섞은 색으로 되돌립니다. PC에서 게임 영상으로 재면 레이싱 장면의 연기에서는 90% 넘게, 빠르게 도는 총싸움 장면에서는 20% 남짓 줄었습니다. 빠르게 돌 때 그림이 물결처럼 일그러지는 것은 그대로입니다.
- **로고나 화면 일부가 갑자기 나타나거나 어두워질 때 까맣게 깨지던 것을 고쳤습니다.** AYN Odin3에서 30fps 게임의 오프닝 로고로 확인했습니다.
- 새 스위치는 없고 항상 적용됩니다. GPU 시간은 한 장에 약 0.1ms(Odin3)에서 0.3ms(Retroid Pocket Duo, 1080p) 늘어납니다.

## 0.24 (2026-12-26)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

### 피드백으로 고친 것

- **"명조에서 화면이 한 번씩 깜빡임"** (Lenovo TB320FC, Android 15, 0.23.5): **저지연 모드**에서 게임의 fps가 들쭉날쭉하면 몇 초마다 출력 창을 바꿨고, 그때 창에 남아 있던 옛 그림이 보일 수 있었습니다. 보내 준 기록에 창을 새로 연 것이 88번 남아 있어 찾았습니다. 이제 fps가 충분히 고른 뒤에만 바꾸고, 바꾸는 동안에는 게임 화면을 그대로 보여 줍니다.
  - Retroid Pocket Nova와 Duo에서 60fps와 40fps를 오가는 시험 그림을 32초 돌리면 고치기 전에는 저지연 상태가 8번, 고친 뒤에는 2번 바뀌었습니다. 제보하신 기기와 명조에서는 아직 확인하지 못했습니다. 써 보고 알려 주세요.

### 달라진 것

- **앱과 엔진을 나눴습니다.** 보간과 기능을 모두 `frame-interpolation.dll` 하나에 담았습니다. 앱은 연결하고 설정을 보여 주는 일만 합니다. 다음부터 **업데이트 확인**이 새 엔진을 찾으면 설치 창 없이 바꾸고, **앱 정보**에서 되돌립니다. 새 엔진이 계속 멈추면 직전 엔진으로 스스로 돌아갑니다. 엔진은 앱에도 들어 있어 DLL을 따로 받을 필요는 없습니다. 같은 파일을 에뮬레이터에도 넣을 수 있습니다. [자세히](docs/ENGINE_PACK.md)
- **직접 만든 엔진:** 소스를 고쳐 엔진만 빌드해 넣을 수 있습니다. 처음에는 꺼져 있습니다. [만드는 방법](docs/CUSTOM_ENGINE.md)
- **앱이 꺼진 뒤 다시 연결하지 못하던 문제:** 앱이 시스템에 의해 꺼졌다 켜지면 보간 프로그램은 도는데 앱에는 "연결되지 않음"으로 나올 수 있었습니다.
- **보간 방식은 하나:** 실험실의 **새 보간 방식**으로 통일했습니다. 윤곽과 고정된 글자를 더 잘 지키고 GPU를 덜 씁니다. 철망이나 타일처럼 촘촘히 반복되는 무늬는 원래 방식이 더 나았습니다.
- **120Hz 유지 하나로:** **60fps 이하 게임은 120Hz로**와 합쳤습니다. 화면을 120Hz로 맞추고, 기기가 뜨거워 시스템이 60Hz로 묶을 때도 풉니다. 둘을 다르게 두었으면 **120Hz 유지**의 값을 따릅니다.
- **프레임 표시창:** 끔, 자세히, 간단히 가운데 고릅니다.
- **등록 해제:** 창 하나에서 열쇠도 지울지 고릅니다. **신뢰 지우기**는 따로 없습니다.
- **해상도 줄여 처리**를 실험실에서 화질로 옮겼습니다.
- **뺀 기능:**
  - **원래 보간 방식**, **HUD 보호:** 새 방식이 대신합니다.
  - **가벼운 처리**, **밀릴 때만 가벼운 처리:** GPU가 버거우면 **해상도 줄여 처리**를 켜세요.
  - **ColorOS에 120Hz 요청**(0.23.5의 실험 기능): 시험할 기기가 없어 뺐습니다. 화면이 떨어지면 바로 120Hz로 되돌리는 기능은 그대로입니다.
- **베타 앱은 더 내지 않습니다.** 0.6이 마지막이고 시험 엔진이 대신합니다. 쓰던 베타는 지우고 이 앱을 쓰세요.
- **확인한 것:** Retroid Pocket Nova와 Duo, 레노버 TB324ZC에서 시험 그림으로, TB324ZC에서는 유튜브로도 확인했습니다. AYN Odin3에서는 같은 엔진 소스로 만든 시험판으로 확인했습니다. 실제 게임과 긴 시간 사용은 확인하지 못했습니다.

## 0.23.5 (2026-12-26)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **120Hz로 맞춰도 화면이 60Hz로 떨어지는 기기:** OPPO OPD2515(Android 17)는 앱의 낮은 주사율 요청을 막아 두어도 화면을 60Hz로 그렸습니다. 막는 설정을 새로 넣으면 120Hz로 돌아왔습니다. 그래서 보간하는 동안 화면이 갱신되는 간격을 재어, 떨어지면 바로 120Hz로 되돌립니다. 이미 120Hz를 잘 지키는 기기에서는 달라지는 것이 없습니다. **홈**의 **60fps 이하 게임은 120Hz로**가 켜져 있을 때 적용됩니다.
  - Lenovo TB324ZC에서 화면을 억지로 60Hz로 떨어뜨리면 0.1~0.2초 만에 돌아오는 것을 봤습니다. OPPO OPD2515에서는 확인하지 못했습니다.
  - 자꾸 오르내리면 가만히 60Hz로 있는 것보다 보기 나쁩니다. 30초 안에 6번 떨어지면 1분 동안 그대로 두고, 또 그러면 2분, 4분, 최대 8분까지 늘립니다. 이것도 TB324ZC에서 봤습니다.
  - 되돌린 횟수와 그 직후의 주사율을 진단 기록에 남깁니다.
- **ColorOS에 120Hz 요청(실험실, 기본 꺼짐):** OPPO, OnePlus, realme 기기에서만 보입니다. 공개된 분석을 보면 ColorOS는 마지막 터치 뒤 몇 초가 지나면 그리는 속도를 60Hz로 내립니다. 위의 되돌리기로 부족할 때 켜 보세요. 60fps 이하 게임이나 영상을 보간하는 동안만 시스템에 120Hz를 요청하고, 끝나면 취소합니다. ColorOS 기기가 없어 실제로 통하는지는 확인하지 못했습니다. 이 기기들에서는 화면이 떨어질 때 시스템의 해당 기능 상태도 진단 기록에 남깁니다.

## 0.23.4 (2026-12-25)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **화면이 60Hz와 120Hz를 계속 오가며 보간이 쉬던 문제:** 0.23.3은 화면이 60Hz에 2초 연속 머물러야 앱의 낮은 주사율 요청을 막았습니다. 그래서 60Hz와 120Hz를 짧게 오가는 기기에서는 막지 못할 수 있었습니다. 이제 120Hz로 맞춘 뒤 한 번이라도 떨어져 새 그림이 들어갈 자리가 없어지면 바로 막습니다. **홈**의 **60fps 이하 게임은 120Hz로**가 켜져 있을 때 적용됩니다.
  - OPPO OPD2515(Android 17)에서 보내 준 진단 내용으로 찾았습니다. PC 시험만 했고 그 기기에서는 확인하지 못했습니다. 원인이 더 있을 수 있어, 언제 막았는지 진단 기록에 남깁니다.

## 0.23.3 (2026-12-25)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **유튜브에서 터치할 때만 120Hz가 되던 문제:** 0.23.1의 수정으로는 해결되지 않았습니다. 유튜브처럼 화면 맨 앞의 앱이 주사율을 직접 요청하면, 앱이 화면을 120Hz로 맞춰 두어도 Android가 그 요청을 따라 60Hz나 30Hz로 내렸습니다. 이제 그 때문에 새 그림이 들어갈 자리가 없어지면, 보간하는 동안에는 요청을 따르지 않고 120Hz를 지킵니다. 60fps 영상뿐 아니라 화면이 30Hz로 내려간 30fps 영상에도 적용됩니다. 24fps 영상처럼 자리가 남으면 그대로 둡니다. 영상을 볼 때 배터리를 더 쓸 수 있으며, **홈**의 **60fps 이하 게임은 120Hz로**에서 끌 수 있습니다.
  - Xiaomi Pad 6 제보자가 보내 준 진단 내용으로 원인을 찾았습니다. 앱의 요청 범위를 묶는 방법은 PR #48에서 왔습니다. Lenovo TB324ZC에서 60fps를 요청하는 시험 앱으로 재현하고, 고친 뒤 120Hz를 지키는 것을 봤습니다. 30Hz로 내려가는 경우는 시스템 설정을 흉내 내서만 확인했습니다. Xiaomi Pad 6과 실제 유튜브에서는 확인하지 못했습니다.

## 0.23.2 (2026-12-25)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **Android 17에서 화면을 120Hz로 유지하지 못하던 문제:** Android 17에서 주사율을 바꾸는 시스템 함수의 형식이 달라져 **120Hz 유지**와 **60fps 이하 게임은 120Hz로**가 켜져 있어도 듣지 않았습니다. 화면이 60Hz로 떨어지면 새 그림이 들어갈 자리가 없어 보간이 쉬었습니다. 이제 새 형식도 씁니다. Android 16 이하에서는 전과 같은 방식입니다.
  - Android 17의 OPPO 태블릿에서 게임이 보간되지 않는다는 제보로 찾았습니다. 공개된 Android 17 소스에 맞춰 고치고 PC에서 흉내 낸 시험으로 확인했습니다. Android 17 기기에서는 확인하지 못했습니다.

## 0.23.1 (2026-12-25)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **유튜브 같은 영상 앱에서 60Hz로 떨어지던 화면:** 시스템이 120Hz까지 허용하면서도 영상 앱에서는 60Hz로 낮추고 터치할 때만 올리는 기기가 있습니다. 그러면 60fps 영상 사이에 새 그림이 들어갈 자리가 없어 보간이 쉽니다. 이제 60fps 영상이나 게임이 60Hz 화면을 꽉 채우는 것이 2초 이어지면, 보간하는 동안 화면을 120Hz로 맞춥니다. 전에는 120Hz보다 빠른 화면에서만 이렇게 했습니다. 시스템이 아예 60Hz까지만 허용할 때의 동작은 전과 같습니다. **홈**의 **60fps 이하 게임은 120Hz로**에서 끌 수 있습니다.
  - Xiaomi Pad 6에서 유튜브만 터치할 때 120Hz가 됐다가 60Hz로 돌아온다는 제보를 바탕으로 했습니다. Lenovo TB324ZC에서 같은 상황을 흉내 내, 전에는 60Hz에 머물고 고친 뒤에는 120Hz로 돌아오는 것을 봤습니다. Xiaomi Pad 6과 실제 유튜브에서는 확인하지 못했습니다.

## 0.23 (2026-12-25)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **Adreno 650(스냅드래곤 865, 870)에서 어두워지며 깜빡이던 문제:** 보간한 그림만 절반 밝기로 나와 화면이 검게 번쩍이던 원인을 이슈 #64의 제보자가 찾아 주었습니다. 그림 네 장을 GPU에 한꺼번에 등록하던 것을 하나씩 등록하게 바꿨습니다. 규격에 맞는 방법이었지만 이 GPU의 512.502 드라이버에서 새 프레임이 검게 읽혔습니다. 제보자는 0.22.3-beta에서 이 부분만 고쳐 깜빡임이 없어진 것을 확인했습니다. 이 버전으로는 Adreno 650에서 아직 확인하지 못했으니, 써 보고 알려 주세요.
- **화면 전체를 복사하는 기기의 검은 화면:** 앱 화면만 복사할 영역을 찾지 못한 기기에서는 화면 전체를 복사하는데, 이때 보간한 그림에 붙이던 표시를 뺐습니다. 퀄컴의 화면 드라이버가 이 표시를 보고 그림을 둥근 모서리 가림막으로 여길 수 있습니다. Retroid Pocket Nova에서 이 경로를 일부러 켜 그렇게 되는 것을 드라이버 기록으로 봤고, 고친 뒤에는 사라졌습니다. 위의 깜빡임과는 다른 문제입니다.
- **뺀 기능:** 더 나은 기능과 겹치는 셋을 지웠습니다. 켜 두었어도 따로 할 일은 없습니다.
  - **VRS로 그리기**, **움직임 탐색 줄이기:** GPU를 아끼는 기능이었지만 새 보간 방식이 더 가볍고 화질도 낫습니다(Duo에서 그림 한 장에 둘 다 켜면 3.58ms, 새 보간 방식은 3.03ms). HUD 보호와 함께 쓰던 기기에서는 GPU 부담이 조금 늘 수 있습니다. 그러면 새 보간 방식을 써 보세요.
  - **동작 표시**(왼쪽 위 흰 네모): 프레임 표시창이 보간 여부와 fps를 함께 보여 줍니다.

## 0.22.2 (2026-12-25)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **프레임 표시창의 간단 표기:** 앱의 **홈**에 **간단 표기**를 더했습니다. 켜면 표시창이 작아지고 화면의 fps와 보간 여부만 나옵니다. 숫자 앞의 점이 청록색이면 보간 중, 회색이면 보간하지 않는 중입니다. 기본은 꺼짐입니다.
- **프레임 표시창의 글자:** 시스템 글꼴 없이 앱이 직접 점으로 그립니다. Android 17의 Nothing A024에서 시스템 글꼴을 불러오다 보간이 멈춘다는 제보가 있었습니다. 내용과 자리는 그대로이고 글자 모양만 바뀝니다. Lenovo TB324ZC(Android 16)에서 확인했고, Nothing A024에서는 확인하지 못했습니다.
- **Nothing, Meizu, Honor, Tecno 폰(Android 14 이상):** 무선 디버깅 연결 뒤 연결 프로그램이 곧바로 꺼지던 것을 고쳤습니다. 화면 제어에 쓰는 시스템 라이브러리가 제조사 전용 파일을 찾지 못해 프로세스를 끝내던 문제로, 이제 시스템이 쓰는 파일 목록을 모두 함께 불러옵니다. 그래도 안 되는 기기에서는 먼저 따로 시험해 보고, 실패하면 주사율 조절 없이 다른 화면 복사 방식으로 보간합니다. Nothing A024 제보와 scrcpy의 Meizu·Honor·Tecno 제보를 바탕으로 했습니다. Lenovo TB324ZC에서 전처럼 연결되는 것을 봤고, 문제가 있던 폰에서는 확인하지 못했습니다.
- **144Hz, 165Hz 화면:** 60fps 이하 게임을 보간하는 동안 화면을 같은 해상도의 120Hz로 맞춥니다. 165Hz에서는 60fps 그림이 화면 주사 두 번과 세 번(12ms와 18ms)을 번갈아 차지해 고르게 보일 수 없었습니다. 보간이 끝나거나 게임이 75fps 넘게 3초 이어지면 원래대로 돌아갑니다. 발열 때문에 시스템이 주사율을 낮추면 그대로 따르고, 120Hz 이하를 고른 사용자와 120Hz 모드가 없는 화면에서는 바꾸지 않습니다. 시스템이나 제조사 기능이 화면 설정을 다시 바꾸면 1초 안에 다시 맞춥니다. 시스템이 화면을 스스로 60Hz로 내려 60fps 게임이 보간되지 않던 기기에서도 120Hz로 맞춥니다. Lenovo TB324ZC의 165Hz 화면에서 30fps 시험 무늬로 재어, 간격이 16.7ms로 고른 비율이 96%가 됐습니다(끄면 6~30ms로 들쭉날쭉). 대신 원본이 나오기까지의 지연이 33ms에서 45ms로 늘었습니다. 실제 게임에서는 확인하지 못했습니다. **홈**의 **60fps 이하 게임은 120Hz로**에서 끌 수 있습니다.
- **밀릴 때만 가벼운 처리:** GPU가 빠듯하면 게임 중에 저절로 가벼운 처리로 바꾸던 것을 **화질과 지연**의 개별 스위치로 나눴습니다. 바뀐 동안에는 새 보간 방식과 HUD 보호가 적용되지 않습니다. 이 둘 중 하나를 쓰고 있던 기기에서는 꺼진 채로, 나머지는 지금처럼 켜진 채로 시작합니다. 다른 옵션을 바꿔도 이 스위치는 바뀌지 않습니다.
- **30fps 게임을 120fps로(실험):** 47.9fps나 26.6fps처럼 기준 바로 옆의 속도로 도는 게임에서 1분에 수백 번 켜졌다 꺼지던 것을 고쳤습니다. Duo에서 시험 무늬로 재어, 47.9fps는 96fps로, 26.6fps는 119fps로 고르게 나오는 것을 봤습니다. 실제 게임에서는 확인하지 못했습니다.
- **30fps 게임을 120fps로(실험):** **간격 고르게**를 꺼 두면 켜도 아무 일도 하지 않던 것을 고쳤습니다. 이제 켜면 간격 고르게도 함께 켜지고, 간격 고르게를 끄면 이 기능도 꺼집니다.

## 0.22.1 (2026-12-24)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **앱에서 업데이트:** 안드로이드의 설치 창을 닫지 않고 벗어나면 10분 동안 업데이트 버튼을 다시 누를 수 없던 문제를 고쳤습니다. 이제 버튼이 **설치 창 다시 열기**로 바뀌고, 누르면 설치 창이 다시 뜹니다.

## 0.22 (2026-12-24)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **실험실:** 시험 중인 기능을 **화질**에서 따로 빼고 하나씩 켤 수 있게 했습니다. 함께 쓸 수 없는 것은 앱이 알아서 끄거나 켜고 무엇을 바꿨는지 알려 줍니다. **실험 기능 모두 끄기**로 한 번에 끌 수 있습니다. 업데이트해도 전에 고른 값 가운데 실제로 적용되던 것은 남습니다.
- **VRS로 그리기(실험, 기본 꺼짐):** **GPU 절약**을 **VRS로 그리기**와 **움직임 탐색 줄이기**로 나눴습니다. VRS는 이제 HUD 보호와도 함께 됩니다. 새 보간 방식에서는 재어 보니 이득이 없어 함께 켜지지 않습니다. GPU 절약을 켜 두었다면 둘 다 켜진 채로 옵니다.
- **적용되지 않는 옵션을 바꿀 때는 보간을 다시 시작하지 않습니다.** 진단 정보에는 켠 실험 기능과 실제로 적용되는지가 함께 적힙니다.
- **개발:** 옵션이 겹치는 규칙을 `Options.java` 한 곳에 모으고 모든 조합을 시험합니다. 쓰지 않는 시험용 스위치 셋을 지우고 나머지를 [docs/FLAGS.md](docs/FLAGS.md)에 적었습니다.
- **문서:** README에 피드백을 부탁하는 글을 넣고 [영어 README](README.en.md)를 더했습니다.
- **영어:** 앱과 PC 설치도구가 시스템 언어를 따릅니다. 한국어면 한국어로, 그 밖이면 영어로 나옵니다. 진단 정보, 설문지와 사용설명서는 아직 한국어입니다.
- **30fps 게임을 120fps로(실험, 기본 꺼짐):** 앱의 **실험실**에 있습니다. 30~45fps 게임에서 원본 두 장 사이에 그림을 두세 장 만들어 화면 주사마다 새 그림을 보여 줍니다. **새 보간 방식**을 켜야 적용되고, 원본이 화면 주사 한 번(120Hz에서 8ms)만큼 더 늦게 나옵니다. Duo에서 게임 그림을 움직여 잰 출력은 30 → 119fps, 40 → 119fps이고, GPU 사용률이 80%인 부하에서도 30 → 117fps였습니다. 앱을 설치해 30fps 영상을 재생했을 때도 119fps였습니다. 144Hz와 165Hz 화면의 박자는 계산과 흉내로만 확인했습니다. 실제 게임에서는 확인하지 못했습니다.
- **새 보간 방식:** 24fps와 40fps처럼 보간 그림이 한가운데 시각에 나오지 못하는 때에도, 그림의 내용을 실제로 나오는 시각에 맞춥니다.
- **해상도 줄여 처리(실험, 기본 꺼짐):** 화면보다 작은 크기로 보간하고 화면 장치가 늘려 보여 줍니다. 화면이 조금 부드러워지는 대신 GPU 부담이 크게 줄어듭니다.
- **갑자기 빠르게 움직이는 화면:** 탐색의 가장 거친 단계가 더 멀리 봅니다. 게임 그림을 통째로 옮겨 잰 값으로, 막 움직이기 시작한 순간에 따라가는 거리가 프레임당 약 80 → 200픽셀 이상(새 보간 방식은 260 → 500픽셀)입니다. 가까운 곳에서 잘 맞는 자리를 찾으면 멀리 보지 않습니다. GPU 시간은 늘지 않았습니다. 가벼운 처리에도 들어갑니다.
- **장면 전환:** 두 장면이 섞인 그림이 나오는 일을 줄였습니다. 새 보간 방식은 게임 영상의 전환 가운데 26%를 놓치고 있었는데 이제 약 10%입니다. 기존 방식은 약 5%입니다.
- **화면 시각을 알려 주지 않는 기기:** 출력 fps가 늘 0으로 나오던 것과, 30fps 게임에서 보간 그림이 너무 짧게 보이던 것을 고쳤습니다. 그런 기기를 흉내 내어 확인했습니다.
- **프레임 표시창:** 창 가장자리 바깥을 계산할 때 메모리의 엉뚱한 곳을 읽을 수 있던 것을 막았습니다. 자동 검사가 가끔 죽던 원인입니다. 기기에서 문제가 된 적은 없습니다.
- **등록:** 다른 앱이 잘못된 등록 요청을 잇달아 보내도 8초 안에 다시 확인합니다. 기기에서는 확인하지 못했습니다.
- **확인한 것:** Retroid Pocket Duo(Android 16)에서 같은 코드의 시험 빌드로 덮어 설치한 뒤 고른 값이 남는 것, 실험실의 스위치와 함께 꺼지는 것, 앱 다섯 화면의 영어, 30fps와 60fps 화면의 출력, VRS의 GPU 시간을 봤습니다.
- **확인하지 못한 것:** 실제 게임, 등록 화면과 알림의 영어, 샤오미 패드 6의 번쩍임. Retroid Pocket Nova에서는 이 버전을 돌리지 않았습니다.

## 0.21 (2026-12-23)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다. 0.20.1과 0.20.2 베타를 쓰고 있어도 똑같습니다. 두 베타의 기능과 아래 내용이 모두 들어 있습니다.

- **로그인 없이 의견을 보낼 수 있습니다.** 앱의 **앱 정보** → **로그인 없이 보내기**를 누르면 보낼 내용을 먼저 보여 주고, 진단 기록이 채워진 구글 설문지를 엽니다. 제출을 눌러야 들어가고, 답은 만든 사람만 봅니다. 서로 다른 두 대 이상에서 잘 되고 진단 기록에서도 확인된 기기는 README의 [사용자가 확인한 기기](README.md#사용자가-확인한-기기)에 적겠습니다.
- **새 보간 방식(실험, 기본 꺼짐):** 앱의 **화질**에 있습니다. 움직이는 물체의 윤곽을 더 잘 지키고, 시험 무늬에서 보간의 GPU 시간이 25~30% 줄었습니다. 같은 무늬가 반복되는 화면은 기존 방식이 낫습니다. (0.20.1 베타부터)
- **보간 그림을 패널 방향으로 미리 돌려 그리고, 프레임 표시창도 그 안에 그립니다.** 샤오미 패드 6에서 화면이 검게 번쩍인다는 제보가 있어 바꿨습니다. **그 기기에서 사라졌는지는 아직 모릅니다.** (0.20.1, 0.20.2 베타부터)
- **진단 정보에 마지막 보간의 기록이 들어갑니다.** 이어진 시간, 평균 fps, 멈춘 까닭, 화면 방향과 층의 상태입니다. (0.20.2 베타부터) 베타에서 틀리게 적히던 것 두 가지를 고쳤습니다. 쉬는 동안의 fps가 평균에 섞이던 것과, 기기를 켠 뒤 두 번째 보간부터 화면 장수가 0으로 적히던 것입니다.
- **연결이 끊겼을 때 까닭을 구분합니다.** 와이파이나 디버깅이 꺼져 있으면 무작정 다시 시도하지 않고 무엇을 켜야 하는지 알려 줍니다. 마지막 끊김과 마지막 재연결 실패를 따로 기록합니다. (#46)
- **화면 출력이 바뀌어도 이어 갑니다.** 출력 창이 낡으면 앱을 다시 시작하지 않고 창만 새로 만듭니다. 오래 켜 두었을 때 화면에 보이는 버퍼를 먼저 정리하던 문제도 고쳤습니다. (#43, #45)
- **HUD 보호:** 장면이 바뀌거나 같은 프레임이 겹쳐 들어온 뒤에 앞 장면의 자막 판단이 남지 않게 했습니다. (#43)
- **등록:** PC 없이 등록한 뒤, 앱이 켠 무선 디버깅은 앱이 다시 끕니다. 직접 켠 것은 그대로 둡니다. PC로 등록할 때 다른 앱이 보낸 잘못된 요청이 잇달아 와도 매번 처리하지 않게 했습니다. (#43)
- **개발:** 셰이더가 만든 그림을 정답이 있는 장면과 비교하는 검사가 GitHub에서 자동으로 돕니다. (#44)
- **확인한 것:** Retroid Pocket Duo(Android 16)에서 업데이트와 다시 연결, 60fps 영상의 보간(60 → 119fps), 돌려 그린 그림의 방향, 표시창 옮기기, 새 보간 방식과 GPU 절약, 저지연 모드, HUD 보호, 진단 기록과 의견 보내기 화면을 봤습니다. 설문지에 답이 들어오고 기록이 그대로 풀리는 것은 합치기 전의 시험 빌드로 확인했습니다. 시험 무늬의 출력은 이전과 같은 120fps이고 GPU 시간도 같았습니다. 화면 장치가 그림을 돌리지 않게 된 것도 확인했습니다.
- **확인하지 못한 것:** 실제 게임, 게임 중에 기기를 반대로 돌렸을 때, 샤오미 패드 6의 번쩍임, 와이파이가 꺼졌을 때의 안내. 이 버전은 Retroid Pocket Nova에서 돌리지 않았습니다(0.20.1 베타까지 확인).
- **알려진 문제:** 다른 앱이 잘못된 등록 요청을 잇달아 보내는 동안에는 PC 등록이 20초를 넘겨 실패할 수 있습니다. 그럴 때는 잠시 뒤 다시 등록하세요.

## 0.20.2 (베타, 2026-12-23)

시험판입니다. 내용은 모두 0.21에 들어 있습니다. PC에서만 확인하고 냈고, 기기에서 본 결과는 0.21에 적었습니다.

- **보간 그림을 패널 방향으로 미리 돌려 그립니다.** 휴대기기의 패널은 대개 세로로 달려 있어, 가로로 그린 그림은 화면 장치가 매번 돌려야 합니다. 화면이 크고 주사율이 높으면(샤오미 패드 6: 2880×1800, 144Hz) 이 부담이 검은 번쩍임의 원인일 수 있다고 보고 바꿨습니다. 시스템이 그리는 화면도 이렇게 미리 돌려서 나갑니다. 프레임 표시창과 GPU 절약(VRS)도 함께 맞췄습니다. PC 그래픽카드에서 네 방향으로 그려 되돌린 그림이 원래와 같은 것을 확인했습니다(차이 최대 1/255). **기기에서는 아직 돌려 보지 못했고, 번쩍임이 사라지는지도 모릅니다.**
- **진단 정보에 마지막 보간의 기록을 넣습니다.** 앱을 열면 보간이 끝나서, 지금까지는 게임 중의 fps와 GPU 시간이 진단 정보에 남지 않았습니다. 이제 이어진 시간, 평균 fps, 멈춘 까닭, 마지막 통계와 함께 화면 크기와 패널 방향, 회전, 화면 층을 GPU로 합쳤는지, 주사율이 바뀐 횟수가 들어갑니다. 게임과 앱의 이름은 넣지 않습니다. 화면 층은 보간을 시작하고 20초 뒤에 한 번만 읽습니다. **아직 기기에서 돌려 보지 못했습니다.**

## 0.20.1 (베타, 2026-12-23)

시험판입니다. 앱의 **업데이트 확인**에는 나오지 않습니다. 0.20 위에 덮어 설치할 수 있고 설정과 등록은 그대로 남습니다.

- **프레임 표시창을 보간 화면 안에 그립니다.** 지금까지는 표시창이 따로 떠 있는 층이어서 매초 화면 구성이 바뀌었습니다. 샤오미 패드 6에서 표시창을 켜면 화면이 검게 번쩍인다는 제보가 있어 바꿨습니다. 보간이 쉬는 동안에만 전처럼 따로 띄웁니다. Duo와 Nova에서 제대로 보이는 것을, Nova에서 옮기기와 쉬는 상태로의 전환을 확인했습니다. **샤오미 패드 6에서 번쩍임이 사라지는지는 확인하지 못했습니다.**
- **새 보간 방식(실험, 기본 꺼짐):** 앱의 **화질**에 더했습니다. 시험 무늬(60→120fps)에서 보간 한 번의 GPU 시간이 Duo에서 4.34 → 3.03ms, Nova에서 2.80 → 2.11ms로 줄었고, PC에서 게임 영상으로 비교한 화질도 나아졌습니다. 아주 가는 물체와 반복 무늬는 기존 방식이 나을 수 있습니다. 실제 게임에서는 아직 확인하지 못했습니다. 자세한 내용은 [docs/QUALITY_SEARCH.md](docs/QUALITY_SEARCH.md)에 있습니다.

## 0.20 (2026-12-22)

0.18 이상에서 앱의 **업데이트 확인**으로 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **GPU 절약(실험, 기본 꺼짐):** 앱의 **화질**에 더했습니다. 움직임 탐색을 줄이고, 고운 무늬가 없는 곳은 픽셀 몇 개를 한 번에 그려(VRS, 지원하는 기기만) 보간에 드는 GPU를 줄입니다. 끄면 이전과 같습니다. 가벼운 처리 중에는 적용되지 않고, HUD 보호를 함께 켜면 탐색 줄이기만 적용됩니다.
  - 시험 무늬(60→120fps)에서 잰 보간 한 번의 GPU 시간은 Retroid Pocket Duo에서 평균 4.32 → 3.52ms(-19%), Retroid Pocket Nova에서 2.79 → 2.36ms(-15%)입니다. 출력 fps는 같았습니다.
  - PC에서 게임 영상 173프레임으로 잰 PSNR 변화는 평균 +0.01dB이고, 영상에 따라 -0.23~+0.13dB입니다. 빠르게 움직이는 물체의 윤곽이 조금 거칠어질 수 있습니다.
  - **확인하지 못한 것:** 실제 게임에서의 효과와 느낌, Duo와 Nova가 아닌 기기. 자세한 내용은 [docs/GPU_SAVER.md](https://github.com/qoqoqi/android-frame-interpolation/blob/v0.23/docs/GPU_SAVER.md)에 있습니다.

## 0.19 (2026-12-22)

0.18.5.1에서 바로 업데이트할 수 있습니다. 설정과 등록은 그대로 남습니다.

- **앱 화면을 다시 만들었습니다.** 홈, 화질, 연결, 앱 정보로 나누고, 어느 화면에서든 지금 상태가 보입니다. 저지연 모드와 안정 우선 스위치는 **우선할 것**(자동, 저지연 모드, 안정 우선) 하나로 합쳤습니다. 게임 목록은 고른 것과 게임이 위에 옵니다.
- **기기만으로 등록하는 순서를 줄였습니다.** 필요한 네 가지(개발자 옵션, USB 디버깅, 와이파이, 알림)를 앱이 확인하고, 설정에 한 번 다녀오면 끝나게 했습니다. 이미 PC로 연결한 기기에서도 등록할 수 있습니다. 알림에 코드와 포트를 함께 넣을 수 있습니다.
- **등록이 7일 뒤에 지워지는 문제를 알려 줍니다.** 안드로이드가 처음 설정대로면 열쇠를 7일 뒤에 지웁니다. 앱이 남은 날을 보여 주고, 막는 설정(adb 승인 시간 제한 사용 중지)을 열어 줍니다.
- **끊긴 연결을 더 잘 되살립니다.** 응답 없이 멈춘 연결 프로그램을 새것으로 바꾸고, 연결이 계속 짧게 끝나도 포기하지 않고 간격을 늘려 다시 시도합니다. 스스로 돌아오지 못하면 알림으로 알리고, 빠른 설정 타일로 바로 연결할 수 있습니다. 연결 프로그램 안의 오류 하나로 전체가 끝나지 않게 했습니다.
- **설치 도구:** 설치 뒤 등록을 권하고, 설치 실패의 이유(USB 설치 차단, 저장 공간 등)와 응답 없는 기기를 구분해 알려 줍니다. 같은 기기가 USB와 와이파이로 두 번 나오지 않습니다. 최신인데도 새 설치 도구가 있다고 나오던 문제를 고쳤습니다.
- 확인한 것: Retroid Pocket Duo(Android 16)와 Nova(Android 13)에서 새 화면, 업데이트 뒤 연결, 연결 프로그램을 강제로 끝냈을 때 재연결(3초 이내), Nova에서 멈춘 연결 프로그램 교체(약 22초). Nova에서는 새 설치 도구로 설치와 등록, **화면이 하나인 기기에서 알림에 코드를 넣어 등록**, 세로 화면도 확인했습니다. 아래 두 가지까지 합친 빌드는 Duo의 시험 패턴에서 30→60fps가 평균 60.0fps, 60→120fps가 119.7fps였습니다. **확인하지 못한 것:** 7일 만료, 이 버전으로 하는 실제 게임, Galaxy S26 Ultra.
- **HUD 보호가 바뀌는 자막과 반투명 HUD도 다룹니다(실험, 기본 꺼짐).** 자막이 바뀌거나 나타나거나 사라지는 순간에 두 글자가 섞이지 않게 다음 원본의 글자를 그대로 보여 줍니다. PC에서 게임 영상 위에 그린 자막으로 잰 오차는 바뀔 때 18.7 → 6.0, 나타날 때 31.1 → 8.6, 사라질 때 19.9 → 11.0입니다. 반투명 HUD는 배경이 크게 바뀌어도 고정된 획으로 알아봅니다. 개선은 작습니다(반투명 미니맵 5.94 → 5.45). 나머지 화면의 오차는 영상에 따라 0~1.7% 늘었습니다. HUD 보호를 끄면 이전과 같습니다. Retroid Pocket Duo에서 GPU 시간이 약 0.2ms 늘었고 출력 fps는 같았습니다. 실제 게임에서 본 느낌은 아직 확인하지 않았습니다. 자세한 내용은 [docs/HUD_TEXT.md](https://github.com/qoqoqi/android-frame-interpolation/blob/v0.23/docs/HUD_TEXT.md)에 있습니다.
- **움직임을 못 찾은 곳의 밝기가 덜 튑니다.** 연기, 불빛, 어둡고 흐린 면처럼 보간을 포기하고 뒤 화면을 그대로 보여 주던 곳에서, 두 원본의 가운데 밝기 쪽으로 조금(최대 6/255) 옮깁니다. PC에서 같은 셰이더로 잰 PSNR은 27.53 → 27.89dB, 떨림은 3.35 → 3.24로 줄었고 빠른 물체의 또렷함은 같습니다. 대신 겹쳐 보임 지표는 8.32 → 9.00으로 조금 늘었습니다. Retroid Pocket Duo에서 GPU 시간과 출력 fps는 측정 편차 안에서 같았습니다. 실제 게임에서 본 느낌은 아직 확인하지 않았습니다. 자세한 내용은 [docs/FALLBACK_RULE.md](https://github.com/qoqoqi/android-frame-interpolation/blob/v0.23/docs/FALLBACK_RULE.md)에 있습니다.

## 0.18.5.1 (2026-12-22)

릴리스 이름은 0.18.5a입니다. 앱의 업데이트 확인이 숫자만 읽어서 번호는 0.18.5.1로 했습니다.

- **연결이 끊겼을 때 자동으로 다시 연결하지 않을 수 있던 문제를 고쳤습니다.** 보간 프로그램이 끝나는 순간에 앱이 말을 걸고 있었으면, 앱이 끊긴 것을 먼저 알아채고 연결을 잊어버려 다시 연결하는 단계를 건너뛰었습니다. Retroid Pocket Nova에서 0.18.5로 재현했고, 고친 앱은 같은 상황과 adb 재시작에서 몇 초 안에 다시 연결됩니다.
- 자동 연결을 등록하지 않은 상태에서 연결이 끊기면, 앱이 끊겼다는 사실과 등록하면 스스로 다시 연결한다는 것을 알려 줍니다.
- 설치 도구와 사용설명서의 "기기를 끌 때까지 쓸 수 있습니다"를 고쳤습니다. 등록하지 않은 연결은 도중에도 끊길 수 있습니다(Galaxy S26 Ultra 제보, 끊기는 원인은 아직 모름).

## 0.18.5 (2026-12-22)

0.18.1 이후의 변경(#32, #34, #36)을 정식으로 낸 번호입니다. 0.18.2~0.18.4는 없습니다.

- **PC 없이 등록:** 무선 디버깅의 "페어링 코드로 기기 페어링"으로 기기만으로 등록합니다. 릴리스의 APK를 기기에서 받아 설치하고, 앱의 **PC 없이 등록**에서 **알림으로 코드 입력**을 눌러 알림에 코드를 넣으면 설정 변경 권한을 받고 보간 프로그램을 띄웁니다. 그 뒤는 지금의 자동 연결과 같습니다. 와이파이가 필요하고, 페어링 창을 연 채로 코드를 넣어야 합니다.
  - 페어링 화면은 내보내지 않고, 코드는 앱의 알림과 그 화면의 입력 칸에서만 받습니다. 시스템의 페어링 창은 코드를 넣을 때까지 떠 있어야 해서, 화면이 하나인 기기에서도 넣을 수 있게 알림 입력을 두었습니다(Android 13 이상은 알림 권한을 묻습니다). 등록이 끝나면 **무선 디버깅 끄기**로 바로 끌 수 있습니다.
  - 앱이 adb로 보내는 셸 명령을 정해 둔 다섯 가지로 묶었습니다(`Adb.Cmd`).
  - 페어링 프로토콜은 `tools/pair_interop/run.sh`로 실제 `adb pair`와 BoringSSL 상대로 확인했습니다. 실기기는 Retroid Pocket Duo(Android 16)에서 알림 입력으로 등록, 틀린 코드, 재부팅 뒤 자동 연결을 확인했습니다. **화면이 하나인 기기에서는 아직 확인하지 못했습니다.**
- **등록 해제와 신뢰 지우기를 나눴습니다.** 등록을 해제해도 앱의 adb 열쇠를 남겨, 다시 등록할 때 무선 디버깅의 "페어링된 기기"에 항목이 더 쌓이지 않습니다. 열쇠까지 지우려면 해제한 뒤 **신뢰 지우기**를 누르세요. 시스템 목록에 남은 fg-control 항목은 앱이 지울 수 없어 직접 지워야 합니다.
- **HUD 보호(실험, 기본 꺼짐, #34):** 고급 → 화질과 지연 설정에 더했습니다. 화면에 고정된 글자와 HUD의 획을 여러 프레임에 걸쳐 확인해, 보간 프레임에서 찢어지거나 두 겹으로 보이는 것을 줄입니다. 가벼운 처리 중에는 적용되지 않습니다. 끄면 이전과 같은 셰이더를 씁니다.
  - 합성 장면 시험에서 HUD 윤곽 오차가 30→60fps 약 13%, 15→30fps 약 8% 줄었습니다.
  - Retroid Pocket Duo의 시험 패턴에서 GPU 시간이 약 0.23ms 늘었고 출력 fps는 같았습니다(30→60, 60→120). 부하를 걸어 가벼운 처리로 바뀌었다가 돌아오는 것도 확인했습니다. **실제 게임에서의 효과와 깜빡임은 아직 확인하지 못했습니다.**
- 120Hz에서 60fps 입력의 표시 대기 시간을 줄이는 선택형 저지연 모드를 추가했습니다(#32). 기본값은 꺼짐이며 진단에 저지연 설정과 FIFO 표시 간격 통계를 추가했습니다.
- 사용설명서와 README를 지금 화면에 맞춰 고쳤습니다. 설정 그림을 새로 찍고 HUD 보호, 저지연 모드, 제스처 바 숨기기, PC 없이 등록 설명을 더했습니다.
- 실기기 확인: Retroid Pocket Duo(Android 16)에서 덮어 설치 뒤 등록 유지와 자동 연결, 시험 영상의 60→약 119fps와 30→60fps 보간을 확인했습니다.
- **확인하지 못한 것:** Retroid Pocket Nova, Lenovo 태블릿, Odin3

## 0.18.1 (2026-12-20)

- AYN Odin3에서 게임을 마치고 홈으로 오면 배경화면만 가끔 검게 나오던 문제를 고쳤습니다(#30). 제스처 바를 숨기려고 넘겨받은 화면 영역을 보간이 끝날 때 돌려주면, 창 관리자가 배경화면을 포함한 모든 창 묶음을 새 레이어로 옮깁니다. 이 일이 앱 전환과 겹치면 배경화면이 지워진 레이어에 붙은 채 남았습니다.
  - 보간을 신호로 바로 끝내지 않고 입력을 닫아 알립니다. 보간은 화면과 제스처 바를 곧바로 되돌리고, 1.5초 뒤 전환이 끝났을 때 영역을 돌려준 다음 끝납니다. 4초 안에 끝나지 않으면 예전처럼 강제로 끝냅니다.
  - 고급 설정에 **제스처 바 숨기기**를 더했습니다(기본 켜짐). 끄면 화면 영역을 넘겨받지 않습니다. 제보자는 이것을 건너뛴 시험에서 증상이 사라지는 것을 확인했습니다.
  - 실기기 확인: Duo(Android 16)에서 게임 → 홈 5회, 매번 약 2초 뒤 정상 종료되고 배경화면이 새 레이어에 다시 붙었습니다. 끄기/켜기도 확인했습니다. Nova(Android 13)에서 화면 끄기로 정상 종료를 확인했습니다. **Odin3에서는 아직 확인하지 못했습니다.**

## 0.18 (2026-12-20)

0.17 이후의 코드 리뷰 반영(#26)을 정식으로 낸 번호입니다. 등록 방식이 바뀌었으니 **설치 도구도 함께 받은 새 것을 쓰세요.**

- 자동 연결 등록 인가를 일회용 토큰 파일로 바꿨습니다. 설치 도구가 adb 셸로 앱 전용 폴더에 토큰을 쓰고, 앱은 그 파일(2분, 1회 사용)이 있을 때만 등록합니다. 그 폴더에는 다른 앱이 쓸 수 없으므로 기기의 다른 앱이 등록 요청을 흉내 낼 수 없습니다. 앱이 토큰을 거절하면 설치 도구가 그 이유를 보여 줍니다. **구버전 설치 도구로는 이 버전 앱을 등록할 수 없으니 함께 받은 새 설치 도구를 쓰세요.** 이미 등록해 둔 기기는 영향이 없습니다.
- 등록 해제 뒤 권한 회수를 앱을 열 때도 점검합니다. 등록이 살아 있으면 회수하지 않으므로 자동 재연결에는 영향이 없습니다.

- 배포 `zip`에 `LICENSE`와 `THIRD_PARTY.md`를 함께 담습니다.
- 문서의 업데이트 확인 설명을 현행 동작(버튼을 누를 때만 확인)에 맞췄습니다.
- CI가 리눅스 APK 빌드와 셰이더 검증까지 돌립니다. 시험에 업데이트 버전 비교, 버전 문자열 일치 검사, 새니타이저 실행을 더했습니다.
- 빌드 산출물 폴더의 이전 파일이 다음 빌드에 섞이지 않게 청소하고, APK zip 시각을 고정했습니다(`SOURCE_DATE_EPOCH` 지원).
- 서명 열쇠와 비밀번호 파일 중 한쪽만 있으면 덮어쓰지 않고 멈춥니다. 비밀번호 파일은 소유자만 읽을 수 있게 만듭니다.
- 보안 문제 제보 경로(`SECURITY.md`)를 추가했습니다.
- 실기기 확인:
  - Retroid Pocket Duo(0.17에서 업데이트): 기존 등록 유지, 자동 연결, 토큰 거절(없음·형식 오류·오래됨). Skull 60→120에서 출력 약 120fps, 앞 프레임보다 늦게 보인 프레임 5초당 1~3개(0.17과 같은 수준).
  - Retroid Pocket Duo: 앱에서 등록을 해제한 뒤 새 설치 도구로 처음부터 다시 등록. 해제 때 시스템 설정 권한이 회수되고, 재등록 뒤 다시 허용되며 브로커가 새로 뜨는 것까지 확인.
  - Retroid Pocket Nova: 같은 코드의 빌드로 토큰 등록과 자동 연결, 30→60 보간 확인.
- **0.18은 zip을 새로 받아 새 설치 도구로 설치하세요.** 예전 설치 도구로는 등록할 수 없습니다.
- **확인하지 못한 것:** Lenovo 태블릿, Odin3

## 0.17 (2026-12-20)

0.16 이후의 변경을 모은 정식 빌드입니다. 0.16.1 테스터 빌드의 내용에 캡처 버퍼 수정(#24)을 더했습니다.

- **오래 켜 두면 메모리가 차오르던 문제(#24):** 게임이 화면 버퍼를 계속 새로 만들면, 이미 쓰지 않는 버퍼까지 앱이 붙잡고 있어서 메모리가 늘었습니다. Odin3에서 젠레스 존 제로를 하다 메모리가 90%를 넘었다는 제보로 찾았습니다. 이제 최근에 쓴 버퍼 12개만 남기고, 24개가 되면 나머지를 놓아줍니다. Nova에서 2분 동안 116번 비우고 다시 가져오는 시험을 했고, 앱은 계속 돌았습니다. 제보된 기기와 게임에서는 확인하지 못했습니다.
- **간격이 벌어진 입력의 자동 페이싱(#18):** 30fps처럼 원본 사이가 넓을 때, 자동 페이싱이 1주사짜리 여유를 무리하게 시험하지 않게 했습니다.
- **60→120 자동 페이싱(#19, #20):** 60fps 입력이 안정되면 실제로 남는 예약 여유를 보고 표시를 앞당겨 지연을 줄입니다. 이 판정이 1.5주사 근처에서 왔다 갔다 하던 것도 막았습니다. Retroid Pocket Duo의 Skull(60→120)에서 원본 지연 평균이 약 35~36ms에서 31~32ms로, 건너뛴 보간이 0.65%에서 0.36%로 줄었습니다.
- **자막 교체 시 글자 겹침 완화(#22):** 화면 하단 가운데 자막이 다음 문장으로 통째로 바뀔 때, 보간 프레임에 두 문장이 겹쳐 보이던 것을 줄였습니다. GPU 시간은 약 0.1ms 늘었습니다.
- README와 사용설명서에 무선 디버깅 허용 안내를 넣었습니다(#21).
- **확인하지 못한 것:**
  - 실제 게임에서의 자막 보호 체감
  - 60Hz 화면
  - Lenovo 태블릿
  - Odin3

## 0.16 (2026-12-19)

0.15.1 이후의 변경을 모은 정식 빌드입니다. 0.15.2~0.15.4 테스터 빌드와 같은 코드입니다.

- **자막·HUD 겹침 완화(고정 획 가드):** 같은 자리에 가만히 있는 글자·HUD 획이 움직임 오판으로 이중으로 보이던 것을 줄였습니다. 화면 가장자리에서 유효한 쪽을 덮어쓰던 것과 움직이는 선을 고정 윤곽으로 잘못 보던 것도 고쳤습니다(#12). Retroid Pocket Duo의 합성 장면 시험에서 고정 자막 점수가 82.0 → 92.5, 놓침이 21% → 5%로 좋아졌습니다. 일부 장면(가장자리, 움직이는 가는 선)은 점수가 조금 낮아졌습니다(최대 약 1.6점). 실제 영상 8구간 두 세트는 그대로입니다. GPU 합성 시간은 보통 화질 약 +0.25ms, 경량 화질 약 +0.4ms입니다.
- **30fps 입력의 교대 지연 보정(#13):** 화면 콜백이 5칸과 3칸처럼 번갈아 늦을 때 표시 간격이 어긋나던 것을 줄였습니다. Duo(120Hz) 합성 장면 시험에서 이 패턴의 간격 이탈률이 약 50%에서 5~9%로 내려갔습니다. 일반 30fps와 60fps 입력은 원본과 구분되지 않았습니다.
- 실기 측정 도구에 `jitter30` 장면과 60fps 간격 이탈률을 추가했습니다.
- 로드맵에서 발열 대응과 부하에 따른 자동 화질 전환을 뺐습니다. 앱의 "발열 중 120Hz 유지" 옵션은 그대로입니다.
- 그대로인 것: 글자가 통째로 바뀌는 자막(문장 교체), 가려짐 뒤의 영역, 3칸 표시로 생기는 약 24.9ms 간격.
- **확인하지 못한 것:** 실제 게임에서의 체감, 60Hz 화면, Nova와 Lenovo 태블릿. Retroid Pocket Duo의 설치와 합성 화면 시험만 했습니다.

## 0.15.4 테스터 빌드 (2026-12-19, 프리릴리즈)

**시험용 빌드입니다.** 0.15.3 테스터 빌드에 공개 `main`의 변경(#13)을 더한 것이고, 정식 릴리스가 아니라서 앱의 업데이트 확인에는 나타나지 않습니다.

- 0.15.3 테스터의 내용(고정 획 가드와 #12 수정)은 그대로입니다.
- 30fps 입력의 화면 콜백이 5칸과 3칸처럼 번갈아 늦을 때 표시 간격이 어긋나던 것을 줄였습니다(#13). Retroid Pocket Duo(120Hz) 합성 장면 시험에서 이 패턴의 간격 이탈률이 약 50%에서 5~9%로 내려갔습니다. 일반 30fps와 60fps 입력은 원본과 구분되지 않았습니다.
- 실기 측정 도구에 `jitter30` 장면과 60fps 간격 이탈률을 추가했습니다(#13).
- 로드맵에서 발열 대응과 0.16을 뺐습니다(#15, #16). 앱의 "발열 중 120Hz 유지" 옵션은 그대로입니다.
- 확인하지 못한 것: 실제 게임에서의 체감, 60Hz 화면, Nova와 Lenovo 태블릿. 0.15.3 테스터 항목에 적은 드물게 긴 표시 간격(25~41ms)은 원인을 확인하지 못했고, 이후 측정에서 같은 간격이 가드와 무관한 코드에서도 나와 가드 때문이라고 단정하지 않습니다.

## 0.15.3 테스터 빌드 (2026-12-19, 프리릴리즈)

**시험용 빌드입니다.** 0.15.2 테스터 빌드의 수정판이고, 정식 릴리스가 아니라서 앱의 업데이트 확인에는 나타나지 않습니다.

- 0.15.2 테스터의 고정 획 가드(자막·HUD 겹침 완화)가 화면 가장자리에서 유효한 쪽을 고른 결과를 덮어써 가장자리 화소가 사라질 수 있던 것과, 한쪽 프레임에서만 가까운 움직이는 선을 고정 윤곽으로 잘못 보던 것을 고쳤습니다(PR #12). 한쪽이라도 워핑이 화면 밖이면 가드를 건너뛰고, 두 프레임의 같은 자리에서 같은 방향으로 나타나는 윤곽만 인정합니다. 경량 화질은 이웃 읽기를 6번으로 줄였습니다.
- 합성 장면 시험(Retroid Pocket Duo, 보통 화질): 고정 자막 점수 90.9 → 92.5(놓침 7.1% → 5.0%). 움직이는 가는 선은 0.6~1.6점 낮아졌는데, 이전 가드가 가는 선을 잘못 덮어서 얻던 점수가 사라진 것입니다. 실제 영상 8구간 두 세트는 기본과 같습니다.
- 비용: GPU 합성 시간이 0.15.1 대비 보통 화질에서 약 +0.25ms, 경량 화질에서 약 +0.4ms입니다(0.15.2 테스터와 비교하면 경량은 늘지 않고 보통은 약 +0.27ms 차이가 오차 범위 안에서 보입니다).
- 합성 화면 시험(60·65fps 입력)에서 120fps는 유지됐습니다. 다만 60fps 입력 16회 중 3회에서 12초 동안 가장 긴 간격이 25~41ms로 한 번 튀었습니다(0.15.2 테스터 11회에서는 없었음). 표본이 적어 원인은 확인하지 못했습니다.
- 그대로인 것: 글자가 통째로 바뀌는 자막(문장 교체), 가려짐 뒤의 영역.
- 실제 게임에서의 체감은 확인하지 못했습니다. Duo에서만 시험했고 Nova와 Lenovo 태블릿은 시험하지 못했습니다.

## 0.15.2 테스터 빌드 (2026-12-19, 프리릴리즈)

**시험용 빌드입니다.** 정식 릴리스가 아니라서 앱의 업데이트 확인에는 나타나지 않습니다. 직접 받아 설치하고 써 보실 분만 받으세요.

- 자막과 HUD 글자가 겹쳐 두 겹으로 보이던 것을 줄였습니다. 두 실제 프레임에서 같은 자리인데 보간에 쓰는 두 읽기값이 서로 어긋나고, 가까이에 선명한 윤곽이 있는 화소에서는 보간값 대신 원본 두 프레임의 평균을 씁니다.
- 합성 장면 시험(Retroid Pocket Duo): 느리게 움직이는 배경 위 작은 고정 자막 점수 82.0 → 91.0(놓침 21% → 7%), HUD 94.8/92.3 → 96.8/94.1. 나빠진 장면은 없습니다(가장자리 장면 경량 방식 -0.7점뿐).
- 실제 영상 8구간 두 세트에서는 번짐·사라짐 지표가 기본과 같습니다(0.01 이내).
- 비용: GPU 합성 시간이 보통 화질에서 +0.24ms, 경량 화질에서 +0.44ms 늘었습니다. 120Hz 유지는 합성 화면 시험(60·65fps 입력)에서 확인했습니다.
- 그대로인 것: 글자가 통째로 바뀌는 자막(문장 교체), 가는 물체, 가려짐 뒤의 영역.
- 실제 게임에서의 체감은 확인하지 못했습니다. Duo에서만 시험했고 Nova와 Lenovo 태블릿은 시험하지 못했습니다.

## 0.15.1 (2026-12-19)

- 120Hz 화면에서 게임이 대략 65~110fps로 들어올 때 화면이 가끔 한 칸씩 늦게 나오던 것을 줄였습니다(PR #9). 입력 간격이 한 칸과 두 칸으로 섞이면 보간 프레임을 넣을 자리가 사라지던 것이 원인이었습니다. 듀오에서 65fps 영상으로 두 칸 걸리는 간격이 7.4%에서 1.6%, 70fps는 8.2%에서 3.1%로 줄었습니다. 30fps, 60fps와 불규칙한 입력은 달라지지 않습니다. 90fps 이상에서는 실제 프레임이 평균 3~4ms 늦게 나올 수 있습니다.

## 0.15.0 (2026-12-19)

- 화면 가장자리: 한쪽 프레임에 그림이 없는 곳은 다른 쪽 프레임을 쓴다(가장자리 번짐 완화). 장면 전환 때는 합성 읽기를 생략한다. 가장자리 장면 점수 +0.8~+1.5.
- 밝은 장면으로 바뀔 때 두 장면이 반쯤 섞여 보이던 것을 줄였습니다(장면 전환 판정 임계값을 낮춤). 실제 영상 구간 품질은 그대로입니다.
- 새 버전 확인을 자동으로 하지 않습니다. 설정의 "새 버전 확인" 스위치와 기기 알림은 없어지고, **업데이트** 카드의 **업데이트 확인**을 누를 때만 GitHub에서 최신 버전 번호를 확인합니다.
- 앱 첫 화면을 정리했습니다. 자주 쓰는 설정만 남기고 화질·지연 설정은 **고급**에, 권한 설명은 접는 항목에 넣었습니다.
- 30fps 같은 낮은 프레임률에서 화면이 길고 짧게 번갈아 끊기던 것을 줄였습니다. 캡처가 한 번 늦으면 보간 프레임이 가운데에서 밀려 몇 프레임 동안 간격이 3,1,3,1로 나오던 문제입니다. 듀오 30fps 영상에서 가운데 배치 87% → 97%.

## 0.14 (0.15.0에 포함)

- 게임이 멈췄다 돌아올 때(메뉴를 오래 열어 둔 뒤) 배운 지연 값이 검증을 거쳐 유지되도록 했습니다.
- 선택한 게임끼리 직접 바꿀 때 이전 보간 프로세스를 끝내고 새로 시작합니다(듀오에서 melonDS↔스컬 전환을 시험: 동시에 둘이 뜬 적 없음, 새 프로세스는 약 1초 안에 시작).
- **지금 업데이트**의 설치 승인 대기를 보호합니다.

## 0.13 (0.15.0에 포함)
- 아주 빠르게 움직이는 물체가 반투명하게 둘로 보이던 것을 줄였습니다. 움직임을 찾지 못한 곳은 앞뒤 화면을 섞는 대신 뒤 화면을 그대로 보여 줍니다. 그 자리는 살짝 끊겨 보일 수 있습니다.

## 0.12 (2026-12-18)
- 일부 기기(예: Retroid Pocket Duo)는 게임 프레임까지 통째로 한 번 늦게 보여 줍니다. 이때 앱이 "프레임이 늦다"고 잘못 판단해 지연 여유를 크게 잡던 것을 고쳤습니다. 늦은 정도가 이전 프레임보다 더 커질 때만 실패로 세어, Duo(스컬)에서 화면까지의 지연이 약 37ms에서 약 30ms로 줄었습니다. 설정 `FG_ABSLATE=1`로 예전 판정을 쓸 수 있습니다.
- 화면 주사율이 바뀌면 프레임 박자 기록을 새로 시작하고, 화면 버퍼를 한꺼번에 너무 많이 잡지 않게 했습니다.
- 앱을 다시 시작하거나 게임을 바꿀 때 이전 보간 프로세스가 완전히 끝난 뒤에 새로 시작합니다. 120Hz로 묶인 기기에서 주사율을 되돌리지 못하면 30초 동안 다시 시도합니다. 멈춘 업데이트 확인은 취소됩니다.
- **지금 업데이트**를 눌렀을 때 설치 창 대신 "알 수 없는 앱 설치" 설정 화면이 나올 수 있던 문제를 고쳤습니다.

## 0.11 (2026-12-18)
- 새 버전이 나오면 앱 첫 화면에서 알려 줍니다. 원하면 기기 알림으로도 받을 수 있습니다. 하루에 한 번 GitHub에서 버전 번호만 확인하며, 설정에서 끌 수 있습니다.
- **지금 업데이트**를 누르면 PC 없이 기기에서 업데이트할 수 있습니다.
- 설치 도구도 더 새로운 버전이 있으면 알려 줍니다.

## 0.10 (2026-12-18)
- 장면이 바뀌는 순간 두 장면이 섞여 보이던 것을 줄였습니다. 어둡고 흐린 화면에서는 아직 섞일 수 있습니다.
- 겹쳐 보이는 부분이 조금 줄었습니다. 얇고 빠른 물체의 겹침은 그대로입니다.
- 무선 디버깅 연결: 시스템 알림으로 포트를 못 찾으면 앱이 직접 찾고, 안 될 때 이유를 더 자세히 알려 줍니다.
- 앱 맨 아래에서 진단 정보를 복사하거나 GitHub 이슈로 열 수 있습니다. 설치 도구에는 "기록 복사"가 생겼습니다. 무엇이 들어가는지는 [README](README.md#기록에-들어가는-것)에 있습니다.
- "다시 등록"을 눌러도 기기에 허용 창이 뜨지 않고 실패하던 문제를 고쳤습니다.
- 자동 연결이 멈춘 뒤 "지금 연결"이나 "다시 등록"을 누르면 다시 시도합니다.

## 0.9 (2026-12-17)
- CPU를 덜 씁니다. 바로 전 시험판과 번갈아 쟀을 때 Nova 30→60에서 41%, Duo 60→120에서 15% 줄었습니다.
- 2560×1600 같은 큰 화면에서 GPU를 덜 씁니다.
- GPU가 바빠 프레임이 밀리면 스스로 잠시 가볍게 처리하고, 여유가 생기면 되돌립니다.
- 유튜브 30fps 영상을 60fps로 더 고르게 보여 줍니다.
- 일부 게임에서 시스템이 화면을 60Hz로 묶어 보간이 쉬던 문제를 고쳤습니다.
- 레노버 태블릿(Android 16)에서 프레임 표시창이 나오지 않던 문제를 고쳤습니다.

## 0.8 (2026-12-16)
- GPU 사용률이 0.6의 절반쯤으로 줄었습니다(Duo, 같은 시험 영상).
- 새 설정 "간격 고르게": 게임 프레임이 들쭉날쭉 들어와도 일정한 박자로 보여 줍니다.
- 이미 부드러운 화면에서는 보간이 쉽니다.
- 프레임 표시창을 켜면 GPU 부담이 더 늘던 문제를 고쳤습니다.

## 0.6 (2026-12-16)
- 화면 크기를 가리지 않고 동작합니다.
- 드물게 보간이 끊기던 문제를 고쳤습니다.

## 0.5 (2026-12-16)
- 첫 공개. 자동 연결 등록을 선택 사항으로 바꿨습니다.
