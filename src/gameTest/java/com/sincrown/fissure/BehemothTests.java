package com.sincrown.fissure;

import net.minecraft.world.entity.ai.attributes.Attributes;

import static com.sincrown.fissure.BloodFurnaceBehemoth.Action.*;
import static com.sincrown.sin.SinType.*;
import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.data.*;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.*;
import com.sincrown.registry.WrathItems;
import com.sincrown.sin.*;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class BehemothTests {
    private static final class Raider extends FakePlayer {
        float received;
        boolean creative;
        @Override public boolean isCreative() { return creative; }
        Raider(ServerLevel l,int i) { super(l,new GameProfile(UUID.randomUUID(),"ForgeRaid"+i)); }
        @Override public boolean hurt(DamageSource source,float damage) {
            if (source.getEntity() instanceof BloodFurnaceBehemoth) received+=damage;
            return true;
        }
    }

    // Drive just the encounter in an empty pocket, leaving the server clock and other batches alone.
    private static final class Arena implements AutoCloseable {
        final GameTestHelper t;
        final ServerLevel level;
        final SinWorldData world;
        final BlockPos altar;
        final List<Raider> party = new ArrayList<>();
        final BloodFurnaceBehemoth boss;
        final Raider p;
        final int tier;
        Arena(GameTestHelper t,int count,int difficulty) {
            this.t=t;
            level=t.getLevel();
            world=SinWorldData.get(level.getServer());
            tier=world.tier();
            world.setTier(difficulty);
            altar=t.absolutePos(new BlockPos(1,24,1));
            for (int i=0;i<count;i++) {
                var player=new Raider(level,i);
                player.setNoGravity(true);
                player.setPos(altar.above().east(8+i).getBottomCenter());
                level.addNewPlayer(player);
                party.add(player);
            }
            p=party.getFirst();
            boss=FissureMob.BEHEMOTH.get().create(level);
            boss.setPos(altar.above().getBottomCenter());
            boss.setNoGravity(true);
            boss.initialize(altar);
            t.assertTrue(level.addFreshEntity(boss),"spawn failed");
            tick(40);
        }
        void learn(Raider player,SinType type,String skills) {
            SinEngine.select(player,type);
            SinEngine.karma(player,type,1100,false);
            for (var skill:skills.split(" ")) t.assertTrue(SinEngine.unlock(player,type,skill),skill);
        }
        void tick(int n) { for (int i=0;i<n;i++) level.tickNonPassenger(boss); }
        void until(BloodFurnaceBehemoth.Action action,int limit) {
            while (boss.action()!=action && limit-->0) tick(1);
            t.assertTrue(boss.action()==action,"expected "+action+" but got "+boss.action());
        }
        void aim(Raider who,double distance) {
            who.setPos(boss.position().add(0,0,-distance));
            who.setYRot(0); who.setXRot(0);
        }
        float shadow(Raider who,float damage) {
            float hp=boss.getHealth();
            boss.invulnerableTime=0;
            EnvyCombat.shadow(who,boss,damage);
            return hp-boss.getHealth();
        }
        List<BloodLink> links() {
            return level.getEntitiesOfClass(BloodLink.class, new AABB(altar).inflate(20), b -> b.master()==boss);
        }
        void drain() {
            shadow(p,5000);tick(1);
            t.assertTrue(boss.phase()==2 && boss.action()==UMBILICAL_DRAIN && near(boss.getHealth(),boss.getMaxHealth()*.65),"P1 floor");
        }
        void rage() {
            drain();shadow(p,5000);tick(1);
            t.assertTrue(boss.phase()==3 && boss.action()==STAGGERED && near(boss.getHealth(),boss.getMaxHealth()*.30),"P2 floor");
        }
        CompoundTag save() { var tag=new CompoundTag(); boss.addAdditionalSaveData(tag); return tag; }
        @Override public void close() {
            world.setTier(tier);
            boss.discard();
            level.getEntitiesOfClass(ItemEntity.class,new AABB(altar).inflate(16)).forEach(Entity::discard);
            for (var player:party) if (!player.isRemoved()) level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
        }
    }

    private static boolean near(double a,double b) { return Math.abs(a-b)<.001; }
    @GameTest(template="bastion/mobs/empty",batch="moloch_scale")
    public static void fourBySeven(GameTestHelper t) {
        int[] solo = {780,870,980,1100,1230,1380,1540};
        for (int n=1;n<=4;n++) for (int tier=1;tier<=SinWorldData.MAX_TIER;tier++) try (var a=new Arena(t,n,tier)) {
            double hp=solo[tier-1]*(1+.55*(n-1));
            t.assertTrue(near(a.boss.getMaxHealth(), Math.min(4096,hp)) && a.boss.getHealth()==a.boss.getMaxHealth(),
                    "party/tier "+n+"/"+tier+" hp "+a.boss.getMaxHealth());
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="moloch_altar")
    public static void commitOffering(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(1,24,1));
        var p=new Raider(level,0);
        p.setPos(pos.east(4).getBottomCenter());
        var main=new ItemStack(CinderFissure.SEAL.get(),2);
        var off=new ItemStack(CinderFissure.SEAL.get(),4);
        p.setItemInHand(InteractionHand.MAIN_HAND,main);
        p.setItemInHand(InteractionHand.OFF_HAND,off);
        var area=new AABB(pos).inflate(48);
        level.setBlockAndUpdate(pos,CinderFissure.ALTAR.get().defaultBlockState());
        try {
            // Flat GameTest worlds do not load custom stems. Verify the public gate first,
            // then exercise its actual placement and consumption transaction on the test deck.
            t.assertTrue(!CinderFissure.summon(p,pos,InteractionHand.OFF_HAND) && off.getCount()==4,"dimension");
            t.assertTrue(!CinderFissure.kindle(p,pos,InteractionHand.MAIN_HAND) && main.getCount()==2,"wrong hand");
            level.setBlockAndUpdate(pos.above(4),Blocks.STONE.defaultBlockState());
            t.assertTrue(!CinderFissure.kindle(p,pos,InteractionHand.OFF_HAND) && off.getCount()==4,"obstruction");
            level.removeBlock(pos.above(4),false);
            t.assertTrue(CinderFissure.kindle(p,pos,InteractionHand.OFF_HAND) && off.getCount()==1 && main.getCount()==2,"off hand commit");
            main.grow(1);
            t.assertTrue(!CinderFissure.kindle(p,pos,InteractionHand.MAIN_HAND) && main.getCount()==3,"second boss");
            level.getEntitiesOfClass(BloodFurnaceBehemoth.class,area).forEach(Entity::discard);
            p.creative=true;
            t.assertTrue(CinderFissure.kindle(p,pos,InteractionHand.MAIN_HAND) && main.getCount()==3,"creative took seals");
        } finally {
            level.getEntitiesOfClass(BloodFurnaceBehemoth.class,area).forEach(Entity::discard);
            level.removeBlock(pos.above(4),false);level.removeBlock(pos,false);p.discard();
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="moloch_flay")
    public static void selfFlay(GameTestHelper t) {
        try (var a=new Arena(t,1,1)) {
            var b=a.boss;
            a.until(SELF_FLAY,140);
            t.assertTrue(near(b.getHealth(),748.8) && a.links().size()==2 && near(a.shadow(a.p,10),1.5),"flay cost or guard");
            a.tick(119);
            t.assertTrue(b.action()==SELF_FLAY && a.links().size()==2,"early reabsorb");
            a.tick(1);
            t.assertTrue(b.action()==HUNT && b.getAbsorptionAmount()==72 && a.links().isEmpty(),"timeout");
            for (int i=1;i<=4;i++) {
                a.until(SELF_FLAY,380);
                if (i==1) {
                    var links=a.links();float hp=b.getHealth();
                    links.getFirst().hurt(a.p.damageSources().playerAttack(a.p),100);
                    t.assertTrue(b.action()==SELF_FLAY && b.getHealth()<hp && a.links().size()==1,"single sac");
                    links.getLast().hurt(a.p.damageSources().playerAttack(a.p),100);
                } else b.fracture(a.p);
                t.assertTrue(b.action()==STAGGERED && a.links().isEmpty() && near(a.shadow(a.p,2),2.8),"stun "+i);
                int slag=a.level.getEntitiesOfClass(ItemEntity.class,new AABB(a.altar).inflate(16),
                        e -> e.getItem().is(CinderFissure.SLAG.get())).stream().mapToInt(e -> e.getItem().getCount()).sum();
                t.assertTrue(slag==Math.min(i,3) && a.save().getInt("slagDrops")==slag,"incorrect slag count "+slag);
                a.tick(79);t.assertTrue(b.action()==STAGGERED,"short flay stagger");a.tick(1);
                t.assertTrue(b.action()==HUNT,"long flay stagger");
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="moloch_cover")
    public static void pillarCover(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            var wall=a.altar.east(6).south(6);
            var ally=a.party.getLast();
            a.drain();
            a.p.setPos(a.altar.east(9).south(9).getBottomCenter());
            ally.setPos(a.altar.east(9).north(9).getBottomCenter());
            t.assertTrue(!a.boss.sheltered(a.p) && near(a.shadow(ally,10),8),"false shelter or P2 mitigation");
            try {
                for (var pos:BlockPos.betweenClosed(wall.offset(-1,0,-1),wall.offset(1,5,1)))
                    a.level.setBlockAndUpdate(pos,CinderFissure.PILLAR.get().defaultBlockState());
                a.tick(119);
                t.assertTrue(a.boss.action()==UMBILICAL_DRAIN && a.boss.sheltered(a.p) && !a.boss.sheltered(ally)
                        && a.boss.getAbsorptionAmount()>0 && ally.received==0,"cover or drain before tick 120");
                a.tick(1);
                t.assertTrue(a.boss.action()==BLOOD_ERUPTION && a.p.received==0 && ally.received>0,"eruption at tick 120");
            } finally {
                for (var pos:BlockPos.betweenClosed(wall.offset(-1,0,-1),wall.offset(1,5,1))) a.level.removeBlock(pos,false);
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="moloch_interrupt")
    public static void pylonAndHeart(GameTestHelper t) {
        for (boolean pylons:List.of(true,false)) try (var a=new Arena(t,2,1)) {
            a.drain();var b=a.boss;
            for (var p:a.party) p.setHealth(10);
            a.tick(20);
            t.assertTrue(a.links().size()==3 && b.getAbsorptionAmount()>0,"missing pylons or shield");
            if (pylons) for (var link:a.links()) link.hurt(a.p.damageSources().playerAttack(a.p),100);
            else a.shadow(a.p,b.getMaxHealth()*.16f);
            t.assertTrue(b.action()==STAGGERED && a.links().isEmpty() && b.getAbsorptionAmount()==0
                    && near(a.shadow(a.p,4),6) && b.getHealth()<b.getMaxHealth()*.62,"backlash "+pylons);
            for (var p:a.party) t.assertTrue(p.getHealth()==14 && p.getAbsorptionAmount()>0,"group reward");
            a.tick(99);t.assertTrue(b.action()==STAGGERED,"early wake");a.tick(1);
            t.assertTrue(b.action()==HUNT,"late wake");
        }
        t.succeed();
    }
    @GameTest(template="bastion/mobs/empty",batch="moloch_bite")
    public static void tripleLungeAndBite(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            a.rage();var b=a.boss;
            a.until(FERAL_LUNGE,140);
            t.assertTrue(near(a.shadow(a.p,10),6.5),"rage guard");
            float hp=b.getHealth();
            for (int i=0;i<3;i++) {
                a.tick(15);
                t.assertTrue(near(b.getHealth(),hp-(i+1)*b.getMaxHealth()*.01),"lunge cost "+i);
            }
            t.assertTrue(b.action()==EXPOSED && near(a.shadow(a.p,4),6.4),"third lunge or vulnerability");
            a.tick(49);
            t.assertTrue(b.action()==EXPOSED,"early bite");
            var safe=a.party.getLast();a.aim(a.p,5.5);a.aim(safe,5.51);
            hp=b.getHealth();a.p.received=safe.received=0;
            a.tick(1);
            t.assertTrue(b.action()==BITE && a.p.received>0 && safe.received==0 && b.getHealth()>hp && b.getAbsorptionAmount()==32,
                    "bite radius, timing or leech");
            a.until(UMBILICAL_DRAIN,180);
            a.tick(89);t.assertTrue(b.action()==UMBILICAL_DRAIN && a.links().size()==3,"short P3 drain");
            a.tick(1);t.assertTrue(b.action()==BLOOD_ERUPTION,"late P3 drain");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="moloch_nbt")
    public static void resumeCast(GameTestHelper t) {
        try (var a=new Arena(t,1,1)) {
            a.drain();a.tick(52);
            var links=a.links();
            links.getFirst().hurt(a.p.damageSources().playerAttack(a.p),100);
            a.shadow(a.p,12);
            var tag=a.save();
            var copy=FissureMob.BEHEMOTH.get().create(a.level);
            copy.readAdditionalSaveData(tag);
            var restored=new CompoundTag();copy.addAdditionalSaveData(restored);
            for (var key:List.of("remaining","phase","links","heartDamage","contributors","arena","action","party","tier"))
                t.assertTrue(tag.get(key).equals(restored.get(key)),"lost "+key);
            var node=links.getLast();var saved=new CompoundTag();node.addAdditionalSaveData(saved);
            node.readAdditionalSaveData(saved);
            a.boss.readAdditionalSaveData(tag);
            t.assertTrue(node.master()==a.boss && a.links().size()==2 && a.boss.ticksLeft()==68,"orphaned links");
            a.tick(67);t.assertTrue(a.boss.action()==UMBILICAL_DRAIN,"early on reload");a.tick(1);
            t.assertTrue(a.boss.action()==BLOOD_ERUPTION,"reload extended timer");
        }
        try (var a=new Arena(t,1,1)) {
            a.rage();a.until(FERAL_LUNGE,150);a.tick(16);
            a.boss.readAdditionalSaveData(a.save());a.tick(29);
            t.assertTrue(a.boss.action()==EXPOSED,"lunge reset");
            a.tick(48);a.boss.readAdditionalSaveData(a.save());a.tick(2);
            t.assertTrue(a.boss.action()==BITE,"lost snap on restore");
            a.until(UMBILICAL_DRAIN,180);
            a.tick(89);
            a.boss.readAdditionalSaveData(a.save());
            for (var link:a.links()) link.hurt(a.p.damageSources().playerAttack(a.p),100);
            t.assertTrue(a.boss.action()==STAGGERED && a.boss.phase()==3 && near(a.shadow(a.p,2),3),
                    "last-tick rage interrupt or residual guard");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="moloch_paths")
    public static void mirrorAndGold(GameTestHelper t) {
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,ENVY,"envy_awakening peering_eye pilfer_boon");
            a.drain();a.aim(a.p,3);
            var b=a.boss;var power=b.innatePower();float hp=b.getHealth();
            double pressure = EnvyCombat.pressure(a.p,b);
            t.assertTrue(SinEngine.cast(a.p,3) && EnvyCombat.ownsEcho(a.p,"blood_cleave"),"pilfer boss skill");
            t.assertTrue(EnvyCombat.borrowedPower(a.p).equals(power) && !EnvyCombat.suppressed(b)
                    && b.innatePower().guard()==.2f && b.phase()==2 && b.getMaxHealth()==780,"suppression or phase mutation");
            // Pilfer deals its scaled shadow hit after taking the snapshot.
            t.assertTrue(near(hp-b.getHealth(),(10+.95*a.p.getAttributeValue(Attributes.ATTACK_DAMAGE))*(1+power.attack())*.8*(1+pressure)),"unexpected theft damage "+(hp-b.getHealth()));
        }
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,GREED,"greed_awakening treasure_sense midas_touch hoard_vortex");
            a.until(SELF_FLAY,130);a.aim(a.p,4);
            t.assertTrue(SinEngine.cast(a.p,3),"vortex");
            a.level.tickNonPassenger(a.p);
            t.assertTrue(BoilingBlood.intercept(a.p,12)==0 && a.boss.getHealth()<748.8f,"failed to intercept or retaliate");
            t.assertTrue(SinEngine.cast(a.p,2) && a.boss.action()==STAGGERED,"Midas failed to shatter ribs");
        }
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,GREED,"greed_awakening treasure_sense midas_touch");
            a.until(SELF_FLAY,130);
            var sac=a.links().getFirst();
            a.p.setPos(sac.position().add(0,-.8,-3));
            a.p.setYRot(0);a.p.setXRot(0);
            t.assertTrue(SinEngine.cast(a.p,2) && sac.isCurrentlyGlowing(),"Midas missed vesicle");
            float hp=sac.getHealth();
            EnvyCombat.shadow(a.p,sac,2);
            t.assertTrue(near(hp,25.25) && !sac.isAlive(),"Midas opening hit and brittle shell must break a solo vesicle");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="moloch_loot")
    public static void spoilsAndReentry(GameTestHelper t) {
        var server=t.getLevel().getServer();
        var original=SinWorldData.get(server);
        var storage=server.overworld().getDataStorage();
        storage.set("sincrown_world",new SinWorldData());
        try (var a=new Arena(t,4,1)) {
            var fallen=a.party.get(1);var gone=a.party.get(2);var watcher=a.party.getLast();
            SinEngine.select(a.p,WRATH);
            a.until(SELF_FLAY,140);
            a.links().getFirst().hurt(gone.damageSources().playerAttack(gone),4);
            a.level.removePlayerImmediately(gone,Entity.RemovalReason.DISCARDED);
            a.drain();
            a.links().getFirst().hurt(fallen.damageSources().playerAttack(fallen),4);
            fallen.setHealth(0);
            a.boss.readAdditionalSaveData(a.save());
            a.shadow(a.p,5000);a.tick(1);a.shadow(a.p,5000);
            t.assertTrue(!a.boss.isAlive() && a.world.cleared().contains(WRATH) && a.world.tier()==2
                    && !SinEngine.completeDimension(server,WRATH) && a.world.tier()==2,"first clear or duplicate");
            t.assertTrue(SinEngine.completeDimension(server,GREED) && a.world.prideStage()==1,"pride step");
            BloodFurnaceBehemoth.claim(fallen);
            t.assertTrue(fallen.getInventory().isEmpty() && watcher.getInventory().isEmpty(),"early loot or bystander");
            var access=a.level.registryAccess();
            var restored=SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimWrath(gone.getUUID())==1 && restored.claimWrath(gone.getUUID())==0,"offline NBT");
            fallen.setHealth(20);
            var returned=new ServerPlayer(server,a.level,gone.getGameProfile(),ClientInformation.createDefault());
            var wire=new Connection(PacketFlow.SERVERBOUND);
            var channel=new EmbeddedChannel(wire);
            returned.connection=new ServerGamePacketListenerImpl(server,wire,returned,
                    CommonListenerCookie.createInitial(returned.getGameProfile(),false)) {
                @Override public void send(Packet<?> packet) {}
            };
            try {
                for (var player:List.of(a.p,fallen,returned)) {
                    BloodFurnaceBehemoth.claim(player);BloodFurnaceBehemoth.claim(player);
                    var data=player.getData(SinData.PLAYER);var path=data.paths().get(WRATH);
                    t.assertTrue(player.getInventory().countItem(WrathItems.MARK.get())==1
                            && player.getInventory().countItem(WrathItems.CORE.get())==1 && data.wrathCleared()
                            && data.rank(WRATH)==4 && path.hasGift(PathProgress.INCARNATE)
                            && PathProgress.INCARNATE.equals(path.reset().activeSlots().get("4")),"loot/gift "+player.getName());
                }
                var award=server.getAdvancements().get(SinCrown.id("blood_furnace_behemoth"));
                t.assertTrue(returned.getAdvancements().getOrStartProgress(award).isDone(),"missing advancement");
            } finally { returned.discard();channel.finishAndReleaseAll(); }
        } finally { storage.set("sincrown_world",original); }
        t.succeed();
    }
}
