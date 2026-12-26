package com.sincrown.client;

import com.sincrown.data.SinData;
import com.sincrown.network.SkillPressC2SPayload;
import com.sincrown.network.SkillReleaseC2SPayload;
import com.sincrown.sin.SinType;
import com.sincrown.sloth.SlothBlink;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Use physical edges: a complete tap can occur between two client ticks. */
final class SlothKeys {
    private record Press(int sequence, SinData.Binding binding) {}
    private static final Press[] held = new Press[SinCrownClient.SLOTS.size()];
    private static int sequence;
    static SlothBlink.Aim preview;

    private SlothKeys() {}

    static void key(InputEvent.Key event) {
        for (int i = 0; i < held.length; i++) {
            if (SinCrownClient.SLOTS.get(i).matches(event.getKey(), event.getScanCode())) edge(i, event.getAction());
        }
    }

    static void mouse(InputEvent.MouseButton.Post event) {
        for (int i = 0; i < held.length; i++) {
            if (SinCrownClient.SLOTS.get(i).matchesMouse(event.getButton())) edge(i, event.getAction());
        }
    }

    private static boolean active(Minecraft mc) {
        return mc.player != null && mc.player.isAlive() && !mc.player.isSpectator() && mc.isWindowActive()
                && mc.screen == null && !mc.isPaused() && SinCrownClient.player() != null && SinCrownClient.world() != null;
    }

    private static void edge(int i, int action) {
        var mc = Minecraft.getInstance();
        var player = SinCrownClient.player();
        var binding = player == null ? null : player.data().binding(i + 1);
        if (action == GLFW.GLFW_RELEASE) {
            if (held[i] != null) release(i, !active(mc) || !held[i].binding.equals(binding));
            return;
        }
        if (binding == null || binding.source() != SinType.SLOTH) return;
        // NeoForge posts after vanilla fills the click queue, including keyboard repeats.
        if (!SinCrownClient.SLOTS.get(i).consumeClick() || action != GLFW.GLFW_PRESS || held[i] != null || !active(mc)) return;
        held[i] = new Press(++sequence, binding);
        PacketDistributor.sendToServer(new SkillPressC2SPayload(i + 1, sequence));
    }

    private static void release(int i, boolean cancel) {
        var press = held[i];
        if (press.binding.id().equals("sloth_blink")) preview = null;
        held[i] = null;
        if (Minecraft.getInstance().getConnection() != null)
            PacketDistributor.sendToServer(new SkillReleaseC2SPayload(i + 1, press.sequence, cancel));
    }

    static void tick(Minecraft mc) {
        preview = null;
        for (int i = 0; i < held.length; i++) {
            if (held[i] != null && (!active(mc) || !SinCrownClient.SLOTS.get(i).isDown()
                    || !held[i].binding.equals(SinCrownClient.player().data().binding(i + 1)))) release(i, true);
            if (held[i] != null && held[i].binding.id().equals("sloth_blink") && SlothHud.holding(i + 1))
                preview = SlothBlink.aim(mc.player, true);
        }
    }

    static void cancel() {
        for (int i = 0; i < held.length; i++) if (held[i] != null) release(i, true);
    }

    static void clear() {
        preview = null;
        java.util.Arrays.fill(held, null);
        sequence = 0;
        for (var key : SinCrownClient.SLOTS) while (key.consumeClick()) { /* discard queued casts */ }
    }
}
