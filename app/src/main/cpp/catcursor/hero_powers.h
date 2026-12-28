// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Urbo Saha
// C++ port of Powers.Go, Bolt and Burst from windows/Powers.cs (MIT)
// https://github.com/URBO-SAHA/cat-cursor-windows/blob/1d70abe29040fa999f9dfc1a9355c2ca77f93f73/windows/Powers.cs
#pragma once

// Included inside namespace cat. Positions are in rig units relative to the
// current feet. Moving the origin by -delta keeps old sparks fixed in the world.
class HeroPowers {
    using Pt = Ink::Pt;
    enum Power { Lightning = 7, Fire, Ice, Quake, Shadow, Stars };
    enum Glow { Flame, Flake, Rock, Smoke, Star, Ring };
    struct Bit {
        Glow kind;
        Pt p, v;
        double life, r, grow, turn, spin;
        uint32_t color;
        double age = 0, floor = 0;
    };
    struct Arc {
        Pt pts[8];
        int segments;
        double life, w, age;
        uint32_t color;
    };
    struct Step { Pt p; double age; bool on; };
    static constexpr double memory = .34;
    static constexpr int maxBits = 48, maxArcs = 14, maxSteps = 64;
    Bit bits[maxBits]{};
    Arc arcs[maxArcs]{};
    Step trail[maxSteps]{};
    int bitCount = 0, arcCount = 0, stepCount = 0;
    int kind = 0;
    uint32_t main = 0, second = 0, seed = 0x1788bacu;
    Pt previous{};
    double lastMs = 0, burstMs = -100000, clock = 0, nextIdle = 1.5, owed = 0;
    bool quiet = false, running = false;

