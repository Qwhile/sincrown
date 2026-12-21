package com.sincrown.envy;

import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.registry.WrathItems;
import com.sincrown.fissure.FissureMob;
import com.sincrown.wrath.WrathState;
import com.sincrown.data.SinData;
import com.sincrown.greed.*;
import com.sincrown.network.EnvyHudPayload;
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
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.envy.EnvyState.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class CrossPathTests {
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
            envy.setPos(t.absolutePos(new BlockPos(1,9,1)).getBottomCenter());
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

    @GameTest(template="bastion/mobs/empty",batch="echo_loan",timeoutTicks=200)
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
        t.assertTrue(Math.abs(g.getAttributeValue(Attributes.ATTACK_SPEED)-4*1.105)<.001 && g.getMaxHealth()<hp,"drain math");
        t.runAfterDelay(5,()->{
            var packet=of(e).lastHud;
            var bytes=Unpooled.buffer();
            try {
                EnvyHudPayload.CODEC.encode(bytes,packet);
                t.assertTrue(EnvyHudPayload.CODEC.decode(bytes).greedPoints().equals(Collections.nCopies(5,1.5)),"HUD grant");
            } finally { bytes.release(); }
        });
        t.runAfterDelay(163,()->{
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
            t.assertTrue(of(e).essence==null && g.getMaxHealth()==30,"target changed dimension");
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
            t.assertTrue(of(e).stolenSkill.isEmpty() && guard.getArmorValue()==14,"cleanup");
            var second=pair.spawn(TreasuryMob.WARDEN.get());
            for (int i=0;i<5;i++) EnvyBenefits.strip(e,second);
            t.assertTrue(second.broken() && second.getArmorValue()==9,"strip armor lock");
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
            t.assertTrue(mob.getHealth()==94 && meter(e).heat==25 && e.getAbsorptionAmount()==4 && GreedState.goldShield(g)==4
                    && pair.count(Items.GOLD_NUGGET)==2 && pair.count(GreedItems.COIN.get())==1
                    && GreedState.vault(g).fever()==10,"full resonance");
            t.assertTrue(e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1108
                    && g.getData(SinData.PLAYER).paths().get(GREED).karma()==1108,"reaction karma");
            t.assertTrue(!SinResonanceManager.hit(e,mob) && !SinResonanceManager.hit(g,mob) && mob.getHealth()==94,"reaction spam");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="echo_marks")
    public static void marks(GameTestHelper t) {
        try (var pair=new Pair(t)) {
            var e=pair.envy; var g=pair.greed;
            var mob=pair.spawn(EntityType.RAVAGER);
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
            t.assertTrue(SinResonanceManager.hit(e,mob) && mob.getHealth()==health-4 && meter(e).heat==20
                    && pair.count(Items.GOLD_NUGGET)==2 && !SinResonanceManager.hit(e,mob),"solo Envy");
            EnvyEssence.release(e);
            t.assertTrue(e.getAttributeValue(Attributes.LUCK)==0 && e.getAttributeValue(Attributes.MOVEMENT_SPEED)==speed,"mark lingered");
            CuriosApi.getCuriosInventory(g).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(EnvyItems.MARK.get()));
            var tax=pair.spawn(TreasuryMob.TAXMAN.get());
            tax.setAbsorptionAmount(6);
            tax.hurt(g.damageSources().playerAttack(g),1);
            t.assertTrue(GreedState.goldShield(g)==2 && tax.getAbsorptionAmount()<4,"mark did not convert stolen guard");
            t.assertTrue(SinResonanceManager.hit(g,tax) && GreedState.goldShield(g)==4
                    && GreedState.vault(g).fever()==5 && g.getData(SinData.PLAYER).paths().get(GREED).karma()==1104,"solo Greed");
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
            float damage=(8+30*.55f)*1.12f*1.15f;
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
            t.assertTrue(of(e).essence==null && !g.getAttribute(Attributes.MAX_HEALTH)
                    .hasModifier(SinCrown.id("envy_greed_drain_life")),"burn kept loan");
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
            t.assertTrue(mob.getHealth()==94 && a.getHealth()==94 && b.getHealth()==94 && c.getHealth()==100
                    && stacks(e,mob)==0 && meter(e).heat==15 && WrathState.fury(w)==1,"two refracted rays + mark");
            t.assertTrue(WrathState.bloodShield(w)==4 && e.getAbsorptionAmount()==4
                    && w.getData(SinData.PLAYER).paths().get(WRATH).karma()==1108
                    && e.getData(SinData.PLAYER).paths().get(ENVY).karma()==1108,"fire rewards");
            CuriosApi.getCuriosInventory(e).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(WrathItems.MARK.get()));
            t.assertTrue(!SinResonanceManager.hit(e,mob),"target lock bypassed");
            c.setPos(mob.position().add(9,0,0));
            t.assertTrue(!SinResonanceManager.hit(e,c) && SinResonanceManager.hit(e,c) && c.getHealth()==96 && meter(e).heat==30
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
        t.assertTrue(!SinResonanceManager.hit(w,mob) && SinResonanceManager.hit(g,mob) && mob.getHealth()==94,"edge burst");
        for (var p:List.of(g,w)) t.assertTrue(p.getAttribute(Attributes.ATTACK_DAMAGE).getModifier(key).amount()==2,"tempered edge");
        t.assertTrue(w.getData(SinData.PLAYER).paths().get(WRATH).cooldowns().get("blood_cleave")==now+100
                && WrathState.bloodShield(w)==4 && GreedState.goldShield(g)==4 && GreedState.vault(g).fever()==10
                && pair.count(Items.GOLD_NUGGET)==2 && pair.count(GreedItems.COIN.get())==1,"molten rewards");
        CuriosApi.getCuriosInventory(w).orElseThrow().setEquippedCurio("sin_mark",0,new ItemStack(GreedItems.MARK.get()));
        var solo=pair.spawn(EntityType.RAVAGER);
        t.assertTrue(!SinResonanceManager.hit(w,solo) && SinResonanceManager.hit(w,solo) && solo.getHealth()==96 && pair.count(Items.GOLD_NUGGET)==4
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
            var power=EnvyCombat.borrowedPower(e);
            t.assertTrue(Math.abs(power.attack()-.3)<.001 && Math.abs(power.guard()-.225)<.001
                    && w.getMaxHealth()==before && w.getData(SinData.PLAYER).paths().get(WRATH).cooldowns().isEmpty(),"player power/drain");
            w.setPos(e.position().add(7,0,0));
            e.setHealth(2);
            t.assertTrue(!SinEngine.cast(e,3) && e.getHealth()==2 && EnvyCombat.ownsEcho(e,"blood_cleave"),"vitality rejection");
            var mob=pair.spawn(EntityType.RAVAGER);
            mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
            e.setHealth(10);
            t.assertTrue(SinEngine.cast(e,3) && Math.abs(e.getHealth()-8.5)<.001 && !EnvyCombat.hasStolenSkill(e)
                    && Math.abs(mob.getHealth()-84.4)<.01,"half price or damage: "+e.getHealth()+"/"+mob.getHealth());
            var maw=pair.spawn(FissureMob.MAW.get());
            maw.setHealth(26);
            EnvyBenefits.mimic(e,maw);
            t.assertTrue(EnvyCombat.ownsEcho(e,"fissure_leap") && EnvyCombat.borrowedPower(e).guard()==.3f
                    && maw.effectivePower().guard()==.15f && maw.getMaxHealth()==54,"native suppression");
            EnvyEssence.release(e);
            t.assertTrue(maw.effectivePower().guard()==.3f && EnvyCombat.borrowedPower(e).guard()==0,"suppression persisted");
            EnvyBenefits.pilfer(e,maw);
            e.setHealth(10);
            t.assertTrue(EnvyCombat.ownsEcho(e,"crimson_roar") && SinEngine.cast(e,3) && e.getHealth()==8
                    && WrathState.bloodShield(e)==8,"roar rotation and half cost");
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
