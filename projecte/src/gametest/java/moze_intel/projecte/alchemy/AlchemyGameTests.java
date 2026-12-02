package moze_intel.projecte.alchemy;

import java.util.List;
import moze_intel.projecte.api.proxy.IEMCProxy;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import moze_intel.projecte.api.capabilities.PECapabilities;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.network.CommonListenerCookie;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** In-game tests for Circle Alchemy. Run with ./gradlew runGametest. */
public class AlchemyGameTests implements FabricGameTest {

	/** A survival player in the test level (the helper's mock player always counts as creative). */
	static ServerPlayer player(GameTestHelper h, boolean learned) {
		var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "alchemist"), false);
		ServerPlayer p = new ServerPlayer(h.getLevel().getServer(), h.getLevel(), cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		h.getLevel().getServer().getPlayerList().placeNewPlayer(connection, p, cookie);
		p.setGameMode(GameType.SURVIVAL);
		BlockPos spawn = h.absolutePos(new BlockPos(0, 2, 0));
		p.teleportTo(h.getLevel(), spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, 0, 0);
		p.setAttached(Alchemy.LEARNED, learned ? Alchemy.UNLOCK : 0);
		return p;
	}

	static void floor(GameTestHelper h, int size, Block block) {
		for (int x = 0; x < size; x++) for (int z = 0; z < size; z++) h.setBlock(new BlockPos(x, 1, z), block);
	}

	static BlockHitResult hit(BlockPos pos) { return new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false); }

	/** Stone floor and a chalk circle drawn at relative (2,2,2). Returns the circle's absolute center. */
	static BlockPos circle(GameTestHelper h, ServerPlayer p) {
		floor(h, 5, Blocks.STONE);
		BlockPos ground = h.absolutePos(new BlockPos(2, 1, 2));
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Alchemy.CHALK));
		h.assertTrue(Alchemy.CHALK.useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, hit(ground))).consumesAction(), "chalk should draw a circle");
		p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		return ground.above();
	}

	static void drop(GameTestHelper h, BlockPos at, ItemStack s) {
		ItemEntity e = new ItemEntity(h.getLevel(), at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, s);
		e.setDeltaMovement(Vec3.ZERO);
		h.getLevel().addFreshEntity(e);
	}

	static void useCircle(GameTestHelper h, ServerPlayer p, BlockPos c) {
		h.getLevel().getBlockState(c).useWithoutItem(h.getLevel(), p, hit(c));
	}

	static int count(GameTestHelper h, BlockPos c, Item item) {
		List<ItemEntity> l = h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(c).inflate(4), e -> e.isAlive() && e.getItem().is(item));
		return l.stream().mapToInt(e -> e.getItem().getCount()).sum();
	}

	static long emc(ServerPlayer p) { return PECapabilities.KNOWLEDGE_CAPABILITY.find(p).getEmc().longValueExact(); }

	@GameTest(template = EMPTY_STRUCTURE)
	public void chalkDrawsFullCircle(GameTestHelper h) {
		BlockPos c = circle(h, player(h, false));
		for (int i = 0; i < 9; i++) {
			var s = h.getLevel().getBlockState(c.offset(Alchemy.CircleBlock.offset(i)));
			h.assertTrue(s.is(Alchemy.CIRCLE) && s.getValue(Alchemy.CircleBlock.PART) == i, "circle part " + i + " missing");
		}
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void chalkNeedsFlatGround(GameTestHelper h) {
		ServerPlayer p = player(h, false);
		floor(h, 5, Blocks.STONE);
		h.setBlock(new BlockPos(3, 1, 3), Blocks.AIR);
		BlockPos ground = h.absolutePos(new BlockPos(2, 1, 2));
		h.assertFalse(Alchemy.CHALK.useOn(new UseOnContext(p, InteractionHand.MAIN_HAND, hit(ground))).consumesAction(), "chalk drew over a hole");
		h.assertBlockNotPresent(Alchemy.CIRCLE, new BlockPos(2, 2, 2));
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void transmuteUsesEmcAndRefundsChange(GameTestHelper h) {
		ServerPlayer p = player(h, false);
		BlockPos c = circle(h, p);
		drop(h, c, new ItemStack(Items.IRON_INGOT));
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE));
		long iron = IEMCProxy.INSTANCE.getValue(Items.IRON_INGOT), cobble = IEMCProxy.INSTANCE.getValue(Items.COBBLESTONE);
		h.assertTrue(iron > 64 * cobble, "test assumes 1 iron is worth more than 64 cobblestone");
		long before = emc(p);
		useCircle(h, p, c);
		h.assertTrue(count(h, c, Items.COBBLESTONE) == 64, "expected 64 cobblestone, got " + count(h, c, Items.COBBLESTONE));
		h.assertTrue(count(h, c, Items.IRON_INGOT) == 0, "iron should be used up");
		h.assertTrue(emc(p) - before == iron - 64 * cobble, "change should go to EMC: got " + (emc(p) - before));
		h.assertTrue(Alchemy.count(p) == 1, "transmutation should be counted");
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void outputCappedToStackSize(GameTestHelper h) {
		ServerPlayer p = player(h, false);
		BlockPos c = circle(h, p);
		drop(h, c, new ItemStack(Items.DIAMOND, 4));
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		useCircle(h, p, c);
		h.assertTrue(count(h, c, Items.IRON_SWORD) == 1, "swords don't stack: expected 1, got " + count(h, c, Items.IRON_SWORD));
		h.assertTrue(count(h, c, Items.DIAMOND) == 3, "only one diamond should be used");
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void notEnoughValueChangesNothing(GameTestHelper h) {
		ServerPlayer p = player(h, false);
		BlockPos c = circle(h, p);
		drop(h, c, new ItemStack(Items.COBBLESTONE));
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
		useCircle(h, p, c);
		h.assertTrue(count(h, c, Items.DIAMOND) == 0 && count(h, c, Items.COBBLESTONE) == 1, "nothing should change");
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void crimsonStoneChargeOnlyOnSuccess(GameTestHelper h) {
		ServerPlayer p = player(h, false);
		BlockPos c = circle(h, p);
		p.getInventory().setItem(9, new ItemStack(Alchemy.CRIMSON_STONE));
		ItemStack stone = p.getInventory().getItem(9);
		p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COBBLESTONE));
		useCircle(h, p, c); // empty circle: fails
		h.assertTrue(stone.getDamageValue() == 0, "failed transmutation used a charge");
		drop(h, c, new ItemStack(Items.IRON_INGOT));
		useCircle(h, p, c);
		h.assertTrue(stone.getDamageValue() == 1, "successful transmutation should use one charge, used " + stone.getDamageValue());
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void ritualMakesCrimsonStone(GameTestHelper h) {
		ServerPlayer p = player(h, false);
		BlockPos c = circle(h, p);
		for (int i = 0; i < Transmute.SACRIFICES; i++) h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(i % 5, 2, i < 5 ? 0 : 4));
		drop(h, c, new ItemStack(Items.DIAMOND));
		useCircle(h, p, c);
		h.assertTrue(count(h, c, Alchemy.CRIMSON_STONE) == 1, "a Crimson Stone should form");
		h.assertTrue(h.getLevel().getEntitiesOfClass(Pig.class, new AABB(c).inflate(6), Pig::isAlive).isEmpty(), "the pigs should be sacrificed");
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void powersLockedUntilLearned(GameTestHelper h) {
		ServerPlayer p = player(h, false);
		Powers.use(p, Powers.BLADE);
		h.assertTrue(p.getMainHandItem().isEmpty(), "blade should need 25 transmutations");
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void droppedArmBladeVanishes(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		Powers.use(p, Powers.BLADE);
		h.assertTrue(p.getMainHandItem().is(Alchemy.ARM_BLADE), "empty hand should become a blade");
		p.drop(true);
		h.runAfterDelay(3, () -> {
			h.assertTrue(count(h, p.blockPosition(), Alchemy.ARM_BLADE) == 0, "dropped blade should vanish");
			h.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void armBladeVanishesFromChest(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		h.setBlock(new BlockPos(1, 2, 1), Blocks.CHEST);
		ChestBlockEntity chest = (ChestBlockEntity) h.getBlockEntity(new BlockPos(1, 2, 1));
		p.openMenu(chest);
		h.assertTrue(p.containerMenu != p.inventoryMenu, "chest menu should be open");
		p.containerMenu.getSlot(0).set(new ItemStack(Alchemy.ARM_BLADE));
		h.runAfterDelay(2, () -> {
			h.assertTrue(chest.getItem(0).isEmpty(), "blade put in a chest should vanish (menu open: " + (p.containerMenu != p.inventoryMenu) + ", in level players: " + h.getLevel().players().contains(p) + ")");
			h.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void pillarDoesNotDuplicateOre(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		h.setBlock(new BlockPos(2, 1, 2), Blocks.DIAMOND_ORE);
		BlockPos feet = h.absolutePos(new BlockPos(2, 2, 2));
		p.teleportTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
		p.setXRot(90);
		p.setOnGround(true);
		Powers.use(p, Powers.CLAP);
		h.assertBlockPresent(Blocks.COBBLESTONE, new BlockPos(2, 2, 2));
		h.assertBlockPresent(Blocks.DIAMOND_ORE, new BlockPos(2, 1, 2));
		h.assertTrue(p.getY() > feet.getY() + 1, "player should be lifted");
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void clapRaisesWall(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) for (int y = -1; y <= 1; y++) h.setBlock(new BlockPos(x, y, z), Blocks.STONE);
		BlockPos at = h.absolutePos(new BlockPos(1, 2, 4));
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		p.setYRot(-90); // facing +X
		p.setYHeadRot(-90); // aiming follows the head, as for a real player
		p.setXRot(45);
		Powers.use(p, Powers.CLAP);
		List<BlockPos> raised = new java.util.ArrayList<>();
		for (BlockPos q : BlockPos.betweenClosed(new BlockPos(0, 2, 0), new BlockPos(7, 4, 7))) if (h.getBlockState(q).is(Blocks.STONE)) raised.add(q.immutable());
		h.assertTrue(raised.size() == 9, "a 3x3 wall should rise, got " + raised);
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void wallKeepsLayerOrder(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) {
			h.setBlock(new BlockPos(x, -1, z), Blocks.STONE);
			h.setBlock(new BlockPos(x, 0, z), Blocks.DIRT);
			h.setBlock(new BlockPos(x, 1, z), Blocks.GRASS_BLOCK);
		}
		BlockPos at = h.absolutePos(new BlockPos(1, 2, 4));
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		p.setYRot(-90);
		p.setYHeadRot(-90);
		p.setXRot(45);
		Powers.use(p, Powers.CLAP);
		// the hit column is x=3: grass on top of the wall, stone at its foot, a trench where it came from
		h.assertBlockPresent(Blocks.DIRT, new BlockPos(3, 3, 4));
		h.assertBlockPresent(Blocks.STONE, new BlockPos(3, 2, 4));
		h.assertBlockPresent(Blocks.AIR, new BlockPos(3, 1, 4));
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void sparkBlastBreaksNoBlocks(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) for (int y = -1; y <= 1; y++) h.setBlock(new BlockPos(x, y, z), Blocks.DIRT);
		BlockPos at = h.absolutePos(new BlockPos(0, 2, 4));
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		p.setYRot(-90);
		p.setYHeadRot(-90);
		p.setXRot(30);
		Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(4, 2, 4));
		Powers.use(p, Powers.SPARKS);
		h.assertTrue(pig.getHealth() == pig.getMaxHealth(), "blast should wait so it can be dodged");
		h.runAfterDelay(40, () -> {
			for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) for (int y = -1; y <= 1; y++) h.assertBlockPresent(Blocks.DIRT, new BlockPos(x, y, z));
			h.assertTrue(pig.getHealth() < pig.getMaxHealth(), "blast should still hurt mobs");
			h.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void sparkBlastCanBeDodged(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		floor(h, 8, Blocks.STONE);
		BlockPos at = h.absolutePos(new BlockPos(0, 2, 4));
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		p.setYRot(-90);
		p.setYHeadRot(-90);
		p.setXRot(30);
		Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(4, 2, 4));
		Powers.use(p, Powers.SPARKS);
		h.runAfterDelay(5, () -> { // the pig sees the warning ring and steps 7 blocks away
			BlockPos away = h.absolutePos(new BlockPos(4, 2, 11));
			pig.teleportTo(away.getX() + 0.5, away.getY(), away.getZ() + 0.5);
		});
		h.runAfterDelay(40, () -> {
			h.assertTrue(pig.getHealth() == pig.getMaxHealth(), "a mob that left the ring should be unhurt");
			h.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void spikesWorkOnSnow(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		floor(h, 8, Blocks.SNOW_BLOCK);
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) h.setBlock(new BlockPos(x, 2, z), Blocks.SNOW);
		BlockPos at = h.absolutePos(new BlockPos(0, 2, 4));
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		p.setYRot(-90);
		p.setYHeadRot(-90);
		Powers.use(p, Powers.SPIKES);
		h.runAfterDelay(20, () -> {
			h.assertBlockPresent(Blocks.POINTED_DRIPSTONE, new BlockPos(4, 2, 4));
			h.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200)
	public void spikesHurtAndCrumble(GameTestHelper h) {
		ServerPlayer p = player(h, true);
		floor(h, 8, Blocks.STONE);
		BlockPos at = h.absolutePos(new BlockPos(0, 2, 4));
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		p.setYRot(-90);
		p.setYHeadRot(-90);
		Pig pig = h.spawnWithNoFreeWill(EntityType.PIG, new BlockPos(4, 2, 4));
		Powers.use(p, Powers.SPIKES);
		h.runAfterDelay(2, () -> h.assertTrue(pig.getHealth() == pig.getMaxHealth(), "spike should crack the ground first"));
		h.runAfterDelay(20, () -> h.assertTrue(pig.getHealth() < pig.getMaxHealth(), "spike should hurt the pig"));
		h.runAfterDelay(100, () -> {
			for (BlockPos q : BlockPos.betweenClosed(new BlockPos(0, 2, 0), new BlockPos(7, 4, 7)))
				h.assertBlockNotPresent(Blocks.POINTED_DRIPSTONE, q.immutable());
			h.succeed();
		});
	}
}
