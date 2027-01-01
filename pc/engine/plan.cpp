// What will happen at the end of a song: where the mix begins, on which beat the next one comes in, and how the knobs move. As MixModel.kt in the app.
#include "ears.hpp"
double leaves(double length);

namespace {
struct Mix { double start, cue, overlap, speed; const Style* style; double enter = 0, beat = 500; };

double news(const std::optional<Phrases>& p, double time, double bar) { if (!p) return 0; const double place = (time - p->first) / bar; if (std::abs(place - std::nearbyint(place)) > .1) return 0; const long i = long(std::nearbyint(place)); return i >= 0 && i < long(p->news.size()) ? p->news[size_t(i)] : 0; }

double overlap_of(double duration, const AkEdge* a, const AkEdge* b) {
    const double plain = std::clamp(duration / 20, 1400.0, 4200.0); if (!a || !b) return plain;
    if (a->rms > .01 && a->edgeRms < a->rms * .28) return 3000; if (a->edgeRms > .08 && b->edgeRms > .08) return 1500; if (!a->beatMs || !b->beatMs || std::abs(*a->beatMs - *b->beatMs) > *a->beatMs * .08) return plain; return std::clamp(*a->beatMs * 4.0, 1400.0, 4200.0);
}

// Nothing gives a mix away like two voices.
double duet(const AkEdge& a, double start, const AkEdge& b, double cue, double overlap, double speed) { if (a.voice.empty() || b.voice.empty()) return 0; const int n = std::max(1, int(overlap / VOICE_MS)); double s = 0; for (int i = 0; i < n; i++) s += a.sings(start + i * VOICE_MS, 1) * b.sings(cue + i * VOICE_MS * speed, 1); return s / n; }

// Both play beat to beat for some bars.
std::optional<Mix> together(double duration, double nextDuration, const AkEdge* oe, const AkEdge* ne, const AkModel& model, bool clash, double after, double end, std::optional<double> room = {}) {
    if (clash || !oe || !ne || !oe->tempo || !ne->tempo) return {}; const AkEdge& out = *oe; const AkEdge& next = *ne; const Tempo a = *out.tempo, b = *next.tempo;
    const double ratio = log_2(b.bpm() / a.bpm()), speed = std::pow(2.0, std::nearbyint(ratio) - ratio); if (std::abs(speed - 1) > .08 || std::min(a.strength, b.strength) < 2) return {};
    const double x = out.phrases ? out.phrases->onBeat : 1, y = next.phrases ? next.phrases->onBeat : 1; if (x * y + (1 - x) * (1 - y) < .6) return {};
    double wish = 32; model.judge(a.bpm(), b.bpm(), duration / 1000, (nextDuration > 0 ? nextDuration : 210000) / 1000, &wish); const double nextBar = b.period * 4, ahead = b.bar + std::ceil((next.from - b.bar - b.period * .2) / nextBar) * nextBar;
    std::vector<double> opens; for (int i = 0; i <= 16; i++) { const double t = ahead + i * nextBar; if (t - ahead < 32000 && next.loudAt(t, nextBar) > .75 && next.loudAt(t, nextBar * 4) > .75) opens.push_back(t); }
    const Style* style = model.style(!opens.empty() || room ? "takeover" : "blend"); if (!style) style = &model.styles[0];
    double beats = room ? *room : style->swap < .1 ? (a.period * 16 < 8000 ? 32 : 16) : std::clamp(std::pow(2.0, std::nearbyint(log_2(wish))), 32.0, 64.0); while (beats > 16 && beats * a.period > std::min(36000.0, duration / 5)) beats /= 2;
    const double overlap = beats * a.period, bar = a.period * 4, half = style->swap * overlap, latest = a.bar + std::floor((end - overlap - a.bar) / bar + .02) * bar;
    std::vector<std::pair<double, double>> starts, cues;
    for (int i = 0; i <= std::min(8, int(18000 / bar)); i++) { const double t = latest - i * bar; if (t < duration * .5 || t < after) continue; double least = 1; for (int n = 0; n < int(std::lround(overlap / bar)); n++) least = std::min(least, out.loudAt(t + n * bar, bar)); starts.push_back({t, news(out.phrases, t, bar) + (half > 0 ? .5 * news(out.phrases, t + half, bar) : 0) + 1.5 * least - (latest - t) / bar * .05 - .4 * out.sings(t + overlap - 300, 500)}); }
    const double swap = std::nearbyint(half * speed / nextBar) * nextBar; if (opens.empty()) for (int i = 0; i <= 8; i++) if (i == 0 || i * nextBar < 24000) opens.push_back(ahead + i * nextBar);
    for (double t : opens) cues.push_back({t, news(next.phrases, t + swap, nextBar) + (swap > 0 ? .3 * news(next.phrases, t, nextBar) : 0) + 2 * next.loudAt(t + swap, nextBar * 4) - (t - ahead) / nextBar * .06});
    double best = -1e18; std::optional<Mix> r; for (auto& s : starts) for (auto& c : cues) { const double v = s.second + c.second - 5 * duet(out, s.first, next, c.first, overlap, speed); if (v > best) { best = v; r = Mix{s.first, std::max(0.0, c.first), overlap, speed, style, 0, a.period}; } } return r;
}

// The beats do not go together: the ending song is thrown into an echo, and the next one comes in on its first beat.
std::optional<Mix> drop(double duration, const AkEdge* out, const AkEdge* next, const AkModel& model, double after, double end, int bars) {
    const Style* style = model.style("drop"); if (!style) return {}; const Tempo* a = out && out->tempo ? &*out->tempo : nullptr; const double beat = a ? a->period : 500, bar = beat * 4, length = bar * bars, enter = style->swap * length;
    auto possible = [&](double t) { return t - enter >= after && t - enter >= duration * .4 && t - enter + length <= duration - 180; }; std::optional<double> at; double best = -1e18;
    if (!a) { const double latest = std::min(end, duration - 200 - length + enter); if (out) for (double t : out->downs) if (t > latest - 12000 && t <= latest && possible(t)) { const double v = out->loudAt(t - 3000, 3000) - out->sings(t - 400, 500) - (latest - t) / 30000; if (v > best) { best = v; at = t; } } if (!at && possible(std::max(latest, after + enter))) at = std::max(latest, after + enter); }
    else { const double latest = a->bar + std::floor((end - a->bar) / bar + .02) * bar; for (int i = -6; i <= 8; i++) { const double t = latest - i * bar; if (!((t <= latest || latest - enter < after) && possible(t))) continue; const double v = news(out->phrases, t, bar) + 1.5 * std::min(out->loudAt(t - bar, bar), out->loudAt(t - bar * 2, bar)) - std::abs(latest - t) / bar * .05 - .4 * out->sings(t - 400, 500); if (v > best) { best = v; at = t; } } }
    if (!at) return {}; double cue = 0; best = -1e18;
    if (next && !next->tempo) {
        std::optional<double> opens; double top = -1e18, loudest = next->from; for (int i = 0; i <= 80; i++) { const double t = next->from + i * 250.0; if (!opens && next->loudAt(t, 2000) > .65 && next->loudAt(t, 6000) > .65) opens = t; const double v = next->loudAt(t, 6000) - (t - next->from) / 60000; if (v > top) { top = v; loudest = t; } } const double o = opens.value_or(loudest); cue = o; double near = 1500; bool found = false;
        for (double d : next->downs) if (std::abs(d - o) < near) { near = std::abs(d - o); cue = d; found = true; } if (!found && next->first && std::abs(*next->first - 20 - o) < 1500) cue = *next->first - 20;
    } else if (next) { const Tempo b = *next->tempo; const double nb = b.period * 4, ahead = b.bar + std::ceil((next->from - b.bar - b.period * .2) / nb) * nb; for (int i = 0; i <= 8; i++) { const double t = ahead + i * nb; if (i && t - ahead >= 20000) continue; const double v = 2 * next->loudAt(t, nb) + next->loudAt(t, nb * 4) + .5 * news(next->phrases, t, nb) - i * .06; if (v > best) { best = v; cue = t; } } }
    return Mix{*at - enter, std::max(0.0, cue), length, 1, style, enter, beat};
}
}

