// g++ -std=c++20 -O2 -Iengine tests/engine_test.cpp engine/*.cpp -lpthread -ldl -lm && ./a.out app/src/main/assets/automix/mixingbyakezhan.json
#include "../engine/akehook.h"
#include "../engine/dsp.hpp"
#include "../engine/json.hpp"
#include <cstdio>
#include <fstream>
#include <functional>
#include <sstream>
static int bad = 0;
static void check(const char* what, bool ok, double a = 0, double b = 0) { std::printf("%s %s (%.5f %.5f)\n", ok ? "ok  " : "FAIL", what, a, b); if (!ok) bad++; }
using Wave = std::function<float(int64_t)>;
static AkTape* tape(uint32_t rate, int64_t n, const Wave& f) { AkTape* t = ak_tape_new(rate, 1); std::vector<float> s(size_t(n) * 2); for (int64_t i = 0; i < n; i++) s[size_t(i) * 2] = s[size_t(i) * 2 + 1] = f(i); ak_tape_push(t, s.data(), uint32_t(n)); ak_tape_finish(t); return t; }
static std::vector<float> render(AkEngine* e, int64_t n) { std::vector<float> s(size_t(n) * 2), r; for (int64_t i = 0; i < n; i += 480) ak_render(e, &s[size_t(i) * 2], uint32_t(std::min<int64_t>(480, n - i))); for (size_t i = 0; i < size_t(n); i++) r.push_back(s[i * 2]); return r; }
static double pitch(const std::vector<float>& s, size_t a, size_t b, double rate) { int n = 0; double first = -1, last = 0; for (size_t i = a + 1; i < b; i++) if (s[i - 1] < 0 && s[i] >= 0) { last = double(i) - s[i] / (s[i] - s[i - 1]); if (first < 0) first = last; else n++; } return n / ((last - first) / rate); }
static float kick(double t) { return t < 0 || t > .12 ? 0 : float(std::sin(2 * PI * 60 * t) * std::exp(-t * 30) * .7); }
static float hat(double t, int64_t i) { return t < 0 || t > .03 ? 0 : float(((i * 7919) % 1000 / 500.0 - 1) * std::exp(-t * 180) * .15); }
// A song with kicks on the beats, hats between them and a chord which changes with the bars.
static float song(int64_t i, double rate, double bpm, double base) { const double t = double(i) / rate, beat = 60 / bpm, in = std::fmod(t, beat), half = std::fmod(t + beat / 2, beat); const int bar = int(t / beat / 4) % 4, b = int(t / beat) % 4; const double root = base * (bar == 1 ? 1.3348 : bar == 2 ? 1.4983 : 1); return kick(in) * (b == 0 ? 1.2f : .9f) + hat(half, i) + float(.06 * std::sin(2 * PI * root * t) + .05 * std::sin(2 * PI * root * 1.2599 * t) + .05 * std::sin(2 * PI * root * 1.4983 * t)); }

