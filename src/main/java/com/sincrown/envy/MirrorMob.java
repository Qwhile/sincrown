package com.sincrown.envy;

import net.minecraft.core.registries.BuiltInRegistries;
import com.sincrown.SinCrown;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.registries.DeferredRegister;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

public abstract class MirrorMob extends PathfinderMob implements GeoEntity {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final Supplier<EntityType<ShadowMirror>> MIRROR = TYPES.register("shadow_mirror", () ->
            EntityType.Builder.of(ShadowMirror::new, MobCategory.MISC).sized(.6f, 1.8f)
                    .noSave().noSummon().clientTrackingRange(8).build("sincrown:shadow_mirror"));
    public static final Supplier<EntityType<RiftEnemy>> WISP = TYPES.register("rift_stalker", () ->
            EntityType.Builder.of(RiftEnemy::new, MobCategory.MONSTER).sized(.85f, 1.45f)
                    .clientTrackingRange(8).build("sincrown:rift_stalker"));
    public static final Supplier<EntityType<RiftEnemy>> BOSS = TYPES.register("envy_sovereign", () ->
            EntityType.Builder.of(RiftEnemy::new, MobCategory.MONSTER).sized(1.35f, 2.8f)
                    .clientTrackingRange(10).build("sincrown:envy_sovereign"));
    public static final Supplier<EntityType<FacelessMimic>> FACELESS = TYPES.register("faceless_mimic", () ->
            EntityType.Builder.of(FacelessMimic::new, MobCategory.MONSTER).sized(1.45f, 3.4f)
                    .clientTrackingRange(10).updateInterval(2).build("sincrown:faceless_mimic"));
    public static final Supplier<EntityType<EnvyMirror>> GLASS = TYPES.register("envy_mirror", () ->
            EntityType.Builder.of(EnvyMirror::new, MobCategory.MONSTER).sized(1.18f, 2.6f)
                    .noSummon().clientTrackingRange(8).build("sincrown:envy_mirror"));
    public static final Supplier<EntityType<HostileEcho>> ECHO = TYPES.register("hostile_echo", () ->
            EntityType.Builder.of(HostileEcho::new, MobCategory.MONSTER).sized(.6f, 1.8f)
                    .noSave().noSummon().clientTrackingRange(8).build("sincrown:hostile_echo"));
    public static final Supplier<EntityType<HollowStalker>> STALKER = TYPES.register("hollow_stalker", () ->
            EntityType.Builder.of(HollowStalker::new, MobCategory.MONSTER).sized(.68f,1.96f)
                    .clientTrackingRange(8).build("sincrown:hollow_stalker"));
    public static final Supplier<EntityType<MirrorSentinel>> SENTINEL = TYPES.register("mirror_sentinel", () ->
            EntityType.Builder.of(MirrorSentinel::new, MobCategory.MONSTER).sized(.96f,2.12f)
                    .clientTrackingRange(8).build("sincrown:mirror_sentinel"));

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        HollowStalker.listen();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(MirrorSentinel::parry);
        bus.addListener((RegisterSpawnPlacementsEvent event) -> {
            event.register(STALKER.get(),SpawnPlacementTypes.ON_GROUND,Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    RiftNative::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
            event.register(SENTINEL.get(),SpawnPlacementTypes.ON_GROUND,Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    RiftNative::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
        bus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(STALKER.get(), RiftNative.attributes(false));
            event.put(SENTINEL.get(), RiftNative.attributes(true));
            event.put(FACELESS.get(), createMobAttributes().add(Attributes.MAX_HEALTH, 680)
                    .add(Attributes.ARMOR, 14).add(Attributes.ARMOR_TOUGHNESS, 10).add(Attributes.MAX_ABSORPTION, 240)
                    .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ATTACK_DAMAGE, 13)
                    .add(Attributes.MOVEMENT_SPEED, .31).add(Attributes.FOLLOW_RANGE, 48).build());
            event.put(GLASS.get(), createMobAttributes().add(Attributes.MAX_HEALTH, 32)
                    .add(Attributes.KNOCKBACK_RESISTANCE, 1).build());
            event.put(ECHO.get(), createMobAttributes().add(Attributes.MAX_HEALTH, 18)
                    .add(Attributes.ATTACK_DAMAGE, 5).add(Attributes.MOVEMENT_SPEED, .32)
                    .add(Attributes.FOLLOW_RANGE, 42).build());
            event.put(MIRROR.get(), createMobAttributes().add(Attributes.MAX_HEALTH, 32)
                    .add(Attributes.MOVEMENT_SPEED, .35).build());
            event.put(WISP.get(), createMobAttributes().add(Attributes.MAX_HEALTH, 64).add(Attributes.ARMOR, 4)
                    .add(Attributes.ATTACK_DAMAGE, 6.4).add(Attributes.MOVEMENT_SPEED, .29).build());
            event.put(BOSS.get(), createMobAttributes().add(Attributes.MAX_HEALTH, 380).add(Attributes.ARMOR, 10)
                    .add(Attributes.ARMOR_TOUGHNESS, 4)
                    .add(Attributes.KNOCKBACK_RESISTANCE, .65).add(Attributes.ATTACK_DAMAGE, 12.8)
                    .add(Attributes.MOVEMENT_SPEED, .26).add(Attributes.FOLLOW_RANGE, 40).build());
        });
    }

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    protected MirrorMob(EntityType<? extends PathfinderMob> type, Level level) { super(type, level); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation." + rigName() + ".";
        var idle = RawAnimation.begin().thenLoop(prefix + "idle");
        var slash = RawAnimation.begin().thenPlay(prefix + "slash");
        controllers.add(new AnimationController<>(this, "body", 2, state -> state.setAndContinue(idle))
                .triggerableAnim("slash", slash));
    }
    public String rigName() {
        return BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath();
    }
}
