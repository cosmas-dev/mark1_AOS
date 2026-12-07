# 11 · 판독 VLM 두 후보의 실측

2026-12-04 · 기존 4스팟 합성 데이터로 진행한 P2 후보 비교 기록이다. 두 레인의 T 스팟 설명 코드가 대상이다.

## 후보별 입력 대조

두 공식 스냅샷의 프로세서와 토크나이저를 사용했다. 10번 헤드의 QC로 검증 50장 중 10장은 생성 대상에서 제외했다. 나머지 40장은 두 후보의 기본 추론 프롬프트와 학습용 정답을 포함한 대화로 각각 인코딩했다. 80쌍 모두에서 기본 입력 토큰이 학습 입력의 앞부분과 일치했다. 따라서 감독할 토큰을 모델별 대화 템플릿에 맞춰 분리할 수 있었다.

| 후보 | 이미지 5장의 시각 토큰 | 전체 프롬프트 토큰 범위 | 정답·종료 토큰 범위 |
|---|---:|---:|---:|
| SmolVLM2-500M-Video-Instruct | 320 | 541–620 | 27–29 |
| Gemma 4 E2B IT | 320 | 521–600 | 23–25 |

SmolVLM2에서 자동 이미지 재분할을 껐다. Gemma의 기본 이미지 예산에서는 같은 사진이 시각 토큰 1,280개가 됐다. 이미지당 예산을 70으로 설정하니 정사각형 뷰 5개에서 실제 토큰 수가 64×5가 됐다. 측광값은 기존 실험 코드처럼 텍스트로 전달한다. 별도 측정 토큰 8개의 projector는 이번 비교에서 구현하지 않았다.

[검증 수치·모델 리비전](11-vlm-processor-evidence.json) · [학습과 생성 코드](../../docs/benchmark/reading11/compare.py)

재현 시 학습 환경에서 다음 명령을 후보별로 한 번씩 실행한다. `$SNAPSHOT`은 위 리비전의 모델 디렉터리를 가리킨다.

```bash
python docs/benchmark/reading11/audit_processor.py "$HOME/Desktop/dataset/dot_dataset" build/reading11/inputs.jsonl "$SNAPSHOT"
```

학습 대상 320장에서는 좌우 T 스팟 조합 네 가지가 각각 80장이었고, 검증 대상 40장에서는 각각 10장이었다. 한 조합만 반복하는 출력은 이 검증 자료에서 10/40장과 일치한다. 합성 검증 사진은 모두 같은 기준 사진에서 파생됐다.

가중치 다운로드와 별도로, 축소한 무작위 초기화 모델에서 같은 Python 진입점으로 어댑터 저장까지 실행해 학습 코드의 연결을 확인했다. 이 실행은 후보의 학습·평가 건수에 포함하지 않는다.

## 실제 가중치로 수행한 첫 실행

SmolVLM2 공식 가중치 파일은 2,029,990,624바이트이며 SHA-256이 공식 LFS 값과 일치했다. 모델 본체를 고정하고 언어 어텐션의 Q·V 투영 64곳, 파라미터 819,200개를 LoRA로 학습했다. 두 후보에 사용할 소규모 비교 집합은 샘플 ID의 해시 순서로 고정했다.

| SmolVLM2 첫 실행 | 학습 입력 | 검증에서 생성 | QC 보류 | 좌우 코드 모두 일치 |
|---|---:|---:|---:|---:|
| 기반 모델 | 0장 | 4장 | 1장 | 0/4 |
| LoRA 적용 후 | 8장·1회 | 4장 | 1장 | 0/4 |

기반 모델은 입력 측광 수치를 반복했다. 8장 학습 뒤에도 요구한 두 코드와 일치한 출력은 없었다. 실행 시 도출한 어댑터, 생성 원문, 샘플 목록과 해시를 함께 보관했다.

