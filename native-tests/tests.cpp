#include "engine.h"

#ifndef TOUCHCAT_NO_PNG
#include <png.h>
#endif
#include <filesystem>
#include <iostream>
#include <stdexcept>
#include <string_view>

using namespace touchcat;

namespace {

void check(bool ok, const char* message) {
    if (!ok) throw std::runtime_error(message);
}

void checkPixels() {
    cat::Canvas2D canvas;
    canvas.resize(5, 5);
    canvas.pixels()[0] = 0x72370102; // 114 is excluded
    canvas.pixels()[6] = 0x73123456; // 115 is included
    canvas.pixels()[18] = 0xff1177ee;
    std::array<uint8_t, 5 * 24> out;
    out.fill(0xac);
    const Sprite image{out.data(), 5, 24};
    auto box = copySprite<true>(canvas, image);
    check(box.left == 1 && box.top == 1 && box.right == 4 && box.bottom == 4, "Alpha hit bounds");
    check(out[28] == 0x12 && out[29] == 0x34 && out[30] == 0x56 && out[31] == 115, "RGBA channel order");
    canvas.clear();
    box = copySprite<true>(canvas, image);
    check(!box.left && !box.top && !box.right && !box.bottom, "Empty sprite bounds");
    for (int i = 0; i < 120; ++i) check(out[i] == (i % 24 >= 20 ? 0xac : 0), "Stride or stale pixels");
}

void checkClips() {
    const auto& clips = cat::CatClips::instance();
    static_assert(static_cast<int>(cat::ClipId::Count) == 24);
    for (int i = 0; i < static_cast<int>(cat::ClipId::Count); ++i) {
        const auto clip = static_cast<cat::ClipId>(i);
        check(clips.meta(clip).duration > 0, "Missing animation duration");
        for (int j = 0; j <= 40; ++j) {
            std::array<double, cat::CatPose::TOTAL_FIELDS> values{};
            clips.eval(clip, j / 40.0).packAll(values.data());
            for (double v : values) check(std::isfinite(v), "Invalid pose");
        }
    }
    for (auto clip : {cat::ClipId::Knead, cat::ClipId::CatchBug, cat::ClipId::Yawn}) {
        cat::CatController resting(200, 300);
        resting.trigger(clip);
        check(std::string_view(resting.update(.016, 1000).state) == clips.meta(clip).name, "Missing idle play");
        resting.press(cat::PawSide::Left, 200, 300, 1010);
        check(std::string_view(resting.update(.016, 1026).state) != clips.meta(clip).name, "Tap did not interrupt idle play");
        resting.trigger(clip);
        resting.setFunAnimations(true, 7);
        check(std::string_view(resting.update(.016, 1042).state) != clips.meta(clip).name, "Disabled idle play kept running");
    }
    cat::CatController c(80, 90);
    cat::CatController idle(200, 300);
    double clock = 1000;
    for (auto expected : {"knead", "catchBug", "groomPaw", "tailChase", "yawn"}) {
        bool played = false, slept = false;
        for (int f = 0; f < 520; ++f) {
            const std::string_view state = idle.update(.016, clock += 16).state;
            played |= state == expected;
            if (state == "sleep") { slept = true; break; }
        }
        check(played && slept, expected);
        // Keep sleeping beyond the cooldown. An immediate tap may intentionally skip one rest cycle.
        for (int f = 0; f < 240; ++f) {
            check(std::string_view(idle.update(.016, clock += 16).state) == "sleep", "Rest loop restarted during sleep");
        }
        idle.press(cat::PawSide::Left, 200, 300, clock + 1);
    }
    c.press(cat::PawSide::Left, 80, 90, 1000);
    check(std::string_view(c.update(0.016, 1016).state) == "pawLeft", "Tap did not raise a paw");
    c.press(cat::PawSide::Right, 80, 90, 1100);
    c.press(cat::PawSide::Both, 80, 90, 1200);
    bool meow = false;
    for (int j = 0; j < 40; ++j) meow |= c.update(0.016, 1216 + j * 16).pose.fx.meow > 0.1;
    check(meow, "No MEOW after triple tap");
    cat::CatController quiet(80, 90);
    quiet.setFunAnimations(true, 12);
    for (int j = 0; j < 3; ++j) quiet.press(cat::PawSide::Left, 80, 90, 900 + 100 * j);
    quiet.scroll(0, 100, 1100);
    for (int j = 0; j < 40; ++j) {
        const auto& f = quiet.update(.016, 1116 + j * 16);
        check(f.pose.fx.meow <= .1 && std::string_view(f.state) != "roll", "Disabled reaction ran");
    }
    cat::CatController sleepy(350, 720, 0.8);
    sleepy.trigger(cat::ClipId::Sleep);
    sleepy.update(0.016, 1000);
    sleepy.approach(50, 100, 1010);
    sleepy.press(cat::PawSide::Right, 50, 100, 1010);
    for (int j = 0; j < 44; ++j) sleepy.update(0.016, 1026 + j * 16);
    check(sleepy.update(0.016, 1730).y < 170, "Sleeping cat missed distant portrait tap");
    for (int direction : {1, -1}) {
        cat::CatController scroller(80, 90);
        scroller.press(cat::PawSide::Left, 80, 90, 1000);
        scroller.scroll(0, direction * 80, 1010);
        check(std::string_view(scroller.update(0.016, 1026).state) == "roll", "Swipe did not start a roll");
        for (int j = 0; j < 96; ++j) scroller.update(0.016, 1042 + j * 16);
        check(std::string_view(scroller.update(0.016, 2578).state) != "roll", "Swipe left cat rolling");
    }
}

void checkContinuousDrag() {
    for (int hz : {30, 45, 60, 90, 120, 144, 165}) {
        for (bool scroll : {false, true}) {
            cat::CatController pet(200, 400, .78);
            pet.setBounds(400, 800);
            pet.trigger(cat::ClipId::Sleep);
            const double dt = 1. / hz;
            const auto asleep = pet.update(dt, 1000);
            int stalled = 0;
            for (int i = 0; i < hz * 2; ++i) {
                const double t = i * dt, now = 1000 + (i + 1) * dt * 1000;
                const double x = 200 + 125 * std::sin(6.4 * t);
                const double y = 400 + 225 * std::sin(5. * t);
                pet.dragTo(x, y, now);
                if (scroll) pet.scroll(0, 12, now);
                const auto& frame = pet.update(dt, now);
                if (t >= .05 && t < .10)
                    check(std::hypot(frame.x - asleep.x, frame.y - asleep.y) > 5, "Sleeping pet ignored a drag");
                if (std::hypot(frame.x - x, frame.y - y) > 70) ++stalled;
            }
            check(stalled == 0, "Continuous drag fell behind its target");
        }
    }

    // A touch panel may send several samples per display frame. A tight circle
    // must still trigger a spin, and leaving it should resume the chase immediately.
    for (int hz : {30, 45, 60, 90, 120, 144, 165, 240, 360, 480}) {
        cat::CatController pet(200, 400, .78);
        pet.setBounds(400, 800);
        const int batch = hz > 165 ? hz / 120 : 1;
        const double dt = double(batch) / hz;
        bool spun = false;
        for (int i = 0; i < hz; ++i) {
            const double angle = cat::TAU * 4 * i / hz;
            const double now = 1000 + 1000 * i / hz;
            pet.dragTo(200 + 43 * std::cos(angle), 400 + 43 * std::sin(angle), now);
            if ((i + 1) % batch) continue;
            const auto frame = pet.update(dt, now);
            if (std::string_view(frame.state) != "spinFall") continue;
            spun = true;
            const double next = now + dt * 1000;
            pet.dragTo(330, 100, next);
            const auto& moved = pet.update(dt, next);
            check(std::hypot(moved.x - frame.x, moved.y - frame.y) > 5, "Spin held a departing drag");
            break;
        }
        check(spun, "Fast circle lost at high touch sample rate");
    }
}

void checkGuidedDrag() {
    std::vector<uint8_t> pixels(128 * 128 * 4);
    const Sprite body{pixels.data(), 128, 512};
    for (int hz : {30, 60, 120, 165}) for (bool scroll : {false, true}) for (bool vertical : {false, true}) {
        Engine engine(600, 900);
        if (scroll) {
            int style[25]{}, play[2]{0, 100};
            float shape[5]{1,1,1,1,1}, motion[6]{1,1,1,1,1,1};
            engine.customize(style, shape, motion, 6, play, 2, false, true);
        }
        auto tick = [&](int i) { return engine.frame(1000. + i * 1000. / hz, 1. / hz, body, {}); };
        tick(0);
        const int steps = hz / 5;
        double previous = 0;
        for (int i = 1; i <= steps * 2; ++i) {
            const double delta = (i <= steps ? i : 2 * steps - i) * 120. / steps;
            const double time = 1000. + i * 1000. / hz;
            engine.input(scroll ? Action::Track : Action::Move, 300 + (vertical ? 0 : delta),
                         482 + (vertical ? delta : 0), time);
            if (scroll) engine.input(Action::Scroll, 0, 12, time);
            const auto result = tick(i);
            const double distance = vertical ? result[1] - 330. : result[0] - 180.;
            check(std::abs(distance - delta) < 2., "Short swipe retained a paw-length dead zone");
            if (i == steps + 1) check(previous - distance > 2., "Reversal missed first frame");
            previous = distance;
        }
    }
    Engine pet(400, 600);
    auto tick = [&](int ms) { return pet.frame(ms, .008, body, {}); };
    tick(1000);
    pet.input(Action::GrabOffset, -19, 11, 1001);
    pet.input(Action::Move, 232, 280, 1004);
    const auto held = tick(1008);
    check(held[0] == 93 && held[1] == 171, "Lost offset of off-center grab");
    pet.input(Action::Move, 289, 414, 1010);
    pet.input(Action::Release, 290, 420, 1012);
    for (int t = 1016; t <= 1232; t += 8) {
        const auto drop = tick(t);
        check(std::abs(drop[0] - 151) < 1 && std::abs(drop[1] - 311) < 1, "Dropped pet recoiled");
    }
    pet.input(Action::GrabOffset, 0, 0, 1240);
    pet.input(Action::Move, 90, 120, 1241);
    pet.input(Action::Cancel, 0, 0, 1242);
    const auto cancel = tick(1248);
    check(std::abs(cancel[0] + 30) < 1 && std::abs(cancel[1]) < 1, "Cancel moved the pet to zero");
}

void checkRestAfterGuide() {
    for (int hz : {30, 60, 144}) for (bool scroll : {false, true}) for (int dir : {-1, 1, -2, 2}) {
        cat::CatController pet(460, 350, .78);
        pet.setBounds(960, 640);
        const double dt = 1. / hz;
        double x = 0, y = 0;
        for (int i = 0; i <= hz; ++i) {
            const double now = 1000. + 1000. * i / hz;
            x = 480 + (std::abs(dir) == 1 ? dir * 240. * i / hz : 0.);
            y = 320 + (std::abs(dir) == 2 ? dir * 90. * i / hz : 0.);
            pet.dragTo(x, y, now);
            pet.guideBody(x, y + (scroll ? 0 : 32), !scroll, scroll);
            if (scroll) pet.scroll(0, 12, now);
            pet.update(dt, now);
        }
        if (!scroll) pet.releaseGuide();
        bool rested = false, answered = false;
        for (int i = 1; i <= 8 * hz; ++i) {
            if (i == hz * 2) pet.meow();
            const auto& f = pet.update(dt, 2000. + 1000. * i / hz);
            check(std::hypot(f.x - x, f.y - y - (scroll ? 0 : 32)) < .5, "Rest turn moved a dropped pet");
            const std::string_view state = f.state;
            answered |= state == "meow";
            rested |= state == "sit" || state == "sleep";
        }
        check(answered && rested, "Fixing the feet stopped calls or rest");
        pet.press(cat::PawSide::Both, 120, 120, 10010);
        for (int i = 1; i <= hz; ++i) pet.update(dt, 10010. + 1000. * i / hz);
        const auto& resumed = pet.update(dt, 11010 + dt * 1000.);
        check(std::hypot(resumed.x - x, resumed.y - y) > 80, "Next pointer could not move a dropped pet");
    }
}

void checkEngine() {
    Engine engine(400, 600);
    engine.configure(1, 100, 2, false);
    constexpr int side = 360;
    std::vector<uint8_t> catPixels(side * side * 4), toyPixels(side * side * 4);
    const Sprite body{catPixels.data(), side, side * 4};
    const Sprite toy{toyPixels.data(), side, side * 4};
    int now = 2000;
    auto tick = [&](int ms = 16) {
        now += ms;
        return engine.frame(now, ms / 1000.0, body, toy);
    };
    const auto start = tick();
    check(std::abs(start[0] - 80) < 0.1 && std::abs(start[1] - 180) < 0.1 && start[4] == 0, "Initial center");
    int left = side, top = side, right = 0, bottom = 0, orange = 0;
    for (int y = 0; y < side; ++y) {
        for (int x = 0; x < side; ++x) {
            const auto* px = body.data + (y * side + x) * 4;
            check(std::max({px[0], px[1], px[2]}) <= px[3], "Non-premultiplied pixels");
            if (px[0] == 238 && px[1] == 142 && px[2] == 53) ++orange;
            if (px[3] / 255.0 <= 0.45) continue;
            left = std::min(left, x);
            top = std::min(top, y);
            right = std::max(right, x + 1);
            bottom = std::max(bottom, y + 1);
        }
    }
    check(orange > 100 && left > 0 && top > 0 && right < side && bottom < side, "Orange coat or clipping");
    check(std::abs(start[7] * 1.5 - left) < 0.01 && std::abs(start[8] * 1.5 - top) < 0.01 &&
          std::abs(start[9] * 1.5 - right) < 0.01 && std::abs(start[10] * 1.5 - bottom) < 0.01,
          "Hit bounds must be local dp, right and bottom exclusive");

    engine.input(Action::Move, 365, 300, now);
    auto moving = tick();
    check(moving[4] == 1 && moving[5] == 0 && moving[6] == 1 && moving[16] == 1 &&
          moving[2] + moving[15] / 2 == 365 && moving[3] + moving[15] / 2 == 300, "Laser position");
    const int core = (side / 2 * side + side / 2 + 1) * 4;
    check(toyPixels[core] > 200 && toyPixels[core + 2] < 100, "Laser must be red");
    for (int i = 0; i < 24; ++i) moving = tick();
    check(moving[0] > start[0] + 70 && moving[0] + moving[9] <= 400, "Chase trajectory");
    engine.input(Action::Release, 0, 0, now);
    check(tick()[4] == 0, "Pointer remained visible after release");

    engine.configure(2, 100, 1, true);
    engine.input(Action::Move, 150, 250, now);
    tick();
    const auto stationary = toyPixels;
    engine.input(Action::Move, 230, 250, now);
    tick();
    check(toyPixels == stationary, "Static wand bent");
    engine.configure(2, 100, 0, true);
    tick();
    engine.input(Action::Move, 300, 250, now);
    tick(32);
    check(toyPixels != stationary, "Flexible wand did not bend");

    engine.input(Action::BeginYarn, 150, 300, now);
    tick();
    engine.input(Action::Move, 200, 300, now);
    auto held = tick();
    engine.input(Action::Release, 0, 0, now);
    const auto rolling = tick(48);
    check(rolling[4] == 1 && rolling[2] > held[2] && !held[16] && !rolling[16], "No yarn inertia");
    check(std::abs(tick(602)[4] - 0.5) < 0.01 && tick(250)[4] == 0, "Yarn fade duration");
    engine.input(Action::BeginYarn, 100, 100, now);
    engine.input(Action::Cancel, 0, 0, now);
    check(tick()[4] == 0, "Cancel must not throw yarn");
    engine.input(Action::BeginYarn, 100, 100, now);
    engine.input(Action::Release, 0, 0, now);
    const auto nudged = tick(160);
    check(nudged[2] + nudged[15] / 2 > 110, "Stationary yarn must roll away from the paws");

    cat::YarnBall ball;
    ball.beginAt(340, 250, 400, 600, 1);
    ball.carry(360, ball.z, 0.016);
    ball.releaseVelocity();
    for (int i = 0; i < 8; ++i) ball.step(0.016, false);
    check(ball.vx < 0 && ball.x <= ball.bx1, "Missing wall bounce");
}

void checkStudio() {
    Engine e(400, 650);
    constexpr int side = 420;
    std::vector<uint8_t> body(side * side * 4), toy(side * side * 4);
    double time = 1000;
    auto draw = [&](double dt = .016) {
        time += dt * 1000;
        return e.frame(time, dt, {body.data(), side, side * 4}, {toy.data(), side, side * 4});
    };
    // Rendering the same held pose detects a clamp to a preset, even on very
    // small slider adjustments and without assuming a particular cat's shape.
    std::vector<std::vector<uint8_t>> seen;
    for (int coat = 0; coat < 18; ++coat) {
        e.configure(coat, 100, 0, true);
        e.preview(14, 0, false, .42);
        const auto info = draw();
        check(std::abs(info[13] - .42) < .001 && info[11] == 0, "Seek must be silent and exact");
        check(std::find(seen.begin(), seen.end(), body) == seen.end(), "Duplicate pet");
        seen.push_back(body);
        draw(.1);
        check(seen.back() == body, "Paused pose moved");
    }
    for (int coat : {4, 5}) {
        double previous = 0;
        for (float size : {50.f, 72.f, 100.f, 100.5f, 126.3f, 150.f, 180.f}) {
            e.configure(coat, size, 0, true);
            const auto info = draw();
            const double span = info[9] - info[7];
            check(span > previous, "Continuous size or hit bounds mismatch");
            previous = span;
        }
        for (int clip = 0; clip < static_cast<int>(cat::ClipId::Count); ++clip) for (int yaw = 0; yaw < 360; yaw += 45) {
            e.preview(clip, yaw, false, .43);
            const auto info = draw();
            check(info[14] == clip, "Wrong preview clip");
            check(info[7] > 0 && info[8] > 0 && info[9] < info[12] && info[10] < info[12] &&
                  info[9] > info[7] && info[10] > info[8], "Clipped or empty pose");
        }
    }
    for (auto [clip, cue] : {std::pair{10,1}, {15,2}, {14,4}, {12,5}}) {
        e.preview(clip, 0, true, 0);
        int count = 0;
        for (int frame = 0; frame < 32; ++frame) count += draw(.06)[11] == cue;
        check(count == 1, "Missing or repeated action preview sound");
    }
    e.preview(-1, 0, false);
    e.configure(2, 100, 0, true);
    e.input(Action::Pat, 0, 0, time);
    bool paw = false;
    for (int i = 0; i < 30; i++) paw |= draw()[11] == 1;
    check(paw, "No contact sound on a positionless tap");
    e.input(Action::BeginYarn, 200, 180, time);
    check(draw()[11] == 3 && draw()[11] == 0, "Yarn sound should occur once");
}

// Exercise the exact bridge used by Animation, including independent raster sizes and
// alternating calls. A stale canvas must never change the next host frame or hit box.
void checkWardrobe() {
    using namespace cat;
    constexpr int side = 164;
    Canvas2D c;
    c.resize(side, side);
    CatRig rig;
    auto render = [&](Dress d, double yaw, bool burst = false) {
        c.resetState(); c.clear();
        CatPose p = CatClips::instance().eval(ClipId::Walk, .39, yaw);
        p.root.yaw += yaw;
        Wardrobe w;
        w.draw(c, rig, p, {82,111,1.,CatCoat::Black,true,{0,0,side,side}},d,1320,1,burst,false);
        return std::vector<uint32_t>(c.pixels(), c.pixels() + side * side);
    };
    constexpr int count[] = {18,7,3,3,5,9,5,3};
    auto front = render({},0.), sideView = render({},-80.*DEG);
    auto rear = render({},145.*DEG);
    for (int slot = 0; slot < 8; ++slot) for (int variant = 0; variant < count[slot]; ++variant) {
        Dress d;
        d.gear[slot] = slot == 0 && variant >= 10 ? 180 + variant - 10 : 100 + 10 * slot + variant;
        // A cape on the far shoulder may be fully occluded. Require a visible
        // back panel on every cape and keep the original front/side checks elsewhere.
        const bool cape = d.gear[slot] >= 160 && d.gear[slot] <= 162;
        if (cape ? render(d,145.*DEG) == rear : (render(d,0.) == front && render(d,-80.*DEG) == sideView))
            throw std::runtime_error("Invisible accessory " + std::to_string(d.gear[slot]));
    }
    std::vector<std::vector<uint32_t>> portraits;
    for (int id : {106, 107, 108, 109, 144, 153, 154, 155, 156, 157, 158, 163, 164,
                   180, 181, 182, 183, 184, 185, 186, 187}) {
        const int slot = id >= 180 ? 0 : id / 10 - 10;
        Dress d;
        d.gear[slot] = id;
        auto original = render(d,0.);
        check(std::find(portraits.begin(), portraits.end(), original) == portraits.end(), "Duplicate outfit");
        portraits.push_back(original);
        if (id == 106 || id == 164 || id == 180) for (double a : {-90., 90.})
            check(render(d,a*DEG) != render({},a*DEG), "Headwear lost at profile");
        d.colors[slot] = 0xe87f36;
        check(render(d,0.) != original, "Outfit ignores custom color");
    }
    std::vector<std::vector<uint32_t>> effects;
    for (int id = 1; id <= 12; ++id) {
        Dress d; d.hero = id;
        auto normal = render(d,0.);
        check(normal != front && normal != render(d,0.,true), "Inactive hero or missing response");
        check(std::find(effects.begin(),effects.end(),normal) == effects.end(), "Duplicate hero");
        effects.push_back(normal);
        d.reduceFlash = true;
        check(render(d,0.) == render(d,0.,true), "Reduced motion still flashes");
        d.reduceFlash = false; d.lowPower = true;
        check(render(d,0.) == render(d,0.,true), "Low power still flashes");
        d.strength = 0;
        check(render(d,0.,true) == front, "Zero intensity still draws effects");
    }
}

void checkGuestTransitions() {
    constexpr int side = 160;
    std::vector<uint8_t> pixels(side * side * 4);
    const Sprite out{pixels.data(), side, side * 4};
    Engine scene(960, 640);
    auto render = [&](int slot, int arrival, int ms, cat::ClipId clip, int coat = 14) {
        scene.guest(coat, static_cast<int>(clip), .37f, .54f, out, slot, arrival, ms);
        return pixels;
    };
    using enum cat::ClipId;
    const auto walk = render(0, 50, 1000, Walk);
    const auto sit = render(1, 60, 1000, Sit);
    const auto sleep = render(2, 70, 1000, Sleep);
    check(walk != sit && sit != sleep, "Visitor reference poses missing");
    check(render(0, 50, 1016, Sit) == walk, "Jumped into sit on the first frame");
    const auto middle = render(0, 50, 1116, Sit);
    check(middle != walk && middle != sit, "Missing intermediate visitor pose");
    check(render(1, 60, 1116, Sleep) == sit, "Visitor slots shared transition history");
    check(render(0, 50, 1130, Run) == middle, "Interrupted sit snapped back to its clip");
    check(render(1, 60, 1516, Sleep) == sleep, "Visitor did not finish lying down");
    check(render(0, 250, 1530, Sleep) == sleep, "Reused pose on a new visit by the same coat");
    const auto other = render(3, 40, 1550, Walk, 2);
    check(render(0, 250, 1550, Walk, 2) == other, "Reused pose after switching coat");
}

void checkPhotoCoats() {
    constexpr int side = 280;
    std::vector<uint8_t> pixels(side*side*4), guest(pixels.size()), toy(pixels.size());
    Sprite out{pixels.data(),side,4*side}, other{guest.data(),side,4*side}, toyOut{toy.data(),side,4*side};
    Engine host(400,600), second(400,600);
    for (auto* e : {&host, &second}) { e->configure(2,100,0,true); e->preview(3,0,false,.38); }
    auto frame = [&](Engine& e){ e.frame(1500,.016,out,toyOut); return pixels; };
    const auto base = frame(host);
    host.guest(2,3,.38f,0,other,0,1000,1500);
    const auto visitor = guest;
    std::vector<uint8_t> file(cat::PhotoCoat::Bytes);
    constexpr uint8_t header[] = {'C','A','T','U','V','1','0','1',128,1,0,1,44,219,186,251,187,52};
    std::copy(std::begin(header), std::end(header), file.begin());
    for(size_t i=32;i<file.size();i+=3) {file[i]=42;file[i+1]=165;file[i+2]=184;}
    check(host.setPhoto(file.data(),file.size()),"Valid atlas rejected");
    const auto custom = frame(host);
    check(custom != base && frame(second) == base,"Photo leaked across surfaces or was ignored");
    int teal=0;
    for (size_t i=0;i<pixels.size();i+=4) teal += custom[i]==42 && custom[i+1]==165 && custom[i+2]==184;
    check(teal > 180, "Atlas did not color the cat");
    host.guest(2,3,.38f,0,other,0,1000,1600);
    check(guest == visitor, "Visitor inherited the host atlas");
    const float proportions[] = {1, 1, 1, 1, 1};
    int style[25]{};
    host.customizeGuest(1, style, proportions, file.data(), file.size());
    style[0] = 101;
    style[22] = 0x8ead24;
    host.customizeGuest(2, style, proportions, nullptr, 0);
    auto drawGuest = [&](int slot, int coat) {
        host.guest(coat,3,.38f,0,other,slot,1000,1600);
        return guest;
    };
    const auto dressed = drawGuest(2, 2);
    check(dressed != visitor && drawGuest(0, 2) == visitor, "Visitor outfit not isolated");
    const auto photoCat = drawGuest(1, 2);
    check(photoCat != visitor && photoCat != dressed, "Photo visitor lost its coat");
    std::fill_n(file.begin()+12, 3, 0);
    int plain[25]{};
    host.customizeGuest(3, plain, proportions, file.data(), file.size());
    std::copy_n(header+12, 3, file.begin()+12);
    for (int coat=0; coat<18; ++coat) {
        const auto stock = drawGuest(0, coat);
        const auto textured = drawGuest(1, coat);
        int fur = 0, silhouette = 0;
        for (size_t i=0; i<textured.size(); i+=4) {
            fur += textured[i]==42 && textured[i+1]==165 && textured[i+2]==184;
            silhouette += (stock[i+3]>180) != (textured[i+3]>180);
        }
        check(fur>180 && stock!=textured, "Visitor did not use the photo coat");
        // Test iris response after antialiasing, even if no pixel is fully inside the iris.
        check(drawGuest(3, coat)!=textured, "Left iris from the atlas was ignored");
        if (coat>=10) {
            check(textured!=photoCat, "Non-cat visitor lost its face");
            check(silhouette<20, "A photo changed the animal's body shape");
        }
        second.configure(coat,100,0,true);
        const auto normal = frame(second);
        check(second.setPhoto(file.data(),file.size()) && frame(second)!=normal, "Host photo not applied");
        second.setPhoto(nullptr,0);
    }
    host.customizeGuest(1, nullptr, nullptr, nullptr, 0);
    check(drawGuest(1,2)==visitor && drawGuest(2,2)==dressed && frame(host)==custom, "Reset crossed visitor slots");
    file[31]=99;
    check(!host.setPhoto(file.data(),file.size()) && !host.setPhoto(file.data(),file.size()-1),"Bad header accepted");
    check(frame(host)==custom,"Failed import discarded previous cat");
    host.setPhoto(nullptr,0);
    check(frame(host)==base,"Stock coat was not restored");
}

void checkVisitorsAndStyle() {
    Engine e(360, 640);
    constexpr int side = 320, small = 160;
    std::vector<uint8_t> body(side * side * 4), guest(small * small * 4), toy(side * side * 4);
    const Sprite bodySprite{body.data(), side, side * 4}, guestSprite{guest.data(), small, small * 4},
                 toySprite{toy.data(), side, side * 4};
    e.configure(16, 100, 0, true);
    e.preview(3, 0, false, .35);
    const auto plain = e.frame(1000, .016, bodySprite, toySprite);
    const auto original = body;
    for (int coat = 0; coat < 18; ++coat) {
        for (int clip : {1, 2, 3, 6, 10, 14}) {
            e.guest(coat, clip, .39f, .45f, guestSprite, 0, 1000 + clip, 1500);
            int solid = 0;
            for (size_t i = 3; i < guest.size(); i += 4) solid += guest[i] >= 115;
            check(solid > 120 && solid < small * small / 2, "Empty or corrupt visitor bitmap");
            check(guest[3] == 0 && guest.back() == 0, "Uncleared visitor background");
        }
    }
    const auto again = e.frame(2000, .016, bodySprite, toySprite);
    check(original == body && plain == again, "Visitor changed paused host pixels or hit bounds");
    const float sizes[] = {1, 1, 1, 1, 1};
    int options[25]{};
    options[0] = 100;
    options[8] = 0x2288e2;
    e.customize(options, sizes, nullptr, 0, nullptr, 0, false, false);
    e.frame(2200, .016, bodySprite, toySprite);
    check(original != body, "Wardrobe not connected to engine");
    e.preview(-1, 0, true);
    e.call();
    int calls = 0;
    for (int i = 0; i < 50; ++i) calls += e.frame(2300 + i * 20, .02, bodySprite, toySprite)[11] == 4;
    check(calls == 1, "Host calling a friend should vocalize once");
    for (int id = 4; id <= 11; ++id) {
        e.configure(10, 100, id, true);
        e.input(Action::Move, 160, 180, 1000 * id);
        const auto frame = e.frame(1000 * id + 20, .02, bodySprite, toySprite);
        check(frame[4] > 0 && std::isfinite(frame[2]) && std::isfinite(frame[3]), "Missing physical toy");
        check(std::any_of(toy.begin(), toy.end(), [](auto b) { return b != 0; }), "No physical toy pixels");
        e.input(Action::BeginYarn, 160, 180, 1000 * id + 35);
        check(e.frame(1000 * id + 40, .02, bodySprite, toySprite)[11] == 3, "Long press must retain yarn priority");
        e.input(Action::Cancel, 0, 0, 1000 * id + 60);
    }
}

#ifndef TOUCHCAT_NO_PNG
// Same fixed poses, camera, DPI and filenames as upstream runRenderSamples.
void exportSamples() {
    using cat::CatCoat;
    using cat::ClipId;
    struct Sample { const char* name; CatCoat coat; ClipId clip; double phase, degrees; };
    const Sample samples[] = {
        {"01_black_idle.png", CatCoat::Black, ClipId::Idle, 0, -45},
        {"03_black_paw.png", CatCoat::Black, ClipId::PawLeft, 0.42, -45},
        {"08_orange_idle.png", CatCoat::Orange, ClipId::Idle, 0.15, -45},
        {"09_orange_yarn.png", CatCoat::Orange, ClipId::Stretch, 0.25, -45},
        {"10_calico_frontL.png", CatCoat::Calico, ClipId::Idle, 0, -45},
        {"13_calico_sleep.png", CatCoat::Calico, ClipId::Sleep, 0.35, -45},
        {"16_jianzhou_front.png", CatCoat::Jianzhou, ClipId::Idle, 0, 0},
        {"20_jianzhou_meow.png", CatCoat::Jianzhou, ClipId::Meow, 0.35, -20},
        {"21_maodie_idle.png", CatCoat::MaoDie, ClipId::Idle, .1, -30},
        {"22_maodie_hiss.png", CatCoat::MaoDie, ClipId::Meow, .4, 0},
        {"23_melon_walk.png", CatCoat::Melon, ClipId::Walk, .36, 45},
        {"24_melon_blep.png", CatCoat::Melon, ClipId::Meow, .42, 0},
        {"25_golden.png", CatCoat::Golden, ClipId::Idle, .12, -35},
        {"26_siamese.png", CatCoat::Siamese, ClipId::Sit, .35, 30},
        {"27_tuxedo.png", CatCoat::Tuxedo, ClipId::PawLeft, .42, -30},
        {"28_smoke.png", CatCoat::Smoke, ClipId::Walk, .25, 30},
        {"29_knead.png", CatCoat::Calico, ClipId::Knead, .35, -30},
        {"30_catch.png", CatCoat::Calico, ClipId::CatchBug, .5, -30},
        {"31_yawn.png", CatCoat::Calico, ClipId::Yawn, .5, -30},
    };
    std::filesystem::create_directories("samples");
    cat::CatRig rig;
    cat::Canvas2D canvas;
    canvas.resize(450, 450);
    std::vector<uint8_t> pixels(450 * 450 * 4);
    for (const auto& sample : samples) {
        const double yaw = sample.degrees * cat::DEG;
        auto pose = cat::CatClips::instance().eval(sample.clip, sample.phase, yaw);
        pose.root.yaw += yaw;
        canvas.resetState();
        canvas.clear();
        canvas.scale(1.5, 1.5);
        rig.draw(canvas, pose, {150, 190, 1, sample.coat, true, {0, 0, 300, 300}});
        if (sample.clip == ClipId::Stretch) {
            cat::YarnBall ball;
            ball.beginAt(120, 200, 300, 300, 1);
            ball.carry(110, ball.z + 5, 0.016);
            ball.step(0.016, true);
            ball.draw(canvas);
        }
        auto bounds = copySprite<true>(canvas, {pixels.data(), 450, 1800});
        check(bounds.right > bounds.left && bounds.bottom > bounds.top, "Empty sample");
        for (size_t i = 0; i < pixels.size(); i += 4) {
            int a = pixels[i + 3];
            if (a > 0 && a < 255) {
                for (int c = 0; c < 3; ++c) pixels[i+c] = std::min(255, (pixels[i+c] * 255 + a / 2) / a);
            }
        }
        png_image png{};
        png.version = PNG_IMAGE_VERSION;
        png.width = png.height = 450;
        png.format = PNG_FORMAT_RGBA;
        const auto name = std::string("samples/") + sample.name;
        check(png_image_write_to_file(&png, name.c_str(), 0, pixels.data(), 0, nullptr), png.message);
    }
}
#endif

} // namespace

int main() {
    try {
        checkPixels();
        checkClips();
        checkContinuousDrag();
        checkGuidedDrag();
        checkRestAfterGuide();
        checkGuestTransitions();
        checkEngine();
#ifndef TOUCHCAT_NO_PNG
        exportSamples();
#endif
        checkStudio();
        checkWardrobe();
        checkPhotoCoats();
        checkVisitorsAndStyle();
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return 1;
    }
}
