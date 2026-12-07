#include <jni.h>
#include <opencv2/calib3d.hpp>
#include <opencv2/features2d.hpp>
#include <opencv2/imgcodecs.hpp>
#include <opencv2/imgproc.hpp>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstring>
#include <set>
#include <vector>

namespace {
const cv::Size frameSize(1700, 1700);
const cv::Size windowSize(814, 933);

cv::Mat readGrayPng(JNIEnv* env, jbyteArray bytes, const cv::Size& size) {
    const int length = env->GetArrayLength(bytes);
    if (length < 33 || length > 24 * 1024 * 1024) return {};
    std::vector<uchar> data(length);
    env->GetByteArrayRegion(bytes, 0, length, reinterpret_cast<jbyte*>(data.data()));
    const uchar signature[] = {137,80,78,71,13,10,26,10};
    auto uint32At = [&](int i) {
        return (uint32_t(data[i]) << 24) | (uint32_t(data[i+1]) << 16) |
               (uint32_t(data[i+2]) << 8) | data[i+3];
    };
    if (memcmp(data.data(), signature, 8) || memcmp(data.data()+12, "IHDR", 4) ||
        uint32At(16) != uint32_t(size.width) || uint32At(20) != uint32_t(size.height) ||
        data[24] != 8) return {};
    cv::Mat image = cv::imdecode(data, cv::IMREAD_UNCHANGED);
    if (image.size() != size || image.depth() != CV_8U) return {};
    if (image.channels() == 1) return image;
    if (image.channels() == 4) {
        cv::Mat alpha;
        cv::extractChannel(image, alpha, 3);
        if (cv::countNonZero(alpha != 255)) return {};
    } else if (image.channels() != 3) return {};
    cv::Mat gray;
    cv::cvtColor(image, gray, image.channels() == 3 ? cv::COLOR_BGR2GRAY : cv::COLOR_BGRA2GRAY);
    return gray;
}

// Only fixed kit markings in the four reference rectangles contribute features.
const char* align(const cv::Mat& frame, const cv::Mat& reference, const cv::Mat& white,
                  const std::array<cv::Rect, 4>& zones, double maxError, double minRatio,
                  int whiteFloor, cv::Mat& corrected, cv::Mat& transform) {
    cv::Mat mask = cv::Mat::zeros(windowSize, CV_8U);
    for (auto zone : zones) mask(zone).setTo(255);
    auto detector = cv::ORB::create(3500, 1.2f, 4);
    std::vector<cv::KeyPoint> refPoints, framePoints;
    cv::Mat refDesc, frameDesc;
    detector->detectAndCompute(reference, mask, refPoints, refDesc);
    detector->detectAndCompute(frame, cv::noArray(), framePoints, frameDesc);
    if (refDesc.rows < 2 || frameDesc.rows < 2) return "MISSING_ANCHOR";

    // Require an unambiguous nearest neighbour in both directions.
    cv::BFMatcher matcher(cv::NORM_HAMMING);
    std::vector<std::vector<cv::DMatch>> forward, reverse;
    matcher.knnMatch(refDesc, frameDesc, forward, 2);
    matcher.knnMatch(frameDesc, refDesc, reverse, 2);
    auto clearMatch = [](const auto& pair) {
        return pair.size() == 2 && pair[0].distance < 0.75f * pair[1].distance;
    };
    std::vector<cv::Point2f> src, dst;
    std::vector<int> zoneIndex;
    std::set<std::pair<int,int>> distinct;
    for (const auto& pair : forward) {
        if (!clearMatch(pair)) continue;
        auto match = pair[0];
        const auto& back = reverse[match.trainIdx];
        if (!clearMatch(back) || back[0].trainIdx != match.queryIdx) continue;
        auto p = refPoints[match.queryIdx].pt;
        // Keep descriptors away from the boundary of the printed reference region.
        int radius = cvCeil(refPoints[match.queryIdx].size * 0.72);
        cv::Point center(cvRound(p.x), cvRound(p.y));
        int zone = 0;
        while (zone < 4 && !(zones[zone].contains(center - cv::Point(radius,radius)) &&
                             zones[zone].contains(center + cv::Point(radius,radius)))) ++zone;
        if (zone == 4 || !distinct.emplace(center.x, center.y).second) continue;
        src.push_back(p);
        dst.push_back(framePoints[match.trainIdx].pt);
        zoneIndex.push_back(zone);
    }
    if (src.size() < 16) return "MISSING_ANCHOR";
    cv::Mat inliers;
    transform = cv::findHomography(src, dst, cv::RANSAC, maxError, inliers);
    if (transform.empty() || !cv::checkRange(transform)) return "LOW_CONFIDENCE";
    std::array<int,4> total{};
    for (int zone : zoneIndex) ++total[zone];
    if (*std::min_element(total.begin(), total.end()) < 4) return "MISSING_ANCHOR";
    std::vector<cv::Point2f> projected;
    auto supported = [&](const cv::Mat& candidate) {
        std::array<int,4> kept{};
        cv::perspectiveTransform(src, projected, candidate);
        for (size_t i = 0; i < src.size(); ++i)
            if (inliers.at<uchar>(int(i)) && cv::norm(projected[i] - dst[i]) <= maxError)
                ++kept[zoneIndex[i]];
        for (int i = 0; i < 4; ++i)
            if (kept[i] < 4 || kept[i] < minRatio * total[i]) return false;
        return true;
    };
    if (!supported(transform)) return "LOW_CONFIDENCE";
    // Refine only the geometric consensus. An ORB corner refined independently
    // in the two images can snap to different edges of the same printed feature.
    auto preciseSrc = src, preciseDst = dst;
    const cv::TermCriteria stop(cv::TermCriteria::COUNT | cv::TermCriteria::EPS, 15, 0.02);
    cv::cornerSubPix(reference, preciseSrc, {3,3}, {-1,-1}, stop);
    cv::cornerSubPix(frame, preciseDst, {3,3}, {-1,-1}, stop);
    cv::perspectiveTransform(preciseSrc, projected, transform);
    std::vector<cv::Point2f> fitSrc, fitDst;
    std::array<int,4> fitCount{};
    for (size_t i = 0; i < src.size(); ++i) {
        if (inliers.at<uchar>(int(i)) && cv::norm(projected[i] - preciseDst[i]) <= maxError) {
            fitSrc.push_back(preciseSrc[i]);
            fitDst.push_back(preciseDst[i]);
            ++fitCount[zoneIndex[i]];
        }
    }
    if (*std::min_element(fitCount.begin(), fitCount.end()) >= 4) {
        auto refined = cv::findHomography(fitSrc, fitDst, 0);
        if (!refined.empty() && cv::checkRange(refined) && supported(refined)) transform = refined;
    }
    const float x = float(reference.cols-1), y = float(reference.rows-1);
    cv::perspectiveTransform(std::vector<cv::Point2f>{{0,0},{x,0},{x,y},{0,y}}, projected, transform);
    if (!cv::isContourConvex(projected) || cv::contourArea(projected, true) <= 0)
        return "INVALID_ORIENTATION";
    for (auto p : projected)
        if (!(p.x >= 0 && p.y >= 0 && p.x <= frame.cols-1 && p.y <= frame.rows-1))
            return "OUTSIDE_FRAME";

    // Divide in sensor coordinates before interpolating. Reject any invalid contributing
    // white pixel, even when its interpolation weight is too small to survive 8-bit rounding.
    corrected.create(windowSize, CV_32F);
    const auto h = cv::Matx33d(transform);
    for (int row = 0; row < corrected.rows; ++row) {
        float* output = corrected.ptr<float>(row);
        for (int col = 0; col < corrected.cols; ++col) {
            const cv::Vec3d sensor = h * cv::Vec3d(col, row, 1);
            const double sx = sensor[0] / sensor[2], sy = sensor[1] / sensor[2];
            if (!(sx >= 0 && sy >= 0 && sx <= frame.cols-1 && sy <= frame.rows-1))
                return "OUTSIDE_FRAME";
            int left = int(sx), top = int(sy);
            double dx = sx - left, dy = sy - top;
            double value = 0;
            for (int j = 0; j < 2; ++j) {
                int y = std::min(top + j, frame.rows - 1);
                for (int i = 0; i < 2; ++i) {
                    const double weight = (i ? dx : 1-dx) * (j ? dy : 1-dy);
                    if (weight == 0) continue;
                    int x = std::min(left + i, frame.cols - 1);
                    int illumination = white.at<uchar>(y, x);
                    if (illumination < whiteFloor || illumination == 255) return "INVALID_WHITE";
                    value += weight * frame.at<uchar>(y, x) / illumination;
                }
            }
            output[col] = float(value);
        }
    }
    return "ALIGNED";
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_cosmasbio_mark1_analyzer_NativeIvdAnalyzer_nativeAlignKit(
    JNIEnv* env, jobject, jbyteArray image, jbyteArray ref, jbyteArray whiteRef,
    jintArray rectangles, jdouble maxError, jdouble minRatio, jint whiteFloor,
    jfloatArray pixels, jdoubleArray matrix) {
    auto status = [&](const char* reason) { return env->NewStringUTF(reason); };
    try {
        if (env->GetArrayLength(rectangles) != 16 || env->GetArrayLength(matrix) != 9 ||
            env->GetArrayLength(pixels) != windowSize.area() || !(maxError > 0 && maxError <= 10) ||
            !(minRatio > 0 && minRatio <= 1) || whiteFloor < 1 || whiteFloor >= 255)
            return status("INVALID_PROFILE");
        jint values[16];
        env->GetIntArrayRegion(rectangles, 0, 16, values);
        std::array<cv::Rect,4> zones;
        for (int i = 0; i < 4; ++i) {
            auto v = values + 4*i;
            if (v[0] < 0 || v[1] < 0 || v[2] <= 0 || v[2] > windowSize.width ||
                v[3] <= 0 || v[3] > windowSize.height || v[0] > windowSize.width - v[2] ||
                v[1] > windowSize.height - v[3]) return status("INVALID_PROFILE");
            zones[i] = cv::Rect(v[0],v[1],v[2],v[3]);
            for (int j = 0; j < i; ++j)
                if (!(zones[j] & zones[i]).empty()) return status("INVALID_PROFILE");
        }
        auto frame = readGrayPng(env, image, frameSize);
        if (frame.empty()) return status("INVALID_FRAME");
        auto reference = readGrayPng(env, ref, windowSize);
        if (reference.empty()) return status("INVALID_PROFILE");
        auto white = readGrayPng(env, whiteRef, frameSize);
        if (white.empty()) return status("INVALID_WHITE");
        cv::Mat normalized, homography;
        const char* reason = align(frame, reference, white, zones, maxError, minRatio, whiteFloor,
                                   normalized, homography);
        if (strcmp(reason, "ALIGNED") == 0) {
            env->SetFloatArrayRegion(pixels, 0, normalized.total(), normalized.ptr<float>());
            env->SetDoubleArrayRegion(matrix, 0, 9, homography.ptr<double>());
        }
        return status(reason);
    } catch (const std::exception&) {
        return status("ALIGNMENT_FAILED");
    }
}
