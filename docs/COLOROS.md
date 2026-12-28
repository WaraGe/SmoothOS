# ColorOS 17 (OPD2515) 120Hz · TouchIdle 메모

이 문서는 SmoothOS v0.0.8이 ColorOS 17.0.1.201 (OPPO Pad Mini OPD2515)의 터치 유휴(TouchIdle, OTI) 주사율 강등과 비루팅 주사율 제어를 다루는 방법과 한계를 정리합니다. **OPD2515 실기기(순정/임시 루팅)에서는 아직 검증하지 않았고, 공개 자료와 코드·JVM 테스트만 근거로 합니다.** 해외 ColorOS 17 실측 자료(OnePlus 15T/15 등)에서 확인된 동작은 그렇다고 적고, OPD2515에서 같다고 단정하지 않습니다.

## 문제

- ColorOS 17의 VRR 서비스(`oplus_vrr_service`)는 일정 시간(보고된 값 `mTimeOut=3500` ms) 동안 터치가 없으면 **TouchIdle** 정책으로 주사율을 낮춥니다.
  - HW 전략: 패널 모드 자체를 60Hz로 내림.
  - SW 전략: 패널은 120Hz로 두고 **그리기(렌더) 속도만 60Hz로 내림** → 프레임 보간이 새 그림을 넣을 자리가 없어 멈춘 것처럼 보임.
- 정책 값은 `/my_product/etc/oplus_vrr_config.json`의 `touch_idle`, `hw_enable`, `sw_enable`, `touch_frame_change` 등에서 읽습니다.
- 이 JSON은 `system_server`가 **부팅/소프트 리부팅 때 한 번** 읽으므로 실행 중에 파일만 바꿔서는 효과가 없습니다.
- `service call oplusscreenmode 4 i32 1 i32 3`은 `OplusDisplayModeService`에 120Hz 투표(rateId 3)를 넣는 명령입니다. 해제는 `i32 0 i32 3`입니다. 이 투표는 우선순위 `PRIORITY_MEMC`(70)로 들어가 일반 창 요청(0)을 덮지만, 발열(80)·전환 애니메이션(90)·AOD(121)·지문(130)에는 양보합니다.

## 임시 루팅(su) 적용 흐름

1. (마운트되어 있지 않으면) `cat /my_product/etc/oplus_vrr_config.json`으로 산출 파일을 읽어 `/data/local/tmp/smoothos/oplus_vrr_config.original.json`에 백업.
2. `Vrr.patch()`가 전체 JSON을 파싱하고 **최상위 키 네 개**(`touch_idle`, `hw_enable`, `sw_enable`, `touch_frame_change`)가 모두 존재하며 boolean인지 검사합니다. 하나라도 없거나 타입이 다르면 `missing:...` / `not_boolean:...`로 중단합니다.
3. true인 리터럴만 `false`로 치환합니다(다른 바이트·공백·키 순서·문자열 내용은 그대로).
4. root 셸에서:
   ```sh
   nsenter -t 1 -m mount --bind /data/local/tmp/smoothos/oplus_vrr_config.smoothos.json /my_product/etc/oplus_vrr_config.json
   ```
   사본은 `chmod 644`, `chown root:root`, `chcon u:object_r:system_file:s0`(가능한 경우)로 맞춥니다.
5. `nsenter -t 1 -m cat /my_product/etc/oplus_vrr_config.json`으로 되읽어 네 키가 모두 `false`인지 확인합니다.
6. `setprop ctl.restart zygote`로 소프트 리부팅하여 `system_server`가 패치된 값을 다시 읽게 합니다.
7. **원탭 복원:** `nsenter -t 1 -m umount /my_product/etc/oplus_vrr_config.json` 후 마운트가 사라졌는지 확인하고 소프트 리부팅합니다.
8. **콜드 리부팅** 시 마운트가 자동으로 사라져 순정으로 돌아옵니다. 원본 파일은 수정되지 않습니다.

> 주의: 임시 루팅(Shark-en 등)과 KernelSU의 SmoothOS 허용이 필요합니다. `su`가 없으면 앱은 이 기능을 비활성화합니다.

## 비루팅(순정) 방어

| 기능 | 명령/키 | 비고 |
|---|---|---|
| 120Hz 투표 | `service call oplusscreenmode 4 i32 1 i32 3` | 보간 도우미(Broker, uid 2000)가 연결되면 루트 없이 실행 |
| 투표 해제 | `service call oplusscreenmode 4 i32 0 i32 3` | |
| **앱별 주사율 (v0.0.2)** | `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>` | ColorOS 17 `requestGameRefreshRate`, `rateId` 1=90·2=60·3=120·4=144·7=165, `0`=해제. 메모리 상태(재부팅 초기화) |
| **실제 활성 모드 (v0.0.2)** | `cmd display get-active-mode 0` | `Mode ID: 5, Resolution: 1216x2640, Refresh Rate: 165.00 Hz` 형식 파싱 |
| **최고 주사율 특수값 1 (v0.0.2)** | `peak_refresh_rate=1` / `min_refresh_rate=1` | 일부 ColorOS 16/17 기종의 최고 주사율 특수값. 기본 OFF, 원래값 백업·복원 |
| 자동 재투표 | `Broker.maybeRevote()` | 보간 중 현재 주사율 < 최대의 75%, 쿨다운 10/20/60/120초, 배터리 <15%(충전 제외) 중지, 10분 8회 제한 |
| 유휴 하한 | `settings put global force_pad_floor_fps 0\|60` | 0=50Hz, 60=60Hz. **최대 60Hz까지만 올라감** |
| 상한/하한/고정 | `settings put system peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate` | 0~165, 0=해제. ColorOS 17이 `peak_refresh_rate`를 120.00001로, `min>60`을 0으로 되돌릴 수 있음(보고). 120Hz 투표 뒤에는 ColorOS가 `overridePeakRefreshRateIfNeed()`로 peak를 투표값에 맞춰 자동으로 올림 |
| 고급 설정 | `settings put secure oplus_customize_screen_refresh_rate` | 0 자동, 1 90, 2 60, 3 120(최대 7) |
| 게임 어시스턴트 | `com.oplus.games` 실행 | 게임 추가 + 게임별 주사율/성능 모드 최고 — **미검증 커뮤니티 제보** |

- 값을 쓸 때는 `Vrr.validSettingValue`/`validStoredValue`로 키·타입·범위를 검사하고, `ProcessBuilder`에 argv 배열로 전달합니다(셸 미사용 → 명령 주입 불가). su 경로는 검증된 토큰만 `shQuote`로 감쌉니다.
- 처음 적용할 때 기기의 원래값을 `SharedPreferences`에 저장하고 ‘원래값 복원’으로 되돌립니다.

## 앱별 주사율 지정 (비루팅, ColorOS 17 실측 자료 기반)

OnePlus 15T(ColorOS 17.0.1.200)에서 실측된 `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot`의 방식을 따릅니다.

- `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>` — `OplusDisplayModeService`의 트랜잭션 12 `requestGameRefreshRate(String, int)`.
- `rateId`는 Hz 순서가 아닙니다: **1=90Hz, 2=60Hz, 3=120Hz, 4=144Hz, 7=165Hz**, `0`을 보내면 그 앱의 지정이 해제됩니다.
- 패키지명은 `Vrr.validPackage()`로 검사합니다: `^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z0-9_]+)+$`, 최대 128자. 공백·세미콜론·따옴표·슬래시·`$`·백틱·줄바꿈·NUL·비ASCII·선행 숫자는 모두 거부하고, `ProcessBuilder` argv 배열로 실행합니다.
- 이 지정은 시스템 **메모리 상태**(`mOifaceRequestedRates`)라 재부팅하면 사라집니다. 앱은 “마지막으로 보낸 지정(재부팅 시 시스템에서 초기화)”이라고 표시합니다.
- 트랜잭션 번호는 빌드마다 달라질 수 있습니다(예: OnePlus 15 기준 12, Nord 6은 11로 이동 보고). 실패하면 앱이 오류를 그대로 보여 줍니다.
- `setAppOverrideRefreshRate`(트랜잭션 25)는 `oplus.permission.OPLUS_COMPONENT_SAFE` 권한을 요구해 adb 셸로는 호출할 수 없으므로 시도하지 않습니다.
- OPD2515(최대 120Hz 패널)에서는 144Hz·165Hz 지정이 120Hz로 제한되거나 무시될 수 있습니다.

## 실제 활성 모드 검증 (v0.0.2)

- `cmd display get-active-mode 0`의 결과(`Mode ID: X, Resolution: WxH, Refresh Rate: N.NN Hz`)를 `Vrr.parseActiveMode()`로 파싱해 **`120.00 Hz (Mode ID 1) 1680x2520`**처럼 표시합니다.
- **투표 결과와 실제 활성 주사율을 분리**합니다: “120Hz 투표 보냄 ≠ 실제 120Hz 적용됨”. 투표·앱별 지정·설정 적용 직후 자동으로 다시 읽고, 진단 요약에도 넣습니다.
- `service call`의 반환값(`Result: Parcel( 00000000 00000001 '........')`의 둘째 32비트 워드)을 `Vrr.serviceResult()`로 읽어 “시스템이 요청을 받아들임(1)/거부함(0)”을 함께 표시합니다. (v0.0.2 자체 발굴 개선)

## 최고 주사율 특수값 1 전략 (v0.0.2, 기본 OFF)

- `Kangmori/Hz120Switch`에 따르면 일부 ColorOS 16/17 기종에서 `peak_refresh_rate=1`, `min_refresh_rate=1`이 “최고 주사율 고정” 특수값으로 동작합니다.
- 앱은 이 값을 켤 때 기존 `peak_refresh_rate`/`min_refresh_rate`를 먼저 백업하고, 켠 뒤 `cmd display get-active-mode 0`로 실제 활성 모드를 읽어 보여 줍니다. 끄면 백업한 원래값만 복원합니다.
- 다만 ColorOS 17의 `OplusRefreshRatePolicyImpl$SettingsObserver`가 `peak_refresh_rate`를 `120.00001`로, `min_refresh_rate`가 60을 넘으면 `0`으로 되돌린다는 보고가 있어 기기에 따라 효과가 없을 수 있습니다.

## 찾아본 것 · 주의사항 (v0.0.2)

- `OplusRefreshRateCore` 투표 우선순위(OnePlus 15T/ColorOS 17 분석): `PRIORITY_WINDOW_REQUEST` 0 < `PRIORITY_MEMC` 70(전역 투표 `requestRefreshRate`) < `PRIORITY_HIGH_TEMPERATURE` 80 < `PRIORITY_START_ANIMATION_BOOST` 90 < `PRIORITY_LOWRATE_DISPLAY` 110 < `PRIORITY_AOD` 121 < `PRIORITY_FOD_SHOW` 130 < `PRIORITY_RATING_TEST` 140. 앱 전환 애니메이션 때 잠깐 120Hz로 보였다가 돌아오는 것은 우선순위 90 때문입니다.
- `requestRefreshRateWithToken(Z, I, IBinder)`(트랜잭션 13)은 Android 17 OnePlus 15(OxygenOS) 빌드에 존재하고 우선순위 70에 투표하지만, 토큰이 호출자 종료에 묶여 있어 짧게 끝나는 `service call` 셸에서는 안정적이지 않아 사용하지 않습니다.
- `service call`로 투표하면 `overridePeakRefreshRateIfNeed()`가 `peak_refresh_rate`를 투표값에 맞춰 자동으로 올리므로, 투표 뒤에 `peak_refresh_rate`를 손으로 고칠 필요가 없습니다.
- ColorOS 17의 `refresh_rate_config.xml` 기본 상한(`maxrefreshsettings="3"`)은 120Hz이고, `oplus_customize_screen_refresh_rate`가 7이어도 정책이 3으로 되돌립니다. OPD2515는 패널 자체가 최대 120Hz입니다.

## 빠른 설정 타일 · 지원 주사율 · dumpsys display 진단 (v0.0.3)

- **빠른 설정 타일 (`SmoothOsTileService`):** 알림창을 내려 1탭으로 전역 120Hz 투표(`service call oplusscreenmode 4 i32 1 i32 3`)를 켜고 끕니다. 상태 라벨은 `SmoothOS 120Hz 투표됨` / `SmoothOS 기본` / `SmoothOS 브로커 필요`이고, 보조 문구로 `투표 ≠ 실제 120Hz 고정`을 항상 보여 줍니다. 투표는 잠금이 아니며 TouchIdle·발열·AOD가 우선합니다. 브로커(보간 도우미)가 없고 임시 루팅도 없으면 크래시 없이 앱을 열어 연결을 안내합니다. 앱의 120Hz 투표 버튼과 `voteOn` 설정을 공유합니다.
  - 타일은 **앱이 마지막으로 보낸 투표 성공 상태**만 기억합니다(시스템에 투표 상태를 조회할 공개 API가 없음). 재부팅하면 `SmoothOS 기본`으로 돌아가고, 자동 재투표(Broker)가 보낸 투표는 타일에 별도로 반영되지 않습니다.
  - 벤치마크: `Kangmori/Hz120Switch`의 타일(기기 최고 지원 주사율 사용), `TingYuNya/SmoothNya`의 실기기 검증·정직한 상태 표시 철학.
- **지원 주사율 자동 감지 (`Display.getSupportedModes()`):** 120Hz 페이지 상단에 `지원 주사율: 60 / 90 / 120 Hz (최대 120 Hz)`를 보여 줍니다. 앱별 지정 칩은 `Vrr.ladderSupported()`/`ladderUnsupported()`로 구성해, OPD2515(최대 120Hz)처럼 144/165Hz 모드가 없는 기기에서는 `120Hz / 90Hz / 기본(해제)`만 활성이고 `165Hz / 144Hz (미지원 가능)` 칩은 비활성(회색)입니다. 기본 선택은 최고 지원 주사율이고, 지원 목록을 읽지 못했을 때만 예전 `120 / 144 / 90` 칩을 그대로 보여 줍니다.
- **`dumpsys display` 진단 (`mActiveModeId` · `PRIORITY_*`):** `Vrr.parseDisplayDumpsys()`가 `mActiveModeId=1`, `mDefaultModeId`, `PRIORITY_* -> ...` 줄을 파싱해 진단 요약에 추가합니다. 값은 제어문자 제거·공백 정리·120자 제한을 거치고 우선순위 이름은 중복을 버리며 최대 16개만 남깁니다. `Macyear/oplus_vrr_120hz-lock`의 실제 `dumpsys display` 예시(`PRIORITY_APP_REQUEST_BASE_MODE_REFRESH_RATE -> BaseModeRefreshRateVote{ mAppRequestBaseModeRefreshRate=120.00001 }`, `mActiveModeId=1`)를 형식 근거로 삼았습니다. 출력은 고정 필터(`dumpsys display | grep -E 'mActiveModeId|mDefaultModeId|PRIORITY_'`)로 작게 받습니다.
- **전역 투표와 앱별 지정의 상호 배타 (자체 발굴):** `Kangmori/Hz120Switch`는 “전역 잠금이 켜져 있으면 앱별 지정이 효과가 없다”고 적고 있습니다. v0.0.3은 전역 120Hz 투표가 켜져 있는 동안 앱별 지정 접기에 경고를 표시하고 진단 요약에도 기록합니다(자동으로 투표를 끄지는 않음).
- **`TouchIdle switch` vs `TouchIdleBean.mEnable` (자체 발굴):** `Macyear/oplus_vrr_120hz-lock` FAQ에 따르면 `dumpsys oplus_vrr_service`의 `TouchIdle switch: true`는 기기 능력 표시이고 실제 스위치는 `TouchIdleBean.mEnable`입니다. 앱은 mEnable을 우선 표시하며, 이 구분을 테스트로 고정했습니다.
- **글꼴 배율·대화상자 감사:** Activity에서 시스템 글꼴 배율을 1.25×로 상한(본문/팝업 1.25×, 버튼/칩/입력 1.2×), 모든 팝업은 순수 `#FFFFFF`/`#000000` 불투명 배경·높이 상한(화면 55%)·스크롤 본문·하단 버튼 고정입니다.

