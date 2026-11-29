package dev.energywave;

import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/** Beam geometry shared by server (damage) and client (rendering, sound). Both derive it from the item use time, so nothing is sent over the network. */
public final class Beam {
    /** Ticks the entity has been holding a Wave Orb, or -1. */
    public static int useTicks(LivingEntity e) {
        return e.isUsingItem() && e.getActiveItem().isOf(EnergyWave.WAVE_ORB) ? e.getItemUseTime() : -1;
    }

    public static boolean charging(int ticks) { return ticks >= 0 && ticks < Blast.CHARGE; }
    public static boolean firing(int ticks) { return ticks >= Blast.CHARGE && ticks < Blast.CHARGE + Blast.MAX_FIRE; }
    public static float charge(float ticks) { return Blast.charge(ticks); }
    public static double length(float fireTicks, double hit) { return Blast.length(fireTicks, hit); }

    /** Where the energy ball sits: in front of the chest, between the hands. */
    public static Vec3d hand(LivingEntity e, float tickDelta) {
        return e.getCameraPosVec(tickDelta).add(e.getRotationVec(tickDelta).multiply(0.9)).add(0, -0.3, 0);
    }

    /** Distance from the eyes to the first block in the look direction (RANGE if none). */
    public static double hit(World w, LivingEntity e, float tickDelta) {
        Vec3d eye = e.getCameraPosVec(tickDelta), dir = e.getRotationVec(tickDelta);
        return w.raycast(new RaycastContext(eye, eye.add(dir.multiply(Blast.RANGE)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, e)).getPos().distanceTo(eye);
    }

    /** force=true so effects show to every player, not just those within 32 blocks. */
    static void send(ServerWorld w, ParticleEffect e, Vec3d p, int count, double spread, double speed) {
        for (ServerPlayerEntity pl : w.getPlayers()) w.spawnParticles(pl, e, true, p.x, p.y, p.z, count, spread, spread, spread, speed);
    }
}
