package com.sincrown.client;

import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.greed.GreedStat;
import com.sincrown.greed.GreedVault;
import com.sincrown.network.PlayerStatsHudPayload.Field;
import com.sincrown.sin.KarmaScaling;
import com.sincrown.sin.SinType;
import com.sincrown.sin.SkillPower;
import com.sincrown.skill.SkillNode;
import com.sincrown.sloth.SlothPower;
import com.sincrown.wrath.WrathCombat;
import com.sincrown.wrath.WrathState;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import static com.sincrown.client.LiveHud.num;
import static com.sincrown.client.LiveHud.value;
import static com.sincrown.network.PlayerStatsHudPayload.Field.*;

final class SkillDetails {
    private SkillDetails() {}

    private static String number(double value) { return String.format(Locale.ROOT, "%.2f", value); }

    private static Component detail(String key, Object... args) { return Component.translatable("detail.sincrown." + key, args); }
    private static float branch(float scale, float full, float reduced) {
        return scale <= .45f ? reduced * scale / .45f : reduced + (full - reduced) * (scale - .45f) / .55f;
    }

    static Component core(SinData data, SinType path, SkillNode node, Component live) {
        if (data.main().orElse(null) != path || node.slot() != 0 || !node.branch().equals("trunk")) return live;
        double primary = KarmaScaling.primary(data, path), defense = KarmaScaling.defense(data, path);
        var result = Component.translatable("live.sincrown.karma", number(primary), number(defense)).append("\n").append(live);
        if (path == SinType.ENVY) {
            result.append("\n").append(Component.translatable("live.sincrown.advantage",
                    number(Math.min(105, 60 * primary)), number(Math.min(45, 28 * defense)),
                    number(Math.min(105, 25 * primary)), number(Math.min(45, 12 * defense))));
        } else if (path == SinType.GREED) {
            var hud = SinCrownClient.greed;
            var level = Minecraft.getInstance().level;
            if (hud != null && !hud.plan().isEmpty() && level != null) {
                long now = level.getGameTime();
                for (var stat : GreedStat.values()) {
                    var amounts = stat.amounts(hud.boostedPoints(stat.ordinal(), now, data, stat));
                    result.append("\n").append(Component.translatable("vault.sincrown." + stat.key() + "_value", (Object[])amounts));
                }
            }
        }
        return result;
    }

