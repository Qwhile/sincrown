package com.sincrown.sin;

import com.mojang.serialization.Codec;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.util.StringRepresentable;

public enum SinType implements StringRepresentable {
    GLUTTONY, SLOTH, GREED, LUST, ENVY, WRATH, PRIDE;

    public static final Codec<SinType> CODEC = StringRepresentable.fromValues(SinType::values);

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<SinType> parse(String id) {
        return Arrays.stream(values()).filter(type -> type.getSerializedName().equals(id)).findFirst();
    }
}