## 앱별 주사율 프리셋 영속 저장 · 원탭 재적용 · timestats (v0.0.4)

- **프리셋 저장:** 앱별 주사율 지정(`service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`)은 시스템 메모리(`mOifaceRequestedRates`)라 재부팅하면 사라집니다. SmoothOS는 마지막으로 시스템이 받아들인(또는 반환값을 읽지 못한) 지정을 `appRate.<pkg>`로 `SharedPreferences`에 저장하고, 백업 JSON의 선택 필드 `appRates`에도 넣습니다(패키지 allowlist, rateId 1=90·2=60·3=120·4=144·7=165만, 해제 0은 저장하지 않음, 최대 128개, 중복 키 거부).
- **`저장한 앱 프리셋 다시 적용 (N개)`:** 120Hz 페이지 맨 위의 원탭 버튼이 저장된 프리셋을 패키지명 순으로 다시 보냅니다. 앱마다 `service call`의 `Result: Parcel(...)` 반환값을 읽어 **성공(1) · 거부(0) · 확인 불가(null) · 실패(명령 오류)**로 집계하고, 거부·실패한 앱은 패키지명과 사유를 줄별로 표시합니다. 거부된 재적용은 저장된 프리셋을 삭제하지 않습니다.
- **전역 120Hz 투표와의 배타:** `voteOn`(전역 120Hz 투표)이 켜져 있으면 누르기 전에 확인창을 띄우고 결과에도 `Hz120Switch` 실측에 근거한 경고(`전역 투표가 앱별 지정을 덮을 수 있음`)를 붙입니다. 전역 투표를 자동으로 끄지는 않습니다.
- **`SurfaceFlinger --timestats` 표시 주사율:** `dumpsys SurfaceFlinger --timestats -dump -clear`의 `displayRefreshRate = 120 fps`가 "패널이 실제로 표시한 fps"라는 점을 검증 절차에 쓰는 `Macyear/oplus_vrr_120hz-lock`과 SurfaceFlinger 통계를 읽는 `TingYuNya/SmoothNya`에서 참고했습니다. SmoothOS는 브로커 op `OP_TIMESTATS`(고정 스크립트 `... | grep -m 4 -i displayRefreshRate`)로 작은 출력만 받아 `Vrr.parseTimestats()`로 0~1000 fps만 파싱하고 진단 요약에 넣습니다. timestats가 꺼져 있으면 "확인 불가(timestats 꺼짐 또는 응답 없음)"으로 정직하게 표시하고, 명령 3탭에는 `--timestats -enable`과 `-dump -clear`를 모두 넣었습니다.
- **`dumpsys display`·`get-active-mode` 명령 3탭:** 기존 `cmd display get-active-mode 0`(WxH·Mode ID·Hz)와 함께 `dumpsys display`의 `mActiveModeId`/`mDefaultModeId`/`PRIORITY_*` 투표 조회를 Windows CMD(`findstr`)·PowerShell(`Select-String`)·Shell(`grep`)에 추가했습니다.
- **`adfr_enable`·ADFR 3.0 (문서만 기록):** `Macyear/oplus_vrr_120hz-lock`이 공개한 system_server 로그의 `oplus_vrr_config.json` 키 목록에는 `adfr_enable`이 있고, `TingYuNya/SmoothNya`는 ColorOS 17 LTPO에서 ADFR 3.0 하드웨어 1Hz 정적 강하를 Shizuku/루트로 끄는 선택 기능을 다룹니다. OPD2515에서는 실기기 미검증이고 기존 4키 패치가 `adfr_enable`을 건드리지 않으므로, v0.0.4는 키를 패치하지 않고 이 한계만 기록합니다.
- **원본 앱 최신 동향:** `qoqoqi/android-frame-interpolation`은 0.25(2026-12-27, `2eb63c9`)가 최신이고 그 뒤 커밋·이슈는 확인되지 않았습니다. 0.25는 업데이트 확인이 응답 없이 멈추면 스스로 한 번 더 확인하고 실패 이유를 화면·진단에 남기게 고쳤고, SmoothOS v0.0.4도 첫 응답 대기를 5초로 맞추고 `Update.why`를 진단에 기록합니다. 0.23.5에서 시험했던 ColorOS 120Hz 요청(`requestRefreshRateWithToken`)은 0.24에서 실험 기능으로 내려갔고, SmoothOS는 짧게 끝나는 `service call`에 토큰이 묶이는 트랜잭션 13을 쓰지 않는 기존 결정을 유지합니다.

## 실제 표시 FPS 측정 UI · 앱 바로가기 · 재부팅 감지 (v0.0.5)

- **실제 표시 FPS 측정 UI:** 120Hz 페이지의 **실제 표시 FPS 측정 (SurfaceFlinger timestats)** 접기에서 `[측정 시작]`(`dumpsys SurfaceFlinger --timestats -enable`) → `[측정 결과 보기]`(`-dump -clear`, 카운터 초기화) → `[측정 끄기]`(`-disable`)를 원탭으로 실행합니다. enable/disable은 셸 없는 고정 argv(`Vrr.timestatsEnableArgv`/`timestatsDisableArgv`)이고, dump는 v0.0.4의 `OP_TIMESTATS`(고정 sh 스크립트 + `grep -m 4 -i displayRefreshRate`)를 씁니다. 브로커 op `OP_TIMESTATS_ENABLE=11`, `OP_TIMESTATS_DISABLE=12`가 추가되었습니다.
  - **3자 대조:** `투표 상태`(앱이 마지막으로 보낸 120Hz 투표, 빠른 설정 타일과 공유) · `활성 모드 (get-active-mode)`(`cmd display get-active-mode 0`) · `실제 표시 FPS (timestats)`(`displayRefreshRate`). `Vrr.fpsVerdict(shown, active, max)`가 활성 모드 ±3 Hz면 일치, 활성 모드의 75% 미만이면 "낮음(TouchIdle SW 강등·정지 화면 의심)", 그 사이는 "다름", 활성 모드를 모르면 패널 최대의 90% 이상을 "최대에 가까움"으로 판정합니다.
  - **해외 실측 근거:** `Macyear/oplus_vrr_120hz-lock`은 SurfaceFlinger timestats로 터치 중 `displayRefreshRate = 120 fps` → 손 뗀 뒤 4초 120 fps → 15초 60 fps를 관찰했고, 이때 `service call oplusscreenmode 4 i32 1 i32 3` 투표를 보내도 60 fps로 남았다고 기록합니다. 그래서 v0.0.5의 측정 안내는 "터치 직후와 4초 이상 손을 뗀 뒤를 각각 측정해 비교"하도록 안내하며, 자동 재투표가 항상 효과 있다고 주장하지 않습니다.
  - `Vrr.parseTimestats`는 v0.0.5에서 소수 6자리·`(?![0-9.])` 경계를 요구해 `120.1234567` 같은 값을 부분 오독하지 않고 건너뜁니다. 출력은 64KB 상한, 0~1000 fps만 허용합니다.
- **홈 화면 앱 바로가기 (동적, 6개 언어):** `ShortcutManager.setDynamicShortcuts`로 `120Hz 페이지 열기`(`smooth`), 저장 프리셋이 있을 때만 `앱 프리셋 재적용 (N개)`(`reapply`), `진단 요약 복사`(`diag`)를 만듭니다. 정적 `shortcuts.xml`·새 권한은 없습니다. `MainActivity`가 exported이므로 extra는 `Vrr.shortcutOf` allowlist로 검사하고, 바로가기의 프리셋 재적용은 항상 확인창을 먼저 띄웁니다.
- **재부팅 감지(새 권한 없음):** 부팅 리시버·알림을 새로 쓰지 않고, 앱을 열 때 `/proc/sys/kernel/random/boot_id`(일반 proc 파일, 권한 불필요)를 이전 실행의 값과 비교합니다(`Vrr.rebooted`). 읽지 못하면 `System.currentTimeMillis() - SystemClock.elapsedRealtime()` 부팅 시각을 1분 지터 허용으로 비교합니다. 설정 **`재부팅 후 앱 프리셋 재적용 안내 (기본 OFF)`**를 켠 경우에만, 재부팅 후 저장 프리셋이 있으면 120Hz 페이지 위 배너(`기기가 다시 켜졌습니다. 저장한 앱 프리셋(N개)을 다시 적용할까요?` · [다시 적용]/[닫기])를 띄웁니다. 기존 매니페스트의 `RECEIVE_BOOT_COMPLETED`는 원본(보간 프로그램 부팅 후 자동 연결)의 것을 그대로 두었고 v0.0.5가 새로 쓰지 않습니다.
- **자체 발굴 주의점 (v0.0.5):**
  - `Lkxuii/refresh-rate-switch`: `force_pad_floor_fps`는 **스위치 의미**입니다 — `0`=50Hz, `30`·`60`·`90`·`120` 등 **0이 아닌 모든 값=60Hz**. 또한 유효 상태는 영구적이지 않아 비디오 앱 종료·앱 전환·재부팅 뒤 설정값은 남아도 실제로 50Hz로 풀릴 수 있습니다. v0.0.5는 백업 내보내기에서 이 값을 `Vrr.normalizeFloor`로 0/60으로 정규화해(기기값 30 등으로 백업 왕복이 실패하던 문제 수정) 이 의미를 앱·문서에 반영합니다.
  - `Kangmori/Hz120Switch`: 설정 키 사다리에서 60Hz는 제공하지 않습니다(ColorOS가 값 60을 다시 올리기 때문). SmoothOS의 앱별 지정 칩은 60Hz를 지원 모드가 있을 때만 표시하며 `oplusscreenmode` 트랜잭션 12의 `rateId 2`로 보냅니다.
  - `Macyear`: `oplus_vrr_config.json`의 `hw_lowest_rate`는 이 ROM 파서가 읽지 않는 키이고, `adfr_enable`은 여전히 패치하지 않습니다(v0.0.4 문서 유지).

## 120Hz Doctor · 프리셋 검색·초기화 · ADFR 표시 (v0.0.6)

- **120Hz Doctor 상태 점검 카드 (원탭 체크리스트):** 120Hz 페이지 맨 위의 카드가 7항목을 신호등식으로 점검합니다. 각 행은 **`확인됨` / `주의·조치 필요` / `미확인`** 중 하나이며, 실제로 읽은 근거로만 판정합니다(`Vrr.evaluateDoctor`).
  1. **보간 도우미(Broker) / 임시 루팅(`su`) 연결** — 도우미가 연결됐거나 `su`가 확인되면 확인됨. `su`를 아직 확인하지 않았으면 미확인, 확인했는데 둘 다 없으면 주의.
  2. **`TouchIdleBean.mEnable` 실제 값 (`dumpsys oplus_vrr_service`)** — `TouchIdle switch: true`는 능력 표시라 쓰지 않고 `TouchIdleBean`의 `mEnable`이 읽혔을 때만 판정합니다(false=확인됨, true=주의). `mEnable`이 없는 부분 출력·빈 응답은 미확인입니다. `adfr`가 true면 “하드웨어 1Hz 강하 가능(패치 대상 아님)”을 함께 표시합니다.
  3. **`oplus_vrr_config.json` 4키 존재 · `mount --bind`** — JSON을 읽지 못했거나 비루팅/`su` 없음이면 미확인. 키 누락·true/false 아님은 주의(누락 키 나열), 4키가 정상이어도 마운트가 없거나 값이 false가 아니면 주의. 4키 모두 false + 마운트 확인 시 확인됨. 루팅이 풀리면 이전에 읽은 마운트·키 캐시를 비웁니다.
  4. **실제 활성 디스플레이 모드 (`cmd display get-active-mode 0`)** — 파싱 실패·패널 최대 미상은 미확인, 활성 주사율이 최대의 90% 이상이면 확인됨, 그 아래(예: 60/90Hz on 120Hz)는 주의.
  5. **시스템 설정 (`force_pad_floor_fps`/`peak_refresh_rate`/`min_refresh_rate`)** — 하나라도 읽기 실패(`?`)면 통째로 미확인. `peak_refresh_rate`가 최대의 90% 미만(예: 60), `min_refresh_rate`>60(ColorOS 17이 0으로 되돌릴 수 있음), `min>peak`, 숫자로 읽을 수 없는 값은 주의. `peak=min=1` 특수값 전략은 확인됨으로 보고 “특수값 1 전략 사용 중”을 적습니다. 값은 24자로 잘라 표시합니다.
  6. **전역 투표(`voteOn`) vs 앱별 프리셋 충돌** — 앱이 마지막으로 보낸 전역 투표가 켜져 있고 저장된 프리셋이 있으면 주의, 아니면 확인됨.
  7. **실제 표시 FPS (`SurfaceFlinger --timestats`)** — 측정값이 없으면 미확인. 활성 모드와 일치하거나 최대에 가까우면 확인됨, 낮음·다름은 주의(`Vrr.fpsVerdict`).
