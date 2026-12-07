# 03b · 운영 저장·전송 보호 검증

2026-12-03 · Android 15 Pixel 9 에뮬레이터에서 운영 설정과 일반 debug 설정의 계측 각 6건이 통과했다. 실물 COSMAS 촬영과 두 Android 기기 사이의 이전은 미확인으로 남겼다.

## 구현 범위

| 영역 | 적용한 동작 |
|---|---|
| 운영 서버 | release에서 HTTP를 설정하면 다른 서버에 계정·검사 데이터를 보내기 전에 설정 오류로 중단한다. API 클라이언트도 HTTP 주소를 거절하며 HTTPS에서 HTTP로 바뀌는 리디렉션을 따라가지 않는다. debug의 HTTP 예외는 localhost와 127.0.0.1이다. [서버 주소 선택](../../app/src/main/java/com/cosmasbio/mark1/data/remote/SyncConfig.kt) · [API 클라이언트](../../app/src/main/java/com/cosmasbio/mark1/data/remote/Mark1Api.kt) |
| 백업·이전 | 앱 백업을 끄고 Android 11 이하의 전체 백업, Android 12 이상의 클라우드 백업 및 Android 기기 간 이전에서 DB·파일·환경설정 등 9개 저장 영역의 전체 경로를 제외했다. 사용자가 갤러리에 내보낸 공용 사진은 이 앱의 백업 규칙 범위 밖이다. [Manifest](../../app/src/main/AndroidManifest.xml) · [전체 백업 규칙](../../app/src/main/res/xml/backup_rules.xml) · [클라우드·이전 규칙](../../app/src/main/res/xml/data_extraction_rules.xml) |
| 신규 v1 판독·증거 | Android Keystore의 AES-256-GCM 키로 판독 JSON의 원문 바이트를 DB에 넣을 BLOB으로 암호화한다. 증거 파일은 noBackupFilesDir에 원자적으로 기록한다. 인증 데이터에 검사 ID와 용도를 넣었다. 이미 사용한 키가 사라지면 읽기·쓰기를 중단하고 기존 암호문을 보존한다. [저장 코드](../../app/src/main/java/com/cosmasbio/mark1/data/reading/ProtectedReadingStore.kt) |
| 기존 데이터 | 현재 Room v9에는 신규 v1 판독 테이블이 없다. 이번에는 전용 SQLite 시험 DB에서 BLOB을 검증했다. 기존 v9 DB·판독 열, 촬영 원본, JNI 출력, 업로드 스냅샷에는 일괄 암호화를 적용하지 않았다. 07번에서 새 판독 테이블과 검사 저장·재조회 경로에 연결해야 한다. |
| 리더 | 운영 앱은 COSMAS Wi-Fi의 소켓으로 192.168.0.1:9191에 접속한다. 에뮬레이터에서는 시험용 상대 주소와 소켓만 바꾸고 앱의 촬영 명령, 응답 판독, 파일 저장, 해시 계산을 그대로 실행했다. [단말 회귀 시험](../../app/src/androidTest/java/com/cosmasbio/mark1/data/reading/ReaderTransportTest.kt) |

## 실행 결과

| 검증 | 관측 결과 |
|---|---|
| 일반 release APK | assembleRelease 성공. 일반 unsigned APK와 운영 설정 시험 APK의 패키징된 Manifest에서 allowBackup과 usesCleartextTraffic이 모두 false였다. AAPT2로 두 APK의 네트워크·전체 백업·데이터 추출 XML을 대조해 각각 일치했다. 일반 APK SHA-256은 `9569d4869541ae8eb863a7b6e08721548dd457775270045a27d68122262ea003`이다. |
| release JVM | 79건 중 78건 통과, 실패·오류 0건. 실서버에 전송하는 LiveWorkerSmokeTest 1건은 실행하지 않았다. HTTP 설정 거절, localhost와 리더 주소 거절, HTTPS 클라이언트 생성, 프로토콜 변경 리디렉션 차단 설정, 기존 로그인·업로드 회귀를 포함한다. |
| 실제 에뮬레이터 | Mark1_Pixel9_API35, Android 15. 운영 설정 계측 6/6, 일반 debug 계측 6/6 통과. 운영 설정 시험은 release 설정을 상속하고 검증 패키지에 개발용 서명을 적용했다. [운영 설정 JUnit](03b-release-emulator-junit.xml) · [debug JUnit](03b-emulator-junit.xml) |
| 키·DB·파일 | 시험 DB를 닫고 다시 연 뒤 판독 JSON 원문과 증거 바이트가 일치했다. 같은 평문을 두 번 암호화한 값은 달랐고 키 원본 내보내기는 불가능했다. 검사 ID 교체·용도 교체·암호문 변조는 복호화에 실패했다. 시험 키 삭제 후 DB·파일 읽기와 신규 암호화·덮어쓰기가 실패하고 기존 파일 바이트와 키 부재 상태가 유지됐다. [계측 구현](../../app/src/androidTest/java/com/cosmasbio/mark1/data/reading/StorageProtectionTest.kt) |
| 백업·파일 복원 | 설치 앱의 백업 플래그와 클라우드·기기 이전 XML 규칙을 읽었다. Android BackupAgent에 합성 데이터를 전달해 앱 DB 경로와 증거 파일 경로로 복원을 시도했으며 두 경로 모두 파일이 생성되지 않았다. 클라우드 서비스에 실제 업로드하거나 두 기기 간 전송을 실행한 시험은 별도로 남아 있다. |
| 리더 촬영 경로 | 에뮬레이터의 TCP 상대가 백라이트 켜기 → 촬영 → DONE → IMG_TRANS_CROP → 백라이트 끄기를 확인했다. 앱이 8바이트 헤더와 중첩 길이를 읽고 저장한 PNG는 원본과 바이트·SHA-256이 일치했다. 광학 촬영과 COSMAS Wi-Fi 가입은 실물 시험 대상이다. |
| 03번 계약 회귀 | 두 빌드에서 판독 JSON·밴드 왕복 및 설명·소견 근거 연결 시험 각 2건이 통과했다. [03번 결과](03-reading-contracts.md) |

## 재실행과 남은 확인

Android Studio에서 [운영 APK·JVM 시험](../../.run/Mark1-03b-Release.run.xml), [운영 설정 단말 시험](../../.run/Mark1-03b-Release-Device.run.xml), [일반 debug 단말 시험](../../.run/Mark1-03b-Protection.run.xml)을 각각 실행할 수 있다. 단말 시험은 합성 데이터와 전용 시험 키를 사용한다.

03b의 최종 완료 조건은 실물 리더에서 촬영 파일을 수신하고, 실제 Android 기기 이전 후 대상 단말에 검사 DB와 증거 파일이 복원되지 않는지 확인하는 것이다. 기존 CES 보존 APK의 SHA-256도 00번 기록과 대조해 일치함을 확인했다.

백업 규칙, 로컬 TCP와 HTTP 정책의 적용 범위, Keystore의 키 반출 제한은 Android 공식 문서를 기준으로 확인했다. [자동 백업](https://developer.android.com/identity/data/autobackup) · [백업·이전 시험](https://developer.android.com/identity/data/testingbackup) · [NetworkSecurityPolicy](https://developer.android.com/reference/android/security/NetworkSecurityPolicy) · [Android Keystore](https://developer.android.com/privacy-and-security/keystore)
