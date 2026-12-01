package dev.casino;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

import static dev.casino.Ui.*;

/** Blackjack table: cards slide out of the shoe and flip over, hand totals, and a result banner when the hand is done. */
class BlackjackScreen extends Screen {
    static final int W = 360, H = 236, CARD_W = 30, CARD_H = 42, DEAL = 400; // ms between cards
    static final String[] RANKS = {"A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"}, SUITS = {"♠", "♥", "♦", "♣"};

    /** A card on the table: value (-1 = face down), when it starts sliding in, and when it was turned over. */
    static final class Card {
        int value;
        long dealt, flipped = -1;
        Card(int value, long dealt) { this.value = value; this.dealt = dealt; }
    }

    long balance, shownBalance, bet, win, doneAt = Long.MAX_VALUE;
    boolean active;
    String result = "";
    int chip = 1, x, y;
    final List<Card> player = new ArrayList<>(), dealer = new ArrayList<>();
    long queue; // time the next card may arrive
    boolean newHand; // we asked for a deal: the next state starts a fresh hand
    Btn deal, hit, stand, dbl;

    BlackjackScreen(long balance) {
        super(Text.literal("Blackjack"));
        this.balance = shownBalance = balance;
    }

    @Override public boolean shouldPause() { return false; }

    static long ms() { return net.minecraft.util.Util.getMeasuringTimeMs(); }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = (height - H) / 2;
        int by = y + H - 28;
        deal = addDrawableChild(new Btn(x + W - 92, by, 82, 20, "DEAL", RED, b -> {
            if (Blackjack.BETS[chip] > balance) { sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f); return; }
            newHand = true;
            CasinoClient.act(Casino.BLACKJACK, "deal", Blackjack.BETS[chip], null);
        }));
        hit = addDrawableChild(new Btn(x + W - 230, by, 62, 20, "HIT", 0xFF1F7A3A, b -> CasinoClient.act(Casino.BLACKJACK, "hit", 0, null)));
        stand = addDrawableChild(new Btn(x + W - 162, by, 62, 20, "STAND", 0xFF8A6A10, b -> CasinoClient.act(Casino.BLACKJACK, "stand", 0, null)));
        dbl = addDrawableChild(new Btn(x + W - 94, by, 84, 20, "DOUBLE", 0xFF20507A, b -> CasinoClient.act(Casino.BLACKJACK, "double", 0, null)));
    }

    void state(long bet, boolean active, List<Integer> p, List<Integer> d, String result, long win, long newBalance) {
        long now = Math.max(ms(), queue);
        if (newHand || player.isEmpty()) {
            newHand = false; // new hand: deal player, dealer, player, dealer
            player.clear(); dealer.clear();
            for (int i = 0; i < 2; i++) {
                player.add(new Card(p.get(i), now + (i * 2L) * DEAL));
                dealer.add(new Card(d.get(i), now + (i * 2L + 1) * DEAL));
            }
            now += 4L * DEAL;
            doneAt = Long.MAX_VALUE;
        }
        for (int i = player.size(); i < p.size(); i++) { player.add(new Card(p.get(i), now)); now += DEAL; }
        // reveal the hole card, then deal the dealer's extra cards one by one
        if (dealer.size() > 1 && dealer.get(1).value == -1 && d.get(1) != -1) {
            dealer.get(1).value = d.get(1);
            dealer.get(1).flipped = now;
            now += DEAL;
        }
        for (int i = dealer.size(); i < d.size(); i++) { dealer.add(new Card(d.get(i), now)); now += DEAL; }
        queue = now;
        this.bet = bet;
        this.active = active;
        this.result = result;
        this.win = win;
        if (!active) { doneAt = now; balance = newBalance; }
        else { balance = newBalance; shownBalance = newBalance; }
    }

    static List<Integer> shown(List<Card> cards, long t) {
        List<Integer> v = new ArrayList<>();
        for (Card c : cards) if (c.dealt <= t && c.value >= 0 && (c.flipped < 0 || c.flipped + 150 <= t)) v.add(c.value);
        return v;
    }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        renderBackground(g, mx, my, delta);
        long t = ms();
        boolean dealing = t < queue;
        // felt table with a padded rail along the top
        g.fill(x - 3, y - 3, x + W + 3, y + H + 3, 0xFF3A1E0C);
        g.fillGradient(x, y, x + W, y + H, 0xFF14834A, 0xFF0A4D2A);
        arc(g, x + W / 2f, y - 140, 205, 215, 0.35f, (float) Math.PI - 0.35f, 0xFF5A3010);
        arc(g, x + W / 2f, y - 140, 203, 205, 0.35f, (float) Math.PI - 0.35f, GOLD);
        boolean banner = !active && !result.isEmpty() && t >= doneAt;
        if (!banner) {
            text(g, textRenderer, "BLACKJACK PAYS 3 TO 2", x + W / 2f, y + 98, 0.9f, 0xC0F5C542, true);
            text(g, textRenderer, "Dealer stands on 17", x + W / 2f, y + 108, 0.7f, 0x90FFFFFF, true);
        }
        // the shoe
        g.fill(x + W - 46, y + 10, x + W - 10, y + 40, 0xFF3A1010);
        drawBack(g, x + W - 40, y + 6);

        hand(g, dealer, y + 30, t, "DEALER");
        hand(g, player, y + 128, t, "YOU");

        // bet circle with chips
        circle(g, x + 40, y + 150, 18, 0x30FFFFFF);
        arc(g, x + 40, y + 150, 17, 18, 0, (float) (Math.PI * 2), GOLD);
        if (bet > 0 && (active || t < doneAt + 3000)) chip(g, textRenderer, x + 40, y + 150, 12, bet);

        if (banner) {
            float fit = Math.min(2f, (W - 100f) / textRenderer.getWidth(result)); // long results like "DEALER BUSTS - YOU WIN" shrink to fit
            float s = fit * Math.min(1, (t - doneAt) / 200f) * (1 + 0.05f * (float) Math.sin(t / 90.0));
            boolean good = win > bet || result.startsWith("BLACKJACK"), push = win == bet && win > 0;
            int col = good ? 0xFF7CFF9C : push ? 0xFFFFE070 : 0xFFFF6A6A;
            g.fill(x + 40, y + 84, x + W - 40, y + 118, 0xB0000000);
            text(g, textRenderer, result, x + W / 2f, y + 98 - 5 * s, s, col, true);
            if (win > 0) text(g, textRenderer, (push ? "Bet returned " : "You win ") + $(win), x + W / 2f, y + 108, 0.9f, col, true);
            if (shownBalance != balance) {
                shownBalance = balance;
                sound(good ? SoundEvents.ENTITY_PLAYER_LEVELUP : push ? SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value() : SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), good ? 1.2f : 0.8f, 0.6f);
            }
        }

        led(g, textRenderer, x + 8, y + H - 28, 86, "BALANCE", $(shownBalance), LED);
        boolean betting = !active && !dealing;
        for (int i = 0; i < Blackjack.BETS.length && betting; i++) {
            float cx = x + 112 + i * 24, cy = y + H - 18 - (i == chip ? 3 : 0);
            if (i == chip) circle(g, cx, cy, 12, 0x80FFF2A8);
            chip(g, textRenderer, cx, cy, 10, Blackjack.BETS[i]);
        }
        deal.visible = betting;
        hit.visible = stand.visible = dbl.visible = active;
        hit.active = stand.active = !dealing;
        dbl.active = !dealing && player.size() == 2 && balance >= bet;
        Ui.widgets(this, g, mx, my, delta);
    }

    void hand(DrawContext g, List<Card> cards, int cy, long t, String who) {
        int total = cards.size(), cx0 = x + W / 2 - (total * (CARD_W + 4)) / 2;
        int shoeX = x + W - 40, shoeY = y + 6;
        for (int i = 0; i < total; i++) {
            Card c = cards.get(i);
            if (c.dealt > t) continue;
            float u = easeOutCubic((t - c.dealt) / 300f);
            float px = shoeX + (cx0 + i * (CARD_W + 4) - shoeX) * u, py = shoeY + (cy - shoeY) * u;
            float flip = 1; // horizontal squash while turning over
            boolean face = c.value >= 0 && (c.flipped < 0 || t >= c.flipped + 150);
            if (c.flipped >= 0 && t < c.flipped + 300) flip = Math.abs((t - c.flipped) / 150f - 1);
            g.getMatrices().push();
            g.getMatrices().translate(px + CARD_W / 2f, py, 0);
            g.getMatrices().scale(Math.max(0.05f, flip), 1, 1);
            g.getMatrices().translate(-CARD_W / 2f, 0, 0);
            if (face) drawFace(g, 0, 0, c.value);
            else drawBack(g, 0, 0);
            g.getMatrices().pop();
        }
        List<Integer> vis = shown(cards, t);
        if (!vis.isEmpty()) {
            int v = Blackjack.value(vis);
            String s = (v > 21 ? "BUST " : "") + v;
            int bxx = cx0 - 34;
            g.fill(bxx, cy + 14, bxx + 28, cy + 28, v > 21 ? 0xE0A01010 : 0xE0101010);
            g.drawCenteredTextWithShadow(textRenderer, s.length() > 3 ? String.valueOf(v) : s, bxx + 14, cy + 17, v == 21 ? GOLD : 0xFFFFFFFF);
        }
        text(g, textRenderer, who, x + W / 2f, cy - 10, 0.7f, 0xA0FFFFFF, true);
    }

    void drawFace(DrawContext g, int cx, int cy, int card) {
        int rank = card % 13, suit = card / 13 % 4, col = suit == 1 || suit == 2 ? 0xFFD01020 : 0xFF151515;
        g.fill(cx + 1, cy + 2, cx + CARD_W + 1, cy + CARD_H + 2, 0x60000000);
        g.fill(cx + 1, cy, cx + CARD_W - 1, cy + CARD_H, 0xFFFAFAFA);
        g.fill(cx, cy + 1, cx + CARD_W, cy + CARD_H - 1, 0xFFFAFAFA);
        g.drawBorder(cx, cy, CARD_W, CARD_H, 0xFFB0B0B0);
        g.drawText(textRenderer, RANKS[rank], cx + 3, cy + 3, col, false);
        g.drawText(textRenderer, SUITS[suit], cx + 3, cy + 12, col, false);
        text(g, textRenderer, SUITS[suit], cx + CARD_W / 2f + 2, cy + CARD_H / 2f - 4, 1.8f, col, true);
        if (rank >= 10) g.drawBorder(cx + 7, cy + 10, CARD_W - 14, CARD_H - 20, GOLD);
    }

    void drawBack(DrawContext g, int cx, int cy) {
        g.fill(cx + 1, cy + 2, cx + CARD_W + 1, cy + CARD_H + 2, 0x60000000);
        g.fill(cx, cy, cx + CARD_W, cy + CARD_H, 0xFFFAFAFA);
        g.fill(cx + 2, cy + 2, cx + CARD_W - 2, cy + CARD_H - 2, 0xFF9E1020);
        for (int i = 0; i < 8; i++)
            for (int j = 0; j < 6; j++)
                if ((i + j) % 2 == 0) g.fill(cx + 4 + j * 4, cy + 4 + i * 4 + 1, cx + 6 + j * 4, cy + 6 + i * 4 + 1, 0xFFC8303F);
        g.drawBorder(cx + 3, cy + 3, CARD_W - 6, CARD_H - 6, GOLD);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (!active)
            for (int i = 0; i < Blackjack.BETS.length; i++) {
                float cx = x + 112 + i * 24, cy = y + H - 18;
                if ((mx - cx) * (mx - cx) + (my - cy) * (my - cy) < 11 * 11) { chip = i; sound(SoundEvents.BLOCK_STONE_HIT, 2f, 0.5f); return true; }
            }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void tick() {
        // card slide sound as each card lands
        long t = ms();
        for (List<Card> h : List.of(player, dealer))
            for (Card c : h) if (c.dealt <= t && c.dealt > t - 50) sound(SoundEvents.ITEM_BOOK_PAGE_TURN, 1.4f, 0.7f);
    }
}
