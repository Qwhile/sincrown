package com.sincrown.greed;

import com.sincrown.SinCrown;
import com.sincrown.registry.ModSounds;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredRegister;

import static com.sincrown.greed.GreedVault.*;

public final class GreedVaultMenu extends AbstractContainerMenu {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, SinCrown.MODID);
    public static final Supplier<MenuType<GreedVaultMenu>> TYPE = MENUS.register("greed_vault",
            () -> new MenuType<>(GreedVaultMenu::new, FeatureFlags.DEFAULT_FLAGS));
    public static final int RESET = 10, REFINE = 11, AUTO = 12;
    private final Player owner;
    private final DataSlot capacity = DataSlot.standalone();

    public GreedVaultMenu(int id, Inventory inventory) {
        super(TYPE.get(), id);
        owner = inventory.player;
        SimpleContainer vault = owner instanceof ServerPlayer p ? GreedState.vault(p) : new SimpleContainer(SIZE);
        capacity.set(owner instanceof ServerPlayer p ? GreedVault.capacity(p) : BASE);
        addDataSlot(capacity);
        for (int i = 0; i < SIZE; i++) {
            addSlot(new Slot(vault, i, 9 + i % 9 * 18, 21 + i / 9 * 18) {
                @Override public boolean mayPlace(ItemStack stack) { return getContainerSlot() < limit(); }
            });
        }
        for (int i = 0; i < 36; i++) {
            addSlot(new Slot(inventory, (i + 9) % 36, 9 + i % 9 * 18, 147 + i / 9 * 18 + (i >= 27 ? 4 : 0)));
        }
    }

    public static void open(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.containerMenu != p.inventoryMenu || !p.containerMenu.getCarried().isEmpty()) return;
        if (!GreedState.awake(p)) {
            if (GreedState.cross(p) && GreedState.knows(p, "scrap_alchemy")) GreedEconomy.refine(p);
            return;
        }
        GreedState.refresh(p);
        p.openMenu(new SimpleMenuProvider((id, inv, player) -> new GreedVaultMenu(id, inv),
                Component.translatable("vault.sincrown.title")));
    }

    public int limit() { return owner instanceof ServerPlayer p ? GreedVault.capacity(p) : capacity.get(); }

    @Override public void broadcastChanges() {
        if (owner instanceof ServerPlayer) capacity.set(limit());
        super.broadcastChanges();
    }

    @Override public boolean stillValid(Player player) {
        return player == owner && (!(player instanceof ServerPlayer p) || GreedState.awake(p));
    }

    @Override public ItemStack quickMoveStack(Player player, int index) {
        if (!stillValid(player) || index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        var slot = slots.get(index);
        var stack = slot.getItem();
        if (stack.isEmpty()) return ItemStack.EMPTY;
        var copy = stack.copy();
        // Vanilla's merge pass can grow a matching stack without asking Slot.mayPlace.
        if (!(index < SIZE ? moveItemStackTo(stack, SIZE, slots.size(), true)
                : moveItemStackTo(stack, 0, limit(), false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return copy;
    }

    // Vanilla ServerboundContainerButtonClickPacket carries only the container and button IDs.
    @Override public boolean clickMenuButton(Player player, int id) {
        if (!(player instanceof ServerPlayer p) || p.containerMenu != this || !stillValid(p)) return false;
        if (id >= 0 && id < RESET) {
            return GreedState.allocate(p, id / 2, id % 2 == 0 ? 1 : 5);
        }
        var vault = GreedState.vault(p);
        if (id == RESET) {
            if (used(vault.allocation) == 0) return false;
            vault.allocation.replaceAll(ignored -> 0);
        } else if (GreedState.knows(p, "scrap_alchemy")) {
            if (id == AUTO) vault.auto = !vault.auto;
            else if (id != REFINE || !GreedEconomy.refine(p)) return false;
        } else return false;
        GreedState.refresh(p);
        ModSounds.greed(p, ModSounds.ALLOCATE);
        return true;
    }
}
