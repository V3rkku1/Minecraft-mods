package dev.energywave;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BlastTest {
    @Test
    void shooterStaysOutOfBlastRange() {
        for (double d = 1; d <= 64; d += 0.25) assertTrue(Blast.power(d, 10) * 2 < d, "d=" + d);
        assertEquals(10, Blast.power(64, 10));
        assertEquals(1, Blast.charge(60));
        assertEquals(1, Blast.charge(500));
    }
}
