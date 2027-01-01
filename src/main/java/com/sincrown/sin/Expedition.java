package com.sincrown.sin;

import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

/** Optional datapack milestones. FTB reads advancements but never grants combat state. */
final class Expedition {
    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("sincrown_pack", name);
    }

    static void record(ServerPlayer p, String name) {
        var entry = p.server.getAdvancements().get(id(name));
        if (entry != null && !p.getAdvancements().getOrStartProgress(entry).isDone())
            p.getAdvancements().award(entry, "earned");
    }

    static boolean done(ServerPlayer p, String name) {
        var entry = p.server.getAdvancements().get(id(name));
        return entry != null && p.getAdvancements().getOrStartProgress(entry).isDone();
    }

    static void sync(ServerPlayer p) {
        if (p.server.getAdvancements().get(id("choose")) == null) return;
        var data = p.getData(SinData.PLAYER);
        data.main().ifPresent(path -> {
            record(p, "choose");
            if (data.hasSkill(path, path.getSerializedName() + "_awakening")) record(p, "awaken");
        });
        int clears = SinWorldData.get(p.server).cleared().size();
        for (int i = 1; i <= Math.min(clears, 6); i++) record(p, "realms_" + i);
    }

    static void onCast(ServerPlayer p) {
        if (done(p, "provision")) p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0, false, false));
    }
}
