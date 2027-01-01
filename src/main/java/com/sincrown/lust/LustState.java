package com.sincrown.lust;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.network.LustHudPayload;
import com.sincrown.network.LustLinksPayload;
import com.sincrown.registry.LustItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.PacketDistributor;
import static com.sincrown.sin.SinType.LUST;

/** Transient graph owned by the server player. Only the karma window survives death. */
public final class LustState {
    static final float SHIELD_CAP = 26;
    private static final Supplier<AttachmentType<LustState>> STATE = SinData.TYPES.register("lust_state",
            () -> AttachmentType.builder(holder -> new LustState((ServerPlayer) holder)).build());
    private static final Supplier<AttachmentType<KarmaWindow>> WINDOW = SinData.TYPES.register("lust_karma",
            () -> AttachmentType.builder(KarmaWindow::new).serialize(KarmaWindow.CODEC).copyOnDeath().build());
    private final ServerPlayer p;
    private final Map<LivingEntity, CharmMark> links = new LinkedHashMap<>();
    private LivingEntity looking;
    private int gaze, missed;
    private long theaterEnd, shieldEnd, nextDetonation, nextTransfer, nextMark, relayGaze;
    long dashEnd, immuneEnd;
    private float shield, credit;
    private record Recovery(long tick, float amount) {}
    private final Deque<Recovery> recovered = new ArrayDeque<>();
    private LustHudPayload hud;
    private LustLinksPayload sent;

    private LustState(ServerPlayer owner) { p = owner; }
    static void register() {}
    public static LustState of(ServerPlayer p) { return p.getData(STATE); }
    static LustState existing(ServerPlayer p) { return p.hasData(STATE) ? of(p) : null; }
    private SinData data() { return p.getData(SinData.PLAYER); }
    public long now() { return p.server.overworld().getGameTime(); }
    boolean main() { return data().main().orElse(null) == LUST; }
    boolean awake() { return data().hasSkill(LUST, "lust_awakening"); }
    private boolean bond() { return data().hasSkill(LUST, "crimson_bond"); }
    private boolean thread() { return passive("unbroken_thread") > 0; }
    public int range() { return thread() ? 28 : 20; }
    public int gaze() { return gaze; }
    public boolean active() { return theaterEnd != 0; }
    public float passive(String id) { return data().passive(LUST, id); }
    static float scale() { return SinCrownConfig.LUST_POWER.get().floatValue(); }
    public float power() {
        return activeScale() * (float)KarmaScaling.primary(p, LUST);
    }
    float activeScale() { return scale() * (main() ? 1 : SinCrownConfig.CROSS_ACTIVE.get().floatValue()); }
    public float cap() {
        if (main() && !bond()) return 0;
        return (45 + 3 * SkillPower.attack(p)) * (float)KarmaScaling.primary(p, LUST);
    }
    public int limit() {
        if (!main()) return 2;
        if (active()) return Integer.MAX_VALUE;
        return (bond() ? 4 : 3) + (LustItems.relic(p) ? 1 : 0);
    }
    public void focus(CharmMark m) {
        links.values().forEach(edge -> edge.focused = 0);
        m.focused = now() + 40;
    }
    public void dash() { dashEnd = now() + 60; }
    float vulnerability(CharmMark m, boolean solo) {
        float bonus = m.exposed > now() ? .15f : 0;
        return bonus + (active() && solo ? .20f : 0);
    }
    void leech(LivingEntity target, float loss) {
        float talent = passive("velvet_leech");
        if (talent <= 0) return;
        long time = now();
        while (!recovered.isEmpty() && recovered.peekFirst().tick <= time - 20) recovered.removeFirst();
        float left = 10;
        for (var r : recovered) left -= r.amount;
        float gain = Math.min(left, loss * .25f * talent * scale());
        if (!(gain > 0)) return;
        recovered.addLast(new Recovery(time, gain));
        if (target instanceof ServerPlayer ally && p.isAlliedTo(ally)) {
            shield(gain);
            if (ally.isAlive()) of(ally).shield(gain);
        } else p.heal(gain);
    }
    public void invulnerable(int ticks) { immuneEnd = now() + ticks; }
    public void shield(float amount) {
        if (com.sincrown.pride.Pride.aegis(p, amount)) return;
        if (!SinDamage.positive(amount)) return;
        shield = Math.min(SHIELD_CAP, shield() + amount);
        shieldEnd = now() + 120;
    }
    public float shield() { return shieldEnd > now() ? shield : 0; }
    float absorb(float damage) {
        float used = Math.min(shield(), damage);
        shield -= used;
        return damage - used;
    }

