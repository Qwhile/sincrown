package com.sincrown.config;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class SinCrownConfig {
    public enum StatPanelMode { ALWAYS, COMBAT_ONLY, OFF }

    private static final ModConfigSpec.Builder SERVER_BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue CROWN_DOMINANCE = SERVER_BUILDER
            .define("crownDominance", false);
    public static final ModConfigSpec.DoubleValue KARMA = SERVER_BUILDER
            .comment("Scales positive karma gains. Absolute values and costs are unchanged.")
            .defineInRange("karmaMultiplier", 1.0, 0, 100);
    public static final ModConfigSpec.DoubleValue KARMA_PASSIVE = SERVER_BUILDER
            .comment("Scales the main path's passive karma bonus. Set to 0 to disable growth.")
            .defineInRange("karmaPassiveScale", 1.0, 0, 5);
    public static final ModConfigSpec.DoubleValue BOSS_HEALTH = SERVER_BUILDER
            .defineInRange("bossHealthMultiplier", 1.0, .1, 100);
    public static final ModConfigSpec.DoubleValue BOSS_DAMAGE = SERVER_BUILDER
            .defineInRange("bossDamageMultiplier", 1.0, 0, 100);
    public static final ModConfigSpec.IntValue BOSS_CAP = SERVER_BUILDER
            .comment("Applied after party, tier and health multipliers to SinCrown bosses only.")
            .defineInRange("bossHealthCap", 4096, 1, 16384);
    public static final ModConfigSpec.DoubleValue ENVY_ESSENCE = SERVER_BUILDER
            .defineInRange("envyEssenceScale", 1.0, 0, 10);
    public static final ModConfigSpec.DoubleValue GREED_WEALTH = SERVER_BUILDER
            .comment("Effective purchasing power: 2 halves wealth thresholds, 0 disables funding.")
            .defineInRange("greedWealthScale", 1.0, 0, 10);
    public static final ModConfigSpec.DoubleValue GLUTTONY_POWER = SERVER_BUILDER
            .defineInRange("gluttonyPowerScale", 1.0, 0.0, 10.0);
    public static final ModConfigSpec.DoubleValue GLUTTONY_MAX_SCALE = SERVER_BUILDER
            .defineInRange("gluttonyMaxScale", 3.2, 1.5, 4.0);
    public static final ModConfigSpec.DoubleValue GLUTTONY_MOBILITY = SERVER_BUILDER
            .comment("Scales mass-driven movement, mining, jump, safe fall, step and reach growth, plus the attack-speed penalty. 0 disables them.")
            .defineInRange("gluttonyMobilityScale", 1.0, 0.0, 3.0);
    public static final ModConfigSpec.DoubleValue GLUTTONY_IMPACT = SERVER_BUILDER
            .comment("Scales entity damage from Gluttony charge, trample and landing impacts.")
            .defineInRange("gluttonyImpactScale", 1.0, 0.0, 5.0);
    public static final ModConfigSpec.BooleanValue GLUTTONY_MASS_DESTRUCTION = SERVER_BUILDER
            .comment("Allow Gluttony charge and landing impacts to break unprotected blocks.")
            .define("gluttonyMassDestruction", true);
    public static final ModConfigSpec.BooleanValue GLUTTONY_MASS_BLOCK_DROPS = SERVER_BUILDER
            .comment("Drop items from blocks broken by charge and landing impacts.")
            .define("gluttonyMassBlockDrops", true);
    public static final ModConfigSpec.DoubleValue SLOTH_POWER = SERVER_BUILDER
            .defineInRange("slothPowerScale", 1.0, 0, 10);
    public static final ModConfigSpec.DoubleValue PRIDE_POWER = SERVER_BUILDER
            .defineInRange("pridePowerScale", 1.0, 0, 10);
    public static final ModConfigSpec.DoubleValue LUST_POWER = SERVER_BUILDER
            .defineInRange("lustPowerScale", 1.0, 0, 10);
    public static final ModConfigSpec.BooleanValue LUST_ALLOW_ALLY_TRANSFER = SERVER_BUILDER
            .comment("Allow links to allied players, pets and friendly entities.")
            .define("lustAllowAllyTransfer", true);
    public static final ModConfigSpec.DoubleValue WRATH_POWER = SERVER_BUILDER
            .comment("Scales furnace bonuses. Damage reduction is limited to 90%.")
            .defineInRange("wrathPowerScale", 1.0, 0, 10);
    public static final ModConfigSpec.DoubleValue RESONANCE_DAMAGE = SERVER_BUILDER
            .defineInRange("resonanceDamageScale", 1.0, 0, 10);
    public static final ModConfigSpec.BooleanValue CROSS_MOD_ELITES = SERVER_BUILDER
            .define("allowCrossModElites", true);
    public static final ModConfigSpec.BooleanValue ALLOW_SKILLS_HIT_VILLAGERS = SERVER_BUILDER
            .comment("Allow skills to hit villagers and wandering traders.")
            .define("allowSkillsHitVillagers", false);
    public static final ModConfigSpec.IntValue CHAOTIC_KARMA_PER_POINT = SERVER_BUILDER
            .defineInRange("chaoticKarmaPerPoint", 150, 10, 10000);
    public static final ModConfigSpec.DoubleValue CROSS_PASSIVE = SERVER_BUILDER
            .defineInRange("crossPathPassiveScale", .45, .10, 1);
    public static final ModConfigSpec.DoubleValue CROSS_ACTIVE = SERVER_BUILDER
            .defineInRange("crossPathActiveScale", .70, .10, 1);
    public static final ModConfigSpec.BooleanValue SIN_SEED_ENABLED = SERVER_BUILDER
            .define("sinSeedEnabled", true);
    public static final ModConfigSpec.DoubleValue SIN_SEED_CHANCE = SERVER_BUILDER
            .defineInRange("sinSeedChance", .80, 0, 1);
    public static final ModConfigSpec.IntValue SIN_SEED_RADIUS = SERVER_BUILDER
            .defineInRange("sinSeedRadius", 16, 1, 128);
    public static final ModConfigSpec.IntValue SIN_SEED_PRIME_RADIUS = SERVER_BUILDER
            .defineInRange("sinSeedPrimeRadius", 20, 1, 128);
    public static final ModConfigSpec.IntValue SIN_SEED_COOLDOWN = SERVER_BUILDER
            .defineInRange("sinSeedCooldownTicks", 80, 0, 72000);
    public static final ModConfigSpec SERVER = SERVER_BUILDER.build();

    private static final ModConfigSpec.Builder CLIENT_BUILDER = new ModConfigSpec.Builder();
    public static final ModConfigSpec.EnumValue<StatPanelMode> STAT_PANEL_MODE = CLIENT_BUILDER
            .defineEnum("statPanelMode", StatPanelMode.ALWAYS);
    public static final ModConfigSpec.DoubleValue VIGNETTE_INTENSITY = CLIENT_BUILDER
            .defineInRange("vignetteIntensity", .65, 0, 1);
    public static final ModConfigSpec.DoubleValue VFX_AURA = CLIENT_BUILDER
            .comment("Local skill halos and light shafts. Set to zero to disable.")
            .defineInRange("vfxAuraIntensity", 1.0, 0, 1);
    public static final ModConfigSpec.BooleanValue VFX_LENS = CLIENT_BUILDER.define("vfxRefraction", true);
    public static final ModConfigSpec.BooleanValue VFX_TRAILS = CLIENT_BUILDER.define("vfxWeaponTrails", true);
    public static final ModConfigSpec.IntValue VFX_QUALITY = CLIENT_BUILDER
            .comment("Skill geometry: 0 off, 1 low, 2 medium, 3 high, 4 ultra. Independent of floating feedback.")
            .defineInRange("vfxQuality", 4, 0, 4);
    public static final ModConfigSpec.BooleanValue FLOATING_FEEDBACK = CLIENT_BUILDER
            .define("floatingFeedbackEnabled", true);
    public static final ModConfigSpec.BooleanValue DAMAGE_NUMBERS = CLIENT_BUILDER
            .comment("Show your damage as floating numbers coloured by source. Requires floatingFeedbackEnabled.")
            .define("damageNumbersEnabled", true);
    public static final ModConfigSpec.BooleanValue LUST_GLOW = CLIENT_BUILDER
            .define("lustMarkGlowEnabled", true);
    public static final ModConfigSpec.BooleanValue LUST_THREADS = CLIENT_BUILDER
            .define("lustThreadsEnabled", true);
    public static final ModConfigSpec.BooleanValue PROC_FEED = CLIENT_BUILDER.define("procFeedEnabled", true);
    public static final ModConfigSpec.BooleanValue NATIVE_REALM_SKIES = CLIENT_BUILDER
            .comment("Use SinCrown rendering in the seven skyless realms. Disable for shader packs with dedicated realm support.")
            .define("nativeRealmSkies", true);
    public static final ModConfigSpec.BooleanValue PACK_HUD = CLIENT_BUILDER
            .comment("Stack guidance and skills on the left, reserving top centre for tooltips and top right for a minimap.")
            .define("packHudLayout", false);
    public static final ModConfigSpec.DoubleValue HUD_SCALE = CLIENT_BUILDER
            .comment("Scales all SinCrown HUD elements around their anchors. World-space floating numbers are not affected. 1.0 is the default layout.")
            .defineInRange("hudScale", 1.0, .5, 1.5);
    public static final ModConfigSpec.DoubleValue HUD_OPACITY = CLIENT_BUILDER
            .comment("Opacity of all SinCrown HUD elements. The vignette and floating world feedback keep their own settings.")
            .defineInRange("hudOpacity", 1.0, .2, 1.0);
    public static final ModConfigSpec.BooleanValue HUD_SKILL_BAR = CLIENT_BUILDER
            .comment("Show the top-left skill slots, karma bar, path meter and timers.")
            .define("hudSkillBarEnabled", true);
    public static final ModConfigSpec.BooleanValue HUD_TARGET_PANEL = CLIENT_BUILDER
            .comment("Show the centre-screen target readout (vitals, marks, embers, appraisal).")
            .define("hudTargetPanelEnabled", true);
    public static final ModConfigSpec.BooleanValue HUD_BANNERS = CLIENT_BUILDER
            .comment("Show the centre HUD banners for cast/stat feedback and guidance reminders.")
            .define("hudBannersEnabled", true);
    public static final ModConfigSpec.BooleanValue HUD_PULSE_ANIMATIONS = CLIENT_BUILDER
            .comment("Animate HUD warning pulses. Disable for steady colours.")
            .define("hudPulseAnimationsEnabled", true);
    public static final ModConfigSpec.BooleanValue SLUMBER_STARS = CLIENT_BUILDER
            .comment("Draw rising stardust near the camera in the Slumber Realm.")
            .define("slumberStarsEnabled", true);
    public static final ModConfigSpec.BooleanValue GARDEN_PETALS = CLIENT_BUILDER
            .comment("Draw glowing rose petals drifting upward in the Crimson Garden.")
            .define("gardenPetalsEnabled", true);
    public static final ModConfigSpec CLIENT = CLIENT_BUILDER.build();

    private SinCrownConfig() {}

    public static long karmaGain(int amount) {
        return amount > 0 ? Math.round(amount * KARMA.get()) : amount;
    }

    public static void scaleBoss(LivingEntity boss, double health, double attack) {
        boss.getAttribute(Attributes.MAX_HEALTH).setBaseValue(Math.min(BOSS_CAP.get(), health * BOSS_HEALTH.get()));
        boss.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(attack * BOSS_DAMAGE.get());
    }

    // Vanilla syncs the full base value but clamps the computed attribute to 1024.
    // Reconstruct only overflowing boss HP on both sides, without changing the global attribute.
    public static double bossHealth(LivingEntity boss, double vanilla) {
        if (vanilla < 1024) return vanilla;
        var health = boss.getAttribute(Attributes.MAX_HEALTH);
        double base = health.getBaseValue();
        if (base <= 1024) return vanilla;
        double added = 0, product = 1;
        for (var modifier : health.getModifiers()) {
            switch (modifier.operation()) {
                case ADD_VALUE -> base += modifier.amount();
                case ADD_MULTIPLIED_BASE -> added += modifier.amount();
                case ADD_MULTIPLIED_TOTAL -> product *= 1 + modifier.amount();
            }
        }
        return Math.min(16384, base * (1 + added) * product);
    }
}