void ak_make_plan(const AkModel* model, const AkEdge* out, const AkEdge* next, double duration, double nextDuration, double after, AkPlan* to) {
    const double until = std::max(std::min(out ? out->until : duration, duration - 180), duration - 60000), fade = overlap_of(duration, out, next); Mix m{std::max(0.0, until - fade), next ? next->from : 0, fade, 1, nullptr};
    if (model) {
        const bool clash = out && next && out->key && next->key && out->sure >= .5 && next->sure >= .5 && !out->key->near(*next->key); const double end = std::max(std::min(out ? out->strong : until, until - leaves(duration)), duration * .6), last = std::min(until, duration - 400);
        auto r = together(duration, nextDuration, out, next, *model, clash, after, end); for (double room : {16.0, 8.0}) if (!r) r = together(duration, nextDuration, out, next, *model, clash, after, last, room);
        if (!r) r = drop(duration, out, next, *model, after, std::min(end, until - std::min(28000.0, duration / 7)), 4); if (!r) r = drop(duration, out, next, *model, after, last, 2); if (r) m = *r;
    }
    if (!m.style && m.start < after) { m.start = std::min(after, std::max(0.0, until - 600)); m.overlap = std::max(300.0, until - m.start); }
    *to = {}; to->start = m.start; to->cue = m.cue; to->overlap = m.overlap; to->speed = m.speed; to->enter = m.enter; to->beat = m.beat; to->matched = m.style && m.style->name != "drop"; to->style = m.style ? int(m.style - &model->styles[0]) + 1 : 0;
    double match = 1; if (out && next && out->level > .005 && next->level > .005) match = std::clamp(out->level / next->level, .70, 1.35); to->match = match;
    for (int i = 0; i <= 128; i++) {
        const double t = i / 128.0; double a[4] = {std::cos(t * PI / 2), 1, 0, 0}, b[4] = {std::sin(t * PI / 2), 1, 0, 0};
        if (const Style* s = m.style) { a[0] = s->out(t); a[1] = s->outBass(t); a[2] = s->outSweep.empty() ? 0 : s->outSweep(t); a[3] = s->echo.empty() ? 0 : s->echo(t); b[0] = s->in(t); b[1] = s->inBass(t); b[2] = s->inSweep.empty() ? 0 : s->inSweep(t); }
        const double into = b[0] * (1 + (match - 1) * (1 - t)); double room = std::max(1.0, a[0] + into); if (m.style) room = std::pow(room, .8); a[0] /= room; b[0] = into / room; for (int k = 0; k < 4; k++) { to->knobs[0][k][i] = float(a[k]); to->knobs[1][k][i] = float(b[k]); }
    }
    to->knobs[0][0][128] = m.style && m.style->out(1) > .01 ? to->knobs[0][0][128] : 0;
}

