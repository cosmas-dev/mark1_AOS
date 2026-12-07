# D-FREE VLM 개발 실행 체크리스트

[교차검증·설계 및 수치 기준](plan.md) · r1 · 2026-12-03 · 체크 표시는 검증을 마친 작업이며, 각 결과 문서에 검증 범위를 기록한다. 파일명은 현재 파일 또는 추가할 책임 영역을 가리킨다.

| 순서 | 작업·담당 | 선행 | 주요 변경 위치 | 완료 증거 |
|---|---|---|---|---|
| 00 | [x] [CES 시연본 동결](results/00-ces-freeze.md) · 제품·Android | 첫 PR 병합 전 | 시연 태그·설정·APK 식별값 | 시연 태그·빌드 설정·APK 해시를 기록하고 고정 농도 표시 여부와 시연용 표기를 제품 담당이 결정한다. |
| 01 | [x] [샘플 결과를 운영 화면에서 격리](results/01-analyte-display.md) · Android 15 에뮬레이터 2/2 통과 | 00(병합 전) | ReportResultScreen, TestResultSummary, PostTestActionScreen, SaveCompleteScreen | 다른 captureId 두 건과 분석 없는 검사에서 동일 샘플 수치/P·N이 노출되지 않는다. 신규·과거·재진입 결과를 화면 시험으로 비교한다. |
| 02 | [ ] [구기록 이력의 뜻 보존](results/02-legacy-history.md) · Android 구현·에뮬레이터 2/2 통과, 실물 극성 대조 대기 | 01 | Daos, ExamHistoryList, DiagnosisReportScreen | 경쟁결합 키트의 실물 극성과 기존 T 검출→positive를 대조한다. 구기록의 검출·미분석·새 판정을 구분하고 결측의 음성 변환과 일괄 반전을 방지하는 읽기 시험을 수행한다. |
| 03 | [ ] [계약과 기준선 고정](results/03-reading-contracts.md) · v1 로컬·에뮬레이터 통과, Worker·제품 승인 대기 | 01–02 | DeviceModels, 기존 docs/fixtures, 신규 계약 fixture | 키트→성분, 정책 및 v1 explain/result/opinion fixture를 버전화한다. 성분별 5→4 웹 등록 매핑과 원본 보존을 시험한다. P0 ADR 7건의 목표일은 2026-12-15다. |
| 03b | [ ] [운영 저장·전송 보호 검증](results/03b-storage-transport.md) · 운영 설정 에뮬레이터 통과, 실물 리더·기기 간 이전 대기 | 03, 판독·증거 좌표 저장 전 | Manifest, 백업 XML, DB·파일 키 관리 | release가 서버 HTTP를 거절하고 로컬 리더 촬영은 성공한다. 백업·기기 이전 시 검사 DB·증거 파일 제외, 키 보호·정상 복호화 및 키 사용 불가 시 처리 결과를 시험한다. |
| 04 | [ ] [S0 입력과 QR 연결](results/04-reader-input.md) · Android 계측 통과, 발급 QR·MARK1 펌웨어 실측 대기 | 03, QR 벡터·펌웨어 표본 | ScanScreen, Mark1App, Mark1ViewModel, GistFlutterCaptureClient | 단말에서 형식·만료·panel_id·로컬 중복·원본 해시를 확인한다. 단말 HMAC 비밀키 없이 오프라인 진위 대기로 저장한다. IMG_TRANS_CROP과 전체 프레임의 규격을 대조하고 JPEG에서 정량 미산출을 확인한다. |
| 05 | [ ] [S1 키트 정렬](results/05-kit-alignment.md) · Android 정렬·회귀 시험 통과, 실물 기준점·백색 기준·오차 한계 검증 대기 | 03–04, 실물 기준점 | android_jni, NativeIvdAnalyzer, IvdAnalyzerRepository | 실물에서 4개 기준점·백색 기준·레인 방향을 검증한다. 4점 미제공 키트는 대체 정렬의 실측 오차·허용 임계를 정한다. 회전·반전·누락·신뢰도 미달에서 승인된 좌표 또는 정렬 실패를 돌려준다. |
| 06 | [ ] [S2 레인별 측광·QC](results/06-lane-photometry.md) · 에뮬레이터 30건 통과, 실물 lot 교정·QC 검증 대기 | 05, 교정표 초안 | android_jni, IvdAnalyzerRepository, DeviceModels | 동일 이미지와 판에서 T/C가 반복 재현된다. 제어점 결손·배경 이상·교정표 미존재·분모 0에 대한 예상 상태를 자동 비교한다. |
| 07 | [x] [판독 결과 저장·재조회](results/07-reading-storage.md) · v11 마이그레이션·에뮬레이터 강제 종료 후 복원 통과 | 03·03b·06 | Entities, Daos, Mark1Database, ExamRepository | Room v10→v11 전용 판독·레인 테이블 마이그레이션(04번에서 v9→v10 입력 저장 추가)에서 구기록과 새 2성분 결과를 함께 읽는다. 구기록에 가짜 레인이 생기지 않고 원본 해시·시점·실행 판·검사 장소가 복원된다. |
| 08 | [x] [같은 검사 결과로 화면·내보내기 연결](results/08-reading-report-export.md) · Android 15 에뮬레이터 43건 통과 | 01–02·07 | Mark1App, ReportResultScreen, TestResultSummary, ResultImageProcessor, ResultPayload | 같은 captureId로 상세·이력·저장 화면·결과 이미지의 판·상태가 일치한다. 구 v2 결과 이미지와 해시를 재발행하지 않으며 관할 정책에 없는 수치가 노출되지 않는다. |
| 09 | [ ] [데이터 준비와 기준선 비교](results/09-data-baselines.md) · 합성 중복 분리·95파일 대조 완료, 독립 검체·기준 농도 대기 | 03, 실물 데이터 수급 | 외부 학습 저장소의 manifest·분할·기준선 평가 | B0 JNI 선 분석, B1 debug 존재 분류, B2 신규 L1을 구분한다. 같은 실물에서 각자 제공하는 출력만 비교하고 농도/밴드 미제공은 미측정으로 기록한다. 교정곡선·단순 회귀를 정량 비교군으로 두고 검체·lot·리더·시점 누수를 검사한다. |
| 10 | [ ] [정량·QC 헤드 학습·이식](results/10-optical-head-port.md) · 합성 50장 이식 대조, 실물 정량·기준 단말·iOS 실행 대기 | 06·09 | 외부 정량/QC 학습·변환, 앱 추론 어댑터 | 독립 .tflite 정량/QC 그래프와 SLM의 입력을 고정해 변환 후 밴드·QC 동등성을 확인한다. 인코더 직결안은 후보 런타임에서 특징 접근을 실증한 경우에 비교한다. 기준 기기의 전체 p95·피크 메모리 및 모델 해시를 기록한다. |
| 11 | [ ] [그림자 앱 판독 설명·축소 실행](results/11-shadow-reading.md) · Android 검증기·전환 시험 통과, [합성 입력 500장](results/11-vlm-inputs.md)·[두 후보의 시각 토큰 320개 실측](results/11-vlm-candidates.md), SmolVLM2 합성 검증 25/40, Gemma 두 코드 37/40·[전체 설명 0/40](results/11-gemma-explain.md), [합성 전체 설명 학습쌍 320장·8장 파일럿 0/4](results/11-explain-training-pairs.md), [전체 설명 320장 학습·Android 38/40](results/11-gemma-explain-full.md)·[테스트 39/40 및 오답 3건 분석](results/11-gemma-spot-errors.md), [Android 실기기 첫 판독·Mac 대조](results/11-gemma-phone.md), [그림자 앱 내 추론·검증](results/11-gemma-app.md), 운영 정책·실제 접수증 연동 대기 | 07·10 | release 계열 그림자 변형, 판독 LoRA, 검증기, 모델 로더 | 그림자 APK에서 debug DOT·데모 우회와 새 판정의 사용자 노출이 없는지 확인한다. V1–V6의 무효 우선·허위 수치 및 참조 거절, A/B/C 전환·미설치·서명 오류·메모리 부족을 시험한다. |
| 12 | [ ] S8 재현·응답 계약 · 서버 | 03·06, 서버 소스·ADR-V6 | Worker 수신 API, Queue/DLQ, 추론 컨테이너, 기록 저장소 | reading-v1 협상과 서버 HMAC 검증(정상·변조·재사용)을 시험한다. 기존 웹 등록 후 FILE_JOBS와 별도인 재현 작업에서 동일 버전 원본, 중복·재시도·불일치를 검증한다. 접수 영수증과 확정 기록을 분리한다. |
| 13 | [ ] 서버 기록 수신·복구 · Android | 07·12 계약, 실연동은 12 완료 | Mark1Api, CaptureUploader, SyncWorker, UploadSnapshot, ExamRepository | 오프라인·종료·중복 응답 후 같은 검사에 확정/검토 상태가 연결된다. reading-v1 미지원 시 신규 판독은 대기하고 dual-image-v2 강등은 0건이다. 기존 v2 고정 스냅샷은 원래 바이트로 재시도한다. |
| 14 | [ ] 검사 장소와 지역 응답 분리 · Android·서버 | 03·07, 좌표 계약 | RegistrationLocationProvider, ExamRepository, CaptureUploader, Worker 위치 API | 장소가 다른 두 검사의 관할 코드가 보존된다. 서버 병행 버전 지원 후 일반 /persons 원 좌표 전송을 종료한다. 구버전 대기 건 처리, 권한 거부·경계 밖, 신규 일반 API·학습 자료의 원 좌표 0건을 시험한다. |
| 15 | [ ] 이력 규칙·지역 카드 · 서버 | 03·12·14 | Worker 이력 특징·규칙 엔진, D1, 지역 전망 API | 수동 import/register에서 기관의 웹 Subject를 연결한 뒤 90일 경계·중복·확증 갱신으로 H/A 코드를 검증한다. 미연결과 연결 후 이력 0건(H0)을 별도 시험한다. County만 바꿨을 때 개인 권고가 같아야 한다. |
| 16 | [ ] 승인 문서 검색·통합 소견 · 서버·ML | 15, 승인 코퍼스 | 코퍼스 색인, 소견 LoRA, V6–V9, 기록·데스크 패널 | 확정 기록만 입력한다. 타 기관 문서·근거 누락·시간 초과는 승인된 규칙 템플릿으로 복귀한다. 소견 버전·인용·검토 수정 이력을 재조회한다. |
| 17 | [ ] 앱의 소견·검토 상태 연결 · Android | 13·16 | 원격 DTO, 저장소, 상세/조치 화면 | 1단계 서버 확정 판독, 2단계 웹 Subject 연결 후 이력 소견을 표시한다. 미연결·소견 대기·규칙 대체·근거 표시·검토 보류를 fixture와 스테이징에서 시험하고 오프라인에서는 단말 출처를 표시한다. |
| 17a | [ ] iOS P4 진입 조건 확인 · iOS·QA | P0 계약부터 병행, P4 진입 전 완료 | iOS 저장·전송·Wi-Fi·LFA 및 아래 11개 시험 | 각 항목의 소스 버전·기기·기대값·실측을 기록하고 iOS 현장 그림자 착수 전에 미통과 항목을 해소한다. |
| 18 | [ ] iOS·서버·Android 동등성 및 단계 배포 · QA·플랫폼 | 08·10–17·17a, 실물·단말 확보 | 외부 골든셋, CI, 모델 레지스트리, 배포 포인터 | 본문의 평가표 기준으로 골든·그림자·전문가 시험 성적을 남긴다. 미달 버전 승격 차단, 30분 이내 복귀, 이전 기록 재현까지 확인한다. |

