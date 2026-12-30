#pragma once

#include "stereo_field.h"
#include "hvs_stage.h"

namespace hp {
// 63-tap Blackman half-band filter, symmetric with alternate zero taps.
// Keep history across the encoder's 960-frame blocks; no allocation on the audio thread.
class HalfBand {
    float history[64]{};
    unsigned cursor = 0;
public:
    void push(float sample) {
        cursor = (cursor - 1) & 63;
        history[cursor] = sample;
    }
    float output() const {
        static constexpr float taps[] = {
            0.0000000000f, 0.0000411790f, -0.0001843659f, 0.0004762265f,
            -0.0009890399f, 0.0018232579f, -0.0031101714f, 0.0050172245f,
            -0.0077611477f, 0.0116398359f, -0.0171085572f, 0.0249696995f,
            -0.0369009484f, 0.0572634066f, -0.1021490205f, 0.3169724212f,
        };
        float sum = history[(cursor + 31) & 63] * 0.5f;
        for (unsigned i = 0; i < 16; ++i)
            sum += taps[i] * (history[(cursor + 2*i) & 63] + history[(cursor + 62 - 2*i) & 63]);
        return sum;
    }
};

struct HvsBridge {
    HalfBand down[2], up[2];
    uint8_t input[480 * 6], output[480 * 6];

    static int packed(float value) {
        return static_cast<int>(std::round(std::clamp(value, -8388608.f, 8388607.f)));
    }

    bool render(uint8_t* pcm, unsigned frames, unsigned hz) {
        if (!pcm || frames != 960 || hz != 96000) return false;
        for (unsigned i = 0; i < frames / 2; ++i) {
            for (unsigned ch = 0; ch < 2; ++ch) {
                auto* pair = pcm + 12*i + 3*ch;
                down[ch].push(StereoField::read24(pair));
                down[ch].push(StereoField::read24(pair + 6));
                StereoField::write24(input + 6*i + 3*ch, packed(down[ch].output()));
            }
        }
        if (!l2hc::hvs::process_24bit(input, output, frames / 2, 48000)) return false;
        for (unsigned i = 0; i < frames; ++i) {
            for (unsigned ch = 0; ch < 2; ++ch) {
                up[ch].push(i % 2 ? 0 : StereoField::read24(output + 6*(i/2) + 3*ch));
                StereoField::write24(pcm + 6*i + 3*ch, packed(2 * up[ch].output()));
            }
        }
        return true;
    }
};
}  // namespace hp
