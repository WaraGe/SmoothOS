<div align="center">

# SmoothOS

**한국어** | [English](docs/README.en.md) | [简体中文](docs/README.zh-CN.md) | [繁體中文](docs/README.zh-TW.md) | [日本語](docs/README.ja.md) | [ไทย](docs/README.th.md)

<img src="docs/icon.png" width="140" alt="SmoothOS icon">

**안드로이드 화면의 프레임 사이에 새 프레임을 넣어 움직임을 부드럽게 만드는 프레임 보간 앱**

오픈소스 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25(엔진 6)를 바탕으로, OPPO Pad Mini **OPD2515(ColorOS 17)** 에서 마지막 터치 뒤 그리기가 60Hz로 떨어지는 **TouchIdle(OTI)** 문제를 **비루팅(순정)** 과 **임시 루팅(su)** 두 모드에서 해결합니다.

[![Latest release](https://img.shields.io/github/v/release/WaraGe/SmoothOS?label=release&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases/latest) [![Downloads](https://img.shields.io/github/downloads/WaraGe/SmoothOS/total?label=downloads&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/releases) [![Stars](https://img.shields.io/github/stars/WaraGe/SmoothOS?label=stars&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/stargazers) [![Issues](https://img.shields.io/github/issues/WaraGe/SmoothOS?label=issues&color=1F6F5C)](https://github.com/WaraGe/SmoothOS/issues)<br>
[![Android SDK](https://img.shields.io/badge/Android%20SDK-31%2B%20%28minSdk%29%20%C2%B7%2034%20%28target%29-3DDC84)](app/AndroidManifest.xml) [![License](https://img.shields.io/badge/license-GPL--3.0--or--later-blue)](LICENSE) [![Device](https://img.shields.io/badge/OPPO%20Pad%20Mini-OPD2515-1F6F5C)](docs/COLOROS.md) ![Languages](https://img.shields.io/badge/languages-6-555)

[**⬇ 최신 버전 내려받기 (SmoothOS-1.1.0.apk)**](https://github.com/WaraGe/SmoothOS/releases/latest) · [변경 이력 (Releases)](https://github.com/WaraGe/SmoothOS/releases) · [앱 내 사용 설명서 (HTML)](app/guide/사용설명서.html)

지금 버전은 **1.1.0** (versionCode 70) · 패키지 `dev.warage.smoothos` · 내장 엔진 **SmoothEngine 8**

</div>

---

<div align="center">

### 앱 내 사용 안내 화면 미리보기

앱에 들어 있는 사용 설명서(`app/guide/사용설명서.html`)의 실제 화면 안내 이미지입니다.

<table>
  <tr>
    <td align="center"><img src="app/guide/app.png" width="420" alt="홈 화면"><br><sub><b>홈</b> — 언제 켤까요(끄기 / 고른 게임만 / 항상 켜기), 게임 고르기, 게임 중 프레임 표시창</sub></td>
    <td align="center"><img src="app/guide/advanced.png" width="420" alt="화질과 지연"><br><sub><b>화질과 지연</b> — 우선할 것(자동 / 저지연 모드 / 안정 우선), 간격 고르게, 해상도 줄여 처리</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="app/guide/lab.png" width="420" alt="실험실"><br><sub><b>실험실</b> — 30fps 게임을 120fps로, 시험 엔진 받기, 직접 만든 엔진(DLL) 허용</sub></td>
    <td align="center"><img src="app/guide/settings.png" width="420" alt="연결"><br><sub><b>연결</b> — 이 기기에 등록, USB 디버깅·와이파이·알림 상태, 등록 유효 기간</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="app/guide/pair.png" width="420" alt="이 기기에서 등록하기"><br><sub><b>이 기기에서 등록하기</b> — 개발자 옵션·USB 디버깅·와이파이·알림 네 가지를 확인하고 설정에서 코드 넣기</sub></td>
    <td align="center"><img src="app/guide/engine.png" width="420" alt="시험 엔진"><br><sub><b>시험 엔진 · 엔진 DLL</b> — 새 엔진 미리 받기, 직접 만든 엔진을 DLL 파일로 넣기</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="app/guide/about.png" width="420" alt="앱 정보"><br><sub><b>앱 정보</b> — 업데이트 확인, 의견 보내기(로그인 없이 · GitHub 이슈)</sub></td>
    <td align="center"><img src="app/guide/tool.png" width="420" alt="프레임 보간 설치 도구"><br><sub><b>PC 설치 도구</b> — USB 연결 · 설치 · 이 기기에 등록(권장) · 기기에서 사용</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="app/guide/notice.png" width="420" alt="페어링 코드 알림"><br><sub><b>페어링 코드 알림</b> — 페어링 코드를 입력하세요(6자리 코드)</sub></td>
    <td align="center"><img src="app/guide/fps.png" width="140" alt="프레임 표시창"><br><sub><b>프레임 표시창</b> — 게임 중 실제 보간 프레임 수 표시(예: 119 fps · 원본 118)</sub></td>
  </tr>
</table>

</div>

---

## 주요 기능

| 기능 | 설명 |
|---|---|
| **프레임 보간** | **SmoothEngine 8**(상류 engine 6·7·8 소스, 실험실 엔진 선택기 6·7·8)이 화면 프레임 사이에 새 프레임을 넣어 게임·영상을 부드럽게 만듭니다. |
| **120Hz 방어** | 120Hz 투표(`service call oplusscreenmode`), 앱별 주사율 지정과 프리셋 저장·원탭 재적용, 60Hz로 떨어질 때 자동 재투표. |
| **TouchIdle 해제 (임시 루팅)** | 원본 `oplus_vrr_config.json`은 건드리지 않고 사본을 `mount --bind`한 뒤 소프트 리부팅합니다. 원탭 복원, 완전 재부팅 시 자동으로 순정 복귀. |
| **120Hz Doctor** | 연결·TouchIdle·마운트·실제 활성 모드·설정값·투표 충돌·실제 표시 FPS 7가지를 신호등으로 점검하고 조치 명령을 복사해 줍니다. |
| **주사율 도구** | 빠른 설정 타일 1탭 120Hz 투표, 실제 표시 FPS 측정(SurfaceFlinger timestats), 주사율 설정값 읽기/적용/복원, 과열(40°C 이상) 시 자동 재투표 일시 중단, 설정 백업/복원 JSON, 진단 보고서 복사·공유. |
| **앱 내 업데이트** | GitHub Releases에서 새 버전 확인 → SHA-256 검증 → 설치. 한국어·English·简体中文·繁體中文·日本語·ไทย 6개 언어, 순수 화이트/블랙 테마. |

### 비루팅(순정)과 임시 루팅(su) 비교

| 할 수 있는 일 | 비루팅(순정) | 임시 루팅(su) |
|---|:---:|:---:|
| 프레임 보간(SmoothEngine 8) | ✅ | ✅ |
| 120Hz 투표 · 앱별 주사율 지정 | ✅ 보간 도우미로 실행 | ✅ |
| 실제 활성 모드 확인 · 자동 재투표 | ✅ | ✅ |
| 주사율 설정값 읽기/적용/복원 | ✅ | ✅ |
| TouchIdle(`oplus_vrr_config.json`) 끄기 | ❌ 읽기 전용 파티션 | ✅ 사본 bind-mount + 소프트 리부팅 |
| 원탭 복원 | — | ✅ `umount` + 소프트 리부팅 |

> **실기기 검증 전입니다.** 코드와 JVM 단위 테스트만 확인했고, OPD2515에서 TouchIdle 해제·120Hz 투표·주사율 설정·자동 재투표·게임 어시스턴트 우회를 직접 확인하지 않았습니다. 앱에도 같은 한계를 표시합니다.

## 지원 환경

| 항목 | 내용 |
|---|---|
| 기기 | OPPO Pad Mini **OPD2515** (ColorOS 17.0.1.201 CN01) |
| 안드로이드 | Android 12 이상 (minSdk 31) · arm64 |
| 보간 연결 | 앱의 **연결** 페이지에서 이 기기 등록(와이파이 + 무선 디버깅) 또는 같은 기기의 adb · **별도 Shizuku 앱 불필요** |
| 임시 루팅 | **선택** — 비루팅만으로 보간·주사율 방어 사용 가능. su 모드에서만 TouchIdle 해제 |
| 권한 | 9개 (아래 접기 참고) |

## 설치 및 사용법

1. [Releases](https://github.com/WaraGe/SmoothOS/releases/latest)에서 `SmoothOS-1.1.0.apk`를 받아 설치합니다. `.sha256`으로 무결성을 확인할 수 있고, 원본 앱과 패키지명이 달라 나란히 설치됩니다.
2. **연결** 페이지에서 이 기기를 등록하거나(와이파이 + 무선 디버깅) adb로 연결합니다. 임시 루팅(su)이 있으면 su로 실행합니다.
3. **120Hz** 페이지에서 상태 배지(임시 루팅/비루팅)와 TouchIdle·마운트·현재 주사율을 확인한 뒤,
   - 임시 루팅이면 **TouchIdle 해제 — 임시 루팅(su)** 접기에서 적용/복원을 누릅니다(키 검사 결과가 먼저 표시).
   - 비루팅이면 **주사율 방어** 접기에서 120Hz 투표·자동 재투표·설정값을 쓰고, **앱별 주사율 지정 (비루팅)** 접기에서 앱별 주사율을 지정합니다.
4. 재부팅 후에는 **저장한 앱 프리셋 다시 적용 (N개)** 버튼으로 저장한 앱별 주사율을 한 번에 다시 보냅니다.

> **글로벌롬(OPD2516 등):** ColorOS 주사율 서비스(`oplus_vrr_service`)가 없는 ROM에서는 120Hz 투표·앱별 주사율·TouchIdle 해제가 동작하지 않으며 앱이 진단에서 이를 안내합니다.

<details>
<summary><b>설치 전 준비 — 연결과 무선 디버깅</b></summary>

1. 태블릿 **설정 → 태블릿 정보 → 빌드 번호 7번**을 눌러 개발자 옵션을 켜고, **USB(또는 무선) 디버깅**을 켭니다.
2. 앱의 **연결** 페이지에서 **이 기기에서 등록하기**를 열면 개발자 옵션·USB 디버깅·와이파이·알림 네 가지가 켜져 있는지 보여 줍니다.
3. 알림을 허용하면 설정 화면에 6자리 **페어링 코드**가 알림으로 표시되고, 그 코드를 앱에 넣으면 등록이 끝납니다. 등록하면 연결이 끊겨도 와이파이에서 앱 스스로 다시 연결합니다.
4. PC가 있다면 앱에 들어 있는 **프레임 보간 설치 도구**(`app/guide/tool.png`)로 USB 연결 → 설치 → 이 기기에 등록(권장) 순서를 안내받을 수 있습니다. PC가 꼭 필요하지는 않습니다.

</details>

<details>
<summary><b>임시 루팅(su) — TouchIdle 해제 동작 방식</b></summary>

1. `/my_product/etc/oplus_vrr_config.json` 원본은 절대 덮어쓰지 않습니다.
2. 원본에서 `touch_idle`·`hw_enable`·`sw_enable`·`touch_frame_change` 네 키가 모두 있고 true/false인지 먼저 검사하고, 하나라도 없거나 타입이 다르면 아무것도 바꾸지 않고 중단합니다.
3. 통과하면 사본에서 네 값을 모두 `false`로 바꾸고 `nsenter -t 1 -m mount --bind`로 PID 1 마운트 네임스페이스에 연결합니다. 원본 사본은 `/data/local/tmp/smoothos/oplus_vrr_config.original.json`에 보관합니다.
4. 되읽어 네 키가 모두 `false`인지 확인한 뒤 `setprop ctl.restart zygote`(소프트 리부팅)를 보냅니다.
5. **원탭 복원**은 `nsenter -t 1 -m umount` 후 소프트 리부팅합니다. **완전 재부팅**하면 마운트가 풀려 순정으로 돌아갑니다.

전제: Shark-en 등 임시 루팅 + KernelSU에서 SmoothOS 허용. 루트가 없으면 버튼이 비활성되고 비루팅 모드로 동작합니다.

</details>

<details>
<summary><b>비루팅 모드에서 쓰는 명령과 동작</b></summary>

- 120Hz 투표: `service call oplusscreenmode 4 i32 1 i32 3` (해제 `i32 0 i32 3`). 보간 도우미(adb 셸 uid 2000)가 연결되어 있으면 루트 없이 실행합니다.
- 앱별 주사율: `service call oplusscreenmode 12 s16 <pkg> i32 <rateId>` (rateId `1`=90Hz, `2`=60Hz, `3`=120Hz, `4`=144Hz, `7`=165Hz, `0`=해제). 시스템 메모리 상태라 재부팅 시 초기화되므로 저장한 프리셋을 다시 적용합니다.
- 실제 활성 모드 확인: `cmd display get-active-mode 0` (예: `120.00 Hz (Mode ID 1)`). 투표 결과와 실제 적용을 나눠 보여 줍니다.
- 주사율 설정값 5종(`force_pad_floor_fps`, `peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate`, `oplus_customize_screen_refresh_rate`) 읽기/적용/복원, 적용 이력과 원탭 되돌리기.
- 자동 재투표: 보간 중 60Hz로 떨어지면 다시 120Hz 투표를 보냅니다(쿨다운, 배터리 15% 하한, 10분 8회 제한, 30초 안에 2회면 1→2→4→8분 백오프). 과열 시 일시 중단 토글(기본 OFF, 40°C 이상 중단·38°C 이하 재개)과 절전 중 중단이 있습니다.
- 지원 주사율 자동 감지(`Display.getSupportedModes`), SurfaceFlinger timestats 기반 실제 표시 FPS 측정, 앱별 프리셋 검색·필터·정렬·미설치 정리, 설정 백업/복원 JSON.
- 빠른 설정 타일 `SmoothOS 120Hz 투표`, 홈 화면 앱 바로가기(120Hz 페이지 · 앱 프리셋 재적용 · 진단 요약 복사), 재부팅 후 프리셋 재적용 배너.

</details>

<details>
<summary><b>권한 및 주의사항</b></summary>

- 권한은 9개입니다: `INTERNET`·`ACCESS_NETWORK_STATE`(업데이트 확인), `RECEIVE_BOOT_COMPLETED`(부팅 후 프리셋 재적용 안내), `POST_NOTIFICATIONS`·`FOREGROUND_SERVICE`(PC 없이 등록할 때 페어링 코드 알림), `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`(배터리 최적화 제외 화면 열기), `REQUEST_INSTALL_PACKAGES`(업데이트 설치 화면), `SYSTEM_ALERT_WINDOW`(주사율 창의 터치 영역), `WRITE_SECURE_SETTINGS`(등록 시 앱이 직접 부여받아 무선 디버깅을 잠깐 켜는 데 사용).
- **실기기 검증 전입니다.** 코드와 JVM 단위 테스트만 확인했고, OPD2515에서 TouchIdle 해제·120Hz 투표·주사율 설정·자동 재투표·게임 어시스턴트 우회를 직접 확인하지 않았습니다. 앱에도 같은 한계를 표시합니다.
- 비루팅에서는 TouchIdle JSON을 끌 수 없습니다(읽기 전용 파티션, 부팅 때 한 번 읽음). `force_pad_floor_fps`는 유휴 하한을 최대 60Hz까지만 올리며, ColorOS 17은 `peak_refresh_rate`/`min_refresh_rate`를 덮어쓸 수 있습니다.
- 임시 루팅: 완전 재부팅하면 bind-mount가 풀려 순정으로 돌아가고, 소프트 리부팅 중에는 화면이 10~20초 꺼질 수 있습니다. 설정 키가 하나라도 없으면 적용을 거부합니다.
- **글로벌롬(OPD2516 등):** ColorOS 주사율 서비스(`oplus_vrr_service`)가 없는 ROM에서는 120Hz 투표·앱별 주사율·TouchIdle 해제가 동작하지 않으며 앱이 진단에서 이를 안내합니다.
- 업데이트는 GitHub API를 인증 없이 호출하므로 요청이 많으면 일시적으로 403이 날 수 있습니다(재시도 안내).
- 진단 보고서와 공유 내용은 시리얼·MAC·IP·와이파이 이름·이메일·토큰 등을 자동으로 가립니다.

</details>

<details>
<summary><b>자주 묻는 질문</b></summary>

- **루팅 없이 TouchIdle을 완전히 끌 수 있나요?** 아니요. TouchIdle 설정은 읽기 전용 파티션에 있어 부팅 때 한 번만 읽히므로 비루팅에서는 바꿀 수 없습니다. 대신 120Hz 투표·앱별 주사율 지정·자동 재투표로 60Hz 강등을 막습니다.
- **어느 기기에서 동작하나요?** OPPO Pad Mini **OPD2515**(ColorOS 17.0.1.201 CN01) 기준입니다. `oplus_vrr_service`가 없는 글로벌롬(OPD2516 등)에서는 120Hz 관련 기능이 동작하지 않고 진단이 이를 알려 줍니다.
- **소프트 리부팅하면 어떻게 되나요?** 화면이 10~20초 꺼질 수 있고, 다시 켜지면 앱·설정은 그대로 남습니다. 완전히 껐다 켜면 마운트가 풀려 순정으로 돌아가고, **저장한 앱 프리셋 다시 적용 (N개)** 버튼으로 프리셋을 한 번에 다시 보냅니다.
- **앱별 주사율이 재부팅 후 사라졌어요.** 앱별 주사율은 시스템 메모리 상태라 재부팅 시 초기화됩니다. 120Hz 페이지의 **저장한 앱 프리셋 다시 적용 (N개)** 을 누르면 저장해 둔 값을 한 번에 다시 보냅니다.
- **배터리가 뜨거워지면 어떻게 되나요?** 과열 시 자동 재투표 일시 중단 토글(기본 OFF)을 켜면 40°C 이상에서 자동 재투표만 멈추고 38°C 이하에서 자동 재개합니다. 수동 투표·앱별 지정·빠른 설정 타일은 언제든 동작합니다.
- **업데이트 확인이 403으로 실패해요.** GitHub API를 인증 없이 호출하기 때문입니다. 잠시 뒤 다시 시도하세요.
- **원본 앱과 함께 설치할 수 있나요?** 패키지명이 `dev.warage.smoothos`로 달라 나란히 설치됩니다.
- **진단 보고서를 공유해도 개인정보가 안전한가요?** 진단·공유 보고서는 시리얼·MAC·IP·와이파이 이름·이메일·토큰 등을 자동으로 가립니다.

</details>

<details>
<summary><b>사용자 확인 기기</b></summary>

<!-- 사용자 확인 시작: tools/feedback/devices.py -->
| 기기 | 칩 | Android | 확인한 버전 | 제보 |
|---|---|---|---|---|
<!-- 사용자 확인 끝 -->

아직 OPD2515 실기기 확인 전이라 비어 있습니다. 원본 피드백 도구(`tools/feedback/devices.py`)가 이 표를 읽고 씁니다.

</details>

<details>
<summary><b>직접 빌드하기</b></summary>

필요한 도구: JDK 17, Android SDK(`platforms/android-35`, `build-tools/35.0.0`), Android NDK `r27c`, glslang `16.7`, Python 3(`numpy`, `Pillow`), C++ 컴파일러.

```bash
python3 motion/android/build.py <ndk> <glslang> out/motion
python3 app/build.py <sdk> <ndk> <glslang> out/motion/spv out/app <열쇠.jks> <비밀번호.txt>
bash tools/test.sh
```

서명 열쇠는 저장소 밖에 두세요. 구조와 원리는 [docs/HOW_IT_WORKS.md](docs/HOW_IT_WORKS.md) · [docs/BUILD.md](docs/BUILD.md) · [docs/COLOROS.md](docs/COLOROS.md)에 있습니다.

</details>

## 변경 이력

전체 변경 이력은 **[GitHub Releases](https://github.com/WaraGe/SmoothOS/releases)** 에서 볼 수 있습니다. 버전별 상세 노트는 `docs/releases/`에 있습니다.

## 라이선스

**GPL-3.0-or-later**([LICENSE](LICENSE)) + **출처 표시 예외**([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)) · 함께 쓰는 소프트웨어 [THIRD_PARTY.md](THIRD_PARTY.md) · 원본 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25(engine-3). 보증은 없습니다.

Android, OPPO, OPPO Pad Mini, ColorOS는 각 소유자의 상표이며 이 프로젝트는 해당 회사와 관계가 없습니다.

---

<div align="center">

## 사용 후기 · 별(Star) ⭐ · 실기기 제보

<a href="https://github.com/WaraGe/SmoothOS/stargazers"><img src="https://img.shields.io/github/stars/WaraGe/SmoothOS?style=for-the-badge&label=%E2%AD%90%20Star&color=1F6F5C" alt="SmoothOS에 별(Star) 주기" width="170"></a>

**이 앱이 기기에서 잘 동작했다면 ⭐ Star 한 번 눌러 주세요.**<br>
별과 사용 후기는 다른 OPPO Pad Mini 사용자가 이 앱을 찾고 내려받는 데 가장 큰 도움이 됩니다.

</div>

| 무엇을 남기나요 | 어디로 |
|---|---|
| 🐞 **버그 신고** — 앱이 꺼지거나 화면이 이상하거나 기능이 안 될 때 | [버그 신고 이슈](https://github.com/WaraGe/SmoothOS/issues/new?template=bug_report.yml) |
| 📱 **실기기 제보** — 어떤 기능이 동작했고 무엇이 아쉬웠는지 | [실기기 제보 이슈](https://github.com/WaraGe/SmoothOS/issues/new?template=device_report.yml) |
| 💡 **기능 제안** — 있었으면 하는 기능 | [기능 제안 이슈](https://github.com/WaraGe/SmoothOS/issues/new?template=feature_request.yml) |
| ⭐ **사용 후기** — 어떤 게임·앱에서 좋았는지 | [이슈로 남기기](https://github.com/WaraGe/SmoothOS/issues/new) 또는 앱 정보 → **의견 보내기** |

제보할 때 이슈 템플릿이 차례로 물어봅니다.

- **기기 모델** — OPD2515(ColorOS 17 · CN) / OPD2516(글로벌롬) / 다른 기기
- **ColorOS · Android 버전**, **SmoothOS 버전**(versionCode)
- **엔진** — 실험실 → 엔진 선택기 (SmoothEngine 6 · 7 · 8)
- **연결 모드** — 비루팅(순정) / 임시 루팅(su)
- **진단 보고서** — 진단 페이지 → **보고서 복사·공유** (시리얼 · MAC · IP · 와이파이 이름 · 이메일 · 토큰은 자동으로 가립니다)

확인해 주신 기기는 위의 **사용자 확인 기기** 표에 쌓입니다. 새 버전으로 올린 뒤에도 같은 문제가 이어지는지 함께 알려 주시면 큰 도움이 됩니다.
