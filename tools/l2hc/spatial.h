#pragma once

#include "stereo_field.h"
#include "hvs_bridge.h"
#include <atomic>

namespace hp {
inline StereoField field;
inline std::atomic<bool> requested{false};
inline std::atomic<bool> processing{false};
inline HvsBridge bridge;
inline std::atomic<bool> resetBridge{false};
inline std::atomic<bool> hvsProcessing{false};

inline void reset() {
    field.reset();
    resetBridge.store(true);
    if (l2hc::hvs::enabled()) l2hc::hvs::end_stream();
    hvsProcessing.store(false);
    processing.store(false);
}

inline void render(uint8_t* pcm, unsigned frames, unsigned hz) {
    if (l2hc::hvs::enabled()) {
        if (resetBridge.exchange(false)) {
            bridge = {};
            field.reset();
        }
        processing.store(false);
        hvsProcessing.store(bridge.render(pcm, frames, hz));
        return;
    }
    hvsProcessing.store(false);
    const bool enabled = requested.load();
    field.process(pcm, frames, hz, enabled);
    processing.store(enabled);
}
}  // namespace hp
