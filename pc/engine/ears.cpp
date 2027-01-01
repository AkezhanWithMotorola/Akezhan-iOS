// mixingbyakezhan hears: tempo, beats, bars, phrases, key, voices. The same as in the app for the phone (TrackAnalyzer.kt, TrackTone.kt, Phrases.kt, SoundModel.kt).
#include "ears.hpp"
#include <numeric>

void transform(std::vector<double>& re, std::vector<double>& im) {
    const size_t size = re.size(); size_t j = 0;
    for (size_t i = 1; i < size; i++) { size_t bit = size >> 1; while (j & bit) { j ^= bit; bit >>= 1; } j ^= bit; if (i < j) { std::swap(re[i], re[j]); std::swap(im[i], im[j]); } }
    for (size_t length = 2; length <= size; length *= 2) {
        const size_t half = length / 2;
        for (size_t k = 0; k < half; k++) {
            const double c = std::cos(-2 * PI * double(k) / double(length)), s = std::sin(-2 * PI * double(k) / double(length));
            for (size_t a = k; a < size; a += length) { const size_t b = a + half; const double r = re[b] * c - im[b] * s, q = re[b] * s + im[b] * c; re[b] = re[a] - r; im[b] = im[a] - q; re[a] += r; im[a] += q; }
        }
    }
}

namespace {
template <class T> double average(const std::vector<T>& x) { return x.empty() ? 0 : std::accumulate(x.begin(), x.end(), 0.0) / double(x.size()); }

// Keeps only what the ears need of a piece of music.
struct Ear {
    std::array<std::vector<float>, 3> bands; // loudness of every five milliseconds: whole, bass, treble
    std::vector<float> sound; double soundRate = 5512.5;
    std::vector<float> wide;                 // at 22050 for the network
    int count() const { return int(bands[0].size()); }

