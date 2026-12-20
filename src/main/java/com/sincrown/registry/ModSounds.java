package com.sincrown.registry;

import com.sincrown.SinCrown;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, SinCrown.MODID);
    public static final Supplier<SoundEvent> CAST = register("mirror_cast");
    public static final Supplier<SoundEvent> RESONANCE = register("resonance");
    public static final Supplier<SoundEvent> AWAKEN = register("altar_awaken");
    public static final Supplier<SoundEvent> PLACE = register("altar_pedestal_place");
    public static final Supplier<SoundEvent> UNLOCK = register("ui_skill_unlock");
    public static final Supplier<SoundEvent> CLICK = register("ui_click");
    public static final Supplier<SoundEvent> STEAL = register("envy_steal");
    public static final Supplier<SoundEvent> SHATTER = register("envy_mirror_shatter");
    public static final Supplier<SoundEvent> SWAP = register("envy_shadow_swap");
    public static final Supplier<SoundEvent> WARN = register("envy_overload_warn");
    public static final Supplier<SoundEvent> BURST = register("envy_overload_burst");
    public static final Supplier<SoundEvent> ULTIMATE = register("envy_ultimate");
    public static final Supplier<SoundEvent> RIVAL = register("envy_resonance");
    public static final Supplier<SoundEvent> OPEN = register("portal_open");
    public static final Supplier<SoundEvent> TRAVEL = register("portal_travel");
    public static final Supplier<SoundEvent> WIND = register("mirror_ambient");
    public static final Supplier<SoundEvent> WHISPER = register("hollow_stalker_idle");
    public static final Supplier<SoundEvent> CLAW = register("hollow_stalker_attack");
    public static final Supplier<SoundEvent> HOLLOW_HURT = register("hollow_stalker_hurt");
    public static final Supplier<SoundEvent> HOLLOW_DEATH = register("hollow_stalker_death");
    public static final Supplier<SoundEvent> GUARD = register("mirror_sentinel_idle");
    public static final Supplier<SoundEvent> BASH = register("mirror_sentinel_shield_bash");
    public static final Supplier<SoundEvent> SWEEP = register("mirror_sentinel_halberd_sweep");
    public static final Supplier<SoundEvent> ARMOR_HURT = register("mirror_sentinel_hurt");
    public static final Supplier<SoundEvent> ARMOR_DEATH = register("mirror_sentinel_death");
    public static final Supplier<SoundEvent> SUMMON = register("boss_summon");
    public static final Supplier<SoundEvent> SLASH = register("boss_slash");
    public static final Supplier<SoundEvent> RETREAT = register("boss_mirror_retreat");
    public static final Supplier<SoundEvent> CHARGE = register("boss_collapse_charge");
    public static final Supplier<SoundEvent> COLLAPSE = register("boss_collapse_boom");
    public static final Supplier<SoundEvent> STAGGER = register("boss_stagger");
    public static final Supplier<SoundEvent> DEATH = register("boss_death");

    public static void boss(Entity source, Supplier<SoundEvent> cue) {
        if (!(source.level() instanceof ServerLevel level)) return;
        var accent = cue == SUMMON ? SoundEvents.WARDEN_EMERGE : cue == SLASH ? SoundEvents.PLAYER_ATTACK_SWEEP
                : cue == RETREAT ? SoundEvents.BEACON_ACTIVATE : cue == CHARGE ? SoundEvents.WARDEN_SONIC_CHARGE
                : cue == COLLAPSE ? SoundEvents.WARDEN_SONIC_BOOM : cue == STAGGER ? SoundEvents.GLASS_BREAK
                : SoundEvents.WARDEN_DEATH;
        level.playSound(null, source.blockPosition(), cue.get(), SoundSource.HOSTILE, cue == SLASH ? 1.4f : 3f, 1);
        level.playSound(null, source.blockPosition(), accent, SoundSource.HOSTILE, .52f, cue == STAGGER ? 1.26f : .76f);
    }

    public static void portal(ServerLevel level, BlockPos pos, boolean travel) {
        level.playSound(null,pos,(travel ? TRAVEL : OPEN).get(),SoundSource.BLOCKS,1,1);
        level.playSound(null,pos,travel ? SoundEvents.ENDERMAN_TELEPORT : SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS,.38f,travel ? .63f : 1.24f);
    }

    public static void envy(Entity source, Supplier<SoundEvent> cue) {
        if (!(source.level() instanceof ServerLevel level)) return;
        layer(level, source, cue.get(), cue == STEAL ? .46f : .88f, 1);
        var accent = cue == SHATTER ? SoundEvents.GLASS_BREAK : cue == WARN ? SoundEvents.WARDEN_HEARTBEAT
                : cue == ULTIMATE ? SoundEvents.BEACON_ACTIVATE : cue == SWAP ? SoundEvents.ENDERMAN_TELEPORT
                : cue == BURST ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.AMETHYST_BLOCK_CHIME;
        layer(level, source, accent, .32f, cue == RIVAL || cue == STEAL ? 1.46f : .74f);
    }

    private ModSounds() {}

    private static Supplier<SoundEvent> register(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(SinCrown.id(id)));
    }

    public static void awaken(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, AWAKEN.get(), SoundSource.BLOCKS, 1.25f, 1);
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .4f, .82f);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .6f, 1.25f);
    }

    public static void pedestal(ServerLevel level, BlockPos pos, boolean placing) {
        level.playSound(null, pos, PLACE.get(), SoundSource.BLOCKS, .65f, placing ? 1 : 1.3f);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, .42f, placing ? .82f : 1.2f);
    }

    public static void unlock(ServerPlayer player) {
        player.playNotifySound(UNLOCK.get(), SoundSource.PLAYERS, .8f, 1);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .44f, 1.45f);
    }

    public static void cast(ServerLevel level, Entity source, float pitch) {
        layer(level, source, CAST.get(), .78f, pitch);
        layer(level, source, SoundEvents.AMETHYST_BLOCK_CHIME, .55f, pitch * 1.18f);
        layer(level, source, SoundEvents.GLASS_BREAK, .2f, pitch * .72f);
    }

    public static void resonate(ServerLevel level, Entity source) {
        layer(level, source, RESONANCE.get(), .85f, 1);
        layer(level, source, SoundEvents.BEACON_ACTIVATE, .32f, 1.42f);
        layer(level, source, SoundEvents.WARDEN_HEARTBEAT, .38f, .84f);
    }

    private static void layer(ServerLevel level, Entity source, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, source.getX(), source.getY(), source.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
