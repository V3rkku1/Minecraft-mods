package dev.money;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;

public class MoneyClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Money.STATE, (client, handler, buf, sender) -> {
            BankScreen.State s = BankScreen.State.read(buf);
            client.execute(() -> {
                if (client.currentScreen instanceof BankScreen b) b.update(s);
                else client.setScreen(new BankScreen(s));
            });
        });
    }

    static void send(String type, long amount, String arg) {
        var buf = PacketByteBufs.create();
        buf.writeString(type);
        buf.writeLong(amount);
        buf.writeString(arg);
        ClientPlayNetworking.send(Money.ACTION, buf);
    }
}
