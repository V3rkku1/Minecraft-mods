package dev.energywave;

/** Blast math, kept free of Minecraft classes so it can be unit tested. */
final class Blast {
    static final int FULL_CHARGE = 60;

    /** 0..1 depending on how long right click was held. */
    static float charge(int ticks) { return Math.min(1f, (float) ticks / FULL_CHARGE); }

    /** Explosions hurt entities within 2x their power, so cap power by distance to keep the shooter out of range. */
    static float power(double distance, float wanted) { return (float) Math.min(wanted, (distance - 1) / 2); }
}
