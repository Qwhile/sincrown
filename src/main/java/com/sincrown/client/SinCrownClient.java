package com.sincrown.client;

import com.sincrown.SinCrown;
import com.sincrown.envy.MirrorMob;
import com.sincrown.network.EnvyHudPayload;
import com.sincrown.registry.EnvyItems;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import com.sincrown.network.CastSkillC2SPayload;
import com.sincrown.network.OpenAltarS2CPayload;
import com.sincrown.registry.ModBlocks;
import com.sincrown.network.SelectPathC2SPayload;
import com.sincrown.network.SinNetwork;
import com.sincrown.network.SyncSinDataS2CPayload;
import com.sincrown.network.SyncSinWorldS2CPayload;
import com.sincrown.network.UnlockSkillC2SPayload;
import com.sincrown.sin.SinType;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@Mod(value = SinCrown.MODID, dist = Dist.CLIENT)
public final class SinCrownClient implements SinNetwork.Receiver {
    static final KeyMapping TREE = key("tree", GLFW.GLFW_KEY_K);
    static final List<KeyMapping> SLOTS = List.of(key("slot_1", GLFW.GLFW_KEY_R),
            key("slot_2", GLFW.GLFW_KEY_V), key("slot_3", GLFW.GLFW_KEY_Z), key("slot_4", GLFW.GLFW_KEY_B));
    private static SyncSinDataS2CPayload player;
    private static SyncSinWorldS2CPayload world;
    static EnvyHudPayload combat;

    public SinCrownClient(IEventBus modBus) {
        SinNetwork.bind(this);
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent e) ->
                e.register(SinCrown.id("mirror_rift"),new RiftSky()));
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(TREE);
            SLOTS.forEach(event::register);
        });
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerBlockEntityRenderer(ModBlocks.DISPLAY.get(), PedestalRenderer::new);
            event.registerEntityRenderer(MirrorMob.MIRROR.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.WISP.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.BOSS.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.FACELESS.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.GLASS.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.ECHO.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.STALKER.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.SENTINEL.get(), MirrorRenderer::new);
        });
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(() ->
                CuriosRendererRegistry.register(EnvyItems.MASK.get(), MaskRenderer::new)));
        modBus.addListener((RegisterGuiLayersEvent event) ->
                event.registerAboveAll(SinCrown.id("karma"), SinHud::render));
        NeoForge.EVENT_BUS.addListener(SinCrownClient::input);
        NeoForge.EVENT_BUS.addListener(SanctumFx::tick);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            player = null;
            world = null;
            combat = null;
        });
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.sincrown." + name, code, "itemGroup.sincrown");
    }

    private static void input(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null || mc.isPaused() || player == null || world == null) return;
        if (TREE.consumeClick()) {
            mc.setScreen(new SkillTreeScreen());
            GothicGui.click();
            return;
        }
        for (int i = 0; i < SLOTS.size(); i++) {
            if (!SLOTS.get(i).consumeClick()) continue;
            var sin = player.data().main().orElse(null);
            if (sin == null) {
                mc.player.displayClientMessage(Component.translatable("command.sincrown.no_path"), true);
                continue;
            }
            cast(i + 1);
        }
    }

    @Override public void accept(SyncSinDataS2CPayload data) { player = data; }
    @Override public void accept(EnvyHudPayload data) { combat = data; }
    @Override public void accept(SyncSinWorldS2CPayload data) { world = data; }
    @Override public void accept(OpenAltarS2CPayload data) {
        if (player != null && Minecraft.getInstance().player != null) {
            Minecraft.getInstance().setScreen(new SinAltarScreen(data.offered()));
            GothicGui.click();
        }
    }
    public static SyncSinDataS2CPayload player() { return player; }
    public static SyncSinWorldS2CPayload world() { return world; }

    public static void select(SinType sin) {
        PacketDistributor.sendToServer(new SelectPathC2SPayload(sin.getSerializedName()));
    }

    public static void unlock(SinType sin, String id) {
        PacketDistributor.sendToServer(new UnlockSkillC2SPayload(sin.getSerializedName(), id));
    }

    public static void cast(int slot) {
        PacketDistributor.sendToServer(new CastSkillC2SPayload(slot));
    }
}
