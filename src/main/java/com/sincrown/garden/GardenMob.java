package com.sincrown.garden;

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

public abstract class GardenMob extends PathfinderMob implements Enemy, GeoEntity {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final DeferredHolder<EntityType<?>, EntityType<PorcelainDancer>> DANCER = TYPES.register("porcelain_dancer", () ->
            EntityType.Builder.of(PorcelainDancer::new, MobCategory.MONSTER).sized(.7f, 1.9f)
                    .clientTrackingRange(8).updateInterval(1).build("sincrown:porcelain_dancer"));
    public static final DeferredHolder<EntityType<?>, EntityType<ThornSiren>> SIREN = TYPES.register("thorn_siren", () ->
            EntityType.Builder.of(ThornSiren::new, MobCategory.MONSTER).sized(.85f, 2.05f)
                    .clientTrackingRange(8).build("sincrown:thorn_siren"));
    public static final DeferredHolder<EntityType<?>, EntityType<PerfumeBolt>> PERFUME = TYPES.register("perfume_bolt", () ->
            EntityType.Builder.of(PerfumeBolt::new, MobCategory.MISC).sized(.34f, .34f).noSave().noSummon()
                    .clientTrackingRange(6).updateInterval(1).build("sincrown:perfume_bolt"));
    public static final DeferredHolder<EntityType<?>, EntityType<Asmodeus>> BOSS = TYPES.register("asmodeus", () ->
            EntityType.Builder.of(Asmodeus::new, MobCategory.MONSTER).fireImmune().sized(2.6f, 4.4f)
                    .clientTrackingRange(8).updateInterval(1).build("sincrown:asmodeus"));
    public static final DeferredHolder<EntityType<?>, EntityType<GardenLink>> DECOY = TYPES.register("puppet_decoy", () ->
            EntityType.Builder.of(GardenLink::new, MobCategory.MONSTER).sized(1.1f, 2.2f).noSummon()
                    .clientTrackingRange(8).build("sincrown:puppet_decoy"));
    public static final DeferredHolder<EntityType<?>, EntityType<GardenLink>> CENSER = TYPES.register("scent_censer", () ->
            EntityType.Builder.of(GardenLink::new, MobCategory.MONSTER).sized(1.1f, 2.8f).noSummon()
                    .clientTrackingRange(8).build("sincrown:scent_censer"));

    public static void register(IEventBus bus) {
        Asmodeus.listen();
        TYPES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(DANCER.get(), attributes(88, 6, 3, .28));
            e.put(SIREN.get(), attributes(68, 7, 2, .24));
            e.put(BOSS.get(), Asmodeus.attributes());
            e.put(DECOY.get(), GardenLink.attributes());
            e.put(CENSER.get(), GardenLink.attributes());
        });
        bus.addListener((RegisterSpawnPlacementsEvent e) -> {
            e.register(DANCER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    GardenMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
            e.register(SIREN.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    GardenMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
        // After armour, before absorption. The blow breaking the thread is not itself amplified.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
            if (e.getEntity() instanceof PorcelainDancer dancer && dancer.level() instanceof ServerLevel
                    && dancer.action() == Action.STUN) e.setNewDamage(e.getNewDamage() * 1.5f);
        });
    }

    private static boolean canSpawn(EntityType<? extends GardenMob> type, ServerLevelAccessor level,
                                    MobSpawnType reason, BlockPos pos, RandomSource random) {
        return level.getLevel().dimension() == GardenRealm.LEVEL && level.getDifficulty() != Difficulty.PEACEFUL
                && level.getBrightness(LightLayer.BLOCK, pos) <= 7 && Mob.checkMobSpawnRules(type, level, reason, pos, random);
    }

    private static AttributeSupplier attributes(double health, double attack, double armor, double speed) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, health).add(Attributes.ATTACK_DAMAGE, attack)
                .add(Attributes.ARMOR, armor).add(Attributes.MOVEMENT_SPEED, speed).add(Attributes.FOLLOW_RANGE, 32).build();
    }

    static final DustParticleOptions ROSE = new DustParticleOptions(Vec3.fromRGB24(0xEF528A).toVector3f(), 1.4f);
    static final DustParticleOptions SILK = new DustParticleOptions(Vec3.fromRGB24(0xFFCCD9).toVector3f(), 1.05f);
    enum Action { IDLE, CHARGE, DASH, STUN, CAST, INTERRUPT }
    private static final Action[] ACTIONS = Action.values();
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(GardenMob.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(GardenMob.class, EntityDataSerializers.LONG);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int tier;
    int remaining, cooldown;

    GardenMob(EntityType<? extends GardenMob> type, Level level) {
        super(type, level);
        xpReward = 8;
    }

    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this, GardenMob.class));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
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
        if (sound != null) ModSounds.garden(this, sound);
    }
    float damage() {
        return (float)getAttributeValue(Attributes.ATTACK_DAMAGE) * (EnvyCombat.suppressed(this) ? .65f : 1);
    }
    void scale(int next) {
        if (tier == next) return;
        tier = next;
        var base = DefaultAttributes.getSupplier(this instanceof PorcelainDancer ? DANCER.get() : SIREN.get());
        float fraction = getHealth() / getMaxHealth();
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(base.getBaseValue(Attributes.MAX_HEALTH) * (1 + .22 * (tier - 1)));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(base.getBaseValue(Attributes.ATTACK_DAMAGE) * (1 + .16 * (tier - 1)));
        setHealth(fraction * getMaxHealth());
    }

    /** Called only after the server has validated and committed both landings. */
    public abstract void onSilkSwap();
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
        for (var move : this instanceof PorcelainDancer ? new Action[]{Action.CHARGE, Action.DASH, Action.STUN}
                : new Action[]{Action.CAST, Action.INTERRUPT})
            moves.put(move, RawAnimation.begin().thenPlayAndHold(prefix + move.name().toLowerCase(Locale.ROOT)));
        controllers.add(new AnimationController<>(this, "body", 1, state -> state.setAndContinue(
                moves.getOrDefault(action(), state.isMoving() ? walk : idle))));
    }
}
