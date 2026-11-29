package dev.grapplegear;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RopeTest {
    @Test
    void ropeKeepsSidewaysMomentumButStopsOutwardMotion() {
        Vec3d anchor = new Vec3d(0, 10, 0);
        assertEquals(new Vec3d(1, -1, 0), Rope.constrain(new Vec3d(1, -1, 0), Vec3d.ZERO, anchor, 11)); // slack: free
        assertEquals(new Vec3d(1, 0.5, 0), Rope.constrain(new Vec3d(1, -1, 0), Vec3d.ZERO, anchor, 9)); // taut: swing + catch up
        assertEquals(new Vec3d(0, 3, 0), Rope.constrain(new Vec3d(0, 3, 0), Vec3d.ZERO, anchor, 9)); // already rushing in
    }

    @Test
    void reelingShortensRopeDownToHang() {
        assertEquals(8 - Rope.REEL, Rope.reel(10, 8, true), 1e-9);
        assertEquals(8, Rope.reel(10, 8, false), 1e-9);
        assertEquals(Rope.HANG, Rope.reel(2, 1, true), 1e-9);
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
