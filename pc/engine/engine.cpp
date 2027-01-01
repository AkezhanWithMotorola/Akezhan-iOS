// The bus. Songs lie on it to the sample: one follows another without a gap, and a mix begins exactly on its beat.
#include "akehook.h"
#include "dsp.hpp"
#include <mutex>
#include <string>

#define MINIAUDIO_IMPLEMENTATION
#define MA_NO_DECODING
#define MA_NO_ENCODING
#define MA_NO_GENERATION
#define MA_NO_RESOURCE_MANAGER
#define MA_NO_NODE_GRAPH
#define MA_NO_ENGINE
#include "third_party/miniaudio.h"

AkTape* ak_tape_new(uint32_t rate, int wide) { return new AkTape(rate, wide != 0); }
AkTape* ak_tape_keep(AkTape* t) { if (t) t->users.fetch_add(1); return t; }
void ak_tape_free(AkTape* t) { if (t && t->users.fetch_sub(1) == 1) delete t; }
void ak_tape_push(AkTape* t, const float* s, uint32_t n) { t->push(s, n); }
void ak_tape_finish(AkTape* t) { t->done.store(true, std::memory_order_release); }
int ak_tape_finished(const AkTape* t) { return t->done.load(std::memory_order_acquire); }
double ak_tape_ms(const AkTape* t) { return t->end.load() * 1000.0 / t->rate; }
double ak_tape_begins(const AkTape* t) { return t->first.load() * 1000.0 / t->rate; }
void ak_tape_forget(AkTape* t, double ms) { t->forget(int64_t(ms / 1000 * t->rate)); }
void ak_tape_restart(AkTape* t, double ms) { t->restart(std::max<int64_t>(0, int64_t(ms / 1000 * t->rate))); }

namespace {
constexpr int BLOCK = 64;

// One song on the bus, or a voice.
struct Voice {
    AkTape* tape; uint64_t song; uint32_t out;
    double pos, step;            // the place of the next frame in the tape, and how far a frame of the speaker goes at speed 1
    Sinc sinc; Stretch stretch; MixSound sound;
    bool stretching = false; double speed = 1;
    std::vector<float> pool; int have = 0; double in = 0; // what the stretch made, and the place in it
    std::vector<float> raw;
    bool starved = false;

    Voice(AkTape* t, uint64_t id, double at_ms, uint32_t rate) : tape(ak_tape_keep(t)), song(id), out(rate), pos(std::max(0.0, at_ms) / 1000 * t->rate), step(double(t->rate) / rate), sinc(step), pool(size_t(1) << 16), raw(size_t(1) << 14) { sound.reset(rate); }
    ~Voice() { ak_tape_free(tape); }
    double ms() const { return pos * 1000 / tape->rate; }
    void move(double at_ms) { pos = std::max(0.0, at_ms) / 1000 * tape->rate; stretching = false; }
    bool over() const { return tape->done.load(std::memory_order_acquire) && pos >= double(tape->end.load()); }
    // How many frames of the speaker are left, or a large number while the tape grows.
    int64_t left() const { return tape->done.load(std::memory_order_acquire) ? std::max<int64_t>(0, int64_t(std::ceil((double(tape->end.load()) - pos) / (step * speed) - 1e-6))) : int64_t(1) << 40; }

