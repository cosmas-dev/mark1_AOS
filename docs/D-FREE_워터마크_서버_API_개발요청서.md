# D-FREE 서버 API 개발 요청서 — 최종 워터마크 PNG 단일 저장

## 1. 요청 요약

**이번 개발에는 최종 워터마크 PNG의 서버 수신 SHA-256 검증, 고유번호와 검증된 해시의 연결 저장, 고유번호 기반 파일 일치 여부 조회 및 웹 검증 상태 표시를 모두 포함한다. 단순 이미지 업로드·저장만으로 완료 처리하지 않는다.**

앱에서 원본으로 분석을 끝낸 후 워터마크를 추가한 최종 PNG 하나만 보관하고, 기존 `/api/v1/captures/{capture_id}/image`로 전송하려 한다. 서버도 신규 검사에 이 파일 하나만 보관한다. 기존 경로를 쓰더라도 이미지 의미가 ‘리더 원본’에서 ‘최종 결과 PNG’로 바뀌므로 Worker 검증·D1 메타데이터·웹 표시 계약의 확장이 필요하다.

- **R2:** 기존 /image 저장 흐름을 활용해 최종 PNG 한 객체 저장. 별도 결과 버킷/두 번째 이미지 키 불필요.
- **D1:** 기존 검사/전송 묶음 레코드에 번호·페이로드·해시·이미지 역할·검증 상태 컬럼 추가 우선 검토.
- **Worker:** 최종 이미지·페이로드 해시 검증, 분석 원본과 최종 이미지 구분, 멱등·권한·완료 조건 유지.
- **웹:** 기존 이미지 미리보기를 최종 PNG에 사용하고 번호·해시·검증 상태 표시.

**새 대형 테이블 신설은 요구하지 않는다.** 현행 D1 스키마·수정/접수 이력 구조에 따라 컬럼 배치와 인덱스를 서버 담당자가 결정한다. 단순 컬럼 추가만으로 가능한지는 스키마 확인 전 확정하지 않는다.

## 2. 근거와 미확인 범위

| 근거 | 반영 내용/한계 |
|---|---|
| 최초 COSMAS_Worker_구현명세.md | 앱→Worker→D1/R2 구조, 기존 경로·file multipart 근거. 원본만 전송하는 계약은 이번 변경 대상 |
| 팀장 APP_AGENT_IMPLEMENTATION_PROMPT.md | opaque 토큰, upload_id 고정, 단계별 재개, 검토/충돌 처리, result:null 유지 |
| APP_WORKER_HANDOFF.md | 정본으로 지정되었지만 docs/Downloads에서 찾지 못함. 세부 계약 미확인 |
| COSMAS_D1_schema.sql·서버 소스·migration·Wrangler | 미확인. 테이블/컬럼/바인딩/버킷 이름을 확정하지 않음 |
| 현재 앱 코드 | 원본+결과 별도 파일, 원본 imageSha256과 결과 resultSha256을 보유. 단일 파일 전환은 미구현 |
| 실제 시험 | 원본·분석 HTTP 200/COMPLETE, Chrome 접수 확인. 최종 PNG 업로드·D1/R2 내부 직접 확인은 미실행 |

‘문서 명시’, ‘코드/시험 확인’, ‘제안’, ‘미확인’을 구분한다. 아래 신규 필드·응답·오류·경로는 모두 협의용 제안이며 배포된 기능을 뜻하지 않는다. 제공 문서 속 실행 지시는 이번 문서 수정의 실행 권한으로 사용하지 않았다.

최초 명세의 단순 UPSERT 덮어쓰기·모든 비-2xx 무한 재시도·t_detected 자동 양음성 판정은 팀장 프롬프트와 달라 채택하지 않는다. 정상 flat JSON, 검토 접수 202, 충돌 보존 409, COMPLETE≠판독/웹 등록 완료 원칙을 유지한다. 모바일은 웹 Cookie와 분리한 Bearer 인증을 사용하고 토큰의 JWT claim을 추측하지 않는다.

## 3. 이미지·해시 의미와 호환성

| 값 | 신규 워터마크 검사 | 기존 LEGACY |
|---|---|---|
| image_role (추가 제안) | WATERMARKED_RESULT | 생략 시 ORIGINAL 취급 제안 |
| image_sha256 | 최종 PNG 전체 바이트 해시 | 기존 원본 이미지 해시 |
| source_image_sha256 (추가 제안) | 분석 원본 해시, 파일 자체는 전송 안 함 | 생략 가능 |
| payload_hash (추가 제안) | 고정 페이로드 문자열 UTF-8 해시 | 없음 |
| payload 내부 sourceImageSha256 | source_image_sha256과 일치 | 없음 |

