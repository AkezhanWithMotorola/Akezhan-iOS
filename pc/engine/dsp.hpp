#pragma once
#include <algorithm>
#include <array>
#include <cmath>
#include <memory>
#include <vector>
#include "tape.hpp"

constexpr double PI = 3.14159265358979323846;

// Reads between the samples: a windowed sinc of 32 values in 256 steps, for one pair of rates.
struct Sinc {
    static constexpr int HALF = 16, STEPS = 256;
    std::vector<float> k;
    explicit Sinc(double step) : k(size_t(STEPS + 1) * HALF * 2) {
        const double cut = std::min(1.0, 1 / step) * (step > 1.0001 ? .94 : 1.0);
        for (int p = 0; p <= STEPS; p++) {
            double sum = 0;
            for (int i = 0; i < HALF * 2; i++) {
                const double t = i - HALF + 1 - double(p) / STEPS, x = PI * t * cut, w = t / HALF;
                const double v = std::abs(w) >= 1 ? 0 : (std::abs(x) < 1e-9 ? 1 : std::sin(x) / x) * (.42 + .5 * std::cos(PI * w) + .08 * std::cos(2 * PI * w));
                k[size_t(p) * HALF * 2 + i] = float(v); sum += v;
            }
            for (int i = 0; i < HALF * 2; i++) k[size_t(p) * HALF * 2 + i] /= float(sum);
        }
    }
    // [s] points at the frame below the place, with 15 frames before and 16 after it.
    void at(const float* s, double part, float& l, float& r) const {
        const double f = part * STEPS; const int p = std::min(int(f), STEPS - 1); const float a = float(f - p);
        const float* x = &k[size_t(p) * HALF * 2]; const float* y = x + HALF * 2;
        s -= (HALF - 1) * 2; float ll = 0, rr = 0;
        for (int i = 0; i < HALF * 2; i++) { const float w = x[i] + (y[i] - x[i]) * a; ll += w * s[i * 2]; rr += w * s[i * 2 + 1]; }
        l = ll; r = rr;
    }
};

// Changes the speed and leaves the pitch: grains are laid over each other where they fit best (WSOLA). At speed 1 the sound comes out as it was.
class Stretch {
public:
    void begin(double at, uint32_t rate) {
        hop = int(rate * .022); reach = int(rate * .009);
        window.resize(size_t(hop)); for (int i = 0; i < hop; i++) window[size_t(i)] = float(.5 - .5 * std::cos(PI * (i + .5) / hop));
        tail.assign(size_t(hop) * 2, 0); hunt.assign(size_t(hop + 2 * reach) * 2, 0); grain.assign(size_t(hop) * 4, 0);
        nominal = at; real = int64_t(std::llround(at)); fresh = true;
    }
    int size() const { return hop; }
    double place() const { return nominal; }
    int64_t truly() const { return real; }
    // Writes the next [size] frames.
    uint32_t next(const AkTape& tape, double speed, float* out) {
        int64_t from = real;
        if (!fresh) {
            // The tail holds what would have come next; look near the wanted place for what is most like it.
            const int64_t want = int64_t(std::llround(nominal));
            if (std::llabs(want - real) > 1) {
                tape.read(want - reach, hunt.data(), uint32_t(hop + 2 * reach));
                double best = -1e18; int off = reach;
                auto fit = [&](int o, int every) {
                    double ab = 0, bb = 1e-6;
                    for (int i = 0; i < hop; i += every) { const float b = hunt[size_t(o + i) * 2] + hunt[size_t(o + i) * 2 + 1], a = tail[size_t(i) * 2] + tail[size_t(i) * 2 + 1]; ab += double(a) * b; bb += double(b) * b; }
                    return ab / std::sqrt(bb);
                };
                for (int o = 0; o <= 2 * reach; o += 4) { const double v = fit(o, 8); if (v > best) { best = v; off = o; } }
                best = -1e18; const int mid = off;
                for (int o = std::max(0, mid - 4); o <= std::min(2 * reach, mid + 4); o++) { const double v = fit(o, 2); if (v > best) { best = v; off = o; } }
                from = want - reach + off;
            }
        }
        const uint32_t there = tape.read(from, grain.data(), uint32_t(hop) * 2);
        if (fresh || from == real) std::memcpy(out, grain.data(), size_t(hop) * 8);
        else for (int i = 0; i < hop; i++) for (int c = 0; c < 2; c++) out[i * 2 + c] = tail[size_t(i) * 2 + c] * (1 - window[size_t(i)]) + grain[size_t(i) * 2 + c] * window[size_t(i)];
        std::memcpy(tail.data(), grain.data() + hop * 2, size_t(hop) * 8);
        real = from + hop; nominal += hop * speed; fresh = false;
        return std::min(there, uint32_t(hop));
    }
private:
    int hop = 1024, reach = 400; double nominal = 0; int64_t real = 0; bool fresh = true;
    std::vector<float> window, tail, hunt, grain;
};

