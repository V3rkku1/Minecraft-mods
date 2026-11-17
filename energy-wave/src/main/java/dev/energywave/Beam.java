package dev.energywave;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** A beam that travels forward a few blocks per tick, drawn with particles (skipped: custom entity + renderer). */
final class Beam {
    static final int RANGE = 64;
    static final double SPEED = 3, STEP = 0.25, PATH_STEP = 4;
    static final float MAX_POWER = 10, PATH_POWER = 4;
    private static final DustParticleEffect CORE = new DustParticleEffect(new Vector3f(0.9f, 1f, 1f), 1.5f);
    private static final DustParticleEffect SPIRAL = new DustParticleEffect(new Vector3f(0.5f, 0.85f, 1f), 1f);
    private static final List<Beam> ACTIVE = new ArrayList<>();

    private final ServerWorld world;
    private final LivingEntity owner;
    private final Vec3d eye, dir, u, v;
    private final double len;
    private final float f;
    private final DustParticleEffect glow;
    private final Set<Entity> hit = new HashSet<>();
    private double d = 1.5, nextBlast = PATH_STEP;

    static void register() {
        ServerTickEvents.END_WORLD_TICK.register(w -> ACTIVE.removeIf(b -> b.world == w && b.tick()));
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> ACTIVE.clear()); // beams of a closed world never finish
    }

    static void fire(ServerWorld world, LivingEntity owner, float f) { ACTIVE.add(new Beam(world, owner, f)); }

    private Beam(ServerWorld world, LivingEntity owner, float f) {
        this.world = world; this.owner = owner; this.f = f;
        eye = owner.getEyePos();
        dir = owner.getRotationVec(1f);
        len = world.raycast(new RaycastContext(eye, eye.add(dir.multiply(RANGE)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, owner)).getPos().distanceTo(eye);
        Vec3d side = dir.crossProduct(new Vec3d(0, 1, 0));
        u = (side.lengthSquared() < 1e-4 ? new Vec3d(1, 0, 0) : side).normalize(); // looking straight up/down has no "side"
        v = dir.crossProduct(u);
        glow = new DustParticleEffect(new Vector3f(0.15f, 0.5f, 1f), 1.5f + 2.5f * f);
    }

    /** Advances the beam; true when it is finished. */
    private boolean tick() {
        double from = d, to = Math.min(len, d + SPEED);
        for (; d < to; d += STEP) slice(d);
        for (; nextBlast <= to && nextBlast < len - PATH_STEP; nextBlast += PATH_STEP) explode(at(nextBlast), Blast.power(nextBlast, PATH_POWER * f));
        hurt(from, to);
        if (to < len) return false;
        impact();
        return true;
    }

    /** One cross-section: white core, blue glow, two strands spiralling around it. */
    private void slice(double at) {
        Vec3d p = at(at);
        double r = 0.4 + 0.5 * f, a = at * 1.3;
        send(CORE, p, 1, 0, 0);
        send(glow, p, 2, 0.1 + 0.15 * f, 0);
        for (int s = 0; s < 2; s++) send(SPIRAL, p.add(u.multiply(Math.cos(a + s * Math.PI) * r)).add(v.multiply(Math.sin(a + s * Math.PI) * r)), 1, 0, 0);
        if (world.random.nextInt(6) == 0) send(ParticleTypes.ELECTRIC_SPARK, p, 1, r, 0.1);
    }

    private void hurt(double from, double to) {
        double r = 1 + f;
        Box box = new Box(at(from), at(to)).expand(r);
        for (Entity e : world.getOtherEntities(owner, box, e -> e instanceof LivingEntity && !hit.contains(e))) {
            if (Blast.distToSegment(e.getBoundingBox().getCenter(), eye, dir, from, to) > r + e.getWidth() / 2) continue;
            hit.add(e);
            e.damage(world.getDamageSources().indirectMagic(owner, owner), 6 + 14 * f);
            e.addVelocity(dir.multiply(1 + f).add(0, 0.4, 0));
            e.velocityModified = true;
        }
    }

    /** Flash, shockwave ring and burst where the beam lands. */
    private void impact() {
        Vec3d p = at(len);
        explode(p, Blast.power(len, MAX_POWER * f));
        send(ParticleTypes.FLASH, p, 1, 0, 0);
        send(ParticleTypes.SONIC_BOOM, p, 1, 0, 0);
        send(glow, p, (int) (60 + 120 * f), 1 + 2 * f, 0);
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI / 24;
            Vec3d out = u.multiply(Math.cos(a)).add(v.multiply(Math.sin(a)));
            world.getPlayers().forEach(pl -> world.spawnParticles(pl, ParticleTypes.SOUL_FIRE_FLAME, true, p.x, p.y, p.z, 0, out.x, out.y, out.z, 0.4 + 0.6 * f));
        }
        if (f >= 1) world.playSound(null, p.x, p.y, p.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.PLAYERS, 3f, 1.2f);
    }

    private Vec3d at(double dist) { return eye.add(dir.multiply(dist)); }

    private void explode(Vec3d p, float power) {
        if (power > 0.5f) world.createExplosion(owner, p.x, p.y, p.z, power, World.ExplosionSourceType.TNT);
    }

    /** force=true so the whole 64-block beam shows, not just the 32 blocks vanilla sends by default. */
    private void send(ParticleEffect e, Vec3d p, int count, double spread, double speed) {
        for (ServerPlayerEntity pl : world.getPlayers()) world.spawnParticles(pl, e, true, p.x, p.y, p.z, count, spread, spread, spread, speed);
    }
}
