package com.sincrown.client;

import com.sincrown.SinCrown;
import com.sincrown.network.GuidancePayload;
import com.sincrown.network.ProcPayload;
import com.sincrown.network.RadarPayload;
import com.sincrown.network.PlayerStatsHudPayload;
import com.sincrown.network.SkillFeedbackS2CPayload;
import com.sincrown.network.SoundDebugPayload;
import com.sincrown.config.SinCrownConfig;
import com.sincrown.envy.MirrorMob;
import com.sincrown.treasury.TreasuryMob;
import com.sincrown.banquet.BanquetMob;
import com.sincrown.slumber.SlumberMob;
import com.sincrown.garden.GardenMob;
import com.sincrown.firmament.FirmamentMob;
import com.sincrown.fissure.FissureMob;
import com.sincrown.network.EnvyHudPayload;
import com.sincrown.network.GreedHudPayload;
import com.sincrown.network.GluttonyHudPayload;
import com.sincrown.network.WrathHudPayload;
import com.sincrown.network.SlothHudPayload;
import com.sincrown.network.SlothBowHudPayload;
import com.sincrown.sloth.SlothBow;
import com.sincrown.network.SlothFieldPayload;
import com.sincrown.network.LustHudPayload;
import com.sincrown.network.LustLinksPayload;
import com.sincrown.network.OpenVaultC2SPayload;
import com.sincrown.greed.GreedVaultMenu;
import com.sincrown.registry.EnvyItems;
import com.sincrown.registry.SlothItems;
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
import com.sincrown.seed.SinSeedRupture;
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
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

@Mod(value = SinCrown.MODID, dist = Dist.CLIENT)
public final class SinCrownClient implements SinNetwork.Receiver {
    static final KeyMapping STATS = key("live_stats", GLFW.GLFW_KEY_O);
    static final KeyMapping GUIDE = key("guidance", GLFW.GLFW_KEY_J);
    static final KeyMapping TREE = key("tree", GLFW.GLFW_KEY_K);
    static final KeyMapping VAULT = key("greed_vault", GLFW.GLFW_KEY_H);
    static final List<KeyMapping> SLOTS = List.of(key("slot_1", GLFW.GLFW_KEY_R),
            key("slot_2", GLFW.GLFW_KEY_V), key("slot_3", GLFW.GLFW_KEY_Z), key("slot_4", GLFW.GLFW_KEY_B));
    private static SyncSinDataS2CPayload player;
    private static SyncSinWorldS2CPayload world;
    static EnvyHudPayload combat;
    static GreedHudPayload greed;
    static GluttonyHudPayload maw;
    public static boolean mawMark() { return maw != null && maw.mark(); }
    static WrathHudPayload wrath;

