#include "engine.h"

#include <png.h>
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
    static_assert(static_cast<int>(cat::ClipId::Count) == 21);
    for (int i = 0; i < 21; ++i) {
        const auto clip = static_cast<cat::ClipId>(i);
        check(clips.meta(clip).duration > 0, "Missing animation duration");
        for (int j = 0; j <= 40; ++j) {
            std::array<double, cat::CatPose::TOTAL_FIELDS> values{};
            clips.eval(clip, j / 40.0).packAll(values.data());
            for (double v : values) check(std::isfinite(v), "Invalid pose");
        }
    }
    cat::CatController c(80, 90);
    c.press(cat::PawSide::Left, 80, 90, 1000);
    check(std::string_view(c.update(0.016, 1016).state) == "pawLeft", "Tap did not raise a paw");
    c.press(cat::PawSide::Right, 80, 90, 1100);
    c.press(cat::PawSide::Both, 80, 90, 1200);
    bool meow = false;
    for (int j = 0; j < 40; ++j) meow |= c.update(0.016, 1216 + j * 16).pose.fx.meow > 0.1;
    check(meow, "No MEOW after triple tap");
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

void checkEngine() {
    Engine engine(400, 600);
    engine.configure(1, 1, 2, false);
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
    check(moving[4] == 1 && moving[5] == 0 && moving[6] == 1 && moving[2] == 245, "Laser position");
    const int core = (side / 2 * side + side / 2 + 1) * 4;
    check(toyPixels[core] > 200 && toyPixels[core + 2] < 100, "Laser must be red");
    for (int i = 0; i < 24; ++i) moving = tick();
    check(moving[0] > start[0] + 70 && moving[0] + moving[9] <= 400, "Chase trajectory");
    engine.input(Action::Release, 0, 0, now);
    check(tick()[4] == 0, "Pointer remained visible after release");

    engine.configure(2, 1, 1, true);
    engine.input(Action::Move, 150, 250, now);
    tick();
    const auto stationary = toyPixels;
    engine.input(Action::Move, 230, 250, now);
    tick();
    check(toyPixels == stationary, "Static wand bent");
    engine.configure(2, 1, 0, true);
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
    check(rolling[4] == 1 && rolling[2] > held[2], "No yarn inertia");
    check(std::abs(tick(602)[4] - 0.5) < 0.01 && tick(250)[4] == 0, "Yarn fade duration");
    engine.input(Action::BeginYarn, 100, 100, now);
    engine.input(Action::Cancel, 0, 0, now);
    check(tick()[4] == 0, "Cancel must not throw yarn");
    engine.input(Action::BeginYarn, 100, 100, now);
    engine.input(Action::Release, 0, 0, now);
    check(tick(160)[2] > 100 - 120 + 10, "Stationary yarn must roll away from the paws");

    cat::YarnBall ball;
    ball.beginAt(340, 250, 400, 600, 1);
    ball.carry(360, ball.z, 0.016);
    ball.releaseVelocity();
    for (int i = 0; i < 8; ++i) ball.step(0.016, false);
    check(ball.vx < 0 && ball.x <= ball.bx1, "Missing wall bounce");
}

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

} // namespace

int main() {
    try {
        checkPixels();
        checkClips();
        checkEngine();
        exportSamples();
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return 1;
    }
}
