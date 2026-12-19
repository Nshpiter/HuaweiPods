#pragma once

#include "stereo_field.h"
#include <atomic>

namespace hp {
inline StereoField field;
inline std::atomic<bool> requested{false};
inline std::atomic<bool> processing{false};

inline void reset() {
    field.reset();
    processing.store(false);
}

inline void render(uint8_t* pcm, unsigned frames, unsigned hz) {
    const bool enabled = requested.load();
    field.process(pcm, frames, hz, enabled);
    processing.store(enabled);
}
}  // namespace hp
