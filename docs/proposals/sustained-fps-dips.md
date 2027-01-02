# 평균 FPS가 같아도 느린 구간이 얼마나 길었는지 보여 주기

우선순위 중간 · 구현 난이도 낮음 · [조사 기준 f404035](https://github.com/WaraGe/SmoothOS/commit/f404035dfd32e5a5229b84e2a2e7094d8d496143)

한 번 짧게 느려진 경우와 반복해서 기준보다 느린 경우를 지난 세션에서 구분한다. 예를 들어 ‘115fps 미만 5회 / 유효 표본 6회 · 최장 연속 3회’로 표시한다.

## 현재 동작과 근거

- [Session.java L14–37](https://github.com/WaraGe/SmoothOS/blob/f404035dfd32e5a5229b84e2a2e7094d8d496143/app/src/Session.java#L14-L37) 초당 한 번 들어오는 FPS 행으로 평균의 합계와 최저 출력을 기록한다. rest와 입력 15fps 미만은 평균에서 제외한다.
- [Session.java L72–83](https://github.com/WaraGe/SmoothOS/blob/f404035dfd32e5a5229b84e2a2e7094d8d496143/app/src/Session.java#L72-L83) 화면 프레임 누락 등 SurfaceFlinger의 별도 통계가 있다.
- [Session.java L91–98](https://github.com/WaraGe/SmoothOS/blob/f404035dfd32e5a5229b84e2a2e7094d8d496143/app/src/Session.java#L91-L98) 세션 문구에서 입력·출력 평균, 가장 낮은 값과 쉰 시간을 볼 수 있다.

기존 rate를 로컬 JVM에서 입력 60fps로 실행했다. 출력이 [60,120,120,120,120,120]인 경우와 [60,108,108,168,108,108]인 경우 모두 합계 660, 평균 110, 최저 60이다. 115fps 미만 횟수는 각각 1회와 5회다. 합성 예시이며 기기 성능 측정치는 아니다.

## 비교 자료에서 가져올 점

NVIDIA FrameView는 평균만으로 알기 힘든 저속 구간을 별도 지표로 제공한다. Android Studio의 프레임 분석과 달리 지금 사용하는 데이터는 초 단위 집계다. 이 자료로 프레임 단위 1% low나 개별 프레임 누락을 추정하지 않는다.

## 구현 제안

1. 사용자가 선택한 판정 기준을 세션이 시작될 때 고정한다. 기준이 없으면 기존 요약을 쓴다. 새 기록에는 기준, 유효 표본 수, 기준 미만 횟수와 최장 연속 횟수를 함께 표시한다.
2. 기존 유효성 조건을 통과한 출력만 집계한다. 쉬는 중, 정지 화면, 잘못된 행이나 수집 간격이 끊긴 경우 연속 계산을 끊는다. 기록 시각이 없다면 실제 초로 표시하지 않는다.
3. 요약에만 추가하고 엔진 설정·발열 정책·보간 동작을 바꾸지 않는다. 이전 버전 기록에서 값이 없으면 ‘측정 안 함’으로 둔다.

아래는 검토용 예시다. 실제 적용 전 최신 브랜치의 호출부와 타입을 다시 확인한다.

```java
// 한 번의 관측값마다 호출한다. valid와 gap은 수집 단계에서 결정한다.
void observe(boolean valid, boolean gap, int outputFps, int target) {
    if (!valid || gap || target <= 0) streak = 0;
    if (!valid || target <= 0) return;
    if (outputFps < target) {
        below++;
        longest = Math.max(longest, ++streak);
    } else {
        streak = 0;
    }
}
```

## 다음 구현에서 확인할 조건

- [ ] 예시 두 배열에서 미달 횟수는 1회와 5회, 최장 연속은 1회와 3회다. 기준과 같으면 미달이 아니다.
- [ ] rest·입력 15 미만·행 누락 직후에 연속 기록이 새로 시작된다. 유효 기록이 없을 때 비율을 만들지 않는다.
- [ ] 기존 평균·최저·프레임 누락 숫자와 엔진 출력은 달라지지 않는다. 긴 세션에서도 기록 메모리는 일정하다.

## 참고 자료

- [NVIDIA FrameView 지표 안내](https://images.nvidia.com/aem-dam/en-zz/Solutions/geforce/news/nvidia-frameview-power-and-performance-benchmarking-app-download/frameview-user-guide-1-1-web.pdf#page=17)
- [Android Studio 프레임 분석](https://developer.android.com/studio/profile/jank-detection)

이 PR에는 조사 문서 한 개만 포함한다. 예시는 직접 작성했으며 외부 소스나 바이너리를 가져오지 않았다. 제품에 적용하거나 배포하지 않았다.
