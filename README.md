# SmoothOS

**한국어** | [English](README.en.md) | [简体中文](README.zh-CN.md) | [繁體中文](README.zh-TW.md) | [日本語](README.ja.md) | [ไทย](README.th.md)

<img src="docs/icon.png" width="160" alt="SmoothOS icon">

안드로이드 화면의 프레임 사이에 새 프레임을 넣어 주는 앱 **SmoothOS**입니다. 오픈소스 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25(엔진 2)** 를 바탕으로, OPPO Pad Mini **OPD2515 (ColorOS 17.0.1.201 CN01)** 의 **TouchIdle(OTI)** 정책 때문에 마지막 터치 후 2.5~3.5초가 지나면 SW 그리기만 60Hz로 떨어지는 문제를 **비루팅(순정)과 임시 루팅(su) 두 모드**에서 최대한 해결하도록 고친 수정판입니다.

- 앱 이름: **SmoothOS** · 패키지: **`dev.warage.smoothos`** · 저장소: [WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS)
- 지금 버전은 **0.0.3** (versionCode 3)이고, 엔진 **2**가 들어 있습니다.
- [**내려받기**](https://github.com/WaraGe/SmoothOS/releases/latest) (`SmoothOS-0.0.3.apk` + `.sha256`) · [변경 내역](CHANGELOG.md) · [ColorOS 17 기술 메모](docs/COLOROS.md)

> [!IMPORTANT]
> **실기기 검증 전입니다.** OPD2515 순정과 임시 루팅 어느 쪽에서도 아직 실기기로 확인하지 않았고, 코드·단위 테스트(JVM)만 통과했습니다. TouchIdle 해제·120Hz 투표·주사율 설정·자동 재투표·게임 어시스턴트 우회는 모두 기기에서 결과를 직접 확인해야 합니다. 앱 안에도 같은 한계를 표시합니다.

---

## 듀얼 모드: 비루팅(순정) + 임시 루팅(su)

| | 비루팅(순정) — 기본 보간 + 주사율 방어 | 임시 루팅(su) — TouchIdle 완전 해제 |
|---|---|---|
| 보간(원본 v0.25 엔진 2) | ✅ | ✅ |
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
- **확인·복구 명령 3종:** Windows CMD(`findstr`, 큰따옴표 안전), PowerShell, Shell — 원탭 복사.
- **출처·라이선스:** 앱 안에서 GPL-3.0, 출처 표시 예외, 함께 쓰는 소프트웨어 전문 보기.
- **아이콘:** 순수 블랙 배경 + 3겹 프레임 보간 모션 심볼 (adaptive icon `#000000` + foreground + legacy/round mipmaps).

---

## 설치와 사용

1. [Releases](https://github.com/WaraGe/SmoothOS/releases/latest)에서 `SmoothOS-0.0.3.apk`를 받아 설치합니다 (Android 12 이상, arm64). 원본과 패키지명이 달라 나란히 설치할 수 있습니다.
2. 보간을 쓰려면 앱의 **연결** 페이지에서 이 기기에 등록하거나(와이파이 + 무선 디버깅) 같은 기기의 adb로 연결합니다. 등록·자동 연결 방식은 원본 v0.25와 같고, **별도 Shizuku 앱은 필요 없습니다** (앱의 adb 셸 도우미가 같은 역할).
3. **120Hz** 페이지에서:
   - 상태 배지(임시 루팅/비루팅)와 TouchIdle·마운트·현재 주사율을 확인합니다.
   - 임시 루팅이면 **TouchIdle 해제 — 임시 루팅(su)** 접기를 열어 적용/복원을 누릅니다. 키 검사 결과가 먼저 보입니다.
   - 비루팅이면 **주사율 방어** 접기에서 120Hz 투표·자동 재투표·설정값을 사용합니다.
   - 비루팅이면 **앱별 주사율 지정 (비루팅)** 접기에서 고른 게임이나 직접 입력한 패키지에 120Hz/144Hz/90Hz/기본(해제)을 지정하고, 상단의 **실제 활성 모드**로 실제 적용을 확인합니다.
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

- **원본:** [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) **v0.25** (엔진 2). Copyright the original author and contributors.
- **라이선스:** **GPL-3.0-or-later** ([LICENSE](LICENSE)) + **출처 표시 예외** ([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)). 함께 쓰는 소프트웨어는 [THIRD_PARTY.md](THIRD_PARTY.md). 보증은 없습니다.
- **SmoothOS 수정 내용:**
  - v0.0.2: 비루팅 앱별 주사율 지정(`oplusscreenmode` 12), 실제 활성 모드 검증(`cmd display get-active-mode 0`), `service call` 반환값 해석, 최고 주사율 특수값 1 전략, 360dp 버튼 세로 배치, 마스킹·백업 JSON·업데이트 태그 감사 수정.
  - v0.0.3: 빠른 설정 120Hz 투표 타일(`SmoothOsTileService`), 지원 주사율 자동 감지와 미지원 칩 비활성 표시, `dumpsys display` 진단, 글꼴 배율 상한·순수 단색 대화상자 감사, 마스킹·파서 강화.
  - 패키지명 `local.fg.control` → `dev.warage.smoothos`, 앱 이름 SmoothOS, 버전 0.0.3(versionCode 3), 새 런처 아이콘(adaptive + legacy + round).
  - ColorOS 17 TouchIdle 해제: `oplus_vrr_config.json` 키 검사·비파괴 사본 패치·`nsenter -t 1 -m mount --bind`·소프트 리부팅·원탭 `umount` 복원·진단.
  - 비루팅 주사율 방어: 120Hz 투표, 보간 중 자동 재투표(쿨다운/배터리/횟수 제한), 5개 주사율 설정 읽기·적용·원상복구, 게임 어시스턴트 안내.
  - 6개 언어 추가 UI, 순수 화이트/블랙 테마(시스템/라이트/다크), 아코디언 설정, WaraGe/SmoothOS 자동 업데이트(진행률·재시도·기존 APK 보존·sha256), 진단 마스킹, 설정 백업/복원 JSON, CMD/PowerShell/Shell 명령 도우미.
- **참고한 외부 자료:** [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) (ColorOS 17 `TouchIdle` 키·`dumpsys oplus_vrr_service` 확인법), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) 및 [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) (`force_pad_floor_fps` 의미, `oplusscreenmode` 투표, ColorOS 설정 한계). 이들의 코드는 셰이더·엔진에 들어 있지 않습니다.
- **추가 참고 자료 (v0.0.2):** [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) (빌드별 `IOplusScreenMode` 트랜잭션 표·`requestRefreshRateWithToken`·`setAppOverrideRefreshRate` 권한), [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) (`peak_refresh_rate`/`min_refresh_rate=1` 최고 주사율 특수값과 앱별 지정). 이들의 코드는 들어 있지 않습니다 · [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya).
- **소스:** [github.com/WaraGe/SmoothOS](https://github.com/WaraGe/SmoothOS) · 원본 [github.com/qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation)

Android, OPPO, OPPO Pad Mini, ColorOS 등 제품 이름은 각 소유자의 상표이며, 이 프로젝트는 해당 회사와 관계가 없습니다.
