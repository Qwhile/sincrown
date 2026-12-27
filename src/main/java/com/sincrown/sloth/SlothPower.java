package com.sincrown.sloth;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.KarmaScaling;
import net.minecraft.server.level.ServerPlayer;
import static com.sincrown.sin.SinType.SLOTH;

public final class SlothPower {
    private SlothPower() {}
    public static float scale() { return SinCrownConfig.SLOTH_POWER.get().floatValue(); }
    static float defense(ServerPlayer p) { return (float)KarmaScaling.defense(p, SLOTH) * scale(); }

    /** Only the bonus is scaled. A zero setting must never reduce weapon damage. */
    public static float curve(float charge) {
        float q = Math.clamp(charge, 0, 100);
        if (q <= 50) return .35f * (q / 50) * (q / 50);
        if (q <= 75) {
            float x = (q - 50) / 25;
            return .35f + .35f*x + .25f*x*x;
        }
        float x = (q - 75) / 25;
        return .95f + .85f*x + .5f*x*x;
    }
    public static float cost(String id, boolean held) {
        if (held) return 1;
        return switch (id) {
            case "heavy_slump", "stasis_veil" -> .4f;
            case "sloth_blink" -> .25f;
            default -> 0;
        };
    }
    public static float damage(String id, boolean held, float attack, float bonus, float active) {
        float base = switch (id) {
            case "heavy_slump" -> held ? 25 + 1.7f*attack : 12 + .9f*attack;
            case "sloth_blink" -> held ? 18 + 1.3f*attack : 0;
            case "stasis_veil" -> held ? 20 + 1.4f*attack : 0;
            default -> 0;
        };
        return base * active * scale() * (1 + cost(id, held)*bonus);
    }
    public static float veilShield(float defense, float active, float bonus) {
        return 8 * defense * active * (1 + cost("stasis_veil", false)*bonus);
    }
    public static float finale(float attack, float primary, float budget, float echo) {
        return (28 + 1.8f*attack + .16f*budget + .2f*echo) * primary * scale();
    }
    public static float vulnerability(float primary) { return Math.min(.35f, .25f*primary) * scale(); }
    static float bonus(ServerPlayer p, float q) {
        float extra = q >= 100 ? .2f * SlothState.passive(p, "crushing_inertia") + (SlothItems.relic(p) ? .15f : 0) : 0;
        return curve(q) * (float)KarmaScaling.primary(p, SLOTH) * scale() * (1 + extra);
    }
    public static float refund(float spent, float theoretical, float actual, float enhancement) {
        if (!(spent > 0 && theoretical > actual && actual > 0) || !Float.isFinite(theoretical)) return 0;
        return spent * Math.min(.4f, (.4f + .15f * Math.clamp(enhancement, 0, 1)) * (1 - actual / theoretical));
    }
}
