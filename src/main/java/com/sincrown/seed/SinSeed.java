package com.sincrown.seed;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sincrown.sin.SinType;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.Vec3;

/** A reserved wave target is already awakened, even before its wind-up begins. */
public record SinSeed(boolean rolled, Grade grade, boolean awakened, Optional<Hatch> hatch, long mistUntil) {
    public enum Grade implements StringRepresentable {
        NONE, INNOCENT, GUILTY, FALLEN, PRIME;

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
        public int duration() { return this == PRIME ? 36 : 28; }
    }

    // A nonempty origin is also the permanent recursion guard for a wave-born Prime.
    public record Hatch(SinType path, Optional<SinType> main, long start, Optional<Vec3> origin,
                        int delay, boolean wasInvulnerable) {
        static final Codec<Hatch> CODEC = RecordCodecBuilder.create(i -> i.group(
                SinType.CODEC.fieldOf("path").forGetter(Hatch::path),
                SinType.CODEC.optionalFieldOf("main").forGetter(Hatch::main),
                Codec.LONG.fieldOf("start").forGetter(Hatch::start),
                Vec3.CODEC.optionalFieldOf("origin").forGetter(Hatch::origin),
                Codec.intRange(0, 12).fieldOf("delay").forGetter(Hatch::delay),
                Codec.BOOL.fieldOf("was_invulnerable").forGetter(Hatch::wasInvulnerable)
        ).apply(i, Hatch::new));
    }

    public static final SinSeed UNROLLED = new SinSeed(false, Grade.NONE, false, Optional.empty(), 0);
    public static final Codec<SinSeed> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.fieldOf("rolled").forGetter(SinSeed::rolled),
            StringRepresentable.fromValues(Grade::values).fieldOf("grade").forGetter(SinSeed::grade),
            Codec.BOOL.fieldOf("awakened").forGetter(SinSeed::awakened),
            Hatch.CODEC.optionalFieldOf("hatch").forGetter(SinSeed::hatch),
            Codec.LONG.optionalFieldOf("mist_until", 0L).forGetter(SinSeed::mistUntil)
    ).apply(i, SinSeed::new));

    public static SinSeed dormant(Grade grade) {
        return new SinSeed(true, grade, false, Optional.empty(), 0);
    }

    public boolean sleeping() { return rolled && !awakened && grade != Grade.NONE; }
}
