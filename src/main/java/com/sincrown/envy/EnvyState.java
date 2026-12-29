package com.sincrown.envy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.data.SinData;
import com.sincrown.network.EnvyHudPayload;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.attachment.AttachmentType;

/** Runtime references never survive entity removal. Heat and farming pressure follow the player. */
final class EnvyState {
    private static final Codec<Meter> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.intRange(0, 100).fieldOf("heat").forGetter(m -> m.heat),
            Codec.LONG.fieldOf("danger").forGetter(m -> m.danger),
            Codec.LONG.fieldOf("authority").forGetter(m -> m.authority),
            Codec.unboundedMap(Codec.STRING, Codec.LONG).fieldOf("pressure").forGetter(m -> m.pressure)
    ).apply(i, Meter::new));
    private static final Supplier<AttachmentType<Meter>> METER = SinData.TYPES.register("envy_meter",
            () -> AttachmentType.builder(() -> new Meter(0, 0, 0, Map.of())).serialize(CODEC).copyOnDeath().build());
    private static final Supplier<AttachmentType<EnvyState>> PLAYER = SinData.TYPES.register("envy_combat",
            () -> AttachmentType.builder(EnvyState::new).build());
    static final Supplier<AttachmentType<Target>> TARGET = SinData.TYPES.register("envy_target",
            () -> AttachmentType.builder(Target::new).build());

    static void register() {} // Initialize attachment suppliers before SinData.TYPES freezes.
    static EnvyState of(ServerPlayer player) { return player.getData(PLAYER); }
    static Meter meter(ServerPlayer player) { return player.getData(METER); }

    static final class Meter {
        int heat;
        long danger, authority;
        final Map<String, Long> pressure;
        Meter(int heat, long danger, long authority, Map<String, Long> pressure) {
            this.heat = heat;
            this.danger = danger;
            this.authority = authority;
            this.pressure = new HashMap<>(pressure);
        }

        // Each consecutive defeat incurs ten seconds of debt, recovering continuously.
        int diminish(String species, int reward, long now) {
            pressure.values().removeIf(deadline -> deadline <= now);
            long debt = pressure.getOrDefault(species, now) - now;
            pressure.put(species, now + Math.min(1000, debt + 200));
            return (int)Math.ceil(reward * Math.max(100, 1000 - debt) / 1000.0);
        }
    }

    record Mark(int stacks, long expires) {}
    static final class Target {
        final Map<UUID, Mark> marks = new HashMap<>();
        final Map<UUID, EnvyEssence> loans = new HashMap<>();
        float displaced;
        UUID lastAttacker, stripOwner;
        long lastHit, stripUntil;
        float stripped;
    }

    UUID mirror, bounty, rival;
    com.sincrown.wrath.WrathState.Power alliedCrown;
    long alliedCrownUntil;
    int wrathRotation, feastRotation, slothRotation, lustRotation, prideRotation;
    String stolenSkill = "";
    long stolenSkillUntil, recentPlunder, nextGold;
    double[] rivalryPoints = new double[com.sincrown.greed.GreedStat.values().length];
    long mirrorUntil, bountyUntil, nextRoll, shieldUntil, ultimate, copyUntil, edgeUntil;
    static void reset(ServerPlayer p) {
        p.removeData(PLAYER);
        meter(p).danger = 0;
        meter(p).heat = 0;
    }
    long nextExtend, nextReflection;
    long nextDrain, nextStrip, nextTransfer, nextCopy, nextEcho, evade;
    float shield;
    EnvyEssence essence;
    final List<MobEffectInstance> borrowed = new ArrayList<>();
    final List<Echo> echoes = new ArrayList<>();
    record Echo(UUID victim, long due, float damage, boolean settled, boolean refract) {}
    EnvyHudPayload lastHud;

    static int stacks(ServerPlayer player, LivingEntity target) {
        if (!target.hasData(TARGET)) return 0;
        Mark mark = target.getData(TARGET).marks.get(player.getUUID());
        return mark != null && mark.expires > player.level().getGameTime() ? mark.stacks : 0;
    }
}