## iOS P4 진입 시험 (17a)

[소프트웨어 아키텍처 §13의 P1 항목](../docs/architecture/D-FREE_Android_iOS_소프트웨어_아키텍처.md)을 기준으로 각각 확인한다.

- [ ] 1. 등록 위치의 취득·DB 보관·API 매핑·웹 보존을 계약 버전별로 검증한다. 일반 API 원 좌표 종료 후에는 새 검사 장소 계약으로 시험한다.
- [ ] 2. 등록한 생년월일·이메일·전화번호가 빈 문자열로 바뀌지 않는지 시험한다.
- [ ] 3. 서버용 device_id·test_type·날짜·null 직렬화가 Android 계약과 일치한다.
- [ ] 4. 첫 요청 전 JSON·계정·파일 해시를 고정하고 재시작·재시도 후 같은 스냅샷을 보낸다.
- [ ] 5. 대기 검사·dual 업로드의 owner와 현재 서버 세션을 대조하고 계정 전환 시 타 계정 건을 보류한다.
- [ ] 6. 중간 실패 후 markFailed가 이미 성공한 전송 단계나 영수증을 덮어쓰지 않는다.
- [ ] 7. ServerContractError와 성공 응답 필수값 누락을 조치 필요로 분류하고 자동 반복을 멈춘다.
- [ ] 8. 결과 이미지 pending/failed 건은 생성 복구로 보내고 실제 legacy 기록만 구계약을 사용한다.
- [ ] 9. 앱 재실행·네트워크 복귀·429 응답에서 영속 대기열과 backoff가 동작한다.
- [ ] 10. 서명된 실기기에서 Wi-Fi entitlement, 리더 가입·소켓 촬영, 권한 거부를 시험한다.
- [ ] 11. Swift LFA의 ROI와 빈 채널 처리 결과를 동일 원본·기대값으로 Android와 비교한다.

