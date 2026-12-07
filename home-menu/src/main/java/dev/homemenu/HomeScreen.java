package dev.homemenu;

import net.minecraft.SharedConstants;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.RotatingCubeMapRenderer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.gui.screen.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.client.realms.gui.screen.RealmsMainScreen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.text.Text;
import net.minecraft.world.level.storage.LevelSummary;

import java.nio.file.Files;
import java.text.DateFormat;
import java.util.Date;

/** Replaces the title screen: top bar, last world/server card with a big Play button, music player, profile. */
public class HomeScreen extends Screen {
    static final RotatingCubeMapRenderer PANORAMA = new RotatingCubeMapRenderer(TitleScreen.PANORAMA_CUBE_MAP);
    static boolean multiplayerTab;
    LevelSummary world;
    WorldIcon worldIcon;
    ServerInfo server;

    public HomeScreen() {
        super(Text.literal("Home"));
    }

    @Override
    protected void init() {
        if (worldIcon == null) loadWorld();
        ServerList list = new ServerList(client);
        list.loadFile();
        server = list.size() > 0 ? list.get(0) : null;

        // Top bar.
        String[] nav = {"Play", "Worlds", "Servers", "Realms"};
        int nx = width / 2 - 110;
        for (int i = 0; i < nav.length; i++) {
            int n = i;
            var b = new Ui.Button(nx + i * 55, 6, 55, 20, Text.literal(nav[i]), Ui.Button.NAV, x -> openNav(n));
            b.selected = i == 0;
            addDrawableChild(b);
        }
        addDrawableChild(new Ui.Button(width - 124, 6, 48, 20, Text.literal("\u21BB " + Lobby.SCENES.get(Lobby.scene).name()), Ui.Button.NAV, b -> { Lobby.next(); clearAndInit(); }));
        addDrawableChild(new Ui.Button(width - 74, 6, 48, 20, Text.literal("Settings"), Ui.Button.NAV, b -> client.setScreen(new SettingsScreen(this))));
        addDrawableChild(new Ui.Button(width - 24, 6, 18, 20, Text.literal("✕"), Ui.Button.NAV, b -> client.scheduleStop()));

        // Play card (bottom right).
        int cw = 160, cx = width - cw - 10, cy = height - 136;
        var sp = new Ui.Button(cx + 4, cy + 4, cw / 2 - 4, 16, Text.literal("Singleplayer"), Ui.Button.NAV, b -> { multiplayerTab = false; clearAndInit(); });
        var mp = new Ui.Button(cx + cw / 2, cy + 4, cw / 2 - 4, 16, Text.literal("Multiplayer"), Ui.Button.NAV, b -> { multiplayerTab = true; clearAndInit(); });
        sp.selected = !multiplayerTab; mp.selected = multiplayerTab;
        addDrawableChild(sp); addDrawableChild(mp);
        addDrawableChild(new Ui.Button(cx + 6, cy + 70, cw - 52, 26, Text.literal("Play"), Ui.Button.PRIMARY, b -> play()).scale(1.5f));
        addDrawableChild(new Ui.Button(cx + cw - 42, cy + 70, 36, 26, Text.literal(multiplayerTab ? "Add" : "New"), Ui.Button.FLAT,
            b -> { if (multiplayerTab) client.setScreen(new MultiplayerScreen(this)); else CreateWorldScreen.create(client, this); }));
        addDrawableChild(new Ui.Button(cx + cw - 46, cy + 102, 40, 16, Text.literal("All →"), Ui.Button.FLAT, b -> openNav(multiplayerTab ? 2 : 1)));

        // Bottom left.
        addDrawableChild(new MusicCard(10, height - 92));
        addDrawableChild(new Ui.Button(10, height - 38, 120, 24, Text.empty(), Ui.Button.GLASS, b -> client.setScreen(new net.minecraft.client.gui.screen.option.SkinOptionsScreen(this, client.options))));
    }

    void loadWorld() {
        try {
            client.getLevelStorage().loadSummaries(client.getLevelStorage().getLevelList()).thenAcceptAsync(list -> {
                world = list.stream().filter(s -> !s.isUnavailable()).sorted().findFirst().orElse(null); // LevelSummary sorts newest first
                if (world == null) return;
                worldIcon = WorldIcon.forWorld(client.getTextureManager(), world.getName());
                try (var in = Files.newInputStream(world.getIconPath())) { worldIcon.load(NativeImage.read(in)); } catch (Exception e) { worldIcon.destroy(); }
            }, client);
        } catch (Exception ignored) {}
    }

