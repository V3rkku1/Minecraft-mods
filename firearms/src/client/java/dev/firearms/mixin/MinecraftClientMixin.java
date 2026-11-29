package dev.firearms.mixin;

import dev.firearms.FirearmsClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** With a gun in hand, left click is the trigger and right click aims, instead of punching, mining or using. */
@Mixin(MinecraftClient.class)
abstract class MinecraftClientMixin {
    @Shadow public ClientPlayerEntity player;

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void firearms$trigger(CallbackInfoReturnable<Boolean> cir) {
        if (FirearmsClient.holdingGun(player)) { FirearmsClient.clicked = true; cir.setReturnValue(false); }
    }

    @Inject(method = "handleBlockBreaking", at = @At("HEAD"), cancellable = true)
    private void firearms$noMining(boolean breaking, CallbackInfo ci) {
        if (FirearmsClient.holdingGun(player)) ci.cancel();
    }

    @Inject(method = "doItemUse", at = @At("HEAD"), cancellable = true)
    private void firearms$aim(CallbackInfo ci) {
        if (FirearmsClient.holdingGun(player)) ci.cancel();
    }
}