    static Component live(SinType path, SkillNode node) {
        var player = SinCrownClient.player();
        if (player == null) return null;
        if (path == SinType.PRIDE && SinCrownClient.world() != null) {
            int count = SinCrownClient.world().cleared().size();
            return Component.translatable("pride.sincrown.realms", count, node.requiredRealms())
                    .withStyle(count >= node.requiredRealms() ? ChatFormatting.GREEN : ChatFormatting.RED);
        }
        if (path == SinType.LUST) return LustHud.live(node.id());
        var data = player.data();
        boolean cross = data.main().orElse(null) != path && SinData.branch(node.id());
        float a = cross ? SinCrownConfig.CROSS_ACTIVE.get().floatValue() : 1;
        float b = cross ? SinCrownConfig.CROSS_PASSIVE.get().floatValue() : 1;
        float kPrimary = (float) KarmaScaling.primary(data, path);
        float kDefense = (float) KarmaScaling.defense(data, path);
        float atk = value(RAW_ATTACK), hp = value(HEALTH), max = Math.max(1,value(MAX_HP));
        float price = path == SinType.WRATH && node.slot() > 0 ? value(Field.COSTS[node.slot()-1]) : 0;
        float cost = WrathCombat.bloodCost(hp, price);
        boolean mask = value(MASK)>0, lens = value(LENS)>0, brace = value(BRACE)>0;
        boolean peak = value(INCARNATE)>0, rush = value(RUSH)>0;
        float power = SinCrownConfig.WRATH_POWER.get().floatValue();
        float raw = WrathState.missingFraction(hp-cost, max);
        float m = WrathState.mainPower(raw);
        float factor = (1 + value(DAMAGE)/100) * Math.max(1, value(AFFINITY));
        if (path == SinType.SLOTH) {
            var s = SlothHud.snapshot();
            if (s == null) return null;
            String id = node.id();
            float defense = kDefense * SlothPower.scale();
            float tap = SlothPower.damage(id, false, atk, s.bonus(), a) * factor;
            float held = SlothPower.damage(id, true, atk, s.bonus(), a) * factor;
            float blast = SlothPower.finale(atk, kPrimary, s.budget(), s.echo()) * factor;
            return detail("now").copy().append(detail("live." + id, num(s.charge()), num(s.effectiveCharge()),
                    num(s.shield()), num(tap), num(held), num(SlothPower.veilShield(defense, a, s.bonus())),
                    num(blast), num(20 * defense), num(100 * SlothPower.vulnerability(kPrimary)), num(100 * s.bonus())));
        }
        float wAtkScale = cross ? 1f : kPrimary;
        float wDefScale = cross ? 1f : kDefense;
        if (cost > 0 && !cross && !peak) {
            float after = (brace ? .95f : .75f) * power * m * wAtkScale;
            factor *= (1 + after) / (1 + value(FURNACE)/100);
        }
        int marks = SinCrownClient.combat == null ? 0 : SinCrownClient.combat.stacks();
        float damage = a * factor;
        float scale = cross ? 1.25f : Math.max(1, value(MAW_SCALE));
        float[] values = switch (node.id()) {
            case "gluttony_awakening" -> new float[]{value(MASS), value(VARIETY)};
            case "feast_cycle" -> new float[]{value(FEAST)};
            case "devour_bite" -> new float[]{SkillPower.bite(atk, scale, Math.max(0,max-20))*damage, 4.8f*SkillPower.reachMult(scale)};
            case "titan_stomp" -> new float[]{SkillPower.stomp(atk,scale)*damage, 4.5f*SkillPower.reachMult(scale)};
            case "acid_belch" -> new float[]{SkillPower.belch(atk,scale)*damage, 6*SkillPower.reachMult(scale)};
            case "crushing_bulk" -> new float[]{22*b,20*b};
            case "apex_gorge" -> new float[]{30*b,15*b};
            case "iron_stomach" -> new float[]{5*b,12*b};
            case "unstoppable_mass" -> new float[]{Math.min(35,20*(cross ? .25f : value(MASS)/100)*kDefense)*b};
            case "shared_banquet" -> new float[]{6*b,5*b};
            case "digestive_surge" -> new float[]{20*b,2*b};
            case "eclipse_maw" -> new float[]{scale, value(MAW_SHIELD)};
            case "envy_awakening" -> new float[]{value(CAP), mask ? 50 : 30};
            case "peering_eye" -> new float[]{mask ? 24 : 12, mask ? 6 : 3};
            case "pilfer_boon" -> new float[]{SkillPower.pilfer(atk, mask)*damage, cross ? 0 : value(CAP)};
            case "strip_armor" -> new float[]{2*b, 12*b, (mask ? 3 : 2)*b};
            case "misfortune" -> new float[]{cross ? 8 : 4};
            case "hatred" -> new float[]{marks, cross ? 3 : 5};
            case "chain_shatter" -> new float[]{Math.max(1, marks), SkillPower.shatter(atk,Math.max(1,marks),false)*damage,
                    SkillPower.shatter(atk, cross ? 3 : 5,false)*damage};
            case "catharsis" -> new float[]{5*b, Math.round(40*b)/20f};
            case "envy_phantom" -> new float[]{SkillPower.mirror(atk)*damage, 8*a};
            case "rivalry" -> new float[]{cross ? 2*b : 20};
            case "last_reflection" -> new float[]{SkillPower.reflect(atk)*b*factor, 6*b, cross ? 90 : 45};
            case "omniscient_mimicry" -> new float[]{SkillPower.mimic(atk)*damage, value(ULT_CAP), SkillPower.echo(atk*factor)};
            case "greed_awakening" -> new float[]{value(BUDGET),value(FREE),(value(AFFINITY)-1)*100};
            case "treasure_sense" -> new float[]{lens ? 28 : 16, lens ? 7 : 4};
            case "plunder_hand" -> new float[]{SkillPower.plunder(atk)*damage,8*a,4*a};
            case "bountiful_reap" -> new float[]{cross ? 1 : 2, cross ? 27*b : Math.min(100,27+value(BUDGET)+(rush ? 45 : 0))};
            case "walking_vault" -> new float[]{15*b, cross ? 40 : 25};
            case "midas_touch" -> new float[]{SkillPower.midas(atk)*damage,5*a,Math.round(4*a)};
            case "greedy_excavation" -> new float[]{rush ? 80 : 32*b, rush ? 20 : 4.5f*b};
            case "secret_stash" -> new float[]{rush ? 32 : 9*b, 100*b};
            case "hoard_vortex" -> new float[]{SkillPower.vortex(atk)*damage, 4*a, rush ? 35 : 12*a};
            case "scrap_alchemy" -> new float[]{Math.round(64*b)};
            case "merchant_tycoon" -> new float[]{cross ? 15 : rush ? 70 : 30,15*b};
            case "golden_sovereignty" -> new float[]{SkillPower.goldenWave(value(BUDGET))*factor, rush ? 2 : 1.65f};
            case "wrath_awakening", "blood_furnace", "cataclysm_incarnate" -> {
                boolean high = peak || data.hasSkill(path, "blood_furnace") || !node.id().equals("wrath_awakening");
                float missing = node.slot()==4 || peak ? 1 : m;
                float attack = (brace ? 95 : high ? 75 : 50) * missing * wAtkScale;
                float guard = Math.min(75, (brace ? 56 : high ? 46 : 32) * missing * wDefScale);
                float drain = WrathState.drainRate(raw, high, data.hasSkill(path, "hemorrhage_edge"), peak);
                yield new float[]{attack * power, Math.min(90, guard * power), node.slot()==4 ? cost : 100*drain};
            }
            case "blood_cleave" -> new float[]{cost, SkillPower.cleave(atk,cost)*damage, SkillPower.ember(atk,peak)*damage};
            case "hemorrhage_edge" -> new float[]{35*b, cross ? (hp < max*.5f ? 16*b : 0)
                    : 100*WrathState.drainRate(raw, true, true, peak)};
            case "execution_verdict" -> new float[]{branch(b,40,18),branch(b,30,13), (max-hp)*branch(b,.15f,.06f)};
            case "fissure_leap" -> new float[]{cost,SkillPower.leap(atk)*damage,12*a};
            case "scorch_trail" -> new float[]{SkillPower.scorch(atk)*b*factor,15*b};
            case "relentless_fury" -> new float[]{branch(b,8,3.5f), (cross ? 2 : SkillPower.furyPerStack(atk,peak))*b*factor};
            case "crimson_roar" -> {
                float ward = max*.5f*a*WrathCombat.wardFactor(cost, price);
                float room = Math.max(hp-cost < max*.5f ? 24 : 16, ward) - value(BLOOD);
                yield new float[]{cost, Math.clamp(room, 0f, ward), SkillPower.roar(atk)*damage};
            }
            case "undying_ember" -> new float[]{branch(b,8,3.5f),cross ? 90 : 45};
            case "blood_oath" -> new float[]{branch(b,25,12),branch(b,3,1.5f)};
            default -> new float[]{atk};
        };
        Object[] args = new Object[values.length];
        for (int i=0;i<args.length;i++) args[i] = num(values[i]);
        var result = detail("now").copy().append(detail("live."+node.id(),args));
        return result;
    }

