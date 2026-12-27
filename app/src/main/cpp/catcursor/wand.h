// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nemo (CatCursor Native rewrite & customizations)
// Copyright (c) 2026 CatCursor contributors (upstream SpaceX-Vision/CatCursor)
// Source: https://github.com/Nemo-TuTu/CatCursor-Native/tree/faf46fd/src

#pragma once

#include "canvas2d.h"
#include <algorithm>
#include <array>
#include <cmath>

namespace cat {

// Drawing routines from laser.h without the Windows cursor banks.
struct Wand {
    // Fixed anchor inside the 32x32 logical cursor canvas leaving generous sway room on all sides
    static constexpr double ANCHOR_X = 10.5;
    static constexpr double ANCHOR_Y = 6.0;
    static constexpr double HOT_X = ANCHOR_X - 1.4;
    static constexpr double HOT_Y = ANCHOR_Y - 1.3;

    // Continuous version of updateWandBend in main.cpp. We draw each sample
    // directly, so no quantization to a bank of Windows cursors is needed.
    double bx = 0, by = 0;
    double vx = 0, vy = 0;
    double lastX = 0, lastY = 0;
    double smoothX = 0, smoothY = 0;
    bool initialized = false;

    void step(double x, double y, double dt) {
        if (!initialized) {
            lastX = x;
            lastY = y;
            initialized = true;
            return;
        }
        const int count = std::max(1, static_cast<int>(std::ceil(dt / 0.008)));
        const double h = dt / count;
        const double filter = 1.0 - std::exp(-dt / 0.035);
        auto advanceAxis = [&](double delta, double& smooth, double& bend, double& speed) {
            const double raw = std::clamp(delta / std::max(dt, 0.004), -4000.0, 4000.0);
            smooth += (raw - smooth) * filter;
            const double target = std::abs(smooth) < 30.0 ? 0.0 : std::tanh(smooth / 620.0);
            constexpr double omega = 24.0, zeta = 0.46;
            for (int i = 0; i < count; ++i) {
                speed += (omega * omega * (target - bend) - 2.0 * zeta * omega * speed) * h;
                bend = std::clamp(bend + speed * h, -1.0, 1.0);
            }
            if (target == 0.0 && std::abs(bend) < 0.025 && std::abs(speed) < 0.08) {
                speed = bend = 0.0;
            }
        };
        advanceAxis(x - lastX, smoothX, bx, vx);
        advanceAxis(y - lastY, smoothY, by, vy);
        lastX = x;
        lastY = y;
    }

