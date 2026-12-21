package com.sincrown.registry;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinSlots;
import com.sincrown.greed.GreedCombat;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public final class GreedItems {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final Supplier<DataComponentType<Integer>> ENERGY = COMPONENTS.<Integer>registerComponentType(
            "greed_energy", b -> b.persistent(Codec.intRange(0, 100)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<Item> COIN = ITEMS.registerSimpleItem("greed_coin");
    public static final Supplier<Item> CORE = ITEMS.registerSimpleItem("greed_core", new Item.Properties().rarity(Rarity.EPIC));
    public static final Supplier<Item> REAPER = ITEMS.register("gilded_reaper", Reaper::new);
    public static final Supplier<Item> MONOCLE = ITEMS.register("gilded_monocle", Relic::new);
    public static final Supplier<Item> MARK = ITEMS.register("mark_of_greed", Relic::new);

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
    }

    public static boolean equipped(ServerPlayer player, Supplier<Item> item) {
        return SinSlots.equipped(player, item == MONOCLE ? SinSlots.RELIC : SinSlots.MARK, item.get());
    }

    private static final class Relic extends Item implements ICurioItem {
        Relic() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }

    private static final class Reaper extends SwordItem {
        Reaper() {
            super(Tiers.DIAMOND, new Properties().rarity(Rarity.RARE).component(ENERGY.get(), 40)
                    .attributes(SwordItem.createAttributes(Tiers.DIAMOND, 5, -2.6f)));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer server && !GreedCombat.reap(server, stack))
                return InteractionResultHolder.fail(stack);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.sincrown.gilded_reaper.hint", stack.getOrDefault(ENERGY.get(), 40)));
        }
    }
}
