package dev.money;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Formatting;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static dev.money.Market.lore;
import static dev.money.Market.named;
import static dev.money.Money.$;

/** The whole bank in one 6-row chest screen. Every click is handled here; nothing can be taken out. */
class Atm extends GenericContainerScreenHandler {
    enum Page { MAIN, WITHDRAW, PAY_PICK, PAY_AMOUNT, SELL_PICK, SELL_PRICE, PAWN, TOP }

    static final int BACK = 45, CONFIRM = 40, AMOUNT = 22;
    static final int[] STEPS = {-100, -20, -5, -1, 0, 1, 5, 20, 100}; // slots 18..26, 22 shows the amount

    final ServerPlayerEntity player;
    Page page = Page.MAIN;
    long amount;
    UUID payTo;
    String payName;
    int sellSlot;
    ItemStack sellItem;
    List<ServerPlayerEntity> others = List.of();

    Atm(int syncId, ServerPlayerEntity player) {
        super(ScreenHandlerType.GENERIC_9X6, syncId, player.getInventory(), new SimpleInventory(54), 6);
        this.player = player;
        fill();
    }

    Bank bank() { return Bank.get(player.server); }

    long cashOnHand() {
        long total = 0;
        var inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).getItem() instanceof Money.Cash c) total += (long) c.value * inv.getStack(i).getCount();
        return total;
    }

    static ItemStack button(Item item, String name, String... lines) { return lore(named(item.getDefaultStack(), name), lines); }

    void set(int slot, ItemStack s) { getInventory().setStack(slot, s); }

    void fill() {
        var inv = getInventory();
        inv.clear();
        for (int i = 0; i < 54; i++) set(i, named(Items.GRAY_STAINED_GLASS_PANE.getDefaultStack(), " "));
        set(4, button(Items.GOLD_INGOT, Formatting.GOLD + "Bank: " + $(bank().balance(player.getUuid())),
                Formatting.GRAY + "Cash on you: " + $(cashOnHand())));
        if (page != Page.MAIN) set(BACK, button(Items.ARROW, Formatting.WHITE + "< Back"));
        switch (page) {
            case MAIN -> {
                set(20, button(Items.HOPPER, Formatting.GREEN + "Deposit all cash", Formatting.GRAY + "Puts every bill and coin you carry in the bank"));
                set(22, button(Items.PAPER, Formatting.GREEN + "Withdraw cash", Formatting.GRAY + "Take bills and coins out of the bank"));
                set(24, button(Items.PLAYER_HEAD, Formatting.GREEN + "Pay a player", Formatting.GRAY + "Bank transfer to an online player"));
                set(29, button(Items.NAME_TAG, Formatting.AQUA + "Sell on the market", Formatting.GRAY + "List an item for other players (" + Bank.TAX_PERCENT + "% tax)"));
                set(31, button(Items.CHEST, Formatting.AQUA + "Market", Formatting.GRAY + "Buy what other players sell"));
                set(33, button(Items.IRON_PICKAXE, Formatting.AQUA + "Pawn shop", Formatting.GRAY + "Sell ores, gems and ingots to the server"));
                set(40, button(Items.GOLD_BLOCK, Formatting.YELLOW + "Richest players"));
            }
            case WITHDRAW -> {
                int[] slots = {19, 21, 23, 25};
                for (int i = 0; i < Money.CASH.length; i++)
                    set(slots[i], button(Money.CASH[i], Formatting.GREEN + "Withdraw " + $(Money.CASH[i].value),
                            Formatting.GRAY + "Click: 1   Shift click: 10"));
            }
            case PAY_PICK -> {
                others = player.server.getPlayerManager().getPlayerList().stream().filter(o -> o != player).limit(36).toList();
                if (others.isEmpty()) set(22, button(Items.BARRIER, Formatting.RED + "No other players online"));
                for (int i = 0; i < others.size(); i++) set(9 + i, head(others.get(i).getName().getString(), Formatting.GRAY + "Click to pay"));
            }
            case PAY_AMOUNT, SELL_PRICE -> {
                boolean pay = page == Page.PAY_AMOUNT;
                set(13, pay ? head(payName, Formatting.GRAY + "Paying") : lore(sellItem.copy(), Formatting.GRAY + "Selling"));
                for (int i = 0; i < STEPS.length; i++)
                    if (STEPS[i] != 0) set(18 + i, button(STEPS[i] < 0 ? Items.RED_STAINED_GLASS_PANE : Items.LIME_STAINED_GLASS_PANE,
                            (STEPS[i] < 0 ? Formatting.RED + "-" : Formatting.GREEN + "+") + $(Math.abs(STEPS[i])), Formatting.GRAY + "Shift click: x10"));
                set(AMOUNT, button(Items.GOLD_NUGGET, Formatting.GOLD + (pay ? "Amount: " : "Price: ") + $(amount),
                        pay ? Formatting.GRAY + "From your bank" : Formatting.GRAY + "You get " + $(Bank.afterTax(amount)) + " after tax"));
                set(CONFIRM, button(Items.LIME_WOOL, Formatting.GREEN + (pay ? "Pay " : "List for ") + $(amount)));
            }
            case SELL_PICK -> set(22, button(Items.NAME_TAG, Formatting.AQUA + "Click an item in your inventory to sell it",
                    Formatting.GRAY + "The whole stack is listed"));
            case PAWN -> {
                int i = 9;
                for (Map.Entry<Item, Integer> e : Money.PAWN.entrySet())
                    set(i++, lore(e.getKey().getDefaultStack(), Formatting.GOLD + $(e.getValue()) + " each"));
                set(40, button(Items.IRON_PICKAXE, Formatting.AQUA + "Click a stack in your inventory to sell it"));
            }
            case TOP -> {
                var server = player.server;
                var top = bank().balances.entrySet().stream()
                        .sorted(Map.Entry.<UUID, Long>comparingByValue(Comparator.reverseOrder())).limit(10).toList();
                for (int i = 0; i < top.size(); i++) {
                    String name = server.getUserCache().getByUuid(top.get(i).getKey()).map(g -> g.getName()).orElse("?");
                    set(9 + i + (i >= 5 ? 4 : 0) + 2, head(name, Formatting.GOLD + "#" + (i + 1) + "  " + $(top.get(i).getValue())));
                }
            }
        }
        sendContentUpdates();
    }

    static ItemStack head(String name, String line) {
        ItemStack s = new ItemStack(Items.PLAYER_HEAD);
        s.set(net.minecraft.component.DataComponentTypes.PROFILE, new net.minecraft.component.type.ProfileComponent(java.util.Optional.of(name), java.util.Optional.empty(), new com.mojang.authlib.properties.PropertyMap()));
        return lore(named(s, Formatting.YELLOW + name), line);
    }

    void go(Page p) {
        page = p;
        amount = p == Page.SELL_PRICE || p == Page.PAY_AMOUNT ? 10 : 0;
        player.playSoundToPlayer(SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.PLAYERS, 0.4f, 1);
    }

    @Override
    public void onSlotClick(int slot, int button, SlotActionType action, PlayerEntity p) {
        boolean shift = action == SlotActionType.QUICK_MOVE;
        if (slot == BACK && page != Page.MAIN) go(Page.MAIN);
        else if (slot >= 54 && slot < slots.size()) clickInventory(slots.get(slot).getIndex());
        else if (slot >= 0 && slot < 54) clickButton(slot, shift);
        if (player.currentScreenHandler == this) fill();
        syncState(); // undo the client's predicted pickup
    }

    void clickInventory(int invSlot) {
        ItemStack s = player.getInventory().getStack(invSlot);
        if (s.isEmpty()) return;
        if (page == Page.PAWN) Money.pawn(player, invSlot);
        else if (page == Page.SELL_PICK) {
            if (s.getItem() instanceof Money.Cash || s.isOf(Money.ATM)) { Money.say(player, "You can't sell that.", Formatting.RED); return; }
            sellSlot = invSlot;
            sellItem = s.copy();
            go(Page.SELL_PRICE);
        }
    }

    void clickButton(int slot, boolean shift) {
        switch (page) {
            case MAIN -> {
                switch (slot) {
                    case 20 -> Money.depositAll(player);
                    case 22 -> go(Page.WITHDRAW);
                    case 24 -> go(Page.PAY_PICK);
                    case 29 -> go(Page.SELL_PICK);
                    case 31 -> Money.openMarket(player);
                    case 33 -> go(Page.PAWN);
                    case 40 -> go(Page.TOP);
                    default -> { }
                }
            }
            case WITHDRAW -> {
                int i = switch (slot) { case 19 -> 0; case 21 -> 1; case 23 -> 2; case 25 -> 3; default -> -1; };
                if (i >= 0) Money.withdraw(player, (long) Money.CASH[i].value * (shift ? 10 : 1));
            }
            case PAY_PICK -> {
                int i = slot - 9;
                if (i >= 0 && i < others.size()) {
                    payTo = others.get(i).getUuid();
                    payName = others.get(i).getName().getString();
                    go(Page.PAY_AMOUNT);
                }
            }
            case PAY_AMOUNT, SELL_PRICE -> {
                if (slot >= 18 && slot <= 26 && STEPS[slot - 18] != 0)
                    amount = Math.max(1, Math.min(1_000_000_000L, amount + STEPS[slot - 18] * (shift ? 10L : 1L)));
                else if (slot == CONFIRM) {
                    boolean done = page == Page.PAY_AMOUNT ? Money.pay(player, payTo, payName, amount) : Money.sell(player, sellSlot, sellItem, amount);
                    if (done) go(Page.MAIN);
                }
            }
            default -> { }
        }
    }

    @Override public ItemStack quickMove(PlayerEntity p, int slot) { return ItemStack.EMPTY; }

    @Override public boolean canUse(PlayerEntity p) { return true; }
}