- **먼저 할 일 · 필터 · 복사:** 카드 맨 위에 우선순위에 따른 한 줄 가이드(연결 → TouchIdle → 키/마운트 → 투표 충돌 → 설정 → 활성 모드 → FPS → 미확인/측정)를 보여 주고, **`[전체 / 조치 필요]`** 필터 칩과 **`[점검 결과 복사]`**(`Vrr.mask` 적용) 버튼을 둡니다.
- **앱별 프리셋 목록 검색 · 전체 초기화:** 목록은 홈에서 고른 게임과 저장된 프리셋(`appRate.*`) 패키지의 합집합이며, 검색 칸이 패키지명·앱 이름을 유니코드/전각 공백 접기·대소문자 무시로 거릅니다(`Vrr.foldSpaces`, `Vrr.appMatches`). 0건이면 `[검색 초기화]` 버튼이 나타납니다. **`저장된 프리셋 전체 초기화 (N개)`** 는 불투명 확인 창에 지울 개수를 보여 주고 `appRate.*`만 지웁니다(전역 투표·자동 재투표·주사율 설정값·테마 유지). 시스템 메모리에 이미 보낸 지정은 재부팅 전까지 남습니다.
- **자체 발굴(v0.0.6) — ADFR(`adfr`) 표시와 주의점:** [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)는 ColorOS 17 LTPO에서 **ADFR 3.0 하드웨어 1Hz 정적 강하**를 Shizuku/루트로 끄는 선택 기능을 다루고, 자사 검증도 “실제 물리 `Display.Mode`로 확인”을 원칙으로 내세웁니다. [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)이 공개한 system_server 로그의 `oplus_vrr_config.json` 키 목록에는 `adfr_enable`이 있습니다. [미코 OPPO Find N6 글](https://meeco.kr/mini/42550604)은 TouchIdle이 화이트리스트 앱 외에는 터치 2.5초 후 60Hz로 고정하며 게임 어시스턴트에 추가한 앱은 화이트리스트에 들어간다는 제보를 담고 있습니다. SmoothOS는 **`adfr_enable`을 패치하지 않고**(v0.0.4 결정 유지) `dumpsys oplus_vrr_service`의 `adfr` 값을 진단 요약과 Doctor 2번 행에 표시해, TouchIdle 패치 뒤에도 정지 화면에서 하드웨어 1Hz 강하가 남을 수 있음을 정직하게 알립니다. OPD2515에서는 실기기 미검증이며 해외 보고를 그대로 옮긴 것입니다. 코드는 복사하지 않았습니다.
- **v0.0.6 심층 감사 수정(요약):** `Vrr.shouldRevote` 시계 역행 시 영구 차단 수정, `Vrr.exportBackup` 잘못된/초과 프리셋 필터(왕복 보장), `Vrr.clip` 서로게이트 쌍 절단 방지·`Vrr.clipCodePoints`(바로가기 라벨 10/100 코드포인트), 마스킹 누락 보강(하이픈 MAC·18~20자리 ICCID류·`SERIAL_NUMBER`/`ICCID`), `ColorOs.diagnose` 바쁨 잠금·스테일 마운트/키 캐시 제거, `applySettings` `?` 원본 저장 거부, `applyPeakOne` 성공 시에만 플래그 해제, `readActiveMode`/`readDisplay` 폴백·스테일 지원 주사율 제거, `Broker` `set(null)`/null `chosen`/mode allowlist/반쪽 엔진 버퍼/`engine.cer` null/`revoke` 별도 스레드/`moved()` 스트림 누수, `Update.install` 버전·URL 재검증, `SmoothOsTileService` 첫 탭 su 백그라운드 확인, 바로가기 재적용 확인 문구.

## 쉬운 용어 설명 · 맞춤 ADB 스크립트 · 우선순위 주의 (v0.0.7)

- **쉬운 용어 설명 (`Glossary`, `?` 버튼, 6개 언어):** 120Hz 페이지와 120Hz Doctor에서 낯선 용어 옆의 컴팩트 `?` 버튼(48dp)과 접이식 **쉬운 용어 설명** 카드가 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`로 **한 줄 핵심 + 한 줄 주의점**을 보여 줍니다. 대상은 `TouchIdle`, `ADFR`, `oplusscreenmode`, `force_pad_floor_fps`, `PRIORITY_MEMC`, `mount --bind`, `timestats`, `소프트 리부팅` 8개입니다. Doctor 행별 매핑은 `Glossary.termsForDocRow`(2번 행 touchidle·adfr, 3번 bind_mount, 5번 floor, 6번 priority_memc·oplusscreenmode, 7번 timestats), 문구는 `Lang`의 `g_<id>_name/_core/_caveat`(6개 언어, 핵심·주의 한 줄)입니다.
- **맞춤 ADB 확인·복구 스크립트 (Doctor 연동, 복사 전용):** 명령 3탭(Windows CMD·PowerShell·Shell)에 **`[현재 상태 확인 4줄 복사]`**(TouchIdle → 4키 → 실제 활성 모드 → 주사율 설정, 정확히 4줄)와 **`[Doctor 조치 필요 항목만 복사]`**(Doctor `DOC_WARN` 행만 명령으로 구성)를 추가했습니다.
  - **복사 전용**(`Vrr.statusCheckText`, `Vrr.doctorFixText`)이며 앱·브로커·타일 어디에도 실행 경로가 없습니다.
  - **비루팅(순정)용**과 **임시 루팅(su)용**을 `NO ROOT / 비루팅(순정)용 (adb shell only, no su)` · `TEMP ROOT (su) / 임시 루팅(su) 전용 (only if su is granted)` 머리글로 분리하고, `su -c` 명령은 su 구역에만 둡니다. 참고 명령 3종 텍스트도 같은 두 구역으로 재배치했습니다.
  - 패키지명·rateId·설정값은 `Vrr.validPreset`/`validPackage`/`validRateId`/`validSettingValue`/`looksLikeInjection`으로 검증합니다. 설정값은 명령에 직접 들어가지 않고 검사 결과에 맞는 고정 명령만 출력하며(허용 범위 밖 pad → `settings put global force_pad_floor_fps 0`, 잘못된 peak/min → `settings delete ...`, `peak_low` → 최대 주사율 90~165 정수만 `peak_refresh_rate <hz>`), 저장 프리셋은 유효 항목만 `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>`로 넣습니다. 주입 문자가 섞인 패키지는 건너뛰며, 유효 항목만 넣은 결과와 같음을 테스트로 고정했습니다.
- **자체 발굴(v0.0.7, `web_search` 1회 — 원리만 참고, 코드 미복사) — `PRIORITY_MEMC` 우선순위와 140레벨 강제 잠금 주의:**
  - [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0은 Oplus 계열에서 **70레벨(온도 친화, `PRIORITY_MEMC`) vs 140레벨 강제 잠금** 이중 전략을 쓰고, 140레벨은 발열·AOD 보호를 무시하는 위험이 있다고 적습니다. 또한 일부 ColorOS 16.1 기기(Find X8 Ultra)에서 “강제 잠금 120Hz 성공” 표시와 달리 실제 화면은 60Hz에 머문 사례가 있어 **실제 물리 `Display.Mode` 검증**을 원칙으로 내세웁니다.
  - [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)의 `OplusRefreshRateCore` 우선순위 표: `PRIORITY_MEMC` 70 < 발열 80 < 전환 애니메이션 90 < `PRIORITY_LOWRATE_DISPLAY` 110 < AOD 121 < 지문 130 < `PRIORITY_RATING_TEST` 140(`enterPSModeOnRateWithToken`).
  - [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch): TouchIdle이 50Hz까지 내려가면 120Hz의 정수배가 아니라 스크롤·애니메이션에 미세한 떨림이 생기며, `force_pad_floor_fps`로 60Hz 하한을 두는 이유.
  - 반영: `PRIORITY_MEMC`·`force_pad_floor_fps` 용어 설명에 위 핵심·주의를 담고, 투표 안내 아래 `s_vote_priority_note`를 6개 언어로 추가했습니다 — “투표는 PRIORITY_MEMC(70)라 발열·전환 애니메이션·AOD·지문에 양보합니다. 해외 앱의 140레벨 강제 잠금(enterPSModeOnRateWithToken)은 발열·AOD 보호를 무시해 SmoothOS는 쓰지 않으며, 잠금 성공 표시와 달리 실제 모드가 60Hz에 머문 사례가 있어 실제 활성 모드로 확인합니다.”
- **v0.0.7 심층 감사 수정(요약):** Doctor 설정 행 pad 허용 범위(0~120) 검사·`peak=min=1` 특수값 분기 pad 검사 누락 수정, 마스킹 누락 보강(URL 자격 증명·AWS 키 ID·PGP 개인키 블록·`pass=`), `exportBackup(null)` 방어, ColorOs `vote`/`softReboot`/`timestatsToggle`/`applySettings`/`restoreSettings`/`applyPeakOne`/`importConfig` 바쁨 잠금 추가·`readSetting` 알 수 없는 키 차단·`refreshDoctor` 스냅샷, Broker `unpack()` 디렉터리 항목·`revoke`/`moved()` 프로세스 정리·`curHz`/`maxHz` 오염·`hud()` `substring(4)`·`session` null 방어, Update `why` 잔존·비443 포트 거부·`install` busy 고착 방지·`installed()` 예외 제거·메모 절단, Shortcuts 백오프·타일 투표 실패 시 앱 열기, MainActivity 회전·폭 변경 재구성·`appLabel`/null 패키지 방어.

## 백업 Diff · 마지막 점검 시각 · What's New · 최고 미만 주의 (v0.0.8)

- **백업 복원 변경 Diff 미리보기:** JSON 백업을 복원하기 전에 `Vrr.diffBackup(current, incoming)`이 지금 설정(`ColorOs.export`)과 검증된 들어온 설정(`Vrr.parseBackup`)을 비교합니다. 결과(`Diff`)는 바뀐 설정 항목 이름과 이전 → 이후 값(`theme`, `language`, `updatePopup`, `autoRevote`, `peakOne`, `revoteCooldownSec`, `forcePadFloorFps`, `peakRefreshRate`, `minRefreshRate`, `userRefreshRate`, `oplusCustomizeScreenRefreshRate`), 그리고 앱 프리셋의 추가·변경·삭제 개수와 이름(`+ pkg (120Hz)` · `~ pkg (90Hz → 120Hz)` · `- pkg (120Hz)`, 최대 `Vrr.DIFF_APPS_SHOWN=20`개, 나머지는 “외 N개”로 집계)을 담습니다. MainActivity는 이 내용을 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog` 확인 창에 보여 주고 `복원 적용`을 누른 뒤에만 `ColorOs.importConfig`를 호출합니다. 바뀔 항목이 없으면 “변경될 항목이 없습니다”만 안내하고 아무것도 쓰지 않습니다.
- **마지막 점검 시각 · 24시간 다시 확인 권장:** `ColorOs.diagnoseLocked`가 진단 요약을 실제로 완성했을 때 `SharedPreferences`의 `lastCheckAt`을 기록하고(매초 `refreshDoctor`는 갱신하지 않음), Doctor 카드가 `ColorOs.lastCheckAt`을 `ColorOs.time`(MM-dd HH:mm:ss)으로 표시합니다. `Vrr.checkStale(lastCheckAt, now)`는 미점검(≤0), 24시간(`CHECK_STALE_MS`) 이상 경과, 시계가 1분 넘게 뒤로 간 경우에 `다시 확인 권장`을 붙입니다. 점검을 복사한 `doctorReport()`에도 같은 줄이 들어갑니다.
- **1회성 What's New 배지:** 홈 맨 위 `Ui.panel`(순수 `#FFFFFF`/`#000000`)에 업데이트 첫 실행 1회 `새 소식 · v0.0.8`을 보여 줍니다. `SharedPreferences`의 `whatsNewSeen`이 `Update.VERSION_CODE`(8) 이상이면 숨기고, 닫을 때 접근성 포커스를 항상 보이는 상단 `state` 줄로 옮긴 뒤 `IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS`로 배지를 숨깁니다. 닫기 버튼은 48dp 최소 높이와 `contentDescription`(새 소식 닫기)을 가집니다. 6개 언어 문구는 `s_whats_new_*` 키입니다.
- **자체 발굴(v0.0.8, `web_search` 1회 — 원리만 참고, 코드 미복사) — 최고 주사율 미만 고정은 설정 키만으로 안 됨:**
  - [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch): “최고 주사율 아래(예: 90Hz)는 `peak_refresh_rate`/`min_refresh_rate` 설정 키로 고정하기 어렵다(제조사가 제어하는 2차 페이지가 덮음). 최고 주사율는 설정 키 `1` 특수값을 쓰고, 그 아래 단계는 `oplusscreenmode`로 앱별 지정을 해야 한다.” SmoothOS는 이 한계를 `Vrr.belowTopSetting(peak, min, maxHz)`로 감지해(패널 최고의 90% 미만 peak/min이 1 이상일 때) 주사율 설정 접기에 6개 언어 `s_subtop_note`(“최고 주사율보다 낮은 값(예: 90Hz)은 설정 키만으로 유지되지 않을 수 있습니다 — 앱별 주사율 지정(oplusscreenmode 12)을 쓰세요.”)를 표시합니다. 최고값·미설정·미지원 최대값에서는 표시하지 않습니다.
  - [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) 1.1.1: 잠금 화면이 120Hz에 머무는 동작과 시스템 화면 주사율 설정을 “표준(Standard)”으로 두는 조건, ColorOS 17의 165Hz 유휴 33Hz(120Hz 대비) 관찰. 이는 해외 165Hz 기기 보고이며 OPD2515(120Hz 패널)에 그대로 적용된다고 단정하지 않고 문서 근거로만 기록합니다.
  - 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)은 0.25 이후 새 커밋이 확인되지 않았습니다.
- **v0.0.8 심층 감사 수정(요약):** 백업 JSON 상한 1MiB(`BACKUP_MAX`)와 선택 `versionCode`(1~1000000) 검증, 비정상 `appRates` 값 타입 거부, `Vrr.clip` 서로게이트 경계 가드, `Vrr.rebooted` 오버플로 안전 비교, `force_pad_floor_fps` 선행 0 거부, 마스킹 보강(IPv6·한국 휴대전화 번호·Slack `xoxc`/`xoxd`·npm·Google OAuth `ya29.`), `Broker` 자동 재투표의 `screenAwake` 반영·배터리 이상값 무시·`unpack` `..`/밖 경로 차단·`ask` 워치독 조기 종료, `Update.VERSION_CODE` 연결.

## 상태 변화 감지 · 최근 점검 변화 이력 · 비루팅 체크 (v0.0.9)

- **목적:** Doctor/진단을 할 때마다 주요 상태가 실제로 어떻게 바뀌었는지(풀림·재부팅)를 남겨, 다음에 같은 화면을 봤을 때 “지난 점검과 달라졌다”는 사실을 정직하게 보여 줍니다.
- **저장 항목(`Vrr.Snapshot`):** 기록 시각(`at`), 커널 `boot_id`(읽기 가능할 때), 부팅 시각 추정(`wall - elapsedRealtime`), `TouchIdleBean.mEnable`, PID 1의 `mount --bind` 상태(`on`/`off`, 비루팅이면 미상), `force_pad_floor_fps`, `peak_refresh_rate`, `min_refresh_rate`, 실제 활성 모드의 Hz(`cmd display get-active-mode 0`).
- **저장 위치·상한:** `SharedPreferences`(`settings` / `doctorHistory`)에 JSON(`{"schema":1,"entries":[...]}`)으로 **최대 16건**(`HISTORY_MAX`), **8 KiB**(`HISTORY_BYTES`) 이하. 새 권한 없음. 같은 상태가 반복되면 새 항목을 만들지 않고 마지막 항목의 시각만 갱신합니다.
- **비교(`Vrr.historyChanges(prev, cur)`):**
  - 재부팅: `boot_id`가 다르거나(둘 다 유효) 부팅 시각이 1분 이상 다름 → `REBOOT`.
  - `touch` false → true(풀림)·true → false(개선), `mount` on → off(해제)·off → on, `floor`/`peak`/`min` 숫자 변화(`null`은 0), 실제 활성 Hz 변화.
  - 미상(`""`)은 변화로 세지 않습니다. 예: 비루팅에서는 mount를 읽지 않으므로 해제 경고가 나오지 않고, `dumpsys` 실패 시 TouchIdle은 비교에서 빠집니다.
  - “풀림”으로 표시하는 변화: TouchIdle 다시 켜짐, mount 해제, floor/peak 하락, 활성 Hz 하락, min 상승, 재부팅.
- **화면:** 변화가 있으면 120Hz 페이지 맨 위 `Ui.panel`(순수 `#FFFFFF`/`#000000`)에 `지난 점검과 달라졌습니다` 배지와 항목별 `이전 → 이후` 줄을 표시합니다. Doctor 카드 아래 접이식 **최근 점검 변화 이력** 카드에 최신순으로 최대 16건과 **`[이력 비우기 (N건)]`** 버튼이 있고, 누르면 불투명 `Ui.dialog`가 지울 개수를 표시한 뒤에만 `doctorHistory`를 지웁니다(주사율 설정·앱 프리셋·투표·등록은 유지).
- **손상 복구:** `Vrr.parseHistory`는 손상된 JSON·비정상 타입·`1e999`·음수/소수/오버플로 시각·`NaN` 등을 거부하거나 미상으로 정리하고 예외를 던지지 않습니다. 8 KiB에서 잘린 텍스트는 `salvageHistory`가 `entries` 배열의 **완전한 `{...}` 항목만** 꺼내 살립니다. `exportHistory`도 16건·8 KiB 상한을 지킵니다.
- **비루팅(순정) 실전 체크 3가지(6개 언어):** ① 시스템 디스플레이 설정의 화면 주사율이 ‘높음’/‘자동’인지(‘표준/60Hz’면 120Hz 투표도 무시) ② 게임 어시스턴트에 게임 등록(커뮤니티 제보) ③ 전역 120Hz 투표와 앱별 지정의 배타성(Doctor 6번 행 충돌). 해외 기기·앱 보고 기반이며 OPD2515 실기기에서 모두 확인하지 못했습니다.
- **자체 발굴(v0.0.9, `web_search` 1회 — 원리만 참고, 코드 미복사):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.23.5·0.24**는 OPPO OPD2515(Android 17)에서 앱의 낮은 주사율 요청을 막는 설정을 새로 넣자 화면이 120Hz로 돌아왔고, 화면이 떨어지면 바로 120Hz로 되돌리되 **30초 안에 6번 떨어지면 1·2·4·8분으로 쉬는** 전략을 쓴다고 기록합니다(이유: “자주 오르내리면 가만히 60Hz로 있는 것보다 보기 나쁘다”). SmoothOS는 이 관찰을 자동 재투표 접기의 6개 언어 주의문(`s_autorevote_caution`)으로 표시하며, 기존 한도(10분 8회·쿨다운 10/20/60/120초·배터리 15% 하한)는 그대로 둡니다. 같은 CHANGELOG 0.23.2는 Android 17에서 주사율 설정 시스템 함수 형식이 바뀐 점을 기록하는데, SmoothOS의 `live/java/Rate.java`는 이미 Android 17 형식을 별도 경로(`Rate17Test`)로 다룹니다.
- **v0.0.9 심층 감사 수정(요약):** 엄격 JSON 파서(외톨이 서로게이트·전각 숫자 `\uXXXX` 거부, 서로게이트 쌍 해석, 중복 키 오류 절단), `Update` JSON을 같은 파서로 읽기, `Vrr.clip` 외톨이 상위 서로게이트 제거, 마스킹 추가(Slack `xapp`/`xoxe`·Discord·Telegram·SendGrid·Hugging Face·Twilio·bcrypt·주민등록번호·유선/하이픈 없는 휴대전화·띄어 쓴 카드 번호), `ColorOs.time` 범위 초과 가드, `intOr` NaN 가드, `refreshDoctor` 루트 상태 스냅샷, 이력 읽기 전용 목록 게시, `Broker.set` 게임 목록 allowlist, `Update.check` 예외 안전, `Locale.ROOT` 16진수 고정, `MainActivity` 명령 텍스트 재생성·빈 결과 정리·`Starter.LAST` 인덱스 가드.

