package com.sincrown.sloth;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.network.SlothHudPayload;
import com.sincrown.network.SlothFieldPayload;
import com.sincrown.registry.ModSounds;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.KarmaScaling;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import static com.sincrown.sin.SinType.SLOTH;

/** Only the payment window persists. Priming is never deposited in the real meter. */
public final class SlothState {
    static final Supplier<AttachmentType<SlothState>> STATE = SinData.TYPES.register("sloth_state",
            () -> AttachmentType.builder(SlothState::new).build());
    private static final AttributeModifier SLOW = new AttributeModifier(SinCrown.id("sloth_stance"), -.8,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final AttributeModifier ANCHOR = new AttributeModifier(SinCrown.id("sloth_anchor"), 1,
            AttributeModifier.Operation.ADD_VALUE);
    float charge, shield, guard, pain, budget, echo, refund;
    int radius, overflowTicks;
    long quiet, shieldUntil, guardUntil, anchorUntil, freeUntil, cloudUntil, nextPoise, ultimateUntil, lockUntil;
    int still, jumps, idle, serial, sequence;
    private long liftUntil, nextLaunch;
    private double liftY;
    boolean hasSequence, releasing, casting;
    final Object lifetime = new Object();
    Object volleyKey;
    SlothDamage.Volley volley;
    boolean stance, markReady, full;
    Vec3 lastPos;
    SlothInput.Hold hold;
    private SlothHudPayload last;
    static void register() { SlothKarma.register(); }
    SlothFieldPayload fieldPacket(ServerPlayer p) {
        return new SlothFieldPayload(p.getId(), radius, Math.clamp(ultimateUntil - now(p), 0, 240));
    }
    void broadcast(ServerPlayer p) {
        PacketDistributor.sendToPlayersTrackingEntity(p, fieldPacket(p));
    }
    public static SlothState of(ServerPlayer p) { return p.getData(STATE); }
    static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }
    static boolean awake(ServerPlayer p) { return p.getData(SinData.PLAYER).hasSkill(SLOTH, "sloth_awakening"); }
    static float passive(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).passive(SLOTH, id); }
    public static float charge(ServerPlayer p) { return of(p).charge; }
    public static boolean stance(ServerPlayer p) { return of(p).stance; }
    public static boolean ultimate(ServerPlayer p) { return of(p).ultimateUntil > now(p); }
    public static float shield(ServerPlayer p) { return of(p).shieldUntil > now(p) ? of(p).shield : 0; }
    public static void cloud(ServerPlayer p, int ticks) {
        of(p).cloudUntil = Math.max(of(p).cloudUntil, now(p) + ticks);
    }
    /** A cloud can be reached by stepOn, fallOn and the tick fallback in one server tick. */
    public static boolean launch(ServerPlayer p, boolean rising) {
        var s = of(p);
        if (s.nextLaunch > now(p)) return false;
        s.nextLaunch = now(p) + 4;
        s.liftUntil = rising ? now(p) + 32 : 0;
        s.liftY = p.getY();
        return true;
    }
    public static float landing(ServerPlayer p, float distance) {
        var s = of(p);
        if (s.liftUntil <= now(p)) return distance;
        s.liftUntil = 0;
        // Remove only the lift's own arc, never a cliff below the launch pad.
        float drop = (float)Math.max(0, s.liftY - p.getY());
        return Math.min(distance, Math.max(drop, distance - 7));
    }
    public static float effective(ServerPlayer p) {
        var s = of(p);
        if (!s.stance) return s.charge;
        int t = Math.max(0, s.hold.elapsed(p) - 5);
        return Math.min(100, s.charge + 1.8f * (float)KarmaScaling.primary(p, SLOTH) * t + Math.min(40, 2*t)
                + s.pain * (1.5f + .75f * passive(p, "deferred_pain")));
    }
    public static float reduction(ServerPlayer p) {
        var s = of(p);
        float guard = s.guardUntil > now(p) ? s.guard : 0;
        if (!s.stance) return guard;
        boolean veil = s.hold.id().equals("stasis_veil");
        float factor = p.getData(SinData.PLAYER).active(SLOTH, s.hold.id());
        float block = Math.min(veil ? .85f : .80f, (veil ? .65f : .55f) * SlothPower.defense(p) * factor);
        return 1 - (1 - block) * (1 - guard);
    }
    static void protect(ServerPlayer p, float amount, int ticks) {
        if (com.sincrown.pride.Pride.aegis(p,amount)) return;
        var s = of(p);
        s.shield = Math.max(shield(p), amount);
        s.shieldUntil = Math.max(s.shieldUntil, now(p) + ticks);
        sync(p);
    }
    static void attributes(ServerPlayer p) {
        var s = of(p);
        var speed = p.getAttribute(Attributes.MOVEMENT_SPEED);
        var kb = p.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        if (s.stance) speed.addOrUpdateTransientModifier(SLOW); else speed.removeModifier(SLOW.id());
        if (s.stance || s.anchorUntil > now(p)) kb.addOrUpdateTransientModifier(ANCHOR); else kb.removeModifier(ANCHOR.id());
    }
    public static void activity(ServerPlayer p) {
        var s = of(p);
        s.quiet = now(p) + 12;
        s.still = s.idle = 0;
    }
    private boolean exempt(ServerPlayer p) {
        return Math.max(freeUntil, cloudUntil) > now(p) || ultimate(p);
    }
    private float loss(ServerPlayer p) {
        return (1 - .3f * passive(p, "cloud_drift")) * (SlothItems.relic(p) ? .75f : 1);
    }
    static void jump(ServerPlayer p) {
        var s = of(p);
        if (!awake(p) || s.hold != null || s.exempt(p)) return;
        if (s.jumps > 0) s.jumps = 24;
        else {
            s.jumps = 12;
            if (!p.isSprinting() && !p.isSwimming() && !p.isFallFlying()) s.charge = Math.max(0, s.charge - 5*s.loss(p));
        }
    }
    private void move(ServerPlayer p, long time) {
        boolean stillNow = (lastPos == null || lastPos.distanceToSqr(p.position()) < 1e-6) && (p.onGround() || cloudUntil > time);
        boolean fast = p.isSprinting() || p.isSwimming() || p.isFallFlying() || jumps > 12;
        if (jumps > 0) jumps--;
        still = !fast && stillNow && time >= quiet ? still + 1 : 0;
        if (still >= 40 && time >= nextPoise && passive(p, "inert_poise") > 0) {
            protect(p, 4 * SlothPower.defense(p), 120);
            nextPoise = time + 120;
        }
        if (!fast && time >= quiet && charge >= 100 && p.onGround() && p.getMainHandItem().is(SlothItems.HAMMER.get())) {
            if (++overflowTicks >= 4) {
                SlothItems.recharge(p, 1);
                overflowTicks = 0;
            }
        } else overflowTicks = 0;
        if (fast && !exempt(p)) charge = Math.max(0, charge - .8f * loss(p));
        else if (time >= quiet && charge < 100) {
            float rate = (still > 0 ? 12 : 6) + (cloudUntil > time ? 3 : 0);
            charge = Math.min(100, charge + rate / 20 * (SlothItems.relic(p) ? 1.2f : 1) * (ultimate(p) ? 2.5f : 1));
        }
    }
    static boolean wearsMark(ServerPlayer p) {
        var main = p.getData(SinData.PLAYER).main();
        return main.isPresent() && main.get() != SLOTH && SlothItems.mark(p);
    }
    static void tick(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.isRemoved()) { clear(p); return; }
        var s = of(p);
        long time = now(p);
        if (s.anchorUntil > 0 && s.anchorUntil <= time) {
            s.anchorUntil = 0;
            attributes(p);
        }
        if (s.ultimateUntil > 0 && s.ultimateUntil <= time) SlothCombat.finish(p);
        else if (ultimate(p)) SlothCombat.field(p, time % 5 == 0);
        if (!wearsMark(p)) { s.idle = 0; s.markReady = false; }
        else if (!s.markReady && ++s.idle >= 60) { s.markReady = true; sync(p); }
        if (s.hold != null) SlothInput.tick(p);
        else if (awake(p)) s.move(p, time);
        s.lastPos = p.position();
        boolean full = effective(p) >= 100;
        if (full && !s.full) { ModSounds.sloth(p, "full"); sync(p); }
        s.full = full;
        if (time % (s.stance ? 2 : 5) == 0) sync(p);
    }
    private SlothHudPayload packet(ServerPlayer p, long tick) {
        return new SlothHudPayload(tick, charge, effective(p), stance, hold == null ? 0 : hold.slot(),
                hold == null ? 0 : hold.elapsed(p), reduction(p), shield(p), ultimateUntil, refund, serial, markReady,
                radius, budget, echo, SlothPower.bonus(p, effective(p)));
    }
    static void sync(ServerPlayer p) {
        var s = of(p);
        var sample = s.packet(p, 0);
        if (sample.equals(s.last)) return;
        s.last = sample;
        PacketDistributor.sendToPlayer(p, s.packet(p, now(p)));
    }
    public static void clear(ServerPlayer p) {
        if (!p.hasData(STATE)) return;
        var old = of(p);
        if (old.radius > 0) {
            old.radius = 0;
            old.broadcast(p);
        }
        p.removeData(STATE);
        p.getAttribute(Attributes.MOVEMENT_SPEED).removeModifier(SLOW.id());
        p.getAttribute(Attributes.KNOCKBACK_RESISTANCE).removeModifier(ANCHOR.id());
        if (old.last != null) PacketDistributor.sendToPlayer(p, new SlothHudPayload(now(p),0,0,false,0,0,0,0,0,0,0,false,0,0,0,0));
    }
}
