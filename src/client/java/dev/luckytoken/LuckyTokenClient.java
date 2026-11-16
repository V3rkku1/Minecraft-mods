package dev.luckytoken;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;

public class LuckyTokenClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(LuckyToken.FOUND_PACKET, (client, handler, buf, sender) -> {
            ItemStack stack = buf.readItemStack();
            client.execute(() -> {
                // Totem-style pop-up of the token filling the screen, plus a burst of particles.
                client.gameRenderer.showFloatingItem(stack);
                if (client.particleManager != null && client.player != null)
                    client.particleManager.addEmitter(client.player, ParticleTypes.TOTEM_OF_UNDYING, 40);
            });
        });
    }
}
