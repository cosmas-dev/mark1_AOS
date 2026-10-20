# APP ↔ Worker 호환성 대조표

기준: `APP_AGENT_IMPLEMENTATION_PROMPT.md`(팀장 전달) + 우리가 전달한 `COSMAS_Worker_구현명세.md`.
**`APP_WORKER_HANDOFF.md`(인수서)는 받지 못한 상태**에서 작성했다. 프롬프트에 명시된 것은 프롬프트를, 언급이 없는 것은 우리 명세를 유지했고,
인수서 §5 에서 확정되는 세부 필드·응답은 "느슨하게 받는" 방식으로 구현했다. 인수서를 받으면 아래 "확인 필요"만 대조한다.

## 1. 구현 전 대조 (프롬프트 §2 표)

| 항목 | 이전 App 구현 | Worker 계약(프롬프트) | 변경한 파일 | 차단 사항 |
|---|---|---|---|---|
| 인증/토큰 | 로그인 후 액세스 토큰 저장·재사용, 리프레시 실패는 어떤 오류든 토큰 삭제 후 재로그인 | `/auth/login`·`/auth/refresh`·`/auth/logout`, opaque 토큰, 동시 401 은 refresh 1회, 429/5xx/네트워크로 세션 삭제 금지 | `data/sync/ServerAuthSession.kt`(신규), `data/auth/ServerCredentialStore.kt`(`TokenStore` 분리), `data/remote/Mark1Api.kt`, `ui/Mark1ViewModel.kt`·`MenuScreen.kt`(로그아웃) | 로그아웃 요청 본문 규격 미상(Bearer 만 보냄) |
| person/capture/upload 식별자 | `captureId`·`personId` UUID(앱 생성, 재시도에도 불변). upload 식별자 없음 | `upload_id` UUID 를 첫 요청 전 영속화, ③ 본문 `upload_id`, ④⑤ `X-Upload-Id` | `data/local/Entities.kt`(`uploadId`), `Mark1Database.kt`(v3→v4), `data/sync/CaptureUploader.kt`, `Mark1Api.kt` | `upload_id` JSON 필드명은 프롬프트 표기 그대로 사용(인수서로 확인) |
| 메타데이터 직렬화 | 기본값과 같은 필드를 생략(`encodeDefaults=false`) | 생략/null/false/0 구분 보존, 자동 기본값 변환 금지 | `Mark1Api.kt`(`encodeDefaults=true`, null 은 보내지 않음) | ③ 본문 `user_id`·로그인 `user_id` 가 서버에서 허용되는지 확인 필요 |
| 이미지 multipart/MIME/hash | 파트 `file`, 확장자로 MIME, 원본 파일 그대로 | 인수서대로, 원본 리사이즈·재압축 금지 | `CaptureUploader.kt`(원본 파일을 그대로 `RequestBody` 로 전송) | 크기 상한·허용 MIME 규칙 미상 → 413/415 를 사용자 조치로 처리 |
| 분석 원문/nullable 응답 | 응답 `analysis_id`·`result` 를 필수로 파싱 | flat JSON, `result:null`, `interpretation_status:"uninterpreted"` 정상, `t_detected` 로 양/음성 계산 금지 | `Mark1Api.kt`(모든 응답 `Response<ResponseBody>`), `data/sync/ServerHttp.kt`(느슨한 파싱) | 응답 필드 의존 제거(필수 응답 필드 없음) |
| 전송 큐/재시작/충돌 | 작업마다 대상자부터 전부 재전송, UPLOADING 에서 종료되면 영구 정체 | 단계별 성공 저장, 응답 유실 시 같은 단계 재전송, 409 는 원본 보존·ID 우회 금지, 202 는 검토 접수 | `CaptureUploader.kt`, `SyncWorker.kt`, `Daos.kt`(UPLOADING 도 재개 대상), `Entities.kt` | 대상자 수정·정정 정책 미정 |
| 상태 UI/오류/로그 | UI 에 전송 상태 없음 | 대기/전송/일시 오류/사용자 조치/검토 접수/전송 완료 구분, 서버 COMPLETE ≠ 웹 등록 | `ui/screens/DiagnosisReportScreen.kt`(상태 줄 + "다시 시도"), `ExamRepository.kt`, `strings.xml` | 로그는 상태 코드·종류만 출력(요청 본문·토큰·개인정보 없음) |

