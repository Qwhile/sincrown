package com.sincrown.registry;

import com.sincrown.SinCrown;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, SinCrown.MODID);
    // BEGIN generated sin seed sounds
    public static final Supplier<SoundEvent> SEED_CRACK = register("sin_seed_crack");
    public static final Supplier<SoundEvent> SEED_BIRTH = register("sin_seed_birth");
    public static final Supplier<SoundEvent> SEED_PRIME = register("sin_seed_prime");
    // END generated sin seed sounds
    public static final Supplier<SoundEvent> WAYFIND = register("wayfinding_echo");
    public static final Supplier<SoundEvent> STAT_RISE = register("stat_rise");
    public static final Supplier<SoundEvent> MILESTONE = register("guide_milestone");
    public static final Supplier<SoundEvent> CAST = register("mirror_cast");
    public static final Supplier<SoundEvent> RESONANCE = register("resonance");
    public static final Supplier<SoundEvent> GOLD_SHATTER = register("gold_shatter");
    public static final Supplier<SoundEvent> GOLD_VORTEX = register("gold_vortex");
    public static final Supplier<SoundEvent> BLOOD_SHADOW = register("blood_shadow");
    public static final Supplier<SoundEvent> ECLIPSE_TRINITY = register("eclipse_trinity");
    public static final Supplier<SoundEvent> AWAKEN = register("altar_awaken");
    public static final Supplier<SoundEvent> PLACE = register("altar_pedestal_place");
    public static final Supplier<SoundEvent> UNLOCK = register("ui_skill_unlock");
    public static final Supplier<SoundEvent> CLICK = register("ui_click");
    public static final Supplier<SoundEvent> STEAL = register("envy_steal");
    public static final Supplier<SoundEvent> SHATTER = register("envy_mirror_shatter");
    public static final Supplier<SoundEvent> SWAP = register("envy_shadow_swap");
    public static final Supplier<SoundEvent> WARN = register("envy_overload_warn");
    public static final Supplier<SoundEvent> BURST = register("envy_overload_burst");
    public static final Supplier<SoundEvent> ULTIMATE = register("envy_ultimate");
    public static final Supplier<SoundEvent> RIVAL = register("envy_resonance");
    public static final Supplier<SoundEvent> OPEN = register("portal_open");
    public static final Supplier<SoundEvent> TRAVEL = register("portal_travel");
    public static final Supplier<SoundEvent> WIND = register("mirror_ambient");
    public static final Supplier<SoundEvent> MIRROR_ADDITION = register("mirror_ambient_addition");
    public static final Supplier<SoundEvent> WHISPER = register("hollow_stalker_idle");
    public static final Supplier<SoundEvent> CLAW = register("hollow_stalker_attack");
    public static final Supplier<SoundEvent> HOLLOW_HURT = register("hollow_stalker_hurt");
    public static final Supplier<SoundEvent> HOLLOW_DEATH = register("hollow_stalker_death");
    public static final Supplier<SoundEvent> GUARD = register("mirror_sentinel_idle");
    public static final Supplier<SoundEvent> BASH = register("mirror_sentinel_shield_bash");
    public static final Supplier<SoundEvent> SWEEP = register("mirror_sentinel_halberd_sweep");
    public static final Supplier<SoundEvent> ARMOR_HURT = register("mirror_sentinel_hurt");
    public static final Supplier<SoundEvent> ARMOR_DEATH = register("mirror_sentinel_death");
    public static final Supplier<SoundEvent> SUMMON = register("boss_summon");
    public static final Supplier<SoundEvent> SLASH = register("boss_slash");
    public static final Supplier<SoundEvent> RETREAT = register("boss_mirror_retreat");
    public static final Supplier<SoundEvent> CHARGE = register("boss_collapse_charge");
    public static final Supplier<SoundEvent> COLLAPSE = register("boss_collapse_boom");
    public static final Supplier<SoundEvent> STAGGER = register("boss_stagger");
    public static final Supplier<SoundEvent> DEATH = register("boss_death");

    public static final Supplier<SoundEvent> COIN = register("greed_coin");
    public static final Supplier<SoundEvent> LEDGER = register("greed_ledger");
    public static final Supplier<SoundEvent> MIDAS = register("greed_midas");
    public static final Supplier<SoundEvent> VORTEX = register("greed_vortex");
    public static final Supplier<SoundEvent> FEVER = register("greed_fever");
    public static final Supplier<SoundEvent> PRESSURE = register("greed_pressure");
    public static final Supplier<SoundEvent> SOVEREIGNTY = register("greed_sovereignty");
    public static final Supplier<SoundEvent> ALLOCATE = register("greed_allocate");

    public static final Supplier<SoundEvent> GILDED = register("resonance_envy_greed");
    public static final Supplier<SoundEvent> TREASURY = register("treasury_ambient");
    public static final Supplier<SoundEvent> TREASURY_ADDITION = register("treasury_ambient_addition");
    public static final Supplier<SoundEvent> TAX_IDLE = register("gilded_taxman_idle");
    public static final Supplier<SoundEvent> TAX_CAST = register("gilded_taxman_cast");
    public static final Supplier<SoundEvent> TAX_HURT = register("gilded_taxman_hurt");
    public static final Supplier<SoundEvent> TAX_DEATH = register("gilded_taxman_death");
    public static final Supplier<SoundEvent> WARDEN_IDLE = register("vault_warden_idle");
    public static final Supplier<SoundEvent> WARDEN_SLAM = register("vault_warden_slam");
    public static final Supplier<SoundEvent> WARDEN_LOCK = register("vault_warden_lock");
    public static final Supplier<SoundEvent> WARDEN_HURT = register("vault_warden_hurt");
    public static final Supplier<SoundEvent> WARDEN_DEATH = register("vault_warden_death");
    public static final Supplier<SoundEvent> GOLD_SUMMON = register("greed_boss_summon");
    public static final Supplier<SoundEvent> SEIZE = register("greed_boss_seize");
    public static final Supplier<SoundEvent> LOCK_BREAK = register("greed_boss_lock_break");
    public static final Supplier<SoundEvent> HEART_OPEN = register("greed_boss_heart_open");
    public static final Supplier<SoundEvent> SNAP_SHUT = register("greed_boss_snap_shut");
    public static final Supplier<SoundEvent> COUNTER = register("greed_boss_counter");
    public static final Supplier<SoundEvent> GOLD_STAGGER = register("greed_boss_stagger");
    public static final Supplier<SoundEvent> GOLD_DEATH = register("greed_boss_death");

    public static final Supplier<SoundEvent> HOLLOW = register("wrath_hollow");
    public static final Supplier<SoundEvent> CLEAVE = register("wrath_cleave");
    public static final Supplier<SoundEvent> LEAP = register("wrath_leap");
    public static final Supplier<SoundEvent> ROAR = register("wrath_roar");
    public static final Supplier<SoundEvent> ANVIL = register("wrath_counter");
    public static final Supplier<SoundEvent> EMBER = register("wrath_ember");
    public static final Supplier<SoundEvent> INCARNATE = register("wrath_incarnate");
    public static final Supplier<SoundEvent> ARC = register("wrath_arc");
    public static final Supplier<SoundEvent> DETONATE = register("wrath_detonate");

    public static final Supplier<SoundEvent> FIRE_MIRROR = register("resonance_wrath_envy");
    public static final Supplier<SoundEvent> TEMPER = register("resonance_wrath_greed");
    public static final Supplier<SoundEvent> GRUB_IDLE = register("grub_idle");
    public static final Supplier<SoundEvent> GRUB_HURT = register("grub_hurt");
    public static final Supplier<SoundEvent> GRUB_SPIT = register("grub_spit");
    public static final Supplier<SoundEvent> GRUB_BURST = register("grub_burst");
    public static final Supplier<SoundEvent> ATTENDANT_IDLE = register("attendant_idle");
    public static final Supplier<SoundEvent> ATTENDANT_HURT = register("attendant_hurt");
    public static final Supplier<SoundEvent> ATTENDANT_DEATH = register("attendant_death");
    public static final Supplier<SoundEvent> ATTENDANT_GORGE = register("attendant_gorge");
    public static final Supplier<SoundEvent> ATTENDANT_CHOKE = register("attendant_choke");
    public static final Supplier<SoundEvent> BANQUET_RESONANCE = register("banquet_resonance");
    public static final Supplier<SoundEvent> BANQUET_AMBIENT = register("banquet_ambient");
    public static final Supplier<SoundEvent> BANQUET_AMBIENT_ADDITION = register("banquet_ambient_addition");
    public static final Supplier<SoundEvent> FISSURE = register("fissure_ambient");
    public static final Supplier<SoundEvent> FISSURE_THUNDER = register("fissure_thunder");
    public static final Supplier<SoundEvent> FISSURE_ADDITION = register("fissure_ambient_addition");
    public static final Supplier<SoundEvent> LEECH_IDLE = register("blister_leech_idle");
    public static final Supplier<SoundEvent> LEECH_SPIT = register("blister_leech_spit");
    public static final Supplier<SoundEvent> LEECH_HURT = register("blister_leech_hurt");
    public static final Supplier<SoundEvent> LEECH_BURST = register("blister_leech_rupture");
    public static final Supplier<SoundEvent> MAW_IDLE = register("maw_stalker_idle");
    public static final Supplier<SoundEvent> MAW_POUNCE = register("maw_stalker_pounce");
    public static final Supplier<SoundEvent> MAW_HURT = register("maw_stalker_hurt");
    public static final Supplier<SoundEvent> MAW_LOCK = register("maw_stalker_lock");
    public static final Supplier<SoundEvent> MAW_DEATH = register("maw_stalker_death");

    public static final Supplier<SoundEvent> MAW_BITE = register("gluttony_bite");
    public static final Supplier<SoundEvent> STOMP = register("gluttony_stomp");
    public static final Supplier<SoundEvent> BELCH = register("gluttony_belch");
    public static final Supplier<SoundEvent> ECLIPSE = register("gluttony_eclipse");
    public static final Supplier<SoundEvent> BURST_MAW = register("gluttony_burst_maw");
    public static final Supplier<SoundEvent> GULP = register("gluttony_gulp");
    public static final Supplier<SoundEvent> FEAST = register("gluttony_feast");
    public static final Supplier<SoundEvent> BACKLASH = register("gluttony_backlash");
    public static final Supplier<SoundEvent> RELEASE = register("gluttony_release");
    public static final Supplier<SoundEvent> MASS_CHARGE = register("gluttony_charge_crush");
    public static final Supplier<SoundEvent> MASS_TRAMPLE = register("gluttony_trample_step");
    public static final Supplier<SoundEvent> MASS_IMPACT = register("gluttony_impact_crater");
    public static final Supplier<SoundEvent> METEOR_IMPACT = register("gluttony_meteor_impact");
    public static final Supplier<SoundEvent> METEOR_FALL = register("gluttony_meteor_fall");

    public static void maw(ServerPlayer p, Supplier<SoundEvent> cue) {
        layer(p.serverLevel(), p, cue.get(), .85f, 1);
        layer(p.serverLevel(), p, cue == MAW_BITE || cue == GULP ? SoundEvents.PLAYER_BURP
                : cue == ECLIPSE || cue == BURST_MAW ? SoundEvents.WARDEN_SONIC_BOOM : SoundEvents.HONEY_BLOCK_SLIDE, .33f, .8f);
    }

    private record LayeredCue(Supplier<SoundEvent> sound, SoundEvent accent, float accentPitch, float volume) {}

    private static final Map<String, LayeredCue> LUST = Map.ofEntries(
            Map.entry("mark", new LayeredCue(register("lust_mark"), SoundEvents.AMETHYST_BLOCK_CHIME, 1.54f, .35f)),
            Map.entry("transfer", new LayeredCue(register("lust_transfer"), SoundEvents.WARDEN_HEARTBEAT, 1.28f, .44f)),
            Map.entry("backlash", new LayeredCue(register("lust_backlash"), SoundEvents.CHAIN_HIT, 1.16f, .67f)),
            Map.entry("death", new LayeredCue(register("lust_death"), SoundEvents.AMETHYST_CLUSTER_BREAK, .73f, .58f)),
            Map.entry("kiss", new LayeredCue(register("lust_kiss"), SoundEvents.PLAYER_ATTACK_SWEEP, .79f, .82f)),
            Map.entry("step", new LayeredCue(register("lust_step"), SoundEvents.ENDERMAN_TELEPORT, 1.47f, .67f)),
            Map.entry("vow", new LayeredCue(register("lust_vow"), SoundEvents.WARDEN_HEARTBEAT, .76f, .74f)),
            Map.entry("theater", new LayeredCue(register("lust_theater"), SoundEvents.BEACON_ACTIVATE, .81f, .88f)),
            Map.entry("finale", new LayeredCue(register("lust_finale"), SoundEvents.GLASS_BREAK, .67f, .94f)),
            Map.entry("whip", new LayeredCue(register("lust_whip"), SoundEvents.PLAYER_ATTACK_SWEEP, 1.23f, .76f)),
            Map.entry("oath", new LayeredCue(register("lust_oath"), SoundEvents.CHAIN_BREAK, .68f, .88f)));

    public static void lust(ServerPlayer p, String suffix) {
        LayeredCue cue = LUST.get(suffix);
        if (cue == null) throw new IllegalArgumentException("Unknown lust sound: " + suffix);
        layer(p.serverLevel(), p, cue.sound().get(), cue.volume(), 1);
        layer(p.serverLevel(), p, cue.accent(), .28f * cue.volume(), cue.accentPitch());
    }

    private static final Map<String, LayeredCue> PRIDE = Map.ofEntries(
            Map.entry("verdict", new LayeredCue(register("pride_verdict"), SoundEvents.PLAYER_ATTACK_SWEEP, 0.72f, .72f)),
            Map.entry("step", new LayeredCue(register("pride_step"), SoundEvents.ENDERMAN_TELEPORT, 0.79f, .72f)),
            Map.entry("edict", new LayeredCue(register("pride_edict"), SoundEvents.BEACON_ACTIVATE, 0.86f, .72f)),
            Map.entry("throne", new LayeredCue(register("pride_throne"), SoundEvents.BEACON_POWER_SELECT, 0.93f, .72f)),
            Map.entry("finale", new LayeredCue(register("pride_finale"), SoundEvents.GLASS_BREAK, 1.00f, .72f)),
            Map.entry("cap", new LayeredCue(register("pride_cap"), SoundEvents.WARDEN_HEARTBEAT, 1.07f, .72f)),
            Map.entry("witness", new LayeredCue(register("pride_witness"), SoundEvents.AMETHYST_BLOCK_CHIME, 1.14f, .72f)),
            Map.entry("blade", new LayeredCue(register("pride_blade"), SoundEvents.PLAYER_ATTACK_SWEEP, 1.21f, .72f)));

    public static void pride(ServerPlayer p, String suffix) {
        LayeredCue cue = PRIDE.get(suffix);
        if (cue == null) throw new IllegalArgumentException("Unknown pride sound: " + suffix);
        layer(p.serverLevel(), p, cue.sound().get(), cue.volume(), 1);
        layer(p.serverLevel(), p, cue.accent(), .28f * cue.volume(), cue.accentPitch());
    }

    private record FirmamentCue(Supplier<SoundEvent> sound, SoundEvent accent, float pitch, SoundSource category) {}

    private static final Map<String, FirmamentCue> FIRMAMENT = Map.ofEntries(
            Map.entry("ambient", new FirmamentCue(register("firmament_ambient"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, .62f, SoundSource.AMBIENT)),
            Map.entry("ambient_addition", new FirmamentCue(register("firmament_ambient_addition"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, .93f, SoundSource.AMBIENT)),
            Map.entry("open", new FirmamentCue(register("firmament_open"),
                    SoundEvents.BEACON_ACTIVATE, .74f, SoundSource.BLOCKS)),
            Map.entry("travel", new FirmamentCue(register("firmament_travel"),
                    SoundEvents.ENDERMAN_TELEPORT, 1.28f, SoundSource.BLOCKS)),
            Map.entry("guide", new FirmamentCue(register("firmament_guide"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, 1.36f, SoundSource.PLAYERS)),
            Map.entry("seal", new FirmamentCue(register("firmament_seal"),
                    SoundEvents.CHAIN_HIT, .82f, SoundSource.PLAYERS)),
            Map.entry("charge", new FirmamentCue(register("firmament_charge"),
                    SoundEvents.CHAIN_HIT, 1.42f, SoundSource.HOSTILE)),
            Map.entry("cleave", new FirmamentCue(register("firmament_cleave"),
                    SoundEvents.PLAYER_ATTACK_SWEEP, 1.26f, SoundSource.HOSTILE)),
            Map.entry("stun", new FirmamentCue(register("firmament_stun"),
                    SoundEvents.GLASS_BREAK, .71f, SoundSource.HOSTILE)),
            Map.entry("chant", new FirmamentCue(register("firmament_chant"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, .68f, SoundSource.HOSTILE)),
            Map.entry("ray", new FirmamentCue(register("firmament_ray"),
                    SoundEvents.PLAYER_ATTACK_SWEEP, 1.59f, SoundSource.HOSTILE)),
            Map.entry("burst", new FirmamentCue(register("firmament_burst"),
                    SoundEvents.AMETHYST_CLUSTER_BREAK, .83f, SoundSource.HOSTILE)));

    public static void firmament(Entity source, String suffix) {
        firmament(source.level(), source.blockPosition(), suffix);
    }

    public static void firmament(Level level, BlockPos pos, String suffix) {
        if (!(level instanceof ServerLevel server)) return;
        FirmamentCue cue = FIRMAMENT.get(suffix);
        if (cue == null) throw new IllegalArgumentException("Unknown firmament sound: " + suffix);
        float volume = switch (suffix) {
            case "cleave", "ray" -> .62f;
            case "guide", "seal" -> .72f;
            default -> .90f;
        };
        server.playSound(null, pos, cue.sound().get(), cue.category(), volume, 1);
        server.playSound(null, pos, cue.accent(), cue.category(), .27f * volume, cue.pitch());
    }

    private record GardenCue(Supplier<SoundEvent> sound, SoundEvent accent, float pitch, SoundSource category) {}

    private static final Map<String, GardenCue> GARDEN = Map.ofEntries(
            Map.entry("ambient", new GardenCue(register("garden_ambient"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, .62f, SoundSource.AMBIENT)),
            Map.entry("ambient_addition", new GardenCue(register("garden_ambient_addition"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, .93f, SoundSource.AMBIENT)),
            Map.entry("open", new GardenCue(register("garden_open"),
                    SoundEvents.BEACON_ACTIVATE, .74f, SoundSource.BLOCKS)),
            Map.entry("travel", new GardenCue(register("garden_travel"),
                    SoundEvents.ENDERMAN_TELEPORT, 1.28f, SoundSource.BLOCKS)),
            Map.entry("guide", new GardenCue(register("garden_guide"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, 1.36f, SoundSource.PLAYERS)),
            Map.entry("seal", new GardenCue(register("garden_seal"),
                    SoundEvents.CHAIN_HIT, .82f, SoundSource.PLAYERS)),
            Map.entry("dancer_charge", new GardenCue(register("garden_dancer_charge"),
                    SoundEvents.CHAIN_HIT, 1.42f, SoundSource.HOSTILE)),
            Map.entry("dancer_dash", new GardenCue(register("garden_dancer_dash"),
                    SoundEvents.PLAYER_ATTACK_SWEEP, 1.26f, SoundSource.HOSTILE)),
            Map.entry("dancer_stun", new GardenCue(register("garden_dancer_stun"),
                    SoundEvents.GLASS_BREAK, .71f, SoundSource.HOSTILE)),
            Map.entry("siren_cast", new GardenCue(register("garden_siren_cast"),
                    SoundEvents.AMETHYST_BLOCK_CHIME, .68f, SoundSource.HOSTILE)),
            Map.entry("siren_shot", new GardenCue(register("garden_siren_shot"),
                    SoundEvents.PLAYER_ATTACK_SWEEP, 1.59f, SoundSource.HOSTILE)),
            Map.entry("snare", new GardenCue(register("garden_snare"),
                    SoundEvents.CHAIN_HIT, .65f, SoundSource.HOSTILE)),
            Map.entry("interrupt", new GardenCue(register("garden_interrupt"),
                    SoundEvents.AMETHYST_CLUSTER_BREAK, .83f, SoundSource.HOSTILE)));

    public static void garden(Entity source, String suffix) {
        garden(source.level(), source.blockPosition(), suffix);
    }

    public static void garden(Level level, BlockPos pos, String suffix) {
        if (!(level instanceof ServerLevel server)) return;
        GardenCue cue = GARDEN.get(suffix);
        if (cue == null) throw new IllegalArgumentException("Unknown garden sound: " + suffix);
        float volume = switch (suffix) {
            case "dancer_dash", "siren_shot" -> .62f;
            case "guide", "seal" -> .72f;
            default -> .90f;
        };
        server.playSound(null, pos, cue.sound().get(), cue.category(), volume, 1);
        server.playSound(null, pos, cue.accent(), cue.category(), .27f * volume, cue.pitch());
    }

    private static final Map<String, LayeredCue> ASMODEUS = Map.ofEntries(
            Map.entry("summon", new LayeredCue(register("asmodeus_summon"), SoundEvents.BEACON_ACTIVATE, .64f, 2.8f)),
            Map.entry("decoys", new LayeredCue(register("asmodeus_decoys"), SoundEvents.CHAIN_HIT, 1.39f, 2.3f)),
            Map.entry("break", new LayeredCue(register("asmodeus_break"), SoundEvents.GLASS_BREAK, 1.12f, 1.1f)),
            Map.entry("absorb", new LayeredCue(register("asmodeus_absorb"), SoundEvents.WARDEN_HEARTBEAT, .73f, 2.3f)),
            Map.entry("censers", new LayeredCue(register("asmodeus_censers"), SoundEvents.AMETHYST_BLOCK_CHIME, 1.45f, 2.6f)),
            Map.entry("curtain", new LayeredCue(register("asmodeus_curtain"), SoundEvents.WARDEN_SONIC_BOOM, .87f, 2.8f)),
            Map.entry("stagger", new LayeredCue(register("asmodeus_stagger"), SoundEvents.AMETHYST_CLUSTER_BREAK, .68f, 2.2f)),
            Map.entry("waltz", new LayeredCue(register("asmodeus_waltz"), SoundEvents.CHAIN_HIT, .91f, 2.5f)),
            Map.entry("bow", new LayeredCue(register("asmodeus_bow"), SoundEvents.WARDEN_HEARTBEAT, .89f, 2.3f)),
            Map.entry("strangle", new LayeredCue(register("asmodeus_strangle"), SoundEvents.PLAYER_ATTACK_SWEEP, .54f, 2.7f)),
            Map.entry("phase", new LayeredCue(register("asmodeus_phase"), SoundEvents.BEACON_ACTIVATE, 1.29f, 2.6f)),
            Map.entry("death", new LayeredCue(register("asmodeus_death"), SoundEvents.CHAIN_BREAK, .63f, 2.8f)));

    public static void asmodeus(Entity source, String suffix) {
        if (!(source.level() instanceof ServerLevel level)) return;
        LayeredCue cue = ASMODEUS.get(suffix);
        if (cue == null) throw new IllegalArgumentException("Unknown Asmodeus sound: " + suffix);
        // Only transpose the accent; the main track follows the server’s 20 Hz attack windows.
        level.playSound(null, source.blockPosition(), cue.sound().get(), SoundSource.HOSTILE, cue.volume(), 1);
        level.playSound(null, source.blockPosition(), cue.accent(), SoundSource.HOSTILE, .34f, cue.accentPitch());
    }

    private static final Map<String, LayeredCue> LUCIFER = Map.ofEntries(
            Map.entry("summon", new LayeredCue(register("lucifer_summon"), SoundEvents.BEACON_ACTIVATE, .64f, 2.8f)),
            Map.entry("mirrors", new LayeredCue(register("lucifer_mirrors"), SoundEvents.CHAIN_HIT, 1.39f, 2.3f)),
            Map.entry("break", new LayeredCue(register("lucifer_break"), SoundEvents.GLASS_BREAK, 1.12f, 1.1f)),
            Map.entry("absorb", new LayeredCue(register("lucifer_absorb"), SoundEvents.WARDEN_HEARTBEAT, .73f, 2.3f)),
            Map.entry("cores", new LayeredCue(register("lucifer_cores"), SoundEvents.AMETHYST_BLOCK_CHIME, 1.45f, 2.6f)),
            Map.entry("skyfall", new LayeredCue(register("lucifer_skyfall"), SoundEvents.WARDEN_SONIC_BOOM, .87f, 2.8f)),
            Map.entry("stagger", new LayeredCue(register("lucifer_stagger"), SoundEvents.AMETHYST_CLUSTER_BREAK, .68f, 2.2f)),
            Map.entry("sweep", new LayeredCue(register("lucifer_sweep"), SoundEvents.CHAIN_HIT, .91f, 2.5f)),
            Map.entry("imbalance", new LayeredCue(register("lucifer_imbalance"), SoundEvents.WARDEN_HEARTBEAT, .89f, 2.3f)),
            Map.entry("judgment", new LayeredCue(register("lucifer_judgment"), SoundEvents.PLAYER_ATTACK_SWEEP, .54f, 2.7f)),
            Map.entry("phase", new LayeredCue(register("lucifer_phase"), SoundEvents.BEACON_ACTIVATE, 1.29f, 2.6f)),
            Map.entry("death", new LayeredCue(register("lucifer_death"), SoundEvents.CHAIN_BREAK, .63f, 2.8f)));

    public static void lucifer(Entity source, String suffix) {
        if (!(source.level() instanceof ServerLevel level)) return;
        LayeredCue cue = LUCIFER.get(suffix);
        if (cue == null) throw new IllegalArgumentException("Unknown Lucifer sound: " + suffix);
        // Only transpose the accent; the main track follows the server’s 20 Hz attack windows.
        level.playSound(null, source.blockPosition(), cue.sound().get(), SoundSource.HOSTILE, cue.volume(), 1);
        level.playSound(null, source.blockPosition(), cue.accent(), SoundSource.HOSTILE, .34f, cue.accentPitch());
    }

    private record SlothCue(Supplier<SoundEvent> sound, SoundEvent accent, float pitch) {}

    private static final Map<String, SlothCue> SLOTH = Map.ofEntries(
            Map.entry("stance", new SlothCue(register("sloth_stance"), SoundEvents.WARDEN_HEARTBEAT, .74f)),
            Map.entry("full", new SlothCue(register("sloth_full"), SoundEvents.BELL_BLOCK, .84f)),
            Map.entry("refund", new SlothCue(register("sloth_refund"), SoundEvents.AMETHYST_BLOCK_CHIME, 1.28f)),
            Map.entry("slump", new SlothCue(register("sloth_slump"), SoundEvents.WARDEN_HEARTBEAT, .58f)),
            Map.entry("crush", new SlothCue(register("sloth_crush"), SoundEvents.ANVIL_LAND, .56f)),
            Map.entry("blink", new SlothCue(register("sloth_blink"), SoundEvents.ENDERMAN_TELEPORT, 1.18f)),
            Map.entry("mist", new SlothCue(register("sloth_mist"), SoundEvents.AMETHYST_BLOCK_CHIME, .68f)),
            Map.entry("veil", new SlothCue(register("sloth_veil"), SoundEvents.BEACON_AMBIENT, .77f)),
            Map.entry("counter", new SlothCue(register("sloth_counter"), SoundEvents.ANVIL_USE, .83f)),
            Map.entry("slumber", new SlothCue(register("sloth_slumber"), SoundEvents.WARDEN_HEARTBEAT, .52f)),
            Map.entry("finale", new SlothCue(register("sloth_finale"), SoundEvents.WARDEN_SONIC_BOOM, .61f)),
            Map.entry("mark", new SlothCue(register("sloth_mark"), SoundEvents.AMETHYST_BLOCK_CHIME, .91f)),
            Map.entry("bow_draw", new SlothCue(register("sloth_bow_draw"), SoundEvents.WOOD_HIT, .7f)),
            Map.entry("bow_loose", new SlothCue(register("sloth_bow_loose"), SoundEvents.ARROW_SHOOT, 1.2f)),
            Map.entry("bow_volley", new SlothCue(register("sloth_bow_volley"), SoundEvents.BELL_BLOCK, .78f)),
            Map.entry("bow_hit", new SlothCue(register("sloth_bow_hit"), SoundEvents.SNOW_BREAK, 1.35f)));

    public static void sloth(ServerPlayer p, String key) {
        SlothCue cue = SLOTH.get(key);
        if (cue == null) throw new IllegalArgumentException("Unknown sloth sound: " + key);
        layer(p.serverLevel(), p, cue.sound().get(), .85f, 1);
        layer(p.serverLevel(), p, cue.accent(), .28f, cue.pitch());
    }

    private static final Map<String, SlothCue> SLUMBER = Map.ofEntries(
            Map.entry("ambient", new SlothCue(register("slumber_ambient"), SoundEvents.WARDEN_HEARTBEAT, .54f)),
            Map.entry("ambient_addition", new SlothCue(register("slumber_ambient_addition"), SoundEvents.AMETHYST_BLOCK_CHIME, .57f)),
            Map.entry("cloud", new SlothCue(register("slumber_cloud"), SoundEvents.BEACON_AMBIENT, .72f)),
            Map.entry("lift", new SlothCue(register("slumber_lift"), SoundEvents.AMETHYST_BLOCK_CHIME, .86f)),
            Map.entry("keeper_wind", new SlothCue(register("slumber_keeper_wind"), SoundEvents.CHAIN_HIT, .78f)),
            Map.entry("keeper_slam", new SlothCue(register("slumber_keeper_slam"), SoundEvents.ANVIL_LAND, .58f)),
            Map.entry("keeper_break", new SlothCue(register("slumber_keeper_break"), SoundEvents.CHAIN_BREAK, 1.24f)),
            Map.entry("weaver_cast", new SlothCue(register("slumber_weaver_cast"), SoundEvents.AMETHYST_BLOCK_CHIME, 1.18f)),
            Map.entry("bubble_pop", new SlothCue(register("slumber_bubble_pop"), SoundEvents.SLIME_SQUISH, 1.56f)),
            Map.entry("resonance", new SlothCue(register("slumber_resonance"), SoundEvents.BELL_BLOCK, .64f)));

    public static void slumber(Entity source, String key) {
        if (!(source.level() instanceof ServerLevel level)) return;
        SlothCue cue = SLUMBER.get(key);
        if (cue == null) throw new IllegalArgumentException("Unknown slumber sound: " + key);
        SoundSource category = switch (key) {
            case "ambient", "ambient_addition", "cloud", "lift" -> SoundSource.AMBIENT;
            case "resonance" -> SoundSource.PLAYERS;
            default -> SoundSource.HOSTILE;
        };
        level.playSound(null, source.blockPosition(), cue.sound().get(), category, .85f, 1);
        level.playSound(null, source.blockPosition(), cue.accent(), category, .28f, cue.pitch());
    }

    private static final Map<String, SlothCue> BELPHEGOR = Map.ofEntries(
            Map.entry("summon", new SlothCue(register("belphegor_summon"), SoundEvents.BELL_BLOCK, .53f)),
            Map.entry("press", new SlothCue(register("belphegor_press"), SoundEvents.CHAIN_HIT, .63f)),
            Map.entry("bubbles", new SlothCue(register("belphegor_bubbles"), SoundEvents.SLIME_SQUISH, 1.36f)),
            Map.entry("nap", new SlothCue(register("belphegor_nap"), SoundEvents.WARDEN_HEARTBEAT, .54f)),
            Map.entry("delegate", new SlothCue(register("belphegor_delegate"), SoundEvents.AMETHYST_BLOCK_CHIME, 1.17f)),
            Map.entry("break", new SlothCue(register("belphegor_break"), SoundEvents.GLASS_BREAK, .87f)),
            Map.entry("wake", new SlothCue(register("belphegor_wake"), SoundEvents.RAVAGER_ROAR, .76f)),
            Map.entry("pressure", new SlothCue(register("belphegor_pressure"), SoundEvents.WARDEN_HEARTBEAT, .84f)),
            Map.entry("smash", new SlothCue(register("belphegor_smash"), SoundEvents.ANVIL_LAND, .57f)),
            Map.entry("exhausted", new SlothCue(register("belphegor_exhausted"), SoundEvents.AMETHYST_BLOCK_CHIME, .68f)),
            Map.entry("roll", new SlothCue(register("belphegor_roll"), SoundEvents.WARDEN_SONIC_BOOM, .61f)),
            Map.entry("death", new SlothCue(register("belphegor_death"), SoundEvents.WARDEN_DEATH, .71f)));

    public static void belphegor(Entity source, String key) {
        if (!(source.level() instanceof ServerLevel level)) return;
        SlothCue cue = BELPHEGOR.get(key);
        if (cue == null) throw new IllegalArgumentException("Unknown Belphegor sound: " + key);
        level.playSound(null, source.blockPosition(), cue.sound().get(), SoundSource.HOSTILE, 3, 1);
        level.playSound(null, source.blockPosition(), cue.accent(), SoundSource.HOSTILE, .35f, cue.pitch());
    }

    public static void wrath(ServerPlayer p, Supplier<SoundEvent> cue) {
        if (cue == HOLLOW) {
            p.playNotifySound(cue.get(), SoundSource.PLAYERS, .85f, 1);
            p.playNotifySound(SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, .48f, .66f);
            return;
        }
        var accent = cue == CLEAVE ? SoundEvents.ANVIL_LAND : cue == LEAP ? SoundEvents.FIRECHARGE_USE
                : cue == ROAR ? SoundEvents.RAVAGER_ROAR : cue == ANVIL ? SoundEvents.ANVIL_USE
                : cue == EMBER ? SoundEvents.TOTEM_USE : cue == INCARNATE ? SoundEvents.BEACON_ACTIVATE
                : cue == ARC ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.GLASS_BREAK;
        layer(p.serverLevel(), p, cue.get(), .85f, 1);
        layer(p.serverLevel(), p, accent, .32f, cue == LEAP || cue == ARC ? 1.32f : .68f);
    }

    public static final Supplier<SoundEvent> MOLOCH_SUMMON = register("wrath_boss_summon");
    public static final Supplier<SoundEvent> MOLOCH_SELF_FLAY = register("wrath_boss_self_flay");
    public static final Supplier<SoundEvent> MOLOCH_ANVIL_SMASH = register("wrath_boss_anvil_smash");
    public static final Supplier<SoundEvent> MOLOCH_UMBILICAL_DRAIN = register("wrath_boss_umbilical_drain");
    public static final Supplier<SoundEvent> MOLOCH_SEVER = register("wrath_boss_sever");
    public static final Supplier<SoundEvent> MOLOCH_BLOOD_ERUPTION = register("wrath_boss_blood_eruption");
    public static final Supplier<SoundEvent> MOLOCH_BITE = register("wrath_boss_bite");
    public static final Supplier<SoundEvent> MOLOCH_STAGGER = register("wrath_boss_stagger");
    public static final Supplier<SoundEvent> MOLOCH_DEATH = register("wrath_boss_death");

    public static final Supplier<SoundEvent> BEELZEBUB_SUMMON = register("beelzebub_summon");
    public static final Supplier<SoundEvent> BEELZEBUB_BITE_SWEEP = register("beelzebub_bite_sweep");
    public static final Supplier<SoundEvent> BEELZEBUB_VACUUM_FEAST = register("beelzebub_vacuum_feast");
    public static final Supplier<SoundEvent> BEELZEBUB_GASTRIC_BOIL = register("beelzebub_gastric_boil");
    public static final Supplier<SoundEvent> BEELZEBUB_REGURGITATE = register("beelzebub_regurgitate");
    public static final Supplier<SoundEvent> BEELZEBUB_BITE = register("beelzebub_bite");
    public static final Supplier<SoundEvent> BEELZEBUB_STAGGER = register("beelzebub_stagger");
    public static final Supplier<SoundEvent> BEELZEBUB_RAGE = register("beelzebub_rage");
    public static final Supplier<SoundEvent> BEELZEBUB_DEATH = register("beelzebub_death");

    public static void beelzebub(com.sincrown.banquet.StarEaterBeelzebub boss, Supplier<SoundEvent> cue) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        var accent = cue == BEELZEBUB_GASTRIC_BOIL ? SoundEvents.WARDEN_HEARTBEAT
                : cue == BEELZEBUB_BITE || cue == BEELZEBUB_BITE_SWEEP ? SoundEvents.SHIELD_BREAK
                : cue == BEELZEBUB_STAGGER ? SoundEvents.GLASS_BREAK : cue == BEELZEBUB_DEATH ? SoundEvents.WARDEN_DEATH
                : cue == BEELZEBUB_VACUUM_FEAST || cue == BEELZEBUB_REGURGITATE ? SoundEvents.SLIME_SQUISH : SoundEvents.RAVAGER_ROAR;
        float speed = boss.phase() == 3 && cue == BEELZEBUB_GASTRIC_BOIL ? 4f/3 : 1;
        level.playSound(null, boss.blockPosition(), cue.get(), SoundSource.HOSTILE, 3, speed);
        level.playSound(null, boss.blockPosition(), accent, SoundSource.HOSTILE, .65f, .68f * speed);
    }

    public static void moloch(com.sincrown.fissure.BloodFurnaceBehemoth boss, Supplier<SoundEvent> cue) {
        if (!(boss.level() instanceof ServerLevel level)) return;
        var accent = cue == MOLOCH_ANVIL_SMASH ? SoundEvents.ANVIL_LAND : cue == MOLOCH_SEVER ? SoundEvents.CHAIN_BREAK
                : cue == MOLOCH_UMBILICAL_DRAIN ? SoundEvents.WARDEN_HEARTBEAT : cue == MOLOCH_DEATH ? SoundEvents.WARDEN_DEATH
                : cue == MOLOCH_BLOOD_ERUPTION ? SoundEvents.FIRECHARGE_USE : cue == MOLOCH_SELF_FLAY ? SoundEvents.SLIME_SQUISH
                : cue == MOLOCH_BITE ? SoundEvents.SHIELD_BREAK : SoundEvents.RAVAGER_ROAR;
        float speed = boss.phase() == 3 && cue == MOLOCH_UMBILICAL_DRAIN ? 4f/3 : 1;
        level.playSound(null, boss.blockPosition(), cue.get(), SoundSource.HOSTILE, 3, speed);
        level.playSound(null, boss.blockPosition(), accent, SoundSource.HOSTILE, .6f, .71f * speed);
    }

    public static void greedBoss(Entity source, Supplier<SoundEvent> cue) {
        if (!(source.level() instanceof ServerLevel level)) return;
        var accent = cue == SEIZE ? SoundEvents.ANVIL_USE : cue == LOCK_BREAK ? SoundEvents.GLASS_BREAK
                : cue == HEART_OPEN ? SoundEvents.BEACON_ACTIVATE : cue == SNAP_SHUT ? SoundEvents.ANVIL_LAND
                : cue == COUNTER ? SoundEvents.PLAYER_ATTACK_SWEEP : cue == GOLD_DEATH ? SoundEvents.WARDEN_DEATH
                : cue == GOLD_STAGGER ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.BELL_BLOCK;
        float pitch = cue == HEART_OPEN && source instanceof com.sincrown.treasury.GildedSovereign boss
                && boss.phase() == 3 ? 120f / 90f : 1;
        level.playSound(null, source.blockPosition(), cue.get(), SoundSource.HOSTILE, 3, pitch);
        level.playSound(null, source.blockPosition(), accent, SoundSource.HOSTILE, .65f, cue == LOCK_BREAK ? 1.36f : .68f);
    }

    public static void reaper(ServerPlayer p) {
        layer(p.serverLevel(), p, LEDGER.get(), .65f, 1.15f);
        layer(p.serverLevel(), p, SoundEvents.PLAYER_ATTACK_SWEEP, .95f, .84f);
    }

    public static void greed(ServerPlayer p, Supplier<SoundEvent> cue) {
        var accent = cue == LEDGER ? SoundEvents.ANVIL_LAND : cue == MIDAS ? SoundEvents.AMETHYST_CLUSTER_BREAK
                : cue == VORTEX ? SoundEvents.BEACON_AMBIENT : cue == FEVER ? SoundEvents.BELL_BLOCK
                : cue == PRESSURE ? SoundEvents.ANVIL_USE : cue == SOVEREIGNTY ? SoundEvents.BEACON_ACTIVATE
                : cue == ALLOCATE ? SoundEvents.AMETHYST_BLOCK_CHIME : SoundEvents.EXPERIENCE_ORB_PICKUP;
        if (cue == ALLOCATE) {
            p.playNotifySound(cue.get(), SoundSource.PLAYERS, .6f, 1);
            p.playNotifySound(accent, SoundSource.PLAYERS, .35f, 1.55f);
        } else {
            layer(p.serverLevel(), p, cue.get(), cue == COIN ? .45f : .85f, 1);
            layer(p.serverLevel(), p, accent, .3f, cue == PRESSURE || cue == FEVER ? .68f : 1.32f);
        }
    }

    public static void boss(Entity source, Supplier<SoundEvent> cue) {
        if (!(source.level() instanceof ServerLevel level)) return;
        var accent = cue == SUMMON ? SoundEvents.WARDEN_EMERGE : cue == SLASH ? SoundEvents.PLAYER_ATTACK_SWEEP
                : cue == RETREAT ? SoundEvents.BEACON_ACTIVATE : cue == CHARGE ? SoundEvents.WARDEN_SONIC_CHARGE
                : cue == COLLAPSE ? SoundEvents.WARDEN_SONIC_BOOM : cue == STAGGER ? SoundEvents.GLASS_BREAK
                : SoundEvents.WARDEN_DEATH;
        level.playSound(null, source.blockPosition(), cue.get(), SoundSource.HOSTILE, cue == SLASH ? 1.4f : 3f, 1);
        level.playSound(null, source.blockPosition(), accent, SoundSource.HOSTILE, .52f, cue == STAGGER ? 1.26f : .76f);
    }

    public static void portal(ServerLevel level, BlockPos pos, boolean travel) {
        level.playSound(null,pos,(travel ? TRAVEL : OPEN).get(),SoundSource.BLOCKS,1,1);
        level.playSound(null,pos,travel ? SoundEvents.ENDERMAN_TELEPORT : SoundEvents.BEACON_ACTIVATE,
                SoundSource.BLOCKS,.38f,travel ? .63f : 1.24f);
    }

    public static void envy(Entity source, Supplier<SoundEvent> cue) {
        if (!(source.level() instanceof ServerLevel level)) return;
        layer(level, source, cue.get(), cue == STEAL ? .46f : .88f, 1);
        var accent = cue == ECLIPSE_TRINITY ? SoundEvents.WARDEN_SONIC_BOOM
                : cue == BLOOD_SHADOW ? SoundEvents.PLAYER_ATTACK_SWEEP : cue == GOLD_VORTEX ? SoundEvents.FIRECHARGE_USE
                : cue == SHATTER || cue == GOLD_SHATTER ? SoundEvents.GLASS_BREAK : cue == WARN ? SoundEvents.WARDEN_HEARTBEAT
                : cue == ULTIMATE ? SoundEvents.BEACON_ACTIVATE : cue == SWAP ? SoundEvents.ENDERMAN_TELEPORT
                : cue == BURST ? SoundEvents.AMETHYST_CLUSTER_BREAK : SoundEvents.AMETHYST_BLOCK_CHIME;
        layer(level, source, accent, .32f, cue == RIVAL || cue == STEAL ? 1.46f : .74f);
    }

    private ModSounds() {}

    private static Supplier<SoundEvent> register(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(SinCrown.id(id)));
    }

    public static void awaken(ServerLevel level, BlockPos pos) {
        level.playSound(null, pos, AWAKEN.get(), SoundSource.BLOCKS, 1.25f, 1);
        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, .4f, .82f);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .6f, 1.25f);
    }

    public static void pedestal(ServerLevel level, BlockPos pos, boolean placing) {
        level.playSound(null, pos, PLACE.get(), SoundSource.BLOCKS, .65f, placing ? 1 : 1.3f);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, .42f, placing ? .82f : 1.2f);
    }

    public static void unlock(ServerPlayer player) {
        player.playNotifySound(UNLOCK.get(), SoundSource.PLAYERS, .8f, 1);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, .44f, 1.45f);
    }

    public static void cast(ServerLevel level, Entity source, float pitch) {
        layer(level, source, CAST.get(), .78f, pitch);
        layer(level, source, SoundEvents.AMETHYST_BLOCK_CHIME, .55f, pitch * 1.18f);
        layer(level, source, SoundEvents.GLASS_BREAK, .2f, pitch * .72f);
    }

    public static void resonate(ServerLevel level, Entity source) {
        layer(level, source, RESONANCE.get(), .85f, 1);
        layer(level, source, SoundEvents.BEACON_ACTIVATE, .32f, 1.42f);
        layer(level, source, SoundEvents.WARDEN_HEARTBEAT, .38f, .84f);
    }

    private static void layer(ServerLevel level, Entity source, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, source.getX(), source.getY(), source.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }
}
