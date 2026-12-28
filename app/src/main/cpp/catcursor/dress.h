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
    static uint32_t dye(uint32_t a, uint32_t b, double t) {
        uint32_t result=0;
        for (int shift : {0,8,16}) {
            const double channel=CatRig::mix((a>>shift)&255u,(b>>shift)&255u,t);
            result |= uint32_t(channel+.5)<<shift;
        }
        return result;
    }
    static void hat(Ink ink, int id, uint32_t cloth, double face, double turn, double swing);
    static void fins(Ink ink, const Rig& r, uint32_t tint, double time);
    static void feelers(Ink ink, uint32_t tint, double sway, double turn);
    static void lenses(Ink ink, const Rig& r, const CatRig& rig, int id, uint32_t color);
    static void neck(Ink ink, const Rig& r, const CatRig& rig, const Dress& outfit, double sway);
    static void tail(Ink ink, int id, uint32_t color, double sway);
    static void clothes(Ink ink, const Rig& r, CatRig& rig, const Dress& outfit, double sway);
    void particles(Ink ink, const Dress& outfit, double now, bool burst, bool fast);
    double lastBurst_ = -100000;
public:
    void draw(Canvas2D& c, CatRig& rig, const CatPose& pose, CatRig::DrawOpts o,
              const Dress& outfit, double now, int, bool burst, bool fast) {
        o.replaceHat = outfit.gear[0] != 0;
        o.transformation = outfit.gear[6];
        o.costumeColor = outfit.colors[6];
        Ink ink{c};
        const double energy = (outfit.lowPower ? .18 : fast ? 1. : .42);
        const double sway = energy*(.72*std::sin(now*.005)+.28*std::sin(now*.0083+.5));
        if (outfit.hero && outfit.strength > 0) {
            c.save(); c.translate(o.x, o.y); c.scale(o.scale,o.scale);
            particles(ink,outfit,now,burst,fast);
            c.restore();
        }
        // Give the fins the same pose as the coat before drawing the animal in front.
        if (outfit.gear[6] == 163) {
            const auto base = rig.solvePose(coatStyle(o.coat) ? CatRig::coatPose(pose, o.coat) : pose, o);
            c.save(); c.translate(o.x,o.y); c.scale(o.scale,o.scale);
            fins(ink,base,outfit.colors[6],now*.003);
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
        const auto dir=CatRig::project(CatRig::nrm(r.hz));
        const auto up=CatRig::project(CatRig::nrm(r.hy));
        const double turn=dir.y*up.x-dir.x*up.y;
        const double headSize=CatRig::vlen(r.hx)/.8;
        // The ears must not cull their own hat. Sample the crown above both temples,
        // with a small soft transition when a paw or the torso is in front.
        auto crownVisibility=[&] {
            constexpr int headMask=(1<<CatRig::PART_SKULL)|(1<<CatRig::PART_EARL)|(1<<CatRig::PART_EARR);
            double amount=0;
            for(double x:{-10.,0.,10.}) {
                const auto p=CatRig::project(r.hp(x,20.,0));
                amount+=CatRig::smooth(p.depth-rig.depthAt(p.x,p.y,headMask),-11.*headSize,0.);
            }
            return CatRig::smooth(amount,0.,1.6);
        };
        if (slot[5] || (slot[6] >= 160 && slot[6] <= 162)) clothes(ink,r,rig,outfit,sway);
        if (slot[6] == 164) {
            const auto leaf = colors[6] ? colors[6] : 0x88bc4d;
            if (r.segmentedTail && pose.mouth.open<.05) {
                const auto nose=rig.makeDecal(r,0,-.29).eval(0,0);
                if (nose.ok && nose.f>.33) {
                    const auto up=CatRig::project(r.hy);
                    c.save(); c.translate(nose.u,nose.v); c.rotate(std::atan2(up.x,-up.y));
                    c.scale(nose.f*o.headScale,o.headScale);
                    ink.oval(0,-.7,1.75,1.14,0x805034);
                    c.beginPath(); c.moveTo(-3.7,.45); c.quadraticCurveTo(-2.6,2.7,0,0);
                    c.quadraticCurveTo(2.6,2.7,3.7,.45); ink.paint(0,0x4a5928,.92); c.restore();
                }
            }
            for (double s:{-1.,1.}) {
                auto cheek=rig.makeDecal(r,s*.73,-.27).eval(0,0);
                if (cheek.ok && cheek.f > .25) ink.oval(cheek.u,cheek.v,3.1*cheek.f,1.8*o.headScale,0xf5a16c);
            }
            if (!slot[0]) {
                at(r.hp(0,18,2.),r.hy,true,headSize);
                c.setGlobalAlpha(c.globalAlpha()*crownVisibility());
                feelers(ink,leaf,sway,turn); c.restore();
            }
        }
        if (slot[6] == 163) {
            const auto sea = colors[6] ? colors[6] : 0x248d9a;
            auto mark=rig.makeDecal(r,0,.65).eval(0,0);
            const double lift=CatRig::smooth((r.head.y-r.root.y)/o.headScale,16.,34.);
            if (!slot[0] && mark.ok && mark.f>.25 && pose.eyes.open>.35) {
                c.save(); c.translate(mark.u,mark.v); c.rotate(std::atan2(up.x,-up.y));
                c.scale(o.headScale*std::min(1.,mark.f*1.3),o.headScale);
                ink.shape({{-5,0},{0,-3.6},{5,0},{0,3.6}},0xf2bb6a);
                ink.oval(0,0,1.35,2.6,0x102739); c.restore();
            }
            for (double s : {-1.,1.}) {
                auto cheek=rig.makeDecal(r,s*.34,-.4-.15*lift).eval(0,0);
                if (!cheek.ok || cheek.f < .14) continue;
                c.save(); c.translate(cheek.u,cheek.v); c.rotate(std::atan2(up.x,-up.y));
                const double show=CatRig::smooth(cheek.f,.14,.36);
                c.scale(s*o.headScale*(.58+.42*cheek.f)*show,o.headScale*(.65+.35*lift)*show);
                c.rotate(.14*sway+.08*energy*std::sin(now*.007+s)-.87*(1.-lift));
                c.beginPath(); c.moveTo(-3,1); c.quadraticCurveTo(0,-3,3,0);
                c.bezierCurveTo(7,4,2,13,10,12); c.quadraticCurveTo(13,11,12,9);
                c.bezierCurveTo(17,12,12,18,6,16); c.bezierCurveTo(-2,14,-5,4,-3,1);
                c.closePath(); ink.paint(sea,0x142436,1.05);
                c.beginPath(); c.moveTo(-2,1); c.quadraticCurveTo(-2,14,8,15);
                ink.paint(0,dye(sea,0x12263a,.45),1.55);
                ink.oval(-.6,5,1.2,1.5,0x9df0d3); ink.oval(1.,9.5,.86,1.,0x9df0d3);
                c.restore();
            }
        }
        if (slot[7] && visible(r.tail[12], r.radius(12)+2.)) {
            const auto tangent=CatRig::project(CatRig::nrm(CatRig::sub(r.tail[12],r.tail[10])));
            at(r.tail[12],r.back,false,1);
            const double tilt=std::atan2(tangent.x,1.25-tangent.y);
            c.rotate(slot[7]==171 ? std::atan2(tangent.x,-tangent.y) : tilt*.74);
            c.scale(1.,slot[7]==171 ? .48+.52*std::abs(tangent.depth) : 1.);
            tail(ink,slot[7],colors[7],energy*std::sin(now*.0068-.86)); c.restore();
        }
        if (slot[2] || slot[3] || slot[4] || (slot[6]>=160 && slot[6]<=162)) {
            neck(ink,r,rig,outfit,energy*(.7*std::sin(now*.0061-.65)+.3*std::sin(now*.009)));
        }
        if (slot[1]) lenses(ink,r,rig,slot[1],colors[1]);
        if (slot[0]) {
            at(r.hp(0,19.5,1.),r.hy,true,headSize);
            c.setGlobalAlpha(c.globalAlpha()*crownVisibility());
            hat(ink,slot[0],colors[0],dir.depth,turn,sway); c.restore();
        }
        c.restore();
    }
};

