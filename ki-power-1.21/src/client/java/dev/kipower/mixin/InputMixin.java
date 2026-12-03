package dev.kipower.mixin;

import dev.kipower.KiClient;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Holds back the vanilla jump while jump is held for a super jump; a short tap jumps on release instead. */
@Mixin(KeyboardInput.class)
abstract class InputMixin extends Input {
    @Inject(method = "tick", at = @At("TAIL"))
    private void kipower$jump(boolean slowDown, float factor, CallbackInfo ci) {
        KiClient.jumpInput(this);
    }
}
