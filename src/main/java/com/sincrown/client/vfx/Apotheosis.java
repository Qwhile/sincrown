package com.sincrown.client.vfx;

import static com.sincrown.client.vfx.VfxTimeline.*;
import static java.lang.Math.*;

/** Finite, deterministic cast choreography. All layers share the combat additive pass. */
final class Apotheosis {
    private Apotheosis() {}

    static void draw(Mesh m, Emblem style, double t, int color, int q, double opacity, double radius) {
        double charge=min(1,t/.16), u=max(0,(t-.16)/.84);
        double burst=1-pow(1-u,6), fade=opacity*min(1,(1-t)*2.4);
        double r=radius*(.16+.46*(1-charge)*(1-charge)+.84*burst);
        double flash=exp(-pow((t-.21)*12,2));
        // Preserve crystal facets during the short interval where the rings overlap.
        fade*=1-.27*flash;
        int n=16+q*10;
        int accent=switch(style) {
            case MIRROR -> 0x95ffef; case SUN -> 0xff9030; case ROSE -> 0xff8ad8;
            case ORBIT -> 0x80deff; case RUPTURE -> 0xff9627; case WINGS -> 0xffdc81;
            case MAW -> 0xe242a1; default -> color;
        };
        arc(m,n,color,fade,0,TAU,r,.21+.62*flash,.10,0);
        if(q>1) {
            arc(m,n,accent,fade*.72,0,TAU,r*.84,.12,.15,0);
            for(int i=0;i<12;i++) {
                double a=TAU*i/12-t;
                arc(m,n/6,color,fade*.7,a,.45,r*.76,.28,.09,0);
                m.quad(polar(a,r*1.06,.12),polar(a+.035,r*.92,.12),polar(a,r*.61,.12),
                        polar(a-.035,r*.92,.12),rgba(ice(color),fade),rgba(color,.24*fade));
            }
        }
        if(t<.16) {
            for(int i=0;i<7;i++) ribbon(m,n/2,color,fade,TAU*i/7+charge*2,1.7,r*1.36,.29,
                    .7+charge,.98,.64,.2);
            return;
        }
        double scale=.23+.77*burst, h=scale*min(1,(1-t)*3);
        if (flash>.012) {
            // Hollow column leaves the caster's eye position clear.
            for(int i=0;i<16;i++) {
                double a=i*TAU/16;
                double top=(3.6+1.75*cos(i*PI))*flash;
                m.quad(polar(a,1.26,.12),polar(a+.38,1.26,.12),polar(a+.38,1.9,top),polar(a,1.9,top),
                        rgba(color,fade*flash*.65),rgba(accent,0));
            }
            arc(m,n,ice(color),flash*fade,0,TAU,r*1.24,.45,.4,0);
        }
        if(q>1) {
            for(int i=0;i<8;i++) {
                double a=TAU*i/8-u;
                glow(m,polar(a,r*.92,.27),.48+flash*.46,color,fade*(.36+.32*flash));
            }
        }
        signature(m,style,u,color,accent,q,fade,r,h);
        if(q>1) sparks(m,u,color,accent,q,fade,style==Emblem.MAW);
    }

    // Crossed radial gradients keep the hot core soft without a framebuffer pass.
    static void glow(Mesh m,Point p,double radius,int color,double alpha) {
        for(int i=0;i<12;i++) {
            double a=i*TAU/12, b=(i+1)*TAU/12;
            double x=radius*cos(a), y=radius*sin(a), xx=radius*cos(b), yy=radius*sin(b);
            m.quad(p,p,p.add(x,y,0),p.add(xx,yy,0),rgba(color,alpha*.55),rgba(color,0));
            m.quad(p,p,p.add(0,y,x),p.add(0,yy,xx),rgba(color,alpha*.55),rgba(color,0));
        }
    }

    private static void sparks(Mesh m,double u,int color,int accent,int q,double fade,boolean reverse) {
        for(int i=0;i<q*13;i++) {
            double a=i*2.399963, delay=((i*17)%23)*.005;
            double v=(u-delay)/(.62+.09*(i%4));
            if(v<=0 || v>=1) continue;
            double alpha=fade*min(1,(1-v)*4);
            double reach=2.2+3.7*abs(sin(i*13.71)), peak=.4+2.8*abs(cos(i*9.81));
            Point p=flight(a,v,reach,peak,reverse);
            int tint=i%3==0?accent:color;
            Point tail=flight(a,max(0,v-.115),reach,peak,reverse);
            streak(m,p,tail,.036,tint,alpha);
            shard(m,p,.06+.085*(i%3),a+v*6,tint,alpha);
        }
    }

    private static Point flight(double a,double v,double reach,double peak,boolean reverse) {
        double travel=reverse?1-v:v;
        return polar(a+v*.57,.75+reach*travel*(2-travel),.27+4*peak*v*(1-v));
    }