## 자동 재투표 백오프 · 원탭 상태 보고서 · 직후 주사율 진단 (v0.1.0)

- **자동 재투표 진동 방지 백오프 (`Vrr.RevoteBackoff`):** 기존 10분 8회·쿨다운·배터리 15% 한도 위에 **30초 안에 자동 재투표 2회 → 다음 재투표 1분 → 2분 → 4분 → 8분(최대 8분)** 지수 백오프를 더했습니다. 잦은 60↔120Hz 오르내림이 60Hz 고정보다 체감이 나쁘다는 관찰(qoqoqi 0.23.5)을 따랐습니다.
  - **군집·재발:** 최근 30초 안 재투표가 2회 이상이면 1단계(1분 대기). 대기 중 기회가 막히면(`noteBlocked`) 다음 실제 재투표에서 단계가 1 오릅니다(최대 4단계=8분). 대기 중에는 `shouldRevote`가 참이어도 투표하지 않습니다.
  - **해제:** 120Hz가 **60초 이상** 패널 최대의 75% 이상으로 유지되거나(`observe`), 수동 **[120Hz 투표]** 성공(`ColorOs.vote` → `Link.resetBackoff` → `backoffReset`)·**[재투표 백오프 초기화]**를 누르면 단계·대기·군집이 0으로 돌아갑니다. 75% 아래로 한 번 떨어지면 안정 타이머만 다시 시작합니다.
  - **시계 역행·이상 시계:** NTP·수동 변경으로 시계가 1분 넘게 뒤로 가면 단계·대기·군집을 지우고 새 타임라인으로 봅니다. 1분 이내 지터는 허용하되 `until`이 단계 최대 대기보다 앞서면 해제하고, 남은 초는 단계 최대치로 자릅니다. `now<=0`·`Long.MAX_VALUE` 같은 값도 예외 없이 0단계로 처리합니다.
  - **공유·표시:** `RevoteBackoff`는 `synchronized`이고 `Broker`의 `backoff`를 `status` 번들(`backoffStage`·`backoffUntil`·`backoffEscalations`)로 싣습니다. 120Hz 페이지 상태 줄, 주사율 방어 접기(설명·상태 줄·초기화 버튼), 진단 요약이 **6개 언어**로 단계와 다음 자동 재투표 가능 시각·남은 초를 정직하게 표시하며, 브로커가 없으면 `모름`/`확인 불가`입니다.
- **원탭 `120Hz 상태 보고서 복사` (`Vrr.stateReport`):** Doctor 7행 + 먼저 할 일 + 마지막 점검 시각(24시간 경과/시계 역행 시 다시 확인 권장) + 최근 상태 변화(최대 5건, `Vrr.recentChanges`, 최신순) + 투표 / 활성 모드 / timestats FPS / 재투표 백오프 + 기기 환경(제조사·모델·Android·SDK·oplusrom·ota, 민감정보 없음)을 한 평문 보고서로 합칩니다. 복사 전에 항상 `Vrr.mask`를 거치며, 문구·판정·시각 함수(`docDetailText`·`changeText`·`verdictText`·`time`)를 `Vrr`로 옮겨 카드와 보고서가 같은 문구를 씁니다. `stateReport(null)`·빈 입력도 예외 없이 모든 구역을 냅니다.
- **자체 발굴(v0.1.0, `web_search` 1회 — 원리만 참고, 코드 미복사):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.23.5·0.24**는 “**되돌린 횟수와 그 직후의 주사율을 진단 기록에 남깁니다**”라고 기록합니다(0.24에서 실험 기능 ColorOS 120Hz 요청은 시험 기기가 없어 제외, 0.25(2026-12-27)가 최신). 반영: `Broker`가 자동 재투표 다음 틱에서 읽은 주사율을 `lastRevoteHz`로 기록해 상태 번들·재투표 통계 줄(`직후 N Hz`)·통합 보고서·진단 요약(`직후 주사율 X.X Hz`)에 남깁니다. 이 값은 재투표 약 1초 뒤의 `Display.getRefreshRate()`이며 그 사이 화면이 더 바뀌었을 수 있습니다.
- **v0.1.0 심층 감사 수정(요약):** `Vrr.mask`에 큰따옴표 JSON 키(`"password": ...`)·IPv6 zone ID·Amex 4-6-5 카드·하이픈 없는 한국 유선전화·Stripe webhook `whsec_`·PyPI `pypi-`·DigitalOcean `dop_v1_`·URL 쿼리 토큰 마스킹을 추가. `ColorOs` 기기 환경 캐시(`romEnv`)·진단 백오프/직후 주사율 줄·수동 투표 시 `Link.resetBackoff`. `Broker` `set`의 `backoffReset`·`update` 캡처·`status` 번들. `Update.VERSION`/Manifest versionCode 10/`tools/test.sh`/README 6종/CHANGELOG 정리. `VrrTest`의 가짜 토큰 리터럴을 런타임 조합(`cat`)으로 바꿔 시크릿 스캐너에 걸리지 않게 함. `Glossary`·`Shortcuts`·`SmoothOsTileService` 재점검에서 추가 결함 없음. **권한 9개 그대로·새 `.github/workflows` 없음.**

## Doctor 행별 상세/조치 다이얼로그 · 보고서 공유 (v0.1.1)

- **행별 원탭 다이얼로그 (`Vrr.docRowDialogText`·`Vrr.doctorRowFixText`):** 120Hz Doctor 카드의 7행 각각이 리플·포커스가 있는 탭 가능한 행이 되어, 탭하면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`가 열립니다. 내용은 ① 현재 판정(`확인됨`/`주의·조치 필요`/`미확인`) ② 실제로 읽은 근거(`docDetailText`) ③ Glossary 연동 쉬운 설명·주의점(행에 매핑된 용어의 핵심·주의) ④ 그 행의 **복사 전용** 맞춤 명령입니다. 명령은 **비루팅(순정)**과 **임시 루팅(su)** 구역을 머리글로 분리하고, 조치가 필요한 행은 기존 `doctorFixText`와 같은 생성기를 씁니다. 조치가 필요 없는 행은 읽기 전용 확인 명령(2행 `dumpsys oplus_vrr_service`, 3행 su 마운트·키 확인, 4행 `cmd display get-active-mode 0`, 5행 설정 읽기, 7행 timestats 등)을 보여 줍니다. 다이얼로그의 **`[이 명령 복사]`** 버튼은 화면에 보인 명령을 그대로 클립보드에 복사하며 앱은 아무 명령도 실행하지 않습니다.
- **Glossary 2개 추가:** **보간 도우미 / 임시 루팅(su)**(`helper`)과 **활성 디스플레이 모드**(`active_mode`)를 더해(총 10개, 6개 언어) 7행 모두에 최소 하나의 용어가 연결됩니다. 접이식 용어 설명 카드에도 함께 나옵니다.
- **보고서 공유 (v0.1.1):** `[120Hz 상태 보고서 복사]` 옆의 **`[보고서 공유]`** 버튼이 같은 보고서(`Vrr.stateReport`)를 항상 **`Vrr.mask`로 마스킹한 뒤** `Intent.ACTION_SEND`(`text/plain`, 제목 `SmoothOS 120Hz 상태 보고서`)로 Android 공유 시트에 넘깁니다. `Ui.actions`로 태블릿 가로에서는 나란히, 360dp 폰에서는 위아래로 놓입니다. **새 권한·새 FileProvider 없음**. 공유할 앱이 없으면 클립보드에 복사합니다.
- **자체 발굴(v0.1.1, `web_search` 1회 — 원리만 참고, 코드 미복사):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.23.3**은 “유튜브처럼 화면 맨 앞의 앱이 주사율을 직접 요청하면, 앱이 화면을 120Hz로 맞춰 두어도 Android가 그 요청을 따라 60Hz나 30Hz로 내렸다(24fps 영상처럼 자리가 남으면 그대로 둠)”고 기록합니다(0.25가 최신). 반영: 활성 모드가 패널 최대보다 낮아 Doctor 4번 행이 `주의`일 때 근거 문장에 **“맨 앞의 영상 앱이 스스로 낮은 주사율(예: 30fps 영상의 60Hz)을 요청했을 수도 있습니다 — 그 앱을 닫거나 앱별 주사율로 지정한 뒤 다시 확인하세요.”**(`s_doc_r4_low_hint`, 6개 언어)를 붙여 TouchIdle과 다른 원인을 구분합니다. 카드·행 다이얼로그·상태 보고서에 자동으로 들어갑니다.
- **v0.1.1 심층 감사 수정(요약):** `RevoteBackoff`의 이상 시계(`Long.MAX_VALUE`) 오버플로로 음수 `until`이 생기던 문제, `Vrr.docDetailText` 범위 밖 행 오독, `docKeysSummary(null)`·`exportBackup` null 필드 NPE, `diffBackup` 제어문자 미리보기, `stateReport` null 버전, `Vrr.mask`에 Discord webhook URL·한국 사업자등록번호·긴 URL userinfo(1,024자) 추가. **권한 9개 그대로·새 `.github/workflows` 없음.**

## 앱 프리셋 필터 · Doctor 요약 배지 · 발열 보호 주의 (v0.1.2)

- **앱별 프리셋 필터 칩 (전체 / 지정됨 / 미지정 · 개수):** 검색 칸 아래 `Ui.choice`로 컴팩트한 알약 칩 3개를 두고, 각 라벨에 현재 개수(`전체 N` / `지정됨 N` / `미지정 N`)를 표시합니다. 검색어와 필터는 AND로 함께 걸립니다(`Vrr.appFilterMatch`). `지정됨` 필터로 저장 프리셋만 모아 수정·해제할 수 있고, `미지정`으로 남은 앱을 볼 수 있습니다.
- **미설치 패키지 표시 (`(미설치)`):** 저장 프리셋이 있지만 지금 기기에 설치되지 않은 패키지는 행의 둘째 줄에 `(미설치)`(`s_app_uninstalled`, 6개 언어)를 붙입니다. **자동 삭제는 하지 않고** 사용자가 직접 정리합니다. 설치 여부는 `PackageManager.getApplicationInfo`로 보되 `NameNotFoundException`만 미설치로 보고 제한·오류는 설치됨으로 보수 처리하며, 화면 재개(`onResume`) 때 한 번 다시 확인합니다.
- **0건 안내 + `[필터·검색 초기화]`:** 결과가 0건이면 원인별 안내(검색만 / 지정됨 없음 / 미지정 없음 / 검색+필터 동시, `Vrr.appEmptyKey`)를 보여 주고 버튼 하나로 검색어와 필터를 함께 되돌립니다.
- **120Hz Doctor 요약 배지:** 카드 맨 위에 순수 `#FFFFFF`/`#000000` 모노크롬 배지 `확인 N` / `주의 N` / `미확인 N`을 두고(`Ui.badge`), `[전체 N / 조치 필요 N]` 필터 칩 라벨에도 개수를 표시합니다. 주의가 1개 이상일 때 주의 배지만 반전 채움으로 강조하고, 주의 배지를 탭하면 `조치 필요` 필터, 확인·미확인 배지를 탭하면 `전체` 필터로 바뀝니다. 카운트는 `Vrr.docCounts` 한 곳에서 계산해 카드·필터·통합 보고서가 같은 숫자를 씁니다.
- **자체 발굴(v0.1.2, `web_search` 1회 — 원리만 참고, 코드 미복사):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG **0.24**(2026-12-26)는 “화면을 120Hz로 맞추고, 기기가 뜨거워 시스템이 60Hz로 묶을 때도 풉니다”, **0.22.2**는 “발열 때문에 시스템이 주사율을 낮추면 그대로 따르고”라고 기록합니다(검색 시점 2026-12-28 기준 최신은 여전히 **0.25**, 2026-12-27). 즉 120Hz 투표·재투표·앱별 지정이 발열 보호를 계속 되돌릴 수 있으므로, 배터리가 뜨거울 때는 투표를 반복하지 않고 식은 뒤 다시 확인하는 편이 안전합니다. 반영: `Vrr.thermalCaution(float)`(배터리 40°C 이상·100°C 이하), `ColorOs.readBatteryTempC`(권한 없이 `Intent.ACTION_BATTERY_CHANGED` 스티키 브로드캐스트의 `EXTRA_TEMPERATURE`를 읽어 20초 캐시), 활성 모드가 최대보다 낮은 Doctor 4번 행이 `주의`이고 배터리가 뜨거우면 `s_doc_r4_heat_hint`(6개 언어)를 카드·행 다이얼로그·통합 보고서에 표시합니다. 40°C는 일반적 배터리 발열 보호 구간을 보수적으로 잡은 값이며 기기의 열 정책 API를 읽은 것이 아닙니다.
- **v0.1.2 심층 감사 수정(요약):** 첫 빌드 중 Doctor 필터 `check()`가 행 생성 전에 `renderDoctor()`를 불러 `docRow[]` null로 크래시할 수 있던 문제, `Vrr.shouldRevote`의 NaN 통과, `evaluateDoctor`의 NaN 활성 모드 `미확인` 처리·설정값 제어문자 정제, `ColorOs.loadHistoryLocked`의 게시/플래그 순서 경쟁·`checkRoot` 동시 su, `Broker.update`의 60Hz 패널 최대값 오판, `Update`의 체크섬 조회 실패 시 조용한 검증 생략·null 콜백·`busy` 고착, `Shortcuts` 재시도 벽시계 의존, `MainActivity` 아이콘 예외·null 컬렉션, `Vrr.mask`에 Notion `ntn_`/`secret_`·Google OAuth 리프레시 토큰·점 구분 전화번호·`::`로 끝나는 IPv6 추가. **권한 9개 그대로·새 `.github/workflows` 없음.**

## 미설치 앱 프리셋 정리 · 배터리 온도 한 줄 (v0.1.3)

