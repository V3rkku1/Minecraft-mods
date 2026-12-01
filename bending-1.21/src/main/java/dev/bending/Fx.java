package dev.bending;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.Brightness;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.AffineTransformation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/** Particle shapes, aiming, damage and flying-rock helpers shared by all elements. */
final class Fx {
    static final Vec3d UP = new Vec3d(0, 1, 0);

    static void p(ServerWorld w, ParticleEffect t, Vec3d at, int n, double spread, double speed) {
        w.spawnParticles(t, at.x, at.y, at.z, n, spread, spread, spread, speed);
    }

    /** One particle moving with velocity v (count 0 = directional mode). */
    static void v(ServerWorld w, ParticleEffect t, Vec3d at, Vec3d v) { w.spawnParticles(t, at.x, at.y, at.z, 0, v.x, v.y, v.z, 1); }

    static ParticleEffect dust(int rgb, float size) {
        return new DustParticleEffect(new Vector3f((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f), size);
    }

    static ParticleEffect block(BlockState s) { return new BlockStateParticleEffect(ParticleTypes.BLOCK, s); }

    static void snd(ServerWorld w, Vec3d at, SoundEvent s, float vol, float pitch) { w.playSound(null, at.x, at.y, at.z, s, SoundCategory.PLAYERS, vol, pitch); }

    static void snd(ServerWorld w, Vec3d at, net.minecraft.registry.entry.RegistryEntry<SoundEvent> s, float vol, float pitch) { snd(w, at, s.value(), vol, pitch); }

    static void line(ServerWorld w, ParticleEffect t, Vec3d a, Vec3d b, double step) {
        double len = a.distanceTo(b);
        for (double d = 0; d < len; d += step) p(w, t, a.lerp(b, d / len), 1, 0.02, 0);
    }

    /** Zig-zag line, like a lightning arc. */
    static void jagged(ServerWorld w, ParticleEffect t, Vec3d a, Vec3d b) {
        int n = (int) (a.distanceTo(b) * 1.2) + 2;
        Vec3d prev = a;
        for (int i = 1; i <= n; i++) {
            Vec3d next = a.lerp(b, i / (double) n);
            if (i < n) next = next.add((w.random.nextDouble() - .5) * .8, (w.random.nextDouble() - .5) * .8, (w.random.nextDouble() - .5) * .8);
            line(w, t, prev, next, 0.25);
            prev = next;
        }
    }

    static void ring(ServerWorld w, ParticleEffect t, Vec3d c, double r, int n) {
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n;
            p(w, t, c.add(Math.cos(a) * r, 0, Math.sin(a) * r), 1, 0.02, 0);
        }
    }

    /** Circle of radius r around axis `dir`, rotated by `spin`. */
    static void ringAround(ServerWorld w, ParticleEffect t, Vec3d c, Vec3d dir, double r, int n, double spin) {
        Vec3d a = dir.crossProduct(Math.abs(dir.y) > 0.9 ? new Vec3d(1, 0, 0) : UP).normalize(), b = dir.crossProduct(a).normalize();
        for (int i = 0; i < n; i++) {
            double ang = spin + Math.PI * 2 * i / n;
            p(w, t, c.add(a.multiply(Math.cos(ang) * r)).add(b.multiply(Math.sin(ang) * r)), 1, 0.02, 0);
        }
    }

    static Vec3d flat(Vec3d v) { Vec3d f = new Vec3d(v.x, 0, v.z); return f.lengthSquared() < 1e-4 ? new Vec3d(0, 0, 1) : f.normalize(); }

    /** Point just in front of the right hand. */
    static Vec3d hand(ServerPlayerEntity p) {
        return p.getEyePos().add(p.getRotationVector().multiply(0.6)).add(Vec3d.fromPolar(0, p.getYaw() + 90).multiply(0.35)).add(0, -0.35, 0);
    }

    record Aim(Vec3d pos, LivingEntity entity) {}