    public boolean canMark(LivingEntity target) {
        if (target == null || target == p || !target.isAlive() || target.isSpectator() || target.isRemoved()
                || target.level() != p.level() || !p.isAlive() || p.isSpectator()) return false;
        boolean allowAllies = SinCrownConfig.LUST_ALLOW_ALLY_TRANSFER.get();
        // Transfer damage has no player source. Check PvP here, including for existing links.
        if (target instanceof ServerPlayer other)
            return !other.isCreative() && (p.isAlliedTo(other) ? allowAllies : SinTargets.canTarget(p, other));
        return allowAllies || SinTargets.canTarget(p, target);
    }
    private boolean near(LivingEntity e) { return p.distanceToSqr(e) <= range() * range(); }
    private boolean valid(CharmMark m) {
        return m != null && now() < m.expires && canMark(m.target()) && near(m.target())
                && (!m.shallow || LustItems.mark(p));
    }
    public List<CharmMark> marks() { return links.values().stream().filter(this::valid).toList(); }
    CharmMark raw(LivingEntity target) { return links.get(target); }
    public CharmMark get(LivingEntity target) {
        var m = raw(target);
        return valid(m) ? m : null;
    }
    private boolean evict(boolean shrinking) {
        var shortest = Comparator.comparingLong((CharmMark m) -> m.expires);
        var victim = links.values().stream().filter(m -> !SinTargets.isBoss(m.target())).min(shortest);
        if (victim.isEmpty() && shrinking) victim = links.values().stream().min(shortest);
        return victim.isPresent() && links.remove(victim.get().target()) != null;
    }
    private void trim() {
        int limit = limit();
        while (links.size() > limit) evict(true);
    }
    public CharmMark mark(LivingEntity target) { return mark(target, false); }
    private CharmMark mark(LivingEntity target, boolean shallow) {
        if (!canMark(target) || !near(target)) return null;
        var m = raw(target);
        if (m != null && !valid(m)) { expire(m); m = null; }
        if (m == null) {
            if (links.size() >= limit()) {
                prune();
                if (links.size() >= limit() && !evict(false)) return null;
            }
            m = new CharmMark(this, target);
            links.put(target, m);
        } else if (shallow && !m.shallow) return null;
        m.renew(shallow ? 160 : LustItems.relic(p) ? 400 : 300, shallow);
        return m;
    }
    public void forceMark(LivingEntity e) { nextMark = 0; if (e != null) shallow(e); }
    void shallow(LivingEntity e) {
        if (main() || data().main().isEmpty() || now() < nextMark || !LustItems.mark(p) || !SinTargets.canTarget(p, e)) return;
        if (mark(e, true) != null) {
            nextMark = now() + 200;
            SinResonanceManager.proc(p, e, LUST);
            ModSounds.lust(p, "mark");
        }
    }
    public float rate() { return rate(marks()); }
    float rate(List<CharmMark> marks) {
        int n = marks.size();
        if (n == 0) return 0;
        if (active()) return Math.min(.75f, .75f * scale());
        if (!main()) {
            float fraction = n > 1 ? .18f : marks.getFirst().shallow ? .15f : .12f;
            if (marks.stream().anyMatch(m -> m.shallow)) fraction *= SinWorldData.get(p.server).markMultiplier(p);
            return Math.min(.60f, fraction * scale());
        }
        float fraction = switch (n) { case 1 -> .35f; case 2 -> .42f; case 3 -> .48f; case 4 -> .54f; default -> .58f; };
        return Math.min(.65f, fraction * (float)KarmaScaling.defense(p, LUST) * scale());
    }

