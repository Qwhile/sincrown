package com.sincrown.client.vfx;

import static java.lang.Math.*;

/** Local coordinates: +Z forward. All time values are game ticks, including sub-tick interpolation. */
public final class VfxTimeline {
    public enum Shape { BEAM, RETURN, CUT, VORTEX, WAVE, CROWN, STEP, IMPACT, SEAL, PROJECTION }
    public enum Emblem { NONE, MIRROR, MAW, SUN, ROSE, ORBIT, RUPTURE, WINGS }
    public record Cue(Shape shape, int ticks, double radius, Emblem emblem, String action) {
        Cue(Shape shape, int ticks, double radius) { this(shape,ticks,radius,Emblem.NONE,""); }
        Cue(Emblem emblem) { this(Shape.CROWN,40,5,emblem,""); }
    }
    public record Point(double x, double y, double z) {
        Point add(double dx, double dy, double dz) { return new Point(x+dx, y+dy, z+dz); }
    }
    @FunctionalInterface public interface Mesh {
        void quad(Point a, Point b, Point c, Point d, int inner, int outer);
    }
    private VfxTimeline() {}

    public static Cue cue(String id) {
        Cue base = switch (id) {
            case "beam" -> new Cue(Shape.BEAM, 13, .24);
            case "steal" -> new Cue(Shape.RETURN, 16, .18);
            case "blood_cleave", "imperial_verdict" -> new Cue(Shape.CUT, 12, 4);
            case "devour_bite", "thorn_kiss", "acid_belch" -> new Cue(Shape.PROJECTION, 16, 5);
            case "hoard_vortex" -> new Cue(Shape.VORTEX, 23, 6);
            case "pilfer_boon", "plunder_hand" -> new Cue(Shape.VORTEX, 15, 2.6);
            case "heavy_slump", "landing", "titan_stomp", "crimson_roar", "inferno", "chain_shatter" -> new Cue(Shape.WAVE, 16, 4.5);
            case "omniscient_mimicry" -> new Cue(Emblem.MIRROR);
            case "golden_sovereignty" -> new Cue(Emblem.SUN);
            case "crimson_theater" -> new Cue(Emblem.ROSE);
            case "eternal_slumber" -> new Cue(Emblem.ORBIT);
            case "eclipse_throne" -> new Cue(Emblem.WINGS);
            case "cataclysm_incarnate" -> new Cue(Emblem.RUPTURE);
            case "eclipse_maw" -> new Cue(Emblem.MAW);
            case "trinity" -> new Cue(Shape.CROWN, 29, 4.5);
            case "pair", "dual", "overload" -> new Cue(Shape.CROWN, 19, 2.5);
            case "rush", "silk_step", "sloth_blink", "disdainful_step", "fissure_leap" -> new Cue(Shape.STEP, 12, 2);
            case "shatter", "strip", "shell", "slash", "heal" -> new Cue(Shape.IMPACT, 10, .85);
            default -> new Cue(Shape.SEAL, 17, 1.9);
        };
        return new Cue(base.shape,base.ticks,base.radius,base.emblem,id);
    }

    static Point polar(double angle, double radius, double y) {
        return new Point(sin(angle)*radius, y, cos(angle)*radius);
    }
    static int rgba(int rgb, double alpha) {
        return ((int)(255*clamp(alpha,0,1)) << 24) | (rgb & 0xffffff);
    }
    static int ice(int color) { return 0xbfbfbf + ((color & 0xfcfcfc) >>> 2); }

    /** Tapered arc with a pale cutting edge and a wide transparent wake. */
    static void arc(Mesh mesh, int n, int color, double alpha, double from, double span,
                            double radius, double width, double height, double slope) {
        ribbon(mesh,n,color,alpha,from,span,radius,width,height,slope,0,.18);
    }

