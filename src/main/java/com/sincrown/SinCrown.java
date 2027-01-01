package com.sincrown;

import com.sincrown.command.SinCommands;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.envy.EnvyCombat;
import com.sincrown.envy.FacelessMimic;
import com.sincrown.envy.MirrorMob;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.GreedItems;
import com.sincrown.registry.WrathItems;
import com.sincrown.wrath.WrathCombat;
import com.sincrown.greed.GreedCombat;
import com.sincrown.greed.GreedVaultMenu;
import com.sincrown.altar.AltarRitual;
import com.sincrown.registry.ModBlocks;
import com.sincrown.registry.GuideBook;
import com.sincrown.registry.Milestones;
import com.sincrown.data.SinData;
import com.sincrown.network.SinNetwork;
import com.sincrown.registry.ModCreativeTabs;
import com.sincrown.registry.ModSounds;
import com.sincrown.rift.MirrorRift;
import com.sincrown.treasury.SunkenTreasury;
import com.sincrown.treasury.GildedSovereign;
import com.sincrown.treasury.TreasuryMob;
import com.sincrown.sin.SinResonanceManager;
import com.sincrown.skill.SkillTrees;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@Mod(SinCrown.MODID)
public final class SinCrown {
    public static final String MODID = "sincrown";

    public SinCrown(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SinCrownConfig.SERVER, "sincrown-server.toml");
        container.registerConfig(ModConfig.Type.CLIENT, SinCrownConfig.CLIENT, "sincrown-client.toml");
        com.sincrown.sin.SinDamage.register();
        SinResonanceManager.register();
        AltarRitual.registerVisit();
        EnvyCombat.register();
        EnvyItems.register(modBus);
        GreedItems.register(modBus);
        GreedVaultMenu.MENUS.register(modBus);
        GreedCombat.register();
        com.sincrown.registry.GluttonyItems.register(modBus);
        com.sincrown.gluttony.GluttonyCombat.register();
        com.sincrown.registry.SlothItems.register(modBus);
        com.sincrown.sloth.SlothBow.register(modBus);
        com.sincrown.firmament.FirmamentMob.register(modBus);
        com.sincrown.pride.Pride.register(modBus);
        com.sincrown.registry.LustItems.register(modBus);
        com.sincrown.lust.LustCombat.register();
        WrathItems.register(modBus);
        WrathCombat.register();
        MirrorMob.register(modBus);
        ModBlocks.register(modBus);
        MirrorRift.register(modBus);
        com.sincrown.slumber.SlumberRealm.register(modBus);
        com.sincrown.slumber.SlumberMob.register(modBus);
        com.sincrown.garden.GardenRealm.register(modBus);
        com.sincrown.garden.GardenMob.register(modBus);
        com.sincrown.firmament.FirmamentRealm.register(modBus);
        com.sincrown.banquet.RotBanquet.register(modBus);
        com.sincrown.banquet.BanquetMob.register(modBus);
        com.sincrown.fissure.CinderFissure.register(modBus);
        com.sincrown.fissure.FissureMob.register(modBus);
        TreasuryMob.register(modBus);
        TrainingDummy.register(modBus);
        SunkenTreasury.register(modBus);
        com.sincrown.sloth.SlothCombat.register();
        com.sincrown.sin.CombatHud.register();
        com.sincrown.sin.CrownEffects.register();
        com.sincrown.sin.Guidance.register();
        SinData.TYPES.register(modBus);
        com.sincrown.seed.SinSeeds.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        modBus.addListener(SinNetwork::register);
        var game = NeoForge.EVENT_BUS;
        game.addListener(SinCommands::register);
        game.addListener((AddReloadListenerEvent event) -> event.addListener(new SkillTrees()));
        game.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                GuideBook.issue(player);
                com.sincrown.sin.SinEngine.update(player, data -> data);
                sync(event);
            }
        });
        game.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) SinCommands.logout(player);
        });
        game.addListener((PlayerEvent.PlayerRespawnEvent event) -> sync(event));
        game.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> sync(event));
        game.addListener((OnDatapackSyncEvent event) -> {
            if (event.getPlayer() == null) event.getRelevantPlayers().forEach(SinNetwork::full);
        });
    }

    private static void sync(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            FacelessMimic.claim(player);
            GildedSovereign.claim(player);
            com.sincrown.fissure.BloodFurnaceBehemoth.claim(player);
            com.sincrown.banquet.StarEaterBeelzebub.claim(player);
            com.sincrown.slumber.Belphegor.claim(player);
            com.sincrown.garden.AsmodeusRewards.claim(player);
            com.sincrown.firmament.LuciferRewards.claim(player);
            Milestones.refresh(player);
            SinNetwork.full(player);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