    private static void streak(Mesh m,Point head,Point tail,double w,int color,double alpha) {
        m.quad(head.add(-w,0,0),head.add(w,0,0),tail,tail,rgba(ice(color),alpha),rgba(color,0));
        m.quad(head.add(0,-w,0),head.add(0,w,0),tail,tail,rgba(color,alpha),rgba(color,0));
    }
    private static void signature(Mesh m,Emblem style,double u,int color,int accent,int q,double alpha,double r,double h) {
        int n=16+q*10;
        switch(style) {
            case MIRROR -> {
                for(int i=0;i<9;i++) {
                    double a=i*TAU/9+u*1.75, y=1.85+.38*sin(3*a);
                    Point top=polar(a,r*.91,h*(y+1.52)), bottom=polar(a,r*.61,h*(y-1.27));
                    Point left=polar(a-.19,r*.72,y*h), right=polar(a+.19,r*.72,y*h);
                    Point center=polar(a,r*.77,y*h);
                    m.quad(top,left,bottom,center,rgba(accent,.8*alpha),rgba(color,.13*alpha));
                    m.quad(top,right,bottom,center,rgba(color,.28*alpha),rgba(accent,.54*alpha));
                    streak(m,top,left,.09,accent,alpha);
                    streak(m,bottom,right,.07,color,alpha);
                    shard(m,center,.21,.35,color,alpha);
                }
                for(int i=0;i<3;i++) ribbon(m,n,color,alpha,TAU*i/3-u*5,2.6,r*.98,.35,1.45*h,1.8*h,.14,-.65);
            }
            case WINGS -> {
                for(int side=-1;side<=1;side+=2) for(int i=0;i<10;i++) {
                    double k=i/9., curl=sin(PI*k);
                    Point root=new Point(side*(.32+.8*k),(.65+1.45*k)*h,-1);
                    Point tip=new Point(side*(1.65+3.42*k+.92*curl)*h,(.18+4.72*k+.4*sin(u*6))*h,-1.6-k);
                    Point bend=new Point(side*(1.12+1.86*k)*h,(.35+2.25*k)*h,-1.5-k);
                    m.quad(root,bend,tip,bend.add(0,.32*h,.18),rgba(color,.12*alpha),rgba(i%2==0?accent:color,.58*alpha));
                    streak(m,tip,bend,.055,accent,alpha*.83);
                    shard(m,tip,.13,side*.6,color,alpha);
                }
                arc(m,n,accent,alpha,0,TAU,1.65,.22,3.64*h,0);
                arc(m,n,color,alpha,0,TAU,1.38,.095,3.64*h,0);
            }
            case ROSE -> {
                for(int layer=0;layer<2;layer++) for(int i=0;i<9;i++) {
                    double a=i*TAU/9+(layer==0?u:-u)+layer*.35;
                    Point previous=null,other=null;
                    for(int j=0;j<=q+4;j++) {
                        double k=j/(q+4.), spread=.38*sin(PI*k), y=h*(.12+(1.8+layer*1.85)*k*k);
                        double rad=r*(.12+.81*(1-.32*layer)*sin(k*1.95));
                        Point l=polar(a-spread,rad,y), b=polar(a+spread,rad,y);
                        if(j>0) m.quad(previous,other,b,l,rgba(color,alpha*(.08+.22*k)),rgba(accent,alpha*.58*k*k));
                        previous=l;other=b;
                    }
                    shard(m,previous,.19,a,accent,alpha);
                }
            }
            case ORBIT -> {
                for(int i=0;i<3;i++) {
                    double a=TAU*i/3+u*1.6;
                    Point last=null;
                    for(int j=0;j<=n;j++) {
                        double b=TAU*j/n+u*4;
                        Point p=polar(a,r*.92*cos(b),h*(2.1+1.92*sin(b))).add(-sin(b)*cos(a)*1.8,0,sin(b)*sin(a)*1.8);
                        if(last!=null) m.quad(last,p,p.add(0,.095,0),last.add(0,.095,0),rgba(accent,alpha),rgba(color,.14*alpha));
                        if(j==0 || j==n/2) shard(m,p,.46,b,accent,alpha);
                        last=p;
                    }
                }
            }
            case MAW -> {
                for(int i=0;i<5;i++) ribbon(m,n,color,alpha,i*TAU/5+u*7,4.6,r,.72,1.18*h,1.96*h,.78,-.52);
                for(int i=0;i<19;i++) {
                    double a=i*TAU/19-u*3;
                    Point tip=polar(a+.18,r*.31,1.93*h);
                    m.quad(polar(a-.14,r*.67,.3),polar(a+.14,r*.67,.3),tip,tip,rgba(color,.1*alpha),rgba(accent,alpha));
                }
            }
            case SUN -> {
                arc(m,n,color,alpha,0,TAU,r*.62,.26,h*2.86,0);
                for(int i=0;i<16;i++) {
                    double a=i*TAU/16-u, top=h*(i%2==0?4.28:3.24);
                    Point apex=polar(a,r*.62,top);
                    m.quad(polar(a-.14,r*.62,.1),polar(a+.14,r*.62,.1),apex,apex,rgba(accent,.1*alpha),rgba(color,.9*alpha));
                    shard(m,apex,.38,0,color,alpha);
                    streak(m,apex,polar(a,r*.62,.1),.08,accent,alpha);
                }
            }
            case RUPTURE -> {
                for(int i=0;i<11;i++) {
                    double a=i*TAU/11;
                    Point last=polar(a,.34,.12);
                    for(int j=1;j<=7;j++) {
                        Point next=polar(a+.14*sin(i*7+j*4),r*j/6.,.14);
                        m.quad(last,next,next.add(.12,0,.08),last.add(.12,0,.08),rgba(accent,alpha),rgba(color,alpha*.43));
                        last=next;
                    }
                    double high=(2.4+2.1*abs(sin(i*3.9)))*h;
                    Point tip=polar(a,r*1.13,high);
                    m.quad(polar(a-.12,r*.65,.09),polar(a+.12,r*.65,.09),tip,tip,rgba(color,alpha*.86),rgba(accent,0));
                    streak(m,polar(a,r*.71,.12),tip,.27,accent,alpha);
                }
            }
            default -> { }
        }
    }
}