    static void ribbon(Mesh mesh, int n, int color, double alpha, double from, double span,
                               double radius, double width, double height, double slope, double spiral, double lift) {
        boolean closed = span == TAU;
        Point edge = null, lip = null, tail = null;
        for (int i=0; i<=n; i++) {
            double u = (double)i/n, a = from + span*u;
            double w = width * (closed ? 1 : sin(PI*u));
            double y = height + slope*(u-.5);
            double rr = radius*(1-spiral*u);
            Point e = polar(a,rr,y), l = polar(a,rr-w*.16,y+w*lift*.22), b = polar(a,rr-w,y+w*lift);
            if (i>0) {
                mesh.quad(edge,e,l,lip,rgba(ice(color),alpha),rgba(color,alpha*.84));
                mesh.quad(lip,l,b,tail,rgba(color,alpha*.82),rgba(color,0));
            }
            edge=e; lip=l; tail=b;
        }
    }

    static void shard(Mesh mesh, Point p, double size, double tilt, int color, double alpha) {
        double x = size*sin(tilt), y = size*cos(tilt);
        Point top=p.add(x,y,0), foot=p.add(-x,-y,0), mid=p.add(0,0,size*.32);
        mesh.quad(top,p.add(-y*.36,x*.36,0),foot,mid,rgba(ice(color),alpha),rgba(color,alpha*.7));
        mesh.quad(mid,foot,p.add(y*.36,-x*.36,0),top,rgba(color,alpha*.85),rgba(color,alpha*.18));
    }

    public static void draw(Mesh mesh, Cue cue, double age, int color, int quality, double length, double opacity) {
        if (age<0 || age>=cue.ticks || quality<=0 || opacity<=0) return;
        double t=age/cue.ticks, ease=1-(1-t)*(1-t)*(1-t);
        double fade=opacity*min(1,(1-t)*2.1), r=cue.radius;
        int n=12+quality*12;
        if (cue.emblem!=Emblem.NONE) {
            Apotheosis.draw(mesh,cue.emblem,t,color,quality,opacity,r);
            return;
        }
        PathArt.draw(mesh,cue.action,t,ease,color,quality,fade);
        switch (cue.shape) {
            case PROJECTION -> { return; }
            case BEAM, RETURN -> beam(mesh,n,color,fade,t,length,cue.shape==Shape.RETURN,quality);
            case CUT -> {
                double sweep=min(1,.23+t*3);
                ribbon(mesh,n,color,fade,-1.25+t*.4,2.5*sweep,1+r*.75*ease,1.26*(1-t),1.22-.45*t,.87,0,-.58);
                if (quality>1) {
                    double tip=-1.25+t*.4+2.5*sweep;
                    Apotheosis.glow(mesh,polar(tip,1+r*.75*ease,1.65-.45*t),.61*(1-t),color,fade);
                    for(int j=0;j<quality;j++) {
                        double a=tip-.18*j;
                        ribbon(mesh,n/2,color,fade*.62,a-1.65,1.65,1+r*.75*ease+.1*j,.22,
                                1.07-.45*t+.17*j,.73,.08,-.6);
                    }
                }
                if (quality>1) arc(mesh,n/2,ice(color),fade*.54,-1.14+t*.35,2.1*sweep,.86+r*.68*ease,.24,1.26-.45*t,.85);
            }
            case STEP -> {
                for (int side : new int[]{-1,1}) for (int j=0;j<quality;j++) {
                    double x=side*(.32+.18*j), y=.28+.24*j;
                    Point tip=new Point(x,y,r*ease), end=new Point(x*1.85,y+.22,-1.5+ease);
                    mesh.quad(tip,tip.add(0,.16,0),end.add(0,.03,0),end,rgba(j==0?ice(color):color,fade),rgba(color,0));
                }
            }
            case VORTEX -> {
                for (int i=0;i<3;i++) ribbon(mesh,n/2,color,fade,TAU*i/3+t*5,3.48,r*(1-t)+.12,
                        .64*(1-t),.33+1.35*t,.52,.57,.18);
            }
            case IMPACT -> {
                arc(mesh,n,color,fade,0,TAU,.12+r*ease,.28,0,.0);
                if(quality>1) {
                    Apotheosis.glow(mesh,new Point(0,0,0),1.33*(1-t),color,fade);
                    for(int i=0;i<quality*4;i++) {
                        double a=i*2.4, z=cos(i*3.67)*.83, dist=ease*(.74+.16*(i%6));
                        Point head=new Point(sin(a)*dist,cos(a)*dist,z*dist);
                        Point base=new Point(sin(a)*dist*t,cos(a)*dist*t,z*dist*t);
                        mesh.quad(head,head.add(.05,.04,.03),base,base,rgba(ice(color),fade),rgba(color,0));
                    }
                }
                for (int i=0;i<6;i++) shard(mesh,new Point(0,0,0),(.9-.08*i)*(1-t),PI*i/6,color,fade);
            }
            case WAVE, CROWN, SEAL -> {
                double radius=r*(.18+.82*ease);
                arc(mesh,n,color,fade,0,TAU,radius,.14+.42*ease,.08,0);
                if (quality>1 && age>3) arc(mesh,n,ice(color),fade*.48,0,TAU,radius*(age-3)/age,.15,.12,0);
                if (cue.shape!=Shape.WAVE) seal(mesh,n,color,fade,t,radius,cue.shape==Shape.CROWN);
            }
        }
        if (quality==1 || cue.shape==Shape.BEAM || cue.shape==Shape.RETURN || cue.shape==Shape.STEP) return;
        for (int i=0;i<quality*4;i++) {
            double a=i*2.39996+t, travel=cue.shape==Shape.VORTEX ? 1-t : ease;
            if (cue.shape==Shape.CUT) a=sin(a)*1.1;
            double h=switch(cue.shape) { case IMPACT -> -.35; case CUT -> .65; default -> .12; };
            Point p=polar(a,r*travel*(.52+.4*abs(sin(i*43))),h+sin(PI*t)*(.52+.26*(i%5)));
            shard(mesh,p,(.075+.03*(i%4))*(1-t*t),a+t*3,color,fade);
        }
    }
    private static void seal(Mesh mesh, int n, int color, double fade, double t, double r, boolean crown) {
        arc(mesh,n,color,fade*.65,0,TAU,r*.69,.095,.14,0);
        for(int i=0;i<7;i++) {
            double a=TAU*i/7-t*1.4;
            arc(mesh,n/6,color,fade,a+.08,.73,r*.9,.19,.16,0);
            Point outer=polar(a,r*1.04,.16), inner=polar(a,r*.58,.16);
            mesh.quad(outer,polar(a-.097,r*.8,.16),inner,polar(a+.097,r*.8,.16),
                    rgba(ice(color),fade),rgba(color,fade*.15));
            if (crown) {
                double h=.35+sin(PI*t)*(i%2==0 ? 2.1 : 1.26);
                Point root=polar(a,r*.8,.17);
                mesh.quad(polar(a-.04,r*.8,.17),polar(a+.04,r*.8,.17),root.add(0,h,0),root.add(0,h,0),
                        rgba(color,fade*.78),rgba(color,0));
                shard(mesh,root.add(0,h,0),.32,.18*sin(a),i%2==0?ice(color):color,fade);
            }
        }
    }

