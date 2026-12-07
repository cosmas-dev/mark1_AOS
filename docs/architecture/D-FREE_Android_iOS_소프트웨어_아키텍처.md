# D-FREE Android·iOS 소프트웨어 아키텍처

작성일: 2026-12-03  
문서 버전: 1.0  
대상: COSMAS D-FREE / MARK1 모바일 앱과 리더기·대시보드 연동

## 1. 문서 목적과 작성 기준

이 문서는 Android와 iOS 앱의 전체 구조, 기술 스택, 주요 모듈, 데이터 저장·처리 흐름, 외부 API 연동 및 플랫폼 간 기능 일치 목표를 정리한다.

**공통 기능의 기준은 현재 Android 코드로 삼고, iOS에서 확인되지 않거나 차이가 있는 기능은 동일 기능을 구현하기 위한 목표 구조로 명시한다.** 목표를 이미 구현된 기능으로 취급하지 않는다.

| 구분 | 의미 |
| --- | --- |
| 현재 구현 | 제공된 로컬 소스에서 확인한 코드 및 설정 |
| 공통 목표 | 양 플랫폼이 동일하게 제공해야 하는 기능과 데이터 계약 |
| 보완 필요 | 현재 소스와 공통 목표 사이의 차이 |
| 확인 범위 밖 | Worker·웹 내부 구현, 실제 배포 설정, 이번 작업에서 수행하지 않은 실기기 검증 |

검토한 프로젝트:

- Android: `/Users/siwoo/AndroidStudioProjects/mark1_native`
- iOS: `/Users/siwoo/Desktop/mark1_iOS`

빌드 설정과 실제 호출 코드를 우선 근거로 사용했다. Android 루트 README의 과거 FastAPI/PostgreSQL/MinIO 구성이나 에뮬레이터용 서버 주소는 현재 Worker 연동의 구현 근거로 사용하지 않았다. 이번 작업은 소스 검토와 문서 작성이며, 앱 수정·빌드·실기기 전송·운영 서버 검증은 수행하지 않았다. 비밀번호·토큰·API 키 값은 문서에 포함하지 않는다.

## 2. 시스템 개요와 경계

앱은 COSMAS 리더기에서 검사 이미지를 받아 기기 내부에서 분석하고, 대상자·검사·원본 이미지·분석값을 로컬에 먼저 보관한다. 별도로 워터마크 결과 이미지를 생성하고, 인증된 서버 API를 통해 전송한다. 대시보드는 수신·검토·검사 등록을 담당하는 별도 시스템이다.

```mermaid
flowchart LR
    R["COSMAS 리더기\nWi-Fi AP / 카메라"]
    subgraph MOBILE["모바일 앱: Android / iOS"]
        UI["화면·입력·검사 진행"]
        VM["상태 및 업무 흐름 조정"]
        DEV["Wi-Fi / TCP 통신"]
        AN["이미지 분석"]
        LOC["등록 시 위치 조회"]
        DB[("대상자·검사·분석·전송 상태")]
        FILE["원본 / 워터마크 PNG"]
        INTEGRITY["일련번호 / payload / SHA-256"]
        SYNC["인증 / 업로드 / 재시도"]
        UI --> VM
        VM --> DEV
        DEV --> AN
        AN --> DB
        DEV --> FILE
        LOC --> VM
        VM --> DB
        DB --> INTEGRITY
        FILE --> INTEGRITY
        INTEGRITY --> FILE
        DB --> SYNC
        FILE --> SYNC
    end
    R <-->|"로컬 TCP 192.168.0.1:9191"| DEV
    SYNC -->|"HTTPS + Bearer / JSON·multipart"| API["Worker API /api/v1"]
    API --> WEB["웹 수신함 / 검토 / Screening queue"]
```

### 책임 분리

| 영역 | 책임 |
| --- | --- |
| 리더기 | 조명·촬영·이미지 반환·장치 정보 및 설정 |
| 모바일 앱 | 대상자 입력, 위치 취득, 이미지 수신·분석, 로컬 저장, 결과 이미지 생성, API 전송 |
| Worker API | 인증, 수신 데이터 검증, 이미지·분석 접수, 상태·영수증 반환 |
| 웹 대시보드 | 수신 데이터 표시, 검토 및 검사 등록, 등록된 검사 조회 |

Worker의 저장소 종류·DB 스키마·실제 자동 등록 로직은 모바일 코드로 확정할 수 없다. 본 문서는 모바일이 사용하는 계약까지만 기술한다.

## 3. 기술 스택

### 3.1 Android 현재 구성

| 영역 | 사용 기술 / 설정 |
| --- | --- |
| 앱 형태 | Kotlin 기반 네이티브 Android, 단일 `:app` 모듈 |
| 언어·빌드 | Kotlin 2.0.21, Android Gradle Plugin 8.13.2, Gradle 8.13, JVM target 11 |
| 지원 OS | minSdk 27, compileSdk 36, targetSdk 36 |
| UI | Jetpack Compose, Material 3, Navigation Compose 2.8.0, Pretendard |
| 상태·비동기 | ViewModel, StateFlow / SharedFlow, Kotlin Coroutines |
| 로컬 DB | Room 2.6.1 + SQLite, KSP, DB schema version 9 |
| 서버 통신 | Retrofit 2.11.0, OkHttp 4.12.0, kotlinx.serialization 1.7.3 |
| 동기화 작업 | WorkManager 2.9.1, CoroutineWorker |
| 리더기 연결 | ConnectivityManager, WifiNetworkSpecifier, Network별 Socket |
| LFA 분석 | C++17 / OpenCV / JNI, CMake 최소 버전 3.22.1, `libivd_analyzer` |
| 4-spot 실험 경로 | debug 전용 LiteRT 2.3.2, INT8 `.tflite` 모델 |
| 등록 위치 | Android LocationManager / LocationManagerCompat + Geocoder |
| 주변 병원 | Naver Map SDK 3.24.0, Map Compose 1.9.0, Naver 지역 검색 API; 별도 위치 기능에 Play services location 의존성 포함 |
| 인증정보 보호 | Android Keystore, AES-GCM, 생체인증 API, PBKDF2-HMAC-SHA256 |
| 테스트 | JUnit, MockWebServer, Android instrumentation, Compose UI test |

현재 네이티브 빌드의 ABI 필터는 `arm64-v8a`이다. OpenCV는 `OpenCV_DIR`로 외부 SDK 위치를 지정하므로, 이 문서에서 특정 OpenCV 배포 버전을 임의로 고정하지 않는다. [A01, A03, A09]

