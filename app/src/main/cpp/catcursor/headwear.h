// SPDX-License-Identifier: MIT
// Headwear 180–187 and facewear 114–116 adapted from drawHeadTop2D,
// drawFace2D and buildHeadTopMeshGroup, Copyright (c) 2026 KuroCat Contributors.
// https://github.com/qianyiai/KuroCat/blob/f4612ebe9b24cb2c695b54764b9dc677cc4577c7/src/wardrobeAccessories.ts
#pragma once

inline void Wardrobe::hat(Ink ink, int id, uint32_t cloth, double face, double turn, double swing,
                          double pitch, double time) {
    auto& c=ink.c;
    // In the crown's rolled frame, face and turn are the front and side
    // components of the view. Normalize yaw before rotating any pinned detail.
    const double horizontal=std::max(.001,std::hypot(face,turn));
    face/=horizontal; turn/=horizontal;
    const double lift=std::sqrt(std::max(0.,1.-pitch*pitch));
    const double side=std::abs(turn);
    // Soft upper-left light on the actual vector path, including recolored hats.
    auto fabricFill=[&](uint32_t color,double x,double y,double w,double h,uint32_t edge,double stroke){
        c.fillTexture([&](double u,double v){
            const double nx=(u-x)/w+.32,ny=(v-y)/h+.47;
            const double light=std::clamp(.19-.18*nx*nx-.15*ny*ny,-.32,.19);
            return dye(color,light>0?0xfff8e9:0x161024,std::abs(light));
        });
        if(edge) ink.paint(0,edge,stroke);
    };
    auto contact=[&](double y,double width,double height){
        c.save(); c.setGlobalAlpha(c.globalAlpha()*.15);
        ink.oval(0,y,width,height,0x291e36); c.restore();
    };
    if(id>=180 && id<=187){
        // KuroCat's Canvas paths are in a ~115-unit face chart. Map its
        // (0,-48) mount to r.hp(0,19.5,1), retaining local path coordinates.
        constexpr uint32_t colors[]={0x2d214a,0xc44552,0x66cc52,0xffe066,0xe9c87b,0x48b8e8,0xf8f9fc,0xf0d89c};
        constexpr uint32_t accents[]={0xf5c842,0xf5d27a,0xb4f06c,0xfff6c2,0xd9483b,0xffe27a,0xe2e6f0,0xc45b47};
        if(!cloth) cloth=colors[id-180];
        const uint32_t acc=accents[id-180],edge=dye(cloth,0x130f26,.53);
        c.scale(.405,.405);
        if(id==183){
            // Project the centerline of KuroCat's 36-segment torus (R=.28,
            // tube=.032, rotation.x=pi/2-.12) onto the rolled crown plane.
            // Keeping the stroke circular avoids a vanishing edge-on tube.
            // TouchCat's pointed ears extend well above the skull mount.
            const double rise=54.+3.5*std::sin(time*2.6);
            c.translate(0,-rise*lift);
            c.beginPath();
            for(int i=0;i<36;++i){
                const double angle=Ink::turn*i/36.,x=30.*std::cos(angle),y=30.*std::sin(angle);
                const double z=y*std::cos(.12);
                const double u=x*face+z*turn,v=(z*face-x*turn)*pitch-y*std::sin(.12)*lift;
                if(i) c.lineTo(u,v); else c.moveTo(u,v);
            }
            c.closePath(); c.save(); c.setGlobalAlpha(c.globalAlpha()*.21);
            ink.paint(0,cloth,11); c.restore();
            ink.paint(0,dye(cloth,0xc77c17,.36),60.*.032/.28);
            ink.paint(0,cloth,5.5); ink.paint(0,acc,2);
            return;
        }
        if(id==185){
            // The clip belongs to the right ear. Its visible side turns away
            // with that ear, rather than switching ears at the profile.
            const double normal=.72*face-.69*turn;
            if(normal<0) return;
            c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(normal,0,.30));
            c.translate(30*face+23*turn,2*lift+pitch*(17*face-24*turn));
            c.rotate(.38*face+.05*swing); c.scale(.52+.48*std::max(0.,normal),1);
            contact(3,16,9);
            c.beginPath(); c.ellipse(0,0,16,9,0,0,Ink::turn); c.closePath();
            fabricFill(cloth,0,0,16,9,edge,1.4);
            ink.shape({{13,0},{24,-8},{24,8}},acc,0xb17733,1.2);
            ink.oval(-8,-1,2.2,2.2,0x14161f); ink.oval(-8.6,-1.8,.8,.8,cream);
            ink.oval(1,-7.7,5,2.5,acc,0,.1);
            return;
        }
        if(id==182){
            c.rotate(.1*std::sin(time*2.8)+.055*swing);
            contact(3,7,3);
            c.beginPath(); c.moveTo(0,4); c.quadraticCurveTo(3*face,-12,0,-24);
            ink.paint(0,edge,5.5); ink.paint(0,cloth,4);
            for(double s:{-1.,1.}){
                c.save(); c.translate(11*s*face,-25-5*s*turn); c.rotate(-.4*s*face);
                c.scale(1.-.32*side,1.);
                c.beginPath(); c.ellipse(0,0,13,6.5,0,0,Ink::turn); c.closePath();
                fabricFill(s<0?cloth:acc,0,0,13,6.5,edge,1.5);
                c.beginPath(); c.moveTo(-10*s*face,1); c.quadraticCurveTo(0,2,8*s*face,-1);
                ink.paint(0,dye(acc,cream,.45),1.4); c.restore();
            }
            return;
        }
        c.translate(0,-2.5); c.rotate(.034*swing);
        c.scale(1.-.105*side,.82+.18*lift);
        // A small curved return on the horizontal bands keeps the original
        // width and height but makes their edges wrap the crown in profile.
        auto band=[&](double w,double y,double h,uint32_t dyeColor){
            const double bow=3.+4.*pitch;
            c.beginPath(); c.moveTo(-w,y); c.quadraticCurveTo(0,y+bow,w,y);
            c.lineTo(w,y+h); c.quadraticCurveTo(0,y+h+bow,-w,y+h); c.closePath();
            fabricFill(dyeColor,0,y+h*.6,w,h,0,0);
        };
        if(id==180 || id==184){
            const bool witch=id==180;
            c.rotate((witch?-.08:-.04)*face);
            const double y=witch?2.:3.,w=witch?54.:56.;
            const double h=(witch?11.:12.)*std::clamp(.68+std::abs(pitch),.7,1.32);
            const uint32_t outline=witch?dye(cloth,0x03020b,.42):0x9c7834;
            contact(y+h-2,35,5);
            ink.oval(0,y+2,w,h,dye(cloth,outline,.63),outline,0,2);
            c.beginPath(); c.ellipse(0,y,w,h,0,0,Ink::turn); c.closePath();
            fabricFill(cloth,0,y,w,h,outline,2);
            if(witch){
                const double tip=16.*face-3.*turn;
                c.beginPath(); c.moveTo(-27,0); c.quadraticCurveTo(-15+7*face,-37-5*face,tip,-64);
                c.quadraticCurveTo(15+7*face,-37+5*face,27,0); c.closePath();
                fabricFill(cloth,0,-22,24,38,outline,2);
                band(24,-10,8,acc);
                c.save(); c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(face,0,.36));
                c.translate(21*turn,1.8*face); c.scale(std::max(.21,face),1);
                ink.shape({{-7,-11},{7,-11},{7,-1},{-7,-1},{-7,-11}},0,0xffe58f,2.5);
                c.restore();
            }else{
                c.beginPath(); c.arc(0,1,29,PI,Ink::turn); c.closePath();
                fabricFill(cloth,0,-9,29,18,outline,2); band(29,-6,7,acc);
                const double f=.55*face-.83*turn;
                c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(f,-.08,.3));
                c.translate(25*face+16*turn,-2); c.scale(.62+.38*f,1);
                for(double s:{-1.,1.}) ink.oval(5*s,0,6,4,acc,0x9f362d,-s*.25,1.2);
                ink.oval(0,0,2.7,3.3,dye(acc,cream,.25));
            }
        }else if(id==181){
            c.translate(6*face,-5); c.rotate(.16*face);
            contact(14,28,6);
            ink.oval(0,14,31,8,dye(cloth,edge,.66),edge,0,2);
            c.beginPath(); c.ellipse(0,0,42,18,0,0,Ink::turn); c.closePath();
            fabricFill(cloth,0,0,42,18,edge,2);
            ink.shape({{0,-17},{4*face,-26}},0,edge,6);
            ink.shape({{0,-17},{4*face,-26}},0,cloth,4);
            const double f=.85*face+.53*turn;
            c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(f,-.05,.34));
            c.translate(-18*face+31*turn,2); c.scale(std::max(.3,f),1);
            ink.oval(0,0,4.5,4.5,acc,0x9b603d,0,1.4); ink.oval(-1,-1,1.65,1.5,cream);
        }else if(id==186){
            c.translate(0,-2); c.rotate(-.04*face); contact(4,23,4);
            for(double s:{-1.,1.,0.}){
                const double x=18*s+turn*(s?1.:-4.),y=s?-18.:-25.,radius=s?15.:19.;
                c.beginPath(); c.arc(x,y,radius,0,Ink::turn); c.closePath();
                fabricFill(cloth,x,y,radius,radius,dye(cloth,0x182038,.29),2);
            }
            band(24,-14,17,cloth); ink.paint(0,dye(cloth,0x182038,.35),2);
            band(23,-2,4,acc);
        }else{
            c.translate(0,1); contact(11,34,5);
            c.beginPath(); c.moveTo(-48,8); c.lineTo(-32,-20); c.lineTo(32,-20);
            c.lineTo(48,8); c.quadraticCurveTo(0,14,-48,8); c.closePath();
            fabricFill(cloth,0,-5,43,18,dye(cloth,0x231728,.36),2);
            ink.oval(0,-20,32,3+6*std::abs(pitch),dye(cloth,cream,.2),dye(cloth,dark,.33),0,1.6);
            band(35,-4,5,acc);
        }
        return;
    }
    if (id < 100 || id > 109) return;
    constexpr uint32_t fabric[] = {0xc86140,0x374782,0x8cc0ce,0x394360,0x398062,0xf7b655,
                                   0x293452,0x73895c,0x24537d,0x8c4779};
    if (!cloth) cloth=fabric[id-100];
    const auto light=dye(cloth,cream,.32), shade=dye(cloth,0x231c30,.44);
    // The mount already moves with r.hz. Only the brim and the front-facing
    // ornaments project forward, never the whole cap or its contact shadow.
    c.translate(.65*turn,-.65); c.rotate(.037*swing);
    c.scale((id>=106?.94:1.)-.09*side,(id>=106?.91:1.)*(.84+.16*lift));
    contact(2.6,id==103?10.:12.4,2.7);
    const double depth=std::clamp(.73+std::abs(pitch),.72,1.36);
    if (id == 106) {
        c.rotate(-.16*face);
        ink.oval(0,1.2,16.5,4.1*depth,0x14192e,0x10162c);
        ink.oval(0,-.45,16.5,3.8*depth,cloth,0x677494,0,.8);
        c.beginPath(); c.moveTo(-10,0); c.quadraticCurveTo(-8,-9,-11.7,-20);
        c.lineTo(11.7,-20); c.quadraticCurveTo(8,-9,10,0); c.quadraticCurveTo(0,3,-10,0);
        c.closePath(); fabricFill(cloth,0,-10,10,13,0x162033,1.1);
        ink.oval(0,-20,11.7,3.2*depth,dye(cloth,cream,.14),0x152038);
        c.beginPath(); c.moveTo(-10,-6); c.quadraticCurveTo(0,-3,10,-6);
        c.lineTo(10,0); c.quadraticCurveTo(0,3,-10,0); c.closePath(); ink.paint(0xaf364a,0x611f3d,.85);
        c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(face-turn*.42,-.17,.3));
        c.translate(7.5*turn-1.,0); c.scale(std::max(.55,face),1);
        c.beginPath(); c.moveTo(5,-7); c.bezierCurveTo(-3,-6,1,5,8,-1);
        c.quadraticCurveTo(2,0,5,-7); c.closePath(); ink.paint(gold);
        ink.star(7,-5,1.75,cream,4);
    } else if (id == 107) {
        c.rotate(-.12*face);
        ink.oval(10*turn,1.1*face,15,3.8,0x573a29,dark,.14*turn);
        c.beginPath(); c.moveTo(-17,-2); c.bezierCurveTo(-17,-16,3,-19,15,-9);
        c.quadraticCurveTo(20,-4,15,0); c.quadraticCurveTo(-8,5,-17,-2); c.closePath();
        fabricFill(cloth,0,-7,17,9,0x384836,1.3); c.save(); c.clip();
        for(int i=0;i<18;++i) {
            const double a=i*Ink::turn/18, f=face*std::cos(a)-turn*std::sin(a);
            if(f<=0) continue;
            const double x=18.*(turn*std::cos(a)+face*std::sin(a));
            c.beginPath(); c.moveTo(.56*x-2,-16); c.quadraticCurveTo(1.04*x,-10,x+1,4);
            ink.paint(0,0x435943,1.65*f);
            c.beginPath(); c.moveTo(.56*x,-16); c.quadraticCurveTo(1.04*x+2,-10,x+3,4);
            ink.paint(0,0xcac78d,.76*f);
        }
        for(double y : {-11.,-5.,1.}) {
            c.beginPath(); c.moveTo(-18,y-2); c.quadraticCurveTo(0,y+2,18,y-2); ink.paint(0,0x394f37,1.25);
        }
        c.restore(); ink.oval(-2,-14,2.9,1.5,0x573e29,dark);
        c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(face+turn*.7,-.08,.32));
        ink.oval(-10+8*turn,-2,2.1,2.1,gold,0x714831);
    } else if (id == 108) {
        c.rotate(.12*face);
        ink.oval(9*turn,face,13.5,4.,0x17293d,0x1c2836);
        c.beginPath(); c.moveTo(-13,-4); c.bezierCurveTo(-28,-15,-3,-17,12,-14);
        c.quadraticCurveTo(23,-11,13,-4); c.closePath(); fabricFill(0xfff6d9,0,-10,19,7,0x334459,1.15);
        ink.shape({{-13,-7},{0,-5.5},{13,-7},{12,0},{0,2},{-12,0}},cloth,0x142a45);
        ink.shape({{-12,-1},{0,1},{12,-1}},0,gold,1.25);
        c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(face,-.04,.31));
        c.translate(12*turn,0); c.scale(std::max(.24,face),1);
        ink.oval(0,-6,5.1,5.1,0x213c58,0xf3ba58,0,1.25);
        ink.star(0,-6,4.25,cream,4,.36); ink.oval(0,-6,1.15,1.15,0xe57144);
    } else if (id == 109) {
        c.rotate(.12*face);
        c.beginPath(); c.moveTo(-14,-1); c.quadraticCurveTo(-6,-24,6,-17);
        c.quadraticCurveTo(11,-16,14,0); c.closePath(); fabricFill(cloth,0,-6,13,11,0x412643,1.1);
        ink.shape({{-12,-8},{12,-6},{14,-1},{-14,-2}},0x492645);
        c.beginPath(); c.moveTo(-22,-5); c.quadraticCurveTo(0,2,22,-6);
        c.bezierCurveTo(23,9,-21,7,-22,-5); c.closePath(); fabricFill(cloth,0,0,21,5,0x412640,1.25);
        c.beginPath(); c.moveTo(-18,-2.5); c.quadraticCurveTo(0,5,18,-3.5); ink.paint(0,0xe3a2b9,1.4);
        c.translate(8*face+10*turn,-5); c.rotate(-.82*(1.-face)+.13*swing); c.translate(-8,5);
        c.beginPath(); c.moveTo(8,-5); c.quadraticCurveTo(7,-23,25,-26);
        c.lineTo(22,-16); c.lineTo(17,-15); c.lineTo(21,-13); c.quadraticCurveTo(18,-8,8,-5);
        c.closePath(); ink.paint(0x37aa9c,0x16555e); ink.shape({{8,-5},{15,-15},{22,-23}},0,0xc5eee0,1.45);
        ink.oval(8,-5,3.6,3.6,gold,0x864532); ink.oval(8,-5,1.5,1.5,0xc5444f);
    } else if (id == 103) {
        ink.oval(0,-2,11,5.4,shade,dark);
        const double tip=15*face+3*turn, z=.33*depth;
        c.beginPath(); c.moveTo(-19*face,-8+19*turn*z); c.lineTo(-19*turn,-8-19*face*z);
        c.lineTo(19*face,-8-19*turn*z); c.lineTo(19*turn,-8+19*face*z); c.closePath();
        fabricFill(cloth,0,-8,16,8,dark,1.25);
        const double y=-8+(3*face-15*turn)*z;
        c.beginPath(); c.moveTo(0,-8); c.lineTo(tip,y); c.quadraticCurveTo(tip,y+4,tip+2*swing,y+9);
        ink.paint(0,gold,1.44); ink.oval(tip+2*swing,y+10,1.7,3.,gold,0,-.22*swing);
        ink.oval(0,-8,1.62,1.18,light);
    } else if (id == 105) {
        // Six gold points around a hollow band, far facets first.
        for(int layer:{-1,1}) for(int i=0;i<6;++i){
            const double a=Ink::turn*i/6,f=face*std::cos(a)-turn*std::sin(a);
            if((f>0?1:-1)!=layer) continue;
            const double x=turn*std::cos(a)+face*std::sin(a), y=3.1*f*depth;
            const double l=.866*x-.5*f,h=.866*x+.5*f;
            const double ly=3.1*(.866*f+.5*x)*depth,hy=3.1*(.866*f-.5*x)*depth;
            const auto panel=layer<0?shade:dye(cloth,light,.55-.4*x);
            ink.shape({{11*l,ly},{13*l,-7+ly},{14*x,-15+y},{13*h,-7+hy},{11*h,hy}},panel,0x8b5131,.83);
            ink.oval(14*x,-15+y,1.55,1.55,layer<0?shade:gold,0x8b5131,0,.8);
        }
        c.beginPath(); c.moveTo(-11,-2); c.quadraticCurveTo(0,5*depth,11,-2); ink.paint(0,shade,1.25);
        if(face>0) ink.oval(10*turn,-3,2.35*face,3.1,0xb64750,cream);
    } else if (id == 104) {
        c.rotate(-.24*face+.08*turn);
        ink.oval(0,-1,12,4,shade,dark);
        c.beginPath(); c.ellipse(-2*face,-6,16,8,0,0,Ink::turn); c.closePath();
        fabricFill(cloth,-2*face,-6,16,8,dark,1.15);
        ink.oval(-2*face,-14,2.3,2.5,cloth,dark);
        for(int x=-1;x<2;++x) {
            const double f=face*std::cos(x*.46)-turn*std::sin(x*.46);
            if(f>.05) ink.oval(11*(turn*std::cos(x*.46)+face*std::sin(x*.46)),-5,2*f,2.1,0xd3e6a0);
        }
    } else {
        c.beginPath(); c.ellipse(0,-5,14,10.7,0,0,Ink::turn); c.closePath();
        fabricFill(cloth,0,-5,14,10.7,dark,1.12);
        if (id == 100) {
            for(int i=0;i<16;++i){
                const double a=Ink::turn*i/16.,f=face*std::cos(a)-turn*std::sin(a);
                if(f<.08) continue;
                double x=12.*(turn*std::cos(a)+face*std::sin(a));
                ink.shape({{x*.76,-11},{x+f,-7},{x,-3}},0,cream,.95);
            }
            ink.oval(1.4*swing,-16,3.8,3.8,cream,shade);
            c.beginPath(); c.moveTo(-14,-3); c.quadraticCurveTo(0,0,14,-3);
            c.quadraticCurveTo(17,0,14,3); c.quadraticCurveTo(0,6,-14,3);
            c.quadraticCurveTo(-17,0,-14,-3); c.closePath(); fabricFill(light,0,0,15,4,shade,1.15);
        } else {
            for(int i=-1;i<=1;++i){
                const double a=i*.72,f=face*std::cos(a)-turn*std::sin(a);
                if(f<.04) continue;
                c.save(); c.translate(11.4*(turn*std::cos(a)+face*std::sin(a)),-7); c.scale(f,1.);
                if(id==101) ink.star(0,0,i?2.42:4.65,i?cream:gold,i?4:5);
                else ink.oval(0,0,1.6,2.7,cream,0,.32);
                c.restore();
            }
            const double brim=id==102?18.:14.;
            const double offset=id==101?7.5*turn:1.5*turn;
            ink.oval(0,.3,13,2.2,shade,dark);
            if(id==102||face>-.4){
                c.setGlobalAlpha(c.globalAlpha()*(id==102?1.:CatRig::smooth(face,-.4,.1)));
                ink.oval(offset,1+face,brim,3.25*depth,cloth,shade,.1*turn);
                c.beginPath(); c.moveTo(offset-9,1); c.quadraticCurveTo(offset,4+face,offset+9,1+turn);
                ink.paint(0,light,1.3);
            }
        }
    }
}