    static Ear hear(const AkTape& t, int64_t from, int64_t frames, bool everything) {
        Ear e; const int rate = int(t.rate); const int every = std::max(1, int(std::lround(rate / 5512.5))); e.soundRate = double(rate) / every;
        std::vector<float> raw(8192 * 2), mono(size_t(std::max<int64_t>(0, frames)));
        for (int64_t i = 0; i < frames; i += 8192) { const uint32_t n = uint32_t(std::min<int64_t>(8192, frames - i)); t.read(from + i, raw.data(), n); for (uint32_t k = 0; k < n; k++) mono[size_t(i) + k] = (raw[k * 2] + raw[k * 2 + 1]) / 2; }
        const double slow = 1 - std::exp(-2 * PI * 150 / rate), fast = 1 - std::exp(-2 * PI * 3000 / rate);
        double low = 0, middle = 0, sums[3] = {0, 0, 0}; int samples = 0; int64_t count = 0; float part = 0; int parts = 0;
        for (const float v : mono) {
            low += (v - low) * slow; middle += (v - middle) * fast; const double high = v - middle;
            sums[0] += double(v) * v; sums[1] += low * low; sums[2] += high * high;
            if (++samples >= (count + 1) * rate / 200 - count * rate / 200) { for (int b = 0; b < 3; b++) { e.bands[size_t(b)].push_back(float(std::sqrt(sums[b] / samples))); sums[b] = 0; } count++; samples = 0; }
            part += v; if (++parts == every) { e.sound.push_back(part / float(every)); part = 0; parts = 0; }
        }
        if (everything) {
            const double step = double(rate) / WIDE; Sinc s(step); const size_t n = size_t(double(mono.size()) / step); e.wide.resize(n);
            // The kernel is made for frames of two channels.
            const int half = Sinc::HALF; std::vector<float> two((mono.size() + size_t(half) * 2 + 2) * 2, 0.f);
            for (size_t i = 0; i < mono.size(); i++) two[(i + size_t(half)) * 2] = mono[i];
            for (size_t i = 0; i < n; i++) { const double x = double(i) * step; const size_t k = size_t(x); float l, r; s.at(&two[(k + size_t(half)) * 2], x - double(k), l, r); e.wide[i] = l; }
        }
        return e;
    }
    Ear part(int from, int to) const {
        Ear r; r.soundRate = soundRate; to = std::min(to, count());
        for (size_t b = 0; b < 3; b++) r.bands[b].assign(bands[b].begin() + from, bands[b].begin() + to);
        const size_t a = std::min(sound.size(), size_t(from * .005 * soundRate)), z = std::min(sound.size(), size_t(to * .005 * soundRate)); r.sound.assign(sound.begin() + long(a), sound.begin() + long(z));
        return r;
    }
};
using Bands = std::array<std::vector<float>, 3>;

std::vector<double> onsets(const std::vector<float>& x, double hop) {
    std::vector<double> loud(x.size()), r(x.size()); for (size_t i = 0; i < x.size(); i++) loud[i] = std::log(1 + 300.0 * x[i]);
    const size_t back = size_t(std::max(1, int(20 / hop))); for (size_t i = back; i < x.size(); i++) r[i] = std::max(0.0, loud[i] - loud[i - back]); return r;
}
double strike(const std::vector<double>& x, double first, double every) {
    double sum = 0; int n = 0;
    for (double at = first; at < double(x.size()) - 1; at += every) { const int i = int(at); sum += std::max({x[size_t(i)], x[size_t(i) + 1], i > 0 ? x[size_t(i) - 1] : 0.0}); n++; }
    return n ? sum / n : 0;
}

std::optional<Tempo> find_tempo(const Bands& bands, double hop, double begins, double least = 1.7) {
    const size_t size = bands[0].size(); if (double(size) * hop < 8000) return {};
    std::vector<double> hits(size);
    for (auto& b : bands) { const auto p = onsets(b, hop); const double m = average(p); if (m > 1e-3) for (size_t i = 0; i < size; i++) hits[i] += p[i] / m; }
    const double mean = average(hits); if (mean < .5) return {};
    std::vector<double> flat(size); for (size_t i = 0; i < size; i++) flat[i] = hits[i] - mean;
    double best = 0; int lag = 0;
    for (int l = int(300 / hop); l <= int(1000 / hop); l++) {
        double sum = 0;
        for (int k : {1, 2, 4}) { double s = 0; for (size_t i = size_t(l * k); i < size; i++) s += flat[i] * flat[i - size_t(l * k)]; if (size > size_t(l * k)) sum += s / double(size - size_t(l * k)); }
        const double score = sum * std::exp(-.5 * std::pow(log_2(l * hop / 500) / .9, 2)); if (score > best) { best = score; lag = l; }
    }
    if (!lag) return {};
    auto strength = [&](double period) { double total = 0; for (int k : {1, 2}) { double re = 0, im = 0; const double turn = 2 * PI * k / period; for (size_t i = 0; i < size; i++) { re += flat[i] * std::cos(turn * double(i)); im += flat[i] * std::sin(turn * double(i)); } total += std::hypot(re, im); } return total; };
    double period = lag;
    for (double step : {.005, .001, .0002}) { double top = -1, at = period; for (int i = -6; i <= 6; i++) { const double p = period * (1 + i * step), s = strength(p); if (s > top) { top = s; at = p; } } period = at; }
    std::vector<double> offsets(static_cast<size_t>(period)); for (size_t i = 0; i < offsets.size(); i++) offsets[i] = strike(hits, double(i), period);
    const double top = *std::max_element(offsets.begin(), offsets.end()); if (top < least * average(offsets)) return {};
    const auto low = onsets(bands[1], hop); const double kick = std::max(1e-9, average(low));
    double offset = 0, score = -1; for (size_t i = 0; i < offsets.size(); i++) { const double s = offsets[i] + 2 * strike(low, double(i), period) / kick; if (s > score) { score = s; offset = double(i); } }
    int bar = 0; score = -1; for (int i = 0; i < 4; i++) { const double s = strike(low, offset + i * period, period * 4); if (s > score) { score = s; bar = i; } }
    return Tempo{period * hop, begins + (offset + bar * period) * hop, top / average(offsets)};
}

std::array<double, 12> notes_at(const std::vector<float>& sound, long middle, double rate) {
    constexpr int W = 4096; static thread_local std::vector<double> re(W), im(W);
    for (int i = 0; i < W; i++) { const long at = middle - W / 2 + i; re[size_t(i)] = at >= 0 && at < long(sound.size()) ? sound[size_t(at)] * (.5 - .5 * std::cos(2 * PI * i / W)) : 0; im[size_t(i)] = 0; }
    transform(re, im); std::array<double, 12> n{};
    for (int i = int(60 * W / rate); i <= std::min(int(1500 * W / rate), W / 2 - 1); i++) { if (i < 1) continue; const double p = 12 * log_2(i * rate / W / 440) + 69; n[size_t(floor_mod(int(std::lround(p)), 12))] += std::sqrt(std::hypot(re[size_t(i)], im[size_t(i)])); }
    const double least = *std::min_element(n.begin(), n.end()); for (auto& x : n) x -= least; return n;
}

std::optional<Beats> beats_of(const Ear& e, const Tempo& tempo, double begins) {
    const double hop = 5; const int size = e.count(); const double every = tempo.period / hop; double first = (tempo.bar - begins) / hop; first -= std::floor(first / every) * every;
    const int count = int((size - 4 - first) / every); if (count < 16) return {};
    std::array<std::vector<double>, 3> loud, hits; std::array<double, 3> middles{}, means{};
    for (size_t b = 0; b < 3; b++) {
        for (int i = 0; i < count; i++) { const int from = int(first + i * every), to = std::min(size, int(first + (i + 1) * every)); double s = 0; for (int j = from; j < to; j++) s += e.bands[b][size_t(j)]; loud[b].push_back(std::log(s / (to - from) + 1e-3)); }
        hits[b] = onsets(e.bands[b], hop); middles[b] = average(loud[b]); means[b] = average(hits[b]) + 1e-6;
    }
    auto hit = [&](size_t b, double at) { double top = 0; for (int j = std::max(0, int(at - 3)); j <= std::min(size - 1, int(at + 4)); j++) top = std::max(top, hits[b][size_t(j)]); return std::min(top / means[b], 24.0) / 8; };
    std::vector<std::array<double, 12>> notes; for (int i = 0; i < count; i++) notes.push_back(notes_at(e.sound, long((first + (i + .5) * every) * hop * e.soundRate / 1000), e.soundRate));
    auto apart = [](const std::array<double, 12>& a, const std::array<double, 12>& b) { double ab = 0, aa = 0, bb = 0; for (size_t i = 0; i < 12; i++) { ab += a[i] * b[i]; aa += a[i] * a[i]; bb += b[i] * b[i]; } return aa * bb < 1e-12 ? 0.0 : 1 - ab / std::sqrt(aa * bb); };
    auto around = [&](int from, int to) { std::array<double, 12> r{}; for (int i = std::max(0, from); i < std::min(count, to); i++) for (size_t n = 0; n < 12; n++) r[n] += notes[size_t(i)][n]; return r; };
    Beats r{begins + first * hop, tempo.period, {}};
    for (int i = 0; i < count; i++) {
        const double at = first + i * every; std::array<double, 11> x{};
        for (size_t k = 0; k < 3; k++) { x[k] = loud[k][size_t(i)] - middles[k]; x[3 + k] = hit(k, at); x[6 + k] = hit(k, at + every / 2); }
        x[9] = i == 0 ? 0 : apart(notes[size_t(i)], notes[size_t(i) - 1]) * 3; x[10] = i < 2 ? 0 : apart(around(i - 4, i), around(i, i + 4)) * 3; r.looks.push_back(x);
    }
    return r;
}

constexpr int SHEET = 8192, STEPS = 144;
std::vector<std::vector<float>> sheet_of(const std::vector<float>& sound, double rate) {
    const long frames = (long(sound.size()) - SHEET) / (SHEET / 2) + 1; if (long(sound.size()) < SHEET || frames < 8) return {};
    const int bins = SHEET / 2 + 1; std::vector<double> window(SHEET), re(SHEET), im(SHEET), mean(static_cast<size_t>(bins)); for (int i = 0; i < SHEET; i++) window[size_t(i)] = .5 - .5 * std::cos(2 * PI * i / SHEET);
    const int low = int(150 * SHEET / rate) + 1, high = std::min(int(2100 * SHEET / rate), bins - 1); std::vector<std::vector<float>> power;
    for (long f = 0; f < frames; f++) {
        for (int i = 0; i < SHEET; i++) { re[size_t(i)] = sound[size_t(f * (SHEET / 2) + i)] * window[size_t(i)]; im[size_t(i)] = 0; }
        transform(re, im); std::vector<float> x(static_cast<size_t>(bins)); for (int i = 0; i < bins; i++) x[size_t(i)] = float(std::hypot(re[size_t(i)], im[size_t(i)]));
        double top = 1e-9; for (int i = low; i <= high; i++) top = std::max(top, double(x[size_t(i)])); for (int i = low; i <= high; i++) mean[size_t(i)] += x[size_t(i)] / top; power.push_back(std::move(x));
    }
    auto pitch = [&](int bin) { return 12 * log_2(std::max(bin * rate / SHEET, 1.0) / 440) + 69; };
    double tuning = 0, best = -1; for (int i = 0; i < 20; i++) { const double shift = i * .05 - .5; double s = 0; for (int b = low; b <= high; b++) { const double p = pitch(b) - shift; s += mean[size_t(b)] * mean[size_t(b)] * std::pow(std::cos(PI * (p - std::nearbyint(p))), 8); } if (s > best) { best = s; tuning = shift; } }
    std::vector<std::vector<std::pair<int, float>>> parts(STEPS); std::vector<float> sums(STEPS);
    for (int b = int(25 * SHEET / rate) + 1; b < bins; b++) { const double at = (pitch(b) - tuning - 24) * 2; for (int s = int(at); s <= int(at) + 1; s++) { const double w = 1 - std::abs(at - s); if (s >= 0 && s < STEPS && w > 0) parts[size_t(s)].push_back({b, float(w)}); } }
    for (size_t s = 0; s < STEPS; s++) { double w = 0; for (auto& p : parts[s]) w += p.second; sums[s] = float(std::max(w, 1e-9)); }
    std::vector<std::vector<float>> sheet(STEPS, std::vector<float>(size_t(frames)));
    for (size_t f = 0; f < size_t(frames); f++) { float level = 0; for (size_t s = 0; s < STEPS; s++) { float v = 0; for (auto& p : parts[s]) v += p.second * power[f][size_t(p.first)]; v /= sums[s]; sheet[s][f] = v; level += v; } level = level / STEPS + 1e-6f; for (size_t s = 0; s < STEPS; s++) sheet[s][f] = std::log(1 + sheet[s][f] / level); }
    return sheet;
}

// The spectrogram Beat This! expects: 128 numbers for every 20 milliseconds.
std::vector<float> mel_of(const std::vector<float>& sound, size_t from, size_t to) {
    constexpr int HOP = 441, SIZE = 1024, MELS = 128;
    struct Triangle { int first; std::vector<float> w; };
    static const std::vector<Triangle> triangles = [] {
        auto mel = [](double f) { return f < 1000 ? f * 3 / 200 : 15 + std::log(f / 1000) / (std::log(6.4) / 27); }; auto hertz = [](double m) { return m < 15 ? m * 200 / 3 : 1000 * std::exp((m - 15) * (std::log(6.4) / 27)); };
        const double low = mel(30), high = mel(11000); std::vector<double> at; for (int i = 0; i < MELS + 2; i++) at.push_back(hertz(low + (high - low) * i / (MELS + 1)));
        std::vector<Triangle> r;
        for (size_t m = 0; m < MELS; m++) { Triangle t{-1, {}}; int last = 0; std::vector<float> w; for (int b = 0; b <= SIZE / 2; b++) { const double f = b * double(WIDE) / SIZE, v = std::max(0.0, std::min((f - at[m]) / (at[m + 1] - at[m]), (at[m + 2] - f) / (at[m + 2] - at[m + 1]))); w.push_back(float(v)); if (v > 0) { if (t.first < 0) t.first = b; last = b + 1; } } if (t.first < 0) t.first = last = 0; t.w.assign(w.begin() + t.first, w.begin() + last); r.push_back(t); }
        return r;
    }();
    to = std::min(to, sound.size()); const long n = long(to) - long(from); if (n <= 0) return {};
    const long frames = 1 + n / HOP; std::vector<float> r(size_t(frames) * MELS); std::vector<double> re(SIZE), im(SIZE), window(SIZE); for (int i = 0; i < SIZE; i++) window[size_t(i)] = .5 - .5 * std::cos(2 * PI * i / SIZE);
    auto at = [&](long i) { return i >= 0 && i < n ? double(sound[from + size_t(i)]) : 0.0; };
    for (long pair = 0; pair < (frames + 1) / 2; pair++) {
        for (int i = 0; i < SIZE; i++) { const long a = 2 * pair * HOP - SIZE / 2 + i; re[size_t(i)] = at(a) * window[size_t(i)]; im[size_t(i)] = at(a + HOP) * window[size_t(i)]; }
        transform(re, im);
        for (long second = 0; second < 2; second++) {
            const long frame = 2 * pair + second; if (frame >= frames) break;
            for (size_t m = 0; m < MELS; m++) { const auto& t = triangles[m]; double sum = 0; for (size_t k = 0; k < t.w.size(); k++) { const size_t b = size_t(t.first) + k, o = (SIZE - b) % SIZE; const double x = second ? im[b] + im[o] : re[b] + re[o], y = second ? re[o] - re[b] : im[b] - im[o]; sum += t.w[k] * std::hypot(x, y) / 2; } r[size_t(frame) * MELS + m] = float(std::log(1 + 1000 * sum / 32)); }
        }
    }
    return r;
}

std::optional<Sounds> ask(const std::vector<float>& wide, size_t from, size_t to, AkInfer infer, void* user) {
    constexpr int WINDOW = 1500, BORDER = 6, MELS = 128; if (!infer) return {};
    const auto sheet = mel_of(wide, from, to); const int frames = int(sheet.size() / MELS); if (frames < 100) return {};
    Sounds r; r.beat.assign(size_t(frames), -9); r.down = r.beat; r.voice.assign(size_t(std::max(1, frames / 8)), 0); float weight = 0; const int step = WINDOW - 2 * BORDER - 8;
    std::vector<float> part(WINDOW * MELS), b(WINDOW), d(WINDOW), v(WINDOW / 8); std::array<float, 48> s{}; std::array<float, 3> m{};
    for (int at = 0; at < frames; at += step) {
        const int left = std::max(0, std::min(at - BORDER, frames - WINDOW)) / 8 * 8; std::fill(part.begin(), part.end(), 0.f);
        std::copy(sheet.begin() + long(left) * MELS, sheet.begin() + long(std::min(sheet.size(), size_t(left + WINDOW) * MELS)), part.begin()); const float share = std::min(WINDOW, frames - left) / float(WINDOW);
        if (!infer(user, part.data(), b.data(), d.data(), v.data(), s.data(), m.data())) return {};
        for (int i = at; i < std::min({at + step, frames, left + WINDOW}); i++) { r.beat[size_t(i)] = b[size_t(i - left)]; r.down[size_t(i)] = d[size_t(i - left)]; }
        for (int i = at / 8; i < std::min(int(r.voice.size()), (left + WINDOW) / 8); i++) if (i - left / 8 < int(v.size())) r.voice[size_t(i)] = v[size_t(i - left / 8)];
        for (size_t i = 0; i < 48; i++) r.style[i] += s[i] * share; for (size_t i = 0; i < 3; i++) r.mood[i] += m[i] * share; weight += share;
        if (left + WINDOW >= frames) break;
    }
    double size = 1e-18; for (float x : r.style) size += double(x) * x; for (auto& x : r.style) x = float(x / std::sqrt(size)); for (auto& x : r.mood) x /= weight; return r;
}

double sure_of(float x) { return 1 / (1 + std::exp(-double(x))); }
std::vector<double> peaks_of(const std::vector<float>& x) {
    std::vector<double> r; const int n = int(x.size());
    for (int i = 1; i < n - 1; i++) { const float v = x[size_t(i)]; if (!(v > 0 && v >= x[size_t(i) - 1] && v > x[size_t(i) + 1])) continue; bool top = true; for (int k = std::max(0, i - 3); k <= std::min(n - 1, i + 3); k++) if (x[size_t(k)] > v || (k < i && x[size_t(k)] == v && i - k > 1)) top = false; if (!top) continue;
        const double a = sure_of(x[size_t(i) - 1]), b = sure_of(v), c = sure_of(x[size_t(i) + 1]); r.push_back((i + (c - a) / (a + b + c)) * FRAME_MS); }
    return r;
}
struct Pulse { double period, bar, even, sure; };
std::optional<Pulse> pulse_of(const Sounds& s, double from, double to) {
    std::vector<double> beats; for (double t : peaks_of(s.beat)) if (t >= from && t <= to) beats.push_back(t); if (beats.size() < 16) return {};
    std::vector<double> gaps; for (size_t i = 1; i < beats.size(); i++) gaps.push_back(beats[i] - beats[i - 1]); std::sort(gaps.begin(), gaps.end()); const double usual = gaps[gaps.size() / 2]; if (usual < 270 || usual > 1200) return {};
    auto turn = [&](double p) { double re = 0, im = 0; for (double t : beats) { const double a = 2 * PI * (t - from) / p; re += std::cos(a); im += std::sin(a); } return std::make_pair(std::hypot(re, im) / double(beats.size()), std::atan2(im, re)); };
    double period = usual; for (auto [count, step] : {std::pair{80, .0005}, std::pair{10, .00005}, std::pair{10, .000005}}) { double top = -1, at = period; for (int i = -count; i <= count; i++) { const double p = period * (1 + i * step), v = turn(p).first; if (v > top) { top = v; at = p; } } period = at; }
    const auto [even, angle] = turn(period); if (even < .8 || double(beats.size()) * period < (to - from) * .6) return {};
    const double first = from + angle / (2 * PI) * period; double bars[4] = {}; int counts[4] = {};
    for (int k = 0;; k++) { const double t = first + k * period; if (t > to) break; const int at = int(std::lround(t / FRAME_MS)); if (t >= from && at < int(s.down.size())) { double top = 0; for (int i = std::max(0, at - 2); i <= std::min(at + 2, int(s.down.size()) - 1); i++) top = std::max(top, sure_of(s.down[size_t(i)])); bars[k % 4] += top; counts[k % 4]++; } }
    int best = 0; double sum = 0; for (int i = 0; i < 4; i++) { bars[i] /= std::max(1, counts[i]); sum += bars[i]; if (bars[i] > bars[best]) best = i; }
    return Pulse{period, first + best * period, even, bars[best] / (sum + .15)};
}

std::optional<std::pair<Tempo, Phrases>> phrases_of(const AkModel& m, const Ear& e, const Tempo& tempo, double begins, std::optional<double> sure) {
    const auto beats = beats_of(e, tempo, begins); if (!beats) return {};
    auto between = [&] { return beats_of(e, Tempo{tempo.period, tempo.bar + tempo.period / 2, 9}, begins); };
    if (!sure) {
        const auto other = between(); if (!other) return {}; const auto c = m.first(*beats, *other); const int best = int(std::max_element(c.begin(), c.end()) - c.begin()); const Beats& grid = best < 4 ? *beats : *other;
        const double first = grid.first + best % 4 * tempo.period; double on = 0; for (int i = 0; i < 4; i++) on += c[size_t((best < 4 ? 0 : 4) + i)];
        return std::pair{Tempo{tempo.period, first, tempo.strength}, Phrases{first, c[size_t(best)], m.fresh(grid, best % 4), on}};
    }
    const int given = floor_mod(int(std::lround((tempo.bar - beats->first) / tempo.period)), 4); int best = given;
    if (*sure < .45) { const auto other = between(); if (!other) return {}; const auto c = m.first(*beats, *other); double sum = c[0] + c[1] + c[2] + c[3], top = -1; for (int i = 0; i < 4; i++) { const double v = c[size_t(i)] / sum + (i == given ? *sure : 0); if (v > top) { top = v; best = i; } } }
    const double first = beats->first + best * tempo.period; return std::pair{Tempo{tempo.period, first, tempo.strength}, Phrases{first, *sure, m.fresh(*beats, best), .95}};
}

std::optional<int> beat_period(const std::vector<double>& envelope) {
    std::vector<double> on; double sum = 0; for (size_t i = 1; i < envelope.size(); i++) { on.push_back(std::max(0.0, envelope[i] - envelope[i - 1])); sum += on.back(); } if (sum < .06) return {};
    std::vector<std::pair<double, int>> all; for (int lag = 16; lag <= 45; lag++) { double c = 0, aa = 0, bb = 0; for (size_t i = size_t(lag); i < on.size(); i++) { const double a = on[i], b = on[i - size_t(lag)]; c += a * b; aa += a * a; bb += b * b; } all.push_back({aa * bb > 1e-10 ? c / std::sqrt(aa * bb) : 0, lag}); }
    std::stable_sort(all.begin(), all.end(), [](auto& a, auto& b) { return a.first > b.first; }); double other = 0; for (auto& x : all) if (std::abs(x.second - all[0].second) > 2) { other = x.first; break; }
    if (all[0].first >= .32 && all[0].first - other >= .07) return all[0].second * 20; return {};
}
}

