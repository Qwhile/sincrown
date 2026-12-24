package com.sincrown.sin;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import net.minecraft.server.level.ServerPlayer;

public final class KarmaScaling {
    private KarmaScaling() {}

    public static double rawBonus(int karma) {
        int k = Math.max(0, karma);
        double base = .40 * Math.min(k, 1100) / 1100.0;
        double excess = Math.max(0, k - 1100);
        return base + .35 * excess / (excess + 2200.0);
    }

    public static double primary(int karma) {
        return 1 + rawBonus(karma) * SinCrownConfig.KARMA_PASSIVE.get();
    }

    public static double defense(int karma) {
        return 1 + .5 * rawBonus(karma) * SinCrownConfig.KARMA_PASSIVE.get();
    }

    public static double primary(SinData data, SinType sin) {
        return data.main().orElse(null) == sin ? primary(data.paths().get(sin).karma()) : 1;
    }

    public static double defense(SinData data, SinType sin) {
        return data.main().orElse(null) == sin ? defense(data.paths().get(sin).karma()) : 1;
    }

    public static double primary(ServerPlayer p, SinType sin) {
        return primary(p.getData(SinData.PLAYER), sin);
    }

    public static double defense(ServerPlayer p, SinType sin) {
        return defense(p.getData(SinData.PLAYER), sin);
    }
}