inline void Wardrobe::lenses(Ink ink, const Rig& r, const CatRig& rig, int id, uint32_t color) {
    if (id < 110 || id > 116) return;
    constexpr uint32_t frame[] = {0x91592c,0x226786,0x762e52,0x597d55,0x0f1118,0xe8c15d,0xff7aa8};
    if (!color) color=frame[id-110];
    auto& c=ink.c;
    const auto face=CatRig::project(CatRig::nrm(r.hz));
    if (face.depth<-.43) return;
    if (id==116) {
        // KuroCat's heart-blush uses pink ellipses and small gold dots. Follow
        // the cheek surface so both marks disappear around the cheek in profile.
        for (double s:{-1.,1.}) {
            auto cheek=rig.makeDecal(r,s*.76,-.24);
            c.save(); c.setGlobalAlpha(c.globalAlpha()*CatRig::smooth(cheek.eval(0,0).f,.07,.30));
            CatRig::faceSpot(c,cheek,0,0,7.5*.5,4.5*.5,RGBA::fromHex(color,217));
            CatRig::faceSpot(c,cheek,s*7*.5,6*.5,3*.5,3*.5,RGBA::fromHex(0xffe066));
            c.restore();
        }
        return;
    }
    // The eyes use the skull chart, not a flat plane. Sample the two tangent
    // axes at each socket independently. This includes head tilt, head scale,
    // breed proportions and foreshortening without following pupil movement.
    const double fit=std::clamp(1.+.55*(r.eyeScale-1.),.84,1.12);
    const double scale=CatRig::vlen(r.hx)/CatRig::HEAD_SCALE;
    const bool pixel=id==114;
    const double radius=pixel?22.:16.5;
    const double bar=pixel?-13.:0.;
    struct Lens {
        double x,y,a,b,g,h,alpha;
        Ink::Pt point(double u,double v) const {return {x+a*u+g*v,y+b*u+h*v};}
    } lenses[2];
    for(int i=0;i<2;++i){
        const double s=i?1.:-1.;
        auto eye=rig.makeDecal(r,s*CatRig::EYE_AZ,CatRig::EYE_EL);
        auto p=eye.eval(0,0),l=eye.eval(-5,0),q=eye.eval(5,0);
        // Stay above the muzzle blend when measuring frame height. Probing
        // five units below the eye would pull the rim down a dog's snout.
        auto t=eye.eval(0,2),b=eye.eval(0,-2);
        const double k=.05*fit, v=.12*fit;
        lenses[i]={p.u,p.v,k*(q.u-l.u),k*(q.v-l.v),v*(b.u-t.u),v*(b.v-t.v),
                   p.ok?CatRig::smooth(p.f,.07,.31)*CatRig::smooth(face.depth,-.43,-.10):0.};
    }
    const auto bridge=rig.makeDecal(r,0,CatRig::EYE_EL).eval(0,0);
    const double both=std::min(lenses[0].alpha,lenses[1].alpha);
    if(bridge.ok && both>0){
        auto a=lenses[0].point(radius,bar),b=lenses[1].point(-radius,bar);
        c.save(); c.setGlobalAlpha(c.globalAlpha()*both);
        c.beginPath(); c.moveTo(a.x,a.y);
        if(pixel) c.lineTo(b.x,b.y);
        else c.quadraticCurveTo(bridge.u+2.5*r.hy.x,bridge.v+2.5*CatRig::project(r.hy).y,b.x,b.y);
        ink.paint(0,color,scale*(pixel?3.15:id==111?1.8:1.08)); c.restore();
    }
    for(int i=0;i<2;++i){
        const double s=i?1.:-1.;
        const auto& lens=lenses[i];
        if(lens.alpha<=0) continue;
        c.save(); c.setGlobalAlpha(c.globalAlpha()*lens.alpha);
        const auto temple=rig.makeDecal(r,s*1.35,pixel?.36:.2).eval(0,0);
        if(temple.ok){
            auto p=lens.point(s*radius,bar);
            c.beginPath(); c.moveTo(p.x,p.y); c.lineTo(temple.u,temple.v);
            ink.paint(0,dye(color,dark,.35),scale*(pixel?2.:id==111?1.8:.93));
        }
        c.transform(lens.a,lens.b,lens.g,lens.h,lens.x,lens.y);
        if(pixel){
            // Two socket-local halves of the original 92 x 8 brow bar and
            // 36/28/20 stepped lens. One contour avoids cracks between rows.
            c.translate(0,1);
            ink.shape({{-23,-18},{23,-18},{23,-10},{-23,-10}},color,0x596477,1.4);
            ink.shape({{-18,-10},{18,-10},{18,-2},{14,-2},{14,5},{10,5},{10,11},
                       {-10,11},{-10,5},{-14,5},{-14,-2},{-18,-2}},color);
            ink.shape({{-12,-10},{-6,-10},{-6,-5},{-12,-5}},0xffffff);
            ink.shape({{-6,-4},{0,-4},{0,1},{-6,1}},0xffffff);
        } else {
            const double height=id==112?12.5:16.5;
            if(id==111||id==112||id==115){
                c.save(); c.setGlobalAlpha(c.globalAlpha()*(id==112?.8:id==111?.24:.18));
                ink.oval(0,0,radius,height,id==112?0x271d38:id==111?0x89dedc:0xa8e4ff);
                c.restore();
            }
            const double width=id==111?4.6:id==115?2.6:3.;
            ink.oval(0,.85,radius,height,0,dye(color,dark,.58),0,width+.55);
            ink.oval(0,0,radius,height,0,color,0,width);
            c.beginPath(); c.ellipse(0,0,radius,height,0,3.57,4.58);
            ink.paint(0,dye(color,cream,.58),1.8);
            if(id==111||id==112){
                const double glint=-6.+4*face.x;
                ink.shape({{glint-3,-1.8},{glint+2,-height*.66}},0,cream,2.4);
            }
            if(id==113){
                for(int j=0;j<5;++j) ink.oval(13*s+4.6*std::cos(j*Ink::turn/5),-10+4.6*std::sin(j*Ink::turn/5),3.1,3.1,0xffb9ba);
                ink.oval(13*s,-10,3.2,3.2,gold);
            }
        }
        c.restore();
    }
}
