package moze_intel.projecte.alchemy;

import moze_intel.projecte.PECore;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3f;

/** Alchemy lightning and warning rings. The server sends them to nearby players; FxRenderer draws them as glowing 3D shapes. */
public final class Arcs {
	public static final int BOLT = 0, RING = 1;
	public static final int BLUE = 0x5AB4FF, RED = 0xFF2A18;
	static final DustParticleOptions DUST_BLUE = new DustParticleOptions(new Vector3f(0.35f, 0.7f, 1f), 0.7f),
			DUST_WHITE = new DustParticleOptions(new Vector3f(0.9f, 0.97f, 1f), 0.5f);

	public static final SoundEvent CLAP = sound("clap"), TRANSMUTE = sound("transmute"), ZAP = sound("zap"),
			SPIKE = sound("spike"), WARN = sound("warn"), BLAST = sound("blast");

	/** Touching the class registers the sounds above (same pattern as PEAttachmentTypes.init). */
	static void init() {}

	static SoundEvent sound(String id) {
		ResourceLocation rl = PECore.rl("alchemy." + id);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, rl, SoundEvent.createVariableRangeEvent(rl));
	}

	/** One effect: a bolt from a to b, or a ring of radius size around a. Lasts ticks; seed keeps every player's bolt the same shape. */
	public record Fx(int kind, Vec3 a, Vec3 b, float size, int ticks, int color, long seed) implements CustomPacketPayload {
		public static final Type<Fx> TYPE = new Type<>(PECore.rl("alchemy_fx"));
		public static final StreamCodec<FriendlyByteBuf, Fx> CODEC = StreamCodec.of((buf, f) -> {
			buf.writeByte(f.kind);
			buf.writeVec3(f.a);
			buf.writeVec3(f.b);
			buf.writeFloat(f.size);
			buf.writeVarInt(f.ticks);
			buf.writeInt(f.color);
			buf.writeLong(f.seed);
		}, buf -> new Fx(buf.readByte(), buf.readVec3(), buf.readVec3(), buf.readFloat(), buf.readVarInt(), buf.readInt(), buf.readLong()));

		@Override
		public @NotNull Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	static void send(ServerLevel w, Fx fx) {
		for (ServerPlayer p : PlayerLookup.around(w, fx.a(), 96))
			if (ServerPlayNetworking.canSend(p, Fx.TYPE)) ServerPlayNetworking.send(p, fx);
	}

	/** One zig-zag bolt from a to b that flickers for a few ticks. */
	static void bolt(ServerLevel w, Vec3 a, Vec3 b) {
		RandomSource r = w.getRandom();
		send(w, new Fx(BOLT, a, b, 1, 6, BLUE, r.nextLong()));
		// Particle trail too: shader packs can hide the 3D bolt, particles always show.
		int steps = Math.max(2, (int) (a.distanceTo(b) * 3));
		for (int i = 0; i <= steps; i++) {
			Vec3 q = a.lerp(b, (double) i / steps).add(jitter(r, 0.08));
			w.sendParticles(i % 2 == 0 ? DUST_BLUE : DUST_WHITE, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
		if (r.nextBoolean()) w.sendParticles(ParticleTypes.ELECTRIC_SPARK, b.x, b.y, b.z, 3, 0.1, 0.1, 0.1, 0.1);
	}

	/** Glowing ring of radius r on the ground around c, shown for ticks. */
	static void ring(ServerLevel w, Vec3 c, double r, int ticks, int color) {
		send(w, new Fx(RING, c, c, (float) r, ticks, color, 0));
		// Particle ring too (dust lasts about a second, so refresh it for long warnings), for shader packs that hide the 3D ring.
		DustParticleOptions dust = new DustParticleOptions(new Vector3f((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f), 1.2f);
		int n = Math.max(8, (int) (r * 10));
		for (int t = 0; t < ticks; t += 15)
			Powers.later(w, t, () -> {
				for (int i = 0; i < n; i++) {
					double a = 2 * Math.PI * i / n;
					w.sendParticles(dust, c.x + Math.cos(a) * r, c.y + 0.1, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
				}
			});
	}

	static Vec3 jitter(RandomSource r, double size) {
		return new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).scale(size);
	}

	/** A few short arcs jumping around center within radius r. */
	static void burst(ServerLevel w, Vec3 c, double r, int arcs) {
		RandomSource rnd = w.getRandom();
		for (int i = 0; i < arcs; i++) bolt(w, c.add(jitter(rnd, r * 0.6)), c.add(jitter(rnd, r * 0.6)));
	}

	/** Arcs that keep crackling around center for the given ticks, with a zap sound. */
	static void crackle(ServerLevel w, Vec3 c, double r, int ticks) {
		burst(w, c, r, 3);
		for (int t = 3; t <= ticks; t += 3) Powers.later(w, t, () -> burst(w, c, r, 2));
		w.playSound(null, c.x, c.y, c.z, ZAP, SoundSource.PLAYERS, 0.8f, 0.9f + w.getRandom().nextFloat() * 0.3f);
	}
}
