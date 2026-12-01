package dev.casino;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/**
 * Three reels, three visible rows, five paylines (rows and diagonals). The bet is split over the five lines.
 * Payout table and strip are tuned for about 90% return plus the 2% that feeds the progressive jackpot
 * (exact over all 32^3 stops, checked by casino/payout.py), hit rate about 40%.
 */
public final class Slots {
    public static final int CHERRY = 0, LEMON = 1, BELL = 2, BAR = 3, SEVEN = 4, DIAMOND = 5;
    public static final String[] NAMES = {"Cherry", "Lemon", "Bell", "BAR", "Seven", "Diamond"};
    // Shared with the client so it can show the reels; order matters for the payout tuning.
    public static final int[] STRIP = {0, 1, 2, 0, 3, 1, 0, 4, 1, 2, 0, 3, 1, 5, 2, 0, 1, 3, 0, 2, 1, 4, 0, 3, 1, 2, 0, 5, 1, 4, 2, 3};
    public static final int[] TRIPLE = {6, 12, 25, 40, 120, 250}; // x line bet for three of a kind
    public static final int TWO_CHERRIES = 3; // first two symbols on a line
    public static final int[][] LINES = {{1, 1, 1}, {0, 0, 0}, {2, 2, 2}, {0, 1, 2}, {2, 1, 0}}; // row per reel; line 0 = middle
    public static final int[] BETS = {5, 10, 25, 50, 100, 500};

    public static int symbol(int stop, int row) { return STRIP[Math.floorMod(stop + row, STRIP.length)]; }

    /** Line payout in line bets: three of a kind, or two cherries from the left. */
    public static int lineWin(int[] stops, int[] line) {
        int a = symbol(stops[0], line[0]), b = symbol(stops[1], line[1]), c = symbol(stops[2], line[2]);
        if (a == b && b == c) return TRIPLE[a];
        return a == CHERRY && b == CHERRY ? TWO_CHERRIES : 0;
    }

    static void spin(ServerPlayerEntity p, long bet) {
        boolean allowed = false;
        for (int b : BETS) allowed |= b == bet;
        if (!allowed || !Casino.charge(p, bet, "Slots bet")) return;
        Casino.Pot pot = Casino.Pot.get(p);
        pot.amount += bet * 2 / 100;
        pot.markDirty();
        var r = p.getRandom();
        int[] stops = {r.nextInt(STRIP.length), r.nextInt(STRIP.length), r.nextInt(STRIP.length)};
        long win = 0;
        int mask = 0;
        for (int i = 0; i < LINES.length; i++) {
            int m = lineWin(stops, LINES[i]);
            if (m > 0) { win += bet / 5 * m; mask |= 1 << i; }
        }
        boolean jackpot = lineWin(stops, LINES[0]) == TRIPLE[DIAMOND]; // three diamonds on the middle line
        if (jackpot) {
            win += pot.amount;
            p.server.getPlayerManager().broadcast(Text.literal("JACKPOT! " + p.getName().getString() + " won $" + pot.amount + " on the slots!")
                    .formatted(Formatting.GOLD, Formatting.BOLD), false);
            pot.amount = Casino.Pot.SEED;
        }
        Casino.pay(p, win, jackpot ? "Slots JACKPOT" : "Slots win");
        var buf = PacketByteBufs.create();
        for (int s : stops) buf.writeByte(s);
        buf.writeLong(win);
        buf.writeByte(mask);
        buf.writeBoolean(jackpot);
        buf.writeLong(Casino.balance(p));
        buf.writeLong(pot.amount);
        ServerPlayNetworking.send(p, dev.money.Packet.of(Casino.SLOT_RESULT, buf));
    }
}
