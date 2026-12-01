package dev.money;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
    static final int MAX_LISTINGS = 27, MAX_WITHDRAW = 100_000, MAX_PRICE = 1_000_000_000;
    // Bank app packets: server -> client "state" (opens or refreshes the app), client -> server "action".
    static final net.minecraft.network.packet.CustomPayload.Id<Packet> STATE = new net.minecraft.network.packet.CustomPayload.Id<>(Identifier.of(ID, "state")),
            ACTION = new net.minecraft.network.packet.CustomPayload.Id<>(Identifier.of(ID, "action"));

    // Same order as Bank.DENOMINATIONS.
    static final Cash[] CASH = {cash("bill_100", 100), cash("bill_20", 20), cash("bill_5", 5), cash("coin_1", 1)};
    static final Item ATM = Registry.register(Registries.ITEM, Identifier.of(ID, "atm"), new AtmItem());

    // Pawn shop: the only way new money enters the world, so only things that take real work to get.
    static final Map<Item, Integer> PAWN = new LinkedHashMap<>();
    static {
        PAWN.put(Items.COAL, 1); PAWN.put(Items.COPPER_INGOT, 1); PAWN.put(Items.REDSTONE, 1); PAWN.put(Items.LAPIS_LAZULI, 2);
        PAWN.put(Items.IRON_INGOT, 4); PAWN.put(Items.GOLD_INGOT, 6); PAWN.put(Items.QUARTZ, 2); PAWN.put(Items.AMETHYST_SHARD, 2);
        PAWN.put(Items.EMERALD, 15); PAWN.put(Items.DIAMOND, 40); PAWN.put(Items.ANCIENT_DEBRIS, 150); PAWN.put(Items.NETHERITE_INGOT, 700);
    }

    static Cash cash(String id, int value) { return Registry.register(Registries.ITEM, Identifier.of(ID, id), new Cash(value)); }

    static String $(long amount) { return String.format("$%,d", amount); }

    // While an app action runs, messages for that player go to the app's status line instead of chat.
    static ServerPlayerEntity quiet;
    static String quietMsg;
    static boolean quietOk;

    static void say(PlayerEntity p, String msg, Formatting color) {
        if (p == quiet) { quietMsg = msg; quietOk = color != Formatting.RED; return; }
        p.sendMessage(Text.literal(msg).formatted(color), false);
    }

    static void ding(ServerPlayerEntity p) { p.playSoundToPlayer(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, SoundCategory.PLAYERS, 0.6f, 1.4f); }

    @Override
    public void onInitialize() {
        register();
        // Weed Farm mod, if installed: pawn shop buys its buds and joints. Looked up at server start, after every mod registered its items.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(s -> {
            Registries.ITEM.getOrEmpty(Identifier.of("weedfarm", "weed_bud")).ifPresent(i -> PAWN.put(i, 3));
            Registries.ITEM.getOrEmpty(Identifier.of("weedfarm", "joint")).ifPresent(i -> PAWN.put(i, 2));
        });
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, Identifier.of("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(CASH[0])).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(ATM); for (Cash c : CASH) e.add(c); });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity p = handler.player;
            Bank bank = Bank.get(server);
            if (!bank.balances.containsKey(p.getUuid())) {
                bank.add(p.getUuid(), START_MONEY);
                bank.log(p.getUuid(), START_MONEY, "Welcome bonus");
                say(p, "Welcome! Your bank account starts with " + $(START_MONEY) + ". Open your inventory and press the Bank button.", Formatting.GOLD);
            }
            Long earned = bank.earnedOffline.remove(p.getUuid());
            if (earned != null) { bank.markDirty(); say(p, "While you were away your market sales earned " + $(earned) + ".", Formatting.GREEN); }
        });
    }

    static void register() {
        PayloadTypeRegistry.playS2C().register(STATE, Packet.codec(STATE));
        PayloadTypeRegistry.playC2S().register(ACTION, Packet.codec(ACTION));
        ServerPlayNetworking.registerGlobalReceiver(ACTION, (pkt, ctx) -> {
            var buf = new net.minecraft.network.PacketByteBuf(io.netty.buffer.Unpooled.wrappedBuffer(pkt.data()));
            String type = buf.readString(16); // read limits drop oversized packets
            long amount = buf.readLong();
            String arg = buf.readString(64);
            act(ctx.player(), type, amount, arg); // 1.21 receivers already run on the server thread
        });
    }

    /** One bank app action, validated here: the client only asks. */
    static void act(ServerPlayerEntity p, String type, long amount, String arg) {
        quiet = p;
        quietMsg = null;
        try {
            // The app sends which inventory slot to sell; old clients send nothing: held slot.
            int hand = p.getInventory().selectedSlot;
            try { int pick = Integer.parseInt(arg); if (pick >= 0 && pick < 36) hand = pick; } catch (NumberFormatException ignored) { }
            switch (type) {
                case "deposit" -> depositAll(p);
                case "withdraw" -> { if (amount < 1 || amount > MAX_WITHDRAW) say(p, "Withdraw $1 to " + $(MAX_WITHDRAW) + " at a time.", Formatting.RED); else withdraw(p, amount); }
                case "pay" -> {
                    ServerPlayerEntity to = p.server.getPlayerManager().getPlayer(arg);
                    if (to == null || to == p) say(p, "Pick an online player.", Formatting.RED);
                    else if (amount < 1 || amount > MAX_PRICE) say(p, "Enter an amount.", Formatting.RED);
                    else pay(p, to.getUuid(), to.getName().getString(), amount);
                }
                case "sell" -> {
                    ItemStack held = p.getInventory().getStack(hand);
                    if (held.isEmpty() || held.getItem() instanceof Cash || held.isOf(ATM)) say(p, "Pick the item you want to sell.", Formatting.RED);
                    else if (amount < 1 || amount > MAX_PRICE) say(p, "Enter a price.", Formatting.RED);
                    else sell(p, hand, held.copy(), amount);
                }
                case "pawn" -> pawn(p, hand);
                case "buy" -> Market.buyOrTakeBack(p, amount);
                default -> { } // "refresh"
            }
        } finally {
            quiet = null;
        }
        sendState(p, quietMsg, quietOk);
    }

    /** Everything the bank app shows. Sent when it opens and after every action. */
    static void sendState(ServerPlayerEntity p, String msg, boolean ok) {
        Bank bank = Bank.get(p.server);
        var buf = new net.minecraft.network.RegistryByteBuf(io.netty.buffer.Unpooled.buffer(), p.getRegistryManager());
        buf.writeLong(bank.balance(p.getUuid()));
        buf.writeLong(cashOn(p));
        buf.writeVarInt(Bank.TAX_PERCENT);
        var hist = bank.history.getOrDefault(p.getUuid(), new java.util.ArrayDeque<>());
        buf.writeVarInt(hist.size());
        for (Bank.Entry e : hist) { buf.writeLong(e.time()); buf.writeLong(e.change()); buf.writeString(e.text()); }
        var others = p.server.getPlayerManager().getPlayerList().stream().filter(o -> o != p).limit(100).toList();
        buf.writeVarInt(others.size());
        for (ServerPlayerEntity o : others) buf.writeString(o.getName().getString());
        var top = bank.balances.entrySet().stream().sorted(Map.Entry.<UUID, Long>comparingByValue(java.util.Comparator.reverseOrder())).limit(10).toList();
        buf.writeVarInt(top.size());
        for (var e : top) { buf.writeString(p.server.getUserCache().getByUuid(e.getKey()).map(g -> g.getName()).orElse("?")); buf.writeLong(e.getValue()); }
        buf.writeVarInt(PAWN.size());
        PAWN.forEach((item, price) -> { ItemStack.OPTIONAL_PACKET_CODEC.encode(buf, new ItemStack(item)); buf.writeVarInt(price); });
        // shortcut: sends at most the 500 newest listings; add paging if a server ever has more.
        var listings = bank.listings.subList(Math.max(0, bank.listings.size() - 500), bank.listings.size());
        buf.writeVarInt(listings.size());
        for (int i = listings.size() - 1; i >= 0; i--) { // newest first
            Bank.Listing l = listings.get(i);
            buf.writeLong(l.id()); ItemStack.OPTIONAL_PACKET_CODEC.encode(buf, l.stack()); buf.writeLong(l.price()); buf.writeString(l.sellerName());
            buf.writeBoolean(l.seller().equals(p.getUuid()));
        }
        buf.writeString(msg == null ? "" : msg);
        buf.writeBoolean(ok);
        ServerPlayNetworking.send(p, new Packet(STATE, io.netty.buffer.ByteBufUtil.getBytes(buf)));
    }

    static long cashOn(ServerPlayerEntity p) {
        long total = 0;
        var inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).getItem() instanceof Cash c) total += (long) c.value * inv.getStack(i).getCount();
        return total;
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
        bank.log(from.getUuid(), -amount, "Paid " + toName);
        bank.log(to, amount, "Payment from " + from.getName().getString());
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
        Bank bank = Bank.get(p.server);
        bank.add(p.getUuid(), total);
        bank.log(p.getUuid(), total, "Cash deposit");
        say(p, "Deposited " + $(total) + ".", Formatting.GREEN);
        ding(p);
    }

    static void withdraw(ServerPlayerEntity p, long amount) {
        Bank bank = Bank.get(p.server);
        if (!bank.take(p.getUuid(), amount)) { say(p, "Not enough money in the bank.", Formatting.RED); return; }
        bank.log(p.getUuid(), -amount, "Cash withdrawal");
        int[] n = Bank.breakdown(amount);
        for (int i = 0; i < n.length; i++)
            for (int left = n[i]; left > 0; ) {
                ItemStack s = new ItemStack(CASH[i], Math.min(left, 64));
                left -= s.getCount();
                give(p, s);
            }
        say(p, "Withdrew " + $(amount) + ".", Formatting.GREEN);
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
        Bank bank = Bank.get(p.server);
        bank.add(p.getUuid(), total);
        bank.log(p.getUuid(), total, "Pawn shop: " + s.getCount() + "x " + s.getName().getString());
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
                bank.log(p.getUuid(), amount, "Cash deposit");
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
            if (user instanceof ServerPlayerEntity p) {
                if (ServerPlayNetworking.canSend(p, STATE)) sendState(p, null, true); // client opens the bank app
                else openAtm(p); // vanilla client: chest-screen ATM
            }
            return TypedActionResult.success(user.getStackInHand(hand), world.isClient);
        }
    }
}