- **미설치 앱 프리셋만 일괄 정리:** 저장된 `appRate.*` 프리셋 중 `PackageManager.getApplicationInfo`가 `NameNotFoundException`을 낸 패키지만 후보로 삼고(`Vrr.uninstalledPresets`, 정렬·최대 128개), 1개 이상일 때만 앱별 주사율 접기에 `[미설치 프리셋 정리 (N개)]` 버튼을 표시합니다. 0건이면 버튼을 숨기고, 탭하면 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`에 지울 패키지 목록을 최대 20개(`Vrr.PRUNE_LIST_MAX`)까지 `• pkg`로, 나머지는 `… 외 N개`로 보여 줍니다(`Vrr.pruneListText`). 확인 시 `ColorOs.clearPresets(context, packages)`가 그 패키지들의 `appRate.*`만 지웁니다 — 설치된 앱 프리셋·전역 120Hz 투표·자동 재투표·주사율 설정·테마·언어는 유지됩니다. 제한·오류(`RuntimeException`)는 설치됨으로 보수 처리하며, 미설치 패키지의 프리셋도 이 버튼을 누르기 전에는 자동 삭제하지 않습니다.
- **배터리 온도 한 줄 (`배터리 XX.X°C`):** 기존 `ColorOs.readBatteryTempC()`(`ACTION_BATTERY_CHANGED` 스티키 브로드캐스트, 권한 없음, 20초 캐시)를 120Hz 페이지 상태 요약(`smoothBattery`), 진단 요약(`diagnoseLocked`의 `- 배터리: …`), 통합 상태 보고서(`Vrr.stateReport`, `StatusIn.batteryTempC`)에 한 줄로 표시합니다(`Vrr.batteryTempText`/`batteryLine`). 읽기 실패·범위 밖 값은 `미확인`입니다. 배터리 40°C 이상(`Vrr.thermalCaution`)이면 `s_battery_heat_caption`(6개 언어) 캡션을 120Hz 페이지·통합 보고서·진단 요약에 붙여 “시스템이 화면을 60Hz로 제한할 수 있으니 뜨거운 동안은 자동 재투표를 잠시 끄세요”라고 안내합니다. 새 권한은 없습니다.
- **자체 발굴(v0.1.3, `web_search` 1회 — 원리만 참고, 코드 미복사):** 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25** README 문제 해결 표는 “The device gets too hot → Home → **Keep 120 Hz** off — Lets the system go down to 60 Hz when hot. 60 fps games are not interpolated meanwhile.”라고 기록합니다(검색 시점 2026-12-28 기준 최신은 여전히 **0.25**, 2026-12-27). 즉 기기가 뜨거울 때는 120Hz를 계속 되밀지 말고 시스템이 60Hz로 내려가도록 두는 편이 낫다는 뜻이므로, 발열 보호 캡션에 “뜨거운 동안은 자동 재투표를 잠시 끄세요”를 반영했습니다.
- **v0.1.3 심층 감사 수정(요약):** `Vrr.clean`/`foldSpaces`가 유효한 이모지 서로게이트 쌍까지 제거하던 문제(이제 유효한 쌍은 보존, 외톨이 반쪽만 제거), `Vrr.mask` 누락 패턴(xAI·Groq·Perplexity·Linear·Replicate·Neon·Supabase·Vercel·Docker·DigitalOcean OAuth·Mailgun·Twilio SID·점 MAC·+82 휴대전화), `ColorOs.readDisplay` 부분 갱신, `restoreSettingsLocked(null)` NPE, `importConfig` 값 정제 누락, `Update` 작업 스레드 `Error` 시 `busy` 고착, `Shortcuts.setDynamicShortcuts` false 반환값 미확인, `SmoothOsTileService` 연타 경합(`AtomicBoolean`)·스레드 시작 실패 가드, `Broker` 상태 필드 가시성(`volatile`)·인자 가드, `MainActivity` 앱 필터 초기 `check()` 순서·`act`/`reread` 스레드 시작 가드. 재점검한 `Vrr.clip` 서로게이트 경계·JSON 파서 엄격성·`parseHistory` 복구·`Glossary`는 추가 결함이 없었습니다.

## 과열 시 자동 재투표 일시 중단 · Broker 연동 (v0.1.4)

- **과열 시 자동 재투표 일시 중단 토글 (`thermalPause`, 기본 OFF):** 120Hz 페이지 자동 재투표 접기의 토글(`smoothThermalPause`). 켜 두면 배터리 **40.0°C 이상**에서 **자동 재투표만** 일시 중단하고 **38.0°C 이하**로 내려오면 자동 재개합니다(`Vrr.thermalPaused(enabled, wasPaused, tempC)` — 38.0~40.0°C 사이는 이전 상태 유지). 온도 읽기 실패·NaN·-40..100°C 밖이면 **멈추지 않음**(기존 동작 유지, 거짓 차단 방지). 토글 OFF는 즉시 해제합니다. **수동 투표·앱별 지정·빠른 설정 타일은 이 경로를 거치지 않아 언제든 허용**됩니다. 새 권한은 없습니다.
- **Broker 연동:** `Broker`가 1초 `tick()`의 `maybeRevote()` 맨 앞에서 `/sys/class/power_supply/battery/temp`(0.1°C 단위, `Vrr.parseBatteryTempTenths`)를 20초 캐시로 읽어 `volatile thermalPaused`를 갱신합니다(보간 중이 아니어도 갱신). `Vrr.shouldRevote(..., thermalPaused)` 13인자 오버로드가 일시 중단 중 자동 재투표를 막고, `STATUS` 번들에 `thermalPause`·`thermalPaused`·`batteryTempC`를 담습니다. `Link.send()`가 `thermalPause`를 실어 보내고 `Broker.set()`이 받습니다.
- **일관된 표시:** `Vrr.thermalPauseLine(enabled, paused, tempC)` 한 문장(꺼짐 / 감시 중 / 작동 중 / 온도 미확인, 6개 언어)을 **120Hz 페이지 상태 줄**(`smoothThermal`)·**120Hz Doctor 4번 행 근거**(`docDetailText(DOC_ACTIVE)`)·**진단 요약**(`diagnoseLocked`의 `- 발열 시 자동 재투표 일시 중단:`)·**통합 상태 보고서**(`Vrr.stateReport`)에 표시합니다. 앱은 Broker STATUS의 `thermalPaused`를 쓰고, Broker 미연결 시 앱의 배터리 읽기로 40°C 기준을 계산합니다(`ColorOs.thermalPausedNow`). 발열 캡션(`s_battery_heat_caption`)도 “[과열 시 자동 재투표 일시 중단]을 켜 두세요”를 함께 안내합니다.
- **백업/복원:** `Vrr.Config.thermalPause`를 `exportBackup`·`parseBackup`(선택 필드, 0.1.3 이하 백업은 꺼짐으로 복원)·`diffBackup`·`ColorOs.export`/`importConfig`에 반영합니다.
- **자체 발굴(v0.1.4, `web_search` 1회 — 원리만 참고, 코드 미복사):** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)는 “投票只说明系统接收的刷新率请求。静止降频、温控或应用策略都可能让实时模式低于目标值”(투표는 시스템이 받아들인 요청일 뿐, 유휴·발열·앱 정책이 실제 모드를 낮출 수 있음)과 `OplusRefreshRateCore` 우선순위 표(**발열 `PRIORITY_HIGH_TEMPERATURE` 80 > `PRIORITY_MEMC` 70**)를 적고 있습니다. [snoozeGG/LSFG4-Android](https://github.com/snoozeGG/LSFG4-Android) 2026-12-24 사전판은 기본 꺼짐 `Keep 120 Hz (test)`가 더 많은 배터리를 쓴다고 안내합니다. 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 0.25(2026-12-27)가 최신입니다. 반영: 토글 설명(`s_thermal_pause_about`)에 “발열 보호(80)가 투표(70)보다 우선하므로 뜨거울 때 다시 투표해도 실제 모드는 60Hz에 머물 수 있다”는 주의와 출처를 넣고, 토글 기본값을 **OFF**로 두었습니다.
- **v0.1.4 심층 감사 수정(요약):** `Broker.tell()` 스레드 시작 실패 시 `tellWriter` 고착, `Broker.run()`의 `appops` 출력 스트림 누수, `MainActivity.act()`/`reread()`/`applyBackup()`이 `Error`·예외에서 플래그 고착 또는 무응답이 되던 문제, `Vrr.mask` 누락 슬랙 인커밍 웹훅·GitLab 러너 토큰(`glrt-` 등)·X API Bearer, JSON 숫자 선행 0(`01`) 오류 코드. 재점검한 `Update`·`Glossary`·`Shortcuts`·`SmoothOsTileService`·`Vrr.clip`·`parseHistory`·ReDoS는 추가 결함이 없었습니다.

## Broker 배터리 온도 폴백 · 주사율 우선순위 참고표 (v0.1.5)

- **Broker `dumpsys battery` 폴백 (`Broker.readBatteryTempC`·`Vrr.parseDumpsysBatteryTemp`):** adb shell(uid 2000)에서 `/sys/class/power_supply/battery/temp` 읽기가 SELinux 제한 등으로 실패할 때를 대비해, sysfs가 `NaN`이면 `dumpsys battery` 출력의 **`temperature: NNN`**(0.1°C 단위, Android BatteryService dump 형식) 줄을 엄격 파싱해 폴백으로 읽습니다. 폴백은 `asks` 스레드에서 `AtomicBoolean`으로 한 번에 하나씩 비동기로 돌고(메인 루퍼를 막지 않음), 결과는 sysfs처럼 20초 캐시합니다. 두 방법 모두 실패하거나 -40..100°C 밖이면 `NaN`(미확인)으로 두고 **발열 일시 중단을 걸지 않습니다**. 새 권한은 없습니다.
  - `Vrr.parseDumpsysBatteryTemp`는 `temperature:` 뒤의 순수 정수(선택적 앞 탭/공백, CR/LF 허용)만 -400..1000까지 허용합니다. 소수(`31.5`), `+`, 뒤따르는 문자, 5자리, 빈 값, 두 개 이상의 temperature 줄(모호함), 64 KiB 스캔 한도에서 잘린 줄은 모두 `NaN`으로 거부합니다.
  - **읽기 출처:** `Broker`는 `batteryTempSource`(`sysfs`/`dumpsys`/`""`)를 `STATUS`에 담습니다. 앱 `ColorOs.readBatteryTempC()`는 Helper가 연결돼 있으며 읽은 값이 있으면 그 값과 출처를 쓰고, 아니면 권한 없는 스티키 `ACTION_BATTERY_CHANGED` 브로드캐스트(`broadcast`)를 씁니다. `Vrr.batteryLine(tempC, source)`(`s_status_battery_src`, 6개 언어)가 120Hz 페이지 배터리 줄·통합 상태 보고서에 `배터리 31.5°C · 읽기 출처: sysfs`처럼 붙고, 진단 요약의 `- 배터리:`·`- 보간 프로그램 배터리 온도:` 줄과 `Doctor.batterySource`·`StatusIn.batterySource`에도 전달됩니다. 읽지 못한 값에는 출처를 붙이지 않습니다.
- **ColorOS 주사율 우선순위 참고표 (`Glossary` `priority_table`, 6개 언어):** `dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot`의 공개 분석표를 근거로 **지문 130 > AOD 121 > 저주사율 표시 110 > 전환 애니메이션 90 > 발열 보호 80 > 투표(`PRIORITY_MEMC`) 70 > 일반 창 요청 0**을 한눈에 보여 줍니다. 숫자는 해외 기기·빌드 분석값이며 OPD2515에서 검증되지 않았음을 주의(`g_priority_table_caveat`)에 함께 적었습니다. 접이식 **쉬운 용어 설명** 카드(`Glossary.IDS`)와 **120Hz Doctor 4번 행** `?` 버튼·행 상세 다이얼로그(`Glossary.termsForDocRow(DOC_ACTIVE)` = `active_mode`, `priority_table`), 투표 접기 버튼에서 보입니다.
- **자체 발굴 (v0.1.5, `web_search` 1회 — 원리만 참고, 코드 미복사):** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README의 **OTA 風險**은 “ColorOS 后续系统更新有可能收紧 `oplusscreenmode` 接口权限校验，届时本方案可能失效”(ColorOS 후속 업데이트가 `oplusscreenmode` 권한 검사를 조이면 실패할 수 있음)라고 경고합니다. 또 “可逆性 — 若开启了其他自适应服务，它们可能在重启后重新提交”(다른 적응형 서비스가 재부팅 후 다시 제출될 수 있음)라고 적습니다. 반영: 투표 접기에 `s_vote_ota_note`(6개 언어)를 추가해 “ColorOS 업데이트(OTA)로 권한 검사가 조여지면 투표·앱별 지정이 거부될 수 있으니 결과는 실제 활성 모드로 확인하라”고 안내합니다. 같은 README의 `forceMaxRefreshRateSettings()`가 `rateId 7`(165Hz)을 `3`(120Hz)으로 되돌리는 동작(화이트리스트 게임 예외)은 이미 본 문서에 기록된 내용과 일치하며 OPD2515(최대 120Hz)에서는 해당되지 않습니다.
- **v0.1.5 심층 감사 수정(요약):** `Vrr.parseActiveMode`의 `Mode{...}` 폴백 키(`id=`·`refreshRate=`·`width=`·`height=`)에 단어 경계 `(?<![A-Za-z0-9_])`를 추가해 `valid=9` 같은 다른 키 안의 조각을 `id`/`width`/`refreshRate`로 오독하던 문제를 수정(가짜 키만 있는 출력은 `parsed=false`). `Vrr.mask`에 Google OAuth 클라이언트 시크릿(`GOCSPX-`), Shopify(`shpat_`/`shpss_`/`shpca_`/`shppa_`/`shpaf_`+32 hex), Figma(`figd_`), Postman(`PMAK-`), HashiCorp Vault(`hvs.`), age 시크릿 키(`AGE-SECRET-KEY-1`) 패턴을 추가. 손으로 만든 `Config`의 null·범위 밖 값이 스스로 파싱 불가한 백업을 내보내던 `exportBackup`을 정규화(기본값·범위 제한·min>peak 보정)했고, `ColorOs.exec`의 reader 스레드 시작 실패 가드, `MainActivity.applyBackup`의 스레드 시작 실패 토스트 가드를 추가. 재점검한 `clip` 서로게이트·JSON 파서·`parseBackup`·`parseHistory`·ReDoS·Update·Glossary·Shortcuts·SmoothOsTileService·MainActivity·ColorOs·Broker는 추가 결함 없음.

## 최근 상태 전환 이벤트 타임라인 · 앱별 프리셋 정렬 · 부팅 직후 재시도 주의 (v0.1.6)

- **최근 상태 전환 이벤트 타임라인 (`Vrr.Event`, `Vrr.EVENT_MAX=12`, 새 권한 없음):** 투표·자동 재투표 실행, 발열 일시 중단 진입(`40.0°C+`)·자동 재개(`38.0°C-`), 활성 모드 변화, 재부팅 같은 핵심 전환을 **시각 + 짧은 요약**으로 이 기기의 `SharedPreferences`(`settings` / `eventTimeline`, JSON schema 1, **최대 12건·4 KiB**)에만 기록합니다. 외부로 보내지 않으며 새 권한도 없습니다.
  - **종류(7):** `EV_VOTE_ON`·`EV_VOTE_OFF`(수동 120Hz 투표 성공), `EV_AUTO_REVOTE`(Broker `STATUS.revotes` 증가), `EV_THERMAL_PAUSE`(`thermalPaused` false→true, 배터리 온도 예: `40.2`), `EV_THERMAL_RESUME`(true→false · 토글이 켜져 있고 온도를 읽었으며 **38.0°C 이하**일 때만), `EV_ACTIVE`(활성 모드 `60.00>120.00` Hz), `EV_REBOOT`(이전 부팅 기록이 있을 때 재부팅 감지).
  - **동일 상태 중복 스팸 방지:** 마지막 이벤트와 종류·상세가 같으면 새 줄을 만들지 않고 **시각만 갱신**합니다(`Vrr.appendEvent`). 12건을 넘으면 가장 오래된 것부터 지워지는 링 버퍼입니다.
  - **안전성:** 상세 값은 `40.2`·`120.00`·`60.00>120.00`처럼 숫자·점·`>`만 허용(`Vrr.eventDetail`)하므로 타임라인에 임의 텍스트·제어 문자·주입 문자열이 들어갈 수 없습니다. JSON은 4 KiB 상한이고, 잘린·손상된 텍스트만 완전한 `{...}` 항목을 구제하며(`salvageEvents`), 완전하지만 다른 스키마/모양인 문서는 통째로 거부합니다. 알 수 없는 종류·음수 시각·비문자 detail도 거부합니다.
  - **관찰 경로:** 앱이 열려 있는 동안 1초 갱신(`refreshSmooth`)에서 Broker `STATUS`(revotes·thermalPaused·batteryTempC·curHz)와 활성 모드를 비교해 기록하고(`ColorOs.observeEvents` → `Vrr.eventDiff`), 진단(`diagnoseLocked`)의 활성 모드 읽기(`ColorOs.noteActiveEvent`), 수동 투표(`ColorOs.recordVote`), 재부팅 감지(`ColorOs.checkReboot`)에서도 기록합니다. 첫 관찰은 기준값만 저장하고 이벤트를 만들지 않습니다. 앱이 닫혀 있는 동안의 전환은 기록하지 않습니다(새 권한 없는 상시 감시는 하지 않음).
  - **표시:** 120Hz 페이지의 접이식 **진단 · 로그** 카드 아래 `최근 상태 전환 이벤트 (최대 12건)` 목록(항상 `Vrr.mask` 적용), **진단 요약 복사본**의 `- 최근 상태 전환 이벤트 (최대 12건):` 줄(전체가 `Vrr.mask`됨), **통합 상태 보고서**(`Vrr.stateReport`의 `StatusIn.events`)의 같은 구역(복사·공유 전 `Vrr.mask` 적용). 최신순이며 이벤트가 없으면 `기록된 이벤트가 없습니다.`를 보여 줍니다.
- **앱별 프리셋 정렬 칩 (`Vrr.sortApps`, 6개 언어):** 앱별 주사율 접기의 검색·`전체 / 지정됨 / 미지정` 필터 칩 아래에 **`이름순` / `주사율순` / `미설치 아래로`** 컴팩트 정렬 칩 3개를 추가했습니다(12sp, 기존 4칩과 같은 줄바꿈 허용 방식).
  - `이름순`: 앱 이름(대소문자 무시·공백 접기; 이름이 비면 패키지명) → 패키지명 순.
  - `주사율순`: 저장된 프리셋의 **실제 Hz 내림차순**(165→144→120→90→60), 미지정(`RATE_OFF`·잘못된 id)·프리셋 없는 앱은 0으로 보고 뒤에 이름순.
  - `미설치 아래로`: 설치된 앱을 이름순으로 먼저, `(미설치)` 앱을 이름순으로 뒤에.
  - 중복·null 패키지는 한 번만 남기고, null 맵·라벨·predicate도 예외 없이 처리합니다. 정렬은 체크박스 뷰를 다시 배열할 뿐 체크 상태를 잃지 않으며, 검색어·필터·`(미설치)` 라벨·`[미설치 프리셋 정리]`와 그대로 호환됩니다.
- **자체 발굴 (v0.1.6, `web_search` 1회 — 원리만 참고, 코드 미복사):** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)(2026-12-24 생성, ColorOS 17 포팅용 KernelSU 모듈) README는 부팅 스크립트가 `service call oplusscreenmode 4 i32 1 i32 3`을 **성공할 때까지 반복 재시도**하고(`service.sh`) 시스템이 완전히 올라온 뒤(`boot-completed.sh`) 한 번 더 투표한다고 적습니다 — 이유는 “**开机早期 binder 服务还没注册**”(부팅 초기에는 바인더 서비스가 아직 등록되지 않음). 같은 README는 ColorOS touch-idle(OTI)의 **SW(렌더만 60Hz, 패널은 120Hz 유지)·HW(패널 모드를 60Hz로 전환)** 두 전략과 `mTimeOut=3500`, `oplus_vrr_config.json`을 부팅 때 한 번만 읽는다는 점도 다시 확인해 줍니다(기존 기록과 일치).
  - **반영:** 재부팅 배너 안내에 `s_reboot_wait_note`(6개 언어)를 추가했습니다 — “재부팅 직후에는 시스템 서비스가 아직 준비되지 않아 투표·프리셋 재적용이 실패할 수 있습니다. 실패하면 몇 초 뒤 다시 시도하세요.” 배너가 꺼져 있어도 재부팅 안내(`s_reboot_notice_about`)의 내용과 함께 같은 주의를 설명하고, 이 문서·`THIRD_PARTY.md`·`CHANGELOG.md`·릴리스 노트에 출처를 남겼습니다. OPD2515에서 실패 구간을 직접 측정하지 않았습니다.
- **v0.1.6 심층 감사 — `Vrr.mask` 프로파일링·필요 조건 가드 (ReDoS):**
  - 적대 입력 94종을 정규식별로 계측한 결과 최대 ~310ms의 원인은 단일 패턴이 아니라 **약 90회의 비앵커 스캔이 매번 20만 자를 훑는 누적 비용**(~135ms)과 `key=value` 정규식의 `[A-Za-z0-9_-]*` 백트래킹(74ms)이었습니다.
  - 각 규칙 앞에 **원문에서 한 번 계산한 필요 조건 가드**를 두었습니다(예: MAC은 `:` 5개 이상, IPv6는 `::` 또는 `:` 2개 이상, 전화번호는 숫자+구분자, 이메일은 `@`, URL 자격 증명은 `://`와 `@`, PEM은 `-----BEGIN `, 토큰은 각 접두 문자열, `key=value`는 구분자+키워드). 필요한 리터럴이 원문에 없으면 그 정규식은 절대 매칭될 수 없으므로 의미는 바뀌지 않습니다.
  - 이전 구현과의 **출력 동등성 4,146건(차이 0)**을 확인했고, 적대 입력 최대 시간은 **약 310ms → 74ms**(그것도 `News` 입력), `mask` 최악 입력은 **~30ms**, ReDoS 전체는 **7.6초 → 1.3초**로 줄었습니다. `VrrTest`의 ReDoS 상한은 10초 → 5초로 조였고, 적대 입력을 104종으로 늘렸습니다.
