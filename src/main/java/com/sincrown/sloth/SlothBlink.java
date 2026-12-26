package com.sincrown.sloth;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Read-only prediction. The release packet never contains a position. */
public final class SlothBlink {
    private SlothBlink() {}
    public record Aim(Vec3 point, boolean valid) {}

    public static Aim aim(Player p, boolean held) {
        var eye = p.getEyePosition();
        var dir = held ? p.getLookAngle() : Vec3.directionFromRotation(0, p.getYRot());
        int range = held ? 32 : 9;
        Vec3 end = eye;
        // Check the ray corridor before clip: server clip may otherwise request a chunk.
        for (int i = 1; i <= range; i++) {
            var next = eye.add(dir.scale(i));
            if (!inside(p, new AABB(end, next).inflate(.001))) break;
            end = next;
        }
        var hit = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
        var target = hit.getLocation();
        var invalid = new Aim(target.subtract(dir.scale(.08)), false);
        if (p.isPassenger() || p.isSleeping()) return invalid;
        // On the lip of a platform, aim just inside the block instead of hanging over its edge.
        if (held && hit.getType() == HitResult.Type.BLOCK && hit.getDirection() != Direction.DOWN) {
            var top = hit.getBlockPos().above().getBottomCenter();
            if (top.y >= p.getY() && top.y - target.y <= 1.001) {
                var landing = floor(p, top, range, 1.01, true);
                if (landing != null) return new Aim(landing, true);
            }
        }
        // Backtrack from the sighted surface. A horizontal miss still finds level ground across a gap.
        for (double d = eye.distanceTo(target); d >= 1; d -= .25) {
            var point = eye.add(dir.scale(d));
            var landing = floor(p, point, range, held ? 3.5 : p.getEyeHeight() + .5, held);
            if (landing != null) return new Aim(landing, true);
        }
        return invalid;
    }

    private static Vec3 floor(Player p, Vec3 point, int range, double drop, boolean held) {
        var level = p.level();
        var from = point.add(0, .01, 0);
        if (!inside(p, new AABB(from, from).inflate(.001))) return null;
        var hit = level.clip(new ClipContext(from, point.add(0, -drop, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
        var dest = hit.getLocation();
        double distance = dest.distanceToSqr(p.position());
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP || distance < 1
                || !held && dest.y > p.getY() + .5
                || distance > range*range + 1e-5 || !level.getFluidState(hit.getBlockPos()).isEmpty()
                || level.getBlockState(BlockPos.containing(dest)).is(BlockTags.FIRE)) return null;
        var box = p.getDimensions(Pose.STANDING).makeBoundingBox(dest).deflate(1e-5);
        if (!clear(p, box)) return null;
        // Sweep standing volume, including the rise/drop. A ray through a slit is insufficient.
        var delta = dest.subtract(p.position());
        var start = box.move(delta.reverse());
        if (delta.y > 0 && !clear(p, start.expandTowards(0, delta.y, 0))) return null;
        if (delta.y < 0 && !clear(p, box.expandTowards(0, -delta.y, 0))) return null;
        var high = start.move(0, Math.max(0, delta.y), 0);
        int steps = Math.max(1, (int)Math.ceil(delta.horizontalDistance()*4));
        var step = delta.multiply(1, 0, 1).scale(1.0/steps);
        var swept = high.expandTowards(step);
        for (int i = 0; i < steps; i++) if (!clear(p, swept.move(step.scale(i)))) return null;
        return dest;
    }

    private static boolean clear(Player p, AABB box) {
        return inside(p, box) && p.level().noCollision(p, box) && !p.level().containsAnyLiquid(box);
    }

    private static boolean inside(Player p, AABB box) {
        var level = p.level();
        var border = level.getWorldBorder();
        return box.minY >= level.getMinBuildHeight() && box.maxY <= level.getMaxBuildHeight()
                && box.minX >= border.getMinX() && box.maxX <= border.getMaxX()
                && box.minZ >= border.getMinZ() && box.maxZ <= border.getMaxZ()
                && level.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.minZ))
                && level.hasChunkAt(BlockPos.containing(box.maxX, box.minY, box.minZ))
                && level.hasChunkAt(BlockPos.containing(box.minX, box.minY, box.maxZ))
                && level.hasChunkAt(BlockPos.containing(box.maxX, box.minY, box.maxZ));
    }
}
