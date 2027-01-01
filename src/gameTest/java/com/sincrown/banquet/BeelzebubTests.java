package com.sincrown.banquet;

import net.minecraft.world.Difficulty;

import static com.sincrown.banquet.StarEaterBeelzebub.Action.*;
import static com.sincrown.sin.SinType.*;
import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.data.*;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.registry.GluttonyItems;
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
public final class BeelzebubTests {
    private static final class Raider extends FakePlayer {
        float received;
        boolean creative;
        @Override public boolean isCreative() { return creative; }
        Raider(ServerLevel l,int i) { super(l,new GameProfile(UUID.randomUUID(),"FeastRaid"+i)); }
        @Override public boolean hurt(DamageSource source,float damage) {
            if (source.getEntity() instanceof StarEaterBeelzebub) received+=damage;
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
        final StarEaterBeelzebub boss;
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
            boss=BanquetMob.BEELZEBUB.get().create(level);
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
        void until(StarEaterBeelzebub.Action action,int limit) {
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
        List<BanquetLink> links() {
            return level.getEntitiesOfClass(BanquetLink.class, new AABB(altar).inflate(20), b -> b.master()==boss);
        }
        void boil() {
            shadow(p,5000);tick(1);
            t.assertTrue(boss.phase()==2 && boss.action()==GASTRIC_BOIL && near(boss.getHealth(),boss.getMaxHealth()*.65),"P1 floor");
        }
        void rage() {
            boil();shadow(p,5000);tick(1);
            t.assertTrue(boss.phase()==3 && boss.action()==STAGGER && near(boss.getHealth(),boss.getMaxHealth()*.30),"P2 floor");
        }
        CompoundTag save() { var tag=new CompoundTag(); boss.addAdditionalSaveData(tag); return tag; }
        @Override public void close() {
            world.setTier(tier);
            boss.discard();
            level.getEntitiesOfClass(ItemEntity.class,new AABB(altar).inflate(16)).forEach(Entity::discard);
            for (var player:party) if (!player.isRemoved()) level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
        }
    }

    @GameTest(template="bastion/mobs/empty", batch="sloth_floor")
    public static void slothFloorRefund(GameTestHelper t) {
        try (var a = new Arena(t, 1, 1)) {
            var p = a.p;
            a.learn(p, SLOTH, "sloth_awakening");
            SinEngine.karma(p, SLOTH, 0, false);
            p.setOnGround(true);
            for (int i = 0; i < 168; i++)
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(p));
            t.assertTrue(near(com.sincrown.sloth.SlothState.charge(p), 100), "missing full charge");
            var b = a.boss;
            b.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(0);
            b.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_ABSORPTION).setBaseValue(10);
            float floor = b.getMaxHealth() * .65f;
            b.setHealth(floor + 15);
            b.setAbsorptionAmount(5);
            b.hurt(p.damageSources().playerAttack(p), 20);
            t.assertTrue(near(b.getHealth(), floor) && near(b.getAbsorptionAmount(), 0), "phase floor moved");
            float remaining = com.sincrown.sloth.SlothState.charge(p);
            // A full hit at zero karma would deal 66. Only 15 HP and 5 absorption were lost.
            t.assertTrue(near(remaining, 40 * (1 - 20.0 / 66)), "incorrect phase-floor refund: " + remaining);
        }
        t.succeed();
    }