// What a DJ does to one song: volume, a filter which takes away the bass and more, and an echo.
class MixSound {
public:
    void reset(uint32_t r) { rate = r; level = NAN; send = 0; cut = LOWEST; one = {}; two = {}; thin = {}; rings = 0; head = 0; if (line.size() != size_t(rate) * 3) line.assign(size_t(rate) * 3, 0); }
    // [knobs]: level, bass, sweep, echo. [tail] closes the echo at the very end.
    void block(float* s, int count, const float* knobs, double echo_ms, double tail, bool scripted) {
        const double wanted = std::max(LOWEST * std::exp((1 - knobs[1]) * std::log(BASS / LOWEST)), LOWEST * std::exp(knobs[2] * std::log(HIGHEST / LOWEST)));
        if (std::isnan(level)) { level = knobs[0]; cut = wanted; }
        cut *= std::exp((std::log(wanted) - std::log(cut)) * .2);
        if (std::abs(cut - wanted) < .05) cut = wanted;
        const float from = level, fromSend = send;
        level += (knobs[0] - level) * .2f; if (std::abs(level - knobs[0]) < .0005f) level = knobs[0];
        send += (knobs[3] - send) * .2f; if (send < .0005f && knobs[3] == 0) send = 0;
        if (!scripted) rings = 0;
        if (scripted && send > 0) {
            const int want = std::min(int(std::clamp(echo_ms, 80.0, 1400.0) * rate / 1000) * 2, int(line.size()));
            if (want != size) { size = want; std::fill(line.begin(), line.end(), 0.f); head = 0; thin = {}; }
            rings = int(rate) * 12;
        }
        const bool filters = cut > LOWEST + .01;
        if (!filters) { one = {}; two = {}; }
        if (!filters && from == 1 && level == 1 && rings == 0) return;
        const double g = std::tan(PI * cut / rate), g1 = 1 / (1 + g * (g + K1)), g2 = 1 / (1 + g * (g + K2));
        for (int i = 0; i < count; i++) {
            const float share = (i + 1.f) / count, volume = from + (level - from) * share, into = fromSend + (send - fromSend) * share;
            for (int c = 0; c < 2; c++) {
                float x = s[i * 2 + c];
                if (filters) x = high(high(x, one, c, g, g1, K1), two, c, g, g2, K2);
                float y = x * volume;
                if (rings > 0) {
                    const float back = line[size_t(head)];
                    thin[size_t(c)] += (back - thin[size_t(c)]) * .035f;
                    line[size_t(head)] = x * into + (back - thin[size_t(c)]) * .58f;
                    if (++head >= size) head = 0;
                    y += back * float(tail);
                }
                s[i * 2 + c] = y;
            }
        }
        if (rings > 0) rings = std::max(0, rings - count);
    }
private:
    static constexpr double LOWEST = 20, BASS = 190, HIGHEST = 2400, K1 = 1.8478, K2 = .7654;
    static float high(float x, std::array<double, 4>& s, int c, double g, double a1, double k) {
        double& s1 = s[size_t(c) * 2]; double& s2 = s[size_t(c) * 2 + 1];
        const double v3 = x - s2, v1 = a1 * s1 + g * a1 * v3, v2 = s2 + g * v1;
        s1 = 2 * v1 - s1; s2 = 2 * v2 - s2;
        return float(x - k * v1 - v2);
    }
    uint32_t rate = 48000; float level = NAN, send = 0; double cut = LOWEST; std::array<double, 4> one{}, two{}; std::array<float, 2> thin{};
    std::vector<float> line; int head = 0, size = 0, rings = 0;
};

