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
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Debug overlay keeping the most recently played SinCrown sounds (newest first), including short overlapping cues. */
final class SoundDebugOverlay {
    private static final int HISTORY_LIMIT = 4, LINGER_TICKS = 100;
    private static final int VOID = 0xD80A0D10, BORDER = 0xE02AD69F, ACCENT = 0xFF2AD69F;
    private static final int JADE = 0x6CF4C5, HIGHLIGHT = 0xB8FFF0, PALE = 0xD2E0E2, GOLD = 0xF0CC83, MUTED = 0x9AAFB7;
    private static final int DIM_ID = 0x6E8C8C, DIM_EN = 0x8FA0A6, DIM_ZH = 0x9E9178;
    private static final int PAD_X = 5, PAD_Y = 3, ACCENT_W = 3, LINE = 9, ENTRY_GAP = 2, HEADER = 10;
    private record Shown(ResourceLocation location, int count, boolean playing, String english, String chinese) {}

    private static final class Recent {
        final ResourceLocation location;
        int count;
        boolean playing = true;
        long endedAt;
        Recent(ResourceLocation location) { this.location = location; }
    }

    private static boolean enabled;
    private static long ticks;
    private static final LinkedHashMap<SoundInstance, ResourceLocation> ACTIVE = new LinkedHashMap<>();
    private static final List<Recent> HISTORY = new ArrayList<>();
    private static List<Shown> snapshot = List.of();
    private static int playingCount;
    private static Map<String, String> englishLang, chineseLang;

    private SoundDebugOverlay() {}

    static void setEnabled(boolean value) {
        enabled = value;
        ACTIVE.clear();
        HISTORY.clear();
        snapshot = List.of();
        playingCount = 0;
        ticks = 0;
    }

    static void clear() {
        setEnabled(false);
    }

    static void tick(ClientTickEvent.Post event) {
        if (!enabled) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ticks++;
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
        var started = new ArrayList<ResourceLocation>();
        for (var instance : live) {
            if (ACTIVE.putIfAbsent(instance, instance.getLocation()) == null) started.add(instance.getLocation());
        }

        var counts = new LinkedHashMap<ResourceLocation, Integer>();
        for (var id : ACTIVE.values()) counts.merge(id, 1, Integer::sum);
        playingCount = counts.size();

        var iterator = HISTORY.iterator();
        while (iterator.hasNext()) {
            var recent = iterator.next();
            int count = counts.getOrDefault(recent.location, 0);
            if (count > 0) {
                recent.playing = true;
                recent.count = count;
            } else {
                if (recent.playing) {
                    recent.playing = false;
                    recent.endedAt = ticks;
                }
                recent.count = 0;
                if (ticks - recent.endedAt > LINGER_TICKS) iterator.remove();
            }
        }
        // New triggers (including re-triggers of the same cue) jump to the top of the recent list.
        for (var id : started) {
            HISTORY.removeIf(recent -> recent.location.equals(id));
            var recent = new Recent(id);
            recent.count = counts.getOrDefault(id, 1);
            HISTORY.add(0, recent);
        }
        while (HISTORY.size() > HISTORY_LIMIT) HISTORY.remove(HISTORY.size() - 1);

        ensureLanguage();
        var next = new ArrayList<Shown>(HISTORY.size());
        for (var recent : HISTORY) {
            String key = "subtitles.sincrown." + recent.location.getPath();
            String english = englishLang.getOrDefault(key, recent.location.getPath());
            next.add(new Shown(recent.location, recent.count, recent.playing, english,
                    chineseLang.getOrDefault(key, english)));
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
        String endedLabel = Component.translatable("hud.sincrown.sound_debug.ended").getString();

        String title = Component.translatable("hud.sincrown.sound_debug.title", playingCount).getString();
        title = font.plainSubstrByWidth(title, maxContent);

        var prepared = new ArrayList<Prepared>(entries.size());
        int contentW = font.width(title);
        for (var entry : entries) {
            String idText = font.plainSubstrByWidth(entry.location().toString(), maxContent);
            Component names;
            if (entry.playing()) {
                names = Component.literal(entry.english()).withStyle(Style.EMPTY.withColor(PALE))
                        .append(Component.literal("  ·  ").withStyle(Style.EMPTY.withColor(MUTED)))
                        .append(Component.literal(entry.chinese()).withStyle(Style.EMPTY.withColor(GOLD)));
            } else {
                names = Component.literal(entry.english()).withStyle(Style.EMPTY.withColor(DIM_EN))
                        .append(Component.literal("  ·  ").withStyle(Style.EMPTY.withColor(MUTED)))
                        .append(Component.literal(entry.chinese()).withStyle(Style.EMPTY.withColor(DIM_ZH)))
                        .append(Component.literal("  ·  " + endedLabel).withStyle(Style.EMPTY.withColor(MUTED)));
            }
            var lines = font.split(names, maxContent);
            contentW = Math.max(contentW, font.width(idText));
            for (var line : lines) contentW = Math.max(contentW, font.width(line));
            prepared.add(new Prepared(idText, entry.count(), entry.playing(), lines));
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
            g.drawString(font, item.id(), textX, cursor, item.playing() ? HIGHLIGHT : DIM_ID, true);
            if (item.playing() && item.count() > 1) {
                g.drawString(font, " ×" + item.count(), textX + font.width(item.id()), cursor, GOLD, true);
            }
            cursor += LINE;
            for (var line : item.lines()) {
                g.drawString(font, line, textX, cursor, 0xFFFFFF, true);
                cursor += LINE;
            }
        }
    }

    private record Prepared(String id, int count, boolean playing, List<FormattedCharSequence> lines) {}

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
