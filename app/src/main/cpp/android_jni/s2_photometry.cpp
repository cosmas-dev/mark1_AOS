#include <jni.h>
#include <algorithm>
#include <array>
#include <cmath>
#include <vector>

namespace {
// Area of the largest compact, enclosed bright island inside the reaction disk.
// Components intersecting the disk boundary can be edge glare.
int brightIsland(std::vector<unsigned char>& mask, int radius) {
    const int side = 2 * radius + 1;
    int largest = 0;
    std::vector<int> pending;
    for (int start = 0; start < side * side; ++start) {
        if (!mask[start]) continue;
        pending.push_back(start);
        mask[start] = 0;
        int count = 0, left = side, right = 0, top = side, bottom = 0;
        bool hitsEdge = false;
        while (!pending.empty()) {
            const int at = pending.back();
            pending.pop_back();
            int x = at % side, y = at / side;
            ++count;
            left = std::min(left, x);
            right = std::max(right, x);
            top = std::min(top, y);
            bottom = std::max(bottom, y);
            int dx = x - radius, dy = y - radius;
            if (dx * dx + dy * dy >= (radius-1) * (radius-1)) hitsEdge = true;
            auto visit = [&](int index) {
                if (mask[index]) { mask[index] = 0; pending.push_back(index); }
            };
            if (x > 0) visit(at-1);
            if (x+1 < side) visit(at+1);
            if (y > 0) visit(at-side);
            if (y+1 < side) visit(at+side);
        }
        const int w = right-left+1, h = bottom-top+1;
        if (!hitsEdge && std::max(w,h) <= 2*std::min(w,h) && count*2 >= w*h)
            largest = std::max(largest, count);
    }
    return largest;
}

std::array<double,5> measure(const std::vector<float>& image, int width, int cx, int cy,
                             int spot, int inner, int outer, double bubbleContrast) {
    double mean = 0.0, m2 = 0.0;
    int ringArea = 0;
    for (int y = -outer; y <= outer; ++y) {
        for (int x = -outer; x <= outer; ++x) {
            const int r2 = x*x + y*y;
            if (r2 < inner*inner || r2 > outer*outer) continue;
            const double pixel = image[(cy+y)*width+cx+x];
            const double delta = pixel-mean;
            mean += delta / ++ringArea;
            m2 += delta * (pixel-mean);
        }
    }
    const int side = 2*spot+1;
    std::vector<unsigned char> bright(side*side);
    double sum = 0.0;
    int area = 0;
    for (int y = -spot; y <= spot; ++y) {
        for (int x = -spot; x <= spot; ++x) {
            if (x*x + y*y > spot*spot) continue;
            const double pixel = image[(cy+y)*width+cx+x];
            sum += pixel;
            ++area;
            bright[(y+spot)*side+x+spot] = pixel-mean >= bubbleContrast;
        }
    }
    return {std::max(0.0, area*mean - sum), double(area), mean,
            std::sqrt(std::max(0.0, m2/ringArea)), double(brightIsland(bright, spot))};
}
}

extern "C" JNIEXPORT jdoubleArray JNICALL
Java_com_cosmasbio_mark1_analyzer_NativeIvdAnalyzer_nativeMeasureSpots(
    JNIEnv* env, jobject, jfloatArray normalized, jint width, jint height, jintArray centers,
    jint spot, jint inner, jint outer, jdouble bubbleContrast) {
    if (!normalized || !centers || width != 814 || height != 933 ||
        env->GetArrayLength(normalized) != width*height || env->GetArrayLength(centers) != 8 ||
        spot < 1 || inner <= spot || outer <= inner || outer >= width/2 ||
        !std::isfinite(bubbleContrast) || bubbleContrast <= 0) return nullptr;
    jint xy[8];
    env->GetIntArrayRegion(centers, 0, 8, xy);
    for (int n = 0; n < 8; n += 2)
        if (xy[n] < outer || xy[n] >= width-outer || xy[n+1] < outer || xy[n+1] >= height-outer)
            return nullptr;
    try {
        std::vector<float> image(width*height);
        env->GetFloatArrayRegion(normalized, 0, width*height, image.data());
        if (env->ExceptionCheck() || std::any_of(image.begin(), image.end(),
            [](float v) { return !std::isfinite(v) || v < 0; })) return nullptr;
        std::array<double,20> result{};
        for (int i = 0; i < 4; ++i) {
            const auto values = measure(image, width, xy[2*i], xy[2*i+1], spot, inner, outer, bubbleContrast);
            std::copy(values.begin(), values.end(), result.begin() + 5*i);
        }
        jdoubleArray out = env->NewDoubleArray(result.size());
        if (out) env->SetDoubleArrayRegion(out, 0, result.size(), result.data());
        return out;
    } catch (const std::bad_alloc&) {
        env->ThrowNew(env->FindClass("java/lang/OutOfMemoryError"), "S2 photometry buffer");
        return nullptr;
    }
}
