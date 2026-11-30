package dev.circlealchemy;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.piston.PistonBehavior;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.*;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.PersistentState;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class CircleAlchemy implements ModInitializer {
    static final String ID = "circlealchemy";
    static final int UNLOCK = 25; // transmutations needed before alchemy works without a circle
    static final Identifier POWER = new Identifier(ID, "power"); // client -> server: which power key was pressed

    public static final Block CIRCLE = Registry.register(Registries.BLOCK, new Identifier(ID, "circle"), new CircleBlock());
    public static final Item CHALK = item("chalk", new Chalk());
    public static final Item CRIMSON_STONE = item("crimson_stone", new Item(new Item.Settings().maxDamage(100).rarity(Rarity.EPIC).fireproof()));
    public static final Item ARM_BLADE = item("arm_blade", new ArmBlade());

    static Item item(String id, Item i) { return Registry.register(Registries.ITEM, new Identifier(ID, id), i); }

    @Override
    public void onInitialize() {
        // Shared "My Mods" creative tab: whichever of these mods loads first creates it, the others add to it.
        RegistryKey<ItemGroup> tab = RegistryKey.of(RegistryKeys.ITEM_GROUP, new Identifier("mymods", "items"));
        if (!Registries.ITEM_GROUP.containsId(tab.getValue()))
            Registry.register(Registries.ITEM_GROUP, tab, FabricItemGroup.builder().displayName(Text.translatable("itemGroup.mymods.items")).icon(() -> new ItemStack(CHALK)).build());
        ItemGroupEvents.modifyEntriesEvent(tab).register(e -> { e.add(CHALK); e.add(CRIMSON_STONE); });

        ServerPlayNetworking.registerGlobalReceiver(POWER, (server, player, handler, buf, sender) -> {
            int power = buf.readByte();
            server.execute(() -> Powers.use(player, power));
        });
        ServerTickEvents.END_WORLD_TICK.register(Powers::tick);
    }

    /** Uses up one charge of a carried Crimson Stone. True if the player had one. */
    static boolean useStone(ServerPlayerEntity p) {
        var inv = p.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isOf(CRIMSON_STONE)) {
                s.damage(1, p, q -> q.sendMessage(Text.literal("Your Crimson Stone crumbles to dust.").formatted(Formatting.DARK_RED), true));
                return true;
            }
        }
        return false;
    }

    static boolean unlocked(ServerPlayerEntity p) {
        return count(p) >= UNLOCK || p.isCreative() || p.getInventory().containsAny(s -> s.isOf(CRIMSON_STONE));
    }

    static int count(ServerPlayerEntity p) { return Learned.get(p.server.getOverworld()).count.getOrDefault(p.getUuid(), 0); }

    static void transmuted(ServerPlayerEntity p) {
        Learned l = Learned.get(p.server.getOverworld());
        int n = l.count.merge(p.getUuid(), 1, Integer::sum);
        l.markDirty();
        if (n == UNLOCK) {
            p.sendMessage(Text.literal("You understand the flow now. Clap alchemy and combat alchemy unlocked: see Controls for the keys.")
                    .formatted(Formatting.AQUA, Formatting.BOLD), false);
            p.playSound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.PLAYERS, 1, 1);
        }
    }

    /** How many transmutations each player has done, saved with the world. */
    static class Learned extends PersistentState {
        final Map<UUID, Integer> count = new HashMap<>();

        static Learned get(ServerWorld w) {
            return w.getPersistentStateManager().getOrCreate(nbt -> {
                Learned l = new Learned();
                nbt.getKeys().forEach(k -> l.count.put(UUID.fromString(k), nbt.getInt(k)));
                return l;
            }, Learned::new, ID + "_learned");
        }

        @Override public NbtCompound writeNbt(NbtCompound nbt) { count.forEach((k, v) -> nbt.putInt(k.toString(), v)); return nbt; }
    }

    /** Chalk drawing on the ground. Right click it while holding what you want to make. */
    static class CircleBlock extends Block {
        static final VoxelShape SHAPE = Block.createCuboidShape(0, 0, 0, 16, 0.5, 16);

        CircleBlock() {
            super(AbstractBlock.Settings.create().noCollision().breakInstantly().nonOpaque().sounds(BlockSoundGroup.CALCITE)
                    .pistonBehavior(PistonBehavior.DESTROY));
        }

        @Override public VoxelShape getOutlineShape(BlockState s, BlockView w, BlockPos pos, ShapeContext c) { return SHAPE; }

        @Override public VoxelShape getCollisionShape(BlockState s, BlockView w, BlockPos pos, ShapeContext c) { return VoxelShapes.empty(); }

        @Override public boolean canPlaceAt(BlockState s, WorldView w, BlockPos pos) { return w.getBlockState(pos.down()).isSideSolidFullSquare(w, pos.down(), Direction.UP); }

        @Override
        public BlockState getStateForNeighborUpdate(BlockState s, Direction d, BlockState n, net.minecraft.world.WorldAccess w, BlockPos pos, BlockPos np) {
            return d == Direction.DOWN && !canPlaceAt(s, w, pos) ? net.minecraft.block.Blocks.AIR.getDefaultState() : s;
        }

        @Override
        public ActionResult onUse(BlockState s, World w, BlockPos pos, PlayerEntity p, Hand hand, BlockHitResult hit) {
            if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
            if (p instanceof ServerPlayerEntity sp && w instanceof ServerWorld sw) Transmute.use(sp, sw, pos);
            return ActionResult.success(w.isClient);
        }
    }

    /** Draws a circle on top of the block you use it on. */
    static class Chalk extends Item {
        Chalk() { super(new Item.Settings().maxDamage(32)); }

        @Override
        public ActionResult useOnBlock(ItemUsageContext ctx) {
            World w = ctx.getWorld();
            BlockPos pos = ctx.getBlockPos().up();
            if (ctx.getSide() != Direction.UP || !w.getBlockState(pos).isReplaceable() || !CIRCLE.getDefaultState().canPlaceAt(w, pos)) return ActionResult.PASS;
            if (!w.isClient) {
                w.setBlockState(pos, CIRCLE.getDefaultState());
                w.playSound(null, pos, SoundEvents.BLOCK_CALCITE_PLACE, SoundCategory.BLOCKS, 1, 1.4f);
                if (ctx.getPlayer() != null) ctx.getStack().damage(1, ctx.getPlayer(), p -> p.sendToolBreakStatus(ctx.getHand()));
            }
            return ActionResult.success(w.isClient);
        }
    }

    /** Your arm, transmuted. Exists only while held in the main hand. */
    static class ArmBlade extends SwordItem {
        ArmBlade() { super(ToolMaterials.IRON, 5, -2.2f, new Item.Settings().maxCount(1)); }

        @Override
        public void inventoryTick(ItemStack stack, World w, Entity e, int slot, boolean selected) {
            if (!selected && !w.isClient) stack.setCount(0); // switched away: the arm turns back
        }

    }
}
