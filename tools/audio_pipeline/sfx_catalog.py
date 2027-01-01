"""SinCrown sound-event catalog: every event -> usage group -> theme family.

`cues.tsv` drives sounds.json, files and subtitles.  This module owns the two
editorial axes used for choosing and changing sounds:

* ``group``  - where the sound is used in play (skill UI, a path, a boss, ambient).
* ``themes`` - editorial families for grouping auditions.  A cue may combine
  more than one theme (greed_allocate mixes SKILL_UI coin layers with GREED).

Coverage is checked by tools/audio_pipeline/sfx_coverage.py; run verify_assets
or self_test after adding, renaming or moving an event.
"""

CATALOG = {
    "sin_seed": {"sin_seed_crack": ("RIFT",), "sin_seed_birth": ("ENVY",), "sin_seed_prime": ("ALTAR",)},
    "beelzebub": {"beelzebub_"+name: ("BANQUET", "BOSS") for name in
                  "summon bite_sweep vacuum_feast gastric_boil regurgitate bite stagger rage death".split()},
    "banquet": {name: ("BANQUET",) for name in
                "grub_idle grub_hurt grub_spit grub_burst attendant_idle attendant_hurt attendant_death attendant_gorge attendant_choke banquet_resonance".split()},
    "gluttony": {"gluttony_"+name: ("GLUTTONY",) for name in
                 ("bite", "stomp", "belch", "eclipse", "burst_maw", "gulp", "feast", "backlash", "release",
                  "charge_crush", "trample_step", "impact_crater", "meteor_impact", "meteor_fall")},
    "pride": {"pride_"+name: ("PRIDE",) for name in
              "verdict step edict throne finale cap witness blade".split()},
    "lust": {"lust_"+name: ("LUST",) for name in
             "mark transfer backlash death kiss step vow theater finale whip oath".split()},
    "firmament": {"firmament_"+name: ("FIRMAMENT",) for name in
                   "open travel guide seal charge cleave stun chant ray burst".split()},
    "garden": {"garden_"+name: ("GARDEN",) for name in
               "open travel guide seal dancer_charge dancer_dash dancer_stun siren_cast siren_shot snare interrupt".split()},
    "asmodeus": {"asmodeus_"+name: ("ASMODEUS",) for name in
                 "summon decoys break absorb censers curtain stagger waltz bow strangle phase death".split()},
    "lucifer": {"lucifer_"+name: ("LUCIFER",) for name in
                 "summon mirrors break absorb cores skyfall stagger sweep imbalance judgment phase death".split()},
    "sloth": {"sloth_"+name: ("SLOTH",) for name in
              "stance full refund slump crush blink mist veil counter slumber finale mark bow_draw bow_loose bow_volley bow_hit".split()},
    "slumber": {"slumber_"+name: ("SLUMBER",) for name in
                "cloud lift keeper_wind keeper_slam keeper_break weaver_cast bubble_pop resonance".split()},
    "belphegor": {"belphegor_"+name: ("BELPHEGOR",) for name in
                  "summon press bubbles nap delegate break wake pressure smash exhausted roll death".split()},
    "altar": {
        "mirror_cast": ("ENVY",),
        "resonance": ("RESONANCE",),
        "altar_awaken": ("ALTAR",),
        "altar_pedestal_place": ("ALTAR",),
    },
    "skill_ui": {
        "ui_skill_unlock": ("SKILL_UI",),
        "ui_click": ("SKILL_UI",),
        "greed_allocate": ("SKILL_UI", "GREED"),
        "stat_rise": ("GUIDANCE",),
        "guide_milestone": ("GUIDANCE",),
    },
    "exploration": {
        "wayfinding_echo": ("GUIDANCE",),
    },
    "envy": {
        "envy_steal": ("ENVY",),
        "envy_mirror_shatter": ("ENVY",),
        "envy_shadow_swap": ("ENVY",),
        "envy_overload_warn": ("ENVY",),
        "envy_overload_burst": ("ENVY",),
        "envy_ultimate": ("ENVY",),
        "envy_resonance": ("ENVY",),
        "portal_open": ("RIFT",),
        "portal_travel": ("RIFT",),
        "hollow_stalker_idle": ("RIFT",),
        "hollow_stalker_attack": ("RIFT",),
        "hollow_stalker_hurt": ("RIFT",),
        "hollow_stalker_death": ("RIFT",),
        "mirror_sentinel_idle": ("RIFT",),
        "mirror_sentinel_hurt": ("RIFT",),
        "mirror_sentinel_shield_bash": ("RIFT",),
        "mirror_sentinel_halberd_sweep": ("RIFT",),
        "mirror_sentinel_death": ("RIFT",),
        "boss_summon": ("BOSS",),
        "boss_slash": ("BOSS",),
        "boss_mirror_retreat": ("BOSS",),
        "boss_collapse_charge": ("BOSS",),
        "boss_collapse_boom": ("BOSS",),
        "boss_stagger": ("BOSS",),
        "boss_death": ("BOSS",),
    },
    "greed": {
        "greed_coin": ("GREED",),
        "greed_ledger": ("GREED",),
        "greed_midas": ("GREED",),
        "greed_vortex": ("GREED",),
        "greed_fever": ("GREED",),
        "greed_pressure": ("GREED",),
        "greed_sovereignty": ("GREED",),
        "resonance_envy_greed": ("TREASURY",),
        "gilded_taxman_idle": ("TREASURY",),
        "gilded_taxman_cast": ("TREASURY",),
        "gilded_taxman_hurt": ("TREASURY",),
        "gilded_taxman_death": ("TREASURY",),
        "vault_warden_idle": ("TREASURY",),
        "vault_warden_slam": ("TREASURY",),
        "vault_warden_lock": ("TREASURY",),
        "vault_warden_hurt": ("TREASURY",),
        "vault_warden_death": ("TREASURY",),
        "greed_boss_heart_open": ("SOVEREIGN",),
        "greed_boss_summon": ("SOVEREIGN",),
        "greed_boss_seize": ("SOVEREIGN",),
        "greed_boss_lock_break": ("SOVEREIGN",),
        "greed_boss_snap_shut": ("SOVEREIGN",),
        "greed_boss_counter": ("SOVEREIGN",),
        "greed_boss_stagger": ("SOVEREIGN",),
        "greed_boss_death": ("SOVEREIGN",),
    },
    "wrath": {
        "wrath_hollow": ("WRATH",),
        "wrath_cleave": ("WRATH",),
        "wrath_arc": ("WRATH",),
        "wrath_counter": ("WRATH",),
        "wrath_detonate": ("WRATH",),
        "wrath_leap": ("WRATH",),
        "wrath_roar": ("WRATH",),
        "wrath_ember": ("WRATH",),
        "wrath_incarnate": ("WRATH",),
        "resonance_wrath_envy": ("FISSURE",),
        "resonance_wrath_greed": ("FISSURE",),
        "blister_leech_idle": ("FISSURE",),
        "blister_leech_spit": ("FISSURE",),
        "blister_leech_hurt": ("FISSURE",),
        "blister_leech_rupture": ("FISSURE",),
        "maw_stalker_idle": ("FISSURE",),
        "maw_stalker_pounce": ("FISSURE",),
        "maw_stalker_hurt": ("FISSURE",),
        "maw_stalker_lock": ("FISSURE",),
        "maw_stalker_death": ("FISSURE",),
        "wrath_boss_umbilical_drain": ("MOLOCH",),
        "wrath_boss_summon": ("MOLOCH",),
        "wrath_boss_self_flay": ("MOLOCH",),
        "wrath_boss_anvil_smash": ("MOLOCH",),
        "wrath_boss_sever": ("MOLOCH",),
        "wrath_boss_blood_eruption": ("MOLOCH",),
        "wrath_boss_bite": ("MOLOCH",),
        "wrath_boss_stagger": ("MOLOCH",),
        "wrath_boss_death": ("MOLOCH",),
    },
    "cross": {
        "gold_shatter": ("CROSS",),
        "gold_vortex": ("CROSS",),
        "blood_shadow": ("CROSS",),
        "eclipse_trinity": ("CROSS",),
    },
    "ambient": {
        "mirror_ambient": ("AMBIENT",),
        "treasury_ambient": ("AMBIENT",),
        "banquet_ambient": ("AMBIENT",),
        "banquet_ambient_addition": ("AMBIENT",),
        "slumber_ambient": ("AMBIENT", "SLUMBER"),
        "slumber_ambient_addition": ("AMBIENT", "SLUMBER"),
        "firmament_ambient": ("AMBIENT", "FIRMAMENT"),
        "firmament_ambient_addition": ("AMBIENT", "FIRMAMENT"),
        "garden_ambient": ("AMBIENT", "GARDEN"),
        "garden_ambient_addition": ("AMBIENT", "GARDEN"),
        "fissure_thunder": ("AMBIENT",),
        "fissure_ambient": ("AMBIENT",),
        "mirror_ambient_addition": ("AMBIENT",),
        "treasury_ambient_addition": ("AMBIENT",),
        "fissure_ambient_addition": ("AMBIENT",),
    },
}


