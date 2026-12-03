package dev.kipower;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

/** Hold the wheel key, point the mouse at a technique, let go (or click) to pick it. The game keeps running. */
final class Wheel extends Screen {
    int hover = KiClient.tech;

    Wheel() { super(Text.literal("Techniques")); }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        int cx = width / 2, cy = height / 2, n = KiClient.TECHS.length, r = 62;
        double dx = mx - cx, dy = my - cy;
        if (dx * dx + dy * dy > 15 * 15) { // sector the mouse points at; slot 0 is at the top
            double a = Math.atan2(dx, -dy);
            hover = Math.floorMod(Math.round((float) (a / (Math.PI * 2) * n)), n);
        }
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xC0FFFFFF);
        for (int i = 0; i < n; i++) {
            KiClient.Tech t = KiClient.TECHS[i];
            double a = Math.PI * 2 * i / n;
            int x = cx + (int) (Math.sin(a) * r), y = cy - (int) (Math.cos(a) * r);
            boolean open = KiClient.unlocked(t), sel = i == hover;
            String sub = !open ? t.need() + " max Ki" : KiClient.cooldown(i) > 0 ? (KiClient.cooldown(i) + 19) / 20 + "s" : i == KiClient.tech ? "selected" : "";
            int w = Math.max(textRenderer.getWidth(t.name()), textRenderer.getWidth(sub)) + 12, h = 26;
            float grow = sel ? 1 : 0;
            g.fill(x - w / 2 - (int) (3 * grow), y - h / 2 - (int) (3 * grow), x + w / 2 + (int) (3 * grow), y + h / 2 + (int) (3 * grow), sel ? 0xE0101828 : 0xB0000000);
            if (sel) g.drawBorder(x - w / 2 - 3, y - h / 2 - 3, w + 6, h + 6, 0xFF000000 | t.color());
            g.drawCenteredTextWithShadow(textRenderer, t.name(), x, y - 9, open ? (sel ? 0xFFFFFF : t.color()) : 0x666666);
            g.drawCenteredTextWithShadow(textRenderer, sub, x, y + 3, 0x888888);
        }
        float pulse = 0.6f + 0.4f * MathHelper.sin(KiClient.ticks * 0.3f);
        g.drawCenteredTextWithShadow(textRenderer, "Release to pick", cx, cy + r + 24, (int) (pulse * 255) << 24 | 0xAAAAAA);
    }

    @Override public void renderBackground(DrawContext g, int mx, int my, float delta) {} // no blur: keep the world visible
    @Override public boolean shouldPause() { return false; }

    void pick() { KiClient.tech = hover; close(); }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (KiClient.wheelKey.matchesKey(key, scan)) { pick(); return true; }
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) { pick(); return true; }
}
