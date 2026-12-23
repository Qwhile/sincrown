package com.sincrown.envy;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.WrathItems;
import com.sincrown.fissure.FissureMob;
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
            var start = CombatHud.snapshot(g);
            t.assertTrue(start.get(FUNDED)==7 && start.get(ATTACK)==8 && start.get(ARMOR)==6
                    && start.get(TOUGHNESS)==2.5 && start.get(BUDGET)==30 && start.get(FREE)==5, "funded panel");
            GreedState.bolster(g, 4, 100);
            var rush = CombatHud.snapshot(g);
            t.assertTrue(near(rush.get(WEALTH),1.3) && near(rush.get(ATTACK),10.1) && rush.get(SHIELD)==4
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
        t.assertTrue(of(e).essence!=null && Arrays.stream(of(e).essence.greed).allMatch(v->v==1.5),"passive five-axis loan");
        t.assertTrue(Arrays.equals(before,GreedState.effective(g)) && saved.equals(GreedState.vault(g).plan()) && GreedState.vault(g).getItem(0).getCount()==32,
                "loan mutated funded plan or items");
        t.assertTrue(Math.abs(g.getAttributeValue(Attributes.ATTACK_SPEED)-4*1.14)<.001 && g.getMaxHealth()<hp,"drain math");
        t.runAfterDelay(5,()->{
            var packet=of(e).lastHud;
            var bytes=Unpooled.buffer();
            try {
                EnvyHudPayload.CODEC.encode(bytes,packet);
                t.assertTrue(EnvyHudPayload.CODEC.decode(bytes).greedPoints().equals(Collections.nCopies(5,1.5)),"HUD grant");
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
                t.assertTrue(!EnvyCombat.hostile(e,g) && Arrays.stream(of(e).rivalryPoints).allMatch(v->v==1.5)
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
            t.assertTrue(of(e).essence==null && g.getMaxHealth()==35,"target changed dimension");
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
            EnvyBenefits.mimic(e,guard);
            t.assertTrue(of(e).stolenSkill.equals("midas_touch") && Arrays.equals(of(e).essence.greed,new double[]{4,4,4,0,0}),"warden echo");
            t.assertTrue(guard.broken() && guard.getArmorValue()<10,"borrowed armor did not break lock");
            EnvyBenefits.clear(e);
            t.assertTrue(of(e).stolenSkill.isEmpty() && guard.getArmorValue()==20,"cleanup");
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
            t.assertTrue(!SinResonanceManager.hit(g,mob) && SinResonanceManager.hit(e,mob),"unordered reaction");
            t.assertTrue(near(mob.getHealth(),60.24) && meter(e).heat==25 && e.getAbsorptionAmount()==4 && GreedState.goldShield(g)==4
                    && pair.count(Items.GOLD_NUGGET)==2 && pair.count(GreedItems.COIN.get())==1
                    && GreedState.vault(g).fever()==10,"full resonance");
            t.assertTrue(e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1108
                    && g.getData(SinData.PLAYER).paths().get(GREED).karma()==1100,"reaction karma before collection");
            pair.rewards().forEach(item -> item.playerTouch(g));
            t.assertTrue(g.getData(SinData.PLAYER).paths().get(GREED).karma()==1111,"nuggets and coin on pickup");
            t.assertTrue(!SinResonanceManager.hit(e,mob) && !SinResonanceManager.hit(g,mob) && near(mob.getHealth(),60.24),"reaction spam");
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
            t.assertTrue(SinResonanceManager.hit(e,mob) && near(mob.getHealth(),health-(16+e.getAttributeValue(Attributes.ATTACK_DAMAGE)*.85)*1.6) && meter(e).heat==20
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
            float damage=(10+8*.9f)*1.1f*1.12f*1.15f;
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
            t.assertTrue(Arrays.equals(of(e).essence.greed,new double[]{3.25,1.3,0,0,0}) && vault.plan().equals(plan),
                    "unfunded points or missing rush multiplier");
            meter(e).danger=EnvyCombat.now(e);
            EnvyBenefits.expire(e);
            t.assertTrue(of(e).essence!=null && g.getAttribute(Attributes.MAX_HEALTH)
                    .hasModifier(SinCrown.id("envy_greed_drain_life")),"burn ended funded loan");
            EnvyEssence.release(e);
            t.assertTrue(!g.getAttribute(Attributes.MAX_HEALTH).hasModifier(SinCrown.id("envy_greed_drain_life")),"drain lingered");
            GreedState.setSeizedWealth(g,0);
            t.assertTrue(Arrays.stream(GreedState.effective(g)).allMatch(v->v==6.5) && total==vault.total(g),"budget restoration");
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
                        && near(boss.getAttributeValue(Attributes.ATTACK_DAMAGE),27.8 * (1 + .12 * (SinWorldData.get(e.server).tier()-1))),"scaled boss or vanilla HP clamp: "+boss.getMaxHealth()+"/"+boss.getAttributeValue(Attributes.ATTACK_DAMAGE));
                t.assertTrue(GreedVault.budget(6,false)==1 && GreedVault.budget(42,false)==2,"wealth scale");
                var target = pair.spawn(EntityType.RAVAGER);
                t.assertTrue(!SinResonanceManager.hit(g,target) && SinResonanceManager.hit(e,target)
                        && near(target.getHealth(),80.12) && e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1116,
                        "damage and karma scaling");
                EnvyEssence.take(e,boss,EnvyEssence.Trigger.MIMICRY);
                t.assertTrue(of(e).essence.life==Math.round((63+SinWorldData.get(e.server).tier())*.5),"essence scale");
                SinCrownConfig.WRATH_POWER.set(.5);
                wrath(t,g);
                g.setHealth(4);
                t.assertTrue(near(com.sincrown.wrath.WrathEcho.sample(g).attack(),.1875),"wrath scale");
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
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.PILFER);
            t.assertTrue(of(e).essence.attack==16 && of(e).essence.life==32 && of(e).essence.until==EnvyCombat.now(e)+200,"tier I");
            world.setTier(6);
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.PILFER);
            t.assertTrue(of(e).essence.attack==21 && of(e).essence.armor==11 && of(e).essence.life==37,"tier VI");
            CuriosApi.getCuriosInventory(e).orElseThrow().setEquippedCurio("sin_relic",0,new ItemStack(EnvyItems.MASK.get()));
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.PILFER);
            t.assertTrue(of(e).essence.attack==29.5 && of(e).essence.life==49,"masked cap");
            EnvyEssence.take(e,boss,EnvyEssence.Trigger.MIMICRY);
            t.assertTrue(of(e).essence.attack==42 && e.getAbsorptionAmount()==69 && boss.getMaxHealth()==680,"ultimate guard cap");
            var mob = pair.spawn(EntityType.RAVAGER);
            t.assertTrue(!SinResonanceManager.hit(pair.greed,mob) && SinResonanceManager.hit(e,mob)
                    && near(mob.getHealth(),100-(24+43*.85)*1.6),"tier VI resonance");
        } finally { storage.set("sincrown_world",original); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_wave")
    public static void goldenWave(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var g = pair.greed;
            crowns(pair);
            t.assertTrue(SinEngine.cast(g,4) && near(GreedState.effective(g)[0],8.25),"1.65x crown");
            GreedState.bolster(g,0,100);
            t.assertTrue(near(GreedState.effective(g)[0],10),"rush cap");
            var target = pair.spawn(EntityType.RAVAGER);
            target.getAttribute(Attributes.ARMOR).setBaseValue(20);
            var control = pair.spawn(EntityType.RAVAGER);
            control.setPos(target.position().add(7,0,0));
            control.getAttribute(Attributes.ARMOR).setBaseValue(20);
            control.hurt(pair.envy.damageSources().mobAttack(target),4);
            target.hurt(g.damageSources().playerAttack(g),4);
            t.assertTrue(near(control.getHealth()-target.getHealth(),28.8),"wave: "+control.getHealth()+" vs "+target.getHealth());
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
            t.assertTrue(near(hp-target.getHealth(),11.2*1.6),"team vulnerability");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="phase4_shards")
    public static void moltenShards(GameTestHelper t) {
        try (var pair = new Pair(t)) {
            var g = pair.greed;
            var e = pair.envy;
            var center = pair.spawn(EntityType.RAVAGER);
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
            t.assertTrue(near(center.getHealth(),100-23.6*1.1-13*1.2*1.6-24.85*1.6) && near(side.getHealth(),100-13*.65*1.6-24.85*1.6)
                    && side.getArmorValue()==2,"shard radius, armor or attack scaling");
            float hp = center.getHealth();
            EnvyCombat.shadow(e,center,5);
            t.assertTrue(near(hp-center.getHealth(),8) && pair.count(GreedItems.COIN.get())==2,"shell persisted");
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
                t.assertTrue(e.getHealth()==12 && g.getHealth()==12 && near(second.getHealth(),60.24),"mirror arc or heal");
                CrossSkills.counter(g);
                t.assertTrue(g.getHealth()==12 && near(second.getHealth(),60.24),"mirror lock");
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
        t.assertTrue(near(hp-target.getHealth(),11.5*1.6),"dual crown and pressure");
        hp = target.getHealth();
        EnvyCombat.shadow(g,target,10);
        t.assertTrue(near(hp-target.getHealth(),11.5*1.165),"missing Greed damage buff: "+(hp-target.getHealth()));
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
                t.assertTrue(near(after-target.getHealth(),16),"buff lingered");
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
                t.assertTrue(SinResonanceManager.hit(w,target) && near(hp-target.getHealth(),(40+1.4*10/3)*(1+.75*.75)),"duo lock swallowed trinity");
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
                t.assertTrue(near(hp-target.getHealth(),16*1.2),"trinity vulnerability");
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
            t.assertTrue(!SinResonanceManager.hit(w,target),"wearing marks alone triggered");
            t.assertTrue(SinEngine.cast(w,1),"solo mark procs");
            var path = w.getData(SinData.PLAYER).paths().get(WRATH);
            t.assertTrue(path.karma()==1108 && path.cooldowns().get("blood_cleave")==now+90
                    && w.getHealth()==20 && WrathState.bloodShield(w)==4 && GreedState.goldShield(w)==8,"solo trinity rewards");
            double cleave = 21.6*1.12*1.12*(1+.75*.15/.8);
            double burst = (40 + 1.4*w.getAttributeValue(Attributes.ATTACK_DAMAGE))*.7*(1+.75*.15/.8)*1.15;
            t.assertTrue(near(210-target.getHealth(),cleave+burst),"solo damage "+(70-target.getHealth()));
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
        SinResonanceManager.skill(p,target,ENVY);
        float hp = target.getHealth();
        t.assertTrue(near(hp,200-41.4*.7*1.6),"initial solo burst");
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
                t.assertTrue(near(observed[0],hp-8),"5s vulnerability lingered: "+observed[0]);
                t.assertTrue(near(observed[1],hp-8),"8s target lock ended early");
                SinResonanceManager.skill(p,target,ENVY);
                t.assertTrue(near(target.getHealth(),hp-8-41.4*.7*1.6),"8s lock didn't reopen");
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
            t.assertTrue(!SinResonanceManager.hit(e,mob) && SinResonanceManager.hit(w,mob),"relay");
            t.assertTrue(near(mob.getHealth(),75.15) && near(a.getHealth(),75.15) && near(b.getHealth(),75.15) && c.getHealth()==100
                    && stacks(e,mob)==0 && meter(e).heat==15 && WrathState.fury(w)==1,"two refracted rays + mark");
            t.assertTrue(WrathState.bloodShield(w)==4 && e.getAbsorptionAmount()==4
                    && w.getData(SinData.PLAYER).paths().get(WRATH).karma()==1108
                    && e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1108,"fire rewards");
            CuriosApi.getCuriosInventory(e).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(WrathItems.MARK.get()));
            t.assertTrue(!SinResonanceManager.hit(e,mob),"target lock bypassed");
            c.setPos(mob.position().add(9,0,0));
            t.assertTrue(!SinResonanceManager.hit(e,c) && SinResonanceManager.hit(e,c) && near(c.getHealth(),100-16.85*1.6) && meter(e).heat==30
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
        t.assertTrue(!SinResonanceManager.hit(w,mob) && SinResonanceManager.hit(g,mob) && near(mob.getHealth(),100-30.8*1.1),"edge burst");
        for (var p:List.of(g,w)) t.assertTrue(p.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(key).amount()==6,"tempered edge");
        t.assertTrue(w.getData(SinData.PLAYER).paths().get(WRATH).cooldowns().get("blood_cleave")==now+100
                && WrathState.bloodShield(w)==4 && GreedState.goldShield(g)==4 && GreedState.vault(g).fever()==10
                && pair.count(Items.GOLD_NUGGET)==2 && pair.count(GreedItems.COIN.get())==1,"molten rewards");
        CuriosApi.getCuriosInventory(w).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(GreedItems.MARK.get()));
        var solo=pair.spawn(EntityType.RAVAGER);
        t.assertTrue(!SinResonanceManager.hit(w,solo) && SinResonanceManager.hit(w,solo) && near(solo.getHealth(),100-21.95) && pair.count(Items.GOLD_NUGGET)==4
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
            t.assertTrue(live.get(BORROW)==37.5f && live.get(GUARD)==23 && live.get(SHIELD)==e.getAbsorptionAmount()
                    && Math.abs(live.get(ATTACK)-e.getAttributeValue(Attributes.ATTACK_DAMAGE)*1.375)<.01,
                    "borrowed furnace or duplicate absorption");
            var power=EnvyCombat.borrowedPower(e);
            t.assertTrue(Math.abs(power.attack()-.375)<.001 && Math.abs(power.guard()-.23)<.001
                    && w.getMaxHealth()==before && w.getData(SinData.PLAYER).paths().get(WRATH).cooldowns().isEmpty(),"player power/drain");
            w.setPos(e.position().add(7,0,0));
            e.setHealth(2);
            t.assertTrue(!SinEngine.cast(e,3) && e.getHealth()==2 && EnvyCombat.ownsEcho(e,"blood_cleave"),"vitality rejection");
            var mob=pair.spawn(EntityType.RAVAGER);
            mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
            e.setHealth(10);
            t.assertTrue(SinEngine.cast(e,3) && Math.abs(e.getHealth()-8.5)<.001 && !EnvyCombat.hasStolenSkill(e)
                    && Math.abs(mob.getHealth()-(100-(16+1.1*1.4+2.25)*1.375*1.6))<.01,"half price or damage: "+e.getHealth()+"/"+mob.getHealth());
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
}