    /** Intersect the actual eye ray with entity boxes, clipped to the first solid block. */
    public LivingEntity aim(double distance) {
        Vec3 eye = p.getEyePosition(), ray = p.getLookAngle().scale(distance);
        Vec3 end = p.level().clip(new ClipContext(eye, eye.add(ray), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, p)).getLocation();
        LivingEntity closest = null;
        double best = eye.distanceToSqr(end);
        for (var e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().expandTowards(ray).inflate(1), this::canMark)) {
            var box = e.getBoundingBox().inflate(e.getPickRadius());
            Vec3 hit = box.contains(eye) ? eye : box.clip(eye, end).orElse(null);
            if (hit == null || !near(e)) continue;
            double d = eye.distanceToSqr(hit);
            if (d <= best) { closest = e; best = d; }
        }
        return closest;
    }
    private int required() { return thread() ? 24 : 40; }
    private void look() {
        LivingEntity target = aim(range());
        if (target == null) {
            if (++missed > 7 && gaze > 0 && --gaze == 0) looking = null;
            return;
        }
        missed = 0;
        if (target != looking) { looking = target; gaze = 0; }
        boolean relay = now() < relayGaze && hostile(target) && get(target) == null;
        if (++gaze >= (relay ? 6 : required())) {
            if (mark(target) != null) {
                if (relay) relayGaze = 0;
                ModSounds.lust(p, "mark");
            }
            gaze = 0;
            looking = null;
        }
    }

    public void theater() {
        if (!main() || active()) return;
        looking = null;
        missed = gaze = 0;
        theaterEnd = now() + 240;
        CrossSkills.crown(p, LUST, theaterEnd);
        gather();
        ModSounds.lust(p, "theater");
    }
    private void gather() {
        LustSkillFx.theater(p, theaterEnd - now());
        for (var e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(14), this::canMark)) {
            if (p.distanceToSqr(e) <= 196 && (get(e) == null || now() % 20 == 0)) mark(e);
        }
    }
    public void finish() {
        if (!active()) return;
        theaterEnd = 0;
        CrossSkills.closeTheater(p);
        LustSkills.finale(p);
        trim();
    }

    public void resonanceKarma(LivingEntity target, int points) {
        if (hostile(target)) award(points);
    }
    private void award(int amount) {
        if (!awake() || !p.isAlive() || p.isSpectator() || p.isRemoved()) return;
        int paid = p.getData(WINDOW).claim(now(), amount);
        if (paid > 0) SinEngine.karma(p, LUST, paid, true);
    }
    static boolean hostile(LivingEntity target) { return target instanceof Enemy || SinTargets.isElite(target); }
    void transferred(LivingEntity target, float actual) {
        if (!hostile(target)) return;
        credit += actual;
        if (credit >= 6 && now() >= nextTransfer) {
            credit -= 6;
            nextTransfer = now() + 30;
            award(2);
        }
    }
    public void detonated() {
        if (now() < nextDetonation) return;
        nextDetonation = now() + 40;
        award(3);
    }
    void breakLink(CharmMark m) { links.remove(m.target(), m); }
    public void death(CharmMark m, boolean eligible) {
        if (m == null || !links.remove(m.target(), m) || m.shallow || now() >= m.expires || !near(m.target())) return;
        if (hostile(m.target())) award(SinTargets.isElite(m.target()) ? 10 : 4);
        if (bond()) {
            if (main() && eligible && hostile(m.target())) relayGaze = now()+60;
            p.heal(4 * scale());
            shield(6 * scale());
            ModSounds.lust(p, "death");
        }
        float talent = passive("devoted_finale");
        if (eligible && talent > 0) {
            long time = now();
            SinEngine.update(p, d -> {
                var path = d.paths().get(LUST);
                long left = Math.max(0, path.cooldowns().getOrDefault("thorn_kiss", time) - time);
                return d.update(LUST, path.refund(time, Math.round(left * .5f * talent), "thorn_kiss"));
            });
            marks().stream().filter(other -> !other.shallow).max(Comparator.comparingDouble(other -> other.target().getHealth()))
                    .ifPresent(other -> other.add(m.pain() * .60f * talent));
        }
    }
    private void expire(CharmMark m) {
        var e = m.target();
        if (e.isDeadOrDying()) { death(m, false); return; }
        breakLink(m);
        if (m.pain() >= 15 && (now() >= m.expires || !near(e) || e.level() != p.level())) {
            LustTransferDamage.backlash(p, LustItems.relic(p) ? 1.5f : 3);
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60));
            ModSounds.lust(p, "backlash");
        }
    }
    private void prune() {
        for (var m : List.copyOf(links.values())) if (!valid(m)) expire(m);
    }
    public void tick() {
        if (!p.isAlive() || p.isSpectator()) { clear(p); return; }
        if (!links.isEmpty()) prune();
        if (active()) {
            if (now() >= theaterEnd) finish(); else gather();
        } else {
            if (!links.isEmpty()) trim();
            if (awake()) look();
            else { gaze = 0; looking = null; }
        }
        if (awake() || !links.isEmpty() || hud != null || shield() > 0) sync();
    }
    private void sync() {
        var valid = marks();
        var next = new LustHudPayload(looking == null ? -1 : looking.getId(), gaze, required(),
                active() ? -1 : limit(), rate(valid), shield(), theaterEnd);
        if (!next.equals(hud)) {
            PacketDistributor.sendToPlayer(p, next);
            hud = next;
        }
        broadcast(valid);
    }
    // Broadcast the hit snapshot before dead links disappear, including multiple hits in one tick.
    void broadcast(List<CharmMark> valid) {
        if (valid.isEmpty() && sent == null) return;
        int focus = valid.stream().filter(m -> m.focused > now()).mapToInt(m -> m.target().getId()).findFirst().orElse(-1);
        var snapshot = new LustLinksPayload(p.getId(), range(), cap(), focus, valid.stream().map(CharmMark::snapshot).toList());
        if (!snapshot.equals(sent)) PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, snapshot);
        sent = valid.isEmpty() ? null : snapshot;
    }
    void track(ServerPlayer viewer) {
        if (sent != null) PacketDistributor.sendToPlayer(viewer, sent);
    }
    public static void clear(ServerPlayer p) {
        var s = existing(p);
        if (s == null) return;
        if (s.active()) CrossSkills.closeTheater(p);
        p.removeData(STATE);
        if (s.sent != null) PacketDistributor.sendToPlayersTrackingEntityAndSelf(p,
                new LustLinksPayload(p.getId(), 20, 0, -1, List.of()));
        if (s.hud != null) PacketDistributor.sendToPlayer(p, new LustHudPayload(-1, 0, 40, 0, 0, 0, 0));
    }
}
