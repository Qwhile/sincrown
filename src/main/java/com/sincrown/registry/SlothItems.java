package com.sincrown.registry;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinSlots;
import com.sincrown.sloth.SlothBow;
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
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    // Kept only so legacy Stasis Hammer stacks carrying the old energy component still decode.
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SinCrown.MODID);
    public static final Supplier<DataComponentType<Integer>> LEGACY_ENERGY = COMPONENTS.<Integer>registerComponentType(
            "sloth_energy", b -> b.persistent(Codec.intRange(0, 100)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<Item> CORE = ITEMS.registerSimpleItem("sloth_core", new Item.Properties().rarity(Rarity.EPIC));
    public static final Supplier<Item> BOW = ITEMS.register("stasis_bow", Bow::new);
    /** Kept only so old saves resolve their hammer stacks; convert it in a crafting grid. */
    public static final Supplier<Item> LEGACY_HAMMER = ITEMS.registerSimpleItem("stasis_hammer",
            new Item.Properties().rarity(Rarity.RARE));
    public static final Supplier<Item> CROWN = ITEMS.register("veil_crown", Relic::new);
    public static final Supplier<Item> MARK = ITEMS.register("mark_of_sloth", Relic::new);

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
    }

    public static boolean relic(ServerPlayer p) { return SinSlots.equipped(p, SinSlots.RELIC, CROWN.get()); }
    public static boolean mark(ServerPlayer p) { return SinSlots.equipped(p, SinSlots.MARK, MARK.get()); }

    private static final class Relic extends Item implements ICurioItem {
        Relic() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }

    private static final class Bow extends Item {
        Bow() { super(new Properties().stacksTo(1).rarity(Rarity.RARE)); }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
            if (level.isClientSide) {
                player.startUsingItem(hand);
                return InteractionResultHolder.consume(stack);
            }
            if (player instanceof ServerPlayer p && SlothBow.begin(p, stack)) {
                player.startUsingItem(hand);
                return InteractionResultHolder.consume(stack);
            }
            return InteractionResultHolder.fail(stack);
        }

        @Override public int getUseDuration(ItemStack stack, LivingEntity user) { return 72000; }
        @Override public UseAnim getUseAnimation(ItemStack stack) { return UseAnim.BOW; }

        @Override public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int timeLeft) {
            if (!level.isClientSide && user instanceof ServerPlayer p) SlothBow.release(p, stack);
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }
}
