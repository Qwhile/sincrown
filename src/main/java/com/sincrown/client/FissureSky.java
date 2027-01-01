package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.sincrown.SinCrown;
import com.sincrown.fissure.CinderFissure;
import com.sincrown.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.joml.Matrix4f;

final class FissureSky extends RiftSky {
    private static final ResourceLocation SUN = texture("eclipse");
    private static final ResourceLocation[] BOLTS = {texture("bolt_0"), texture("bolt_1"), texture("bolt_2")};
    private static final ResourceLocation BASALT = SinCrown.id("textures/block/fissure_pillar.png");
    private static final int PERIOD = 190;

    FissureSky() { super("fissure_sky"); }

    private static ResourceLocation texture(String name) {
        return SinCrown.id("textures/environment/fissure_" + name + ".png");
    }

    // One deterministic strike per window. Render frames never trigger sound.
    private static int age(long time) {
        return (int)(time % PERIOD - (time / PERIOD * 47 + 13) % 79);
    }

    private static float bearing(long time) {
        return (float)((time / PERIOD * 2.399963) % Math.TAU);
    }

    static void tick(Minecraft mc) {
        var level = mc.level;
        if (level == null || level.dimension() != CinderFissure.LEVEL || mc.isPaused() || mc.player == null) return;
        long time = level.getGameTime();
        if (age(time) != 12) return;
        var pos = mc.gameRenderer.getMainCamera().getPosition();
        double x = pos.x - 5*Math.sin(bearing(time)), z = pos.z - 5*Math.cos(bearing(time));
        level.playLocalSound(x, pos.y+3, z, ModSounds.FISSURE_THUNDER.get(), SoundSource.WEATHER, .72f, .94f, false);
        level.playLocalSound(x, pos.y+3, z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, .29f, .77f, false);
    }

    @Override boolean rotateSkyObjects() { return false; }

    @Override void drawSkyObjects(Matrix4f view, Matrix4f projection, int ticks, float partial) {
        var mc = Minecraft.getInstance();
        long time = mc.level.getGameTime();
        float t = ticks + partial;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            float age = age(time) + partial;
            if (age >= 0 && age < 10 && !mc.options.hideLightningFlash().get()) {
                float flash = Math.max(1-age/5, .65f-Math.abs(age-5)/7);
                RenderSystem.setShaderColor(1,1,1,Math.max(0,flash));
                plane(new Matrix4f(view).rotateY(bearing(time)).rotateX(.56f), BOLTS[(int)(time/PERIOD%3)], 38, 48);
                RenderSystem.setShaderColor(1,1,1,1);
            }
            var axis = new Matrix4f(view).rotateX(-.32f);
            plane(new Matrix4f(axis).rotateY(t*.00085f).rotateX(1.5707964f), SUN, 45, 46);
            SkyMasonry.FISSURE.draw(view, projection, ticks, partial);
            SkyMasonry.BLADE.draw(view, projection, ticks, partial);
            orbit(axis,t);
        } finally {
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.disableBlend();
        }
    }

    private static void plane(Matrix4f m, ResourceLocation texture, float r, float d) {
        RenderSystem.setShaderTexture(0,texture);
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        b.addVertex(m,-r,r,-d).setUv(0,0);
        b.addVertex(m,r,r,-d).setUv(1,0);
        b.addVertex(m,r,-r,-d).setUv(1,1);
        b.addVertex(m,-r,-r,-d).setUv(0,1);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static void orbit(Matrix4f axis, float t) {
        RenderSystem.enableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0,BASALT);
        var b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        var m = new Matrix4f();
        var ring = new Matrix4f(axis).rotateY(.0022f*t).rotateX(.21f);
        for (int i=0; i<19; i++) {
            float size = .48f + (i*7%11)*.11f;
            m.set(ring).rotateY((float)(i*Math.TAU/19)).translate(23+i%4, 26+2*(float)Math.sin(t*.025+i), 0)
                    .rotateZ(i+.005f*t).rotateX(i*.8f).scale(size,1.55f*size,size);
            for (int j=0; j<4; j++) {
                face(b,m,j%2 == 0 ? 0xFFFFAA78 : 0xFF985060);
                m.rotateY(1.5707964f);
            }
            face(b,m.rotateX(1.5707964f),0xFFFFDFAD);
            face(b,m.rotateX((float)Math.PI),0xFF804358);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static void face(BufferBuilder b, Matrix4f m, int color) {
        b.addVertex(m,-1,1,1).setUv(0,0).setColor(color);
        b.addVertex(m,-1,-1,1).setUv(0,1).setColor(color);
        b.addVertex(m,1,-1,1).setUv(1,1).setColor(color);
        b.addVertex(m,1,1,1).setUv(1,0).setColor(color);
    }
}
