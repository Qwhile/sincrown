package com.sincrown.test;

import com.mojang.authlib.GameProfile;
import com.google.gson.JsonParser;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.network.SyncSinDataS2CPayload;
import com.sincrown.network.SyncSinWorldS2CPayload;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinResonanceManager;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.Unpooled;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.json.typeadapter.KeyFramesAdapter;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.GeometryTree;
import top.theillusivec4.curios.api.CuriosApi;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class EngineTests {
    @GameTest(template = "bastion/mobs/empty")
    public static void resonance(GameTestHelper test) {
        var level = test.getLevel();
        var owner = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SinOwner"));
        var ally = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SinAlly"));
        var team = level.getScoreboard().addPlayerTeam("sinTest");
        try {
            level.addNewPlayer(owner);
            level.addNewPlayer(ally);
            var target = EntityType.ZOMBIE.create(level);
            target.setPos(owner.position());
            var sin = SinType.ENVY;
            SinEngine.select(owner, sin);
            SinEngine.select(ally, sin);
            test.assertTrue(!SinResonanceManager.hit(owner, target), "first hit should only mark");
            test.assertTrue(!SinResonanceManager.hit(ally, target), "unrelated same-path hit triggered");
            level.getScoreboard().addPlayerToTeam(owner.getScoreboardName(), team);
            level.getScoreboard().addPlayerToTeam(ally.getScoreboardName(), team);
            test.assertTrue(SinResonanceManager.hit(ally, target), "teammate failed to trigger");
            test.assertTrue(!SinResonanceManager.hit(ally, target), "double trigger");
            for (var player : new FakePlayer[]{owner, ally}) {
                test.assertTrue(player.getData(SinData.PLAYER).paths().get(sin).karma() == 1, "wrong reward");
            }
        } finally {
            level.getScoreboard().removePlayerTeam(team);
            level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(ally, Entity.RemovalReason.DISCARDED);
        }
        test.succeed();
    }

    private static void readRig(GameTestHelper test, Path assets) throws IOException {
        var gson = KeyFramesAdapter.GEO_GSON;
        var model = gson.fromJson(Files.readString(assets.resolve("geo/mirror_knight.geo.json")), Model.class);
        var tree = GeometryTree.fromModel(model);
        test.assertTrue(tree.topLevelBones().containsKey("root"), "no root bone");
        var json = Files.readString(assets.resolve("animations/mirror_knight.animation.json"));
        var clips = gson.fromJson(JsonParser.parseString(json).getAsJsonObject().get("animations"), BakedAnimations.class);
        test.assertTrue(clips.animations().size() == 2, "missing clips");
        System.out.println("PASS GeckoLib: mirror_knight / " + clips.animations().keySet());
    }

    // Use the base game's empty template; no test structure is shipped in the mod.
    @GameTest(template = "bastion/mobs/empty")
    public static void progress(GameTestHelper test) throws IOException {
        String assets = System.getenv("SINCROWN_TEST_ASSETS");
        if (assets != null) readRig(test, Path.of(assets));
        var world = new SinWorldData();
        var lookup = test.getLevel().registryAccess();
        test.assertTrue(world.tier() == 1, "wrong starting tier");
        for (var sin : SinType.values()) {
            if (sin == SinType.PRIDE) continue;
            int before = world.tier();
            test.assertTrue(world.complete(sin) && !world.complete(sin), "duplicate clear counted");
            test.assertTrue(world.tier() == before + 1, "wrong tier after " + sin);
            test.assertTrue(world.markSlots(SinType.PRIDE) == 3 + world.cleared().size() / 2, "wrong slot count");
        }
        var restored = SinWorldData.load(world.save(new CompoundTag(), lookup), lookup);
        test.assertTrue(!restored.complete(SinType.PRIDE) && restored.tier() == 7 && restored.prideStage() == 3,
                "world save lost clears");
        var packet = SyncSinWorldS2CPayload.from(restored);
        var buffer = Unpooled.buffer();
        try {
            SyncSinWorldS2CPayload.CODEC.encode(buffer, packet);
            test.assertTrue(packet.equals(SyncSinWorldS2CPayload.CODEC.decode(buffer)), "world wire mismatch");
        } finally {
            buffer.release();
        }
        test.succeed();
    }

    @GameTest(template = "bastion/mobs/empty")
    public static void gameplay(GameTestHelper test) {
        var player = new FakePlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "SinTester"));
        var sin = SinType.ENVY;
        try {
            var inventory = CuriosApi.getCuriosInventory(player).orElseThrow();
            test.assertTrue(inventory.getStacksHandler("sin_mark").orElseThrow().getSlots() == 3
                    && inventory.getStacksHandler("sin_relic").orElseThrow().getSlots() == 1, "missing Curios slots");
            test.assertTrue(SkillTrees.snapshot().size() == 7 && SkillTrees.get(sin).size() == 12, "tree reload failed");
            test.assertTrue(SinEngine.select(player, SinType.PRIDE) && SinEngine.select(player, sin), "path check");
            test.assertTrue(!SinEngine.unlock(player, sin, "peering_eye") && !SinEngine.cast(player, 1), "locked skill");
            SinEngine.karma(player, sin, 1100, false);
            test.assertTrue(!SinEngine.unlock(player, sin, "chain_shatter"), "missing prerequisites accepted");
            for (var id : new String[] {"envy_awakening", "peering_eye", "pilfer_boon", "strip_armor", "misfortune",
                    "hatred", "chain_shatter", "catharsis", "envy_phantom", "rivalry", "last_reflection"}) {
                test.assertTrue(SinEngine.unlock(player, sin, id) && !SinEngine.unlock(player, sin, id), id);
            }
            SinEngine.update(player, d -> d.grant(sin));
            test.assertTrue(!SinEngine.unlock(player, sin, "omniscient_mimicry"), "mark alone bypassed boss");
            SinEngine.update(player, SinData::defeatEnvy);
            test.assertTrue(SinEngine.unlock(player, sin, "omniscient_mimicry"), "legitimate boss clear rejected");
            var dummy = EntityType.HUSK.create(test.getLevel());
            dummy.setPos(test.absolutePos(new net.minecraft.core.BlockPos(0, 4, 0)).getCenter());
            player.setPos(dummy.position().add(1,0,0));
            test.getLevel().addFreshEntity(dummy);
            try {
                test.assertTrue(SinEngine.cast(player, 4) && !SinEngine.cast(player, 4), "cooldown bypass");
            } finally { dummy.discard(); }
            SinEngine.karma(player, SinType.GREED, 214, false);
            SinEngine.update(player, d -> d.grant(SinType.GREED).withGuideIssued());
            var data = player.getData(SinData.PLAYER);
            test.assertTrue(data.paths().get(sin).points() == 0 && data.paths().size() == 7, "wrong point balance");
            var respawn = new FakePlayer(test.getLevel(), player.getGameProfile());
            try {
                respawn.restoreFrom(player, false);
                test.assertTrue(data.equals(respawn.getData(SinData.PLAYER)), "death lost player progress");
                SinEngine.update(respawn, d -> d.update(sin, d.paths().get(sin).reset()));
                SinEngine.karma(respawn, sin, 0, false);
                SinEngine.karma(respawn, sin, 1100, false);
                var reset = respawn.getData(SinData.PLAYER);
                test.assertTrue(reset.paths().get(sin).points() == 12 && reset.paths().get(SinType.GREED).karma() == 214,
                        "double refund or cross-path loss");
                test.assertTrue(reset.paths().get(sin).cooldowns().get("omniscient_mimicry")
                        == test.getLevel().getGameTime() + 1200 && !SinEngine.cast(respawn, 4),
                        "death/reset bypassed cooldown");
            } finally {
                respawn.discard();
            }
            var packet = new SyncSinDataS2CPayload(data, 8);
            var buffer = Unpooled.buffer();
            try {
                SyncSinDataS2CPayload.CODEC.encode(buffer, packet);
                test.assertTrue(packet.equals(SyncSinDataS2CPayload.CODEC.decode(buffer)), "player wire mismatch");
            } finally {
                buffer.release();
            }
        } finally {
            player.discard();
        }
        test.succeed();
    }
}
