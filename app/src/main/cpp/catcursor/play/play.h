// SPDX-License-Identifier: MIT
#pragma once
#include <cstddef>

namespace cat {
class CatController;
class Canvas2D;
namespace play {

class Playground {
public:
    void configure(int toy, const int* options, size_t count);
    void touch(double x, double y, double now, bool tap);
    void release(double now, double force);
    void cancel();
    bool update(CatController&, double now, double dt, double width, double height, double scale, bool idle);
    void draw(Canvas2D&, double cx, double cy, double scale, double now) const;
    bool moving() const { return moving_; }
    double x() const { return x_; }
    double y() const { return y_; }
private:
    enum Toy { Mouse = 4, Feather, Fish, Ball, Butterfly, Bubble, Disc, Box };
    int toy_ = 0;
    double energy_ = 1., x_ = 0, y_ = 0, vx_ = 0, vy_ = 0, turn_ = 0;
    double last_ = -1., released_ = -1., next_ = -1., chase_ = -1., playUntil_ = -1.;
    bool automatic_ = true, shown_ = false, held_ = false, moving_ = false, driven_ = false;
};
} // namespace play
} // namespace cat
