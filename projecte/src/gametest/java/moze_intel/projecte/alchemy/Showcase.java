package moze_intel.projecte.alchemy;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Dev-only client run (xvfb-run ./gradlew runShowcase): makes a flat world, plays every alchemy feature
 * and saves a screenshot of each into build/showcase/screenshots, then quits.
 */
public class Showcase implements ClientModInitializer {
	static boolean started;
	static int tick = -1;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("projecte.showcase") == null) return;
		ScreenEvents.AFTER_INIT.register((mc, screen, w, h) -> {
			System.out.println("[showcase] screen " + screen.getClass().getName());
			if (started || !(screen instanceof TitleScreen || screen instanceof AccessibilityOnboardingScreen)) return;
			started = true;
			mc.execute(() -> mc.createWorldOpenFlows().createFreshLevel("showcase" + System.currentTimeMillis(),
					new LevelSettings("Showcase", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
					new WorldOptions(1, false, false),
					reg -> reg.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
					screen));
		});
		ClientTickEvents.END_CLIENT_TICK.register(Showcase::tick);
	}

	static void server(Minecraft mc, java.util.function.BiConsumer<ServerPlayer, ServerLevel> r) {
		var server = mc.getSingleplayerServer();
		server.execute(() -> {
			ServerPlayer p = server.getPlayerList().getPlayers().get(0);
			r.accept(p, p.serverLevel());
		});
	}

	static void shot(Minecraft mc, String name) {
		Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), msg -> System.out.println("[showcase] " + msg.getString()));
	}

	static BlockPos origin;

	static void tick(Minecraft mc) {
		if (mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null) return;
		tick++;
		switch (tick) {
			case 40 -> server(mc, (p, w) -> {
				mc.options.hideGui = true;
				w.setDayTime(6000);
				w.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, w.getServer());
				w.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, w.getServer());
				origin = p.blockPosition();
				p.setAttached(Alchemy.LEARNED, 0);
				p.connection.teleport(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, -90, 35); // look east and down
				BlockPos ground = origin.offset(4, -1, 0);
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Alchemy.CHALK));
				Alchemy.CHALK.useOn(new net.minecraft.world.item.context.UseOnContext(p, InteractionHand.MAIN_HAND, AlchemyGameTests.hit(ground)));
				p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_INGOT));
				drop(w, ground.offset(-1, 1, 0), new ItemStack(Items.IRON_INGOT, 16));
				drop(w, ground.offset(1, 1, 1), new ItemStack(Items.COAL, 32));
				drop(w, ground.offset(0, 1, -1), new ItemStack(Items.COBBLESTONE, 64));
			});
			case 80 -> shot(mc, "1_circle_with_items");
			case 82 -> server(mc, (p, w) -> {
				BlockPos c = origin.offset(4, 0, 0);
				w.getBlockState(c).useWithoutItem(w, p, AlchemyGameTests.hit(c));
			});
			case 88 -> shot(mc, "2_transmute_lightning");
			case 120 -> shot(mc, "3_transmute_result");
			case 140 -> server(mc, (p, w) -> {
				p.setAttached(Alchemy.LEARNED, Alchemy.UNLOCK);
				p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
				p.connection.teleport(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, 0, 30); // look south
				Powers.use(p, Powers.CLAP);
			});
			case 170 -> server(mc, (p, w) -> // step back to see the wall and the trench it left
					p.connection.teleport(origin.getX() + 0.5, origin.getY(), origin.getZ() - 4.5, 0, 10));
			case 185 -> shot(mc, "4_clap_wall");
			case 200 -> server(mc, (p, w) -> {
				p.connection.teleport(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, 180, 15); // look north
				EntityType.PIG.spawn(w, origin.offset(0, 0, -6), net.minecraft.world.entity.MobSpawnType.COMMAND);
				Powers.use(p, Powers.SPIKES);
			});
			case 207 -> shot(mc, "5a_spikes_warning");
			case 222 -> shot(mc, "5_spikes");
			case 260 -> server(mc, (p, w) -> {
				mc.execute(() -> mc.options.hideGui = false); // F1 mode would hide the held blade
				p.connection.teleport(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, 90, 0); // look west
				Powers.use(p, Powers.BLADE);
			});
			case 275 -> shot(mc, "6_arm_blade");
			case 300 -> server(mc, (p, w) -> {
				p.connection.teleport(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, 90, 25);
				Powers.use(p, Powers.SPARKS);
			});
			case 306 -> shot(mc, "7a_spark_warning");
			case 320 -> shot(mc, "7_spark_blast");
			case 360 -> mc.stop();
			default -> {}
		}
	}

	static void drop(ServerLevel w, BlockPos at, ItemStack s) {
		var e = new net.minecraft.world.entity.item.ItemEntity(w, at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5, s);
		e.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
		w.addFreshEntity(e);
	}
}
