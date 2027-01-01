package com.sincrown.client.vfx;

import static java.lang.Math.*;
import static com.sincrown.client.vfx.VfxTimeline.*;

/** Depth-tested light sprites, centered in the same local space as the combat mesh. */
public final class AuraTimeline {
    private AuraTimeline() {}
    @FunctionalInterface public interface Lights {
        void emit(Point point,double width,double height,int tint,double alpha);
    }
    public static void draw(Lights lights,Cue cue,double age,int color,int q,double length,double opacity) {
        if(age<0 || age>=cue.ticks() || q<2 || opacity<=.005) return;
        double t=age/cue.ticks(), fade=opacity*min(1,(1-t)*2.4);
        double ease=1-pow(1-t,3);
        if(cue.emblem()!=Emblem.NONE) {
            double u=max(0,(t-.16)/.84), flash=exp(-pow((t-.22)*12,2));
            double r=cue.radius()*(.16+.84*(1-pow(1-u,6)));
            if(t<.16) {
                for(int i=0;i<7;i++) lights.emit(polar(i*TAU/7+t*12.5,3.1-14*t,.85+5*t),.68,.68,color,fade*.62);
                return;
            }
            int count=switch(cue.emblem()) {
                case MIRROR,ROSE -> 9; case RUPTURE -> 11; case SUN -> 8; case MAW -> 5; default -> 6;
            };
            double spin=switch(cue.emblem()) {
                case MIRROR -> u*1.75; case SUN -> -u; case RUPTURE -> 0; case MAW -> u*7; default -> u;
            };
            // Spread the light as the petals separate, rather than adding full halos at the origin.
            double expansion=r/cue.radius();
            fade*=min(1,expansion*expansion*1.6);
            double lift=(.23+.77*(1-pow(1-u,6)))*min(1,(1-t)*3);
            for(int i=0;i<count;i++) {
                double a=TAU*i/count+spin;
                Point p=switch(cue.emblem()) {
                    case SUN -> polar(a,r*.62,4.28*lift);
                    case MIRROR -> polar(a,r*.77,(1.85+.38*sin(3*a))*lift);
                    case RUPTURE -> polar(a,r*.72,.42);
                    case ROSE -> polar(a,r*.86,1.92*lift);
                    case WINGS -> new Point((i%2==0?1:-1)*(1.7+i/2*1.55)*lift,(.65+i/2*1.98)*lift,-1.8);
                    case ORBIT -> polar(a,r*.8,(1.85+1.44*sin(a*2))*lift);
                    case MAW -> polar(a,r*.43,1.58*lift);
                    default -> polar(a,r,.4);
                };
                lights.emit(p,1.12+.42*flash,1.16+.42*flash,color,fade*(.56+.18*flash));
                if(q>=3) {
                    double height=(1.6+2.1*flash+.6*cos(a*3))*lift;
                    lights.emit(new Point(p.x(),height*.72,p.z()),.42+.32*flash,height,color,fade*(.31+.31*flash));
                }
            }
            if(q==4) for(int i=0;i<12;i++) lights.emit(polar(i*TAU/12-t,r*.92,.19),1.08,.38,color,.51*fade);
            return;
        }
        switch(cue.shape()) {
            case PROJECTION -> {
                if(cue.action().equals("devour_bite")) {
                    for(int i=-1;i<=1;i++) lights.emit(new Point(i*1.4,1.3,1.1+2.7*ease-i*i*.63),
                            .9,.57,color,fade*(.3+.55*sin(PI*t)));
                } else if(cue.action().equals("acid_belch")) {
                    for(int i=0;i<3+q;i++) {
                        double a=TAU*i/(3+q);
                        lights.emit(new Point(1.47*sin(a),.77+.68*cos(a),.57+4.32*ease),.61,.53,0xcad837,.61*fade);
                    }
                } else lights.emit(new Point(0,1.23,.57+4.32*ease),1.25,.86,color,fade);
            }
            case STEP -> {
                for(int side=-1;side<=1;side+=2) lights.emit(new Point(side*.56,.52,2*ease),.9,.54,color,.72*fade);
            }
            case IMPACT -> lights.emit(new Point(0,0,0),1.84,.85,color,fade*(1-t));
            case BEAM,RETURN -> {
                double head=cue.shape()==Shape.RETURN?1-t:t;
                lights.emit(new Point(0,.23*sin(head*PI),length*head),.71,.71,color,fade);
                lights.emit(new Point(0,0,cue.shape()==Shape.RETURN?0:length),1.15,.77,color,fade*.6);
            }
            case CUT -> lights.emit(polar(-1.25+t*.4+2.5*min(1,.23+t*3),1+3*ease,1.65-.45*t),1.24,.57,color,fade*.82);
            case VORTEX -> {
                for(int i=0;i<3;i++) lights.emit(polar(TAU*i/3+t*5,cue.radius()*(1-t)+.12,.33+1.35*t),1,.63,color,fade*.61);
            }
            case CROWN, WAVE, SEAL -> {
                for(int i=0;i<7;i++) lights.emit(polar(TAU*i/7-t*1.4,cue.radius()*(.18+.82*ease)*.88,.19),1,.44,color,fade*.45);
            }
            default -> { }
        }
    }
}
