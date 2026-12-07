# D-FREE Android·iOS 시스템 상세 설계서

작성일: 2026-12-03  
문서 버전: 1.0  
대상: COSMAS D-FREE / MARK1 앱, 리더기, Worker API, 웹 대시보드  
관련 문서: `D-FREE_Android_iOS_소프트웨어_아키텍처.md`

## 1. 목적·범위·근거 수준

이 문서는 기존 소프트웨어 아키텍처 문서를 보완하는 **개발 상세 설계서**이다. 물리 데이터 모델, ERD, 서버 구성, 클래스와 모듈 책임, API 계약, 상태 전이, 트랜잭션 및 장애 복구를 정의한다. 기능 공통 기준은 Android 코드이며, iOS는 실제 구현과 Android에 맞출 목표를 함께 기술한다.

| 표시 | 의미 | 검증 범위 |
| --- | --- | --- |
| **현재 구현** | 로컬 Android/iOS 소스에 존재 | 코드·설정·DDL 정적 검토 |
| **인계서 기준** | 전달받은 Worker 인계서에 기재 | 2026-11-11 문서 내용; 현재 운영 배포 재검증 아님 |
| **목표/제안** | 플랫폼 동등성 또는 누락된 서버 세부 설계를 위한 제안 | 구현 완료나 배포된 API를 의미하지 않음 |

Android는 Room schema **v9**, iOS는 SQLite schema **v3**를 기준으로 한다. Worker의 현행 소스와 전체 migration SQL은 이번 로컬 검토 범위에서 확보하지 못했다. 따라서 **모바일 ERD·컬럼은 실제 물리 구조**, **서버 ERD는 인계서에서 확인한 엔터티를 바탕으로 한 논리 설계**이다. 서버 컬럼·인덱스 제안을 실제 운영 DDL로 사용해서는 안 된다.

서버 근거는 「프로젝트 위치표」 v1.3.0 및 「App ↔ Worker 연동 인계서」 v2.1.0이다. 인계서도 운영 계약과 로컬 구현된 후속 계약을 구분한다. 이전 FastAPI/PostgreSQL/MinIO 로컬 프로젝트는 현재 Cloudflare 서버 구성 근거에서 제외했다. 앱 코드를 변경하거나 실기기·운영 서버를 호출하지 않고 작성했다.

## 2. 배포 구조와 서버 구성

### 2.1 논리 배포도

아래 서버 구성은 **인계서 기준**이다. 실제 Cloudflare 계정·리소스 ID·배포 버전·리전·복제 설정은 확인하지 않았다.

```mermaid
flowchart LR
    Reader["COSMAS 리더기
192.168.0.1:9191"]
    subgraph Mobile["Android / iOS"]
        Device["Wi-Fi / TCP 클라이언트"]
        Analyze["기기 내 분석"]
        Store[("SQLite + 로컬 이미지")]
        Upload["영속 상태 기반 업로더"]
        Device --> Analyze --> Store --> Upload
    end
    Reader <-->|"촬영 명령 / 이미지 바이트"| Device
    Browser["PC 웹 대시보드"]
    subgraph Cloudflare["인계서의 서버 배포 경계"]
        Web["Workers / Vinext SSR
Static Assets"]
        API["Worker /api/v1"]
        D1[("DB: D1")]
        R2[("FILES: R2")]
        Tiles["MAP_TILES"]
        Outbox["D1 file job outbox"]
        Queue["FILE_JOBS Queue"]
        Consumer["원본 후속 검증 처리"]
        Web --> API
        API --> D1
        API --> R2
        Web --> Tiles
        API --> Outbox --> Queue --> Consumer
        Consumer --> D1
        Consumer --> R2
    end
    Upload -->|"HTTPS / Bearer"| API
    Browser -->|"웹 세션 / CSRF"| Web
```

| 구성 | 역할 | 운영상 경계 |
| --- | --- | --- |
| 공개 API | `https://d-free.cosmasbio.co/api/v1` | 앱은 승인된 HTTPS 주소로만 접근 |
| 웹 | `/positive` 수신함·Screening queue·이미지 보기 | 앱 토큰과 웹 세션은 별도 인증 |
| Worker | 인증·소유권·요청 검증·접수·등록 | D1/R2 자격정보는 Worker 내부에만 유지 |
| `DB` | D1: 계정·세션·접수·개정·감사·검사 기록 | 논리 데이터·참조와 상태 관리 |
| `FILES` | R2: 원본 및 결과 이미지 객체 | 바이너리를 D1 BLOB으로 저장하는 구조로 기술하지 않음 |
| `MAP_TILES` | 지도 자산 binding | 실제 backing 저장소 타입은 추가 확인 대상 |
| `FILE_JOBS` | 등록 뒤 원본 후속 검증용 Queue | 모바일 초기 수신의 성공 조건이 아님 |

모바일 최초 수신은 D1/R2 직접 처리다. **웹 검사 등록 후** outbox와 Queue가 사용된다. 현재 문서 근거로 AWS EC2, PostgreSQL, 별도 GPU 추론 서버가 필수 구성이라고 단정할 수 없다. 앱의 LFA 분석은 로컬 실행이다.

### 2.2 서버 디렉터리와 모듈 책임 — 인계서 기준

서버 프로젝트 기준 루트는 `apps/california/`이다.

| 경로 | 책임 |
| --- | --- |
| `app/`, `components/` | 웹 업무 화면, 수신함, 검토·등록 UI |
| `lib/` | 데이터 계약, 선택·집계·표시 로직 |
| `worker/index.ts` | API 진입·환경·오류 처리 |
| `worker/auth.ts` | 인증·권한 처리 |
| `worker/mobile.ts` | 모바일 대상자·검사·이미지·분석 수신 |
| `worker/mobile-watermark.ts` | dual-image 및 payload 무결성 검증 |
| `worker/mobile-workflows.ts` | 상태 조회·취소·해결·정정 후속 계약 |
| `worker/intelligence.ts` | import 준비·웹 검사 등록·후속 작업 연결 |
| `components/mobile-receipts-inbox.tsx` | Mobile receipt inbox |
| `components/intelligence-workspace.tsx` | 검토 및 Screening workspace |
| `migrations/0011_mobile_ingestion.sql` | 모바일 수신 관련 스키마 근거 |
| `migrations/0039_mobile_workflows.sql` | 후속 workflow 관련 스키마 근거 |
| `scripts/`, `tests/` | 실행·운영 보조·검증 |

위 표는 인계서의 파일·책임 대응이며 현행 함수 시그니처를 확인한 결과는 아니다. 연구용 `services/poct/`는 모바일 분석 경로와 별도로 관리한다.

### 2.3 개발·운영 환경

인계서의 통합 로컬 실행기는 `scripts/dev-integrated.mjs`이며 D1/R2 로컬 상태는 `.local/integrated-local/state/v3/d1/`, `.../r2/`이다. `.wrangler/` 상태와 별개다. 로컬·운영 인증과 데이터는 분리한다. `localhost`는 휴대전화에서 개발 PC를 의미하지 않으므로 실제 기기 연결은 승인된 별도 설정이 필요하다.

**목표:** 환경별 API origin·web URL·binding·migration version을 한 배포 설정에서 관리한다. DB migration 적용 → 호환 Worker 배포 → capabilities 확인 → 모바일 교차 검증 순서로 계약을 전환한다. 운영 이전에 staging의 동일 계약으로 확인하며, 배포 실패 시 이전 Worker가 새 스키마를 읽을 수 있는지 검증한다. 실제 배포 파이프라인·백업·복원 시간 목표는 서버 담당자가 확정한다.

## 3. 식별자·시간·위치 데이터 규칙

| 항목 | 의미와 불변 규칙 |
| --- | --- |
| `personId` / `person_id` | 모바일 대상자 UUID. 웹 `subjectId`와 자동으로 같지 않음 |
| `captureId` / `capture_id` | 한 검사 식별자. 재시도해도 유지 |
| `uploadId` / `upload_id` | 한 전송 묶음 식별자. 메타데이터 본문과 파일·분석의 `X-Upload-Id`가 일치 |
| `ownerUserId` / `user_id` | 서버 로그인 계정. 요청 본문 값만 신뢰하지 않고 서버 인증 주체와 대조 |
| `resultIssuerId` | 앱 설치 단위 UUID. 사용자 ID나 장치 제품번호와 구분 |
| `resultSequence` | 설치별 양수 Int64 순번. JSON에서는 **10진 문자열**로 전달 |
| `resultSerial` | `DF-{하이픈 제거 소문자 issuer UUID}-{최소 5자리 순번}` |
| `receiptId` | 서버가 반환한 접수 근거 ID. capture/upload와 구분 |
| `subjectId`, `import_id`, `record_id` | 웹 대상자·등록 준비·등록 검사 식별자. 모바일 ID로 임의 대체하지 않음 |

- Android 시각 저장은 epoch **밀리초 INTEGER**, iOS는 epoch **초 REAL**이다. API 경계에서는 timezone을 포함한 UTC 문자열로 변환한다. SQLite 값 자체를 플랫폼 간 복사하지 않는다.
- 원본·결과 파일 hash 및 payload hash는 서로 다른 바이트의 SHA-256이다. 결과 파일 자기 자신의 hash를 해당 파일 생성용 payload에 넣지 않는다.
- 지역명은 자유 텍스트 위치 표시값이다. `region_name`을 `county` 또는 국가 코드로 자동 간주하지 않는다.
- 위도는 -90..90, 경도는 -180..180의 유한 수로 검증한다. 미취득은 null/생략이며 임의의 `0,0`으로 대체하지 않는다. 현재 Android DB에는 범위 CHECK가 없고 모델에서 검증한다.
- 등록 위치는 등록 시점의 snapshot이다. 촬영 위치가 별도 필요하면 다른 필드와 취득 이벤트를 설계한다.