    // Renders the green wire cat teaser wand with 2D bend (bx, by) in [-1, +1] x [-1, +1].
    // bx < 0 bends left, bx > 0 bends right; by < 0 bends up, by > 0 bends down.
    // The fluffy top-left tip stays anchored at (ox + ANCHOR_X*s, oy + ANCHOR_Y*s) so clicking never drifts.
    static void drawCatnipWand(Canvas2D& c, double ox, double oy, double unitScale,
                               double bx = 0.0, double by = 0.0) {
        bx = std::clamp(bx, -1.0, 1.0);
        by = std::clamp(by, -1.0, 1.0);

        c.save();
        c.translate(ox, oy);
        c.scale(unitScale, unitScale);

        constexpr double p0x = ANCHOR_X;
        constexpr double p0y = ANCHOR_Y;

        // Smooth constant-arc-length cantilever beam from fixed fluffy tip P0 to handle.
        // Because the handle continues at the exact ending tangent angle theta(1),
        // a kink or sharp elbow is mathematically impossible in ANY direction!
        //
        // Neutral rest: straighter sleek diagonal (~64 deg down-right) with a subtle gentle bow.
        // Moving left  (bx < 0): arches smoothly LEFT  '(' with tip/belly curving leftward.
        // Moving right (bx > 0): arches smoothly RIGHT ')' with tip/belly curving rightward.
        // Moving up    (by < 0): tilts/bows smoothly upward; moving down (by > 0): bows downward.
        constexpr double wireLen   = 9.6;
        constexpr double handleLen = 4.35;
        constexpr int    NSEG      = 24;

        // Base angle (radians, 0=+X right, PI/2=+Y down)
        const double baseTheta = 64.0 * DEG;
        // Total smooth curvature along the wire (positive = curves clockwise/leftward-belly '(',
        // negative = curves counter-clockwise/rightward-belly ')').
        // Wait: in screen coords (+X right, +Y down):
        //   increasing theta rotates from +X toward +Y toward -X (clockwise = bends LEFT/DOWN).
        //   decreasing theta rotates from +Y toward +X (counter-clockwise = bends RIGHT/UP).
        // Start angle shifts opposite to curvature so the tip aims smoothly into the bend,
        // and the wire sweeps one clean, monotonic C-arc into the trailing handle!
        const double sway = std::clamp(bx * 0.85 - by * 0.35, -1.1, 1.1);
        const double tilt = std::clamp(by * 0.28 + bx * 0.12, -0.45, 0.45);

        // When moving LEFT  (bx=-1 => sway=-0.85): starts steeply down-left (thetaStart larger),
        // curves smoothly counter-clockwise -> belly bulges LEFT '(' cleanly!
        // When moving RIGHT (bx=+1 => sway=+0.85): starts flatter right (thetaStart smaller),
        // curves smoothly clockwise -> belly bulges RIGHT ')' cleanly!
        const double thetaStart = baseTheta - sway * 0.56 + tilt * 0.35;
        const double totalBend  = 0.14 + sway * 0.88 + tilt * 0.25; // subtle +8 deg rest bow, smooth +/-50 deg flex

        double ptsX[NSEG + 1], ptsY[NSEG + 1];
        ptsX[0] = p0x;
        ptsY[0] = p0y;
        const double ds = wireLen / NSEG;
        double curTheta = thetaStart;
        for (int i = 0; i < NSEG; ++i) {
            double uMid = (static_cast<double>(i) + 0.5) / NSEG;
            // Smooth cantilever curvature profile (concentrated gracefully in the flexible wire section)
            double th = thetaStart + totalBend * std::pow(uMid, 1.15);
            ptsX[i + 1] = ptsX[i] + std::cos(th) * ds;
            ptsY[i + 1] = ptsY[i] + std::sin(th) * ds;
            curTheta = th;
        }

        // Rigid cylindrical handle continues along the exact ending wire angle (100% seamless!)
        const double endTheta = thetaStart + totalBend;
        const double ux = std::cos(endTheta);
        const double uy = std::sin(endTheta);
        const double nx = -uy, ny = ux;
        const double h0x = ptsX[NSEG], h0y = ptsY[NSEG];
        const double h1x = h0x + ux * handleLen;
        const double h1y = h0y + uy * handleLen;
        (void)curTheta;

        auto traceIdxRange = [&](int i0, int i1) {
            c.beginPath();
            for (int i = i0; i <= i1; ++i) {
                if (i == i0) c.moveTo(ptsX[i], ptsY[i]);
                else c.lineTo(ptsX[i], ptsY[i]);
            }
        };

        auto traceSleeve = [&]() { traceIdxRange(3, 8); };
        auto traceWire   = [&]() { traceIdxRange(7, NSEG); };
        auto traceHandle = [&]() {
            c.beginPath();
            c.moveTo(h0x, h0y);
            c.lineTo(h1x, h1y);
        };

        // Prominent scalloped plush pom silhouette anchored at (p0x, p0y)
        struct Puff { double dx, dy, r; };
        static constexpr std::array<Puff, 8> puffs = {{
            { 0.00,  0.00, 1.48},
            {-1.12, -1.02, 0.72}, // leading upper-left fluff tip (hotspot!)
            {-0.18, -1.32, 0.74},
            { 0.88, -0.96, 0.72},
            { 1.18,  0.02, 0.66},
            {-1.25,  0.08, 0.72},
            {-0.76,  0.98, 0.68},
            { 0.35,  0.96, 0.62},
        }};

        auto fillFluff = [&](double expand) {
            c.beginPath();
            for (const auto& pf : puffs) {
                double r = pf.r + expand;
                c.moveTo(p0x + pf.dx + r, p0y + pf.dy);
                c.arc(p0x + pf.dx, p0y + pf.dy, r, 0.0, TAU);
            }
            c.fill();
        };

        // 1. Soft subtle drop shadow
        c.save();
        c.translate(0.45, 0.65);
        c.setFillStyle(RGBA{0, 0, 0, 36});
        c.setStrokeStyle(RGBA{0, 0, 0, 36});
        fillFluff(0.95);
        c.setLineWidth(2.65); traceSleeve(); c.stroke();
        c.setLineWidth(1.90); traceWire();   c.stroke();
        c.setLineWidth(3.55); traceHandle(); c.stroke();
        c.restore();

        // 2. Warm off-white sticker outline (#F6F6F3 — matches CatRig & YarnBall!)
        const RGBA sticker = RGBA::fromHex(0xF6F6F3);
        c.setFillStyle(sticker);
        c.setStrokeStyle(sticker);
        fillFluff(0.88);
        c.setLineWidth(2.55); traceSleeve(); c.stroke();
        c.setLineWidth(1.80); traceWire();   c.stroke();
        c.setLineWidth(3.40); traceHandle(); c.stroke();

        // 3. Slender flexible green steel wire
        c.setStrokeStyle(RGBA::fromHex(0x1AA245));
        c.setLineWidth(0.72);
        traceWire();
        c.stroke();

        // 4. Short upper green sleeve
        c.setStrokeStyle(RGBA::fromHex(0x169A40));
        c.setLineWidth(1.38);
        traceSleeve();
        c.stroke();

        c.setStrokeStyle(RGBA::fromHex(0x47CE6D, 185));
        c.setLineWidth(0.36);
        c.beginPath();
        for (int i = 3; i <= 8; ++i) {
            double x = ptsX[i] + 0.22, y = ptsY[i] - 0.18;
            if (i == 3) c.moveTo(x, y);
            else c.lineTo(x, y);
        }
        c.stroke();

        // 5. Plush pale-green fluffy pom tip
        c.setFillStyle(RGBA::fromHex(0x6CC744));
        fillFluff(0.0);

        c.setFillStyle(RGBA::fromHex(0xA4E660));
        c.beginPath();
        for (const auto& pf : puffs) {
            double r = pf.r * 0.86;
            double px = p0x + pf.dx - 0.16;
            double py = p0y + pf.dy - 0.18;
            c.moveTo(px + r, py);
            c.arc(px, py, r, 0.0, TAU);
        }
        c.fill();

        c.setFillStyle(RGBA::fromHex(0xD8FA9E));
        c.beginPath();
        c.arc(p0x - 0.52, p0y - 0.58, 0.72, 0.0, TAU);
        c.moveTo(p0x + 0.45 + 0.42, p0y - 0.52);
        c.arc(p0x + 0.45, p0y - 0.52, 0.42, 0.0, TAU);
        c.fill();

        c.setStrokeStyle(RGBA::fromHex(0x4EA634, 190));
        c.setLineWidth(0.34);
        c.beginPath();
        c.moveTo(p0x + 0.35, p0y + 0.95); c.lineTo(p0x + 0.85, p0y + 0.55);
        c.moveTo(p0x - 0.45, p0y + 0.55); c.lineTo(p0x - 0.15, p0y + 0.15);
        c.moveTo(p0x + 0.20, p0y - 0.15); c.lineTo(p0x + 0.65, p0y - 0.45);
        c.stroke();

        // 6. Ribbed green cylindrical handle
        c.setStrokeStyle(RGBA::fromHex(0x189E43));
        c.setLineWidth(2.15);
        traceHandle();
        c.stroke();

        c.setStrokeStyle(RGBA::fromHex(0x0E6F2D, 195));
        c.setLineWidth(0.46);
        c.beginPath();
        c.moveTo(h0x - nx * 0.72 + ux * 0.12, h0y - ny * 0.72 + uy * 0.12);
        c.lineTo(h1x - nx * 0.72 - ux * 0.12, h1y - ny * 0.72 - uy * 0.12);
        c.stroke();

        c.setStrokeStyle(RGBA::fromHex(0x4AD16F, 195));
        c.setLineWidth(0.42);
        c.beginPath();
        c.moveTo(h0x + nx * 0.46 + ux * 0.18, h0y + ny * 0.46 + uy * 0.18);
        c.lineTo(h1x + nx * 0.46 - ux * 0.18, h1y + ny * 0.46 - uy * 0.18);
        c.stroke();

        c.setStrokeStyle(RGBA::fromHex(0x0C6228, 210));
        c.setLineWidth(0.32);
        static constexpr double ribTs[6] = {0.07, 0.18, 0.29, 0.73, 0.84, 0.95};
        c.beginPath();
        for (double rt : ribTs) {
            double rx = h0x + ux * (handleLen * rt);
            double ry = h0y + uy * (handleLen * rt);
            c.moveTo(rx - nx * 0.88, ry - ny * 0.88);
            c.lineTo(rx + nx * 0.88, ry + ny * 0.88);
        }
        c.stroke();

        c.restore();
    }

