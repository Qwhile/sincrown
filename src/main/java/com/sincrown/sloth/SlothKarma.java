package com.sincrown.sloth;

import com.sincrown.data.SinData;
import com.sincrown.sin.KarmaWindow;
import com.sincrown.sin.SinEngine;
import com.sincrown.sin.SinTargets;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.attachment.AttachmentType;
import static com.sincrown.sin.SinType.SLOTH;

public final class SlothKarma {
    private static final Supplier<AttachmentType<KarmaWindow>> WINDOW = SinData.TYPES.register("sloth_karma",
            () -> AttachmentType.builder(KarmaWindow::new).serialize(KarmaWindow.CODEC).copyOnDeath().build());
    private static final Supplier<AttachmentType<SlothKarma>> FIRST = SinData.TYPES.register("sloth_opener",
            () -> AttachmentType.builder(SlothKarma::new).build());
    private UUID owner;
    static void register() {}
    public static void award(ServerPlayer p, int points) {
        if (points <= 0 || !p.server.isSameThread() || p.isRemoved() || !p.isAlive() || p.isSpectator()
                || !SlothState.awake(p)) return;
        int paid = p.getData(WINDOW).claim(SlothState.now(p), points);
        if (paid > 0) SinEngine.karma(p, SLOTH, paid, true);
    }
    /** Every real hit closes the previous window, including other players and environmental damage. */
    static boolean opener(LivingEntity target, ServerPlayer p, boolean fresh) {
        boolean second = p != null && target.hasData(FIRST) && p.getUUID().equals(target.getData(FIRST).owner);
        if (target.hasData(FIRST)) target.removeData(FIRST);
        if (p == null || !SlothState.awake(p) || !SinTargets.rewards(p, target)) return false;
        if (fresh && target.isAlive()) target.getData(FIRST).owner = p.getUUID();
        return !target.isAlive() && (fresh || second);
    }
}
