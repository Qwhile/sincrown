package com.sincrown.greed;

import com.sincrown.SinCrown;
import java.util.Locale;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.*;

public enum GreedStat {
    MIGHT(12, new Bonus("damage", Attributes.ATTACK_DAMAGE, 1.4, ADD_VALUE)),
    LIFE(12, new Bonus("health", Attributes.MAX_HEALTH, 3, ADD_VALUE)),
    GUARD(12, new Bonus("armor", Attributes.ARMOR, 1.2, ADD_VALUE),
            new Bonus("toughness", Attributes.ARMOR_TOUGHNESS, .5, ADD_VALUE)),
    HASTE(10, new Bonus("haste", Attributes.ATTACK_SPEED, .04, ADD_MULTIPLIED_TOTAL),
            new Bonus("speed", Attributes.MOVEMENT_SPEED, .025, ADD_MULTIPLIED_TOTAL)),
    MINING(10, new Bonus("mining", Attributes.BLOCK_BREAK_SPEED, .10, ADD_MULTIPLIED_TOTAL),
            new Bonus("luck", Attributes.LUCK, .6, ADD_VALUE));

    public final int cap;
    private final Bonus[] bonuses;
    GreedStat(int cap, Bonus... bonuses) { this.cap = cap; this.bonuses = bonuses; }
    public String key() { return name().toLowerCase(Locale.ROOT); }

    public String[] amounts(double points) {
        String[] result = new String[bonuses.length];
        for (int i = 0; i < result.length; i++) {
            var bonus = bonuses[i];
            double value = bonus.amount * points * (bonus.operation == ADD_VALUE ? 1 : 100);
            result[i] = java.math.BigDecimal.valueOf(value).setScale(3, java.math.RoundingMode.HALF_UP)
                    .stripTrailingZeros().toPlainString();
        }
        return result;
    }

    void apply(ServerPlayer p, double points) {
        for (var bonus : bonuses) bonus.apply(p, points);
    }

    // Each attribute has its own modifier namespace, including both parts of Guard and Haste.
    public void mirror(ServerPlayer p, double points, boolean ally) {
        if (!p.server.isSameThread() || !Double.isFinite(points)) return;
        var key = SinCrown.id((ally ? "rival_greed_stat_" : "envy_greed_stat_") + key());
        for (var b : bonuses) b.apply(p, key, Math.clamp(points, 0, ally ? 5 : 6) * b.amount);
    }

    void drain(ServerPlayer p, double points, double original) {
        var key = SinCrown.id("envy_greed_drain_" + key());
        for (var b : bonuses) {
            // Multiplicative modifiers compose by product. Cancel exactly the borrowed fraction.
            double divisor = b.operation == ADD_VALUE ? 1 : 1 + original * b.amount;
            b.apply(p, key, -Math.min(points, original) * b.amount / divisor);
        }
    }

    record Bonus(ResourceLocation id, Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
        Bonus(String key, Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
            this(SinCrown.id("greed_stat_" + key), attribute, amount, operation);
        }

        void apply(ServerPlayer p, double multiplier) {
            apply(p, id, amount * multiplier);
        }

        void apply(ServerPlayer p, ResourceLocation id, double value) {
            var instance = p.getAttribute(attribute);
            if (instance == null) return;
            var previous = instance.getModifier(id);
            if (previous != null) {
                if (previous.amount() == value && previous.operation() == operation) return;
                instance.removeModifier(id);
            }
            if (value != 0) instance.addTransientModifier(new AttributeModifier(id, value, operation));
        }
    }
}
