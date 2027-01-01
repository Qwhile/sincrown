package com.sincrown.gluttony;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.registry.ModBlocks;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinTargets;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

/**
 * Mass-driven momentum destruction for Gluttony: sprint charge, walking trample and landing impacts.
 * Server-authoritative, never calls Level#explode, never loads chunks, and preserves protected blocks.
 */
public final class GluttonyMassImpact {
    public enum Tier { T0, T1, T2, T3, T4 }
    private static final float CRATER_MASS = 120f;
    private static final float CONTACT_DAMAGE_SCALE = 0.8f;

    private static final class Motion {
        boolean initialized, wasAirborne, lastTickElytra, sawElytra, fallWhistled;
        int airTicks;
        double peakY, prevX, prevZ, sprintDistance;
        boolean wallHit, jumped;
        double takeoffY;
        float recentFallSpeed, lastFallEventDist;
        long nextTrample, lastImpact = -30, lastTrampleSound;
        final Map<UUID, Long> chargeHits = new HashMap<>(), trampleHits = new HashMap<>();
        void clearAir() {
            wasAirborne = false;
            jumped = false;
            lastTickElytra = false;
            sawElytra = false;
            fallWhistled = false;
            airTicks = 0;
            peakY = 0;
            recentFallSpeed = 0;
            lastFallEventDist = 0;
        }
    }

    private static final Supplier<AttachmentType<Motion>> MOTION = SinData.TYPES.register("gluttony_mass_motion",
            () -> AttachmentType.builder(Motion::new).build());

    private GluttonyMassImpact() {}

    public static void register() {
        NeoForge.EVENT_BUS.addListener(GluttonyMassImpact::onFall);
        NeoForge.EVENT_BUS.addListener((LivingEvent.LivingJumpEvent event) -> {
            // ServerGamePacketListenerImpl calls jumpFromGround before moving the player.
            if (event.getEntity() instanceof ServerPlayer p && p.onGround() && (GluttonyState.awake(p) || GluttonyState.giant(p))) {
                Motion m = ofMotion(p);
                m.jumped = true;
                m.takeoffY = p.getY();
            }
        });
    }

    static Motion ofMotion(ServerPlayer p) { return p.getData(MOTION); }

    static void resetImpactCooldown(ServerPlayer p) { ofMotion(p).lastImpact = -30; }

    public static void reset(ServerPlayer p) {
        if (p.hasData(MOTION)) p.removeData(MOTION);
    }

    public static Tier tierOf(ServerPlayer p) {
        if (GluttonyState.giant(p)) return Tier.T4;
        if (!GluttonyState.awake(p)) return Tier.T0;
        float m = GluttonyState.mass(p);
        if (m < 20f) return Tier.T0;
        if (m < 45f) return Tier.T1;
        if (m < 75f) return Tier.T2;
        return Tier.T3;
    }

    public static float chargeHardness(Tier tier) {
        return switch (tier) {
            case T0 -> 0f;
            case T1 -> 2.0f;
            case T2 -> 2.5f;
            case T3 -> 3.0f;
            case T4 -> 5.0f;
        };
    }

    public static float impactHardness(Tier tier) {
        return switch (tier) {
            case T0, T1 -> 0f;
            case T2 -> 0.6f;
            case T3 -> 1.5f;
            case T4 -> 3.5f;
        };
    }

    public static float impactMinHeight(Tier tier) {
        return switch (tier) {
            case T2 -> 6f;
            case T3 -> 5f;
            case T4 -> 2.5f;
            case T0, T1 -> Float.POSITIVE_INFINITY;
        };
    }

    /** Elytra dive converts pre-landing vertical speed (blocks/tick) into equivalent impact height. */
    public static float elytraEquivalentHeight(float verticalSpeed) {
        if (verticalSpeed < 1.2f) return 0f;
        return Math.min(verticalSpeed, 5.5f) * 9f;
    }

