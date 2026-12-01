package dev.casino;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.network.ServerPlayerEntity;

/** European single-zero roulette (house edge 2.7%). Bets: {type, value, amount}. */
public final class Roulette {
    public static final int STRAIGHT = 0, RED = 1, BLACK = 2, ODD = 3, EVEN = 4, LOW = 5, HIGH = 6, DOZEN = 7, COLUMN = 8;
    public static final int[] WHEEL = {0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23, 10, 5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26};
    static final int MAX_BETS = 60, MAX_CHIP = 100_000;

    public static boolean red(int n) {
        return switch (n) { case 1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36 -> true; default -> false; };
    }

    /** What a bet returns (stake included) when n comes up; 0 if it loses. */
    public static int returns(int type, int value, int n) {
        boolean z = n == 0;
        return switch (type) {
            case STRAIGHT -> n == value ? 36 : 0;
            case RED -> !z && red(n) ? 2 : 0;
            case BLACK -> !z && !red(n) ? 2 : 0;
            case ODD -> !z && n % 2 == 1 ? 2 : 0;
            case EVEN -> !z && n % 2 == 0 ? 2 : 0;
            case LOW -> n >= 1 && n <= 18 ? 2 : 0;
            case HIGH -> n >= 19 ? 2 : 0;
            case DOZEN -> !z && (n - 1) / 12 + 1 == value ? 3 : 0;
            case COLUMN -> !z && (n - 1) % 3 + 1 == value ? 3 : 0;
            default -> 0;
        };
    }

    static boolean valid(int type, int value) {
        return switch (type) {
            case STRAIGHT -> value >= 0 && value <= 36;
            case DOZEN, COLUMN -> value >= 1 && value <= 3;
            case RED, BLACK, ODD, EVEN, LOW, HIGH -> value == 0;
            default -> false;
        };
    }

    static int[][] read(PacketByteBuf b) {
        int n = b.readVarInt();
        if (n < 0 || n > MAX_BETS) return new int[0][];
        int[][] bets = new int[n][];
        for (int i = 0; i < n; i++) bets[i] = new int[]{b.readByte(), b.readByte(), b.readVarInt()};
        return bets;
    }

    static void spin(ServerPlayerEntity p, int[][] bets) {
        if (bets == null || bets.length == 0) return;
        long total = 0;
        for (int[] b : bets) {
            if (!valid(b[0], b[1]) || b[2] < 1 || b[2] > MAX_CHIP) return;
            total += b[2];
        }
        if (!Casino.charge(p, total, "Roulette bets")) return;
        int n = p.getRandom().nextInt(37);
        long win = 0;
        for (int[] b : bets) win += (long) b[2] * returns(b[0], b[1], n);
        Casino.pay(p, win, "Roulette win (" + n + ")");
        var buf = PacketByteBufs.create();
        buf.writeByte(n);
        buf.writeLong(win);
        buf.writeLong(Casino.balance(p));
        ServerPlayNetworking.send(p, dev.money.Packet.of(Casino.ROULETTE_RESULT, buf));
    }
}
