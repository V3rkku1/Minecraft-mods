package moze_intel.projecte.alchemy;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import moze_intel.projecte.utils.PEKeybind;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DripstoneThickness;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Clap alchemy (reshape blocks) and combat alchemy (spikes, arm blade, sparks). */
public final class Powers {
	static final int CLAP = 0, SPIKES = 1, BLADE = 2, SPARKS = 3;
	static final int[] COOLDOWN = {30, 60, 10, 80}; // ticks
	static final float[] HUNGER = {2, 3, 0, 4}; // exhaustion per use; 4 = one hunger point
	static final Map<UUID, long[]> ready = new HashMap<>();
	static final int SPIKE_WARN = 8, SPARK_WARN = 15; // ticks of warning before a spike erupts / the blast goes off, time to dodge

	record Timed(ServerLevel world, long at, Runnable run) {}
	static final List<Timed> timers = new ArrayList<>();

	static void tick(ServerLevel w) {
		long now = w.getGameTime();
		// The arm blade only exists in your own inventory: blades put into an open container (chest, anvil...) vanish.
		for (ServerPlayer p : w.players()) {
			if (p.containerMenu == p.inventoryMenu) continue;
			for (Slot s : p.containerMenu.slots)
				if (s.container != p.getInventory() && s.getItem().is(Alchemy.ARM_BLADE)) s.set(ItemStack.EMPTY);
		}
		for (Timed t : new ArrayList<>(timers)) if (t.world() == w && now >= t.at()) { timers.remove(t); t.run().run(); }
	}

	/** Server stopped: drop timers (they hold worlds) and cooldowns. */
	static void reset() { timers.clear(); ready.clear(); }

	static void later(ServerLevel w, int ticks, Runnable r) { timers.add(new Timed(w, w.getGameTime() + ticks, r)); }

	/** Called from KeyPressPKT. True if the key is an alchemy key (handled here). */
	public static boolean onKey(ServerPlayer p, PEKeybind key) {
		int power = switch (key) {
			case ALCHEMY_CLAP -> CLAP;
			case ALCHEMY_SPIKES -> SPIKES;
			case ALCHEMY_BLADE -> BLADE;
			case ALCHEMY_SPARKS -> SPARKS;
			default -> -1;
		};
		if (power < 0) return false;
		use(p, power);
		return true;
	}

	static void use(ServerPlayer p, int power) {
		if (!Alchemy.unlocked(p)) {
			Alchemy.say(p, "Transmute " + Alchemy.UNLOCK + " times with a circle to learn alchemy without one ("
					+ Alchemy.count(p) + "/" + Alchemy.UNLOCK + "), or carry a Crimson Stone.", ChatFormatting.YELLOW);
			return;
		}
		long now = p.serverLevel().getGameTime();
		long[] r = ready.computeIfAbsent(p.getUUID(), k -> new long[4]);
		if (now < r[power]) return;
		boolean ok = switch (power) {
			case CLAP -> clap(p);
			case SPIKES -> spikes(p);
			case BLADE -> blade(p);
			default -> sparks(p);
		};
		if (!ok) return;
		if (power != BLADE) p.swing(InteractionHand.MAIN_HAND, true);
		boolean stone = Alchemy.useStone(p);
		r[power] = now + (stone ? COOLDOWN[power] / 2 : COOLDOWN[power]);
		if (!stone) p.causeFoodExhaustion(HUNGER[power]);
	}

	static boolean canChange(ServerPlayer p, BlockPos pos) {
		ServerLevel w = p.serverLevel();
		BlockState s = w.getBlockState(pos);
		return w.mayInteract(p, pos) && !s.isAir() && s.getDestroySpeed(w, pos) >= 0 && !s.hasBlockEntity() && s.getFluidState().isEmpty();
	}

