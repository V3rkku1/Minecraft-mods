package dev.godbending.mixin;

import net.minecraft.server.network.ServerPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Every bending move: double damage, 1.5x size, reach and area (on top of mastery). */
@Mixin(targets = "dev.bending.Bending", remap = false)
public abstract class BendingMixin {
    @Inject(method = "strength", at = @At("RETURN"), cancellable = true)
    private static void godbending$strength(ServerPlayerEntity p, CallbackInfoReturnable<Float> cir) { cir.setReturnValue(cir.getReturnValue() * 2f); }

    @Inject(method = "size", at = @At("RETURN"), cancellable = true)
    private static void godbending$size(ServerPlayerEntity p, CallbackInfoReturnable<Float> cir) { cir.setReturnValue(cir.getReturnValue() * 1.5f); }
}
