package dev.money;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.PersistentState;

import java.util.*;

/** Bank balances, market listings and money earned while offline, saved with the world. */
public class Bank extends PersistentState {
    static final int[] DENOMINATIONS = {100, 20, 5, 1};
    static final int TAX_PERCENT = 5;

    record Listing(long id, UUID seller, String sellerName, long price, ItemStack stack) {}
    record Entry(long time, long change, String text) {}
    static final int HISTORY = 30;

    final Map<UUID, Long> balances = new HashMap<>(), earnedOffline = new HashMap<>();
    final List<Listing> listings = new ArrayList<>();
    final Map<UUID, Deque<Entry>> history = new HashMap<>(); // newest first
    long nextId;

    public static Bank get(MinecraftServer server) { // public: used by other mods (Casino)
        return server.getOverworld().getPersistentStateManager().getOrCreate(new Type<>(Bank::new, Bank::read, null), "moneymod_bank");
    }

    /** How many of each bill/coin (same order as DENOMINATIONS) make up amount, fewest pieces first. */
    static int[] breakdown(long amount) {
        int[] n = new int[DENOMINATIONS.length];
        for (int i = 0; i < n.length; i++) { n[i] = (int) (amount / DENOMINATIONS[i]); amount %= DENOMINATIONS[i]; }
        return n;
    }

    /** What the seller gets after sales tax (tax rounds down, so cheap items are tax free). */
    static long afterTax(long price) { return price - price * TAX_PERCENT / 100; }

    public long balance(UUID id) { return balances.getOrDefault(id, 0L); }

    public void add(UUID id, long amount) { balances.merge(id, amount, Long::sum); markDirty(); }

    public boolean take(UUID id, long amount) {
        if (amount < 0 || balance(id) < amount) return false;
        add(id, -amount);
        return true;
    }

    /** Remember a money change for the player's activity list (keeps the newest HISTORY entries). */
    public void log(UUID id, long change, String text) {
        Deque<Entry> h = history.computeIfAbsent(id, k -> new ArrayDeque<>());
        h.addFirst(new Entry(System.currentTimeMillis(), change, text));
        while (h.size() > HISTORY) h.removeLast();
        markDirty();
    }

    Listing listing(long id) { return listings.stream().filter(l -> l.id() == id).findFirst().orElse(null); }

    Listing list(UUID seller, String name, long price, ItemStack stack) {
        Listing l = new Listing(nextId++, seller, name, price, stack);
        listings.add(l);
        markDirty();
        return l;
    }

    boolean unlist(Listing l) { markDirty(); return listings.remove(l); }

    /** Listings saved by the 1.20.1 version use the old item format ("Count"); run them through Minecraft's data fixer. */
    static NbtCompound upgrade(NbtCompound item) {
        if (!item.contains("Count")) return item;
        return (NbtCompound) net.minecraft.datafixer.Schemas.getFixer().update(net.minecraft.datafixer.TypeReferences.ITEM_STACK,
                new com.mojang.serialization.Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, item), 3465, // 3465 = 1.20.1
                net.minecraft.SharedConstants.getGameVersion().getSaveVersion().getId()).getValue();
    }

    static Bank read(NbtCompound nbt, RegistryWrapper.WrapperLookup reg) {
        Bank b = new Bank();
        NbtCompound bal = nbt.getCompound("Balances"), off = nbt.getCompound("EarnedOffline");
        bal.getKeys().forEach(k -> b.balances.put(UUID.fromString(k), bal.getLong(k)));
        off.getKeys().forEach(k -> b.earnedOffline.put(UUID.fromString(k), off.getLong(k)));
        for (NbtElement e : nbt.getList("Listings", NbtElement.COMPOUND_TYPE)) {
            NbtCompound c = (NbtCompound) e;
            b.listings.add(new Listing(c.getLong("Id"), c.getUuid("Seller"), c.getString("SellerName"), c.getLong("Price"), ItemStack.fromNbtOrEmpty(reg, upgrade(c.getCompound("Item")))));
        }
        NbtCompound hist = nbt.getCompound("History");
        for (String k : hist.getKeys()) {
            Deque<Entry> h = new ArrayDeque<>();
            for (NbtElement e : hist.getList(k, NbtElement.COMPOUND_TYPE)) {
                NbtCompound c = (NbtCompound) e;
                h.addLast(new Entry(c.getLong("Time"), c.getLong("Change"), c.getString("Text")));
            }
            b.history.put(UUID.fromString(k), h);
        }
        b.nextId = nbt.getLong("NextId");
        return b;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup reg) {
        NbtCompound bal = new NbtCompound(), off = new NbtCompound();
        balances.forEach((k, v) -> bal.putLong(k.toString(), v));
        earnedOffline.forEach((k, v) -> off.putLong(k.toString(), v));
        NbtList list = new NbtList();
        for (Listing l : listings) {
            NbtCompound c = new NbtCompound();
            c.putLong("Id", l.id());
            c.putUuid("Seller", l.seller());
            c.putString("SellerName", l.sellerName());
            c.putLong("Price", l.price());
            c.put("Item", l.stack().encodeAllowEmpty(reg));
            list.add(c);
        }
        nbt.put("Balances", bal);
        nbt.put("EarnedOffline", off);
        nbt.put("Listings", list);
        NbtCompound hist = new NbtCompound();
        history.forEach((k, h) -> {
            NbtList l = new NbtList();
            for (Entry e : h) {
                NbtCompound c = new NbtCompound();
                c.putLong("Time", e.time());
                c.putLong("Change", e.change());
                c.putString("Text", e.text());
                l.add(c);
            }
            hist.put(k.toString(), l);
        });
        nbt.put("History", hist);
        nbt.putLong("NextId", nextId);
        return nbt;
    }
}
