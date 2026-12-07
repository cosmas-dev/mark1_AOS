# 앱 → Worker → Screening queue 자동 등록 변경 명세

- 작성일: 2026-10-27
- 대상 화면: `https://d-free.cosmasbio.co/positive`
- 문서 상태: 구현을 위한 **제안 계약**. 기존 서버에 신규 필드/API가 이미 존재한다는 의미가 아니다.
- 목적: 앱에서 검사 전송을 완료하면 웹에서 다시 입력하거나 `Upload and register`를 누르지 않아도 Screening queue에 검사 1건이 등록되고 상세 화면의 값이 자동으로 채워진다.
- 범위: 앱 데이터 수집·저장·전송, Worker 검증·저장·자동 등록, 웹 조회·표시·정정, 공동 인수 테스트.
- 이 문서는 구현 명세이며 운영 배포·운영 데이터 변경을 수행했다는 보고서가 아니다.

## 1. 근거와 기존 계약과의 관계

검토한 자료:

1. `APP_AGENT_IMPLEMENTATION_PROMPT.md`
2. `COSMAS_Worker_구현명세.md`
3. 첨부 화면 3장: Mobile receipt inbox, Screening queue, Import screening image
4. 앱 저장소의 `docs/APP_WORKER_COMPATIBILITY.md`, `docs/APP_TO_WORKER_QUESTIONS.md`, `app/src/main/java/com/cosmasbio/mark1/data/remote/Mark1Api.kt`

`APP_WORKER_HANDOFF.md` 및 Worker/웹 소스는 이번 작성 시 확인하지 못했다. Worker/웹 담당자는 실제 스키마·권한·API와 대조하여 아래 제안 필드 및 경로를 확정해야 한다. 앱의 기존 보고서에 기록된 서버 시험 결과는 과거 기록이며 이번 작업에서 재시험하지 않았다.

기존 계약은 전송 완료와 웹 등록을 구분한다. 본 변경은 이 구분을 유지하면서 **전송 완료 후 웹 등록을 자동 실행**하는 기능을 추가한다. `sync_status=COMPLETE`만으로 웹 등록 성공을 추정하지 않는다.

기존 원 명세의 `t_detected=true → POSITIVE` 규칙은 사용하지 않는다. 채널별 판독값은 합의된 기기/알고리즘 계약으로만 생성한다. 웹 자동 등록은 판독 완료나 확증검사 완료를 의미하지 않는다.

## 2. 목표 동작과 완료 기준

정상 흐름:

1. 앱에서 대상자, 사건번호, County, 채취시각, 메모를 확보하고 검사 이미지·분석 데이터를 저장한다.
2. 앱은 동일 `capture_id` / `upload_id`로 대상자 → 검사 메타 → 원본 이미지 → 분석 데이터를 전송한다.
3. Worker는 모든 필수 자료가 저장·검증된 시점에 자동 등록을 수행한다. 이미지와 분석 도착 순서가 바뀌어도 동일하게 동작한다.
4. Worker는 대상자와 사건을 연결하고 원본·채널별 결과가 연결된 Screening record를 한 번만 생성한다.
5. 응답/상태 조회에서 `registration_status=REGISTERED`와 `screening_id`를 반환한다.
6. 웹 Screening queue와 해당 상세 화면에 표시한다. 정상 건에 수동 등록 모달을 요구하지 않는다.

여기서 “바로 등록”은 **필수 업로드 완료 후 서버 등록 처리 → 웹의 다음 조회에 노출**을 뜻한다. 메타데이터만 도착한 시점의 불완전한 레코드를 정상 검사로 노출하지 않는다. 제안 성능 인수 기준은 정상 시험 환경에서 필수 업로드 완료 후 5초 안에 queue 조회 결과에 포함되는 것으로 한다. 담당자는 부하 조건과 웹 갱신 주기를 함께 확정한다.

