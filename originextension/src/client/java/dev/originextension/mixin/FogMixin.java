package dev.originextension.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.originextension.OriginExtension;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BackgroundRenderer;
import net.minecraft.client.render.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BackgroundRenderer.class)
public abstract class FogMixin {
    // Blind: heavy fog. Guide dog partner (low vision): light fog.
    @Inject(method = "applyFog", at = @At("TAIL"))
    private static void oe$fog(Camera camera, BackgroundRenderer.FogType type, float viewDistance, boolean thick, float tickDelta, CallbackInfo ci) {
        var p = MinecraftClient.getInstance().player;
        if (p == null) return;
        float end = p.hasStatusEffect(OriginExtension.BLIND) ? 10 : p.hasStatusEffect(OriginExtension.GUIDE_DOG) ? 48 : -1;
        if (end < 0) return;
        RenderSystem.setShaderFogStart(Math.min(RenderSystem.getShaderFogStart(), end * 0.2f));
        RenderSystem.setShaderFogEnd(Math.min(RenderSystem.getShaderFogEnd(), end));
    }
}
