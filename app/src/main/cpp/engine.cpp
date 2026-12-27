// Sprite anchors and yarn interaction adapted from CatCursor Native main.cpp
// Copyright (c) 2026 Nemo (CatCursor Native rewrite & customizations)
// Copyright (c) 2026 CatCursor contributors (upstream SpaceX-Vision/CatCursor)
// SPDX-License-Identifier: MIT
#include "engine.h"

namespace touchcat {
namespace {

struct Size { double scale, side, anchorY; };
constexpr Size sizes[] = {{0.55, 200, 127}, {0.78, 240, 152}, {1.16, 300, 190}};

// Keep a stable margin so tail motion and the appearance of a speech bubble
// do not move the cat's body when it reaches the edge of the display.
double inset(double value, double extent, double margin) {
    if (extent <= 2 * margin) return extent / 2;
    return std::clamp(value, margin, extent - margin);
}

} // namespace

Engine::Engine(double width, double height)
    : width_(width), height_(height), centerX_(width / 2), centerY_(height / 2) {}

void Engine::ensureController() {
    if (controller_) return;
    // CatController takes the initial pointer, one reach in front of the feet.
    const auto [scale, side, anchorY] = sizes[size_];
    const double reach = (cat::CatClips::REACH_Z + 1.8) * scale;
    const double x = centerX_ + reach * std::sin(cat::CatController::HA);
    const double y = centerY_ + anchorY - side / 2 +
                     reach * std::cos(cat::CatController::HA) * cat::CatController::DV;
    controller_.emplace(x, y, scale);
    controller_->setBounds(width_, height_);
    controller_->setFunAnimations(funEnabled_);
}

void Engine::configure(int coat, int size, int toy, bool funEnabled) {
    coat_ = static_cast<cat::CatCoat>(std::clamp(coat, 0, 3));
    size = std::clamp(size, 0, 2);
    if (size_ != size) {
        size_ = size;
        hideToy();
        if (controller_) controller_->setScale(sizes[size].scale);
    }
    const auto next = static_cast<Toy>(std::clamp(toy, 0, 2));
    if (next != toy_) wand_ = {};
    toy_ = next;
    funEnabled_ = funEnabled;
    if (controller_) controller_->setFunAnimations(funEnabled);
}

void Engine::hideToy() {
    if (mode_ == Mode::Holding) controller_->drop();
    mode_ = Mode::Hidden;
    wand_ = {};
}

void Engine::grip() {
    grabbed_ = controller_->grab(yarn_.r * 1.45 / sizes[size_].scale, yarn_.r * cat::YarnBall::CE);
}

void Engine::input(Action action, double x, double y, double timeMs) {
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
            yarn_.releaseVelocity();
            // A stationary selection has no flick velocity. Let the cat nudge the
            // ball towards open space instead of fading it under the paws.
            if (yarn_.vx == 0 && yarn_.vz == 0) {
                yarn_.vx = yarn_.x < width_ * .5 ? 145.0 : -145.0;
                yarn_.vz = 70.0;
            }
        } else if (mode_ == Mode::Chasing) {
            hideToy();
        }
        return;
    }
    if (!std::isfinite(x) || !std::isfinite(y)) return;
    ensureController();
    if (action == Action::Scroll) {
        if (funEnabled_ && mode_ != Mode::Holding) controller_->scroll(x, y, timeMs);
        return;
    }
    if (action == Action::Track) {
        if (hasToy()) hideToy();
        controller_->pointerMove(inset(x, width_, 6), inset(y, height_, 6), timeMs);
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
                      std::max(72.0, height_), std::max(0.92, sizes[size_].scale));
        mode_ = Mode::Holding;
        gripTime_ = 0;
        yarnInFront_ = false;
        grip();
    } else if (mode_ != Mode::Holding) {
        mode_ = Mode::Chasing;
    }
    const double margin = mode_ == Mode::Holding ? yarn_.r + 3.4 : 6.0;
    controller_->pointerMove(inset(x, width_, margin), inset(y, height_, margin), timeMs);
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
        const double gy = pose.grip.y + centerY_ + sizes[size_].anchorY - sizes[size_].side / 2 - pose.y;
        const double tx = hx + g * (gx + std::sin(angle) * yarn_.r * 0.85 - hx);
        const double ty = hy + g * (gy + std::cos(angle) * yarn_.r * 0.85 * se - hy);
        const double blend = std::max(1.0 - std::exp(-dt / 0.035), std::min(1.0, gripTime_ / 0.3));
        yarn_.carry(yarn_.x + (tx - yarn_.x) * blend,
                    yarn_.z + (ty / se - yarn_.z) * blend, dt);
    }
    yarn_.step(dt, mode_ == Mode::Holding);
    const double groundY = centerY_ + sizes[size_].anchorY - sizes[size_].side / 2;
    const double split = groundY + yarn_.r * 0.35;
    yarnInFront_ = yarn_.z * se > split + (yarnInFront_ ? -2.5 : 2.5);
}