미판독 또는 invalid 결과여도 식별·권한·원본 검증이 정상이라면 queue 등록은 허용한다. 양/음성 값을 만들지 않고 해당 채널을 `Review`로 표시한다. 대상자 연결 불가·지역 불명·원본 충돌 등 등록 자체를 막는 문제는 별도 검토 대상으로 남긴다.

## 3. 화면 필드와 데이터 책임

아래 필드명은 기존 필드를 제외하고 신규 제안이다. 앱·Worker·웹은 확정한 동일 계약을 사용한다.

| 화면 항목 | API 데이터 | 생성/확보 주체 | 자동 처리 규칙 |
|---|---|---|---|
| Original image | 기존 이미지 API, `image_sha256`, `image_content_type` | 앱/기기 | 원본 바이트 업로드, 해시 검증 후 Screening record에 연결 |
| Subject | 기존 `person_id` 및 `/persons` 데이터 | 앱 선택/입력, 서버 연결 | 기관 범위의 안정적인 ID로 웹 subject와 연결; 이름만으로 병합 금지 |
| Case number | 신규 `case_number` | 앱 입력 또는 서버 발급 | 값이 있으면 해당 사건 연결/생성 정책 적용; 없으면 서버가 고유 번호 발급 |
| County | 신규 `county_code` | 앱에서 서버 기준 목록 선택 | 표시명 대신 canonical code 전송; 웹의 county ID로 매핑 |
| Collected at | 기존 `captured_at` | 앱/기기 | ISO-8601 UTC 저장, 웹은 기존 화면 시간대 정책으로 표시 |
| Cannabis · top channel | 신규 `screening_results.channels` 중 `analyte=THC`, `position=TOP` | 합의된 판독 계약 | 결과/상태를 자동 반영; 미판독은 Review |
| Fentanyl · bottom channel | 신규 `screening_results.channels` 중 `analyte=FENTANYL`, `position=BOTTOM` | 합의된 판독 계약 | 결과/상태를 자동 반영; 미판독은 Review |
| Review note | 신규 `review_note` | 앱 검사 메모 | 없으면 빈 문자열로 채움; 앱 제공 메모라는 출처 보존 |
| Officer | 기존 `user_id` + 인증 주체 | 서버 인증 | 토큰과 대조, 서버 사용자 표시명 연결 |
| Reader | 기존 `device_id` | 앱/기기 | 등록된 기기 정보로 표시 |

“자동 채움”은 웹에서 같은 정보를 다시 입력하지 않는다는 뜻이다. 사건번호는 서버가 발급할 수 있고, 검토 메모는 빈값이 가능하다. County를 검사자 소속이나 좌표로 추측하지 않는다. 기본값을 사용한다면 사용자가 확인한 설정을 검사별로 저장한다.

상세 화면의 추가 정보(성별·직업·주소·검체번호 등)는 기존 문서에 모두 정의되어 있지 않다. 이미 연결된 서버 subject 정보는 조회해서 표시하고, 없는 값은 `미입력`으로 표시한다. 생년월일에서 나이를 계산할 수 있지만 성별·직업을 추정하지 않는다. 검체번호는 기존 서버 생성 규칙을 확인하고 없으면 별도 규칙을 합의한다. 이번 자동 등록을 위해 임의 값을 만들지 않는다.

## 4. API 변경 계약

### 4.1 기존 API 유지

- `POST /api/v1/persons`
- `POST /api/v1/captures`
- `POST /api/v1/captures/{capture_id}/image`
- `POST /api/v1/captures/{capture_id}/analysis`

기존 인증·opaque 토큰·원본 전송 규칙을 유지한다. `upload_id`는 captures 본문에, 같은 값은 이미지/분석 요청의 `X-Upload-Id`에 전달한다. 모든 단계와 조회는 동일 기관 및 소유권 검증을 적용한다.

### 4.2 메타데이터 확장

신규 계약 버전은 `screening_contract_version: 1`로 명시한다. 이는 기존 API 경로의 v1과 별개인 기능 계약 버전이다. 앱은 서버 지원이 확인된 환경에서만 활성화한다.

