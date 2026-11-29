package dev.firearms.mixin;

import dev.firearms.FirearmsClient;
import dev.firearms.GunItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Zoom while aiming down sights. */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void firearms$zoom(Camera camera, float tickDelta, boolean changingFov, CallbackInfoReturnable<Double> cir) {
        var p = MinecraftClient.getInstance().player;
        if (!changingFov || !FirearmsClient.holdingGun(p)) return;
        float zoom = ((GunItem) p.getMainHandStack().getItem()).spec.zoom();
        cir.setReturnValue(cir.getReturnValue() * MathHelper.lerp(FirearmsClient.ads(tickDelta), 1, zoom));
    }
}
