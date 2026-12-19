#include "stereo_field.h"
#include <cassert>
#include <cstdio>
#include <random>
#include <vector>

static int sample(const uint8_t* p) {
    return p[0] + 256 * p[1] + 65536 * static_cast<int8_t>(p[2]);
}

int main() {
    std::mt19937 random(17);
    for (unsigned hz : {44100, 48000, 88200, 96000}) {
        StereoField field;
        unsigned frames = hz / 5;
        std::vector<uint8_t> stereo(frames * 6);
        for (auto& v : stereo) v = random();
        auto data = stereo;
        field.process(data.data(), frames, hz, false);
        assert(data == stereo);
        field.process(data.data(), frames, hz, true);
        assert(data != stereo);
        for (unsigned i = 0; i < data.size(); i += 6) {
            assert(sample(&data[i]) + sample(&data[i+3]) ==
                   sample(&stereo[i]) + sample(&stereo[i+3]));
        }
        data = stereo;
        field.process(data.data(), frames, hz, false);
        assert(std::equal(data.begin() + (hz / 50) * 6, data.end(), stereo.begin() + (hz / 50) * 6));
        for (unsigned i = 0; i < stereo.size(); i += 6)
            std::copy_n(&stereo[i], 3, &stereo[i+3]);
        data = stereo;
        field.process(data.data(), frames, hz, true);
        assert(data == stereo);
        // Full-scale opposite channels must not wrap at the 24-bit limits.
        uint8_t peaks[] = {255, 255, 127, 0, 0, 128, 0, 0, 128, 255, 255, 127};
        field.process(peaks, 2, hz, true);
        assert(sample(peaks) > 0 && sample(peaks+3) < 0);
        assert(sample(peaks+6) < 0 && sample(peaks+9) > 0);
        field.reset();
        std::fill(data.begin(), data.end(), 0);
        field.process(data.data(), frames, hz, true);
        assert(std::all_of(data.begin(), data.end(), [](uint8_t v) { return !v; }));
        std::printf("%u Hz OK\n", hz);
    }
}
