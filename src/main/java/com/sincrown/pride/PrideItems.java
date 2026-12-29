package com.sincrown.pride;

import com.sincrown.SinCrown;
import com.sincrown.data.SinSlots;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

import net.neoforged.neoforge.registries.DeferredRegister;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public final class PrideItems {
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(
            net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE, SinCrown.MODID);
    public static final Supplier<net.minecraft.core.component.DataComponentType<Boolean>> ASCENDED =
            COMPONENTS.<Boolean>registerComponentType("ascended", b -> b.persistent(com.mojang.serialization.Codec.BOOL)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.BOOL));
    public static boolean ascended(ItemStack stack) { return stack.is(BLADE.get()) && stack.getOrDefault(ASCENDED.get(), false); }
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final Supplier<Item> BLADE = ITEMS.register("broken_crown_blade", Blade::new);
    public static final Supplier<Item> CROWN = ITEMS.register("unclaimed_crown", Relic::new);
    public static final Supplier<Item> CORE = ITEMS.registerSimpleItem("pride_core", new Item.Properties().rarity(Rarity.EPIC));
    public static final Supplier<Item> MARK = ITEMS.register("mark_of_pride", Relic::new);
    static boolean crown(ServerPlayer p) { return SinSlots.equipped(p,SinSlots.RELIC,CROWN.get()); }
    static boolean blade(ServerPlayer p) { return p.getMainHandItem().is(BLADE.get()); }

    private static final class Relic extends Item implements ICurioItem {
        Relic() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }

        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
        }
    }

    private static final class Blade extends SwordItem {
        Blade() {
            super(Tiers.DIAMOND,new Properties().rarity(Rarity.EPIC).attributes(
                    SwordItem.createAttributes(Tiers.DIAMOND,5,-2f).withModifierAdded(Attributes.ENTITY_INTERACTION_RANGE,
                            new AttributeModifier(SinCrown.id("broken_reach"),1.5,AttributeModifier.Operation.ADD_VALUE),
                            EquipmentSlotGroup.MAINHAND)));
        }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (hand != InteractionHand.MAIN_HAND) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer p) {
                if (!blade(p) || !p.isAlive() || p.isSpectator() || p.getCooldowns().isOnCooldown(this))
                    return InteractionResultHolder.fail(stack);
                p.getCooldowns().addCooldown(this,ascended(stack) ? 40 : 50);
                Pride.slash(p,false);
            }
            return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId()+(ascended(stack) ? ".ascended" : ".hint")));
        }
    }
}