    void fill(float* to, int count, double want) {
        const int64_t end = tape->end.load(std::memory_order_acquire); const bool done = tape->done.load(std::memory_order_acquire);
        if (pos < tape->first.load() || (!done && pos + count * step * want + tape->rate * .1 > double(end))) { starved = true; std::memset(to, 0, size_t(count) * 8); return; }
        starved = false;
        if (std::abs(want - 1) < 1e-4) want = 1;
        if (!stretching && want != 1) { stretching = true; stretch.begin(pos, tape->rate); have = 0; in = pos - double(std::llround(pos)); }
        speed = want;
        if (!stretching) {
            const int64_t whole = int64_t(std::floor(pos)); double part = pos - double(whole);
            if (step == 1 && part < 1e-7) tape->read(whole, to, uint32_t(count));
            else {
                const int need = int(part + count * step) + Sinc::HALF * 2 + 2;
                if (int(raw.size()) < need * 2) raw.resize(size_t(need) * 2);
                tape->read(whole - Sinc::HALF, raw.data(), uint32_t(need));
                for (int i = 0; i < count; i++) { const double x = part + i * step; const int k = int(x); sinc.at(&raw[size_t(Sinc::HALF + k) * 2], x - k, to[i * 2], to[i * 2 + 1]); }
            }
            pos += count * step;
            return;
        }
        for (int i = 0; i < count; i++) {
            if (have == 0) { tape->read(std::llround(pos) - Sinc::HALF, pool.data(), Sinc::HALF); have = Sinc::HALF; in += Sinc::HALF; }
            while (int(in) + Sinc::HALF + 1 >= have) {
                // Room for the next grain: what lies behind goes.
                const int keep = std::max(0, int(in) - Sinc::HALF);
                if (keep > 0) { std::memmove(pool.data(), pool.data() + keep * 2, size_t(have - keep) * 8); have -= keep; in -= keep; }
                stretch.next(*tape, want, pool.data() + have * 2); have += stretch.size();
            }
            const int k = int(in);
            sinc.at(&pool[size_t(k) * 2], in - k, to[i * 2], to[i * 2 + 1]);
            in += step; pos += step * want;
        }
        // Back at its own speed it goes on from where it truly is, and nobody hears the change.
        if (want == 1) {
            const double truly = double(stretch.truly()) - (have - in);
            if (std::abs(truly - pos) < tape->rate * .05) { pos = truly; stretching = false; }
        }
    }
};

struct Plan { AkPlan p; float at(int who, int knob, double t) const { const double x = std::clamp(t, 0.0, 1.0) * 128; const int i = std::min(127, int(x)); const float a = p.knobs[who][knob][i]; return a + (p.knobs[who][knob][i + 1] - a) * float(x - i); } };

struct Order { enum Kind { LOAD, NEXT, PLAN, PLAY, SEEK, VOLUME, SPEED, EQ, SAY } kind; Voice* voice = nullptr; Plan* plan = nullptr; double a = 0, b = 0; std::array<float, 11> eq{}; };

// One writes, one reads.
template <class T, size_t N> struct Pipe {
    std::array<T, N> all{}; std::atomic<size_t> in{0}, out{0};
    bool put(const T& x) { const size_t i = in.load(std::memory_order_relaxed); if (i - out.load(std::memory_order_acquire) >= N) return false; all[i % N] = x; in.store(i + 1, std::memory_order_release); return true; }
    bool take(T& x) { const size_t o = out.load(std::memory_order_relaxed); if (o == in.load(std::memory_order_acquire)) return false; x = all[o % N]; out.store(o + 1, std::memory_order_release); return true; }
};
struct Waste { Voice* voice = nullptr; Plan* plan = nullptr; };
}

struct AkEngine {
    uint32_t rate = 48000;
    // Only the thread of the speaker touches these.
    Voice* now = nullptr; Voice* next = nullptr; Voice* talk = nullptr; Plan* plan = nullptr;
    bool mixing = false, wants = false; float gate = 0, volume = 1, volumeGoal = 1, volumeStep = .001f, speed = 1, duck = 1, duckGoal = 1;
    double jump = -1; Voice* fresh = nullptr; bool freshPlays = false;
    // What follows a song which waits for the silence it is changed in.
    Voice* freshNext = nullptr; Plan* freshPlan = nullptr;
    Equalizer eq; Limiter limit;
    std::array<float, BLOCK * 2> one{}, two{}, three{};
    float bassLow = 0, bassNow = 0, loudNow = 0;
    // Between the threads.
    std::mutex door; // among those who give orders
    Pipe<Order, 256> orders; Pipe<Waste, 256> waste;
    std::atomic<uint64_t> song{0}; std::atomic<double> at{0}, mix{-1}; std::atomic<int> playing{0}, starving{0}, ended{0}, hasNext{0}, saying{0}; std::atomic<float> bass{0}, loud{0};
    std::array<std::atomic<float>, 8192> heard{}; std::atomic<uint32_t> head{0};
    std::array<float, 128> bars{};
    // The speaker.
    ma_context context{}; ma_device device{}; bool haveContext = false, haveDevice = false, null = false; std::string name; double delay = 0;

