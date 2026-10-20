# 키트 판독 알고리즘 처리시간 벤치마크

`../D-FREE_SW_키트판독_처리시간_분석_2026-09-17.xlsx` 의 기준측정(베이스라인) 재현용.

- `bench.cpp` — `app/src/main/cpp/android_jni/src/ivd_strip_analyzer.cpp` 를 수정 없이 include 하여
  단계별(S1~S8) 및 종단간(`StripAnalyzer::analyze`) 소요시간을 측정. `private` 헬퍼를 단계별로 재려고
  `#define private public` 을 사용하므로 측정 전용 코드임.
- `results.csv`, `png_1700.csv` — 2026-09-17 Apple M4 Pro 측정 결과 (30회 반복, 워밍업 3회 제외).

## 빌드 (macOS, Homebrew OpenCV 5)

```bash
cp app/src/main/cpp/android_jni/include/ivd_strip_analyzer.hpp app/src/main/cpp/android_jni/src/ivd_strip_analyzer.cpp docs/benchmark/
cd docs/benchmark
export PKG_CONFIG_PATH=/opt/homebrew/opt/opencv/lib/pkgconfig
clang++ -std=c++17 -O2 -DNDEBUG -Wno-keyword-macro -include opencv2/geometry.hpp bench.cpp -o bench $(pkg-config --cflags --libs opencv5)
./bench strip_1700.jpg 1 30        # <이미지> <cv 스레드 수> <반복 수> [csv]
```

OpenCV 4.x 에서는 `-include opencv2/geometry.hpp` 를 빼고 `opencv4` 로 빌드한다.
테스트 이미지는 스트립 검출 조건(임계 180, 세로/가로비 >1.5)을 만족하는 합성 이미지(1700×1700 JPEG)를 사용했다.