## 2. 원 명세와 달라진 부분 (프롬프트가 우선)

| 구분 | 원 명세 | 현재(프롬프트 기준 구현) |
|---|---|---|
| 재시도 멱등성 | `capture_id` UPSERT, 같은 건은 덮어쓰기 | `upload_id` 기반. 같은 upload 에 다른 내용이면 409 → 원본 보존 |
| 응답 | `{person_id}` / `{capture_id,sync_status}` / `{analysis_id,result}` 필수 | 응답 필드를 필수로 가정하지 않음. 모르는 필드·빈 본문·JSON 아님 허용 |
| 양/음성 | 서버가 `t_detected` 로 판정, 앱이 `result` 를 보내자는 제안 | **폐기.** 앱은 보내지 않고 서버 값은 `null` 이 정상 |
| 오류 처리 | 모든 비-2xx 재시도 | 400/403/404/413/415 영구, 409 충돌, 429/5xx/네트워크 일시, 401 갱신 1회 |
| 토큰 갱신 실패 | 모든 실패에서 토큰 삭제 후 로그인 | 400/401/403 만 삭제 후 로그인, 429/5xx/네트워크는 세션 유지 |
| 상태 | `COMPLETE` = 이미지·분석 저장 | 한 묶음 전송 완료(웹 등록 아님). 앱은 `SYNCED` 로만 기록하고 "판독/등록 완료"로 표시하지 않음 |

## 3. 우리 명세를 그대로 유지한 부분 (프롬프트에 언급 없음)

- 엔드포인트 경로 `/api/v1/persons`, `/captures`, `/captures/{id}/image`, `/captures/{id}/analysis`, 필드 이름(snake_case).
- 로그인 필드 `user_id`·`password`, ③ 본문 `user_id`(검사자). → **첫 서버 시험에서 가장 먼저 확인할 두 가지.**
- 파일 파트 이름 `file`, 원본 바이트 그대로, `Authorization: Bearer`.

## 4. 인수서 확인이 필요한 항목

1. 로그인 요청 필드명(`user_id`?)과 ③ 본문 `user_id` 허용 여부.
2. `upload_id` JSON 필드명, `X-Upload-Id` 헤더 철자.
3. 오류 envelope 모양(앱은 `error.message` / `message` / `error` 를 시도하고 없으면 코드만 기록).
4. `202` 본문 필드(앱은 `review_required: true` 만 사용).
5. 로그아웃 요청 본문(앱은 Bearer 만 전송).
6. 이미지 크기 상한·허용 MIME, 429 의 `Retry-After` 사용 여부(앱은 백오프만 사용).

## 5. 미구현 서버 기능에 대한 의존

앱은 다음 서버 기능이 **있다고 가정하지 않는다.** person 개정(수정) 선택, 연결 후 upload 교체, Bearer 상태 조회(`/auth/me` 호출 제거), 선택 단계 누락의 서버 보정.
사용자가 검사 후 대상자를 바꾸는 경우(`updatePersonLink`)는 이미 접수된 묶음에는 반영되지 않는다(정책 확정 필요: `APP_TO_WORKER_QUESTIONS.md`).

## 6. 한계 (의도적으로 하지 않은 것)

- 실패한 원본의 자동 삭제 없음. 재시도 횟수·큐 보관 기한은 하드코딩하지 않고 WorkManager 지수 백오프(30초~)만 사용.
- 소유자 미기록(`ownerUserId = null`)인 이전 버전 검사는 현재 로그인 계정이 전송한다(계정 전환 시 타 계정 소유자 기록이 있는 건은 보류).
- 재시도 payload 는 저장소 값에서 다시 만들어 보낸다(대상자 정보가 중간에 바뀌면 달라질 수 있음). 필요하면 payload 스냅샷 저장을 추가한다.

