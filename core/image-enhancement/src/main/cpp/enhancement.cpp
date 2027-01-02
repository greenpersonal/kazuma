// Cleans up, upscales or redraws a page with small models, a band of rows at a time to bound memory.
#include <jni.h>
#include <android/asset_manager_jni.h>
#include <android/bitmap.h>
#include <android/log.h>
#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstring>
#include <omp.h>
#include <string>
#include <thread>
#include <vector>
#include "net.h"
#include "gpu.h"
#include "cpu.h"

using std::vector;
// Runs are numbered, so a late cancel never stops the run after the one it was meant for.
static std::atomic<int> cancelledRun{0};
static int currentRun = 0;
static int T = 4;  // threads for the image maths
struct Cancel {};
// How much of the run is done, from 0 to 1, going by the tiles the models have been over.
static std::atomic<float> progress{0};
static double now() { return std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now().time_since_epoch()).count(); }
// Until then the run rests between tiles, as the GPU can't draw the reader while it works on one.
static std::atomic<double> heldUntil{0};
static double heldMs = 0;
static void check() {
    const double start = now();
    while (true) {
        if (cancelledRun.load() >= currentRun) throw Cancel();
        const double left = heldUntil.load() - now();
        if (left <= 0) break;
        std::this_thread::sleep_for(std::chrono::duration<double, std::milli>(std::min(left, 10.)));
    }
    heldMs += now() - start;
}

struct Plane {
    int w = 0, h = 0; vector<float> d;
    Plane() {}
    Plane(int w_, int h_) : w(w_), h(h_), d((size_t) w_ * h_) {}
    float *row(int y) { return d.data() + (size_t) y * w; }
    const float *row(int y) const { return d.data() + (size_t) y * w; }
};
struct Rgb { Plane c[3]; Rgb() {} Rgb(int w, int h) { for (auto &p : c) p = Plane(w, h); } };
static inline float clamp01(float x) { return x < 0 ? 0 : x > 1 ? 1 : x; }

// ---- resizing: one weight list per output position, in whole-page coordinates ----
enum Kind { BILINEAR, CATROM, AREA };
struct Weights { vector<int> start, count; vector<float> w; int stride = 0; };
static double catrom(double x) { x = fabs(x); return x < 1 ? 1.5 * x * x * x - 2.5 * x * x + 1 : x < 2 ? -.5 * x * x * x + 2.5 * x * x - 4 * x + 2 : 0; }
static Weights weights(int n, int m, Kind k, int from, int to) {
    double s = (double) n / m; Weights W; int N = to - from;
    double f = k == CATROM ? std::max(s, 1.0) : 1.0, r = k == CATROM ? 2 * f : 1;
    W.stride = k == AREA ? (int) ceil(s) + 2 : (int) ceil(r) * 2 + 2;
    W.start.resize(N); W.count.resize(N); W.w.assign((size_t) N * W.stride, 0);
    for (int i = 0; i < N; i++) {
        float *o = &W.w[(size_t) i * W.stride]; int o0 = from + i;
        if (k == AREA) {
            double a = o0 * s, b = (o0 + 1) * s; int j0 = (int) a, j1 = std::min(n, (int) ceil(b - 1e-9));
            W.start[i] = j0; W.count[i] = j1 - j0;
            for (int j = j0; j < j1; j++) o[j - j0] = (float) ((std::min(b, j + 1.0) - std::max(a, (double) j)) / s);
        } else {
            double c = (o0 + .5) * s - .5; int a = (int) floor(c - r) + 1, b = (int) ceil(c + r) - 1; double sum = 0;
            int lo = std::min(std::max(a, 0), n - 1), hi = std::min(std::max(b, 0), n - 1); vector<double> v(hi - lo + 1, 0);
            for (int j = a; j <= b; j++) { double x = (j - c) / f, q = k == CATROM ? catrom(x) : std::max(0., 1 - fabs(x)); sum += q; v[std::min(std::max(j, 0), n - 1) - lo] += q; }
            W.start[i] = lo; W.count[i] = hi - lo + 1;
            for (size_t j = 0; j < v.size(); j++) o[j] = (float) (v[j] / sum);
        }
    }
    return W;
}
// src holds source rows from srcTop on; wy gives whole-page rows. Result clamped to 0..1 when clip.
static Plane resample(const Plane &src, int srcTop, const Weights &wx, const Weights &wy, bool clip) {
    int H = (int) wy.start.size(), W = (int) wx.start.size(); Plane o(W, H), rows(src.w, T);  // allocated here, as an error can't leave a parallel block
#pragma omp parallel num_threads(T)
    {
        float *t = rows.row(omp_get_thread_num());
#pragma omp for schedule(static)
        for (int y = 0; y < H; y++) {
            std::fill(t, t + src.w, 0.f); const float *w = &wy.w[(size_t) y * wy.stride];
            for (int j = 0; j < wy.count[y]; j++) {
                const float *s = src.row(std::min(std::max(wy.start[y] + j - srcTop, 0), src.h - 1)); float q = w[j];
                for (int x = 0; x < src.w; x++) t[x] += s[x] * q;
            }
            float *r = o.row(y);
            for (int x = 0; x < W; x++) {
                const float *q = &wx.w[(size_t) x * wx.stride], *s = t + wx.start[x]; float a = 0; int n = wx.count[x];
                for (int j = 0; j < n; j++) a += s[j] * q[j];
                r[x] = clip ? clamp01(a) : a;
            }
        }
    }
    return o;
}

