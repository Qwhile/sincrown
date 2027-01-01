package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.Minecraft;
import com.sincrown.SinCrown;
import org.joml.Matrix4f;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Static, camera-centred reliefs baked by tools/art_pipeline/sky_masonry.py. */
enum SkyMasonry {
    FISSURE(0, 90 - Math.toDegrees(.32), -.00045),
    BLADE(0, 90 - Math.toDegrees(.32), 0),
    TREASURY(-90, Math.toDegrees(Math.atan2(528,960)), 0);

    private final float yaw, pitch;
    private final double speed;
    private final Matrix4f pose = new Matrix4f();
    private VertexBuffer buffer;
    private boolean loaded;

    SkyMasonry(double yaw, double pitch, double speed) {
        this.yaw = (float)Math.toRadians(yaw);
        this.pitch = (float)Math.toRadians(pitch);
        this.speed = speed;
    }

    void draw(Matrix4f view, Matrix4f projection, int ticks, float partial) {
        if (!loaded) {
            loaded = true;
            buffer = upload();
        }
        if (buffer == null) return;
        double time = ticks + (double)partial;
        // Only move along the sightline: the baked face order remains valid.
        float drift = this == TREASURY ? 0 : (float)Math.sin(time * (this == BLADE ? .012 : .006)) * .55f;
        pose.set(RenderSystem.getModelViewMatrix()).mul(view).rotateY(yaw).rotateX(pitch)
                .rotateZ((float)(time * speed % Math.TAU)).translate(0, 0, drift).scale(.16f);
        RenderSystem.disableCull();
        buffer.bind();
        try {
            buffer.drawWithShader(pose, projection, GameRenderer.getPositionColorShader());
        } finally {
            VertexBuffer.unbind();
        }
    }

    private VertexBuffer upload() {
        var path = SinCrown.id("sky/" + name().toLowerCase(java.util.Locale.ROOT) + "_sky.mesh");
        try (var stream = Minecraft.getInstance().getResourceManager().open(path)) {
            byte[] data = stream.readAllBytes();
            // Four signed XYZ triples in half-block units, followed by RGB.
            if (data.length == 0 || data.length % 27 != 0) throw new IOException("Invalid mesh length");
            var builder = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            var input = ByteBuffer.wrap(data);
            while (input.hasRemaining()) {
                int rgb = input.position() + 24;
                for (int v = 0; v < 4; v++) {
                    builder.addVertex(input.getShort(), input.getShort(), -input.getShort())
                            .setColor(data[rgb]&255, data[rgb+1]&255, data[rgb+2]&255, 255);
                }
                input.position(rgb + 3);
            }
            var result = new VertexBuffer(VertexBuffer.Usage.STATIC);
            result.bind();
            try {
                result.upload(builder.buildOrThrow());
            } finally {
                VertexBuffer.unbind();
            }
            return result;
        } catch (IOException e) {
            LogUtils.getLogger().error("Could not load sky relief {}", path, e);
            return null;
        }
    }
}
