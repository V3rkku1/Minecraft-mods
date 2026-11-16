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
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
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
    static int celebrate, banner, bannerLen; // ticks left / total
    static boolean mythic;
    static String finder = ""; // "" = you found it, otherwise another player's name
    static final Identifier ICON = new Identifier(LuckyToken.ID, "textures/item/lucky_token.png"),
            MYTHIC_ICON = new Identifier(LuckyToken.ID, "textures/item/mythic_lucky_token.png");
    static final NbtCompound FIREWORK = firework(0xFFD700, 0xFFAA00), MYTHIC_FIREWORK = firework(0xB040FF, 0x40E0FF, 0xFF60D0);

    static NbtCompound firework(int... colors) {
        NbtCompound burst = new NbtCompound();
        burst.putByte("Type", (byte) 1); // large ball
        burst.putBoolean("Trail", true);
        burst.putBoolean("Flicker", true);
        burst.putIntArray("Colors", colors);
        burst.putIntArray("FadeColors", new int[]{0xFFFFFF});
        NbtList list = new NbtList();
        list.add(burst);
        NbtCompound nbt = new NbtCompound();
        nbt.put("Explosions", list);
        return nbt;
    }

    @Override
    public void onInitializeClient() {
        // "YOU FOUND / LUCKY SHOP ACCESS" banner: medallion bobbing above a gold-edged ribbon, zooms in then fades out.
        // Smaller "<NAME> FOUND" version at the top of the screen when someone else finds one.
        HudRenderCallback.EVENT.register((ctx, delta) -> {
            MinecraftClient c = MinecraftClient.getInstance();
            if (banner <= 0 || c.options.hudHidden) return;
            float age = bannerLen - banner + delta, in = Math.min(1, age / 6f);
            float alpha = MathHelper.clamp(Math.min(in, (banner - delta) / 10f), 0.02f, 1);
            int a = (int) (alpha * 255) << 24, gold = a | (mythic ? 0xC060FF : 0xFFC21A);
            boolean mine = finder.isEmpty();
            int cx = ctx.getScaledWindowWidth() / 2, y = mine ? ctx.getScaledWindowHeight() / 6 : 4, top = y + 70, half = 125;
            MatrixStack m = ctx.getMatrices();
            m.push();
            if (!mine) { m.translate(cx, 0, 0); m.scale(0.5f, 0.5f, 1); m.translate(-cx, 0, 0); }
            float zoom = 1 + (1 - in) * 1.5f;
            m.translate(cx, top, 0); m.scale(zoom, zoom, 1); m.translate(-cx, -top, 0);
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1, 1, 1, alpha);
            ctx.drawTexture(mythic ? MYTHIC_ICON : ICON, cx - 32, y + (int) (MathHelper.sin(age * 0.2f) * 2), 64, 64, 0, 0, 32, 32, 32, 32);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            ctx.fill(cx - half, top, cx + half, top + 34, (int) (alpha * 170) << 24);
            ctx.fill(cx - half, top, cx + half, top + 1, gold);
            ctx.fill(cx - half, top + 33, cx + half, top + 34, gold);
            for (int r = 0; r < 34; r++) { // gold wings pointing outward on both ends
                int w = 22 - Math.abs(r - 17) * 22 / 17;
                ctx.fill(cx - half - w, top + r, cx - half, top + r + 1, gold);
                ctx.fill(cx + half, top + r, cx + half + w, top + r + 1, gold);
            }
            ctx.drawCenteredTextWithShadow(c.textRenderer, Text.literal(mine ? "YOU FOUND" : finder.toUpperCase() + " FOUND").formatted(Formatting.BOLD), cx, top + 4, a | 0xFFFFFF);
            m.push();
            m.translate(cx, top + 15, 0); m.scale(2, 2, 1);
            ctx.drawCenteredTextWithShadow(c.textRenderer, Text.literal(mythic ? "MYTHIC SHOP ACCESS" : "LUCKY SHOP ACCESS").formatted(Formatting.BOLD), 0, 0, gold);
            m.pop();
            m.pop();
        });

        ClientPlayNetworking.registerGlobalReceiver(LuckyToken.FOUND_PACKET, (client, handler, buf, sender) -> {
            boolean isMythic = buf.readBoolean();
            String name = buf.readString(64);
            client.execute(() -> {
                mythic = isMythic;
                finder = name;
                banner = bannerLen = name.isEmpty() ? (isMythic ? 140 : 100) : 70;
                client.getSoundManager().play(PositionedSoundInstance.master(
                        SoundEvent.of(new Identifier(LuckyToken.ID, isMythic ? "mythic" : "found")), 1, name.isEmpty() ? 1 : 0.4f));
                if (!name.isEmpty()) return;
                if (client.particleManager != null && client.player != null)
                    client.particleManager.addEmitter(client.player, ParticleTypes.TOTEM_OF_UNDYING, 40);
                celebrate = isMythic ? 120 : 60;
            });
        });

        // Then 3 (mythic: 6) seconds of a light beam and firework bursts around the player. Client-side only, so no firework damage.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (banner > 0) banner--;
            if (celebrate <= 0 || client.world == null || client.player == null) { celebrate = 0; return; }
            celebrate--;
            var p = client.player;
            var r = client.world.random;
            for (int i = 0; i < 6; i++)
                client.world.addParticle(i % 2 == 0 ? ParticleTypes.END_ROD : mythic ? ParticleTypes.WITCH : ParticleTypes.WAX_ON,
                        p.getX() + r.nextGaussian() * 0.15, p.getY() + r.nextDouble() * 12, p.getZ() + r.nextGaussian() * 0.15, 0, 0.3, 0);
            if (celebrate % (mythic ? 5 : 10) == 0) {
                double a = r.nextDouble() * Math.PI * 2;
                client.world.addFireworkParticle(p.getX() + Math.cos(a) * 4, p.getY() + 6 + r.nextDouble() * 4, p.getZ() + Math.sin(a) * 4, 0, 0, 0,
                        mythic ? MYTHIC_FIREWORK : FIREWORK);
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
