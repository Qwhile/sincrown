package com.sincrown.fissure;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import com.sincrown.data.SinWorldData;
import com.sincrown.greed.GreedVault;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffects;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
public final class FissureTests {
    @GameTest(template="bastion/mobs/empty")
    public static void worldgen(GameTestHelper t) throws IOException {
        // GameTestServer constructs a flat preset with no datapack dimensions.
        var level=t.getLevel();
        var access=level.registryAccess();
        try (var reader=level.getServer().getResourceManager().openAsReader(SinCrown.id("dimension/cinder_fissure.json"))) {
            var stem=LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE,access),JsonParser.parseReader(reader)).getOrThrow();
            var biome=stem.generator().getBiomeSource().possibleBiomes().iterator().next();
            t.assertTrue(stem.type().value().effectsLocation().equals(SinCrown.id("cinder_fissure")),"dimension effects");
            t.assertTrue(biome.is(SinCrown.id("cinder_fissure")), "biome key");
            var list=biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
            for (var type : List.of(FissureMob.LEECH.get(),FissureMob.MAW.get()))
                t.assertTrue(list.stream().anyMatch(spawn->spawn.type==type) && SpawnPlacements.hasPlacement(type),
                        "biome spawn "+type);
            for (String id:List.of("slag_bastion","anvil_sanctum")) {
                var key=SinCrown.id(id);
                var structure=access.registryOrThrow(Registries.STRUCTURE).get(key);
                var set=access.registryOrThrow(Registries.STRUCTURE_SET).get(key);
                t.assertTrue(structure.biomes().contains(biome) && set.structures().getFirst().structure().value()==structure,
                        "unreachable "+id);
                var template=level.getStructureManager().get(key).orElseThrow();
                boolean tower=id.equals("slag_bastion");
                var blocks=template.filterBlocks(BlockPos.ZERO,new StructurePlaceSettings(),
                        tower ? Blocks.CHEST : CinderFissure.ALTAR.get());
                t.assertTrue(blocks.size()==1,"missing focal block "+id);
                if (!tower) continue;
                var table=level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                        Registries.LOOT_TABLE, net.minecraft.resources.ResourceLocation.parse(blocks.getFirst().nbt().getString("LootTable"))));
                var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,BlockPos.ZERO.getCenter())
                        .create(LootContextParamSets.CHEST);
                for (int seed=1;seed<=12;seed++) {
                    var loot=table.getRandomItems(params,seed);
                    t.assertTrue(loot.stream().filter(item->item.is(CinderFissure.SEAL.get())).mapToInt(ItemStack::getCount).sum()==1
                            && loot.size()>2,"missing guaranteed seal or supplies");
                }
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="fissure_portal")
    public static void frame(GameTestHelper t) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"GateTest"));
        var base=t.absolutePos(new BlockPos(1,9,1));
        var hand=InteractionHand.MAIN_HAND;
        for (var dir:List.of(Direction.EAST,Direction.SOUTH)) {
            var start=dir==Direction.EAST ? base : base.east(6);
            p.setPos(start.getCenter());
            for (int u=-1;u<=2;u++) for (int v=-1;v<=3;v++)
                if ((u==-1||u==2)^(v==-1||v==3)) l.setBlockAndUpdate(start.relative(dir,u).above(v),CinderFissure.FRAME.get().defaultBlockState());
            t.assertTrue(!CinderPortal.ignite(p,start.below(),hand),"missing key");
            p.setItemInHand(hand,new ItemStack(CinderFissure.KEY.get()));
            l.setBlockAndUpdate(start.above(),Blocks.STONE.defaultBlockState());
            t.assertTrue(!CinderPortal.ignite(p,start.below(),hand),"obstruction");
            l.removeBlock(start.above(),false);
            t.assertTrue(CinderPortal.ignite(p,start.below(),hand) && l.getBlockState(start.relative(dir).above(2)).is(CinderFissure.PORTAL),"gate axis "+dir);
            t.assertTrue(l.getBlockState(start).getValue(BlockStateProperties.HORIZONTAL_AXIS)==dir.getAxis(),"pane rotated");
            l.removeBlock(start.below(),false);
            p.setItemInHand(hand,ItemStack.EMPTY);
        }
        t.runAfterDelay(6,()->{
            try {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    t.assertTrue(!l.getBlockState(pos).is(CinderFissure.PORTAL),"incomplete gate survived");
            } finally {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    if(l.getBlockState(pos).is(CinderFissure.FRAME))l.removeBlock(pos,false);
                p.discard();
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="fissure_altar")
    public static void threeSeals(GameTestHelper t) {
        var l = t.getLevel();
        var p = new FakePlayer(l, new GameProfile(UUID.randomUUID(), "SealTest"));
        var pos = t.absolutePos(new BlockPos(1,8,1));
        p.setPos(pos.south().getBottomCenter());
        try {
            l.setBlockAndUpdate(pos, CinderFissure.ALTAR.get().defaultBlockState());
            var seals = new ItemStack(CinderFissure.SEAL.get(), 2);
            p.getInventory().setItem(0, seals);
            t.assertTrue(!CinderFissure.offering(seals), "two seals accepted");
            seals.grow(1);
            t.assertTrue(CinderFissure.offering(seals) && seals.getCount()==3 && !CinderFissure.offering(new ItemStack(Items.GOLD_INGOT,3)),
                    "require three seals in the interacting hand");
            t.assertTrue(!CinderFissure.summon(p, pos, InteractionHand.MAIN_HAND)
                    && seals.getCount()==3, "wrong dimension consumed seals");
            t.assertTrue(GreedVault.price(seals)==120 && GreedVault.price(new ItemStack(CinderFissure.SLAG.get()))==36
                    && GreedVault.price(new ItemStack(CinderFissure.INGOT.get()))==40, "Fissure valuations");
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

    @GameTest(template="bastion/mobs/empty",batch="fissure_spit",timeoutTicks=130)
    public static void spit(GameTestHelper t) {
        var l=t.getLevel();
        var leech=mob(t,FissureMob.LEECH.get(),0,0);
        var prey=mob(t,EntityType.RAVAGER,0,3);
        var floor=prey.blockPosition().below();
        for (var pos:BlockPos.betweenClosed(floor.offset(-2,0,-2),floor.offset(2,0,2)))
            l.setBlockAndUpdate(pos,Blocks.BASALT.defaultBlockState());
        int interval=leech.interval(); float damage=leech.damage();
        leech.setHealth(20);
        for (int k=0;k<14;k++) leech.fight(l,prey);
        t.assertTrue(leech.getHealth()==20,"premature self burn");
        leech.fight(l,prey);
        t.assertTrue(leech.getHealth()==18 && leech.interval()<interval && leech.damage()>damage,"current HP or scaling");
        t.runAfterDelay(18,()->t.assertTrue(prey.getHealth()<prey.getMaxHealth() && prey.isOnFire()
                && prey.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"blood projectile or pool"));
        // Check the hazard itself, independently of the debuff's lingering duration.
        t.runAfterDelay(77,()->prey.removeEffect(MobEffects.MOVEMENT_SLOWDOWN));
        t.runAfterDelay(79,()->t.assertTrue(prey.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"pool expired early"));
        t.runAfterDelay(90,()->prey.removeEffect(MobEffects.MOVEMENT_SLOWDOWN));
        t.runAfterDelay(93,()->{
            try {
                t.assertTrue(!prey.hasEffect(MobEffects.MOVEMENT_SLOWDOWN),"pool did not expire");
            } finally {
                leech.discard(); prey.discard();
                for (var pos:BlockPos.betweenClosed(floor.offset(-2,0,-2),floor.offset(2,0,2))) l.removeBlock(pos,false);
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="fissure_rupture")
    public static void rupture(GameTestHelper t) {
        // The helper adds (1,1); anchor on the structure block, whose chunk GameTest forces.
        var leech=mob(t,FissureMob.LEECH.get(),-1,-1);
        int dx = (leech.getBlockX() & 15) < 8 ? 1 : -1;
        int dz = (leech.getBlockZ() & 15) < 8 ? 1 : -1;
        var near=mob(t,EntityType.RAVAGER,-1,2*dz-1);
        var far=mob(t,EntityType.RAVAGER,2*dx-1,-1);
        leech.hurt(leech.damageSources().magic(),200);
        t.runAfterDelay(8,()->{
            t.assertTrue(near.getHealth()==100,"burst too early");
            far.setPos(leech.position().add(4*dx,0,0));
        });
        t.runAfterDelay(14,()->{
            try { t.assertTrue(near.getHealth()<100 && far.getHealth()==100,"rupture range or timing: "
                    +near.getHealth()+"/"+far.getHealth()+", death ticks "+leech.deathTime); }
            finally { leech.discard();near.discard();far.discard(); }
            t.succeed();
        });
    }

    private static final class Defender extends FakePlayer {
        Defender(ServerLevel level) { super(level,new GameProfile(UUID.randomUUID(),"AnvilGuard")); }
        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }
        void receive(DamageSource source) {
            var damage=new DamageContainer(source,4);
            damageContainers.push(damage);
            try {
                if (!CommonHooks.onEntityIncomingDamage(this,damage)) actuallyHurt(source,damage.getNewDamage());
            } finally { damageContainers.pop(); }
        }
    }

    @GameTest(template="bastion/mobs/empty",batch="fissure_shield")
    public static void shield(GameTestHelper t) {
        var l=t.getLevel(); var m=mob(t,FissureMob.MAW.get(),0,0);
        var p=new Defender(l);
        p.setPos(m.position().add(0,0,2));
        m.setHealth(30);
        m.hurt(m.damageSources().magic(),10);
        t.assertTrue(Math.abs(m.getHealth()-23)<.001,"30 percent final guard: "+m.getHealth());
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.SHIELD));
        p.startUsingItem(InteractionHand.MAIN_HAND);
        NeoForge.EVENT_BUS.post(new LivingShieldBlockEvent(p,new DamageContainer(m.damageSources().mobAttack(m),6),true));
        m.invulnerableTime=0;
        m.hurt(m.damageSources().magic(),10);
        t.assertTrue(m.locked() && Math.abs(m.getHealth()-8)<.001,"blocked jaw vulnerability");
        t.runAfterDelay(38,()->t.assertTrue(m.locked(),"early recovery"));
        t.runAfterDelay(42,()->{
            try { t.assertTrue(m.feral() && !m.locked(),"jaw did not recover"); }
            finally { p.discard();m.discard(); }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="fissure_counter")
    public static void counter(GameTestHelper t) {
        var l=t.getLevel(); var m=mob(t,FissureMob.MAW.get(),0,0);
        var p=new Defender(l);
        try {
            p.setPos(m.position().add(0,0,2));
            SinEngine.select(p,SinType.WRATH);SinEngine.karma(p,SinType.WRATH,300,false);
            for (var id:List.of("wrath_awakening","blood_furnace","crimson_roar"))
                t.assertTrue(SinEngine.unlock(p,SinType.WRATH,id),id);
            m.setHealth(30);
            t.assertTrue(SinEngine.cast(p,3),"roar");
            p.receive(m.damageSources().mobAttack(m));
            t.assertTrue(m.locked() && m.getHealth()<30,"anvil failed to interrupt");
        } finally { m.discard();p.discard(); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="fissure_pounce")
    public static void combo(GameTestHelper t) {
        var l=t.getLevel();var m=mob(t,FissureMob.MAW.get(),0,0);
        var target=mob(t,EntityType.RAVAGER,0,2);
        var world=SinWorldData.get(l.getServer()); int tier=world.tier();
        try {
            m.setHealth(65);
            world.setTier(6);m.scale(l);
            t.assertTrue(m.getMaxHealth()>90 && m.getHealth()==m.getMaxHealth()/2 && m.damage()>10,"tier ratio");
            double speed=m.getAttributeValue(Attributes.MOVEMENT_SPEED);
            for (int k=0;k<36;k++) {
                if (k%12==0) target.invulnerableTime=0;
                m.fight(l,target);
                if (k<35) t.assertTrue(!m.locked() && m.getAttributeValue(Attributes.MOVEMENT_SPEED)>speed,"early lock or speed");
            }
            var hp=target.getHealth();target.heal(4);
            t.assertTrue(m.locked() && hp<80 && target.getHealth()==hp+2,"triple bite or bleed: "+hp);
        } finally { world.setTier(tier);m.discard();target.discard(); }
        t.succeed();
    }
}
