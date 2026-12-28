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
    Smoke = 9,
    BrownDog = 10, Pug = 11, Dachshund = 12, GoldenRetriever = 13,
    DwarfRabbit = 14, SyrianHamster = 15, RedFox = 16, BrownBear = 17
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
    /* Smoke */   {0x8895AE, 0x495471, 0xD5EB88, 0x222D44, 0x596684, 0xD3DDEA, 0xD596A0, 0x594552, 1.07, 1.16, 1.08, .72},
    /* Brown */   {0xBE7946, 0x784124, 0x784231, 0x432B26, 0x74432A, 0xFFE6BE, 0xD8816D, 0x302129, 1.02, 1.18, 1.20, .88},
    /* Pug */     {0xE9C394, 0x84634A, 0x9A623F, 0x382E2A, 0x50413A, 0xFFF0CA, 0xB66D60, 0x181820, 1.14, 1.26,  .94, .67},
    /* Dachs */   {0x693D2C, 0x412A25, 0xB77744, 0x261D20, 0x382528, 0xE6A05C, 0xA65F49, 0x1F1920,  .86, 1.03, 1.33, 1.14},
    /* Retriever */{0xEDAB48,0xA35A26, 0x804421, 0x50352D, 0xC77929, 0xFFE6A8, 0xE49862, 0x3A2B2B, 1.05, 1.18, 1.18, 1.02},
    /* Rabbit */  {0xB9B5C1, 0x756C86, 0x67394B, 0x443447, 0x958FA8, 0xFFF9F0, 0xED929F, 0xBE6677, 1.07, 1.18, 1.01, 1.00},
    /* Hamster */ {0xEDA94F, 0xA65D2D, 0x563525, 0x42302C, 0xCC743A, 0xFFF0CF, 0xF89888, 0xB85C56, 1.15, 1.24, 1.00, .72},
    /* Fox */     {0xEB6A2C, 0x963E22, 0x77401F, 0x3C2625, 0x482C2B, 0xFFF1DC, 0xFFBA94, 0x251E24, 1.04, 1.07, 1.14, 1.04},
    /* Bear */    {0x985B40, 0x5C352C, 0x563627, 0x322223, 0x653D30, 0xF5C990, 0xCD8761, 0x271E21, 1.16, 1.34, 1.14, 1.00}
};

inline constexpr const CoatStyle* coatStyle(CatCoat coat) {
    return coat >= CatCoat::MaoDie && coat <= CatCoat::BrownBear
        ? &COAT_STYLES[static_cast<int>(coat) - static_cast<int>(CatCoat::MaoDie)] : nullptr;
}

inline constexpr bool canine(CatCoat coat) {
    return coat >= CatCoat::BrownDog && coat <= CatCoat::GoldenRetriever;
}

struct Anatomy {
    double back, height, girth, tail, muzzle;
};

inline constexpr Anatomy anatomy(CatCoat coat) {
    switch (coat) {
        case CatCoat::BrownDog: return {1.08, 1.0, 1.0, .68, 6.5};
        case CatCoat::Pug: return {.85, .86, 1.12, .39, 2};
        case CatCoat::Dachshund: return {1.45, .68, .82, .68, 10};
        case CatCoat::GoldenRetriever: return {1.16, 1.08, 1.08, .94, 7};
        case CatCoat::DwarfRabbit: return {.78, .83, 1.06, .19, 0};
        case CatCoat::SyrianHamster: return {.59, .71, 1.14, .1, 0};
        case CatCoat::RedFox: return {1.08, 1.0, .93, 1.03, 7.5};
        case CatCoat::BrownBear: return {.97, .96, 1.23, .16, 5};
        default: return {1, 1, 1, 1, 0};
    }
}

} // namespace cat
