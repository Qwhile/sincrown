package com.sincrown.gluttony;

import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.registry.GluttonyItems;
import com.sincrown.sin.*;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.*;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import static com.sincrown.gluttony.GluttonyState.*;
import static com.sincrown.sin.SinType.GLUTTONY;

public final class GluttonyDamage {
    public static final ResourceKey<DamageType> MAW = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("gluttony_maw"));
    public static final ResourceKey<DamageType> ACID = ResourceKey.create(Registries.DAMAGE_TYPE, SinCrown.id("gluttony_acid"));
    private static final Supplier<AttachmentType<GluttonyDamage>> TARGET = SinData.TYPES.register("maw_wounds",
            () -> AttachmentType.builder(GluttonyDamage::new).build());
    private long vulnerable, corroded;
    private int lowest;

    static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(GluttonyDamage::incoming);
        bus.addListener(GluttonyDamage::hit);
        bus.addListener(EventPriority.LOWEST, GluttonyDamage::kill);
        bus.addListener((EntityTickEvent.Post event) -> {
            if (event.getEntity() instanceof LivingEntity e && e.hasData(TARGET)) {
                var t = e.getData(TARGET);
                if (t.corroded != 0 && t.corroded <= e.level().getGameTime()) {
                    t.corroded = 0;
                    var armor = e.getAttribute(Attributes.ARMOR);
                    if (armor != null) armor.removeModifier(SinCrown.id("acid_armor"));
                }
            }
        });
    }
    public static void corrode(LivingEntity e, int ticks) {
        var armor = e.getAttribute(Attributes.ARMOR);
        if (armor == null) return;
        var t = e.getData(TARGET);
        t.corroded = Math.max(t.corroded, e.level().getGameTime() + ticks);
        var id = SinCrown.id("acid_armor");
        if (armor.getModifier(id) == null) armor.addTransientModifier(new AttributeModifier(id, -6, AttributeModifier.Operation.ADD_VALUE));
    }
    static boolean strike(ServerPlayer p, LivingEntity e, float damage, boolean acid, boolean skill) {
        return strike(p, e, damage, acid, skill, false);
    }
    static boolean strike(ServerPlayer p, LivingEntity e, float damage, boolean acid, boolean skill, boolean bite) {
        if (!SinTargets.canTarget(p, e)) return false;
        var source = bite ? new com.sincrown.sin.CrossSkills.Impact(p, MAW, "devour_bite")
                : new DamageSource(p.registryAccess().holderOrThrow(acid ? ACID : MAW), p);
        boolean hit = e instanceof EnderDragon d ? d.hurt(d.head, source, damage) : e.hurt(source, damage);
        if (hit && skill) SinResonanceManager.skill(p, e, GLUTTONY);
        return hit;
    }
    static void bite(LivingEntity e) { e.getData(TARGET).vulnerable = e.level().getGameTime() + 80; }
    private static void incoming(LivingIncomingDamageEvent event) {
        if (event.getSource() instanceof com.sincrown.lust.LustTransferDamage) return;
        var e = event.getEntity();
        var source = event.getSource();
        if (!SinDamage.positive(event.getAmount())) return;
        if (e.hasData(TARGET) && e.getData(TARGET).vulnerable > e.level().getGameTime()) event.setAmount(event.getAmount()*1.15f);
        if (e instanceof ServerPlayer victim && source.getEntity() instanceof LivingEntity) {
            var s = of(victim);
            s.combat = now(victim)+120;
            if (event.getAmount() >= 6 && mass(victim) >= 40 && knows(victim, "unstoppable_mass") && s.nextShock <= now(victim)) {
                s.nextShock = now(victim)+120;
                shield(victim, 4);
                for (var mob : GluttonyCombat.enemies(victim, victim.position(), 3.5))
                    mob.knockback(1, victim.getX()-mob.getX(), victim.getZ()-mob.getZ());
            }
        }
        if (!(source.getEntity() instanceof ServerPlayer p) || !SinTargets.canTarget(p,e)) return;
        of(p).combat = now(p)+120;
        if (frenzy(p)) event.setAmount(event.getAmount()*1.15f);
        if (source instanceof SinResonanceManager.ReactionDamage) return;
        if (e.getHealth() < e.getMaxHealth()*.35f) event.setAmount(event.getAmount()*(1+.3f*passive(p,"apex_gorge")));
        float power = passive(p,"crushing_bulk");
        if (power == 0) return;
        if (!SinTargets.isBoss(e) && e.getBoundingBox().getSize() < .999 * targetScale(p)) {
            event.setAmount(event.getAmount()*(1+.22f*power));
            e.knockback(.55*power, p.getX()-e.getX(), p.getZ()-e.getZ());
        } else {
            if (of(p).nextBulk <= now(p)) {
                of(p).nextBulk = now(p)+30;
                shield(p, 3*power);
            }
            if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) event.addReductionModifier(DamageContainer.Reduction.ARMOR,
                    (damage, reduction) -> reduction*(1-.2f*power));
        }
    }
    private static void apex(ServerPlayer p) {
        float f = passive(p, "apex_gorge");
        if (f <= 0) return;
        p.heal((p.getMaxHealth()-p.getHealth())*.15f*f);
        SinEngine.update(p, d -> d.update(GLUTTONY, d.paths().get(GLUTTONY).shorten(now(p), .25*f)));
        if (awake(p)) of(p).fresh = now(p)+900;
    }
    private static void hit(LivingDamageEvent.Post event) {
        if (event.getSource() instanceof com.sincrown.lust.LustTransferDamage) return;
        var e = event.getEntity();
        var src = event.getSource();
        if (!(src.getEntity() instanceof ServerPlayer p) || !SinTargets.rewards(p, e) || !SinDamage.positive(event.getNewDamage())) return;
        if (SinTargets.isBoss(e) && knows(p,"apex_gorge")) {
            var t = e.getData(TARGET);
            int band = (int)Math.floor(10 * (1 - e.getHealth()/e.getMaxHealth()) + .00001);
            int before = (int)Math.floor(10 * (1 - (e.getHealth()+event.getNewDamage())/e.getMaxHealth()) + .00001);
            for (int i = Math.max(before, t.lowest); i < band; i++) apex(p);
            t.lowest = Math.max(t.lowest, band);
        }
        if (!SinDamage.weapon(src) || src.getDirectEntity() != p) return;
        var stack = p.getMainHandItem();
        if (stack.is(GluttonyItems.CLEAVER.get())) stack.set(GluttonyItems.ENERGY.get(), Math.min(100,stack.getOrDefault(GluttonyItems.ENERGY.get(),0)+6));
        if (awake(p) && of(p).nextMeat <= now(p)) {
            of(p).nextMeat = now(p)+80;
            GluttonyCombat.ember(p, e.position(), SinTargets.isElite(e));
            GluttonyFood.award(p, SinTargets.isElite(e) ? 8 : 3);
        }
    }
    private static void kill(LivingDeathEvent event) {
        var e = event.getEntity();
        if (e instanceof ServerPlayer dead) clear(dead);
        if (event.getSource() instanceof com.sincrown.lust.LustTransferDamage) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer p) || !SinTargets.rewards(p, e)) return;
        if (!SinTargets.isBoss(e) && knows(p,"apex_gorge") && of(p).nextKillRefund <= now(p)) {
            of(p).nextKillRefund = now(p)+40;
            apex(p);
        }
        if (awake(p) && SinTargets.isElite(e)) {
            GluttonyFood.meat(p,true);
            GluttonyFood.award(p,8);
        }
        float mark = GluttonyFood.markPower(p);
        if (mark > 0) { p.heal(2*mark); shield(p, 3*mark); }
    }
}
