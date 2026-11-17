package dev.energywave;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Vector3f;

/** Hold right click to charge, release to fire a {@link Beam}. */
public class WaveOrbItem extends Item {
    static final int MIN_CHARGE = 10, COOLDOWN = 40;

    public WaveOrbItem(Settings settings) { super(settings); }

    @Override public int getMaxUseTime(ItemStack stack) { return 72000; }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.BOW; }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        user.setCurrentHand(hand);
        return TypedActionResult.consume(user.getStackInHand(hand));
    }

    /** Blue flames get pulled into a growing ball of energy while charging; the hum rises in pitch. */
    @Override
    public void usageTick(World world, LivingEntity user, ItemStack stack, int remaining) {
        if (!(world instanceof ServerWorld sw)) return;
        int ticks = getMaxUseTime(stack) - remaining;
        float f = Blast.charge(ticks);
        Vec3d c = user.getEyePos().add(user.getRotationVec(1f).multiply(1.3)).add(0, -0.35, 0);
        for (int i = 0; i < 3 + f * 5; i++) {
            Vec3d from = c.add(new Vec3d(sw.random.nextGaussian(), sw.random.nextGaussian(), sw.random.nextGaussian()).normalize().multiply(1.2 + f));
            Vec3d v = c.subtract(from); // count 0 makes dx/dy/dz the particle's velocity
            sw.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, from.x, from.y, from.z, 0, v.x, v.y, v.z, 0.12);
        }
        sw.spawnParticles(new DustParticleEffect(new Vector3f(0.3f, 0.7f, 1f), 0.5f + f * 2.5f), c.x, c.y, c.z, 2, 0.05 + f * 0.15, 0.05 + f * 0.15, 0.05 + f * 0.15, 0);
        sw.spawnParticles(new DustParticleEffect(new Vector3f(0.9f, 1f, 1f), 0.4f + f), c.x, c.y, c.z, 1, 0, 0, 0, 0);
        if (f >= 1) sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK, c.x, c.y, c.z, 2, 0.4, 0.4, 0.4, 0.2);
        if (ticks % 8 == 0 && f < 1) sw.playSound(null, user.getBlockPos(), SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.PLAYERS, 0.6f, 0.5f + 1.5f * f);
        if (ticks == Blast.FULL_CHARGE) sw.playSound(null, user.getBlockPos(), SoundEvents.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, 1f, 1.6f);
    }

    @Override
    public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remaining) {
        int ticks = getMaxUseTime(stack) - remaining;
        if (!(world instanceof ServerWorld sw) || ticks < MIN_CHARGE) return;
        float f = Blast.charge(ticks);
        Beam.fire(sw, user, f);
        sw.playSound(null, user.getBlockPos(), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2f, 1.4f);
        user.addVelocity(user.getRotationVec(1f).multiply(-0.8 * f)); // recoil
        user.velocityModified = true;
        if (user instanceof PlayerEntity p) p.getItemCooldownManager().set(this, COOLDOWN);
    }
}
