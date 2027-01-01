package com.sincrown.config;

import com.sincrown.data.SinWorldData;
import net.minecraft.world.entity.LivingEntity;

/** Solo HP by world tier. Keep four-player encounters below the default 4096 cap. */
public enum BossScaling {
    MIMIC(.55, 13, .9, 680, 760, 850, 960, 1080, 1220, 1360),
    SOVEREIGN(.55, 14.5, 1, 740, 830, 930, 1050, 1180, 1330, 1480),
    BEHEMOTH(.55, 15, 1, 780, 870, 980, 1100, 1230, 1380, 1540),
    // Low starting HP; catch up as players unlock cross-path skills and resonance.
    RITUAL(.50, 15, 1, 280, 380, 510, 670, 860, 1080, 1320),
    LUCIFER(.50, 15, 1, 340, 460, 620, 820, 1050, 1320, 1620);

    private static final double[] DAMAGE = {1, 1.06, 1.13, 1.21, 1.30, 1.40, 1.50};
    private final double partyHealth, attack, partyAttack;
    private final int[] soloHealth;

    BossScaling(double partyHealth, double attack, double partyAttack, int... soloHealth) {
        if (soloHealth.length != SinWorldData.MAX_TIER) throw new IllegalArgumentException(name());
        this.partyHealth = partyHealth;
        this.attack = attack;
        this.partyAttack = partyAttack;
        this.soloHealth = soloHealth;
    }

    // Reapply on the first tick for encounters saved under an older balance table.
    public static boolean needsUpdate(LivingEntity boss, int tier, int party, int fighters) {
        return party != Math.clamp(fighters, 1, 4) || boss.tickCount == 1
                || (boss.tickCount % 20 == 0 && tier != SinWorldData.get(boss.level().getServer()).tier());
    }

    public void apply(LivingEntity boss, int tier, int party, double phasePower) {
        int allies = party - 1;
        SinCrownConfig.scaleBoss(boss, soloHealth[tier - 1] * (1 + partyHealth * allies),
                (attack + partyAttack * allies) * DAMAGE[tier - 1] * phasePower);
    }
}
