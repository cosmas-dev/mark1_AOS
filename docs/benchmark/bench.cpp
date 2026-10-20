// Stage-level benchmark of the exact production analyzer (ivd_strip_analyzer.cpp, unmodified).
// `private` is opened only so the per-stage private helpers can be timed individually.
#define private public
#include "ivd_strip_analyzer.hpp"
#undef private
#include "ivd_strip_analyzer.cpp"

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <map>
#include <string>
#include <sys/resource.h>

using Clock = std::chrono::steady_clock;
static double ms(Clock::time_point a, Clock::time_point b) {
    return std::chrono::duration<double, std::milli>(b - a).count();
}

struct Stage { std::string name; double ms; };

static std::vector<Stage> runStaged(const ivd::StripAnalyzer& an, const std::string& path, const std::string& outdir) {
    std::vector<Stage> st;
    auto t0 = Clock::now();
    cv::Mat img_bgr = cv::imread(path, cv::IMREAD_COLOR);
    auto t1 = Clock::now(); st.push_back({"S1 imread(JPEG decode)", ms(t0, t1)});

    cv::Mat g8; cv::cvtColor(img_bgr, g8, cv::COLOR_BGR2GRAY);
    auto t2 = Clock::now(); st.push_back({"S2 cvtColor BGR->GRAY", ms(t1, t2)});

    cv::Mat g64; g8.convertTo(g64, CV_64F);
    auto t3 = Clock::now(); st.push_back({"S3 convertTo CV_64F (full frame)", ms(t2, t3)});

    cv::Rect raw = an.detectStripWindow(g64);
    auto t4 = Clock::now(); st.push_back({"S4 detectStripWindow (thresh+morph+contours)", ms(t3, t4)});

    cv::Rect roi = ivd::clampRect(an.applyRoiMargins(raw), g64.cols, g64.rows);
    cv::Mat roi_gray = g64(roi).clone();
    cv::Mat roi_bgr = img_bgr(roi).clone();
    std::vector<cv::Mat> ch; cv::split(roi_bgr, ch);
    cv::Mat b, g, r;
    ch[0].convertTo(b, CV_64F); ch[1].convertTo(g, CV_64F); ch[2].convertTo(r, CV_64F);
    double mx = 0; cv::minMaxLoc(roi_gray, nullptr, &mx);
    cv::Mat gray_inv = mx - roi_gray;
    cv::Mat color_diff = -((g + b) / 2.0 - r);
    auto t5 = Clock::now(); st.push_back({"S5 ROI crop+split+channel math (64F)", ms(t4, t5)});

    auto pg = ivd::StripAnalyzer::meanProfileByRows(gray_inv);
    auto pc = ivd::StripAnalyzer::meanProfileByRows(color_diff);
    int cc = roi.width / 2;
    auto sg = ivd::matRowColumnToVector(gray_inv, cc);
    auto sc = ivd::matRowColumnToVector(color_diff, cc);
    auto t6 = Clock::now(); st.push_back({"S6 1D profile extraction", ms(t5, t6)});

    std::vector<std::pair<std::string, std::vector<double>>> chans = {
        {"a", sg}, {"b", sc}, {"c", pg}, {"d", pc}};
    double best = -1; ivd::ChannelResult br; ivd::H1SplitInfo bh; std::string bn;
    for (auto& [n, p] : chans) {
        auto res = an.analyzeChannel(p, n);
        auto h1 = an.validateH1Split(res);
        double s = res.t_line ? res.t_line->snr : -1;
        if (s > best) { best = s; bn = n; br = std::move(res); bh = h1; }
    }
    auto t7 = Clock::now(); st.push_back({"S7 analyzeChannel x4 (median/SG/peaks)", ms(t6, t7)});

    ivd::StripReport rep; rep.image_path = path; rep.image_width = img_bgr.cols; rep.image_height = img_bgr.rows;
    rep.roi = roi; rep.best_channel = bn; rep.target_channel = br; rep.h1 = bh;
    rep.report_json = ivd::StripAnalyzer::toJson(rep);
    std::ofstream f(outdir + "/bench_report.json", std::ios::binary); f << rep.report_json; f.close();
    auto t8 = Clock::now(); st.push_back({"S8 JSON serialize + file write", ms(t7, t8)});
    st.push_back({"TOTAL(staged)", ms(t0, t8)});
    return st;
}