inline void Wardrobe::fins(Ink ink, const Rig& r, uint32_t tint, double time) {
    auto& c=ink.c;
    const auto center=CatRig::project(CatRig::lerpV(r.chest,r.pelvis,.28));
    const auto back=CatRig::project(r.back);
    const auto axis=CatRig::project(r.F.dir({1,0,0}));
    c.translate(center.x+back.x*10,center.y+back.y*10);
    const double spread=CatRig::smooth((r.head.y-r.root.y)/CatRig::vlen(r.hy),22.,42.);
    const auto sea=tint ? tint : 0x248d9a;
    for (double side : {-1.,1.}) {
        const double wave=std::sin(time+side*.45);
        const double away=CatRig::smooth(side*CatRig::project(r.hz).x,.16,.65);
        c.save(); c.scale(side*(.56+.44*std::abs(axis.x))*(.46+.54*spread)*(1.-.66*away),(.23+.77*spread)*(1.-.62*away));
        c.rotate(wave*.105+.12*(1.-spread));
        // Scalloped fins define the silhouette. Their bases disappear under the shoulders.
        c.beginPath(); c.moveTo(-3,0); c.bezierCurveTo(14,-6,16,-25,39,-23);
        c.quadraticCurveTo(29,-14,38,-5); c.quadraticCurveTo(27,-6,26,5);
        c.quadraticCurveTo(18,1,13,11); c.lineTo(-3,6); c.closePath();
        ink.paint(dye(sea,0x12263a,.56),0x12263a,1.35);
        c.beginPath(); c.moveTo(7,0); c.quadraticCurveTo(24,-18,36,-22);
        c.quadraticCurveTo(24,-12,26,3); c.quadraticCurveTo(23,-7,7,0); c.closePath(); ink.paint(sea);
        c.beginPath(); c.moveTo(18,-10); c.quadraticCurveTo(28,-21,37,-22); ink.paint(0,0x7ddac6,1.25);
        c.restore();
    }
}

