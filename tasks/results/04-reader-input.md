# 04 · 카트리지 QR과 리더 촬영 원본 연결

2026-12-03 · Android 입력 경로와 에뮬레이터 검증을 진행했다. 실물 발급 QR의 바이트 배치 및 MARK1 펌웨어의 전체 프레임·크롭 대조는 확인 대기다.

## 기존 폴더와 앱에서 찾은 자료

| 확인한 자료 | 확인 결과 |
|---|---|
| 에뮬레이터의 기존 CES 데모 앱 `com.cosmasbio.mark1.demo` | 설치된 앱의 `mark1.db`와 WAL의 해시를 대조한 뒤 임시 사본에서 SQLite 무결성 검사를 통과했다. v7 DB에 촬영 1건, 분석 1건이 있었다. 두 테이블의 문자열과 JSON 문자열에서 Base45 38자 후보는 0건이었다. 분석 원문에 QR·panel_id·lot 문자열도 없었다. DB 경로로 읽은 이미지 1장에서 QR 검출 0건. 이 집계는 이번 Pixel 에뮬레이터에 설치된 앱에 해당한다. |
| 다른 앱의 키트 QR | `~/Desktop/cancel/app/src/main/res/drawable-nodpi/img_qr_kit.webp`의 QR을 읽으면 7자가 나온다. 같은 프로젝트의 `AppState.applyQr`는 구분자 또는 key=value 형식을 처리한다. MARK1의 38자 발급 벡터를 검증할 근거는 여기서 확보하지 못했다. |
| 실제 전체 사진과 크롭 | `~/Desktop/kit_detection/frame-20260311_151636.jpeg`는 2592×4608, 같은 폴더의 `crop.jpeg`는 720×480이다. 특징점 정합 41쌍 중 39쌍이 일치했다. 전체 사진의 좌상단 (902, 2030)에서 720×480을 잘라 크롭과 비교한 회색조 픽셀 상관계수는 **0.999872**였다. 두 파일은 같은 영상 영역의 비교 자료로 쓸 수 있다. 해당 크롭을 리더가 어떤 명령으로 반환했는지 보여 주는 로그는 찾지 못했다. |
| 후처리 PNG·데모 PNG | 같은 폴더의 `crop1.png`는 720×480 회색조이며 기존 노트북에도 고대비 처리 결과로 기록돼 있다. 앱의 `app/src/debug/assets/dot/sample.png`는 820×768 데모 이미지다. 어느 파일도 1700×1700 무손실 전체 프레임 규격의 실측 근거로 채택하지 않았다. |
| 다른 리더의 프로토콜 | `~/Downloads/network_api_mark2.md`에서 IMG_TRANS는 후처리 영상이고 IMG_TRANS_CROP은 480×640 크롭이다. `~/Downloads/NETWORK_API_mark4.md` v1.4.14는 JPEG·RAW 경로와 외부에서 생성하는 크롭을 기술한다. MARK1 Android와 iOS의 실제 호출은 IMG_TRANS_CROP이다. 모델이 달라 다른 문서의 명령을 MARK1 전체 원본 명령으로 대입하지 않았다. |

Android 프로젝트·데모 코드와 자산, iOS 및 서버 프로젝트, Desktop·Downloads의 관련 문서와 분석 자료, `~/Desktop/siwoo`의 프로젝트·분석 ZIP 6개 이름 목록도 확인했다. 위 전체 JPEG의 SHA-256은 `9bdada52d42d7ddd9012f0f27009516e66a5edddd9d5cc730c28329ffc7e11cc`, 크롭 JPEG는 `18a39d35ee0fe0215896372d607d4f19388d8ed1f558ede998524d98b3d49af6`이다.

## 앱에서 달라진 동작