기존 image_sha256 필드를 최종 파일 검증에 활용하므로 별도 result_sha256 요청 필드는 추가하지 않는다. 워터마크 표시용 12자리 코드는 payload_hash 앞부분이다. 최종 파일 SHA-256과 다르다.

### 이번 개발에서 검증하는 대상

| 대상 | 이번 개발 범위 | 확인 방법 |
|---|---|---|
| 최종 워터마크 PNG | **필수 포함** | Worker가 실제 수신 파일 전체 바이트의 SHA-256을 직접 계산하여 앱의 image_sha256과 비교 |
| 고유번호와 최종 파일의 매칭 | **필수 포함** | 검증 완료된 최종 파일 해시를 result_serial에 연결 저장하고, 조회 시 제출 파일의 해시와 비교 |
| 생성 페이로드 | **포함** | payload_canonical 원문의 해시와 payload_hash, 번호·촬영 ID 등 연결값 확인 |
| 워터마크 추가 전 원본 파일 | **서버 파일 대조 대상 제외** | 원본은 전송하지 않음. source_image_sha256은 분석 원본 추적용 기록이며 페이로드 내부 선언값과의 일관성만 확인 |

즉, **원본 파일 대조를 하지 않는다는 설명은 최종 워터마크 이미지의 해시 검증을 제외한다는 뜻이 아니다.** 최종 PNG는 반드시 서버가 바이트를 직접 해싱한다. 불일치하면 정상 접수·VERIFIED·COMPLETE 처리하지 않는다.

서버가 받지 않은 원본과 최종 PNG의 이미지 영역이 같은지까지 증명하는 기능은 별도다. 전자서명·서버 재렌더링을 제외하더라도 위의 최종 PNG 수신 검증과 번호 기반 파일 일치 조회는 이번에 구현해야 한다.

## 4. 기존 POST /api/v1/captures 확장

기존 user_id/capture_id/upload_id/person_id/device_id/captured_at/image_sha256/image_content_type/test_type 유지. 인증 계정과 검사 소유권을 확인한다. 신규 검사에서 image_content_type은 image/png, image_sha256은 최종 파일 기준이다.

| 추가 필드 | 타입 | 조건 |
|---|---|---|
| image_role | string | WATERMARKED_RESULT. 기존 클라이언트 생략 허용 |
| source_image_sha256 | string, 64 lower hex | 신규 필수, 페이로드 sourceImageSha256과 일치 |
| result_serial | string | DF-{설치 UUID 32hex}-{최소5자리 순번}, 신규 필수 |
| result_issuer_id | UUID string | 설치 발급자. 계정·리더 ID 아님 |
| result_sequence | 양의 int64 | 설치별 순번. JS 정밀도 정책은 9절 참고 |
| payload_canonical | string | JSON 객체가 아닌 문자열 원문 |
| payload_hash | string, 64 lower hex | UTF-8 문자열 재해싱 후 비교 |

신규 역할이면 추가 결과 필드를 모두 요구하고 누락/불일치는 거절한다. 역할이 없는데 결과 필드만 일부 보내는 모호한 요청도 명시적 오류로 처리한다. 기존 요청은 기존 계약 유지.

### 요청 예시 — 가상 데이터

source/최종 파일 해시는 형식 설명용 반복 값이다. 실제 파일 해시로 교체해야 한다. payload_hash는 아래 문자열에서 실제 계산한 값이다. person_id:null은 예시 의미상 대상자 없음이며 현재 앱 serializer는 null 필드를 생략한다.

```http
POST /api/v1/captures
Authorization: Bearer <access_token>
Content-Type: application/json
```