    ~AkEngine() {
        stopDevice(); if (haveContext) ma_context_uninit(&context);
        Order o; while (orders.take(o)) { delete o.voice; delete o.plan; }
        clean(); delete now; delete next; delete talk; delete plan; delete fresh; delete freshNext; delete freshPlan;
    }
    void clean() { Waste w; while (waste.take(w)) { delete w.voice; delete w.plan; } }
    void give(const Order& o) { std::lock_guard<std::mutex> l(door); clean(); for (int i = 0; i < 200 && !orders.put(o); i++) ma_sleep(2); }
    void toss(Voice*& v) { if (v) waste.put({v, nullptr}); v = nullptr; }
    void toss(Plan*& p) { if (p) waste.put({nullptr, p}); p = nullptr; }

    void obey() {
        Order o;
        while (orders.take(o)) switch (o.kind) {
            case Order::LOAD: toss(fresh); toss(freshNext); toss(freshPlan); fresh = o.voice; freshPlays = o.a != 0; jump = -1; ended = 0; if (!fresh) { toss(now); toss(next); toss(plan); mixing = false; song = 0; } break;
            case Order::NEXT: if (fresh) { toss(freshNext); toss(freshPlan); freshNext = o.voice; hasNext = o.voice != nullptr; break; }
                // While two songs sound together the one which comes in is not to be taken away.
                if (mixing && next) { if (o.voice) waste.put({o.voice, nullptr}); } else { toss(next); next = o.voice; toss(plan); } hasNext = next != nullptr; break;
            case Order::PLAN: if (fresh) { toss(freshPlan); freshPlan = o.plan; break; }
                if (mixing) { if (o.plan) waste.put({nullptr, o.plan}); } else { toss(plan); plan = o.plan; } break;
            case Order::PLAY: wants = o.a != 0; if (wants) ended = 0; break;
            case Order::SEEK: jump = o.a; ended = 0; break;
            case Order::VOLUME: volumeGoal = float(o.a); volumeStep = float(1.0 / std::max(1.0, o.b * rate / BLOCK)); volumeStep *= std::max(.02f, std::abs(volumeGoal - volume)); break;
            case Order::SPEED: speed = float(std::clamp(o.a, .25, 4.0)); break;
            case Order::EQ: eq.set(true, o.eq.data(), o.eq[10]); break;
            case Order::SAY: toss(talk); talk = o.voice; duckGoal = talk ? float(o.a) : 1; saying = talk != nullptr; break;
        }
    }

    void script(Voice& v, float* s, int count, int who, double t) {
        float k[4] = {1, 1, 0, 0};
        if (plan) for (int i = 0; i < 4; i++) k[i] = plan->at(who, i, t);
        if (who == 0 && t < 0) { k[0] = k[1] = 1; k[2] = k[3] = 0; }
        v.sound.block(s, count, k, plan ? plan->p.beat * .75 : 400, plan ? std::clamp((1 - t) / .04, 0.0, 1.0) : 0, plan != nullptr);
    }

    void take() { // the next song is the one which plays now
        toss(now); now = next; next = nullptr; mixing = false; toss(plan); hasNext = 0; mix = -1;
        if (now) song = now->song;
    }