	static BlockHitResult look(ServerPlayer p, double range) {
		// Aim with the body rotation (same as getDirection, used for the wall's sides), not the lagging head rotation.
		Vec3 eye = p.getEyePosition();
		HitResult h = p.level().clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(range)), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
		return h instanceof BlockHitResult b && h.getType() == HitResult.Type.BLOCK ? b : null;
	}

	static void sparksAt(ServerLevel w, BlockPos pos) {
		w.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.4, 0.4, 0.4, 0.2);
		Arcs.burst(w, Vec3.atCenterOf(pos), 1, 1);
	}

	/** Sparks jumping between the hands, used when any power is cast. */
	static void hands(ServerPlayer p) {
		Vec3 c = p.position().add(0, 1.1, 0).add(p.getLookAngle().scale(0.9)); // in front of the hands, not in the caster's face
		Arcs.crackle(p.serverLevel(), c, 0.45, 8);
	}

	/** Top solid block of the column at pos (searching 3 up and 4 down) that has room above it. */
	static BlockPos surface(Level w, BlockPos pos) {
		for (int dy = 3; dy >= -4; dy--) {
			BlockPos q = pos.above(dy);
			if (w.getBlockState(q).isRedstoneConductor(w, q) && w.getBlockState(q.above()).canBeReplaced()) return q;
		}
		return null;
	}

	/** Look down: pillar lifts you. Sneak: dig a 3x3x3 pit. Otherwise: raise a 3x3 wall from the ground (leaving a trench). */
	static boolean clap(ServerPlayer p) {
		ServerLevel w = p.serverLevel();
		w.playSound(null, p.blockPosition(), Arcs.CLAP, SoundSource.PLAYERS, 1, 1);
		hands(p);
		if (p.getXRot() > 70 && p.onGround()) return pillar(p, w);
		BlockHitResult hit = look(p, 8);
		if (hit == null) { Alchemy.say(p, "Clap while looking at the ground.", ChatFormatting.YELLOW); return false; }
		BlockPos at = hit.getBlockPos();
		if (p.isShiftKeyDown()) {
			for (BlockPos q : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1)))
				if (canChange(p, q)) { w.destroyBlock(q.immutable(), true, p); sparksAt(w, q); }
			w.playSound(null, at, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 1.5f, 0.6f);
			Arcs.crackle(w, Vec3.atCenterOf(at), 2, 10);
			return true;
		}
		Direction side = p.getDirection().getClockWise();
		// Hit the side of a hill: start in front of it. Each column then finds its own ground, so the wall is
		// always exactly 3 high above the terrain instead of starting at whatever height the look hit.
		BlockPos start = hit.getDirection() == Direction.UP ? at : at.relative(hit.getDirection());
		boolean any = false;
		for (int o = -1; o <= 1; o++) {
			BlockPos base = surface(w, start.relative(side, o));
			if (base == null) continue;
			// Shift this column up by 3: the ground becomes the wall, a trench is left where it came from.
			for (int h = 3; h >= 1; h--) {
				BlockPos to = base.above(h), from = base.below(3 - h); // keeps the layers in order: grass stays on top
				if (!w.getBlockState(to).canBeReplaced() || !canChange(p, from) || !w.mayInteract(p, to)) continue;
				w.setBlockAndUpdate(to, w.getBlockState(from));
				w.setBlockAndUpdate(from, Blocks.AIR.defaultBlockState());
				sparksAt(w, to);
				any = true;
			}
		}
		if (any) {
			w.playSound(null, at, SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 1.5f, 0.6f);
			Arcs.crackle(w, Vec3.atCenterOf(start.above(2)), 2, 12);
		}
		return any;
	}

	static boolean pillar(ServerPlayer p, ServerLevel w) {
		BlockPos feet = p.blockPosition();
		BlockState ground = w.getBlockState(feet.below());
		if (!canChange(p, feet.below())) return false;
		// The pillar is new material: only plain stone and dirt are copied, anything else (ores, etc.) would be duplicated.
		if (!ground.is(BlockTags.BASE_STONE_OVERWORLD) && !ground.is(BlockTags.DIRT) && !ground.is(BlockTags.SAND)) ground = Blocks.COBBLESTONE.defaultBlockState();
		int h = 0;
		while (h < 5 && w.getBlockState(feet.above(h + 2)).isAir() && w.mayInteract(p, feet.above(h))) h++;
		if (h == 0) return false;
		p.teleportTo(p.getX(), feet.getY() + h, p.getZ());
		for (int i = 0; i < h; i++) { w.setBlockAndUpdate(feet.above(i), ground); sparksAt(w, feet.above(i)); }
		w.playSound(null, feet, SoundEvents.STONE_PLACE, SoundSource.PLAYERS, 1.5f, 0.5f);
		Arcs.crackle(w, Vec3.atCenterOf(feet.above(h / 2)), 1.5, 10);
		return true;
	}

	/** A line of stone spikes erupts along the ground toward where you look, hurting and throwing mobs up. */
	static boolean spikes(ServerPlayer p) {
		ServerLevel w = p.serverLevel();
		Vec3 dir = Vec3.directionFromRotation(0, p.getYRot());
		BlockPos last = null;
		for (int i = 2; i <= 14; i++) {
			BlockPos pos = ground(w, BlockPos.containing(p.position().add(dir.scale(i))));
			if (pos == null || pos.equals(last)) continue;
			last = pos;
			BlockPos spike = pos;
			later(w, i, () -> crack(w, spike));
			later(w, i + SPIKE_WARN, () -> erupt(p, w, spike));
		}
		w.playSound(null, p.blockPosition(), SoundEvents.POINTED_DRIPSTONE_PLACE, SoundSource.PLAYERS, 1.5f, 0.6f);
		hands(p);
		return true;
	}

	/** Room for a spike: air, or something it pushes aside like snow layers and grass (not water or lava). */
	static boolean free(BlockState s) { return s.canBeReplaced() && s.getFluidState().isEmpty(); }

	/** First free block above solid ground within 2 blocks up or down of pos. */
	static BlockPos ground(Level w, BlockPos pos) {
		for (int dy = 2; dy >= -2; dy--) {
			BlockPos q = pos.above(dy);
			if (free(w.getBlockState(q)) && w.getBlockState(q.below()).isRedstoneConductor(w, q.below())) return q;
		}
		return null;
	}

	static void erupt(ServerPlayer p, ServerLevel w, BlockPos pos) {
		if (!free(w.getBlockState(pos)) || !free(w.getBlockState(pos.above())) || !w.mayInteract(p, pos)) return;
		BlockState base = Blocks.POINTED_DRIPSTONE.defaultBlockState().setValue(PointedDripstoneBlock.TIP_DIRECTION, Direction.UP);
		w.setBlockAndUpdate(pos, base.setValue(PointedDripstoneBlock.THICKNESS, DripstoneThickness.FRUSTUM));
		w.setBlockAndUpdate(pos.above(), base.setValue(PointedDripstoneBlock.THICKNESS, DripstoneThickness.TIP));
		sparksAt(w, pos);
		Arcs.bolt(w, Vec3.atBottomCenterOf(pos), Vec3.atBottomCenterOf(pos).add(0, 2.2, 0));
		w.playSound(null, pos, Arcs.SPIKE, SoundSource.PLAYERS, 1, 0.9f + w.getRandom().nextFloat() * 0.2f);
		for (LivingEntity e : w.getEntitiesOfClass(LivingEntity.class, new AABB(pos).inflate(0.6, 1, 0.6), e -> e != p && e.isAlive())) {
			e.hurt(w.damageSources().playerAttack(p), 7);
			e.push(0, 0.7, 0);
			e.hurtMarked = true;
		}
		later(w, 60, () -> { // spikes crumble back after 3 s
			for (BlockPos q : new BlockPos[]{pos.above(), pos})
				if (w.getBlockState(q).is(Blocks.POINTED_DRIPSTONE)) w.setBlockAndUpdate(q, Blocks.AIR.defaultBlockState());
		});
	}

	/** Turn your empty main hand into a blade, or back. */
	static boolean blade(ServerPlayer p) {
		ItemStack hand = p.getMainHandItem();
		if (hand.is(Alchemy.ARM_BLADE)) p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		else if (hand.isEmpty()) p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Alchemy.ARM_BLADE));
		else { Alchemy.say(p, "Empty your hand to transmute it into a blade.", ChatFormatting.YELLOW); return false; }
		p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.6f, 1.8f);
		hands(p);
		return true;
	}

	/** A spark runs to the block you look at (up to 32 blocks) and blows it up. */
	static boolean sparks(ServerPlayer p) {
		ServerLevel w = p.serverLevel();
		BlockHitResult hit = look(p, 32);
		if (hit == null) { Alchemy.say(p, "Nothing in range for the spark.", ChatFormatting.YELLOW); return false; }
		Vec3 from = p.getEyePosition().add(p.getLookAngle().scale(0.6)), to = hit.getLocation();
		hands(p);
		// The spark runs visibly (1.5 blocks a tick), then a red ring the size of the blast pulses before it goes off.
		int travel = Math.max(1, (int) Math.ceil(from.distanceTo(to) / 1.5));
		for (int t = 1; t <= travel; t++) {
			Vec3 a = from.lerp(to, (t - 1.0) / travel), b = from.lerp(to, (double) t / travel);
			later(w, t, () -> Arcs.bolt(w, a, b));
		}
		Arcs.ring(w, to, 3, travel + SPARK_WARN, Arcs.RED);
		later(w, travel, () -> w.playSound(null, to.x, to.y, to.z, Arcs.WARN, SoundSource.PLAYERS, 1.2f, 1));
		later(w, travel + SPARK_WARN, () -> {
			Arcs.burst(w, to, 1.5, 4);
			w.playSound(null, to.x, to.y, to.z, Arcs.BLAST, SoundSource.PLAYERS, 1.5f, 1);
			// NONE: hurts and knocks back mobs but never breaks blocks.
			w.explode(p, to.x, to.y, to.z, 1.5f, Level.ExplosionInteraction.NONE); // half a creeper (3), damage reaches ~3 blocks
		});
		return true;
	}

	/** Ground cracks where a spike is about to erupt. */
	static void crack(ServerLevel w, BlockPos pos) {
		w.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, w.getBlockState(pos.below())), pos.getX() + 0.5, pos.getY() + 0.05, pos.getZ() + 0.5, 12, 0.3, 0.05, 0.3, 0.1);
		Arcs.ring(w, Vec3.atBottomCenterOf(pos), 0.6, SPIKE_WARN, Arcs.RED);
		w.playSound(null, pos, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.PLAYERS, 0.6f, 1.4f);
	}
}
