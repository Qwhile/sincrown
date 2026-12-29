package com.sincrown.registry;

import com.sincrown.data.SinWorldData;
import com.sincrown.SinCrown;
import com.sincrown.data.SinData;
import com.sincrown.data.PathProgress;
import com.sincrown.treasury.SunkenTreasury;
import com.sincrown.rift.MirrorRift;
import com.sincrown.sin.SinType;
import net.minecraft.server.level.ServerPlayer;

/** Award from server-owned progress, including pre-advancement saves and deferred boss loot. */
public final class Milestones {
    private Milestones() {}

    public static void refresh(ServerPlayer player) {
        var data = player.getData(SinData.PLAYER);
        world(player);
        if (data.guideIssued()) award(player, "root");
        if (data.main().orElse(null) == SinType.ENVY) award(player, "awaken");
        if (player.level().dimension() == MirrorRift.LEVEL) award(player, "enter_rift");
        // The overworld Sovereign also sets envyCleared, but never grants the free capstone.
        if (data.envyCleared() && data.paths().get(SinType.ENVY).hasMimicryGift()) award(player, "faceless_mimic");
        if (data.main().orElse(null) == SinType.GREED) award(player, "awaken_greed");
        if (player.level().dimension() == SunkenTreasury.LEVEL) award(player, "enter_treasury");
        if (data.greedCleared() && data.paths().get(SinType.GREED).hasGift(PathProgress.SOVEREIGNTY))
            award(player, "gilded_sovereign");
        if (data.main().orElse(null) == SinType.SLOTH) award(player, "awaken_sloth");
        if (player.level().dimension() == com.sincrown.slumber.SlumberRealm.LEVEL) award(player, "enter_slumber");
        if (data.hasSlumber()) {
            award(player, "defeat_belphegor");
            award(player, "eternal_slumber");
        }
        if (data.main().orElse(null) == SinType.LUST) award(player, "awaken_lust");
        if (player.level().dimension() == com.sincrown.garden.GardenRealm.LEVEL) award(player, "enter_garden");
        if (data.hasTheater()) {
            award(player, "defeat_asmodeus");
            award(player, "crimson_theater");
        }
        if (data.main().orElse(null) == SinType.GLUTTONY) award(player, "awaken_gluttony");
        if (data.main().orElse(null) == SinType.WRATH) award(player, "awaken_wrath");
        if (player.level().dimension() == com.sincrown.banquet.RotBanquet.LEVEL) award(player, "enter_banquet");
        if (player.level().dimension() == com.sincrown.fissure.CinderFissure.LEVEL) award(player, "enter_fissure");
        if (data.paths().get(SinType.PRIDE).hasGift("eclipse_throne")
                && SinWorldData.get(player.server).won(SinType.PRIDE, player.getUUID())) award(player, "defeat_lucifer");
        if (data.gluttonyCleared() && data.paths().get(SinType.GLUTTONY).hasGift(PathProgress.ECLIPSE_MAW))
            award(player, "star_eater_beelzebub");
        if (data.wrathCleared() && data.paths().get(SinType.WRATH).hasGift(PathProgress.INCARNATE))
            award(player, "blood_furnace_behemoth");
    }

    public static void world(ServerPlayer player) {
        var world = SinWorldData.get(player.server);
        var cleared = world.cleared();
        if (cleared.size() >= 2 && world.tier() >= 3) award(player, "two_crowns");
        if (cleared.size() >= 3) award(player, "three_crowns");
    }

    public static void trinity(ServerPlayer player) { award(player, "tri_sin_resonance"); }

    private static void award(ServerPlayer player, String name) {
        var milestone = player.server.getAdvancements().get(SinCrown.id(name));
        if (milestone != null) player.getAdvancements().award(milestone, "achieved");
    }
}