    static void wrap(List<Component> lines, Component line, ChatFormatting color, int width) {
        Minecraft.getInstance().font.getSplitter().splitLines(line, width, line.getStyle())
                .forEach(part -> lines.add(Component.literal(part.getString()).withStyle(color)));
    }

    static void expand(List<Component> lines, String id, boolean shift, int width) {
        if (!shift) { wrap(lines, detail("shift"), ChatFormatting.GRAY, width); return; }
        wrap(lines, detail("full."+id), ChatFormatting.YELLOW, width);
        String terms = switch (id) {
            case "envy_awakening" -> "pressure essence heat";
            case "peering_eye" -> "boon";
            case "pilfer_boon" -> "boon essence";
            case "rivalry" -> "rival";
            case "mask_of_hollow_envy" -> "essence heat";
            case "strip_armor" -> "fracture essence";
            case "misfortune" -> "essence";
            case "hatred", "chain_shatter", "shardblade_of_envy" -> "hatred";
            case "catharsis" -> "hatred heat";
            case "envy_phantom", "last_reflection" -> "mirror";
            case "omniscient_mimicry" -> "essence mirror pressure";
            case "mark_of_envy" -> "mark essence";
            case "greed_awakening", "gilded_monocle" -> "wealth budget effective rush";
            case "treasure_sense" -> "sense wealth";
            case "plunder_hand" -> "fracture gold";
            case "midas_touch" -> "fracture shell pierce";
            case "greedy_excavation", "merchant_tycoon" -> "rush";
            case "execution_verdict" -> "verdict";
            case "scorch_trail" -> "trail";
            case "hoard_vortex", "scrap_alchemy" -> "gold";
            case "bountiful_reap" -> "budget";
            case "walking_vault" -> "gold";
            case "secret_stash" -> "karma rush";
            case "golden_sovereignty" -> "budget rush pierce resonance";
            case "gilded_reaper" -> "rush";
            case "mark_of_greed" -> "mark gold";
            case "wrath_awakening" -> "rage ember karma";
            case "blood_furnace", "cataclysm_incarnate", "cinder_vambrace" -> "burn rage ember";
            case "blood_cleave", "cinder_greataxe" -> "burn ember molten pierce";
            case "fissure_leap" -> "burn ember ward";
            case "crimson_roar" -> "burn ward";
            case "hemorrhage_edge" -> "molten ember pierce";
            case "undying_ember", "blood_oath" -> "ward";
            case "relentless_fury" -> "burn pierce";
            case "mark_of_wrath" -> "mark rage";
            default -> "";
        };
        if (!terms.isEmpty()) for (var term : terms.split(" ")) wrap(lines, detail("term."+term), ChatFormatting.GRAY, width);
    }

