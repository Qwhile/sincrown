package com.sincrown.pride;

import com.sincrown.SinCrown;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.*;
import com.sincrown.network.PrideHudPayload;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import net.neoforged.bus.api.*;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.apache.commons.lang3.mutable.MutableFloat;
import static com.sincrown.sin.SinType.PRIDE;

public final class Pride {
    private static final Supplier<AttachmentType<KarmaWindow>> WINDOW = SinData.TYPES.register("pride_karma",
            () -> AttachmentType.builder(KarmaWindow::new).serialize(KarmaWindow.CODEC).copyOnDeath().build());
    private static final Supplier<AttachmentType<Long>> GUARD = SinData.TYPES.register("pride_guard",
            () -> AttachmentType.builder(() -> 0L).serialize(com.mojang.serialization.Codec.LONG).copyOnDeath().build());
    public static long guardRemaining(ServerPlayer p) { return Math.max(0,p.getData(GUARD)-now(p)); }
    private static final Supplier<AttachmentType<Pride>> STATE = SinData.TYPES.register("pride_state",
            () -> AttachmentType.builder(Pride::new).build());
    private static final class Contact {
        final Map<UUID, Long> touched = new HashMap<>();
        final Set<UUID> contributors = new HashSet<>();
        long exposed;
    }
    private static final Supplier<AttachmentType<Contact>> CONTACT = SinData.TYPES.register("pride_contact",
            () -> AttachmentType.builder(Contact::new).build());
    private long contempt, parryUntil, step, edict, throne, nextAttack, nextWitness, nextCap, nextEcho, shieldEnd;
    private float overflow, shield;
    private int armor;
    private long armorUntil, nextHeal;
    private int activeArmor(long time) { return time < armorUntil ? armor : 0; }
    private final Set<SinType> invoked = EnumSet.noneOf(SinType.class);
    private PrideHudPayload last;
    private Pride() {}
    private static Pride of(ServerPlayer p) { return p.getData(STATE); }
    private static long now(ServerPlayer p) { return p.server.overworld().getGameTime(); }
    private static boolean knows(ServerPlayer p, String id) { return p.getData(SinData.PLAYER).hasSkill(PRIDE,id); }
    public static boolean awake(ServerPlayer p) {
        return p.server.isSameThread() && p.isAlive() && !p.isSpectator() && knows(p,"pride_awakening");
    }
    public static void clear(ServerPlayer p) { p.removeData(STATE); }
    public static double curve(SinData data) {
        int k = data.paths().get(PRIDE).karma();
        double bonus = KarmaScaling.rawBonus(k);
        if (k > 1100 && data.hasSkill(PRIDE,"absolute_contempt")) bonus = .4 + (bonus - .4) * 1.5;
        return bonus / .4;
    }
    private static int empty(ServerPlayer p) {
        if (!knows(p,"solitary_sovereign")) return 0;
        return top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(p).flatMap(i -> i.getStacksHandler(SinSlots.MARK))
                .map(slots -> {
                    int count = 0;
                    for (int i=0; i<slots.getSlots(); i++) if (slots.getActiveStates().get(i)
                            && slots.getStacks().getStackInSlot(i).isEmpty()) count++;
                    return count;
                }).orElse(0);
    }
    public static float shield(ServerPlayer p) {
        var s = of(p);
        return s.shieldEnd > now(p) ? s.shield : 0;
    }
    static float cap(ServerPlayer p) {
        if (of(p).throne > now(p)) return .15f;
        return (float)(Math.max(.15, .38 - .18 * curve(p.getData(SinData.PLAYER)) - .015 * empty(p))
                + (of(p).edict > now(p) ? .08 : 0));
    }
    static float percent(ServerPlayer p) {
        return (float)((Math.min(.075, .02 + .035 * curve(p.getData(SinData.PLAYER))) + .006 * empty(p))
                * (of(p).edict > now(p) ? 1.6 : 1) * scale());
    }
    private static float scale() { return SinCrownConfig.PRIDE_POWER.get().floatValue(); }
    private static float attack(ServerPlayer p) { return (float)p.getAttributeValue(Attributes.ATTACK_DAMAGE); }
    static float budget(ServerPlayer p) { return (float)(attack(p) * 4.5 * KarmaScaling.primary(p,PRIDE) * scale()); }
    private static void gain(ServerPlayer p, int amount) {
        int paid = p.getData(WINDOW).claim(now(p), amount, 40, 60);
        if (paid > 0) SinEngine.karma(p,PRIDE,paid,true);
    }
    public static void resonance(ServerPlayer p, Set<SinType> paths) {
        if (!awake(p)) return;
        var s = of(p);
        if (s.throne > now(p)) s.invoked.addAll(paths);
        if (s.nextEcho <= now(p)) {
            s.nextEcho = now(p)+40;
            gain(p,5);
        }
    }
    public static void touch(ServerPlayer p, LivingEntity target) {
        if (target == p || !p.server.isSameThread()) return;
        var hits = target.getData(CONTACT).touched;
        hits.values().removeIf(t -> t <= now(p));
        hits.put(p.getUUID(), now(p)+200);
    }
    public static void realmVictory(net.minecraft.server.MinecraftServer server, Set<UUID> winners) {
        for (var id : winners) {
            for (var level : server.getAllLevels()) {
                if (level.getPlayerByUUID(id) instanceof ServerPlayer p && awake(p)) {
                    gain(p,25);
                    break;
                }
            }
        }
    }
    private static boolean realmLord(LivingEntity e) {
        return e instanceof com.sincrown.envy.FacelessMimic || e instanceof com.sincrown.treasury.GildedSovereign
                || e instanceof com.sincrown.fissure.BloodFurnaceBehemoth || e instanceof com.sincrown.banquet.StarEaterBeelzebub
                || e instanceof com.sincrown.slumber.Belphegor || e instanceof com.sincrown.garden.Asmodeus
                || e instanceof com.sincrown.firmament.Lucifer;
    }
    private static void death(LivingDeathEvent event) {
        var e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        Contact c = e.hasData(CONTACT) ? e.getData(CONTACT) : new Contact();
        if (!realmLord(e) && !c.contributors.isEmpty()) realmVictory(level.getServer(),c.contributors);
        for (var p : level.players()) {
            if (p == e || !awake(p) || of(p).nextWitness > now(p) || c.touched.getOrDefault(p.getUUID(),0L) > now(p)) continue;
            int radius = PrideItems.crown(p) ? 64 : 48;
            if (p.distanceToSqr(e) > radius*radius) continue;
            of(p).nextWitness = now(p)+30;
            gain(p, e instanceof Player || SinTargets.isElite(e) ? 10 : 4);
            ModSounds.pride(p,"witness");
            if (knows(p,"cold_witness")) {
                p.heal(p.getMaxHealth()*.12f);
                SinEngine.update(p,d -> d.update(PRIDE,d.paths().get(PRIDE).refund(now(p),30,null)));
            }
        }
    }
    private static void incoming(LivingIncomingDamageEvent event) {
        var e = event.getEntity();
        if (!(e.level() instanceof ServerLevel level)) return;
        if (e.hasData(CONTACT) && e.getData(CONTACT).exposed > level.getGameTime()) event.setAmount(event.getAmount()*1.15f);
        if (!(e instanceof ServerPlayer p) || !awake(p)) return;
        event.addReductionModifier(Reduction.ARMOR, (container, amount) -> 0);
        event.addReductionModifier(Reduction.MOB_EFFECTS, (container, amount) -> 0);
        event.addReductionModifier(Reduction.ENCHANTMENTS, (container, amount) -> 0);
    }
    // Re-evaluate only the retained enchantments: vanilla's local damage can be zero at Resistance V.
    private static void before(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !awake(p)) return;
        var src = event.getSource();
        if (src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        float raw = event.getNewDamage();
        var s = of(p);
        long time = now(p);
        // Only armor earned through attacks counts, without equipment toughness.
        int armor = s.activeArmor(time);
        if (armor > 0 && !src.is(DamageTypeTags.BYPASSES_ARMOR))
            raw = CombatRules.getDamageAfterAbsorb(p,raw,src,armor,0);
        if (!src.is(DamageTypeTags.BYPASSES_EFFECTS) && !src.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
            MutableFloat protection = new MutableFloat();
            EnchantmentHelper.runIterationOnEquipment(p, (key, rank, slot) -> {
                if (!key.is(Enchantments.PROTECTION) && !key.is(Enchantments.FIRE_PROTECTION)
                        && !key.is(Enchantments.BLAST_PROTECTION) && !key.is(Enchantments.PROJECTILE_PROTECTION))
                    key.value().modifyDamageProtection(p.serverLevel(),rank,slot.itemStack(),p,src,protection);
            });
            raw = CombatRules.getDamageAfterMagicAbsorb(raw,protection.floatValue());
        }
        float limit = p.getMaxHealth()*cap(p);
        if (raw > limit) {
            s.contempt = time+40;
            if (s.step > time) s.overflow = Math.min(budget(p),s.overflow + (raw-limit)*.4f);
            if (PrideItems.blade(p)) p.getCooldowns().removeCooldown(PrideItems.BLADE.get());
            if (s.nextCap <= time) { s.nextCap = time+40; gain(p,4); }
            ModSounds.pride(p,"cap");
            raw = limit;
        } else if (raw < .1f*p.getMaxHealth() && knows(p,"scorn_the_trivial")) raw *= .6f;
        // A charged hit prepares one parry. It cannot block hazards or accumulate charges.
        if (s.parryUntil > time && src.getEntity() instanceof Mob attacker && SinTargets.eligible(p,attacker)) {
            s.parryUntil = 0;
            raw *= .22f;
        }
        if (s.shieldEnd > time) {
            float used = Math.min(raw,s.shield);
            s.shield -= used;
            raw -= used;
        }
        event.setNewDamage(raw);
    }
    public static boolean aegis(ServerPlayer p, float amount) {
        if (!awake(p) || !knows(p,"crown_aegis") || !SinDamage.positive(amount)) return false;
        var s = of(p);
        s.shield = Math.min(64,amount + (s.shieldEnd > now(p) ? s.shield : 0));
        s.shieldEnd = now(p)+120;
        return true;
    }
    public static final ResourceKey<DamageType> PIERCE = ResourceKey.create(Registries.DAMAGE_TYPE,SinCrown.id("pride_pierce"));
    private static final class Pierce extends SinResonanceManager.ReactionDamage {
        Pierce(ServerPlayer p) { super(p.registryAccess().holderOrThrow(PIERCE),p,true); }
    }
    private static boolean pierce(ServerPlayer p, LivingEntity target, float amount) {
        if (!SinDamage.positive(amount) || !SinTargets.canTarget(p,target)) return false;
        var source = new Pierce(p);
        if (target instanceof EnderDragon dragon) return dragon.hurt(dragon.head,source,amount);
        return target.hurt(source,amount);
    }
    // Bound the percentage component before applying the skill multiplier. Keep step overflow separate.
    private static float judgment(ServerPlayer p, LivingEntity target) {
        float atk = attack(p)*scale();
        float ceiling = Math.max(4.5f*scale(), atk * (.64f + 1.6f * (float)(KarmaScaling.primary(p,PRIDE)-1)));
        if (of(p).edict > now(p)) ceiling *= 1.2f;
        float damage = Math.clamp(percent(p)*target.getMaxHealth(), .60f*atk, ceiling);
        // Replace missing mark triggers while the throne is active, without multiplying a full mark loadout.
        return of(p).throne > now(p) && SinResonanceManager.worn(p).isEmpty() ? damage * 1.65f : damage;
    }
    private static void strike(ServerPlayer p, LivingEntity target, float multiplier, boolean basic) {
        var s = of(p);
        long time = now(p);
        float bonus = s.overflow;
        s.overflow = 0;
        if (!basic || time >= s.nextAttack && p.getAttackStrengthScale(.5f) >= .9f) {
            if (basic) {
                s.nextAttack = time + (PrideItems.blade(p) ? 8 : 10);
                if (SinTargets.rewards(p,target)) {
                    s.parryUntil = time + 20;
                    s.armor = Math.min(6,s.activeArmor(time) + 2);
                    s.armorUntil = time + 100;
                    if (time >= s.nextHeal && p.getHealth() < p.getMaxHealth()) {
                        s.nextHeal = time + 60;
                        p.heal(1);
                    }
                }
            }
            bonus += judgment(p,target)*multiplier;
        }
        pierce(p,target,Math.min(budget(p),bonus));
        if (s.throne > time && target.isAlive()) force(p,target);
    }
    private static void after(LivingDamageEvent.Post event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)
                || !(event.getNewDamage()>0 || event.getReduction(Reduction.ABSORPTION)>0)) return;
        var e = event.getEntity();
        touch(p,e);
        if (SinTargets.isBoss(e) && SinTargets.eligible(p,e)) e.getData(CONTACT).contributors.add(p.getUUID());
        if (awake(p) && event.getSource().is(DamageTypes.PLAYER_ATTACK) && SinTargets.canTarget(p,e)) strike(p,e,1,true);
    }
    static List<LivingEntity> line(ServerPlayer p, double length) {
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(length));
        Vec3 stop = p.level().clip(new ClipContext(eye,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getLocation();
        return p.level().getEntitiesOfClass(LivingEntity.class,new AABB(eye,stop).inflate(.4), e ->
                SinTargets.canTarget(p,e) && p.hasLineOfSight(e) && (e.getBoundingBox().inflate(.32).contains(eye)
                        || e.getBoundingBox().inflate(.32).clip(eye,stop).isPresent()));
    }
    static void slash(ServerPlayer p, boolean verdict) {
        boolean bonus = !verdict && PrideItems.ascended(p.getMainHandItem());
        double length = verdict ? 7.5 : bonus ? 16 : 12;
        for (var e : line(p,length)) {
            boolean expose = verdict && e.getHealth() > p.getHealth();
            if (pierce(p,e,attack(p)*(verdict ? 1.5f : 1)*scale()) && bonus) {
                var worn = SinResonanceManager.worn(p);
                if (!worn.isEmpty()) force(p,e,List.of(worn.get(p.getRandom().nextInt(worn.size()))));
                bonus = false;
            }
            if (awake(p) && e.isAlive()) strike(p,e,verdict ? 2.2f : 1.3f,false);
            if (expose && e.isAlive()) { touch(p,e); e.getData(CONTACT).exposed = now(p)+60; }
        }
        var eye = p.getEyePosition();
        var dir = p.getLookAngle();
        var end = p.level().clip(new ClipContext(eye,eye.add(dir.scale(length)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        for (double i=.4; i<eye.distanceTo(end.getLocation()); i+=.3) {
            var at = eye.add(dir.scale(i));
            p.serverLevel().sendParticles(ParticleTypes.END_ROD,at.x,at.y,at.z,2,.07,.14,.07,.01);
        }
        ModSounds.pride(p,verdict ? "verdict" : "blade");
    }
    static Vec3 destination(ServerPlayer p) {
        var dir = p.getLookAngle().normalize();
        var eye = p.getEyePosition();
        var hit = p.level().clip(new ClipContext(eye,eye.add(dir.scale(16)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
        var start = p.position();
        // A floor hit marks the feet's destination. Moving the feet along the eye ray hits the floor immediately.
        var delta = hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP
                ? hit.getLocation().subtract(start) : hit.getLocation().subtract(eye);
        if (delta.y < 0 && p.onGround() && hit.getLocation().y >= start.y - 1e-6) {
            delta = new Vec3(delta.x,0,delta.z);
        }
        int steps = (int)Math.ceil(delta.length()*8);
        var result = start;
        for (int i=1; i<=steps; i++) {
            var offset = delta.scale((double)i/steps);
            var box = p.getBoundingBox().move(offset);
            if (!p.level().getWorldBorder().isWithinBounds(box) || box.minY < p.level().getMinBuildHeight()
                    || box.maxY > p.level().getMaxBuildHeight() || !p.level().noCollision(p,box)) break;
            if (!p.level().containsAnyLiquid(box)) result = start.add(offset);
        }
        return result;
    }
    private static void force(ServerPlayer p, LivingEntity e) {
        force(p,e,SinResonanceManager.worn(p));
    }
    private static void force(ServerPlayer p, LivingEntity e, List<SinType> marks) {
        if (e != null) touch(p,e);
        if (of(p).throne > now(p)) of(p).invoked.addAll(marks);
        float power = (float)SinWorldData.get(p.server).markMultiplier(p);
        for (var mark : marks) {
            if (e != null) SinResonanceManager.proc(p,e,mark);
            switch (mark) {
                case ENVY -> com.sincrown.envy.EnvyCombat.forceMark(p,e,true);
                case GREED -> com.sincrown.greed.GreedCombat.forceMark(p,e);
                case LUST -> com.sincrown.lust.LustState.of(p).forceMark(e);
                case SLOTH -> com.sincrown.sloth.SlothDamage.forceMark(p,e);
                case GLUTTONY -> com.sincrown.gluttony.GluttonyState.shield(p,4*power);
                case WRATH -> {
                    if (e != null) pierce(p,e,attack(p)*com.sincrown.wrath.WrathState.power(p).attack()*scale());
                    else com.sincrown.wrath.WrathState.ward(p,2*power);
                }
                default -> { }
            }
        }
        if (e != null) SinResonanceManager.hit(p,e);
    }
    public static Runnable prepare(ServerPlayer p,String id) {
        if (!awake(p) || !knows(p,id)) return null;
        var s = of(p);
        return switch (id) {
            case "imperial_verdict" -> () -> slash(p,true);
            case "disdainful_step" -> {
                var to = destination(p);
                if (p.isPassenger() || to.distanceToSqr(p.position()) < .01) yield null;
                yield () -> {
                    p.teleportTo(to.x,to.y,to.z);
                    p.fallDistance = 0;
                    s.step = now(p)+50;
                    p.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
                    ModSounds.pride(p,"step");
                };
            }
            case "edict_of_hubris" -> () -> {
                s.edict = now(p)+100;
                var target = nearby(p).stream().min(Comparator.comparingDouble(p::distanceToSqr));
                force(p,target.orElse(null));
                ModSounds.pride(p,"edict");
            };
            case "eclipse_throne" -> () -> {
                s.throne = now(p)+240;
                s.invoked.clear();
                s.invoked.add(PRIDE);
                CrossSkills.crown(p,PRIDE,s.throne);
                ModSounds.pride(p,"throne");
            };
            default -> null;
        };
    }
    private static List<LivingEntity> nearby(ServerPlayer p) {
        return p.level().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(14),
                e -> SinTargets.canTarget(p,e) && p.distanceToSqr(e)<=196 && p.hasLineOfSight(e));
    }
    public static boolean finish(ServerPlayer p) {
        if (!awake(p) || of(p).throne == 0) return false;
        var s = of(p);
        s.throne = 0;
        CrossSkills.closeCrown(p,PRIDE);
        int count = s.invoked.size();
        s.invoked.clear();
        for (var e : nearby(p)) pierce(p,e,Math.min(budget(p),judgment(p,e))*count);
        ModSounds.pride(p,"finale");
        return true;
    }
    private static void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || !awake(p)) return;
        var s = of(p);
        long time = now(p);
        if (s.throne > 0 && time >= s.throne) finish(p);
        if (s.throne > time && time%3 == 0) {
            for (int i=0; i<16; i++) {
                double a = i*Math.PI/8 + time*.025;
                p.serverLevel().sendParticles(ParticleTypes.END_ROD,p.getX()+14*Math.cos(a),p.getY()+.2,
                        p.getZ()+14*Math.sin(a),1,0,.15,0,.02);
            }
        }
        var hud = new PrideHudPayload(cap(p),percent(p),s.contempt,s.overflow,s.throne,shield(p),s.activeArmor(time));
        if (!hud.equals(s.last)) {
            s.last = hud;
            PacketDistributor.sendToPlayer(p,hud);
        }
    }
    public static void register(IEventBus modBus) {
        PrideItems.COMPONENTS.register(modBus);
        PrideItems.ITEMS.register(modBus);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre e) -> {
            if (!(e.getEntity() instanceof ServerPlayer p) || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                    || e.getNewDamage() <= p.getMaxHealth()*.4f || p.getData(SinData.PLAYER).main().orElse(PRIDE)==PRIDE
                    || guardRemaining(p)>0 || !SinSlots.equipped(p,SinSlots.MARK,PrideItems.MARK.get())) return;
            e.setNewDamage(p.getMaxHealth()*.4f);
            p.setData(GUARD,now(p)+300);
            ModSounds.pride(p,"cap");
        });
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((ArmorHurtEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && awake(p)) e.setCanceled(true);
        });
        bus.addListener(Pride::incoming);
        bus.addListener(EventPriority.HIGHEST,Pride::before);
        bus.addListener(EventPriority.HIGHEST,Pride::after);
        bus.addListener(EventPriority.LOWEST,Pride::death);
        bus.addListener(Pride::tick);
        bus.addListener((LivingHealEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && awake(p) && of(p).contempt > now(p))
                e.setAmount(e.getAmount()*(PrideItems.crown(p) ? .8f : .6f));
        });
        bus.addListener((LivingKnockBackEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && awake(p) && of(p).step > now(p)) e.setCanceled(true);
        });
        bus.addListener((MobEffectEvent.Applicable e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getEffectSource() instanceof ServerPlayer ally && p != ally
                    && (p.isAlliedTo(ally) || p.getTeam() == null && ally.getTeam() == null)
                    && e.getEffectInstance().is(MobEffects.ABSORPTION) && aegis(p,4f*(1+e.getEffectInstance().getAmplifier()))) {
                touch(ally,p);
                e.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
            }
            if (e.getEntity() instanceof ServerPlayer p && awake(p) && of(p).step > now(p)
                    && e.getEffectInstance().is(MobEffects.MOVEMENT_SLOWDOWN)) e.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        });
        bus.addListener((MobEffectEvent.Added e) -> {
            if (e.getEffectSource() instanceof ServerPlayer owner) touch(owner,e.getEntity());
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) clear(p); });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) clear(p); });
    }
}
