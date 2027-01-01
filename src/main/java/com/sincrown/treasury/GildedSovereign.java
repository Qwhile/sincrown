package com.sincrown.treasury;

import static com.sincrown.treasury.GildedSovereign.Action.*;
import static com.sincrown.sin.SinType.GREED;
import com.sincrown.SinCrown;
import com.sincrown.data.*;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.*;
import com.sincrown.registry.*;
import com.sincrown.sin.SinEngine;
import com.sincrown.skill.SkillTrees;
import java.util.*;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import com.sincrown.config.BossScaling;
import com.sincrown.config.SinCrownConfig;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import software.bernie.geckolib.animation.*;

public final class GildedSovereign extends TreasuryMob implements Enemy, GreedEcho {
    public enum Action { ENTRY, DUEL, MAUL_COMBO, VOLLEY, SEIZE_GUARD, HEART_OPEN, SNAP_SHUT, BAIT, COUNTER_SWEEP, DOWN, STUN }
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(GildedSovereign.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACTION = SynchedEntityData.defineId(GildedSovereign.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LOCK_CRACKED = SynchedEntityData.defineId(GildedSovereign.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Long> HEART_END = SynchedEntityData.defineId(GildedSovereign.class, EntityDataSerializers.LONG);
    private static final DustParticleOptions GOLD = new DustParticleOptions(Vec3.fromRGB24(0xEDBF38).toVector3f(), 1.35f);
    private final ServerBossEvent life = new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
    private final ServerBossEvent cast = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
    private final TreasurySeizure seizure = new TreasurySeizure();
    private final Set<UUID> contributors = new HashSet<>();
    private BlockPos arena;
    private int party = 1, tier = 1, remaining = 40, specialDelay = 12, attackDelay, deserted;
    private int baitHits, coinDropsUsed, echoIndex;
    private float lockStrain, heartStrain;
    private boolean rewarded, ranged;
    private Vec3 axis = Vec3.ZERO;

    public GildedSovereign(EntityType<? extends GildedSovereign> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        cast.setVisible(false);
    }

    static AttributeSupplier attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 740).add(Attributes.ARMOR, 16)
                .add(Attributes.ARMOR_TOUGHNESS, 12).add(Attributes.MAX_ABSORPTION, 240)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.ATTACK_DAMAGE, 14.5)
                .add(Attributes.MOVEMENT_SPEED, .28).add(Attributes.FOLLOW_RANGE, 48).build();
    }

