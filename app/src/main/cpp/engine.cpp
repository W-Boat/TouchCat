// Sprite anchors and yarn interaction adapted from CatCursor Native main.cpp
// Copyright (c) 2026 Nemo (CatCursor Native rewrite & customizations)
// Copyright (c) 2026 CatCursor contributors (upstream SpaceX-Vision/CatCursor)
// SPDX-License-Identifier: MIT
#include "engine.h"
#include <stdexcept>
#include <string_view>

namespace touchcat {
namespace {

// Keep a stable margin so tail motion and the appearance of a speech bubble
// do not move the cat's body when it reaches the edge of the display.
double inset(double value, double extent, double margin) {
    if (extent <= 2 * margin) return extent / 2;
    return std::clamp(value, margin, extent - margin);
}

void decodeLook(const int* style, const float* proportions, cat::CatRig::DrawOpts& appearance, cat::Dress& dress) {
    for (size_t i = 0; i < 8; ++i) {
        dress.gear[i] = style[i];
        dress.colors[i] = style[i + 8] & 0xffffff;
    }
    dress.hero = std::clamp(style[16], 0, 12);
    dress.strength = std::clamp(style[17], 0, 100) / 100.;
    dress.cooldownMs = std::clamp(style[18], 350, 5000);
    dress.reduceFlash = style[19] != 0;
    dress.heroColor = style[20] & 0xffffff;
    appearance.eyeColor = style[21] & 0xffffff;
    appearance.furColor = style[22] & 0xffffff;
    appearance.accentColor = style[23] & 0xffffff;
    appearance.pattern = std::clamp(style[24], 0, 3);
    auto ratio = [](float f) { return std::isfinite(f) ? std::clamp(f, .6f, 1.6f) : 1.f; };
    appearance.eyeScale = ratio(proportions[0]);
    appearance.earScale = ratio(proportions[1]);
    appearance.tailScale = ratio(proportions[2]);
    appearance.headScale = ratio(proportions[3]);
    dress.trail = ratio(proportions[4]);
}

} // namespace

Engine::Engine(double width, double height)
    : width_(width), height_(height), centerX_(width / 2), centerY_(height / 2) {}

void Engine::ensureController() {
    if (controller_) return;
    // CatController takes the initial pointer, one reach in front of the feet.
    const double reach = (cat::CatClips::REACH_Z + 1.8) * scale_;
    const double x = centerX_ + reach * std::sin(cat::CatController::HA);
    const double y = centerY_ + anchorY_ - side_ / 2 +
                     reach * std::cos(cat::CatController::HA) * cat::CatController::DV;
    controller_.emplace(x, y, scale_);
    controller_->setBounds(width_, height_);
    controller_->setFunAnimations(funEnabled_, reactions_);
    controller_->setMotionTuning(tuning_);
}

void Engine::configure(int coat, float sizePercent, int toy, bool funEnabled, int reactions) {
    const auto nextCoat = static_cast<cat::CatCoat>(std::clamp(coat, 0, 17));
    if (nextCoat != coat_) wardrobe_ = {};
    if (coat_ != nextCoat && preview_) {
        preview_->heard = false;
        if (preview_->playing) preview_->time = 0;
    }
    coat_ = nextCoat;
    const double ratio = std::isfinite(sizePercent) ? std::clamp(sizePercent, 50.f, 180.f) / 100.0 : 1;
    if (scale_ != .78 * ratio) {
        play_.cancel();
        scale_ = .78 * ratio;
        // Leave enough space for a wand even at the smallest setting. The sprite's
        // physical extent is independent of the reusable raster buffer's resolution.
        side_ = std::max(160.0, 240.0 * ratio);
        anchorY_ = side_ * .5 + 32.0 * ratio;
        hideToy();
        if (controller_) controller_->setScale(scale_);
    }
    if (toyId_ != toy) {
        if (toyId_ > 2 || toy > 2) hideToy();
        toyId_ = std::clamp(toy, 0, 11);
        play_.configure(toyId_, nullptr, 0);
    }
    const auto next = static_cast<Toy>(std::clamp(toy, 0, 2));
    if (next != toy_) wand_ = {};
    toy_ = next;
    funEnabled_ = funEnabled;
    reactions_ = reactions;
    if (controller_) controller_->setFunAnimations(funEnabled, reactions);
}

void Engine::customize(const int* style, const float* proportions, const float* motion, size_t motionCount,
                       const int* play, size_t playCount, bool lowPower, bool indirect) {
    tuning_ = cat::MotionTuning::decode(motion, motionCount);
    if (controller_) controller_->setMotionTuning(tuning_);
    play_.configure(toyId_, play, playCount);
    if (indirect_ != indirect) { play_.cancel(); hideToy(); }
    indirect_ = indirect;
    if (dress_.hero != style[16]) wardrobe_ = {};
    decodeLook(style, proportions, appearance_, dress_);
    dress_.reduceFlash |= indirect;
    dress_.lowPower = lowPower;
}

void Engine::customizeGuest(int index, const int* style, const float* proportions, const uint8_t* photo, size_t length) {
    if (index < 0 || index >= static_cast<int>(guestPoses_.size())) throw std::invalid_argument("Invalid visitor index");
    auto& slot = guestPoses_[index];
    if (!style) { slot.look.reset(); return; }
    auto next = std::make_unique<GuestLook>();
    if (!proportions || (photo && !next->photo.decode(photo, length))) throw std::invalid_argument("Invalid visitor look");
    decodeLook(style, proportions, next->appearance, next->dress);
    if (photo) next->appearance.photo = &next->photo;
    slot.look = std::move(next);
}

// All guests on a surface share one scratch canvas and rig. No per-guest controller is needed.
void Engine::guest(int coat, int clip, float phase, float yaw, Sprite output, int index, int64_t arrival, int64_t nowMs,
                   float x, float y, bool lowPower, bool indirect) {
    if (index < 0 || index >= static_cast<int>(guestPoses_.size()) || clip < 0 ||
        clip >= static_cast<int>(cat::ClipId::Count) || !std::isfinite(phase) || !std::isfinite(yaw) ||
        !std::isfinite(x) || !std::isfinite(y))
        throw std::invalid_argument("Invalid visitor pose");
    if (guestCanvas_.width() != output.side) guestCanvas_.resize(output.side, output.side);
    guestCanvas_.resetState();
    guestCanvas_.clear();
    guestCanvas_.scale(output.side / 160., output.side / 160.);
    const auto id = static_cast<cat::ClipId>(clip);
    auto pose = cat::CatClips::instance().eval(id, std::clamp(phase, 0.f, 1.f), yaw);
    // Blend the rig in local space. An interrupted transition starts at the last
    // rendered pose. Slot reuse, even by the same coat, starts a fresh visit.
    auto& guest = guestPoses_[index];
    const bool changedClip = guest.clip != clip;
    if (guest.clip < 0 || guest.arrival != arrival || guest.coat != coat) {
        if (guest.look) guest.look->wardrobe = {};
        guest.arrival = arrival;
        guest.coat = coat;
        guest.duration = 0;
    } else if (guest.clip != clip) {
        guest.from = guest.current;
        guest.start = nowMs;
        guest.duration = id == cat::ClipId::Sleep ? 320 : id == cat::ClipId::Sit ? 200 : 130;
    }
    guest.clip = clip;
    if (guest.duration > 0) {
        const double t = std::clamp((nowMs - guest.start) / guest.duration, 0., 1.);
        if (t < 1) pose = cat::CatPose::lerp(guest.from, pose, t * t * (3 - 2 * t));
        else guest.duration = 0;
    }
    guest.current = pose;
    pose.root.yaw += yaw;
    auto opts = guest.look ? guest.look->appearance : cat::CatRig::DrawOpts{};
    opts.x = 80;
    opts.y = 101;
    opts.scale = .84;
    opts.coat = static_cast<cat::CatCoat>(std::clamp(coat, 0, 17));
    if (guest.look) {
        auto outfit = guest.look->dress;
        outfit.worldX = x;
        outfit.worldY = y;
        outfit.heading = pose.root.yaw;
        outfit.lowPower = lowPower;
        outfit.reduceFlash |= indirect;
        outfit.walking = !indirect && id == cat::ClipId::Walk;
        outfit.resting = id == cat::ClipId::Idle || id == cat::ClipId::Sit;
        const bool burst = !indirect && changedClip && (id == cat::ClipId::PawBoth || id == cat::ClipId::Meow);
        guest.look->wardrobe.draw(guestCanvas_, rig_, pose, opts, outfit, nowMs, clip, burst, !indirect && id == cat::ClipId::Run);
    } else rig_.draw(guestCanvas_, pose, opts);
    copySprite<false>(guestCanvas_, output);
}

void Engine::preview(int clip, double degrees, bool playing, double seek) {
    if (clip < 0 || clip >= static_cast<int>(cat::ClipId::Count)) {
        preview_.reset();
        return;
    }
    const auto id = static_cast<cat::ClipId>(clip);
    hideToy();
    play_.cancel();
    currentSound_ = pendingSound_ = 0;
    if (!preview_ || preview_->id != id) preview_ = Playback{id};
    auto& p = *preview_;
    p.angle = std::isfinite(degrees) ? std::remainder(degrees, 360.0) * cat::DEG : 0;
    if (seek >= 0 && seek <= 1) p.time = seek * cat::CatClips::instance().meta(id).duration;
    if (!p.playing && playing) p.heard = false;
    p.playing = playing;
}

// Sound follows the actual paw contact or voice pose, including a tap queued
// behind a long chase. Detect edges on the short physics ticks, not just vsync.
void Engine::detectSound(const cat::CatController::FrameOut& f) {
    const auto& fx = f.pose.fx;
    const std::string_view state(f.state);
    const int cue = fx.meow > .1 ? 4 : std::max(fx.impactL, fx.impactR) > .12 ? 1 :
        state == "roll" ? 2 : state == "purr360" || state == "sleep" ? 5 :
        state == "spinFall" && fx.stars > .15 ? 7 : 0;
    if (cue && cue != currentSound_) pendingSound_ = cue;
    currentSound_ = cue;
}

void Engine::hideToy() {
    if (controller_) controller_->releaseGuide();
    grabOffset_.reset();
    if (mode_ == Mode::Holding) controller_->drop();
    mode_ = Mode::Hidden;
    wand_ = {};
}

void Engine::guide(double x, double y, double timeMs, bool indirect) {
    const double feet = anchorY_ - side_ * .5;
    const auto offset = grabOffset_.value_or(Offset{0., -feet});
    controller_->dragTo(inset(x, width_, 6), inset(y, height_, 6), timeMs);
    controller_->guideBody(inset(x + offset.x, width_, 48 * scale_),
                           inset(y + offset.y, height_, 56 * scale_) + feet,
                           grabOffset_.has_value(), indirect);
}

void Engine::grip() {
    grabbed_ = controller_->grab(yarn_.r * 1.45 / scale_, yarn_.r * cat::YarnBall::CE);
}

void Engine::input(Action action, double x, double y, double timeMs) {
    if (preview_) return;
    if (!std::isfinite(timeMs) || !std::isfinite(x) || !std::isfinite(y)) return;
    if (action == Action::GrabOffset) {
        if (!indirect_ && toyId_ <= 2 && mode_ != Mode::Holding) {
            hideToy();
            grabOffset_ = Offset{std::clamp(x, -side_, side_), std::clamp(y, -side_, side_)};
        }
        return;
    }
    if (action != Action::Loading && action != Action::Loaded) lastTouch_ = timeMs;
    if (toyId_ >= 4 && !indirect_) {
        const bool yarnHeld = mode_ == Mode::Holding || action == Action::BeginYarn;
        if (yarnHeld || action == Action::Cancel) play_.cancel();
        else if (action == Action::Move || action == Action::Tap || action == Action::ChaseTap)
            play_.touch(x, y, timeMs, action != Action::Move);
        else if (action == Action::Release) play_.release(timeMs, tuning_.toyForce);
    }
    if (action == Action::Loading || action == Action::Loaded) {
        busyUntil_ = action == Action::Loading ? timeMs + 2400.0 : 0;
        return;
    }
    busyUntil_ = 0;
    if (action == Action::Cancel) {
        hideToy();
        return;
    }
    if (action == Action::Release) {
        if (mode_ == Mode::Holding) {
            controller_->drop();
            mode_ = Mode::Rolling;
            releasedMs_ = timeMs;
            yarn_.releaseVelocity(tuning_.toyForce);
            // A stationary selection has no flick velocity. Let the cat nudge the
            // ball towards open space instead of fading it under the paws.
            if (yarn_.vx == 0 && yarn_.vz == 0) {
                yarn_.vx = (yarn_.x < width_ * .5 ? 145.0 : -145.0) * tuning_.toyForce;
                yarn_.vz = 70.0 * tuning_.toyForce;
            }
        } else if (mode_ == Mode::Chasing) {
            if (grabOffset_) guide(x, y, timeMs, false);
            hideToy();
        }
        return;
    }
    if (!std::isfinite(x) || !std::isfinite(y)) return;
    ensureController();
    if (action == Action::Pat || action == Action::Meow) {
        if (mode_ == Mode::Hidden) {
            if (action == Action::Pat) controller_->trigger(cat::ClipId::PawBoth);
            else if (funEnabled_) controller_->meow();
        }
        return;
    }
    if (action == Action::Scroll) {
        if (funEnabled_ && mode_ != Mode::Holding) controller_->scroll(x, y, timeMs);
        return;
    }
    if (action == Action::Track) {
        if (hasToy()) hideToy();
        if (indirect_) guide(x, y, timeMs, true);
        else controller_->pointerMove(inset(x, width_, 6), inset(y, height_, 6), timeMs);
        return;
    }
    if (action == Action::Tap || action == Action::ChaseTap) {
        hideToy();
        if (action == Action::ChaseTap) controller_->approach(x, y, timeMs);
        const double dx = x - centerX_;
        const auto side = std::abs(dx) < 5.0 ? cat::PawSide::Both :
                          dx < 0.0 ? cat::PawSide::Right : cat::PawSide::Left;
        controller_->press(side, x, y, timeMs);
        return;
    }
    if (action == Action::BeginYarn) {
        hideToy();
        // The original ball bounds require room for its diameter and padding.
        yarn_.beginAt(inset(x, width_, 18), inset(y, height_, 18), std::max(72.0, width_),
                      std::max(72.0, height_), std::max(0.92, scale_));
        pendingSound_ = 3;
        mode_ = Mode::Holding;
        gripTime_ = 0;
        yarnInFront_ = false;
        grip();
    } else if (mode_ != Mode::Holding) {
        mode_ = Mode::Chasing;
        if (toyId_ <= 2) {
            guide(x, y, timeMs, false);
            return;
        }
    }
    const double margin = mode_ == Mode::Holding ? yarn_.r + 3.4 : 6.0;
    controller_->dragTo(inset(x, width_, margin), inset(y, height_, margin), timeMs);
}

void Engine::updateYarn(const cat::CatController::FrameOut& pose, double dt) {
    constexpr double se = cat::YarnBall::SE, ce = cat::YarnBall::CE;
    if (mode_ == Mode::Holding) {
        if (!grabbed_) grip(); // The cat may still be finishing a spin.
        gripTime_ += dt;
        const double g = pose.grip.valid ? pose.grip.g : 0.0;
        const double angle = pose.pose.root.yaw;
        const double hx = pose.hotX, hy = pose.hotY + yarn_.r * ce;
        const double gx = pose.grip.x + centerX_ - pose.x;
        const double gy = pose.grip.y + centerY_ + anchorY_ - side_ / 2 - pose.y;
        const double tx = hx + g * (gx + std::sin(angle) * yarn_.r * 0.85 - hx);
        const double ty = hy + g * (gy + std::cos(angle) * yarn_.r * 0.85 * se - hy);
        const double blend = std::max(1.0 - std::exp(-dt / 0.035), std::min(1.0, gripTime_ / 0.3));
        yarn_.carry(yarn_.x + (tx - yarn_.x) * blend,
                    yarn_.z + (ty / se - yarn_.z) * blend, dt);
    }
    yarn_.step(dt, mode_ == Mode::Holding);
    const double groundY = centerY_ + anchorY_ - side_ / 2;
    const double split = groundY + yarn_.r * 0.35;
    yarnInFront_ = yarn_.z * se > split + (yarnInFront_ ? -2.5 : 2.5);
}

void Engine::resetCanvas(cat::Canvas2D& target, int pixels, double extent) {
    if (pixels != target.width()) target.resize(pixels, pixels);
    target.resetState();
    target.clear();
    target.scale(pixels / extent, pixels / extent);
}

FrameInfo Engine::frame(double nowMs, double dtSeconds, Sprite catImage, Sprite toyImage) {
    ensureController();
    const double scale = scale_, side = side_, anchorY = anchorY_;
    const double half = side / 2;
    const double elapsed = std::isfinite(dtSeconds) ? std::clamp(dtSeconds, 0.0, 0.2) : 0;
    // Subdivide slow frames without drawing intermediate poses. Keep spring and paw
    // integration close to a normal display tick after missed vsyncs.
    const int steps = std::max(1, static_cast<int>(std::ceil(elapsed / 0.017)));
    const double dt = elapsed / steps;
    controller_->setSystemLoading(nowMs < busyUntil_);
    if (mode_ == Mode::Rolling && nowMs - releasedMs_ >= 900.0) hideToy();
    const bool physicalToy = !preview_ && !indirect_ && mode_ != Mode::Holding && mode_ != Mode::Rolling &&
        play_.update(*controller_, nowMs, elapsed, width_, height_, scale,
                     funEnabled_ && (reactions_ & 8) && mode_ == Mode::Hidden && nowMs - lastTouch_ > 1300.0);
    FrameInfo info{};
    cat::CatController::FrameOut sample;
    const cat::CatController::FrameOut* pose = &sample;
    if (preview_) {
        auto& p = *preview_;
        const auto& clips = cat::CatClips::instance();
        const auto& meta = clips.meta(p.id);
        const double cycle = meta.duration + (meta.loop ? 0.0 : .45);
        if (p.playing) p.time = std::fmod(p.time + elapsed * tuning_.speed, cycle);
        info[13] = std::min(1.0, p.time / meta.duration);
        sample.state = meta.name;
        sample.pose = clips.eval(p.id, info[13], p.angle);
        controller_->express(sample.pose);
        sample.pose.root.yaw += p.angle;
        centerX_ = width_ * .5;
        centerY_ = height_ * .5;
        if (p.playing && !p.heard) {
            detectSound(sample);
            p.heard = pendingSound_ != 0;
        }
    } else for (int i = 1; i <= steps; ++i) {
        pose = &controller_->update(dt, nowMs - (steps - i) * dt * 1000);
        detectSound(*pose);
        centerX_ = inset(pose->x, width_, 48 * scale);
        centerY_ = inset(pose->y - anchorY + half, height_, 56 * scale);
        perched_ = pose->y > height_ - (perched_ ? 27 : 20) * scale;
        controller_->setEdgePerch(perched_);
        if (mode_ == Mode::Holding || mode_ == Mode::Rolling) updateYarn(*pose, dt);
    }

    info[11] = pendingSound_;
    pendingSound_ = 0;
    info[12] = side;
    // Match the resolved, blended animation state, including paw and voice
    // overlays that can replace the base motion. Never infer this from input.
    for (int i = 0; i < static_cast<int>(cat::ClipId::Count); ++i) {
        if (std::string_view(pose->state) == cat::CatClips::instance().meta(static_cast<cat::ClipId>(i)).name) {
            info[14] = i;
            break;
        }
    }
    info[0] = centerX_ - half;
    info[1] = centerY_ - half;
    info[5] = preview_ || (physicalToy && play_.moving()) || hasToy() ? 0 : controller_->motionTier();
    resetCanvas(canvas_, catImage.side, side);
    auto opts = appearance_;
    opts.x = half;
    opts.y = anchorY;
    opts.scale = scale;
    opts.coat = coat_;
    if (photo_.active()) opts.photo = &photo_;
    opts.hasView = true;
    opts.view[0] = -info[0];
    opts.view[1] = -info[1];
    opts.view[2] = width_ - info[0];
    opts.view[3] = height_ - info[1];
    const int clip = static_cast<int>(info[14]);
    const bool burst = !indirect_ && (info[11] == 1 || info[11] == 4 || info[11] == 7);
    const double effectClock = preview_ ? preview_->time * 1000. : nowMs;
    dress_.worldX = centerX_ / scale;
    dress_.worldY = centerY_ / scale;
    dress_.heading = pose->pose.root.yaw;
    dress_.walking = !indirect_ && clip == static_cast<int>(cat::ClipId::Walk);
    dress_.resting = clip == static_cast<int>(cat::ClipId::Idle) || clip == static_cast<int>(cat::ClipId::Sit);
    dress_.burstScale = clip == static_cast<int>(cat::ClipId::PawBoth) ? 1.5 :
        (info[11] == 4 || info[11] == 7) ? 1.3 : 1.;
    wardrobe_.draw(canvas_, rig_, pose->pose, opts, dress_, effectClock, clip, burst,
                   clip == static_cast<int>(cat::ClipId::Run) && !indirect_);
    const auto bounds = copySprite<true>(canvas_, catImage);
    const double dpPerPixel = side / catImage.side;
    info[7] = bounds.left * dpPerPixel;
    info[8] = bounds.top * dpPerPixel;
    info[9] = bounds.right * dpPerPixel;
    info[10] = bounds.bottom * dpPerPixel;
    if (!toyImage.data) return info;
    if (!physicalToy && (!hasToy() || (mode_ == Mode::Chasing && toyId_ >= 4))) return info;
    // Fit the longest yarn tail even at minimum pet zoom. Other toys need only
    // half the body extent, including the flying bubble's expanding particles.
    const bool yarn = mode_ == Mode::Holding || mode_ == Mode::Rolling;
    const double toySide = yarn ? std::max(160., side * 2. / 3.) : half;
    const double mid = toySide * .5;
    info[15] = toySide;
    resetCanvas(toyCanvas_, toyImage.side, toySide);
    if (physicalToy && toyId_ >= 4) {
        info[2] = play_.x() - mid;
        info[3] = play_.y() - mid;
        info[4] = info[6] = 1;
        play_.draw(toyCanvas_, mid, mid, scale_, nowMs);
        copySprite<false>(toyCanvas_, toyImage);
        return info;
    }
    info[4] = 1;
    if (mode_ == Mode::Chasing) {
        info[2] = pose->hotX - mid;
        info[3] = pose->hotY - mid;
        info[6] = info[16] = 1;
        if (toy_ == Toy::Laser) {
            cat::Wand::drawLaserDot(toyCanvas_, mid - 16, mid - 16, 1);
        } else {
            if (toy_ == Toy::FlexibleWand) wand_.step(pose->hotX, pose->hotY, elapsed);
            cat::Wand::drawCatnipWand(toyCanvas_, mid - cat::Wand::HOT_X, mid - cat::Wand::HOT_Y,
                                      1, wand_.bx, wand_.by);
        }
    } else {
        info[2] = yarn_.x - mid;
        info[3] = yarn_.z * cat::YarnBall::SE - (yarn_.y + yarn_.r) * cat::YarnBall::CE - mid;
        if (mode_ == Mode::Rolling) info[4] = std::clamp((releasedMs_ + 900.0 - nowMs) / 500.0, 0.0, 1.0);
        info[6] = (mode_ == Mode::Holding || yarnInFront_) ? 1 : 0;
        toyCanvas_.translate(-info[2], -info[3]);
        yarn_.draw(toyCanvas_);
    }
    copySprite<false>(toyCanvas_, toyImage);
    return info;
}

} // namespace touchcat
