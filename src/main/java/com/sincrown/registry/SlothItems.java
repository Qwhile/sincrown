package com.sincrown.registry;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinSlots;
import com.sincrown.sloth.SlothInput;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public final class SlothItems {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final Supplier<DataComponentType<Integer>> ENERGY = COMPONENTS.<Integer>registerComponentType(
            "sloth_energy", b -> b.persistent(Codec.intRange(0, 100)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<Item> CORE = ITEMS.registerSimpleItem("sloth_core", new Item.Properties().rarity(Rarity.EPIC));
    public static final Supplier<Item> HAMMER = ITEMS.register("stasis_hammer", Hammer::new);
    public static final Supplier<Item> CROWN = ITEMS.register("veil_crown", Relic::new);
    public static final Supplier<Item> MARK = ITEMS.register("mark_of_sloth", Relic::new);

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
    }

    public static boolean relic(ServerPlayer p) { return SinSlots.equipped(p, SinSlots.RELIC, CROWN.get()); }
    public static boolean mark(ServerPlayer p) { return SinSlots.equipped(p, SinSlots.MARK, MARK.get()); }

    public static void recharge(ServerPlayer p, int amount) {
        var stack = p.getMainHandItem();
        if (!stack.is(HAMMER.get()) || amount <= 0) return;
        int energy = stack.getOrDefault(ENERGY.get(), 0);
        if (energy < 100) stack.set(ENERGY.get(), Math.min(100, energy + amount));
    }

    private static final class Relic extends Item implements ICurioItem {
        Relic() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }

    private static final class Hammer extends SwordItem {
        Hammer() {
            // Player base 1 / 4, diamond bonus +3, main-hand totals 14 / 0.7.
            super(Tiers.DIAMOND, new Properties().rarity(Rarity.RARE).component(ENERGY.get(), 40)
                    .attributes(SwordItem.createAttributes(Tiers.DIAMOND, 10, -3.3f)));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer p && !SlothInput.beginHammer(p, stack)) return InteractionResultHolder.fail(stack);
            player.startUsingItem(hand);
            return InteractionResultHolder.consume(stack);
        }

        @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }
        @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.SPEAR; }

        @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int timeLeft) {
            if (user instanceof ServerPlayer p) SlothInput.releaseHammer(p, stack);
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint", stack.getOrDefault(ENERGY.get(), 0)));
        }
    }
}
