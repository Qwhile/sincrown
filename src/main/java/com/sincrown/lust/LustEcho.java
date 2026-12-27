package com.sincrown.lust;

import com.sincrown.data.SinData;
import com.sincrown.garden.GardenMob;
import com.sincrown.registry.ModSounds;
import com.sincrown.sin.SinType;
import com.sincrown.wrath.WrathState;
import java.util.List;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Only numeric snapshots cross the mirror, never a charm, a pain pool or a redirect callback. */
public final class LustEcho {
    private LustEcho() {}
    public static final List<String> SKILLS = List.of("thorn_kiss", "silk_step", "thorn_vow");

    public static boolean source(LivingEntity e) {
        return e instanceof GardenMob || e instanceof ServerPlayer p && p.getData(SinData.PLAYER).main().orElse(null) == SinType.LUST;
    }

    public static WrathState.Power sample(LivingEntity e) {
        if (e instanceof GardenMob) {
            // Model a single-target dancer and a three-thread siren, independent of current suppression.
            boolean dancer = e.getType() == GardenMob.DANCER.get();
            float scale = LustState.scale();
            return new WrathState.Power((dancer ? .15f : .075f) * scale, Math.min(.4f, (dancer ? .10f : .19f) * scale));
        }
        if (!(e instanceof ServerPlayer p) || !source(p)) return WrathState.NONE;
        var state = LustState.existing(p);
        if (state == null) return WrathState.NONE;
        var marks = state.marks();
        if (marks.isEmpty()) return WrathState.NONE;
        float attack = state.awake() ? (marks.size() == 1 ? .30f : .15f) * state.power() : 0;
        return new WrathState.Power(attack / 2, state.rate(marks) / 2);
    }

    /** Unlinked Silk Step. Validate the native sweep before the caller spends its single recast. */
    public static Runnable prepareStep(ServerPlayer p) {
        if (!LustMovement.movable(p)) return null;
        var start = p.position();
        var end = LustMovement.dashDestination(p);
        if (start.equals(end)) return null;
        return () -> {
            p.teleportTo(end.x, end.y, end.z);
            p.fallDistance = 0;
            LustSkillFx.thread(p, start.add(0, .9, 0), end.add(0, .9, 0));
            ModSounds.lust(p, "step");
        };
    }
}