```json
{
  "capture_id": "11111111-2222-4333-8444-555555555555",
  "upload_id": "66666666-7777-4888-8999-000000000000",
  "user_id": "tester@example.com",
  "person_id": null,
  "device_id": "DFREE-READER-001",
  "captured_at": "2026-10-28T04:49:16.939Z",
  "image_sha256": "2222222222222222222222222222222222222222222222222222222222222222",
  "image_content_type": "image/png",
  "test_type": "THC_FENTANYL",
  "result_serial": "DF-aaaaaaaabbbb4ccc8dddeeeeeeeeeeee-00001",
  "result_issuer_id": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
  "result_sequence": 1,
  "payload_canonical": "{\"schemaVersion\":1,\"rendererVersion\":1,\"appVersion\":\"1.0\",\"captureId\":\"11111111-2222-4333-8444-555555555555\",\"issuerId\":\"aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee\",\"resultSequence\":1,\"resultSerial\":\"DF-aaaaaaaabbbb4ccc8dddeeeeeeeeeeee-00001\",\"capturedAtUtc\":\"2026-10-28T04:49:16.939Z\",\"resultCreatedAtUtc\":\"2026-10-28T04:49:18.000Z\",\"displayTimeZone\":\"Asia/Seoul\",\"displayTimeText\":\"2026-10-28 13:49:16 +09:00\",\"sourceImageSha256\":\"1111111111111111111111111111111111111111111111111111111111111111\",\"localDeviceLabel\":\"D-FREE\",\"localTestType\":\"LFA\",\"channelName\":\"GRAY\",\"cPosition\":120,\"tPosition\":null,\"tDetected\":false,\"tWeak\":false,\"h1SplitValid\":false}",
  "payload_hash": "2f54b119a3d65ff5b1e4d6ae2c2b4cb1821e0d2df5f5f7fbc702cccae3ec881d",
  "image_role": "WATERMARKED_RESULT",
  "source_image_sha256": "1111111111111111111111111111111111111111111111111111111111111111"
}
```

### 응답 예시 — HTTP 200

```json
{"capture_id":"11111111-2222-4333-8444-555555555555","upload_id":"66666666-7777-4888-8999-000000000000","receipt_id":"example-meta-receipt","sync_status":"PENDING","review_required":false,"image_role":"WATERMARKED_RESULT","image_received":false,"integrity_status":"PENDING"}
```

payload_canonical은 현재 앱 ResultPayload의 필드 순서·null·기본값을 포함한 고정 문자열이다. 서버는 외부 JSON 문자열 이스케이프를 해제한 값을 UTF-8로 해싱하며 키 재정렬·공백 삽입·Unicode 정규화·재직렬화를 하지 않는다. RFC 8785/JCS 구현을 뜻하지 않는다.

```json
{
  "schemaVersion": 1,
  "rendererVersion": 1,
  "appVersion": "1.0",
  "captureId": "11111111-2222-4333-8444-555555555555",
  "issuerId": "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee",
  "resultSequence": 1,
  "resultSerial": "DF-aaaaaaaabbbb4ccc8dddeeeeeeeeeeee-00001",
  "capturedAtUtc": "2026-10-28T04:49:16.939Z",
  "resultCreatedAtUtc": "2026-10-28T04:49:18.000Z",
  "displayTimeZone": "Asia/Seoul",
  "displayTimeText": "2026-10-28 13:49:16 +09:00",
  "sourceImageSha256": "1111111111111111111111111111111111111111111111111111111111111111",
  "localDeviceLabel": "D-FREE",
  "localTestType": "LFA",
  "channelName": "GRAY",
  "cPosition": 120,
  "tPosition": null,
  "tDetected": false,
  "tWeak": false,
  "h1SplitValid": false
}
```

captureId/issuerId/resultSequence/resultSerial/촬영 시각과 외부 대응값을 확인한다. sourceImageSha256은 외부 source_image_sha256과 비교하며 **image_sha256과 비교하지 않는다.** localDeviceLabel/localTestType은 로컬 분석 컨텍스트로 외부 고정 device_id/test_type과 같다고 가정하지 않는다. schemaVersion/rendererVersion은 현재 1. 미지원 버전은 명시적 오류.

## 5. 기존 /image로 최종 PNG 업로드

```http
POST /api/v1/captures/11111111-2222-4333-8444-555555555555/image
Authorization: Bearer <access_token>
X-Upload-Id: 66666666-7777-4888-8999-000000000000
Content-Type: multipart/form-data; boundary=example-boundary

--example-boundary
Content-Disposition: form-data; name="file"; filename="11111111-2222-4333-8444-555555555555_result.png"
Content-Type: image/png

<최종 워터마크 PNG 바이트>
--example-boundary--
```

