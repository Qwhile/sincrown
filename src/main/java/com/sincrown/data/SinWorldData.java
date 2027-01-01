package com.sincrown.data;

import com.sincrown.api.event.SinTierChangeEvent;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.common.NeoForge;
import com.sincrown.sin.SinType;
import java.util.EnumSet;
import java.util.List;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;

public final class SinWorldData extends SavedData {
    public static final int MAX_TIER = 7; // Starting tier plus six distinct realm victories.
    private static final Factory<SinWorldData> FACTORY = new Factory<>(SinWorldData::new, SinWorldData::load);
    private final EnumSet<SinType> cleared = EnumSet.noneOf(SinType.class);
    private final HashMap<UUID, Integer> pendingEnvy = new HashMap<>();
    private final HashMap<UUID, Integer> pendingGreed = new HashMap<>();
    private final HashMap<UUID, Integer> pendingWrath = new HashMap<>();
    private final HashMap<UUID, Integer> pendingGluttony = new HashMap<>();
    private final HashMap<UUID, Integer> pendingSloth = new HashMap<>();
    private final HashMap<UUID, Integer> pendingLust = new HashMap<>();
    private final HashMap<UUID, Integer> pendingPride = new HashMap<>();
    private int override;
    private MinecraftServer server;
    private final EnumMap<SinType, Set<UUID>> winners = new EnumMap<>(SinType.class);

    public boolean won(SinType sin, UUID id) {
        return winners.getOrDefault(sin, Set.of()).contains(id);
    }

    public boolean recordWinner(SinType sin, UUID id) {
        if (!winners.computeIfAbsent(sin, key -> new HashSet<>()).add(id)) return false;
        setDirty();
        return true;
    }

    private void tierChanged(int previous) {
        if (server != null && previous != tier())
            NeoForge.EVENT_BUS.post(new SinTierChangeEvent(server, previous, tier()));
    }

    public static SinWorldData get(MinecraftServer server) {
        var data = server.overworld().getDataStorage().computeIfAbsent(FACTORY, "sincrown_world");
        data.server = server;
        return data;
    }

    public List<SinType> cleared() {
        return List.copyOf(cleared);
    }

    /** Count individual victories, including a contributor who died or disconnected before the last hit. */
    public void reserveEnvy(UUID player) {
        pendingEnvy.merge(player, 1, Integer::sum);
        setDirty();
    }

    public int claimEnvy(UUID player) {
        return claim(pendingEnvy, player);
    }

    public void reserveGreed(UUID player) {
        pendingGreed.merge(player, 1, Integer::sum);
        setDirty();
    }

    public int claimGreed(UUID player) {
        return claim(pendingGreed, player);
    }

    public void reserveWrath(UUID player) {
        pendingWrath.merge(player, 1, Integer::sum);
        setDirty();
    }

    public int claimWrath(UUID player) {
        return claim(pendingWrath, player);
    }

    public void reserveGluttony(UUID player) {
        pendingGluttony.merge(player, 1, Integer::sum);
        setDirty();
    }

    public int claimGluttony(UUID player) {
        return claim(pendingGluttony, player);
    }

    public void reserveSloth(UUID player) {
        pendingSloth.merge(player, 1, Integer::sum);
        setDirty();
    }

    public int claimSloth(UUID player) {
        return claim(pendingSloth, player);
    }

    public void reserveLust(UUID player) {
        pendingLust.merge(player, 1, Integer::sum);
        setDirty();
    }

    public int claimLust(UUID player) {
        return claim(pendingLust, player);
    }
    public void reservePride(UUID player) {
        recordWinner(SinType.PRIDE, player);
        pendingPride.merge(player, 1, Integer::sum);
        setDirty();
    }

    public int claimPride(UUID player) {
        return claim(pendingPride, player);
    }

    private int claim(HashMap<UUID, Integer> rewards, UUID player) {
        Integer count = rewards.remove(player);
        if (count == null) return 0;
        setDirty();
        return count;
    }

    public boolean complete(SinType sin) {
        if (server != null && !server.isSameThread()) return false;
        int previous = tier();
        if (sin == SinType.PRIDE || !cleared.add(sin)) return false;
        override = 0;
        setDirty();
        tierChanged(previous);
        return true;
    }

    // Winners include offline contributors; older saves may only have the player flags.
    public int personalClears(ServerPlayer player) {
        var data = player.getData(SinData.PLAYER);
        int count = 0;
        for (var sin : SinType.values()) {
            if (sin != SinType.PRIDE && (won(sin, player.getUUID()) || data.cleared(sin))) count++;
        }
        return count;
    }

    public int tier(ServerPlayer player) {
        return override == 0 ? Math.min(MAX_TIER, 1 + personalClears(player)) : override;
    }

    public int encounterTier(List<ServerPlayer> fighters) {
        return tier();
    }

    public int targetTier(net.minecraft.world.entity.LivingEntity target) {
        return target instanceof ServerPlayer player ? tier(player) : Math.max(1, override);
    }

