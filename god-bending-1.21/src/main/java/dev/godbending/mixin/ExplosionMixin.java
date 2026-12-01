package dev.godbending.mixin;

import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Meteor (earth) and Combustion (fire) explosions break blocks like TNT and are twice as strong. */
@Mixin(targets = {"dev.bending.Earth", "dev.bending.Fire"}, remap = false)
public abstract class ExplosionMixin {
    private static final String CREATE = "Lnet/minecraft/server/world/ServerWorld;createExplosion(Lnet/minecraft/entity/Entity;Lnet/minecraft/entity/damage/DamageSource;Lnet/minecraft/world/explosion/ExplosionBehavior;DDDFZLnet/minecraft/world/World$ExplosionSourceType;)Lnet/minecraft/world/explosion/Explosion;";

    @ModifyArg(method = "*", at = @At(value = "INVOKE", target = CREATE, remap = true), index = 6)
    private static float godbending$power(float power) { return power * 2; }

    @ModifyArg(method = "*", at = @At(value = "INVOKE", target = CREATE, remap = true), index = 8)
    private static World.ExplosionSourceType godbending$breakBlocks(World.ExplosionSourceType t) { return World.ExplosionSourceType.TNT; }
}
