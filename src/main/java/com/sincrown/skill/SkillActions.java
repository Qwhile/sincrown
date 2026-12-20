package com.sincrown.skill;

import com.sincrown.envy.EnvyCombat;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;

/** Resolve targets and geometry before the engine commits a cooldown. */
public final class SkillActions {
    private static final Set<String> ACTIONS = Set.of("chain_shatter", "envy_phantom", "pilfer_boon", "omniscient_mimicry");
    private SkillActions() {}

    public static boolean supports(String key) { return ACTIONS.contains(key); }

    public static Runnable prepare(ServerPlayer player, String action) {
        return supports(action) ? EnvyCombat.prepare(player, action) : null;
    }
}