- **v0.1.6 심층 감사 — 그 밖의 수정:** `parseHistory`/`parseEvents`가 정상 파싱되는 다른 `schema`/모양의 JSON에서도 항목을 구제하던 문제를 수정(이제 파싱이 실패한 잘린·손상된 텍스트만 구제). `exportBackup`이 허용 목록 밖 `theme`/`language`를 그대로 내보내 스스로 파싱에 실패하던 문제를 `THEMES`/`LANGUAGES` 검증(밖이면 `"system"`)으로 수정. `Broker.readBatteryTempC`의 비동기 `dumpsys battery` 폴백이 늦게 끝나 새 sysfs 읽기를 덮어쓸 수 있던 경합을 세대 카운터(`batteryGen`)로 방지. `Vrr.VERSION_CODE=16`, `Update.VERSION=0.1.6`, Manifest versionCode 16 / versionName 0.1.6. `Update.java`·`Glossary.java`·`Shortcuts.java`·`SmoothOsTileService.java`·`MainActivity.java`의 360dp 줄바꿈·접기·잠금·NPE·마스킹 재점검에서는 추가 결함이 없었습니다. **권한 9개 그대로, 새 `.github/workflows` 없음.**

## 이벤트 비우기 · News 선형 파싱 · 다중 기기 adb 주의 (v0.1.7)

- **이벤트 비우기 버튼 (`[이벤트 비우기 (N건)]`, v0.1.7):** 접이식 **진단 · 로그** 카드의 최근 상태 전환 이벤트 구역에 이벤트가 1건 이상일 때만 버튼을 표시합니다(0건이면 숨김). 순수 `#FFFFFF`/`#000000` 불투명 `Ui.dialog`가 실제로 지울 개수를 보여 주고, 확인하면 `ColorOs.clearEvents()`가 **`eventTimeline`만** 삭제합니다. 점검 이력(`doctorHistory`)·앱 프리셋(`appRate.*`)·설정·120Hz 투표·등록과 전환 기준선(`evSeen`/`evRevotes`/`evThermalPaused`/`evActive`)은 유지하므로 비운 뒤 같은 상태가 다시 이벤트로 기록되지 않습니다.
- **`News.read` 선형 파싱 (v0.1.7):** v0.1.6 ReDoS에서 남은 최대 시간은 `News`(2만 줄 목록 약 74~80ms)였습니다. 줄마다 `String.matches`로 정규식을 컴파일하던 것을 없애고 같은 문법을 문자 검사로 처리합니다(`app`/`engine` 줄, 1~4자리 버전·`.` 그룹 1~3회, 1~6자리 api/number, `final|trial` 뒤 필수 공백, `|` 첫 위치 분리, Java `.*`가 CR·NEL·LS·PS에서 멈추는 규칙까지 동일). 이전 구현과 35,438건 비교 0차이이고, PC JVM에서 2만 줄 engine 목록이 약 2.4ms로 줄었습니다.
- **자체 발굴 (v0.1.7, `web_search` 1회 — 원리만 참고, 코드 미복사):** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README의 “多台设备同时在线时请用 `-Serial` 明确选择目标” — PC에 여러 기기가 연결돼 있으면 `adb`가 대상을 고르지 못해 실패할 수 있으므로 `-s <시리얼>`(또는 스크립트의 `-Serial`)로 지정하라는 주의를 **확인 · 복구 명령** 접기 안내(`s_cmd_multi_note`, 6개 언어)로 반영했습니다. 시리얼은 `adb devices`로 확인합니다. OPD2515에서 다중 기기 연결을 직접 시험하지 않았습니다.
- **v0.1.7 심층 감사 — 수정:** `Vrr.mask` 누락 패턴(Square `sq0atp-`/`sq0csp-`, Sentry `sntrys_`/`sntryu_`, GitLab 배포 토큰 `gldt-`, Airtable PAT `pat<14>.<64>`, Microsoft Teams 웹훅 URL `*.webhook.office.com/webhookb2/…`·`outlook.office.com/webhook/…`) 추가, `Vrr.clipCodePoints`가 잘린 끝에 외톨이 하이 서로게이트를 남기던 문제 수정, 이벤트 타임라인 기준선 읽기/쓰기(`observeEvents`/`noteActiveEvent`)를 `EV_LOCK` 하나로 직렬화, `MainActivity`의 백그라운드 스레드 시작 실패(홈 업데이트·연결·엔진 선택/신뢰·등록 해제·의견/진단 복사·키 확인·초기 진단)를 공용 `bg()` 가드로 수정하고 실패 시 버튼·`smoothStarted`를 되돌리도록 함. JSON 파서는 리터럴 뒤 쓰레기·쉼표 누락·이스케이프로 만든 중복 키를 이미 거부하며 회귀 테스트를 추가했습니다. `Vrr.VERSION_CODE=17`, `Update.VERSION=0.1.7`, Manifest versionCode 17 / versionName 0.1.7. **권한 9개 그대로, 새 `.github/workflows` 없음.** 우선순위 참고표·`mTimeOut=3500` 등 기존 해외 자료 관찰은 그대로입니다.

## 기기 시리얼(-s) · 사업자등록번호 선형 스캔 · 전역 투표 peak_refresh_rate (v0.1.8)

