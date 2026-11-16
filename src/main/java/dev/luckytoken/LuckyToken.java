package dev.luckytoken;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.ChestBlock;
import net.minecraft.client.item.TooltipContext;
import dev.luckytoken.mixin.LootableAccess;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.network.packet.s2c.play.SubtitleS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleFadeS2CPacket;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.Set;

public class LuckyToken implements ModInitializer {
    public static final String ID = "luckytoken";
    public static final Config CONFIG = Config.load();
    public static final Identifier FOUND_PACKET = new Identifier(ID, "found"), SEARCH_PACKET = new Identifier(ID, "search");
    public static final String SHOP_TITLE = "container.luckytoken.shop";

    public static final Item TOKEN = Registry.register(Registries.ITEM, new Identifier(ID, "lucky_token"),
            new Item(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)) {
                @Override public boolean hasGlint(ItemStack s) { return true; }

                @Override public void appendTooltip(ItemStack s, World w, List<Text> t, TooltipContext c) {
                    t.add(Text.literal("Credits: " + credits(s) + "/" + CONFIG.credits).formatted(Formatting.GOLD));
                    t.add(Text.literal("Right click to open the free item shop").formatted(Formatting.GRAY));
                }

                @Override public TypedActionResult<ItemStack> use(World w, PlayerEntity p, Hand h) {
                    ItemStack s = p.getStackInHand(h);
                    if (p instanceof ServerPlayerEntity sp) sp.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                            (id, inv, pl) -> new Shop(id, sp, h), Text.translatable(SHOP_TITLE)));
                    return TypedActionResult.success(s, w.isClient);
                }
            });

    static int credits(ItemStack s) {
        NbtCompound n = s.getNbt();
        return n != null && n.contains("Credits") ? n.getInt("Credits") : CONFIG.credits;
    }

    @Override
    public void onInitialize() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            // Rolls once per player per chest, and only for chests with unrolled loot or placed by someone else,
            // so breaking and re-placing your own chest gives nothing.
            BlockPos pos = hit.getBlockPos();
            if (world instanceof ServerWorld sw && hand == Hand.MAIN_HAND && !player.isSpectator()
                    && !(player.shouldCancelInteraction() && !player.getMainHandStack().isEmpty()) // sneak-placing, not opening
                    && world.getBlockState(pos).getBlock() instanceof ChestBlock) {
                Opened opened = Opened.get(sw);
                boolean eligible = world.getBlockEntity(pos) instanceof LootableAccess l && l.luckytoken$lootTable() != null
                        || opened.placedByOther(world, pos, player);
                if (eligible && opened.firstOpen(player, world, pos) && world.random.nextInt(CONFIG.odds) == 0)
                    award((ServerPlayerEntity) player);
            }
            return ActionResult.PASS;
        });

        ServerPlayNetworking.registerGlobalReceiver(SEARCH_PACKET, (server, player, handler, buf, sender) -> {
            String query = buf.readString(64); // throws on oversized input, which drops the packet
            server.execute(() -> { if (player.currentScreenHandler instanceof Shop shop) shop.search(query); });
        });
    }

    static void award(ServerPlayerEntity p) {
        ItemStack token = new ItemStack(TOKEN);
        if (!p.getInventory().insertStack(token)) p.dropItem(token, false);
        if (ServerPlayNetworking.canSend(p, FOUND_PACKET)) ServerPlayNetworking.send(p, FOUND_PACKET, PacketByteBufs.empty());
        else { // players without the mod get a plain title instead of the banner
            p.networkHandler.sendPacket(new TitleFadeS2CPacket(10, 70, 20));
            p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("YOU FOUND").formatted(Formatting.WHITE, Formatting.BOLD)));
            p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal("LUCKY SHOP ACCESS").formatted(Formatting.GOLD, Formatting.BOLD)));
        }
        p.getServerWorld().playSound(null, p.getBlockPos(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        p.getServer().getPlayerManager().broadcast(Text.literal(p.getName().getString() + " found a Lucky Token! (1 in " + CONFIG.odds + ")").formatted(Formatting.GOLD, Formatting.BOLD), false);
    }

    /** Remembers which chests each player opened, saved with the world. */
    public static class Opened extends PersistentState {
        // shortcut: one string per (player, chest), fine for thousands of chests; switch to per-player LongSets if worlds get huge.
        final Set<String> keys = new HashSet<>();
        final Map<String, String> placers = new HashMap<>(); // chest -> uuid of the player who placed it

        public static Opened get(ServerWorld w) {
            return w.getServer().getOverworld().getPersistentStateManager().getOrCreate(nbt -> {
                Opened o = new Opened();
                nbt.getList("Keys", NbtElement.STRING_TYPE).forEach(e -> o.keys.add(e.asString()));
                NbtCompound p = nbt.getCompound("Placers");
                p.getKeys().forEach(k -> o.placers.put(k, p.getString(k)));
                return o;
            }, Opened::new, ID + "_opened");
        }

        static String key(World w, BlockPos pos) { return w.getRegistryKey().getValue() + "|" + pos.asLong(); }

        public void placed(World w, BlockPos pos, LivingEntity placer) {
            if (placer instanceof PlayerEntity) placers.put(key(w, pos), placer.getUuidAsString());
            else placers.remove(key(w, pos));
            markDirty();
        }

        boolean placedByOther(World w, BlockPos pos, PlayerEntity p) {
            String placer = placers.get(key(w, pos));
            return placer != null && !placer.equals(p.getUuidAsString());
        }

        boolean firstOpen(PlayerEntity p, World w, BlockPos pos) {
            boolean added = keys.add(p.getUuidAsString() + "|" + key(w, pos));
            if (added) markDirty();
            return added;
        }

        @Override public NbtCompound writeNbt(NbtCompound nbt) {
            NbtList l = new NbtList();
            keys.forEach(k -> l.add(NbtString.of(k)));
            nbt.put("Keys", l);
            NbtCompound p = new NbtCompound();
            placers.forEach(p::putString);
            nbt.put("Placers", p);
            return nbt;
        }
    }
}