double Curve::operator()(double t) const {
    size_t n = 0; while (n < at.size() && at[n].first <= t) n++;
    if (n == at.size()) return at.back().second; if (n == 0) return at.front().second;
    const auto& a = at[n - 1]; const auto& b = at[n]; return b.second + (a.second - b.second) * (b.first - t) / (b.first - a.first);
}
double Net::operator()(const double* x, size_t n) const { double r = b2; for (size_t h = 0; h < size; h++) { double s = b1[h]; for (size_t i = 0; i < n; i++) s += w1[h * n + i] * x[i]; if (s > 0) r += w2[h] * s; } return r; }

AkModel::AkModel(const Json& j) {
    for (auto& l : j["layers"].list) { Layer x; for (auto& r : l["w"].list) x.w.push_back(r.numbers()); x.b = l["b"].numbers(); layers.push_back(x); }
    if (layers.size() != 5) throw std::runtime_error("not a model");
    lengths = j["lengths"].numbers();
    auto curve = [](const Json& c) { Curve r; for (auto& p : c.list) r.at.push_back({p.list[0].number, p.list[1].number}); return r; };
    for (auto& s : j["styles"].list) { Style x; x.name = s["name"].text; x.out = curve(s["out"]); x.outBass = curve(s["outBass"]); x.outSweep = curve(s["outSweep"]); x.echo = curve(s["echo"]); x.in = curve(s["in"]); x.inBass = curve(s["inBass"]); x.inSweep = curve(s["inSweep"]); for (int i = 0; i <= 100; i++) if (x.inBass(i / 100.0) >= .5) { x.swap = i / 100.0; break; } styles.push_back(x); }
    const Json& k = j["key"]; for (auto& c : k["convs"].list) { const auto s = c["shape"].numbers(); convs.push_back({int(s[0]), int(s[1]), int(s[2]), int(s[3]), c["w"].floats(), c["b"].floats()}); }
    fold = k["fold"].floats(); foldBias = k["foldBias"].floats(); ask = k["ask"].floats(); askBias = k["askBias"].floats();
    auto net = [](const Json& n) { Net r; r.w1 = n["w1"].floats(); r.b1 = n["b1"].floats(); r.w2 = n["w2"].floats(); r.b2 = n["b2"].number; r.size = r.b1.size(); return r; };
    const Json& p = j["phrases"]; bars = net(p["bars"]); scale = p["bars"]["scale"].number; news = net(p["news"]); mean = p["news"]["mean"].floats(); spread = p["news"]["spread"].floats();
}