- **확인 · 복구 명령의 선택형 기기 시리얼(-s) 입력칸 (v0.1.8):** PC에 여러 기기가 연결돼 있을 때 `adb`가 대상을 고르지 못하지 않도록, 접이식 **확인 · 복구 명령 (CMD / PowerShell / Shell)** 영역에 선택형 **기기 시리얼 (-s)** 입력칸을 두었습니다. 비워 두면 기존 `adb ...` 그대로이고, 입력하면 allowlist `^[A-Za-z0-9._:-]{1,64}$`을 통과한 값만 `adb -s <시리얼> ...`로 반영합니다. 공백·따옴표·`;`·`&`·`|`·`$`·백틱·줄바꿈·`/`·`@`·`=`·NUL 등은 거부하고 **명확한 오류 안내만 보여 주며 적용하지 않습니다**(거짓 명령을 만들지 않음). 순수 함수 `Vrr.validSerial`·`Vrr.cleanSerial`(양끝 유니코드 공백/줄바꿈만 정리)·`Vrr.withAdbSerial`(줄 단위로 `adb ` 명령 줄에만 `-s <시리얼> `을 삽입, 주석·줄바꿈 `\r\n`/`\n` 보존, 이미 `-s`가 있는 줄은 그대로)을 사용하며, 복사용 명령 3탭·`[현재 상태 확인 4줄 복사]`·`[Doctor 조치 필요 항목만 복사]`·Doctor 행별 명령과 행 다이얼로그에 모두 적용됩니다. 시리얼은 `adb devices`로 확인하며, 기기 로컬 설정(`adbSerial`)에만 저장하고 **백업 JSON에는 포함하지 않습니다**. OPD2515·실제 PC의 다중 기기 환경에서 시험하지 않았습니다.
- **`Vrr.mask` 사업자등록번호 선형 스캔 (`mask biz number long`, v0.1.8):** v0.1.7에서 남은 최대 시간(약 52~56ms)은 `(?<!\d)\d{3}-\d{2}-\d{5}(?!\d)` 규칙과 주변의 반복 `contains`/정규식 스캔이 180KB 입력을 훑는 비용이었습니다. 규칙을 선형 문자 스캔 `Vrr.maskBizNumbers`로 바꾸고(앞·뒤 ASCII 숫자 경계, `[number]` 치환, 이전 정규식과 동일한 출력), `MaskScan` 문자 존재 표와 필요 조건 가드(최대 숫자 연속 길이, 최대 16진수 연속 길이, 전화 4-4-4-4 모양, MAC 대시 5개 모양)를 추가했습니다. 이전 구현과 41,771건 비교 0차이, 적대 입력 `mask biz number long` 약 55ms → 약 6~15ms(PC JVM, 워밍 후)입니다.
- **자체 발굴 (v0.1.8, `web_search` 1회 — 원리만 참고, 코드 미복사):** [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README·코드 분석은 전역 투표(`requestRefreshRate`, `PRIORITY_MEMC` 70)가 켜져 있으면 ColorOS 17의 `overridePeakRefreshRateIfNeed()`가 `peak_refresh_rate` 설정값을 투표한 주사율로 자동으로 올릴 수 있고, `min_refresh_rate`를 손으로 고정할 필요가 없다고 설명합니다(앱 전환 애니메이션 90 같은 더 높은 우선순위에서는 잠시 낮아질 수 있음). 반영: **주사율 방어** 접기의 투표 안내(`s_vote_peak_note`, 6개 언어)에 이 동작과 출처·OPD2515 미검증을 적었습니다. 실제 OPD2515에서 `peak_refresh_rate`가 자동으로 바뀌는지는 확인하지 않았습니다.
- **v0.1.8 심층 감사 — 수정:** `Vrr.looksLikeInjection`의 `.*[...].*` 정규식이 줄 종결자를 넘지 못해 줄바꿈이 2개 이상인 값을 통과시키던 버그(문자 단위 선형 검사로 교체), `Vrr.clip`/`Vrr.clipCodePoints`가 잘린 끝에 외톨이 **로우** 서로게이트를 남기던 문제, `Broker`의 스레드 시작 실패 가드(`ask` 감시·리더·닫기·`revoke`·`shell`), `ColorOs.clearPresets(Context)` null 가드, `Vrr.mask` 누락 패턴(GitLab `glptt-`/`glsoat-`, PlanetScale, Brevo `xkeysib-`)을 추가·수정했습니다. `Vrr.VERSION_CODE=18`, `Update.VERSION=0.1.8`, Manifest versionCode 18 / versionName 0.1.8. **권한 9개 그대로, 새 `.github/workflows` 없음.**

## 시리얼 지우기 · sortApps 정렬 키 · Android 12 호환 감사 (v0.1.9)

- **기기 시리얼 `[지우기]` 컴팩트 버튼 (v0.1.9):** 접이식 **확인 · 복구 명령 (CMD / PowerShell / Shell)** 영역에서 기기 시리얼(-s) 입력칸 옆에 `[지우기]` 버튼을 두었습니다. 입력칸에 값이 있거나 저장된 유효 시리얼(`adbSerial`)이 있을 때만 표시합니다(`Vrr.hasSerialToClear`). 누르면 입력칸·저장값·오류 문구를 모두 지우고 3탭 명령을 다시 만들어 **현재 상태 확인 4줄·Doctor 조치 필요 항목·Doctor 행별 명령**이 기본 `adb ...` 형식으로 즉시 돌아갑니다. 360dp에서는 입력칸이 남는 너비(`weight 1`)를 차지하고 버튼은 컴팩트(48dp 높이·가변 너비)로 다음 줄에 감쌀 수 있습니다. OPD2515 실기기에서는 확인하지 않았습니다.
- **`Vrr.sortApps` 정렬 키 사전 계산 (v0.1.9):** 앱별 주사율 목록 정렬에서 비교기마다 라벨 조회·`foldSpaces`·소문자 변환·주사율/설치 확인을 반복하던 것을 패키지당 한 번만 계산하는 Schwartzian transform으로 바꿨습니다. 출력은 이전 구현과 40,000건(무작위 10,000세트×4정렬) 비교 0차이이고, PC JVM에서 적대 입력 `sortApps huge`(2,000개)가 이전 약 20ms → 새 약 3ms(각 7회 최솟값)입니다. `VrrTest` ReDoS 120종 최대는 `mask keyword colon long` 약 40ms이고 전체는 약 0.87초입니다.
- **자체 발굴 (v0.1.9, `web_search` 1회 — 원리만 참고, 코드 미복사):** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases)의 **0.25** 릴리스(2026-12-27)는 **2026-12-28에 앱 버전과 이름은 그대로 둔 채 배포 파일만 엔진 3이 든 것으로 바꿨습니다**(“이미 설치했다면 업데이트 확인으로 엔진만 받으면 됩니다”). 그래서 같은 `0.25`라도 파일의 엔진이 2 또는 3일 수 있습니다. 반영: **출처 · 라이선스** 접기에 `s_upstream_engine_note`(6개 언어)를 추가해 SmoothOS 0.1.9는 엔진 2가 든 0.25 스냅샷 기반이며 상류 파일을 자동으로 받지 않으니 엔진 번호를 앱 버전과 따로 확인하라고 안내했습니다. SmoothOS에 엔진 3을 넣거나 상류 파일을 받아오지는 않았습니다.
- **v0.1.9 심층 감사 — 수정:** `minSdk 31`(Android 12/12L)에서 API 33 전용 메서드(`ByteArrayOutputStream.toString(Charset)` — ColorOs `Sink.text`·Broker `Out.text`, `InputStream.transferTo` — Broker `unpack`, `InputStream.readAllBytes` — MainActivity `legal`, `Files.readString` — Broker 배터리 온도·용량·충전 상태 3곳)를 호출해 `NoSuchMethodError`로 스레드가 죽을 수 있던 문제를 모두 API 1/26 방식으로 바꿨습니다. 컴파일 클래스의 메서드 참조를 Android 35 `api-versions.xml`과 대조해 API 31 초과 참조가 0개임을 확인했습니다. `Broker.ask`가 출력 EOF 뒤에도 남은 자식을 `waitFor(1s)` 실패 시 `destroyForcibly`로 끝내도록 고쳤고, `Vrr.mask`에 New Relic `NRAK-`·Grafana `glsa_`·SonarQube `squ_`·RubyGems `rubygems_`·Pinecone `pcsk_`·Netlify `nfp_`와 Azure `AccountKey`/`Subscription-Key` 키=값 패턴을 추가했습니다. `Vrr.VERSION_CODE=19`, `Update.VERSION=0.1.9`, Manifest versionCode 19 / versionName 0.1.9. **권한 9개 그대로, 새 `.github/workflows` 없음.**

## 다이얼로그/화면에서 확인하는 것

- `dumpsys oplus_vrr_service`에서 `TouchIdle switch: true hw: true sw: true adfr: true`와 `TouchIdleBean{ mEnable=..., mHwEnable=..., mSwEnable=..., mTimeOut=3500, mLowestRate=60 }`을 파싱합니다. (실제 스위치는 `mEnable`, `TouchIdle switch`는 기기 능력 표시)
- `oplus_vrr_config.json`의 네 키 값과 없는 키를 표시합니다.
- PID 1 마운트 네임스페이스의 마운트 상태, 현재 주사율/패널 최대 주사율, 지원 주사율 목록(`Display.getSupportedModes()`), 실제 활성 모드(`cmd display get-active-mode 0`), `dumpsys display`의 `mActiveModeId`·`PRIORITY_*` 투표 요약, 앱별 지정 마지막 요청, peak=1 전략 상태, 마지막 120Hz 투표 상태를 표시합니다.
- 진단 텍스트는 `Vrr.mask()`로 시리얼·MAC·IP·와이파이 이름·이메일·토큰·PEM 개인키·Bearer/Basic 인증·Cookie·lowerCamelCase 비밀키·따옴표 값·긴 16진수·IMEI류를 가린 뒤 복사합니다.

## 정직한 한계

- OPD2515 순정/임시 루팅 실기기 검증 전입니다.
- 비루팅에서는 TouchIdle JSON 자체를 끌 수 없습니다.
- `force_pad_floor_fps`는 60Hz까지만 올립니다.
- `service call oplusscreenmode`(4번 투표·12번 앱별)의 adb shell 권한 동작, `cmd display get-active-mode 0`의 셸 출력, `settings put` 반영, 자동 재투표의 실제 효과, `peak/min=1` 전략의 효과는 기기에서 확인이 필요합니다.
- 앱별 지정·전역 투표는 메모리 상태라 재부팅 시 사라지며, 발열·AOD·TouchIdle이 더 우선할 수 있습니다.
- 게임 어시스턴트 우회는 공식 문서·실기기 검증이 없는 커뮤니티 제보입니다.
- v0.0.3의 빠른 설정 타일 표시·동작, 지원 주사율 감지, `dumpsys display` 필터 출력 형식, 전역 투표와 앱별 지정의 배타성, 글꼴 배율 상한·대화상자 렌더링은 OPD2515에서 확인 전입니다.
- v0.0.4의 앱별 프리셋 원탭 재적용과 앱별 성공/거부 요약, `dumpsys SurfaceFlinger --timestats`의 `displayRefreshRate` 출력 형식·`-enable` 동작, 업데이트 리다이렉트 allowlist 동작은 OPD2515에서 확인 전입니다.
- `oplus_vrr_config.json`의 `adfr_enable`은 패치하지 않으며, ADFR 3.0 정적 1Hz 강하는 OPD2515에서 확인하지 않았습니다.
- v0.0.6의 120Hz Doctor 카드(7항목 분류·먼저 할 일 가이드·전체/조치 필요 필터·마스킹 복사), 목록 검색과 프리셋 전체 초기화, ADFR(`adfr`) 표시는 OPD2515에서 확인 전입니다.
- v0.0.5의 실제 표시 FPS 측정 UI(`-enable`/`-dump -clear`/`-disable` 동작, `displayRefreshRate` 출력 형식, `fpsVerdict` 판정), 동적 바로가기 표시, 재부팅 배너(`boot_id` 비교)는 OPD2515에서 확인 전입니다.
- v0.0.7의 `?` 용어 설명 버튼·접이식 용어 설명 카드 배치(360dp·태블릿 가로), `[현재 상태 확인 4줄 복사]`·`[Doctor 조치 필요 항목만 복사]`의 클립보드 내용과 PowerShell/CMD 실제 실행, `s_vote_priority_note` 표시는 OPD2515에서 확인 전입니다. 우선순위 70/140 표·140레벨 강제 잠금의 발열·AOD 무시·“잠금 성공 표시에도 실제 60Hz” 사례는 해외 기기·해외 앱 보고이며 OPD2515에서 같다고 단정하지 않습니다.
- v0.0.8의 백업 복원 Diff 미리보기 대화상자 줄바꿈(360dp·태블릿 가로), 마지막 점검 시각 표시와 24시간 판정, What's New 배지 배치와 TalkBack 닫기 포커스 이동, 최고 미만 peak/min 안내 표시는 OPD2515에서 확인 전입니다. 최고 미만 고정의 한계와 165Hz 유휴 33Hz 관찰은 해외 기기·앱 보고입니다.
- v0.0.9의 변화 경고 배지·최근 점검 변화 이력 카드·이력 비우기 확인 창의 360dp·태블릿 가로 줄바꿈과 TalkBack, 비루팅 체크 3가지·자동 재투표 주의문, 8KB 경계 복구 동작은 OPD2515에서 확인 전입니다. 스냅샷은 진단이 완료될 때만 기록되며 비루팅·dumpsys 실패 시 `mount`·`TouchIdle`은 미상으로 비교에서 빠집니다. OPD2515의 120Hz 회복·1~8분 백오프는 상류 qoqoqi의 보고이며 OPD2515에서 직접 재현하지 않았습니다.
- v0.1.0의 자동 재투표 백오프(1→2→4→8분·안정 60초 해제·시계 역행 처리)의 실기기 효과, 120Hz 페이지 상태 줄·접기 안내·초기화 버튼·통합 보고서의 360dp·태블릿 가로 줄바꿈과 TalkBack, `lastRevoteHz` 표시는 OPD2515에서 확인 전입니다. 백오프는 보간 프로그램(Broker)이 도는 동안에만 유지되며, 앱을 다시 열거나 보간을 끄면 초기화되고 브로커 미연결 시 `모름`/`확인 불가`로 표시됩니다. “되돌린 횟수와 직후 주사율을 진단에 남긴다”는 점과 0.24의 ColorOS 120Hz 요청 제외는 상류 qoqoqi의 기록입니다.
- v0.1.1의 Doctor 행 탭 다이얼로그(판정·근거·용어·복사 명령)의 360dp·태블릿 가로 레이아웃과 TalkBack, `[보고서 공유]`의 Android 공유 시트 동작·공유 대상 앱, 활성 모드 주의점 표시, Glossary 2개 추가는 OPD2515에서 확인 전입니다. 행 다이얼로그의 명령은 복사 전용이며 앱이 실행하지 않습니다. “맨 앞 앱이 스스로 낮은 주사율을 요청할 수 있다”는 점은 상류 qoqoqi 0.23.3의 기록이며 OPD2515에서 직접 재현하지 않았습니다.
- v0.1.2의 앱 프리셋 필터 칩(전체/지정됨/미지정·개수)·(미설치) 라벨·0건 초기화 버튼, Doctor 요약 배지와 탭 전환의 360dp·태블릿 가로 레이아웃과 TalkBack, 배터리 온도(`ACTION_BATTERY_CHANGED`) 읽기와 40°C 발열 보호 주의 표시는 OPD2515에서 확인 전입니다. 배터리 온도를 못 읽으면 표시하지 않으며, 발열 주의는 배터리 온도만 보는 보수적 안내입니다. `(미설치)` 판정은 이름 없음만 미설치로 보고 제한·오류는 설치됨으로 보수 처리합니다.
- v0.1.3의 `[미설치 프리셋 정리 (N개)]` 버튼·확인 창(최대 20개+외 N개)·삭제 동작, 120Hz 페이지 상태 요약의 `배터리 XX.X°C` 줄과 40°C 발열 보호 캡션, 진단 요약·통합 보고서의 배터리 줄은 OPD2515에서 확인 전입니다. 배터리 온도를 못 읽으면 `미확인`으로 표시하고, 40°C 기준은 보수적 안내입니다. 미설치 판정은 이름 없음만 미설치로 보고 제한·오류는 설치됨으로 처리하며, 정리는 사용자가 확인한 해당 `appRate.*`만 삭제합니다.
- v0.1.4의 `[과열 시 자동 재투표 일시 중단]` 토글·120Hz 페이지 상태 줄·Doctor 4번 행 문장·진단 요약·통합 보고서·백업 Diff의 360dp·태블릿 가로 줄바꿈과 TalkBack, sysfs `/sys/class/power_supply/battery/temp`의 adb shell 읽기 권한과 실제 40°C 이상 일시 중단·38°C 이하 재개 동작은 OPD2515에서 확인 전입니다. 40.0°C/38.0°C는 보수적 기준이며 기기 열 정책 API를 읽은 값이 아닙니다. 온도를 못 읽으면 일시 중단하지 않으며, 앱 표시는 Broker STATUS의 `thermalPaused`(미연결 시 앱 배터리 읽기 기준)를 씁니다.
- v0.1.5의 `dumpsys battery` 폴백(`temperature: NNN`)·asks 스레드 비동기 읽기·읽기 출처(`sysfs`/`dumpsys`/`broadcast`) 표시와 Glossary 우선순위 참고표 대화상자의 높이·줄바꿈은 OPD2515에서 확인 전입니다. sysfs와 dumpsys가 모두 실패하면 배터리 온도는 미확인으로 남고 발열 일시 중단은 걸리지 않습니다. 우선순위 숫자(130/121/110/90/80/70/0)와 OTA 권한 검사 강화 경고는 해외 분석표·README 기반이며 OPD2515에서 검증하지 않았습니다.
- v0.1.6의 최근 상태 전환 이벤트 타임라인(최대 12건·동일 상태 중복 방지·접이식 진단 카드/진단 요약/통합 보고서)과 앱별 프리셋 정렬 칩 3개(이름순/주사율순/미설치 아래로)·재부팅 배너 안내는 OPD2515 실기기에서 확인 전입니다. 타임라인은 앱이 열려 있거나 진단이 실행되는 동안 관찰한 전환만 기록하며(새 권한 없는 상시 감시는 하지 않음), 같은 상태가 이어지면 시각만 갱신하고 12건을 넘으면 오래된 것부터 지웁니다. 부팅 직후 재시도 주의는 해외 ColorOS 17 포팅(파이파)의 부팅 스크립트 관찰을 옮긴 것이며 OPD2515에서 어느 시점까지 실패하는지는 확인하지 않았습니다. `Vrr.mask` 가드 최적화의 출력 동등성은 4,146건의 임시 하네스 비교와 기존 테스트로 확인했으며, 기기에서 보는 마스킹 결과는 같은 규칙을 따릅니다.
- v0.1.7의 `[이벤트 비우기 (N건)]` 버튼·불투명 확인 창의 360dp·태블릿 가로 줄바꿈과 TalkBack, 실제 지우기 동작(점검 이력·프리셋·설정·전환 기준선 유지 포함)은 OPD2515 실기기에서 확인 전입니다. `News.read` 최적화는 PC JVM의 출력 동등성 35,438건 비교·계측 결과이며 기기 ART 속도는 별도 확인하지 않았습니다. 새 `Vrr.mask` 패턴(Teams 웹훅·Square·Sentry·GitLab 배포 토큰·Airtable PAT)은 합성 입력 테스트만 했고 실제 기기 진단 문자열의 오탐·누락은 확인하지 않았습니다. 여러 기기 연결 시 `-s <시리얼>` 안내는 dsk66625 README 관찰을 옮긴 것이며 OPD2515에서 다중 기기 연결을 시험하지 않았습니다. 이벤트 기준선 잠금과 스레드 시작 가드도 실기기에서 OOM을 강제로 재현하지 않았습니다.
- v0.1.8의 시리얼 입력칸·오류 안내문·`-s`가 붙은 명령의 360dp·태블릿 가로 줄바꿈과 TalkBack, 실제 PC에서 여러 기기 중 대상 선택과 복사 실행은 OPD2515·PC에서 확인 전입니다. 시리얼 allowlist·`withAdbSerial`·`maskBizNumbers` 동등성 41,771건과 약 6~15ms 계측은 PC JVM 결과이며 기기 ART 성능은 별도 측정하지 않았습니다. 새 `Vrr.mask` 패턴(GitLab `glptt-`/`glsoat-`·PlanetScale·Brevo `xkeysib-`)과 `overridePeakRefreshRateIfNeed` 안내는 합성 입력·해외 문서 관찰 기반이며 실제 기기 진단 문자열·OPD2515에서 확인하지 않았습니다. `Broker`·`ColorOs` null/스레드 시작 가드는 코드·JVM 컴파일 기준이고 실기기에서 OOM을 강제로 재현하지 않았습니다.
- v0.1.9의 시리얼 `[지우기]` 버튼·입력칸 한 줄 배치의 360dp·태블릿 가로 줄바꿈과 TalkBack, 실제 탭 동작은 OPD2515에서 확인 전입니다. `sortApps` 동등성 40,000건과 약 20ms→약 3ms는 PC JVM 결과이며 기기 ART 속도는 별도로 측정하지 않았습니다. API 33 호환성 수정은 코드·컴파일·메서드 참조 대조 기준이고 Android 12/12L 실기기·에뮬레이터에서 실행해 보지 않았습니다. 새 마스킹 패턴은 합성 입력 테스트만 했으며, 상류 0.25 엔진 3 교체 안내는 Releases 페이지 관찰 기반입니다.
- v0.2.0의 SmoothEngine 3(상류 2026-12-28 엔진 3 셰이더·플랜) 실제 화질·GPU 시간(+0.3~0.5ms/프레임은 상류 PC 측정)과 OPD2515에서의 보간 동작은 실기기에서 측정하지 않았습니다. `Vrr.mask` 가드 동등성 27,310건과 약 31ms→약 2.5ms는 PC JVM 결과이고, API 31 정적 검사는 android-35 `api-versions.xml` 대조이며 Android 12/12L 실기기·에뮬레이터 실행은 하지 않았습니다. 출처·라이선스 접기의 SmoothEngine 안내와 진단·보고서 새 줄의 360dp/태블릿 가로 줄바꿈·TalkBack은 OPD2515 확인 전입니다.
- 재부팅 배너는 앱을 열 때만 동작하며 기본 OFF입니다. 부팅 직후 알림은 새 권한을 추가하지 않기 위해 넣지 않았습니다.

