import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.lwjgl.glfw.GLFW.*;
import static org.lwjgl.opengl.GL32C.*;
import static org.lwjgl.opengl.ARBTimerQuery.GL_TIME_ELAPSED;
import static org.lwjgl.opengl.ARBTimerQuery.glGetQueryObjectui64;

/** Offline only. Mirror RiftSky's 48 x 24 mesh and run both shipping stages without launching Minecraft. */
class MawPreview {
    static final Path ASSETS = Path.of("src/main/resources/assets/sincrown");
    static final Path OUTPUT = Path.of("build/maw-preview");
    static final int WIDTH = 1920, HEIGHT = 1080;
    static final ByteBuffer PIXELS = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
    static int program, time;

    static void stage(int type, String suffix) throws IOException {
        int shader = glCreateShader(type);
        glShaderSource(shader, Files.readString(ASSETS.resolve("shaders/core/banquet_maw." + suffix)));
        glCompileShader(shader);
        if (glGetShaderi(shader, GL_COMPILE_STATUS) == GL_FALSE) throw new IllegalStateException(glGetShaderInfoLog(shader));
        glAttachShader(program, shader);
        glDeleteShader(shader);
    }

    static int uniform(String name) {
        int loc = glGetUniformLocation(program, name);
        if (loc < 0) throw new IllegalStateException("Inactive uniform " + name);
        return loc;
    }

