package dev.bending;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

public class GodBendingClient implements ClientModInitializer {
    static KeyBinding key;
    static int element = Bending.NONE, left;

    @Override
    public void onInitializeClient() {
        key = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.godbending.god", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_N, "key.categories.bending"));
        ClientPlayNetworking.registerGlobalReceiver(GodBending.SYNC, (pl, ctx) -> { var b = pl.buf(); element = b.readByte(); left = b.readInt(); });
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (left > 0) left--;
            while (key.wasPressed()) if (element != Bending.NONE) ClientPlayNetworking.send(new Bending.Raw(GodBending.CAST, new byte[0]));
        });
        // One line under the bending ability list.
        HudRenderCallback.EVENT.register((g, tick) -> {
            MinecraftClient c = MinecraftClient.getInstance();
            if (element == Bending.NONE || c.options.hudHidden || c.player == null) return;
            String text = "[" + key.getBoundKeyLocalizedText().getString() + "] GOD: " + GodBending.NAMES[element] + (left > 0 ? String.format("  %.0fs", left / 20f) : "");
            int x = 4, y = g.getScaledWindowHeight() / 2 + 64;
            g.fill(x, y, x + 112, y + 16, 0x90000000);
            g.fill(x, y, x + 2, y + 16, 0xFFFFD700);
            g.drawTextWithShadow(c.textRenderer, text, x + 5, y + 4, left > 0 ? 0x777777 : 0xFFD700);
        });
    }
}
