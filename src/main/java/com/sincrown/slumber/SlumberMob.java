package com.sincrown.slumber;

import com.sincrown.SinCrown;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.ModSounds;
import java.util.EnumMap;
import java.util.Locale;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public abstract class SlumberMob extends PathfinderMob implements Enemy, GeoEntity {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final Supplier<EntityType<ClockworkDreamkeeper>> KEEPER = TYPES.register("clockwork_dreamkeeper", () ->
            EntityType.Builder.of(ClockworkDreamkeeper::new, MobCategory.MONSTER).sized(1.38f, 2.45f)
                    .clientTrackingRange(8).build("sincrown:clockwork_dreamkeeper"));
    public static final Supplier<EntityType<VeilDreamweaver>> WEAVER = TYPES.register("veil_dreamweaver", () ->
            EntityType.Builder.of(VeilDreamweaver::new, MobCategory.MONSTER).sized(1.15f, 2.0f)
                    .clientTrackingRange(8).build("sincrown:veil_dreamweaver"));
    public static final Supplier<EntityType<DreamBubble>> BUBBLE = TYPES.register("dream_bubble", () ->
            EntityType.Builder.of(DreamBubble::new, MobCategory.MISC).sized(.48f, .48f).noSave().noSummon()
                    .clientTrackingRange(8).updateInterval(1).build("sincrown:dream_bubble"));

    public static final Supplier<EntityType<Belphegor>> BOSS = TYPES.register("slumber_lord_belphegor", () ->
            EntityType.Builder.of(Belphegor::new, MobCategory.MONSTER).fireImmune().sized(4.8f, 3.6f)
                    .clientTrackingRange(8).build("sincrown:slumber_lord_belphegor"));
    public static final Supplier<EntityType<DreamLink>> CORE = TYPES.register("waking_core", () ->
            EntityType.Builder.of(DreamLink::new, MobCategory.MONSTER).sized(1.25f, 1.6f).noSummon()
                    .clientTrackingRange(8).build("sincrown:waking_core"));
    public static final Supplier<EntityType<DreamLink>> PROXY = TYPES.register("proxy_anchor", () ->
            EntityType.Builder.of(DreamLink::new, MobCategory.MONSTER).sized(1.25f, 1.6f).noSummon()
                    .clientTrackingRange(8).build("sincrown:proxy_anchor"));

    public static void register(IEventBus bus) {
        Belphegor.listen();
        TYPES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(KEEPER.get(), attributes(true));
            e.put(WEAVER.get(), attributes(false));
            e.put(BOSS.get(), Belphegor.attributes());
            e.put(CORE.get(), DreamLink.attributes());
            e.put(PROXY.get(), DreamLink.attributes());
        });
        bus.addListener((RegisterSpawnPlacementsEvent e) -> {
            e.register(KEEPER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    SlumberMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
            e.register(WEAVER.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    SlumberMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
    }

    private static boolean canSpawn(EntityType<? extends SlumberMob> type, ServerLevelAccessor level,
                                    MobSpawnType reason, BlockPos pos, RandomSource random) {
        return level.getLevel().dimension() == SlumberRealm.LEVEL && level.getDifficulty() != Difficulty.PEACEFUL
                && level.getBrightness(LightLayer.BLOCK, pos) <= 7 && Mob.checkMobSpawnRules(type, level, reason, pos, random);
    }

    private static AttributeSupplier attributes(boolean heavy) {
        return createMobAttributes().add(Attributes.MAX_HEALTH, heavy ? 128 : 70)
                .add(Attributes.ATTACK_DAMAGE, heavy ? 15 : 5).add(Attributes.ARMOR, heavy ? 7 : 2)
                .add(Attributes.KNOCKBACK_RESISTANCE, heavy ? .85 : .1).add(Attributes.MOVEMENT_SPEED, .19)
                .add(Attributes.FOLLOW_RANGE, 32).build();
    }

    enum Action { IDLE, WINDUP, SLAM, STAGGER, CAST }
    private static final Action[] ACTIONS = Action.values();
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(SlumberMob.class, EntityDataSerializers.INT);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int tier;

    SlumberMob(EntityType<? extends SlumberMob> type, Level level) {
        super(type, level);
        xpReward = type == KEEPER.get() ? 12 : 7;
    }

    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(ACTION, Action.IDLE.ordinal());
    }
    Action action() { return ACTIONS[entityData.get(ACTION)]; }
    void action(Action next, String sound) {
        entityData.set(ACTION, next.ordinal());
        if (sound != null) ModSounds.slumber(this, sound);
    }
    float damage() {
        return (float)getAttributeValue(Attributes.ATTACK_DAMAGE) * (EnvyCombat.suppressed(this) ? .65f : 1);
    }
    void scale(int next) {
        if (tier == next) return;
        tier = next;
        var base = DefaultAttributes.getSupplier(this instanceof ClockworkDreamkeeper ? KEEPER.get() : WEAVER.get());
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
        var death = RawAnimation.begin().thenPlayAndHold(prefix + "death");
        var moves = new EnumMap<Action, RawAnimation>(Action.class);
        for (var move : this instanceof ClockworkDreamkeeper ? new Action[]{Action.WINDUP, Action.SLAM, Action.STAGGER}
                : new Action[]{Action.CAST})
            moves.put(move, RawAnimation.begin().thenPlayAndHold(prefix + move.name().toLowerCase(Locale.ROOT)));
        controllers.add(new AnimationController<>(this, "body", 1, state -> state.setAndContinue(
                isDeadOrDying() ? death : moves.getOrDefault(action(), state.isMoving() ? walk : idle))));
    }
}
