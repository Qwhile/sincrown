package com.sincrown.banquet;

import com.sincrown.SinCrown;
import net.minecraft.network.chat.Component;
import com.sincrown.registry.ModSounds;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class RotBanquet {
    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, SinCrown.id("rot_banquet"));
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final DeferredBlock<Block> FRAME = BLOCKS.registerSimpleBlock("banquet_frame", stone().strength(5, 1200));
    public static final DeferredBlock<Block> BRICKS = BLOCKS.registerSimpleBlock("banquet_bricks", stone());
    public static final DeferredBlock<RotatedPillarBlock> PILLAR = BLOCKS.register("banquet_pillar",
            () -> new RotatedPillarBlock(stone().strength(5, 1200)));
    public static final DeferredBlock<Block> CRYSTAL = BLOCKS.register("amber_honey_cluster",
            () -> new Block(BlockBehaviour.Properties.of().strength(1.5f).sound(SoundType.AMETHYST_CLUSTER)
                    .noOcclusion().lightLevel(s -> 11).emissiveRendering((s,l,p) -> true)) {
                @Override protected VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
                    return box(2, 0, 2, 14, 13, 14);
                }
            });
    public static final DeferredBlock<BanquetPortal> PORTAL = BLOCKS.register("banquet_portal", BanquetPortal::new);
    public static final DeferredBlock<Block> ALTAR = BLOCKS.register("feast_summon_altar",
            () -> new Block(stone().strength(-1, 3600000).noLootTable().noOcclusion().lightLevel(s -> 12)) {
                @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                        BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
                    if (player instanceof ServerPlayer p) summon(p, pos, hand);
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
            });
    public static final Supplier<Item> KEY = ITEMS.register("banquet_key",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)) {
                @Override public InteractionResult useOn(UseOnContext context) {
                    var pos = context.getClickedPos();
                    if (!context.getLevel().getBlockState(pos).is(FRAME)) return InteractionResult.PASS;
                    if (context.getPlayer() instanceof ServerPlayer player)
                        return BanquetPortal.ignite(player, pos, context.getHand()) ? InteractionResult.CONSUME : InteractionResult.FAIL;
                    return InteractionResult.SUCCESS;
                }
            });
    public static final Supplier<Item> SEAL = ITEMS.registerSimpleItem("feast_seal", new Item.Properties().rarity(Rarity.RARE));
    public static final Supplier<Item> CHITIN = ITEMS.registerSimpleItem("honey_chitin");
    public static final Supplier<Item> INGOT = ITEMS.registerSimpleItem("gilded_marrow_ingot");
    public static final Supplier<Item> GRUB_EGG = ITEMS.register("honeycomb_grub_spawn_egg", () ->
            new DeferredSpawnEggItem(BanquetMob.GRUB, 0x51250C, 0xFFDE99, new Item.Properties()));
    public static final Supplier<Item> ATTENDANT_EGG = ITEMS.register("maw_attendant_spawn_egg", () ->
            new DeferredSpawnEggItem(BanquetMob.ATTENDANT, 0x1A110B, 0xE88530, new Item.Properties()));

    static boolean offering(ItemStack stack) {
        return stack.is(SEAL.get()) && stack.getCount() >= 3;
    }

    public static boolean summon(ServerPlayer p, BlockPos pos, InteractionHand hand) {
        var level = p.serverLevel();
        if (!p.server.isSameThread() || level.dimension() != LEVEL || !level.getBlockState(pos).is(ALTAR)
                || !p.isAlive() || p.isSpectator() || !p.mayBuild() || !level.mayInteract(p,pos)
                || !p.canInteractWithBlock(pos, .5)) return false;
        return kindle(p, pos, !offering(p.getItemInHand(hand)) && offering(p.getOffhandItem()) ? InteractionHand.OFF_HAND : hand);
    }

    static boolean kindle(ServerPlayer p, BlockPos pos, InteractionHand hand) {
        var level = p.serverLevel();
        if (!p.server.isSameThread() || !level.getBlockState(pos).is(ALTAR)) return false;
        var seals = p.getItemInHand(hand);
        if (!offering(seals) || level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL ||
                !level.getEntitiesOfClass(StarEaterBeelzebub.class, new net.minecraft.world.phys.AABB(pos).inflate(48),
                        b -> b.isAlive() && b.nearAltar(pos)).isEmpty()) {
            p.displayClientMessage(Component.translatable("banquet.sincrown.seals"), true);
            ModSounds.pedestal(level, pos, false);
            return false;
        }
        var boss = BanquetMob.BEELZEBUB.get().create(level);
        if (boss == null) return false;
        boss.moveTo(pos.getX()+.5, pos.getY()+1, pos.getZ()+.5, p.getYRot()+180, 0);
        var box = boss.getBoundingBox();
        var border = level.getWorldBorder();
        if (!level.noCollision(boss) || !level.isUnobstructed(boss) || box.maxY > level.getMaxBuildHeight()
                || box.minX < border.getMinX() || box.maxX > border.getMaxX()
                || box.minZ < border.getMinZ() || box.maxZ > border.getMaxZ()) {
            p.displayClientMessage(Component.translatable("envy.sincrown.space"), true);
            return false;
        }
        boss.initialize(pos);
        if (!level.addFreshEntity(boss)) return false;
        if (!p.isCreative()) seals.shrink(3);
        ModSounds.beelzebub(boss, ModSounds.BEELZEBUB_SUMMON);
        boss.announce();
        return true;
    }

    private static BlockBehaviour.Properties stone() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(3.5f, 12)
                .requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS);
    }

    public static void register(IEventBus bus) {
        for (var block : List.of(FRAME, BRICKS, PILLAR, CRYSTAL, ALTAR)) ITEMS.registerSimpleBlockItem(block);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BanquetPortal.register();
    }

}