// ---- small filters with mirrored edges (scipy "reflect") ----
static inline int mirror(int i, int n) { int p = 2 * n; i = ((i % p) + p) % p; return i < n ? i : p - 1 - i; }
static Plane conv(const Plane &a, const vector<float> &k, int r) {
    Plane t(a.w, a.h), o(a.w, a.h), rows(a.w + 2 * r, T);
#pragma omp parallel num_threads(T)
    {
#pragma omp for schedule(static)
        for (int y = 0; y < a.h; y++) {
            float *q = t.row(y); std::fill(q, q + a.w, 0.f);
            for (int j = -r; j <= r; j++) { const float *s = a.row(mirror(y + j, a.h)); float w = k[j + r]; for (int x = 0; x < a.w; x++) q[x] += s[x] * w; }
        }
        float *e = rows.row(omp_get_thread_num());
#pragma omp for schedule(static)
        for (int y = 0; y < a.h; y++) {
            const float *s = t.row(y); float *q = o.row(y);
            for (int x = -r; x < a.w + r; x++) e[x + r] = s[mirror(x, a.w)];
            std::fill(q, q + a.w, 0.f);
            for (int j = 0; j <= 2 * r; j++) { float w = k[j]; const float *p = e + j; for (int x = 0; x < a.w; x++) q[x] += p[x] * w; }
        }
    }
    return o;
}
static Plane gauss(const Plane &a, double s) {
    int r = (int) (4 * s + .5); vector<float> k(2 * r + 1); double t = 0;
    for (int i = -r; i <= r; i++) t += exp(-.5 * i * i / (s * s));
    for (int i = -r; i <= r; i++) k[i + r] = (float) (exp(-.5 * i * i / (s * s)) / t);
    return conv(a, k, r);
}
static Plane rank(const Plane &a, int size, bool mx) {
    int b = size / 2, f = size - 1 - b; Plane t(a.w, a.h), o(a.w, a.h), rows(a.w + size, T);
    auto pick = [mx](float x, float y) { return mx ? (x > y ? x : y) : (x < y ? x : y); };
#pragma omp parallel num_threads(T)
    {
#pragma omp for schedule(static)
        for (int y = 0; y < a.h; y++) {
            float *q = t.row(y); const float *s = a.row(mirror(y - b, a.h)); std::copy(s, s + a.w, q);
            for (int j = -b + 1; j <= f; j++) { s = a.row(mirror(y + j, a.h)); for (int x = 0; x < a.w; x++) q[x] = pick(q[x], s[x]); }
        }
        float *e = rows.row(omp_get_thread_num());
#pragma omp for schedule(static)
        for (int y = 0; y < a.h; y++) {
            const float *s = t.row(y); float *q = o.row(y);
            for (int x = -b; x < a.w + f; x++) e[x + b] = s[mirror(x, a.w)];
            std::copy(e, e + a.w, q);
            for (int j = 1; j < size; j++) { const float *p = e + j; for (int x = 0; x < a.w; x++) q[x] = pick(q[x], p[x]); }
        }
    }
    return o;
}
static inline float smooth(float x, float lo, float hi) { float t = clamp01((x - lo) / (hi - lo)); return t * t * (3 - 2 * t); }
// Where dots are less than about 3 page pixels apart.
static Plane fineDots(const Plane &Y) {
    int w = Y.w, h = Y.h; Plane xx(w, h), yy(w, h), xy(w, h), sq(w, h), d(w, h);
#pragma omp parallel for num_threads(T) schedule(static)
    for (int y = 0; y < h; y++) {
        const float *a = Y.row(mirror(y - 1, h)), *b = Y.row(y), *c = Y.row(mirror(y + 1, h)), *n = Y.row(std::min(y + 1, h - 1));
        float *X = xx.row(y), *V = yy.row(y), *Z = xy.row(y), *S = sq.row(y), *D = d.row(y);
        for (int x = 0; x < w; x++) {
            int l = x ? x - 1 : 0, r = x + 1 < w ? x + 1 : w - 1;
            float gx = ((a[r] - a[l]) + 2 * (b[r] - b[l]) + (c[r] - c[l])) / 8, gy = ((c[l] - a[l]) + 2 * (c[x] - a[x]) + (c[r] - a[r])) / 8;
            X[x] = gx * gx; V[x] = gy * gy; Z[x] = gx * gy; S[x] = b[x] * b[x];
            float dx = b[r] - b[x], dy = n[x] - b[x]; D[x] = dx * dx + dy * dy;
        }
    }
    xx = gauss(xx, 4); yy = gauss(yy, 4); xy = gauss(xy, 4); Plane m = gauss(Y, 4), s2 = gauss(sq, 4), gd = gauss(d, 4), es = gauss(d, 1.5);
    check();
    for (float &v : es.d) v = sqrtf(std::max(v, 0.f));
    Plane lo = rank(es, 9, false), hi = rank(es, 9, true), M(w, h);
#pragma omp parallel for num_threads(T) schedule(static)
    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
        float a = xx.row(y)[x], b = yy.row(y)[x], z = xy.row(y)[x], co = sqrtf((a - b) * (a - b) + 4 * z * z) / (a + b + 2e-4f);
        float v = std::max(s2.row(y)[x] - m.row(y)[x] * m.row(y)[x], 0.f), r = clamp01(gd.row(y)[x] / (4 * v + 1e-5f));
        float p = (float) M_PI / asinf(sqrtf(std::max(r, 1e-3f))), ev = lo.row(y)[x] / (hi.row(y)[x] + 1e-3f);
        M.row(y)[x] = (1 - smooth(co, .35f, .55f)) * smooth(sqrtf(v), .036f, .072f) * (1 - smooth(p, 2.6f, 3.4f)) * smooth(ev, .2f, .45f);
    }
    return gauss(rank(rank(M, 5, false), 18, true), 3);
}