    double random(double a, double b) {
        seed ^= seed << 13; seed ^= seed >> 17; seed ^= seed << 5;
        return a + (b-a)*(seed / 4294967296.);
    }
    bool chance(double p) { return random(0,1) < p; }
    Bit& add(Bit b) {
        // Drop an older particle before a new cue. No allocation during a run.
        if (bitCount == maxBits) {
            int oldest = 0;
            for (int i=1; i<bitCount; ++i) if (bits[i].age > bits[oldest].age) oldest = i;
            bits[oldest] = bits[--bitCount];
        }
        return bits[bitCount++] = b;
    }
    Bit& flame(Pt p, double k = 1) {
        return add({Flame,p,{random(-14,14)*k,-random(28,85)*k},random(.3,.62),
                    random(9,17)*k,-20,0,0,chance(.6) ? main : second});
    }
    Bit& smoke(Pt p, double k = 1) {
        return add({Smoke,p,{random(-16,16)*k,-random(2,26)*k},random(.5,.95),
                    random(9,16)*k,12,random(0,6),random(-2,2),chance(.7) ? second : main});
    }
    void rock(Pt p, Pt v, double floor) {
        add({Rock,p,v,random(.55,.9),random(4,8),-1,random(0,6),random(-9,9),main,0,floor});
    }
    void bolt(Pt a, Pt b, double width, double life, uint32_t color) {
        if (arcCount == maxArcs) return;
        auto& arc = arcs[arcCount++];
        arc.segments = kind == Ice ? 1 : 7;
        arc.life = life; arc.w = width; arc.age = 0; arc.color = color;
        const double dx = b.x-a.x, dy = b.y-a.y, len = std::max(1.,std::hypot(dx,dy));
        for (int i=0; i<=arc.segments; ++i) {
            const double t = double(i)/arc.segments;
            const double j = i == 0 || i == arc.segments ? 0 : random(-1,1)*std::min(9.,len*.2);
            arc.pts[i] = {a.x+dx*t-dy/len*j, a.y+dy*t+dx/len*j};
        }
    }
    void burst(Pt p, double big) {
        auto around = [&](double count, auto emit) {
            const int n = int(count*big);
            const double offset = random(0,6);
            for (int i=0; i<n; ++i) {
                double g = offset + i*Ink::turn/n + random(-.2,.2);
                emit(std::cos(g),std::sin(g),i);
            }
        };
        // Open the first frame a little so even a paused preview shows the cue.
        auto spread = [&](double x, double y) { return Pt{p.x+12*x,p.y+9*y}; };
        switch (kind) {
        case Lightning:
            around(7,[&](double x,double y,int i) {
                const double len = random(26,52)*big;
                bolt(p,{p.x+x*len,p.y+y*len*.75},1.5,random(.14,.3),i%2 ? second : main);
            });
            add({Ring,p,{},.22,6,130*big,0,0,main});
            break;
        case Fire:
            around(16,[&](double x,double y,int) {
                flame(spread(x,y)).v = {x*random(50,130)*big,y*random(30,80)*big-35};
            });
            break;
        case Ice:
            around(8,[&](double x,double y,int) {
                double len = random(16,30)*big;
                bolt(p,{p.x+x*len,p.y+y*len*.7},2.6,.4,main);
            });
            around(8,[&](double x,double y,int) {
                add({Flake,spread(x,y),{x*random(40,110),y*random(30,80)-20},.75,
                     random(4,7),-3,0,random(-4,4),main});
            });
            break;
        case Quake:
            add({Ring,p,{},.42,5,120*big,0,0,main});
            add({Ring,p,{},.56,3,85*big,0,0,second});
            around(9,[&](double x,double y,int) {
                rock(spread(x,y),{x*random(50,130),-random(110,230)*big},random(-4,10));
            });
            break;
        case Shadow:
            around(12,[&](double x,double y,int) {
                smoke(spread(x,y)).v = {x*random(40,100)*big,y*random(25,60)*big};
            });
            break;
        case Stars:
            around(12,[&](double x,double y,int i) {
                add({Star,spread(x,y),{x*random(60,150)*big,y*random(50,110)*big},
                     random(.45,.8),random(8,15),-9,random(-.5,.5),random(-2,2),i%3 ? main : second});
            });
            break;
        }
    }
    void emitTrail(Pt from, double dist) {
        if (kind == Lightning) return;
        owed += std::min(16.,dist/(kind == Fire ? 3.2 : kind == Shadow ? 4.5 : 6.)+.25);
        for (; owed>=1; --owed) {
            const double u = random(0,1);
            Pt at{from.x*u+random(-9,9),from.y*u-random(8,48)};
            switch (kind) {
            case Fire: flame(at); break;
            case Ice:
                if (chance(.55)) add({Flake,at,{random(-20,20),random(-15,25)},random(.6,1.1),
                                      random(3,6.5),-1,random(0,3),random(-2,2),main});
                else add({Smoke,{at.x,from.y*u+random(-5,2)},{},.9,random(4,8),-4,0,0,0xeaf8ff});
                break;
            case Quake:
                if (chance(.35)) rock({at.x,from.y*u-3},{random(-60,60),-random(60,150)},from.y*u+random(-4,6));
                else add({Smoke,{at.x,from.y*u-random(0,6)},{random(-14,14),-random(5,24)},
                          .55,random(4,8),12,0,0,0xcbb79c});
                break;
            case Shadow: smoke(at); break;
            case Stars:
                add({Star,at,{random(-18,18),random(-18,18)},random(.5,1),random(6,13),-7,
                     random(-.4,.4),random(-1,1),chance(.65) ? main : second});
                break;
            }
        }
    }
    void advance(Pt shift, double dt) {
        const double drag = std::exp(-2.2*dt);
        int kept = 0;
        for (int i=0; i<bitCount; ++i) {
            auto& b = bits[i];
            b.age += dt; b.r += b.grow*dt; b.turn += b.spin*dt;
            if (b.age >= b.life || b.r <= 0) continue;
            if (b.kind == Rock) b.v.y += 620*dt;
            b.p.x += shift.x+b.v.x*dt; b.p.y += shift.y+b.v.y*dt;
            b.floor += shift.y;
            if (b.kind == Rock && b.p.y > b.floor) {
                b.p.y = b.floor; b.v.y *= -.35; b.v.x *= .6;
            }
            b.v.x *= drag;
            if (b.kind != Rock) b.v.y *= drag;
            bits[kept++] = b;
        }
        bitCount = kept;
        kept = 0;
        for (int i=0; i<arcCount; ++i) {
            auto& arc = arcs[i];
            arc.age += dt;
            if (arc.age >= arc.life) continue;
            for (int j=0; j<=arc.segments; ++j) {
                arc.pts[j].x += shift.x; arc.pts[j].y += shift.y;
            }
            arcs[kept++] = arc;
        }
        arcCount = kept;
        kept = 0;
        for (int i=stepCount == maxSteps ? 1 : 0; i<stepCount; ++i) {
            auto& step = trail[i];
            step.age += dt;
            if (step.age > memory) continue;
            step.p.x += shift.x; step.p.y += shift.y;
            trail[kept++] = step;
        }
        stepCount = kept;
    }
    void idle() {
        nextIdle = clock+random(.35,1.1);
        const double side = chance(.5) ? 1 : -1;
        const Pt p{side*random(26,37),-30+random(-26,18)};
        switch (kind) {
        case Lightning: bolt(p,{p.x+side*random(8,20),p.y+random(-20,20)},1,.16,chance(.5) ? main : second); break;
        case Fire: flame(p,.7); break;
        case Ice: add({Flake,{p.x,p.y-26},{random(-6,6),22},1.6,4,-1.5,0,1,main}); break;
        case Shadow: smoke({p.x,-6},.8); break;
        case Stars: add({Star,p,{0,-9},.9,9,-5,0,.8,main}); break;
        }
    }
    void step(const Dress& d, double now, bool cue, bool fast) {
        const Pt feet{d.worldX,d.worldY};
        const bool calm = d.reduceFlash || d.lowPower;
        const bool reset = d.hero != kind || now < lastMs || calm != quiet;
        if (!reset && now == lastMs) return;
        const double elapsed = reset ? 0 : (now-lastMs)*.001;
        Pt shift = reset ? Pt{} : Pt{previous.x-feet.x,previous.y-feet.y};
        const double dist = std::hypot(shift.x,shift.y);
        const bool jump = elapsed > .55 || dist > 220;
        if (reset || jump) {
            bitCount = arcCount = stepCount = 0;
            owed = clock = 0; nextIdle = 1.5;
            if (reset) { burstMs = -100000; seed = 0x1788bacu; }
            kind = d.hero; quiet = calm;
        }
        lastMs = now; previous = feet;
        if (quiet) { running = false; return; }
        const double dt = jump ? 0 : elapsed/std::clamp(d.trail,.6,1.6);
        clock += dt;
        running = fast || (d.walking && !jump && dist > 170*std::max(.001,elapsed));
        if (jump) shift = {};
        // A run preview animates on the spot. Real world deltas always win.
        if (fast && dist < .001 && dt > 0)
            shift = {-std::sin(d.heading)*320*elapsed,-std::cos(d.heading)*210*elapsed};
        advance(shift,dt);
        if (kind == Lightning) {
            // Keep just the starting point while stationary once the trail fades.
            if (!running && !std::any_of(trail,trail+stepCount,[](const Step& s){return s.on;}))
                stepCount = 0;
            trail[stepCount++] = {{},0,running && dt>0};
        }
        if (running && dt > 0) emitTrail(shift,std::hypot(shift.x,shift.y));
        if (cue && now-burstMs >= d.cooldownMs) {
            burstMs = now;
            const double size = std::clamp(d.burstScale,1.,1.5);
            const Pt origin = size == 1.3 ? Pt{0,-30} : Pt{33*std::sin(d.heading),33*.42*std::cos(d.heading)};
            burst(origin,size);
        }
        if (d.resting && !running && clock >= nextIdle) idle();
    }
public:
    bool active() const { return kind != 0; }
    void draw(Ink ink, const Dress& d, double now, bool cue, bool fast);
};
