package com.sincrown.banquet;

import com.sincrown.gluttony.GluttonyState;
import com.sincrown.registry.ModSounds;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;

public final class MawAttendant extends BanquetMob {
    private long down, full;
    private int mouth, cooldown;
    public MawAttendant(EntityType<? extends MawAttendant> type, Level level) { super(type,level); }
    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingShieldBlockEvent e) -> {
            if (e.getBlocked() && e.getBlockedDamage()>0 && e.getEntity().getUseItem().is(Items.SHIELD)
                    && e.getDamageSource().getDirectEntity() instanceof MawAttendant m) m.choke();
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
            if (e.getEntity() instanceof MawAttendant m && m.level() instanceof ServerLevel)
                e.setNewDamage(e.getNewDamage()*(m.choked() ? 1.5f : m.sated() ? .75f : 1));
        });
    }
    boolean choked() { return down > level().getGameTime(); }
    boolean sated() { return full > level().getGameTime(); }
    @Override public FeastPower innateFeast() {
        if (choked()) return new FeastPower(0,0,0,1);
        return sated() ? new FeastPower(7,30,6,1.3f) : new FeastPower(2,6,2,1.05f);
    }
    public void choke() {
        if (mouth<=0 || !(level() instanceof ServerLevel) || choked()) return;
        down = level().getGameTime()+40;
        full = 0;
        mouth = 0;
        cooldown = 24;
        swell();
        getNavigation().stop();
        setDeltaMovement(0,getDeltaMovement().y,0);
        animate("choke",ModSounds.ATTENDANT_CHOKE.get());
    }
    @Override void fight(ServerLevel level, LivingEntity target) {
        if (choked()) { getNavigation().stop(); return; }
        if (cooldown>0) cooldown--;
        if (target==null || !target.isAlive() || !canAttack(target)) { mouth=0; return; }
        getLookControl().setLookAt(target,50,40);
        if (mouth>0) {
            if (mouth==9) {
                var delta = target.position().subtract(position()).multiply(1,0,1).normalize();
                setDeltaMovement(delta.scale(1.05).add(0,.25,0));
            }
            if (mouth<=9 && distanceToSqr(target)<5 && hasLineOfSight(target)) {
                boolean landed = target.hurt(damageSources().mobAttack(this),damage());
                if (choked()) return;
                if (landed) {
                    float drained = 0;
                    if (target instanceof ServerPlayer p) {
                        if (GluttonyState.shield(p)>0) drained = 4-GluttonyState.absorb(p,4);
                        else if (!GluttonyState.giant(p)) {
                            var food = p.getFoodData();
                            drained = Math.min(4,food.getFoodLevel());
                            food.setFoodLevel(food.getFoodLevel()-(int)drained);
                        }
                    }
                    if (drained>0) { full = level.getGameTime()+100; swell(); heal(3*drained); }
                }
                mouth=1;
            }
            if (--mouth==0) cooldown=36;
        } else if (distanceToSqr(target)<42 && cooldown==0 && hasLineOfSight(target)) {
            getNavigation().stop();
            mouth=16;
            animate("gorge",ModSounds.ATTENDANT_GORGE.get());
        } else if (tickCount%6==0) getNavigation().moveTo(target,1.1);
    }
    @Override protected SoundEvent getAmbientSound() { return ModSounds.ATTENDANT_IDLE.get(); }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ModSounds.ATTENDANT_HURT.get(); }
    @Override protected SoundEvent getDeathSound() { return ModSounds.ATTENDANT_DEATH.get(); }
}
