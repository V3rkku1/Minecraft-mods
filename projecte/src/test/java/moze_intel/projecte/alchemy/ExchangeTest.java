package moze_intel.projecte.alchemy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExchangeTest {
    @Test
    void equalExchange() {
        // 10 iron (256 each) -> diamonds (8192): not enough
        assertEquals(0, Exchange.plan(new long[]{256}, new int[]{10}, 8192, false, 64).made());
        // 64 iron = 16384 -> 2 diamonds, all 64 used
        var p = Exchange.plan(new long[]{256}, new int[]{64}, 8192, false, 64);
        assertEquals(2, p.made());
        assertArrayEquals(new int[]{64}, p.used());
        // 40 cobble + 5 coal (32) = 200 -> 6 logs (32 each = 192): cobble used first, then coal
        p = Exchange.plan(new long[]{1, 32}, new int[]{40, 5}, 32, false, 64);
        assertEquals(6, p.made());
        assertArrayEquals(new int[]{40, 5}, p.used());
        // only what is needed is used up: 100 cobble -> 3 logs uses 96
        p = Exchange.plan(new long[]{1}, new int[]{100}, 32, false, 64);
        assertArrayEquals(new int[]{96}, p.used());
    }

    @Test
    void stoneDoublesValueAndCapsAt64() {
        var p = Exchange.plan(new long[]{256}, new int[]{32}, 8192, true, 64); // 32 iron count as 64
        assertEquals(2, p.made());
        assertArrayEquals(new int[]{32}, p.used());
        assertEquals(64, Exchange.plan(new long[]{8192}, new int[]{64}, 1, false, 64).made());
        // never more than one stack of the output: swords stack to 1
        p = Exchange.plan(new long[]{8192}, new int[]{3}, 100, false, 1);
        assertEquals(1, p.made());
        assertArrayEquals(new int[]{1}, p.used());
    }
}
