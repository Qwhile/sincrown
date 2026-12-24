package com.sincrown.fissure;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

/** A living target tethered to one cast. Only a confirmed death can sever a link. */
public final class BloodLink extends PathfinderMob implements GeoEntity, Enemy {
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(BloodLink.class, EntityDataSerializers.INT);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private UUID owner;
    private int orphanTicks, brittle;

    public BloodLink(EntityType<? extends BloodLink> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
    }

    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 36).add(Attributes.MOVEMENT_SPEED, 0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).build();
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(OWNER, -1);
    }

    public boolean pylon() { return getType() == FissureMob.PYLON.get(); }
    public int ownerId() { return entityData.get(OWNER); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }

    void bind(BloodFurnaceBehemoth boss, int party, int tier) {
        owner = boss.getUUID();
        entityData.set(OWNER, boss.getId());
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((pylon() ? 28 : 36)*(1+.35*(party-1))*(1+.14*(tier-1)));
        setHealth(getMaxHealth());
    }

    BloodFurnaceBehemoth master() {
        return owner != null && level() instanceof ServerLevel l && l.getEntity(owner) instanceof BloodFurnaceBehemoth b
                && b.isAlive() && b.linked(getUUID()) ? b : null;
    }

    public void brittle(ServerPlayer p) {
        var b = master();
        if (b != null && !pylon() && b.eligible(p)) {
            brittle = 100;
            setGlowingTag(true);
        }
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        if (source.getEntity() instanceof BloodFurnaceBehemoth) return false;
        return super.hurt(source, brittle > 0 ? damage*2 : damage);
    }

    @Override public void die(DamageSource source) {
        var boss = master();
        super.die(source);
        if (dead && boss != null) boss.sever(this);
    }

    @Override protected void customServerAiStep() {
        if (brittle > 0 && --brittle == 0) setGlowingTag(false);
        var b = master();
        if (b == null) {
            if (++orphanTicks >= 40) discard();
            return;
        }
        orphanTicks = 0;
        entityData.set(OWNER, b.getId());
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putInt("brittle", brittle);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("owner")) owner = tag.getUUID("owner");
        brittle = tag.getInt("brittle");
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        var pulse = RawAnimation.begin().thenLoop("animation." + (pylon() ? "flesh_pylon" : "boiling_vesicle") + ".idle");
        controllers.add(new AnimationController<>(this, "pulse", 0, state -> state.setAndContinue(pulse)));
    }
}
