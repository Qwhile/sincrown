package com.sincrown.slumber;

import com.mojang.serialization.MapCodec;
import com.sincrown.SinCrown;
import com.sincrown.registry.ModSounds;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SlumberRealm {
    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, SinCrown.id("slumber_realm"));
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, SinCrown.MODID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final DeferredBlock<Block> STONE = BLOCKS.registerSimpleBlock("slumber_stone", stone());
    public static final DeferredBlock<Block> FRAME = BLOCKS.registerSimpleBlock("slumber_frame", stone().strength(5, 1200));
    public static final DeferredBlock<Block> BRICKS = BLOCKS.registerSimpleBlock("slumber_bricks", stone());
    public static final DeferredBlock<RotatedPillarBlock> PILLAR = BLOCKS.register("slumber_pillar",
            () -> new RotatedPillarBlock(stone().strength(5, 1200)));
    public static final DeferredBlock<Block> CRYSTAL = BLOCKS.registerSimpleBlock("slumber_crystal",
            stone().sound(SoundType.AMETHYST).lightLevel(s -> 12).emissiveRendering((s,l,p) -> true));
    public static final DeferredBlock<SleepCloud> CLOUD = BLOCKS.register("sleep_cloud", () -> new SleepCloud(false));
    public static final DeferredBlock<SleepCloud> LIFT = BLOCKS.register("rising_cloud", () -> new SleepCloud(true));
    public static final DeferredBlock<SlumberPortal> PORTAL = BLOCKS.register("slumber_portal", SlumberPortal::new);
    public static final DeferredBlock<Block> ALTAR = BLOCKS.register("slumber_summon_altar",
            () -> new Block(stone().strength(-1, 3600000).noLootTable().lightLevel(s -> 12)) {
                @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                        BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
                    if (player instanceof ServerPlayer p) summon(p, pos, hand);
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
            });
    public static final Supplier<Item> KEY = ITEMS.register("slumber_key",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)) {
                @Override public InteractionResult useOn(UseOnContext context) {
                    var pos = context.getClickedPos();
                    if (!context.getLevel().getBlockState(pos).is(FRAME)) return InteractionResult.PASS;
                    if (context.getPlayer() instanceof ServerPlayer p)
                        return SlumberPortal.ignite(p, pos, context.getHand()) ? InteractionResult.CONSUME : InteractionResult.FAIL;
                    return InteractionResult.SUCCESS;
                }
            });
    public static final Supplier<Item> SEAL = ITEMS.registerSimpleItem("clockwork_seal", new Item.Properties().rarity(Rarity.RARE));
    public static final Supplier<Item> KEEPER_EGG = ITEMS.register("clockwork_dreamkeeper_spawn_egg", () ->
            new DeferredSpawnEggItem(SlumberMob.KEEPER, 0x1E3A5F, 0x6EC6FF, new Item.Properties()));
    public static final Supplier<Item> WEAVER_EGG = ITEMS.register("veil_dreamweaver_spawn_egg", () ->
            new DeferredSpawnEggItem(SlumberMob.WEAVER, 0x9B7EDE, 0xD6E4F0, new Item.Properties()));

    private static boolean offering(ItemStack stack) {
        return stack.is(SEAL.get()) && stack.getCount() >= 3;
    }

    public static boolean summon(ServerPlayer p, BlockPos pos, InteractionHand hand) {
        if (!p.server.isSameThread() || p.level().dimension() != LEVEL || !p.isAlive() || p.isSpectator()
                || !p.mayBuild() || !p.canInteractWithBlock(pos, .5) || !p.level().mayInteract(p, pos)) return false;
        return kindle(p, pos, !offering(p.getItemInHand(hand)) && offering(p.getOffhandItem())
                ? InteractionHand.OFF_HAND : hand);
    }

    static boolean kindle(ServerPlayer p, BlockPos pos, InteractionHand hand) {
        var level = p.serverLevel();
        if (!p.server.isSameThread() || !level.getBlockState(pos).is(ALTAR)) return false;
        var seals = p.getItemInHand(hand);
        if (!offering(seals) || level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL
                || !level.getEntitiesOfClass(Belphegor.class, new net.minecraft.world.phys.AABB(pos).inflate(48),
                        Belphegor::isAlive).isEmpty()) {
            p.displayClientMessage(Component.translatable(offering(seals) ? "slumber.sincrown.busy" : "slumber.sincrown.seals"), true);
            ModSounds.pedestal(level, pos, false);
            return false;
        }
        var boss = SlumberMob.BOSS.get().create(level);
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
        ModSounds.belphegor(boss, "summon");
        return true;
    }

    private static BlockBehaviour.Properties stone() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLUE).strength(3.5f, 12)
                .requiresCorrectToolForDrops().sound(SoundType.DEEPSLATE_BRICKS);
    }

    public static void register(IEventBus bus) {
        GENERATORS.register("slumber_islands", () -> SlumberIslands.CODEC);
        GENERATORS.register(bus);
        for (var block : List.of(STONE, FRAME, BRICKS, PILLAR, CRYSTAL, CLOUD, LIFT, ALTAR)) ITEMS.registerSimpleBlockItem(block);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        SlumberPortal.register();
        SleepCloud.register();
    }

    private SlumberRealm() {}
}
