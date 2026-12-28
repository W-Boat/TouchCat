// SPDX-License-Identifier: MIT
#include "engine.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <iostream>
#include <stdexcept>
#include <string_view>

namespace {
using namespace touchcat;
using cat::CatController;
using cat::ClipId;
using cat::play::Playground;

// Public toy IDs passed by Engine::configure.
enum ToyId { Mouse = 4, Feather, Fish, Ball, Butterfly, Bubble, Disc, Box };

void check(bool ok, const char* reason) {
    if (!ok) throw std::runtime_error(reason);
}

void settings() {
    const float values[]{3, NAN, INFINITY, -.5f, 2, .1f};
    auto t = cat::MotionTuning::decode(values, 6);
    check(t.sensitivity == 2.5 && t.amplitude == 1 && t.speed == 1 && t.toyForce == .5 &&
          t.followStiffness == 1.5 && t.followDamping == .5, "unsafe motion values");
    t = cat::MotionTuning::decode(values, 1);
    check(t.sensitivity == 2.5 && t.toyForce == 1 && t.followDamping == 1, "legacy motion prefix");
}

double spin(double amplitude, double speed, int hz) {
    CatController pet(200, 300);
    pet.setMotionTuning({1, amplitude, speed});
    pet.trigger(ClipId::SpinFall);
    const auto& clip = cat::CatClips::instance().meta(ClipId::SpinFall);
    double peak = 0;
    for (int i = 1; i <= 10 * hz; ++i) {
        const auto& f = pet.update(1. / hz, i * 1000. / hz);
        if (std::string_view(f.state) != clip.name) {
            check(std::abs(i - hz * clip.duration / speed) <= 1.01, "wrong spin duration");
            return peak;
        }
        peak = std::max(peak, f.pose.leg(0).y);
    }
    throw std::runtime_error("spin never ended");
}

double follow(double stiffness, double damping, int hz) {
    CatController pet(200, 300);
    pet.setMotionTuning({1, 1, 1, 1, stiffness, damping});
    pet.pointerMove(320, 300, 0); // Inside the dash threshold.
    double lag = 0;
    for (int i = 1; i <= hz; ++i) {
        const auto& f = pet.update(1. / hz, i * 1000. / hz);
        check(f.hotX == 320 && f.hotY == 300, "follow moved the touch target");
        if (i == hz / 10) lag = f.away;
        if (i == hz) check(f.away < 1, "follow failed to settle");
    }
    return lag;
}

double throwYarn(double force, int hz) {
    cat::YarnBall yarn;
    yarn.beginAt(200, 300, 600, 600, 1);
    for (int i = 0; i < hz / 5; ++i) {
        yarn.carry(yarn.x + 300. / hz, yarn.z, 1. / hz);
        yarn.step(1. / hz, true);
    }
    const double start = yarn.x;
    yarn.releaseVelocity(force);
    for (int i = 0; i < hz / 2; ++i) yarn.step(1. / hz, false);
    return yarn.x - start;
}

void physics(int toy, int hz) {
    CatController pet;
    Playground p;
    p.configure(toy, nullptr, 0);
    p.touch(200, 300, 0, true);
    bool bounced = false;
    for (int i = 1; i <= hz * 2; ++i) {
        const double prev = p.y();
        check(p.update(pet, i * 1000. / hz, 1. / hz, 600, 600, 1, false), "early toy expiry");
        check(p.x() >= 19 && p.x() <= 581 && p.y() >= 19 && p.y() <= 581, "toy left bounds");
        bounced |= prev > 560 && p.y() < prev;
    }
    switch (toy) {
    case Mouse: check(p.x() > 500 && std::abs(p.y() - 300) < 30, "mouse scurry"); break;
    case Feather: check(p.y() > 340 && p.y() < 400 && p.x() > 220, "feather drift"); break;
    case Fish: check(bounced && p.y() > 540, "fish flop"); break;
    case Ball: check(bounced && p.y() < 500, "ball rebound"); break;
    case Butterfly: check(p.x() > 240 && p.y() < 290 && p.y() > 250, "butterfly flight"); break;
    case Bubble: check(p.y() < 180, "bubble rise"); break;
    case Disc: check(p.x() > 430 && p.y() < 300, "disc glide"); break;
    case Box: check(p.x() == 200 && p.y() == 581 && !p.moving(), "box did not settle"); break;
    }
    p.cancel();
    check(!p.moving() && !p.update(pet, 2100, .1, 600, 600, 1, false), "cancel left a toy visible");
}

void automatic(int toy, int hz) {
    CatController pet(200, 300);
    Playground p;
    p.configure(toy, nullptr, 0);
    const auto action = toy == Butterfly || toy == Bubble ? ClipId::CatchBug : ClipId::PawBoth;
    const auto expected = cat::CatClips::instance().meta(action).name;
    bool caught = false;
    for (int i = 0; i < 17 * hz / 2; ++i) {
        const double now = i * 1000. / hz;
        const bool visible = p.update(pet, now, 1. / hz, 400, 600, 1, true);
        const auto& f = pet.update(1. / hz, now);
        if (now < 5500) check(!visible, "automatic play skipped idle delay");
        if (now == 5500) check(visible && p.moving() && f.hotX == p.x() && f.hotY == p.y(), "missing autonomous chase");
        caught |= now > 7000 && visible && std::string_view(f.state) == expected;
    }
    check(caught, "missing catch before toy expiry");
    check(!p.update(pet, 8500, .016, 400, 600, 1, false), "manual input did not interrupt chase");
}

struct Scene {
    Engine engine{400, 600};
    std::array<uint8_t, 80 * 80 * 4> body{}, toy{};
    FrameInfo frame(double now, double dt = .016) {
        return engine.frame(now, dt, {body.data(), 80, 320}, {toy.data(), 80, 320});
    }
};

double flick(float force) {
    Scene s;
    s.engine.configure(0, 100, Disc, true);
    const int style[25]{}, options[]{0, 100};
    const float shape[]{1, 1, 1, 1, 1}, motion[]{1, 1, 1, force, 1, 1};
    s.engine.customize(style, shape, motion, 6, options, 2, false, false);
    s.frame(0);
    check(s.frame(6000)[4] == 0, "automatic play ignored switch");
    s.engine.input(Action::Move, 100, 200, 6010);
    s.engine.input(Action::Move, 130, 200, 6060);
    auto held = s.frame(6060);
    s.engine.input(Action::Release, 130, 200, 6070);
    auto flying = s.frame(6170, .1);
    check(held[4] == 1 && flying[4] == 1 && flying[2] > held[2], "flick failed to launch");
    s.engine.input(Action::Cancel, 0, 0, 6180);
    check(s.frame(6190)[4] == 0, "engine cancel left disc visible");
    return flying[2] - held[2];
}

void priority() {
    Scene s;
    s.engine.configure(0, 100, Ball, true);
    s.frame(0);
    check(s.frame(5600)[4] == 1, "idle toy missing");
    s.engine.input(Action::BeginYarn, 200, 300, 5620);
    s.engine.input(Action::Move, 230, 300, 5630);
    const auto held = s.frame(5640);
    check(held[11] == 3 && held[4] == 1 && held[6] == 1, "long press did not take over");
    s.engine.input(Action::Release, 230, 300, 5650);
    const auto fading = s.frame(6300, .2);
    check(fading[4] > 0 && fading[4] < 1, "yarn lost priority during roll");
    check(s.frame(6560)[4] == 0, "old toy reappeared after long press");
}
} // namespace

int main() {
    int hz = 0, toy = 0;
    try {
        settings();
        priority();
        check(flick(1.5f) > 2 * flick(.5f), "engine ignored toy force");
        for (hz = 30; hz <= 120; hz *= 2) {
            const double low = spin(.5, 1, hz), high = spin(1.5, 1, hz);
            check(low > 0 && std::abs(high / low - 3) < .01, "paw amplitude");
            spin(1, .5, hz);
            spin(1, 1.5, hz);
            check(follow(1.5, 1, hz) + 5 < follow(.5, 1, hz), "stiffness response");
            check(follow(1, .5, hz) + 5 < follow(1, 1.5, hz), "damping response");
            check(throwYarn(1.5, hz) > 2 * throwYarn(.5, hz), "yarn force");
            for (toy = Mouse; toy <= Box; ++toy) {
                physics(toy, hz);
                automatic(toy, hz);
            }
            toy = 0;
        }
        std::cout << "Motion and eight toys passed at 30/60/120 Hz\n";
    } catch (const std::exception& e) {
        std::cerr << "Motion and play (Hz=" << hz << ", toy=" << toy << "): " << e.what() << '\n';
        return 1;
    }
}
