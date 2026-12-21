package com.sincrown.sin;

import com.sincrown.SinCrown;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Shared boundary for modded weapon hits and finite damage entering the combat hooks. */
public final class SinDamage {
    private static final TagKey<DamageType> WEAPONS = TagKey.create(Registries.DAMAGE_TYPE, SinCrown.id("weapon_hits"));
    private SinDamage() {}

    public static boolean weapon(DamageSource source) {
        if (!(source.getEntity() instanceof ServerPlayer p) || source instanceof SinResonanceManager.ReactionDamage
                || source instanceof CrossSkills.Impact || source.is(DamageTypes.THORNS) || source.is(DamageTypes.INDIRECT_MAGIC)) return false;
        if (source.is(DamageTypes.PLAYER_ATTACK)) return true;
        var key = source.typeHolder().unwrapKey().orElse(null);
        if (key == null) return false;
        String mod = key.location().getNamespace();
        if (mod.equals(SinCrown.MODID)) return false;
        if (source.is(WEAPONS)) return true;
        if (mod.equals("minecraft") || source.is(DamageTypeTags.IS_EXPLOSION)) return false;
        return mod.equals("irons_spellbooks") || source.getDirectEntity() == p && !source.is(DamageTypeTags.IS_PROJECTILE)
                && !p.getMainHandItem().isEmpty();
    }

    public static boolean positive(float amount) { return Float.isFinite(amount) && amount > 0; }

    public static void register() {
        // Check both the original input and the output of multipliers, then armor/absorption modifiers.
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST, SinDamage::incoming);
        bus.addListener(EventPriority.LOWEST, SinDamage::incoming);
        bus.addListener(EventPriority.HIGHEST, SinDamage::reduced);
        bus.addListener(EventPriority.LOWEST, SinDamage::reduced);
    }

    private static void incoming(LivingIncomingDamageEvent event) {
        if (event.getEntity().level() instanceof ServerLevel && (!Float.isFinite(event.getAmount()) || event.getAmount() < 0))
            event.setCanceled(true);
    }

    private static void reduced(LivingDamageEvent.Pre event) {
        if (event.getEntity().level() instanceof ServerLevel && (!Float.isFinite(event.getNewDamage()) || event.getNewDamage() < 0))
            event.setNewDamage(0);
    }
}
