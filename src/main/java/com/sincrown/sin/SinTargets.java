package com.sincrown.sin;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.envy.FacelessMimic;
import com.sincrown.fissure.BloodFurnaceBehemoth;
import com.sincrown.treasury.GildedSovereign;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.neoforged.neoforge.common.Tags;

/** Resolve tags on each use so /reload also affects entities already in combat. */
public final class SinTargets {
    private static final TagKey<EntityType<?>> BOSSES = tag("bosses"), ELITES = tag("elites"), IMMUNE = tag("resonance_immune");
    private SinTargets() {}

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, SinCrown.id(name));
    }

    public static boolean isBoss(LivingEntity e) {
        var type = e.getType();
        return type.is(Tags.EntityTypes.BOSSES) || type.is(BOSSES) || type == EntityType.WITHER
                || type == EntityType.ENDER_DRAGON || e instanceof FacelessMimic
                || e instanceof GildedSovereign || e instanceof BloodFurnaceBehemoth
                || e instanceof com.sincrown.banquet.StarEaterBeelzebub;
    }

    public static boolean isElite(LivingEntity e) {
        if (isBoss(e) || e.getType().is(ELITES)) return true;
        if (!(e instanceof Enemy) || !(e.level() instanceof ServerLevel level) || level.getDifficulty() == Difficulty.PEACEFUL
                || !SinCrownConfig.CROSS_MOD_ELITES.get() || !Float.isFinite(e.getMaxHealth()) || e.getMaxHealth() < 80) return false;
        var namespace = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getNamespace();
        return !namespace.equals("minecraft") && !namespace.equals(SinCrown.MODID);
    }

    public static boolean resonanceImmune(LivingEntity e) { return e.getType().is(IMMUNE); }
}
