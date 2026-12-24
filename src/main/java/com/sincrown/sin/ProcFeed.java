package com.sincrown.sin;

import com.sincrown.data.SinData;
import com.sincrown.network.ProcPayload;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;

/** Send the first hit immediately, then one summary per 0.8 s, including a final partial window. */
public final class ProcFeed {
    private static final Supplier<AttachmentType<ProcFeed>> FEED = SinData.TYPES.register("proc_feed",
            () -> AttachmentType.builder(ProcFeed::new).build());
    private final Map<String, Long> next = new HashMap<>();
    private final Map<String, ProcPayload> pending = new HashMap<>();

    static void register() {}
    public static void emit(ServerPlayer p, String id, float value) { emit(p, id, value, 0); }
    public static void emit(ServerPlayer p, String id, float value, float extra) {
        if (!p.server.isSameThread() || !Float.isFinite(value) || !Float.isFinite(extra)) return;
        var packet = p.getData(FEED).offer(id, value, extra, p.level().getGameTime());
        if (packet != null) PacketDistributor.sendToPlayer(p, packet);
    }

    ProcPayload offer(String id, float value, float extra, long time) {
        var prev = pending.get(id);
        var packet = new ProcPayload(id, value, extra, prev == null ? 1 : prev.count() + 1);
        pending.put(id, packet);
        return poll(id, time);
    }

    ProcPayload poll(String id, long time) {
        if (time < next.getOrDefault(id, 0L) || !pending.containsKey(id)) return null;
        next.put(id, time + 16);
        return pending.remove(id);
    }

    static void tick(ServerPlayer p) {
        if (!p.hasData(FEED)) return;
        var feed = p.getData(FEED);
        if (feed.pending.isEmpty()) return;
        for (var id : java.util.List.copyOf(feed.pending.keySet())) {
            var packet = feed.poll(id, p.level().getGameTime());
            if (packet != null) PacketDistributor.sendToPlayer(p, packet);
        }
    }
}