## 참고 자료

- [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) — ColorOS 17 `TouchIdle` 키·`dumpsys oplus_vrr_service`, `dumpsys display`의 `PRIORITY_*`·`mActiveModeId` 형식, `TouchIdle switch` vs `TouchIdleBean.mEnable` FAQ
- [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)
- [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) — `oplusscreenmode` 4/12, rateId 표, `cmd display get-active-mode 0`, 투표 우선순위
- [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) — 빌드별 `IOplusScreenMode` 트랜잭션 표(`tool/tx-tables.md`), 트랜잭션 13/25/17/18, `requestRefreshRateWithToken`, OnePlus 16 `rateId 8 = 185Hz`
- [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) — `peak_refresh_rate`/`min_refresh_rate=1` 최고 주사율 특수값, `Display.getSupportedModes()` 지원 모드 선택, 타일, 전역 잠금과 앱별 고정의 상호 배타
- [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) — ColorOS 17 타일·상태 표시·실기기 검증 공개 방식 참고, SurfaceFlinger 기반 주사율 감시, ColorOS 16+ `peak_refresh_rate=1` 전략, ADFR 3.0 하드웨어 1Hz 강하, v2.0.0의 70레벨(`PRIORITY_MEMC`) vs 140레벨 강제 잠금 위험·실제 물리 `Display.Mode` 검증 원칙
- [FloppyPuff/Framely](https://github.com/FloppyPuff/Framely) — ColorOS 17 `oplusscreenmode` 무토큰 지속 투표·앱별 지정(同首页/自动/60/90/120/144Hz)·"방지 정지 강하" 설명 참고(코드 미사용)
- [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 (0.25 업데이트 확인 5초 재시도·실패 이유 기록 · 0.23.5 ColorOS 120Hz 요청 실험 기능이 0.24에서 내려간 경위)
- [미코 OPPO Find N6 글 (2026-11)](https://meeco.kr/mini/42550604) — TouchIdle이 화이트리스트 외 앱을 터치 2.5초 후 60Hz로 고정, 게임 어시스턴트 추가 앱은 화이트리스트라는 커뮤니티 제보 (v0.0.6)
- v0.0.8 자체 발굴 출처: [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)(최고 미만 90Hz는 설정 키로 고정 불가, `oplusscreenmode` 앱별 지정 필요), [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) 1.1.1(잠금 화면 120Hz·Standard 설정 조건·ColorOS 17 165Hz 유휴 33Hz). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.0.9 자체 발굴 출처: [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.23.5·0.24(OPD2515(Android 17)에서 낮은 주사율 요청을 막는 설정으로 120Hz 회복, 30초에 6회 하락 시 1·2·4·8분 백오프 — 잦은 오르내림이 60Hz 정지보다 보기 나쁘다는 관찰)과 0.23.2(Android 17 주사율 설정 함수 형식 변경). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.0.7 자체 발굴 출처: [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0(70/140레벨 전략·140레벨 발열/AOD 무시 경고·잠금 성공에도 실제 60Hz 사례·물리 `Display.Mode` 검증), [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)(`OplusRefreshRateCore` 우선순위 표: MEMC 70·발열 80·애니메이션 90·AOD 121·지문 130·RATING_TEST 140), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)(50Hz 하한과 120Hz 정수배 아님). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.0 자체 발굴 출처: [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.23.5·0.24 (“되돌린 횟수와 그 직후의 주사율을 진단 기록에 남깁니다”, 0.24에서 ColorOS 120Hz 요청 실험 기능 제외, 0.25 최신 2026-12-27). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.1 자체 발굴 출처: [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.23.3(유튜브 등 맨 앞 앱의 자체 주사율 요청을 Android가 따라 60Hz/30Hz로 내림 — 24fps 영상처럼 자리가 남으면 그대로 둠)과 0.25(2026-12-27 최신). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.2 자체 발굴 출처: [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) CHANGELOG 0.24(2026-12-26 — “화면을 120Hz로 맞추고, 기기가 뜨거워 시스템이 60Hz로 묶을 때도 풉니다”)·0.22.2(“발열 때문에 시스템이 주사율을 낮추면 그대로 따르고”)와 0.25(2026-12-27 최신). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.3 자체 발굴 출처: [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25 README 문제 해결 표(“The device gets too hot → Home → Keep 120 Hz off — Lets the system go down to 60 Hz when hot. 60 fps games are not interpolated meanwhile.”)와 CHANGELOG 0.25(2026-12-27 최신). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.4 자체 발굴 출처: [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)(“投票只说明系统接收的刷新率请求。静止降频、温控或应用策略都可能让实时模式低于目标值” — 투표는 요청일 뿐이라는 설명과 `PRIORITY_MEMC` 70 · 발열 80 표), [snoozeGG/LSFG4-Android](https://github.com/snoozeGG/LSFG4-Android) 2026-12-24 사전판(기본 꺼짐 `Keep 120 Hz (test)` 주의)과 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) 0.25(2026-12-27 최신). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.6 자체 발굴 출처: [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) README(부팅 스크립트가 초기 바인더 서비스 미등록 때문에 `service call oplusscreenmode 4 i32 1 i32 3`을 성공할 때까지 재시도하고 부팅 완료 후 한 번 더 투표함, ColorOS touch-idle의 SW(렌더만 60Hz)·HW(패널 60Hz) 전략과 `mTimeOut=3500`). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.5 자체 발굴 출처: [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README(OTA 風險 — ColorOS 후속 업데이트가 `oplusscreenmode` 권한 검사를 조일 수 있음, 재부팅 후 다른 적응형 서비스가 다시 제출될 수 있음, `OplusRefreshRateCore` 우선순위 표: 지문 130 · AOD 121 · LOWRATE_DISPLAY 110 · 애니메이션 90 · 발열 80 · `PRIORITY_MEMC` 70 · 창 요청 0). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.7 자체 발굴 출처: [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README(“多台设备同时在线时请用 `-Serial` 明确选择目标” — PC에 여러 기기가 연결돼 있으면 `-Serial`/`-s <시리얼>`로 대상을 명확히 고르라는 주의). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.8 자체 발굴 출처: [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) README·코드 분석(전역 투표 시 ColorOS `overridePeakRefreshRateIfNeed()`가 `peak_refresh_rate`를 투표한 주사율로 자동 상향, `min_refresh_rate` 수동 고정 불필요, 앱 전환 애니메이션 중 잠시 하강). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.1.9 자체 발굴 출처: [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases) v0.25(2026-12-27 공개, 2026-12-28 배포 파일만 엔진 3으로 교체 — 앱 버전과 이름은 그대로이고 설치된 앱은 업데이트 확인으로 엔진만 받음). 원리만 참고했고 코드는 복사하지 않았습니다.
- v0.2.0 엔진 3 반영 출처: [qoqoqi/android-frame-interpolation `engine-3` 브랜치](https://github.com/qoqoqi/android-frame-interpolation/tree/engine-3)와 [engine-3 릴리스](https://github.com/qoqoqi/android-frame-interpolation/releases/tag/engine-3)(2026-12-28, GPL-3.0-or-later + `LICENSE-EXCEPTION.md` 출처 표시 예외 — 원본과 같은 라이선스 파일 확인)의 `motion/mplan.py`·`motion/shaders/{mid,mix,near,pick,range}.comp`·`live/java/Plan.java`·`live/engine.txt`(number 3)·`docs/QUALITY_SEARCH.md`. 원문 그대로 반영했으며 SmoothOS 패키지명에 맞춰 `Plan.java`의 package 줄만 바꿨습니다.

## 엔진 3 반영(SmoothEngine 3) · API 31 정적 검사 · Vrr.mask 가드 · 감사 (v0.2.0)

- **상류 2026-12-28 엔진 3 조사:** [qoqoqi/android-frame-interpolation Releases](https://github.com/qoqoqi/android-frame-interpolation/releases)의 `v0.25`(2026-12-27 공개)는 2026-12-28에 배포 파일이 엔진 3으로 교체됐고(앱 버전·이름 그대로), 같은 날 `engine-3` 브랜치가 공개되어 엔진 3의 **소스**가 들어 있습니다(변경: `motion/shaders/range.comp` 신규, `mid/mix/near/pick.comp`·`motion/mplan.py`·`live/java/Plan.java`·`live/engine.txt` 변경). `engine-ayn-5` 태그는 AYN·레트로이드 전용판의 엔진 4/5 개선으로 일반판과 별개입니다. 라이선스는 `LICENSE`(GPL-3.0-or-later)와 `LICENSE-EXCEPTION.md`(출처 표시: “Frame interpolation by qoqoqi, https://github.com/qoqoqi/android-frame-interpolation”, 수정 표시, 사칭 금지)가 원본과 바이트 단위로 같은 것을 확인했습니다.
- **엔진 3 소스 실제 반영:** SmoothOS v0.2.0은 위 `engine-3` 소스를 그대로 받아 내장 엔진을 올렸습니다. `live/engine.txt`의 `number`는 3이 되어 앱에는 **SmoothEngine 3**이 들어갑니다. 상류와 다른 파일은 `Plan.java`의 package(`dev.warage.smoothos`)뿐이며, `motion/mplan.py`와 `live/java/Plan.java`의 플랜 일치 검사와 glslang+spirv-val 셰이더 빌드를 통과했습니다. 상류가 밝힌 대가(폭발 장면 겹침·빠른 불꽃 흐림·GPU +0.3~0.5ms/프레임(Retroid Pocket Duo 1080p))와 미확인 범위(일반판은 PC 시험만, 실제 게임·다른 기기 미확인)는 앱 안내와 문서에 그대로 적었습니다.
- **표시 이름 SmoothEngine:** 앱 내 엔진 표시를 `SmoothEngine`(실제 번호 `SmoothEngine 3`)으로 정비했습니다. `Feedback.engine`, 앱 정보·실험실 엔진 줄, 진단 요약의 `- SmoothEngine: SmoothEngine 3 · 내장 엔진: SmoothEngine 3` 줄, 통합 상태 보고서의 `SmoothEngine: SmoothEngine 3 (내장 엔진 3)` 줄(`StatusIn.engine/engineBuiltin`, 6개 언어 `s_report_engine`)이 해당합니다. 상류 저작자·라이선스 고지는 `THIRD_PARTY.md`, APK `assets/legal/`, 앱 **출처 · 라이선스** 접기·앱 정보(`s_credit_text`·`s_credit_engine`·`s_upstream_engine_note`, 6개 언어)에 그대로 남아 있습니다.
- **API 31 정적 검사 (`tools/api_check.py`):** `tools/test.sh`에 추가했습니다. 소스 금지 패턴(주석·문자열 제거)을 항상 검사하고, Android SDK의 `platforms/android-35/data/api-versions.xml`이 있으면 `app/src`·`live/java`·`live/*.java`를 `--release 11`로 컴파일해 `javap`의 모든 메서드·필드·클래스 참조를 Android API 표와 대조합니다(상속·인터페이스 따라 `since` 해석, `java.nio.*Buffer`의 `@CovariantReturnType(presentAfter=28)` 공변 반환만 예외 인정). 이 검사에서 `live/Live.java`의 `SurfaceControl.Transaction.setPosition(SurfaceControl, float, float)` 직접 호출이 public API 33부터임을 찾아 리플렉션으로 고쳤습니다(그 전에는 숨김 API라 Android 12/12L에서 실행 시 `NoSuchMethodError` 위험). 결과: 103클래스 10,084개 참조, API 31 초과 0개.
- **`Vrr.mask` 키워드:값 선형 가드:** `hasKeywordValueShape(low)`가 원문 소문자에서 모든 `:`/`=` 뒤에서 앞으로 정규식과 같은 공백 집합·선택적 따옴표를 건너뛰고 끝 단어가 키워드(공백/`-`/`_` 변형 포함)로 끝나는지 마지막 글자별 표로 확인합니다. 조건이 거짓이면 큰 정규식을 건너뜁니다. PC JVM 각 10회 최솟값으로 `mask keyword colon long` 약 31.0ms → 약 2.5ms, 이전 구현과 27,310건 0차이. ReDoS 128종 최대 약 37ms(첫 호출 JIT 포함)·전체 약 0.9초.
- **감사 수정:** `Vrr.mask` 누락 패턴(Supabase secret key `sb_secret_`·Neon `napi_`·Databricks PAT `dapi`+32hex·Hugging Face org `api_org_`·Grafana 구형 `eyJrIjoi`), `ColorOs.exec` 타임아웃 정리 중 인터럽트 플래그 복원. 그 외 `Vrr`/`ColorOs`/`Broker`/`Update`/`MainActivity`/`Glossary`/`Shortcuts`/`SmoothOsTileService` 전수 재점검에서 고칠 결함은 발견되지 않았습니다. **권한 9개 그대로, 새 `.github/workflows` 없음, 순수 흰/검정 배경·접이식 설정·글꼴 상한 유지.**
- **버전:** `Vrr.VERSION_CODE=20`, `Update.VERSION=0.2.0`, Manifest versionCode 20 / versionName 0.2.0, README 6종·CHANGELOG·docs·`s_whats_new_*`·`s_credit_text` 최신화.

