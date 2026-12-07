package dev.homemenu;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

/** Now-playing card: cover placeholder, title, play/pause, back/next, clickable progress bar. */
public class MusicCard extends ClickableWidget {
    public static final int W = 170, H = 50;

    public MusicCard(int x, int y) {
        super(x, y, W, H, Text.literal("Music player"));
        MusicPlayer.refresh();
    }

    @Override
    protected void renderButton(DrawContext c, int mx, int my, float delta) {
        int x = getX(), y = getY();
        boolean on = MusicPlayer.index >= 0;
        Glass.glass(c, x, y, W, H);
        if (on) Ui.panel(c, x, y, W, H, 0x30FF3040, 0x50FF6070);
        // Cover placeholder: colour picked from the title so each track looks different.
        int hue = MusicPlayer.title().hashCode();
        c.fillGradient(x + 5, y + 5, x + 31, y + 31, 0xFF000000 | (hue & 0x7F7F7F) + 0x303030, 0xFF101018);
        Ui.text(c, "♫", x + 13, y + 14, 1.2f, 0xC0FFFFFF);
        Ui.text(c, Ui.trim(MusicPlayer.title(), 100), x + 37, y + 8, 1, Ui.TEXT);
        String sub = MusicPlayer.error != null ? MusicPlayer.error
            : MusicPlayer.tracks.isEmpty() ? "Put .ogg files in music/" : "Local · " + (Math.max(MusicPlayer.index, 0) + 1) + "/" + MusicPlayer.tracks.size();
        Ui.text(c, Ui.trim(sub, 100), x + 37, y + 20, 0.75f, MusicPlayer.error != null ? 0xFFFF8080 : Ui.MUTED);
        // Play/pause button.
        int bx = x + W - 24, by = y + 8;
        Ui.panel(c, bx, by, 18, 18, MusicPlayer.playing ? 0xFFD03A48 : 0xFF3A3F4C, 0);
        Ui.text(c, MusicPlayer.playing ? "❙❙" : "▶", bx + (MusicPlayer.playing ? 5 : 6), by + 5, 1, Ui.TEXT);
        // Back / time / bar / time / next.
        int ry = y + 38, rate = Math.max(MusicPlayer.rate, 1);
        Ui.text(c, "⏮", x + 6, ry - 1, 1, Ui.TEXT);
        Ui.text(c, Ui.time(MusicPlayer.pos / rate), x + 18, ry, 0.75f, Ui.MUTED);
        int b0 = x + 40, b1 = x + W - 40;
        c.fill(b0, ry + 2, b1, ry + 4, 0x40FFFFFF);
        if (MusicPlayer.length > 0) c.fill(b0, ry + 2, b0 + (int) ((b1 - b0) * (double) MusicPlayer.pos / MusicPlayer.length), ry + 4, 0xFFE04050);
        Ui.text(c, Ui.time(MusicPlayer.length / rate), b1 + 4, ry, 0.75f, Ui.MUTED);
        Ui.text(c, "⏭", x + W - 14, ry - 1, 1, Ui.TEXT);
    }

    @Override
    public void onClick(double mx, double my) {
        int x = getX(), y = getY();
        if (MusicPlayer.tracks.isEmpty()) { MusicPlayer.refresh(); if (MusicPlayer.tracks.isEmpty()) Util.getOperatingSystem().open(MusicPlayer.DIR.toFile()); return; }
        if (my >= y + 32) {
            if (mx < x + 16) MusicPlayer.skip(-1);
            else if (mx > x + W - 16) MusicPlayer.skip(1);
            else if (mx >= x + 40 && mx <= x + W - 40) MusicPlayer.seek((mx - x - 40) / (W - 80));
        } else if (mx >= x + W - 26) MusicPlayer.toggle();
        else if (mx < x + 34) Util.getOperatingSystem().open(MusicPlayer.DIR.toFile());
    }

    @Override
    protected void appendClickableNarrations(NarrationMessageBuilder b) { appendDefaultNarrations(b); }
}
