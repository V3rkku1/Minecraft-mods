package dev.money;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public class Money implements ModInitializer {
    static final String ID = "moneymod";
    static final long START_MONEY = 100;
    static final int MAX_LISTINGS = 27;

    // Same order as Bank.DENOMINATIONS.
    static final Cash[] CASH = {cash("bill_100", 100), cash("bill_20", 20), cash("bill_5", 5), cash("coin_1", 1)};
    static final Item ATM = Registry.register(Registries.ITEM, new Identifier(ID, "atm"), new AtmItem());

    // Pawn shop: the only way new money enters the world, so only things that take real work to get.
    static final Map<Item, Integer> PAWN = new LinkedHashMap<>();
    static {
        PAWN.put(Items.COAL, 1); PAWN.put(Items.COPPER_INGOT, 1); PAWN.put(Items.REDSTONE, 1); PAWN.put(Items.LAPIS_LAZULI, 2);
        PAWN.put(Items.IRON_INGOT, 4); PAWN.put(Items.GOLD_INGOT, 6); PAWN.put(Items.QUARTZ, 2); PAWN.put(Items.AMETHYST_SHARD, 2);
        PAWN.put(Items.EMERALD, 15); PAWN.put(Items.DIAMOND, 40); PAWN.put(Items.ANCIENT_DEBRIS, 150); PAWN.put(Items.NETHERITE_INGOT, 700);
    }

    static Cash cash(String id, int value) { return Registry.register(Registries.ITEM, new Identifier(ID, id), new Cash(value)); }

    static String $(long amount) { return String.format("$%,d", amount); }

    static void say(PlayerEntity p, String msg, Formatting color) { p.sendMessage(Text.literal(msg).formatted(color), false); }

    static void ding(PlayerEntity p) { p.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.6f, 1.4f); }

    @Override
    public void onInitialize() {
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(CASH[0])).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(ATM); for (Cash c : CASH) e.add(c); });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity p = handler.player;
            Bank bank = Bank.get(server);
            if (!bank.balances.containsKey(p.getUuid())) {
                bank.add(p.getUuid(), START_MONEY);
                give(p, new ItemStack(ATM));
                say(p, "Welcome! Your bank account starts with " + $(START_MONEY) + ". Right click the ATM to use it.", Formatting.GOLD);
            }
            Long earned = bank.earnedOffline.remove(p.getUuid());
            if (earned != null) { bank.markDirty(); say(p, "While you were away your market sales earned " + $(earned) + ".", Formatting.GREEN); }
        });
    }

    static void give(ServerPlayerEntity p, ItemStack s) { if (!p.getInventory().insertStack(s)) p.dropItem(s, false); }

    static void openAtm(ServerPlayerEntity p) {
        p.openHandledScreen(new SimpleNamedScreenHandlerFactory((sync, inv, pl) -> new Atm(sync, p), Text.literal("ATM")));
    }

    static void openMarket(ServerPlayerEntity p) {
        p.openHandledScreen(new SimpleNamedScreenHandlerFactory((sync, inv, pl) -> new Market(sync, p), Text.literal("Market")));
    }

    static boolean pay(ServerPlayerEntity from, UUID to, String toName, long amount) {
        Bank bank = Bank.get(from.server);
        if (!bank.take(from.getUuid(), amount)) { say(from, "Not enough money in the bank.", Formatting.RED); return false; }
        bank.add(to, amount);
        say(from, "Paid " + $(amount) + " to " + toName + ".", Formatting.GREEN);
        ServerPlayerEntity target = from.server.getPlayerManager().getPlayer(to);
        if (target != null) { say(target, from.getName().getString() + " paid you " + $(amount) + ".", Formatting.GREEN); ding(target); }
        ding(from);
        return true;
    }

    static void depositAll(ServerPlayerEntity p) {
        long total = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++)
            if (inv.getStack(i).getItem() instanceof Cash c) { total += (long) c.value * inv.getStack(i).getCount(); inv.setStack(i, ItemStack.EMPTY); }
        if (total == 0) { say(p, "You have no cash on you.", Formatting.RED); return; }
        Bank.get(p.server).add(p.getUuid(), total);
        say(p, "Deposited " + $(total) + ".", Formatting.GREEN);
        ding(p);
    }

    static void withdraw(ServerPlayerEntity p, long amount) {
        if (!Bank.get(p.server).take(p.getUuid(), amount)) { say(p, "Not enough money in the bank.", Formatting.RED); return; }
        int[] n = Bank.breakdown(amount);
        for (int i = 0; i < n.length; i++)
            for (int left = n[i]; left > 0; ) {
                ItemStack s = new ItemStack(CASH[i], Math.min(left, 64));
                left -= s.getCount();
                give(p, s);
            }
        ding(p);
    }

    /** List the stack in inventory slot invSlot, if it is still the stack the player picked. */
    static boolean sell(ServerPlayerEntity p, int invSlot, ItemStack picked, long price) {
        ItemStack now = p.getInventory().getStack(invSlot);
        if (!ItemStack.areEqual(now, picked)) { say(p, "That item moved. Pick it again.", Formatting.RED); return false; }
        Bank bank = Bank.get(p.server);
        if (bank.listings.stream().filter(l -> l.seller().equals(p.getUuid())).count() >= MAX_LISTINGS) {
            say(p, "You already have " + MAX_LISTINGS + " listings. Take some back in the market first.", Formatting.RED);
            return false;
        }
        bank.list(p.getUuid(), p.getName().getString(), price, now.copy());
        p.getInventory().setStack(invSlot, ItemStack.EMPTY);
        say(p, "Listed " + now.getCount() + "x " + now.getName().getString() + " for " + $(price) + ". You get " + $(Bank.afterTax(price)) + " after tax.", Formatting.GREEN);
        ding(p);
        return true;
    }

    static void pawn(ServerPlayerEntity p, int invSlot) {
        ItemStack s = p.getInventory().getStack(invSlot);
        Integer each = PAWN.get(s.getItem());
        if (each == null) { say(p, "The pawn shop doesn't buy that.", Formatting.RED); return; }
        long total = (long) each * s.getCount();
        Bank.get(p.server).add(p.getUuid(), total);
        say(p, "Sold " + s.getCount() + "x " + s.getName().getString() + " for " + $(total) + ".", Formatting.GREEN);
        p.getInventory().setStack(invSlot, ItemStack.EMPTY);
        ding(p);
    }

    /** Physical money. Right click to put the whole stack in the bank. */
    static class Cash extends Item {
        final int value;

        Cash(int value) { super(new Item.Settings()); this.value = value; }

        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            ItemStack stack = user.getStackInHand(hand);
            if (user instanceof ServerPlayerEntity p) {
                long amount = (long) value * stack.getCount();
                Bank bank = Bank.get(p.server);
                bank.add(p.getUuid(), amount);
                p.sendMessage(Text.literal("Deposited " + $(amount) + ". Balance: " + $(bank.balance(p.getUuid()))).formatted(Formatting.GREEN), true);
                ding(p);
            }
            return TypedActionResult.success(ItemStack.EMPTY, world.isClient);
        }
    }

    /** Portable ATM: right click opens the bank screen. */
    static class AtmItem extends Item {
        AtmItem() { super(new Item.Settings().maxCount(1)); }

        @Override
        public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
            if (user instanceof ServerPlayerEntity p) openAtm(p);
            return TypedActionResult.success(user.getStackInHand(hand), world.isClient);
        }
    }
}
