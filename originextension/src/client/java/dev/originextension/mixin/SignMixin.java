package dev.originextension.mixin;

import dev.originextension.OriginExtension;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.block.entity.SignBlockEntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SignBlockEntityRenderer.class)
public abstract class SignMixin {
    // Blind: sign text is not drawn.
    @Inject(method = "renderText", at = @At("HEAD"), cancellable = true)
    private void oe$hideText(CallbackInfo ci) {
        var p = MinecraftClient.getInstance().player;
        if (p != null && p.hasStatusEffect(OriginExtension.BLIND)) ci.cancel();
    }
}
