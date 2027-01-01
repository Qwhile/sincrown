package com.sincrown.sin;

import com.sincrown.SinCrown;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Shared boundary for modded weapon hits and finite damage entering the combat hooks. */
public final class SinDamage {
    private SinDamage() {}

    /** Distinguish our skills from third-party spells using vanilla indirect magic. */
    public static final class VaultHit extends DamageSource {
        private static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> TYPE =
                net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE, SinCrown.id("vault_hit"));
        public VaultHit(ServerPlayer p) { super(p.registryAccess().holderOrThrow(TYPE), p); }
    }

    public static boolean weapon(DamageSource source) {
        return source.getEntity() instanceof ServerPlayer && !(source instanceof SinResonanceManager.ReactionDamage)
                && !(source instanceof CrossSkills.Impact) && !(source instanceof VaultHit)
                && !source.is(DamageTypes.THORNS) && (source.is(com.sincrown.sloth.SlothDamage.ARROW)
                || !source.typeHolder().unwrapKey().map(k -> k.location().getNamespace().equals(SinCrown.MODID)).orElse(false));
    }

    public static boolean positive(float amount) { return Float.isFinite(amount) && amount > 0; }

    public static void register() {
        // Check both the original input and the output of multipliers, then armor/absorption modifiers.
        var bus = NeoForge.EVENT_BUS;
        PackCombat.register();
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