    void block(float* to, int count) {
        std::memset(to, 0, size_t(count) * 8);
        // Whatever is changed at once is done in silence: it takes a few milliseconds to get there.
        const bool change = fresh || jump >= 0; const bool open = wants && !change;
        const float to_gate = open ? 1.f : 0.f; const float from = gate; const float rise = count / (rate * .012f);
        gate = to_gate > gate ? std::min(to_gate, gate + rise) : std::max(to_gate, gate - rise);
        if (gate == 0 && from == 0 && change) {
            if (fresh) { toss(now); toss(next); toss(plan); mixing = false; mix = -1; now = fresh; fresh = nullptr; next = freshNext; freshNext = nullptr; plan = freshPlan; freshPlan = nullptr; song = now->song; hasNext = next != nullptr; wants = freshPlays; }
            if (jump >= 0 && now) { if (mixing) take(); if (now) now->move(jump); }
            jump = -1;
            if (now) at = now->ms();
        }
        starving = 0;
        if (now && (gate > 0 || from > 0)) {
            int done = 0;
            while (done < count && now) {
                int n = count - done;
                float* part = one.data() + done * 2;
                if (plan && next && !mixing && speed == 1) {
                    // How far it is to the beginning of the mix, to the frame.
                    const double left = (plan->p.start - now->ms()) / 1000 * rate;
                    if (left <= 0 && now->ms() < plan->p.start + 400) { mixing = true; next->move(plan->p.cue); }
                    else if (left <= 0) { toss(plan); }
                    else if (left < n) n = std::max(1, int(std::ceil(left)));
                }
                if (mixing && plan && next) {
                    const double t = (now->ms() - plan->p.start) / plan->p.overlap;
                    const double wait = (plan->p.start + plan->p.enter - now->ms()) / 1000 * rate;
                    now->fill(part, n, 1);
                    if (now->starved && !now->over()) { starving = 1; std::memset(part, 0, size_t(n) * 8); }
                    script(*now, part, n, 0, t);
                    float* other = two.data(); std::memset(other, 0, size_t(n) * 8);
                    if (wait < n) {
                        const int skip = std::max(0, int(std::lround(wait)));
                        // Near the end the next song returns to its own speed.
                        const double calm = std::clamp((t - .86) / .12, 0.0, 1.0);
                        next->fill(other + skip * 2, n - skip, plan->p.speed + (1 - plan->p.speed) * calm);
                        if (next->starved) starving = 1;
                    }
                    script(*next, other, n, 1, t);
                    for (int i = 0; i < n * 2; i++) part[i] += other[i];
                    mix = std::clamp(t, 0.0, 1.0);
                    if (t >= .5 && song != next->song) song = next->song;
                    done += n;
                    if (t >= 1 || now->over()) take();
                    continue;
                }
                const int64_t rest = now->left();
                if (rest > 0) {
                    n = int(std::min<int64_t>(n, rest));
                    now->fill(part, n, speed);
                    if (now->starved) { starving = 1; std::memset(part, 0, size_t(n) * 8); done += n; continue; }
                    script(*now, part, n, 1, 2);
                    done += n;
                } else if (next) take();
                else { std::memset(part, 0, size_t(count - done) * 8); done = count; wants = false; gate = 0; ended = 1; }
            }
            const Voice* shown = mixing && next && song == next->song ? next : now;
            if (shown) at = shown->ms();
            duck += (duckGoal - duck) * .02f;
            for (int i = 0; i < count; i++) { const float g = (from + (gate - from) * (i + 1) / count) * duck; to[i * 2] = one[size_t(i) * 2] * g; to[i * 2 + 1] = one[size_t(i) * 2 + 1] * g; }
        }
        eq.run(to, count, rate);
        if (talk && wants) {
            if (talk->left() <= 0) { toss(talk); duckGoal = 1; saying = 0; }
            else { talk->fill(three.data(), count, 1); if (!talk->starved) for (int i = 0; i < count * 2; i++) to[i] += three[size_t(i)]; }
        } else if (!talk) duckGoal = 1;
        measure(to, count);
        const float before = volume;
        volume = volumeGoal > volume ? std::min(volumeGoal, volume + volumeStep) : std::max(volumeGoal, volume - volumeStep);
        if (before != 1 || volume != 1) for (int i = 0; i < count; i++) { const float g = before + (volume - before) * (i + 1) / count; to[i * 2] *= g * g; to[i * 2 + 1] *= g * g; }
        limit.run(to, count);
    }

