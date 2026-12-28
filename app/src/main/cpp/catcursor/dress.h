// SPDX-License-Identifier: MIT
#pragma once
#include "cat_rig.h"
#include "ink.h"
#include <array>

namespace cat {

struct Dress {
    std::array<int, 8> gear{};
    std::array<uint32_t, 8> colors{};
    int hero = 0;
    double strength = .7;
    int cooldownMs = 800;
    bool reduceFlash = false, lowPower = false;
    uint32_t heroColor = 0;
    double trail = 1;
};

class Wardrobe {
    using Rig = CatRig::SolvedRig;
    using Vec = CatRig::Vec3;
    static constexpr uint32_t cream = 0xfff4d6, dark = 0x432f38, gold = 0xffcc63;
    static void hat(Ink ink, int id, uint32_t cloth);
    static void lenses(Ink ink, const Rig& r, const CatRig& rig, int id, uint32_t color);
    static void neck(Ink ink, const Dress& outfit, double sway);
    static void tail(Ink ink, int id, uint32_t color, double sway);
    static void clothes(Ink ink, const Rig& r, CatRig& rig, const Dress& outfit, double sway);
    void particles(Ink ink, const Dress& outfit, double now, bool burst, bool fast);
    double lastBurst_ = -100000;
public:
    void draw(Canvas2D& c, CatRig& rig, const CatPose& pose, CatRig::DrawOpts o,
              const Dress& outfit, double now, int, bool burst, bool fast) {
        o.replaceHat = outfit.gear[0] != 0;
        Ink ink{c};
        const double sway = std::sin(now * .005) * (fast ? 1. : .38);
        if (outfit.hero && outfit.strength > 0) {
            c.save(); c.translate(o.x, o.y); c.scale(o.scale,o.scale);
            particles(ink,outfit,now,burst,fast);
            c.restore();
        }
        rig.draw(c, pose, o);
        if (std::none_of(outfit.gear.begin(),outfit.gear.end(),[](int id){return id>0;})) return;
        const auto& r = rig.anchors_;
        const auto& slot = outfit.gear;
        const auto& colors = outfit.colors;
        c.save(); c.translate(o.x, o.y); c.scale(o.scale,o.scale);
        auto at = [&](Vec point, Vec axis, bool align, double size) {
            auto p = CatRig::project(point), v = CatRig::project(axis);
            c.save(); c.translate(p.x,p.y);
            if (align) c.rotate(std::atan2(v.x,-v.y));
            c.scale(size,size);
        };
        auto visible = [&](Vec v, double tolerance) {
            auto p = CatRig::project(v);
            return rig.depthAt(p.x,p.y,0) < p.depth + tolerance;
        };
        if (slot[5] || slot[6]) clothes(ink,r,rig,outfit,sway);
        if (slot[7] && visible(r.tail[12], r.radius(12)+2.)) {
            at(r.tail[12],r.back,false,1);
            tail(ink,slot[7],colors[7],sway); c.restore();
        }
        if (slot[2] || slot[3] || slot[4]) {
            auto front = CatRig::add(r.chest,r.F.dir({0,0,1}),15.);
            front = CatRig::add(front,r.F.dir({0,1,0}),-4.);
            const double facing = CatRig::project(r.F.dir({0,0,1})).depth;
            if (visible(front,13.) && facing > -.12) {
                at(front,r.F.dir({0,1,0}),true,1.);
                c.scale(.52+.48*std::max(facing,0.),1.);
                neck(ink,outfit,sway); c.restore();
            }
        }
        if (slot[1]) lenses(ink,r,rig,slot[1],colors[1]);
        if (slot[0] && visible(r.hp(0,20,0), 14. * o.headScale)) {
            at(r.hp(0,17,1.5),r.hy,true,CatRig::vlen(r.hx)/.8);
            hat(ink,slot[0],colors[0]); c.restore();
        }
        c.restore();
    }
};

inline void Wardrobe::hat(Ink ink, int id, uint32_t cloth) {
    auto& c=ink.c;
    if (id < 100 || id > 105) return;
    constexpr uint32_t fabric[] = {0xc86140,0x374782,0x8cc0ce,0x394360,0x398062,0xf7b655};
    if (!cloth) cloth=fabric[id-100];
    if (id == 103) {
        ink.oval(0,-1,11,5,cloth,dark);
        ink.shape({{-18,-8},{1,-14},{18,-8},{0,-2}},cloth,dark);
        ink.shape({{0,-8},{13,-6},{14,3}},0,gold,1.4);
        ink.oval(14,4,1.6,3,gold);
    } else if (id == 105) {
        ink.shape({{-10,2},{-14,-11},{-6,-7},{0,-16},{6,-7},{14,-11},{10,2},{0,4}},cloth,0x8b5131);
        ink.oval(0,-3,2.3,3.1,0xb64750,cream);
        for(double a:{-1.,1.}) ink.oval(a*14,-11,2,2,gold,0x8b5131);
        ink.oval(0,-16,1.8,1.8,gold);
    } else if (id == 104) {
        c.rotate(-.24);
        ink.oval(0,-1,11,4,dark);
        ink.oval(-1,-5,15,8,cloth,dark);
        ink.oval(0,-13,2.3,2.5,cloth,dark);
        for(int x=-1;x<2;++x) ink.oval(5*x,-5,1.9,2.1,0xc9de9b);
    } else {
        ink.oval(0,-4,13,10,cloth,dark);
        if (id == 100) {
            for(int x=-2;x<=2;++x) ink.shape({{4.*x,-9},{4.*x+1,-6},{4.*x,-3}},0,cream,.95);
            ink.oval(0,-14,3.6,3.6,cream,dark);
        } else if (id == 101) {
            ink.star(0,-7,4.7,gold);
            for(double x:{-8.,8.}) ink.star(x,-6,2,cream,4);
        } else {
            for(double x:{-8.,0.,8.}) ink.oval(x,-6,1.3,2.5,cream,0,.32);
        }
        ink.oval(0,1,id == 102 ? 18 : 14,3,cloth,dark);
        ink.shape({{-8,1},{0,2.1},{8,1}},0,cream,.9);
    }
}

inline void Wardrobe::lenses(Ink ink, const Rig& r, const CatRig& rig, int id, uint32_t color) {
    if (id < 110 || id > 113) return;
    constexpr uint32_t frame[] = {0x91592c,0x226786,0x762e52,0x597d55};
    if (!color) color=frame[id-110];
    auto& c = ink.c;
    const double scale = CatRig::vlen(r.hx) / .8;
    const auto axis = CatRig::project(r.hx);
    const auto face = CatRig::project(r.hz);
    if (face.depth < -.08) return;
    auto bridge = rig.makeDecal(r,0,.18).eval(0,0);
    auto left = rig.makeDecal(r,-.51,.17).eval(0,0);
    auto right = rig.makeDecal(r,.51,.17).eval(0,0);
    if (left.ok && right.ok && bridge.ok) {
        ink.shape({{left.u*.32+bridge.u*.68,left.v*.32+bridge.v*.68}, {bridge.u,bridge.v-scale*1.4},
            {right.u*.32+bridge.u*.68,right.v*.32+bridge.v*.68}},0,color,scale*1.7);
    }
    for (int s : {-1,1}) {
        const auto& eye = s<0 ? left : right;
        if (!eye.ok || eye.f < .12) continue;
        c.save(); c.translate(eye.u,eye.v); c.rotate(std::atan2(axis.y,axis.x));
        double factor = scale*std::clamp(.64+.36*r.eyeScale,.81,1.15);
        c.scale(factor*std::clamp(eye.f+.32,.51,1.),factor);
        double height = id==112 ? 5.1 : 7.6;
        if (id==111 || id==112) {
            c.save(); c.setGlobalAlpha(c.globalAlpha()*(id==112?.86:.36));
            ink.oval(0,0,8.3,height,id==112?0x271d38:0x89dedc); c.restore();
            ink.shape({{-4.,-1.},{-1.,-3.4}},0,cream,1.25);
        }
        ink.oval(0,0,8.3,height,0,color,0,id==111?2.4:1.48);
        if (id==113) {
            for(int j=0;j<5;++j) ink.oval(7*s+2.4*std::cos(j*Ink::turn/5),-5+2.4*std::sin(j*Ink::turn/5),1.56,1.56,0xffb9ba);
            ink.oval(7*s,-5,1.65,1.65,gold);
        }
        c.restore();
    }
}

inline void Wardrobe::neck(Ink ink, const Dress& d, double sway) {
    auto& c=ink.c;
    int scarf=d.gear[3], bow=d.gear[4], bell=d.gear[2];
    if (scarf) {
        uint32_t fill=d.colors[3] ? d.colors[3] : scarf==130?0xc5493d:scarf==131?0x5a91b3:0x388b83;
        auto drop=8.+3.*sway;
        ink.shape({{4,-2},{12,1},{drop+7,11},{drop+4,10},{drop+2,13}},fill,dark);
        c.beginPath(); c.moveTo(-15,-5); c.quadraticCurveTo(0,0,15,-5);
        c.lineTo(14,1); c.quadraticCurveTo(0,6,-14,1); c.closePath(); ink.paint(fill,dark);
        for(int i=-2;i<=2;++i) {
            double x=i*5., y=-.015*x*x;
            if (scarf==130) ink.shape({{x-1,y-1.7},{x+1,y+1.6}},0,cream,.92);
            if (scarf==131) ink.oval(x,y,2.,1.1,cream);
            if (scarf==132) ink.star(x,y,2.35,gold,4);
        }
    }
    if (bow) {
        uint32_t fill = d.colors[4]?d.colors[4]:bow==141?0xbf3d5b:bow==142?0xeda0a2:0x644a84;
        if (bow==143) {
            ink.oval(0,1,5.,5.,fill,dark); ink.oval(-1,1,3.2,3.2,gold);
            ink.oval(.6,-.2,2.8,2.8,fill);
        } else {
            for(double s : {-1.,1.}) {
                if (bow==141) ink.shape({{0,0},{6*s,1},{7*s,10},{4*s,8},{2*s,10}},fill,dark);
                if (bow==142) {
                    for(int k:{-1,1}) ink.oval(4*s,k*2.8,5,3.1,fill,dark,k*s*.48);
                } else ink.shape({{0,-1},{9*s,-5},{10*s,4},{2*s,2}},fill,dark);
            }
            ink.oval(0,0,3,3,fill,dark);
            if (bow==140) ink.star(0,0,3.2,gold);
        }
    }
    if (!bell) return;
    c.save(); c.rotate(sway*.28);
    const double y = bow ? 10. : 6.;
    if (!scarf && !bow) ink.shape({{-10,-3},{0,2},{10,-3}},0,0x9d3233,2.6);
    uint32_t metal=d.colors[2]?d.colors[2]:bell==122?0x4d5671:gold;
    ink.shape({{0,1},{0,y}},0,dark,1.6);
    ink.oval(0,y,4.2,4.1,metal,dark);
    if (bell==121) ink.star(0,y,3.6,0xac5624);
    else {
        ink.shape({{-3.8,y},{3.8,y}},0,dark,.95);
        ink.oval(0,y+2.1,1,1,bell==122?cream:dark);
        ink.oval(-1.4,y-1.9,1.1,.67,cream);
    }
    c.restore();
}

inline void Wardrobe::tail(Ink ink, int id, uint32_t color, double sway) {
    auto& c=ink.c;
    c.rotate(sway*.7);
    if (!color) color=id==170?0xbf414d:id==171?0xffc86e:0x4b986b;
    if (id==170) {
        for (double s : {-1.,1.}) {
            ink.shape({{0,0},{s*6,-5},{s*7,2}},color,dark);
            ink.shape({{0,0},{s*4,8}},0,color,2.3);
        }
        ink.oval(0,0,2.4,2.4,gold,dark);
    } else if (id==171) {
        for(int i=0;i<7;++i) ink.oval(4.4*std::cos(i*Ink::turn/7),4.4*std::sin(i*Ink::turn/7),2,2,color,dark,0,.65);
    } else {
        ink.oval(3,-4,3.3,6.4,color,dark,.67);
        ink.shape({{0,0},{5,-6}},0,cream,1.);
    }
}

inline void Wardrobe::clothes(Ink ink, const Rig& r, CatRig& rig, const Dress& d, double sway) {
    auto& c=ink.c;
    auto a=CatRig::project(r.chest), b=CatRig::project(r.pelvis);
    auto toward=CatRig::project(r.back);
    const double angle=std::atan2(b.y-a.y,b.x-a.x), length=std::hypot(b.y-a.y,b.x-a.x);
    const double up = std::cos(angle)*toward.y - std::sin(angle)*toward.x < 0 ? -1. : 1.;
    if (d.gear[5]) {
        // Only color the torso where it actually wins the depth test. This keeps
        // a raised paw in front of a vest through a roll, even with a large head.
        auto& mask = rig.coatMasks_[0];
        mask.assign(rig.FA_*rig.pA_,2.f);
        for(int y=0;y<rig.pA_;++y) for(int x=0;x<rig.FA_;++x) {
            auto i=y*rig.FA_+x;
            if (rig.partSDF_[0][i] > .1f) continue;
            const double u=rig.mq_+x*rig.uq_,v=rig.qV_+y*rig.uq_;
            if (rig.depthAt(u,v,1) > rig.depthAt(u,v,~1)+.2) continue;
            double t=(u-a.x)*std::cos(angle)+(v-a.y)*std::sin(angle);
            mask[i]=static_cast<float>(std::max({double(rig.partSDF_[0][i]),-7.-t,t-std::max(10.,.76*length)}));
        }
        rig.blurSDF(mask.data(),1,nullptr);
        rig.marchingSquares(mask.data(),0.,2,nullptr);
        if (rig.msContourCount_) {
            c.save(); rig.traceContours(c);
            uint32_t vest=d.colors[5]?d.colors[5]:d.gear[5]==150?0xe3a037:d.gear[5]==151?0x3182aa:0x67538b;
            ink.paint(vest); c.clip(); c.translate(a.x,a.y); c.rotate(angle);
            for(int i=-2;i<6;++i) {
                double x=i*8.;
                if(d.gear[5]==150) ink.shape({{x,-22},{x+4,22}},0,0xffda83,3.);
                if(d.gear[5]==151) for(double v:{-9.,0.,9.}) {
                    c.beginPath(); c.moveTo(x,v); c.quadraticCurveTo(x+4,v+5,x+8,v); ink.paint(0,cream,1.5);
                }
                if(d.gear[5]==152) for(double v:{-12.,0.,12.}) ink.star(x,v+(i%2)*4.,3.1,cream,4);
            }
            c.restore();
        }
    }
    if (!d.gear[6] || length<8 || toward.depth < -.43) return;
    auto shoulder=CatRig::lerpV(r.chest,r.pelvis,.3);
    auto start=CatRig::project(CatRig::add(shoulder,r.back,13.));
    if (rig.depthAt(start.x,start.y,1) > start.depth+10.) return;
    const double end=std::clamp(length*.8+11.,20.,48.);
    c.save(); c.translate(start.x,start.y); c.rotate(angle); c.scale(1.,up);
    uint32_t cloth=d.colors[6]?d.colors[6]:d.gear[6]==160?0x6898bc:d.gear[6]==161?0x4d406e:0xd94e42;
    double lift=5.+sway*4.;
    c.beginPath();c.moveTo(-2,0); c.quadraticCurveTo(end*.55,9,end,lift);
    c.quadraticCurveTo(end-4,-4,end+2,-10+sway*3);c.quadraticCurveTo(10,-13,-2,0);c.closePath();ink.paint(cloth,dark);
    for(double x : {.34,.6,.82}) {
        if (d.gear[6]==160) ink.oval(x*end,0,4.8,1.3,cream,0,-.5);
        if (d.gear[6]==161) ink.star(x*end,0,3.1,gold,4);
        if (d.gear[6]==162) ink.shape({{x*end-3,2},{x*end,-3},{x*end+3,2}},0,0xffc999,1.45);
    }
    c.restore();
}

inline void Wardrobe::particles(Ink ink, const Dress& outfit, double now, bool burst, bool fast) {
    constexpr uint32_t tones[]={0,0xe7ab27,0xf5683c,0x4ba7cb,0x65974e,0x635186,0xe89933};
    int id=outfit.hero;
    if(id<1 || id>6) return;
    auto& c=ink.c;
    uint32_t tone=outfit.heroColor ? outfit.heroColor : tones[id];
    const bool calm=outfit.reduceFlash || outfit.lowPower;
    if (now < lastBurst_) lastBurst_ = -10000.;
    if (!calm && (burst || fast) && now-lastBurst_ >= outfit.cooldownMs) lastBurst_=now;
    const double age=calm ? 1. : std::clamp((now-lastBurst_)/(620.*outfit.trail),0.,1.);
    const int count=calm?2:age<1 ? 9 : 3;
    for (int j=0; j<count; ++j) {
        double phase=Ink::turn*j/count + now*(calm?.00042:.0011);
        double t=age<1 ? age : .5+.5*std::sin(phase);
        double distance=age<1 ? 32+23*t : 38.;
        c.save(); c.translate(distance*std::cos(phase),-22.+distance*.72*std::sin(phase)-t*7.);
        c.setGlobalAlpha(c.globalAlpha()*outfit.strength*(calm?.56:age<1?1.-t*.8:.8));
        double scale=(calm?.78:1.)*(age<1?1.22-.36*t:.85);
        c.scale(scale,scale);
        if (id==1) ink.shape({{2,-8},{-4,1},{0,1},{-2,8},{5,-2},{1,-2}},tone,cream,.75);
        if (id==2) {
            c.beginPath(); c.moveTo(1,-8); c.bezierCurveTo(2,-2,8,2,2,6);
            c.bezierCurveTo(-5,8,-7,1,1,-8); c.closePath(); ink.paint(tone);
            ink.oval(0,3,1.9,3,gold);
        }
        if (id==3) { for(int i=0;i<3;++i) { c.rotate(Ink::turn/6); ink.shape({{0,-6},{0,6}},0,tone,1.65); } ink.oval(0,0,1.5,1.5,cream); }
        if (id==4) {ink.oval(0,0,3.5,6.8,tone,0,.64);ink.shape({{-4,5},{2,-3}},0,cream,.95);}
        if (id==5) {c.beginPath(); c.moveTo(4,-6);c.bezierCurveTo(-11,-6,-6,11,6,5); c.quadraticCurveTo(-2,4,4,-6); c.closePath();ink.paint(tone);}
        if (id==6) { ink.star(0,0,7.,tone,5,phase); ink.star(0,0,2.4,cream,5,phase); }
        c.restore();
    }
}

} // namespace cat
