package com.sincrown.greed;

import com.sincrown.treasury.TreasuryMob;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The entity follows the centre of the cutting edge. Only the server resolves its sweep. */
public final class GildedSlash extends Entity {
    public static final int TICKS = 10;
    private static final double RANGE = 8;
    private final Set<UUID> struck = new HashSet<>();
    private ServerPlayer caster;
    private Vec3 origin, forward, side;
    private float damage;
    private boolean rush;
    private Vec3 nextPosition;

    public GildedSlash(EntityType<? extends GildedSlash> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    GildedSlash(ServerPlayer caster, float damage, boolean rush) {
        this(TreasuryMob.SLASH.get(), caster.serverLevel());
        this.caster = caster;
        this.damage = damage;
        this.rush = rush;
        origin = new Vec3(caster.getX(), caster.getY(.6), caster.getZ());
        moveTo(origin.x, origin.y, origin.z, caster.getYRot(), caster.getXRot());
        forward = caster.getLookAngle();
        side = Vec3.directionFromRotation(0, caster.getYRot() - 90);
    }

    public static float halfWidth(float progress) { return 1.5f + .5f * progress; }
    public static float curve(float lateral) { return .65f * lateral * lateral; }

    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {}
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public AABB getBoundingBoxForCulling() { return getBoundingBox().inflate(2.5); }

    // Apply each network step after the client captures the previous position for frame interpolation.
    @Override public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps) {
        nextPosition = new Vec3(x, y, z);
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            if (nextPosition != null) setPos(nextPosition);
            return;
        }
        if (caster == null || !caster.isAlive() || caster.isSpectator() || caster.level() != level || tickCount > TICKS) {
            discard();
            return;
        }
        Vec3 end = origin.add(forward.scale(RANGE * tickCount / TICKS));
        var block = level.clip(new ClipContext(position(), end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        Vec3 stop = block.getLocation();
        sweep(level, position().distanceTo(origin), stop.distanceTo(origin));
        setPos(stop);
        if (block.getType() != HitResult.Type.MISS) discard();
    }

    private Vec3 edge(double distance, float lateral) {
        return origin.add(forward.scale(Math.max(0, distance - curve(lateral))))
                .add(side.scale(lateral * halfWidth((float)(distance / RANGE))));
    }

    private void sweep(ServerLevel level, double start, double end) {
        // At maximum width adjacent samples are .2 blocks apart. Sweep between ticks, not just at the endpoint.
        var bounds = getBoundingBox().inflate(2.5).expandTowards(forward.scale(end - start));
        for (var target : level.getEntitiesOfClass(LivingEntity.class, bounds, e -> GreedCombat.hostile(caster, e))) {
            if (struck.contains(target.getUUID())) continue;
            AABB box = target.getBoundingBox().inflate(.1, .45, .1);
            for (int i = -10; i <= 10; i++) {
                float lateral = i / 10f;
                Vec3 from = edge(start, lateral), to = edge(end, lateral);
                Vec3 point = box.contains(from) ? from : box.clip(from, to).orElse(null);
                if (point == null) continue;
                // The centre can pass a doorway without letting the wings cut through the adjacent wall.
                if (level.clip(new ClipContext(origin, point, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                        .getType() != HitResult.Type.MISS) continue;
                struck.add(target.getUUID());
                GreedCombat.reapHit(caster, target, damage, rush);
                break;
            }
        }
    }
}
