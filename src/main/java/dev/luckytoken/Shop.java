package dev.luckytoken;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemGroups;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Free item shop in a vanilla 6-row chest screen; the client mod only adds the search box. */
class Shop extends GenericContainerScreenHandler {
    static final int PER_PAGE = 45, PREV = 45, CATEGORY = 46, INFO = 49, NEXT = 53;
    record Category(Text name, ItemStack icon, List<ItemStack> stacks) {}
    static List<Category> categories; // creative tabs, so potions, enchanted books etc. come with their variants

    final ServerPlayerEntity player;
    final Hand hand;
    List<ItemStack> shown;
    String query = "";
    int category, page, pendingSlot = -1, pendingWant;

    Shop(int syncId, ServerPlayerEntity player, Hand hand) {
        super(ScreenHandlerType.GENERIC_9X6, syncId, player.getInventory(), new SimpleInventory(54), 6);
        if (categories == null) categories = buildCategories(player);
        this.player = player;
        this.hand = hand;
        refilter();
    }

    static List<Category> buildCategories(ServerPlayerEntity p) {
        // shortcut: in singleplayer this shares ItemGroups with the client thread for one call; fine in practice.
        ItemGroups.updateDisplayContext(p.getWorld().getEnabledFeatures(), false, p.getWorld().getRegistryManager());
        List<Category> list = new ArrayList<>();
        ItemGroup all = ItemGroups.getSearchGroup();
        list.add(new Category(Text.literal("All items"), new ItemStack(Items.COMPASS), allowed(all.getDisplayStacks())));
        for (ItemGroup g : ItemGroups.getGroupsToDisplay())
            if (g.getType() == ItemGroup.Type.CATEGORY && !g.getDisplayStacks().isEmpty())
                list.add(new Category(g.getDisplayName(), g.getIcon(), allowed(g.getDisplayStacks())));
        return list;
    }

    static List<ItemStack> allowed(java.util.Collection<ItemStack> stacks) {
        return stacks.stream().filter(s -> !(s.getItem() instanceof LuckyToken.TokenItem) && !(s.getItem() instanceof OperatorOnlyBlockItem)
                && !LuckyToken.CONFIG.bannedItems.contains(Registries.ITEM.getId(s.getItem()).toString())).toList();
    }

    int pages() { return Math.max(1, (shown.size() + PER_PAGE - 1) / PER_PAGE); }
    int credits() { return LuckyToken.credits(player.getStackInHand(hand)); }

    /** Called from the client's search box; matches English name or item id inside the current category. */
    void search(String q) { query = q.trim().toLowerCase(Locale.ROOT); refilter(); }

    void refilter() {
        List<ItemStack> base = categories.get(category).stacks();
        shown = query.isEmpty() ? base : base.stream().filter(s -> s.getName().getString().toLowerCase(Locale.ROOT).contains(query)
                || Registries.ITEM.getId(s.getItem()).toString().contains(query)).toList();
        page = 0;
        fill();
    }

    void fill() {
        var inv = getInventory();
        inv.clear();
        for (int i = 0; i < PER_PAGE && page * PER_PAGE + i < shown.size(); i++) inv.setStack(i, shown.get(page * PER_PAGE + i).copy());
        for (int i = PER_PAGE; i < 54; i++) inv.setStack(i, named(Items.BLACK_STAINED_GLASS_PANE.getDefaultStack(), Text.literal(" ")));
        if (page > 0) inv.setStack(PREV, named(Items.ARROW.getDefaultStack(), Text.literal("< Previous page")));
        if (page < pages() - 1) inv.setStack(NEXT, named(Items.ARROW.getDefaultStack(), Text.literal("Next page >")));
        Category c = categories.get(category);
        inv.setStack(CATEGORY, lore(named(c.icon().copy(), Text.literal("Category: ").append(c.name()).formatted(Formatting.AQUA)),
                "Left click: next category", "Right click: previous category"));
        int left = credits();
        Text title = pendingSlot >= 0
                ? Text.literal("Click again to take " + pendingWant + "x ").append(inv.getStack(pendingSlot).getName()).formatted(Formatting.RED)
                : Text.literal("Credits left: " + left + "  (page " + (page + 1) + "/" + pages() + ")").formatted(Formatting.GOLD);
        inv.setStack(INFO, lore(named(new ItemStack(Items.GOLD_NUGGET, Math.max(1, Math.min(left, 64))), title),
                "Left click: take 1", "Right click: take 10", "Shift click: take a full stack"));
        sendContentUpdates();
    }

    static ItemStack named(ItemStack s, Text name) { return s.setCustomName(name.copy().styled(st -> st.withItalic(false))); }

    static ItemStack lore(ItemStack s, String... lines) {
        NbtList lore = new NbtList();
        for (String l : lines) lore.add(NbtString.of(Text.Serializer.toJson(Text.literal(l).formatted(Formatting.GRAY))));
        s.getOrCreateSubNbt("display").put("Lore", lore);
        return s;
    }

    @Override
    public void onSlotClick(int slot, int button, SlotActionType action, PlayerEntity p) {
        // Every click is handled here and never passed to super, so nothing can be taken out or moved.
        boolean left = action == SlotActionType.PICKUP && button == 0, right = action == SlotActionType.PICKUP && button == 1;
        int pending = pendingSlot;
        pendingSlot = -1;
        if (slot == PREV && page > 0) { page--; fill(); }
        else if (slot == NEXT && page < pages() - 1) { page++; fill(); }
        else if (slot == CATEGORY && (left || right)) {
            category = Math.floorMod(category + (left ? 1 : -1), categories.size());
            p.playSound(SoundEvents.UI_BUTTON_CLICK.value(), SoundCategory.PLAYERS, 0.5f, 1);
            refilter();
        } else if (slot >= 0 && slot < PER_PAGE && !getInventory().getStack(slot).isEmpty()) {
            ItemStack stack = getInventory().getStack(slot);
            int want = Math.min(credits(), action == SlotActionType.QUICK_MOVE ? stack.getMaxCount() : right ? 10 : left ? 1 : 0);
            if (want >= LuckyToken.CONFIG.confirmAbove && !(pending == slot && pendingWant == want)) {
                pendingSlot = slot; // big purchase: ask for a second click first
                pendingWant = want;
                p.playSound(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 0.5f, 0.6f);
                fill();
            } else if (want > 0) buy(stack, want);
        } else if (pending >= 0) fill(); // clicked elsewhere: drop the pending confirmation
        syncState(); // undo the client's predicted pickup
    }

    void buy(ItemStack stack, int count) {
        ItemStack token = player.getStackInHand(hand);
        int left = LuckyToken.credits(token) - count;
        if (count <= 0 || left < 0) return;
        for (int n = count; n > 0; ) {
            ItemStack give = stack.copyWithCount(Math.min(n, stack.getMaxCount()));
            n -= give.getCount();
            if (!player.getInventory().insertStack(give)) player.dropItem(give, false);
        }
        LuckyToken.sound(player, "click", SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, 1);
        if (left > 0) { token.getOrCreateNbt().putInt("Credits", left); fill(); return; }
        player.setStackInHand(hand, ItemStack.EMPTY);
        player.closeHandledScreen();
        player.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        player.sendMessage(Text.literal("All items claimed!").formatted(Formatting.GOLD), true);
    }

    @Override public ItemStack quickMove(PlayerEntity p, int slot) { return ItemStack.EMPTY; }

    @Override public boolean canUse(PlayerEntity p) { return player.getStackInHand(hand).getItem() instanceof LuckyToken.TokenItem; }
}
