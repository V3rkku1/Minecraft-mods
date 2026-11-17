package dev.chestrandomizer.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.chestrandomizer.ChestRandomizer;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.CraftingRecipe;
import net.minecraft.screen.CraftingScreenHandler;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

// Covers the crafting table and the 2x2 inventory grid (both use this method).
@Mixin(CraftingScreenHandler.class)
public class CraftingMixin {
    @ModifyExpressionValue(method = "updateResult", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/recipe/CraftingRecipe;craft(Lnet/minecraft/inventory/Inventory;Lnet/minecraft/registry/DynamicRegistryManager;)Lnet/minecraft/item/ItemStack;"))
    private static ItemStack chestrandomizer$randomize(ItemStack result, @Local(argsOnly = true) World world, @Local CraftingRecipe recipe) {
        return ChestRandomizer.randomizeRecipe(result, world, recipe.getId());
    }
}