```json
{
  "screening_contract_version": 1,
  "capture_id": "470cd121-3ca5-42d5-a4b0-3ad05001f4c5",
  "upload_id": "8a7694d9-6ebc-49ea-9b8e-d694f25225c8",
  "user_id": "synthetic-inspector@example.invalid",
  "person_id": "e5b0b9d9-c676-4e54-97eb-80eadd33f59d",
  "device_id": "SYNTHETIC-READER",
  "captured_at": "2026-10-27T05:40:00.000Z",
  "image_sha256": "<실제 원본 바이트의 SHA-256 hex 64자리>",
  "image_content_type": "image/png",
  "test_type": "Multi-Panel Drug Test",
  "case_number": null,
  "county_code": "<서버 기준 목록에서 선택한 유효 코드>",
  "review_note": "합성 연동 시험",
  "auto_register": true
}
```

예시는 합성 데이터 구조 설명이며 꺾쇠 부분은 실행 가능한 fixture에서 실제 값으로 교체한다.

| 신규 필드 | 타입/규칙 |
|---|---|
| `screening_contract_version` | 정수 1. 지원하지 않는 버전은 명시적 오류 |
| `auto_register` | boolean. 신규 정상 흐름에서 true; 기존 클라이언트의 생략은 기존 접수 동작 유지 |
| `case_number` | 문자열 또는 null. null/생략이면 서버 발급; 빈 문자열은 검증 오류. 서버 발급 번호는 재시도에도 동일 |
| `county_code` | 자동 등록 시 필수 문자열. 서버 기준 목록 및 기관별 권한 검증 |
| `review_note` | 문자열. 생략이면 빈 문자열. 초기 등록 메모이며 이후 웹 검토 메모를 재전송으로 덮어쓰지 않음 |

`person_id`, 유효한 채취시각, 원본 이미지, 분석 단계 완료는 신규 자동 등록의 필수 조건이다. 대상자가 없는 기존 업로드는 접수 가능하지만 자동 등록 조건 미충족으로 표시한다. 필드 길이 상한은 기존 웹/DB 제약과 대조해 양쪽에 동일하게 적용하고 계약 fixture에 경계값을 포함한다.

### 4.3 채널별 분석 결과 확장

기존 분석 필드와 `raw_json`을 보존하면서 다음 객체를 추가한다. 원시 분석값과 화면 판독값을 별도로 저장한다.

```json
{
  "raw_json": "{}",
  "screening_results": {
    "interpretation_contract_id": null,
    "algorithm_version": null,
    "channels": [
      {"analyte": "THC", "position": "TOP", "result": null, "interpretation_status": "UNINTERPRETED"},
      {"analyte": "FENTANYL", "position": "BOTTOM", "result": null, "interpretation_status": "UNINTERPRETED"}
    ]
  }
}
```

- 이 2채널 제품 계약에서는 THC/TOP 및 FENTANYL/BOTTOM을 정확히 한 번씩 보낸다. 누락·중복·반대 위치는 명시적 검증 오류다. 다른 키트는 별도 버전 계약을 사용한다.
- `result`: `POSITIVE`, `NEGATIVE`, `INVALID`, null.
- `interpretation_status`: `INTERPRETED`, `UNINTERPRETED`, `INVALID`.
- 허용 조합: INTERPRETED + POSITIVE/NEGATIVE, UNINTERPRETED + null, INVALID + INVALID.
- INTERPRETED/INVALID를 보내려면 서버가 허용한 `interpretation_contract_id` 및 `algorithm_version`을 명시한다. 근거가 없는 앱 계산 결과를 검증된 결과로 저장하지 않는다.
- 판독 계약이 아직 없으면 위 예시처럼 두 채널 모두 UNINTERPRETED로 전송한다. 서버는 queue에 등록하되 웹 두 드롭다운은 `Review`로 자동 설정한다.
- INVALID는 웹에서 별도 상태로 표시한다. 기존 드롭다운이 Positive/Negative/Review만 지원하면 `Review` 선택과 `Invalid` 배지를 함께 표시하고 원래 값은 보존한다.
- 종합 양성 배지는 유효하게 판독된 채널 중 하나 이상 POSITIVE인 경우에만 표시한다. 두 채널 모두 NEGATIVE일 때만 종합 Negative, 나머지는 Review로 표시한다. 채널별 invalid/미판독 표시는 종합 배지와 별개로 유지한다.
- 양성/음성까지 자동 채우려면 실제 기기 출력과 채널 의미·invalid/약한 선 처리 규칙을 먼저 확정해야 한다. 이 확정 없이도 Review 상태의 자동 등록 기능은 구현 가능하다.

