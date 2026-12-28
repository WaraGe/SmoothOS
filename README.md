# SmoothOS

**한국어** | [English](README.en.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="docs/icon.png" width="160" alt="SmoothOS icon">

안드로이드 화면의 프레임 사이에 새 프레임을 넣어 주는 앱 **SmoothOS**입니다. 오픈소스 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25(엔진 3, SmoothEngine 3)** 를 바탕으로, OPPO Pad Mini **OPD2515 (ColorOS 17.0.1.201 CN01)** 의 **TouchIdle(OTI)** 정책 때문에 마지막 터치 후 2.5~3.5초가 지나면 SW 그리기만 60Hz로 떨어지는 문제를 **비루팅(순정)과 임시 루팅(su) 두 모드**에서 최대한 해결하도록 고친 수정판입니다.

- 앱 이름: **SmoothOS** · 패키지: **`dev.warage.smoothos`** · 저장소: [WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS)
- 지금 버전은 **0.2.0** (versionCode 20)이고, 내장 엔진은 **SmoothEngine 3**(상류 2026-12-28 엔진 3 소스)입니다.
- [**내려받기**](https://github.com/WaraGe/SmoothOS/releases/latest) (`SmoothOS-0.2.0.apk` + `.sha256`) · [변경 내역](CHANGELOG.md) · [ColorOS 17 기술 메모](docs/COLOROS.md)

> [!IMPORTANT]
> **실기기 검증 전입니다.** OPD2515 순정과 임시 루팅 어느 쪽에서도 아직 실기기로 확인하지 않았고, 코드·단위 테스트(JVM)만 통과했습니다. TouchIdle 해제·120Hz 투표·주사율 설정·자동 재투표·게임 어시스턴트 우회는 모두 기기에서 결과를 직접 확인해야 합니다. 앱 안에도 같은 한계를 표시합니다.

---

## 듀얼 모드: 비루팅(순정) + 임시 루팅(su)

| | 비루팅(순정) — 기본 보간 + 주사율 방어 | 임시 루팅(su) — TouchIdle 완전 해제 |
|---|---|---|
| 보간(원본 v0.25 엔진 3 기반 SmoothEngine 3) | ✅ | ✅ |
| 120Hz 투표 (`service call oplusscreenmode 4 i32 1 i32 3`) | ✅ 보간 도우미(adb 셸 권한)로 실행 | ✅ |
| 앱별 주사율 지정 (`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`, 비루팅) | ✅ 보간 도우미로 실행, 재부팅 시 초기화 | ✅ |
| 실제 활성 모드 검증 (`cmd display get-active-mode 0`) | ✅ | ✅ |
| 보간 중 60Hz 드롭 시 자동 재투표 | ✅ (쿨다운·배터리 15%·10분 8회 제한) | ✅ |
| `force_pad_floor_fps` · `peak_refresh_rate` · `min_refresh_rate` · `user_refresh_rate` · `oplus_customize_screen_refresh_rate` 읽기/적용/복원 | ✅ | ✅ |
| 게임 어시스턴트 화이트리스트 안내·바로가기 | ✅ (미검증 제보) | ✅ |
| TouchIdle(`oplus_vrr_config.json`) 끄기 | ❌ 읽기 전용 파티션, 부팅 때 1회 읽음 | ✅ 사본 bind-mount + 소프트 리부팅 |
| 원탭 복원 | — | ✅ `umount` + 소프트 리부팅 |

### 1. 임시 루팅(su) — TouchIdle 해제

1. `/my_product/etc/oplus_vrr_config.json` **원본은 절대 덮어쓰지 않습니다.**
2. 먼저 원본 JSON을 검사해 **`touch_idle`, `hw_enable`, `sw_enable`, `touch_frame_change`** 네 키가 모두 있고 true/false인지 확인합니다. 하나라도 없거나 타입이 다르면 **아무것도 바꾸지 않고 중단**하고 없는 키를 알려 줍니다(하드코딩 가정 금지).
3. 통과하면 사본에서 그 네 값을 모두 `false`로 바꿉니다(다른 바이트는 그대로 유지).
4. `nsenter -t 1 -m mount --bind` 로 PID 1 마운트 네임스페이스에 사본을 연결합니다. 원본 사본은 `/data/local/tmp/smoothos/oplus_vrr_config.original.json`에 보관합니다.
5. 되읽어 네 키가 모두 `false`인지 확인한 뒤 `setprop ctl.restart zygote`(소프트 리부팅)를 보냅니다.
6. **원탭 복원**은 `nsenter -t 1 -m umount` 후 소프트 리부팅합니다. **완전 재부팅(콜드 리부팅)** 하면 마운트가 자동으로 풀려 순정으로 돌아옵니다.

전제: Shark-en 등 임시 루팅 + KernelSU에서 SmoothOS 허용. 루트가 없으면 버튼이 비활성화되고, 앱은 “비루팅(순정) — 기본 보간 + 주사율 방어” 모드로 동작합니다.

### 2. 비루팅(순정) — 기본 보간 + 주사율 방어

- **정직한 한계:** TouchIdle JSON은 읽기 전용 파티션에 있고 `system_server`가 부팅 때 한 번만 읽으므로 루팅 없이 수정·마운트할 수 없습니다. 비루팅에서는 완전히 끌 수 없고, 아래 기능으로 최대한 버팁니다.
- **120Hz 투표:** `service call oplusscreenmode 4 i32 1 i32 3` (해제 `i32 0 i32 3`). 보간 도우미(adb 셸 uid 2000)가 연결되어 있으면 루트 없이 실행합니다.
- **앱별 주사율 지정 (비루팅, v0.0.2):** `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>` (rateId `1`=90Hz, `2`=60Hz, `3`=120Hz, `4`=144Hz, `7`=165Hz, `0`=해제). 120Hz 페이지의 **앱별 주사율 지정 (비루팅)** 접기에서 보간 대상 앱(고른 게임) 또는 직접 입력한 패키지에 적용·일괄 해제합니다. 패키지명은 엄격한 allowlist(`^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`, 최대 128자)로 검사하고 `ProcessBuilder` argv 배열로 실행합니다. 시스템 메모리 상태라 재부팅 시 초기화됩니다.
- **실제 활성 모드 검증 (v0.0.2):** `cmd display get-active-mode 0` 결과를 파싱해 `120.00 Hz (Mode ID 1)`처럼 표시합니다. 120Hz 투표·앱별 지정·설정 적용 직후 자동으로 다시 읽으며, 투표 결과와 실제 활성 주사율을 분리해 보여 줍니다(`120Hz 투표 보냄 ≠ 실제 120Hz 적용됨`). `service call` 반환값(1/0)으로 시스템이 요청을 받아들였는지도 표시합니다.
- **빠른 설정 타일 (v0.0.3):** 앱의 `SmoothOsTileService`를 빠른 설정에 추가하면 알림창에서 1탭으로 120Hz 투표를 켜고 끕니다. 라벨은 `SmoothOS 120Hz 투표됨` / `SmoothOS 기본` / `SmoothOS 브로커 필요`이고 보조 문구로 `투표 ≠ 실제 120Hz 고정`을 항상 표시합니다. 브로커(보간 도우미)나 임시 루팅이 없으면 크래시 없이 앱을 열어 안내합니다.
- **지원 주사율 자동 감지 (v0.0.3):** `Display.getSupportedModes()`에서 지원 주사율(`60 / 90 / 120 Hz` 등)을 읽어 120Hz 페이지와 앱별 지정 칩에 반영합니다. OPD2515(최대 120Hz)에서는 `120Hz / 90Hz / 기본(해제)`만 활성이고 `165Hz / 144Hz (미지원 가능)` 칩은 비활성(회색)으로 표시됩니다.
- **`dumpsys display` 진단 (v0.0.3):** `mActiveModeId`와 `PRIORITY_*` 투표 줄을 안전하게 파싱해 진단 요약에 추가합니다. 전역 120Hz 투표가 켜져 있으면 앱별 지정이 덮일 수 있다는 경고(Hz120Switch 실측)도 표시합니다.
- **앱별 주사율 프리셋 저장 · 원탭 재적용 (v0.0.4):** 앱별 주사율 지정(`pkg -> rateId`)은 로컬 설정과 백업 JSON에 저장됩니다. ColorOS는 앱별 지정을 메모리에만 두어 재부팅 시 초기화하므로, 120Hz 페이지 상단의 **`저장한 앱 프리셋 다시 적용 (N개)`** 버튼으로 한 번에 다시 보냅니다. 재적용 결과는 앱별 `Parcel` 반환값을 세어 **성공 · 거부 · 확인 불가 · 실패**로 정직하게 요약하고, 전역 120Hz 투표가 켜져 있으면 먼저 확인창과 경고(`투표가 켜져 있으면 앱별 지정이 덮일 수 있음`)를 보여 줍니다. 거부된 재적용은 저장된 프리셋을 지우지 않습니다.
- **표시 주사율 검증·진단 (v0.0.4):** 진단 요약에 `dumpsys SurfaceFlinger --timestats -dump -clear`의 `displayRefreshRate`(실제 표시 fps)를 추가하고, 명령 3탭에 `dumpsys display` 투표 조회와 SurfaceFlinger timestats 명령을 추가했습니다. 업데이트 확인은 응답이 5초 없으면 한 번 더 시도하고 실패 이유를 진단에 남깁니다(원본 v0.25 방식).
- **실제 표시 FPS 측정 UI (v0.0.5):** 120Hz 페이지의 **실제 표시 FPS 측정 (SurfaceFlinger timestats)** 접기에서 **`[측정 시작]`**(`--timestats -enable`) → **`[측정 결과 보기]`**(`-dump -clear` 파싱, 카운터 초기화) → **`[측정 끄기]`**(`-disable`)를 원탭으로 합니다. **투표 상태 · 활성 모드(get-active-mode) · 실제 표시 FPS(timestats)** 를 나란히 보여 주고, 표시 fps를 활성 모드와 비교해 `일치 / 활성 모드보다 낮음(TouchIdle SW 강등·정지 화면 의심) / 다름 / 최대에 가까움 / 최대보다 낮음 / 판정 불가`로 정직하게 판정합니다. 도우미·su가 없거나 timestats가 꺼져 있으면 크래시 없이 이유를 표시합니다.
- **추가 참고 자료 (v0.0.6):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)의 ADFR 3.0 하드웨어 1Hz 강하 문서와 “실제 물리 `Display.Mode`로 검증” 원칙, [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)의 `oplus_vrr_config.json` 키 목록(`adfr_enable`), [미코 OPPO Find N6 글](https://meeco.kr/mini/42550604)(TouchIdle이 화이트리스트 앱 외 2.5초 후 60Hz 고정, 게임 어시스턴트 추가 앱은 화이트리스트라는 제보)을 원리만 참고해 ADFR 주의 표시와 문서를 보강했습니다. 코드는 복사하지 않았습니다.
- **추가 참고 자료 (v0.0.7):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0(70레벨 vs 140레벨 강제 잠금·발열/AOD 무시 경고·물리 Display.Mode 검증), [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)(PRIORITY_MEMC 70·발열 80·애니메이션 90·AOD 121·지문 130·RATING_TEST 140), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)(50Hz 하한). 원리만 참고했고 코드는 복사하지 않았습니다.
- **홈 화면 앱 바로가기 + 재부팅 후 프리셋 안내 (v0.0.5):** 앱 아이콘을 길게 눌러 **`120Hz 페이지 열기`**, 저장된 프리셋이 있으면 **`앱 프리셋 재적용 (N개)`**, **`진단 요약 복사`** 바로가기(동적, 6개 언어)를 씁니다. `RECEIVE_BOOT_COMPLETED` 권한을 새로 추가하지 않고, 기본 OFF 설정을 켰을 때만 앱을 열 때 커널 `boot_id`(대체: 부팅 시각 비교)로 재부팅을 감지해 120Hz 페이지 위에 **"기기가 다시 켜졌습니다. 저장한 앱 프리셋(N개)을 다시 적용할까요?"** 배너([다시 적용]/[닫기])를 띄웁니다.
- **v0.0.5 보안·파서·리소스 심층 감사:** `ColorOs.exec` 출력을 스레드 안전·상한(512KB) 싱크로 바꾸고 타임아웃/인터럽트 시 `destroyForcibly`로 자식을 확실히 종료, `Broker.shell`은 stderr를 stdout에 합쳐 교착을 막고 상한 싱크·실패 시 강제 종료, `Broker.ask` 출력 256KB 상한·스트림 close, `revoke`/시작 appops의 무한 `waitFor` 제거. 모든 ColorOS 동작의 바쁨 잠금을 `AtomicBoolean`으로 바꿔 경합을 막고, `appRates` 일괄 적용이 잠금을 한 번만 잡게 함. `Vrr.parseTimestats` 소수 6자리 경계(120.1234567 오독 방지), JSON 패치/검사 1MB 상한, `force_pad_floor_fps` 내보내기 정규화(0/60, 기기값 30 등으로 백업 왕복 실패하던 결함), `Update.follow` 예외 시 연결 해제, JSON null의 `"null"` 문자열 처리, `readDisplay` NaN 방지, 거부된 투표를 재투표 한도에 세지 않음.
- **120Hz Doctor 상태 점검 카드 (v0.0.6):** 120Hz 페이지 맨 위에 7항목 신호등식 점검 카드를 추가했습니다 — ① 보간 도우미/임시 루팅(su) 연결 ② `TouchIdleBean.mEnable` 실제 값(`dumpsys oplus_vrr_service`) ③ `oplus_vrr_config.json` 4키·`mount --bind` ④ 실제 활성 디스플레이 모드(`cmd display get-active-mode 0`) ⑤ 시스템 설정(`force_pad_floor_fps`/`peak_refresh_rate`/`min_refresh_rate`) ⑥ 전역 투표(`voteOn`) vs 앱별 프리셋 충돌 ⑦ 실제 표시 FPS(`SurfaceFlinger --timestats`, 활성 시). 각 행은 실제로 읽은 근거로만 `확인됨`/`주의·조치 필요`/`미확인`으로 분류하며, 부분 읽기(`TouchIdleBean`에 `mEnable` 없음 등)·`?`·권한 없음은 절대 `확인됨`으로 처리하지 않습니다. 맨 위 **`먼저 할 일`** 한 줄 가이드, **`[전체 / 조치 필요]`** 필터 칩, **`[점검 결과 복사]`**(`Vrr.mask` 마스킹) 버튼이 있고, ADFR(`adfr: true`)가 켜져 있으면 하드웨어 1Hz 강하 가능성을 함께 표시합니다.
- **앱별 프리셋 목록 검색 · 전체 초기화 (v0.0.6):** 앱별 주사율 접기의 목록은 홈에서 고른 게임과 저장된 프리셋의 패키지를 모두 보여 주며, **검색 칸**으로 패키지명·앱 이름을 빠르게 거릅니다(유니코드/전각 공백 접기·대소문자 무시, 0건이면 **`[검색 초기화]`**). **`저장된 프리셋 전체 초기화 (N개)`** 버튼은 불투명 확인 창에 지울 개수를 보여 주고, 앱별 지정(`appRate.*`)만 지우며 전역 120Hz 투표·자동 재투표·주사율 설정값·테마는 그대로 둡니다.
- **v0.0.6 보안·파서·UI/UX 심층 감사:** 기기 시계가 뒤로 간 경우(NTP·수동 변경) `Vrr.shouldRevote`가 재투표를 영구히 막던 문제 수정, `Vrr.exportBackup`이 잘못된 프리셋·128개 초과를 걸러 항상 자체 `parseBackup`으로 왕복되게 수정, `Vrr.clip`이 이모지 프록시 쌍 중간을 잘라 외톨이 서로게이트를 만들던 문제 수정(`Vrr.clipCodePoints` 추가, 바로가기 짧은 라벨 10 코드포인트 상한·실패 시 1분 재시도), 마스킹 누락 보강(하이픈 MAC·18~20자리 ICCID류·`SERIAL_NUMBER`/`ICCID` 키), `ColorOs.diagnose`가 바쁨 잠금 안에서 돌고 루팅이 풀린 뒤 남던 이전 마운트/키 캐시를 비움, `applySettings`가 읽기 실패 `"?"`를 원래값으로 저장하던 문제·`applyPeakOne` 실패 시 스위치만 꺼지던 문제 수정, `readActiveMode`·`readDisplay`가 부분/실패 읽기에서도 다른 경로로 재시도하고 오래된 지원 주사율을 비움, `Broker`의 `set(null)`·null `chosen` NPE·`mode` allowlist·반쪽 엔진 버퍼 잔존·`engine.cer` 항목 null·`revoke` 메인 스레드 블로킹(별도 스레드)·`moved()` 프로세스 누수 수정, `Update.install`이 저장된 버전·URL을 다시 검증(경로 문자·비GitHub 호스트 차단), `SmoothOsTileService`가 su 상태를 아직 확인하지 않았을 때 백그라운드로 확인 후 투표, 앱 바로가기 재적용 확인창 문구 수정.
- **쉬운 용어 설명 · 맞춤 ADB 스크립트 (v0.0.7):** 120Hz 페이지와 Doctor에서 `TouchIdle`·`ADFR`·`oplusscreenmode`·`force_pad_floor_fps`·`PRIORITY_MEMC`·`mount --bind`·`timestats`·`소프트 리부팅` 옆의 컴팩트 `?` 버튼(48dp)과 접이식 **쉬운 용어 설명** 카드가 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`로 **한 줄 핵심 + 한 줄 주의점**을 6개 언어로 보여 줍니다. 명령 3탭(CMD·PowerShell·Shell)에는 **`[현재 상태 확인 4줄 복사]`**와 **`[Doctor 조치 필요 항목만 복사]`**를 추가했습니다 — **복사 전용(자동 실행 없음)**, **비루팅(순정)용**과 **임시 루팅(su)용** 두 구역을 머리글로 분리, 패키지명·rateId·설정값은 allowlist 검증(주입 문자는 통째로 제외)입니다.
- **자체 발굴 (v0.0.7):** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0과 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)의 우선순위 표에서 `PRIORITY_MEMC`(70)가 발열(80)·전환 애니메이션(90)·AOD(121)·지문(130)에 양보하며, 해외 앱의 140레벨 강제 잠금(`enterPSModeOnRateWithToken`)은 발열·AOD 보호를 무시하고 “잠금 성공 표시에도 실제 60Hz” 사례가 있음을 확인해 투표 안내·용어 설명·문서에 반영했습니다(SmoothOS는 140레벨을 쓰지 않고 실제 활성 모드로 확인). 원리만 참고했고 코드는 복사하지 않았습니다.
- **v0.0.7 보안·파서·UI/UX 심층 감사:** Doctor 설정 행 `force_pad_floor_fps` 허용 범위(0~120) 검사·`peak=min=1` 특수값 분기 pad 검사 누락 수정, 마스킹 보강(URL 자격 증명·AWS 키 ID·PGP 개인키 블록·`pass=`), `exportBackup(null)` 방어, `ColorOs`의 `vote`/`softReboot`/`timestatsToggle`/`applySettings`/`restoreSettings`/`applyPeakOne`/`importConfig` 바쁨 잠금 추가·`readSetting` 알 수 없는 키 차단·`refreshDoctor` 스냅샷, `Broker` `unpack()` 디렉터리 항목·`revoke`/`moved()` 프로세스 정리·`curHz`/`maxHz` 오염·`hud()` `substring(4)`·`session` null 방어, `Update` `why` 잔존·비443 포트 거부·`install` busy 고착·`installed()` 예외·메모 절단, `Shortcuts` 백오프·타일 투표 실패 시 앱 열기, `MainActivity` 회전·폭 변경 재구성·null 패키지 방어.
- **백업 복원 미리보기 · 마지막 점검 시각 · What's New (v0.0.8):** JSON 백업을 복원하기 전에 `Vrr.diffBackup(current, incoming)`으로 **추가·변경·삭제되는 앱 프리셋 개수와 이름, 바뀌는 설정 항목의 이전 → 이후 값(`force_pad_floor_fps` 등)**을 미리 계산해 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog` 확인 창에 보여 주고, 확인한 뒤에만 적용합니다. 바뀔 항목이 없으면 “변경될 항목이 없습니다”라고 정직하게 알립니다. **120Hz Doctor** 카드에는 진단을 마지막으로 실행한 시각(`diagnose` 완료 시각)을 저장해 표시하고, 미점검·시계 역행·24시간 이상 지나면 “다시 확인 권장”을 붙입니다. 앱 업데이트 직후 첫 실행에는 닫을 수 있는 **1회성 What's New 배지**(6개 언어, TalkBack 닫기 버튼 포커스 안전, 순수 단색)를 보여 줍니다.
- **자체 발굴 (v0.0.8, `web_search` 1회 — 원리만 참고, 코드 미복사):** [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)는 최고 주사율 미만(예: 90Hz)은 `peak_refresh_rate`/`min_refresh_rate` 설정 키만으로 고정하기 어렵고(제조사 2차 페이지가 덮음) `oplusscreenmode` 12로 앱별 지정을 해야 한다고 기록합니다. 그래서 `Vrr.belowTopSetting()`이 패널 최고(120Hz) 미만의 peak/min을 감지하면 주사율 설정 접기에 “설정 키만으로 유지되지 않을 수 있음 — 앱별 주사율 지정을 쓰세요” 안내를 6개 언어로 표시합니다. [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) 1.1.1의 잠금 화면·표준 설정 관찰과 165Hz 유휴 33Hz 관찰도 문서에 근거로 기록합니다.
- **v0.0.8 보안·파서·UI/UX 심층 감사:** 백업 JSON 상한을 문서대로 1MiB로 맞추고 선택 `versionCode`(1~1000000) 검증·비정상 `appRates` 값 타입 거부, `Vrr.clip` 서로게이트 경계 가드, `Vrr.rebooted` 오버플로 안전 비교, `force_pad_floor_fps` 저장값 선행 0 거부, 마스킹 보강(IPv6·휴대전화 번호·Slack `xoxc`/`xoxd`·npm·Google OAuth), `Broker` 자동 재투표가 실제 화면 꺼짐(`screenAwake`)을 반영하도록 수정·배터리 용량 이상값 무시·`unpack`의 `..`/밖 경로 차단·`ask` 워치독 조기 종료, `Update.VERSION_CODE` 연결. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **자동 재투표 진동 방지 백오프 (v0.1.0):** 자동 재투표가 **30초 안에 2번** 몰리면 다음 자동 재투표를 **1분 → 2분 → 4분 → 8분**(최대 8분)으로 늦추는 `RevoteBackoff`를 추가했습니다. **120Hz가 60초 이상 안정 유지**(패널 최대의 75% 이상)되거나 사용자가 **[120Hz 투표]/[재투표 백오프 초기화]**를 누르면 단계가 풀립니다. NTP·수동 시계 변경으로 시계가 뒤로 가도 영구 차단되지 않게 처리했고, **120Hz 페이지·상태 줄·진단**에 정직한 단계와 다음 재시도 가능 시각을 6개 언어로 표시합니다. 기존 10분 8회·쿨다운·배터리 15% 한도는 그대로입니다.
- **원탭 120Hz 상태 보고서 복사 (v0.1.0):** Doctor 7행·**마지막 점검 시각**·**최근 상태 변화(최대 5건)**·**투표/활성 모드/timestats FPS/재투표 백오프 상태**·**기기 환경(민감정보 없음)**을 깔끔한 평문 보고서 하나로 합쳐 원탭 복사합니다(`Vrr.stateReport`, `Vrr.mask` 필수 적용). 진단에는 자동 재투표 직후 주사율도 기록합니다.
- **자체 발굴 (v0.1.0, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.0 감사:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 0.23.5·0.24가 “되돌린 횟수와 그 직후의 주사율을 진단 기록에 남깁니다”라고 한 점을 반영해 `Broker`가 자동 재투표 다음 틱의 주사율(`lastRevoteHz`)을 기록하고 상태 줄·보고서·진단에 `직후 N Hz`로 표시합니다(0.24에서 ColorOS 120Hz 요청 실험 기능은 제외, 0.25가 2026-12-27 최신). 감사에서는 큰따옴표 JSON 키(`"password": ...`)·IPv6 zone ID·Amex 카드·하이픈 없는 유선 전화·Stripe webhook/PyPI/DigitalOcean 토큰·URL 쿼리 토큰 마스킹을 추가하고, 테스트 코드의 가짜 토큰 리터럴을 런타임 조합으로 바꿨습니다.
- **120Hz Doctor 행별 원탭 상세 · 조치 다이얼로그 (v0.1.1):** Doctor 7행을 각각 탭하면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`가 열려 ① 현재 판정(`확인됨`/`주의·조치 필요`/`미확인`) ② 실제로 읽은 근거 ③ 용어 설명(Glossary) 연동 쉬운 한 줄 설명·주의점 ④ 그 행의 복사 전용 맞춤 명령(비루팅/임시 루팅(su) 구역 분리, allowlist 검증)을 보여 주고 **`[이 명령 복사]`** 버튼으로 명령을 복사합니다. 조치가 필요 없는 행은 읽기 전용 확인 명령을 보여 줍니다. 각 행은 리플·포커스 표시가 있는 탭 가능한 행이며 360dp·태블릿 가로에서 줄바꿈됩니다. 용어 설명에 **보간 도우미/임시 루팅(su)**과 **활성 디스플레이 모드** 2개를 추가해 7행 모두에 용어가 연결됩니다.
- **통합 120Hz 상태 보고서 공유 (v0.1.1):** `[120Hz 상태 보고서 복사]` 옆에 **`[보고서 공유]`** 버튼을 추가했습니다. 같은 보고서를 항상 `Vrr.mask`로 마스킹한 뒤 `Intent.ACTION_SEND`(`text/plain`)로 Android 공유 시트에 넘기며, **새 권한·새 provider 없이** 공유할 앱이 없으면 클립보드에 복사합니다. 두 버튼은 `Ui.actions`로 태블릿 가로에서는 나란히, 360dp 폰에서는 위아래로 놓입니다.
- **자체 발굴 (v0.1.1, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.1 감사:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.23.3은 “유튜브처럼 화면 맨 앞의 앱이 주사율을 직접 요청하면, 앱이 화면을 120Hz로 맞춰 두어도 Android가 그 요청을 따라 60Hz나 30Hz로 내렸다”고 기록합니다(0.25가 최신). 반영: 활성 모드가 최대보다 낮을 때 Doctor 4번 행·보고서에 “맨 앞의 영상 앱이 스스로 낮은 주사율(예: 30fps 영상의 60Hz)을 요청했을 수도 있습니다 — 그 앱을 닫거나 앱별 주사율로 지정한 뒤 다시 확인하세요” 주의점을 6개 언어로 표시합니다. 감사에서는 `RevoteBackoff`의 이상 시계(`Long.MAX_VALUE`) 오버플로로 음수 대기가 생기던 문제, `Vrr.docDetailText` 범위 밖 행 오독, `docKeysSummary(null)`·`exportBackup` null 필드 NPE, `diffBackup` 제어문자, `stateReport` null 버전을 고치고, 마스킹에 Discord webhook URL·한국 사업자등록번호·긴 URL userinfo(1,024자)를 추가했습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **앱별 프리셋 필터 칩 · 미설치 표시 (v0.1.2):** 검색 칸 아래에 컴팩트 필터 칩 **`전체 N` / `지정됨 N` / `미지정 N`**을 추가해 저장된 프리셋만 모아 빠르게 확인·수정·해제할 수 있습니다. 저장 프리셋 중 이 기기에 설치되지 않은 패키지는 행에 **`(미설치)`**로 표시하며 자동으로 지우지 않습니다. 0건이면 원인별 안내와 **`[필터·검색 초기화]`** 버튼이 나타납니다.
- **120Hz Doctor 요약 배지 (v0.1.2):** 카드 맨 위에 **`확인 N` / `주의 N` / `미확인 N`** 배지를 표시하고 `[전체 N / 조치 필요 N]` 필터 칩과 연동합니다. 주의 배지를 탭하면 조치가 필요한 항목만, 확인·미확인 배지를 탭하면 전체를 봅니다.
- **자체 발굴 (v0.1.2, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.2 감사:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.24(2026-12-26)는 기기가 뜨거워 시스템이 60Hz로 묶을 때도 120Hz로 되돌린다고, 0.22.2는 발열 때문에 시스템이 주사율을 낮추면 그대로 따른다고 기록합니다(0.25가 최신). 반영: 배터리 40°C 이상일 때 Doctor 4번 행에 **발열 보호로 주사율이 낮아졌을 수 있다**는 주의점(`s_doc_r4_heat_hint`, 6개 언어)을 표시합니다(`ACTION_BATTERY_CHANGED` 스티키 읽기, 새 권한 없음). 감사에서는 첫 빌드 Doctor 필터 크래시·`shouldRevote` NaN·이력 게시 경합·60Hz 패널 최대값 오판·업데이트 체크섬 생략·단조 시계 재시도·마스킹(Notion/OAuth 리프레시/점 전화번호/`::` IPv6)을 고쳤습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **미설치 앱 프리셋만 일괄 정리 (v0.1.3):** `appRate.*` 프리셋 중 실제로 `NameNotFoundException`으로 확인된 미설치 앱이 1개 이상일 때만 앱별 주사율 접기에 **`[미설치 프리셋 정리 (N개)]`** 버튼이 나타납니다. 탭하면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`에 지울 패키지 목록(최대 20개, 나머지는 “외 N개”)을 보여 주고, 확인하면 해당 `appRate.*`만 삭제합니다(설치된 앱 프리셋·전역 120Hz 투표·설정·테마 유지). 설치 여부는 `NameNotFoundException`만 미설치로 보고 제한·오류는 설치됨으로 보수 처리합니다.
- **배터리 온도 한 줄 표시 (v0.1.3):** 120Hz 페이지 상태 요약·진단 요약·통합 상태 보고서에 **`배터리 XX.X°C`** 한 줄을 표시합니다(권한 없는 `ACTION_BATTERY_CHANGED` 스티키 읽기, 20초 캐시, 읽기 실패 시 `미확인`). 40°C 이상이면 시스템이 화면을 60Hz로 제한할 수 있다는 발열 보호 주의 캡션을 붙이고, 뜨거운 동안은 자동 재투표를 잠시 끄도록 안내합니다.
- **자체 발굴 (v0.1.3, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.3 감사:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 README 문제 해결 표의 “기기가 너무 뜨거움 → 홈의 120Hz 유지를 끄면 시스템이 60Hz로 내려가도록 두고, 그동안 60fps 게임 보간은 쉽니다”를 발열 보호 캡션에 반영했습니다. 감사에서는 유효한 이모지(서로게이트 쌍)가 검색·정리에서 사라지던 문제(`clean`/`foldSpaces`), 토큰 마스킹 누락(xAI·Groq·Perplexity·Linear·Replicate·Neon·Supabase·Vercel·Docker·DigitalOcean OAuth·Mailgun·Twilio SID·점 MAC·+82 휴대전화), 타일 연타 경합(`AtomicBoolean`), `setDynamicShortcuts` 반환값 미확인, `ColorOs.readDisplay` 부분 갱신, `restoreSettings(null)` NPE, `importConfig` 값 정제 누락, `Update` 작업 스레드 `Error` 시 `busy` 고착, `Broker` 상태 필드 가시성(`volatile`)과 인자 가드를 고쳤습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **과열 시 자동 재투표 일시 중단 토글 (v0.1.4, 기본 OFF):** 120Hz 페이지 자동 재투표 접기에 **`[과열 시 자동 재투표 일시 중단]`** 토글을 추가했습니다(새 권한 없음). 켜 두면 배터리가 **40.0°C 이상**일 때 **자동 재투표만** 일시 중단하고 **38.0°C 이하**로 내려오면 자동 재개합니다(히스테리시스). **수동 투표·앱별 지정·빠른 설정 타일은 언제든 허용**되고, 온도를 읽지 못하면(NaN·범위 밖) 멈추지 않습니다. `Broker`가 sysfs 배터리 온도를 20초 캐시로 읽어 실제로 자동 재투표를 멈추고 `STATUS`에 `thermalPaused`를 담습니다.
- **일관된 표시·백업 (v0.1.4):** 토글 상태·현재 일시 중단 여부·배터리 온도가 **120Hz 페이지 상태 줄**·**120Hz Doctor 4번 행 근거**·**진단 요약**·**통합 상태 보고서**에 같은 문장(`꺼짐 / 감시 중 / 작동 중 / 온도 미확인`, 6개 언어)으로 표시됩니다. 40°C 발열 캡션도 “[과열 시 자동 재투표 일시 중단]을 켜 두세요”를 함께 안내합니다. 백업/복원 JSON·복원 Diff 미리보기에는 선택 필드 `thermalPause`가 들어가며(0.1.3 이하 백업은 꺼짐으로 복원), 앱의 `ColorOs.export`/`importConfig`에도 반영합니다.
- **자체 발굴 (v0.1.4, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.4 감사:** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)의 “투표는 시스템이 받아들인 요청일 뿐이고 유휴·발열·앱 정책이 실제 모드를 낮출 수 있다”는 설명과 **발열 보호(80) > `PRIORITY_MEMC`(70)** 우선순위 표, [snoozeGG/LSFG4-Android](https://github.com/snoozeGG/LSFG4-Android) 2026-12-24 사전판의 기본 꺼짐 `Keep 120 Hz (test)` 안내를 토글 설명에 반영했습니다. 감사에서는 `Broker.tell()` 스레드 시작 실패 고착·`appops` 출력 스트림 누수, `MainActivity` `act`/`reread`/`applyBackup`의 `Error`·예외 시 고착, `Vrr.mask` 누락(Slack 인커밍 웹훅·GitLab 러너 토큰·X API Bearer), JSON 숫자 선행 0(`01`) 오류를 고쳤습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **Broker 배터리 온도 폴백 (`dumpsys battery`) + 읽기 출처 (v0.1.5):** `Broker`가 sysfs `/sys/class/power_supply/battery/temp`를 읽지 못할 때(SELinux 제한 등) `dumpsys battery` 출력의 **`temperature: NNN`**(0.1°C 단위) 줄을 `Vrr.parseDumpsysBatteryTemp`로 엄격 파싱해 폴백으로 읽습니다(새 권한 없음, asks 스레드에서 한 번에 하나만·20초 캐시). 둘 다 실패하거나 -40..100°C 밖이면 `NaN`/미확인으로 두고 발열 일시 중단을 걸지 않습니다. 120Hz 페이지 배터리 줄·진단 요약·통합 상태 보고서에는 읽기 출처(`sysfs`/`dumpsys`/`broadcast`)가 짧게 붙고, `Broker` STATUS에 `batteryTempSource`를 담습니다. Helper가 연결돼 읽은 값이 있으면 앱 표시도 그 값과 출처를 씁니다.
- **ColorOS 주사율 우선순위 참고표 (v0.1.5, Glossary·Doctor 4번 행, 6개 언어):** 접이식 **쉬운 용어 설명** 카드와 120Hz Doctor 4번 행 상세 다이얼로그에 **지문 130 > AOD 121 > 저주사율 표시 110 > 전환 애니메이션 90 > 발열 보호 80 > 투표(`PRIORITY_MEMC`) 70 > 일반 창 요청 0** 순서를 한눈에 보여 줍니다. 숫자는 `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot` 공개 분석표 기준이며 OPD2515에서 검증되지 않았음을 함께 적습니다.
- **자체 발굴 (v0.1.5, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.5 감사:** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README의 **OTA 주의**(ColorOS 업데이트가 `oplusscreenmode` 권한 검사를 조이면 투표가 거부될 수 있음)를 투표 접기 안내(`s_vote_ota_note`)로 반영했습니다. 감사에서는 `Vrr.parseActiveMode` 폴백 키가 `valid=9` 같은 단어 안의 `id=`를 오독하던 문제(`(?<![A-Za-z0-9_])` 단어 경계)와 `Vrr.mask` 누락(Google OAuth 클라이언트 시크릿 `GOCSPX-`, Shopify `shpat_`/`shpss_`, Figma `figd_`, Postman `PMAK-`, HashiCorp Vault `hvs.`, age `AGE-SECRET-KEY-1`)을 고쳤습니다.  추가로 손으로 만든 `Config`의 null·범위 밖 값이 스스로 파싱 불가한 백업을 내보내던 것을 정규화해 항상 왕복되게 했고, `ColorOs.exec` reader 스레드 시작 실패 가드, `MainActivity.applyBackup` 스레드 시작 실패 토스트 가드를 넣었습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **최근 상태 전환 이벤트 타임라인 (v0.1.6, 로컬 메모리 최대 12건, 새 권한 없음):** 투표·자동 재투표 실행, 발열 일시 중단 진입(40.0°C 이상)·자동 재개(38.0°C 이하), 활성 모드 변화, 재부팅을 시각과 짧은 요약으로 이 기기에만 최대 12건 저장합니다(동일 상태가 이어지면 새 줄 대신 시각만 갱신). 120Hz 페이지의 접이식 **진단 · 로그** 카드, 진단 요약 복사본, **통합 상태 보고서**에 최신순으로 보이며 복사 전 항상 `Vrr.mask`로 가립니다.
- **앱별 프리셋 정렬 칩 (v0.1.6):** 앱별 주사율 접기에 **이름순 / 주사율순 / 미설치 아래로** 정렬 칩을 추가했습니다(`Vrr.sortApps`). 기존 전체/지정됨/미지정 필터·검색어·`(미설치)` 라벨·`[미설치 프리셋 정리]`와 함께 동작하며, 주사율순은 저장된 프리셋의 Hz 내림차순 뒤 미지정, 미설치 아래로는 설치된 앱을 이름순으로 먼저 둡니다.
- **자체 발굴 (v0.1.6, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.6 감사:** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)의 부팅 스크립트가 초기 바인더 서비스 미등록 때문에 `service call`을 성공할 때까지 재시도한다는 점을 재부팅 배너 안내(`s_reboot_wait_note`)로 반영했습니다. 감사에서는 `Vrr.mask`의 각 규칙 앞에 원문 기준 필요 조건 가드를 두어 적대 입력 최대 시간을 약 310ms에서 수십 ms로 줄이고(출력 동등 4,146건 확인, ReDoS 전체 7.6초→1.3초), `exportBackup`의 테마·언어 허용 목록 검증, `parseHistory`/`parseEvents`의 다른 스키마 문서 구제 거부, `Broker` 비동기 배터리 폴백 세대 경합을 고쳤습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **이벤트 비우기 버튼 (v0.1.7):** 120Hz 페이지의 접이식 **진단 · 로그** 카드에서 최근 상태 전환 이벤트가 1건 이상일 때만 **`[이벤트 비우기 (N건)]`** 버튼을 표시합니다. 누르면 순수 `#FFFFFF`/`#000000` 불투명 확인 창이 실제로 지울 개수를 보여 주고, 확인하면 `ColorOs.clearEvents()`가 **`eventTimeline`만** 삭제합니다(점검 이력·앱 프리셋·설정·120Hz 투표·등록 유지).
- **`News.read` 선형 최적화 (v0.1.7):** 목록 파서가 줄마다 정규식을 컴파일하던 경로를 없애고 문자 검사만으로 같은 문법(`app`/`engine` 줄, 버전·1-6자리 숫자·`final|trial`·`|` 구분, Java 정규식의 줄 종결자 규칙까지)을 처리합니다. 2만 줄 적대 입력 최대 시간이 약 80ms에서 수 ms로 줄고, 이전 구현과 35,438건 비교에서 출력 차이가 0입니다.
- **자체 발굴 (v0.1.7, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.7 감사:** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README의 “PC에 여러 기기가 연결돼 있으면 `-Serial`로 대상을 지정하라”는 주의를 **확인 · 복구 명령** 접기(`s_cmd_multi_note`, 6개 언어)에 `-s <시리얼>` 안내로 반영했습니다. 감사에서는 `Vrr.mask` 누락 패턴(Square `sq0atp-`/`sq0csp-`, Sentry `sntrys_`/`sntryu_`, GitLab 배포 토큰 `gldt-`, Airtable PAT, Microsoft Teams 웹훅 URL)을 추가하고, `Vrr.clipCodePoints`가 잘린 끝에 외톨이 하이 서로게이트를 남기던 문제, 이벤트 타임라인 기준선 읽기/쓰기 경합(`observeEvents`/`noteActiveEvent`를 `EV_LOCK` 하나로), `MainActivity`의 백그라운드 스레드 시작 실패(업데이트·연결·엔진·등록 해제·의견·진단 복사·초기 진단) 시 버튼·상태 고착을 고쳤습니다. JSON 파서의 비정상 리터럴·이스케이프 중복 키 회귀 테스트도 추가했습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **기기 시리얼(-s) 선택 입력칸 (v0.1.8):** 120Hz 페이지의 접이식 **확인 · 복구 명령 (CMD / PowerShell / Shell)** 영역에 선택형 **기기 시리얼 (-s)** 입력칸을 추가했습니다. 비워 두면 기존과 같은 `adb ...`, 입력하면 엄격한 allowlist(`^[A-Za-z0-9._:-]{1,64}$` — 공백·따옴표·`;`·`&`·`|`·`$`·백틱·줄바꿈 등 거부)로 검증한 뒤 복사용 명령 3탭·현재 상태 확인 4줄·Doctor 조치 필요 항목·Doctor 행별 명령의 모든 `adb` 뒤에 `-s <시리얼>`을 자동으로 붙입니다(`Vrr.cleanSerial`/`Vrr.withAdbSerial`). 잘못된 값은 거짓 명령을 만들지 않고 명확한 오류 안내만 보여 주며 적용하지 않습니다. 유효한 시리얼은 기기 로컬 설정에만 저장하고 백업 JSON에는 넣지 않습니다.
- **`Vrr.mask` 사업자등록번호 선형 스캔 (v0.1.8):** `123-45-67890` 규칙을 정규식에서 선형 문자 스캔(`Vrr.maskBizNumbers`)으로 바꾸고 필요 조건 가드(문자 존재 표·최대 숫자/16진수 연속 길이·전화 모양·MAC 대시 모양)를 추가했습니다. v0.1.7에서 최대였던 적대 입력 `mask biz number long`이 약 55ms→약 6~15ms로 줄었고, 이전 구현과 41,771건 비교에서 출력 차이 0건입니다. 6개 언어의 시리얼 입력칸·오류·안내(`s_cmd_serial_*`)를 추가하고 다중 기기 안내(`s_cmd_multi_note`)를 시리얼 칸을 가리키도록 다듬었습니다.
- **자체 발굴 (v0.1.8, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.8 감사:** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README의 ColorOS 17 분석(`overridePeakRefreshRateIfNeed` — 전역 투표 중 ColorOS가 `peak_refresh_rate`를 투표한 주사율로 자동으로 올릴 수 있고 `min_refresh_rate`를 손으로 고정할 필요가 없음)을 **주사율 방어** 접기의 투표 안내(`s_vote_peak_note`, 6개 언어)로 반영했습니다. 감사에서는 `Vrr.looksLikeInjection`이 줄바꿈 2개 이상인 값을 통과하던 버그, `Vrr.clip`/`clipCodePoints`가 잘린 끝에 외톨이 로우 서로게이트를 남기던 문제, `Broker`의 스레드 시작 실패 가드(`ask` 감시·리더·닫기·`revoke`·`shell`), `ColorOs.clearPresets` null 가드, `Vrr.mask` 누락 패턴(GitLab 파이프라인 트리거 `glptt-`·OAuth `glsoat-`, PlanetScale, Brevo `xkeysib-`)을 고쳤습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **기기 시리얼 `[지우기]` 컴팩트 버튼 (v0.1.9):** 120Hz 페이지의 접이식 **확인 · 복구 명령** 영역에서 기기 시리얼(-s) 입력칸 옆에 **`[지우기]`** 버튼을 두었습니다. 입력칸에 값이 있거나 저장된 유효 시리얼(`adbSerial`)이 있을 때만 보이고(`Vrr.hasSerialToClear`), 누르면 입력칸·저장값·오류 문구를 모두 지우고 복사용 명령 3탭·현재 상태 확인 4줄·Doctor 조치/행별 명령을 기본 `adb ...` 형식으로 즉시 되돌립니다. 입력칸과 버튼은 한 줄에서 입력칸이 남는 너비를 차지해 360dp에서도 버튼이 잘리지 않습니다.
- **`Vrr.sortApps` 정렬 키 사전 계산 (v0.1.9):** 비교기 안에서 매번 라벨 조회·공백 접기·소문자 변환·주사율/설치 확인을 반복하던 것을 패키지당 한 번만 계산하는 Schwartzian transform으로 바꿨습니다. 이전 구현과 40,000건(무작위 10,000세트×4정렬) 비교 0차이, PC JVM 적대 입력 `sortApps huge` 약 20ms→약 3ms(각 7회 최솟값)이고, VrrTest ReDoS 120종 최대는 `mask keyword colon long` 약 40ms입니다.
- **자체 발굴 (v0.1.9, `web_search` 1회 — 원리만 참고, 코드 미복사) + v0.1.9 감사:** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases)의 0.25 릴리스(2026-12-27)는 2026-12-28에 앱 버전과 이름은 그대로 둔 채 배포 파일만 엔진 3으로 바꿨습니다. SmoothOS 0.1.9는 엔진 2가 든 0.25 스냅샷 기반이며 상류 파일을 자동으로 받지 않으니 엔진 번호를 따로 확인하라는 안내(`s_upstream_engine_note`, 6개 언어)를 출처·라이선스에 추가했습니다. 감사에서는 Android 12/12L(minSdk 31)에서 API 33 메서드(`ByteArrayOutputStream.toString(Charset)`·`InputStream.transferTo`·`readAllBytes`·`Files.readString`)로 죽을 수 있던 문제, `Broker.ask` 자식 누수, `Vrr.mask` 누락 패턴(New Relic·Grafana·SonarQube·RubyGems·Pinecone·Netlify, Azure AccountKey/Subscription-Key)을 고쳤습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **내장 엔진을 상류 엔진 3 소스로 업데이트 — SmoothEngine 3 (v0.2.0):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) `engine-3` 브랜치(2026-12-28, 같은 GPL-3.0-or-later + `LICENSE-EXCEPTION.md`)의 보간 소스(`motion/mplan.py`·`motion/shaders/{mid,mix,near,pick,range}.comp`·`live/java/Plan.java`·`live/engine.txt` number 3)를 그대로 반영하고 엔진 표시 이름을 **SmoothEngine 3**으로 정비했습니다. 움직이는 물체 주변의 조각·가는 선이 줄고, 움직임이 갈리는 테두리를 따로 섞으며, 빠르게 회전할 때 밝고 가는 것이 덜 지워집니다(상류 PC 게임 영상 244쌍 비교: 가짜 테두리 0.23 대비 176쌍 감소·증가 0쌍, 엔진 2는 144/26; 대가: 폭발 장면 겹쳐 보임·빠른 불꽃 흐림, GPU +0.3~0.5ms/프레임(Retroid Pocket Duo 1080p)). 새 스위치는 없고 항상 적용됩니다. 상류 저작자·라이선스 고지(`THIRD_PARTY.md`, `assets/legal/`, 앱 내 출처·라이선스)는 그대로 유지합니다.
- **API 31 정적 검사 · `Vrr.mask` 키워드:값 가드 (v0.2.0):** `tools/api_check.py`를 `tools/test.sh`에 추가해 소스 금지 패턴과 컴파일된 `app`·`live` 클래스의 모든 메서드·필드·클래스 참조를 Android `api-versions.xml`과 대조합니다(API 31 초과·표에 없는 Android 메서드 0개). 이 검사로 `live/Live.java`의 API 33 `SurfaceControl.Transaction.setPosition(SurfaceControl, float, float)` 직접 호출을 다른 숨김 API처럼 리플렉션으로 바꿨습니다. `Vrr.mask`의 키워드:값 규칙에는 `:`/`=` 앞 단어가 키워드로 끝나는지 거꾸로 훑는 선형 필요 조건 가드를 넣어 적대 입력 `mask keyword colon long`이 약 31ms → 약 2.5ms(이전 구현과 27,310건 비교 0차이)로 줄었습니다.
- **SmoothEngine 표시 · 감사 수정 (v0.2.0):** 출처·라이선스, 진단 요약, 통합 상태 보고서에 내장 엔진(SmoothEngine N, 내장 번호)과 사용 중인 엔진을 정직하게 표시합니다(`Packs.builtinNumber`, `s_credit_engine`, `s_report_engine`, 진단 `- SmoothEngine:` 줄). 감사에서는 `Vrr.mask` 누락 패턴(Supabase secret key `sb_secret_`·Neon `napi_`·Databricks PAT `dapi`+32hex·Hugging Face org `api_org_`·Grafana 구형 `eyJrIjoi`)을 추가하고, `ColorOs.exec` 타임아웃 정리 중 인터럽트 플래그가 사라지던 문제를 고쳤습니다. **권한 9개 그대로, `.github/workflows` 추가 없음.**
- **상태 변화 감지 · 최근 점검 변화 이력 (v0.0.9):** `120Hz Doctor`·진단이 끝날 때마다 주요 스냅샷(`boot_id`/부팅 시각, `TouchIdle mEnable`, `mount --bind`, `force_pad_floor_fps`, `peak_refresh_rate`, `min_refresh_rate`, 실제 활성 모드)을 이 기기에 **최대 16건**(`SharedPreferences`, 권한 추가 없음) 저장합니다. 직전 기록과 비교해 풀림·변경(`mEnable false → true`, `mount 유지 → 해제`, `floor 60 → 0`, `peak 120 → 60`, 활성 모드 하락, 재부팅 감지)이 있으면 **120Hz 페이지 맨 위에 변화 경고 배지**를 표시하고, 접이식 **최근 점검 변화 이력** 카드에서 최신순 기록과 **`[이력 비우기 (N건)]`**(불투명 `Ui.dialog`가 지울 개수를 표시)를 제공합니다. 같은 상태가 반복되면 새 줄 대신 시각만 갱신하고, 손상된 JSON·비정상 필드·8KB 경계 잘림은 완전한 항목만 살려 안전하게 복구합니다(실패해도 앱은 멈추지 않음).
- **비루팅(순정) 실전 체크 3가지 (v0.0.9):** Doctor 카드 아래 접이식 안내에 ① 시스템 디스플레이 설정(화면 주사율 ‘높음’/‘자동’ — ‘표준/60Hz’면 투표도 무시) ② 게임 어시스턴트에 게임 등록 ③ 전역 120Hz 투표와 앱별 지정의 배타성(Doctor 6번 행 충돌 안내)을 6개 언어로 정리했습니다. 해외 기기·앱 보고 기반이며 OPD2515에서 모두 확인하지 못했다고 앱에 명시합니다.
- **자체 발굴 (v0.0.9, `web_search` 1회 — 원리만 참고, 코드 미복사):** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.23.5·0.24에서 OPD2515(Android 17)는 앱의 낮은 주사율 요청을 막는 설정을 넣자 화면이 120Hz로 돌아왔고, 30초 안에 6번 떨어지면 1·2·4·8분으로 쉬는 이유는 “자주 오르내리면 60Hz에 머무는 것보다 보기 나쁘다”는 관찰이 있었습니다. 반영: 자동 재투표 접기에 6개 언어 주의문(`s_autorevote_caution`: 잦은 되돌림은 오르내림이 더 눈에 띌 수 있고 10분 8회·쿨다운으로 제한하니 계속 떨어지면 쿨다운을 늘리라)을 추가했습니다. 출처는 `docs/COLOROS.md`·`THIRD_PARTY.md`·릴리스 노트에 기록했습니다.
- **v0.0.9 보안·파서·UI/UX 심층 감사:** JSON 파서를 더 엄격하게(날것 제어문자, `1e999` 같은 비유한 숫자, 뒤따르는 쓰레기, 중복 키, 외톨이 서로게이트, 전각 숫자가 든 `\uXXXX` 거부, 이모지·한글 서로게이트 쌍은 정상 해석; 중복 키 오류 문구 길이 제한) 만들고 업데이트 확인 JSON도 `org.json` 대신 이 파서로 읽습니다. `Vrr.clip`은 외톨이 상위 서로게이트도 남기지 않게 보강, `Vrr.mask`에 Slack `xapp`/`xoxe`, Discord·Telegram 봇 토큰, SendGrid, Hugging Face, Twilio, bcrypt 해시, 주민등록번호·유선 전화·하이픈 없는 휴대전화·띄어 쓴 카드 번호 패턴 추가. `ColorOs.time`의 `Instant` 범위 초과 크래시 방지, `intOr`의 `NaN`→0 오독 수정, `refreshDoctor` 루트 상태 스냅샷, 점검 이력은 잠금 안에서 읽기 전용 목록으로 게시, `Broker.set` 게임 목록을 패키지 allowlist(≤256)로 정리, `Update.check` 예외 시 `checking` 고착 방지·sha256 16진수 `Locale.ROOT` 고정, `Pack` 해시도 `Locale.ROOT`, `MainActivity` 언어 변경 시 명령 텍스트 갱신·빈 결과 문구 정리·`Starter.LAST` 미존재 시 인덱스 안전 처리. **권한 9개 그대로(새 권한 없음), `.github/workflows` 추가 없음.**
- **최고 주사율 특수값 1 전략 (v0.0.2, 기본 OFF):** `peak_refresh_rate=1`, `min_refresh_rate=1`을 일부 ColorOS 16/17 기종의 최고 주사율 특수값으로 쓰는 옵션(Kangmori/Hz120Switch). 켜기 전 원래값을 백업하고 켠 뒤 실제 활성 모드로 확인하며, 끄면 원래값만 복원합니다. ColorOS 17의 `SettingsObserver`가 `120.00001`/`0`으로 되돌릴 수 있음을 앱에 명시합니다.
- **자동 재투표:** 보간 중 화면이 켜져 있을 때 현재 주사율이 패널 최대치의 75% 아래로 떨어지면 쿨다운 뒤 투표를 다시 보냅니다. 쿨다운 10/20/60/120초, 배터리 15% 미만(충전 중 제외), 10분에 8회를 넘으면 멈춥니다. 감지·투표는 `Broker`(adb 셸 권한) 안에서 돌아 앱이 뒤에 있어도 동작합니다.
- **주사율 설정값:**
  - `force_pad_floor_fps` (global): `0` = ColorOS 기본(유휴 50Hz), `60` = 유휴 하한 60Hz. **ColorOS는 이 키로 유휴 주사율을 최대 60Hz까지만 올릴 수 있고 120Hz 유지에는 쓸 수 없습니다.**
  - `peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate` (system): 0~165(0=해제). 해외 보고에 따르면 ColorOS 17은 `peak_refresh_rate`를 120.00001로, `min_refresh_rate`가 60을 넘으면 0으로 되돌릴 수 있습니다. 앱은 이 한계를 표시합니다.
  - `oplus_customize_screen_refresh_rate` (secure): 0 자동 · 1 90 · 2 60 · 3 120(최대 7).
  - 처음 적용할 때 기기의 원래값을 저장하고, **원래값 복원**으로 되돌립니다.
- **게임 어시스턴트 화이트리스트 안내:** ColorOS 게임 어시스턴트(`com.oplus.games`)에 게임을 추가하고 게임별 주사율/성능 모드를 최고로 두면 도움이 된다는 **커뮤니티 제보**입니다. 공식 문서나 OPD2515 실기기로 검증되지 않았습니다. 앱에서 게임 어시스턴트를 바로 열 수 있습니다.

---

## 기능 한눈에 보기

- **6개 언어:** 한국어, English, 简体中文, 繁體中文, 日本語, ไทย (SmoothOS의 ColorOS/추가 UI 문자열 전부 6개 언어, 언어 선택은 설정에서 변경 가능; 원본 화면은 한국어/영어)
- **순수 단색 화이트/블랙 테마:** 라이트 `#FFFFFF`, 다크 `#000000`, 시스템 자동. 그라데이션·장식 오브 없음.
- **한 화면 접이식(아코디언) 설정:** 홈·120Hz·화질·실험·연결·정보의 긴 묶음을 접기/펼치기.
- **인앱 자동 업데이트:** `WaraGe/SmoothOS` GitHub Releases API 최신 버전 확인, 다운로드 진행률·재시도(최대 3회), 기존 APK 보존(`.prev`), `.sha256` 검증, 실행 시 팝업 ON/OFF.
- **진단 요약·로그 복사:** 모드(비루팅/루팅), `dumpsys oplus_vrr_service` 핵심(TouchIdle switch·mEnable·mTimeOut·mLowestRate·ConfigSource), `oplus_vrr_config.json` 키 존재 여부·값, 마운트 상태, 5개 주사율 설정값, 자동 재투표 통계, 버전·기기 정보. 시리얼·MAC·IP·와이파이 이름·이메일·토큰·긴 16진수·IMEI류는 자동 마스킹.
- **설정 백업/복원 JSON:** 테마·언어·업데이트 팝업·자동 재투표·쿨다운·주사율 설정값. 스키마·앱/패키지·필드별 타입·범위·제어문자·알 수 없는 필드·중복 키·길이(64KB)를 엄격히 검증하고 하나라도 틀리면 통째로 거부.
- **v0.0.2 보안·파서·UX 감사 수정:** 진단 마스킹에 PEM 개인키·lowerCamelCase/`snake_case` 비밀키·Bearer/Basic·Cookie/Set-Cookie·따옴표 비밀 값 추가, 백업 JSON의 음수·오버플로·제어문자(C0/C1)·서로게이트 거부와 이스케이프, 업데이트 태그 검증(`v`/`vv`/비문자열/`1e999`/초과 숫자 거부)·버전 비교 오버플로 방지·GitHub https 주소만 허용, 360dp 좁은 화면에서 버튼이 잘리지 않게 세로 배치.
- **v0.0.3 보안·파서·UX 감사:** 시스템 글꼴 배율 상한(본문/팝업 1.25×, 버튼/칩/입력 1.2×)과 모든 팝업의 순수 `#FFFFFF`/`#000000` 불투명 배경·높이 상한·스크롤 본문·하단 버튼 고정. 마스킹 확대(`X-API-Key`, `MY_SECRET_KEY`, `Authorization` 헤더, JWT, `github_pat_` 등), `dumpsys` 파서 유니코드 공백·부분 일치·서로게이트 정리, `parseActiveMode`/`serviceResult`/`parseDisplayDumpsys`/`News` 경계값 수정, 백업 JSON U+2028/U+2029 이스케이프.
- **v0.0.4 보안·파서·UI/UX 감사:** **ReDoS 전수 점검** — 42종의 100~200KB 적대 입력으로 `Vrr.mask`·`parseDumpsys`·`parseDisplayDumpsys`·`parseActiveMode`·`serviceResult`·`patch`/`parseBackup`·`News`·`Lang`이 모두 선형 시간(각 2초 미만, 전체 10초 미만)임을 회귀 테스트로 고정했습니다. 감사 중 **실제 결함 2건**을 발견해 고쳤습니다: ① 따옴표로 시작해 닫히지 않은 비밀값(`password="...`)에서 `Vrr.mask`의 정규식이 스택 오버플로(무한급 백트래킹) → possessive·비롤백 방식으로 선형화, ② `Vrr.serviceResult`가 `Result: Parcel(` 접두가 많은 입력에서 이차 시간 → `indexOf` 기반 선형 parse로 교체. **업데이트 안전성:** HttpURLConnection 자동 리다이렉트를 끄고 모든 리다이렉트를 GitHub 호스트 allowlist(`downloadUrl`)로 검사(최대 4회), `.part`/`.dl`/이전 버전 `.prev`·`.apk` 잔여 파일 정리, 수신기 `SharedPreferences`/`EXTRA_INTENT` null 방어. **UI:** 비활성 버튼 라벨의 남은 청록 회색을 순수 단색 팔레트로, 라이트 테마에서 안 보이던 흰 리플을 테마별 검정/흰 리플로, `Ui.Frames`의 청록 회색을 단색 계열로 정리. `Ui.dialog`·`Ui.fold`·`SmoothOsTileService`·`attachBaseContext` 1.25×/1.2× 상한과 버튼 줄바꿈을 재점검했습니다.
- **백업 JSON v0.0.4:** 선택 필드 `appRates`(패키지 allowlist, rateId 1/2/3/4/7만, 해제 0 금지, 최대 128개, 중복 키 거부, 정렬된 결정적 출력)를 추가했습니다. 이 필드가 없는 이전 백업도 빈 목록으로 그대로 복원됩니다.
- **확인·복구 명령 3종:** Windows CMD(`findstr`, 큰따옴표 안전), PowerShell, Shell — 원탭 복사.
- **출처·라이선스:** 앱 안에서 GPL-3.0, 출처 표시 예외, 함께 쓰는 소프트웨어 전문 보기.
- **아이콘:** 순수 블랙 배경 + 3겹 프레임 보간 모션 심볼 (adaptive icon `#000000` + foreground + legacy/round mipmaps).

---

## 설치와 사용

1. [Releases](https://github.com/WaraGe/SmoothOS/releases/latest)에서 `SmoothOS-0.2.0.apk`를 받아 설치합니다 (Android 12 이상, arm64). 원본과 패키지명이 달라 나란히 설치할 수 있습니다.
2. 보간을 쓰려면 앱의 **연결** 페이지에서 이 기기에 등록하거나(와이파이 + 무선 디버깅) 같은 기기의 adb로 연결합니다. 등록·자동 연결 방식은 원본 v0.25와 같고, **별도 Shizuku 앱은 필요 없습니다** (앱의 adb 셸 도우미가 같은 역할).
3. **120Hz** 페이지에서:
   - 상태 배지(임시 루팅/비루팅)와 TouchIdle·마운트·현재 주사율을 확인합니다.
   - 임시 루팅이면 **TouchIdle 해제 — 임시 루팅(su)** 접기를 열어 적용/복원을 누릅니다. 키 검사 결과가 먼저 보입니다.
   - 비루팅이면 **주사율 방어** 접기에서 120Hz 투표·자동 재투표·설정값을 사용합니다.
   - 비루팅이면 **앱별 주사율 지정 (비루팅)** 접기에서 고른 게임이나 직접 입력한 패키지에 120Hz/144Hz/90Hz/기본(해제)을 지정하고, 상단의 **실제 활성 모드**로 실제 적용을 확인합니다.
   - 120Hz 페이지 맨 위의 **저장한 앱 프리셋 다시 적용 (N개)** 버튼을 누르면 저장된 앱별 주사율을 재부팅 후 한 번에 다시 보냅니다.
   - 아래 접기들에서 게임 어시스턴트 안내, 진단, 명령 3종, 백업/복원, 테마·언어·업데이트, 출처를 볼 수 있습니다.

---

## 직접 빌드하기

필요한 도구: JDK 17, Android SDK(`platforms/android-35`, `build-tools/35.0.0`), Android NDK `r27c`, glslang `16.7`, Python 3(`numpy`, `Pillow`), C++ 컴파일러(g++ 또는 호환).

```bash
# 1) 셰이더와 측정 프로그램
python3 motion/android/build.py <ndk> <glslang> out/motion
# 2) 앱 APK (테스트 실행 포함)
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <열쇠.jks> <비밀번호.txt>
# 3) 유닛 테스트 (기기·SDK 불필요)
bash tools/test.sh
```

- 서명 열쇠와 비밀번호는 저장소 밖에 두세요. 이 저장소에는 키가 들어 있지 않습니다.
- `app/build.py`는 `aapt2 link --java gen`으로 `R.java`를 생성해 아이콘 리소스를 포함하고, 테스트(`NewsTest`, `VrrTest` 등)를 실행한 뒤 `out/app/fgcontrol.apk`를 만듭니다.
- 단위 테스트: 기존 `tools/test.sh`(속도/간격/옵션/정책/업데이트 목록/페어링/프레임 프로브 등) + 신규 `app/test/VrrTest.java`(JSON 패치·키 검사·dumpsys 파서·설정값 검증·명령 인젝션 방어·백업 스키마·자동 재투표 규칙·마스킹·6개 언어).

---

## 정직한 한계

- **실기기 미검증:** OPD2515 순정/임시 루팅에서 TouchIdle 해제, 소프트 리부팅 후 유지, `service call oplusscreenmode`의 shell 권한 동작, `settings put` 반영, 자동 재투표 효과, 게임 어시스턴트 우회 모두 실기기로 확인하지 않았습니다.
- **v0.0.2 미검증:** 앱별 주사율 지정(트랜잭션 12)의 shell 권한·실제 반영, `cmd display get-active-mode 0`의 셸 출력, `peak/min_refresh_rate=1` 전략의 효과, `service call` 반환값 해석은 OPD2515에서 확인하지 않았습니다.
- **v0.0.3 미검증:** 빠른 설정 타일 동작·라벨 표시, 지원 주사율 감지, `dumpsys display` 필터 출력, 전역 투표와 앱별 지정의 배타성, 글꼴 배율 상한과 새 대화상자 렌더링은 OPD2515에서 확인 전입니다. 타일은 앱이 마지막으로 보낸 투표만 기억합니다(자동 재투표·재부팅 상태는 별도).
- **v0.0.4 미검증:** 앱별 프리셋 원탭 재적용과 앱별 성공/거부 요약, `dumpsys SurfaceFlinger --timestats`의 `displayRefreshRate` 출력 형식, 업데이트 리다이렉트 allowlist 동작, 42종 ReDoS 회귀 테스트는 OPD2515 실기기에서 확인 전입니다.
- **v0.0.5 미검증:** 실제 표시 FPS 측정 UI([측정 시작]→[결과 보기]→[끄기])와 timestats `-enable`/`-disable` 동작·`displayRefreshRate` 출력 형식, 홈 화면 앱 바로가기 표시·동작, 재부팅 후 배너(`boot_id` 비교), 새 `fpsVerdict` 판정은 OPD2515 실기기에서 확인 전입니다.
- **v0.0.6 미검증:** 120Hz Doctor 카드의 7항목 분류·`먼저 할 일` 가이드·필터·마스킹 복사, 목록 검색(유니코드 공백 접기)과 프리셋 전체 초기화, ADFR(`adfr`) 표시는 OPD2515 실기기에서 확인 전입니다.
- **v0.0.7 미검증:** `?` 용어 설명 버튼·접이식 용어 카드 배치(360dp·태블릿 가로), `[현재 상태 확인 4줄 복사]`·`[Doctor 조치 필요 항목만 복사]`의 클립보드 내용과 PowerShell/CMD 실제 실행, `PRIORITY_MEMC` 우선순위 양보·140레벨 강제 잠금 주의 표시는 OPD2515·PC에서 확인 전입니다. 우선순위 표와 “잠금 성공 표시에도 실제 60Hz” 사례는 해외 보고입니다.
- **v0.0.8 미검증:** 백업 복원 Diff 미리보기 대화상자의 360dp·태블릿 가로 줄바꿈, 마지막 점검 시각 표시와 24시간 판정, What's New 배지 배치와 TalkBack 닫기 포커스 이동, 최고 미만 peak/min 안내 표시는 OPD2515에서 확인 전입니다. 90Hz 등 최고 미만 고정의 한계와 165Hz 유휴 33Hz 관찰은 해외 기기·앱 보고입니다.
- **v0.1.0 미검증:** 자동 재투표 백오프(1→2→4→8분·안정 60초 해제·시계 역행 처리)의 실기기 효과, 원탭 120Hz 상태 보고서 복사와 백오프 상태 줄·초기화 버튼의 360dp·태블릿 가로 줄바꿈·TalkBack, `lastRevoteHz` 표시는 OPD2515에서 확인 전입니다. 백오프는 보간 프로그램(Broker)이 도는 동안에만 적용되며, 앱을 다시 열거나 보간을 끄면 상태가 초기화됩니다.
- **v0.1.1 미검증:** Doctor 행 탭 다이얼로그(판정·근거·용어·복사 명령)의 360dp·태블릿 가로 레이아웃과 TalkBack, `[보고서 공유]`의 Android 공유 시트 동작·공유 대상 앱, 활성 모드 주의점 표시, 용어 2개 추가는 OPD2515 실기기에서 확인 전입니다.
- **v0.1.2 미검증:** 앱 필터 칩 3개(전체/지정됨/미지정·개수)와 `(미설치)` 표시, 0건 안내·초기화 버튼, Doctor 요약 배지·탭 전환의 360dp·태블릿 가로 레이아웃과 TalkBack, 배터리 온도(`ACTION_BATTERY_CHANGED` 스티키 브로드캐스트) 읽기와 40°C 발열 보호 주의 표시는 OPD2515 실기기에서 확인 전입니다. 배터리 온도를 못 읽으면 발열 주의를 표시하지 않으며, 발열 보호 주의는 배터리 온도만 보는 보수적 안내입니다. `(미설치)` 판정은 이름 없음만 미설치로 보고 제한·오류는 설치됨으로 보수 처리하며, 미설치 앱의 프리셋은 자동 삭제하지 않습니다.
- **v0.1.3 미검증:** `[미설치 프리셋 정리 (N개)]` 버튼·확인 창(최대 20개+외 N개)과 삭제 동작, 120Hz 페이지 상태 요약의 `배터리 XX.X°C` 줄·40°C 발열 캡션, 진단 요약·통합 보고서의 배터리 줄은 OPD2515 실기기에서 확인 전입니다. 배터리 온도를 못 읽으면 `미확인`으로 표시하며, 40°C 기준은 보수적 안내입니다. 미설치 판정은 이름 없음만 미설치로 보고 제한·오류는 설치됨으로 처리하며, 설치된 앱 프리셋·전역 투표·설정은 건드리지 않습니다.
- **v0.1.4 미검증:** `[과열 시 자동 재투표 일시 중단]` 토글·120Hz 페이지 상태 줄·Doctor 4번 행 문장·진단 요약·통합 보고서·백업 Diff의 360dp·태블릿 가로 줄바꿈과 TalkBack, sysfs `/sys/class/power_supply/battery/temp`의 adb shell 읽기 권한과 실제 40°C 이상 일시 중단·38°C 이하 재개 동작은 OPD2515 실기기에서 확인 전입니다. 40.0°C/38.0°C는 보수적 기준이며 온도를 못 읽으면 멈추지 않습니다. 앱 표시는 Broker `STATUS.thermalPaused`(미연결 시 앱 배터리 읽기 기준)를 씁니다. v0.1.5: `dumpsys battery` 폴백 출력 형식(`temperature: NNN`)과 asks 스레드 비동기 읽기, 배터리 줄·진단 요약·통합 보고서·Doctor 4번 행의 읽기 출처 표시와 360dp·태블릿 가로 줄바꿈·TalkBack, Glossary 우선순위 참고표 대화상자 높이·줄바꿈은 OPD2515 실기기에서 확인 전입니다. sysfs와 dumpsys 모두 실패하면 배터리 온도는 미확인으로 남고 발열 일시 중단은 걸리지 않습니다.
- **v0.1.6 미검증:** 이벤트 타임라인(최대 12건·동일 상태 중복 방지)·정렬 칩 3개·재부팅 배너 안내의 360dp/태블릿 가로 레이아웃과 TalkBack, 실제 투표·자동 재투표·발열 일시 중단 진입/재개·활성 모드 변화 기록은 OPD2515 실기기에서 확인 전입니다. 타임라인은 앱이 열려 있거나 진단이 실행되는 동안 관찰한 전환만 기록하며, 같은 상태가 이어지면 시각만 갱신하고 12건을 넘으면 오래된 것부터 지웁니다. 부팅 직후 재시도 주의는 해외 ColorOS 17 포팅 관찰을 옮긴 것입니다.
- **v0.1.7 미검증:** `[이벤트 비우기 (N건)]` 버튼·확인 창의 360dp/태블릿 가로 줄바꿈과 TalkBack, 실제 지우기 동작(점검 이력·프리셋·설정 유지 포함)은 OPD2515 실기기에서 확인 전입니다. `News.read` 최적화는 출력 동등성 35,438건 비교와 JVM 성능 측정으로 확인했으며, 새 마스킹 패턴(Teams 웹훅·Square·Sentry·GitLab 배포 토큰·Airtable PAT)이 실제 기기 진단 문자열에서 오탐/누락이 없는지는 기기에서 확인하지 않았습니다. 다중 기기 `-s <시리얼>` 안내도 문서 관찰을 옮긴 것입니다.
- **v0.1.8 미검증:** 시리얼 입력칸·오류 안내문·`-s`가 붙은 명령의 360dp/태블릿 가로 줄바꿈과 TalkBack, 실제 PC에서 여러 기기 중 대상 선택과 복사 실행은 OPD2515·PC에서 확인 전입니다. 시리얼 allowlist·`withAdbSerial`·`maskBizNumbers` 동등성 41,771건과 6ms 계측은 PC JVM 결과이며 기기 ART 성능은 별도 측정하지 않았습니다. 새 마스킹 패턴과 `overridePeakRefreshRateIfNeed` 안내는 합성 입력·문서 관찰 기반입니다.
- **v0.2.0 미검증:** SmoothEngine 3(상류 엔진 3 셰이더·플랜)의 실제 화질·GPU 시간(상류 PC 측정 +0.3~0.5ms/프레임)은 OPD2515에서 측정하지 않았습니다. `Vrr.mask` 가드 동등성 27,310건과 약 31ms→약 2.5ms는 PC JVM 결과이며 기기 ART 속도는 별도 측정하지 않았습니다. API 31 정적 검사는 android-35 `api-versions.xml` 기준 컴파일 클래스 참조 대조이고 Android 12/12L 실기기·에뮬레이터에서 실행하지 않았습니다. 새 마스킹 패턴·SmoothEngine 표시는 합성 입력·JVM 기준입니다.
- **v0.1.9 미검증:** 시리얼 `[지우기]` 버튼·한 줄 배치의 360dp/태블릿 가로 줄바꿈과 TalkBack, 실제 탭 동작은 OPD2515 실기기에서 확인 전입니다. `sortApps` 동등성 40,000건과 약 20ms→약 3ms는 PC JVM 결과이며 기기 ART 속도는 별도로 측정하지 않았습니다. API 33 호환성 수정은 코드·컴파일·클래스 메서드 대조 기준이고 Android 12/12L 실기기·에뮬레이터에서 실행하지 않았습니다. 새 마스킹 패턴과 상류 엔진 3 안내는 합성 입력·Releases 페이지 관찰 기반입니다.
- **v0.0.9 미검증:** 변화 경고 배지·최근 점검 변화 이력 카드·이력 비우기 확인 창의 360dp·태블릿 가로 줄바꿈과 TalkBack, 비루팅 체크 3가지·자동 재투표 주의문 표시, 8KB 경계 복구 동작은 OPD2515 실기기에서 확인 전입니다. 스냅샷은 앱이 진단을 완료했을 때만 기록되며, 비루팅·`dumpsys` 실패 시 `mount`·`TouchIdle`은 미상으로 남아 변화 비교에서 빠집니다.
- **비루팅:** TouchIdle JSON 자체는 끌 수 없습니다. `force_pad_floor_fps`는 유휴 하한을 최대 60Hz까지만 올립니다. ColorOS 17은 `peak_refresh_rate`/`min_refresh_rate`를 덮어쓸 수 있습니다.
- **임시 루팅:** 완전 재부팅하면 bind-mount가 풀려 순정으로 돌아갑니다. 소프트 리부팅 중에는 화면이 10~20초 꺼질 수 있습니다. 키가 하나라도 없으면 적용을 거부합니다.
- **업데이트:** GitHub API를 인증 없이 호출하므로 요청이 많으면 일시적으로 403이 날 수 있습니다(재시도 안내).
- **PC 설치 도구:** 이 릴리스에는 APK만 포함합니다. 원본의 Windows 설치 도구는 들어 있지 않습니다.

---

## 사용자 확인 기기 (원본 피드백 도구 호환)

<!-- 사용자 확인 시작: tools/feedback/devices.py -->
| 기기 | 칩 | Android | 확인한 버전 | 제보 |
|---|---|---|---|---|
<!-- 사용자 확인 끝 -->

SmoothOS는 아직 OPD2515 실기기 확인 전이라 비어 있습니다. 원본 피드백 도구(`tools/feedback/devices.py`)가 이 표를 읽고 씁니다.

---

## 출처와 라이선스

- **원본:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25** (2026-12-28 엔진 3, `engine-3` 브랜치) 및 원본 소스. Copyright the original author and contributors. 내장 엔진 표시 이름은 SmoothEngine 3이며, 상류 저작자·출처·라이선스(GPL-3.0-or-later + 출처 표시 예외)는 그대로 유지합니다.
- **라이선스:** **GPL-3.0-or-later** ([LICENSE](LICENSE)) + **출처 표시 예외** ([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)). 함께 쓰는 소프트웨어는 [THIRD_PARTY.md](THIRD_PARTY.md). 보증은 없습니다.
- **SmoothOS 수정 내용:**
  - v0.0.2: 비루팅 앱별 주사율 지정(`oplusscreenmode` 12), 실제 활성 모드 검증(`cmd display get-active-mode 0`), `service call` 반환값 해석, 최고 주사율 특수값 1 전략, 360dp 버튼 세로 배치, 마스킹·백업 JSON·업데이트 태그 감사 수정.
  - v0.0.3: 빠른 설정 120Hz 투표 타일(`SmoothOsTileService`), 지원 주사율 자동 감지와 미지원 칩 비활성 표시, `dumpsys display` 진단, 글꼴 배율 상한·순수 단색 대화상자 감사, 마스킹·파서 강화.
  - v0.0.4: 앱별 주사율 프리셋 영속 저장·120Hz 페이지 상단 원탭 재적용(앱별 성공/거부 요약, 전역 투표 경고), 백업 JSON `appRates` 선택 필드(최대 128개 검증), SurfaceFlinger timestats 표시 주사율 진단과 명령 3탭 보강, 업데이트 5초 재시도·실패 이유 진단·리다이렉트 allowlist·임시 파일 정리, ReDoS 선형화(따옴표 비밀값 정규식·serviceResult)와 회귀 테스트, 단색 팔레트 정리.
  - v0.0.5: 120Hz 페이지 실제 표시 FPS 측정 UI(timestats 시작·결과 보기·끄기, 투표·활성 모드·실제 표시 FPS 3자 대조·판정), 홈 화면 앱 바로가기 3종, 새 권한 없이 `boot_id` 비교로 띄우는 재부팅 후 프리셋 재적용 배너(기본 OFF), `exec`/`Broker.shell`/`ask` 스트림·타임아웃·stderr·바쁨 잠금 감사 수정, timestats 소수 경계·JSON 1MB 상한·`force_pad_floor_fps` 내보내기 정규화, `Update.follow` 연결 해제 누수 수정.
  - v0.0.6: 120Hz Doctor 원탭 상태 점검 카드(7항목 신호등·먼저 할 일·전체/조치 필요 필터·마스킹 복사), 앱별 프리셋 목록 검색·전체 초기화, ADFR 표시, 시계 역행·서로게이트·마스킹 누락·진단 잠금·브로커 누수 감사 수정.
  - v0.0.7: 쉬운 용어 설명(? 버튼·6개 언어·한 줄 핵심+주의), Doctor 조치 필요 항목·현재 상태 4줄 맞춤 ADB 스크립트(복사 전용·비루팅/su 분리·allowlist 검증), PRIORITY_MEMC 우선순위 주의, 마스킹·잠금·UI 감사 수정.
  - v0.0.8: 백업 복원 Diff 미리보기·마지막 점검 시각·24시간 다시 확인 권장·1회성 What's New 배지, 최고 미만 설정 키 주의, 1MiB·versionCode 검증과 마스킹·브로커·기록 감사 수정.
  - v0.1.0: 자동 재투표 지수 백오프(1→2→4→8분·안정 60초 해제·수동 투표/초기화·시계 역행 안전), 원탭 120Hz 상태 보고서 복사, 직후 주사율 진단 기록(자체 발굴), 마스킹·테스트 토큰·UI 감사 수정.
  - v0.1.1: Doctor 행별 원탭 상세/조치 다이얼로그(판정·근거·용어·복사 전용 명령), 보고서 공유(ACTION_SEND·마스킹·새 권한 없음), 용어 2개 추가(보간 도우미/임시 루팅·활성 모드), 활성 모드 주의점(자체 발굴), 감사 수정.
  - v0.1.2: 앱별 프리셋 필터 칩(전체/지정됨/미지정·개수·미설치 표시), 0건 원인 안내·초기화, Doctor 요약 배지·필터 개수 연동, 배터리 40°C 발열 보호 주의점(자체 발굴), 감사 수정(첫 빌드 Doctor 필터 크래시·NaN·이력 경합·60Hz 최대값·체크섬·단조 시계·마스킹).
  - v0.1.3: 미설치 앱 프리셋만 일괄 정리(확인 창·최대 20개+외 N개, 설치된 프리셋·전역 투표·설정 유지), 120Hz 페이지·진단·통합 보고서의 배터리 XX.X°C 한 줄과 40°C 발열 보호 캡션(자체 발굴), 감사 수정(이모지 서로게이트 쌍 보존·마스킹 확대·타일 경합·바로가기 반환값·표시 상태 부분 갱신·가져오기 정제·Error 시 busy 고착·Broker 가시성).
  - v0.1.4: 과열 시 자동 재투표 일시 중단 토글(기본 OFF·40.0/38.0°C 히스테리시스·수동 투표 항상 허용·온도 미확인 시 멈추지 않음), Broker sysfs 배터리 온도 읽기와 STATUS thermalPaused, 120Hz 페이지·Doctor 4번 행·진단·통합 보고서·백업 JSON/Diff 반영, 감사 수정(Broker tell 고착·appops 누수, act/reread/applyBackup 고착, Slack 웹훅·GitLab 러너 토큰·X Bearer 마스킹, JSON 선행 0).
  - v0.1.5: Broker의 dumpsys battery 배터리 온도 폴백(Vrr.parseDumpsysBatteryTemp)과 읽기 출처(sysfs/dumpsys/broadcast) 표시, ColorOS 주사율 우선순위 참고표(Glossary·Doctor 4번 행, 6개 언어), OTA 주의 문구(자체 발굴), 감사 수정(parseActiveMode 폴백 키 단어 경계, 마스킹 누락 GOCSPX-·Shopify·Figma·Postman·Vault hvs.·age 키).
  - v0.1.6: 최근 상태 전환 이벤트 타임라인(로컬 최대 12건·중복 방지·진단 카드/보고서/진단 요약·Vrr.mask), 앱별 프리셋 정렬 칩(이름순/주사율순/미설치 아래로, Vrr.sortApps), 부팅 직후 재시도 안내(자체 발굴), Vrr.mask 필요 조건 가드 최적화(적대 입력 최대 ~310ms→수십 ms)·ReDoS 7.6s→1.3s, 감사 수정(exportBackup 테마·언어 검증, parseHistory/parseEvents 스키마 거부, Broker 배터리 폴백 세대 경합).
  - v0.1.7: 최근 상태 전환 이벤트 `[이벤트 비우기 (N건)]`(개수 표시 불투명 확인 창, eventTimeline만 삭제), `News.read` 정규식 없는 선형 파싱(2만 줄 적대 입력 ~80ms→수 ms, 출력 동등 35,438건 0차이), Vrr.mask 추가(Square·Sentry·GitLab 배포 토큰·Airtable PAT·Teams 웹훅), clipCodePoints 외톨이 서로게이트·이벤트 기준선 EV_LOCK·MainActivity 스레드 시작 가드 감사 수정, 다중 기기 adb `-s <시리얼>` 안내(자체 발굴).
  - v0.1.8: 확인·복구 명령 접이식에 선택형 기기 시리얼(-s) 입력칸(엄격 allowlist, 3탭·상태 확인·Doctor 조치·행별 명령에 자동 반영, 잘못된 값은 오류만 표시, Vrr.cleanSerial/withAdbSerial), Vrr.mask 사업자등록번호 선형 스캔과 문자 존재/연속 길이/전화 모양 가드(적대 입력 약 55ms→약 6~15ms, 이전 구현과 41,771건 0차이), 자체 발굴(dsk66625 overridePeakRefreshRateIfNeed 안내), 감사 수정(looksLikeInjection 다중 줄바꿈, clip/clipCodePoints 외톨이 로우 서로게이트, Broker 스레드 시작 가드, ColorOs.clearPresets null 가드, Vrr.mask glptt-/glsoat-·PlanetScale·Brevo xkeysib-).
  - v0.2.0: 내장 엔진을 상류 2026-12-28 엔진 3 소스로 업데이트(SmoothEngine 3, GPL-3.0-or-later + 출처 예외 유지), API 31 정적 검사(tools/api_check.py) 추가와 live API 33 호출 리플렉션 정리, Vrr.mask 키워드:값 선형 가드(적대 입력 약 31ms→약 2.5ms, 27,310건 0차이), 출처·라이선스/진단/통합 보고서에 SmoothEngine 표시, 감사 수정(Supabase secret key·Neon·Databricks PAT·Hugging Face org·Grafana eyJrIjoi 패턴, ColorOs.exec 인터럽트 플래그).
  - v0.1.9: 확인·복구 명령 시리얼 [지우기] 컴팩트 버튼(Vrr.hasSerialToClear), Vrr.sortApps 정렬 키 사전 계산(Schwartzian transform, 이전 구현과 40,000건 0차이, PC JVM 적대 입력 약 20ms→약 3ms), 자체 발굴(qoqoqi 0.25 배포 파일만 엔진 3 교체 안내), 감사 수정(Android 12/12L API 33 메서드 호환, Broker.ask 자식 누수, Vrr.mask New Relic·Grafana·SonarQube·RubyGems·Pinecone·Netlify·Azure AccountKey/Subscription-Key).
  - v0.0.9: Doctor 상태 변화 감지·최근 점검 변화 이력(최대 16건·8KB 안전 복구·이력 비우기), 비루팅 실전 체크 3가지, 자동 재투표 주의(자체 발굴), JSON 파서·마스킹·업데이트·브로커 감사 수정.
  - 패키지명 `local.fg.control` → `dev.warage.smoothos`, 앱 이름 SmoothOS, 버전 0.1.4(versionCode 14), 새 런처 아이콘(adaptive + legacy + round).
  - ColorOS 17 TouchIdle 해제: `oplus_vrr_config.json` 키 검사·비파괴 사본 패치·`nsenter -t 1 -m mount --bind`·소프트 리부팅·원탭 `umount` 복원·진단.
  - 비루팅 주사율 방어: 120Hz 투표, 보간 중 자동 재투표(쿨다운/배터리/횟수 제한), 5개 주사율 설정 읽기·적용·원상복구, 게임 어시스턴트 안내.
  - 6개 언어 추가 UI, 순수 화이트/블랙 테마(시스템/라이트/다크), 아코디언 설정, WaraGe/SmoothOS 자동 업데이트(진행률·재시도·기존 APK 보존·sha256), 진단 마스킹, 설정 백업/복원 JSON, CMD/PowerShell/Shell 명령 도우미.
- **참고한 외부 자료:** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) (ColorOS 17 `TouchIdle` 키·`dumpsys oplus_vrr_service` 확인법), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) 및 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) (`force_pad_floor_fps` 의미, `oplusscreenmode` 투표, ColorOS 설정 한계). 이들의 코드는 셰이더·엔진에 들어 있지 않습니다.
- **추가 참고 자료 (v0.0.2):** [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) (빌드별 `IOplusScreenMode` 트랜잭션 표·`requestRefreshRateWithToken`·`setAppOverrideRefreshRate` 권한), [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) (`peak_refresh_rate`/`min_refresh_rate=1` 최고 주사율 특수값과 앱별 지정). 이들의 코드는 들어 있지 않습니다 · [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya).
- **추가 참고 자료 (v0.0.4):** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)의 `dumpsys SurfaceFlinger --timestats` 검증 절차(`displayRefreshRate`), [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)의 SurfaceFlinger 기반 주사율 감시, [FloppyPuff/Framely](https://github.com/FloppyPuff/Framely)의 ColorOS 17 `oplusscreenmode` 무토큰 투표·앱별 지정 동작 설명, 원본 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25(업데이트 확인 5초 재시도·실패 이유 기록). 원리는 참고만 하고 코드는 복사하지 않았습니다.
- **추가 참고 자료 (v0.0.5):** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)의 timestats 실측(터치 중 120 fps → 손 뗀 뒤 15초 60 fps, 이때 투표를 보내도 60 유지), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)의 `force_pad_floor_fps` 스위치 의미(0=50Hz, 0이 아닌 모든 값=60Hz)와 유지 한계, [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)의 60Hz 미제공 이유. 원리만 참고했고 코드는 복사하지 않았습니다.
- **추가 참고 자료 (v0.1.9):** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) v0.25(2026-12-27 공개, 2026-12-28 배포 파일만 엔진 3으로 교체 — 앱 버전·이름은 그대로).
- **추가 참고 자료 (v0.2.0):** [qoqoqi/android-frame-interpolation engine-3](https://github.com/qoqoqi/android-frame-interpolation/releases/tag/engine-3) 및 [`engine-3` 소스 브랜치](https://github.com/qoqoqi/android-frame-interpolation/tree/engine-3) — 2026-12-28 엔진 3 소스(셰이더·플랜)를 GPL-3.0-or-later + `LICENSE-EXCEPTION.md`에 따라 반영하고 SmoothEngine 3으로 표시합니다.
- **소스:** [github.com/WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS) · 원본 [github.com/qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)

Android, OPPO, OPPO Pad Mini, ColorOS 등 제품 이름은 각 소유자의 상표이며, 이 프로젝트는 해당 회사와 관계가 없습니다.
