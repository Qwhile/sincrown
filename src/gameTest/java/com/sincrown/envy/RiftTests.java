package com.sincrown.envy;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import com.sincrown.data.SinWorldData;
import com.sincrown.rift.MirrorPortal;
import com.sincrown.rift.MirrorRift;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class RiftTests {
    @GameTest(template="bastion/mobs/empty")
    public static void worldgen(GameTestHelper t) throws IOException {
        // GameTestServer constructs a flat preset with no datapack dimensions.
        var level=t.getLevel();
        var access=level.registryAccess();
        try (var reader=level.getServer().getResourceManager().openAsReader(SinCrown.id("dimension/mirror_rift.json"))) {
            var stem=LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE,access),JsonParser.parseReader(reader)).getOrThrow();
            var biome=stem.generator().getBiomeSource().possibleBiomes().iterator().next();
            t.assertTrue(stem.type().value().effectsLocation().equals(SinCrown.id("mirror_rift")),"dimension effects");
            var list=biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
            for (var type : List.of(MirrorMob.STALKER.get(),MirrorMob.SENTINEL.get()))
                t.assertTrue(list.stream().anyMatch(spawn->spawn.type==type) && SpawnPlacements.hasPlacement(type),
                        "biome spawn "+type);
            for (String id:List.of("mirror_watchtower","mirror_sanctum")) {
                var key=SinCrown.id(id);
                var structure=access.registryOrThrow(Registries.STRUCTURE).get(key);
                var set=access.registryOrThrow(Registries.STRUCTURE_SET).get(key);
                t.assertTrue(structure.biomes().contains(biome) && set.structures().getFirst().structure().value()==structure,
                        "unreachable "+id);
                var template=level.getStructureManager().get(key).orElseThrow();
                boolean tower=id.endsWith("watchtower");
                var blocks=template.filterBlocks(BlockPos.ZERO,new StructurePlaceSettings(),
                        tower ? Blocks.CHEST : MirrorRift.ALTAR.get());
                t.assertTrue(blocks.size()==1,"missing focal block "+id);
                if (!tower) continue;
                var table=level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                        Registries.LOOT_TABLE, net.minecraft.resources.ResourceLocation.parse(blocks.getFirst().nbt().getString("LootTable"))));
                var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,BlockPos.ZERO.getCenter())
                        .create(LootContextParamSets.CHEST);
                for (int seed=1;seed<=12;seed++) {
                    var loot=table.getRandomItems(params,seed);
                    t.assertTrue(loot.stream().filter(item->item.is(MirrorRift.CORE.get())).mapToInt(ItemStack::getCount).sum()==1
                            && loot.size()>2,"missing guaranteed core or supplies");
                }
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="rift_portal")
    public static void frame(GameTestHelper t) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"GateTest"));
        var base=t.absolutePos(new BlockPos(1,9,1));
        var hand=InteractionHand.MAIN_HAND;
        for (var dir:List.of(Direction.EAST,Direction.SOUTH)) {
            var start=dir==Direction.EAST ? base : base.east(6);
            p.setPos(start.getCenter());
            for (int u=-1;u<=2;u++) for (int v=-1;v<=3;v++)
                if ((u==-1||u==2)^(v==-1||v==3)) l.setBlockAndUpdate(start.relative(dir,u).above(v),MirrorRift.STONE.get().defaultBlockState());
            t.assertTrue(!MirrorPortal.ignite(p,start.below(),hand),"missing key");
            p.setItemInHand(hand,new ItemStack(MirrorRift.KEY.get()));
            l.setBlockAndUpdate(start.above(),Blocks.STONE.defaultBlockState());
            t.assertTrue(!MirrorPortal.ignite(p,start.below(),hand),"obstruction");
            l.removeBlock(start.above(),false);
            t.assertTrue(MirrorPortal.ignite(p,start.below(),hand) && l.getBlockState(start.relative(dir).above(2)).is(MirrorRift.PORTAL),"gate axis "+dir);
            l.removeBlock(start.below(),false);
            p.setItemInHand(hand,ItemStack.EMPTY);
        }
        t.runAfterDelay(6,()->{
            try {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    t.assertTrue(!l.getBlockState(pos).is(MirrorRift.PORTAL),"incomplete gate survived");
            } finally {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    if(l.getBlockState(pos).is(MirrorRift.STONE))l.removeBlock(pos,false);
                p.discard();
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="rift_guard")
    public static void shield(GameTestHelper t) {
        var l=t.getLevel();
        var world=SinWorldData.get(l.getServer());
        int old=world.tier();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"ShieldTest"));
        var mob=MirrorMob.SENTINEL.get().create(l);
        var other=MirrorMob.STALKER.get().create(l);
        var origin=t.absolutePos(new BlockPos(0,8,0)).getBottomCenter();
        mob.setPos(origin);
        mob.setYRot(0);
        other.setPos(origin.add(2,0,0));
        var nearby=new AABB(mob.blockPosition()).inflate(4);
        try {
            world.setTier(1);
            mob.scale(l);other.scale(l);
            mob.setHealth(57.5f);
            world.setTier(6);
            mob.scale(l);other.scale(l);
            t.assertTrue(mob.getMaxHealth()>80 && mob.getHealth()==mob.getMaxHealth()/2 && other.getMaxHealth()>40,"live scaling");
            p.setPos(origin.add(0,0,3));
            var arrow=new Arrow(l,p,new ItemStack(Items.ARROW),null);
            arrow.setPos(origin.add(0,1,1));
            arrow.shoot(0,0,-1,2,0);
            var impact=new ProjectileImpactEvent(arrow,new EntityHitResult(mob));
            MirrorSentinel.parry(impact);
            t.assertTrue(impact.isCanceled() && arrow.getOwner()==mob && arrow.getDeltaMovement().z>0,"frontal parry");
            var second=new ProjectileImpactEvent(arrow,new EntityHitResult(mob));
            MirrorSentinel.parry(second);
            t.assertTrue(!second.isCanceled(),"recursive reflection");
            float start=mob.getHealth();
            mob.hurt(p.damageSources().playerAttack(p),10);
            float front=start-mob.getHealth();
            mob.invulnerableTime=0;
            p.setPos(origin.add(0,0,-3));
            mob.hurt(p.damageSources().playerAttack(p),10);
            t.assertTrue(front>0 && start-mob.getHealth()>front*4,"flanking");
            for (var enemy:List.of(mob,other)) {
                enemy.invulnerableTime=0;
                enemy.hurt(p.damageSources().playerAttack(p),500);
                var item=enemy==mob?MirrorRift.PLATE.get():MirrorRift.SHARD.get();
                t.assertTrue(!l.getEntitiesOfClass(ItemEntity.class,nearby,e->e.getItem().is(item)).isEmpty(),"drop "+item);
            }
            var smithing=new SmithingRecipeInput(new ItemStack(MirrorRift.SHARD.get()),new ItemStack(Items.DIAMOND_SWORD),
                    new ItemStack(Items.AMETHYST_SHARD));
            t.assertTrue(l.getRecipeManager().getRecipeFor(RecipeType.SMITHING,smithing,l).isPresent(),"native shard forging");
        } finally {
            world.setTier(old);
            p.discard();mob.discard();other.discard();
            l.getEntitiesOfClass(ItemEntity.class,nearby).forEach(Entity::discard);
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="rift_mimic")
    public static void counter(GameTestHelper t) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"MimicTest"));
        var mob=MirrorMob.STALKER.get().create(l);
        var origin=t.absolutePos(new BlockPos(0,8,0));
        var area=new AABB(origin).inflate(12);
        for (var pos:BlockPos.betweenClosed(origin.offset(-1,-1,-1),origin.offset(7,-1,1)))
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        p.setPos(origin.getBottomCenter());
        mob.setPos(origin.east(6).getBottomCenter());
        l.addNewPlayer(p);
        l.addFreshEntity(mob);
        mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        p.setSprinting(true);
        mob.hurt(p.damageSources().playerAttack(p),1);
        p.setSprinting(false);
        var shot=new Arrow(l,p,new ItemStack(Items.ARROW),null);
        shot.shoot(0,1,0,1,0);
        l.addFreshEntity(shot);
        shot.discard();
        try {
            // The empty template fits in one chunk; the six-block firing lane may
            // extend outside its ticking area. Drive the mob on the server thread.
            for (int i=0;i<12;i++) l.tickNonPassenger(mob);
            var counter=l.getEntitiesOfClass(Arrow.class,area,a->a.getOwner()==mob);
            t.assertTrue(counter.size()==1 && counter.getFirst().getDeltaMovement().x<0,"did not copy latest shot");
            counter.forEach(Entity::discard);
            p.setSprinting(true);
            mob.hurt(p.damageSources().playerAttack(p),1);
            p.setSprinting(false);
            for (int i=0;i<56;i++) l.tickNonPassenger(mob);
            t.assertTrue(mob.getX()<origin.getX()+5 && l.getEntitiesOfClass(Arrow.class,area).isEmpty(),
                    "did not copy sprint after recovery: "+mob.position()+" from "+origin);
        } finally {
            l.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED);
            mob.discard();
            for (var pos:BlockPos.betweenClosed(origin.offset(-1,-1,-1),origin.offset(7,-1,1))) l.removeBlock(pos,false);
        }
        t.succeed();
    }
}
