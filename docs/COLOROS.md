# ColorOS 17 (OPD2515) 120Hz · TouchIdle 메모

이 문서는 SmoothOS v0.0.1이 ColorOS 17.0.1.201 (OPPO Pad Mini OPD2515)의 터치 유휴(TouchIdle, OTI) 주사율 강등을 다루는 방법과 한계를 정리합니다. **실기기(OPD2515 순정/임시 루팅)에서는 아직 검증하지 않았고, 공개 자료와 코드·JVM 테스트만 근거로 합니다.**

## 문제

- ColorOS 17의 VRR 서비스(`oplus_vrr_service`)는 일정 시간(보고된 값 `mTimeOut=3500` ms) 동안 터치가 없으면 **TouchIdle** 정책으로 주사율을 낮춥니다.
  - HW 전략: 패널 모드 자체를 60Hz로 내림.
  - SW 전략: 패널은 120Hz로 두고 **그리기(렌더) 속도만 60Hz로 내림** → 프레임 보간이 새 그림을 넣을 자리가 없어 멈춘 것처럼 보임.
- 정책 값은 `/my_product/etc/oplus_vrr_config.json`의 `touch_idle`, `hw_enable`, `sw_enable`, `touch_frame_change` 등에서 읽습니다.
- 이 JSON은 `system_server`가 **부팅/소프트 리부팅 때 한 번** 읽으므로 실행 중에 파일만 바꿔서는 효과가 없습니다.
- `service call oplusscreenmode 4 i32 1 i32 3`은 `OplusDisplayModeService`에 120Hz 투표(rateId 3)를 넣는 명령입니다. 해제는 `i32 0 i32 3`입니다.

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
| 자동 재투표 | `Broker.maybeRevote()` | 보간 중 현재 주사율 < 최대의 75%, 쿨다운 10/20/60/120초, 배터리 <15%(충전 제외) 중지, 10분 8회 제한 |
| 유휴 하한 | `settings put global force_pad_floor_fps 0\|60` | 0=50Hz, 60=60Hz. **최대 60Hz까지만 올라감** |
| 상한/하한/고정 | `settings put system peak_refresh_rate`, `min_refresh_rate`, `user_refresh_rate` | 0~165, 0=해제. ColorOS 17이 `peak_refresh_rate`를 120.00001로, `min>60`을 0으로 되돌릴 수 있음(보고) |
| 고급 설정 | `settings put secure oplus_customize_screen_refresh_rate` | 0 자동, 1 90, 2 60, 3 120(최대 7) |
| 게임 어시스턴트 | `com.oplus.games` 실행 | 게임 추가 + 게임별 주사율/성능 모드 최고 — **미검증 커뮤니티 제보** |

- 값을 쓸 때는 `Vrr.validSettingValue`/`validStoredValue`로 키·타입·범위를 검사하고, `ProcessBuilder`에 argv 배열로 전달합니다(셸 미사용 → 명령 주입 불가). su 경로는 검증된 토큰만 `shQuote`로 감쌉니다.
- 처음 적용할 때 기기의 원래값을 `SharedPreferences`에 저장하고 ‘원래값 복원’으로 되돌립니다.

## 다이얼로그/화면에서 확인하는 것

- `dumpsys oplus_vrr_service`에서 `TouchIdle switch: true hw: true sw: true adfr: true`와 `TouchIdleBean{ mEnable=..., mHwEnable=..., mSwEnable=..., mTimeOut=3500, mLowestRate=60 }`을 파싱합니다.
- `oplus_vrr_config.json`의 네 키 값과 없는 키를 표시합니다.
- PID 1 마운트 네임스페이스의 마운트 상태와 현재 주사율/패널 최대 주사율을 표시합니다.
- 진단 텍스트는 `Vrr.mask()`로 시리얼·MAC·IP·와이파이 이름·이메일·토큰·긴 16진수·IMEI류를 가린 뒤 복사합니다.

## 정직한 한계

- OPD2515 순정/임시 루팅 실기기 검증 전입니다.
- 비루팅에서는 TouchIdle JSON 자체를 끌 수 없습니다.
- `force_pad_floor_fps`는 60Hz까지만 올립니다.
- `service call oplusscreenmode`의 adb shell 권한 동작, `settings put` 반영 여부, 자동 재투표의 실제 효과는 기기에서 확인이 필요합니다.
- 게임 어시스턴트 우회는 공식 문서·실기기 검증이 없는 커뮤니티 제보입니다.

## 참고 자료

- [Macyear/oplus_vrr_120hz-lock](https://github.com/Macyear/oplus_vrr_120hz-lock)
- [Lkxuii/refresh-rate-switch](https://github.com/Lkxuii/refresh-rate-switch)
- [dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot](https://github.com/dsk66625/OnePlus-ColorOS-Global-165Hz-NoRoot)
- [qoqoqi/android-frame-interpolation](https://github.com/qoqoqi/android-frame-interpolation) v0.25