    void measure(const float* s, int count) {
        uint32_t h = head.load(std::memory_order_relaxed); const float k = float(1 - std::exp(-2 * PI * 120 / rate)); float b = 0, l = 0;
        for (int i = 0; i < count; i++) {
            const float x = (s[i * 2] + s[i * 2 + 1]) * .5f; bassLow += (x - bassLow) * k; b += bassLow * bassLow; l += x * x;
            heard[h % heard.size()].store(x, std::memory_order_relaxed); h++;
        }
        head.store(h, std::memory_order_release);
        b = std::sqrt(b / count); l = std::sqrt(l / count);
        bassNow += (b - bassNow) * (b > bassNow ? .5f : .03f); loudNow += (l - loudNow) * (l > loudNow ? .3f : .03f);
        bass = bassNow; loud = loudNow;
    }

    void render(float* to, uint32_t frames) {
        obey();
        while (frames) { const int n = int(std::min<uint32_t>(frames, BLOCK)); block(to, n); to += n * 2; frames -= uint32_t(n); }
        playing = wants;
    }

    static void speaker(ma_device* d, void* out, const void*, ma_uint32 frames) { static_cast<AkEngine*>(d->pUserData)->render(static_cast<float*>(out), frames); }
    void stopDevice() { if (haveDevice) ma_device_uninit(&device); haveDevice = false; }
    bool startDevice() {
        stopDevice();
        if (!haveContext) haveContext = ma_context_init(nullptr, 0, nullptr, &context) == MA_SUCCESS;
        ma_device_config c = ma_device_config_init(ma_device_type_playback);
        c.playback.format = ma_format_f32; c.playback.channels = 2; c.sampleRate = rate; c.dataCallback = speaker; c.pUserData = this; c.periodSizeInMilliseconds = 12; c.periods = 3; c.noClip = MA_TRUE;
        ma_device_id id{};
        if (haveContext && !name.empty()) { ma_device_info* all = nullptr; ma_uint32 n = 0; if (ma_context_get_devices(&context, &all, &n, nullptr, nullptr) == MA_SUCCESS) for (ma_uint32 i = 0; i < n; i++) if (name == all[i].name) { id = all[i].id; c.playback.pDeviceID = &id; } }
        null = false;
        bool ok = haveContext && ma_device_init(&context, &c, &device) == MA_SUCCESS;
        if (!ok) {
            // No speaker at all: time goes on nevertheless, so that the program does not stand still.
            const ma_backend silent[] = {ma_backend_null}; ma_device_config q = c; q.playback.pDeviceID = nullptr;
            ok = ma_device_init_ex(silent, 1, nullptr, &q, &device) == MA_SUCCESS; null = true;
        }
        if (!ok) return false;
        haveDevice = true;
        rate = device.sampleRate; delay = 1000.0 * device.playback.internalPeriodSizeInFrames * device.playback.internalPeriods / std::max<ma_uint32>(1, device.playback.internalSampleRate);
        return true;
    }
};

