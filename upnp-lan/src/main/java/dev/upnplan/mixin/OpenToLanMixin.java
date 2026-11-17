package dev.upnplan.mixin;

import dev.upnplan.UpnpLan;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.world.GameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(IntegratedServer.class)
public class OpenToLanMixin {
    @Inject(method = "openToLan", at = @At("RETURN"))
    private void upnplan$open(GameMode mode, boolean cheats, int port, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) UpnpLan.onLanOpened(port);
    }
}