inline void Wardrobe::feelers(Ink ink, uint32_t tint, double sway, double turn) {
    auto& c=ink.c;
    for (double s : {-1.,1.}) {
        const double x=8+sway*4*s-4*turn*s, y=-18+sway*s*2+3.5*turn*s;
        c.save(); c.scale(s*(1.-.32*std::abs(turn)),1.);
        c.beginPath(); c.moveTo(2,2); c.quadraticCurveTo(1-4*turn*s,-9,x,y);
        ink.paint(0,dye(tint,0x273819,.56),2.45);
        c.beginPath(); c.moveTo(x-1,y+2); c.quadraticCurveTo(x-6,y-6,x+8,y-8);
        c.quadraticCurveTo(x+11,y+1,x-1,y+2); c.closePath(); ink.paint(dye(tint,0x436126,.2+.17*turn*s),0x4a6a2e,1.15);
        c.beginPath(); c.moveTo(x-1,y+1); c.quadraticCurveTo(x-5,y-5,x+7,y-7);
        c.closePath(); ink.paint(dye(tint,cream,.24));
        ink.shape({{x,y+1},{x+5,y-5}},0,0xdef596,1.35);
        c.restore();
    }
}

inline void Wardrobe::hat(Ink ink, int id, uint32_t cloth, double face, double turn, double swing) {
    auto& c=ink.c;
    if (id < 100 || id > 109) return;
    constexpr uint32_t fabric[] = {0xc86140,0x374782,0x8cc0ce,0x394360,0x398062,0xf7b655,
                                   0x293452,0x73895c,0x24537d,0x8c4779};
    if (!cloth) cloth=fabric[id-100];
    const auto light=dye(cloth,cream,.32), shade=dye(cloth,0x231c30,.44);
    c.translate(2.8*turn,0); c.rotate(.037*swing);
    c.scale((id>=106?.94:1.)-.12*std::abs(turn),id>=106?.91:1.);
    c.save(); c.setGlobalAlpha(c.globalAlpha()*.22);
    ink.oval(0,2.3,13.8,3.2,0x291e36); c.restore();
    if (id == 106) {
        c.rotate(-.16*face);
        ink.oval(0,1.2,16.5,4.1,0x14192e,0x10162c);
        ink.oval(0,-.45,16.5,3.8,cloth,0x677494,0,.8);
        c.beginPath(); c.moveTo(-10,0); c.quadraticCurveTo(-8,-9,-11.7,-20);
        c.lineTo(11.7,-20); c.quadraticCurveTo(8,-9,10,0); c.quadraticCurveTo(0,3,-10,0);
        c.closePath(); ink.paint(cloth,0x162033);
        ink.shape({{-7,-19},{-5,-8},{-2,-7},{-3,-18}},dye(cloth,cream,.23));
        ink.oval(0,-20,11.7,3.2,dye(cloth,cream,.14),0x152038);
        c.beginPath(); c.moveTo(-10,-6); c.quadraticCurveTo(0,-3,10,-6);
        c.lineTo(10,0); c.quadraticCurveTo(0,3,-10,0); c.closePath(); ink.paint(0xaf364a,0x611f3d,.85);
        c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(face-turn*.42,-.17,.3));
        c.translate(7.5*turn-1.,0); c.scale(std::max(.55,face),1);
        c.beginPath(); c.moveTo(5,-7); c.bezierCurveTo(-3,-6,1,5,8,-1);
        c.quadraticCurveTo(2,0,5,-7); c.closePath(); ink.paint(gold);
        ink.star(7,-5,1.75,cream,4);
    } else if (id == 107) {
        c.rotate(-.12*face);
        ink.oval(10*turn,1.1*face,15,3.8,0x573a29,dark,.14*turn);
        c.beginPath(); c.moveTo(-17,-2); c.bezierCurveTo(-17,-16,3,-19,15,-9);
        c.quadraticCurveTo(20,-4,15,0); c.quadraticCurveTo(-8,5,-17,-2); c.closePath();
        ink.paint(cloth,0x384836,1.3); c.save(); c.clip();
        for(int i=-3;i<=3;++i) {
            const double x=i*6.+3.8*turn;
            ink.shape({{x-3,-16},{x+2,4}},0,0x435943,1.55);
            ink.shape({{x-1,-16},{x+4,4}},0,0xcac78d,.65);
        }
        for(double y : {-11.,-5.,1.}) {
            c.beginPath(); c.moveTo(-18,y-2); c.quadraticCurveTo(0,y+2,18,y-2); ink.paint(0,0x394f37,1.25);
        }
        c.restore(); ink.oval(-2,-14,2.9,1.5,0x573e29,dark);
        c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(face+turn*.7,-.08,.32));
        ink.oval(-10+8*turn,-2,2.1,2.1,gold,0x714831);
    } else if (id == 108) {
        c.rotate(.12*face);
        ink.oval(9*turn,face,13.5,4.,0x17293d,0x1c2836);
        c.beginPath(); c.moveTo(-13,-4); c.bezierCurveTo(-28,-15,-3,-17,12,-14);
        c.quadraticCurveTo(23,-11,13,-4); c.closePath(); ink.paint(0xfff6d9,0x334459);
        ink.shape({{-13,-7},{0,-5.5},{13,-7},{12,0},{0,2},{-12,0}},cloth,0x142a45);
        ink.shape({{-12,-1},{0,1},{12,-1}},0,gold,1.25);
        c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(face,-.04,.31));
        c.translate(12*turn,0); c.scale(std::max(.24,face),1);
        ink.oval(0,-6,5.1,5.1,0x213c58,0xf3ba58,0,1.25);
        ink.star(0,-6,4.25,cream,4,.36); ink.oval(0,-6,1.15,1.15,0xe57144);
    } else if (id == 109) {
        c.rotate(.12*face);
        c.beginPath(); c.moveTo(-14,-1); c.quadraticCurveTo(-6,-24,6,-17);
        c.quadraticCurveTo(11,-16,14,0); c.closePath(); ink.paint(cloth,0x412643);
        ink.shape({{-12,-8},{12,-6},{14,-1},{-14,-2}},0x492645);
        c.beginPath(); c.moveTo(-22,-5); c.quadraticCurveTo(0,2,22,-6);
        c.bezierCurveTo(23,9,-21,7,-22,-5); c.closePath(); ink.paint(cloth,0x412640,1.35);
        c.beginPath(); c.moveTo(-18,-2.5); c.quadraticCurveTo(0,5,18,-3.5); ink.paint(0,0xe3a2b9,1.4);
        c.translate(8*face+10*turn,-5); c.rotate(-.82*(1.-face)+.13*swing); c.translate(-8,5);
        c.beginPath(); c.moveTo(8,-5); c.quadraticCurveTo(7,-23,25,-26);
        c.lineTo(22,-16); c.lineTo(17,-15); c.lineTo(21,-13); c.quadraticCurveTo(18,-8,8,-5);
        c.closePath(); ink.paint(0x37aa9c,0x16555e); ink.shape({{8,-5},{15,-15},{22,-23}},0,0xc5eee0,1.45);
        ink.oval(8,-5,3.6,3.6,gold,0x864532); ink.oval(8,-5,1.5,1.5,0xc5444f);
    } else if (id == 103) {
        ink.oval(0,-1,11,5,shade,dark);
        const double tip=13*face+5*turn;
        ink.shape({{-19,-8},{-6*turn,-15},{19,-8},{6*turn,-1}},cloth,dark);
        ink.shape({{-18,-8},{6*turn,-1},{18,-8}},0,light,.94);
        c.beginPath(); c.moveTo(0,-8); c.lineTo(tip,-5); c.quadraticCurveTo(tip,-2,tip+2*swing,4);
        ink.paint(0,gold,1.44); ink.oval(tip+2*swing,5,1.7,3.2,gold,0,-.22*swing);
        ink.oval(0,-8,1.62,1.18,light);
    } else if (id == 105) {
        ink.oval(0,-7,13,4,shade,0x8b5131);
        ink.shape({{-11,1},{-14,-11},{-6,-7},{4*turn,-16},{6,-7},{14,-11},{11,1},{0,4}},cloth,0x8b5131);
        ink.shape({{-12,-9},{-10,0},{-6,1},{-8,-6}},light);
        c.beginPath(); c.moveTo(-11,-2); c.quadraticCurveTo(0,3,11,-2); ink.paint(0,shade,1.5);
        if(face>0) ink.oval(9*turn,-3,2.35*face,3.1,0xb64750,cream);
        for(double a:{-1.,1.}) ink.oval(a*14,-11,2,2,gold,0x8b5131);
        ink.oval(4*turn,-16,1.8,1.8,gold);
    } else if (id == 104) {
        c.rotate(-.24*face+.08*turn);
        ink.oval(0,-1,12,4,shade,dark);
        ink.oval(-2*face,-6,16,8,cloth,dark);
        ink.oval(-4*face,-10,7,2.1,light,0,-.17);
        ink.oval(-2*face,-14,2.3,2.5,cloth,dark);
        for(int x=-1;x<2;++x) {
            const double f=face*std::cos(x*.46)-turn*std::sin(x*.46);
            if(f>.05) ink.oval(11*(turn*std::cos(x*.46)+face*std::sin(x*.46)),-5,2*f,2.1,0xd3e6a0);
        }
    } else {
        ink.oval(0,-5,14,10.7,shade,dark);
        ink.oval(-1.4,-6.1,12.2,9.2,cloth);
        c.beginPath(); c.moveTo(-10,-10); c.quadraticCurveTo(-7,-14,-2,-14); ink.paint(0,light,1.45);
        if (id == 100) {
            for(int i=0;i<16;++i){
                const double a=Ink::turn*i/16.,f=face*std::cos(a)-turn*std::sin(a);
                if(f<.08) continue;
                double x=12.*(turn*std::cos(a)+face*std::sin(a));
                ink.shape({{x*.76,-11},{x+f,-7},{x,-3}},0,cream,.95);
            }
            ink.oval(1.4*swing,-16,3.8,3.8,cream,shade);
            ink.oval(0,1,15,3.65,light,shade);
            ink.oval(0,0,13.8,2.25,cloth);
        } else {
            for(int i=-1;i<=1;++i){
                const double a=i*.72,f=face*std::cos(a)-turn*std::sin(a);
                if(f<.04) continue;
                c.save(); c.translate(11.4*(turn*std::cos(a)+face*std::sin(a)),-7); c.scale(f,1.);
                if(id==101) ink.star(0,0,i?2.42:4.65,i?cream:gold,i?4:5);
                else ink.oval(0,0,1.6,2.7,cream,0,.32);
                c.restore();
            }
            const double brim=id==102?18.:14.;
            const double offset=id==101?7.5*turn:1.5*turn;
            ink.oval(0,.3,13,2.2,shade,dark);
            if(id==102||face>-.4){
                c.setGlobalAlpha(c.globalAlpha()*(id==102?1.:CatRig::smooth(face,-.4,.1)));
                ink.oval(offset,1+face,brim,3.25,cloth,shade,.1*turn);
                c.beginPath(); c.moveTo(offset-9,1); c.quadraticCurveTo(offset,4+face,offset+9,1+turn);
                ink.paint(0,light,1.3);
            }
        }
    }
}

