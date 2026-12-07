# 11번 · Android 실기기에서 Gemma 첫 이미지 판독

2026-12-07에 SM-G998N(Exynos 2100, Android 15 / API 35)의 CPU에서 최종 전체 설명 LoRA와 양자화한 Gemma 4 E2B를 실행했다. 합성 테스트에서 옅은 L2 T 스팟을 놓쳤던 D0198과, 같은 조건에서 맞혔던 D0190을 비교했다. 두 사례 모두 QC를 통과한 입력이다.

| 사례 | 주석 L2 | Mac L2 | 단말 L2 | 단말 전체 JSON과 정답 | 단말 앱 검증기 | 단말 소요 시간 | 단말 최대 RSS |
|---|---|---|---|---|---|---:|---:|
| D0190 | RETAINED | RETAINED | RETAINED | 일치 | ACCEPTED | 53.65초 | 3.91 GiB |
| D0198 | RETAINED | REDUCED | REDUCED | 불일치 | POLICY | 56.20초 | 3.91 GiB |

L2 열은 `T_SPOT_` 접두어를 생략했다. 두 단말 출력과 Mac 출력의 전체 JSON 일치는 **2/2**, 단말과 정답 일치는 **1/2**, 단말이 생성한 원문의 그림자 앱 검증기 통과는 **1/2**다. 검증기는 합성 정책 `synthetic-control-only-v1`을 사용했다. 두 사례는 오류 재현을 위해 골랐으므로 전체 테스트 정확도와 별도로 집계했다.

## 시간과 메모리

사례마다 단말에서 독립 네이티브 프로세스를 시작했다. 시간에는 모델 로딩, 5개 이미지 인코딩, JSON 생성과 프로세스 종료 확인이 포함된다. 파일 전송과 앱 검증 시간은 제외했다. 약 0.25초 간격으로 커널의 프로세스 최고 RSS(`VmHWM`)를 읽어 관측 최댓값을 기록했다. 파일 캐시를 비우지 않았고 각 사례를 한 번씩 측정했다.

Mac의 기존 생성 시간은 D0190 10.67초, D0198 11.34초였다. Mac 측정은 입력 준비를 마친 뒤 `generate` 호출부터 기록했으므로 단말의 전체 실행 시간과 측정 구간이 다르다.

## 실행 조건과 검증 범위

- 베이스 스냅샷 `4adf15748de9e1a0097b6274cee9c15836c41c37`을 Q4_K_M으로 변환하고 멀티모달 프로젝터는 Q8_0, LoRA는 F16으로 변환했다. 원본 최종 어댑터의 SHA-256은 `1e3a8d321c6101d0043bee2819deba6962279628444e707608891782ad12b7d9`이다. 전송한 세 GGUF와 실행 파일의 SHA-256을 단말에서 모두 대조했다.
- 네이티브 실행기는 llama.cpp `6606b17dd38199a6320ea788536ab14007ebe60c`의 Android arm64 CPU 빌드다. CPU 스레드 4개, greedy 생성, 512토큰 한도, 이미지당 64토큰 설정을 사용했다. Mac과 같은 생성 조건을 맞추기 위해 채팅 템플릿의 thinking 옵션을 껐다.
- 기존 평가 코드에서 원본 이미지 해시를 확인하고 전체 뷰 1개와 L1.C, L1.T, L2.C, L2.T 순서의 확대 뷰 4개를 PNG로 준비했다. Mac과 같은 설명 지시문과 측광값을 전달했다. 단말에서 다섯 뷰의 인코딩 완료와 정상 종료를 각각 확인했다.
- 별도 시험에서 Mac이 만든 기존 테스트 원문 40건을 같은 실기기의 앱 검증기에 재생했다. **39/40**건을 통과했고, D0198을 `POLICY`로 거절했다. 전체 50장 중 나머지 10장은 원래 평가에서 QC로 보류됐다. 실기기에서 직접 이미지를 판독한 수는 위 표의 2장이다.
- 이번 시험은 단말의 독립 실행기에서 설명을 생성하고 그림자 앱의 계측 시험으로 결과를 검증했다. 제품 앱 내부의 모델 호출, 리더 촬영부터 결과 표시까지의 지연, 실물 검체 성능은 미검증이다.

[단말 생성 원문과 측정값](../../artifacts/reading11/gemma-phone/generated.jsonl) · [단말 생성 원문에 대한 앱 판정](../../artifacts/reading11/gemma-phone/generated-android/scores.json) · [Mac 원문 40건의 실기기 재생 판정](../../artifacts/reading11/gemma-phone/text-replay/scores.json) · [파일별 SHA-256](../../artifacts/reading11/gemma-phone/runtime-sha256.txt) · [단말 해시 대조](../../artifacts/reading11/gemma-phone/verified-on-phone.txt) · [단말 실행 인자](../../artifacts/reading11/gemma-phone/run-case.sh) · [기존 Mac 테스트](11-gemma-explain-full.md)
