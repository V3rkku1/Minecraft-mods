package dev.money;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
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

    static ItemStack named(ItemStack s, String name) { return s.setCustomName(Text.literal(name).styled(st -> st.withItalic(false))); }

    static ItemStack lore(ItemStack s, String... lines) {
        NbtList lore = new NbtList();
        for (String l : lines) lore.add(NbtString.of(Text.Serializer.toJson(Text.literal(l).styled(st -> st.withItalic(false)))));
        s.getOrCreateSubNbt("display").put("Lore", lore);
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
        Bank bank = bank();
        Bank.Listing l = bank.listing(id);
        if (l == null) { Money.say(player, "That item was already sold.", Formatting.RED); return; }
        if (l.seller().equals(player.getUuid())) { // take own listing back
            bank.unlist(l);
            give(l.stack().copy());
            return;
        }
        if (was != id) { pending = id; player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.5f, 1.2f); return; }
        if (!bank.take(player.getUuid(), l.price())) { Money.say(player, "Not enough money in the bank. Deposit cash at the ATM.", Formatting.RED); return; }
        bank.unlist(l);
        long paid = Bank.afterTax(l.price());
        bank.add(l.seller(), paid);
        give(l.stack().copy());
        player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 1, 1);
        Money.say(player, "Bought " + l.stack().getName().getString() + " for " + Money.$(l.price()) + ".", Formatting.GREEN);
        ServerPlayerEntity seller = player.server.getPlayerManager().getPlayer(l.seller());
        if (seller != null) Money.say(seller, player.getName().getString() + " bought your " + l.stack().getName().getString() + ". You got " + Money.$(paid) + ".", Formatting.GREEN);
        else { bank.earnedOffline.merge(l.seller(), paid, Long::sum); bank.markDirty(); }
    }

    void give(ItemStack s) { if (!player.getInventory().insertStack(s)) player.dropItem(s, false); }

    @Override public ItemStack quickMove(PlayerEntity p, int slot) { return ItemStack.EMPTY; }

    @Override public boolean canUse(PlayerEntity p) { return true; }
}