// Ten bands of an octave each and a shelf for the bass. Gains move slowly, so nothing clicks.
class Equalizer {
public:
    void set(bool on, const float* gains, float bass) { for (int i = 0; i < 10; i++) goal[size_t(i)] = on ? gains[i] : 0; goal[10] = on ? bass : 0; }
    void run(float* s, int count, uint32_t rate) {
        bool flat = true;
        for (int b = 0; b < 11; b++) {
            float& n = now[size_t(b)]; const float before = n;
            n += (goal[size_t(b)] - n) * .12f; if (std::abs(n - goal[size_t(b)]) < .01f) n = goal[size_t(b)];
            if (n != before || rate != made) shape(b, rate);
            if (n != 0) flat = false;
        }
        made = rate;
        // Room for what is raised, or loud songs would only press against the limiter.
        float top = 0; for (int b = 0; b < 10; b++) top = std::max(top, now[size_t(b)]); top = std::max(top, now[10] * .8f + std::max(0.f, now[1]) * .5f);
        const float want = std::pow(10.f, -top * .7f / 20);
        if (flat && std::abs(room - 1) < 1e-4f) { room = 1; return; }
        for (int i = 0; i < count; i++) {
            room += (want - room) * .001f;
            for (int c = 0; c < 2; c++) {
                double x = s[i * 2 + c] * room;
                for (int b = 0; b < 11; b++) if (now[size_t(b)] != 0) {
                    const auto& k = shapes[size_t(b)]; auto& z = memory[size_t(b)][size_t(c)];
                    const double y = k[0] * x + z[0]; z[0] = k[1] * x - k[3] * y + z[1]; z[1] = k[2] * x - k[4] * y; x = y;
                }
                s[i * 2 + c] = float(x);
            }
        }
    }
private:
    void shape(int b, uint32_t rate) {
        const double a = std::pow(10.0, now[size_t(b)] / 40), f = b == 10 ? 90 : 31.25 * std::pow(2.0, b), w = 2 * PI * std::min(f, rate * .45) / rate, cs = std::cos(w), sn = std::sin(w);
        double b0, b1, b2, a0, a1, a2;
        if (b == 10) {
            const double al = sn / 2 * std::sqrt(2.0), r = 2 * std::sqrt(a) * al;
            b0 = a * ((a + 1) - (a - 1) * cs + r); b1 = 2 * a * ((a - 1) - (a + 1) * cs); b2 = a * ((a + 1) - (a - 1) * cs - r);
            a0 = (a + 1) + (a - 1) * cs + r; a1 = -2 * ((a - 1) + (a + 1) * cs); a2 = (a + 1) + (a - 1) * cs - r;
        } else {
            const double al = sn / (2 * 1.41);
            b0 = 1 + al * a; b1 = -2 * cs; b2 = 1 - al * a; a0 = 1 + al / a; a1 = -2 * cs; a2 = 1 - al / a;
        }
        shapes[size_t(b)] = {b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0};
    }
    std::array<float, 11> goal{}, now{}; std::array<std::array<double, 5>, 11> shapes{}; std::array<std::array<std::array<double, 2>, 2>, 11> memory{};
    uint32_t made = 0; float room = 1;
};

// Nothing gets above full scale. It looks three milliseconds ahead, and what is quieter goes through as it is.
class Limiter {
public:
    void reset(uint32_t rate) {
        size = std::max(8, int(rate * .003)); line.assign(size_t(size) * 2, 0); low.assign(size_t(size), 1); past.assign(size_t(size), 1);
        when.assign(size_t(size) + 1, 0); value.assign(size_t(size) + 1, 1); first = last = 0; time = 0; sum = size; gain = 1; back = float(1 - std::exp(-1.0 / (rate * .1)));
    }
    void run(float* s, int count) {
        const int room = size + 1;
        for (int i = 0; i < count; i++, time++) {
            const float peak = std::max(std::abs(s[i * 2]), std::abs(s[i * 2 + 1])), need = peak > TOP ? TOP / peak : 1;
            // The least gain which is needed within the window.
            while (first != last && value[size_t((last + room - 1) % room)] >= need) last = (last + room - 1) % room;
            value[size_t(last)] = need; when[size_t(last)] = time; last = (last + 1) % room;
            if (when[size_t(first)] <= time - size) first = (first + 1) % room;
            const float least = value[size_t(first)];
            gain = std::min(least, gain + (1 - gain) * back); if (gain > .99999f && least == 1) gain = 1;
            const size_t at = size_t(time % size);
            sum += double(gain) - past[at]; past[at] = gain;
            // What came in [size] - 1 frames ago goes out; every gain in the sum was made with it in sight.
            const size_t out = size_t((time + 1) % size);
            line[at * 2] = s[i * 2]; line[at * 2 + 1] = s[i * 2 + 1];
            const float g = sum > size - 1e-3 ? 1.f : float(sum / size);
            for (int c = 0; c < 2; c++) s[i * 2 + c] = std::clamp(line[out * 2 + size_t(c)] * g, -1.f, 1.f);
        }
    }
    int delay() const { return size - 1; }
private:
    static constexpr float TOP = .985f;
    int size = 144, first = 0, last = 0; int64_t time = 0; double sum = 144; float gain = 1, back = .001f;
    std::vector<float> line, low, past, value; std::vector<int64_t> when;
};

void transform(std::vector<double>& re, std::vector<double>& im);