    private static boolean near(double a,double b) { return Math.abs(a-b)<.001; }
    @GameTest(template="bastion/mobs/empty",batch="beelzebub_scale")
    public static void fourBySeven(GameTestHelper t) {
        int[] solo = {280,380,510,670,860,1080,1320};
        for (int n=1;n<=4;n++) for (int tier=1;tier<=SinWorldData.MAX_TIER;tier++) try (var a=new Arena(t,n,tier)) {
            double hp=solo[tier-1]*(1+.5*(n-1));
            t.assertTrue(near(a.boss.getMaxHealth(), Math.min(4096,hp)) && a.boss.getHealth()==a.boss.getMaxHealth(),
                    "party/tier "+n+"/"+tier+" hp "+a.boss.getMaxHealth());
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_party")
    public static void partyAndPause(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            a.shadow(a.p,42);
            a.party.getLast().creative=true;
            a.tick(1);
            t.assertTrue(near(a.boss.getHealth(),252) && near(a.boss.getMaxHealth(),280),"party ratio");
            a.until(VACUUM_FEAST,140);
            var morsel=a.links().getFirst();
            double distance=morsel.distanceToSqr(a.boss);
            a.level.tickNonPassenger(morsel);
            t.assertTrue(morsel.distanceToSqr(a.boss)<distance,"stationary morsel");
            a.p.creative=true;
            var start=morsel.position();
            a.tick(150);a.level.tickNonPassenger(morsel);
            t.assertTrue(a.save().getInt("remaining")==120 && a.boss.ticksLeft()==120 && morsel.position().equals(start),"cast advanced while deserted");
            a.p.creative=false;
            a.tick(1);
            t.assertTrue(a.save().getInt("remaining")==119 && a.links().size()==2,"resume");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_altar")
    public static void commitOffering(GameTestHelper t) {
        var level=t.getLevel();
        var pos=t.absolutePos(new BlockPos(1,24,1));
        var p=new Raider(level,0);
        p.setPos(pos.east(4).getBottomCenter());
        var main=new ItemStack(RotBanquet.SEAL.get(),2);
        var off=new ItemStack(RotBanquet.SEAL.get(),4);
        p.setItemInHand(InteractionHand.MAIN_HAND,main);
        p.setItemInHand(InteractionHand.OFF_HAND,off);
        var area=new AABB(pos).inflate(48);
        level.setBlockAndUpdate(pos,RotBanquet.ALTAR.get().defaultBlockState());
        try {
            // Flat GameTest worlds do not load custom stems. Verify the public gate first,
            // then exercise its actual placement and consumption transaction on the test deck.
            t.assertTrue(!RotBanquet.summon(p,pos,InteractionHand.OFF_HAND) && off.getCount()==4,"dimension");
            t.assertTrue(!RotBanquet.kindle(p,pos,InteractionHand.MAIN_HAND) && main.getCount()==2,"wrong hand");
            var difficulty=level.getDifficulty();
            try {
                level.getServer().setDifficulty(Difficulty.PEACEFUL,true);
                t.assertTrue(!RotBanquet.kindle(p,pos,InteractionHand.OFF_HAND) && off.getCount()==4,"peaceful");
            } finally { level.getServer().setDifficulty(difficulty,true); }
            level.setBlockAndUpdate(pos.above(4),Blocks.STONE.defaultBlockState());
            t.assertTrue(!RotBanquet.kindle(p,pos,InteractionHand.OFF_HAND) && off.getCount()==4,"obstruction");
            level.removeBlock(pos.above(4),false);
            t.assertTrue(RotBanquet.kindle(p,pos,InteractionHand.OFF_HAND) && off.getCount()==1 && main.getCount()==2,"off hand commit");
            main.grow(1);
            t.assertTrue(!RotBanquet.kindle(p,pos,InteractionHand.MAIN_HAND) && main.getCount()==3,"second boss");
            level.getEntitiesOfClass(StarEaterBeelzebub.class,area).forEach(Entity::discard);
            p.creative=true;
            t.assertTrue(RotBanquet.kindle(p,pos,InteractionHand.MAIN_HAND) && main.getCount()==3,"creative took seals");
        } finally {
            level.getEntitiesOfClass(StarEaterBeelzebub.class,area).forEach(Entity::discard);
            level.removeBlock(pos.above(4),false);level.removeBlock(pos,false);p.discard();
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_vacuum")
    public static void vacuumFeast(GameTestHelper t) {
        try (var a=new Arena(t,1,1)) {
            var b=a.boss;
            a.until(VACUUM_FEAST,140);
            a.shadow(a.p,40);
            float before=b.getHealth();
            a.tick(119);
            t.assertTrue(b.action()==VACUUM_FEAST && a.links().size()==2 && near(before,b.getHealth()),"early swallow");
            a.tick(1);
            t.assertTrue(b.action()==HUNT && b.getAbsorptionAmount()==36 && b.getHealth()>before && a.links().isEmpty(),"timeout");
            for (int i=1;i<=4;i++) {
                a.until(VACUUM_FEAST,380);
                if (i==1) {
                    var links=a.links();float hp=b.getHealth();
                    links.getFirst().hurt(a.p.damageSources().playerAttack(a.p),100);
                    t.assertTrue(b.action()==VACUUM_FEAST && b.getHealth()==hp && a.links().size()==1,"single morsel");
                    links.getLast().hurt(a.p.damageSources().playerAttack(a.p),100);
                } else BanquetLink.intercept(a.p,b);
                t.assertTrue(b.action()==STAGGER && a.links().isEmpty() && near(a.shadow(a.p,2),2.8),"stun "+i);
                int chitin=a.level.getEntitiesOfClass(ItemEntity.class,new AABB(a.altar).inflate(16),
                        e -> e.getItem().is(RotBanquet.CHITIN.get())).stream().mapToInt(e -> e.getItem().getCount()).sum();
                t.assertTrue(chitin==Math.min(i,3) && a.save().getInt("chitinDrops")==chitin,"incorrect chitin count "+chitin);
                a.tick(79);t.assertTrue(b.action()==STAGGER,"short vacuum stagger");a.tick(1);
                t.assertTrue(b.action()==HUNT,"long vacuum stagger");
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_wind")
    public static void shelterStopsPull(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            a.until(VACUUM_FEAST,140);
            var wall=a.altar.east(6).south(6);
            var ally=a.party.getLast();
            a.p.setPos(a.altar.east(10).south(10).getBottomCenter());
            ally.setPos(a.altar.east(10).north(10).getBottomCenter());
            for (var p:a.party) p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            try {
                for (var pos:BlockPos.betweenClosed(wall.offset(-1,0,-1),wall.offset(1,5,1)))
                    a.level.setBlockAndUpdate(pos,RotBanquet.PILLAR.get().defaultBlockState());
                a.tick(1);
                t.assertTrue(a.p.getDeltaMovement().horizontalDistanceSqr()==0
                        && ally.getDeltaMovement().dot(a.boss.position().subtract(ally.position()))>0,"wind shelter");
            } finally {
                for (var pos:BlockPos.betweenClosed(wall.offset(-1,0,-1),wall.offset(1,5,1))) a.level.removeBlock(pos,false);
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_cover")
    public static void pillarCover(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            var wall=a.altar.east(6).south(6);
            var ally=a.party.getLast();
            a.boil();
            a.p.setPos(a.altar.east(9).south(9).getBottomCenter());
            ally.setPos(a.altar.east(9).north(9).getBottomCenter());
            t.assertTrue(!a.boss.sheltered(a.p) && near(a.shadow(ally,10),3.5),"false shelter or P2 mitigation");
            try {
                for (var pos:BlockPos.betweenClosed(wall.offset(-1,0,-1),wall.offset(1,5,1)))
                    a.level.setBlockAndUpdate(pos,RotBanquet.PILLAR.get().defaultBlockState());
                a.tick(119);
                t.assertTrue(a.boss.action()==GASTRIC_BOIL && a.boss.sheltered(a.p) && !a.boss.sheltered(ally)
                        && ally.received==0,"cover or boil before tick 120");
                a.tick(1);
                t.assertTrue(a.boss.action()==ERUPTION && a.p.received==0 && ally.received>0 && near(a.shadow(ally,10),8),"eruption at tick 120");
            } finally {
                for (var pos:BlockPos.betweenClosed(wall.offset(-1,0,-1),wall.offset(1,5,1))) a.level.removeBlock(pos,false);
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_interrupt")
    public static void glandAndMaw(GameTestHelper t) {
        for (boolean glands:List.of(true,false)) try (var a=new Arena(t,2,1)) {
            a.boil();var b=a.boss;
            for (var p:a.party) { p.setHealth(10); p.getFoodData().setFoodLevel(8); }
            b.setAbsorptionAmount(32);
            a.tick(20);
            t.assertTrue(a.links().size()==3 && b.getAbsorptionAmount()>0,"missing glands or shield");
            if (glands) for (var link:a.links()) link.hurt(a.p.damageSources().playerAttack(a.p),100);
            else {
                a.shadow(a.p,b.getMaxHealth()*.34f);
                t.assertTrue(b.action()==GASTRIC_BOIL,"interrupted below 12%");
                a.shadow(a.p,b.getMaxHealth()*.005f);
            }
            t.assertTrue(b.action()==STAGGER && a.links().isEmpty() && b.getAbsorptionAmount()==0
                    && near(a.shadow(a.p,4),6),"backlash "+glands);
            for (var p:a.party) t.assertTrue(p.getHealth()==16 && p.getFoodData().getFoodLevel()==14 && p.getAbsorptionAmount()>0,"group reward");
            a.tick(99);t.assertTrue(b.action()==STAGGER,"early wake");a.tick(1);
            t.assertTrue(b.action()==HUNT,"late wake");
        }
        t.succeed();
    }
    @GameTest(template="bastion/mobs/empty",batch="beelzebub_bite")
    public static void tripleLungeAndBite(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            a.rage();var b=a.boss;
            a.until(STAR_LUNGE,140);
            t.assertTrue(near(a.shadow(a.p,10),6.5),"rage guard");
            float hp=b.getHealth();
            for (int i=0;i<3;i++) {
                a.tick(1);
                var landing = b.warningVector();
                var start = b.position();
                a.tick(b.windupTicks()-1);
                t.assertTrue(b.warningVector().equals(landing) && b.position().subtract(start).horizontalDistanceSqr()<.001
                        && b.getDeltaMovement().horizontalDistanceSqr()<.001, "lunge moved during warning "+i);
                a.tick(15-b.windupTicks());
                t.assertTrue(a.save().getInt("remaining")== (i==2 ? 50 : 30-15*i),"lunge tempo "+i);
            }
            t.assertTrue(b.action()==EXPOSED_MAW && near(a.shadow(a.p,4),6.4),"third lunge or vulnerability");
            a.tick(49);
            t.assertTrue(b.action()==EXPOSED_MAW,"early bite");
            var safe=a.party.getLast();a.aim(a.p,5.5);a.aim(safe,5.51);
            hp=b.getHealth();a.p.received=safe.received=0;
            a.tick(1);
            t.assertTrue(b.action()==BITE && a.p.received>0 && safe.received==0 && b.getHealth()>hp && b.getAbsorptionAmount()==32 && a.p.getFoodData().getFoodLevel()==10,
                    "bite radius, timing or leech");
            a.until(GASTRIC_BOIL,180);
            a.tick(89);t.assertTrue(b.action()==GASTRIC_BOIL && a.links().size()==3,"short P3 boil");
            a.tick(1);t.assertTrue(b.action()==ERUPTION,"late P3 boil");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_nbt")
    public static void resumeCast(GameTestHelper t) {
        try (var a=new Arena(t,1,1)) {
            a.boil();a.tick(52);
            var links=a.links();
            links.getFirst().hurt(a.p.damageSources().playerAttack(a.p),100);
            a.shadow(a.p,12);
            var tag=a.save();
            var copy=BanquetMob.BEELZEBUB.get().create(a.level);
            copy.readAdditionalSaveData(tag);
            var restored=new CompoundTag();copy.addAdditionalSaveData(restored);
            for (var key:List.of("remaining","duration","yaw","axisX","aimZ","phase","links","boilDamage","contributors","arena","action","party","tier"))
                t.assertTrue(tag.get(key).equals(restored.get(key)),"lost "+key);
            var node=links.getLast();var saved=new CompoundTag();node.addAdditionalSaveData(saved);
            node.readAdditionalSaveData(saved);
            a.boss.readAdditionalSaveData(tag);
            t.assertTrue(node.master()==a.boss && a.links().size()==2 && a.boss.ticksLeft()==68,"orphaned links");
            a.tick(67);t.assertTrue(a.boss.action()==GASTRIC_BOIL,"early on reload");a.tick(1);
            t.assertTrue(a.boss.action()==ERUPTION,"reload extended timer");
        }
        try (var a=new Arena(t,1,1)) {
            a.rage();a.until(STAR_LUNGE,150);a.tick(16);
            a.boss.readAdditionalSaveData(a.save());a.tick(29);
            t.assertTrue(a.boss.action()==EXPOSED_MAW,"lunge reset");
            a.tick(48);a.boss.readAdditionalSaveData(a.save());a.tick(2);
            t.assertTrue(a.boss.action()==BITE,"lost snap on restore");
            a.until(GASTRIC_BOIL,180);
            a.tick(89);
            a.boss.readAdditionalSaveData(a.save());
            for (var link:a.links()) link.hurt(a.p.damageSources().playerAttack(a.p),100);
            t.assertTrue(a.boss.action()==STAGGER && a.boss.phase()==3 && near(a.shadow(a.p,2),3),
                    "last-tick rage interrupt or residual guard");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_paths")
    public static void pathCounters(GameTestHelper t) {
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,ENVY,"envy_awakening peering_eye pilfer_boon");
            a.boil();a.aim(a.p,3);
            var power=a.boss.innateFeast();
            t.assertTrue(SinTargets.isBoss(a.boss) && SinEngine.cast(a.p,3)
                    && com.sincrown.gluttony.GluttonyEcho.SKILLS.stream().anyMatch(id -> EnvyCombat.ownsEcho(a.p,id))
                    && power.equals(a.boss.innateFeast()) && !EnvyCombat.suppressed(a.boss),"read-only echo");
        }
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,WRATH,"wrath_awakening blood_furnace blood_cleave");
            a.until(VACUUM_FEAST,140);a.aim(a.p,3);
            t.assertTrue(SinEngine.cast(a.p,1) && a.boss.action()==STAGGER,"heavy cleave missed");
        }
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,ENVY,"envy_awakening peering_eye pilfer_boon strip_armor");
            a.until(VACUUM_FEAST,140);a.aim(a.p,3);
            a.boss.hurt(a.p.damageSources().playerAttack(a.p),4);
            t.assertTrue(a.boss.action()==STAGGER,"armor strip missed");
        }
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,GREED,"greed_awakening treasure_sense midas_touch");
            a.until(VACUUM_FEAST,140);a.aim(a.p,4);
            t.assertTrue(SinEngine.cast(a.p,2) && a.boss.action()==STAGGER,"Midas missed");
        }
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,GLUTTONY,"gluttony_awakening feast_cycle titan_stomp");
            a.until(VACUUM_FEAST,140);
            for (var link:a.links()) link.setPos(a.p.position().add(0,.5,2));
            t.assertTrue(SinEngine.cast(a.p,2) && a.boss.action()==STAGGER,"stomp missed");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_damage")
    public static void shieldAndFinisher(GameTestHelper t) {
        var server=t.getLevel().getServer();
        var original=SinWorldData.get(server);
        var storage=server.overworld().getDataStorage();
        storage.set("sincrown_world",new SinWorldData());
        try (var a=new Arena(t,3,1)) {
            var shield=a.party.get(1);
            var finisher=a.party.getLast();
            a.boss.setAbsorptionAmount(16);
            t.assertTrue(near(a.shadow(shield,8),0) && near(a.boss.getAbsorptionAmount(),8),"shield-only contribution");
            a.rage();
            a.shadow(finisher,5000);
            for (var p:List.of(shield,finisher))
                t.assertTrue(p.getInventory().countItem(GluttonyItems.CORE.get())==1,"shield/finisher missed");
            a.world.reserveGluttony(finisher.getUUID());
            a.world.reserveGluttony(finisher.getUUID());
            var registries=a.level.registryAccess();
            var saved=SinWorldData.load(a.world.save(new CompoundTag(),registries),registries);
            t.assertTrue(saved.claimGluttony(finisher.getUUID())==2 && saved.claimGluttony(finisher.getUUID())==0,
                    "pending count lost or duplicated");
        } finally { storage.set("sincrown_world",original); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="beelzebub_loot")
    public static void spoilsAndReentry(GameTestHelper t) {
        var server=t.getLevel().getServer();
        var original=SinWorldData.get(server);
        var storage=server.overworld().getDataStorage();
        storage.set("sincrown_world",new SinWorldData());
        try (var a=new Arena(t,4,1)) {
            var fallen=a.party.get(1);var gone=a.party.get(2);var watcher=a.party.getLast();
            SinEngine.select(a.p,GLUTTONY);
            a.until(VACUUM_FEAST,140);
            a.links().getFirst().hurt(gone.damageSources().playerAttack(gone),1000);
            a.level.removePlayerImmediately(gone,Entity.RemovalReason.DISCARDED);
            a.boil();
            a.links().getFirst().hurt(fallen.damageSources().playerAttack(fallen),4);
            fallen.setHealth(0);
            a.boss.readAdditionalSaveData(a.save());
            a.shadow(a.p,5000);a.tick(1);a.shadow(a.p,5000);
            t.assertTrue(!a.boss.isAlive() && a.world.cleared().contains(GLUTTONY) && a.world.tier()==2
                    && !SinEngine.completeDimension(server,GLUTTONY) && a.world.tier()==2,"first clear or duplicate");
            t.assertTrue(SinEngine.completeDimension(server,GREED) && a.world.prideStage()==1,"pride step");
            StarEaterBeelzebub.claim(fallen);
            t.assertTrue(fallen.getInventory().isEmpty() && watcher.getInventory().isEmpty(),"early loot or bystander");
            var access=a.level.registryAccess();
            var restored=SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimGluttony(gone.getUUID())==1 && restored.claimGluttony(gone.getUUID())==0,"offline NBT");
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
                    StarEaterBeelzebub.claim(player);StarEaterBeelzebub.claim(player);
                    var data=player.getData(SinData.PLAYER);var path=data.paths().get(GLUTTONY);
                    t.assertTrue(player.getInventory().countItem(GluttonyItems.MARK.get())==1
                            && player.getInventory().countItem(GluttonyItems.CORE.get())==1 && data.gluttonyCleared()
                            && data.rank(GLUTTONY)==4 && path.hasGift(PathProgress.ECLIPSE_MAW)
                            && PathProgress.ECLIPSE_MAW.equals(path.reset().activeSlots().get("4")),"loot/gift "+player.getName());
                }
                var award=server.getAdvancements().get(SinCrown.id("star_eater_beelzebub"));
                t.assertTrue(returned.getAdvancements().getOrStartProgress(award).isDone(),"missing advancement");
            } finally { returned.discard();channel.finishAndReleaseAll(); }
        } finally { storage.set("sincrown_world",original); }
        t.succeed();
    }
}
