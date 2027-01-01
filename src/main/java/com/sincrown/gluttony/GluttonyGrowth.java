package com.sincrown.gluttony;

final class GluttonyGrowth {
    static final int UNITS_PER_POINT = 1200;

    private GluttonyGrowth() {}

    static float conversion(int tastes) {
        return 1 + .05f * tastes + .15f * Math.max(0, tastes - 2);
    }

    static int frenzyTicks(int tastes, boolean relic) {
        return (relic ? 160 : 120) + (tastes >= 5 ? 40 : tastes >= 3 ? 20 : 0);
    }

    static int firstTaste(int nutrition, int tastes) {
        int base = 6 + 2 * Math.clamp(nutrition, 1, 11);
        return (base * (70 + 5 * tastes) + 50) / 100;
    }

    // A minute of uninterrupted eating earns the indicated rate. Charge the normal
    // server-side duration of this food, not elapsed time: no waiting bonus or lockout.
    static int mealUnits(int nutrition, int tastes, boolean combat, int ticks) {
        int rate = combat ? 20 + 2 * Math.clamp(nutrition, 2, 10) + 3 * tastes : 4 + tastes;
        return rate * Math.clamp(ticks, 1, 32);
    }
}
