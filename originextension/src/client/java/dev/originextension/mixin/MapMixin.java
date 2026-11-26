package dev.originextension.mixin;

import dev.originextension.OriginExtension;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.HeldItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HeldItemRenderer.class)
public abstract class MapMixin {
    // Blind: held maps show nothing.
    @Inject(method = "renderFirstPersonMap", at = @At("HEAD"), cancellable = true)
    private void oe$hideMap(CallbackInfo ci) {
        var p = MinecraftClient.getInstance().player;
        if (p != null && p.hasStatusEffect(OriginExtension.BLIND)) ci.cancel();
    }
}
