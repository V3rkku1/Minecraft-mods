package dev.keyshare.mixin;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla keeps one binding per key, so the others on that key never fire. Send each key event to every binding on it. */
@Mixin(KeyBinding.class)
public abstract class KeyBindingMixin {
    @Inject(method = "onKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void keyshare$pressAll(InputUtil.Key key, CallbackInfo ci) {
        for (KeyBinding k : KeyBindingAccessor.keyshare$all().values()) {
            KeyBindingAccessor a = (KeyBindingAccessor) k;
            if (a.keyshare$key().equals(key)) a.keyshare$setTimes(a.keyshare$times() + 1);
        }
        ci.cancel();
    }

    @Inject(method = "setKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void keyshare$holdAll(InputUtil.Key key, boolean pressed, CallbackInfo ci) {
        for (KeyBinding k : KeyBindingAccessor.keyshare$all().values())
            if (((KeyBindingAccessor) k).keyshare$key().equals(key)) k.setPressed(pressed);
        ci.cancel();
    }
}
