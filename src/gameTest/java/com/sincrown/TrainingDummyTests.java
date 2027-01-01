package com.sincrown;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public class TrainingDummyTests {
    @GameTest(template="bastion/mobs/empty", batch="training_dummy", timeoutTicks=150)
    public static void overkillAndReset(GameTestHelper test) {
        var dummy = test.spawn(TrainingDummy.TYPE.get(), 2, 2, 2);
        dummy.setNoGravity(true);
        dummy.hurt(dummy.damageSources().generic(), 500);
        test.assertTrue(dummy.isAlive() && dummy.getHealth() == dummy.getMaxHealth(), "Overkill killed dummy");
        test.assertTrue(dummy.hasCustomName() && dummy.getCustomName().getString().contains("500.00"), "Damage capped");
        test.runAfterDelay(20, () -> {
            boolean hit = dummy.hurt(dummy.damageSources().generic(), 7);
            test.assertTrue(dummy.hasCustomName() && dummy.getCustomName().getString().contains("507.00"),
                    "Missing second hit: applied=" + hit + ", age=" + dummy.tickCount + ", invulnerable="
                            + dummy.invulnerableTime + ", stats=" + dummy.getName().getString());
        });
        test.runAfterDelay(123, () -> {
            test.assertTrue(dummy.isAlive() && !dummy.hasCustomName(), "Session did not reset");
            test.succeed();
        });
    }
}