    /** Aggregate realm progress for server events and console commands. */
    public int tier() {
        return override == 0 ? Math.min(MAX_TIER, 1 + cleared.size()) : override;
    }

    public void setTier(int tier) {
        if (server != null && !server.isSameThread()) throw new IllegalStateException("Sin Tier requires the server thread");
        if (tier < 1 || tier > MAX_TIER) throw new IllegalArgumentException("Sin Tier: " + tier);
        int previous = tier();
        override = tier;
        setDirty();
        tierChanged(previous);
    }

    public int prideStage() {
        return cleared.size() / 2;
    }

    public int markSlots(SinType main) {
        return 3 + (main == SinType.PRIDE ? prideStage() : 0);
    }

    public double markMultiplier(net.minecraft.server.level.ServerPlayer player) {
        var data = player.getData(SinData.PLAYER);
        double base = markMultiplier(data.main().orElse(null));
        return data.main().orElse(null) == SinType.PRIDE && data.hasSkill(SinType.PRIDE, "sovereign_echo_i")
                ? Math.min(2.1, base + .55 * com.sincrown.pride.Pride.curve(data)) : base;
    }

    public double markMultiplier(SinType main) {
        return main == SinType.PRIDE ? 1 + 0.1 * prideStage() : 1;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        winners.forEach((sin, ids) -> {
            var list = new ListTag();
            ids.forEach(id -> list.add(NbtUtils.createUUID(id)));
            tag.put("winners_" + sin.getSerializedName(), list);
        });
        tag.put("cleared", SinType.CODEC.listOf().encodeStart(NbtOps.INSTANCE, cleared()).getOrThrow());
        tag.putInt("tier_override", override);
        var pending = new CompoundTag();
        pendingEnvy.forEach((id, count) -> pending.putInt(id.toString(), count));
        tag.put("envy_rewards", pending);
        var greed = new CompoundTag();
        pendingGreed.forEach((id, count) -> greed.putInt(id.toString(), count));
        tag.put("greed_rewards", greed);
        var wrath = new CompoundTag();
        pendingWrath.forEach((id, count) -> wrath.putInt(id.toString(), count));
        tag.put("wrath_rewards", wrath);
        var gluttony = new CompoundTag();
        pendingGluttony.forEach((id, count) -> gluttony.putInt(id.toString(), count));
        tag.put("gluttony_rewards", gluttony);
        var sloth = new CompoundTag();
        pendingSloth.forEach((id, count) -> sloth.putInt(id.toString(), count));
        tag.put("sloth_rewards", sloth);
        var lust = new CompoundTag();
        pendingLust.forEach((id, count) -> lust.putInt(id.toString(), count));
        tag.put("lust_rewards", lust);
        var pride = new CompoundTag();
        pendingPride.forEach((id, count) -> pride.putInt(id.toString(), count));
        tag.put("pride_rewards", pride);
        return tag;
    }

    public static SinWorldData load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new SinWorldData();
        for (var sin : SinType.values()) {
            for (var id : tag.getList("winners_" + sin.getSerializedName(), Tag.TAG_INT_ARRAY))
                data.winners.computeIfAbsent(sin, key -> new HashSet<>()).add(NbtUtils.loadUUID(id));
        }
        if (tag.contains("cleared")) {
            data.cleared.addAll(SinType.CODEC.listOf().parse(NbtOps.INSTANCE, tag.get("cleared")).getOrThrow());
            data.cleared.remove(SinType.PRIDE);
        }
        data.override = Math.clamp(tag.getInt("tier_override"), 0, MAX_TIER);
        var pending = tag.getCompound("envy_rewards");
        for (String id : pending.getAllKeys()) data.pendingEnvy.put(UUID.fromString(id), pending.getInt(id));
        var greed = tag.getCompound("greed_rewards");
        for (String id : greed.getAllKeys()) data.pendingGreed.put(UUID.fromString(id), greed.getInt(id));
        var wrath = tag.getCompound("wrath_rewards");
        for (String id : wrath.getAllKeys()) data.pendingWrath.put(UUID.fromString(id), wrath.getInt(id));
        var sloth = tag.getCompound("sloth_rewards");
        for (String id : sloth.getAllKeys()) data.pendingSloth.put(UUID.fromString(id), sloth.getInt(id));
        var lust = tag.getCompound("lust_rewards");
        for (String id : lust.getAllKeys()) if (lust.getInt(id) > 0) data.pendingLust.put(UUID.fromString(id), lust.getInt(id));
        var pride = tag.getCompound("pride_rewards");
        for (String id : pride.getAllKeys()) if (pride.getInt(id) > 0) data.pendingPride.put(UUID.fromString(id), pride.getInt(id));
        var gluttony = tag.getCompound("gluttony_rewards");
        for (String id : gluttony.getAllKeys()) data.pendingGluttony.put(UUID.fromString(id), gluttony.getInt(id));
        return data;
    }
}
