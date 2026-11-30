package dev.money;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BankTest {
    @Test
    void breakdownUsesBiggestBillsFirst() {
        assertArrayEquals(new int[]{1, 1, 1, 2}, Bank.breakdown(127)); // 100 + 20 + 5 + 1 + 1
        assertArrayEquals(new int[]{0, 0, 0, 0}, Bank.breakdown(0));
        assertArrayEquals(new int[]{3, 0, 0, 0}, Bank.breakdown(300));
    }

    @Test
    void taxRoundsDown() {
        assertEquals(95, Bank.afterTax(100));
        assertEquals(19, Bank.afterTax(20)); // tax 1
        assertEquals(19, Bank.afterTax(19)); // tax 0.95 rounds to 0
        assertEquals(1, Bank.afterTax(1));
    }
}
