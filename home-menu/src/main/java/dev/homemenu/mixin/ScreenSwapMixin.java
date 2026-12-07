package dev.homemenu.mixin;

import dev.homemenu.HomeMenu;
import dev.homemenu.HomeScreen;
import dev.homemenu.PauseScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.sound.MusicSound;
import dev.homemenu.Lobby;
import org.spongepowered.asm.mixin.Shadow;

/** Every place that opens the title or pause screen gets ours instead; the main menu plays music matching its scene. */
@Mixin(MinecraftClient.class)
public class ScreenSwapMixin {
    @Shadow public net.minecraft.client.gui.screen.Screen currentScreen;

    @Inject(method = "getMusicType", at = @At("HEAD"), cancellable = true)
    private void homemenu$sceneMusic(CallbackInfoReturnable<MusicSound> cir) {
        if (currentScreen instanceof HomeScreen) cir.setReturnValue(Lobby.music());
    }

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen homemenu$swap(Screen screen) {
        if (HomeMenu.vanilla || screen == null) return screen;
        if (screen.getClass() == TitleScreen.class) return new HomeScreen();
        // F3+Esc pauses without a menu: keep that.
        if (screen.getClass() == GameMenuScreen.class && ((GameMenuAccessor) screen).homemenu$showMenu()) return new PauseScreen();
        return screen;
    }
}
