package dev.hyrulegear;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ShieldItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.ToolMaterials;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.UseAction;
import net.minecraft.world.World;

/** Hold right click 1 s to charge, release to spin: hits every mob within 4 blocks. */
public class MasterSwordItem extends SwordItem {
    static final int CHARGE = 20;
    static final double RADIUS = 4;

    static final float DAMAGE = ToolMaterials.NETHERITE.getAttackDamage() + 4 + 1;

    public MasterSwordItem(Settings settings) { super(ToolMaterials.NETHERITE, settings.attributeModifiers(createAttributeModifiers(ToolMaterials.NETHERITE, 4, -2.4f))); }

    @Override public UseAction getUseAction(ItemStack stack) { return UseAction.SPEAR; }
    @Override public int getMaxUseTime(ItemStack stack, LivingEntity user) { return 72000; }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        // Shield in the other hand: plain right click blocks, sneak + right click charges the spin.
        if (user.getStackInHand(hand == Hand.MAIN_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND).getItem() instanceof ShieldItem && !user.isSneaking())
            return TypedActionResult.pass(user.getStackInHand(hand));
        user.setCurrentHand(hand);
        return TypedActionResult.consume(user.getStackInHand(hand));
    }

    @Override
    public void usageTick(World world, LivingEntity user, ItemStack stack, int remaining) {
        if (!(world instanceof ServerWorld sw)) return;
        int used = getMaxUseTime(stack, user) - remaining;
        if (used == CHARGE) world.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, SoundCategory.PLAYERS, 2f, 1.5f);
        if (used >= CHARGE && used % 3 == 0)
            sw.spawnParticles(ParticleTypes.ELECTRIC_SPARK, user.getX(), user.getEyeY() + 0.3, user.getZ(), 4, 0.3, 0.3, 0.3, 0.05);
    }

    @Override
    public void onStoppedUsing(ItemStack stack, World world, LivingEntity user, int remaining) {
        if (world.isClient || getMaxUseTime(stack, user) - remaining < CHARGE) return;
        float damage = DAMAGE * 1.5f;
        var source = user instanceof PlayerEntity p ? world.getDamageSources().playerAttack(p) : world.getDamageSources().mobAttack(user);
        for (LivingEntity e : world.getEntitiesByClass(LivingEntity.class, user.getBoundingBox().expand(RADIUS, 1, RADIUS),
                e -> e != user && e.isAttackable() && !user.isTeammate(e) && e.squaredDistanceTo(user) <= RADIUS * RADIUS)) {
            e.damage(source, damage);
            e.takeKnockback(1.2, user.getX() - e.getX(), user.getZ() - e.getZ());
        }
        user.swingHand(user.getActiveHand(), true); // the spin itself is animated client-side, see SpinAnimation
        world.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, SoundCategory.PLAYERS, 1.5f, 0.7f);
        stack.damage(1, user, LivingEntity.getSlotForHand(user.getActiveHand()));
        if (user instanceof PlayerEntity p) p.getItemCooldownManager().set(this, 10);
    }
}
