# 11 · Gemma 전체 설명 계약 검증

2026-12-05, Gemma 4 E2B CPU LoRA의 합성 검증 이미지 50장 중 40장에서 전체 설명 생성을 요청했다. Android 그림자 앱의 설명 검증기를 통과한 원문은 **0/40건**이었다. QC 보류 10장은 모델 호출 전에 제외했다.

| 평가 | 생성 | QC 보류 | 통과 기준 | 결과 |
|---|---:|---:|---|---:|
| 기존 두 레인 코드 평가 | 40장 | 10장 | L1·L2의 코드가 모두 정답 | 37/40 |
| 이번 전체 설명 평가 | 40장 | 10장 | 설명 원문이 스키마·참조·시험 정책 검사 통과 | 0/40 |

## 무엇을 요청했고 어디서 실패했나

학습 때 저장한 최종 어댑터와 같은 검증 분할을 사용했다. 생성 전에 입력 목록과 어댑터 파일의 SHA-256을 학습 보고서와 대조했다. 어댑터 해시는 `dbb18fe3617c8a1dbcc1ec065cd409d363d424db41f125ba22d19b0c836a61e0`이다.

Mac CPU에서 각 사례의 전체 이미지와 스팟 타일 4개, 측광값을 입력했다. 프롬프트에 전체 설명 JSON의 구조와 고정 시험 정책의 조치·사유·근거 참조를 제공했다. 두 레인의 note_code만 사진에서 선택하도록 비워 뒀다. 생성은 샘플링 없이 최대 512토큰으로 실행했고, 가장 긴 출력은 37토큰이었다.

생성된 40건 전부 최상위 키가 L1과 L2인 JSON이었다. 설명 계약이 요구하는 schema, validity, qc_codes, lanes, action, rationale_codes가 모두 빠졌다. 원문을 수정하거나 필드를 덧붙이지 않고 그대로 검사했다.

## 에뮬레이터에서 확인한 범위

API 35 에뮬레이터에서 그림자 앱의 ExplanationVerifier.checkText를 실행했다. 시험 정책과 참조 자료는 고정하고 각 사례의 합성 정답은 검증기에만 전달했다. 원문 40건 모두 첫 스키마 검사에서 SCHEMA로 거절됐다. 같은 사례별 정답을 채운 대조 문서 40건은 통과했고, 그 문서에서 한 레인의 band_ref를 변경한 40건은 REFERENCE로 거절됐다.

모델 추론은 Mac에서 수행했다. 이번 실험은 합성 자료와 고정 시험 정책에서 설명 원문의 적합성을 확인한 범위다. 기기 내 Gemma 추론, 실제 검체에 대한 성능 및 운영 조치의 적절성은 미검증이다. 다음 학습에서는 전체 설명을 정답으로 갖는 학습·평가 쌍과 적용할 정책을 먼저 확정해야 한다.

[기존 두 코드 평가](11-vlm-candidates.md) · [프롬프트](../../artifacts/reading11/gemma-explain/prompt.txt) · [생성 원문](../../artifacts/reading11/gemma-explain/adapted.jsonl) · [사례별 판정](../../artifacts/reading11/gemma-explain/scores.json) · [에뮬레이터 기록](../../artifacts/reading11/gemma-explain/android.txt)

[생성 코드](../../docs/benchmark/reading11/evaluate_explain.py) · [재생 코드](../../docs/benchmark/reading11/replay_explain.py)
