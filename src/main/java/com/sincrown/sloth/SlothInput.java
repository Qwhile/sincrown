package com.sincrown.sloth;

import com.sincrown.data.SinData;
import com.sincrown.registry.ModSounds;
import com.sincrown.registry.SlothItems;
import com.sincrown.sin.SinEngine;
import com.sincrown.skill.SkillTrees;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import static com.sincrown.sin.SinType.SLOTH;
import static com.sincrown.sloth.SlothState.*;

/** A release must match the exact server-side press, not just the current slot. */
public final class SlothInput {
    private SlothInput() {}
    record Hold(int slot, int sequence, String id, long start, ItemStack hammer) {
        int elapsed(ServerPlayer p) { return Math.clamp(now(p) - start, 0, 41); }
        boolean valid(ServerPlayer p) {
            return id.equals(allowed(p, slot)) && (hammer == null || hammer == p.getMainHandItem()
                    && hammer.is(SlothItems.HAMMER.get()) && hammer.getOrDefault(SlothItems.ENERGY.get(), 0) >= 20);
        }
    }
    private static String allowed(ServerPlayer p, int slot) {
        if (p.isRemoved() || !p.isAlive() || p.isSpectator() || slot < 1 || slot > 4) return null;
        var d = p.getData(SinData.PLAYER);
        var binding = d.binding(slot);
        if (binding == null || binding.source() != SLOTH) return null;
        var id = binding.id();
        var node = SkillTrees.get(SLOTH).get(id);
        var path = d.paths().get(SLOTH);
        boolean free = com.sincrown.command.SinCommands.noCooldown(p.getUUID());
        if (node == null || node.slot() == 0 || !id.equals(node.action()) || (slot == 4) != (node.slot() == 4)
                || !free && path.cooldowns().getOrDefault(id, 0L) > now(p)) return null;
        return switch (d.skillMode(SLOTH, id)) {
            case MAIN -> d.eligible(SLOTH, node) && path.canCast(node, node.slot(), free ? Long.MAX_VALUE : now(p)) ? id : null;
            case CROSS -> slot < 4 ? id : null;
            case NONE -> null;
        };
    }
    public static boolean press(ServerPlayer p, int slot, int sequence) {
        if (!p.server.isSameThread()) return false;
        var s = of(p);
        if (s.hold != null || s.hasSequence && sequence - s.sequence <= 0) return false;
        if (slot == 4 && ultimate(p)) {
            var data = p.getData(SinData.PLAYER);
            if (!p.isAlive() || p.isRemoved() || p.isSpectator() || !data.hasSlumber() || data.main().orElse(null) != SLOTH) return false;
            s.sequence = sequence;
            s.hasSequence = true;
            SlothCombat.finish(p);
            return true;
        }
        if (now(p) < s.lockUntil) return false;
        String id = allowed(p, slot);
        if (id == null) return false;
        s.hasSequence = true;
        s.sequence = sequence;
        s.hold = new Hold(slot, sequence, id, now(p), null);
        sync(p);
        return true;
    }
    public static boolean release(ServerPlayer p, int slot, int sequence, boolean cancel) {
        if (!p.server.isSameThread()) return false;
        var h = of(p).hold;
        return h != null && h.hammer == null && h.slot == slot && h.sequence == sequence && finish(p, h, cancel);
    }
    public static boolean beginHammer(ServerPlayer p, ItemStack stack) {
        if (!p.server.isSameThread() || of(p).hold != null || now(p) < of(p).lockUntil) return false;
        for (int slot = 1; slot <= 3; slot++) {
            var h = new Hold(slot, 0, "heavy_slump", now(p), stack);
            if (!h.valid(p)) continue;
            of(p).hold = h;
            enter(p);
            return true;
        }
        return false;
    }
    public static void releaseHammer(ServerPlayer p, ItemStack stack) {
        if (!p.server.isSameThread()) return;
        var h = of(p).hold;
        if (h != null && h.hammer == stack) finish(p, h, false);
    }
    private static void enter(ServerPlayer p) {
        var s = of(p);
        if (s.stance) return;
        s.stance = true;
        s.still = 0;
        attributes(p);
        ModSounds.sloth(p, "stance");
        if (s.hold.id.equals("sloth_blink")) ModSounds.sloth(p, "mist");
        sync(p);
    }
    static void tick(ServerPlayer p) {
        var h = of(p).hold;
        int age = h.elapsed(p);
        if (!h.valid(p) || h.hammer != null && (!p.isUsingItem() || p.getUseItem() != h.hammer) || age > 40) {
            finish(p, h, true);
            return;
        }
        if (age >= 5) enter(p);
        if (age == 40) {
            finish(p, h, false);
            if (h.hammer != null && p.getUseItem() == h.hammer) p.stopUsingItem();
        } else if (of(p).stance && age % 4 == 1) SlothCombat.mist(p, h.id.equals("sloth_blink"));
    }
    private static boolean finish(ServerPlayer p, Hold h, boolean cancel) {
        var s = of(p);
        boolean success = false;
        try {
            if (cancel || !h.valid(p) || h.elapsed(p) > 40) return false;
            if (h.elapsed(p) >= 5) enter(p);
            s.releasing = true;
            success = SinEngine.cast(p, h.slot);
            return success;
        } finally {
            if (!success && s.stance) s.lockUntil = now(p) + 20;
            s.hold = null;
            s.stance = s.releasing = false;
            s.pain = 0;
            attributes(p);
            sync(p);
        }
    }
    public static boolean tappingSlump(ServerPlayer p) {
        var s = of(p);
        return s.releasing && s.casting && !s.stance && s.hold != null && s.hold.id.equals("heavy_slump");
    }
    public static boolean permits(ServerPlayer p, int slot) {
        var s = of(p);
        return s.hold == null || s.releasing && s.hold.slot == slot;
    }
}
