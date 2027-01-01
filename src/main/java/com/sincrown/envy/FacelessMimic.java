package com.sincrown.envy;

import com.sincrown.SinCrown;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.registry.Milestones;
import com.sincrown.rift.MirrorRift;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillTrees;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import com.sincrown.config.BossScaling;
import com.sincrown.config.SinCrownConfig;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import software.bernie.geckolib.animation.*;

public final class FacelessMimic extends MirrorMob implements Enemy {
    public enum Action { ENTRY, DUEL, COMBO, VOLLEY, RITUAL, DOWN, STUN, CHARGE }
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(FacelessMimic.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(FacelessMimic.class, EntityDataSerializers.INT);
    private static final int RADIUS = 48, RITUAL_TICKS = 200, CHARGE_TICKS = 70;
    private final ServerBossEvent life = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.GREEN,
            BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent cast = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.PURPLE,
            BossEvent.BossBarOverlay.PROGRESS);
    private final Set<UUID> contributors = new HashSet<>();
    private BlockPos arena;
    private UUID host;
    private int party = 1, tier = 1, remaining = 40, nextHost, attackDelay, specialDelay, deserted, wave, echoIndex;
    private boolean ranged, guarded, rewarded;
    private float strain;
    private Vec3 strikeAxis = Vec3.ZERO;

