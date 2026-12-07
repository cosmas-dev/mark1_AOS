# 11번 · Android 그림자 앱 프로세스에서 Gemma 이미지 판독

2026-12-07 · SM-G998N(Exynos 2100, Android 15 / API 35)에서 그림자 앱이 JNI로 Gemma 4 E2B와 최종 LoRA를 불러와 합성 이미지 2장의 설명 JSON을 생성했다. 두 출력 모두 기존 Mac 및 단말 독립 실행기 결과와 일치했다. 정답과 정확히 일치한 사례는 **1/2건**, 같은 앱에서 설명 검증기를 통과한 사례도 **1/2건**이다.

| 사례 | 확인할 L2 T 스팟 | 앱 생성 결과 | 전체 JSON과 정답 | 앱 검증기 | 앱 호출 시간 |
|---|---|---|---|---|---:|
| D0190 | 옅은 스팟 있음 | RETAINED | 일치 | ACCEPTED | 61.743초 |
| D0198 | 옅은 스팟 있음 | REDUCED | 불일치 | POLICY | 67.783초 |

두 장은 기존 테스트에서 고른 대응 정답과 오답이다. D0198은 정답에 있는 L2 T 스팟을 놓쳐 검증기가 거절했다. 두 장 모두 원래 QC를 통과했고 각 1회 실행했다. 테스트 50장의 기존 성적은 [Mac 평가 결과](11-gemma-explain-full.md)에 기록돼 있다.

## 실행과 측정

- 이번 APK는 CPU용 JNI 라이브러리를 포함한다. 시험에서 앱 전용 디렉터리에 준비한 베이스(Q4_K_M), 비전 프로젝터(Q8_0), LoRA(F16)의 SHA-256을 호출마다 대조했다. 두 호출의 PID·UID가 모두 같았고, 계측에서 대상 앱의 UID와 실행 UID가 같은지 확인했다.
- 각 사례의 전체 뷰 1개와 스팟 확대 뷰 4개를 기존 평가 코드로 원본에서 다시 만들어 시험용 PNG의 RGB 픽셀과 대조했다. 지시문과 측광값도 기존 입력과 일치했다. 앱은 다섯 뷰를 인코딩하고 greedy 방식으로 생성한 원문을 기존 설명 검증기에 전달했다.
- 시간은 앱이 비트맵을 RGB로 변환하기 직전부터 파일 해시 검증, 모델 로딩, 이미지·텍스트 처리, 생성 및 네이티브 자원 해제까지다. 최초 모델 복사, PNG 디코딩, 결과 검증 시간은 제외했다. 두 호출에 걸쳐 약 1초 간격으로 읽은 **그림자 앱 프로세스 RSS의 관측 최댓값은 4.04 GiB**다. 독립 실행기와 측정 구간이 다르다.
- 원본 어댑터 SHA-256은 `1e3a8d321c6101d0043bee2819deba6962279628444e707608891782ad12b7d9`다. 두 사례 대조에 사용한 단말 변환본의 해시는 [기존 단말 시험](11-gemma-phone.md)과 같다.
- 같은 기기에서 기존 그림자 회귀 시험 **7/7건**도 통과했다. 출처·QC 보류, 모델 장애 시 축소 실행, 설명 정책 검증, 저장된 접수증·검사 기록 보존을 포함한다.

## 적용 범위와 재현

모델 호출은 `com.cosmasbio.mark1.shadow` 앱에 추가했고 이번 진입점은 계측 시험이다. 운영 결과 화면과 리더 촬영 접수증에서의 자동 호출은 아직 연결하지 않았다. 실제 접수증과 모델 출력을 연결하려면 신뢰할 수 있는 출처와 승인된 lot별 정책이 필요하다. 이번 비교의 검증 정책은 `synthetic-control-only-v1`이다.

프로젝트 루트에서 기존 단말 시험과 같은 llama.cpp 리비전 `6606b17dd38199a6320ea788536ab14007ebe60c`의 소스 경로를 지정한다. 단말에는 기존 실기기 시험의 세 GGUF가 `/data/local/tmp/mark1-gemma11/`에 있어야 한다. 계측 시험이 이 파일들을 앱 전용 저장소로 가져온다.

```sh
./gradlew -PreadingShadow=true -PgemmaShadowSource=build/reading11/phone-runtime/llama :app:assembleShadow :app:assembleShadowAndroidTest
adb -d install -r -t app/build/outputs/apk/shadow/app-shadow.apk
adb -d install -r -t app/build/outputs/apk/androidTest/shadow/app-shadow-androidTest.apk
adb -d shell am instrument -w -r -e gemmaPhone 1 -e class 'com.cosmasbio.mark1.shadow.ReadingShadowTest#gemmaGeneratesInShadowProcess' com.cosmasbio.mark1.shadow.test/androidx.test.runner.AndroidJUnitRunner
```

[앱 생성 원문·사례별 측정·APK 해시](../../artifacts/reading11/gemma-app/report.json) · [계측 로그](../../artifacts/reading11/gemma-app/instrumentation.txt) · [메모리 표본](../../artifacts/reading11/gemma-app/rss.csv) · [회귀 시험 로그](../../artifacts/reading11/gemma-app/regression.txt) · [앱 모델 호출 코드](../../app/src/shadow/java/com/cosmasbio/mark1/shadow/GemmaShadowEngine.kt) · [JNI 구현](../../app/src/shadow/cpp/gemma_jni.cpp)
