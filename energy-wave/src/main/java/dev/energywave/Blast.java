package dev.energywave;

import net.minecraft.util.math.Vec3d;

/** Blast math, kept free of Minecraft classes so it can be unit tested. */
final class Blast {
    static final int FULL_CHARGE = 60;

    /** 0..1 depending on how long right click was held. */
    static float charge(int ticks) { return Math.min(1f, (float) ticks / FULL_CHARGE); }

    /** Explosions hurt entities within 2x their power, so cap power by distance to keep the shooter out of range. */
    static float power(double distance, float wanted) { return (float) Math.min(wanted, (distance - 1) / 2); }

    /** Distance from p to the part of the ray start + dir * [from, to] (dir must be unit length). */
    static double distToSegment(Vec3d p, Vec3d start, Vec3d dir, double from, double to) {
        double t = Math.max(from, Math.min(to, p.subtract(start).dotProduct(dir)));
        return p.distanceTo(start.add(dir.multiply(t)));
    }
}
