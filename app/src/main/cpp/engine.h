#pragma once

#include "catcursor/cat_controller.h"
#include "catcursor/wand.h"
#include "catcursor/yarn.h"
#include "catcursor/dress.h"
#include "catcursor/photo_coat.h"
#include "catcursor/play/play.h"
#include "sprite.h"
#include <memory>

namespace touchcat {

enum class Action { Move, Tap, BeginYarn, Release, Cancel, Track, ChaseTap, Loading, Loaded, Scroll, Pat, Meow, GrabOffset };
enum class Toy { FlexibleWand, StaticWand, Laser };
using FrameInfo = std::array<float, 17>;

// One instance per surface. Positions and physics use dp, independent of the
// backing bitmap resolution. No Android references or pixels survive a frame.
class Engine {
public:
    Engine(double width, double height);
    bool setPhoto(const uint8_t* data, size_t length) {
        if (data) return photo_.decode(data,length);
        photo_.clear();
        return true;
    }
    void configure(int coat, float sizePercent, int toy, bool funEnabled, int reactions = 15);
    void customize(const int* style, const float* proportions, const float* motion, size_t motionCount,
                   const int* play, size_t playCount, bool lowPower, bool indirect);
    void customizeGuest(int index, const int* style, const float* proportions, const uint8_t* photo, size_t length);
    void guest(int coat, int clip, float phase, float yaw, Sprite output, int index, int64_t arrival, int64_t nowMs,
               float x = 0, float y = 0, bool lowPower = false, bool indirect = false);
    void call() { if (!preview_) { ensureController(); controller_->meow(); } }
    bool mayDrawToy() const { return hasToy() || toyId_ >= 4; }
    void preview(int clip, double degrees, bool playing, double seek = -1.0);
    void input(Action action, double x, double y, double timeMs);
    FrameInfo frame(double nowMs, double dtSeconds, Sprite catImage, Sprite toyImage);
    bool hasToy() const { return mode_ != Mode::Hidden; }

private:
    enum class Mode { Hidden, Chasing, Holding, Rolling };
    void ensureController();
    void hideToy();
    void guide(double x, double y, double timeMs, bool indirect);
    void grip();
    void updateYarn(const cat::CatController::FrameOut& pose, double dt);
    static void resetCanvas(cat::Canvas2D& target, int pixels, double extent);
    void detectSound(const cat::CatController::FrameOut& frame);

    struct Playback {
        cat::ClipId id;
        double angle = 0, time = 0;
        bool playing = true, heard = false;
    };
    std::optional<Playback> preview_;
    int currentSound_ = 0, pendingSound_ = 0;

    const double width_, height_;
    cat::CatCoat coat_ = cat::CatCoat::Black;
    double scale_ = 0.78, side_ = 240, anchorY_ = 152;
    Toy toy_ = Toy::FlexibleWand;
    bool funEnabled_ = true;
    int reactions_ = 15;
    Mode mode_ = Mode::Hidden;
    std::optional<cat::CatController> controller_;
    cat::CatRig rig_;
    cat::PhotoCoat photo_;
    cat::CatRig::DrawOpts appearance_{};
    cat::Wardrobe wardrobe_;
    cat::Dress dress_;
    cat::MotionTuning tuning_{};
    cat::play::Playground play_;
    int toyId_ = 0;
    bool indirect_ = false;
    struct Offset { double x, y; };
    std::optional<Offset> grabOffset_;
    double lastTouch_ = -1e9;
    cat::Canvas2D canvas_;
    cat::Canvas2D toyCanvas_;
    cat::Canvas2D guestCanvas_;
    struct GuestLook {
        cat::CatRig::DrawOpts appearance;
        cat::PhotoCoat photo;
        cat::Wardrobe wardrobe;
        cat::Dress dress;
    };
    struct GuestPose {
        std::unique_ptr<GuestLook> look;
        int coat = -1, clip = -1;
        int64_t arrival = 0, start = 0;
        double duration = 0;
        cat::CatPose from, current;
    };
    std::array<GuestPose, 4> guestPoses_;
    cat::Wand wand_;
    cat::YarnBall yarn_;
    bool grabbed_ = false, yarnInFront_ = false, perched_ = false;
    double gripTime_ = 0, releasedMs_ = 0;
    double busyUntil_ = 0;
    double centerX_, centerY_;
};

} // namespace touchcat
