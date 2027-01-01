package com.sincrown.sin;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Raw values shared by server casts and tooltip estimates. Apply outgoing bonuses exactly once, at impact. */
public final class SkillPower {
    private SkillPower() {}
    public static float attack(LivingEntity p) { return (float)p.getAttributeValue(Attributes.ATTACK_DAMAGE); }
    public static float sizeMult(float scale) { return 1 + .45f * (scale - 1); }
    public static float reachMult(float scale) { return 1 + .35f * (scale - 1); }
    public static float bite(float atk, float scale, float extraHp) { return (12 + .95f * atk) * sizeMult(scale) + .25f * extraHp; }
    public static float stomp(float atk, float scale) { return (14 + atk) * sizeMult(scale); }
    public static float belch(float atk, float scale) { return (11 + .85f * atk) * sizeMult(scale); }
    public static float cleave(float atk, float paid) { return 16 + 1.1f * atk + 1.5f * paid; }
    public static float ember(float atk, boolean peak) { return (6 + .35f * atk) * (peak ? 1.5f : 1); }
    public static float leap(float atk) { return 18 + 1.5f * atk; }
    public static float scorch(float atk) { return 4 + .4f * atk; }
    public static float roar(float atk) { return 22 + 1.8f * atk; }
    // Incarnate already adds an area strike to each weapon hit.
    public static float furyPerStack(float atk, boolean incarnate) { return incarnate ? 2 : 2 + Math.min(1f, .9f * atk); }
    public static float plunder(float atk) { return 10 + .9f * atk; }
    public static float midas(float atk) { return 10 + .75f * atk; }
    public static float goldenWave(float budget) { return Math.clamp(budget / 3, 8, 10); }
    public static float vortex(float atk) { return 12 + atk; }
    public static float pilfer(float atk, boolean mask) { return (mask ? 14 : 10) + atk * .95f; }
    public static float shatter(float atk, int marks, boolean charged) { return 7 + 4.8f * marks + (charged ? 19 : 0) + atk * .95f; }
    public static float mirror(float atk) { return 2 + atk * .25f; }
    public static float reflect(float atk) { return 12 + atk * .85f; }
    public static float mimic(float atk) { return 15 + atk * 1.3f; }
    public static float echo(float hit) { return Math.clamp(hit * .4f, 2, 45); }
    public static float resonance(float atk, boolean solo) { return (solo ? 16 : 24) + atk * .85f; }
}
