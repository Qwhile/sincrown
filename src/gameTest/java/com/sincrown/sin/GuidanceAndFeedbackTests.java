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
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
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
    public static void firmamentRoute(GameTestHelper t, FakePlayer p) {
        var sky=p.serverLevel();
        var realm=Guidance.Realm.FIRMAMENT;
        var tower=Wayfinding.locate(sky,p.position(),realm.tower,true).orElseThrow();
        var chest=(net.minecraft.world.level.block.entity.ChestBlockEntity)sky.getBlockEntity(tower);
        t.assertTrue(chest!=null && chest.getLootTable()!=null,"tower chest at beam endpoint");
        chest.unpackLootTable(p);
        t.assertTrue(!Wayfinding.locate(sky,p.position(),realm.tower,true).orElseThrow().equals(tower),"opened tower repeated");
        p.getInventory().add(new ItemStack(realm.seal.get(),3));
        var court=Wayfinding.locate(sky,p.position(),realm.sanctum,false).orElseThrow();
        t.assertTrue(Guidance.progress(p).step()==7 && sky.getBlockState(court).is(com.sincrown.firmament.FirmamentRealm.ALTAR),"court endpoint");
        com.sincrown.firmament.LuciferTests.offerAtCourt(t,p,court);
        for (int x=-16;x<=16;x++) for (int z=-16;z<=16;z++) {
            double r=Math.hypot(x,z);
            if (r>=13 && r<=16) t.assertTrue(!sky.isEmptyBlock(court.offset(x,-1,z))
                    && sky.isEmptyBlock(court.offset(x,0,z)) && sky.isEmptyBlock(court.offset(x,1,z)),"blocked retreat");
        }
    }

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
            SinEngine.update(inside,d -> d.defeatEnvy().defeatGreed().defeatWrath().defeatGluttony().defeatSloth().defeatLust());
            if (realm == Guidance.Realm.FIRMAMENT) {
                t.assertTrue(Guidance.progress(inside,realm).step()==7, "six victories must not clear the court");
                inside.getInventory().clearContent();
                t.assertTrue(Guidance.progress(inside,realm).step()==6, "lost seals return guidance to tower");
            } else t.assertTrue(Guidance.progress(inside,realm).step()==8, "personal clear");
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
    public static void offeredClockSeals(GameTestHelper t) {
        var clock = Guidance.Realm.SLUMBER;
        var p = reader(t.getLevel());
        p.setPos(t.absolutePos(new BlockPos(2, 2, 2)).getCenter());
        var boss = t.spawn(com.sincrown.slumber.SlumberMob.BOSS.get(), new BlockPos(3, 2, 3));
        var active = Guidance.progress(p, clock);
        t.assertTrue(active.step() == 7 && active.count() == 0, "spent seals reverted the active fight");
        p.setPos(p.position().add(100, 0, 0));
        t.assertTrue(Guidance.progress(p, clock).step() == 6, "unrelated distant boss skipped towers");
        p.setPos(boss.position());
        t.assertTrue(Guidance.progress(p, clock).step() == 7, "returning without seals lost the fight");
        boss.discard();
        t.assertTrue(Guidance.progress(p, clock).step() == 6, "removed boss still active");
        p.discard();
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="guide_nav", timeoutTicks=120)
    public static void pulse(GameTestHelper t) {
        var level = t.getLevel();
        var hand = InteractionHand.MAIN_HAND;
        var p = reader(level);
        var clock = Guidance.Realm.SLUMBER;
        var sleeper = reader(level);
        sleeper.setShiftKeyDown(true);
        sleeper.setItemInHand(hand, new ItemStack(clock.key.get()));
        t.assertTrue(clock.tower.equals("stopped_clocktower") && clock.sanctum.equals("eternal_belfry")
                && Wayfinding.pulse(sleeper,hand,clock) && Wayfinding.deadline(sleeper)==level.getGameTime()+100, "clock key");
        sleeper.getInventory().add(new ItemStack(clock.seal.get(),3));
        t.assertTrue(Guidance.progress(sleeper,clock).step()==7 && Guidance.progress(sleeper,clock).realm().equals("sloth"), "clock altar");
        sleeper.discard();
        var garden = Guidance.Realm.GARDEN;
        var visitor = reader(level);
        visitor.setShiftKeyDown(true);
        visitor.setItemInHand(hand, new ItemStack(garden.key.get()));
        t.assertTrue(garden.tower.equals("rose_pavilion") && garden.sanctum.equals("crimson_theater")
                && Wayfinding.pulse(visitor,hand,garden) && Wayfinding.deadline(visitor)==level.getGameTime()+100, "garden key");
        visitor.getInventory().add(new ItemStack(garden.seal.get(),3));
        var theater = Guidance.progress(visitor,garden);
        t.assertTrue(theater.step()==7 && theater.count()==3 && theater.realm().equals("lust"), "theater guidance");
        visitor.discard();
        var feast = Guidance.Realm.BANQUET;
        var guest = reader(level);
        guest.setShiftKeyDown(true);
        guest.setItemInHand(hand,new ItemStack(feast.key.get()));
        t.assertTrue(feast.tower.equals("banquet_cellar") && feast.sanctum.equals("star_feast_sanctum")
                && Wayfinding.pulse(guest,hand,feast), "banquet key");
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
        double primary = KarmaScaling.primary(p, WRATH);
        double defense = KarmaScaling.defense(p, WRATH);
        double fury = .15 + .85 * .75;
        float beforeFurnace = Math.round(fury * .75 * primary * 10000) / 100f;
        float beforeGuard = Math.round(fury * .46 * defense * 10000) / 100f;
        t.assertTrue(before.get(GUARD)==beforeGuard && before.get(COST_Z)==4 && before.get(FURNACE)==beforeFurnace,
                "cost and power: "+before.get(GUARD)+"/"+before.get(FURNACE));
        t.assertTrue(SinEngine.cast(p,3), "roar");
        var live = CombatHud.snapshot(p);
        float liveAttack = Math.round((1 + .75 * primary) * 100) / 100f;
        float liveGuard = Math.round((1 - .5 * (1 - .46 * defense)) * 10000) / 100f;
        t.assertTrue(live.get(GUARD)==liveGuard && live.get(ATTACK)==liveAttack && live.get(SHIELD)==10 && live.get(ANVIL)==2,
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

    @GameTest(template="bastion/mobs/empty", batch="feed")
    public static void damageNumberSources(GameTestHelper t) {
        var p = reader(t.getLevel());
        t.assertTrue(CombatHud.damageColor(p.damageSources().playerAttack(p)) == 0xFFFFFF, "vanilla hit");
        var types = java.util.Map.of(
                GLUTTONY, java.util.List.of("gluttony_maw", "gluttony_acid"),
                SLOTH, java.util.List.of("sloth_pressure", "sloth_pierce", "sloth_arrow"),
                GREED, java.util.List.of("vault_hit"),
                LUST, java.util.List.of("lust_transfer", "lust_pierce", "lust_strike", "lust_sting"),
                ENVY, java.util.List.of("reflection"),
                WRATH, java.util.List.of("wrath_flame", "wrath_pierce"),
                PRIDE, java.util.List.of("pride_pierce"));
        t.assertTrue(types.keySet().stream().map(path -> SinPath.get(path).accent()).distinct().count()
                == SinType.values().length, "each path needs a distinct damage color");
        types.forEach((path, ids) -> ids.forEach(id -> {
            var key = ResourceKey.create(Registries.DAMAGE_TYPE, com.sincrown.SinCrown.id(id));
            var source = new DamageSource(p.registryAccess().holderOrThrow(key), p);
            t.assertTrue(CombatHud.damageColor(source) == SinPath.get(path).accent(), id);
        }));
        var gold = new SinResonanceManager.Burst(p, true, GREED);
        t.assertTrue(gold.is(com.sincrown.wrath.WrathCombat.PIERCE)
                && CombatHud.damageColor(gold) == SinPath.get(GREED).accent(), "pierce is not necessarily Wrath");
        t.assertTrue(CombatHud.damageColor(new SinResonanceManager.Burst(p, false, null)) == 0xD893FF, "resonance");
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="feed")
    public static void procWindow(GameTestHelper t) {
        var feed = new ProcFeed();
        t.assertTrue(feed.offer("mine", 2, 0, 10).value()==2 && feed.offer("mine", 1, 0, 11)==null
                && feed.offer("gold", 4, 6, 11).extra()==6 && feed.offer("mine", 2, 0, 25)==null, "independent throttle");
        var summary = feed.poll("mine", 26);
        t.assertTrue(summary.count()==2 && summary.value()==2 && feed.poll("mine", 42)==null, "lost tail or repeated summary");
        t.succeed();
    }

    private static com.google.gson.JsonObject language(String locale) throws java.io.IOException {
        var resource = "/assets/sincrown/lang/" + locale + ".json";
        try (var stream = com.sincrown.SinCrown.class.getResourceAsStream(resource);
             var reader = new java.io.InputStreamReader(java.util.Objects.requireNonNull(stream, resource), java.nio.charset.StandardCharsets.UTF_8)) {
            return com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    @GameTest(template="bastion/mobs/empty", batch="feed")
    public static void bilingualSkillDetails(GameTestHelper t) throws java.io.IOException {
        var zh = language("zh_cn");
        var en = language("en_us");
        t.assertTrue(zh.keySet().equals(en.keySet()), "localization key mismatch");
        var formula = java.util.regex.Pattern.compile("[×*]|\\d\\s*\\+\\s*\\d|\\b(?:atk|burnedPrice|activeScale)\\b", java.util.regex.Pattern.CASE_INSENSITIVE);
        for (var lang : java.util.List.of(zh, en)) {
            for (var key : lang.keySet()) {
                var value = lang.get(key).getAsString();
                t.assertTrue(!formula.matcher(value).find(), "raw expression in " + key + ": " + value);
                if (lang == zh && key.startsWith("detail.sincrown.term.")) t.assertTrue(value.length() <= 25, key);
            }
            for (var path : SinResonanceManager.PATHS) for (var id : com.sincrown.skill.SkillTrees.get(path).keySet()) {
                t.assertTrue(lang.has("detail.sincrown.live." + id) && lang.has("detail.sincrown.full." + id), "missing detail for " + id);
            }
        }
        t.succeed();
    }
}
