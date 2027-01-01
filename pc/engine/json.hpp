#pragma once
#include <cstdlib>
#include <map>
#include <stdexcept>
#include <string>
#include <vector>

// As much of JSON as the file of the model needs.
struct Json {
    enum { NONE, NUMBER, TEXT, LIST, MAP } kind = NONE;
    double number = 0; std::string text; std::vector<Json> list; std::map<std::string, Json> map;

    const Json& operator[](const char* k) const { static const Json none; auto it = map.find(k); return it == map.end() ? none : it->second; }
    std::vector<double> numbers() const { std::vector<double> r; r.reserve(list.size()); for (auto& x : list) r.push_back(x.number); return r; }
    std::vector<float> floats() const { std::vector<float> r; r.reserve(list.size()); for (auto& x : list) r.push_back(float(x.number)); return r; }
    static Json parse(const char* s) { Json r = value(s); return r; }
private:
    static void skip(const char*& s) { while (*s == ' ' || *s == '\n' || *s == '\r' || *s == '\t') s++; }
    static std::string word(const char*& s) {
        std::string r; s++;
        while (*s && *s != '"') { if (*s == '\\' && s[1]) { s++; r += *s == 'n' ? '\n' : *s == 't' ? '\t' : *s; } else r += *s; s++; }
        if (!*s) throw std::runtime_error("json: text without end");
        s++; return r;
    }
    static Json value(const char*& s) {
        Json r; skip(s);
        if (*s == '{' || *s == '[') {
            const bool map = *s == '{'; const char end = map ? '}' : ']'; r.kind = map ? MAP : LIST; s++; skip(s);
            if (*s == end) { s++; return r; }
            while (true) {
                skip(s);
                if (map) { if (*s != '"') throw std::runtime_error("json: no name"); std::string k = word(s); skip(s); if (*s++ != ':') throw std::runtime_error("json: no colon"); r.map[k] = value(s); }
                else r.list.push_back(value(s));
                skip(s);
                if (*s == ',') { s++; continue; }
                if (*s == end) { s++; return r; }
                throw std::runtime_error("json: list without end");
            }
        }
        if (*s == '"') { r.kind = TEXT; r.text = word(s); return r; }
        if (*s == 't' || *s == 'f' || *s == 'n') { r.kind = *s == 'n' ? NONE : NUMBER; r.number = *s == 't'; while (*s >= 'a' && *s <= 'z') s++; return r; }
        char* e = nullptr; r.kind = NUMBER; r.number = std::strtod(s, &e); if (e == s) throw std::runtime_error("json: not a number"); s = e; return r;
    }
};