Worker는 소유권·묶음·역할·실제 PNG 형식·크기·전체 파일 SHA-256을 검증하고 기존 image_sha256과 대조한다. R2에 파일 하나를 저장하고 기존 image_key를 D1에 기록한다. 저장·DB 확정 모두 성공해야 수신 완료 반환. 파일명/Content-Type만 믿거나 재압축하지 않는다.

### 응답 예시 — HTTP 200, 분석 미접수

```json
{"capture_id":"11111111-2222-4333-8444-555555555555","upload_id":"66666666-7777-4888-8999-000000000000","receipt_id":"example-image-receipt","sync_status":"PENDING","review_required":false,"image_role":"WATERMARKED_RESULT","image_received":true,"integrity_status":"VERIFIED","image_key":"captures/11111111-2222-4333-8444-555555555555.png","image_sha256":"2222222222222222222222222222222222222222222222222222222222222222","result_serial":"DF-aaaaaaaabbbb4ccc8dddeeeeeeeeeeee-00001"}
```

image_key는 기존 명세 형식에 맞춘 예시이고 실제 운영 키는 미확인이다. 공개 URL/접근 권한이 아니다. 별도 result_image_key/result_image_received 응답은 요구하지 않는다.

## 6. 기존 /analysis 및 완료 조건

분석은 워터마크 추가 전 원본으로 수행했다. 기존 analysis image_width/image_height·ROI·C/T 좌표는 **분석 원본 기준**을 유지한다. Worker가 읽은 PNG 높이는 하단 밴드 때문에 더 클 수 있다. 현재 서버가 두 크기의 일치를 강제하는지는 미확인이다. 허용·검증 규칙을 합의하고 필요하면 최종 크기를 별도 서버 메타데이터로 기록한다. 워터마크를 포함한 파일을 재분석하지 않는다.

신규 묶음의 COMPLETE는 메타데이터·최종 PNG·분석 접수 및 파일/페이로드 검증 완료를 모두 요구한다. 원본 업로드 단계는 별도로 없다. 이미지 접수가 마지막이어도 같은 완료 조건을 적용한다. 기존 LEGACY 완료 조건은 유지.

```json
{"capture_id":"11111111-2222-4333-8444-555555555555","upload_id":"66666666-7777-4888-8999-000000000000","receipt_id":"example-complete-receipt","sync_status":"COMPLETE","review_required":false,"interpretation_status":"uninterpreted","result":null,"image_role":"WATERMARKED_RESULT","image_received":true,"integrity_status":"VERIFIED"}
```

VERIFIED는 이미지/페이로드 검증 상태이고 판독 상태가 아니다. 앱은 최종 /image 성공·필수 단계·전체 COMPLETE를 확인해야 SYNCED 처리하도록 후속 변경한다. 새 응답 필드 파서는 현재 미구현.

## 7. 고유번호 기반 파일 검증 조회·웹 표시 — 이번 개발 포함

**고유번호 기반 최종 파일 일치 조회 기능은 이번 개발의 필수 범위다.** 요청 경로는 `GET /api/v1/verify?serial={resultSerial}&sha256={최종파일SHA256}`로 제안하며, 경로·응답명은 협의할 수 있다. 기능 자체를 후속 선택 사항으로 미루는 의미는 아니다. 기존에 배포된 경로라고 가정하지 않는다. 조회자는 대조할 실제 최종 PNG에서 전체 SHA-256을 계산해 전달한다. Bearer/웹 세션 접근 정책과 소유권 확인은 서버 담당자가 확정한다.

```json
{"serial":"DF-aaaaaaaabbbb4ccc8dddeeeeeeeeeeee-00001","status":"VALID","capture_id":"11111111-2222-4333-8444-555555555555","verified_sha256":"2222222222222222222222222222222222222222222222222222222222222222"}
```

VALID=파일 검증 완료된 등록 번호와 제출한 최종 파일 해시 일치, MODIFIED=등록 기준과 불일치, UNKNOWN=미등록 또는 검증 미완료. MODIFIED를 고의 위조로 단정하지 않는다. 미인증 401, 타 계정 접근은 통일된 403/존재 숨김 정책으로 처리하고 번호 존재 여부를 노출하지 않는다.

웹 `/positive` 모바일 접수 상세는 기존 이미지 영역에 최종 PNG 전체를 표시한다. 신규 건은 ‘원본’ 대신 ‘워터마크 결과 이미지’라고 표시하고 과거 건은 역할에 맞게 유지한다. 번호·payload_hash·image_sha256·검증 상태를 제공하며 source_image_sha256은 ‘분석 원본 선언 해시, 서버 원본 파일 대조 안 됨’으로 구분한다. 신규 건에 원본/결과 두 이미지 선택 UI는 요구하지 않는다. 다운로드는 R2에 저장한 동일 바이트를 반환하고 썸네일과 검증 대상 파일을 구분한다. 기존 검토 후 Screening 등록 절차는 유지한다.

