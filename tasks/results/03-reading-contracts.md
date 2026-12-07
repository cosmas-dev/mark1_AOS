# 03 · 판독·설명·소견 v1 계약과 웹 등록 기준선

2026-12-03 · `reading-v1.p0.1` · Android 판독 모델과 웹 등록 참조 코드의 로컬 검증을 마쳤다. Pixel 9 API 35에서 계약 계측 2건도 통과했다. 실제 California Worker 연동과 제품 정책 승인은 대기 중이다.

## 구현 결과

- [계약 기준선과 P0 결정안](../../docs/contracts/reading-v1/README.md)에 논리 패널, 정책 선택 키, 기준선의 적용 범위, 12월 15일 목표 ADR 7건과 승인 시 확인점을 기록했다.
- [공통 시험 데이터](../../docs/fixtures/reading-v1/baseline.json)에 THC와 FYL의 논리 레인, 웹 필드, 다섯 판정, 국내·미국 표시 정책을 버전화했다. 같은 합성 검사의 원본 PNG, 판독, 설명, 소견 입력, 코드형 소견, 최종 소견을 연결했다. 원본 PNG와 개인 소견 입력은 파일 바이트의 SHA-256으로 대조할 수 있다.
- [Android v1 판독 모델](../../app/src/main/java/com/cosmasbio/mark1/model/reading/ReadingResultV1.kt)은 성분마다 원래 밴드, T/C 분위수, QC, 구간, 근거 좌표를 보존한다. 서버 기록 참조는 확정 전까지 비어 있을 수 있다.
- [웹 등록 참조 코드](../../docs/contracts/reading-v1/registration.mjs)는 서버 확정 상태와 기록 참조가 있는 두 성분의 등록값을 만든다. 양성과 2배 이상 양성은 웹에서 모두 Positive로 표시되고 원본에서는 구분된다. 측정값 누락이나 기술적 검토 대기는 등록값 생성을 보류한다.

## 기존 코드와 대조한 결과

California Worker 인계서의 수동 import/register는 웹의 `thc`와 `fentanyl`에 Positive, Negative, Review, Invalid 중 하나를 받는다. 인계서의 top/bottom은 웹 등록 채널이다. 실제 카트리지 좌우와 성분의 대응은 02번에서 확인해야 한다. [시스템 상세 설계서 §11–12](../../docs/architecture/D-FREE_Android_iOS_시스템_상세_설계서.md)

로컬에 있는 별도 FastAPI 프로젝트 `~/Desktop/mark1-server`의 `app/api/v1/captures.py`는 `app/db/models.py::compute_result`를 호출한다. C 위치가 있고 T 검출이 참이며 약신호가 거짓이면 단일 POSITIVE를 생성한다. 이 함수는 v1의 성분별 판정을 제공할 수 없다. 해당 프로젝트를 California Worker로 간주하지 않았다. 이번 단계에서는 웹에 등록하거나 기존 앱 업로드를 바꾸지 않았다.

## 실행 증거

| 검증 | 결과 |
|---|---|
| [Node 계약 시험](../../docs/contracts/reading-v1/registration.test.mjs) | 4개 통과. 5×5 조합을 정순·역순으로 각 25회 대조했다. 50회 모두 성분별 등록값이 맞고 원본 JSON이 변하지 않았다. |
| 누락·오류 및 근거 연결 | 같은 Node 시험에서 미확정·검토 대기, 미측정, 중복·누락·불일치 레인, 미지원 버전·패널을 검사했다. PNG 해시·좌표, 정책판, 설명의 근거 참조, 개인 소견 입력 해시·인용과 지역 카드 분리도 확인했다. |
| Android Kotlin 모델 | 프로젝트와 같은 Kotlin 2.0.21 및 kotlinx.serialization 1.7.3으로 JVM에서 컴파일·실행했다. 판독 JSON 구조 왕복, 다섯 밴드와 null의 왕복, 미지원 버전 거절을 확인했다. |
| Android 계측 | 03b와 함께 Pixel 9 Android 15에서 [계약 시험](../../app/src/androidTest/java/com/cosmasbio/mark1/data/reading/ReadingContractTest.kt) 2건을 실행해 통과했다. 일반 debug와 운영 설정 검증 빌드에서 판독 JSON 왕복, 두 성분·PNG 해시, 설명 및 소견의 근거 참조를 확인했다. [운영 설정 JUnit 원본](03b-release-emulator-junit.xml) |
| 실제 서버 | 로컬 Node 참조 코드와 인계서를 사용했다. California Worker 실행·배포와 실제 등록 요청은 검증 범위에 포함되지 않았다. |

Node 시험은 프로젝트 루트에서 `node --test docs/contracts/reading-v1/registration.test.mjs`로 재실행한다. Android 기기용 [03번 실행 구성](../../.run/Mark1-03-Reading-Contracts.run.xml)은 일반 debug 빌드와 해당 테스트 클래스만 선택한다.

## 남은 결정

키트 lot별 물리 방향과 극성, 교정표, 판정 경계의 등호, δ/2의 비교 단위, 한 레인 QC 실패의 적용 범위에는 실물·제품 근거가 필요하다. 2배 이상 양성의 코드명 `POSITIVE_GE_2X` 및 두 성분이 모두 확인됐을 때만 등록값을 반환하는 동작은 이번 P0 참조안이다. 제품·Worker 담당 확인 후 이 기준선의 다음 버전에 반영한다.
