// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nemo (CatCursor Native rewrite & customizations)
// Copyright (c) 2026 CatCursor contributors (upstream SpaceX-Vision/CatCursor)
// Adapted from https://github.com/Solstica/CatCursorNew/blob/6b128be449723220a96ed974f61ab233466b6254/src/photo_coat_rig.inc

// Included in CatRig's private section: same deformed depth ellipsoids as eye occlusion and SDF.
// The per-frame scratch lattice is bounded by this one model, never by monitor resolution.
// Winning surface point -> rig-local UV chart -> spatial color, before any face/ink pass.
struct PhotoGridNode {float d, distance, bodyDepth, skullDepth, skullEdge;int who;uint32_t rgb;};
int photoW_=0,photoH_=0;
double photoStep_=1.,photoX_=0.,photoY_=0.;
std::vector<PhotoGridNode> photoGrid_;
struct SkinCurve {
    Vec3 p[14]{},dir[13]{},across[13]{},around[13]{}; double length[13]{},start[14]{}; int edges=0;
    void init(int n, Vec3 reference){
        edges=n-1; start[0]=0;
        for(int i=0;i<edges;++i){Vec3 d=sub(p[i+1],p[i]);length[i]=std::max(.01,vlen(d));dir[i]=nrm(d);
            Vec3 prev=i?across[i-1]:reference;
            Vec3 a=add(prev,dir[i],-dot(prev,dir[i]));
            if(dot(a,a)<1e-5){Vec3 b=std::abs(dir[i].y)<.8?Vec3{0,1,0}:Vec3{0,0,1};a=cross(b,dir[i]);}
            across[i]=nrm(a);around[i]=cross(dir[i],across[i]);start[i+1]=start[i]+length[i];
        }
    }
    void uv(Vec3 w,double& u,double& v) const {
        double best=1e24,bs=0;int j=0;Vec3 os{};
        for(int i=0;i<edges;++i){
            Vec3 d=sub(w,p[i]);double l=clamp(dot(d,dir[i]),0.,length[i]);
            Vec3 o=add(d,dir[i],-l);double e=dot(o,o);
            if(e<best){best=e;j=i;bs=l;os=o;}
        }
        u=(start[j]+bs)/std::max(.01,start[edges]);
        v=.5+std::atan2(dot(os,around[j]),dot(os,across[j]))/TAU;
    }
};
static Vec3 minv(Vec3 a,Vec3 b,Vec3 c){
    Vec3 q=cross(b,c); double f=dot(a,q); if(std::abs(f)<1e-9)f=f<0?-1e-9:1e-9;
    return {q.x/f,q.y/f,q.z/f};
}

