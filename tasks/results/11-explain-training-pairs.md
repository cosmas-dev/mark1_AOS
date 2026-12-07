# 11 · 전체 설명 학습쌍과 Gemma 파일럿

2026-12-05 · 같은 기준 사진에서 파생된 합성 이미지로 설명 JSON의 생성·검증 경로를 시험했다. 정책 이름은 `synthetic-control-only-v1`이다.

## 합성 시험 정책

QC를 통과한 입력에는 `dfree.rvlm.explain/1` 형식의 정답 하나를 붙였다. 두 제어 스팟이 확인된 합성 자료이므로 사유 코드는 `CONTROL_OK`로 고정했다. 실제 검체에 대한 확인 검사 조치를 이 데이터에서 정할 근거가 없어 조치 코드는 `NONE`으로 고정했다. 성분명, 레인별 band_ref, C·T 스팟 참조와 이 고정 정책을 프롬프트에 제공했다. 두 레인의 note_code만 사진과 측광값에서 예측한다. 첫 시험에서 쓴 고정 조치 CONFIRM_REQUEST와 이번 합성 시험 정책이 다르므로 두 실험의 점수를 직접 비교할 수 없다.

검증용 정답은 원래 합성 주석의 좌우 T 스팟 유무로 각각 생성했다. 제어 스팟 누락과 기존 QC 보류가 일치하는지, 원본 이미지 SHA-256과 분할·사례 ID가 기존 실행과 같은지 확인했다. QC 보류 행에는 정답을 부여하지 않았다. 테스트 분할 50장은 이번 학습·평가 쌍에서 제외했다.

| 분할 | 전체 | QC 보류 | 전체 JSON 정답 | 좌우 T 스팟 조합별 건수 | Android에서 정답 통과 |
|---|---:|---:|---:|---:|---:|
| 학습 | 400 | 80 | 320 | 각각 80 | 320/320 |
| 검증 | 50 | 10 | 40 | 각각 10 | 40/40 |

Gemma 프로세서로 360쌍을 인코딩했다. 이미지 5개 뷰는 사례마다 시각 토큰 320개였고, 학습 대상으로 삼을 답변·종료 토큰은 140~142개였다. 모든 사례에서 생성용 프롬프트 토큰이 정답을 붙인 대화의 시작 부분과 일치했다. API 35 에뮬레이터에서 정답 360건이 설명 검증기를 통과했다. 같은 시험에서 근거 참조를 바꾼 대조 문서는 360건 모두 REFERENCE로 거절됐다.

[학습·검증 쌍 JSONL](../../artifacts/reading11/explain-pairs/pairs.jsonl) · [분할 집계와 SHA-256](../../artifacts/reading11/explain-pairs/manifest.json) · [학습 정답별 Android 판정](../../artifacts/reading11/explain-pairs/train/scores.json) · [검증 정답별 Android 판정](../../artifacts/reading11/explain-pairs/validation/scores.json)

## 8장 파일럿 실측

Gemma 4 E2B IT 기반 가중치에 새 LoRA를 붙여 Mac CPU에서 학습 8장·1회(8/8스텝)를 실행했다. 훈련 및 평가 사례는 기존 파일럿과 같은 샘플 ID 해시 순서로 선정했다. 기존 두 코드용 어댑터와 이번 파일럿 어댑터는 각각 보관했다.

| 같은 검증 5장 | 생성 | QC 보류 | 전체 정답 JSON과 일치 | Android 설명 검증기 통과 |
|---|---:|---:|---:|---:|
| 학습 전 | 4 | 1 | 0/4 | 0/4 |
| 전체 설명 8장 학습 후 | 4 | 1 | 0/4 | 0/4 |

학습 후 생성한 4건 모두 마크다운 코드 블록 안에 lanes 배열을 담았다. 레인별 band_ref·evidence·note_code는 출력했으나 최상위 schema·validity·qc_codes·action·rationale_codes가 빠졌다. 코드 블록 제거 등 후처리를 하지 않고 앱 검증기에 그대로 전달했고, 4건 모두 SCHEMA로 거절됐다.

파일럿 어댑터의 SHA-256은 `f7466e8f417a16903f59bf2957a8f0356d36a98e8674671f88c5dd4112e40424`이다. 다음 비교는 같은 합성 정책으로 320장을 학습한 후 검증용 40건의 원문을 다시 채점하는 것이다. 실제 검체의 성능과 현장 조치 정책, 기기 내 모델 추론은 별도 검증 항목이다.

[파일럿 보고서](../../artifacts/reading11/gemma-explain-pilot/report.json) · [학습 후 생성 원문](../../artifacts/reading11/gemma-explain-pilot/adapted.jsonl) · [에뮬레이터 판정](../../artifacts/reading11/gemma-explain-pilot/adapted-android/scores.json) · [학습쌍 생성 코드](../../docs/benchmark/reading11/prepare_explain.py)
