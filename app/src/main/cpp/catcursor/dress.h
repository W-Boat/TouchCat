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
    double worldX = 0, worldY = 0;
    double heading = 0;
    double burstScale = 1;
    bool walking = false, resting = false;
};

#include "hero_powers.h"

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
    static void hat(Ink ink, int id, uint32_t cloth, double face, double turn, double swing, double pitch, double time);
    static void fins(Ink ink, const Rig& r, CatRig& rig, uint32_t tint, double time);
    static void feelers(Ink ink, uint32_t tint, double sway, double turn);
    static void lenses(Ink ink, const Rig& r, const CatRig& rig, int id, uint32_t color);
    static void neck(Ink ink, const Rig& r, CatRig& rig, const Dress& outfit, double sway);
    static void tail(Ink ink, int id, uint32_t color, double sway);
    static void clothes(Ink ink, const Rig& r, CatRig& rig, const Dress& outfit, double sway);
    void particles(Ink ink, const Dress& outfit, double now, bool burst, bool fast);
    double lastBurst_ = -100000;
    HeroPowers powers_;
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
        } else if (powers_.active()) powers_ = {};
        rig.draw(c, pose, o);
        if (std::none_of(outfit.gear.begin(),outfit.gear.end(),[](int id){return id>0;})) return;
        const auto& r = rig.anchors_;
        const auto& slot = outfit.gear;
        const auto& colors = outfit.colors;
        c.save(); c.translate(o.x, o.y); c.scale(o.scale,o.scale);
        if (slot[6] == 163) fins(ink,r,rig,colors[6],now*.003);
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
        if (slot[2] || slot[3] || slot[4]) {
            neck(ink,r,rig,outfit,energy*(.7*std::sin(now*.0061-.65)+.3*std::sin(now*.009)));
        }
        if (slot[1]) lenses(ink,r,rig,slot[1],colors[1]);
        if (slot[0]) {
            at(r.hp(0,19.5,1.),r.hy,true,headSize);
            c.setGlobalAlpha(c.globalAlpha()*crownVisibility());
            hat(ink,slot[0],colors[0],dir.depth,turn,sway,up.depth,now*.001); c.restore();
        }
        c.restore();
    }
};