### 3.2 iOS 현재 구성과 공통 목표

| 영역 | 현재 구현 | Android와 맞출 목표 |
| --- | --- | --- |
| 앱·언어 | Swift 네이티브 앱, Swift 언어 모드 5.0 | 유지 |
| 최소 OS·기기 | iOS 17.0, iPhone, 세로 화면, Catalyst 미지원 설정 | 현재 제품 범위 유지 |
| 프로젝트 | Xcode 프로젝트 및 XcodeGen용 `project.yml` | 서명·권한·빌드 설정 일관화 |
| UI·상태 | SwiftUI, Observation, `@MainActor @Observable AppModel` | Android와 화면 순서·상태 의미 일치 |
| 비동기 | async/await, Task, actor | 취소·재시도·다중 요청 처리 강화 |
| DB | SQLite3 직접 사용, `ExamStore`, schema version 3 | 위치·전송 snapshot 등 Android 데이터 계약 반영 |
| HTTP | URLSession, `Mark1API` actor | 동일 API·요청값·응답 검증 |
| 리더기 | Network.framework `NWConnection`, NetworkExtension `NEHotspotConfiguration` | 실제 서명 entitlement와 실기기 연결 검증 |
| LFA 분석 | Swift `StripAnalyzer`, CoreGraphics / ImageIO | Android OpenCV 결과와 수치 비교 검증 |
| 4-spot | 모델·추론 런타임 연결 미확인 | 동일 모델 및 전처리·출력 계약 구현 후 검증 |
| 위치 | 주변 병원용 CoreLocation 구현 있음 | 등록 화면 위치 취득·저장·전송은 추가 필요 |
| 지도·검색 | MapKit / MKLocalSearch | 기능 목적은 같게 유지; 검색 제공자는 플랫폼별로 다름 |
| 보안 | Keychain, LocalAuthentication, CryptoKit, CommonCrypto | 계정별 데이터·전송 분리 보완 |
| 동기화 | 앱 실행 중 Task 기반 `SyncCoordinator` | 영속 큐, 재개, backoff, 적절한 iOS 백그라운드 연동 설계 |

Swift 5.0은 프로젝트에 설정된 **언어 모드**이며 설치된 Xcode 컴파일러 버전을 의미하지 않는다. 현재 프로젝트 설정에서 별도 외부 패키지 의존성 선언은 확인되지 않았다. [I01–I08]

## 4. 앱 내부 아키텍처

### 4.1 공통 계층

```text
Presentation: 화면 / 입력 / 내비게이션 / 진행 상태
    ↓ 사용자 이벤트                  ↑ 상태·결과
Application: 검사 흐름 / 인증 / 대상자 관리 / 전송 요청
    ↓
Data & Services: 저장소 / 장치 통신 / 분석 / 위치 / 무결성 / 동기화
    ↓
Platform: DB / 파일 / 네트워크 / 보안 저장소 / OS 권한
```

두 앱 모두 UI 상태를 중심 모델이 조정하는 MVVM 계열 구조이다. 다만 독립된 domain 모듈이나 완전히 분리된 Clean Architecture가 구현되어 있는 것은 아니다. Android는 ViewModel 안에서 여러 서비스를 생성·조정하고, iOS는 AppModel 및 비교적 큰 Core 파일에 책임이 모여 있다.

### 4.2 주요 구성요소 대응

| 책임 | Android | iOS 현재 대응 |
| --- | --- | --- |
| 시작점 | `MainActivity`, `Mark1App` | `Mark1App`, `RootView` |
| 화면 이동 | Navigation Compose `NavHost` | `AppRoute`, `AppModel.backStack`, `routeView` |
| 화면 상태·검사 진행 | `Mark1ViewModel` | `AppModel` |
| 대상자·검사 저장 | `ExamRepository`, Room DAO | `ExamStore` |
| 로컬 계정 | `AuthRepository` | `ExamStore`의 계정 저장·조회 |
| Wi-Fi 연결 | `CosmasWifiConnector` | `CosmasWifiConnector` |
| 장치 통신 | `Mark1DeviceManager`, `GistFlutterCaptureClient` | `Mark1DeviceClient`, `FrameCodec` |
| 선형 분석 | `IvdAnalyzerRepository` → `NativeIvdAnalyzer` | `StripAnalyzer` |
| 워터마크·일련번호 | `data/integrity/*` | `ExamStore.swift` 내 대응 타입들 |
| 서버 API | `Mark1Api`, `ApiClient` | `Mark1API` |
| 토큰 관리 | `ServerCredentialStore`, `ServerAuthSession` | `AuthSession`, `ServerAuthSession`, `KeychainStore` |
| 단계별 업로드 | `CaptureUploader`, `UploadSnapshot` | `Mark1API.uploadDual`; 전체 요청 snapshot은 미구현 |
| 전송 예약 | `SyncWorker`, `UploadBatch`, `SyncThrottle` | `SyncCoordinator` |
| 등록 위치 | `RegistrationLocationProvider`, `RegistrationLocationSection` | 대응 구현 추가 필요 |

`GistFlutterCaptureClient`와 `startFlutterStyleCapture`는 과거 흐름을 반영한 이름이다. 현재 앱에 Flutter 런타임이 들어 있다는 의미는 아니다. [A02–A08, I02–I06]

### 4.3 사용자 화면 흐름

일반 흐름은 다음과 같다. 개발·시연 빌드에서는 로그인이나 장치 연결을 건너뛸 수 있다.

```mermaid
flowchart TD
    A["인트로 / 로그인"] --> B["홈"]
    B --> C["리더기 연결"]
    C --> D["대상자 목록"]
    D --> E["신규 등록 / 정보 수정"]
    E --> D
    D --> F["대상자 선택 / 촬영"]
    F --> G["분석 / 검사 데이터 저장"]
    G --> H["결과 Summary / Details"]
    H --> I["Control Center / Post-Test Action"]
    I --> J["Saved / 검사 기록"]
```

검사 데이터의 로컬 저장과 동기화 예약은 촬영·분석 완료 흐름에서 발생한다. 따라서 UI의 `Save Test Record` 버튼을 누른 시점만이 최초 DB 저장 시점은 아니다. 현재 양 플랫폼 모두 조치 유형·메모를 검사와 함께 영속 저장·전송하는 연결은 TODO이므로, 해당 화면의 존재를 조치 데이터 연동 완료로 해석하지 않는다. [A02, I02, I07]

## 5. 리더기 연결과 이미지 수신

