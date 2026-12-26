package com.sincrown.envy;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.SinData;
import com.sincrown.sin.SinEngine;
import com.sincrown.sloth.SlothCombat;
import com.sincrown.sloth.SlothEcho;
import com.sincrown.sloth.SlothInput;
import com.sincrown.sloth.SlothState;
import com.sincrown.slumber.SlumberMob;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.sincrown.envy.EnvyState.of;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class SlothEchoTests {
    private static final String EMPTY = "bastion/mobs/empty";

    private static final class Duelist extends FakePlayer implements AutoCloseable {
        final List<Entity> spawned = new ArrayList<>();
        Duelist(GameTestHelper t, String name, boolean sloth) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), name));
            setPos(t.absolutePos(new BlockPos(1, 9, 1)).getBottomCenter());
            setNoGravity(true);
            setYRot(0);
            setXRot(0);
            var path = sloth ? SLOTH : ENVY;
            SinEngine.select(this, path);
            SinEngine.karma(this, path, 1100, false);
            var nodes = sloth ? "sloth_awakening inert_poise stasis_veil" : "envy_awakening peering_eye pilfer_boon "
                    + "strip_armor misfortune hatred chain_shatter catharsis envy_phantom rivalry last_reflection";
            for (var id : nodes.split(" ")) t.assertTrue(SinEngine.unlock(this, path, id), id);
            if (!sloth) {
                SinEngine.update(this, SinData::defeatEnvy);
                t.assertTrue(SinEngine.unlock(this, ENVY, "omniscient_mimicry"), "unlock B");
            }
        }
        @Override public boolean canHarmPlayer(Player other) { return !isAlliedTo(other); }
        @Override public void teleportTo(double x, double y, double z) { setPos(x, y, z); }
        <T extends Entity> T spawn(EntityType<T> type, int x, int z) {
            var target = type.create(serverLevel());
            target.setPos(position().add(x, 0, z));
            target.setNoGravity(true);
            if (target instanceof Mob mob) mob.setNoAi(true);
            serverLevel().addFreshEntity(target);
            spawned.add(target);
            return target;
        }
        @Override public void close() {
            spawned.forEach(Entity::discard);
            EnvyCombat.clearPath(this);
            SlothState.clear(this);
            if (serverLevel().getPlayerByUUID(getUUID()) == this)
                serverLevel().removePlayerImmediately(this, Entity.RemovalReason.DISCARDED);
            else discard();
        }
    }

    @GameTest(template=EMPTY, batch="sloth_echo_player")
    public static void playerSnapshot(GameTestHelper t) {
        var donor = new Duelist(t, "InertiaDonor", true);
        t.assertTrue(SlothInput.press(donor, 3, 1), "hold veil");
        t.runAfterDelay(22, () -> {
            var level = t.getLevel();
            var server = level.getServer();
            boolean pvp = server.isPvpAllowed();
            try (donor; var p = new Duelist(t, "InertiaEnvy", false)) {
                NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(donor));
                float charge = SlothState.charge(donor), primed = SlothState.effective(donor);
                var power = SlothEcho.sample(donor);
                t.assertTrue(primed > charge && power.attack() > 0 && power.guard() == SlothState.reduction(donor) / 2,
                        "test needs a live primed stance");
                donor.setPos(p.position().add(0, 0, 3));
                level.addNewPlayer(donor);
                server.setPvpAllowed(false);
                t.assertTrue(!SinEngine.cast(p, 3) && !EnvyCombat.hasStolenSkill(p), "PvP-disabled theft");
                server.setPvpAllowed(true);
                t.assertTrue(SinEngine.cast(p, 3) && EnvyCombat.ownsEcho(p, "heavy_slump") && !EnvyCombat.hasStolenGreed(p)
                        && of(p).stolenSkillUntil == EnvyCombat.now(p) + 240, "Z snapshot");
                t.assertTrue(!EnvyCombat.suppressed(donor) && SlothState.stance(donor) && SlothState.charge(donor) == charge
                        && SlothState.effective(donor) == primed && donor.getData(SinData.PLAYER).paths().get(SLOTH).cooldowns().isEmpty(),
                        "theft modified donor");
                SlothInput.release(donor, 3, 1, true);
                t.assertTrue(!SlothState.stance(donor) && EnvyCombat.borrowedPower(p).equals(power), "loan followed donor");
                donor.setPos(p.position().add(8, 0, 0));
                t.assertTrue(!SinEngine.cast(p, 3) && EnvyCombat.ownsEcho(p, "heavy_slump"), "empty swing consumed echo");
                var victim = p.spawn(EntityType.RAVAGER, 0, 3);
                t.assertTrue(SlothCombat.prepare(p, "heavy_slump") == null && !SlothInput.press(p, 3, 2), "press bypass");
                t.assertTrue(SinEngine.cast(p, 3) && victim.getHealth() < victim.getMaxHealth() && !SinEngine.cast(p, 3)
                        && !SlothState.stance(p) && SlothState.charge(p) == 0, "one-shot echo or cooldown");
            } finally { server.setPvpAllowed(pvp); }
            t.succeed();
        });
    }

    @GameTest(template=EMPTY, batch="sloth_echo_native")
    public static void nativeLoansAndBlink(GameTestHelper t) {
        try (var p = new Duelist(t, "ClockEnvy", false); var other = new Duelist(t, "ClockAlly", false)) {
            var keeper = p.spawn(SlumberMob.KEEPER.get(), 0, 3);
            t.assertTrue(Math.abs(SlothEcho.sample(keeper).attack() - .475f) < .001, "75 Inertia loan");
            double attack = keeper.getAttributeValue(Attributes.ATTACK_DAMAGE);
            float hp = keeper.getMaxHealth();
            t.assertTrue(SinEngine.cast(p, 3) && SinEngine.cast(other, 3) && EnvyCombat.suppressed(keeper)
                    && EnvyCombat.borrowedPower(p).equals(SlothEcho.sample(keeper)) && keeper.getMaxHealth() == hp
                    && keeper.getAttributeValue(Attributes.ATTACK_DAMAGE) == attack, "stacked native drain");
            EnvyEssence.release(other);
            t.assertTrue(EnvyCombat.suppressed(keeper), "second borrower cleared first");
            keeper.setPos(p.position().add(4, 0, 0));
            var weaver = p.spawn(SlumberMob.WEAVER.get(), 0, 3);
            t.assertTrue(Math.abs(SlothEcho.sample(weaver).attack() - .175f) < .001, "50 Inertia loan");
            t.assertTrue(SinEngine.cast(p, 4) && EnvyCombat.ownsEcho(p, "sloth_blink") && !EnvyCombat.suppressed(keeper)
                    && EnvyCombat.suppressed(weaver) && EnvyCombat.borrowedPower(p).equals(SlothEcho.sample(weaver)),
                    "aimed B ignored weaver or leaked old loan");
            var start = p.position();
            var wall = p.blockPosition().south();
            var floor = wall.south(3).below();
            var level = t.getLevel();
            var beforeWall = level.getBlockState(wall);
            var beforeFloor = level.getBlockState(floor);
            try {
                level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                t.assertTrue(!SinEngine.cast(p, 3) && EnvyCombat.ownsEcho(p, "sloth_blink") && p.position().equals(start),
                        "blink crossed wall or consumed on rejection");
                level.setBlockAndUpdate(wall, beforeWall);
                t.assertTrue(SinEngine.cast(p, 3) && p.blockPosition().below().equals(floor) && !EnvyCombat.hasStolenSkill(p),
                        "no safe blink");
            } finally {
                level.setBlockAndUpdate(wall, beforeWall);
                level.setBlockAndUpdate(floor, beforeFloor);
            }
            of(p).essence.until = EnvyCombat.now(p);
            EnvyBenefits.expire(p);
            t.assertTrue(!EnvyCombat.suppressed(weaver) && EnvyCombat.borrowedPower(p).guard() == 0, "expired suppression");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY, batch="sloth_echo_veil")
    public static void friendlyVeilAndBoss(GameTestHelper t) {
        try (var p = new Duelist(t, "VeilEnvy", false); var ally = new Duelist(t, "VeilAlly", true)) {
            var board = t.getLevel().getScoreboard();
            var team = board.addPlayerTeam("veilEcho");
            try {
                board.addPlayerToTeam(p.getScoreboardName(), team);
                board.addPlayerToTeam(ally.getScoreboardName(), team);
                ally.setPos(p.position().add(0, 0, 3));
                t.getLevel().addNewPlayer(ally);
                EnvyBenefits.rival(p, ally);
                for (String id : SlothEcho.SKILLS) {
                    t.assertTrue(SinEngine.cast(p, 3) && EnvyCombat.ownsEcho(p, id), "friendly rotation " + id);
                    if (id.equals("stasis_veil")) break;
                    of(p).stolenSkillUntil = EnvyCombat.now(p);
                    EnvyBenefits.expire(p);
                    EnvyCombat.refund(p, 160, "pilfer_boon");
                    t.assertTrue(!EnvyCombat.hasStolenSkill(p), "expired echo");
                }
                var mob = p.spawn(EntityType.HUSK, 3, 0);
                var boss = p.spawn(EntityType.WITHER, -3, 0);
                var shot = p.spawn(EntityType.ARROW, 2, 0);
                shot.setOwner(mob);
                shot.setDeltaMovement(-1, 0, 0);
                var protectedShot = p.spawn(EntityType.ARROW, -2, 0);
                protectedShot.setOwner(boss);
                protectedShot.setDeltaMovement(1, 0, 0);
                float ward = ally.getAbsorptionAmount();
                t.assertTrue(ward >= 6 && SinEngine.cast(p, 3) && shot.isRemoved() && !protectedShot.isRemoved()
                        && mob.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && !boss.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                        && !ally.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && ally.getAbsorptionAmount() == ward + 6
                        && p.getAbsorptionAmount() == 14 && p.getData(SinData.PLAYER).paths().get(ENVY).cooldowns()
                        .get("pilfer_boon") == EnvyCombat.now(p) + 120 && !EnvyCombat.hasStolenSkill(p), "veil budget");
            } finally { board.removePlayerTeam(team); }
        }
        t.succeed();
    }
}