    static void texture(int slot, String name, String file) throws IOException {
        var image = ImageIO.read(ASSETS.resolve("textures/environment/" + file + ".png").toFile());
        PIXELS.clear();
        for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
            int c = image.getRGB(x, y);
            PIXELS.put((byte)(c >> 16)).put((byte)(c >> 8)).put((byte)c).put((byte)(c >> 24));
        }
        glActiveTexture(GL_TEXTURE0 + slot);
        glBindTexture(GL_TEXTURE_2D, glGenTextures());
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, image.getWidth(), image.getHeight(), 0, GL_RGBA, GL_UNSIGNED_BYTE, PIXELS.flip());
        glUniform1i(uniform(name), slot);
    }

    static void point(FloatBuffer data, int x, int y) {
        double az = Math.PI * x / 24, polar = Math.PI * y / 24, r = 64 * Math.sin(polar);
        data.put((float)(r * Math.cos(az))).put((float)(64 * Math.cos(polar))).put((float)(r * Math.sin(az)));
        data.put(x / 48f).put(y / 24f);
    }

    static void setup() throws IOException {
        program = glCreateProgram();
        stage(GL_VERTEX_SHADER, "vsh");
        stage(GL_FRAGMENT_SHADER, "fsh");
        glBindAttribLocation(program, 0, "Position");
        glBindAttribLocation(program, 1, "UV0");
        glLinkProgram(program);
        if (glGetProgrami(program, GL_LINK_STATUS) == GL_FALSE) throw new IllegalStateException(glGetProgramInfoLog(program));
        glUseProgram(program);
        texture(0, "Sampler0", "banquet_sky");
        texture(1, "NoiseSampler", "banquet_maw_noise");
        time = uniform("MawTime");
        FloatBuffer data = BufferUtils.createFloatBuffer(48 * 24 * 6 * 5);
        for (int j = 0; j < 24; j++) for (int i = 0; i < 48; i++) {
            point(data, i, j); point(data, i+1, j); point(data, i+1, j+1);
            point(data, i, j); point(data, i+1, j+1); point(data, i, j+1);
        }
        glBindVertexArray(glGenVertexArrays());
        glBindBuffer(GL_ARRAY_BUFFER, glGenBuffers());
        glBufferData(GL_ARRAY_BUFFER, data.flip(), GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 20, 0L);
        glVertexAttribPointer(1, 2, GL_FLOAT, false, 20, 12L);
        // Fixed-size offscreen color target, independent of desktop resolution/DPI.
        glBindFramebuffer(GL_FRAMEBUFFER, glGenFramebuffers());
        glBindRenderbuffer(GL_RENDERBUFFER, glGenRenderbuffers());
        glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, WIDTH, HEIGHT);
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, glGetInteger(GL_RENDERBUFFER_BINDING));
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) throw new IllegalStateException("Incomplete GL target");
        Files.createDirectories(OUTPUT);
    }

    static void view(int w, int h, float yaw, float pitch, float fov) {
        glViewport(0, 0, w, h);
        var mv = new Matrix4f().rotateX((float)Math.toRadians(-pitch)).rotateY((float)Math.toRadians(yaw));
        var proj = new Matrix4f().perspective((float)Math.toRadians(fov), (float)w / h, 0.05f, 256f);
        glUniformMatrix4fv(uniform("ModelViewMat"), false, mv.get(new float[16]));
        glUniformMatrix4fv(uniform("ProjMat"), false, proj.get(new float[16]));
    }

    static void draw(float seconds) {
        glUniform1f(time, seconds);
        glDrawArrays(GL_TRIANGLES, 0, 48 * 24 * 6);
    }

    static void frame(String name, float seconds, int w, int h) throws IOException {
        draw(seconds);
        glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, PIXELS.clear());
        if (glGetError() != GL_NO_ERROR) throw new IllegalStateException("OpenGL error during " + name);
        byte[] rgba = new byte[w * h * 4];
        PIXELS.get(rgba);
        Files.write(OUTPUT.resolve(name + ".rgba"), rgba);
    }

    static void benchmark(float yaw) {
        if (!GL.getCapabilities().GL_ARB_timer_query) return;
        view(WIDTH, HEIGHT, yaw, 38, 70);
        for (int i = 0; i < 60; i++) draw(i * 0.1f);
        int[] queries = new int[120];
        glGenQueries(queries);
        for (int i = 0; i < queries.length; i++) {
            glBeginQuery(GL_TIME_ELAPSED, queries[i]);
            draw(i * 0.125f);
            glEndQuery(GL_TIME_ELAPSED);
        }
        long[] ns = new long[queries.length];
        for (int i = 0; i < ns.length; i++) ns[i] = glGetQueryObjectui64(queries[i], GL_QUERY_RESULT);
        Arrays.sort(ns);
        System.out.printf("1080p FOV 70 yaw %.0f: 120 GPU samples, median %.3f ms, p95 %.3f ms%n", yaw, ns[60]/1e6, ns[113]/1e6);
        glDeleteQueries(queries);
    }

    public static void main(String[] args) throws IOException {
        if (!glfwInit()) throw new IllegalStateException("GLFW unavailable");
        try {
            glfwWindowHint(GLFW_VISIBLE, GLFW_FALSE);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MAJOR, 3);
            glfwWindowHint(GLFW_CONTEXT_VERSION_MINOR, 2);
            glfwWindowHint(GLFW_OPENGL_PROFILE, GLFW_OPENGL_CORE_PROFILE);
            glfwWindowHint(GLFW_OPENGL_FORWARD_COMPAT, GLFW_TRUE);
            long window = glfwCreateWindow(64, 64, "Maw QA", 0, 0);
            if (window == 0) throw new IllegalStateException("GL 3.2 unavailable");
            glfwMakeContextCurrent(window);
            GL.createCapabilities();
            System.out.println(glGetString(GL_VERSION) + " / " + glGetString(GL_RENDERER));
            setup();
            benchmark(-90);
            benchmark(90);
            view(1600, 900, -90, 38, 70);
            frame("wide", 1.9f, 1600, 900);
            view(960, 540, -62, 22, 70);
            frame("oblique", 4.0f, 960, 540);
            view(512, 512, -90, 38, 62);
            for (int i = 0; i <= 8; i++) frame("phase" + i, i * 1.9f, 512, 512);
            if (args.length > 0) for (int i = 0; i < 304; i++) frame("motion" + i, i * 0.05f, 512, 512);
        } finally {
            glfwTerminate();
        }
    }
}
