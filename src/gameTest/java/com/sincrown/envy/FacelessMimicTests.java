package com.sincrown.envy;

import static com.sincrown.envy.FacelessMimic.Action.*;
import static com.sincrown.sin.SinType.ENVY;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.EnvyItems;
import com.sincrown.rift.MirrorRift;
import com.sincrown.sin.SinEngine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class FacelessMimicTests {
    private static final class Raider extends FakePlayer {
        float collapse, slashes;
        Raider(ServerLevel level, int index) { super(level, new GameProfile(UUID.randomUUID(), "Raider"+index)); }
        @Override public boolean hurt(DamageSource source, float amount) {
            if (source.is(DamageTypes.INDIRECT_MAGIC)) collapse += amount;
            if (source.is(DamageTypes.MOB_ATTACK)) slashes += amount;
            return super.hurt(source, amount);
        }
    }

    /** The flat GameTest world lacks Rift terrain. Drive the mob ticks in a clear air pocket. */
    private static final class Arena implements AutoCloseable {
        final GameTestHelper t;
        final ServerLevel level;
        final SinWorldData world;
        final int tier;
        final BlockPos altar;
        final AABB room;
        final List<Raider> team = new ArrayList<>();
        final FacelessMimic boss;
        final Raider p;
        Arena(GameTestHelper t, int players, int difficulty) {
            this.t = t;
            level = t.getLevel();
            world = SinWorldData.get(level.getServer());
            tier = world.tier();
            world.setTier(difficulty);
            altar = t.absolutePos(new BlockPos(1, 18, 1));
            room = new AABB(altar).inflate(22);
            for (int i=0; i<players; i++) {
                var player = new Raider(level, i);
                player.setPos(altar.east(7+i).getBottomCenter());
                level.addNewPlayer(player);
                team.add(player);
            }
            p = team.getFirst();
            boss = MirrorMob.FACELESS.get().create(level);
            boss.setPos(altar.above().getBottomCenter());
            boss.setNoGravity(true);
            boss.initialize(altar);
            level.addFreshEntity(boss);
            tick(40);
        }
        void tick(int n) { for (int i=0; i<n; i++) level.tickNonPassenger(boss); }
        void until(FacelessMimic.Action action, int limit) {
            while (boss.action()!=action && limit-->0) tick(1);
            t.assertTrue(boss.action()==action, "expected "+action+" got "+boss.action()+" in phase "+boss.phase());
        }
        List<EnvyMirror> mirrors() { return level.getEntitiesOfClass(EnvyMirror.class, room, Entity::isAlive); }
        void hit(Raider actor, LivingEntity target, float amount) {
            target.invulnerableTime = 0;
            EnvyCombat.shadow(actor, target, amount);
        }
        void ritual() {
            hit(p, boss, 5000);
            tick(1);
            t.assertTrue(boss.action()==RITUAL && boss.phase()==2 && boss.isAlive(), "skipped ritual");
        }
        void breakTrue(Raider actor) {
            hit(actor, mirrors().stream().filter(EnvyMirror::isTrueMirror).findFirst().orElseThrow(), 200);
            t.assertTrue(mirrors().isEmpty() && level.getEntitiesOfClass(HostileEcho.class, room).isEmpty()
                    && boss.action()==DOWN, "true mirror did not break ritual");
        }
        void rage() {
            ritual();
            breakTrue(p);
            hit(p, boss, 5000);
            tick(1);
            t.assertTrue(boss.isAlive() && boss.phase()==3 && boss.action()==DOWN, "skipped rage or shortened stagger");
            tick(119);
            t.assertTrue(boss.action()==DUEL, "did not recover in rage");
        }
        @Override public void close() {
            world.setTier(tier);
            for (var player: team) if (!player.isRemoved()) level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
            level.getEntitiesOfClass(MirrorMob.class, room).forEach(Entity::discard);
            level.getEntitiesOfClass(Arrow.class, room).forEach(Entity::discard);
        }
    }

    @GameTest(template="bastion/mobs/empty", batch="sanctum_duel")
    public static void mirroring(GameTestHelper t) {
        try (var a = new Arena(t, 1, 1)) {
            a.p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 500));
            a.p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.BOW));
            a.tick(1);
            t.assertTrue(!a.p.hasEffect(MobEffects.MOVEMENT_SPEED) && a.boss.hasEffect(MobEffects.MOVEMENT_SPEED)
                    && a.boss.getAbsorptionAmount()>0, "failed to steal buff or raise ward");
            a.until(VOLLEY, 24);
            a.tick(10);
            t.assertTrue(a.level.getEntitiesOfClass(Arrow.class, a.room, e -> e.getOwner()==a.boss).size()==5, "arrow fan");
            a.boss.setAbsorptionAmount(1);
            EnvyBenefits.drain(a.p, a.boss, false, true);
            a.tick(1);
            t.assertTrue(a.boss.action()==STUN, "stolen shield did not stagger");
        }
        try (var a = new Arena(t, 1, 3)) {
            a.until(COMBO, 20);
            float hp = a.boss.getHealth();
            a.hit(a.p, a.boss, a.boss.getAbsorptionAmount());
            a.tick(1);
            t.assertTrue(a.boss.action()==STUN && a.boss.getHealth()==hp, "damage shield break");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="sanctum_ritual")
    public static void fourMirrors(GameTestHelper t) {
        float previous = 0;
        for (int count=1; count<=4; count++) try (var a = new Arena(t, count, 2)) {
            float hp = a.boss.getMaxHealth();
            t.assertTrue(hp>previous, "party HP scaling");
            previous = hp;
            a.ritual();
            var mirrors = a.mirrors();
            t.assertTrue(mirrors.size()==Math.min(4, count+1) && mirrors.stream().filter(EnvyMirror::isTrueMirror).count()==1,
                    "wrong number or identity of mirrors for "+count);
            float base = a.boss.getHealth();
            a.hit(a.p,a.boss,200);
            t.assertTrue(a.boss.getHealth()==base, "ritual not immune");
            var falseGlass = mirrors.stream().filter(m -> !m.isTrueMirror()).findFirst().orElseThrow();
            for (int i=0; i<18; i++) a.level.tickNonPassenger(falseGlass);
            t.assertTrue(a.level.getEntitiesOfClass(HostileEcho.class, a.room).size()==1, "missing hostile echo");
            a.hit(a.p,falseGlass,100);
            a.tick(20);
            t.assertTrue(a.boss.getHealth()>base && a.boss.action()==RITUAL, "false mirror broke healing");
            a.breakTrue(a.p);
            float start = a.boss.getHealth();
            a.hit(a.p,a.boss,10);
            t.assertTrue(Math.abs(start-a.boss.getHealth()-15)<.001, "wrong vulnerability multiplier");
            a.tick(119);
            t.assertTrue(a.boss.action()==DOWN,"early recovery");
            a.tick(1);
            t.assertTrue(a.boss.action()==DUEL,"late recovery");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="sanctum_wave")
    public static void sidestep(GameTestHelper t) {
        try (var a = new Arena(t, 2, 3)) {
            a.until(COMBO, 20);
            a.tick(3);
            var host = (Raider)a.boss.getTarget();
            var other = a.team.stream().filter(p -> p!=host).findFirst().orElseThrow();
            host.setPos(host.position().add(0,0,5));
            a.tick(9);
            t.assertTrue(host.slashes==0 && other.slashes>0, "blade wave failed to lock the telegraphed line");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="sanctum_recovery")
    public static void recovery(GameTestHelper t) {
        float previous = 0, health = 0;
        int[] solo = {680,760,850,960,1080,1220,1360};
        for (int tier=1; tier<=SinWorldData.MAX_TIER; tier++) try (var a = new Arena(t, 4, tier)) {
            float damage = (float)a.boss.getAttributeValue(Attributes.ATTACK_DAMAGE);
            t.assertTrue(damage>previous && a.boss.getMaxHealth()>health
                    && Math.abs(a.boss.getMaxHealth() - 2.65 * solo[tier-1]) < .01, "tier scaling capped at "+tier);
            previous = damage;
            health = a.boss.getMaxHealth();
            a.ritual();
            var save = new CompoundTag();
            a.boss.addAdditionalSaveData(save);
            a.boss.readAdditionalSaveData(save);
            t.assertTrue(a.mirrors().stream().allMatch(m->m.master()==a.boss), "lost active ritual");
            a.tick(200);
            t.assertTrue(a.boss.action()==DUEL && a.mirrors().isEmpty() && a.boss.getHealth()<=a.boss.getMaxHealth()*.731,
                    "healing never timed out");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="sanctum_collapse")
    public static void collapse(GameTestHelper t) {
        try (var a = new Arena(t, 2, 2)) {
            a.rage();
            a.until(CHARGE, 100);
            var origin = a.boss.blockPosition();
            var pillar = origin.east(4);
            var exposed = a.team.getLast();
            try {
                for (int h=0; h<6; h++) a.level.setBlockAndUpdate(pillar.above(h), MirrorRift.PILLAR.get().defaultBlockState());
                a.p.setPos(origin.east(8).getBottomCenter());
                exposed.setPos(origin.west(8).getBottomCenter());
                t.assertTrue(!a.boss.exposed(a.p) && a.boss.exposed(exposed), "incorrect optical path");
                a.tick(69);
                t.assertTrue(a.boss.action()==CHARGE && exposed.collapse==0, "warning too short");
                a.tick(1);
                t.assertTrue(exposed.collapse>0 && a.p.collapse==0 && a.boss.action()==DUEL, "collapse or cover failed");
            } finally {
                for (int h=0; h<6; h++) a.level.removeBlock(pillar.above(h), false);
            }
            a.until(CHARGE, 340);
            com.sincrown.sin.SinEngine.select(a.p, com.sincrown.sin.SinType.ENVY);
            com.sincrown.sin.SinEngine.karma(a.p, com.sincrown.sin.SinType.ENVY, 1100, false);
            for (var id : List.of("envy_awakening", "peering_eye", "pilfer_boon", "strip_armor"))
                com.sincrown.sin.SinEngine.unlock(a.p, com.sincrown.sin.SinType.ENVY, id);
            EnvyBenefits.strip(a.p, a.boss);
            t.assertTrue(a.boss.action()==STUN, "strip failed to interrupt");
            a.until(CHARGE, 400);
            a.hit(a.p, a.boss, a.boss.getMaxHealth()*.07f);
            t.assertTrue(a.boss.action()==STUN, "burst failed to interrupt");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="sanctum_loot")
    public static void spoils(GameTestHelper t) {
        try (var a = new Arena(t, 4, 1)) {
            var breaker = a.team.get(1);
            var gone = a.team.get(2);
            var watcher = a.team.getLast();
            SinEngine.select(a.p, ENVY);
            a.hit(gone, a.boss, 8);
            a.ritual();
            a.breakTrue(breaker);
            a.level.removePlayerImmediately(gone, Entity.RemovalReason.DISCARDED);
            a.hit(a.p, a.boss, 5000);
            a.tick(1);
            a.hit(a.p, a.boss, 5000);
            t.assertTrue(!a.boss.isAlive() && a.world.cleared().contains(ENVY)
                    && !SinEngine.completeDimension(a.level.getServer(), ENVY), "missing or duplicate clear");
            var restored = SinWorldData.load(a.world.save(new CompoundTag(),a.level.registryAccess()),a.level.registryAccess());
            t.assertTrue(restored.claimEnvy(gone.getUUID())==1 && restored.claimEnvy(gone.getUUID())==0,
                    "offline award not persisted once");
            a.world.claimEnvy(gone.getUUID());
            t.assertTrue(watcher.getInventory().countItem(EnvyItems.MARK.get())==0, "bystander reward");
            for (var p : List.of(a.p, breaker)) {
                FacelessMimic.claim(p);
                var data = p.getData(SinData.PLAYER);
                var path = data.paths().get(ENVY);
                t.assertTrue(p.getInventory().countItem(EnvyItems.MARK.get())==1
                        && p.getInventory().countItem(EnvyItems.CORE.get())==1 && data.envyCleared()
                        && data.rank(ENVY)==4 && "omniscient_mimicry".equals(path.reset().activeSlots().get("4")),
                        "independent award or permanent capstone");
            }
            var mob = MirrorMob.STALKER.get().create(a.level);
            mob.setPos(a.p.position().add(2, 0, 0));
            a.level.addFreshEntity(mob);
            t.assertTrue(SinEngine.cast(a.p,4) && !SinEngine.cast(a.p,4), "gift unusable or cooldown bypassed");
        }
        t.succeed();
    }
}
