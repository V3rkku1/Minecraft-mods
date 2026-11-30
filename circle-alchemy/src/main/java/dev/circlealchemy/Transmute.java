package dev.circlealchemy;

import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Equal exchange: every item has a value, a circle turns the items on it into the same value of what you hold. */
final class Transmute {
    static final Map<Item, Long> VALUE = new HashMap<>();
    static final int SACRIFICES = 8;

    static void v(long value, Item... items) { for (Item i : items) VALUE.put(i, value); }

    static {
        v(1, Items.DIRT, Items.COBBLESTONE, Items.STONE, Items.SAND, Items.RED_SAND, Items.NETHERRACK, Items.COBBLED_DEEPSLATE, Items.DEEPSLATE,
                Items.GRANITE, Items.DIORITE, Items.ANDESITE, Items.TUFF, Items.CALCITE, Items.GLASS, Items.GRASS_BLOCK, Items.END_STONE, Items.BASALT, Items.BLACKSTONE);
        v(2, Items.STICK);
        v(4, Items.GRAVEL, Items.CLAY_BALL, Items.FLINT, Items.SNOWBALL, Items.WHEAT_SEEDS);
        v(8, Items.OAK_PLANKS, Items.SPRUCE_PLANKS, Items.BIRCH_PLANKS, Items.JUNGLE_PLANKS, Items.ACACIA_PLANKS, Items.DARK_OAK_PLANKS,
                Items.MANGROVE_PLANKS, Items.CHERRY_PLANKS, Items.WHEAT, Items.SUGAR_CANE, Items.APPLE, Items.CARROT, Items.POTATO);
        v(12, Items.STRING, Items.FEATHER, Items.LEATHER);
        v(24, Items.BREAD, Items.GUNPOWDER, Items.BONE, Items.ROTTEN_FLESH, Items.SPIDER_EYE);
        v(32, Items.OAK_LOG, Items.SPRUCE_LOG, Items.BIRCH_LOG, Items.JUNGLE_LOG, Items.ACACIA_LOG, Items.DARK_OAK_LOG, Items.MANGROVE_LOG, Items.CHERRY_LOG,
                Items.COAL, Items.CHARCOAL, Items.SLIME_BALL);
        v(48, Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.COOKED_CHICKEN, Items.COPPER_INGOT, Items.QUARTZ, Items.AMETHYST_SHARD);
        v(64, Items.REDSTONE, Items.OBSIDIAN, Items.GLOWSTONE_DUST, Items.ENDER_PEARL);
        v(96, Items.LAPIS_LAZULI, Items.BLAZE_ROD, Items.GHAST_TEAR);
        v(256, Items.IRON_INGOT);
        v(2048, Items.GOLD_INGOT);
        v(8192, Items.DIAMOND, Items.EMERALD);
        v(16384, Items.ANCIENT_DEBRIS);
        v(73728, Items.NETHERITE_INGOT);
        v(256 * 9, Items.IRON_BLOCK);
        v(2048 * 9, Items.GOLD_BLOCK);
        v(8192 * 9, Items.DIAMOND_BLOCK, Items.EMERALD_BLOCK);
        v(32 * 9, Items.COAL_BLOCK);
        v(64 * 9, Items.REDSTONE_BLOCK);
        v(96 * 9, Items.LAPIS_BLOCK);
    }

    /** How many target items can be made and how many units of each input are used up.
     *  unitValues[i] is the value of one item of input i, counts[i] how many there are. With the stone every input counts double. */
    record Plan(int made, int[] used) {}

    static Plan plan(long[] unitValues, int[] counts, long targetValue, boolean doubled) {
        long total = 0;
        for (int i = 0; i < counts.length; i++) total += unitValues[i] * counts[i] * (doubled ? 2 : 1);
        int made = (int) Math.min(64, total / targetValue);
        int[] used = new int[counts.length];
        long need = made * targetValue;
        for (int i = 0; i < counts.length && need > 0; i++) {
            long unit = unitValues[i] * (doubled ? 2 : 1);
            int take = (int) Math.min(counts[i], (need + unit - 1) / unit);
            used[i] = take;
            need -= take * unit;
        }
        return new Plan(made, used);
    }

    static void say(PlayerEntity p, String msg, Formatting c) { p.sendMessage(Text.literal(msg).formatted(c), true); }

