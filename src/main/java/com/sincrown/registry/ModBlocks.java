package com.sincrown.registry;

import com.sincrown.SinCrown;
import com.sincrown.altar.PedestalBlock;
import com.sincrown.altar.PedestalEntity;
import com.sincrown.altar.SinAltarBlock;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SinCrown.MODID);
    public static final DeferredBlock<SinAltarBlock> ALTAR = BLOCKS.register("sin_altar",
            () -> new SinAltarBlock(stone().lightLevel(s -> 9)));
    public static final DeferredBlock<PedestalBlock> PEDESTAL = BLOCKS.register("ritual_pedestal",
            () -> new PedestalBlock(stone().lightLevel(s -> 4)));
    public static final Supplier<BlockEntityType<PedestalEntity>> DISPLAY = ENTITIES.register("ritual_pedestal",
            () -> BlockEntityType.Builder.of(PedestalEntity::new, PEDESTAL.get()).build(null));

    private static BlockBehaviour.Properties stone() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).sound(SoundType.DEEPSLATE)
                .strength(3.5F, 9).requiresCorrectToolForDrops().noOcclusion();
    }

    public static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(ALTAR);
        ITEMS.registerSimpleBlockItem(PEDESTAL);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
    }
}
