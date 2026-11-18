package dev.luckytoken;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.world.GameRules;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryKey;
import net.minecraft.item.ItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.sound.SoundEvent;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.block.BarrelBlock;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.entity.vehicle.ChestMinecartEntity;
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
import java.util.Map;
import java.util.List;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public class LuckyToken implements ModInitializer {
    public static final String ID = "luckytoken";
    public static final Config CONFIG = Config.load();
    public static final Identifier FOUND_PACKET = new Identifier(ID, "found"), SEARCH_PACKET = new Identifier(ID, "search");
    public static final String SHOP_TITLE = "container.luckytoken.shop";

    /** /gamerule luckyTokens false: opening containers no longer finds tokens. */
    public static final GameRules.Key<GameRules.BooleanRule> LUCKY_TOKENS = GameRuleRegistry.register("luckyTokens", GameRules.Category.DROPS, GameRuleFactory.createBooleanRule(true));
    public static final Item TOKEN = Registry.register(Registries.ITEM, new Identifier(ID, "lucky_token"), new TokenItem(false));
    public static final Item MYTHIC = Registry.register(Registries.ITEM, new Identifier(ID, "mythic_lucky_token"), new TokenItem(true));

    public static class TokenItem extends Item {
        final boolean mythic;

        TokenItem(boolean mythic) {
            super(new Item.Settings().maxCount(1).rarity(Rarity.EPIC));
            this.mythic = mythic;
        }

        int maxCredits() { return mythic ? CONFIG.mythicCredits : CONFIG.credits; }

        @Override public boolean hasGlint(ItemStack s) { return true; }

        @Override public void appendTooltip(ItemStack s, World w, List<Text> t, TooltipContext c) {
            t.add(Text.literal("Credits: " + credits(s) + "/" + maxCredits()).formatted(mythic ? Formatting.LIGHT_PURPLE : Formatting.GOLD));
            t.add(Text.literal("Right click to open the free item shop").formatted(Formatting.GRAY));
        }

        @Override public TypedActionResult<ItemStack> use(World w, PlayerEntity p, Hand h) {
            ItemStack s = p.getStackInHand(h);
            if (p instanceof ServerPlayerEntity sp) sp.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                    (id, inv, pl) -> new Shop(id, sp, h), Text.translatable(SHOP_TITLE)));
            return TypedActionResult.success(s, w.isClient);
        }
    }

    static int credits(ItemStack s) {
        NbtCompound n = s.getNbt();
        return n != null && n.contains("Credits") ? n.getInt("Credits") : s.getItem() instanceof TokenItem t ? t.maxCredits() : 0;
    }

    /** Custom sound for players with the mod, vanilla fallback for the rest (they cannot play our .ogg files). */
    static void sound(ServerPlayerEntity p, String custom, SoundEvent fallback, float volume) {
        SoundEvent e = ServerPlayNetworking.canSend(p, FOUND_PACKET) ? SoundEvent.of(new Identifier(ID, custom)) : fallback;
        p.playSound(e, SoundCategory.PLAYERS, volume, 1);
    }

    @Override
    public void onInitialize() {
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(TOKEN)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(TOKEN); e.add(MYTHIC); });

        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            // Each chest/barrel rolls for a player once, then again after chestCooldownSeconds. With countAllChests off,
            // only containers with unrolled loot or placed by someone else count, so moving your own around gives nothing.
            BlockPos pos = hit.getBlockPos();
            if (world instanceof ServerWorld sw && hand == Hand.MAIN_HAND && !player.isSpectator()
                    && !(player.shouldCancelInteraction() && !player.getMainHandStack().isEmpty()) // sneak-placing, not opening
                    && world.getBlockState(pos).getBlock() instanceof BlockWithEntity b
                    && (b instanceof ChestBlock || b instanceof BarrelBlock || b instanceof ShulkerBoxBlock)) {
                Opened opened = Opened.get(sw);
                boolean eligible = CONFIG.countAllChests || world.getBlockEntity(pos) instanceof LootableAccess l && l.luckytoken$lootTable() != null
                        || opened.placedByOther(world, pos, player);
                if (eligible) roll((ServerPlayerEntity) player, opened, Opened.key(world, pos));
            }
            return ActionResult.PASS;
        });

        // Chest minecarts are entities, keyed by their UUID. Placers are not tracked, so with countAllChests off only loot carts count.
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world instanceof ServerWorld sw && hand == Hand.MAIN_HAND && !player.isSpectator() && entity instanceof ChestMinecartEntity cart
                    && (CONFIG.countAllChests || cart.getLootTableId() != null))
                roll((ServerPlayerEntity) player, Opened.get(sw), "cart|" + cart.getUuidAsString());
            return ActionResult.PASS;
        });

        ServerPlayNetworking.registerGlobalReceiver(SEARCH_PACKET, (server, player, handler, buf, sender) -> {
            String query = buf.readString(64); // throws on oversized input, which drops the packet
            server.execute(() -> { if (player.currentScreenHandler instanceof Shop shop) shop.search(query); });
        });

        CommandRegistrationCallback.EVENT.register((d, access, env) -> d.register(literal("luckystats")
                .executes(ctx -> stats(ctx.getSource(), ctx.getSource().getPlayerOrThrow()))
                .then(argument("player", EntityArgumentType.player())
                        .executes(ctx -> stats(ctx.getSource(), EntityArgumentType.getPlayer(ctx, "player"))))));
    }

    static void roll(ServerPlayerEntity p, Opened opened, String containerKey) {
        if (!p.getServerWorld().getGameRules().getBoolean(LUCKY_TOKENS)) return; // checked first so chests opened while off still roll later
        if (!opened.canRoll(p, containerKey)) return;
        if (p.getRandom().nextInt(CONFIG.mythicOdds) == 0) award(p, true);
        else if (p.getRandom().nextInt(CONFIG.odds) == 0) award(p, false);
    }

    static int stats(ServerCommandSource src, ServerPlayerEntity p) {
        Opened o = Opened.get(p.getServerWorld());
        int n = o.rolls.getOrDefault(p.getUuidAsString(), 0);
        double chance = 100 * (1 - Math.pow(1 - 1.0 / CONFIG.odds, n)); // chance of at least one token so far
        src.sendFeedback(() -> Text.literal(p.getName().getString() + ": ").formatted(Formatting.GOLD)
                .append(Text.literal(String.format("%,d rolls, %.3f%% total chance, %d token(s) found",
                        n, chance, o.found.getOrDefault(p.getUuidAsString(), 0))).formatted(Formatting.YELLOW)), false);
        return n;
    }

    static void award(ServerPlayerEntity p, boolean mythic) {
        ItemStack token = new ItemStack(mythic ? MYTHIC : TOKEN);
        if (!p.getInventory().insertStack(token)) p.dropItem(token, false);
        Opened.get(p.getServerWorld()).found(p);
        String name = p.getName().getString();
        // Packet: mythic flag + finder name ("" = you). Everyone with the mod sees a banner; the finder's is the big one.
        for (ServerPlayerEntity other : p.getServer().getPlayerManager().getPlayerList())
            if (ServerPlayNetworking.canSend(other, FOUND_PACKET)) {
                var buf = PacketByteBufs.create();
                buf.writeBoolean(mythic);
                ServerPlayNetworking.send(other, FOUND_PACKET, buf.writeString(other == p ? "" : name));
            }
        if (!ServerPlayNetworking.canSend(p, FOUND_PACKET)) { // players without the mod get a plain title instead of the banner
            p.networkHandler.sendPacket(new TitleFadeS2CPacket(10, 70, 20));
            p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("YOU FOUND").formatted(Formatting.WHITE, Formatting.BOLD)));
            p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal(mythic ? "MYTHIC SHOP ACCESS" : "LUCKY SHOP ACCESS")
                    .formatted(mythic ? Formatting.LIGHT_PURPLE : Formatting.GOLD, Formatting.BOLD)));
            p.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        }
        p.getServer().getPlayerManager().broadcast(Text.literal(name + " found a " + (mythic ? "MYTHIC Lucky Token" : "Lucky Token")
                + "! (1 in " + String.format("%,d", mythic ? CONFIG.mythicOdds : CONFIG.odds) + ")")
                .formatted(mythic ? Formatting.LIGHT_PURPLE : Formatting.GOLD, Formatting.BOLD), false);
    }

    /** Remembers which chests each player opened, saved with the world. */
    public static class Opened extends PersistentState {
        // "uuid|chest" -> game tick of the last roll; entries past the cooldown are dropped on save, so this stays small.
        final Map<String, Long> lastRoll = new HashMap<>();
        long now;
        final Map<String, String> placers = new HashMap<>(); // chest -> uuid of the player who placed it
        final Map<String, Integer> rolls = new HashMap<>(), found = new HashMap<>(); // per player uuid

        public static Opened get(ServerWorld w) {
            return w.getServer().getOverworld().getPersistentStateManager().getOrCreate(nbt -> {
                Opened o = new Opened();
                NbtCompound l = nbt.getCompound("LastRoll");
                l.getKeys().forEach(k -> o.lastRoll.put(k, l.getLong(k)));
                NbtCompound r = nbt.getCompound("Rolls");
                r.getKeys().forEach(k -> o.rolls.put(k, r.getInt(k)));
                NbtCompound p = nbt.getCompound("Placers");
                p.getKeys().forEach(k -> o.placers.put(k, p.getString(k)));
                NbtCompound f = nbt.getCompound("Found");
                f.getKeys().forEach(k -> o.found.put(k, f.getInt(k)));
                if (!nbt.contains("Rolls")) // older versions only stored opened chests: count them as rolls
                    nbt.getList("Keys", NbtElement.STRING_TYPE).forEach(e -> o.rolls.merge(e.asString().substring(0, 36), 1, Integer::sum));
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

        boolean canRoll(ServerPlayerEntity p, String containerKey) {
            now = p.getServer().getOverworld().getTime(); // total game ticks, never goes back (unlike /time set)
            String k = p.getUuidAsString() + "|" + containerKey;
            Long last = lastRoll.get(k);
            if (last != null && now - last < cooldown()) return false;
            lastRoll.put(k, now);
            rolls.merge(p.getUuidAsString(), 1, Integer::sum);
            markDirty();
            return true;
        }

        static long cooldown() { return CONFIG.chestCooldownSeconds * 20L; }

        void found(PlayerEntity p) { found.merge(p.getUuidAsString(), 1, Integer::sum); markDirty(); }

        @Override public NbtCompound writeNbt(NbtCompound nbt) {
            lastRoll.values().removeIf(t -> now - t >= cooldown());
            NbtCompound l = new NbtCompound();
            lastRoll.forEach(l::putLong);
            nbt.put("LastRoll", l);
            NbtCompound r = new NbtCompound();
            rolls.forEach(r::putInt);
            nbt.put("Rolls", r);
            NbtCompound p = new NbtCompound();
            placers.forEach(p::putString);
            nbt.put("Placers", p);
            NbtCompound f = new NbtCompound();
            found.forEach(f::putInt);
            nbt.put("Found", f);
            return nbt;
        }
    }
}