inline void Wardrobe::lenses(Ink ink, const Rig& r, const CatRig& rig, int id, uint32_t color) {
    if (id < 110 || id > 113) return;
    constexpr uint32_t frame[] = {0x91592c,0x226786,0x762e52,0x597d55};
    if (!color) color=frame[id-110];
    auto& c = ink.c;
    const double scale = CatRig::vlen(r.hx) / .8;
    const auto up = CatRig::project(r.hy);
    const auto face = CatRig::project(r.hz);
    if (face.depth < -.22) return;
    auto bridge = rig.makeDecal(r,0,.18).eval(0,0);
    auto left = rig.makeDecal(r,-.51,.17).eval(0,0);
    auto right = rig.makeDecal(r,.51,.17).eval(0,0);
    if (left.ok && right.ok && bridge.ok && std::min(left.f,right.f)>.1) {
        c.beginPath(); c.moveTo(left.u*.32+bridge.u*.68,left.v*.32+bridge.v*.68);
        c.quadraticCurveTo(bridge.u,bridge.v-scale*2.8,right.u*.32+bridge.u*.68,right.v*.32+bridge.v*.68);
        ink.paint(0,dye(color,dark,.25),scale*1.7);
    }
    for (int s : {-1,1}) {
        const auto& eye = s<0 ? left : right;
        if (!eye.ok || eye.f < .07) continue;
        const auto temple=rig.makeDecal(r,s*1.12,.24).eval(0,0);
        if(temple.ok && temple.f>.12){
            const double t=std::clamp(7.5*scale*eye.f/std::max(.1,std::hypot(temple.u-eye.u,temple.v-eye.v)),.4,1.);
            c.beginPath(); c.moveTo(CatRig::mix(eye.u,temple.u,t),CatRig::mix(eye.v,temple.v,t));
            c.quadraticCurveTo(temple.u,temple.v-2*scale,temple.u,temple.v+scale);
            ink.paint(0,dye(color,dark,.35),scale*(id==111?2.8:1.44));
        }
        c.save(); c.translate(eye.u,eye.v); c.rotate(std::atan2(up.x,-up.y));
        c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(eye.f,.07,.29)*CatRig::smooth(face.depth,-.22,.02));
        double factor = scale*std::clamp(.64+.36*r.eyeScale,.81,1.15);
        c.scale(factor*std::clamp(eye.f+.12,.36,1.),factor);
        double height = id==112 ? 5.1 : 7.6;
        if (id==111 || id==112) {
            c.save(); c.setGlobalAlpha(c.globalAlpha()*(id==112?.78:.26));
            ink.oval(0,0,8.3,height,id==112?0x271d38:0x89dedc); c.restore();
        }
        ink.oval(0,.48,8.3,height,0,dye(color,dark,.57),0,id==111?2.8:1.68);
        ink.oval(0,0,8.3,height,0,color,0,id==111?2.25:1.22);
        c.beginPath(); c.moveTo(-7.6,-height*.37); c.quadraticCurveTo(-5,-height,-1,-height);
        ink.paint(0,dye(color,cream,.6),.93);
        if(id==111||id==112){
            const double glint=-3.+1.9*face.x;
            ink.shape({{glint-2,-1.3},{glint+.6,-height*.7}},0,cream,1.14);
        }
        if (id==113) {
            for(int j=0;j<5;++j) ink.oval(7*s+2.4*std::cos(j*Ink::turn/5),-5+2.4*std::sin(j*Ink::turn/5),1.56,1.56,0xffb9ba);
            ink.oval(7*s,-5,1.65,1.65,gold);
        }
        c.restore();
    }
}