[첫 실행 결과](../../artifacts/reading11/smol-pilot/report.json) · [기반 모델 원문](../../artifacts/reading11/smol-pilot/base.jsonl) · [LoRA 적용 후 원문](../../artifacts/reading11/smol-pilot/adapted.jsonl)

저장한 어댑터를 다른 프로세스에서 다시 읽어 D0181을 생성했을 때 원문이 일치했다. Pixel 9 API 35 에뮬레이터에는 그림자 APK와 계측 APK를 설치했다. 기반·학습 후 생성 원문을 각각 4개씩 그림자 검증기에 넣자 8개 모두 Tier B로 전환됐다. 단말에서는 검증기와 전환 경로를 실행했으며 VLM 자체는 Mac CPU에서 실행했다.

[에뮬레이터 기반 출력 시험](../../artifacts/reading11/smol-pilot/smol-pilot-base-android.txt) · [학습 후 출력 시험](../../artifacts/reading11/smol-pilot/smol-pilot-adapted-android.txt)

## SmolVLM2 전체 합성 학습

QC를 통과한 기존 학습 분할 320장으로 1회 학습했다. 검증 50장 중 같은 40장에 대해 모델별 원문을 파싱하고 레인별 기대값과 직접 대조했다.

| SmolVLM2 검증 | 생성 | 허용된 두 코드만 출력 | 좌우 모두 정답 | 레인 정답¹ |
|---|---:|---:|---:|---:|
| 기반 모델 | 40장 | 0/40 | 0/40 | 0/80 |
| 320장 LoRA | 40장 | 40/40 | 25/40 (62.5%) | 59/80 (73.75%) |

¹ 출력 형식을 위반한 레인은 오답으로 집계했다. QC 보류 10장은 두 경우 모두 생성하지 않았다. 기본 모델의 원문 40개에 숫자 리터럴이 있었고 학습 후에는 0개였다. LoRA가 형식을 전부 지킨 뒤에도 **15장에서 한쪽 이상의 스팟을 잘못 설명**했다.

[학습 결과와 해시](../../artifacts/reading11/smol-validation/report.json) · [생성 원문](../../artifacts/reading11/smol-validation/adapted.jsonl) · [어댑터 가중치](../../artifacts/reading11/smol-validation/adapter/adapter_model.safetensors)

전체 검증의 학습 전후 원문 80개도 에뮬레이터에서 재생했다. 두 코드만 담은 출력에는 전체 설명 계약의 근거 참조·조치 필드가 없어, 학습 후 코드가 맞은 25장도 Tier A로 승격되지 않았다. 이 검증은 계측용 고정 정책을 사용한 출력 거절 시험이다.

[전체 기반 원문 계측](../../artifacts/reading11/smol-validation/smol-validation-base-android.txt) · [전체 학습 후 원문 계측](../../artifacts/reading11/smol-validation/smol-validation-adapted-android.txt)

같은 SmolVLM2 어댑터를 다시 읽어 이미지에 대한 민감도를 점검했다. 검증 사례 안에서 각 사진의 전체 뷰와 스팟 타일을 다른 사례의 사진으로 함께 교체하고, 측광값·프롬프트·기대값은 원래 사례의 것으로 고정했다. 40개 중 32개는 원본과 교체 사진의 기대 코드가 달랐다. 생성 원문이 달라진 경우는 전체 40개 중 7개였고, 원래 기대값과의 일치는 25개에서 21개로 줄었다. 이미지를 바꿨을 때 일부 응답은 달라졌으나, 이 시험만으로 모델이 올바른 스팟을 근거로 선택했는지는 알 수 없다.

[이미지 교체 대조 결과](../../artifacts/reading11/smol-validation/image-swap/agreement.json)

## 학습 재현 환경