double AkModel::judge(double a, double b, double length, double next, double* beats) const {
    const double ratio = log_2(b / a), off = ratio - std::nearbyint(ratio);
    std::vector<double> h = {(log_2(a) - 6.9) * 3, (log_2(b) - 6.9) * 3, std::clamp(std::abs(off) * 30, 0.0, 6.0), std::clamp(off * 30, -6.0, 6.0), std::abs(std::nearbyint(ratio)), log_2(std::clamp(length, 30.0, 1200.0) / 240), log_2(std::clamp(next, 30.0, 1200.0) / 240)};
    auto run = [&](const Layer& l) { std::vector<double> r; for (size_t i = 0; i < l.b.size(); i++) { double s = l.b[i]; for (size_t k = 0; k < h.size(); k++) s += l.w[i][k] * h[k]; r.push_back(s); } return r; };
    for (size_t i = 0; i < 3; i++) { h = run(layers[i]); for (auto& x : h) x = std::max(0.0, x); }
    if (beats) { auto raw = run(layers[4]); const double top = *std::max_element(raw.begin(), raw.end()); double sum = 0, mix = 0; for (auto& x : raw) { x = std::exp(x - top); sum += x; } for (size_t i = 0; i < raw.size(); i++) mix += raw[i] / sum * std::log(lengths[i]); *beats = std::exp(mix); }
    return 1 / (1 + std::exp(-run(layers[3])[0]));
}

