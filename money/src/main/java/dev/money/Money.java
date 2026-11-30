package dev.money;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class Money implements ModInitializer {
    static final String ID = "moneymod";
    static final long START_MONEY = 100;
    static final int MAX_LISTINGS = 27, MAX_WITHDRAW = 10_000;

    // Same order as Bank.DENOMINATIONS.
    static final Cash[] CASH = {cash("bill_100", 100), cash("bill_20", 20), cash("bill_5", 5), cash("coin_1", 1)};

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

    @Override
    public void onInitialize() {
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(CASH[0])).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { for (Cash c : CASH) e.add(c); });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity p = handler.player;
            Bank bank = Bank.get(server);
            if (!bank.balances.containsKey(p.getUuid())) {
                bank.add(p.getUuid(), START_MONEY);
                say(p, "Welcome! Your bank account starts with " + $(START_MONEY) + ". See /money for help.", Formatting.GOLD);
            }
            Long earned = bank.earnedOffline.remove(p.getUuid());
            if (earned != null) { bank.markDirty(); say(p, "While you were away your market sales earned " + $(earned) + ".", Formatting.GREEN); }
        });

        CommandRegistrationCallback.EVENT.register((d, access, env) -> {
            d.register(literal("money").executes(ctx -> help(ctx.getSource())));
            d.register(literal("balance").executes(ctx -> balance(ctx.getSource(), ctx.getSource().getPlayerOrThrow()))
                    .then(argument("player", EntityArgumentType.player()).executes(ctx -> balance(ctx.getSource(), EntityArgumentType.getPlayer(ctx, "player")))));
            d.register(literal("baltop").executes(ctx -> baltop(ctx.getSource())));
            d.register(literal("pay").then(argument("player", EntityArgumentType.player()).then(argument("amount", IntegerArgumentType.integer(1))
                    .executes(ctx -> pay(ctx.getSource().getPlayerOrThrow(), EntityArgumentType.getPlayer(ctx, "player"), IntegerArgumentType.getInteger(ctx, "amount"))))));
            d.register(literal("deposit").executes(ctx -> deposit(ctx.getSource().getPlayerOrThrow())));
            d.register(literal("withdraw").then(argument("amount", IntegerArgumentType.integer(1, MAX_WITHDRAW))
                    .executes(ctx -> withdraw(ctx.getSource().getPlayerOrThrow(), IntegerArgumentType.getInteger(ctx, "amount")))));
            d.register(literal("sell").then(argument("price", IntegerArgumentType.integer(1, 1_000_000_000))
                    .executes(ctx -> sell(ctx.getSource().getPlayerOrThrow(), IntegerArgumentType.getInteger(ctx, "price")))));
            d.register(literal("market").executes(ctx -> market(ctx.getSource().getPlayerOrThrow())));
            d.register(literal("pawn").executes(ctx -> pawn(ctx.getSource().getPlayerOrThrow()))
                    .then(literal("prices").executes(ctx -> pawnPrices(ctx.getSource()))));
        });
    }

    static int help(ServerCommandSource src) {
        src.sendFeedback(() -> Text.literal("""
                Money: cash is physical (drops on death), the bank is safe.
                /balance, /baltop - check money
                /pay <player> <amount> - bank transfer
                /deposit - put all cash in your inventory into the bank (or right click cash)
                /withdraw <amount> - take cash out of the bank
                /sell <price> - list the item in your hand on the market (%d%% sales tax)
                /market - buy what other players sell, click your own listing to take it back
                /pawn - sell the ore/gem stack in your hand to the server, /pawn prices for the list"""
                .formatted(Bank.TAX_PERCENT)).formatted(Formatting.YELLOW), false);
        return 1;
    }

    static int balance(ServerCommandSource src, ServerPlayerEntity p) {
        long b = Bank.get(src.getServer()).balance(p.getUuid());
        src.sendFeedback(() -> Text.literal(p.getName().getString() + ": " + $(b) + " in the bank").formatted(Formatting.GOLD), false);
        return (int) Math.min(b, Integer.MAX_VALUE);
    }

    static int baltop(ServerCommandSource src) {
        var server = src.getServer();
        var top = Bank.get(server).balances.entrySet().stream().sorted(Map.Entry.<java.util.UUID, Long>comparingByValue(Comparator.reverseOrder())).limit(10).toList();
        StringBuilder sb = new StringBuilder("Richest players:");
        int i = 1;
        for (var e : top) {
            String name = server.getUserCache().getByUuid(e.getKey()).map(g -> g.getName()).orElse("?");
            sb.append("\n").append(i++).append(". ").append(name).append(" ").append($(e.getValue()));
        }
        src.sendFeedback(() -> Text.literal(sb.toString()).formatted(Formatting.GOLD), false);
        return top.size();
    }

    static int pay(ServerPlayerEntity from, ServerPlayerEntity to, int amount) {
        if (from == to) { say(from, "You can't pay yourself.", Formatting.RED); return 0; }
        Bank bank = Bank.get(from.server);
        if (!bank.take(from.getUuid(), amount)) { say(from, "Not enough money in the bank (" + $(bank.balance(from.getUuid())) + ").", Formatting.RED); return 0; }
        bank.add(to.getUuid(), amount);
        say(from, "Paid " + $(amount) + " to " + to.getName().getString() + ".", Formatting.GREEN);
        say(to, from.getName().getString() + " paid you " + $(amount) + ".", Formatting.GREEN);
        to.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 1, 1);
        return 1;
    }

    static int deposit(ServerPlayerEntity p) {
        long total = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++)
            if (inv.getStack(i).getItem() instanceof Cash c) { total += (long) c.value * inv.getStack(i).getCount(); inv.setStack(i, ItemStack.EMPTY); }
        if (total == 0) { say(p, "You have no cash on you.", Formatting.RED); return 0; }
        Bank bank = Bank.get(p.server);
        bank.add(p.getUuid(), total);
        say(p, "Deposited " + $(total) + ". Balance: " + $(bank.balance(p.getUuid())), Formatting.GREEN);
        return 1;
    }

    static int withdraw(ServerPlayerEntity p, int amount) {
        Bank bank = Bank.get(p.server);
        if (!bank.take(p.getUuid(), amount)) { say(p, "Not enough money in the bank (" + $(bank.balance(p.getUuid())) + ").", Formatting.RED); return 0; }
        int[] n = Bank.breakdown(amount);
        for (int i = 0; i < n.length; i++)
            for (int left = n[i]; left > 0; ) {
                ItemStack s = new ItemStack(CASH[i], Math.min(left, 64));
                left -= s.getCount();
                if (!p.getInventory().insertStack(s)) p.dropItem(s, false);
            }
        say(p, "Withdrew " + $(amount) + ". Balance: " + $(bank.balance(p.getUuid())), Formatting.GREEN);
        return 1;
    }

    static int sell(ServerPlayerEntity p, int price) {
        ItemStack hand = p.getMainHandStack();
        if (hand.isEmpty() || hand.getItem() instanceof Cash) { say(p, "Hold the item you want to sell (not cash).", Formatting.RED); return 0; }
        Bank bank = Bank.get(p.server);
        if (bank.listings.stream().filter(l -> l.seller().equals(p.getUuid())).count() >= MAX_LISTINGS) {
            say(p, "You already have " + MAX_LISTINGS + " listings. Take some back in /market first.", Formatting.RED);
            return 0;
        }
        bank.list(p.getUuid(), p.getName().getString(), price, hand.copy());
        p.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        say(p, "Listed " + hand.getCount() + "x " + hand.getName().getString() + " for " + $(price) + ". You get " + $(Bank.afterTax(price)) + " after tax.", Formatting.GREEN);
        return 1;
    }

    static int market(ServerPlayerEntity p) {
        p.openHandledScreen(new SimpleNamedScreenHandlerFactory((sync, inv, pl) -> new Market(sync, p), Text.literal("Market")));
        return 1;
    }

    static int pawn(ServerPlayerEntity p) {
        ItemStack hand = p.getMainHandStack();
        Integer each = PAWN.get(hand.getItem());
        if (each == null) { say(p, "The pawn shop doesn't buy that. See /pawn prices.", Formatting.RED); return 0; }
        long total = (long) each * hand.getCount();
        Bank bank = Bank.get(p.server);
        bank.add(p.getUuid(), total);
        say(p, "Sold " + hand.getCount() + "x " + hand.getName().getString() + " for " + $(total) + ". Balance: " + $(bank.balance(p.getUuid())), Formatting.GREEN);
        p.setStackInHand(Hand.MAIN_HAND, ItemStack.EMPTY);
        p.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 1, 1);
        return 1;
    }

    static int pawnPrices(ServerCommandSource src) {
        StringBuilder sb = new StringBuilder("Pawn shop buys (price each):");
        PAWN.forEach((item, price) -> sb.append("\n").append(item.getName().getString()).append(": ").append($(price)));
        src.sendFeedback(() -> Text.literal(sb.toString()).formatted(Formatting.YELLOW), false);
        return 1;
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
                p.playSound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.6f, 1.4f);
            }
            return TypedActionResult.success(ItemStack.EMPTY, world.isClient);
        }
    }
}
