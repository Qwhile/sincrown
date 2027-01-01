package com.sincrown.garden;

import static com.sincrown.garden.Asmodeus.Action.*;
import com.sincrown.config.BossScaling;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinWorldData;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.ModSounds;
import com.sincrown.sloth.SlothDamage;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;
import org.joml.Vector3f;

/** Server-authoritative theater. Only the clock, cast progress and locked geometry are mirrored. */
public final class Asmodeus extends PathfinderMob implements Enemy, GeoEntity {
    public enum Action { IDLE, DECOYS, CENSERS, CURTAIN, WALTZ, BOW, STRANGLE, STAGGER }
    private static final Action[] ACTIONS = Action.values();
    public static final double DASH_RADIUS = 1.6, STRANGLE_RADIUS = 5.5;
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(Asmodeus.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(Asmodeus.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(Asmodeus.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<BlockPos> ALTAR = SynchedEntityData.defineId(Asmodeus.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Vector3f> START = SynchedEntityData.defineId(Asmodeus.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> DEST = SynchedEntityData.defineId(Asmodeus.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> PROGRESS = SynchedEntityData.defineId(Asmodeus.class, EntityDataSerializers.FLOAT);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent life = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.PINK, BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent cast = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
    private final Map<UUID, Float> contributors = new HashMap<>();
    private final Set<UUID> links = new HashSet<>();
    private final Set<UUID> struck = new HashSet<>();
    private int party = 1, tier = 1, remaining = 40, duration = 40, materials;
    private boolean initialized, rewarded;

    public Asmodeus(EntityType<? extends Asmodeus> type, Level level) {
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
        b.define(ALTAR, BlockPos.ZERO);
        b.define(START, new Vector3f());
        b.define(DEST, new Vector3f());
        b.define(PROGRESS, 0f);
    }
    public BlockPos altar() { return entityData.get(ALTAR); }
    public float interruptProgress() { return entityData.get(PROGRESS); }
    // Float offsets from an integer origin retain sub-block precision out to the world border.
    public Vec3 dashStart() { return altar().above().getBottomCenter().add(new Vec3(entityData.get(START))); }
    public Vec3 dashEnd() { return altar().above().getBottomCenter().add(new Vec3(entityData.get(DEST))); }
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
        if (!(level() instanceof ServerLevel server) || initialized) return;
        entityData.set(ALTAR, altar.immutable());
        initialized = true;
        int count = fighters().size();
        scale(count);
        setHealth(getMaxHealth());
        entityData.set(END, count==0 ? -(long)remaining : level().getGameTime()+remaining);
    }
    @Override public double getAttributeValue(Holder<Attribute> attribute) {
        double value = super.getAttributeValue(attribute);
        return attribute.equals(Attributes.MAX_HEALTH) ? SinCrownConfig.bossHealth(this, value) : value;
    }
    private void scale(int count) {
        float ratio = getHealth()/getMaxHealth();
        party = Math.clamp(count, 1, 4);
        tier = SinWorldData.get(level().getServer()).tier();
        BossScaling.RITUAL.apply(this, tier, party, 1);
        setHealth(ratio*getMaxHealth());
    }
    boolean eligible(ServerPlayer p) {
        return initialized && p.level() == level() && p.isAlive() && !p.isRemoved() && !p.isCreative() && !p.isSpectator()
                && !isAlliedTo(p) && !p.isAlliedTo(this) && p.distanceToSqr(altar().getCenter()) <= 48*48;
    }
    private List<ServerPlayer> fighters() { return ((ServerLevel)level()).getPlayers(this::eligible); }
    private float floor() { return getMaxHealth()*(phase()==1 ? .65f : phase()==2 ? .30f : 0); }
    private float factor() {
        if (action()==BOW) return 1.6f;
        if (action()==STAGGER) return phase()==1 ? 1.4f : 1.5f;
        return phase()==1 ? 1 : phase()==2 ? .8f : .65f;
    }

    // Sample before absorption, commit only in Post. Overkill, cancellation and a shield lost to a
    // different hit must never inflate the contribution table or the 12% interrupt counter.
    private record Sample(DamageSource source, float health, float shield) {}
    private static final WeakHashMap<LivingEntity, Sample> samples = new WeakHashMap<>();
    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Asmodeus::limitDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Asmodeus::afterHit);
    }
    private static void limitDamage(LivingDamageEvent.Pre event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (target instanceof Asmodeus boss) {
            float amount = event.getNewDamage()*boss.factor();
            event.setNewDamage(boss.phase()<3 ? SlothDamage.limit(event, amount, boss.floor()) : amount);
        } else if (!(target instanceof GardenLink)) return;
        samples.put(target, new Sample(event.getSource(), target.getHealth(), target.getAbsorptionAmount()));
    }
    private static void afterHit(LivingDamageEvent.Post event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel) || !(target instanceof Asmodeus || target instanceof GardenLink)) return;
        var sample = samples.remove(target);
        if (sample == null || sample.source != event.getSource() || !(sample.source.getEntity() instanceof ServerPlayer p)) return;
        Asmodeus boss = target instanceof Asmodeus b ? b : ((GardenLink)target).master();
        if (boss == null || !boss.eligible(p)) return;
        float loss = Math.max(0, sample.health-target.getHealth()) + Math.max(0, sample.shield-target.getAbsorptionAmount());
        if (!(loss > 0) || !Float.isFinite(loss)) return;
        boss.contributors.merge(p.getUUID(), loss, Float::sum);
        if (target == boss && boss.action() == CENSERS) {
            // A fractional counter survives party-size changes without granting free progress.
            float progress = boss.interruptProgress() + loss/(boss.getMaxHealth()*.12f);
            if (progress >= 1 - 1e-6f) boss.interruptCast();
            else boss.entityData.set(PROGRESS, progress);
        }
    }

    boolean linked(UUID id) { return links.contains(id); }
    private void clearLinks() {
        if (level() instanceof ServerLevel level) for (var id : links)
            if (level.getEntity(id) instanceof GardenLink link && link.belongsTo(this)) link.discard();
        links.clear();
    }
    private void summonLinks(boolean decoys) {
        var level = (ServerLevel)level();
        int count = decoys ? 2 : 3;
        for (int i=0; i<count; i++) {
            var link = (decoys ? GardenMob.DECOY : GardenMob.CENSER).get().create(level);
            if (link == null) break;
            link.bind(this, party, tier);
            // Alternate nearby points within the same sector if the preferred pad is obstructed.
            for (int j=0; j<9; j++) {
                double angle = i*2*Math.PI/count + (j%3-1)*.35;
                double radius = (decoys ? 4 : 5) + j/3;
                link.setPos(altar().getBottomCenter().add(Math.cos(angle)*radius, 0, Math.sin(angle)*radius));
                if (!level.noCollision(link) || !level.getWorldBorder().isWithinBounds(link.getBoundingBox())) continue;
                links.add(link.getUUID());
                if (!level.addFreshEntity(link)) links.remove(link.getUUID());
                break;
            }
        }
        // Never punish players for missing objectives when another mod vetoes a spawn.
        if (links.size()!=count) enter(IDLE, 40);
    }
    void sever(GardenLink link) {
        if (!links.remove(link.getUUID())) return;
        ModSounds.asmodeus(link, "break");
        if (links.isEmpty()) interruptCast();
    }
    private void interruptCast() {
        boolean team = action()==CENSERS;
        if (!team && action()!=DECOYS) return;
        setAbsorptionAmount(0);
        invulnerableTime = 0;
        enter(STAGGER, team ? 100 : 80);
        if (team) for (var p : fighters()) {
            p.heal(6);
            EnvyCombat.ward(p, 6);
        } else if (materials < 3) {
            materials++;
            spawnAtLocation(GardenRealm.SILK.get());
        }
    }
    private void enter(Action next, int ticks) {
        clearLinks();
        struck.clear();
        remaining = duration = ticks;
        entityData.set(ACTION, next.ordinal());
        entityData.set(END, level().getGameTime()+ticks);
        entityData.set(PROGRESS, 0f);
        if (next == IDLE) return;
        ModSounds.asmodeus(this, next.name().toLowerCase(Locale.ROOT));
        if (next==DECOYS || next==CENSERS) summonLinks(next==DECOYS);
    }
    private void nextAttack(List<ServerPlayer> players) {
        if (phase()==3) {
            enter(WALTZ, 60);
            lockDash(players);
        } else enter(phase()==1 ? DECOYS : CENSERS, 120);
    }

    public boolean sheltered(LivingEntity p) {
        if (p.level()!=level()) return false;
        Vec3 from = getBoundingBox().getCenter(), to = p.getEyePosition();
        int x = to.x > from.x ? 8 : -8, z = to.z > from.z ? 8 : -8;
        var base = altar().offset(x,0,z);
        var column = new AABB(Vec3.atLowerCornerOf(base.offset(-1,0,-1)), Vec3.atLowerCornerOf(base.offset(2,10,2)));
        var hit = column.clip(from, to);
        if (hit.isEmpty() || column.contains(to)) return false;
        // Check the actual beam slice and its backing, not a single player-placed post.
        int y = Math.clamp((int)Math.floor(hit.get().y)-base.getY(), 0, 8);
        for (var pos : BlockPos.betweenClosed(base.offset(-1,y,-1), base.offset(1,y+1,1)))
            if (!level().getBlockState(pos).is(GardenRealm.PILLAR)) return false;
        return true;
    }
    private float attack() { return (float)getAttributeValue(Attributes.ATTACK_DAMAGE)*(EnvyCombat.suppressed(this) ? .65f : 1); }
    private boolean strike(ServerPlayer p, float power) { return isAlive() && eligible(p) && p.hurt(damageSources().mobAttack(this), attack()*power); }
    private static double planar(Vec3 a, Vec3 b) { return a.subtract(b).horizontalDistanceSqr(); }
    private void recover(float fraction, float shield) {
        heal(getMaxHealth()*fraction);
        setAbsorptionAmount(getAbsorptionAmount()+shield);
    }
    private void absorb(List<ServerPlayer> players) {
        ModSounds.asmodeus(this, "absorb");
        recover(.08f, 18);
        for (var p : players) if (distanceToSqr(p)<=64) {
            var v = p.position().subtract(position()).multiply(1,0,1).normalize();
            p.push(v.x*1.6, .46, v.z*1.6);
            p.hurtMarked = true;
        }
        enter(IDLE, 40);
    }

    // Sweep the entire 2.6 x 4.4 body in short slices. Testing the destination alone would
    // allow a lunge through a thin wall; testing one large diagonal box would clip clear lanes.
    private boolean clearLane(AABB body, Vec3 step) {
        AABB swept = body.expandTowards(step);
        return level().getWorldBorder().isWithinBounds(swept) && level().noBlockCollision(this, swept);
    }
    private void lockDash(List<ServerPlayer> players) {
        struck.clear();
        var target = Collections.min(players, Comparator.comparingDouble(p -> distanceToSqr(p)));
        Vec3 origin = altar().above().getBottomCenter();
        Vec3 direction = target.position().subtract(position()).multiply(1,0,1).normalize();
        if (direction.lengthSqr()==0) direction = Vec3.directionFromRotation(0, getYRot());
        setYRot((float)Math.toDegrees(Math.atan2(-direction.x, direction.z)));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        Vec3 step = direction.scale(.2);
        Vec3 start = position().subtract(origin), end = start;
        for (int i=0; i<40; i++) {
            if (end.add(step).horizontalDistanceSqr()>15*15 || !clearLane(getBoundingBox().move(end.subtract(start)), step)) break;
            end = end.add(step);
        }
        entityData.set(START, start.toVector3f());
        entityData.set(DEST, end.toVector3f());
    }
    private void thrust(List<ServerPlayer> players, int left) {
        Vec3 before = position();
        Vec3 step = dashEnd().subtract(before).scale(1.0/(left+1));
        // Recheck at impact: a wall could have been placed during the wind-up or a pause.
        if (step.lengthSqr()>1.61*1.61) {
            entityData.set(DEST, before.subtract(altar().above().getBottomCenter()).toVector3f());
            return;
        }
        int slices = Math.max(1, (int)Math.ceil(step.length()/.2));
        for (int i=0; i<slices; i++) {
            Vec3 expected = left==0 && i==slices-1 ? dashEnd() : before.add(step.scale((i+1.0)/slices));
            Vec3 slice = expected.subtract(position());
            if (clearLane(getBoundingBox(), slice)) move(MoverType.SELF, slice);
            if (position().distanceToSqr(expected)>1e-10) {
                entityData.set(DEST, position().subtract(altar().above().getBottomCenter()).toVector3f());
                break;
            }
        }
        Vec3 path = position().subtract(before);
        for (var p : players) {
            if (struck.contains(p.getUUID()) || p.getBoundingBox().maxY<=getY() || p.getY()>=getBoundingBox().maxY) continue;
            double t = path.lengthSqr()==0 ? 0 : Math.clamp(p.position().subtract(before).dot(path)/path.lengthSqr(),0,1);
            if (planar(p.position(), before.add(path.scale(t))) > DASH_RADIUS*DASH_RADIUS || !hasLineOfSight(p)) continue;
            struck.add(p.getUUID());
            strike(p, .85f);
        }
    }
    private void act(List<ServerPlayer> players) {
        --remaining;
        switch (action()) {
            case IDLE -> { if (remaining==0) nextAttack(players); }
            case DECOYS -> { if (remaining==0) absorb(players); }
            case CENSERS -> {
                if (remaining==0) {
                    // Close the interrupt window before retaliation from the impact can re-enter it.
                    enter(CURTAIN, 30);
                    for (var p : players) if (!sheltered(p)) strike(p, 1.65f);
                }
            }
            case STAGGER, CURTAIN -> { if (remaining==0) enter(IDLE, 40); }
            case WALTZ -> {
                if (remaining%20<5) thrust(players, remaining%20);
                if (!isAlive()) return;
                if (remaining==0) enter(BOW, 50);
                else if (remaining%20==0) lockDash(players);
            }
            case BOW -> { if (remaining==0) enter(STRANGLE, 30); }
            case STRANGLE -> {
                if (remaining==0) {
                    // The gold ring stays at the last actual landing, even after external displacement.
                    Vec3 center = dashEnd();
                    boolean hit = false;
                    for (var p : players) if (planar(p.position(),center)<=STRANGLE_RADIUS*STRANGLE_RADIUS)
                        hit |= strike(p, 1.5f);
                    if (isAlive() && hit) recover(.05f, 16);
                    enter(IDLE, 40);
                }
            }
        }
    }
    @Override protected void customServerAiStep() {
        if (!initialized) initialize(blockPosition().below());
        setDeltaMovement(Vec3.ZERO);
        var center = altar().above().getBottomCenter();
        if (phase()<3 && distanceToSqr(center)>.0001) teleportTo(center.x, center.y, center.z);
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
        if (action()==IDLE) getLookControl().setLookAt(Collections.min(players, Comparator.comparingDouble(p -> distanceToSqr(p))), 3, 1);
        // Subtraction at the phase lock and a simultaneous party rescale can round upwards.
        if (phase()<3 && getHealth() <= floor()+2*Math.ulp(getMaxHealth())) {
            entityData.set(PHASE, phase()+1);
            setAbsorptionAmount(0);
            invulnerableTime = 0;
            ModSounds.asmodeus(this, "phase");
            nextAttack(players);
        } else act(players);
        if (isAlive()) bars(players);
    }
    private void bars(List<ServerPlayer> players) {
        life.setProgress(Math.clamp(getHealth()/getMaxHealth(),0f,1f));
        var name = getDisplayName().copy().append(Component.translatable("garden.sincrown.phase"+phase()));
        if (getAbsorptionAmount()>0) name.append(Component.translatable("boss.sincrown.guard", (int)Math.ceil(getAbsorptionAmount())));
        life.setName(name);
        cast.setVisible(action()!=IDLE);
        if (action()!=IDLE) {
            cast.setProgress(remaining/(float)duration);
            String key = action()==STAGGER ? "stagger"+phase() : action().name().toLowerCase(Locale.ROOT);
            cast.setName(Component.translatable("garden.sincrown."+key, Math.ceil(remaining/2.)/10,
                    links.size(), (int)(interruptProgress()*100)));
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
        ModSounds.asmodeus(this, "death");
        if (contributors.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        AsmodeusRewards.complete(level, Set.copyOf(contributors.keySet()));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation.asmodeus.";
        var moves = new EnumMap<Action, RawAnimation>(Action.class);
        for (var move : ACTIONS) {
            String name = prefix + move.name().toLowerCase(Locale.ROOT);
            moves.put(move, move==IDLE ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name));
        }
        var death = RawAnimation.begin().thenPlayAndHold(prefix+"death");
        controllers.add(new AnimationController<>(this, "body", 0, state -> {
            state.getController().setAnimationSpeed(paused() && !isDeadOrDying() ? 0 :
                    !isDeadOrDying() && action()==STAGGER && phase()==2 ? .8 : 1);
            return state.setAndContinue(isDeadOrDying() ? death : moves.get(action()));
        }));
    }

    private static ListTag ids(Set<UUID> set) {
        var list = new ListTag();
        set.forEach(id -> list.add(NbtUtils.createUUID(id)));
        return list;
    }
    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!initialized) return;
        tag.putLong("arena", altar().asLong());
        tag.putString("action", action().name());
        tag.putInt("phase", phase());
        tag.putInt("remaining", remaining);
        tag.putInt("duration", duration);
        tag.putInt("party", party);
        tag.putInt("tier", tier);
        tag.putInt("materials", materials);
        tag.putFloat("progress", interruptProgress());
        tag.putBoolean("rewarded", rewarded);
        tag.putBoolean("paused", paused());
        tag.putFloat("startX", entityData.get(START).x);
        tag.putFloat("startZ", entityData.get(START).z);
        tag.putFloat("destX", entityData.get(DEST).x);
        tag.putFloat("destZ", entityData.get(DEST).z);
        tag.put("links", ids(links));
        tag.put("struck", ids(struck));
        var credit = new CompoundTag();
        contributors.forEach((id, amount) -> credit.putFloat(id.toString(), amount));
        tag.put("contributors", credit);
    }
    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (!tag.contains("arena")) return;
        initialized = true;
        entityData.set(ALTAR, BlockPos.of(tag.getLong("arena")));
        entityData.set(PHASE, Math.clamp(tag.getInt("phase"),1,3));
        entityData.set(ACTION, Action.valueOf(tag.getString("action")).ordinal());
        duration = Math.clamp(tag.getInt("duration"),1,120);
        remaining = Math.clamp(tag.getInt("remaining"),1,duration);
        party = Math.clamp(tag.getInt("party"),1,4);
        tier = Math.clamp(tag.getInt("tier"), 1, SinWorldData.MAX_TIER);
        materials = Math.clamp(tag.getInt("materials"), 0, 3);
        rewarded = tag.getBoolean("rewarded");
        entityData.set(END, tag.getBoolean("paused") ? -(long)remaining : level().getGameTime()+remaining);
        entityData.set(PROGRESS, Math.clamp(tag.getFloat("progress"), 0f, 1f));
        entityData.set(START, new Vector3f(tag.getFloat("startX"), 0, tag.getFloat("startZ")));
        entityData.set(DEST, new Vector3f(tag.getFloat("destX"), 0, tag.getFloat("destZ")));
        struck.clear();
        for (var id : tag.getList("struck", Tag.TAG_INT_ARRAY)) struck.add(NbtUtils.loadUUID(id));
        links.clear();
        for (var id : tag.getList("links", Tag.TAG_INT_ARRAY)) links.add(NbtUtils.loadUUID(id));
        contributors.clear();
        var credit = tag.getCompound("contributors");
        for (String key : credit.getAllKeys()) if (credit.getFloat(key)>0) contributors.put(UUID.fromString(key), credit.getFloat(key));
    }
}
