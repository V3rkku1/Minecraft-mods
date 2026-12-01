package dev.money;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * 1.21 wants typed payloads; this one just carries a hand-written buffer as bytes, so the read/write code stays as in 1.20.1.
 * Public: the Casino mod uses it too.
 */
public record Packet(CustomPayload.Id<Packet> id, byte[] data) implements CustomPayload {
    @Override public Id<Packet> getId() { return id; }

    public static Id<Packet> id(Identifier name) { return new Id<>(name); }

    public static Packet of(Id<Packet> id, ByteBuf buf) { return new Packet(id, ByteBufUtil.getBytes(buf)); }

    public PacketByteBuf buf() { return new PacketByteBuf(Unpooled.wrappedBuffer(data)); }

    public static PacketCodec<RegistryByteBuf, Packet> codec(Id<Packet> id) {
        return PacketCodec.of((p, b) -> b.writeByteArray(p.data()), b -> new Packet(id, b.readByteArray(1 << 21)));
    }
}
