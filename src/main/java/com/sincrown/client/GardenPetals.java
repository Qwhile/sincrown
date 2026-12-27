package com.sincrown.client;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.garden.GardenRealm;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Fullbright, tumbling petals reuse the item atlas; no networked particle type. */
final class GardenPetals extends TextureSheetParticle {
    private static final ResourceLocation PETAL = SinCrown.id("item/thorn_petal");
    private final float phase;
    private final float spin;

    static void emit(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null || level.dimension() != GardenRealm.LEVEL || mc.player == null || mc.isPaused()
                || !SinCrownConfig.GARDEN_PETALS.get()) return;
        var setting = mc.options.particles().get();
        if (setting == ParticleStatus.MINIMAL || setting == ParticleStatus.DECREASED && mc.player.tickCount % 3 != 0) return;
        var r = level.random;
        var pos = mc.player.position().add(r.nextDouble() * 36 - 18, r.nextDouble() * 13 - 7, r.nextDouble() * 36 - 18);
        var block = BlockPos.containing(pos);
        if (level.hasChunkAt(block) && level.isEmptyBlock(block)) {
            mc.particleEngine.add(new GardenPetals(level, pos));
        }
    }

    private GardenPetals(ClientLevel level, Vec3 pos) {
        super(level, pos.x, pos.y, pos.z);
        setSprite(Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(PETAL));
        phase = random.nextFloat() * 6.283185f;
        spin = random.nextBoolean() ? .047f : -.034f;
        roll = oRoll = phase;
        quadSize = .055f + random.nextFloat() * .085f;
        lifetime = 90 + random.nextInt(61);
        alpha = 0;
    }

    @Override public void tick() {
        double t = phase + age * .081;
        setParticleSpeed(.034 * Math.cos(t), .073 + .026 * Math.sin(t * 1.7), .034 * Math.sin(t));
        super.tick();
        oRoll = roll;
        roll += spin + .033f * (float) Math.cos(t);
        alpha = Math.min(1f, Math.min(age, lifetime - age) / 16f);
    }

    @Override public int getLightColor(float partialTick) { return LightTexture.FULL_BRIGHT; }
    @Override public ParticleRenderType getRenderType() { return ParticleRenderType.TERRAIN_SHEET; }
}