### 4.4 대상자·사건·County 연결

- `/persons`에서 받은 모바일 person과 웹 subject의 영속 매핑을 기관 단위로 유지한다.
- 신규 대상자는 권한과 필수값 검증 후 웹 subject를 생성/연결한다. 기존 reviewed subject만 허용하는 웹 제한은 자동 등록 대상에 맞게 수정한다. 별도의 사람 검토 상태는 보존하며 자동으로 “사람 검토 완료”로 만들지 않는다.
- 동일 이름·생년월일만으로 기존 사람과 자동 병합하지 않는다. 충돌/모호한 기존 매핑은 검토로 전환한다.
- 사건번호 제공 시 기관 범위에서 검색하고 대상자 연결을 검증한다. 같은 사건에 여러 검사는 허용하되 사건번호만으로 검사를 중복 제거하지 않는다.
- 사건번호가 없으면 서버가 원자적으로 발급한다. 제공된 번호가 새 번호인 경우에는 권한 있는 사건 생성 경로로 생성한다. 충돌이나 대상자 불일치는 자동 연결하지 않는다.
- County는 서버의 기존 기준 목록 API를 재사용한다. 모바일 접근 가능한 API가 없으면 신규 목록 API를 추가한다. 제안 경로는 `GET /api/v1/screening-reference-data`이며 실제 경로는 서버팀이 확정한다.
- 목록 응답은 최소 `counties[{code,name,active}]`와 지원 `screening_contract_versions`를 제공한다. 앱은 선택값을 저장하고 오프라인에서도 사용하되 서버가 최종 유효성을 검증한다.

### 4.5 등록 상태 응답 및 조회

모바일 flat JSON 응답에 아래 필드를 추가한다. 아래 REGISTERED 예시는 **미판독이지만 웹 등록된 건**이다.

```json
{
  "capture_id": "470cd121-3ca5-42d5-a4b0-3ad05001f4c5",
  "upload_id": "8a7694d9-6ebc-49ea-9b8e-d694f25225c8",
  "receipt_id": "<server receipt id>",
  "sync_status": "COMPLETE",
  "registration_status": "REGISTERED",
  "screening_id": "<server screening id>",
  "case_number": "<server assigned case number>",
  "registered_at": "2026-10-27T05:40:03.000Z",
  "review_required": true,
  "review_reasons": ["RESULT_UNINTERPRETED"],
  "registration_blockers": [],
  "result": null,
  "interpretation_status": "uninterpreted"
}
```

| `registration_status` | 의미 | 웹/앱 동작 |
|---|---|---|
| `NOT_REQUESTED` | 구버전 또는 자동 등록 미요청 | 기존 receipt 처리 |
| `WAITING_FOR_UPLOAD` | 필수 업로드 미완료 | 미완료 단계 전송 계속 |
| `REGISTERING` | 서버 등록 작업 대기/진행 | 앱은 업로드를 되풀이하지 않고 상태 조회 |
| `REGISTERED` | Screening record 저장 완료 | queue 노출, 앱에 웹 등록 완료 표시 |
| `REVIEW_REQUIRED` | 대상자·사건 충돌 등으로 등록 불가 | inbox에서 사유·수정 경로 제공 |
| `FAILED` | 서버 등록 재시도 소진 등 처리 실패 | 원본 보존, 운영 재처리 및 앱 안내 |

