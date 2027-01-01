package com.sincrown.fissure;

import static com.sincrown.fissure.BloodFurnaceBehemoth.Action.*;
import static com.sincrown.sin.SinType.WRATH;
import static com.sincrown.registry.ModSounds.*;
import com.sincrown.wrath.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.BlockGetter;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;
import com.sincrown.data.*;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedState;
import com.sincrown.registry.*;
import com.sincrown.sin.SinEngine;
import com.sincrown.skill.SkillTrees;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import com.sincrown.config.BossScaling;
import com.sincrown.config.SinCrownConfig;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import software.bernie.geckolib.animation.*;

public final class BloodFurnaceBehemoth extends PathfinderMob implements Enemy, GeoEntity, WrathEcho {
    public enum Action { ENTRY, HUNT, ANVIL_SMASH, CLAW_IMPALE, SELF_FLAY, UMBILICAL_DRAIN,
        BLOOD_ERUPTION, FERAL_LUNGE, STAGGERED, EXPOSED, BITE }
    public static final double BITE_RADIUS = 5.5;
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(BloodFurnaceBehemoth.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(BloodFurnaceBehemoth.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(BloodFurnaceBehemoth.class, EntityDataSerializers.LONG);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final Set<UUID> links = new HashSet<>();
    private int cycle, slagDrops, brittle, duration = 40;
    private float heartDamage, vulnerability;
    private boolean rewarded;
    private Vec3 axis = Vec3.ZERO, aim = Vec3.ZERO;
    private final ServerBossEvent life = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent cast = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    private final Set<UUID> contributors = new HashSet<>();
    private BlockPos arena;
    private int party = 1, tier = 1, remaining = 40, specialDelay = 65, attackDelay, deserted;

    public BloodFurnaceBehemoth(EntityType<? extends BloodFurnaceBehemoth> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        cast.setVisible(false);
    }

    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 780).add(Attributes.ARMOR, 16)
                .add(Attributes.ARMOR_TOUGHNESS, 12).add(Attributes.MAX_ABSORPTION, 260)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ATTACK_DAMAGE, 15)
                .add(Attributes.MOVEMENT_SPEED, .28).add(Attributes.FOLLOW_RANGE, 48).build();
    }

    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, BloodFurnaceBehemoth::limitDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, BloodFurnaceBehemoth::afterHit);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PHASE, 1);
        b.define(ACTION, ENTRY.ordinal());
        b.define(END, 0L);
    }

    public int phase() { return entityData.get(PHASE); }
    public Action action() { return Action.values()[entityData.get(ACTION)]; }
    public long ticksLeft() { return Math.max(0, entityData.get(END) - level().getGameTime()); }
    public int drainTicks() { return phase() == 3 ? 90 : 120; }
    public Vec3 heart() { return position().add(0, 1.94, 0).add(Vec3.directionFromRotation(0, yBodyRot).scale(.82)); }
    public boolean sheltered(LivingEntity player) {
        return BlockGetter.traverseBlocks(heart(), player.getEyePosition(), level(),
                (world, pos) -> world.getBlockState(pos).is(CinderFissure.PILLAR) ? Boolean.TRUE : null, world -> false);
    }

    @Override public WrathState.Power innatePower() {
        float guard = vulnerable() ? 0 : action() == SELF_FLAY ? .85f : phase() == 3 ? .35f : phase() == 2 ? .2f : 0;
        return new WrathState.Power(.4f * (1 - getHealth()/getMaxHealth()), guard);
    }

    private boolean vulnerable() { return action() == STAGGERED || action() == EXPOSED; }
    private float floor() { return getMaxHealth() * (phase() == 1 ? .65f : phase() == 2 ? .30f : 0); }
    private void bleed(float fraction) { setHealth(Math.max(Math.max(1, floor()), getHealth() - getMaxHealth()*fraction)); }
    private int tempo(int ticks) { return phase() == 3 ? ticks*3/4 : ticks; }
    private float attack() { return (float)getAttributeValue(Attributes.ATTACK_DAMAGE) * (1 + innatePower().attack()); }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (action() == ENTRY || source.getEntity() == this || super.isInvulnerableTo(source));
    }

    void initialize(BlockPos altar) {
        arena = altar.immutable();
        entityData.set(END, level().getGameTime()+remaining);
        scale(fighters().size());
        setHealth(getMaxHealth());
    }

    @Override public double getAttributeValue(Holder<Attribute> attribute) {
        double value = super.getAttributeValue(attribute);
        return attribute.equals(Attributes.MAX_HEALTH) ? SinCrownConfig.bossHealth(this, value) : value;
    }

    private void scale(int count) {
        float previous = getMaxHealth(), ratio = getHealth()/previous;
        party = Math.clamp(count, 1, 4);
        tier = SinWorldData.get(level().getServer()).tier();
        BossScaling.BEHEMOTH.apply(this, tier, party, 1);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(phase()==3 ? .35 : .28);
        heartDamage *= getMaxHealth()/previous;
        setHealth(ratio*getMaxHealth());
    }

    boolean eligible(ServerPlayer p) {
        return arena != null && p.level() == level() && p.isAlive() && !p.isSpectator() && !p.isCreative()
                && !isAlliedTo(p) && p.distanceToSqr(arena.getCenter()) <= 48*48;
    }

    private List<ServerPlayer> fighters() {
        return ((ServerLevel)level()).getPlayers(this::eligible);
    }

    void announce() { tell("entry", tier, party); }
    private void tell(String key, Object... args) {
        var text = Component.translatable("fissure.sincrown."+key, args).withStyle(ChatFormatting.RED);
        for (var p : fighters()) p.displayClientMessage(text, true);
    }

    private void enter(Action next, int ticks) {
        if (action() == UMBILICAL_DRAIN && next != action()) stopCharge();
        if (action() != next) clearLinks();
        entityData.set(ACTION, next.ordinal());
        entityData.set(END, level().getGameTime() + ticks);
        remaining = duration = ticks;
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        updateCast();
    }

    private void updateCast() {
        String key = switch (action()) {
            case SELF_FLAY -> "flay";
            case UMBILICAL_DRAIN -> "drain";
            case EXPOSED -> "exposed";
            default -> null;
        };
        cast.setVisible(key != null);
        if (key == null) return;
        cast.setProgress(Math.clamp(remaining/(float)duration, 0f, 1f));
        cast.setName(Component.translatable("fissure.sincrown."+key, Math.ceil(remaining/2.)/10, links.size()));
    }

    private void updateBars() {
        life.setProgress(Math.clamp(getHealth()/getMaxHealth(),0f,1f));
        life.setColor(phase()==3 ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.YELLOW);
        if (tickCount%5 != 0 && tickCount>1) return;
        var title = getDisplayName().copy();
        if (getAbsorptionAmount()>0) title.append(Component.translatable("boss.sincrown.guard", (int)Math.ceil(getAbsorptionAmount())));
        if (vulnerable()) title.append(Component.translatable("boss.sincrown.down", remaining/20.));
        life.setName(title);
        for (var p : ((ServerLevel)level()).players()) {
            if (p.distanceToSqr(arena.getCenter()) <= 48*48) {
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

    private void cleanup() {
        if (action()==UMBILICAL_DRAIN) stopCharge();
        if (dead || isRemoved() && getRemovalReason().shouldDestroy()) clearLinks();
        life.removeAllPlayers();
        cast.removeAllPlayers();
    }

    @Override public void onRemovedFromLevel() {
        if (level() instanceof ServerLevel) cleanup();
        super.onRemovedFromLevel();
    }

    @Override public void die(DamageSource source) {
        super.die(source);
        if (!dead || rewarded || !(level() instanceof ServerLevel level)) return;
        rewarded = true;
        cleanup();
        moloch(this, MOLOCH_DEATH);
        if (contributors.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        var server = level.getServer();
        SinEngine.completeDimension(server, WRATH, contributors);
        com.sincrown.pride.Pride.realmVictory(server, contributors);
        var world = SinWorldData.get(server);
        for (var id : contributors) {
            world.reserveWrath(id);
            var player = server.getPlayerList().getPlayer(id);
            if (player == null && level.getPlayerByUUID(id) instanceof ServerPlayer local) player = local;
            if (player != null) claim(player);
        }
        for (var p : fighters()) p.displayClientMessage(Component.translatable("fissure.sincrown.victory",
                contributors.size(), world.tier(p)).withStyle(ChatFormatting.RED), true);
    }

    public static void claim(ServerPlayer p) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        int count = SinWorldData.get(p.server).claimWrath(p.getUUID());
        if (count == 0) return;
        var ultimate = SkillTrees.get(WRATH).get(PathProgress.INCARNATE);
        SinEngine.update(p, data -> data.defeatWrath().update(WRATH,
                data.paths().get(WRATH).grantCapstone(PathProgress.INCARNATE, ultimate == null ? 4 : ultimate.slot())));
        for (int i=0; i<count; i++) for (var item : List.of(WrathItems.MARK, WrathItems.CORE)) {
            var stack = new ItemStack(item.get());
            if (!p.addItem(stack)) {
                var drop = p.drop(stack, false);
                if (drop != null) drop.setTarget(p.getUUID());
            }
        }
        Milestones.refresh(p);
        p.displayClientMessage(Component.translatable("fissure.sincrown.reward", count).withStyle(ChatFormatting.RED), false);
        ModSounds.unlock(p);
    }

    private void home() {
        var center = arena.above().getBottomCenter();
        for (int dy=0; dy<=4; dy++) for (int ring=0; ring<=4; ring++) for (int i=0; i<(ring==0 ? 1 : 8); i++) {
            var dest = center.add(ring*Math.cos(Math.PI*i/4), dy, ring*Math.sin(Math.PI*i/4));
            var box = getDimensions(getPose()).makeBoundingBox(dest);
            if (!level().noCollision(this,box) || !level().getWorldBorder().isWithinBounds(box)) continue;
            teleportTo(dest.x, dest.y, dest.z);
            resetFallDistance();
            setDeltaMovement(Vec3.ZERO);
            getNavigation().stop();
            return;
        }
    }

    private void stopCharge() {
        var packet = new ClientboundStopSoundPacket(MOLOCH_UMBILICAL_DRAIN.get().getLocation(), SoundSource.HOSTILE);
        for (var p : life.getPlayers()) p.connection.send(packet);
    }

    // NeoForge Pre runs after armor and before absorption. Shields cannot move the phase floor.
    private static void limitDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof BloodFurnaceBehemoth b) || !(b.level() instanceof ServerLevel)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float factor = b.vulnerable() ? b.vulnerability : 1 - b.innatePower().guard();
        if (b.brittle > 0 && !b.vulnerable()) factor *= 1.2f;
        float amount = event.getNewDamage()*factor;
        if (b.phase() < 3) amount = com.sincrown.sloth.SlothDamage.limit(event, amount, b.floor());
        event.setNewDamage(amount);
    }

    private static void afterHit(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        var target = event.getEntity();
        BloodFurnaceBehemoth b = target instanceof BloodFurnaceBehemoth boss ? boss
                : target instanceof BloodLink link ? link.master() : null;
        if (b == null || !b.eligible(p)) return;
        float damage = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if (damage <= 0) return;
        b.contributors.add(p.getUUID());
        // The entire opened chest is attackable, including the shield being pumped into it.
        if (target == b && b.isAlive() && b.action() == UMBILICAL_DRAIN) {
            b.heartDamage += damage;
            if (b.heartDamage >= b.getMaxHealth()*.12f) b.interrupt();
        }
    }

    public void fracture(ServerPlayer p) {
        if (!isAlive() || !eligible(p) || action() == ENTRY) return;
        if (action() == SELF_FLAY) {
            contributors.add(p.getUUID());
            interrupt();
        } else brittle = 80;
    }

    boolean linked(UUID id) { return links.contains(id); }

    private void clearLinks() {
        if (level() instanceof ServerLevel level) for (var id : links)
            if (level.getEntity(id) instanceof BloodLink link) link.discard();
        links.clear();
    }

    private void spawnLinks(boolean pylons) {
        var level = (ServerLevel)level();
        int count = pylons ? 3 : 2;
        var center = pylons ? arena.getBottomCenter() : position();
        for (int i=0; i<count; i++) {
            var link = (pylons ? FissureMob.PYLON : FissureMob.VESICLE).get().create(level);
            if (link == null) continue;
            link.bind(this, party, tier);
            for (int j=0; j<24; j++) {
                double angle = 2*Math.PI*i/count + (j%2==0 ? 1 : -1)*((j+1)/2)*.12;
                var offset = new Vec3(Math.cos(angle), 0, Math.sin(angle)).scale(pylons ? 11.5 : 3.6);
                link.setPos(center.add(offset).add(0, pylons ? 0 : .3, 0));
                if (!level.noCollision(link) || !level.getWorldBorder().isWithinBounds(link.getBoundingBox())) continue;
                if (level.addFreshEntity(link)) {
                    links.add(link.getUUID());
                    var start = pylons ? link.position() : position().add(0, 3.6, 0);
                    for (int k=0; k<16; k++) {
                        var at = start.lerp(link.getBoundingBox().getCenter(), k/16.);
                        level.sendParticles(ParticleTypes.LAVA, at.x, at.y, at.z, 1, .1, .1, .1, .01);
                    }
                }
                break;
            }
        }
        updateCast();
    }

    void sever(BloodLink link) {
        if (!links.remove(link.getUUID())) return;
        moloch(this, MOLOCH_SEVER);
        if (!link.pylon()) bleed(.02f);
        if (links.isEmpty()) interrupt();
        else updateCast();
    }

    private void interrupt() {
        boolean drain = action() == UMBILICAL_DRAIN;
        if (!drain && action() != SELF_FLAY) return;
        setAbsorptionAmount(0);
        vulnerability = drain ? 1.5f : 1.4f;
        enter(STAGGERED, drain ? 100 : 80);
        invulnerableTime = 0;
        moloch(this, MOLOCH_STAGGER);
        if (drain) {
            bleed(.04f);
            for (var p : fighters()) {
                p.heal(4);
                switch (p.getData(SinData.PLAYER).main().orElse(com.sincrown.sin.SinType.ENVY)) {
                    case GREED -> GreedState.bolster(p, 4, 0);
                    case WRATH -> WrathState.lend(p);
                    default -> EnvyCombat.ward(p, 4);
                }
            }
        } else if (slagDrops < 3) {
            slagDrops++;
            spawnAtLocation(CinderFissure.SLAG.get());
        }
        tell(drain ? "down" : "broken");
    }

    private void special(ServerPlayer target) {
        boolean drain = phase() > 1;
        if (drain) home();
        heartDamage = 0;
        enter(drain ? UMBILICAL_DRAIN : SELF_FLAY, drain ? drainTicks() : 120);
        specialDelay = tempo(340);
        if (!drain) {
            bleed(.04f);
            BoilingBlood.fire((ServerLevel)level(), this, target, attack()*.75f);
        }
        spawnLinks(drain);
        moloch(this, drain ? MOLOCH_UMBILICAL_DRAIN : MOLOCH_SELF_FLAY);
        tell(drain ? "seek_cover" : "split");
    }

    private void pushAway(ServerPlayer player, double strength) {
        player.knockback(strength, getX()-player.getX(), getZ()-player.getZ());
        player.push(0, .3, 0);
        player.hurtMarked = true;
    }

    private void erupt(List<ServerPlayer> players) {
        enter(BLOOD_ERUPTION, tempo(20));
        moloch(this, MOLOCH_BLOOD_ERUPTION);
        for (var p : players) if (!sheltered(p)) {
            p.hurt(damageSources().mobAttack(this), attack()*2.2f);
            pushAway(p, 1.7);
        }
    }

    private void bite(List<ServerPlayer> players) {
        enter(BITE, tempo(16));
        moloch(this, MOLOCH_BITE);
        for (var p : players) {
            var d = p.position().subtract(position());
            if (Math.abs(d.y) > 4 || d.horizontalDistanceSqr() > BITE_RADIUS*BITE_RADIUS) continue;
            if (p.hurt(damageSources().mobAttack(this), attack()*1.7f)) {
                heal(getMaxHealth()*.04f);
                setAbsorptionAmount(getAbsorptionAmount()+32);
                pushAway(p, 1.4);
            }
        }
    }
    private void hunt(ServerPlayer p) {
        lookAt(p, 180, 75);
        setYBodyRot(getYRot());
        if (specialDelay <= 0) { special(p); return; }
        if (distanceToSqr(p) > 12 && (tickCount%6 == 0 || getNavigation().isDone())) getNavigation().moveTo(p, 1.1);
        if (--attackDelay > 0) return;
        aim = p.position();
        axis = aim.subtract(position()).multiply(1,0,1).normalize();
        int move = cycle++ % (phase() == 1 ? 2 : 3);
        if (move == 2) enter(FERAL_LUNGE, phase() == 3 ? 45 : 40);
        else if (move == 1 || distanceToSqr(p) > 36) enter(CLAW_IMPALE, tempo(28));
        else enter(ANVIL_SMASH, tempo(36));
    }

    private void smash(List<ServerPlayer> players, int t) {
        boolean slam = t == tempo(24);
        if (t%3 == 0 || slam) for (int i=1; i<=10; i++) {
            var at = position().add(axis.scale(.5*i));
            ((ServerLevel)level()).sendParticles(ParticleTypes.FLAME, at.x, at.y+.12, at.z,
                    slam ? 10 : 1, .14, slam ? .52 : .04, .14, .02);
        }
        if (!slam && t != tempo(10)) return;
        if (slam) moloch(this, MOLOCH_ANVIL_SMASH);
        for (var p : players) {
            var d = p.position().subtract(position());
            if (Math.abs(d.y) > 3 || !hasLineOfSight(p)) continue;
            double along = d.dot(axis);
            if (slam ? along >= 0 && along <= 5 && d.horizontalDistanceSqr()-along*along <= 1.1
                    : along >= 0 && d.horizontalDistanceSqr() <= 16) {
                p.hurt(damageSources().mobAttack(this), attack()*(slam ? 1.5f : .8f));
                if (slam) p.igniteForSeconds(3);
            }
        }
    }

    private void impale(List<ServerPlayer> players, int t) {
        int strike = tempo(20);
        if (t > strike || t%3 != 1 && t != strike) return;
        var level = (ServerLevel)level();
        for (int i=-1; i<=1; i++) {
            var at = aim.add(axis.yRot(1.5708f).scale(i*1.35));
            level.sendParticles(ParticleTypes.FLAME, at.x, at.y+.05, at.z, 7,.25,.04,.25,.01);
            if (t != strike) continue;
            for (int h=0; h<10; h++) level.sendParticles(ParticleTypes.CRIMSON_SPORE, at.x, at.y+.25*h, at.z,
                    7,.22-.02*h,.12,.22-.02*h,.01);
            for (var p : players) if (p.position().distanceToSqr(at) < 1.25) {
                p.hurt(damageSources().mobAttack(this), attack()*1.25f);
                p.push(0,.65,0);
                p.hurtMarked = true;
            }
        }
        if (t == strike) moloch(this, MOLOCH_SEVER);
    }

    private void pounce(List<ServerPlayer> players, ServerPlayer target, int t) {
        int interval = tempo(20);
        int step = (t-1)%interval;
        if (step == 0) {
            if (t == 1 || phase() == 3) axis = target.position().subtract(position()).multiply(1,0,1).normalize();
            else axis = axis.reverse();
            if (phase() == 3) bleed(.01f);
            setYRot((float)Math.toDegrees(Math.atan2(-axis.x, axis.z)));
            setYBodyRot(getYRot());
        }
        if (step < tempo(12)) {
            var velocity = axis.scale(phase() == 3 ? .78 : .58);
            if (position().add(velocity).distanceToSqr(arena.getCenter()) < 14*14)
                setDeltaMovement(velocity.add(0, step == 0 ? .27 : getDeltaMovement().y, 0));
            ((ServerLevel)level()).sendParticles(ParticleTypes.FLAME, getX(), getY()+.7, getZ(), 12, 1,.5,1,.04);
        }
        if (step == interval-1) {
            moloch(this, MOLOCH_ANVIL_SMASH);
            for (var p : players) if (p.distanceToSqr(this) < 3.8*3.8 && hasLineOfSight(p))
                p.hurt(damageSources().mobAttack(this), attack());
        }
        if (remaining > 0) return;
        if (phase() == 3) {
            vulnerability = 1.6f;
            enter(EXPOSED, 50);
            invulnerableTime = 0;
            tell("open");
        } else recover();
    }

    private void recover() {
        enter(HUNT, 0);
        attackDelay = tempo(32);
    }

    private void transition(List<ServerPlayer> players) {
        entityData.set(PHASE, phase()+1);
        setAbsorptionAmount(0);
        scale(party);
        for (var p : players) if (distanceToSqr(p) <= 64) pushAway(p, 1.6);
        if (phase() == 3) {
            cycle = 2;
            moloch(this, MOLOCH_SEVER);
            tell("rage");
        }
        // A threshold hit can also break the heart. Honour the entire earned stun.
        if (action() != STAGGERED) recover();
        specialDelay = phase() == 2 ? 0 : 135;
    }

    @Override protected void customServerAiStep() {
        if (arena == null) initialize(blockPosition().below());
        if (distanceToSqr(arena.getCenter()) > 19*19 || getY() < arena.getY()-2) home();
        var players = fighters();
        updateBars();
        if (players.isEmpty()) {
            getNavigation().stop();
            if (deserted == 0 && action()==UMBILICAL_DRAIN) stopCharge();
            deserted = 1;
            return;
        }
        if (deserted > 0) entityData.set(END, level().getGameTime()+remaining-1);
        deserted = 0;
        if (BossScaling.needsUpdate(this, tier, party, players.size())) {
            scale(players.size());
        }
        if (brittle > 0) brittle--;
        if (action() != UMBILICAL_DRAIN && tickCount%tempo(20) == 0)
            playSound(net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, .46f, phase()==3 ? .92f : .69f);
        if (phase() < 3 && getHealth() <= floor()+.001f) transition(players);
        var nearest = players.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElseThrow();
        if (remaining > 0) remaining--;
        if (specialDelay > 0 && action()!=ENTRY) specialDelay--;
        int elapsed = duration-remaining;
        switch (action()) {
            case HUNT -> hunt(nearest);
            case SELF_FLAY -> {
                if (remaining == 0) {
                    setAbsorptionAmount(getAbsorptionAmount()+links.size()*36);
                    for (var p : players) if (distanceToSqr(p) < 36) pushAway(p, 2);
                    recover();
                } else if (remaining%30 == 0) BoilingBlood.fire((ServerLevel)level(), this, nearest, attack()*.75f);
            }
            case UMBILICAL_DRAIN -> {
                if (remaining == 0) erupt(players);
                else if (elapsed%tempo(20) == 0) setAbsorptionAmount(getAbsorptionAmount() + links.size()*7);
            }
            case EXPOSED -> { if (remaining == 0) bite(players); }
            case FERAL_LUNGE -> pounce(players, nearest, elapsed);
            default -> {
                if (action() == ANVIL_SMASH) smash(players, elapsed);
                if (action() == CLAW_IMPALE) impale(players, elapsed);
                if (remaining == 0) recover();
            }
        }
        updateCast();
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation.blood_furnace_behemoth.";
        var idle = RawAnimation.begin().thenLoop(prefix+"idle");
        var crawl = RawAnimation.begin().thenLoop(prefix+"crawl");
        var moves = new EnumMap<Action, RawAnimation>(Action.class);
        for (var move : Action.values()) {
            var name = switch (move) {
                case EXPOSED -> "staggered";
                case BITE -> "blood_eruption";
                case ENTRY, HUNT -> "idle";
                default -> move.name().toLowerCase(Locale.ROOT);
            };
            moves.put(move, RawAnimation.begin().thenPlayAndHold(prefix+name));
        }
        controllers.add(new AnimationController<>(this, "body", 0, state -> {
            state.getController().setAnimationSpeed(phase() == 3 ? 4./3 : 1);
            return state.setAndContinue(action() == HUNT || action() == ENTRY ? state.isMoving() ? crawl : idle : moves.get(action()));
        }));
    }

    private static void writeIds(CompoundTag tag, String name, Set<UUID> ids) {
        var list = new ListTag();
        ids.forEach(id -> list.add(NbtUtils.createUUID(id)));
        tag.put(name, list);
    }

    private static void readIds(CompoundTag tag, String name, Set<UUID> ids) {
        ids.clear();
        for (var id : tag.getList(name, Tag.TAG_INT_ARRAY)) ids.add(NbtUtils.loadUUID(id));
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (arena != null) tag.putLong("arena", arena.asLong());
        tag.putString("action", action().name());
        tag.putInt("phase", phase());
        tag.putInt("party", party);
        tag.putInt("tier", tier);
        tag.putInt("duration", duration);
        tag.putInt("remaining", remaining);
        tag.putInt("attackDelay", attackDelay);
        tag.putInt("specialDelay", specialDelay);
        tag.putInt("cycle", cycle);
        tag.putInt("deserted", deserted);
        tag.putInt("brittle", brittle);
        tag.putInt("slagDrops", slagDrops);
        tag.putFloat("heartDamage", heartDamage);
        tag.putFloat("vulnerability", vulnerability);
        tag.putBoolean("rewarded", rewarded);
        tag.putDouble("axisX", axis.x);
        tag.putDouble("axisZ", axis.z);
        tag.putDouble("aimX", aim.x);
        tag.putDouble("aimY", aim.y);
        tag.putDouble("aimZ", aim.z);
        writeIds(tag, "links", links);
        writeIds(tag, "contributors", contributors);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("arena")) arena = BlockPos.of(tag.getLong("arena"));
        entityData.set(PHASE, Math.clamp(tag.getInt("phase"), 1, 3));
        party = Math.clamp(tag.getInt("party"), 1, 4);
        tier = Math.clamp(tag.getInt("tier"), 1, SinWorldData.MAX_TIER);
        duration = Math.clamp(tag.getInt("duration"), 1, 120);
        remaining = Math.clamp(tag.getInt("remaining"), 0, duration);
        attackDelay = tag.getInt("attackDelay");
        specialDelay = tag.getInt("specialDelay");
        cycle = tag.getInt("cycle");
        deserted = tag.getInt("deserted");
        brittle = tag.getInt("brittle");
        slagDrops = tag.getInt("slagDrops");
        heartDamage = tag.getFloat("heartDamage");
        vulnerability = tag.getFloat("vulnerability");
        rewarded = tag.getBoolean("rewarded");
        axis = new Vec3(tag.getDouble("axisX"), 0, tag.getDouble("axisZ"));
        aim = new Vec3(tag.getDouble("aimX"), tag.getDouble("aimY"), tag.getDouble("aimZ"));
        readIds(tag, "links", links);
        readIds(tag, "contributors", contributors);
        Action saved;
        try { saved = Action.valueOf(tag.getString("action")); }
        catch (IllegalArgumentException ex) { saved = HUNT; }
        // Do not re-enter: no repeated self damage, fresh pylons, teleports or extended windows.
        entityData.set(ACTION, saved.ordinal());
        entityData.set(END, level().getGameTime()+remaining);
        updateCast();
    }
}
