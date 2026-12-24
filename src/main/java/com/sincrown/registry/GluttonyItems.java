package com.sincrown.registry;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinSlots;
import com.sincrown.gluttony.GluttonyCombat;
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
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

public final class GluttonyItems {
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SinCrown.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SinCrown.MODID);
    public static final Supplier<DataComponentType<Integer>> ENERGY = COMPONENTS.<Integer>registerComponentType(
            "tooth_energy", b -> b.persistent(Codec.intRange(0, 100)).networkSynchronized(ByteBufCodecs.VAR_INT));
    public static final Supplier<DataComponentType<Boolean>> AUTO = COMPONENTS.<Boolean>registerComponentType(
            "auto_feast", b -> b.persistent(Codec.BOOL).networkSynchronized(ByteBufCodecs.BOOL));
    public static final Supplier<Item> MARROW = ITEMS.registerSimpleItem("amber_marrow");
    public static final Supplier<Item> CORE = ITEMS.registerSimpleItem("gluttony_core", new Item.Properties().rarity(Rarity.EPIC));
    public static final Supplier<Item> CLEAVER = ITEMS.register("maw_cleaver", Cleaver::new);
    public static final Supplier<Item> SATCHEL = ITEMS.register("bottomless_maw", Relic::new);
    public static final Supplier<Item> MARK = ITEMS.register("mark_of_gluttony", Relic::new);

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        ITEMS.register(bus);
    }

    public static boolean mark(ServerPlayer p) { return SinSlots.equipped(p, SinSlots.MARK, MARK.get()); }
    public static ItemStack relic(ServerPlayer p) {
        var slots = CuriosApi.getCuriosInventory(p).flatMap(i -> i.getStacksHandler(SinSlots.RELIC)).orElse(null);
        if (slots != null) for (int i = 0; i < slots.getSlots(); i++) {
            var stack = slots.getStacks().getStackInSlot(i);
            if (slots.getActiveStates().get(i) && stack.is(SATCHEL.get())) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static final class Relic extends Item implements ICurioItem {
        Relic() { super(new Properties().stacksTo(1).rarity(Rarity.EPIC)); }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (this != SATCHEL.get()) return InteractionResultHolder.pass(stack);
            if (player instanceof ServerPlayer p) {
                boolean on = !stack.getOrDefault(AUTO.get(), false);
                stack.set(AUTO.get(), on);
                p.displayClientMessage(Component.translatable("message.sincrown.auto_feast." + on), true);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".hint"));
            if (this == SATCHEL.get()) lines.add(Component.translatable("message.sincrown.auto_feast." + stack.getOrDefault(AUTO.get(), false)));
        }
    }

    private static final class Cleaver extends SwordItem {
        Cleaver() {
            super(Tiers.DIAMOND, new Properties().rarity(Rarity.RARE).component(ENERGY.get(), 40)
                    .attributes(SwordItem.createAttributes(Tiers.DIAMOND, 5, -2.9f)));
        }
        @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            var stack = player.getItemInHand(hand);
            if (player instanceof ServerPlayer p && !GluttonyCombat.cleave(p, stack)) return InteractionResultHolder.fail(stack);
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        @Override public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.sincrown.maw_cleaver.hint", stack.getOrDefault(ENERGY.get(), 0)));
        }
    }
}