## 4. Android 물리 ERD와 DB 상세 — 현재 구현

DB 파일 `mark1.db`, Room version 9. 앱 업무 테이블은 5개이며 Room 내부 메타데이터 테이블은 아래 사전에서 제외한다. `TEXT` 상태값은 enum converter가 저장하며 DB CHECK로 제한되는 것은 아니다. Boolean은 SQLite INTEGER로 저장된다.

```mermaid
erDiagram
    persons o|--o{ captures : "personId / DELETE SET NULL"
    captures ||--o| analysis_results : "captureId UNIQUE / DELETE CASCADE"
    persons {
        TEXT personId PK
        TEXT name
        TEXT registration_regionName
        REAL registration_latitude
        REAL registration_longitude
    }
    captures {
        TEXT captureId PK
        TEXT personId FK
        TEXT ownerUserId
        TEXT uploadId
        TEXT uploadSnapshot
        TEXT resultSerial UK
        TEXT resultIssuerId
        INTEGER resultSequence
        TEXT syncStatus
    }
    analysis_results {
        TEXT analysisId PK
        TEXT captureId FK,UK
        TEXT rawJson
    }
    accounts {
        TEXT accountId PK
        TEXT email UK
        TEXT passwordHash
    }
    serial_counter {
        TEXT issuerId PK
        INTEGER lastSequence
    }
```

`accounts`와 `serial_counter`에 대한 captures의 연결은 **물리 FK가 아니다**. `uploadId`에도 로컬 UNIQUE 제약은 없다. `resultIssuerId + resultSequence`에는 복합 UNIQUE가 있다. 결과 이미지·전송 snapshot은 별도 테이블이 아니라 captures 컬럼과 파일로 저장한다.

아래 컬럼·기본값·인덱스는 Room `9.json`에서 추출했다. PK 이외 UNIQUE/FK는 각 표 아래 기재한다.


### 4.1 `accounts`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `accountId` **PK** | TEXT | 불가 | — | 로컬 계정 식별자 |
| `email` | TEXT | 불가 | — | 이메일; accounts에서는 고유 값 |
| `displayName` | TEXT | 불가 | — | 로컬 계정 표시 이름 |
| `passwordHash` | TEXT | 불가 | — | 로컬 로그인 검증용 파생 해시 |
| `passwordSalt` | TEXT | 불가 | — | 비밀번호 해시의 계정별 salt |
| `passwordIterations` | INTEGER | 불가 | — | 비밀번호 해시 반복 횟수 |
| `createdAt` | INTEGER | 불가 | — | 생성 시각 |
| `lastLoginAt` | INTEGER | 허용 | — | 마지막 로컬 로그인 시각 |

**인덱스:** `index_accounts_email`: UNIQUE (email).

**외래키:** 없음.

### 4.2 `analysis_results`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `analysisId` **PK** | TEXT | 불가 | — | 로컬 분석 UUID |
| `captureId` | TEXT | 불가 | — | 검사 UUID |
| `testType` | TEXT | 불가 | — | 로컬 검사 유형 |
| `testInfo` | TEXT | 불가 | — | 검사 항목 설명 |
| `imageWidth` | INTEGER | 불가 | — | 분석 이미지 폭(px) |
| `imageHeight` | INTEGER | 불가 | — | 분석 이미지 높이(px) |
| `roiX` | INTEGER | 불가 | — | 관심영역 좌측 X(px) |
| `roiY` | INTEGER | 불가 | — | 관심영역 상단 Y(px) |
| `roiW` | INTEGER | 불가 | — | 관심영역 폭(px) |
| `roiH` | INTEGER | 불가 | — | 관심영역 높이(px) |
| `channelName` | TEXT | 불가 | — | 선택 분석 색상 채널 |
| `noiseSigma` | REAL | 불가 | — | 분석 잡음 추정값 |
| `cPosition` | INTEGER | 허용 | — | C 피크 위치; 미검출 가능 |
| `cSnr` | REAL | 허용 | — | C 신호 대 잡음비 |
| `tPosition` | INTEGER | 허용 | — | T 피크 위치; 미검출 가능 |
| `tSnr` | REAL | 허용 | — | T 신호 대 잡음비 |
| `tDetected` | INTEGER | 불가 | — | T 검출 여부 |
| `tWeak` | INTEGER | 불가 | — | 약한 T 신호 여부 |
| `h1SplitValid` | INTEGER | 불가 | — | 분리 조건 유효 여부 |
| `peakSeparationPx` | REAL | 불가 | — | 피크 간 거리(px) |
| `numPeaks` | INTEGER | 불가 | — | 검출 피크 수 |
| `rawJson` | TEXT | 불가 | — | 원시 분석 JSON 문자열 |
| `analyzedAt` | INTEGER | 불가 | — | 분석 시각 |

**인덱스:** `index_analysis_results_captureId`: UNIQUE (captureId).

**외래키:** `captureId` → `captures.captureId` / ON DELETE CASCADE / ON UPDATE NO ACTION.

### 4.3 `captures`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `captureId` **PK** | TEXT | 불가 | — | 검사 UUID |
| `personId` | TEXT | 허용 | — | 모바일 대상자 UUID; 웹 Subject ID와 별도 |
| `deviceId` | TEXT | 불가 | — | 로컬 장치 식별/표시 값 |
| `capturedAt` | INTEGER | 불가 | — | 촬영 시각 |
| `localImagePath` | TEXT | 불가 | — | 기기 내부 원본 파일 경로 |
| `remoteImageKey` | TEXT | 허용 | — | 서버 응답 원본 객체 키 |
| `imageSha256` | TEXT | 불가 | — | 전송 대상 원본 바이트 SHA-256 |
| `syncStatus` | TEXT | 불가 | — | 앱의 전송 상태 |
| `syncError` | TEXT | 허용 | — | 마지막 전송 오류 |
| `updatedAt` | INTEGER | 불가 | — | 로컬 상태 갱신 시각 |
| `ownerUserId` | TEXT | 허용 | — | 서버 로그인 계정 ID; 로컬 accounts FK 아님 |
| `uploadId` | TEXT | 허용 | — | 동일 전송 묶음의 UUID |
| `uploadSnapshot` | TEXT | 허용 | — | 고정 요청 JSON 원문 묶음 |
| `personSynced` | INTEGER | 불가 | `0` | 대상자 접수 단계 완료 여부 |
| `metaSynced` | INTEGER | 불가 | `0` | 검사 메타데이터 접수 단계 완료 여부 |
| `imageSynced` | INTEGER | 불가 | `0` | 원본 이미지 접수·검증 단계 완료 여부 |
| `analysisSynced` | INTEGER | 불가 | `0` | 분석 접수 단계 완료 여부 |
| `serverStatus` | TEXT | 허용 | — | 마지막 서버 sync_status |
| `lastHttpStatus` | INTEGER | 허용 | — | 마지막 HTTP 상태 코드 |
| `interpretationStatus` | TEXT | 허용 | — | 서버 판독 상태; 전송 상태와 구분 |
| `receiptId` | TEXT | 허용 | — | 서버가 반환한 접수 영수증 ID |
| `resultStatus` | TEXT | 불가 | `'LEGACY'` | 워터마크 이미지 생성 상태 |
| `resultError` | TEXT | 허용 | — | 결과 생성/검증 오류 |
| `resultSerial` | TEXT | 허용 | — | 결과 이미지 고유 일련번호 |
| `resultIssuerId` | TEXT | 허용 | — | 앱 설치 단위 발급자 UUID |
| `resultSequence` | INTEGER | 허용 | — | 발급자별 순번(Int64) |
| `payloadCanonical` | TEXT | 허용 | — | 워터마크 근거 JSON 원문 |
| `payloadHash` | TEXT | 허용 | — | payloadCanonical UTF-8 바이트 SHA-256 |
| `resultImagePath` | TEXT | 허용 | — | 별도 워터마크 PNG 파일 경로 |
| `resultSha256` | TEXT | 허용 | — | 워터마크 PNG 바이트 SHA-256 |
| `resultImageSynced` | INTEGER | 불가 | `0` | 워터마크 이미지 접수·검증 완료 여부 |
| `remoteResultImageKey` | TEXT | 허용 | — | 서버 결과 이미지 객체 키 |
| `sourceImageSha256` | TEXT | 허용 | — | 워터마크 생성에 사용한 원본 해시 |
| `imageRole` | TEXT | 불가 | `'ORIGINAL'` | 이미지 역할 문자열 |
| `sourceCleanupPath` | TEXT | 허용 | — | 과거 정리 호환 필드; 현재 원본 자동 삭제 근거 아님 |

**인덱스:** `index_captures_resultIssuerId_resultSequence`: UNIQUE (resultIssuerId, resultSequence); `index_captures_resultSerial`: UNIQUE (resultSerial); `index_captures_capturedAt`: (capturedAt); `index_captures_syncStatus`: (syncStatus); `index_captures_personId`: (personId).

**외래키:** `personId` → `persons.personId` / ON DELETE SET NULL / ON UPDATE NO ACTION.

### 4.4 `persons`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `personId` **PK** | TEXT | 불가 | — | 모바일 대상자 UUID; 웹 Subject ID와 별도 |
| `name` | TEXT | 불가 | — | 대상자 이름 |
| `dateOfBirth` | TEXT | 불가 | — | 생년월일 문자열 |
| `email` | TEXT | 불가 | — | 이메일; accounts에서는 고유 값 |
| `phoneNumber` | TEXT | 불가 | — | 연락처 |
| `organization` | TEXT | 불가 | — | 소속 |
| `createdAt` | INTEGER | 불가 | — | 생성 시각 |
| `registration_regionName` | TEXT | 허용 | — | 등록 당시 지역 표시명 |
| `registration_latitude` | REAL | 허용 | — | 등록 당시 위도 |
| `registration_longitude` | REAL | 허용 | — | 등록 당시 경도 |
| `registration_accuracyMeters` | REAL | 허용 | — | 위치 정확도(m) |
| `registration_capturedAt` | INTEGER | 허용 | — | 위치 취득 시각 |

