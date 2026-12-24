package com.sincrown.gluttony;

import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

public interface GluttonyEcho {
    record FeastPower(double attack, double health, double armor, float scale) {}
    FeastPower innateFeast();
    List<String> SKILLS = List.of("devour_bite", "titan_stomp", "acid_belch");

    static boolean source(LivingEntity e) {
        return e instanceof GluttonyEcho || e instanceof ServerPlayer p && GluttonyState.main(p);
    }

    static FeastPower sample(LivingEntity e) {
        var f = e instanceof GluttonyEcho echo ? echo.innateFeast()
                : e instanceof ServerPlayer p && GluttonyState.main(p) ? GluttonyState.power(p)
                : new FeastPower(0, 0, 0, 1);
        return new FeastPower(f.attack()/2, f.health()/2, f.armor()/2, 1 + (f.scale()-1)/2);
    }
}
