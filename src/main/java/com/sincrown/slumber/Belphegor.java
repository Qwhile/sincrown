package com.sincrown.slumber;

import static com.sincrown.slumber.Belphegor.Action.*;
import static com.sincrown.sin.SinType.SLOTH;
import com.sincrown.config.BossScaling;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.*;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.*;
import com.sincrown.sin.SinEngine;
import com.sincrown.sloth.SlothDamage;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

/** The bed never pursues a player. Phase changes increase coverage, not animation or clock speed. */
public final class Belphegor extends PathfinderMob implements Enemy, GeoEntity {
    public enum Action { IDLE, PRESS, BUBBLES, NAP, DELEGATE, SMASH, EXHAUSTED, ROLL }
    private static final Action[] ACTIONS = Action.values();
    public static final double PRESS_RADIUS = 4, ROLL_RADIUS = 5.5, FIELD_RADIUS = 4;
    public static final int PALM_IMPACT = 50, ROLL_IMPACT = 36;
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(Belphegor.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(Belphegor.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(Belphegor.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<BlockPos> ANCHOR = SynchedEntityData.defineId(Belphegor.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<org.joml.Vector3f> OFFSET = SynchedEntityData.defineId(Belphegor.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> CROSS = SynchedEntityData.defineId(Belphegor.class, EntityDataSerializers.BOOLEAN);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent life = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent cast = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
    private final Map<UUID, Float> contributors = new HashMap<>();
    private final Set<UUID> links = new HashSet<>();
    private BlockPos arena;
    private int party = 1, tier = 1, remaining = 40, duration = 40, cycle, materials;
    private float delegatedDamage;
    private boolean rewarded;

    public Belphegor(EntityType<? extends Belphegor> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        cast.setVisible(false);
    }
    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 280).add(Attributes.MAX_ABSORPTION, 260)
                .add(Attributes.ARMOR, 16).add(Attributes.ARMOR_TOUGHNESS, 12).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.MOVEMENT_SPEED, 0).add(Attributes.ATTACK_DAMAGE, 15).add(Attributes.FOLLOW_RANGE, 48).build();
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PHASE, 1);
        b.define(ACTION, IDLE.ordinal());
        b.define(END, 0L);
        b.define(ANCHOR, BlockPos.ZERO);
        b.define(OFFSET, new org.joml.Vector3f());
        b.define(CROSS, false);
    }
    public int phase() { return entityData.get(PHASE); }
    public Action action() { return ACTIONS[entityData.get(ACTION)]; }
    public boolean paused() { return entityData.get(END) < 0; }
    public int remaining() {
        if (!level().isClientSide) return remaining;
        long end = entityData.get(END);
        return (int)(end < 0 ? -end : Math.max(0, end-level().getGameTime()));
    }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override public boolean isInvulnerableTo(DamageSource src) {
        return !src.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && (super.isInvulnerableTo(src) || paused()
                || src.getEntity() == this || src.getEntity() instanceof ServerPlayer p && !eligible(p));
    }
    void initialize(BlockPos altar) {
        arena = altar.immutable();
        scale(fighters().size());
        setHealth(getMaxHealth());
        entityData.set(END, level().getGameTime()+remaining);
    }
    @Override public double getAttributeValue(Holder<Attribute> attribute) {
        double value = super.getAttributeValue(attribute);
        return attribute.equals(Attributes.MAX_HEALTH) ? SinCrownConfig.bossHealth(this, value) : value;
    }
    private void scale(int count) {
        float previous = getMaxHealth(), ratio = getHealth()/previous;
        party = Math.clamp(count, 1, 4);
        tier = SinWorldData.get(level().getServer()).tier();
        BossScaling.RITUAL.apply(this, tier, party, 1);
        delegatedDamage *= getMaxHealth()/previous;
        setHealth(ratio*getMaxHealth());
    }
    boolean eligible(ServerPlayer p) {
        return arena != null && p.level() == level() && p.isAlive() && !p.isRemoved() && !p.isCreative() && !p.isSpectator()
                && !isAlliedTo(p) && !p.isAlliedTo(this) && p.distanceToSqr(arena.getCenter()) <= 48*48;
    }
    private List<ServerPlayer> fighters() { return ((ServerLevel)level()).getPlayers(this::eligible); }
    private float floor() { return getMaxHealth()*(phase()==1 ? .65f : phase()==2 ? .30f : 0); }
    private float factor() {
        if (action()==EXHAUSTED) return phase()==1 ? 1.4f : phase()==2 ? 1.5f : 1.6f;
        return phase()==1 ? 1 : phase()==2 ? .8f : .65f;
    }

    // Sample before absorption, commit only in Post. Overkill, cancellation and a shield lost to a
    // different hit must never inflate the contribution table or the 12% interrupt counter.
    private record Sample(DamageSource source, float health, float shield) {}
    private static final WeakHashMap<LivingEntity, Sample> samples = new WeakHashMap<>();
    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Belphegor::limitDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Belphegor::afterHit);
    }
    private static void limitDamage(LivingDamageEvent.Pre event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (target instanceof Belphegor boss) {
            float amount = event.getNewDamage()*boss.factor();
            event.setNewDamage(boss.phase()<3 ? SlothDamage.limit(event, amount, boss.floor()) : amount);
        } else if (!(target instanceof DreamLink)) return;
        samples.put(target, new Sample(event.getSource(), target.getHealth(), target.getAbsorptionAmount()));
    }
    private static void afterHit(LivingDamageEvent.Post event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel) || !(target instanceof Belphegor || target instanceof DreamLink)) return;
        var sample = samples.remove(target);
        if (sample == null || sample.source != event.getSource() || !(sample.source.getEntity() instanceof ServerPlayer p)) return;
        Belphegor boss = target instanceof Belphegor b ? b : ((DreamLink)target).master();
        if (boss == null || !boss.eligible(p)) return;
        float loss = Math.max(0, sample.health-target.getHealth()) + Math.max(0, sample.shield-target.getAbsorptionAmount());
        if (!(loss > 0) || !Float.isFinite(loss)) return;
        boss.contributors.merge(p.getUUID(), loss, Float::sum);
        if (target == boss && boss.action() == DELEGATE) {
            boss.delegatedDamage += loss;
            if (boss.delegatedDamage >= boss.getMaxHealth()*.12f) boss.wake();
        }
    }

    boolean linked(UUID id) { return links.contains(id); }
    private void clearLinks() {
        if (level() instanceof ServerLevel level) for (var id : links)
            if (level.getEntity(id) instanceof DreamLink link && link.belongsTo(this)) link.discard();
        links.clear();
    }
    private void summonLinks(boolean cores) {
        var level = (ServerLevel)level();
        int count = cores ? 2 : 3;
        for (int i=0; i<count; i++) {
            var link = (cores ? SlumberMob.CORE : SlumberMob.PROXY).get().create(level);
            if (link == null) continue;
            link.bind(this, party, tier);
            double angle = i*Math.PI*2/count;
            for (int j=0; j<8; j++) {
                double r = (cores ? 4 : 6) + (j%2)*.8;
                Vec3 at = position().add(Math.cos(angle)*r, -.6+j/2, Math.sin(angle)*r);
                link.setPos(at);
                if (!level.noCollision(link) || !level.getWorldBorder().isWithinBounds(link.getBoundingBox())) continue;
                links.add(link.getUUID());
                if (!level.addFreshEntity(link)) links.remove(link.getUUID());
                break;
            }
        }
        // A blocked/cancelled spawn must not award materials or leave an impossible cast.
        if (links.size()!=count) enter(IDLE, 40);
    }
    void sever(DreamLink link) {
        if (!links.remove(link.getUUID())) return;
        ModSounds.belphegor(link, "break");
        if (links.isEmpty()) wake();
    }
    private void wake() {
        boolean team = action()==DELEGATE;
        if (!team && action()!=NAP) return;
        setAbsorptionAmount(0);
        invulnerableTime = 0;
        enter(EXHAUSTED, team ? 100 : 80);
        if (team) for (var p : fighters()) {
            p.heal(6);
            EnvyCombat.ward(p, 6);
        } else if (materials < 3) {
            materials++;
            spawnAtLocation(SlumberRealm.CRYSTAL.get());
        }
    }

    private void enter(Action next, int ticks) {
        clearLinks();
        remaining = duration = ticks;
        entityData.set(ACTION, next.ordinal());
        entityData.set(END, level().getGameTime()+ticks);
        if (next == IDLE) return;
        String sound = next == EXHAUSTED && phase()!=3 ? "wake" : next.name().toLowerCase(Locale.ROOT);
        ModSounds.belphegor(this, sound);
        if (next == NAP || next == DELEGATE) {
            delegatedDamage = 0;
            summonLinks(next == NAP);
        }
    }
    // Store the point as a block plus fractional offset. Client and server reconstruct the exact
    // same rectangle/circle even millions of blocks away from the origin.
    private void lock(Vec3 point) {
        var block = BlockPos.containing(point);
        entityData.set(ANCHOR, block);
        entityData.set(OFFSET, point.subtract(Vec3.atLowerCornerOf(block)).toVector3f());
    }
    public Vec3 warningPoint() { return Vec3.atLowerCornerOf(entityData.get(ANCHOR)).add(new Vec3(entityData.get(OFFSET))); }
    public double halfX() { return entityData.get(CROSS) ? 18 : 10; }
    public double halfZ() { return entityData.get(CROSS) ? 10 : 18; }
    private void nextAttack(ServerPlayer target) {
        if (phase()==3) {
            boolean cross = cycle == 1;
            entityData.set(CROSS, cross);
            double dx = target.getX()-getX(), dz = target.getZ()-getZ();
            lock(position().add(cross ? 0 : Math.copySign(4,dx), -1, cross ? Math.copySign(4,dz) : 0));
            enter(SMASH, 60);
        } else if (phase()==2) enter(DELEGATE, 120);
        else switch (cycle++ % 3) {
            case 0 -> { lock(target.position()); enter(PRESS, 60); }
            case 1 -> enter(BUBBLES, 60);
            default -> enter(NAP, 120);
        }
    }
    public boolean sheltered(LivingEntity p) {
        if (arena == null || p.level()!=level()) return false;
        Vec3 from = getBoundingBox().getCenter(), to = p.getEyePosition();
        int x = to.x > from.x ? 8 : -8, z = to.z > from.z ? 8 : -8;
        var base = arena.offset(x,0,z);
        var column = new AABB(Vec3.atLowerCornerOf(base.offset(-1,0,-1)), Vec3.atLowerCornerOf(base.offset(2,9,2)));
        var hit = column.clip(from, to);
        if (hit.isEmpty() || column.contains(to)) return false;
        // Check the actual beam slice and its backing, not a single player-placed post.
        int y = Math.clamp((int)Math.floor(hit.get().y)-base.getY(), 0, 7);
        for (var pos : BlockPos.betweenClosed(base.offset(-1,y,-1), base.offset(1,y+1,1)))
            if (!level().getBlockState(pos).is(SlumberRealm.PILLAR)) return false;
        return true;
    }
    private float attack() { return (float)getAttributeValue(Attributes.ATTACK_DAMAGE)*(EnvyCombat.suppressed(this) ? .65f : 1); }
    private boolean strike(ServerPlayer p, float power) { return p.hurt(damageSources().mobAttack(this), attack()*power); }
    private static double planar(Vec3 a, Vec3 b) { return a.subtract(b).horizontalDistanceSqr(); }
    private void recover(float fraction, float shield) {
        heal(getMaxHealth()*fraction);
        setAbsorptionAmount(getAbsorptionAmount()+shield);
    }
    private void delegate(List<ServerPlayer> players) {
        var level = (ServerLevel)level();
        if (remaining == 0) {
            ModSounds.belphegor(this, "pressure");
            for (var p : players) if (!sheltered(p)) strike(p, 1.65f);
            enter(IDLE, 60);
            return;
        }
        if (remaining%5!=0) return;
        for (var p : players) p.displayClientMessage(Component.translatable(sheltered(p)
                ? "slumber.sincrown.cover" : "slumber.sincrown.exposed"), true);
        int i=0;
        for (var id : links) if (level.getEntity(id) instanceof DreamLink link && link.isAlive()) {
            for (var p : players) if (planar(link.position(), p.position()) <= FIELD_RADIUS*FIELD_RADIUS)
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 15, 1));
            if (remaining==90 || remaining==40) DreamBubble.volley(level, this, players.get(i++%players.size()),
                    link.getBoundingBox().getCenter(), attack()*.33f, 1);
        }
    }
    private void act(List<ServerPlayer> players, ServerPlayer target) {
        int elapsed = duration - --remaining;
        switch (action()) {
            case IDLE -> { if (remaining==0) nextAttack(target); }
            case PRESS, SMASH -> {
                boolean smash = action()==SMASH;
                if (elapsed == PALM_IMPACT) {
                    var at = warningPoint();
                    for (var p : players) {
                        boolean inside = smash ? Math.abs(p.getX()-at.x)<=halfX() && Math.abs(p.getZ()-at.z)<=halfZ()
                                : planar(p.position(),at) <= PRESS_RADIUS*PRESS_RADIUS;
                        if (inside) strike(p, smash ? 1.45f : 1);
                    }
                    ((ServerLevel)level()).sendParticles(ParticleTypes.END_ROD, at.x, at.y+.3, at.z, 60,
                            smash ? halfX()/2 : 2, .25, smash ? halfZ()/2 : 2, .09);
                }
                if (remaining==0) {
                    if (smash && ++cycle==2) enter(EXHAUSTED, 50);
                    else enter(IDLE, 20);
                }
            }
            case BUBBLES -> {
                if (elapsed==30) DreamBubble.volley((ServerLevel)level(), this, target, getBoundingBox().getCenter(), attack()*.4f, 3);
                if (remaining==0) enter(IDLE, 20);
            }
            case NAP -> {
                if (remaining==0) {
                    recover(.08f, 18);
                    for (var p : players) if (distanceToSqr(p)<=64) {
                        var v = p.position().subtract(position()).multiply(1,0,1).normalize();
                        p.push(v.x*1.6, .46, v.z*1.6);
                        p.hurtMarked = true;
                    }
                    enter(IDLE, 40);
                } else if (remaining%20==0) heal(getMaxHealth()*.006f);
            }
            case DELEGATE -> delegate(players);
            case EXHAUSTED -> {
                if (remaining==0) {
                    if (phase()==3) enter(ROLL, 40);
                    else enter(IDLE, 40);
                }
            }
            case ROLL -> {
                if (elapsed==ROLL_IMPACT) {
                    boolean hit = false;
                    for (var p : players) if (planar(p.position(),position())<=ROLL_RADIUS*ROLL_RADIUS) hit |= strike(p,1.5f);
                    if (hit) recover(.05f, 16);
                }
                if (remaining==0) { cycle = 0; enter(IDLE, 40); }
            }
        }
    }
    @Override protected void customServerAiStep() {
        if (arena==null) initialize(blockPosition().below());
        setDeltaMovement(Vec3.ZERO);
        var bed = arena.above().getBottomCenter();
        if (distanceToSqr(bed)>.0001) teleportTo(bed.x, bed.y, bed.z);
        var players = fighters();
        if (players.isEmpty()) {
            entityData.set(END, -(long)remaining);
            life.removeAllPlayers();
            cast.removeAllPlayers();
            return;
        }
        if (paused()) entityData.set(END, level().getGameTime()+remaining);
        if (BossScaling.needsUpdate(this, tier, party, players.size())) {
            scale(players.size());
        }
        var target = Collections.min(players, Comparator.comparingDouble(p -> distanceToSqr(p)));
        if (action()==IDLE) getLookControl().setLookAt(target, 1.2f, .6f);
        if (phase()<3 && getHealth() <= floor()+.0001f) {
            cycle = 0;
            entityData.set(PHASE, phase()+1);
            setAbsorptionAmount(0);
            nextAttack(target);
        } else act(players, target);
        bars(players);
    }
    private void bars(List<ServerPlayer> players) {
        life.setProgress(Math.clamp(getHealth()/getMaxHealth(),0f,1f));
        var name = getDisplayName().copy().append(Component.translatable("slumber.sincrown.phase"+phase()));
        if (getAbsorptionAmount()>0) name.append(Component.translatable("boss.sincrown.guard", (int)Math.ceil(getAbsorptionAmount())));
        life.setName(name);
        cast.setVisible(action()!=IDLE);
        if (action()!=IDLE) {
            cast.setProgress(remaining/(float)duration);
            String key = action()==EXHAUSTED ? "down"+phase() : action().name().toLowerCase(Locale.ROOT);
            cast.setName(Component.translatable("slumber.sincrown."+key, Math.ceil(remaining/2.)/10, links.size()));
        }
        for (var p : List.copyOf(life.getPlayers())) if (!players.contains(p)) untrack(p);
        for (var p : players) { life.addPlayer(p); cast.addPlayer(p); }
    }
    private void untrack(ServerPlayer p) { life.removePlayer(p); cast.removePlayer(p); }
    @Override public void stopSeenByPlayer(ServerPlayer p) { super.stopSeenByPlayer(p); untrack(p); }
    @Override public void onRemovedFromLevel() {
        if (level() instanceof ServerLevel) {
            if (isRemoved() && getRemovalReason().shouldDestroy()) clearLinks();
            life.removeAllPlayers();
            cast.removeAllPlayers();
        }
        super.onRemovedFromLevel();
    }
    @Override public void die(DamageSource source) {
        super.die(source);
        if (!dead || rewarded || !(level() instanceof ServerLevel level)) return;
        rewarded = true;
        clearLinks();
        life.removeAllPlayers();
        cast.removeAllPlayers();
        ModSounds.belphegor(this, "death");
        if (contributors.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        var server = level.getServer();
        var world = SinWorldData.get(server);
        // completeDimension deduplicates the world clear separately from each player's first victory.
        SinEngine.completeDimension(server, SLOTH, Set.copyOf(contributors.keySet()));
        com.sincrown.pride.Pride.realmVictory(server, Set.copyOf(contributors.keySet()));
        for (var id : contributors.keySet()) {
            world.reserveSloth(id);
            var p = server.getPlayerList().getPlayer(id);
            if (p == null && level.getPlayerByUUID(id) instanceof ServerPlayer local) p = local;
            if (p != null) claim(p);
        }
    }
    public static void claim(ServerPlayer p) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        int count = SinWorldData.get(p.server).claimSloth(p.getUUID());
        if (count<=0) return;
        SinEngine.update(p, data -> data.defeatSloth().update(SLOTH,
                data.paths().get(SLOTH).grantCapstone(PathProgress.ETERNAL_SLUMBER, 4)));
        for (int i=0; i<count; i++) for (var item : List.of(SlothItems.MARK, SlothItems.CORE)) {
            var stack = new ItemStack(item.get());
            if (!p.addItem(stack)) {
                var drop = p.drop(stack, false);
                if (drop != null) drop.setTarget(p.getUUID());
            }
        }
        Milestones.refresh(p);
        p.displayClientMessage(Component.translatable("slumber.sincrown.reward", count), false);
        ModSounds.unlock(p);
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation.slumber_lord_belphegor.";
        var moves = new EnumMap<Action, RawAnimation>(Action.class);
        for (var move : ACTIONS) {
            String name = prefix + move.name().toLowerCase(Locale.ROOT);
            moves.put(move, move==IDLE ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name));
        }
        var death = RawAnimation.begin().thenPlayAndHold(prefix+"death");
        controllers.add(new AnimationController<>(this, "body", 0, state -> {
            state.getController().setAnimationSpeed(paused() && !isDeadOrDying() ? 0 : 1);
            return state.setAndContinue(isDeadOrDying() ? death : moves.get(action()));
        }));
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (arena!=null) tag.putLong("arena", arena.asLong());
        tag.putString("action", action().name());
        tag.putInt("phase", phase());
        tag.putInt("remaining", remaining);
        tag.putInt("duration", duration);
        tag.putInt("party", party);
        tag.putInt("tier", tier);
        tag.putInt("cycle", cycle);
        tag.putInt("materials", materials);
        tag.putFloat("delegatedDamage", delegatedDamage);
        tag.putBoolean("rewarded", rewarded);
        tag.putBoolean("paused", paused());
        tag.putBoolean("cross", entityData.get(CROSS));
        var aim = warningPoint();
        tag.putDouble("xAim", aim.x);
        tag.putDouble("yAim", aim.y);
        tag.putDouble("zAim", aim.z);
        var ids = new ListTag();
        links.forEach(id -> ids.add(NbtUtils.createUUID(id)));
        tag.put("links", ids);
        var credit = new CompoundTag();
        contributors.forEach((id, amount) -> credit.putFloat(id.toString(), amount));
        tag.put("contributors", credit);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (!tag.contains("arena")) return;
        arena = BlockPos.of(tag.getLong("arena"));
        entityData.set(PHASE, Math.clamp(tag.getInt("phase"),1,3));
        entityData.set(ACTION, Action.valueOf(tag.getString("action")).ordinal());
        duration = Math.clamp(tag.getInt("duration"),1,120);
        remaining = Math.clamp(tag.getInt("remaining"),1,duration);
        party = Math.clamp(tag.getInt("party"),1,4);
        tier = Math.clamp(tag.getInt("tier"), 1, SinWorldData.MAX_TIER);
        cycle = tag.getInt("cycle");
        materials = tag.getInt("materials");
        delegatedDamage = tag.getFloat("delegatedDamage");
        rewarded = tag.getBoolean("rewarded");
        entityData.set(END, tag.getBoolean("paused") ? -(long)remaining : level().getGameTime()+remaining);
        entityData.set(CROSS, tag.getBoolean("cross"));
        lock(new Vec3(tag.getDouble("xAim"), tag.getDouble("yAim"), tag.getDouble("zAim")));
        links.clear();
        for (var id : tag.getList("links", Tag.TAG_INT_ARRAY)) links.add(NbtUtils.loadUUID(id));
        contributors.clear();
        var credit = tag.getCompound("contributors");
        for (String key : credit.getAllKeys()) if (credit.getFloat(key)>0) contributors.put(UUID.fromString(key), credit.getFloat(key));
    }
}