**인덱스:** PK 외 별도 인덱스 없음.

**외래키:** 없음.

### 4.5 `serial_counter`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `issuerId` **PK** | TEXT | 불가 | — | 설치 단위 발급자 UUID |
| `lastSequence` | INTEGER | 불가 | — | 마지막 예약된 발급 순번 |

**인덱스:** PK 외 별도 인덱스 없음.

**외래키:** 없음.

## 5. iOS 물리 ERD와 데이터 사전 — 현재 구현

DB 파일 `mark1-store.sqlite`, schema version 3, Application Support 아래 저장한다. SQLite3 직접 접근, FULLMUTEX, WAL, synchronous=NORMAL, foreign_keys=ON 설정을 사용한다. `ExamStore`는 NSLock 및 메모리 배열을 함께 관리한다. 아래 구조는 `createSchema()`에 v2·v3 migration을 적용한 결과다.

```mermaid
erDiagram
    captures ||--o| analysis_results : "captureId PK-FK / DELETE CASCADE"
    persons {
        TEXT personId PK
        INTEGER seq
    }
    captures {
        TEXT captureId PK
        TEXT personId
        TEXT personName
        TEXT resultSerial UK
        TEXT syncStatus
        INTEGER seq
    }
    analysis_results {
        TEXT captureId PK,FK
        TEXT rawJSON
    }
    accounts {
        TEXT accountId PK
        TEXT email UK
    }
    app_settings {
        TEXT key PK
        TEXT value
    }
    recent_emails {
        TEXT email PK
        INTEGER seq
    }
    serial_counter {
        TEXT issuerId PK
        INTEGER lastSequence
    }
```

`captures.personId`는 현재 persons에 대한 FK가 없다. 대상자와 검사 연결은 애플리케이션 로직에 의존한다. Android와 달리 분석 테이블은 captureId 자체가 PK이며, 별도 analysisId가 없다. 아래 사전의 동일 이름 시각 컬럼도 Android와 단위가 다르다.


### 5.1 `accounts`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `accountId` **PK** | TEXT | 불가 | — | 로컬 계정 식별자 |
| `email` | TEXT | 불가 | — | 이메일; accounts에서는 고유 값 |
| `displayName` | TEXT | 불가 | — | 로컬 계정 표시 이름 |
| `passwordHash` | TEXT | 불가 | — | 로컬 로그인 검증용 파생 해시 |
| `passwordSalt` | TEXT | 불가 | — | 비밀번호 해시의 계정별 salt |
| `passwordIterations` | INTEGER | 불가 | — | 비밀번호 해시 반복 횟수 |
| `createdAt` | REAL | 불가 | — | 생성 시각 |
| `lastLoginAt` | REAL | 허용 | — | 마지막 로컬 로그인 시각 |
| `seq` | INTEGER | 불가 | — | 화면 목록 순서용 로컬 순번 |

**인덱스:** `sqlite_autoindex_accounts_2`: UNIQUE (email).

**외래키:** 없음.

### 5.2 `analysis_results`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `captureId` **PK** | TEXT | 불가 | — | 검사 UUID |
| `rawJSON` | TEXT | 불가 | — | 원시 분석 JSON 문자열 |
| `imagePath` | TEXT | 불가 | — | 분석 이미지 파일 경로 |
| `imageWidth` | INTEGER | 불가 | — | 분석 이미지 폭(px) |
| `imageHeight` | INTEGER | 불가 | — | 분석 이미지 높이(px) |
| `roiX` | INTEGER | 불가 | — | 관심영역 좌측 X(px) |
| `roiY` | INTEGER | 불가 | — | 관심영역 상단 Y(px) |
| `roiW` | INTEGER | 불가 | — | 관심영역 폭(px) |
| `roiH` | INTEGER | 불가 | — | 관심영역 높이(px) |
| `channelName` | TEXT | 불가 | — | 선택 분석 색상 채널 |
| `noiseSigma` | REAL | 불가 | — | 분석 잡음 추정값 |
| `cPosition` | INTEGER | 허용 | — | C 피크 위치; 미검출 가능 |
| `cSnr` | REAL | 허용 | — | C 신호 대 잡음비 |
| `tPosition` | INTEGER | 허용 | — | T 피크 위치; 미검출 가능 |
| `tSnr` | REAL | 허용 | — | T 신호 대 잡음비 |
| `tDetected` | INTEGER | 불가 | — | T 검출 여부 |
| `tWeak` | INTEGER | 불가 | — | 약한 T 신호 여부 |
| `h1SplitValid` | INTEGER | 불가 | — | 분리 조건 유효 여부 |
| `peakSeparationPx` | REAL | 불가 | — | 피크 간 거리(px) |
| `numPeaks` | INTEGER | 불가 | — | 검출 피크 수 |

**인덱스:** PK 외 별도 인덱스 없음.

**외래키:** `captureId` → `captures.captureId` / ON DELETE CASCADE / ON UPDATE NO ACTION.

### 5.3 `app_settings`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `key` **PK** | TEXT | 불가 | — | 설정 키 |
| `value` | TEXT | 불가 | — | 설정 값 |

**인덱스:** PK 외 별도 인덱스 없음.

**외래키:** 없음.

### 5.4 `captures`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `captureId` **PK** | TEXT | 불가 | — | 검사 UUID |
| `personId` | TEXT | 허용 | — | 모바일 대상자 UUID; 웹 Subject ID와 별도 |
| `personName` | TEXT | 불가 | — | 검사에 복사된 대상자 표시 이름 |
| `organization` | TEXT | 불가 | — | 소속 |
| `deviceId` | TEXT | 불가 | — | 로컬 장치 식별/표시 값 |
| `testType` | TEXT | 불가 | — | 로컬 검사 유형 |
| `testInfo` | TEXT | 불가 | — | 검사 항목 설명 |
| `capturedAt` | REAL | 불가 | — | 촬영 시각 |
| `localImagePath` | TEXT | 불가 | — | 기기 내부 원본 파일 경로 |
| `imageSha256` | TEXT | 불가 | — | 전송 대상 원본 바이트 SHA-256 |
| `syncStatus` | TEXT | 불가 | — | 앱의 전송 상태 |
| `syncError` | TEXT | 허용 | — | 마지막 전송 오류 |
| `ownerUserId` | TEXT | 허용 | — | 서버 로그인 계정 ID; 로컬 accounts FK 아님 |
| `uploadId` | TEXT | 허용 | — | 동일 전송 묶음의 UUID |
| `personSynced` | INTEGER | 불가 | — | 대상자 접수 단계 완료 여부 |
| `metaSynced` | INTEGER | 불가 | — | 검사 메타데이터 접수 단계 완료 여부 |
| `imageSynced` | INTEGER | 불가 | — | 원본 이미지 접수·검증 단계 완료 여부 |
| `analysisSynced` | INTEGER | 불가 | — | 분석 접수 단계 완료 여부 |
| `serverStatus` | TEXT | 허용 | — | 마지막 서버 sync_status |
| `lastHTTPStatus` | INTEGER | 허용 | — | 마지막 HTTP 상태 코드 |
| `interpretationStatus` | TEXT | 허용 | — | 서버 판독 상태; 전송 상태와 구분 |
| `receiptId` | TEXT | 허용 | — | 서버가 반환한 접수 영수증 ID |
| `seq` | INTEGER | 불가 | — | 화면 목록 순서용 로컬 순번 |
| `resultStatus` | TEXT | 불가 | `'legacy'` | 워터마크 이미지 생성 상태 |
| `resultError` | TEXT | 허용 | — | 결과 생성/검증 오류 |
| `resultSerial` | TEXT | 허용 | — | 결과 이미지 고유 일련번호 |
| `resultIssuerId` | TEXT | 허용 | — | 앱 설치 단위 발급자 UUID |
| `resultSequence` | INTEGER | 허용 | — | 발급자별 순번(Int64) |
| `payloadCanonical` | TEXT | 허용 | — | 워터마크 근거 JSON 원문 |
| `payloadHash` | TEXT | 허용 | — | payloadCanonical UTF-8 바이트 SHA-256 |
| `resultImagePath` | TEXT | 허용 | — | 별도 워터마크 PNG 파일 경로 |
| `resultSha256` | TEXT | 허용 | — | 워터마크 PNG 바이트 SHA-256 |
| `sourceImageSha256` | TEXT | 허용 | — | 워터마크 생성에 사용한 원본 해시 |
| `resultImageSynced` | INTEGER | 불가 | `0` | 워터마크 이미지 접수·검증 완료 여부 |

**인덱스:** `idx_captures_issuer_seq`: UNIQUE (resultIssuerId, resultSequence) / 부분 인덱스; `idx_captures_serial`: UNIQUE (resultSerial) / 부분 인덱스; `idx_captures_person`: (personId); `idx_captures_sync`: (syncStatus); `idx_captures_seq`: (seq).

**외래키:** 없음.

### 5.5 `persons`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `personId` **PK** | TEXT | 불가 | — | 모바일 대상자 UUID; 웹 Subject ID와 별도 |
| `name` | TEXT | 불가 | — | 대상자 이름 |
| `dateOfBirth` | TEXT | 불가 | — | 생년월일 문자열 |
| `email` | TEXT | 불가 | — | 이메일; accounts에서는 고유 값 |
| `phoneNumber` | TEXT | 불가 | — | 연락처 |
| `organization` | TEXT | 불가 | — | 소속 |
| `createdAt` | REAL | 허용 | — | 생성 시각 |
| `seq` | INTEGER | 불가 | — | 화면 목록 순서용 로컬 순번 |

