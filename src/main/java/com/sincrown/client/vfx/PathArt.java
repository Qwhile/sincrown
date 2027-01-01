package com.sincrown.client.vfx;

import static com.sincrown.client.vfx.VfxTimeline.*;
import static java.lang.Math.*;

/** Short signatures for the three non-ultimate casts of each path. Coordinates are local to the cast. */
final class PathArt {
    private PathArt() {}

    // Two crossed folds keep a thread visible from above and from the player's eye.
    private static void thread(Mesh m,Point a,Point b,double w,int c,double f) {
        int edge=rgba(ice(c),f), tail=rgba(c,.07*f);
        m.quad(a,b,b.add(w,0,0),a.add(w,0,0),edge,tail);
        m.quad(a,b,b.add(0,-w,0),a.add(0,-w,0),edge,tail);
    }
    private static void facet(Mesh m,Point a,Point b,Point tip,int c,double f) {
        Point mid=new Point((a.x()+b.x())*.5,(a.y()+b.y())*.5,(a.z()+b.z())*.5+.09);
        m.quad(a,mid,tip,tip,rgba(c,f*.23),rgba(ice(c),f));
        m.quad(mid,b,tip,tip,rgba(c,f*.73),rgba(c,f*.16));
    }
    private static void loop(Mesh m,Point center,double r,double tilt,int c,double f,int n) {
        double width=min(.13,r*.14);
        Point last=center.add(r,0,0), inside=center.add(r-width,0,0);
        for(int i=1;i<=n;i++) {
            double a=TAU*i/n;
            Point p=center.add(r*cos(a),r*sin(a)*cos(tilt),r*sin(a)*sin(tilt));
            Point next=center.add((r-width)*cos(a),(r-width)*sin(a)*cos(tilt),(r-width)*sin(a)*sin(tilt));
            m.quad(last,p,next,inside,rgba(ice(c),f),rgba(c,.05*f));
            last=p; inside=next;
        }
    }
    static void draw(Mesh m,String id,double t,double e,int c,int q,double f) {
        int n=12+q*6;
        double lift=sin(PI*t), radius=.81+3.69*e;
        switch(id) {
            case "chain_shatter" -> {
                for(int i=0;i<8;i++) {
                    double a=i*TAU/8;
                    Point last=polar(a,.42,.15);
                    for(int j=1;j<=5;j++) {
                        Point p=polar(a+.115*sin(4*j+i),radius*j/5,.13+.24*lift);
                        thread(m,last,p,.09,c,f);last=p;
                    }
                    facet(m,polar(a-.12,radius*.77,.18),polar(a+.12,radius*.77,.18),
                            polar(a,radius,1.65*lift+.18),c,f);
                }
            }
            case "envy_phantom" -> {
                for(int side=-1;side<=1;side+=2) {
                    Point p=new Point(side*(.55+1.44*e),1.28,-.45);
                    for(int j=0;j<6;j++) {
                        double a=TAU*j/6+t*side, b=a+TAU/6;
                        Point l=p.add(.68*sin(a),1.28*cos(a),0), r=p.add(.68*sin(b),1.28*cos(b),0);
                        thread(m,l,r,.082,c,f);
                        m.quad(l,r,p,p,rgba(c,.42*f),rgba(0x5a2c82,.08*f));
                    }
                    shard(m,p,.65,t*side,c,f);
                }
            }
            case "pilfer_boon", "plunder_hand", "hoard_vortex" -> {
                boolean mirror=id.equals("pilfer_boon"), storm=id.equals("hoard_vortex");
                int count=storm?6+q:4;
                for(int i=0;i<count;i++) {
                    double a=TAU*i/count+t*5;
                    Point p=polar(a,(storm?5.2:2.55)*(1-t)+.21,.45+1.5*t+.26*sin(3*a));
                    if(mirror) {
                        shard(m,p,.5,a*.7,c,f);
                        thread(m,p,new Point(0,1.1,0),.08,0xb8fff0,f*.67);
                    } else {
                        loop(m,p,storm?.26:.34,a,c,f,10);
                        shard(m,p,.19,a,c,f);
                        if(!storm) facet(m,p.add(-.25,0,0),p.add(.25,0,0),p.add(0,.8,-.46),c,f);
                    }
                }
            }
            case "midas_touch" -> {
                for(int i=0;i<6;i++) {
                    double a=TAU*i/6+t;
                    Point p=polar(a,1.65*e,.66+lift*.52);
                    loop(m,p,.44,a*.3,c,f,6);
                    shard(m,p,.31,0,c,f);
                    thread(m,p,polar(a+TAU/6,1.65*e,p.y()),.052,c,f);
                }
            }
            case "blood_cleave", "imperial_verdict" -> {
                boolean holy=id.equals("imperial_verdict");
                int count=holy?3:7;
                for(int i=0;i<count;i++) {
                    double a=(i-(count-1)*.5)*(holy?.52:.31);
                    Point p=polar(a,1+3*e,1.1);
                    if(holy) {
                        double y=3.6*(1-e)+.85;
                        Point h=p.add(0,y,0);
                        facet(m,h.add(-.21,0,0),h.add(.21,0,0),h.add(0,-1.82,0),0xffd478,f);
                        thread(m,h.add(-.52,0,0),h.add(.52,0,0),.15,c,f);
                        shard(m,h.add(0,.3,0),.34,0,c,f);
                    } else {
                        Point base=p.add(0,-.88,0);
                        facet(m,base.add(-.19,0,0),base.add(.19,0,0),p.add(.43,.76*lift,.4),0xff6929,f);
                    }
                }
            }
            case "titan_stomp", "crimson_roar", "heavy_slump" -> {
                if(id.equals("crimson_roar")) {
                    for(int i=0;i<3;i++) {
                        double z=.65+e*(1.4+i), r=(.6+i*.55)*e;
                        loop(m,new Point(0,1.4,z),r,.14,c,f,n);
                        for(int j=0;j<8;j++) {
                            double a=TAU*j/8+i*.37;
                            Point edge=new Point(r*cos(a),1.4+r*sin(a),z+.14*r*sin(a));
                            facet(m,edge.add(-.085*sin(a),.085*cos(a),0),edge.add(.085*sin(a),-.085*cos(a),0),
                                    edge.add(.34*cos(a),.34*sin(a),-.54),0xff713b,f);
                        }
                    }
                } else if(id.equals("heavy_slump")) {
                    double h=.2+3.2*(1-e);
                    arc(m,n,c,f,0,TAU,radius*.8,.38,h,0);
                    for(int i=0;i<12;i++) {
                        double a=TAU*i/12;
                        thread(m,polar(a,radius*.8,h),polar(a,radius*.8,h+.8),.085,c,f);
                        shard(m,polar(a,radius*.8,h),.23,0,c,f);
                    }
                } else for(int i=0;i<14;i++) {
                    double a=i*TAU/14;
                    facet(m,polar(a-.17,radius*.83,.13),polar(a+.17,radius*.83,.13),polar(a,radius*1.1,.22+lift*(1.1+i%2)),c,f);
                }
            }
            case "devour_bite" -> {
                double gap=1.14*pow(1-min(1,t*1.85),2)+.12;
                for(int side=-1;side<=1;side+=2) for(int i=-5;i<=5;i++) {
                    double x=i*.38,z=1.1+2.7*e-x*x*.32;
                    Point p=new Point(x,1.3+side*(gap+.84-.12*x*x),z);
                    facet(m,p.add(-.2,0,0),p.add(.2,0,0),p.add(0,-side*(.72-.08*x*x+.16*cos(i*3)),.31),c,f);
                    thread(m,p.add(-.21,0,.12*x),p.add(.21,0,-.12*x),.12,c,f);
                }
            }
            case "acid_belch", "thorn_kiss" -> {
                boolean acid=id.equals("acid_belch");
                int strands=acid?3+q:2;
                for(int i=0;i<strands;i++) {
                    double a=TAU*i/strands;
                    Point last=new Point(0,1.12,.57);
                    for(int j=1;j<=n;j++) {
                        double k=(double)j/n, z=.57+4.32*e*k, phase=a+9*k-t*5;
                        Point p=acid?new Point(1.47*k*sin(a),1.08+.54*sin(PI*k)+.68*k*cos(a)-.31*k*k,z)
                                :new Point(.62*sin(phase)*sin(PI*k),1.23+.52*cos(phase)*sin(PI*k),z);
                        thread(m,last,p,acid?.19:.13,acid?0xcad837:c,f);
                        if(j%(n/3)==0) {
                            if(acid) shard(m,p,.15+.11*sin(i),phase,0xeaff83,f);
                            else facet(m,last,p,p.add(.34*sin(phase),.34*cos(phase),-.28),c,f);
                        }
                        last=p;
                    }
                }
                if(!acid) for(int i=0;i<6;i++) {
                    double a=TAU*i/6+t;
                    Point p=new Point(.24*sin(a),1.23+.24*cos(a),.57+4.32*e);
                    shard(m,p,.41,a,c,f);
                }
            }
            case "silk_step", "sloth_blink", "disdainful_step", "fissure_leap" -> {
                for(int side=-1;side<=1;side+=2) {
                    if(id.equals("sloth_blink")) {
                        Point p=new Point(0,1.18,side*(.22+1.18*e));
                        loop(m,p,1.17,t*.35,c,f,n);
                        for(int i=0;i<6;i++) {
                            double a=TAU*i/6+t*side*2;
                            shard(m,p.add(1.17*cos(a),1.17*sin(a),0),.22,a,c,f);
                        }
                    } else if(id.equals("silk_step")) {
                        Point last=new Point(side*(.68+.48*cos(t*4)),.86+.66*sin(t*4),-2);
                        for(int i=1;i<=n;i++) {
                            double k=(double)i/n,a=TAU*k+t*4;
                            Point p=new Point(side*(.68+.48*cos(a)),.86+.66*sin(a),4*k-2);
                            thread(m,last,p,.17,c,f);
                            if(i%5==0) shard(m,p,.26,a,0xff94b7,f);
                            last=p;
                        }
                    } else for(int i=0;i<7;i++) {
                        double k=i/6.;
                        if(id.equals("disdainful_step")) {
                            Point root=new Point(side*.36,.44+.45*k,-.24);
                            facet(m,root,root.add(side*.62,.17,0),new Point(side*(1+1.54*k)*e,.36+2.14*k,-1.48+k),i%2==0?c:0xffda82,f);
                        } else {
                            Point p=new Point(side*(.58+.57*k),.12,2*k-1.3);
                            facet(m,p,p.add(side*.46,0,.22),p.add(side*.81,lift*(2.6-1.8*k),-.82),i%2==0?c:0xff9124,f);
                        }
                    }
                }
            }
            case "stasis_veil", "thorn_vow", "edict_of_hubris" -> {
                if(id.equals("stasis_veil")) {
                    for(int i=-1;i<=1;i++) loop(m,new Point(0,1.32,0),1.53*(.61+.39*e),i*.93+t,c,f,n);
                } else if(id.equals("thorn_vow")) {
                    for(int i=0;i<7;i++) {
                        double a=TAU*i/7+t;
                        Point p=polar(a,1.6,.15);
                        for(int j=1;j<=9;j++) {
                            Point next=polar(a+j*.13,1.28+.36*cos(j*.65),.15+j*.28*e);
                            thread(m,p,next,.088,c,f);
                            if(j%2==0) facet(m,p,next,polar(a+j*.13,2,next.y()+.21),c,f);
                            p=next;
                        }
                        shard(m,p,.33,a,0xff85ad,f);
                    }
                } else {
                    double h=1.18+1.55*e;
                    arc(m,n,0xffdd77,f,0,TAU,1.44,.19,h,0);
                    for(int i=0;i<9;i++) {
                        double a=TAU*i/9-t;
                        facet(m,polar(a-.31,1.42,h),polar(a+.31,1.42,h),polar(a,1.69,h+.89+.34*cos(a*3)),c,f);
                        shard(m,polar(a,1.54,h),.24,0,0xffd974,f);
                    }
                }
            }
            default -> { }
        }
    }
}
