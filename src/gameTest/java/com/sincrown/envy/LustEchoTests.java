package com.sincrown.envy;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.SinData;
import com.sincrown.garden.GardenMob;
import com.sincrown.lust.LustEcho;
import com.sincrown.lust.LustState;
import com.sincrown.sin.SinEngine;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.envy.EnvyState.of;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class LustEchoTests {
    private static final String EMPTY = "bastion/mobs/empty";

    private static final class Duelist extends FakePlayer implements AutoCloseable {
        final List<Entity> spawned = new ArrayList<>();

        Duelist(GameTestHelper t, String name, boolean lust) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), name));
            setPos(t.absolutePos(new BlockPos(1, 16, 1)).getBottomCenter());
            setNoGravity(true);
            setYRot(0);
            setXRot(0);
            var path = lust ? LUST : ENVY;
            SinEngine.select(this, path);
            SinEngine.karma(this, path, 1100, false);
            String nodes = lust ? "lust_awakening crimson_bond" : "envy_awakening peering_eye pilfer_boon "
                    + "strip_armor misfortune hatred chain_shatter catharsis envy_phantom rivalry last_reflection";
            for (String id : nodes.split(" ")) t.assertTrue(SinEngine.unlock(this, path, id), id);
            if (!lust) {
                SinEngine.update(this, SinData::defeatEnvy);
                t.assertTrue(SinEngine.unlock(this, ENVY, "omniscient_mimicry"), "unlock B");
            }
        }

        @Override public boolean canHarmPlayer(Player other) { return !isAlliedTo(other); }
        @Override public void teleportTo(double x, double y, double z) { setPos(x, y, z); }
        <T extends Mob> T spawn(EntityType<T> type, int x, int z) {
            var target = type.create(serverLevel());
            target.setPos(position().add(x, 0, z));
            target.setNoGravity(true);
            target.setNoAi(true);
            serverLevel().addFreshEntity(target);
            spawned.add(target);
            return target;
        }
        @Override public void close() {
            EnvyCombat.clearPath(this);
            LustState.clear(this);
            spawned.forEach(Entity::discard);
            if (serverLevel().getPlayerByUUID(getUUID()) == this)
                serverLevel().removePlayerImmediately(this, Entity.RemovalReason.DISCARDED);
            else discard();
        }
    }

    @GameTest(template=EMPTY, batch="lust_echo_player")
    public static void snapshotWithoutThreads(GameTestHelper t) {
        var level = t.getLevel();
        var server = level.getServer();
        boolean pvp = server.isPvpAllowed();
        try (var p = new Duelist(t, "RoseMirror", false); var donor = new Duelist(t, "RoseDonor", true)) {
            donor.setPos(p.position().add(0, 0, 3));
            level.addNewPlayer(donor);
            server.setPvpAllowed(false);
            t.assertTrue(!SinEngine.cast(p, 3) && !EnvyCombat.hasStolenSkill(p), "PvP-disabled theft");
            server.setPvpAllowed(true);
            var state = LustState.of(donor);
            var one = state.mark(p.spawn(EntityType.RAVAGER, 11, 0));
            one.add(5);
            var solo = LustEcho.sample(donor);
            t.assertTrue(Math.abs(solo.guard() - .21f) < .001f, "borrow half of the solo 42% relay");
            var two = state.mark(p.spawn(EntityType.RAVAGER, -11, 0));
            var sample = LustEcho.sample(donor);
            t.assertTrue(sample.attack() > 0 && solo.attack() == 2 * sample.attack() && sample.guard() == state.rate() / 2,
                    "half of live mark power");
            donor.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 160));
            t.assertTrue(SinEngine.cast(p, 3) && EnvyCombat.ownsEcho(p, "thorn_kiss") && !EnvyCombat.hasStolenGreed(p)
                    && of(p).stolenSkillUntil == EnvyCombat.now(p) + 240, "Z snapshot");
            t.assertTrue(!EnvyCombat.suppressed(donor) && donor.hasEffect(MobEffects.MOVEMENT_SPEED)
                    && state.get(one.target()) == one && state.get(two.target()) == two && one.pain() >= 5
                    && donor.getData(SinData.PLAYER).paths().get(LUST).cooldowns().isEmpty(), "donor was drained");
            LustState.clear(donor);
            donor.setPos(p.position().add(8, 0, 0));
            t.assertTrue(EnvyCombat.borrowedPower(p).equals(sample) && !SinEngine.cast(p, 3)
                    && EnvyCombat.ownsEcho(p, "thorn_kiss"), "live reference or spent on empty fan");
            var front = p.spawn(EntityType.RAVAGER, 0, 3);
            var back = p.spawn(EntityType.RAVAGER, 0, -3);
            float guard = p.getAbsorptionAmount();
            t.assertTrue(SinEngine.cast(p, 3) && !SinEngine.cast(p, 3) && !EnvyCombat.hasStolenSkill(p)
                    && front.getHealth() < front.getMaxHealth() && back.getHealth() == back.getMaxHealth()
                    && p.getAbsorptionAmount() > guard && LustState.of(p).marks().isEmpty() && LustState.of(p).rate() == 0,
                    "one-shot fan, guard or unearned redirect");
        } finally { server.setPvpAllowed(pvp); }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust_echo_native")
    public static void nativeRotationAndStep(GameTestHelper t) {
        try (var p = new Duelist(t, "SilkMirror", false); var other = new Duelist(t, "SilkMirrorTwo", false)) {
            var dancer = p.spawn(GardenMob.DANCER.get(), 0, 3);
            float hp = dancer.getMaxHealth();
            double attack = dancer.getAttributeValue(Attributes.ATTACK_DAMAGE);
            var sample = LustEcho.sample(dancer);
            t.assertTrue(SinEngine.cast(p, 3) && SinEngine.cast(other, 3) && EnvyCombat.suppressed(dancer)
                    && EnvyCombat.borrowedPower(p).equals(sample) && EnvyCombat.borrowedPower(other).equals(sample)
                    && dancer.getMaxHealth() == hp && dancer.getAttributeValue(Attributes.ATTACK_DAMAGE) == attack,
                    "double suppression or resampled drain");
            EnvyEssence.release(other);
            t.assertTrue(EnvyCombat.suppressed(dancer), "second borrower cleared first");
            dancer.setPos(p.position().add(4, 0, 0));
            var siren = p.spawn(GardenMob.SIREN.get(), 0, 3);
            p.spawn(EntityType.RAVAGER, -5, 0);
            t.assertTrue(SinEngine.cast(p, 4) && EnvyCombat.ownsEcho(p, "silk_step") && !EnvyCombat.suppressed(dancer)
                    && EnvyCombat.suppressed(siren) && EnvyCombat.borrowedPower(p).equals(LustEcho.sample(siren))
                    && !sample.equals(LustEcho.sample(siren)), "aimed B ignored siren or leaked prior loan");
            var start = p.position();
            var floor = p.blockPosition().below();
            var level = t.getLevel();
            var before = level.getBlockState(floor);
            var next = level.getBlockState(floor.south());
            try {
                t.assertTrue(!SinEngine.cast(p, 3) && EnvyCombat.ownsEcho(p, "silk_step") && start.equals(p.position()),
                        "unsupported dash consumed echo");
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(floor.south(), Blocks.STONE.defaultBlockState());
                t.assertTrue(SinEngine.cast(p, 3) && !EnvyCombat.hasStolenSkill(p) && p.getZ() >= start.z + 1
                        && p.getZ() < start.z + 2 && LustState.of(p).marks().isEmpty(), "did not stop at ledge");
            } finally {
                level.setBlockAndUpdate(floor, before);
                level.setBlockAndUpdate(floor.south(), next);
            }
            of(p).essence.until = EnvyCombat.now(p);
            EnvyBenefits.expire(p);
            t.assertTrue(!EnvyCombat.suppressed(siren) && EnvyCombat.borrowedPower(p).guard() == 0, "expired loan");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="lust_echo_ally")
    public static void friendlyVow(GameTestHelper t) {
        try (var p = new Duelist(t, "VowMirror", false); var ally = new Duelist(t, "VowDonor", true)) {
            var board = t.getLevel().getScoreboard();
            var team = board.addPlayerTeam("vowEcho");
            try {
                board.addPlayerToTeam(p.getScoreboardName(), team);
                board.addPlayerToTeam(ally.getScoreboardName(), team);
                ally.setPos(p.position().add(0, 0, 3));
                t.getLevel().addNewPlayer(ally);
                EnvyBenefits.rival(p, ally);
                for (String id : LustEcho.SKILLS) {
                    t.assertTrue(SinEngine.cast(p, 3) && EnvyCombat.ownsEcho(p, id), "ally rotation " + id);
                    if (id.equals("thorn_vow")) break;
                    of(p).stolenSkillUntil = EnvyCombat.now(p);
                    t.assertTrue(!EnvyCombat.castStolenSkill(p) && !EnvyCombat.hasStolenSkill(p), "expired recast");
                    EnvyCombat.refund(p, 160, "pilfer_boon");
                }
                p.setHealth(2);
                t.assertTrue(!SinEngine.cast(p, 3) && p.getHealth() == 2 && EnvyCombat.ownsEcho(p, "thorn_vow"),
                        "empty vow charged health");
                var a = p.spawn(EntityType.RAVAGER, 3, 0);
                var b = p.spawn(EntityType.RAVAGER, -3, 0);
                float ward = ally.getAbsorptionAmount();
                t.assertTrue(ward > 0 && SinEngine.cast(p, 3) && !SinEngine.cast(p, 3) && p.getHealth() == 1
                        && p.getAbsorptionAmount() == 8 && a.getHealth() < a.getMaxHealth() && b.getHealth() == a.getHealth()
                        && ally.getAbsorptionAmount() == ward && LustState.of(p).marks().isEmpty() && of(p).lustRotation == 0,
                        "vow failed cost floor, split, ally safety, or rotation wrap");
            } finally { board.removePlayerTeam(team); }
        }
        t.succeed();
    }
}