**인덱스:** `idx_persons_seq`: (seq).

**외래키:** 없음.

### 5.6 `recent_emails`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `email` **PK** | TEXT | 불가 | — | 이메일; accounts에서는 고유 값 |
| `seq` | INTEGER | 불가 | — | 화면 목록 순서용 로컬 순번 |

**인덱스:** PK 외 별도 인덱스 없음.

**외래키:** 없음.

### 5.7 `serial_counter`

| 컬럼 | SQLite 타입 | NULL | DB 기본값 | 의미 |
| --- | --- | --- | --- | --- |
| `issuerId` **PK** | TEXT | 불가 | — | 설치 단위 발급자 UUID |
| `lastSequence` | INTEGER | 불가 | — | 마지막 예약된 발급 순번 |

**인덱스:** PK 외 별도 인덱스 없음.

**외래키:** 없음.

## 6. DB 제약·트랜잭션·마이그레이션 설계

### 6.1 Android 현재 저장 단위

| 작업 | 현재 처리 | 불변 조건 / 한계 |
| --- | --- | --- |
| 검사 저장 | `ExamRepository.saveExam()`의 Room transaction에서 대상자·검사·분석 저장 | 파일 저장과 SQLite는 하나의 원자적 transaction이 아님 |
| 대상자 재등록 | 기존 ID 또는 이름+생년월일 조회 후 연결 | 이름+생년월일의 DB UNIQUE 제약 없음; 동일 이름만으로 신원 확정 금지 |
| 기존 대상자 변경 | UPDATE 사용 | REPLACE는 삭제 후 삽입이라 captures.personId가 SET NULL될 수 있음 |
| 기존 검사 상태 변경 | UPDATE 사용 | REPLACE는 분석 CASCADE 삭제를 유발할 수 있음 |
| serial 예약 | counter 증가, serial·payload·upload ID를 transaction 안에서 예약 | UNIQUE와 조건부 UPDATE로 중복 발급/덮어쓰기 차단 |
| 결과 생성 완료 | 예약 상태와 serial을 대조하는 조건부 UPDATE | 영향 행 수 1인지 확인 |
| 단계 성공 | 단계 플래그·마지막 응답을 저장 | 서버 성공 뒤 앱 저장 전 종료는 같은 요청 재전송으로 복구 |
| 조치 필요 재시도 | `retryActionRequired()`가 대기 상태로 전환 | 기존 ID·파일·완료 플래그 보존 |

검사 목록은 DAO 조회·Flow 및 30개 단위 페이지 구성이다. 현재 주요 인덱스는 personId, syncStatus, capturedAt이다. 계정별 대기 조회가 커질 경우 `(ownerUserId, syncStatus)` 복합 인덱스 추가를 실행 계획으로 검토한다. 이는 **제안**이며 현재 schema v9에 존재하지 않는다.

현재 `deletePerson()`의 미전송 확인 대상은 LOCAL/UPLOAD_PENDING/UPLOADING/FAILED이며 ACTION_REQUIRED/REVIEW_RECEIVED/CONFLICT까지 포함한 보호는 별도 보완 대상이다. 사람이 지워져도 원본 기록이 의도치 않게 유실되거나 관계가 변하지 않도록 삭제 정책을 확정한다.

### 6.2 iOS transaction 보완 목표

현재 `writeCapture()`는 INSERT OR REPLACE 후 분석을 다시 저장하는 방식이다. FK CASCADE에 따라 분석 행이 삭제·재생성될 수 있다. `SQLiteDatabase.transaction()`은 BEGIN 실패 시에도 body를 실행하는 분기가 있고, 개별 SQL 실패가 항상 상위로 전달되는 형태가 아니다. 따라서 현재 구현을 전 단계 원자적 저장으로 보장한다고 기술하지 않는다.

**목표:** SQL 실패를 throws로 전달하고 BEGIN 실패 시 본문을 실행하지 않으며, 한 문장이라도 실패하면 ROLLBACK한다. 기존 검사 변경에는 UPDATE를 사용한다. DB commit 성공 후 메모리 배열을 갱신하고, 실패 시 메모리와 DB가 갈라지지 않도록 한다. counter 예약과 capture 반영도 한 transaction으로 묶는다.

### 6.3 iOS 기능 일치용 스키마 변경안 — 미구현

| 대상 | 추가/변경안 | 이행 원칙 |
| --- | --- | --- |
| persons | registration_regionName / latitude / longitude / accuracyMeters / capturedAt 대응 컬럼 | Android와 의미 일치; iOS 시각 저장 단위는 기존 초 규칙 유지 |
| captures | uploadSnapshot TEXT nullable | 신규 전송 전에 생성; 이미 일부 전송된 과거 건을 임의 재구성하지 않음 |
| captures | 필요 시 updatedAt, remoteImageKey, remoteResultImageKey | 날짜·객체 키 역할을 API 계약과 일치 |
| 캡처 소유권 | ownerUserId 기준 대기 필터와 조회 인덱스 | 기존 owner 미확인 행은 명시적인 legacy 정책 적용 |
| 무결성 | 결과 serial·payload·파일을 확정 뒤 불변 처리 | READY 파일 불일치 시 새 파일로 조용히 재생성하지 않음 |
| 대상자 FK | persons와의 참조 정책 검토 | 기존 고아 personId 조사 후 테이블 재구성 여부 결정 |

실제 migration 번호는 개발 중인 브랜치를 확인한 뒤 정한다. 이 문서에서 v4가 이미 구현됐다고 가정하지 않는다. Android는 현재 1→9 명시 migration을 유지한다. 두 플랫폼 모두 업그레이드로 기존 검사·순번·업로드 ID를 보존하고, schema 변경 시 빈 DB와 기존 DB를 각각 검증한다.

## 7. 서버 논리 ERD·저장 설계

### 7.1 서버 엔터티 관계 — 인계서 기반 논리 모델

아래 `Tenant`, `MobileCapture`, `Upload`, `Candidate`, `ReviewSnapshot`, `FileJob`는 설명용 논리 이름이다. 실제 물리 테이블명을 확인한 것이 아니다. `mobile_import_links`, `ca_imports`, `ca_records`는 인계서에서 이름을 확인했다. 관계선도 실제 FK 존재를 보증하지 않는다.

```mermaid
erDiagram
    Tenant ||--o{ MobileCapture : owns
    MobileCapture ||--o{ Upload : receives
    Upload ||--o{ Candidate : revisions
    Candidate ||--o| ImageObject : image_candidate
    Upload ||--o{ Receipt : acknowledgements
    Upload ||--o{ ReviewSnapshot : reviewed_versions
    MobileCapture ||--o| mobile_import_links : one_link_per_capture
    ReviewSnapshot ||--o| mobile_import_links : selected_source
    mobile_import_links ||--|| ca_imports : prepares
    ca_imports ||--o| ca_records : registers
    Subject ||--o{ ca_records : belongs_to
    ca_records ||--o{ FileJob : schedules
```

등록 링크는 **기관(tenant)+capture당 하나**라는 인계서 규칙을 따른다. 모바일 대상자 revision과 웹 Subject는 서로 다르며, persons→Subject 자동 생성·매칭은 인계서의 현재 등록 계약에 없다. 위 다이어그램의 optional 관계는 준비·접수 중간 상태를 표현한다.

### 7.2 엔터티별 최소 논리 항목 — 제안, 실제 컬럼명 아님

| 논리 엔터티 | 필요한 항목 | 제약·목적 |
| --- | --- | --- |
| Tenant / Principal | 기관 ID, 사용자 ID, 활성 상태, 역할 | 인증 주체에서 tenant 결정; 요청 데이터로 기관 우회 금지 |
| Session | 토큰 해시, 주체, 만료, 폐기 상태 | 인계서의 opaque Bearer 및 웹 세션을 별도 처리 |
| MobilePersonRevision | tenant, person ID, revision ID, 수신 원문, 생성 시각 | 동일 person ID의 다른 내용은 revision 보존·검토 |
| MobileCapture | tenant, capture ID, owner, 생성 시각 | 논리 UNIQUE(tenant, capture ID) |
| Upload | tenant, capture ID, upload ID, contract version, workflow version, 상태 | 동일 전송 ID와 내용 재시도는 멱등 |
| Candidate | 후보 ID, 단계, JSON 원문 또는 파일 참조, hash, 검증 결과 | meta/image/analysis 충돌 시 기존 내용 덮어쓰기 금지 |
| ImageObject | object key, role, SHA-256, MIME, 크기, 수신/검증 상태 | 원본과 워터마크 결과 각각 별도 객체 |
| Receipt | ID, capture/upload, 단계, 반환 상태, 수신 시각 | 최초·재시도 모두 의미가 같은 검증 응답 생성 |
| ReviewSnapshot | 선택된 person/meta/image/analysis revision 및 내용, 검토자, version | import 준비 시 고정; 이후 후보 변경 감지 |
| `mobile_import_links` | tenant+capture, import 참조, 선택 source 근거 | tenant+capture당 연결 하나 |
| `ca_imports` | import ID, source_snapshot, 이미지 참조, 준비 상태 | 준비만으로 Screening record 생성하지 않음 |
| Subject | 접근 가능한 웹 대상자 ID | mobile person ID 자동 대체 불가 |
| `ca_records` | record ID, subject, case, county, 시각, THC/Fentanyl, import 근거, version | 등록 완료한 검사; 수정은 감사 이력 유지 |
| FileJob / Outbox | 작업 ID, record, object, 상태, 시도 횟수, 다음 시도 시각 | 등록 commit 뒤 Queue 발행 실패 복구 |
| Audit | 행위자, 작업, 대상 ID, 이전/이후 version, 요청 키, 시각 | 비밀번호·원시 토큰 기록 금지 |