    public static float effectiveImpactHeight(double fallDrop, float fallEventDist, float recentSpeed, boolean byElytra) {
        if (byElytra) {
            float eq = elytraEquivalentHeight(recentSpeed);
            if (eq <= 0f) return 0f;
            return eq + (float) Math.min(Math.max(0, fallDrop), eq * 0.2);
        }
        return (float) Math.max(0, Math.max(fallDrop, fallEventDist));
    }

    public static float impactStrength(float effectiveHeight) { return Math.min(60f, effectiveHeight); }

    public static double impactRadius(Tier tier, float strength) {
        float s = impactStrength(strength);
        return switch (tier) {
            case T2 -> Math.min(6.0, 2.5 + 0.06 * s);
            case T3 -> Math.min(7.5, 3.0 + 0.07 * s);
            case T4 -> Math.min(10.5, 5.0 + 0.08 * s);
            default -> 0;
        };
    }

    public static float impactDamage(Tier tier, float strength, float mass) {
        float s = impactStrength(strength);
        float base = switch (tier) {
            case T2 -> 7f + 0.45f * s;
            case T3 -> 12f + 0.6f * s;
            case T4 -> (24f + 0.85f * s) * 1.2f;
            default -> 0f;
        };
        float tierScale = 0.7f + 0.3f * (mass / 100f);
        return base * tierScale * SinCrownConfig.GLUTTONY_IMPACT.get().floatValue();
    }

    // ---- Block gate and safe destruction ----

    static boolean canCrushBlock(ServerPlayer p, ServerLevel level, BlockPos pos, float maxHardness) {
        if (!SinCrownConfig.GLUTTONY_MASS_DESTRUCTION.get() || maxHardness <= 0f) return false;
        if (!level.isLoaded(pos) || !level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
        if (!level.mayInteract(p, pos) || (!p.isCreative() && !p.mayBuild())) return false;
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return false;
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0f || hardness > maxHardness) return false;
        if (state.hasBlockEntity()) return false;
        @SuppressWarnings("deprecation")
        float resistance = state.getBlock().getExplosionResistance();
        if (resistance >= 1200f) return false;
        Block block = state.getBlock();
        if (block instanceof Portal || state.is(BlockTags.PORTALS)) return false;
        return !state.is(ModBlocks.ALTAR.get()) && !state.is(ModBlocks.PEDESTAL.get());
    }

