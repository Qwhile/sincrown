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
    private static final ResourceLocation BALANCE = SinCrown.id("textures/environment/treasury_balance.png");
    // Match tools/art_pipeline/treasury_sky.py: a 2048² tangent plane, horizon at row 1552.
    private static final float FOCAL = 960, RISE = 528;
    private static final float PITCH = (float) Math.atan2(RISE, FOCAL);
    private final Matrix4f pose = new Matrix4f();

    TreasurySky() { super("treasury_sky"); }

    @Override boolean rotateSkyObjects() { return false; }

    @Override void drawSkyObjects(Matrix4f view, Matrix4f projection, int ticks, float partial) {
        // Local -Z faces east (+X), right is south (+Z). No camera position or sky clock.
        pose.set(view).rotateY((float) (-Math.PI / 2)).rotateX(PITCH).translate(0, 0, -FOCAL / 32).scale(1f / 32);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            // POSITION_TEX preserves faint haze; POSITION_TEX_COLOR cuts off alpha below 0.1.
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, BALANCE);
            var buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            quad(buf, 0, 0, 2048, 1920, 0, 0, 2048, 1920);

            // Spill sparks from both lips of the overloaded pan, fading in size into the mist.
            float time = (Math.floorMod(ticks, 240) + partial) / 240;
            for (int i = 0; i < 48; i++) {
                int side = i % 2 == 0 ? 1 : -1;
                float t = (time * (2 + i % 3) + i * .618034f) % 1;
                float x = 1624 + side * (174 + (i * 13 % 29) + (18 + i % 19) * t);
                float y = 1218 + 330 * t * t;
                float size = 4 * t * (1 - t) * (4 + i % 5);
                flare(buf, x, y, size, size * (1 + 5 * t));
            }
            double phase = 2 * Math.PI * time;
            glint(buf, 1024, 774, 1.1f + (float) Math.cos(phase * 2));
            glint(buf, 424, 672, .8f + .7f * (float) Math.sin(phase * 3));
            glint(buf, 1624, 858, .8f - .7f * (float) Math.sin(phase * 3));
            BufferUploader.drawWithShader(buf.buildOrThrow());
        } finally {
            RenderSystem.disableBlend();
        }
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
