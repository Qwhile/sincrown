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
import net.minecraft.world.level.saveddata.SavedData;

public final class SinWorldData extends SavedData {
    private static final Factory<SinWorldData> FACTORY = new Factory<>(SinWorldData::new, SinWorldData::load);
    private final EnumSet<SinType> cleared = EnumSet.noneOf(SinType.class);
    private final HashMap<UUID, Integer> pendingEnvy = new HashMap<>();
    private final HashMap<UUID, Integer> pendingGreed = new HashMap<>();
    private final HashMap<UUID, Integer> pendingWrath = new HashMap<>();
    private final HashMap<UUID, Integer> pendingGluttony = new HashMap<>();
    private final HashMap<UUID, Integer> pendingSloth = new HashMap<>();
    private final HashMap<UUID, Integer> pendingLust = new HashMap<>();
    private int override;
    private MinecraftServer server;
    private final EnumMap<SinType, Set<UUID>> winners = new EnumMap<>(SinType.class);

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

    public int tier() {
        return override == 0 ? Math.min(6, 1 + cleared.size()) : override;
    }

    public void setTier(int tier) {
        if (server != null && !server.isSameThread()) throw new IllegalStateException("Sin Tier requires the server thread");
        if (tier < 1 || tier > 6) throw new IllegalArgumentException("Sin Tier: " + tier);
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
        data.override = Math.clamp(tag.getInt("tier_override"), 0, 6);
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
        var gluttony = tag.getCompound("gluttony_rewards");
        for (String id : gluttony.getAllKeys()) data.pendingGluttony.put(UUID.fromString(id), gluttony.getInt(id));
        return data;
    }
}
