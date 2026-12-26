package com.sincrown.sloth;

import com.sincrown.data.SinData;
import com.sincrown.sin.SinType;
import com.sincrown.slumber.ClockworkDreamkeeper;
import com.sincrown.slumber.SlumberMob;
import com.sincrown.wrath.WrathState;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Read-only snapshot for Envy's shared outgoing/incoming multipliers, never a loan of the meter itself. */
public final class SlothEcho {
    private SlothEcho() {}
    public static final List<String> SKILLS = List.of("heavy_slump", "sloth_blink", "stasis_veil");

    public static boolean source(LivingEntity e) {
        return e instanceof SlumberMob || e instanceof ServerPlayer p && p.getData(SinData.PLAYER).main().orElse(null) == SinType.SLOTH;
    }

    public static WrathState.Power sample(LivingEntity e) {
        if (e instanceof SlumberMob) {
            // Fixed virtual builds: heavy wind-up vs. mist/veil. Never resample a suppressed attack.
            boolean heavy = e instanceof ClockworkDreamkeeper;
            return new WrathState.Power(SlothPower.curve(heavy ? 75 : 50) * SlothPower.scale() / 2,
                    Math.min(.4f, (heavy ? .55f : .65f) * SlothPower.scale() / 2));
        }
        if (e instanceof ServerPlayer p && source(p)) {
            return new WrathState.Power(SlothPower.bonus(p, SlothState.effective(p)) / 2, SlothState.reduction(p) / 2);
        }
        return WrathState.NONE;
    }
}
