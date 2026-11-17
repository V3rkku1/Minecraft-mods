package dev.energywave;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import org.joml.Vector3f;

/** Hold right click to charge, release to fire a beam that explodes along its path. Plain vanilla explosions (skipped: custom entity/renderer). */
public class WaveOrbItem extends Item {
    static final int MIN_CHARGE = 10, RANGE = 64, COOLDOWN = 40;
    static final float MAX_POWER = 10, PATH_POWER = 4, PATH_STEP = 4;
    private static final DustParticleEffect BLUE = new DustParticleEffect(new Vector3f(0.2f, 0.6f, 1f), 2.5f);

    public WaveOrbItem(Settings settings) { super(settings); }

    @Override public int getMaxUseTime(ItemStack stack) { return 72000; }
    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.BOW; }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        user.setCurrentHand(hand);
        if (!world.isClient) world.playSound(null, user.getBlockPos(), SoundEvents.BLOCK_BEACON_ACTIVATE, SoundCategory.PLAYERS, 1f, 1.5f);
        return TypedActionResult.consume(user.getStackInHand(hand));
    }

    /** Blue energy gathering in front of the player while charging. */
    @Override
    public void usageTick(World world, LivingEntity user, ItemStack stack, int remaining) {
        if (!(world instanceof ServerWorld sw)) return;
        float f = Blast.charge(getMaxUseTime(stack) - remaining);
        Vec3d p = user.getEyePos().add(user.getRotationVec(1f).multiply(1.2));
        sw.spawnParticles(BLUE, p.x, p.y - 0.3, p.z, 2 + (int) (f * 8), 0.1 + f * 0.3, 0.1 + f * 0.3, 0.1 + f * 0.3, 0);
    }

    @Override
    public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remaining) {
        int ticks = getMaxUseTime(stack) - remaining;
        if (!(world instanceof ServerWorld sw) || ticks < MIN_CHARGE) return;
        float f = Blast.charge(ticks);
        Vec3d eye = user.getEyePos(), dir = user.getRotationVec(1f);
        Vec3d end = world.raycast(new RaycastContext(eye, eye.add(dir.multiply(RANGE)), RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, user)).getPos();
        double len = end.distanceTo(eye);

        sw.playSound(null, user.getBlockPos(), SoundEvents.ENTITY_WARDEN_SONIC_BOOM, SoundCategory.PLAYERS, 2f, 1.4f);
        for (double d = 1; d < len; d += 0.5) {
            Vec3d p = eye.add(dir.multiply(d));
            sw.spawnParticles(BLUE, p.x, p.y, p.z, 4, 0.15, 0.15, 0.15, 0);
        }
        // Tunnel along the beam, then the big blast where it hits.
        for (double d = PATH_STEP; d < len - PATH_STEP; d += PATH_STEP) explode(sw, user, eye.add(dir.multiply(d)), Blast.power(d, PATH_POWER * f));
        explode(sw, user, end, Blast.power(len, MAX_POWER * f));
        if (user instanceof PlayerEntity p) p.getItemCooldownManager().set(this, COOLDOWN);
    }

    private static void explode(ServerWorld w, LivingEntity user, Vec3d p, float power) {
        if (power > 0.5f) w.createExplosion(user, p.x, p.y, p.z, power, World.ExplosionSourceType.TNT);
    }
}
