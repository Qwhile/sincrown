package com.sincrown.envy;

import com.sincrown.altar.AltarStructureValidator;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinEngine;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/** A breach above an intact altar brings a Rift inhabitant into the current world. */
public final class RiftEnemy extends MirrorMob implements Enemy {
    private final Map<UUID, Long> contributors = new HashMap<>();
    private final ServerBossEvent bar;
    private int tier = 1, party = 1, pulse = 100;
    private boolean rewarded;
    public RiftEnemy(EntityType<? extends RiftEnemy> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        bar = type == BOSS.get() ? new ServerBossEvent(getDisplayName(), BossEvent.BossBarColor.GREEN,
                BossEvent.BossBarOverlay.NOTCHED_10) : null;
    }

    public static void summon(ServerPlayer p, BlockPos pos, ItemStack payment) {
        var level = p.serverLevel();
        boolean boss = payment.is(EnvyItems.SHARD.get());
        int price = boss ? 4 : 1;
        if (!p.isAlive() || p.isSpectator() || !p.mayBuild() || !p.canInteractWithBlock(pos, .5)
                || !level.mayInteract(p, pos) || !(boss || payment.is(Items.AMETHYST_SHARD))) return;
        var structure = AltarStructureValidator.inspect(level, pos);
        if (!structure.complete()) { structure.hint(p); return; }
        if (level.getDifficulty() == Difficulty.PEACEFUL || payment.getCount() < price
                || !EnvyCombat.knows(p, "envy_awakening")
                || !level.getEntitiesOfClass(RiftEnemy.class, new AABB(pos).inflate(24), Entity::isAlive).isEmpty()) {
            p.displayClientMessage(Component.translatable("envy.sincrown.ritual"), true);
            return;
        }
        spawn(p,pos,payment,price,boss);
    }

    private static void spawn(ServerPlayer p, BlockPos pos, ItemStack payment, int price, boolean boss) {
        var level = p.serverLevel();
        var mob = new RiftEnemy(boss ? BOSS.get() : WISP.get(), level);
        mob.moveTo(pos.getX()+.5, pos.getY()+1, pos.getZ()+.5, p.getYRot()+180, 0);
        if (!level.noCollision(mob) || !level.isUnobstructed(mob) || !level.getWorldBorder().isWithinBounds(mob.getBoundingBox())) {
            p.displayClientMessage(Component.translatable("envy.sincrown.space"), true);
            return;
        }
        mob.tier = SinWorldData.get(p.server).tier(p);
        mob.scaleFight(1);
        mob.setHealth(mob.getMaxHealth());
        if (!p.isCreative()) mob.setTarget(p);
        if (!level.addFreshEntity(mob)) return;
        if (!p.isCreative()) payment.shrink(price);
        EnvyFx.ring(mob, 1.8, .1, boss ? EnvyFx.RAGE : EnvyFx.JADE, 28);
        ModSounds.envy(mob, boss ? ModSounds.ULTIMATE : ModSounds.SWAP);
    }

    private void scaleFight(int players) {
        party = Math.clamp(players, 1, 4);
        double scale = 1 + .16*(tier-1);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue((bar == null ? 64 : 380*(1+.6*(party-1)))*scale);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue((bar == null ? 6.4 : 12.8+1.12*(party-1))*scale);
    }

    void participate(ServerPlayer p) {
        if (bar == null || p.distanceToSqr(this) > 64*64) return;
        contributors.put(p.getUUID(), level().getGameTime());
        if (contributors.size() > party && party < 4 && isAlive()) {
            float oldMax = getMaxHealth();
            scaleFight(contributors.size());
            setHealth(getHealth() + getMaxHealth() - oldMax);
        }
    }

    void reward() {
        if (rewarded || !(level() instanceof ServerLevel level)) return;
        rewarded = true;
        if (bar == null) {
            spawnAtLocation(new ItemStack(EnvyItems.SHARD.get(), 2 + random.nextInt(2)));
            return;
        }
        bar.removeAllPlayers();
        for (var entry : contributors.entrySet()) {
            if (!(level.getPlayerByUUID(entry.getKey()) instanceof ServerPlayer player) || player.isSpectator()
                    || !player.isAlive() || distanceToSqr(player) > 64*64 || level.getGameTime()-entry.getValue() > 2400) continue;
            for (var item : List.of(EnvyItems.MARK, EnvyItems.CORE)) {
                var stack = new ItemStack(item.get());
                if (!player.addItem(stack)) {
                    var drop = player.drop(stack, false);
                    if (drop != null) drop.setTarget(player.getUUID());
                }
            }
            SinEngine.update(player, SinData::defeatEnvy);
            player.displayClientMessage(Component.translatable("envy.sincrown.cleared"), false);
            ModSounds.unlock(player);
        }
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        var list = new ListTag();
        contributors.forEach((id, time) -> {
            var record = new CompoundTag();
            record.putUUID("id", id);
            record.putLong("hit", time);
            list.add(record);
        });
        tag.put("contributors", list);
        tag.putInt("tier", tier);
        tag.putInt("party", party);
        tag.putBoolean("rewarded", rewarded);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        var list = tag.getList("contributors", Tag.TAG_COMPOUND);
        contributors.clear();
        for (int i=0; i<list.size(); i++) {
            var record = list.getCompound(i);
            contributors.put(record.getUUID("id"), record.getLong("hit"));
        }
        tier = Math.clamp(tag.getInt("tier"), 1, SinWorldData.MAX_TIER);
        party = Math.clamp(tag.getInt("party"), 1, 4);
        rewarded = tag.getBoolean("rewarded");
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.15, false));
        targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }
    @Override protected boolean shouldDespawnInPeaceful() { return true; }
    @Override public boolean doHurtTarget(Entity target) {
        triggerAnim("body", "slash");
        ModSounds.cast((ServerLevel)level(), this, bar == null ? 1.3f : .72f);
        return super.doHurtTarget(target);
    }
    @Override public void startSeenByPlayer(ServerPlayer p) {
        super.startSeenByPlayer(p);
        if (bar != null) bar.addPlayer(p);
    }
    @Override public void stopSeenByPlayer(ServerPlayer p) {
        super.stopSeenByPlayer(p);
        if (bar != null) bar.removePlayer(p);
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        if (bar == null) return;
        boolean rage = getHealth() <= getMaxHealth()*.5f;
        bar.setColor(rage ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.GREEN);
        bar.setProgress(getHealth()/getMaxHealth());
        if (getTarget() == null) return;
        if (--pulse == 24) ModSounds.envy(this, ModSounds.WARN);
        if (pulse <= 24 && pulse % 4 == 0)
            EnvyFx.ring(this, 5, .15, rage ? EnvyFx.RAGE : EnvyFx.JADE, 32);
        if (pulse > 0) return;
        pulse = rage ? 70 : 110;
        triggerAnim("body", "slash");
        ModSounds.envy(this, ModSounds.BURST);
        for (Player p : level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(5),
                p -> !p.isCreative() && !p.isSpectator() && distanceToSqr(p) <= 25 && hasLineOfSight(p) && !isAlliedTo(p))) {
            p.hurt(damageSources().mobAttack(this), (float)getAttributeValue(Attributes.ATTACK_DAMAGE) * (rage ? 1.2f : .85f));
            EnvyFx.arc(this, p);
        }
    }
}
