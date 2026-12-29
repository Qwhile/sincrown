package com.sincrown.sin;

import com.mojang.serialization.Codec;
import com.sincrown.altar.AltarStructureValidator;
import com.sincrown.data.SinData;
import com.sincrown.banquet.RotBanquet;
import com.sincrown.garden.GardenRealm;
import com.sincrown.firmament.FirmamentRealm;
import com.sincrown.slumber.SlumberRealm;
import com.sincrown.slumber.Belphegor;
import com.sincrown.fissure.CinderFissure;
import com.sincrown.network.GuidancePayload;
import com.sincrown.registry.*;
import com.sincrown.rift.MirrorRift;
import com.sincrown.treasury.SunkenTreasury;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.function.Supplier;

public final class Guidance {
    private static final int KARMA = 1, MARK = 2, ALTAR = 4, SLOTH_GEAR = 1 << 16, LUST_GEAR = 1 << 17;
    private static final Supplier<AttachmentType<Integer>> FLAGS = SinData.TYPES.register("guide_milestones",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.INT).copyOnDeath().build());
    private static final Supplier<AttachmentType<Guidance>> STATE = SinData.TYPES.register("guide_state",
            () -> AttachmentType.builder(Guidance::new).build());
    private GuidancePayload last;

    enum Realm {
        RIFT(SinType.ENVY, MirrorRift.LEVEL, MirrorRift.KEY, MirrorRift.CORE, EnvyItems.BLADE, EnvyItems.MASK,
                "mirror_watchtower", "mirror_sanctum"),
        TREASURY(SinType.GREED, SunkenTreasury.LEVEL, SunkenTreasury.KEY, SunkenTreasury.SEAL, GreedItems.REAPER,
                GreedItems.MONOCLE, "sealed_vault_tower", "gilded_sanctum"),
        FISSURE(SinType.WRATH, CinderFissure.LEVEL, CinderFissure.KEY, CinderFissure.SEAL, WrathItems.AXE,
                WrathItems.VAMBRACE, "slag_bastion", "anvil_sanctum"),
        BANQUET(SinType.GLUTTONY, RotBanquet.LEVEL, RotBanquet.KEY, RotBanquet.SEAL, GluttonyItems.CLEAVER,
                GluttonyItems.SATCHEL, "banquet_cellar", "star_feast_sanctum"),
        SLUMBER(SinType.SLOTH, SlumberRealm.LEVEL, SlumberRealm.KEY, SlumberRealm.SEAL, SlothItems.HAMMER,
                SlothItems.CROWN, "stopped_clocktower", "eternal_belfry"),
        GARDEN(SinType.LUST, GardenRealm.LEVEL, GardenRealm.KEY, GardenRealm.SEAL, LustItems.WHIP,
                LustItems.VEIL, "rose_pavilion", "crimson_theater"),
        FIRMAMENT(SinType.PRIDE, FirmamentRealm.LEVEL, FirmamentRealm.KEY, FirmamentRealm.SEAL,
                com.sincrown.pride.PrideItems.BLADE, com.sincrown.pride.PrideItems.CROWN, "broken_crown_tower", "unclaimed_court");
        final SinType path;
        final ResourceKey<Level> dimension;
        final Supplier<Item> key, seal, weapon, relic;
        final String tower, sanctum;
        Realm(SinType path, ResourceKey<Level> dimension, Supplier<Item> key, Supplier<Item> seal,
              Supplier<Item> weapon, Supplier<Item> relic, String tower, String sanctum) {
            this.path = path;
            this.dimension = dimension;
            this.key = key;
            this.seal = seal;
            this.weapon = weapon;
            this.relic = relic;
            this.tower = tower;
            this.sanctum = sanctum;
        }
        int count(ServerPlayer p) { return p.getInventory().countItem(seal.get()); }
        boolean encounterNearby(ServerPlayer p) {
            if (this == FIRMAMENT) return !p.serverLevel().getEntitiesOfClass(com.sincrown.firmament.Lucifer.class,
                    p.getBoundingBox().inflate(49), boss -> boss.isAlive() && p.distanceToSqr(boss.altar().getCenter()) <= 48*48).isEmpty();
            if (this == GARDEN) return !p.serverLevel().getEntitiesOfClass(com.sincrown.garden.Asmodeus.class,
                    p.getBoundingBox().inflate(64), boss -> boss.isAlive() && p.distanceToSqr(boss.altar().getCenter()) <= 48 * 48).isEmpty();
            return this == SLUMBER && !p.serverLevel().getEntitiesOfClass(Belphegor.class,
                    p.getBoundingBox().inflate(49), b -> b.isAlive() && b.distanceToSqr(p) <= 49 * 49).isEmpty();
        }
        static Realm current(ServerPlayer p) {
            for (var r : values()) if (r.dimension.equals(p.level().dimension())) return r;
            return null;
        }
    }

    public static void register() {
        Wayfinding.register();
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent event) -> {
            if (!(event.getEntity() instanceof ServerPlayer p) || p.getData(SinData.PLAYER).main().isPresent()) return;
            var block = event.getPlacedBlock();
            if (!block.is(ModBlocks.ALTAR.get()) && !block.is(ModBlocks.PEDESTAL.get())) return;
            var pos = event.getPos().immutable();
            var level = p.serverLevel();
            p.server.executeIfPossible(() -> {
                if (p.level() != level || p.isRemoved()) return;
                if (AltarStructureValidator.inspect(level, pos).complete()) altar(p);
                else for (var d : Direction.Plane.HORIZONTAL) {
                    if (AltarStructureValidator.inspect(level, pos.relative(d, AltarStructureValidator.RADIUS)).complete()) {
                        altar(p);
                        break;
                    }
                }
            });
        });
    }

    public static void altar(ServerPlayer p) { p.setData(FLAGS, p.getData(FLAGS) | ALTAR); }
    public static void restart(ServerPlayer p) {
        p.removeData(FLAGS);
        reset(p);
        sync(p);
    }

    static void reset(ServerPlayer p) { p.removeData(STATE); }

    public static GuidancePayload progress(ServerPlayer p) {
        return progress(p, Realm.current(p));
    }

    static GuidancePayload progress(ServerPlayer p, Realm realm) {
        var data = p.getData(SinData.PLAYER);
        var path = data.main().orElse(null);
        int count = realm == null ? 0 : realm.count(p);
        int step, next = 0;
        if (realm != null) step = (data.cleared(realm.path) || realm == Realm.FIRMAMENT
                && data.paths().get(SinType.PRIDE).hasGift("eclipse_throne")) ? 8 : (count >= 3 || realm.encounterNearby(p)) ? 7 : 6;
        else if (data.envyCleared() || data.greedCleared() || data.wrathCleared() || data.gluttonyCleared()
                || data.slothCleared() || data.lustCleared()) step = 8;
        else if (path == null) step = (p.getData(FLAGS) & ALTAR) == 0 ? 1 : 2;
        else {
            var build = data.paths().get(path);
            if (!build.unlocked().containsKey(path.getSerializedName() + "_awakening")) step = 2;
            else if (build.karma() < 100 || build.activeSlots().isEmpty()) {
                step = 3;
                next = build.karma() < 100 ? 100 : build.points() == 0 ? build.earned() * 100 : 0;
            } else {
                step = 4;
                for (var r : Realm.values()) if (r.path == path) {
                    int flag = switch (r) {
                        case SLUMBER -> SLOTH_GEAR;
                        case GARDEN -> LUST_GEAR;
                        default -> 8 << r.ordinal();
                    };
                    if (geared(p, flag, r.weapon, r.relic)) step = 5;
                }
            }
        }
        return new GuidancePayload(step, Math.min(3, count), next, 0, realm == null ? "" : realm.path.getSerializedName());
    }

    private static boolean has(ServerPlayer p, Supplier<Item> item) { return p.getInventory().countItem(item.get()) > 0; }

    private static boolean geared(ServerPlayer p, int flag, Supplier<Item> weapon, Supplier<Item> relic) {
        int flags = p.getData(FLAGS);
        if ((flags & flag) != 0) return true;
        if (!has(p, weapon) && !has(p, relic)
                && !com.sincrown.data.SinSlots.equipped(p, com.sincrown.data.SinSlots.RELIC, relic.get())) return false;
        p.setData(FLAGS, flags | flag);
        return true;
    }

    static void sync(ServerPlayer p) {
        var packet = poll(p);
        if (packet != null) PacketDistributor.sendToPlayer(p, packet);
    }

    static GuidancePayload poll(ServerPlayer p) {
        var data = p.getData(SinData.PLAYER);
        var state = p.getData(STATE);
        var next = progress(p);
        int flags = p.getData(FLAGS), reminders = 0;
        if ((flags & KARMA) == 0 && data.paths().values().stream().anyMatch(v -> v.karma() >= 100)) reminders |= KARMA;
        if ((flags & MARK) == 0 && (!data.marks().isEmpty() || has(p, EnvyItems.MARK) || has(p, GreedItems.MARK)
                || has(p, GluttonyItems.MARK) || GluttonyItems.mark(p) || has(p, WrathItems.MARK) || EnvyItems.equipped(p, EnvyItems.MARK) || GreedItems.equipped(p, GreedItems.MARK)
                || WrathItems.equipped(p, WrathItems.MARK) || has(p, SlothItems.MARK) || SlothItems.mark(p)
                || has(p, LustItems.MARK) || LustItems.mark(p))) reminders |= MARK;
        if (reminders == 0 && next.equals(state.last)) return null;
        if (reminders != 0) p.setData(FLAGS, flags | reminders);
        state.last = next;
        return new GuidancePayload(next.step(), next.count(), next.nextKarma(), reminders, next.realm());
    }
}
