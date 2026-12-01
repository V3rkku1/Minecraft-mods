package dev.money;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.List;

/** Player market in a vanilla 6-row chest screen. Click once to select, again to buy. */
class Market extends GenericContainerScreenHandler {
    static final int PER_PAGE = 45, PREV = 45, ATM = 48, INFO = 49, NEXT = 53;

    final ServerPlayerEntity player;
    final long[] ids = new long[PER_PAGE]; // listing id shown in each slot, -1 = empty
    int page;
    long pending = -1;

    Market(int syncId, ServerPlayerEntity player) {
        super(ScreenHandlerType.GENERIC_9X6, syncId, player.getInventory(), new SimpleInventory(54), 6);
        this.player = player;
        fill();
    }

    Bank bank() { return Bank.get(player.server); }

    int pages() { return Math.max(1, (bank().listings.size() + PER_PAGE - 1) / PER_PAGE); }

    void fill() {
        List<Bank.Listing> all = bank().listings;
        page = Math.min(page, pages() - 1);
        var inv = getInventory();
        inv.clear();
        for (int i = 0; i < PER_PAGE; i++) {
            int at = page * PER_PAGE + i;
            ids[i] = at < all.size() ? all.get(at).id() : -1;
            if (ids[i] < 0) continue;
            Bank.Listing l = all.get(at);
            boolean mine = l.seller().equals(player.getUuid());
            inv.setStack(i, lore(l.stack().copy(), Formatting.GOLD + "Price: " + Money.$(l.price()), Formatting.GRAY + "Seller: " + l.sellerName(),
                    mine ? Formatting.AQUA + "Your listing: click to take it back"
                            : l.id() == pending ? Formatting.RED + "Click again to buy" : Formatting.GREEN + "Click to buy"));
        }
        for (int i = PER_PAGE; i < 54; i++) inv.setStack(i, named(Items.BLACK_STAINED_GLASS_PANE.getDefaultStack(), " "));
        inv.setStack(ATM, named(Money.ATM.getDefaultStack(), "< Back to ATM"));
        if (page > 0) inv.setStack(PREV, named(Items.ARROW.getDefaultStack(), "< Previous page"));
        if (page < pages() - 1) inv.setStack(NEXT, named(Items.ARROW.getDefaultStack(), "Next page >"));
        inv.setStack(INFO, lore(named(Items.GOLD_INGOT.getDefaultStack(), Formatting.GOLD + "Bank: " + Money.$(bank().balance(player.getUuid()))),
                Formatting.GRAY + "Page " + (page + 1) + "/" + pages(), Formatting.GRAY + "Sell items from the ATM (" + Bank.TAX_PERCENT + "% tax)"));
        sendContentUpdates();
    }

    static ItemStack named(ItemStack s, String name) { s.set(DataComponentTypes.CUSTOM_NAME, Text.literal(name).styled(st -> st.withItalic(false))); return s; }

    static ItemStack lore(ItemStack s, String... lines) {
        s.set(DataComponentTypes.LORE, new LoreComponent(java.util.Arrays.stream(lines).<Text>map(l -> Text.literal(l).styled(st -> st.withItalic(false))).toList()));
        return s;
    }

    @Override
    public void onSlotClick(int slot, int button, SlotActionType action, PlayerEntity p) {
        // Every click is handled here and never passed to super, so nothing can be taken out or moved.
        long was = pending;
        pending = -1;
        if (slot == ATM) { Money.openAtm(player); return; }
        if (slot == PREV && page > 0) page--;
        else if (slot == NEXT && page < pages() - 1) page++;
        else if (slot >= 0 && slot < PER_PAGE && ids[slot] >= 0) click(ids[slot], was);
        fill();
        syncState(); // undo the client's predicted pickup
    }

    void click(long id, long was) {
        Bank.Listing l = bank().listing(id);
        if (l != null && !l.seller().equals(player.getUuid()) && was != id) { // first click on someone else's item: ask again
            pending = id;
            player.playSoundToPlayer(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.5f, 1.2f);
            return;
        }
        buyOrTakeBack(player, id);
    }

    /** Buy listing id, or take it back if it is the player's own. Shared by this screen and the bank app. */
    static void buyOrTakeBack(ServerPlayerEntity player, long id) {
        Bank bank = Bank.get(player.server);
        Bank.Listing l = bank.listing(id);
        if (l == null) { Money.say(player, "That item was already sold.", Formatting.RED); return; }
        String item = l.stack().getCount() + "x " + l.stack().getName().getString();
        if (l.seller().equals(player.getUuid())) {
            bank.unlist(l);
            Money.give(player, l.stack().copy());
            Money.say(player, "Took back " + item + ".", Formatting.GREEN);
            return;
        }
        if (!bank.take(player.getUuid(), l.price())) { Money.say(player, "Not enough money in the bank.", Formatting.RED); return; }
        bank.unlist(l);
        long paid = Bank.afterTax(l.price());
        bank.add(l.seller(), paid);
        bank.log(player.getUuid(), -l.price(), "Bought " + item + " from " + l.sellerName());
        bank.log(l.seller(), paid, "Sold " + item + " to " + player.getName().getString());
        Money.give(player, l.stack().copy());
        player.playSoundToPlayer(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 1, 1);
        Money.say(player, "Bought " + item + " for " + Money.$(l.price()) + ".", Formatting.GREEN);
        ServerPlayerEntity seller = player.server.getPlayerManager().getPlayer(l.seller());
        if (seller != null) Money.say(seller, player.getName().getString() + " bought your " + item + ". You got " + Money.$(paid) + ".", Formatting.GREEN);
        else { bank.earnedOffline.merge(l.seller(), paid, Long::sum); bank.markDirty(); }
    }

    @Override public ItemStack quickMove(PlayerEntity p, int slot) { return ItemStack.EMPTY; }

    @Override public boolean canUse(PlayerEntity p) { return true; }
}