    static void item(ItemTooltipEvent event) {
        var item = event.getItemStack();
        var lines = event.getToolTip();
        boolean shift = Screen.hasShiftDown();
        int width = Math.min(234, Minecraft.getInstance().getWindow().getGuiScaledWidth()-32);
        var key = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item.getItem());
        if (key.getNamespace().equals("sincrown")) {
            Field field = switch (key.getPath()) {
                case "mask_of_hollow_envy" -> MASK;
                case "gilded_monocle" -> LENS;
                case "cinder_vambrace" -> BRACE;
                case "mark_of_envy" -> ENVY_MARK;
                case "mark_of_greed" -> GREED_MARK;
                case "mark_of_wrath" -> WRATH_MARK;
                case "shardblade_of_envy", "gilded_reaper", "cinder_greataxe" -> RAW_ATTACK;
                default -> null;
            };
            if (field != null) {
                var p = event.getEntity();
                boolean active = field == RAW_ATTACK ? p != null && p.isHolding(item.getItem()) : value(field)>0;
                var status = detail(active ? "on" : "off").copy();
                status.append(switch (field) {
                    case MASK, ENVY_MARK -> detail("borrow",num(value(CAP)),num(value(STOLEN)));
                    case LENS, GREED_MARK -> detail("balance",num(value(BUDGET)),num(value(GOLD)));
                    case BRACE, WRATH_MARK -> detail("fury",num(value(FURNACE)),num(value(GUARD)));
                    default -> detail("attack",num(value(RAW_ATTACK)));
                });
                wrap(lines,status,active ? ChatFormatting.GREEN : ChatFormatting.GRAY,width);
                expand(lines,key.getPath(),shift,width);
            }
        }
        var snapshot = SinCrownClient.player();
        if (snapshot == null || !snapshot.data().hasSkill(SinType.GREED,"treasure_sense")) return;
        int price = GreedVault.price(item);
        var label = price == 0 ? detail("no_price") : detail("price", detail(price>=260 ? "top" : price>=36 ? "high" : price>=9 ? "mid" : "low"), price);
        wrap(lines,label,price>0 ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY,width);
        if (shift) wrap(lines,detail("rules",(long)price*item.getCount()),ChatFormatting.GRAY,width);
    }
}
