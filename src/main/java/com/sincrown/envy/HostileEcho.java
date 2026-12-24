package com.sincrown.envy;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

/** False mirrors borrow speed and strength from the party without copying inventory. */
public final class HostileEcho extends MirrorMob implements Enemy {
    private UUID owner;
    private int wave;

    public HostileEcho(EntityType<? extends HostileEcho> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    void bind(FacelessMimic boss, int ritual, ServerPlayer player) {
        owner = boss.getUUID();
        wave = ritual;
        setTarget(player);
        setCustomName(Component.translatable("boss.sincrown.echo", player.getName()));
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(Math.clamp(player.getAttributeValue(Attributes.ATTACK_DAMAGE)*.65, 3, 8));
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(.3 + player.getSpeed() * .32);
    }

    FacelessMimic master() {
        return level() instanceof ServerLevel l && owner != null && l.getEntity(owner) instanceof FacelessMimic boss
                && boss.activeRitual(wave) ? boss : null;
    }

    @Override public String rigName() { return "shadow_mirror"; }
    @Override protected void registerGoals() { goalSelector.addGoal(0, new MeleeAttackGoal(this, 1.08, true)); }
    @Override protected void customServerAiStep() {
        if (tickCount > 108 || master() == null || !(getTarget() instanceof ServerPlayer p)
                || !p.isAlive() || p.isSpectator() || p.isCreative() || p.level() != level()) discard();
    }
    @Override public boolean doHurtTarget(Entity target) {
        triggerAnim("body", "slash");
        EnvyFx.arc(this, target);
        return super.doHurtTarget(target);
    }
}