// ---- models ----
struct Model {
    const char *name; int scale, pad, tile, align;
    ncnn::Net net; bool loaded = false;
    Model(const char *name_, int scale_, int pad_, int tile_, int align_) : name(name_), scale(scale_), pad(pad_), tile(tile_), align(align_) {}
};
struct Engine {
    // waifu2x takes sizes in fours. Its tiles are smaller as it needs the most memory.
    Model clean{"clean", 1, 16, 256, 1}, art{"artcnn", 2, 16, 256, 1}, colour{"esrgan", 2, 10, 256, 1}, grey{"waifu2x", 2, 18, 192, 4};
    bool gpu = false; AAssetManager *assets = nullptr; double loadMs = 0;
    // Each loads when a page first needs it, as preparing one for the GPU takes about a second
    void load(Model &m) {
        if (m.loaded) return;
        double t = now(); std::string path = std::string("enhancement/") + m.name;
        m.net.opt.use_vulkan_compute = gpu; m.net.opt.num_threads = T; m.net.opt.lightmode = true;
        if (gpu) m.net.set_vulkan_device(ncnn::get_default_gpu_index());
        if (m.net.load_param(assets, (path + ".param").c_str()) != 0 || m.net.load_model(assets, (path + ".bin").c_str()) != 0) throw std::string("A model could not be loaded");
        m.loaded = true; loadMs += now() - t;
    }
    void run(Model &m, const ncnn::Mat &in, ncnn::Mat &out) {
        check(); ncnn::Extractor ex = m.net.create_extractor(); ex.input("in0", in);
        if (ex.extract("out0", out) != 0 || out.empty()) throw std::string("the model did not run");
    }
};
static Engine *engine = nullptr;
static jobject assetsRef = nullptr;  // keeps the asset manager alive for the models loaded later
// Takes the progress from one value to another.
static vector<Plane> tiled(Engine &e, Model &model, const vector<const Plane *> &in, float from, float to) {
    e.load(model); const int scale = model.scale, tile = model.tile, PAD = model.pad;
    int w = in[0]->w, h = in[0]->h, C = (int) in.size(); vector<Plane> out; for (int c = 0; c < C; c++) out.emplace_back(w * scale, h * scale);
    auto padded = [&](int n) { return (n + 2 * PAD + model.align - 1) / model.align * model.align; };
    int done = 0, count = ((h + tile - 1) / tile) * ((w + tile - 1) / tile); progress = from;
    for (int y0 = 0; y0 < h; y0 += tile) for (int x0 = 0; x0 < w; x0 += tile) {
        int tw = std::min(tile, w - x0), th = std::min(tile, h - y0); ncnn::Mat m(padded(tw), padded(th), C), o;
        auto edge = [](int i, int n) { if (n == 1) return 0; int p = 2 * n - 2; i = ((i % p) + p) % p; return i < n ? i : p - i; };  // numpy "reflect"
        for (int c = 0; c < C; c++) for (int y = 0; y < m.h; y++) { const float *s = in[c]->row(edge(y0 + y - PAD, h)); float *q = m.channel(c).row(y); for (int x = 0; x < m.w; x++) q[x] = s[edge(x0 + x - PAD, w)]; }
        e.run(model, m, o);
        // Some models leave out part of the padding
        int cut = m.w * scale - o.w, skip = PAD * scale - cut / 2;
        if (cut < 0 || skip < 0 || m.h * scale - o.h != cut || o.c != C) throw std::string("unexpected model output size");
        for (int c = 0; c < C; c++) for (int y = 0; y < th * scale; y++) { const float *s = o.channel(c).row(y + skip) + skip; float *q = out[c].row(y0 * scale + y) + x0 * scale; for (int x = 0; x < tw * scale; x++) q[x] = clamp01(s[x]); }
        progress = from + (to - from) * ++done / count;
    }
    return out;
}
static Plane luma(const Rgb &a) {
    Plane Y(a.c[0].w, a.c[0].h); size_t n = Y.d.size(); const float *r = a.c[0].d.data(), *g = a.c[1].d.data(), *b = a.c[2].d.data(); float *o = Y.d.data();
#pragma omp parallel for num_threads(T) schedule(static)
    for (size_t i = 0; i < n; i++) o[i] = .299f * r[i] + .587f * g[i] + .114f * b[i];
    return Y;
}

