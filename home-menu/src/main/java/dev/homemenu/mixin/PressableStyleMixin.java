package dev.homemenu.mixin;

import dev.homemenu.SettingsScreen;
import dev.homemenu.Ui;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.CyclingButtonWidget;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla buttons inside our settings screen: flat rows, on/off options as toggle switches. */
@Mixin(PressableWidget.class)
public abstract class PressableStyleMixin {
    @Inject(method = "renderButton", at = @At("HEAD"), cancellable = true)
    private void homemenu$style(DrawContext c, int mx, int my, float delta, CallbackInfo ci) {
        if (!(MinecraftClient.getInstance().currentScreen instanceof SettingsScreen)) return;
        ClickableWidget w = (ClickableWidget) (Object) this;
        if (w instanceof Ui.Button) return;
        ci.cancel();
        int x = w.getX(), y = w.getY(), wd = w.getWidth(), h = w.getHeight();
        boolean hot = w.isSelected();
        Ui.panel(c, x, y, wd, h, hot ? Ui.HOVER : Ui.PANEL, Ui.BORDER);
        int color = w.active ? Ui.TEXT : Ui.MUTED;
        if (w instanceof CyclingButtonWidget<?> cb) {
            Text label = ((CyclingButtonAccessor) cb).homemenu$optionText();
            Ui.text(c, Ui.trim(label.getString(), wd - 60), x + 6, y + 6, 1, color);
            if (cb.getValue() instanceof Boolean on) {
                int tx = x + wd - 26, ty = y + 5;
                Ui.panel(c, tx, ty, 20, 10, on ? Ui.ACCENT : 0xFF3A3F4C, 0);
                c.fill(on ? tx + 12 : tx + 2, ty + 2, on ? tx + 18 : tx + 8, ty + 8, 0xFFFFFFFF);
            } else {
                String v = w.getMessage().getString();
                int i = v.indexOf(": ");
                v = Ui.trim(i >= 0 ? v.substring(i + 2) : v, wd / 2) + " ▾";
                Ui.text(c, v, x + wd - 6 - MinecraftClient.getInstance().textRenderer.getWidth(v), y + 6, 1, Ui.MUTED);
            }
        } else {
            String m = w.getMessage().getString();
            Ui.text(c, m, x + (wd - MinecraftClient.getInstance().textRenderer.getWidth(m)) / 2, y + 6, 1, color);
        }
    }
}
