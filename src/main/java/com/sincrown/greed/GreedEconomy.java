package com.sincrown.greed;

import com.sincrown.data.SinData;
import com.sincrown.registry.GreedItems;
import com.sincrown.registry.ModSounds;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.SpectralArrow;
import com.sincrown.treasury.GildedSovereign;
import com.sincrown.fissure.CinderFissure;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.enchanting.EnchantedBlockLootEvent;
import net.neoforged.neoforge.event.enchanting.EnchantedEntityLootEvent;
import net.neoforged.neoforge.event.entity.player.*;

import static com.sincrown.greed.GreedState.*;
import static com.sincrown.greed.GreedCombat.*;

final class GreedEconomy {
    private record Opening(RandomizableContainer container, long tick) {}
    private static final Supplier<AttachmentType<Opening>> OPENING = SinData.TYPES.register("greed_opening",
            () -> AttachmentType.builder(() -> new Opening(null, -1)).build());
    private static final GreedStat.Bonus LUCK = new GreedStat.Bonus("merchant_luck", Attributes.LUCK, .15,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final GreedStat.Bonus MINING = new GreedStat.Bonus("merchant_mining", Attributes.BLOCK_BREAK_SPEED, .15,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final Set<Item> BROKEN = Set.of(Items.WOODEN_AXE, Items.WOODEN_HOE, Items.WOODEN_PICKAXE,
            Items.WOODEN_SHOVEL, Items.WOODEN_SWORD, Items.STONE_AXE, Items.STONE_HOE, Items.STONE_PICKAXE,
            Items.STONE_SHOVEL, Items.STONE_SWORD, Items.GOLDEN_AXE, Items.GOLDEN_HOE, Items.GOLDEN_PICKAXE,
            Items.GOLDEN_SHOVEL, Items.GOLDEN_SWORD, Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE,
            Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS);

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((EnchantedBlockLootEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getEnchantment().is(Enchantments.FORTUNE)
                    && GreedItems.equipped(p, GreedItems.MARK)) e.setEnchantmentLevel(e.getEnchantmentLevel() + 1);
        });
        bus.addListener((EnchantedEntityLootEvent e) -> {
            if (e.getAttacker() instanceof ServerPlayer p && e.getEnchantment().is(Enchantments.LOOTING)) {
                int bonus = (GreedItems.equipped(p, GreedItems.MARK) ? 1 : 0) + (knows(p, "bountiful_reap") ? 2 : 0);
                e.setEnchantmentLevel(e.getEnchantmentLevel() + bonus);
            }
        });
        bus.addListener(EventPriority.LOWEST, (PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getEntity() instanceof ServerPlayer p && awake(p) && knows(p, "secret_stash")
                    && e.getLevel().getBlockEntity(e.getPos()) instanceof RandomizableContainer chest && chest.getLootTable() != null)
                p.setData(OPENING, new Opening(chest, now(p)));
        });
        bus.addListener(GreedEconomy::opened);
        bus.addListener(EventPriority.LOWEST, (ItemFishedEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !e.getDrops().isEmpty()) {
                var bonus = find(p);
                if (!bonus.isEmpty()) e.getDrops().add(bonus);
            }
        });
        bus.addListener((TradeWithVillagerEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !knows(p, "merchant_tycoon")) return;
            var offer = e.getMerchantOffer();
            var emerald = offer.getCostA().is(Items.EMERALD) ? offer.getCostA() : offer.getCostB();
            if (emerald.is(Items.EMERALD) && p.getRandom().nextFloat() < (rich(p) ? .7f : .3f)) {
                give(p, new ItemStack(Items.EMERALD, Math.max(1, emerald.getCount() / 3)));
                reward(p, 12, 6);
                ModSounds.greed(p, ModSounds.COIN);
            }
        });
        bus.addListener(EventPriority.LOWEST, (CriticalHitEvent e) -> {
            if (e.isCriticalHit() && e.getEntity() instanceof ServerPlayer p && e.getTarget() instanceof LivingEntity m
                    && hostile(p, m)) dividends(p, true);
        });
        bus.addListener(GreedEconomy::pickedUp);
    }

    private static void opened(PlayerContainerEvent.Open e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.hasData(OPENING)) return;
        var intent = p.getData(OPENING);
        p.removeData(OPENING);
        var chest = intent.container();
        if (intent.tick() != now(p) || !awake(p) || !knows(p, "secret_stash") || !(e.getContainer() instanceof ChestMenu menu)
                || chest.getLootTable() != null || !(menu.getContainer() == chest
                || menu.getContainer() instanceof CompoundContainer pair && pair.contains(chest))) return;
        Item[] prizes = p.level().dimension() == CinderFissure.LEVEL
                ? new Item[]{CinderFissure.SLAG.get(), CinderFissure.INGOT.get(), GreedItems.COIN.get()}
                : new Item[]{Items.GOLD_INGOT, Items.EMERALD, Items.DIAMOND, Items.GOLDEN_APPLE, GreedItems.COIN.get()};
        give(p, new ItemStack(prizes[p.getRandom().nextInt(prizes.length)]));
        reward(p, 24, 10);
        ModSounds.greed(p, ModSounds.COIN);
    }

    static ItemStack find(ServerPlayer p) {
        if (!knows(p, "secret_stash") || p.getRandom().nextFloat() >= (rich(p) ? .32f : .09f)) return ItemStack.EMPTY;
        reward(p, 6, 4);
        return new ItemStack(p.getRandom().nextBoolean() ? GreedItems.COIN.get() : Items.EMERALD);
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        p.getInventory().add(stack);
        if (!stack.isEmpty()) drop(p, p, stack);
    }

    private static List<ServerPlayer> team(ServerPlayer p) {
        return p.serverLevel().getPlayers(a -> a != p && a.isAlive() && !a.isSpectator() && a.isAlliedTo(p) && a.distanceToSqr(p) <= 256);
    }

    static void updateAura(ServerPlayer p) {
        aura(p, team(p).stream().anyMatch(a -> knows(a, "merchant_tycoon")));
    }

    static void aura(ServerPlayer p, boolean active) {
        LUCK.apply(p, active ? 1 : 0);
        MINING.apply(p, active ? 1 : 0);
    }

    static void dividends(ServerPlayer actor, boolean solo) {
        if (actor.isSpectator() || !actor.isAlive() || (solo && !knows(actor, "merchant_tycoon"))) return;
        var allies = team(actor);
        if (solo && !allies.isEmpty()) return;
        for (var p : solo ? List.of(actor) : allies) {
            if (!knows(p, "merchant_tycoon") || now(p) < of(p).nextDividend) continue;
            of(p).nextDividend = now(p) + 40;
            give(p, new ItemStack(Items.GOLD_NUGGET));
            reward(p, 5, 2);
        }
    }

    // Only plain vanilla stacks. Preserve a building reserve and skip the held tool, custom data and repairs.
    static boolean refine(ServerPlayer p) {
        if (!knows(p, "scrap_alchemy")) return false;
        var inv = p.getInventory();
        int stone = 64, dirt = 64, units = 0;
        for (int i = 0; i < inv.items.size(); i++) {
            var stack = inv.items.get(i);
            if (stack.isEmpty() || stack.isEnchanted() || stack.getComponentsPatch().entrySet().stream()
                    .anyMatch(change -> change.getKey() != DataComponents.DAMAGE)) continue;
            int count = stack.getCount();
            if (stack.is(Items.COBBLESTONE)) {
                int keep = Math.min(stone, count);
                stone -= keep;
                count -= keep;
            } else if (stack.is(Items.DIRT)) {
                int keep = Math.min(dirt, count);
                dirt -= keep;
                count -= keep;
            } else if (BROKEN.contains(stack.getItem())) {
                if (i == inv.selected || stack.getDamageValue() * 10 < stack.getMaxDamage() * 9) continue;
                units += 7;
            } else if (!stack.is(Items.ROTTEN_FLESH) && !stack.is(Items.BONE) && !stack.is(Items.SPIDER_EYE)) continue;
            if (count > 0) {
                inv.removeItem(i, count);
                units += count;
            }
        }
        if (units == 0) return false;
        int coins = units / 64;
        int gold = Math.max(1, (units - coins * 64 + 7) / 8);
        if (coins > 0) give(p, new ItemStack(GreedItems.COIN.get(), coins));
        give(p, new ItemStack(Items.GOLD_NUGGET, gold));
        shield(p, 1);
        reward(p, Math.min(12, 1 + units / 8), 3);
        ModSounds.greed(p, ModSounds.COIN);
        return true;
    }

    private static void pickedUp(ItemEntityPickupEvent.Post event) {
        if (!(event.getPlayer() instanceof ServerPlayer p) || !knows(p, "hoard_vortex")) return;
        var s = of(p);
        var stack = event.getOriginalStack();
        if (s.vortex == 0 || s.windfall.size() >= 3 || event.getItemEntity().getOwner() != null
                || stack.getMaxStackSize() < 2 || !stack.getComponentsPatch().isEmpty() || GreedVault.price(stack) == 0) return;
        if (p.getRandom().nextFloat() < (rich(p) ? .35f : .12f)) s.windfall.add(stack.copyWithCount(1));
    }

    private static void pull(ServerPlayer p, int radius, boolean storm, boolean finish) {
        if (storm && com.sincrown.fissure.BoilingBlood.intercept(p, radius) > 0) {
            ring(p, 1, 7);
            enemies(p, p, 12).stream().filter(p::hasLineOfSight).limit(3).forEach(m -> strike(p, m, 6));
        }
        var area = p.getBoundingBox().inflate(radius);
        for (var entity : p.serverLevel().getEntities(p, area, e -> e.distanceToSqr(p) <= radius * radius)) {
            if (entity instanceof ItemEntity item) {
                if (item.hasPickUpDelay() || item.getTarget() != null && !item.getTarget().equals(p.getUUID())) continue;
            } else if (entity instanceof Projectile shot && storm && shot.getOwner() instanceof LivingEntity owner
                    && hostile(p, owner) && (!owner.getType().is(BOSS)
                    || owner instanceof GildedSovereign && shot instanceof SpectralArrow)) {
                shot.discard();
                ring(shot.distanceToSqr(owner) < 16 ? owner : p, 1, 7);
                enemies(p, p, 12).stream().filter(p::hasLineOfSight).limit(3).forEach(m -> strike(p, m, 6));
                continue;
            } else if (!(entity instanceof ExperienceOrb) || !storm) continue;
            if (finish) {
                entity.teleportTo(p.getX(), p.getY(), p.getZ());
                entity.playerTouch(p);
            } else {
                entity.setDeltaMovement(p.position().add(0,.5,0).subtract(entity.position()).normalize().scale(storm ? .85 : .38));
                entity.hurtMarked = true;
            }
        }
    }

    static void magnet(ServerPlayer p, GreedState s, long time) {
        if (s.crown > time && time % 6 == 0) ring(p, 3, 16);
        boolean burst = s.crown != 0 && time >= s.crown;
        boolean end = s.vortex != 0 && time >= s.vortex;
        if (burst || end) {
            pull(p, burst ? 16 : 12, true, true);
            if (end) {
                s.vortex = 0;
                for (var copy : s.windfall) give(p, copy);
                s.windfall.clear();
            }
            if (burst) {
                s.crown = 0;
                for (var m : enemies(p, p, 12)) if (p.hasLineOfSight(m)) strike(p, m, 10 + budget(p) * .3f);
            }
            shield(p, 6 + (awake(p) ? budget(p) : 12) * .4f);
            ring(p, 5, 40);
            ModSounds.greed(p, ModSounds.LEDGER);
            refresh(p);
        } else if (s.vortex > time) {
            pull(p, 12, true, false);
            if (time % 4 == 0) ring(p, 1 + (s.vortex - time) * .1, 16);
        } else if (time % 4 == 0 && knows(p, "treasure_sense")) pull(p, monocle(p) ? 7 : 4, false, false);
    }
}
