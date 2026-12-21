package com.sincrown.sin;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayDeque;
import java.util.List;

/** Last minute of base points actually paid, before the server's karma multiplier. */
public final class KarmaWindow {
    public static final Codec<KarmaWindow> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.listOf().fieldOf("paid").forGetter(w -> List.copyOf(w.paid)),
            Codec.LONG.fieldOf("half_until").forGetter(w -> w.halfUntil)
    ).apply(i, KarmaWindow::new));

    // At most 50 timestamps. Each point expires separately, including across relogs.
    private final ArrayDeque<Long> paid = new ArrayDeque<>();
    private long halfUntil;

    public KarmaWindow() {}

    private KarmaWindow(List<Long> paid, long halfUntil) {
        this.paid.addAll(paid);
        this.halfUntil = halfUntil;
    }

    public int claim(long now, int points) {
        while (!paid.isEmpty() && paid.getFirst() <= now - 1200) paid.removeFirst();
        int full = Math.min(points, Math.max(0, 35 - paid.size()));
        int halves = points - full + (halfUntil > now ? 1 : 0);
        int amount = Math.min(50 - paid.size(), full + halves / 2);
        for (int i = 0; i < amount; i++) paid.addLast(now);
        // Two one-point pickups beyond 35 must pay exactly one, never two or zero.
        if (paid.size() == 50 || halves % 2 == 0) halfUntil = 0;
        else if (points > full) halfUntil = now + 1200;
        return amount;
    }
}
