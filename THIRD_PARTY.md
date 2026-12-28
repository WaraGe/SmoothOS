# 함께 쓰는 소프트웨어

> **SmoothOS 안내 (2026-12-28):** 이 파일은 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25의 것입니다. SmoothOS v0.0.7은 그 원본을 기반으로 한 수정판(GPL-3.0-or-later + `LICENSE-EXCEPTION.md`의 출처 표시 예외)이며, 패키지명을 `dev.warage.smoothos`로 바꾸고 ColorOS 17 TouchIdle 해제·비루팅 주사율 방어·비루팅 앱별 주사율 지정(`oplusscreenmode` 트랜잭션 12)·실제 활성 모드 검증(`cmd display get-active-mode 0`)·최고 주사율 특수값 1 전략·빠른 설정 120Hz 투표 타일(`SmoothOsTileService`)·기기 지원 주사율 자동 감지·`dumpsys display` 진단·6개 언어·순수 화이트/블랙 테마·접이식 설정·자동 업데이트·백업/복원·진단·명령 도우미·새 아이콘을 추가했습니다. v0.0.4는 앱별 주사율 프리셋 영속 저장과 120Hz 페이지 상단 원탭 재적용(앱별 성공/거부 요약, 전역 투표 경고), 백업 JSON `appRates` 선택 필드(최대 128개 검증), SurfaceFlinger timestats `displayRefreshRate` 진단과 명령 3탭 보강, 업데이트 5초 재시도·실패 이유 진단·리다이렉트 allowlist·임시 파일 정리, ReDoS 선형화(따옴표 비밀값 정규식·`serviceResult`)와 회귀 테스트, 단색 팔레트 정리를 추가했습니다. v0.0.5는 120Hz 페이지의 실제 표시 FPS 측정 UI(timestats enable·dump-clear·disable, 투표·활성 모드·실제 표시 FPS 3자 대조와 `fpsVerdict` 판정), 동적 홈 화면 바로가기 3종, 새 권한 없이 앱 실행 시 `boot_id` 비교로 띄우는 재부팅 후 프리셋 재적용 배너(기본 OFF)를 추가하고, `ColorOs.exec`/`Broker.shell`/`Broker.ask`의 스트림·타임아웃·stderr 교착·`AtomicBoolean` 바쁨 잠금, `Vrr.parseTimestats` 소수 경계, JSON 1MB 상한, `force_pad_floor_fps` 내보내기 정규화, `Update.follow` 연결 해제 누수를 감사·수정했습니다. 자체 발굴은 [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)(timestats 실측: 터치 중 120 → 손 뗀 뒤 15초 60 fps, 투표로 회복되지 않음), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)(`force_pad_floor_fps` 스위치 의미 0=50Hz·비0=60Hz와 유지 한계), [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch)(60Hz 미제공 이유)의 공개 설명을 원리만 참고했습니다(코드 미사용). v0.0.6은 120Hz Doctor 원탭 상태 점검 카드(7항목 신호등·먼저 할 일·전체/조치 필요 필터·`Vrr.mask` 복사), 앱별 프리셋 목록 검색(유니코드/전각 공백 접기)과 저장 프리셋 전체 초기화, `adfr` 상태 표시를 추가하고, 시계 역행·서로게이트 절단·마스킹 누락·진단 잠금·브로커 누수·업데이트 URL/버전 재검증·타일 su 확인 등 심층 감사 수정을 반영했습니다. 자체 발굴은 [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)(ADFR 3.0 하드웨어 1Hz 강하 문서, 실제 물리 `Display.Mode` 검증 원칙), [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)(`oplus_vrr_config.json` 키 목록의 `adfr_enable`), [미코 OPPO Find N6 글](https://meeco.kr/mini/42550604)(TouchIdle 화이트리스트·게임 어시스턴트 제보)의 공개 설명을 원리만 참고했습니다(코드 미사용). v0.0.7은 쉬운 용어 설명(`Glossary` `?` 버튼·6개 언어, 한 줄 핵심+한 줄 주의), Doctor 조치 필요 항목·현재 상태 4줄 맞춤 ADB 스크립트(복사 전용, 비루팅/su 구역 분리, allowlist 검증), PRIORITY_MEMC 우선순위 주의 표시를 추가하고 Doctor 설정 pad 범위·특수값 검사, 마스킹(URL 자격 증명·AWS 키 ID·PGP 개인키·`pass=`), ColorOs 바쁨 잠금·readSetting·refreshDoctor, Broker unpack/hud/update/revoke/moved, Update why·포트·install/installed/메모 절단, Shortcuts 백오프, 타일 투표 실패 처리, MainActivity 회전 재구성·null 패키지 방어 등 심층 감사 수정을 반영했습니다. 자체 발굴은 [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) v2.0.0(70레벨 `PRIORITY_MEMC` vs 140레벨 강제 잠금 전략·140레벨 발열/AOD 무시 경고·잠금 성공에도 실제 60Hz 사례·물리 `Display.Mode` 검증 원칙), [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)(`OplusRefreshRateCore` 우선순위 표), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)(50Hz 하한과 120Hz 정수배 아님)의 공개 설명을 원리만 참고했습니다(코드 미사용). SmoothOS의 소스는 https://github.com/WaraGe/SmoothOS , 원본 소스는 https://github.com/qoqoqi/android-frame-interpolation 에서 볼 수 있습니다.
>
> ColorOS 17 관련 구현은 아래 공개 자료의 관찰·문서를 참고해 새로 작성했습니다(코드는 복사하지 않음): [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock) (`oplus_vrr_config.json`의 `touch_idle`·`touch_frame_change` 키, `dumpsys oplus_vrr_service` 확인법, `dumpsys display`의 `PRIORITY_*`·`mActiveModeId` 형식, `TouchIdle switch`는 능력 표시이고 실제 스위치는 `TouchIdleBean.mEnable`이라는 FAQ, `dumpsys SurfaceFlinger --timestats -enable`·`-dump -clear`의 `displayRefreshRate` 검증 절차, system_server 로그의 `adfr_enable` 키 목록), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch) (`force_pad_floor_fps`의 0/60 의미와 한계), [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot) (`service call oplusscreenmode 4`·`12` 투표, rateId 표 `1=90 2=60 3=120 4=144 7=165`, `cmd display get-active-mode 0`, `OplusRefreshRateCore` 우선순위·`overridePeakRefreshRateIfNeed`), [tryptz/Force165hz-Oneplus-15-NoRoot](https://github.com/tryptz/Force165hz-Oneplus-15-NoRoot) (빌드별 `IOplusScreenMode` 트랜잭션 표·`requestRefreshRateWithToken`·`setAppOverrideRefreshRate` 권한, OnePlus 16 `rateId 8 = 185Hz`), [Kangmori/Hz120Switch](https://github.com/Kangmori/Hz120Switch) (`peak_refresh_rate`/`min_refresh_rate=1` 최고 주사율 특수값, `Display.getSupportedModes()` 지원 모드 선택·타일, 전역 잠금과 앱별 고정의 상호 배타), [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya) (ColorOS 17 타일·정직한 상태 표시·실기기 검증 공개 방식, SurfaceFlinger 기반 주사율 감시, ColorOS 16+ `peak_refresh_rate=1` 전략, ADFR 3.0 하드웨어 1Hz 강하 문서), [FloppyPuff/Framely](https://github.com/FloppyPuff/Framely) (ColorOS 17 `oplusscreenmode` 무토큰 지속 투표·앱별 지정·정지 강하 방지 설명). 상류 [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25의 업데이트 확인 5초 재시도·실패 이유 기록 방식을 따랐습니다. v0.0.7 자체 발굴은 [TingYuNya/SmoothNya](https://github.com/TingYuNya/SmoothNya)(v2.0.0 70/140레벨 이중 전략·발열/AOD 보호를 무시하는 140레벨 강제 잠금 경고·잠금 성공 표시에도 실제 60Hz 사례·물리 `Display.Mode` 검증 원칙), [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)(`PRIORITY_MEMC` 70·발열 80·애니메이션 90·AOD 121·지문 130·`PRIORITY_RATING_TEST` 140 표), [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)(50Hz 하한과 120Hz 정수배 아님)의 공개 설명을 원리만 참고했습니다(코드 미사용).
lsfg-vk를 바탕으로 쓴 두 파일을 빼면, 이 저장소에는 아래 소프트웨어의 소스나 실행 파일이 들어 있지 않습니다. 빌드할 때 쓰거나 배포 `zip`에 함께 담깁니다. 이 파일과 `LICENSE`(GPL-3.0-or-later), `LICENSE-EXCEPTION.md`(출처 표시 예외)는 배포 `zip`에도 함께 들어갑니다. 소스는 https://github.com/qoqoqi/android-frame-interpolation 에서 볼 수 있습니다.

| 소프트웨어 | 쓰는 곳 | 라이선스 |
|---|---|---|
| LLVM libc++ (Android NDK) | 앱의 `liblive.so`에 정적으로 연결 | Apache-2.0 WITH LLVM-exception |
| Android Debug Bridge (`adb.exe`, `AdbWinApi.dll`, `AdbWinUsbApi.dll`) | 배포 `zip`의 `adb` 폴더 | Apache-2.0 등, `zip`의 `adb/NOTICE.txt` 참고 |
| glslang | 셰이더를 빌드할 때 (컴파일된 SPIR-V는 앱에 포함) | 여러 허용 라이선스 |
| [lsfg-vk Android](https://github.com/GameNative/lsfg-vk-android) (`437208a`) | `tools/dropin/slots.py`(엔진 DLL의 번호와 연결)와 `tools/dropin/chain.py`(PC 시험 도구)의 바탕. 문구는 아래 | MIT |
| BoringSSL (`spake25519.c`의 설명과 상수) | `app/src/Spake2.java`가 같은 방식으로 새로 짠 것. 코드는 들어 있지 않음 | ISC |
| BoringSSL, adb (Ubuntu의 `android-libboringssl-dev`, `adb` 패키지) | `tools/pair_interop`의 시험에서만. 앱과 배포 `zip`에는 없음 | Apache-2.0 등 |

Android와 Retroid Pocket 등 제품 이름은 각 소유자의 상표이며, 이 프로젝트는 해당 회사와 관계가 없습니다.

## lsfg-vk Android (MIT)

> Copyright (c) 2025 lsfg-vk
>
> Permission is hereby granted, free of charge, to any person obtaining a copy
> of this software and associated documentation files (the "Software"), to deal
> in the Software without restriction, including without limitation the rights
> to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
> copies of the Software, and to permit persons to whom the Software is
> furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all
> copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
> IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
> AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
> OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
> SOFTWARE.
