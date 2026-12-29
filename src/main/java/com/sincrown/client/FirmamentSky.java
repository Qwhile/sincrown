package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.sincrown.SinCrown;
import org.joml.Matrix4f;

final class FirmamentSky extends RiftSky {
    FirmamentSky() { super("firmament_sky"); }
    @Override void drawSkyObjects(Matrix4f view, Matrix4f projection, int ticks, float partial) {
        var m = new Matrix4f(view).rotateY((ticks+partial)*.00065f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            RenderSystem.setShaderTexture(0,SinCrown.id("textures/environment/firmament_crown.png"));
            var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            b.addVertex(m,-34,48,-34).setUv(0,0);
            b.addVertex(m,34,48,-34).setUv(1,0);
            b.addVertex(m,34,48,34).setUv(1,1);
            b.addVertex(m,-34,48,34).setUv(0,1);
            BufferUploader.drawWithShader(b.buildOrThrow());
        } finally { RenderSystem.disableBlend(); }
    }
}