**서버 구현 시 권장 인덱스:** tenant+capture, tenant+capture+upload, tenant+person+revision, tenant+serial, 상태+수신 시각, outbox 상태+다음 실행 시각. 정확한 기존 인덱스·명칭·SQL은 해당 migration 원문과 대조한 뒤 확정한다.

### 7.3 R2 저장과 분산 실패 처리

인계서의 원본 key 규칙은 `captures/{tenant_id}/{capture_id}/{upload_id}/{sha256}`이다. 앱은 이 경로를 직접 조합하지 않고 API가 반환한 참조를 사용한다. 결과 이미지 객체의 실제 prefix는 확인하지 않았으므로 임의로 운영 규칙을 정하지 않는다.

D1과 R2는 하나의 ACID transaction이 아니다. 인계서의 수신 흐름은 pending 근거 기록 → R2 저장 → receipt·감사·finalized 반영이다. R2 저장 뒤 D1 확정 실패 시 객체와 pending 근거를 유지하고 오류를 반환하며, 동일 요청 재시도로 복구한다. 서버가 성공을 반환하기 전에 요청 hash·저장 hash·capture/upload/role의 일치를 확인한다.

**구현 목표:** outbox는 검사 등록 D1 변경과 함께 기록하고 별도 발행자가 Queue에 보낸다. Queue 메시지가 중복 도착해도 job ID와 완료 상태를 기준으로 중복 효과를 막는다. 이 목표의 구체적인 transaction API·재시도 횟수·dead-letter 구성은 서버 소스 확인 후 확정한다.

## 8. 클래스 및 모듈 설계

### 8.1 Android 주요 클래스 관계 — 현재 구현

```mermaid
classDiagram
    Mark1ViewModel --> ExamRepository
    Mark1ViewModel --> Mark1DeviceManager
    Mark1ViewModel --> ResultImageProcessor
    RegistrationLocationSection --> RegistrationLocationProvider
    Mark1ViewModel --> GistFlutterCaptureClient
    Mark1ViewModel --> IvdAnalyzerRepository
    ExamRepository --> Mark1Database
    Mark1Database --> PersonDao
    Mark1Database --> CaptureDao
    Mark1Database --> AnalysisDao
    ResultImageProcessor --> Mark1Database
    ResultImageProcessor --> ResultWatermarker
    ResultImageProcessor --> ResultPayload
    SyncWorker --> CaptureUploader
    CaptureUploader --> UploadRepository
    ExamRepository ..|> UploadRepository
    CaptureUploader --> UploadSnapshot
    CaptureUploader --> ServerAuthSession
    CaptureUploader --> Mark1Api
    CaptureUploader --> ServerReply
    GistFlutterCaptureClient --> Mark1DeviceManager
    IvdAnalyzerRepository --> NativeIvdAnalyzer
```

그림은 주요 의존만 표시한다. 모든 생성·호출 관계를 UML로 추출한 결과는 아니며, `UploadRepository`는 업로더 테스트 및 저장소 분리 인터페이스다. 별도 Gradle domain 모듈이 구현되어 있는 것은 아니다.

| 모듈 / 클래스 | 주요 입력 → 출력 | 책임·주요 진입점 |
| --- | --- | --- |
| `Mark1ViewModel` | 사용자 이벤트 → 화면·검사 상태 | 대상자·검사 진행·서비스 호출 조정 |
| `RegistrationLocationProvider` | OS 권한·위치 → RegistrationLocation | `current()`; permission/disabled/unavailable 구분 |
| `Mark1DeviceManager` | 연결·촬영 요청 → 장치 상태·이미지 | 지정 Network의 TCP 연결·명령·이미지 프레임 수신 |
| `GistFlutterCaptureClient` | 촬영 요청 → CaptureResult·로컬 파일 | DeviceManager 호출, UUID 파일 저장, 원본 hash 계산 |
| `IvdAnalyzerRepository` / `NativeIvdAnalyzer` | 이미지 → ROI·C/T·raw 분석 | JNI를 통한 C++ OpenCV 분석 |
| `ExamRepository` | 대상자·검사·분석 → 저장 ID·Flow | `saveExam`, `registerPerson`, `pendingCaptures`, `retryActionRequired` |
| `ResultImageProcessor` | capture ID → 확정 CaptureEntity | `prepare`; serial 예약, payload, PNG 생성·검증 |
| `ResultPayload` | 검사 불변값 → canonical JSON | schema/renderer version, source hash, 분석 근거 |
| `ResultWatermarker` | 원본+payload → 결과 PNG | 원본과 다른 파일로 생성 |
| `CaptureUploader` | CaptureEntity+user ID → UploadOutcome | `upload`; frozen 요청·단계별 저장·검증 |
| `UploadSnapshot` | 고정 요청 문자열·ID → 직렬화/검증 | `encode`, `decode`, `validate`; 재시도 불변성 |
| `ServerAuthSession` | 현재 인증 상태 → access token | 갱신 조정 및 401 후 재인증 |
| `ServerReply` | HTTP+JSON → 상태 및 검증 이슈 | `imageVerificationIssues`; missing/mismatch 필드명 진단 |
| `SyncWorker` / `SyncThrottle` | 대기 검사·네트워크 → 재시도 작업 | WorkManager, 계정 필터, 제한·backoff |

### 8.2 iOS 현재 클래스 관계와 분리 목표

```mermaid
classDiagram
    AppModel --> ExamStore
    AppModel --> Mark1DeviceClient
    AppModel --> StripAnalyzer
    AppModel --> ResultImageProcessor
    AppModel --> SyncCoordinator
    ExamStore --> SQLiteDatabase
    ResultImageProcessor --> ExamStore
    ResultImageProcessor --> ResultWatermarker
    SyncCoordinator --> Mark1API
    SyncCoordinator --> ServerAuthSession
    SyncCoordinator --> ExamStore
    Mark1API --> ServerReply
    ServerAuthSession --> AuthSession
    AuthSession --> KeychainStore
```

| 현재 클래스 | 역할 / 실제 메서드 | Android에 맞출 목표 |
| --- | --- | --- |
| `AppModel` | @MainActor @Observable 상태·route·검사 흐름 | 무거운 파일/분석 작업과 UI 상태 변경 분리 |
| `ExamStore` | `saveExam`, `register`, `update`, `pendingUploads` | 안전한 transaction, 계정별 대기 조회, 위치·snapshot 저장 |
| `SQLiteDatabase` | `execute`, `run`, `transaction`, `query` | 오류 전파·rollback·영향 행 수 확인 |
| `Mark1DeviceClient` | NWConnection 기반 리더기 통신 | 실기기 Wi-Fi capability 및 프레임 검증 |
| `StripAnalyzer` | Swift 이미지 분석 | Android ROI·C/T 결과와 golden fixture 검증 |
| `ResultImageProcessor` | actor, `prepare(captureId:)` | READY 불변성, 예약·파일 확정 복구 |
| `Mark1API` | actor, `upload`, `uploadDual`, `capabilities` | 고정 요청 전송, 엄격한 dual 완료 조건 |
| `SyncCoordinator` | `enqueue`, `flush` | 앱 재실행 복구, 오류별 재시도·계정 분리 |
| `ServerAuthSession` | `current`, `renewAfterUnauthorized` | 동시 401 단일 갱신 및 실패 처리 유지 |
| `AuthSession` / `KeychainStore` | 토큰·로그인 인증정보 보관 | 현재 계정과 검사 소유자 일치 보장 |

**목표 모듈 분리안:** 위치 서비스, 업로드 snapshot 모델, 업로드 저장소, 업로드 실행기, 재시도 scheduler를 별도 책임으로 분리한다. 이 명칭의 독립 파일·타입이 현재 모두 존재하는 것은 아니다. 화면 구성·문구 변경을 이 설계의 전제로 하지 않는다.

### 8.3 분석 모듈 계약

분석 입력은 촬영 이미지 바이트이며 출력은 이미지 크기, ROI, channelName, noiseSigma, C/T 위치·SNR, tDetected/tWeak/h1SplitValid, 피크 간격·수, raw JSON이다. 이 값은 분석 근거이며 웹의 Positive/Negative 값과 동일한 enum이 아니다.

현재 기본 촬영 경로는 LFA 분석이다. Android의 4-spot 모델은 debug 경로에 LiteRT 및 `selected_int8.tflite`가 있으며 고정 spot 전처리·추론 계약을 사용한다. 단순히 모델 파일이 있다고 모든 촬영에서 모델을 실행한다고 기술하지 않는다. iOS에는 대응 4-spot 런타임·모델 연결이 확인되지 않았다.

양 플랫폼 동일 분석을 위한 목표는 입력 방향·색공간·ROI 선택·채널 선택·좌표 기준·null 표현을 고정하고 같은 이미지 fixture에서 수치와 검출 결과를 비교하는 것이다. 화면에 표시되는 농도 카드의 현재 고정값을 모델이 계산한 측정값으로 간주하지 않는다.

## 9. 주요 처리 시퀀스

### 9.1 검사 생성과 결과 이미지 확정

```mermaid
sequenceDiagram
    participant UI as 앱 화면
    participant Loc as 위치 서비스
    participant Reader as 리더기
    participant Analyze as 분석기
    participant DB as 로컬 DB
    participant Proc as 결과 이미지 생성기
    participant Files as 로컬 파일
    UI->>Loc: 등록 위치 취득
    Loc-->>UI: 지역명 / 좌표 / 정확도 / 취득 시각
    UI->>DB: 대상자 저장
    UI->>Reader: 조명 / 촬영 / 이미지 요청
    Reader-->>UI: 원본 바이트
    UI->>Files: 원본 보존 및 hash 계산
    UI->>Analyze: 이미지 분석
    Analyze-->>UI: ROI / C·T / raw JSON
    UI->>DB: 대상자·검사·분석 transaction
    UI->>Proc: prepare(captureId)
    Proc->>DB: serial·uploadId·payload 예약 transaction
    Proc->>Files: 임시 PNG 생성 → 최종 파일 확정
    Proc->>DB: hash·경로·READY 조건부 반영
    DB-->>UI: 결과 표시 / 전송 가능
```

