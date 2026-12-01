package moze_intel.projecte.alchemy;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Alchemy lightning: jagged blue-white arcs made of particles. */
final class Arcs {
	static final DustParticleOptions BLUE = new DustParticleOptions(new Vector3f(0.35f, 0.7f, 1f), 0.8f),
			WHITE = new DustParticleOptions(new Vector3f(0.9f, 0.97f, 1f), 0.55f),
			WARN = new DustParticleOptions(new Vector3f(1f, 0.15f, 0.1f), 1.2f);

	static Vec3 jitter(RandomSource r, double size) {
		return new Vec3(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).scale(size);
	}

	/** One zig-zag bolt from a to b. */
	static void bolt(ServerLevel w, Vec3 a, Vec3 b) {
		RandomSource r = w.getRandom();
		double len = a.distanceTo(b);
		int segs = Math.max(3, (int) (len * 2.5));
		Vec3 prev = a;
		for (int i = 1; i <= segs; i++) {
			Vec3 q = a.lerp(b, (double) i / segs);
			if (i < segs) q = q.add(jitter(r, Math.min(0.4, 0.08 + len * 0.04)));
			line(w, prev, q);
			if (r.nextInt(3) == 0) w.sendParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0, 0, 0, 0.05);
			prev = q;
		}
	}

	static void line(ServerLevel w, Vec3 a, Vec3 b) {
		int steps = Math.max(1, (int) (a.distanceTo(b) * 7));
		for (int i = 0; i <= steps; i++) {
			Vec3 q = a.lerp(b, (double) i / steps);
			w.sendParticles(i % 3 == 0 ? WHITE : BLUE, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
	}

	/** Red warning circle of radius r on the ground around c. */
	static void ring(ServerLevel w, Vec3 c, double r) {
		int n = Math.max(8, (int) (r * 10));
		for (int i = 0; i < n; i++) {
			double a = 2 * Math.PI * i / n;
			w.sendParticles(WARN, c.x + Math.cos(a) * r, c.y + 0.1, c.z + Math.sin(a) * r, 1, 0, 0, 0, 0);
		}
	}

	/** A few short arcs jumping around center within radius r. */
	static void burst(ServerLevel w, Vec3 c, double r, int arcs) {
		RandomSource rnd = w.getRandom();
		for (int i = 0; i < arcs; i++) bolt(w, c.add(jitter(rnd, r * 0.6)), c.add(jitter(rnd, r * 0.6)));
	}

	/** Arcs that keep crackling around center for the given ticks, with a zap sound. */
	static void crackle(ServerLevel w, Vec3 c, double r, int ticks) {
		burst(w, c, r, 3);
		for (int t = 2; t <= ticks; t += 2) Powers.later(w, t, () -> burst(w, c, r, 2));
		w.playSound(null, c.x, c.y, c.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.35f, 1.9f);
	}
}