int main(int argc, char** argv) {
    { // One song follows another to the sample.
        AkEngine* e = ak_engine_new(48000, 0); AkTape* a = tape(48000, 30000, [](int64_t i) { return float(.2 + .3 * double(i) / 30000); }); AkTape* b = tape(48000, 30000, [](int64_t i) { return float(-.2 - .3 * double(i) / 30000); });
        ak_load(e, a, 1, 0, 1); ak_next(e, b, 2, 0); auto s = render(e, 72000); size_t at = 0; for (size_t i = 1; i < s.size(); i++) if (s[i - 1] > .4 && s[i] < -.1) at = i;
        check("no gap between songs", at > 0 && std::abs(s[at] + .2) < 1e-4 && std::abs(s[at - 1] - .5) < 1e-3, s[at - 1], s[at]);
        double worst = 0; for (size_t i = 20000; i < 29000; i++) worst = std::max(worst, std::abs(double(s[i + 1] - s[i]) - 1e-5)); check("the sound is left as it is", worst < 1e-6, worst);
        AkStatus st; ak_status(e, &st); check("the end is told", st.ended && st.song == 2 && !st.playing, st.at); ak_engine_free(e); ak_tape_free(a); ak_tape_free(b);
    }
    { // Other rates and speeds keep the pitch.
        AkTape* a = tape(44100, 44100 * 12, [](int64_t i) { return float(.5 * std::sin(2 * PI * 440 * double(i) / 44100)); });
        for (float v : {1.f, 1.06f, .8f, 1.5f}) { AkEngine* e = ak_engine_new(48000, 0); ak_speed(e, v); ak_load(e, a, 1, 0, 1); auto s = render(e, 48000 * 6); const double p = pitch(s, 24000, 48000 * 6, 48000); AkStatus st; ak_status(e, &st); double top = 0; for (size_t i = 24000; i < s.size(); i++) top = std::max(top, double(std::abs(s[i])));
            check("pitch stays", std::abs(p - 440) < .6, v, p); check("time goes as fast as asked", std::abs(st.at - 6000 * v) < 40, st.at); check("as loud as before", top > .48 && top < .54, top); ak_engine_free(e); }
        ak_tape_free(a);
    }
    { // A jump, a pause and the limiter.
        AkEngine* e = ak_engine_new(48000, 0); AkTape* a = tape(48000, 480000, [](int64_t i) { return float(1.8 * std::sin(2 * PI * 100 * double(i) / 48000)); }); ak_load(e, a, 1, 0, 1); auto s = render(e, 48000); double top = 0, click = 0; for (float x : s) top = std::max(top, double(std::abs(x)));
        check("nothing gets above full scale", top <= .9851 && top > .9, top); AkStatus st; ak_seek(e, 5000); s = render(e, 4800); ak_status(e, &st); check("jumps", std::abs(st.at - 5075) < 30, st.at); ak_play(e, 0); s = render(e, 4800); for (size_t i = 1; i < s.size(); i++) click = std::max(click, double(std::abs(s[i] - s[i - 1]))); check("pauses without a click", click < .06 && std::abs(s.back()) < 1e-6, click);
        float g[10] = {0, 0, 0, 0, 0, 6, 0, 0, 0, 0}; ak_equalizer(e, 1, g, 0); ak_engine_free(e); ak_tape_free(a);
    }
    { // The equalizer raises what it is told to, against the rest.
        auto level = [](double f, float gain) { AkEngine* e = ak_engine_new(48000, 0); AkTape* a = tape(48000, 96000, [f](int64_t i) { return float(.1 * std::sin(2 * PI * f * double(i) / 48000)); }); float g[10] = {0, 0, 0, 0, 0, gain, 0, 0, 0, 0}; ak_equalizer(e, 1, g, 0); ak_load(e, a, 1, 0, 1); auto s = render(e, 90000); double t = 0; for (size_t i = 60000; i < 90000; i++) t = std::max(t, double(std::abs(s[i]))); ak_engine_free(e); ak_tape_free(a); return t; };
        const double up = 20 * std::log10(level(1000, 12) / level(60, 12)); check("twelve decibels at 1 kHz", std::abs(up - 12) < .6, up); check("flat is flat", std::abs(level(1000, 0) - .1) < 1e-4);
    }
    if (argc < 2) return bad;
    std::stringstream text; text << std::ifstream(argv[1]).rdbuf(); AkModel* m = ak_model_new(text.str().c_str()); check("the model is read", m != nullptr); if (!m) return 1;
    { // The numbers which were written into the file when it was trained.
        const Json j = Json::parse(text.str().c_str()); double worst = 0; for (auto& c : j["check"].list) { const auto x = c["x"].numbers(); worst = std::max(worst, std::abs(ak_model_fits(m, x[0], x[1], x[2], x[3], nullptr) - c["fits"].number)); } check("it judges as it was trained", worst < 2e-3, worst);
    }
    { // Two songs of 124 and 128 beats a minute, at different rates: heard, planned, mixed, and the kicks fall together.
        AkTape* a = tape(44100, 44100 * 150, [](int64_t i) { return song(i, 44100, 124, 220); }); AkTape* b = tape(48000, 48000 * 150, [](int64_t i) { return song(i + 9000, 48000, 128, 220); }); AkEdge* x = ak_listen(a, 1, m, nullptr, nullptr); AkEdge* y = ak_listen(b, 0, m, nullptr, nullptr); double bpm, bar, from, until, level, strong; ak_edge_about(x, &bpm, &bar, &from, &until, &level, &strong); check("tempo of the ending song", std::abs(bpm - 124) < .05, bpm, std::fmod(bar, 60000 / 124.0)); ak_edge_about(y, &bpm, &bar, &from, &until, &level, &strong); check("tempo of the next one", std::abs(bpm - 128) < .05, bpm);
        AkPlan p; ak_make_plan(m, x, y, 150000, 150000, 0, &p); check("they are mixed beat to beat", p.matched && std::abs(p.speed - 124.0 / 128) < 1e-3, p.start, p.overlap);
        AkEngine* e = ak_engine_new(48000, 0); ak_load(e, a, 1, p.start - 3000, 1); ak_next(e, b, 2, 0); ak_plan_set(e, &p); render(e, 480); AkStatus st;
        // Only the kicks of the next song are left to hear what it does alone: its place says where they are.
        double worst = 0; int heard = 0; std::vector<float> all; for (int i = 0; i < 2300; i++) { auto s = render(e, 480); all.insert(all.end(), s.begin(), s.end()); ak_status(e, &st); if (st.mixing && st.song == 2 && st.mix < .8) { const double t = p.start + st.mix * p.overlap, beatA = t / (60000 / 124.0), beatB = (st.at + 9000 / 48.0) / (60000 / 128.0); double off = beatA - beatB; off -= std::nearbyint(off); worst = std::max(worst, std::abs(off) * 60000 / 124); heard++; } }
        check("the beats fall together", heard > 100 && worst < 12, worst, heard); ak_status(e, &st); check("the next song goes on alone", st.song == 2 && !st.mixing && st.playing, st.at);
        double top = 0, gap = 0, run = 0; for (size_t i = 24000; i < all.size(); i++) { top = std::max(top, double(std::abs(all[i]))); run = std::abs(all[i]) < 1e-4 ? run + 1 : 0; gap = std::max(gap, run); } check("no hole in the mix", gap < 480 && top <= .9851, gap, top);
        AkTone ta, tb; ak_tell_tone(a, m, nullptr, nullptr, &ta); ak_tell_tone(b, m, nullptr, nullptr, &tb); check("tones are told", std::abs(ta.bpm - 124) < .2 && ta.tonic >= 0, ta.bpm, ta.tonic); check("they go together", ak_together(&ta, &tb)); AkTone list[2] = {tb, ta}; list[1].bpm = 97; check("the fitting song is chosen", ak_pick(&ta, list, 2, m) == 0);
        ak_engine_free(e); ak_edge_free(x); ak_edge_free(y); ak_tape_free(a); ak_tape_free(b);
    }
    ak_model_free(m); std::printf("%d wrong\n", bad); return bad;
}
