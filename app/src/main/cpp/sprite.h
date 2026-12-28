#pragma once

#include "catcursor/canvas2d.h"

namespace touchcat {

// A borrowed, premultiplied RGBA_8888 square. Only valid while pixels are locked.
struct Sprite {
    uint8_t* data;
    int side;
    size_t strideBytes;
};

struct Bounds {
    int left, top, right, bottom;
};

// The original renderer packs 0xAARRGGBB. Android expects R,G,B,A in memory.
// Fully transparent rows can be cleared without reading the scratch buffer.
template<bool measure>
Bounds copySprite(const cat::Canvas2D& from, Sprite to) {
    Bounds box{to.side, to.side, 0, 0};
    const int begin = from.firstDirtyColumn(), end = from.lastDirtyColumn() + 1;
    for (int y = 0; y < to.side; ++y) {
        auto* dst = to.data + y * to.strideBytes;
        if (y < from.firstDirtyRow() || y > from.lastDirtyRow() || begin >= end) {
            std::memset(dst, 0, to.side * 4);
            continue;
        }
        const auto* src = from.pixels() + y * to.side;
        std::memset(dst, 0, begin * 4);
        std::memset(dst + end * 4, 0, (to.side - end) * 4);
        dst += begin * 4;
        // A separate boundary search keeps this conversion loop vectorizable.
        for (int x = begin; x < end; ++x, dst += 4) {
            const uint32_t argb = src[x];
            dst[0] = static_cast<uint8_t>(argb >> 16);
            dst[1] = static_cast<uint8_t>(argb >> 8);
            dst[2] = static_cast<uint8_t>(argb);
            dst[3] = static_cast<uint8_t>(argb >> 24);
        }
        if constexpr (measure) {
            int left = begin, right = end - 1;
            while (left <= right && src[left] < (115u << 24)) ++left;
            if (left <= right) {
                while (right > left && src[right] < (115u << 24)) --right;
                box.left = std::min(box.left, left);
                box.top = std::min(box.top, y);
                box.right = std::max(box.right, right + 1);
                box.bottom = y + 1;
            }
        }
    }
    return box.right ? box : Bounds{};
}

} // namespace touchcat
