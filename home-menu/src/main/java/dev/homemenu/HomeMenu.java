package dev.homemenu;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public class HomeMenu implements ClientModInitializer {
    public static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("homemenu");
    static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("homemenu.properties");
    /** true = keep the vanilla title and pause screens. */
    public static boolean vanilla;

    @Override
    public void onInitializeClient() {
        try { Properties p = new Properties(); p.load(Files.newBufferedReader(CONFIG)); vanilla = Boolean.parseBoolean(p.getProperty("vanillaMenu")); } catch (Exception ignored) {}
        // Our player and the vanilla menu/game music would play over each other.
        ClientTickEvents.END_CLIENT_TICK.register(c -> { if (MusicPlayer.playing) c.getMusicTracker().stop(); });
        // Way back from the vanilla title screen.
        ScreenEvents.AFTER_INIT.register((c, s, w, h) -> {
            if (s instanceof TitleScreen) Screens.getButtons(s).add(ButtonWidget.builder(Text.literal("◆"), b -> { setVanilla(false); c.setScreen(new HomeScreen()); })
                .dimensions(w - 24, 4, 20, 20).tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal("Home Menu"))).build());
        });
    }

    public static void setVanilla(boolean v) {
        vanilla = v;
        try { Properties p = new Properties(); p.setProperty("vanillaMenu", "" + v); p.store(Files.newBufferedWriter(CONFIG), null); } catch (Exception ignored) {}
    }
}
