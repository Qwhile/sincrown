package com.sincrown.sin;

import java.util.EnumMap;
import java.util.Map;

/** Identity is stable across data pack reloads. Skill definitions are held separately. */
public record SinPath(SinType type, boolean implemented, int shadow, int accent, int highlight) {
    private static final Map<SinType, SinPath> REGISTRY = register(
            new SinPath(SinType.GLUTTONY, false, 0x51250C, 0xE88530, 0xFFDE99),
            new SinPath(SinType.SLOTH, false, 0x182955, 0x609AE8, 0xC8EAFF),
            new SinPath(SinType.GREED, false, 0x58400A, 0xEDBF38, 0xFFF6B0),
            new SinPath(SinType.LUST, false, 0x591735, 0xEF528A, 0xFFCCD9),
            new SinPath(SinType.ENVY, true, 0x0F5C42, 0x2AD69F, 0xB8FFF0),
            new SinPath(SinType.WRATH, false, 0x61131A, 0xE34238, 0xFFC7B2),
            new SinPath(SinType.PRIDE, false, 0x381654, 0xA071E4, 0xF2D6FF));

    private static Map<SinType, SinPath> register(SinPath... paths) {
        var registry = new EnumMap<SinType, SinPath>(SinType.class);
        for (var path : paths) {
            if (registry.put(path.type, path) != null) throw new IllegalStateException("Duplicate " + path.type);
        }
        if (registry.size() != SinType.values().length) throw new IllegalStateException("Missing sin path");
        return Map.copyOf(registry);
    }

    public static SinPath get(SinType type) {
        return REGISTRY.get(type);
    }

    public String translationKey() {
        return "path.sincrown." + type.getSerializedName();
    }
}