`review_required`는 판독 검토와 등록 검토 모두 포함할 수 있으므로 등록 성공 여부를 결정하는 데 단독 사용하지 않는다. `registration_blockers`는 등록을 막는 사유만 담는다. 기존 클라이언트와의 호환성을 위해 신규 응답 의미는 계약 버전 1 요청에서 적용한다.

신규 제안 조회 API: `GET /api/v1/captures/{capture_id}/uploads/{upload_id}/status`. 같은 상태 모델과 `screening_id`를 반환하고 Bearer·기관·소유권을 검증한다. 해당 묶음이 없으면 404, 다른 기관 자료는 노출하지 않는다.

- 단계 저장 성공은 기존 200/201을 유지할 수 있다. 등록 비동기 처리/검토 접수는 202와 명시적 상태를 반환한다.
- 계약 버전 1 응답은 식별자·`sync_status`·`registration_status`를 필수 파싱한다. REGISTERED에는 `screening_id`, `case_number`, `registered_at`이 필수다.
- 빈 본문, 잘못된 JSON, 필수 상태 누락을 “웹 등록 완료”로 처리하지 않는다. 상태 조회로 복구한다.
- 등록 대기 시 앱은 지수 백오프 및 서버 Retry-After를 적용해 조회한다. 앱 종료/재시작 후에도 이어서 조회한다. 영구 실패를 무한 조회하지 않는다.
- 서버 상태 처리와 앱 업로드 재시도는 별도로 관리한다. 202라고 이후 이미지/분석 전송을 무조건 중단하지 않는다.

## 5. 앱 수정 사항

현재 확인된 DTO는 사건번호·County·메모 및 위 채널 객체를 포함하지 않는다. 아래 파일은 조사 시작점이며 실제 변경 범위는 구현 시 확인한다.

| 영역/파일 | 수정 내용 |
|---|---|
| `data/remote/Mark1Api.kt` | 메타/분석 DTO 확장, 기준 목록·등록 상태 API, 버전별 응답 모델 |
| `data/local/Entities.kt`, `Mark1Database.kt`, `Daos.kt` | 새 필드, 등록 상태/ID/서버 사건번호, 조회 작업 상태, 고정 payload 스냅샷 저장 및 기존 데이터 migration |
| 검사 입력·결과 화면 / `ui/Mark1ViewModel.kt` | County 선택, 사건번호 입력 또는 서버 발급 안내, 메모 저장, 대상자 연결 확인 |
| `data/sync/CaptureUploader.kt` | 스냅샷 기반 전송, 채널별 데이터 매핑, 응답 검증 및 등록 상태 저장 |
| `data/sync/SyncWorker.kt` | 재시작 복구, 업로드와 등록 조회 작업 분리, 계정별 처리 |
| `data/sync/ServerHttp.kt` | 신규 필수 응답 검증 및 오류 분류; 구버전 호환 유지 |
| `ui/screens/DiagnosisReportScreen.kt` | 전송 완료/웹 등록 대기/웹 등록 완료/판독 검토 필요를 독립적으로 표시 |

앱 구현 요구:

1. 최초 전송 전에 메타·대상자·분석 JSON 및 원본 파일 참조/해시를 영속 스냅샷으로 고정한다. 재시도 중 변경된 대상자 정보를 다시 읽어 payload를 바꾸지 않는다.
2. 동일 묶음 재시도는 동일 ID·내용을 사용한다. 충돌을 새 upload ID 생성으로 우회하지 않는다.
3. 사용자가 입력을 수정하면 명시적 정정 흐름을 사용한다. 이미 등록된 검사 변경은 새 검사 생성으로 처리하지 않는다.
4. 로컬 상태, 서버 전송 상태, 등록 상태, 판독 상태를 별도 저장한다.
5. `REGISTERED` 확인 전에는 “웹 등록 완료”를 표시하지 않는다. 미판독 등록은 “웹 등록 완료 · 판독 검토 필요”로 표시한다.
6. 계정 전환 시 기존 큐 소유자를 바꾸지 않는다. 토큰·개인정보·원본 분석 전문을 일반 로그에 출력하지 않는다.
7. 기존 검사 데이터 migration에서 County나 사건번호, 판독 결과를 임의 생성하지 않는다. 과거 건은 별도 복구 정책을 적용한다.

