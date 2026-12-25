package com.sincrown.banquet;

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
public final class BanquetLink extends PathfinderMob implements GeoEntity, Enemy {
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(BanquetLink.class, EntityDataSerializers.INT);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private UUID owner;
    private int orphanTicks;
    private boolean shattering;

    public BanquetLink(EntityType<? extends BanquetLink> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        setGlowingTag(true);
    }

    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 36).add(Attributes.MOVEMENT_SPEED, 0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).build();
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(OWNER, -1);
    }

    public boolean gland() { return getType() == BanquetMob.GLAND.get(); }
    public int ownerId() { return entityData.get(OWNER); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }

    void bind(StarEaterBeelzebub boss, int party, int tier) {
        owner = boss.getUUID();
        entityData.set(OWNER, boss.getId());
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((gland() ? 22 : 16)*(1+.35*(party-1))*(1+.14*(tier-1)));
        setHealth(getMaxHealth());
    }

    StarEaterBeelzebub master() {
        return owner != null && level() instanceof ServerLevel l && l.getEntity(owner) instanceof StarEaterBeelzebub b
                && b.isAlive() && b.linked(getUUID()) ? b : null;
    }

    /** Only validated skill hits may shatter a morsel; glands require actual damage. */
    public static void intercept(ServerPlayer p, LivingEntity target) {
        if (!p.server.isSameThread()) return;
        if (target instanceof StarEaterBeelzebub boss) boss.intercept(p);
        if (target instanceof BanquetLink link) link.shatter(p);
    }

    static int interceptNearby(ServerPlayer p, double radius) {
        int count = 0;
        for (var link : p.serverLevel().getEntitiesOfClass(BanquetLink.class, p.getBoundingBox().inflate(radius)))
            if (link.distanceToSqr(p) <= radius*radius && link.shatter(p)) count++;
        return count;
    }

    boolean shatter(ServerPlayer p) {
        var boss = master();
        if (shattering || !isAlive() || gland() || boss == null || !boss.eligible(p)) return false;
        invulnerableTime = 0;
        shattering = true;
        try {
            hurt(p.damageSources().playerAttack(p), getMaxHealth()*4);
            return !isAlive();
        } finally { shattering = false; }
    }

    @Override public boolean hurt(DamageSource source, float damage) {
        return !(source.getEntity() instanceof StarEaterBeelzebub) && super.hurt(source, damage);
    }

    @Override public void die(DamageSource source) {
        var boss = master();
        super.die(source);
        if (dead && boss != null) boss.sever(this);
    }

    @Override protected void customServerAiStep() {
        var b = master();
        if (b == null) {
            if (++orphanTicks >= 40) discard();
            return;
        }
        orphanTicks = 0;
        setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        if (!gland()) {
            // Recompute the remaining segment after a reload, never advance during a pause.
            int ticks = b.flightTicks();
            if (ticks > 0) setPos(position().lerp(b.maw().add(0,-getBbHeight()/2,0), 1.0/ticks));
        }
        entityData.set(OWNER, b.getId());
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID("owner", owner);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("owner")) owner = tag.getUUID("owner");
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        var pulse = RawAnimation.begin().thenLoop("animation." + (gland() ? "gastric_gland" : "star_morsel") + ".idle");
        controllers.add(new AnimationController<>(this, "pulse", 0, state -> state.setAndContinue(pulse)));
    }
}
