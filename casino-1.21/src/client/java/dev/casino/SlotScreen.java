package dev.casino;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

import static dev.casino.Ui.*;

/**
 * "Lucky 7s" slot machine: chasing marquee bulbs, three reels that spin down, stop one by one with a bounce,
 * five paylines that light up, a pull lever, a counting win meter, falling coins and a progressive jackpot.
 */
class SlotScreen extends Screen {
    static final Identifier SYMBOLS = Identifier.of(Casino.ID, "textures/gui/symbols.png");
    static final int W = 300, H = 236, CELL = 40, REEL_W = 52;
    static final int[] LINE_COLORS = {0xFFFF3B3B, 0xFF3BA0FF, 0xFF3BFF6B, 0xFFFFD23B, 0xFFE83BFF};
    static final float SPEED = 24; // symbols per second at full spin

    long balance, pot, shownBalance, shownWin;
    int bet = 2; // index into Slots.BETS
    int x, y;
    // reel i shows symbol(stop, row) at row; pos[i] is the fractional stop being shown (spins downward = pos decreasing)
    final float[] pos = {3, 10, 20}, from = new float[3], target = new float[3];
    float spinStart = -1, lever = 0;
    int[] result;
    long win;
    int mask;
    boolean jackpot, spinning, waiting;
    float doneAt = -10, lastTick;
    int stoppedReels;
    final List<float[]> coins = new ArrayList<>(); // x, y, vx, vy, spin

    SlotScreen(long balance, long pot) {
        super(Text.literal("Slots"));
        this.balance = shownBalance = balance;
        this.pot = pot;
    }

