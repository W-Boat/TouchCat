// SPDX-License-Identifier: MIT
#pragma once

#include "canvas2d.h"

namespace cat {

enum class CatCoat {
    Black = 0,
    Orange = 1,
    Calico = 2,
    Jianzhou = 3,
    MaoDie = 4,
    Melon = 5,
    Golden = 6,
    Siamese = 7,
    Tuxedo = 8,
    Smoke = 9
};

struct CoatPalette {
    RGBA fur, rim, eye, lid, mouth, stripe;
    bool hasPupil;
    RGBA pupil;
    bool hasStripe;
    uint8_t spin0[3], spin1[3];
};

// Each coat is drawn on the same articulated rig. Scale its local head axes so
// the silhouette, ears, surface markings and eye projection stay registered.
struct CoatStyle {
    CoatPalette palette;
    RGBA bib, innerEar, nose;
    double width, height, depth, earLength;

    constexpr CoatStyle(uint32_t fur, uint32_t rim, uint32_t iris, uint32_t lid,
                        uint32_t marks, uint32_t bib, uint32_t lining, uint32_t nose,
                        double x, double y, double z, double ear)
        : palette{RGBA::fromHex(fur), RGBA::fromHex(rim), RGBA::fromHex(iris), RGBA::fromHex(lid),
                  RGBA::fromHex(0x571D2D), RGBA::fromHex(marks), true, RGBA::fromHex(0x1B1820),
                  false, {255, 255, 255}, {RGBA::fromHex(rim).r, RGBA::fromHex(rim).g, RGBA::fromHex(rim).b}},
          bib(RGBA::fromHex(bib)), innerEar(RGBA::fromHex(lining)), nose(RGBA::fromHex(nose)),
          width(x), height(y), depth(z), earLength(ear) {}
};

inline constexpr CoatStyle COAT_STYLES[] = {
    //        fur       rim       iris      lid       marks     bib       ear       nose
    /* MaoDie */  {0xEA964A, 0x99512A, 0xC0D06B, 0x572E1E, 0xBD5A23, 0xFFF3DA, 0xE47C68, 0xCE6757, 1.12, 1.27, 1.12, .68},
    /* Melon */   {0xF4EFE4, 0x827D78, 0x7BD8A6, 0x246258, 0x27272F, 0xFFFBF1, 0xE99693, 0xE27780, 1.03, 1.13, 1.06, .80},
    /* Golden */  {0xEAB463, 0x9D6338, 0x65CAA1, 0x56321E, 0xCA8340, 0xFFF0CA, 0xD88167, 0xB86758, 1.09, 1.22, 1.12, .62},
    /* Siamese */ {0xE8D2AF, 0x926C59, 0x6BCBFA, 0xA2DCF1, 0x513534, 0xFFEDD1, 0xAC6F68, 0x2A1820,  .94, 1.04, 1.10, .92},
    /* Tuxedo */  {0x242733, 0x626879, 0xF9BE50, 0xFBD37A, 0x171923, 0xFAF5E8, 0xDC8C84, 0xCB7880, 1.01, 1.08, 1.03, .81},
    /* Smoke */   {0x8895AE, 0x495471, 0xD5EB88, 0x222D44, 0x596684, 0xD3DDEA, 0xD596A0, 0x594552, 1.07, 1.16, 1.08, .72}
};

inline constexpr const CoatStyle* coatStyle(CatCoat coat) {
    return coat >= CatCoat::MaoDie && coat <= CatCoat::Smoke
        ? &COAT_STYLES[static_cast<int>(coat) - static_cast<int>(CatCoat::MaoDie)] : nullptr;
}

} // namespace cat
