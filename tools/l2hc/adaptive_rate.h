#pragma once

#include <cstdint>

namespace hp {

// 蓝牙栈队列可能在溢出后清空旧包并返回入队成功。提前观察积压，
// 连续三次偏高或一次接近队列上限才降档，短时抖动不切换。
class AdaptiveRate {
public:
    enum Step { Hold, Down, Up };

    Step sample(uint64_t now, unsigned queued, uint32_t failures) {
        if (!lastSample || now - lastSample > second) {
            window = cleanSince = now;
            previousFailures = failures;
            highSamples = 0;
        }
        lastSample = now;
        if (queued > 4 || failures != previousFailures) cleanSince = now;
        if (queued >= 12) {
            if (highSamples < 3) ++highSamples;
        } else {
            highSamples = 0;
        }
        const bool failed = failures - previousFailures >= 3;
        if (failed || now - window >= second) {
            window = now;
            previousFailures = failures;
        }
        if (queued >= 20 || highSamples >= 3 || failed) {
            if (now < nextChange) return Hold;
            highSamples = 0;
            nextChange = now + second;
            recoverAfter = now + 60 * second;
            return Down;
        }
        if (now >= recoverAfter && now - cleanSince >= 30 * second) {
            cleanSince = now;
            return Up;
        }
        return Hold;
    }

private:
    static constexpr uint64_t second = 1000000;
    uint64_t window = 0, lastSample = 0, cleanSince = 0;
    uint64_t nextChange = 0, recoverAfter = 0;
    uint32_t previousFailures = 0;
    unsigned highSamples = 0;
};

}  // namespace hp