## 8. 재시도·오류·기존 접수 건

최종 PNG와 요청 payload를 확정한 뒤 첫 요청 전에 upload_id를 영속화한다. 같은 재시도는 같은 번호·파일·해시·ID를 쓴다. 동일 내용은 중복 객체/검사 생성 없이 성공 응답, 다른 내용은 409로 원본 기록 보존.

```json
{"error":{"code":"IMAGE_HASH_MISMATCH","message":"Uploaded image hash does not match the declared hash."}}
```

오류명은 제안이며 현행 인수서 우선: 401 인증 갱신, 403 권한, 404 CAPTURE_NOT_FOUND와 기능 미지원 구분, 409 번호/묶음 충돌, 413 크기 초과, 415 형식, 422 역할/페이로드/해시/버전 오류, 429·일시 5xx 재시도. 원 명세는 일부 형식 오류에 400을 사용하므로 400/422 및 코드명을 최종 합의한다. 기존 503 LOCAL_ONLY는 조치 필요로 유지. 202 review_required=true는 검토 접수이며 완료·무한 재전송으로 처리하지 않는다.

현재 앱의 404 처리 등은 신규 오류 코드 구분에 맞춰 수정이 필요하다. Retry-After 정책은 서버/앱 합의 대상이고 현재 앱이 이를 모두 적용한다고 주장하지 않는다.

이미 원본이 접수된 검사에 같은 upload_id로 최종 PNG를 덮어쓰지 않는다. 팀장 프롬프트의 새 수정 묶음 규칙 및 연결 후 upload 교체 미지원 경고를 유지한다. **이번 단일 이미지 시험은 신규 촬영 건으로 수행**한다. 과거 기록 교체는 별도 합의이며 /result-metadata를 신규 필수 API로 요청하지 않는다.

기존 실제 시험 식별자: capture_id=`dcc1e6c8-69fd-40fa-8d03-eed1f727a036`, 기존 upload_id=`a96a590f-faba-4b93-b5a3-849f8366842f`. 이 건의 성공은 원본·분석 계약 기준이고 새 설계의 최종 이미지 전송 성공이 아니다.

## 9. Cloudflare 저장 설계 — 제안, 실행 SQL 아님

```text
앱 → HTTPS Worker → D1: 기존 검사/묶음 + 결과 식별·해시 메타데이터
                 → R2: 신규 검사당 최종 워터마크 PNG 한 객체
웹 → 인증된 조회 → 동일 D1 레코드/R2 파일
```