    @Override public boolean shouldPause() { return false; }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = (height - H) / 2;
        int by = y + H - 30;
        addDrawableChild(new Btn(x + 14, by, 20, 20, "-", 0xFF6A2BA0, b -> { if (!spinning) { bet = Math.max(0, bet - 1); sound(SoundEvents.UI_BUTTON_CLICK, 1.4f, 0.4f); } }));
        addDrawableChild(new Btn(x + 96, by, 20, 20, "+", 0xFF6A2BA0, b -> { if (!spinning) { bet = Math.min(Slots.BETS.length - 1, bet + 1); sound(SoundEvents.UI_BUTTON_CLICK, 1.6f, 0.4f); } }));
        addDrawableChild(new Btn(x + 196, by - 4, 90, 26, "SPIN", RED, b -> spin()));
    }

    void spin() {
        if (spinning) return;
        if (balance < Slots.BETS[bet]) { doneAt = -10; sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS, 0.6f, 0.8f); return; }
        spinning = waiting = true;
        result = null;
        balance -= Slots.BETS[bet];
        shownBalance = balance;
        spinStart = now();
        stoppedReels = 0;
        System.arraycopy(pos, 0, from, 0, 3);
        sound(SoundEvents.BLOCK_PISTON_EXTEND, 1.6f, 0.5f);
        CasinoClient.act(Casino.SLOTS, "spin", Slots.BETS[bet], null);
    }

    void result(int[] stops, long win, int mask, boolean jackpot, long newBalance, long newPot) {
        this.result = stops;
        this.win = win;
        this.mask = mask;
        this.jackpot = jackpot;
        this.balance = newBalance - win; // the win is shown counting up once the reels stop
        this.pot = newPot;
        waiting = false;
        float t = now() - spinStart;
        for (int i = 0; i < 3; i++) {
            // where each reel would be when its slow-down starts, then the nearest stop at least a few symbols further
            float stopAt = Math.max(1.1f + 0.45f * i, t + 0.6f + 0.45f * i), at = from[i] - SPEED * (stopAt - 0.55f);
            float dest = (float) Math.floor(at - 4);
            dest -= Math.floorMod((int) dest - stops[i], Slots.STRIP.length);
            target[i] = dest;
            stopTimes[i] = stopAt;
        }
    }

    final float[] stopTimes = new float[3];

    float reel(int i, float t) {
        if (result == null || t < stopTimes[i] - 0.55f) return from[i] - SPEED * t;
        float start = stopTimes[i] - 0.55f, p0 = from[i] - SPEED * start;
        float u = Math.min(1, (t - start) / 0.55f);
        return p0 + (target[i] - p0) * easeOutBack(u);
    }

    @Override
    public void tick() {
        if (!spinning) return;
        float t = now() - spinStart;
        if (t - lastTick > 0.09f && stoppedReels < 3) { lastTick = t; sound(SoundEvents.BLOCK_NOTE_BLOCK_HAT, 1.8f + stoppedReels * 0.2f, 0.25f); }
        if (result != null)
            while (stoppedReels < 3 && t >= stopTimes[stoppedReels]) {
                sound(SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM, 1.2f, 0.6f);
                stoppedReels++;
            }
        if (stoppedReels == 3) {
            spinning = false;
            doneAt = now();
            if (win > 0) {
                sound(jackpot ? SoundEvents.UI_TOAST_CHALLENGE_COMPLETE : SoundEvents.ENTITY_PLAYER_LEVELUP, win >= Slots.BETS[bet] * 10L ? 0.8f : 1.3f, 0.7f);
                int n = (int) Math.min(80, 8 + win / Math.max(1, Slots.BETS[bet]) * 2);
                for (int k = 0; k < n; k++) coins.add(new float[]{x + W / 2f + (float) (Math.random() - 0.5) * 60, y + 120, (float) (Math.random() - 0.5) * 7, -3 - (float) Math.random() * 5, (float) Math.random() * 6});
            } else sound(SoundEvents.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.4f);
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_SPACE) { spin(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        // the lever on the right side of the cabinet
        if (mx >= x + W - 6 && mx <= x + W + 22 && my >= y + 40 && my <= y + 150) { spin(); return true; }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        renderBackground(g, mx, my, delta);
        float t = now(), since = t - doneAt;
        boolean celebrating = win > 0 && !spinning && since < 4;
        // count the win into the credit meter
        if (!spinning && result != null) {
            float u = Math.min(1, since / 1.6f);
            shownWin = (long) (win * u);
            shownBalance = balance + shownWin;
            if (u < 1 && win > 0 && (int) (since * 12) != (int) ((since - delta / 20f) * 12)) sound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1.2f + u * 0.6f, 0.2f);
        }

        // cabinet
        g.fill(x - 4, y - 4, x + W + 4, y + H + 4, 0xFF3A0B55);
        g.fillGradient(x, y, x + W, y + H, 0xFF5B1484, 0xFF1C0530);
        g.fill(x, y, x + W, y + 1, GOLD);
        // marquee bulbs chasing around the frame (all flashing while celebrating)
        int n = 0;
        for (int bx = x; bx <= x + W; bx += 12) n = bulb(g, bx, y - 2, n, t, celebrating);
        for (int by = y + 12; by <= y + H; by += 12) n = bulb(g, x + W + 2, by, n, t, celebrating);
        for (int bx = x + W - 12; bx >= x; bx -= 12) n = bulb(g, bx, y + H + 2, n, t, celebrating);
        for (int by = y + H - 12; by >= y + 12; by -= 12) n = bulb(g, x - 2, by, n, t, celebrating);

        // title and jackpot ticker
        float pulse = 1 + 0.04f * (float) Math.sin(t * 4);
        text(g, textRenderer, "LUCKY 7s", x + W / 2f + 1.5f, y + 9 + 1.5f, 2.4f * pulse, 0xFF6A0010, true);
        text(g, textRenderer, "LUCKY 7s", x + W / 2f, y + 9, 2.4f * pulse, rainbow(t, celebrating), true);
        String jp = "JACKPOT " + $(pot);
        g.fill(x + 60, y + 32, x + W - 60, y + 46, 0xFF120404);
        text(g, textRenderer, jp, x + W / 2f, y + 35, 1, (int) (t * 3) % 2 == 0 ? GOLD : 0xFFFFF7D0, true);

        // reels
        int rx = x + 30, ry = y + 54;
        int wx0 = rx - 6, wx1 = rx + REEL_W * 3 + 12 + 6;
        g.fill(wx0 - 2, ry - 4, wx1 + 2, ry + CELL * 3 + 4, GOLD_DARK);
        g.fill(wx0, ry - 2, wx1, ry + CELL * 3 + 2, 0xFF0A0A0A);
        for (int i = 0; i < 3; i++) drawReel(g, i, rx + i * (REEL_W + 6), ry, spinning ? t - spinStart : 1e9f);
        // payline markers and winning lines
        for (int l = 0; l < 5; l++) {
            int[] line = Slots.LINES[l];
            // diagonals share a row with a straight line at each end: nudge their markers toward the middle
            int ly = ry + line[0] * CELL + CELL / 2 + (l == 3 ? 12 : l == 4 ? -12 : 0), ly2 = ry + line[2] * CELL + CELL / 2 + (l == 3 ? -12 : l == 4 ? 12 : 0);
            g.fill(wx0 - 14, ly - 5, wx0 - 4, ly + 5, LINE_COLORS[l]);
            g.drawText(textRenderer, String.valueOf(l + 1), wx0 - 11, ly - 4, 0xFF000000, false);
            g.fill(wx1 + 4, ly2 - 5, wx1 + 14, ly2 + 5, LINE_COLORS[l]);
            if (!spinning && result != null && (mask >> l & 1) == 1 && (int) (since * 4) % 2 == 0) {
                for (int i = 0; i < 2; i++) {
                    float ax = rx + i * (REEL_W + 6) + REEL_W / 2f, bx = rx + (i + 1) * (REEL_W + 6) + REEL_W / 2f;
                    line(g, ax, ry + line[i] * CELL + CELL / 2f, bx, ry + line[i + 1] * CELL + CELL / 2f, 3, LINE_COLORS[l]);
                }
                for (int i = 0; i < 3; i++) {
                    int cx = rx + i * (REEL_W + 6), cy = ry + line[i] * CELL;
                    g.drawBorder(cx, cy, REEL_W, CELL, LINE_COLORS[l]);
                }
            }
        }

        // lever: knob drops when pulled
        float pull = spinning ? Math.max(0, 1 - (t - spinStart) * 3) : 0;
        int lx = x + W + 8, top = (int) (y + 44 + pull * 70);
        g.fill(lx - 2, y + 110, lx + 6, y + 150, 0xFF777777);
        g.fill(lx, top, lx + 4, y + 120, 0xFFBBBBBB);
        circle(g, lx + 2, top, 8, RED);
        circle(g, lx - 1, top - 3, 3, 0x90FFFFFF);

        // meters and controls
        int by = y + H - 30;
        led(g, textRenderer, x + 38, by, 54, "BET", $(Slots.BETS[bet]), LED);
        led(g, textRenderer, x + 124, y + H - 56, 64, "CREDIT", $(shownBalance), LED);
        led(g, textRenderer, x + 196, y + H - 56, 90, "WIN", $(spinning ? 0 : shownWin), win > 0 && !spinning ? 0xFF3BFF6B : LED);
        paytable(g, x + 222, y + 54);

        if (waiting && t - spinStart > 2) text(g, textRenderer, "...", x + W / 2f, y + 200, 1, 0xFFFFFFFF, true);
        if (balance < Slots.BETS[bet] && !spinning && result == null)
            text(g, textRenderer, "Not enough money - visit an ATM", x + W / 2f, y + H - 70, 1, 0xFFFF7070, true);
        Ui.widgets(this, g, mx, my, delta);

        // big win banner and coin shower, on top of everything
        if (celebrating && win >= Slots.BETS[bet] * 5L) {
            float s = Math.min(1, since * 3) * (1 + 0.06f * (float) Math.sin(t * 10));
            String label = jackpot ? "JACKPOT!" : win >= Slots.BETS[bet] * 25L ? "MEGA WIN!" : "BIG WIN!";
            text(g, textRenderer, label, x + W / 2f + 2, y + 92 + 2, 3.5f * s, 0xFF5A0010, true);
            text(g, textRenderer, label, x + W / 2f, y + 92, 3.5f * s, rainbow(t, true), true);
        }
        for (int i = coins.size() - 1; i >= 0; i--) {
            float[] c = coins.get(i);
            c[0] += c[2] * delta; c[1] += c[3] * delta; c[3] += 0.35f * delta; c[4] += 0.3f * delta;
            if (c[1] > height + 10) { coins.remove(i); continue; }
            float wdt = 5 * Math.abs((float) Math.cos(c[4])) + 1; // spinning coin
            g.fill((int) (c[0] - wdt), (int) c[1] - 5, (int) (c[0] + wdt), (int) c[1] + 5, GOLD_DARK);
            g.fill((int) (c[0] - wdt + 1), (int) c[1] - 4, (int) (c[0] + wdt - 1), (int) c[1] + 4, GOLD);
        }
    }

    int bulb(DrawContext g, int bx, int by, int n, float t, boolean party) {
        boolean on = party ? (int) (t * 10) % 2 == n % 2 : (n + (int) (t * 9)) % 3 == 0;
        int col = party ? new int[]{0xFFFF4040, 0xFFFFE040, 0xFF40FF80, 0xFF40C0FF}[(n + (int) (t * 10)) % 4] : 0xFFFFF0A0;
        circle(g, bx, by, 3.2f, on ? col : 0xFF5A4A20);
        if (on) circle(g, bx, by, 5.5f, col & 0x00FFFFFF | 0x30000000);
        return n + 1;
    }

    static int rainbow(float t, boolean fast) {
        if (!fast) return GOLD;
        float h = (t * 0.8f) % 1;
        return 0xFF000000 | java.awt.Color.HSBtoRGB(h, 0.6f, 1f) & 0xFFFFFF;
    }

    void drawReel(DrawContext g, int i, int rx, int ry, float t) {
        float p = spinning ? reel(i, t) : result != null ? target[i] : pos[i];
        if (!spinning) pos[i] = p;
        boolean fast = spinning && (result == null || t < stopTimes[i] - 0.4f);
        g.fillGradient(rx, ry, rx + REEL_W, ry + CELL * 3 / 2, 0xFFD8D8D8, 0xFFFFFFFF);
        g.fillGradient(rx, ry + CELL * 3 / 2, rx + REEL_W, ry + CELL * 3, 0xFFFFFFFF, 0xFFD0D0D0);
        g.enableScissor(rx, ry, rx + REEL_W, ry + CELL * 3);
        int base = (int) Math.floor(p);
        for (int k = base - 1; k <= base + 3; k++) {
            float sy = ry + (k - p) * CELL;
            int s = Slots.symbol(k, 0);
            if (fast) { // motion blur: ghost copies along the spin
                RenderSystem.enableBlend();
                RenderSystem.setShaderColor(1, 1, 1, 0.35f);
                symbol(g, s, rx + (REEL_W - 32) / 2, (int) sy + 4 - 9);
                symbol(g, s, rx + (REEL_W - 32) / 2, (int) sy + 4 + 9);
                RenderSystem.setShaderColor(1, 1, 1, 1);
            }
            symbol(g, s, rx + (REEL_W - 32) / 2, (int) sy + 4);
        }
        g.disableScissor();
        // curved-glass shading: darker toward the top and bottom edges
        g.fillGradient(rx, ry, rx + REEL_W, ry + 18, 0xA0000000, 0x00000000);
        g.fillGradient(rx, ry + CELL * 3 - 18, rx + REEL_W, ry + CELL * 3, 0x00000000, 0xA0000000);
        g.fill(rx + 2, ry, rx + 5, ry + CELL * 3, 0x30FFFFFF);
    }

    void symbol(DrawContext g, int s, int sx, int sy) {
        g.drawTexture(SYMBOLS, sx, sy, 32, 32, s * 64, 0, 64, 64, 384, 64);
    }

    void paytable(DrawContext g, int px, int py) {
        g.fill(px - 2, py - 2, px + 74, py + 132, 0xC0120420);
        for (int s = 5; s >= 0; s--) {
            int row = 5 - s, yy = py + 2 + row * 19;
            for (int k = 0; k < 3; k++) g.drawTexture(SYMBOLS, px + k * 13, yy, 12, 12, s * 64, 0, 64, 64, 384, 64);
            g.drawText(textRenderer, "x" + Slots.TRIPLE[s], px + 42, yy + 2, s == Slots.DIAMOND ? GOLD : 0xFFE0D0F0, false);
        }
        g.drawTexture(SYMBOLS, px, py + 116, 12, 12, 0, 0, 64, 64, 384, 64);
        g.drawTexture(SYMBOLS, px + 13, py + 116, 12, 12, 0, 0, 64, 64, 384, 64);
        g.drawText(textRenderer, "x" + Slots.TWO_CHERRIES, px + 42, py + 118, 0xFFE0D0F0, false);
    }
}
