package com.sincrown.envy;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.SinData;
import com.sincrown.firmament.FirmamentMob;
import com.sincrown.pride.PrideEcho;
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
public final class PrideEchoTests {
    private static final String EMPTY = "bastion/mobs/empty";

    private static final class Duelist extends FakePlayer implements AutoCloseable {
        final List<Entity> spawned = new ArrayList<>();

        Duelist(GameTestHelper t, String name, boolean pride) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), name));
            setPos(t.absolutePos(new BlockPos(1, 16, 1)).getBottomCenter());
            setNoGravity(true);
            setYRot(0);
            setXRot(0);
            var path = pride ? PRIDE : ENVY;
            SinEngine.select(this, path);
            SinEngine.karma(this, path, 1100, false);
            String nodes = pride ? "pride_awakening" : "envy_awakening peering_eye pilfer_boon "
                    + "strip_armor misfortune hatred chain_shatter catharsis envy_phantom rivalry last_reflection";
            for (String id : nodes.split(" ")) t.assertTrue(SinEngine.unlock(this, path, id), id);
            if (!pride) {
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

    @GameTest(template=EMPTY,batch="pride_echo")
    public static void verdictThenStep(GameTestHelper t) {
        try (var p=new Duelist(t,"MirrorCrown",false)) {
            var guard=p.spawn(FirmamentMob.GUARD.get(),0,3);
            t.assertTrue(SinEngine.cast(p,3) && EnvyCombat.ownsEcho(p,"imperial_verdict")
                    && of(p).stolenSkillUntil==EnvyCombat.now(p)+240
                    && EnvyCombat.borrowedPower(p).equals(PrideEcho.sample(guard)),"verdict snapshot");
            float before=guard.getHealth();
            t.assertTrue(SinEngine.cast(p,3) && !SinEngine.cast(p,3) && guard.getHealth()<before,"one verdict");
            guard.discard();
            var singer=p.spawn(FirmamentMob.CANTOR.get(),0,3);
            t.assertTrue(SinEngine.cast(p,4) && EnvyCombat.ownsEcho(p,"disdainful_step")
                    && EnvyCombat.borrowedPower(p).equals(PrideEcho.sample(singer)),"B rotation");
            var start=p.position();
            t.assertTrue(SinEngine.cast(p,3) && !EnvyCombat.hasStolenSkill(p) && p.position().distanceTo(start)>1,"step");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride_player_echo")
    public static void playerSnapshot(GameTestHelper t) {
        var server=t.getLevel().getServer();
        boolean before=server.isPvpAllowed();
        try (var p=new Duelist(t,"Glass",false); var donor=new Duelist(t,"Ivory",true)) {
            donor.setPos(p.position().add(0,0,3));
            t.getLevel().addNewPlayer(donor);
            server.setPvpAllowed(true);
            var sample=PrideEcho.sample(donor);
            t.assertTrue(SinEngine.cast(p,3) && !EnvyCombat.suppressed(donor) && sample.guard()>0
                    && EnvyCombat.borrowedPower(p).equals(sample) && !com.sincrown.pride.Pride.awake(p),"numeric snapshot only");
            of(p).stolenSkillUntil=EnvyCombat.now(p);
            t.assertTrue(!EnvyCombat.castStolenSkill(p),"expired echo");
        } finally { server.setPvpAllowed(before); }
        t.succeed();
    }
}
