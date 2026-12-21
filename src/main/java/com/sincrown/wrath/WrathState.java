package com.sincrown.wrath;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.network.WrathHudPayload;
import com.sincrown.sin.SinType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;

import static com.sincrown.registry.WrathItems.*;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;

/** Volatile effects belong to a player, including the embers they put on individual enemies. */
public final class WrathState {
    private static final Supplier<AttachmentType<WrathState>> STATE = SinData.TYPES.register("wrath_state",
            () -> AttachmentType.builder(WrathState::new).build());
    private static final Supplier<AttachmentType<Set<UUID>>> MELTERS = SinData.TYPES.register("wrath_melters",
            () -> AttachmentType.<Set<UUID>>builder(() -> new HashSet<>()).build());
    private static final ResourceLocation MOLTEN = SinCrown.id("molten_armor");
    private static final ResourceLocation FURNACE = SinCrown.id("furnace");
    static final class Brand {
        int stacks;
        long until, molten;
        int count(long time) { return until > time ? stacks : 0; }
    }

    record Trail(Vec3 feet, long until) {}
    public record Power(float attack, float guard) {}
    public static final Power NONE = new Power(0, 0);
    final Map<LivingEntity, Brand> brands = new HashMap<>();
    final List<Trail> trails = new ArrayList<>();
    LivingEntity focus;
    long nextHit, nextBurst, nextDrain, nextOath, undying, anchored, surge, rally, counter, boiling;
    long incarnate, frenzy, nextTrail, nextScorch;
    int fury, primed;
    boolean saved, onTrail, retaliated;
    Vec3 launch;
    long airborne;
    float shield, roarShield;
    long shieldUntil, roarUntil;
    WrathHudPayload last;