std::array<double, 24> AkModel::keys(const std::vector<std::vector<float>>& sheet) const {
    std::vector<std::vector<std::vector<float>>> x{sheet};
    for (auto& c : convs) {
        const int H = int(x[0].size()), W = int(x[0][0].size()); std::vector<std::vector<std::vector<float>>> y;
        for (int o = 0; o < c.outs; o++) {
            std::vector<std::vector<float>> p(size_t(H), std::vector<float>(size_t(W), c.b[size_t(o)]));
            for (int i = 0; i < c.ins; i++) for (int a = 0; a < c.tall; a++) for (int b = 0; b < c.wide; b++) { const float w = c.w[size_t(((o * c.ins + i) * c.tall + a) * c.wide + b)]; const int dy = a - c.tall / 2, dx = b - c.wide / 2;
                for (int h = std::max(0, -dy); h < std::min(H, H - dy); h++) { const float* from = x[size_t(i)][size_t(h + dy)].data(); float* to = p[size_t(h)].data(); for (int k = std::max(0, -dx); k < std::min(W, W - dx); k++) to[k] += w * from[k + dx]; } }
            for (auto& r : p) for (auto& v : r) v = std::max(0.f, v); y.push_back(std::move(p));
        }
        x = std::move(y);
    }
    const size_t channels = x.size(), size = foldBias.size(), octaves = STEPS / 24; std::vector<std::array<float, STEPS>> means(channels); for (size_t c = 0; c < channels; c++) for (size_t s = 0; s < STEPS; s++) means[c][s] = float(average(x[c][s]));
    std::vector<std::vector<float>> notes(24, std::vector<float>(size)); for (size_t n = 0; n < 24; n++) for (size_t h = 0; h < size; h++) { float s = foldBias[h]; for (size_t c = 0; c < channels; c++) for (size_t o = 0; o < octaves; o++) s += fold[h * channels * octaves + c * octaves + o] * means[c][o * 24 + n]; notes[n][h] = std::max(0.f, s); }
    std::array<double, 24> r{}; for (size_t k = 0; k < 24; k++) { const size_t kind = k / 12; float s = askBias[kind]; for (size_t n = 0; n < 24; n++) for (size_t h = 0; h < size; h++) s += ask[(kind * 24 + n) * size + h] * notes[(n + 2 * (k % 12)) % 24][h]; r[k] = s; }
    const double top = *std::max_element(r.begin(), r.end()); double sum = 0; for (auto& v : r) { v = std::exp(v - top); sum += v; } for (auto& v : r) v /= sum; return r;
}

