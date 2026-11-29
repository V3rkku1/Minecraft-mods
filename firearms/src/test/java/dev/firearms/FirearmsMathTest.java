package dev.firearms;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FirearmsMathTest {
    private static final GunItem.Spec SPEC = new GunItem.Spec(7, 16, 5, false, 44, 20, 80, 0, 0, 0, 1, null, null);

    @Test
    void damageFallsOffToHalfAndHeadshotsDouble() {
        assertEquals(16, SPEC.damageAt(10, false));
        assertEquals(32, SPEC.damageAt(10, true));
        assertEquals(12, SPEC.damageAt(50, false), 1e-4);
        assertEquals(8, SPEC.damageAt(500, false), 1e-4);
    }

    @Test
    void reloadMagazineLeavesAndComesBack() {
        assertEquals(0, Anim.mag(0.1f, 30));
        assertEquals(-30, Anim.mag(0.4f, 30));
        assertTrue(Anim.mag(0.67f, 30) < 0);
        assertEquals(0, Anim.mag(0.8f, 30));
        assertEquals(0, Anim.tilt(-1));
        assertEquals(1, Anim.tilt(0.5f));
        assertEquals(1, Anim.rack(0.85f), 1e-4);
        assertEquals(0, Anim.rack(0.95f));
    }

    @Test
    void knifeOpensOnEquipAndInspectFlips() {
        assertEquals(180, Anim.handles(0, -1));
        assertEquals(0, Anim.handles(1, -1));
        assertEquals(180, Anim.handles(1, 0.25f), 1e-3);
        assertEquals(0, Anim.handles(1, 0.5f), 1e-3);
    }
}
