package dev.money;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.text.Text;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** The bank app: drawn by hand, all data comes from the server, every button just asks the server. */
class BankScreen extends Screen {
    // Colors (ARGB)
    static final int BG = 0xF00E1525, PANEL = 0xFF16213A, LINE = 0xFF27365A, ACCENT = 0xFF3B82F6, ACCENT_HI = 0xFF60A5FA,
            TEXT = 0xFFE5ECF7, MUTED = 0xFF8A9BBF, GREEN = 0xFF4ADE80, RED = 0xFFF87171, GOLD = 0xFFFBBF24;
    static final String[] TABS = {"Account", "Transfer", "Market", "Pawn", "Top"};
    static final int W = 360, H = 236, ROW = 20, TAB_Y = 26, CY = 46; // 236 fits 854x480 at GUI scale 2 and 1366x768 at 3

    record Entry(long time, long change, String text) {}
    record Listing(long id, ItemStack stack, long price, String seller, boolean mine) {}
    record Price(ItemStack item, int price) {}
    record Rich(String name, long amount) {}

    record State(long balance, long cash, int tax, List<Entry> history, List<String> players, List<Rich> top,
                 List<Price> pawn, List<Listing> listings, String msg, boolean ok) {
        static State read(RegistryByteBuf b) { // same order as Money.sendState
            long bal = b.readLong(), cash = b.readLong();
            int tax = b.readVarInt();
            List<Entry> h = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) h.add(new Entry(b.readLong(), b.readLong(), b.readString()));
            List<String> pl = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) pl.add(b.readString());
            List<Rich> top = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) top.add(new Rich(b.readString(), b.readLong()));
            List<Price> pawn = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) pawn.add(new Price(ItemStack.OPTIONAL_PACKET_CODEC.decode(b), b.readVarInt()));
            List<Listing> ls = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) ls.add(new Listing(b.readLong(), ItemStack.OPTIONAL_PACKET_CODEC.decode(b), b.readLong(), b.readString(), b.readBoolean()));
            return new State(bal, cash, tax, h, pl, top, pawn, ls, b.readString(), b.readBoolean());
        }
    }

    State s;
    int tab, scroll, x, y;
    float k = 1; // shrinks the whole app when the scaled window is smaller than W x H
    long shownBalance; // animates toward s.balance
    String msg = "";
    boolean msgOk;
    long msgAt;
    String payTo;
    long selected = -1; // market listing id
    int sellSlot = -1; // inventory slot picked to sell (0-8 hotbar, 9-35 inventory)
    ItemStack tip = ItemStack.EMPTY; // hovered item, tooltip drawn last
    TextFieldWidget withdrawField, payField, search, priceField;
    Flat buy, send, sell, pawnSell;

    BankScreen(State s) {
        super(Text.literal("Bank"));
        this.s = s;
        shownBalance = s.balance();
    }

    void update(State n) {
        s = n;
        if (!n.msg().isEmpty()) { msg = n.msg(); msgOk = n.ok(); msgAt = System.currentTimeMillis(); }
        if (selected >= 0 && n.listings().stream().noneMatch(l -> l.id() == selected)) selected = -1;
        if (payTo != null && !n.players().contains(payTo)) payTo = null;
    }

    @Override public boolean shouldPause() { return false; }

    static String $(long v) { return (v < 0 ? "-$" : "$") + String.format(Locale.ROOT, "%,d", Math.abs(v)); }

    /** Borderless field; render() draws the app-styled box 4 px around it. */
    TextFieldWidget field(int bx, int by, int w, String hint) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, bx + 4, by + 3, w - 8, 10, Text.literal(hint));
        f.setDrawsBackground(false);
        f.setEditableColor(TEXT);
        f.setPlaceholder(Text.literal(hint).styled(st -> st.withColor(MUTED & 0xFFFFFF)));
        f.setMaxLength(10);
        f.setTextPredicate(t -> t.matches("\\d*"));
        return addDrawableChild(f);
    }

    static long num(TextFieldWidget f) { try { return Long.parseLong(f.getText()); } catch (NumberFormatException e) { return 0; } }

    Flat button(int bx, int by, int w, String label, Runnable r) { return addDrawableChild(new Flat(bx, by, w, 14, Text.literal(label), b -> r.run())); }

    @Override
    protected void init() {
        k = Math.min(1, Math.min(width / (W + 4f), height / (H + 4f)));
        x = ((int) (width / k) - W) / 2;
        y = ((int) (height / k) - H) / 2;
        scroll = 0;
        int cy = y + CY;
        switch (tab) {
            case 0 -> {
                button(x + 10, cy + 96, 162, "Deposit all cash", () -> MoneyClient.send("deposit", 0, ""));
                withdrawField = field(x + 10, cy + 114, 92, "Amount");
                button(x + 106, cy + 114, 66, "Withdraw", () -> MoneyClient.send("withdraw", num(withdrawField), ""));
                int[] quick = {20, 100, 500};
                for (int i = 0; i < quick.length; i++) {
                    int q = quick[i];
                    button(x + 10 + i * 56, cy + 144, 50, $(q), () -> MoneyClient.send("withdraw", q, ""));
                }
            }
            case 1 -> {
                payField = field(x + 190, cy + 86, 160, "Amount");
                send = button(x + 190, cy + 106, 160, "Send money", () -> { if (payTo != null) MoneyClient.send("pay", num(payField), payTo); });
            }
            case 2 -> {
                search = field(x + 10, cy, 160, "Search items or sellers");
                search.setMaxLength(40);
                search.setTextPredicate(t -> true);
                search.setChangedListener(t -> scroll = 0);
                buy = button(x + 10, cy + 112, 110, "Buy / take back", () -> { if (selected >= 0) MoneyClient.send("buy", selected, ""); });
                priceField = field(x + 206, cy + 112, 70, "Price");
                sell = button(x + 280, cy + 112, 70, "Sell", () -> MoneyClient.send("sell", num(priceField), String.valueOf(sellSlot)));
            }
            case 3 -> pawnSell = button(x + 190, cy + 112, 160, "Sell stack", () -> MoneyClient.send("pawn", 0, String.valueOf(sellSlot)));
            default -> { }
        }
    }

    @Override
    public void render(DrawContext c, int rmx, int rmy, float delta) {
        renderBackground(c, rmx, rmy, delta);
        c.getMatrices().push();
        c.getMatrices().scale(k, k, 1);
        int mx = (int) (rmx / k), my = (int) (rmy / k);
        tip = ItemStack.EMPTY;
        // animated balance
        long d = s.balance() - shownBalance;
        shownBalance += d == 0 ? 0 : Math.abs(d) < 3 ? d : d / 4;

        c.fill(x - 1, y - 1, x + W + 1, y + H + 1, LINE);
        c.fill(x, y, x + W, y + H, BG);
        c.fillGradient(x, y, x + W, y + 22, 0xFF1E3A8A, 0xFF0F1E4A);
        c.drawText(textRenderer, "\u25C6 CraftBank", x + 10, y + 7, TEXT, true);
        String bal = $(shownBalance);
        c.drawText(textRenderer, bal, x + W - 10 - textRenderer.getWidth(bal), y + 7, GOLD, true);
        c.drawText(textRenderer, "Balance", x + W - 14 - textRenderer.getWidth(bal) - textRenderer.getWidth("Balance"), y + 7, MUTED, false);

        int tw = (W - 20) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            int tx = x + 10 + i * tw;
            boolean hover = mx >= tx && mx < tx + tw - 2 && my >= y + TAB_Y && my < y + TAB_Y + 14;
            c.fill(tx, y + TAB_Y, tx + tw - 2, y + TAB_Y + 14, i == tab ? ACCENT : hover ? LINE : PANEL);
            c.drawCenteredTextWithShadow(textRenderer, TABS[i], tx + (tw - 2) / 2, y + TAB_Y + 3, i == tab ? 0xFFFFFFFF : hover ? TEXT : MUTED);
        }

        int cy = y + CY;
        switch (tab) {
            case 0 -> account(c, cy, mx, my);
            case 1 -> transfer(c, cy, mx, my);
            case 2 -> market(c, cy, mx, my);
            case 3 -> { pawn(c, cy, mx, my); picker(c, cy, mx, my); }
            default -> top(c, cy);
        }

        // field boxes, under the borderless text fields
        for (var e : children())
            if (e instanceof TextFieldWidget f) {
                c.fill(f.getX() - 4, f.getY() - 3, f.getX() + f.getWidth() + 4, f.getY() + 11, f.isFocused() ? ACCENT : LINE);
                c.fill(f.getX() - 3, f.getY() - 2, f.getX() + f.getWidth() + 3, f.getY() + 10, PANEL);
            }

        // status line, fades after 6 s
        long age = System.currentTimeMillis() - msgAt;
        if (!msg.isEmpty() && age < 6000) {
            int alpha = Math.max(5, (int) (255 * Math.min(1, (6000 - age) / 1000.0))) << 24; // 255 << 24 is negative: clamp before shifting
            c.drawCenteredTextWithShadow(textRenderer, msg, x + W / 2, y + H - 11, ((msgOk ? GREEN : RED) & 0xFFFFFF) | alpha);
        }
        // not super.render: since 1.20.2 it draws the (blurred) background again, over the app
        for (var e : children()) if (e instanceof net.minecraft.client.gui.Drawable w) w.render(c, mx, my, delta);
        if (!tip.isEmpty()) c.drawItemTooltip(textRenderer, tip, mx, my);
        c.getMatrices().pop();
    }

    /** Scrollbar on the right edge of a list panel; nothing when everything fits. */
    void bar(DrawContext c, int right, int top, int h, int total, int rows) {
        if (total <= rows) return;
        int th = Math.max(8, h * rows / total), ty = top + (h - th) * scroll / (total - rows);
        c.fill(right - 3, top, right - 1, top + h, LINE);
        c.fill(right - 3, ty, right - 1, ty + th, ACCENT_HI);
    }

    void item(DrawContext c, ItemStack st, int ix, int iy, int mx, int my) {
        c.drawItem(st, ix, iy);
        c.drawItemInSlot(textRenderer, st, ix, iy);
        if (!st.isEmpty() && mx >= ix && mx < ix + 16 && my >= iy && my < iy + 16) tip = st;
    }

    void account(DrawContext c, int cy, int mx, int my) {
        // bank card
        int cx = x + 10;
        c.fillGradient(cx, cy, cx + 162, cy + 88, 0xFFF2C14E, 0xFFB7791F);
        c.fill(cx, cy + 22, cx + 162, cy + 23, 0x40FFFFFF);
        c.drawText(textRenderer, "CRAFTBANK", cx + 8, cy + 8, 0xFF3B2A06, false);
        c.fill(cx + 134, cy + 6, cx + 154, cy + 20, 0xFFE8D9A8); // chip
        c.drawText(textRenderer, "BALANCE", cx + 8, cy + 28, 0xFF5C4210, false);
        c.getMatrices().push();
        c.getMatrices().translate(cx + 8, cy + 39, 0);
        c.getMatrices().scale(2, 2, 1);
        c.drawText(textRenderer, $(shownBalance), 0, 0, 0xFF2A1D03, false);
        c.getMatrices().pop();
        String name = client.player == null ? "" : client.player.getName().getString().toUpperCase(Locale.ROOT);
        c.drawText(textRenderer, "\u2022\u2022\u2022\u2022 " + String.format("%04d", Math.abs(name.hashCode()) % 10000), cx + 8, cy + 62, 0xFF5C4210, false);
        c.drawText(textRenderer, name, cx + 8, cy + 74, 0xFF3B2A06, false);
        c.drawText(textRenderer, "Quick withdraw", x + 10, cy + 133, MUTED, false);
        c.drawText(textRenderer, "Cash on you: ", x + 10, cy + 166, MUTED, false);
        c.drawText(textRenderer, $(s.cash()), x + 10 + textRenderer.getWidth("Cash on you: "), cy + 166, GREEN, false);

        // activity
        int lx = x + 182, lw = W - 192, top = cy + 12, rows = 8;
        c.drawText(textRenderer, "Recent activity", lx, cy, TEXT, false);
        c.fill(lx, top, lx + lw, top + rows * ROW, PANEL);
        if (s.history().isEmpty()) c.drawText(textRenderer, "Nothing yet", lx + 6, top + 6, MUTED, false);
        scroll = Math.max(0, Math.min(scroll, s.history().size() - rows));
        SimpleDateFormat df = new SimpleDateFormat("dd.MM  HH:mm");
        for (int i = 0; i < rows && scroll + i < s.history().size(); i++) {
            Entry e = s.history().get(scroll + i);
            int ry = top + i * ROW;
            if (i > 0) c.fill(lx + 4, ry, lx + lw - 4, ry + 1, LINE);
            String amt = (e.change() >= 0 ? "+" : "") + $(e.change());
            int aw = textRenderer.getWidth(amt);
            c.drawText(textRenderer, textRenderer.trimToWidth(e.text(), lw - aw - 16), lx + 5, ry + 2, TEXT, false);
            c.drawText(textRenderer, amt, lx + lw - 6 - aw, ry + 6, e.change() >= 0 ? GREEN : RED, false);
            c.drawText(textRenderer, df.format(new Date(e.time())), lx + 5, ry + 11, MUTED, false);
        }
        bar(c, lx + lw, top, rows * ROW, s.history().size(), rows);
    }

    void transfer(DrawContext c, int cy, int mx, int my) {
        c.drawText(textRenderer, "Online players", x + 10, cy, TEXT, false);
        int top = cy + 12, rows = 8, lw = 170;
        c.fill(x + 10, top, x + 10 + lw, top + rows * ROW, PANEL);
        if (s.players().isEmpty()) c.drawText(textRenderer, "Nobody else is online", x + 16, top + 6, MUTED, false);
        scroll = Math.max(0, Math.min(scroll, s.players().size() - rows));
        for (int i = 0; i < rows && scroll + i < s.players().size(); i++) {
            String n = s.players().get(scroll + i);
            int ry = top + i * ROW;
            boolean hover = mx >= x + 10 && mx < x + 10 + lw && my >= ry && my < ry + ROW;
            if (n.equals(payTo) || hover) c.fill(x + 10, ry, x + 10 + lw, ry + ROW, n.equals(payTo) ? ACCENT : LINE);
            head(c, n, x + 14, ry + 2, 16);
            c.drawText(textRenderer, n, x + 36, ry + 6, TEXT, false);
        }
        bar(c, x + 10 + lw, top, rows * ROW, s.players().size(), rows);
        int rx = x + 190;
        c.fill(rx, top, rx + 160, top + 68, PANEL);
        if (payTo == null) c.drawCenteredTextWithShadow(textRenderer, "Pick a player", rx + 80, top + 30, MUTED);
        else {
            head(c, payTo, rx + 64, top + 6, 32);
            c.drawCenteredTextWithShadow(textRenderer, payTo, rx + 80, top + 46, TEXT);
        }
        send.active = payTo != null && num(payField) > 0;
        c.drawText(textRenderer, "Paid from your bank balance", rx, cy + 126, MUTED, false);
    }

    void head(DrawContext c, String name, int hx, int hy, int size) {
        PlayerListEntry e = client.getNetworkHandler() == null ? null : client.getNetworkHandler().getPlayerListEntry(name);
        if (e != null) PlayerSkinDrawer.draw(c, e.getSkinTextures(), hx, hy, size);
        else c.fill(hx, hy, hx + size, hy + size, LINE);
    }

    List<Listing> filtered() {
        String q = search == null ? "" : search.getText().toLowerCase(Locale.ROOT);
        return s.listings().stream().filter(l -> q.isEmpty() || l.stack().getName().getString().toLowerCase(Locale.ROOT).contains(q)
                || l.seller().toLowerCase(Locale.ROOT).contains(q)).toList();
    }

    void market(DrawContext c, int cy, int mx, int my) {
        List<Listing> ls = filtered();
        String count = ls.size() + " for sale";
        c.drawText(textRenderer, count, x + W - 10 - textRenderer.getWidth(count), cy + 3, MUTED, false);
        int top = cy + 18, rows = 4;
        c.fill(x + 10, top, x + W - 10, top + rows * ROW, PANEL);
        if (ls.isEmpty()) c.drawCenteredTextWithShadow(textRenderer, "Nothing for sale", x + W / 2, top + 36, MUTED);
        scroll = Math.max(0, Math.min(scroll, ls.size() - rows));
        for (int i = 0; i < rows && scroll + i < ls.size(); i++) {
            Listing l = ls.get(scroll + i);
            int ry = top + i * ROW;
            boolean hover = mx >= x + 10 && mx < x + W - 10 && my >= ry && my < ry + ROW;
            if (l.id() == selected || hover) c.fill(x + 10, ry, x + W - 10, ry + ROW, l.id() == selected ? ACCENT : LINE);
            item(c, l.stack(), x + 14, ry + 2, mx, my);
            c.drawText(textRenderer, textRenderer.trimToWidth(l.stack().getName().getString(), 200), x + 36, ry + 2, TEXT, false);
            c.drawText(textRenderer, l.mine() ? "your listing" : "by " + l.seller(), x + 36, ry + 11, l.mine() ? ACCENT_HI : MUTED, false);
            String p = $(l.price());
            c.drawText(textRenderer, p, x + W - 18 - textRenderer.getWidth(p), ry + 6, GOLD, false);
        }
        bar(c, x + W - 10, top, rows * ROW, ls.size(), rows);
        Listing sel = ls.stream().filter(l -> l.id() == selected).findFirst().orElse(null);
        buy.active = sel != null;
        c.drawText(textRenderer, sel == null ? "Click a listing to select it" : sel.mine() ? "Take back your listing" : "Buy for " + $(sel.price()),
                x + 10, cy + 102, sel == null ? MUTED : TEXT, false);
        ItemStack held = client.player == null ? ItemStack.EMPTY : picked();
        long price = num(priceField);
        sell.active = !held.isEmpty() && price > 0;
        String info = held.isEmpty() ? "Pick an item below" : price > 0 ? "You get " + $(Bank.afterTax(price)) + " (" + s.tax() + "% tax)"
                : textRenderer.trimToWidth(held.getCount() + "x " + held.getName().getString(), 140);
        c.drawText(textRenderer, info, x + W - 10 - textRenderer.getWidth(info), cy + 102, price > 0 && !held.isEmpty() ? GREEN : MUTED, false);
        item(c, held, x + 186, cy + 111, mx, my);
        picker(c, cy, mx, my);
    }

    // ---- inventory picker (market and pawn tabs): all 36 slots in two rows of 18 ----
    static final int PICK_Y = 140;

    int pickX() { return x + (W - 18 * 18) / 2; }

    static boolean sellable(ItemStack st) { return !st.isEmpty() && !st.isOf(Money.ATM) && !(st.getItem() instanceof Money.Cash); }

    /** Picked stack; until something is picked, the first sellable item. */
    ItemStack picked() {
        var inv = client.player.getInventory();
        if (sellSlot < 0 || !sellable(inv.getStack(sellSlot))) {
            sellSlot = -1;
            for (int i = 0; i < 36; i++) if (sellable(inv.getStack(i))) { sellSlot = i; break; }
        }
        return sellSlot < 0 ? ItemStack.EMPTY : inv.getStack(sellSlot);
    }

    void picker(DrawContext c, int cy, int mx, int my) {
        if (client.player == null) return;
        picked();
        c.drawText(textRenderer, "Your inventory: click an item to sell it", pickX(), cy + PICK_Y - 10, MUTED, false);
        for (int i = 0; i < 36; i++) {
            int sx = pickX() + (i % 18) * 18, sy = cy + PICK_Y + (i / 18) * 18;
            ItemStack st = client.player.getInventory().getStack(i);
            boolean hover = mx >= sx && mx < sx + 18 && my >= sy && my < sy + 18;
            c.fill(sx, sy, sx + 17, sy + 17, i == sellSlot ? ACCENT : hover && sellable(st) ? LINE : PANEL);
            item(c, st, sx, sy, mx, my);
            if (!st.isEmpty() && !sellable(st)) c.fill(RenderLayer.getGuiOverlay(), sx, sy, sx + 17, sy + 17, 0xA00E1525); // can't be sold
        }
    }

    void pawn(DrawContext c, int cy, int mx, int my) {
        c.drawText(textRenderer, "The pawn shop buys (price each)", x + 10, cy, TEXT, false);
        // shortcut: 5 x 3 grid fits 15 items; add scrolling if PAWN ever grows past that.
        for (int i = 0; i < s.pawn().size(); i++) {
            Price p = s.pawn().get(i);
            int gx = x + 10 + (i % 5) * 34, gy = cy + 12 + (i / 5) * 36;
            c.fill(gx, gy, gx + 32, gy + 34, PANEL);
            item(c, p.item(), gx + 8, gy + 3, mx, my);
            c.drawCenteredTextWithShadow(textRenderer, $(p.price()), gx + 16, gy + 23, GOLD);
        }
        int rx = x + 190;
        c.fill(rx, cy + 12, rx + 160, cy + 106, PANEL);
        ItemStack held = client.player == null ? ItemStack.EMPTY : picked();
        c.drawText(textRenderer, "Selected item", rx + 8, cy + 18, MUTED, false);
        c.getMatrices().push();
        c.getMatrices().translate(rx + 64, cy + 30, 0);
        c.getMatrices().scale(2, 2, 1);
        c.drawItem(held, 0, 0);
        c.getMatrices().pop();
        Price p = s.pawn().stream().filter(q -> ItemStack.areItemsEqual(q.item(), held)).findFirst().orElse(null);
        pawnSell.active = p != null;
        String line = held.isEmpty() ? "Nothing" : p == null ? "Not bought here" : held.getCount() + " x " + $(p.price()) + " = " + $((long) held.getCount() * p.price());
        c.drawCenteredTextWithShadow(textRenderer, line, rx + 80, cy + 72, p == null ? MUTED : GREEN);
        if (!held.isEmpty()) c.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(held.getName().getString(), 150), rx + 80, cy + 88, TEXT);
    }

    void top(DrawContext c, int cy) {
        c.drawText(textRenderer, "Richest players", x + 10, cy, TEXT, false);
        if (s.top().isEmpty()) c.drawText(textRenderer, "Nobody yet", x + 10, cy + 16, MUTED, false);
        int[] medal = {0xFFFBBF24, 0xFFCBD5E1, 0xFFD97706};
        for (int i = 0; i < s.top().size(); i++) {
            Rich r = s.top().get(i);
            int col = i < 5 ? 0 : 1, ry = cy + 12 + (i % 5) * 32, rx = x + 10 + col * 172;
            c.fill(rx, ry, rx + 168, ry + 28, PANEL);
            if (i < 3) c.fill(rx, ry, rx + 2, ry + 28, medal[i]);
            c.drawText(textRenderer, "#" + (i + 1), rx + 8, ry + 10, i < 3 ? medal[i] : MUTED, true);
            head(c, r.name(), rx + 30, ry + 6, 16);
            c.drawText(textRenderer, r.name(), rx + 52, ry + 5, TEXT, false);
            c.drawText(textRenderer, $(r.amount()), rx + 52, ry + 16, GOLD, false);
        }
    }

    @Override
    public boolean mouseClicked(double rmx, double rmy, int button) {
        double mx = rmx / k, my = rmy / k;
        int tw = (W - 20) / TABS.length;
        if (my >= y + TAB_Y && my < y + TAB_Y + 14 && mx >= x + 10 && mx < x + 10 + tw * TABS.length) {
            int t = (int) ((mx - x - 10) / tw);
            if (t != tab) { tab = t; selected = -1; clearAndInit(); }
            return true;
        }
        int top = y + CY + 12;
        if (tab == 1 && mx >= x + 10 && mx < x + 180 && my >= top && my < top + 8 * ROW) {
            int i = scroll + (int) ((my - top) / ROW);
            if (i < s.players().size()) payTo = s.players().get(i);
            return true;
        }
        int py = y + CY + PICK_Y;
        if ((tab == 2 || tab == 3) && mx >= pickX() && mx < pickX() + 18 * 18 && my >= py && my < py + 36) {
            int i = (int) ((mx - pickX()) / 18) + 18 * (int) ((my - py) / 18);
            if (sellable(client.player.getInventory().getStack(i))) sellSlot = i;
            return true;
        }
        top = y + CY + 18;
        if (tab == 2 && mx >= x + 10 && mx < x + W - 10 && my >= top && my < top + 4 * ROW) {
            List<Listing> ls = filtered();
            int i = scroll + (int) ((my - top) / ROW);
            if (i < ls.size()) selected = ls.get(i).id() == selected ? -1 : ls.get(i).id();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override public boolean mouseReleased(double mx, double my, int button) { return super.mouseReleased(mx / k, my / k, button); }

    @Override public boolean mouseDragged(double mx, double my, int button, double dx, double dy) { return super.mouseDragged(mx / k, my / k, button, dx / k, dy / k); }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double amount) {
        scroll -= (int) Math.signum(amount);
        return true;
    }

    /** Flat button that matches the app colors. */
    static class Flat extends ButtonWidget {
        Flat(int x, int y, int w, int h, Text msg, PressAction press) { super(x, y, w, h, msg, press, DEFAULT_NARRATION_SUPPLIER); }

        @Override
        protected void renderWidget(DrawContext c, int mx, int my, float delta) {
            c.fill(getX(), getY(), getX() + width, getY() + height, !active ? LINE : isHovered() ? ACCENT_HI : ACCENT);
            c.drawCenteredTextWithShadow(net.minecraft.client.MinecraftClient.getInstance().textRenderer, getMessage(),
                    getX() + width / 2, getY() + (height - 8) / 2, active ? 0xFFFFFFFF : MUTED);
        }
    }
}
