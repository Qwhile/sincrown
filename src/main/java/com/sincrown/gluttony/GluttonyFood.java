package com.sincrown.gluttony;

import com.mojang.serialization.Codec;
import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.data.SinWorldData;
import com.sincrown.registry.GluttonyItems;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.KarmaWindow;
import com.sincrown.sin.SinEngine;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.*;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.*;
import static com.sincrown.gluttony.GluttonyGrowth.UNITS_PER_POINT;
import static com.sincrown.gluttony.GluttonyState.*;
import static com.sincrown.sin.SinType.GLUTTONY;

public final class GluttonyFood {
    public interface Context {
        void sincrown$bind(ServerPlayer owner, ItemStack meal);
    }
    private static final Supplier<AttachmentType<Set<ResourceLocation>>> TASTED = SinData.TYPES.register("tasted_foods",
            () -> AttachmentType.<Set<ResourceLocation>>builder(() -> new HashSet<>()).serialize(
                    ResourceLocation.CODEC.listOf().<Set<ResourceLocation>>xmap(HashSet::new, List::copyOf)).copyOnDeath().build());
    private static final Supplier<AttachmentType<KarmaWindow>> WINDOW = SinData.TYPES.register("digestion_window",
            () -> AttachmentType.builder(KarmaWindow::new).serialize(KarmaWindow.CODEC).copyOnDeath().build());
    private static final Supplier<AttachmentType<Integer>> MEAL_REMAINDER = SinData.TYPES.register("meal_remainder",
            () -> AttachmentType.builder(() -> 0).serialize(Codec.intRange(0, UNITS_PER_POINT - 1)).copyOnDeath().build());
    private static final Set<Item> UNSAFE = Set.of(Items.CHICKEN, Items.ROTTEN_FLESH, Items.SPIDER_EYE,
            Items.PUFFERFISH, Items.POISONOUS_POTATO, Items.CHORUS_FRUIT);
    static void register() {
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Start e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getItem().getFoodProperties(p) != null)
                e.setDuration(duration(p, e.getDuration()));
        });
        NeoForge.EVENT_BUS.addListener((MobEffectEvent.Applicable e) -> {
            var effect = e.getEffectInstance().getEffect();
            if (e.getEntity() instanceof ServerPlayer p && knows(p, "iron_stomach")
                    && (effect == MobEffects.HUNGER || effect == MobEffects.CONFUSION))
                e.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        });
    }
    public static int duration(ServerPlayer p, int ticks) {
        float cut = (awake(p) ? relic(p) ? .625f : .5f : 0) + .2f * passive(p, "digestive_surge");
        return cut == 0 || ticks <= 6 ? ticks : Math.max(6, Math.round(ticks * (1 - Math.min(.78f, cut))));
    }
    public static void clamp(ServerPlayer p) {
        var food = p.getFoodData();
        if (food.getFoodLevel() > 19) food.setFoodLevel(19);
        if (food.getSaturationLevel() > 19) food.setSaturation(19);
    }
    public static float metabolism(ServerPlayer p) {
        if (!awake(p)) return 1;
        if (giant(p) || frenzy(p)) return 0;
        return 1.6f + .9f * (targetScale(p) - 1) + (of(p).combat > now(p) ? .35f : 0);
    }
    static void award(ServerPlayer p, int base) {
        if (!awake(p)) return;
        // Only combat drops/bites use this budget. Meals no longer compete with them.
        int paid = p.getData(WINDOW).claim(now(p), base, 25, 50);
        if (paid > 0) SinEngine.karma(p, GLUTTONY, paid, true);
    }
    private static void mealKarma(ServerPlayer p, ItemStack stack, ResourceLocation id, int nutrition) {
        int tastes = variety(p);
        boolean combat = of(p).combat > now(p) || p.getHealth() < p.getMaxHealth();
        int units = p.getData(MEAL_REMAINDER) + GluttonyGrowth.mealUnits(nutrition, tastes, combat,
                duration(p, stack.getUseDuration(p)));
        p.setData(MEAL_REMAINDER, units % UNITS_PER_POINT);
        int points = units / UNITS_PER_POINT;
        if (p.getData(TASTED).add(id)) points += GluttonyGrowth.firstTaste(nutrition, tastes);
        if (points > 0) SinEngine.karma(p, GLUTTONY, points, true);
    }
    static void digest(ServerPlayer p) {
        if (awake(p) && of(p).nextDigest <= now(p)) {
            of(p).nextDigest = now(p) + 60;
            SinEngine.karma(p, GLUTTONY, 3, true);
        }
        surge(p);
    }
    static void purify(ServerPlayer p) {
        float power = passive(p, "iron_stomach");
        if (power == 0) return;
        for (var effect : List.copyOf(p.getActiveEffects())) {
            if (effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL || !p.removeEffect(effect.getEffect())) continue;
            gain(p, 15);
            shield(p, 5*power);
            of(p).iron = now(p) + 100;
            digest(p);
            return;
        }
    }
    static float markPower(ServerPlayer p) {
        var type = p.getData(SinData.PLAYER).main().orElse(null);
        return type != null && type != GLUTTONY && GluttonyItems.mark(p) ? (float)SinWorldData.get(p.server).markMultiplier(p) : 0;
    }
    public static void onEat(ServerPlayer p, ItemStack stack, int nutrition, float saturation, int before) {
        if (nutrition <= 0 && saturation <= 0) return;
        if (awake(p)) {
            clamp(p);
            var s = of(p);
            var id = stack.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(stack.getItem());
            float overflow = Math.max(0, Math.min(before, 19) + nutrition - 19);
            taste(p, id, Math.max(1, overflow + .5f * Math.min(19, saturation)));
            if (id != null) mealKarma(p, stack, id, nutrition);
            if (now(p) >= s.nextHeal) {
                s.nextHeal = now(p) + 20;
                p.heal(Math.clamp(nutrition * .5f, 1, 4));
                ModSounds.maw(p, ModSounds.GULP);
            }
        } else if (before >= 20 && markPower(p) > 0) shield(p, Math.clamp(nutrition, 1, 6) * markPower(p));
        purify(p);
    }
    static void meat(ServerPlayer p, boolean elite) {
        if (!awake(p)) return;
        replenish(p, elite ? 6 : 3);
        taste(p, SinCrown.id("fresh_ember"), elite ? 16 : 8);
        p.heal(elite ? 5 : 3);
    }
    static void replenish(ServerPlayer p, int food) {
        var f = p.getFoodData();
        f.setFoodLevel(Math.min(awake(p) ? 19 : 20, f.getFoodLevel()+food));
    }
    public static boolean safe(ServerPlayer p, ItemStack stack) {
        if (stack.isEmpty() || UNSAFE.contains(stack.getItem())) return false;
        var food = stack.getFoodProperties(p);
        return food != null && food.nutrition() > 0 && food.effects().stream()
                .noneMatch(e -> e.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
    }
    static void autoEat(ServerPlayer p) {
        if (p.isUsingItem() || p.getFoodData().getFoodLevel() > 12 || !GluttonyItems.relic(p).getOrDefault(GluttonyItems.AUTO.get(), false)) return;
        var inv = p.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            var stack = inv.getItem(i);
            if (!safe(p, stack)) continue;
            inv.setItem(i, stack.finishUsingItem(p.level(), p));
            return;
        }
    }
}
