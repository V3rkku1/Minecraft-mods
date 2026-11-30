package dev.money;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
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
    static final int W = 360, H = 266, ROW = 22; // fits 1080p at GUI scale 4

    record Entry(long time, long change, String text) {}
    record Listing(long id, ItemStack stack, long price, String seller, boolean mine) {}
    record Price(ItemStack item, int price) {}
    record Rich(String name, long amount) {}

    record State(long balance, long cash, int tax, List<Entry> history, List<String> players, List<Rich> top,
                 List<Price> pawn, List<Listing> listings, String msg, boolean ok) {
        static State read(PacketByteBuf b) { // same order as Money.sendState
            long bal = b.readLong(), cash = b.readLong();
            int tax = b.readVarInt();
            List<Entry> h = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) h.add(new Entry(b.readLong(), b.readLong(), b.readString()));
            List<String> pl = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) pl.add(b.readString());
            List<Rich> top = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) top.add(new Rich(b.readString(), b.readLong()));
            List<Price> pawn = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) pawn.add(new Price(b.readItemStack(), b.readVarInt()));
            List<Listing> ls = new ArrayList<>();
            for (int i = b.readVarInt(); i > 0; i--) ls.add(new Listing(b.readLong(), b.readItemStack(), b.readLong(), b.readString(), b.readBoolean()));
            return new State(bal, cash, tax, h, pl, top, pawn, ls, b.readString(), b.readBoolean());
        }
    }

    State s;
    int tab, scroll, x, y;
    long shownBalance; // animates toward s.balance
    String msg = "";
    boolean msgOk;
    long msgAt;
    String payTo;
    long selected = -1; // market listing id
    int sellSlot = -1; // inventory slot picked to sell (0-8 hotbar, 9-35 inventory)
    TextFieldWidget withdrawField, payField, search, priceField;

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

    TextFieldWidget field(int fx, int fy, int w, String hint) {
        TextFieldWidget f = new TextFieldWidget(textRenderer, fx, fy, w, 16, Text.literal(hint));
        f.setPlaceholder(Text.literal(hint).styled(st -> st.withColor(MUTED & 0xFFFFFF)));
        f.setMaxLength(10);
        f.setTextPredicate(t -> t.matches("\\d*"));
        return addDrawableChild(f);
    }

    static long num(TextFieldWidget f) { try { return Long.parseLong(f.getText()); } catch (NumberFormatException e) { return 0; } }

    Flat button(int bx, int by, int w, String label, Runnable r) { return addDrawableChild(new Flat(bx, by, w, 18, Text.literal(label), b -> r.run())); }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = (height - H) / 2;
        scroll = 0;
        int cy = y + 52;
        switch (tab) {
            case 0 -> {
                button(x + 10, cy + 102, 160, "Deposit all cash", () -> MoneyClient.send("deposit", 0, ""));
                withdrawField = field(x + 11, cy + 127, 96, "Amount");
                button(x + 112, cy + 126, 58, "Withdraw", () -> MoneyClient.send("withdraw", num(withdrawField), ""));
            }
            case 1 -> {
                payField = field(x + 191, cy + 92, 158, "Amount");
                button(x + 190, cy + 114, 160, "Send money", () -> { if (payTo != null) MoneyClient.send("pay", num(payField), payTo); });
            }
            case 2 -> {
                search = field(x + 11, cy + 1, 150, "Search");
                search.setMaxLength(40);
                search.setTextPredicate(t -> true);
                search.setChangedListener(t -> scroll = 0);
                button(x + 10, cy + 128, 120, "Buy / take back", () -> { if (selected >= 0) MoneyClient.send("buy", selected, ""); });
                priceField = field(x + 214, cy + 129, 60, "Price");
                button(x + 280, cy + 128, 70, "Sell", () -> MoneyClient.send("sell", num(priceField), String.valueOf(sellSlot)));
            }
            case 3 -> button(x + 190, cy + 126, 160, "Sell stack", () -> MoneyClient.send("pawn", 0, String.valueOf(sellSlot)));
            default -> { }
        }
    }

    @Override
    public void render(DrawContext c, int mx, int my, float delta) {
        renderBackground(c);
        // animated balance
        long d = s.balance() - shownBalance;
        shownBalance += d == 0 ? 0 : Math.abs(d) < 3 ? d : d / 4;

        c.fill(x - 1, y - 1, x + W + 1, y + H + 1, LINE);
        c.fill(x, y, x + W, y + H, BG);
        c.fillGradient(x, y, x + W, y + 26, 0xFF1E3A8A, 0xFF0F1E4A);
        c.drawText(textRenderer, "◆ CraftBank", x + 10, y + 9, TEXT, true);
        String bal = "Balance  " + $(shownBalance);
        c.drawText(textRenderer, bal, x + W - 10 - textRenderer.getWidth(bal), y + 9, GOLD, true);

        int tw = (W - 20) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            int tx = x + 10 + i * tw;
            boolean hover = mx >= tx && mx < tx + tw - 2 && my >= y + 30 && my < y + 46;
            c.fill(tx, y + 30, tx + tw - 2, y + 46, i == tab ? ACCENT : hover ? LINE : PANEL);
            c.drawCenteredTextWithShadow(textRenderer, TABS[i], tx + (tw - 2) / 2, y + 34, i == tab ? 0xFFFFFFFF : MUTED);
        }

        int cy = y + 52;
        switch (tab) {
            case 0 -> account(c, cy);
            case 1 -> transfer(c, cy, mx, my);
            case 2 -> market(c, cy, mx, my);
            case 3 -> { pawn(c, cy); picker(c, cy, mx, my); }
            default -> top(c, cy);
        }

        // status line, fades after 6 s
        long age = System.currentTimeMillis() - msgAt;
        if (!msg.isEmpty() && age < 6000) {
            int alpha = (int) (255 * Math.min(1, (6000 - age) / 1000.0)) << 24;
            c.drawCenteredTextWithShadow(textRenderer, msg, x + W / 2, y + H - 12, ((msgOk ? GREEN : RED) & 0xFFFFFF) | Math.max(alpha, 0x05000000));
        }
        super.render(c, mx, my, delta);
    }

    void account(DrawContext c, int cy) {
        // bank card
        int cx = x + 10;
        c.fillGradient(cx, cy, cx + 160, cy + 96, 0xFFF2C14E, 0xFFB7791F);
        c.fill(cx, cy + 22, cx + 160, cy + 23, 0x40FFFFFF);
        c.drawText(textRenderer, "CRAFTBANK", cx + 8, cy + 8, 0xFF3B2A06, false);
        c.fill(cx + 132, cy + 6, cx + 152, cy + 20, 0xFFE8D9A8); // chip
        c.drawText(textRenderer, "BALANCE", cx + 8, cy + 30, 0xFF5C4210, false);
        c.getMatrices().push();
        c.getMatrices().translate(cx + 8, cy + 42, 0);
        c.getMatrices().scale(2, 2, 1);
        c.drawText(textRenderer, $(shownBalance), 0, 0, 0xFF2A1D03, false);
        c.getMatrices().pop();
        String name = client.player == null ? "" : client.player.getName().getString().toUpperCase(Locale.ROOT);
        c.drawText(textRenderer, "•••• " + String.format("%04d", Math.abs(name.hashCode()) % 10000), cx + 8, cy + 66, 0xFF5C4210, false);
        c.drawText(textRenderer, name, cx + 8, cy + 80, 0xFF3B2A06, false);
        c.drawText(textRenderer, "Cash on you: " + $(s.cash()), x + 10, cy + 150, MUTED, false);

        // activity
        int lx = x + 182, lw = W - 192;
        c.drawText(textRenderer, "Recent activity", lx, cy, TEXT, false);
        int top = cy + 14, rows = 9;
        c.fill(lx, top, lx + lw, top + rows * 18, PANEL);
        if (s.history().isEmpty()) c.drawText(textRenderer, "Nothing yet", lx + 6, top + 6, MUTED, false);
        scroll = Math.max(0, Math.min(scroll, s.history().size() - rows));
        SimpleDateFormat df = new SimpleDateFormat("dd.MM HH:mm");
        for (int i = 0; i < rows && scroll + i < s.history().size(); i++) {
            Entry e = s.history().get(scroll + i);
            int ry = top + i * 18;
            if (i > 0) c.fill(lx + 4, ry, lx + lw - 4, ry + 1, LINE);
            String amt = (e.change() >= 0 ? "+" : "") + $(e.change());
            int aw = textRenderer.getWidth(amt);
            c.drawText(textRenderer, textRenderer.trimToWidth(e.text(), lw - aw - 14), lx + 5, ry + 3, TEXT, false);
            c.drawText(textRenderer, amt, lx + lw - 5 - aw, ry + 3, e.change() >= 0 ? GREEN : RED, false);
            c.getMatrices().push();
            c.getMatrices().translate(lx + 5, ry + 12, 0);
            c.getMatrices().scale(0.5f, 0.5f, 1);
            c.drawText(textRenderer, df.format(new Date(e.time())), 0, 0, MUTED, false);
            c.getMatrices().pop();
        }
    }

    void transfer(DrawContext c, int cy, int mx, int my) {
        c.drawText(textRenderer, "Online players", x + 10, cy, TEXT, false);
        int top = cy + 14, rows = 7, lw = 170;
        c.fill(x + 10, top, x + 10 + lw, top + rows * ROW, PANEL);
        if (s.players().isEmpty()) c.drawText(textRenderer, "Nobody else is online", x + 16, top + 7, MUTED, false);
        scroll = Math.max(0, Math.min(scroll, s.players().size() - rows));
        for (int i = 0; i < rows && scroll + i < s.players().size(); i++) {
            String n = s.players().get(scroll + i);
            int ry = top + i * ROW;
            boolean hover = mx >= x + 10 && mx < x + 10 + lw && my >= ry && my < ry + ROW;
            if (n.equals(payTo) || hover) c.fill(x + 10, ry, x + 10 + lw, ry + ROW, n.equals(payTo) ? ACCENT : LINE);
            head(c, n, x + 14, ry + 3, 16);
            c.drawText(textRenderer, n, x + 36, ry + 7, TEXT, false);
        }
        int rx = x + 190;
        c.fill(rx, top, rx + 160, top + 70, PANEL);
        if (payTo == null) c.drawCenteredTextWithShadow(textRenderer, "Pick a player", rx + 80, top + 30, MUTED);
        else {
            head(c, payTo, rx + 64, top + 8, 32);
            c.drawCenteredTextWithShadow(textRenderer, payTo, rx + 80, top + 48, TEXT);
        }
        c.drawText(textRenderer, "Paid from your bank balance", rx, cy + 136, MUTED, false);
    }

    void head(DrawContext c, String name, int hx, int hy, int size) {
        PlayerListEntry e = client.getNetworkHandler() == null ? null : client.getNetworkHandler().getPlayerListEntry(name);
        if (e != null) PlayerSkinDrawer.draw(c, e.getSkinTexture(), hx, hy, size);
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
        c.drawText(textRenderer, count, x + W - 10 - textRenderer.getWidth(count), cy + 5, MUTED, false);
        int top = cy + 22, rows = 4;
        c.fill(x + 10, top, x + W - 10, top + rows * ROW, PANEL);
        if (ls.isEmpty()) c.drawCenteredTextWithShadow(textRenderer, "Nothing for sale", x + W / 2, top + 40, MUTED);
        scroll = Math.max(0, Math.min(scroll, ls.size() - rows));
        for (int i = 0; i < rows && scroll + i < ls.size(); i++) {
            Listing l = ls.get(scroll + i);
            int ry = top + i * ROW;
            boolean hover = mx >= x + 10 && mx < x + W - 10 && my >= ry && my < ry + ROW;
            if (l.id() == selected || hover) c.fill(x + 10, ry, x + W - 10, ry + ROW, l.id() == selected ? ACCENT : LINE);
            c.drawItem(l.stack(), x + 14, ry + 3);
            c.drawItemInSlot(textRenderer, l.stack(), x + 14, ry + 3);
            c.drawText(textRenderer, textRenderer.trimToWidth(l.stack().getName().getString(), 150), x + 36, ry + 3, TEXT, false);
            c.drawText(textRenderer, l.mine() ? "your listing" : "by " + l.seller(), x + 36, ry + 12, l.mine() ? ACCENT_HI : MUTED, false);
            String p = $(l.price());
            c.drawText(textRenderer, p, x + W - 16 - textRenderer.getWidth(p), ry + 7, GOLD, false);
        }
        Listing sel = ls.stream().filter(l -> l.id() == selected).findFirst().orElse(null);
        c.drawText(textRenderer, sel == null ? "Click an item to select it" : sel.mine() ? "Take back your listing" : "Buy for " + $(sel.price()),
                x + 10, cy + 114, sel == null ? MUTED : TEXT, false);
        ItemStack held = client.player == null ? ItemStack.EMPTY : picked();
        c.drawText(textRenderer, "Sell:", x + 140, cy + 133, MUTED, false);
        c.drawItem(held, x + 166, cy + 129);
        c.drawItemInSlot(textRenderer, held, x + 166, cy + 129);
        long price = priceField == null ? 0 : num(priceField);
        c.drawText(textRenderer, price > 0 ? "you get " + $(Bank.afterTax(price)) + " (" + s.tax() + "% tax)" : "pick an item, set a price",
                x + 214, cy + 114, MUTED, false);
        picker(c, cy, mx, my);
    }

    // ---- inventory picker (market and pawn tabs): all 36 slots in two rows of 18 ----
    static final int PICK_Y = 160;

    int pickX() { return x + (W - 18 * 18) / 2; }

    /** Picked stack; until something is picked, the first item that isn't the ATM or cash. */
    ItemStack picked() {
        var inv = client.player.getInventory();
        if (sellSlot < 0)
            for (int i = 0; i < 36; i++) {
                ItemStack st = inv.getStack(i);
                if (!st.isEmpty() && !st.isOf(Money.ATM) && !(st.getItem() instanceof Money.Cash)) { sellSlot = i; break; }
            }
        return sellSlot < 0 ? ItemStack.EMPTY : inv.getStack(sellSlot);
    }

    void picker(DrawContext c, int cy, int mx, int my) {
        if (client.player == null) return;
        picked();
        c.drawText(textRenderer, "Click an item from your inventory to sell", pickX(), cy + PICK_Y - 11, MUTED, false);
        for (int i = 0; i < 36; i++) {
            int sx = pickX() + (i % 18) * 18, sy = cy + PICK_Y + (i / 18) * 18;
            boolean hover = mx >= sx && mx < sx + 18 && my >= sy && my < sy + 18;
            c.fill(sx, sy, sx + 17, sy + 17, i == sellSlot ? ACCENT : hover ? LINE : PANEL);
            ItemStack st = client.player.getInventory().getStack(i);
            c.drawItem(st, sx, sy);
            c.drawItemInSlot(textRenderer, st, sx, sy);
        }
    }

    void pawn(DrawContext c, int cy) {
        c.drawText(textRenderer, "The pawn shop buys (price each)", x + 10, cy, TEXT, false);
        for (int i = 0; i < s.pawn().size(); i++) {
            Price p = s.pawn().get(i);
            int gx = x + 10 + (i % 4) * 42, gy = cy + 14 + (i / 4) * 40;
            c.fill(gx, gy, gx + 40, gy + 38, PANEL);
            c.drawItem(p.item(), gx + 12, gy + 4);
            c.drawCenteredTextWithShadow(textRenderer, $(p.price()), gx + 20, gy + 25, GOLD);
        }
        int rx = x + 190;
        c.fill(rx, cy + 14, rx + 160, cy + 120, PANEL); // "Sell stack" sits right below at cy + 126
        ItemStack held = client.player == null ? ItemStack.EMPTY : picked();
        c.drawText(textRenderer, "Selected item", rx + 8, cy + 22, MUTED, false);
        c.getMatrices().push();
        c.getMatrices().translate(rx + 64, cy + 38, 0);
        c.getMatrices().scale(2, 2, 1);
        c.drawItem(held, 0, 0);
        c.getMatrices().pop();
        Price p = s.pawn().stream().filter(q -> ItemStack.areItemsEqual(q.item(), held)).findFirst().orElse(null);
        String line = held.isEmpty() ? "Nothing" : p == null ? "Not bought here" : held.getCount() + " x " + $(p.price()) + " = " + $((long) held.getCount() * p.price());
        c.drawCenteredTextWithShadow(textRenderer, line, rx + 80, cy + 80, p == null ? MUTED : GREEN);
        if (!held.isEmpty()) c.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(held.getName().getString(), 150), rx + 80, cy + 96, TEXT);
    }

    void top(DrawContext c, int cy) {
        c.drawText(textRenderer, "Richest players", x + 10, cy, TEXT, false);
        int[] medal = {0xFFFBBF24, 0xFFCBD5E1, 0xFFD97706};
        for (int i = 0; i < s.top().size(); i++) {
            Rich r = s.top().get(i);
            int col = i < 5 ? 0 : 1, ry = cy + 14 + (i % 5) * 32, rx = x + 10 + col * 172;
            c.fill(rx, ry, rx + 168, ry + 28, PANEL);
            c.drawText(textRenderer, "#" + (i + 1), rx + 6, ry + 10, i < 3 ? medal[i] : MUTED, true);
            head(c, r.name(), rx + 28, ry + 6, 16);
            c.drawText(textRenderer, r.name(), rx + 50, ry + 5, TEXT, false);
            c.drawText(textRenderer, $(r.amount()), rx + 50, ry + 16, GOLD, false);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int tw = (W - 20) / TABS.length;
        if (my >= y + 30 && my < y + 46 && mx >= x + 10 && mx < x + 10 + tw * TABS.length) {
            int t = (int) ((mx - x - 10) / tw);
            if (t != tab) { tab = t; selected = -1; clearAndInit(); }
            return true;
        }
        int top = y + 66;
        if (tab == 1 && mx >= x + 10 && mx < x + 180 && my >= top && my < top + 7 * ROW) {
            int i = scroll + (int) ((my - top) / ROW);
            if (i < s.players().size()) payTo = s.players().get(i);
            return true;
        }
        int py = y + 52 + PICK_Y;
        if ((tab == 2 || tab == 3) && mx >= pickX() && mx < pickX() + 18 * 18 && my >= py && my < py + 36) {
            sellSlot = (int) ((mx - pickX()) / 18) + 18 * (int) ((my - py) / 18);
            return true;
        }
        top = y + 74;
        if (tab == 2 && mx >= x + 10 && mx < x + W - 10 && my >= top && my < top + 4 * ROW) {
            List<Listing> ls = filtered();
            int i = scroll + (int) ((my - top) / ROW);
            if (i < ls.size()) selected = ls.get(i).id();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        scroll -= (int) Math.signum(amount);
        return true;
    }

    /** Flat button that matches the app colors. */
    static class Flat extends ButtonWidget {
        Flat(int x, int y, int w, int h, Text msg, PressAction press) { super(x, y, w, h, msg, press, DEFAULT_NARRATION_SUPPLIER); }

        @Override
        protected void renderButton(DrawContext c, int mx, int my, float delta) {
            c.fill(getX(), getY(), getX() + width, getY() + height, !active ? LINE : isSelected() ? ACCENT_HI : ACCENT);
            c.drawCenteredTextWithShadow(net.minecraft.client.MinecraftClient.getInstance().textRenderer, getMessage(),
                    getX() + width / 2, getY() + (height - 8) / 2, 0xFFFFFFFF);
        }
    }
}
