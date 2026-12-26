package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.sincrown.SinCrown;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Tangent planes on the rotating Mirror Rift dome. One atlas, one translucent batch. */
final class EnvySky extends RiftSky {
    private static final ResourceLocation ATLAS = SinCrown.id("textures/environment/rift_eyes.png");
    private static final float DEG = (float) Math.PI / 180;
    private final List<Watcher> watchers = new ArrayList<>();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Matrix4f pose = new Matrix4f();

    EnvySky() {
        super("rift_sky");
        // Stagger latitude bands and leave the crown a clear sector even at maximum jitter.
        ring(15, 14, 0);
        ring(38, 10, .5f);
        ring(62, 6, 0);
        watchers.add(new Watcher(0, 68));
        watchers.add(new Watcher(180, 85));
    }

    private void ring(float elevation, int count, float offset) {
        for (int i = 0; i < count; i++) {
            float yaw = (i + offset) * 360 / count;
            if (yaw > 50 && yaw < 310) watchers.add(new Watcher(yaw, elevation));
        }
    }

    @Override void drawSkyObjects(Matrix4f view, Matrix4f projection, int ticks, float partial) {
        frustum.set(projection);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, ATLAS);
            var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            pose.set(view).rotateX(33*DEG).translate(0, 0, -64).scale(.05f);
            if (visible(48)) drawCrown(buf, ticks + (double) partial);
            for (Watcher eye : watchers) {
                float open = eye.openness(ticks, partial);
                if (open <= 0) continue;
                view.mul(eye.transform, pose);
                if (visible(16)) drawWatcher(buf, eye, open);
            }
            var mesh = buf.build();
            if (mesh != null) BufferUploader.drawWithShader(mesh);
        } finally {
            RenderSystem.disableBlend();
        }
    }

    private boolean visible(float radius) {
        return frustum.testSphere(pose.m30(), pose.m31(), pose.m32(), radius);
    }

    private void drawCrown(BufferBuilder buf, double t) {
        // Modulate a rapid tremor over a slower drift. The frame itself stays still.
        double intensity = .7 + .3*Math.sin(.117*t);
        float x = (float) (intensity*(7*Math.sin(1.91*t) + 4*Math.sin(2.73*t)) + 5*Math.sin(.37*t));
        float y = (float) (intensity*(4*Math.sin(2.23*t) + 2*Math.sin(1.31*t)));
        quad(buf, x-256, y-272, x+256, y+240, 0, 1152, 512, 1664, 255);
        quad(buf, -768, -576, 768, 576, 0, 0, 1536, 1152, 255);
    }

    private void drawWatcher(BufferBuilder buf, Watcher eye, float open) {
        int alpha = Math.min(255, (int) (open*1100));
        int u = 512 + 256*(eye.tile%4) + 128, v = 1152 + 256*(eye.tile/4) + 128;
        // Clip the globe along two moving parabolas. Only the lids deform; UVs stay put.
        float left = -116, h = 0;
        for (int i = 1; i <= 16; i++) {
            float s = i/8f - 1, right = 116*s, k = 52*open*(1-s*s);
            strip(buf, left, right, -h, -k, h, k, u, v-h, v-k, v+h, v+k, alpha);
            // The seventh tile is a single beveled lid; mirror it for the lower edge.
            strip(buf, left, right, -h-40, -k-40, -h+4, -k+4, 1152, 1496, 1496, 1540, 1540, alpha);
            strip(buf, left, right, h-4, k-4, h+40, k+40, 1152, 1540, 1540, 1496, 1496, alpha);
            left = right;
            h = k;
        }
        if (eye.bleeds) quad(buf, -128, 0, 128, 128*open, 1280, 1536, 1536, 1664, alpha);
    }

    private void strip(BufferBuilder buf, float l, float r, float tl, float tr, float bl, float br,
                       float u, float vtl, float vtr, float vbl, float vbr, int alpha) {
        point(buf, l, tl, u+l, vtl, alpha);
        point(buf, r, tr, u+r, vtr, alpha);
        point(buf, r, br, u+r, vbr, alpha);
        point(buf, l, bl, u+l, vbl, alpha);
    }

    private void quad(BufferBuilder buf, float l, float top, float r, float bottom,
                      float u0, float v0, float u1, float v1, int alpha) {
        point(buf, l, top, u0+.5f, v0+.5f, alpha);
        point(buf, r, top, u1-.5f, v0+.5f, alpha);
        point(buf, r, bottom, u1-.5f, v1-.5f, alpha);
        point(buf, l, bottom, u0+.5f, v1-.5f, alpha);
    }

    private void point(BufferBuilder buf, float x, float y, float u, float v, int alpha) {
        buf.addVertex(pose, x, -y, 0).setUv(u/1536, v/1664).setColor(255, 255, 255, alpha);
    }

    private static final class Watcher {
        private static final int WINDOW = 300;
        private final float yaw, elevation;
        private final Matrix4f transform = new Matrix4f();
        private final Random random = new Random();
        private final int phase = random.nextInt(WINDOW);
        private int window = Integer.MIN_VALUE;
        private int opening, hold, closing, tile;
        private boolean active, bleeds;

        Watcher(float yaw, float elevation) {
            this.yaw = yaw;
            this.elevation = elevation;
        }

        float openness(int ticks, float partial) {
            int current = Math.floorDiv(ticks + phase, WINDOW);
            if (current != window) {
                window = current;
                active = random.nextFloat() < .74f;
                if (active) roll();
            }
            if (!active) return 0;
            float age = Math.floorMod(ticks + phase, WINDOW) + partial;
            float remaining = opening + hold + closing - age;
            if (remaining <= 0) return 0;
            float f = Math.min(1, Math.min(age/opening, remaining/closing));
            return f*f*(3-2*f);
        }

        private void roll() {
            opening = random.nextInt(30, 57);
            hold = random.nextInt(60, 161);
            closing = random.nextInt(32, 61);
            tile = random.nextInt(6);
            bleeds = random.nextBoolean();
            float width = random.nextFloat(11, 18);
            float scale = 64*(float) Math.tan(width*DEG/2)/116;
            transform.rotationY((yaw + random.nextFloat(-3, 3))*DEG)
                    .rotateX((elevation + random.nextFloat(-3, 3))*DEG)
                    .translate(0, 0, -64).scale(scale);
        }
    }
}
