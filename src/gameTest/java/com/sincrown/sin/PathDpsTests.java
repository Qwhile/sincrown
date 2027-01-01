package com.sincrown.sin;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.*;
import com.sincrown.skill.*;
import java.util.*;
import com.sincrown.sloth.SlothInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class PathDpsTests {
    private static final String EMPTY = "bastion/mobs/empty";
    @GameTest(template=EMPTY,batch="dps1",timeoutTicks=270)
    public static void earlyMob(GameTestHelper t) { run(t,300,false); }
    @GameTest(template=EMPTY,batch="dps2",timeoutTicks=270)
    public static void earlyBoss(GameTestHelper t) { run(t,300,true); }
    @GameTest(template=EMPTY,batch="dps3",timeoutTicks=270)
    public static void midMob(GameTestHelper t) { run(t,700,false); }
    @GameTest(template=EMPTY,batch="dps4",timeoutTicks=270)
    public static void midBoss(GameTestHelper t) { run(t,700,true); }
    @GameTest(template=EMPTY,batch="dps5",timeoutTicks=270)
    public static void lateMob(GameTestHelper t) { run(t,3300,false); }
    @GameTest(template=EMPTY,batch="dps6",timeoutTicks=270)
    public static void lateBoss(GameTestHelper t) { run(t,3300,true); }

    @GameTest(template=EMPTY,batch="dps7",timeoutTicks=270)
    public static void matureMob(GameTestHelper t) { run(t,1100,false); }
    @GameTest(template=EMPTY,batch="dps8",timeoutTicks=270)
    public static void matureBoss(GameTestHelper t) { run(t,1100,true); }

    @GameTest(template=EMPTY,batch="dps9",timeoutTicks=270)
    public static void ultimateMob(GameTestHelper t) { run(t,3300,false,true); }
    @GameTest(template=EMPTY,batch="dps10",timeoutTicks=270)
    public static void ultimateBoss(GameTestHelper t) { run(t,3300,true,true); }

    @GameTest(template=EMPTY,batch="dps11",timeoutTicks=270)
    public static void earlyWave(GameTestHelper t) { run(t,300,false,false,true); }
    @GameTest(template=EMPTY,batch="dps12",timeoutTicks=270)
    public static void lateWave(GameTestHelper t) { run(t,3300,false,false,true); }

    @GameTest(template=EMPTY,batch="dps13",timeoutTicks=270)
    public static void latePack(GameTestHelper t) { run(t,3300,false,false,false,0,true); }
    @GameTest(template=EMPTY,batch="pressure3300x12",timeoutTicks=270)
    public static void pressure3300x12(GameTestHelper t) { duel(t,3300,12); }

    @GameTest(template=EMPTY,batch="dps_chain")
    public static void committedCastsOnly(GameTestHelper t) {
        var p = new Fighter(t,SinType.GREED,false,false);
        try {
            p.setup(t,700);
            p.setYRot(0);
            p.setXRot(0);
            t.assertTrue(SinEngine.cast(p,3),"open with vortex");
            long end = p.getData(SinData.PLAYER).paths().get(p.sin).cooldowns().get("hoard_vortex");
            t.assertTrue(!SinEngine.cast(p,3),"cooldown bypass");
            t.assertTrue(p.getData(SinData.PLAYER).paths().get(p.sin).cooldowns().get("hoard_vortex")==end,"failed cast refunded");
            t.assertTrue(SinEngine.cast(p,2),"link Midas");
            t.assertTrue(p.getData(SinData.PLAYER).paths().get(p.sin).cooldowns().get("hoard_vortex")==end-12,"wrong link recovery");
        } finally { p.close(); }
        t.succeed();
    }

    @GameTest(template=EMPTY,batch="pressure300x3",timeoutTicks=270)
    public static void pressure300x3(GameTestHelper t) { duel(t,300,3); }
    @GameTest(template=EMPTY,batch="pressure300x5",timeoutTicks=270)
    public static void pressure300x5(GameTestHelper t) { duel(t,300,5); }
    @GameTest(template=EMPTY,batch="pressure300x8",timeoutTicks=270)
    public static void pressure300x8(GameTestHelper t) { duel(t,300,8); }
    @GameTest(template=EMPTY,batch="pressure1100x3",timeoutTicks=270)
    public static void pressure1100x3(GameTestHelper t) { duel(t,1100,3); }
    @GameTest(template=EMPTY,batch="pressure1100x5",timeoutTicks=270)
    public static void pressure1100x5(GameTestHelper t) { duel(t,1100,5); }
    @GameTest(template=EMPTY,batch="pressure1100x8",timeoutTicks=270)
    public static void pressure1100x8(GameTestHelper t) { duel(t,1100,8); }
    @GameTest(template=EMPTY,batch="pressure3300x3",timeoutTicks=270)
    public static void pressure3300x3(GameTestHelper t) { duel(t,3300,3); }
    @GameTest(template=EMPTY,batch="pressure3300x5",timeoutTicks=270)
    public static void pressure3300x5(GameTestHelper t) { duel(t,3300,5); }
    @GameTest(template=EMPTY,batch="pressure3300x8",timeoutTicks=270)
    public static void pressure3300x8(GameTestHelper t) { duel(t,3300,8); }

    private static void duel(GameTestHelper t,int karma,int damage) {
        run(t,karma,true,false,false,damage);
    }

    private static final class Fighter extends FakePlayer {
        final SinType sin;
        final Vec3 origin;
        final boolean boss, wave;
        int kills;
        float previous;
        int survived;
        float shield() {
            return getAbsorptionAmount() + switch (sin) {
                case GLUTTONY -> com.sincrown.gluttony.GluttonyState.shield(this);
                case SLOTH -> com.sincrown.sloth.SlothState.shield(this);
                case GREED -> com.sincrown.greed.GreedState.goldShield(this);
                case LUST -> com.sincrown.lust.LustState.of(this).shield();
                case WRATH -> com.sincrown.wrath.WrathState.bloodShield(this);
                case PRIDE -> com.sincrown.pride.Pride.shield(this);
                case ENVY -> 0;
            };
        }
        // FakePlayer never times out spawn protection. Use the same damage hooks as LustTests.
        @Override public boolean isInvulnerableTo(net.minecraft.world.damagesource.DamageSource source) { return false; }
        void receive(float amount) {
            var source=damageSources().mobAttack(target);
            var damage=new net.neoforged.neoforge.common.damagesource.DamageContainer(source,amount);
            damageContainers.push(damage);
            try {
                if (!net.neoforged.neoforge.common.CommonHooks.onEntityIncomingDamage(this,damage))
                    actuallyHurt(source,damage.getNewDamage());
            } finally { damageContainers.pop(); }
        }
        final int[] casts = new int[3];
        final Map<BlockPos,BlockState> floor = new HashMap<>();
        Mob target;
        final List<Mob> pack = new ArrayList<>();
        Vec3 flank(int i) { return origin.add(i-1,0,i==1?4:3); }
        double total;
        Fighter(GameTestHelper t, SinType path, boolean boss, boolean wave) {
            super(t.getLevel(),new GameProfile(UUID.randomUUID(),"Dps"+path));
            sin = path;
            this.boss = boss;
            this.wave = wave;
            origin = t.absolutePos(BlockPos.ZERO).getBottomCenter().add(0,16+32*sin.ordinal(),-3);
            setPos(origin);
            setNoGravity(true);
            getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(9);
        }
        void setup(GameTestHelper t, int karma) {
            t.assertTrue(SinEngine.select(this,sin),"select "+sin);
            SinEngine.karma(this,sin,karma,false);
            var nodes = SkillTrees.get(sin).values().stream().filter(n -> n.slot()!=4)
                    .sorted(Comparator.comparingInt(SkillNode::karma).thenComparingInt(SkillNode::slot)
                            .thenComparing(SkillNode::id)).toList();
            if (sin==SinType.ENVY) {
                for (String id : List.of("envy_awakening","peering_eye","hatred","chain_shatter"))
                    t.assertTrue(SinEngine.unlock(this,sin,id),id);
            }
            for (var node : nodes) SinEngine.unlock(this,sin,node.id());
            t.assertTrue(getData(SinData.PLAYER).binding(1)!=null,"missing opener "+sin);
            for (int z=0;z<=12;z++) {
                var pos=blockPosition().below().south(z);
                floor.put(pos,serverLevel().getBlockState(pos));
                serverLevel().setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            }
            serverLevel().addNewPlayer(this);
            spawn();
        }
        void ultimate(GameTestHelper t) {
            SinEngine.update(this, d -> {
                var cleared = switch (sin) {
                    case GLUTTONY -> d.defeatGluttony();
                    case SLOTH -> d.defeatSloth();
                    case GREED -> d.defeatGreed();
                    case LUST -> d.defeatLust();
                    case ENVY -> d.defeatEnvy();
                    case WRATH -> d.defeatWrath();
                    case PRIDE -> d;
                };
                return cleared.update(sin, d.paths().get(sin).grantCapstone(SinData.capstoneId(sin),4));
            });
            boolean success = sin==SinType.SLOTH ? SlothInput.press(this,4,0) && SlothInput.release(this,4,0,false)
                    : SinEngine.cast(this,4);
            t.assertTrue(success,"ultimate "+sin);
        }
        void spawn() {
            target = spawnAt(origin.add(0,0,3));
            previous = target.getHealth();
        }
        Mob spawnAt(Vec3 pos) {
            Mob target = boss ? EntityType.WITHER.create(serverLevel()) : EntityType.HUSK.create(serverLevel());
            target.setNoAi(true);
            target.setNoGravity(true);
            target.setPersistenceRequired();
            if (!boss && !wave) target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
            target.setHealth(target.getMaxHealth());
            target.setPos(pos);
            if (!serverLevel().addFreshEntity(target)) throw new IllegalStateException("spawn");
            return target;
        }
        @Override public void teleportTo(double x,double y,double z) { setPos(x,y,z); }
        void step(int tick,int pressure) {
            if (survived>0) return;
            setPos(origin);
            setYRot(0);
            setXRot(0);
            setOnGround(true);
            target.setPos(origin.add(0,0,3));
            target.setDeltaMovement(Vec3.ZERO);
            for (int i=0;i<pack.size();i++) {
                pack.get(i).setPos(flank(i));
                pack.get(i).setDeltaMovement(Vec3.ZERO);
            }
            tickCount++;
            NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(this));
            if (tick%12==0) {
                attackStrengthTicker=25;
                target.hurt(damageSources().playerAttack(this),9);
            }
            int slot = switch (tick%24) { case 1 -> 3; case 5 -> 2; case 10 -> 1; default -> 0; };
            // A fresh Husk has no Hatred until the opening attack. Detonate before it dies.
            if (wave && sin==SinType.ENVY && tick%24==14) slot=1;
            if (sin==SinType.SLOTH) {
                int key=1+((tick-1)/16)%3;
                if(tick%16==1) SlothInput.press(this,key,tick);
                if(tick%16==9 && SlothInput.release(this,key,tick-8,false)) casts[key-1]++;
            } else if (slot!=0 && SinEngine.cast(this,slot)) casts[slot-1]++;
            if (pressure>0 && tick%20==12 && target.isAlive()) {
                receive(tick%80==72 ? 2*pressure : pressure);
                if (!isAlive()) survived=tick;
            }
            // Envy can change max health. Never count a temporary attribute reduction on every tick.
            total += (wave ? previous : target.getMaxHealth()) - target.getHealth();
            if (!target.isAlive()) { kills++; target.discard(); spawn(); }
            else if (wave) previous = target.getHealth();
            else target.setHealth(target.getMaxHealth());
            for (int i=0;i<pack.size();i++) {
                Mob mob=pack.get(i);
                total += mob.getMaxHealth()-mob.getHealth();
                if (mob.isAlive()) mob.setHealth(mob.getMaxHealth());
                else { kills++; mob.discard(); pack.set(i,spawnAt(flank(i))); }
            }
        }
        void close() {
            if (target!=null) target.discard();
            pack.forEach(Entity::discard);
            if (wave || kills>0) {
                var lane = new net.minecraft.world.phys.AABB(origin,origin.add(0,0,8)).inflate(6);
                for (var e : serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,lane))
                    if (e.tickCount<=240) e.discard();
            }
            floor.forEach(serverLevel()::setBlockAndUpdate);
            if (serverLevel().getPlayerByUUID(getUUID())==this) serverLevel().removePlayerImmediately(this,RemovalReason.DISCARDED);
            else discard();
        }
    }
    private static void run(GameTestHelper t,int karma,boolean boss) {
        run(t,karma,boss,false);
    }
    private static void run(GameTestHelper t,int karma,boolean boss,boolean ultimate) {
        run(t,karma,boss,ultimate,false);
    }
    private static void run(GameTestHelper t,int karma,boolean boss,boolean ultimate,boolean wave) {
        run(t,karma,boss,ultimate,wave,0);
    }
    private static void run(GameTestHelper t,int karma,boolean boss,boolean ultimate,boolean wave,int pressure) {
        run(t,karma,boss,ultimate,wave,pressure,false);
    }
    private static void run(GameTestHelper t,int karma,boolean boss,boolean ultimate,boolean wave,int pressure,boolean pack) {
        var server=t.getLevel().getServer();
        var saved=SinWorldData.get(server);
        var world=new SinWorldData();
        var fighters=new ArrayList<Fighter>();
        Runnable cleanup=() -> {
            fighters.forEach(Fighter::close);
            server.overworld().getDataStorage().set("sincrown_world",saved);
        };
        server.overworld().getDataStorage().set("sincrown_world",world);
        try {
            int realms=karma==300?0:karma==700?4:6;
            for(int i=0;i<realms;i++) world.complete(SinType.values()[i]);
            for(var sin:SinType.values()) {
                var p=new Fighter(t,sin,boss,wave);
                fighters.add(p);
                p.setup(t,karma);
                if (pack) for(int i=0;i<3;i++) p.pack.add(p.spawnAt(p.flank(i)));
                if (pressure>0) p.getAttribute(Attributes.ARMOR).setBaseValue(15);
                if (ultimate) p.ultimate(t);
            }
        } catch(RuntimeException | Error ex) { cleanup.run(); throw ex; }
        for(int i=1;i<=240;i++) {
            int tick=i;
            t.runAfterDelay(i,() -> {
                try {
                    for(var p:fighters) p.step(tick,pressure);
                    if (tick==240 && pressure>0) {
                        for (var p:fighters) {
                            int lived = p.survived==0 ? 240 : p.survived;
                            com.mojang.logging.LogUtils.getLogger().info("PATH_TANK {} {} {} {} {} {} {}",karma,pressure,p.sin,
                                    lived,Math.round(p.getHealth()*10)/10.,Math.round(p.shield()*10)/10.,Math.round(p.total/12*10)/10.);
                            t.assertTrue(lived>=12 && p.total>0,"no duel "+p.sin);
                            if (pressure<=5 || karma>=1100 && pressure<=8)
                                t.assertTrue(lived==240,"survival regression "+p.sin+" at tick "+lived);
                        }
                        cleanup.run();
                        t.succeed();
                    } else if(tick==240) {
                        for(var p:fighters) com.mojang.logging.LogUtils.getLogger().info("PATH_DPS {} {} {} {} {} kills={}",
                                ultimate?"ultimate":karma,boss?"boss":wave?"wave":pack?"pack":"mob",p.sin,Math.round(p.total/12*100)/100.,Arrays.toString(p.casts),p.kills);
                        var stats = fighters.stream().mapToDouble(p -> p.total/12).summaryStatistics();
                        for (var p : fighters) {
                            t.assertTrue(p.isAlive() && (p.casts[0]>0 || wave && p.sin==SinType.ENVY && p.casts[1]>0),"invalid rotation "+p.sin);
                            if (wave) t.assertTrue(p.kills >= 5,"failed to clear wave "+p.sin);
                            else if (!ultimate && karma<3300) t.assertTrue(p.total/12 >= stats.getAverage()*.72 && p.total/12 <= stats.getAverage()*1.30,
                                    "outlying DPS "+p.sin+" "+p.total/12+" vs "+stats.getAverage());
                        }
                        cleanup.run();
                        t.succeed();
                    }
                } catch(RuntimeException | Error ex) { cleanup.run(); throw ex; }
            });
        }
    }
}
