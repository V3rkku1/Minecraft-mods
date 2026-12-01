package dev.casino;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.*;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import org.joml.Matrix4f;

import java.util.Locale;

/** Drawing helpers shared by the casino screens: shapes DrawContext lacks (circles, wedges), chips, LED panels, buttons. */
final class Ui {
    static final int GOLD = 0xFFF5C542, GOLD_DARK = 0xFF9A6B10, RED = 0xFFD3122A, GREEN = 0xFF2ECC71, FELT = 0xFF0E6B3A, LED = 0xFFFF3B3B;

    static float now() { return Util.getMeasuringTimeMs() / 1000f; }

    static String $(long v) { return "$" + String.format(Locale.ROOT, "%,d", v); }

    /** Ring sector between radii r0 and r1 from angle a0 to a1 (radians, 0 = right, clockwise on screen); r0 = 0 is a pie slice. */
    static void arc(DrawContext g, float cx, float cy, float r0, float r1, float a0, float a1, int argb) {
        g.draw(); // flush what DrawContext has batched so ours lands on top in order
        Matrix4f m = g.getMatrices().peek().getPositionMatrix();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
        int segs = Math.max(2, (int) Math.ceil(Math.abs(a1 - a0) / (Math.PI * 2) * 48));
        for (int i = 0; i < segs; i++) {
            float t0 = a0 + (a1 - a0) * i / segs, t1 = a0 + (a1 - a0) * (i + 1) / segs;
            float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0), c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);
            b.vertex(m, cx + c0 * r0, cy + s0 * r0, 0).color(argb);
            b.vertex(m, cx + c0 * r1, cy + s0 * r1, 0).color(argb);
            b.vertex(m, cx + c1 * r1, cy + s1 * r1, 0).color(argb);
            b.vertex(m, cx + c0 * r0, cy + s0 * r0, 0).color(argb);
            b.vertex(m, cx + c1 * r1, cy + s1 * r1, 0).color(argb);
            b.vertex(m, cx + c1 * r0, cy + s1 * r0, 0).color(argb);
        }
        BufferRenderer.drawWithGlobalProgram(b.end());
        RenderSystem.enableCull();
    }

    static void circle(DrawContext g, float cx, float cy, float r, int argb) { arc(g, cx, cy, 0, r, 0, (float) (Math.PI * 2), argb); }

    /** Thick straight line (for win lines). */
    static void line(DrawContext g, float x0, float y0, float x1, float y1, float w, int argb) {
        g.draw();
        Matrix4f m = g.getMatrices().peek().getPositionMatrix();
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.sqrt(dx * dx + dy * dy), nx = -dy / len * w / 2, ny = dx / len * w / 2;
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        BufferBuilder b = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        b.vertex(m, x0 + nx, y0 + ny, 0).color(argb);
        b.vertex(m, x1 + nx, y1 + ny, 0).color(argb);
        b.vertex(m, x1 - nx, y1 - ny, 0).color(argb);
        b.vertex(m, x0 - nx, y0 - ny, 0).color(argb);
        BufferRenderer.drawWithGlobalProgram(b.end());
        RenderSystem.enableCull();
    }

    static int chipColor(long v) {
        return v >= 500 ? 0xFF7B2FBF : v >= 100 ? 0xFF1A1A1A : v >= 25 ? 0xFF1E9E4A : v >= 5 ? 0xFFD3122A : 0xFFEDEDED;
    }

    /** Casino chip: colored disc, white edge spots, inner ring, value in the middle. */
    static void chip(DrawContext g, TextRenderer tr, float cx, float cy, float r, long value) {
        int c = chipColor(value);
        circle(g, cx, cy + 1.5f, r, 0x80000000);
        circle(g, cx, cy, r, c);
        for (int i = 0; i < 6; i++) { float a = (float) (i * Math.PI / 3); arc(g, cx, cy, r * 0.72f, r, a - 0.18f, a + 0.18f, 0xFFF5F5F5); }
        circle(g, cx, cy, r * 0.62f, c);
        arc(g, cx, cy, r * 0.55f, r * 0.62f, 0, (float) (Math.PI * 2), 0xB0FFFFFF);
        String s = value >= 1000 ? value / 1000 + "k" : String.valueOf(value);
        float sc = r < 9 ? 0.5f : 0.75f;
        text(g, tr, s, cx, cy - 3.5f * sc * 1.3f, sc, value >= 1 && value < 5 ? 0xFF222222 : 0xFFFFFFFF, true);
    }

    static void text(DrawContext g, TextRenderer tr, String s, float x, float y, float scale, int color, boolean center) {
        g.getMatrices().push();
        g.getMatrices().translate(x, y, 0);
        g.getMatrices().scale(scale, scale, 1);
        g.drawText(tr, s, center ? -tr.getWidth(s) / 2 : 0, 0, color, true);
        g.getMatrices().pop();
    }

    /** Black display with red digital text, like a real machine's credit meter. */
    static void led(DrawContext g, TextRenderer tr, int x, int y, int w, String label, String value, int color) {
        g.fill(x - 1, y - 1, x + w + 1, y + 21, GOLD_DARK);
        g.fill(x, y, x + w, y + 20, 0xFF120404);
        g.drawText(tr, label, x + 3, y + 2, 0xFF8A6A40, false);
        text(g, tr, value, x + w - 3 - tr.getWidth(value) * 1.0f, y + 10, 1, color, false);
    }

    static void sound(SoundEvent s, float pitch, float vol) { MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(s, pitch, vol)); }

    static void sound(RegistryEntry<SoundEvent> s, float pitch, float vol) { sound(s.value(), pitch, vol); }

    static float easeOutCubic(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }

    static float easeOutBack(float t) {
        t = Math.max(0, Math.min(1, t));
        float c1 = 1.9f, c3 = c1 + 1;
        return 1 + c3 * (t - 1) * (t - 1) * (t - 1) + c1 * (t - 1) * (t - 1);
    }

    static float bounce(float t) {
        t = Math.max(0, Math.min(1, t));
        if (t < 1 / 2.75f) return 7.5625f * t * t;
        if (t < 2 / 2.75f) { t -= 1.5f / 2.75f; return 7.5625f * t * t + 0.75f; }
        if (t < 2.5 / 2.75) { t -= 2.25f / 2.75f; return 7.5625f * t * t + 0.9375f; }
        t -= 2.625f / 2.75f;
        return 7.5625f * t * t + 0.984375f;
    }

    /** Glossy casino button: gradient body, gold rim, glow on hover, pressed when inactive. */
    static class Btn extends ButtonWidget {
        final int color;

        Btn(int x, int y, int w, int h, String label, int color, PressAction press) {
            super(x, y, w, h, Text.literal(label), press, DEFAULT_NARRATION_SUPPLIER);
            this.color = color;
        }

        @Override
        protected void renderWidget(DrawContext g, int mx, int my, float delta) {
            int x = getX(), y = getY(), c = active ? color : 0xFF555555;
            g.fill(x - 1, y - 1, x + width + 1, y + height + 1, active && isSelected() ? 0xFFFFF2A8 : GOLD_DARK);
            g.fillGradient(x, y, x + width, y + height, lighten(c, 1.35f), lighten(c, 0.75f));
            g.fill(x + 1, y + 1, x + width - 1, y + 2, 0x50FFFFFF);
            g.drawCenteredTextWithShadow(MinecraftClient.getInstance().textRenderer, getMessage(), x + width / 2, y + (height - 8) / 2, active ? 0xFFFFFFFF : 0xFFAAAAAA);
        }
    }

    static int lighten(int c, float f) {
        int r = Math.min(255, (int) ((c >> 16 & 255) * f)), gg = Math.min(255, (int) ((c >> 8 & 255) * f)), b = Math.min(255, (int) ((c & 255) * f));
        return c & 0xFF000000 | r << 16 | gg << 8 | b;
    }

    /** Draws a screen's buttons. Screens call this instead of super.render, which since 1.20.2 also draws the background over everything. */
    static void widgets(net.minecraft.client.gui.screen.Screen s, DrawContext g, int mx, int my, float delta) {
        for (var e : s.children()) if (e instanceof net.minecraft.client.gui.Drawable d) d.render(g, mx, my, delta);
    }
}