    // Two crossed ribbons maintain thickness at grazing angles. The satellites carry direction.
    private static void beam(Mesh mesh, int n, int color, double fade, double t, double length, boolean back, int q) {
        if (length<.05) return;
        double head=back ? 1-t : t;
        for (int strand=0;strand<q+1;strand++) {
            Point prev=null, left=null, right=null;
            for (int i=0;i<=n;i++) {
                double u=(double)i/n, a=TAU*(1.5*u-head)+strand*PI;
                double envelope=sin(PI*u), orbit=strand<2 ? 0 : .2*envelope;
                double pulse=exp(-100*(u-head)*(u-head));
                double w=(strand<2 ? .095 : .032)*(1+.9*pulse)*(1-.6*t);
                Point p=new Point(orbit*cos(a),envelope*.23+orbit*sin(a),length*u);
                double dx=strand%2==0?w:0, dy=strand%2==0?0:w;
                Point l=p.add(-dx,-dy,0), b=p.add(dx,dy,0);
                if (i>0) {
                    int core=rgba(strand<2?ice(color):color,fade*(.78+.22*pulse));
                    mesh.quad(prev,p,l,left,core,rgba(color,0));
                    mesh.quad(prev,p,b,right,core,rgba(color,0));
                }
                prev=p; left=l; right=b;
            }
        }
        for(int i=0;i<q*3;i++) {
            double a=i*2.4+t*2;
            shard(mesh,new Point(.34*sin(a)*t,.34*cos(a)*t,back?0:length),.17*(1-t),a,color,fade);
        }
    }
}
