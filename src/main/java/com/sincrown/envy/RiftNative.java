package com.sincrown.envy;

import net.minecraft.core.registries.BuiltInRegistries;
import com.sincrown.data.SinWorldData;
import com.sincrown.rift.MirrorRift;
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

abstract class RiftNative extends MirrorMob implements Enemy {
    private int tier;

    RiftNative(EntityType<? extends RiftNative> type, Level level) {
        super(type, level);
        xpReward = type == SENTINEL.get() ? 12 : 6;
    }

    static AttributeSupplier attributes(boolean heavy) {
        return createMobAttributes().add(Attributes.MAX_HEALTH,heavy ? 115 : 55)
                .add(Attributes.ARMOR,heavy ? 12 : 3).add(Attributes.ATTACK_DAMAGE,heavy ? 11.2 : 6.4)
                .add(Attributes.ARMOR_TOUGHNESS, heavy ? 4 : 0)
                .add(Attributes.MOVEMENT_SPEED,heavy ? .225 : .31).add(Attributes.FOLLOW_RANGE,32)
                .add(Attributes.KNOCKBACK_RESISTANCE,heavy ? .65 : .05).build();
    }

    static boolean canSpawn(EntityType<? extends RiftNative> type, ServerLevelAccessor level,
                            MobSpawnType reason, BlockPos pos, RandomSource random) {
        return level.getLevel().dimension()==MirrorRift.LEVEL && level.getDifficulty()!=Difficulty.PEACEFUL
                && level.getBrightness(LightLayer.BLOCK,pos)<=7 && pos.getY()>32
                && Mob.checkMobSpawnRules(type,level,reason,pos,random);
    }

    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override protected void registerGoals() {
        goalSelector.addGoal(0,new FloatGoal(this));
        goalSelector.addGoal(1,new MeleeAttackGoal(this,1.08,false));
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
        boolean heavy = this instanceof MirrorSentinel;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((heavy ? 115 : 55)*(1+.22*(next-1)));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue((heavy ? 11.2 : 6.4)*(1+.16*(next-1)));
        setHealth(fraction*getMaxHealth());
    }

    @Override public void tick() {
        if (level() instanceof ServerLevel level && (tier==0 || tickCount%40==0)) scale(level);
        super.tick();
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation."+BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath()+".";
        var idle = RawAnimation.begin().thenLoop(prefix+"idle");
        var walk = RawAnimation.begin().thenLoop(prefix+"walk");
        var body = new AnimationController<>(this,"body",2,state -> state.setAndContinue(state.isMoving()?walk:idle));
        if (this instanceof HollowStalker) body.triggerableAnim("attack_mimic",RawAnimation.begin().thenPlay(prefix+"attack_mimic"));
        else for (String key : new String[]{"shield_bash","halberd_sweep"})
            body.triggerableAnim(key,RawAnimation.begin().thenPlay(prefix+key));
        controllers.add(body);
    }

    void animate(String clip, SoundEvent sound) {
        triggerAnim("body",clip);
        playSound(sound,.95f,.93f+random.nextFloat()*.14f);
        playSound(this instanceof MirrorSentinel ? SoundEvents.SHIELD_BLOCK : SoundEvents.AMETHYST_CLUSTER_BREAK,.38f,.78f);
    }
}
