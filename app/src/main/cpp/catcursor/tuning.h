// SPDX-License-Identifier: MIT
#pragma once
#include <algorithm>
#include <cmath>
#include <cstddef>

namespace cat {
struct MotionTuning {
    static constexpr size_t ENCODED_SIZE = 6;
    static constexpr double MIN = 0.5, MAX = 1.5;
    double sensitivity = 1.0;
    double amplitude = 1.0;
    double speed = 1.0;
    double toyForce = 1.0;
    double followStiffness = 1.0;
    double followDamping = 1.0;
    static MotionTuning decode(const float* values, size_t count);
};

inline MotionTuning sanitize(const MotionTuning& in) {
    const auto clampValue = [](double value, double lo, double hi) {
        return std::isfinite(value) ? std::clamp(value, lo, hi) : 1.0;
    };
    return {clampValue(in.sensitivity, .4, 2.5), clampValue(in.amplitude, .5, 1.5),
            clampValue(in.speed, .5, 1.5), clampValue(in.toyForce, .5, 1.5),
            clampValue(in.followStiffness, .5, 1.5), clampValue(in.followDamping, .5, 1.5)};
}

inline MotionTuning MotionTuning::decode(const float* values, size_t count) {
    MotionTuning out;
    if (!values || count == 0) return sanitize(out);
    if (count > 0 && std::isfinite(values[0])) out.sensitivity = values[0];
    if (count > 1 && std::isfinite(values[1])) out.amplitude = values[1];
    if (count > 2 && std::isfinite(values[2])) out.speed = values[2];
    if (count > 3 && std::isfinite(values[3])) out.toyForce = values[3];
    if (count > 4 && std::isfinite(values[4])) out.followStiffness = values[4];
    if (count > 5 && std::isfinite(values[5])) out.followDamping = values[5];
    return sanitize(out);
}
} // namespace cat
