package com.sincrown.envy;

import com.sincrown.registry.ModSounds;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animation.*;

/** Only the owner's current ritual can be broken. An unloaded old mirror cannot cancel a new one. */
public final class EnvyMirror extends MirrorMob implements Enemy {
    private static final EntityDataAccessor<Boolean> TRUE = SynchedEntityData.defineId(EnvyMirror.class, EntityDataSerializers.BOOLEAN);
    private UUID owner;
    private int wave;

    public EnvyMirror(EntityType<? extends EnvyMirror> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(TRUE, false);
    }

    void bind(FacelessMimic boss, int ritual, boolean real) {
        owner = boss.getUUID();
        wave = ritual;
        entityData.set(TRUE, real);
    }

    public boolean isTrueMirror() { return entityData.get(TRUE); }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }

    FacelessMimic master() {
        return level() instanceof ServerLevel l && owner != null && l.getEntity(owner) instanceof FacelessMimic boss
                && boss.activeRitual(wave) ? boss : null;
    }

    @Override protected void customServerAiStep() {
        setDeltaMovement(0, 0, 0);
        var boss = master();
        if (boss == null) {
            if (tickCount > 20) discard();
            return;
        }
        lookAt(boss, 180, 0);
        setYHeadRot(getYRot());
        setYBodyRot(getYRot());
        if (!isTrueMirror() && (tickCount == 18 || tickCount % 82 == 0)) boss.reflectPlayer(this);
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (!(level() instanceof ServerLevel) || !dead) return;
        var boss = master();
        if (boss != null && isTrueMirror()) boss.breakRitual();
        else {
            EnvyFx.shatter(this);
            ModSounds.envy(this, ModSounds.SHATTER);
            discard();
        }
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        var idle = RawAnimation.begin().thenLoop("animation.envy_mirror.idle");
        var pulse = RawAnimation.begin().thenLoop("animation.envy_mirror.pulse");
        controllers.add(new AnimationController<>(this, "body", 2,
                s -> s.setAndContinue(isTrueMirror() ? pulse : idle)));
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (owner != null) tag.putUUID("owner", owner);
        tag.putBoolean("real", isTrueMirror());
        tag.putInt("wave", wave);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("owner")) owner = tag.getUUID("owner");
        wave = tag.getInt("wave");
        entityData.set(TRUE, tag.getBoolean("real"));
    }
}
