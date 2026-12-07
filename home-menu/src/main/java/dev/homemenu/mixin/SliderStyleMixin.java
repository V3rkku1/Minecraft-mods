package dev.homemenu.mixin;

import dev.homemenu.SettingsScreen;
import dev.homemenu.Ui;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.SliderWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sliders inside our settings screen: label + value on top, thin blue track with a round knob below. */
@Mixin(SliderWidget.class)
public abstract class SliderStyleMixin {
    @Shadow protected double value;

    @Inject(method = "renderButton", at = @At("HEAD"), cancellable = true)
    private void homemenu$style(DrawContext c, int mx, int my, float delta, CallbackInfo ci) {
        if (!(MinecraftClient.getInstance().currentScreen instanceof SettingsScreen)) return;
        ci.cancel();
        ClickableWidget w = (ClickableWidget) (Object) this;
        int x = w.getX(), y = w.getY(), wd = w.getWidth();
        Ui.panel(c, x, y, wd, w.getHeight(), w.isSelected() ? Ui.HOVER : Ui.PANEL, Ui.BORDER);
        String m = w.getMessage().getString();
        int i = m.indexOf(": ");
        String label = i >= 0 ? m.substring(0, i) : m, val = i >= 0 ? m.substring(i + 2) : "";
        Ui.text(c, Ui.trim(label, wd - 70), x + 6, y + 3, 0.75f, Ui.TEXT);
        Ui.text(c, val, x + wd - 6 - (int) (MinecraftClient.getInstance().textRenderer.getWidth(val) * 0.75f), y + 3, 0.75f, Ui.MUTED);
        int t0 = x + 6, t1 = x + wd - 6, ty = y + 13, k = t0 + (int) (value * (t1 - t0));
        c.fill(t0, ty, t1, ty + 2, 0x50FFFFFF);
        c.fill(t0, ty, k, ty + 2, Ui.ACCENT);
        Ui.panel(c, k - 3, ty - 2, 6, 6, 0xFFFFFFFF, 0);
    }
}