    public SinCrownClient(IEventBus modBus) {
        SinNetwork.bind(this);
        modBus.addListener(BanquetSky::registerShader);
        modBus.addListener((RegisterMenuScreensEvent event) ->
                event.register(GreedVaultMenu.TYPE.get(), GreedVaultScreen::new));
        modBus.addListener((net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent e) ->
        {
            e.register(SinCrown.id("mirror_rift"), new EnvySky());
            e.register(SinCrown.id("rot_banquet"),new BanquetSky());
            e.register(SinCrown.id("slumber_realm"), new RiftSky("slumber_sky"));
            e.register(SinCrown.id("inverted_firmament"), new FirmamentSky());
            e.register(SinCrown.id("crimson_garden"), new RiftSky("garden_sky"));
            e.register(SinCrown.id("cinder_fissure"),new FissureSky());
            e.register(SinCrown.id("sunken_treasury"),new TreasurySky());
        });
        modBus.addListener((RegisterKeyMappingsEvent event) -> {
            event.register(STATS);
            event.register(GUIDE);
            event.register(TREE);
            event.register(VAULT);
            SLOTS.forEach(event::register);
        });
        modBus.addListener((EntityRenderersEvent.RegisterRenderers event) -> {
            event.registerEntityRenderer(SinSeedRupture.TYPE.get(), SeedRenderer::new);
            event.registerEntityRenderer(SlothBow.ARROW.get(), SlothArrowRenderer::new);
            event.registerBlockEntityRenderer(ModBlocks.DISPLAY.get(), PedestalRenderer::new);
            event.registerEntityRenderer(SlumberMob.KEEPER.get(), NativeRenderer::new);
            event.registerEntityRenderer(SlumberMob.WEAVER.get(), NativeRenderer::new);
            event.registerEntityRenderer(SlumberMob.BUBBLE.get(), DreamBubbleRenderer::new);
            event.registerEntityRenderer(SlumberMob.BOSS.get(), NativeRenderer::new);
            event.registerEntityRenderer(SlumberMob.CORE.get(), NativeRenderer::new);
            event.registerEntityRenderer(SlumberMob.PROXY.get(), NativeRenderer::new);
            event.registerEntityRenderer(FirmamentMob.GUARD.get(), NativeRenderer::new);
            event.registerEntityRenderer(FirmamentMob.CANTOR.get(), NativeRenderer::new);
            event.registerEntityRenderer(GardenMob.DANCER.get(), NativeRenderer::new);
            event.registerEntityRenderer(GardenMob.SIREN.get(), NativeRenderer::new);
            event.registerEntityRenderer(GardenMob.PERFUME.get(), net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
            event.registerEntityRenderer(GardenMob.BOSS.get(), NativeRenderer::new);
            event.registerEntityRenderer(FirmamentMob.BOSS.get(), NativeRenderer::new);
            event.registerEntityRenderer(GardenMob.DECOY.get(), NativeRenderer::new);
            event.registerEntityRenderer(FirmamentMob.MIRROR.get(), NativeRenderer::new);
            event.registerEntityRenderer(GardenMob.CENSER.get(), NativeRenderer::new);
            event.registerEntityRenderer(FirmamentMob.CORE.get(), NativeRenderer::new);
            event.registerEntityRenderer(BanquetMob.BEELZEBUB.get(), NativeRenderer::new);
            event.registerEntityRenderer(BanquetMob.GLAND.get(), NativeRenderer::new);
            event.registerEntityRenderer(BanquetMob.MORSEL.get(), NativeRenderer::new);
            event.registerEntityRenderer(BanquetMob.GRUB.get(), NativeRenderer::new);
            event.registerEntityRenderer(BanquetMob.ATTENDANT.get(), NativeRenderer::new);
            event.registerEntityRenderer(FissureMob.LEECH.get(), NativeRenderer::new);
            event.registerEntityRenderer(FissureMob.BEHEMOTH.get(), NativeRenderer::new);
            event.registerEntityRenderer(FissureMob.VESICLE.get(), NativeRenderer::new);
            event.registerEntityRenderer(FissureMob.PYLON.get(), NativeRenderer::new);
            event.registerEntityRenderer(FissureMob.MAW.get(), NativeRenderer::new);
            event.registerEntityRenderer(TreasuryMob.SLASH.get(), GildedSlashRenderer::new);
            event.registerEntityRenderer(TreasuryMob.TAXMAN.get(), NativeRenderer::new);
            event.registerEntityRenderer(TreasuryMob.WARDEN.get(), NativeRenderer::new);
            event.registerEntityRenderer(TreasuryMob.SOVEREIGN.get(), NativeRenderer::new);
            event.registerEntityRenderer(MirrorMob.MIRROR.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.WISP.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.BOSS.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.FACELESS.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.GLASS.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.ECHO.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.STALKER.get(), MirrorRenderer::new);
            event.registerEntityRenderer(MirrorMob.SENTINEL.get(), MirrorRenderer::new);
        });
        modBus.addListener((FMLClientSetupEvent e) -> e.enqueueWork(() -> {
            CuriosRendererRegistry.register(EnvyItems.MASK.get(), MaskRenderer::new);
            net.minecraft.client.renderer.item.ItemProperties.register(SlothItems.BOW.get(), SinCrown.id("pull"),
                    (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem().is(stack.getItem())
                            ? Math.min(1f, (float)(stack.getUseDuration(entity) - entity.getUseItemRemainingTicks()) / SlothBow.MAX_TICKS) : 0f);
            net.minecraft.client.renderer.item.ItemProperties.register(SlothItems.BOW.get(), SinCrown.id("pulling"),
                    (stack, level, entity, seed) -> entity != null && entity.isUsingItem() && entity.getUseItem().is(stack.getItem()) ? 1f : 0f);
        }));
        modBus.addListener((RegisterGuiLayersEvent event) -> {
            event.registerAboveAll(SinCrown.id("karma"), SinHud::render);
            event.registerAboveAll(SinCrown.id("garden_boss"), GardenBossFx::hud);
            event.registerAboveAll(SinCrown.id("lucifer_boss"), LuciferFx::hud);
            event.registerAboveAll(SinCrown.id("sound_debug"), SoundDebugOverlay::renderLayer);
            event.registerAboveAll(SinCrown.id("sloth_bow"), SlothBowFx::render);
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.RenderGuiEvent.Pre e) -> LiveHud.bossBottom = 0);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent.BossEventProgress e) ->
                LiveHud.bossBottom = Math.max(LiveHud.bossBottom, e.getY() + e.getIncrement()));
        NeoForge.EVENT_BUS.addListener(SlothKeys::key);
        NeoForge.EVENT_BUS.addListener(SlothKeys::mouse);
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Opening event) -> SlothKeys.cancel());
        NeoForge.EVENT_BUS.addListener(SinCrownClient::input);
        NeoForge.EVENT_BUS.addListener(SeedRenderer::particles);
        NeoForge.EVENT_BUS.addListener(SeedRenderer::tremor);
        NeoForge.EVENT_BUS.addListener(SlumberStars::emit);
        NeoForge.EVENT_BUS.addListener(GardenPetals::emit);
        NeoForge.EVENT_BUS.addListener(GardenMobFx::render);
        NeoForge.EVENT_BUS.addListener(SanctumFx::tick);
        NeoForge.EVENT_BUS.addListener(SanctumFx::render);
        NeoForge.EVENT_BUS.addListener(CombatFx::tick);
        NeoForge.EVENT_BUS.addListener(CombatFx::render);
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.level.LevelEvent.Unload event) -> {
            if (event.getLevel().isClientSide()) CombatFx.clear();
        });
        NeoForge.EVENT_BUS.addListener(SlothBowFx::tick);
        NeoForge.EVENT_BUS.addListener(LustHud::tick);
        NeoForge.EVENT_BUS.addListener(LustFx::render);
        NeoForge.EVENT_BUS.addListener(ProcOverlay::render);
        NeoForge.EVENT_BUS.addListener(LiveHud::equipment);
        NeoForge.EVENT_BUS.addListener(SoundDebugOverlay::tick);
        NeoForge.EVENT_BUS.addListener(SoundDebugOverlay::renderScreen);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            SlothKeys.clear();
            SanctumFx.clearFields();
            SlothHud.clear();
            SlothBowFx.clear();
            PrideHud.hud = null;
            LustHud.clear();
            LiveHud.clear();
            SoundDebugOverlay.clear();
            player = null;
            world = null;
            combat = null;
            greed = null;
            maw = null;
            wrath = null;
        });
    }

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.sincrown." + name, net.neoforged.neoforge.client.settings.KeyConflictContext.IN_GAME,
                com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM, code, "itemGroup.sincrown");
    }

    private static void input(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        SlothKeys.tick(mc);
        if (mc.player == null || mc.screen != null || mc.isPaused() || player == null || world == null) return;
        while (STATS.consumeClick()) {
            var modes = SinCrownConfig.StatPanelMode.values();
            var option = SinCrownConfig.STAT_PANEL_MODE;
            var next = modes[(option.get().ordinal() + 1) % modes.length];
            option.set(next);
            option.save();
            mc.player.displayClientMessage(Component.translatable("live.sincrown." + next.name()), true);
        }
        while (GUIDE.consumeClick()) {
            var option = SinCrownConfig.GUIDANCE_TRACKER;
            option.set(!option.get());
            option.save();
            mc.player.displayClientMessage(Component.translatable("live.sincrown.tracker_" + option.get()), true);
        }
        if (VAULT.consumeClick()) {
            if (canOpenVault() || player.data().hasSkill(SinType.GREED, "scrap_alchemy")) openVault();
            else mc.player.displayClientMessage(Component.translatable("vault.sincrown.locked"), true);
            return;
        }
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

    @Override public void accept(PlayerStatsHudPayload msg) { LiveHud.update(msg); }
    @Override public void accept(ProcPayload msg) { ProcOverlay.receive(msg); }
    @Override public void accept(RadarPayload msg) { ProcOverlay.receive(msg); }
    @Override public void accept(GuidancePayload msg) { LiveHud.guide(msg); }
    @Override public void accept(SkillFeedbackS2CPayload msg) { CombatFx.receive(msg); }

    static void openGuide() {
        GothicGui.click();
        vazkii.patchouli.api.PatchouliAPI.get().openBookEntry(SinCrown.id("apocalypse_book"), SinCrown.id("roadmap"), 0);
    }

    @Override public void accept(SyncSinDataS2CPayload data) {
        if (player != null && !player.data().main().equals(data.data().main())) {
            combat = null;
            greed = null;
            maw = null;
            wrath = null;
            SlothKeys.cancel();
            SlothHud.clear();
            PrideHud.hud = null;
            LustHud.clearOwn();
            ProcOverlay.clear();
        }
        player = data;
    }
    @Override public void accept(GluttonyHudPayload data) { maw = data; }
    @Override public void accept(WrathHudPayload data) { wrath = data; }
    @Override public void accept(SlothHudPayload data) { SlothHud.update(data); }
    @Override public void accept(SlothBowHudPayload data) { SlothBowFx.receive(data); }
    @Override public void accept(SlothFieldPayload data) { SanctumFx.field(data); }
    @Override public void accept(com.sincrown.network.PrideHudPayload data) { PrideHud.hud = data; }
    @Override public void accept(LustHudPayload data) { LustHud.update(data); }
    @Override public void accept(LustLinksPayload data) { LustHud.update(data); }
    @Override public void accept(EnvyHudPayload data) { combat = data; }
    @Override public void accept(GreedHudPayload data) { greed = data; }
    @Override public void accept(SyncSinWorldS2CPayload data) { world = data; }
    @Override public void accept(SoundDebugPayload msg) { SoundDebugOverlay.setEnabled(msg.enabled()); }
    @Override public void accept(OpenAltarS2CPayload data) {
        if (player != null && Minecraft.getInstance().player != null) {
            Minecraft.getInstance().setScreen(new SinAltarScreen(data.offered()));
            GothicGui.click();
        }
    }
    public static SyncSinDataS2CPayload player() { return player; }
    public static SyncSinWorldS2CPayload world() { return world; }

    static boolean canOpenVault() {
        return player != null && player.data().main().orElse(null) == SinType.GREED
                && player.data().paths().get(SinType.GREED).unlocked().containsKey("greed_awakening");
    }

    static void openVault() {
        PacketDistributor.sendToServer(new OpenVaultC2SPayload());
    }

    public static void select(SinType sin) {
        PacketDistributor.sendToServer(new SelectPathC2SPayload(sin.getSerializedName()));
    }

    public static void unlock(SinType sin, String id) {
        PacketDistributor.sendToServer(new UnlockSkillC2SPayload(sin.getSerializedName(), id));
    }

    public static void cast(int slot) {
        var binding = player == null ? null : player.data().binding(slot);
        if (binding == null || binding.source() != SinType.SLOTH)
            PacketDistributor.sendToServer(new CastSkillC2SPayload(slot));
    }
}
