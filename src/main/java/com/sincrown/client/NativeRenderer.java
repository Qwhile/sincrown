package com.sincrown.client;

import net.minecraft.core.registries.BuiltInRegistries;
import com.sincrown.SinCrown;
import net.minecraft.world.entity.Entity;
import software.bernie.geckolib.animatable.GeoEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

class NativeRenderer<T extends Entity & GeoEntity> extends GeoEntityRenderer<T> {
    @Override protected float getDeathMaxRotation(T entity) {
        // The sleeper already collapses in the authored clip. Keep the divan level.
        return entity instanceof com.sincrown.slumber.Belphegor ? 0 : super.getDeathMaxRotation(entity);
    }

    NativeRenderer(EntityRendererProvider.Context context) {
        super(context, new GeoModel<T>() {
            private String id(T entity) { return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath(); }
            @Override public void setCustomAnimations(T entity, long id, software.bernie.geckolib.animation.AnimationState<T> state) {
                if (entity instanceof com.sincrown.banquet.StarEaterBeelzebub b)
                    getBone("crown").ifPresent(bone -> bone.setHidden(b.phase() == 3));
                if (entity instanceof com.sincrown.fissure.BloodFurnaceBehemoth b)
                    getBone("chains").ifPresent(bone -> bone.setHidden(b.phase() == 3));
            }
            // GeckoLib 4.9.6 still declares both single-argument methods abstract.
            @SuppressWarnings("deprecation")
            @Override public ResourceLocation getModelResource(T e) { return SinCrown.id("geo/"+id(e)+".geo.json"); }
            @SuppressWarnings("deprecation")
            @Override public ResourceLocation getTextureResource(T e) { return SinCrown.id("textures/entity/"+id(e)+".png"); }
            @Override public ResourceLocation getAnimationResource(T e) { return SinCrown.id("animations/"+id(e)+".animation.json"); }
        });
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
    }
}