## 7. 실제 서버 확인 결과 (2026-10-13, 인증 없는 요청만)

`https://d-free.cosmasbio.co` 에 가짜 계정·빈 본문으로만 요청해 확인했다(실제 계정·검사 데이터는 보내지 않음).

| 확인 | 결과 |
|---|---|
| 엔드포인트 존재 | `/api/v1/auth/login`(POST 전용, GET → 405), `/auth/refresh`, `/auth/logout`, `/persons`, `/captures`, `/captures/{id}/image`, `/captures/{id}/analysis` 모두 존재. 토큰 없이는 401 `UNAUTHENTICATED` |
| 로그인 필드 | **`user_id` 확인.** `{}` 또는 `username` 필드 → 400 `Invalid user_id.`, `user_id` 만 보내면 → 400(비밀번호 요구), 가짜 계정 → 401 `INVALID_CREDENTIALS` |
| 오류 envelope | `{"ok":false,"error":{"code":"…","message":"…"}}` → 앱의 `error.message` 파싱과 일치 |
| 리프레시 | 가짜 토큰 → 401 `Invalid refresh token.` (앱 정책대로 영구 거부로 처리됨) |
| **미확인** | 실제 로그인 성공 응답(토큰 필드), ③ 본문의 `upload_id`·`user_id` 수용, 이미지·분석 단계, 202/409 응답 — 시험 계정이 있어야 확인 가능 |

## 8. 실제 서버 공동 시험 결과 (2026-10-13, 로그인 후 한 묶음 전송)

`LiveWorkerSmokeTest`(환경변수 `LIVE_SMOKE=1` 일 때만 실행)로 `https://d-free.cosmasbio.co` 에 **합성 데이터 한 묶음**을 보냈다.
계정은 local.properties 의 시험 계정(대시보드 어드민 계정)을 사용했고, 대상자 이름은 `SYNTHETIC-TEST 앱 연동 시험`, 기기 ID 는 `SYNTHETIC-TEST` 이다.

| 단계 | 요청 | 응답 |
|---|---|---|
| ① 로그인 | `POST /auth/login {user_id,password}` | 200, 필드 `access_token, refresh_token, expires_in(3600)` |
| ② 대상자 | `POST /persons` | 200 `{person_id, review_required:false}` |
| ③ 메타 | `POST /captures {upload_id, user_id, ...}` | 200 `{capture_id, upload_id, receipt_id, sync_status:"PENDING", review_required:false}` — **`upload_id`·`user_id` 수용, 보낸 `upload_id` 가 그대로 돌아옴** |
| ④ 이미지 | `POST /captures/{id}/image` (`X-Upload-Id`, 유효한 PNG 7,858B) | 200 `{capture_id, upload_id, receipt_id, sync_status:"PENDING", review_required:false}` |
| ⑤ 분석 | `POST /captures/{id}/analysis` (`X-Upload-Id`) | 200 `{capture_id, upload_id, receipt_id, analysis_id, result:null, interpretation_status:"uninterpreted", sync_status:"COMPLETE", review_required:false}` |
| 로그아웃 | `POST /auth/logout` (Bearer, 본문 없음) | 200 `{"ok":true}` |

앱 쪽 최종 상태: `SYNCED`, 4단계 모두 접수, 서버 상태 `COMPLETE`.

- 가정이 맞았던 것: 로그인 `user_id`, ③ 본문 `user_id`, `upload_id`/`X-Upload-Id`, 로그아웃은 Bearer 만으로 가능, `result:null`/`uninterpreted` 정상.
- 서버가 추가로 주는 `receipt_id`(묶음 단계별 영수증)와 `review_required` 는 앱이 현재 `review_required` 만 사용한다. `receipt_id` 는 아직 저장하지 않는다.
- **미확인**: 같은 묶음 재전송(멱등), 409 충돌·202 검토 접수 응답 모양, 리프레시 성공 경로, 일반 검사자(비어드민) 계정의 권한. 시험 데이터가 대시보드에 남는 시험이라 별도 협의 후 진행한다.

