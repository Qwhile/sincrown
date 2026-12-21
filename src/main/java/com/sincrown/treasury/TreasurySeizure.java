package com.sincrown.treasury;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.greed.GreedState;
import com.sincrown.sin.SinType;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** One live guard window. Neither side of this association is copied to a save or a respawn. */
final class TreasurySeizure {
    private static final Supplier<AttachmentType<Set<TreasurySeizure>>> LIENS =
            SinData.TYPES.register("treasury_liens", () -> AttachmentType.<Set<TreasurySeizure>>builder(() -> new HashSet<>()).build());
    private final Map<UUID, ServerPlayer> held = new HashMap<>();

    static void listen() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) leave(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) leave(p);
        });
        bus.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) leave(p);
        });
    }

    private static void leave(ServerPlayer p) {
        if (p.hasData(LIENS)) for (var lien : Set.copyOf(p.getData(LIENS))) lien.release(p);
    }

    void update(List<ServerPlayer> players) {
        for (var p : List.copyOf(held.values())) if (!players.contains(p)) release(p);
        for (var p : players) {
            if (held.putIfAbsent(p.getUUID(), p) != null) continue;
            var active = p.getData(LIENS);
            active.add(this);
            if (active.size() != 1) continue;
            if (p.getData(SinData.PLAYER).main().orElse(null) == SinType.GREED) {
                GreedState.setSeizedWealth(p, Math.clamp(Math.round(GreedState.vault(p).total(p)*.4), 120, 4000));
            } else {
                // Slowness I and Weakness I equivalents, independently removable even under other potions.
                p.getAttribute(Attributes.MOVEMENT_SPEED).addOrUpdateTransientModifier(new AttributeModifier(
                        SinCrown.id("golden_fetters"), -.15, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                p.getAttribute(Attributes.ATTACK_DAMAGE).addOrUpdateTransientModifier(new AttributeModifier(
                        SinCrown.id("golden_fetters"), -4, AttributeModifier.Operation.ADD_VALUE));
            }
        }
    }

    private void release(ServerPlayer p) {
        if (!held.remove(p.getUUID(), p)) return;
        var active = p.getData(LIENS);
        active.remove(this);
        if (!active.isEmpty()) return;
        p.removeData(LIENS);
        p.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SinCrown.id("golden_fetters"));
        p.getAttribute(Attributes.ATTACK_DAMAGE).removeModifier(SinCrown.id("golden_fetters"));
        if (GreedState.seizedWealth(p) != 0) GreedState.setSeizedWealth(p, 0);
    }

    void clear() {
        for (var p : List.copyOf(held.values())) release(p);
    }
}