CPU 실행은 Apple M4 Pro 메모리 24GB, PyTorch 2.9.0, torchvision 0.24.0, Transformers 5.26.0, PEFT 0.22.0, Accelerate 1.16.0, safetensors 0.8.0, num2words 0.5.14에서 수행했다. 소규모 비교는 `--train-limit 8 --eval-limit 5`를 사용한다. 본 비교는 두 옵션을 생략해 학습 분할 320장·검증 분할 50장을 선택한다. 어댑터 목표는 언어 모델 Q·V 투영, rank 8, alpha 16이다. AdamW 학습률은 0.0001, 배치 크기 1, 학습 1회, 시드는 11이다.

```bash
export OMP_NUM_THREADS=4 HF_HUB_OFFLINE=1
python docs/benchmark/reading11/compare.py "$HOME/Desktop/dataset/dot_dataset" build/reading11/inputs.jsonl "$SNAPSHOT" "$OUTPUT" --device cpu
```

저장된 어댑터는 새 출력 디렉터리를 지정하고 위 명령에 `--adapter <어댑터 디렉터리>`를 붙여 재평가한다. `--swap-validation-images`를 함께 주면 검증 이미지 교체 실험을 재현한다.

## 이 Mac에서 MPS를 확인한 결과

macOS 27.2.1의 시스템 하드웨어 보고서는 Apple M4 Pro 16코어 GPU와 Metal 지원을 표시했다. 동일한 arm64 Python의 PyTorch 2.9.0에서 `torch.backends.mps.is_built()`는 True, `is_available()`은 False, `torch.mps.device_count()`는 0이었고 실제 MPS 텐서 생성도 실패했다. Apple 안내에 따라 CoreGraphics와 Metal을 명시적으로 링크한 독립 프로그램으로 재확인했다. 이 세션에서는 `CGMainDisplayID()=0`, `MTLCreateSystemDefaultDevice()=nil`, `MTLCopyAllDevices().count=0`이었다. 이 결과는 현재 실행 세션의 장치 열거 범위에 해당한다. 일반 로그인 터미널의 GPU 가시성은 별도 대조 항목이다.

[PyTorch 2.9 MPS 문서](https://docs.pytorch.org/docs/2.9/notes/mps.html) · [Apple Metal 기본 장치 API](https://developer.apple.com/documentation/metal/mtlcreatesystemdefaultdevice())

Gemma 4 E2B IT의 공식 10,246,621,918바이트 파일도 LFS SHA-256 `2db5482b20d746879bb3ef79b5203e9075a2e2b98f54ec7c2f281c1477ddc550`와 일치했다. GPU 없이 진행하는 것으로 결정해 Mac CPU를 사용한다. 소규모 기반 평가에서는 4장 모두 마크다운 또는 추가 JSON 구조를 생성해 정확 일치는 0/4였고, 1장은 QC에서 보류됐다.

## Gemma CPU 전체 비교 결과

12월 4일에 시작한 Mac CPU 학습을 80스텝과 224스텝 체크포인트에서 이어서 진행했고, 12월 5일에 320장으로 1회 학습을 마쳤다. 학습 로그의 마지막 스텝은 320/320이다. 아래 정확 일치는 생성 JSON의 좌우 레인 코드가 모두 정답인 이미지 수다.

| 합성 검증 50장 | 생성 | QC 보류 | 좌우 코드 정확 일치 |
|---|---:|---:|---:|
| 기반 모델 | 40장 | 10장 | 0/40 |
| LoRA 적용 후 | 40장 | 10장 | 37/40 (92.5%) |

최종 `adapter_model.safetensors`의 SHA-256은 `dbb18fe3617c8a1dbcc1ec065cd409d363d424db41f125ba22d19b0c836a61e0`이며 보고서와 보관본의 해시가 일치했다.

에뮬레이터에서는 Mac이 생성한 원문으로 앱의 검증기를 시험했다. 기반 모델 출력 40건의 Tier B 전환 확인 · LoRA 적용 후 출력 40건의 Tier B 전환 확인.

[학습 보고서](../../artifacts/reading11/gemma-validation/report.json) · [학습 후 생성 원문](../../artifacts/reading11/gemma-validation/adapted.jsonl)
