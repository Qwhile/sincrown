package com.sincrown.altar;

import com.sincrown.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class PedestalBlock extends Block implements EntityBlock {
    private static final VoxelShape SHAPE = Shapes.or(box(1, 0, 1, 15, 3, 15),
            box(4, 3, 4, 12, 11, 12), box(2, 11, 2, 14, 14, 14));

    public PedestalBlock(Properties properties) { super(properties); }

    @Override public PedestalEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PedestalEntity(pos, state);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                        Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof PedestalEntity pedestal) || player.isSpectator()
                || !player.isAlive() || !player.mayBuild()) return ItemInteractionResult.FAIL;
        boolean placing = pedestal.item().isEmpty();
        if (placing && stack.isEmpty()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (level instanceof ServerLevel server) {
            if (placing) pedestal.replace(stack.consumeAndReturn(1, player));
            else player.getInventory().placeItemBackInInventory(pedestal.replace(ItemStack.EMPTY));
            ModSounds.pedestal(server, pos, placing);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!level.isClientSide && !next.is(this) && level.getBlockEntity(pos) instanceof PedestalEntity pedestal) {
            popResource(level, pos, pedestal.replace(ItemStack.EMPTY));
        }
        super.onRemove(state, level, pos, next, moved);
    }
}
