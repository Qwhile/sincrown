package com.sincrown.rift;

import static com.sincrown.rift.MirrorRift.*;

import com.sincrown.SinCrown;
import com.sincrown.registry.ModSounds;
import java.util.function.Supplier;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** The lower, negative-axis interior cell is the anchor. Corners are optional. */
public final class MirrorPortal extends Block implements Portal {
    static final DeferredRegister<AttachmentType<?>> TRAVEL =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, SinCrown.MODID);
    private static final Supplier<AttachmentType<GlobalPos>> RETURN = TRAVEL.register("rift_return", () ->
            AttachmentType.builder(() -> GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO))
                    .serialize(GlobalPos.CODEC).copyOnDeath().build());
    private static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final Direction[] WIDTHS = {Direction.EAST, Direction.SOUTH};

    MirrorPortal() {
        super(Properties.of().noCollission().noOcclusion().noLootTable().strength(-1, 3600000)
                .lightLevel(s -> 11).pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(AXIS); }
    @Override protected boolean skipRendering(BlockState state, BlockState other, Direction face) {
        return state == other || super.skipRendering(state, other, face);
    }

    private record Frame(BlockPos base, Direction width) {
        BlockPos at(int x, int y) { return base.relative(width, x).above(y); }
        BlockState pane() { return PORTAL.get().defaultBlockState().setValue(AXIS, width.getAxis()); }

        boolean valid(ServerLevel level, ServerPlayer lighting) {
            for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) {
                boolean side = x == -1 || x == 2, end = y == -1 || y == 3;
                if (side && end) continue;
                BlockPos pos = at(x,y);
                if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
                BlockState state = level.getBlockState(pos);
                if (side || end) {
                    if (!state.is(STONE)) return false;
                } else if (lighting == null ? state != pane() : !state.isAir() || !level.mayInteract(lighting,pos)) {
                    return false;
                }
            }
            return true;
        }

        void fill(ServerLevel level, boolean build) {
            for (int x = -1; x <= 2; x++) for (int y = -1; y <= 3; y++) {
                boolean rim = x == -1 || x == 2 || y == -1 || y == 3;
                if (!rim || build) level.setBlockAndUpdate(at(x,y), rim ? STONE.get().defaultBlockState() : pane());
            }
        }
    }

    public static boolean ignite(ServerPlayer p, BlockPos clicked, InteractionHand hand) {
        var level = p.serverLevel();
        if (!p.isAlive() || !p.mayBuild() || p.isSpectator() || !p.canInteractWithBlock(clicked,.5)
                || !level.mayInteract(p,clicked) || !p.getItemInHand(hand).is(KEY.get())
                || !level.getBlockState(clicked).is(STONE)) return false;
        for (Direction w : WIDTHS) for (int x=-1; x<=2; x++) for (int y=-1; y<=3; y++) {
            if (x>=0 && x<2 && y>=0 && y<3) continue;
            Frame frame = new Frame(clicked.relative(w,-x).below(y), w);
            if (!frame.valid(level,p)) continue;
            frame.fill(level,false);
            ModSounds.portal(level,frame.base,false);
            return true;
        }
        p.displayClientMessage(Component.translatable("rift.sincrown.frame"),true);
        return false;
    }

    private static Frame active(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(PORTAL)) return null;
        Direction w = state.getValue(AXIS) == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;
        if (level.getBlockState(pos.relative(w,-1)) == state) pos = pos.relative(w,-1);
        for (int i=0; i<2 && level.getBlockState(pos.below()) == state; i++) pos = pos.below();
        Frame f = new Frame(pos,w);
        return f.valid(level,null) ? f : null;
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                              BlockPos changed, boolean moving) {
        if (!level.isClientSide) level.scheduleTick(pos,this,1);
    }
    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (active(level,pos) == null) level.removeBlock(pos,false);
    }
    @Override protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        if (entity instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && p.canUsePortal(false)
                && !p.isOnPortalCooldown())
            p.setAsInsidePortal(this,pos);
    }
    @Override public int getPortalTransitionTime(ServerLevel level, Entity entity) { return 12; }

    private static boolean safe(ServerLevel level, BlockPos pos, ServerPlayer p) {
        var floor = pos.below();
        var state = level.getBlockState(floor);
        var box = p.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(pos.getBottomCenter());
        return level.isInWorldBounds(floor) && level.isInWorldBounds(pos.above(2))
                && level.getWorldBorder().isWithinBounds(box) && state.isFaceSturdy(level,floor,Direction.UP)
                && !state.is(Blocks.MAGMA_BLOCK) && !state.is(Blocks.CAMPFIRE) && state.getFluidState().isEmpty()
                && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above()) && level.noCollision(p, box)
                && level.getEntities(p,box,Entity::isAlive).isEmpty();
    }

    private static BlockPos exit(ServerLevel level, Frame f, ServerPlayer p) {
        for (int side : new int[]{1,-1}) for (int x=0; x<2; x++) {
            var pos = f.at(x,0).relative(f.width.getClockWise(),side);
            if (safe(level,pos,p)) return pos;
        }
        return null;
    }

    /** Place a dry landing only in free space. Never carve an exit through a build or chest. */
    private static BlockPos platform(ServerLevel level, BlockPos anchor, ServerPlayer p, boolean gate) {
        for (int offset : new int[]{0, 8, -8, 16, -16}) {
            var column = anchor.east(offset);
            if (!level.getWorldBorder().isWithinBounds(column)) continue;
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ());
            // Reuse the gate before looking for a second unobstructed site.
            if (gate) for (int y=65; y<=Math.min(top, level.getMaxBuildHeight()-4); y++) {
                Frame old = active(level,column.atY(y));
                if (old != null) {
                    var pos = exit(level,old,p);
                    if (pos != null) return pos;
                }
            }
            // Try the main island band first even if a second island hangs above it.
            int start = gate ? 65 : Math.max(level.getMinBuildHeight()+2, top+1);
            for (int y = start; y < level.getMaxBuildHeight()-4 && y < start+90; y++) {
                BlockPos base = column.atY(y);
                var low = base.offset(-2,-1,-2);
                var high = base.offset(3,3,2);
                if (!level.getWorldBorder().isWithinBounds(low) || !level.getWorldBorder().isWithinBounds(high)) continue;
                boolean clear = true;
                for (var pos : BlockPos.betweenClosed(low,high)) {
                    if (!level.isEmptyBlock(pos)) { clear=false; break; }
                }
                if (!clear || !level.getEntities(p,AABB.encapsulatingFullBlocks(low,high), Entity::isAlive).isEmpty()) continue;
                for (var pos : BlockPos.betweenClosed(low,high.atY(y-1)))
                    level.setBlockAndUpdate(pos, BRICKS.get().defaultBlockState());
                if (gate) {
                    var f = new Frame(base,Direction.EAST);
                    f.fill(level,true);
                    if (f.valid(level,null)) return exit(level,f,p);
                } else if (safe(level,base,p)) return base;
            }
        }
        return null;
    }

    private static BlockPos home(ServerLevel target, BlockPos anchor, ServerPlayer p) {
        Frame original = active(target,anchor);
        if (original != null) {
            var pad = exit(target,original,p);
            if (pad != null) return pad;
        }
        for (var pos : BlockPos.withinManhattan(anchor,5,3,5))
            if (safe(target,pos,p)) return pos.immutable();
        return platform(target,anchor,p,false);
    }

    @Override public DimensionTransition getPortalDestination(ServerLevel source, Entity entity, BlockPos pos) {
        if (!(entity instanceof ServerPlayer p) || p.level() != source || !p.isAlive() || p.isSpectator()
                || !p.getBoundingBox().intersects(new AABB(pos))) return null;
        Frame frame = active(source,pos);
        if (frame == null) return null;
        boolean entering = source.dimension() != LEVEL;
        var back = p.getExistingData(RETURN).orElse(null);
        var target = p.server.getLevel(entering ? LEVEL : back == null ? Level.OVERWORLD : back.dimension());
        if (target == null || target == source) return null;
        var seed = entering ? frame.base : back == null ? target.getSharedSpawnPos() : back.pos();
        var anchor = target.getWorldBorder().clampToBounds(seed);
        target.getChunkAt(anchor);
        var dest = entering ? platform(target,anchor,p,true) : home(target,anchor,p);
        if (dest == null || !safe(target,dest,p)) {
            p.displayClientMessage(Component.translatable("rift.sincrown.unsafe"), true);
            return null;
        }
        return new DimensionTransition(target,dest.getBottomCenter(),Vec3.ZERO,p.getYRot(),0,
                DimensionTransition.PLACE_PORTAL_TICKET.then(arrived -> {
                    if (entering) arrived.setData(RETURN,GlobalPos.of(source.dimension(),frame.base));
                    else arrived.removeData(RETURN);
                    arrived.resetFallDistance();
                    arrived.setPortalCooldown(60);
                    ModSounds.portal(target,dest,true);
                }));
    }
}
