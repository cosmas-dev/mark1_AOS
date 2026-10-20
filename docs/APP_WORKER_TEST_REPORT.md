# APP ↔ Worker 테스트 보고서

> **중요:** 아래 자동 테스트는 **모의 서버(MockWebServer)로 앱 쪽 동작을 검증**한 것이다. 서버 저장·D1/R2 반영은 검증하지 않았다.
> 실제 Worker 공동 시험은 합성 데이터 한 묶음을 정상 전송한 1회만 수행했다(아래 표 참고).

## 환경

- 날짜: 2026-10-13
- 앱: `com.cosmasbio.mark1` debug, versionName 1.0 (versionCode 1)
- 빌드: Gradle 8.13, Kotlin 2.0.21, JDK 17.0.16(Homebrew OpenJDK), compileSdk 36 / minSdk 27
- 모의 서버: `com.squareup.okhttp3:mockwebserver:4.12.0`(JVM 단위 테스트)
- 실기기: Samsung SM-G998N(Android 15)에서 앱 설치·마이그레이션·화면 확인만 수행(서버 통신 시험 아님)

## 실행 명령과 결과

```bash
./gradlew :app:testDebugUnitTest        # 26 tests (CaptureUploaderTest 24 + ContractFixtureTest 1 + ExampleUnitTest 1) → 모두 통과
./gradlew :app:assembleDebug            # 빌드 성공
```

## 합격 기준별 결과 (프롬프트 §6)

| 기준 | 테스트(`CaptureUploaderTest`) | 결과 |
|---|---|---|
| 정상 로그인·갱신, 동시 401 단일 refresh | `요청이_401이면_리프레시로_새_토큰을…`, `동시에_401을_받아도_리프레시는_한번만_한다` | 통과 |
| 만료·폐기·읽기전용/비활성 처리 | `리프레시가_영구_거부면…로그인한다`, `로그인이_거부되면_UNAUTHORIZED로_멈추고…`, `영구_실패_코드는_ACTION_REQUIRED…`(403 포함) | 통과 |
| 정상로그아웃 | 호출 경로 구현(`ServerAuthSession.logout`, 메뉴 > 로그아웃). **자동 테스트 없음** | 미실행 |
| PNG/JPEG 원본 해시, 동일 upload 연결 | `정상_전송은_네_단계를…같은_upload_id로_연결한다`, `이미지는_원본_바이트_그대로…`, fixture `04_image_request_info.json`(SHA-256 일치) | 통과(JPEG 별도 케이스는 MIME 분기만 코드 확인, 미테스트) |
| 응답 유실·timeout·오프라인 복귀·강제 종료 후 동일 ID/payload | `응답이_유실되면…같은_upload_id로_다시_보낸다`, `중간_단계_실패_뒤에는…이어서`, `서버에_연결할_수_없으면…`, `upload_id는_첫_요청_전에_저장된다` | 통과(저장 상태를 새 업로더에 넘기는 방식으로 재시작 모사, **OS 프로세스 강제 종료 실기기 시험은 미실행**) |
| 생략/null/false/0 보존, `result:null` 정상 | `값이_0_false_빈문자열이어도…`, `result_null_과_uninterpreted_응답도…`, `빈_본문이나_JSON이_아닌_2xx…` | 통과 |
| 202 검토 접수, 409 충돌에서 원본 보존·우회 없음 | `응답_202_검토접수는…`, `응답_409_충돌은…` | 통과 |
| 400/401/403/404/409/413/415/429/503 구분, 영구 실패 무한 retry 없음 | `오류_코드별로_재시도_가능성이_구분된다`, `영구_실패_코드는…`, `일시_오류_429_503은…`, `서버가_이미지_단계에서_404를…한번만` | 통과 |
| 계정 전환 시 타 검사자 큐 차단 | 대기 대상 선정 쿼리(`findPendingSync`: 소유자 일치 또는 미기록)로 구현. 본문 `user_id` 확인 테스트는 있으나 **DB 쿼리 자체의 자동 테스트 없음** | 부분 |
| Cookie 미첨부, 비밀정보 로그 없음 | 정상 전송 테스트가 `Cookie`/`Origin` 헤더 부재 확인. 로그는 코드 검토(상태 코드·종류만) | 통과 / 코드 검토 |
| 실제 Worker 공동 시험 | `LiveWorkerSmokeTest`(`LIVE_SMOKE=1`) — 로그인→②③④⑤→로그아웃 한 묶음, 모두 200, 앱 상태 SYNCED/서버 COMPLETE. 호환성 문서 §8 참고 | 통과(1회, 합성 데이터) |
| 웹 수신함→원본 대조→등록 | — | **미실행**(Worker/웹 담당자와 별도 확인 필요) |
| 실서버 멱등 재전송·409/202·리프레시 성공·비어드민 권한 | — | **미실행**(대시보드에 시험 기록이 남아 협의 후 진행) |

## 기기에서 수동 확인한 것

- DB 마이그레이션 v3→v4: 이전 버전으로 만든 DB 위에 설치해 앱이 오류 없이 열리고, 기존 검사가 "전송 완료"로 표시됨(진단 리포트 화면).
- 전송 상태 줄과 "다시 시도" 문구 렌더링.
- **미실행:** Room 마이그레이션 계측 테스트(스키마 export 가 꺼져 있음), 오프라인→복귀, 비행기 모드, 앱 강제 종료 후 재전송, 로그아웃 서버 호출.

## 증거 경로

- 테스트 소스: `app/src/test/java/com/cosmasbio/mark1/data/sync/`
- 리포트: `app/build/reports/tests/testDebugUnitTest/index.html`, `app/build/test-results/testDebugUnitTest/`
- 실제 직렬화기 fixture: `docs/fixtures/` (`ContractFixtureTest` 가 생성)
