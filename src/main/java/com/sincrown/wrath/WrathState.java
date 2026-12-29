package com.sincrown.wrath;

import com.sincrown.sin.ProcFeed;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.network.WrathHudPayload;
import com.sincrown.sin.KarmaWindow;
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
    // Keep anti-farming state independent of volatile shields, skills and dimension changes.
    static final Supplier<AttachmentType<Wounds>> WOUNDS = SinData.TYPES.register("wrath_wounds",
            () -> AttachmentType.builder(() -> new Wounds()).serialize(Wounds.CODEC).copyOnDeath().build());
    // Store the lifetime limit on the mob, so dead attackers leave no history on the player.
    static final Supplier<AttachmentType<Map<UUID, Integer>>> PAID = SinData.TYPES.register("wrath_paid",
            () -> AttachmentType.<Map<UUID, Integer>>builder(() -> new HashMap<>())
                    .serialize(Codec.unboundedMap(net.minecraft.core.UUIDUtil.STRING_CODEC, Codec.intRange(0, 28))
                            .xmap(HashMap::new, Map::copyOf)).build());

    static final class Wounds {
        static final Codec<Wounds> CODEC = RecordCodecBuilder.create(i -> i.group(
                KarmaWindow.CODEC.fieldOf("window").forGetter(w -> w.window),
                Codec.LONG.fieldOf("last_combat").forGetter(w -> w.lastCombat),
                Codec.LONG.fieldOf("next_hit").forGetter(w -> w.nextHit),
                Codec.intRange(0, 2).fieldOf("idle").forGetter(w -> w.idle)
        ).apply(i, Wounds::new));
        final KarmaWindow window;
        long lastCombat, nextHit;
        int idle;

        Wounds() { this(new KarmaWindow(), -1, 0, 0); }
        Wounds(KarmaWindow window, long lastCombat, long nextHit, int idle) {
            this.window = window;
            this.lastCombat = lastCombat;
            this.nextHit = nextHit;
            this.idle = idle;
        }

        void fight(long time) {
            lastCombat = time;
            idle = 0;
        }

        int claim(long time, int points, int remaining) {
            if (nextHit > time || remaining <= 0) return 0;
            nextHit = time + 30;
            if (lastCombat < 0) lastCombat = time;
            if (time - lastCombat > 200) {
                if (idle == 2) return 0;
                points = Math.round(points * (++idle == 1 ? .5f : .25f));
            }
            return window.claim(time, Math.min(points, remaining));
        }
    }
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
    long incarnate, frenzy, nextFuryHit, nextTrail, nextScorch, nextHeavy, nextBlock;
    float drained, directCleave;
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
        return p.getData(SinData.PLAYER).hasSkill(SinType.WRATH, id);
    }
    static float passive(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).passive(SinType.WRATH, id); }
    // Preserve the tuned default breakpoints; a server scale of 1 restores the native amounts.
    static float branchValue(ServerPlayer p, String id, float full, float reduced) {
        if (main(p)) return full;
        float scale = passive(p, id);
        return scale <= .45f ? reduced * scale / .45f : reduced + (full - reduced) * (scale - .45f) / .55f;
    }
    static float active(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).active(SinType.WRATH, id); }
    static boolean hasBranch(ServerPlayer p) {
        var d = p.getData(SinData.PLAYER);
        return d.mastered() && (d.paths().get(SinType.WRATH).unlocked().keySet().stream().anyMatch(SinData::branch)
                || d.chaoticUnlocked().stream().anyMatch(key -> key.startsWith("wrath:")));
    }
    static void leech(ServerPlayer p, float amount) {
        float hp = p.getHealth();
        p.heal(Math.min(12, amount));
        float gained = p.getHealth() - hp;
        if (gained <= 0) return;
        if (of(p).incarnate > now(p)) of(p).drained += gained;
        ProcFeed.emit(p, "leech", gained);
        com.sincrown.sin.CombatHud.hit(p, p, "heal", gained, 0x69FF99);
    }

    public static boolean boiling(ServerPlayer p) {
        return present(p) && of(p).boiling > now(p);
    }

    public static long counterUntil(ServerPlayer p) { return present(p) ? of(p).counter : 0; }
    public static long incarnateUntil(ServerPlayer p) { return present(p) ? of(p).incarnate : 0; }

    public static float incomingFactor(ServerPlayer p) {
        return (1 - power(p).guard()) * (1 - com.sincrown.envy.EnvyCombat.borrowedPower(p).guard())
                * (counterUntil(p) > now(p) ? .5f : 1f);
    }

    public static float missingFraction(float health, float maxHealth) {
        return Math.clamp(1f - health / maxHealth, 0f, .8f) / .8f;
    }

    public static float mainPower(float raw) {
        return .15f + .85f * raw;
    }

    public static float drainRate(float raw, boolean furnace, boolean edge, boolean incarnate) {
        if (incarnate) return .28f;
        float core = furnace ? .08f + .06f * raw : .06f + .04f * raw;
        return edge ? core + .06f : core;
    }

    public static Power power(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator()) return NONE;
        float raw = missingFraction(p.getHealth(), p.getMaxHealth());
        var path = p.getData(SinData.PLAYER).main().orElse(null);
        if (path != SinType.WRATH) {
            if (path == null || !equipped(p, MARK)) return NONE;
            float mark = raw * (float)SinWorldData.get(p.server).markMultiplier(p);
            return scaled(mark, .28f, .20f);
        }
        boolean peak = present(p) && of(p).incarnate > now(p);
        if (!peak && !knows(p, "wrath_awakening")) return NONE;
        float m = peak ? 1f : mainPower(raw);
        boolean braced = equipped(p, VAMBRACE);
        boolean furnace = peak || knows(p, "blood_furnace");
        float attack = m * (braced ? .95f : furnace ? .75f : .50f);
        float guard = m * (braced ? .56f : furnace ? .46f : .32f);
        attack *= com.sincrown.sin.KarmaScaling.primary(p, SinType.WRATH);
        guard *= com.sincrown.sin.KarmaScaling.defense(p, SinType.WRATH);
        return scaled(1, attack, Math.min(.75f, guard));
    }

    private static Power scaled(float missing, float attack, float guard) {
        float factor = missing * SinCrownConfig.WRATH_POWER.get().floatValue();
        return new Power(attack * factor, Math.min(.9f, guard * factor));
    }

    public static float bloodShield(ServerPlayer p) { return present(p) ? of(p).shield(now(p)) : 0; }
    public static int fury(ServerPlayer p) { return present(p) && of(p).frenzy > now(p) ? of(p).fury : 0; }

    public static void ward(ServerPlayer p, float amount) {
        of(p).grant(p, amount, false);
        of(p).refresh(p);
    }

    public static void ignite(ServerPlayer p, LivingEntity target) {
        of(p).brand(p, target, 2);
        target.igniteForSeconds(4);
    }

    public static int embers(ServerPlayer p, LivingEntity target) {
        var brand = present(p) ? of(p).brands.get(target) : null;
        return brand == null ? 0 : brand.count(now(p));
    }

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
        brands.computeIfAbsent(e, key -> new Brand()).molten = now(p) + 100;
        if (e.getData(MELTERS).add(p.getUUID())) {
            e.getAttribute(Attributes.ARMOR).addOrUpdateTransientModifier(new AttributeModifier(MOLTEN, -8, ADD_VALUE));
            com.sincrown.sin.CombatHud.hit(p, e, "strip", 8, 0xFF423D);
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
        if (com.sincrown.pride.Pride.aegis(p,amount)) return;
        long time = now(p);
        float limit = p.getHealth() < p.getMaxHealth() * .5f || anchored > time || saved && incarnate > time ? 24 : 16;
        // A high-health build should still receive a whole Roar shield, without stacking repeated casts.
        if (roar) limit = Math.max(limit, amount);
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
        bonus(p, Attributes.MOVEMENT_SPEED, (surge > time ? .25 * active(p, "fissure_leap") : 0) + (onTrail ? .15 * passive(p, "scorch_trail") : 0));
        bonus(p, Attributes.ATTACK_SPEED, (surge > time ? .3 * active(p, "fissure_leap") : 0)
                + (frenzy > time ? fury * branchValue(p, "relentless_fury", .08f, .035f) : 0));
        bonus(p, Attributes.KNOCKBACK_RESISTANCE, surge > time || anchored > time ? 1 : 0);
        bonus(p, Attributes.ATTACK_DAMAGE, rally > time ? .2 : 0);
        var power = power(p);
        if (power.attack() > 0 && (last == null || (int)(power.attack() * 10) > last.attack() / 10))
            ProcFeed.emit(p, "rage", power.attack() * 100, power.guard() * 100);
        if (!main(p) && !hasBranch(p) && power == NONE) return;
        var b = brands.get(focus);
        var hud = new WrathHudPayload(Math.round(power.attack * 100), Math.round(power.guard * 100),
                shield(time), boiling, fury, incarnate, undying, counter, surge, b == null ? -1 : focus.getId(),
                b == null ? 0 : b.count(time), equipped(p, VAMBRACE), b == null ? 0 : b.until);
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