void Engine::resetCanvas(int side) {
    if (side != canvas_.width()) canvas_.resize(side, side);
    canvas_.resetState();
    canvas_.clear();
    const double density = side / sizes[size_].side;
    canvas_.scale(density, density);
}

FrameInfo Engine::frame(double nowMs, double dtSeconds, Sprite catImage, Sprite toyImage) {
    ensureController();
    const auto [scale, side, anchorY] = sizes[size_];
    const double half = side / 2;
    const double elapsed = std::isfinite(dtSeconds) ? std::clamp(dtSeconds, 0.0, 0.2) : 0;
    // Subdivide slow frames without drawing intermediate poses. Keep spring and paw
    // integration close to a normal display tick after missed vsyncs.
    const int steps = std::max(1, static_cast<int>(std::ceil(elapsed / 0.017)));
    const double dt = elapsed / steps;
    controller_->setSystemLoading(nowMs < busyUntil_);
    if (mode_ == Mode::Rolling && nowMs - releasedMs_ >= 900.0) hideToy();
    const cat::CatController::FrameOut* pose = nullptr;
    for (int i = 1; i <= steps; ++i) {
        pose = &controller_->update(dt, nowMs - (steps - i) * dt * 1000);
        centerX_ = inset(pose->x, width_, 48 * scale);
        centerY_ = inset(pose->y - anchorY + half, height_, 56 * scale);
        perched_ = pose->y > height_ - (perched_ ? 27 : 20) * scale;
        controller_->setEdgePerch(perched_);
        if (mode_ == Mode::Holding || mode_ == Mode::Rolling) updateYarn(*pose, dt);
    }

    FrameInfo info{};
    info[0] = centerX_ - half;
    info[1] = centerY_ - half;
    info[5] = hasToy() ? 0 : controller_->motionTier();
    resetCanvas(catImage.side);
    cat::CatRig::DrawOpts opts;
    opts.x = half;
    opts.y = anchorY;
    opts.scale = scale;
    opts.coat = coat_;
    opts.hasView = true;
    opts.view[0] = -info[0];
    opts.view[1] = -info[1];
    opts.view[2] = width_ - info[0];
    opts.view[3] = height_ - info[1];
    rig_.draw(canvas_, pose->pose, opts);
    const auto bounds = copySprite<true>(canvas_, catImage);
    const double dpPerPixel = side / catImage.side;
    info[7] = bounds.left * dpPerPixel;
    info[8] = bounds.top * dpPerPixel;
    info[9] = bounds.right * dpPerPixel;
    info[10] = bounds.bottom * dpPerPixel;
    if (!hasToy()) return info;

    resetCanvas(toyImage.side);
    info[4] = 1;
    if (mode_ == Mode::Chasing) {
        info[2] = pose->hotX - half;
        info[3] = pose->hotY - half;
        info[6] = 1;
        if (toy_ == Toy::Laser) {
            cat::Wand::drawLaserDot(canvas_, half - 16, half - 16, 1);
        } else {
            if (toy_ == Toy::FlexibleWand) wand_.step(pose->hotX, pose->hotY, elapsed);
            cat::Wand::drawCatnipWand(canvas_, half - cat::Wand::HOT_X, half - cat::Wand::HOT_Y,
                                      1, wand_.bx, wand_.by);
        }
    } else {
        info[2] = yarn_.x - half;
        info[3] = yarn_.z * cat::YarnBall::SE - (yarn_.y + yarn_.r) * cat::YarnBall::CE - half;
        if (mode_ == Mode::Rolling) info[4] = std::clamp((releasedMs_ + 900.0 - nowMs) / 500.0, 0.0, 1.0);
        info[6] = (mode_ == Mode::Holding || yarnInFront_) ? 1 : 0;
        canvas_.translate(-info[2], -info[3]);
        yarn_.draw(canvas_);
    }
    copySprite<false>(canvas_, toyImage);
    return info;
}

} // namespace touchcat
