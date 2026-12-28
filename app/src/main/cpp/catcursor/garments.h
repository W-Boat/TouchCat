// SPDX-License-Identifier: MIT
#pragma once

// Included by dress.h inside namespace cat. All sewing lines and motifs live
// in the animal's frame. Only visible points of the body receive cloth.
inline void Wardrobe::clothes(Ink ink, const Rig& r, CatRig& rig, const Dress& d, double sway) {
    auto& c=ink.c;
    const int shirt=d.gear[5], cape=d.gear[6];
    const Vec spine=CatRig::sub(r.pelvis,r.chest), along=CatRig::nrm(spine);
    const Vec right=CatRig::nrm(CatRig::cross(along,r.back),r.F.dir({1,0,0}));
    const Vec back=CatRig::cross(right,along);
    const double length=std::max(10.,CatRig::vlen(spine));
    const double arch=CatRig::dot(CatRig::sub(r.mid,CatRig::lerpV(r.chest,r.pelvis,.5)),back);
    const double radius=(14.6+2.8*r.up)*anatomy(r.coat).girth*r.F.kx;
    const int w=rig.FA_, h=rig.pA_;
    auto& mask=rig.coatMasks_[0]; auto& depth=rig.coatMasks_[1];
    depth.assign(w*h,-1e9f);
    // Cache depth on the same lattice as the fur. The second pass (cape) can
    // share it with a vest, even with a photographic coat underneath.
    for (int y=0;y<h;++y) for (int x=0;x<w;++x) {
        const int i=y*w+x;
        if (rig.partSDF_[0][i]>.25f) continue;
        const double u=rig.mq_+x*rig.uq_,v=rig.qV_+y*rig.uq_;
        const double z=rig.depthAt(u,v,~1);
        if (z<=-1e8) continue;
        const double other=rig.depthAt(u,v,1);
        if (other<z+.16) depth[i]=float(z);
        else if(r.up>.05 && other-z<6.5*r.up && rig.depthAt(u,v,7)<z+.16) {
            // The upper forelegs tuck into the bib while sitting. Let fabric
            // bridge the shoulders, keeping lifted paws and the muzzle in front.
            const Vec pt{u,z*CatRig::SE-v*CatRig::CE,z*CatRig::CE+v*CatRig::SE};
            if (CatRig::dot(CatRig::sub(pt,r.chest),along)<8.*r.up) depth[i]=float(z);
        }
    }
    struct Surface { double t,angle,light,edge; };
    auto surface=[&](double u,double v,double z,bool mantle){
        const Vec delta=CatRig::sub({u,z*CatRig::SE-v*CatRig::CE,z*CatRig::CE+v*CatRig::SE},r.chest);
        const double t=CatRig::dot(delta,along), f=std::clamp(t/length,0.,1.);
        const double x=CatRig::dot(delta,right), y=CatRig::dot(delta,back)-2.*arch*f*(1.-f);
        const double angle=std::atan2(x,y);
        const Vec normal=CatRig::nrm(CatRig::add(CatRig::add({},right,x),back,y));
        const auto n=CatRig::project(normal);
        const double light=.7*n.depth-.45*n.y-.24*n.x;
        const double a=std::abs(angle);
        if (mantle) {
            const double width=1.05+.58*f+.11*sway*f;
            const double hem=length+3.-4.2*a+2.4*std::cos(7.*angle+sway)+sway*2.;
            return Surface{t,angle,light,std::min({t+5.5,hem-t,(width-a)*radius})};
        }
        const double hem=length*(shirt>=153?.91:.79)+1.3*std::cos(2.*angle);
        const double bib=CatRig::smooth(a,1.75,2.6)*r.up;
        const double chest=CatRig::smooth(a,1.18,2.32)*(1.-r.up);
        return Surface{t,angle,light,std::min(t+9.+8.5*chest,CatRig::mix(hem,8.6,bib)-t)};
    };
    constexpr uint32_t fabrics[]={0xe3a037,0x3182aa,0x67538b,0x2456a0,0xb82936,0x438bc7,0x89503b,0x352852,0x204174};
    constexpr uint32_t accents[]={0xffdf85,0xfff5dc,0xffedcf,0xffe15b,0xffb139,0xa8f6ff,0xffcb74,0xca9bff,0xffdc81};
    constexpr uint32_t capes[]={0x6898bc,0x4d406e,0xd94e42};
    auto layer=[&](int id,bool mantle){
        mask.assign(w*h,2.f);
        for(int y=0;y<h;++y) for(int x=0;x<w;++x){
            const int i=y*w+x;
            if(depth[i]<-1e8) continue;
            const auto s=surface(rig.mq_+x*rig.uq_,rig.qV_+y*rig.uq_,depth[i],mantle);
            mask[i]=float(std::max(double(rig.partSDF_[0][i]),-s.edge));
        }
        rig.marchingSquares(mask.data(),0.,2,nullptr);
        // Discard sub-pixel islands where two occluder ellipsoids meet.
        size_t kept=0;
        for(size_t i=0;i<rig.msContourCount_;++i) {
            if (rig.msContours_[i].size()*rig.uq_<24.) continue;
            if (i!=kept) rig.msContours_[i].swap(rig.msContours_[kept]);
            ++kept;
        }
        rig.msContourCount_=kept;
        if (!rig.msContourCount_) return;
        const auto tint=d.colors[mantle?6:5];
        const auto cloth=tint?tint:mantle?capes[id-160]:fabrics[id-150];
        const auto trim=mantle?(id==161?gold:cream):accents[id-150];
        const auto shadow=dye(cloth,0x111129,.56);
        const auto shine=dye(trim,0xffffff,.6);
        rig.traceContours(c);
        c.fillTexture([&](double u,double v){
            // Reconstruct a surface point, omitting empty and occluded samples
            // instead of interpolating across a paw, tail, or the head.
            const double gx=std::clamp((u-rig.mq_)/rig.uq_,0.,w-1.001),gy=std::clamp((v-rig.qV_)/rig.uq_,0.,h-1.001);
            const double dx=gx-int(gx),dy=gy-int(gy);
            const float* p=&depth[int(gy)*w+int(gx)];
            double sum=0.,weight=0.;
            auto add=[&](float z,double k){if(z>-1e8){sum+=z*k;weight+=k;}};
            add(p[0],(1.-dx)*(1.-dy)); add(p[1],dx*(1.-dy));
            add(p[w],dy*(1.-dx)); add(p[w+1],dx*dy);
            if (weight<1e-5) return shadow;
            const auto [t,a,light,edge]=surface(u,v,sum/weight,mantle);
            auto repeat=[](double x,double period){return x-period*std::floor(x/period+.5);};
            auto star=[](double x,double y){return std::max(std::abs(x),std::abs(y))+2.*std::min(std::abs(x),std::abs(y));};
            auto aa=[](double dist){return CatRig::smooth(-dist,-.48,.48);};
            auto rgb=cloth;
            auto paint=[&](double dist,uint32_t color){rgb=dye(rgb,color,aa(dist));};
            if(mantle) {
                const double f=std::clamp(t/length,0.,1.);
                const double fold=std::cos(9.*a/(.74+.42*f)+f*sway);
                rgb=dye(cloth,shadow,.34-.28*fold);
                paint(std::abs(fold-1.)-.11,dye(cloth,cream,.24));
                const double x=repeat(a*16.+f*sway,10.),y=t-.55*length-1.6*fold;
                if(id==160) paint(std::abs(x+y*.54)+.13*y*y-2.,trim);
                if(id==161) paint(star(x,y)-4.1,trim);
                if(id==162) paint(std::abs(y+std::abs(x)*.84-2.)-1.,trim);
            } else if(id<=152) {
                if(id==150) paint(std::abs(repeat(t,8.))-1.5,trim);
                if(id==151) paint(std::abs(repeat(t-1.55*std::cos(10.*a),8.))-.94,trim);
                if(id==152) {
                    const double x=repeat(a*16.,Ink::turn*1.6);
                    paint(star(x,repeat(t+2.4*std::cos(5.*a),10.))-3.75,trim);
                }
            } else {
                // Front, back and side panels each carry the same embroidered
                // crest. A quarter turn hides one and reveals the next.
                const double x=repeat(a,Ink::turn*.25)*radius;
                const double bib=CatRig::smooth(std::abs(a),1.85,2.6)*r.up;
                const double chest=CatRig::smooth(std::abs(a),1.98,2.68)*(1.-r.up);
                const double y=t-CatRig::mix(CatRig::mix(.41*length,1.3,bib),-10.,chest);
                const double ax=std::abs(x),ay=std::abs(y);
                const double piping=y+.58*ax+1.8;
                const double seam=t-.7*length;
                rgb=dye(cloth,shadow,.59*aa(piping));
                if (id==153) paint(std::abs(seam-.48*ax+2.)-.82,trim);
                if (id==154) paint(1.5-seam-3.*std::sin(a*12.)-1.6*std::cos(a*24.),dye(cloth,trim,.53));
                if (id==155) paint(std::abs(seam+3.*std::cos(a*8.))-.86,trim);
                if (id==156) paint(std::abs(seam+std::abs(repeat(x,8.)))-1.65,dye(trim,cloth,.36));
                if (id==157) paint(std::abs(seam+2.4*std::sin(a*4.))-.74,dye(trim,cloth,.4));
                if (id==158) paint(star(repeat(a*16.,Ink::turn),seam+1.8*std::cos(4.*a))-2.35,trim);
                paint(std::abs(piping)-1.,trim);
                paint(std::abs(piping-2.)-.48,shine);
                const double round=std::sqrt(x*x+y*y);
                const double panel=std::max(.87*ax+.5*ay,ay)-7.35;
                paint(panel+.1,shadow);
                paint(panel+1.3,dye(cloth,0x0b1329,.32));
                if(id==153) { // forked lightning
                    const double bolt=std::min(std::max({-y-5.7,y-.85,std::abs(x+.65*y+1.45)-2.1}),
                        std::max({y-5.7,-y-1.,std::abs(x+.76*y-1.38)-(2.-.25*y)}));
                    paint(bolt,trim); paint(std::max(std::abs(x+.65*y+1.6)-.55,y+1.)+std::max(0.,ay-4.),shine);
                } else if(id==154) { // curled flame and hot core
                    const double tip=std::abs(x-.42*y-1.)+.57*std::abs(y+1.)-3.1;
                    const double lip=std::abs(x-.34*y+2.6)+.37*ay-1.46;
                    paint(std::min({tip,lip,std::hypot(x,y-1.)-4.1}),trim);
                    paint(std::abs(x-.2*y)+.6*std::abs(y-2.)-1.8,0xfff5bd);
                } else if(id==155) { // six radial crystals
                    const double ray=std::min(ax,std::abs(.5*ax-.866*ay));
                    paint(std::max(ray-.91,round-5.35),trim); paint(round-2.1,shine);
                } else if(id==156) { // sunlit crag
                    paint(std::max({ax-.59*y-3.,y-3.6,-y-4.}),trim);
                    paint(std::max({x+.26*y,.62*y-x-3.,y-3.5,-y-4.}),dye(trim,cloth,.54));
                    paint(std::max({ay+ax-4.3,y+1.}),shine);
                } else if(id==157) { // crescent and wandering spark
                    paint(std::max(round-4.8,4.3-std::hypot(x-2.2,y+1.8)),trim);
                    paint(star(x-2.4,y+2.1)-2.75,shine);
                } else { // eight-pointed north star
                    paint(star(.707*(x+y),.707*(x-y))-4.1,dye(trim,cloth,.22));
                    paint(star(x,y)-5.8,trim);paint(round-1.95,shine);
                }
            }
            paint(edge-2.9,shadow);paint(std::abs(edge-1.7)-.61,trim);
            const double l=std::clamp(light,-.15,1.);
            rgb=dye(rgb,0x090f24,.29*(1.-l));
            return dye(rgb,cream,.15*CatRig::smooth(l,.55,.88));
        });
        ink.paint(0,shadow,.58);
    };
    if (shirt>=150 && shirt<=158) layer(shirt,false);
    if (cape>=160 && cape<=162) {
        // The clasp goes over a vest, but the strap disappears under the cape.
        if (!d.gear[2] && !d.gear[3] && !d.gear[4]) neck(ink,r,rig,d,sway);
        layer(cape,true);
    }
}
