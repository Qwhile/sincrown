package com.sincrown.banquet;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import com.sincrown.greed.GreedVault;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.minecraft.world.effect.MobEffects;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class BanquetTests {
    @GameTest(template="bastion/mobs/empty")
    public static void worldgen(GameTestHelper t) throws IOException {
        // GameTestServer constructs a flat preset with no datapack dimensions.
        var level=t.getLevel();
        var access=level.registryAccess();
        try (var reader=level.getServer().getResourceManager().openAsReader(SinCrown.id("dimension/rot_banquet.json"))) {
            var stem=LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE,access),JsonParser.parseReader(reader)).getOrThrow();
            var biome=stem.generator().getBiomeSource().possibleBiomes().iterator().next();
            t.assertTrue(stem.type().value().effectsLocation().equals(SinCrown.id("rot_banquet")),"dimension effects");
            t.assertTrue(biome.is(SinCrown.id("rot_banquet")), "biome key");
            var list=biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
            for (var type : List.of(BanquetMob.GRUB.get(),BanquetMob.ATTENDANT.get()))
                t.assertTrue(list.stream().anyMatch(spawn->spawn.type==type) && SpawnPlacements.hasPlacement(type),
                        "biome spawn "+type);
            for (String id:List.of("banquet_cellar","star_feast_sanctum")) {
                var key=SinCrown.id(id);
                var structure=access.registryOrThrow(Registries.STRUCTURE).get(key);
                var set=access.registryOrThrow(Registries.STRUCTURE_SET).get(key);
                t.assertTrue(structure.biomes().contains(biome) && set.structures().getFirst().structure().value()==structure,
                        "unreachable "+id);
                var template=level.getStructureManager().get(key).orElseThrow();
                boolean tower=id.equals("banquet_cellar");
                var blocks=template.filterBlocks(BlockPos.ZERO,new StructurePlaceSettings(),
                        tower ? Blocks.CHEST : RotBanquet.ALTAR.get());
                t.assertTrue(blocks.size()==1,"missing focal block "+id);
                t.assertTrue(blocks.getFirst().pos().getY()==(tower ? 29 : 5),"wayfinding height "+id);
                if (!tower) continue;
                var table=level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                        Registries.LOOT_TABLE, net.minecraft.resources.ResourceLocation.parse(blocks.getFirst().nbt().getString("LootTable"))));
                var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,BlockPos.ZERO.getCenter())
                        .create(LootContextParamSets.CHEST);
                for (int seed=1;seed<=12;seed++) {
                    var loot=table.getRandomItems(params,seed);
                    t.assertTrue(loot.stream().filter(item->item.is(RotBanquet.SEAL.get())).mapToInt(ItemStack::getCount).sum()==1
                            && loot.size()>2,"missing guaranteed seal or supplies");
                }
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="banquet_portal")
    public static void frame(GameTestHelper t) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"GateTest"));
        var home=net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.NETHER,new BlockPos(7,64,9));
        p.setData(BanquetPortal.RETURN,home);
        t.assertTrue(p.getExistingData(BanquetPortal.RETURN).orElseThrow().equals(home),"return point");
        p.removeData(BanquetPortal.RETURN);
        t.assertTrue(p.getExistingData(BanquetPortal.RETURN).isEmpty(),"return point should be consumed");
        var base=t.absolutePos(new BlockPos(1,9,1));
        var hand=InteractionHand.MAIN_HAND;
        for (var dir:List.of(Direction.EAST,Direction.SOUTH)) {
            var start=dir==Direction.EAST ? base : base.east(6);
            p.setPos(start.getCenter());
            for (int u=-1;u<=2;u++) for (int v=-1;v<=3;v++)
                if ((u==-1||u==2)^(v==-1||v==3)) l.setBlockAndUpdate(start.relative(dir,u).above(v),RotBanquet.FRAME.get().defaultBlockState());
            t.assertTrue(!BanquetPortal.ignite(p,start.below(),hand),"missing key");
            p.setItemInHand(hand,new ItemStack(RotBanquet.KEY.get()));
            l.setBlockAndUpdate(start.above(),Blocks.STONE.defaultBlockState());
            t.assertTrue(!BanquetPortal.ignite(p,start.below(),hand),"obstruction");
            l.removeBlock(start.above(),false);
            t.assertTrue(BanquetPortal.ignite(p,start.below(),hand) && l.getBlockState(start.relative(dir).above(2)).is(RotBanquet.PORTAL),"gate axis "+dir);
            t.assertTrue(l.getBlockState(start).getValue(BlockStateProperties.HORIZONTAL_AXIS)==dir.getAxis(),"pane rotated");
            l.removeBlock(start.below(),false);
            p.setItemInHand(hand,ItemStack.EMPTY);
        }
        t.runAfterDelay(6,()->{
            try {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    t.assertTrue(!l.getBlockState(pos).is(RotBanquet.PORTAL),"incomplete gate survived");
            } finally {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    if(l.getBlockState(pos).is(RotBanquet.FRAME))l.removeBlock(pos,false);
                p.discard();
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="banquet_altar")
    public static void threeSeals(GameTestHelper t) {
        var l = t.getLevel();
        var p = new FakePlayer(l, new GameProfile(UUID.randomUUID(), "SealTest"));
        var pos = t.absolutePos(new BlockPos(1,8,1));
        p.setPos(pos.south().getBottomCenter());
        try {
            l.setBlockAndUpdate(pos, RotBanquet.ALTAR.get().defaultBlockState());
            var seals = new ItemStack(RotBanquet.SEAL.get(), 2);
            p.getInventory().setItem(0, seals);
            t.assertTrue(!RotBanquet.offering(seals), "two seals accepted");
            seals.grow(1);
            t.assertTrue(RotBanquet.offering(seals) && seals.getCount()==3 && !RotBanquet.offering(new ItemStack(Items.GOLD_INGOT,3)),
                    "require three seals in the interacting hand");
            t.assertTrue(!RotBanquet.summon(p, pos, InteractionHand.MAIN_HAND)
                    && seals.getCount()==3, "wrong dimension consumed seals");
            t.assertTrue(GreedVault.price(seals)==120 && GreedVault.price(new ItemStack(RotBanquet.CHITIN.get()))==36
                    && GreedVault.price(new ItemStack(RotBanquet.INGOT.get()))==40, "Banquet valuations");
        } finally { l.removeBlock(pos, false); p.discard(); }
        t.succeed();
    }

    private static <T extends Mob> T mob(GameTestHelper t, EntityType<T> type, int dx, int dz) {
        var m=type.create(t.getLevel());
        m.setNoAi(true); m.setNoGravity(true); m.setPersistenceRequired();
        m.setPos(t.absolutePos(new BlockPos(1+dx,10,1+dz)).getBottomCenter());
        t.getLevel().addFreshEntity(m);
        return m;
    }

    private static final class Defender extends FakePlayer {
        Defender(ServerLevel level) { super(level,new GameProfile(UUID.randomUUID(),"AnvilGuard")); }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
    }

    @GameTest(template="bastion/mobs/empty", batch="banquet_counter")
    public static void counter(GameTestHelper t) {
        var level=t.getLevel();
        var p=new Defender(level);
        var m=mob(t,BanquetMob.ATTENDANT.get(),0,0);
        try {
            p.setPos(m.position().add(0,0,2));
            m.fight(level,p);
            p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.SHIELD));
            p.startUsingItem(InteractionHand.MAIN_HAND);
            NeoForge.EVENT_BUS.post(new LivingShieldBlockEvent(p,new DamageContainer(m.damageSources().mobAttack(m),6),true));
            float before=m.getHealth();
            m.hurt(m.damageSources().magic(),10);
            t.assertTrue(m.choked() && m.innateFeast().scale()==1 && Math.abs(before-m.getHealth()-15)<.001,"shield choke x1.5");
        } finally { m.discard(); p.discard(); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty", batch="banquet_skills")
    public static void countersAndAcid(GameTestHelper t) {
        var l=t.getLevel();
        for (var path : List.of(SinType.GLUTTONY,SinType.WRATH,SinType.GREED)) {
            var p=new Defender(l);
            var m=mob(t,BanquetMob.ATTENDANT.get(),0,0);
            var grub=mob(t,BanquetMob.GRUB.get(),1,0);
            try {
                p.setPos(m.position().add(0,0,2));
                SinEngine.select(p,path);
                SinEngine.karma(p,path,1100,false);
                String keys=switch (path) {
                    case GLUTTONY -> "gluttony_awakening feast_cycle titan_stomp";
                    case WRATH -> "wrath_awakening blood_furnace crimson_roar";
                    default -> "greed_awakening treasure_sense hoard_vortex";
                };
                for (var id:keys.split(" ")) t.assertTrue(SinEngine.unlock(p,path,id),id);
                m.fight(l,p);
                if (path!=SinType.WRATH) {
                    for (int i=0;i<14;i++) grub.fight(l,p);
                    t.assertTrue(AmberAcid.intercept(p,12)==0,"acid fired before wind-up");
                    grub.fight(l,p);
                    t.assertTrue(AmberAcid.intercept(p,12)==1,"missing acid");
                    AmberAcid.fire(l,grub,p,6);
                }
                t.assertTrue(SinEngine.cast(p,path==SinType.GLUTTONY ? 2 : 3),"cast "+path);
                if (path==SinType.GREED) NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.EntityTickEvent.Post(p));
                else t.assertTrue(m.choked(),"counter "+path);
                t.assertTrue(AmberAcid.intercept(p,12)==0,"acid not intercepted: "+path);
                if (path==SinType.GLUTTONY) t.assertTrue(com.sincrown.gluttony.GluttonyState.shield(p)>0,"swallow reward");
            } finally { m.discard(); grub.discard(); p.discard(); }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="banquet_spit",timeoutTicks=130)
    public static void spit(GameTestHelper t) {
        var l=t.getLevel();
        var grub=mob(t,BanquetMob.GRUB.get(),0,0);
        var prey=mob(t,EntityType.RAVAGER,0,3);
        var floor=prey.blockPosition().below();
        for (var pos:BlockPos.betweenClosed(floor.offset(-2,0,-2),floor.offset(2,0,2)))
            l.setBlockAndUpdate(pos,Blocks.BASALT.defaultBlockState());
        grub.setHealth(20);
        for (int k=0;k<14;k++) grub.fight(l,prey);
        t.assertTrue(grub.getHealth()==20,"premature release");
        grub.fight(l,prey);
        t.assertTrue(grub.getHealth()==18,"current HP or scaling");
        t.runAfterDelay(18,()->t.assertTrue(prey.getHealth()<prey.getMaxHealth()
                && prey.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"acid projectile or pool"));
        // Check the hazard itself, independently of the debuff's lingering duration.
        t.runAfterDelay(77,()->prey.removeEffect(MobEffects.MOVEMENT_SLOWDOWN));
        t.runAfterDelay(79,()->t.assertTrue(prey.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"pool expired early"));
        t.runAfterDelay(90,()->prey.removeEffect(MobEffects.MOVEMENT_SLOWDOWN));
        t.runAfterDelay(93,()->{
            try {
                t.assertTrue(!prey.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"pool did not expire");
            } finally {
                grub.discard(); prey.discard();
                for (var pos:BlockPos.betweenClosed(floor.offset(-2,0,-2),floor.offset(2,0,2))) l.removeBlock(pos,false);
            }
            t.succeed();
        });
    }

}
