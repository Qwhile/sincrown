package com.sincrown.client;

import com.google.gson.JsonParser;
import com.sincrown.SinCrown;
import com.sincrown.client.mixin.SoundEngineAccessor;
import com.sincrown.client.mixin.SoundManagerAccessor;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Debug overlay listing SinCrown sounds that are currently playing on this client. */
final class SoundDebugOverlay {
    private static final int VOID = 0xD80A0D10, BORDER = 0xE02AD69F, ACCENT = 0xFF2AD69F;
    private static final int JADE = 0x6CF4C5, HIGHLIGHT = 0xB8FFF0, PALE = 0xD2E0E2, GOLD = 0xF0CC83, MUTED = 0x9AAFB7;
    private static final int PAD_X = 5, PAD_Y = 4, ACCENT_W = 3, LINE = 10, ENTRY_GAP = 3, HEADER = 12;
    private record ActiveSound(ResourceLocation location, int count, String english, String chinese) {}

    private static boolean enabled;
    private static final LinkedHashMap<SoundInstance, ResourceLocation> ACTIVE = new LinkedHashMap<>();
    private static List<ActiveSound> snapshot = List.of();
    private static Map<String, String> englishLang, chineseLang;

    private SoundDebugOverlay() {}

    static void setEnabled(boolean value) {
        enabled = value;
        ACTIVE.clear();
        snapshot = List.of();
    }

    static void clear() {
        setEnabled(false);
    }

    static void tick(ClientTickEvent.Post event) {
        if (!enabled) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        var engine = ((SoundManagerAccessor) mc.getSoundManager()).sincrown$soundEngine();
        var playing = ((SoundEngineAccessor) engine).sincrown$instanceToChannel();
        var live = new LinkedHashSet<SoundInstance>();
        for (var entry : playing.entrySet()) {
            var instance = entry.getKey();
            var handle = entry.getValue();
            if (!SinCrown.MODID.equals(instance.getLocation().getNamespace())) continue;
            if (handle == null || handle.isStopped()) continue;
            if (instance instanceof TickableSoundInstance tickable && tickable.isStopped()) continue;
            live.add(instance);
        }
        ACTIVE.keySet().retainAll(live);
        for (var instance : live) ACTIVE.putIfAbsent(instance, instance.getLocation());

        var counts = new LinkedHashMap<ResourceLocation, Integer>();
        for (var id : ACTIVE.values()) counts.merge(id, 1, Integer::sum);
        ensureLanguage();
        var next = new ArrayList<ActiveSound>(counts.size());
        for (var entry : counts.entrySet()) {
            var id = entry.getKey();
            String key = "subtitles.sincrown." + id.getPath();
            String english = englishLang.getOrDefault(key, id.getPath());
            next.add(new ActiveSound(id, entry.getValue(), english, chineseLang.getOrDefault(key, english)));
        }
        snapshot = List.copyOf(next);
    }

    static void renderLayer(GuiGraphics g, net.minecraft.client.DeltaTracker delta) {
        draw(g);
    }

    static void renderScreen(ScreenEvent.Render.Post event) {
        draw(event.getGuiGraphics());
    }

    private static void draw(GuiGraphics g) {
        if (!enabled) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.font == null) return;
        var font = mc.font;
        int screenW = g.guiWidth(), screenH = g.guiHeight();
        int maxContent = Math.max(100, Math.min(420, screenW - 12 - PAD_X * 2 - ACCENT_W));
        var entries = snapshot;

        String title = Component.translatable("hud.sincrown.sound_debug.title", entries.size()).getString();
        title = font.plainSubstrByWidth(title, maxContent);

