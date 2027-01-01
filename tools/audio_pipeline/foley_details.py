"""Action-specific edits. Each layer is (material, onset ms, gain, speed, cut ms).
Negative speed reverses a take. String sounds use a damped wood transient.
"""
import numpy as np

POOLS = {
    'clasp': 'rpgmetal_small1 rpgmetal_small2 rpgmetal_small3',
    'mail': 'rpgchainmail1 rpgchainmail2 rpgarmor_light',
    'silk': 'rpgcloth rpgcloth_heavy', 'mint': 'rpgcoin rpgcoin2 rpgcoin3',
    'pop': 'rpgbubble rpgbubble2 rpgbubble3',
    'fang': 'rpgbite_small rpgbite_small2 rpgbite_small3',
    'acid': 'rpgslime1 rpgslime2 rpgslime3 rpgslime10',
    'cut': 'rpgswing rpgswing2 rpgswing3',
    'drawsteel': 'rpgsword_unsheathe rpgsword_unsheathe2 rpgsword_unsheathe3',
    'peg': 'rpgwood_small', 'ring': 'rpgmetal_ringing', 'beads': 'rpgbeads',
    'vial': 'rpgbottle', 'belch': 'rpgburp', 'string': 'rpgwood_small',
}


def render_detail(score, frames, variant, seed, pools, take, rate):
    mix = np.zeros(frames)
    counts = {}
    for kind, ms, gain, speed, length in score:
        n = counts.get(kind, 0)
        counts[kind] = n + 1
        choices = (POOLS.get(kind) or pools[kind]).split()
        key = choices[(seed + variant + n) % len(choices)]
        # Keep attacks locked to gameplay; loosen only secondary gestures.
        offset = round(ms * rate / 1000 * (1 if ms == 0 or kind == 'string' else (1, .91, 1.08)[variant]))
        size = min(frames-offset, round(length * rate / 1000))
        if size <= 0:
            continue
        speed *= (1, .93, 1.06)[variant]
        x = take(key, abs(speed), size + rate // 2)
        start = max(0, np.argmax(abs(x) >= abs(x).max() * .18) - rate // 500)
        x = x[start:start+size].copy()
        if kind == 'string':
            period = round(rate / (310 * speed))
            strike = x[:period] - x[:period].mean()
            # Each return loses a little more high-frequency energy.
            x = np.empty(size)
            for pos in range(0, size, period):
                x[pos:pos+period] = strike[:size-pos]
                strike = .5 * strike + .25 * (np.roll(strike, 1) + np.roll(strike, -1))
            x *= np.exp(-np.arange(size) / (size * .23))
        if kind in ('mint', 'coin', 'beads', 'clasp', 'ring'):
            x = np.convolve(x, [.0625, .25, .375, .25, .0625], mode='same')
        fade = min(len(x)//4, 64)
        x[:fade] *= np.linspace(0, 1, fade)
        tail = min(len(x)//2, rate//12)
        x[-tail:] *= np.linspace(1, 0, tail)**2
        if speed < 0:
            x = x[::-1]
        mix[offset:offset+len(x)] += x * gain / max(abs(x).max(), 1e-8)
    return mix


SCORES = {
    'ui_click': [('stone',0,1,1.35,75), ('peg',9,.68,1.22,72), ('clasp',39,.24,1.28,65)],
    'altar_pedestal_place': [('stone',0,.8,.78,230), ('vial',27,1,1.08,360), ('chime',110,.32,1.24,850)],
    'ui_skill_unlock': [('clasp',0,.85,.92,160), ('glass',85,.72,1.12,410), ('ring',170,.42,1.27,800), ('chime',295,.55,1,1650)],
    'guide_milestone': [('page',0,1,1.05,570), ('silk',120,.4,1,390), ('peg',385,.6,.85,150), ('chime',430,.68,1,1300)],
    'greed_coin': [('mint',0,1,1.05,425), ('coin',74,.52,1.21,510), ('beads',163,.2,1.2,255)],
    'greed_ledger': [('page',0,1,.98,470), ('page',185,.63,1.18,380), ('peg',430,.64,.73,180), ('toll',475,.5,1.1,1500)],
    'greed_allocate': [('silk',0,.65,.85,330)] + [('mint',t,1-i*.065,1.18-i*.04,570) for i,t in enumerate((45,96,138,214,306,451,640,930,1370))],
    'greed_midas': [('stone',0,1,.68,630), ('ring',64,.52,.78,1070), ('mint',167,.6,1,510), ('coin',340,.32,1.24,610)],
    'gilded_taxman_idle': [('beads',0,1,.86,370), ('peg',111,.55,1.14,115), ('beads',545,.8,1.11,260), ('mint',886,.38,.93,690)],
    'vault_warden_lock': [('clasp',0,.76,.76,220), ('mail',90,.45,.7,480), ('hit',318,1,.8,590), ('ring',328,.56,.59,1670)],
    'vault_warden_idle': [('mail',0,.9,.65,950), ('chain',340,.45,.68,950), ('mail',1300,.55,.78,860)],
    'mirror_sentinel_hurt': [('mail',0,1,.77,490), ('steel',29,.68,.89,645), ('glass',138,.41,1.17,675)],
}

SCORES.update({
    'sloth_bow_draw': [('bow',0,1,.84,1410), ('silk',75,.37,.74,620), ('clasp',477,.27,1.07,175), ('chime',675,.25,-1.18,865)],
    'sloth_bow_loose': [('string',0,.7,.67,211), ('cut',0,1,1.18,385), ('silk',21,.55,1.35,320), ('air',52,.35,1.25,710)],
    'sloth_bow_volley': [('string',50*i,.73-i*.075,.69+.027*i,126) for i in range(6)] + [('cut',0,1,1.16,345), ('air',77,.66,1.26,540), ('toll',315,.38,1.26,1650)],
    'sloth_bow_hit': [('arrow',0,1,.98,210), ('glass',23,.73,1.32,390), ('silk',82,.32,1.21,360), ('chime',127,.28,1.32,875)],
    'sloth_mark': [('peg',0,.45,1.24,105), ('chime',16,1,1.15,910), ('ring',82,.22,1.25,540)],
    'sloth_refund': [('clasp',0,1,1.08,123), ('string',17,.44,.55,190), ('clasp',79,.48,1.3,163), ('ring',105,.2,1.23,413)],
    'sloth_full': [('clasp',t,.78,1+i*.06,143) for i,t in enumerate((0,120,205,260))] + [('chime',302,.8,1.14,1390)],
    'sloth_blink': [('peg',0,1,1,114), ('air',12,.67,-1.25,215), ('peg',230,.84,.82,122), ('ring',244,.22,1.12,730)],
    'slumber_keeper_wind': [('mail',0,.51,.87,1270)] + [('clasp',t,1,.89+i*.035,180) for i,t in enumerate((0,265,485,665,812,925,1005))],
    'slumber_bubble_pop': [('pop',0,1,1.08,281), ('bubble',43,.42,1.18,269), ('chime',87,.26,1.34,595)],
    'lust_mark': [('string',0,.6,1.34,395), ('silk',0,.46,1.3,145), ('beads',38,.29,1.32,223)],
    'lust_step': [('silk',0,1,.85,490), ('air',25,.65,1.13,510), ('string',65,.35,1.14,450), ('string',183,.26,1.31,463)],
    'garden_dancer_dash': [('silk',0,.91,1.21,240), ('cut',6,1,1.25,222), ('vial',39,.36,1.33,201)],
    'garden_siren_shot': [('pop',0,.85,1.15,165), ('air',9,.89,1.34,337), ('vial',18,.53,1.23,326), ('silk',53,.46,1.22,330)],
    'garden_snare': [('silk',0,.91,.74,540), ('lash',95,.77,.84,270), ('fang',237,.62,.83,315), ('beads',270,.31,.89,350)],
    'firmament_ray': [('cut',0,.87,1.38,190), ('ring',4,.55,1.37,485), ('air',18,.7,1.31,370)],
    'pride_blade': [('drawsteel',0,.82,1.12,345), ('cut',27,1,1.13,490), ('ring',104,.32,1.17,865)],
    'pride_step': [('mail',0,.63,1.16,257), ('air',17,1,1.14,710), ('silk',95,.47,.91,420)],
})

SCORES.update({
    'gluttony_bite': [('fang',0,1,.74,260), ('crunch',27,.85,.86,501), ('acid',84,.47,.79,540)],
    'gluttony_gulp': [('wet',0,.45,.89,308), ('gulp',55,1,.87,770), ('pop',286,.32,.69,330)],
    'gluttony_belch': [('belch',0,.7,.76,960), ('acid',112,1,.87,760), ('wet',215,.57,.86,1110)],
    'gluttony_trample_step': [('hit',0,1,.65,580), ('stone',24,.75,.82,530), ('crunch',71,.52,.76,348), ('stone',181,.23,1.12,348)],
    'sin_seed_crack': [('fang',0,.73,.59,390), ('crunch',86,1,.77,630), ('acid',127,.65,.65,885), ('glass',375,.31,.97,680)],
    'grub_spit': [('pop',0,.6,1.24,178), ('acid',8,1,1.23,360), ('air',25,.43,1.23,470)],
    'blister_leech_spit': [('gulp',0,.44,.78,288), ('acid',53,1,.72,700), ('fire',106,.52,1.19,905)],
    'blister_leech_rupture': [('hit',0,.76,.77,420), ('slime',18,1,.76,815), ('wet',95,.63,.78,1210), ('pop',412,.42,.86,375), ('acid',673,.37,.92,620)],
    'wrath_arc': [('cut',0,1,.76,608), ('fire',56,.85,1.08,1350), ('air',92,.51,.76,930)],
    'wrath_cleave': [('blade',0,1,.72,590), ('hit',89,.81,.72,760), ('fire',108,.58,.83,1360)],
    'wrath_counter': [('steel',0,1,.76,615), ('hit',8,.91,.7,720), ('ring',29,.63,.65,950), ('fire',94,.38,1.12,1100)],
    'blood_shadow': [('cut',0,.88,.97,350), ('drawsteel',83,.85,1.17,410), ('steel',155,1,.91,750), ('ring',195,.37,.85,680)],
    'mirror_cast': [('vial',0,.58,.84,275), ('glass',67,1,.97,730), ('chime',192,.39,1.13,1290)],
    'envy_mirror_shatter': [('glass',0,1,.84,851), ('glass',125,.7,1.08,752), ('glass',340,.47,1.22,640), ('beads',541,.27,1.27,453), ('chime',615,.26,1.18,1210)],
    'envy_steal': [('silk',0,.26,1.16,218), ('air',0,.71,-.87,455), ('glass',112,.52,-1.26,350), ('vial',458,.77,.95,412), ('chime',486,.42,.87,964)],
})