// Whether more than 1% of the page has a colour of its own. Yellowed paper and tinted ink don't count, as there the
// colour follows from the brightness.
static bool isColour(const uint8_t *p, int stride, int w, int h) {
    const int B = 8, LEVELS = 16; int bw = w / B, bh = h / B; if (!bw || !bh) return false;
    vector<float> Y((size_t) bw * bh), R(Y.size()), L(Y.size()); double sum[LEVELS][2] = {}; int count[LEVELS] = {};
    auto level = [](float y) { return std::min((int) (y * LEVELS), LEVELS - 1); };
    for (int y = 0; y < bh; y++) for (int x = 0; x < bw; x++) {
        int t[3] = {};
        for (int j = 0; j < B; j++) { const uint8_t *q = p + (size_t) (y * B + j) * stride + 4 * x * B; for (int i = 0; i < B; i++, q += 4) for (int c = 0; c < 3; c++) t[c] += q[c]; }
        float r = t[0] / (255.f * B * B), g = t[1] / (255.f * B * B), b = t[2] / (255.f * B * B), l = .299f * r + .587f * g + .114f * b;
        size_t i = (size_t) y * bw + x; Y[i] = l; R[i] = r - l; L[i] = b - l; int k = level(l); sum[k][0] += R[i]; sum[k][1] += L[i]; count[k]++;
    }
    size_t coloured = 0;
    for (size_t i = 0; i < Y.size(); i++) { int k = level(Y[i]); coloured += std::max(fabs(R[i] - sum[k][0] / count[k]), fabs(L[i] - sum[k][1] / count[k])) > .06; }
    return coloured * 100 > Y.size();
}