## 6. Worker 수정 사항

### 6.1 저장과 자동 등록 트리거

- 신규 메타·채널 객체·버전을 검증하고 원문 및 구조화 데이터를 저장한다.
- 메타/이미지/분석의 각 단계 저장 이후 동일한 `tryRegisterScreening(capture_id, upload_id)` 처리를 실행하거나 영속 작업으로 예약한다.
- 자동 등록 조건: 버전 지원, auto_register=true, 인증·기관 검증 완료, 대상자/사건/County 연결 가능, 유효 채취시각, 원본 저장 및 해시 일치, 분석 요청 저장 및 두 채널 스키마 유효.
- UNINTERPRETED/INVALID 자체는 등록 차단 사유가 아니다.
- 이미지 저장 여부는 R2 객체와 D1 참조의 일관성을 검증한다. 해시 불일치는 등록하지 않는다.
- Worker 요청 종료 후 사라질 수 있는 메모리 작업만으로 등록을 실행하지 않는다. D1의 영속 작업/outbox 또는 동등한 재처리 구조를 사용한다.
- R2와 D1은 하나의 트랜잭션으로 취급하지 않는다. 원본 저장 확인 후 D1 등록을 원자적으로 처리하고, 중간 장애는 재조정 작업으로 복구한다.

### 6.2 중복 방지와 정정

- 기관 + capture를 Screening record의 중복 방지 키로 사용한다. 하나의 capture에 등록된 screening은 하나다.
- 기관 + capture + upload를 접수 묶음 및 처리 작업의 고유 키로 사용한다.
- 동일 upload·동일 내용은 기존 결과와 동일 screening ID를 반환한다. 동시 요청에도 DB 고유 제약으로 하나만 생성한다.
- 같은 upload에 다른 payload/image hash가 오면 409 `UPLOAD_CONTENT_CONFLICT`, 원본과 기존 등록을 보존한다.
- 동일 capture의 다른 upload가 이미 등록된 검사 변경을 시도하면 별도 정정 승인이 없는 한 409 `REGISTERED_CAPTURE_CHANGE_REQUIRES_REVIEW`로 처리한다.
- 웹에서 사람이 수정한 판독·메모·대상자 연결을 앱 재전송으로 덮어쓰지 않는다. 정정은 변경 전후 값·담당자·시각·사유를 기록하는 기존 웹 정정 기능으로 처리한다.
- 자동 등록과 기존 수동 Upload and register도 같은 중복 방지 서비스를 사용한다.

### 6.3 장애·오류

| 상황 | 처리 |
|---|---|
| 신규 필드 형식/채널 조합 오류 | 400 + 필드별 오류, 앱 조치 필요 |
| County 비활성·기준 목록 변경 | 400 `INVALID_COUNTY`, 재선택 요구 |
| 인증/권한 오류 | 기존 401/403 규칙 유지 |
| 원본 충돌/정정 요구 | 409, 자동 우회 금지 |
| 정상 업로드 후 대상자/사건 연결 모호 | 202, REVIEW_REQUIRED + blockers, 원본 보존 |
| 일시 서버 장애 | 5xx/영속 작업 retry, 상태 조회 가능 |
| 업로드 성공 후 등록 작업 실패 | sync COMPLETE 유지, registration FAILED/REGISTERING으로 분리; 전체 파일 재전송 요구 금지 |

모든 오류는 기존 오류 envelope와 기계 판독 가능한 code를 사용한다. 등록 실패 재처리는 기존 접수 데이터를 사용하며 새 검사로 생성하지 않는다. 운영 로그는 capture/upload/receipt/screening ID와 오류 코드 중심으로 기록한다.

## 7. 웹 수정 사항

