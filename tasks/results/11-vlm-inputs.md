# 11 · 판독 VLM 후보 비교용 입력 검증

2026-12-04 기준, P2에서 비교할 Gemma 4 E2B와 SmolVLM2-500M의 공통 입력을 준비했다. 동결된 10번 헤드로 합성 이미지 500장을 처리했으며 11번은 진행 중이다.

| 합성 데이터 분할 | 전체 이미지 | QC 보류 | 두 레인 스팟 설명에 사용 가능 |
|---|---:|---:|---:|
| 학습 | 400 | 80 | 320 |
| 검증 | 50 | 10 | 40 |
| 시험 | 50 | 10 | 40 |

생성 샘플 ID와 원본 PNG의 SHA-256 중복을 확인하고 원래 분할을 유지했다. 기존 골든 53장 모두에서 헤드의 QC·시험용 구간이 일치했고 수치 차이는 절대 허용 오차 0.00001 이내였다. 합성 주석의 제어점 유무와 보류 여부가 어긋난 사례는 0건이다. 나머지 400장 각각에서 전체 이미지 448×448 한 장과 고정 중심의 128×128 영역을 224×224로 확대한 타일 네 장을 구성해 순서와 크기를 검사했다. 두 후보에 전달하는 입력은 이 다섯 장과 레인별 측광값·헤드 분위수·QC다. 후보 자체 프로세서에서의 리사이즈와 토큰 수는 실측 전이다.

## 판독 LoRA에서 시험할 범위

현재 이미지에는 좌우 T 스팟의 합성 존재 라벨이 있으므로 첫 비교 항목을 두 레인의 스팟 설명 코드로 한정했다. 후보별 기본 모델과 LoRA 적용 모델의 생성 원문을 각각 저장하고, 같은 검증 사진에서 두 레인의 코드가 모두 정답과 일치한 건수를 센다. QC 보류는 생성 전에 분리한다. 학습에는 학습 분할만 사용하고 정답은 사용자 프롬프트에서 제외한다.

원본 배경 사진은 한 장이고 합성 키트의 생물학적 성분 배정은 미확정이다. 이 자료로 성분, 임상 밴드, 후속 조치를 학습하거나 성능을 산출하지 않았다. 전체 `dfree.rvlm.explain/1`의 근거 참조·조치 코드 생성은 패널·판정·정책이 연결된 설명 쌍으로 별도 검증해야 한다.

## 실행 상태

- **실행함** — 파일 대조, 동결 TFLite 추론, 골든 대조, 후보 공통 이미지 입력 구성. [기계 판독용 결과](11-vlm-input-evidence.json)
- **실행 대기** — 두 후보의 기반 모델 추론, LoRA 학습, 실제 생성 JSON 대조, 기준 Android·iPhone에서의 지연·메모리 측정. 현재 생성 원문 0건, 신규 어댑터 0개다. Android의 기존 13건 통과는 앞선 검증기 시험 결과다.
- 프로젝트·학습 자료·다운로드·기본 모델 캐시에서 지정 후보 스냅샷을 찾지 못했다. 학습 호스트에서 공식 저장소의 SmolVLM2 설정 파일을 요청했으나 연결이 시간 초과됐다. 모델 본체·프로세서·토크나이저를 포함한 로컬 스냅샷 또는 이를 받을 수 있는 학습 환경이 필요하다. 후보 모델을 직접 실행할 환경에는 호환되는 Transformers, PyTorch 및 PEFT도 필요하다.

## 재현

프로젝트 루트에서 아래 명령으로 입력 목록을 다시 만들 수 있다. 학습 폴더의 기존 TensorFlow 환경을 사용한다.

```bash
dataset="$HOME/Desktop/dataset"
mkdir -p build/reading11
"$dataset/.venv311/bin/python" docs/benchmark/reading11/prepare.py "$dataset/dot_dataset" build/reading11/inputs.jsonl
```

아래는 후보 스냅샷을 확보한 뒤 학습 환경에서 실행할 명령이다. 후보별로 빈 출력 경로를 지정한다. 이 명령의 모델 로딩·역전파·생성은 아직 검증하지 못했다.

```bash
python docs/benchmark/reading11/compare.py "$dataset/dot_dataset" build/reading11/inputs.jsonl "$SMOLVLM_SNAPSHOT" build/reading11/smol-validation --device mps
python docs/benchmark/reading11/compare.py "$dataset/dot_dataset" build/reading11/inputs.jsonl "$GEMMA_SNAPSHOT" build/reading11/gemma-validation --device mps
```

[입력 준비 코드](../../docs/benchmark/reading11/prepare.py) · [후보 비교·LoRA 실행 코드](../../docs/benchmark/reading11/compare.py) · [계획의 P2 범위](../plan.md)
