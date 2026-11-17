package dev.energywave;

import net.minecraft.util.math.Vec3d;

/** Beam timing and blast math, kept free of Minecraft registries so it can be unit tested. */
final class Blast {
    /** Ticks of holding right click: charge first, then the beam fires for up to MAX_FIRE ticks. */
    static final int CHARGE = 40, MAX_FIRE = 100;
    static final double SPEED = 4, RANGE = 64;

    /** 0..1 how far the charge is. */
    static float charge(float ticks) { return Math.min(1f, ticks / CHARGE); }

    /** The beam shoots forward SPEED blocks per tick until it reaches what it hits. */
    static double length(float fireTicks, double hit) { return Math.min(hit, (fireTicks + 1) * SPEED); }

    /** Explosions hurt entities within 2x their power, so cap power by distance to keep the shooter out of range. */
    static float power(double distance, float wanted) { return (float) Math.min(wanted, (distance - 1) / 2); }

    /** Distance from p to the part of the ray start + dir * [from, to] (dir must be unit length). */
    static double distToSegment(Vec3d p, Vec3d start, Vec3d dir, double from, double to) {
        double t = Math.max(from, Math.min(to, p.subtract(start).dotProduct(dir)));
        return p.distanceTo(start.add(dir.multiply(t)));
    }
}
