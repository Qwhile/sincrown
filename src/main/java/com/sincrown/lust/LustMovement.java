package com.sincrown.lust;

import com.sincrown.sin.SinTargets;
import java.util.Comparator;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-only movement shared by Silk Step and the whipblade. */
final class LustMovement {
    private LustMovement() {}

    static boolean movable(LivingEntity e) {
        return !e.isPassenger() && !e.isVehicle() && !e.isSleeping();
    }

    private static boolean clear(LivingEntity e, Vec3 feet) {
        var level = e.level();
        var border = level.getWorldBorder();
        var box = e.getBoundingBox().move(feet.subtract(e.position())).deflate(1e-5);
        return box.minY >= level.getMinBuildHeight() && box.maxY <= level.getMaxBuildHeight()
                && box.minX >= border.getMinX() && box.maxX <= border.getMaxX()
                && box.minZ >= border.getMinZ() && box.maxZ <= border.getMaxZ()
                && level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ),
                        BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                && level.noCollision(e, box) && !level.containsAnyLiquid(box);
    }

    private static boolean supported(LivingEntity e, Vec3 feet) {
        var floor = e.getBoundingBox().move(feet.subtract(e.position())).move(0, -.125, 0);
        return !e.level().noBlockCollision(e, floor);
    }

    private static void move(LivingEntity e, Vec3 dest) {
        e.teleportTo(dest.x, dest.y, dest.z);
        e.fallDistance = 0;
    }

    static boolean exchange(ServerPlayer p, LivingEntity target) {
        if (SinTargets.isBoss(target)) {
            double radius = .75 * (target.getBbWidth() + p.getBbWidth()) + .5;
            for (int angle : new int[]{135, -135, 180, 90, -90}) {
                Vec3 offset = Vec3.directionFromRotation(0, target.getYRot() + angle).scale(radius);
                Vec3 dest = target.position().add(offset);
                if (!clear(p, dest) || !supported(p, dest)) continue;
                move(p, dest);
                return true;
            }
            return false;
        }
        // Validate both destinations before moving either entity.
        Vec3 from = p.position(), to = target.position();
        if (!movable(target) || !clear(p, to) || !clear(target, from)
                || !supported(p, to) || !supported(target, from)) return false;
        move(p, to);
        move(target, from);
        return true;
    }

    /** Sweep the entire body and stop short of walls, unloaded chunks and ledges. */
    private static Vec3 slide(LivingEntity e, Vec3 direction, double distance) {
        Vec3 best = e.position();
        int steps = (int)Math.ceil(distance * 8);
        for (int i = 1; i <= steps; i++) {
            Vec3 at = e.position().add(direction.scale(distance * i / steps));
            if (!clear(e, at) || !supported(e, at)) break;
            best = at;
        }
        return best;
    }

    static void pull(ServerPlayer p, LivingEntity target) {
        if (SinTargets.isBoss(target) || !movable(target)) return;
        Vec3 delta = p.position().subtract(target.position()).multiply(1, 0, 1);
        double reach = Math.min(3, delta.length() - (p.getBbWidth() + target.getBbWidth()) * .5);
        if (reach <= 0) return;
        Vec3 dest = slide(target, delta.normalize(), reach);
        if (!dest.equals(target.position())) move(target, dest);
    }

    // The first hit is the nearest body intersection, not the nearest entity centre.
    private static double entry(ServerPlayer p, LivingEntity target, Vec3 end) {
        double radius = p.getBbWidth() / 2;
        AABB box = target.getBoundingBox().inflate(radius, .001, radius).expandTowards(0, -p.getBbHeight(), 0);
        if (box.contains(p.position())) return 0;
        return box.clip(p.position(), end).map(p.position()::distanceToSqr).orElse(Double.POSITIVE_INFINITY);
    }

    static Vec3 dashDestination(ServerPlayer p) {
        return slide(p, Vec3.directionFromRotation(0, p.getYRot()), 7);
    }

    static LivingEntity dash(ServerPlayer p, LustState state) {
        Vec3 end = dashDestination(p);
        if (end.equals(p.position())) return null;
        AABB sweep = p.getBoundingBox().expandTowards(end.subtract(p.position()));
        var first = p.serverLevel().getEntitiesOfClass(LivingEntity.class, sweep, state::canMark).stream()
                .filter(e -> Double.isFinite(entry(p, e, end)))
                .min(Comparator.comparingDouble(e -> entry(p, e, end))).orElse(null);
        move(p, end);
        return first;
    }
}
