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
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Tangent planes on the rotating Mirror Rift dome. One atlas, one translucent batch. */
final class EnvySky extends RiftSky {
    private static final ResourceLocation ATLAS = SinCrown.id("textures/environment/rift_eyes.png");
    private static final float DEG = (float) Math.PI / 180;
    private static final float CROWN_PITCH = 33*DEG;
    // Corner radius atan(48/64) = 36.87°, plus 5° of empty sky beyond the crown.
    private static final float CROWN_CLEARANCE = 42*DEG;
    private static final Vector3f CROWN = new Vector3f(0, 0, -1).rotateX(CROWN_PITCH);
    private final Random random = new Random();
    private final List<Watcher> watchers = new ArrayList<>();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final Matrix4f pose = new Matrix4f();

    EnvySky() {
        super("rift_sky");
        // Independent clocks, not fixed locations. Keep roughly the same density per hemisphere.
        for (int i = 0; i < 48; i++) watchers.add(new Watcher());
    }

    @Override void drawSkyObjects(Matrix4f view, Matrix4f projection, int ticks, float partial) {
        frustum.set(projection);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, ATLAS);
            var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            pose.set(view).rotateX(CROWN_PITCH).translate(0, 0, -64).scale(.05f);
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
        float x = (float) (intensity*(13*Math.sin(1.91*t) + 8*Math.sin(2.73*t)) + 9*Math.sin(.37*t));
        float y = (float) (intensity*(8*Math.sin(2.23*t) + 4*Math.sin(1.31*t)));
        // Overscan the 218 px aperture by >33 px for the larger tremor, centered at y=-16.
        quad(buf, x-276, y-292, x+276, y+260, 0, 1152, 512, 1664, 255);
        quad(buf, -768, -576, 768, 576, 0, 0, 1536, 1152, 255);
    }

    private void drawWatcher(BufferBuilder buf, Watcher eye, float open) {
        int alpha = Math.min(255, (int) (open*1100));
        int u = 512 + 256*(eye.tile%4) + 128;
        float v = 1152 + 256*(eye.tile/4) + 128 - eye.gazeY;
        // Clip the globe along two moving parabolas. Pin the UVs at the corners so
        // looking sideways never samples another eye or stretches the pupil.
        float left = -116, h = 0, uLeft = u + left;
        for (int i = 1; i <= 16; i++) {
            float s = i/8f - 1, right = 116*s, k = 52*open*(1-s*s);
            float uRight = u + right - eye.gazeX*Math.min(1, (116-Math.abs(right))/32);
            point(buf, left, -h, uLeft, v-h, alpha);
            point(buf, right, -k, uRight, v-k, alpha);
            point(buf, right, k, uRight, v+k, alpha);
            point(buf, left, h, uLeft, v+h, alpha);
            // The seventh tile is a single beveled lid; mirror it for the lower edge.
            lid(buf, left, right, h, k, -1, alpha);
            lid(buf, left, right, h, k, 1, alpha);
            uLeft = uRight;
            left = right;
            h = k;
        }
        if (eye.bleeds) quad(buf, -128, 0, 128, 128*open, 1280, 1536, 1536, 1664, alpha);
    }

    private void lid(BufferBuilder buf, float l, float r, float h, float k, int side, int alpha) {
        point(buf, l, side*(h+40), 1152+l, 1496, alpha);
        point(buf, r, side*(k+40), 1152+r, 1496, alpha);
        point(buf, r, side*(k-4), 1152+r, 1540, alpha);
        point(buf, l, side*(h-4), 1152+l, 1540, alpha);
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

    private final class Watcher {
        private static final int WINDOW = 300;
        private final Vector3f direction = new Vector3f();
        private float radius;
        private final Matrix4f transform = new Matrix4f();
        private final int phase = random.nextInt(WINDOW);
        private int window = Integer.MIN_VALUE;
        private int opening, hold, closing, tile;
        private float firstTurn, secondTurn, turnDuration;
        private float firstX, firstY, secondX, secondY, gazeX, gazeY;
        private boolean active, bleeds;

        float openness(int ticks, float partial) {
            int current = Math.floorDiv(ticks + phase, WINDOW);
            if (current != window) {
                window = current;
                active = random.nextFloat() < .74f && roll();
            }
            if (!active) return 0;
            float age = Math.floorMod(ticks + phase, WINDOW) + partial;
            float remaining = opening + hold + closing - age;
            if (remaining <= 0) {
                active = false;
                return 0;
            }
            // Two independently timed glances with a steady fixation between them.
            float a = ease((age-firstTurn)/turnDuration);
            float b = ease((age-secondTurn)/turnDuration);
            gazeX = firstX*(a-b) + secondX*b;
            gazeY = firstY*(a-b) + secondY*b;
            return ease(Math.min(age/opening, remaining/closing));
        }

        private static float ease(float t) {
            float f = Math.clamp(t, 0f, 1f);
            return f*f*(3-2*f);
        }

        private boolean roll() {
            opening = random.nextInt(30, 57);
            hold = random.nextInt(60, 161);
            closing = random.nextInt(32, 61);
            tile = random.nextInt(6);
            bleeds = random.nextBoolean();
            firstTurn = opening + hold*random.nextFloat(0, .25f);
            secondTurn = opening + hold*random.nextFloat(.48f, .78f);
            turnDuration = random.nextFloat(5, 11);
            double angle = random.nextDouble(2*Math.PI);
            firstX = 30*(float) Math.cos(angle);
            firstY = 16*(float) Math.sin(angle);
            angle += random.nextDouble(1.2, 2*Math.PI-1.2);
            secondX = 30*(float) Math.cos(angle);
            secondY = 16*(float) Math.sin(angle);
            float width = random.nextFloat(6, 18);
            float scale = 64*(float) Math.tan(width*DEG/2)/116;
            // Angular bound to the far corner of the tile, including hanging blood.
            radius = (float) Math.atan(Math.sqrt(2)*128*scale/64);
            for (int attempt = 0; attempt < 8; attempt++) {
                // Uniform height on the unit sphere, not uniform pitch (which crowds the poles).
                float yaw = random.nextFloat() * 360*DEG;
                float pitch = (float) Math.asin(random.nextFloat(-1, 1));
                direction.set(0, 0, -1).rotateX(pitch).rotateY(yaw);
                if (overlaps()) continue;
                transform.rotationY(yaw).rotateX(pitch).translate(0, 0, -64).scale(scale);
                return true;
            }
            return false;
        }

        private boolean overlaps() {
            if (direction.dot(CROWN) > Math.cos(CROWN_CLEARANCE + radius)) return true;
            for (Watcher other : watchers) {
                if (other != this && other.active &&
                        direction.dot(other.direction) > Math.cos(radius + other.radius)) return true;
            }
            return false;
        }
    }
}
