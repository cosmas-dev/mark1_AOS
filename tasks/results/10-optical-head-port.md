# 10 · 정량·QC 헤드 학습과 모바일 이식

2026-12-04 · **합성 광학 헤드의 학습·변환·Android 이식 검증 완료. 실물 독립 평가와 기준 단말 검증 대기.**

기존 학습 폴더에서 선형 CNN의 C·T선 존재·중심 위치 학습, 4스팟 CNN의 존재·중심 위치 학습, seed 22 INT8 변환과 Android 검증을 확인했다. 2026-11-23에는 이 4스팟 모델이 mark1_native debug에 연결돼 스팟 존재와 대조점에 따른 레인 유효성을 표시했다. 근거는 외부 학습 폴더의 `lfa_cnn/model.py`, `dot_cnn/model.py`, `LFA_PROGRESS.md`, `results/dot_cnn/phones/android_report.json`이다.

이번 10번은 같은 합성 500장과 기존 분할을 재사용해 **T/C 합성 강도비의 세 분위수**를 추정하는 별도의 7,184바이트 float32 TFLite 그래프를 학습했다. 대조점(C) 결손도 다시 학습했으므로 이 부분은 기존 모델의 레인 유효성 기능과 겹친다. 새 데이터 확보나 기존 CNN 대비 성능 향상을 검증한 작업은 아니다. 모델 파일은 Android 계측 APK에만 넣었다. 일반 앱의 검사 화면이나 CES 시연 판독에는 연결하지 않았다.

## 학습에 사용한 근거

외부 학습 폴더의 4스팟 합성 이미지 500장과 라벨을 사용했다. 학습 400장, 검증 50장, 최종 시험 50장의 ID·원본 해시를 점검했다. 한 카트리지 사진에서 파생한 이미지라 실물 검체·lot 일반화는 이번 지표의 범위 밖이다.

- **정량 시험 목표값**은 생성기에 지정한 T 강도 ÷ C 강도다. T가 없으면 0으로 두고, C가 없는 레인은 회귀 손실에서 제외했다. 그래프는 각 레인의 5·50·95 분위수를 학습한다. 검증 50장에서 구간 확장량을 정한 뒤 최종 시험을 열었다.
- **학습한 QC**는 레인별 C 결손이다. 양쪽 모두 결손이면 `INV-C-ALL`, 한쪽만 결손이면 해당 레인에 `INV-C1`을 낸다. 약대조·배경·기포·촬영불량에 대한 실물 정답 라벨은 확보 전이다. 어댑터는 S2에서 이미 발견한 QC를 설명 입력에 전달한다.
- **이식용 구간**은 합성 강도비 중앙값 0.25·0.75를 경계로 한 LOW/MID/HIGH와 결손 INVALID다. 임상 밴드 및 농도는 미측정이다.

[학습·변환 코드](../../docs/benchmark/head10/train.py) · [동결 이미지·기대 출력](../../app/src/androidTest/assets/head10/golden.json) · [시험 세트 평가 코드](../../docs/benchmark/head10/evaluate.py)

## 입력·출력 계약

| 텐서 | 형상과 의미 |
|---|---|
| 전역 창 | float32 `[1,448,448,1]`. 정렬된 회색조 창을 픽셀 중심 기준 최근접으로 축소한다. S1 백색 보정값의 영상 입력 상한은 1이다. |
| 스팟 타일 | float32 `[4,224,224,1]`. L1.C, L1.T, L2.C, L2.T 순서. 저장된 중심에서 128×128을 잘라 224×224로 확장한다. 잘린 타일을 임의 패딩하지 않는다. |
| 광학 측정 | float32 `[2,2]`. 레인별 T/C와 측정 가능 마스크. 결측은 [0,0], 실제 측정값 0은 [0,1]이다. 학습 영상은 같은 위치의 원·배경 고리로 이 입력을 구성했다. |
| 헤드 출력 | float32 `[2,4]`. 레인별 강도비 p05·p50·p95와 C 결손 점수. 독립 그래프는 전역 밝기, 타일 중심·주변 밝기 차, 광학 측정을 사용한다. |
| 설명 모델에 전달할 구조 | 원본·모델 SHA-256, 전역·네 스팟 참조, 레인별 헤드·근거 참조, 누적 QC 코드. 측정 참조 8칸은 각 레인의 C·T·분위수·QC 순서다. QC 레인의 분위수 참조와 미승인 임상 밴드 참조는 비운다. |

Android 개발 어댑터는 S1·S2의 검사 ID, 원본 해시, 정렬 버전, 측광 알고리즘을 대조한다. 보류 입력은 헤드를 실행하지 않으며, 레인 배열 순서가 바뀌어도 저장된 레인 ID로 타일을 구성한다. 설명 입력의 참조 슬롯을 고정했고, 실제 Projector 임베딩·SLM 추론 및 후보 인코더 내부 특징 직결은 아직 검증 전이다. [Android 어댑터](../../app/src/debug/java/com/cosmasbio/mark1/analyzer/OpticalHeadReplay.kt)

