package dev.money;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.RegistryByteBuf;

public class MoneyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Money.STATE, (pkt, ctx) -> {
            var client = ctx.client();
            BankScreen.State s = BankScreen.State.read(new RegistryByteBuf(Unpooled.wrappedBuffer(pkt.data()), client.world.getRegistryManager()));
            if (client.currentScreen instanceof BankScreen b) b.update(s);
            else client.setScreen(new BankScreen(s));
        });
        // Phone button above the survival inventory: opens the bank app, no item needed. Server answers "refresh" with the app state.
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (screen instanceof InventoryScreen)
                Screens.getButtons(screen).add(ButtonWidget.builder(Text.literal("Bank"), b -> send("refresh", 0, ""))
                        .dimensions(w / 2 + 88 - 50, (h - 166) / 2 - 22, 50, 20).build());
        });
    }

    static void send(String type, long amount, String arg) {
        var buf = new PacketByteBuf(Unpooled.buffer());
        buf.writeString(type);
        buf.writeLong(amount);
        buf.writeString(arg);
        ClientPlayNetworking.send(new Packet(Money.ACTION, ByteBufUtil.getBytes(buf)));
    }
}
