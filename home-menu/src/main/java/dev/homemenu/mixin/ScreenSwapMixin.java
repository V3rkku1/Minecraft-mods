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
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Every place that opens the title or pause screen gets ours instead. */
@Mixin(MinecraftClient.class)
public class ScreenSwapMixin {
    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen homemenu$swap(Screen screen) {
        if (HomeMenu.vanilla || screen == null) return screen;
        if (screen.getClass() == TitleScreen.class) return new HomeScreen();
        // F3+Esc pauses without a menu: keep that.
        if (screen.getClass() == GameMenuScreen.class && ((GameMenuAccessor) screen).homemenu$showMenu()) return new PauseScreen();
        return screen;
    }
}
