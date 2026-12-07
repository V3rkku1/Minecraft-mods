package dev.homemenu;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.MessageScreen;
import net.minecraft.client.gui.screen.OpenToLanScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.StatsScreen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.advancement.AdvancementsScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.text.Text;

/** Replaces the Esc menu: world info + actions on the right, music player and FPS card on the left. */
public class PauseScreen extends Screen {
    int panelBottom;

    public PauseScreen() {
        super(Text.translatable("menu.game"));
    }

    @Override
    protected void init() {
        int x = width - 170, w = 160, y = height / 2 - 70;
        addDrawableChild(new Ui.Button(x, y, w, 24, Text.translatable("menu.returnToGame"), Ui.Button.PRIMARY, b -> close()).scale(1.3f));
        y += 30;
        y = item(x, y, w, "⚙  Options", () -> client.setScreen(new SettingsScreen(this)));
        if (client.isIntegratedServerRunning() && !client.getServer().isRemote())
            y = item(x, y, w, "⇄  Open to LAN", () -> client.setScreen(new OpenToLanScreen(this)));
        y = item(x, y, w, "★  Advancements", () -> client.setScreen(new AdvancementsScreen(client.player.networkHandler.getAdvancementHandler())));
        y = item(x, y, w, "≡  Statistics", () -> client.setScreen(new StatsScreen(this, client.player.getStatHandler())));
        y += 6;
        Text quit = Text.translatable(client.isInSingleplayer() ? "menu.returnToMenu" : "menu.disconnect");
        addDrawableChild(new Ui.Button(x, y, w, 20, Text.literal("⇦  ").append(quit), Ui.Button.DANGER, b -> { b.active = false; disconnect(); }));
        panelBottom = y + 28;
        addDrawableChild(new MusicCard(10, height - 118));
    }

    int item(int x, int y, int w, String label, Runnable r) {
        addDrawableChild(new Ui.Button(x, y, w, 18, Text.literal(label), Ui.Button.ITEM, b -> r.run()));
        return y + 20;
    }

    /** Same steps as vanilla GameMenuScreen.disconnect (private there). */
    void disconnect() {
        boolean single = client.isInSingleplayer();
        boolean realms = client.isConnectedToRealms();
        client.world.disconnect();
        if (single) client.disconnect(new MessageScreen(Text.translatable("menu.savingLevel")));
        else client.disconnect();
        TitleScreen title = new TitleScreen();
        if (single) client.setScreen(title);
        else if (realms) client.setScreen(new RealmsMainScreen(title));
        else client.setScreen(new MultiplayerScreen(title));
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        Glass.capture(c, true);
        c.fillGradient(0, 0, width, height, 0x30000000, 0x60000000);
        int x = width - 170, y = height / 2 - 70;
        Glass.glass(c, x - 8, y - 60, 176, panelBottom - y + 60);
        boolean single = client.isInSingleplayer();
        Ui.text(c, single ? "SINGLEPLAYER" : "MULTIPLAYER", x, y - 52, 0.75f, Ui.MUTED);
        String name = single && client.getServer() != null ? client.getServer().getSaveProperties().getLevelName()
            : client.getCurrentServerEntry() != null ? client.getCurrentServerEntry().name : "Server";
        Ui.text(c, Ui.trim(name, 105), x, y - 42, 1.5f, Ui.TEXT);
        if (client.interactionManager != null)
            Ui.text(c, client.interactionManager.getCurrentGameMode().getTranslatableName().getString() + " · " + client.world.getDifficulty().getTranslatableName().getString(), x, y - 26, 1, Ui.MUTED);
        Ui.text(c, single ? "❙❙ Game paused" : "● Online", x, y - 14, 0.75f, Ui.MUTED);

        // FPS card.
        int fy = height - 64;
        Glass.glass(c, 10, fy, MusicCard.W, 24);
        int fps = client.getCurrentFps();
        Ui.text(c, fps + " FPS", 16, fy + 4, 1, Ui.TEXT);
        Ui.text(c, String.format("%.1f ms per frame", 1000f / Math.max(fps, 1)), 16, fy + 14, 0.75f, Ui.MUTED);
        Runtime rt = Runtime.getRuntime();
        String mem = (rt.totalMemory() - rt.freeMemory()) / 1_048_576 + " / " + rt.maxMemory() / 1_048_576 + " MB";
        Ui.text(c, mem, 10 + MusicCard.W - 6 - (int) (textRenderer.getWidth(mem) * 0.75f), fy + 9, 0.75f, Ui.MUTED);

        // Profile chip.
        int py = height - 36;
        Glass.glass(c, 10, py, MusicCard.W, 26);
        PlayerSkinDrawer.draw(c, client.player.getSkinTexture(), 15, py + 5, 16);
        Ui.text(c, client.getSession().getUsername(), 37, py + 5, 1, Ui.TEXT);
        Ui.text(c, "You", 37, py + 15, 0.75f, Ui.MUTED);
        super.render(c, mx, my, delta);
    }
}
