# 앱 ↔ Worker 시퀀스 (Mermaid)

## 1. 정상 전송

```mermaid
sequenceDiagram
    autonumber
    participant UI as 앱(검사 저장)
    participant DB as Room
    participant W as SyncWorker/CaptureUploader
    participant S as Worker

    UI->>DB: 검사·분석 저장 (UPLOAD_PENDING)
    UI->>W: 전송 예약(WorkManager)
    W->>DB: upload_id 생성·저장, 상태 UPLOADING (첫 요청 전)
    W->>S: POST /persons (Bearer)
    S-->>W: 2xx
    W->>DB: personSynced=true
    W->>S: POST /captures {upload_id, user_id, ...}
    S-->>W: 2xx
    W->>DB: metaSynced=true
    W->>S: POST /captures/{id}/image (X-Upload-Id, file=원본)
    S-->>W: 2xx
    W->>DB: imageSynced=true
    W->>S: POST /captures/{id}/analysis (X-Upload-Id)
    S-->>W: 2xx
    W->>DB: analysisSynced=true, 상태 SYNCED
```

## 2. 응답 유실 후 재시도(같은 단계·같은 upload_id)

```mermaid
sequenceDiagram
    autonumber
    participant W as CaptureUploader
    participant DB as Room
    participant S as Worker

    W->>S: POST /captures {upload_id=U}
    Note over S: 서버는 처리했지만 응답이 유실됨
    S--xW: (연결 끊김/timeout)
    W->>DB: metaSynced 는 false 로 유지, 상태 FAILED(일시 오류)
    Note over W: 앱 종료·재시작해도 DB 에 uploadId=U, 단계 상태가 남음
    W->>S: POST /captures {upload_id=U} (동일 payload)
    S-->>W: 2xx (같은 upload 의 재전송으로 처리)
    W->>DB: metaSynced=true → 이어서 image · analysis
```

## 3. 토큰 갱신(동시 401 은 1회로 합침)

```mermaid
sequenceDiagram
    autonumber
    participant A as 요청 A
    participant B as 요청 B
    participant M as ServerAuthSession(Mutex)
    participant S as Worker

    A->>S: 요청 (access-1)
    B->>S: 요청 (access-1)
    S-->>A: 401
    S-->>B: 401
    A->>M: renewAfterUnauthorized(access-1)
    B->>M: renewAfterUnauthorized(access-1)
    M->>S: POST /auth/refresh {refresh_token} (1회)
    alt 성공
        S-->>M: 새 access/refresh
        M-->>A: access-2
        M-->>B: access-2 (재갱신 없음)
    else 400/401/403 (영구 거부)
        M->>S: POST /auth/login → 새 토큰
    else 429/5xx/네트워크
        M-->>A: 오류 전달(세션 유지, 나중에 재시도)
    end
    A->>S: 같은 요청 재전송 (access-2)
```

## 4. 충돌·검토 접수(원본 보존, 우회 없음)

```mermaid
sequenceDiagram
    autonumber
    participant W as CaptureUploader
    participant DB as Room
    participant S as Worker

    W->>S: POST /captures {upload_id=U}
    alt 409 충돌
        S-->>W: 409
        W->>DB: 상태 CONFLICT (uploadId=U 유지, 원본 파일 보존)
        Note over W: 새 upload_id 로 우회하지 않고 자동 재전송도 하지 않음
    else 202 review_required
        S-->>W: 202 {review_required:true}
        W->>DB: 상태 REVIEW_RECEIVED (이후 단계 전송 중단)
        Note over W: 성공 완료도, 무한 재전송도 아님
    end
```
