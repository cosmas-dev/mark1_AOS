# 02 · 기존 검사 이력의 T 신호 보존

2026-12-03 · Android 구현 및 에뮬레이터 검증 완료. 실물 키트의 성분별 극성 대조는 대기 중이다.

## 검사 이력에서 바뀐 점

기존 이력 쿼리의 `COALESCE(a.tDetected, 0) AS positive`는 분석 행이 없는 촬영에도 `positive=false`를 반환했다. 이전 리포트 카드는 이 필드를 표시하지 않았다. 이번 변경은 조회 모델에서 이 별칭을 제거하고 저장 당시의 검출·약신호 플래그와 채널을 읽는다. 리포트 카드에는 **T 신호** 행을 추가했다.

| 저장된 근거 | 이력 카드의 T 신호 |
|---|---|
| 선 분석에서 검출 플래그만 참 | 검출 |
| 선 분석에서 약신호 플래그만 참 | 약한 신호 |
| 두 플래그가 거짓이고 선 위치 또는 기존 JNI의 실제 분석 채널이 확인됨 | 미검출 |
| 해당 촬영에 분석 행이 없음 | 분석 기록 없음 |
| DEMO 생성값, DOT_INT8 스팟 분류, 출처 불명·위치 없는 기록, 두 플래그가 동시에 참 | 측정 정보 없음 |

DOT_INT8에는 좌우 스팟 점수가 별도로 있다. 표의 ‘측정 정보 없음’은 구형 선형 분석의 T 신호 항목에만 적용된다. 어느 상태에서도 성분별 양성·음성이나 농도를 생성하지 않는다. 서버 판독 상태는 기존 동기화 행에서 따로 읽는다. 새 성분별 판정의 저장·표시는 계획 07–08번 범위다.

변경 위치는 `Daos.kt`, `DeviceModels.kt`, `DiagnosisReportScreen.kt`, 한국어·영어 문자열이다. Room v9 조회와 카드 표시만 바꿨으며 기존 저장 행을 갱신하는 마이그레이션은 없다.

## 기존 데모 자료 대조

- 기존 앱의 `DotDatasetSeeder`는 사진을 검사 ID와 연결하고 `analysis_results.rawJson`에 샘플 ID·모델·네 스팟의 점수와 존재 여부를 저장한다. `DOT_INT8.tDetected`는 좌우 T 중 하나라도 모델에서 검출됐다는 뜻이다. 독립적으로 측정한 성분별 양성·음성이나 키트 lot를 쓰는 경로는 이 코드에 없다.
- `~/Desktop/dataset/dot_dataset/annotations/all.csv`에서 고유 샘플 500건(학습 400, 검증 50, 시험 50)을 확인했다. 각 행에는 생성 시드와 좌우 C/T 존재 라벨이 있다. `reference/layout.yaml`의 성분 배정은 `biological_assignment: unconfirmed`다.
- 11월 23일 Galaxy S21 Ultra 작업 기록(`~/Desktop/dataset/LFA_PROGRESS.md`)에는 설치된 데모 앱의 촬영 파일 503개 중 500개가 합성 원본과 해시가 일치한다고 적혀 있다. **과거 단말의 파일 개수**다. 나머지 3개의 출처와 대응 검체의 기준 판정은 해당 기록으로 확인할 수 없다.
- 이번에는 Android Studio에서 API 35 에뮬레이터 연결과 계측 시험을 확인했다. Device Explorer의 앱 데이터 목록 접근이 거부되어 **현재 설치된 데모 DB의 전체 행 수와 개별 기록은 직접 집계하지 못했다**. 에뮬레이터 회귀 시험은 별도의 메모리 DB를 사용했다. 이후 04번에서 이 에뮬레이터의 설치된 CES 데모 v7 DB를 읽어 촬영 1건·분석 1건을 집계했다. 분석 원문에는 lot·panel_id·QR 문자열이 없었다. [후속 대조 결과](04-reader-input.md)

아래는 이번 작업에서 500개 원본 이미지와 직접 SHA-256으로 대조한 결과다. 라벨은 합성 이미지에 그린 점의 유무를 나타낸다.

| 대조 대상 | 원본 샘플 | 왼쪽 T | 오른쪽 T |
|---|---|---|---|
| 동결 CES APK의 `assets/dot/sample.png` | D0382 | 있음 | 있음 |
| Android 테스트 자산 `D0080.png` | D0080 | 없음 | 없음 |
| Android 테스트 자산 `D0493.png` | D0493 | 있음 | 없음 |

## 에뮬레이터 검증

2026-12-03 15:53 KST, Mark1_Pixel9_API35, Android 15. 일반 debug 빌드(`offlineDemo=false`)로 Android Studio의 `:app:connectedDebugAndroidTest`를 실행했다. 실행 2, 통과 2, 실패·오류·건너뜀 0. [JUnit 원본](02-emulator-junit.xml) · [재실행 구성](../../.run/Mark1-02-Legacy-History.run.xml)

| 회귀 시험 | 확인 결과 |
|---|---|
| historyPreservesStoredFlagsAndMissingAnalyses | 실제 Room v9에 검출·약신호·미검출·피크 없는 JNI·분석 행 없음·빈 분석·데모·스팟·상충 플래그 9종을 저장했다. 두 번 재조회해 검사별 상태, 원래 두 플래그, 분석 행 전체가 유지되는지 확인했다. |
| reportShowsMissingAnalysisThenUpdatesToWeakSignal | 검사 리포트 목록에서 ‘분석 기록 없음’을 확인했다. 같은 검사 ID에 약신호 분석을 저장하자 카드가 ‘약한 신호’로 갱신됐고 두 시점 모두 ‘미검출’은 표시되지 않았다. |

## 남은 완료 조건

같은 실물 키트의 촬영 원본, lot, 좌우 레인과 성분의 대응, 동일 검체의 독립 기준 판정을 연결해 T 신호와 대조해야 한다. 이번에 찾은 합성 라벨은 광학 회귀 시험에 사용할 수 있다. 실물 성분별 극성은 미확인으로 두고 02번 체크박스를 열어 두었다.