### 5.1 통신 계약

| 항목 | 현재 코드 값 / 방식 |
| --- | --- |
| Wi-Fi SSID | `COSMAS` |
| 리더기 주소 | `192.168.0.1:9191` |
| 전송 계층 | 로컬 TCP Socket |
| 명령 형식 | `header`, `body.CMD`, `body.DATA`를 가진 JSON + 개행 |
| 제어 명령 예 | `DEV_INFO`, `BL_CTRL`, `CAM_CTRL`, `IMG_TRANS_CROP` |
| 기본 제한 | 연결·일반 읽기 4초, 이미지 읽기 15초, 촬영 완료 대기 10초 |
| 프레임 최대 크기 | 50 MiB; 서버 이미지 업로드 한도와는 별개 |
| 이미지 형식 | JPEG / PNG 시그니처 확인 |

대표 촬영 순서:

1. 리더기 네트워크에 연결하고 TCP 연결을 확보한다.
2. `B001 / BL_CTRL / 1`로 조명을 켠다.
3. `B001 / CAM_CTRL / 1`을 보내고 촬영 완료 `DONE`을 기다린다.
4. `B001 / IMG_TRANS_CROP / 1`로 이미지를 요청한다.
5. 길이 헤더를 읽고 본문 전체를 수신한 뒤 이미지 형식을 확인한다.
6. 원본을 앱 내부 파일로 저장하고 SHA-256을 계산한다.

수신기는 펌웨어별 길이 형식을 처리한다: `[uint32=4][uint32=N]` 형태, 중첩 길이값이 포함된 형태, little-endian uint64 길이, uint32 길이와 선행 본문 바이트가 섞인 형태. 부분 수신·타임아웃·취소를 고려해야 한다. [A03, I03]

### 5.2 플랫폼별 네트워크 처리

- **Android:** 요청으로 확보한 `Network`의 `socketFactory`를 사용해 리더기 소켓을 특정 Wi-Fi에 연결한다. 서버 업로드는 별도 OkHttp 통신이다. WorkManager의 `CONNECTED`는 인터넷 실제 도달성을 보장하지 않으므로, 인터넷 없는 리더기 Wi-Fi에서는 업로드 실패·대기를 처리해야 한다.
- **iOS:** `NEHotspotConfiguration(joinOnce: true)`와 `NWConnection` 코드가 있다. 현재 `mark1.entitlements`는 빈 딕셔너리이므로 자동 Wi-Fi 가입 및 SSID 확인 관련 capability가 준비되었다고 볼 수 없다. 앱의 로컬 네트워크·위치 사용 설명은 Info.plist에 존재한다.
- 리더기 연결 성공과 인터넷 서버 연결 성공은 서로 다른 상태로 관리한다. iOS의 Wi-Fi 가입과 네트워크 선택은 OS 제약을 따르므로 Android 코드를 그대로 대체할 수 없다.

## 6. 이미지 분석 아키텍처

### 6.1 기존 LFA C/T 선 분석 — 현재 기본 실촬영 경로

```mermaid
flowchart LR
    IMG["원본 이미지"] --> ROI["검사 창 ROI 탐지 / 여백 적용"]
    ROI --> CH["그레이·컬러 신호\n중앙 열 / 행 평균"]
    CH --> BASE["중앙값 baseline 제거"]
    BASE --> NOISE["MAD 잡음 추정"]
    NOISE --> SMOOTH["Savitzky–Golay 평활화"]
    SMOOTH --> PEAK["피크 탐지 / C·T 위치·SNR"]
    PEAK --> REPORT["검출·약신호·분할 검사\nAnalysisReport / raw JSON"]
```

Android는 Kotlin → JNI → C++ OpenCV 경로로 수행한다. iOS는 같은 처리 목적을 Swift 픽셀·수치 연산으로 이식했다. UI가 멈추지 않도록 Android는 계산 dispatcher, iOS는 `Task.detached`에서 분석을 수행한다.

주요 출력은 이미지 크기, ROI, 선택 채널, 잡음 크기, C/T 위치·SNR, `tDetected`, `tWeak`, `h1SplitValid`, 피크 간격·개수 및 원시 JSON이다. 현재 설정의 일반 T 신호 검출 기준은 SNR 3.0, 약신호 기준은 2.0이며 단일 피크의 재탐색 분기도 존재한다.

이 경로는 **전통적 영상처리·신호분석**이며 TFLite 추론 경로와 별개다. 검출 플래그 자체를 곧바로 마약 양성/음성이나 농도값으로 동일시해서는 안 된다. 검사 방식·키트별 해석 규칙과 농도 보정은 별도의 계약이 필요하다.

**iOS 수치 일치 보완:** ROI 탐색이 Android OpenCV contour와 iOS 연결 성분 탐색으로 다르다. 또한 Android는 T 피크가 없는 경우에도 첫 분석 채널을 보존하도록 되어 있으나, 현재 iOS의 `snr > bestSNR`만으로 선택하는 분기는 모든 T 피크가 없을 때 빈 선택 결과가 남을 수 있다. 동일 입력 이미지로 ROI·C/T 위치·SNR·검출 상태를 비교해야 한다. [A04, I04]

### 6.2 4-spot 모델 경로 — 현재 debug 전용

Android `DotPresenceAnalyzer`에서 확인한 구조:

- 입력 기준: 정렬된 820×768 이미지.
- LC / LT / RC / RT 네 위치에서 96×96 RGB 패치를 추출한다.
- debug assets의 `dot/selected_int8.tflite`를 사용한다.
- 입력 양자화 → LiteRT CPU 추론 → presence 출력 역양자화 → sigmoid 점수 계산.
- 현재 점수 기준은 약 `0.93405624`이며, 모델 출력 중 검증된 presence tensor를 사용한다. center tensor를 이용한 자동 위치 보정은 이 코드의 동작이 아니다.
- 에뮬레이터 전용으로 같은 모델을 InterpreterApi / XNNPACK 비활성 경로에서 실행하는 분기가 있다.

**활성 상태:** `Mark1ViewModel`의 `captureDemoDots` import·호출은 현재 주석 처리되어 있다. 일반 실촬영 경로는 LFA 분석을 사용한다. 따라서 “현재 앱의 모든 검사가 4-spot AI로 처리된다”라고 기술할 수 없다. iOS에는 대응 모델 파일·런타임 연결을 확인하지 못했다. 공통 목표는 동일 모델·패치 좌표·양자화·출력 해석·검증 데이터셋을 사용한 후 명시적으로 검사 경로를 연결하는 것이다. [A09]

