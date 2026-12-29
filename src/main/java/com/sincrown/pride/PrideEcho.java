package com.sincrown.pride;

import com.sincrown.data.SinData;
import com.sincrown.firmament.*;
import com.sincrown.sin.SinType;
import com.sincrown.wrath.WrathState;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** A frozen pair of ordinary bonuses, without the sovereign's damage rules. */
public final class PrideEcho {
    private PrideEcho() {}
    public static final List<String> SKILLS = List.of("imperial_verdict", "disdainful_step");
    public static boolean source(LivingEntity e) {
        return e instanceof FirmamentMob || e instanceof ServerPlayer p
                && p.getData(SinData.PLAYER).main().orElse(null)==SinType.PRIDE;
    }
    public static WrathState.Power sample(LivingEntity e) {
        if (e instanceof FacelessPraetorian) return new WrathState.Power(.16f,.08f);
        if (e instanceof CrownCantor) return new WrathState.Power(.08f,.16f);
        if (e instanceof ServerPlayer p && source(p) && Pride.awake(p))
            return new WrathState.Power(Math.min(.25f, Pride.percent(p)*2), (.5f-Pride.cap(p))*.5f);
        return WrathState.NONE;
    }
    public static List<LivingEntity> targets(ServerPlayer p) { return Pride.line(p,7.5); }
    public static Vec3 destination(ServerPlayer p) { return Pride.destination(p); }
}
