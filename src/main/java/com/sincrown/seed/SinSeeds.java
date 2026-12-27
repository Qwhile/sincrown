package com.sincrown.seed;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.envy.ShadowMirror;
import com.sincrown.registry.ModSounds;
import com.sincrown.seed.SinSeed.Grade;
import com.sincrown.seed.SinSeed.Hatch;
import com.sincrown.sin.SinPath;
import com.sincrown.sin.SinTargets;
import com.sincrown.sin.SinType;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

public final class SinSeeds {
    private static final List<SinType> PATHS = Arrays.stream(SinType.values())
            .filter(type -> SinPath.get(type).implemented()).toList();
    private static final DustParticleOptions MIST = new DustParticleOptions(Vec3.fromRGB24(0x5A2C82).toVector3f(), 1.4f);
    // The presentation is disposable. Its id must never survive a save/load cycle.
    private static final Supplier<AttachmentType<Integer>> VISUAL = SinData.TYPES.register("seed_visual", () ->
            AttachmentType.builder(() -> -1).build());

    private SinSeeds() {}

    public static void register(IEventBus bus) {
        SinSeedRupture.TYPES.register(bus);
        NeoForge.EVENT_BUS.addListener(SinSeeds::join);
        NeoForge.EVENT_BUS.addListener(SinSeeds::tick);
    }

    private static boolean enabled(ServerLevel level) {
        return !level.dimension().location().getNamespace().equals(SinCrown.MODID) && SinCrownConfig.SIN_SEED_ENABLED.get();
    }

    public static boolean eligible(LivingEntity host) {
        return host.level() instanceof ServerLevel level && enabled(level) && host.isAlive()
                && !(host instanceof Player) && !(host instanceof ShadowMirror)
                && !BuiltInRegistries.ENTITY_TYPE.getKey(host.getType()).getNamespace().equals(SinCrown.MODID)
                && !SinTargets.isBoss(host);
    }

