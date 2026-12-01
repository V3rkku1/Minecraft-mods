package dev.casino;

import com.mojang.serialization.MapCodec;
import dev.money.Bank;
import dev.money.Packet;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.registry.RegistryWrapper;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.*;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class Casino implements ModInitializer {
    static final String ID = "casino";
    public static final int SLOTS = 0, ROULETTE = 1, BLACKJACK = 2;
    public static final CustomPayload.Id<Packet> OPEN = Packet.id(Identifier.of(ID, "open")), ACT = Packet.id(Identifier.of(ID, "act")),
            SLOT_RESULT = Packet.id(Identifier.of(ID, "slot")), ROULETTE_RESULT = Packet.id(Identifier.of(ID, "roulette")), BJ_STATE = Packet.id(Identifier.of(ID, "blackjack"));

    public static final Block SLOT_MACHINE = block("slot_machine", new Machine(SLOTS, Block.createCuboidShape(1, 0, 1, 15, 24, 15), 9));
    public static final Block ROULETTE_TABLE = block("roulette_table", new Machine(ROULETTE, Block.createCuboidShape(0, 0, 0, 16, 16, 16), 0));
    public static final Block BLACKJACK_TABLE = block("blackjack_table", new Machine(BLACKJACK, Block.createCuboidShape(0, 0, 0, 16, 16, 16), 0));
    public static final Item BLUEPRINT = Registry.register(Registries.ITEM, Identifier.of(ID, "casino_blueprint"), new Blueprint());

    static Block block(String id, Block b) {
        Registry.register(Registries.ITEM, Identifier.of(ID, id), new BlockItem(b, new Item.Settings()));
        return Registry.register(Registries.BLOCK, Identifier.of(ID, id), b);
    }

    /** Which machine each player is using: actions are only accepted while they stand next to it. */
    record Seat(int game, BlockPos pos) {}
    static final Map<UUID, Seat> seats = new HashMap<>();

    @Override
    public void onInitialize() {
        CasinoStructure.TYPE.getClass(); // registers the world structure (worldgen JSON in data/casino)
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, Identifier.of("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(SLOT_MACHINE)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(SLOT_MACHINE); e.add(ROULETTE_TABLE); e.add(BLACKJACK_TABLE); e.add(BLUEPRINT); });

        for (var id : java.util.List.of(OPEN, SLOT_RESULT, ROULETTE_RESULT, BJ_STATE)) PayloadTypeRegistry.playS2C().register(id, Packet.codec(id));
        PayloadTypeRegistry.playC2S().register(ACT, Packet.codec(ACT));
        ServerPlayNetworking.registerGlobalReceiver(ACT, (pkt, ctx) -> {
            var p = ctx.player();
            var buf = pkt.buf();
            int game = buf.readByte();
            String action = buf.readString(16);
            long amount = buf.readLong();
            int[][] bets = game == ROULETTE ? Roulette.read(buf) : null; // read limits drop oversized packets
            { // 1.21 receivers already run on the server thread
                Seat s = seats.get(p.getUuid());
                if (s == null || s.game() != game || !p.getBlockPos().isWithinDistance(s.pos(), 8)
                        || !(p.getServerWorld().getBlockState(s.pos()).getBlock() instanceof Machine m) || m.game != game) return;
                switch (game) {
                    case SLOTS -> Slots.spin(p, amount);
                    case ROULETTE -> Roulette.spin(p, bets);
                    default -> Blackjack.act(p, action, amount);
                }
            }
        });
        // Leaving mid-hand stands: the dealer plays it out, so quitting can't undo a bad hand.
        ServerPlayConnectionEvents.DISCONNECT.register((h, s) -> { Blackjack.leave(h.player); seats.remove(h.player.getUuid()); });
    }

    // ---- money, through the Money mod's bank ----

    static Bank bank(ServerPlayerEntity p) { return Bank.get(p.server); }

    static boolean charge(ServerPlayerEntity p, long amount, String what) {
        if (amount <= 0 || !bank(p).take(p.getUuid(), amount)) { say(p, "Not enough money in the bank. Deposit cash at an ATM."); return false; }
        bank(p).log(p.getUuid(), -amount, what);
        return true;
    }

    static void pay(ServerPlayerEntity p, long amount, String what) {
        if (amount <= 0) return;
        bank(p).add(p.getUuid(), amount);
        bank(p).log(p.getUuid(), amount, what);
    }

    static long balance(ServerPlayerEntity p) { return bank(p).balance(p.getUuid()); }

    static void say(ServerPlayerEntity p, String msg) { p.sendMessage(Text.literal(msg).formatted(Formatting.RED), true); }

    /** Progressive slot jackpot, fed by 2% of every slot bet, saved with the world. */
    static class Pot extends PersistentState {
        static final long SEED = 1000;
        long amount = SEED;

        static Pot get(ServerPlayerEntity p) {
            return p.server.getOverworld().getPersistentStateManager().getOrCreate(new Type<>(Pot::new, (n, r) -> { Pot t = new Pot(); t.amount = n.getLong("Amount"); return t; }, null), "casino_jackpot");
        }

        @Override public NbtCompound writeNbt(NbtCompound n, RegistryWrapper.WrapperLookup r) { n.putLong("Amount", amount); return n; }
    }

    /** Slot machine, roulette table or blackjack table: right click to play. */
    static class Machine extends HorizontalFacingBlock {
        final int game;
        final VoxelShape shape;

        Machine(int game, VoxelShape shape, int light) {
            super(AbstractBlock.Settings.create().strength(2.5f).sounds(game == SLOTS ? BlockSoundGroup.METAL : BlockSoundGroup.WOOD).nonOpaque().luminance(s -> light));
            this.game = game;
            this.shape = shape;
            setDefaultState(getDefaultState().with(FACING, Direction.NORTH));
        }

        @Override protected MapCodec<? extends HorizontalFacingBlock> getCodec() { return MapCodec.unit(this); } // never serialized; required since 1.20.3

        @Override protected void appendProperties(StateManager.Builder<Block, BlockState> b) { b.add(FACING); }

        @Override public BlockState getPlacementState(ItemPlacementContext ctx) { return getDefaultState().with(FACING, ctx.getHorizontalPlayerFacing().getOpposite()); }

        @Override public VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos pos, net.minecraft.block.ShapeContext c) { return shape; }

        @Override
        protected ActionResult onUse(BlockState s, World w, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
            if (player instanceof ServerPlayerEntity p) {
                if (!ServerPlayNetworking.canSend(p, OPEN)) { say(p, "Install the Casino mod on your client to play."); return ActionResult.SUCCESS; }
                seats.put(p.getUuid(), new Seat(game, pos.toImmutable()));
                PacketByteBuf buf = PacketByteBufs.create();
                buf.writeByte(game);
                buf.writeLong(balance(p));
                buf.writeLong(Pot.get(p).amount);
                ServerPlayNetworking.send(p, dev.money.Packet.of(OPEN, buf));
                if (game == BLACKJACK) Blackjack.send(p); // resume a hand in progress
                w.playSound(null, pos, SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), SoundCategory.BLOCKS, 0.6f, 1.6f);
            }
            return ActionResult.success(w.isClient);
        }
    }
}
