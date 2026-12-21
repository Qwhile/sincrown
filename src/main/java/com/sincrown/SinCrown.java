package com.sincrown;

import com.sincrown.command.SinCommands;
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
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@Mod(SinCrown.MODID)
public final class SinCrown {
    public static final String MODID = "sincrown";

    public SinCrown(IEventBus modBus) {
        SinResonanceManager.register();
        AltarRitual.registerVisit();
        EnvyCombat.register();
        EnvyItems.register(modBus);
        GreedItems.register(modBus);
        GreedVaultMenu.MENUS.register(modBus);
        GreedCombat.register();
        WrathItems.register(modBus);
        WrathCombat.register();
        MirrorMob.register(modBus);
        ModBlocks.register(modBus);
        MirrorRift.register(modBus);
        com.sincrown.fissure.CinderFissure.register(modBus);
        com.sincrown.fissure.FissureMob.register(modBus);
        TreasuryMob.register(modBus);
        SunkenTreasury.register(modBus);
        SinData.TYPES.register(modBus);
        ModSounds.SOUNDS.register(modBus);
        ModCreativeTabs.TABS.register(modBus);
        modBus.addListener(SinNetwork::register);
        var game = NeoForge.EVENT_BUS;
        game.addListener(SinCommands::register);
        game.addListener((AddReloadListenerEvent event) -> event.addListener(new SkillTrees()));
        game.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                GuideBook.issue(player);
                sync(event);
            }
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
            Milestones.refresh(player);
            SinNetwork.full(player);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }
}
