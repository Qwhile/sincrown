package com.sincrown.network;

import com.sincrown.altar.AltarRitual;
import com.sincrown.greed.GreedVaultMenu;
import com.sincrown.registry.ModSounds;
import com.sincrown.data.SinData;
import com.sincrown.data.SinSlots;
import com.sincrown.data.SinWorldData;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.HandlerThread;

public final class SinNetwork {
    private SinNetwork() {}

    public interface Receiver {
        void accept(SyncSinDataS2CPayload data);
        void accept(SyncSinWorldS2CPayload world);
        void accept(OpenAltarS2CPayload altar);
        void accept(EnvyHudPayload combat);
        void accept(GreedHudPayload greed);
        void accept(WrathHudPayload wrath);
    }

    private static volatile Receiver receiver;

    public static void bind(Receiver sink) {
        receiver = sink;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("5").executesOn(HandlerThread.MAIN);
        registrar.playToClient(WrathHudPayload.TYPE, WrathHudPayload.CODEC, (msg, ctx) -> receiver.accept(msg));
        registrar.playToClient(GreedHudPayload.TYPE, GreedHudPayload.CODEC, (msg, ctx) -> receiver.accept(msg));
        registrar.playToServer(OpenVaultC2SPayload.TYPE, OpenVaultC2SPayload.CODEC,
                (msg, ctx) -> GreedVaultMenu.open((ServerPlayer)ctx.player()));
        registrar.playToClient(EnvyHudPayload.TYPE, EnvyHudPayload.CODEC, (msg, ctx) -> receiver.accept(msg));
        registrar.playToClient(OpenAltarS2CPayload.TYPE, OpenAltarS2CPayload.CODEC,
                (msg, ctx) -> receiver.accept(msg));
        registrar.playToClient(SyncSinDataS2CPayload.TYPE, SyncSinDataS2CPayload.CODEC,
                (msg, ctx) -> receiver.accept(msg));
        registrar.playToClient(SyncSinWorldS2CPayload.TYPE, SyncSinWorldS2CPayload.CODEC,
                (msg, ctx) -> receiver.accept(msg));
        registrar.playToServer(SelectPathC2SPayload.TYPE, SelectPathC2SPayload.CODEC, (msg, ctx) -> {
            var player = (ServerPlayer) ctx.player();
            SinType.parse(msg.path()).ifPresent(sin -> AltarRitual.choose(player, sin));
        });
        registrar.playToServer(UnlockSkillC2SPayload.TYPE, UnlockSkillC2SPayload.CODEC, (msg, ctx) -> {
            var player = (ServerPlayer) ctx.player();
            boolean unlocked = SinType.parse(msg.path()).map(sin -> SinEngine.unlock(player, sin, msg.node())).orElse(false);
            if (unlocked) ModSounds.unlock(player);
            player.displayClientMessage(Component.translatable(unlocked
                    ? "message.sincrown.unlocked" : "message.sincrown.cannot_unlock"), true);
        });
        registrar.playToServer(CastSkillC2SPayload.TYPE, CastSkillC2SPayload.CODEC, (msg, ctx) -> {
            var player = (ServerPlayer) ctx.player();
            SinEngine.castWithFeedback(player, msg.slot());
        });
    }

    public static void player(ServerPlayer player) {
        PacketDistributor.sendToPlayer(player, new SyncSinDataS2CPayload(
                player.getData(SinData.PLAYER), player.server.overworld().getGameTime()));
    }

    public static void full(ServerPlayer player) {
        SinSlots.refresh(player);
        player(player);
        PacketDistributor.sendToPlayer(player, SyncSinWorldS2CPayload.from(SinWorldData.get(player.server)));
    }

    public static void worldChanged(MinecraftServer server) {
        var snapshot = SyncSinWorldS2CPayload.from(SinWorldData.get(server));
        for (var player : server.getPlayerList().getPlayers()) {
            SinSlots.refresh(player);
            PacketDistributor.sendToPlayer(player, snapshot);
        }
    }
}
