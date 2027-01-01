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
import org.joml.Matrix4f;

/** A fixed eastern landmark against the drifting Treasury sky. */
final class TreasurySky extends RiftSky {
    private static final ResourceLocation GLINT_ATLAS = SinCrown.id("textures/environment/treasury_balance.png");
    // Match tools/art_pipeline/treasury_sky.py: a 2048² tangent plane, horizon at row 1552.
    private static final float FOCAL = 960, RISE = 528;
    private static final float PITCH = (float) Math.atan2(RISE, FOCAL);
    private final Matrix4f pose = new Matrix4f();

    TreasurySky() { super("treasury_sky"); }

    @Override boolean rotateSkyObjects() { return false; }

    @Override void drawSkyObjects(Matrix4f view, Matrix4f projection, int ticks, float partial) {
        SkyMasonry.TREASURY.draw(view, projection, ticks, partial);
        // Local -Z faces east (+X), right is south (+Z). No camera position or sky clock.
        pose.set(view).rotateY((float) (-Math.PI / 2)).rotateX(PITCH).translate(0, 0, -FOCAL / 32).scale(1f / 32);
        drawTribute(ticks, partial);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            // POSITION_TEX preserves faint haze; POSITION_TEX_COLOR cuts off alpha below 0.1.
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, GLINT_ATLAS);
            var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);

            double phase = Math.TAU * (Math.floorMod(ticks, 240) + partial) / 240;
            glint(buf, 1069, 649, 1.1f + (float) Math.cos(phase * 2));
            glint(buf, 1024, 336, .8f + .7f * (float) Math.sin(phase * 3));
            glint(buf, 475, 1253, .8f - .7f * (float) Math.sin(phase * 3));
            BufferUploader.drawWithShader(buf.buildOrThrow());
        } finally {
            RenderSystem.disableBlend();
        }
    }

    // Local coin coordinates share the idol's sightline, at a depth of 80 blocks.
    private void drawTribute(int ticks, float partial) {
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        float time = (Math.floorMod(ticks, 240) + partial) / 240;
        for (int i = 0; i < 48; i++) {
            float t = (time * (2 + i % 3) + i * .618034f) % 1;
            double phase = i * 1.137 + 7 * t;
            float x = (float)Math.sin(phase) * (21 - 15*t);
            float y = 76*t - 86;
            float w = (1.2f + i%4 * .35f) * Math.min(1, Math.min(8*t, 7*(1-t)));
            float h = w * (.15f + .75f * Math.abs((float)Math.cos(phase * 2)));
            coinFace(buf, x, y - w*.32f, w, h, 0xffa7561d);
            coinFace(buf, x, y, w, h, 0xffffcb49);
            strip(buf, x-w*.64f, x, y+h*.4f, y+h, 0xfffff3ad);
        }
        BufferUploader.drawWithShader(buf.buildOrThrow());
    }

    private void coinFace(BufferBuilder buf, float x, float y, float w, float h, int color) {
        strip(buf, x-w, x+w, y-h, y+h, color);
        strip(buf, x-w*.66f, x+w*.66f, y-h*1.25f, y+h*1.25f, color);
    }

    private void strip(BufferBuilder buf, float l, float r, float b, float t, int color) {
        float scale = FOCAL / 80;
        buf.addVertex(pose, l*scale, b*scale, 0).setColor(color);
        buf.addVertex(pose, r*scale, b*scale, 0).setColor(color);
        buf.addVertex(pose, r*scale, t*scale, 0).setColor(color);
        buf.addVertex(pose, l*scale, t*scale, 0).setColor(color);
    }

    private void glint(BufferBuilder buf, float x, float y, float strength) {
        flare(buf, x, y, 70 * strength, 9 * strength);
        flare(buf, x, y, 7 * strength, 42 * strength);
    }

    private void flare(BufferBuilder buf, float x, float y, float w, float h) {
        quad(buf, x-w, y-h, x+w, y+h, 0, 1920, 128, 2048);
    }

    private void quad(BufferBuilder buf, float l, float top, float r, float bottom,
                      float u0, float v0, float u1, float v1) {
        point(buf, l, top, u0, v0);
        point(buf, r, top, u1, v0);
        point(buf, r, bottom, u1, v1);
        point(buf, l, bottom, u0, v1);
    }

    private void point(BufferBuilder buf, float x, float y, float u, float v) {
        buf.addVertex(pose, x - 1024, 1024 - y, 0).setUv(u / 2048, v / 2048);
    }
}
