package dev.casino;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static dev.casino.Roulette.*;
import static dev.casino.Ui.*;

/** European roulette: a real betting layout to drop chips on, and a spinning wheel with a ball that drops into the pocket. */
class RouletteScreen extends Screen {
    static final int W = 400, H = 240, CW = 15, CH = 22, SPIN_TIME = 6;
    static final long[] CHIPS = {1, 5, 25, 100, 500};
    static final float STEP = (float) (Math.PI * 2 / 37);
    static final String[] OUTSIDE = {"1-18", "EVEN", "RED", "BLACK", "ODD", "19-36"};
    static final int[] OUTSIDE_TYPE = {LOW, EVEN, Roulette.RED, BLACK, ODD, HIGH};

    long balance, shownBalance, win;
    int chip = 1, x, y, bx, by;
    final Map<Long, Long> bets = new LinkedHashMap<>(); // key = type << 8 | value
    Map<Long, Long> lastBets = new LinkedHashMap<>(), settled = new LinkedHashMap<>();
    final List<Integer> history = new ArrayList<>();
    float wheel = (float) (-Math.PI / 2), wheelFrom, spinStart = -100, lastFrame, ballRel;
    int result = -1, ticks;
    boolean waiting, spinning;
    Btn spinBtn;

    RouletteScreen(long balance) {
        super(Text.literal("Roulette"));
        this.balance = shownBalance = balance;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = (height - H) / 2;
        bx = x + 178;
        by = y + 44;
        addDrawableChild(new Btn(bx, y + H - 28, 56, 20, "CLEAR", 0xFF7A2020, b -> { if (!busy()) bets.clear(); }));
        addDrawableChild(new Btn(bx + 62, y + H - 28, 56, 20, "REBET", 0xFF20507A, b -> {
            if (busy() || lastBets.isEmpty()) return;
            bets.clear();
            bets.putAll(lastBets);
        }));
        spinBtn = addDrawableChild(new Btn(bx + 128, y + H - 30, 85, 24, "SPIN", Ui.RED, b -> spin()));
    }

    boolean busy() { return waiting || spinning; }

    long total() { return bets.values().stream().mapToLong(Long::longValue).sum(); }

