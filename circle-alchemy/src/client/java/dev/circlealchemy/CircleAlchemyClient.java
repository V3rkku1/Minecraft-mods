package dev.circlealchemy;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Hand;
import org.lwjgl.glfw.GLFW;

public class CircleAlchemyClient implements ClientModInitializer {
    // Index = power id in Powers (CLAP, SPIKES, BLADE, SPARKS). All can be changed in Controls.
    static final KeyBinding[] KEYS = {key("clap", GLFW.GLFW_KEY_C), key("spikes", GLFW.GLFW_KEY_V), key("blade", GLFW.GLFW_KEY_B), key("sparks", GLFW.GLFW_KEY_N)};

    static KeyBinding key(String name, int code) {
        return KeyBindingHelper.registerKeyBinding(new KeyBinding("key.circlealchemy." + name, InputUtil.Type.KEYSYM, code, "key.categories.circlealchemy"));
    }

    @Override
    public void onInitializeClient() {
        BlockRenderLayerMap.INSTANCE.putBlock(CircleAlchemy.CIRCLE, RenderLayer.getCutout());
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            for (int i = 0; i < KEYS.length; i++)
                while (KEYS[i].wasPressed()) {
                    if (client.player == null) continue;
                    if (i != Powers.BLADE) client.player.swingHand(Hand.MAIN_HAND);
                    var buf = PacketByteBufs.create();
                    buf.writeByte(i);
                    ClientPlayNetworking.send(CircleAlchemy.POWER, buf);
                }
        });
    }
}
