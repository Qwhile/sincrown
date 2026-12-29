package com.sincrown.firmament;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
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

/** Attackable cast objectives. Neither a missing chunk nor a discard counts as a kill. */
public final class LuciferLink extends PathfinderMob implements Enemy, GeoEntity {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(LuciferLink.class, EntityDataSerializers.INT);
    private UUID owner;
    private int orphanTicks;

    public LuciferLink(EntityType<? extends LuciferLink> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        setGlowingTag(true);
    }
    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MAX_ABSORPTION, 32)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.MOVEMENT_SPEED, 0).build();
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(OWNER, -1);
    }
    public int ownerId() { return entityData.get(OWNER); }
    public boolean mirror() { return getType() == FirmamentMob.MIRROR.get(); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }

    void bind(Lucifer boss, int party, int tier) {
        owner = boss.getUUID();
        entityData.set(OWNER, boss.getId());
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((mirror() ? 14 : 12) * (1+.3*(party-1)) * (1+.09*(tier-1)));
        setHealth(getMaxHealth());
    }
    // Destruction can run after the owner has already left the level's entity index.
    boolean belongsTo(Lucifer boss) { return boss.getUUID().equals(owner); }
    Lucifer master() {
        return owner != null && level() instanceof ServerLevel l && l.getEntity(owner) instanceof Lucifer boss
                && boss.isAlive() && boss.linked(getUUID()) ? boss : null;
    }
    @Override protected void customServerAiStep() {
        setDeltaMovement(Vec3.ZERO);
        var boss = master();
        if (boss == null) {
            entityData.set(OWNER, -1);
            if (++orphanTicks >= 40) discard();
        } else {
            orphanTicks = 0;
            entityData.set(OWNER, boss.getId());
        }
    }
    @Override public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        var boss = master();
        return boss != null && !boss.paused() && source.getEntity() instanceof ServerPlayer p
                && boss.eligible(p) && super.hurt(source, amount);
    }
    @Override public void die(DamageSource source) {
        var boss = master();
        super.die(source);
        if (dead && boss != null && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && source.getEntity() instanceof ServerPlayer p && boss.eligible(p)) boss.sever(this);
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
        var idle = RawAnimation.begin().thenLoop("animation." + (mirror() ? "pride_mirror_crown" : "sin_pillar_core") + ".idle");
        controllers.add(new AnimationController<>(this, "pulse", 0, state -> state.setAndContinue(idle)));
    }
}