    void spin() {
        if (busy() || bets.isEmpty()) return;
        if (total() > balance) { sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f); return; }
        waiting = true;
        lastBets = new LinkedHashMap<>(bets);
        balance -= total();
        shownBalance = balance;
        sound(SoundEvents.UI_BUTTON_CLICK, 0.8f, 0.6f);
        CasinoClient.act(Casino.ROULETTE, "spin", 0, bets);
    }

    void result(int n, long win, long newBalance) {
        waiting = false;
        spinning = true;
        result = n;
        this.win = win;
        balance = newBalance - win;
        spinStart = now();
        wheelFrom = wheel;
        ticks = 0;
        sound(SoundEvents.ENTITY_ITEM_PICKUP, 0.6f, 0.6f);
    }

    int pocket(int n) { for (int k = 0; k < WHEEL.length; k++) if (WHEEL[k] == n) return k; return 0; }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        renderBackground(g, mx, my, delta);
        float t = now(), u = Math.min(1, (t - spinStart) / SPIN_TIME), dt = Math.min(0.1f, t - lastFrame);
        lastFrame = t;
        float ballR, ballA;
        if (spinning) {
            wheel = wheelFrom + (float) (Math.PI * 2 * 3.4) * easeOutCubic(u);
            float ease = 1 - (float) Math.pow(1 - u, 4);
            float rel = pocket(result) * STEP - (float) (Math.PI * 2 * 9) * (1 - ease); // ball runs the other way, slowing into its pocket
            int crossed = (int) Math.floor(rel / STEP);
            if (crossed != ticks && u < 0.97f) { ticks = crossed; if (u > 0.55f) sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT, 2f, 0.3f); }
            ballRel = rel;
            ballR = u < 0.62f ? 75 : 62 + 13 * (1 - bounce((u - 0.62f) / 0.38f));
            if (u >= 1) finish();
        } else {
            wheel += dt * 0.25f;
            ballR = 62;
        }
        ballA = wheel + ballRel;

        // table
        g.fill(x - 3, y - 3, x + W + 3, y + H + 3, 0xFF4A2A10);
        g.fill(x - 1, y - 1, x + W + 1, y + H + 1, GOLD_DARK);
        g.fillGradient(x, y, x + W, y + H, 0xFF138A4A, 0xFF0A4F2A);
        text(g, textRenderer, "ROULETTE", x + 86, y + 6, 1.6f, GOLD, true);

        // wheel
        float cx = x + 86, cy = y + 122;
        circle(g, cx, cy + 3, 84, 0x60000000);
        arc(g, cx, cy, 72, 84, 0, (float) (Math.PI * 2), 0xFF5A3010);
        arc(g, cx, cy, 70, 72, 0, (float) (Math.PI * 2), GOLD);
        for (int k = 0; k < 37; k++) {
            float a = wheel + k * STEP;
            int n = WHEEL[k];
            arc(g, cx, cy, 52, 70, a - STEP / 2, a + STEP / 2, n == 0 ? 0xFF1E9E4A : red(n) ? 0xFFC0102A : 0xFF151515);
            arc(g, cx, cy, 52, 70, a + STEP / 2 - 0.008f, a + STEP / 2 + 0.008f, GOLD);
            g.getMatrices().push();
            g.getMatrices().translate(cx, cy, 0);
            g.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation(a + (float) Math.PI / 2));
            text(g, textRenderer, String.valueOf(n), 0, -68, 0.55f, 0xFFFFFFFF, true);
            g.getMatrices().pop();
        }
        arc(g, cx, cy, 50, 52, 0, (float) (Math.PI * 2), GOLD);
        circle(g, cx, cy, 50, 0xFF3A2010);
        circle(g, cx, cy, 36, 0xFF56331A);
        for (int s = 0; s < 4; s++) { // golden turret
            float a = wheel + s * (float) Math.PI / 2;
            line(g, cx, cy, cx + (float) Math.cos(a) * 28, cy + (float) Math.sin(a) * 28, 3, GOLD);
            circle(g, cx + (float) Math.cos(a) * 28, cy + (float) Math.sin(a) * 28, 3, GOLD);
        }
        circle(g, cx, cy, 8, GOLD);
        circle(g, cx - 2, cy - 2, 3, 0xA0FFFFFF);
        if (spinning || result >= 0) {
            float px = cx + (float) Math.cos(ballA) * ballR, py = cy + (float) Math.sin(ballA) * ballR;
            circle(g, px + 1, py + 1.5f, 3.4f, 0x80000000);
            circle(g, px, py, 3.4f, 0xFFF4F4F4);
            circle(g, px - 1, py - 1, 1.2f, 0xFFFFFFFF);
        }

        board(g, mx, my, t);

        // chips to choose from
        for (int i = 0; i < CHIPS.length; i++) {
            float chx = bx + 14 + i * 30, chy = by + 118 - (i == chip ? 4 : 0);
            if (i == chip) circle(g, chx, chy, 14, 0x80FFF2A8);
            chip(g, textRenderer, chx, chy, 11, CHIPS[i]);
        }
        g.drawText(textRenderer, "Click: add chip  Right click: remove", bx + 160 - 150, by + 136, 0xFFBFE8CC, false);

        // meters, history, result
        led(g, textRenderer, x + 8, y + H - 28, 80, "BALANCE", $(shownBalance), LED);
        led(g, textRenderer, x + 94, y + H - 28, 76, "BET", $(total()), LED);
        for (int i = 0; i < history.size(); i++) {
            int n = history.get(i), hx = bx + i * 18;
            g.fill(hx, y + 8, hx + 16, y + 24, n == 0 ? 0xFF1E9E4A : red(n) ? 0xFFC0102A : 0xFF151515);
            g.drawCenteredTextWithShadow(textRenderer, String.valueOf(n), hx + 8, y + 12, 0xFFFFFFFF);
        }
        if (waiting) text(g, textRenderer, "No more bets!", cx, cy - 4, 1, 0xFFFFFFFF, true);
        if (!spinning && result >= 0 && t - spinStart < SPIN_TIME + 5) {
            float pop = Math.min(1, (t - spinStart - SPIN_TIME) * 4);
            circle(g, cx, cy, 20 * pop, result == 0 ? 0xFF1E9E4A : red(result) ? 0xFFC0102A : 0xFF151515);
            text(g, textRenderer, String.valueOf(result), cx, cy - 7 * pop, 2 * pop, 0xFFFFFFFF, true);
            if (win > 0) text(g, textRenderer, "WIN " + $(win), cx, y + 26, 1.4f + 0.1f * (float) Math.sin(t * 8), 0xFF7CFF9C, true);
        }
        spinBtn.active = !busy() && !bets.isEmpty();
        Ui.widgets(this, g, mx, my, delta);
    }

    void finish() {
        spinning = false;
        shownBalance = balance += win;
        history.add(0, result);
        if (history.size() > 11) history.remove(11);
        settled = new LinkedHashMap<>(bets);
        bets.clear();
        sound(SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM, 1f, 0.7f);
        if (win > 0) sound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.2f, 0.6f);
        else sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.6f);
    }

    /** Board cell under the mouse as a bet key, or -1. */
    long cellAt(double mx, double my) {
        if (mx >= bx && mx < bx + CW && my >= by && my < by + CH * 3) return key(STRAIGHT, 0);
        if (my >= by && my < by + CH * 3) {
            int c = (int) ((mx - bx - CW) / CW), r = (int) ((my - by) / CH);
            if (mx >= bx + CW && c < 12) return key(STRAIGHT, c * 3 + 3 - r);
            if (mx >= bx + CW + 12 * CW && mx < bx + CW + 12 * CW + 18) return key(COLUMN, 3 - r);
        }
        if (mx >= bx + CW && mx < bx + CW + 12 * CW) {
            int col = (int) ((mx - bx - CW) / CW);
            if (my >= by + CH * 3 && my < by + CH * 3 + 16) return key(DOZEN, col / 4 + 1);
            if (my >= by + CH * 3 + 16 && my < by + CH * 3 + 32) return key(OUTSIDE_TYPE[col / 2], 0);
        }
        return -1;
    }

    static long key(int type, int value) { return (long) type << 8 | value; }

    void board(DrawContext g, int mx, int my, float t) {
        long hover = busy() ? -1 : cellAt(mx, my);
        boolean showWin = !spinning && result >= 0 && t - spinStart < SPIN_TIME + 5 && (int) (t * 4) % 2 == 0;
        g.fill(bx - 2, by - 2, bx + CW + 12 * CW + 20, by + CH * 3 + 34, 0xFFE8E0C0);
        cell(g, bx, by, CW, CH * 3, "0", 0xFF1E9E4A, key(STRAIGHT, 0), hover, showWin);
        for (int c = 0; c < 12; c++)
            for (int r = 0; r < 3; r++) {
                int n = c * 3 + 3 - r;
                cell(g, bx + CW + c * CW, by + r * CH, CW, CH, String.valueOf(n), red(n) ? 0xFFC0102A : 0xFF151515, key(STRAIGHT, n), hover, showWin);
            }
        for (int r = 0; r < 3; r++) cell(g, bx + CW + 12 * CW, by + r * CH, 18, CH, "2:1", FELT, key(COLUMN, 3 - r), hover, showWin);
        String[] doz = {"1st 12", "2nd 12", "3rd 12"};
        for (int d = 0; d < 3; d++) cell(g, bx + CW + d * 4 * CW, by + CH * 3, 4 * CW, 16, doz[d], FELT, key(DOZEN, d + 1), hover, showWin);
        for (int o = 0; o < 6; o++) {
            int col = o == 2 ? 0xFFC0102A : o == 3 ? 0xFF151515 : FELT;
            cell(g, bx + CW + o * 2 * CW, by + CH * 3 + 16, 2 * CW, 16, OUTSIDE[o], col, key(OUTSIDE_TYPE[o], 0), hover, showWin);
        }
    }

    void cell(DrawContext g, int cx, int cy, int w, int h, String label, int color, long key, long hover, boolean showWin) {
        boolean won = showWin && settled.containsKey(key) && returns((int) (key >> 8), (int) (key & 255), result) > 0;
        g.fill(cx, cy, cx + w, cy + h, won ? 0xFFFFE070 : key == hover ? lighten(color, 1.6f) : color);
        g.drawBorder(cx, cy, w, h, 0xFFE8E0C0);
        float sc = label.length() > 3 ? 0.6f : 0.75f;
        text(g, textRenderer, label, cx + w / 2f, cy + h / 2f - 3, sc, won ? 0xFF000000 : 0xFFFFFFFF, true);
        Long amt = bets.get(key);
        if (amt != null) chip(g, textRenderer, cx + w / 2f, cy + h / 2f, 7, amt);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < CHIPS.length; i++) {
            float chx = bx + 14 + i * 30, chy = by + 118;
            if ((mx - chx) * (mx - chx) + (my - chy) * (my - chy) < 13 * 13) { chip = i; sound(SoundEvents.BLOCK_STONE_HIT, 2f, 0.5f); return true; }
        }
        long k = busy() ? -1 : cellAt(mx, my);
        if (k >= 0) {
            if (button == 1) { bets.computeIfPresent(k, (kk, v) -> v > CHIPS[chip] ? v - CHIPS[chip] : null); }
            else if (bets.size() < Roulette.MAX_BETS || bets.containsKey(k)) bets.merge(k, CHIPS[chip], Long::sum);
            sound(SoundEvents.BLOCK_STONE_HIT, 1.6f + (float) Math.random() * 0.4f, 0.5f);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }
}
