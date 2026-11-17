package dev.grapplegear;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RopeTest {
    @Test
    void pullsTowardAnchor() {
        Vec3d v = Rope.pull(Vec3d.ZERO, Vec3d.ZERO, new Vec3d(0, 20, 0));
        assertEquals(Rope.PULL, v.y, 1e-9);
        assertEquals(0, v.x, 1e-9);
    }

    @Test
    void hangsNearAnchor() {
        assertEquals(new Vec3d(0, 0.08, 0), Rope.pull(new Vec3d(1, 1, 1), Vec3d.ZERO, new Vec3d(1, 0, 0)));
    }

    @Test
    void capsSpeed() {
        assertEquals(Rope.MAX_SPEED, Rope.cap(new Vec3d(10, 0, 0)).length(), 1e-9);
        assertEquals(new Vec3d(1, 0, 0), Rope.cap(new Vec3d(1, 0, 0)));
    }

    @Test
    void gasBurnsWhileReelingAndRefillsOnGround() {
        assertEquals(100 - 2 * Rope.GAS_PER_HOOK, Rope.gas(100, 2, false), 1e-6);
        assertEquals(0, Rope.gas(0.1f, 2, false));
        assertEquals(Rope.GAS_MAX, Rope.gas(99.5f, 0, true));
    }

    @Test
    void bladeMomentum() {
        assertEquals(0, Rope.momentum(0));
        assertEquals(6, Rope.momentum(1));
        assertEquals(10, Rope.momentum(5));
    }
}
