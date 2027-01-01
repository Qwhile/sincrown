package com.sincrown.sin;

import com.mojang.authlib.GameProfile;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.registry.EnvyItems;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.*;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class PackCombatTests {
    private static float incoming(LivingEntity target, DamageSource source, float amount) {
        var damage = new DamageContainer(source, amount);
        return CommonHooks.onEntityIncomingDamage(target, damage) ? 0 : damage.getNewDamage();
    }

    @GameTest(template="bastion/mobs/empty", batch="pack_combat")
    public static void expedition(GameTestHelper t) {
        var level = t.getLevel();
        // NeoForge's FakePlayerAdvancements discards every award. Use real criteria listeners.
        var p = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PackTest")) {
            private final net.minecraft.server.PlayerAdvancements progress = new net.minecraft.server.PlayerAdvancements(
                    server.getFixerUpper(), server.getPlayerList(), server.getAdvancements(),
                    java.nio.file.Path.of("build", getUUID() + ".json"), this);
            @Override public net.minecraft.server.PlayerAdvancements getAdvancements() { return progress; }
        };
        var target = EntityType.HUSK.create(level);
        var type = ResourceKey.create(Registries.DAMAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath("irons_spellbooks", "sincrown_test_bolt"));
        var spell = new DamageSource(level.registryAccess().holderOrThrow(type), EntityType.ARROW.create(level), p);
        var mode = SinCrownConfig.CROWN_DOMINANCE;
        boolean before = mode.get();
        try {
            mode.set(false);
            t.assertTrue(incoming(target,spell,100)==100,"standalone damage changed");
            mode.set(true);
            p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(EnvyItems.BLADE.get()));
            var melee = p.damageSources().playerAttack(p);
            t.assertTrue(incoming(target,melee,10)==20,"unawakened blade");
            t.assertTrue(SinEngine.select(p,SinType.ENVY) && SinEngine.unlock(p,SinType.ENVY,"envy_awakening"),"awakening");
            t.assertTrue(incoming(target,melee,10)>=25,"awakened blade");
            t.assertTrue(incoming(target,spell,100)==8,"foreign burst cap");
            PackCombat.arm(p);
            t.assertTrue(incoming(target,spell,100)==14 && incoming(target,spell,100)==8,"single follow-up");
            var drops = new java.util.ArrayList<net.minecraft.world.entity.item.ItemEntity>();
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(
                    EntityType.RAVAGER.create(level), melee, drops, true));
            t.assertTrue(drops.size()==1 && drops.getFirst().getItem().getCount()==2 &&
                    net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(drops.getFirst().getItem().getItem())
                            .equals(com.sincrown.SinCrown.id("rift_shard")), "wrong expedition loot");
            // Run with the optional pack data on the GameTest resource path.
            if (level.getServer().getAdvancements().get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sincrown_pack", "choose")) != null) {
                Expedition.sync(p);
                for (String name : java.util.List.of("choose", "awaken", "cast", "link", "hunt"))
                    t.assertTrue(Expedition.done(p, name), "missing expedition progress: " + name);
                for (String name : java.util.List.of("forge", "provision")) {
                    t.assertTrue(!Expedition.done(p, name), "unexpected craft credit");
                    net.minecraft.advancements.CriteriaTriggers.RECIPE_CRAFTED.trigger(p, ResourceLocation.fromNamespaceAndPath(
                            "sincrown_pack", name.equals("forge") ? "forge_shardblade_of_envy" : "field_lights"), java.util.List.of());
                    t.assertTrue(Expedition.done(p, name), "craft not detected: " + name);
                }
                PackCombat.arm(p);
                t.assertTrue(p.hasEffect(net.minecraft.world.effect.MobEffects.MOVEMENT_SPEED), "no provision buff");
                t.assertTrue(p.getPersistentData().getLong("sincrown.pack_follow_until") - p.server.overworld().getGameTime() == 140, "hunt duration");
                float first = incoming(target,melee,10);
                t.assertTrue(first - incoming(target,melee,10) == 10, "forge bonus must be consumed once");
            }
        } finally { mode.set(before); p.getAdvancements().stopListening(); }
        t.succeed();
    }
}