### 6.3 화면 표시값과 분석값

현재 Android `ReportResultScreen`과 iOS `ResultScreens`의 마리화나 `0.3 ng/mL`, 펜타닐 `21.5 ng/mL` 카드 값은 고정 문자열이다. 실제 분석 DTO 및 원시 JSON과 별도이다. 제품화 시에는 검사별 결과 모델에서 카드값·판정·상세값을 일관되게 공급해야 하며, 이 문서에서는 해당 고정값을 추론 결과 또는 정량 성능으로 설명하지 않는다. [A02, I07]

## 7. 데이터 모델과 로컬 저장

### 7.1 논리 모델

```mermaid
erDiagram
    PERSON ||--o{ CAPTURE : "검사 대상"
    CAPTURE ||--o| ANALYSIS : "분석 결과"
    CAPTURE ||--o| RESULT_IMAGE : "결과 PNG와 payload"
    CAPTURE ||--o| UPLOAD_SNAPSHOT : "고정된 전송 요청"
    ISSUER ||--o{ CAPTURE : "결과 일련번호 발급"
```

이 도식은 논리 관계다. `RESULT_IMAGE`와 `UPLOAD_SNAPSHOT`은 현재 Android에서 독립 테이블이 아니라 `captures` 컬럼 및 파일로 저장되며, iOS의 전체 upload snapshot은 추가 대상이다.

| 모델 | 주요 데이터 | 저장 목적 |
| --- | --- | --- |
| Person | `personId`, 이름, 생년월일, 이메일, 전화번호, 소속, 등록 시각, 등록 위치 | 등록 대상자 재사용·조회 |
| Capture | `captureId`, 대상자, 장치, 촬영 시각, 원본 경로·해시, 소유 계정 | 검사 단위 식별 |
| Analysis | ROI, 채널, 잡음, C/T 위치·SNR·검출, 피크 정보, raw JSON | 분석 증적과 재조회 |
| Result | 결과 생성 상태, 결과 파일·해시, serial, issuer, sequence, canonical payload | 원본과 결과 연결·무결성 |
| Upload | `uploadId`, 단계별 성공 여부, 서버 상태·영수증·오류, snapshot | 중단 복구·중복 방지 |
| Account | 계정 ID, 정규화 이메일, salt·비밀번호 해시, 로그인 이력 | 로컬 로그인 |
| Serial counter | 설치 발급자 ID별 마지막 sequence | 결과 일련번호 발급 |

Android는 Room schema v9이며 순차 migration을 등록한다. iOS는 `mark1-store.sqlite`의 SQLite schema v3, 설정·최근 이메일 테이블, 기존 JSON 저장소 이관 코드가 있다. 앱 내부 원본·결과 파일과 DB 메타데이터는 별도로 저장한다. [A05, I05]

### 7.2 주요 식별자의 의미

| 식별자 | 의미 / 규칙 |
| --- | --- |
| `person_id` | 검사 대상자 식별자. 로그인 계정 ID와 다르다. |
| `user_id` / `ownerUserId` | 검사·전송을 수행하는 로그인 계정 |
| `capture_id` | 한 검사·촬영 기록의 UUID |
| `upload_id` | 같은 전송 묶음의 재시도에서 유지하는 UUID |
| `result_serial` | `DF-{발급자 UUID의 하이픈 제거 소문자 32자리}-{최소 5자리 sequence}` |
| `receipt_id` | 서버가 반환하는 접수 추적 식별자 |
| 웹 검사 ID / case number | 웹 등록 단계의 별도 업무 식별자. `capture_id`나 serial을 임의로 대입하지 않는다. |

`result_sequence`는 큰 정수 손실을 피하도록 API·payload에서 10진 문자열로 표현한다. 신규 재시도를 할 때 새 upload ID나 새 결과 serial을 발급해 충돌을 우회하지 않는다.

## 8. 등록 위치 데이터

### Android 현재 흐름

등록 화면 진입 → 위치 권한 확인 → OS 현재 위치 조회 → 역지오코딩 → 지역명 표시 → 대상자와 함께 저장 → `/persons` 요청에 포함.

- `RegistrationLocation`은 `regionName`, `latitude`, `longitude`, `accuracyMeters`, `capturedAt`을 갖는다.
- 등록 당시 **휴대전화의 위치**이며 대상자의 거주지로 간주하지 않는다.
- 화면에는 지역명만 보여주고 좌표는 내부 데이터로 보관한다.
- 위치 조회는 전경 단발 요청이다. 별도 지도 SDK·지도 API 키·백그라운드 추적을 요구하지 않는다.
- 현재 코드의 위치 요청 제한은 15초, 역지오코딩 제한은 6초이며 120초 이내 fix를 확인한다.
- 지역명 변환이 실패해도 확보한 좌표는 보관할 수 있다. 권한 거부·위치 꺼짐·조회 실패는 구분한다.

**실제 전송 필드명은 `region_name`, `latitude`, `longitude`이다.** 현재 Android `PersonCreateDto`에는 `location_name`, `country`, `county` 필드가 없다. `accuracyMeters`와 위치 취득 시각은 로컬 모델에 있지만 현재 `/persons` DTO에는 포함되지 않는다. 웹 내부에서 `location_name`을 사용한다면 Worker의 명시적인 매핑이 필요하다. 지역 문자열에서 행정구역 ID를 임의로 추정하지 않는다.

### iOS 동일 기능 목표

등록용 CoreLocation 단발 조회와 역지오코딩, 등록 UI 상태, Person·SQLite 컬럼, `/persons` 세 필드 전송을 추가한다. 기존 주변 병원용 위치 조회가 존재한다는 사실만으로 등록 위치 연동이 완료된 것은 아니다. [A08, I05, I08]

## 9. 결과 이미지와 무결성

### 생성 흐름

1. 원본 파일의 실제 SHA-256을 확인한다.
2. 설치 발급자 ID와 DB sequence로 `result_serial`을 예약한다.
3. `schemaVersion=2`, `rendererVersion=1` payload를 생성하고 원문 문자열과 hash를 보존한다.
4. 원본을 유지한 채 워터마크 결과 PNG를 별도 파일로 생성한다.
5. 완성된 PNG의 SHA-256을 저장하고 `ResultStatus.READY`로 전환한다.
6. 전송 전에 원본·결과·payload와 검사 식별자가 서로 일치하는지 확인한다.