std::array<double, 8> AkModel::first(const Beats& beats, const Beats& between) const {
    std::array<double, 8> s{};
    for (size_t g = 0; g < 2; g++) { const auto& l = (g ? between : beats).looks; int counts[4] = {}; const int n = int(l.size()); for (int i = 0; i < n; i++) { double x[77]; for (int k = 0; k < 77; k++) x[k] = l[size_t(std::clamp(i - 2 + k / 11, 0, n - 1))][size_t(k % 11)]; s[g * 4 + size_t(i % 4)] += bars(x, 77); counts[i % 4]++; } for (size_t k = 0; k < 4; k++) s[g * 4 + k] = s[g * 4 + k] / counts[k] * scale; }
    const double top = *std::max_element(s.begin(), s.end()); double sum = 0; for (auto& v : s) { v = std::exp(v - top); sum += v; } for (auto& v : s) v /= sum; return s;
}

// How new every bar sounds, when the bars begin at beat number [from].
std::vector<double> AkModel::fresh(const Beats& beats, int from) const {
    const auto& looks = beats.looks; const int count = (int(looks.size()) - from) / 4; if (count <= 0) return {};
    std::vector<std::array<double, 8>> b(static_cast<size_t>(count)); for (int i = 0; i < count; i++) for (size_t k = 0; k < 8; k++) { const size_t at = size_t(from + i * 4); b[size_t(i)][k] = k < 6 ? (looks[at][k] + looks[at + 1][k] + looks[at + 2][k] + looks[at + 3][k]) / 4 : looks[at][k + 3]; }
    auto mid = [&](size_t k, int a, int z) { a = std::clamp(a, 0, count); z = std::clamp(z, 0, count); double s = 0; for (int i = a; i < z; i++) s += b[size_t(i)][k]; return z > a ? s / (z - a) : 0; };
    std::vector<double> plain(static_cast<size_t>(count));
    for (int i = 1; i < count; i++) {
        double x[35]; int at = 0; for (int w : {1, 4, 8}) for (size_t k = 0; k < 6; k++) x[at++] = mid(k, i, i + w) - mid(k, i - w, i); for (size_t k = 0; k < 6; k++) x[at++] = i > 4 ? mid(k, i - 1, i) - mid(k, i - 5, i - 1) : 0;
        for (int k = 0; k < 6; k++) x[at++] = std::abs(x[6 + k]); x[at++] = b[size_t(i)][6]; x[at++] = b[size_t(i)][7]; for (size_t k = 0; k < 3; k++) x[at++] = mid(k, i, i + 4);
        for (size_t k = 0; k < 35; k++) x[k] = (x[k] - mean[k]) / spread[k]; plain[size_t(i)] = news(x, 35);
    }
    std::vector<double> r = plain; for (int i = 0; i < count; i++) { double s = 0; int n = 0; for (int k = i % 8; k < count; k += 8) if (k > 0) { s += plain[size_t(k)]; n++; } if (n) r[size_t(i)] += s / n; } return r;
}

