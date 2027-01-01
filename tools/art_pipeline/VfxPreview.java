import com.sincrown.client.vfx.VfxTimeline;
import com.sincrown.client.vfx.VfxTimeline.Point;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Headless projection of the shipping mesh. Java2D alpha blending approximates the game pass. */
public class VfxPreview {
    static Point2D project(Point p) {
        if (!Double.isFinite(p.x()+p.y()+p.z())) throw new AssertionError("Non-finite vertex");
        return new Point2D.Double(31*(.84*p.x()+.54*p.z()),31*(.22*p.x()-.34*p.z()-.91*p.y()));
    }
    static void face(Graphics2D g, Point a, Point b, Point c, Point d, int inner, int outer) {
        if (a.equals(b) && !c.equals(d)) {
            face(g,c,d,a,b,outer,inner);
            return;
        }
        var path=new Path2D.Double();
        var start=project(a);
        path.moveTo(start.getX(),start.getY());
        for (var point:new Point[]{b,c,d}) {
            var v=project(point);
            path.lineTo(v.getX(),v.getY());
        }
        path.closePath();
        var end=project(b);
        double dx=end.getX()-start.getX(), dy=end.getY()-start.getY();
        var far=project(d);
        double k=((far.getY()-start.getY())*dx-(far.getX()-start.getX())*dy)/Math.max(.00001,dx*dx+dy*dy);
        var stop=new Point2D.Double(start.getX()-dy*k,start.getY()+dx*k);
        g.setPaint(new GradientPaint(start,new Color(inner,true),stop,new Color(outer,true)));
        g.fill(path);
    }
    public static void main(String[] args) throws Exception {
        String[] ids={"chain_shatter","blood_cleave","trinity","hoard_vortex","beam","silk_step","shatter","envy_phantom","steal"};
        int[] colors={0x2ad69f,0xff423d,0xb166ff,0xffca42,0x2ad69f,0xff579a,0xffca42,0x2ad69f,0x2ad69f};
        var image=new BufferedImage(1020,9*156,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setFont(new Font(Font.MONOSPACED,Font.PLAIN,13));
        for(int row=0;row<ids.length;row++) {
            var cue=VfxTimeline.cue(ids[row]);
            for(int col=0;col<3;col++) {
                Graphics2D tile=(Graphics2D)g.create(col*340,row*156,339,155);
                tile.setColor(new Color(0x101921)); tile.fillRect(0,0,339,155);
                tile.setColor(new Color(0x98abb7));
                double t=new double[]{.12,.42,.78}[col];
                tile.drawString(ids[row]+"  "+Math.round(t*100)+"%",12,18);
                tile.translate(switch(cue.shape()){case BEAM,RETURN -> 84; case CUT -> 132; default -> 170;},
                        switch(cue.shape()){case BEAM,RETURN -> 136; case CUT -> 144; default -> 92;});
                switch(cue.shape()) {
                    case CROWN, VORTEX -> { tile.translate(0,7); tile.scale(.72,.72); }
                    case SEAL -> { tile.translate(0,21); tile.scale(1.04,1.04); }
                    case WAVE -> { tile.translate(0,9); tile.scale(.83,.83); }
                    case IMPACT -> tile.scale(1.65,1.65);
                    default -> { }
                }
                VfxTimeline.draw((a,b,c,d,i,o)->face(tile,a,b,c,d,i,o),cue,cue.ticks()*t,colors[row],3,9,.95);
                tile.dispose();
            }
        }
        g.dispose();
        ImageIO.write(image,"png",new File("tools/previews/vfx.png"));
    }
}