enum Step { LIGHT = 0, FULL = 1, CLEAN = 2, REDRAW = 3, REDRAW_GREY = 4 };
static const float BLEND = .75f;

// Keep in step with ImageEnhancementEngine.Step. Where dots are too fine for the upscaler, LIGHT keeps the plain
// scaling and FULL the cleaned page. REDRAW preserves fine dots from the original in both colour and monochrome.
static void process(Engine &e, const uint8_t *ip, int is, int w, int h, uint8_t *op, int os, int W, int H, Step step, bool colour) {
    const int BAND = 1536, OVER = 64; double k = (double) h / H;
    bool upscale = step == LIGHT || step == FULL; e.art.tile = e.gpu ? 512 : 256;
    Weights wx = weights(w, W, CATROM, 0, W), bx = weights(w, W, BILINEAR, 0, W), ux = weights(2 * w, W, 2 * w > W ? AREA : CATROM, 0, W);
    int out0 = 0;
    for (int y0 = 0; y0 < h; y0 += BAND) {
        int y1 = std::min(h, y0 + BAND); if (h - y1 < 256) y1 = h;
        int out1 = y1 == h ? H : std::min(H, (int) (y1 / k)); int a0 = std::max(0, y0 - OVER), a1 = std::min(h, y1 + OVER);
        check(); Rgb in(w, a1 - a0);
#pragma omp parallel for num_threads(T) schedule(static)
        for (int y = a0; y < a1; y++) { const uint8_t *p = ip + (size_t) y * is; for (int c = 0; c < 3; c++) { float *q = in.c[c].row(y - a0); for (int x = 0; x < w; x++) q[x] = p[4 * x + c] * (1 / 255.f); } }
        Weights wy = weights(h, H, CATROM, out0, out1);
        Rgb b, f, cl;
        // Include the blur radius across bands so the colour detail filter has no horizontal seams.
        const bool restoreDetail = step == FULL && colour;
        const int top = restoreDetail ? std::min(out0, 4) : 0;
        const int bottom = restoreDetail ? std::min(H - out1, 4) : 0;
        Weights extended;
        if (restoreDetail) extended = weights(h, H, CATROM, out0 - top, out1 + bottom);
        for (int c = 0; c < 3; c++) b.c[c] = resample(in.c[c], a0, wx, restoreDetail ? extended : wy, true);
        float from = (float) y0 / h, to = (float) y1 / h, middle = step == FULL ? (from + to) / 2 : to;
        Plane D, M;
        if (upscale || step == REDRAW) {
            Plane m = fineDots(luma(in)); Weights by = weights(h, H, BILINEAR, out0, out1); M = resample(m, a0, bx, by, true);
        }
        if (step == REDRAW) {
            auto r = tiled(e, colour ? e.colour : e.grey, {&in.c[0], &in.c[1], &in.c[2]}, from, to); Weights uy = weights(2 * h, H, 2 * h > H ? AREA : CATROM, out0, out1);
            check();
            for (int c = 0; c < 3; c++) {
                f.c[c] = resample(r[c], 2 * a0, ux, uy, true); r[c] = Plane();
                // A full fallback softens lettering embedded in monochrome screentones.
                const float amount = colour ? 1.f : .35f;
                for (size_t i = 0; i < M.d.size(); i++) f.c[c].d[i] += amount * M.d[i] * (b.c[c].d[i] - f.c[c].d[i]);
            }
        } else if (step != LIGHT) {
            auto r = tiled(e, e.clean, {&in.c[0], &in.c[1], &in.c[2]}, from, middle);
            for (int c = 0; c < 3; c++) { cl.c[c] = std::move(r[c]); f.c[c] = resample(cl.c[c], a0, wx, wy, true); }
        }
        if (upscale) {
            Plane Y = luma(step == LIGHT ? in : cl); Plane up = std::move(tiled(e, e.art, {&Y}, step == FULL ? middle : from, to)[0]);
            Weights uy = weights(2 * h, H, 2 * h > H ? AREA : CATROM, out0, out1); D = resample(up, 2 * a0, ux, uy, true);
        }
        check();
        Plane detail;
        if (restoreDetail) {
            in = Rgb();
            cl = Rgb();
            detail = luma(b);
            const Plane smooth = gauss(detail, 1);
#pragma omp parallel for num_threads(T) schedule(static)
            for (size_t i = 0; i < detail.d.size(); i++) {
                detail.d[i] = std::clamp(.25f * (detail.d[i] - smooth.d[i]), -.025f, .025f);
            }
        }
        const Rgb &F = step == LIGHT ? b : f;
#pragma omp parallel for num_threads(T) schedule(static)
        for (int y = 0; y < out1 - out0; y++) {
            uint8_t *q = op + (size_t) (out0 + y) * os;
            for (int x = 0; x < W; x++) {
                float r = F.c[0].row(y)[x], g = F.c[1].row(y)[x], l = F.c[2].row(y)[x];
                float add = upscale ? (1 - M.row(y)[x]) * (D.row(y)[x] - (.299f * r + .587f * g + .114f * l)) : 0;
                float v[3] = {clamp01(r + add), clamp01(g + add), clamp01(l + add)};
                const float extra = restoreDetail ? detail.row(y + top)[x] * (1 - M.row(y)[x]) : 0;
                for (int c = 0; c < 3; c++) {
                    if (step != REDRAW) {
                        float base = b.c[c].row(y + top)[x];
                        v[c] = clamp01(base + BLEND * (v[c] - base) + extra);
                    }
                    q[4 * x + c] = (uint8_t) (v[c] * 255 + .5f);
                }
                q[4 * x + 3] = 255;
            }
        }
        out0 = out1; if (y1 == h) break; y0 = y1 - BAND;
    }
}
static bool opaque(const uint8_t *p, int stride, int w, int h) {
    for (int y = 0; y < h; y++) { const uint8_t *q = p + (size_t) y * stride; for (int x = 0; x < w; x++) if (q[4 * x + 3] != 255) return false; }
    return true;
}

