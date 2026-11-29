package dev.chestrandomizer;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleFactory;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleRegistry;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.GameRules;

public class ChestRandomizer implements ModInitializer {
    /** /gamerule randomCrafting true: every crafting, furnace and smithing recipe gives a random item, fixed per recipe per world. */
    public static GameRules.Key<GameRules.BooleanRule> RANDOM_CRAFTING;
    /** /gamerule randomLoot false: chests, mob drops, mined blocks, fishing and archaeology give normal items again. */
    public static GameRules.Key<GameRules.BooleanRule> RANDOM_LOOT;

    @Override
    public void onInitialize() {
        RANDOM_CRAFTING = GameRuleRegistry.register("randomCrafting", GameRules.Category.MISC, GameRuleFactory.createBooleanRule(false));
        RANDOM_LOOT = GameRuleRegistry.register("randomLoot", GameRules.Category.DROPS, GameRuleFactory.createBooleanRule(true));
    }

    public static boolean lootOn(World world) { return world.getGameRules().getBoolean(RANDOM_LOOT); }

    /** Same item count, capped at the new item's max stack size. */
    public static ItemStack randomize(ItemStack old, Random random) {
        if (old.isEmpty()) return old;
        var item = Registries.ITEM.getRandom(random).map(e -> e.value()).filter(it -> it != Items.AIR).orElse(Items.STONE);
        return new ItemStack(item, Math.min(old.getCount(), item.getMaxCount()));
    }

    /** Recipe result when randomCrafting is on: seeded per recipe so the same recipe always gives the same item in a world. */
    public static ItemStack randomizeRecipe(ItemStack result, World world, Identifier recipe) {
        if (!(world instanceof ServerWorld sw) || !sw.getGameRules().getBoolean(RANDOM_CRAFTING)) return result;
        return randomize(result, Random.create(sw.getSeed() ^ recipe.hashCode()));
    }
}