    static void register() {}
    static boolean present(ServerPlayer p) { return p.hasData(STATE); }
    static WrathState of(ServerPlayer p) { return p.getData(STATE); }
    static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }
    static boolean main(ServerPlayer p) { return p.getData(SinData.PLAYER).main().orElse(null) == SinType.WRATH; }
    static boolean knows(ServerPlayer p, String id) {
        return main(p) && p.getData(SinData.PLAYER).paths().get(SinType.WRATH).unlocked().containsKey(id);
    }

    public static boolean boiling(ServerPlayer p) {
        return present(p) && of(p).boiling > now(p);
    }

    static Power power(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator()) return NONE;
        float m = Math.clamp(1f - p.getHealth() / p.getMaxHealth(), 0f, .8f) / .8f;
        var path = p.getData(SinData.PLAYER).main().orElse(null);
        if (path != SinType.WRATH) {
            if (path == null || !equipped(p, MARK)) return NONE;
            m *= (float)SinWorldData.get(p.server).markMultiplier(path);
            return new Power(.2f * m, .15f * m);
        }
        boolean peak = present(p) && of(p).incarnate > now(p);
        if (peak) m = 1;
        else if (!knows(p, "wrath_awakening")) return NONE;
        if (equipped(p, VAMBRACE)) return new Power(.75f * m, .55f * m);
        return peak || knows(p, "blood_furnace") ? new Power(.6f * m, .45f * m) : new Power(.4f * m, .35f * m);
    }

    public static float bloodShield(ServerPlayer p) { return present(p) ? of(p).shield(now(p)) : 0; }
    public static int fury(ServerPlayer p) { return present(p) && of(p).frenzy > now(p) ? of(p).fury : 0; }

    public static void lend(ServerPlayer p) {
        of(p).grant(p, 6, false);
        of(p).refresh(p);
    }

    void enrage(ServerPlayer p) {
        fury = Math.min(3, (frenzy > now(p) ? fury : 0) + 1);
        primed = fury;
        frenzy = now(p) + 120;
    }

    public static void resonate(ServerPlayer p, LivingEntity target, boolean mirror) {
        var s = of(p);
        s.grant(p, 4, false);
        if (mirror) {
            var b = s.brands.get(target);
            if (b != null) b.stacks = 0;
            s.enrage(p);
        } else {
            com.sincrown.sin.SinEngine.update(p, d -> d.update(SinType.WRATH,
                    d.paths().get(SinType.WRATH).refund(now(p), 20, null)));
        }
        s.refresh(p);
    }

    void brand(ServerPlayer p, LivingEntity e, int count) {
        var b = brands.computeIfAbsent(e, key -> new Brand());
        b.stacks = Math.min(equipped(p, VAMBRACE) ? 5 : 3, b.count(now(p)) + count);
        b.until = now(p) + 160;
        focus = e;
    }

    void melt(ServerPlayer p, LivingEntity e) {
        brands.computeIfAbsent(e, key -> new Brand()).molten = now(p) + 120;
        if (e.getData(MELTERS).add(p.getUUID())) {
            e.getAttribute(Attributes.ARMOR).addOrUpdateTransientModifier(new AttributeModifier(MOLTEN, -4, ADD_VALUE));
        }
    }

    private static void unmark(ServerPlayer p, LivingEntity e) {
        if (e.hasData(MELTERS) && e.getData(MELTERS).remove(p.getUUID()) && e.getData(MELTERS).isEmpty()) {
            e.getAttribute(Attributes.ARMOR).removeModifier(MOLTEN);
            e.removeData(MELTERS);
        }
    }

    void expire(ServerPlayer p, long time) {
        brands.entrySet().removeIf(entry -> {
            var e = entry.getKey();
            var b = entry.getValue();
            boolean gone = !e.isAlive() || e.level() != p.level();
            if (gone || b.molten <= time) {
                unmark(p, e);
                b.molten = 0;
            }
            return gone || b.molten == 0 && b.count(time) == 0;
        });
        if (!brands.containsKey(focus)) focus = null;
        if (time >= frenzy) fury = primed = 0;
        if (time >= shieldUntil) shield = 0;
        if (time >= roarUntil) roarShield = 0;
    }

    float shield(long time) {
        return (shieldUntil > time ? shield : 0) + (roarUntil > time ? roarShield : 0);
    }

    // Keep Z's five seconds separate from the six-second grants; spend the oldest first.
    void grant(ServerPlayer p, float amount, boolean roar) {
        long time = now(p);
        float limit = p.getHealth() < p.getMaxHealth() * .5f || anchored > time || saved && incarnate > time ? 24 : 16;
        float gain = Math.clamp(limit - shield(time), 0f, amount);
        if (roar) {
            roarShield = (roarUntil > time ? roarShield : 0) + gain;
            roarUntil = time + 100;
        } else {
            shield = (shieldUntil > time ? shield : 0) + gain;
            shieldUntil = time + 120;
        }
    }

    float absorb(float damage, long time) {
        if (time >= shieldUntil) shield = 0;
        if (time >= roarUntil) roarShield = 0;
        float remaining = Math.max(0, damage - shield - roarShield);
        if (shieldUntil < roarUntil) {
            roarShield = Math.max(0, roarShield - Math.max(0, damage - shield));
            shield = Math.max(0, shield - damage);
        } else {
            shield = Math.max(0, shield - Math.max(0, damage - roarShield));
            roarShield = Math.max(0, roarShield - damage);
        }
        return remaining;
    }

    private static void bonus(ServerPlayer p, Holder<Attribute> key, double value) {
        var a = p.getAttribute(key);
        if (a == null) return;
        if (value == 0) a.removeModifier(FURNACE);
        else if (a.getModifier(FURNACE) == null || a.getModifier(FURNACE).amount() != value) {
            a.addOrUpdateTransientModifier(new AttributeModifier(FURNACE, value,
                    key == Attributes.KNOCKBACK_RESISTANCE ? ADD_VALUE : ADD_MULTIPLIED_TOTAL));
        }
    }

    void refresh(ServerPlayer p) {
        long time = now(p);
        bonus(p, Attributes.MOVEMENT_SPEED, (surge > time ? .25 : 0) + (onTrail ? .15 : 0));
        bonus(p, Attributes.ATTACK_SPEED, (surge > time ? .3 : 0) + (frenzy > time ? fury * .08 : 0));
        bonus(p, Attributes.KNOCKBACK_RESISTANCE, surge > time || anchored > time ? 1 : 0);
        bonus(p, Attributes.ATTACK_DAMAGE, rally > time ? .2 : 0);
        if (!main(p)) return;
        var power = power(p);
        var b = brands.get(focus);
        var hud = new WrathHudPayload(Math.round(power.attack * 100), Math.round(power.guard * 100),
                shield(time), boiling, fury, incarnate, undying, counter, surge, b == null ? -1 : focus.getId(),
                b == null ? 0 : b.count(time), equipped(p, VAMBRACE));
        if (!hud.equals(last)) {
            PacketDistributor.sendToPlayer(p, hud);
            last = hud;
        }
    }

    public static void clear(ServerPlayer p) {
        if (!present(p)) return;
        of(p).brands.keySet().forEach(e -> unmark(p, e));
        for (var key : List.of(Attributes.MOVEMENT_SPEED, Attributes.ATTACK_SPEED,
                Attributes.KNOCKBACK_RESISTANCE, Attributes.ATTACK_DAMAGE)) bonus(p, key, 0);
        p.removeData(STATE);
    }
}