int main(int argc, char** argv) {
    if (argc < 4) { fprintf(stderr, "usage: bench <image> <threads> <iters> [csv]\n"); return 1; }
    std::string path = argv[1]; int threads = atoi(argv[2]); int iters = atoi(argv[3]);
    bool csv = argc > 4;
    cv::setNumThreads(threads);
    ivd::StripAnalyzer an;
    std::string outdir = ".";
    // warm-up (page-in libs, JPEG tables, allocator)
    for (int i = 0; i < 3; ++i) an.analyze(path, std::nullopt, outdir, "warm");

    // end-to-end via the real production entry point
    std::vector<double> e2e;
    for (int i = 0; i < iters; ++i) {
        auto a = Clock::now(); auto rep = an.analyze(path, std::nullopt, outdir, "e2e"); auto b = Clock::now();
        e2e.push_back(ms(a, b));
        if (i == 0 && !csv) printf("%s", rep.report_json.c_str());
    }
    // staged
    std::map<std::string, std::vector<double>> acc; std::vector<std::string> order;
    for (int i = 0; i < iters; ++i) {
        auto st = runStaged(an, path, outdir);
        for (auto& s : st) { if (!acc.count(s.name)) order.push_back(s.name); acc[s.name].push_back(s.ms); }
    }
    auto stats = [](std::vector<double> v, double& mean, double& med, double& mn, double& mx, double& p95) {
        std::sort(v.begin(), v.end()); mean = 0; for (double x : v) mean += x; mean /= v.size();
        med = v[v.size() / 2]; mn = v.front(); mx = v.back(); p95 = v[std::min(v.size() - 1, (size_t)(v.size() * 0.95))];
    };
    struct rusage ru; getrusage(RUSAGE_SELF, &ru);
    double mean, med, mn, mx, p95;
    if (csv) {
        // image,threads,iters,stage,mean_ms,median_ms,min_ms,max_ms,p95_ms
        for (auto& n : order) { stats(acc[n], mean, med, mn, mx, p95);
            printf("%s,%d,%d,%s,%.3f,%.3f,%.3f,%.3f,%.3f\n", path.c_str(), threads, iters, n.c_str(), mean, med, mn, mx, p95); }
        stats(e2e, mean, med, mn, mx, p95);
        printf("%s,%d,%d,TOTAL(e2e analyze),%.3f,%.3f,%.3f,%.3f,%.3f\n", path.c_str(), threads, iters, mean, med, mn, mx, p95);
        printf("%s,%d,%d,peak_rss_MB,%.1f,%.1f,%.1f,%.1f,%.1f\n", path.c_str(), threads, iters,
               ru.ru_maxrss / 1048576.0, ru.ru_maxrss / 1048576.0, ru.ru_maxrss / 1048576.0, ru.ru_maxrss / 1048576.0, ru.ru_maxrss / 1048576.0);
    } else {
        printf("\n== %s  threads=%d iters=%d ==\n", path.c_str(), threads, iters);
        for (auto& n : order) { stats(acc[n], mean, med, mn, mx, p95);
            printf("%-48s mean %8.2f  med %8.2f  min %8.2f  max %8.2f  p95 %8.2f ms\n", n.c_str(), mean, med, mn, mx, p95); }
        stats(e2e, mean, med, mn, mx, p95);
        printf("%-48s mean %8.2f  med %8.2f  min %8.2f  max %8.2f  p95 %8.2f ms\n", "TOTAL(e2e analyze)", mean, med, mn, mx, p95);
        printf("peak RSS: %.1f MB\n", ru.ru_maxrss / 1048576.0);
    }
    return 0;
}
