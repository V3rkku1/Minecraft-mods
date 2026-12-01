package dev.casino;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CasinoClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BlockRenderLayerMap.INSTANCE.putBlocks(RenderLayer.getCutout(), Casino.SLOT_MACHINE, Casino.ROULETTE_TABLE, Casino.BLACKJACK_TABLE);
        ClientPlayNetworking.registerGlobalReceiver(Casino.OPEN, (pkt, ctx) -> {
            var c = ctx.client();
            var buf = pkt.buf();
            int game = buf.readByte();
            long balance = buf.readLong(), pot = buf.readLong();
            c.execute(() -> c.setScreen(switch (game) {
                case Casino.SLOTS -> new SlotScreen(balance, pot);
                case Casino.ROULETTE -> new RouletteScreen(balance);
                default -> new BlackjackScreen(balance);
            }));
        });
        ClientPlayNetworking.registerGlobalReceiver(Casino.SLOT_RESULT, (pkt, ctx) -> {
            var c = ctx.client();
            var buf = pkt.buf();
            int[] stops = {buf.readByte(), buf.readByte(), buf.readByte()};
            long win = buf.readLong();
            int mask = buf.readByte();
            boolean jackpot = buf.readBoolean();
            long balance = buf.readLong(), pot = buf.readLong();
            c.execute(() -> { if (c.currentScreen instanceof SlotScreen s) s.result(stops, win, mask, jackpot, balance, pot); });
        });
        ClientPlayNetworking.registerGlobalReceiver(Casino.ROULETTE_RESULT, (pkt, ctx) -> {
            var c = ctx.client();
            var buf = pkt.buf();
            int n = buf.readByte();
            long win = buf.readLong(), balance = buf.readLong();
            c.execute(() -> { if (c.currentScreen instanceof RouletteScreen s) s.result(n, win, balance); });
        });
        ClientPlayNetworking.registerGlobalReceiver(Casino.BJ_STATE, (pkt, ctx) -> {
            var c = ctx.client();
            var buf = pkt.buf();
            long bet = buf.readLong();
            boolean active = buf.readBoolean();
            List<Integer> player = new ArrayList<>(), dealer = new ArrayList<>();
            for (int i = buf.readVarInt(); i > 0; i--) player.add((int) buf.readByte());
            for (int i = buf.readVarInt(); i > 0; i--) dealer.add((int) buf.readByte());
            String result = buf.readString();
            long win = buf.readLong(), balance = buf.readLong();
            c.execute(() -> { if (c.currentScreen instanceof BlackjackScreen s) s.state(bet, active, player, dealer, result, win, balance); });
        });
    }

    /** Asks the server to play; every result comes back from the server. */
    static void act(int game, String action, long amount, Map<Long, Long> rouletteBets) {
        var buf = PacketByteBufs.create();
        buf.writeByte(game);
        buf.writeString(action);
        buf.writeLong(amount);
        if (game == Casino.ROULETTE) {
            buf.writeVarInt(rouletteBets.size());
            rouletteBets.forEach((key, amt) -> { buf.writeByte((int) (key >> 8)); buf.writeByte((int) (key & 255)); buf.writeVarInt(amt.intValue()); });
        }
        ClientPlayNetworking.send(dev.money.Packet.of(Casino.ACT, buf));
    }

    static MinecraftClient mc() { return MinecraftClient.getInstance(); }
}
