package com.sincrown.fissure;

import com.sincrown.SinCrown;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.wrath.WrathEcho;
import com.sincrown.wrath.WrathState;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.RegisterSpawnPlacementsEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.registries.DeferredRegister;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;

import net.minecraft.core.registries.BuiltInRegistries;
import com.sincrown.data.SinWorldData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import software.bernie.geckolib.animation.*;

public abstract class FissureMob extends PathfinderMob implements Enemy, GeoEntity, WrathEcho {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final Supplier<EntityType<BlisterLeech>> LEECH = TYPES.register("blister_leech", () ->
            EntityType.Builder.of(BlisterLeech::new, MobCategory.MONSTER).sized(1.38f, 1.06f).fireImmune()
                    .clientTrackingRange(8).build("sincrown:blister_leech"));
    public static final Supplier<EntityType<MawStalker>> MAW = TYPES.register("maw_stalker", () ->
            EntityType.Builder.of(MawStalker::new, MobCategory.MONSTER).sized(1.42f, 1.22f).fireImmune()
                    .clientTrackingRange(8).build("sincrown:maw_stalker"));
    public static final Supplier<EntityType<BloodFurnaceBehemoth>> BEHEMOTH = TYPES.register("blood_furnace_behemoth", () ->
            EntityType.Builder.of(BloodFurnaceBehemoth::new, MobCategory.MONSTER).sized(3.2f, 4f).fireImmune()
                    .clientTrackingRange(10).updateInterval(1).build("sincrown:blood_furnace_behemoth"));
    public static final Supplier<EntityType<BloodLink>> VESICLE = TYPES.register("boiling_vesicle", () ->
            EntityType.Builder.of(BloodLink::new, MobCategory.MONSTER).sized(1.22f, 1.45f).fireImmune()
                    .clientTrackingRange(10).updateInterval(1).build("sincrown:boiling_vesicle"));
    public static final Supplier<EntityType<BloodLink>> PYLON = TYPES.register("flesh_pylon", () ->
            EntityType.Builder.of(BloodLink::new, MobCategory.MONSTER).sized(1.4f, 3.2f).fireImmune()
                    .clientTrackingRange(10).updateInterval(1).build("sincrown:flesh_pylon"));
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        BloodFurnaceBehemoth.listen();
        MawStalker.listen();
        BoilingBlood.listen();
        bus.addListener((RegisterSpawnPlacementsEvent e) -> {
            e.register(LEECH.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    FissureMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
            e.register(MAW.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    FissureMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
        bus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(LEECH.get(), attributes(false));
            e.put(BEHEMOTH.get(), BloodFurnaceBehemoth.attributes());
            e.put(VESICLE.get(), BloodLink.attributes());
            e.put(PYLON.get(), BloodLink.attributes());
            e.put(MAW.get(), attributes(true));
        });
    }

    public WrathState.Power effectivePower() {
        var power = innatePower();
        return EnvyCombat.suppressed(this) ? new WrathState.Power(power.attack()/2, power.guard()/2) : power;
    }

    float damage() { return (float)getAttributeValue(Attributes.ATTACK_DAMAGE) * (1 + effectivePower().attack()); }
    abstract void fight(ServerLevel level, LivingEntity target);

    private int tier;

    FissureMob(EntityType<? extends FissureMob> type, Level level) {
        super(type, level);
        xpReward = type == MAW.get() ? 12 : 6;
    }

    static AttributeSupplier attributes(boolean heavy) {
        return createMobAttributes().add(Attributes.MAX_HEALTH,heavy ? 130 : 72)
                .add(Attributes.ARMOR,heavy ? 6 : 3).add(Attributes.ATTACK_DAMAGE,heavy ? 9.6 : 8)
                .add(Attributes.ARMOR_TOUGHNESS, heavy ? 5 : 0)
                .add(Attributes.MOVEMENT_SPEED,heavy ? .28 : .20).add(Attributes.FOLLOW_RANGE,32).add(Attributes.MAX_ABSORPTION,32)
                .add(Attributes.KNOCKBACK_RESISTANCE,heavy ? .70 : .05).build();
    }

    static boolean canSpawn(EntityType<? extends FissureMob> type, ServerLevelAccessor level,
                            MobSpawnType reason, BlockPos pos, RandomSource random) {
        return level.getLevel().dimension()==CinderFissure.LEVEL && level.getDifficulty()!=Difficulty.PEACEFUL
                && level.getBrightness(LightLayer.BLOCK,pos)<=7 && pos.getY()>32
                && Mob.checkMobSpawnRules(type,level,reason,pos,random);
    }

    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override protected void registerGoals() {
        goalSelector.addGoal(0,new FloatGoal(this));
        goalSelector.addGoal(2,new WaterAvoidingRandomStrollGoal(this,.78));
        goalSelector.addGoal(3,new LookAtPlayerGoal(this,Player.class,10));
        goalSelector.addGoal(4,new RandomLookAroundGoal(this));
        targetSelector.addGoal(1,new HurtByTargetGoal(this));
        targetSelector.addGoal(2,new NearestAttackableTargetGoal<>(this,Player.class,true));
    }

    void scale(ServerLevel level) {
        int next = SinWorldData.get(level.getServer()).targetTier(getTarget());
        if (tier==next) return;
        float fraction = getHealth()/getMaxHealth();
        tier = next;
        boolean heavy = this instanceof MawStalker;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((heavy ? 130 : 72)*(1+.22*(next-1)));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue((heavy ? 9.6 : 8)*(1+.16*(next-1)));
        setHealth(fraction*getMaxHealth());
    }

    @Override public void tick() {
        if (level() instanceof ServerLevel level && (tier==0 || tickCount%40==0)) scale(level);
        super.tick();
        if (level() instanceof ServerLevel level && isAlive() && !isNoAi()) fight(level, getTarget());
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation."+BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath()+".";
        var idle = RawAnimation.begin().thenLoop(prefix+"idle");
        var walk = RawAnimation.begin().thenLoop(prefix+(this instanceof MawStalker ? "prowl" : "crawl"));
        var body = new AnimationController<>(this,"body",2,state -> state.setAndContinue(state.isMoving()?walk:idle));
        for (String key : this instanceof BlisterLeech ? new String[]{"blister_spit","rupture_swell"}
                : new String[]{"feral_pounce","jaw_lock"})
            body.triggerableAnim(key,RawAnimation.begin().thenPlay(prefix+key));
        controllers.add(body);
    }

    void animate(String clip, SoundEvent sound) {
        triggerAnim("body",clip);
        playSound(sound,.95f,.93f+random.nextFloat()*.14f);
        playSound(this instanceof MawStalker ? SoundEvents.SHIELD_BLOCK : SoundEvents.SLIME_SQUISH,.38f,.78f);
    }
}
