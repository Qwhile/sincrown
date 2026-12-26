package com.sincrown.greed;

import com.sincrown.sin.SkillPower;
import com.sincrown.sin.ProcFeed;
import com.sincrown.sin.SinTargets;
import com.sincrown.data.SinData;
import com.sincrown.registry.GreedItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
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
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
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
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import static com.sincrown.greed.GreedState.*;
import static com.sincrown.greed.GreedCombat.*;

final class GreedEconomy {
    private record Opening(List<RandomizableContainer> containers, long tick) {}
    private static final Supplier<AttachmentType<Opening>> OPENING = SinData.TYPES.register("greed_opening",
            () -> AttachmentType.builder(() -> new Opening(null, -1)).build());
    private static final Supplier<AttachmentType<Set<ItemStack>>> CATCH = SinData.TYPES.register("greed_catch",
            () -> AttachmentType.<Set<ItemStack>>builder(() -> java.util.Collections.newSetFromMap(new IdentityHashMap<>())).build());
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
        GreedTreasure.register();
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((EnchantedBlockLootEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getEnchantment().is(Enchantments.FORTUNE)
                    && GreedItems.equipped(p, GreedItems.MARK)) e.setEnchantmentLevel(e.getEnchantmentLevel() + 1);
        });
        bus.addListener((EnchantedEntityLootEvent e) -> {
            if (e.getAttacker() instanceof ServerPlayer p && e.getEnchantment().is(Enchantments.LOOTING)) {
                int bonus = (GreedItems.equipped(p, GreedItems.MARK) ? 1 : 0) + (knows(p, "bountiful_reap") ? cross(p) ? 1 : 2 : 0);
                e.setEnchantmentLevel(e.getEnchantmentLevel() + bonus);
            }
        });
        bus.addListener(EventPriority.LOWEST, GreedEconomy::opening);
        bus.addListener(GreedEconomy::opened);
        bus.addListener(EventPriority.LOWEST, (ItemFishedEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !e.getDrops().isEmpty()) {
                // 21.1.268 copies the list but passes these exact stacks to ItemEntity.
                // Appending to the event's copy would silently lose the extra treasure.
                p.serverLevel().getData(CATCH).addAll(e.getDrops());
                var bonus = find(p);
                if (!bonus.isEmpty()) drop(p, p, bonus);
            }
        });
        bus.addListener((EntityJoinLevelEvent e) -> {
            if (e.getLevel() instanceof ServerLevel level && e.getEntity() instanceof ItemEntity item
                    && level.hasData(CATCH) && level.getData(CATCH).remove(item.getItem())) fresh(item);
        });
        bus.addListener((LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel level && level.hasData(CATCH)) level.removeData(CATCH);
        });
        bus.addListener((TradeWithVillagerEvent e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || !awake(p) && !knows(p, "merchant_tycoon")) return;
            var offer = e.getMerchantOffer();
            var emerald = offer.getCostA().is(Items.EMERALD) ? offer.getCostA() : offer.getCostB();
            if (awake(p) && now(p) >= p.getData(NEXT_TRADE) && (emerald.is(Items.EMERALD) || offer.getResult().is(Items.EMERALD)
                    || GreedVault.price(offer.getResult()) > 0)) {
                p.setData(NEXT_TRADE, now(p) + 80);
                SinEngine.karma(p, SinType.GREED, 4, true);
            }
            if (knows(p, "merchant_tycoon") && p.getRandom().nextFloat() < (cross(p) ? .15f : rich(p) ? .7f : .3f)) {
                var treasure = GreedTreasure.roll(p.getRandom());
                if (!treasure.isEmpty()) {
                    give(p, treasure);
                    heat(p, 6);
                    ModSounds.greed(p, ModSounds.COIN);
                }
            }
        });
        bus.addListener(EventPriority.LOWEST, (CriticalHitEvent e) -> {
            if (e.isCriticalHit() && e.getEntity() instanceof ServerPlayer p && e.getTarget() instanceof LivingEntity m
                    && SinTargets.rewards(p, m)) dividends(p, true);
        });
        bus.addListener(GreedEconomy::pickedUp);
    }

    private static void opening(PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !awake(p) && !knows(p, "secret_stash")) return;
        p.removeData(OPENING);
        var level = p.serverLevel();
        var pos = e.getPos();
        if (!(level.getBlockEntity(pos) instanceof RandomizableContainer chest)) return;
        var parts = new ArrayList<RandomizableContainer>(2);
        if (chest.getLootTable() != null) parts.add(chest);
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && level.getBlockEntity(pos.relative(ChestBlock.getConnectedDirection(state))) instanceof RandomizableContainer other
                && other.getLootTable() != null) parts.add(other);
        if (!parts.isEmpty()) p.setData(OPENING, new Opening(parts, now(p)));
    }

    private static void opened(PlayerContainerEvent.Open e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.hasData(OPENING)) return;
        var intent = p.getData(OPENING);
        p.removeData(OPENING);
        if (intent.tick() != now(p) || !awake(p) && !knows(p, "secret_stash") || e.getContainer().slots.isEmpty()) return;
        var opened = e.getContainer().slots.getFirst().container;
        long value = 0;
        for (var chest : intent.containers()) {
            if (chest.getLootTable() != null || !(opened == chest
                    || opened instanceof CompoundContainer pair && pair.contains(chest))) return;
            for (int i = 0; i < chest.getContainerSize(); i++) value += GreedVault.value(chest.getItem(i));
        }
        boolean stash = knows(p, "secret_stash");
        if (cross(p)) {
            if (stash && p.getRandom().nextFloat() < passive(p, "secret_stash")) give(p, new ItemStack(Items.GOLD_NUGGET, 3));
            return;
        }
        SinEngine.karma(p, SinType.GREED, Math.clamp(10 + value / 25, 10, 30) + (stash ? 5 : 0), true);
        if (!stash) return;
        Item[] prizes = p.level().dimension() == CinderFissure.LEVEL
                ? new Item[]{CinderFissure.SLAG.get(), CinderFissure.INGOT.get(), GreedItems.COIN.get()}
                : new Item[]{Items.GOLD_INGOT, Items.EMERALD, Items.DIAMOND, Items.GOLDEN_APPLE, GreedItems.COIN.get()};
        give(p, new ItemStack(prizes[p.getRandom().nextInt(prizes.length)]));
        heat(p, 10);
        ModSounds.greed(p, ModSounds.COIN);
    }

    static ItemStack find(ServerPlayer p) {
        if (!knows(p, "secret_stash") || p.getRandom().nextFloat() >= (rich(p) ? .32f : .09f * passive(p, "secret_stash"))) return ItemStack.EMPTY;
        if (cross(p)) return new ItemStack(Items.GOLD_NUGGET, 2);
        heat(p, 4);
        return new ItemStack(p.getRandom().nextBoolean() ? GreedItems.COIN.get() : Items.EMERALD);
    }

    private static void give(ServerPlayer p, ItemStack stack) {
        loot(p, deposit(p, stack), 12);
    }

    private static long deposit(ServerPlayer p, ItemStack stack) {
        long value = GreedVault.value(stack);
        p.getInventory().add(stack);
        value -= GreedVault.value(stack);
        if (!stack.isEmpty()) drop(p, p, stack);
        return value;
    }

    private static List<ServerPlayer> team(ServerPlayer p) {
        return p.serverLevel().getPlayers(a -> a != p && a.isAlive() && !a.isSpectator() && a.isAlliedTo(p) && a.distanceToSqr(p) <= 256);
    }

    static void updateAura(ServerPlayer p) {
        double strength = team(p).stream().mapToDouble(a -> passive(a, "merchant_tycoon")).max().orElse(0);
        LUCK.apply(p, strength);
        MINING.apply(p, strength);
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
            of(p).nextDividend = now(p) + Math.round(40 / passive(p, "merchant_tycoon"));
            var wave = solo ? of(p).wave : null;
            if (wave != null) {
                // Keep the reward and its immediate karma, but fold the nugget into this cast's non-fresh pool.
                wave.addNuggets(1, false);
                loot(p, GreedVault.value(new ItemStack(Items.GOLD_NUGGET)), 12);
            } else give(p, new ItemStack(Items.GOLD_NUGGET));
            heat(p, 2);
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
        units = Math.round(units * passive(p, "scrap_alchemy"));
        int coins = units / 64;
        int gold = Math.max(1, (units - coins * 64 + 7) / 8);
        long value = coins > 0 ? deposit(p, new ItemStack(GreedItems.COIN.get(), coins)) : 0;
        value += deposit(p, new ItemStack(Items.GOLD_NUGGET, gold));
        loot(p, value, 10);
        shield(p, 1);
        heat(p, 3);
        ModSounds.greed(p, ModSounds.COIN);
        return true;
    }

    private static void pickedUp(ItemEntityPickupEvent.Post event) {
        if (!(event.getPlayer() instanceof ServerPlayer p) || !isFresh(event.getItemEntity())) return;
        var stack = event.getOriginalStack();
        int taken = stack.getCount() - event.getCurrentStack().getCount();
        if (event.getCurrentStack().isEmpty()) event.getItemEntity().removeData(FRESH_LOOT);
        collected(p, event.getItemEntity(), stack, taken);
    }

    static void collected(ServerPlayer p, ItemEntity item, ItemStack stack, int taken) {
        if (taken <= 0 || !awake(p) && !knows(p, "hoard_vortex") || item.getOwner() != null || GreedVault.price(stack) <= 0) return;
        loot(p, (long)GreedVault.price(stack) * taken, 12);
        var s = of(p);
        if (!knows(p, "hoard_vortex") || s.vortex == 0 || s.windfall.size() >= 3
                || stack.getMaxStackSize() < 2 || !stack.getComponentsPatch().isEmpty()) return;
        if (p.getRandom().nextFloat() < (rich(p) ? .35f : .12f * active(p, "hoard_vortex"))) s.windfall.add(stack.copyWithCount(1));
    }

    private static void vortexHit(ServerPlayer p, LivingEntity m) {
        float amount = SkillPower.vortex(SkillPower.attack(p)) * active(p, "hoard_vortex");
        if (strike(p, m, amount)) com.sincrown.sin.SinResonanceManager.skill(p, m, SinType.GREED);
    }

    private static void pull(ServerPlayer p, int radius, boolean storm, boolean finish) {
        if (storm && com.sincrown.fissure.BoilingBlood.intercept(p, radius)
                + com.sincrown.banquet.AmberAcid.intercept(p, radius) > 0) {
            ring(p, 1, 7);
            enemies(p, p, 12).stream().filter(p::hasLineOfSight).limit(3).forEach(m -> vortexHit(p, m));
        }
        var area = p.getBoundingBox().inflate(radius);
        for (var entity : p.serverLevel().getEntities(p, area, e -> e.distanceToSqr(p) <= radius * radius)) {
            if (entity instanceof ItemEntity item) {
                if (item.hasPickUpDelay() || item.getTarget() != null && !item.getTarget().equals(p.getUUID())) continue;
            } else if (entity instanceof Projectile shot && storm && shot.getOwner() instanceof LivingEntity owner
                    && hostile(p, owner) && (!SinTargets.isBoss(owner)
                    || owner instanceof GildedSovereign && shot instanceof SpectralArrow)) {
                shot.discard();
                ring(shot.distanceToSqr(owner) < 16 ? owner : p, 1, 7);
                enemies(p, p, 12).stream().filter(p::hasLineOfSight).limit(3).forEach(m -> vortexHit(p, m));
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
                for (var m : enemies(p, p, 12)) if (p.hasLineOfSight(m)) vortexHit(p, m);
                for (var copy : s.windfall) give(p, copy);
                s.windfall.clear();
            }
            if (burst) {
                s.crown = 0;
                for (var m : enemies(p, p, 12)) if (p.hasLineOfSight(m)) strike(p, m, SkillPower.midas(SkillPower.attack(p)) + budget(p) * .6f);
            }
            if (!cross(p) || !knows(p, "hoard_vortex")) shield(p, 6 + (awake(p) ? budget(p) : 12) * .4f);
            ring(p, 5, 40);
            ModSounds.greed(p, ModSounds.LEDGER);
            refresh(p);
        } else if (s.vortex > time) {
            pull(p, 12, true, false);
            if (time % 4 == 0) ring(p, 1 + (s.vortex - time) * .1, 16);
        } else if (p.tickCount % 4 == 0 && knows(p, "treasure_sense")) pull(p, monocle(p) ? 7 : 4, false, false);
    }
}
