# 11 · Gemma 전체 설명 320장 학습

2026-12-07 Mac CPU에서 Gemma 4 E2B IT의 새 LoRA를 합성 이미지 320장으로 한 번 학습했다. 입력과 시험 정책은 8장 파일럿의 설정을 따랐다. 체크포인트 로그의 마지막 스텝은 320/320이며, 학습 보고서와 입력 목록에서 서로 다른 학습 이미지 320장의 ID를 대조했다.

## 동일한 합성 검증 50장

QC 보류 10장을 제외한 40장에 대해 학습 전과 학습 후 모델로 전체 설명을 각각 생성했다. 생성 원문을 후처리 없이 JSON으로 파싱해 전체 정답과 비교했다. 중복 필드와 JSON 바깥의 설명·마크다운은 허용하지 않았다.

| 모델 | 전체 JSON 정확 일치 | Android 설명 검증기 통과 | 앱의 거절 사유 |
|---|---:|---:|---|
| 학습 전 | 0/40 | 0/40 | SCHEMA 40건 |
| 320장 학습 후 | 38/40 | 38/40 | POLICY 2건 |

두 거절 사례에서 정답과 다른 필드는 아래와 같다.

| 사례 | 레인 | 기대한 note_code | 생성한 note_code |
|---|---|---|---|
| D0180 | L2 | T_SPOT_RETAINED | T_SPOT_REDUCED |
| D0284 | L1 | T_SPOT_RETAINED | T_SPOT_REDUCED |

Android 에뮬레이터에서는 Mac이 생성한 40개 원문을 모델별로 재생했다. 이 수치는 고정 시험 정책 `synthetic-control-only-v1`에서 앱의 설명 검증기를 통과한 사례 수다. 합성 이미지는 기준 사진 한 장에서 파생됐다. 기기 내 모델 추론, 독립 실물 검체 및 운영 정책 성능은 이번 시험 범위 밖이다.

최종 어댑터 SHA-256은 `1e3a8d321c6101d0043bee2819deba6962279628444e707608891782ad12b7d9`이며 학습 보고서, 생성 직후 파일과 보관본에서 같은 값을 확인했다.

[학습 보고서](../../artifacts/reading11/gemma-explain-full/report.json) · [학습 후 원문](../../artifacts/reading11/gemma-explain-full/adapted.jsonl) · [Android 학습 전 판정](../../artifacts/reading11/gemma-explain-full/base-android/scores.json) · [Android 학습 후 판정](../../artifacts/reading11/gemma-explain-full/adapted-android/scores.json) · [학습 정책과 파일럿](11-explain-training-pairs.md)

## 보류해 둔 테스트 50장 평가

2026-12-07 · 최종 전체 설명 어댑터와 기존 프롬프트, 합성 정책 `synthetic-control-only-v1`을 고정했다. 테스트 50장의 사례 ID·원본 이미지 SHA-256이 학습·검증 분할과 겹치지 않는지 확인했다. QC 상태와 스팟 정답은 원본 합성 주석과 대조했다.

| 항목 | 테스트 결과 |
|---|---:|
| QC 보류 | 10/50 |
| 설명 생성 | 40/50 |
| 전체 JSON 정확 일치 | 39/40 (97.5%) |
| Android 에뮬레이터 설명 검증기 통과 | 39/40 (97.5%) |

두 비율의 분모는 실제로 설명을 생성한 40장이다. Mac CPU에서 생성한 원문을 후처리 없이 JSON 정답과 대조한 후, 같은 원문을 API 35 에뮬레이터의 설명 검증기에 전달했다. 이전 검증 38/40건과 별도로 집계했다. 테스트 이미지도 같은 기준 사진에서 파생된 합성 자료다.

| 사례 | Android 판정 | 스팟 코드 차이 (기대 → 생성) |
|---|---|---|
| D0198 | POLICY | L2 T_SPOT_RETAINED → T_SPOT_REDUCED |

평가 전후 최종 어댑터 SHA-256은 `1e3a8d321c6101d0043bee2819deba6962279628444e707608891782ad12b7d9`으로 일치했다.

[테스트 보고서](../../artifacts/reading11/gemma-explain-test/report.json) · [생성 원문·QC 기록](../../artifacts/reading11/gemma-explain-test/adapted.jsonl) · [사례별 에뮬레이터 판정](../../artifacts/reading11/gemma-explain-test/android/scores.json) · [계측 로그](../../artifacts/reading11/gemma-explain-test/android/android.txt)
