// SPDX-License-Identifier: MIT
#pragma once
#include "canvas2d.h"
#include <initializer_list>

namespace cat {
struct Ink {
    Canvas2D& c;
    struct Pt { double x, y; };
    static constexpr double turn = 6.283185307179586;
    void paint(uint32_t color, uint32_t edge = 0, double width = 1.2) const {
        if (color) { c.setFillStyle(RGBA::fromHex(color)); c.fill(); }
        if (edge) { c.setLineWidth(width); c.setStrokeStyle(RGBA::fromHex(edge)); c.stroke(); }
    }
    void oval(double x, double y, double w, double h, uint32_t color, uint32_t edge = 0,
              double angle = 0, double width = 1.2) const {
        c.beginPath(); c.ellipse(x, y, w, h, angle, 0, turn); c.closePath(); paint(color, edge, width);
    }
    void shape(std::initializer_list<Pt> pts, uint32_t color, uint32_t edge = 0, double width = 1.2) const {
        if (!pts.size()) return;
        auto it = pts.begin();
        c.beginPath(); c.moveTo(it->x, it->y);
        while (++it != pts.end()) c.lineTo(it->x, it->y);
        if (color) c.closePath();
        paint(color, edge, width);
    }
    void star(double x, double y, double r, uint32_t color, int tips = 5, double spin = 0) const {
        c.beginPath();
        for (int n = 0; n < tips*2; ++n) {
            double a = spin + turn * n / (2*tips), len = (n%2 ? .43 : 1.) * r;
            double u = x+len*std::sin(a), v = y-len*std::cos(a);
            if (n) c.lineTo(u,v); else c.moveTo(u,v);
        }
        c.closePath(); paint(color);
    }
};
} // namespace cat