inline void Wardrobe::neck(Ink ink, const Rig& r, const CatRig& rig, const Dress& d, double sway) {
    auto& c=ink.c;
    int scarf=d.gear[3], bow=d.gear[4], bell=d.gear[2];
    // Wrap the band around the neck bone. Its pattern rotates with the animal,
    // while only the visible arc receives a hem and embroidered details.
    const Vec right=r.F.dir({1,0,0});
    const Vec axis=CatRig::nrm(CatRig::lerpV(r.F.dir({0,1,0}),
        CatRig::nrm(CatRig::sub(r.head,r.chest)),.52));
    const Vec front=CatRig::nrm(CatRig::cross(right,axis));
    const auto up=CatRig::project(axis);
    const double crouch=1.-CatRig::smooth(r.head.y-r.root.y,16.,29.);
    const auto center=CatRig::bez(r.chest,r.neckCtl,r.head,.14+.21*crouch);
    const double radius=(14.7-.8*crouch)*std::clamp(anatomy(r.coat).girth,.88,1.17);
    const double face=CatRig::project(front).depth, side=CatRig::project(right).depth;
    const double az=std::atan2(side,face);
    auto point=[&](double theta){
        auto p=CatRig::add(center,right,radius*std::sin(theta));
        p=CatRig::add(p,front,radius*std::cos(theta));
        return CatRig::project(CatRig::add(p,axis,-1.4*std::cos(theta)-1.6*std::cos(theta-az)));
    };
    auto exposed=[&](auto p){
        const double excess=rig.depthAt(p.x,p.y,1)-p.depth;
        return CatRig::smooth(3.-excess,0.,3.);
    };
    const bool cloak=!scarf && !bow && !bell && d.gear[6]>=160 && d.gear[6]<=162;
    const uint32_t fabric=scarf ? (d.colors[3] ? d.colors[3] : scarf==130?0xc5493d:scarf==131?0x5a91b3:0x388b83)
        : bow ? (d.colors[4]?d.colors[4]:bow==141?0xbf3d5b:bow==142?0xeda0a2:0x644a84)
        : cloak ? (d.colors[6]?d.colors[6]:d.gear[6]==160?0x6898bc:d.gear[6]==161?0x4d406e:0xd94e42) : 0xad3843;
    const double half=scarf?3.45:cloak?2.35:1.25;
    constexpr int steps=14;
    const double arc=1.52;
    auto prev=point(az-arc);
    double previous=exposed(prev);
    for(int i=1;i<=steps;++i) {
        const double angle=arc*(2.*i/steps-1.);
        auto p=point(az+angle);
        const double opacity=exposed(p);
        if(opacity+previous>.05){
            const double x=half*up.x,y=half*up.y;
            c.save(); c.setGlobalAlpha(c.globalAlpha()*.5*(opacity+previous));
            const uint32_t shade=dye(fabric,dark,.4*(1.-std::cos(angle-.1)));
            ink.shape({{prev.x+x,prev.y+y},{p.x+x,p.y+y},{p.x-x,p.y-y},{prev.x-x,prev.y-y}},shade,shade,.72);
            ink.shape({{prev.x-x,prev.y-y},{p.x-x,p.y-y}},0,dye(fabric,dark,.65),.98);
            if(scarf) ink.shape({{prev.x+x,prev.y+y},{p.x+x,p.y+y}},0,dye(shade,cream,.4),.98);
            c.restore();
        }
        prev=p; previous=opacity;
    }
    const double tilt=std::atan2(up.x,-up.y);
    if(scarf) for(int i=0;i<14;i++){
        const double theta=i*Ink::turn/14, depth=std::cos(theta-az);
        if(depth<.24) continue;
        const auto p=point(theta);
        const double opacity=exposed(p)*CatRig::smooth(depth,.24,.64);
        if(opacity<.02) continue;
        c.save(); c.translate(p.x,p.y); c.rotate(tilt); c.scale(depth,1.);
        c.setGlobalAlpha(c.globalAlpha()*opacity);
        if (scarf==130) ink.shape({{-1,-1.9},{1,1.9}},0,cream,1.1);
        if (scarf==131) ink.oval(0,0,2.,1.24,cream);
        if (scarf==132) ink.star(0,0,2.35,gold,4);
        c.restore();
    }
    const auto clasp=point(0);
    const double opacity=exposed(clasp)*CatRig::smooth(face,-.27,-.04);
    if(opacity<.02) return;
    c.save(); c.translate(clasp.x,clasp.y); c.rotate(tilt*.68);
    c.setGlobalAlpha(c.globalAlpha()*opacity);
    if(cloak){
        ink.oval(0,1,4.65,4.65,dye(fabric,dark,.28),gold,0,1.1);
        if(d.gear[6]==160) ink.oval(0,1,1.35,3.3,cream,0,.65);
        if(d.gear[6]==161) ink.star(0,1,3.65,gold);
        if(d.gear[6]==162) ink.shape({{-2.5,2.4},{0,-.6},{2.5,2.4}},0,cream,1.35);
    }
    if(scarf){
        const double flow=4.+3.8*sway+side*7.;
        c.save(); c.translate(4.,1.); c.rotate(.12*sway);
        c.beginPath(); c.moveTo(-3,-2); c.quadraticCurveTo(-2,7,flow,13);
        c.lineTo(flow+2,10); c.lineTo(flow+6,12); c.quadraticCurveTo(4,5,3,-1);
        c.closePath(); ink.paint(fabric,dye(fabric,dark,.7),1.);
        c.beginPath(); c.moveTo(0,1); c.quadraticCurveTo(0,6,flow+1,9);
        ink.paint(0,dye(fabric,cream,.42),1.2); c.restore();
        ink.oval(3.,0,3.4,3.2,dye(fabric,cream,.12),dye(fabric,dark,.57));
    }
    if (bow) {
        uint32_t fill = d.colors[4]?d.colors[4]:bow==141?0xbf3d5b:bow==142?0xeda0a2:0x644a84;
        c.save(); c.scale(.43+.57*std::max(0.,face),1.); c.rotate(sway*.075);
        if (bow==143) {
            ink.oval(0,1,5.,5.,fill,dark); ink.oval(-1,1,3.2,3.2,gold);
            ink.oval(.6,-.2,2.8,2.8,fill);
        } else {
            for(double s : {-1.,1.}) {
                if (bow==141) ink.shape({{0,0},{6*s,1},{7*s+2*sway,10},{4*s+2*sway,8},{2*s+sway,10}},dye(fill,dark,.24),dark);
                if (bow==142) {
                    for(int k:{-1,1}) ink.oval(4*s,k*2.8,5,3.1,dye(fill,k>0?dark:cream,.18),dark,k*s*.48,.9);
                } else {
                    c.beginPath(); c.moveTo(0,-1); c.quadraticCurveTo(12*s,-11,10*s,3);
                    c.quadraticCurveTo(9*s,6,0,1); c.closePath(); ink.paint(fill,dye(fill,dark,.7),1.);
                    ink.shape({{2*s,0},{8*s,-2},{6*s,1}},dye(fill,dark,.37));
                }
            }
            ink.oval(0,0,3,3,bow==142?gold:fill,dark);
            if (bow==140) ink.star(0,0,3.2,gold);
        }
        ink.oval(-1.,-1.6,1.,.65,cream); c.restore();
    }
    if (!bell) { c.restore(); return; }
    c.rotate(sway*.33-.38*tilt);
    const double y = bow ? 10. : 7.;
    uint32_t metal=d.colors[2]?d.colors[2]:bell==122?0x4d5671:gold;
    ink.oval(0,y-4.6,1.65,2.1,0,dye(metal,dark,.48),0,1.25);
    ink.oval(0,y,4.65,4.45,dye(metal,dark,.45),dark);
    ink.oval(-.5,y-.9,3.95,3.35,metal);
    if (bell==121) ink.star(0,y,3.6,0xac5624);
    else {
        ink.shape({{-3.8,y},{3.8,y}},0,dark,.95);
        ink.oval(0,y+2.1,1,1,bell==122?cream:dark);
    }
    ink.oval(-1.65,y-2.25,1.13,.69,cream,0,-.5);
    c.restore();
}

