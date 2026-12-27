#pragma once

#include "catcursor/cat_controller.h"
#include "catcursor/wand.h"
#include "catcursor/yarn.h"
#include "sprite.h"

namespace touchcat {

enum class Action { Move, Tap, BeginYarn, Release, Cancel, Track, ChaseTap, Loading, Loaded, Scroll };
enum class Toy { FlexibleWand, StaticWand, Laser };
using FrameInfo = std::array<float, 12>;

// One instance per surface. Positions and physics use dp, independent of the
// backing bitmap resolution. No Android references or pixels survive a frame.
class Engine {
public:
    Engine(double width, double height);
    void configure(int coat, int size, int toy, bool funEnabled);
    void input(Action action, double x, double y, double timeMs);
    FrameInfo frame(double nowMs, double dtSeconds, Sprite catImage, Sprite toyImage);
    bool hasToy() const { return mode_ != Mode::Hidden; }

private:
    enum class Mode { Hidden, Chasing, Holding, Rolling };
    void ensureController();
    void hideToy();
    void grip();
    void updateYarn(const cat::CatController::FrameOut& pose, double dt);
    void resetCanvas(int side);

    const double width_, height_;
    cat::CatCoat coat_ = cat::CatCoat::Black;
    int size_ = 1;
    Toy toy_ = Toy::FlexibleWand;
    bool funEnabled_ = true;
    Mode mode_ = Mode::Hidden;
    std::optional<cat::CatController> controller_;
    cat::CatRig rig_;
    cat::Canvas2D canvas_;
    cat::Wand wand_;
    cat::YarnBall yarn_;
    bool grabbed_ = false, yarnInFront_ = false, perched_ = false;
    double gripTime_ = 0, releasedMs_ = 0;
    double busyUntil_ = 0;
    double centerX_, centerY_;
};

} // namespace touchcat
