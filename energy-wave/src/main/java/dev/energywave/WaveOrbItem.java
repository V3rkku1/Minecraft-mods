package dev.energywave;

import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** Hold right click: charges for 2 s, then fires a beam for as long as you keep holding (max 5 s). Release fires a final blast. */
public class WaveOrbItem extends Item {
    static final int COOLDOWN = 60, BLAST_EVERY = 3;
    static final float BEAM_POWER = 5, FINAL_POWER = 10, BEAM_RADIUS = 1.2f;

    public WaveOrbItem(Settings settings) { super(settings); }

    @Override public int getMaxUseTime(ItemStack stack) { return 72000; }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.BOW; }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        user.setCurrentHand(hand);
        return TypedActionResult.consume(user.getStackInHand(hand));
    }

    @Override
    public void usageTick(World world, LivingEntity user, ItemStack stack, int remaining) {
        int t = getMaxUseTime(stack) - remaining;
        if (t >= Blast.CHARGE + Blast.MAX_FIRE) { user.stopUsingItem(); return; } // out of energy (both sides, so the client stops drawing too)
        if (!(world instanceof ServerWorld sw)) return;
        Vec3d hand = Beam.hand(user, 1f);
        if (t < Blast.CHARGE) { // blue flames get pulled into the ball
            for (int i = 0; i < 4; i++) {
                Vec3d from = hand.add(new Vec3d(sw.random.nextGaussian(), sw.random.nextGaussian(), sw.random.nextGaussian()).normalize().multiply(1.5));
                Vec3d v = hand.subtract(from); // count 0 makes dx/dy/dz the particle's velocity
                sw.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, from.x, from.y, from.z, 0, v.x, v.y, v.z, 0.12);
            }
            return;
        }
        int ft = t - Blast.CHARGE;
        if (ft == 0) sw.playSound(null, user.getBlockPos(), EnergyWave.FIRE, SoundCategory.PLAYERS, 2f, 1f);
        Vec3d eye = user.getEyePos(), dir = user.getRotationVec(1f);
        double hit = Beam.hit(sw, user, 1f), len = Blast.length(ft, hit);
        Vec3d end = eye.add(dir.multiply(len));

        for (Entity e : sw.getOtherEntities(user, new Box(hand, end).expand(BEAM_RADIUS + 1), e -> e instanceof LivingEntity)) {
            if (Blast.distToSegment(e.getBoundingBox().getCenter(), eye, dir, 0.5, len) > BEAM_RADIUS + e.getWidth() / 2) continue;
            e.damage(sw.getDamageSources().indirectMagic(user, user), 8); // hurt cooldown limits this to every 10 ticks
            e.addVelocity(dir.multiply(0.35)); // the beam pushes them along
            e.velocityModified = true;
        }
        if (len < hit || hit >= Blast.RANGE) return; // still travelling, or nothing to hit
        Beam.send(sw, ParticleTypes.ELECTRIC_SPARK, end, 6, 0.6, 0.4);
        Beam.send(sw, ParticleTypes.SOUL_FIRE_FLAME, end, 4, 0.5, 0.15);
        if (ft % BLAST_EVERY == 0) explode(sw, user, end, Blast.power(hit, BEAM_POWER));
    }

    /** Releasing after the beam fired ends it with one huge blast. */
    @Override
    public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remaining) {
        if (!(world instanceof ServerWorld sw) || getMaxUseTime(stack) - remaining < Blast.CHARGE) return;
        if (user instanceof PlayerEntity p) p.getItemCooldownManager().set(this, COOLDOWN);
        double hit = Beam.hit(sw, user, 1f);
        if (hit >= Blast.RANGE) return;
        Vec3d p = user.getEyePos().add(user.getRotationVec(1f).multiply(hit));
        explode(sw, user, p, Blast.power(hit, FINAL_POWER));
        sw.playSound(null, p.x, p.y, p.z, EnergyWave.BLAST, SoundCategory.PLAYERS, 4f, 1f);
        Beam.send(sw, ParticleTypes.FLASH, p, 1, 0, 0);
        Beam.send(sw, ParticleTypes.SONIC_BOOM, p, 1, 0, 0);
        for (int i = 0; i < 48; i++) { // shockwave ring
            double a = i * Math.PI / 24;
            sw.getPlayers().forEach(pl -> sw.spawnParticles(pl, ParticleTypes.SOUL_FIRE_FLAME, true, p.x, p.y, p.z, 0, Math.cos(a), 0, Math.sin(a), 1));
        }
    }

    private static void explode(ServerWorld w, LivingEntity user, Vec3d p, float power) {
        if (power > 0.5f) w.createExplosion(user, p.x, p.y, p.z, power, World.ExplosionSourceType.TNT);
    }
}
