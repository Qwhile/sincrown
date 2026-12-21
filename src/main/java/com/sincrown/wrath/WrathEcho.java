package com.sincrown.wrath;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** A snapshot, never a handle to the donor's skills, phase or health. */
public interface WrathEcho {
    List<String> SKILLS = List.of("blood_cleave", "fissure_leap", "crimson_roar");
    WrathState.Power innatePower();

    static boolean source(LivingEntity e) {
        return e instanceof WrathEcho || e instanceof ServerPlayer p && WrathState.main(p);
    }

    static WrathState.Power sample(LivingEntity e) {
        if (e instanceof WrathEcho echo) return echo.innatePower();
        if (e instanceof ServerPlayer p && WrathState.main(p)) {
            var value = WrathState.power(p);
            return new WrathState.Power(value.attack() / 2, value.guard() / 2);
        }
        return WrathState.NONE;
    }
}