    // Compact glowing red laser dot (center hotspot at 16,16; ~9.5 DIP halo so tab close buttons stay unobstructed)
    static void drawLaserDot(Canvas2D& c, double ox, double oy, double unitScale) {
        c.save();
        c.translate(ox, oy);
        c.scale(unitScale, unitScale);
        constexpr double cx = 16.0, cy = 16.0;

        // Soft outer laser glow
        c.setFillStyle(RGBA{255, 36, 36, 42});
        c.beginPath(); c.arc(cx, cy, 6.2, 0.0, TAU); c.fill();

        c.setFillStyle(RGBA{255, 28, 28, 92});
        c.beginPath(); c.arc(cx, cy, 4.4, 0.0, TAU); c.fill();

        // Crisp subtle warm-white sticker ring so the dot pops on dark red/black backgrounds too
        c.setFillStyle(RGBA::fromHex(0xFFF5F5, 220));
        c.beginPath(); c.arc(cx, cy, 3.25, 0.0, TAU); c.fill();

        // Vivid laser core
        c.setFillStyle(RGBA::fromHex(0xFF1F2A));
        c.beginPath(); c.arc(cx, cy, 2.55, 0.0, TAU); c.fill();

        // Tiny hot specular pinpoint
        c.setFillStyle(RGBA::fromHex(0xFFD9DB));
        c.beginPath(); c.arc(cx - 0.65, cy - 0.65, 0.92, 0.0, TAU); c.fill();

        c.restore();
    }
};

} // namespace cat