    private static void join(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof LivingEntity host) || !eligible(host) || host.getData(SinData.SEED).rolled()) return;
        host.setData(SinData.SEED, SinSeed.dormant(roll(host.getRandom(), SinCrownConfig.SIN_SEED_CHANCE.get())));
    }

    static Grade roll(RandomSource random, double chance) {
        if (random.nextDouble() >= chance) return Grade.NONE;
        int draw = random.nextInt(100);
        return draw < 70 ? Grade.INNOCENT : draw < 90 ? Grade.GUILTY : draw < 98 ? Grade.FALLEN : Grade.PRIME;
    }

    private static List<LivingEntity> nearby(ServerLevel level, LivingEntity center, int radius, boolean wave) {
        return level.getEntitiesOfClass(LivingEntity.class, center.getBoundingBox().inflate(radius), e -> {
            if (!e.hasData(SinData.SEED) || e.distanceToSqr(center) > radius * radius) return false;
            var seed = e.getData(SinData.SEED);
            return seed.sleeping() && (wave || seed.grade() != Grade.INNOCENT) && eligible(e);
        });
    }

    public static void trigger(ServerPlayer player) {
        var level = player.serverLevel();
        if (!enabled(level) || player.isSpectator() || !player.isAlive()) return;
        long now = level.getServer().overworld().getGameTime();
        if (now < player.getData(SinData.SEED_READY)) return;
        var targets = nearby(level, player, SinCrownConfig.SIN_SEED_RADIUS.get(), false);
        if (targets.isEmpty()) return;
        player.setData(SinData.SEED_READY, now + SinCrownConfig.SIN_SEED_COOLDOWN.get());
        var main = player.getData(SinData.PLAYER).main();
        for (var host : targets) awaken(host, main);
    }

    public static boolean awaken(LivingEntity host, Optional<SinType> main) {
        if (!eligible(host) || !host.getData(SinData.SEED).sleeping()) return false;
        reserve((ServerLevel) host.level(), host, main, Optional.empty(), 0);
        return host.getData(SinData.SEED).awakened();
    }

    private static void reserve(ServerLevel level, LivingEntity host, Optional<SinType> main, Optional<Vec3> origin, int delay) {
        var random = host.getRandom();
        // Skill trees can open before their realms. Check the active data pack, including after reload.
        var pools = PATHS.stream().filter(path -> BuiltInRegistries.ENTITY_TYPE.getTag(
                TagKey.create(Registries.ENTITY_TYPE, SinCrown.id("sin_seed/" + path.getSerializedName())))
                .filter(tag -> tag.size() > 0).isPresent()).toList();
        if (pools.isEmpty()) return;
        var path = main.filter(pools::contains).filter(p -> random.nextInt(10) < 6)
                .orElseGet(() -> pools.get(random.nextInt(pools.size())));
        var hatch = new Hatch(path, main, level.getGameTime() + delay, origin, delay, host.isInvulnerable());
        var grade = host.getData(SinData.SEED).grade();
        host.setData(SinData.SEED, new SinSeed(true, grade, true, Optional.of(hatch), 0));
        show(level, host, grade, hatch);
        if (delay == 0) begin(level, host);
    }

    private static SinSeedRupture show(ServerLevel level, LivingEntity host, Grade grade, Hatch hatch) {
        var visual = new SinSeedRupture(level, host, grade, hatch);
        if (level.addFreshEntity(visual)) host.setData(VISUAL, visual.getId());
        return visual;
    }

    private static void begin(ServerLevel level, LivingEntity host) {
        host.stopRiding();
        host.setInvulnerable(true);
        host.setDeltaMovement(Vec3.ZERO);
        level.playSound(null, host, ModSounds.SEED_CRACK.get(), SoundSource.HOSTILE, .72f, .95f);
        level.playSound(null, host, SoundEvents.WARDEN_HEARTBEAT, SoundSource.HOSTILE, .55f, .74f);
    }

    private static void tick(EntityTickEvent.Pre event) {
        if (!(event.getEntity() instanceof LivingEntity host) || !(host.level() instanceof ServerLevel level)
                || !host.hasData(SinData.SEED)) return;
        var seed = host.getData(SinData.SEED);
        if (!seed.awakened()) return;
        long now = level.getGameTime();
        if (seed.hatch().isEmpty()) {
            if (now < seed.mistUntil() && now % 4 == 0) level.sendParticles(MIST, host.getX(), host.getY(.55),
                    host.getZ(), 3, host.getBbWidth() * .42, host.getBbHeight() * .3, host.getBbWidth() * .42, .02);
            return;
        }
        var hatch = seed.hatch().get();
        long age = now - hatch.start();
        var visual = host.hasData(VISUAL) && level.getEntity(host.getData(VISUAL)) instanceof SinSeedRupture fx
                && fx.host() == host ? fx : null;
        if (!eligible(host)) {
            host.setInvulnerable(hatch.wasInvulnerable());
            host.setData(SinData.SEED, SinSeed.dormant(seed.grade()));
            if (visual != null) visual.discard();
            host.removeData(VISUAL);
            return;
        }
        if (age < seed.grade().duration()) {
            if (visual == null) visual = show(level, host, seed.grade(), hatch);
            if (age < 0) return;
            if (age == 0 && hatch.delay() > 0) begin(level, host);
            if (visual.distanceToSqr(host) > 0) visual.setPos(host.position());
            if (host.isPassenger()) host.stopRiding();
            host.setInvulnerable(true);
            host.setDeltaMovement(Vec3.ZERO);
            event.setCanceled(true);
            return;
        }
        host.setInvulnerable(hatch.wasInvulnerable());
        host.removeData(VISUAL);
        finish(level, host, seed.grade(), hatch);
    }

    private static Mob nativeMob(ServerLevel level, SinType path) {
        var tag = TagKey.create(Registries.ENTITY_TYPE, SinCrown.id("sin_seed/" + path.getSerializedName()));
        var pool = BuiltInRegistries.ENTITY_TYPE.getTag(tag).orElse(null);
        if (pool == null || pool.size() == 0) return null;
        int offset = level.random.nextInt(pool.size());
        for (int i = 0; i < pool.size(); i++) {
            EntityType<?> type = pool.get((offset + i) % pool.size()).value();
            if (BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace().equals(SinCrown.MODID)
                    && type.create(level) instanceof Mob mob && !(mob instanceof ShadowMirror) && !SinTargets.isBoss(mob)) return mob;
        }
        return null;
    }

    private static void finish(ServerLevel level, LivingEntity host, Grade grade, Hatch hatch) {
        var mob = nativeMob(level, hatch.path());
        boolean fallen = grade == Grade.FALLEN;
        if (mob != null) {
            mob.moveTo(host.getX(), host.getY(), host.getZ(), host.getYRot(), 0);
            if (fallen) {
                double gap = (host.getBbWidth() + mob.getBbWidth()) / 2 + .35;
                for (int i = 0; i < 8; i++) {
                    double angle = Math.PI * i / 4;
                    mob.setPos(host.position().add(Math.cos(angle) * gap, 0, Math.sin(angle) * gap));
                    if (level.isLoaded(mob.blockPosition()) && level.noCollision(mob)) break;
                }
            }
            if (grade == Grade.PRIME) {
                // Permanent modifiers survive native tier rescaling, which rewrites the base values.
                for (var attribute : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
                    var stat = mob.getAttribute(attribute);
                    if (stat != null) stat.addPermanentModifier(new AttributeModifier(SinCrown.id("prime_seed"),
                            attribute == Attributes.MAX_HEALTH ? .6 : .35, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
                }
                mob.setHealth(mob.getMaxHealth());
            }
        }
        if (mob == null || !level.addFreshEntity(mob)) {
            host.setData(SinData.SEED, SinSeed.dormant(grade));
            return;
        }
        host.setData(SinData.SEED, new SinSeed(true, grade, true, Optional.empty(), fallen ? level.getGameTime() + 300 : 0));
        level.playSound(null, host, ModSounds.SEED_BIRTH.get(), SoundSource.HOSTILE, .85f, 1);
        level.playSound(null, host, SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, .5f, .65f);
        if (fallen) {
            host.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 300, 0, false, false));
            host.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 300, 0, false, false));
        } else {
            if (grade == Grade.PRIME && hatch.origin().isEmpty()) wave(level, host, hatch.main());
            host.setHealth(0);
            host.die(host.damageSources().genericKill());
        }
    }

    private static void wave(ServerLevel level, LivingEntity host, Optional<SinType> main) {
        int radius = SinCrownConfig.SIN_SEED_PRIME_RADIUS.get();
        var targets = nearby(level, host, radius, true);
        var origin = Optional.of(host.getBoundingBox().getCenter());
        for (var target : targets) {
            int delay = 2 + Math.round(10 * host.distanceTo(target) / radius);
            reserve(level, target, main, origin, delay);
        }
        level.playSound(null, host, ModSounds.SEED_PRIME.get(), SoundSource.HOSTILE, 2, 1);
        level.playSound(null, host, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.HOSTILE, 1.5f, .6f);
        var alert = Component.translatable("message.sincrown.sin_seed_prime", targets.size()).withStyle(ChatFormatting.RED);
        for (var player : level.players()) if (player.distanceToSqr(host) <= (radius + 16) * (radius + 16))
            player.displayClientMessage(alert, true);
    }
}