inline void Wardrobe::tail(Ink ink, int id, uint32_t color, double sway) {
    auto& c=ink.c;
    c.rotate(sway*(id==171?.06:.27));
    if (!color) color=id==170?0xbf414d:id==171?0xffc86e:0x4b986b;
    if (id==170) {
        for (double s : {-1.,1.}) {
            c.beginPath(); c.moveTo(0,0); c.bezierCurveTo(8*s,-9,10*s,3,6*s,3);
            c.quadraticCurveTo(3*s,3,0,0); c.closePath(); ink.paint(color,dye(color,dark,.67));
            ink.shape({{0,0},{s*6,-1},{s*4,1}},dye(color,cream,.39));
            c.beginPath(); c.moveTo(0,0); c.quadraticCurveTo(s*2,6,s*5+3*sway,8);
            ink.paint(0,color,2.4);
        }
        ink.oval(0,0,2.4,2.4,gold,dark);
    } else if (id==171) {
        for(int i=0;i<7;++i){
            double a=i*Ink::turn/7,x=4.7*std::cos(a),y=4.25*std::sin(a);
            ink.oval(x,y,2.12,2.55,dye(color,dark,.17+.16*std::sin(a)),dark,0,.68);
            ink.oval(x-.58,y-.75,.73,.85,cream);
        }
    } else {
        c.beginPath(); c.moveTo(-1,1); c.quadraticCurveTo(-4,-8,8,-10);
        c.quadraticCurveTo(10,0,-1,1); c.closePath(); ink.paint(color,dye(color,dark,.63));
        c.beginPath(); c.moveTo(0,0); c.quadraticCurveTo(5,0,7,-8); c.closePath(); ink.paint(dye(color,cream,.31));
        ink.shape({{-1,1},{6,-7}},0,cream,.94);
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
        const double ca=std::cos(angle),sa=std::sin(angle);
        const double hem=std::max(11.,.78*length);
        mask.assign(rig.FA_*rig.pA_,2.f);
        for(int y=0;y<rig.pA_;++y) for(int x=0;x<rig.FA_;++x) {
            auto i=y*rig.FA_+x;
            if (rig.partSDF_[0][i] > .1f) continue;
            const double u=rig.mq_+x*rig.uq_,v=rig.qV_+y*rig.uq_;
            if (rig.depthAt(u,v,1) > rig.depthAt(u,v,~1)+.2) continue;
            const double h=(v-a.y)*ca-(u-a.x)*sa;
            const double t=(u-a.x)*ca+(v-a.y)*sa+.011*h*h;
            mask[i]=static_cast<float>(std::max({double(rig.partSDF_[0][i]),-7.-t,t-hem}));
        }
        rig.blurSDF(mask.data(),1,nullptr);
        rig.marchingSquares(mask.data(),0.,2,nullptr);
        if (rig.msContourCount_) {
            c.save(); rig.traceContours(c);
            uint32_t vest=d.colors[5]?d.colors[5]:d.gear[5]==150?0xe3a037:d.gear[5]==151?0x3182aa:0x67538b;
            const auto trim=dye(vest,dark,.39), thread=dye(vest,cream,.54);
            ink.paint(vest,trim,.74); c.clip(); c.translate(a.x,a.y); c.rotate(angle);
            for(int i=-2;i<6;++i) {
                double x=i*8.;
                if(d.gear[5]==150) {
                    c.beginPath(); c.moveTo(x-5,-22); c.quadraticCurveTo(x+5,0,x-5,22);
                    ink.paint(0,thread,2.8);
                }
                if(d.gear[5]==151) for(double v:{-9.,0.,9.}) {
                    const double start=x-.011*v*v;
                    c.beginPath(); c.moveTo(start,v); c.quadraticCurveTo(start+4,v+4.3,start+8,v); ink.paint(0,cream,1.45);
                }
                if(d.gear[5]==152) for(double v:{-12.,0.,12.}) ink.star(x-.011*v*v,v+(i%2)*4.,v==0?3.2:2.3,cream,4);
            }
            for(double edge:{-6.,hem-1.1}) {
                c.beginPath(); c.moveTo(edge-5,-22); c.quadraticCurveTo(edge+5,0,edge-5,22);
                ink.paint(0,trim,3.3); ink.paint(0,thread,1.05);
            }
            c.setGlobalAlpha(c.globalAlpha()*.21);
            c.beginPath(); c.moveTo(-12,-7*up); c.quadraticCurveTo(12,-13*up,hem+2,-6*up);
            c.lineTo(hem+2,-24*up); c.lineTo(-12,-24*up); c.closePath(); ink.paint(dark);
            c.restore();
        }
    }
    if (!d.gear[6] || d.gear[6]>=163 || length<4 || toward.depth < -.48) return;
    auto shoulder=CatRig::lerpV(r.chest,r.pelvis,.23);
    auto start=CatRig::project(CatRig::add(shoulder,r.back,12.5));
    const double gap=rig.depthAt(start.x,start.y,1)-start.depth;
    const double show=CatRig::smooth(11.-gap,0.,9.)*CatRig::smooth(toward.depth,-.48,-.08)*CatRig::smooth(length,4.,11.);
    if (show<.02) return;
    const double end=std::clamp(length*.84+4.,15.,46.);
    const double spread=CatRig::smooth(toward.depth,.16,.92);
    c.save(); c.translate(start.x,start.y); c.rotate(angle); c.scale(1.,up);
    c.setGlobalAlpha(c.globalAlpha()*show);
    uint32_t cloth=d.colors[6]?d.colors[6]:d.gear[6]==160?0x6898bc:d.gear[6]==161?0x4d406e:0xd94e42;
    const auto hem=dye(cloth,dark,.55), light=dye(cloth,cream,.4);
    const double lift=6.+sway*3.6+5.*spread,drop=-11.+sway*2.5;
    // Gather at the shoulder, then open the far fold as the back turns into view.
    c.beginPath(); c.moveTo(-3,2+4*spread); c.quadraticCurveTo(end*.48,6+5*spread,end,lift);
    c.quadraticCurveTo(end-5,lift*.36,end-1,-2); c.quadraticCurveTo(end-6,-7,end-3,drop);
    c.bezierCurveTo(end*.56,drop-1,2,-15,-4,-4); c.closePath(); ink.paint(cloth,hem,1.25);
    c.beginPath(); c.moveTo(-3,-4); c.quadraticCurveTo(end*.4,-10,end-3,drop);
    c.quadraticCurveTo(end*.23,drop-1,-3,-4); c.closePath(); ink.paint(hem);
    c.beginPath(); c.moveTo(-2,1); c.quadraticCurveTo(end*.42,4+spread*4,end-2,lift-1.4); ink.paint(0,light,1.25);
    ink.oval(-1,-1,2.5,3.1,gold,hem,0,.76); ink.oval(-1.6,-.35,.87,1.,cream);
    for(double x : {.25,.52,.78}) {
        const double y=-2.5+x*(sway*2.+2.8*spread), size=std::min(1.,end/29.);
        if (d.gear[6]==160) ink.oval(x*end,y,4.3*size,1.46,cream,0,-.68);
        if (d.gear[6]==161) ink.star(x*end,y,3.1*size,gold,4,.14*sway);
        if (d.gear[6]==162) ink.shape({{x*end-3*size,y+2},{x*end,y-2},{x*end+3*size,y+2}},0,light,1.5);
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
        double phase=Ink::turn*j/count + (calm?.46*std::sin(now*.00075+id*.3):now*.0011);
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
