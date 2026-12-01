package dev.bending;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.HashSet;
import java.util.Set;

final class Fire {
    static final ParticleEffect EMBER = Fx.dust(0xFF7A1A, 1.6f), CORE = Fx.dust(0xFFE14D, 1.2f), BOLT = Fx.dust(0x9FD8FF, 1f);

    static boolean use(ServerPlayerEntity p, int slot) {
        if (p.isSubmergedInWater()) { Bending.say(p, "You can't firebend underwater."); return false; }
        return switch (slot) {
            case 0 -> blast(p);
            case 1 -> flamethrower(p);
            case 2 -> jets(p);
            case 3 -> ring(p);
            case 4 -> lightning(p);
            default -> combustion(p);
        };
    }

    /** Firebenders draw power from the sun: stronger by day under open sky, weaker at night. */
    static float power(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        return w.isNight() ? 0.75f : w.isSkyVisible(p.getBlockPos()) ? 1.25f : 1;
    }

    static final java.util.Map<java.util.UUID, Long> punchReady = new java.util.HashMap<>();

    /** Empty-hand punch: a quick jab of fire from the fist, like firebending martial arts in the show. */
    static void punch(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        long now = w.getTime();
        if (p.isSubmergedInWater() || punchReady.getOrDefault(p.getUuid(), 0L) > now) return;
        punchReady.put(p.getUuid(), now + 10);
        Vec3d dir = p.getRotationVector();
        Fx.snd(w, p.getPos(), SoundEvents.ITEM_FIRECHARGE_USE, 0.6f, 1.6f);
        for (int i = 0; i < 6; i++) Fx.v(w, ParticleTypes.FLAME, Fx.hand(p), dir.multiply(0.5).add(w.random.nextGaussian() * 0.05, w.random.nextGaussian() * 0.05, w.random.nextGaussian() * 0.05));
        Fx.carry(p, Fx.glow(w, Fx.hand(p), Fx.FIRE, 0.5f), 0.5f, Fx.hand(p), dir, 1.6, 12, 0.6, at -> {
            Fx.p(w, ParticleTypes.FLAME, at, 2, 0.06, 0.01);
            Fx.light(w, at, 2);
        }, (at, e) -> {
            Fx.p(w, ParticleTypes.FLAME, at, 10, 0.15, 0.08);
            if (e != null) { Fx.hurt(p, e, 4 * power(p)); e.setOnFireFor(3); Fx.push(e, e.getVelocity().add(dir.multiply(0.3))); }
            return true;
        });
    }

    static void burst(ServerWorld w, Vec3d at, int n) {
        Fx.p(w, ParticleTypes.FLAME, at, n, 0.2, 0.18);
        Fx.p(w, ParticleTypes.LAVA, at, n / 6, 0.3, 0);
        Fx.p(w, ParticleTypes.LARGE_SMOKE, at, n / 4, 0.3, 0.05);
    }