    /** What the player is looking at, up to `range` blocks: the first living entity, else the block, else the end of the range. */
    static Aim aim(ServerPlayerEntity p, double range) {
        Vec3d eye = p.getEyePos(), end = eye.add(p.getRotationVector().multiply(range));
        BlockHitResult b = p.getWorld().raycast(new RaycastContext(eye, end, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
        if (b.getType() != HitResult.Type.MISS) end = b.getPos();
        EntityHitResult e = ProjectileUtil.raycast(p, eye, end, p.getBoundingBox().stretch(end.subtract(eye)).expand(1),
                x -> x instanceof LivingEntity && x.isAlive() && !x.isSpectator(), eye.squaredDistanceTo(end));
        return e != null ? new Aim(e.getEntity().getBoundingBox().getCenter(), (LivingEntity) e.getEntity()) : new Aim(end, null);
    }

    /** Ground surface y (top of the first solid block) at or below `from`, searching `depth` blocks; water counts. */
    static double ground(ServerWorld w, Entity e, Vec3d from, double depth) {
        BlockHitResult b = w.raycast(new RaycastContext(from, from.add(0, -depth, 0), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.ANY, e));
        return b.getType() == HitResult.Type.MISS ? from.y - depth : b.getPos().y;
    }

    /** Top solid block of the column at pos, searching 4 up and 6 down; null if none. */
    static BlockPos surface(ServerWorld w, BlockPos pos) {
        for (int dy = 4; dy >= -6; dy--) {
            BlockPos q = pos.up(dy);
            if (w.getBlockState(q).isSolidBlock(w, q) && !w.getBlockState(q.up()).isSolidBlock(w, q.up())) return q;
        }
        return null;
    }

    /** Earth material under the player (or stone), as a full block. */
    static BlockState earth(ServerWorld w, BlockPos under) {
        BlockState s = w.getBlockState(under);
        return s.isSolidBlock(w, under) && !s.hasBlockEntity() && s.isFullCube(w, under) ? s : Blocks.STONE.getDefaultState();
    }

    // Bosses (any LivingEntity) share these with players; only players scale with mastery.
    static float size(LivingEntity e) { return e instanceof ServerPlayerEntity p ? Bending.size(p) : 1; }

    static List<LivingEntity> near(LivingEntity p, Box box) {
        return ((ServerWorld) p.getWorld()).getEntitiesByClass(LivingEntity.class, box, e -> e != p && e.isAlive() && !e.isSpectator());
    }

    static void hurt(LivingEntity p, LivingEntity e, float dmg) {
        e.timeUntilRegen = 0; // bending hits stack with each other instead of being swallowed by hurt immunity
        if (p instanceof ServerPlayerEntity sp) e.damage(p.getDamageSources().playerAttack(sp), dmg * Bending.strength(sp));
        else e.damage(p.getDamageSources().mobAttack(p), dmg);
    }

    static void push(Entity e, Vec3d v) {
        e.setVelocity(v);
        e.velocityModified = true;
        e.fallDistance = 0;
    }

    /**
     * Moves a point from `start` along `dir`, `speed` blocks per tick for `life` ticks. `trail` draws it every half block.
     * `hit` is called once per living entity touched (radius `r`) and once with null when it hits a block; true stops it.
     */
    static void bolt(LivingEntity p, Vec3d start, Vec3d dir, double speed, int life, double r,
                     Consumer<Vec3d> trail, BiPredicate<Vec3d, LivingEntity> hit) {
        ServerWorld w = (ServerWorld) p.getWorld();
        Vec3d[] pos = {start};
        Set<LivingEntity> done = new HashSet<>();
        double reach = r * size(p);
        Bending.every(age -> {
            if (age >= life) return false;
            int steps = (int) Math.ceil(speed / 0.5);
            for (int i = 0; i < steps; i++) {
                Vec3d next = pos[0].add(dir.multiply(speed / steps));
                BlockHitResult b = w.raycast(new RaycastContext(pos[0], next, RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, p));
                if (b.getType() != HitResult.Type.MISS) { hit.test(b.getPos(), null); return false; }
                pos[0] = next;
                trail.accept(next);
                for (LivingEntity e : near(p, new Box(next, next).expand(reach)))
                    if (done.add(e) && hit.test(next, e)) return false;
            }
            return true;
        });
    }

    // ---- flying blocks (block display entities) ----

    static final Set<Entity> live = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    static BlockDisplayEntity rock(ServerWorld w, Vec3d at, BlockState s, float scale) {
        BlockDisplayEntity d = new BlockDisplayEntity(EntityType.BLOCK_DISPLAY, w);
        d.setBlockState(s);
        d.addCommandTag(Bending.TEMP_TAG);
        d.setPosition(at);
        turn(d, 0, scale, 0);
        live.add(d);
        w.spawnEntity(d);
        return d;
    }

    // ---- visuals beyond particles ----

    // FIRE, WATER and AIR have no model, so vanilla shows nothing; the client mod draws them as flames, water and wind (Visuals).
    static final BlockState FIRE = Blocks.CAVE_AIR.getDefaultState(), WATER = Blocks.WATER.getDefaultState(),
            ICE = Blocks.ICE.getDefaultState(), AIR = Blocks.STRUCTURE_VOID.getDefaultState();

    /** Block display lit at full brightness (flames and water glow at night too). */
    static BlockDisplayEntity glow(ServerWorld w, Vec3d at, BlockState s, float scale) {
        BlockDisplayEntity d = rock(w, at, s, scale);
        d.setBrightness(Brightness.FULL);
        return d;
    }

    /** A short-lived block (a lick of flame, a splash of water) that flies with `vel`, slowing down and shrinking away. */
    static void flare(ServerWorld w, Vec3d at, BlockState s, float scale, Vec3d vel, int life) {
        BlockDisplayEntity d = glow(w, at, s, scale);
        float spin = w.random.nextFloat() * 6;
        Vec3d[] pos = {at};
        Bending.every(age -> {
            if (age >= life || d.isRemoved()) { d.discard(); return false; }
            if (age == life / 2) turn(d, spin, 0.05f, life - age); // full size first, then the client shrinks it smoothly
            pos[0] = pos[0].add(vel.multiply(Math.pow(0.85, age)));
            d.setPosition(pos[0]);
            return true;
        });
    }

    /** bolt() carrying a spinning block display along; it vanishes when the bolt ends. */
    static void carry(LivingEntity p, BlockDisplayEntity d, float scale, Vec3d start, Vec3d dir, double speed, int life, double r,
                      Consumer<Vec3d> trail, BiPredicate<Vec3d, LivingEntity> hit) {
        int[] spin = {0};
        float big = scale * size(p);
        bolt(p, start, dir, speed, life, r, at -> { d.setPosition(at); turn(d, spin[0]++ * 0.6f, big, 1); trail.accept(at); },
                (at, e) -> { boolean stop = hit.test(at, e); if (stop || e == null) d.discard(); return stop; });
        Bending.later(life + 1, d::discard);
    }

    /** Real light for a few ticks (an invisible light block), so fire lights up the night and caves. */
    static void light(ServerWorld w, Vec3d at, int ticks) {
        BlockPos q = BlockPos.ofFloored(at);
        if (!w.getBlockState(q).isAir()) return;
        BlockState l = Blocks.LIGHT.getDefaultState();
        w.setBlockState(q, l);
        Bending.temp(new Bending.TempBlock(w, q, l, Blocks.AIR.getDefaultState()), ticks);
    }

    /** Camera shake (and optional white flash, in ticks) for players within `radius`, fading with distance. */
    static void shake(ServerWorld w, Vec3d at, double radius, float strength, int flash) {
        for (ServerPlayerEntity pl : w.getPlayers(pl -> pl.squaredDistanceTo(at) < radius * radius)) {
            var buf = net.fabricmc.fabric.api.networking.v1.PacketByteBufs.create();
            buf.writeFloat(strength * (float) (1 - pl.getPos().distanceTo(at) / radius));
            buf.writeByte(flash);
            Bending.send(pl, Bending.FX, buf);
        }
    }

    /** Shows a display with any rotation and size, centered `offset` away from its position. */
    static void shape(BlockDisplayEntity d, Quaternionf q, Vector3f size, Vector3f offset, int ticks) {
        d.setTransformation(new AffineTransformation(q.transform(new Vector3f(size).mul(-0.5f)).add(offset), q, size, null));
        d.setInterpolationDuration(ticks);
        d.setStartInterpolation(0);
    }

    /**
     * Makes the display ride `vehicle` (a player, or another display in a chain, since each entity takes one passenger).
     * Riders move with their vehicle every frame on the client, so the shape stays glued on smoothly.
     * The rider's origin is about 1.35 blocks above a standing player's feet.
     */
    static BlockDisplayEntity ride(BlockDisplayEntity d, net.minecraft.entity.Entity vehicle) {
        d.setPosition(vehicle.getPassengerRidingPos(d)); // seat, before the client sees it
        d.startRiding(vehicle, true);
        // A player's own client never gets the passenger list of itself from the tracker; send it once the display exists there.
        if (vehicle instanceof ServerPlayerEntity pl)
            Bending.later(2, () -> { if (!pl.isRemoved()) pl.networkHandler.sendPacket(new net.minecraft.network.packet.s2c.play.EntityPassengersSetS2CPacket(pl)); });
        return d;
    }

    /** Rotates the block around its own center by `angle`, smoothly over `ticks` ticks. */
    static void turn(BlockDisplayEntity d, float angle, float scale, int ticks) {
        Quaternionf q = new Quaternionf().rotateXYZ(angle, angle * 0.7f, angle * 0.3f);
        Vector3f t = q.transform(new Vector3f(-scale / 2, -scale / 2, -scale / 2));
        d.setTransformation(new AffineTransformation(t, q, new Vector3f(scale), null));
        d.setInterpolationDuration(ticks);
        d.setStartInterpolation(0);
    }
}