Android는 `results/{captureId}_result.png`에 결과를 만들며 임시 파일 후 atomic move를 사용한다. 생성 완료 이후에는 파일을 검증하고 재사용한다. `ResultStatus`는 `LEGACY / PENDING / FAILED / READY`로, 서버 동기화 상태와 독립적이다. iOS에도 대응 processor·watermarker·serial 구현이 있다. [A07, I05]

payload는 촬영 시각·표시 시간대·원본 해시·장치/검사 표시값·C/T 분석 정보를 포함한다. 플랫폼별 JSON 키 순서와 null 표현이 동일하지 않을 수 있으므로, 수신측은 전달된 `payload_canonical`의 실제 UTF-8 바이트를 기준으로 hash를 검증해야 한다. 파싱 후 임의로 재직렬화한 문자열을 원본 대신 사용하지 않는다.

SHA-256과 워터마크는 데이터 연결 및 변경 탐지 수단이다. 현재 구현을 비밀키 기반 전자서명이나 서버가 보증한 검사 판정으로 설명하지 않는다.

## 10. 외부 API 및 대시보드 연동

### 10.1 서버 주소와 인증

- 기본 승인 원격 주소: `https://d-free.cosmasbio.co`
- API prefix: `/api/v1`
- 앱에는 base 주소를 도메인까지만 설정하고 API 구현에서 경로를 붙인다.
- 현재 클라이언트 승인 목록은 해당 HTTPS 도메인과 `localhost` / `127.0.0.1`이다.
- 휴대전화에서 `localhost`는 휴대전화 자신을 의미한다. 로컬 개발 서버 사용에는 별도 연결 구성이 필요하다.
- 인증: 로그인 후 받은 `access_token`을 `Authorization: Bearer …`로 전달한다. 웹 세션 쿠키와 같은 인증 체계라고 가정하지 않는다.
- 401 발생 시 토큰 갱신 후 해당 요청을 한 번 재시도한다. 갱신이 영구 거부된 경우 저장된 자격 증명 재로그인 경로가 있다.

Android API timeout은 연결 15초 / 읽기 60초 / 쓰기 120초이며, iOS URLRequest timeout은 60초이다. [A06, I06]

### 10.2 모바일이 사용하는 API

아래 경로는 모두 `/api/v1` 기준이다. 일반 요청은 JSON, 이미지 요청은 `multipart/form-data`의 `file` part이다.

| 메서드·경로 | 역할 | 주요 요청·응답 |
| --- | --- | --- |
| `POST /auth/login` | 인증 | `user_id`, `password` → access/refresh token, 만료 정보 |
| `POST /auth/refresh` | 토큰 갱신 | `refresh_token` → 새 token |
| `POST /auth/logout` | 서버 세션 종료 요청 | Bearer; Android는 별도 body 없음, iOS는 빈 JSON |
| `GET /capabilities` | 업로드 계약 확인 | `supported_contracts`, `max_image_bytes` |
| `POST /persons` | 대상자 정보 접수 | `person_id`, 이름·생년월일·연락처·소속, Android 위치 세 필드 |
| `POST /captures` | 검사 메타데이터 접수 | capture/upload/user/person/device ID, 촬영 시각, 해시·계약·결과 payload |
| `POST /captures/{captureId}/image` | 원본 이미지 접수 | 이미지 파일, `X-Upload-Id` |
| `POST /captures/{captureId}/result-image` | 워터마크 결과 이미지 접수 | 결과 PNG, `X-Upload-Id` |
| `POST /captures/{captureId}/analysis` | 분석 접수·묶음 완료 확인 | 분석 JSON, `X-Upload-Id`; `sync_status`, `interpretation_status`, `receipt_id` |

Android 현재 전송 매핑은 `test_type=THC_FENTANYL`, `device_id=DFREE-READER-001`을 사용한다. 검사 설명이 비어 있으면 `THC, FYL`을 사용한다. 이는 현재 코드의 서버용 고정 매핑이며 실제 장치별 ID 발급 체계가 완성됐다는 의미는 아니다. iOS는 현재 `record.testType`과 `record.deviceId`를 사용하므로 같은 계약으로 맞출 필요가 있다.

### 10.3 dual-image-v2 전송 순서

아래는 Android 기준 공통 목표이다. iOS에도 두 장 전송은 있으나 snapshot 및 재시도 보완은 13절을 따른다.

```mermaid
sequenceDiagram
    participant APP as 모바일 앱
    participant DB as 로컬 DB·파일
    participant API as Worker API
    APP->>DB: 검사·분석·원본 저장
    APP->>DB: 결과 serial·payload·PNG 저장
    APP->>DB: upload_id 및 요청 snapshot 고정
    APP->>API: 로그인/갱신 → Bearer 확보
    APP->>API: GET /capabilities
    API-->>APP: dual-image-v2 지원·파일 제한
    APP->>API: POST /persons
    APP->>API: POST /captures
    APP->>API: POST /captures/{id}/image + X-Upload-Id
    API-->>APP: 원본 ID·해시·역할·검증 결과
    APP->>DB: 원본 단계 성공 저장
    APP->>API: POST /captures/{id}/result-image + X-Upload-Id
    API-->>APP: 결과 ID·해시·serial·검증 결과
    APP->>DB: 결과 이미지 단계 성공 저장
    APP->>API: POST /captures/{id}/analysis + X-Upload-Id
    API-->>APP: COMPLETE 또는 검토 필요 / 오류
    APP->>DB: 동기화 상태·영수증 저장
```

지원 계약이 없으면 임의로 다른 계약으로 강등하지 않고 보류하는 것이 신규 두 장 전송의 원칙이다. 앱의 두 장 전송 한도는 서버 `max_image_bytes`와 10 MiB 중 작은 값으로 각 파일을 검사한다.

이미지 응답에서는 `capture_id`, `upload_id`, `image_role`, `integrity_status=VERIFIED`, 해당 파일의 `image_sha256`, `image_received=true`를 확인한다. **워터마크 결과에는 일치하는 `result_serial`이 필수**다. 현재 원본 응답에서는 serial 생략을 허용하되, 반환됐다면 반드시 일치해야 한다. 두 이미지의 접수가 검증된 후에 분석 전송으로 진행한다. 과거 단일 이미지 응답 이슈와 현재 dual-image-v2 조건을 혼동하지 않는다.

`/analysis`가 `COMPLETE`를 확인하고 각 단계가 충족돼야 두 장 전송을 `SYNCED`로 기록한다. [A06, I06]

### 10.4 전송 완료와 Screening queue 등록

다음 세 가지는 별개다.

