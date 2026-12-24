package com.sincrown.treasury;

import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;
import com.sincrown.SinCrown;
import com.sincrown.data.SinWorldData;
import com.sincrown.greed.GreedVault;
import com.sincrown.greed.GreedState;
import com.sincrown.greed.GreedVaultMenu;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.projectile.SpectralArrow;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder
@PrefixGameTestTemplate(false)
public final class TreasuryTests {
    @GameTest(template="bastion/mobs/empty")
    public static void worldgen(GameTestHelper t) throws IOException {
        // GameTestServer constructs a flat preset with no datapack dimensions.
        var level=t.getLevel();
        var access=level.registryAccess();
        try (var reader=level.getServer().getResourceManager().openAsReader(SinCrown.id("dimension/sunken_treasury.json"))) {
            var stem=LevelStem.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE,access),JsonParser.parseReader(reader)).getOrThrow();
            var biome=stem.generator().getBiomeSource().possibleBiomes().iterator().next();
            t.assertTrue(stem.type().value().effectsLocation().equals(SinCrown.id("sunken_treasury")),"dimension effects");
            t.assertTrue(biome.is(SinCrown.id("sunken_treasury")), "biome key");
            var list=biome.value().getMobSettings().getMobs(MobCategory.MONSTER).unwrap();
            for (var type : List.of(TreasuryMob.TAXMAN.get(),TreasuryMob.WARDEN.get()))
                t.assertTrue(list.stream().anyMatch(spawn->spawn.type==type) && SpawnPlacements.hasPlacement(type),
                        "biome spawn "+type);
            for (String id:List.of("sealed_vault_tower","gilded_sanctum")) {
                var key=SinCrown.id(id);
                var structure=access.registryOrThrow(Registries.STRUCTURE).get(key);
                var set=access.registryOrThrow(Registries.STRUCTURE_SET).get(key);
                t.assertTrue(structure.biomes().contains(biome) && set.structures().getFirst().structure().value()==structure,
                        "unreachable "+id);
                var template=level.getStructureManager().get(key).orElseThrow();
                boolean tower=id.equals("sealed_vault_tower");
                var blocks=template.filterBlocks(BlockPos.ZERO,new StructurePlaceSettings(),
                        tower ? Blocks.CHEST : SunkenTreasury.ALTAR.get());
                t.assertTrue(blocks.size()==1,"missing focal block "+id);
                if (!tower) continue;
                var table=level.getServer().reloadableRegistries().getLootTable(net.minecraft.resources.ResourceKey.create(
                        Registries.LOOT_TABLE, net.minecraft.resources.ResourceLocation.parse(blocks.getFirst().nbt().getString("LootTable"))));
                var params=new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN,BlockPos.ZERO.getCenter())
                        .create(LootContextParamSets.CHEST);
                for (int seed=1;seed<=12;seed++) {
                    var loot=table.getRandomItems(params,seed);
                    t.assertTrue(loot.stream().filter(item->item.is(SunkenTreasury.SEAL.get())).mapToInt(ItemStack::getCount).sum()==1
                            && loot.size()>2,"missing guaranteed seal or supplies");
                }
            }
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="treasury_portal")
    public static void frame(GameTestHelper t) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"GateTest"));
        var base=t.absolutePos(new BlockPos(1,9,1));
        var hand=InteractionHand.MAIN_HAND;
        for (var dir:List.of(Direction.EAST,Direction.SOUTH)) {
            var start=dir==Direction.EAST ? base : base.east(6);
            p.setPos(start.getCenter());
            for (int u=-1;u<=2;u++) for (int v=-1;v<=3;v++)
                if ((u==-1||u==2)^(v==-1||v==3)) l.setBlockAndUpdate(start.relative(dir,u).above(v),SunkenTreasury.FRAME.get().defaultBlockState());
            t.assertTrue(!TreasuryPortal.ignite(p,start.below(),hand),"missing key");
            p.setItemInHand(hand,new ItemStack(SunkenTreasury.KEY.get()));
            l.setBlockAndUpdate(start.above(),Blocks.STONE.defaultBlockState());
            t.assertTrue(!TreasuryPortal.ignite(p,start.below(),hand),"obstruction");
            l.removeBlock(start.above(),false);
            t.assertTrue(TreasuryPortal.ignite(p,start.below(),hand) && l.getBlockState(start.relative(dir).above(2)).is(SunkenTreasury.PORTAL),"gate axis "+dir);
            t.assertTrue(l.getBlockState(start).getValue(BlockStateProperties.HORIZONTAL_AXIS)==dir.getAxis(),"pane rotated");
            l.removeBlock(start.below(),false);
            p.setItemInHand(hand,ItemStack.EMPTY);
        }
        t.runAfterDelay(6,()->{
            try {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    t.assertTrue(!l.getBlockState(pos).is(SunkenTreasury.PORTAL),"incomplete gate survived");
            } finally {
                for (var pos:BlockPos.betweenClosed(base.offset(-1,-1,-1),base.offset(6,3,2)))
                    if(l.getBlockState(pos).is(SunkenTreasury.FRAME))l.removeBlock(pos,false);
                p.discard();
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="treasury_altar")
    public static void threeSeals(GameTestHelper t) {
        var l = t.getLevel();
        var p = new FakePlayer(l, new GameProfile(UUID.randomUUID(), "SealTest"));
        var pos = t.absolutePos(new BlockPos(1,8,1));
        p.setPos(pos.south().getBottomCenter());
        try {
            l.setBlockAndUpdate(pos, SunkenTreasury.ALTAR.get().defaultBlockState());
            var seals = new ItemStack(SunkenTreasury.SEAL.get(), 2);
            p.getInventory().setItem(0, seals);
            t.assertTrue(!SunkenTreasury.offering(seals), "two seals accepted");
            seals.grow(1);
            t.assertTrue(SunkenTreasury.offering(seals) && !SunkenTreasury.offering(new ItemStack(Items.GOLD_INGOT,3)),
                    "require three seals in the interacting hand");
            t.assertTrue(!SunkenTreasury.summon(p, pos, InteractionHand.MAIN_HAND)
                    && seals.getCount()==3, "wrong dimension consumed seals");
            t.assertTrue(GreedVault.price(seals)==120 && GreedVault.price(new ItemStack(SunkenTreasury.LEDGER.get()))==36
                    && GreedVault.price(new ItemStack(SunkenTreasury.INGOT.get()))==40, "Treasury valuations");
        } finally { l.removeBlock(pos, false); p.discard(); }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="treasury_defense")
    public static void guard(GameTestHelper t) {
        var l=t.getLevel();
        var world=SinWorldData.get(l.getServer());
        int old=world.tier();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"VaultTest"));
        var guard=TreasuryMob.WARDEN.get().create(l);
        var tax=TreasuryMob.TAXMAN.get().create(l);
        var origin=t.absolutePos(new BlockPos(0,8,0)).getBottomCenter();
        guard.setPos(origin);
        guard.setYRot(0);
        tax.setPos(origin.add(2,0,0));
        var area=new AABB(guard.blockPosition()).inflate(5);
        try {
            world.setTier(1);
            guard.scale(l); tax.scale(l);
            t.assertTrue(guard.getMaxHealth()==135 && tax.getMaxHealth()==60 && guard.getArmorValue()==20
                    && tax.getArmorValue()==8, "base stats");
            guard.setHealth(67.5f);
            world.setTier(6);
            guard.scale(l); tax.scale(l);
            t.assertTrue(guard.getMaxHealth()>100 && guard.getHealth()==guard.getMaxHealth()/2 && tax.getMaxHealth()>46
                    && guard.getAttributeValue(Attributes.ATTACK_DAMAGE)>12 && tax.getAttributeValue(Attributes.ATTACK_DAMAGE)>7,"live scaling");
            p.setPos(origin.add(0,0,3));
            // Nearby batches may have left nuggets. Require exactly two new ones from the first break only.
            java.util.function.IntSupplier nuggets = () -> l.getEntitiesOfClass(ItemEntity.class,area).stream()
                    .filter(e -> e.getItem().is(Items.GOLD_NUGGET)).mapToInt(e -> e.getItem().getCount()).sum();
            int initial = nuggets.getAsInt();
            float start=guard.getHealth();
            guard.hurt(p.damageSources().playerAttack(p),12);
            float front=start-guard.getHealth();
            t.assertTrue(front>0 && front<3 && !guard.broken(),"shield lock");
            guard.invulnerableTime=0;
            p.setPos(origin.add(0,0,-3));
            guard.hurt(p.damageSources().playerAttack(p),12);
            t.assertTrue(guard.broken() && start-guard.getHealth()>front*5,"flank did not break lock");
            t.assertTrue(nuggets.getAsInt() == initial + 2,"first break must drop two nuggets");
            guard.fracture();
            t.assertTrue(nuggets.getAsInt() == initial + 2,"lock dropped repeatedly");
            for (var mob:List.of(guard,tax)) {
                mob.invulnerableTime=0;
                mob.hurt(p.damageSources().playerAttack(p),500);
                var item=mob==guard?SunkenTreasury.INGOT.get():SunkenTreasury.LEDGER.get();
                t.assertTrue(!l.getEntitiesOfClass(ItemEntity.class,area,e->e.getItem().is(item)).isEmpty(),"native drop "+item);
            }
        } finally {
            world.setTier(old);
            p.discard(); guard.discard(); tax.discard();
            l.getEntitiesOfClass(ItemEntity.class,area).forEach(Entity::discard);
        }
        t.succeed();
    }

    @GameTest(template="bastion/mobs/empty",batch="treasury_shell",timeoutTicks=100)
    public static void shell(GameTestHelper t) {
        var l=t.getLevel();
        var p=new FakePlayer(l,new GameProfile(UUID.randomUUID(),"ShellTest"));
        var guard=TreasuryMob.WARDEN.get().create(l);
        p.setPos(t.absolutePos(new BlockPos(1,8,1)).getBottomCenter());
        p.setYRot(0); p.setXRot(0);
        guard.setPos(p.position().add(0,0,3)); guard.setNoAi(true); guard.setNoGravity(true);
        guard.setYRot(180); guard.setPersistenceRequired();
        l.addFreshEntity(guard);
        SinEngine.select(p,SinType.GREED);
        SinEngine.karma(p,SinType.GREED,400,false);
        for (String skill:List.of("greed_awakening","treasure_sense","midas_touch"))
            t.assertTrue(SinEngine.unlock(p,SinType.GREED,skill),skill);
        t.assertTrue(SinEngine.cast(p,2) && guard.broken(),"Midas did not fracture");
        var area=guard.getBoundingBox().inflate(5);
        t.runAfterDelay(61,()->{
            try { t.assertTrue(!guard.broken(),"lock did not recover"); }
            finally {
                guard.discard();p.discard();
                l.getEntitiesOfClass(ItemEntity.class,area).forEach(Entity::discard);
            }
            t.succeed();
        });
    }

    @GameTest(template="bastion/mobs/empty",batch="treasury_tax",timeoutTicks=100)
    public static void tax(GameTestHelper t) {
        var level=t.getLevel();
        var p=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"Audit"),ClientInformation.createDefault());
        var wire=new Connection(PacketFlow.SERVERBOUND);
        var channel=new EmbeddedChannel(wire);
        p.connection=new ServerGamePacketListenerImpl(level.getServer(),wire,p,
                CommonListenerCookie.createInitial(p.getGameProfile(),false)) {
            @Override public void send(Packet<?> packet) {}
        };
        var tax=TreasuryMob.TAXMAN.get().create(level);
        var pos=t.absolutePos(new BlockPos(1,9,1));
        p.setPos(pos.getBottomCenter()); p.setNoGravity(true);
        tax.setPos(p.position().add(0,0,6)); tax.setNoGravity(true);
        tax.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        level.addNewPlayer(p);
        level.addFreshEntity(tax);
        try {
            for (int i=0;i<61;i++) p.tick(); // Let vanilla's spawn protection expire.
            SinEngine.select(p,SinType.GREED);
            SinEngine.unlock(p,SinType.GREED,"greed_awakening");
            GreedState.vault(p).setItem(0,new ItemStack(Items.GOLD_INGOT,14));
            GreedState.setSeizedWealth(p,14);
            var menu=new GreedVaultMenu(43,p.getInventory());
            p.containerMenu=menu;
            for (int i=0;i<3;i++) t.assertTrue(menu.clickMenuButton(p,0),"funded might");
            p.containerMenu=p.inventoryMenu;
            tax.setTarget(p);
            var area=new AABB(pos).inflate(10);
            for (int i=0;i<10;i++) level.tickNonPassenger(tax);
            t.assertTrue(level.getEntitiesOfClass(SpectralArrow.class,area).isEmpty(),"charge shorter than ten ticks");
            for (int i=0;i<2;i++) level.tickNonPassenger(tax);
            var arrows=level.getEntitiesOfClass(SpectralArrow.class,area,a->a.getOwner()==tax);
            t.assertTrue(arrows.size()==1,"tax cast");
            var shot=arrows.getFirst();
            for (int i=0;i<5 && shot.isAlive();i++) level.tickNonPassenger(shot);
            t.assertTrue(p.getHealth()<20 && tax.getAbsorptionAmount()==22 && tax.hasEffect(MobEffects.MOVEMENT_SPEED),"projectile impact");
            t.assertTrue(Math.abs(GreedState.effective(p)[0]-2*com.sincrown.sin.KarmaScaling.primary(p,SinType.GREED))<.001 && GreedState.vault(p).getItem(0).getCount()==14,"wrong tax amount");
        } finally {
            level.getEntitiesOfClass(SpectralArrow.class,new AABB(pos).inflate(18),a->a.getOwner()==tax).forEach(Entity::discard);
            tax.discard();
        }
        t.runAfterDelay(61,()->{
            try {
                t.assertTrue(Math.abs(GreedState.effective(p)[0]-3*com.sincrown.sin.KarmaScaling.primary(p,SinType.GREED))<.001 && GreedState.vault(p).getItem(0).getCount()==14,"tax did not expire");
                GreedState.vault(p).setItem(0,new ItemStack(Items.GOLD_INGOT,8));
                t.assertTrue(Math.abs(GreedState.effective(p)[0]-2*com.sincrown.sin.KarmaScaling.primary(p,SinType.GREED))<.001,"unrelated hold lost");
            } finally { level.removePlayerImmediately(p,Entity.RemovalReason.DISCARDED); channel.finishAndReleaseAll(); }
            t.succeed();
        });
    }
}
