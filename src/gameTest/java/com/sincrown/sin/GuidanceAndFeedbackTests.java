package com.sincrown.sin;

import com.mojang.authlib.GameProfile;
import com.sincrown.altar.AltarRitual;
import com.sincrown.data.SinData;
import com.sincrown.network.GuidancePayload;
import com.sincrown.network.PlayerStatsHudPayload;
import com.sincrown.network.SkillFeedbackS2CPayload;
import com.sincrown.registry.*;
import com.sincrown.rift.MirrorRift;
import com.sincrown.treasury.SunkenTreasury;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.UUID;
import static com.sincrown.network.PlayerStatsHudPayload.Field.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GuidanceAndFeedbackTests {
    private static FakePlayer reader(ServerLevel level) {
        return new FakePlayer(level, new GameProfile(UUID.randomUUID(), "Reader"));
    }

    @GameTest(template="bastion/mobs/empty", batch="guide_start")
    public static void roadmap(GameTestHelper t) {
        var level = t.getLevel();
        var p = reader(level);
        var core = t.absolutePos(new BlockPos(2,1,2));
        p.setPos(core.getCenter());
        t.assertTrue(Guidance.progress(p).step()==1, "uninitiated");
        level.setBlockAndUpdate(core, ModBlocks.ALTAR.get().defaultBlockState());
        for (var dir : Direction.Plane.HORIZONTAL)
            level.setBlockAndUpdate(core.relative(dir, 2), ModBlocks.PEDESTAL.get().defaultBlockState());
        t.assertTrue(AltarRitual.open(p,core) && Guidance.progress(p).step()==2, "validated altar");
        SinEngine.select(p, ENVY);
        t.assertTrue(Guidance.progress(p).step()==2, "missing awakening");
        SinEngine.unlock(p, ENVY, "envy_awakening");
        t.assertTrue(Guidance.progress(p).step()==3 && Guidance.progress(p).nextKarma()==100, "first threshold");
        SinEngine.karma(p, ENVY, 100, false);
        SinEngine.unlock(p, ENVY, "peering_eye");
        t.assertTrue(Guidance.progress(p).nextKarma()==200, "spent trunk point");
        SinEngine.karma(p, ENVY, 200, false);
        SinEngine.unlock(p, ENVY, "pilfer_boon");
        t.assertTrue(Guidance.progress(p).step()==4, "branch active");
        p.getInventory().add(new ItemStack(EnvyItems.BLADE.get()));
        t.assertTrue(Guidance.progress(p).step()==5, "path equipment");
        for (var realm : Guidance.Realm.values()) {
            // GameTestServer only installs vanilla level stems. Exercise each mapping on its flat world.
            var inside = reader(level);
            inside.setData(SinData.PLAYER, p.getData(SinData.PLAYER));
            inside.getInventory().add(new ItemStack(realm.seal.get(), 2));
            t.assertTrue(Guidance.progress(inside,realm).step()==6 && Guidance.progress(inside,realm).count()==2, "tower");
            inside.getInventory().add(new ItemStack(realm.seal.get()));
            t.assertTrue(Guidance.progress(inside,realm).step()==7, "sanctum");
            SinEngine.update(inside,d -> d.defeatEnvy().defeatGreed().defeatWrath());
            t.assertTrue(Guidance.progress(inside,realm).step()==8, "personal clear");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="guide_reminders")
    public static void reminders(GameTestHelper t) {
        var p = reader(t.getLevel());
        SinEngine.select(p, GREED);
        SinEngine.karma(p, GREED, 99, false);
        t.assertTrue(Guidance.poll(p).reminders()==0 && Guidance.poll(p)==null, "early milestone or idle spam");
        SinEngine.karma(p, GREED, 100, false);
        t.assertTrue(Guidance.poll(p).reminders()==1, "100 karma");
        p.getInventory().add(new ItemStack(WrathItems.MARK.get()));
        t.assertTrue(Guidance.poll(p).reminders()==2, "physical mark");
        Guidance.reset(p);
        t.assertTrue(Guidance.poll(p).reminders()==0 && Guidance.poll(p)==null, "full resync repeated milestones");
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="guide_nav", timeoutTicks=120)
    public static void pulse(GameTestHelper t) {
        var level = t.getLevel();
        var hand = InteractionHand.MAIN_HAND;
        var p = reader(level);
        var realm = Guidance.Realm.RIFT;
        p.setItemInHand(hand,new ItemStack(MirrorRift.KEY.get()));
        t.assertTrue(!Wayfinding.pulse(p,hand,realm), "normal use hijacked");
        p.setShiftKeyDown(true);
        p.setItemInHand(hand,new ItemStack(SunkenTreasury.KEY.get()));
        t.assertTrue(!Wayfinding.pulse(p,hand,realm), "locked foreign key");
        p.setItemInHand(hand,new ItemStack(MirrorRift.KEY.get()));
        var use = NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickItem(p,hand));
        t.assertTrue(!use.isCanceled() && Wayfinding.deadline(p)==0,"overworld key should not pulse");
        t.assertTrue(Wayfinding.pulse(p,hand,realm), "key should handle empty flat world");
        long next = Wayfinding.deadline(p);
        t.assertTrue(next==level.getGameTime()+100, "sneak + key must consume with cooldown");
        t.assertTrue(Wayfinding.locate(level,p.position(),"mirror_watchtower",true).isEmpty()
                && Wayfinding.locate(level,p.position(),"missing_structure",false).isEmpty(), "missing placement safety");
        t.runAfterDelay(2, () -> {
            t.assertTrue(Wayfinding.pulse(p,hand,realm) && Wayfinding.deadline(p)==next,"cooldown extended by repeat");
        });
        t.runAfterDelay(100, () -> {
            SinEngine.update(p, SinData::defeatGreed);
            p.setItemInHand(hand, new ItemStack(SunkenTreasury.KEY.get()));
            t.assertTrue(Wayfinding.pulse(p,hand,realm) && Wayfinding.deadline(p)>=next+100, "unlocked key after cooldown");
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty", batch="guide_guard")
    public static void furnaceAndAnvil(GameTestHelper t) {
        var p = reader(t.getLevel());
        SinEngine.select(p, WRATH);
        SinEngine.karma(p, WRATH, 300, false);
        for (String id : new String[]{"wrath_awakening","blood_furnace","crimson_roar"}) SinEngine.unlock(p, WRATH, id);
        p.setHealth(8);
        var before = CombatHud.snapshot(p);
        t.assertTrue(before.get(GUARD)==30.05f && before.get(COST_Z)==4 && before.get(FURNACE)==41.59f, "cost and power");
        t.assertTrue(SinEngine.cast(p,3), "roar");
        var live = CombatHud.snapshot(p);
        t.assertTrue(live.get(GUARD)==70.04f && live.get(ATTACK)==1.55f && live.get(SHIELD)==8 && live.get(ANVIL)==2,
                "anvil must multiply, not add");
        var buf = Unpooled.buffer();
        try {
            var fx = new SkillFeedbackS2CPayload(p.getId(), -1, "navigate", 0x2ad69f, 0, p.position(), new Vec3(17,88,-64), 90);
            var guide = Guidance.progress(p);
            PlayerStatsHudPayload.CODEC.encode(buf,live);
            GuidancePayload.CODEC.encode(buf,guide);
            SkillFeedbackS2CPayload.CODEC.encode(buf,fx);
            t.assertTrue(PlayerStatsHudPayload.CODEC.decode(buf).equals(live) && GuidancePayload.CODEC.decode(buf).equals(guide)
                    && SkillFeedbackS2CPayload.CODEC.decode(buf).equals(fx) && !buf.isReadable(), "codec boundary");
        } finally { buf.release(); }
        t.succeed();
    }
}
