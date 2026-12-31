#pragma once
#include <memory>
#include <optional>
#include "akehook.h"
#include "dsp.hpp"
#include "json.hpp"

inline double log_2(double x) { return std::log2(x); }
inline int floor_mod(int a, int b) { return ((a % b) + b) % b; }

struct Tempo { double period = 0, bar = 0, strength = 9; double bpm() const { return 60000 / period; } };
struct Key { int tonic = 0; bool minor = false; bool operator==(const Key& o) const { return tonic == o.tonic && minor == o.minor; }
    int number() const { return ((minor ? tonic + 3 : tonic) * 7 + 7) % 12 + 1; }
    bool near(const Key& o) const { int a = std::abs(number() - o.number()); a = std::min(a, 12 - a); return a == 0 || (a == 1 && minor == o.minor); } };
struct Beats { double first, period; std::vector<std::array<double, 11>> looks; };
struct Phrases { double first, sure; std::vector<double> news; double onBeat = 1; };
struct Curve { std::vector<std::pair<double, double>> at; double operator()(double t) const; bool empty() const { return at.empty(); } };
struct Style { std::string name; Curve out, outBass, outSweep, echo, in, inBass, inSweep; double swap = 0; };

struct Net { size_t size = 0; std::vector<float> w1, b1, w2; double b2 = 0; double operator()(const double* x, size_t n) const; };
struct Conv { int outs, ins, tall, wide; std::vector<float> w, b; };

struct AkModel {
    struct Layer { std::vector<std::vector<double>> w; std::vector<double> b; };
    std::vector<Layer> layers; std::vector<double> lengths; std::vector<Style> styles;
    std::vector<Conv> convs; std::vector<float> fold, foldBias, ask, askBias;
    Net bars, news; double scale = 1; std::vector<float> mean, spread;
    explicit AkModel(const Json& j);
    double judge(double a, double b, double length, double next, double* beats) const; // how much they look like neighbours in a set
    std::array<double, 24> keys(const std::vector<std::vector<float>>& sheet) const;
    std::array<double, 8> first(const Beats& beats, const Beats& between) const;
    std::vector<double> fresh(const Beats& beats, int from) const;
    const Style* style(const char* name) const { for (auto& s : styles) if (s.name == name) return &s; return nullptr; }
};

constexpr int WIDE = 22050, LOUD = 250; constexpr double VOICE_MS = 160, FRAME_MS = 20;

// What the network says of a piece of music.
struct Sounds { std::vector<float> beat, down, voice; std::array<float, 48> style{}; std::array<float, 3> mood{}; };

struct AkEdge {
    std::optional<Tempo> tempo; double from = 0, until = 0, strong = 0, begins = 0, level = 0, rms = 0, edgeRms = 0, sure = 0; std::optional<double> first; std::optional<Key> key; std::optional<Phrases> phrases;
    std::vector<float> loud, voice; std::vector<double> downs; std::optional<int> beatMs;
    double sings(double time, double span) const;
    double loudAt(double time, double span) const;
};
