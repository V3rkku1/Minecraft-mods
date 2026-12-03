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

    final long opened = net.minecraft.util.Util.getMeasuringTimeMs();
    long last = opened;
    float[] grow; // per-slot highlight, eased toward 1 on the hovered slot

    @Override
    public void render(DrawContext g, int mx, int my, float delta) {
        int n = names.length, cx = width / 2, cy = height / 2, r = Math.min(26 + n * 9, height / 2 - 30), rx = Math.max(r, Math.min(r * 2, width / 2 - 70)); // wide ellipse so many slots fit
        long now = net.minecraft.util.Util.getMeasuringTimeMs();
        float ease = Math.min(1, (now - last) / 60f); // ~60 ms to settle, frame-rate independent
        last = now;
        float open = 1 - (float) Math.pow(1 - Math.min(1, (now - opened) / 110f), 3); // quick pop-in
        if (grow == null) grow = new float[n];
        double dx = mx - cx, dy = my - cy;
        if (dx * dx + dy * dy > 6 * 6) { // sector the mouse points at; slot 0 is at the top
            double a = Math.atan2(dx, -dy);
            hover = Math.floorMod(Math.round((float) (a / (Math.PI * 2) * n)), n);
        }
        for (int i = 0; i < n; i++) grow[i] += ((i == hover ? 1 : 0) - grow[i]) * ease;
        pie(g, cx, cy, n, open);
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            float push = open * (1 + 0.08f * grow[i]);
            int x = cx + (int) (Math.sin(a) * rx * push), y = cy - (int) (Math.cos(a) * r * push);
            boolean unl = KiClient.unlocked(needs[i]), sel = i == hover;
            String s = unl ? sub.apply(i) : needs[i] + " max Ki";
            int w = Math.max(textRenderer.getWidth(names[i]), textRenderer.getWidth(s)) + 12, h = 26, gr = (int) (3 * grow[i]);
            int bg = (int) (0xB0 + 0x30 * grow[i]) << 24 | lerp(0x000000, 0x101828, grow[i]);
            g.fill(x - w / 2 - gr, y - h / 2 - gr, x + w / 2 + gr, y + h / 2 + gr, bg);
            if (grow[i] > 0.05f) g.drawBorder(x - w / 2 - gr, y - h / 2 - gr, w + 2 * gr, h + 2 * gr, (int) (255 * grow[i]) << 24 | colors[i]);
            g.drawCenteredTextWithShadow(textRenderer, (i < 9 ? (i + 1) + " " : "") + names[i], x, y - 9, unl ? (sel ? 0xFFFFFF : colors[i]) : 0x666666);
            g.drawCenteredTextWithShadow(textRenderer, s, x, y + 3, 0x888888);
        }
        float pulse = 0.6f + 0.4f * MathHelper.sin(KiClient.ticks * 0.3f);
        g.drawCenteredTextWithShadow(textRenderer, "Release, click or 1-" + Math.min(n, 9), cx, cy + 40, (int) (pulse * 255) << 24 | 0xAAAAAA);
    }

    static int lerp(int a, int b, float t) {
        int r = (int) MathHelper.lerp(t, a >> 16 & 255, b >> 16 & 255), gg = (int) MathHelper.lerp(t, a >> 8 & 255, b >> 8 & 255), bb = (int) MathHelper.lerp(t, a & 255, b & 255);
        return r << 16 | gg << 8 | bb;
    }

    /** Ring of pie sectors around the cursor: the hovered one lights up in its colour and bulges out. */
    void pie(DrawContext g, int cx, int cy, int n, float open) {
        var mat = g.getMatrices().peek().getPositionMatrix();
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.setShader(net.minecraft.client.render.GameRenderer::getPositionColorProgram);
        var bb = net.minecraft.client.render.Tessellator.getInstance().begin(net.minecraft.client.render.VertexFormat.DrawMode.TRIANGLES, net.minecraft.client.render.VertexFormats.POSITION_COLOR);
        float in = 10 * open, gap = 0.06f;
        for (int i = 0; i < n; i++) {
            float out = (30 + 8 * grow[i]) * open, mid = (float) (Math.PI * 2 * i / n), half = (float) Math.PI / n - gap;
            int col = (int) (0x50 + 0x90 * grow[i]) << 24 | lerp(0x202020, colors[i], 0.35f + 0.65f * grow[i]);
            int seg = 6;
            for (int k = 0; k < seg; k++) {
                float a0 = mid - half + 2 * half * k / seg, a1 = mid - half + 2 * half * (k + 1) / seg;
                float s0 = MathHelper.sin(a0), c0 = -MathHelper.cos(a0), s1 = MathHelper.sin(a1), c1 = -MathHelper.cos(a1);
                bb.vertex(mat, cx + s0 * in, cy + c0 * in, 0).color(col); bb.vertex(mat, cx + s0 * out, cy + c0 * out, 0).color(col); bb.vertex(mat, cx + s1 * out, cy + c1 * out, 0).color(col);
                bb.vertex(mat, cx + s0 * in, cy + c0 * in, 0).color(col); bb.vertex(mat, cx + s1 * out, cy + c1 * out, 0).color(col); bb.vertex(mat, cx + s1 * in, cy + c1 * in, 0).color(col);
            }
        }
        net.minecraft.client.render.BufferRenderer.drawWithGlobalProgram(bb.end());
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (v != 0) hover = Math.floorMod(hover - (int) Math.signum(v), names.length);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        int d = key - org.lwjgl.glfw.GLFW.GLFW_KEY_1; // number keys pick instantly
        if (d >= 0 && d < Math.min(9, names.length)) { hover = d; pick(); return true; }
        return super.keyPressed(key, scan, mods);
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
