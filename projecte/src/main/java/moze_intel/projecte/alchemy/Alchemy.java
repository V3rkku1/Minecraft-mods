package moze_intel.projecte.alchemy;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import moze_intel.projecte.PECore;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jetbrains.annotations.NotNull;

/** Circle Alchemy (Fullmetal Alchemist style): chalk circles, clap and combat alchemy, the Crimson Stone. Values come from ProjectE EMC. */
public class Alchemy {
	static final int UNLOCK = 25; // transmutations needed before alchemy works without a circle

	static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(PECore.MODID);
	static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(PECore.MODID);
	static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, PECore.MODID);

	public static final DeferredBlock<CircleBlock> CIRCLE = BLOCKS.register("transmutation_circle", CircleBlock::new);
	public static final DeferredItem<Chalk> CHALK = ITEMS.register("chalk", Chalk::new);
	public static final DeferredItem<Item> CRIMSON_STONE = ITEMS.register("crimson_stone", () -> new Item(new Item.Properties().durability(100).rarity(Rarity.EPIC).fireResistant()));
	public static final DeferredItem<ArmBlade> ARM_BLADE = ITEMS.register("arm_blade", ArmBlade::new);
	/** How many transmutations a player has done, kept through death. */
	static final DeferredHolder<AttachmentType<?>, AttachmentType<Integer>> LEARNED = ATTACHMENTS.register("alchemy_learned",
			() -> AttachmentType.builder(() -> 0).serialize(Codec.INT).copyOnDeath().build());

	public static void register(IEventBus modBus) {
		BLOCKS.register(modBus);
		ITEMS.register(modBus);
		ATTACHMENTS.register(modBus);
		NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, e -> {
			if (e.getLevel() instanceof ServerLevel w) Powers.tick(w);
		});
	}

	static void say(Player p, String msg, ChatFormatting c) { p.displayClientMessage(Component.literal(msg).withStyle(c), true); }

	/** Uses up one charge of a carried Crimson Stone. True if the player had one. */
	static boolean useStone(ServerPlayer p) {
		var inv = p.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (s.is(CRIMSON_STONE)) {
				s.hurtAndBreak(1, p.serverLevel(), p, item -> say(p, "Your Crimson Stone crumbles to dust.", ChatFormatting.DARK_RED));
				return true;
			}
		}
		return false;
	}

	static boolean unlocked(ServerPlayer p) {
		return count(p) >= UNLOCK || p.isCreative() || p.getInventory().contains(s -> s.is(CRIMSON_STONE));
	}

	static int count(ServerPlayer p) { return p.getData(LEARNED); }

	static void transmuted(ServerPlayer p) {
		int n = count(p) + 1;
		p.setData(LEARNED, n);
		if (n == UNLOCK) {
			p.sendSystemMessage(Component.literal("You understand the flow now. Clap alchemy and combat alchemy unlocked: see Controls for the keys.")
					.withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD));
			p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1, 1);
		}
	}

	/** Chalk drawing on the ground, 3x3 blocks. PART says which ninth of the drawing this block shows (4 = middle). */
	public static class CircleBlock extends Block {
		static final MapCodec<CircleBlock> CODEC = simpleCodec(p -> new CircleBlock());
		static final IntegerProperty PART = IntegerProperty.create("part", 0, 8);
		static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 0.5, 16);

		CircleBlock() {
			super(BlockBehaviour.Properties.of().noCollission().instabreak().noOcclusion().sound(SoundType.CALCITE)
					.pushReaction(PushReaction.DESTROY).noLootTable());
			registerDefaultState(defaultBlockState().setValue(PART, 4));
		}

		@Override protected @NotNull MapCodec<? extends Block> codec() { return CODEC; }

		@Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(PART); }

		static BlockPos offset(int part) { return new BlockPos(part % 3 - 1, 0, part / 3 - 1); }

		static BlockPos center(BlockPos pos, BlockState s) { return pos.subtract(offset(s.getValue(PART))); }

		@Override protected @NotNull VoxelShape getShape(BlockState s, BlockGetter w, BlockPos pos, CollisionContext c) { return SHAPE; }

		@Override protected @NotNull VoxelShape getCollisionShape(BlockState s, BlockGetter w, BlockPos pos, CollisionContext c) { return Shapes.empty(); }

		@Override protected boolean canSurvive(BlockState s, LevelReader w, BlockPos pos) { return w.getBlockState(pos.below()).isFaceSturdy(w, pos.below(), Direction.UP); }

		@Override
		protected @NotNull BlockState updateShape(BlockState s, Direction d, BlockState n, LevelAccessor w, BlockPos pos, BlockPos np) {
			return d == Direction.DOWN && !canSurvive(s, w, pos) ? Blocks.AIR.defaultBlockState() : s;
		}

		/** Breaking any part erases the whole drawing. */
		@Override
		protected void onRemove(BlockState s, Level w, BlockPos pos, BlockState now, boolean moved) {
			if (!now.is(this)) {
				BlockPos c = center(pos, s);
				for (int i = 0; i < 9; i++) {
					BlockPos q = c.offset(offset(i));
					BlockState o = w.getBlockState(q);
					if (o.is(this) && o.getValue(PART) == i) w.removeBlock(q, false);
				}
			}
			super.onRemove(s, w, pos, now, moved);
		}

		// Only called for the main hand (also when holding the item you want to make).
		@Override
		protected @NotNull InteractionResult useWithoutItem(BlockState s, Level w, BlockPos pos, Player p, BlockHitResult hit) {
			if (p instanceof ServerPlayer sp && w instanceof ServerLevel sw) Transmute.use(sp, sw, center(pos, s));
			return InteractionResult.sidedSuccess(w.isClientSide);
		}
	}

	/** Draws a 3x3 circle centered on top of the block you use it on. */
	public static class Chalk extends Item {
		Chalk() { super(new Item.Properties().durability(32)); }

		@Override
		public @NotNull InteractionResult useOn(UseOnContext ctx) {
			Level w = ctx.getLevel();
			BlockPos c = ctx.getClickedPos().above();
			if (ctx.getClickedFace() != Direction.UP) return InteractionResult.PASS;
			for (int i = 0; i < 9; i++) {
				BlockPos q = c.offset(CircleBlock.offset(i));
				if (!w.getBlockState(q).canBeReplaced() || !CIRCLE.get().defaultBlockState().canSurvive(w, q)) {
					if (ctx.getPlayer() != null && !w.isClientSide) say(ctx.getPlayer(), "A circle needs a flat, empty 3x3 area.", ChatFormatting.YELLOW);
					return InteractionResult.FAIL;
				}
			}
			if (w instanceof ServerLevel sw) {
				for (int i = 0; i < 9; i++) w.setBlockAndUpdate(c.offset(CircleBlock.offset(i)), CIRCLE.get().defaultBlockState().setValue(CircleBlock.PART, i));
				w.playSound(null, c, SoundEvents.CALCITE_PLACE, SoundSource.BLOCKS, 1, 1.4f);
				Arcs.burst(sw, Vec3.atBottomCenterOf(c).add(0, 0.2, 0), 2, 3);
				if (ctx.getPlayer() != null) ctx.getItemInHand().hurtAndBreak(1, ctx.getPlayer(), LivingEntity.getSlotForHand(ctx.getHand()));
			}
			return InteractionResult.sidedSuccess(w.isClientSide);
		}
	}

	/** Your arm, transmuted. Exists only while held in the main hand. */
	public static class ArmBlade extends SwordItem {
		ArmBlade() { super(Tiers.IRON, new Item.Properties().attributes(SwordItem.createAttributes(Tiers.IRON, 5, -2.2f))); }

		@Override
		public void inventoryTick(ItemStack stack, Level w, Entity e, int slot, boolean selected) {
			if (!selected && !w.isClientSide) stack.setCount(0); // switched away: the arm turns back
		}
	}
}
