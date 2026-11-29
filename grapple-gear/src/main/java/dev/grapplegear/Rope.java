package dev.grapplegear;

import net.minecraft.util.math.Vec3d;

/** Hook physics, kept free of Minecraft registries so it can be unit tested. */
public final class Rope {
    public static final double RANGE = 48, HOOK_SPEED = 6, REEL = 0.6, HANG = 1.5, MAX_SPEED = 2.2, STEER = 0.05, BOOST = 1.1;
    public static final float GAS_MAX = 100, GAS_PER_HOOK = 0.25f, GAS_BOOST = 20, GAS_REFILL = 0.5f; // 10 s on the ground for a full tank, so canisters matter

    /** Rope length after one tick: slack is taken up, and reeling shortens it down to HANG. */
    public static double reel(double len, double dist, boolean reeling) {
        return Math.max(HANG, Math.min(len, dist) - (reeling ? REEL : 0));
    }

    /**
     * Keeps you within `len` of the anchor like a real rope: outward motion is cancelled and you're pulled in
     * to catch up with the rope, but sideways momentum is kept, so you swing in arcs instead of flying straight in.
     */
    public static Vec3d constrain(Vec3d vel, Vec3d from, Vec3d anchor, double len) {
        Vec3d to = anchor.subtract(from);
        double d = to.length();
        if (d <= len) return vel; // slack
        Vec3d n = to.multiply(1 / d);
        double radial = vel.dotProduct(n), want = Math.min(2, (d - len) * 0.5);
        return radial >= want ? vel : vel.add(n.multiply(want - radial));
    }

    public static Vec3d cap(Vec3d v) {
        double s = v.length();
        return s > MAX_SPEED ? v.multiply(MAX_SPEED / s) : v;
    }

    /** Gas after one tick: each reeling hook burns some, standing on the ground refills it. */
    public static float gas(float gas, int reeling, boolean onGround) {
        return Math.max(0, Math.min(GAS_MAX, gas - reeling * GAS_PER_HOOK + (onGround ? GAS_REFILL : 0)));
    }

    /** Bonus blade damage from speed (blocks per tick), in half-heart steps so it doesn't resync every tick. */
    public static double momentum(double speed) { return Math.min(10, Math.round(speed * 12) / 2.0); }
}
