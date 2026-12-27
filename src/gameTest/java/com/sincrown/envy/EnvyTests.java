package com.sincrown.envy;

import static com.sincrown.envy.EnvyState.*;
import static com.sincrown.registry.EnvyItems.*;
import static com.sincrown.sin.SinType.ENVY;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.network.EnvyHudPayload;
import com.sincrown.registry.ModBlocks;
import com.sincrown.sin.SinEngine;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class EnvyTests {
    // NeoForge's FakePlayer is invulnerable and its network handler discards teleports.
    private static final class Traveler extends FakePlayer {
        float burn;
        Traveler(GameTestHelper t, String name) { super(t.getLevel(), new GameProfile(UUID.randomUUID(), name)); }
        @Override public boolean isInvulnerableTo(DamageSource source) {
            // FakePlayer never ticks down the server's spawn protection. Allow one armour-bypassing probe.
            return !source.is(net.minecraft.world.damagesource.DamageTypes.FELL_OUT_OF_WORLD);
        }
        @Override public boolean hurt(DamageSource src,float amount) {
            if (src.is(EnvyCombat.SHADOW) && src.getEntity()==null) burn += amount;
            return super.hurt(src,amount);
        }
        @Override public void teleportTo(double x,double y,double z) { setPos(x,y,z); }
    }
    private static FakePlayer pilgrim(GameTestHelper test, String name, String... skills) {
        var p = new Traveler(test,name);
        p.setPos(test.absolutePos(new BlockPos(1, 6, 1)).getBottomCenter());
        SinEngine.select(p, ENVY);
        SinEngine.karma(p, ENVY, 1100, false);
        SinEngine.unlock(p, ENVY, "envy_awakening");
        SinEngine.unlock(p, ENVY, "peering_eye");
        for (var skill : skills) test.assertTrue(SinEngine.unlock(p, ENVY, skill), "failed to learn "+skill);
        return p;
    }

    @GameTest(template = "bastion/mobs/empty", batch = "envy_essence", timeoutTicks = 260)
    public static void absorptionAndExpiry(GameTestHelper t) {
        var level = t.getLevel();
        var p = pilgrim(t, "SinEssence", "pilfer_boon");
        var target = EntityType.HUSK.create(level);
        target.setPos(p.position().add(0,0,2));
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
        target.setHealth(40);
        target.getAttribute(Attributes.ARMOR).setBaseValue(12);
        target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(8);
        target.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 300));
        level.addNewPlayer(p);
        level.addFreshEntity(target);
        p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 600));
        double scale = com.sincrown.sin.KarmaScaling.primary(p, ENVY);
        t.assertTrue(SinEngine.cast(p,3) && !SinEngine.cast(p,3) && p.hasEffect(MobEffects.MOVEMENT_SPEED)
                && Math.abs(p.getAbsorptionAmount()-(4+6*scale))<.001 && Math.abs(target.getMaxHealth()-(40-6*scale))<.001, "Z must steal stats alongside a boon: "+p.getAbsorptionAmount()+"/"+target.getMaxHealth());
        p.hurt(p.damageSources().fellOutOfWorld(),2);
        t.assertTrue(p.getHealth()==20 && Math.abs(p.getAbsorptionAmount()-(2+6*scale))<.001, "expected 20 red, "+(2+6*scale)+" absorption; found "
                +p.getHealth()+", "+p.getAbsorptionAmount()+", immunity="+p.invulnerableTime);
        t.runAfterDelay(8, () -> {
            var packet = of(p).lastHud;
            var bytes = Unpooled.buffer();
            try {
                EnvyHudPayload.CODEC.encode(bytes,packet);
                var synced = EnvyHudPayload.CODEC.decode(bytes).essence();
                t.assertTrue(Math.abs(synced.attack()-4*scale)<.001 && Math.abs(synced.armor()-4*scale)<.001
                        && Math.abs(synced.toughness()-2.8*scale)<.001 && Math.abs(synced.absorption()-(6*scale-2))<.001
                        && synced.until()>EnvyCombat.now(p), "HUD does not show the actual remaining essence: "
                        +synced.attack()+"/"+synced.armor()+"/"+synced.toughness()+"/"+synced.absorption());
            } finally { bytes.release(); }
        });
        t.runAfterDelay(244, () -> {
            try {
                t.assertTrue(p.getHealth()==20 && p.getMaxHealth()==20 && p.getAbsorptionAmount()==4
                        && p.getArmorValue()==0 && p.getAttributeValue(Attributes.ATTACK_DAMAGE)==1
                        && p.getAttributeValue(Attributes.ARMOR_TOUGHNESS)==0 && of(p).essence==null,
                        "expiration removed unrelated absorption or left stats behind");
                t.assertTrue(target.getMaxHealth()==40 && target.getArmorValue()==12 && target.getHealth()>0 && target.getHealth()<40
                        && target.getAttributeValue(Attributes.ARMOR_TOUGHNESS)==8, "victim did not recover after 10s + 2s pressure: "+target.getHealth());
            } finally {
                level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
                target.discard();
            }
            t.succeed();
        });
    }

    private static void strike(FakePlayer p, LivingEntity target, int amount) {
        target.invulnerableTime = 0;
        target.hurt(p.damageSources().playerAttack(p), amount);
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void sharedEssence(GameTestHelper t) {
        var first = pilgrim(t, "FirstThief");
        var second = pilgrim(t, "NextThief");
        var guard = MirrorMob.SENTINEL.get().create(t.getLevel());
        guard.setPos(first.position().add(2,0,0));
        try {
            CuriosApi.getCuriosInventory(second).orElseThrow().setEquippedCurio("sin_relic",0,new ItemStack(MASK.get()));
            double s1 = com.sincrown.sin.KarmaScaling.primary(first, ENVY);
            double s2 = com.sincrown.sin.KarmaScaling.primary(second, ENVY);
            EnvyBenefits.drain(first,guard,false,true);
            t.assertTrue(Math.abs(first.getAttributeValue(Attributes.ARMOR)-4*s1)<.001 && Math.abs(first.getAttributeValue(Attributes.ARMOR_TOUGHNESS)-1.4*s1)<.001
                    && Math.abs(first.getAttributeValue(Attributes.ATTACK_DAMAGE)-(1+4.5*s1))<.001
                    && Math.abs(first.getAbsorptionAmount()-18*s1)<.001 && first.getMaxHealth()==20, "wrong passive stat transfer: "
                    +first.getAttributeValue(Attributes.ARMOR)+"/"+first.getAttributeValue(Attributes.ARMOR_TOUGHNESS)+"/"+first.getAttributeValue(Attributes.ATTACK_DAMAGE)+"/"+first.getAbsorptionAmount());
            t.assertTrue(Math.abs(guard.getAttributeValue(Attributes.ARMOR)-(12-4*s1))<.001 && Math.abs(guard.getAttributeValue(Attributes.ARMOR_TOUGHNESS)-(4-1.4*s1))<.001
                    && Math.abs(guard.getAttributeValue(Attributes.ATTACK_DAMAGE)-(11.2-4.5*s1))<.001
                    && Math.abs(guard.getMaxHealth()-(115-18*s1))<.001 && guard.getHealth()==guard.getMaxHealth(), "mob did not lose the borrowed stats: "
                    +guard.getAttributeValue(Attributes.ARMOR)+"/"+guard.getAttributeValue(Attributes.ARMOR_TOUGHNESS)+"/"+guard.getAttributeValue(Attributes.ATTACK_DAMAGE)+"/"+guard.getMaxHealth());
            EnvyBenefits.pilfer(second,guard);
            t.assertTrue(Math.abs(second.getAttributeValue(Attributes.ARMOR)-5*s2)<.001 && Math.abs(second.getAbsorptionAmount()-25*s2)<.001
                    && Math.abs(second.getAttributeValue(Attributes.ATTACK_DAMAGE)-(1+5.6*s2))<.001
                    && Math.abs(second.getAttributeValue(Attributes.ARMOR_TOUGHNESS)-1.8*s2)<.001, "masked ally borrowed already-drained stats: "
                    +second.getAttributeValue(Attributes.ARMOR)+"/"+second.getAbsorptionAmount()+"/"+second.getAttributeValue(Attributes.ATTACK_DAMAGE)+"/"+second.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
            t.assertTrue(Math.abs(guard.getAttributeValue(Attributes.ARMOR)-(12-5*s2))<.001 && Math.abs(guard.getMaxHealth()-(115-25*s2))<.001
                    && Math.abs(first.getAttributeValue(Attributes.ARMOR)-4*s1)<.001,
                    "co-op drain stacked or erased the first thief's buff: "+guard.getAttributeValue(Attributes.ARMOR)+"/"+guard.getMaxHealth()+"/"+first.getAttributeValue(Attributes.ARMOR));
            guard.setHealth(guard.getHealth()-6);
            float after = guard.getHealth();
            // A stronger refresh below the HP ceiling displaces no additional health.
            double displaced = 25 * s2;
            double refreshed = 25 * com.sincrown.sin.KarmaScaling.primary(second, ENVY);
            EnvyEssence.take(second,guard,EnvyEssence.Trigger.PILFER);
            t.assertTrue(guard.getHealth()==after && Math.abs(second.getAbsorptionAmount()-refreshed)<.001,
                    "refreshing the same target healed it or stacked gold hearts: "+second.getAbsorptionAmount()+" vs "+refreshed);
            EnvyBenefits.clear(second);
            t.assertTrue(Math.abs(guard.getAttributeValue(Attributes.ARMOR)-(12-4*s1))<.001 && Math.abs(guard.getMaxHealth()-(115-18*s1))<.001
                    && Math.abs(guard.getHealth()-(after+refreshed-18*s1))<.001,
                    "stronger thief leaving did not restore the weaker drain: "+guard.getArmorValue()+"/"+guard.getMaxHealth()+"/"+guard.getHealth()+" after "+after+" life "+refreshed);
            EnvyBenefits.clear(first);
            t.assertTrue(guard.getMaxHealth()==115 && guard.getArmorValue()==12
                    && Math.abs(guard.getAttributeValue(Attributes.ATTACK_DAMAGE)-11.2)<.001
                    && Math.abs(guard.getHealth()-(after+displaced))<.001, "drain restored actual combat damage: "+guard.getHealth());
        } finally { first.discard(); second.discard(); guard.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void essenceRewards(GameTestHelper t) {
        var p = pilgrim(t,"SinKarma","pilfer_boon","strip_armor");
        var guard = MirrorMob.SENTINEL.get().create(t.getLevel());
        guard.setPos(p.position().add(0,0,2));
        try {
            double scale = com.sincrown.sin.KarmaScaling.primary(p, ENVY);
            strike(p,guard,2);
            t.assertTrue(Math.abs(guard.getAttributeValue(Attributes.ARMOR)-(12-4*scale-2))<.001 && Math.abs(p.getAttributeValue(Attributes.ARMOR)-4*scale)<.001
                    && Math.abs(guard.getMaxHealth()-(115-18*scale))<.001,
                    "passive strike did not combine essence and armour strip: "+guard.getAttributeValue(Attributes.ARMOR)+"/"+p.getAttributeValue(Attributes.ARMOR)+"/"+guard.getMaxHealth());
            int before = p.getData(SinData.PLAYER).paths().get(ENVY).karma();
            strike(p,guard,1000);
            int reward = p.getData(SinData.PLAYER).paths().get(ENVY).karma() - before;
            t.assertTrue(reward==90, "theft reduced the tier I Sentinel's full karma reward: "+reward);
        } finally { p.discard(); guard.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void bossEssence(GameTestHelper t) {
        var p = pilgrim(t,"SinGuard","pilfer_boon");
        var boss = MirrorMob.FACELESS.get().create(t.getLevel());
        var mob = MirrorMob.SENTINEL.get().create(t.getLevel());
        try {
            boss.setPos(p.position().add(0,0,2));
            mob.setPos(p.position().add(0,0,3));
            EnvyBenefits.pilfer(p,mob);
            double scale = com.sincrown.sin.KarmaScaling.primary(p, ENVY);
            EnvyBenefits.mimic(p,boss);
            EnvyBenefits.pilfer(p,mob);
            t.assertTrue(mob.getMaxHealth()==115 && mob.getArmorValue()==12 && boss.getMaxHealth()==680
                    && boss.getArmorValue()==14 && boss.getAttributeValue(Attributes.ATTACK_DAMAGE)==13
                    && boss.getAttributeValue(Attributes.ARMOR_TOUGHNESS)==10, "boss debuff or stale mob drain");
            float expectedArmor = (float)(Math.min(22, Math.round(14*.60)) * scale);
            float expectedTough = (float)(Math.min(12, Math.round(10*.60*10)/10.0) * scale);
            float guardCap = 63 + com.sincrown.data.SinWorldData.get(p.server).tier();
            float expectedAbs = (float)(guardCap * scale);
            t.assertTrue(of(p).ultimate==EnvyCombat.now(p)+240 && Math.abs(p.getAttributeValue(Attributes.ARMOR)-expectedArmor)<.001
                    && Math.abs(p.getAttributeValue(Attributes.ARMOR_TOUGHNESS)-expectedTough)<.001 && Math.abs(p.getAbsorptionAmount()-expectedAbs)<.001
                    && p.getMaxHealth()==20, "capped Mimicry was overwritten by an ordinary cast: "+p.getAttributeValue(Attributes.ARMOR)+" / "+p.getAbsorptionAmount()+" / "+p.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
            meter(p).danger = EnvyCombat.now(p);
            EnvyBenefits.expire(p);
            t.assertTrue(Math.abs(p.getAbsorptionAmount()-expectedAbs)<.001 && Math.abs(p.getAttributeValue(Attributes.ARMOR)-expectedArmor)<.001 && of(p).ultimate>EnvyCombat.now(p)
                    && of(p).essence!=null && ((Traveler)p).burn==3, "backlash purged borrowed boss stats");
        } finally { p.discard(); boss.discard(); mob.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void migration(GameTestHelper t) {
        var d = SinData.empty().select(ENVY).grant(ENVY);
        var json = SinData.CODEC.encodeStart(JsonOps.INSTANCE,d).getOrThrow().getAsJsonObject();
        json.remove("envy_cleared");
        var old = new PathProgress(300, 1, 4, Map.of("mirror_ward",1,"silver_echo",2),
                Map.of("silver_echo",50L), Map.of("1","mirror_ward"));
        json.getAsJsonObject("paths").add("envy", PathProgress.CODEC.encodeStart(JsonOps.INSTANCE, old).getOrThrow());
        var migrated = SinData.CODEC.parse(JsonOps.INSTANCE,json).getOrThrow();
        var path = migrated.paths().get(ENVY);
        t.assertTrue(path.points()==4 && path.activeSlots().isEmpty() && path.unlocked().isEmpty()
                && path.karma()==300 && path.cooldowns().equals(old.cooldowns()) && path.migrateEnvy().equals(path)
                && migrated.marks().contains(ENVY) && !migrated.envyCleared(), "migration lost data or duplicated refunds");
        var m = new Meter(0,0,0,Map.of());
        for (int i=0; i<10; i++) t.assertTrue(m.diminish("a",100,0)==Math.max(10,100-20*i),"decay");
        t.assertTrue(m.diminish("b",100,0)==100 && m.diminish("a",100,1000)==100,"recovery");
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void overload(GameTestHelper t) {
        var p = pilgrim(t, "SinBurn", "pilfer_boon", "strip_armor", "misfortune");
        var victim = MirrorMob.BOSS.get().create(t.getLevel());
        victim.setPos(p.position().add(2,0,0));
        try {
            p.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 600));
            victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 300));
            EnvyBenefits.pilfer(p,victim);
            t.assertTrue(!victim.hasEffect(MobEffects.MOVEMENT_SPEED) && p.hasEffect(MobEffects.MOVEMENT_SPEED),
                    "positive transfer");
            EnvyBenefits.pilfer(p,victim);
            t.assertTrue(p.getAbsorptionAmount()>0 && p.getAttributeValue(Attributes.ATTACK_DAMAGE)>1,"forged essence");
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,200));
            EnvyBenefits.transfer(p,victim);
            t.assertTrue(!p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && victim.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"transfer");
            for (int i=0; i<7; i++) EnvyBenefits.strip(p,victim);
            t.assertTrue(victim.getArmorValue()==0 && meter(p).heat==100 && meter(p).danger==EnvyCombat.now(p)+120,"strip/overload");
            meter(p).danger = EnvyCombat.now(p);
            EnvyBenefits.expire(p);
            t.assertTrue(((Traveler)p).burn==3 && p.getAbsorptionAmount()>0 && p.hasEffect(MobEffects.MOVEMENT_SPEED)
                    && p.hasEffect(MobEffects.NIGHT_VISION) && meter(p).heat==0,"backlash or unrelated buff lost");
        } finally { p.discard(); victim.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "envy_phantom", timeoutTicks = 240)
    public static void phantom(GameTestHelper t) {
        var level = t.getLevel();
        var p = pilgrim(t,"SinPhantom","envy_phantom","rivalry","last_reflection");
        var start = p.position();
        p.setYRot(0);
        var floor = p.blockPosition().below();
        level.addNewPlayer(p);
        for (int i=0; i<=4; i++) level.setBlockAndUpdate(floor.south(i),Blocks.STONE.defaultBlockState());
        t.assertTrue(SinEngine.cast(p,2) && !SinEngine.cast(p,2),"mirror summon or swap lock");
        var mirror = (ShadowMirror)level.getEntity(of(p).mirror);
        var dest = mirror.position();
        var target = EntityType.HUSK.create(level);
        target.setPos(start.add(0, 0, 1));
        // Measure only the echo queued by this call, independent of the fake player's tick order.
        var slashes = new java.util.LinkedHashMap<Long, Integer>();
        Runnable trySlash = () -> {
            int before = of(p).echoes.size();
            mirror.slash(target);
            slashes.put(EnvyCombat.now(p), of(p).echoes.size() - before);
        };
        var cooldown = p.getData(SinData.PLAYER).paths().get(ENVY).cooldowns().get("envy_phantom");
        t.runAfterDelay(8, () -> {
            var barrier = BlockPos.containing(dest).above();
            level.setBlockAndUpdate(barrier,Blocks.STONE.defaultBlockState());
            t.assertTrue(!SinEngine.cast(p,2),"unsafe swap");
            level.removeBlock(barrier,false);
            meter(p).heat = 100;
            meter(p).danger = level.getGameTime()+100;
            t.assertTrue(SinEngine.cast(p,2) && p.position().distanceTo(dest)<.1 && mirror.position().distanceTo(start)<.1
                    && meter(p).heat==0 && !SinEngine.cast(p,2),"swap/vent/recast");
            trySlash.run();
        });
        // GameTest schedules by Runnable identity; each tick needs its own callback.
        t.runAfterDelay(27, () -> trySlash.run());
        t.runAfterDelay(28, () -> trySlash.run());
        t.runAfterDelay(165, () -> {
            try {
                long first = slashes.firstEntry().getKey();
                t.assertTrue(slashes.equals(java.util.Map.of(first,1,first+19,0,first+20,1)), "mirror slashes at 0/19/20 ticks: " + slashes);
                t.assertTrue(mirror.isRemoved() && !EnvyCombat.hasMirror(p) && !SinEngine.cast(p,2)
                        && p.getData(SinData.PLAYER).paths().get(ENVY).cooldowns().get("envy_phantom")==cooldown-100,
                        "8s expiry/refund");
            } finally {
                target.discard();
                level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
                mirror.discard();
                for (int i=0; i<=4; i++) level.removeBlock(floor.south(i),false);
            }
            t.succeed();
        });
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void cooperation(GameTestHelper t) {
        var level = t.getLevel();
        var p = pilgrim(t,"SinRival","envy_phantom","rivalry");
        var ally = pilgrim(t,"SinEdge");
        var target = EntityType.RAVAGER.create(level);
        try {
            level.addNewPlayer(p);
            level.addNewPlayer(ally);
            target.setPos(p.position().add(2,0,0));
            var inv = CuriosApi.getCuriosInventory(p).orElseThrow();
            inv.setEquippedCurio("sin_relic",0,new ItemStack(MASK.get()));
            inv.setEquippedCurio("sin_mark",0,new ItemStack(MARK.get()));
            t.assertTrue(equipped(p,MASK) && equipped(p,MARK),"Curios equipment");
            var slots = CuriosApi.getItemStackSlots(new ItemStack(MASK.get()),p);
            t.assertTrue(slots.containsKey("sin_relic") && !slots.containsKey("sin_mark")
                    && CuriosApi.getItemStackSlots(new ItemStack(MARK.get()),p).containsKey("sin_mark"),"Curios slot tags");
            ally.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_SWORD));
            strike(ally,target,5);
            strike(p,target,5);
            t.assertTrue(of(p).copyUntil==level.getGameTime()+240 && p.getAttributeValue(Attributes.ATTACK_DAMAGE)>4
                    && Math.abs(ally.getAttributeValue(Attributes.ATTACK_SPEED)-4.6)<.01,"flank did not share attack/edge");
            t.assertTrue(meter(p).authority==level.getGameTime()+360 && p.getAbsorptionAmount()>=4,"authority cooldown");
            float shield = p.getAbsorptionAmount();
            strike(p,target,5);
            t.assertTrue(p.getAbsorptionAmount()==shield,"18s cooldown bypass");
            EnvyBenefits.clear(p);
            EnvyBenefits.clear(ally);
            t.assertTrue(p.getAttributeValue(Attributes.ATTACK_DAMAGE)==1 && ally.getAttributeValue(Attributes.ATTACK_SPEED)==4,
                    "transient buffs left behind");
        } finally {
            level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(ally,Entity.RemovalReason.DISCARDED);
            target.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void smithing(GameTestHelper t) {
        var level = t.getLevel();
        var blade = new ItemStack(Items.DIAMOND_SWORD);
        blade.set(DataComponents.CUSTOM_NAME,Component.literal("Inheritance"));
        var forge = new SmithingRecipeInput(new ItemStack(SHARD.get()),blade,new ItemStack(Items.AMETHYST_SHARD));
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING,forge,level).orElseThrow();
        var sword = recipe.value().assemble(forge,level.registryAccess());
        t.assertTrue(sword.is(BLADE.get()) && sword.is(net.minecraft.tags.ItemTags.SWORDS)
                && sword.get(ENERGY.get())==0 && blade.getHoverName().equals(sword.getHoverName()),
                "forged blade lost components");
        sword.set(ENERGY.get(),45);
        var charge = new SmithingRecipeInput(new ItemStack(CORE.get()),sword,new ItemStack(SHARD.get()));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING,charge,level).orElseThrow().value()
                .assemble(charge,level.registryAccess());
        var restored = ItemStack.parseOptional(level.registryAccess(),(net.minecraft.nbt.CompoundTag)result.save(level.registryAccess()));
        t.assertTrue(restored.get(ENERGY.get())==100 && restored.getHoverName().equals(blade.getHoverName()),
                "reforged energy or name lost on save");
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void authority(GameTestHelper t) {
        var p = pilgrim(t,"SinSeal");
        var enemy = EntityType.RAVAGER.create(t.getLevel());
        try {
            enemy.setPos(p.position().add(0,0,2));
            p.setData(SinData.PLAYER,SinData.empty().select(com.sincrown.sin.SinType.GREED));
            var inv = CuriosApi.getCuriosInventory(p).orElseThrow();
            inv.setEquippedCurio("sin_mark",0,new ItemStack(MARK.get()));
            enemy.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(20);
            enemy.setAbsorptionAmount(20);
            strike(p,enemy,5);
            t.assertTrue(Math.abs(enemy.getAbsorptionAmount()-12.4)<.01 && p.getAbsorptionAmount()==2
                    && meter(p).heat==0,"cross-path 12% elite bonus or shield siphon");
            strike(p,enemy,5);
            t.assertTrue(p.getAbsorptionAmount()==2,"duplicate shield theft");
        } finally { p.discard(); enemy.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void bounty(GameTestHelper t) {
        var p = pilgrim(t,"SinBounty");
        try {
            int previous = 1100;
            for (int i=0;i<2;i++) {
                var mob=EntityType.RAVAGER.create(t.getLevel());
                mob.setPos(p.position().add(2,0,0));
                of(p).bounty=mob.getUUID();
                of(p).bountyUntil=EnvyCombat.now(p)+(i==0?1:0);
                strike(p,mob,500);
                int karma=p.getData(SinData.PLAYER).paths().get(ENVY).karma();
                t.assertTrue(karma-previous==(i==0 ? 140 : 90),"capped elite, +50 bounty or deadline");
                previous=karma;
                mob.discard();
            }
        } finally {p.discard();}
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "envy_mimicry")
    public static void mimicry(GameTestHelper t) {
        var p=pilgrim(t,"SinMimic","pilfer_boon","strip_armor","misfortune","hatred","chain_shatter",
                "catharsis","envy_phantom","rivalry","last_reflection");
        var level=t.getLevel();
        var boss=MirrorMob.BOSS.get().create(level);
        var near=EntityType.HUSK.create(level);
        level.addNewPlayer(p);
        boss.setPos(p.position().add(3,0,0));
        near.setPos(p.position().add(1,0,2));
        for (Mob mob : List.of(boss,near)) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
            mob.setNoGravity(true);
            level.addFreshEntity(mob);
        }
        SinEngine.update(p,SinData::defeatEnvy);
        t.assertTrue(SinEngine.unlock(p,ENVY,"omniscient_mimicry") && SinEngine.cast(p,4)
                && of(p).ultimate==EnvyCombat.now(p)+240 && boss.getHealth()<380
                && p.getArmorValue()>6 && p.getAttributeValue(Attributes.ATTACK_DAMAGE)>4,"strongest essence");
        strike(p,boss,6);
        float initial=boss.getHealth();
        t.runAfterDelay(8, () -> {
            try {
                t.assertTrue(boss.getHealth()<=initial-4 && near.getHealth()<near.getMaxHealth() && stacks(p,near)==1
                        && stacks(p,boss)==1 && of(p).echoes.isEmpty(),"double slash, splash or recursive proc: "
                        + initial+" -> "+boss.getHealth()+", near "+near.getHealth()+", marks "+stacks(p,boss)
                        +"/"+stacks(p,near)+", queue "+of(p).echoes);
            } finally {
                level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
                boss.discard();near.discard();
            }
            t.succeed();
        });
    }

    @GameTest(template = "bastion/mobs/empty", batch = "envy_shatter")
    public static void blade(GameTestHelper t) {
        var level = t.getLevel();
        var p = pilgrim(t,"SinBlade","hatred","chain_shatter","catharsis");
        var ally = pilgrim(t,"SinFriend");
        var victim = EntityType.RAVAGER.create(level);
        var near = EntityType.HUSK.create(level);
        var far = EntityType.HUSK.create(level);
        try {
            victim.setPos(p.position().add(2,0,0));
            near.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            near.setHealth(100);
            near.setPos(victim.position().add(0,0,2));
            far.setPos(victim.position().add(0,0,6));
            for (Mob m : List.of(victim, near, far)) level.addFreshEntity(m);
            var stack = new ItemStack(BLADE.get());
            p.setItemInHand(InteractionHand.MAIN_HAND,stack);
            for (int i=0; i<6; i++) strike(p,victim,2);
            t.assertTrue(stacks(p,victim)==5 && stacks(ally,victim)==0,"ownership/cap");
            p.setHealth(10);
            meter(p).heat=100;
            meter(p).danger=EnvyCombat.now(p)+100;
            t.assertTrue(EnvyCombat.blade(p,stack) && !EnvyCombat.blade(p,stack),"blade cooldown");
            t.assertTrue(stacks(p,victim)==0 && stacks(p,near)==1 && stacks(p,far)==0
                    && near.getHealth()<near.getMaxHealth() && far.getHealth()==far.getMaxHealth(),"refraction radius");
            t.assertTrue(meter(p).heat==0 && p.getHealth()==15 && stack.copy().get(ENERGY.get())==25,"vent/energy/healing");
            t.assertTrue(SinEngine.cast(p,1) && !SinEngine.cast(p,1),"shatter cooldown");
        } finally {
            for (var e : List.of(p,ally,victim,near,far)) e.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "envy_breach")
    public static void breach(GameTestHelper t) {
        var level = t.getLevel();
        var core = t.absolutePos(new BlockPos(1,9,1));
        var p = pilgrim(t,"SinHost");
        var ally = pilgrim(t,"SinPartner");
        var area = new AABB(core).inflate(4);
        try {
            level.addNewPlayer(p);
            level.addNewPlayer(ally);
            p.setPos(core.getCenter().add(2,0,0));
            ally.setPos(core.getCenter().add(-2,0,0));
            level.setBlockAndUpdate(core,ModBlocks.ALTAR.get().defaultBlockState());
            for (var dir : Direction.Plane.HORIZONTAL)
                level.setBlockAndUpdate(core.relative(dir,2),ModBlocks.PEDESTAL.get().defaultBlockState());
            var crystal = new ItemStack(Items.AMETHYST_SHARD);
            RiftEnemy.summon(p,core,crystal);
            var mob = level.getEntitiesOfClass(RiftEnemy.class,area).getFirst();
            t.assertTrue(crystal.isEmpty() && mob.getType()==MirrorMob.WISP.get(),"ritual cost");
            strike(p,mob,500);
            t.assertTrue(!level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, area,
                    drop -> drop.getItem().is(SHARD.get())).isEmpty(),"missing Rift crafting material");
            mob.discard();
            var shards = new ItemStack(SHARD.get(),4);
            RiftEnemy.summon(p,core,shards);
            var boss = level.getEntitiesOfClass(RiftEnemy.class,area,Entity::isAlive).getFirst();
            float health = boss.getMaxHealth();
            strike(p,boss,10);
            strike(ally,boss,10);
            t.assertTrue(shards.isEmpty() && boss.getMaxHealth()>health
                    && boss.getType().is(net.neoforged.neoforge.common.Tags.EntityTypes.BOSSES),"party scaling/boss tag");
            strike(p,boss,1000);
            for (var player : List.of(p,ally)) {
                t.assertTrue(player.getData(SinData.PLAYER).envyCleared() && player.getInventory().countItem(MARK.get())==1
                        && player.getInventory().countItem(CORE.get())==1,"independent rewards");
            }
            for (String key : List.of("shardblade_of_envy","mask_of_hollow_envy"))
                t.assertTrue(level.getRecipeManager().byKey(SinCrown.id(key)).isPresent(),"missing craft "+key);
        } finally {
            level.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(ally, Entity.RemovalReason.DISCARDED);
            level.getEntitiesOfClass(RiftEnemy.class,area).forEach(Entity::discard);
            level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,area).forEach(Entity::discard);
            for (var dir : Direction.Plane.HORIZONTAL) level.removeBlock(core.relative(dir,2),false);
            level.removeBlock(core,false);
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="pressure")
    public static void pressureFloorAndArmorGap(GameTestHelper t) {
        var p = pilgrim(t, "Pressure");
        var boss = MirrorMob.FACELESS.get().create(t.getLevel());
        var husk = EntityType.HUSK.create(t.getLevel());
        try {
            double scale = com.sincrown.sin.KarmaScaling.primary(p, ENVY);
            t.assertTrue(Math.abs(EnvyCombat.pressure(p, boss) - .60f * scale) < .001 && Math.abs(EnvyCombat.guard(p, boss) - .28f * com.sincrown.sin.KarmaScaling.defense(p, ENVY)) < .001,
                    "full pressure and guard: "+EnvyCombat.pressure(p, boss)+"/"+EnvyCombat.guard(p, boss));
            p.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            p.getAttribute(Attributes.ARMOR).setBaseValue(20);
            double defScale = com.sincrown.sin.KarmaScaling.defense(p, ENVY);
            t.assertTrue(Math.abs(EnvyCombat.pressure(p, boss) - .25f * scale) < .001 && Math.abs(EnvyCombat.guard(p, boss) - .12f * defScale) < .001, "boss floor: "+EnvyCombat.pressure(p, boss)+"/"+EnvyCombat.guard(p, boss));
            t.assertTrue(EnvyCombat.pressure(p, husk) == 0 && EnvyCombat.guard(p, husk) == 0, "weaker enemy penalty");
            husk.getAttribute(Attributes.ARMOR).setBaseValue(24);
            t.assertTrue(EnvyCombat.stronger(p, husk) && EnvyCombat.pressure(p, husk) > 0, "armor-only pressure");
        } finally { p.discard(); boss.discard(); husk.discard(); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="capped_echo")
    public static void rangedEchoBudget(GameTestHelper t) {
        var p = pilgrim(t, "TwinEcho");
        var level = t.getLevel();
        var mob = EntityType.HUSK.create(level);
        mob.setPos(p.position().add(0,0,4));
        mob.setNoGravity(true);
        mob.setNoAi(true);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(800);
        mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        mob.setHealth(800);
        level.addFreshEntity(mob);
        level.addNewPlayer(p);
        var arrow = EntityType.ARROW.create(level);
        var s = of(p);
        s.ultimate = level.getGameTime() + 200;
        s.nextDrain = s.ultimate;
        mob.hurt(p.damageSources().arrow(arrow, p), 100);
        mob.invulnerableTime = 0;
        mob.hurt(p.damageSources().indirectMagic(arrow, p), 2);
        float hp = mob.getHealth();
        t.assertTrue(s.echoes.size() == 2 && s.nextEcho == level.getGameTime() + 8, "double trigger within eight ticks");
        t.runAfterDelay(9, () -> {
            try {
                t.assertTrue(s.echoes.isEmpty() && Math.abs(hp - mob.getHealth() - 90) < .001, "echo bonus applied twice: " + (hp-mob.getHealth()));
                mob.invulnerableTime = 0;
                float before = mob.getHealth();
                mob.hurt(p.damageSources().indirectMagic(arrow,p),10);
                t.assertTrue(s.echoes.size() == 2 && Math.abs(s.echoes.getFirst().damage() - (before-mob.getHealth())*.4) < .001, "spell echo ratio");
            } finally {
                level.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
                mob.discard(); arrow.discard();
            }
            t.succeed();
        });
    }
}