inline void Wardrobe::fins(Ink ink, const Rig& r, CatRig& rig, uint32_t tint, double time) {
    auto& c=ink.c;
    const auto center=CatRig::project(CatRig::bez(r.chest,r.mid,r.pelvis,.31));
    const auto back=CatRig::project(r.back);
    const auto axis=CatRig::project(r.F.dir({1,0,0}));
    const double spread=CatRig::smooth(r.head.y-r.root.y,16.,33.);
    if (spread < .05) return;
    // Counter-wound outer rectangle clips to the outside of the actual fur,
    // including the strip occupied by the sticker border in the animal pass.
    c.save(); rig.marchingSquares(rig.xA_.data(),-.38,1,nullptr); rig.traceContours(c);
    const double x0=rig.mq_-45.,y0=rig.qV_-35.;
    const double x1=rig.mq_+rig.FA_*rig.uq_+45.,y1=rig.qV_+rig.pA_*rig.uq_+35.;
    c.moveTo(x0,y0); c.lineTo(x1,y0); c.lineTo(x1,y1); c.lineTo(x0,y1); c.closePath(); c.clip();
    const double cx=center.x+back.x*9.,cy=center.y+back.y*9.;
    c.translate(cx,cy);
    const auto sea=tint ? tint : 0x248d9a;
    for (double side : {-1.,1.}) {
        const double wave=std::sin(time+side*.45);
        const double away=CatRig::smooth(-side*axis.depth,.18,.8);
        const double sx=side*(.63+.37*std::abs(axis.x))*(.78+.22*spread)*(1.-.58*away);
        const double sy=(.57+.43*spread)*(1.-.55*away),rot=wave*.105+.12*(1.-spread);
        // Fade the whole far wing before only the separate tips clear the head.
        auto clearance=[&](double u,double v){
            const double x=cx+sx*(u*std::cos(rot)-v*std::sin(rot));
            const double y=cy+sy*(u*std::sin(rot)+v*std::cos(rot));
            const double gx=(x-rig.mq_)/rig.uq_,gy=(y-rig.qV_)/rig.uq_;
            if (gx<0 || gx>=rig.FA_-1 || gy<0 || gy>=rig.pA_-1) return 7.;
            const auto* p=rig.xA_.data()+int(gy)*rig.FA_+int(gx);
            return CatRig::mix(CatRig::mix(p[0],p[1],gx-int(gx)),CatRig::mix(p[rig.FA_],p[rig.FA_+1],gx-int(gx)),gy-int(gy));
        };
        const double show=CatRig::smooth(std::max(clearance(29,-13),clearance(27,-7)),.1,5.)*spread;
        if (show<.02) continue;
        c.save(); c.setGlobalAlpha(c.globalAlpha()*show); c.scale(sx,sy); c.rotate(rot);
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
    c.restore();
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

#include "headwear.h"

inline void Wardrobe::neck(Ink ink, const Rig& r, CatRig& rig, const Dress& d, double sway) {
    auto& c=ink.c;
    int scarf=d.gear[3], bow=d.gear[4], bell=d.gear[2];
    // Wrap the band around the neck bone. Its pattern rotates with the animal,
    // while only the visible arc receives a hem and embroidered details.
    const Vec right=r.F.dir({1,0,0});
    const Vec neckLine=CatRig::nrm(CatRig::sub(r.head,r.chest));
    const Vec axis=CatRig::nrm(CatRig::lerpV(r.F.dir({0,1,0}),neckLine,.55));
    const Vec front=CatRig::nrm(CatRig::cross(right,axis));
    const auto up=CatRig::project(axis);
    const double crouch=1.-CatRig::smooth(CatRig::dot(CatRig::sub(r.head,r.chest),r.F.dir({0,1,0})),3.,15.);
    const auto center=CatRig::bez(r.chest,r.neckCtl,r.head,.14+.21*crouch);
    const double radius=(14.7+2.3*r.up-.8*crouch)*std::clamp(anatomy(r.coat).girth,.88,1.17)*r.F.kx;
    const double face=CatRig::project(front).depth, side=CatRig::project(right).depth;
    const double az=std::atan2(side,face);
    auto point=[&](double theta){
        auto p=CatRig::add(center,right,radius*std::sin(theta));
        const double facing=std::cos(theta);
        p=CatRig::add(p,front,radius*facing);
        return CatRig::project(CatRig::add(p,axis,-1.4*std::cos(theta)-1.6*std::cos(theta-az)));
    };
    auto exposed=[&](auto p){
        const double excess=rig.depthAt(p.x,p.y,1)-p.depth;
        return CatRig::smooth(4.-excess,0.,3.);
    };
    const bool cloak=!scarf && !bow && !bell && d.gear[6]>=160 && d.gear[6]<=162;
    const uint32_t bowTint=d.colors[4]?d.colors[4]:bow==144?0xd93b48:bow==141?0xbf3d5b:bow==142?0xeda0a2:0x644a84;
    const uint32_t fabric=scarf ? (d.colors[3] ? d.colors[3] : scarf==130?0xc5493d:scarf==131?0x5a91b3:0x388b83)
        : bow ? bowTint
        : cloak ? (d.colors[6]?d.colors[6]:d.gear[6]==160?0x6898bc:d.gear[6]==161?0x4d406e:0xd94e42) : 0xad3843;
    const double half=scarf?3.45:cloak?2.35:1.25;
    constexpr int steps=20;
    const double arc=1.52;
    std::array<CatRig::Proj2,steps+1> points;
    std::array<double,steps+1> coverage;
    double span=0.;
    for(int i=0;i<=steps;++i){
        points[i]=point(az+arc*(2.*i/steps-1.));
        coverage[i]=exposed(points[i]);
        if(i) span+=.5*(coverage[i]+coverage[i-1])*std::hypot(points[i].x-points[i-1].x,points[i].y-points[i-1].y);
    }
    const double band=CatRig::smooth(span,8.,15.);
    for(int i=1;i<=steps;++i) {
        const double angle=arc*(2.*i/steps-1.);
        const auto& prev=points[i-1]; const auto& p=points[i];
        const double opacity=band*.5*(coverage[i]+coverage[i-1]);
        if(opacity>.03){
            const double x=half*up.x,y=half*up.y;
            c.save(); c.setGlobalAlpha(c.globalAlpha()*opacity);
            const uint32_t shade=dye(fabric,dark,.4*(1.-std::cos(angle-.1)));
            ink.shape({{prev.x+x,prev.y+y},{p.x+x,p.y+y},{p.x-x,p.y-y},{prev.x-x,prev.y-y}},shade,shade,.85);
            ink.shape({{prev.x-x,prev.y-y},{p.x-x,p.y-y}},0,dye(fabric,dark,.65),.98);
            if(scarf) ink.shape({{prev.x+x,prev.y+y},{p.x+x,p.y+y}},0,dye(shade,cream,.4),.98);
            c.restore();
        }
    }
    const double tilt=std::atan2(up.x,-up.y);
    if(scarf) for(int i=0;i<14;i++){
        const double theta=i*Ink::turn/14, depth=std::cos(theta-az);
        if(depth<.24) continue;
        const auto p=point(theta);
        const double opacity=band*exposed(p)*CatRig::smooth(depth,.24,.64);
        if(opacity<.02) continue;
        c.save(); c.translate(p.x,p.y); c.rotate(tilt); c.scale(depth,1.);
        c.setGlobalAlpha(c.globalAlpha()*opacity);
        if (scarf==130) ink.shape({{-1,-1.9},{1,1.9}},0,cream,1.1);
        if (scarf==131) ink.oval(0,0,2.,1.24,cream);
        if (scarf==132) ink.star(0,0,2.35,gold,4);
        c.restore();
    }
    const auto clasp=point(0);
    const double opacity=exposed(clasp)*CatRig::smooth(face,-.23,.03);
    if(opacity<.02) return;
    c.save();
    // A grooming paw can cross the knot without obscuring its anchor. Clip
    // the pendant separately so its chain passes behind the nearer paw.
    const auto left=CatRig::project(r.legs[0].foot),rightPaw=CatRig::project(r.legs[1].foot);
    if(std::max(left.depth,rightPaw.depth)>clasp.depth-4. &&
        std::min(std::hypot(left.x-clasp.x,left.y-clasp.y),std::hypot(rightPaw.x-clasp.x,rightPaw.y-clasp.y))<24.) {
        auto& occlusion=rig.coatMasks_[2];
        occlusion.assign(rig.FA_*rig.pA_,2.f);
        for(int y=0;y<rig.pA_;++y) {
            const double v=rig.qV_+y*rig.uq_;
            if(std::abs(v-clasp.y)>24.) continue;
            for(int x=0;x<rig.FA_;++x) {
                const double u=rig.mq_+x*rig.uq_;
                const int i=y*rig.FA_+x;
                if(std::abs(u-clasp.x)>24. || std::min(rig.partSDF_[1][i],rig.partSDF_[2][i])>.5) continue;
                occlusion[i]=float(std::clamp(clasp.depth+1.-rig.depthAt(u,v,~6),-2.,2.));
            }
        }
        rig.marchingSquares(occlusion.data(),0.,1,nullptr);
        if(rig.msContourCount_) {
            rig.traceContours(c);
            c.moveTo(clasp.x-30.,clasp.y-30.); c.lineTo(clasp.x+30.,clasp.y-30.);
            c.lineTo(clasp.x+30.,clasp.y+30.); c.lineTo(clasp.x-30.,clasp.y+30.); c.closePath(); c.clip();
        }
    }
    c.translate(clasp.x,clasp.y); c.rotate(tilt);
    c.setGlobalAlpha(c.globalAlpha()*opacity);
    if(cloak){
        ink.oval(0,1,4.65,4.65,dye(fabric,dark,.28),gold,0,1.1);
        if(d.gear[6]==160) ink.oval(0,1,1.35,3.3,cream,0,.65);
        if(d.gear[6]==161) ink.star(0,1,3.65,gold);
        if(d.gear[6]==162) ink.shape({{-2.5,2.4},{0,-.6},{2.5,2.4}},0,cream,1.35);
    }
    if(scarf){
        const double flow=4.+3.8*sway+side*5.;
        c.save(); c.translate(bow?10.5*face+side*3.:4.,bow?-1.:1.); c.rotate(.12*sway);
        if (bow) c.scale(.79,.83);
        c.beginPath(); c.moveTo(-3,-2); c.quadraticCurveTo(-2,7,flow,13);
        c.lineTo(flow+2,10); c.lineTo(flow+6,12); c.quadraticCurveTo(4,5,3,-1);
        c.closePath(); ink.paint(fabric,dye(fabric,dark,.7),1.);
        c.beginPath(); c.moveTo(0,1); c.quadraticCurveTo(0,6,flow+1,9);
        ink.paint(0,dye(fabric,cream,.42),1.2);
        ink.oval(0,0,3.4,3.2,dye(fabric,cream,.12),dye(fabric,dark,.57)); c.restore();
    }
    if (bow) {
        const uint32_t fill=bowTint;
        c.save(); c.scale(.32+.68*std::max(0.,face),1.); c.rotate(sway*.075);
        if (scarf) c.scale(.82,.85);
        if (bow==144) {
            // KuroCat (MIT), qianyiai, src/wardrobeAccessories.ts, drawNeck2D
            // f4612ebe9b24cb2c695b54764b9dc677cc4577c7, red-bowtie.
            // Fit the central section of the curved strap to our projected collar.
            const double hw=20., edgeX=hw-1., turnX=-side*3.;
            const double ctrlX=turnX*1.4, midX=ctrlX*.5;
            c.scale(.56,.56);c.translate(-midX,-2.2);
            if(!scarf) {
                c.beginPath();c.moveTo(-edgeX,-5);c.quadraticCurveTo(ctrlX,9,edgeX,-5);
                ink.paint(0,fill,4.6);
            }
            c.translate(midX,2.2); c.beginPath();
            for(double s:{-1.,1.}) {
                c.moveTo(0,0); c.lineTo(s*19,-9.5); c.lineTo(s*19,9.5); c.closePath();
            }
            ink.paint(fill); c.setStrokeStyle(RGBA::fromHex(0,89));c.setLineWidth(1.8);c.stroke();
            for(double s:{-1.,1.}) {
                ink.shape({{0,0},{17*s,-2},{15*s,3}},dye(fill,dark,.23));
                ink.shape({{5*s,-2.5},{17*s,-7.8},{17*s,-6}},dye(fill,cream,.33));
            }
            ink.oval(0,0,5.2,5.2,0xf5c842);
        } else if (bow==143) {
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
    c.rotate(sway*.24-.33*std::sin(tilt));
    const double y = bow ? (bow==141?13.:11.) : 7.;
    uint32_t metal=d.colors[2]?d.colors[2]:bell==122?0x4d5671:gold;
    if (bow) ink.shape({{0,2.8},{0,y-4.6}},0,dye(metal,dark,.34),1.25);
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

#include "garments.h"

#include "hero_effects.h"

} // namespace cat
