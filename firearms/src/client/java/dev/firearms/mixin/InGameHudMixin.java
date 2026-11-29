package dev.firearms.mixin;

import dev.firearms.FirearmsClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** No crosshair while aiming: you aim with the iron sights. */
@Mixin(InGameHud.class)
abstract class InGameHudMixin {
    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void firearms$hideCrosshair(DrawContext ctx, CallbackInfo ci) {
        if (FirearmsClient.ads(1) > 0.5f) ci.cancel();
    }
}