1. **로컬 저장 완료:** 휴대전화에 검사와 파일이 저장됨.
2. **전송 완료:** 서버가 해당 이미지·분석 묶음을 `COMPLETE`로 확인함.
3. **웹 검사 등록·판독:** 웹 검사 record 생성 및 별도 판독 상태가 확정됨.

현재 검토한 모바일 일반 API 구현에는 웹 import/register 호출이 없다. 따라서 앱의 `SYNCED`만으로 Screening queue 자동 등록을 보장할 수 없다. Worker가 수신 완료 후 자동 등록하도록 배포되었는지는 서버·웹 소스와 실제 등록 응답으로 별도 확인해야 한다. 웹 등록에 필요한 대상자·사건·행정구역 정보와 위치 저장도 서버 계약에 포함되어야 한다.

앱의 관리자 화면 열기는 별도 브라우저 이동이다. 현재 Android `ADMIN_CONSOLE_URL`과 iOS `adminConsoleURL`은 `https://cosmas-d-free-investigation.kordokrip.workers.dev/`를 가리킨다. API의 승인 도메인 및 사용자가 사용하는 `https://d-free.cosmasbio.co/positive`와는 설정이 다르므로 최종 운영 주소를 정해 일치시키는 보완이 필요하다. [A10, I07]

## 11. 동기화·장애 복구

### 11.1 상태 모델

| 상태 | 의미 | 기본 처리 목표 |
| --- | --- | --- |
| `LOCAL` | 로컬 저장 완료 | 전송 조건 충족 시 큐에 포함 |
| `UPLOAD_PENDING` | 전송 대기 | 네트워크·인증 준비 후 실행 |
| `UPLOADING` | 단계별 전송 중 | 성공한 단계 저장, 중단 후 재개 |
| `SYNCED` | 서버가 묶음 전송 완료 확인 | 웹 등록·판독 완료와 구분 |
| `FAILED` | 일시적 실패 | 같은 upload ID로 재시도 |
| `ACTION_REQUIRED` | 인증·계약·데이터 등에 조치 필요 | 자동 반복 중단, 원인 표시 |
| `REVIEW_RECEIVED` | 서버가 검토 대상으로 접수 | 완료나 일반 실패로 표시하지 않음 |
| `CONFLICT` | 같은 전송 ID에 데이터 충돌 | 원본 보존, 새 ID 우회 금지 |

위 값은 의미 대응이며 iOS enum의 저장 문자열은 `uploadPending`, `reviewReceived`처럼 Android 대문자 값과 다르다. 각 플랫폼 DB 문자열을 외부 API 값으로 그대로 쓰지 않는다.

### 11.2 Android 현재 구현

- `UploadSnapshot`에 대상자·검사 메타데이터·분석 JSON을 최초 요청 전에 저장하고 재시도 때 같은 문자열을 전송한다.
- `personSynced`, `metaSynced`, `imageSynced`, `resultImageSynced`, `analysisSynced`를 단계별 저장한다. 응답 유실 시 같은 ID와 내용을 다시 보내며 서버의 멱등 처리가 필요하다.
- 신규 결과는 로그인 계정과 소유 계정이 일치해야 전송한다. 일부 legacy 데이터에는 소유 계정이 없는 기록을 다루는 호환 분기가 있다.
- WorkManager는 네트워크 연결 제약과 30초 시작 지수 backoff를 사용한다. 실제 실행 시점은 OS 스케줄러에 따른다.
- 네트워크 오류·408·425·429·5xx는 일시 실패로 분류한다. `Retry-After`와 제한 상태는 `SyncThrottle`이 처리한다.
- 409는 충돌, 일반 4xx와 계약 불일치는 조치 필요로 분리한다. `503 LOCAL_ONLY`는 주소 설정 문제로 별도 분류한다.
- 검토 필요 응답에서는 자동 진행을 멈춘다. 현재 `/persons` 단계는 검토 분기를 별도로 적용하지 않는 경로가 있어 해당 API의 허용 응답 의미를 서버와 확인해야 한다.
- 과거 일부 전송된 기록에 snapshot이 없으면 새 내용으로 재구성하지 않고 확인이 필요한 상태로 보존한다.

### 11.3 iOS 목표와 현재 차이

현재 `SyncCoordinator`는 로그인·검사 완료·수동 재시도 시 앱 내부 Task를 실행한다. WorkManager에 대응하는 영속 백그라운드 실행·네트워크 복귀 감지·지수 backoff 스케줄러는 확인되지 않는다. 목표는 SQLite 큐를 기준으로 앱 재실행 시 복구하고, 적합한 background URLSession/BGTask 연동을 설계하는 것이다. iOS에서 앱이 종료되어도 즉시·무제한으로 실행된다고 보장해서는 안 된다.

현재 iOS는 전체 요청 snapshot을 고정하지 않으며, 실패 처리에서 처음 읽은 record로 이미 성공한 단계 정보를 덮어쓸 가능성이 있다. 계정별 pending 필터와 서버 계약 오류 분류도 Android 수준으로 맞춰야 한다. [A06, I06]

## 12. 인증·권한·추가 외부 서비스

### 12.1 인증과 저장 보호

- 두 플랫폼은 로컬 계정 해시 검증과 서버 로그인 경로를 함께 가진다. 로컬 로그인 성공이 서버 세션 준비 완료를 의미하지는 않는다.
- 로컬 비밀번호 검증은 16바이트 salt, PBKDF2-HMAC-SHA256 100,000회, 256비트 파생값을 사용한다.
- Android는 서버용 비밀번호·토큰을 Keystore 키로 AES-GCM 암호화해 앱 preferences에 보관한다. iOS는 Keychain을 사용한다.
- 생체 로그인은 별도 저장·인증 흐름이다. 모든 백그라운드 API 요청마다 생체인증을 요구하는 구조는 아니다.
- 이미지·payload hash는 별도 무결성 검증용이다. 일반 DB 및 이미지 파일 전체에 앱 수준 암호화가 적용됐다고 볼 근거는 없다.
- Android의 현재 manifest는 cleartext 허용, backup 허용 및 기본 backup 규칙을 포함한다. 운영 정책과 내부 저장 데이터의 보관·복원 범위를 구체화할 필요가 있다. 원격 API는 승인된 HTTPS를 사용한다.
- 테스트 계정 시드 및 debug용 대체 전송 계정 주입 코드가 있으므로 실제 배포 대상에서 개발 계정 경로가 노출되지 않도록 분리해야 한다. 문서에 자격 증명 값은 기재하지 않는다.

### 12.2 권한

