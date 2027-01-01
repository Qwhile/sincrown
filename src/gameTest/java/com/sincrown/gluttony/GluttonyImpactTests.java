package com.sincrown.gluttony;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.SinSlots;
import com.sincrown.registry.GluttonyItems;
import com.sincrown.registry.ModBlocks;
import com.sincrown.sin.SinEngine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import top.theillusivec4.curios.api.CuriosApi;
import static com.sincrown.gluttony.GluttonyState.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GluttonyImpactTests {
    private static final String EMPTY = "bastion/mobs/empty";

    private static final class Diner extends FakePlayer implements AutoCloseable {
        private final List<Zombie> zombies = new ArrayList<>();
        Diner(GameTestHelper t, String... nodes) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "ImpactFeaster"));
            setPos(t.absolutePos(new BlockPos(1, 8, 1)).getBottomCenter());
            setYRot(0);
            setXRot(0);
            SinEngine.select(this, GLUTTONY);
            SinEngine.karma(this, GLUTTONY, 1100, false);
            t.assertTrue(SinEngine.unlock(this, GLUTTONY, "gluttony_awakening"), "awaken");
            for (var id : nodes) t.assertTrue(SinEngine.unlock(this, GLUTTONY, id), id);
        }
        void mass(float target) {
            GluttonyState.gain(this, target - GluttonyState.mass(this));
            refresh(this);
        }
        void wearSatchel() {
            CuriosApi.getCuriosInventory(this).orElseThrow().getStacksHandler(SinSlots.RELIC).orElseThrow()
                    .getStacks().setStackInSlot(0, new ItemStack(GluttonyItems.SATCHEL.get()));
        }
        Zombie spawnZombie(GameTestHelper t, double dx, double dy, double dz) {
            Zombie z = new Zombie(EntityType.ZOMBIE, t.getLevel());
            Vec3 p = position().add(dx, dy, dz);
            z.setPos(p.x, p.y, p.z);
            z.setNoAi(true);
            t.assertTrue(t.getLevel().addFreshEntity(z), "zombie spawn");
            zombies.add(z);
            return z;
        }
        void clearItems(GameTestHelper t, double radius) {
            for (ItemEntity item : new ArrayList<>(t.getLevel().getEntitiesOfClass(ItemEntity.class,
                    new AABB(position(), position()).inflate(radius)))) item.discard();
        }
        @Override public void close() {
            GluttonyState.clear(this);
            for (Zombie z : zombies) z.discard();
            discard();
        }
    }

    private static final class Plot {
        private final GameTestHelper t;
        private final Map<BlockPos, BlockState> original = new HashMap<>();
        Plot(GameTestHelper t) { this.t = t; }
        void set(BlockPos local, Block block) {
            BlockPos pos = t.absolutePos(local);
            original.putIfAbsent(pos, t.getLevel().getBlockState(pos));
            t.getLevel().setBlockAndUpdate(pos, block.defaultBlockState());
        }
        boolean isAir(BlockPos local) { return t.getLevel().getBlockState(t.absolutePos(local)).isAir(); }
        void restore() {
            original.forEach((pos, state) -> t.getLevel().setBlockAndUpdate(pos, state));
            original.clear();
        }
    }

    private static void advanceClock(Diner p, int ticks) {
        var data = (net.minecraft.world.level.storage.ServerLevelData) p.serverLevel().getLevelData();
        data.setGameTime(data.getGameTime() + ticks);
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void mobilityScalesCapsAndCleansUp(GameTestHelper t) {
        try (var p = new Diner(t, "feast_cycle")) {
            double lastSpeed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            double lastJump = p.getAttributeValue(Attributes.JUMP_STRENGTH);
            double lastSafe = p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
            double lastStep = p.getAttributeValue(Attributes.STEP_HEIGHT);
            double lastEntityReach = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
            double lastBlockReach = p.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
            double lastAtkSpeed = p.getAttributeValue(Attributes.ATTACK_SPEED);
            for (int m = 20; m <= 100; m += 20) {
                p.mass(m);
                double s = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
                double j = p.getAttributeValue(Attributes.JUMP_STRENGTH);
                double sf = p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
                double st = p.getAttributeValue(Attributes.STEP_HEIGHT);
                double er = p.getAttributeValue(Attributes.ENTITY_INTERACTION_RANGE);
                double br = p.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
                double as = p.getAttributeValue(Attributes.ATTACK_SPEED);
                t.assertTrue(s > lastSpeed && j > lastJump && sf > lastSafe && st > lastStep && er > lastEntityReach && br > lastBlockReach,
                        "mobility increases with mass at " + m);
                t.assertTrue(as < lastAtkSpeed, "attack speed drops with mass at " + m);
                lastSpeed = s; lastJump = j; lastSafe = sf; lastStep = st; lastEntityReach = er; lastBlockReach = br; lastAtkSpeed = as;
            }
            eclipse(p);
            double giantJump = p.getAttributeValue(Attributes.JUMP_STRENGTH);
            double giantAs = p.getAttributeValue(Attributes.ATTACK_SPEED);
            t.assertTrue(giantJump - 0.42 < 0.65 + 1e-6 && giantJump > lastJump, "jump cap respected");
            t.assertTrue(giantAs >= 4.0 * 0.65 - 1e-6 && giantAs < lastAtkSpeed, "attack speed floor 65% respected");

            of(p).eclipse = now(p);
            p.mass(60);
            p.setShiftKeyDown(true);
            refresh(p);
            t.assertTrue(p.getScale() == 1 && p.getAttributeValue(Attributes.JUMP_STRENGTH) > 0.42 + 0.2, "sneak keeps jump boost");
            t.assertTrue(p.getAttributeValue(Attributes.SAFE_FALL_DISTANCE) >= 39, "sneak keeps safe fall");
            p.setShiftKeyDown(false);
            SinEngine.select(p, ENVY);
            t.assertTrue(Math.abs(p.getAttributeValue(Attributes.JUMP_STRENGTH) - 0.42) < 1e-4, "clear jump modifier");
            t.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - 4.0) < 1e-4, "clear attack speed modifier");
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void hardnessLadderAndProtectionGates(GameTestHelper t) {
        Plot plot = new Plot(t);
        try (var p = new Diner(t, "feast_cycle")) {
            p.mass(50);
            BlockPos dirt = t.absolutePos(new BlockPos(3, 8, 1));
            BlockPos cobble = t.absolutePos(new BlockPos(4, 8, 1));
            BlockPos stone = t.absolutePos(new BlockPos(5, 8, 1));
            BlockPos deepslate = t.absolutePos(new BlockPos(6, 8, 1));
            BlockPos iron = t.absolutePos(new BlockPos(7, 8, 1));
            plot.set(new BlockPos(3, 8, 1), Blocks.DIRT);
            plot.set(new BlockPos(4, 8, 1), Blocks.COBBLESTONE);
            plot.set(new BlockPos(5, 8, 1), Blocks.STONE);
            plot.set(new BlockPos(6, 8, 1), Blocks.DEEPSLATE);
            plot.set(new BlockPos(7, 8, 1), Blocks.IRON_BLOCK);
            var level = p.serverLevel();

            t.assertTrue(GluttonyMassImpact.tierOf(p) == GluttonyMassImpact.Tier.T2, "50 mass is T2");
            t.assertTrue(GluttonyMassImpact.canCrushBlock(p, level, dirt, GluttonyMassImpact.impactHardness(GluttonyMassImpact.Tier.T2)), "T2 landing breaks dirt");
            t.assertTrue(!GluttonyMassImpact.canCrushBlock(p, level, cobble, GluttonyMassImpact.impactHardness(GluttonyMassImpact.Tier.T2)), "T2 landing cannot break cobble");

            p.mass(80);
            t.assertTrue(GluttonyMassImpact.tierOf(p) == GluttonyMassImpact.Tier.T3, "80 mass is T3");
            t.assertTrue(GluttonyMassImpact.canCrushBlock(p, level, stone, GluttonyMassImpact.impactHardness(GluttonyMassImpact.Tier.T3)), "T3 landing breaks stone");
            t.assertTrue(!GluttonyMassImpact.canCrushBlock(p, level, cobble, GluttonyMassImpact.impactHardness(GluttonyMassImpact.Tier.T3)), "T3 landing cannot break cobble");
            t.assertTrue(GluttonyMassImpact.canCrushBlock(p, level, deepslate, GluttonyMassImpact.chargeHardness(GluttonyMassImpact.Tier.T3)), "T3 charge breaks deepslate");
            t.assertTrue(!GluttonyMassImpact.canCrushBlock(p, level, iron, GluttonyMassImpact.chargeHardness(GluttonyMassImpact.Tier.T3)), "T3 charge cannot break iron block");
            t.assertTrue(GluttonyMassImpact.canCrushBlock(p, level, iron, GluttonyMassImpact.chargeHardness(GluttonyMassImpact.Tier.T4)), "T4 charge breaks iron block");

            BlockPos obsidian = t.absolutePos(new BlockPos(8, 8, 1));
            BlockPos netherite = t.absolutePos(new BlockPos(9, 8, 1));
            BlockPos debris = t.absolutePos(new BlockPos(10, 8, 1));
            BlockPos anvil = t.absolutePos(new BlockPos(11, 8, 1));
            BlockPos bedrock = t.absolutePos(new BlockPos(12, 8, 1));
            BlockPos chest = t.absolutePos(new BlockPos(13, 8, 1));
            BlockPos altar = t.absolutePos(new BlockPos(14, 8, 1));
            plot.set(new BlockPos(8, 8, 1), Blocks.OBSIDIAN);
            plot.set(new BlockPos(9, 8, 1), Blocks.NETHERITE_BLOCK);
            plot.set(new BlockPos(10, 8, 1), Blocks.ANCIENT_DEBRIS);
            plot.set(new BlockPos(11, 8, 1), Blocks.ANVIL);
            plot.set(new BlockPos(12, 8, 1), Blocks.BEDROCK);
            plot.set(new BlockPos(13, 8, 1), Blocks.CHEST);
            plot.set(new BlockPos(14, 8, 1), ModBlocks.ALTAR.get());
            for (BlockPos pos : List.of(obsidian, netherite, debris, anvil, bedrock, chest, altar)) {
                t.assertTrue(!GluttonyMassImpact.canCrushBlock(p, level, pos, GluttonyMassImpact.chargeHardness(GluttonyMassImpact.Tier.T4)),
                        "T4 never breaks protected block " + level.getBlockState(pos));
            }

            com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_DESTRUCTION.set(false);
            try {
                t.assertTrue(!GluttonyMassImpact.canCrushBlock(p, level, dirt, 10f), "config disables destruction");
            } finally {
                com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_DESTRUCTION.set(true);
            }
        } finally { plot.restore(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void chargeBreaksWallHitsAndRespectsSneak(GameTestHelper t) {
        Plot plot = new Plot(t);
        try (var p = new Diner(t, "feast_cycle")) {
            p.setYRot(0); // facing +Z
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 4; z++) for (int y = 8; y <= 12; y++) {
                plot.set(new BlockPos(1 + x, y, 1 + z), Blocks.AIR);
            }
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 4; z++) plot.set(new BlockPos(1 + x, 7, 1 + z), Blocks.BEDROCK);
            for (int x = -1; x <= 1; x++) for (int y = 8; y <= 9; y++) {
                plot.set(new BlockPos(1 + x, y, 1 + 1), Blocks.COBBLESTONE);
            }
            plot.set(new BlockPos(1, 10, 1 + 1), Blocks.IRON_BLOCK);
            plot.set(new BlockPos(1, 8, 1 + 4), Blocks.COBBLESTONE);
            Vec3 base = t.absolutePos(new BlockPos(1, 8, 1)).getBottomCenter();
            p.setPos(base);
            p.mass(30); // T1
            Vec3 contact = base.add(0, 0, 0.5 - p.getBbWidth() / 2 - 0.01);
            p.setPos(contact.add(0, 0, -2.5));
            Zombie target = p.spawnZombie(t, 0, 0, 1.3);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            p.setSprinting(true);
            p.setShiftKeyDown(false);
            for (int i = 0; i <= 10; i++) {
                advanceClock(p, 1);
                p.setOnGround(true);
                p.setPos(contact.add(0, 0, (i - 10) * 0.25));
                p.setDeltaMovement(0, 0, 0.25);
                GluttonyMassImpact.tick(p);
                if (i < 10) t.assertTrue(!plot.isAir(new BlockPos(1, 8, 2)), "no remote wall breaking");
            }
            t.assertTrue(plot.isAir(new BlockPos(1, 8, 2)), "wall cobble broken by charge");
            t.assertTrue(!plot.isAir(new BlockPos(1, 10, 2)), "iron block not broken by T1 charge");
            t.assertTrue(!plot.isAir(new BlockPos(1, 8, 5)), "far block not broken by charge");
            float loss = target.getMaxHealth() - target.getHealth();
            t.assertTrue(Math.abs(loss - 6.4f) < 0.01f, "30 mass charge: 8 -> 6.4, got " + loss);
            t.assertTrue(target.getDeltaMovement().z > 1.5, "charge pushes zombie forward: " + target.getDeltaMovement());

            for (int x = -1; x <= 1; x++) for (int y = 8; y <= 9; y++) {
                plot.set(new BlockPos(1 + x, y, 1 + 1), Blocks.COBBLESTONE);
            }
            p.setPos(contact.add(0, 0, -0.1));
            p.setYRot(180);
            GluttonyMassImpact.tick(p);
            p.setYRot(0);
            p.setPos(contact);
            advanceClock(p, 1);
            GluttonyMassImpact.tick(p);
            t.assertTrue(!plot.isAir(new BlockPos(1, 8, 2)), "one wall per sprint");
            Zombie fresh = p.spawnZombie(t, 0, 0, 1.3);
            p.setShiftKeyDown(true);
            float hp = fresh.getHealth();
            for (int i = 0; i < 10; i++) {
                advanceClock(p, 1);
                p.setOnGround(true);
                p.setDeltaMovement(0, 0, 0.2);
                GluttonyMassImpact.tick(p);
            }
            t.assertTrue(!plot.isAir(new BlockPos(1, 8, 2)), "sneak prevents charge destruction");
            t.assertTrue(fresh.getHealth() == hp, "sneak prevents charge damage");
            p.setShiftKeyDown(false);
            p.setSprinting(false);
        } finally { plot.restore(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void clippedSprintStillCrushesContactOnly(GameTestHelper t) {
        Plot plot = new Plot(t);
        try (var p = new Diner(t, "feast_cycle")) {
            BlockPos wall = new BlockPos(1, 9, 5);
            plot.set(wall, Blocks.GLASS);
            plot.set(wall.above(), Blocks.CHEST);
            plot.set(wall.above(2), Blocks.OBSIDIAN);
            plot.set(wall.below(), Blocks.DIRT);
            plot.set(wall.south(), Blocks.GLASS);
            p.mass(100);
            p.refreshDimensions();
            Vec3 contact = t.absolutePos(wall).getBottomCenter().add(0, 0, -0.5 - p.getBbWidth() / 2);
            p.setOnGround(true);
            p.setSprinting(true);
            for (int i = 0; i <= 10; i++) {
                p.setPos(contact.add(0, 0, (i - 10) * 0.25 - 0.18));
                GluttonyMassImpact.tick(p);
            }
            t.assertTrue(!plot.isAir(wall), "no breaking a wall before contact");
            // LocalPlayer can send STOP_SPRINTING before the final clipped move.
            p.setSprinting(false);
            p.setPos(contact);
            p.setDeltaMovement(Vec3.ZERO);
            GluttonyMassImpact.tick(p);
            t.assertTrue(plot.isAir(wall), "clipped sprint must break front glass below 120 mass");
            t.assertTrue(!plot.isAir(wall.below()) && !plot.isAir(wall.south()), "no floor or second layer");
            t.assertTrue(!plot.isAir(wall.above()) && !plot.isAir(wall.above(2)), "keep container and obsidian");
        } finally { plot.restore(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void shortJumpNotAStep(GameTestHelper t) {
        Plot plot = new Plot(t);
        try (var p = new Diner(t, "feast_cycle")) {
            BlockPos floor = new BlockPos(1, 8, 1);
            plot.set(floor, Blocks.DIRT);
            Vec3 feet = t.absolutePos(floor.above()).getBottomCenter();
            p.setPos(feet);
            eclipse(p);
            advanceClock(p, 40);
            p.setOnGround(true);
            GluttonyMassImpact.tick(p);
            Zombie near = p.spawnZombie(t, 1.5, 0, 0);
            shortArc(p, feet);
            t.assertTrue(near.getHealth() == near.getMaxHealth() && !plot.isAir(floor), "stepping off a ledge is not a jump");
            p.jumpFromGround();
            shortArc(p, feet);
            t.assertTrue(near.getHealth() < near.getMaxHealth() && shield(p) == 0 && !plot.isAir(floor),
                    "short jump damages mobs without a fall event, but gives no free shield or crater");
            Zombie fresh = p.spawnZombie(t, -1.5, 0, 0);
            advanceClock(p, 25);
            GluttonyMassImpact.tick(p);
            t.assertTrue(fresh.getHealth() == fresh.getMaxHealth(), "remaining grounded cannot trigger a second landing");
            p.jumpFromGround();
            dropLanding(p);
            t.assertTrue(shield(p) == 12 && !plot.isAir(floor), "even a boosted jump to the same level cannot dig");
        } finally { plot.restore(); }
        t.succeed();
    }

    private static void shortArc(Diner p, Vec3 feet) {
        p.setOnGround(false);
        for (double height : new double[] {0.42, 0.75, 1.12, 1.25, 1.17, 0.8, 0.44}) {
            p.setPos(feet.add(0, height, 0));
            GluttonyMassImpact.tick(p);
        }
        p.setOnGround(true);
        p.setPos(feet);
        GluttonyMassImpact.tick(p);
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void walkingTramplePushesButNeverDigs(GameTestHelper t) {
        Plot plot = new Plot(t);
        try (var p = new Diner(t, "feast_cycle")) {
            BlockPos floor = new BlockPos(1, 8, 1);
            plot.set(floor, Blocks.DIRT);
            Vec3 feet = t.absolutePos(floor.above()).getBottomCenter();
            p.setPos(feet);
            p.setOnGround(true);
            p.mass(55);
            GluttonyMassImpact.tick(p);
            Zombie target = p.spawnZombie(t, 0, 0, 1.5);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            p.setPos(feet.add(0, 0, 0.1));
            GluttonyMassImpact.tick(p);
            float loss = target.getMaxHealth() - target.getHealth();
            t.assertTrue(Math.abs(loss - 2.92f) < 0.01f, "55 mass trample: 3.65 -> 2.92, got " + loss);
            t.assertTrue(target.getDeltaMovement().z > 0.55, "trample knocks mobs further: " + target.getDeltaMovement());
            eclipse(p);
            advanceClock(p, 6);
            p.setPos(feet.add(0, 0, 0.2));
            GluttonyMassImpact.tick(p);
            t.assertTrue(!plot.isAir(floor), "even 145 mass cannot dig by walking");
        } finally { plot.restore(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void standingJumpStartsAtT3(GameTestHelper t) {
        try (var p = new Diner(t, "feast_cycle")) {
            Vec3 feet = p.position();
            p.setOnGround(true);
            Zombie target = p.spawnZombie(t, 1.5, 0, 0);
            p.mass(74.99f);
            p.jumpFromGround();
            shortArc(p, feet);
            t.assertTrue(target.getHealth() == target.getMaxHealth(), "T2 short jump causes no shockwave");
            p.mass(75);
            p.jumpFromGround();
            shortArc(p, feet);
            t.assertTrue(target.getHealth() < target.getMaxHealth(), "T3 standing jump damages a nearby mob");
            t.assertTrue(target.getDeltaMovement().x > 2.2, "landing pushes mob outward");
        }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void tramplePreservesTopSoil(GameTestHelper t) {
        Plot plot = new Plot(t);
        try (var p = new Diner(t, "feast_cycle")) {
            for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 8; y <= 11; y++) {
                plot.set(new BlockPos(1 + x, y, 1 + z), Blocks.STONE);
            }
            plot.set(new BlockPos(1, 8, 2), Blocks.DIRT);
            plot.set(new BlockPos(2, 8, 1), Blocks.DIRT);
            plot.set(new BlockPos(2, 8, 2), Blocks.DIRT);
            var feet = t.absolutePos(new BlockPos(1, 9, 1)).getBottomCenter();
            p.setPos(feet);
            p.mass(55); // T2
            p.clearItems(t, 20);
            for (int i = 1; i <= 24; i++) {
                advanceClock(p, 1);
                p.setOnGround(true);
                p.setPos(feet.add(i * 0.07, 0, i * 0.07));
                p.setDeltaMovement(0.07, 0, 0.07);
                GluttonyMassImpact.tick(p);
            }
            t.assertTrue(!plot.isAir(new BlockPos(2, 8, 2)), "T2 trample preserves dirt below");
            t.assertTrue(!plot.isAir(new BlockPos(1, 8, 1)) && !plot.isAir(new BlockPos(3, 8, 3)), "T2 trample spared stone");
            for (ItemEntity item : t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(feet, feet).inflate(15))) {
                t.assertTrue(!item.getItem().is(Items.DIRT) && !item.getItem().is(Items.COBBLESTONE),
                        "trample never drops items");
            }
        } finally { plot.restore(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void landingHeightElytraAndEclipseRules(GameTestHelper t) {
        t.assertTrue(GluttonyMassImpact.impactRadius(GluttonyMassImpact.Tier.T2, 20)
                > GluttonyMassImpact.impactRadius(GluttonyMassImpact.Tier.T2, 6), "higher fall larger radius");
        t.assertTrue(GluttonyMassImpact.impactStrength(120) == 60f, "strength soft-capped at 60");
        float dive = GluttonyMassImpact.effectiveImpactHeight(4, 0, 2.8f, true);
        float glide = GluttonyMassImpact.effectiveImpactHeight(4, 0, 0.6f, true);
        t.assertTrue(dive > 25 && glide == 0f, "elytra speed governs impact while level glide does not");
        t.assertTrue(GluttonyMassImpact.elytraEquivalentHeight(12) == 49.5f, "elytra speed cap 5.5 blocks/tick");

        Plot plot = new Plot(t);
        try (var p = new Diner(t, "feast_cycle")) {
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                plot.set(new BlockPos(1 + x, 7, 1 + z), Blocks.BEDROCK);
                plot.set(new BlockPos(1 + x, 8, 1 + z), Blocks.DIRT);
                for (int y = 9; y <= 26; y++) plot.set(new BlockPos(1 + x, y, 1 + z), Blocks.AIR);
            }
            BlockPos landLocal = new BlockPos(1, 8, 1);
            plot.set(new BlockPos(2, 8, 1), Blocks.COBBLESTONE);
            plot.set(new BlockPos(1, 8, 2), Blocks.DIRT);
            var feet = t.absolutePos(landLocal.above()).getBottomCenter();
            p.mass(55);

            p.setOnGround(false);
            p.setPos(feet.add(0, 15, 0));
            p.setDeltaMovement(0, -0.5, 0);
            GluttonyMassImpact.tick(p);
            for (int i = 1; i <= 10; i++) {
                p.setOnGround(false);
                p.setPos(feet.add(0, 15 - i * 1.2, 0));
                p.setDeltaMovement(0, -1.2, 0);
                GluttonyMassImpact.tick(p);
            }
            p.clearItems(t, 20);
            p.setOnGround(true);
            p.setPos(feet);
            Zombie z = p.spawnZombie(t, 1.2, 0, 0);
            p.fallDistance = 14f;
            GluttonyMassImpact.tick(p);
            t.assertTrue(!plot.isAir(new BlockPos(1, 8, 2)), "T2 landing does not break dirt");
            t.assertTrue(!plot.isAir(new BlockPos(2, 8, 1)), "T2 landing crater spared cobble");
            t.assertTrue(z.getHealth() < z.getMaxHealth(), "T2 landing damaged nearby zombie");
            t.assertTrue(net.neoforged.neoforge.common.CommonHooks.onLivingFall(p, 14f, 1f) == null, "T2 impact cancels fall damage event");

            // T4 eclipse landing breaks cobble and grants shield at 4 blocks drop.
            eclipse(p);
            GluttonyMassImpact.resetImpactCooldown(p);
            plot.set(new BlockPos(1, 8, 2), Blocks.COBBLESTONE);
            plot.set(new BlockPos(1, 8, 3), Blocks.COBBLESTONE);
            p.setOnGround(false);
            p.setPos(feet.add(0, 4, 0));
            p.setDeltaMovement(0, -0.5, 0);
            GluttonyMassImpact.tick(p);
            for (int i = 1; i <= 4; i++) {
                p.setOnGround(false);
                p.setPos(feet.add(0, 4 - i, 0));
                p.setDeltaMovement(0, -1, 0);
                GluttonyMassImpact.tick(p);
            }
            p.setOnGround(true);
            p.setPos(feet);
            GluttonyMassImpact.tick(p);
            t.assertTrue(plot.isAir(new BlockPos(1, 8, 3)) || plot.isAir(new BlockPos(1, 8, 2)), "T4 meteor breaks cobble");
            t.assertTrue(shield(p) > 0, "T4 meteor grants shield");
            t.assertTrue(giant(p), "still in eclipse");

            plot.set(new BlockPos(1, 8, 2), Blocks.DIRT);
            p.setShiftKeyDown(true);
            p.setOnGround(false);
            p.setPos(feet.add(0, 10, 0));
            GluttonyMassImpact.tick(p);
            p.setOnGround(true);
            p.setPos(feet);
            GluttonyMassImpact.tick(p);
            t.assertTrue(!plot.isAir(new BlockPos(1, 8, 2)), "sneak landing breaks nothing");
            p.setShiftKeyDown(false);
        } finally { plot.restore(); }
        t.succeed();
    }

    @GameTest(template = EMPTY, batch = "gluttony_impact")
    public static void configGatesDropsAndMobilityCaps(GameTestHelper t) {
        Plot plot = new Plot(t);
        var cfg = com.sincrown.config.SinCrownConfig.class;
        try (var p = new Diner(t, "feast_cycle")) {
            for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) {
                plot.set(new BlockPos(1 + x, 7, 1 + z), Blocks.BEDROCK);
                plot.set(new BlockPos(1 + x, 8, 1 + z), Blocks.BEDROCK);
                for (int y = 9; y <= 26; y++) plot.set(new BlockPos(1 + x, y, 1 + z), Blocks.AIR);
            }
            var feet = t.absolutePos(new BlockPos(1, 9, 1)).getBottomCenter();
            p.setPos(feet);
            p.mass(80); // T3 with feast_cycle cap 100 (<100 avoids frenzy)

            // Mobility scale 3.0 hits caps instead of growing without bound.
            com.sincrown.config.SinCrownConfig.GLUTTONY_MOBILITY.set(3.0);
            try {
                p.mass(80);
                double baseStep = p.getAttribute(Attributes.STEP_HEIGHT).getBaseValue();
                t.assertTrue(Math.abs(p.getAttributeValue(Attributes.STEP_HEIGHT) - (baseStep + 2.4)) < 0.01, "step height capped at 2.4 modifier, got " + p.getAttributeValue(Attributes.STEP_HEIGHT));
                t.assertTrue(p.getAttribute(Attributes.SAFE_FALL_DISTANCE).getModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sincrown", "endless_maw")) != null, "safe fall modifier present");
                double sfMod = p.getAttribute(Attributes.SAFE_FALL_DISTANCE).getModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sincrown", "endless_maw")).amount();
                t.assertTrue(sfMod <= 65.001, "safe fall modifier capped at 65: " + sfMod);
                t.assertTrue(p.getAttributeValue(Attributes.ATTACK_SPEED) >= 4.0 * 0.65 - 1e-4, "attack speed floor respected at mobilityScale=3");
            } finally {
                com.sincrown.config.SinCrownConfig.GLUTTONY_MOBILITY.set(1.0);
            }

            // Mobility scale 0 disables mass mobility gains.
            com.sincrown.config.SinCrownConfig.GLUTTONY_MOBILITY.set(0.0);
            try {
                refresh(p);
                t.assertTrue(Math.abs(p.getAttributeValue(Attributes.JUMP_STRENGTH) - 0.42) < 1e-4, "mobilityScale=0 disables jump bonus");
                t.assertTrue(Math.abs(p.getAttributeValue(Attributes.ATTACK_SPEED) - 4.0) < 1e-4, "mobilityScale=0 disables attack speed penalty");
            } finally {
                com.sincrown.config.SinCrownConfig.GLUTTONY_MOBILITY.set(1.0);
            }

            // Same tier, hardness and height on either side of the terrain-only threshold.
            p.wearSatchel();
            p.mass(119.99f);
            t.assertTrue(mass(p) < 120 && mass(p) > 119, "set mass just below 120");
            plot.set(new BlockPos(2, 8, 1), Blocks.STONE);
            plot.set(new BlockPos(1, 8, 2), Blocks.DIRT);
            Zombie below = p.spawnZombie(t, 1.2, 0, 0);
            dropLanding(p);
            t.assertTrue(!plot.isAir(new BlockPos(1, 8, 2)) && !plot.isAir(new BlockPos(2, 8, 1)), "119.99 preserves dirt and stone");
            t.assertTrue(below.getHealth() < below.getMaxHealth(), "119.99 still damages mobs on landing");
            p.mass(120);
            t.assertTrue(mass(p) == 120, "relic permits exactly 120 mass");
            p.clearItems(t, 20);
            dropLanding(p);
            t.assertTrue(plot.isAir(new BlockPos(2, 8, 1)), "120 mass landing breaks stone");
            boolean gotCobble = t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(feet, feet).inflate(12)).stream()
                    .anyMatch(i -> i.getItem().is(Items.COBBLESTONE));
            t.assertTrue(gotCobble, "landing stone drop produces cobblestone via pickaxe harvest rule");

            // gluttonyMassBlockDrops=false removes blocks without spawning items.
            p.clearItems(t, 20);
            com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_BLOCK_DROPS.set(false);
            try {
                plot.set(new BlockPos(1, 8, 2), Blocks.DIRT);
                dropLanding(p);
                t.assertTrue(plot.isAir(new BlockPos(1, 8, 2)), "landing still breaks dirt when drops disabled");
                for (ItemEntity it : t.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(feet, feet).inflate(12))) {
                    t.assertTrue(!it.getItem().is(Items.DIRT), "no dirt item dropped when gluttonyMassBlockDrops=false");
                }
            } finally {
                com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_BLOCK_DROPS.set(true);
            }

            // gluttonyMassDestruction=false blocks terrain damage but keeps entity impact damage.
            plot.set(new BlockPos(1, 8, 2), Blocks.DIRT);
            Zombie z = p.spawnZombie(t, 1.2, 0, 0);
            com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_DESTRUCTION.set(false);
            try {
                dropLanding(p);
                t.assertTrue(!plot.isAir(new BlockPos(1, 8, 2)), "gluttonyMassDestruction=false preserves dirt");
                t.assertTrue(z.getHealth() < z.getMaxHealth(), "gluttonyMassDestruction=false still deals impact damage");
            } finally {
                com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_DESTRUCTION.set(true);
            }
        } finally {
            com.sincrown.config.SinCrownConfig.GLUTTONY_MOBILITY.set(1.0);
            com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_BLOCK_DROPS.set(true);
            com.sincrown.config.SinCrownConfig.GLUTTONY_MASS_DESTRUCTION.set(true);
            plot.restore();
        }
        t.succeed();
    }

    private static void dropLanding(Diner p) {
        var feet = p.position();
        advanceClock(p, 40);
        GluttonyMassImpact.resetImpactCooldown(p);
        p.setOnGround(false);
        p.setPos(feet.add(0, 14, 0));
        p.setDeltaMovement(0, -0.5, 0);
        GluttonyMassImpact.tick(p);
        for (int i = 1; i <= 10; i++) {
            p.setOnGround(false);
            p.setPos(feet.add(0, 14 - i * 1.2, 0));
            p.setDeltaMovement(0, -1.4, 0);
            GluttonyMassImpact.tick(p);
        }
        p.setOnGround(true);
        p.setPos(feet);
        p.fallDistance = 12f;
        GluttonyMassImpact.tick(p);
    }
}