double AkEdge::sings(double time, double span) const { if (voice.empty()) return 0; const int a = std::max(0, int((time - begins) / VOICE_MS)), b = std::min(int(voice.size()) - 1, int((time + span - begins) / VOICE_MS)); if (b < a) return 0; double s = 0; for (int i = a; i <= b; i++) s += voice[size_t(i)]; return s / (b - a + 1); }
double AkEdge::loudAt(double time, double span) const { if (loud.empty()) return 1; const int a = std::max(0, int((time - begins) / LOUD)), b = std::min(int(loud.size()), int((time + span - begins) / LOUD)); if (b <= a || level <= 0) return 0; double s = 0; for (int i = a; i < b; i++) s += loud[size_t(i)]; return std::min(1.0, s / (b - a) / level); }

double leaves(double length) { return std::min(16000.0, length / 12); }

AkEdge* ak_listen(const AkTape* tape, int ending, const AkModel* model, AkInfer infer, void* user) try {
    const int64_t end = tape->end.load(), low0 = tape->first.load(), rate = tape->rate; const int64_t from0 = ending ? std::max(low0, end - 110 * rate) : low0, frames = std::min<int64_t>(end - from0, (ending ? 110 : 60) * rate);
    if (!ending && low0 > 0) return nullptr;
    const double begins = double(from0) * 1000 / double(rate); const Ear ear = Ear::hear(*tape, from0, frames, infer != nullptr); const int count = ear.count(); const auto& energy = ear.bands[0]; if (count < 400) return nullptr;
    auto e = std::make_unique<AkEdge>(); e->begins = begins;
    const int near = ending ? std::max(0, count - 2400) : 0; std::vector<double> env; for (int i = near; i < std::min(count, near + 2400) - 3; i += 4) { double s = 0; for (int k = 0; k < 4; k++) s += double(energy[size_t(i + k)]) * energy[size_t(i + k)]; env.push_back(std::sqrt(s / 4)); }
    e->rms = average(env); { const size_t n = std::min<size_t>(40, env.size()); e->edgeRms = average(ending ? std::vector<double>(env.end() - long(n), env.end()) : std::vector<double>(env.begin(), env.begin() + long(n))); } e->beatMs = beat_period(env);
    const double rms = average(energy); auto sounds_at = [&](int i) { double s = 0; for (int k = i; k < std::min(i + 10, count); k++) s += energy[size_t(k)]; return s / 10 > std::max(.003, rms * .08); };
    int from = 0, until = count; for (int i = 0; i < count; i += 10) if (sounds_at(i)) { from = i; break; } for (int i = (count - 1) / 10 * 10; i >= 0; i -= 10) if (sounds_at(i)) { until = std::min(count, i + 10); break; }
    const int step = LOUD / 5; for (int i = 0; i < count / step; i++) { double s = 0; for (int k = i * step; k < (i + 1) * step; k++) s += double(energy[size_t(k)]) * energy[size_t(k)]; e->loud.push_back(float(std::sqrt(s / step))); }
    const int spell = std::min(16, int(e->loud.size())); std::vector<double> smooth; for (int i = 0; i + spell <= int(e->loud.size()); i++) { double s = 0; for (int k = i; k < i + spell; k++) s += e->loud[size_t(k)]; smooth.push_back(s / spell); }
    auto sorted = smooth; std::sort(sorted.begin(), sorted.end()); e->level = sorted[(sorted.size() - 1) * 8 / 10];
    int strong = until; if (ending) for (int i = int(smooth.size()) - 1; i >= 0; i--) if (smooth[size_t(i)] > e->level * .75) { strong = std::min(until, (i + spell) * step); break; }
    { double run = 0; for (int i = from; i < std::min(count, from + 100); i++) run += energy[size_t(i)]; for (int i = from; i + 100 < count; i++) { if (energy[size_t(i)] > e->level * .5 && run / 100 > e->level * .5) { e->first = begins + i * 5; break; } run += energy[size_t(i) + 100] - energy[size_t(i)]; } }
    const int part = ending ? std::clamp(std::min(strong, until - int(leaves(begins + until * 5)) / 5), std::min(8000, count), count) + 200 : count, start = ending ? std::max(0, part - 12000) : 0; const Ear piece = start == 0 && part >= count ? ear : ear.part(start, std::min(part, count)); const double there = begins + start * 5;
    const int low = start / 32 * 32, high = ending ? std::min(count, until + 200) : std::min(count, 59 * 200); std::optional<Sounds> s; if (infer) s = ask(ear.wide, size_t(low / 4 * 441), size_t(high / 4 * 441), infer, user);
    std::optional<Pulse> pulse; if (s) { const double a = (start - low) * 5.0, b = (std::min({part, count, high}) - low) * 5.0; pulse = pulse_of(*s, a, b); if (!pulse) pulse = ending ? pulse_of(*s, std::max(a, b - 30000), b) : pulse_of(*s, a, std::min(b, a + 30000)); }
    std::optional<Tempo> tempo = s ? (pulse ? std::optional<Tempo>(Tempo{pulse->period, begins + low * 5 + pulse->bar, pulse->even * 9}) : std::nullopt) : find_tempo(piece.bands, 5, there);
    if (tempo && model) if (auto p = phrases_of(*model, piece, *tempo, there, pulse ? std::optional<double>(pulse->sure) : std::nullopt)) { tempo = p->first; e->phrases = p->second; }
    e->tempo = tempo; if (model) if (const auto sheet = sheet_of(piece.sound, piece.soundRate); !sheet.empty()) { const auto c = model->keys(sheet); const size_t b = size_t(std::max_element(c.begin(), c.end()) - c.begin()); e->key = Key{int(b % 12), b >= 12}; e->sure = c[b]; }
    e->from = begins + from * 5; e->until = begins + until * 5; e->strong = begins + strong * 5;
    if (s) { e->voice.assign(size_t(low / 32), 0); e->voice.insert(e->voice.end(), s->voice.begin(), s->voice.end()); for (double d : peaks_of(s->down)) e->downs.push_back(d + begins + low * 5); }
    return e.release();
} catch (const std::exception&) { return nullptr; }

