#pragma once

#include <algorithm>
#include <array>
#include <cstdint>
#include <cmath>

// L2HC reads interleaved, packed 24-bit little-endian stereo PCM.
class StereoField {
public:
    void reset() {
        history.fill(0);
        cursor = 0;
        mix = low = 0;
    }

    void process(uint8_t* pcm, unsigned frames, unsigned hz, bool enabled) {
        if (!pcm || (!enabled && mix == 0) ||
            (hz != 44100 && hz != 48000 && hz != 88200 && hz != 96000)) return;
        const auto samples = [hz](unsigned us) { return (hz * us + 500000) / 1000000; };
        const unsigned ear = samples(270);
        const unsigned wall = samples(6400);
        const unsigned rear = samples(10900);
        const float alpha = 1.f - std::exp(-2.f * 3.14159265f * 1250.f / hz);
        const float step = 1.f / samples(16000);
        for (unsigned i = 0; i < frames; ++i, pcm += 6) {
            mix = std::clamp(mix + (enabled ? step : -step), 0.f, 1.f);
            if (mix == 0) {
                reset();
                return;
            }
            const int left = read24(pcm), right = read24(pcm + 3);
            const float side = (left - right) * 0.5f;
            history[cursor] = side;
            // Filtered opposite-ear arrival and two early reflections, applied to
            // the difference only. The centre signal and mono fold-down stay intact.
            low += alpha * (delay(ear) - low);
            const float delta = 0.09f * side - 0.27f * low +
                                0.16f * delay(wall) - 0.095f * delay(rear);
            const int change = std::clamp(static_cast<int>(std::round(mix * delta)),
                std::max(-8388608 - left, right - 8388607),
                std::min(8388607 - left, right + 8388608));
            write24(pcm, left + change);
            write24(pcm + 3, right - change);
            cursor = (cursor + 1) % history.size();
        }
    }

private:
    static int read24(const uint8_t* p) {
        return (p[0] | (p[1] << 8) | ((p[2] ^ 0x80) << 16)) - 8388608;
    }

    static void write24(uint8_t* p, int sample) {
        const uint32_t bits = static_cast<uint32_t>(sample);
        p[0] = bits;
        p[1] = bits >> 8;
        p[2] = bits >> 16;
    }

    float delay(unsigned n) const { return history[(cursor + history.size() - n) % history.size()]; }
    std::array<float, 2048> history{};
    unsigned cursor = 0;
    float low = 0, mix = 0;
};
