// SPDX-License-Identifier: MIT
// New abilities 7–12 adapt Powers.Sparks from windows/Powers.cs (MIT)
// Copyright (c) 2026 Urbo Saha
// https://github.com/URBO-SAHA/cat-cursor-windows/blob/1d70abe29040fa999f9dfc1a9355c2ca77f93f73/windows/Powers.cs
// All shapes below use TouchCat Ink, with no external artwork or shaders.
#pragma once

inline void HeroPowers::draw(Ink ink, const Dress& d, double now, bool cue, bool fast) {
    if (d.hero < Lightning || d.hero > Stars || !(d.strength > 0)) {
        kind = 0;
        return;
    }
    constexpr uint32_t tones[] = {0x307ee9,0xf04f22,0x199dc6,0x96613e,0x4d396f,0xf2a51c};
    constexpr uint32_t accents[] = {0x62d2fa,0xff922d,0x86e9ff,0xe8aa56,0x9670b9,0xff7197};
    const int index = d.hero-Lightning;
    const auto tone = d.heroColor ? d.heroColor : tones[index];
    if (main != tone) kind = 0;
    main = tone; second = accents[index];
    step(d,now,cue,fast);
    auto& c = ink.c;
    const double alpha = c.globalAlpha()*d.strength;
    // Sprite anchor is centered horizontally and at most 65% down the tile.
    // Feather the last few units before the margin, including stroke widths.
    const double half = .5*std::min(c.width(),c.height())/c.getTransformScale()-2;
    auto fade = [&](Pt p,double rx,double ry) {
        double edge = std::min({half-std::abs(p.x)-rx,half+p.y-ry,.66*half-p.y-ry});
        return std::clamp(edge/12.,0.,1.);
    };
    auto sprite = [&](Glow shape,Pt p,double r,double angle,uint32_t color,double opacity) {
        if (r < .6) return;
        const double a = alpha*opacity*fade(p,r+2,r+2);
        if (a < .004) return;
        c.save(); c.translate(p.x,p.y); c.scale(r,r); c.rotate(angle); c.setGlobalAlpha(a);
        switch (shape) {
        case Flame:
            c.beginPath(); c.moveTo(-.19,-1);
            c.bezierCurveTo(.11,-.84,.18,-.52,.22,-.26);
            c.lineTo(.44,-.45); c.bezierCurveTo(.99,.4,.32,.89,0,.9);
            c.bezierCurveTo(-.82,.89,-.75,.08,-.49,-.2);
            c.lineTo(-.39,.1); c.quadraticCurveTo(-.11,-.33,-.19,-1);
            c.closePath(); ink.paint(color);
            c.beginPath(); c.moveTo(.01,-.12); c.bezierCurveTo(.04,.18,.55,.55,0,.81);
            c.bezierCurveTo(-.39,.71,-.38,.46,.01,-.12); c.closePath(); ink.paint(0xffe76b);
            break;
        case Flake:
            c.beginPath();
            for (int j=0;j<6;++j) {
                c.moveTo(0,0); c.lineTo(0,-1);
                c.moveTo(-.24,-.76); c.lineTo(0,-.54); c.lineTo(.24,-.76);
                c.rotate(Ink::turn/6);
            }
            ink.paint(0,color,.19); ink.oval(0,0,.2,.2,0xedffff);
            break;
        case Rock:
            ink.shape({{-.93,.11},{-.53,-.74},{.35,-.9},{.91,-.09},{.64,.61},{-.28,.83}},color);
            ink.shape({{-.93,.11},{-.53,-.74},{.35,-.9},{.02,-.16}},second);
            c.setGlobalAlpha(a*.6);
            ink.shape({{.02,-.16},{.91,-.09},{.64,.61},{-.28,.83}},0x594036);
            break;
        case Smoke:
            c.beginPath(); c.moveTo(-.89,.18);
            c.bezierCurveTo(-1,-.16,-.82,-.46,-.48,-.46);
            c.bezierCurveTo(-.28,-1,.5,-1,.61,-.34);
            c.bezierCurveTo(1.1,-.11,.88,.6,.54,.59);
            c.bezierCurveTo(.14,1,-.81,.73,-.89,.18); c.closePath(); ink.paint(color);
            if (kind == Shadow) {
                c.setGlobalAlpha(a*.72);
                c.beginPath(); c.moveTo(-.66,.28); c.bezierCurveTo(.15,.9,.91,-.51,.13,-.51);
                c.bezierCurveTo(-.27,-.51,-.38,-.06,0,.03);
                c.bezierCurveTo(.2,-.58,.53,.43,-.66,.28); c.closePath(); ink.paint(0xe6c6ff);
            }
            break;
        case Star:
            ink.star(0,0,1,color,4); ink.star(0,0,.51,0xfff9dd,4);
            break;
        case Ring: break; // Ground rings are ellipses, drawn separately below.
        }
        c.restore();
    };
    auto line = [&](Pt a,Pt b,double width,uint32_t color,double opacity) {
        const double margin = width+1;
        const auto edge = std::min(fade(a,margin,margin),fade(b,margin,margin));
        if (alpha*opacity*edge < .01) return;
        c.setGlobalAlpha(alpha*opacity*edge);
        ink.shape({a,b},0,color,width);
    };
    c.save();
    // A small pair of marks keeps idle previews legible even between emissions.
    const double wave = quiet ? 0 : std::sin(clock*2.6)*3;
    const double amount = quiet ? .55 : (bitCount || arcCount || running) ? .43 : .93;
    for (int j=0;j<2;++j) {
        Pt p = j ? Pt{36,-29-wave} : Pt{-37,-39+wave};
        const double r = j ? 5.5 : 7.6;
        if (kind == Lightning) {
            c.save(); c.translate(p.x,p.y); c.scale(r,r);
            c.setGlobalAlpha(alpha*amount*fade(p,r+1,r+1));
            ink.shape({{.03,-1},{-.65,.12},{-.09,.09},{-.3,1},{.68,-.22},{.14,-.18},{.52,-1}},main,0xe0faff,.09);
            c.restore();
        } else {
            constexpr Glow marks[] = {Flame,Flake,Rock,Smoke,Star};
            if (kind == Quake) p.y = j ? 1 : -5+wave;
            sprite(marks[index-1],p,r*(kind == Shadow ? 1.3 : 1.),.18*j,main,amount);
        }
    }
    // Evenly sample the most recent continuous run. Use a time-indexed noise
    // field so repeated renders of a paused clock never redraw the kinks.
    if (kind == Lightning && stepCount > 1) {
        Step path[62];
        int count = 0;
        double carry = 0;
        for (int i=stepCount-1;i>0 && count<62;--i) {
            if (!trail[i].on) { if (count) break; continue; }
            const auto &a = trail[i], &b = trail[i-1];
            const double dx = b.p.x-a.p.x, dy = b.p.y-a.p.y, len = std::hypot(dx,dy);
            if (len <= .01) continue;
            for (;carry<=len && count<62;carry+=13) {
                double u = carry/len;
                path[count++] = {{a.p.x+dx*u,a.p.y+dy*u},a.age+(b.age-a.age)*u,true};
            }
            carry -= len;
        }
        const uint32_t epoch = static_cast<uint32_t>(clock/.045);
        auto noise = [&](int n,int i) {
            uint32_t z = (epoch*256+(n%4)*64+i+1)*0x9e3779b9u;
            z ^= z>>16; z *= 0x7feb352du; z ^= z>>15;
            return z/2147483648.-1.;
        };
        constexpr double heights[] = {50,34,20,8};
        for (int core=0;core<2;++core) for (int n=0;n<4 && count>1;++n) {
            auto at = [&](int i) {
                const double k = std::min(1.,i/3.);
                return Pt{path[i].p.x+noise(n+1,i)*6*k,path[i].p.y-heights[n]+noise(n,i)*11*k};
            };
            const auto color = core ? 0xf0fcffu : n%2 ? second : main;
            Pt a = at(0);
            for (int i=0;i<count-1;++i) {
                Pt b = at(i+1);
                const double f = 1-path[i].age/memory;
                if (f <= .02) break;
                const double opacity = std::min(1.,f*1.6);
                line(a,b,(core ? .8 : n==1 ? 3. : 2.)*f,color,opacity);
                if (!core && i>1 && std::abs(noise(n+2,i))>.86)
                    line(a,{a.x+noise(n,i+1)*18,a.y+noise(n+3,i)*20},1.1*f,color,opacity);
                a = b;
            }
        }
    }
    for (int i=0;i<bitCount;++i) {
        const auto& b = bits[i];
        const bool smoke = b.kind == Smoke;
        const double opacity = std::min(1.,(1-b.age/b.life)*(smoke ? 1.2 : 2.2));
        if (b.kind == Ring) {
            const double ry = b.r*(kind == Quake ? .33 : .8);
            const auto a = alpha*opacity*fade(b.p,b.r+2,ry+2);
            if (a > .004) {
                c.setGlobalAlpha(a);
                ink.oval(b.p.x,b.p.y,b.r,ry,0,b.color,0,1.9);
            }
        } else {
            const double size = smoke ? .83 : b.kind == Flame || b.kind == Star ? .73 : 1.;
            const double angle = b.kind == Flame ? std::clamp(b.v.x*.007,-.72,.72) : b.turn;
            sprite(b.kind,b.p,b.r*size,angle,b.color,opacity*(smoke ? .55 : 1.));
        }
    }
    for (int core=0;core<2;++core) for (int i=0;i<arcCount;++i) {
        const auto& arc = arcs[i];
        const double opacity = std::min(1.,(1-arc.age/arc.life)*1.8);
        if (kind == Ice) {
            const Pt a = arc.pts[0], b = arc.pts[1];
            const double dx = b.x-a.x, dy = b.y-a.y, k = arc.w/std::max(1.,std::hypot(dx,dy));
            const double edge = std::min(fade(a,4,4),fade(b,4,4));
            if (edge <= 0) continue;
            const Pt left{a.x+.39*dx-dy*k,a.y+.39*dy+dx*k};
            const Pt right{a.x+.39*dx+dy*k,a.y+.39*dy-dx*k};
            c.setGlobalAlpha(alpha*opacity*edge);
            if (core) ink.shape({a,left,b},0xeaffff);
            else ink.shape({a,left,b,right},arc.color,arc.color,.8);
            continue;
        }
        for (int j=0;j<arc.segments;++j) {
            const auto width = arc.w*(1-.8*j/arc.segments)*(core ? .58 : 1.9);
            line(arc.pts[j],arc.pts[j+1],width,core ? 0xeaffff : arc.color,opacity);
        }
    }
    c.restore();
}

inline void Wardrobe::particles(Ink ink, const Dress& outfit, double now, bool burst, bool fast) {
    if (outfit.hero >= 7 && outfit.hero <= 12) {
        powers_.draw(ink,outfit,now,burst,fast);
        return;
    }
    if (powers_.active()) powers_ = {};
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
