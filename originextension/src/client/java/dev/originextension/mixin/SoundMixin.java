package dev.originextension.mixin;

import dev.originextension.OriginExtension;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundSystem;
import net.minecraft.particle.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SoundSystem.class)
public abstract class SoundMixin {
    // Deaf: no sound. Vibration sight: positioned sounds show sculk particles instead.
    @Inject(method = "play(Lnet/minecraft/client/sound/SoundInstance;)V", at = @At("HEAD"), cancellable = true)
    private void oe$deaf(SoundInstance sound, CallbackInfo ci) {
        var mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null || !mc.player.hasStatusEffect(OriginExtension.DEAF)) return;
        ci.cancel();
        if (sound.isRelative() || sound.getAttenuationType() == SoundInstance.AttenuationType.NONE) return;
        if (mc.player.squaredDistanceTo(sound.getX(), sound.getY(), sound.getZ()) < 4) return; // skip own footsteps
        for (int i = 0; i < 3; i++)
            mc.world.addParticle(ParticleTypes.SCULK_CHARGE_POP, sound.getX() + (i - 1) * 0.2, sound.getY() + 0.5, sound.getZ(), 0, 0.05, 0);
    }
}