// ---- Kotlin side ----
#define J(ret, name) extern "C" JNIEXPORT ret JNICALL Java_mihon_core_enhancement_NativeEngine_##name
static void fail(JNIEnv *env, const char *message) { env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message); }

J(void, cancel)(JNIEnv *, jobject, jint run) { cancelledRun = run; }
J(void, hold)(JNIEnv *, jobject, jint ms) {
    const double until = now() + ms; double current = heldUntil.load();
    while (current < until && !heldUntil.compare_exchange_weak(current, until)) {}
}
J(jfloat, progress)(JNIEnv *, jobject) { return progress; }
static void release(JNIEnv *env) { delete engine; engine = nullptr; if (assetsRef) env->DeleteGlobalRef(assetsRef); assetsRef = nullptr; }
J(void, unload)(JNIEnv *env, jobject) { release(env); }
J(void, load)(JNIEnv *env, jobject, jobject assets, jboolean gpu) {
    release(env); T = std::min(6, std::max(2, ncnn::get_big_cpu_count()));
    if (gpu && ncnn::get_gpu_count() == 0) { fail(env, "No Vulkan GPU"); return; }
    try { engine = new Engine(); } catch (std::exception &x) { fail(env, x.what()); return; }
    assetsRef = env->NewGlobalRef(assets); engine->gpu = gpu; engine->assets = AAssetManager_fromJava(env, assetsRef);
}
// Keep in step with ImageEnhancementEngine.Result.
enum Result { DONE = 0, TRANSPARENT = 1, COLOUR = 2 };
J(jint, run)(JNIEnv *env, jobject, jint run, jobject in, jobject out, jint step) {
    AndroidBitmapInfo a, b; void *p = nullptr, *q = nullptr; std::string err; Result result = DONE; currentRun = run; progress = 0;
    if (!engine) { fail(env, "The models are not loaded"); return result; }
    if (AndroidBitmap_getInfo(env, in, &a) || AndroidBitmap_getInfo(env, out, &b) || a.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || b.format != ANDROID_BITMAP_FORMAT_RGBA_8888) { fail(env, "Unexpected bitmap"); return result; }
    if (AndroidBitmap_lockPixels(env, in, &p)) { fail(env, "Bitmap lock failed"); return result; }
    if (AndroidBitmap_lockPixels(env, out, &q)) err = "Bitmap lock failed";
    else {
        try {
            if (!opaque((uint8_t *) p, a.stride, a.width, a.height)) result = TRANSPARENT;
            else {
                double t = now(); engine->loadMs = 0; heldMs = 0; bool colour = (step == FULL || step >= REDRAW) && isColour((uint8_t *) p, a.stride, a.width, a.height);
                if (step == REDRAW_GREY && colour) result = COLOUR;
                if (step == REDRAW_GREY) step = REDRAW;
                if (result == DONE) process(*engine, (uint8_t *) p, a.stride, a.width, a.height, (uint8_t *) q, b.stride, b.width, b.height, (Step) step, colour);
                const char *route[] = {"upscaled", "cleaned and upscaled", "cleaned", colour ? "redrawn in colour" : "redrawn in black and white"};
                if (result == DONE) __android_log_print(ANDROID_LOG_INFO, "ImageEnhancement", "%ux%u %s to %ux%u on the %s in %.0f ms, %.0f ms of it loading models and %.0f ms held", a.width, a.height, route[step], b.width, b.height, engine->gpu ? "GPU" : "processor", now() - t, engine->loadMs, heldMs);
            }
        } catch (Cancel &) { err = "Cancelled"; } catch (std::string &s) { err = s; } catch (std::exception &x) { err = x.what(); }
        AndroidBitmap_unlockPixels(env, out);
    }
    AndroidBitmap_unlockPixels(env, in);
    if (!err.empty()) { fail(env, err.c_str()); return result; }
    return result;
}
