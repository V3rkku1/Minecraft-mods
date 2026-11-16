package dev.luckytoken;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;
import org.lwjgl.glfw.GLFW;

public class LuckyTokenClient implements ClientModInitializer {
    static int celebrate, banner; // ticks left
    static final int BANNER = 100;
    static final Identifier ICON = new Identifier(LuckyToken.ID, "textures/item/lucky_token.png");
    static final NbtCompound FIREWORK = new NbtCompound();
    static {
        NbtCompound burst = new NbtCompound();
        burst.putByte("Type", (byte) 1); // large ball
        burst.putBoolean("Trail", true);
        burst.putBoolean("Flicker", true);
        burst.putIntArray("Colors", new int[]{0xFFD700, 0xFFAA00});
        burst.putIntArray("FadeColors", new int[]{0xFFFFFF});
        NbtList list = new NbtList();
        list.add(burst);
        FIREWORK.put("Explosions", list);
    }

    @Override
    public void onInitializeClient() {
        // "YOU FOUND / LUCKY SHOP ACCESS" banner: medallion bobbing above a gold-edged ribbon, zooms in then fades out.
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            MinecraftClient c = MinecraftClient.getInstance();
            if (banner <= 0 || c.options.hudHidden) return;
            float age = BANNER - banner + delta, in = Math.min(1, age / 6f);
            float alpha = MathHelper.clamp(Math.min(in, (banner - delta) / 10f), 0.02f, 1);
            int a = (int) (alpha * 255) << 24, gold = a | 0xFFC21A;
            int cx = ctx.getScaledWindowWidth() / 2, y = ctx.getScaledWindowHeight() / 6, top = y + 70, half = 125;
            MatrixStack m = ctx.getMatrices();
            m.push();
            float zoom = 1 + (1 - in) * 1.5f;
            m.translate(cx, top, 0); m.scale(zoom, zoom, 1); m.translate(-cx, -top, 0);
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1, 1, 1, alpha);
            ctx.drawTexture(ICON, cx - 32, y + (int) (MathHelper.sin(age * 0.2f) * 2), 64, 64, 0, 0, 32, 32, 32, 32);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            ctx.fill(cx - half, top, cx + half, top + 34, (int) (alpha * 170) << 24);
            ctx.fill(cx - half, top, cx + half, top + 1, gold);
            ctx.fill(cx - half, top + 33, cx + half, top + 34, gold);
            for (int r = 0; r < 34; r++) { // gold wings pointing outward on both ends
                int w = 22 - Math.abs(r - 17) * 22 / 17;
                ctx.fill(cx - half - w, top + r, cx - half, top + r + 1, gold);
                ctx.fill(cx + half, top + r, cx + half + w, top + r + 1, gold);
            }
            ctx.drawCenteredTextWithShadow(c.textRenderer, Text.literal("YOU FOUND").formatted(Formatting.BOLD), cx, top + 4, a | 0xFFFFFF);
            m.push();
            m.translate(cx, top + 15, 0); m.scale(2, 2, 1);
            ctx.drawCenteredTextWithShadow(c.textRenderer, Text.literal("LUCKY SHOP ACCESS").formatted(Formatting.BOLD), 0, 0, gold);
            m.pop();
            m.pop();
        });

        ClientPlayNetworking.registerGlobalReceiver(LuckyToken.FOUND_PACKET, (client, handler, buf, sender) -> {
            client.execute(() -> {
                banner = BANNER;
                if (client.particleManager != null && client.player != null)
                    client.particleManager.addEmitter(client.player, ParticleTypes.TOTEM_OF_UNDYING, 40);
                celebrate = 60;
            });
        });

        // Then 3 seconds of a golden light beam and firework bursts around the player. Client-side only, so no firework damage.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (banner > 0) banner--;
            if (celebrate <= 0 || client.world == null || client.player == null) { celebrate = 0; return; }
            celebrate--;
            var p = client.player;
            var r = client.world.random;
            for (int i = 0; i < 6; i++)
                client.world.addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : ParticleTypes.WAX_ON,
                        p.getX() + r.nextGaussian() * 0.15, p.getY() + r.nextDouble() * 12, p.getZ() + r.nextGaussian() * 0.15, 0, 0.3, 0);
            if (celebrate % 10 == 0) {
                double a = r.nextDouble() * Math.PI * 2;
                client.world.addFireworkParticle(p.getX() + Math.cos(a) * 4, p.getY() + 6 + r.nextDouble() * 4, p.getZ() + Math.sin(a) * 4, 0, 0, 0, FIREWORK);
            }
        });

        // Search box added to the vanilla chest screen the shop uses; skipped a custom Screen class.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof GenericContainerScreen && screen.getTitle().getContent() instanceof TranslatableTextContent t
                    && t.getKey().equals(LuckyToken.SHOP_TITLE))) return;
            int x = (w - 176) / 2, y = (h - 222) / 2; // 6-row chest background size
            TextFieldWidget field = new TextFieldWidget(client.textRenderer, x + 100, y + 4, 68, 10, Text.literal("Search"));
            field.setPlaceholder(Text.literal("Search..."));
            field.setMaxLength(64);
            field.setChangedListener(q -> ClientPlayNetworking.send(LuckyToken.SEARCH_PACKET, PacketByteBufs.create().writeString(q)));
            Screens.getButtons(screen).add(field);
            ClientPlayNetworking.send(LuckyToken.SEARCH_PACKET, PacketByteBufs.create().writeString("")); // field is empty after resize too
            // While typing, keys must reach the field instead of closing the screen (E) or swapping hotbar slots (1-9).
            ScreenKeyboardEvents.allowKeyPress(screen).register((s, key, scan, mods) -> {
                if (!field.isFocused() || key == GLFW.GLFW_KEY_ESCAPE) return true;
                field.keyPressed(key, scan, mods);
                return false;
            });
        });
    }
}