static bool known(const AkTone& t) { return t.bpm > 0 && t.tonic >= 0 && t.sure >= .5; }
static Key key(const AkTone& t) { return Key{t.tonic, t.minor != 0}; }
static double apart(const AkTone& a, const AkTone& b) { if (a.bpm <= 0 || b.bpm <= 0) return 1; const double r = log_2(b.bpm / a.bpm); return std::abs(r - std::nearbyint(r)); }
int ak_together(const AkTone* a, const AkTone* b) { return apart(*a, *b) <= .11 && !(known(*a) && known(*b) && !key(*a).near(key(*b))); }

int ak_pick(const AkTone* now, const AkTone* songs, int count, const AkModel* model) {
    if (now->bpm <= 0) return -1; const bool sure = known(*now);
    auto best = [&](auto fits) { int r = -1; double least = 1e18; for (int i = 0; i < count; i++) { const AkTone& s = songs[i]; if (s.bpm <= 0 || !fits(s)) continue; const double ratio = log_2(s.bpm / now->bpm), faster = ratio - std::nearbyint(ratio); if (faster < -.006 || faster > .084) continue;
        double v = faster * 12 - (model ? model->judge(now->bpm, s.bpm, 210, 210, nullptr) : 0); if (now->heard && s.heard) { double same = 0, mood = 0; for (int k = 0; k < 48; k++) same += now->style[k] * s.style[k]; for (int k = 0; k < 3; k++) mood += std::abs(now->mood[k] - s.mood[k]); v += mood / 3 - same * .3; } if (v < least) { least = v; r = i; } } return r; };
    int r = best([&](const AkTone& s) { return sure && known(s) && key(s) == key(*now); }); if (r >= 0) return r; if (sure) r = best([&](const AkTone& s) { return known(s) && key(s).near(key(*now)); }); if (r >= 0) return r; r = best([&](const AkTone& s) { return !sure || !known(s); }); if (r >= 0) return r;
    double least = 1e18; for (int i = 0; i < count; i++) { const AkTone& s = songs[i]; if (s.bpm <= 0) continue; const double ratio = log_2(s.bpm / now->bpm), v = apart(*now, s) + (ratio - std::nearbyint(ratio) < 0 ? .02 : 0) - (sure && known(s) && key(s).near(key(*now)) ? .03 : 0); if (v < least) { least = v; r = i; } } return r;
}
