# 01 · 운영 화면의 고정 농도 분리

2026-12-03 · **완료 · Android 15 에뮬레이터에서 화면 회귀 테스트 2개 통과**

## 변경 결과

| 화면·환경 | 표시 |
|---|---|
| 일반 리더 검사, 과거 검사 재조회 | 현재 분석 데이터에는 성분별 확정 판정·농도 필드가 없어 ‘이 검사에는 성분별 판독 결과가 없습니다.’를 표시한다. 측정 그래프, 고정 컷오프 및 N/P 배지를 그리지 않는다. 저장된 이미지와 스팟 근거를 여는 Kit analysis는 유지한다. |
| 검사 후 조치·저장 완료 | 결과 화면과 같은 표시 분기를 사용한다. 기존 샘플 수치로 채우지 않는다. |
| OFFLINE_DEMO 빌드 | 원래의 N/P와 0.3·21.5 ng/mL를 표시한다. 사용자가 결정한 대로 별도 예시 문구를 추가하지 않았다. |
| 동결한 CES APK | [00번 결과](00-ces-freeze.md)의 11월 27일 바이너리를 사용한다. |

공통 분기는 `TestResultSummary.kt`의 `AnalyteResults`에 둔다. `ReportResultScreen.kt`는 여기서 받은 데모 행만 그래프로 그리고, `PostTestActionScreen.kt`와 `SaveCompleteScreen.kt`는 동일 분기를 사용하는 `ResultSummaryCard`를 호출한다. 한국어·영어 리소스를 추가했다.

## 확인 기록

| 검증 | 결과 |
|---|---|
| 한국어·영어 리소스 | SDK AAPT2로 두 strings.xml 컴파일 및 시험용 리소스 링크 성공 |
| 변경 화면 소스 4개 | 로컬 Kotlin 2.0.21·Compose 컴파일러, Android 36 SDK 및 기존 프로젝트 의존성으로 release와 offline-demo debug BuildConfig 각각에 대해 직접 컴파일 성공 |
| 변형별 바이트코드 | release의 AnalyteResults에는 0.3, 21.5, ng/mL 문자열이 없고 offline-demo debug에는 세 문자열이 있음을 확인 |
| 회귀 테스트 추가 | AnalyteResultDisplayTest의 두 테스트 메서드 컴파일 성공. 첫 테스트는 T 검출 기록 → 분석 없는 다른 검사 → 첫 검사 재조회, 둘째 테스트는 조치 → 저장 완료에서 고정 농도·배지가 없는지 검사한다. |
| Android Studio 에뮬레이터 계측 시험 | 2026-12-03 15:27 KST, Mark1_Pixel9_API35 (Android 15 / API 35, arm64-v8a, emulator-5554). 일반 debug 앱과 테스트 APK로 실행 2, 성공 2, 실패·오류·건너뜀 0. JUnit 기록 2.868초. |

## 에뮬레이터에서 확인한 결과

실행한 빌드의 applicationId는 `com.cosmasbio.mark1`, `BuildConfig.OFFLINE_DEMO=false`다. Android Studio에서 `:app:connectedDebugAndroidTest`를 클래스 필터로 실행해 BUILD SUCCESSFUL을 확인했다. [JUnit 원본](01-emulator-junit.xml)

| 테스트 | 실제로 검사한 화면 동작 | 결과 |
|---|---|---|
| reopeningReportsDoesNotInterpretLegacyOrMissingAnalysis | T 검출 기록 → 분석 없는 다른 검사 → 첫 검사 재조회. 세 번 모두 성분별 결과 없음 문구가 있고 0.3, 21.5, ng/mL, N, P 노드가 없다. | 통과 · 0.971초 |
| actionAndSaveScreensDoNotSubstituteSampleResults | 검사 후 조치와 저장 완료 화면 각각에서 같은 안내 문구를 확인하고 고정 수치·단위·배지 노드의 부재를 검증했다. | 통과 · 1.177초 |

두 테스트는 일반 앱의 화면 컴포넌트를 Android에서 직접 렌더링한다. 리더 연결이나 실물 촬영은 이번 시험 범위에 포함되지 않는다. 보존한 CES APK는 기존 SHA-256과 다시 일치했다. release 화면 소스는 앞서 직접 컴파일했으며, 별도 release APK 조립 성공은 이번 실행에서 확인하지 못했다.

## 재실행

Android Studio에서 기기를 실행한 뒤 [Mark1 01 Analyte Emulator 실행 구성](../../.run/Mark1-01-Analyte-Emulator.run.xml)을 선택한다. 터미널에서는 아래 명령으로 같은 클래스를 실행한다.

```sh
./gradlew :app:connectedDebugAndroidTest -PofflineDemo=false \
  -Pandroid.testInstrumentationRunnerArguments.class=com.cosmasbio.mark1.analyzer.AnalyteResultDisplayTest
```
