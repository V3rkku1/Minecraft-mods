package moze_intel.projecte.alchemy;

import java.math.BigInteger;
import java.util.List;
import moze_intel.projecte.api.capabilities.IKnowledgeProvider;
import moze_intel.projecte.api.proxy.ITransmutationProxy;
import moze_intel.projecte.api.proxy.IEMCProxy;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Equal exchange: a circle turns the items on it into the same EMC worth of what you hold. */
final class Transmute {
	static final int SACRIFICES = 8;

	/** Right click on a circle: the dark ritual if it qualifies, otherwise a normal transmutation. */
	static void use(ServerPlayer p, ServerLevel w, BlockPos pos) {
		List<ItemEntity> items = w.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.5, 1, 1.5), ItemEntity::isAlive);
		if (ritual(p, w, pos, items)) return;
		ItemStack sample = p.getMainHandItem();
		if (sample.isEmpty()) { Alchemy.say(p, "Hold the item you want to make, then use the circle.", ChatFormatting.YELLOW); return; }
		long target = IEMCProxy.INSTANCE.getValue(sample.getItem());
		if (target <= 0) { Alchemy.say(p, "Alchemy can't make " + sample.getHoverName().getString() + ".", ChatFormatting.RED); return; }
		List<ItemEntity> inputs = items.stream().filter(e -> IEMCProxy.INSTANCE.hasValue(e.getItem()) && !e.getItem().is(sample.getItem())).toList();
		if (inputs.isEmpty()) { Alchemy.say(p, "Drop items with EMC on the circle first.", ChatFormatting.YELLOW); return; }
		long[] unit = new long[inputs.size()];
		int[] count = new int[inputs.size()];
		for (int i = 0; i < unit.length; i++) { unit[i] = IEMCProxy.INSTANCE.getValue(inputs.get(i).getItem()); count[i] = inputs.get(i).getItem().getCount(); }
		boolean stone = Alchemy.hasStone(p);
		Exchange.Plan plan = Exchange.plan(unit, count, target, stone, sample.getMaxStackSize());
		if (plan.made() == 0) {
			long have = 0;
			for (int i = 0; i < unit.length; i++) have += unit[i] * count[i] * (stone ? 2 : 1);
			Alchemy.say(p, "Equal exchange: need " + target + " EMC, the circle holds " + have + ".", ChatFormatting.RED);
			return;
		}
		if (stone) Alchemy.useStone(p); // only spend a charge when something is made
		long spent = 0;
		for (int i = 0; i < inputs.size(); i++) {
			spent += unit[i] * plan.used()[i];
			ItemStack s = inputs.get(i).getItem().copy();
			s.shrink(plan.used()[i]);
			if (s.isEmpty()) inputs.get(i).discard(); else inputs.get(i).setItem(s);
		}
		ItemEntity out = new ItemEntity(w, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(sample.getItem(), plan.made()));
		out.setDeltaMovement(0, 0.25, 0);
		w.addFreshEntity(out);
		flash(w, pos);
		// Equal exchange: value left over from the last input goes to your ProjectE EMC instead of vanishing.
		long change = spent - plan.made() * target;
		if (!stone && change > 0) {
			IKnowledgeProvider k = ITransmutationProxy.INSTANCE.getKnowledgeProviderFor(p.getUUID());
			k.setEmc(k.getEmc().add(BigInteger.valueOf(change)));
			k.syncEmc(p);
			Alchemy.say(p, "Equal exchange: " + change + " EMC returned to you.", ChatFormatting.AQUA);
		}
		Alchemy.transmuted(p);
	}

	static void flash(ServerLevel w, BlockPos pos) {
		w.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 80, 1.3, 0.3, 1.3, 0.2);
		w.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 30, 1.2, 0.1, 1.2, 0.02);
		// arcs run around the ring, then crackle over the middle
		Vec3 c = Vec3.atBottomCenterOf(pos).add(0, 0.15, 0);
		for (int i = 0; i < 8; i++) {
			double a = Math.PI / 4 * i, b = a + Math.PI / 4;
			Powers.later(w, i, () -> Arcs.bolt(w, c.add(Math.cos(a) * 1.4, 0, Math.sin(a) * 1.4), c.add(Math.cos(b) * 1.4, 0, Math.sin(b) * 1.4)));
		}
		Arcs.crackle(w, Vec3.atBottomCenterOf(pos).add(0, 0.6, 0), 2.5, 20);
		w.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2f, 0.8f);
		w.playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.8f, 1.6f);
	}

	/** The Crimson Stone: a diamond on the circle and at least SACRIFICES mobs within 5 blocks. They all die. */
	static boolean ritual(ServerPlayer p, ServerLevel w, BlockPos pos, List<ItemEntity> items) {
		ItemEntity diamond = items.stream().filter(e -> e.getItem().is(Items.DIAMOND)).findFirst().orElse(null);
		if (diamond == null) return false;
		List<Mob> mobs = w.getEntitiesOfClass(Mob.class, new AABB(pos).inflate(5), Mob::isAlive);
		if (mobs.size() < SACRIFICES) return false;
		for (Mob m : mobs) {
			w.sendParticles(ParticleTypes.SOUL, m.getX(), m.getY(0.5), m.getZ(), 8, 0.2, 0.3, 0.2, 0.05);
			m.hurt(w.damageSources().magic(), Float.MAX_VALUE);
		}
		ItemStack d = diamond.getItem().copy();
		d.shrink(1);
		if (d.isEmpty()) diamond.discard(); else diamond.setItem(d);
		w.addFreshEntity(new ItemEntity(w, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(Alchemy.CRIMSON_STONE)));
		w.sendParticles(ParticleTypes.CRIMSON_SPORE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 200, 2, 1, 2, 0.1);
		flash(w, pos);
		w.playSound(null, pos, SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.8f, 1.4f);
		Alchemy.say(p, "The circle drank " + mobs.size() + " lives. A Crimson Stone forms.", ChatFormatting.DARK_RED);
		return true;
	}
}
