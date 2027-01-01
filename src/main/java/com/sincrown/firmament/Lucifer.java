package com.sincrown.firmament;

import static com.sincrown.firmament.Lucifer.Action.*;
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

/** Server-authoritative court. Only the clock, cast progress and locked geometry are mirrored. */
public final class Lucifer extends PathfinderMob implements Enemy, GeoEntity {
    public enum Action { IDLE, MIRRORS, CORES, SKYFALL, SWEEP, IMBALANCE, JUDGMENT, STAGGER }
    private static final Action[] ACTIONS = Action.values();
    public static final double SWEEP_RADIUS = 1.6, JUDGMENT_RADIUS = 5.5;
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(Lucifer.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(Lucifer.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> END = SynchedEntityData.defineId(Lucifer.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<BlockPos> ALTAR = SynchedEntityData.defineId(Lucifer.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Vector3f> DEST = SynchedEntityData.defineId(Lucifer.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> PROGRESS = SynchedEntityData.defineId(Lucifer.class, EntityDataSerializers.FLOAT);
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent life = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent cast = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
    private final Map<UUID, Float> contributors = new HashMap<>();
    private final Set<UUID> links = new HashSet<>();
    private static final EntityDataAccessor<Integer> LIGHTS = SynchedEntityData.defineId(Lucifer.class, EntityDataSerializers.INT);
    private static final int[][] PIERS = {{11,0},{5,9},{-5,9},{-11,0},{-5,-9},{5,-9}};
    private UUID aim;
    public BlockPos pier(int i) {
        int[] v = PIERS[i];
        return (entityData.get(LIGHTS)&64)==0 ? altar().offset(v[0],0,v[1]) : altar().offset(-v[1],0,v[0]);
    }
    public boolean lit(int i) { return (entityData.get(LIGHTS)&(1<<i))!=0; }
    private int party = 1, tier = 1, remaining = 40, duration = 40, materials;
    private boolean initialized, rewarded;

    public Lucifer(EntityType<? extends Lucifer> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoGravity(true);
        cast.setVisible(false);
    }
    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 340).add(Attributes.MAX_ABSORPTION, 260)
                .add(Attributes.ARMOR, 16).add(Attributes.ARMOR_TOUGHNESS, 12).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.MOVEMENT_SPEED, 0).add(Attributes.ATTACK_DAMAGE, 15).add(Attributes.FOLLOW_RANGE, 48).build();
    }
    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LIGHTS, 0);
        b.define(PHASE, 1);
        b.define(ACTION, IDLE.ordinal());
        b.define(END, 0L);
        b.define(ALTAR, BlockPos.ZERO);
        b.define(DEST, new Vector3f());
        b.define(PROGRESS, 0f);
    }
    public BlockPos altar() { return entityData.get(ALTAR); }
    public float interruptProgress() { return entityData.get(PROGRESS); }
    // Float offsets from an integer origin retain sub-block precision out to the world border.
    public Vec3 lineOrigin() { return altar().above().getBottomCenter(); }
    public Vec3 lineEnd() { return altar().above().getBottomCenter().add(new Vec3(entityData.get(DEST))); }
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
        BossScaling.LUCIFER.apply(this, tier, party, 1);
        setHealth(ratio*getMaxHealth());
    }
    boolean eligible(ServerPlayer p) {
        return initialized && p.level() == level() && p.isAlive() && !p.isRemoved() && !p.isCreative() && !p.isSpectator()
                && !isAlliedTo(p) && !p.isAlliedTo(this) && p.distanceToSqr(altar().getCenter()) <= 48*48;
    }
    private List<ServerPlayer> fighters() { return ((ServerLevel)level()).getPlayers(this::eligible); }
    private float floor() { return getMaxHealth()*(phase()==1 ? .65f : phase()==2 ? .30f : 0); }
    private float factor() {
        if (action()==IMBALANCE) return 1.6f;
        if (action()==STAGGER) return phase()==1 ? 1.4f : 1.5f;
        return phase()==1 ? 1 : phase()==2 ? .8f : .65f;
    }

    // Sample before absorption, commit only in Post. Overkill, cancellation and a shield lost to a
    // different hit must never inflate the contribution table or the 12% interrupt counter.
    private record Sample(DamageSource source, float health, float shield) {}
    private static final WeakHashMap<LivingEntity, Sample> samples = new WeakHashMap<>();
    static void listen() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Lucifer::limitDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, Lucifer::afterHit);
    }
    private static void limitDamage(LivingDamageEvent.Pre event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel) || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (target instanceof Lucifer boss) {
            float amount = event.getNewDamage()*boss.factor();
            event.setNewDamage(boss.phase()<3 ? SlothDamage.limit(event, amount, boss.floor()) : amount);
        } else if (!(target instanceof LuciferLink)) return;
        samples.put(target, new Sample(event.getSource(), target.getHealth(), target.getAbsorptionAmount()));
    }
    private static void afterHit(LivingDamageEvent.Post event) {
        var target = event.getEntity();
        if (!(target.level() instanceof ServerLevel) || !(target instanceof Lucifer || target instanceof LuciferLink)) return;
        var sample = samples.remove(target);
        if (sample == null || sample.source != event.getSource() || !(sample.source.getEntity() instanceof ServerPlayer p)) return;
        Lucifer boss = target instanceof Lucifer b ? b : ((LuciferLink)target).master();
        if (boss == null || !boss.eligible(p)) return;
        float loss = Math.max(0, sample.health-target.getHealth()) + Math.max(0, sample.shield-target.getAbsorptionAmount());
        if (!(loss > 0) || !Float.isFinite(loss)) return;
        boss.contributors.merge(p.getUUID(), loss, Float::sum);
        if (target == boss && boss.action() == CORES) {
            // A fractional counter survives party-size changes without granting free progress.
            float progress = boss.interruptProgress() + loss/(boss.getMaxHealth()*.12f);
            if (progress >= 1 - 1e-6f) boss.interruptCast();
            else boss.entityData.set(PROGRESS, progress);
        }
    }

    boolean linked(UUID id) { return links.contains(id); }
    private void clearLinks() {
        if (level() instanceof ServerLevel level) for (var id : links)
            if (level.getEntity(id) instanceof LuciferLink link && link.belongsTo(this)) link.discard();
        links.clear();
    }
    private void summonLinks(boolean mirrors) {
        var level = (ServerLevel)level();
        int count = mirrors ? 2 : 3;
        var order = new ArrayList<>(List.of(0,1,2,3,4,5));
        Collections.shuffle(order, new Random(random.nextLong()));
        // Court templates can rotate by a quarter turn during world generation.
        int mask = level.getBlockState(altar().offset(0,2,11)).is(FirmamentRealm.PILLAR) ? 64 : 0;
        if (!mirrors) for (int i=0; i<count; i++) mask |= 1<<order.get(i);
        entityData.set(LIGHTS, mask);
        for (int i=0; i<count; i++) {
            var link = (mirrors ? FirmamentMob.MIRROR : FirmamentMob.CORE).get().create(level);
            if (link == null) break;
            link.bind(this, party, tier);
            Vec3 center = altar().getBottomCenter();
            Vec3 pad = mirrors ? center.add(i==0 ? 4 : -4,0,0) : pier(order.get(i)).getBottomCenter();
            Vec3 inward = center.subtract(pad).normalize();
            for (int j=0; j<5; j++) {
                link.setPos(pad.add(inward.scale((mirrors ? 0 : 3)+j*.42)));
                if (!level.noCollision(link) || !level.getWorldBorder().isWithinBounds(link.getBoundingBox())) continue;
                links.add(link.getUUID());
                if (!level.addFreshEntity(link)) links.remove(link.getUUID());
                break;
            }
        }
        // Never punish players for missing objectives when another mod vetoes a spawn.
        if (links.size()!=count) enter(IDLE, 40);
    }
    void sever(LuciferLink link) {
        if (!links.remove(link.getUUID())) return;
        ModSounds.lucifer(link, "break");
        if (links.isEmpty()) interruptCast();
    }
    private void interruptCast() {
        boolean team = action()==CORES;
        if (!team && action()!=MIRRORS) return;
        setAbsorptionAmount(0);
        invulnerableTime = 0;
        enter(STAGGER, team ? 100 : 80);
        if (team) for (var p : fighters()) {
            p.heal(6);
            EnvyCombat.ward(p, 6);
        } else if (materials < 3) {
            materials++;
            spawnAtLocation(FirmamentRealm.FLAKE.get());
        }
    }
    private void enter(Action next, int ticks) {
        clearLinks();
        aim = null;
        remaining = duration = ticks;
        entityData.set(ACTION, next.ordinal());
        entityData.set(END, level().getGameTime()+ticks);
        entityData.set(PROGRESS, 0f);
        if (next == IDLE) return;
        ModSounds.lucifer(this, next.name().toLowerCase(Locale.ROOT));
        if (next==MIRRORS || next==CORES) summonLinks(next==MIRRORS);
    }
    private void nextAttack(List<ServerPlayer> players) {
        if (phase()==3) {
            enter(SWEEP, 60);
            lockLine(players);
        } else {
            enter(phase()==1 ? MIRRORS : CORES, 120);
            if (action()==MIRRORS) lockLine(players);
        }
    }

    public boolean sheltered(LivingEntity p) {
        if (p.level()!=level()) return false;
        Vec3 from = getBoundingBox().getCenter(), to = p.getEyePosition();
        for (int i=0; i<6; i++) if (!lit(i) && covered(pier(i), from, to)) return true;
        return false;
    }
    private boolean covered(BlockPos base, Vec3 from, Vec3 to) {
        var column = new AABB(Vec3.atLowerCornerOf(base.offset(-1,0,-1)), Vec3.atLowerCornerOf(base.offset(2,10,2)));
        var hit = column.clip(from, to);
        if (hit.isEmpty() || column.contains(to)) return false;
        // Check the actual beam slice and its backing, not a single player-placed post.
        int y = Math.clamp((int)Math.floor(hit.get().y)-base.getY(), 0, 8);
        for (var pos : BlockPos.betweenClosed(base.offset(-1,y,-1), base.offset(1,y+1,1)))
        {
            var state = level().getBlockState(pos);
            if (!state.is(FirmamentRealm.PILLAR) && !state.is(FirmamentRealm.STONE) && !state.is(FirmamentRealm.BRICKS)) return false;
        }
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
        ModSounds.lucifer(this, "absorb");
        recover(.08f, 20);
        for (var p : players) {
            p.hurt(damageSources().mobAttack(this), p.getMaxHealth()*.30f);
            var v = p.position().subtract(position()).multiply(1,0,1).normalize();
            p.push(v.x*1.6, .46, v.z*1.6);
            p.hurtMarked = true;
        }
        enter(IDLE, 40);
    }

    private void lockLine(List<ServerPlayer> players) {
        var target = Collections.min(players, Comparator.comparingDouble(p -> distanceToSqr(p)));
        aim = target.getUUID();
        Vec3 delta = target.position().subtract(altar().above().getBottomCenter()).multiply(1,0,1);
        Vec3 dir = delta.lengthSqr()==0 ? Vec3.directionFromRotation(0,getYRot()) : delta.normalize();
        setYRot((float)Math.toDegrees(Math.atan2(-dir.x, dir.z)));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        entityData.set(DEST, (action()==SWEEP ? dir.scale(16) : delta).toVector3f());
    }
    private void slash(List<ServerPlayer> players) {
        var lane = lineEnd().subtract(lineOrigin());
        for (var p : players) {
            double t = Math.clamp(p.position().subtract(lineOrigin()).dot(lane)/lane.lengthSqr(),0,1);
            if (planar(p.position(), lineOrigin().add(lane.scale(t))) <= SWEEP_RADIUS*SWEEP_RADIUS && hasLineOfSight(p))
                p.hurt(new DamageSource(level().holderOrThrow(com.sincrown.pride.Pride.PIERCE), this), attack()*.72f);
        }
    }
    private void interference(List<ServerPlayer> players) {
        var effects = List.of(net.minecraft.world.effect.MobEffects.HUNGER, net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN,
                net.minecraft.world.effect.MobEffects.DIG_SLOWDOWN, net.minecraft.world.effect.MobEffects.CONFUSION,
                net.minecraft.world.effect.MobEffects.WEAKNESS, net.minecraft.world.effect.MobEffects.DARKNESS);
        int index = (100-remaining)/20;
        if (lit(index)) for (var p : players)
            p.addEffect(new net.minecraft.world.effect.MobEffectInstance(effects.get(index), 50));
    }
    private void act(List<ServerPlayer> players) {
        --remaining;
        switch (action()) {
            case IDLE -> { if (remaining==0) nextAttack(players); }
            case MIRRORS -> {
                if (remaining==0) absorb(players);
                else if (remaining%40==10) {
                    Vec3 at = lineEnd();
                    ((ServerLevel)level()).sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                            at.x, at.y+4, at.z, 110, .33, 3, .33, .02);
                    ModSounds.firmament(this, "ray");
                    for (var p : players) if (planar(at,p.position())<=2.56 && hasLineOfSight(p)) strike(p,.72f);
                } else if (remaining%40==0) lockLine(players);
            }
            case CORES -> {
                if (remaining%20==0) interference(players);
                if (remaining==0) {
                    // Close the interrupt window before retaliation from the impact can re-enter it.
                    enter(SKYFALL, 30);
                    for (var p : players) if (!sheltered(p)) strike(p, 1.65f);
                }
            }
            case STAGGER, SKYFALL -> { if (remaining==0) enter(IDLE, 40); }
            case SWEEP -> {
                if (remaining%20==0) slash(players);
                if (!isAlive()) return;
                if (remaining==0) enter(IMBALANCE, 50);
                else if (remaining%20==0) lockLine(players);
            }
            case IMBALANCE -> { if (remaining==0) enter(JUDGMENT, 30); }
            case JUDGMENT -> {
                if (remaining==0) {
                    Vec3 center = altar().getCenter();
                    boolean hit = false;
                    for (var p : players) if (planar(p.position(),center)<=JUDGMENT_RADIUS*JUDGMENT_RADIUS)
                        hit |= p.hurt(damageSources().mobAttack(this), p.getMaxHealth()*.85f);
                    if (isAlive() && hit) recover(.05f, 18);
                    enter(IDLE, 40);
                }
            }
        }
    }
    @Override protected void customServerAiStep() {
        if (!initialized) initialize(blockPosition().below());
        setDeltaMovement(Vec3.ZERO);
        var center = altar().above().getBottomCenter();
        if (distanceToSqr(center)>.0001) teleportTo(center.x, center.y, center.z);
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
            ModSounds.lucifer(this, "phase");
            nextAttack(players);
        } else act(players);
        if (isAlive()) bars(players);
    }
    private void bars(List<ServerPlayer> players) {
        life.setProgress(Math.clamp(getHealth()/getMaxHealth(),0f,1f));
        var name = getDisplayName().copy().append(Component.translatable("firmament.sincrown.phase"+phase()));
        if (getAbsorptionAmount()>0) name.append(Component.translatable("boss.sincrown.guard", (int)Math.ceil(getAbsorptionAmount())));
        life.setName(name);
        cast.setVisible(action()!=IDLE);
        if (action()!=IDLE) {
            cast.setProgress(remaining/(float)duration);
            String key = action()==STAGGER ? "stagger"+phase() : action().name().toLowerCase(Locale.ROOT);
            cast.setName(Component.translatable("firmament.sincrown."+key, Math.ceil(remaining/2.)/10,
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
        ModSounds.lucifer(this, "death");
        if (contributors.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        LuciferRewards.complete(level, Set.copyOf(contributors.keySet()));
    }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation.lucifer.";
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
        tag.putFloat("destX", entityData.get(DEST).x);
        tag.putFloat("destZ", entityData.get(DEST).z);
        tag.put("links", ids(links));
        tag.putInt("lights", entityData.get(LIGHTS));
        tag.putFloat("facing", getYRot());
        if (aim!=null) tag.putUUID("aim", aim);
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
        entityData.set(DEST, new Vector3f(tag.getFloat("destX"), 0, tag.getFloat("destZ")));
        entityData.set(LIGHTS, tag.getInt("lights"));
        setYRot(tag.getFloat("facing"));
        setYBodyRot(getYRot());
        setYHeadRot(getYRot());
        aim = tag.hasUUID("aim") ? tag.getUUID("aim") : null;
        links.clear();
        for (var id : tag.getList("links", Tag.TAG_INT_ARRAY)) links.add(NbtUtils.loadUUID(id));
        contributors.clear();
        var credit = tag.getCompound("contributors");
        for (String key : credit.getAllKeys()) if (credit.getFloat(key)>0) contributors.put(UUID.fromString(key), credit.getFloat(key));
    }
}