    /** Right click on a circle: the dark ritual if it qualifies, otherwise a normal transmutation. */
    static void use(ServerPlayerEntity p, ServerWorld w, BlockPos pos) {
        List<ItemEntity> items = w.getEntitiesByClass(ItemEntity.class, new Box(pos).expand(0.5, 1, 0.5), ItemEntity::isAlive);
        if (ritual(p, w, pos, items)) return;
        ItemStack sample = p.getMainHandStack();
        Long target = VALUE.get(sample.getItem());
        if (sample.isEmpty()) { say(p, "Hold the item you want to make, then use the circle.", Formatting.YELLOW); return; }
        if (target == null) { say(p, "Alchemy can't make " + sample.getName().getString() + ".", Formatting.RED); return; }
        List<ItemEntity> inputs = items.stream().filter(e -> VALUE.containsKey(e.getStack().getItem()) && !e.getStack().isOf(sample.getItem())).toList();
        if (inputs.isEmpty()) { say(p, "Drop items with value on the circle first.", Formatting.YELLOW); return; }
        long[] unit = new long[inputs.size()];
        int[] count = new int[inputs.size()];
        for (int i = 0; i < unit.length; i++) { unit[i] = VALUE.get(inputs.get(i).getStack().getItem()); count[i] = inputs.get(i).getStack().getCount(); }
        boolean stone = CircleAlchemy.useStone(p);
        Plan plan = plan(unit, count, target, stone);
        if (plan.made() == 0) {
            long have = 0;
            for (int i = 0; i < unit.length; i++) have += unit[i] * count[i] * (stone ? 2 : 1);
            say(p, "Equal exchange: need " + target + " value, the circle holds " + have + ".", Formatting.RED);
            return;
        }
        for (int i = 0; i < inputs.size(); i++) {
            ItemStack s = inputs.get(i).getStack().copy();
            s.decrement(plan.used()[i]);
            if (s.isEmpty()) inputs.get(i).discard(); else inputs.get(i).setStack(s);
        }
        ItemEntity out = new ItemEntity(w, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(sample.getItem(), plan.made()));
        out.setVelocity(0, 0.25, 0);
        w.spawnEntity(out);
        flash(w, pos);
        CircleAlchemy.transmuted(p);
    }

    static void flash(ServerWorld w, BlockPos pos) {
        w.spawnParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 60, 0.6, 0.4, 0.6, 0.15);
        w.spawnParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5, 20, 0.5, 0.1, 0.5, 0.02);
        w.playSound(null, pos, SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, SoundCategory.PLAYERS, 1.2f, 0.8f);
        w.playSound(null, pos, SoundEvents.BLOCK_BEACON_POWER_SELECT, SoundCategory.PLAYERS, 0.8f, 1.6f);
    }

    /** The Crimson Stone: a diamond on the circle and at least SACRIFICES mobs within 4 blocks. They all die. */
    static boolean ritual(ServerPlayerEntity p, ServerWorld w, BlockPos pos, List<ItemEntity> items) {
        ItemEntity diamond = items.stream().filter(e -> e.getStack().isOf(Items.DIAMOND)).findFirst().orElse(null);
        if (diamond == null) return false;
        List<MobEntity> mobs = w.getEntitiesByClass(MobEntity.class, new Box(pos).expand(4), MobEntity::isAlive);
        if (mobs.size() < SACRIFICES) return false;
        for (MobEntity m : mobs) {
            w.spawnParticles(ParticleTypes.SOUL, m.getX(), m.getBodyY(0.5), m.getZ(), 8, 0.2, 0.3, 0.2, 0.05);
            m.damage(w.getDamageSources().magic(), Float.MAX_VALUE);
        }
        ItemStack d = diamond.getStack().copy();
        d.decrement(1);
        if (d.isEmpty()) diamond.discard(); else diamond.setStack(d);
        w.spawnEntity(new ItemEntity(w, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, new ItemStack(CircleAlchemy.CRIMSON_STONE)));
        w.spawnParticles(ParticleTypes.CRIMSON_SPORE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 200, 2, 1, 2, 0.1);
        w.playSound(null, pos, SoundEvents.ENTITY_WITHER_SPAWN, SoundCategory.PLAYERS, 0.8f, 1.4f);
        say(p, "The circle drank " + mobs.size() + " lives. A Crimson Stone forms.", Formatting.DARK_RED);
        return true;
    }
}
