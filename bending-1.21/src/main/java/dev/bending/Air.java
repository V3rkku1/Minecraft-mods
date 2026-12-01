package dev.bending;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

final class Air {
    static final ParticleEffect WIND = Fx.dust(0xF2F7FF, 1.3f), GREY = Fx.dust(0xC9D3DE, 1.1f), SKY = Fx.dust(0xBFE3FF, 1f);

    static boolean use(ServerPlayerEntity p, int slot) {
        return switch (slot) {
            case 0 -> blast(p);
            case 1 -> scooter(p);
            case 2 -> glider(p);
            case 3 -> shield(p);
            case 4 -> tornado(p);
            default -> hurricane(p);
        };
    }

    static final java.util.Map<java.util.UUID, Long> swipeReady = new java.util.HashMap<>();

    /** Punch with an empty hand: a crescent of compressed air sweeps forward, knocking back whatever it hits. */
    static void swipe(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        long now = w.getTime();
        if (swipeReady.getOrDefault(p.getUuid(), 0L) > now) return;
        swipeReady.put(p.getUuid(), now + 12);
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1, 1.5f);
        Set<LivingEntity> hit = new HashSet<>();
        Vec3d look = p.getRotationVector();
        for (int i = -3; i <= 3; i++) {
            Vec3d dir = look.rotateY((float) Math.toRadians(i * 9));
            boolean mid = i == 0;
            Fx.bolt(p, p.getEyePos().add(0, -0.3, 0).add(dir.multiply(0.8)), dir, 1.4, 9, 0.7,
                    at -> {
                        Fx.p(w, Math.abs(Math.round(at.x * 3 + at.z * 3)) % 3 == 0 ? SKY : WIND, at, 1, 0.04, 0);
                        if (mid) Fx.flare(w, at, Fx.AIR, 1.4f, dir.multiply(0.4), 5);
                    },
                    (at, e) -> {
                        if (e == null) { Fx.p(w, ParticleTypes.POOF, at, 3, 0.1, 0.02); return true; }
                        if (hit.add(e)) {
                            Fx.hurt(p, e, 3);
                            e.extinguish();
                            Fx.push(e, look.multiply(1.1).add(0, 0.35, 0));
                            Fx.p(w, ParticleTypes.SWEEP_ATTACK, at, 1, 0, 0);
                        }
                        return false;
                    });
        }
    }

    static void doubleJump(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.ring(w, WIND, p.getPos(), 0.8, 14);
        Fx.p(w, ParticleTypes.CLOUD, p.getPos(), 8, 0.3, 0.02);
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_PHANTOM_FLAP, 0.8f, 1.6f);
    }

    /** A spiraling gust that throws back everything in its path. Sneak: blast the air behind you to leap away. */
    static boolean blast(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d dir = p.getRotationVector();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1, 1.6f);
        if (p.isSneaking()) {
            Fx.push(p, dir.multiply(-1.6).add(0, 0.5, 0));
            for (int i = 0; i < 20; i++) Fx.v(w, ParticleTypes.CLOUD, p.getEyePos(), dir.multiply(0.5).add(w.random.nextGaussian() * 0.1, w.random.nextGaussian() * 0.1, w.random.nextGaussian() * 0.1));
            return true;
        }
        int[] spin = {0};
        Fx.carry(p, Fx.rock(w, Fx.hand(p), Fx.AIR, 0.7f), 0.7f, Fx.hand(p), dir, 2.0, 15, 1.3, at -> {
            Fx.ringAround(w, WIND, at, dir, 0.25 + spin[0] * 0.012, 3, spin[0]++ * 0.6);
            if (spin[0] % 2 == 0) Fx.p(w, ParticleTypes.CLOUD, at, 1, 0.1, 0.01);
        }, (at, e) -> {
            if (e == null) { Fx.p(w, ParticleTypes.POOF, at, 15, 0.3, 0.05); return true; }
            e.extinguish();
            Fx.hurt(p, e, 2);
            Fx.push(e, dir.multiply(2).add(0, 0.5, 0));
            Fx.p(w, ParticleTypes.SWEEP_ATTACK, at, 1, 0, 0);
            return false; // keeps going and hits everyone in line
        });
        return true;
    }

    /** Ride a spinning ball of air just above the ground (or water) for 6 seconds. Steer by looking; sneak to stop. */
    static boolean scooter(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_PHANTOM_FLAP, 1, 0.8f);
        BlockDisplayEntity shell = Fx.ride(Fx.rock(w, p.getPos(), Fx.AIR, 1), p), inner = Fx.ride(Fx.rock(w, p.getPos(), Fx.AIR, 1), shell);
        Bending.every(age -> {
            if (age > 120 || !Bending.alive(p) || (age > 5 && p.isSneaking())) {
                Bending.noFall(p, 40);
                inner.discard(); shell.discard();
                Fx.p(w, ParticleTypes.POOF, p.getPos(), 12, 0.4, 0.05);
                return false;
            }
            // Two glass shells spinning opposite ways under your feet (rider origin is ~1.35 above the feet).
            Fx.shape(shell, new Quaternionf().rotateXYZ(age * 0.9f, age * 0.5f, 0), new Vector3f(0.95f), new Vector3f(0, -1.75f, 0), 1);
            Fx.shape(inner, new Quaternionf().rotateXYZ(-age * 0.7f, 0, age * 0.8f), new Vector3f(0.6f), new Vector3f(0, -1.75f, 0), 1);
            Vec3d pos = p.getPos();
            double ground = Fx.ground(w, p, pos.add(0, 0.5, 0), 6);
            double vy = Math.max(-0.5, Math.min(0.45, (ground + 1.1 - pos.y) * 0.4));
            Fx.push(p, Fx.flat(p.getRotationVector()).multiply(0.8).add(0, vy, 0));
            Vec3d ball = pos.add(0, -0.45, 0);
            for (int i = 0; i < 10; i++) {
                double a = age * 0.9 + i * Math.PI / 5, b = i * 0.63;
                Fx.p(w, i % 2 == 0 ? WIND : GREY, ball.add(Math.cos(a) * Math.cos(b) * 0.55, Math.sin(b) * 0.55, Math.sin(a) * Math.cos(b) * 0.55), 1, 0.02, 0);
            }
            Fx.p(w, ParticleTypes.CLOUD, new Vec3d(pos.x, ground + 0.1, pos.z), 1, 0.2, 0.01);
            if (age % 8 == 0) Fx.snd(w, pos, SoundEvents.ENTITY_PHANTOM_FLAP, 0.5f, 1.4f);
            return true;
        });
        return true;
    }

    /**
     * Aang's glider staff: open it (with a gust that lifts you off the ground) and glide where you look for 10 seconds.
     * Dive to gain speed, pull up to climb with it. Sneak, land or touch water to fold it.
     */
    static boolean glider(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        if (p.isOnGround()) Fx.push(p, Fx.flat(p.getRotationVector()).multiply(0.4).add(0, 1.2, 0));
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1.2f, 1.2f);
        Fx.snd(w, p.getPos(), SoundEvents.ITEM_ARMOR_EQUIP_ELYTRA, 1, 1.3f);
        Bending.noFall(p, 260);
        // Wing on the player, staff and the red tips riding the wing (one passenger each).
        BlockDisplayEntity wing = Fx.ride(Fx.rock(w, p.getPos(), Blocks.ORANGE_WOOL.getDefaultState(), 1), p);
        BlockDisplayEntity staff = Fx.ride(Fx.rock(w, p.getPos(), Blocks.STRIPPED_OAK_LOG.getDefaultState(), 1), wing);
        BlockDisplayEntity tips = Fx.ride(Fx.rock(w, p.getPos(), Blocks.RED_WOOL.getDefaultState(), 1), staff);
        double[] speed = {0.7};
        Vec3d c = p.getPos();
        Bending.every(age -> {
            boolean done = age > 200 || !Bending.alive(p) || (age > 8 && (p.isSneaking() || p.isOnGround() || p.isTouchingWater()));
            if (done) {
                for (BlockDisplayEntity d : new BlockDisplayEntity[]{tips, staff, wing}) d.discard();
                Fx.p(w, ParticleTypes.CLOUD, p.getPos().add(0, 2, 0), 10, 0.8, 0.02);
                Fx.snd(w, p.getPos(), SoundEvents.ITEM_ARMOR_EQUIP_LEATHER, 1, 1.4f);
                return false;
            }
            Vec3d look = p.getRotationVector();
            speed[0] = Math.max(0.35, Math.min(1.7, speed[0] - look.y * 0.07 - 0.008));
            if (age > 3) Fx.push(p, look.multiply(speed[0]).add(0, -0.07, 0));
            Quaternionf q = new Quaternionf().rotateY((float) Math.toRadians(-p.getYaw())).rotateX((float) Math.toRadians(p.getPitch() * 0.4));
            Fx.shape(wing, q, new Vector3f(3.4f, 0.07f, 1.2f), new Vector3f(0, 0.85f, 0), 1);
            Fx.shape(staff, q, new Vector3f(0.13f, 0.13f, 2.6f), q.transform(new Vector3f(0, 0.78f, 0)), 1);
            Fx.shape(tips, q, new Vector3f(3.5f, 0.08f, 0.25f), q.transform(new Vector3f(0, 0.86f, -0.45f)), 1);
            Vec3d side = Vec3d.fromPolar(0, p.getYaw() + 90).multiply(1.7), top = p.getPos().add(0, 2.2, 0);
            Fx.p(w, WIND, top.add(side), 1, 0.02, 0);
            Fx.p(w, WIND, top.subtract(side), 1, 0.02, 0);
            if (age % 12 == 0) Fx.snd(w, top, SoundEvents.ENTITY_PHANTOM_FLAP, 0.5f, 1.3f);
            if (age > 14) return true;
            for (int k = 0; k < 3; k++) {
                double a = age * 0.8 + k * Math.PI * 2 / 3, h = age * 0.6, r = 0.4 + h * 0.12;
                Fx.p(w, WIND, c.add(Math.cos(a) * r, h, Math.sin(a) * r), 1, 0.03, 0);
                Fx.p(w, ParticleTypes.CLOUD, c.add(Math.cos(a) * r, h, Math.sin(a) * r), 1, 0.03, 0.01);
            }
            return true;
        });
        return true;
    }

    /** A whirling sphere of wind around you for 4 seconds: arrows and other projectiles bounce off, creatures are pushed away. */
    static boolean shield(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.ITEM_ELYTRA_FLYING, 0.6f, 1.5f);
        BlockDisplayEntity[] shards = new BlockDisplayEntity[8];
        for (int i = 0; i < shards.length; i++) shards[i] = Fx.ride(Fx.rock(w, p.getPos(), Fx.AIR, 0.4f), i == 0 ? p : shards[i - 1]);
        Bending.every(age -> {
            if (age > 80 || !Bending.alive(p)) { for (int i = shards.length - 1; i >= 0; i--) shards[i].discard(); return false; }
            Vec3d c = p.getBoundingBox().getCenter();
            for (int i = 0; i < shards.length; i++) { // two tilted rings of spinning panes
                double a = age * 0.35 + i * Math.PI / 4 * 2, tilt = i % 2 == 0 ? 0.5 : -0.5;
                Vector3f at = new Vector3f((float) (Math.cos(a) * 2.3), (float) (Math.sin(a) * tilt * 2.3 - 0.45), (float) (Math.sin(a) * 2.3));
                Fx.shape(shards[i], new Quaternionf().rotateY((float) -a).rotateZ(age * 0.3f), new Vector3f(0.05f, 0.9f, 0.6f), at, 1);
            }
            for (int ring = 0; ring < 3; ring++) {
                Vec3d axis = new Vec3d(Math.cos(ring * 2.1 + age * 0.05), 1.2, Math.sin(ring * 2.1 + age * 0.05)).normalize();
                Fx.ringAround(w, ring == 0 ? WIND : SKY, c, axis, 2.6, 6, age * 0.45 + ring);
            }
            if (age % 3 == 0) Fx.p(w, ParticleTypes.CLOUD, c, 1, 1.5, 0.01);
            for (ProjectileEntity e : w.getEntitiesByClass(ProjectileEntity.class, p.getBoundingBox().expand(3.5), e -> e.getOwner() != p)) {
                Vec3d out = e.getPos().subtract(c).normalize();
                if (e.getVelocity().dotProduct(out) < 0) {
                    Fx.push(e, out.multiply(Math.max(0.8, e.getVelocity().length())));
                    e.setOwner(p);
                    Fx.p(w, ParticleTypes.POOF, e.getPos(), 3, 0.1, 0.02);
                }
            }
            for (LivingEntity e : Fx.near(p, p.getBoundingBox().expand(2.5)))
                Fx.push(e, Fx.flat(e.getPos().subtract(c)).multiply(0.7).add(0, 0.2, 0));
            if (age % 15 == 0) Fx.snd(w, c, SoundEvents.ENTITY_PHANTOM_FLAP, 0.7f, 0.8f);
            return true;
        });
        return true;
    }

    /** A tornado that drifts toward wherever you look for 6 seconds, sucking creatures in and spinning them up. */
    static boolean tornado(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Vec3d[] pos = {p.getPos().add(Fx.flat(p.getRotationVector()).multiply(3))};
        Set<LivingEntity> caught = new HashSet<>();
        Fx.snd(w, pos[0], SoundEvents.ITEM_ELYTRA_FLYING, 1, 0.6f);
        BlockPos under = Fx.surface(w, BlockPos.ofFloored(pos[0]));
        BlockState debrisState = under == null ? Blocks.DIRT.getDefaultState() : Fx.earth(w, under);
        BlockDisplayEntity[] debris = new BlockDisplayEntity[7];
        for (int i = 0; i < debris.length; i++) debris[i] = Fx.rock(w, pos[0], i % 3 == 2 ? Blocks.OAK_LEAVES.getDefaultState() : debrisState, 0.4f);
        BlockDisplayEntity[] funnel = new BlockDisplayEntity[7];
        for (int i = 0; i < funnel.length; i++) funnel[i] = Fx.rock(w, pos[0], Fx.AIR, 1);
        Bending.every(age -> {
            Vec3d c = pos[0];
            for (int i = 0; i < funnel.length; i++) { // stacked wind rings, wider toward the top
                float h = 0.4f + i * 1.15f, r = 1.2f + h * 0.55f;
                funnel[i].setPosition(c);
                Fx.shape(funnel[i], new Quaternionf().rotateY(age * 0.6f + i), new Vector3f(r, 1.3f, r), new Vector3f(0, h, 0), 1);
            }
            for (int i = 0; i < debris.length; i++) { // debris whirls up the funnel (orbit drawn by the client between ticks)
                double h = 0.5 + i, a = age * 0.5 + i * 1.7, r = 0.6 + h * 0.3;
                debris[i].setPosition(c);
                Fx.shape(debris[i], new Quaternionf().rotateXYZ(age * 0.4f + i, age * 0.3f, 0), new Vector3f(0.35f + (i % 3) * 0.1f),
                        new Vector3f((float) (Math.cos(a) * r), (float) h, (float) (Math.sin(a) * r)), 1);
            }
            if (age > 120 || !Bending.alive(p)) {
                for (BlockDisplayEntity d : debris) d.discard();
                for (BlockDisplayEntity d : funnel) d.discard();
                for (LivingEntity e : caught) if (e.isAlive()) Fx.push(e, Fx.flat(e.getPos().subtract(c)).multiply(1.4).add(0, 0.6, 0));
                Fx.p(w, ParticleTypes.CLOUD, c.add(0, 3, 0), 40, 1.5, 0.1);
                return false;
            }
            Vec3d target = Fx.aim(p, 30).pos();
            Vec3d move = Fx.flat(target.subtract(c)).multiply(Math.min(0.3, target.subtract(c).horizontalLength()));
            BlockPos g = Fx.surface(w, BlockPos.ofFloored(c.add(move)));
            pos[0] = c = g == null ? c.add(move) : new Vec3d(c.x + move.x, g.getY() + 1, c.z + move.z);
            for (double h = 0; h < 8; h += 0.35) {
                double r = 0.3 + h * 0.32, a = age * 0.55 + h * 0.9;
                Fx.p(w, ((int) (h * 3)) % 2 == 0 ? WIND : GREY, c.add(Math.cos(a) * r, h, Math.sin(a) * r), 1, 0.05, 0);
                if (((int) (h * 3)) % 4 == 0) Fx.p(w, ParticleTypes.CLOUD, c.add(Math.cos(a + Math.PI) * r, h, Math.sin(a + Math.PI) * r), 1, 0.05, 0.01);
            }
            if (g != null) Fx.p(w, Fx.block(Fx.earth(w, g)), c, 4, 1, 0.2);
            for (LivingEntity e : Fx.near(p, new Box(c, c).expand(6 * Bending.size(p), 8, 6 * Bending.size(p)).offset(0, 4, 0))) {
                Vec3d to = c.subtract(e.getPos());
                Vec3d in = Fx.flat(to), around = in.crossProduct(Fx.UP);
                double up = e.getY() - c.y < 6 ? 0.35 : 0.05;
                Fx.push(e, in.multiply(0.25).add(around.multiply(0.45)).add(0, up, 0));
                if (caught.add(e) || age % 10 == 0) Fx.hurt(p, e, 1);
            }
            if (age % 10 == 0) Fx.snd(w, c, SoundEvents.ENTITY_PHANTOM_FLAP, 1, 0.5f);
            return true;
        });
        return true;
    }

    /** Ultimate: fly inside a giant storm for 5 seconds with nearby creatures circling you, then release it in one huge blast. */
    static boolean hurricane(ServerPlayerEntity p) {
        ServerWorld w = p.getServerWorld();
        Fx.snd(w, p.getPos(), SoundEvents.ENTITY_ENDER_DRAGON_GROWL, 0.6f, 1.6f);
        Fx.snd(w, p.getPos(), SoundEvents.ITEM_ELYTRA_FLYING, 1, 0.5f);
        Bending.noFall(p, 200);
        BlockDisplayEntity[] storm = new BlockDisplayEntity[10];
        BlockState ground = Fx.earth(w, p.getBlockPos().down());
        for (int i = 0; i < storm.length; i++)
            storm[i] = Fx.ride(Fx.rock(w, p.getPos(), i % 2 == 0 ? Fx.AIR : i % 4 == 1 ? ground : Blocks.OAK_LEAVES.getDefaultState(), 0.5f), i == 0 ? p : storm[i - 1]);
        Bending.every(age -> {
            boolean end = !Bending.alive(p) || age >= 100 || (age > 10 && p.isSneaking());
            for (int i = storm.length - 1; i >= 0; i--) {
                if (end) { storm[i].discard(); continue; }
                double a = age * (0.3 + (i % 3) * 0.05) + i * 0.63, r = 3.5 + (i % 3);
                Fx.shape(storm[i], new Quaternionf().rotateXYZ(age * 0.3f + i, age * 0.2f, 0), new Vector3f(i % 2 == 0 ? 0.8f : 0.5f),
                        new Vector3f((float) (Math.cos(a) * r), (float) ((i % 4) * 0.8 - 1.8), (float) (Math.sin(a) * r)), 1);
            }
            if (!Bending.alive(p)) return false;
            Vec3d c = p.getBoundingBox().getCenter();
            if (end) {
                Fx.shake(w, c, 30, 6, 3);
                for (LivingEntity e : Fx.near(p, p.getBoundingBox().expand(9 * Bending.size(p)))) {
                    Fx.hurt(p, e, 8);
                    Fx.push(e, e.getPos().subtract(c).normalize().multiply(2.5).add(0, 0.8, 0));
                }
                Fx.p(w, ParticleTypes.SONIC_BOOM, c, 1, 0, 0);
                Fx.p(w, ParticleTypes.EXPLOSION_EMITTER, c, 1, 0, 0);
                for (int i = 0; i < 3; i++) Fx.ringAround(w, WIND, c, new Vec3d(i == 0 ? 0 : 1, 1, i == 2 ? 1 : 0).normalize(), 5, 50, 0);
                Fx.p(w, ParticleTypes.CLOUD, c, 80, 3, 0.2);
                Fx.snd(w, c, SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.5f, 1.2f);
                Fx.snd(w, c, SoundEvents.ENTITY_GENERIC_EXPLODE, 1, 0.7f);
                return false;
            }
            Fx.push(p, p.getRotationVector().multiply(0.7).add(0, 0.04, 0));
            for (int tier = 0; tier < 4; tier++) {
                double y = (tier - 1.5) * 1.6, r = 4 + tier * 0.8;
                for (int i = 0; i < 10; i++) {
                    double a = age * (0.35 - tier * 0.04) + i * Math.PI / 5 + tier;
                    Fx.p(w, (i + tier) % 3 == 0 ? GREY : WIND, c.add(Math.cos(a) * r, y, Math.sin(a) * r), 1, 0.1, 0);
                }
            }
            if (age % 2 == 0) Fx.p(w, ParticleTypes.CLOUD, c, 3, 3, 0.05);
            for (LivingEntity e : Fx.near(p, p.getBoundingBox().expand(7))) {
                Vec3d to = c.subtract(e.getPos());
                Vec3d around = Fx.flat(to).crossProduct(Fx.UP);
                Fx.push(e, p.getVelocity().add(around.multiply(0.6)).add(Fx.flat(to).multiply((to.horizontalLength() - 4) * 0.15)).add(0, to.y * 0.1, 0));
            }
            if (age % 10 == 0) Fx.snd(w, c, SoundEvents.ENTITY_ENDER_DRAGON_FLAP, 1, 0.6f);
            return true;
        });
        return true;
    }
}
