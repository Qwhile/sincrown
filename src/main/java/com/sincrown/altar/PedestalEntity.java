package com.sincrown.altar;

import com.sincrown.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class PedestalEntity extends BlockEntity {
    private ItemStack item = ItemStack.EMPTY;

    public PedestalEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.DISPLAY.get(), pos, state);
    }

    public ItemStack item() { return item; }

    ItemStack replace(ItemStack next) {
        if (level == null || level.isClientSide || isRemoved()) return ItemStack.EMPTY;
        var old = item;
        item = next;
        setChanged();
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        return old;
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!item.isEmpty()) tag.put("display", item.save(registries));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        item = tag.contains("display") ? ItemStack.parse(registries, tag.getCompound("display"))
                .orElse(ItemStack.EMPTY).copyWithCount(1) : ItemStack.EMPTY;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = saveWithoutMetadata(registries);
        // NeoForge skips empty update packets. Removing the last item must still clear the renderer.
        if (item.isEmpty()) tag.putBoolean("empty", true);
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