        var prepared = new ArrayList<Prepared>(entries.size());
        int contentW = font.width(title);
        for (var entry : entries) {
            String id = entry.location.toString();
            String idText = font.plainSubstrByWidth(id, maxContent);
            var names = Component.literal(entry.english()).withStyle(Style.EMPTY.withColor(PALE))
                    .append(Component.literal("  ·  ").withStyle(Style.EMPTY.withColor(MUTED)))
                    .append(Component.literal(entry.chinese()).withStyle(Style.EMPTY.withColor(GOLD)));
            var lines = font.split(names, maxContent);
            contentW = Math.max(contentW, font.width(idText));
            for (var line : lines) contentW = Math.max(contentW, font.width(line));
            prepared.add(new Prepared(idText, entry.count(), lines));
        }
        String empty = null;
        if (entries.isEmpty()) {
            empty = font.plainSubstrByWidth(Component.translatable("hud.sincrown.sound_debug.none").getString(), maxContent);
            contentW = Math.max(contentW, font.width(empty));
        }
        contentW = Math.min(contentW, maxContent);
        int panelW = contentW + PAD_X * 2 + ACCENT_W;
        int x = Math.max(4, (screenW - panelW) / 2);
        int textX = x + ACCENT_W + PAD_X;

        // Anchor the panel directly above the survival inventory frame; on tiny GUIs it slides up to the top edge.
        int bottom = (screenH - 166) / 2 - 4;
        int available = Math.max(24, bottom - 2);
        boolean header = entries.isEmpty() || PAD_Y * 2 + HEADER + entryHeight(prepared.get(0)) <= available;
        int used = PAD_Y + (header ? HEADER : 0);
        int shown = 0, hidden = 0;
        for (int i = 0; i < prepared.size(); i++) {
            int need = entryHeight(prepared.get(i)) + (shown == 0 ? 0 : ENTRY_GAP);
            if (shown > 0 && used + need + PAD_Y > available) {
                hidden = prepared.size() - shown;
                break;
            }
            used += need;
            shown++;
            if (used + PAD_Y > available) {
                hidden = prepared.size() - shown;
                break;
            }
        }
        int height = used + PAD_Y + (empty != null ? LINE - 2 : 0);
        int y = Math.max(2, bottom - height);

        g.fill(x, y, x + panelW, y + height, VOID);
        g.fill(x, y, x + panelW, y + 1, BORDER);
        g.fill(x, y + height - 1, x + panelW, y + height, BORDER);
        g.fill(x, y, x + 1, y + height, BORDER);
        g.fill(x + panelW - 1, y, x + panelW, y + height, BORDER);
        g.fill(x + 1, y + 1, x + 1 + ACCENT_W, y + height - 1, ACCENT);

        int cursor = y + PAD_Y;
        if (header) {
            String head = hidden > 0 ? title + "  +" + hidden : title;
            g.drawString(font, font.plainSubstrByWidth(head, contentW), textX, cursor, JADE, true);
            cursor += HEADER;
        }
        if (empty != null) {
            g.drawString(font, empty, textX, cursor, MUTED, true);
        }
        for (int i = 0; i < shown; i++) {
            var item = prepared.get(i);
            if (i > 0) cursor += ENTRY_GAP;
            g.drawString(font, item.id(), textX, cursor, HIGHLIGHT, true);
            if (item.count() > 1) {
                g.drawString(font, " ×" + item.count(), textX + font.width(item.id()), cursor, GOLD, true);
            }
            cursor += LINE;
            for (var line : item.lines()) {
                g.drawString(font, line, textX, cursor, 0xFFFFFF, true);
                cursor += LINE;
            }
        }
    }

    private record Prepared(String id, int count, List<FormattedCharSequence> lines) {}

    private static int entryHeight(Prepared entry) {
        return LINE * (1 + entry.lines().size()) - 1;
    }

    private static void ensureLanguage() {
        if (englishLang != null) return;
        englishLang = loadLanguage("en_us");
        chineseLang = loadLanguage("zh_cn");
    }

    private static Map<String, String> loadLanguage(String locale) {
        String path = "/assets/sincrown/lang/" + locale + ".json";
        try (var stream = SoundDebugOverlay.class.getResourceAsStream(path)) {
            if (stream == null) return Map.of();
            try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                var json = JsonParser.parseReader(reader).getAsJsonObject();
                var map = new HashMap<String, String>();
                for (var entry : json.entrySet()) {
                    if (entry.getValue().isJsonPrimitive()) map.put(entry.getKey(), entry.getValue().getAsString());
                }
                return Map.copyOf(map);
            }
        } catch (Exception ignored) {
            return Map.of();
        }
    }
}
