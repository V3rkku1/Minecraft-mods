package dev.luckytoken;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.OperatorOnlyBlockItem;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;

import java.util.List;
import java.util.Locale;

/** Free item shop in a vanilla 6-row chest screen, so the client needs no custom screen. */
// Skipped: categories.
class Shop extends GenericContainerScreenHandler {
    static final int PER_PAGE = 45, PREV = 45, INFO = 49, NEXT = 53;
    static List<Item> items; // built lazily so modded items registered after us are included

    List<Item> shown;
    final ServerPlayerEntity player;
    final Hand hand;
    int page;

    Shop(int syncId, ServerPlayerEntity player, Hand hand) {
        super(ScreenHandlerType.GENERIC_9X6, syncId, player.getInventory(), new SimpleInventory(54), 6);
        if (items == null) items = Registries.ITEM.stream()
                .filter(i -> i != Items.AIR && i != LuckyToken.TOKEN && !(i instanceof OperatorOnlyBlockItem)).toList();
        shown = items;
        this.player = player;
        this.hand = hand;
        fill();
    }

    int pages() { return Math.max(1, (shown.size() + PER_PAGE - 1) / PER_PAGE); }

    /** Called from the client's search box; matches English name or item id. */
    void search(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        shown = q.isEmpty() ? items : items.stream().filter(i -> i.getName().getString().toLowerCase(Locale.ROOT).contains(q)
                || Registries.ITEM.getId(i).toString().contains(q)).toList();
        page = 0;
        fill();
    }

    void fill() {
        var inv = getInventory();
        inv.clear();
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < shown.size(); i++)
            inv.setStack(i, new ItemStack(shown.get(page * PER_PAGE + i)));
        for (int i = PER_PAGE; i < 54; i++) inv.setStack(i, named(new ItemStack(Items.BLACK_STAINED_GLASS_PANE), Text.literal(" ")));
        if (page > 0) inv.setStack(PREV, named(new ItemStack(Items.ARROW), Text.literal("< Previous page")));
        if (page < pages() - 1) inv.setStack(NEXT, named(new ItemStack(Items.ARROW), Text.literal("Next page >")));
        int left = LuckyToken.credits(player.getStackInHand(hand));
        ItemStack info = named(new ItemStack(LuckyToken.TOKEN, Math.max(left, 1)),
                Text.literal("Credits left: " + left + "  (page " + (page + 1) + "/" + pages() + ")").formatted(Formatting.GOLD));
        NbtList lore = new NbtList();
        for (String s : new String[]{"Left click: take 1", "Right click: take 10", "Shift click: take a full stack"})
            lore.add(NbtString.of(Text.Serializer.toJson(Text.literal(s).formatted(Formatting.GRAY))));
        info.getOrCreateSubNbt("display").put("Lore", lore);
        inv.setStack(INFO, info);
        sendContentUpdates();
    }

    static ItemStack named(ItemStack s, Text name) { return s.setCustomName(name.copy().styled(st -> st.withItalic(false))); }

    @Override
    public void onSlotClick(int slot, int button, SlotActionType action, PlayerEntity p) {
        // Every click is handled here and never passed to super, so nothing can be taken out or moved.
        if (slot == PREV && page > 0) { page--; fill(); }
        else if (slot == NEXT && page < pages() - 1) { page++; fill(); }
        else if (slot >= 0 && slot < PER_PAGE && !getInventory().getStack(slot).isEmpty()) {
            Item item = getInventory().getStack(slot).getItem();
            int want = action == SlotActionType.QUICK_MOVE ? item.getMaxCount()
                    : action == SlotActionType.PICKUP ? (button == 1 ? 10 : 1) : 0;
            if (want > 0) buy(item, want);
        }
        syncState(); // undo the client's predicted pickup
    }

    void buy(Item item, int want) {
        ItemStack token = player.getStackInHand(hand);
        int left = LuckyToken.credits(token), count = Math.min(want, left);
        if (count <= 0) return;
        for (int n = count; n > 0; ) {
            ItemStack give = new ItemStack(item, Math.min(n, item.getMaxCount()));
            n -= give.getCount();
            if (!player.getInventory().insertStack(give)) player.dropItem(give, false);
        }
        left -= count;
        player.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 1, 1);
        if (left > 0) { token.getOrCreateNbt().putInt("Credits", left); fill(); return; }
        player.setStackInHand(hand, ItemStack.EMPTY);
        player.closeHandledScreen();
        player.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        player.sendMessage(Text.literal("All 64 items claimed!").formatted(Formatting.GOLD), true);
    }

    @Override public ItemStack quickMove(PlayerEntity p, int slot) { return ItemStack.EMPTY; }

    @Override public boolean canUse(PlayerEntity p) { return player.getStackInHand(hand).isOf(LuckyToken.TOKEN); }
}
