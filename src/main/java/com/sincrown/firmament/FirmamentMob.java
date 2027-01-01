package com.sincrown.firmament;

import com.sincrown.SinCrown;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.ModSounds;
import java.util.EnumMap;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public abstract class FirmamentMob extends PathfinderMob implements Enemy, GeoEntity {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final DeferredHolder<EntityType<?>, EntityType<FacelessPraetorian>> GUARD = TYPES.register("faceless_praetorian", () ->
            EntityType.Builder.of(FacelessPraetorian::new, MobCategory.MONSTER).sized(1f, 2.8f)
                    .clientTrackingRange(8).updateInterval(1).build("sincrown:faceless_praetorian"));
    public static final DeferredHolder<EntityType<?>, EntityType<CrownCantor>> CANTOR = TYPES.register("crown_cantor", () ->
            EntityType.Builder.of(CrownCantor::new, MobCategory.MONSTER).sized(.85f, 2.05f)
                    .clientTrackingRange(8).build("sincrown:crown_cantor"));
    public static final DeferredHolder<EntityType<?>, EntityType<Lucifer>> BOSS = TYPES.register("lucifer", () ->
            EntityType.Builder.of(Lucifer::new, MobCategory.MONSTER).fireImmune().sized(2.6f, 4.4f)
                    .clientTrackingRange(8).updateInterval(1).build("sincrown:lucifer"));
    public static final DeferredHolder<EntityType<?>, EntityType<LuciferLink>> MIRROR = TYPES.register("pride_mirror_crown", () ->
            EntityType.Builder.of(LuciferLink::new, MobCategory.MONSTER).sized(1.1f, 2.2f).noSummon()
                    .clientTrackingRange(8).build("sincrown:pride_mirror_crown"));
    public static final DeferredHolder<EntityType<?>, EntityType<LuciferLink>> CORE = TYPES.register("sin_pillar_core", () ->
            EntityType.Builder.of(LuciferLink::new, MobCategory.MONSTER).sized(1.1f, 2.8f).noSummon()
                    .clientTrackingRange(8).build("sincrown:sin_pillar_core"));

    public static void register(IEventBus bus) {
        Lucifer.listen();
        TYPES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(BOSS.get(), Lucifer.attributes());
            e.put(MIRROR.get(), LuciferLink.attributes());
            e.put(CORE.get(), LuciferLink.attributes());
            e.put(GUARD.get(), attributes(104, 18, 5, .28));
            e.put(CANTOR.get(), attributes(60, 8, 2, .24));
        });
        bus.addListener((RegisterSpawnPlacementsEvent e) -> {
            e.register(GUARD.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    FirmamentMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
            e.register(CANTOR.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    FirmamentMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
        // After armour, before absorption. The blow interrupting a charge is not itself amplified.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
            if (e.getEntity() instanceof FacelessPraetorian guard && guard.level() instanceof ServerLevel
                    && guard.action() == Action.STUN) e.setNewDamage(e.getNewDamage() * 1.5f);
        });
    }

    private static boolean canSpawn(EntityType<? extends FirmamentMob> type, ServerLevelAccessor level,
                                    MobSpawnType reason, BlockPos pos, RandomSource random) {
        return level.getLevel().dimension() == FirmamentRealm.LEVEL && level.getDifficulty() != Difficulty.PEACEFUL
                && level.getBrightness(LightLayer.BLOCK, pos) <= 7 && Mob.checkMobSpawnRules(type, level, reason, pos, random);
    }

    private static AttributeSupplier attributes(double health, double attack, double armor, double speed) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, health).add(Attributes.ATTACK_DAMAGE, attack)
                .add(Attributes.ARMOR, armor).add(Attributes.MOVEMENT_SPEED, speed).add(Attributes.FOLLOW_RANGE, 32).build();
    }

    static final DustParticleOptions VIOLET = new DustParticleOptions(Vec3.fromRGB24(0xA071E4).toVector3f(), 1.4f);
    static final DustParticleOptions PALE = new DustParticleOptions(Vec3.fromRGB24(0xF2D6FF).toVector3f(), 1.05f);
    enum Action { IDLE, CHARGE, CLEAVE, STUN, CAST, FIRE }
    private static final Action[] ACTIONS = Action.values();
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(FirmamentMob.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(FirmamentMob.class, EntityDataSerializers.LONG);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int tier;
    int remaining, cooldown;

    FirmamentMob(EntityType<? extends FirmamentMob> type, Level level) {
        super(type, level);
        xpReward = 8;
    }

    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, FirmamentMob.class));
        if (this instanceof CrownCantor) targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(ACTION, Action.IDLE.ordinal());
        data.define(END, 0L);
    }
    Action action() { return ACTIONS[entityData.get(ACTION)]; }
    public long actionEnd() { return entityData.get(END); }
    void action(Action next, int ticks, String sound) {
        remaining = ticks;
        entityData.set(ACTION, next.ordinal());
        entityData.set(END, level().getGameTime() + ticks);
        getNavigation().stop();
        if (sound != null) ModSounds.firmament(this, sound);
    }
    float damage() {
        return (float)getAttributeValue(Attributes.ATTACK_DAMAGE) * (EnvyCombat.suppressed(this) ? .65f : 1);
    }
    void scale(int next) {
        if (tier == next) return;
        tier = next;
        var base = DefaultAttributes.getSupplier(this instanceof FacelessPraetorian ? GUARD.get() : CANTOR.get());
        float fraction = getHealth() / getMaxHealth();
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(base.getBaseValue(Attributes.MAX_HEALTH) * (1 + .22 * (tier - 1)));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(base.getBaseValue(Attributes.ATTACK_DAMAGE) * (1 + .16 * (tier - 1)));
        setHealth(fraction * getMaxHealth());
    }


    abstract void fight(ServerLevel level, LivingEntity target);

    @Override public void tick() {
        if (level() instanceof ServerLevel level && (tier == 0 || tickCount % 40 == 0))
            scale(SinWorldData.get(level.getServer()).targetTier(getTarget()));
        super.tick();
        if (!(level() instanceof ServerLevel level) || !isAlive() || isNoAi()) return;
        var target = getTarget();
        if (target != null && (!target.isAlive() || target.level() != level || !canAttack(target) || distanceToSqr(target) > 1024)) {
            setTarget(null);
            target = null;
        }
        fight(level, target);
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation." + BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath() + ".";
        var idle = RawAnimation.begin().thenLoop(prefix + "idle");
        var walk = RawAnimation.begin().thenLoop(prefix + "walk");
        var moves = new EnumMap<Action, RawAnimation>(Action.class);
        for (var move : this instanceof FacelessPraetorian ? new Action[]{Action.CHARGE, Action.CLEAVE, Action.STUN}
                : new Action[]{Action.CAST, Action.FIRE})
            moves.put(move, RawAnimation.begin().thenPlayAndHold(prefix + move.name().toLowerCase(Locale.ROOT)));
        controllers.add(new AnimationController<>(this, "body", 1, state -> state.setAndContinue(
                moves.getOrDefault(action(), state.isMoving() ? walk : idle))));
    }
}
