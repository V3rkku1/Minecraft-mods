package dev.hyrulegear.mixin;

import dev.hyrulegear.SpinAnimation;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Turns the whole player model during the spin attack. No Fabric API hook for model transforms, hence the mixin. */
@Mixin(PlayerEntityRenderer.class)
abstract class SpinMixin {
    @Inject(method = "setupTransforms(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/util/math/MatrixStack;FFFF)V", at = @At("TAIL"))
    private void hyrulegear$spin(AbstractClientPlayerEntity player, MatrixStack matrices, float animationProgress, float bodyYaw, float tickDelta, float scale, CallbackInfo ci) {
        float a = SpinAnimation.angle(player, tickDelta);
        if (a != 0) matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-a));
    }
}