1. Screening queue 조회 대상에 모바일 자동 생성 Screening record를 포함한다. 기존 합성 데이터·수동 등록과 같은 조회/권한 경로를 사용한다.
2. 새 레코드는 기존 정렬·필터 정책에 따라 표시한다. 미판독 건도 `All results` 및 Review 필터에서 확인 가능해야 한다. 사용자가 특정 필터를 선택해 숨겨진 경우 등록 실패로 안내하지 않는다.
3. 선택 시 원본 이미지, 대상자/사건/County/채취시각, 두 채널 결과, 메모, 검사자/기기를 자동 조회·표시한다.
4. 원본 이미지 보기·다운로드는 기존 인증 경로를 사용하며 R2 공개 URL을 만들지 않는다.
5. 정상 자동 등록 건에는 Import 모달을 요구하지 않는다. 등록된 receipt는 inbox의 “미등록/조치 필요” 목록에서 제외하거나 Registered와 상세 링크로 표시한다.
6. 등록 차단 건은 inbox에 사유와 이미 수신된 값들을 보여주고, 사용자는 부족하거나 충돌한 항목만 수정한다. 재등록 시 동일 screening 중복 방지 규칙을 적용한다.
7. 기존 Import 모달은 수동 업로드/예외 복구용으로 유지한다. 모바일 receipt를 열면 수신된 필드를 미리 채운다.
8. 등록 이벤트, polling 또는 기존 query invalidation으로 화면을 갱신한다. 기관·필터별 캐시를 올바르게 갱신하고 중복 카드가 나타나지 않게 한다.
9. Screening records/Positive screenings/Review required 통계에 자동 등록 건을 정확히 한 번 반영한다. 미판독을 음성으로 집계하지 않는다.
10. 앱 메모와 이후 담당자 검토 메모의 출처·수정 이력을 구분한다. 자동 등록이 사람의 검토 완료로 표시되지 않게 한다.

## 8. 기존 Mobile receipt inbox 자료 처리

기존 접수 건은 일괄 정상 등록하지 않는다. 먼저 읽기 전용 dry-run으로 다음을 분류한다.

- 이미 Screening record와 연결됨: 중복 생성 금지, 기존 링크 복원.
- 필수 데이터 및 대상자/사건/County 매핑이 충분함: 자동 등록 후보.
- 원본·지역·대상자 연결 등 부족: 부족 항목 목록과 보완 화면 제공.
- 판독만 없음: 다른 등록 조건이 충족되면 Review 상태로 등록 가능.

백필은 별도 실행 작업이며 실제 운영 변경 전에 후보 건수·제외 사유·중복 방지 결과를 검토한다. 원본을 삭제하지 않고 기존 receipt와 등록 결과를 연결한다. 이름으로 병합하거나 County를 임의 추정하지 않는다.

## 9. 공동 인수 테스트

합성 fixture를 사용한다. 각 시험은 앱 serializer payload, 서버 저장값, queue 조회, 화면 표시를 대조하고 실제 실행 결과를 기록한다.