## 9. 접속 주소·접속 제한 (서버 안내 반영)

서버 안내: API 주소 `https://d-free.cosmasbio.co/api/v1`, 로컬 개발은 `localhost`/`127.0.0.1` 만, 원격은 승인된 `d-free.cosmasbio.co` 만 허용, 승인되지 않은 IP·도메인은 `503 LOCAL_ONLY`, 로컬/원격 인증·데이터는 분리.

| 항목 | 앱 구현 |
|---|---|
| API 주소 | `SYNC_BASE_URL`(도메인까지만, `local.properties`) + 앱이 `api/v1/...` 을 붙여 `https://d-free.cosmasbio.co/api/v1/...` 로 호출. 비어 있으면 승인된 원격 주소 |
| 허용 주소 | `SyncConfig.isApprovedServerUrl`: 원격은 https 의 `d-free.cosmasbio.co`, 로컬은 `localhost`/`127.0.0.1` 만. 그 외(IP·다른 도메인)는 무시하고 승인된 원격 주소로 되돌림(경고 로그). 이전의 옛 시연 서버(EC2) 기본값은 제거 |
| `503 LOCAL_ONLY` | 일시 장애가 아니라 **주소 설정 오류**로 분류(`ACTION_REQUIRED`) → 자동 재시도하지 않고 "조치 필요"로 표시. `error.code` 를 읽어 구분(일반 503 은 계속 일시 오류) |
| 로컬 개발 | 휴대전화에서 `localhost` 는 PC 가 아니므로 `adb reverse` 등 별도 연결이 필요. 로컬 서버와 원격 서버는 계정·데이터가 분리되므로 주소를 바꾸면 해당 환경 계정으로 다시 로그인 |
| 테스트 | `SyncConfigTest`(허용/비허용 주소), `CaptureUploaderTest`(LOCAL_ONLY 503) |

참고: 이 보고서 §8 의 실서버 시험은 서버가 "실제 모바일 앱 연동 테스트는 아직 완료되지 않음"이라고 안내한 시점에 수행한 **첫 실기기 정상 통신 확인**이다.
- `AndroidManifest.xml` 의 `usesCleartextTraffic="true"` 는 로컬 HTTP 개발용 설정이다. 원격은 https 만 허용 목록을 통과하며, 운영 배포 전에는 제거한다.

## 10. "전송 완료"와 "검사 판정(판독) 완료" 구분

프롬프트: 서버의 `COMPLETE` 는 한 묶음의 전송 완료일 뿐 웹 검사 등록·판독 완료·확증 완료가 아니다. 서버 상태와 App 로컬 작업 상태는 별도 필드로 둔다.

| 구분 | 앱 필드 | 값의 의미 |
|---|---|---|
| 앱 로컬 작업 상태 | `syncStatus` | 대기 / 전송 중 / 일시 오류 / 조치 필요 / 검토 접수 / 충돌 / 전송 완료 |
| 서버 전송 상태 | `serverStatus` | 서버가 준 `sync_status` 그대로(`PENDING`/`COMPLETE`) |
| 서버 판독 상태 | `interpretationStatus` | 서버가 준 `interpretation_status` 그대로(예: `uninterpreted`) |
| 접수 영수증 | `receiptId` | 서버 담당자가 묶음을 추적하는 ID |

- 카드 표시: `전송 완료 · 판독 대기`(`uninterpreted`), 서버가 다른 판독 상태를 주면 `전송 완료 · 판정 완료`, 서버가 알려준 적 없으면 `전송 완료`.
- 앱은 `t_detected` 등으로 양성/음성·판정을 만들지 않는다.
- 이 변경 이전(v4 이하)에 올린 건은 판독 상태를 저장하지 않았으므로 `전송 완료`로만 표시된다.
