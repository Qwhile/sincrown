package com.sincrown.registry;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinSlots;
import com.sincrown.wrath.WrathCombat;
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

public final class WrathItems {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final Supplier<DataComponentType<Integer>> ENERGY = COMPONENTS.<Integer>registerComponentType(
            "wrath_energy", b -> b.persistent(Codec.intRange(0, 100)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<Item> CINDER = ITEMS.registerSimpleItem("blood_cinder");
    public static final Supplier<Item> CORE = ITEMS.registerSimpleItem("wrath_core", new Item.Properties().rarity(Rarity.EPIC));
    public static final Supplier<Item> AXE = ITEMS.register("cinder_greataxe", Greataxe::new);
    public static final Supplier<Item> VAMBRACE = ITEMS.register("cinder_vambrace", Relic::new);
    public static final Supplier<Item> MARK = ITEMS.register("mark_of_wrath", Relic::new);

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
    }

    public static boolean equipped(ServerPlayer p, Supplier<Item> item) {
        return SinSlots.equipped(p, item == VAMBRACE ? SinSlots.RELIC : SinSlots.MARK, item.get());
    }

    private static final class Relic extends Item implements ICurioItem {
        Relic() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }

    private static final class Greataxe extends AxeItem {
        Greataxe() {
            super(Tiers.DIAMOND, new Properties().rarity(Rarity.RARE).component(ENERGY.get(), 40)
                    .attributes(AxeItem.createAttributes(Tiers.DIAMOND, 7, -3.2f)));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer p && !WrathCombat.arc(p, stack)) return InteractionResultHolder.fail(stack);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        @Override public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext context) {
            // Pass the click through to use() even when aiming at a strippable log.
            return net.minecraft.world.InteractionResult.PASS;
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.sincrown.cinder_greataxe.hint", stack.getOrDefault(ENERGY.get(), 0)));
        }
    }
}