    static void listen() {
        TreasurySeizure.listen();
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GildedSovereign::limitDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, GildedSovereign::afterHit);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PHASE, 1);
        b.define(ACTION, ENTRY.ordinal());
        b.define(LOCK_CRACKED, false);
        b.define(HEART_END, 0L);
    }

    public int phase() { return entityData.get(PHASE); }
    public Action action() { return Action.values()[entityData.get(ACTION)]; }
    public boolean cracked() { return entityData.get(LOCK_CRACKED); }
    private int heartTicks() { return phase() == 3 ? 90 : 120; }
    public double heartProgress() {
        return Math.clamp(1 - (entityData.get(HEART_END) - level().getGameTime()) / (double)heartTicks(), 0, 1);
    }
    @Override public double points(GreedStat stat, int tier) { return Math.clamp(tier + 1, 3, 5); }
    @Override public String echoSkill(boolean rotate) {
        if (!(level() instanceof ServerLevel)) return "";
        int i = echoIndex;
        echoIndex = (echoIndex + 1) % 3;
        return switch (i) { case 0 -> "plunder_hand"; case 1 -> "midas_touch"; default -> "hoard_vortex"; };
    }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isInvulnerableTo(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && (action() == ENTRY || source.getEntity() == this || super.isInvulnerableTo(source));
    }

    void initialize(BlockPos altar) {
        arena = altar.immutable();
        scale(fighters().size());
        setHealth(getMaxHealth());
    }

    @Override public double getAttributeValue(Holder<Attribute> attribute) {
        double value = super.getAttributeValue(attribute);
        return attribute.equals(Attributes.MAX_HEALTH) ? SinCrownConfig.bossHealth(this, value) : value;
    }

    private float heartThreshold() { return getMaxHealth() * (.14f - .008f * (party - 1)); }

    private void scale(int count) {
        float previousThreshold = heartThreshold();
        float previous = getMaxHealth(), ratio = getHealth()/previous;
        party = Math.clamp(count, 1, 4);
        tier = SinWorldData.get(level().getServer()).tier();
        BossScaling.SOVEREIGN.apply(this, tier, party, phase() == 3 ? 1.28 : 1);
        getAttribute(Attributes.ARMOR).setBaseValue(phase()==3 ? 22 : 16);
        getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(phase()==3 ? .35 : .28);
        lockStrain *= getMaxHealth()/previous;
        heartStrain *= heartThreshold()/previousThreshold;
        setHealth(ratio*getMaxHealth());
    }

    private boolean eligible(ServerPlayer p) {
        return arena != null && p.level() == level() && p.isAlive() && !p.isSpectator() && !p.isCreative()
                && !isAlliedTo(p) && p.distanceToSqr(arena.getCenter()) <= 48*48;
    }

    private List<ServerPlayer> fighters() {
        return ((ServerLevel)level()).getPlayers(this::eligible);
    }

    void announce() { tell("entry", tier, party); }
    private void tell(String key, Object... args) {
        var text = Component.translatable("treasury.sincrown."+key, args).withStyle(ChatFormatting.GOLD);
        for (var p : fighters()) p.displayClientMessage(text, true);
    }

    private void enter(Action next, int ticks) {
        if (action() == SEIZE_GUARD && next != SEIZE_GUARD) seizure.clear();
        if (action() == HEART_OPEN && next != HEART_OPEN) stopCharge();
        entityData.set(ACTION, next.ordinal());
        remaining = ticks;
        if (next == HEART_OPEN) entityData.set(HEART_END, level().getGameTime()+ticks);
        getNavigation().stop();
        setDeltaMovement(Vec3.ZERO);
        updateCast();
    }

    private void updateCast() {
        boolean guard = action()==SEIZE_GUARD;
        boolean heart = action()==HEART_OPEN;
        if (!guard && !heart && action()!=BAIT) { cast.setVisible(false); return; }
        cast.setColor(guard ? BossEvent.BossBarColor.YELLOW : BossEvent.BossBarColor.RED);
        float progress = guard ? 1-lockStrain/(getMaxHealth()*.08f) : remaining/(heart ? (float)heartTicks() : 40f);
        cast.setProgress(Math.clamp(progress, 0f, 1f));
        if (guard) cast.setName(Component.translatable("treasury.sincrown.lock", (int)Math.ceil(100*cast.getProgress())));
        else if (heart) cast.setName(Component.translatable("treasury.sincrown.heart", Math.ceil(remaining/2.)/10));
        else cast.setName(Component.translatable("treasury.sincrown.counter", baitHits));
        cast.setVisible(true);
    }

    private void updateBars() {
        life.setProgress(Math.clamp(getHealth()/getMaxHealth(),0f,1f));
        life.setColor(phase()==3 ? BossEvent.BossBarColor.RED : BossEvent.BossBarColor.YELLOW);
        if (tickCount%5 != 0 && tickCount>1) return;
        var title = getDisplayName().copy();
        if (getAbsorptionAmount()>0) title.append(Component.translatable("boss.sincrown.guard", (int)Math.ceil(getAbsorptionAmount())));
        if (action()==DOWN || action()==STUN) title.append(Component.translatable("boss.sincrown.down", remaining/20.));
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
        if (action()==HEART_OPEN) stopCharge();
        seizure.clear();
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
        ModSounds.greedBoss(this, ModSounds.GOLD_DEATH);
        if (contributors.isEmpty() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        var server = level.getServer();
        SinEngine.completeDimension(server, GREED, contributors);
        com.sincrown.pride.Pride.realmVictory(server, contributors);
        var world = SinWorldData.get(server);
        for (var id : contributors) {
            world.reserveGreed(id);
            var player = server.getPlayerList().getPlayer(id);
            if (player == null && level.getPlayerByUUID(id) instanceof ServerPlayer local) player = local;
            if (player != null) claim(player);
        }
        for (var p : fighters()) p.displayClientMessage(Component.translatable("treasury.sincrown.victory",
                contributors.size(), world.tier(p)).withStyle(ChatFormatting.GOLD), true);
    }

    public static void claim(ServerPlayer p) {
        if (!p.server.isSameThread() || !p.isAlive() || p.isRemoved() || p.isSpectator()) return;
        int count = SinWorldData.get(p.server).claimGreed(p.getUUID());
        if (count == 0) return;
        var ultimate = SkillTrees.get(GREED).get(PathProgress.SOVEREIGNTY);
        SinEngine.update(p, data -> data.defeatGreed().update(GREED,
                data.paths().get(GREED).grantCapstone(PathProgress.SOVEREIGNTY, ultimate == null ? 4 : ultimate.slot())));
        for (int i=0; i<count; i++) for (var item : List.of(GreedItems.MARK, GreedItems.CORE)) {
            var stack = new ItemStack(item.get());
            if (!p.addItem(stack)) {
                var drop = p.drop(stack, false);
                if (drop != null) drop.setTarget(p.getUUID());
            }
        }
        Milestones.refresh(p);
        GreedState.refresh(p);
        p.displayClientMessage(Component.translatable("treasury.sincrown.reward", count).withStyle(ChatFormatting.GOLD), false);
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

    private double facing(DamageSource source) {
        var from = source.getSourcePosition();
        return from == null ? 0 : Vec3.directionFromRotation(0, getYRot())
                .dot(from.subtract(position()).multiply(1,0,1).normalize());
    }

    // Pre follows armor but precedes absorption. Only the HP portion is subject to the phase floor.
    private static void limitDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof GildedSovereign b) || !(b.level() instanceof ServerLevel)
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float factor = switch (b.action()) {
            case SEIZE_GUARD -> b.facing(event.getSource()) > .2 && !event.getSource().is(DamageTypeTags.BYPASSES_ARMOR) ? .3f : 1;
            case HEART_OPEN -> 2;
            case DOWN -> 1.5f;
            case BAIT -> 1.6f;
            default -> 1;
        };
        float damage = event.getNewDamage()*factor;
        if (b.phase() < 3) {
            float floor = b.getMaxHealth()*(b.phase()==1 ? .65f : .3f);
            damage = com.sincrown.sloth.SlothDamage.limit(event, damage, floor);
        }
        event.setNewDamage(damage);
    }

    public void contribute(ServerPlayer p) {
        if (eligible(p)) contributors.add(p.getUUID());
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        boolean hit = super.hurt(source, amount);
        if (hit && source.getEntity() instanceof ServerPlayer p && amount > 0) contribute(p);
        return hit;
    }

    private static void afterHit(LivingDamageEvent.Post event) {
        if (!(event.getEntity() instanceof GildedSovereign b)
                || !(event.getSource().getEntity() instanceof ServerPlayer p) || !b.eligible(p)) return;
        float damage = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
        if (damage <= 0) return;
        b.contribute(p);
        if (!b.isAlive()) return;
        switch (b.action()) {
            case SEIZE_GUARD -> {
                if (b.facing(event.getSource()) < -.25) b.strainLock(p, damage*1.25f);
            }
            case HEART_OPEN -> {
                b.heartStrain += damage;
                if (b.heartStrain >= b.heartThreshold()) b.interrupt();
            }
            case BAIT -> {
                if (b.distanceToSqr(p) <= 4.5*4.5 && ++b.baitHits >= 3) b.counter(b.fighters());
            }
            default -> {}
        }
    }

    private void seize(List<ServerPlayer> players) {
        lockStrain = 0;
        entityData.set(LOCK_CRACKED, false);
        enter(SEIZE_GUARD, 140);
        specialDelay = 320 - 6*tier - 5*party;
        seizure.update(players);
        ModSounds.greedBoss(this, ModSounds.SEIZE);
        tell("seize");
    }

    public void fracture(ServerPlayer p) {
        if (action() == SEIZE_GUARD && isAlive() && eligible(p)) strainLock(p, getMaxHealth()*.04f);
    }

    private void strainLock(ServerPlayer p, float points) {
        contribute(p);
        lockStrain += points;
        entityData.set(LOCK_CRACKED, true);
        if (lockStrain < getMaxHealth()*.08f) return;
        enter(STUN, 45);
        invulnerableTime = 0;
        ModSounds.greedBoss(this, ModSounds.LOCK_BREAK);
        GreedCombat.ring(this, 2, 30);
        ward(p, 6);
        if (p.getData(SinData.PLAYER).main().orElse(null) != GREED) p.heal(2);
        if (coinDropsUsed < 3) {
            coinDropsUsed++;
            GreedCombat.drop(p, this, new ItemStack(Items.GOLD_NUGGET, 4));
            GreedCombat.drop(p, this, new ItemStack(GreedItems.COIN.get()));
        }
    }

    private static void ward(ServerPlayer p, int amount) {
        if (p.getData(SinData.PLAYER).main().orElse(null) == GREED) GreedState.bolster(p, amount, 0);
        else EnvyCombat.ward(p, amount);
    }

    private void heart() {
        home();
        heartStrain = 0;
        specialDelay = 280 - tier*8 - party*8;
        enter(HEART_OPEN, heartTicks());
        ModSounds.greedBoss(this, ModSounds.HEART_OPEN);
        warn();
    }

    private void warn() {
        for (var p : fighters()) {
            double distance = distanceTo(p);
            boolean danger = distanceToSqr(p) <= 36;
            p.displayClientMessage(Component.translatable(danger ? "treasury.sincrown.danger" : "treasury.sincrown.safe",
                    String.format(Locale.ROOT, "%.1f", distance), remaining/20.0)
                    .withStyle(danger ? ChatFormatting.RED : ChatFormatting.GOLD), true);
        }
    }

    private void stopCharge() {
        var packet = new ClientboundStopSoundPacket(SinCrown.id("greed_boss_heart_open"), SoundSource.HOSTILE);
        for (var p : life.getPlayers()) p.connection.send(packet);
    }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        String prefix = "animation.gilded_sovereign.";
        var idle = RawAnimation.begin().thenLoop(prefix+"idle");
        var walk = RawAnimation.begin().thenLoop(prefix+"walk");
        var maul = RawAnimation.begin().thenPlayAndHold(prefix+"maul_combo");
        var guard = RawAnimation.begin().thenPlayAndHold(prefix+"seize_guard");
        var heart = RawAnimation.begin().thenPlayAndHold(prefix+"heart_open");
        var snap = RawAnimation.begin().thenPlayAndHold(prefix+"snap_shut");
        var bait = RawAnimation.begin().thenPlayAndHold(prefix+"bait_stagger");
        var counter = RawAnimation.begin().thenPlayAndHold(prefix+"counter_sweep");
        var down = RawAnimation.begin().thenPlayAndHold(prefix+"staggered");
        controllers.add(new AnimationController<>(this, "body", 1, state -> {
            state.getController().setAnimationSpeed(action()==HEART_OPEN && phase()==3 ? 120./90 : 1);
            return state.setAndContinue(switch (action()) {
                case ENTRY, VOLLEY, SEIZE_GUARD -> guard;
                case DUEL -> state.isMoving() ? walk : idle;
                case MAUL_COMBO -> maul;
                case HEART_OPEN -> heart;
                case SNAP_SHUT -> snap;
                case BAIT -> bait;
                case COUNTER_SWEEP -> counter;
                case STUN, DOWN -> down;
            });
        }));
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
        tag.putInt("deserted", deserted);
        tag.putFloat("lockStrain", lockStrain);
        tag.putFloat("heartStrain", heartStrain);
        tag.putInt("baitHits", baitHits);
        tag.putInt("coinDropsUsed", coinDropsUsed);
        tag.putInt("echoIndex", echoIndex);
        tag.putBoolean("ranged", ranged);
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
        specialDelay = tag.getInt("specialDelay");
        attackDelay = tag.getInt("attackDelay");
        deserted = tag.getInt("deserted");
        lockStrain = tag.getFloat("lockStrain");
        heartStrain = tag.getFloat("heartStrain");
        baitHits = tag.getInt("baitHits");
        coinDropsUsed = tag.getInt("coinDropsUsed");
        echoIndex = tag.getInt("echoIndex");
        ranged = tag.getBoolean("ranged");
        rewarded = tag.getBoolean("rewarded");
        contributors.clear();
        for (var id : tag.getList("contributors", Tag.TAG_INT_ARRAY)) contributors.add(NbtUtils.loadUUID(id));
        Action saved;
        try { saved = Action.valueOf(tag.getString("action")); }
        catch (IllegalArgumentException ex) { saved = DUEL; }
        int ticks = tag.getInt("remaining");
        switch (saved) {
            case MAUL_COMBO, VOLLEY, SNAP_SHUT, COUNTER_SWEEP -> {
                saved = DUEL;
                ticks = 0;
                attackDelay = 20;
                specialDelay = Math.max(specialDelay, 25);
            }
            case HEART_OPEN, BAIT -> ticks = Math.max(20, ticks);
            default -> {}
        }
        entityData.set(LOCK_CRACKED, saved==SEIZE_GUARD && lockStrain>0);
        enter(saved, ticks);
    }

    private void interrupt() {
        enter(DOWN, 100);
        invulnerableTime = 0;
        ModSounds.greedBoss(this, ModSounds.GOLD_STAGGER);
        for (var p : fighters()) {
            p.heal(4);
            ward(p, 4);
        }
        tell("down");
    }

    private float attack() { return (float)getAttributeValue(Attributes.ATTACK_DAMAGE); }

    private void snap(List<ServerPlayer> players) {
        enter(SNAP_SHUT, 16);
        ModSounds.greedBoss(this, ModSounds.SNAP_SHUT);
        int hits = 0;
        for (var p : players) if (distanceToSqr(p) <= 36) {
            hits++;
            p.hurt(damageSources().mobAttack(this), attack()*1.95f);
            p.knockback(1.8, getX()-p.getX(), getZ()-p.getZ());
            p.push(0,.48,0);
            p.hurtMarked = true;
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1));
        }
        if (hits != 0) setAbsorptionAmount(32 + 12*hits);
    }

    private void counter(List<ServerPlayer> players) {
        enter(COUNTER_SWEEP, 18);
        ModSounds.greedBoss(this, ModSounds.COUNTER);
        for (var p : players) if (distanceToSqr(p) <= 4.5*4.5) {
            p.hurt(damageSources().mobAttack(this), attack()*1.55f);
            p.knockback(2, getX()-p.getX(), getZ()-p.getZ());
            p.hurtMarked = true;
        }
    }

    private void duel(List<ServerPlayer> players) {
        var p = players.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElseThrow();
        lookAt(p, 180, 75);
        setYHeadRot(getYRot());
        setYBodyRot(getYRot());
        if (specialDelay <= 0) {
            if (phase()==1) seize(players);
            else heart();
            return;
        }
        double distance = distanceToSqr(p);
        boolean visible = hasLineOfSight(p);
        if (distance > 10 || !visible) {
            if (tickCount%6 == 0 || getNavigation().isDone()) getNavigation().moveTo(p, 1.12);
        } else getNavigation().stop();
        if (--attackDelay > 0 || !visible || distance > 32*32) return;
        if (distance > 4.5*4.5 || ranged) {
            axis = p.getBoundingBox().getCenter().subtract(getEyePosition());
            ranged = false;
            enter(VOLLEY, 26);
            GreedCombat.ring(p, 1.5, 20);
        } else {
            ranged = true;
            axis = Vec3.directionFromRotation(0, getYRot());
            enter(MAUL_COMBO, phase()==3 ? 42 : 40);
            var level = (ServerLevel)level();
            for (int i=-16; i<=16; i++) {
                var at = position().add(axis.yRot(i*.07f).scale(4.5));
                level.sendParticles(GOLD, at.x, at.y+.1, at.z, 2, .04, .06, .04, 0);
            }
        }
    }

    private void volley() {
        for (int i=-3; i<=3; i++) {
            var shot = new SpectralArrow(level(), this, new ItemStack(Items.SPECTRAL_ARROW), null);
            shot.pickup = AbstractArrow.Pickup.DISALLOWED;
            shot.setBaseDamage(attack()*.37);
            var v = axis.yRot(i*.15f);
            shot.shoot(v.x, v.y + .007*v.horizontalDistanceSqr(), v.z, 2, 0);
            level().addFreshEntity(shot);
        }
        ModSounds.greedBoss(this, ModSounds.TAX_CAST);
    }

    private void maul(List<ServerPlayer> players, boolean heavy) {
        ModSounds.greedBoss(this, heavy ? ModSounds.WARDEN_SLAM : ModSounds.SLASH);
        for (var p : players) {
            var delta = p.position().subtract(position());
            if (delta.lengthSqr() > 4.5*4.5 || !hasLineOfSight(p)
                    || axis.dot(delta.multiply(1,0,1).normalize()) < Math.cos(1.12)) continue;
            p.hurt(damageSources().mobAttack(this), attack()*(heavy ? 1.24f : .84f));
        }
    }

    private void recover() {
        enter(DUEL, 0);
        attackDelay = (phase()==3 ? 22 : 35) - 2*tier - party;
    }

    private void transition(int phase) {
        entityData.set(PHASE, phase);
        entityData.set(LOCK_CRACKED, false);
        setAbsorptionAmount(0);
        scale(party);
        if (phase==2) heart();
        else {
            // A threshold-crossing interrupt still earns the whole stagger.
            if (action()!=DOWN) recover();
            specialDelay = 145;
            ModSounds.greedBoss(this, ModSounds.BURST);
            GreedCombat.ring(this, 3.5, 40);
            tell("rage");
        }
    }

    @Override protected void customServerAiStep() {
        if (arena == null) initialize(blockPosition().below());
        if (distanceToSqr(arena.getCenter()) > 19*19 || getY() < arena.getY()-2) home();
        var players = fighters();
        updateBars();
        if (players.isEmpty()) {
            getNavigation().stop();
            if (++deserted == 1 && action() != ENTRY) {
                recover();
                specialDelay = 30;
            }
            if (deserted >= 1200) discard();
            return;
        }
        deserted = 0;
        if (BossScaling.needsUpdate(this, tier, party, players.size())) {
            scale(players.size());
        }
        if (phase()==1 && getHealth() <= getMaxHealth()*.65f+.001f) { transition(2); return; }
        if (phase()==2 && getHealth() <= getMaxHealth()*.3f+.001f) transition(3);
        if (remaining > 0) remaining--;
        if (specialDelay > 0 && action()!=ENTRY) specialDelay--;
        switch (action()) {
            case ENTRY, DOWN, STUN, SNAP_SHUT, COUNTER_SWEEP -> { if (remaining == 0) recover(); }
            case DUEL -> duel(players);
            case SEIZE_GUARD -> {
                if (remaining == 0) recover();
                else seizure.update(players);
            }
            case HEART_OPEN -> {
                if (remaining == 0) snap(players);
                else if (remaining%10 == 0) warn();
            }
            case BAIT -> {
                if (remaining == 0) {
                    if (players.stream().anyMatch(p -> distanceToSqr(p) <= 4.5*4.5)) counter(players);
                    else recover();
                }
            }
            case VOLLEY -> {
                if (remaining == 12) volley();
                if (remaining == 0) recover();
            }
            case MAUL_COMBO -> {
                if (phase()==3) {
                    if (remaining==30 || remaining==18 || remaining==6) maul(players, remaining==6);
                    if (remaining==0) {
                        baitHits = 0;
                        enter(BAIT, 40);
                        tell("bait");
                    }
                } else {
                    if (remaining==28 || remaining==14) maul(players, remaining==14);
                    if (remaining==0) recover();
                }
            }
        }
        updateCast();
    }
}
