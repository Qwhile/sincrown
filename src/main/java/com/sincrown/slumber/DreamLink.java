package com.sincrown.slumber;

import com.sincrown.sloth.SlothDamage;
import com.sincrown.sloth.SlothInput;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Floating, attackable cast objectives. Neither a missing chunk nor a discard counts as a kill. */
public final class DreamLink extends PathfinderMob implements Enemy, GeoEntity {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private UUID owner;
    private int orphanTicks;
    private boolean breaking;

    public DreamLink(EntityType<? extends DreamLink> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        setGlowingTag(true);
    }
    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MAX_ABSORPTION, 32)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.MOVEMENT_SPEED, 0).build();
    }
    public boolean core() { return getType() == SlumberMob.CORE.get(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }

    void bind(Belphegor boss, int party, int tier) {
        owner = boss.getUUID();
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((core() ? 14 : 18) * (1+.3*(party-1)) * (1+.09*(tier-1)));
        setHealth(getMaxHealth());
    }
    // Destruction can run after the owner has already left the level's entity index.
    boolean belongsTo(Belphegor boss) { return boss.getUUID().equals(owner); }
    Belphegor master() {
        return owner != null && level() instanceof ServerLevel l && l.getEntity(owner) instanceof Belphegor boss
                && boss.isAlive() && boss.linked(getUUID()) ? boss : null;
    }
    @Override protected void customServerAiStep() {
        setDeltaMovement(Vec3.ZERO);
        if (master() != null) orphanTicks = 0;
        else if (++orphanTicks >= 40) discard();
    }

    // Only the validated heavy cleave, Midas Touch and armor strip call this hook.
    public static void intercept(ServerPlayer p, LivingEntity target) {
        if (!(target instanceof DreamLink link) || !p.server.isSameThread() || !link.isAlive()
                || !link.core() || link.breaking) return;
        var boss = link.master();
        if (boss == null || !boss.eligible(p)) return;
        link.breaking = true;
        link.invulnerableTime = 0;
        try { link.hurt(p.damageSources().playerAttack(p), link.getMaxHealth()*4); }
        finally { link.breaking = false; }
    }
    @Override public boolean hurt(DamageSource src, float amount) {
        if (src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(src, amount);
        var boss = master();
        if (boss == null || !(src.getEntity() instanceof ServerPlayer p) || !boss.eligible(p)) return false;
        if (core() && amount > 0 && src.is(SlothDamage.PRESSURE) && SlothInput.tappingSlump(p)) {
            invulnerableTime = 0;
            amount = Math.max(amount, getMaxHealth()*4);
        }
        return super.hurt(src, amount);
    }
    @Override public void die(DamageSource source) {
        var boss = master();
        super.die(source);
        if (dead && boss != null && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) boss.sever(this);
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID("owner", owner);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        var idle = RawAnimation.begin().thenLoop("animation." + (core() ? "waking_core" : "proxy_anchor") + ".idle");
        controllers.add(new AnimationController<>(this, "pulse", 0, state -> state.setAndContinue(idle)));
    }
}
