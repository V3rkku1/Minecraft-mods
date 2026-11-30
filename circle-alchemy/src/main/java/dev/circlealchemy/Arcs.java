package dev.circlealchemy;

import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import org.joml.Vector3f;

/** Alchemy lightning: jagged blue-white arcs made of particles. */
final class Arcs {
    static final DustParticleEffect BLUE = new DustParticleEffect(new Vector3f(0.35f, 0.7f, 1f), 0.8f),
            WHITE = new DustParticleEffect(new Vector3f(0.9f, 0.97f, 1f), 0.55f);

    static Vec3d jitter(Random r, double size) {
        return new Vec3d(r.nextGaussian(), r.nextGaussian(), r.nextGaussian()).multiply(size);
    }

    /** One zig-zag bolt from a to b. */
    static void bolt(ServerWorld w, Vec3d a, Vec3d b) {
        Random r = w.getRandom();
        double len = a.distanceTo(b);
        int segs = Math.max(3, (int) (len * 2.5));
        Vec3d prev = a;
        for (int i = 1; i <= segs; i++) {
            Vec3d q = a.lerp(b, (double) i / segs);
            if (i < segs) q = q.add(jitter(r, Math.min(0.4, 0.08 + len * 0.04)));
            line(w, prev, q);
            if (r.nextInt(3) == 0) w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, q.x, q.y, q.z, 1, 0, 0, 0, 0.05);
            prev = q;
        }
    }

    static void line(ServerWorld w, Vec3d a, Vec3d b) {
        int steps = Math.max(1, (int) (a.distanceTo(b) * 7));
        for (int i = 0; i <= steps; i++) {
            Vec3d q = a.lerp(b, (double) i / steps);
            w.spawnParticles(i % 3 == 0 ? WHITE : BLUE, q.x, q.y, q.z, 1, 0, 0, 0, 0);
        }
    }

    /** A few short arcs jumping around center within radius r. */
    static void burst(ServerWorld w, Vec3d c, double r, int arcs) {
        Random rnd = w.getRandom();
        for (int i = 0; i < arcs; i++) bolt(w, c.add(jitter(rnd, r * 0.6)), c.add(jitter(rnd, r * 0.6)));
    }

    /** Arcs that keep crackling around center for the given ticks, with a zap sound. */
    static void crackle(ServerWorld w, Vec3d c, double r, int ticks) {
        burst(w, c, r, 3);
        for (int t = 2; t <= ticks; t += 2) Powers.later(w, t, () -> burst(w, c, r, 2));
        w.playSound(null, c.x, c.y, c.z, SoundEvents.ENTITY_LIGHTNING_BOLT_IMPACT, SoundCategory.PLAYERS, 0.35f, 1.9f);
    }
}