def flatten(catalog=None):
    """Return event -> {group, themes} and reject duplicate event assignments."""
    result = {}
    for group, members in (CATALOG if catalog is None else catalog).items():
        for event, themes in members.items():
            if event in result:
                raise ValueError(f"event listed in two groups: {event}")
            themes = tuple(themes)
            if not themes:
                raise ValueError(f"event has no theme: {event}")
            result[event] = {"group": group, "themes": themes}
    return result


EVENTS = flatten()
GROUPS = tuple(CATALOG)
THEME_NAMES = tuple(dict.fromkeys(theme for record in EVENTS.values() for theme in record["themes"]))


def group_of(event):
    return EVENTS[event]["group"]


def themes_of(event):
    return EVENTS[event]["themes"]


def events_in(*, groups=(), themes=(), names=()):
    """Filter events by usage group, theme family, or exact event names."""
    wanted_groups = {item.lower() for item in groups}
    wanted_themes = {item.upper() for item in themes}
    wanted_names = {item.lower() for item in names}
    selected = []
    for event, record in EVENTS.items():
        if wanted_groups and record["group"].lower() not in wanted_groups:
            continue
        if wanted_themes and not wanted_themes.intersection(record["themes"]):
            continue
        if wanted_names and event.lower() not in wanted_names:
            continue
        selected.append(event)
    return selected
