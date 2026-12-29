package com.sincrown.skill;

import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.GreedCombat;
import com.sincrown.sin.SinType;
import com.sincrown.wrath.WrathCombat;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;

/** Resolve targets and geometry before the engine commits a cooldown. */
public final class SkillActions {
    private static final Set<String> ACTIONS = Set.of("chain_shatter", "envy_phantom", "pilfer_boon", "omniscient_mimicry");
    private static final Set<String> GREED = Set.of("plunder_hand", "midas_touch", "hoard_vortex", "golden_sovereignty");
    private static final Set<String> WRATH = Set.of("blood_cleave", "fissure_leap", "crimson_roar", "cataclysm_incarnate");
    private static final Set<String> GLUTTONY = Set.of("devour_bite", "titan_stomp", "acid_belch", "eclipse_maw");
    private static final Set<String> SLOTH = Set.of("heavy_slump", "sloth_blink", "stasis_veil", "eternal_slumber");
    private static final Set<String> LUST = Set.of("thorn_kiss", "silk_step", "thorn_vow", "crimson_theater");
    private static final Set<String> PRIDE = Set.of("imperial_verdict", "disdainful_step", "edict_of_hubris", "eclipse_throne");
    private SkillActions() {}

    public static boolean supports(String key) {
        return PRIDE.contains(key) || ACTIONS.contains(key) || GREED.contains(key) || WRATH.contains(key)
                || GLUTTONY.contains(key) || SLOTH.contains(key) || LUST.contains(key);
    }

    public static Runnable prepare(ServerPlayer player, com.sincrown.data.SinData.Binding binding) {
        var path = binding.source();
        var action = binding.id();
        if (!player.getData(com.sincrown.data.SinData.PLAYER).hasSkill(path, action)) return null;
        if (path == SinType.PRIDE && PRIDE.contains(action)) return com.sincrown.pride.Pride.prepare(player, action);
        if (path == SinType.LUST && LUST.contains(action)) return () -> com.sincrown.lust.LustSkills.cast(player, action);
        if (path == SinType.SLOTH && SLOTH.contains(action)) return com.sincrown.sloth.SlothCombat.prepare(player, action);
        if (path == SinType.GLUTTONY && GLUTTONY.contains(action)) return com.sincrown.gluttony.GluttonyCombat.prepare(player, action);
        if (path == SinType.WRATH && WRATH.contains(action)) return WrathCombat.prepare(player, action);
        if (path == SinType.GREED && GREED.contains(action)) return GreedCombat.prepare(player, action);
        return path == SinType.ENVY && ACTIONS.contains(action) ? EnvyCombat.prepare(player, action) : null;
    }
}
