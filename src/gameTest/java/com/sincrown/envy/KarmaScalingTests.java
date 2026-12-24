package com.sincrown.envy;

import com.mojang.authlib.GameProfile;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.data.SinData;
import com.sincrown.greed.GreedState;
import com.sincrown.greed.GreedVaultMenu;
import com.sincrown.registry.WrathItems;
import com.sincrown.sin.KarmaScaling;
import com.sincrown.sin.SinEngine;
import com.sincrown.wrath.WrathState;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class KarmaScalingTests {
    private static void near(GameTestHelper t, double actual, double expected) {
        t.assertTrue(Math.abs(actual - expected) < .00001, actual + " expected " + expected);
    }

    @GameTest(template="bastion/mobs/empty", batch="karma_scaling")
    public static void curve(GameTestHelper t) {
        int[] karma = {0, 550, 1100, 3300};
        double[] bonus = {0, .2, .4, .575};
        near(t, KarmaScaling.rawBonus(-1), 0);
        for (int i = 0; i < karma.length; i++) {
            near(t, KarmaScaling.primary(karma[i]), 1 + bonus[i]);
            near(t, KarmaScaling.defense(karma[i]), 1 + bonus[i] / 2);
        }
        t.assertTrue(KarmaScaling.primary(Integer.MAX_VALUE) < 1.75 && KarmaScaling.defense(Integer.MAX_VALUE) < 1.375, "asymptotes");
        near(t, KarmaScaling.primary(Integer.MAX_VALUE), 1.75);
        var scale = SinCrownConfig.KARMA_PASSIVE;
        double saved = scale.get();
        try {
            scale.set(0.0);
            near(t, KarmaScaling.primary(3300), 1);
            near(t, KarmaScaling.defense(3300), 1);
        } finally { scale.set(saved); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="karma_scaling")
    public static void pathBonuses(GameTestHelper t) {
        var level = t.getLevel();
        var p = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "KarmaTest"));
        level.addNewPlayer(p);
        var scale = SinCrownConfig.KARMA_PASSIVE;
        double saved = scale.get(), wrath = SinCrownConfig.WRATH_POWER.get();
        try {
            SinEngine.select(p, ENVY);
            SinEngine.unlock(p, ENVY, "envy_awakening");
            var mob = EntityType.RAVAGER.create(level);
            mob.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(10);
            double cap = EnvyCombat.cap(p, false);
            SinEngine.karma(p, ENVY, 1100, false);
            near(t, EnvyCombat.cap(p, false), cap * 1.4);
            near(t, EnvyCombat.pressure(p, mob), .84);
            near(t, EnvyCombat.guard(p, mob), .336);
            scale.set(5.0);
            near(t, EnvyCombat.pressure(p, mob), 1.05);
            near(t, EnvyCombat.guard(p, mob), .45);
            scale.set(saved);
            EnvyEssence.take(p, mob, EnvyEssence.Trigger.PASSIVE);
            near(t, EnvyState.of(p).essence.attack, 5.6);
            near(t, mob.getAttributeValue(Attributes.ATTACK_DAMAGE), 4.4);
            EnvyEssence.release(p);
            SinEngine.select(p, GREED);
            SinEngine.unlock(p, GREED, "greed_awakening");
            GreedState.vault(p).setItem(0, new ItemStack(Items.NETHERITE_BLOCK, 32));
            var menu = new GreedVaultMenu(31, p.getInventory());
            p.containerMenu = menu;
            t.assertTrue(menu.clickMenuButton(p, 1) && menu.clickMenuButton(p, 7), "allocate");
            p.containerMenu = p.inventoryMenu;
            SinEngine.karma(p, GREED, 1100, false);
            near(t, GreedState.effective(p)[0], 7);
            near(t, GreedState.effective(p)[3], 6);
            near(t, p.getAttributeValue(Attributes.ATTACK_DAMAGE), 10.8);
            near(t, GreedState.panel(p).budget(), 30);
            near(t, KarmaScaling.primary(p.getData(SinData.PLAYER), ENVY), 1);
            var slots = CuriosApi.getCuriosInventory(p).orElseThrow();
            slots.setEquippedCurio("sin_mark", 0, new ItemStack(WrathItems.MARK.get()));
            p.setHealth(2);
            SinEngine.karma(p, WRATH, 3300, false);
            near(t, WrathState.power(p).attack(), .28);
            near(t, WrathState.power(p).guard(), .20);
            SinEngine.select(p, WRATH);
            SinEngine.unlock(p, WRATH, "wrath_awakening");
            near(t, WrathState.power(p).attack(), .50 * 1.575);
            near(t, WrathState.power(p).guard(), .32 * 1.2875);
            slots.setEquippedCurio("sin_relic", 0, new ItemStack(WrathItems.VAMBRACE.get()));
            scale.set(5.0);
            near(t, WrathState.power(p).guard(), .75);
            SinCrownConfig.WRATH_POWER.set(2.0);
            near(t, WrathState.power(p).guard(), .9);
        } finally {
            scale.set(saved);
            SinCrownConfig.WRATH_POWER.set(wrath);
            level.removePlayerImmediately(p, Entity.RemovalReason.DISCARDED);
        }
        t.succeed();
    }
}
