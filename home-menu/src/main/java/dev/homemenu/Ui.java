package dev.homemenu;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Style shared by every screen of the mod (glass panels live in Glass). Skipped: custom font, animations. */
public final class Ui {
    public static final int PANEL = 0x1EFFFFFF, BORDER = 0x30FFFFFF, HOVER = 0x38FFFFFF, ACCENT = 0xFF2F5BFF, ACCENT_HOVER = 0xFF4A70FF,
        DANGER = 0x50C03030, TEXT = 0xFFFFFFFF, MUTED = 0xFFC4CCD8;

    /** Rect with 2px-rounded corners (5 fills, no overlap, so alpha stays even) and a 1px border. */
    public static void panel(DrawContext c, int x, int y, int w, int h, int fill, int border) {
        c.fill(x + 2, y, x + w - 2, y + 1, border);
        c.fill(x + 2, y + h - 1, x + w - 2, y + h, border);
        c.fill(x, y + 2, x + 1, y + h - 2, border);
        c.fill(x + w - 1, y + 2, x + w, y + h - 2, border);
        c.fill(x + 1, y + 1, x + 2, y + 2, border); c.fill(x + w - 2, y + 1, x + w - 1, y + 2, border);
        c.fill(x + 1, y + h - 2, x + 2, y + h - 1, border); c.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, border);
        c.fill(x + 2, y + 1, x + w - 2, y + 2, fill);
        c.fill(x + 1, y + 2, x + w - 1, y + h - 2, fill);
        c.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, fill);
    }

    public static void text(DrawContext c, Text t, int x, int y, float scale, int color) {
        var m = c.getMatrices();
        m.push(); m.translate(x, y, 0); m.scale(scale, scale, 1);
        c.drawText(MinecraftClient.getInstance().textRenderer, t, 0, 0, color, false);
        m.pop();
    }

    public static void text(DrawContext c, String s, int x, int y, float scale, int color) { text(c, Text.literal(s), x, y, scale, color); }

    public static String trim(String s, int width) {
        var tr = MinecraftClient.getInstance().textRenderer;
        return tr.getWidth(s) <= width ? s : tr.trimToWidth(s, width - tr.getWidth("...")) + "...";
    }

    public static String time(int seconds) { return seconds / 60 + ":" + String.format("%02d", seconds % 60); }

    /** Button in one of the mod's styles. */
    public static class Button extends ButtonWidget {
        public static final int FLAT = 0, PRIMARY = 1, DANGER = 2, NAV = 3, ITEM = 4, GLASS = 5;
        final int style;
        public boolean selected;
        float scale = 1;

        public Button(int x, int y, int w, int h, Text text, int style, PressAction onPress) {
            super(x, y, w, h, text, onPress, DEFAULT_NARRATION_SUPPLIER);
            this.style = style;
        }

        public Button scale(float s) { scale = s; return this; }

        @Override
        protected void renderButton(DrawContext c, int mx, int my, float delta) {
            boolean hot = isSelected() || selected;
            int x = getX(), y = getY(), w = width, h = height;
            var tr = MinecraftClient.getInstance().textRenderer;
            int tw = (int) (tr.getWidth(getMessage()) * scale), ty = y + (h - (int) (8 * scale)) / 2 + 1;
            switch (style) {
                case PRIMARY -> { panel(c, x, y, w, h, hot ? ACCENT_HOVER : ACCENT, 0x40FFFFFF); text(c, getMessage(), x + (w - tw) / 2, ty, scale, TEXT); }
                case DANGER -> { panel(c, x, y, w, h, hot ? 0x80C03030 : DANGER, 0x60FF6060); text(c, getMessage(), x + 8, ty, scale, 0xFFFF8080); }
                case NAV -> {
                    text(c, getMessage(), x + (w - tw) / 2, ty, scale, hot ? TEXT : MUTED);
                    if (selected) c.fill(x + w / 2 - 6, y + h - 2, x + w / 2 + 6, y + h - 1, ACCENT);
                }
                case ITEM -> { if (hot) panel(c, x, y, w, h, selected ? 0x802F5BFF : HOVER, 0); text(c, getMessage(), x + 8, ty, scale, active ? TEXT : MUTED); }
                case GLASS -> { Glass.glass(c, x, y, w, h); if (hot) panel(c, x, y, w, h, 0x18FFFFFF, 0); }
                default -> { panel(c, x, y, w, h, hot ? HOVER : PANEL, BORDER); text(c, getMessage(), x + (w - tw) / 2, ty, scale, active ? TEXT : MUTED); }
            }
        }
    }
}