    public FacelessMimic(EntityType<? extends FacelessMimic> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        cast.setVisible(false);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ACTION, Action.ENTRY.ordinal());
        builder.define(PHASE, 1);
    }

    public int phase() { return entityData.get(PHASE); }
    public Action action() { return Action.values()[entityData.get(ACTION)]; }
    boolean activeRitual(int serial) { return action() == Action.RITUAL && wave == serial; }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isInvulnerableTo(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        return action() == Action.ENTRY || action() == Action.RITUAL || source.getEntity() == this
                || source.getEntity() instanceof HostileEcho || super.isInvulnerableTo(source);
    }

    public static void sanctum(ServerPlayer p, BlockPos pos, InteractionHand hand) {
        var level = p.serverLevel();
        var stack = p.getItemInHand(hand);
        if (level.dimension() != MirrorRift.LEVEL || !level.getBlockState(pos).is(MirrorRift.ALTAR)
                || !p.isAlive() || p.isSpectator() || !p.mayBuild() || !level.mayInteract(p, pos)
                || !p.canInteractWithBlock(pos, .5)) return;
        if (!stack.is(MirrorRift.CORE.get()) || stack.getCount() < 3 || level.getDifficulty() == Difficulty.PEACEFUL
                || !level.getEntitiesOfClass(FacelessMimic.class, new AABB(pos).inflate(RADIUS), Entity::isAlive).isEmpty()) {
            p.displayClientMessage(Component.translatable("rift.sincrown.offer"), true);
            return;
        }
        var boss = FACELESS.get().create(level);
        if (boss == null) return;
        boss.moveTo(pos.getX()+.5, pos.getY()+1, pos.getZ()+.5, p.getYRot()+180, 0);
        if (!level.noCollision(boss) || !level.isUnobstructed(boss) || !level.getWorldBorder().isWithinBounds(boss.getBoundingBox())) {
            p.displayClientMessage(Component.translatable("envy.sincrown.space"), true);
            return;
        }
        boss.initialize(pos);
        if (!level.addFreshEntity(boss)) return;
        if (!p.isCreative()) stack.shrink(3);
        ModSounds.boss(boss, ModSounds.SUMMON);
        boss.tell("entry", boss.tier, boss.party);
        EnvyFx.ring(boss, 3.2, .12, EnvyFx.RAGE, 44);
    }

    void initialize(BlockPos pos) {
        arena = pos.immutable();
        scale(fighters().size());
        setHealth(getMaxHealth());
    }

    @Override public double getAttributeValue(Holder<Attribute> attribute) {
        double value = super.getAttributeValue(attribute);
        return attribute.equals(Attributes.MAX_HEALTH) ? SinCrownConfig.bossHealth(this, value) : value;
    }

    private void scale(int players) {
        float previous = getMaxHealth(), ratio = getHealth()/previous;
        party = Math.clamp(players, 1, 4);
        tier = SinWorldData.get(level().getServer()).tier();
        BossScaling.MIMIC.apply(this, tier, party, phase() == 3 ? 1.30 : 1);
        getAttribute(Attributes.ARMOR).setBaseValue(phase() == 3 ? 20 : 14);
        strain *= getMaxHealth()/previous;
        setHealth(ratio * getMaxHealth());
    }

    private boolean eligible(ServerPlayer p) {
        return arena != null && p.level() == level() && p.isAlive() && !p.isSpectator() && !p.isCreative()
                && !isAlliedTo(p) && p.distanceToSqr(arena.getCenter()) <= RADIUS*RADIUS;
    }

    private List<ServerPlayer> fighters() {
        return ((ServerLevel)level()).getPlayers(this::eligible);
    }

    private void tell(String key, Object... args) {
        var message = Component.translatable("boss.sincrown."+key, args).withStyle(ChatFormatting.AQUA);
        for (var p : fighters()) p.displayClientMessage(message, true);
    }

    private void enter(Action action, int ticks) {
        entityData.set(ACTION, action.ordinal());
        remaining = ticks;
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        if (action == Action.CHARGE || action == Action.RITUAL) {
            cast.setName(Component.translatable(action == Action.CHARGE ? "boss.sincrown.collapse" : "boss.sincrown.healing"));
            cast.setProgress(0);
            cast.setVisible(true);
        } else cast.setVisible(false);
    }

    private void home() {
        var at = arena.above().getBottomCenter();
        for (int dy = 0; dy <= 4; dy++) {
            var dest = at.add(0, dy, 0);
            if (!level().noCollision(this, getDimensions(getPose()).makeBoundingBox(dest))) continue;
            teleportTo(dest.x, dest.y, dest.z);
            resetFallDistance();
            getNavigation().stop();
            return;
        }
    }

    /** Pre is after armour and before absorption: preserve the shield, then cap only the HP loss. */
    static void limitDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof FacelessMimic boss) || !(boss.level() instanceof ServerLevel)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float damage = event.getNewDamage() * (boss.action() == Action.DOWN ? 1.5f : 1);
        if (boss.phase() < 3) {
            float floor = boss.getMaxHealth() * (boss.phase() == 1 ? .65f : .30f);
            damage = com.sincrown.sloth.SlothDamage.limit(event, damage, floor);
        }
        event.setNewDamage(damage);
    }

    void contribute(ServerPlayer player, float damage) {
        if (!eligible(player)) return;
        contributors.add(player.getUUID());
        if (action() == Action.CHARGE && (strain += damage) >= getMaxHealth()*.065f && isAlive()) interrupt();
    }

    void stripped() {
        if (action() == Action.CHARGE && isAlive()) interrupt();
    }

    private void changePhase(int phase) {
        entityData.set(PHASE, phase);
        guarded = false;
        setAbsorptionAmount(0);
        scale(party);
        nextHost = 0;
        attackDelay = 12;
        if (phase == 2) retreat();
        else {
            specialDelay = 52;
            if (action() != Action.DOWN) enter(Action.DUEL, 0);
            tell("rage");
            EnvyFx.ring(this, 2.5, 1, EnvyFx.RAGE, 36);
            ModSounds.envy(this, ModSounds.BURST);
        }
    }

    private ServerPlayer chooseHost(List<ServerPlayer> players) {
        var previous = players.stream().filter(p -> p.getUUID().equals(host)).findFirst().orElse(null);
        if (previous != null && --nextHost > 0) return previous;
        int index = previous == null ? random.nextInt(players.size()) : (players.indexOf(previous)+1) % players.size();
        var p = players.get(index);
        host = p.getUUID();
        setTarget(p);
        nextHost = (tier >= 3 ? 132 : 202) - 4*(tier-1) - 6*(party-1);
        var weapon = p.getMainHandItem().getItem();
        ranged = weapon instanceof ProjectileWeaponItem || weapon instanceof TridentItem;
        tell(ranged ? "bow" : "blade", p.getDisplayName());
        EnvyFx.arc(p, this);
        if (phase() == 1) {
            int refraction = 0;
            for (var effect : List.copyOf(p.getActiveEffects())) {
                if (!effect.getEffect().value().isBeneficial() || !p.removeEffect(effect.getEffect())) continue;
                int duration = effect.isInfiniteDuration() ? 140 : Math.min(140, effect.getDuration());
                // Concealment would erase the tells. Refract that boon into an extra ward instead.
                if (effect.is(net.minecraft.world.effect.MobEffects.INVISIBILITY))
                    refraction = 14;
                else addEffect(new MobEffectInstance(effect.getEffect(), duration, Math.min(1, effect.getAmplifier())));
                break;
            }
            setAbsorptionAmount(30 + 10*party + 5*tier + refraction);
            guarded = true;
            ModSounds.envy(this, ModSounds.STEAL);
        }
        return p;
    }

    private void fight(List<ServerPlayer> players) {
        if (phase() > 1 && --specialDelay <= 0) {
            if (phase() == 2) retreat();
            else charge();
            return;
        }
        var p = chooseHost(players);
        face(p);
        double dist = distanceToSqr(p);
        if (dist > (ranged ? 225 : 9) || !hasLineOfSight(p)) {
            if (tickCount % 6 == 0 || getNavigation().isDone()) getNavigation().moveTo(p, phase() == 3 ? 1.36 : 1.14);
        } else getNavigation().stop();
        if (--attackDelay > 0 || !hasLineOfSight(p)) return;
        if (ranged && dist <= 30*30) {
            enter(Action.VOLLEY, 30);
            EnvyFx.ring(p, 1.9, .1, EnvyFx.JADE, 18);
        } else if (dist <= 36 || (tier >= 3 && dist <= 144)) {
            enter(Action.COMBO, 32);
            EnvyFx.ring(this, 3.8, .08, EnvyFx.ABYSS, 28);
        }
    }

    private void face(ServerPlayer p) {
        lookAt(p, 180, 70);
        setYHeadRot(getYRot());
        setYBodyRot(getYRot());
    }

    private void volley(ServerPlayer player) {
        var stack = new ItemStack(Items.TIPPED_ARROW);
        stack.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(0x2AD69F), List.of()));
        int spread = party >= 3 ? 3 : 2;
        Vec3 target = player.position().add(player.getDeltaMovement().scale(4)).add(0, .9, 0);
        Vec3 side = target.subtract(position()).multiply(1, 0, 1).normalize().yRot(1.5708f);
        for (int i = -spread; i <= spread; i++) {
            var arrow = new Arrow(level(), this, stack.copy(), null);
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            arrow.setBaseDamage(getAttributeValue(Attributes.ATTACK_DAMAGE)*.39);
            var start = getEyePosition().add(0, .8, 0).add(side.scale(i*.5));
            var delta = target.add(side.scale(i*1.22)).subtract(start);
            arrow.setPos(start);
            arrow.shoot(delta.x, delta.y + .009*delta.horizontalDistanceSqr(), delta.z, 1.72f, .4f);
            level().addFreshEntity(arrow);
        }
        ModSounds.boss(this, ModSounds.SLASH);
    }

    private void aimStrike(ServerPlayer p) {
        strikeAxis = p.position().subtract(position()).multiply(1, 0, 1).normalize();
        if (strikeAxis.lengthSqr() < .5) strikeAxis = Vec3.directionFromRotation(0, getYRot());
        face(p);
        if (tier < 3) return;
        var level = (ServerLevel)level();
        for (int i=2; i<=13; i++) {
            var at = position().add(strikeAxis.scale(i)).add(0, .18, 0);
            level.sendParticles(EnvyFx.FLASH, at.x, at.y, at.z, 3, .1, .06, .1, 0);
        }
    }

    private void sweep(List<ServerPlayer> players, boolean slam) {
        ModSounds.boss(this, ModSounds.SLASH);
        Vec3 forward = strikeAxis;
        EnvyFx.ring(this, slam ? 4 : 3.5, slam ? .2 : 1.2, slam ? EnvyFx.RAGE : EnvyFx.JADE, 26);
        if (tier >= 3) {
            for (int i = 2; i <= 13; i++) {
                Vec3 at = position().add(forward.scale(i)).add(0, 1.15, 0);
                ((ServerLevel)level()).sendParticles(EnvyFx.JADE, at.x, at.y, at.z, 6, .19, .65, .19, .06);
            }
        }
        for (var p : players) {
            if (!hasLineOfSight(p)) continue;
            var delta = p.position().subtract(position());
            double dot = forward.dot(delta);
            boolean contact = delta.lengthSqr() <= (slam ? 16 : 13) && (slam || dot > -.25);
            boolean waveHit = tier >= 3 && dot > 0 && dot <= 13 && delta.subtract(forward.scale(dot)).lengthSqr() <= 3.5;
            if (!contact && !waveHit) continue;
            float factor = contact ? (slam ? 1.18f : .84f) : .68f;
            p.hurt(damageSources().mobAttack(this), (float)getAttributeValue(Attributes.ATTACK_DAMAGE)*factor);
        }
    }

    private void retreat() {
        home();
        enter(Action.RITUAL, RITUAL_TICKS);
        wave++;
        int count = Math.min(4, party+1), real = random.nextInt(count);
        var axes = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (int i = 0; i < count; i++) {
            var mirror = GLASS.get().create(level());
            if (mirror == null) { breakRitual(); return; }
            mirror.bind(this, wave, i == real);
            boolean placed = false;
            for (int radius : new int[]{10, 8, 12, 6, 4}) {
                var dest = arena.relative(axes[i], radius).getBottomCenter();
                mirror.moveTo(dest.x, dest.y, dest.z, axes[i].getOpposite().toYRot(), 0);
                if (!level().noCollision(mirror)) continue;
                mirror.getAttribute(Attributes.MAX_HEALTH).setBaseValue(32 + party*10 + tier*5);
                mirror.setHealth(mirror.getMaxHealth());
                placed = level().addFreshEntity(mirror);
                if (placed) break;
            }
            // A rebuilt arena or cancelled spawn must not strand an invulnerable boss.
            if (!placed) { breakRitual(); return; }
            EnvyFx.ring(mirror, 1.1, .1, EnvyFx.ABYSS, 16);
        }
        ModSounds.boss(this, ModSounds.RETREAT);
        tell("mirrors");
    }

    void reflectPlayer(EnvyMirror glass) {
        var players = fighters();
        if (players.isEmpty()) return;
        var p = players.get(echoIndex++ % players.size());
        var echo = ECHO.get().create(level());
        if (echo == null) return;
        echo.bind(this, wave, p);
        var intoArena = position().subtract(glass.position()).multiply(1, 0, 1).normalize();
        echo.setPos(glass.position().add(intoArena.scale(1.4)));
        if (level().noCollision(echo) && level().addFreshEntity(echo)) EnvyFx.arc(glass, echo);
    }

    private void clearMirrors() {
        var area = new AABB(arena).inflate(RADIUS);
        for (var echo : level().getEntitiesOfClass(HostileEcho.class, area, e -> e.master() == this)) echo.discard();
        for (var mirror : level().getEntitiesOfClass(EnvyMirror.class, area, m -> m.master() == this)) {
            EnvyFx.shatter(mirror);
            mirror.discard();
        }
    }

    void breakRitual() {
        if (action() != Action.RITUAL) return;
        clearMirrors();
        specialDelay = 320 - tier*8 - party*8;
        enter(Action.DOWN, 120);
        invulnerableTime = 0;
        tell("broken");
        ModSounds.boss(this, ModSounds.STAGGER);
    }

    private void charge() {
        enter(Action.CHARGE, CHARGE_TICKS);
        strain = 0;
        ModSounds.boss(this, ModSounds.CHARGE);
        warn();
    }

    boolean exposed(Player p) {
        return level().clip(new ClipContext(getEyePosition(), p.getEyePosition(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    private void warn() {
        for (var p : fighters()) {
            boolean hit = exposed(p);
            p.displayClientMessage(Component.translatable(hit ? "boss.sincrown.hide" : "boss.sincrown.safe",
                    remaining/20.0).withStyle(hit ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.AQUA), true);
            if (hit) EnvyFx.ring(p, .76, .12, EnvyFx.RAGE, 10);
        }
    }

    private void stopCharge() {
        var packet = new ClientboundStopSoundPacket(SinCrown.id("boss_collapse_charge"), SoundSource.HOSTILE);
        for (var p : life.getPlayers()) p.connection.send(packet);
    }

    private void interrupt() {
        stopCharge();
        specialDelay = 163 - tier*5 - party*5;
        enter(Action.STUN, 46);
        tell("interrupted");
        EnvyFx.shatter(this);
        ModSounds.boss(this, ModSounds.STAGGER);
    }

    private void collapse(List<ServerPlayer> players) {
        ModSounds.boss(this, ModSounds.COLLAPSE);
        for (int r : new int[]{3, 7, 12, 16}) EnvyFx.ring(this, r, .4, EnvyFx.RAGE, 40);
        for (var p : players) {
            if (!exposed(p)) continue;
            EnvyFx.arc(this, p);
            p.hurt(damageSources().indirectMagic(this, this), (float)getAttributeValue(Attributes.ATTACK_DAMAGE)*1.65f);
        }
        specialDelay = 145 - tier*5 - party*4;
        attackDelay = 22;
        enter(Action.DUEL, 0);
    }

    private void attacking(List<ServerPlayer> players) {
        var target = players.stream().filter(p -> p.getUUID().equals(host)).findFirst().orElse(players.getFirst());
        if (action() == Action.COMBO) {
            // Commit before lunging. The blade wave follows the tell even if the host dodges or disconnects.
            if (remaining == 30 || remaining == 16) aimStrike(target);
            if (remaining == 24 || remaining == 13) {
                if (target.distanceToSqr(this) > 4) {
                    setDeltaMovement(strikeAxis.scale(.55).add(0, remaining == 13 ? .34 : .08, 0));
                    hasImpulse = true;
                }
            }
            if (remaining == 20 || remaining == 7) sweep(players, remaining == 7);
        } else {
            face(target);
            if ((remaining == 20 || remaining == 8) && hasLineOfSight(target)) volley(target);
        }
        if (remaining <= 0) {
            enter(Action.DUEL, 0);
            attackDelay = (phase()==3 ? 25 : 35) - tier*2 - party*2;
        }
    }

    @Override protected void customServerAiStep() {
        if (arena == null) initialize(blockPosition().below());
        var players = fighters();
        updateBars();
        if (players.isEmpty()) {
            getNavigation().stop();
            if (++deserted == 1 && action() == Action.CHARGE) interrupt();
            if (deserted >= 1200) {
                if (action() == Action.RITUAL) clearMirrors();
                discard();
            }
            return;
        }
        deserted = 0;
        if (BossScaling.needsUpdate(this, tier, party, players.size())) {
            scale(players.size());
        }
        if (distanceToSqr(arena.getCenter()) > 19*19 || getY() < arena.getY()-2) home();
        if (phase()==1 && getHealth() <= getMaxHealth()*.65f+.001f) { changePhase(2); return; }
        if (phase()==2 && action()!=Action.RITUAL && getHealth() <= getMaxHealth()*.30f+.001f) {
            changePhase(3);
            if (action() != Action.DOWN) return;
        }
        if (guarded && getAbsorptionAmount() <= 0) {
            guarded = false;
            enter(Action.STUN, 26);
            ModSounds.boss(this, ModSounds.STAGGER);
            EnvyFx.shatter(this);
            return;
        }
        if (remaining > 0) remaining--;
        switch (action()) {
            case ENTRY, DOWN, STUN -> {
                if (remaining == 0) {
                    enter(Action.DUEL, 0);
                    attackDelay = 12;
                }
            }
            case DUEL -> fight(players);
            case COMBO, VOLLEY -> attacking(players);
            case RITUAL -> {
                cast.setProgress(1 - remaining/(float)RITUAL_TICKS);
                if (remaining % 20 == 0) {
                    if (tickCount > 20 && level().getEntitiesOfClass(EnvyMirror.class, new AABB(arena).inflate(16),
                            m -> m.master() == this && m.isTrueMirror() && m.isAlive()).isEmpty()) {
                        breakRitual();
                        return;
                    }
                    heal(Math.min(getMaxHealth()*.008f, Math.max(0, getMaxHealth()*.73f-getHealth())));
                }
                if (remaining == 0) {
                    clearMirrors();
                    specialDelay = 290 - tier*7 - party*6;
                    enter(Action.DUEL, 0);
                    ModSounds.envy(this, ModSounds.BURST);
                }
            }
            case CHARGE -> {
                cast.setProgress(1 - remaining/(float)CHARGE_TICKS);
                if (remaining == 0) collapse(players);
                else if (remaining % 10 == 0) warn();
            }
        }
    }

    private void updateBars() {
        life.setProgress(getHealth()/getMaxHealth());
        life.setColor(phase()==3 ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.GREEN);
        if (tickCount % 5 != 0 && tickCount > 1) return;
        Component title = getDisplayName().copy().withColor(phase()==3 ? 0xC590FF : 0x2AD69F);
        if (guarded) title = title.copy().append(Component.translatable("boss.sincrown.guard",
                (int)Math.ceil(getAbsorptionAmount())).withColor(0xB8FFF0));
        if (action()==Action.DOWN) title = title.copy().append(Component.translatable("boss.sincrown.down", remaining/20.0));
        life.setName(title);
        for (var p : ((ServerLevel)level()).players()) {
            if (p.distanceToSqr(arena.getCenter()) <= RADIUS*RADIUS) {
                life.addPlayer(p);
                cast.addPlayer(p);
            } else untrack(p);
        }
    }

    private void untrack(ServerPlayer p) {
        life.removePlayer(p);
        cast.removePlayer(p);
    }

    @Override public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        untrack(p);
    }

    @Override public void onRemovedFromLevel() {
        life.removeAllPlayers();
        cast.removeAllPlayers();
        super.onRemovedFromLevel();
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (!dead || rewarded || !(level() instanceof ServerLevel level)) return;
        rewarded = true;
        if (action() == Action.CHARGE) stopCharge();
        if (action() == Action.RITUAL) clearMirrors();
        life.removeAllPlayers();
        cast.removeAllPlayers();
        EnvyFx.shatter(this);
        ModSounds.boss(this, ModSounds.DEATH);
        if (contributors.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        var server = level.getServer();
        SinEngine.completeDimension(server, SinType.ENVY, contributors);
        com.sincrown.pride.Pride.realmVictory(server, contributors);
        var world = SinWorldData.get(server);
        for (var id : contributors) {
            world.reserveEnvy(id);
            var player = server.getPlayerList().getPlayer(id);
            if (player == null && level.getPlayerByUUID(id) instanceof ServerPlayer local) player = local;
            if (player != null) claim(player);
        }
        for (var p : fighters()) p.displayClientMessage(Component.translatable("boss.sincrown.victory",
                contributors.size(), world.tier(p)).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.BOLD), false);
    }

    public static void claim(ServerPlayer p) {
        if (!p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        int count = SinWorldData.get(p.server).claimEnvy(p.getUUID());
        if (count <= 0) return;
        var ultimate = SkillTrees.get(SinType.ENVY).get("omniscient_mimicry");
        SinEngine.update(p, data -> data.defeatEnvy().update(SinType.ENVY,
                data.paths().get(SinType.ENVY).grantMimicry(ultimate == null ? 4 : ultimate.slot())));
        Milestones.refresh(p);
        for (int i = 0; i < count; i++) for (var item : List.of(EnvyItems.MARK, EnvyItems.CORE)) {
            var stack = new ItemStack(item.get());
            if (!p.addItem(stack)) {
                var drop = p.drop(stack, false);
                if (drop != null) drop.setTarget(p.getUUID());
            }
        }
        p.displayClientMessage(Component.translatable("boss.sincrown.reward", count).withStyle(ChatFormatting.GOLD), false);
        ModSounds.unlock(p);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation.faceless_mimic.";
        var idle = RawAnimation.begin().thenLoop(prefix+"idle");
        var walk = RawAnimation.begin().thenLoop(prefix+"walk");
        var slash = RawAnimation.begin().thenPlayAndHold(prefix+"slash_combo");
        var retreat = RawAnimation.begin().thenPlayAndHold(prefix+"mirror_retreat");
        var charge = RawAnimation.begin().thenPlayAndHold(prefix+"collapse_charge");
        var down = RawAnimation.begin().thenPlayAndHold(prefix+"staggered");
        controllers.add(new AnimationController<>(this, "body", 2, state -> state.setAndContinue(switch (action()) {
            case ENTRY, RITUAL, VOLLEY -> retreat;
            case COMBO -> slash;
            case CHARGE -> charge;
            case DOWN, STUN -> down;
            case DUEL -> state.isMoving() ? walk : idle;
        })));
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (arena != null) tag.putLong("arena", arena.asLong());
        tag.putInt("party", party);
        tag.putInt("tier", tier);
        tag.putInt("phase", phase());
        tag.putString("action", action().name());
        tag.putInt("remaining", remaining);
        tag.putInt("specialDelay", specialDelay);
        tag.putInt("attackDelay", attackDelay);
        tag.putInt("nextHost", nextHost);
        if (host != null) tag.putUUID("host", host);
        tag.putBoolean("ranged", ranged);
        tag.putBoolean("guarded", guarded);
        tag.putInt("wave", wave);
        tag.putFloat("strain", strain);
        tag.putBoolean("rewarded", rewarded);
        var ids = new ListTag();
        contributors.forEach(id -> ids.add(NbtUtils.createUUID(id)));
        tag.put("contributors", ids);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("arena")) arena = BlockPos.of(tag.getLong("arena"));
        party = Math.clamp(tag.getInt("party"), 1, 4);
        tier = Math.clamp(tag.getInt("tier"), 1, SinWorldData.MAX_TIER);
        entityData.set(PHASE, Math.clamp(tag.getInt("phase"), 1, 3));
        if (tag.contains("action")) enter(Action.valueOf(tag.getString("action")), tag.getInt("remaining"));
        specialDelay = tag.getInt("specialDelay");
        attackDelay = tag.getInt("attackDelay");
        nextHost = tag.getInt("nextHost");
        if (tag.hasUUID("host")) host = tag.getUUID("host");
        ranged = tag.getBoolean("ranged");
        guarded = tag.getBoolean("guarded");
        wave = tag.getInt("wave");
        strain = tag.getFloat("strain");
        rewarded = tag.getBoolean("rewarded");
        contributors.clear();
        for (var id : tag.getList("contributors", Tag.TAG_INT_ARRAY)) contributors.add(NbtUtils.loadUUID(id));
        // Re-telegraph attacks in full; never kill a reconnecting party on its first frame.
        if (action() == Action.CHARGE || action() == Action.COMBO || action() == Action.VOLLEY) {
            if (action() == Action.CHARGE) specialDelay = 25;
            enter(Action.DUEL, 0);
            attackDelay = 15;
        }
    }
}
