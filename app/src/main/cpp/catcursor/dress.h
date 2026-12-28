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
    using Vec2 = CatRig::Proj2;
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
        if (slot[6] == 163 || slot[6] == 164) {
            // Wardrobe passes the actual rig transform here, instead of pinning
            // a full turnaround to a single screen-space illustration. Attach
            // both halves to their anatomical anchors and draw around the
            // existing face. The front shell never clips the eyes or muzzle.
            const auto anchor = [&](Vec p) { return CatRig::project(p); };
            const auto atPose = [&](Vec2 a, double angle) {
                c.translate(a.x, a.y); c.rotate(angle + sway * .12);
            };
            const auto main = colors[6] ? colors[6] : slot[6] == 163 ? 0x225769 : 0xa7c77a;
            const auto edge = slot[6] == 163 ? 0x112f45 : 0x486b4f;
            const auto light = slot[6] == 163 ? 0x6bb7b1 : 0xdbeba4;
            const auto belly = slot[6] == 163 ? 0x397b88 : 0xd7e89a;
            constexpr uint32_t sucker = 0xc5dbcb, bead = 0x5a8d62;
            const auto bodyTop = CatRig::project(r.chest), bodyBase = CatRig::project(r.pelvis);
            const auto bodyAngle = std::atan2(bodyBase.y - bodyTop.y, bodyBase.x - bodyTop.x) - PI * .5;
            const auto length = std::clamp(std::hypot(bodyBase.x - bodyTop.x, bodyBase.y - bodyTop.y), 18., 49.);
            const auto face = CatRig::project(r.hz).depth;
            const auto headAxis = CatRig::project(r.hx);
            const auto headAngle = std::atan2(headAxis.y, headAxis.x) - PI * .5;
            const auto sideScale = std::clamp(.65 + .35 * std::abs(face), .65, 1.);
            if (slot[6] == 163) {
                // Five surfacing arms: a crown array and two shorter side curls.
                // Each shares the coral base, and the smaller suction cups are
                // individually rotated along the opposing inside edge.
                const Vec roots[] = {r.hp(-17, 6, 5), r.hp(17, 7, 3), r.hp(-24, -4, 9),
                                     r.hp(23, -4, 10), r.hp(0, 16, -2)};
                for (int i = 0; i < 5; ++i) {
                    const bool frontal = i == 4;
                    const bool side = i < 2 || frontal;
                    const double s = i == 0 || i == 2 ? -1. : 1.;
                    const double pulse = std::sin(now * .0031 * (frontal ? .8 : 1.) + i * 1.77);
                    const double wave = std::sin(now * .0015 + i * .87);
                    const double longArm = side ? (frontal ? 23. : 27.) : 21.;
                    const auto base = anchor(roots[i]);
                    const auto radial = std::clamp(std::hypot(base.x - bodyTop.x, base.y - bodyTop.y), 8., 31.);
                    const auto armAngle = (side ? s * 1.04 : s * 1.78) + sway * .1 + pulse * .06;
                    const auto reach = radial + (side ? longArm : 15. + 4. * std::cos(face * PI));
                    if (side) {
                        c.save(); atPose(anchor(frontal ? CatRig::lerpV(r.chest,r.head,.36) : roots[i]), armAngle);
                        // A few trailing minor fronds sit low in the silhouette.
                        c.beginPath(); c.moveTo(-2,4); c.bezierCurveTo(9,-3,17+pulse*2,-2,reach*.78+wave*2,9+pulse*2);
                        c.bezierCurveTo(reach*.72+wave*3,3,14,-9+pulse,5+pulse*2,11); c.closePath();
                        ink.paint(0x276476,0x112f45,.86);
                        c.restore();
                    }
                    c.save(); atPose(anchor(frontal ? CatRig::lerpV(r.chest,r.head,.36) : roots[i]), armAngle);
                    c.beginPath(); c.moveTo(-1.8,-3.6);
                    c.bezierCurveTo(7.,-7.,reach*.6,-4.-wave,reach*.92,-10.+pulse*2.);
                    c.bezierCurveTo(reach-1.,-14.+pulse*2.,reach+6.,-12.+pulse*3.,reach+1.,-4.+pulse*2.);
                    c.bezierCurveTo(reach-5.,1.+pulse*2.,reach*.62,6-wave,0,3.6);
                    c.closePath(); ink.paint(main,edge,.98);
                    c.save(); c.clip();
                    ink.shape({{-2,-2.4},{8,-3.3},{reach*.68,-1.2},{reach,-5.+pulse}},0,light,.76);
                    ink.oval(reach*.78,1.,9.,1.65,edge);
                    c.restore();
                    for (int k = 1; k <= 4; ++k) {
                        double frac = k / 4.6;
                        ink.oval(frac * reach, -.4 * std::sin(frac * PI), .85 + frac * 1.25,
                                 .72 + frac, sucker, edge, .19, .46);
                    }
                    c.restore();
                }
                c.save(); atPose(anchor(r.hp(0,19,-1)), bodyAngle); c.scale(sideScale,1.);
                ink.oval(-.6,-.5,5.7,2.9,belly,edge,.08,.85);
                ink.oval(-2.1,-1.4,2.8,.72,light);
                c.restore();
            } else {
                // Sprout: overlapping, rounded segments follow the spine and
                // end behind the rump, with little paired feet and two shoots
                // emerging from the head, all visible in the main pose.
                const auto stemStart = CatRig::project(r.hp(0,15.5,0));
                for (int s : {-1,1}) {
                    const auto bud = CatRig::project(r.hp(8.5*s,20.5,0));
                    const double fly = std::sin(now * .0026 + s) * 2.1;
                    c.save(); c.translate(stemStart.x + (bud.x - stemStart.x) * .22,
                                         stemStart.y + (bud.y - stemStart.y) * .50);
                    c.rotate(std::atan2(bud.y - stemStart.y,bud.x - stemStart.x) + s * .85);
                    c.beginPath(); c.moveTo(0,0); c.bezierCurveTo(12,-s*(5-fly),18,s*2,22,-s*2);
                    c.bezierCurveTo(19,5,10,6,0,0); c.closePath(); ink.paint(0x78a762,0x456847,.82);
                    c.restore();
                }
                for (int i : {3,2,1,0}) {
                    const double f = i / 3., bellyRound = .81 + .19 * std::sin(f * PI + .17);
                    Vec center = CatRig::lerpV(r.chest,r.pelvis,f);
                    if (i == 3) center = CatRig::add(center, {0,1,0}, 5.5);
                    c.save(); c.translate(bodyTop.x + (bodyBase.x - bodyTop.x) * f,
                                         bodyTop.y + (bodyBase.y - bodyTop.y) * f);
                    c.rotate(bodyAngle + sway * std::sin(f * PI) * .115);
                    // Overlapping segments with alternating side lobes.
                    const double rx = (i == 3 ? 10.5 : 11.4 + .90 * i) * bellyRound;
                    const double ry = (i == 3 ? 8.5 : 8.7 + .35 * i) * bellyRound;
                    c.save(); c.rotate(-.18 * sway);
                    ink.oval(-.95,-.1,rx,ry,main,edge,.03,1.04);
                    ink.oval(-rx*.34,-ry*.31,rx*.40,ry*.22,0xc0d68c);
                    ink.oval(rx*.32,.20,rx*.28,ry*.60,belly,0);
                    c.restore();
                    if (i < 3) for (int s : {-1,1}) {
                        c.save(); c.rotate(-s * .54 + s * sway * .16);
                        ink.oval(s*rx*.77,ry*.32,rx*.18,ry*.51,belly,edge,0,.73);
                        ink.oval(s*rx*.79,ry*.22,rx*.073,ry*.16,bead);
                        c.restore();
                    }
                    c.restore();
                }
                for (int s : {-1,1}) {
                    const auto from = CatRig::lerpV(r.pelvis,r.chest,.13);
                    const auto root = anchor(CatRig::add(from,{0,1,0},-.09*length));
                    c.save(); c.translate(root.x,root.y+(s<0?2.4:.4)); c.rotate(s*.73);
                    ink.oval(0,.1,4.1,2.45,belly,edge,0,.84);
                    ink.oval(.8,-.2,1.76,.94,main,edge);
                    ink.oval(-.75,-.89,1.8,.59,main,0);
                    ink.oval(-1.12,-1.11,.72,.29,light,0);
                    c.restore();
                }
                for (int i = 0; i < 3; ++i) {
                    c.save(); c.translate(bodyTop.x+(bodyBase.x-bodyTop.x)*.30,bodyTop.y+(bodyBase.y-bodyTop.y)*.30 + 10. + i*3.6);
                    c.rotate(bodyAngle + .64*sway);
                    ink.oval(0,0,4.8-(i*.65),2.26-(i*.24),i==0?0x8cb263:belly,edge,i==0?0:.15,.66);
                    c.restore();
                }
                c.save(); atPose(CatRig::project(r.chest), headAngle + .40 * sway);
                c.scale(.94 * sideScale, 1.);
                c.beginPath(); c.moveTo(-1.7,-8.1); c.bezierCurveTo(-6,-12,-6,-16,-10,-17.6);
                c.bezierCurveTo(-12,-13,-9,-9,-4,-6.6); c.closePath(); ink.paint(main,edge,.78);
                ink.oval(-5.9,-12.4,2.85,1.14,light,edge,-.66,.44);
                c.restore();
                const auto base = CatRig::project(r.hp(0,8.6,-.8));
                const auto crown = CatRig::project(r.hp(0,32.5,1.1));
                c.save(); c.translate(base.x,base.y + .5); c.rotate(headAngle + .53 * sway);
                c.beginPath(); c.moveTo(-1.6,0); c.bezierCurveTo(-.7,-9,-1,-14,.3,-20.5);
                c.lineTo(1.9,-20.2); c.bezierCurveTo(1.1,-12,2.0,-6,2.2,1); c.closePath(); ink.paint(main,edge,.75);
                c.restore();
                // Paired leaf blades flex with the stem.
                const double bx = crown.x + .4, by = crown.y - .9;
                for (int s : {-1,1}) {
                    c.save(); c.translate(bx + s*1.1,by + s*.45); c.rotate(headAngle + s*(.90 + .17*sway));
                    c.beginPath(); c.moveTo(0,0); c.bezierCurveTo(8,-7.7,14.5,-5.8,19.0,-3.6);
                    c.bezierCurveTo(15.6,4.5,7.6,5.6,0,0); c.closePath(); ink.paint(light,edge,.87);
                    ink.shape({{1,-.4},{9,-.3},{16.8,-2.7}},0,bead,.59);
                    c.restore();
                }
                ink.oval(bx,by,2.38,2.13,light,edge,headAngle);
                ink.oval(bx-1.15,by-.35,1.43,.68,0xe8f3b1,0,headAngle);
            }
        }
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
    if (id < 100 || id > 109) return;
    constexpr uint32_t fabric[] = {0xc86140,0x374782,0x8cc0ce,0x394360,0x398062,0xf7b655,0x222c4b,0x4d6b50,0x29496b,0x7a456a};
    if (!cloth) cloth=fabric[id-100];
    // Hat geometry stays in head space; cloth color supplies the main material.
    constexpr uint32_t midnight = 0x222c4b, wine = 0x82293e, wool = 0x492b3b;
    const uint32_t shade = cloth == 0x222c4b ? midnight : wool;
    auto line = [&](std::initializer_list<Ink::Pt> p, uint32_t color, double width) {
        ink.shape(p, 0, color, width);
    };
    if (id == 106) {
        // Tall, softly pinched crown with a separate rolled brim and low, inset
        // velvet ribbon. The crescent sits on the ribbon, not a floating badge.
        c.save(); c.rotate(-.085);
        c.beginPath();
        c.moveTo(-11.7, -6); c.bezierCurveTo(-10.2,-17,-8.2,-25,-8.8,-31);
        c.bezierCurveTo(-9.6,-36,-5.6,-38,.6,-38.3);
        c.bezierCurveTo(7,-38.5,10,-35.2,9.3,-30.5);
        c.bezierCurveTo(8.4,-22,11.2,-12,12.5,-6);
        c.closePath(); ink.paint(cloth, shade, 1.15);
        c.save(); c.clip();
        line({{-9,-29},{-7.9,-21},{-8.2,-11}},0x3a4468,2.5);
        line({{8.9,-32},{8.1,-20},{10.5,-8}},0x171d32,3.6);
        line({{-6.8,-30},{-6.4,-19}},0x4f5877,.72);
        line({{6.1,-31},{5.6,-16}},0x2c385a,1.1);
        line({{-4.6,-33},{-4.2,-25}},0x161e35,1.2);
        ink.oval(0,-37.2,9.3,1.55,0x303b5a,0);
        c.restore();
        ink.shape({{-12.5,-6.7},{-13.9,-5.4},{-11.9,-3.1},{0,-1.3},{11.6,-3.3},{12.8,-5.5},{12.2,-7.4},{0,-5.7}},0x151c35,shade,1);
        line({{-12,-6.1},{0,-4.4},{11.8,-6.2}},0x4c5474,.7);
        ink.shape({{-13.4,-7.5},{-14.3,-8.1},{-13.6,-5.6},{-4,-4.6},{0,-3.5},{4.4,-4.6},{13.2,-5.7},{13.9,-8.1},{13.5,-8.8},{0,-6.7}},cloth,shade,1.1);
        ink.shape({{-11.6,-6.1},{-11.8,-11.6},{-5,-10.9},{0,-11.3},{5,-10.9},{11.7,-11.4},{11.4,-6.4},{0,-4.8}},wine,0x562035,.95);
        line({{-11.4,-10.7},{-5,-10.1},{0,-10.4},{5,-10.1},{11.4,-10.6}},0xa1465a,.56);
        ink.shape({{-10.9,-8.2},{-8.1,-8},{-5.4,-5.2},{8.2,-5.5},{11,-8.5},{11,-7.3},{8.5,-4.9},{-5.5,-4.6},{-8.7,-7.4},{-10.9,-7.5}},0x8e354c,0);
        // Open crescent built from two curves; the gap faces right. The small
        // highlight exists on the metal only, with no opaque backing disc.
        c.save(); c.translate(3.5,-7.55); c.rotate(.14);
        c.beginPath(); c.moveTo(-1.7,-3.3);
        c.bezierCurveTo(-5.5,-1.5,-5.2,3.4,-1.5,3.6);
        c.bezierCurveTo(-.3,3.7,1.3,3.0,2.4,2.4);
        c.bezierCurveTo(-.4,2.7,-2.2,1.9,-2.7,.2);
        c.bezierCurveTo(-3.2,-1.4,-2.4,-2.4,-1.7,-3.3);
        c.closePath(); ink.paint(0xf0c779,0x8c6034,.5);
        line({{-3.6,-1.0},{-3.4,.6}},0xffe2a4,.48);
        c.restore(); c.restore();
    } else if (id == 107) {
        // Wide Newscap: eight sloping gores converge on an off-centre button.
        // A dry point, short leather visor and a small visible underbrim contrast
        // against the tall straight sides of the conductor's hat.
        c.save(); c.rotate(-.075);
        ink.shape({{-17,-10.9},{-10,-11.8},{-3,-10.7},{5.5,-11.8},{17,-10.8},{18.6,-9},{17.3,-6.5},{0,-3.5},{-17.4,-6.5}},shade,0x342431,1);
        c.save();
        c.beginPath(); c.moveTo(-20.7,-10.2); c.quadraticCurveTo(-14,-6.9,-4.2,-5.8);
        c.quadraticCurveTo(8.4,-4.2,20.4,-7.3); c.lineTo(18.9,-10.1);
        c.quadraticCurveTo(7,-8.8,-4.1,-9.2); c.quadraticCurveTo(-15,-9.2,-20.7,-10.2);
        c.closePath(); ink.paint(0x48313b,0x30232d,1);
        c.clip();
        line({{-18.5,-10.4},{-17,-8},{-10.6,-6.8}},0x644852,1.2);
        line({{7.4,-6.1},{12.2,-7.4}},0x30252e,.75);
        c.restore();
        ink.shape({{-19.2,-15.3},{-17.8,-21.5},{-9.4,-22.2},{-1.5,-22.3},{7.9,-21.9},{16.2,-20.1},{19.1,-14.9},{19.2,-10.3},{10,-8.7},{-6.1,-8.7},{-15.3,-9.7},{-19.3,-11.8}},cloth,0x2e3f36,1.18);
        c.save();
        c.beginPath(); c.moveTo(-19.2,-15.3); c.lineTo(-17.8,-21.5); c.lineTo(-9.4,-22.2);
        c.lineTo(-1.5,-22.3); c.lineTo(7.9,-21.9); c.lineTo(16.2,-20.1); c.lineTo(19.1,-14.9);
        c.lineTo(19.2,-10.3); c.lineTo(10,-8.7); c.lineTo(-6.1,-8.7); c.lineTo(-15.3,-9.7); c.lineTo(-19.3,-11.8);
        c.closePath(); c.clip();
        const uint32_t cross = 0x313f39, light = 0x769071, weave = 0x90a586;
        // Intersecting bands, each drawn once within the cap clip.
        for (int j = -5; j <= 5; ++j) {
            double y = -20.8 + j * 1.82, w = 15.5 - std::abs(j) * 1.21;
            line({{-w,y},{w,y}}, j & 1 ? cross : cloth, .38);
        }
        for (int i = -5; i <= 5; ++i) {
            double x = i * 3.85 + std::sin(i) * .7;
            line({{x-1.5,-21.5},{x+.5,-14},{x+1.9,-7.8}}, i & 1 ? cross : cloth, .37);
        }
        for (int j = -4; j <= 4; j += 2) {
            double y = -20.8 + j * 1.82, w = 15.5 - std::abs(j) * 1.21;
            line({{-w*.74,y+.38},{-w*.17,y+.38}}, light, .23);
            line({{w*.17,y+.38},{w*.64,y+.38}}, weave, .25);
        }
        for (int i = -2; i <= 2; ++i) {
            double x = i*7.3;
            line({{x-2.2,-25.5},{x+1,-15},{x+3.5,-6}}, shade,.54);
        }
        c.restore();
        ink.shape({{-19.2,-11.7},{-15,-10.2},{-5.9,-9.3},{8.6,-9.4},{19.2,-10.6},{18.9,-9.1},{8.2,-7.8},{-6,-7.7},{-16,-8.8},{-19.3,-10.3}},0x3c503e,0x2b392e,.9);
        line({{-18.6,-11.3},{-5.9,-10},{8.4,-10},{18.4,-10.8}},0x7d9474,.43);
        line({{-15.2,-9.9},{-6.6,-9.2}},0x546f53,.43);
        ink.oval(-.75,-22.7,2.15,1.05,0x3c503e,0x2a372b,.075,.8);
        ink.oval(-.95,-22.85,.85,.28,0x688267,0,.075);
        c.restore();
    } else if (id == 108) {
        // Sailor cap: a broad navy band below the soft white crown and an
        // engraved four-point compass on the front panel. The brim is silver-
        // white, and is visibly separate from the hatband under it.
        c.save(); c.rotate(.055);
        ink.shape({{-19,-6},{-15.3,-4},{-11.5,-1.1},{-8.3,.25},{9.4,.25},{13.3,-2.1},{18.2,-5.7},{18.9,-8.6},{12.6,-8.2},{0,-7},{-12.8,-8.4}},0xe5e0d2,0x6b7481,1.1);
        line({{-14.2,-4.9},{-11.5,-2.5},{-9.5,-1.2}},0xbac6cd,.7);
        c.beginPath(); c.moveTo(-16,-9); c.bezierCurveTo(-16.5,-16,-11.7,-20.1,.7,-20.2);
        c.bezierCurveTo(12.2,-20.3,16.7,-15.5,15.7,-8.7);
        c.quadraticCurveTo(4,-6.8,0,-6.6); c.quadraticCurveTo(-9,-7.8,-16,-9);
        c.closePath(); ink.paint(cloth,0x213349,1.1);
        ink.shape({{-16.2,-9.9},{-14.8,-15.1},{-9.3,-18.8},{-1.1,-19.7},{8.8,-18.8},{15.0,-15.1},{16.2,-9.7},{11.3,-8.4},{-10.2,-8.4}},0xe5e0d2,0x7d8e9c,1.0);
        line({{-10.7,-8.6},{-6.3,-8.2},{-1.5,-8.8},{4.1,-8.3},{10.8,-8.5}},0xacc0ca,.62);
        ink.shape({{-15.4,-10},{-13.4,-11.2},{-5.1,-10.8},{1,-10.1},{7.9,-10.6},{15.2,-9.8},{15.4,-7.3},{8,-8.1},{1,-7.5},{-4.6,-8.2},{-14.2,-7.6}},0x1e3a53,0x17283d,.9);
        line({{-15.1,-9.9},{-5.0,-10},{1,-9.4},{8,-9.8},{15.1,-9.1}},0x486887,.55);
        c.save(); c.rotate(-.06); c.translate(.55,-12.4);
        ink.oval(0,0,5.05,5.05,0xdad4bb,0x8a7148,.9);
        ink.oval(0,0,4.1,4.1,0x324b64,0x627e8c,.8);
        // A little tilt preserves perspective on the hat; the needle is smaller
        // and warmer than the cardinals, keeping it readable at cursor size.
        ink.star(0,0,2.35,0xfaf1d5,4,.27);
        ink.oval(0,0,.64,.64,0xb19050,0x75512c,0,.35);
        line({{-3.35,-.15},{-3.35,.25}},0xf0e2bd,.72);
        line({{3.36,-.25},{3.36,.15}},0xf0e2bd,.72);
        c.restore(); c.restore();
    } else if (id == 109) {
        // Poet's berretto: a rolled berry-coloured brim under an asymmetric,
        // crisp felt crown. A long teal feather leaves the buckle, arches, then
        // curls back with a single split near the tip.
        const uint32_t teal = 0x48a8a7, reed = 0x286470, quill = 0xc7d1b0;
        c.save(); c.rotate(.085);
        ink.oval(4.2,-15.8,22.3,3.8,0x4f2d50,0x372135,.12,1.08);
        c.beginPath(); c.moveTo(-16.9,-8.2); c.bezierCurveTo(-18.5,-13.2,-16.6,-17.6,-9,-20.5);
        c.bezierCurveTo(-3,-22.5,7.4,-22.8,12.8,-22.2);
        c.bezierCurveTo(19.1,-21.6,21.4,-18,18.5,-12.7);
        c.bezierCurveTo(14.6,-9.9,6.4,-10.3,0,-10.9);
        c.bezierCurveTo(-6.1,-10.9,-12.2,-8.8,-16.9,-8.2); c.closePath();
        ink.paint(cloth,0x52304f,1.05);
        c.save(); c.clip();
        c.beginPath(); c.moveTo(15.8,-23); c.bezierCurveTo(9.6,-22.6,2.8,-20.1,1.8,-10.3);
        c.lineTo(-.5,-9.2); c.bezierCurveTo(-1.4,-16.2,2.8,-22.6,15.8,-23);
        c.closePath(); ink.paint(0x64375e,0);
        line({{-14.8,-15.2},{-11.3,-18.8},{-5.3,-21}},0x965982,.74);
        line({{-2.8,-21.2},{5.1,-22}},0x966082,.6);
        line({{-15.3,-13.7},{-11.9,-17.3}},0x3e2540,.66);
        c.restore();
        c.beginPath(); c.moveTo(-22.6,-4.5); c.bezierCurveTo(-25.6,-6.6,-25.2,-12.2,-19.3,-14.6);
        c.bezierCurveTo(-12.9,-16.8,-8.1,-13.5,-.6,-11.9);
        c.bezierCurveTo(8.6,-9.6,16.4,-10,21.8,-13.7);
        c.bezierCurveTo(24.4,-15,27.6,-10.9,25.2,-7);
        c.bezierCurveTo(20.5,1.3,7.9,3,-3.4,.5);
        c.bezierCurveTo(-11.6,-1.4,-17.5,-3.8,-22.6,-4.5); c.closePath();
        ink.paint(0x754166,0x45273f,1.22);
        c.save(); c.clip();
        line({{-22.7,-10.7},{-18.2,-11.9},{-12,-10.5},{-3.4,-6.8},{8.9,-3.5},{16.5,-4.7},{23.9,-10}},0xa06090,1.05);
        line({{-19.2,-13},{-13.6,-13.2},{-7,-10.6},{-1,-9.1},{9.8,-7},{18.9,-8.9}},0x3d243b,.86);
        line({{-17,1.4},{-10.5,-.4},{-3.8,-4.2},{7.1,-1.4},{15.4,-2.6},{21.4,-5.1},{25,-9.3}},0x4c2945,1.13);
        line({{-17,-.2},{-11,-2.1},{-4.3,-5.3},{7.1,-2.7},{15.1,-4}},0x89527a,.5);
        line({{-19,-6.9},{-18.2,-12.8}},0x99618d,.92);
        line({{-11.1,-10.6},{-10.8,-8.5}},0x99618d,.95);
        line({{1.7,-8.9},{2.8,-7.3}},0x99618d,.93);
        line({{13.8,-9.2},{14.6,-8.2}},0x96618b,.97);
        line({{19.7,-10.8},{20.6,-9.4}},0x96618b,.86);
        line({{-17.6,-2.4},{-11.7,-4.6},{-5.6,-7.4},{7.1,-4.6},{18,-6.3}},0x3d273d,.58);
        c.restore();
        // Feather silhouette, with visible notches and a tapering bent shaft.
        c.save(); c.translate(14.1,-11.5); c.rotate(.42);
        c.beginPath(); c.moveTo(.4,1.1);
        c.bezierCurveTo(7.1,1.6,16.6,-5.8,17.8,-12.9);
        c.bezierCurveTo(19.8,-13.3,19.4,-15.7,17.3,-15.5);
        c.bezierCurveTo(20.1,-17.5,18.9,-19.5,18,-20.4);
        c.bezierCurveTo(20.6,-21.5,19.1,-23.7,17.7,-24.5);
        c.bezierCurveTo(21.2,-25.1,19.8,-27.6,16.7,-31.8);
        c.bezierCurveTo(9.8,-25.3,3.3,-15.4,.4,1.1);
        c.closePath(); ink.paint(teal,reed,1.05);
        c.save(); c.clip();
        c.beginPath(); c.moveTo(19.6,-31); c.bezierCurveTo(11.4,-22.2,6.3,-12.3,4.7,-2.5);
        c.bezierCurveTo(3.5,.2,3.8,1.6,3.8,1.6);
        c.bezierCurveTo(2.7,-7.8,7.9,-21.5,19.6,-31); c.closePath(); ink.paint(0x307a86,0);
        line({{17.6,-26.4},{15.6,-28.8},{15.2,-23.5},{14.5,-20.3},{14.9,-16},{15.6,-13.3}},0xa0d9c7,.62);
        line({{13.7,-21.7},{17.8,-18.5}},0x286370,.63);
        line({{16.7,-20.4},{13.1,-18.2},{11.7,-14.5},{16.4,-17.1}},0x2c727f,.77);
        line({{12.3,-15.4},{8.8,-9.6}},0x89d2c5,.72);
        line({{11.5,-12.7},{16.4,-14.1},{18.1,-12.9}},0x2a6877,.8);
        line({{8.3,-8.4},{5.8,-3.6}},0x74c0bd,.75);
        c.restore();
        c.beginPath(); c.moveTo(1.6,-1.5); c.bezierCurveTo(7.1,-9.3,11.4,-18.4,16.7,-28.7);
        c.bezierCurveTo(14.6,-19.4,7.9,-7.8,1.6,-1.5); c.closePath(); ink.paint(quill,reed,.55);
        c.restore();
        // Buckle is bound to the crown-to-brim seam, not hovering over the leather.
        c.save(); c.translate(13.7,-14.2); c.rotate(-.38);
        ink.oval(0,0,4.4,3.6,0xe8b76a,0x8d5733,.24,1.1);
        ink.oval(0,0,3.4,2.55,0,0,.24,1.5);
        c.setStrokeStyle(RGBA::fromHex(0xb4834a)); c.setLineWidth(1.14);
        c.stroke();
        ink.oval(0,0,2.48,1.76,0x522f4d,0);
        ink.shape({{1.7,1.8},{2.15,.8},{3.03,.31}},0,0xf9d89b,.72);
        ink.oval(-1,1.95,.45,.45,0xf9d89b);
        c.restore(); c.restore();
    } else if (id == 103) {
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
    const bool creature = d.gear[6] == 163 || d.gear[6] == 164;
    if (creature) {
        // Paired drifting curls retain depth as the cat turns around. Front
        // and reclined silhouettes are spawned separately on the body axis.
        const double pulse = std::sin(sway + angle * 2.16), phase = std::sin(sway + .8);
        const double createScale = std::clamp(.47 + .53 * std::max(toward.depth + .42, 0.), .47, 1.);
        const double sideSign = toward.x > 0 ? -1. : 1.;
        c.save(); c.translate(a.x + std::cos(angle + PI*.5) * length * .17,
                              a.y + std::sin(angle + PI*.5) * length * .17);
        c.rotate(angle + sideSign * (d.gear[6] == 163 ? .62 : .24));
        c.scale(1., createScale);
        const double r = d.gear[6] == 163 ? 14.5 + pulse * 2. : 9.6 + pulse * 1.6;
        const int spread = d.gear[6] == 163 ? -34 : 14;
        for (int s : {-1, 1}) {
            c.save(); c.translate(s*4.3, d.gear[6]==164 ? -length*.33 : 1.); c.rotate(s*spread*DEG + s*.28*phase);
            const uint32_t edge = d.gear[6]==163 ? 0x102e43 : 0x476949;
            const uint32_t fill = d.gear[6]==163 ? 0x306e80 : 0xc7de89;
            if (d.gear[6] == 163) {
                c.beginPath(); c.moveTo(-4.9,1); c.bezierCurveTo(1,-12,9,-2.3,9,6);
                c.bezierCurveTo(9,12,6.3,16.4,2.6,16.5); c.bezierCurveTo(-1.6,16.3,-5.4,11,-4.9,1);
                c.closePath(); ink.paint(fill,edge,.98);
                ink.oval(5.7+r*.17,8.8,1.7,1.6,0xc4dfd2,edge,.22,.58);
                ink.oval(3.3+r*.13,13.6,1.6,1.4,0xa6d1c3,edge,.42,.58);
            } else {
                ink.oval(s*.8,0,r,s*.72+1.,fill,edge,s*.15,.8);
                ink.oval(s*.8,-1.7,r*.56,s*.30+1.,0xe0efaa,0,s*.15);
            }
            c.restore();
        }
        ink.oval(0,(d.gear[6]==163?3.:-length*.33),d.gear[6]==163?11.5:11.8,d.gear[6]==163?7.4:5.4,
                 d.gear[6]==163?0x3b7d8e:0x9abd70, d.gear[6]==163?0x132e42:0x4b6e4c, 0,.91);
        c.restore();
        return;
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