Worker는 바인딩을 통해 저장소에 접근하며 앱은 Cloudflare 키를 보유하지 않는다. 원 명세의 DB/BUCKET·버킷 이름은 예시다. 운영값은 미확인. [Cloudflare 바인딩](https://developers.cloudflare.com/workers/runtime-apis/bindings/)

### D1 최소 확장 방향

| 논리 필드 | 제안 | 비고 |
|---|---|---|
| image_key/image_sha256/image_size_bytes | 기존 필드 재사용 우선 | 최종 PNG 기준. 실제 운영 컬럼은 스키마 확인 |
| image_role | TEXT | 기존 행 ORIGINAL, 신규 WATERMARKED_RESULT |
| source_image_sha256 | TEXT nullable | 서버 원본 바이트 검증 불가한 선언값 |
| result_serial/result_issuer_id | TEXT nullable | 번호 및 issuer+sequence 유일성 제약 |
| result_sequence | 정밀도 정책에 따른 TEXT/INTEGER | 앱 Long 전체 범위 확인 필요 |
| payload_canonical/payload_hash | TEXT nullable | 문자열 원문 및 전체 해시 |
| integrity_status/verified_at | TEXT nullable | 검증 완료 기록; 기존 상태 컬럼이 있으면 재사용 검토 |

별도 이미지 테이블·결과용 R2 키 컬럼 신설은 요구하지 않는다. 다만 현행 서버가 upload/receipt 이력을 별도로 관리하면 그 구조에서 묶음별 변경 불변성을 보존해야 한다. captures 한 행 덮어쓰기만으로 이력을 잃는 설계를 요구하지 않는다.

D1 INTEGER는 signed 64-bit지만 Workers 바인딩에서 JS Number 정밀도 제한/BigInt 미지원이 있으므로 Long을 무손실로 저장하는 계약이 필요하다. 손실 없는 JSON 읽기+정규화 십진 TEXT 저장 또는 문자열 전송 계약 변경을 합의한다. payload_canonical 원문은 수정하지 않는다. [D1 타입 변환](https://developers.cloudflare.com/d1/worker-api/)

### R2·D1 중단 복구

R2 저장과 D1 갱신을 하나의 원자적 트랜잭션으로 가정하지 않는다. D1 batch의 트랜잭션 보장은 D1 SQL 범위다. [D1 batch](https://developers.cloudflare.com/d1/worker-api/d1-database/)

제안 순서: 권한/묶음 확인 → D1 메타데이터 예약 → 최종 파일 해시 검증 → R2 저장 → 동일 예약/해시인지 조건부 D1 확정 → COMPLETE 조건 판단. R2 ETag를 SHA-256으로 대신 쓰지 않는다. R2 checksum 옵션을 사용하면 해당 API 계약을 따른다. [R2 Workers API](https://developers.cloudflare.com/r2/api/workers/workers-api-reference/)

- R2 실패: D1 VERIFIED/COMPLETE 금지, 같은 묶음 재시도.
- R2 성공/D1 실패: 해당 객체·예약을 확인해 재시도에서 확정 재개. 중복 최종 객체 생성 금지.
- D1 확정/응답 유실: 같은 요청에 저장된 성공 상태 재응답.
- 동시 다른 내용: 번호 유일 제약·조건부 갱신·R2 쓰기 조건으로 덮어쓰기 방지. 0행 갱신을 성공으로 오인하지 않음.
- R2 파일 소실: 정상 다운로드/검증 기준으로 표시하지 않음. 정합성 복구 정책 담당자 확인.

정상 완료 후 확정 이미지 하나를 보장하되 중간 임시 객체는 있을 수 있다. 정리 대상·보관 기간은 서버 담당자 확정, 실패한 검사 데이터 자동 삭제 요구는 아님. 원 명세의 10MB는 제안치이며 현행 한도·최종 PNG 제한은 별도 확인한다. 공개 버킷 전환 없이 권한을 확인한 조회/다운로드 방식 유지.

## 10. 인수 기준과 필요한 자료

1. 신규 실제 촬영 건으로 최종 PNG 단일 /image 전송 및 원본 기준 분석 접수.
2. 최종화 후 앱 경로·MIME·해시 일치, 갤러리·R2 다운로드 SHA-256 일치.
3. D1 번호·페이로드·최종 해시·기존 image_key가 같은 capture/upload에 연결, R2 최종 객체 하나.
4. Worker가 최종 PNG를 직접 해싱해 선언값과 일치할 때만 VERIFIED를 기록하고, 불일치 파일은 거절하여 COMPLETE가 되지 않는지 확인. source_image_sha256은 원본 파일 대조 결과로 표시하지 않음.
5. 파일 변조·페이로드 불일치·번호 충돌·동시/응답 유실 재시도·R2/D1 중단 테스트.
6. Chrome 최종 PNG·전체 번호·해시·검증 상태 표시, 기존 기록·검토 절차 보존.
7. 같은 요청의 중복 생성 없음, 타 계정 접근 차단, 202/409 자동 우회 없음.
8. 고유번호 조회에서 동일 최종 PNG는 VALID, 다른 해시의 파일은 MODIFIED, 미등록/검증 미완료 번호는 UNKNOWN인지 확인. 메타데이터만 등록한 번호가 VALID로 응답하지 않아야 함.

서버 담당자에게 현행 APP_WORKER_HANDOFF.md, D1 스키마/migration, /image의 최종 PNG 수용 및 분석 크기 검증 규칙, 추가 필드/응답 명세, 환경·파일 한도·활성화 버전·배포 일정 공유를 요청한다. 기존 API를 재사용한다고 서버 변경 없이 바로 업로드 가능한 것으로 간주하지 않는다.

앱은 이후 경로/해시 전환·원본 작업 파일 정리·Room migration·화면·업로드 DTO/응답 처리를 수정한다. 현재 코드는 미변경이며 서버 지원 확인 전 최종 PNG 자동 업로드를 활성화하지 않는다.
