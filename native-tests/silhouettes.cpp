// SPDX-License-Identifier: MIT
// Render each rig without shadows or speech bubbles. An opaque second island
// larger than a small paw indicates a detached body part or an escaped decal.
#include "catcursor/cat_rig.h"
#include "catcursor/cat_clips.h"
#include <cstdio>
#include <algorithm>
#include <vector>
int main() {
    using namespace cat;
    constexpr int n=320;
    Canvas2D surface; surface.resize(n,n);
    static CatRig rig;
    int count=0, clipped=0, empty=0, split=0;
    std::vector<int> q;
    std::vector<unsigned char> seen(n*n);
    constexpr auto coats = static_cast<int>(CatCoat::BrownBear) + 1;
    constexpr auto clips = static_cast<int>(ClipId::Count);
    for(int i=0;i<coats;++i) for(int j=0;j<clips;++j) for(int k=0;k<8;++k) {
        surface.resetState(); surface.clear();
        double y=k*45*DEG;
        auto p=CatClips::instance().eval(static_cast<ClipId>(j),.38,y); p.root.yaw+=y;
        CatRig::DrawOpts opts{160,202,1.25,static_cast<CatCoat>(i)};
        opts.fx=false; opts.shadow=false;
        rig.draw(surface,p,opts);
        const auto* px=surface.pixels();
        std::fill(seen.begin(),seen.end(),0);
        int large=0, biggest=0;
        bool edge=false;
        // Eight-connected flood fill on the actual software canvas, thresholding
        // the alpha channel to ignore the antialias fringe around the outline.
        for(int at=0;at<n*n;++at) {
            if ((px[at]>>24)<96 || seen[at]) continue;
            q.clear(); q.push_back(at); seen[at]=1;
            for(size_t b=0;b<q.size();++b) {
                int z=q[b];
                if(z<n || z>=n*(n-1) || z%n==0 || z%n==n-1) {edge=true;continue;}
                for(int d:{-1,1,-n,n,-n-1,-n+1,n-1,n+1}) if(!seen[z+d] && (px[z+d]>>24)>=96) {
                    seen[z+d]=1; q.push_back(z+d);
                }
            }
            if(q.size()>55) ++large;
            biggest=std::max(biggest,static_cast<int>(q.size()));
        }
        if((edge || biggest<400 || large>1) && clipped+empty+split<8) std::printf("coat=%d clip=%d yaw=%d edge=%d area=%d components=%d\n",i,j,k*45,edge,biggest,large);
        clipped+=edge; empty+=biggest<400; split+=large>1; ++count;
    }
    std::printf("%d frames; %d contact with edge, %d empty, %d split\n",count,clipped,empty,split);
    return clipped || empty || split;
}
