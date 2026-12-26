package com.sincrown.sloth;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.KarmaScaling;
import net.minecraft.server.level.ServerPlayer;
import static com.sincrown.sin.SinType.SLOTH;

public final class SlothPower {
    private SlothPower() {}
    static float scale() { return SinCrownConfig.SLOTH_POWER.get().floatValue(); }
    static float defense(ServerPlayer p) { return (float)KarmaScaling.defense(p, SLOTH) * scale(); }

    /** Only the bonus is scaled. A zero setting must never reduce weapon damage. */
    public static float curve(float charge) {
        float q = Math.clamp(charge, 0, 100);
        if (q <= 50) return .15f * (q / 50) * (q / 50);
        if (q <= 75) return .15f + .35f * (q - 50) / 25;
        float x = (q - 75) / 25;
        return .5f + .35f*x + 1.15f*x*x;
    }
    static float bonus(ServerPlayer p, float q) {
        float extra = q >= 100 ? .2f * SlothState.passive(p, "crushing_inertia") + (SlothItems.relic(p) ? .15f : 0) : 0;
        return curve(q) * (float)KarmaScaling.primary(p, SLOTH) * scale() * (1 + extra);
    }
    public static float refund(float spent, float theoretical, float actual, float enhancement) {
        if (!(spent > 0 && theoretical > actual && actual > 0) || !Float.isFinite(theoretical)) return 0;
        return spent * Math.min(.4f, (.4f + .15f * Math.clamp(enhancement, 0, 1)) * (1 - actual / theoretical));
    }
}
