package dev.chestrandomizer.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.chestrandomizer.ChestRandomizer;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Covers the crafting table and the 2x2 inventory grid (both use this method).
@Mixin(CraftingScreenHandler.class)
public class CraftingMixin {
    @ModifyExpressionValue(method = "updateResult", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/recipe/CraftingRecipe;craft(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/registry/DynamicRegistryManager;)Lnet/minecraft/item/ItemStack;"))
    private static ItemStack chestrandomizer$randomize(ItemStack result, @Local(argsOnly = true) World world, @Local CraftingRecipe recipe) {
        if (!world.getGameRules().getBoolean(ChestRandomizer.RANDOM_CRAFTING)) return result;
        // Seeded per recipe so the preview doesn't change while you look at it, and the same recipe stays the same item.
        return ChestRandomizer.randomize(result, Random.create(((ServerWorld) world).getSeed() ^ recipe.getId().hashCode()));
    }
}
