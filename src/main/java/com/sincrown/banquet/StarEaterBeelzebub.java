package com.sincrown.banquet;

import static com.sincrown.banquet.StarEaterBeelzebub.Action.*;
import static com.sincrown.banquet.StarEaterBeelzebub.Action.STAGGER;
import static com.sincrown.sin.SinType.GLUTTONY;
import static com.sincrown.registry.ModSounds.*;
import com.sincrown.gluttony.GluttonyEcho;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.BlockGetter;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.util.GeckoLibUtil;
import com.sincrown.data.*;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.*;
import com.sincrown.sin.SinEngine;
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

public final class StarEaterBeelzebub extends PathfinderMob implements Enemy, GeoEntity, GluttonyEcho {
    public enum Action { ENTRY, HUNT, BITE_SWEEP, ACID_SLAM, VACUUM_FEAST, GASTRIC_BOIL,
        ERUPTION, STAR_LUNGE, STAGGER, EXPOSED_MAW, BITE }
    public static final double BITE_RADIUS = 5.5;
    public static final double SWEEP_COS = .4, SLAM_RADIUS = 3, LUNGE_RADIUS = 3.8;
    public static final int MAW_TICKS = 50;
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(StarEaterBeelzebub.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(StarEaterBeelzebub.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(StarEaterBeelzebub.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<BlockPos> ANCHOR = SynchedEntityData.defineId(StarEaterBeelzebub.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<org.joml.Vector3f> OFFSET = SynchedEntityData.defineId(StarEaterBeelzebub.class, EntityDataSerializers.VECTOR3);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final Set<UUID> links = new HashSet<>();
    private int cycle, chitinDrops, duration = 40;
    private float boilDamage, vulnerability;
    private boolean rewarded;
    private Vec3 axis = Vec3.ZERO, aim = Vec3.ZERO;
    private final ServerBossEvent life = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent cast = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    private final Set<UUID> contributors = new HashSet<>();
    private BlockPos arena;
    private int party = 1, tier = 1, remaining = 40, specialDelay = 65, attackDelay, deserted;

    public StarEaterBeelzebub(EntityType<? extends StarEaterBeelzebub> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        cast.setVisible(false);
    }

    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 280).add(Attributes.ARMOR, 16)
                .add(Attributes.ARMOR_TOUGHNESS, 12).add(Attributes.MAX_ABSORPTION, 260)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ATTACK_DAMAGE, 15)
                .add(Attributes.MOVEMENT_SPEED, .28).add(Attributes.FOLLOW_RANGE, 48).build();
    }

    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, StarEaterBeelzebub::limitDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, StarEaterBeelzebub::afterHit);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PHASE, 1);
        b.define(ACTION, ENTRY.ordinal());
        b.define(END, 0L);
        b.define(ANCHOR, BlockPos.ZERO);
        b.define(OFFSET, new org.joml.Vector3f());
    }

    public int phase() { return entityData.get(PHASE); }
    public Action action() { return Action.values()[entityData.get(ACTION)]; }
    // A negative deadline freezes the client clock without sending an update every tick.
    public long ticksLeft() {
        long end = entityData.get(END);
        return end < 0 ? -end : Math.max(0, end - level().getGameTime());
    }
    // Send a unit direction for a sweep, or a block plus fractional offset for a locked landing.
    // Splitting world coordinates preserves sub-block precision far from spawn.
    private void syncWarning() {
        if (action() == BITE_SWEEP) entityData.set(OFFSET, axis.toVector3f());
        else if (action() == ACID_SLAM || action() == STAR_LUNGE) {
            var block = BlockPos.containing(aim);
            entityData.set(ANCHOR, block);
            entityData.set(OFFSET, aim.subtract(Vec3.atLowerCornerOf(block)).toVector3f());
        }
    }
    public Vec3 warningVector() {
        var v = new Vec3(entityData.get(OFFSET));
        return action() == BITE_SWEEP ? v.normalize() : Vec3.atLowerCornerOf(entityData.get(ANCHOR)).add(v);
    }
    public int impactTicks() { return tempo(20); }
    public int windupTicks() { return tempo(8); }
    public int recoveryTicks() { return tempo(action() == BITE_SWEEP ? 36 : 28) - impactTicks(); }
    private int boilTicks() { return phase() == 3 ? 90 : 120; }
    public Vec3 maw() { return position().add(0, 2.18, 0).add(Vec3.directionFromRotation(0, yBodyRot).scale(1.1)); }
    public boolean sheltered(LivingEntity player) {
        return BlockGetter.traverseBlocks(maw(), player.getEyePosition(), level(),
                (world, pos) -> world.getBlockState(pos).is(RotBanquet.PILLAR) ? Boolean.TRUE : null, world -> false);
    }

    @Override public FeastPower innateFeast() {
        return new FeastPower(4 + phase()*2, 32, 8, 1.6f);
    }

    private float damageFactor() {
        if (vulnerable()) return vulnerability;
        if (action() == GASTRIC_BOIL) return .35f;
        return phase() == 3 ? .65f : phase() == 2 ? .8f : 1;
    }

    boolean nearAltar(BlockPos pos) {
        return distanceToSqr(pos.getCenter()) <= 48*48 || arena != null && arena.distSqr(pos) <= 48*48;
    }

    int flightTicks() { return deserted == 0 && action() == VACUUM_FEAST ? remaining : 0; }

    private boolean vulnerable() { return action() == STAGGER || action() == EXPOSED_MAW; }
    private float floor() { return getMaxHealth() * (phase() == 1 ? .65f : phase() == 2 ? .30f : 0); }
    private int tempo(int ticks) { return phase() == 3 ? ticks*3/4 : ticks; }
    private float attack() { return (float)getAttributeValue(Attributes.ATTACK_DAMAGE); }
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
        tier = SinWorldData.get(((ServerLevel)level()).getServer()).tier();
        scale(fighters().size());
        setHealth(getMaxHealth());
    }

    @Override public double getAttributeValue(Holder<Attribute> attribute) {
        double value = super.getAttributeValue(attribute);
        return attribute.equals(Attributes.MAX_HEALTH) ? SinCrownConfig.bossHealth(this, value) : value;
    }

    private void scale(int count) {
        float previous = getMaxHealth();
        float ratio = getHealth()/previous;
        party = Math.clamp(count, 1, 4);
        double hp = 280 * (1 + .50*(party-1)) * (1 + .095*(tier-1));
        SinCrownConfig.scaleBoss(this, hp,
                (15+1.0*(party-1))*(1+.12*(tier-1)));
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(phase()==3 ? .35 : .28);
        boilDamage *= getMaxHealth()/previous;
        setHealth(ratio*getMaxHealth());
    }

    boolean eligible(ServerPlayer p) {
        return arena != null && p.level() == level() && p.isAlive() && !p.isSpectator() && !p.isCreative()
                && !isAlliedTo(p) && p.distanceToSqr(arena.getCenter()) <= 48*48;
    }

    private List<ServerPlayer> fighters() {
        return ((ServerLevel)level()).getPlayers(this::eligible);
    }

    void announce() {
        var entry = Component.translatable("banquet.sincrown.entry", tier, party).withStyle(ChatFormatting.GOLD);
        for (var p : ((ServerLevel)level()).players())
            if (p.distanceToSqr(arena.getCenter()) <= 48*48) p.displayClientMessage(entry, true);
    }
    private void tell(String key, Object... args) {
        var text = Component.translatable("banquet.sincrown."+key, args).withStyle(ChatFormatting.RED);
        for (var p : fighters()) p.displayClientMessage(text, true);
    }

    private void enter(Action next, int ticks) {
        if (action() != next) {
            stopCharge();
            clearLinks();
        }
        entityData.set(ACTION, next.ordinal());
        entityData.set(END, level().getGameTime() + ticks);
        remaining = duration = ticks;
        syncWarning();
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        updateCast();
    }

    private void updateCast() {
        String key = switch (action()) {
            case VACUUM_FEAST -> "vacuum";
            case GASTRIC_BOIL -> "boil";
            case EXPOSED_MAW -> "exposed";
            default -> null;
        };
        if (key == null || links.isEmpty() && action() != EXPOSED_MAW) {
            cast.setVisible(false);
            return;
        }
        cast.setColor(action() == GASTRIC_BOIL ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.YELLOW);
        cast.setProgress(Math.clamp(remaining/(float)Math.max(1,duration), 0f, 1f));
        cast.setName(Component.translatable("banquet.sincrown."+key, Math.ceil(remaining/2.)/10, links.size()));
        cast.setVisible(true);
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
        stopCharge();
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
        beelzebub(this, BEELZEBUB_DEATH);
        if (contributors.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        var server = level.getServer();
        SinEngine.completeDimension(server, GLUTTONY, contributors);
        com.sincrown.pride.Pride.realmVictory(server, contributors);
        var world = SinWorldData.get(server);
        for (var id : contributors) {
            world.reserveGluttony(id);
            var player = server.getPlayerList().getPlayer(id);
            if (player == null && level.getPlayerByUUID(id) instanceof ServerPlayer local) player = local;
            if (player != null) claim(player);
        }
        tell("victory", contributors.size(), world.tier());
    }

    public static void claim(ServerPlayer p) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        int count = SinWorldData.get(p.server).claimGluttony(p.getUUID());
        if (count == 0) return;
        SinEngine.update(p, data -> data.defeatGluttony().update(GLUTTONY,
                data.paths().get(GLUTTONY).grantCapstone(PathProgress.ECLIPSE_MAW, 4)));
        for (int i=0; i<count; i++) for (var item : List.of(GluttonyItems.MARK, GluttonyItems.CORE)) {
            var stack = new ItemStack(item.get());
            if (!p.addItem(stack)) {
                var drop = p.drop(stack, false);
                if (drop != null) drop.setTarget(p.getUUID());
            }
        }
        Milestones.refresh(p);
        p.displayClientMessage(Component.translatable("banquet.sincrown.reward", count).withStyle(ChatFormatting.RED), false);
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
        if (action()!=GASTRIC_BOIL && action()!=VACUUM_FEAST) return;
        var sound = action()==GASTRIC_BOIL ? BEELZEBUB_GASTRIC_BOIL : BEELZEBUB_VACUUM_FEAST;
        var packet = new ClientboundStopSoundPacket(sound.get().getLocation(), SoundSource.HOSTILE);
        for (var p : life.getPlayers()) p.connection.send(packet);
    }

    // NeoForge Pre runs after armor and before absorption. Shields cannot move the phase floor.
    private static void limitDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof StarEaterBeelzebub b) || !(b.level() instanceof ServerLevel)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float factor = b.damageFactor();
        float amount = event.getNewDamage()*factor;
        if (b.phase() < 3) amount = com.sincrown.sloth.SlothDamage.limit(event, amount, b.floor());
        event.setNewDamage(amount);
    }

    private static void afterHit(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) return;
        var target = event.getEntity();
        StarEaterBeelzebub b = target instanceof StarEaterBeelzebub boss ? boss
                : target instanceof BanquetLink link ? link.master() : null;
        if (b == null || !b.eligible(p)) return;
        float damage = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if (damage <= 0) return;
        b.contributors.add(p.getUUID());
        // Only post-mitigation damage counts, including the portion absorbed by shields.
        if (target == b && b.isAlive() && b.action() == GASTRIC_BOIL) {
            b.boilDamage += damage;
            if (b.boilDamage >= b.getMaxHealth()*.12f) b.interrupt();
        }
    }

    void intercept(ServerPlayer p) {
        if (!eligible(p) || action() != VACUUM_FEAST) return;
        var level = (ServerLevel)level();
        for (var id : List.copyOf(links))
            if (level.getEntity(id) instanceof BanquetLink link) link.shatter(p);
    }

    boolean linked(UUID id) { return links.contains(id); }

    private void clearLinks() {
        if (level() instanceof ServerLevel level) for (var id : links)
            if (level.getEntity(id) instanceof BanquetLink link) link.discard();
        links.clear();
    }

    private void spawnLinks(boolean glands) {
        var level = (ServerLevel)level();
        int count = glands ? 3 : 2;
        var center = arena.getBottomCenter();
        for (int i=0; i<count; i++) {
            var link = (glands ? BanquetMob.GLAND : BanquetMob.MORSEL).get().create(level);
            if (link == null) continue;
            link.bind(this, party, tier);
            for (int j=0; j<36; j++) {
                double angle = 2*Math.PI*i/count + (j%2==0 ? 1 : -1)*((j%12+1)/2)*.12;
                double radius = (glands ? 9.5 : 12) - 2*(j/12);
                link.setPos(center.add(radius*Math.cos(angle), glands ? 0 : 1.65, radius*Math.sin(angle)));
                if (!level.noCollision(link) || !level.getWorldBorder().isWithinBounds(link.getBoundingBox())) continue;
                if (level.addFreshEntity(link)) links.add(link.getUUID());
                break;
            }
        }
        // A blocked spawn must not leave an impossible objective or grant a free drop.
        if (links.size() != count) recover();
        updateCast();
    }

    void sever(BanquetLink link) {
        if (!links.remove(link.getUUID())) return;
        if (links.isEmpty()) interrupt();
        else updateCast();
    }

    private void interrupt() {
        boolean boil = action() == GASTRIC_BOIL;
        if (!boil && action() != VACUUM_FEAST) return;
        setAbsorptionAmount(0);
        vulnerability = boil ? 1.5f : 1.4f;
        enter(STAGGER, boil ? 100 : 80);
        invulnerableTime = 0;
        beelzebub(this, BEELZEBUB_STAGGER);
        if (boil) {
            beelzebub(this, BEELZEBUB_REGURGITATE);
            ((ServerLevel)level()).sendParticles(ParticleTypes.END_ROD, maw().x, maw().y, maw().z, 64, .4,.4,.4,.23);
            for (var p : fighters()) {
                p.heal(6);
                p.getFoodData().eat(6, .6f);
                EnvyCombat.ward(p, 6);
            }
        } else if (chitinDrops < 3) {
            chitinDrops++;
            spawnAtLocation(RotBanquet.CHITIN.get());
        }
        tell(boil ? "down" : "broken");
    }

    private void special() {
        boolean boil = phase() > 1;
        home();
        boilDamage = 0;
        enter(boil ? GASTRIC_BOIL : VACUUM_FEAST, boil ? boilTicks() : 120);
        specialDelay = tempo(340);
        spawnLinks(boil);
        if (action() == HUNT) return;
        beelzebub(this, boil ? BEELZEBUB_GASTRIC_BOIL : BEELZEBUB_VACUUM_FEAST);
        tell(boil ? "seek_cover" : "split");
    }

    private void inhale(List<ServerPlayer> players) {
        if (remaining == 0) {
            heal(getMaxHealth()*.06f*links.size());
            setAbsorptionAmount(getAbsorptionAmount()+links.size()*18);
            beelzebub(this, BEELZEBUB_BITE);
            for (var p : players) if (distanceToSqr(p) < 64) pushAway(p, 2);
            recover();
            return;
        }
        for (var p : players) if (!sheltered(p) && distanceToSqr(p)>4) {
            var pull = position().subtract(p.position()).multiply(1,0,1).normalize().scale(.16);
            p.push(pull.x, 0, pull.z);
            p.hurtMarked = true;
        }
    }

    private void pushAway(ServerPlayer player, double strength) {
        player.knockback(strength, getX()-player.getX(), getZ()-player.getZ());
        player.push(0, .3, 0);
        player.hurtMarked = true;
    }

    private void erupt(List<ServerPlayer> players) {
        enter(ERUPTION, tempo(20));
        beelzebub(this, BEELZEBUB_BITE);
        for (var p : players) if (!sheltered(p)) {
            p.hurt(damageSources().mobAttack(this), attack()*2.2f);
            pushAway(p, 1.7);
        }
    }

    private void bite(List<ServerPlayer> players) {
        enter(BITE, tempo(16));
        beelzebub(this, BEELZEBUB_BITE);
        for (var p : players) {
            var d = p.position().subtract(position());
            if (Math.abs(d.y) > 4 || d.horizontalDistanceSqr() > BITE_RADIUS*BITE_RADIUS) continue;
            if (p.hurt(damageSources().mobAttack(this), attack()*1.7f)) {
                heal(getMaxHealth()*.12f);
                var food = p.getFoodData();
                food.setFoodLevel(Math.max(0, food.getFoodLevel()-10));
                food.setSaturation(Math.min(food.getSaturationLevel(), food.getFoodLevel()));
                setAbsorptionAmount(getAbsorptionAmount()+32);
                pushAway(p, 1.4);
            }
        }
    }

    private void hunt(ServerPlayer p) {
        lookAt(p, 180, 75);
        setYBodyRot(getYRot());
        if (specialDelay <= 0) { special(); return; }
        if (distanceToSqr(p) > 12 && (tickCount%6 == 0 || getNavigation().isDone())) getNavigation().moveTo(p, 1.1);
        if (--attackDelay > 0) return;
        aim = p.position();
        axis = aim.subtract(position()).multiply(1,0,1).normalize();
        if (axis.lengthSqr() == 0) axis = Vec3.directionFromRotation(0, getYRot());
        int move = cycle++ % (phase() == 1 ? 2 : 3);
        if (move == 2) {
            lockLunge();
            enter(STAR_LUNGE, phase() == 3 ? 45 : 40);
        }
        else if (move == 1 || distanceToSqr(p) > 36) enter(ACID_SLAM, tempo(28));
        else enter(BITE_SWEEP, tempo(36));
    }

    private void sweep(List<ServerPlayer> players, int t) {
        if (t != impactTicks()) return;
        var level = (ServerLevel)level();
        beelzebub(this, BEELZEBUB_BITE_SWEEP);
        for (var p : players) {
            var d = p.position().subtract(position());
            if (Math.abs(d.y)>3 || d.horizontalDistanceSqr()>BITE_RADIUS*BITE_RADIUS || !hasLineOfSight(p)) continue;
            if (d.dot(axis) >= SWEEP_COS*d.horizontalDistance()) p.hurt(damageSources().mobAttack(this), attack()*1.25f);
        }
        for (int i=-1; i<=1; i++) AmberAcid.pool(level, this, position().add(axis.yRot(i*.72f).scale(3.6)), attack());
    }

    private void slam(List<ServerPlayer> players, int t) {
        if (t != impactTicks()) return;
        beelzebub(this, BEELZEBUB_BITE);
        for (var p : players) if (p.position().distanceToSqr(aim)<=SLAM_RADIUS*SLAM_RADIUS) {
            p.hurt(damageSources().mobAttack(this), attack()*1.4f);
            p.push(0,.64,0);
            p.hurtMarked = true;
        }
    }

    private double lungeSpeed() { return phase() == 3 ? .78 : .58; }

    private void lockLunge() {
        setYRot((float)Math.toDegrees(Math.atan2(-axis.x, axis.z)));
        setYBodyRot(getYRot());
        aim = position();
        for (int i = 0; i < impactTicks() - windupTicks() - 1; i++) {
            var next = aim.add(axis.scale(lungeSpeed()));
            if (next.distanceToSqr(arena.getCenter()) >= 14*14
                    || !level().noCollision(this, getBoundingBox().move(next.subtract(position())))) break;
            aim = next;
        }
    }

    private void pounce(List<ServerPlayer> players, ServerPlayer target, int t) {
        int interval = impactTicks();
        int step = (t-1)%interval;
        if (step == 0 && t > 1) {
            var toward = target.position().subtract(position()).multiply(1,0,1).normalize();
            axis = phase() == 3 && toward.lengthSqr() > 0 ? toward : axis.reverse();
            lockLunge();
            syncWarning();
        }
        // Reserve the last tick for damage at the actual landing, after movement has resolved.
        double travel = step >= windupTicks() && step < interval-1
                ? Math.clamp(aim.subtract(position()).dot(axis), 0, lungeSpeed()) : 0;
        double vertical = step == windupTicks() && travel > 0 ? .27 : getDeltaMovement().y;
        setDeltaMovement(axis.scale(travel).add(0, vertical, 0));
        if (step == interval-1) {
            beelzebub(this, BEELZEBUB_BITE_SWEEP);
            for (var p : players) if (p.distanceToSqr(this) < LUNGE_RADIUS*LUNGE_RADIUS && hasLineOfSight(p))
                p.hurt(damageSources().mobAttack(this), attack());
        }
        if (remaining > 0) return;
        if (phase() == 3) {
            vulnerability = 1.6f;
            enter(EXPOSED_MAW, MAW_TICKS);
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
            beelzebub(this, BEELZEBUB_RAGE);
            tell("rage");
        }
        // A threshold hit can also interrupt digestion. Honour the entire earned stun.
        if (action() != STAGGER) recover();
        specialDelay = phase() == 2 ? 0 : 135;
    }

    @Override protected void customServerAiStep() {
        if (arena == null) initialize(blockPosition().below());
        var players = fighters();
        updateBars();
        if (players.isEmpty()) {
            getNavigation().stop();
            if (deserted == 0) {
                stopCharge();
                entityData.set(END, -(long)remaining);
            }
            setDeltaMovement(Vec3.ZERO);
            deserted = 1;
            return;
        }
        if (distanceToSqr(arena.getCenter()) > 19*19 || getY() < arena.getY()-2) home();
        if (deserted > 0) entityData.set(END, level().getGameTime()+Math.max(0, remaining-1));
        deserted = 0;
        int worldTier = SinWorldData.get(((ServerLevel)level()).getServer()).tier();
        if (party != Math.min(4, players.size()) || worldTier != tier) {
            tier = worldTier;
            scale(players.size());
        }
        if (tickCount%tempo(20) == 0)
            playSound(net.minecraft.sounds.SoundEvents.WARDEN_HEARTBEAT, .46f, phase()==3 ? .92f : .69f);
        if (phase() < 3 && getHealth() <= floor()+.001f) transition(players);
        var nearest = players.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElseThrow();
        if (remaining > 0) remaining--;
        if (specialDelay > 0 && action()!=ENTRY) specialDelay--;
        int elapsed = duration-remaining;
        switch (action()) {
            case HUNT -> hunt(nearest);
            case VACUUM_FEAST -> inhale(players);
            case GASTRIC_BOIL -> { if (remaining == 0) erupt(players); }
            case EXPOSED_MAW -> { if (remaining == 0) bite(players); }
            case STAR_LUNGE -> pounce(players, nearest, elapsed);
            default -> {
                if (action() == BITE_SWEEP) sweep(players, elapsed);
                if (action() == ACID_SLAM) slam(players, elapsed);
                if (remaining == 0) recover();
            }
        }
        updateCast();
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation.star_eater_beelzebub.";
        var idle = RawAnimation.begin().thenLoop(prefix+"idle");
        var walk = RawAnimation.begin().thenLoop(prefix+"walk");
        var moves = new EnumMap<Action, RawAnimation>(Action.class);
        for (var move : Action.values()) {
            var name = switch (move) {
                case BITE, ERUPTION -> "bite_sweep";
                case ENTRY, HUNT -> "idle";
                default -> move.name().toLowerCase(Locale.ROOT);
            };
            moves.put(move, move == STAR_LUNGE ? RawAnimation.begin().thenLoop(prefix+name)
                    : RawAnimation.begin().thenPlayAndHold(prefix+name));
        }
        controllers.add(new AnimationController<>(this, "body", 0, state -> {
            double speed = phase() == 3 && !vulnerable() ? 4./3 : 1;
            state.getController().setAnimationSpeed(entityData.get(END) < 0 ? 0 : speed);
            return state.setAndContinue(action() == HUNT || action() == ENTRY ? state.isMoving() ? walk : idle : moves.get(action()));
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
        tag.putInt("chitinDrops", chitinDrops);
        tag.putFloat("boilDamage", boilDamage);
        tag.putFloat("vulnerability", vulnerability);
        tag.putBoolean("rewarded", rewarded);
        tag.putFloat("yaw", getYRot());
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
        tier = Math.clamp(tag.getInt("tier"), 1, 6);
        duration = Math.clamp(tag.getInt("duration"), 0, 120);
        remaining = Math.clamp(tag.getInt("remaining"), 0, duration);
        attackDelay = tag.getInt("attackDelay");
        specialDelay = tag.getInt("specialDelay");
        cycle = tag.getInt("cycle");
        deserted = tag.getInt("deserted");
        chitinDrops = tag.getInt("chitinDrops");
        boilDamage = tag.getFloat("boilDamage");
        vulnerability = tag.getFloat("vulnerability");
        rewarded = tag.getBoolean("rewarded");
        setYRot(tag.getFloat("yaw"));
        setYBodyRot(getYRot());
        axis = new Vec3(tag.getDouble("axisX"), 0, tag.getDouble("axisZ"));
        aim = new Vec3(tag.getDouble("aimX"), tag.getDouble("aimY"), tag.getDouble("aimZ"));
        readIds(tag, "links", links);
        readIds(tag, "contributors", contributors);
        Action saved;
        try { saved = Action.valueOf(tag.getString("action")); }
        catch (IllegalArgumentException ex) { saved = HUNT; }
        // A restored cast keeps its link UUIDs; do not re-enter and spawn a new wave.
        entityData.set(ACTION, saved.ordinal());
        syncWarning();
        entityData.set(END, deserted > 0 ? -(long)remaining : level().getGameTime()+remaining);
        updateCast();
    }
}
