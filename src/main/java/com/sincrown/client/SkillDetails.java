package com.sincrown.client;

import com.sincrown.data.SinData;
import com.sincrown.greed.GreedStat;
import com.sincrown.greed.GreedVault;
import com.sincrown.sin.KarmaScaling;
import com.sincrown.sin.SinType;
import com.sincrown.skill.SkillNode;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

final class SkillDetails {
    private SkillDetails() {}

    private static String number(double value) { return String.format(Locale.ROOT, "%.2f", value); }

    static Component core(SinData data, SinType path, SkillNode node, Component live) {
        if (data.main().orElse(null) != path || node.slot() != 0 || !node.branch().equals("trunk")) return live;
        double primary = KarmaScaling.primary(data, path), defense = KarmaScaling.defense(data, path);
        var result = Component.translatable("live.sincrown.karma", number(primary), number(defense)).append("\n").append(live);
        if (path == SinType.ENVY) {
            result.append("\n").append(Component.translatable("live.sincrown.advantage", number(20 * primary),
                    number(Math.min(45, 20 * defense)), number(12 * primary), number(12 * defense)));
        } else if (path == SinType.GREED) {
            var hud = SinCrownClient.greed;
            if (hud != null && !hud.plan().isEmpty()) {
                long now = Minecraft.getInstance().level.getGameTime();
                for (var stat : GreedStat.values()) {
                    int active = GreedVault.active(hud.plan(), hud.budget(), stat.ordinal());
                    var amounts = stat.amounts(active * hud.multiplier(now, data, stat));
                    result.append("\n").append(Component.translatable("vault.sincrown." + stat.key() + "_value", (Object[])amounts));
                }
            }
        }
        return result;
    }
}