void buildPhotoGrid(const SolvedRig& r,double scale,const PhotoCoat& coat) {
    // Texture/depth sampling is independent from the geometric SDF grid. At normal
    // desktop sizes the latter is too coarse to resolve a subpixel coat boundary.
    photoStep_=std::min(uq_,std::max(.53,.84/std::max(.7,scale)));
    photoX_=mq_;photoY_=qV_;
    photoW_=1+int(std::ceil((FA_-1)*uq_/photoStep_));
    photoH_=1+int(std::ceil((pA_-1)*uq_/photoStep_));
    const int w=photoW_,h=photoH_,n=w*h;const double invStep=1./photoStep_;
    photoGrid_.resize(n);auto *g=photoGrid_.data();
    for(int a=0;a<n;++a){g[a]={-1e10f,1e6f,-1e10f,-1e10f,0,-1,0};}
    // Rasterize smooth swept tail and ear sections as well as original depth primitives.
    // SDF already joins the slices in the silhouette. The old texture depth buffer
    // only saw isolated ellipsoids, so the tail alternately appeared on top of and
    // behind an intact ear in the empty intervals between slices.
    struct DepthShape {
        double x,y,z,xx,xy,yy,xz,yz,zz;
    };
    auto depthShape=[&](int j){
        const double xz=dzX_[j]*cXX_[j]+dzY_[j]*cXY_[j];
        const double yz=dzX_[j]*cXY_[j]+dzY_[j]*cYY_[j];
        return DepthShape{ex_[j],ey_[j],ez_[j],cXX_[j],cXY_[j],cYY_[j],
             xz,yz,dzVar_[j]+dzX_[j]*xz+dzY_[j]*yz};
    };
    auto between=[&](const DepthShape& a,const DepthShape& b,double f) {
        return DepthShape{mix(a.x,b.x,f),mix(a.y,b.y,f),mix(a.z,b.z,f),
          mix(a.xx,b.xx,f),mix(a.xy,b.xy,f),mix(a.yy,b.yy,f),
          mix(a.xz,b.xz,f),mix(a.yz,b.yz,f),mix(a.zz,b.zz,f)};
    };
    auto drawDepth=[&](int j,const DepthShape& s){
        const double sx=std::sqrt(std::max(.001,s.xx)),sy=std::sqrt(std::max(.001,s.yy));
        const double det=std::max(s.xx*s.yy-s.xy*s.xy,1e-6),
          xx=s.yy/det,xy=-2*s.xy/det,yy=s.xx/det,
          zx=xx*s.xz+.5*xy*s.yz,zy=.5*xy*s.xz+yy*s.yz,
          var=std::max(0.,s.zz-zx*s.xz-zy*s.yz);
        const int x0=std::clamp(int(std::ceil((s.x-sx-photoX_)*invStep)),0,w-1),
                  x1=std::clamp(int(std::floor((s.x+sx-photoX_)*invStep)),0,w-1),
                  y0=std::clamp(int(std::ceil((s.y-sy-photoY_)*invStep)),0,h-1),
                  y1=std::clamp(int(std::floor((s.y+sy-photoY_)*invStep)),0,h-1);
        const int part=part_[j];const double edgeUnit=std::min(sx,sy);
        for(int iy=y0;iy<=y1;iy++){
            const double dy=photoY_+iy*photoStep_-s.y,c=1.-yy*dy*dy,b=xy*dy,base=s.z+zy*dy;
            double dx=photoX_+x0*photoStep_-s.x;auto *row=g+iy*w+x0;
            for(int ix=x0;ix<=x1;++ix,++row,dx+=photoStep_){
                double a=c-(xx*dx+b)*dx;if(a<0)continue;
                const double z=base+zx*dx+std::sqrt(a*var);
                if(z>row->d){row->d=float(z);row->who=j;}
                if(part==PART_BODY&&z>row->bodyDepth)row->bodyDepth=float(z);
                if(part==PART_SKULL&&z>row->skullDepth){
                    row->skullDepth=float(z);
                    row->skullEdge=float(edgeUnit*a/(1.+std::sqrt(std::max(0.,1.-a))));
                }
            }
        }
    };
    for(int j=0;j<ellCount_;++j){
        const DepthShape a=depthShape(j);
        drawDepth(j,a);
        const int part=part_[j];
        if(j+1>=ellCount_||part_[j+1]!=part||
            (part!=PART_TAIL&&part!=PART_EARL&&part!=PART_EARR))continue;
        const DepthShape b=depthShape(j+1);
        const double dist=std::sqrt((a.x-b.x)*(a.x-b.x)+(a.y-b.y)*(a.y-b.y)+(a.z-b.z)*(a.z-b.z));
        // Denser than the actual texture sampling. The geometry, positions,
        // silhouette and eye decals are untouched: these are virtual depth rays.
        const int slices=std::clamp(int(std::ceil(dist/.57)),2,18);
        for(int k=1;k<slices;++k)drawDepth(j,between(a,b,double(k)/slices));
    }
    const Vec3 ix=minv(r.hx,r.hy,r.hz),iy=minv(r.hy,r.hz,r.hx),iz=minv(r.hz,r.hx,r.hy);
    const Vec3 fw=nrm(sub(r.chest,r.pelvis)),up=nrm(add(r.back,fw,-dot(r.back,fw)),{0,1,0});
    const double span=vlen(sub(r.chest,r.pelvis)),rad=mix(15.2,19.2,r.up)*clamp(std::pow(28./std::max(r.sl,8.),.25),.93,1.13);
    const Vec3 mid=lerpV(r.pelvis,r.chest,.50),lat=r.F.dir({1,0,0});
    struct EarFrame{Vec3 tip,dir,across;double length,width;};EarFrame ear[2];
    for(int e=0;e<2;++e){
        const double side=e==0?1.:-1.; Vec3 tip=e==0?r.earLTip:r.earRTip;
        // The taper/ears rotate with the animated tip rather than being screen-space stickers.
        Vec3 root=r.hp(side*15.5,16.,-.9),d=sub(root,tip),t=nrm(d);
        ear[e]={tip,t,nrm(add(r.hx,t,-dot(r.hx,t)),lat),std::max(1.,vlen(d)),std::max(.1,vlen(r.hx))};
    }
    SkinCurve limbs[5];for(int l=0;l<4;++l){
        const auto& q=r.legs[l];auto& k=limbs[l];k.p[0]=q.hip;k.p[1]=q.knee;k.p[2]=q.paw;k.p[3]=q.foot;
        // The foot is a small actual ellipsoid: keep some longitudinal gradient on its toe.
        k.p[4]=add(q.foot,nrm(sub(q.toe,q.foot),r.F.dir({0,0,1})),4.);
        k.init(5,lat);
    }
    static_assert(TAIL_N < 14, "SkinCurve must fit all tail points");
    for(int i=0;i<=TAIL_N;++i)limbs[4].p[i]=r.tail[i];
    limbs[4].init(TAIL_N+1,lat);
    const int mip=(scale<.85)?2:((scale<2.05)?1:0);
    auto headTex=[&](Vec3 p,double* headY=nullptr){
            double u=.5,v=.5;

            const Vec3 d=sub(p,r.head); const double nx=clamp(dot(d,ix)/SKULL[0],-1.,1.);
            const double ny=clamp(dot(d,iy)/SKULL[1],-1.,1.),nz=dot(d,iz)/SKULL[2];
            if(headY)*headY=ny;
            const double off=.5*nx*(1.22-.22*nx*nx);
            u=.5+off;v=.5-.5*ny*(.82+.18*ny*ny);
            if(nz<-.18)return coat.sample(1,.5-off,v,mip);
            if(nz<.12)return PhotoCoat::mix256(coat.sample(1,.5-off,v,mip),coat.sample(0,u,v,mip),int(256*smooth(nz,-.18,.12)));
            return coat.sample(0,u,v,mip);
    };
    auto bodyTex=[&](Vec3 p){
        Vec3 d=sub(p,mid);return coat.sample(2,.5-dot(d,fw)/(span+2.05*rad),.5-dot(d,up)/(2.12*rad),mip);
    };
    for(int y=0;y<h;++y)for(int x=0;x<w;++x){
        auto& c=g[y*w+x]; if(c.who<0)continue;
        c.distance=0;const double px=photoX_+photoStep_*x,py=photoY_+photoStep_*y;
        auto world=[&](double z){return Vec3{px,-py*CE+z*SE,py*SE+z*CE};};
        Vec3 p=world(c.d);const int part=part_[c.who];
        double u=.5,v=.5;int tile=0;
        if(part==PART_SKULL||part==PART_BODY){
            if(c.skullDepth>-1e9&&c.bodyDepth>-1e9){
                // Smooth only the attached skull/torso material junction. The depth
                // winner remains unchanged: a detached tail or leg cannot leak
                // through. Feather near the lower skull where it meets the neck,
                // not the brow, ears, eyes or outside silhouette.
                const double dz=c.skullDepth-c.bodyDepth;
                double ny=0.;
                const Vec3 hp=world(c.skullDepth);
                const uint32_t hc=headTex(hp,&ny),bc=bodyTex(world(c.bodyDepth));
                const double joint=smooth(-ny,.22,.57);
                double headWeight=(part==PART_SKULL?1.:0.);
                if(joint>.001){
                    const double depthWeight=smooth(dz,-3.3,3.3);
                    double seam=depthWeight*smooth(c.skullEdge,.05,3.4);
                    // The edge factor and depth factor jointly make the atlas
                    // connection continuous as the skull grazing edge disappears.
                    headWeight=mix(headWeight,seam,joint);
                }
                c.rgb=PhotoCoat::mix256(bc,hc,int(256*headWeight));
            }else c.rgb=(part==PART_SKULL?headTex(p):bodyTex(p));
            continue;
        } else if(part==PART_EARL||part==PART_EARR) {
            int e=part==PART_EARL?0:1;const auto& f=ear[e];Vec3 d=sub(p,f.tip);
            v=clamp(dot(d,f.dir)/f.length,0.,1.);const double hw=1.6+11.8*std::sqrt(v);
            u=.5+dot(d,f.across)/(2.*hw*f.width);tile=e==0?4:3;
        } else {
            tile=5; const int e=part==PART_TAIL?4:std::clamp(part-1,0,3);
            limbs[e].uv(p,u,v);
            // Go out and back around the limb on the same camera-observed band.
            // Periodic reflection at both ends removes the texture seam.
            v=1.-std::abs(2.*v-1.);
        }
        c.rgb=coat.sample(tile,u,v,mip);
    }
    // The smooth SDF joins and AA fringe extend a few samples beyond individual ellipsoids.
    // Fill those texels with their nearest genuine surfel, not the stock palette or black holes.
    auto expand=[](PhotoGridNode& a,const PhotoGridNode& b,float cost){
        if(b.distance+cost<a.distance){a.distance=b.distance+cost;a.rgb=b.rgb;}
    };
    for(int pass=0;pass<2;++pass){int dir=pass?-1:1;
        const int y0=pass?h-1:0,x0=pass?w-1:0;
        for(int nn=0, y=y0;nn<h;++nn,y+=dir)for(int mm=0,x=x0;mm<w;++mm,x+=dir){
            auto& a=g[y*w+x];if(!a.distance)continue;
            if(mm)expand(a,g[y*w+x-dir],1.f);
            if(nn){const int r0=(y-dir)*w;
                expand(a,g[r0+x],1.f);
                if(mm)expand(a,g[r0+x-dir],1.42f);
                if(mm+1<w)expand(a,g[r0+x+dir],1.42f);
            }
        }
    }
}

uint32_t samplePhotoGrid(double x,double y) const {
    const double u=clamp((x-photoX_)/photoStep_,0.,photoW_-1.),v=clamp((y-photoY_)/photoStep_,0.,photoH_-1.);
    const int ix=int(u),iy=int(v),dx=ix<photoW_-1,dy=iy<photoH_-1?photoW_:0;
    const auto *g=photoGrid_.data()+iy*photoW_+ix;
    const int a=int((u-ix)*256),b=int((v-iy)*256);
    return PhotoCoat::mix256(PhotoCoat::mix256(g[0].rgb,g[dx].rgb,a),
                             PhotoCoat::mix256(g[dy].rgb,g[dy+dx].rgb,a),b);
}
