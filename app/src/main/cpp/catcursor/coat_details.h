// SPDX-License-Identifier: MIT
#pragma once

#include "cat_rig.h"

namespace cat {

inline CatPose CatRig::coatPose(CatPose p, CatCoat coat) {
    // The paw clips lift first and emit impact only after contact. Use the
    // reach of a swat as well, so the expression follows the complete stroke.
    double awake = (1.0 - clamp(p.fx.zzz, 0.0, 1.0)) * smooth(p.head.y, 18.0, 34.0);
    double impact = clamp(std::max(p.fx.impactL, p.fx.impactR), 0.0, 1.0);
    double lift = smooth(std::max(p.legFL.y, p.legFR.y), 23.0, 45.0);
    double reach = smooth(std::max(p.legFL.z, p.legFR.z), 31.0, 42.0)
                 * (1.0 - smooth(std::min(p.legFL.z, p.legFR.z), 28.0, 38.0));
    double paw = std::max({lift * .55, reach * .68, impact});
    double call = clamp(std::max(p.mouth.open, p.fx.meow), 0.0, 1.0);
    double reaction = awake * std::max(call, paw);
    p.mouth.open = awake * std::max(call, paw * .45);

    avoidUprightTail(p, awake);

    if (coat >= CatCoat::BrownDog) {
        const auto a = anatomy(coat);
        // Scale leg targets and spine together. Raised paws keep their reach relative to the shoulder.
        const double ratio = mix(1., a.back, 1. - smooth(p.chest.y - p.pelvis.y, 10., 25.));
        const double front = p.chest.z * (ratio - 1), rear = p.pelvis.z * (ratio - 1);
        p.head.y += p.chest.y * (a.height - 1.);
        p.pelvis.y *= a.height; p.chest.y *= a.height;
        p.pelvis.z += rear; p.chest.z += front;
        p.head.z += front;
        p.head.pitch -= (6 * awake + 10 * reaction) * DEG;
        for (int i=0; i<4; ++i) {
            p.leg(i).z += i < 2 ? front : rear;
            p.leg(i).y *= a.height;
        }
        if (coat == CatCoat::Pug) { p.tail.curlUp += 150 * DEG; p.tail.lift += 32 * DEG; }
        if (coat == CatCoat::RedFox) p.tail.lift -= 12 * DEG;
        if (canine(coat)) p.head.roll += awake * 5 * DEG;
    } else if (coat == CatCoat::MaoDie) {
        p.head.pitch = mix(p.head.pitch - 7.0 * DEG * awake, -26.0 * DEG, reaction);
        p.head.y += 2.7 * reaction;
        for (auto ear : {&p.earL, &p.earR}) {
            ear->splay = mix(ear->splay + 11.0 * DEG * awake, 63.0 * DEG, reaction);
            ear->pitch = mix(ear->pitch + 5.0 * DEG * awake, 39.0 * DEG, reaction);
        }
        p.eyes.happy *= 1.0 - reaction;
        p.mouth.open = reaction;
    } else if (coat == CatCoat::Melon) {
        p.head.roll += DEG * (6.0 * awake + 7.5 * reaction);
        p.head.pitch = mix(p.head.pitch - 7.0 * DEG * awake, -18.0 * DEG, reaction);
        p.earL.splay += 9.0 * DEG * (awake + reaction);
        p.earR.splay += 5.0 * DEG * awake;
    } else {
        p.head.pitch = mix(p.head.pitch - 5.0 * DEG * awake, -17.0 * DEG, reaction);
        p.earL.splay += 8.0 * DEG * awake;
        p.earR.splay += 8.0 * DEG * awake;
    }
    return p;
}

// Reuse the silhouette grid and its depth equation. Painting the foremost
// surface at each sample keeps the same coat on a limb as it crosses the
// chest or face, including when the cat turns its back or curls up to sleep.
inline void CatRig::drawCoatDetails(Canvas2D& ctx, const SolvedRig& rig, const CatPose& pose,
                                    const CoatStyle& style, bool hi) {
    const int count = FA_ * pA_;
    const int layers = rig.beretStart < 0 ? 3 : 5;
    for (int i = 0; i < layers; ++i) coatMasks_[i].assign(count, 1.0f);
    constexpr uint8_t none = 255;
    static_assert(MAX_ELL < none);
    coatSurface_.assign(count, none);
    // buildSDF has finished using eA_ as a blur buffer.
    std::fill_n(eA_.begin(), count, -1e6f);
    for (int i = 0; i < ellCount_; ++i) {
        double rx = std::sqrt(cXX_[i]) + 3.0, ry = std::sqrt(cYY_[i]) + 3.0;
        int x0 = std::max(0, static_cast<int>((ex_[i] - rx - mq_) / uq_));
        int x1 = std::min(FA_ - 1, static_cast<int>((ex_[i] + rx - mq_) / uq_));
        int y0 = std::max(0, static_cast<int>((ey_[i] - ry - qV_) / uq_));
        int y1 = std::min(pA_ - 1, static_cast<int>((ey_[i] + ry - qV_) / uq_));
        for (int y = y0; y <= y1; ++y) {
            double dy = qV_ + y * uq_ - ey_[i];
            for (int x = x0; x <= x1; ++x) {
                int k = y * FA_ + x;
                if (xA_[k] > 2.1f) continue;
                double dx = mq_ + x * uq_ - ex_[i];
                double d = 1.0 - dx * dx * invXX_[i] - 2.0 * dx * dy * invXY_[i] - dy * dy * invYY_[i];
                // Extrapolate a narrow skirt over the smooth joins between
                // adjacent ellipsoids. The outer clip cuts off the excess.
                if (d * rAvg_[i] < -8.0) continue;
                double z = ez_[i] + dzX_[i] * dx + dzY_[i] * dy +
                           (d > 0 ? std::sqrt(d * dzVar_[i]) : d * rAvg_[i]);
                if (z > eA_[k]) {
                    eA_[k] = static_cast<float>(z);
                    coatSurface_[k] = static_cast<uint8_t>(i);
                }
            }
        }
    }

    const CatCoat coat = rig.coat;
    const bool ginger = coat == CatCoat::MaoDie, smoke = coat == CatCoat::Smoke;
    const bool gold = coat == CatCoat::Golden, seal = coat == CatCoat::Siamese;
    const bool melon = coat == CatCoat::Melon, tux = coat == CatCoat::Tuxedo;
    const Vec3 spine = nrm(sub(rig.chest, rig.pelvis));
    const Vec3 right = nrm(cross(rig.back, spine));
    const Vec3 forward = rig.F.dir({0, 0, 1});
    const Vec3 up = rig.F.dir({0, 1, 0});
    Vec3 legAxis[4];
    for (int i = 0; i < 4; ++i) legAxis[i] = nrm(sub(rig.legs[i].knee, rig.legs[i].foot));

    // Inverse of the head basis, including nonuniform root squash and breed
    // proportions. Head coordinates are independent of camera yaw and roll.
    const double inv = 1.0 / dot(rig.hx, cross(rig.hy, rig.hz));
    const Vec3 hx = add({}, cross(rig.hy, rig.hz), inv);
    const Vec3 hy = add({}, cross(rig.hz, rig.hx), inv);
    const Vec3 hz = add({}, cross(rig.hx, rig.hy), inv);
    struct EarFrame { Vec3 base, axis, right, front; double length; } ears[2];
    for (int i = 0; i < 2; ++i) {
        const auto& ear = i == 0 ? pose.earL : pose.earR;
        auto tip = earSample(i ? -1.0 : 1.0, ear, 0, rig.earLength);
        Vec3 base{i ? -15.0 : 15.0, 13.0, -2.0};
        Vec3 axis = sub({tip.x, tip.y, tip.z}, base);
        Vec3 across = nrm({std::cos(tip.b), std::sin(tip.b), 0.0});
        ears[i] = {base, nrm(axis), across, nrm(cross(across, axis)), vlen(axis)};
    }

    // Positive distances lie inside a marking. Trace subcell boundaries with
    // marching squares and use the same anti-aliasing as the outer contour.
    auto field = [](double v) { return static_cast<float>(clamp(-v, -1.5, 1.5)); };
    for (int y = 0, k = 0; y < pA_; ++y) {
        double sy = qV_ + y * uq_;
        for (int x = 0; x < FA_; ++x, ++k) {
            const int i = coatSurface_[k];
            if (i == none) continue;
            const int part = part_[i];
            const double depth = eA_[k];
            const Vec3 world{mq_ + x * uq_, depth * SE - sy * CE, depth * CE + sy * SE};
            double dark = -2, light = -2, pink = -2;

            if (part == PART_BODY) {
                const Vec3 d = sub(world, rig.spine);
                const double side = dot(d, right), back = dot(d, rig.back), along = dot(d, spine);
                const double chest = dot(sub(world, rig.chest), forward);
                const double height = dot(sub(world, rig.chest), up);
                if (melon) {
                    // Asymmetric cow spots sweep over one shoulder and the opposite hip.
                    dark = std::max(10.0 - std::hypot(along - 8, side + 8),
                                    14.5 - std::hypot((along + 12) * .9, side - 6));
                    dark = std::min(dark, back + 4.0);
                } else if (tux) {
                    light = std::min(chest - 6, 8.0 + .32 * clamp(height, -17, 14) - std::abs(side));
                    dark = back - 6;
                } else {
                    light = std::max(std::min(-back - 10, 9.0 - std::abs(side)),
                                     std::min(chest - 4, 11.0 - std::abs(side)));
                    if (ginger || smoke) {
                        double bend = (smoke ? .024 : -.014) * side * side;
                        double stripe = std::abs(std::remainder(along + bend, smoke ? 12.5 : 9.6));
                        dark = std::min({(smoke ? 2.55 : 2.0) + back * .055 - stripe, back + 3, 22.0 - std::abs(along)});
                    } else if (gold) dark = back + .25 * std::abs(side) - 9.0;
                }
            } else if (part < PART_TAIL) {
                const auto& leg = rig.legs[part - 1];
                const double h = dot(sub(world, leg.foot), legAxis[part - 1]);
                if (seal) dark = (leg.front ? 12.5 : 10.0) - h;
                else {
                    light = (tux ? 6.0 : gold ? 4.0 : 7.0) + (leg.front ? 1.5 : 0) - h;
                    if (melon && part == 1) dark = 4.8 - std::abs(h - 13.5);
                    if (ginger || smoke) dark = 1.55 - std::abs(h - 12.8);
                }
            } else if (part == PART_TAIL) {
                // Interpolate the position along the bent tail rather than
                // locking ring edges to individual sphere centers.
                double t = (i - rig.tailStart) * (hi ? .5 : 1.0);
                int n = std::min(TAIL_N - 1, static_cast<int>(t));
                Vec3 tangent = sub(rig.tail[n + 1], rig.tail[n]);
                t = n + dot(sub(world, rig.tail[n]), tangent) / std::max(.01, dot(tangent, tangent));
                if (seal || tux || melon) dark = 2;
                if (melon) light = (t - 10.0) * 4;
                if (gold) dark = (t - 9.0) * 4;
                if (ginger || smoke) {
                    dark = 4 * std::max(t - 10.7, .44 - std::abs(std::remainder(t - 1.0, 2.3)));
                    if (ginger) light = (t - 10.7) * 4;
                }
            } else {
                Vec3 d = sub(world, rig.head);
                Vec3 p{dot(d, hx), dot(d, hy), dot(d, hz)};
                double ax = std::abs(p.x);
                if (rig.beretStart >= 0 && i >= rig.beretStart) {
                    // Slanted mint beret with meridian stripes and a dark brim.
                    Vec3 v = sub(p, BERET);
                    double u = v.x - BERET_TILT * v.y;
                    double h = v.y + BERET_TILT * v.x;
                    double lon = std::atan2(u / 13.8, v.z / 11.5);
                    double stripe = std::cos(7.0 * lon + .27 * std::sin(h * .85));
                    coatMasks_[3][k] = -1.0f;
                    coatMasks_[4][k] = field(std::min({h + 3.1, 7.3 - h, 3.0 * (stripe + .32)}));
                } else if (part >= PART_EARL) {
                    const auto& ear = ears[part - PART_EARL];
                    Vec3 v = sub(p, ear.base);
                    double t = dot(v, ear.axis) / ear.length;
                    double w = std::abs(dot(v, ear.right));
                    pink = std::min({dot(v, ear.front) - .8, (t - .21) * ear.length,
                                     (1.0 - t) * 8.6 - w - .9});
                    if (seal || melon || tux) dark = 2;
                    else dark = (t - .83) * ear.length;
                } else if (melon) {
                    dark = std::max(11.3 - std::hypot((p.x + 14) * .95, p.y - 5),
                                    p.y - 12.0 - .22 * p.z + .42 * p.x);
                    dark = std::max(dark, -p.z - 9.0 + .24 * p.y);
                } else if (seal) {
                    // Seal points narrow toward the forehead and chin.
                    double mask = 15.8 - std::hypot(ax * .82, p.y * 1.16 + 2.5);
                    dark = std::min(p.z - 5.0, std::max(mask, 8.6 - std::hypot(ax - 13.3, p.y - 3.5)));
                } else if (tux) {
                    double blaze = 3.7 - .52 * p.y - ax;
                    light = std::min(p.z - 3.0, std::max(blaze, 7.9 - std::hypot(ax - 6.0, p.y + 10.5)));
                    dark = 2.5 - p.z;
                } else {
                    double cheek = (ginger ? 9.8 : 8.2) - std::hypot(ax - 5.9, p.y + 9.3);
                    light = std::min(p.z - 4.5, std::max(cheek, -p.y - 10.8));
                    if (gold) {
                        dark = p.y - 13 - .26 * p.z - .025 * p.x * p.x;
                        light = std::max(light, std::min(p.z - 7.0, 8.8 - std::hypot(ax - 11, p.y - 3.0)));
                    } else {
                        double band = std::min(ax, std::abs(ax - 6.2 - .12 * (p.y - 10)));
                        double taper = (smoke ? 2.1 : 1.7) + .105 * (p.y - 13.0);
                        dark = std::min(p.y - (p.z > 0 ? 8.2 : 1.4), taper - band);
                        double slash = 1.35 - std::abs(std::abs(p.y + 2.1 - .24 * (ax - 18)) - 3.3);
                        dark = std::max(dark, std::min(slash, ax - 19.0));
                    }
                }
            }
            if (coat >= CatCoat::BrownDog) {
                const bool fox = coat == CatCoat::RedFox, rabbit = coat == CatCoat::DwarfRabbit;
                const bool bear = coat == CatCoat::BrownBear, hamster = coat == CatCoat::SyrianHamster;
                const bool pug = coat == CatCoat::Pug, dach = coat == CatCoat::Dachshund;
                if (part == PART_SKULL) {
                    Vec3 v = sub(world, rig.head);
                    double a = std::abs(dot(v,hx)), b = dot(v,hy), z = dot(v,hz);
                    double snout = std::min(z - 6, 10.2 - std::hypot(a * .67, b + 7));
                    dark = -2; light = snout;
                    if (fox || hamster || rabbit) {
                        light = std::max(light, std::min(z + 2., -b - 8. + .39 * a));
                        if (!fox) light = std::max(light, std::min(z - 7., (hamster ? 6.4 : 3.4) - a - b * .12));
                    } else if (pug) {
                        dark = std::min(z - 5., std::max(snout + 2., 8.7 - std::hypot(a-12., b-2.)));
                        light = -2;
                        dark = std::max(dark, std::min({z - 5., 10. - a, 1.4 - std::abs(b - 11. + .22*a)}));
                    } else if (dach || bear) {
                        light = std::min(z - 9., 8.3 - std::hypot(a*.71, b + 6.));
                        if (dach) light = std::max(light, std::min(z-6., 2.7-std::hypot((a-11)*.72,b-10.)));
                    } else if (coat == CatCoat::BrownDog) {
                        light = std::max(light, std::min(z - 6., 5.1 - a - b * .14));
                        dark = std::min(z - 5., 10. - std::hypot(dot(v,hx)-13., b-5.));
                    }
                } else if (part >= PART_EARL && !fox) {
                    dark = rabbit || hamster ? -2 : 2;
                    double x0 = mq_ + x*uq_ - ex_[i], y0 = sy - ey_[i];
                    double r = x0*x0*invXX_[i] + 2*x0*y0*invXY_[i] + y0*y0*invYY_[i];
                    pink = canine(coat) ? -2 : std::min((.46-r)*12., (project(rig.hz).depth-.06)*18.);
                } else if (part == PART_TAIL && (fox || rabbit)) light = rabbit ? 2 : (i-rig.tailStart)*(hi ? 1. : 2.)-15;
                else if (part > 0 && part < PART_TAIL && (fox || bear || pug)) {
                    const auto& leg = rig.legs[part - 1];
                    const double h = dot(sub(world, leg.foot), legAxis[part - 1]);
                    dark = (fox ? 10. : 3.) - h;
                    light = -2;
                    if (!fox && leg.front) {
                        // Keep the two forepaws distinct across the smoothed join in a sit.
                        const double inward = dot(sub(world, leg.foot), right) * (part == 1 ? -1. : 1.);
                        light = std::min((bear ? 5.5 : 4.) - h, 5. - inward);
                        dark = -2;
                    }
                } else if (part == PART_BODY && (bear || dach || pug)) light = -2;
            }
            if (rig.pattern > 0 || coat < CatCoat::MaoDie) {
                if (part == PART_BODY) {
                    auto v = sub(world, rig.spine);
                    double u = dot(v, spine), w = dot(v, right);
                    dark = rig.pattern == 2 ? 2.1 - std::abs(std::remainder(u - w*w*.015, 10.)) :
                        rig.pattern == 3 || rig.pattern == 0 ? 5.6 - std::hypot(std::remainder(u + .44*w, 17.), std::remainder(w, 13.)) : -2;
                    dark = std::min(dark, dot(v,rig.back) + 6.);
                    light = -2;
                } else if (coat < CatCoat::BrownDog && part <= PART_SKULL) dark = light = -2;
            }
            coatMasks_[0][k] = field(dark);
            coatMasks_[1][k] = field(light);
            coatMasks_[2][k] = field(pink);
        }
    }
    const RGBA colors[] = {style.palette.stripe, style.bib, style.innerEar,
                           RGBA::fromHex(0x23705A), RGBA::fromHex(0x88E4AE)};
    for (int i = 0; i < layers; ++i) {
        // Suppress isolated subpixel specks where two curved surfaces meet.
        blurSDF(coatMasks_[i].data(), hi ? 2 : 1, nullptr);
        marchingSquares(coatMasks_[i].data(), 0.0, hi ? 3 : 2, nullptr);
        if (!msContourCount_) continue;
        traceContours(ctx);
        ctx.setFillStyle(colors[i]);
        ctx.fill();
    }
}

inline void CatRig::drawCoatFace(Canvas2D& ctx, const SolvedRig& rig, const CatPose& p,
                                const CoatStyle& style, double scale, bool hi, const PhotoCoat* eyes) const {
    const auto& pal = style.palette;
    const double alpha = ctx.globalAlpha();
    const bool hiss = rig.coat == CatCoat::MaoDie;
    const bool melon = rig.coat == CatCoat::Melon;
    const bool seal = rig.coat == CatCoat::Siamese;
    const double mouth = clamp(p.mouth.open, 0, 1);
    const double pixel = .88 / scale;
    const int steps = hi ? 32 : 20;
    const RGBA ink = RGBA::fromHex(0x39252A);

    // All outlines are in local tangent coordinates. Map every point back to
    // the skull, rejecting the back face and any nearer paw, tail or ear.
    auto path = [&](const auto& d, int n, auto sample, RGBA color, double stroke = 0.0) {
        int count = 0;
        bool pen = false;
        ctx.beginPath();
        for (int i = 0; i <= n; ++i) {
            auto [x, y] = sample(static_cast<double>(i) / n);
            auto pt = d(x, y);
            if (!pt.ok) {
                if (stroke > 0) pen = false;
                continue;
            }
            if (pen) ctx.lineTo(pt.u, pt.v);
            else ctx.moveTo(pt.u, pt.v);
            pen = true;
            ++count;
        }
        if (stroke > 0 && count >= 2) {
            ctx.setStrokeStyle(color);
            ctx.setLineWidth(std::max(pixel, stroke));
            ctx.stroke();
        } else if (!stroke && count >= 3) {
            ctx.closePath();
            ctx.setFillStyle(color);
            ctx.fill();
        }
    };
    auto oval = [&](const auto& d, double x, double y, double w, double h, RGBA color) {
        path(d, w < 2 ? 10 : steps, [=](double t) {
            return std::pair{x + w * std::cos(t * TAU), y + h * std::sin(t * TAU)};
        }, color);
    };

    for (double side : {-1.0, 1.0}) {
        if (p.eyes.dizzy > .5) break; // The original spiral animation is shared by all coats.
        auto skull = makeDecal(rig, side * .51, .174);
        auto eye = [&](double x, double y) { return skull.eval(x, y); };
        auto center = eye(0, 0);
        double vis = smooth(center.f, .035, .29);
        if (vis <= 0.0) continue;
        ctx.setGlobalAlpha(alpha * vis);
        double happy = clamp(p.eyes.happy, 0, 1);
        if (melon && side < 0) happy *= 1.0 - mouth;
        double open = clamp(p.eyes.open, 0, 1.14) * (1.0 - happy);
        double tilt = side * (hiss ? .12 + .23 * mouth : seal ? .17 : .045);
        const bool animal = rig.coat >= CatCoat::BrownDog;
        double size = rig.eyeScale * (animal && rig.coat != CatCoat::Pug ? .78 : 1.);
        double width = (melon ? 6.3 : 6.0) * size;
        double height = (seal ? 4.9 : hiss ? 5.1 - mouth * 1.6 : 5.9) * open * size;
        RGBA lid = melon && side < 0 ? pal.eye : pal.lid;
        if (open < .17) {
            path(eye, 12, [=](double t) {
                double q = 2 * t - 1;
                return std::pair{width * q, (1 - q * q) * (happy * 5.0 - 2.1)};
            }, lid, 1.65);
            continue;
        }
        auto iris = [&](double w, double h, RGBA col) {
            path(eye, steps, [=](double t) {
                double x = std::cos(t * TAU), y = std::sin(t * TAU);
                double pinch = (seal || hiss) ? .3 : .07;
                return std::pair{w * x, h * y * (1 - pinch * x * x) + tilt * w * x};
            }, col);
        };
        iris(width + .95, height + .92, pal.pupil);
        iris(width, height, eyes ? eyes->iris(side < 0 ? 0 : 1) : pal.eye);
        double dx = clamp(p.eyes.lookX, -1, 1) * 1.2;
        double dy = clamp(p.eyes.lookY, -1, 1) * height * .12 + dx * tilt;
        double pupil = hiss ? 2.3 + mouth * 1.35 : melon ? 4.15 : seal ? 2.9 : 3.55;
        // Keep a readable band of the sampled iris even on a small visitor sprite.
        oval(eye, dx, dy, (animal && !eyes ? 4.45 : pupil) * size, height * .88, pal.pupil);
        if (height > 2.0) {
            oval(eye, dx - 1.45, dy + height * .4, 1.28, 1.22, RGBA::fromHex(0xFFFEF1));
            if (hi) oval(eye, dx + 1.3, dy - height * .36, .58, .58, RGBA::fromHex(0xDCE8E6));
        }
    }

    const double snout = anatomy(rig.coat).muzzle;
    auto skull = makeDecal(rig, 0, -.245, .45);
    const double facing = project(rig.hz).depth / vlen(rig.hz);
    auto face = [&](double x, double y) -> DecalPt {
        if (snout <= 0) return skull.eval(x, y);
        // Follow the muzzle ellipsoid, keeping the nose and lips on one continuous
        // surface when the head tilts. The skull decal's depth ramp shears the nose.
        const double u = x / (rig.coat == CatCoat::RedFox ? 9. : 12.6), v = y / 8.6;
        const double r = 1. / std::sqrt(1. + u*u + v*v);
        auto pt = project(rig.hp(x*r, -6.3 + y*r, 17. + .55*snout + (6. + .5*snout)*r));
        return {pt.x, pt.y, facing, depthAt(pt.x, pt.y, 1 << PART_SKULL) < pt.depth + .45};
    };
    auto nose = face(0, 2.65);
    double visible = snout > 0 ? smooth(facing, .05, .38) : smooth(nose.f, .045, .29);
    const double noseFront = snout > 0 ? smooth(facing, .38, .85) : 1.;
    if (noseFront < 1) {
        auto tip = project(rig.hp(0, -3.6, 22.3 + snout));
        double side = smooth(project(rig.hz).depth, -.45, -.02);
        if (side > 0 && depthAt(tip.x, tip.y, 0) < tip.depth + 6.5) {
            ctx.setGlobalAlpha(alpha * side * (1-noseFront));
            ctx.beginPath(); ctx.arc(tip.x, tip.y, vlen(rig.hy)*3.65, 0, TAU);
            ctx.setFillStyle(style.nose); ctx.fill();
            ctx.setGlobalAlpha(alpha);
        }
    }
    if (visible > 0) {
        ctx.setGlobalAlpha(alpha * visible);
        const double w = (hiss ? 9.6 : 7.1) * std::sqrt(mouth);
        const double h = (hiss ? 12.0 : 9.8) * mouth;
        if (mouth > .075) {
            path(face, steps, [=](double t) {
                double u = std::cos(t * TAU), v = std::sin(t * TAU);
                return std::pair{w * u * (1 + .17 * v), 1.0 - h * .48 + v * h * .57};
            }, pal.mouth);
            oval(face, 0, .9 - h * .72, w * .63, h * .245, RGBA::fromHex(0xF38D91));
            if (hiss && mouth > .3) {
                for (double s : {-1., 1.}) {
                    path(face, 3, [=](double t) {
                        if (t < .2 || t > .8) return std::pair{s * w * .79, .9 - .12 * h};
                        if (t < .5) return std::pair{s * w * .39, 1.0};
                        return std::pair{s * w * .51, 1.0 - h * .42};
                    }, RGBA::fromHex(0xFFFBE9));
                }
            }
        }
        if (melon) {
            double tongue = (1.0 - clamp(p.fx.zzz, 0, 1)) * smooth(p.head.y, 19.0, 33.0);
            if (tongue > .01) {
                double length = (4.9 + 8.2 * mouth) * tongue;
                double x = .55 + mouth;
                oval(face, x, .3 - length * .5, 3.4 + mouth, length * .59, RGBA::fromHex(0xF48192));
                path(face, 5, [=](double t) { return std::pair{x - .35 + t * .48, .25 - length * .52 * t}; },
                     RGBA::fromHex(0xBC5069), .72);
            }
        }
        RGBA lip = seal ? RGBA::fromHex(0xD4AB96) : ink;
        for (double s : {-1.0, 1.0}) {
            path(face, 7, [=](double t) {
                return std::pair{s * (4.0 + mouth * 1.55) * t, .95 - (1 - mouth) * 5.5 * t * (1 - t)};
            }, lip, .98);
            if (hi && (hiss || rig.coat == CatCoat::Golden)) {
                oval(face, s * 10.3, .55, .55, .56, pal.rim);
                oval(face, s * 12.6, -.82, .52, .50, pal.rim);
            }
        }
        const double noseSize = canine(rig.coat) || rig.coat == CatCoat::BrownBear ? 1.57 : 1.;
        ctx.setGlobalAlpha(alpha * visible * noseFront);
        path(face, 16, [noseSize](double t) {
            double sn = std::sin(TAU * t);
            return std::pair{noseSize * 2.85 * std::cos(TAU * t) * (1.0 + (noseSize > 1 ? .36 : .47) * sn),
                             2.65 + sn * 1.94 * noseSize};
        }, style.nose);
    }
    ctx.setGlobalAlpha(alpha);
}

inline void CatRig::drawHiss(Canvas2D& ctx, const SolvedRig& rig, double intensity, double alpha) {
    // A pair of short breath trails on either side of the muzzle.
    auto mouth = project(rig.hp(0, -7, 20));
    double facing = project(rig.hz).depth;
    if (facing < .03) return;
    ctx.setGlobalAlpha(alpha * smooth(facing, .03, .35) * intensity);
    for (double side : {-1., 1.}) {
        if (side * rig.hz.x < -.32) continue;
        for (double i : {0., 1.}) {
            double x = mouth.x + side * (20 - i * 3.6 + 2.7 * intensity);
            double y = mouth.y + 5.2 * i;
            double length = side * (5.0 + intensity * 7.0 - i * 3.0);
            drawSticker(ctx, [&]() {
                ctx.beginPath();
                ctx.moveTo(x, y);
                ctx.quadraticCurveTo(x + length * .44, y + .2, x + length, y + 2 + i * 3);
            }, false, {}, true, RGBA::fromHex(0x984B32), 1.45);
        }
    }
    ctx.setGlobalAlpha(alpha);
}

} // namespace cat
