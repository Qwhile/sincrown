package com.sincrown.firmament;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.SinData;
import com.sincrown.sin.*;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import static com.sincrown.firmament.FirmamentMob.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class FirmamentMobTests {
    @GameTest(template="bastion/mobs/empty",batch="firmament_guard")
    public static void warningAndMiss(GameTestHelper t) {
        var level=t.getLevel();
        var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"Watcher"));
        var g=GUARD.get().create(level);
        try {
            g.setPos(t.absolutePos(BlockPos.ZERO).above(16).getBottomCenter());
            p.setPos(g.position().add(0,0,6.1));
            level.addNewPlayer(p);
            g.fight(level,null);
            t.assertTrue(g.getTarget()==null,"aggro beyond six");
            p.setPos(g.position().add(0,0,3));
            g.fight(level,null);
            t.assertTrue(g.getTarget()==p && g.remaining==24,"windup");
            p.setPos(g.position().add(0,0,8));
            for(int i=0;i<24;i++) g.fight(level,p);
            t.assertTrue(g.action()==Action.STUN && g.remaining==40,"miss");
            float hp=g.getHealth();
            g.hurt(g.damageSources().magic(),4);
            t.assertTrue(Math.abs(g.getHealth()-hp+6)<.01,"stun multiplier");
            for(int i=0;i<40;i++) g.fight(level,p);
            t.assertTrue(g.action()==Action.IDLE,"recovery");
            g.invulnerableTime=0;
            g.action(Action.CHARGE,24,null);
            g.hurt(p.damageSources().playerAttack(p),3);
            t.assertTrue(g.action()==Action.CHARGE,"single ordinary hit");
            g.invulnerableTime=0;
            g.hurt(p.damageSources().playerAttack(p),3);
            t.assertTrue(g.action()==Action.STUN && g.remaining==40,"rapid interruption");
        } finally { g.discard(); level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED); }
        t.succeed();
    }
    @GameTest(template="bastion/mobs/empty",batch="firmament_cantor")
    public static void witness(GameTestHelper t) {
        var level=t.getLevel();
        var p=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"Witness"));
        var c=CANTOR.get().create(level);
        var g=GUARD.get().create(level);
        try {
            p.setPos(t.absolutePos(BlockPos.ZERO).above(16).getBottomCenter());
            level.addNewPlayer(p);
            SinEngine.select(p,SinType.PRIDE);
            SinEngine.unlock(p,SinType.PRIDE,"pride_awakening");
            c.setPos(p.position().add(0,0,3));
            g.setPos(p.position().add(2,0,3));
            level.addFreshEntity(c);
            level.addFreshEntity(g);
            c.fight(level,p);
            t.assertTrue(c.remaining==20 && g.getAbsorptionAmount()>0,"chant and ward");
            g.setHealth(2);
            c.setPos(c.position().add(1,0,0));
            c.fight(level,p);
            t.assertTrue(!c.isAlive() && !g.isAlive() && p.getData(SinData.PLAYER).paths().get(SinType.PRIDE).karma()==4,"witness once");
        } finally { c.discard(); g.discard(); level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED); }
        t.succeed();
    }
}
