package dev.bending;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.glfw.GLFW;

public class BendingClient implements ClientModInitializer {
    static final int[] DEFAULT_KEYS = {GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_V, GLFW.GLFW_KEY_B, GLFW.GLFW_KEY_H};
    static final KeyBinding[] KEYS = new KeyBinding[6];
    static KeyBinding switchKey;
    static int element = Bending.NONE, xp;
    static boolean avatar;
    static boolean choose; // server says we have no element yet: open the chooser when no other screen is up
    static long ticks;
    static final long[] cdEnd = new long[24], cdLen = new long[24]; // [element * 6 + slot]
    static boolean jumpWasDown, doubleJumped, attackWasDown;
    static float shake, shakeYaw, shakePitch; // camera shake strength (degrees) and the offset applied last tick
    static int flash, flashLen;

    @Override
    public void onInitializeClient() {
        for (int i = 0; i < 6; i++)
            KEYS[i] = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.bending.slot" + i, InputUtil.Type.KEYSYM, DEFAULT_KEYS[i], "key.categories.bending"));
        switchKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.bending.switch", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, "key.categories.bending"));

        ClientPlayNetworking.registerGlobalReceiver(Bending.SYNC, (c, h, buf, r) -> {
            int e = buf.readByte(), x = buf.readInt();
            boolean av = buf.readBoolean();
            c.execute(() -> { if (av != avatar || !av && e != element) java.util.Arrays.fill(cdEnd, 0); element = e; xp = x; avatar = av; choose = e == Bending.NONE; });
        });
        ClientPlayNetworking.registerGlobalReceiver(Bending.COOL, (c, h, buf, r) -> {
            int slot = buf.readByte(), len = buf.readInt();
            c.execute(() -> { cdEnd[element * 6 + slot] = ticks + len; cdLen[element * 6 + slot] = len; });
        });
        ClientPlayNetworking.registerGlobalReceiver(Bending.FX, (c, h, buf, r) -> {
            float s = buf.readFloat();
            int f = buf.readByte();
            c.execute(() -> { shake = Math.max(shake, s); if (f > 0) { flash = flashLen = f; } });
        });
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> { element = Bending.NONE; avatar = choose = false; });

        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            ticks++;
            if (c.player == null) return;
            if (choose && c.currentScreen == null) c.setScreen(new Chooser());
            for (int i = 0; i < 6; i++)
                while (KEYS[i].wasPressed())
                    if (element != Bending.NONE) {
                        if (ticks >= cdEnd[element * 6 + i]) c.player.swingHand(Hand.MAIN_HAND);
                        var buf = PacketByteBufs.create();
                        buf.writeByte(i);
                        ClientPlayNetworking.send(Bending.CAST, buf);
                    }
            while (switchKey.wasPressed()) if (avatar) ClientPlayNetworking.send(Bending.SWITCH, PacketByteBufs.empty());
            airJump(c);
            // Shake: replace last tick's camera offset with a new random one, so aim doesn't drift.
            float y = shake > 0.05f ? (c.player.getRandom().nextFloat() - 0.5f) * shake : 0, pt = shake > 0.05f ? (c.player.getRandom().nextFloat() - 0.5f) * shake : 0;
            c.player.setYaw(c.player.getYaw() - shakeYaw + y);
            c.player.setPitch(c.player.getPitch() - shakePitch + pt);
            shakeYaw = y; shakePitch = pt; shake *= 0.8f;
            if (flash > 0) flash--;
            // Punch bends: throws a held boulder / water, air swipe and fire punch with an empty hand.
            boolean attack = c.options.attackKey.isPressed();
            if (attack && !attackWasDown && c.currentScreen == null && element != Bending.NONE)
                ClientPlayNetworking.send(Bending.PUNCH, PacketByteBufs.empty());
            attackWasDown = attack;
        });

        HudRenderCallback.EVENT.register(BendingClient::hud);
        Visuals.register();
    }

    /** Air passive: press jump again in mid-air for a second jump. Movement is client-side, so it happens here. */
    static void airJump(MinecraftClient c) {
        var p = c.player;
        boolean down = c.options.jumpKey.isPressed();
        if (p.isOnGround() || p.isTouchingWater() || p.isClimbing()) doubleJumped = false;
        else if ((element == Bending.AIR || avatar) && down && !jumpWasDown && !doubleJumped && !p.getAbilities().flying && c.currentScreen == null) {
            doubleJumped = true;
            Vec3d v = p.getVelocity();
            p.setVelocity(v.x * 1.4, 0.8, v.z * 1.4);
            ClientPlayNetworking.send(Bending.JUMP, PacketByteBufs.empty());
        }
        jumpWasDown = down;
    }

    static void hud(DrawContext g, float delta) {
        MinecraftClient c = MinecraftClient.getInstance();
        if (flash > 0) g.fill(0, 0, g.getScaledWindowWidth(), g.getScaledWindowHeight(), (int) (200f * flash / flashLen) << 24 | 0xFFFFFF);
        if (element == Bending.NONE || c.options.hudHidden || c.player == null) return;
        var tr = c.textRenderer;
        int color = Bending.COLORS[element], x = 4, y = g.getScaledWindowHeight() / 2 - 62;
        int level = Bending.levelFor(xp);
        boolean creative = c.player.isCreative();
        g.drawTextWithShadow(tr, Text.literal((avatar ? "AVATAR: " : "") + Bending.ELEMENTS[element].toUpperCase() + (avatar ? "" : "BENDING")).styled(s -> s.withBold(true)), x, y, color);
        String lv = level >= Bending.MAX_LEVEL ? "Lv " + level + " MASTER" : "Lv " + level;
        g.drawTextWithShadow(tr, lv, x + 112 - tr.getWidth(lv), y, 0xFFE070);
        // Mastery progress toward the next level.
        float prog = level >= Bending.MAX_LEVEL ? 1 : (xp - Bending.need(level)) / (float) (Bending.need(level + 1) - Bending.need(level));
        g.fill(x, y + 10, x + 112, y + 12, 0x90000000);
        g.fill(x, y + 10, x + (int) (112 * prog), y + 12, 0xFFFFE070);
        for (int i = 0; i < 6; i++) {
            int top = y + 14 + i * 18;
            if (!creative && level < Bending.UNLOCK[i]) {
                g.fill(x, top, x + 112, top + 16, 0x90000000);
                g.drawTextWithShadow(tr, Bending.NAMES[element][i], x + 5, top + 4, 0x555555);
                String need = "Lv " + Bending.UNLOCK[i];
                g.drawTextWithShadow(tr, need, x + 108 - tr.getWidth(need), top + 4, 0x886644);
                continue;
            }
            long left = cdEnd[element * 6 + i] - ticks;
            g.fill(x, top, x + 112, top + 16, 0x90000000);
            g.fill(x, top, x + 2, top + 16, 0xFF000000 | color);
            if (left > 0) g.fill(x + 2, top + 14, x + 2 + (int) (110 * left / Math.max(1, cdLen[element * 6 + i])), top + 16, 0xFF000000 | color);
            String key = KEYS[i].getBoundKeyLocalizedText().getString();
            g.drawTextWithShadow(tr, "[" + key + "] " + Bending.NAMES[element][i], x + 5, top + 4, left > 0 ? 0x777777 : 0xFFFFFF);
            if (left > 0) g.drawTextWithShadow(tr, String.format("%.1f", left / 20f), x + 112 - 4 - tr.getWidth(String.format("%.1f", left / 20f)), top + 4, 0xFFCC55);
        }
    }

    static void pick(int e) {
        var buf = PacketByteBufs.create();
        buf.writeByte(e);
        ClientPlayNetworking.send(Bending.CHOOSE, buf);
        choose = false;
    }

    /** First-join element picker. Can't be closed without choosing; reopen later with /bending choose. */
    static class Chooser extends Screen {
        Chooser() { super(Text.literal("Choose your element")); }

        @Override
        protected void init() {
            int w = 96, gap = 8, x0 = (width - (4 * w + 3 * gap)) / 2;
            for (int i = 0; i < 4; i++) {
                int e = i;
                addDrawableChild(ButtonWidget.builder(Text.literal(Bending.ELEMENTS[i]).styled(s -> s.withColor(Bending.COLORS[e]).withBold(true)), b -> { pick(e); close(); })
                        .dimensions(x0 + i * (w + gap), height / 2 - 80, w, 20).build());
            }
            addDrawableChild(ButtonWidget.builder(Text.literal("Avatar: all four elements, switch with [" + switchKey.getBoundKeyLocalizedText().getString() + "]").styled(s -> s.withColor(0xFFE070).withBold(true)),
                    b -> { pick(Bending.AVATAR); close(); }).dimensions(x0, height / 2 + 100, 4 * w + 3 * gap, 20).build());
        }

        @Override public boolean shouldCloseOnEsc() { return false; }

        @Override public boolean shouldPause() { return false; }

        @Override
        public void render(DrawContext g, int mx, int my, float delta) {
            renderBackground(g);
            g.drawCenteredTextWithShadow(textRenderer, Text.literal("Choose your element").styled(s -> s.withBold(true)), width / 2, height / 2 - 110, 0xFFFFFF);
            g.drawCenteredTextWithShadow(textRenderer, "This is permanent unless you run /bending choose", width / 2, height / 2 - 98, 0xAAAAAA);
            int w = 96, gap = 8, x0 = (width - (4 * w + 3 * gap)) / 2;
            for (int i = 0; i < 4; i++) {
                int x = x0 + i * (w + gap), y = height / 2 - 54;
                g.fill(x, y, x + w, y + 150, 0x80000000);
                g.fill(x, y, x + w, y + 2, 0xFF000000 | Bending.COLORS[i]);
                int ty = y + 6;
                for (String a : Bending.NAMES[i]) { g.drawTextWithShadow(textRenderer, a, x + 4, ty, 0xFFFFFF); ty += 10; }
                ty += 4;
                for (String pa : Bending.PASSIVES[i]) {
                    for (var line : textRenderer.wrapLines(Text.literal("+ " + pa), w - 8)) { g.drawTextWithShadow(textRenderer, line, x + 4, ty, Bending.COLORS[i]); ty += 9; }
                }
            }
            super.render(g, mx, my, delta);
        }
    }
}
