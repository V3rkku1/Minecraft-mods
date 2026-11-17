package dev.chestrandomizer;

import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.random.Random;

public class ChestRandomizer {
    /** Same item count, capped at the new item's max stack size. */
    public static ItemStack randomize(ItemStack old, Random random) {
        if (old.isEmpty()) return old;
        var item = Registries.ITEM.getRandom(random).map(e -> e.value()).filter(it -> it != Items.AIR).orElse(Items.STONE);
        return new ItemStack(item, Math.min(old.getCount(), item.getMaxCount()));
    }
}