리더기 기본 순서는 `BL_CTRL 1` → 약 100ms 대기 → `CAM_CTRL 1` → DONE 확인 → `IMG_TRANS_CROP 1`이다. TCP는 `192.168.0.1:9191`, JSON 명령·응답과 이미지 프레임을 사용한다. 리더기 수신 상한과 서버 업로드 상한은 별도이므로 수신 성공이 전송 가능 크기를 보장하지 않는다.

Android 결과 생성은 Mutex와 IO 실행 경로, DB 조건부 갱신으로 중복 실행을 제어한다. READY 파일은 재해시 후 사용하고 조용히 덮어쓰지 않는다. 파일 생성 뒤 DB 반영 전 종료되면 DB 상태와 예약된 serial을 기준으로 복구해야 한다. DB와 파일의 일관성 검사는 앱 시작·전송 준비 시 수행하는 목표로 관리한다.

### 9.2 dual-image 전송 — Android 현재 순서

```mermaid
sequenceDiagram
    participant U as CaptureUploader
    participant L as 로컬 DB/파일
    participant A as 인증 세션
    participant W as Worker
    U->>L: owner·원본/결과 hash·payload 대조
    U->>L: UploadSnapshot 영속 저장
    U->>A: 유효 토큰 확보
    U->>W: GET capabilities
    W-->>U: dual-image-v2 / 최대 크기
    U->>W: POST persons (필요 시)
    U->>L: personSynced
    U->>W: POST captures (동일 upload_id)
    U->>L: metaSynced
    U->>W: POST captures/id/image + X-Upload-Id
    W-->>U: ORIGINAL 검증 응답
    U->>L: imageSynced (응답 대조 성공 시)
    U->>W: POST captures/id/result-image + X-Upload-Id
    W-->>U: WATERMARKED_RESULT 검증 응답
    U->>L: resultImageSynced (응답 대조 성공 시)
    U->>W: POST captures/id/analysis + X-Upload-Id
    W-->>U: sync_status COMPLETE
    U->>L: analysisSynced / SYNCED
    Note over U,W: 전송 완료와 웹 등록·판독 완료는 별도
```

서버 인계서는 metadata 뒤 원본·결과·분석의 순서를 유연하게 허용하지만 앱은 위 순서를 사용한다. 이미지 접수 응답의 ID·역할·hash를 대조한 뒤 분석을 보내므로 다른 이미지와 분석이 잘못 묶이는 상황을 방지한다. 서버는 클라이언트 검증 유무와 별개로 같은 조건을 자체 검증해야 한다.

재시도는 성공 플래그 이후 단계부터 실행한다. 네트워크 응답이 유실되어 플래그가 저장되지 않았으면 동일 ID·동일 body·동일 이미지로 다시 요청한다. 2xx만으로 완료 처리하지 않고 서버 COMPLETE까지 확인한다.

## 10. API 및 DTO 상세 계약

### 10.1 모바일 API — 앱 구현 / 인계서 대조

아래 경로는 `/api/v1` 뒤 상대 경로다. 인증 endpoint를 제외한 모바일 기능은 사용자 Bearer를 사용한다. 앱에는 D1/R2 관리자 자격정보를 넣지 않는다.

| Method / 경로 | 요청 | 성공 처리 |
| --- | --- | --- |
| POST `/auth/login` | user_id, password | access_token, refresh_token, expires_in 보관 |
| POST `/auth/refresh` | refresh_token | 갱신된 토큰 교체 |
| POST `/auth/logout` | 인증 세션 | 로그아웃 처리 |
| GET `/capabilities` | Bearer | supported_contracts, max_image_bytes 검사 |
| POST `/persons` | PersonCreateDto | 대상자 접수; revision/review 의미 별도 확인 |
| POST `/captures` | CaptureCreateDto | metadata 접수·upload 묶음 확인 |
| POST `/captures/{capture_id}/image` | multipart `file`, X-Upload-Id | ORIGINAL 이미지 검증 응답 |
| POST `/captures/{capture_id}/result-image` | multipart PNG `file`, X-Upload-Id | WATERMARKED_RESULT 검증 응답 |
| POST `/captures/{capture_id}/analysis` | AnalysisUploadDto, X-Upload-Id | 최종 COMPLETE 확인 |

인계서의 `/result-images/verify`는 serial+sha256 대조 API다. 현재 앱의 일반 업로드 흐름이 이 API를 호출한다고 가정하지 않는다. 결과 파일의 VALID/MODIFIED/UNKNOWN은 무결성 조회 의미이며 임상 판정이 아니다.

### 10.2 요청 필드 매핑

| DTO | 전송 키 | 출처·규칙 |
| --- | --- | --- |
| PersonCreateDto | person_id, name | 로컬 대상자 UUID·이름 |
| 동일 | date_of_birth, email, phone_number, organization | 입력한 값; 생년월일은 서버용 형식 변환 |
| 동일 | region_name, latitude, longitude | 등록 위치. 현재 Android 전송 필드명은 `location_name`이 아님 |
| CaptureCreateDto | capture_id, upload_id, user_id, person_id | 검사·묶음·소유 계정·대상자 연결 |
| 동일 | device_id, test_type | Android 서버용 고정 계약 `DFREE-READER-001`, `THC_FENTANYL` |
| 동일 | captured_at | UTC millisecond 형식 문자열 |
| 동일 | image_sha256, image_content_type | 원본 hash 및 MIME |
| 동일 | contract_version | 신규 두 장 계약 `dual-image-v2` |
| 동일 | result_image_sha256, image_role, source_image_sha256 | 결과 이미지 hash·역할·원본 연결 |
| 동일 | result_serial, result_issuer_id, result_sequence | 결과 serial·issuer UUID·순번 문자열 |
| 동일 | payload_canonical, payload_hash | 생성 시 확정한 JSON 원문·UTF-8 SHA-256 |
| AnalysisUploadDto | test_type, test_info | 서버 검사 유형; 기본 항목 `THC, FYL` |
| 동일 | image_width, image_height, roi_x, roi_y, roi_w, roi_h | 분석 이미지·ROI 좌표 |
| 동일 | channel_name, noise_sigma, c_position, c_snr, t_position, t_snr | C/T 분석 근거 |
| 동일 | t_detected, t_weak, h1_split_valid, peak_separation_px, num_peaks | 검출·분리 지표 |
| 동일 | raw_json | 원시 분석 문자열; 재시도 중 재가공하지 않음 |

미측정 optional 분석값은 0 또는 false로 채우지 않는다. 현재 직렬화 정책에서 null인 optional DTO 필드는 생략될 수 있으며, payload canonical의 명시 null 정책과 혼동하지 않는다. Worker에서 누락·null·0·false를 동일하게 변환하면 검증 계약이 깨질 수 있다.

### 10.3 canonical payload와 파일 무결성

현재 Android ResultPayload schemaVersion=2, rendererVersion=1이다. appVersion, captureId, uploadId, issuerId, resultSequence, resultSerial, 촬영·결과생성 UTC, 표시 timezone·시각, sourceImageSha256, localDeviceLabel, localTestType, channelName, cPosition, tPosition, tDetected, tWeak, h1SplitValid를 포함한다.

`payload_canonical`은 앱이 생성해 저장한 **원문 문자열**이다. 서버가 JSON을 parse한 뒤 다른 공백·키 순서로 다시 encode하여 hash를 계산하지 않는다. `result_sequence`와 payload의 resultSequence는 문자열로 전달해 JavaScript 안전 정수 범위를 넘는 Int64도 보존한다. 허용 범위는 1..9223372036854775807이다.

인계서의 이미지 제한은 각 10MiB, 분석 JSON 1MiB, 최대 한 변 8192px 및 총 16,777,216px이다. Android 업로더는 capabilities와 자체 10MiB 중 작은 값을 적용한다. 이 값은 인계서·코드 기준이며 현재 운영 설정을 조회한 결과가 아니다.

### 10.4 이미지 응답 검증

| 응답 키 | 앱이 요구하는 값 |
| --- | --- |
| capture_id | 현재 검사와 동일 |
| upload_id | 현재 전송 묶음과 동일 |
| image_role | 원본 `ORIGINAL`, 결과 `WATERMARKED_RESULT` |
| integrity_status | `VERIFIED` |
| image_sha256 | **해당 endpoint에서 보낸 파일** hash; 결과 endpoint는 결과 PNG hash |
| image_received | JSON boolean `true`; 문자열 `"true"`는 불일치 |
| result_serial | 결과 endpoint는 반드시 현재 serial과 일치 |

이전 요청서의 5개 필드 요구와 현재 앱 예외를 구분한다. **현재 Android는 ORIGINAL 응답에서 result_serial이 생략된 경우는 허용한다.** 원본 응답에 키가 존재하면 null을 포함해 현재 serial과 일치해야 하며, 결과 이미지 응답에서는 필수다. 최초 업로드뿐 아니라 멱등 재시도 응답에도 검증에 필요한 동일 필드를 반환해야 한다.

불일치 시 앱은 필드별 `missing`/`mismatch`를 기록하고 다음 분석 전송을 진행하지 않는다. 이미지 접수와 파일 무결성을 확인하는 절차이지 검사 결과가 Positive인지 판독하는 절차는 아니다.

## 11. 웹 import/register와 위치 정보 설계

### 11.1 인계서의 웹 등록 계약

