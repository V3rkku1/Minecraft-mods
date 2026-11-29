package dev.firearms;

/** Animation curves (pure math, unit tested). p is reload progress 0..1. */
public final class Anim {
    public static float smooth(float x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }

    /** How far the gun is tilted for the reload (0..1): rolls in, holds, rolls back. */
    public static float tilt(float p) { return p < 0 ? 0 : smooth(Math.min(p / 0.15f, (1 - p) / 0.15f)); }

    /** Magazine offset in model pixels (negative = down): drops out, a new one comes up and is pushed home. */
    public static float mag(float p, float drop) {
        if (p < 0.15f || p >= 0.7f) return 0;
        if (p < 0.3f) { float q = (p - 0.15f) / 0.15f; return -drop * q * q; }
        if (p < 0.5f) return -drop;
        if (p < 0.65f) return -drop + (drop - 3) * smooth((p - 0.5f) / 0.15f);
        return -3 * (1 - (p - 0.65f) / 0.05f);
    }

    /** Slide/bolt pulled back (0..1) at the end of the reload, then released. */
    public static float rack(float p) {
        if (p < 0.75f || p > 0.88f) return 0;
        return p < 0.85f ? (p - 0.75f) / 0.1f : 1 - (p - 0.85f) / 0.03f;
    }

    /** Butterfly knife handle angle in degrees (180 = folded over the blade, 0 = open in the hand). */
    public static float handles(float equip, float inspect) {
        if (equip < 1) return 180 * (1 - smooth(equip));
        if (inspect >= 0 && inspect < 1) { float s = (float) Math.sin(2 * Math.PI * inspect); return 180 * s * s; }
        return 0;
    }
}