    /** Fireball. Sneak: three at once in a spread. */
    static boolean blast(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_BLAZE_SHOOT, 1, 1.2f);
        for (int i = p.isSneaking() ? -1 : 0; i <= (p.isSneaking() ? 1 : 0); i++) {
            Vec3d dir = p.getRotationVector().rotateY((float) Math.toRadians(i * 10));
            Fx.carry(p, Fx.glow(w, Fx.hand(p), Fx.FIRE, 0.9f), 0.9f, Fx.hand(p), dir, 1.8, 25, 0.9, at -> {
                Fx.light(w, at, 3);
                if (w.random.nextInt(3) == 0) Fx.flare(w, at, Fx.FIRE, 0.4f, dir.multiply(-0.1).add(0, 0.05, 0), 5);
                Fx.p(w, ParticleTypes.FLAME, at, 3, 0.12, 0.01);
                Fx.p(w, EMBER, at, 1, 0.1, 0);
                Fx.p(w, CORE, at, 1, 0.03, 0);
            }, (at, e) -> {
                burst(w, at, 30);
                for (int k = 0; k < 6; k++) Fx.flare(w, at, Fx.FIRE, 0.6f, new Vec3d(w.random.nextGaussian(), w.random.nextDouble(), w.random.nextGaussian()).multiply(0.25), 8);
                Fx.shake(w, at, 10, 1.5f, 0);
                Fx.p(w, ParticleTypes.EXPLOSION, at, 1, 0, 0);
                Fx.snd(w, at, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.5f, 1.7f);
                if (e != null) {
                    Fx.hurt(p, e, 7 * power(p));
                    e.setOnFireFor(5);
                    Fx.push(e, e.getVelocity().add(dir.multiply(0.6)).add(0, 0.2, 0));
                }
                return true;
            });
        }
        return true;
    }

    /** 2.5 seconds of fire pouring from your hands wherever you look. */
    static boolean flamethrower(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Bending.every(age -> {
            if (age > 50 || !Bending.alive(p)) return false;
            Vec3d look = p.getRotationVector(), from = Fx.hand(p);
            for (int i = 0; i < 14; i++) {
                Vec3d spread = new Vec3d(w.random.nextGaussian(), w.random.nextGaussian(), w.random.nextGaussian()).multiply(0.07);
                Fx.v(w, i % 4 == 0 ? ParticleTypes.SMALL_FLAME : ParticleTypes.FLAME, from, look.add(spread).multiply(0.75));
            }
            Fx.v(w, ParticleTypes.LARGE_SMOKE, from.add(look.multiply(3)), look.multiply(0.3).add(0, 0.05, 0));
            for (int i = 0; i < 3; i++)
                Fx.flare(w, from.add(look.multiply(0.5)), Fx.FIRE, (0.7f + w.random.nextFloat() * 0.6f) * Bending.size(p), look.multiply(1.4 * Bending.size(p)).add(w.random.nextGaussian() * 0.08, w.random.nextGaussian() * 0.08, w.random.nextGaussian() * 0.08), 9);
            Fx.light(w, from.add(look.multiply(3)), 2);
            if (age % 5 == 0) Fx.snd(w, from, SoundEvents.ENTITY_BLAZE_BURN, 0.8f, 0.6f + w.random.nextFloat() * 0.3f);
            if (age % 4 == 0)
                for (LivingEntity e : Fx.near(p, p.getBoundingBox().expand(8 * Bending.size(p)))) {
                    Vec3d to = e.getBoundingBox().getCenter().subtract(p.getEyePos());
                    if (to.length() < 8 * Bending.size(p) && to.normalize().dotProduct(look) > 0.85) { Fx.hurt(p, e, 2 * power(p)); e.setOnFireFor(4); }
                }
            return true;
        });
        return true;
    }

    /** Fly in the look direction on jets of flame for a second. */
    static boolean jets(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.ITEM_FIRECHARGE_USE, 1, 0.7f);
        Bending.noFall(p, 100);
        Bending.every(age -> {
            if (age > 22 || !Bending.alive(p)) return false;
            Vec3d look = p.getRotationVector();
            Fx.push(p, look.multiply(1.25));
            Vec3d feet = p.getPos().add(0, 0.2, 0);
            for (int i = 0; i < 6; i++) Fx.v(w, ParticleTypes.FLAME, feet, look.multiply(-0.4).add(w.random.nextGaussian() * 0.05, -0.1, w.random.nextGaussian() * 0.05));
            Fx.p(w, ParticleTypes.LARGE_SMOKE, feet, 1, 0.1, 0.02);
            Fx.flare(w, feet, Fx.FIRE, 0.6f, look.multiply(-0.5).add(0, -0.15, 0), 6);
            Fx.light(w, p.getPos().add(0, 1, 0), 2);
            Fx.p(w, EMBER, feet, 2, 0.2, 0);
            if (age % 4 == 0) Fx.snd(w, feet, SoundEvents.ENTITY_BLAZE_SHOOT, 0.5f, 0.6f);
            return true;
        });
        return true;
    }

    /** Ring of fire that rushes outward, burning and throwing back everything around you. */
    static boolean ring(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d c = p.getPos();
        Set<LivingEntity> hit = new HashSet<>();
        Fx.snd(w, c, SoundEvents.ENTITY_BLAZE_SHOOT, 1.2f, 0.5f);
        Fx.snd(w, c, SoundEvents.ITEM_FIRECHARGE_USE, 1.2f, 0.5f);
        for (int i = 0; i < 30; i++) Fx.v(w, ParticleTypes.FLAME, c.add(0, 0.1, 0), new Vec3d(0, 0.3 + w.random.nextDouble() * 0.4, 0).add(w.random.nextGaussian() * 0.05, 0, w.random.nextGaussian() * 0.05));
        Fx.shake(w, c, 12, 2, 0);
        Bending.every(age -> {
            if (age > 12) return false;
            Fx.light(w, c.add(0, 1, 0), 2);
            double r = (0.8 + age * 0.75) * Bending.size(p);
            for (int i = 0; i < r * 10; i++) {
                double a = Math.PI * 2 * i / (r * 10);
                Vec3d at = c.add(Math.cos(a) * r, 0.2, Math.sin(a) * r);
                Fx.v(w, ParticleTypes.FLAME, at, new Vec3d(Math.cos(a) * 0.08, 0.12 + w.random.nextDouble() * 0.15, Math.sin(a) * 0.08));
                if (i % 3 == 0) Fx.p(w, EMBER, at.add(0, 0.4, 0), 1, 0.1, 0);
                if (i % 4 == age % 4) Fx.flare(w, at.add(0, 0.3, 0), Fx.FIRE, 0.9f, new Vec3d(Math.cos(a) * 0.3, 0.05, Math.sin(a) * 0.3), 6);
            }
            for (LivingEntity e : Fx.near(p, new Box(c, c).expand(r + 0.5, 2, r + 0.5))) {
                Vec3d out = e.getPos().subtract(c);
                if (out.horizontalLength() <= r + 0.5 && hit.add(e)) {
                    Fx.hurt(p, e, 6 * power(p));
                    e.setOnFireFor(5);
                    Fx.push(e, Fx.flat(out).multiply(1.3).add(0, 0.45, 0));
                }
            }
            return true;
        });
        return true;
    }

    /** Charge for 1.5 seconds, then lightning strikes what you look at and arcs to up to 3 more targets. */
    static boolean lightning(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_CREEPER_PRIMED, 1, 1.8f);
        Bending.every(age -> {
            if (!Bending.alive(p)) return false;
            Vec3d c = p.getPos();
            if (age > 0 && age < 30 && p.hurtTime > 0) {
                // Lost focus: the gathered lightning bursts out of your hands (Zuko's backfire).
                Fx.jagged(w, BOLT, Fx.hand(p), Fx.hand(p).add(w.random.nextGaussian(), w.random.nextGaussian(), w.random.nextGaussian()));
                Fx.p(w, ParticleTypes.EXPLOSION, Fx.hand(p), 1, 0, 0);
                Fx.snd(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE, 0.8f, 1.6f);
                p.damage(p.getDamageSources().lightningBolt(), 4);
                Bending.say(p, "You lost focus and the lightning backfired!");
                return false;
            }
            if (age < 30) {
                for (int k = 0; k < 2; k++) {
                    double a = age * 0.6 + k * Math.PI, h = (age % 15) / 15.0 * 2.2;
                    Fx.p(w, ParticleTypes.ELECTRIC_SPARK, c.add(Math.cos(a) * 0.8, h, Math.sin(a) * 0.8), 2, 0.05, 0.05);
                }
                Fx.jagged(w, BOLT, Fx.hand(p), Fx.hand(p).add(w.random.nextGaussian() * 0.6, w.random.nextGaussian() * 0.6, w.random.nextGaussian() * 0.6));
                if (age % 6 == 0) Fx.snd(w, c, SoundEvents.BLOCK_BEACON_POWER_SELECT, 0.5f, 1.5f + age / 30f);
                Fx.light(w, Fx.hand(p), 2);
                return true;
            }
            Fx.Aim aim = Fx.aim(p, 60);
            Fx.jagged(w, BOLT, Fx.hand(p), aim.pos());
            Fx.jagged(w, ParticleTypes.ELECTRIC_SPARK, Fx.hand(p), aim.pos());
            LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(w);
            if (bolt != null) { bolt.refreshPositionAfterTeleport(aim.pos()); bolt.setCosmetic(true); w.spawnEntity(bolt); }
            Fx.snd(w, aim.pos(), SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, 2, 1.2f);
            Fx.p(w, ParticleTypes.FLASH, aim.pos(), 1, 0, 0);
            Fx.shake(w, aim.pos(), 40, 4, 6);
            Fx.light(w, aim.pos(), 10);
            Set<LivingEntity> hit = new HashSet<>();
            for (LivingEntity e : Fx.near(p, new Box(aim.pos(), aim.pos()).expand(2.5))) { hit.add(e); Fx.hurt(p, e, 12 * power(p)); e.setOnFireFor(3); }
            Vec3d from = aim.pos();
            for (int chain = 0; chain < 3 + Bending.level(p) / 3; chain++) { // masters chain further
                LivingEntity next = null;
                for (LivingEntity e : Fx.near(p, new Box(from, from).expand(7))) if (!hit.contains(e)) { next = e; break; }
                if (next == null) break;
                Vec3d to = next.getBoundingBox().getCenter();
                Fx.jagged(w, BOLT, from, to);
                Fx.jagged(w, ParticleTypes.ELECTRIC_SPARK, from, to);
                hit.add(next);
                Fx.hurt(p, next, 7 * power(p));
                from = to;
            }
            return false;
        });
        return true;
    }

    /** Focus through your third eye, then a thin beam that detonates where it lands (no block damage). */
    static boolean combustion(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.BLOCK_BEACON_ACTIVATE, 1, 1.6f);
        Bending.every(age -> {
            if (!Bending.alive(p)) return false;
            Vec3d brow = p.getEyePos().add(0, 0.25, 0).add(p.getRotationVector().multiply(0.3));
            if (age < 20) {
                Fx.p(w, CORE, brow, 2, 0.02, 0);
                Fx.ringAround(w, EMBER, brow, p.getRotationVector(), 0.6 - age * 0.025, 8, age * 0.4);
                return true;
            }
            Fx.Aim aim = Fx.aim(p, 70);
            Fx.line(w, CORE, brow, aim.pos(), 0.3);
            Fx.line(w, ParticleTypes.SMALL_FLAME, brow, aim.pos(), 0.6);
            Fx.snd(w, brow, SoundEvents.ENTITY_BLAZE_SHOOT, 1, 2);
            Vec3d at = aim.pos();
            w.createExplosion(p, null, null, at.x, at.y, at.z, 3.5f * Bending.size(p), false, World.ExplosionSourceType.NONE);
            burst(w, at, 120);
            Fx.p(w, ParticleTypes.EXPLOSION_EMITTER, at, 1, 0, 0);
            for (int k = 0; k < 14; k++) Fx.flare(w, at, Fx.FIRE, 1.2f, new Vec3d(w.random.nextGaussian(), w.random.nextDouble() * 1.2, w.random.nextGaussian()).multiply(0.5), 12);
            Fx.shake(w, at, 40, 6, 4);
            Fx.light(w, at.add(0, 1, 0), 15);
            return false;
        });
        return true;
    }
}
