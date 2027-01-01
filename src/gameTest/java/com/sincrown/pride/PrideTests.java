package com.sincrown.pride;

import com.mojang.authlib.GameProfile;
import com.sincrown.data.*;
import com.sincrown.registry.*;
import com.sincrown.sin.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import top.theillusivec4.curios.api.CuriosApi;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class PrideTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static final class King extends FakePlayer implements AutoCloseable {
        final GameTestHelper test;
        final SinWorldData saved;
        final List<Entity> mobs = new ArrayList<>();
        King(GameTestHelper t) {
            super(t.getLevel(),new GameProfile(UUID.randomUUID(),"King"));
            test = t;
            saved = SinWorldData.get(server);
            server.overworld().getDataStorage().set("sincrown_world",new SinWorldData());
            setPos(t.absolutePos(BlockPos.ZERO).above(16).north(3).getBottomCenter());
            setNoGravity(true);
            setYRot(0);
            setXRot(0);
            t.assertTrue(SinEngine.select(this,PRIDE),"select");
            learn("pride_awakening");
        }
        int karma() { return getData(SinData.PLAYER).paths().get(PRIDE).karma(); }
        void learn(String... ids) { for (var id : ids) test.assertTrue(SinEngine.unlock(this,PRIDE,id),id); }
        void realms(int n) { for (int i=0;i<n;i++) SinWorldData.get(server).complete(SinType.values()[i]); }
        void charge() { attackStrengthTicker = 25; }
        <T extends Mob> T spawn(EntityType<T> type) {
            T e = type.create(serverLevel());
            e.setPos(position().add(0,0,3));
            e.setNoAi(true);
            e.setNoGravity(true);
            mobs.add(e);
            test.assertTrue(serverLevel().addFreshEntity(e),"spawn");
            return e;
        }
        // FakePlayer has permanent spawn protection. Use the same damage container and player reductions as vanilla.
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        float receive(DamageSource source,float amount) {
            float hp = getHealth();
            var damage = new DamageContainer(source,amount);
            damageContainers.push(damage);
            try {
                if (!CommonHooks.onEntityIncomingDamage(this,damage)) actuallyHurt(source,damage.getNewDamage());
                return hp-getHealth();
            } finally { damageContainers.pop(); }
        }
        @Override public void teleportTo(double x,double y,double z) { setPos(x,y,z); }
        @Override public void close() {
            mobs.forEach(Entity::discard);
            if (serverLevel().getPlayerByUUID(getUUID()) == this) serverLevel().removePlayerImmediately(this,RemovalReason.DISCARDED);
            else discard();
            server.overworld().getDataStorage().set("sincrown_world",saved);
        }
    }
    private static void near(GameTestHelper t,double actual,double expected,String label) {
        t.assertTrue(Math.abs(actual-expected)<.002,label+": expected "+expected+", got "+actual);
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void strippedArmorAndUtility(GameTestHelper t) {
        try (var p = new King(t)) {
            for (var item : List.of(Items.DIAMOND_BOOTS,Items.DIAMOND_LEGGINGS,Items.DIAMOND_CHESTPLATE,Items.DIAMOND_HELMET)) {
                var stack = new ItemStack(item);
                stack.enchant(p.registryAccess().holderOrThrow(Enchantments.PROTECTION),4);
                if (item == Items.DIAMOND_BOOTS) stack.enchant(p.registryAccess().holderOrThrow(Enchantments.FEATHER_FALLING),4);
                p.setItemSlot(p.getEquipmentSlotForItem(stack),stack);
            }
            p.getAttribute(Attributes.ARMOR).setBaseValue(20);
            p.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(8);
            p.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,200,1));
            near(t,p.receive(p.damageSources().mobAttack(p.spawn(EntityType.HUSK)),5),5,"armor");
            for (var stack : p.getArmorSlots()) near(t,stack.getDamageValue(),0,"armor durability");
            near(t,p.receive(p.damageSources().fall(),5),2.6,"feather falling");
            p.setItemSlot(EquipmentSlot.CHEST,new ItemStack(Items.ELYTRA));
            p.setOnGround(false);
            t.assertTrue(p.tryToStartFallFlying(),"elytra");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void chargedDefense(GameTestHelper t) {
        try (var p = new King(t)) {
            p.setHealth(14);
            p.charge();
            p.attack(p.spawn(EntityType.HUSK));
            near(t,p.getHealth(),15,"charged hit heals half a heart");
            p.charge();
            p.attack(p.spawn(EntityType.HUSK));
            near(t,p.getHealth(),15,"same tick cannot heal twice");
            near(t,p.receive(p.damageSources().cactus(),2),1.92,"one armor stack");
            near(t,p.receive(p.damageSources().fall(),2),2,"armor bypass");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void capAndRecovery(GameTestHelper t) {
        try (var p = new King(t)) {
            var source = p.damageSources().generic();
            near(t,p.receive(source,3),3,"small");
            p.heal(3);
            near(t,p.getHealth(),20,"ordinary heal");
            near(t,p.receive(source,200),7.6,"cap");
            p.heal(5);
            near(t,p.getHealth(),15.4,"contempt");
            near(t,p.karma(),4,"cap karma");
            SinEngine.karma(p,PRIDE,1100,false);
            near(t,Pride.cap(p),.2,"1100 cap");
            near(t,Pride.percent(p),.055,"1100 bonus");
            p.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(10);
            p.setAbsorptionAmount(3);
            near(t,p.receive(source,30),1,"absorption after cap");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void stepFollowsCrosshair(GameTestHelper t) {
        try (var p = new King(t)) {
            var floor = p.blockPosition().below();
            var level = t.getLevel();
            var previous = new HashMap<BlockPos,net.minecraft.world.level.block.state.BlockState>();
            try {
                for (int i=0;i<=13;i++) {
                    var pos = floor.south(i);
                    previous.put(pos,level.getBlockState(pos));
                    level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                }
                p.setOnGround(true);
                for (double distance : new double[]{3.25,12.5}) {
                    p.setXRot((float)Math.toDegrees(Math.atan2(p.getEyeHeight(),distance)));
                    var to = Pride.destination(p);
                    var look = p.getLookAngle();
                    near(t,to.z-p.getZ(),-p.getEyeHeight()*look.z/look.y,"aimed distance");
                    near(t,to.y,p.getY(),"floor height");
                }
            } finally { previous.forEach(level::setBlockAndUpdate); }
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void gatesAndStep(GameTestHelper t) {
        try (var p = new King(t)) {
            SinEngine.karma(p,PRIDE,1100,false);
            p.learn("imperial_verdict");
            t.assertTrue(!SinEngine.unlock(p,PRIDE,"disdainful_step"),"realm gate");
            p.realms(2);
            SinEngine.karma(p,PRIDE,299,false);
            t.assertTrue(!SinEngine.unlock(p,PRIDE,"disdainful_step"),"karma gate");
            SinEngine.karma(p,PRIDE,1100,false);
            p.learn("disdainful_step");
            var from = p.position();
            var wall = p.blockPosition().south(5).above();
            var old = t.getLevel().getBlockState(wall);
            try {
                t.getLevel().setBlockAndUpdate(wall,Blocks.BEDROCK.defaultBlockState());
                var stop = Pride.destination(p);
                t.assertTrue(stop.z-from.z>4 && stop.z+.3<=wall.getZ(),"wall "+stop);
            } finally { t.getLevel().setBlockAndUpdate(wall,old); }
            t.assertTrue(SinEngine.cast(p,2),"step");
            near(t,from.distanceTo(p.position()),16,"distance");
            p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(9);
            p.receive(p.damageSources().generic(),14);
            var mob = p.spawn(EntityType.COW);
            float hp = mob.getHealth();
            p.resetAttackStrengthTicker();
            mob.hurt(p.damageSources().playerAttack(p),1);
            near(t,hp-mob.getHealth(),5,"overflow");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void awakeningAgainstSmallTarget(GameTestHelper t) {
        try (var p = new King(t)) {
            var target = p.spawn(EntityType.HUSK);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(9);
            p.charge();
            target.hurt(p.damageSources().playerAttack(p),9);
            near(t,target.getMaxHealth()-target.getHealth(),14.4,"charged awakening floor");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void chargedAndBudget(GameTestHelper t) {
        try (var p = new King(t)) {
            var mob = p.spawn(EntityType.COW);
            mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            mob.setHealth(1000);
            p.charge();
            mob.hurt(p.damageSources().playerAttack(p),1);
            near(t,1000-mob.getHealth(),5.5,"budget");
            mob.invulnerableTime=0;
            mob.hurt(p.damageSources().playerAttack(p),1);
            near(t,1000-mob.getHealth(),6.5,"internal cooldown");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void witnessAndBoss(GameTestHelper t) {
        try (var p = new King(t)) {
            t.getLevel().addNewPlayer(p);
            var cow = p.spawn(EntityType.COW);
            cow.hurt(p.damageSources().playerAttack(p),1);
            cow.invulnerableTime=0;
            cow.hurt(p.damageSources().generic(),100);
            near(t,p.karma(),0,"touched");
            var wall = p.blockPosition().south(1).above();
            var old = t.getLevel().getBlockState(wall);
            try {
                t.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
                var other = p.spawn(EntityType.COW);
                other.hurt(p.damageSources().generic(),100);
                near(t,p.karma(),4,"unseen");
            } finally { t.getLevel().setBlockAndUpdate(wall,old); }
            var boss = p.spawn(EntityType.WITHER);
            boss.hurt(p.damageSources().playerAttack(p),5);
            boss.invulnerableTime=0;
            boss.hurt(p.damageSources().generic(),1000);
            near(t,p.karma(),29,"boss assist");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void witnessPlayer(GameTestHelper t) {
        try (var p = new King(t)) {
            t.getLevel().addNewPlayer(p);
            var other = new FakePlayer(t.getLevel(),new GameProfile(UUID.randomUUID(),"Fallen"));
            other.setPos(p.position().add(47,0,0));
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDeathEvent(other,p.damageSources().generic()));
            near(t,p.karma(),10,"player witness");
            other.discard();
        }
        t.succeed();
    }
    @GameTest(template=EMPTY,batch="pride")
    public static void soloEcho(GameTestHelper t) {
        try (var p = new King(t)) {
            p.realms(4);
            SinEngine.karma(p,PRIDE,1100,false);
            p.learn("scorn_the_trivial","sixfold_resonance","solitary_sovereign","sovereign_echo_i");
            var slots = CuriosApi.getCuriosInventory(p).orElseThrow().getStacksHandler(SinSlots.MARK).orElseThrow().getStacks();
            near(t,SinWorldData.get(p.server).markMultiplier(p),1.75,"mark power");
            var marks = List.of(EnvyItems.MARK.get(),GreedItems.MARK.get(),WrathItems.MARK.get(),
                    GluttonyItems.MARK.get(),SlothItems.MARK.get(),LustItems.MARK.get());
            for (int i=0;i<marks.size();i++) for (int j=i+1;j<marks.size();j++) {
                slots.setStackInSlot(0,new ItemStack(marks.get(i)));
                slots.setStackInSlot(1,new ItemStack(marks.get(j)));
                var mob = p.spawn(EntityType.RAVAGER);
                t.assertTrue(SinResonanceManager.hit(p,mob) && mob.getHealth()<mob.getMaxHealth(),"pair "+i+" / "+j);
                mob.discard();
            }
            near(t,p.karma(),1105,"echo award");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY,batch="pride")
    public static void independentRelay(GameTestHelper t) {
        try (var p = new King(t)) {
            p.realms(4);
            SinEngine.karma(p,PRIDE,1100,false);
            p.learn("scorn_the_trivial","sixfold_resonance");
            var slots = CuriosApi.getCuriosInventory(p).orElseThrow().getStacksHandler(SinSlots.MARK).orElseThrow().getStacks();
            slots.setStackInSlot(0,new ItemStack(EnvyItems.MARK.get()));
            slots.setStackInSlot(1,new ItemStack(GreedItems.MARK.get()));
            slots.setStackInSlot(2,new ItemStack(WrathItems.MARK.get()));
            var level=t.getLevel();
            var a=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"RelayA"));
            var b=new FakePlayer(level,new GameProfile(UUID.randomUUID(),"RelayB"));
            try {
                a.setPos(p.position()); b.setPos(p.position());
                level.addNewPlayer(a); level.addNewPlayer(b);
                SinEngine.select(a,SinType.ENVY); SinEngine.select(b,SinType.GREED);
                var e=p.spawn(EntityType.RAVAGER);
                t.assertTrue(!SinResonanceManager.hit(a,e),"initial relay");
                t.assertTrue(SinResonanceManager.hit(p,e) && !SinResonanceManager.hit(p,e),"trinity reentry");
                near(t,p.karma(),1105,"single trinity award");
                t.assertTrue(SinResonanceManager.hit(b,e),"sovereign consumed relay");
                com.sincrown.sin.CrossSkills.crown(p,PRIDE,level.getGameTime()+240);
                near(t,p.karma(),1105,"duplicate dual award");
            } finally {
                level.removePlayerImmediately(a,Entity.RemovalReason.DISCARDED);
                level.removePlayerImmediately(b,Entity.RemovalReason.DISCARDED);
            }
        }
        t.succeed();
    }

    @GameTest(template=EMPTY,batch="pride")
    public static void throneAegisAndEarlyClose(GameTestHelper t) {
        try (var p = new King(t)) {
            p.realms(6);
            SinEngine.karma(p,PRIDE,1100,false);
            p.learn("imperial_verdict","disdainful_step","edict_of_hubris","crown_aegis");
            t.assertTrue(!SinEngine.unlock(p,PRIDE,"eclipse_throne"),"gift only");
            SinEngine.update(p,d -> d.update(PRIDE,d.paths().get(PRIDE).grantCapstone("eclipse_throne",4)));
            var ally = new FakePlayer(t.getLevel(),new GameProfile(UUID.randomUUID(),"Ally"));
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION,200),ally);
            ally.discard();
            near(t,p.getAbsorptionAmount(),0,"converted absorption");
            t.assertTrue(SinEngine.cast(p,4),"throne");
            near(t,Pride.cap(p),.15,"throne cap");
            near(t,p.receive(p.damageSources().generic(),40),0,"shield after cap");
            near(t,p.receive(p.damageSources().generic(),40),2,"shield spent once");
            var target = p.spawn(EntityType.RAVAGER);
            t.assertTrue(SinEngine.cast(p,4) && target.getHealth()<target.getMaxHealth(),"early close");
            t.assertTrue(!SinEngine.cast(p,4),"recast bypassed cooldown");
        }
        t.succeed();
    }

    @GameTest(template=EMPTY,batch="pride")
    public static void bladeAndCrown(GameTestHelper t) {
        try (var p = new King(t)) {
            p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(PrideItems.BLADE.get()));
            CuriosApi.getCuriosInventory(p).orElseThrow().getStacksHandler(SinSlots.RELIC).orElseThrow()
                    .getStacks().setStackInSlot(0,new ItemStack(PrideItems.CROWN.get()));
            var first = p.spawn(EntityType.HUSK);
            var second = p.spawn(EntityType.HUSK);
            second.setPos(p.position().add(0,0,8));
            var wall = p.blockPosition().south(5).above();
            var old = t.getLevel().getBlockState(wall);
            try {
                t.getLevel().setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
                p.getMainHandItem().use(p.level(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
                t.assertTrue(first.getHealth()<first.getMaxHealth() && second.getHealth()==second.getMaxHealth(),"wall");
                t.assertTrue(p.getCooldowns().isOnCooldown(PrideItems.BLADE.get()),"blade timer");
                p.receive(p.damageSources().generic(),60);
                t.assertTrue(!p.getCooldowns().isOnCooldown(PrideItems.BLADE.get()),"blade reset");
                p.heal(5);
                near(t,p.getHealth(),16.4,"relic");
            } finally { t.getLevel().setBlockAndUpdate(wall,old); }
            float before = first.getHealth();
            p.getMainHandItem().use(p.level(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
            t.assertTrue(first.getHealth()<before && second.getHealth()<second.getMaxHealth(),"pierce");
        }
        t.succeed();
    }

    // Restore lost HP, not max HP: increasing the Wither's health pool changes the percentage under test.
    @GameTest(template=EMPTY,batch="pride_duel",timeoutTicks=270)
    public static void sustainedWither(GameTestHelper t) {
        var p = new King(t);
        p.realms(4);
        SinEngine.karma(p,PRIDE,1100,false);
        p.learn("imperial_verdict","solitary_sovereign","disdainful_step","edict_of_hubris");
        p.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(PrideItems.BLADE.get()));
        p.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(9);
        var boss = p.spawn(EntityType.WITHER);
        near(t,boss.getMaxHealth(),300,"vanilla wither");
        double[] total = {0};
        for (int i=1;i<=240;i++) {
            int tick = i;
            t.runAfterDelay(i,() -> {
                try {
                    p.getCooldowns().tick();
                    if (tick==1) t.assertTrue(SinEngine.cast(p,3),"edict");
                    if (tick%12==0) {
                        p.charge();
                        boss.hurt(p.damageSources().playerAttack(p),9);
                        if (tick%120==12) t.assertTrue(SinEngine.cast(p,1),"verdict");
                        if (tick%60==12) p.getMainHandItem().use(p.level(),p,net.minecraft.world.InteractionHand.MAIN_HAND);
                        t.assertTrue(boss.isAlive(),"unexpected lethal hit");
                        total[0] += boss.getMaxHealth()-boss.getHealth();
                        boss.setHealth(boss.getMaxHealth());
                    }
                    if (tick==240) {
                        double dps = total[0]/12;
                        com.mojang.logging.LogUtils.getLogger().info("Pride 12s Wither DPS: {}",dps);
                        t.assertTrue(dps>=49 && dps<=62,"12s Wither DPS: "+dps);
                        p.close();
                        t.succeed();
                    }
                } catch (RuntimeException | Error ex) { p.close(); throw ex; }
            });
        }
    }
}