| 기능 | Android | iOS |
| --- | --- | --- |
| 리더기 네트워크 | Wi-Fi/네트워크 상태·변경, OS 버전별 Nearby Wi-Fi / 위치 권한 | Local Network 사용 설명, Hotspot 관련 capability 검토 |
| 등록 위치 | 전경 위치 권한, 위치 서비스 상태 | 등록 기능용 CoreLocation 권한 흐름 추가 |
| 사진·공유 | 미디어·구버전 저장 권한 및 갤러리 export | 사진 추가 사용 설명 및 실제 저장 흐름 |
| 생체 로그인 | USE_BIOMETRIC / BiometricPrompt | LocalAuthentication / Face ID 사용 설명 |

권한 선언이 있다고 해당 기능이 완성된 것은 아니다. 권한 거부·취소·제한 상태를 UI와 전송 상태에 반영해야 한다.

### 12.3 지도·병원·진료 관련 기능

Android 주변 병원 검색은 Naver 지도와 `https://naverapihub.apigw.ntruss.com/search/v1/local` 요청 코드를 사용한다. 현재 헤더명은 `X-NCP-APIGW-API-KEY-ID`, `X-NCP-APIGW-API-KEY`이며 설정 키는 `NCP_KEY_ID`, `NAVER_SEARCH_CLIENT_ID`, `NAVER_SEARCH_CLIENT_SECRET`이다. 이는 저장소 코드에서 확인한 연결 방식이며 서비스 제공자의 현재 운영 규격을 이번에 별도 검증한 것은 아니다.

iOS는 MapKit / MKLocalSearch와 CoreLocation으로 유사한 주변 병원 기능을 구현한다. 검색 제공자가 다르므로 동일 검색어의 결과 목록이 완전히 같다고 보장하지 않는다. 양 앱의 병원 상세·상담·예약·결제·대기·원격진료 UI에는 mock·고정 데이터가 포함돼 있으며, 화면 존재만으로 실제 결제·예약·의료기관 API·영상통화 연동 완료로 기록하지 않는다. [A11, I08]

## 13. iOS 기능 일치 보완 항목

Android와 기능을 맞춘 iOS 최종 구조는 앞 절의 공통 흐름을 따르되, 아래 차이를 먼저 보완한다. Android 자체의 시연·미구현 기능은 그대로 운영 기능으로 복제하지 않는다.

| 우선순위 | 현재 iOS에서 확인한 차이 | 공통 목표 및 완료 기준 |
| --- | --- | --- |
| P1 | Person에 등록 위치 모델·DB·API 필드 없음 | 지역명·좌표 취득, 저장, `/persons` 전송 및 웹 보존 검증 |
| P1 | `/persons`에서 생년월일·이메일·전화번호를 빈 문자열로 전송 | 등록한 실제 값을 읽어 Android와 동일 형식으로 전송 |
| P1 | device/testType을 로컬 record에서 그대로 전송 | 서버용 `device_id`, `test_type`, 날짜 형식·null 의미를 Android 계약과 일치 |
| P1 | 전체 업로드 요청 snapshot 없음 | 첫 요청 전에 JSON 원문·계정·파일 hash를 저장하고 재시도 시 불변 유지 |
| P1 | pending 목록의 owner 필터 및 dual 전송 owner 검증 부족 | 로그인 계정과 검사 소유자를 대조해 타 계정 건 보류; 로컬 로그인 후 서버 세션 계정도 일치 확인 |
| P1 | `markFailed`가 이전 record로 진행 상태를 덮어쓸 가능성 | 최신 저장 상태를 다시 읽거나 하나의 상태 관리자로 성공 단계 보존 |
| P1 | `ServerContractError`가 일반 transient로 분류됨 | Android처럼 조치 필요로 분리; 성공 응답의 필수값 누락 시 자동 반복 중단 |
| P1 | `resultStatus != ready`이면 legacy 업로드로 들어가는 분기 | 신규 pending/failed 결과는 보류하고 생성 복구; 실제 legacy만 legacy 경로 허용 |
| P1 | 영속 재시도 scheduler·backoff 미확인 | 재실행 복구·네트워크 복귀·429 대기·실패별 재시도 정책 구현 |
| P1 | Wi-Fi entitlement 파일이 비어 있음 | 실제 개발자 계정·서명 capability 구성 후 가입·소켓·권한 거부 실기기 검증 |
| P1 | Swift LFA ROI·빈 채널 선택 차이 | Android/iOS 동일 이미지와 기대 결과로 수치 회귀 검증 |
| P2 | 4-spot 추론 경로 없음 | Android debug 모델의 입력·출력 계약을 이식하고 별도 활성화·검증 |
| P2 | payload 직렬화·UTC 표현·null 포함 방식 차이 | 서버 golden fixture로 두 플랫폼 계약 확인; 원문 바이트 보존 |
| P2 | serial 포맷에 `String(format: "%05d", sequence)` 사용 | Int64 큰 sequence 범위까지 무손실 포맷 검증·보완 |
| 공통 | 양 앱 농도 카드 고정값, 조치·메모 저장 TODO | 분석 결과 모델 연결, 조치 저장 DTO·DB·API 계약 구현 |
| 공통 | 관리자 웹 URL과 승인 API 도메인 설정 분리 | 최종 운영 주소·인증 경계를 정하고 설정을 일관화 |

우선순위는 실제 데이터 연동과 재시도 안전성을 먼저 확보하는 문서상 제안이다. 완료 여부는 코드 추가뿐 아니라 아래 검증 기준으로 판단한다.

## 14. 빌드·환경 구분과 검증

### 14.1 현재 확인한 개발 설정

| 항목 | 현재 값 / 의미 |
| --- | --- |
| Android `offlineDemo` | `false` |
| Android `readerTestMode` | `false` |
| Android `skipDeviceConnection` | `false` |
| Android `skipLoginAndUpload` | `true`; debug에서 로그인 화면·일반 자동 업로드 생략에 영향 |
| Android release | 위 개발용 플래그의 기본값은 false; debug 대체 계정 값은 비움 |
| iOS `skipDeviceConnection` | DEBUG에서 true, Release에서 false |

Android `DemoDashboardUpload`에는 사용자가 선택한 합성 4-spot 자료만 별도로 전송하는 경로가 있다. 일반 업로드가 꺼졌다는 사실과 모든 테스트 전송이 불가능하다는 것은 같지 않다. 해당 경로는 `not_for_diagnosis`와 `dot_dataset` 출처 태그 등 조건을 검사한다.

