package com.sincrown.firmament;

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

public final class FirmamentRealm {
    public static final ResourceKey<Level> LEVEL = ResourceKey.create(Registries.DIMENSION, SinCrown.id("inverted_firmament"));
    private static final DeferredRegister<MapCodec<? extends ChunkGenerator>> GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, SinCrown.MODID);
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final DeferredBlock<Block> STONE = BLOCKS.registerSimpleBlock("firmament_marble", marble());
    public static final DeferredBlock<Block> FRAME = BLOCKS.registerSimpleBlock("firmament_portal_frame", marble().strength(5, 1200));
    public static final DeferredBlock<Block> BRICKS = BLOCKS.registerSimpleBlock("cracked_gilded_marble", marble());
    public static final DeferredBlock<RotatedPillarBlock> PILLAR = BLOCKS.register("firmament_pillar",
            () -> new RotatedPillarBlock(marble().strength(5, 1200)));
    public static final DeferredBlock<FirmamentPortal> PORTAL = BLOCKS.register("firmament_portal", FirmamentPortal::new);
    public static final DeferredBlock<Block> ALTAR = BLOCKS.register("firmament_summon_altar",
            () -> new Block(marble().noOcclusion().strength(-1, 3600000).noLootTable().lightLevel(s -> 12)) {
                @Override protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level,
                        BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
                    if (player instanceof ServerPlayer p) summon(p, pos, hand);
                    return ItemInteractionResult.sidedSuccess(level.isClientSide);
                }
            });
    public static final Supplier<Item> KEY = ITEMS.register("firmament_key",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)) {
                @Override public InteractionResult useOn(UseOnContext context) {
                    var pos = context.getClickedPos();
                    if (!context.getLevel().getBlockState(pos).is(FRAME)) return InteractionResult.PASS;
                    if (context.getPlayer() instanceof ServerPlayer p)
                        return FirmamentPortal.ignite(p, pos, context.getHand()) ? InteractionResult.CONSUME : InteractionResult.FAIL;
                    return InteractionResult.SUCCESS;
                }
            });
    public static final Supplier<Item> SEAL = ITEMS.registerSimpleItem("sovereign_seal", new Item.Properties().rarity(Rarity.RARE));
    public static final Supplier<Item> SHARD = ITEMS.registerSimpleItem("marble_shard");
    public static final Supplier<Item> FLAKE = ITEMS.registerSimpleItem("crown_gold_flake");
    public static final Supplier<Item> DUST = ITEMS.registerSimpleItem("crown_dust");
    // The generated egg sprites are already full colour; leave layer zero untinted.
    public static final Supplier<Item> GUARD_EGG = ITEMS.register("faceless_praetorian_spawn_egg", () ->
            new DeferredSpawnEggItem(FirmamentMob.GUARD, 0xFFFFFF, 0x381654, new Item.Properties()));
    public static final Supplier<Item> CANTOR_EGG = ITEMS.register("crown_cantor_spawn_egg", () ->
            new DeferredSpawnEggItem(FirmamentMob.CANTOR, 0xFFFFFF, 0xA071E4, new Item.Properties()));

    static boolean ready(ServerPlayer p) {
        return p.getInventory().countItem(SEAL.get()) >= 3;
    }

    static boolean offering(ItemStack stack) {
        return stack.is(SEAL.get()) && stack.getCount() >= 3;
    }

    public static boolean summon(ServerPlayer p, BlockPos pos, InteractionHand hand) {
        if (!p.server.isSameThread() || p.level().dimension() != LEVEL || !p.isAlive() || p.isSpectator()
                || !p.mayBuild() || !p.canInteractWithBlock(pos, .5) || !p.level().mayInteract(p, pos)) return false;
        if (com.sincrown.data.SinWorldData.get(p.server).cleared().size()<6) {
            p.displayClientMessage(Component.translatable("firmament.sincrown.locked"), true);
            return false;
        }
        var chosen = !offering(p.getItemInHand(hand)) && offering(p.getOffhandItem()) ? InteractionHand.OFF_HAND : hand;
        return kindle(p, pos, chosen);
    }

    /** Internal commit point. The interaction above checks dimension, reach and build permission. */
    static boolean kindle(ServerPlayer p, BlockPos pos, InteractionHand hand) {
        var level = p.serverLevel();
        if (!p.server.isSameThread() || !p.isAlive() || p.isSpectator() || !level.getBlockState(pos).is(ALTAR)) return false;
        var seals = p.getItemInHand(hand);
        if (!offering(seals) || level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL
                || !level.getEntitiesOfClass(Lucifer.class, new net.minecraft.world.phys.AABB(pos).inflate(48),
                        Lucifer::isAlive).isEmpty()) {
            p.displayClientMessage(Component.translatable(offering(seals) ? "firmament.sincrown.busy" : "firmament.sincrown.seals"), true);
            ModSounds.pedestal(level, pos, false);
            return false;
        }
        var boss = FirmamentMob.BOSS.get().create(level);
        if (boss == null) return false;
        boss.moveTo(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, p.getYRot() + 180, 0);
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
        ModSounds.firmament(level, pos, "seal");
        ModSounds.lucifer(boss, "summon");
        return true;
    }

    private static BlockBehaviour.Properties marble() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.QUARTZ).strength(3.5f, 12)
                .requiresCorrectToolForDrops().sound(SoundType.CALCITE);
    }

    public static void register(IEventBus bus) {
        GENERATORS.register("firmament_islands", () -> FirmamentIslands.CODEC);
        GENERATORS.register(bus);
        for (var block : List.of(STONE, FRAME, BRICKS, PILLAR, ALTAR)) ITEMS.registerSimpleBlockItem(block);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        FirmamentPortal.register();
    }

    private FirmamentRealm() {}
}
