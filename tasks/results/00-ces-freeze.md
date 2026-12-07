# 00 · CES 시연 APK 동결 결과

2026-12-03 · 완료 · 사용자가 지정한 11월 27일 기존 APK를 그대로 보존했다. CES에서는 기존 0.3·21.5 ng/mL와 표시 문구를 유지한다. 이후 작업의 운영 화면 수정은 이 파일에 영향을 주지 않는다.

| 확인 | 결과 |
|---|---|
| 보존본 | [D-FREE-Demo.apk](../../artifacts/ces/2026-11-27/D-FREE-Demo.apk), 82,282,193바이트. 일반 빌드 출력 및 Gradle clean 대상 밖에 보관. APK는 Git 추적에서 제외 |
| SHA-256 | `9989509574c3d77cd570d4bb21d4526fdb1fed3dacea8f7ebda022f8c1b40acb` · 기존 APK와 복사본 일치 |
| APK 자체 검증 | ZIP 전체 CRC 정상, Android apksigner v2 검증 통과, 서명자 1명 |
| APK에서 확인한 설정 | debug 출력, D-FREE Demo, com.cosmasbio.mark1.demo, 버전 1.0(1), minSdk 27, targetSdk 36, arm64-v8a |
| 당시 생성 설정의 보조 근거 | 남아 있는 debug BuildConfig에는 OFFLINE_DEMO=true, READER_TEST_MODE=true, SKIP_DEVICE_CONNECTION=false, SKIP_LOGIN_AND_UPLOAD=true가 있다. 현재 gradle.properties의 기본값과는 차이가 있다. |
| 태그 | [ces-demo-apk-20261127.bundle](../../artifacts/ces/2026-11-27/ces-demo-apk-20261127.bundle)에 서명 대상 APK의 SHA-256 목록을 가리키는 주석 Git 태그를 보관했다. bundle 검증 및 태그 속 SHA256SUMS와 외부 파일 일치 확인. 원 프로젝트의 .git은 읽기 전용이고 당시 소스 커밋을 특정할 수 없어 제품 소스에는 태그를 붙이지 않았다. |
| 검증 범위 | 보존한 바이너리의 동일성과 메타데이터를 검증했다. 실기기 실행과 과거 소스 재빌드는 수행하지 않았다. |

다시 확인하려면 프로젝트 루트에서 `(cd artifacts/ces/2026-11-27 && shasum -a 256 -c SHA256SUMS)`를 실행한다.
