import java.nio.file.*;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import com.sincrown.client.vfx.VfxTimeline;
import com.sincrown.client.vfx.VfxTimeline.Point;
import com.sincrown.client.vfx.AuraTimeline;
import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32C.*;

class CheckVfx {
    public static void main(String[] args) throws Exception {
        if(!glfwInit()) throw new IllegalStateException("No GLFW");
        glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR,3);
        glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR,2);
        glfwWindowHint(GLFW_OPENGL_PROFILE,GLFW_OPENGL_CORE_PROFILE);
        long win=glfwCreateWindow(32,32,"VFX",0,0);
        if(win==0) throw new IllegalStateException("No GL 3.2");
        glfwMakeContextCurrent(win);
        org.lwjgl.opengl.GL.createCapabilities();
        int light=0, aura=0;
        for(String name:new String[]{"crown_light","crown_lens","crown_aura"}) {
            int program=glCreateProgram();
            for(String suffix:new String[]{"vsh","fsh"}) {
                int shader=glCreateShader(suffix.equals("vsh")?GL_VERTEX_SHADER:GL_FRAGMENT_SHADER);
                glShaderSource(shader,Files.readString(Path.of("src/main/resources/assets/sincrown/shaders/core/"+(name.equals("crown_aura") && suffix.equals("vsh")?"crown_lens":name)+"."+suffix)));
                glCompileShader(shader);
                if(glGetShaderi(shader,GL_COMPILE_STATUS)==0) throw new AssertionError(glGetShaderInfoLog(shader));
                glAttachShader(program,shader);
                glDeleteShader(shader);
            }
            glBindAttribLocation(program,0,"Position");
            glBindAttribLocation(program,1,"Color");
            glBindAttribLocation(program,2,"UV0");
            glLinkProgram(program);
            if(glGetProgrami(program,GL_LINK_STATUS)==0) throw new AssertionError(glGetProgramInfoLog(program));
            for(String u:new String[]{"ModelViewMat","ProjMat","Clock"}) if(glGetUniformLocation(program,u)<0) throw new AssertionError(u);
            System.out.println("PASS "+name+" on "+glGetString(GL_RENDERER));
            if(name.equals("crown_light")) light=program;
            else if(name.equals("crown_aura")) aura=program;
            else glDeleteProgram(program);
        }
        preview(light,aura);
        glDeleteProgram(light); glDeleteProgram(aura);
        glfwDestroyWindow(win);
        glfwTerminate();
    }
    static final java.nio.FloatBuffer vertices=org.lwjgl.BufferUtils.createFloatBuffer(240000);
    static void point(Point p,int c,float u,float v,double dx,double dy) {
        vertices.put((float)(.94*p.x()+.34*p.z()+dx)).put((float)(.93*p.y()-.126*p.x()+.35*p.z()+dy-1.5)).put(-10);
        vertices.put(((c>>16)&255)/255f).put(((c>>8)&255)/255f).put((c&255)/255f).put((c>>>24)/255f).put(u).put(v);
    }
    static float zoom;
    static void submit(int program,float t) {
        glUseProgram(program);
        glUniform1f(glGetUniformLocation(program,"Clock"),2*t);
        glUniformMatrix4fv(glGetUniformLocation(program,"ModelViewMat"),false,new float[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1});
        glUniformMatrix4fv(glGetUniformLocation(program,"ProjMat"),false,new float[]{.14f*zoom,0,0,0,0,.2074f*zoom,0,0,0,0,.01f,0,0,0,0,1});
        vertices.flip();
        glBufferData(GL_ARRAY_BUFFER,vertices,GL_STREAM_DRAW);
        glDrawArrays(GL_TRIANGLES,0,vertices.remaining()/9);
        vertices.clear();
    }
    static void preview(int light,int aura) throws Exception {
        // The desktop can clamp even a hidden window to its work area.
        int fb=glGenFramebuffers(), colorBuffer=glGenRenderbuffers();
        glBindFramebuffer(GL_FRAMEBUFFER,fb);
        glBindRenderbuffer(GL_RENDERBUFFER,colorBuffer);
        glRenderbufferStorage(GL_RENDERBUFFER,GL_RGBA8,1200,1512);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_RENDERBUFFER,colorBuffer);
        if(glCheckFramebufferStatus(GL_FRAMEBUFFER)!=GL_FRAMEBUFFER_COMPLETE) throw new AssertionError("Preview target");
        glBindVertexArray(glGenVertexArrays());
        glBindBuffer(GL_ARRAY_BUFFER,glGenBuffers());
        for(int i=0;i<3;i++) glEnableVertexAttribArray(i);
        glVertexAttribPointer(0,3,GL_FLOAT,false,36,0L);
        glVertexAttribPointer(1,4,GL_FLOAT,false,36,12L);
        glVertexAttribPointer(2,2,GL_FLOAT,false,36,28L);
        glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE);
        glClearColor(.026f,.038f,.067f,1);glClear(GL_COLOR_BUFFER_BIT);
        String[] ids={"omniscient_mimicry","cataclysm_incarnate","golden_sovereignty","crimson_theater","eternal_slumber","eclipse_maw","eclipse_throne","omniscient_mimicry","cataclysm_incarnate"};
        int[] colors={0x2ad69f,0xff423d,0xffca42,0xef528a,0x6ec6ff,0xe88530,0xa071e4,0x2ad69f,0xff423d};
        sheet(light,aura,ids,colors,false);
        sheet(light,aura,new String[]{"chain_shatter", "envy_phantom", "pilfer_boon", "blood_cleave", "fissure_leap", "crimson_roar", "plunder_hand", "midas_touch", "hoard_vortex", "thorn_kiss", "silk_step", "thorn_vow", "heavy_slump", "sloth_blink", "stasis_veil", "devour_bite", "titan_stomp", "acid_belch", "imperial_verdict", "disdainful_step", "edict_of_hubris"},colors,true);
        glDeleteRenderbuffers(colorBuffer); glDeleteFramebuffers(fb);
    }
    static void sheet(int light,int aura,String[] ids,int[] colors,boolean skills) throws Exception {
        glClear(GL_COLOR_BUFFER_BIT);
        int rows=ids.length/3, cell=skills?216:270, height=rows*cell;
        for(int i=0;i<ids.length;i++) {
            glViewport(i%3*400,(rows-1-i/3)*cell,400,cell);
            float t=skills?.38f:i==7?.23f:i==8?.54f:.385f;
            var cue=VfxTimeline.cue(ids[i]);
            int tint=colors[skills?i/3:i];
            zoom=skills?Math.min(1.85f,5.1f/(float)cue.radius()):1;
            if(cue.shape()==VfxTimeline.Shape.PROJECTION) zoom=1.57f;
            if(cue.shape()==VfxTimeline.Shape.STEP) zoom=1.54f;
            VfxTimeline.draw((a,b,c,d,inner,outer)->{
                point(a,inner,0,0,0,0);point(b,inner,0,0,0,0);point(c,outer,0,0,0,0);
                point(c,outer,0,0,0,0);point(d,outer,0,0,0,0);point(a,inner,0,0,0,0);
            },cue,t*cue.ticks(),tint,4,0,.92);
            submit(light,t);
            AuraTimeline.draw((p,w,h,rgb,alpha)->{
                int color=((int)(255*alpha)<<24)|rgb;
                point(p,color,0,0,-w,-h);point(p,color,1,0,w,-h);point(p,color,1,1,w,h);
                point(p,color,1,1,w,h);point(p,color,0,1,-w,h);point(p,color,0,0,-w,-h);
            },cue,t*cue.ticks(),tint,4,0,1.0);
            submit(aura,t);
        }
        ByteBuffer pixels=org.lwjgl.BufferUtils.createByteBuffer(1200*height*4);
        glReadPixels(0,0,1200,height,GL_RGBA,GL_UNSIGNED_BYTE,pixels);
        if(glGetError()!=GL_NO_ERROR) throw new AssertionError("OpenGL preview failed");
        BufferedImage image=new BufferedImage(1200,height,BufferedImage.TYPE_INT_RGB);
        for(int y=0;y<height;y++) for(int x=0;x<1200;x++) {
            int k=(y*1200+x)*4;
            image.setRGB(x,height-1-y,((pixels.get(k)&255)<<16)|((pixels.get(k+1)&255)<<8)|(pixels.get(k+2)&255));
        }
        if(skills) {
            var g=image.createGraphics();
            g.setFont(new java.awt.Font("Monospaced",java.awt.Font.BOLD,14));
            for(int i=0;i<ids.length;i++) {
                g.setColor(new java.awt.Color(colors[i/3]));
                g.drawString(ids[i],i%3*400+12,i/3*cell+20);
            }
            g.dispose();
        }
        Files.createDirectories(Path.of("tools/previews"));
        ImageIO.write(image,"png",Path.of(skills?"tools/previews/path_skills.png":"tools/previews/vfx_gpu.png").toFile());
    }
}
