package dev.casino;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.*;

/**
 * Blackjack against the dealer, six-deck shoe. Dealer stands on all 17s, blackjack pays 3:2, double on the first two
 * cards. Cards are 0..51: rank = card % 13 (0 = ace, 10..12 = J Q K), suit = card / 13.
 */
public final class Blackjack {
    public static final int[] BETS = {5, 10, 25, 50, 100, 500};

    static final class Game {
        final List<Integer> shoe = new ArrayList<>(), player = new ArrayList<>(), dealer = new ArrayList<>();
        long bet, win;
        boolean active;
        String result = "";
    }

    static final Map<UUID, Game> games = new HashMap<>();

    /** Best total: aces count 11 unless that busts. */
    public static int value(List<Integer> hand) {
        int sum = 0, aces = 0;
        for (int c : hand) {
            int r = c % 13;
            if (r == 0) aces++;
            sum += r == 0 ? 11 : Math.min(10, r + 1);
        }
        while (sum > 21 && aces-- > 0) sum -= 10;
        return sum;
    }

    static boolean blackjack(List<Integer> hand) { return hand.size() == 2 && value(hand) == 21; }

    static int draw(Game g, ServerPlayerEntity p) {
        if (g.shoe.isEmpty()) {
            for (int i = 0; i < 6 * 52; i++) g.shoe.add(i % 52);
            Collections.shuffle(g.shoe, new Random(p.getRandom().nextLong()));
        }
        return g.shoe.remove(g.shoe.size() - 1);
    }

    static void act(ServerPlayerEntity p, String action, long amount) {
        Game g = games.computeIfAbsent(p.getUuid(), k -> new Game());
        switch (action) {
            case "deal" -> {
                if (g.active || Arrays.stream(BETS).noneMatch(b -> b == amount)) return;
                if (g.shoe.size() < 60) g.shoe.clear(); // reshuffle before the shoe runs low
                if (!Casino.charge(p, amount, "Blackjack bet")) return;
                g.bet = amount; g.win = 0; g.result = ""; g.active = true;
                g.player.clear(); g.dealer.clear();
                g.player.add(draw(g, p)); g.dealer.add(draw(g, p)); g.player.add(draw(g, p)); g.dealer.add(draw(g, p));
                if (blackjack(g.player) || blackjack(g.dealer)) finish(g, p);
            }
            case "hit" -> {
                if (!g.active) return;
                g.player.add(draw(g, p));
                if (value(g.player) >= 21) stand(g, p);
            }
            case "stand" -> { if (g.active) stand(g, p); }
            case "double" -> {
                if (!g.active || g.player.size() != 2 || !Casino.charge(p, g.bet, "Blackjack double")) return;
                g.bet *= 2;
                g.player.add(draw(g, p));
                stand(g, p);
            }
            default -> { return; }
        }
        send(p);
    }

    static void stand(Game g, ServerPlayerEntity p) {
        if (value(g.player) <= 21) while (value(g.dealer) < 17) g.dealer.add(draw(g, p));
        finish(g, p);
    }

    static void finish(Game g, ServerPlayerEntity p) {
        int pv = value(g.player), dv = value(g.dealer);
        boolean pbj = blackjack(g.player), dbj = blackjack(g.dealer);
        if (pbj && !dbj) { g.win = g.bet * 5 / 2; g.result = "BLACKJACK!"; }
        else if (pbj) { g.win = g.bet; g.result = "PUSH"; }
        else if (dbj) g.result = "DEALER BLACKJACK";
        else if (pv > 21) g.result = "BUST";
        else if (dv > 21) { g.win = g.bet * 2; g.result = "DEALER BUSTS - YOU WIN"; }
        else if (pv > dv) { g.win = g.bet * 2; g.result = "YOU WIN"; }
        else if (pv == dv) { g.win = g.bet; g.result = "PUSH"; }
        else g.result = "DEALER WINS";
        g.active = false;
        Casino.pay(p, g.win, "Blackjack " + g.result.toLowerCase(Locale.ROOT));
    }

    static void leave(ServerPlayerEntity p) {
        Game g = games.remove(p.getUuid());
        if (g != null && g.active) stand(g, p);
    }

    static void send(ServerPlayerEntity p) {
        Game g = games.get(p.getUuid());
        if (g == null) return;
        var buf = PacketByteBufs.create();
        buf.writeLong(g.bet);
        buf.writeBoolean(g.active);
        buf.writeVarInt(g.player.size());
        for (int c : g.player) buf.writeByte(c);
        buf.writeVarInt(g.dealer.size());
        for (int i = 0; i < g.dealer.size(); i++) buf.writeByte(g.active && i == 1 ? -1 : g.dealer.get(i)); // hole card stays hidden
        buf.writeString(g.result);
        buf.writeLong(g.win);
        buf.writeLong(Casino.balance(p));
        ServerPlayNetworking.send(p, dev.money.Packet.of(Casino.BJ_STATE, buf));
    }
}
