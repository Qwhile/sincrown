package com.sincrown.data;

import com.sincrown.SinCrown;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import top.theillusivec4.curios.api.CuriosApi;

public final class SinSlots {
    public static final String RELIC = "sin_relic";
    public static final String MARK = "sin_mark";
    private static final ResourceLocation PRIDE = SinCrown.id("pride_mark_slots");

    private SinSlots() {}

    public static void refresh(ServerPlayer player) {
        var world = SinWorldData.get(player.server);
        int extra = world.markSlots(player.getData(SinData.PLAYER).main().orElse(null)) - 3;
        CuriosApi.getCuriosInventory(player).ifPresent(inventory ->
                inventory.getStacksHandler(MARK).ifPresent(slots -> {
                    var previous = slots.getModifiers().get(PRIDE);
                    if (previous != null && previous.amount() == extra) return;
                    if (previous != null) inventory.removeSlotModifier(MARK, PRIDE);
                    if (extra > 0) inventory.addTransientSlotModifier(MARK, PRIDE, extra, AttributeModifier.Operation.ADD_VALUE);
                }));
    }
}
