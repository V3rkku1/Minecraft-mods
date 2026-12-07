package dev.homemenu;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.option.KeybindsScreen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.option.SkinOptionsScreen;
import net.minecraft.client.gui.screen.pack.PackScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.option.SimpleOption;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Sidebar settings screen. Option rows are vanilla option widgets (so every option behaves exactly as in vanilla),
 * restyled by PressableStyleMixin/SliderStyleMixin while this screen is open.
 */
public class SettingsScreen extends Screen {
    record Category(String icon, String name, Function<GameOptions, SimpleOption<?>[]> options, String linkLabel, Function<SettingsScreen, Screen> link) {}

    static final List<Category> CATEGORIES = List.of(
        new Category("▣", "Video", o -> new SimpleOption<?>[]{o.getFov(), o.getViewDistance(), o.getSimulationDistance(), o.getGamma(), o.getGuiScale(),
            o.getFullscreen(), o.getMaxFps(), o.getEnableVsync(), o.getGraphicsMode(), o.getChunkBuilderMode(), o.getAo(), o.getBiomeBlendRadius(),
            o.getCloudRenderMode(), o.getParticles(), o.getMipmapLevels(), o.getEntityShadows(), o.getEntityDistanceScaling(), o.getBobView(),
            o.getAttackIndicator(), o.getDistortionEffectScale(), o.getFovEffectScale(), o.getShowAutosaveIndicator(), o.getGlintSpeed(), o.getGlintStrength()}, null, null),
        new Category("♪", "Sound", o -> Stream.concat(Arrays.stream(SoundCategory.values()).map(o::getSoundVolumeOption),
            Stream.of(o.getShowSubtitles(), o.getDirectionalAudio())).toArray(SimpleOption<?>[]::new), null, null),
        new Category("⌨", "Controls", o -> new SimpleOption<?>[]{o.getMouseSensitivity(), o.getMouseWheelSensitivity(), o.getInvertYMouse(),
            o.getDiscreteMouseScroll(), o.getRawMouseInput(), o.getSneakToggled(), o.getSprintToggled(), o.getAutoJump(), o.getTouchscreen(),
            o.getOperatorItemsTab()}, "Key Binds...", s -> new KeybindsScreen(s, s.client.options)),
        new Category("☺", "Skin", o -> new SimpleOption<?>[]{o.getMainArm()}, "Skin Layers...", s -> new SkinOptionsScreen(s, s.client.options)),
        new Category("◉", "Accessibility", o -> new SimpleOption<?>[]{o.getNarrator(), o.getShowSubtitles(), o.getHighContrast(), o.getTextBackgroundOpacity(),
            o.getBackgroundForChatOnly(), o.getNotificationDisplayTime(), o.getDamageTiltStrength(), o.getDarknessEffectScale(), o.getHideLightningFlashes(),
            o.getMonochromeLogo(), o.getPanoramaSpeed()}, null, null),
        new Category("⌖", "Language", o -> new SimpleOption<?>[]{o.getForceUnicodeFont()}, "Language...", s -> new LanguageOptionsScreen(s, s.client.options, s.client.getLanguageManager())),
        new Category("✉", "Chat", o -> new SimpleOption<?>[]{o.getChatVisibility(), o.getChatColors(), o.getChatLinks(), o.getChatLinksPrompt(),
            o.getChatOpacity(), o.getTextBackgroundOpacity(), o.getChatScale(), o.getChatLineSpacing(), o.getChatDelay(), o.getChatWidth(),
            o.getChatHeightFocused(), o.getChatHeightUnfocused(), o.getAutoSuggestions(), o.getHideMatchedNames(), o.getReducedDebugInfo(),
            o.getOnlyShowSecureChat()}, null, null),
        new Category("☁", "Online", o -> new SimpleOption<?>[]{o.getRealmsNotifications(), o.getAllowServerListing()}, null, null),
        new Category("▦", "Resource packs", o -> new SimpleOption<?>[0], "Resource Packs...", s -> new PackScreen(s.client.getResourcePackManager(),
            m -> { s.client.options.refreshResourcePacks(m); s.client.setScreen(s); }, s.client.getResourcePackDir(), Text.translatable("resourcePack.title"))),
        new Category("◆", "Main menu", o -> new SimpleOption<?>[]{SimpleOption.ofBoolean("Vanilla main & pause menu", HomeMenu.vanilla, HomeMenu::setVanilla)},
            "Open music folder", s -> { Util.getOperatingSystem().open(MusicPlayer.DIR.toFile()); return null; }));

    final Screen parent;
    static int selected;
    int scroll, contentHeight;
    TextFieldWidget search;
    final List<ClickableWidget> rows = new ArrayList<>();
    final List<Integer> rowY = new ArrayList<>();

    public SettingsScreen(Screen parent) {
        super(Text.translatable("options.title"));
        this.parent = parent;
    }

