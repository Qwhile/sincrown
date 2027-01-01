package com.sincrown.registry;

import com.sincrown.SinCrown;
import com.sincrown.rift.MirrorRift;
import com.sincrown.treasury.SunkenTreasury;
import com.sincrown.banquet.RotBanquet;
import com.sincrown.slumber.SlumberRealm;
import com.sincrown.garden.GardenRealm;
import com.sincrown.firmament.FirmamentRealm;
import com.sincrown.fissure.CinderFissure;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SinCrown.MODID);
    public static final Supplier<CreativeModeTab> MAIN = TABS.register("main", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.sincrown"))
            .icon(() -> ModBlocks.ALTAR.get().asItem().getDefaultInstance())
            .displayItems((params, out) -> {
                var book = GuideBook.stack();
                if (!book.isEmpty()) out.accept(book);
                out.accept(ModBlocks.ALTAR.get());
                out.accept(ModBlocks.PEDESTAL.get());
                out.accept(com.sincrown.TrainingDummy.ITEM.get());

                // 按 SinType 顺序分组：维度方块 → 道具与材料 → 武器、圣遗物与印记 → 刷怪蛋。
                // 暴食
                out.accept(RotBanquet.FRAME.get());
                out.accept(RotBanquet.BRICKS.get());
                out.accept(RotBanquet.PILLAR.get());
                out.accept(RotBanquet.CRYSTAL.get());
                out.accept(RotBanquet.ALTAR.get());
                out.accept(RotBanquet.KEY.get());
                out.accept(RotBanquet.CHITIN.get());
                out.accept(RotBanquet.INGOT.get());
                out.accept(GluttonyItems.MARROW.get());
                out.accept(RotBanquet.SEAL.get());
                out.accept(GluttonyItems.CORE.get());
                out.accept(GluttonyItems.CLEAVER.get());
                out.accept(GluttonyItems.SATCHEL.get());
                out.accept(GluttonyItems.MARK.get());
                out.accept(RotBanquet.GRUB_EGG.get());
                out.accept(RotBanquet.ATTENDANT_EGG.get());

                // 懒惰
                out.accept(SlumberRealm.STONE.get());
                out.accept(SlumberRealm.FRAME.get());
                out.accept(SlumberRealm.BRICKS.get());
                out.accept(SlumberRealm.PILLAR.get());
                out.accept(SlumberRealm.CRYSTAL.get());
                out.accept(SlumberRealm.CLOUD.get());
                out.accept(SlumberRealm.LIFT.get());
                out.accept(SlumberRealm.ALTAR.get());
                out.accept(SlumberRealm.KEY.get());
                out.accept(SlumberRealm.SEAL.get());
                out.accept(SlothItems.CORE.get());
                out.accept(SlothItems.BOW.get());
                out.accept(SlothItems.LEGACY_HAMMER.get());
                out.accept(SlothItems.CROWN.get());
                out.accept(SlothItems.MARK.get());
                out.accept(SlumberRealm.KEEPER_EGG.get());
                out.accept(SlumberRealm.WEAVER_EGG.get());

                // 贪婪
                out.accept(SunkenTreasury.FRAME.get());
                out.accept(SunkenTreasury.BRICKS.get());
                out.accept(SunkenTreasury.PILLAR.get());
                out.accept(SunkenTreasury.CRYSTAL.get());
                out.accept(SunkenTreasury.ALTAR.get());
                out.accept(SunkenTreasury.KEY.get());
                out.accept(SunkenTreasury.LEDGER.get());
                out.accept(SunkenTreasury.INGOT.get());
                out.accept(GreedItems.COIN.get());
                out.accept(SunkenTreasury.SEAL.get());
                out.accept(GreedItems.CORE.get());
                out.accept(GreedItems.REAPER.get());
                out.accept(GreedItems.MONOCLE.get());
                out.accept(GreedItems.MARK.get());
                out.accept(SunkenTreasury.TAXMAN_EGG.get());
                out.accept(SunkenTreasury.WARDEN_EGG.get());

                // 色欲
                out.accept(FirmamentRealm.STONE.get());
                out.accept(FirmamentRealm.FRAME.get());
                out.accept(FirmamentRealm.BRICKS.get());
                out.accept(FirmamentRealm.PILLAR.get());
                out.accept(FirmamentRealm.ALTAR.get());
                out.accept(FirmamentRealm.KEY.get());
                out.accept(FirmamentRealm.SHARD.get());
                out.accept(FirmamentRealm.DUST.get());
                out.accept(FirmamentRealm.SEAL.get());
                out.accept(FirmamentRealm.GUARD_EGG.get());
                out.accept(FirmamentRealm.CANTOR_EGG.get());
                out.accept(GardenRealm.STONE.get());
                out.accept(GardenRealm.FRAME.get());
                out.accept(GardenRealm.BRICKS.get());
                out.accept(GardenRealm.PILLAR.get());
                out.accept(GardenRealm.CRYSTAL.get());
                out.accept(GardenRealm.ALTAR.get());
                out.accept(GardenRealm.KEY.get());
                out.accept(GardenRealm.SILK.get());
                out.accept(LustItems.PETAL.get());
                out.accept(GardenRealm.SEAL.get());
                out.accept(LustItems.CORE.get());
                out.accept(LustItems.WHIP.get());
                out.accept(LustItems.VEIL.get());
                out.accept(LustItems.MARK.get());
                out.accept(com.sincrown.pride.PrideItems.BLADE.get());
                out.accept(com.sincrown.pride.PrideItems.CORE.get());
                out.accept(com.sincrown.pride.PrideItems.MARK.get());
                out.accept(com.sincrown.firmament.FirmamentRealm.FLAKE.get());
                out.accept(com.sincrown.pride.PrideItems.CROWN.get());
                out.accept(GardenRealm.DANCER_EGG.get());
                out.accept(GardenRealm.SIREN_EGG.get());

                // 嫉妒
                out.accept(MirrorRift.STONE.get());
                out.accept(MirrorRift.BRICKS.get());
                out.accept(MirrorRift.PILLAR.get());
                out.accept(MirrorRift.CRYSTAL.get());
                out.accept(MirrorRift.ALTAR.get());
                out.accept(MirrorRift.KEY.get());
                out.accept(MirrorRift.SHARD.get());
                out.accept(MirrorRift.PLATE.get());
                out.accept(EnvyItems.SHARD.get());
                out.accept(MirrorRift.CORE.get());
                out.accept(EnvyItems.CORE.get());
                out.accept(EnvyItems.BLADE.get());
                out.accept(EnvyItems.MASK.get());
                out.accept(EnvyItems.MARK.get());
                out.accept(MirrorRift.STALKER_EGG.get());
                out.accept(MirrorRift.SENTINEL_EGG.get());

                // 暴怒
                out.accept(CinderFissure.FRAME.get());
                out.accept(CinderFissure.BRICKS.get());
                out.accept(CinderFissure.PILLAR.get());
                out.accept(CinderFissure.CRYSTAL.get());
                out.accept(CinderFissure.ALTAR.get());
                out.accept(CinderFissure.KEY.get());
                out.accept(CinderFissure.SLAG.get());
                out.accept(CinderFissure.INGOT.get());
                out.accept(WrathItems.CINDER.get());
                out.accept(CinderFissure.SEAL.get());
                out.accept(WrathItems.CORE.get());
                out.accept(WrathItems.AXE.get());
                out.accept(WrathItems.VAMBRACE.get());
                out.accept(WrathItems.MARK.get());
                out.accept(CinderFissure.LEECH_EGG.get());
                out.accept(CinderFissure.MAW_EGG.get());
            })
            .build());

    private ModCreativeTabs() {}
}