```mermaid
stateDiagram-v2
    [*] --> Receiving
    Receiving --> ReviewRequired: 충돌 또는 검토 필요
    Receiving --> Complete: 필요한 파일·분석 검증 완료
    Complete --> ImportPrepared: 웹 검토 후 source_snapshot 고정
    ImportPrepared --> Registered: 별도 등록 요청 성공
    ImportPrepared --> ReviewRequired: 후속 후보 변경 / snapshot 재검토
```

이 그림은 수신·검토·등록 책임을 요약한 상태 모델이다. **Complete → ImportPrepared → Registered는 문서상 수동 웹 검토·별도 등록 흐름**이다. 현재 Worker가 이후 자동 등록하도록 변경되었는지는 이번 문서 검토로 확인하지 않았다. 앱의 모든 필드를 보냈다는 사실만으로 Registered를 보장하지 않는다.

| 웹 API | 인증·요청 | 효과 |
| --- | --- | --- |
| GET `/mobile-receipts` | 웹 세션 | 수신함 조회; 문서상 최대 100 upload, 별도 pagination 미기재 |
| GET `/mobile-receipts/{capture_id}?upload_id=...` | 웹 세션 | 선택 묶음·후보·충돌·linked_source 조회 |
| GET `/mobile-receipts/{capture_id}/image?upload_id=...` | 웹 세션; receipt_id 선택 | 인증된 이미지 조회 |
| POST `/mobile-receipts/{capture_id}/import` | 웹 세션+CSRF, `{upload_id}` | source_snapshot 고정, ca_imports 준비 |
| POST `/intelligence/imports/{import_id}/register` | 웹 세션+CSRF, 아래 등록 필드 | ca_records 생성; 신규 201, 같은 등록 재시도 200 |

등록 request body는 4096 bytes 이내이며 임의 추가 필드는 거절되는 계약이다.

| 등록 필드 | 인계서 규칙 |
| --- | --- |
| subjectId | 접근 가능한 기존 웹 Subject, 필수 문자열 ≤200자 |
| caseNo | 사건 번호, 필수 문자열 ≤200자; 앱 serial로 임의 대체하지 않음 |
| countyFips, county | California FIPS·실제 county 명칭 일치, 각각 필수 ≤200자 |
| collectedAt | timezone 포함 시각, 필수 ≤200자; UTC 저장 |
| thc, fentanyl | 각각 Positive / Negative / Review / Invalid 중 필수 선택 |
| note | 생략 시 빈 문자열, 명시 null 거절; API ≤1600자, UI ≤1500자 |

모바일 person_id는 웹 Subject로 자동 매칭하지 않고, raw 분석값은 THC/Fentanyl 판정값으로 자동 변환하지 않는다는 것이 인계서의 설명이다. 최초 source 근거와 top=thc/bottom=fentanyl 연결을 보존한다.

### 11.2 등록 위치의 수신→수동 등록 보존 — 추가 구현 목표

Android의 **현재 전송 키는 `region_name`, `latitude`, `longitude`**이다. accuracyMeters와 위치 취득 시각은 로컬 모델에 있지만 현재 Person DTO 전송 항목은 아니다. iOS 위치 저장·전송도 목표 구현에 포함한다.

```mermaid
flowchart LR
    P["앱 persons
region_name / latitude / longitude"] --> R["Worker 대상자 revision" ]
    R --> U["upload에 연결된 revision" ]
    U --> S["import source_snapshot
등록 당시 위치 고정" ]
    S --> C["ca_records 위치 snapshot
목표 설계" ]
    C --> V["Screening queue 상세
지역명 / 선택적 좌표·지도" ]
```

1. Worker가 nullable 위치 필드를 허용·검증하고 person revision에 보관한다. 기존 수신 원문에 존재하는 것과 조회·등록 데이터에 반영되는 것은 별도로 검증한다.
2. import 시 선택한 대상자 revision의 위치를 source_snapshot에 고정한다. 나중에 대상자 위치가 변경돼도 기존 검사의 위치를 바꾸지 않는다.
3. **수동 Review and register도** 준비된 source_snapshot의 위치를 등록 검사로 복사한다. 사용자가 좌표를 다시 입력하지 않아도 보존되도록 한다.
4. 웹 표시명을 `location_name`으로 정할 경우 `region_name → location_name` 변환을 서버 계약에 명시한다. 두 이름을 문서 없이 혼용하지 않는다.
5. 기존 register strict allowlist에 앱 위치 키를 바로 추가 전송하지 않는다. snapshot에서 서버가 복사하는 방식 또는 version된 register 필드 확장을 먼저 구현한다.
6. country/county/region_name을 분리한다. California county 입력이 필요한 업무에 CES·Las Vegas 등의 자유 지역명을 그대로 넣지 않는다. 실제 좌표와 수동 county가 다를 때의 검토 정책을 정한다.
7. 기존 위치 없는 검사는 null로 유지하고 등록을 불필요하게 막지 않는 호환 정책을 마련한다. 운영 배포 여부는 서버 담당자가 확인한다.

### 11.3 자동 Screening 등록이 필요할 때 — 별도 제안

모바일 Bearer만으로 웹 세션용 register API를 호출하는 것을 기존 계약으로 가정하지 않는다. 자동 등록은 서버 내부 서비스가 Complete 뒤 명시된 정책으로 수행하거나, 별도의 모바일 권한 API를 제공하는 방식으로 설계한다.

자동 등록에 필요한 조건은 검증된 subject 매핑, case 번호 발급 규칙, county/FIPS 검증, timezone 있는 collectedAt, 채널별 결과 판정 정책, 위치 snapshot, 기관·역할 권한 및 멱등성이다. 부족한 항목은 review-required와 missing fields로 표시하며 임의 값으로 채우지 않는다. 등록 성공 후 record_id와 등록 상태를 반환하고 **한 tenant+capture에 한 record** 제약으로 재시도 중복을 방지한다. 이 절은 기존 서버에 자동 등록이 구현됐다는 선언이 아니다.

## 12. 상태·오류·동시성·복구 설계

### 12.1 서로 다른 세 가지 상태 축

| 축 | 상태와 의미 |
| --- | --- |
| 로컬 결과 파일 | LEGACY / PENDING / READY / FAILED: 결과 PNG 생성 상태 |
| 앱 전송 | LOCAL / UPLOAD_PENDING / UPLOADING / SYNCED / FAILED / ACTION_REQUIRED / REVIEW_RECEIVED / CONFLICT |
| 서버 업무 | 수신 완료, 검토 필요, import 준비, 등록 완료, 판독 상태 등을 별도로 표현 |

iOS 저장 문자열은 Android 대문자와 다를 수 있다. enum 의미를 매핑하고 DB 문자열을 그대로 API 상태로 사용하지 않는다. 서버 `COMPLETE`, 앱 `SYNCED`, 웹 `Registered`, 임상 판정 완료를 하나의 완료값으로 합치지 않는다.

### 12.2 Android 전송 오류 분류

| 발생 상황 | 처리 | 재시도 규칙 |
| --- | --- | --- |
| 통신 실패 / 408 / 425 / 429 / 일반 5xx | FAILED | 기존 upload·snapshot 유지, backoff 및 Retry-After |
| 401 | 인증 갱신 후 재요청 | 같은 거절 토큰으로 무한 반복하지 않음 |
| 409 | CONFLICT | 자동 새 upload ID로 우회하지 않음 |
| 일반 4xx / 응답 필수값 누락·불일치 | ACTION_REQUIRED | 원인 해소 뒤 명시적 재시도 |
| 503 `LOCAL_ONLY` | 주소·환경 조치 필요 | 일반 서버 장애와 구분 |
| 서버 review_required | REVIEW_RECEIVED | 검토 없이 다음 단계 진행하지 않음 |
| COMPLETE 미확인 | 계약 오류 | 파일 두 장을 보냈다는 이유만으로 SYNCED 처리하지 않음 |

`SyncWorker`는 unique work `mark1_exam_sync`, APPEND_OR_REPLACE, 네트워크 CONNECTED, 30초 시작 지수 backoff를 사용한다. 실제 실행 시간은 OS에 따른다. iOS는 현재 Task 기반 실행이므로 같은 수준의 영속 재시도는 보완 목표다.

현재 Android `/persons` 응답 경로는 다른 단계와 달리 review 분기를 별도 적용하지 않는 부분이 있다. 동일 person ID 변경 시 202 revision을 반환하는 서버 계약과의 처리 방식은 추가 검증 항목이다.

### 12.3 재시작·동시 요청의 불변 조건

- 업로드 첫 호출 전에 body 원문·계정·파일 경로·hash를 저장한다. 이후 UI에서 대상자 정보를 수정해도 기존 재시도 body는 바뀌지 않는다.
- 파일을 읽는 시점에 hash를 다시 검사하고 source/result 파일 경로가 동일하지 않은지 확인한다.
- 완료 플래그는 응답 검증 뒤 저장한다. 실패 처리도 가장 최근 저장 상태를 기준으로 하며 이전 record로 성공 플래그를 되돌리지 않는다.
- 한 검사에 대한 동시에 실행된 전송·결과 생성은 직렬화하거나 조건부 UPDATE로 충돌을 탐지한다.
- 앱 계정을 바꾸면 다른 owner의 대기 건을 보내지 않는다. 서버도 소유권을 독립 검증한다.
- 원본 삭제·serial 재발급·snapshot 덮어쓰기는 자동 복구 수단으로 사용하지 않는다.

### 12.4 서버 후속 workflow — 인계서 로컬 구현 계약

