package dev.luckytoken;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.ChestBlock;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.command.argument.ItemStackArgumentType;
import net.minecraft.entity.player.PlayerEntity;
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

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

// Skipped: custom shop GUI (command with item autocomplete does the job), config file, separate classes per concern.
public class LuckyToken implements ModInitializer {
    public static final String ID = "luckytoken";
    public static final int ODDS = 137_000, CREDITS = 64;
    public static final Identifier FOUND_PACKET = new Identifier(ID, "found");

    public static final Item TOKEN = Registry.register(Registries.ITEM, new Identifier(ID, "lucky_token"),
            new Item(new Item.Settings().maxCount(1).rarity(Rarity.EPIC)) {
                @Override public boolean hasGlint(ItemStack s) { return true; }

                @Override public void appendTooltip(ItemStack s, World w, List<Text> t, TooltipContext c) {
                    t.add(Text.literal("Credits: " + credits(s) + "/" + CREDITS).formatted(Formatting.GOLD));
                    t.add(Text.literal("/tokenshop <item> <count>").formatted(Formatting.GRAY));
                }

                @Override public TypedActionResult<ItemStack> use(World w, PlayerEntity p, Hand h) {
                    ItemStack s = p.getStackInHand(h);
                    if (!w.isClient) p.sendMessage(Text.literal("Free item shop: " + credits(s) + " items left. Hold token and use /tokenshop <item> <count>").formatted(Formatting.GOLD));
                    return TypedActionResult.success(s, w.isClient);
                }
            });

    static int credits(ItemStack s) {
        NbtCompound n = s.getNbt();
        return n != null && n.contains("Credits") ? n.getInt("Credits") : CREDITS;
    }

    @Override
    public void onInitialize() {
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            // Any chest counts (loot or crafted); each chest position rolls once per player.
            if (world instanceof ServerWorld sw && hand == Hand.MAIN_HAND && !player.isSpectator()
                    && world.getBlockState(hit.getBlockPos()).getBlock() instanceof ChestBlock
                    && Opened.get(sw).firstOpen(player, world, hit.getBlockPos().asLong())
                    && world.random.nextInt(ODDS) == 0) {
                award((ServerPlayerEntity) player);
            }
            return ActionResult.PASS;
        });

        CommandRegistrationCallback.EVENT.register((d, access, env) -> d.register(literal("tokenshop")
                .then(argument("item", ItemStackArgumentType.itemStack(access))
                        .then(argument("count", IntegerArgumentType.integer(1, CREDITS)).executes(ctx -> {
                            ServerPlayerEntity p = ctx.getSource().getPlayerOrThrow();
                            Hand hand = p.getMainHandStack().isOf(TOKEN) ? Hand.MAIN_HAND : p.getOffHandStack().isOf(TOKEN) ? Hand.OFF_HAND : null;
                            if (hand == null) { ctx.getSource().sendError(Text.literal("Hold a Lucky Token.")); return 0; }
                            ItemStack token = p.getStackInHand(hand);
                            int count = IntegerArgumentType.getInteger(ctx, "count"), left = credits(token);
                            if (count > left) { ctx.getSource().sendError(Text.literal("Only " + left + " credits left.")); return 0; }
                            Item item = ItemStackArgumentType.getItemStackArgument(ctx, "item").getItem();
                            if (item == TOKEN) { ctx.getSource().sendError(Text.literal("Nice try.")); return 0; }
                            for (int n = count; n > 0; ) {
                                ItemStack give = new ItemStack(item, Math.min(n, item.getMaxCount()));
                                n -= give.getCount();
                                if (!p.getInventory().insertStack(give)) p.dropItem(give, false);
                            }
                            left -= count;
                            if (left == 0) p.setStackInHand(hand, ItemStack.EMPTY);
                            else token.getOrCreateNbt().putInt("Credits", left);
                            p.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, SoundCategory.PLAYERS, 1, 1);
                            int rem = left;
                            ctx.getSource().sendFeedback(() -> Text.literal("Got " + count + "x ").append(item.getName()).append(" | credits left: " + rem).formatted(Formatting.GOLD), false);
                            return count;
                        })))));
    }

    static void award(ServerPlayerEntity p) {
        ItemStack token = new ItemStack(TOKEN);
        if (!p.getInventory().insertStack(token.copy())) p.dropItem(token.copy(), false);
        ServerPlayNetworking.send(p, FOUND_PACKET, PacketByteBufs.create().writeItemStack(token));
        p.networkHandler.sendPacket(new TitleFadeS2CPacket(10, 70, 20));
        p.networkHandler.sendPacket(new TitleS2CPacket(Text.literal("LUCKY TOKEN!").formatted(Formatting.GOLD, Formatting.BOLD)));
        p.networkHandler.sendPacket(new SubtitleS2CPacket(Text.literal("1 in " + ODDS + " - free item shop unlocked").formatted(Formatting.YELLOW)));
        p.getServerWorld().playSound(null, p.getBlockPos(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        p.getServer().getPlayerManager().broadcast(Text.literal(p.getName().getString() + " found a Lucky Token! (1 in " + ODDS + ")").formatted(Formatting.GOLD, Formatting.BOLD), false);
    }

    /** Remembers which chests each player opened, saved with the world. */
    static class Opened extends PersistentState {
        // shortcut: one string per (player, chest), fine for thousands of chests; switch to per-player LongSets if worlds get huge.
        final Set<String> keys = new HashSet<>();

        static Opened get(ServerWorld w) {
            return w.getServer().getOverworld().getPersistentStateManager().getOrCreate(nbt -> {
                Opened o = new Opened();
                nbt.getList("Keys", NbtElement.STRING_TYPE).forEach(e -> o.keys.add(e.asString()));
                return o;
            }, Opened::new, ID + "_opened");
        }

        boolean firstOpen(PlayerEntity p, World w, long pos) {
            boolean added = keys.add(p.getUuidAsString() + "|" + w.getRegistryKey().getValue() + "|" + pos);
            if (added) markDirty();
            return added;
        }

        @Override public NbtCompound writeNbt(NbtCompound nbt) {
            NbtList l = new NbtList();
            keys.forEach(k -> l.add(NbtString.of(k)));
            nbt.put("Keys", l);
            return nbt;
        }
    }
}
