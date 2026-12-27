package com.sincrown.registry;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinSlots;
import com.sincrown.lust.LustSkills;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public final class LustItems {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final Supplier<DataComponentType<Integer>> ENERGY = COMPONENTS.<Integer>registerComponentType(
            "lust_energy", b -> b.persistent(Codec.intRange(0, 100)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<Item> PETAL = ITEMS.registerSimpleItem("thorn_petal");
    public static final Supplier<Item> CORE = ITEMS.registerSimpleItem("lust_core", new Item.Properties().rarity(Rarity.EPIC));
    public static final Supplier<Item> WHIP = ITEMS.register("thorn_whipblade", Whipblade::new);
    public static final Supplier<Item> VEIL = ITEMS.register("crimson_veil", Relic::new);
    public static final Supplier<Item> MARK = ITEMS.register("mark_of_lust", Relic::new);

    private LustItems() {}

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
    }

    public static boolean relic(ServerPlayer p) { return SinSlots.equipped(p, SinSlots.RELIC, VEIL.get()); }
    public static boolean mark(ServerPlayer p) { return SinSlots.equipped(p, SinSlots.MARK, MARK.get()); }
    public static int energy(ItemStack stack) { return stack.getOrDefault(ENERGY.get(), 0); }

    public static void recharge(ServerPlayer p) {
        var stack = p.getMainHandItem();
        if (stack.is(WHIP.get())) stack.set(ENERGY.get(), Math.min(100, energy(stack) + 6));
    }

    private static final class Relic extends Item implements ICurioItem {
        Relic() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }

    private static final class Whipblade extends SwordItem {
        Whipblade() {
            // Player base 1 / 4 plus diamond bonus 3 gives main-hand totals 9 / 1.8.
            super(Tiers.DIAMOND, new Properties().rarity(Rarity.RARE).component(ENERGY.get(), 40)
                    .attributes(SwordItem.createAttributes(Tiers.DIAMOND, 5, -2.2f).withModifierAdded(
                            Attributes.ENTITY_INTERACTION_RANGE, new AttributeModifier(SinCrown.id("whip_reach"),
                                    1, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)));
        }

        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer p) {
                if (!stack.is(this) || !p.isAlive() || p.isSpectator() || p.getCooldowns().isOnCooldown(this)
                        || energy(stack) < 20 || !LustSkills.whip(p)) return InteractionResultHolder.fail(stack);
                stack.set(ENERGY.get(), energy(stack) - 20);
                p.getCooldowns().addCooldown(this, 40);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint", energy(stack)));
        }
    }
}
