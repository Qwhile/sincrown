package com.sincrown.gluttony;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.data.*;
import com.sincrown.network.*;
import com.sincrown.registry.GluttonyItems;
import com.sincrown.sin.*;
import com.sincrown.skill.SkillTrees;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import top.theillusivec4.curios.api.CuriosApi;
import static com.sincrown.gluttony.GluttonyState.*;
import static com.sincrown.sin.SinType.*;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class GluttonyTests {
    private static final String EMPTY = "bastion/mobs/empty";
    private static class Diner extends FakePlayer implements AutoCloseable {
        Diner(GameTestHelper t, String... nodes) {
            super(t.getLevel(), new GameProfile(UUID.randomUUID(), "Feaster"));
            setPos(t.absolutePos(new BlockPos(1,8,1)).getBottomCenter());
            SinEngine.select(this, GLUTTONY);
            SinEngine.karma(this, GLUTTONY, 1100, false);
            t.assertTrue(SinEngine.unlock(this,GLUTTONY,"gluttony_awakening"),"awaken");
            for (var id : nodes) t.assertTrue(SinEngine.unlock(this,GLUTTONY,id),id);
        }
        void wear(ItemStack stack, String slot) {
            CuriosApi.getCuriosInventory(this).orElseThrow().getStacksHandler(slot).orElseThrow().getStacks().setStackInSlot(0,stack);
        }
        int karma() { return getData(SinData.PLAYER).paths().get(GLUTTONY).karma(); }
        @Override public void close() { GluttonyState.clear(this); discard(); }
    }
    @GameTest(template=EMPTY, batch="gluttony_food")
    public static void oneMealOneTaste(GameTestHelper t) {
        try (var p = new Diner(t)) {
            p.eat(p.level(),new ItemStack(Items.BREAD));
            t.assertTrue(p.getFoodData().getFoodLevel()==19 && variety(p)==1 && p.karma()==1112,"cap/first taste "+p.karma());
            float first = mass(p);
            p.eat(p.level(),new ItemStack(Items.BREAD));
            t.assertTrue(Math.abs(first-8.4f)<.01 && mass(p)>first && variety(p)==1 && p.karma()==1112,"repeat");
            p.getFoodData().eat(2,.5f);
            t.assertTrue(p.getFoodData().getFoodLevel()==19 && variety(p)==1,"raw nutrition");
            p.eat(p.level(),new ItemStack(Items.APPLE));
            t.assertTrue(variety(p)==2 && p.karma()==1123,"new taste");
            p.getFoodData().setFoodLevel(0);
            GluttonyState.tick(p);
            float old = mass(p);
            of(p).decay = now(p);
            GluttonyState.tick(p);
            t.assertTrue(variety(p)==0 && Math.abs(mass(p)-old*.92)<.01,"collapse");
            gain(p,200);
            t.assertTrue(mass(p)==75 && GluttonyFood.metabolism(p)>1.6,"first cap");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="gluttony_food")
    public static void apexRenewsTastesWithoutShortening(GameTestHelper t) {
        try (var p = new Diner(t,"feast_cycle","devour_bite","crushing_bulk","apex_gorge")) {
            p.eat(p.level(), new ItemStack(Items.BREAD));
            of(p).fresh -= 20;
            var enemy = t.spawn(EntityType.ZOMBIE, 1, 2, 1);
            enemy.hurt(p.damageSources().playerAttack(p), 100);
            t.assertTrue(!enemy.isAlive() && of(p).nextKillRefund > now(p), "apex kill triggered");
            t.assertTrue(variety(p) == 1 && of(p).fresh == now(p) + 1200, "apex must refresh all 60s");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="gluttony_food")
    public static void continuousMealsIgnoreCombatWindow(GameTestHelper t) {
        try (var p = new Diner(t)) {
            t.assertTrue(GluttonyFood.duration(p,32)==16,"base eating speed");
            GluttonyFood.award(p,35);
            t.assertTrue(p.karma()==1130,"combat soft cap");
            GluttonyFood.award(p,45);
            t.assertTrue(p.karma()==1150,"combat window still capped");
            of(p).combat = now(p)+120;
            p.setHealth(5);
            // Same tick: 75 x 16 ticks of bread = 33 repeat points plus 12 on first taste.
            for (int i=0; i<75; i++) p.eat(p.level(),new ItemStack(Items.BREAD));
            t.assertTrue(p.karma()==1195 && p.getHealth()==7.5f,"food not capped; healing still gated "+p.karma());
            GluttonyFood.award(p,8);
            GluttonyFood.digest(p);
            GluttonyFood.digest(p);
            t.assertTrue(p.karma()==1198,"skill window and digestion cooldown");
        }
        try (var p = new Diner(t)) {
            for (int i=0; i<15; i++) p.eat(p.level(),new ItemStack(Items.BREAD));
            t.assertTrue(p.karma()==1113,"full-health meals carry fractions");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="gluttony_food")
    public static void highTastesAndBoundedFrenzy(GameTestHelper t) {
        float[] multipliers = {1f, 1.05f, 1.10f, 1.30f, 1.50f, 1.70f, 1.90f, 2.10f, 2.30f};
        for (int tastes = 0; tastes < multipliers.length; tastes++) {
            t.assertTrue(Math.abs(GluttonyGrowth.conversion(tastes) - multipliers[tastes]) < .001f,
                    "mass conversion at " + tastes + " tastes");
        }
        t.assertTrue(GluttonyGrowth.mealUnits(5, 5, true, 16) > GluttonyGrowth.mealUnits(5, 2, true, 16)
                && GluttonyGrowth.mealUnits(5, 5, false, 16) > GluttonyGrowth.mealUnits(5, 2, false, 16),
                "five tastes beat two in and out of combat");
        t.assertTrue(GluttonyGrowth.frenzyTicks(2,false)==120 && GluttonyGrowth.frenzyTicks(3,false)==140
                && GluttonyGrowth.frenzyTicks(5,false)==160 && GluttonyGrowth.frenzyTicks(8,true)==200,"frenzy tiers");
        Item[] meals = {Items.BREAD, Items.APPLE, Items.COOKED_CHICKEN, Items.BAKED_POTATO, Items.COOKED_BEEF, Items.CARROT};
        try (var p = new Diner(t,"feast_cycle")) {
            of(p).combat = now(p)+120;
            for (int i=0; i<75; i++) p.eat(p.level(),new ItemStack(meals[i%meals.length]));
            t.assertTrue(variety(p)==6 && p.karma()==1232,"six tastes: 85 discovery + 47 repeat, got "+p.karma());
            t.assertTrue(of(p).feast==now(p)+160 && of(p).fresh==now(p)+1200,"bounded high taste timers");
            of(p).fresh = now(p)-1;
            p.eat(p.level(),new ItemStack(Items.BREAD));
            t.assertTrue(variety(p)==1 && of(p).feast==now(p)+160,"expired tastes reset, frenzy not extended");
        }
        try (var p = new Diner(t,"feast_cycle","acid_belch","shared_banquet","digestive_surge")) {
            t.assertTrue(GluttonyFood.duration(p,32)==10,"surge");
            p.wear(new ItemStack(GluttonyItems.SATCHEL.get()),SinSlots.RELIC);
            t.assertTrue(GluttonyFood.duration(p,32)==7 && GluttonyFood.duration(p,16)==6,"relic + surge");
            for (Item meal : meals) p.eat(p.level(),new ItemStack(meal));
            gain(p,120);
            t.assertTrue(of(p).feast==now(p)+200,"relic high taste timer");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="gluttony_fit")
    public static void shrinkWithoutPowerLoss(GameTestHelper t) {
        try (var p = new Diner(t,"feast_cycle")) {
            double speed = p.getAttributeValue(Attributes.MOVEMENT_SPEED);
            double mining = p.getAttributeValue(Attributes.BLOCK_BREAK_SPEED);
            refresh(p);
            t.assertTrue(p.getAttributeValue(Attributes.BLOCK_BREAK_SPEED)==mining,"no mass, no mining bonus");
            gain(p,100);
            refresh(p);
            t.assertTrue(p.getAttributeValue(Attributes.MOVEMENT_SPEED)>speed*1.4,"faster than old speed cap");
            t.assertTrue(Math.abs(p.getAttributeValue(Attributes.BLOCK_BREAK_SPEED)-mining*1.4)<.001,"100 mass mining");
            double attack = SkillPower.attack(p);
            float target = targetScale(p);
            t.assertTrue(target>2 && Math.abs(p.getScale()-target)<.01 && attack>10,"open sky");
            p.setShiftKeyDown(true);
            refresh(p);
            t.assertTrue(p.getScale()==1 && SkillPower.attack(p)==attack && targetScale(p)==target,"sneaking");
            t.assertTrue(Math.abs(p.getAttributeValue(Attributes.BLOCK_BREAK_SPEED)-mining*1.4)<.001,"sneak mining");
            p.setShiftKeyDown(false);
            var roof = p.blockPosition().above(2);
            t.getLevel().setBlockAndUpdate(roof,Blocks.STONE.defaultBlockState());
            try {
                refresh(p);
                t.assertTrue(p.getScale()<=1.112 && !p.isInWall() && SkillPower.attack(p)==attack,"ceiling");
            } finally { t.getLevel().removeBlock(roof,false); }
            SinEngine.select(p,ENVY);
            t.assertTrue(p.getScale()==1 && p.getMaxHealth()==20 && mass(p)==0,"cleanup");
            t.assertTrue(p.getAttributeValue(Attributes.BLOCK_BREAK_SPEED)==mining && p.getAttributeValue(Attributes.MOVEMENT_SPEED)==speed,"cleanup speeds");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="gluttony_combat")
    public static void ventAndEclipse(GameTestHelper t) {
        try (var p = new Diner(t,"feast_cycle","acid_belch")) {
            gain(p,100);
            t.assertTrue(frenzy(p) && GluttonyFood.metabolism(p)==0,"feast");
            GluttonyCombat.prepare(p,"acid_belch").run();
            t.assertTrue(!frenzy(p) && mass(p)==100 && shield(p)==10 && !GluttonyCombat.pools(t.getLevel(),p.position(),8).isEmpty(),"perfect vent");
            GluttonyCombat.prepare(p,"acid_belch").run();
            t.assertTrue(mass(p)==80,"normal cost");
            gain(p,20);
            of(p).feast = now(p);
            GluttonyState.tick(p);
            t.assertTrue(mass(p)==75 && p.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"backlash");
            eclipse(p);
            shield(p,100);
            gain(p,-70);
            t.assertTrue(giant(p) && mass(p)==145 && shield(p)==48 && GluttonyFood.metabolism(p)==0,"giant locks");
            t.assertTrue(Math.abs(p.getAttributeValue(Attributes.BLOCK_BREAK_SPEED)-1.58)<.001,"giant mining cap");
            p.setShiftKeyDown(true);
            refresh(p);
            float giantScale = targetScale(p);
            of(p).eclipse = now(p);
            t.assertTrue(appliedScale(p)==1 && scale(p,true)==giantScale && giantScale>2.8f,"burst ignores compression");
            GluttonyState.tick(p);
            t.assertTrue(mass(p)==100 && shield(p)<=32,"return");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="gluttony_relic")
    public static void safeEating(GameTestHelper t) {
        try (var p = new Diner(t,"feast_cycle","titan_stomp","iron_stomach","unstoppable_mass")) {
            var bag = new ItemStack(GluttonyItems.SATCHEL.get());
            bag.set(GluttonyItems.AUTO.get(),true);
            p.wear(bag,SinSlots.RELIC);
            t.assertTrue(cap(p)==120 && GluttonyFood.duration(p,32)==12,"relic");
            for (var item : new Item[]{Items.CHICKEN,Items.ROTTEN_FLESH,Items.PUFFERFISH,Items.POISONOUS_POTATO,Items.SPIDER_EYE,Items.CHORUS_FRUIT})
                t.assertTrue(!GluttonyFood.safe(p,new ItemStack(item)),"unsafe "+item);
            p.getInventory().setItem(0,new ItemStack(Items.CHICKEN));
            p.getInventory().setItem(1,new ItemStack(Items.BREAD));
            p.getFoodData().setFoodLevel(12);
            p.addEffect(new MobEffectInstance(MobEffects.POISON,100));
            GluttonyFood.autoEat(p);
            t.assertTrue(p.getFoodData().getFoodLevel()==17 && !p.hasEffect(MobEffects.POISON) && shield(p)==5,"safe + purge");
            gain(p,120);
            t.assertTrue(of(p).feast==now(p)+160 && reduction(p)>.2 && guard(p,5)==0,"ward");
            var enemy = EntityType.HUSK.create(t.getLevel());
            var arrow = new Arrow(t.getLevel(),enemy,new ItemStack(Items.ARROW),null);
            arrow.setPos(p.position().add(0,1,1));
            arrow.setDeltaMovement(0,0,-1);
            t.getLevel().addFreshEntity(arrow);
            t.assertTrue(GluttonyCombat.swallow(p,4.5,1)==1 && arrow.isRemoved(),"projectile");
        }
        t.succeed();
    }
    @GameTest(template=EMPTY, batch="gluttony_path")
    public static void sanctumAndCross(GameTestHelper t) {
        try (var p = new Diner(t,"feast_cycle","devour_bite")) {
            var commands = p.server.getCommands();
            var source = p.createCommandSourceStack().withPermission(2);
            commands.performPrefixedCommand(source,"sincrown boss clear gluttony sanctum");
            var data = p.getData(SinData.PLAYER);
            t.assertTrue(data.gluttonyCleared() && data.mastered() && data.rank(GLUTTONY)==4 && SkillTrees.get(GLUTTONY).size()==12,"gift");
            var json = SinData.CODEC.encodeStart(JsonOps.INSTANCE,data).getOrThrow().getAsJsonObject();
            json.remove("gluttony_cleared");
            t.assertTrue(!SinData.CODEC.parse(JsonOps.INSTANCE,json).getOrThrow().gluttonyCleared(),"old save");
            SinEngine.select(p,ENVY);
            SinEngine.karma(p,ENVY,1100,false);
            SinEngine.update(p,d -> d.defeatEnvy().update(ENVY,d.paths().get(ENVY).grantMimicry(4)));
            t.assertTrue(SinEngine.equip(p,1,GLUTTONY,"devour_bite") && !awake(p) && targetScale(p)==1.25f,"cross");
            p.wear(new ItemStack(GluttonyItems.MARK.get()),SinSlots.MARK);
            p.getFoodData().setFoodLevel(20);
            t.assertTrue(p.canEat(false),"mark");
            p.eat(p.level(),new ItemStack(Items.APPLE));
            t.assertTrue(shield(p)>0 && mass(p)==0 && variety(p)==0 && p.getAttributeValue(Attributes.SCALE)==1,"mark ward only");
            var msg = new GluttonyHudPayload(145,145,8,3.2f,1,5,9,12,false);
            var buf = Unpooled.buffer();
            try {
                GluttonyHudPayload.CODEC.encode(buf,msg);
                t.assertTrue(GluttonyHudPayload.CODEC.decode(buf).equals(msg) && PlayerStatsHudPayload.Field.values().length<=63,"protocol");
            } finally { buf.release(); }
        }
        t.succeed();
    }
}
