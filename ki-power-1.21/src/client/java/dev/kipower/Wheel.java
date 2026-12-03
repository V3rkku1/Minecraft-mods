package dev.kipower;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/** Hold a key, point the mouse at a slot, let go (or click) to pick it. The game keeps running. Used for techniques and forms. */
final class Wheel extends Screen {
    final String[] names;
    final int[] colors, needs; // needs: max ki to unlock each slot
    final IntFunction<String> sub; // second line of an unlocked slot
    final KeyBinding key;
    final IntConsumer onPick;
    int hover;

    Wheel(String title, String[] names, int[] colors, int[] needs, IntFunction<String> sub, int current, KeyBinding key, IntConsumer onPick) {
        super(Text.literal(title));
        this.names = names; this.colors = colors; this.needs = needs; this.sub = sub; this.key = key; this.onPick = onPick; hover = current;
    }

    static Wheel techniques() {
        int n = KiClient.TECHS.length;
        String[] names = new String[n];
        int[] colors = new int[n], needs = new int[n];
        for (int i = 0; i < n; i++) { names[i] = KiClient.TECHS[i].name(); colors[i] = KiClient.TECHS[i].color(); needs[i] = KiClient.TECHS[i].need(); }
        return new Wheel("Techniques", names, colors, needs, i -> KiClient.cooldown(i) > 0 ? (KiClient.cooldown(i) + 19) / 20 + "s" : i == KiClient.tech ? "selected" : "",
                KiClient.tech, KiClient.wheelKey, i -> KiClient.tech = i);
    }

    static Wheel forms() {
        int n = Forms.ALL.length, cur = Forms.of(KiClient.flags(MinecraftClient.getInstance().player.getId()));
        String[] names = new String[n];
        int[] colors = new int[n], needs = new int[n];
        for (int i = 0; i < n; i++) { names[i] = Forms.ALL[i].name(); colors[i] = Forms.ALL[i].tip(); needs[i] = Forms.ALL[i].need(); }
        return new Wheel("Forms", names, colors, needs, i -> i == cur ? "active" : "",
                cur, KiClient.formKey, i -> KiClient.send(KiPower.A_FORM, i));
    }

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        int n = names.length, cx = width / 2, cy = height / 2, r = Math.min(26 + n * 9, height / 2 - 30), rx = Math.max(r, Math.min(r * 2, width / 2 - 70)); // wide ellipse so many slots fit
        double dx = mx - cx, dy = my - cy;
        if (dx * dx + dy * dy > 15 * 15) { // sector the mouse points at; slot 0 is at the top
            double a = Math.atan2(dx, -dy);
            hover = Math.floorMod(Math.round((float) (a / (Math.PI * 2) * n)), n);
        }
        g.fill(cx - 2, cy - 2, cx + 2, cy + 2, 0xC0FFFFFF);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            int x = cx + (int) (Math.sin(a) * rx), y = cy - (int) (Math.cos(a) * r);
            boolean open = KiClient.unlocked(needs[i]), sel = i == hover;
            String s = open ? sub.apply(i) : needs[i] + " max Ki";
            int w = Math.max(textRenderer.getWidth(names[i]), textRenderer.getWidth(s)) + 12, h = 26, grow = sel ? 3 : 0;
            g.fill(x - w / 2 - grow, y - h / 2 - grow, x + w / 2 + grow, y + h / 2 + grow, sel ? 0xE0101828 : 0xB0000000);
            if (sel) g.drawBorder(x - w / 2 - 3, y - h / 2 - 3, w + 6, h + 6, 0xFF000000 | colors[i]);
            g.drawCenteredTextWithShadow(textRenderer, names[i], x, y - 9, open ? (sel ? 0xFFFFFF : colors[i]) : 0x666666);
            g.drawCenteredTextWithShadow(textRenderer, s, x, y + 3, 0x888888);
        }
        float pulse = 0.6f + 0.4f * MathHelper.sin(KiClient.ticks * 0.3f);
        g.drawCenteredTextWithShadow(textRenderer, "Release to pick", cx, cy + 12, (int) (pulse * 255) << 24 | 0xAAAAAA);
    }

    @Override public void renderBackground(DrawContext g, int mx, int my, float delta) {} // no blur: keep the world visible
    @Override public boolean shouldPause() { return false; }

    void pick() { onPick.accept(hover); close(); }

    @Override
    public boolean keyReleased(int key, int scan, int mods) {
        if (this.key.matchesKey(key, scan)) { pick(); return true; }
        return super.keyReleased(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) { pick(); return true; }
}