| 번호 | 시나리오 | 합격 기준 |
|---|---|---|
| T01 | 정상 메타·원본·두 채널 판독 전송 | 수동 등록 없이 screening 1건, 모든 화면 값 일치 |
| T02 | 사건번호 미입력 | 서버 번호 발급, 앱/웹 동일 번호, 재시도에도 번호 불변 |
| T03 | 두 채널 UNINTERPRETED | queue 등록, 두 필드 Review, 양성/음성 오표시 없음 |
| T04 | 한 채널 INVALID/미판독 | 채널 상태 보존, 해당 검토 표시, 등록 가능 |
| T05 | County 누락/비활성 또는 대상자 연결 충돌 | 임의 기본값 없음, 명확한 차단 사유, 원본 보존 |
| T06 | 메타만 전송, 이미지 또는 분석 누락 | WAITING_FOR_UPLOAD, 정상 등록 완료 오표시 없음 |
| T07 | 분석과 이미지 도착 순서 역전 | 마지막 필수 단계 도착 후 정확히 한 번 등록 |
| T08 | 응답 유실·중복·동시 요청 | 같은 screening ID 반환, DB/queue/통계 중복 없음 |
| T09 | 동일 upload에 다른 내용 | 409, 기존 원본/등록 보존 |
| T10 | R2 저장 후 장애, D1 등록 후 응답 유실 | 영속 작업/상태 조회로 복구, 유실·중복 없음 |
| T11 | 등록 작업 지연/실패 | 앱 업로드 반복 없음, 상태 조회 및 서버 재처리 가능 |
| T12 | 오프라인·앱 종료·재시작 | 동일 snapshot/ID 유지, 등록 상태 조회 재개 |
| T13 | 계정 전환·다른 기관 ID 접근 | 타 계정 큐 전송/타 기관 조회·연결 차단 |
| T14 | 웹 사람이 판독/메모 수정 후 앱 재전송 | 사람의 수정 유지, 감사 이력 보존 |
| T15 | 구버전 앱 | 기존 receipt 접수 유지, 신규 필드 미지원으로 전체 전송 파손 없음 |
| T16 | UTC/웹 현지 시간대·서머타임 경계 | 동일 시점 표시, 채취시각 임의 변경 없음 |
| T17 | 기존 receipt 백필 및 수동/자동 등록 경쟁 | 기존 screening 재사용, 중복 없음 |
| T18 | 신규 응답 빈 본문/잘못된 JSON/ID 누락 | 등록 완료 오표시 없음, 조회 복구/명확한 오류 |
| T19 | 원본 해시 불일치·채널 중복/잘못된 위치 | 검증 오류, 정상 검사로 등록하지 않음 |
| T20 | 정상 업로드 후 웹 갱신 | 합의된 시간 내 queue 노출, 상세·필터·통계 일치 |

검증 증거는 개인정보 없는 capture/upload/receipt/screening ID, 원본 hash, 앱/서버 버전, 응답, 테스트 결과로 남긴다. mock 통과와 실제 서버·브라우저 통합 검증을 별도로 보고한다.

## 10. 구현 순서와 담당별 제출물

1. Worker/웹 담당: 실제 스키마와 기존 수동 등록 경로 조사, 필드 타입·상한·목록 코드·상태 API 확정.
2. 기기/알고리즘 담당: 채널별 결과 계약과 버전 확정. 미확정 동안은 Review 자동 등록 범위로 진행.
3. Worker/웹 담당: migration, 대상자/사건 매핑, 멱등 등록 서비스, 상태 조회, query/UI 구현 및 계약 fixture 제공.
4. 앱 담당: 입력·로컬 migration·DTO·payload 스냅샷·전송/조회·상태 UI 구현.
5. 공동: T01~T20 실행, 필드/권한/재시도/원본 대조, 미실행 항목과 사유 기록.
6. 서버 지원 확인 후 기능 활성화. 서버 먼저 배포하고 앱 기능을 점진 활성화한다. rollback 시 신규 자동 등록을 중단하되 이미 저장된 원본·등록·매핑을 보존한다.

제출물:

- 앱: 변경 코드, DB migration, 실제 serializer 합성 fixture, 단위/네트워크 시험 보고서.
- Worker/웹: 확정 API 계약, DB migration, 자동 등록·중복/장애 복구 테스트, UI 검증 결과.
- 공동: 필드 매핑표, 채널 판독 계약, 실제 end-to-end 시험 결과, 기존 receipt dry-run 보고서.
- 문서 정리: `APP_WORKER_HANDOFF.md`와 앱 호환성/질문 문서에 새 계약을 반영하고, “전송 완료와 등록 완료는 다르다”는 구분은 유지하면서 자동 등록 흐름을 추가한다.

최종 완료 조건은 **앱에서 1건 전송 → 웹에서 수동 입력/등록 없이 Screening queue에 1건 표시 → 상세 필드와 원본이 일치 → 앱에서 screening ID를 확인**하는 전체 흐름이 실제 통합 시험에서 검증되는 것이다.
