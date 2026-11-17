package dev.grapplegear;

import net.minecraft.util.math.Vec3d;

/** Hook physics, kept free of Minecraft registries so it can be unit tested. */
public final class Rope {
    public static final double RANGE = 48, HOOK_SPEED = 6, PULL = 0.2, HANG = 2, MAX_SPEED = 2.2, STEER = 0.04, BOOST = 1.1;
    public static final float GAS_MAX = 100, GAS_PER_HOOK = 0.25f, GAS_BOOST = 20, GAS_REFILL = 2;

    /** Velocity after one tick of reeling from `from` toward `anchor`. Close to the anchor you hang still instead of jittering. */
    public static Vec3d pull(Vec3d vel, Vec3d from, Vec3d anchor) {
        Vec3d to = anchor.subtract(from);
        double d = to.length();
        return d < HANG ? new Vec3d(0, 0.08, 0) : vel.add(to.multiply(PULL / d)); // 0.08 cancels next tick's gravity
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