## 개발 중 확인점

- [ ] **01–03 완료** · 운영 진입점에서 샘플 출력이 사라지고 구기록의 측정 의미를 보존한다. Android·서버가 같은 fixture를 읽는다.
- [ ] **04–08 완료** · 실제 원본 한 장에서 두 레인의 근거와 QC를 저장하고 재시작 후 재조회한다. 모델이 없어도 이 경로를 시험할 수 있다.
- [ ] **09–13 완료** · 골든 입력을 이용해 로컬 판독·서버 판독 차이를 설명하고, 오프라인 대기와 모델 폴백을 재현한다.
- [ ] **14–18 완료** · 대상자 이력과 지역 정보를 분리한 채 근거를 추적하고, 그림자 운영·배포·복구 지표를 승인 기록에 첨부한다.

## 검증 명령과 환경

- Android 단위·계약 시험은 프로젝트 루트에서 `./gradlew :app:testDebugUnitTest`로 수행한다. 전송 호환은 기존 `CaptureUploaderTest`, `DualImageUploadTest`, `ContractFixtureTest`에 새 버전 fixture를 추가해 확인한다.
- 빌드 변형의 분리는 `./gradlew :app:assembleDebug :app:assembleRelease`로 검사한다. 배포 구성에서 디버그 전용 자산에 의존하는 경로가 없는지 확인한다.
- 연결 단말에서 `./gradlew :app:connectedDebugAndroidTest`를 수행한다. 마이그레이션·결과 이미지·로컬 UI 시험과 실서버 접속이 필요한 acceptance 시험의 결과를 구분한다. 실서버 계약 시험에는 전용 시험 계정·비식별 fixture와 대상 환경이 필요하다.
- 리더 연동은 offlineDemo·skipDeviceConnection을 끄고 실제 리더로 확인한다. 모델 지연은 단위 시험 시간과 분리해 기준 기종·등급·발열·모델 판·샘플 수와 함께 기록한다.
