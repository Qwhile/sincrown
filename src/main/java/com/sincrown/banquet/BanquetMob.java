package com.sincrown.banquet;

import com.sincrown.SinCrown;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.gluttony.GluttonyEcho;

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

public abstract class BanquetMob extends PathfinderMob implements Enemy, GeoEntity, GluttonyEcho {
    private static final DeferredRegister<EntityType<?>> TYPES = DeferredRegister.create(Registries.ENTITY_TYPE, SinCrown.MODID);
    public static final Supplier<EntityType<HoneycombGrub>> GRUB = TYPES.register("honeycomb_grub", () ->
            EntityType.Builder.of(HoneycombGrub::new, MobCategory.MONSTER).sized(1.38f, 1.06f)
                    .clientTrackingRange(8).build("sincrown:honeycomb_grub"));
    public static final Supplier<EntityType<MawAttendant>> ATTENDANT = TYPES.register("maw_attendant", () ->
            EntityType.Builder.of(MawAttendant::new, MobCategory.MONSTER).sized(1.34f, 2.05f)
                    .clientTrackingRange(8).build("sincrown:maw_attendant"));
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    public static final Supplier<EntityType<StarEaterBeelzebub>> BEELZEBUB = TYPES.register("star_eater_beelzebub", () ->
            EntityType.Builder.of(StarEaterBeelzebub::new, MobCategory.MONSTER).fireImmune().sized(3.4f, 4.2f)
                    .clientTrackingRange(10).updateInterval(1).build("sincrown:star_eater_beelzebub"));
    public static final Supplier<EntityType<BanquetLink>> MORSEL = link("star_morsel", 1.2f, 1.2f);
    public static final Supplier<EntityType<BanquetLink>> GLAND = link("gastric_gland", 1.3f, 2.4f);

    private static Supplier<EntityType<BanquetLink>> link(String name, float width, float height) {
        return TYPES.register(name, () -> EntityType.Builder.of(BanquetLink::new, MobCategory.MONSTER)
                .fireImmune().sized(width, height).clientTrackingRange(10).updateInterval(1).build("sincrown:"+name));
    }

    public static void register(IEventBus bus) {
        StarEaterBeelzebub.listen();
        com.sincrown.gluttony.GluttonyCombat.addInterceptor(BanquetLink::interceptNearby);
        TYPES.register(bus);
        com.sincrown.gluttony.GluttonyCombat.addInterceptor(AmberAcid::intercept);
        MawAttendant.listen();
        AmberAcid.listen();
        bus.addListener((RegisterSpawnPlacementsEvent e) -> {
            e.register(GRUB.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BanquetMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
            e.register(ATTENDANT.get(), SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BanquetMob::canSpawn, RegisterSpawnPlacementsEvent.Operation.REPLACE);
        });
        bus.addListener((EntityAttributeCreationEvent e) -> {
            e.put(BEELZEBUB.get(), StarEaterBeelzebub.attributes());
            e.put(MORSEL.get(), BanquetLink.attributes());
            e.put(GLAND.get(), BanquetLink.attributes());
            e.put(GRUB.get(), attributes(false));
            e.put(ATTENDANT.get(), attributes(true));
        });
    }

    private float currentScale = 1;
    void swell() {
        var f = EnvyCombat.suppressed(this) ? GluttonyEcho.sample(this) : innateFeast();
        if (currentScale == f.scale()) return;
        currentScale = f.scale();
        float fraction = getHealth()/getMaxHealth();
        apply(Attributes.ATTACK_DAMAGE, f.attack());
        apply(Attributes.MAX_HEALTH, f.health());
        apply(Attributes.ARMOR, f.armor());
        apply(Attributes.SCALE, f.scale()-1);
        setHealth(fraction*getMaxHealth());
        refreshDimensions();
    }
    private void apply(net.minecraft.core.Holder<Attribute> attribute, double value) {
        var instance = getAttribute(attribute);
        var id = SinCrown.id("feast_swell");
        instance.removeModifier(id);
        if (value != 0) instance.addTransientModifier(new AttributeModifier(id,value,AttributeModifier.Operation.ADD_VALUE));
    }
    float damage() { return (float)getAttributeValue(Attributes.ATTACK_DAMAGE); }
    abstract void fight(ServerLevel level, LivingEntity target);

    private int tier;

    BanquetMob(EntityType<? extends BanquetMob> type, Level level) {
        super(type, level);
        xpReward = type == ATTENDANT.get() ? 12 : 6;
    }

    static AttributeSupplier attributes(boolean heavy) {
        return createMobAttributes().add(Attributes.MAX_HEALTH,heavy ? 130 : 72)
                .add(Attributes.ARMOR,heavy ? 6 : 3).add(Attributes.ATTACK_DAMAGE,heavy ? 9.6 : 8)
                .add(Attributes.ARMOR_TOUGHNESS, heavy ? 5 : 0)
                .add(Attributes.MOVEMENT_SPEED,heavy ? .28 : .20).add(Attributes.FOLLOW_RANGE,32).add(Attributes.MAX_ABSORPTION,32)
                .add(Attributes.KNOCKBACK_RESISTANCE,heavy ? .70 : .05).build();
    }

    static boolean canSpawn(EntityType<? extends BanquetMob> type, ServerLevelAccessor level,
                            MobSpawnType reason, BlockPos pos, RandomSource random) {
        return level.getLevel().dimension()==RotBanquet.LEVEL && level.getDifficulty()!=Difficulty.PEACEFUL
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
        boolean heavy = this instanceof MawAttendant;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((heavy ? 130 : 72)*(1+.22*(next-1)));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue((heavy ? 9.6 : 8)*(1+.16*(next-1)));
        setHealth(fraction*getMaxHealth());
    }

    @Override public void tick() {
        if (level() instanceof ServerLevel level && (tier==0 || tickCount%40==0)) scale(level);
        if (level() instanceof ServerLevel && isAlive()) swell();
        super.tick();
        if (level() instanceof ServerLevel level && isAlive() && !isNoAi()) fight(level, getTarget());
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation."+BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath()+".";
        var idle = RawAnimation.begin().thenLoop(prefix+"idle");
        var walk = RawAnimation.begin().thenLoop(prefix+(this instanceof MawAttendant ? "prowl" : "crawl"));
        var body = new AnimationController<>(this,"body",2,state -> state.setAndContinue(state.isMoving()?walk:idle));
        for (String key : this instanceof HoneycombGrub ? new String[]{"acid_spit","honey_burst"}
                : new String[]{"gorge","choke"})
            body.triggerableAnim(key,RawAnimation.begin().thenPlay(prefix+key));
        controllers.add(body);
    }

    void animate(String clip, SoundEvent sound) {
        triggerAnim("body",clip);
        playSound(sound,.95f,.93f+random.nextFloat()*.14f);
        playSound(this instanceof MawAttendant ? SoundEvents.SHIELD_BLOCK : SoundEvents.SLIME_SQUISH,.38f,.78f);
    }
}
