package com.sincrown.envy;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.WrathItems;
import com.sincrown.fissure.FissureMob;
import com.sincrown.banquet.BanquetMob;
import com.sincrown.gluttony.*;
import com.sincrown.wrath.WrathState;
import com.sincrown.data.SinData;
import com.sincrown.greed.*;
import com.sincrown.network.EnvyHudPayload;
import com.sincrown.network.PlayerStatsHudPayload;
import static com.sincrown.network.PlayerStatsHudPayload.Field.*;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.GreedItems;
import com.sincrown.sin.*;
import com.sincrown.treasury.*;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.envy.EnvyState.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class CrossPathTests {
    private static boolean near(double value, double expected) { return Math.abs(value-expected)<.001; }

    private static final class Duelist extends FakePlayer {
        Duelist(ServerLevel level,String name) {
            super(level,new GameProfile(UUID.randomUUID(),name));
        }
        // FakePlayer normally vetoes all PvP, even on a PvP server.
        @Override public boolean canHarmPlayer(Player other) { return !isAlliedTo(other); }
    }

    private static final class Pair implements AutoCloseable {
        final Duelist envy, greed;
        final ServerLevel level;
        final boolean pvp;
        final List<Entity> spawned = new ArrayList<>();
        Pair(GameTestHelper t) {
            level=t.getLevel();
            pvp=level.getServer().isPvpAllowed();
            level.getServer().setPvpAllowed(true);
            envy=new Duelist(level,"EchoEnvy");
            greed=new Duelist(level,"EchoGreed");
            envy.setPos(t.absolutePos(new BlockPos(0,9,0)).getBottomCenter());
            greed.setPos(envy.position().add(0,0,3));
            for (var p:List.of(envy,greed)) {
                p.setNoGravity(true); p.setYRot(0); p.setXRot(0);
                level.addNewPlayer(p);
                var sin=p==envy?ENVY:GREED;
                SinEngine.select(p,sin);
                SinEngine.karma(p,sin,1100,false);
                for (String key:(p==envy?"envy_awakening peering_eye pilfer_boon envy_phantom rivalry strip_armor"
                        :"greed_awakening treasure_sense plunder_hand").split(" "))
                    t.assertTrue(SinEngine.unlock(p,sin,key),"unlock "+key);
            }
            GreedState.vault(greed).setItem(0,new ItemStack(Items.NETHERITE_BLOCK,32));
            var menu = new GreedVaultMenu(31,greed.getInventory());
            greed.containerMenu = menu;
            for (int i=0;i<5;i++) t.assertTrue(menu.clickMenuButton(greed,i*2+1),"funded row "+i);
            t.assertTrue(greed.getData(SinData.PLAYER).paths().get(GREED).karma()==1460,"30 first-time milestones");
            SinEngine.karma(greed,GREED,1100,false);
            greed.containerMenu = greed.inventoryMenu;
        }
        <T extends Mob> T spawn(EntityType<T> type) {
            var mob = type.create(level);
            mob.setPos(envy.position().add(0,0,3));
            mob.setNoAi(true); mob.setNoGravity(true); mob.setPersistenceRequired();
            level.addFreshEntity(mob); spawned.add(mob);
            return mob;
        }
        List<ItemEntity> rewards() {
            // Both players can move during the test. Ignore drops left by earlier batches.
            return level.getEntitiesOfClass(ItemEntity.class,envy.getBoundingBox().minmax(greed.getBoundingBox()).inflate(6),
                    e -> envy.getUUID().equals(e.getTarget()) || greed.getUUID().equals(e.getTarget()));
        }
        int count(Item item) {
            return rewards().stream().filter(e->e.getItem().is(item)).mapToInt(e->e.getItem().getCount()).sum();
        }
        @Override public void close() {
            level.getServer().setPvpAllowed(pvp);
            spawned.forEach(Entity::discard);
            rewards().forEach(Entity::discard);
            level.removePlayerImmediately(envy,Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(greed,Entity.RemovalReason.DISCARDED);
        }
    }

    @GameTest(template="bastion/mobs/empty",batch="live_budget")
    public static void fundedPanel(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var g = pair.greed;
            double k = KarmaScaling.primary(g, GREED);
            var start = CombatHud.snapshot(g);
            t.assertTrue(near(start.get(FUNDED),7*k) && near(start.get(ATTACK),1+7*k) && near(start.get(ARMOR),6*k)
                    && near(start.get(TOUGHNESS),2.5*k) && start.get(BUDGET)==30 && start.get(FREE)==5, "funded panel: "
                    +start.get(FUNDED)+"/"+start.get(ATTACK)+"/"+start.get(ARMOR)+"/"+start.get(TOUGHNESS));
            GreedState.bolster(g, 4, 100);
            var rush = CombatHud.snapshot(g);
            t.assertTrue(near(rush.get(WEALTH),1.3*k) && near(rush.get(ATTACK),1+7*1.3*k) && rush.get(SHIELD)==4
                    && rush.get(RUSH)==6 && CombatHud.snapshot(g).delta(rush).values().isEmpty(), "rush applied twice or idle spam");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_loan",timeoutTicks=220)
    public static void loan(GameTestHelper t) {
        var pair=new Pair(t);
        var e=pair.envy; var g=pair.greed;
        var attack = g.getAttributeValue(Attributes.ATTACK_DAMAGE);
        var hp = g.getMaxHealth();
        g.setHealth(hp);
        var before = GreedState.effective(g);
        var saved = GreedState.vault(g).plan();
        EnvyEssence.take(e,g,EnvyEssence.Trigger.PASSIVE);
        t.assertTrue(of(e).essence!=null && Arrays.equals(of(e).essence.greed, Arrays.stream(before).map(v -> v * .3).toArray()),"passive five-axis loan");
        t.assertTrue(Arrays.equals(before,GreedState.effective(g)) && saved.equals(GreedState.vault(g).plan()) && GreedState.vault(g).getItem(0).getCount()==32,
                "loan mutated funded plan or items");
        t.assertTrue(Math.abs(g.getAttributeValue(Attributes.ATTACK_SPEED)-4*1.168)<.001 && g.getMaxHealth()<hp,"drain math: "+g.getAttributeValue(Attributes.ATTACK_SPEED));
        t.runAfterDelay(5,()->{
            var packet=of(e).lastHud;
            var bytes=Unpooled.buffer();
            try {
                EnvyHudPayload.CODEC.encode(bytes,packet);
                t.assertTrue(EnvyHudPayload.CODEC.decode(bytes).greedPoints().equals(Arrays.stream(before).map(v -> v * .3).boxed().toList()),"HUD grant");
            } finally { bytes.release(); }
        });
        t.runAfterDelay(203,()->{
            try (pair) {
                t.assertTrue(of(e).essence==null && g.getAttributeValue(Attributes.ATTACK_DAMAGE)==attack
                        && g.getMaxHealth()==hp && g.getHealth()==hp && Arrays.equals(before,GreedState.effective(g)),"loan expired incorrectly");
                for (var attr:List.of(Attributes.ATTACK_DAMAGE,Attributes.MAX_HEALTH,Attributes.ARMOR,Attributes.ATTACK_SPEED,Attributes.BLOCK_BREAK_SPEED))
                    for (var stat:GreedStat.values()) t.assertTrue(!e.getAttribute(attr).hasModifier(SinCrown.id("envy_greed_stat_"+stat.key()))
                            && !g.getAttribute(attr).hasModifier(SinCrown.id("envy_greed_drain_"+stat.key())),"orphan modifier");
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_rival")
    public static void rivalry(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var g=pair.greed;
            var board=pair.level.getScoreboard(); var team=board.addPlayerTeam("treasuryEcho");
            try {
                board.addPlayerToTeam(e.getScoreboardName(),team);
                board.addPlayerToTeam(g.getScoreboardName(),team);
                var attack=g.getAttributeValue(Attributes.ATTACK_DAMAGE);
                EnvyBenefits.rival(e,g);
                t.assertTrue(!EnvyCombat.hostile(e,g) && Arrays.equals(of(e).rivalryPoints, Arrays.stream(GreedState.effective(g)).map(v -> v * .3).toArray())
                        && of(e).copyUntil==EnvyCombat.now(e)+240 && GreedState.goldShield(g)==4 && GreedState.vault(g).fever()==6
                        && attack==g.getAttributeValue(Attributes.ATTACK_DAMAGE),"ally was drained");
                t.assertTrue(SinEngine.cast(e,3) && of(e).stolenSkill.equals("plunder_hand")
                        && g.getData(SinData.PLAYER).paths().get(GREED).cooldowns().isEmpty(),"friendly copy");
            } finally { board.removePlayerTeam(team); }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_skill")
    public static void echo(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var g=pair.greed;
            long now=EnvyCombat.now(e);
            t.assertTrue(SinEngine.cast(e,3) && of(e).stolenSkill.equals("plunder_hand") && of(e).stolenSkillUntil==now+240,
                    "no player echo");
            t.assertTrue(g.getData(SinData.PLAYER).paths().get(GREED).cooldowns().getOrDefault("plunder_hand",0L)==now+40,"stall");
            g.setPos(e.position().add(5,0,0));
            var mob=pair.spawn(EntityType.RAVAGER);
            int heat=meter(e).heat;
            t.assertTrue(SinEngine.cast(e,3) && mob.getHealth()<mob.getMaxHealth()-14 && meter(e).heat==heat+15
                    && !SinEngine.cast(e,3) && of(e).stolenSkill.isEmpty() && pair.count(Items.GOLD_NUGGET)==2,"recast budget/cooldown");
            EnvyEssence.detach(g);
            t.assertTrue(of(e).essence==null && Math.abs(g.getMaxHealth()-(20+5*3*KarmaScaling.primary(g,GREED)))<.001,"target changed dimension: "+g.getMaxHealth());
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_native")
    public static void natives(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy;
            pair.greed.setPos(e.position().add(6,0,0));
            var tax=pair.spawn(TreasuryMob.TAXMAN.get());
            EnvyBenefits.pilfer(e,tax);
            t.assertTrue(Arrays.equals(of(e).essence.greed,new double[]{2,0,0,2,2}) && of(e).stolenSkill.equals("plunder_hand"),"taxman echo");
            t.assertTrue(SinEngine.cast(e,3),"plunder echo");
            CuriosApi.getCuriosInventory(e).orElseThrow().setEquippedCurio("sin_relic",0,new ItemStack(EnvyItems.MASK.get()));
            EnvyBenefits.pilfer(e,tax);
            t.assertTrue(of(e).stolenSkill.equals("hoard_vortex") && of(e).essence.greed[4]==3,"masked rotation: "+of(e).stolenSkill+" "+Arrays.toString(of(e).essence.greed));
            meter(e).heat=100; meter(e).danger=EnvyCombat.now(e)+10;
            t.assertTrue(SinEngine.cast(e,3) && meter(e).heat==0 && meter(e).danger==0,"echo vent");
            tax.discard();
            var guard=pair.spawn(TreasuryMob.WARDEN.get());
            guard.setYRot(180);
            guard.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300);
            guard.setHealth(300);
            EnvyBenefits.mimic(e,guard);
            t.assertTrue(of(e).stolenSkill.equals("midas_touch") && Arrays.equals(of(e).essence.greed,new double[]{4,4,4,0,0}),"warden echo");
            t.assertTrue(guard.broken() && guard.getArmorValue()<10,"borrowed armor did not break lock");
            EnvyBenefits.clear(e);
            t.assertTrue(of(e).stolenSkill.isEmpty() && guard.isAlive() && guard.getArmorValue()==20,"cleanup");
            var second=pair.spawn(TreasuryMob.WARDEN.get());
            for (int i=0;i<5;i++) EnvyBenefits.strip(e,second);
            t.assertTrue(second.broken() && second.getArmorValue()==10,"strip armor lock");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_resonance")
    public static void resonance(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var g=pair.greed;
            var mob=pair.spawn(EntityType.RAVAGER);
            meter(e).heat=40;
            double remaining = 100 - 24.85 * (1 + .60 * KarmaScaling.primary(e,ENVY));
            t.assertTrue(!SinResonanceManager.hit(g,mob) && SinResonanceManager.hit(e,mob),"unordered reaction");
            t.assertTrue(near(mob.getHealth(),remaining) && meter(e).heat==25 && e.getAbsorptionAmount()==4 && GreedState.goldShield(g)==4
                    && pair.count(Items.GOLD_NUGGET)==2 && pair.count(GreedItems.COIN.get())==1
                    && GreedState.vault(g).fever()==10,"full resonance");
            t.assertTrue(e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1108
                    && g.getData(SinData.PLAYER).paths().get(GREED).karma()==1100,"reaction karma before collection");
            pair.rewards().forEach(item -> item.playerTouch(g));
            t.assertTrue(g.getData(SinData.PLAYER).paths().get(GREED).karma()==1111,"nuggets and coin on pickup");
            t.assertTrue(!SinResonanceManager.hit(e,mob) && !SinResonanceManager.hit(g,mob) && near(mob.getHealth(),remaining),"reaction spam");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_marks")
    public static void marks(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var g=pair.greed;
            var mob=pair.spawn(EntityType.RAVAGER);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300); mob.setHealth(300);
            CuriosApi.getCuriosInventory(e).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(GreedItems.MARK.get()));
            double speed=e.getAttributeValue(Attributes.MOVEMENT_SPEED);
            EnvyBenefits.pilfer(e,mob);
            g.setPos(e.position().add(8,0,0));
            t.assertTrue(SinEngine.unlock(e,ENVY,"hatred") && SinEngine.unlock(e,ENVY,"chain_shatter"),"unlock shatter");
            mob.getData(TARGET).marks.put(e.getUUID(),new Mark(5,EnvyCombat.now(e)+200));
            t.assertTrue(SinEngine.cast(e,1) && stacks(e,mob)==0,"five-layer shatter");
            t.assertTrue(pair.count(Items.GOLD_NUGGET)==1 && pair.count(GreedItems.COIN.get())==1 && e.getAttributeValue(Attributes.LUCK)==1
                    && Math.abs(e.getAttributeValue(Attributes.MOVEMENT_SPEED)-speed*1.1)<.0001,"Greed mark modifiers/ICD: "+pair.count(Items.GOLD_NUGGET)+"/"+pair.count(GreedItems.COIN.get())+" luck "+e.getAttributeValue(Attributes.LUCK)+" speed "+e.getAttributeValue(Attributes.MOVEMENT_SPEED));
            float health=mob.getHealth();
            double pressure = 1 + EnvyCombat.pressure(e,mob);
            t.assertTrue(SinResonanceManager.hit(e,mob) && near(mob.getHealth(),health-(16+e.getAttributeValue(Attributes.ATTACK_DAMAGE)*.85)*pressure) && meter(e).heat==20
                    && pair.count(Items.GOLD_NUGGET)==2 && !SinResonanceManager.hit(e,mob),"solo Envy");
            EnvyEssence.release(e);
            t.assertTrue(e.getAttributeValue(Attributes.LUCK)==0 && e.getAttributeValue(Attributes.MOVEMENT_SPEED)==speed,"mark lingered");
            CuriosApi.getCuriosInventory(g).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(EnvyItems.MARK.get()));
            var tax=pair.spawn(TreasuryMob.TAXMAN.get());
            tax.setAbsorptionAmount(6);
            tax.hurt(g.damageSources().playerAttack(g),1);
            t.assertTrue(GreedState.goldShield(g)==2 && tax.getAbsorptionAmount()<4,"mark did not convert stolen guard");
            t.assertTrue(SinResonanceManager.hit(g,tax) && GreedState.goldShield(g)==4
                    && GreedState.vault(g).fever()==5 && g.getData(SinData.PLAYER).paths().get(GREED).karma()==1100,"solo Greed");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_plunder")
    public static void healthierFoe(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var g=pair.greed;
            g.setPos(pair.envy.position());
            pair.envy.setPos(g.position().add(8,0,0));
            CuriosApi.getCuriosInventory(g).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(EnvyItems.MARK.get()));
            var victim=pair.spawn(EntityType.RAVAGER);
            victim.setPos(g.position().add(0,0,3));
            t.assertTrue(SinEngine.cast(g,1),"plunder with Envy mark");
            // Elite mark multiplier and the stronger-foe multiplier apply separately.
            float damage=(10+10.8f*.9f)*1.14f*1.12f*1.15f;
            t.assertTrue(Math.abs(100-victim.getHealth()-damage)<.01 && pair.count(Items.GOLD_NUGGET)==1,
                    "stronger foe bonus: "+victim.getHealth()+" / "+pair.count(Items.GOLD_NUGGET));
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_limits")
    public static void fundedOnly(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var g=pair.greed;
            var vault=GreedState.vault(g);
            var plan=vault.plan();
            int total=vault.total(g);
            GreedState.setSeizedWealth(g,total-GreedVault.threshold(7));
            GreedState.bolster(g,0,100);
            EnvyEssence.take(e,g,EnvyEssence.Trigger.MIMICRY);
            t.assertTrue(Arrays.equals(of(e).essence.greed,new double[]{5*1.3*1.4*.5,2*1.3*1.4*.5,0,0,0}) && vault.plan().equals(plan),
                    "unfunded points or missing rush multiplier");
            meter(e).danger=EnvyCombat.now(e);
            EnvyBenefits.expire(e);
            t.assertTrue(of(e).essence!=null && g.getAttribute(Attributes.MAX_HEALTH)
                    .hasModifier(SinCrown.id("envy_greed_drain_life")),"burn ended funded loan");
            EnvyEssence.release(e);
            t.assertTrue(!g.getAttribute(Attributes.MAX_HEALTH).hasModifier(SinCrown.id("envy_greed_drain_life")),"drain lingered");
            GreedState.setSeizedWealth(g,0);
            t.assertTrue(Arrays.equals(GreedState.effective(g), new double[]{5*(1.3*1.4),5*(1.3*1.4),5*(1.3*1.4),5*(1.3*1.2),5*(1.3*1.4)}) && total==vault.total(g),"budget restoration");
        }
        t.succeed();
    }

    private static void wrath(GameTestHelper t, Duelist p) {
        SinEngine.select(p,WRATH);
        SinEngine.karma(p,WRATH,1100,false);
        for (String id:List.of("wrath_awakening","blood_furnace","blood_cleave"))
            t.assertTrue(SinEngine.unlock(p,WRATH,id),id);
        p.setHealth(p.getMaxHealth());
    }

    private static void crowns(Pair pair) {
        SinEngine.update(pair.envy,d -> d.defeatEnvy().update(ENVY,d.paths().get(ENVY).grantMimicry(4)));
        SinEngine.update(pair.greed,d -> d.defeatGreed().update(GREED,d.paths().get(GREED).grantCapstone(PathProgress.SOVEREIGNTY,4)));
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_config")
    public static void config(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var e = pair.envy;
            var g = pair.greed;
            var boss = pair.spawn(MirrorMob.FACELESS.get());
            try {
                SinCrownConfig.KARMA.set(2.0);
                SinCrownConfig.BOSS_HEALTH.set(10.0);
                SinCrownConfig.BOSS_DAMAGE.set(2.0);
                SinCrownConfig.BOSS_CAP.set(2048);
                SinCrownConfig.GREED_WEALTH.set(2.0);
                SinCrownConfig.RESONANCE_DAMAGE.set(.5);
                SinCrownConfig.ENVY_ESSENCE.set(.5);
                boss.initialize(e.blockPosition());
                t.assertTrue(boss.getHealth()==2048 && boss.getMaxHealth()==2048
                        && near(boss.getAttributeValue(Attributes.ATTACK_DAMAGE),27.8 * new double[]{1,1.06,1.13,1.21,1.30,1.40,1.50}[SinWorldData.get(e.server).tier()-1]),"scaled boss or vanilla HP clamp: "+boss.getMaxHealth()+"/"+boss.getAttributeValue(Attributes.ATTACK_DAMAGE));
                t.assertTrue(GreedVault.budget(6,false)==1 && GreedVault.budget(42,false)==2,"wealth scale");
                var target = pair.spawn(EntityType.RAVAGER);
                t.assertTrue(!SinResonanceManager.hit(g,target) && SinResonanceManager.hit(e,target)
                        && near(target.getHealth(),100-24.85*.5*(1+.60*KarmaScaling.primary(1100))) && e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1116,
                        "damage and karma scaling");
                EnvyEssence.take(e,boss,EnvyEssence.Trigger.MIMICRY);
                double eKarmaScale = KarmaScaling.primary(1116);
                t.assertTrue(near(of(e).essence.life, (63+SinWorldData.get(e.server).tier(e)) * .5 * eKarmaScale),"essence scale: "+of(e).essence.life);
                SinCrownConfig.WRATH_POWER.set(.5);
                wrath(t,g);
                g.setHealth(4);
                t.assertTrue(near(com.sincrown.wrath.WrathEcho.sample(g).attack(), .75 * KarmaScaling.primary(g, WRATH) * .5 * .5),"wrath scale: "+com.sincrown.wrath.WrathEcho.sample(g).attack());
            } finally {
                SinCrownConfig.KARMA.set(1.0);
                SinCrownConfig.BOSS_HEALTH.set(1.0);
                SinCrownConfig.BOSS_DAMAGE.set(1.0);
                SinCrownConfig.BOSS_CAP.set(4096);
                SinCrownConfig.GREED_WEALTH.set(1.0);
                SinCrownConfig.RESONANCE_DAMAGE.set(1.0);
                SinCrownConfig.ENVY_ESSENCE.set(1.0);
                SinCrownConfig.WRATH_POWER.set(1.0);
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_tier")
    public static void tierGrowth(GameTestHelper t) {
        var storage = t.getLevel().getServer().overworld().getDataStorage();
        var original = SinWorldData.get(t.getLevel().getServer());
        var world = new SinWorldData();
        storage.set("sincrown_world",world);
        try (var pair = new Pair(t)) {
            var e = pair.envy;
            var boss = pair.spawn(MirrorMob.FACELESS.get());
            boss.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(100);
            boss.getAttribute(Attributes.ARMOR).setBaseValue(30);
            double scale = KarmaScaling.primary(e, ENVY);
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.PILFER);
            t.assertTrue(near(of(e).essence.attack,16*scale) && near(of(e).essence.life,18*scale) && of(e).essence.until==EnvyCombat.now(e)+200,"tier I: "+of(e).essence.attack+"/"+of(e).essence.life);
            world.setTier(6);
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.PILFER);
            t.assertTrue(near(of(e).essence.attack,21*scale) && near(of(e).essence.armor,11*scale) && near(of(e).essence.life,23*scale),"tier VI: "+of(e).essence.attack+"/"+of(e).essence.armor+"/"+of(e).essence.life);
            CuriosApi.getCuriosInventory(e).orElseThrow().setEquippedCurio("sin_relic",0,new ItemStack(EnvyItems.MASK.get()));
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.PILFER);
            t.assertTrue(near(of(e).essence.attack,29.5*scale) && near(of(e).essence.life,30*scale),"masked cap: "+of(e).essence.attack+"/"+of(e).essence.life);
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.MIMICRY);
            t.assertTrue(near(of(e).essence.attack,42*scale) && near(e.getAbsorptionAmount(),69*scale) && boss.getMaxHealth()==680,"ultimate guard cap: "+of(e).essence.attack+"/"+e.getAbsorptionAmount());
            var mob = pair.spawn(EntityType.RAVAGER);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300); mob.setHealth(300);
            double burst = (24+(1+42*scale)*.85)*(1+EnvyCombat.pressure(e,mob));
            t.assertTrue(!SinResonanceManager.hit(pair.greed,mob) && SinResonanceManager.hit(e,mob)
                    && near(mob.getHealth(),300-burst),"tier VI resonance: "+mob.getHealth());
        } finally { storage.set("sincrown_world",original); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_wave")
    public static void goldenWave(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var g = pair.greed;
            crowns(pair);
            t.assertTrue(SinEngine.cast(g,4) && near(GreedState.effective(g)[0],8.25*1.4),"1.65x crown");
            GreedState.bolster(g,0,100);
            t.assertTrue(near(GreedState.effective(g)[0],14),"rush cap");
            var target = pair.spawn(EntityType.RAVAGER);
            target.getAttribute(Attributes.ARMOR).setBaseValue(20);
            var control = pair.spawn(EntityType.RAVAGER);
            control.setPos(target.position().add(7,0,0));
            control.getAttribute(Attributes.ARMOR).setBaseValue(20);
            control.hurt(pair.envy.damageSources().mobAttack(target),4);
            target.hurt(g.damageSources().playerAttack(g),4);
            t.assertTrue(near(control.getHealth()-target.getHealth(),10*(1+14*.02)),"wave: "+control.getHealth()+" vs "+target.getHealth());
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_breach")
    public static void plunderBreach(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var target = pair.spawn(EntityType.RAVAGER);
            pair.greed.setPos(pair.envy.position());
            pair.envy.setPos(target.position().add(6,0,0));
            t.assertTrue(SinEngine.cast(pair.greed,1),"plunder");
            float hp = target.getHealth();
            EnvyCombat.shadow(pair.envy,target,10);
            t.assertTrue(near(hp-target.getHealth(),10*(1+EnvyCombat.pressure(pair.envy,target))*1.12),"team vulnerability: "+(hp-target.getHealth()));
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_shards")
    public static void moltenShards(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var g = pair.greed;
            var e = pair.envy;
            var center = pair.spawn(EntityType.RAVAGER);
            center.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300); center.setHealth(300);
            var side = pair.spawn(EntityType.RAVAGER);
            side.setPos(center.position().add(4,0,0));
            side.getAttribute(Attributes.ARMOR).setBaseValue(10);
            g.setPos(e.position());
            e.setPos(g.position().add(-2,0,0));
            t.assertTrue(SinEngine.unlock(g,GREED,"midas_touch") && SinEngine.cast(g,2),"shell");
            g.setPos(e.position().add(-8,0,0));
            t.assertTrue(SinEngine.unlock(e,ENVY,"hatred") && SinEngine.unlock(e,ENVY,"chain_shatter"),"shatter");
            long now = EnvyCombat.now(e);
            center.getData(TARGET).marks.put(e.getUUID(),new Mark(1,now+200));
            t.assertTrue(SinEngine.cast(e,1) && pair.count(GreedItems.COIN.get())==2
                    && e.getData(SinData.PLAYER).paths().get(ENVY).cooldowns().get("chain_shatter")==now+80,"coins or refund");
            double k = 1 + .60 * KarmaScaling.primary(1100);
            t.assertTrue(near(center.getHealth(),300-(10+10.8*.75)*1.14-(12.75*1.2+24.85)*k)
                    && near(side.getHealth(),100-(12.75*.65+24.85)*k)
                    && side.getArmorValue()==2,"shard radius, armor or attack scaling: "+center.getHealth()+"/"+side.getHealth());
            float hp = center.getHealth();
            EnvyCombat.shadow(e,center,5);
            t.assertTrue(near(hp-center.getHealth(),5*(1+EnvyCombat.pressure(e,center))) && pair.count(GreedItems.COIN.get())==2,"shell persisted: "+(hp-center.getHealth()));
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_vortex")
    public static void inferno(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var g = pair.greed;
            var w = pair.envy;
            wrath(t,w);
            g.setPos(w.position().add(5,0,0));
            var target = pair.spawn(EntityType.RAVAGER);
            target.setPos(g.position().add(0,0,4));
            var boss = pair.spawn(MirrorMob.FACELESS.get());
            boss.setPos(g.position().add(0,0,3));
            t.assertTrue(SinEngine.unlock(g,GREED,"hoard_vortex") && SinEngine.cast(g,3)
                    && SinEngine.unlock(w,WRATH,"fissure_leap") && SinEngine.cast(w,2),"vortex/leap");
            w.causeFallDamage(20,1,w.damageSources().fall());
            t.assertTrue(target.isOnFire() && target.getDeltaMovement().z<0 && WrathState.embers(w,target)==2
                    && !boss.isOnFire() && WrathState.embers(w,boss)==0,"pull, embers or boss exclusion");
            CrossSkills.ignite(w,w.position());
            for (var p : List.of(w,g)) t.assertTrue(GreedState.goldShield(p)==2 && WrathState.bloodShield(p)==2,"dual ward or duplicate ignition");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_phantom")
    public static void bloodShadow(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var e = pair.envy;
            var g = pair.greed;
            var floor = e.blockPosition().below().south(4);
            var old = pair.level.getBlockState(floor);
            pair.level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            try {
                t.assertTrue(SinEngine.cast(e,2),"phantom");
                var mirror = EnvyCombat.mirror(e);
                pair.spawned.add(mirror);
                var target = pair.spawn(EntityType.RAVAGER);
                var second = pair.spawn(EntityType.RAVAGER);
                second.setPos(target.position().add(2,0,0));
                e.setHealth(10);
                g.setHealth(10);
                t.assertTrue(!SinResonanceManager.hit(e,target) && SinResonanceManager.hit(g,target),"partner relay");
                double remaining = 100 - 24.85 * (1 + .60 * KarmaScaling.primary(1108));
                t.assertTrue(e.getHealth()==12 && g.getHealth()==12 && near(second.getHealth(),remaining),"mirror arc or heal");
                CrossSkills.counter(g);
                t.assertTrue(g.getHealth()==12 && near(second.getHealth(),remaining),"mirror lock");
            } finally { pair.level.setBlockAndUpdate(floor,old); }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_dual", timeoutTicks=190)
    public static void dualCrown(GameTestHelper t) {
        var pair = new Pair(t);
        var e = pair.envy;
        var g = pair.greed;
        // Stay in the same ticking chunk for the whole 8 s, including templates near chunk borders.
        g.setPos(e.position().add((e.getBlockX() & 15) < 8 ? 8 : -8,0,0));
        crowns(pair);
        var target = pair.spawn(EntityType.RAVAGER);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300); target.setHealth(300);
        long start = EnvyCombat.now(e);
        t.assertTrue(SinEngine.cast(g,4) && SinEngine.cast(e,4),"dual crowns");
        float hp = target.getHealth();
        EnvyCombat.shadow(e,target,10);
        t.assertTrue(near(hp-target.getHealth(),11.5*(1+EnvyCombat.pressure(e,target))),"dual crown and pressure "+(hp-target.getHealth())+" karma "+e.getData(SinData.PLAYER).paths().get(ENVY).karma());
        hp = target.getHealth();
        EnvyCombat.shadow(g,target,10);
        t.assertTrue(near(hp-target.getHealth(),11.5*(1+5*1.65*1.4*.02)),"missing Greed damage buff: "+(hp-target.getHealth()));
        t.runAfterDelay(162,()-> {
            try (pair) {
                for (var p : List.of(e,g)) {
                    var data = p.getData(SinData.PLAYER);
                    var path = data.paths().get(data.main().orElseThrow());
                    long end = path.cooldowns().get(path.activeSlots().get("4"));
                    t.assertTrue(end==start+1200-32,"20% recovery "+p.getScoreboardName()+": "+(end-start)
                            +" after "+(EnvyCombat.now(p)-start)+" ticks, player: "+p.tickCount);
                }
                float after = target.getHealth();
                EnvyCombat.shadow(e,target,10);
                t.assertTrue(near(after-target.getHealth(),10*(1+EnvyCombat.pressure(e,target))),"buff lingered: "+(after-target.getHealth()));
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_trio")
    public static void eclipseTrinity(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var w = new Duelist(pair.level,"ThirdWrath");
            w.setPos(pair.envy.position().add(2,0,0));
            pair.level.addNewPlayer(w);
            try {
                wrath(t,w);
                var target = pair.spawn(EntityType.RAVAGER);
                var e = pair.envy;
                var g = pair.greed;
                long now = EnvyCombat.now(w);
                for (var p : List.of(e,g,w)) {
                    p.setHealth(8);
                    SinEngine.update(p,d -> {
                        var main = d.main().orElseThrow();
                        var path = d.paths().get(main);
                        return d.update(main,path.delay(path.activeSlots().values().iterator().next(),now+200));
                    });
                }
                t.assertTrue(!SinResonanceManager.hit(e,target) && SinResonanceManager.hit(g,target),"duo");
                target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300); target.setHealth(300);
                var beforeHud = CombatHud.snapshot(w);
                float hp = target.getHealth();
                double burst = (40+1.4*(1+10.8+1)/3)*(1+WrathState.power(w).attack());
                t.assertTrue(SinResonanceManager.hit(w,target) && near(hp-target.getHealth(),burst),"duo lock swallowed trinity: "+(hp-target.getHealth()));
                var diff = CombatHud.snapshot(w).delta(beforeHud);
                var buf = Unpooled.buffer();
                try {
                    PlayerStatsHudPayload.CODEC.encode(buf, diff);
                    var decoded = PlayerStatsHudPayload.CODEC.decode(buf);
                    t.assertTrue(decoded.equals(diff) && !decoded.reset() && decoded.get(TRINITY)==5
                            && decoded.get(SHIELD)==8 && decoded.get(HEALTH)==12 && !decoded.values().containsKey(SPEED),
                            "trinity must refresh shields and health without resending unchanged fields");
                } finally { buf.release(); }
                for (var p : List.of(e,g,w)) {
                    var data = p.getData(SinData.PLAYER);
                    var path = data.paths().get(data.main().orElseThrow());
                    t.assertTrue(p.getHealth()==12 && path.karma()==(p==g?1100:p==w?1115:1123)
                            && path.cooldowns().containsValue(now+150) && WrathState.bloodShield(p)==4
                            && GreedState.goldShield(p)==(p==g?8:4),"participant rewards "+p.getScoreboardName());
                    t.assertTrue(!SinResonanceManager.hit(p,target),"duplicate trinity");
                }
                hp = target.getHealth();
                EnvyCombat.shadow(e,target,10);
                t.assertTrue(near(hp-target.getHealth(),10*(1+EnvyCombat.pressure(e,target))*1.2),"trinity vulnerability");
            } finally { pair.level.removePlayerImmediately(w,Entity.RemovalReason.DISCARDED); }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_solo")
    public static void soloEclipse(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var w = pair.envy;
            wrath(t,w);
            pair.greed.setPos(w.position().add(9,0,0));
            var target = pair.spawn(EntityType.RAVAGER);
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(300); target.setHealth(210);
            var slots = CuriosApi.getCuriosInventory(w).orElseThrow();
            slots.setEquippedCurio("sin_mark",0,new ItemStack(EnvyItems.MARK.get()));
            slots.setEquippedCurio("sin_mark",1,new ItemStack(GreedItems.MARK.get()));
            SinEngine.update(w,d -> d.defeatEnvy().defeatGreed());
            long now = EnvyCombat.now(w);
            double wAtk = KarmaScaling.primary(w, WRATH);
            t.assertTrue(!SinResonanceManager.hit(w,target),"wearing marks alone triggered");
            t.assertTrue(SinEngine.cast(w,1),"solo mark procs");
            var path = w.getData(SinData.PLAYER).paths().get(WRATH);
            t.assertTrue(path.karma()==1108 && path.cooldowns().get("blood_cleave")==now+90
                    && w.getHealth()==20 && WrathState.bloodShield(w)==4 && GreedState.goldShield(w)==8,"solo trinity rewards");
            double wBaseAttack = w.getAttributeValue(Attributes.ATTACK_DAMAGE);
            double fury = 1 + .75*wAtk*.309375; // 17/20 HP after casting.
            double cleave = 21.6*1.12*1.12*fury;
            double burst = (40 + 1.4*wBaseAttack)*.7*fury*1.15;
            t.assertTrue(near(210-target.getHealth(),cleave+burst),"solo damage "+(210-target.getHealth())+" expected "+(cleave+burst));
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_limits", timeoutTicks=200)
    public static void eclipseLimits(GameTestHelper t) {
        var pair = new Pair(t);
        var p = pair.envy;
        var target = pair.spawn(EntityType.RAVAGER);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200); target.setHealth(200);
        var slots = CuriosApi.getCuriosInventory(p).orElseThrow();
        slots.setEquippedCurio("sin_mark",0,new ItemStack(WrathItems.MARK.get()));
        slots.setEquippedCurio("sin_mark",1,new ItemStack(GreedItems.MARK.get()));
        SinEngine.update(p,d -> d.defeatWrath());
        SinResonanceManager.imprint(p,target,WRATH);
        SinResonanceManager.imprint(p,target,GREED);
        SinResonanceManager.skill(p,target,ENVY);
        t.assertTrue(target.getHealth()==200,"single clear qualified");
        SinEngine.update(p,d -> d.defeatGreed());
        slots.setEquippedCurio("sin_mark",0,ItemStack.EMPTY);
        SinResonanceManager.skill(p,target,ENVY);
        t.assertTrue(target.getHealth()==200,"unequipped authority qualified");
        slots.setEquippedCurio("sin_mark",0,new ItemStack(WrathItems.MARK.get()));
        double initial = 1+EnvyCombat.pressure(p,target);
        SinResonanceManager.skill(p,target,ENVY);
        float hp = target.getHealth();
        t.assertTrue(near(hp,200-41.4*.7*initial),"initial solo burst");
        double boosted = 1+EnvyCombat.pressure(p,target);
        // A normal hit would also carry the equipped Greed mark's 12% elite bonus.
        t.runAfterDelay(101,()-> SinResonanceManager.pierce(p,target,5));
        float[] observed = new float[2];
        t.runAfterDelay(159,()-> {
            observed[0] = target.getHealth();
            SinResonanceManager.imprint(p,target,WRATH);
            SinResonanceManager.imprint(p,target,GREED);
            SinResonanceManager.skill(p,target,ENVY);
            observed[1] = target.getHealth();
        });
        t.runAfterDelay(161,()-> {
            try (pair) {
                t.assertTrue(near(observed[0],hp-5*boosted),"5s vulnerability lingered: "+observed[0]);
                t.assertTrue(near(observed[1],hp-5*boosted),"8s target lock ended early");
                SinResonanceManager.skill(p,target,ENVY);
                t.assertTrue(near(target.getHealth(),hp-(5+41.4*.7)*boosted),"8s lock didn't reopen");
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="forge_relay",timeoutTicks=160)
    public static void relayWindow(GameTestHelper t) {
        var pair=new Pair(t);
        var e=pair.envy; var w=pair.greed;
        wrath(t,w);
        t.assertTrue(SinEngine.unlock(e,ENVY,"hatred"),"hatred");
        var mob=pair.spawn(EntityType.RAVAGER);
        var stale=pair.spawn(EntityType.RAVAGER);
        stale.setPos(e.position().add(8,0,0));
        t.assertTrue(!SinResonanceManager.hit(e,stale),"first strike");
        mob.hurt(w.damageSources().playerAttack(w),2);
        t.assertTrue(WrathState.fury(w)==0,"awakening recursively fired");
        mob.invulnerableTime=0;
        mob.hurt(e.damageSources().playerAttack(e),2);
        t.assertTrue(WrathState.fury(w)==1 && stacks(e,mob)==0 && WrathState.bloodShield(w)==4,
                "real melee did not consume hatred exactly once");
        t.runAfterDelay(123,()->{
            try (pair) {
                t.assertTrue(!SinResonanceManager.hit(w,stale) && stale.getHealth()==100,"expired relay");
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="forge_mirror")
    public static void fireMirror(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var w=pair.greed;
            wrath(t,w);
            var mob=pair.spawn(EntityType.RAVAGER);
            var a=pair.spawn(EntityType.RAVAGER); a.setPos(mob.position().add(2,0,0));
            var b=pair.spawn(EntityType.RAVAGER); b.setPos(mob.position().add(-2,0,0));
            var c=pair.spawn(EntityType.RAVAGER); c.setPos(mob.position().add(0,0,3.8));
            mob.getData(TARGET).marks.put(e.getUUID(),new Mark(3,EnvyCombat.now(e)+200));
            double hp = 100 - 24.85*(1+WrathState.power(w).attack());
            t.assertTrue(!SinResonanceManager.hit(e,mob) && SinResonanceManager.hit(w,mob),"relay");
            t.assertTrue(near(mob.getHealth(),hp) && near(a.getHealth(),hp) && near(b.getHealth(),hp) && c.getHealth()==100
                    && stacks(e,mob)==0 && meter(e).heat==15 && WrathState.fury(w)==1,"two refracted rays + mark");
            t.assertTrue(WrathState.bloodShield(w)==4 && e.getAbsorptionAmount()==4
                    && w.getData(SinData.PLAYER).paths().get(WRATH).karma()==1108
                    && e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1108,"fire rewards");
            CuriosApi.getCuriosInventory(e).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(WrathItems.MARK.get()));
            t.assertTrue(!SinResonanceManager.hit(e,mob),"target lock bypassed");
            double soloFactor = 1+EnvyCombat.pressure(e,c);
            c.setPos(mob.position().add(9,0,0));
            t.assertTrue(!SinResonanceManager.hit(e,c) && SinResonanceManager.hit(e,c) && near(c.getHealth(),100-16.85*soloFactor) && meter(e).heat==30
                    && e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1112,"solo fire");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="forge_edge",timeoutTicks=110)
    public static void moltenEdge(GameTestHelper t) {
        var pair=new Pair(t);
        var g=pair.greed; var w=pair.envy;
        wrath(t,w);
        var now=EnvyCombat.now(w);
        SinEngine.update(w,d->d.update(WRATH,d.paths().get(WRATH).delay("blood_cleave",now+120)));
        var mob=pair.spawn(EntityType.RAVAGER);
        var key=SinCrown.id("tempered_edge");
        t.assertTrue(!SinResonanceManager.hit(w,mob) && SinResonanceManager.hit(g,mob) && near(mob.getHealth(),100-(24+10.8*.85)*1.14),"edge burst: "+mob.getHealth());
        for (var p:List.of(g,w)) t.assertTrue(p.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(key).amount()==6,"tempered edge");
        t.assertTrue(w.getData(SinData.PLAYER).paths().get(WRATH).cooldowns().get("blood_cleave")==now+100
                && WrathState.bloodShield(w)==4 && GreedState.goldShield(g)==4 && GreedState.vault(g).fever()==10
                && pair.count(Items.GOLD_NUGGET)==2 && pair.count(GreedItems.COIN.get())==1,"molten rewards");
        CuriosApi.getCuriosInventory(w).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(GreedItems.MARK.get()));
        var solo=pair.spawn(EntityType.RAVAGER);
        double soloDamage = 21.95*(1+WrathState.power(w).attack());
        t.assertTrue(!SinResonanceManager.hit(w,solo) && SinResonanceManager.hit(w,solo) && near(solo.getHealth(),100-soloDamage) && pair.count(Items.GOLD_NUGGET)==4
                && pair.count(GreedItems.COIN.get())==2 && w.getData(SinData.PLAYER).paths().get(WRATH).karma()==1112,"solo edge");
        t.runAfterDelay(59,()->t.assertTrue(!SinResonanceManager.hit(w,solo),"early unlock"));
        t.runAfterDelay(82,()->{
            try (pair) {
                for (var p:List.of(g,w)) t.assertTrue(!p.getAttribute(Attributes.ATTACK_DAMAGE).hasModifier(key),"edge lingered");
                t.assertTrue(!SinResonanceManager.hit(w,solo) && SinResonanceManager.hit(w,solo),"permanent lock");
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="forge_echo")
    public static void bloodEcho(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var w=pair.greed;
            wrath(t,w);
            w.setHealth(w.getMaxHealth()*.2f);
            var before=w.getMaxHealth();
            t.assertTrue(SinEngine.cast(e,3) && EnvyCombat.ownsEcho(e,"blood_cleave")
                    && of(e).stolenSkillUntil==EnvyCombat.now(e)+240,"steal Z");
            var live = CombatHud.snapshot(e);
            double wPower = 1 + WrathState.power(w).attack() * .5;
            float expectedBorrow = Math.round(WrathState.power(w).attack() * 50 * 100) / 100f;
            float expectedGuard = Math.round(WrathState.power(w).guard() * 50 * 100) / 100f;
            t.assertTrue(Math.abs(live.get(BORROW)-expectedBorrow)<.01 && near(live.get(GUARD),expectedGuard) && live.get(SHIELD)==e.getAbsorptionAmount()
                    && Math.abs(live.get(ATTACK)-e.getAttributeValue(Attributes.ATTACK_DAMAGE)*wPower)<.01,
                    "borrowed furnace or duplicate absorption: "+live.get(BORROW)+"/"+live.get(GUARD)+"/"+live.get(ATTACK));
            var power=EnvyCombat.borrowedPower(e);
            t.assertTrue(Math.abs(power.attack()-WrathState.power(w).attack()*.5)<.001 && Math.abs(power.guard()-WrathState.power(w).guard()*.5)<.001
                    && w.getMaxHealth()==before && w.getData(SinData.PLAYER).paths().get(WRATH).cooldowns().isEmpty(),"player power/drain: "+power);
            w.setPos(e.position().add(7,0,0));
            var mob=pair.spawn(EntityType.RAVAGER);
            mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
            e.setHealth(10);
            double damage = (16+1.1*e.getAttributeValue(Attributes.ATTACK_DAMAGE)+2.25)*wPower*(1+EnvyCombat.pressure(e,mob));
            t.assertTrue(SinEngine.cast(e,3) && Math.abs(e.getHealth()-8.5)<.001 && !EnvyCombat.hasStolenSkill(e)
                    && near(mob.getHealth(),100-damage),"half price or damage: "+e.getHealth()+"/"+mob.getHealth()+" expected "+damage);
            var maw=pair.spawn(FissureMob.MAW.get());
            maw.setHealth(70);
            EnvyBenefits.mimic(e,maw);
            t.assertTrue(EnvyCombat.ownsEcho(e,"fissure_leap") && EnvyCombat.borrowedPower(e).guard()==.3f
                    && maw.effectivePower().guard()==.15f && maw.getMaxHealth()==130,"native suppression");
            EnvyEssence.release(e);
            t.assertTrue(maw.effectivePower().guard()==.3f && EnvyCombat.borrowedPower(e).guard()==0,"suppression persisted");
            EnvyBenefits.pilfer(e,maw);
            e.setHealth(10);
            t.assertTrue(EnvyCombat.ownsEcho(e,"crimson_roar") && SinEngine.cast(e,3) && e.getHealth()==8
                    && WrathState.bloodShield(e)==10,"roar rotation and half cost");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="forge_rival")
    public static void bloodRivalry(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var w=pair.greed;
            wrath(t,w);
            var board=pair.level.getScoreboard(); var team=board.addPlayerTeam("bloodEcho");
            try {
                board.addPlayerToTeam(e.getScoreboardName(),team);
                board.addPlayerToTeam(w.getScoreboardName(),team);
                var hp=w.getHealth();
                EnvyBenefits.rival(e,w);
                w.setPos(e.position().add(0,0,13));
                t.assertTrue(EnvyBenefits.borrow(e,w)==null,"loan past 12 blocks");
                w.setPos(e.position().add(0,0,3));
                t.assertTrue(SinEngine.cast(e,3) && EnvyCombat.ownsEcho(e,"blood_cleave")
                        && WrathState.bloodShield(w)==6 && w.getHealth()==hp,"friendly shield or health");
            } finally { board.removePlayerTeam(team); }
        }
        t.succeed();
    }

    private static void feast(GameTestHelper t, Duelist p) {
        SinEngine.select(p,GLUTTONY);
        SinEngine.karma(p,GLUTTONY,1100,false);
        for (var id:List.of("gluttony_awakening","feast_cycle","devour_bite","titan_stomp","acid_belch"))
            t.assertTrue(SinEngine.unlock(p,GLUTTONY,id),id);
    }

    @GameTest(template="bastion/mobs/empty",batch="feast_echo")
    public static void feastEcho(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var g=pair.greed;
            feast(t,g);
            GluttonyState.gain(g,60);
            GluttonyState.refresh(g);
            var power=GluttonyState.power(g);
            t.assertTrue(SinEngine.cast(e,3) && EnvyCombat.ownsEcho(e,"devour_bite") && of(e).stolenSkillUntil==EnvyCombat.now(e)+240,"steal bite");
            t.assertTrue(near(of(e).essence.attack,power.attack()/2) && near(of(e).essence.life,power.health()/2)
                    && GluttonyState.power(g).equals(power) && !EnvyCombat.suppressed(g),"read-only giant");
            g.setPos(e.position().add(9,0,0));
            var target=pair.spawn(EntityType.RAVAGER);
            t.assertTrue(SinEngine.cast(e,3) && target.getHealth()<100 && GluttonyState.mass(e)==0,"borrowed bite");
            var m=pair.spawn(BanquetMob.ATTENDANT.get());
            EnvyBenefits.pilfer(e,m);
            t.assertTrue(EnvyCombat.suppressed(m) && EnvyCombat.ownsEcho(e,"titan_stomp"),"native loan");
            EnvyEssence.release(e);
            t.assertTrue(!EnvyCombat.suppressed(m),"stale loan");
            var board=pair.level.getScoreboard(); var team=board.addPlayerTeam("feastEcho");
            try {
                board.addPlayerToTeam(e.getScoreboardName(),team);
                board.addPlayerToTeam(g.getScoreboardName(),team);
                EnvyBenefits.borrow(e,g).run();
                t.assertTrue(EnvyCombat.ownsEcho(e,"acid_belch") && GluttonyState.shield(g)==6,"rivalry");
            } finally { board.removePlayerTeam(team); }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="feast_pairs")
    public static void feastPairs(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var p=new Duelist(pair.level,"Guest");
            p.setPos(pair.envy.position().add(2,0,0)); pair.level.addNewPlayer(p);
            try {
                feast(t,p);
                for (var path:List.of(ENVY,GREED,WRATH)) {
                    var partner=path==GREED ? pair.greed : pair.envy;
                    if (path==WRATH) wrath(t,partner);
                    var mob=pair.spawn(EntityType.RAVAGER);
                    float mass=GluttonyState.mass(p), shield=GluttonyState.shield(p);
                    partner.setHealth(8);
                    t.assertTrue(!SinResonanceManager.hit(p,mob) && SinResonanceManager.hit(partner,mob)
                            && mob.getHealth()<100 && GluttonyState.mass(p)==mass+(path==WRATH ? 25 : 20)
                            && GluttonyState.shield(p)==shield+4,"feast pair "+path);
                    if (path==GREED) t.assertTrue(pair.count(Items.GOLD_NUGGET)==2,"nuggets");
                    else t.assertTrue(partner.getHealth()==(path==WRATH ? 12 : 11),"heal "+path);
                }
                var target=pair.spawn(EntityType.RAVAGER);
                SinResonanceManager.hit(pair.envy,target);
                SinResonanceManager.hit(pair.greed,target);
                int karma=p.getData(SinData.PLAYER).paths().get(GLUTTONY).karma();
                t.assertTrue(SinResonanceManager.hit(p,target) && GluttonyState.mass(p)==90 && GluttonyState.shield(p)==20
                        && p.getData(SinData.PLAYER).paths().get(GLUTTONY).karma()==karma+15,"wrath/greed/feast trinity");
                long now=EnvyCombat.now(p);
                CrossSkills.crown(p,GLUTTONY,now+240);
                CrossSkills.crown(pair.envy,WRATH,now+240);
                var dummy=pair.spawn(EntityType.RAVAGER);
                SinResonanceManager.pierce(p,dummy,10);
                t.assertTrue(near(dummy.getHealth(),88.5),"dual wrath and feast");
            } finally { pair.level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED); }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="feast_crunch")
    public static void crunch(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var p=pair.envy; var g=pair.greed;
            feast(t,p);
            var m=pair.spawn(EntityType.RAVAGER);
            m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500); m.setHealth(500);
            g.setPos(p.position());
            t.assertTrue(SinEngine.unlock(g,GREED,"midas_touch") && SinEngine.cast(g,2),"shell");
            g.setPos(p.position().add(-9,0,0));
            long now=EnvyCombat.now(p);
            t.assertTrue(SinEngine.cast(p,1) && GluttonyState.mass(p)>=30 && pair.count(GreedItems.COIN.get())>=2
                    && m.getAttribute(Attributes.ARMOR).hasModifier(SinCrown.id("acid_armor"))
                    && p.getData(SinData.PLAYER).paths().get(GLUTTONY).cooldowns().get("devour_bite")==now+80,"bite shatter");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="feast_roast")
    public static void roast(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var p=pair.envy; var w=pair.greed;
            feast(t,p); wrath(t,w);
            w.setPos(p.position().add(-3,0,0));
            var m=pair.spawn(EntityType.RAVAGER);
            GluttonyState.gain(p,35);
            t.assertTrue(SinEngine.cast(p,3) && GluttonyCombat.pools(pair.level,m.position(),7).size()==1,"acid swamp");
            w.setHealth(6);
            CrossSkills.ignite(w,m.position());
            CrossSkills.ignite(w,m.position());
            t.assertTrue(w.getHealth()==12 && m.isOnFire() && GluttonyState.mass(p)==50
                    && GluttonyCombat.pools(pair.level,m.position(),7).isEmpty(),"roast consumption");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="feast_jaws")
    public static void jaws(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var p=pair.greed;
            feast(t,p);
            var floor=e.blockPosition().below().south(4);
            var old=pair.level.getBlockState(floor);
            pair.level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            try {
                t.assertTrue(SinEngine.cast(e,2),"mirror");
                pair.spawned.add(EnvyCombat.mirror(e));
                var target=pair.spawn(EntityType.RAVAGER);
                p.setHealth(8); e.setHealth(8);
                t.assertTrue(SinEngine.cast(p,2),"stomp");
                float hp=target.getHealth();
                CrossSkills.jaws(p,target);
                t.assertTrue(p.getHealth()==11 && e.getHealth()==11 && hp==target.getHealth() && hp<80,"jaws and lock");
            } finally { pair.level.setBlockAndUpdate(floor,old); }
        }
        t.succeed();
    }
}
