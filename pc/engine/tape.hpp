#pragma once
#include <atomic>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <memory>
#include <vector>

// The decoded sound of a song. It grows while it is heard: one thread writes, the speaker and the ears read, and nobody waits for anybody.
struct AkTape {
    static constexpr uint32_t BLOCK = 1 << 16;
    static constexpr uint32_t BLOCKS = 1 << 15; // 13 hours at 44100
    const uint32_t rate;
    const bool wide;
    std::atomic<int> users{1};
    std::atomic<int64_t> first{0}, end{0};
    std::atomic<bool> done{false};

    AkTape(uint32_t r, bool w) : rate(r ? r : 44100), wide(w), blocks(new std::atomic<uint8_t*>[BLOCKS]) { for (uint32_t i = 0; i < BLOCKS; i++) blocks[i] = nullptr; }
    ~AkTape() { for (uint32_t i = 0; i < BLOCKS; i++) delete[] blocks[i].load(); for (auto& g : gone) delete[] g.block; }

    void push(const float* s, uint32_t frames) {
        int64_t at = end.load(std::memory_order_relaxed);
        while (frames) {
            const uint32_t b = uint32_t(at / BLOCK), in = uint32_t(at % BLOCK);
            if (b >= BLOCKS) return;
            uint8_t* p = blocks[b].load(std::memory_order_relaxed);
            if (!p) { p = new uint8_t[size_t(BLOCK) * 2 * width()](); blocks[b].store(p, std::memory_order_release); }
            const uint32_t n = std::min(frames, BLOCK - in);
            if (wide) std::memcpy(reinterpret_cast<float*>(p) + in * 2, s, n * 8);
            else {
                int16_t* to = reinterpret_cast<int16_t*>(p) + in * 2;
                for (uint32_t i = 0; i < n * 2; i++) { const float v = s[i] * 32768.f; to[i] = int16_t(v >= 32767.f ? 32767 : v <= -32768.f ? -32768 : v < 0 ? v - .5f : v + .5f); }
            }
            s += n * 2; frames -= n; at += n;
            end.store(at, std::memory_order_release);
        }
    }

    // Copies [frames] from [at] on; what is not there is silence. Returns how many were there.
    uint32_t read(int64_t at, float* to, uint32_t frames) const {
        const int64_t low = first.load(std::memory_order_acquire), high = end.load(std::memory_order_acquire);
        uint32_t there = 0;
        while (frames) {
            const int64_t block = at >= 0 ? at / BLOCK : -1;
            const uint32_t in = at >= 0 ? uint32_t(at % BLOCK) : 0;
            uint32_t n = std::min<uint32_t>(frames, at >= 0 ? BLOCK - in : uint32_t(std::min<int64_t>(-at, frames)));
            if (at < low && at + n > low) n = uint32_t(low - at);
            else if (at < high && at + n > high) n = uint32_t(high - at);
            const uint8_t* p = block >= 0 && block < BLOCKS && at >= low && at < high ? blocks[block].load(std::memory_order_acquire) : nullptr;
            if (!p) std::memset(to, 0, n * 8);
            else {
                if (wide) std::memcpy(to, reinterpret_cast<const float*>(p) + in * 2, n * 8);
                else { const int16_t* s = reinterpret_cast<const int16_t*>(p) + in * 2; for (uint32_t i = 0; i < n * 2; i++) to[i] = s[i] / 32768.f; }
                there += n;
            }
            to += n * 2; at += n; frames -= n;
        }
        return there;
    }

    // Blocks are only thrown away seconds after they were let go: somebody may be reading them just now.
    void forget(int64_t before) {
        const auto now = std::chrono::steady_clock::now();
        while (!gone.empty() && now - gone.front().since > std::chrono::seconds(3)) { delete[] gone.front().block; gone.erase(gone.begin()); }
        const int64_t low = std::min(before, end.load()) / BLOCK * BLOCK;
        if (low <= first.load()) return;
        const int64_t from = first.exchange(low, std::memory_order_acq_rel);
        for (int64_t b = from / BLOCK; b < low / BLOCK; b++) if (uint8_t* p = blocks[b].exchange(nullptr)) gone.push_back({p, now});
    }

    void restart(int64_t at) {
        const auto now = std::chrono::steady_clock::now();
        done = false;
        // Empty for a moment, so that nobody reads what does not belong together.
        const int64_t from = first.load(), to = end.load();
        end = 0; first = at; end = at;
        for (int64_t b = from / BLOCK; b <= to / BLOCK && b < BLOCKS; b++) if (uint8_t* p = blocks[b].exchange(nullptr)) gone.push_back({p, now});
    }

private:
    struct Gone { uint8_t* block; std::chrono::steady_clock::time_point since; };
    size_t width() const { return wide ? 4 : 2; }
    std::unique_ptr<std::atomic<uint8_t*>[]> blocks;
    std::vector<Gone> gone;
};
