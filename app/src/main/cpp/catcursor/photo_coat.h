// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nemo (CatCursor Native rewrite & customizations)
// Copyright (c) 2026 CatCursor contributors (upstream SpaceX-Vision/CatCursor)
// Adapted for per-engine use from https://github.com/Solstica/CatCursorNew/blob/6b128be449723220a96ed974f61ab233466b6254/src/photo_coat.h

#pragma once
#include "canvas2d.h"
#include <algorithm>
#include <array>
#include <cstdint>
#include <cstring>
#include <cstddef>
#include <vector>

namespace cat {
// Offline file format: exact 32-byte CATUV101 header and a 3x2 tiled RGB atlas.
// decode() is transactional: a failed selection never destroys an existing skin.
class PhotoCoat {
public:
    static constexpr int Width=384, Height=256, Tile=128;
    static constexpr size_t Bytes=32u+size_t(Width)*Height*3;
    bool active() const {return !mip_[0].empty();}
    void clear(){for(auto& m:mip_)std::vector<uint32_t>().swap(m);}
    bool decode(const uint8_t* p,size_t n) {
        if(!p||n!=Bytes||std::memcmp(p,"CATUV101",8)!=0||
           (int(p[8])+(int(p[9])<<8))!=Width||(int(p[10])+(int(p[11])<<8))!=Height)return false;
        for(int i=18;i<32;++i)if(p[i]!=0)return false;
        std::array<std::vector<uint32_t>,3> levels;
        levels[0].resize(Width*Height);
        for(size_t i=0;i<levels[0].size();++i){const uint8_t* s=p+32+3*i;
            levels[0][i]=(uint32_t(s[0])<<16)|(uint32_t(s[1])<<8)|s[2];}
        for(int l=1;l<3;++l){
            const int w=Width>>l,h=Height>>l,srcw=w*2;levels[l].resize(w*h);
            for(int y=0;y<h;++y)for(int x=0;x<w;++x){
                const auto* s=levels[l-1].data()+y*2*srcw+x*2;
                const unsigned a=s[0],b=s[1],c=s[srcw],d=s[srcw+1];
                unsigned cs=0;for(int shift:{0,8,16})cs|=(((((a>>shift)&255)+((b>>shift)&255)+((c>>shift)&255)+((d>>shift)&255)+2)>>2)<<shift);
                levels[l][y*w+x]=cs;
            }
        }
        mip_.swap(levels);
        for(int i=0;i<2;++i)eyes_[i]=RGBA{p[12+3*i],p[13+3*i],p[14+3*i],255};
        return true;
    }
    RGBA iris(int imageSide) const {return eyes_[imageSide==0?0:1];}
    // Bilinear in the selected chart, never across charts. Separate mips reduce thin-stripe shimmer.
    uint32_t sample(int chart,double u,double v,int level=0) const {
        const int l=std::clamp(level,0,2),t=Tile>>l,w=Width>>l;
        const double px=std::clamp(u,0.,1.)*(t-1),py=std::clamp(v,0.,1.)*(t-1);
        const int ix=int(px),iy=int(py),fx=int((px-ix)*256),fy=int((py-iy)*256);
        const uint32_t* base=mip_[l].data()+(chart/3*t+iy)*w+chart%3*t+ix;
        const int dx=ix<t-1,dy=iy<t-1?w:0;
        return mix256(mix256(base[0],base[dx],fx),mix256(base[dy],base[dy+dx],fx),fy);
    }
    static uint32_t mix256(uint32_t a,uint32_t b,int t){
        const unsigned s=256-unsigned(t);
        const uint32_t rb=(((a&0xff00ff)*s+(b&0xff00ff)*unsigned(t)+0x800080)>>8)&0xff00ff;
        const uint32_t g=(((a&0xff00)*s+(b&0xff00)*unsigned(t)+0x8000)>>8)&0xff00;
        return rb|g;
    }
private:
    RGBA eyes_[2]{RGBA::fromHex(0xeab73c),RGBA::fromHex(0xeab73c)};
    std::array<std::vector<uint32_t>,3> mip_;
};
} // namespace cat