    static boolean destroyCrushed(ServerPlayer p, ServerLevel level, BlockPos pos, float maxHardness, boolean dropItems) {
        if (!canCrushBlock(p, level, pos, maxHardness)) return false;
        BlockState state = level.getBlockState(pos);
        if (CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, pos, state).isCanceled()
                || level.getBlockState(pos) != state) return false;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state).setPos(pos),
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 5, 0.25, 0.25, 0.25, 0.02);
        if (dropItems && level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) {
            Block block = state.getBlock();
            block.playerWillDestroy(level, pos, state, p);
            if (!state.onDestroyedByPlayer(level, pos, p, true, level.getFluidState(pos))) return false;
            block.destroy(level, pos, state);
            ItemStack tool = state.is(BlockTags.MINEABLE_WITH_PICKAXE) ? new ItemStack(Items.DIAMOND_PICKAXE)
                    : state.is(BlockTags.MINEABLE_WITH_SHOVEL) ? new ItemStack(Items.DIAMOND_SHOVEL) : ItemStack.EMPTY;
            block.playerDestroy(level, p, pos, state, null, tool);
            return true;
        }
        return level.removeBlock(pos, false);
    }

    private static int breakRegion(ServerPlayer p, ServerLevel level, BlockPos origin, double horizontalRadius,
                                   int yMinOffset, int yMaxOffset, float maxHardness, int maxBlocks, boolean dropItems) {
        List<BlockPos> candidates = new ArrayList<>();
        int range = (int) Math.ceil(horizontalRadius);
        double rSq = horizontalRadius * horizontalRadius;
        for (BlockPos cursor : BlockPos.betweenClosed(origin.offset(-range, yMinOffset, -range),
                origin.offset(range, yMaxOffset, range))) {
            BlockPos pos = cursor.immutable();
            double dx = pos.getX() + 0.5 - (origin.getX() + 0.5);
            double dz = pos.getZ() + 0.5 - (origin.getZ() + 0.5);
            if (dx * dx + dz * dz > rSq) continue;
            if (canCrushBlock(p, level, pos, maxHardness)) candidates.add(pos);
        }
        candidates.sort(Comparator.comparingDouble(pos -> pos.distSqr(origin)));
        int broken = 0;
        for (BlockPos pos : candidates) {
            if (broken >= maxBlocks) break;
            if (destroyCrushed(p, level, pos, maxHardness, dropItems)) broken++;
        }
        return broken;
    }

    private static void knockAway(ServerPlayer p, LivingEntity e, float knockback) {
        // Stronger displacement for mobs only; do not buff PvP or bypass boss resistance.
        double scale = SinTargets.isBoss(e) ? 0.35 : e instanceof Mob ? 1.35 : 1.0;
        e.knockback(knockback * scale, p.getX() - e.getX(), p.getZ() - e.getZ());
    }

    private static int damageArea(ServerPlayer p, Vec3 center, double radius, float damage, float knockback,
                                  Map<UUID, Long> cooldowns, long cooldownTicks, boolean applySlow) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        cooldowns.entrySet().removeIf(e -> e.getValue() <= now);
        AABB box = AABB.ofSize(center, radius * 2, radius * 2 + 2, radius * 2);
        int hitCount = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> SinTargets.canTarget(p, e))) {
            if (e.position().distanceToSqr(center) > radius * radius) continue;
            Long until = cooldowns.get(e.getUUID());
            if (until != null && until > now) continue;
            if (!GluttonyDamage.strike(p, e, damage, false, false)) continue;
            cooldowns.put(e.getUUID(), now + cooldownTicks);
            hitCount++;
            if (knockback > 0) knockAway(p, e, knockback);
            if (applySlow && e.position().distanceToSqr(center) <= (radius * 0.6) * (radius * 0.6)) {
                e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0), p);
            }
        }
        return hitCount;
    }

    // ---- Tick entry (called from GluttonyState.tick after refresh) ----

    static void tick(ServerPlayer p) {
        Motion m = ofMotion(p);
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        if (!m.initialized) {
            m.prevX = p.getX();
            m.prevZ = p.getZ();
            m.initialized = true;
        }
        Tier tier = tierOf(p);
        boolean inactive = p.getAbilities().flying || p.isPassenger() || p.isInWaterOrBubble() || p.isInLava() || !p.isAlive();
        if (inactive || tier == Tier.T0 || p.isShiftKeyDown()) {
            m.sprintDistance = 0;
            m.wallHit = false;
        }
        if (inactive) {
            m.clearAir();
            m.prevX = p.getX();
            m.prevZ = p.getZ();
            return;
        }
        if (p.onGround()) {
            if (m.wasAirborne) resolveLanding(p, tier, m, now);
            m.clearAir();
        } else {
            if (!m.wasAirborne) m.peakY = p.getY();
            m.wasAirborne = true;
            m.airTicks++;
            m.peakY = Math.max(m.peakY, p.getY());
            float down = (float) -p.getDeltaMovement().y;
            m.recentFallSpeed = Math.max(m.recentFallSpeed * 0.85f, Math.max(0f, down));
            m.lastTickElytra = p.isFallFlying();
            if (m.lastTickElytra) m.sawElytra = true;
            if (!m.fallWhistled && tier != Tier.T0 && tier != Tier.T1 && m.airTicks >= 5) {
                float threshold = impactMinHeight(tier);
                boolean diveReady = m.lastTickElytra && m.recentFallSpeed >= 1.2f || m.peakY - p.getY() >= threshold;
                if (diveReady && !p.isShiftKeyDown()) {
                    m.fallWhistled = true;
                    float pitch = tier == Tier.T4 ? 0.82f : tier == Tier.T3 ? 0.94f : 1.05f;
                    level.playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.METEOR_FALL.get(), SoundSource.PLAYERS, 0.85f, pitch);
                }
            }
        }

        double dx = p.getX() - m.prevX, dz = p.getZ() - m.prevZ;
        m.prevX = p.getX();
        m.prevZ = p.getZ();

        if (tier != Tier.T0 && !p.isShiftKeyDown() && p.onGround() && (p.isSprinting() || m.sprintDistance > 0)) {
            tryCharge(p, tier, dx, dz, m, now);
        } else {
            m.sprintDistance = 0;
        }
        if (!p.isSprinting()) m.wallHit = false;
        tryTrample(p, tier, dx * dx + dz * dz, m, now);
    }

    private static void tryCharge(ServerPlayer p, Tier tier, double dx, double dz, Motion m, long now) {
        Vec3 fwd = Vec3.directionFromRotation(0, p.getYRot());
        double forward = dx * fwd.x + dz * fwd.z;
        if (forward < 0 || dx * dx + dz * dz > 4) {
            m.sprintDistance = 0;
            return;
        }
        // STOP_SPRINTING may precede the clipped move. Consume banked distance once
        // on that final sample, but only allow a hit if the leading edge actually touches.
        boolean advancing = p.isSprinting() && forward >= 0.04;
        double distance = m.sprintDistance + forward;
        m.sprintDistance = advancing ? distance : 0;
        ServerLevel level = p.serverLevel();
        int broken = 0;
        if (!m.wallHit && distance >= 2 && SinCrownConfig.GLUTTONY_MASS_DESTRUCTION.get()) {
            broken = breakContactWall(p, level, tier, fwd);
            if (broken > 0) m.wallHit = true;
        }
        if (broken == 0 && (!advancing || now % 2 != 0)) return;

        float scale = p.getScale();
        double length = 0.9 + 0.7 * scale;
        double halfW = 0.45 + 0.25 * scale;
        Vec3 perp = new Vec3(-fwd.z, 0, fwd.x);
        AABB box = p.getBoundingBox();
        AABB query = new AABB(box.minX - length - halfW, box.minY, box.minZ - length - halfW,
                box.maxX + length + halfW, box.maxY, box.maxZ + length + halfW);

        float damage = switch (tier) {
            case T1 -> 5f + 0.10f * GluttonyState.mass(p);
            case T2 -> 8f + 0.12f * GluttonyState.mass(p);
            case T3 -> 12f + 0.15f * GluttonyState.mass(p);
            case T4 -> 22f + 0.18f * GluttonyState.mass(p);
            default -> 0f;
        } * CONTACT_DAMAGE_SCALE * SinCrownConfig.GLUTTONY_IMPACT.get().floatValue();
        float knockback = switch (tier) {
            case T1 -> 1.2f;
            case T2 -> 1.5f;
            case T3 -> 2.0f;
            case T4 -> 2.8f;
            default -> 0f;
        };
        m.chargeHits.entrySet().removeIf(e -> e.getValue() <= now);
        int hits = 0;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, query.expandTowards(0, 0.5, 0),
                e -> SinTargets.canTarget(p, e))) {
            Vec3 rel = e.position().subtract(p.position());
            double along = rel.x * fwd.x + rel.z * fwd.z;
            double side = Math.abs(rel.x * perp.x + rel.z * perp.z);
            if (along < -0.2 || along > length + 0.8 || side > halfW + 0.5) continue;
            Long until = m.chargeHits.get(e.getUUID());
            if (until != null && until > now) continue;
            if (!GluttonyDamage.strike(p, e, damage, false, false)) continue;
            m.chargeHits.put(e.getUUID(), now + 15);
            knockAway(p, e, knockback);
            hits++;
        }
        if (broken > 0 || hits > 0) {
            level.sendParticles(ParticleTypes.EXPLOSION, p.getX() + fwd.x * 1.2, p.getY() + 0.6,
                    p.getZ() + fwd.z * 1.2, Math.min(4, 1 + broken / 4), 0.35, 0.3, 0.35, 0.02);
            float pitch = switch (tier) {
                case T1 -> 1.14f;
                case T2 -> 1.02f;
                case T3 -> 0.92f;
                default -> 0.80f;
            };
            level.playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.MASS_CHARGE.get(), SoundSource.PLAYERS, 0.85f, pitch);
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR,
                    SoundSource.PLAYERS, 0.22f, 0.8f);
        }
    }

    private static int breakContactWall(ServerPlayer p, ServerLevel level, Tier tier, Vec3 fwd) {
        // Only the leading edge of the body can hit a wall. Exclude the supporting surface.
        AABB body = p.getBoundingBox().deflate(0.001);
        AABB contact = body.move(fwd.scale(0.08));
        int broken = 0;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(contact.minX, contact.minY, contact.minZ),
                BlockPos.containing(contact.maxX, contact.maxY, contact.maxZ))) {
            // Do not carve the supporting layer, even for stairs, slabs or protruding shapes.
            if (pos.getY() < p.getY() - 0.001 || !level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            for (AABB part : state.getCollisionShape(level, pos).toAabbs()) {
                AABB shape = part.move(pos);
                if (shape.intersects(contact) && !shape.intersects(body)) {
                    if (destroyCrushed(p, level, pos.immutable(), chargeHardness(tier),
                            SinCrownConfig.GLUTTONY_MASS_BLOCK_DROPS.get())) broken++;
                    break;
                }
            }
        }
        return broken;
    }

    private static void tryTrample(ServerPlayer p, Tier tier, double moveSq, Motion m, long now) {
        if (tier == Tier.T0 || tier == Tier.T1 || now < m.nextTrample) return;
        if (!p.onGround() || p.isShiftKeyDown() || moveSq < 0.0008) return;
        m.nextTrample = now + 5;
        ServerLevel level = p.serverLevel();
        double dmgRadius = switch (tier) {
            case T2 -> 1.8;
            case T3 -> 2.4;
            case T4 -> 3.2;
            default -> 0;
        };
        float damage = switch (tier) {
            case T2 -> 2f + 0.03f * GluttonyState.mass(p);
            case T3 -> 3f + 0.04f * GluttonyState.mass(p);
            case T4 -> 6f + 0.05f * GluttonyState.mass(p);
            default -> 0f;
        } * CONTACT_DAMAGE_SCALE * SinCrownConfig.GLUTTONY_IMPACT.get().floatValue();
        if (damageArea(p, p.position(), dmgRadius, damage, 0.35f, m.trampleHits, 25, false) == 0) return;

        level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.1, p.getZ(), 1 + (tier == Tier.T4 ? 1 : 0), 0.2, 0.05, 0.2, 0);
        level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.15, p.getZ(), 4, 0.35, 0.08, 0.35, 0.01);
        if (now - m.lastTrampleSound >= 10) {
            m.lastTrampleSound = now;
            float pitch = tier == Tier.T4 ? 0.88f : tier == Tier.T3 ? 1.0f : 1.12f;
            level.playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.MASS_TRAMPLE.get(), SoundSource.PLAYERS, 0.72f, pitch);
        }
    }

    private static void resolveLanding(ServerPlayer p, Tier tier, Motion m, long now) {
        if (tier == Tier.T0 || tier == Tier.T1) return;
        double drop = m.peakY - p.getY();
        float effH = effectiveImpactHeight(drop, m.lastFallEventDist, m.recentFallSpeed, m.lastTickElytra);
        boolean fullFall = effH >= impactMinHeight(tier);
        boolean standingJump = (tier == Tier.T3 || tier == Tier.T4) && m.jumped && !m.sawElytra
                && m.peakY - m.takeoffY >= 1 && drop >= 1;
        if (!fullFall && !standingJump) return;
        // Sneak landing is braced: never breaks blocks or deals AoE damage.
        if (p.isShiftKeyDown()) return;
        long cooldown = tier == Tier.T4 ? 20 : 30;
        if (now - m.lastImpact < cooldown) return;
        m.lastImpact = now;
        // A boosted standing jump can exceed the normal fall threshold. Count only
        // the actual descent from the take-off surface when deciding to dig.
        boolean crater = GluttonyState.mass(p) >= CRATER_MASS && fullFall
                && (!m.jumped || m.sawElytra || m.takeoffY - p.getY() >= impactMinHeight(tier));
        performImpact(p, tier, impactStrength(effH), crater, fullFall && tier == Tier.T4);
    }

    private static void performImpact(ServerPlayer p, Tier tier, float strength, boolean crater, boolean meteor) {
        ServerLevel level = p.serverLevel();
        double radius = impactRadius(tier, strength);
        float mass = GluttonyState.mass(p);
        float damage = impactDamage(tier, strength, mass);
        BlockPos center = p.blockPosition();
        float hardness = impactHardness(tier);
        double craterRadius = radius * (tier == Tier.T4 ? 0.55 : tier == Tier.T3 ? 0.5 : 0.45);
        int yMin = tier == Tier.T4 ? -2 : -1;
        int maxBlocks = tier == Tier.T4 ? 160 : tier == Tier.T3 ? 96 : 48;

        Motion m = ofMotion(p);
        float knockback = tier == Tier.T4 ? 2.5f : tier == Tier.T3 ? 2.0f : 1.5f;
        damageArea(p, p.position(), radius, damage, knockback, m.trampleHits, 20, meteor);
        if (crater) breakRegion(p, level, center, craterRadius, yMin, 1, hardness, maxBlocks,
                SinCrownConfig.GLUTTONY_MASS_BLOCK_DROPS.get());

        if (meteor) {
            GluttonyState.shield(p, 12);
            level.playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.METEOR_IMPACT.get(), SoundSource.PLAYERS, 1.0f, 1.0f);
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.5f, 0.6f);
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.6f, 0.7f);
            level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.5, p.getZ(), 22, radius * 0.35, 0.4, radius * 0.35, 0.05);
            level.sendParticles(ParticleTypes.FLAME, p.getX(), p.getY() + 0.2, p.getZ(), 60, radius * 0.4, 0.25, radius * 0.4, 0.08);
            level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 0.5, p.getZ(), 80, radius * 0.45, 1.2, radius * 0.45, 0.08);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 0.4, p.getZ(), 40, radius * 0.3, 0.35, radius * 0.3, 0.04);
            for (int i = 0; i < 24; i++) {
                double angle = Math.PI * 2 * i / 24;
                double px = p.getX() + Math.cos(angle) * radius * 0.8;
                double pz = p.getZ() + Math.sin(angle) * radius * 0.8;
                level.sendParticles(ParticleTypes.END_ROD, px, p.getY() + 0.3, pz, 2, 0.1, 0.2, 0.1, 0.01);
            }
        } else {
            level.playSound(null, p.getX(), p.getY(), p.getZ(), ModSounds.MASS_IMPACT.get(), SoundSource.PLAYERS,
                    tier == Tier.T3 ? 0.95f : 0.85f, tier == Tier.T3 ? 0.98f : 1.10f);
            level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS,
                    tier == Tier.T3 ? 0.45f : 0.3f, 0.8f);
            level.sendParticles(ParticleTypes.EXPLOSION, p.getX(), p.getY() + 0.3, p.getZ(), tier == Tier.T3 ? 10 : 6,
                    radius * 0.3, 0.3, radius * 0.3, 0.03);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, p.getX(), p.getY() + 0.3, p.getZ(), 18,
                    radius * 0.35, 0.25, radius * 0.35, 0.03);
            level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.2, p.getZ(), 20,
                    radius * 0.4, 0.2, radius * 0.4, 0.04);
        }
    }

    // ---- Fall immunity ----

    private static void onFall(LivingFallEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        if (!GluttonyState.awake(p) && !GluttonyState.giant(p)) return;
        Motion m = ofMotion(p);
        m.lastFallEventDist = event.getDistance();
        // Braced (sneak) landings never trigger impact blocks/damage and never take fall damage.
        if (p.isShiftKeyDown()) {
            event.setCanceled(true);
            return;
        }
        Tier tier = tierOf(p);
        double drop = Math.max(p.fallDistance, Math.max(event.getDistance(), m.peakY - p.getY()));
        if (drop >= impactMinHeight(tier)) event.setCanceled(true);
    }
}