    void openNav(int i) {
        switch (i) {
            case 1 -> client.setScreen(new SelectWorldScreen(this));
            case 2 -> client.setScreen(new MultiplayerScreen(this));
            case 3 -> client.setScreen(new RealmsMainScreen(this));
            default -> {}
        }
    }

    void play() {
        if (multiplayerTab) {
            if (server == null) client.setScreen(new MultiplayerScreen(this));
            else ConnectScreen.connect(this, client, ServerAddress.parse(server.address), server, false);
        } else if (world == null) CreateWorldScreen.create(client, this);
        else if (world.isLocked() || world.isDifferentVersion()) client.setScreen(new SelectWorldScreen(this)); // vanilla screen shows the right warnings
        else client.createIntegratedServerLoader().start(this, world.getName());
    }

    @Override
    public void renderBackground(DrawContext c) {
        PANORAMA.render(0, 1);
        c.fillGradient(0, 0, width, 50, 0xB0000000, 0);
        c.fillGradient(0, height - 120, width, height, 0, 0x90000000);
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c);
        Glass.capture(c, true); // distant panorama out of focus


        // Player on its island, with a glass name tag above the head.
        float scale = height / 12f;
        int feet = (int) (height * 0.70f);
        Lobby.render(c, width / 2, feet, scale, mx, my);
        Glass.capture(c, false); // panels blur the scene too
        Ui.text(c, "◆ HOME", 12, 10, 1.6f, Ui.TEXT);
        String tag = client.getSession().getUsername();
        int tw = textRenderer.getWidth(tag) + (int) (textRenderer.getWidth("You") * 0.75f) + 16, ty = feet - (int) (scale * 2.35f);
        Glass.glass(c, width / 2 - tw / 2, ty, tw, 15);
        Ui.text(c, tag, width / 2 - tw / 2 + 5, ty + 4, 1, Ui.TEXT);
        Ui.text(c, "You", width / 2 + tw / 2 - 5 - (int) (textRenderer.getWidth("You") * 0.75f), ty + 5, 0.75f, Ui.MUTED);

        int cw = 160, cx = width - cw - 10, cy = height - 136;
        Glass.glass(c, cx, cy, cw, 122);
        Ui.panel(c, cx + 3, cy + 3, cw - 6, 18, 0x40000000, 0);
        int ix = cx + 8, iy = cy + 28;
        Ui.panel(c, ix - 1, iy - 1, 38, 38, 0x40000000, Ui.BORDER);
        if (multiplayerTab) {
            Ui.text(c, server == null ? "No servers yet" : Ui.trim(server.name, 100), ix + 44, iy + 6, 1.2f, Ui.TEXT);
            Ui.text(c, server == null ? "Add one in Servers" : Ui.trim(server.address, 140), ix + 44, iy + 22, 0.75f, Ui.MUTED);
            Ui.text(c, "☁", ix + 12, iy + 12, 1.5f, Ui.MUTED);
        } else {
            if (worldIcon != null) c.drawTexture(worldIcon.getTextureId(), ix, iy, 0, 0, 36, 36, 36, 36);
            Ui.text(c, world == null ? "No worlds yet" : Ui.trim(world.getDisplayName(), 75), ix + 44, iy + 6, 1.2f, Ui.TEXT);
            Ui.text(c, world == null ? "Press Play to create one" : Ui.trim(world.getGameMode().getTranslatableName().getString() + ", " + played(world.getLastPlayed()), 140),
                ix + 44, iy + 22, 0.75f, Ui.MUTED);
        }
        Ui.text(c, "Recent", cx + 8, cy + 107, 0.75f, Ui.MUTED);

        super.render(c, mx, my, delta);

        // Profile chip content (button underneath gives hover + click).
        PlayerSkinDrawer.draw(c, client.getSkinProvider().loadSkin(client.getSession().getProfile()), 14, height - 34, 16);
        Ui.text(c, client.getSession().getUsername(), 36, height - 34, 1, Ui.TEXT);
        Ui.text(c, "You", 36, height - 24, 0.75f, Ui.MUTED);

        Ui.text(c, "◆ HOME  Fabric " + SharedConstants.getGameVersion().getName(), 10, height - 10, 0.75f, Ui.MUTED);
        String copy = "Copyright Mojang AB. Do not distribute!";
        Ui.text(c, copy, width - 10 - (int) (textRenderer.getWidth(copy) * 0.75f), height - 10, 0.75f, Ui.MUTED);
    }

    static String played(long t) {
        long days = (System.currentTimeMillis() - t) / 86_400_000L;
        return days == 0 ? "played today" : days == 1 ? "played yesterday" : "played " + DateFormat.getDateInstance(DateFormat.SHORT).format(new Date(t));
    }

    @Override
    public boolean shouldCloseOnEsc() { return false; }
}
