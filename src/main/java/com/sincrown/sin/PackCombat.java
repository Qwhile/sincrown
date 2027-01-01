package com.sincrown.sin;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Pack-only PvE rules. Never re-enter hurt or grant dimension clears. */
final class PackCombat {
    private static final TagKey<EntityType<?>> QUARRY = TagKey.create(Registries.ENTITY_TYPE, SinCrown.id("expedition_bosses"));
    private static final TagKey<Item> WEAPONS = TagKey.create(Registries.ITEM, SinCrown.id("crown_weapons"));
    private static final String WINDOW = "sincrown.pack_follow_until";

    static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, PackCombat::attack);
        NeoForge.EVENT_BUS.addListener(PackCombat::drops);
    }

    static void arm(ServerPlayer p) {
        Expedition.record(p, "cast");
        if (!SinCrownConfig.CROWN_DOMINANCE.get()) return;
        Expedition.onCast(p);
        p.getPersistentData().putLong(WINDOW, p.server.overworld().getGameTime() + (Expedition.done(p, "hunt") ? 140 : 80));
    }

    private static void attack(LivingIncomingDamageEvent e) {
        var src = e.getSource();
        if (!(src.getEntity() instanceof ServerPlayer p) || !SinCrownConfig.CROWN_DOMINANCE.get()
                || !SinDamage.positive(e.getAmount()) || src.is(DamageTypes.THORNS)
                || !(e.getEntity() instanceof com.sincrown.TrainingDummy || SinTargets.rewards(p, e.getEntity()))
                || SinResonanceManager.settled(src)) return;
        String type = src.typeHolder().unwrapKey().map(k -> k.location().getNamespace()).orElse("minecraft");
        boolean skill = type.equals(SinCrown.MODID) || src instanceof CrossSkills.Impact
                || src instanceof SinResonanceManager.ReactionDamage;
        var weapon = src.is(DamageTypes.ARROW) ? src.getWeaponItem() : p.getMainHandItem();
        var hand = BuiltInRegistries.ITEM.getKey(weapon == null ? Items.AIR : weapon.getItem());
        boolean melee = src.getDirectEntity() == p && src.is(DamageTypes.PLAYER_ATTACK);
        boolean nativeBlade = melee && p.getMainHandItem().is(WEAPONS);
        boolean foreign = !type.equals("minecraft") || ((melee || src.is(DamageTypes.ARROW)) && !hand.getNamespace().equals("minecraft")
                && !hand.getNamespace().equals(SinCrown.MODID));
        if (!skill && !nativeBlade && !foreign) return;
        var data = p.getData(SinData.PLAYER);
        var path = data.main().orElse(null);
        boolean awake = path != null && data.hasSkill(path, path.getSerializedName() + "_awakening");
        boolean ready = awake && p.getPersistentData().getLong(WINDOW) > p.server.overworld().getGameTime();
        if (skill || nativeBlade) {
            boolean tempered = ready && (nativeBlade || src.is(com.sincrown.sloth.SlothDamage.ARROW)) && Expedition.done(p, "forge");
            if (tempered) {
                p.getPersistentData().remove(WINDOW);
                Expedition.record(p, "link");
            }
            e.setAmount(e.getAmount() * (nativeBlade ? (awake ? 2.5f : 2f) : 1.5f) + (tempered ? 10 : 0));
            return;
        }
        // A spell or foreign blade can deliver one flat follow-up, never multiply an affix proc.
        boolean follow = ready && (melee || type.equals("irons_spellbooks") && src.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile);
        if (follow) {
            p.getPersistentData().remove(WINDOW);
            Expedition.record(p, "link");
        }
        e.setAmount(Math.min(8f, e.getAmount() * .45f) + (follow ? 6f : 0));
    }

    private static void drops(LivingDropsEvent e) {
        var mob = e.getEntity();
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || !mob.getType().is(QUARRY)
                || !mob.level().getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT) || !SinTargets.rewards(p, mob)) return;
        var path = p.getData(SinData.PLAYER).main().orElse(null);
        if (path == null) return;
        Expedition.record(p, "hunt");
        String material = switch (path) {
            case ENVY -> "rift_shard";
            case GREED -> "greed_coin";
            case WRATH -> "blood_cinder";
            case GLUTTONY -> "honey_chitin";
            case SLOTH -> "slumber_crystal";
            case LUST -> "thorn_petal";
            case PRIDE -> "marble_shard";
        };
        var item = BuiltInRegistries.ITEM.get(SinCrown.id(material));
        if (item != Items.AIR) e.getDrops().add(new ItemEntity(mob.level(), mob.getX(), mob.getY(), mob.getZ(), new ItemStack(item, 2)));
    }
}