릴리스 설정과 현재 실행 중인 APK/앱의 빌드 옵션은 별도로 확인해야 한다. 이 표는 소스 기본값을 읽은 결과이다.

### 14.2 이미 존재하는 테스트 코드

- Android: 승인 URL, 서버 인증·갱신, 업로드 snapshot·실패 분류, 두 장 전송, 무결성·결과 이미지, Room migration·위치, Compose 화면, 서버 수신 acceptance 테스트 코드.
- iOS: 리더기 프레임 해석, 합성 C/T 신호·ROI, SQLite 저장·복구, 인증 갱신·동시 요청, serial·watermark, dual-image 응답 검증 테스트 코드.

테스트 파일의 존재는 현재 빌드·실기기·운영 서버의 성공을 의미하지 않는다. 이번 문서 작성 중 해당 테스트를 재실행하지 않았다.

### 14.3 기능 일치 완료 기준

1. 같은 리더기로 양 플랫폼에서 JPEG/PNG 수신과 장치 오류·취소·재연결을 검증한다.
2. 동일 이미지에서 ROI, C/T 위치, SNR, 검출 상태를 비교하고 허용 오차를 정한다.
3. 위치 권한 허용·거부·조회 실패 시 화면과 DB/API 값이 일치하는지 확인한다.
4. 원본·결과 serial·payload hash·이미지 hash를 서버 수신 데이터와 대조한다.
5. 각 전송 단계에서 연결을 끊거나 앱을 종료한 뒤 동일 upload ID·snapshot으로 재개되는지 확인한다.
6. 토큰 만료, 401, 409, 429, 5xx, 검토 필요, 필수 응답값 누락을 구분해 처리한다.
7. 계정을 변경했을 때 기존 계정의 대기 검사가 다른 계정으로 전송되지 않는지 확인한다.
8. 서버 `COMPLETE`, 웹 수신함, Screening queue 등록, 판독 상태를 각각 확인한다.
9. 시연 데이터·고정 농도 표시·개발용 계정/우회 설정을 운영 기능과 분리한다.

## 15. 소스 근거 목록

아래 경로는 각 프로젝트 루트 기준이다. 문서를 전달받은 개발자가 현재 구현을 다시 확인하기 위한 목록이며, 개인 PC의 절대 경로에 의존하지 않는다.

### Android

| ID | 주요 파일 |
| --- | --- |
| A01 | `app/build.gradle.kts`, `gradle/libs.versions.toml`, `gradle/wrapper/gradle-wrapper.properties`, `gradle.properties`, `app/src/main/AndroidManifest.xml` |
| A02 | `app/src/main/java/com/cosmasbio/mark1/MainActivity.kt`, `ui/Mark1App.kt`, `ui/Mark1ViewModel.kt`, `ui/screens/ReportResultScreen.kt`, `ui/screens/PostTestActionScreen.kt` |
| A03 | `data/device/Mark1DeviceManager.kt`, `data/device/CosmasWifiConnector.kt`, `iot/GistFlutterCaptureClient.kt` |
| A04 | `analyzer/IvdAnalyzerRepository.kt`, `analyzer/NativeIvdAnalyzer.kt`, `app/src/main/cpp/android_jni/src/ivd_strip_analyzer.cpp`, `app/src/main/cpp/android_jni/include/ivd_strip_analyzer.hpp` |
| A05 | `data/local/Entities.kt`, `data/local/Daos.kt`, `data/local/Mark1Database.kt`, `data/repository/ExamRepository.kt` |
| A06 | `data/remote/Mark1Api.kt`, `data/remote/SyncConfig.kt`, `data/sync/CaptureUploader.kt`, `UploadSnapshot.kt`, `SyncWorker.kt`, `ServerHttp.kt`, `ServerAuthSession.kt`, `SyncThrottle.kt`, `UploadBatch.kt` |
| A07 | `data/integrity/ResultImageProcessor.kt`, `ResultPayload.kt`, `ResultWatermarker.kt`, `InstallationIssuer.kt`, `IntegrityHasher.kt`, `data/auth/ServerCredentialStore.kt`, `PasswordHasher.kt` |
| A08 | `model/RegistrationLocation.kt`, `model/PersonInfo.kt`, `data/location/RegistrationLocationProvider.kt`, `ui/screens/AddDiagnosisDetailsScreen.kt`, `RegistrationLocationSection.kt` |
| A09 | `app/src/debug/java/com/cosmasbio/mark1/analyzer/DotPresenceAnalyzer.kt`, `DemoDotCapture.kt`, `app/src/debug/assets/dot/selected_int8.tflite`, `data/demo/OfflineDemo.kt`, `DemoDashboardUpload.kt` |
| A10 | `ui/screens/AdminConsole.kt` |
| A11 | `data/remote/NaverLocalSearchApi.kt`, `HospitalDetailProvider.kt`, `HospitalExtraInfoProvider.kt`, `ConsultationInfoProvider.kt`, `AppointmentAvailabilityProvider.kt` |

`ui/`, `data/`, `analyzer/`, `iot/`, `model/`로 시작하는 Android 경로는 `app/src/main/java/com/cosmasbio/mark1/` 아래이며, 표에서 폴더가 생략된 후속 파일은 같은 항목의 직전 폴더를 기준으로 한다.

### iOS

| ID | 주요 파일 |
| --- | --- |
| I01 | `project.yml`, `mark1.xcodeproj/project.pbxproj`, `mark1/Info.plist`, `mark1/mark1.entitlements` |
| I02 | `mark1/App/Mark1App.swift`, `mark1/App/AppModel.swift` |
| I03 | `mark1/Core/Device/CosmasWifiConnector.swift`, `Mark1DeviceClient.swift`, `DeviceProtocol.swift` |
| I04 | `mark1/Core/Analysis/StripAnalyzer.swift` |
| I05 | `mark1/Core/Persistence/ExamStore.swift`, `BiometricLogin.swift` |
| I06 | `mark1/Core/API/Mark1API.swift` |
| I07 | `mark1/Features/DiagnosisFlowScreens.swift`, `ResultScreens.swift`, `ProductScreens.swift`, `ListScreens.swift` |
| I08 | `mark1/Features/CareScreens.swift`, `CareFlowScreens.swift` |
| I09 | `mark1Tests/Mark1Tests.swift` |

본 문서의 iOS 공통 목표는 Android의 현재 동작을 기반으로 한 구현 방향이다. 실제 iOS 완료 판정과 Worker/웹의 지원 범위는 구현·계약 검증 결과에 따라 갱신한다.