int ak_tell_tone(const AkTape* tape, const AkModel* model, AkInfer infer, void* user, AkTone* to) try {
    const int64_t rate = tape->rate, end = tape->end.load(), first = tape->first.load(), from = std::max(first, first + (end - first) / 2 - 20 * rate), frames = std::min<int64_t>(end - from, 40 * rate); *to = {}; to->tonic = -1; if (frames < 15 * rate) return 0;
    const Ear ear = Ear::hear(*tape, from, frames, infer != nullptr); std::optional<Sounds> s; if (infer) s = ask(ear.wide, 0, std::min<size_t>(ear.wide.size(), 1499 * 441), infer, user);
    if (s) { to->heard = 1; std::copy(s->style.begin(), s->style.end(), to->style); std::copy(s->mood.begin(), s->mood.end(), to->mood); if (auto p = pulse_of(*s, 0, double(s->beat.size()) * FRAME_MS)) to->bpm = 60000 / p->period; }
    if (to->bpm == 0) if (auto t = find_tempo(ear.bands, 5, 0)) to->bpm = t->bpm();
    if (const auto sheet = sheet_of(ear.sound, ear.soundRate); !sheet.empty() && model) { const auto c = model->keys(sheet); const size_t b = size_t(std::max_element(c.begin(), c.end()) - c.begin()); to->tonic = int(b % 12); to->minor = b >= 12; to->sure = c[b]; } return 1;
} catch (const std::exception&) { return 0; }

AkModel* ak_model_new(const char* json) try { return new AkModel(Json::parse(json)); } catch (const std::exception&) { return nullptr; }
void ak_model_free(AkModel* m) { delete m; }
double ak_model_fits(const AkModel* m, double a, double b, double x, double y, double* beats) { return m->judge(a, b, x, y, beats); }
void ak_edge_free(AkEdge* e) { delete e; }
void ak_edge_about(const AkEdge* e, double* bpm, double* bar, double* from, double* until, double* level, double* strong) { *bpm = e->tempo ? e->tempo->bpm() : 0; *bar = e->tempo ? e->tempo->bar : 0; *from = e->from; *until = e->until; *level = e->level; *strong = e->strong; }
