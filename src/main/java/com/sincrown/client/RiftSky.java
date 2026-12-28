package com.sincrown.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import com.sincrown.SinCrown;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Seamless equirectangular dome; the horizon matches the biome fog. */
class RiftSky extends DimensionSpecialEffects {
    private final ResourceLocation sky;
    private static final int COLS=48, ROWS=24;
    private static final float[][][] DOME = new float[ROWS+1][COLS+1][3];
    static {
        for (int j=0;j<=ROWS;j++) for (int i=0;i<=COLS;i++) {
            double a=2*Math.PI*i/COLS, b=Math.PI*j/ROWS, r=64*Math.sin(b);
            DOME[j][i]=new float[]{(float)(r*Math.cos(a)),(float)(64*Math.cos(b)),(float)(r*Math.sin(a))};
        }
    }
    RiftSky(String texture) {
        super(Float.NaN,false,SkyType.NONE,false,true);
        sky = SinCrown.id("textures/environment/" + texture + ".png");
    }
    @Override public Vec3 getBrightnessDependentFogColor(Vec3 fog,float light) { return fog; }
    @Override public float[] getSunriseColor(float t,float partial) { return null; }
    @Override public boolean isFoggyAt(int x,int z) { return false; }

    private static void point(BufferBuilder buf,Matrix4f view,int i,int j) {
        float[] v=DOME[j][i];
        buf.addVertex(view,v[0],v[1],v[2]).setUv((float)i/COLS,(float)j/ROWS);
    }
    void bindSkyShader(int ticks, float partial) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
    }
    boolean rotateSkyObjects() { return true; }
    void drawSkyObjects(Matrix4f view, Matrix4f projection, int ticks, float partial) {}

    @Override public boolean renderSky(ClientLevel level,int ticks,float partial,Matrix4f modelView,
            Camera camera,Matrix4f projection,boolean foggy,Runnable setupFog) {
        setupFog.run();
        if (foggy || camera.getFluidInCamera()!=FogType.NONE || (camera.getEntity() instanceof LivingEntity e
                && (e.hasEffect(MobEffects.BLINDNESS) || e.hasEffect(MobEffects.DARKNESS)))) return true;
        var view=new Matrix4f(modelView).rotateY((ticks+partial)*.00014f);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            RenderSystem.setShaderTexture(0,sky);
            bindSkyShader(ticks, partial);
            RenderSystem.setShaderColor(1,1,1,1);
            var buf=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            for (int j=0;j<ROWS;j++) for (int i=0;i<COLS;i++) {
                point(buf,view,i,j); point(buf,view,i+1,j);
                point(buf,view,i+1,j+1); point(buf,view,i,j+1);
            }
            BufferUploader.drawWithShader(buf.buildOrThrow());
            drawSkyObjects(rotateSkyObjects() ? view : modelView, projection, ticks, partial);
        } finally {
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
        }
        return true;
    }
}