    int px() { return 12; }
    int py() { return 12; }
    int pw() { return width - 24; }
    int ph() { return height - 24; }
    int cx() { return px() + 128; }
    int cw() { return pw() - 128 - 10; }
    int cy() { return py() + 48; }
    int ch() { return ph() - 56; }

    @Override
    protected void init() {
        addDrawableChild(new Ui.Button(px() + 6, py() + 6, 18, 20, Text.literal("←"), Ui.Button.NAV, b -> close()));
        String query = search == null ? "" : search.getText();
        search = new TextFieldWidget(textRenderer, px() + 10, py() + 34, 110, 16, Text.literal("Search settings"));
        search.setPlaceholder(Text.literal("Search settings").formatted(net.minecraft.util.Formatting.DARK_GRAY));
        search.setText(query);
        search.setChangedListener(q -> { scroll = 0; clearAndInit(); setFocused(search); });
        addDrawableChild(search);

        int y = py() + 56;
        for (int i = 0; i < CATEGORIES.size(); i++) {
            int n = i;
            Category cat = CATEGORIES.get(i);
            var b = new Ui.Button(px() + 6, y, 116, 18, Text.literal(cat.icon() + "  " + cat.name()), Ui.Button.ITEM, x -> {
                selected = n; scroll = 0; search.setText("");
                if (cat.options().apply(client.options).length == 0) openLink(cat); else clearAndInit();
            });
            b.selected = query.isEmpty() && i == selected;
            addDrawableChild(b);
            y += 20;
        }

        // Option rows, two per line.
        rows.clear(); rowY.clear();
        Category cat = CATEGORIES.get(selected);
        int colW = (cw() - 14) / 2, ry = cy();
        if (query.isEmpty() && cat.link() != null) {
            addRow(new Ui.Button(cx(), ry, colW, 20, Text.literal(cat.linkLabel()), Ui.Button.FLAT, b -> openLink(cat)), ry);
            ry += 26;
        }
        int col = 0;
        for (SimpleOption<?> opt : options(query)) {
            addRow(opt.createWidget(client.options, cx() + col * (colW + 6), ry, colW), ry);
            if (++col == 2) { col = 0; ry += 26; }
        }
        contentHeight = ry + (col == 0 ? 0 : 26) - cy();
        layoutRows();
    }

    List<SimpleOption<?>> options(String query) {
        if (query.isEmpty()) return List.of(CATEGORIES.get(selected).options().apply(client.options));
        var all = new LinkedHashSet<SimpleOption<?>>();
        for (Category c : CATEGORIES) for (var o : c.options().apply(client.options))
            if (o.toString().toLowerCase().contains(query.toLowerCase())) all.add(o);
        return new ArrayList<>(all);
    }

    void openLink(Category cat) {
        Screen s = cat.link().apply(this);
        if (s != null) client.setScreen(s);
    }

    void addRow(ClickableWidget w, int y) {
        rows.add(w); rowY.add(y);
        addSelectableChild(w); // drawn by render() inside the scissor
    }

    void layoutRows() {
        for (int i = 0; i < rows.size(); i++) {
            var w = rows.get(i);
            w.setY(rowY.get(i) - scroll);
            w.visible = w.getY() + w.getHeight() > cy() && w.getY() < cy() + ch();
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        scroll = (int) Math.max(0, Math.min(Math.max(0, contentHeight - ch()), scroll - amount * 20));
        layoutRows();
        return true;
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        if (client.world == null) HomeScreen.PANORAMA.render(delta, 1);
        Glass.capture(c, true);
        c.fill(0, 0, width, height, 0x30000000);
        Glass.glass(c, px(), py(), pw(), ph());
        Ui.text(c, "Settings", px() + 26, py() + 9, 1.6f, Ui.TEXT);
        c.fill(cx() - 6, py() + 34, cx() - 5, py() + ph() - 8, Ui.BORDER);
        String q = search.getText();
        Category cat = CATEGORIES.get(selected);
        Ui.text(c, q.isEmpty() ? cat.icon() + " " + cat.name() : "Search: " + q, cx(), py() + 34, 1.2f, Ui.TEXT);
        Ui.text(c, "Changes apply right away and are saved when you close Settings.", cx() + 120, py() + 37, 0.75f, Ui.MUTED);
        super.render(c, mx, my, delta);

        c.enableScissor(cx() - 2, cy(), cx() + cw() + 2, cy() + ch());
        for (var w : rows) w.render(c, mx, my, delta);
        c.disableScissor();
        if (rows.isEmpty()) Ui.text(c, "Nothing found.", cx(), cy() + 4, 1, Ui.MUTED);
        if (contentHeight > ch()) { // scrollbar
            int bh = Math.max(20, ch() * ch() / contentHeight), by = cy() + (ch() - bh) * scroll / Math.max(1, contentHeight - ch());
            Ui.panel(c, cx() + cw() + 3, by, 3, bh, 0x80FFFFFF, 0);
        }
    }

    @Override
    public void removed() { client.options.write(); }

    @Override
    public void close() { client.setScreen(parent); }
}