- 일반 앱의 키트 스캔 화면에서 카메라 또는 사진 선택으로 QR을 읽는다. 사진을 읽고 형식·기한·패널·로컬 중복 검사를 통과해야 S0 촬영 버튼이 나타난다. QR 없는 기존 키트는 별도 버튼으로 기존 검사 흐름에 들어간다. 오프라인 시연 빌드는 기존 시연 화면을 사용한다. [화면](../../app/src/main/java/com/cosmasbio/mark1/ui/screens/KitInputScreen.kt)
- 첨부에서 확인한 형식은 Base45 38자에 담긴 25바이트이며 마지막 8바이트는 서버가 검증할 HMAC이다. 단말은 서명 원문을 보존한다. 키트 발급 규격이 확인될 때까지 **운영 앱이 승인하는 발급 버전은 0개**다. 시험용 배치만 debug에서 허용하며 화면에서 읽은 QR을 기존 검사로 자동 전환하지 않는다. [파서](../../app/src/main/java/com/cosmasbio/mark1/data/input/KitQr.kt) · [Base45 RFC 9285](https://www.rfc-editor.org/rfc/rfc9285.html)
- 시험용 버전 `0xF0`의 17바이트 본문은 버전 1, lot 4, 제조일 2, 만료일 2, 패널 1, 교정판 1, 일련번호 6바이트의 빅엔디언 순서다. 기준일은 2020-01-01이고 만료일 당일까지 유효하다. 패널 1은 시험용 THC-FYL-2에 매핑한다. 이 배치와 태그는 개발 시험을 위해 정했으며 제조사가 발급한 규격 또는 유효 서명을 의미하지 않는다. [시험 벡터](../../app/src/androidTest/assets/s0/vectors.json) · [QR 사진](../../app/src/androidTest/assets/s0/test-kit.png)
- 실제 리더 경로에서 받은 원본 바이트와 QR 원문을 Android Keystore 키로 암호화한다. Room 트랜잭션 하나에 검사 ID, 선택한 대상자 ID·소유 계정 ID, 앱이 보고하는 리더 모델명, 수신 시각, 촬영 명령, 형식·해상도·길이, SHA-256과 원본 조각을 기록한다. 같은 검사 ID의 재시도는 저장된 입력을 반환하고, 다른 검사에서 같은 lot·일련번호를 다시 쓰면 차단한다. [저장 코드](../../app/src/main/java/com/cosmasbio/mark1/data/input/ReaderInputStore.kt)
- 저장 상태는 `PENDING_SERVER`다. JPEG는 `LOSSY_JPEG`, 현재 크롭 PNG는 `UNVERIFIED_CROP`으로 기록해 두 경로 모두 신규 정량값을 만들지 않는다. 이 입력은 기존 v2 전송 대기열에 넣지 않는다. 서버 진위 확정은 12번에 연결한다.
- **DB 버전 조정**. 영속 중복 방지와 입력 원본 저장이 이번 단계에서 필요해 v9→v10에 입력 테이블 2개를 추가했다. 07번 판독·레인 테이블은 v10→v11에 추가하도록 계획과 체크리스트를 갱신했다. [Room 스키마](../../app/schemas/com.cosmasbio.mark1.data.local.Mark1Database/10.json)

## 검증 결과

| 시험 | 결과 |
|---|---|
| Android 15 Pixel 9, 일반 debug | 04번 계측 및 회귀 시험 19건이 모두 통과했다. QR 사진 선택 → 실제 디코더 → 검사 → 원본 저장 → 서버 확인 대기 화면을 검증했다. UI 시험은 시스템 사진 선택 결과와 리더 바이트를 시험 입력으로 공급했다. 카메라 실물 촬영은 별도다. [JUnit 원본](04-emulator-junit.xml) |
| 입력 검증 | 길이 오류·Base45 숫자 범위 초과, 만료 경계, 미지원 패널·버전, 운영 설정의 시험 QR 거절을 검사했다. 태그만 바꾼 동일 lot·일련번호도 다른 검사에 재사용할 수 없었다. |
| 원본·DB | JPEG 원본과 SHA-256이 DB 재개방 후 일치했고, 같은 검사 재시도에서 리더를 다시 호출하지 않았다. 256 KiB보다 큰 PNG를 여러 조각으로 저장·복원했다. 비이미지 입력 실패 후에는 같은 키트로 재시도할 수 있었다. 기존 위치·결과·마이그레이션 회귀와 로컬 TCP 모의 리더의 PNG 수신도 확인했다. |
| release 및 재실행 | 일반 release APK 빌드 성공. release JVM 79건 중 78건 통과, 실서버 전송 시험 1건 미실행. 실패·오류 0건. [실행 구성](../../.run/Mark1-04-Reader-Input.run.xml) |

실물 완료 조건은 **발급된 MARK1 QR 38자와 예상 필드를 짝지은 공개 검증 자료**, **MARK1 펌웨어 버전·촬영 ID·명령 로그가 연결된 전체 프레임과 크롭**이다. 현재 확보한 JPEG 쌍은 영상 영역 대조에 사용할 수 있다. 두 자료가 연결될 때 발급 파서와 프레임 범위를 확정한다.
