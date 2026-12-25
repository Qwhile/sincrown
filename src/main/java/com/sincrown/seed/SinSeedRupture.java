package com.sincrown.seed;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.sin.SinPath;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredRegister;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Disposable visual; only the host attachment owns the actual transformation. */
public final class SinSeedRupture extends Entity implements GeoEntity {
    static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final Supplier<EntityType<SinSeedRupture>> TYPE = TYPES.register("sin_seed_rupture", () ->
            EntityType.Builder.<SinSeedRupture>of(SinSeedRupture::new, MobCategory.MISC).sized(.8f, 1.6f)
                    .noSave().noSummon().clientTrackingRange(10).build("sincrown:sin_seed_rupture"));
    private static final EntityDataAccessor<Integer> HOST = SynchedEntityData.defineId(SinSeedRupture.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(SinSeedRupture.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> RADIUS = SynchedEntityData.defineId(SinSeedRupture.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DELAY = SynchedEntityData.defineId(SinSeedRupture.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(SinSeedRupture.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Boolean> PRIME = SynchedEntityData.defineId(SinSeedRupture.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<org.joml.Vector3f> OFFSET = SynchedEntityData.defineId(SinSeedRupture.class, EntityDataSerializers.VECTOR3);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private SinSeedRupture(EntityType<? extends SinSeedRupture> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    SinSeedRupture(ServerLevel level, LivingEntity host, SinSeed.Grade grade, SinSeed.Hatch hatch) {
        this(TYPE.get(), level);
        moveTo(host.getX(), host.getY(), host.getZ(), host.getYRot(), 0);
        entityData.set(HOST, host.getId());
        entityData.set(COLOR, SinPath.get(hatch.path()).accent());
        entityData.set(START, hatch.start());
        entityData.set(PRIME, grade == SinSeed.Grade.PRIME);
        entityData.set(DELAY, hatch.delay());
        if (prime() && hatch.origin().isEmpty()) entityData.set(RADIUS, SinCrownConfig.SIN_SEED_PRIME_RADIUS.get());
        hatch.origin().ifPresent(from -> entityData.set(OFFSET, from.subtract(position()).toVector3f()));
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(HOST, -1).define(COLOR, 0xffffff).define(START, 0L).define(PRIME, false)
                .define(RADIUS, 0).define(DELAY, 0).define(OFFSET, new org.joml.Vector3f());
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    public Entity host() { return level().getEntity(entityData.get(HOST)); }
    public int color() { return entityData.get(COLOR); }
    public boolean prime() { return entityData.get(PRIME); }
    public int radius() { return entityData.get(RADIUS); }
    public int delay() { return entityData.get(DELAY); }
    public Vec3 origin() { return position().add(new Vec3(entityData.get(OFFSET))); }
    public int age() { return (int)(level().getGameTime() - entityData.get(START)); }
    public int duration() { return (prime() ? SinSeed.Grade.PRIME : SinSeed.Grade.GUILTY).duration(); }

    @Override public void tick() {
        super.tick();
        if (level() instanceof ServerLevel && (age() >= duration() + (radius() > 0 ? 14 : 2)
                || (age() < duration() && host() == null))) discard();
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        var regular = RawAnimation.begin().thenPlay("animation.sin_seed_rupture.rupture");
        var intense = RawAnimation.begin().thenPlay("animation.sin_seed_rupture.prime_rupture");
        controllers.add(new AnimationController<>(this, "shell", 0, state -> state.setAndContinue(prime() ? intense : regular)));
    }
}