AkEngine* ak_engine_new(uint32_t rate, int speaker) {
    auto* e = new AkEngine; e->rate = rate;
    if (speaker) { if (!e->startDevice()) { e->rate = rate ? rate : 48000; } }
    else if (!rate) e->rate = 48000;
    e->limit.reset(e->rate);
    if (e->haveDevice) ma_device_start(&e->device);
    return e;
}
void ak_engine_free(AkEngine* e) { delete e; }
uint32_t ak_engine_rate(const AkEngine* e) { return e->rate; }
void ak_load(AkEngine* e, AkTape* t, uint64_t song, double at, int play) { Order o{Order::LOAD}; o.voice = t ? new Voice(t, song, at, e->rate) : nullptr; o.a = play; e->give(o); }
void ak_next(AkEngine* e, AkTape* t, uint64_t song, double from) { Order o{Order::NEXT}; o.voice = t ? new Voice(t, song, from, e->rate) : nullptr; e->give(o); }
void ak_plan_set(AkEngine* e, const AkPlan* p) { Order o{Order::PLAN}; o.plan = p ? new Plan{*p} : nullptr; e->give(o); }
void ak_play(AkEngine* e, int on) { Order o{Order::PLAY}; o.a = on; e->give(o); }
void ak_seek(AkEngine* e, double at) { Order o{Order::SEEK}; o.a = std::max(0.0, at); e->give(o); }
void ak_volume(AkEngine* e, float v, float seconds) { Order o{Order::VOLUME}; o.a = std::clamp(v, 0.f, 1.f); o.b = std::max(.03f, seconds); e->give(o); }
void ak_speed(AkEngine* e, float v) { Order o{Order::SPEED}; o.a = v; e->give(o); }
void ak_equalizer(AkEngine* e, int on, const float* gains, float bass) { Order o{Order::EQ}; for (size_t i = 0; i < 10; i++) o.eq[i] = on ? std::clamp(gains[i], -15.f, 15.f) : 0; o.eq[10] = on ? std::clamp(bass, 0.f, 15.f) : 0; e->give(o); }
void ak_say(AkEngine* e, AkTape* t, float duck) { Order o{Order::SAY}; o.voice = t ? new Voice(t, 0, 0, e->rate) : nullptr; o.a = duck; e->give(o); }
int ak_saying(const AkEngine* e) { return e->saying; }
void ak_status(AkEngine* e, AkStatus* s) {
    s->song = e->song; s->at = e->at; s->playing = e->playing; s->mix = std::max(0.0, e->mix.load()); s->mixing = e->mix.load() >= 0; s->starving = e->starving; s->ended = e->ended; s->has_next = e->hasNext;
    s->device = e->haveDevice && !e->null; s->latency = e->delay + 1000.0 * e->limit.delay() / e->rate; s->bass = e->bass; s->loud = e->loud;
}
void ak_render(AkEngine* e, float* to, uint32_t frames) { e->render(to, frames); }

void ak_bars(AkEngine* e, float* out, int count) {
    constexpr size_t N = 2048;
    static thread_local std::vector<double> re(N), im(N);
    const uint32_t h = e->head.load(std::memory_order_acquire);
    for (size_t i = 0; i < N; i++) { re[i] = e->heard[(h - uint32_t(N) + uint32_t(i)) % e->heard.size()].load(std::memory_order_relaxed) * (.5 - .5 * std::cos(2 * PI * double(i) / N)); im[i] = 0; }
    transform(re, im);
    count = std::min(count, 128);
    for (int b = 0; b < count; b++) {
        const double low = 40 * std::pow(350.0, double(b) / count), high = 40 * std::pow(350.0, double(b + 1) / count);
        const size_t i = std::max<size_t>(1, size_t(low * N / e->rate)), j = std::max(i + 1, std::min<size_t>(N / 2, size_t(high * N / e->rate)));
        double top = 0; for (size_t k = i; k < j; k++) top = std::max(top, std::hypot(re[k], im[k]));
        const double db = 20 * std::log10(top / (N / 4) + 1e-9) + 3.0 * std::log2(low / 1000) * .6;
        const float want = float(std::clamp((db + 62) / 56, 0.0, 1.0)); float& v = e->bars[size_t(b)];
        v += (want - v) * (want > v ? .55f : .14f); out[b] = v;
    }
}

int ak_devices(AkEngine* e, char* names, int size) {
    if (!e->haveContext && ma_context_init(nullptr, 0, nullptr, &e->context) == MA_SUCCESS) e->haveContext = true;
    ma_device_info* all = nullptr; ma_uint32 n = 0; std::string text;
    if (!e->haveContext || ma_context_get_devices(&e->context, &all, &n, nullptr, nullptr) != MA_SUCCESS) n = 0;
    for (int usual = 1; usual >= 0; usual--) for (ma_uint32 i = 0; i < n; i++) if (!!all[i].isDefault == !!usual) { text += all[i].name; text += '\n'; }
    if (size > 0) { const size_t k = std::min(size_t(size - 1), text.size()); std::memcpy(names, text.data(), k); names[k] = 0; }
    return int(n);
}
void ak_device(AkEngine* e, const char* name) {
    // The songs on the bus know the rate of the speaker, so it stays.
    const uint32_t rate = e->rate; e->name = name ? name : "";
    if (e->startDevice()) { e->rate = rate; ma_device_start(&e->device); }
}
