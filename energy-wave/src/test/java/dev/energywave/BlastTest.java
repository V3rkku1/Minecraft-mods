package dev.energywave;

import net.minecraft.util.math.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlastTest {
    @Test
    void shooterStaysOutOfBlastRange() {
        for (double d = 1; d <= 64; d += 0.25) assertTrue(Blast.power(d, 10) * 2 < d, "d=" + d);
        assertEquals(10, Blast.power(64, 10));
        assertEquals(1, Blast.charge(Blast.CHARGE));
        assertEquals(0.5f, Blast.charge(Blast.CHARGE / 2f));
    }

    @Test
    void distanceToBeamSegment() {
        Vec3d o = Vec3d.ZERO, x = new Vec3d(1, 0, 0);
        assertEquals(2, Blast.distToSegment(new Vec3d(5, 2, 0), o, x, 0, 10), 1e-9); // beside the beam
        assertEquals(5, Blast.distToSegment(new Vec3d(-5, 0, 0), o, x, 0, 10), 1e-9); // behind the start
        assertEquals(3, Blast.distToSegment(new Vec3d(13, 0, 0), o, x, 0, 10), 1e-9); // past the end
    }

    @Test
    void beamGrowsUntilItHits() {
        assertEquals(Blast.SPEED, Blast.length(0, 50));
        assertEquals(50, Blast.length(100, 50));
    }
}
