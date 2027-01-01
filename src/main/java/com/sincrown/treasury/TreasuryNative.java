package com.sincrown.treasury;

import net.minecraft.core.registries.BuiltInRegistries;
import com.sincrown.data.SinWorldData;
import com.sincrown.greed.GreedEcho;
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

abstract class TreasuryNative extends TreasuryMob implements Enemy, GreedEcho {
    private int tier;

    TreasuryNative(EntityType<? extends TreasuryNative> type, Level level) {
        super(type, level);
        xpReward = type == WARDEN.get() ? 12 : 6;
    }

    static AttributeSupplier attributes(boolean heavy) {
        return createMobAttributes().add(Attributes.MAX_HEALTH,heavy ? 135 : 60)
                .add(Attributes.ARMOR,heavy ? 20 : 8).add(Attributes.ATTACK_DAMAGE,heavy ? 14 : 8.5)
                .add(Attributes.ARMOR_TOUGHNESS, heavy ? 5 : 0)
                .add(Attributes.MOVEMENT_SPEED,heavy ? .22 : .30).add(Attributes.FOLLOW_RANGE,32).add(Attributes.MAX_ABSORPTION,32)
                .add(Attributes.KNOCKBACK_RESISTANCE,heavy ? .70 : .05).build();
    }

    static boolean canSpawn(EntityType<? extends TreasuryNative> type, ServerLevelAccessor level,
                            MobSpawnType reason, BlockPos pos, RandomSource random) {
        return level.getLevel().dimension()==SunkenTreasury.LEVEL && level.getDifficulty()!=Difficulty.PEACEFUL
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
        boolean heavy = this instanceof VaultWarden;
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((heavy ? 135 : 60)*(1+.22*(next-1)));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue((heavy ? 14 : 8.5)*(1+.16*(next-1)));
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
        for (String key : this instanceof GildedTaxman ? new String[]{"tax_cast","hook_swipe"}
                : new String[]{"vault_slam","shield_lock"})
            body.triggerableAnim(key,RawAnimation.begin().thenPlay(prefix+key));
        controllers.add(body);
    }

    void animate(String clip, SoundEvent sound) {
        triggerAnim("body",clip);
        playSound(sound,.95f,.93f+random.nextFloat()*.14f);
        playSound(this instanceof VaultWarden ? SoundEvents.SHIELD_BLOCK : SoundEvents.AMETHYST_CLUSTER_BREAK,.38f,.78f);
    }
}
