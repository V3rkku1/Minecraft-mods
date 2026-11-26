package dev.originextension.mixin;

import dev.originextension.OriginExtension;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {
    // Wheelchair: no ladders or vines.
    @Inject(method = "isClimbing", at = @At("HEAD"), cancellable = true)
    private void oe$noClimb(CallbackInfoReturnable<Boolean> cir) {
        if (((LivingEntity) (Object) this).hasStatusEffect(OriginExtension.WHEELCHAIR)) cir.setReturnValue(false);
    }

    // Nonverbal ambush: +50% damage to mobs not targeting you.
    @ModifyVariable(method = "damage", at = @At("HEAD"), argsOnly = true)
    private float oe$ambush(float amount, DamageSource source) {
        if (source.getAttacker() instanceof PlayerEntity p && p.hasStatusEffect(OriginExtension.NONVERBAL)
                && (Object) this instanceof MobEntity m && m.getTarget() != p) return amount * 1.5f;
        return amount;
    }

    // Chronic illness pacing: beneficial potions last twice as long.
    @ModifyVariable(method = "addStatusEffect(Lnet/minecraft/entity/effect/StatusEffectInstance;Lnet/minecraft/entity/Entity;)Z", at = @At("HEAD"), argsOnly = true)
    private StatusEffectInstance oe$pacing(StatusEffectInstance e) {
        if (!((LivingEntity) (Object) this).hasStatusEffect(OriginExtension.CHRONIC) || !e.getEffectType().isBeneficial()
                || e.isInfinite() || e.isAmbient()) return e;
        return new StatusEffectInstance(e.getEffectType(), e.getDuration() * 2, e.getAmplifier(), false, e.shouldShowParticles(), e.shouldShowIcon());
    }
}
