import com.sincrown.client.vfx.VfxTimeline;
import com.sincrown.client.vfx.VfxTimeline.Point;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Supersampled, additive software projection of the same triangles as the client. */
class UltimatePreview {
    static final String[] IDS={"omniscient_mimicry","cataclysm_incarnate","golden_sovereignty","crimson_theater","eternal_slumber","eclipse_maw","eclipse_throne","blood_cleave","shatter"};
    static final int[] COLORS={0x2ad69f,0xff423d,0xffca42,0xef528a,0x6ec6ff,0xe88530,0xa071e4,0xff423d,0xffca42};
    static final int W=720,H=456;
    record Vertex(double x,double y) {}
    static double cx,cy,scale;
    static Vertex project(Point p) {
        if(!Double.isFinite(p.x()+p.y()+p.z())) throw new AssertionError("Non-finite vertex");
        return new Vertex(cx+scale*(.94*p.x()+.34*p.z()),cy+scale*(.126*p.x()-.35*p.z()-.928*p.y()));
    }
    static int channel(int dst,int c,int d,int shift,double k,double alpha) {
        return Math.min(255,((dst>>shift)&255)+(int)(alpha*((1-k)*((c>>shift)&255)+k*((d>>shift)&255))))<<shift;
    }
    static void tri(BufferedImage img,Vertex a,Vertex b,Vertex c,int base,int tip) {
        double bx=b.x-a.x, by=b.y-a.y, cx=c.x-a.x, cy=c.y-a.y, det=bx*cy-by*cx;
        if(Math.abs(det)<.00001) return;
        int x0=Math.max(0,(int)Math.min(a.x,Math.min(b.x,c.x))),x1=Math.min(W,(int)Math.max(a.x,Math.max(b.x,c.x))+1);
        int y0=Math.max(0,(int)Math.min(a.y,Math.min(b.y,c.y))),y1=Math.min(H,(int)Math.max(a.y,Math.max(b.y,c.y))+1);
        for(int y=y0;y<y1;y++) for(int x=x0;x<x1;x++) {
            double u=((x+.5-a.x)*cy-(y+.5-a.y)*cx)/det, v=((y+.5-a.y)*bx-(x+.5-a.x)*by)/det;
            if(u<0 || v<0 || u+v>1) continue;
            double alpha=((base>>>24)*(1-v)+(tip>>>24)*v)/255.;
            int dst=img.getRGB(x,y);
            img.setRGB(x,y,channel(dst,base,tip,16,v,alpha)|channel(dst,base,tip,8,v,alpha)|channel(dst,base,tip,0,v,alpha));
        }
    }
    static void tile(Graphics2D out,int i,double t,int x,int y) {
        var img=new BufferedImage(W,H,BufferedImage.TYPE_INT_RGB);
        var g=img.createGraphics();
        g.setPaint(new GradientPaint(0,0,new Color(0x060914),0,H,new Color(0x15212b)));
        g.fillRect(0,0,W,H);g.dispose();
        var cue=VfxTimeline.cue(IDS[i]);
        scale=i==8?94:i==7?68:49;
        cx=i==7?293:360;cy=i==8?230:313;
        if(i<7 && cue.emblem()==VfxTimeline.Emblem.NONE) throw new AssertionError(IDS[i]);
        VfxTimeline.draw((a,b,c,d,inner,outer)->{
            var p=project(a);var q=project(b);var r=project(c);var s=project(d);
            tri(img,p,q,r,inner,outer);tri(img,r,s,p,outer,inner);
        },cue,cue.ticks()*t,COLORS[i],3,0,.92);
        out.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        out.drawImage(img,x,y,W/2,H/2,null);
        out.setColor(new Color(COLORS[i]));out.drawString(IDS[i],x+12,y+20);
    }
    public static void main(String[] args) throws Exception {
        var image=new BufferedImage(1080,684,BufferedImage.TYPE_INT_RGB);
        for(int f=0;f<50;f++) {
            Graphics2D g=image.createGraphics();
            g.setFont(new Font("Monospaced",Font.BOLD,13));
            double t=f/50.;
            for(int i=0;i<7;i++) tile(g,i,t,(i%3)*360,(i/3)*228);
            tile(g,7,(f%15)/15.,360,456);tile(g,8,(f%13)/13.,720,456);
            g.dispose();
            ImageIO.write(image,"png",new File(args[0],String.format("%02d.png",f)));
        }
    }
}
