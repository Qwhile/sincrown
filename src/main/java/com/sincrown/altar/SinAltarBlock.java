package com.sincrown.altar;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.sincrown.envy.RiftEnemy;
import com.sincrown.registry.EnvyItems;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class SinAltarBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.or(box(0, 0, 0, 16, 4, 16),
            box(2, 4, 2, 14, 10, 14), box(1, 10, 1, 15, 13, 15), box(2, 13, 2, 14, 16, 14));

    public SinAltarBlock(Properties properties) { super(properties); }

    @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
            BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!stack.is(Items.AMETHYST_SHARD) && !stack.is(EnvyItems.SHARD.get()))
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayer server) RiftEnemy.summon(server, pos, stack);
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                         Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer server) AltarRitual.open(server, pos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