| API | 권한·핵심 규칙 |
| --- | --- |
| GET `/captures/{capture_id}/uploads` | 모바일 Bearer owner; upload 목록 |
| GET `/captures/{capture_id}/uploads/{upload_id}` | owner; workflow_state/version/missing_steps/hash/record_id |
| POST 동일 경로 `/cancel` | owner write; 등록 전만, version(예상 버전)·request_key·reason |
| POST `/mobile-receipts/{capture_id}/resolve` | 웹 Admin/Supervisor; upload/version/request_key/reason 및 선택 revision·후보 ID |
| POST `/mobile-receipts/{capture_id}/corrections` | 웹 Admin/Supervisor; upload/version/record_version/request_key/reason |

request_key는 8..128자, reason은 1..1600자라는 인계서 규칙을 따른다. 같은 요청 키+같은 내용은 기존 결과를 반환하고, stale version 또는 같은 키의 다른 내용은 409이다. 새 후보로 검토 근거가 바뀌면 준비 snapshot을 재검토하며, 등록 후 정정은 record ID를 유지하고 이력을 남긴다. subject ID 변경은 해당 정정 계약에서 금지한다.

현재 앱이 이 후속 API 전체를 구현했다고 볼 근거는 없다. 운영 지원 여부도 capabilities/배포 계약으로 확인한 뒤 연결해야 한다. 기존 모바일의 평면 JSON과 후속 웹 응답의 `{ok,data}` wrapper를 별도로 파싱한다.

## 13. 보안·진단·데이터 보관 설계

### 13.1 인증 및 접근 경계

모바일은 사용자별 opaque Bearer, 웹은 세션 cookie와 변경 요청 CSRF 검증을 사용한다는 것이 인계서 기준이다. 같은 로그인 이메일이어도 인증 수단을 자동 교환할 수 없다. 서버는 tenant·owner·역할을 인증 결과에서 결정한다.

로컬 계정 비밀번호 검증은 salt+PBKDF2이며, 서버 토큰은 Android Keystore 기반 암호화 저장/iOS Keychain을 사용한다. D1/R2 자격정보와 운영 Cloudflare 토큰은 앱에 배포하지 않는다. SHA-256과 watermark는 데이터 연결·변경 감지 수단이며 전자서명이나 판독의 정확성 인증을 뜻하지 않는다.

### 13.2 운영 진단 목표

접수 이벤트에는 request ID, capture/upload ID, 단계, HTTP 상태, workflow version, 실패 필드명, 처리 시간 및 재시도 분류를 남긴다. 비밀번호·Bearer·전체 person payload·이미지 원문은 일반 로그에서 제외한다. 앱의 검증 로그는 `image_sha256=missing` 또는 `integrity_status=mismatch`처럼 값 대신 문제 필드를 표시한다.

서버 수신→R2 저장→receipt 확정→import→registered→Queue 후속 검증을 동일 correlation ID 묶음으로 추적한다. 지표는 단계별 실패율, 오래된 pending, conflict/review 대기, outbox 지연·재시도, 데이터와 객체 간 불일치 건수로 구분한다. 현재 모니터링 대시보드 구현 여부는 확인하지 않았다.

### 13.3 보관·삭제·복원 목표

원본·결과 이미지·payload·분석·등록 source_snapshot은 참조 관계를 유지한다. 삭제는 앱 캐시 삭제와 검사 근거 삭제를 분리하며, 법정·업무 보관 기간과 관리자 승인 정책은 제품 담당자가 확정한다. 이 문서가 임의로 보관 기간을 정하지 않는다.

DB 백업만으로 R2/로컬 파일 복원이 완료되지 않는다. DB 참조와 객체 hash를 함께 확인하는 복원 검증을 마련한다. Android backup 설정과 iOS 파일 백업 제외 정책은 별도 점검 대상으로 두고 전체 검사 DB가 암호화됐다고 가정하지 않는다.

## 14. 구현 완료 기준과 검증 항목

아래는 **후속 구현 검증 기준**이며 이번 문서 작성에서 모두 실행한 테스트가 아니다.

| 영역 | 검증 시나리오 | 합격 기준 |
| --- | --- | --- |
| DB migration | 기존 Android/iOS DB를 새 버전으로 업그레이드 | 대상자·검사·분석·serial·전송 상태 보존 |
| 관계 무결성 | 대상자 삭제, 검사 수정·삭제 | 설계된 SET NULL/CASCADE만 발생; 상태 수정으로 분석 소실 없음 |
| 위치 | 허용·거부·실패·좌표 범위·지역명 실패 | UI/DB/API 의미 일치, 임의 0 좌표 없음 |
| iOS 동등성 | 같은 사용자 입력으로 DTO 비교 | 생년월일·연락처·위치·device/test_type 계약 일치 |
| 분석 | 같은 원본 이미지로 양 플랫폼 실행 | 합의된 ROI·C/T 좌표·수치 오차와 null 의미 충족 |
| serial | 동시 생성·앱 재실행·큰 Int64 순번 | 중복 없음, 문자열 손실 없음, 기존 serial 유지 |
| 파일 | 원본/결과 변경·누락·hash 불일치 | 다음 전송 보류, 기존 근거 보존 |
| 부분 실패 | 각 단계 응답 유실·앱 종료 | 같은 upload·snapshot·파일로 재개, 중복 검사 없음 |
| 응답 검증 | 필드 누락·null·문자열 true·잘못된 hash | 오류 필드 식별, 분석 무단 진행 없음 |
| 인증 | 만료·동시 401·계정 변경 | 단일 갱신 조정, 다른 owner 검사 차단 |
| 서버 분산 실패 | R2 성공 후 D1 실패 | pending 유지, 동일 재시도로 확정 복구 |
| 수동 등록 | 기존 업로드에서 Review and register | 원본/결과·source 근거·위치 snapshot·record 연결 보존 |
| 등록 멱등성 | 같은 import/register 반복 | record 한 개, 기존 결과 반환; 감사 이벤트 추가는 허용 |
| 자동 등록 확장 | 매핑 누락·권한 부족·완전 데이터 | 누락이면 검토, 완전하고 허용된 경우만 한 번 등록 |
| Queue | 발행 실패·중복 배달·소비 실패 | outbox 복구 및 중복 효과 없음 |

### 이번 문서 작성에서 수행한 확인

- Android Room `9.json`의 업무 5개 테이블·80개 컬럼과 인덱스·외래키를 추출했다.
- iOS 소스의 초기 schema와 v2/v3 migration을 빈 in-memory SQLite에 적용해 7개 테이블·77개 컬럼과 인덱스·외래키를 확인했다.
- 두 플랫폼 DDL을 임시 메모리 DB에서 실행하고 제약 동작을 확인했다. 실제 사용자 DB에는 접근·변경하지 않았다.
- Worker 구성·등록 필드는 전달받은 PDF 원문과 대조했다. 현행 Worker 소스·운영 DB·API·앱 빌드·실기기 전송은 검증하지 않았다.

## 15. 소스 추적표 및 확인이 필요한 서버 자료

문서를 전달받은 개발자를 위해 프로젝트 기준 상대 경로로 기재한다.

| ID | 근거 | 주요 설계 항목 |
| --- | --- | --- |
| A-DB | `app/schemas/com.cosmasbio.mark1.data.local.Mark1Database/9.json` | Android 물리 사전·인덱스·FK |
| A-STORE | `app/src/main/java/com/cosmasbio/mark1/data/local/{Entities,Daos,Mark1Database}.kt`, `data/repository/ExamRepository.kt` | 저장·migration·transaction·페이지 조회 |
| A-UPLOAD | `data/sync/{CaptureUploader,UploadSnapshot,SyncWorker,ServerHttp,ServerAuthSession,SyncThrottle}.kt` | 불변 snapshot·업로드·인증·오류 |
| A-API | `data/remote/{Mark1Api,SyncConfig}.kt` | API·DTO·승인 URL |
| A-RESULT | `data/integrity/{ResultImageProcessor,ResultPayload,ResultWatermarker,InstallationIssuer,IntegrityHasher}.kt` | serial·payload·결과 파일 |
| A-LOC | `model/RegistrationLocation.kt`, `data/location/RegistrationLocationProvider.kt` | 위치 의미·취득·검증 |
| A-ANALYSIS | `analyzer/{IvdAnalyzerRepository,NativeIvdAnalyzer}.kt`, `app/src/main/cpp/android_jni/src/ivd_strip_analyzer.cpp` | 로컬 분석 |
| A-DEVICE | `data/device/Mark1DeviceManager.kt`, `iot/GistFlutterCaptureClient.kt` | 촬영·리더기 통신 |
| I-DB | `mark1/Core/Persistence/ExamStore.swift` | iOS DDL·모델·transaction·serial·워터마크 |
| I-API | `mark1/Core/API/Mark1API.swift` | API·인증·전송·SyncCoordinator |
| I-APP | `mark1/App/AppModel.swift`, `mark1/Core/Device/`, `mark1/Core/Analysis/StripAnalyzer.swift` | 상태·통신·분석 |
| S-PATH | 「프로젝트 위치표」 v1.3.0, 2026-11-11, 특히 p.4 | Worker 경로·binding·개발 환경 |
| S-HANDOFF | 「App ↔ Worker 연동 인계서」 v2.1.0, 2026-11-11 | 서버 구성 p.8, 등록 필드 p.19, 후속 workflow p.28 |

Android의 `data/`, `model/`, `analyzer/`, `iot/` 축약 경로는 `app/src/main/java/com/cosmasbio/mark1/` 아래다. Android 프로젝트는 `mark1_native`, iOS 프로젝트는 `mark1_iOS`이다.

서버 물리 설계를 확정할 때는 현행 `migrations/` 전체, Worker 환경 binding 설정, `mobile.ts`·`mobile-watermark.ts`·`mobile-workflows.ts`·`intelligence.ts`, 인증 정책, 실제 배포 revision 및 capabilities 응답을 대조한다. 그 전까지 본 문서의 서버 논리 컬럼·자동 등록·위치 등록 보존·iOS 보완 항목은 구현 상태와 구분해 관리한다.
