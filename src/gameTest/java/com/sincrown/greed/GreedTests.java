package com.sincrown.greed;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.data.PathProgress;
import com.sincrown.data.SinData;
import com.sincrown.network.GreedHudPayload;
import com.sincrown.sin.SinEngine;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import static com.sincrown.greed.GreedState.*;
import static com.sincrown.registry.GreedItems.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GreedTests {
    private static final String[] TREE = ("greed_awakening treasure_sense plunder_hand bountiful_reap walking_vault "
            + "midas_touch greedy_excavation secret_stash hoard_vortex scrap_alchemy merchant_tycoon golden_sovereignty").split(" ");

    private static final class Trader extends FakePlayer {
        float pressure;
        Trader(GameTestHelper t) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "SinTrader"));
            setPos(t.absolutePos(new BlockPos(1, 8, 1)).getBottomCenter());
            setYRot(0);
            setXRot(0);
        }
        @Override public boolean hurt(DamageSource source, float amount) {
            if (source.is(DamageTypes.MAGIC)) pressure += amount;
            return super.hurt(source, amount);
        }
    }

    private static Trader player(GameTestHelper t, boolean full) {
        var p = new Trader(t);
        t.assertTrue(SinEngine.select(p, GREED) && SinEngine.unlock(p, GREED, TREE[0]), "awakening");
        if (full) {
            SinEngine.karma(p, GREED, 1100, false);
            SinEngine.update(p, SinData::defeatGreed);
            for (int i = 1; i < TREE.length; i++) t.assertTrue(SinEngine.unlock(p, GREED, TREE[i]), TREE[i]);
        }
        return p;
    }

    private static void wear(Trader p, String slot, ItemStack stack) {
        CuriosApi.getCuriosInventory(p).orElseThrow().getStacksHandler(slot).orElseThrow().getStacks().setStackInSlot(0, stack);
    }

    private static GreedVaultMenu menu(Trader p) {
        var menu = new GreedVaultMenu(7, p.getInventory());
        p.containerMenu = menu;
        return menu;
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void privateVault(GameTestHelper t) {
        var p = player(t, false);
        var copy = new Trader(t);
        try {
            var menu = menu(p);
            var item = new ItemStack(Items.DIAMOND, 12);
            t.assertTrue(menu.limit() == 27 && !menu.getSlot(53).mayPlace(item), "unearned slots");
            wear(p, "sin_relic", new ItemStack(MONOCLE.get()));
            t.assertTrue(menu.limit() == 54 && menu.getSlot(53).mayPlace(item), "monocle expansion");
            menu.setCarried(item);
            menu.clicked(53, 0, ClickType.PICKUP, p);
            wear(p, "sin_relic", ItemStack.EMPTY);
            p.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 2));
            menu.quickMoveStack(p, 54);
            t.assertTrue(menu.limit() == 27 && vault(p).getItem(53).getCount() == 12 && vault(p).getItem(0).getCount() == 2,
                    "shift-merge bypassed withdrawal-only slots");
            t.assertTrue(menu.clickMenuButton(p, 1), "server rejected +5");
            copy.restoreFrom(p, false);
            var restored = vault(copy);
            t.assertTrue(restored != vault(p) && restored.getItem(53).getCount() == 12 && restored.getItem(0).getCount() == 2
                    && restored.allocation.getFirst() == 5, "death lost vault, slot order or stat plan");
            var after = menu(copy);
            after.quickMoveStack(copy, 53);
            t.assertTrue(restored.getItem(53).isEmpty() && copy.getInventory().countItem(Items.DIAMOND) == 12
                    && vault(p).getItem(53).getCount() == 12, "withdrawal lost items or aliased old player");
            SinEngine.select(copy, ENVY);
            t.assertTrue(!after.stillValid(copy) && !after.clickMenuButton(copy, 10), "stale menu accepted");
        } finally { p.discard(); copy.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void appraisal(GameTestHelper t) {
        var p = player(t, false);
        try {
            var menu = menu(p);
            var v = vault(p);
            var inv = p.getInventory();
            inv.setItem(0, new ItemStack(Items.GOLD_INGOT, 2));
            inv.offhand.set(0, new ItemStack(Items.EMERALD, 2));
            var box = new ItemStack(Items.SHULKER_BOX);
            box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.NETHERITE_BLOCK, 64))));
            inv.setItem(10, box);
            v.setItem(2, new ItemStack(COIN.get(), 9));
            t.assertTrue(v.total(p) == 408 && budget(p) == 5 && inv.getItem(0).getCount() == 2 && v.getItem(2).getCount() == 9,
                    "valuation recursed or consumed items");
            t.assertTrue(!menu.clickMenuButton(p, -1) && !menu.clickMenuButton(p, 255) && !menu.clickMenuButton(p, 12), "invalid button");
            t.assertTrue(menu.clickMenuButton(p, 1) && !menu.clickMenuButton(p, 0) && p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 4,
                    "+5, budget or damage wrong");
            var savings = v.removeItem(2, 9);
            refresh(p);
            t.assertTrue(v.allocation.get(0) == 5 && budget(p) == 2 && p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 2.2, "temporary truncation");
            v.setItem(2, savings);
            refresh(p);
            t.assertTrue(p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 4, "deposit did not restore stats");
            setSeizedWealth(p, 400);
            t.assertTrue(v.total(p) == 408 && p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 1, "seizure touched principal");
            setSeizedWealth(p, 0);
            t.assertTrue(menu.clickMenuButton(p, 10) && menu.clickMenuButton(p, 2) && p.getMaxHealth() == 22, "free reset");
            v.setItem(6, new ItemStack(Items.NETHERITE_BLOCK, 64));
            t.assertTrue(budget(p) == 30, "base cap");
            wear(p, "sin_relic", new ItemStack(MONOCLE.get()));
            t.assertTrue(budget(p) == 36 && menu.clickMenuButton(p, 7) && menu.clickMenuButton(p, 7)
                    && !menu.clickMenuButton(p, 6), "monocle cap or stat cap");
            var buf = Unpooled.buffer();
            try {
                GreedHudPayload.CODEC.encode(buf, of(p).last);
                t.assertTrue(GreedHudPayload.CODEC.decode(buf).equals(of(p).last), "HUD codec");
            } finally { buf.release(); }
            SinEngine.select(p, ENVY);
            t.assertTrue(p.getMaxHealth() == 20 && p.getAttributeValue(Attributes.ATTACK_SPEED) == 4, "lingering bonuses");
        } finally { p.discard(); }
        t.succeed();
    }
    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void progression(GameTestHelper t) {
        var p = player(t, false);
        try {
            t.assertTrue(SkillTrees.get(GREED).size() == 12 && !SinEngine.unlock(p, GREED, TREE[1]), "rank gate");
            SinEngine.karma(p, GREED, 1100, false);
            t.assertTrue(!SinEngine.unlock(p, GREED, TREE[2]) && !SinEngine.unlock(p, GREED, TREE[10]), "missing prerequisites");
            for (int i = 1; i < 11; i++) t.assertTrue(SinEngine.unlock(p, GREED, TREE[i]), "missing " + TREE[i]);
            SinEngine.update(p, d -> d.grant(GREED).defeatEnvy());
            var old = SinData.CODEC.encodeStart(JsonOps.INSTANCE, p.getData(SinData.PLAYER)).getOrThrow().getAsJsonObject();
            old.remove("greed_cleared");
            var legacy = SinData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
            t.assertTrue(legacy.envyCleared() && !legacy.greedCleared() && legacy.rank(GREED) == 3 && !SinEngine.unlock(p, GREED, TREE[11]),
                    "mark or Envy victory bypassed Greed");
            SinEngine.update(p, SinData::defeatGreed);
            t.assertTrue(SinEngine.unlock(p, GREED, TREE[11]), "clear did not release rank four");
            var purchased = p.getData(SinData.PLAYER).paths().get(GREED);
            var gift = purchased.grantCapstone(PathProgress.SOVEREIGNTY, 4);
            t.assertTrue(gift.points() == 1 && gift.reset().points() == 12 && gift.reset().hasGift(TREE[11]), "sanctum refund");
            SinEngine.update(p, d -> d.update(GREED, gift.reset().withKarma(0)));
            t.assertTrue(SinEngine.cast(p, 4) && !SinEngine.cast(p, 4), "gift cast or cooldown");
        } finally { p.discard(); }
        t.succeed();
    }

    private static void refund(Trader p) {
        SinEngine.update(p, d -> d.update(GREED, d.paths().get(GREED).refund(now(p), 2000, null)));
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_plunder")
    public static void plunder(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var mob = EntityType.HUSK.create(level);
        var elite = EntityType.WARDEN.create(level);
        try {
            mob.setPos(p.position().add(0,0,3));
            level.addFreshEntity(mob);
            t.assertTrue(SinEngine.cast(p, 1) && mob.getHealth() < 20 && !SinEngine.cast(p, 1), "plunder hit or cooldown");
            refund(p);
            t.assertTrue(!SinEngine.cast(p, 1), "regular enemy farm");
            mob.discard();
            elite.setPos(p.position().add(0,0,3));
            level.addFreshEntity(elite);
            t.assertTrue(SinEngine.cast(p, 1) && of(p).shield == 4, "elite first band");
            refund(p);
            t.assertTrue(!SinEngine.cast(p, 1), "repeat within 15% band");
            elite.setHealth(elite.getMaxHealth() * .84f);
            elite.invulnerableTime = 0;
            t.assertTrue(SinEngine.cast(p, 1) && of(p).shield == 8, "next band did not pay");
            refund(p);
            elite.setHealth(elite.getMaxHealth());
            t.assertTrue(!SinEngine.cast(p, 1), "healing replayed band");
            t.assertTrue(SinEngine.cast(p, 2) && !SinEngine.cast(p, 2), "Midas target");
            elite.invulnerableTime = 0;
            float before = elite.getHealth();
            GreedCombat.strike(p, elite, 10);
            t.assertTrue(before-elite.getHealth() >= 11.9f && level.getEntitiesOfClass(ItemEntity.class,
                    elite.getBoundingBox().inflate(2), e -> e.getItem().is(Items.GOLD_INGOT)).size() >= 1, "gold shell did not shatter");
        } finally { mob.discard(); elite.discard(); p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_mining")
    public static void midasMining(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var pos = p.blockPosition().offset(0,1,3);
        java.util.function.Consumer<BlockEvent.BreakEvent> protect = event -> {
            if (event.getPlayer() == p && event.getPos().equals(pos.above())) event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(protect);
        try {
            level.setBlockAndUpdate(pos, Blocks.DIAMOND_ORE.defaultBlockState());
            level.setBlockAndUpdate(pos.above(), Blocks.GOLD_ORE.defaultBlockState());
            level.setBlockAndUpdate(pos.east(), Blocks.BEDROCK.defaultBlockState());
            level.setBlockAndUpdate(pos.west(), Blocks.CHEST.defaultBlockState());
            t.assertTrue(SinEngine.cast(p, 2) && level.getBlockState(pos).isAir() && level.getBlockState(pos.east()).is(Blocks.BEDROCK)
                    && level.getBlockState(pos.west()).is(Blocks.CHEST) && level.getBlockState(pos.above()).is(Blocks.GOLD_ORE),
                    "wave geometry or protected block");
            t.assertTrue(!level.getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6),
                    it -> it.getItem().is(Items.DIAMOND)).isEmpty(), "missing mined diamond");
        } finally {
            NeoForge.EVENT_BUS.unregister(protect);
            level.removeBlock(pos.above(), false);
            for (int i = -1; i <= 1; i++) level.removeBlock(pos.offset(i,0,0), false);
            p.discard();
        }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_storm")
    public static void vortexAndCrown(GameTestHelper t) {
        var p = player(t, true);
        var loot = new ItemEntity(t.getLevel(), p.getX()+6, p.getY(), p.getZ(), new ItemStack(Items.DIAMOND));
        var held = new ItemEntity(t.getLevel(), p.getX()+14, p.getY(), p.getZ(), new ItemStack(Items.EMERALD));
        var privateLoot = new ItemEntity(t.getLevel(), p.getX()+5, p.getY(), p.getZ(), new ItemStack(Items.GOLD_INGOT));
        var display = new ItemEntity(t.getLevel(), p.getX()+4, p.getY(), p.getZ(), new ItemStack(Items.GOLD_BLOCK));
        try {
            privateLoot.setTarget(UUID.randomUUID());
            display.setNeverPickUp();
            t.getLevel().addFreshEntity(privateLoot);
            t.getLevel().addFreshEntity(display);
            t.getLevel().addFreshEntity(loot);
            t.getLevel().addFreshEntity(held);
            vault(p).setItem(0, new ItemStack(Items.DIAMOND_BLOCK, 2));
            allocate(p, 0, 5);
            reward(p, 0, 100);
            t.assertTrue(rich(p) && Math.abs(p.getAttributeValue(Attributes.ATTACK_DAMAGE)-4.9)<.001, "rush multiplier");
            t.assertTrue(SinEngine.cast(p, 3) && !SinEngine.cast(p, 3) && !rich(p) && of(p).shield == 6, "vent or cooldown");
            var s = of(p);
            t.assertTrue(s.vortex == now(p)+80, "storm duration");
            GreedEconomy.magnet(p, s, s.vortex);
            t.assertTrue(loot.isRemoved() && !held.isRemoved() && p.getInventory().countItem(Items.DIAMOND) >= 1, "storm range/pickup");
            t.assertTrue(SinEngine.cast(p, 4) && !SinEngine.cast(p, 4) && s.crown == now(p)+240
                    && p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 7, "crown double");
            GreedEconomy.magnet(p, s, s.crown);
            t.assertTrue(held.isRemoved() && p.getAttributeValue(Attributes.ATTACK_DAMAGE) == 4 && s.crown == 0, "crown cleanup or pull");
            t.assertTrue(privateLoot.distanceToSqr(p) == 25 && display.distanceToSqr(p) == 16
                    && !privateLoot.isRemoved() && !display.isRemoved(), "pulled reserved loot or fake items");
        } finally { loot.discard(); held.discard(); privateLoot.discard(); display.discard(); p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_stash")
    public static void firstOpening(GameTestHelper t) {
        var level = t.getLevel();
        // FakePlayer.openMenu always returns empty. Only stub the network, so the real server
        // opening path must create the menu, roll the loot table and post PlayerContainerEvent.
        var p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "SinReader"),
                ClientInformation.createDefault());
        var wire = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(wire);
        p.connection = new ServerGamePacketListenerImpl(level.getServer(), wire, p,
                CommonListenerCookie.createInitial(p.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {}
        };
        p.setPos(t.absolutePos(new BlockPos(1,8,1)).getBottomCenter());
        var pos = p.blockPosition().south(2);
        try {
            SinEngine.select(p, GREED);
            GreedVaultMenu.open(p);
            t.assertTrue(p.containerMenu == p.inventoryMenu, "unawakened vault opened");
            SinEngine.karma(p, GREED, 1100, false);
            for (int i : new int[]{0, 1, 5, 6, 7}) t.assertTrue(SinEngine.unlock(p, GREED, TREE[i]), TREE[i]);
            GreedVaultMenu.open(p);
            t.assertTrue(p.containerMenu instanceof GreedVaultMenu, "server did not open the vault");
            p.closeContainer();
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
            var chest = (RandomizableContainer)level.getBlockEntity(pos);
            chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, 12L);
            var hit = new BlockHitResult(pos.getCenter(), Direction.NORTH, pos, false);
            for (int i = 0; i < 2; i++) {
                p.gameMode.useItemOn(p, level, p.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                t.assertTrue(chest.getLootTable() == null && p.getData(SinData.PLAYER).paths().get(GREED).karma() == 1124,
                        "stash should pay exactly once for a successful opening");
                p.closeContainer();
            }
        } finally { level.removeBlock(pos, false); p.discard(); channel.finishAndReleaseAll(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed_team")
    public static void dividends(GameTestHelper t) {
        var p = player(t, true);
        var level = t.getLevel();
        var ally = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "SinMiner"));
        var team = level.getScoreboard().addPlayerTeam("goldTeam");
        var ore = p.blockPosition().east(3);
        try {
            ally.setPos(p.position().add(2,0,0));
            level.addNewPlayer(p);
            level.addNewPlayer(ally);
            level.getScoreboard().addPlayerToTeam(ally.getScoreboardName(), team);
            level.getScoreboard().addPlayerToTeam(p.getScoreboardName(), team);
            GreedEconomy.updateAura(ally);
            t.assertTrue(ally.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) > 1.14, "missing mining aura");
            ally.getInventory().setItem(0, new ItemStack(Items.DIAMOND_PICKAXE));
            level.setBlockAndUpdate(ore, Blocks.IRON_ORE.defaultBlockState());
            ally.gameMode.destroyBlock(ore);
            t.assertTrue(p.getInventory().countItem(Items.GOLD_NUGGET) == 1
                    && !level.getEntitiesOfClass(ItemEntity.class, ally.getBoundingBox().inflate(3),
                    item -> item.getItem().is(Items.RAW_IRON)).isEmpty(), "dividend replaced original drop");
            ally.setPos(p.position().add(20,0,0));
            GreedEconomy.updateAura(ally);
            t.assertTrue(ally.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == 1, "stale aura");
        } finally {
            level.removeBlock(ore, false);
            level.getScoreboard().removePlayerTeam(team);
            level.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
            level.removePlayerImmediately(ally, Entity.RemovalReason.DISCARDED);
        }
        t.succeed();
    }
    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void alchemyAndPressure(GameTestHelper t) {
        var p = player(t, true);
        try {
            var menu = menu(p);
            var inv = p.getInventory();
            var favorite = new ItemStack(Items.WOODEN_AXE);
            favorite.setDamageValue(favorite.getMaxDamage()-1);
            favorite.enchant(p.registryAccess().holderOrThrow(Enchantments.UNBREAKING), 1);
            var named = new ItemStack(Items.BONE);
            named.set(DataComponents.CUSTOM_NAME, Component.literal("Keep"));
            inv.setItem(1, favorite);
            inv.setItem(2, named);
            inv.setItem(3, new ItemStack(Items.DIRT, 64));
            inv.setItem(4, new ItemStack(Items.DIRT, 8));
            inv.setItem(5, new ItemStack(Items.ROTTEN_FLESH, 64));
            inv.setItem(6, new ItemStack(Items.DIAMOND));
            t.assertTrue(menu.clickMenuButton(p, 11) && !menu.clickMenuButton(p, 11) && menu.clickMenuButton(p, 12)
                    && vault(p).auto && inv.countItem(Items.DIRT) == 64 && inv.countItem(Items.DIAMOND) == 1
                    && !favorite.isEmpty() && !named.isEmpty() && inv.countItem(COIN.get()) == 1 && inv.countItem(Items.GOLD_NUGGET) == 1,
                    "refining whitelist, reserve or toggle");
            reward(p, 0, 100);
            t.assertTrue(vault(p).rushUntil == now(p)+120, "rush deadline");
            vault(p).rushUntil = now(p);
            checkPressure(p);
            t.assertTrue(p.pressure == 3 && vault(p).fever == 0 && p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                    && of(p).shield == 0, "pressure damage, shield or debuff");
            wear(p, "sin_relic", new ItemStack(MONOCLE.get()));
            reward(p, 0, 100);
            var reaper = new ItemStack(REAPER.get());
            t.assertTrue(vault(p).rushUntil == now(p)+160 && GreedCombat.reap(p, reaper) && !rich(p)
                    && reaper.get(ENERGY.get()) == 20 && !GreedCombat.reap(p, reaper), "monocle or arc discharge");
        } finally { p.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void authority(GameTestHelper t) {
        var p = new Trader(t);
        var target = EntityType.RAVAGER.create(t.getLevel());
        try {
            SinEngine.select(p, ENVY);
            wear(p, "sin_mark", new ItemStack(MARK.get()));
            target.setPos(p.position().add(0,0,2));
            float hp = target.getHealth();
            GreedCombat.strike(p, target, 10);
            t.assertTrue(Math.abs(hp-target.getHealth()-11.2) < .01 && of(p).shield == 4 && of(p).edge > now(p)
                    && vault(p).authority == now(p)+360, "cross-path authority");
            target.invulnerableTime = 0;
            GreedCombat.strike(p, target, 10);
            t.assertTrue(of(p).shield == 4 && hp-target.getHealth() > 24, "authority cooldown or extra damage");
        } finally { p.discard(); target.discard(); }
        t.succeed();
    }

    @GameTest(template = "bastion/mobs/empty", batch = "greed")
    public static void forge(GameTestHelper t) {
        var level = t.getLevel();
        for (String pattern : List.of("GGDACG S ", " g gAg DC")) {
            var input = CraftingInput.of(3,3,pattern.chars().mapToObj(c -> switch(c) {
                case 'G' -> new ItemStack(Items.GOLD_BLOCK);
                case 'g' -> new ItemStack(Items.GOLD_INGOT);
                case 'A' -> new ItemStack(Items.AMETHYST_SHARD);
                case 'C' -> new ItemStack(COIN.get());
                case 'S' -> new ItemStack(Items.IRON_SWORD);
                case 'D' -> new ItemStack(Items.DIAMOND);
                default -> ItemStack.EMPTY;
            }).toList());
            var result = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level).orElseThrow().value()
                    .assemble(input, level.registryAccess());
            t.assertTrue(result.is(pattern.startsWith("G") ? REAPER.get() : MONOCLE.get()), "workbench result");
        }
        var weapon = new ItemStack(REAPER.get());
        weapon.set(ENERGY.get(), 5);
        var input = new SmithingRecipeInput(new ItemStack(CORE.get()), weapon, new ItemStack(COIN.get()));
        var result = level.getRecipeManager().getRecipeFor(RecipeType.SMITHING, input, level).orElseThrow().value()
                .assemble(input, level.registryAccess());
        t.assertTrue(result.is(REAPER.get()) && result.get(ENERGY.get()) == 100, "smithing did not recharge");
        t.succeed();
    }
}
