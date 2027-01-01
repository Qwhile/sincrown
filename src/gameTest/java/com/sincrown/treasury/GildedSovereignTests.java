package com.sincrown.treasury;

import static com.sincrown.treasury.GildedSovereign.Action.*;
import static com.sincrown.sin.SinType.*;
import com.mojang.authlib.GameProfile;
import com.sincrown.SinCrown;
import com.sincrown.data.*;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.greed.*;
import com.sincrown.registry.GreedItems;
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
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GildedSovereignTests {
    private static final class Raider extends FakePlayer {
        float received;
        Raider(ServerLevel l,int i) { super(l,new GameProfile(UUID.randomUUID(),"VaultRaid"+i)); }
        @Override public boolean hurt(DamageSource source,float damage) {
            if (source.getEntity() instanceof GildedSovereign) received+=damage;
            return super.hurt(source,damage);
        }
    }

    // Drive just the encounter in an empty pocket, leaving the server clock and other batches alone.
    private static final class Arena implements AutoCloseable {
        final GameTestHelper t;
        final ServerLevel level;
        final SinWorldData world;
        final BlockPos altar;
        final List<Raider> party = new ArrayList<>();
        final GildedSovereign boss;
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
            boss=TreasuryMob.SOVEREIGN.get().create(level);
            boss.setPos(altar.above().getBottomCenter());
            boss.setNoGravity(true);
            boss.initialize(altar);
            level.addFreshEntity(boss);
            tick(40);
        }
        void learn(Raider player,SinType type,String skills) {
            SinEngine.select(player,type);
            SinEngine.karma(player,type,1100,false);
            for (var skill:skills.split(" ")) t.assertTrue(SinEngine.unlock(player,type,skill),skill);
        }
        void tick(int n) { for (int i=0;i<n;i++) level.tickNonPassenger(boss); }
        void until(GildedSovereign.Action action,int limit) {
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
        void heart() {
            shadow(p,5000);tick(1);
            t.assertTrue(boss.phase()==2 && boss.action()==HEART_OPEN && near(boss.getHealth(),boss.getMaxHealth()*.65),"P1 floor");
        }
        void rage() {
            heart();shadow(p,5000);tick(1);
            t.assertTrue(boss.phase()==3 && boss.action()==DOWN && near(boss.getHealth(),boss.getMaxHealth()*.3)
                    && boss.getArmorValue()==22,"P2 floor or interrupted stagger lost");
        }
        CompoundTag save() { var tag=new CompoundTag(); boss.addAdditionalSaveData(tag); return tag; }
        int count(Item item) {
            return level.getEntitiesOfClass(ItemEntity.class,new AABB(altar).inflate(10),e->p.getUUID().equals(e.getTarget())
                    && e.getItem().is(item)).stream().mapToInt(e->e.getItem().getCount()).sum();
        }
        @Override public void close() {
            world.setTier(tier);
            boss.discard();
            var area=new AABB(altar).inflate(24);
            level.getEntitiesOfClass(SpectralArrow.class,area,e->e.getOwner()==boss).forEach(Entity::discard);
            level.getEntitiesOfClass(ItemEntity.class,area,e->party.stream().anyMatch(v->v.getUUID().equals(e.getTarget()))).forEach(Entity::discard);
            for (var player:party) if (!player.isRemoved()) level.removePlayerImmediately(player,Entity.RemovalReason.DISCARDED);
        }
    }

    private static boolean near(double a,double b) { return Math.abs(a-b)<.001; }

    @GameTest(template="bastion/mobs/empty",batch="mammon_seizure")
    public static void seizeAndLockBreak(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            var p=a.p;var ally=a.party.getLast();var b=a.boss;
            a.learn(p,GREED,"greed_awakening treasure_sense midas_touch");
            var v=GreedState.vault(p);
            v.setItem(0,new ItemStack(Items.GOLD_BLOCK,20));
            var menu=new GreedVaultMenu(34,p.getInventory());
            p.containerMenu=menu;
            t.assertTrue(menu.clickMenuButton(p,1),"allocate before guard");
            p.containerMenu=p.inventoryMenu;
            var plan=v.plan();
            a.until(SEIZE_GUARD,20);
            t.assertTrue(GreedState.seizedWealth(p)==864 && v.getItem(0).getCount()==20 && v.plan().equals(plan)
                    && ally.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(SinCrown.id("golden_fetters")),"incorrect seizure");
            a.aim(p,55);a.tick(1);
            t.assertTrue(GreedState.seizedWealth(p)==0,"seizure after exit");
            a.aim(p,3);a.tick(1);
            b.setYRot(180);
            float hp=b.getHealth();
            b.hurt(p.damageSources().playerAttack(p),10);
            float front=hp-b.getHealth();
            b.setYRot(90);b.invulnerableTime=0;hp=b.getHealth();
            b.hurt(p.damageSources().playerAttack(p),10);
            t.assertTrue(front>0 && near(front,(hp-b.getHealth())*.3),"front damage ratio");
            // The first melee strike above also pays the normal, randomized Greed passive.
            int coins=a.count(GreedItems.COIN.get()), nuggets=a.count(Items.GOLD_NUGGET);
            b.setYRot(0);
            for (int i=1;i<=4;i++) {
                if (i>1) a.until(SEIZE_GUARD,360);
                b.setYRot(0);
                a.shadow(p,b.getMaxHealth()*.065f);
                t.assertTrue(b.action()==STUN && GreedState.seizedWealth(p)==0 && v.plan().equals(plan)
                        && !ally.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(SinCrown.id("golden_fetters")),"lock release "+i);
                t.assertTrue(a.count(GreedItems.COIN.get())-coins==Math.min(3,i)
                        && a.count(Items.GOLD_NUGGET)-nuggets==4*Math.min(3,i),"coin cap "+i);
                a.tick(44);t.assertTrue(b.action()==STUN,"short stun");a.tick(1);
            }
            t.assertTrue(GreedState.goldShield(p)>=6,"breaker ward");
            a.until(SEIZE_GUARD,350);
            b.discard();
            t.assertTrue(GreedState.seizedWealth(p)==0,"unload retained seizure");
        }
        try (var a=new Arena(t,2,1)) {
            var p=a.p;var ally=a.party.getLast();
            a.learn(p,GREED,"greed_awakening treasure_sense midas_touch");
            a.learn(ally,ENVY,"envy_awakening peering_eye pilfer_boon envy_phantom rivalry strip_armor");
            a.until(SEIZE_GUARD,20);a.aim(p,3);a.boss.setYRot(180);
            t.assertTrue(SinEngine.cast(p,2) && a.boss.cracked() && a.boss.action()==SEIZE_GUARD,"Midas half lock");
            a.aim(ally,2);
            a.boss.hurt(ally.damageSources().playerAttack(ally),4);
            t.assertTrue(a.boss.action()==STUN && GreedState.seizedWealth(p)==0,"strip did not complete Midas break");
            a.until(SEIZE_GUARD,350);
            a.boss.kill();
            t.assertTrue(GreedState.seizedWealth(p)==0,"boss death retained seizure");
        }
        t.succeed();
    }
    @GameTest(template="bastion/mobs/empty",batch="mammon_volley")
    public static void interceptVolley(GameTestHelper t) {
        try (var a=new Arena(t,1,1)) {
            a.learn(a.p,GREED,"greed_awakening treasure_sense hoard_vortex");
            a.until(SEIZE_GUARD,20);
            a.tick(139);
            t.assertTrue(GreedState.seizedWealth(a.p)==120,"guard did not last seven seconds");
            a.tick(1);
            t.assertTrue(GreedState.seizedWealth(a.p)==0,"expired seizure");
            a.until(VOLLEY,45);
            a.tick(14);
            var shots=a.level.getEntitiesOfClass(SpectralArrow.class,new AABB(a.altar).inflate(12),
                    shot -> shot.getOwner()==a.boss);
            t.assertTrue(shots.size()==7 && SinEngine.cast(a.p,3),"volley or vortex missing");
            a.level.tickNonPassenger(a.p);
            t.assertTrue(shots.stream().allMatch(Entity::isRemoved),"vortex ignored Mammon projectiles");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="mammon_heart")
    public static void pureGoldHeartGreedSlash(GameTestHelper t) {
        try (var a=new Arena(t,2,1)) {
            var p=a.p;var outside=a.party.getLast();var b=a.boss;
            a.heart();
            t.assertTrue(near(a.shadow(p,5),10),"heart vulnerability");
            a.aim(p,6);a.aim(outside,6.05);a.tick(119);
            t.assertTrue(p.received==0 && b.action()==HEART_OPEN,"early lockup");
            a.tick(1);
            t.assertTrue(b.action()==SNAP_SHUT && near(p.received,b.getAttributeValue(Attributes.ATTACK_DAMAGE)*1.95)
                    && p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN) && p.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier()==1
                    && outside.received==0 && !outside.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
                    && b.getAbsorptionAmount()==44,"lockup timing, damage or 6-block safety");
        }
        try (var a=new Arena(t,2,1)) {
            a.learn(a.p,GREED,"greed_awakening");
            a.heart();
            for (var p:a.party) p.setHealth(10);
            a.shadow(a.p,a.boss.getMaxHealth()*.07f);
            t.assertTrue(a.boss.action()==DOWN && a.party.stream().allMatch(p->p.getHealth()==14)
                    && GreedState.goldShield(a.p)==4 && a.party.getLast().getAbsorptionAmount()==4,"heart interruption rewards");
            t.assertTrue(near(a.shadow(a.p,4),6),"stagger damage");
            a.tick(99);t.assertTrue(a.boss.action()==DOWN,"early recovery");
            a.tick(1);t.assertTrue(a.boss.action()==DUEL,"late recovery");
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="mammon_bait")
    public static void frenziedBaitCounter(GameTestHelper t) {
        for (int count:new int[]{1,2,3,0}) try (var a=new Arena(t,2,1)) {
            var p=a.p;var safe=a.party.getLast();var b=a.boss;
            a.rage();
            a.aim(p,3);a.until(MAUL_COMBO,140);a.aim(p,7);
            a.until(BAIT,42);a.aim(p,4.5);a.aim(safe,4.55);
            float start=p.received;
            for (int i=0;i<count;i++) t.assertTrue(near(a.shadow(p,2),3.2),"wrong bait multiplier");
            if (count==1 || count==2) {
                a.aim(p,5);a.shadow(safe,1);
                a.tick(39);t.assertTrue(b.action()==BAIT,"bait shortened");
                a.tick(1);t.assertTrue(b.action()==DUEL && p.received==start,"safe exit punished");
                a.until(HEART_OPEN,220);a.tick(89);t.assertTrue(b.action()==HEART_OPEN,"early P3 snap");
                a.tick(1);t.assertTrue(b.action()==SNAP_SHUT,"late P3 snap");
            } else {
                if (count==0) a.tick(40);
                t.assertTrue(b.action()==COUNTER_SWEEP && near(p.received-start,b.getAttributeValue(Attributes.ATTACK_DAMAGE)*1.55)
                        && safe.received==0,"failed counter or hit outside ring: "+count);
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="mammon_scale")
    public static void scalingAndCrossPath(GameTestHelper t) {
        float[] previous=new float[4];
        int[] solo = {740,830,930,1050,1180,1330,1480};
        for (int tier=1;tier<=SinWorldData.MAX_TIER;tier++) {
            float last=0;
            for (int n=1;n<=4;n++) try (var a=new Arena(t,n,tier)) {
                float hp=a.boss.getMaxHealth();
                t.assertTrue(hp>last && hp>previous[n-1] && near(hp,solo[tier-1]*(1+.55*(n-1)))
                        && near(a.boss.getAttributeValue(Attributes.ATTACK_DAMAGE),(14.5+n-1)*new double[]{1,1.06,1.13,1.21,1.30,1.40,1.50}[tier-1]),"scaling "+tier+"/"+n);
                previous[n-1]=last=hp;
            }
        }
        try (var a=new Arena(t,1,3)) {
            var b=a.boss;var p=a.p;
            a.learn(p,ENVY,"envy_awakening peering_eye pilfer_boon");a.aim(p,3);
            t.assertTrue(SinEngine.cast(p,3) && EnvyCombat.hasStolenGreed(p),"pilfer boss skill");
            var attrs=List.of(Attributes.ATTACK_DAMAGE,Attributes.MAX_HEALTH,Attributes.ARMOR,Attributes.ATTACK_SPEED,Attributes.BLOCK_BREAK_SPEED);
            for (var stat:GreedStat.values()) {
                t.assertTrue(p.getAttribute(attrs.get(stat.ordinal())).hasModifier(SinCrown.id("envy_greed_stat_"+stat.key()))
                        && b.points(stat,2)==3 && b.points(stat,3)==4 && b.points(stat,4)==5,"missing axis "+stat);
            }
            t.assertTrue(b.echoSkill(false).equals("midas_touch") && b.echoSkill(false).equals("hoard_vortex")
                    && b.echoSkill(false).equals("plunder_hand"),"echo order");
            a.until(SEIZE_GUARD,20);b.fracture(p);
            var tag=a.save();
            b.readAdditionalSaveData(tag);b.fracture(p);
            t.assertTrue(b.action()==STUN && a.save().getInt("coinDropsUsed")==1,"saved lock strain lost");
            for (var action:List.of(MAUL_COMBO,VOLLEY,SNAP_SHUT,COUNTER_SWEEP)) {
                tag.putString("action",action.name());tag.putInt("remaining",1);
                b.readAdditionalSaveData(tag);a.tick(1);
                t.assertTrue(b.action()==DUEL && p.received==0 && a.save().getInt("attackDelay")>0,"unsafe resume "+action);
            }
        }
        t.succeed();
    }
    @GameTest(template="bastion/mobs/empty",batch="mammon_loot")
    public static void independentSpoils(GameTestHelper t) {
        // The GameTest world survives repeated Gradle invocations. Exercise a true first clear every time.
        var server=t.getLevel().getServer();
        var original=SinWorldData.get(server);
        var storage=server.overworld().getDataStorage();
        storage.set("sincrown_world",new SinWorldData());
        try (var a=new Arena(t,4,1)) {
            var ally=a.party.get(1);var gone=a.party.get(2);var watcher=a.party.getLast();
            SinEngine.select(a.p,GREED);
            a.shadow(gone,2);a.shadow(ally,2);
            a.level.removePlayerImmediately(gone,Entity.RemovalReason.DISCARDED);
            a.boss.readAdditionalSaveData(a.save());
            a.rage();a.shadow(a.p,5000);
            t.assertTrue(!a.boss.isAlive() && a.world.cleared().contains(GREED) && a.world.tier()==2
                    && !SinEngine.completeDimension(server,GREED) && a.world.tier()==2,"missing or duplicate clear");
            var access=a.level.registryAccess();
            var restored=SinWorldData.load(a.world.save(new CompoundTag(),access),access);
            t.assertTrue(restored.claimGreed(gone.getUUID())==1 && restored.claimGreed(gone.getUUID())==0,"offline NBT");
            // FakePlayerAdvancements deliberately ignores award(). Reconnect with a real advancement tracker.
            var returned=new ServerPlayer(a.level.getServer(),a.level,gone.getGameProfile(),ClientInformation.createDefault());
            var wire=new Connection(PacketFlow.SERVERBOUND);
            var channel=new EmbeddedChannel(wire);
            returned.connection=new ServerGamePacketListenerImpl(a.level.getServer(),wire,returned,
                    CommonListenerCookie.createInitial(returned.getGameProfile(),false)) {
                @Override public void send(Packet<?> packet) {}
            };
            try {
                GildedSovereign.claim(returned);
                var award=returned.server.getAdvancements().get(SinCrown.id("gilded_sovereign"));
                t.assertTrue(returned.getAdvancements().getOrStartProgress(award).isDone(),"missing advancement");
                for (var p:List.of(a.p,ally,returned)) checkSpoils(t,p);
            } finally { returned.discard();channel.finishAndReleaseAll(); }
            t.assertTrue(watcher.getInventory().isEmpty() && !watcher.getData(SinData.PLAYER).greedCleared(),"bystander rewarded");
            t.assertTrue(SinEngine.cast(a.p,4) && !SinEngine.cast(a.p,4),"gift or cooldown");
        } finally {
            storage.set("sincrown_world",original);
        }
        t.succeed();
    }

    private static void checkSpoils(GameTestHelper t, ServerPlayer p) {
        GildedSovereign.claim(p);
        var data=p.getData(SinData.PLAYER);
        var progress=data.paths().get(GREED);
        t.assertTrue(p.getInventory().countItem(GreedItems.MARK.get())==1 && p.getInventory().countItem(GreedItems.CORE.get())==1
                && data.greedCleared() && data.rank(GREED)==4 && progress.hasGift(PathProgress.SOVEREIGNTY)
                && PathProgress.SOVEREIGNTY.equals(progress.reset().activeSlots().get("4")),"missing independent spoils");
    }
}
