// SPDX-License-Identifier: MIT
#include "play.h"
#include "../cat_controller.h"
#include "../ink.h"

namespace cat::play {

void Playground::configure(int toy, const int* options, size_t count) {
    if (toy != toy_) { cancel(); toy_ = toy; }
    if (!options) return;
    automatic_ = count < 1 || options[0] != 0;
    energy_ = count < 2 ? 1. : std::clamp(options[1], 50, 150) / 100.;
    if (!automatic_ && driven_) cancel();
}

void Playground::cancel() {
    held_ = shown_ = moving_ = driven_ = false;
    last_ = released_ = next_ = chase_ = playUntil_ = -1.;
    vx_ = vy_ = turn_ = 0.;
}

void Playground::touch(double x, double y, double now, bool tap) {
    const double dt = (now - last_) * .001;
    if (!held_ || dt > .13) vx_ = vy_ = 0.;
    else if (dt > 0.) {
        const double alpha = 1. - std::exp(-dt * 27.);
        vx_ += ((x - x_) / dt - vx_) * alpha;
        vy_ += ((y - y_) / dt - vy_) * alpha;
    }
    x_ = x; y_ = y; last_ = now;
    driven_ = false; held_ = shown_ = true; next_ = -1.;
    if (tap) release(now, 1.);
}

void Playground::release(double now, double force) {
    if (!held_) return;
    held_ = false; released_ = now;
    if (now - last_ > 120.) vx_ = vy_ = 0.;
    const double speed = std::hypot(vx_, vy_);
    const double gain = std::min(1., 760. / std::max(1., speed)) * force;
    vx_ *= gain; vy_ *= gain;
    if (speed < 30.) {
        vx_ = (toy_ == Disc ? 340. : toy_ == Mouse ? 185. : toy_ == Box ? 0. : 70.) * force;
        vy_ = (toy_ == Ball ? -280. : toy_ == Fish ? -170. : toy_ == Bubble ? -72. : -30.) * force;
    }
}

bool Playground::update(CatController& pet, double now, double dt, double width, double height, double scale, bool idle) {
    if (toy_ < Mouse || toy_ > Box) return false;
    const double pad = std::min({19.*scale, width*.45, height*.45});
    const double right = width-pad, floor = height-pad;
    if (driven_ && (!idle || !automatic_)) cancel();
    if (!held_ && shown_ && now - released_ > (toy_ == Bubble ? 2300. : 8000.)) {
        shown_ = driven_ = false;
    }
    if (automatic_ && idle && !held_) {
        if (next_ < 0) next_ = now + 5500./energy_;
        if (now >= next_) {
            const double dir = std::sin(now*.00091) > 0 ? 1. : -1.;
            touch(width * (.5-.28*dir), height*(toy_ == Bubble ? .77 : .43), now, false);
            vx_ = dir * (toy_ == Box ? 55. : 235.); vy_ = -65.;
            release(now, energy_);
            // Allow at least one full paw stroke before the bubble starts to burst at 2.11 s.
            driven_ = true; chase_ = now; playUntil_ = now + (toy_ == Bubble ? 2050. : 2700.);
            next_ = now + 16000./energy_;
        }
    } else next_ = -1.;
    if (!shown_) { moving_ = false; return false; }

    const double age = (now - released_) * .001;
    // Integrate in short steps so a slow wallpaper frame cannot tunnel through the floor.
    const int n = std::max(1, int(std::ceil(dt * 120.)));
    const double h = dt/n;
    for (int i = 0; !held_ && i < n; ++i) {
        const double t = age - (n-i-1)*h;
        const double oldX = x_;
        double gravity = 0., drag = 1.6, bounce = .48;
        switch (toy_) {
        case Mouse:
            if (t < 2.9) {
                vx_ += (std::copysign(182.*energy_, vx_) - vx_) * h*9.;
                vy_ += (92.*std::sin(7.8*t) - vy_) * h*14.;
            }
            drag = t < 2.9 ? .6 : 6.; break;
        case Feather:
            gravity = 148.; drag = 2.9; bounce = .08;
            if (y_ < floor-.2) vx_ += std::sin(t*5.)*385.*h;
            turn_ = .7*std::sin(t*5.); break;
        case Fish:
            gravity = 760.; drag = 1.9; bounce = .32;
            if (y_ >= floor-.01 && t < 2.5 && std::abs(vy_) < 95.) {
                vy_ = -182.*energy_; vx_ = std::sin(t*11.)*145.;
            }
            turn_ = std::clamp(vy_/400., -.6, .6); break;
        case Ball: gravity = 900.; bounce = .8; drag = .35; break;
        case Butterfly:
            drag = 2.4;
            if (t < 4.5) {
                vx_ += h*430.*std::sin(4.*t); vy_ += h*(465.*std::cos(5.*t) - 24.);
            }
            turn_ = std::clamp(vx_*.004, -.55, .55); break;
        case Bubble:
            drag = 3.5; gravity = -265.; vx_ += h*136.*std::cos(t*4.); break;
        case Disc: drag = 1.14; bounce = .7; turn_ += h*std::hypot(vx_,vy_)*.055; break;
        case Box: gravity = 960.; drag = 4.6; bounce = .08; break;
        }
        const double damp = std::exp(-drag*h);
        vx_ *= damp; vy_ = (vy_+gravity*h)*damp;
        x_ += vx_*h; y_ += vy_*h;
        if (x_ < pad || x_ > right) vx_ *= -bounce;
        if (y_ < pad || y_ > floor) {
            vy_ = std::abs(vy_) < 22. ? 0. : -vy_*bounce;
            if (y_ > floor && vy_ == 0.) vx_ *= std::exp(-3.*h);
        }
        x_ = std::clamp(x_,pad,right); y_ = std::clamp(y_,pad,floor);
        if (toy_ == Ball) turn_ += (x_ - oldX) / (14.*scale);
    }
    x_ = std::clamp(x_,pad,right); y_ = std::clamp(y_,pad,floor);
    moving_ = held_ || std::hypot(vx_,vy_) > 10. || toy_ == Bubble || (toy_ == Butterfly && age < 4.5);
    if (driven_ && now >= chase_ && now <= playUntil_) {
        if (now > playUntil_ - 430.) {
            pet.trigger(toy_ == Butterfly || toy_ == Bubble ? ClipId::CatchBug : ClipId::PawBoth);
            chase_ = playUntil_ + 1.;
        } else {
            pet.pointerMove(x_,y_,now);
            chase_ = now + 110.;
        }
    }
    return true;
}

void Playground::draw(Canvas2D& c, double cx, double cy, double scale, double now) const {
    Ink ink{c};
    constexpr uint32_t line=0x403343, white=0xfff5da;
    const double t = now*.001;
    c.save(); c.translate(cx,cy); c.scale(scale,scale);
    if (toy_ != Disc) c.rotate(turn_);
    switch (toy_) {
    case Mouse:
        if (vx_<0) c.scale(-1,1);
        ink.shape({{-10,3},{-20,5},{-25,-1},{-22,-6},{-18,-4}},0,0xab647c,2.4);
        ink.shape({{-3,-6},{-3,-16}},0,line,2.);
        for(int i:{-1,1}) ink.oval(-3+3*i,-16,3,2.6,0xeeb951,line);
        ink.oval(-1,1,14,9,0x8295b0,line); ink.oval(1,5,10,4,white);
        ink.oval(2,-7,5,5,0xfda4a4,line); ink.oval(8,-1,1.8,2,line); ink.oval(14,2,2.7,2.5,0xbc5872,line);
        for(int i:{-1,1}) ink.oval(i*7,9,4,3,0x474158,line);
        break;
    case Feather:
        ink.shape({{-10,13},{-10,-4},{-4,-16},{10,-23},{13,-12},{10,-4},{4,-2},{9,-1},{3,7}},0x2c9d9f,line);
        ink.shape({{-9,10},{-2,-8},{9,-21},{1,-6}},0x9bf1da);
        ink.shape({{-13,21},{1,-6},{8,-15}},0,white,2.); ink.oval(-10,15,4,4,0xde684c,line); break;
    case Fish:
        if(vx_<0) c.scale(-1,1);
        ink.shape({{-8,0},{-21,-9},{-18,0},{-21,10}},0xe28557,line);
        ink.shape({{-6,-7},{-2,-14},{6,-8}},0xd95c50,line);
        ink.oval(2,0,15,10,0xf59258,line); ink.oval(5,5,9,4,white);
        ink.shape({{-4,-8},{-2,0},{-4,8}},0,white,3.); ink.oval(10,-2,2.3,2.3,line);
        ink.shape({{14,2},{17,1}},0,line); break;
    case Ball:
        ink.oval(0,0,14,14,0xe5524b,line); ink.oval(0,0,14,6,0xffc64e,line,-.5);
        ink.star(1,0,5.8,0x246587); ink.oval(-6,-8,4,2,white,0,-.42); break;
    case Butterfly: {
        const double spread = .74+.26*std::sin(t*23.);
        for(int i:{-1,1}) {
            ink.shape({{0,-6},{i*5.,-15}},0,line); ink.oval(i*5,-15,1.4,1.4,line);
            ink.oval(i*9*spread,6,7*spread,7,0xcd648f,line);
            ink.oval(i*10*spread,-5,9*spread,12,0x604f9d,line,.73*i);
            ink.oval(i*12*spread,-8,4*spread,6,0xdab1fb,0,.7*i); ink.oval(i*9*spread,7,3,2,0xffd18f);
        }
        ink.oval(0,0,2.7,9,line); break;
    }
    case Bubble: {
        const double pop = held_ ? 0. : std::clamp((now-released_-2110.)/190.,0.,1.);
        if(pop == 0.) {
            c.save(); c.setGlobalAlpha(.34); ink.oval(0,0,17,17,0x73dbff); c.restore();
            ink.oval(0,0,17,17,0,0x58b4d8,0,1.8); ink.oval(-6,-10,6,2.7,0xffffff,0,-.56);
            ink.oval(-11,-4,1.7,1.7,0xffffff); ink.oval(7,11,5,1.8,0xffc7fc,0,-.55);
        } else for(int i=0;i<8;++i) {
            double a=i*Ink::turn/8,r=17.+pop*13.; ink.oval(r*std::sin(a),r*std::cos(a),2.4,2.4,0x8bddfb,white);
        }
        break;
    }
    case Disc:
        c.rotate(-.17); ink.oval(0,2,22,9,0xb74738,line); ink.oval(0,-1,22,8,0xff7e45,line);
        ink.oval(0,-1,16,5,0x298790,white); ink.star(10*std::cos(turn_),-1+2.5*std::sin(turn_),3.5,white,5,turn_); break;
    case Box:
        ink.shape({{-17,-6},{-5,-14},{17,-8},{6,0}},0x794135,line);
        ink.shape({{-17,-6},{-17,11},{6,17},{17,10},{17,-8},{6,0}},0xd9944e,line);
        ink.shape({{6,0},{6,17},{17,10},{17,-8}},0xba6b3e,line);
        ink.shape({{-17,-6},{-23,0},{0,6},{6,0}},0xf7ca86,line);
        ink.shape({{6,0},{11,6},{22,-3},{17,-8}},0xf7ca86,line);
        ink.oval(-5,10,3,2,line); for(int i=-1;i<=1;++i) ink.oval(-5+i*3,6+std::abs(i),1.1,1.3,line);
        break;
    }
    c.restore();
}
} // namespace cat::play