## 무엇이 일치했나

| 시험 | 결과 |
|---|---|
| 합성 정답과 모델 비교 | 100레인 중 정상 대조점 88개, 결손 12개였다. 결손은 12/12 검출, 정상 레인 오검출은 0/88이었다. 정상 대조점 레인의 강도비 중앙값 평균절대오차는 0.0391, 예측 구간에 들어온 값은 87/88(98.9%)이었다. 이 피복률은 계획의 실물 lot 목표 88–92%를 검증한 수치로 사용할 수 없다. |
| TensorFlow → TFLite | 시험용 구간·QC가 일치했다. 변환 대조는 최종 시험 50장과 기존 앱 회귀용 검증 3장에서 수행했고, 전체 53장의 최대 원소 절대차는 2.39×10⁻⁷ 미만이었다. 별도 경로에 다시 학습·변환한 모델과 기대 출력 파일도 각각 바이트가 일치했다. |
| Android 15 에뮬레이터 | 일반 debug 앱에서 시험 PNG 50장을 직접 디코딩하고 입력 텐서를 다시 구성해 100레인의 시험용 구간·QC가 모두 일치했다. Python TensorFlow와의 최대 절대차는 1.44×10⁻⁶ 미만이었다. 별도로 모델 해시 불일치, 잘못된 입력, S1 보류, S2 보류, 원본 불일치, 레인 역순, 기존 기포 QC 보존도 점검했다. |
| Apple | Swift 어댑터를 iOS arm64 실기기용과 시뮬레이터용으로 컴파일·링크했다. 같은 Swift 소스를 macOS CPU에서 실행해 Python이 준비한 입력 텐서 50장의 100레인 시험용 구간·QC가 모두 일치했다. 최대 절대차는 1.44×10⁻⁶ 미만이었다. iOS 시뮬레이터 서비스 연결이 거절돼 iOS 실행·이미지 전처리·성능 실측은 남아 있다. |

[계측 시험 코드](../../app/src/androidTest/java/com/cosmasbio/mark1/analyzer/OpticalHeadReplayTest.kt) · [Swift 추론 어댑터](../../docs/benchmark/head10/apple/OpticalHead.swift) · [실행 수치·모델 해시](10-head-evidence.json)

## 시간·메모리와 회귀 시험

Pixel 9 API 35 에뮬레이터에서 모델 적재는 17.3ms, 시험 이미지 50장의 처리시간 p95는 **35.4ms**였다. 측정 구간은 메모리에 있는 PNG의 해시·디코딩부터 광학 입력 구성, 헤드 실행, 설명 입력 생성까지다. 계측 프로세스 전체의 최대 상주 메모리(VmHWM)는 **443.8 MiB**였다. 이 값에는 테스트와 Android 런타임 메모리가 포함된다. 리더 수신·S1·SLM·화면 표시가 포함된 실기기 종단간 지표는 미측정이다.

일반 debug·계측·release APK 빌드가 성공했고, Android 회귀 시험 **47건**이 통과했다. APK 내부를 열어 시험 모델이 계측 APK에만 있는 것을 확인했다. 11월 27일 CES APK도 동결 해시가 일치했다. [에뮬레이터 실행 원문](10-emulator-instrumentation.txt)

## 재현과 다음 검증

프로젝트 루트에서 기존 학습 환경을 사용한다. 학습 결과를 임시 경로에 생성해 동결 결과와 대조할 수 있다.

```bash
dataset="$HOME/Desktop/dataset"
py="$dataset/.venv311/bin/python"
assets=app/src/androidTest/assets/head10
TF_NUM_INTRAOP_THREADS=1 TF_NUM_INTEROP_THREADS=1 "$py" docs/benchmark/head10/train.py "$dataset" /tmp/head10-retrain
cmp /tmp/head10-retrain/synthetic-head.tflite "$assets/synthetic-head.tflite"
"$py" docs/benchmark/head10/evaluate.py "$dataset" "$assets" --apple-inputs /tmp/head10-tensors
```

Android 계측 클래스는 `OpticalHeadReplayTest`다. 인수 없이 실행하면 기존 APK의 검증 PNG 3장을 읽는다. 일반 debug 앱의 캐시 `head10/`에 외부 학습 폴더의 `dot_dataset/images/test/*.png` 50장을 넣고 `-e head10Full true`로 실행하면 전체 시험과 시간 측정을 반복한다. Apple은 [재현 스크립트](../../docs/benchmark/head10/apple/replay.zsh)에 기존 Swift 패키지의 `artifacts/litert-swift` 경로, 계측 자산 폴더, 생성한 텐서 폴더를 순서대로 전달한다.

10번의 운영 완료 조건에는 06·09번의 실물 교정·짝 검체, 결함별 정답, 승인된 lot별 밴드 정책이 필요하다. 이 자료로 임상 밴드·QC와 예측구간 피복을 평가하고, 대상 Android·iPhone에서 전체 경로의 p95와 피크 메모리를 측정해야 한다.
