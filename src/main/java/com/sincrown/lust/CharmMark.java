package com.sincrown.lust;

import com.sincrown.network.LustLinksPayload;
import net.minecraft.world.entity.LivingEntity;

/** One caster/target edge. Never shared between casters, saved, or accepted from a client. */
public final class CharmMark {
    private final LustState owner;
    private final LivingEntity target;
    private float pain, lastAmount;
    private int duration, pulse;
    long expires, focused, exposed;
    boolean shallow;

    CharmMark(LustState owner, LivingEntity target) {
        this.owner = owner;
        this.target = target;
    }

    void renew(int ticks, boolean shallow) {
        this.shallow = shallow;
        duration = ticks;
        expires = owner.now() + ticks;
    }

    public LivingEntity target() { return target; }
    public float pain() { return Math.min(pain, owner.cap()); }
    public void expose(int ticks) { exposed = owner.now() + ticks; }
    public void add(float amount) {
        if (!shallow && Float.isFinite(amount) && amount >= 0) pain = Math.min(owner.cap(), pain + amount);
    }
    public float drain(float fraction) { return drainAmount(pain() * fraction); }
    public float drainAmount(float amount) {
        if (!Float.isFinite(amount)) return 0;
        float used = Math.clamp(amount, 0, pain());
        pain = pain() - used;
        return used;
    }

    void pulse(float actual) {
        lastAmount = actual;
        pulse++;
    }
    LustLinksPayload.Mark snapshot() {
        return new LustLinksPayload.Mark(target.getId(), pain(), expires, duration, pulse, lastAmount);
    }
}
