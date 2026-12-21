package com.sincrown.skill;

import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedCombat;
import com.sincrown.sin.SinType;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;

/** Resolve targets and geometry before the engine commits a cooldown. */
public final class SkillActions {
    private static final Set<String> ACTIONS = Set.of("chain_shatter", "envy_phantom", "pilfer_boon", "omniscient_mimicry");
    private static final Set<String> GREED = Set.of("plunder_hand", "midas_touch", "hoard_vortex", "golden_sovereignty");
    private SkillActions() {}

    public static boolean supports(String key) { return ACTIONS.contains(key) || GREED.contains(key); }

    public static Runnable prepare(ServerPlayer player, SinType path, String action) {
        if (path == SinType.GREED && GREED.contains(action)) return GreedCombat.prepare(player, action);
        return path == SinType.ENVY && ACTIONS.contains(action) ? EnvyCombat.prepare(player, action) : null;
    }
}
