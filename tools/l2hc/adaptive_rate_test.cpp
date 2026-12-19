#include "adaptive_rate.h"
#include <cassert>

using Rate = hp::AdaptiveRate;

int main() {
    Rate rate;
    // 短暂抖动后重新计数，连续积压才降档。
    assert(rate.sample(10000, 12, 0) == Rate::Hold);
    assert(rate.sample(20000,  0, 0) == Rate::Hold);
    assert(rate.sample(30000, 12, 0) == Rate::Hold);
    assert(rate.sample(40000, 12, 0) == Rate::Hold);
    assert(rate.sample(50000, 12, 0) == Rate::Down);
    assert(rate.sample(60000, 20, 0) == Rate::Hold);
    assert(rate.sample(1050000, 20, 0) == Rate::Down);

    constexpr uint64_t second = 1000000;
    for (unsigned i = 1; i < 60; ++i)
        assert(rate.sample(1050000 + i * second, 0, 0) == Rate::Hold);
    assert(rate.sample(1050000 + 60 * second, 0, 0) == Rate::Up);
    // 暂停不能累计为稳定播放时间。
    assert(rate.sample(100 * second, 0, 0) == Rate::Hold);
    assert(rate.sample(100 * second + 10000, 0, 2) == Rate::Hold);
    assert(rate.sample(100 * second + 20000, 0, 3) == Rate::Down);
}
